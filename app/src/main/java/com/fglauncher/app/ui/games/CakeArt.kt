package com.fglauncher.app.ui.games

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import com.fglauncher.app.games.Cake
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * O bolo, o beija-flor e a paisagem que passa enquanto se sobe: a festa no quintal, os telhados, as nuvens, os aviões e o espaço.
 * Tudo é traçado aqui, nas medidas do jogo: 960 por 540.
 * @param k quantos pontos da tela valem uma medida do jogo.
 */
class CakeArt(private val k: Float) {
    private val shelf = ArrayList<Lazy<Cel>>()
    private fun made(w: Float, h: Float, draw: DrawScope.() -> Unit) = lazy { Cel(w, h, k, draw) }.also { shelf += it }
    fun warm() = shelf.forEach { it.value }

    private val cakes = List(Cake.TASTES) { i -> made(Cake.FULL, Cake.HIGH + 12f) { taste(i) } }
    private val yard by made(960f, 620f) { yard() }
    private val roofs by made(960f, 300f) { roofs() }
    private val cloud by made(230f, 90f) { cloud() }
    private val balloon by made(110f, 160f) { translate(55f, 62f) { balloon() } }
    private val plane by made(200f, 70f) { translate(96f, 38f) { plane() } }
    private val moon by made(260f, 260f) { translate(130f, 130f) { moon() } }
    private val ring by made(200f, 120f) { translate(100f, 60f) { ringed() } }
    private val probe by made(130f, 70f) { translate(65f, 36f) { probe() } }
    private val stars by made(960f, 540f) { val l = Random(7); for (i in 0..150) drawCircle(Color.White.copy(alpha = 0.3f + l.nextFloat() * 0.7f), 0.7f + l.nextFloat() * 1.3f, Offset(l.nextFloat() * 960f, l.nextFloat() * 540f)) }

    fun DrawScope.scene(g: Cake, puffs: List<Puff>) {
        val up = g.rise / Cake.HIGH
        // O céu muda de cor com a altura: manhã, azul fundo e, lá em cima, noite.
        val (high, low) = sky(up); drawRect(Brush.verticalGradient(listOf(high, low)), Offset(-200f, 0f), Size(1_360f, 540f))
        val night = ((up - 52f) / 30f).coerceIn(0f, 1f); if (night > 0f) with(stars) { stamp(0f, 0f, alpha = night) }
        fun place(at: Float, share: Float) = 270f - (at - up) * Cake.HIGH * share
        // Cada coisa fica na altura dela; as de longe passam mais devagar.
        fun put(c: Cel, x: Float, at: Float, share: Float, alpha: Float = 1f) { val y = place(at, share); if (y > -c.h && y < 540f) with(c) { stamp(x, y, alpha = alpha) } }
        put(moon, 640f, 108f, 0.42f); put(ring, 90f, 122f, 0.5f)
        for (n in 0..3) put(ring, if (n % 2 == 0) 700f else 60f, 150f + n * 34f, 0.5f)
        val drift = g.time * 26f; put(probe, (drift * 1.6f) % 1_200f - 140f, 84f, 0.6f); put(plane, 1_060f - (drift * 5f) % 1_500f, 57f, 0.7f); put(plane, 1_060f - (drift * 4f + 600f) % 1_600f, 68f, 0.8f)
        for ((x, at, s) in SKY) put(cloud, (x + drift * s * 0.7f) % 1_240f - 230f, at, s, 0.92f)
        put(balloon, 700f + sin(g.time * 0.5f) * 16f, 33f, 0.75f); put(balloon, 110f + sin(g.time * 0.4f + 2) * 14f, 41f, 0.6f)
        val ground = g.rise * 0.8f; if (ground < 560f) with(roofs) { stamp(0f, 150f + g.rise * 0.55f) }
        if (g.rise < 700f) with(yard) { stamp(0f, -40f + g.rise) }

        // O bolo. O balanço de um corte passa de baixo para cima.
        translate(0f, BASE + g.rise) {
            val first = ((g.rise - 150f) / Cake.HIGH).toInt().coerceAtLeast(0)
            for (i in first until g.layers.size) { val l = g.layers[i]; val lean = sin(g.time * 9f - i * 0.4f) * g.sway * min(6f, (i - first) * 0.7f); layer(l.x + lean, i * Cake.HIGH, l.w, l.taste, l.from) }
            for (s in g.slices) translate(s.x, -s.y - Cake.HIGH / 2) { rotate(s.turn, Offset.Zero) { translate(-s.x, s.y + Cake.HIGH / 2) { layer(s.x, s.y, s.w, s.taste, s.from) } } }
            if (g.phase != Cake.Phase.OVER) {
                val e = g.drop.coerceIn(0f, 1f); val air = Cake.DROP * (1 - e * e); val y = g.height + air
                layer(g.x, y, g.w, g.taste, g.from)
                val held = !g.falling; val bx = g.x; val by = -g.height - Cake.DROP - Cake.HIGH - 44f + sin(g.time * 6f) * 3f - (if (held) 0f else e * 16f)
                if (held) for (s in listOf(-1f, 1f)) drawPath(Path().apply { moveTo(bx + 2f, by + 10f); quadraticTo(bx + s * g.w * 0.22f, by + 20f, bx + s * g.w * 0.42f, -y - Cake.HIGH + 3f) }, Color(0xFFF2E6D0), style = Stroke(2.2f, cap = StrokeCap.Round))
                translate(bx, by) { scale(g.way.toFloat(), 1f, Offset.Zero) { bird(g.time) } }
            }
            for (p in puffs) { val a = ((p.life - p.age) / p.life * 1.5f).coerceIn(0f, 1f); drawCircle(p.color.copy(alpha = a * p.color.alpha), p.size * (0.5f + 0.5f * a), Offset(p.x, p.y)) }
        }
    }

    private fun DrawScope.layer(x: Float, y: Float, w: Float, taste: Int, from: Float) {
        val l = x - w / 2; val t = -y - Cake.HIGH
        clipRect(l, t - 2f, l + w, t + Cake.HIGH + 12f) { with(cakes[taste].value) { stamp(l - from, t) } }
        // Onde a faca passou, aparece o miolo.
        val crumb = TONES[taste].third
        if (from > 0.5f) drawRect(crumb, Offset(l, t + 6f), Size(3.4f, Cake.HIGH - 7f)); if (from + w < Cake.FULL - 0.5f) drawRect(crumb, Offset(l + w - 3.4f, t + 6f), Size(3.4f, Cake.HIGH - 7f))
    }

    companion object {
        /** Onde fica o prato: a altura zero do bolo na tela. */
        const val BASE = 432f
        private val SKY = listOf(Triple(120f, 17f, 0.8f), Triple(760f, 21f, 0.6f), Triple(420f, 26f, 0.7f), Triple(980f, 30f, 0.9f), Triple(240f, 36f, 0.75f), Triple(640f, 40f, 0.6f), Triple(60f, 46f, 0.85f), Triple(880f, 51f, 0.7f), Triple(520f, 60f, 0.8f))
        private val HOURS = listOf(0f to (Color(0xFF6FC0DE) to Color(0xFFFCE8BE)), 14f to (Color(0xFF4FA6DA) to Color(0xFFD3EEF4)), 34f to (Color(0xFF3486CE) to Color(0xFFA8DAF2)), 56f to (Color(0xFF2A4FA0) to Color(0xFFF2A98C)), 76f to (Color(0xFF111A4A) to Color(0xFF4A3C82)), 100f to (Color(0xFF060A24) to Color(0xFF1C1B4C)))
        private fun sky(up: Float): Pair<Color, Color> { val i = HOURS.indexOfLast { it.first <= up }.coerceAtLeast(0); val a = HOURS[i]; val b = HOURS.getOrElse(i + 1) { a }; val t = if (b.first > a.first) (up - a.first) / (b.first - a.first) else 0f; return mix(a.second.first, b.second.first, t) to mix(a.second.second, b.second.second, t) }

        /** De cada sabor: a massa, a cobertura e o miolo. */
        private val TONES = listOf(
            Triple(Color(0xFFF3DDB0), Color(0xFFFFFBF2), Color(0xFFF9EBCB)), Triple(Color(0xFFF08BA6), Color(0xFFFFF3F4), Color(0xFFF9C3CF)), Triple(Color(0xFF6B3D24), Color(0xFF3A1E12), Color(0xFF9A6440)), Triple(Color(0xFFEE9A3E), Color(0xFF5A2E1A), Color(0xFFF9C27C)),
            Triple(Color(0xFFB4D67A), Color(0xFFF8FCE6), Color(0xFFD9EBB0)), Triple(Color(0xFFC23A48), Color(0xFFFFF4DC), Color(0xFFE27A7E)), Triple(Color(0xFFF7D154), Color(0xFFFFF4C2), Color(0xFFFCE79C)), Triple(Color(0xFF8A5AA8), Color(0xFFEBD8F6), Color(0xFFB994D0)),
        )

        /** Uma camada inteira, com a cobertura escorrendo sobre a debaixo. */
        internal fun DrawScope.taste(i: Int) {
            val (body, ice, crumb) = TONES[i]; val w = Cake.FULL; val h = Cake.HIGH; val luck = Random(i + 31)
            val box = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(Rect(0f, 0f, w, h + 1f), CornerRadius(8f))) }
            drawPath(box, Brush.verticalGradient(listOf(mix(body, Color.White, 0.10f), body, mix(body, Color.Black, 0.18f)), 0f, h))
            clipPath(box) {
                when (i) {
                    // Romeu e Julieta: goiabada e queijo, em faixas.
                    5 -> { drawRect(Color(0xFFFBEFC8), Offset(0f, 17f), Size(w, 7f)); drawRect(Color(0x22000000), Offset(0f, 24f), Size(w, 1.6f)) }
                    2 -> for (n in 0..90) { val o = Offset(luck.nextFloat() * w, 11f + luck.nextFloat() * 20f); rotate(luck.nextFloat() * 180f, o) { drawRoundRect(listOf(Color(0xFFE8C07A), Color(0xFF9A6038), Color(0xFF2A130A), Color(0xFFF6E3C0))[n % 4], o - Offset(3f, 1f), Size(6f, 2f), CornerRadius(1f)) } }
                    else -> for (n in 0..46) drawCircle(mix(body, if (n % 2 == 0) Color.White else Color.Black, 0.18f), 1f + luck.nextFloat() * 1.4f, Offset(luck.nextFloat() * w, 10f + luck.nextFloat() * 20f))
                }
                drawRect(Brush.horizontalGradient(0f to Color(0x33000000), 0.10f to Color.Transparent, 0.30f to Color(0x2EFFFFFF), 0.5f to Color.Transparent, 0.9f to Color.Transparent, 1f to Color(0x40000000)), Offset.Zero, Size(w, h))
            }
            // A cobertura, com pingos de tamanhos diferentes.
            val drip = Path().apply {
                moveTo(0f, 7f); quadraticTo(0f, 0f, 8f, 0f); lineTo(w - 8f, 0f); quadraticTo(w, 0f, w, 7f); var x = w; var n = 0
                while (x > 0f) { val s = min(x, 13f + luck.nextFloat() * 9f); val deep = if (n % 2 == 0) 6f + luck.nextFloat() * 3f else 11f + luck.nextFloat() * 9f; val m = x - s / 2; lineTo(x, 7f); cubicTo(x, deep + 5f, m + s * 0.30f, deep + 5f, m, deep + 5f); cubicTo(m - s * 0.30f, deep + 5f, x - s, deep + 5f, x - s, 7f); x -= s; n++ }
                close()
            }
            translate(0f, 1.6f) { drawPath(drip, Color(0x2A000000)) }; drawPath(drip, Brush.verticalGradient(listOf(mix(ice, Color.White, 0.25f), ice, mix(ice, Color.Black, 0.10f)), 0f, 22f)); drawLine(Color.White.copy(alpha = 0.55f), Offset(12f, 3f), Offset(w - 40f, 3f), 1.8f, StrokeCap.Round)
            // O enfeite de cada um.
            when (i) {
                1 -> for (x in 0..5) { val o = Offset(24f + x * 38f, 12f); drawPath(Path().apply { moveTo(o.x - 6f, o.y - 4f); quadraticTo(o.x, o.y - 8f, o.x + 6f, o.y - 4f); quadraticTo(o.x + 5f, o.y + 5f, o.x, o.y + 8f); quadraticTo(o.x - 5f, o.y + 5f, o.x - 6f, o.y - 4f); close() }, Color(0xFFDD2C40)); drawLine(Color(0xFF4F9A3C), o + Offset(-4f, -6f), o + Offset(4f, -6f), 2.4f, StrokeCap.Round); for (d in listOf(-2f to -1f, 2f to 0f, 0f to 3f)) drawCircle(Color(0xFFFBE3A0), 0.8f, o + Offset(d.first, d.second)) }
                4 -> for (x in 0..4) { val o = Offset(26f + x * 46f, 11f); drawCircle(Color(0xFF7DB83A), 7f, o); drawCircle(Color(0xFFE6F2B8), 5.4f, o); for (n in 0..5) drawLine(Color(0xFF9CC94E), o, o + Offset(cos(n * 1.047f) * 4.6f, sin(n * 1.047f) * 4.6f), 1.4f, StrokeCap.Round) }
                0 -> for (n in 0..70) { val o = Offset(luck.nextFloat() * w, luck.nextFloat() * 11f); rotate(luck.nextFloat() * 180f, o) { drawRoundRect(Color(0xFFE9DFC8), o - Offset(3.4f, 0.7f), Size(6.8f, 1.5f), CornerRadius(1f)) } }
                6 -> for (x in 0..11) for (r in 0..1) drawRoundRect(Color(0xFFF3B51E), Offset(10f + x * 19f + r * 8f, 3f + r * 5f), Size(6f, 5f), CornerRadius(2f))
                7 -> for (x in 0..6) for ((dx, dy) in listOf(-4f to 0f, 4f to 0f, 0f to 6f)) { drawCircle(Color(0xFF4A235E), 4f, Offset(22f + x * 33f + dx, 7f + dy)); drawCircle(Color(0x88FFFFFF), 1.1f, Offset(21f + x * 33f + dx, 6f + dy)) }
            }
        }

        /** O beija-flor, de lado, olhando para a direita. As asas são um borrão. */
        internal fun DrawScope.bird(time: Float) {
            val beat = sin(time * 58f)
            for (s in 0..2) { val a = -58f + beat * 34f + s * 13f; rotate(a, Offset(-3f, -4f)) { drawOval(Brush.horizontalGradient(listOf(Color(0xCC5FC7B4), Color(0x33BDEEE4)), -2f, 40f), Offset(-3f, -9f), Size(42f, 12f), alpha = 0.55f) } }
            drawPath(Path().apply { moveTo(-12f, 4f); lineTo(-36f, 12f); lineTo(-31f, 4f); lineTo(-38f, 0f); lineTo(-14f, -3f); close() }, Brush.linearGradient(listOf(Color(0xFF1E5F8E), Color(0xFF2A9A86)), Offset(-36f, 0f), Offset(-10f, 0f)))
            drawPath(Path().apply { moveTo(-16f, 2f); cubicTo(-12f, -12f, 4f, -15f, 12f, -13f); cubicTo(20f, -18f, 30f, -14f, 29f, -6f); cubicTo(28f, 2f, 20f, 3f, 16f, 5f); cubicTo(8f, 14f, -8f, 13f, -16f, 2f); close() }, Brush.linearGradient(listOf(Color(0xFF35C08A), Color(0xFF1C8FA0), Color(0xFF2C6BC0)), Offset(20f, -16f), Offset(-12f, 12f)))
            drawPath(Path().apply { moveTo(16f, 5f); cubicTo(22f, 2f, 27f, 0f, 28f, -5f); cubicTo(20f, -2f, 14f, -1f, 10f, 3f); close() }, Color(0xFFD9468A)); drawPath(Path().apply { moveTo(-8f, 7f); quadraticTo(4f, 12f, 13f, 6f); quadraticTo(4f, 5f, -8f, 7f); close() }, Color(0xCCF2F7EC))
            drawPath(Path().apply { moveTo(28f, -10f); quadraticTo(42f, -9f, 54f, -3f); quadraticTo(41f, -5f, 28f, -5f); close() }, Color(0xFF584D63)); drawCircle(Color(0xFF16121A), 3.1f, Offset(21f, -9f)); drawCircle(Color.White, 1.1f, Offset(22f, -10.2f))
            // O chapéu de confeiteiro.
            rotate(12f, Offset(16f, -15f)) { drawRoundRect(Color(0xFFFDFBF6), Offset(9f, -24f), Size(14f, 9f), CornerRadius(2f)); for ((x, r) in listOf(10f to 5f, 16f to 6.4f, 22f to 5f)) drawCircle(Color(0xFFFDFBF6), r, Offset(x, -27f)); drawLine(Color(0xFFD9D2C6), Offset(9f, -17f), Offset(23f, -17f), 1.4f) }
            for (i in 0 until 3) { val a = 0.7f + i * 0.25f; drawPath(Path().apply { val t = beat; moveTo(-2f, -5f); quadraticTo(-10f - i * 3f, -20f * a - 6f * t, -4f - i * 7f, -34f * a - 9f * t); quadraticTo(4f, -20f * a, 5f, -6f); close() }, Color(0x442F9FA8)) }
        }

        // ---- A paisagem ----

        /** O quintal da festa. O prato do bolo fica em y = 472 desta figura. */
        private fun DrawScope.yard() {
            val wall = 236f; drawRect(Brush.verticalGradient(listOf(Color(0xFFF1C27A), Color(0xFFE0A35C)), wall, 480f), Offset(0f, wall), Size(960f, 384f)); for (y in 0..5) for (x in 0..13) { val luck = Random(x * 7 + y); if (luck.nextInt(4) == 0) drawRoundRect(Color(0x22985A22), Offset(x * 72f + (y % 2) * 36f, wall + 26f + y * 34f), Size(66f, 28f), CornerRadius(3f)) }
            for (x in 0..12) { drawPath(Path().apply { val l = x * 78f - 10f; moveTo(l, wall + 6f); quadraticTo(l + 39f, wall - 22f, l + 78f, wall + 6f); close() }, Brush.verticalGradient(listOf(Color(0xFFD97A4C), Color(0xFFAE5432)), wall - 18f, wall + 6f)) }; drawRect(Color(0xFF9A4A2C), Offset(0f, wall + 3f), Size(960f, 7f))
            // Plantas, a bola e as bandeirinhas.
            for ((x, s) in listOf(60f to 1.2f, 884f to 1f, 806f to 0.7f)) for (i in 0..8) { val a = -PI.toFloat() * (0.12f + i * 0.095f); val tip = Offset(x + cos(a) * 92f * s, 470f + sin(a) * 124f * s); drawPath(Path().apply { moveTo(x, 474f); quadraticTo(x + cos(a) * 40f * s - 9f, 470f + sin(a) * 92f * s, tip.x, tip.y); quadraticTo(x + cos(a) * 40f * s + 10f, 470f + sin(a) * 74f * s, x, 474f); close() }, mix(Color(0xFF2F7A44), Color(0xFF7DB84E), i / 8f)) }
            val tones = listOf(Color(0xFFE5503E), Color(0xFFF6B32A), Color(0xFF3E9A6A), Color(0xFF3B78B8), Color(0xFFE58AA8), Color(0xFFFFF4DE))
            for ((n, y0) in listOf(116f, 176f).withIndex()) { drawPath(Path().apply { moveTo(-10f, y0); quadraticTo(480f, y0 + 120f, 970f, y0 - 14f) }, Color(0xFF7A6248), style = Stroke(2f)); for (i in 0..20) { val e = (i + 0.5f) / 21f; val x = 980f * e - 10f; val y = y0 * (1 - e) * (1 - e) + 2 * e * (1 - e) * (y0 + 120f) + e * e * (y0 - 14f); drawPath(Path().apply { moveTo(x - 13f, y); lineTo(x + 13f, y); lineTo(x + 13f, y + 31f); lineTo(x, y + 20f); lineTo(x - 13f, y + 31f); close() }, tones[(i * 5 + n) % tones.size]) } }
            for ((x, y, c) in listOf(Triple(724f, 326f, tones[0]), Triple(762f, 352f, tones[3]), Triple(748f, 296f, tones[1]), Triple(196f, 340f, tones[4]), Triple(160f, 312f, tones[2]))) { drawPath(Path().apply { moveTo(x, y + 26f); quadraticTo(x + 8f, y + 80f, x - 2f, y + 150f) }, Color(0x88FFFFFF), style = Stroke(1.6f)); drawOval(Brush.radialGradient(listOf(mix(c, Color.White, 0.45f), c, mix(c, Color.Black, 0.18f)), Offset(x - 8f, y - 10f), 36f), Offset(x - 21f, y - 25f), Size(42f, 51f)); drawPath(Path().apply { moveTo(x - 4f, y + 30f); lineTo(x, y + 25f); lineTo(x + 4f, y + 30f); close() }, c) }
            // A mesa, com a toalha xadrez, e o prato de pé.
            drawRoundRect(Color(0xFFFDF6E8), Offset(120f, 500f), Size(560f, 130f), CornerRadius(8f)); for (x in 0..13) for (y in 0..3) if ((x + y) % 2 == 0) drawRect(Color(0xAAE0604E), Offset(120f + x * 40f, 500f + y * 32f), Size(40f, 32f)); drawRect(Color(0x22000000), Offset(120f, 500f), Size(560f, 5f))
            drawOval(Color(0x33000000), Offset(320f, 498f), Size(160f, 14f)); drawPath(Path().apply { moveTo(386f, 480f); quadraticTo(392f, 494f, 360f, 503f); lineTo(440f, 503f); quadraticTo(408f, 494f, 414f, 480f); close() }, Brush.horizontalGradient(listOf(Color(0xFFB9D3DC), Color(0xFFF3FAFC), Color(0xFFA9C5CF)), 360f, 440f)); drawOval(Color(0xFFA9C5CF), Offset(256f, 468f), Size(288f, 19f)); drawOval(Brush.verticalGradient(listOf(Color(0xFFFCFFFF), Color(0xFFD3E4EA)), 464f, 480f), Offset(256f, 463f), Size(288f, 18f))
        }
        private fun DrawScope.roofs() {
            val haze = Color(0xFFDDEBE6)
            for (i in 0..11) { val l = Random(i + 2); val x = i * 88f - 20f; val h = 60f + l.nextFloat() * 90f; val c = mix(listOf(Color(0xFFE8B79A), Color(0xFFF0D6A0), Color(0xFFB9CFC0), Color(0xFFDDA08A))[i % 4], haze, 0.35f); drawRect(c, Offset(x, 200f - h), Size(92f, 200f)); drawPath(Path().apply { moveTo(x - 6f, 200f - h); lineTo(x + 46f, 172f - h); lineTo(x + 98f, 200f - h); close() }, mix(Color(0xFFB4664A), haze, 0.3f)); for (r in 0..1) for (n in 0..1) drawRoundRect(mix(Color(0xFF5E7F86), haze, 0.35f), Offset(x + 16f + n * 38f, 214f - h + r * 38f), Size(20f, 25f), CornerRadius(3f)) }
            val x = 640f; drawRect(mix(Color(0xFFF6EFE0), haze, 0.2f), Offset(x, 34f), Size(58f, 220f)); drawPath(Path().apply { moveTo(x - 5f, 34f); lineTo(x + 29f, -4f); lineTo(x + 63f, 34f); close() }, Color(0xFF5E8AA0)); drawCircle(Color(0xFFFFFFFF), 14f, Offset(x + 29f, 60f)); drawLine(Color(0xFF3A4650), Offset(x + 29f, 60f), Offset(x + 29f, 51f), 2f); drawLine(Color(0xFF3A4650), Offset(x + 29f, 60f), Offset(x + 36f, 63f), 2f)
        }
        private fun DrawScope.cloud() { for ((x, y, r) in listOf(Triple(50f, 58f, 25f), Triple(90f, 42f, 35f), Triple(136f, 46f, 31f), Triple(178f, 60f, 22f))) drawCircle(Color(0xFFDFEEF6), r, Offset(x, y + 4f)); for ((x, y, r) in listOf(Triple(50f, 56f, 23f), Triple(90f, 40f, 33f), Triple(136f, 44f, 29f), Triple(178f, 58f, 20f))) drawCircle(Color.White, r, Offset(x, y)); drawRoundRect(Color.White, Offset(30f, 52f), Size(168f, 27f), CornerRadius(14f)) }
        private fun DrawScope.balloon() {
            val all = Path().apply { moveTo(-13f, 56f); cubicTo(-50f, 22f, -50f, -56f, 0f, -56f); cubicTo(50f, -56f, 50f, 22f, 13f, 56f); close() }
            drawPath(all, Color(0xFFF6B32A)); clipPath(all) { for (i in -2..2) if (i % 2 != 0 || i == 0) drawPath(Path().apply { moveTo(i * 5f - 3f, 60f); quadraticTo(i * 34f - 10f, 0f, i * 9f - 4f, -60f); lineTo(i * 9f + 4f, -60f); quadraticTo(i * 34f + 10f, 0f, i * 5f + 3f, 60f); close() }, if (i == 0) Color(0xFF3E9A6A) else Color(0xFFE5503E)); drawRect(Brush.horizontalGradient(listOf(Color(0x44FFFFFF), Color.Transparent, Color(0x33000000)), -46f, 46f), Offset(-50f, -60f), Size(100f, 120f)) }
            for (x in listOf(-10f, 10f)) drawLine(Color(0xFF6A4A32), Offset(x, 55f), Offset(x * 0.9f, 72f), 1.8f); drawRoundRect(Brush.verticalGradient(listOf(Color(0xFFC08A52), Color(0xFF7E522E)), 71f, 90f), Offset(-12f, 71f), Size(24f, 19f), CornerRadius(4f)); drawCircle(Color(0xFF9A6238), 6f, Offset(0f, 68f)); for (s in listOf(-1f, 1f)) drawCircle(Color(0xFF7A4A28), 2f, Offset(s * 5f, 63f))
        }
        private fun DrawScope.plane() { drawPath(Path().apply { moveTo(-88f, -4f); cubicTo(-70f, -15f, 56f, -16f, 82f, -10f); lineTo(94f, -32f); lineTo(80f, -32f); lineTo(58f, -11f); lineTo(84f, 3f); cubicTo(40f, 14f, -64f, 14f, -88f, 5f); quadraticTo(-95f, 0f, -88f, -4f); close() }, Brush.verticalGradient(listOf(Color.White, Color(0xFFC6D2E0)), -18f, 14f)); drawPath(Path().apply { moveTo(-12f, 4f); lineTo(34f, 30f); lineTo(48f, 28f); lineTo(20f, 3f); close() }, Color(0xFF9DB0C6)); drawPath(Path().apply { moveTo(94f, -32f); lineTo(80f, -32f); lineTo(66f, -15f); lineTo(86f, -11f); close() }, Color(0xFF3E9A6A)); for (i in 0..11) drawCircle(Color(0xFF3B5A7E), 2.2f, Offset(-60f + i * 10f, -4f)); drawPath(Path().apply { moveTo(-86f, -5f); lineTo(-74f, -9f); lineTo(-72f, -4f); close() }, Color(0xFF3B5A7E)) }
        private fun DrawScope.moon() { drawCircle(Brush.radialGradient(listOf(Color(0x66FFF6D8), Color(0x00FFF6D8)), Offset.Zero, 130f), 130f, Offset.Zero); drawCircle(Brush.radialGradient(listOf(Color(0xFFFFFBEA), Color(0xFFE6DFC6), Color(0xFFB7AE98)), Offset(-24f, -26f), 130f), 84f, Offset.Zero); for ((x, y, r) in listOf(Triple(-30f, -20f, 17f), Triple(26f, -36f, 11f), Triple(34f, 20f, 21f), Triple(-22f, 34f, 13f), Triple(4f, 2f, 8f), Triple(-54f, 14f, 9f))) { drawCircle(Color(0x33706650), r, Offset(x, y)); drawCircle(Color(0x44FFFFFF), r, Offset(x + 1.6f, y + 2f), style = Stroke(1.6f)) } }
        private fun DrawScope.ringed() { fun ring(front: Boolean) { rotate(-16f, Offset.Zero) { drawArc(Color(0xFFE9C98A), if (front) 0f else 180f, 180f, false, Offset(-84f, -15f), Size(168f, 30f), style = Stroke(9f)); drawArc(Color(0xFFB98C52), if (front) 0f else 180f, 180f, false, Offset(-72f, -11f), Size(144f, 22f), style = Stroke(3f)) } }
            ring(false); drawCircle(Brush.radialGradient(listOf(Color(0xFFFFD9A0), Color(0xFFE08A5A), Color(0xFF8A3E4C)), Offset(-14f, -16f), 62f), 42f, Offset.Zero); ring(true) }
        private fun DrawScope.probe() { for (s in listOf(-1f, 1f)) { drawRect(Brush.verticalGradient(listOf(Color(0xFF4B7FD0), Color(0xFF23407E)), -14f, 14f), Offset(if (s < 0) -60f else 22f, -14f), Size(38f, 28f)); for (i in 1..3) drawLine(Color(0x88CFE2FF), Offset((if (s < 0) -60f else 22f) + i * 9.5f, -14f), Offset((if (s < 0) -60f else 22f) + i * 9.5f, 14f), 1.2f) }; drawRect(Color(0xFFC9C5C0), Offset(-24f, -2f), Size(48f, 4f)); drawRoundRect(Brush.verticalGradient(listOf(Color(0xFFF7E3A0), Color(0xFFC79A3E)), -16f, 16f), Offset(-14f, -16f), Size(28f, 32f), CornerRadius(4f)); drawArc(Color(0xFFF1F1EE), 180f, 180f, true, Offset(-11f, -30f), Size(22f, 18f)) }
    }
}

/** A capa: o bolo já alto, com uma camada chegando. */
internal fun DrawScope.slice() {
    val u = size.width / 280f; val h = size.height / u
    drawRect(Brush.verticalGradient(listOf(Color(0xFF4FA6DA), Color(0xFFFCE3C0))))
    scale(u, u, Offset.Zero) { with(CakeArt) {
        for ((x, y, r) in listOf(Triple(34f, 34f, 13f), Triple(52f, 28f, 17f), Triple(72f, 35f, 12f), Triple(226f, 70f, 11f), Triple(242f, 64f, 15f), Triple(260f, 71f, 10f))) drawCircle(Color.White.copy(alpha = 0.9f), r, Offset(x, y))
        fun put(i: Int, x: Float, y: Float, w: Float, from: Float) = clipRect(x, y - 2f, x + w, y + 46f) { translate(x - from, y) { taste(i) } }
        put(2, 66f, h - 8f, 150f, 30f); put(1, 70f, h - 40f, 142f, 34f); translate(116f, 27f) { scale(0.92f, 0.92f, Offset.Zero) { bird(0.42f) } }
        for (s in listOf(-1f, 1f)) drawPath(Path().apply { moveTo(118f, 36f); quadraticTo(118f + s * 30f, 42f, 118f + s * 58f, 54f) }, Color(0xFFF7EEDC), style = Stroke(1.8f, cap = StrokeCap.Round))
        put(3, 48f, 52f, 140f, 36f)
    } }
}
