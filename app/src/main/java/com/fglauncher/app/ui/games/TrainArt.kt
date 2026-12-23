package com.fglauncher.app.ui.games

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import com.fglauncher.app.games.Train
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * O mapa do trem: um campo cercado de nuvens, os passageiros à espera e o trem visto de cima. Tudo é traçado aqui, nas medidas
 * do jogo: 960 por 540, em casas de [C].
 * @param k quantos pontos da tela valem uma medida do jogo.
 */
class TrainArt(private val k: Float) {
    private val shelf = ArrayList<Lazy<Cel>>()
    private fun made(w: Float, h: Float, draw: DrawScope.() -> Unit) = lazy { Cel(w, h, k, draw) }.also { shelf += it }
    fun warm() = shelf.forEach { it.value }

    private val field = made(960f, 540f) { field() }
    private val mist = made(960f, 540f) { mist() }
    private val guests = List(Train.GUESTS) { i -> made(44f, 44f) { translate(22f, 23f) { guest(i) } } }
    private val rocks = List(4) { i -> made(60f, 76f) { translate(30f, 68f) { scale(0.70f, 0.70f, Offset.Zero) { with(CrossArt) { thing(i) } } } } }
    private val engine = made(56f, 44f) { translate(28f, 22f) { engine() } }
    private val wagons = List(WOOD.size) { i -> made(52f, 40f) { translate(26f, 20f) { car(WOOD[i]) } } }
    private val house = made(110f, 104f) { translate(11f, 96f) { house() } }
    private fun DrawScope.at(c: Lazy<Cel>, x: Float, y: Float, alpha: Float = 1f) = with(c.value) { stamp(x, y, alpha = alpha) }

    private fun mid(a: Int) = Offset(LEFT + (Train.col(a) + 0.5f) * C, TOP + (Train.row(a) + 0.5f) * C)

    /** Onde o trem está a [u] casas de distância da ponta, seguindo o caminho. */
    private fun spot(g: Train, u: Float): Offset { val j = floor(u).toInt().coerceIn(0, g.path.size - 2); val back = g.path[j + 1]; val e = 1 - (u - j).coerceIn(0f, 1f); return mid(back.at) + WAYS[back.way] * (C * e) }
    private fun near(p: Offset, to: Offset): Offset { var x = p.x; var y = p.y; val w = Train.COLS * C; val h = Train.ROWS * C; if (x - to.x > w / 2) x -= w else if (to.x - x > w / 2) x += w; if (y - to.y > h / 2) y -= h else if (to.y - y > h / 2) y += h; return Offset(x, y) }

    fun DrawScope.scene(g: Train, puffs: List<Puff>, floats: List<Puff>) {
        at(field, 0f, 0f)
        // Os trilhos aparecem à frente da máquina e somem atrás do último vagão.
        for (i in min(g.path.size - 1, g.riders.size + 1) downTo 0) { val s = g.path[i]; val from = g.path.getOrNull(i + 1)?.way ?: s.way; val old = i > g.riders.size; rail(mid(s.at), from, if (i == 0) from else s.way, if (old) 0.4f else 1f) }
        for ((a, look) in g.rocks) { val m = mid(a); at(rocks[look], m.x - 30f, m.y - 50f) }
        if (g.station >= 0) { val m = mid(g.station); val glow = 0.45f + 0.25f * sin(g.time * 4f); drawRoundRect(Color(0xFFFFE27A).copy(alpha = glow), Offset(m.x - C / 2 - 3, m.y - C / 2 - 3), Size(C * 2 + 6, C + 6), CornerRadius(10f), style = Stroke(5f)); at(house, m.x - C / 2 - 11f, m.y + C / 2 - 98f) }
        if (g.guestAt >= 0) { val m = mid(g.guestAt); val hop = abs(sin(g.time * 4.4f)) * 5f; drawOval(Color(0x40100A04), Offset(m.x - 14f, m.y + 9f), Size(28f, 9f)); for (i in 0..1) { val t = (g.time * 0.8f + i * 0.5f) % 1f; drawCircle(Color.White.copy(alpha = 0.35f * (1 - t)), 15f + t * 13f, m, style = Stroke(2f)) }; at(guests[g.guest], m.x - 22f, m.y - 25f - hop) }

        // De trás para a frente: a máquina passa por cima do engate.
        val crash = g.phase == Train.Phase.OVER; val part = if (crash) 1f else g.part
        for (i in g.riders.size - 1 downTo 0) {
            val u = i + 1 - part; val m = spot(g, u); val a = near(spot(g, (u - 0.32f).coerceAtLeast(0f)), m); val b = near(spot(g, u + 0.32f), m); val turn = atan2(a.y - b.y, a.x - b.x) * 180f / PI.toFloat()
            val p = Offset((m.x * 2 + a.x + b.x) / 4, (m.y * 2 + a.y + b.y) / 4)
            val jolt = if (crash) sin(g.gone * 40f + i) * 3.4f * (1 - g.gone * 1.6f).coerceAtLeast(0f) else 0f
            for (o in twins(p)) { val x = o.x + jolt; val y = o.y
                drawOval(Color(0x33100A04), Offset(x - 19f, y - 9f), Size(38f, 25f))
                rotate(turn, Offset(x, y)) { if (i > 0) drawLine(Color(0xFF3A3238), Offset(x + 14f, y), Offset(x + 25f, y), 3.4f, StrokeCap.Round); if (i == 0) at(engine, x - 28f, y - 22f) else at(wagons[g.riders[i].let { if (it < 0) WOOD.size - 1 else it }], x - 26f, y - 20f) }
                // Quem viaja fica sempre em pé, para qualquer lado que o vagão vire.
                val who = g.riders[i]; if (who >= 0) translate(x, y - 3f + sin(g.time * 7f + i) * 0.8f) { scale(0.74f, 0.74f, Offset.Zero) { at(guests[who], -22f, -24f) } }
            }
        }
        for (p in puffs) { val t = p.age / p.life; drawCircle(p.color.copy(alpha = (1 - t) * p.color.alpha), p.size * (0.6f + t * 1.5f), Offset(p.x, p.y)) }
        at(mist, 0f, 0f)
        for (p in floats) { val t = p.age / p.life; drawCircle(p.color.copy(alpha = (1 - t)), p.size, Offset(p.x, p.y)) }
    }
    /** Perto da beirada, o mesmo vagão aparece dos dois lados do mapa. */
    private fun twins(p: Offset): List<Offset> { val w = Train.COLS * C; val h = Train.ROWS * C; val out = arrayListOf(p); if (p.x < LEFT + C) out += p + Offset(w, 0f) else if (p.x > LEFT + w - C) out += p - Offset(w, 0f); if (p.y < TOP + C) out += p + Offset(0f, h) else if (p.y > TOP + h - C) out += p - Offset(0f, h); return out }

    private fun DrawScope.rail(m: Offset, from: Int, to: Int, alpha: Float) {
        val wood = Color(0xFF7A5436).copy(alpha = alpha); val steel = Color(0xFFD9D6D2).copy(alpha = alpha); val h = C / 2
        if (from == to) { val side = from % 2 == 1
            for (i in -1..1) if (side) drawRoundRect(wood, Offset(m.x + i * 14.6f - 3f, m.y - 13f), Size(6f, 26f), CornerRadius(1.4f)) else drawRoundRect(wood, Offset(m.x - 13f, m.y + i * 14.6f - 3f), Size(26f, 6f), CornerRadius(1.4f))
            for (s in listOf(-8f, 8f)) if (side) drawLine(steel, Offset(m.x - h, m.y + s), Offset(m.x + h, m.y + s), 2.6f) else drawLine(steel, Offset(m.x + s, m.y - h), Offset(m.x + s, m.y + h), 2.6f)
        } else {
            // A curva: um quarto de volta em torno do canto de dentro.
            val o = m - WAYS[from] * h + WAYS[to] * h; val a0 = atan2((m - WAYS[from] * h - o).y, (m - WAYS[from] * h - o).x); var d = atan2((m + WAYS[to] * h - o).y, (m + WAYS[to] * h - o).x) - a0; if (d > PI) d -= 2 * PI.toFloat() else if (d < -PI) d += 2 * PI.toFloat()
            for (i in 0..2) { val a = a0 + d * (i + 0.5f) / 3; rotate(a * 57.2958f, o) { drawRoundRect(wood, Offset(o.x + h - 13f, o.y - 3f), Size(26f, 6f), CornerRadius(1.4f)) } }
            for (r in listOf(h - 8f, h + 8f)) drawArc(steel, a0 * 57.2958f, d * 57.2958f, false, Offset(o.x - r, o.y - r), Size(r * 2, r * 2), style = Stroke(2.6f))
        }
    }

    companion object {
        const val C = 44f
        const val LEFT = 18f
        const val TOP = 50f
        val WAYS = listOf(Offset(0f, -1f), Offset(1f, 0f), Offset(0f, 1f), Offset(-1f, 0f))
        /** A cor do vagão de cada passageiro; a última é a do vagão vazio. */
        val WOOD = listOf(Color(0xFFE0A62A), Color(0xFF3F7FC4), Color(0xFF4F9A62), Color(0xFF9A5A8E), Color(0xFFD9603A), Color(0xFFE58AA8), Color(0xFF3E9C9C), Color(0xFFB7474A), Color(0xFFB98A5A))
        private val INK = Color(0xFF241710)

        private fun DrawScope.field() {
            drawRect(Color(0xFF86AE4C), Offset(-200f, -100f), Size(1_360f, 740f))
            for (y in 0 until Train.ROWS) for (x in 0 until Train.COLS) if ((x + y) % 2 == 0) drawRect(Color(0x16FFFFFF), Offset(LEFT + x * C, TOP + y * C), Size(C, C))
            val luck = Random(12)
            for (i in 0..30) drawOval(Color(0xFFD9B24A).copy(alpha = 0.14f), Offset(luck.nextFloat() * 900f, 40f + luck.nextFloat() * 470f), Size(60f + luck.nextFloat() * 90f, 24f + luck.nextFloat() * 24f))
            for (i in 0..210) { val x = luck.nextFloat() * 960f; val y = 50f + luck.nextFloat() * 484f; for (j in -1..1) drawLine(mix(Color(0xFF5E8A2E), Color(0xFFE0C04E), luck.nextFloat() * 0.6f).copy(alpha = 0.7f), Offset(x + j * 2f, y), Offset(x + j * 4f, y - 5f), 1.4f, StrokeCap.Round) }
            for (i in 0..56) { val o = Offset(luck.nextFloat() * 960f, 50f + luck.nextFloat() * 484f); val c = listOf(Color(0xFFF7F0DC), Color(0xFFF2A0B8), Color(0xFFFFD75E))[i % 3]; for (j in 0..4) drawCircle(c.copy(alpha = 0.85f), 1.5f, o + Offset(cos(j * 1.257f) * 2.2f, sin(j * 1.257f) * 2.2f)) }
        }
        /** As nuvens da beirada: o trem entra nelas de um lado e sai do outro. */
        private fun DrawScope.mist() {
            fun row(x0: Float, y0: Float, x1: Float, y1: Float, n: Int, seed: Int, tone: Color, r: Float) { val l = Random(seed); for (i in 0..n) { val t = i / n.toFloat(); drawCircle(tone, r * (0.72f + l.nextFloat() * 0.5f), Offset(x0 + (x1 - x0) * t, y0 + (y1 - y0) * t)) } }
            for ((n, tone) in listOf(Color(0xFFBFD9E6), Color(0xFFF7FBFD)).withIndex()) { val d = if (n == 0) 0f else 7f; row(-10f, 24f - d, 970f, 24f - d, 32, 3 + n, tone, 27f); row(-10f, 545f + d, 970f, 545f + d, 34, 5 + n, tone, 21f); row(2f - d, 20f, 2f - d, 540f, 18, 7 + n, tone, 22f); row(958f + d, 20f, 958f + d, 540f, 18, 9 + n, tone, 22f) }
            drawRect(Color(0xFFF7FBFD), Offset(-200f, -100f), Size(1_360f, 122f)); drawRect(Color(0xFFF7FBFD), Offset(-200f, 0f), Size(190f, 600f)); drawRect(Color(0xFFF7FBFD), Offset(970f, 0f), Size(190f, 600f))
        }

        internal fun DrawScope.engine() {
            val c = Color(0xFFC93A32)
            drawRoundRect(Color(0xFF2E2A30), Offset(-21f, -14f), Size(42f, 28f), CornerRadius(6f)); drawRoundRect(Brush.verticalGradient(listOf(mix(c, Color.White, 0.30f), c, mix(c, Color.Black, 0.25f)), -11f, 11f), Offset(-19f, -11f), Size(39f, 22f), CornerRadius(9f))
            for (x in listOf(-1f, 9f)) drawRect(Color(0xFFF2C14A), Offset(x, -11f), Size(2.6f, 22f)); drawPath(Path().apply { moveTo(19f, -13f); lineTo(27f, 0f); lineTo(19f, 13f); close() }, Color(0xFFF2C14A)); drawCircle(Color(0xFF2E2A30), 6.6f, Offset(12f, 0f)); drawCircle(Color(0xFF6A626C), 3.6f, Offset(12f, 0f))
            drawRoundRect(Color(0xFF7E1F1E), Offset(-22f, -14.5f), Size(17f, 29f), CornerRadius(5f)); drawRoundRect(Brush.verticalGradient(listOf(Color(0xFFE8574A), Color(0xFFB02C28)), -13f, 13f), Offset(-20.5f, -12.6f), Size(14f, 25.2f), CornerRadius(4f)); drawRoundRect(Color(0x55FFFFFF), Offset(-18f, -10f), Size(9f, 4f), CornerRadius(2f))
        }
        internal fun DrawScope.car(c: Color) { drawRoundRect(Color(0xFF2E2A30), Offset(-18f, -13f), Size(36f, 26f), CornerRadius(6f)); drawRoundRect(Brush.verticalGradient(listOf(mix(c, Color.White, 0.28f), c, mix(c, Color.Black, 0.22f)), -12f, 12f), Offset(-17f, -12f), Size(34f, 24f), CornerRadius(6f)); drawRoundRect(mix(c, Color.Black, 0.46f), Offset(-12.6f, -7.8f), Size(25.2f, 15.6f), CornerRadius(4f)) }

        private fun DrawScope.house() {
            // A plataforma, a parede com a janela e o relógio, e o telhado.
            drawRoundRect(Color(0xFF8E8276), Offset(0f, -40f), Size(88f, 40f), CornerRadius(5f)); drawRoundRect(Color(0xFFCFC3B2), Offset(0f, -42f), Size(88f, 37f), CornerRadius(5f)); for (i in 0..4) drawRect(Color(0xFFF2C14A), Offset(4f + i * 17f, -11f), Size(12f, 3f))
            drawRect(Brush.verticalGradient(listOf(Color(0xFFFBF0D8), Color(0xFFE6D0A6)), -72f, -30f), Offset(8f, -70f), Size(72f, 42f)); for (x in listOf(14f, 60f)) drawRoundRect(Color(0xFF6FA7BC), Offset(x, -56f), Size(14f, 17f), CornerRadius(7f, 7f)); drawRoundRect(Color(0xFF8A4A2C), Offset(36f, -54f), Size(16f, 26f), CornerRadius(8f, 8f))
            drawPath(Path().apply { moveTo(0f, -66f); lineTo(12f, -86f); lineTo(76f, -86f); lineTo(88f, -66f); close() }, Brush.verticalGradient(listOf(Color(0xFFE0704A), Color(0xFFA8432A)), -86f, -66f)); for (i in 0..5) drawLine(Color(0x44602010), Offset(16f + i * 11.4f, -86f), Offset(7f + i * 14.6f, -66f), 1.6f)
            drawCircle(Color(0xFF6A3A22), 11f, Offset(44f, -80f)); drawCircle(Color.White, 8.6f, Offset(44f, -80f)); drawLine(INK, Offset(44f, -80f), Offset(44f, -86f), 1.8f, StrokeCap.Round); drawLine(INK, Offset(44f, -80f), Offset(48f, -78f), 1.8f, StrokeCap.Round)
        }

        private fun DrawScope.eyes(x: Float, y: Float, r: Float = 2.4f) { for (s in listOf(-1f, 1f)) { drawCircle(INK, r, Offset(s * x, y)); drawCircle(Color.White, r * 0.38f, Offset(s * x + r * 0.35f, y - r * 0.4f)) } }
        /** Quem viaja: onça, arara, capivara, tamanduá, lobo-guará, mico-leão, jabuti e tucano. */
        internal fun DrawScope.guest(i: Int) {
            when (i) {
                0 -> { for (s in listOf(-1f, 1f)) { drawCircle(Color(0xFFD9902A), 5.4f, Offset(s * 11f, -11f)); drawCircle(INK, 2.6f, Offset(s * 11f, -11f)) }; drawCircle(Brush.radialGradient(listOf(Color(0xFFFFCB5A), Color(0xFFE59A2A)), Offset(-3f, -4f), 20f), 15.4f, Offset.Zero); for ((x, y) in listOf(-10f to -4f, 10f to -4f, -11f to 4f, 11f to 4f, 0f to -11f, -5f to -9f, 5f to -9f)) drawCircle(Color(0xFF5A3414), 1.9f, Offset(x, y)); drawOval(Color(0xFFFFF1D6), Offset(-8f, 1.5f), Size(16f, 11f)); eyes(5.6f, -2f); drawPath(Path().apply { moveTo(-3f, 3f); lineTo(3f, 3f); lineTo(0f, 6.4f); close() }, Color(0xFF7A2E2A)); drawLine(INK, Offset(0f, 6f), Offset(0f, 8.6f), 1.3f) }
                1 -> { drawCircle(Brush.radialGradient(listOf(Color(0xFF4FA3E8), Color(0xFF1F62B4)), Offset(-3f, -5f), 21f), 15f, Offset.Zero); for (x in listOf(-4f, 0f, 4f)) drawPath(Path().apply { moveTo(x * 0.6f, -13f); quadraticTo(x * 1.4f, -20f, x * 2f, -20f) }, Color(0xFF2A74C8), style = Stroke(3f, cap = StrokeCap.Round)); for (s in listOf(-1f, 1f)) { drawOval(Color(0xFFFFE27A), Offset(s * 7f - 5f, -6f), Size(10f, 11f)) }; eyes(6.4f, -1.4f); drawPath(Path().apply { moveTo(-5.4f, 0f); quadraticTo(0f, -5f, 5.4f, 0f); quadraticTo(5f, 9f, 0f, 12.4f); quadraticTo(-5f, 9f, -5.4f, 0f); close() }, Color(0xFF26222A)) }
                2 -> { for (s in listOf(-1f, 1f)) drawOval(Color(0xFF7A4A28), Offset(s * 11f - 4f, -15f), Size(8f, 8f)); drawRoundRect(Brush.verticalGradient(listOf(Color(0xFFC48C5B), Color(0xFF9A6238)), -13f, 14f), Offset(-15f, -13f), Size(30f, 27f), CornerRadius(12f)); drawRoundRect(Color(0xFF8A5532), Offset(-10f, -1f), Size(20f, 14.6f), CornerRadius(7f)); eyes(9f, -5f); for (s in listOf(-1f, 1f)) drawOval(INK, Offset(s * 4f - 1.8f, 2f), Size(3.6f, 2.6f)); drawPath(Path().apply { moveTo(-3.6f, 8.4f); quadraticTo(0f, 10.4f, 3.6f, 8.4f) }, INK, style = Stroke(1.4f, cap = StrokeCap.Round)) }
                3 -> { for (s in listOf(-1f, 1f)) drawOval(Color(0xFF4A4048), Offset(s * 8f - 3f, -17f), Size(6f, 8f)); drawCircle(Color(0xFF3A3238), 13.4f, Offset(0f, -2f)); drawPath(Path().apply { moveTo(-11f, -7f); cubicTo(-9f, -15f, 9f, -15f, 11f, -7f); cubicTo(10f, 0f, 5f, 4f, 3.4f, 17f); quadraticTo(0f, 20f, -3.4f, 17f); cubicTo(-5f, 4f, -10f, 0f, -11f, -7f); close() }, Brush.verticalGradient(listOf(Color(0xFFB3A8AC), Color(0xFF8A7C84)), -14f, 18f)); drawOval(INK, Offset(-2.6f, 14.6f), Size(5.2f, 3.6f)); eyes(5.4f, -5f, 2.2f) }
                4 -> { for (s in listOf(-1f, 1f)) drawPath(Path().apply { moveTo(s * 3f, -9f); lineTo(s * 15f, -21f); lineTo(s * 14f, -4f); close() }, Color(0xFFC9562A)); for (s in listOf(-1f, 1f)) drawPath(Path().apply { moveTo(s * 7f, -10f); lineTo(s * 13f, -17f); lineTo(s * 12.4f, -7f); close() }, Color(0xFFF6D2B4)); drawPath(Path().apply { moveTo(-14f, -7f); cubicTo(-14f, -14f, 14f, -14f, 14f, -7f); cubicTo(14f, 6f, 5f, 15f, 0f, 15f); cubicTo(-5f, 15f, -14f, 6f, -14f, -7f); close() }, Brush.verticalGradient(listOf(Color(0xFFE8743A), Color(0xFFC9562A)), -13f, 14f)); drawPath(Path().apply { moveTo(-11f, 2f); quadraticTo(0f, 3f, 11f, 2f); quadraticTo(6f, 14f, 0f, 14.6f); quadraticTo(-6f, 14f, -11f, 2f); close() }, Color(0xFFFBEBDD)); eyes(6f, -3f); drawOval(INK, Offset(-3f, 9f), Size(6f, 4.6f)) }
                5 -> { for (n in 0..15) { val a = n * 0.393f; drawOval(if (n % 2 == 0) Color(0xFFF39A2C) else Color(0xFFD9741A), Offset(cos(a) * 12f - 5.4f, sin(a) * 12f - 6f), Size(10.8f, 11f)) }; drawCircle(Color(0xFFF2A646), 12f, Offset.Zero); drawPath(Path().apply { moveTo(0f, 10f); cubicTo(-10f, 8f, -10f, -7f, 0f, -4f); cubicTo(10f, -7f, 10f, 8f, 0f, 10f); close() }, Color(0xFF7A5A5A)); eyes(4.4f, 0f, 2.2f); drawPath(Path().apply { moveTo(-2.6f, 5.4f); quadraticTo(0f, 7.4f, 2.6f, 5.4f) }, INK, style = Stroke(1.3f, cap = StrokeCap.Round)) }
                6 -> { drawPath(Path().apply { moveTo(-16f, 9f); cubicTo(-17f, -14f, -7f, -19f, 0f, -19f); cubicTo(7f, -19f, 17f, -14f, 16f, 9f); close() }, Brush.verticalGradient(listOf(Color(0xFF7A5A32), Color(0xFF4A361E)), -19f, 9f)); for ((x, y) in listOf(0f to -12f, -9f to -5f, 9f to -5f)) drawCircle(Color(0xFFE0B04A), 3.4f, Offset(x, y)); drawRoundRect(Color(0xFFE6C88A), Offset(-17f, 6f), Size(34f, 5f), CornerRadius(2.5f)); drawCircle(Brush.radialGradient(listOf(Color(0xFFB8C46A), Color(0xFF7E8E3E)), Offset(-2f, 2f), 12f), 9.4f, Offset(0f, 5f)); eyes(4f, 3f, 2.1f); drawPath(Path().apply { moveTo(-3f, 8.4f); quadraticTo(0f, 10.6f, 3f, 8.4f) }, INK, style = Stroke(1.4f, cap = StrokeCap.Round)) }
                else -> { drawCircle(Brush.radialGradient(listOf(Color(0xFF4A4450), Color(0xFF1C1820)), Offset(-4f, -6f), 20f), 14.4f, Offset(-2f, 0f)); drawPath(Path().apply { moveTo(-12f, 5f); quadraticTo(-4f, 14f, 6f, 9f); quadraticTo(0f, 1f, -12f, 5f); close() }, Color(0xFFFDF7E6)); drawCircle(Color(0xFFF58A1C), 5f, Offset(0f, -4f)); drawCircle(Color(0xFF6BC4F0), 3.4f, Offset(0f, -4f)); drawCircle(INK, 2f, Offset(0.4f, -4f)); drawPath(Path().apply { moveTo(6f, -9f); cubicTo(16f, -13f, 24f, -6f, 21f, 5f); cubicTo(16f, 1f, 10f, 2f, 7f, 3f); close() }, Brush.horizontalGradient(listOf(Color(0xFFFBC22E), Color(0xFFF07A1A)), 6f, 22f)); drawCircle(INK, 2.6f, Offset(20f, 2f)) }
            }
        }
    }
}

/** A capa: o trem numa curva, com três passageiros. */
internal fun DrawScope.bend() {
    val u = size.width / 280f; val h = size.height / u
    drawRect(Brush.verticalGradient(listOf(Color(0xFF9CC25A), Color(0xFF7BA544))))
    scale(u, u, Offset.Zero) { with(TrainArt) {
        val luck = Random(4); for (i in 0..40) { val x = luck.nextFloat() * 280f; val y = luck.nextFloat() * h; for (j in -1..1) drawLine(Color(0x665E8A2E), Offset(x + j * 2f, y), Offset(x + j * 4f, y - 5f), 1.4f, StrokeCap.Round) }
        val road = Path().apply { moveTo(-20f, h * 0.70f); cubicTo(70f, h * 0.98f, 150f, h * 0.90f, 200f, h * 0.55f); quadraticTo(226f, h * 0.36f, 300f, h * 0.30f) }
        drawPath(road, Color(0xFF8A6242), style = Stroke(46f, pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(9f, 11f)))); for (d in listOf(-1, 1)) translate(0f, d * 13f) { drawPath(road, Color(0xFFE2DFDA), style = Stroke(3f)) }
        for ((n, p) in listOf(floatArrayOf(28f, h * 0.83f, 12f, 0f), floatArrayOf(88f, h * 0.895f, 1f, 4f), floatArrayOf(147f, h * 0.80f, -25f, 5f)).withIndex()) translate(p[0], p[1]) { rotate(p[2], Offset.Zero) { scale(1.6f, 1.6f, Offset.Zero) { car(WOOD[p[3].toInt()]) } }; translate(0f, -9f) { scale(1.42f, 1.42f, Offset.Zero) { guest(p[3].toInt()) } } }
        translate(205f, h * 0.51f) { rotate(-33f, Offset.Zero) { scale(1.7f, 1.7f, Offset.Zero) { engine() } } }
        for ((x, y, r) in listOf(Triple(204f, h * 0.24f, 11f), Triple(187f, h * 0.12f, 15f), Triple(162f, h * 0.03f, 18f))) drawCircle(Color.White.copy(alpha = 0.85f), r, Offset(x, y))
    } }
}
