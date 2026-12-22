package com.fglauncher.app.camera

import android.graphics.Bitmap
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Build
import android.os.SystemClock
import com.fglauncher.app.core.Lens
import java.nio.IntBuffer

/**
 * O olho de uma miniatura: transforma os quadros da câmera em imagens pequenas. Usa o decodificador que roda no processador,
 * e não o circuito de vídeo da TV, que só aguenta alguns vídeos de cada vez e pode estar ocupado com um filme. Para uma
 * imagem deste tamanho, isso custa pouco. Vive inteiro na linha da rede de cada câmera.
 * @param light até quantos pontos por quadro vale decodificar todos os quadros; acima disso, só os inteiros.
 * @param most acima disso, nem os inteiros: a memória não compensa.
 */
internal class Eye(private val light: Int, private val most: Int, private val onPicture: (Bitmap) -> Unit) {
    class TooBig(val w: Int, val h: Int) : Exception("$w x $h")

    /** Mostrar todos os quadros ou só os inteiros, que as câmeras mandam a cada um a quatro segundos. */
    @Volatile var all = false
    @Volatile var lens = Lens.BOTH
    /** Intervalo mínimo entre duas imagens, em milésimos de segundo. */
    @Volatile var every = 100
    /** Quantos pontos de largura o cartão tem na tela. */
    @Volatile var need = 0
    /** Enquanto for verdadeiro, decodifica sem desenhar: a pessoa está navegando, e a tela é toda dela. */
    var hold: () -> Boolean = { false }

    var w = 0; private set
    var h = 0; private set
    var name = ""; private set
    var painted = 0; private set
    var fed = 0; private set
    /** Quadros pulados por atraso, para os testes. */
    var falls = 0; private set
    val worst get() = pace.worst
    /** Só quadros inteiros, porque a câmera não oferece uma imagem leve ou porque o processador não deu conta. */
    val heavy get() = big || SystemClock.elapsedRealtime() < tired
    private var big = false
    @Volatile private var tired = 0L
    private var rest = 60_000L

    private var codec: MediaCodec? = null
    private var h265 = false
    private val info = MediaCodec.BufferInfo()
    private var rolling = false
    private var last = 0L
    private var full = false; private var hd = false

    fun type(hevc: Boolean) { h265 = hevc }

    /** Um quadro da câmera. [time] é a hora dele, em microssegundos, no relógio dela. */
    fun unit(data: ByteArray, key: Boolean, time: Long) {
        val c = codec ?: if (key) open(data) else return
        if (!all || heavy) {
            rolling = false
            if (!key) return
            // Sozinho, um quadro inteiro ficaria preso no decodificador à espera dos próximos: o aviso de fim o solta na hora.
            if (feed(c, data, time, MediaCodec.BUFFER_FLAG_KEY_FRAME or MediaCodec.BUFFER_FLAG_END_OF_STREAM)) { repeat(120) { if (drain(c, 10_000)) { c.flush(); return } }; c.flush() }
            return
        }
        if (!rolling) { if (!key) return; rolling = true; pace.reset() }
        if (!pace.keep(time, key)) {
            // O processador está ocupado demais: um tempo só com os inteiros, e depois outra tentativa. Cada recaída dobra a espera.
            falls++
            if (pace.falls >= 3) { tired = SystemClock.elapsedRealtime() + rest; rest = (rest * 2).coerceAtMost(600_000); pace = Lag() }
            return
        }
        feed(c, data, time, if (key) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0); drain(c, 0)
    }

    private var pace = Lag()

    private fun open(first: ByteArray): MediaCodec {
        sizeOf(first, h265).let { w = it.first; h = it.second }
        if (w * h > most) throw TooBig(w, h)
        big = w * h > light
        val mime = if (h265) MediaFormat.MIMETYPE_VIDEO_HEVC else MediaFormat.MIMETYPE_VIDEO_AVC
        val f = MediaFormat.createVideoFormat(mime, w, h).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, (w * h * 3 / 2).coerceAtLeast(600_000))
            // Se um dia só houver o circuito de vídeo, quem estiver tocando um filme tem a preferência.
            setInteger(MediaFormat.KEY_PRIORITY, 1)
        }
        val soft = soft(mime)
        name = soft.orEmpty()
        val c = if (soft != null) MediaCodec.createByCodecName(soft) else MediaCodec.createDecoderByType(mime)
        codec = c
        c.configure(f, null, null, 0); c.start()
        return c
    }

    private fun feed(c: MediaCodec, data: ByteArray, time: Long, flags: Int): Boolean {
        repeat(40) {
            val i = c.dequeueInputBuffer(10_000)
            if (i >= 0) {
                val b = c.getInputBuffer(i)!!; b.clear()
                val fits = data.size <= b.capacity()
                if (fits) b.put(data)
                c.queueInputBuffer(i, 0, if (fits) data.size else 0, time, flags); fed++
                return true
            }
            drain(c, 0)
        }
        return false
    }

    /** Recolhe o que ficou pronto. Verdadeiro quando saiu o último quadro pedido. */
    private fun drain(c: MediaCodec, wait: Long): Boolean {
        while (true) {
            val o = c.dequeueOutputBuffer(info, wait)
            if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                val f = c.outputFormat
                fun n(k: String) = if (f.containsKey(k)) f.getInteger(k) else 0
                full = n(MediaFormat.KEY_COLOR_RANGE) == MediaFormat.COLOR_RANGE_FULL; hd = n(MediaFormat.KEY_COLOR_STANDARD) == MediaFormat.COLOR_STANDARD_BT709
            } else if (o >= 0) {
                val now = SystemClock.uptimeMillis()
                if (info.size > 0 && (!all || heavy || now - last >= every && !hold())) { last = now; c.getOutputImage(o)?.let(::paint) }
                val end = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                c.releaseOutputBuffer(o, false)
                if (end) return true
            } else if (o == MediaCodec.INFO_TRY_AGAIN_LATER) return false
        }
    }

    // ---- A imagem ----

    private val dye = Dye()
    private var dots = IntArray(0)
    private var wrap: IntBuffer = IntBuffer.wrap(dots)
    /** Três telas em rodízio: enquanto uma está à vista, a outra pode ser pintada sem que ninguém veja a tinta fresca. */
    private val sheets = arrayOfNulls<Bitmap>(3)
    private var turn = 0
    /** A imagem mais recente. */
    var front: Bitmap? = null; private set

    private fun paint(i: Image) {
        val r = i.cropRect
        val cut = Dye.cut(r.width(), r.height(), lens).let { it.copy(x = it.x + r.left, y = it.y + r.top) }
        val step = Dye.step(cut.w, need)
        val ow = cut.w / step; val oh = cut.h / step
        if (ow < 2 || oh < 2) return
        if (dots.size != ow * oh) { dots = IntArray(ow * oh); wrap = IntBuffer.wrap(dots) }
        fun plane(n: Int) = i.planes[n].let { Dye.Plane(it.buffer, it.rowStride, it.pixelStride) }
        dye.paint(plane(0), plane(1), plane(2), cut, step, full, hd, dots)
        turn = (turn + 1) % 3
        val b = sheets[turn]?.takeIf { it.width == ow && it.height == oh } ?: Bitmap.createBitmap(ow, oh, Bitmap.Config.ARGB_8888).also { it.setHasAlpha(false); sheets[turn] = it }
        wrap.rewind(); b.copyPixelsFromBuffer(wrap)
        front = b; painted++
        onPicture(b)
    }

    fun close() { val c = codec ?: return; codec = null; runCatching { c.stop() }; runCatching { c.release() } }

    companion object {
        private val found = HashMap<String, String?>()

        /** O decodificador que roda no processador, para este tipo de vídeo; nulo se a TV não tiver nenhum. */
        fun soft(mime: String): String? = synchronized(found) {
            found.getOrPut(mime) {
                runCatching {
                    MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { i -> !i.isEncoder && i.supportedTypes.any { it.equals(mime, true) } }
                        // Nem toda TV marca os do Android como "só no processador": alguns só não dizem que usam o circuito.
                        .firstOrNull { it.name.startsWith("c2.android.", true) || it.name.startsWith("OMX.google.", true) || Build.VERSION.SDK_INT >= 29 && (it.isSoftwareOnly || !it.isHardwareAccelerated) }?.name
                }.getOrNull()
            }
        }
    }
}

/**
 * O atraso de uma imagem ao vivo. Se o processador não acompanha, os quadros se acumulam e a miniatura passa a mostrar o
 * passado. Nesse caso, ela pula para o próximo quadro inteiro, e [falls] conta quantas vezes isso aconteceu.
 */
internal class Lag(private val clock: () -> Long = SystemClock::elapsedRealtime) {
    private var wall = -1L; private var stream = 0L
    private var least = 0L
    private var since = -1L
    private var fell = 0L
    var falls = 0; private set
    /** O maior atraso visto, em milésimos de segundo. */
    var worst = 0L; private set

    fun reset() { wall = -1L; since = -1L }

    /** O quadro com esta hora, em microssegundos, deve ser decodificado? */
    fun keep(time: Long, key: Boolean): Boolean {
        val now = clock()
        if (wall < 0) { wall = now; stream = time; least = 0; return true }
        val late = (now - wall) - (time - stream) / 1_000
        if (late < least) least = late
        if (late - least > worst) worst = late - least
        if (since < 0) { if (late - least <= LATE) return true; since = now; if (now - fell > 120_000) falls = 0; fell = now; falls++ }
        // O relógio de algumas câmeras anda errado, e o atraso nunca se desfaz: depois de um tempo, vale recomeçar a conta.
        if (key && (late - least < LATE / 3 || now - since > 4_000)) { if (late - least >= LATE / 3) { falls--; wall = now; stream = time; least = 0 }; since = -1L; return true }
        return false
    }

    private companion object { const val LATE = 1_500L }
}
