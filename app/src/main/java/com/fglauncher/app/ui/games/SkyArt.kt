package com.fglauncher.app.ui.games

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import com.fglauncher.app.games.Flight
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * O cenário e os bichos do voo do tucano: o cerrado, com chapadas ao longe, buritis e ninhos de guaxe. Tudo é traçado aqui, sem
 * nenhum arquivo de imagem. As medidas são as do jogo, 960 por 540, e o desenho se amplia para a tela que houver.
 * @param k quantos pontos da tela valem uma medida do jogo.
 */
class SkyArt(private val k: Float) {
    /** As cores do dia, de quatro em quatro horas do cenário: o alto do céu, o horizonte, as serras, o campo e a luz sobre as coisas. */
    private class Hour(val high: Color, val low: Color, val far: Color, val mid: Color, val light: Color, val stars: Float)
    private val hours = listOf(
        Hour(Color(0xFF3E9BD6), Color(0xFFC9ECF2), Color(0xFF8FB7C9), Color(0xFF6E9A66), Color(0xFFFFFFFF), 0f),
        Hour(Color(0xFF4A8CCB), Color(0xFFFBE3B4), Color(0xFFA9AFAF), Color(0xFF86924F), Color(0xFFFFF3DC), 0f),
        Hour(Color(0xFF6C4A8E), Color(0xFFFF9A5A), Color(0xFF9A5A78), Color(0xFF6B4552), Color(0xFFFFC9A0), 0.08f),
        Hour(Color(0xFF0B1233), Color(0xFF34407A), Color(0xFF232C5C), Color(0xFF161D3F), Color(0xFF8894CC), 1f),
        Hour(Color(0xFF0D1638), Color(0xFF2E3B73), Color(0xFF20295A), Color(0xFF141B3C), Color(0xFF8894CC), 1f),
        Hour(Color(0xFF5566B0), Color(0xFFF7B8A8), Color(0xFF8E86AE), Color(0xFF5E6474), Color(0xFFF0D6E0), 0.12f),
    )
    private fun hour(day: Float): Hour {
        val at = day * hours.size; val i = at.toInt() % hours.size; val a = hours[i]; val b = hours[(i + 1) % hours.size]
        // Cada hora se demora e a passagem é rápida, como um fim de tarde de verdade.
        val t = ((at - at.toInt() - 0.45f) / 0.55f).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
        return Hour(mix(a.high, b.high, t), mix(a.low, b.low, t), mix(a.far, b.far, t), mix(a.mid, b.mid, t), mix(a.light, b.light, t), a.stars + (b.stars - a.stars) * t)
    }

    // ---- Figuras prontas ----

    private val shelf = ArrayList<Lazy<Cel>>()
    /** Cada figura só é desenhada quando alguém precisa dela: quem quer só o tucano não espera pelo cenário. */
    private fun made(w: Float, h: Float, k: Float, draw: DrawScope.() -> Unit) = lazy { Cel(w, h, k, draw) }.also { shelf += it }
    /** Desenha todas de uma vez, fora da linha principal, para o voo já começar liso. */
    fun warm() = shelf.forEach { it.value }

    private val far by made(1_280f, 190f, k) {
        // Chapadas: topo reto, encosta quebrada. A faixa emenda nela mesma.
        val p = Path().apply {
            moveTo(0f, 190f); lineTo(0f, 120f)
            for ((x, y) in listOf(60f to 118f, 84f to 66f, 100f to 60f, 238f to 58f, 252f to 68f, 274f to 112f, 330f to 124f, 372f to 120f, 396f to 82f, 420f to 78f, 486f to 80f, 500f to 116f, 560f to 130f, 640f to 126f, 668f to 60f, 676f to 40f, 690f to 36f, 846f to 34f, 862f to 44f, 872f to 84f, 890f to 92f, 940f to 94f, 958f to 122f, 1_020f to 130f, 1_080f to 104f, 1_096f to 92f, 1_150f to 90f, 1_166f to 108f, 1_220f to 124f, 1_280f to 120f)) lineTo(x, y)
            lineTo(1_280f, 190f); close()
        }
        drawPath(p, Color.White)
    }
    private val near by made(1_160f, 130f, k) {
        // Morro baixo com árvores tortas e cupinzeiros.
        val hill = Path().apply { moveTo(0f, 130f); lineTo(0f, 92f); cubicTo(150f, 62f, 260f, 74f, 380f, 88f); cubicTo(520f, 104f, 640f, 66f, 780f, 74f); cubicTo(920f, 82f, 1_020f, 108f, 1_160f, 92f); lineTo(1_160f, 130f); close() }
        drawPath(hill, Color.White)
        val luck = Random(4)
        for (x in listOf(48f, 170f, 236f, 418f, 566f, 640f, 742f, 905f, 1_012f, 1_094f)) {
            val y = 88f + 8f * sin(x / 90f); val h = 26f + luck.nextFloat() * 20f; val lean = (luck.nextFloat() - 0.5f) * 16f
            drawPath(Path().apply { moveTo(x, y + 8); quadraticTo(x + lean, y - h * 0.4f, x + lean * 0.4f, y - h) }, Color.White, style = Stroke(3.4f, cap = StrokeCap.Round))
            drawLine(Color.White, Offset(x + lean * 0.6f, y - h * 0.5f), Offset(x + lean + 11f, y - h * 0.9f), 2.4f, StrokeCap.Round)
            for (j in 0..5) drawCircle(Color.White, 7f + luck.nextFloat() * 6f, Offset(x + lean * 0.4f + (luck.nextFloat() - 0.5f) * 36f, y - h - luck.nextFloat() * 10f))
        }
        for (x in listOf(320f, 500f, 850f)) drawPath(Path().apply { val y = 92f; moveTo(x - 8, y + 6); cubicTo(x - 7, y - 14, x - 3, y - 22, x, y - 22); cubicTo(x + 4, y - 22, x + 8, y - 10, x + 9, y + 6); close() }, Color.White)
    }
    private val soil by made(640f, 84f, k) {
        drawRect(Brush.verticalGradient(listOf(Color(0xFFC4683A), Color(0xFF8E4326)), 20f, 84f), Offset(0f, 20f), Size(640f, 64f))
        val luck = Random(9)
        for (i in 0..46) drawOval(Color(0xFF6E311C).copy(alpha = 0.25f + luck.nextFloat() * 0.3f), Offset(luck.nextFloat() * 620f, 38f + luck.nextFloat() * 44f), Size(6f + luck.nextFloat() * 16f, 2f + luck.nextFloat() * 3f))
        drawRect(Color(0xFF9A8A36), Offset(0f, 17f), Size(640f, 8f)); drawRect(Color(0xFF6F6A2A), Offset(0f, 24f), Size(640f, 3f))
        // Capim dourado, em tufos.
        for (i in 0..150) {
            val x = i * 640f / 151 + luck.nextFloat() * 3f; val h = 7f + luck.nextFloat() * 13f; val lean = (luck.nextFloat() - 0.3f) * 9f
            drawPath(Path().apply { moveTo(x, 23f); quadraticTo(x + lean * 0.2f, 23f - h * 0.6f, x + lean, 23f - h) }, mix(Color(0xFFE7B93C), Color(0xFF9DA33C), luck.nextFloat()), style = Stroke(1.7f, cap = StrokeCap.Round))
        }
    }

    /** A copa do buriti: folhas em leque, como mãos abertas. O pé dela é o topo do tronco, no meio, em y = 92. */
    private val crown by made(176f, 132f, k) {
        val foot = Offset(88f, 90f)
        fun fan(angle: Float, reach: Float, tone: Color) {
            val a = angle * PI.toFloat() / 180; val hand = foot + Offset(cos(a) * reach, sin(a) * reach + 10f * abs(cos(a)))
            drawLine(Color(0xFF7D8B3A), foot, hand, 3f, StrokeCap.Round)
            for (i in -4..4) {
                val b = a + i * 0.27f; val l = 34f - abs(i) * 2.4f; val tip = hand + Offset(cos(b) * l, sin(b) * l + 5f + abs(i) * 1.3f)
                val side = Offset(-sin(b), cos(b)) * 4.4f; val mid = hand + Offset(cos(b) * l * 0.5f, sin(b) * l * 0.5f + 1f)
                drawPath(Path().apply { moveTo(hand.x, hand.y); lineTo(mid.x + side.x, mid.y + side.y); lineTo(tip.x, tip.y); lineTo(mid.x - side.x, mid.y - side.y); close() }, if (i % 2 == 0) tone else mix(tone, Color.Black, 0.14f))
            }
        }
        // Folhas secas pendentes, depois as do fundo e as da frente.
        for (x in listOf(-15f, -6f, 5f, 14f)) drawPath(Path().apply { moveTo(88f + x * 0.4f, 88f); quadraticTo(88f + x * 1.4f, 98f, 88f + x * 1.1f, 122f) }, Color(0xFFA27A3C), style = Stroke(5f, cap = StrokeCap.Round))
        for (a in listOf(-168f, -12f)) fan(a, 44f, Color(0xFF2F6B3A))
        for (a in listOf(-138f, -42f, -90f)) fan(a, 46f, Color(0xFF3B8346))
        for (a in listOf(-114f, -64f)) fan(a, 38f, Color(0xFF58A352))
        for ((x, y) in listOf(-11f to 6f, -4f to 10f, 5f to 8f, 11f to 4f)) drawCircle(Color(0xFFB4512B), 4.6f, foot + Offset(x, y))
        for ((x, y) in listOf(-11f to 6f, 5f to 8f)) drawCircle(Color(0xFFE08A55), 1.7f, foot + Offset(x - 1.2f, y - 1.4f))
    }
    private val trunk by made(38f, 120f, k) {
        drawRect(Brush.horizontalGradient(listOf(Color(0xFF6A5240), Color(0xFFB79A7B), Color(0xFFCDB394), Color(0xFF8A6E55), Color(0xFF5A4434))), Offset.Zero, Size(38f, 120f))
        for (i in 0..5) { drawRect(Color(0xFF4A3628).copy(alpha = 0.55f), Offset(0f, i * 20f + 4f), Size(38f, 2.2f)); drawRect(Color.White.copy(alpha = 0.13f), Offset(0f, i * 20f + 6.4f), Size(38f, 2f)) }
    }
    /** O galho do alto da tela, com folhas; os ninhos pendem dele. */
    private val bough by made(190f, 54f, k) {
        drawPath(Path().apply { moveTo(-4f, 8f); quadraticTo(60f, 26f, 100f, 14f); quadraticTo(150f, 0f, 194f, 12f) }, Color(0xFF5B4330), style = Stroke(9f, cap = StrokeCap.Round))
        val luck = Random(21)
        for (i in 0..38) { val x = luck.nextFloat() * 180f + 4f; val y = 6f + luck.nextFloat() * 28f; rotate(luck.nextFloat() * 150f - 75f, Offset(x, y)) { drawOval(mix(Color(0xFF2E6A38), Color(0xFF6DB255), luck.nextFloat()), Offset(x - 11f, y - 5f), Size(22f, 10f)) } }
    }
    /** Um ninho de guaxe: uma meia comprida de palha trançada. O pescoço estica até o galho. */
    private val nest by made(46f, 104f, k) {
        val p = Path().apply { moveTo(17f, 0f); cubicTo(17f, 30f, 3f, 44f, 2f, 70f); cubicTo(1f, 92f, 10f, 103f, 23f, 103f); cubicTo(36f, 103f, 45f, 92f, 44f, 70f); cubicTo(43f, 44f, 29f, 30f, 29f, 0f); close() }
        drawPath(p, Brush.horizontalGradient(listOf(Color(0xFF7A5A2C), Color(0xFFD9B66C), Color(0xFFB98F47), Color(0xFF6B4C24))))
        clipPath(p) { for (i in 0..24) { val y = i * 5.2f - 8f; drawLine(Color(0xFF5E421D).copy(alpha = 0.42f), Offset(0f, y), Offset(46f, y + 13f), 1.3f); drawLine(Color(0xFFF2DCA0).copy(alpha = 0.30f), Offset(0f, y + 13f), Offset(46f, y), 1.1f) } }
        drawOval(Color(0xFF2A1A0C), Offset(14f, 58f), Size(17f, 21f)); drawOval(Color(0xFF8A6630), Offset(12f, 56f), Size(21f, 25f), style = Stroke(2.6f))
        for (i in 0..6) { val x = 8f + i * 5f; drawLine(Color(0xFFCDA85E), Offset(x, 98f), Offset(x + (i - 3) * 1.4f, 104f), 1.4f, StrokeCap.Round) }
    }
    private val neck by made(12f, 40f, k) { drawRect(Brush.horizontalGradient(listOf(Color(0xFF7A5A2C), Color(0xFFD9B66C), Color(0xFF6B4C24))), Offset.Zero, Size(12f, 40f)); for (i in 0..8) drawLine(Color(0xFF5E421D).copy(alpha = 0.5f), Offset(0f, i * 5f - 3f), Offset(12f, i * 5f + 3f), 1.2f) }
    private val chick by made(26f, 26f, k) { drawCircle(Color(0xFF1B1512), 9f, Offset(12f, 14f)); drawPath(Path().apply { moveTo(17f, 9f); lineTo(26f, 13f); lineTo(17f, 17f); close() }, Color(0xFFE9D58A)); drawCircle(Color(0xFF6BC4F0), 3.2f, Offset(14f, 12f)); drawCircle(Color.Black, 1.5f, Offset(14.4f, 12f)) }

    private val cloud by made(190f, 64f, k) { for ((x, y, r) in listOf(Triple(40f, 42f, 20f), Triple(72f, 30f, 28f), Triple(110f, 34f, 25f), Triple(146f, 44f, 17f))) drawCircle(Color.White, r, Offset(x, y)); drawRoundRect(Color.White, Offset(24f, 42f), Size(136f, 20f), CornerRadius(10f)) }
    private val stars by made(960f, 330f, k) { val luck = Random(77); for (i in 0..110) { val r = 0.6f + luck.nextFloat() * 1.3f; drawCircle(Color.White.copy(alpha = 0.35f + luck.nextFloat() * 0.65f), r, Offset(luck.nextFloat() * 960f, luck.nextFloat() * 320f)) }
        // O Cruzeiro do Sul, no lugar dele.
        for ((x, y, r) in listOf(Triple(720f, 60f, 2.6f), Triple(712f, 128f, 2.8f), Triple(684f, 88f, 2.4f), Triple(744f, 96f, 2.2f), Triple(730f, 110f, 1.4f))) drawCircle(Color.White, r, Offset(x, y)) }
    private val sun by made(220f, 220f, k) { drawCircle(Brush.radialGradient(listOf(Color(0xCCFFF3C4), Color(0x33FFE08A), Color(0x00FFE08A)), Offset(110f, 110f), 110f), 110f); drawCircle(Color(0xFFFFF0B8), 33f) }
    private val moon by made(180f, 180f, k) { drawCircle(Brush.radialGradient(listOf(Color(0x66DDE6FF), Color(0x00DDE6FF)), Offset(90f, 90f), 90f), 90f); drawCircle(Color(0xFFF1F0E2), 28f); for ((x, y, r) in listOf(Triple(80f, 82f, 6f), Triple(100f, 96f, 8f), Triple(96f, 74f, 4f), Triple(82f, 104f, 4f))) drawCircle(Color(0xFFD6D4C2), r, Offset(x, y)) }

    private val pequi by made(44f, 44f, k) {
        drawCircle(Color(0xFF5E8F2E), 17f, Offset(22f, 22f)); drawCircle(Color(0xFF86B843), 15f, Offset(22f, 22f)); drawCircle(Color(0xFFE9F0B8), 12.4f, Offset(22f, 22f))
        drawCircle(Brush.radialGradient(listOf(Color(0xFFFFE062), Color(0xFFF5A80C)), Offset(19f, 18f), 14f), 10.4f, Offset(22f, 22f)); drawOval(Color.White.copy(alpha = 0.75f), Offset(15.5f, 15f), Size(6f, 4f))
        drawPath(Path().apply { moveTo(22f, 6f); quadraticTo(24f, 1f, 29f, 2f) }, Color(0xFF6B4A26), style = Stroke(2.2f, cap = StrokeCap.Round))
    }
    private val coffee by made(56f, 44f, k) {
        drawOval(Color(0xFFD9CDBD), Offset(5f, 34f), Size(44f, 8f)); drawArc(Color(0xFFF7F1E8), -80f, 170f, false, Offset(33f, 14f), Size(17f, 15f), style = Stroke(4f, cap = StrokeCap.Round))
        drawPath(Path().apply { moveTo(9f, 10f); lineTo(42f, 10f); cubicTo(42f, 30f, 36f, 37f, 25.5f, 37f); cubicTo(15f, 37f, 9f, 30f, 9f, 10f); close() }, Brush.horizontalGradient(listOf(Color.White, Color(0xFFF3EADD), Color(0xFFCDBFAE)), 9f, 42f))
        drawOval(Color(0xFFE9DFD1), Offset(9f, 6f), Size(33f, 9f)); drawOval(Color(0xFF4A2511), Offset(11.5f, 7.4f), Size(28f, 6.2f)); drawOval(Color(0xFF8A5227), Offset(16f, 8.4f), Size(12f, 2.6f))
    }

    // ---- A cena ----

    /** Tudo o que há na cena, menos os números. [puff] são as penas soltas na batida; [hat], o chapéu; [flash], de 0 a 1, o clarão. */
    fun DrawScope.scene(f: Flight, hat: Int, puffs: List<Puff>) {
        val h = hour(f.day); val lamp = if (h.light == Color.White) null else ColorFilter.tint(h.light, BlendMode.Modulate)
        drawRect(Brush.verticalGradient(listOf(h.high, h.low), 0f, 430f), Offset.Zero, Size(Flight.WIDE, Flight.HIGH))
        if (h.stars > 0.01f) with(stars) { stamp(0f, 0f, alpha = h.stars) }
        // O sol cruza o céu de dia, e a lua, de noite.
        val s = (f.day + 0.08f) % 1f
        if (s < 0.56f) { val t = s / 0.56f; with(sun) { stamp(90f + 760f * t - 110f, 330f - 285f * sin(t * PI.toFloat()) - 110f) } } else { val t = (s - 0.56f) / 0.44f; with(moon) { stamp(90f + 760f * t - 90f, 330f - 270f * sin(t * PI.toFloat()) - 90f) } }
        for (i in 0..3) { val x = 1_180f - (f.far * 0.06f + f.time * 5f + i * 330f + 40f * i * i) % 1_400f; with(cloud) { stamp(x, 46f + (i * 67) % 130, w * (0.7f + 0.16f * i), this@with.h * (0.7f + 0.16f * i), 0.62f - 0.42f * h.stars, ColorFilter.tint(mix(Color.White, h.low, 0.35f))) } }
        for (g in f.guests) if (g.kind >= 2) guest(g, f, h.light)
        loop(far, f.far * 0.10f, 322f, ColorFilter.tint(h.far)); loop(near, f.far * 0.30f, 388f, ColorFilter.tint(h.mid))
        for (g in f.gates) gate(g, f.time, lamp)
        loop(soil, f.far, 462f, lamp)
        for (g in f.guests) if (g.kind < 2) guest(g, f, h.light)
        for (t in f.treats) treat(t, f.time)
        puffs.forEach { p -> puff(p) }
        if (f.turbo > 0f) for (i in 0..9) { val x = (Flight.WIDE - (f.time * (1_500f + 160f * i) + i * 227f) % 1_300f); drawLine(Color.White.copy(alpha = 0.32f), Offset(x, 40f + (i * 97) % 430), Offset(x + 90f, 40f + (i * 97) % 430), 2.4f, StrokeCap.Round) }
        val blink = f.ghost > 0f && f.turbo <= 0f && (f.time * 9).toInt() % 2 == 0
        translate(Flight.AT, f.y) { rotate(f.tilt, Offset.Zero) { toucan(f.wing, hat, mix(h.light, Color.White, 0.6f), f.turbo > 0f, f.phase == Flight.Phase.DOWN || f.phase == Flight.Phase.FALLING, if (blink) 0.45f else 1f, f.time) } }
    }

    private fun DrawScope.loop(c: Cel, shift: Float, y: Float, filter: ColorFilter?) { var x = -(shift % c.w); while (x < Flight.WIDE) { with(c) { stamp(x, y, w + 1f, filter = filter) }; x += c.w } }

    private fun DrawScope.gate(g: Flight.Gate, time: Float, lamp: ColorFilter?) {
        val sway = g.bend * sin(time * 26f) * 9f + g.bend * 16f
        // O buriti: tronco do chão até o vão, e a copa por cima dele.
        rotate(sway, Offset(g.x, Flight.FLOOR)) {
            var y = g.foot + 56f; while (y < Flight.FLOOR + 4f) { val t = min(120f, Flight.FLOOR + 6f - y); with(trunk) { if (t < 119f) clip(g.x - 19f, y, 38f, t) { stamp(g.x - 19f, y, filter = lamp) } else stamp(g.x - 19f, y, filter = lamp) }; y += 120f }
            val s = 0.92f + (g.look % 5) * 0.03f; val flip = if (g.look % 2 == 0) 1f else -1f
            scale(flip, 1f, Offset(g.x, 0f)) { with(crown) { stamp(g.x - 88f * s, g.foot + 4f - 26f * s, w * s, this@with.h * s, filter = lamp) } }
        }
        // Do alto, o galho com os ninhos: o do meio desce até o vão, os vizinhos param antes.
        rotate(-sway * 0.7f + sin(time * 1.4f + g.look) * 1.1f, Offset(g.x, 0f)) {
            fun hang(x: Float, end: Float, s: Float) { val top = end - 104f * s; if (top > 0f) with(neck) { stamp(x - 6f * s, 0f, 12f * s, top + 2f, filter = lamp) }; with(nest) { stamp(x - 23f * s, top, w * s, this@with.h * s, filter = lamp) } }
            hang(g.x - 39f, max(66f, g.top * 0.62f), 0.74f); if (g.top > 130f) hang(g.x + 37f, g.top * 0.76f, 0.80f)
            hang(g.x, g.top, 1f)
            if (g.look % 3 == 0) with(chick) { stamp(g.x - 11f, g.top - 48f + 2f * sin(time * 5f), filter = lamp) }
            with(bough) { stamp(g.x - 95f, -16f, filter = lamp) }
        }
    }

    private inline fun DrawScope.clip(x: Float, y: Float, w: Float, h: Float, block: DrawScope.() -> Unit) { drawContext.canvas.save(); drawContext.canvas.clipRect(x, y, x + w, y + h); block(); drawContext.canvas.restore() }

    private fun DrawScope.treat(t: Flight.Treat, time: Float) {
        val up = t.taken * 90f; val a = if (t.taken > 0f) (1 - t.taken * 2).coerceIn(0f, 1f) else 1f; val s = 1f + t.taken * 1.6f + 0.05f * sin(time * 5 + t.x * 0.02f); val y = t.y - up + 4f * sin(time * 3.4f + t.y)
        if (t.taken == 0f) drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.42f), Color.Transparent), Offset(t.x, y), 34f), 34f, Offset(t.x, y))
        val c = if (t.kind == Flight.Prize.PEQUI) pequi else coffee
        with(c) { stamp(t.x - w * s / 2, y - h * s / 2, w * s, h * s, a) }
        if (t.kind == Flight.Prize.COFFEE && t.taken == 0f) for (i in 0..2) { val u = (time * 0.7f + i * 0.33f) % 1f; drawPath(Path().apply { val x = t.x - 10f + i * 8f; val b = y - 18f - u * 20f; moveTo(x, b); quadraticTo(x + 5f, b - 6f, x, b - 12f) }, Color.White.copy(alpha = 0.7f * (1 - u)), style = Stroke(2.2f, cap = StrokeCap.Round)) }
    }

    /** As visitas: uma seriema correndo, uma capivara tranquila, uma pipa e, porque é o Brasil, um disco voador. */
    private fun DrawScope.guest(g: Flight.Guest, f: Flight, light: Color) {
        fun tone(c: Color) = Color(c.red * light.red, c.green * light.green, c.blue * light.blue, c.alpha)
        when (g.kind) {
            0 -> translate(g.x, 478f) {
                val s = g.age * 15f; val leg = tone(Color(0xFFD0603A))
                for (o in listOf(0f, PI.toFloat())) { val a = sin(s + o); drawLine(leg, Offset(0f, -30f), Offset(a * 8f - 2f, -14f), 2.6f, StrokeCap.Round); drawLine(leg, Offset(a * 8f - 2f, -14f), Offset(a * 15f, -1f + min(0f, cos(s + o)) * 8f), 2.2f, StrokeCap.Round) }
                val bob = sin(s * 2) * 1.4f; val coat = tone(Color(0xFFA08C76))
                drawPath(Path().apply { moveTo(12f, -44f + bob); quadraticTo(34f, -46f + bob, 42f, -36f + bob); quadraticTo(26f, -34f + bob, 12f, -32f + bob); close() }, tone(Color(0xFF7A6654)))
                drawOval(coat, Offset(-16f, -50f + bob), Size(34f, 21f)); drawLine(coat, Offset(-11f, -42f + bob), Offset(-19f, -66f + bob), 7f, StrokeCap.Round); drawCircle(coat, 6.4f, Offset(-20f, -69f + bob))
                for (i in 0..3) drawLine(tone(Color(0xFF6B5847)), Offset(-22f + i * 2, -75f + bob), Offset(-26f + i * 5f, -86f + bob + i), 1.5f, StrokeCap.Round)
                drawPath(Path().apply { moveTo(-25f, -71f + bob); lineTo(-37f, -66f + bob); lineTo(-25f, -65f + bob); close() }, tone(Color(0xFFD5482C))); drawCircle(Color(0xFFF7E37A), 2f, Offset(-22f, -70f + bob)); drawCircle(Color.Black, 1f, Offset(-22.3f, -70f + bob))
            }
            1 -> translate(g.x, 480f) {
                val coat = tone(Color(0xFF8E5E38)); val dark = tone(Color(0xFF6A4326)); val nod = sin(g.age * 2f) * 1.5f
                for (x in listOf(-22f, -8f, 14f, 24f)) drawRoundRect(dark, Offset(x, -14f), Size(8f, 15f), CornerRadius(3f))
                drawRoundRect(coat, Offset(-32f, -44f), Size(68f, 34f), CornerRadius(19f)); drawRoundRect(coat, Offset(-54f, -56f + nod), Size(36f, 25f), CornerRadius(9f)); drawRoundRect(dark, Offset(-55f, -47f + nod), Size(11f, 14f), CornerRadius(5f))
                drawCircle(dark, 4.4f, Offset(-25f, -56f + nod)); drawLine(Color(0xFF1C120A), Offset(-40f, -50f + nod), Offset(-35f, -50f + nod), 2f, StrokeCap.Round)
                // Uma laranja na cabeça, com toda a calma.
                drawCircle(tone(Color(0xFFF39A1E)), 7.4f, Offset(-36f, -63.5f + nod)); drawCircle(tone(Color(0xFF3E7A35)), 2f, Offset(-35f, -70.5f + nod))
            }
            2 -> translate(g.x, 150f + 26f * sin(g.age * 1.3f)) {
                rotate(-14f + 9f * sin(g.age * 1.9f), Offset.Zero) {
                    drawPath(Path().apply { moveTo(0f, -30f); lineTo(24f, 0f); lineTo(0f, 36f); lineTo(-24f, 0f); close() }, tone(Color(0xFF1E9E5A))); drawPath(Path().apply { moveTo(0f, -30f); lineTo(24f, 0f); lineTo(0f, 0f); close() }, tone(Color(0xFFF7D038))); drawPath(Path().apply { moveTo(0f, 36f); lineTo(-24f, 0f); lineTo(0f, 0f); close() }, tone(Color(0xFFF7D038)))
                    drawCircle(tone(Color(0xFF2E57B0)), 7f, Offset(0f, 0f))
                    for (i in 0..7) { val y = 42f + i * 9f; val x = 7f * sin(g.age * 5f - i * 0.8f); drawRoundRect(tone(if (i % 2 == 0) Color(0xFFE5533D) else Color(0xFFFFF4E0)), Offset(x - 5f, y), Size(10f, 5f), CornerRadius(2f)) }
                }
            }
            else -> translate(g.x, 96f + 14f * sin(g.age * 2.1f)) {
                drawPath(Path().apply { moveTo(-16f, 10f); lineTo(16f, 10f); lineTo(44f, 180f); lineTo(-44f, 180f); close() }, Brush.verticalGradient(listOf(Color(0x77C8FFB8), Color(0x00C8FFB8)), 10f, 180f))
                drawArc(Color(0xCCBFE9F5), 180f, 180f, true, Offset(-18f, -20f), Size(36f, 36f)); drawCircle(Color(0xFF7BC96F), 6.4f, Offset(0f, -8f)); for (x in listOf(-2.6f, 2.6f)) drawOval(Color(0xFF14210F), Offset(x - 1.6f, -11f), Size(3.2f, 4.6f))
                drawOval(tone(Color(0xFFB9BFCB)), Offset(-42f, -6f), Size(84f, 21f)); drawOval(tone(Color(0xFF8D94A5)), Offset(-42f, 1f), Size(84f, 14f))
                for (i in 0..4) drawCircle(if (((g.age * 7).toInt() + i) % 3 == 0) Color(0xFFFFE36B) else Color(0xFF6B4B4B), 2.8f, Offset(-28f + i * 14f, 7f + 2.4f * (1 - abs(i - 2) / 2f)))
            }
        }
    }

    private fun DrawScope.puff(p: Puff) { val a = (1 - p.age / p.life).coerceIn(0f, 1f); translate(p.x, p.y) { rotate(p.turn, Offset.Zero) { if (p.feather) { drawOval(p.color.copy(alpha = a), Offset(-9f, -3f), Size(18f, 6f)); drawLine(Color.White.copy(alpha = a * 0.5f), Offset(-9f, 0f), Offset(9f, 0f), 0.8f) } else drawCircle(p.color.copy(alpha = a * p.color.alpha), p.size * (1 + p.age / p.life), Offset.Zero) } } }

    /**
     * O tucano-toco. O meio do corpo fica em 0, 0. [wing] é o tempo desde a última batida de asa.
     */
    fun DrawScope.toucan(wing: Float, hat: Int, light: Color = Color.White, turbo: Boolean = false, dizzy: Boolean = false, alpha: Float = 1f, time: Float = 0f) {
        fun tone(c: Color) = Color(c.red * light.red, c.green * light.green, c.blue * light.blue, alpha)
        val black = tone(Color(0xFF17141A)); val sheen = tone(Color(0xFF35304A)); val white = tone(Color(0xFFFDF7E6)); val orange = tone(Color(0xFFF58A1C)); val gold = tone(Color(0xFFFFC23A))
        if (turbo) for (i in 1..4) drawOval(Color(0xFFB9743A).copy(alpha = 0.20f - i * 0.04f), Offset(-30f - i * 17f, -13f), Size(52f, 28f))
        // Um fio de luz em volta separa o preto das penas do céu da noite.
        val rim = Color.White.copy(alpha = 0.34f * alpha)
        val tail = Path().apply { moveTo(-14f, -5f); lineTo(-47f, 1f); lineTo(-49f, 9f); lineTo(-14f, 8f); close() }
        drawPath(tail, rim, style = Stroke(3.4f, join = StrokeJoin.Round)); drawPath(tail, black); drawPath(Path().apply { moveTo(-12f, 5f); lineTo(-28f, 7f); lineTo(-25f, 12f); lineTo(-10f, 12f); close() }, tone(Color(0xFFD8372C))); drawOval(white, Offset(-25f, -8f), Size(12f, 9f))
        for (x in listOf(-5f, 2f)) drawLine(tone(Color(0xFF5B7C93)), Offset(x, 12f), Offset(x - 7f, 17f), 2.6f, StrokeCap.Round)
        val shape = Path().apply { moveTo(-20f, 2f); cubicTo(-18f, -14f, -2f, -18f, 4f, -20f); cubicTo(10f, -26f, 26f, -25f, 27f, -11f); cubicTo(28f, 2f, 20f, 15f, 2f, 15f); cubicTo(-10f, 15f, -20f, 12f, -20f, 2f); close() }
        drawPath(shape, rim, style = Stroke(3.4f)); drawPath(shape, black)
        // O peito branco, com um tom de creme.
        drawPath(Path().apply { moveTo(26f, -9f); cubicTo(20f, -14f, 11f, -9f, 11f, -1f); cubicTo(11f, 7f, 17f, 10f, 21f, 6f); cubicTo(26f, 1f, 28f, -4f, 26f, -9f); close() }, Brush.verticalGradient(listOf(white, tone(Color(0xFFFFE9A8))), -12f, 9f))
        // O bico: enorme, laranja, com a ponta preta.
        val beak = Path().apply { moveTo(24f, -19f); cubicTo(40f, -25f, 60f, -19f, 66f, -2f); cubicTo(67f, 2f, 63f, 4f, 60f, 1f); cubicTo(50f, -3f, 36f, 0f, 25f, -1f); close() }
        drawPath(beak, rim, style = Stroke(3f, join = StrokeJoin.Round)); drawPath(beak, Brush.verticalGradient(listOf(gold, orange, tone(Color(0xFFDD5F12))), -23f, 2f))
        clipPath(beak) { drawOval(black, Offset(51f, -14f), Size(24f, 26f)); drawRect(black, Offset(22f, -26f), Size(5f, 32f)); drawPath(Path().apply { moveTo(26f, -9f); quadraticTo(44f, -12f, 58f, -5f) }, tone(Color(0xFFB4490C)), style = Stroke(1.5f)) }
        drawPath(Path().apply { moveTo(31f, -17f); quadraticTo(43f, -20f, 51f, -14f) }, Color.White.copy(alpha = 0.55f * alpha), style = Stroke(2.6f, cap = StrokeCap.Round))
        // O olho, com a pele laranja em volta e o anel azul.
        drawCircle(orange, 7.2f, Offset(17f, -13f)); drawCircle(tone(Color(0xFF3D8FE0)), 5f, Offset(17f, -13f))
        if (dizzy) for (r in listOf(45f, 135f)) rotate(r, Offset(17f, -13f)) { drawLine(Color(0xFF101010).copy(alpha = alpha), Offset(13.4f, -13f), Offset(20.6f, -13f), 2f, StrokeCap.Round) }
        else { drawCircle(Color(0xFF0C0C10).copy(alpha = alpha), 3.3f, Offset(17.6f, -13f)); drawCircle(Color.White.copy(alpha = alpha), 1.2f, Offset(18.8f, -14.4f)) }
        // A asa: sobe rápido na batida e volta devagar.
        val t = (wing / 0.34f).coerceIn(0f, 1f); val beatUp = if (turbo) sin(time * 40f) * 34f else if (wing < 0.34f) -58f * sin(PI.toFloat() * t) + 26f * t else 26f - 14f * min(1f, (wing - 0.34f) * 2)
        rotate(beatUp, Offset(4f, -5f)) {
            val w = Path().apply { moveTo(9f, -6f); cubicTo(6f, 4f, -8f, 11f, -31f, 9f); cubicTo(-26f, 5f, -28f, 3f, -33f, 1f); cubicTo(-24f, 0f, -25f, -3f, -29f, -5f); cubicTo(-14f, -5f, -4f, -12f, 9f, -6f); close() }
            drawPath(w, rim, style = Stroke(2.4f, join = StrokeJoin.Round)); drawPath(w, sheen); drawPath(Path().apply { moveTo(4f, -4f); quadraticTo(-8f, 2f, -24f, 1f) }, tone(Color(0xFF5A5478)), style = Stroke(1.6f, cap = StrokeCap.Round))
        }
        hat(hat, ::tone, alpha)
        if (dizzy) for (i in 0..2) { val a = time * 5f + i * 2.1f; star(Offset(16f + 17f * cos(a), -34f + 5f * sin(a)), 4.4f, Color(0xFFFFE36B)) }
    }

    fun DrawScope.star(at: Offset, r: Float, c: Color) = drawPath(Path().apply { for (i in 0..9) { val a = -PI / 2 + i * PI / 5; val q = if (i % 2 == 0) r else r * 0.45f; val x = at.x + (cos(a) * q).toFloat(); val y = at.y + (sin(a) * q).toFloat(); if (i == 0) moveTo(x, y) else lineTo(x, y) }; close() }, c)

    /** Os chapéus, na ordem de [Flight.HATS]: nenhum, de palha, boné, óculos escuros, de cangaceiro, coroa e capacete de astronauta. */
    private fun DrawScope.hat(kind: Int, tone: (Color) -> Color, alpha: Float) {
        when (kind) {
            1 -> rotate(-10f, Offset(14f, -22f)) {
                drawOval(tone(Color(0xFFC99A4B)), Offset(-9f, -28f), Size(47f, 11f)); drawOval(tone(Color(0xFFF0CC80)), Offset(-9f, -30f), Size(47f, 10f))
                drawPath(Path().apply { moveTo(2f, -25f); cubicTo(2f, -44f, 27f, -44f, 27f, -25f); quadraticTo(14f, -21f, 2f, -25f); close() }, tone(Color(0xFFE8BD69))); drawPath(Path().apply { moveTo(2f, -29f); quadraticTo(14f, -25f, 27f, -29f); lineTo(27f, -25f); quadraticTo(14f, -21f, 2f, -25f); close() }, tone(Color(0xFFC0392B)))
                for (i in 0..3) drawLine(tone(Color(0xFFB98A3E)), Offset(6f + i * 6f, -37f + abs(i - 1.5f) * 1.6f), Offset(5f + i * 6.4f, -31f), 1.1f)
            }
            2 -> { drawPath(Path().apply { moveTo(2f, -20f); cubicTo(1f, -38f, 26f, -38f, 26f, -20f); quadraticTo(14f, -25f, 2f, -20f); close() }, tone(Color(0xFF1E8E57))); drawPath(Path().apply { moveTo(3f, -22f); quadraticTo(-12f, -24f, -17f, -18f); quadraticTo(-8f, -16f, 3f, -19f); close() }, tone(Color(0xFF14663E))); drawCircle(tone(Color(0xFFF7D038)), 2f, Offset(14f, -33.5f)); star(Offset(17f, -27f), 4f, tone(Color(0xFFF7D038))) }
            3 -> { drawRoundRect(Color(0xFF0E0E12).copy(alpha = alpha), Offset(8f, -19f), Size(19f, 10.5f), CornerRadius(4f)); drawLine(Color(0xFF0E0E12).copy(alpha = alpha), Offset(9f, -16f), Offset(-4f, -17f), 2.4f, StrokeCap.Round); drawLine(Color.White.copy(alpha = 0.75f * alpha), Offset(12f, -16.5f), Offset(17f, -12f), 1.8f, StrokeCap.Round); drawRoundRect(tone(Color(0xFFD9A441)), Offset(8f, -19f), Size(19f, 10.5f), CornerRadius(4f), style = Stroke(1.2f)) }
            4 -> {
                drawPath(Path().apply { moveTo(-13f, -20f); cubicTo(-10f, -44f, 6f, -48f, 14f, -48f); cubicTo(24f, -48f, 38f, -43f, 41f, -20f); quadraticTo(14f, -31f, -13f, -20f); close() }, tone(Color(0xFF7A4A26))); drawPath(Path().apply { moveTo(-13f, -20f); quadraticTo(14f, -31f, 41f, -20f) }, tone(Color(0xFFE2B45A)), style = Stroke(2.6f, cap = StrokeCap.Round))
                star(Offset(14f, -36f), 5.6f, tone(Color(0xFFF6D37A))); for (x in listOf(0f, 28f)) drawCircle(tone(Color(0xFFF6D37A)), 2.6f, Offset(x, -31f)); drawLine(tone(Color(0xFF5E3417)), Offset(3f, -22f), Offset(7f, -3f), 1.6f)
            }
            5 -> { drawPath(Path().apply { moveTo(1f, -21f); lineTo(-2f, -39f); lineTo(7f, -31f); lineTo(13f, -43f); lineTo(19f, -31f); lineTo(28f, -39f); lineTo(26f, -21f); quadraticTo(14f, -26f, 1f, -21f); close() }, Brush.verticalGradient(listOf(tone(Color(0xFFFFE27A)), tone(Color(0xFFE09A1A))), -43f, -20f)); for ((x, y, c) in listOf(Triple(-2f, -40f, 0xFFE5484D), Triple(13f, -44f, 0xFF3D8FE0), Triple(28f, -40f, 0xFF2FAE66))) drawCircle(tone(Color(c)), 2.6f, Offset(x, y)); drawCircle(tone(Color(0xFFE5484D)), 2.2f, Offset(13f, -27f)) }
            6 -> { drawOval(Color(0x44BFE6FF), Offset(-9f, -40f), Size(82f, 50f)); drawOval(tone(Color(0xFFEDEFF5)), Offset(-9f, -40f), Size(82f, 50f), style = Stroke(3f)); drawArc(Color.White.copy(alpha = 0.8f * alpha), 200f, 60f, false, Offset(-2f, -34f), Size(66f, 38f), style = Stroke(3f, cap = StrokeCap.Round)); drawLine(tone(Color(0xFFB8BECC)), Offset(2f, -36f), Offset(-6f, -50f), 2f); drawCircle(tone(Color(0xFFE5484D)), 3f, Offset(-6.5f, -51f)) }
        }
    }
}

/** Uma pena, um grão de poeira ou uma faísca, que anda e some. */
class Puff(var x: Float, var y: Float, var sx: Float, var sy: Float, val color: Color, val life: Float, val size: Float = 3f, val feather: Boolean = false, val pull: Float = 260f) {
    var age = 0f; var turn = x * 7f % 360
    fun step(dt: Float): Boolean { age += dt; sy += pull * dt; if (feather) { sx *= 1 - 1.6f * dt; sy = min(sy, 60f); turn += 160f * dt }; x += sx * dt; y += sy * dt; return age < life }
}
