package com.fglauncher.app.camera

import android.media.MediaCodec
import android.media.MediaFormat
import android.os.Build
import android.view.Surface
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.container.NalUnitUtil
import com.fglauncher.app.core.Camera
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** Um jeito de abrir a imagem: pelo reprodutor do Android ou pelo do launcher, e por qual tipo de conexão. */
enum class Way(val own: Boolean, val udp: Boolean) {
    COMMON_TCP(false, false), OWN_TCP(true, false), COMMON_UDP(false, true), OWN_UDP(true, true);

    companion object {
        /** A ordem das tentativas. O que funcionou da última vez vem primeiro. */
        fun order(c: Camera): List<Way> {
            val l = when (c.transport) { "udp" -> listOf(OWN_UDP, COMMON_UDP, OWN_TCP, COMMON_TCP); "tcp" -> listOf(COMMON_TCP, OWN_TCP); else -> listOf(COMMON_TCP, OWN_TCP, OWN_UDP, COMMON_UDP) }
            val known = entries.firstOrNull { it.name == c.way }?.takeIf { c.transport == "auto" || it in l }
            // Com som pedido, vale tentar antes o caminho que toca som.
            return listOfNotNull(known) + l.filter { it != known }.let { r -> if (c.sound && known == null) r.sortedBy { it.own } else r }
        }
    }
}

/** A imagem de uma câmera, do pacote de rede à tela, sem o reprodutor comum no caminho. Não toca o som. */
class RawView(private val url: String, udp: Boolean, private val surface: Surface, private val onSize: (Int, Int) -> Unit, private val onFirst: () -> Unit, private val onEnd: (Throwable?) -> Unit) {
    private class Piece(val data: ByteArray, val key: Boolean, val time: Long)
    private val queue = LinkedBlockingQueue<Piece>()
    @Volatile private var h265 = false
    @Volatile private var closed = false
    private var skipping = false
    private val session = RtpSession(url, udp, { h265 = it }) { d, k, t ->
        // A TV não deu conta: em vez de atrasar, a imagem pula para o próximo quadro inteiro.
        if (queue.size > 45) { queue.clear(); skipping = true }
        if (k) skipping = false
        if (!skipping) queue.offer(Piece(d, k, t))
    }
    private val net = thread(name = "FG câmera rede") {
        val e = runCatching { session.run() }.exceptionOrNull()
        if (!closed) onEnd(e)
        closed = true
    }
    private val eye = thread(name = "FG câmera imagem") { runCatching { decode() }.onFailure { e -> if (!closed) { closed = true; android.util.Log.w("FG câmera", e); session.leave(); onEnd(e) } } }

    fun close() { closed = true; val door = Doors.closing(Doors.of(url)); thread(name = "FG câmera tchau") { try { session.leave(); net.interrupt() } finally { door() } }; eye.join(700) }

    /**
     * Abre o decodificador, primeiro pedindo que ele mostre cada quadro na hora. Alguns, no Android 11 e no 12, recusam esse
     * pedido em vez de o ignorar, e a imagem não abriria: aí vale o modo comum.
     */
    private fun open(w: Int, h: Int): MediaCodec {
        val mime = if (h265) MediaFormat.MIMETYPE_VIDEO_HEVC else MediaFormat.MIMETYPE_VIDEO_AVC
        fun start(fast: Boolean): MediaCodec {
            val f = MediaFormat.createVideoFormat(mime, w, h)
            f.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, (w * h).coerceAtLeast(1_500_000))
            if (fast) { f.setInteger(MediaFormat.KEY_PRIORITY, 0); if (Build.VERSION.SDK_INT >= 30) f.setInteger(MediaFormat.KEY_LOW_LATENCY, 1) }
            val c = MediaCodec.createDecoderByType(mime)
            try { c.configure(f, surface, null, 0); c.start() } catch (e: Exception) { runCatching { c.release() }; throw e }
            return c
        }
        return try { start(true) } catch (e: Exception) { android.util.Log.w("FG câmera", "sem o modo imediato: $e"); start(false) }
    }

    private fun decode() {
        var codec: MediaCodec? = null
        try {
            val info = MediaCodec.BufferInfo()
            var shown = false
            var waiting: Piece? = null
            while (!closed) {
                val u = waiting ?: queue.poll(if (codec == null) 200 else 8, TimeUnit.MILLISECONDS)
                waiting = null
                if (u != null) {
                    if (codec == null) {
                        if (!u.key) continue
                        val (w, h) = sizeOf(u.data, h265)
                        onSize(w, h)
                        codec = open(w, h)
                    }
                    val i = codec.dequeueInputBuffer(8_000)
                    if (i < 0) waiting = u
                    else { val b = codec.getInputBuffer(i)!!; b.clear(); if (u.data.size <= b.capacity()) { b.put(u.data); codec.queueInputBuffer(i, 0, u.data.size, u.time, if (u.key) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0) } else codec.queueInputBuffer(i, 0, 0, u.time, 0) }
                }
                val c = codec ?: continue
                while (true) {
                    val o = c.dequeueOutputBuffer(info, 0)
                    if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        val f = c.outputFormat
                        fun n(k: String) = if (f.containsKey(k)) f.getInteger(k) else null
                        val w = n("crop-right")?.let { r -> r - (n("crop-left") ?: 0) + 1 } ?: n(MediaFormat.KEY_WIDTH) ?: 0
                        val h = n("crop-bottom")?.let { r -> r - (n("crop-top") ?: 0) + 1 } ?: n(MediaFormat.KEY_HEIGHT) ?: 0
                        if (w > 0 && h > 0) onSize(w, h)
                    } else if (o >= 0) { c.releaseOutputBuffer(o, true); if (!shown) { shown = true; onFirst() } } else break
                }
            }
        } finally { runCatching { codec?.stop() }; runCatching { codec?.release() } }
    }
}

/** O tamanho da imagem, lido do cabeçalho que vem junto do primeiro quadro inteiro. */
@OptIn(UnstableApi::class)
internal fun sizeOf(first: ByteArray, h265: Boolean): Pair<Int, Int> {
    var w = 1920; var h = 1080
    runCatching {
        var i = 0
        while (i + 5 < first.size) {
            if (first[i].toInt() == 0 && first[i + 1].toInt() == 0 && first[i + 2].toInt() == 0 && first[i + 3].toInt() == 1) {
                val at = i + 4
                var end = at; while (end + 4 <= first.size && !(first[end].toInt() == 0 && first[end + 1].toInt() == 0 && first[end + 2].toInt() == 0 && first[end + 3].toInt() == 1)) end++
                if (end + 4 > first.size) end = first.size
                if (h265 && first[at].toInt() shr 1 and 63 == 33) { NalUnitUtil.parseH265SpsNalUnit(first, at, end, null).let { w = it.width; h = it.height }; break }
                if (!h265 && first[at].toInt() and 31 == 7) { NalUnitUtil.parseSpsNalUnit(first, at, end).let { w = it.width; h = it.height }; break }
                i = end
            } else i++
        }
    }
    return w to h
}
