package com.fglauncher.app.ui.kit

import android.graphics.Bitmap
import android.graphics.Paint
import android.os.Process
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextLayoutInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.dp
import com.fglauncher.app.BuildConfig
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors
import kotlin.math.ceil

/**
 * O relevo da letra que fica direto sobre a foto: um contorno largo e macio da cor oposta e a sombra dela. Borrar cada letra é a conta mais cara da
 * tela inicial, e ela era refeita a cada quadro, para todos os textos. Numa TCL C6K isso levava a tela inicial de 60 para 40 quadros por segundo, e o
 * painel rápido, por cima dela, para 24. Aqui o relevo de cada texto é pintado uma vez, fora da linha da interface, e vira uma máscara pronta: a placa
 * de vídeo só copia pontos. Até a máscara chegar, ele é desenhado como antes, e ninguém vê a troca.
 */
private class Relief(val mask: Bitmap, val x: Float, val y: Float)

private object Reliefs {
    /** Só o que muda a forma da máscara: a cor entra na hora de desenhar. */
    private data class Key(val text: TextLayoutInput, val shade: Shadow, val filled: Boolean)

    /** Os textos da tela inicial somam menos de dois megabytes. Os que saem da tela dão lugar aos que chegam. */
    private val made = object : LruCache<Key, Relief>(4 shl 20) { override fun sizeOf(k: Key, r: Relief) = r.mask.allocationByteCount }
    private val bench by lazy { Executors.newSingleThreadExecutor { r -> Thread({ runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND - 1) }; r.run() }, "FG relevo") }.asCoroutineDispatcher() }

    fun kept(t: TextLayoutResult, shade: Shadow, filled: Boolean): Relief? = made.get(Key(t.layoutInput, shade, filled))
    suspend fun make(t: TextLayoutResult, shade: Shadow, filled: Boolean): Relief? = withContext(bench) { val k = Key(t.layoutInput, shade, filled); made.get(k) ?: runCatching { press(t.layoutInput, shade, filled) }.getOrNull()?.also { made.put(k, it) } }

    private fun press(i: TextLayoutInput, shade: Shadow, filled: Boolean): Relief? {
        if (i.text.isBlank()) return null
        // As medidas do texto não se dividem entre duas linhas de trabalho: a máscara mede o dela.
        val t = TextMeasurer(i.fontFamilyResolver, i.density, i.layoutDirection, 0).measure(i.text, i.style, i.overflow, i.softWrap, i.maxLines, i.placeholders, i.constraints, i.layoutDirection, i.density, i.fontFamilyResolver, true)
        val wide = with(i.density) { breadth(t, this) }
        // Um desfoque alcança três vezes o desvio dele.
        val reach = ceil(3 * (maxOf(wide * SPREAD, shade.blurRadius) * 0.57735f + 0.5f) + wide / 2 + maxOf(kotlin.math.abs(shade.offset.x), kotlin.math.abs(shade.offset.y)))
        val left = (0 until t.lineCount).minOf { minOf(t.getLineLeft(it), t.getLineRight(it)) }; val right = (0 until t.lineCount).maxOf { maxOf(t.getLineLeft(it), t.getLineRight(it)) }
        val x = kotlin.math.floor(left - reach); val y = -reach; val w = ceil(right + reach - x).toInt(); val h = ceil(t.size.height + 2 * reach).toInt()
        if (w <= 0 || h <= 0 || w.toLong() * h > 3_000_000) return null
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8)
        CanvasDrawScope().draw(i.density, i.layoutDirection, androidx.compose.ui.graphics.Canvas(android.graphics.Canvas(b)), Size(w.toFloat(), h.toFloat())) { translate(-x, -y) { relief(t, shade.copy(color = Color.Black.copy(alpha = shade.color.alpha)), filled, 1f) } }
        return Relief(b, x, y)
    }

    /** Só nos testes: desenha sempre como antes, para comparar. */
    fun off(c: android.content.Context) = BuildConfig.DEBUG && android.provider.Settings.Global.getInt(c.contentResolver, "fg_relevo_vivo", 0) == 1
}

/** O quanto o desfoque do contorno passa da largura dele. */
private const val SPREAD = 2.2f
private fun breadth(text: TextLayoutResult, d: androidx.compose.ui.unit.Density): Float = with(d) { (text.layoutInput.style.fontSize.toPx() * 0.33f).coerceIn(3.dp.toPx(), 9.dp.toPx()) }

/**
 * Separa a letra de uma foto clara ou cheia de detalhes: um contorno largo e macio da cor oposta, por baixo dela, e a sombra fina. Só a sombra
 * não bastava sobre neve, areia ou um céu claro.
 * @param filled a letra também é pintada na cor do contorno: ela muda de cor quando o realce chega, e o relevo some junto, mais depressa.
 */
private fun DrawScope.relief(text: TextLayoutResult, shade: Shadow, filled: Boolean, seen: Float) {
    val wide = breadth(text, this)
    // Letra grande já se lê sozinha: nela, o contorno é só um sopro.
    val big = ((text.layoutInput.style.fontSize.value - 20f) / 50f).coerceIn(0f, 1f)
    drawText(text, shade.color.copy(alpha = (0.30f - 0.22f * big) * seen), shadow = Shadow(shade.color.copy(alpha = (1f - 0.62f * big) * seen), blurRadius = wide * SPREAD), drawStyle = Stroke(wide * (1f - 0.35f * big), join = StrokeJoin.Round))
    if (filled) drawText(text, shade.color.copy(alpha = seen), shadow = Shadow(shade.color.copy(alpha = seen), shade.offset, shade.blurRadius), drawStyle = Fill)
    // Só a sombra: com a letra transparente, o Android ainda a desenha se a cor dela não for de todo opaca.
    else drawText(text, Color.Transparent, shadow = Shadow(shade.color.copy(alpha = minOf(shade.color.alpha * seen, 0.996f)), shade.offset, shade.blurRadius), drawStyle = Fill)
}

/**
 * Desenha o relevo de [laid] por baixo dele.
 * @param covered o realce que cobre a foto atrás da letra: quanto mais dele chegou, menos se desenha aqui.
 */
@Composable
internal fun Modifier.relief(laid: State<TextLayoutResult?>, shade: Shadow, covered: Mola? = null): Modifier {
    val cut = remember { mutableStateOf<Pair<TextLayoutResult, Relief>?>(null) }
    val ink = remember { Paint(Paint.FILTER_BITMAP_FLAG) }
    val filled = covered != null
    val screen = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(shade, filled) {
        if (Reliefs.off(screen)) return@LaunchedEffect
        snapshotFlow { laid.value }.collectLatest { t -> cut.value = null; if (t != null) (Reliefs.kept(t, shade, filled) ?: Reliefs.make(t, shade, filled))?.let { cut.value = t to it } }
    }
    return drawBehind {
        val t = laid.value ?: return@drawBehind
        // Some um pouco antes de a letra terminar de trocar de cor: no meio do caminho ela tem o tom do próprio contorno.
        val seen = if (covered == null) 1f else (1f - covered.value / 0.7f).coerceIn(0f, 1f)
        if (seen < 0.02f) return@drawBehind
        val r = cut.value?.takeIf { it.first === t }?.second
        if (r == null) relief(t, shade, filled, seen) else { ink.color = shade.color.copy(alpha = seen).toArgb(); drawContext.canvas.nativeCanvas.drawBitmap(r.mask, r.x, r.y, ink) }
    }
}
