package com.fglauncher.app.ui.kit

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.fglauncher.app.theme.Colors
import com.fglauncher.app.theme.Fg
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** O que está atrás do vidro: uma cópia pequena e borrada da tela inteira. */
class Backing(val image: Bitmap, private val lows: FloatArray, private val highs: FloatArray) {
    /** O ponto mais claro ou o mais escuro, de 0 a 1, atrás de um pedaço da tela (em frações dela). */
    fun extreme(left: Float, top: Float, right: Float, bottom: Float, light: Boolean): Float {
        val x0 = (left * COLS).toInt().coerceIn(0, COLS - 1); val x1 = (right * COLS).toInt().coerceIn(x0, COLS - 1)
        val y0 = (top * ROWS).toInt().coerceIn(0, ROWS - 1); val y1 = (bottom * ROWS).toInt().coerceIn(y0, ROWS - 1)
        var v = if (light) 0f else 1f
        for (y in y0..y1) for (x in x0..x1) v = if (light) max(v, highs[y * COLS + x]) else min(v, lows[y * COLS + x])
        return v
    }
    companion object { const val COLS = 32; const val ROWS = 18 }
}

/** O fundo que os vidros desta tela enxergam. Vazio quando o efeito está desligado ou quando atrás há um vídeo. */
val LocalBacking = staticCompositionLocalOf<State<Backing?>> { mutableStateOf(null) }

/** Verdadeiro dentro de uma janela de vidro: um bloco ali é um relevo na mesma peça, e não outro furo para o fundo. */
val LocalPane = staticCompositionLocalOf { false }

private fun grey(c: Color) = c.red * 0.30f + c.green * 0.59f + c.blue * 0.11f
private fun linear(v: Float) = Math.pow(v.toDouble(), 2.2).toFloat()
private fun ratio(a: Float, b: Float) = (max(a, b) + 0.05f) / (min(a, b) + 0.05f)

/** Quanto de [base] é preciso pôr sobre um fundo de claridade [behind] para os textos do tema se lerem com folga. */
fun cover(behind: Float, base: Color, c: Colors): Float {
    val under = grey(base); val main = linear(grey(c.text)); val soft = linear(grey(c.muted))
    val softly = min(3.6f, ratio(soft, linear(under)) * 0.9f)
    var a = 0.06f
    while (a < 0.96f) { val back = linear(behind + (under - behind) * a); if (ratio(main, back) >= 5.2f && ratio(soft, back) >= softly) break; a += 0.03f }
    return a
}

/**
 * Vidro líquido. A borda é uma lente de verdade: uma malha que puxa a imagem de trás para dentro da curva, mais forte
 * quanto mais perto da beirada. Por cima vêm uma camada de cor, que garante a leitura, e a luz no contorno. Tudo é calculado
 * uma vez por tamanho, então custa o mesmo que uma figura comum.
 */
private class Lens {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val bend = Paint(Paint.FILTER_BITMAP_FLAG)
    private val flat = Paint(Paint.ANTI_ALIAS_FLAG)
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val place = Matrix()
    private var key = 0L
    private var spots = FloatArray(0)
    private var deep = FloatArray(0)
    private var seen = FloatArray(0)
    private var order = ShortArray(0)
    private var shadeOf: Bitmap? = null
    private var around = 0
    private var need = 0f
    private var needKey = 0L

    /**
     * Quanta cor o vidro precisa ter para o texto se ler sobre o que está atrás deste pedaço. É calculado pelo ponto que mais
     * atrapalha: o mais claro, se a letra é clara; o mais escuro, se ela é escura. Nenhuma intensidade passa por cima disso.
     */
    private fun legible(b: Backing, at: Offset, w: Float, h: Float, root: Offset, c: Colors, glow: Float): Float {
        val id = System.identityHashCode(b).toLong() * 31 + (at.x.toInt() * 73L + at.y.toInt() * 19L + w.toInt() * 7L + h.toInt()) * 131 + c.surface.hashCode() * 17L + (glow * 50).toInt()
        if (id == needKey) return need
        needKey = id
        val behind = (b.extreme(at.x / root.x, at.y / root.y, (at.x + w) / root.x, (at.y + h) / root.y, c.dark) + glow).coerceIn(0f, 1f)
        need = cover(behind, c.surface, c)
        return need
    }


    fun DrawScope.paint(b: Backing?, at: Offset, root: Offset, corner: Float, level: Float, strong: Boolean, c: Colors, inside: Boolean) {
        val canvas = drawContext.canvas.nativeCanvas
        val w = size.width; val h = size.height
        val r = min(corner, min(w, h) / 2)
        val wish = if (strong) lerp(0.95f, 0.24f, level) else lerp(0.66f, 0.08f, level)
        val tint = if (b != null && root.x > 0) max(wish, legible(b, at, w, h, root, c, if (c.dark) 0.05f * level else 0f)) else wish
        if (b != null && root.x > 0) {
            if (shadeOf !== b.image) { shadeOf = b.image; fill.shader = BitmapShader(b.image, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP); bend.shader = BitmapShader(b.image, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
            val sx = b.image.width / root.x; val sy = b.image.height / root.y
            place.setScale(1 / sx, 1 / sy); place.postTranslate(-at.x, -at.y); fill.shader?.setLocalMatrix(place)
            canvas.drawRoundRect(0f, 0f, w, h, r, r, fill)
            if (Build.VERSION.SDK_INT >= 29 && level > 0.05f && canvas.isHardwareAccelerated) rim(canvas, w, h, r, level, at, sx, sy)
        }
        flat.shader = null; flat.color = (if (inside) c.raised.copy(alpha = lerp(0.62f, 0.34f, level)) else c.surface.copy(alpha = if (b == null) max(tint, if (strong) 0.86f else 0.5f) else tint)).toArgb()
        canvas.drawRoundRect(0f, 0f, w, h, r, r, flat)
        // A luz entra por cima e escorre.
        val shine = if (c.dark) 0.15f else 0.55f
        flat.shader = LinearGradient(0f, 0f, 0f, h, intArrayOf(white(shine * level), white(shine * 0.12f * level), white(0f), white(shine * 0.25f * level)), floatArrayOf(0f, 0.22f, 0.7f, 1f), Shader.TileMode.CLAMP)
        flat.color = -1; canvas.drawRoundRect(0f, 0f, w, h, r, r, flat)
        // Contorno: uma linha clara que acende nos dois cantos opostos, e por fora dela um fio escuro que a separa do fundo.
        val e = 1.25f.dp.toPx()
        edge.strokeWidth = e
        val top = if (c.dark) 0.62f else 0.95f
        edge.shader = LinearGradient(0f, 0f, w, h, intArrayOf(white(top * lerp(0.4f, 1f, level)), white(top * 0.18f), white(top * 0.10f), white(top * 0.75f * lerp(0.4f, 1f, level))), floatArrayOf(0f, 0.32f, 0.66f, 1f), Shader.TileMode.CLAMP)
        canvas.drawRoundRect(e / 2, e / 2, w - e / 2, h - e / 2, r - e / 2, r - e / 2, edge)
        edge.strokeWidth = 0.6f.dp.toPx(); edge.shader = null; edge.color = Color.Black.copy(alpha = if (c.dark) 0.34f else 0.10f).toArgb()
        canvas.drawRoundRect(0f, 0f, w, h, r, r, edge)
    }

    private fun rim(canvas: Canvas, w: Float, h: Float, r: Float, level: Float, at: Offset, sx: Float, sy: Float) {
        val id = (w.toLong() shl 40) xor (h.toLong() shl 20) xor (r * 8).toLong() xor ((level * 100).toLong() shl 56)
        if (id != key) { key = id; build(w, h, r, level) }
        for (i in seen.indices step 2) { seen[i] = (at.x + deep[i]) * sx; seen[i + 1] = (at.y + deep[i + 1]) * sy }
        canvas.drawVertices(Canvas.VertexMode.TRIANGLES, spots.size, spots, 0, seen, 0, null, 0, order, 0, order.size, bend)
    }

    /** A malha da borda: anéis de fora para dentro; cada ponto olha para um lugar mais fundo do que onde está. */
    private fun build(w: Float, h: Float, r: Float, level: Float) {
        val wide = min(min(w, h) * 0.46f, max(r, 12f) * lerp(0.55f, 1.05f, level)).coerceAtMost(max(r * 0.98f, 8f))
        val turns = 10; val sides = 8
        val n = ArrayList<FloatArray>()
        val centers = arrayOf(floatArrayOf(w - r, r, -90f), floatArrayOf(w - r, h - r, 0f), floatArrayOf(r, h - r, 90f), floatArrayOf(r, r, 180f))
        for (q in 0..3) {
            val (cx, cy, a0) = centers[q]
            for (i in 0..turns) { val a = (a0 + 90f * i / turns) * PI / 180; n += floatArrayOf(cx, cy, cos(a).toFloat(), sin(a).toFloat()) }
            // Entre dois cantos a borda é reta, mas a malha precisa de pontos no meio para dobrar por igual.
            val next = centers[(q + 1) % 4]; val a = (a0 + 90f) * PI / 180
            for (i in 1 until sides) { val f = i / sides.toFloat(); n += floatArrayOf(lerp(cx, next[0], f), lerp(cy, next[1], f), cos(a).toFloat(), sin(a).toFloat()) }
        }
        around = n.size
        val rings = 6
        spots = FloatArray(around * (rings + 1) * 2); deep = FloatArray(spots.size); seen = FloatArray(spots.size)
        val pull = wide * lerp(0.6f, 2.3f, level)
        for (j in 0..rings) for (i in 0 until around) {
            val (cx, cy, nx, ny) = n[i]
            val d = 0.8f + (wide - 0.8f) * j / rings
            val f = 1 - j / rings.toFloat()
            val s = d + pull * f * f
            val k = (j * around + i) * 2
            spots[k] = cx + nx * (r - d); spots[k + 1] = cy + ny * (r - d)
            deep[k] = cx + nx * (r - s); deep[k + 1] = cy + ny * (r - s)
        }
        order = ShortArray(rings * around * 6)
        var o = 0
        for (j in 0 until rings) for (i in 0 until around) {
            val a = j * around + i; val b = j * around + (i + 1) % around
            for (v in intArrayOf(a, b, a + around, b, b + around, a + around)) order[o++] = v.toShort()
        }
    }

    private fun white(a: Float) = Color.White.copy(alpha = a.coerceIn(0f, 1f)).toArgb()
    private fun lerp(a: Float, b: Float, k: Float) = a + (b - a) * k
}

/**
 * A superfície de janelas e blocos: lisa, translúcida ou de vidro líquido, conforme a intensidade escolhida. [strong] é para
 * onde há texto corrido.
 */
@Composable
fun Modifier.pane(corner: Dp, strong: Boolean = true, heat: Mola? = null): Modifier {
    val c = Fg.c
    val level = Fg.conf.glass / 100f
    val solid = LocalSolid.current
    val shape = RoundedCornerShape(corner)
    if (level <= 0f) return clip(shape).background(if (solid && strong) c.surface.copy(alpha = 0.985f) else if (strong) c.glass else c.glassLow)
        .then(if (strong) Modifier.border(1.dp, Brush.verticalGradient(listOf(if (c.dark) c.text.copy(alpha = 0.13f) else Color.White, c.line.copy(alpha = if (c.dark) 0.2f else 0.7f))), shape) else Modifier)
    val inside = LocalPane.current && !strong
    val backing = LocalBacking.current
    val lens = remember { Lens() }
    val at = remember { mutableStateOf(Offset.Zero) }
    val root = remember { mutableStateOf(Offset.Zero) }
    return onGloballyPositioned { val top = generateSequence(it) { x -> x.parentLayoutCoordinates }.last(); root.value = Offset(top.size.width.toFloat(), top.size.height.toFloat()); at.value = it.positionInRoot() }
        .drawBehind {
            // Em foco, a placa sai da frente do realce: a letra muda de cor contando com ele por baixo.
            val seen = 1f - (heat?.value?.coerceIn(0f, 1f) ?: 0f)
            if (seen < 0.01f) return@drawBehind
            val canvas = drawContext.canvas.nativeCanvas
            val layer = if (seen < 0.99f) canvas.saveLayerAlpha(0f, 0f, size.width, size.height, (seen * 255).toInt()) else -1
            with(lens) { paint(if (inside) null else backing.value, at.value, root.value, corner.toPx(), level, strong, c, inside) }
            if (layer >= 0) canvas.restoreToCount(layer)
        }.clip(shape)
}

/** Copia, encolhe, borra bem e acalma as cores: o que o vidro mostra não precisa de detalhe, e nunca disputa com o texto. */
fun frost(source: Bitmap, blur: Int = 60): Backing {
    // Com pouco desfoque, a cópia é maior, para o vidro parecer transparente de verdade. Com muito, a menor basta.
    val w = if (blur < 35) 640 else 384; val h = w * 9 / 16
    val soften = (blur * 0.14f * w / 384f).toInt()
    val soft = if (Build.VERSION.SDK_INT >= 26 && source.config == Bitmap.Config.HARDWARE) source.copy(Bitmap.Config.ARGB_8888, false) else source
    val small = Bitmap.createScaledBitmap(soft, w, h, true)
    val px = IntArray(w * h).also { small.getPixels(it, 0, w, 0, 0, w, h) }
    val other = IntArray(px.size)
    if (soften > 0) repeat(2) { blur(px, other, w, h, soften); blur(other, px, h, w, soften) }
    val lows = FloatArray(Backing.COLS * Backing.ROWS) { 1f }; val highs = FloatArray(lows.size)
    for (i in px.indices) {
        val p = px[i]; val r = p shr 16 and 255; val g = p shr 8 and 255; val b = p and 255; val m = (r * 3 + g * 6 + b) / 10
        fun up(v: Int) = m + (v - m) * 3 / 4
        px[i] = (0xFF shl 24) or (up(r) shl 16) or (up(g) shl 8) or up(b)
        val cell = (i / w) * Backing.ROWS / h * Backing.COLS + (i % w) * Backing.COLS / w; val v = m / 255f
        if (v < lows[cell]) lows[cell] = v
        if (v > highs[cell]) highs[cell] = v
    }
    val out = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    return Backing(if (Build.VERSION.SDK_INT >= 26) out.copy(Bitmap.Config.HARDWARE, false) ?: out else out, lows, highs)
}

/** Média corrida numa direção, devolvendo a imagem transposta: duas passadas cobrem as duas direções. */
private fun blur(from: IntArray, to: IntArray, w: Int, h: Int, r: Int) {
    val n = 2 * r + 1
    for (y in 0 until h) {
        var a = 0; var b = 0; var c = 0
        for (x in -r..r) { val p = from[y * w + x.coerceIn(0, w - 1)]; a += p shr 16 and 255; b += p shr 8 and 255; c += p and 255 }
        for (x in 0 until w) {
            to[x * h + y] = (0xFF shl 24) or (a / n shl 16) or (b / n shl 8) or c / n
            val i = from[y * w + (x + r + 1).coerceAtMost(w - 1)]; val o = from[y * w + (x - r).coerceAtLeast(0)]
            a += (i shr 16 and 255) - (o shr 16 and 255); b += (i shr 8 and 255) - (o shr 8 and 255); c += (i and 255) - (o and 255)
        }
    }
}
