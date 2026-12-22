package com.fglauncher.app.pdf

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntRect
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/** Quanto uma TV aguenta: a largura da folha inteira guardada, a memória para elas e quantos bytes vale cada ponto. */
class Load(val cap: Int, val keep: Int, val bytes: Int) {
    companion object {
        fun of(c: Context): Load { val m = ActivityManager.MemoryInfo(); c.getSystemService(ActivityManager::class.java).getMemoryInfo(m); return of((m.totalMem shr 20).toInt()) }
        fun of(mb: Int) = when { mb < 1_600 -> Load(1_000, 14, 2); mb < 2_900 -> Load(1_300, 30, 2); else -> Load(1_920, 70, 4) }
    }
}

/**
 * As folhas de um PDF, desenhadas pelo leitor que já vem no Android. Só ficam na memória as que estão à vista e as vizinhas:
 * o arquivo pode ter mil páginas. Tudo passa por uma fila só, porque o leitor abre uma folha de cada vez.
 */
class Pages(file: File, private val load: Load) : AutoCloseable {
    private val line = Executors.newSingleThreadExecutor { Thread(it, "folhas").apply { priority = Thread.NORM_PRIORITY - 1 } }
    private val lane = line.asCoroutineDispatcher()
    private val pdf = PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY))
    val count = pdf.pageCount
    private val ratios = FloatArray(count)
    /** Muda quando se descobre que uma folha tem outro formato. */
    private var shapes by mutableIntStateOf(0)
    @Volatile private var closed = false
    private var desk: Bitmap? = null

    private data class Key(val page: Int, val turn: Int, val wide: Int)
    private val kept = object : LruCache<Key, ImageBitmap>(load.keep * 1_024) { override fun sizeOf(k: Key, v: ImageBitmap) = (v.width * v.height / 1_024 * load.bytes).coerceAtLeast(1) }

    init { check(count > 0); pdf.openPage(0).use { ratios.fill(it.width / it.height.toFloat()) } }

    /** Largura dividida pela altura, com a folha girada [turn] quartos de volta. */
    fun ratio(i: Int, turn: Int): Float { shapes; val r = ratios[i]; return if (turn % 2 == 0) r else 1 / r }
    /** Os formatos lidos direto do arquivo, para as folhas deitadas não mudarem de tamanho na frente da pessoa. */
    fun shape(all: FloatArray) { if (all.size != count) return; var new = false; for (i in all.indices) if (all[i] in 0.05f..20f && kotlin.math.abs(all[i] - ratios[i]) > 0.004f) { ratios[i] = all[i]; new = true }; if (new) shapes++ }

    /** A largura em que a folha inteira é guardada, quando ela vai ser vista com [wide] pontos. */
    fun base(wide: Float): Int = (wide.roundToInt().coerceIn(96, load.cap) + 15) / 16 * 16

    fun peek(i: Int, turn: Int, wide: Int): ImageBitmap? = kept[Key(i, turn, wide)]

    /** A folha inteira. */
    suspend fun whole(i: Int, turn: Int, wide: Int): ImageBitmap? = peek(i, turn, wide) ?: withContext(lane) {
        if (closed) return@withContext null
        peek(i, turn, wide) ?: draw(i, turn, wide, null)?.also { kept.put(Key(i, turn, wide), it) }
    }

    /** Só o pedaço à vista de uma folha ampliada, com todos os pontos: as letras ficam nítidas, e a memória não cresce. */
    suspend fun part(i: Int, turn: Int, wide: Int, clip: IntRect): ImageBitmap? = withContext(lane) { if (closed) null else draw(i, turn, wide, clip) }

    private fun draw(i: Int, turn: Int, wide: Int, clip: IntRect?): ImageBitmap? = runCatching {
        pdf.openPage(i).use { p ->
            val r = p.width / p.height.toFloat(); if (kotlin.math.abs(r - ratios[i]) > 0.004f) { ratios[i] = r; MAIN.post { shapes++ } }
            val pw = if (turn % 2 == 0) p.width else p.height; val ph = if (turn % 2 == 0) p.height else p.width; val s = wide / pw.toFloat()
            val m = Matrix(); when (turn) { 1 -> { m.postRotate(90f); m.postTranslate(p.height.toFloat(), 0f) }; 2 -> { m.postRotate(180f); m.postTranslate(p.width.toFloat(), p.height.toFloat()) }; 3 -> { m.postRotate(270f); m.postTranslate(0f, p.width.toFloat()) } }
            m.postScale(s, s); if (clip != null) m.postTranslate(-clip.left.toFloat(), -clip.top.toFloat())
            val w = clip?.width ?: wide; val h = clip?.height ?: (ph * s).roundToInt().coerceIn(1, 8_000)
            // Folhas do mesmo tamanho aproveitam o mesmo papel, e não deixam lixo para a memória recolher no meio da leitura.
            val b = desk?.takeIf { clip == null && it.width == w && it.height == h } ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { if (clip == null) desk = it }
            b.eraseColor(-1); p.render(b, null, m, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            val out = if (load.bytes == 2) b.copy(Bitmap.Config.RGB_565, false) else b
            // Entregue à placa de vídeo aqui mesmo: a tela não para para recebê-la.
            val ready = runCatching { out.copy(Bitmap.Config.HARDWARE, false) }.getOrNull()
            (ready ?: if (out === b && b === desk) b.copy(Bitmap.Config.ARGB_8888, false) else out).asImageBitmap().also { if (ready != null && out !== desk) out.recycle(); if (b !== desk && b !== out) b.recycle() }
        }
    }.getOrNull()

    /** Devolve a memória; o que estiver à vista é desenhado de novo quando for preciso. */
    fun trim() { kept.evictAll(); line.execute { desk = null } }

    override fun close() { if (closed) return; closed = true; kept.evictAll(); line.execute { desk = null; runCatching { pdf.close() } }; line.shutdown() }

    private companion object { val MAIN = android.os.Handler(android.os.Looper.getMainLooper()) }
}
