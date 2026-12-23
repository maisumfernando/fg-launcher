package com.fglauncher.app.ui.games

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import com.fglauncher.app.games.Fair
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * A feira, as frutas e a capivara feirante. Tudo é traçado aqui, sem nenhum arquivo de imagem, nas medidas do jogo: 960 por 540.
 * @param k quantos pontos da tela valem uma medida do jogo.
 */
class FairArt(private val k: Float) {
    private val shelf = ArrayList<Lazy<Cel>>()
    private fun made(w: Float, h: Float, draw: DrawScope.() -> Unit) = lazy { Cel(w, h, k, draw) }.also { shelf += it }
    /** Desenha tudo de uma vez, fora da linha principal, para a partida já começar lisa. */
    fun warm() = shelf.forEach { it.value }

    private val bodies = Fair.SIZES.mapIndexed { i, r -> made(r * 2.3f, r * 2.3f) { translate(r * 1.15f, r * 1.15f) { scale(r / 100f, r / 100f, Offset.Zero) { fruit(i) } } } }
    /** A luz fica parada enquanto a fruta gira. */
    private val lights = Fair.SIZES.map { r -> made(r * 2.3f, r * 2.3f) { translate(r * 1.15f, r * 1.15f) { scale(r / 100f, r / 100f, Offset.Zero) { shine() } } } }
    private val back by made(960f, 540f) { market() }
    private val crate by made(400f, 420f) { box() }
    private val rim by made(400f, 60f) { sill() }

    /** Uma fruta no lugar dela, com o giro, o amassado e o tamanho de agora. */
    fun DrawScope.put(kind: Int, x: Float, y: Float, turn: Float, r: Float = Fair.SIZES[kind], squash: Float = 0f, alpha: Float = 1f) {
        val s = r / Fair.SIZES[kind]; val c = bodies[kind].value; val l = lights[kind].value
        translate(x, y + r * squash * 0.10f) { scale(s * (1 + squash * 0.09f), s * (1 - squash * 0.11f), Offset.Zero) {
            rotate(turn * 180f / PI.toFloat(), Offset.Zero) { with(c) { stamp(-w / 2, -h / 2, alpha = alpha) } }
            with(l) { stamp(-w / 2, -h / 2, alpha = alpha) }
        } }
    }

    fun DrawScope.scene(g: Fair, puffs: List<Puff>, glad: Float) {
        with(back) { stamp(0f, 0f) }
        with(crate) { stamp(280f, 120f) }
        // A linha: some quando há espaço e pulsa quando falta.
        val near = ((Fair.LINE + 90f - g.peak) / 90f).coerceIn(0f, 1f); val beat = if (g.danger > 0f) 0.65f + 0.35f * sin(g.time * 14f) else 1f
        drawLine(mix(Color(0xFFFFF1CF), Color(0xFFE5402E), maxOf(near * 0.7f, g.danger)).copy(alpha = (0.28f + 0.55f * near) * beat), Offset(Fair.LEFT + 4, Fair.LINE), Offset(Fair.RIGHT - 4, Fair.LINE), 2.4f, StrokeCap.Round, PathEffect.dashPathEffect(floatArrayOf(10f, 9f)))
        // Onde a fruta vai cair.
        if (g.phase != Fair.Phase.OVER && g.wait <= 0f) { val land = g.fruits.filter { abs(it.x - g.hand) < it.radius + Fair.SIZES[g.now] * 0.6f }.minOfOrNull { it.y - it.radius } ?: Fair.FLOOR; drawLine(Brush.verticalGradient(listOf(Color(0x66FFF6DD), Color(0x11FFF6DD)), Fair.HANG, land), Offset(g.hand, Fair.HANG + Fair.SIZES[g.now]), Offset(g.hand, land), 2.6f, StrokeCap.Round, PathEffect.dashPathEffect(floatArrayOf(7f, 8f))) }
        for (f in g.fruits) put(f.kind, f.x, f.y, f.turn, f.radius, f.squash)
        with(rim) { stamp(280f, 72f) }
        capybara(g.hand, g.time, if (g.phase == Fair.Phase.OVER) 1f else maxOf(g.danger, near * 0.5f), glad, if (g.wait > 0f) 1f - g.wait / 0.46f else 1f, g)
        for (p in puffs) { val a = ((p.life - p.age) / p.life * 1.5f).coerceIn(0f, 1f); drawCircle(p.color.copy(alpha = a * p.color.alpha), p.size * (0.5f + a * 0.5f), Offset(p.x, p.y)) }
    }

    // ---- A capivara ----

    /** Deitada na tábua, com o chapéu de palha e a fruta entre as patas. [worry] e [glad] vão de 0 a 1. */
    private fun DrawScope.capybara(x: Float, time: Float, worry: Float, glad: Float, ready: Float, g: Fair) {
        val r = Fair.SIZES[g.now] * (0.4f + 0.6f * ready); val y = Fair.HANG
        val breath = sin(time * 2.1f) * 0.9f; val hop = glad * abs(sin(time * 15f)) * 7f
        translate(x, 72f) {
            // O corpo atrás da cabeça, sumindo na tábua.
            val fur = Brush.verticalGradient(listOf(Color(0xFFB98050), Color(0xFF8A5631)), -46f, 12f)
            drawPath(Path().apply { moveTo(-20f, 6f); cubicTo(-10f, -34f - breath, 46f, -40f - breath, 78f, -20f); cubicTo(94f, -8f, 92f, 6f, 88f, 8f); close() }, fur)
            for (i in 0..6) drawLine(Color(0x33572F14), Offset(18f + i * 9f, -26f + i * 1.8f), Offset(22f + i * 9f, -20f + i * 1.8f), 1.6f, StrokeCap.Round)
        }
        // As patas descem até a fruta e se abrem quando ela cai.
        val grip = r + 3f; val open = (1f - ready) * 9f
        for (s in listOf(-1f, 1f)) {
            drawPath(Path().apply { moveTo(x + s * 21f, 76f); quadraticTo(x + s * (grip + 12f + open), 84f, x + s * (grip + open), y - 2f) }, Color(0xFF9A6238), style = Stroke(12f, cap = StrokeCap.Round))
            drawOval(Color(0xFF6B4122), Offset(x + s * (grip + open) - 7f, y - 6f), Size(14f, 15f))
        }
        if (g.phase != Fair.Phase.OVER) put(g.now, x, y - (1f - ready) * 16f, sin(time * 1.6f) * 0.06f, r, alpha = ready)
        translate(x, 60f - hop) { rotate(sin(time * 1.3f) * 1.6f + glad * sin(time * 22f) * 4f, Offset(0f, 14f)) { head(worry, glad, time) } }
    }

    companion object {
        private val DARK = Color(0xFF3A2412)

        /** A cabeça de frente: focinho grande, olhos calmos e o chapéu. O queixo fica em y = 26. */
        internal fun DrawScope.head(worry: Float, glad: Float, time: Float) {
            for (s in listOf(-1f, 1f)) { drawOval(Color(0xFF7A4A28), Offset(s * 27f - 8f, -27f), Size(16f, 15f)); drawOval(Color(0xFFC79070), Offset(s * 27f - 4.6f, -24f), Size(9f, 9f)) }
            drawRoundRect(Brush.verticalGradient(listOf(Color(0xFFC48C5B), Color(0xFFA36A3E)), -26f, 26f), Offset(-32f, -26f), Size(64f, 52f), CornerRadius(25f, 25f))
            // O focinho, quadrado como o de toda capivara.
            drawRoundRect(Brush.verticalGradient(listOf(Color(0xFFAE764A), Color(0xFF855030)), -6f, 28f), Offset(-23f, -7f), Size(46f, 35f), CornerRadius(15f, 15f))
            for (s in listOf(-1f, 1f)) drawOval(DARK, Offset(s * 8.5f - 3.6f, -1.5f), Size(7.2f, 5f))
            val sweat = worry > 0.55f
            drawPath(Path().apply { if (glad > 0.1f) { moveTo(-9f, 13f); quadraticTo(0f, 25f, 9f, 13f); close() } else if (sweat) { moveTo(-8f, 19f); quadraticTo(0f, 11f, 8f, 19f) } else { moveTo(-8f, 14f); quadraticTo(0f, 18f, 8f, 14f) } }, DARK, style = if (glad > 0.1f) androidx.compose.ui.graphics.drawscope.Fill else Stroke(2.4f, cap = StrokeCap.Round))
            if (glad > 0.1f) drawRect(Color.White, Offset(-4.5f, 13f), Size(9f, 4.4f))
            val blink = time % 3.7f < 0.13f
            for (s in listOf(-1f, 1f)) {
                val e = Offset(s * 21f, -10f)
                when {
                    glad > 0.1f -> drawPath(Path().apply { moveTo(e.x - 5.5f, e.y + 2f); quadraticTo(e.x, e.y - 7f, e.x + 5.5f, e.y + 2f) }, DARK, style = Stroke(2.8f, cap = StrokeCap.Round))
                    blink -> drawLine(DARK, e - Offset(5f, 0f), e + Offset(5f, 0f), 2.6f, StrokeCap.Round)
                    else -> { val big = if (sweat) 6.6f else 5.2f; drawCircle(if (sweat) Color.White else DARK, big, e); if (sweat) drawCircle(DARK, 3f, e + Offset(0f, 1.6f)) else { drawCircle(Color.White, 1.7f, e + Offset(1.4f, -1.8f)); drawArc(Color(0xFFA36A3E), 180f, 180f, true, Offset(e.x - 6f, e.y - 7.4f), Size(12f, 7f)) } }
                }
            }
            for (s in listOf(-1f, 1f)) drawCircle(Color(0x55E5705A), 5f, Offset(s * 26f, 3f))
            if (sweat) drawPath(Path().apply { moveTo(31f, -20f); quadraticTo(38f, -9f, 32f, -7f); quadraticTo(26f, -9f, 31f, -20f) }, Color(0xFF9FD8F2))
            // Chapéu de palha com fita.
            drawOval(Brush.verticalGradient(listOf(Color(0xFFE9C878), Color(0xFFB98A3C)), -36f, -20f), Offset(-41f, -35f), Size(82f, 17f))
            drawPath(Path().apply { moveTo(-23f, -27f); cubicTo(-22f, -52f, -10f, -56f, 0f, -52f); cubicTo(10f, -56f, 22f, -52f, 23f, -27f); quadraticTo(0f, -20f, -23f, -27f); close() }, Brush.horizontalGradient(listOf(Color(0xFFC99C4C), Color(0xFFF3DA96), Color(0xFFC99C4C)), -23f, 23f))
            drawPath(Path().apply { moveTo(-23f, -28f); lineTo(-22.4f, -36f); quadraticTo(0f, -29f, 22.4f, -36f); lineTo(23f, -28f); quadraticTo(0f, -21f, -23f, -28f); close() }, Color(0xFFC7402F))
            for (i in -3..3) drawLine(Color(0x44805A1E), Offset(i * 11f - 3f, -25f + abs(i) * 0.3f), Offset(i * 11f + 3f, -21f + abs(i) * 0.2f), 1.1f, StrokeCap.Round)
        }

        // ---- As frutas, com raio 100 em volta do zero ----

        private fun DrawScope.ball(a: Color, b: Color, c: Color) = drawCircle(Brush.radialGradient(listOf(a, b, c), Offset(-24f, -30f), 150f), 100f, Offset.Zero)
        internal fun DrawScope.shine() {
            drawCircle(Brush.radialGradient(0f to Color.Transparent, 0.74f to Color.Transparent, 1f to Color(0x59230A05), center = Offset(-20f, -26f), radius = 132f), 100f, Offset.Zero)
            rotate(-38f, Offset.Zero) { drawOval(Brush.verticalGradient(listOf(Color(0x99FFFFFF), Color(0x0AFFFFFF)), -86f, -44f), Offset(-38f, -87f), Size(76f, 40f)) }
            drawCircle(Color(0x55FFFFFF), 6f, Offset(-70f, -26f))
        }
        private fun DrawScope.leaf(x: Float, y: Float, long: Float, angle: Float, tone: Color) = rotate(angle, Offset(x, y)) {
            drawPath(Path().apply { moveTo(x, y); cubicTo(x + long * 0.25f, y - long * 0.34f, x + long * 0.72f, y - long * 0.26f, x + long, y); cubicTo(x + long * 0.72f, y + long * 0.22f, x + long * 0.25f, y + long * 0.24f, x, y); close() }, Brush.verticalGradient(listOf(mix(tone, Color.White, 0.18f), mix(tone, Color.Black, 0.18f)), y - long * 0.3f, y + long * 0.25f))
            drawLine(mix(tone, Color.Black, 0.35f), Offset(x + 3, y), Offset(x + long * 0.88f, y), long * 0.035f, StrokeCap.Round)
        }
        private inline fun around(n: Int, act: (Float, Float, Float) -> Unit) { for (i in 0 until n) { val a = i * 2 * PI.toFloat() / n; act(a, cos(a), sin(a)) } }

        internal fun DrawScope.fruit(kind: Int) {
            val luck = Random(kind + 11)
            when (kind) {
                // Jabuticaba: quase preta, com a estrelinha no umbigo.
                0 -> { ball(Color(0xFF7A4B86), Color(0xFF35183F), Color(0xFF170920)); around(5) { a, cx, cy -> drawLine(Color(0xFFB79A6A), Offset(18f, 24f), Offset(18f + cx * 17f, 24f + cy * 17f), 8f, StrokeCap.Round) }; drawCircle(Color(0xFF6B5230), 7f, Offset(18f, 24f)) }
                // Acerola: três gomos leves e o cabinho.
                1 -> {
                    ball(Color(0xFFFF7A5C), Color(0xFFE3262E), Color(0xFF99101F))
                    for (x in listOf(-34f, 34f)) drawPath(Path().apply { moveTo(x * 0.3f, -78f); quadraticTo(x * 1.5f, 0f, x * 0.4f, 92f) }, Color(0x55700A16), style = Stroke(9f, cap = StrokeCap.Round))
                    drawPath(Path().apply { moveTo(0f, -70f); quadraticTo(6f, -84f, 22f, -94f) }, Color(0xFF5E7A2C), style = Stroke(11f, cap = StrokeCap.Round)); leaf(4f, -72f, 62f, 24f, Color(0xFF4F9A3C)); leaf(-2f, -72f, 52f, 152f, Color(0xFF418433))
                }
                // Pitanga: gomos fundos, como uma lanterninha.
                2 -> {
                    ball(Color(0xFFFFA04C), Color(0xFFF0501E), Color(0xFFA81E10))
                    for (x in listOf(-78f, -46f, -15f, 15f, 46f, 78f)) { drawPath(Path().apply { moveTo(x * 0.12f, -90f); quadraticTo(x * 1.28f, 0f, x * 0.12f, 90f) }, Color(0x77841409), style = Stroke(9f, cap = StrokeCap.Round)); drawPath(Path().apply { moveTo(x * 0.12f + 6f, -78f); quadraticTo(x * 1.22f + 11f, 0f, x * 0.12f + 6f, 78f) }, Color(0x40FFD9A0), style = Stroke(6f, cap = StrokeCap.Round)) }
                    around(5) { a, cx, cy -> leaf(cx * 4, -80f + cy * 3, 42f, a * 57.3f, Color(0xFF6E9A3A)) }
                }
                // Pequi: aberto, com o caroço dourado que perfuma a casa.
                3 -> {
                    ball(Color(0xFFA6C95A), Color(0xFF6C9836), Color(0xFF3F6A22)); for (i in 0..22) { val a = luck.nextFloat() * 6.28f; val d = 84f + luck.nextFloat() * 11f; drawCircle(Color(0x553C5A1C), 3.4f, Offset(cos(a) * d, sin(a) * d)) }
                    drawCircle(Color(0xFFEFF2CC), 77f, Offset.Zero); drawCircle(Color(0xFFD9DFA0), 77f, Offset.Zero, style = Stroke(5f))
                    drawCircle(Brush.radialGradient(listOf(Color(0xFFFFDE63), Color(0xFFFBB417), Color(0xFFDE8A0C)), Offset(-14f, -18f), 74f), 59f, Offset.Zero)
                    for (i in 0..15) { val a = luck.nextFloat() * 6.28f; val d = luck.nextFloat() * 46f; drawLine(Color(0x55B86A00), Offset(cos(a) * d, sin(a) * d), Offset(cos(a) * (d + 9f), sin(a) * (d + 9f)), 4f, StrokeCap.Round) }
                }
                // Limão, cortado ao meio.
                4 -> {
                    ball(Color(0xFF9CCF4A), Color(0xFF5FA22C), Color(0xFF33701D)); drawCircle(Color(0xFFEAF3C6), 84f, Offset.Zero); drawCircle(Color(0xFFC9E07A), 78f, Offset.Zero)
                    around(9) { a, cx, cy -> rotate(a * 57.2958f, Offset.Zero) { drawPath(Path().apply { moveTo(11f, 0f); lineTo(66f, -19f); quadraticTo(78f, 0f, 66f, 19f); close() }, Brush.horizontalGradient(listOf(Color(0xFFD8EC8E), Color(0xFF9CC941)), 10f, 74f)); drawPath(Path().apply { moveTo(11f, 0f); lineTo(66f, -19f); quadraticTo(78f, 0f, 66f, 19f); close() }, Color(0xFFEFF7D2), style = Stroke(4.4f, join = StrokeJoin.Round)) } }
                    drawCircle(Color(0xFFF2F8DC), 11f, Offset.Zero)
                }
                // Goiaba, cortada: a polpa rosa e as sementes em roda.
                5 -> {
                    ball(Color(0xFFD6DE6E), Color(0xFF9FBA45), Color(0xFF6B8C2C)); drawCircle(Color(0xFFF7C9B4), 88f, Offset.Zero)
                    drawCircle(Brush.radialGradient(listOf(Color(0xFFF2607A), Color(0xFFF0708A), Color(0xFFF89AA4)), Offset.Zero, 84f), 82f, Offset.Zero); drawCircle(Color(0xFFE2486A), 48f, Offset.Zero)
                    for (i in 0..33) { val a = i * 2.399f; val d = 13f + 33f * (i / 33f); rotate(a * 57.3f + 40f, Offset(cos(a) * d, sin(a) * d)) { drawOval(Color(0xFFFBE3B0), Offset(cos(a) * d - 5f, sin(a) * d - 3.4f), Size(10f, 6.8f)) } }
                }
                // Laranja, com os poros e a folha.
                6 -> {
                    ball(Color(0xFFFFC04A), Color(0xFFFB8B14), Color(0xFFC95A06)); for (i in 0..74) { val a = luck.nextFloat() * 6.28f; val d = 94f * kotlin.math.sqrt(luck.nextFloat()); drawCircle(Color(0x4DB84E00), 2.6f, Offset(cos(a) * d, sin(a) * d)) }
                    leaf(2f, -66f, 58f, -16f, Color(0xFF4B9A3A)); around(5) { a, cx, cy -> drawLine(Color(0xFF5A7F2A), Offset(0f, -64f), Offset(cx * 13f, -64f + cy * 13f), 7f, StrokeCap.Round) }; drawCircle(Color(0xFF7A5A2A), 6f, Offset(0f, -64f))
                }
                // Maracujá, cortado: sementes escuras na polpa.
                7 -> {
                    ball(Color(0xFFFFE06A), Color(0xFFF3BB1E), Color(0xFFBE8008)); for (i in 0..16) { val a = luck.nextFloat() * 6.28f; drawCircle(Color(0x44A86A00), 3f, Offset(cos(a) * 93f, sin(a) * 93f)) }
                    drawCircle(Color(0xFFFFF6DC), 86f, Offset.Zero); drawCircle(Color(0xFFF6DDA2), 70f, Offset.Zero); drawCircle(Brush.radialGradient(listOf(Color(0xFFFFB31E), Color(0xFFF29408)), Offset.Zero, 66f), 65f, Offset.Zero)
                    for (i in 0..22) { val a = i * 2.399f + 0.4f; val d = 10f + 45f * kotlin.math.sqrt(i / 22f); val o = Offset(cos(a) * d, sin(a) * d); drawCircle(Color(0x88FFD766), 12f, o); rotate(a * 57.3f, o) { drawOval(Color(0xFF2B1A12), Offset(o.x - 8f, o.y - 5f), Size(16f, 10f)); drawOval(Color(0x66FFFFFF), Offset(o.x - 5f, o.y - 3.6f), Size(5f, 3f)) } }
                }
                // Manga: do verde ao vermelho, como as do quintal.
                8 -> {
                    drawCircle(Brush.linearGradient(listOf(Color(0xFFE8412E), Color(0xFFF4872A), Color(0xFFFFC23A), Color(0xFFB6C43E)), Offset(-80f, -70f), Offset(76f, 84f)), 100f, Offset.Zero); for (i in 0..52) { val a = luck.nextFloat() * 6.28f; val d = 92f * kotlin.math.sqrt(luck.nextFloat()); drawCircle(Color(0x55FFE9A8), 1.4f + luck.nextFloat() * 1.8f, Offset(cos(a) * d, sin(a) * d)) }
                    drawPath(Path().apply { moveTo(4f, -80f); quadraticTo(2f, -90f, 8f, -98f) }, Color(0xFF6A4A22), style = Stroke(9f, cap = StrokeCap.Round)); leaf(4f, -82f, 66f, 32f, Color(0xFF3F8A38)); leaf(0f, -82f, 54f, 146f, Color(0xFF55A044))
                }
                // Coco seco: a casca com fibras e os três furos.
                9 -> {
                    ball(Color(0xFFB07A4A), Color(0xFF7C4C28), Color(0xFF452612)); for (i in 0..150) { val a = luck.nextFloat() * 6.28f; val d = 94f * kotlin.math.sqrt(luck.nextFloat()); val o = Offset(cos(a) * d, sin(a) * d * 0.98f); val l = 5f + luck.nextFloat() * 9f; drawLine((if (i % 2 == 0) Color(0xFFD0A06C) else Color(0xFF3B200E)).copy(alpha = 0.34f), o, o + Offset((o.y) * 0.05f + 2f, l), 1.7f, StrokeCap.Round) }
                    for ((x, y) in listOf(-22f to -20f, 22f to -20f, 0f to 14f)) { drawCircle(Color(0xFF2A150A), 12f, Offset(x, y)); drawCircle(Color(0x66C79460), 12f, Offset(x, y), style = Stroke(2.6f)) }
                }
                // Melancia, cortada ao meio: o prêmio.
                else -> {
                    ball(Color(0xFF5DAE4A), Color(0xFF2F7A34), Color(0xFF164D22)); around(18) { a, cx, cy -> drawLine(Color(0x8812401C), Offset(cx * 91f, cy * 91f), Offset(cx * 94f, cy * 94f), 9f, StrokeCap.Round) }
                    drawCircle(Color(0xFFD8EDB8), 90f, Offset.Zero); drawCircle(Color(0xFFF7D9C4), 84f, Offset.Zero); drawCircle(Brush.radialGradient(listOf(Color(0xFFFF6A5E), Color(0xFFF23F46), Color(0xFFE02C3C)), Offset.Zero, 82f), 80f, Offset.Zero)
                    for ((n, d) in listOf(7 to 31f, 13 to 57f)) around(n) { a, cx, cy -> val o = Offset(cx * d, cy * d); rotate(a * 57.3f, o) { drawPath(Path().apply { moveTo(o.x - 7f, o.y); quadraticTo(o.x + 2f, o.y - 6.6f, o.x + 6f, o.y); quadraticTo(o.x + 2f, o.y + 6.6f, o.x - 7f, o.y); close() }, Color(0xFF2A1210)); drawCircle(Color(0x88FFFFFF), 1.3f, o + Offset(1f, -2f)) } }
                }
            }
        }

        // ---- A feira ----

        private fun DrawScope.awning(x: Float, y: Float, w: Float, h: Float, a: Color, b: Color, n: Int) {
            val s = w / n
            for (i in 0 until n) { val t = if (i % 2 == 0) a else b; drawPath(Path().apply { moveTo(x + i * s, y); lineTo(x + (i + 1) * s, y); lineTo(x + (i + 1) * s, y + h); quadraticTo(x + (i + 0.5f) * s, y + h + s * 0.62f, x + i * s, y + h); close() }, Brush.verticalGradient(listOf(mix(t, Color.Black, 0.16f), t, mix(t, Color.Black, 0.10f)), y, y + h + s * 0.4f)) }
        }
        private fun DrawScope.pile(x: Float, y: Float, kind: Int, w: Float, r: Float, rows: Int, seed: Int) {
            val luck = Random(seed)
            for (row in rows - 1 downTo 0) { val n = ((w - row * r * 1.7f) / (r * 1.75f)).toInt(); for (i in 0 until n) { val px = x + w / 2 + (i - (n - 1) / 2f) * r * 1.75f + luck.nextFloat() * 2; val py = y - r * 0.5f - row * r * 1.24f; translate(px, py) { rotate(luck.nextFloat() * 360f, Offset.Zero) { scale(r / 100f, r / 100f, Offset.Zero) { fruit(kind) } }; scale(r / 100f, r / 100f, Offset.Zero) { shine() } } } }
        }
        private fun DrawScope.stand(x: Float, y: Float, w: Float, h: Float, kinds: List<Int>, r: Float, seed: Int) {
            val part = w / kinds.size
            kinds.forEachIndexed { i, f -> pile(x + i * part + 5, y + 8, f, part - 10, r, 3, seed + i) }
            for (i in 0..2) { val t = mix(Color(0xFFB07A43), Color(0xFF8A5A2E), i / 2f); drawRoundRect(Brush.verticalGradient(listOf(mix(t, Color.White, 0.10f), mix(t, Color.Black, 0.14f)), y + i * h / 3, y + (i + 1) * h / 3), Offset(x, y + i * h / 3), Size(w, h / 3 - 3f), CornerRadius(3f)) }
            for (i in 0..kinds.size) drawRect(Color(0xFF6E4522), Offset(x + (i * part - 5f).coerceIn(0f, w - 10f), y - 3f), Size(10f, h + 2f))
        }

        internal fun DrawScope.market() {
            drawRect(Brush.verticalGradient(listOf(Color(0xFF7FC4D8), Color(0xFFF7E3B4), Color(0xFFF3C98A)), 0f, 420f))
            // Casario do outro lado da rua, desbotado pela luz da manhã.
            val walls = listOf(0xFFE8B79A, 0xFFF0D6A0, 0xFFB9CFC0, 0xFFE6A58E, 0xFFD8C6DA, 0xFFF2DCAE, 0xFFC6D6DE)
            for (i in 0..6) { val x = i * 140f - 10f; val top = 178f + (i * 37 % 46); drawRect(mix(Color(walls[i]), Color(0xFFF7E3B4), 0.30f), Offset(x, top), Size(142f, 260f)); drawPath(Path().apply { moveTo(x - 5, top); lineTo(x + 71f, top - 30f); lineTo(x + 147f, top); close() }, mix(Color(0xFFB4664A), Color(0xFFF7E3B4), 0.30f)); for (j in 0..1) drawRoundRect(mix(Color(0xFF5E7F86), Color(0xFFF7E3B4), 0.35f), Offset(x + 22f + j * 60f, top + 28f), Size(36f, 52f), CornerRadius(18f, 18f)) }
            drawRect(Brush.verticalGradient(listOf(Color(0xFFC9A880), Color(0xFF9C7C5C)), 400f, 540f), Offset(0f, 400f), Size(960f, 140f))
            for (i in 0..60) { val l = Random(i); drawOval(Color(0x2A5E4430), Offset(l.nextFloat() * 960f, 420f + l.nextFloat() * 118f), Size(20f + l.nextFloat() * 26f, 5f)) }
            // Bandeirinhas de um lado a outro.
            val tones = listOf(Color(0xFFE5503E), Color(0xFFF6B32A), Color(0xFF3E9A6A), Color(0xFF3B78B8), Color(0xFFE58AA8))
            fun rope(x0: Float, y0: Float, x1: Float, y1: Float, sag: Float, n: Int, seed: Int) {
                drawPath(Path().apply { moveTo(x0, y0); quadraticTo((x0 + x1) / 2, (y0 + y1) / 2 + sag * 2, x1, y1) }, Color(0xFF7A6248), style = Stroke(1.6f))
                for (i in 0 until n) { val e = (i + 0.5f) / n; val x = x0 + (x1 - x0) * e; val y = y0 + (y1 - y0) * e + sag * 4 * e * (1 - e); drawPath(Path().apply { moveTo(x - 9f, y); lineTo(x + 9f, y); lineTo(x + 9f, y + 21f); lineTo(x, y + 14f); lineTo(x - 9f, y + 21f); close() }, tones[(i + seed) % tones.size]) }
            }
            rope(-10f, 126f, 300f, 118f, 26f, 11, 0); rope(660f, 118f, 970f, 126f, 26f, 11, 2)
            // As duas bancas vizinhas.
            for ((x, kinds, tint) in listOf(Triple(-24f, listOf(6, 8), Color(0xFF2F8A5E)), Triple(672f, listOf(4, 1), Color(0xFF3672B4)))) {
                drawRect(Color(0xFF7A5230), Offset(x + 14f, 150f), Size(9f, 330f)); drawRect(Color(0xFF7A5230), Offset(x + 289f, 150f), Size(9f, 330f))
                drawRect(Brush.verticalGradient(listOf(Color(0x66301A0C), Color(0x22301A0C)), 190f, 420f), Offset(x + 22f, 190f), Size(268f, 220f))
                stand(x + 6f, 398f, 300f, 78f, kinds, 19f, 3)
                awning(x - 10f, 142f, 332f, 44f, tint, Color(0xFFFBF1DC), 9)
            }
            drawRect(Brush.verticalGradient(listOf(Color(0x00201008), Color(0x55201008)), 380f, 540f), Offset(0f, 380f), Size(960f, 160f))
        }

        /** O caixote, por trás das frutas. O canto dele fica em 280, 120. */
        internal fun DrawScope.box() {
            val l = Fair.LEFT - 280f; val r = Fair.RIGHT - 280f; val f = Fair.FLOOR - 120f
            drawRoundRect(Color(0x55180C04), Offset(6f, 20f), Size(388f, 396f), CornerRadius(14f))
            drawRect(Color(0xFF3A2412), Offset(l, 14f), Size(r - l, f - 14f))
            for (i in 0..5) { val h = (f - 14f) / 6; val y = 14f + i * h; drawRect(Brush.verticalGradient(listOf(Color(0xFF6E4A2B), Color(0xFF58381F)), y, y + h), Offset(l, y), Size(r - l, h - 2.5f)); for (j in 0..3) { val luck = Random(i * 9 + j); val gx = l + 10 + luck.nextFloat() * 250f; drawLine(Color(0x33291505), Offset(gx, y + 8 + j * h / 5), Offset(gx + 40 + luck.nextFloat() * 50f, y + 8 + j * h / 5), 1.6f, StrokeCap.Round) } }
            drawRect(Brush.verticalGradient(listOf(Color(0x33000000), Color(0x00000000), Color(0x44000000)), 14f, f), Offset(l, 14f), Size(r - l, f - 14f))
            for (x in listOf(l - 24f, r)) { drawRoundRect(Brush.horizontalGradient(listOf(Color(0xFFE0B070), Color(0xFFB98146), Color(0xFF8E5D2D)), x, x + 24f), Offset(x, 4f), Size(24f, f + 18f), CornerRadius(5f)); for (y in listOf(34f, 190f, 356f)) { drawCircle(Color(0xFF5A3A1C), 3.2f, Offset(x + 12f, y)); drawCircle(Color(0x88FFE9C0), 1.2f, Offset(x + 11f, y - 1f)) } }
            drawRoundRect(Brush.verticalGradient(listOf(Color(0xFFD9A763), Color(0xFF93612F)), f, f + 22f), Offset(l - 28f, f), Size(r - l + 56f, 24f), CornerRadius(5f))
        }

        /** A tábua em que a capivara se deita. O canto dela fica em 280, 72. */
        internal fun DrawScope.sill() {
            drawRoundRect(Color(0x44180C04), Offset(0f, 10f), Size(400f, 13f), CornerRadius(5f))
            drawRoundRect(Brush.verticalGradient(listOf(Color(0xFFE9BE80), Color(0xFFA8713A)), 2f, 16f), Offset(-2f, 2f), Size(404f, 14f), CornerRadius(5f))
            for (i in 0..7) drawLine(Color(0x44643E18), Offset(14f + i * 49f, 6f + i % 3 * 3f), Offset(46f + i * 47f, 6f + i % 3 * 3f), 1.4f, StrokeCap.Round)
            for (x in listOf(8f, 368f)) drawRoundRect(Brush.horizontalGradient(listOf(Color(0xFFE0B070), Color(0xFF8E5D2D)), x, x + 24f), Offset(x, 14f), Size(24f, 46f), CornerRadius(3f))
        }
    }
}

/** A capa: a capivara de olho numa pilha de frutas. */
internal fun DrawScope.stall() {
    val u = size.width / 280f
    drawRect(Brush.verticalGradient(listOf(Color(0xFFFBD38A), Color(0xFFF2A65A), Color(0xFFB9622E))))
    scale(u, u, Offset.Zero) {
        val h = size.height / u
        for (i in 0..11) drawPath(Path().apply { moveTo(140f, h * 0.55f); lineTo(140f + 320f * cos(i * 0.524f), h * 0.55f + 320f * sin(i * 0.524f)); lineTo(140f + 320f * cos(i * 0.524f + 0.26f), h * 0.55f + 320f * sin(i * 0.524f + 0.26f)); close() }, Color(0x22FFF6D8))
        with(FairArt) {
            translate(138f, h * 0.44f) { scale(1.12f, 1.12f, Offset.Zero) { head(0f, 0f, 1f) } }
            for ((kind, x, y, r) in listOf(listOf(10f, 40f, -4f, 46f), listOf(8f, 228f, 2f, 42f), listOf(6f, 98f, 6f, 27f), listOf(7f, 158f, 3f, 31f), listOf(5f, 190f, 12f, 21f), listOf(1f, 124f, -14f, 12f), listOf(3f, 76f, 16f, 15f), listOf(0f, 187f, -20f, 10f), listOf(4f, 262f, 22f, 20f))) translate(x, h + y - r * 0.62f) { rotate(x * 3, Offset.Zero) { scale(r / 100f, r / 100f, Offset.Zero) { fruit(kind.toInt()) } }; scale(r / 100f, r / 100f, Offset.Zero) { shine() } }
        }
    }
}
