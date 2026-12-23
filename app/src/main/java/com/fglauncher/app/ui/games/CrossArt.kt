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
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import com.fglauncher.app.games.Cross
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * O caminho do tatu: mato com ipês e cupinzeiros, estrada, rio com vitórias-régias e trilho. Tudo é traçado aqui, sem nenhum
 * arquivo de imagem. Cada casa tem [S] de lado; o que fica em pé sobe para cima da faixa de trás.
 * @param k quantos pontos da tela valem uma medida do jogo.
 */
class CrossArt(private val k: Float) {
    private val shelf = ArrayList<Lazy<Cel>>()
    private fun made(w: Float, h: Float, draw: DrawScope.() -> Unit) = lazy { Cel(w, h, k, draw) }.also { shelf += it }
    fun warm() = shelf.forEach { it.value }

    private val floors = (0..1).map { v -> made(WIDE, S + 1) { grass(v) } }
    private val road = made(WIDE, S + 1) { asphalt() }
    private val dash = made(WIDE, 6f) { for (i in 0..12) drawRoundRect(Color(0xCCF2E3B8), Offset(i * 80f + 14f, 1f), Size(44f, 4f), CornerRadius(2f)) }
    private val water = (0..1).map { v -> made(WIDE, S + 1) { river(v) } }
    private val rail = made(WIDE, S + 1) { track() }
    private val things = (0..4).map { i -> made(84f, 104f) { translate(42f, 94f) { thing(i) } } }
    private val pads = (0..3).map { i -> made(62f, 58f) { translate(31f, 30f) { pad(i) } } }
    private val cars = List(Cross.CARS.size * 6) { i -> made(Cross.CARS[i / 6] * S + 12f, 66f) { translate(6f, 60f) { car(i / 6, PAINT[i % 6]) } } }
    private val logs = (2..4).map { w -> made(w * S, 54f) { log(w) } }
    private val engine = made(4 * S, 70f) { translate(0f, 62f) { engine() } }
    private val wagons = (0..3).map { i -> made(4 * S, 70f) { translate(0f, 62f) { wagon(i) } } }
    private val ant = made(26f, 22f) { translate(13f, 12f) { ant() } }

    private fun DrawScope.at(c: Lazy<Cel>, x: Float, y: Float) = with(c.value) { stamp(x, y) }

    fun DrawScope.scene(g: Cross, coat: Int, puffs: List<Puff>) {
        fun foot(row: Float) = 540f - (row - g.view) * S
        val shown = g.lanes.filter { it.row > g.view - 2.2f && it.row < g.view + 10.4f }
        for (l in shown) {
            val y = foot(l.row + 1f)
            when (l.land) {
                Cross.Land.GRASS -> at(floors[l.row.mod(2)], 0f, y)
                Cross.Land.ROAD -> { at(road, 0f, y); if (g.lane(l.row + 1)?.land == Cross.Land.ROAD) at(dash, 0f, y - 3f) }
                Cross.Land.RIVER, Cross.Land.PADS -> {
                    at(water[if (l.land == Cross.Land.PADS) 1 else 0], 0f, y)
                    val slide = if (l.land == Cross.Land.PADS) 6f else l.speed * 60f
                    for (i in 0..8) { val luck = (l.look * 7 + i * 131) % 97 / 97f; val x = ((luck * 960f + i * 107f + g.time * slide) % 1_040f + 1_040f) % 1_040f - 40f; val w = 16f + luck * 22f; drawLine(Color.White.copy(alpha = 0.20f + 0.10f * sin(g.time * 2 + i)), Offset(x, y + 9f + (i * 37 % 43)), Offset(x + w, y + 9f + (i * 37 % 43)), 2.2f, StrokeCap.Round) }
                    // A margem, onde a água encontra a terra.
                    if (g.lane(l.row + 1)?.land.let { it != Cross.Land.RIVER && it != Cross.Land.PADS }) drawRect(Brush.verticalGradient(listOf(Color(0xFF8A5E36), Color(0x008A5E36)), y, y + 12f), Offset(0f, y), Size(WIDE, 12f))
                }
                Cross.Land.RAIL -> at(rail, 0f, y)
            }
        }
        val hero = min(g.fromRow, g.row)
        for (l in shown.asReversed()) {
            val y = foot(l.row.toFloat())
            when (l.land) {
                Cross.Land.GRASS -> for ((c, t) in l.things) at(things[t], c * S - 12f, y - 98f)
                Cross.Land.PADS -> for ((c, t) in l.things) at(pads[t], c * S - 1f, y - S + 1f + sin(g.time * 1.8f + c) * 1.2f)
                Cross.Land.RIVER -> for (m in l.movers) at(logs[m.w.toInt() - 2], m.x * S, y - S + 4f + sin(g.time * 2.2f + m.look) * 1.3f)
                Cross.Land.ROAD -> for (m in l.movers) { val c = cars[m.look / 10 * 6 + m.look % 10]; val shake = sin(g.time * 34f + m.x) * 0.5f; val x = m.x * S; drawOval(Color(0x40100A04), Offset(x + 2f, y - 13f), Size(m.w * S - 4f, 11f)); if (l.speed > 0) at(c, x - 6f, y - 68f + shake) else scale(-1f, 1f, Offset(x + m.w * S / 2, 0f)) { at(c, x - 6f, y - 68f + shake) } }
                Cross.Land.RAIL -> {
                    for (c in listOf(1.5f, 14.5f)) signal(c * S, y - 8f, l.warning || !l.train.isNaN(), g.time)
                    if (!l.train.isNaN()) { val x = l.train * S; val n = (Cross.TRAIN / 4).toInt(); for (i in 0 until n) { val lead = if (l.speed > 0) i == n - 1 else i == 0; val c = if (lead) engine else wagons[i % 4]; val px = x + i * 4 * S; if (px > -4 * S - 4 && px < WIDE + 4) { if (l.speed > 0) at(c, px, y - 68f) else scale(-1f, 1f, Offset(px + 2 * S, 0f)) { at(c, px, y - 68f) } } } }
                }
            }
            for (c in l.ants) { val up = abs(sin(g.time * 3.4f + c)) * 5f; drawOval(Color(0x33000000), Offset(c * S + 19f, y - 17f), Size(22f, 7f)); at(ant, c * S + 17f, y - 37f - up) }
            if (l.row == hero && g.end != Cross.End.WIND) tatu(g, coat, ::foot)
        }
        for (p in puffs) { val a = ((p.life - p.age) / p.life * 1.4f).coerceIn(0f, 1f); drawCircle(p.color.copy(alpha = a * p.color.alpha), p.size * (0.6f + 0.6f * p.age / p.life), Offset(p.x, p.y)) }
        if (g.wind > -1.6f || g.end == Cross.End.WIND) whirl(g, coat, ::foot)
    }

    /** Um pedaço do caminho montado para a capa: rio, estrada e mato, com o tatu grande na frente. */
    internal fun DrawScope.cover() {
        at(floors[0], 0f, 0f); at(water[0], 0f, 0f); at(logs[1], 150f, 4f)
        at(floors[1], 0f, 40f); at(road, 0f, 62f); at(cars[1], 8f, 54f); at(cars[20], 176f, 54f)
        at(floors[0], 0f, 122f)
    }

    private fun DrawScope.tatu(g: Cross, coat: Int, foot: (Float) -> Float) {
        val e = g.hop; val s = e * e * (3 - 2 * e); val x = (g.fromX + (g.x - g.fromX) * s + 0.5f) * S; val y = foot(g.fromRow + (g.row - g.fromRow) * s) - 13f
        val jump = sin(e * PI.toFloat()) * 26f; val land = g.lane(g.row)?.land; val wet = land == Cross.Land.RIVER || land == Cross.Land.PADS
        when {
            g.end == Cross.End.NONE -> {
                drawOval(Color(0x44000000), Offset(x - 19f, y - 6f), Size(38f, 12f))
                val squash = if (e < 1f) 1f + 0.12f * sin(e * PI.toFloat()) else 1f + 0.018f * sin(g.time * 5f)
                translate(x, y - jump - (if (wet && e == 1f) 4f else 0f)) { scale(2 - squash, squash, Offset.Zero) { armadillo(g.face, coat, g.time) } }
            }
            // Na água, ele se fecha e boia: tatu-bola não afunda de verdade aqui.
            g.end == Cross.End.WATER || g.end == Cross.End.AWAY -> { val t = g.gone; val dip = if (t < 0.35f) 18f * sin(t / 0.35f * PI.toFloat()) else 2f * sin(t * 3f); for (i in 0..2) { val r = (t * 46f + i * 15f); if (r < 86f) drawOval(Color.White.copy(alpha = (1 - r / 86f) * 0.6f), Offset(x - r, y - 12f - r * 0.34f), Size(r * 2, r * 0.68f), style = Stroke(2.4f)) }; clipLow(y - 4f) { translate(x, y - 10f + dip) { rotate(sin(t * 2.2f) * 14f, Offset.Zero) { ball(coat) } } } }
            else -> {
                val l = g.lane(if (g.hop < 0.5f) g.fromRow else g.row); val way = if ((l?.speed ?: 1f) > 0) 1f else -1f; val t = g.gone; val fly = max(0f, t); val dx = way * (240f * fly - 60f * fly * fly).coerceAtMost(240f); val up = abs(sin(min(t, 1.6f) * 5.2f)) * 78f * max(0f, 1f - t / 1.6f)
                val px = (x + dx * min(1f, 1.6f)).coerceIn(34f, WIDE - 34f)
                drawOval(Color(0x44000000), Offset(px - 18f, y - 6f), Size(36f, 11f)); translate(px, y - 16f - up) { rotate(way * min(t, 1.7f) * 560f, Offset.Zero) { ball(coat) } }
                if (t > 0.5f) for (i in 0..3) { val a = t * 4.2f + i * 1.571f; star(px + cos(a) * 30f, y - 50f - up + sin(a) * 8f, 5.4f) }
            }
        }
    }

    private inline fun DrawScope.clipLow(y: Float, act: DrawScope.() -> Unit) = clipPath(Path().apply { addRect(androidx.compose.ui.geometry.Rect(0f, 0f, WIDE, y + 4f)) }, block = act)
    private fun DrawScope.star(x: Float, y: Float, r: Float) = drawPath(Path().apply { for (i in 0..9) { val a = -PI.toFloat() / 2 + i * PI.toFloat() / 5; val d = if (i % 2 == 0) r else r * 0.45f; if (i == 0) moveTo(x + cos(a) * d, y + sin(a) * d) else lineTo(x + cos(a) * d, y + sin(a) * d) }; close() }, Color(0xFFFFD34A))

    /** O redemoinho, com o gorro vermelho rodando na ponta. */
    private fun DrawScope.whirl(g: Cross, coat: Int, foot: (Float) -> Float) {
        val e = g.hop; val x = (g.fromX + (g.x - g.fromX) * e + 0.5f) * S; val caught = g.end == Cross.End.WIND
        val base = if (caught) foot(g.row.toFloat()) - 4f else foot(g.view + g.wind)
        val rise = if (caught) min(1f, g.gone * 1.6f) else 1f; val high = 128f
        if (!caught) drawRect(Brush.verticalGradient(listOf(Color(0x00C9A06A), Color(0x66C9A06A)), base - 90f, base + 40f), Offset(0f, base - 90f), Size(WIDE, 700f - base))
        fun ring(t: Float, front: Boolean) { val w = 12f + 56f * t; val y = base - t * high * rise; val sway = sin(g.time * 7f + t * 5f) * 7f * t; drawArc(mix(Color(0xFFB98A55), Color(0xFFF0DDB8), t).copy(alpha = 0.80f), if (front) 0f else 180f, 180f, false, Offset(x - w + sway, y - w * 0.22f), Size(w * 2, w * 0.44f), style = Stroke(5.4f - 2f * t, cap = StrokeCap.Round)) }
        for (i in 0..9) ring(i / 9f, false)
        if (caught) translate(x + sin(g.gone * 13f) * 17f, base - 18f - min(g.gone, 1.4f) * 62f) { rotate(g.gone * 640f, Offset.Zero) { ball(coat) } }
        for (i in 0..9) ring(i / 9f, true)
        for (i in 0..7) { val a = g.time * 9f + i * 0.785f; val t = (i * 0.137f + g.time * 0.55f) % 1f; val w = 14f + 60f * t; rotate(a * 57f, Offset(x + cos(a) * w, base - t * high)) { drawOval(if (i % 2 == 0) Color(0xFF7E9A3A) else Color(0xFFB4763A), Offset(x + cos(a) * w - 5f, base - t * high - 2.4f), Size(10f, 5f)) } }
        val cx = x + sin(g.time * 7f + 5f) * 7f; val cy = base - high - 8f
        rotate(sin(g.time * 6f) * 12f, Offset(cx, cy)) { drawPath(Path().apply { moveTo(cx - 20f, cy + 4f); cubicTo(cx - 20f, cy - 24f, cx + 4f, cy - 34f, cx + 26f, cy - 22f); cubicTo(cx + 34f, cy - 18f, cx + 34f, cy - 8f, cx + 26f, cy - 8f); cubicTo(cx + 18f, cy - 14f, cx + 20f, cy - 4f, cx + 20f, cy + 4f); close() }, Brush.verticalGradient(listOf(Color(0xFFE5403A), Color(0xFFA81E22)), cy - 30f, cy + 4f)); drawRoundRect(Color(0xFFC62A2C), Offset(cx - 22f, cy), Size(44f, 9f), CornerRadius(4f)) }
    }

    private fun DrawScope.signal(x: Float, y: Float, on: Boolean, time: Float) {
        drawOval(Color(0x33000000), Offset(x - 9f, y - 3f), Size(18f, 7f)); drawRect(Color(0xFFE9E2D2), Offset(x - 2.4f, y - 52f), Size(4.8f, 52f)); for (i in 0..2) drawRect(Color(0xFF2E2A28), Offset(x - 2.4f, y - 44f + i * 16f), Size(4.8f, 7f))
        rotate(45f, Offset(x, y - 60f)) { drawRoundRect(Color(0xFFF6EFDF), Offset(x - 17f, y - 63f), Size(34f, 6.4f), CornerRadius(2f)); drawRoundRect(Color(0xFFF6EFDF), Offset(x - 3.2f, y - 77f), Size(6.4f, 34f), CornerRadius(2f)) }
        val flip = on && time % 0.5f < 0.25f
        for (s in listOf(-1f, 1f)) { val lit = on && (s > 0) == flip; if (lit) drawCircle(Color(0x66FF4A36), 13f, Offset(x + s * 11f, y - 38f)); drawCircle(Color(0xFF2A2422), 7f, Offset(x + s * 11f, y - 38f)); drawCircle(if (lit) Color(0xFFFF5238) else Color(0xFF6E211C), 4.6f, Offset(x + s * 11f, y - 38f)) }
    }

    companion object {
        const val S = 60f
        private const val WIDE = Cross.COLS * S
        private val PAINT = listOf(Color(0xFFE2503C), Color(0xFFF2B632), Color(0xFF3F8FC4), Color(0xFFF1E8D6), Color(0xFF4FA36A), Color(0xFFD977A0))

        // ---- O tatu ----

        /** O casco e a barriga de cada cor: terra, goiaba, céu, capim dourado e noite. */
        private val COATS = listOf(Color(0xFFB07A4E) to Color(0xFFE3B98C), Color(0xFFE0607A) to Color(0xFFF9C0B4), Color(0xFF3F8FC8) to Color(0xFFCDE6F2), Color(0xFFE0A62A) to Color(0xFFFBE7A6), Color(0xFF38407E) to Color(0xFFB9BEE8))
        private val INK = Color(0xFF2C1B12)

        /** O tatu em pé, com os pés em zero. [face] 0 de costas, 1 para a direita, 2 de frente, 3 para a esquerda. */
        internal fun DrawScope.armadillo(face: Int, coat: Int, time: Float) {
            val (shell, soft) = COATS[coat.coerceIn(COATS.indices)]; val dark = mix(shell, Color.Black, 0.34f); val light = mix(shell, Color.White, 0.24f)
            fun ear(x: Float, y: Float, a: Float) = rotate(a, Offset(x, y)) { drawOval(dark, Offset(x - 4.4f, y - 17f), Size(8.8f, 18f)); drawOval(mix(soft, Color(0xFFE58A7A), 0.4f), Offset(x - 2.2f, y - 14f), Size(4.4f, 12f)) }
            when (face) {
                0 -> {
                    for (s in listOf(-1f, 1f)) drawRoundRect(dark, Offset(s * 11f - 5f, -7f), Size(10f, 8f), CornerRadius(4f))
                    ear(-8f, -34f, -14f); ear(8f, -34f, 14f)
                    val dome = Path().apply { moveTo(-21f, -8f); cubicTo(-24f, -34f, -12f, -43f, 0f, -43f); cubicTo(12f, -43f, 24f, -34f, 21f, -8f); quadraticTo(0f, 1f, -21f, -8f); close() }
                    drawPath(dome, Brush.verticalGradient(listOf(light, shell, dark), -44f, 0f))
                    clipPath(dome) { for (i in 0..4) drawPath(Path().apply { val y = -34f + i * 7.4f; moveTo(-26f, y + 7f); quadraticTo(0f, y - 6f, 26f, y + 7f) }, dark.copy(alpha = 0.62f), style = Stroke(2f)); if (coat == 4) for (i in 0..12) { val l = Random(i); drawCircle(Color.White, 0.9f + l.nextFloat(), Offset(-18f + l.nextFloat() * 36f, -40f + l.nextFloat() * 34f)) } }
                    drawPath(Path().apply { moveTo(-3f, -6f); quadraticTo(3f + sin(time * 7f) * 5f, 2f, sin(time * 7f) * 6f, 6f) }, dark, style = Stroke(5f, cap = StrokeCap.Round))
                }
                2 -> {
                    for (s in listOf(-1f, 1f)) drawRoundRect(dark, Offset(s * 12f - 5.5f, -7f), Size(11f, 8f), CornerRadius(4f))
                    val dome = Path().apply { moveTo(-22f, -8f); cubicTo(-25f, -34f, -12f, -42f, 0f, -42f); cubicTo(12f, -42f, 25f, -34f, 22f, -8f); quadraticTo(0f, 0f, -22f, -8f); close() }
                    drawPath(dome, Brush.verticalGradient(listOf(light, shell, dark), -44f, 0f)); clipPath(dome) { for (i in 0..2) drawPath(Path().apply { val y = -36f + i * 6f; moveTo(-26f, y + 7f); quadraticTo(0f, y - 6f, 26f, y + 7f) }, dark.copy(alpha = 0.55f), style = Stroke(2f)) }
                    ear(-9f, -27f, -20f); ear(9f, -27f, 20f)
                    drawPath(Path().apply { moveTo(-13f, -24f); cubicTo(-13f, -34f, 13f, -34f, 13f, -24f); cubicTo(13f, -12f, 5f, -4f, 0f, -4f); cubicTo(-5f, -4f, -13f, -12f, -13f, -24f); close() }, Brush.verticalGradient(listOf(soft, mix(soft, shell, 0.4f)), -32f, -4f))
                    for (s in listOf(-1f, 1f)) { drawCircle(INK, 3.4f, Offset(s * 7f, -21f)); drawCircle(Color.White, 1.2f, Offset(s * 7f + 1f, -22.2f)); drawCircle(Color(0x55E5604A), 3f, Offset(s * 9.4f, -15f)) }
                    drawOval(INK, Offset(-3.4f, -9.6f), Size(6.8f, 5f))
                }
                else -> scale(if (face == 1) 1f else -1f, 1f, Offset.Zero) {
                    drawPath(Path().apply { moveTo(-18f, -9f); quadraticTo(-28f, -8f, -33f, -3f + sin(time * 7f) * 2f) }, dark, style = Stroke(5f, cap = StrokeCap.Round))
                    for (x in listOf(-12f, -4f, 7f, 14f)) drawRoundRect(dark, Offset(x - 4f, -8f), Size(8f, 9f), CornerRadius(4f))
                    ear(17f, -23f, -6f)
                    drawPath(Path().apply { moveTo(10f, -26f); cubicTo(20f, -30f, 28f, -22f, 38f, -12f); quadraticTo(40f, -8f, 35f, -8f); lineTo(12f, -7f); close() }, Brush.verticalGradient(listOf(soft, mix(soft, shell, 0.45f)), -28f, -6f))
                    drawCircle(INK, 2.6f, Offset(37.4f, -10.4f)); drawCircle(INK, 3.2f, Offset(24f, -18f)); drawCircle(Color.White, 1.1f, Offset(25f, -19.2f)); ear(13f, -24f, 8f)
                    val dome = Path().apply { moveTo(-22f, -7f); cubicTo(-25f, -32f, -12f, -41f, -1f, -41f); cubicTo(12f, -41f, 20f, -28f, 18f, -7f); quadraticTo(-2f, -3f, -22f, -7f); close() }
                    drawPath(dome, Brush.verticalGradient(listOf(light, shell, dark), -42f, 0f)); clipPath(dome) { for (i in 0..4) drawPath(Path().apply { val x = -13f + i * 5.6f; moveTo(x - 1f, -44f); quadraticTo(x + 5f, -22f, x, 0f) }, dark.copy(alpha = 0.62f), style = Stroke(2f)); if (coat == 4) for (i in 0..12) { val l = Random(i); drawCircle(Color.White, 0.9f + l.nextFloat(), Offset(-20f + l.nextFloat() * 36f, -38f + l.nextFloat() * 32f)) } }
                }
            }
        }

        /** Fechado, como só o tatu-bola sabe fazer. */
        internal fun DrawScope.ball(coat: Int) {
            val (shell, soft) = COATS[coat.coerceIn(COATS.indices)]; val dark = mix(shell, Color.Black, 0.34f); val all = Path().apply { addOval(androidx.compose.ui.geometry.Rect(-19f, -19f, 19f, 19f)) }
            drawCircle(Brush.radialGradient(listOf(mix(shell, Color.White, 0.30f), shell, dark), Offset(-6f, -7f), 30f), 19f, Offset.Zero)
            clipPath(all) { for (i in -1..1) drawPath(Path().apply { moveTo(i * 7f - 2f, -22f); quadraticTo(i * 7f + 8f, 0f, i * 7f - 2f, 22f) }, dark.copy(alpha = 0.7f), style = Stroke(2.2f)); drawPath(Path().apply { moveTo(20f, -9f); quadraticTo(4f, 0f, 20f, 9f); close() }, soft) }
        }

        // ---- O chão ----

        private fun DrawScope.grass(v: Int) {
            val a = if (v == 0) Color(0xFF8DB04A) else Color(0xFF85A744); drawRect(a, Offset.Zero, Size(WIDE, S + 1)); val luck = Random(v + 5)
            for (i in 0..26) drawOval(mix(a, Color(0xFFD9B24A), 0.35f).copy(alpha = 0.35f), Offset(luck.nextFloat() * 940f, luck.nextFloat() * 50f), Size(26f + luck.nextFloat() * 40f, 7f + luck.nextFloat() * 7f))
            for (i in 0..70) { val x = luck.nextFloat() * WIDE; val y = 12f + luck.nextFloat() * 44f; for (j in -1..1) drawLine(mix(Color(0xFF5E8A2E), Color(0xFFE0C04E), luck.nextFloat() * 0.7f), Offset(x + j * 2.4f, y), Offset(x + j * 4.6f, y - 6f - luck.nextFloat() * 4f), 1.6f, StrokeCap.Round) }
            for (i in 0..9) { val o = Offset(luck.nextFloat() * WIDE, 12f + luck.nextFloat() * 40f); val c = listOf(Color(0xFFF7F0DC), Color(0xFFF2A0B8), Color(0xFFFFD75E))[i % 3]; for (j in 0..4) drawCircle(c, 1.9f, o + Offset(cos(j * 1.257f) * 2.8f, sin(j * 1.257f) * 2.8f)); drawCircle(Color(0xFFE59A1E), 1.5f, o) }
        }
        private fun DrawScope.asphalt() {
            drawRect(Brush.verticalGradient(listOf(Color(0xFF55525A), Color(0xFF4B4850))), Offset.Zero, Size(WIDE, S + 1)); val luck = Random(3)
            for (i in 0..150) drawCircle(Color.White.copy(alpha = 0.05f + luck.nextFloat() * 0.06f), 0.8f + luck.nextFloat() * 1.4f, Offset(luck.nextFloat() * WIDE, luck.nextFloat() * S))
        }
        private fun DrawScope.river(v: Int) { val a = if (v == 0) Color(0xFF3FA3B8) else Color(0xFF2F8C94); drawRect(Brush.verticalGradient(listOf(mix(a, Color.Black, 0.08f), a, mix(a, Color.White, 0.06f))), Offset.Zero, Size(WIDE, S + 1)); val luck = Random(v + 1); for (i in 0..16) drawOval(Color.White.copy(alpha = 0.05f), Offset(luck.nextFloat() * WIDE, luck.nextFloat() * 50f), Size(60f + luck.nextFloat() * 80f, 7f)) }
        private fun DrawScope.track() {
            drawRect(Color(0xFFA48D74), Offset.Zero, Size(WIDE, S + 1)); val luck = Random(8)
            for (i in 0..420) drawCircle(mix(Color(0xFF6E5C4C), Color(0xFFD8C6AE), luck.nextFloat()), 1.4f + luck.nextFloat() * 2f, Offset(luck.nextFloat() * WIDE, luck.nextFloat() * S))
            for (i in 0..31) { drawRoundRect(Color(0x33000000), Offset(i * 30f + 7f, 11f), Size(15f, 44f), CornerRadius(2f)); drawRoundRect(Brush.verticalGradient(listOf(Color(0xFF8A5E3A), Color(0xFF65412A))), Offset(i * 30f + 6f, 8f), Size(15f, 44f), CornerRadius(2f)) }
            for (y in listOf(17f, 41f)) { drawRect(Color(0x44000000), Offset(0f, y + 4f), Size(WIDE, 4f)); drawRect(Brush.verticalGradient(listOf(Color(0xFFE6E4E2), Color(0xFF8C8A8C)), y, y + 5f), Offset(0f, y), Size(WIDE, 5f)) }
        }

        internal fun DrawScope.thing(i: Int) {
            val luck = Random(i + 40)
            drawOval(Color(0x3A1A1208), Offset(-27f, -9f), Size(54f, 15f))
            fun tree(leaf: Color, seed: Int) {
                val l = Random(seed); drawPath(Path().apply { moveTo(-5f, -1f); quadraticTo(-2f, -20f, -9f, -40f); lineTo(-1f, -34f); lineTo(6f, -44f); quadraticTo(3f, -18f, 6f, -1f); close() }, Brush.horizontalGradient(listOf(Color(0xFF6A4A32), Color(0xFF8E6A4A), Color(0xFF54371F)), -7f, 7f))
                for (n in 0..26) { val a = l.nextFloat() * 6.28f; val d = kotlin.math.sqrt(l.nextFloat()); val o = Offset(cos(a) * d * 25f, -60f + sin(a) * d * 19f); drawCircle(mix(leaf, Color.Black, 0.20f - (o.y + 60f) / -19f * 0.20f), 8f + l.nextFloat() * 4f, o) }
                for (n in 0..22) { val a = l.nextFloat() * 6.28f; val d = kotlin.math.sqrt(l.nextFloat()); drawCircle(mix(leaf, Color.White, 0.18f + l.nextFloat() * 0.34f), 2f + l.nextFloat() * 2.6f, Offset(cos(a) * d * 27f - 3f, -64f + sin(a) * d * 19f)) }
                for (n in 0..6) drawCircle(leaf, 2f, Offset(-24f + l.nextFloat() * 48f, -4f + l.nextFloat() * 7f))
            }
            when (i) {
                0 -> tree(Color(0xFFF5C21E), 3)
                1 -> { for (n in 0..15) { val x = -22f + luck.nextFloat() * 44f; val y = -8f - luck.nextFloat() * 24f * (1 - abs(x) / 30f); drawCircle(mix(Color(0xFF3E7A34), Color(0xFF79B04A), luck.nextFloat()), 8f + luck.nextFloat() * 5f, Offset(x, y)) }; for (n in 0..7) drawCircle(Color(0xFFE5503E), 2.6f, Offset(-18f + luck.nextFloat() * 36f, -10f - luck.nextFloat() * 18f)) }
                2 -> { drawPath(Path().apply { moveTo(-25f, 0f); lineTo(-22f, -18f); lineTo(-8f, -31f); lineTo(12f, -28f); lineTo(24f, -13f); lineTo(25f, 0f); quadraticTo(0f, 6f, -25f, 0f); close() }, Brush.verticalGradient(listOf(Color(0xFFC3BBB0), Color(0xFF8B8279)), -31f, 3f)); drawPath(Path().apply { moveTo(-22f, -18f); lineTo(-8f, -31f); lineTo(12f, -28f); lineTo(2f, -17f); close() }, Color(0x55FFFFFF)); for (n in 0..5) drawCircle(Color(0xFF7E9A4A).copy(alpha = 0.8f), 2.6f + luck.nextFloat() * 2f, Offset(-20f + luck.nextFloat() * 16f, -4f - luck.nextFloat() * 8f)) }
                3 -> { val m = Path().apply { moveTo(-21f, 0f); cubicTo(-20f, -22f, -14f, -30f, -9f, -44f); cubicTo(-6f, -54f, 2f, -54f, 4f, -44f); cubicTo(8f, -34f, 14f, -38f, 16f, -28f); cubicTo(18f, -16f, 22f, -10f, 23f, 0f); quadraticTo(0f, 6f, -21f, 0f); close() }; drawPath(m, Brush.horizontalGradient(listOf(Color(0xFFC57A48), Color(0xFFA85E34), Color(0xFF7E4122)), -20f, 22f)); clipPath(m) { for (n in 0..16) drawCircle(Color(0x44401E0C), 1.6f + luck.nextFloat() * 1.8f, Offset(-18f + luck.nextFloat() * 38f, -48f + luck.nextFloat() * 46f)) } }
                else -> tree(Color(0xFFE77AA6), 9)
            }
        }
        private fun DrawScope.pad(i: Int) {
            drawOval(Color(0x33000000), Offset(-27f, -14f), Size(56f, 40f)); drawOval(Color(0xFF9A4A4E), Offset(-28f, -20f), Size(56f, 41f)); drawOval(Brush.radialGradient(listOf(Color(0xFFA6CC58), Color(0xFF5E9A3A)), Offset(-6f, -6f), 34f), Offset(-26f, -20f), Size(52f, 37f))
            for (n in 0..8) { val a = n * 0.698f + i; drawLine(Color(0x66447A2A), Offset(0f, -1f), Offset(cos(a) * 23f, -1f + sin(a) * 16f), 1.7f, StrokeCap.Round) }
            if (i == 1) { for (n in 0..6) { val a = n * 0.898f; drawOval(if (n % 2 == 0) Color(0xFFF7B6CE) else Color(0xFFFBE3EC), Offset(12f + cos(a) * 6f - 5f, -9f + sin(a) * 4f - 4f), Size(10f, 8f)) }; drawCircle(Color(0xFFFFD75E), 3.4f, Offset(12f, -9f)) }
        }
        private fun DrawScope.log(w: Int) {
            val l = w * S; drawRoundRect(Color(0x44103038), Offset(4f, 17f), Size(l - 8f, 34f), CornerRadius(17f)); drawRoundRect(Brush.verticalGradient(listOf(Color(0xFFB98450), Color(0xFF8E5C34), Color(0xFF5E381E)), 5f, 43f), Offset(3f, 5f), Size(l - 6f, 38f), CornerRadius(19f)); val luck = Random(w)
            for (i in 0..w * 5) { val x = 20f + luck.nextFloat() * (l - 66f); val y = 10f + luck.nextFloat() * 27f; drawLine(Color(0x553B200E), Offset(x, y), Offset(x + 12f + luck.nextFloat() * 22f, y), 1.8f, StrokeCap.Round) }
            drawOval(Color(0xFFD9AC74), Offset(l - 23f, 6f), Size(19f, 36f)); drawOval(Color(0xFFB07E48), Offset(l - 19.5f, 12f), Size(12f, 24f), style = Stroke(2f)); drawOval(Color(0xFFB07E48), Offset(l - 16f, 18f), Size(5f, 12f), style = Stroke(1.6f))
            for (i in 0..w * 2) drawCircle(mix(Color(0xFF6E9A3A), Color(0xFF9CC04E), luck.nextFloat()), 3f + luck.nextFloat() * 3.4f, Offset(14f + luck.nextFloat() * (l - 60f), 7f + luck.nextFloat() * 5f))
        }
        internal fun DrawScope.ant() { for (s in listOf(-1f, 1f)) for (x in listOf(-4f, 1f, 5f)) drawLine(INK, Offset(x, 1f), Offset(x + s * 3f, 8f), 1.6f, StrokeCap.Round); drawOval(Color(0xFFB5482A), Offset(-12f, -5f), Size(11f, 9f)); drawCircle(Color(0xFF8E3218), 3.6f, Offset(1f, 0f)); drawCircle(Color(0xFFB5482A), 4.2f, Offset(7.4f, -1.6f)); drawCircle(Color.White, 1.3f, Offset(8.6f, -2.6f)); drawLine(INK, Offset(8f, -5f), Offset(11.6f, -9.6f), 1.4f, StrokeCap.Round); drawLine(INK, Offset(6f, -5f), Offset(5.6f, -10f), 1.4f, StrokeCap.Round); drawOval(Color(0x66FFFFFF), Offset(-9f, -4f), Size(5f, 2.6f)) }

        // ---- O que anda. O chão fica em zero, e a frente é para a direita. ----

        private fun DrawScope.wheel(x: Float, r: Float) { drawCircle(Color(0xFF26222A), r, Offset(x, -r)); drawCircle(Color(0xFFC9C5C0), r * 0.52f, Offset(x, -r)); drawCircle(Color(0xFF77736F), r * 0.2f, Offset(x, -r)) }
        private val GLASS = Brush.verticalGradient(listOf(Color(0xFFD6EEF5), Color(0xFF86B6C8)), -52f, -22f)
        private fun DrawScope.car(kind: Int, c: Color) {
            val dark = mix(c, Color.Black, 0.26f); val w = Cross.CARS[kind] * S; val body = Brush.verticalGradient(listOf(mix(c, Color.White, 0.22f), c, dark), -50f, -6f)
            when (kind) {
                0 -> { // O fusquinha.
                    drawPath(Path().apply { moveTo(3f, -12f); cubicTo(2f, -30f, 14f, -34f, 24f, -34f); cubicTo(30f, -52f, 62f, -54f, 70f, -33f); cubicTo(86f, -33f, 98f, -26f, 99f, -12f); quadraticTo(50f, -5f, 3f, -12f); close() }, body)
                    drawPath(Path().apply { moveTo(30f, -33f); cubicTo(34f, -46f, 44f, -47f, 47f, -47f); lineTo(47f, -33f); close() }, GLASS); drawPath(Path().apply { moveTo(51f, -33f); lineTo(51f, -47f); cubicTo(58f, -46f, 63f, -42f, 65f, -33f); close() }, GLASS)
                    for (x in listOf(20f, 81f)) drawArc(dark, 180f, 180f, true, Offset(x - 15f, -30f), Size(30f, 34f)); drawCircle(Color(0xFFFFF3C4), 4.4f, Offset(95f, -22f)); drawRoundRect(Color(0xFFD8D4CE), Offset(0f, -13f), Size(102f, 4f), CornerRadius(2f)); wheel(20f, 11f); wheel(81f, 11f)
                }
                1 -> { // A moto de entrega.
                    drawRoundRect(body, Offset(2f, -47f), Size(25f, 23f), CornerRadius(4f)); drawRoundRect(Color(0x55FFFFFF), Offset(5f, -44f), Size(19f, 4f), CornerRadius(2f)); drawPath(Path().apply { moveTo(10f, -20f); lineTo(44f, -22f); lineTo(58f, -12f) }, Color(0xFF3A3640), style = Stroke(6f, cap = StrokeCap.Round, join = StrokeJoin.Round)); drawPath(Path().apply { moveTo(50f, -34f); lineTo(60f, -10f) }, Color(0xFF8E8A92), style = Stroke(4f, cap = StrokeCap.Round))
                    drawPath(Path().apply { moveTo(30f, -22f); lineTo(35f, -42f); lineTo(51f, -34f) }, Color(0xFF4B6FA0), style = Stroke(9f, cap = StrokeCap.Round, join = StrokeJoin.Round)); drawPath(Path().apply { moveTo(32f, -22f); lineTo(44f, -20f); lineTo(42f, -8f) }, Color(0xFF2F3A54), style = Stroke(7f, cap = StrokeCap.Round, join = StrokeJoin.Round)); drawCircle(c, 9.5f, Offset(38f, -52f)); drawRoundRect(Color(0xFF2B3440), Offset(39f, -56f), Size(9f, 6.4f), CornerRadius(3f)); wheel(14f, 11f); wheel(60f, 11f)
                }
                2 -> { // A picape, com capim na caçamba.
                    for (i in 0..12) drawLine(mix(Color(0xFF8AB04A), Color(0xFFE0C04E), i / 12f), Offset(8f + i * 3.6f, -26f), Offset(5f + i * 3.9f, -41f - i % 3 * 3f), 3.4f, StrokeCap.Round)
                    drawPath(Path().apply { moveTo(3f, -11f); lineTo(3f, -31f); lineTo(54f, -31f); lineTo(58f, -50f); lineTo(80f, -50f); lineTo(92f, -31f); lineTo(113f, -28f); quadraticTo(118f, -26f, 117f, -11f); close() }, body); drawPath(Path().apply { moveTo(61f, -32f); lineTo(64f, -46f); lineTo(78f, -46f); lineTo(87f, -32f); close() }, GLASS); drawCircle(Color(0xFFFFF3C4), 4f, Offset(113f, -22f)); drawRect(dark, Offset(3f, -19f), Size(113f, 3f)); wheel(24f, 12f); wheel(94f, 12f)
                }
                3 -> { // O caminhão de melancias.
                    for (i in 0..5) for (j in 0..1) { val o = Offset(18f + i * 20f + j * 9f, -46f - j * 9f); if (j == 0 || i < 5) { drawCircle(Color(0xFF3E8A42), 11f, o); for (n in -1..1) drawPath(Path().apply { moveTo(o.x + n * 6f, o.y - 9f); quadraticTo(o.x + n * 9f, o.y, o.x + n * 6f, o.y + 9f) }, Color(0xFF1F5A2C), style = Stroke(2.2f)) } }
                    drawRect(Brush.verticalGradient(listOf(Color(0xFFC08A52), Color(0xFF8A5A30)), -42f, -14f), Offset(3f, -42f), Size(120f, 27f)); for (i in 0..1) drawRect(Color(0x553A200E), Offset(3f, -33f + i * 9f), Size(120f, 2f)); drawPath(Path().apply { moveTo(127f, -12f); lineTo(127f, -54f); lineTo(156f, -54f); quadraticTo(164f, -53f, 166f, -36f); lineTo(176f, -32f); lineTo(177f, -12f); close() }, body); drawPath(Path().apply { moveTo(134f, -36f); lineTo(134f, -49f); lineTo(154f, -49f); quadraticTo(159f, -46f, 160f, -36f); close() }, GLASS); drawCircle(Color(0xFFFFF3C4), 4.4f, Offset(173f, -22f)); drawRect(Color(0xFF4A4650), Offset(3f, -15f), Size(174f, 4f)); wheel(26f, 12f); wheel(54f, 12f); wheel(150f, 12f)
                }
                4 -> { // O ônibus.
                    drawRoundRect(body, Offset(2f, -58f), Size(w - 4f, 48f), CornerRadius(9f)); drawRect(Color(0xCCFFFFFF), Offset(2f, -27f), Size(w - 4f, 5f)); for (i in 0..5) drawRoundRect(GLASS, Offset(11f + i * 27f, -51f), Size(22f, 19f), CornerRadius(3f)); drawRoundRect(GLASS, Offset(w - 29f, -52f), Size(24f, 25f), CornerRadius(4f))
                    for (i in listOf(0, 2, 3, 5)) { drawCircle(listOf(Color(0xFF8A5A3A), Color(0xFFE0B088), Color(0xFF5E3A24), Color(0xFFC98E62))[i % 4], 5f, Offset(22f + i * 27f, -38f)) }; drawCircle(Color(0xFFFFF3C4), 4.4f, Offset(w - 7f, -18f)); wheel(38f, 12f); wheel(w - 42f, 12f)
                }
                else -> { // O trator.
                    drawRoundRect(body, Offset(42f, -37f), Size(52f, 23f), CornerRadius(6f)); drawRect(Color(0xFF3A3640), Offset(80f, -54f), Size(5f, 18f)); drawPath(Path().apply { moveTo(20f, -30f); lineTo(24f, -57f); lineTo(50f, -57f); lineTo(52f, -30f) }, Color(0xFF3A3640), style = Stroke(4f, join = StrokeJoin.Round)); drawRoundRect(dark, Offset(18f, -61f), Size(38f, 6f), CornerRadius(3f)); drawCircle(Color(0xFF8A5A3A), 6.4f, Offset(37f, -42f)); drawRoundRect(Color(0xFFE3C373), Offset(28f, -49f), Size(18f, 4f), CornerRadius(2f)); drawRoundRect(Color(0xFFE5503E), Offset(31f, -36f), Size(12f, 12f), CornerRadius(4f)); wheel(27f, 18f); for (i in 0..7) drawLine(Color(0xFF17141A), Offset(27f + cos(i * 0.785f) * 14f, -18f + sin(i * 0.785f) * 14f), Offset(27f + cos(i * 0.785f) * 19f, -18f + sin(i * 0.785f) * 19f), 4f); wheel(83f, 11f)
                }
            }
        }
        private fun DrawScope.engine() {
            val c = Color(0xFFD8452F); drawPath(Path().apply { moveTo(2f, -9f); lineTo(2f, -56f); lineTo(176f, -56f); cubicTo(210f, -55f, 236f, -34f, 238f, -9f); close() }, Brush.verticalGradient(listOf(mix(c, Color.White, 0.22f), c, mix(c, Color.Black, 0.3f)), -56f, -8f)); drawPath(Path().apply { moveTo(2f, -24f); lineTo(234f, -24f); lineTo(237f, -16f); lineTo(2f, -16f); close() }, Color(0xFFFBE9C6)); drawPath(Path().apply { moveTo(168f, -50f); cubicTo(192f, -50f, 208f, -42f, 216f, -31f); lineTo(168f, -31f); close() }, GLASS); for (i in 0..3) drawRoundRect(Color(0x44000000), Offset(18f + i * 32f, -47f), Size(22f, 14f), CornerRadius(3f)); drawCircle(Color(0xFFFFF3C4), 5f, Offset(228f, -20f)); drawRect(Color(0xFF2C282E), Offset(0f, -10f), Size(238f, 5f)); for (x in listOf(30f, 58f, 176f, 204f)) wheel(x, 9f)
        }
        private fun DrawScope.wagon(i: Int) {
            val c = listOf(Color(0xFF3F7FB4), Color(0xFFE0A62A), Color(0xFF4F9A62), Color(0xFF9A5A8E))[i]; drawRoundRect(Brush.verticalGradient(listOf(mix(c, Color.White, 0.18f), c, mix(c, Color.Black, 0.28f)), -54f, -8f), Offset(4f, -54f), Size(232f, 46f), CornerRadius(5f)); for (n in 0..6) drawRect(Color(0x33000000), Offset(18f + n * 32f, -54f), Size(3f, 46f)); if (i % 2 == 0) for (n in 0..15) drawCircle(listOf(Color(0xFF7A4B2E), Color(0xFF5E3820))[n % 2], 9f, Offset(14f + n * 14f, -54f - n % 3 * 2f)) else drawRoundRect(Color(0x33FFFFFF), Offset(96f, -48f), Size(48f, 34f), CornerRadius(3f)); drawRect(Color(0xFF2C282E), Offset(0f, -10f), Size(240f, 5f)); for (x in listOf(30f, 58f, 182f, 210f)) wheel(x, 9f)
        }
    }
}

/** A capa: o tatu na beira da estrada, medindo o fusca. */
internal fun DrawScope.crossing() {
    val u = size.width / 280f; val h = size.height / u; val art = CrossArt(u)
    drawRect(Color(0xFF8DB04A))
    scale(u, u, Offset.Zero) { with(art) { cover() }; with(CrossArt) { translate(138f, h - 3f) { drawOval(Color(0x44000000), Offset(-34f, -9f), Size(68f, 15f)); scale(1.75f, 1.75f, Offset.Zero) { armadillo(0, 0, 0.3f) } } } }
}
