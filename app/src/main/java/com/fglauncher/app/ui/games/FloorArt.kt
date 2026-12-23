package com.fglauncher.app.ui.games

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import com.fglauncher.app.games.Floor
import com.fglauncher.app.games.Piece
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/**
 * As gelatinas. Vizinhas da mesma cor se juntam num corpo só, e cada corpo tem um rosto, com um jeito para cada cor. Dentro da
 * massa há também um desenho miúdo diferente em cada uma: dá para diferenciar sem depender da cor. [cell] é o lado de uma casa,
 * nas medidas da tela dividida por [k].
 */
class FloorArt(val cell: Float, k: Float) {
    /** De cada cor, as dezesseis emendas possíveis: em cima, à direita, embaixo e à esquerda. */
    private val bodies by lazy { List(Floor.COLORS * 16) { i -> Cel(cell, cell, k) { jelly(i / 16 + 1, i % 16, cell) } } }
    private val bare by lazy {
        Cel(cell * Floor.SIZE, cell * Floor.SIZE, k) {
            // A bandeja: escura e lisa, com uma cova rasa para cada gelatina.
            drawRect(Brush.verticalGradient(listOf(Color(0xFF353042), Color(0xFF262233))))
            for (y in 0 until Floor.SIZE) for (x in 0 until Floor.SIZE) { val e = cell * 0.06f; val at = Offset(x * cell + e, y * cell + e); val box = Size(cell - 2 * e, cell - 2 * e); val r = CornerRadius(cell * 0.24f); drawRoundRect(Color.Black.copy(alpha = 0.26f), at, box, r); drawRoundRect(Color(0xFF3C3650), at + Offset(0f, cell * 0.035f), Size(box.width, box.height - cell * 0.035f), r) }
        }
    }
    /** Prepara as figuras fora da linha principal, para a primeira aparição não engasgar. */
    fun warm() { bodies.size; bare.w }

    fun DrawScope.floor() = with(bare) { stamp(0f, 0f) }
    fun DrawScope.one(color: Int, x: Float, y: Float, s: Float = 1f, alpha: Float = 1f, filter: ColorFilter? = null, joins: Int = 0) = with(bodies[(color - 1) * 16 + joins]) { stamp(x + cell * (1 - s) / 2, y + cell * (1 - s) / 2, cell * s, cell * s, alpha, filter) }

    /** O tabuleiro inteiro. [faces] vem de [faces], e os olhos acompanham o ponto [look]. */
    fun DrawScope.board(cells: IntArray, faces: List<Int>, look: Offset?, blink: Boolean) {
        val n = Floor.SIZE
        for (i in cells.indices) if (cells[i] != 0) one(cells[i], i % n * cell, i / n * cell, joins = joins(i % n, i / n) { a, b -> a in 0 until n && b in 0 until n && cells[b * n + a] == cells[i] })
        for (y in 1 until n) for (x in 1 until n) { val c = cells[y * n + x]; if (c != 0 && cells[y * n + x - 1] == c && cells[(y - 1) * n + x] == c && cells[(y - 1) * n + x - 1] == c) knot(c, x * cell, y * cell, cell) }
        for (i in faces) { val at = Offset((i % n + 0.5f) * cell, (i / n + 0.5f) * cell); face(cells[i], at, cell, look?.let { toward(at, it) } ?: Offset.Zero, blink) }
    }

    fun DrawScope.piece(p: Piece, x: Float, y: Float, s: Float = 1f, alpha: Float = 1f, filter: ColorFilter? = null, blink: Boolean = false, glad: Boolean = false) {
        val all = p.cells.toSet()
        p.cells.forEach { (a, b) -> with(bodies[(p.color - 1) * 16 + joins(a, b) { c, d -> (c to d) in all }]) { stamp(x + a * cell * s, y + b * cell * s, cell * s, cell * s, alpha, filter) } }
        for ((a, b) in p.cells) if ((a - 1 to b) in all && (a to b - 1) in all && (a - 1 to b - 1) in all) knot(p.color, x + a * cell * s, y + b * cell * s, cell * s, alpha, filter)
        val (a, b) = heart(p.cells); face(p.color, Offset(x + (a + 0.5f) * cell * s, y + (b + 0.5f) * cell * s), cell * s, if (glad) Offset(0f, 0.5f) else Offset.Zero, blink)
    }

    /** O ponto em que quatro casas da mesma gelatina se encontram: sem isto, sobraria um furo no meio. */
    private fun DrawScope.knot(color: Int, x: Float, y: Float, s: Float, alpha: Float = 1f, filter: ColorFilter? = null) { val e = s * 0.042f; drawRect(INK[color - 1], Offset(x - e, y - e), Size(e * 2, e * 2), alpha, colorFilter = filter) }

    companion object {
        /** A cor que resume cada gelatina, para faíscas e contornos. */
        val INK = listOf(Color(0xFF3E9BE8), Color(0xFFF2654A), Color(0xFF3DB87A), Color(0xFFF7B928), Color(0xFFB060D8))

        private fun joins(x: Int, y: Int, same: (Int, Int) -> Boolean) = (if (same(x, y - 1)) 1 else 0) + (if (same(x + 1, y)) 2 else 0) + (if (same(x, y + 1)) 4 else 0) + (if (same(x - 1, y)) 8 else 0)
        /** A casa mais perto do meio: é nela que fica o rosto. */
        private fun heart(cells: List<Pair<Int, Int>>): Pair<Int, Int> { val x = cells.sumOf { it.first } / cells.size.toDouble(); val y = cells.sumOf { it.second } / cells.size.toDouble(); return cells.minBy { hypot(it.first - x, it.second - y) } }
        private fun toward(a: Offset, b: Offset): Offset { val d = b - a; val l = hypot(d.x, d.y); return if (l < 1f) Offset.Zero else d / l }

        /** Uma casa para o rosto de cada corpo: os vizinhos da mesma cor formam um só. */
        fun faces(cells: IntArray): List<Int> {
            val n = Floor.SIZE; val seen = BooleanArray(cells.size); val out = ArrayList<Int>()
            for (i in cells.indices) if (cells[i] != 0 && !seen[i]) {
                val body = ArrayList<Pair<Int, Int>>(); val open = ArrayDeque(listOf(i)); seen[i] = true
                while (open.isNotEmpty()) { val c = open.removeFirst(); val x = c % n; val y = c / n; body += x to y; for ((a, b) in listOf(x - 1 to y, x + 1 to y, x to y - 1, x to y + 1)) { val j = b * n + a; if (a in 0 until n && b in 0 until n && !seen[j] && cells[j] == cells[i]) { seen[j] = true; open += j } } }
                heart(body).let { (a, b) -> out += b * n + a }
            }
            return out
        }

        /** Uma casa de gelatina, com os cantos redondos só onde ela não continua na vizinha. */
        fun DrawScope.jelly(color: Int, joins: Int, s: Float) {
            val up = joins and 1 != 0; val right = joins and 2 != 0; val down = joins and 4 != 0; val left = joins and 8 != 0
            val c = INK[color - 1]; val e = s * 0.035f; val r = CornerRadius(s * 0.27f); val none = CornerRadius.Zero
            val box = Rect(e, e, s - e, s - e)
            val body = Path().apply {
                addRoundRect(RoundRect(box, if (up || left) none else r, if (up || right) none else r, if (down || right) none else r, if (down || left) none else r))
                // A emenda tem a mesma largura do corpo, para não sobrar um dente no canto de dentro.
                if (up) addRect(Rect(e, 0f, s - e, e + 1)); if (down) addRect(Rect(e, s - e - 1, s - e, s)); if (left) addRect(Rect(0f, e, e + 1, s - e)); if (right) addRect(Rect(s - e - 1, e, s, s - e))
            }
            drawPath(body, c)
            clipPath(body) {
                val tone = mix(c, Color.White, 0.30f).copy(alpha = 0.55f); val luck = Random(color * 16 + joins)
                // O recheio: bolhas, corações, folhas, estrelas e losangos, conforme a cor.
                for (i in 0..4) { val at = Offset(s * (0.14f + luck.nextFloat() * 0.72f), s * (0.16f + luck.nextFloat() * 0.70f)); val q = s * (0.035f + luck.nextFloat() * 0.035f)
                    when (color) {
                        1 -> drawCircle(tone, q, at, style = Stroke(s * 0.016f))
                        2 -> { drawCircle(tone, q * 0.72f, at - Offset(q * 0.5f, 0f)); drawCircle(tone, q * 0.72f, at + Offset(q * 0.5f, 0f)); drawPath(Path().apply { moveTo(at.x - q * 1.15f, at.y + q * 0.2f); lineTo(at.x + q * 1.15f, at.y + q * 0.2f); lineTo(at.x, at.y + q * 1.4f); close() }, tone) }
                        3 -> rotate(luck.nextFloat() * 180f, at) { drawOval(tone, at - Offset(q * 1.4f, q * 0.6f), Size(q * 2.8f, q * 1.2f)) }
                        4 -> drawPath(Path().apply { for (n in 0..9) { val a = -PI / 2 + n * PI / 5; val d = if (n % 2 == 0) q * 1.4f else q * 0.6f; val x = at.x + (cos(a) * d).toFloat(); val y = at.y + (sin(a) * d).toFloat(); if (n == 0) moveTo(x, y) else lineTo(x, y) }; close() }, tone)
                        else -> rotate(45f, at) { drawRect(tone, at - Offset(q * 0.8f, q * 0.8f), Size(q * 1.6f, q * 1.6f)) }
                    }
                }
                // A luz entra por cima, e a base fica mais escura; por dentro do corpo, nada muda, para a emenda não aparecer.
                if (!up) { drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.42f), Color.White.copy(alpha = 0f)), 0f, s * 0.42f), Offset.Zero, Size(s, s * 0.42f)); val a = if (left) 0f else s * 0.22f; val b = if (right) s else s * 0.78f; drawLine(Color.White.copy(alpha = 0.75f), Offset(a, s * 0.125f), Offset(b, s * 0.125f), s * 0.05f, if (left || right) StrokeCap.Butt else StrokeCap.Round) }
                if (!down) drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0f), Color.Black.copy(alpha = 0.26f)), s * 0.62f, s), Offset(0f, s * 0.62f), Size(s, s * 0.38f))
                if (!left) drawRect(Brush.horizontalGradient(listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0f)), 0f, s * 0.22f), Offset.Zero, Size(s * 0.22f, s))
                if (!right) drawRect(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 0f), Color.Black.copy(alpha = 0.15f)), s * 0.78f, s), Offset(s * 0.78f, 0f), Size(s * 0.22f, s))
                // Um vinco de leve conta as casas de quem está emendado.
                if (right) drawLine(Color.Black.copy(alpha = 0.13f), Offset(s, s * 0.18f), Offset(s, s * 0.82f), s * 0.035f, StrokeCap.Round); if (left) drawLine(Color.Black.copy(alpha = 0.13f), Offset(0f, s * 0.18f), Offset(0f, s * 0.82f), s * 0.035f, StrokeCap.Round)
                if (down) drawLine(Color.Black.copy(alpha = 0.13f), Offset(s * 0.18f, s), Offset(s * 0.82f, s), s * 0.035f, StrokeCap.Round); if (up) drawLine(Color.Black.copy(alpha = 0.13f), Offset(s * 0.18f, 0f), Offset(s * 0.82f, 0f), s * 0.035f, StrokeCap.Round)
            }
        }

        /** O rosto de cada cor: a azul com sono, a coral risonha, a verde de um olho só, a amarela espantada e a roxa de língua para fora. */
        fun DrawScope.face(color: Int, at: Offset, s: Float, look: Offset, blink: Boolean) = translate(at.x, at.y) { scale(s / 100f, s / 100f, Offset.Zero) {
            val ink = mix(INK[color - 1], Color.Black, 0.74f); val g = Offset(look.x * 4.4f, look.y * 4.4f)
            fun eye(x: Float, y: Float, r: Float, lid: Float = 0f) {
                if (blink) { drawLine(ink, Offset(x - r * 0.9f, y + 2f), Offset(x + r * 0.9f, y + 2f), 5f, StrokeCap.Round); return }
                drawCircle(Color.White, r, Offset(x, y)); val p = Offset(x + g.x * r / 14f, y + 1.5f + g.y * r / 14f); drawCircle(ink, r * 0.58f, p); drawCircle(Color.White, r * 0.21f, p + Offset(r * 0.18f, -r * 0.22f))
                if (lid > 0f) { drawArc(mix(INK[color - 1], Color.Black, 0.12f), 180f, 180f, true, Offset(x - r - 1f, y - r - 1f), Size(r * 2 + 2f, (r * 2 + 2f) * lid * 2)); drawLine(ink, Offset(x - r, y - r + r * 2 * lid), Offset(x + r, y - r + r * 2 * lid), 4f, StrokeCap.Round) }
            }
            fun smile(w: Float, y: Float, deep: Float) = drawPath(Path().apply { moveTo(-w, y); quadraticTo(0f, y + deep, w, y) }, ink, style = Stroke(5f, cap = StrokeCap.Round))
            when (color) {
                1 -> { eye(-17f, -4f, 13f, 0.5f); eye(17f, -4f, 13f, 0.5f); smile(9f, 19f, 7f) }
                2 -> { eye(-17f, -8f, 13f); eye(17f, -8f, 13f); drawPath(Path().apply { moveTo(-15f, 11f); lineTo(15f, 11f); quadraticTo(13f, 31f, 0f, 31f); quadraticTo(-13f, 31f, -15f, 11f); close() }, ink); drawRoundRect(Color.White, Offset(-7f, 11f), Size(14f, 6.4f), CornerRadius(2f)) }
                3 -> { eye(0f, -7f, 20f); smile(12f, 23f, 8f) }
                4 -> { eye(-16f, -7f, 12f); eye(16f, -7f, 12f); drawOval(ink, Offset(-6.5f, 11f), Size(13f, 16f)); for (x in listOf(-31f, 31f)) drawOval(Color(0xFFF2784A).copy(alpha = 0.6f), Offset(x - 7f, 6f), Size(14f, 8f)) }
                else -> { eye(-17f, -6f, 13f); eye(17f, -6f, 13f, 0.32f); smile(15f, 14f, 10f); drawPath(Path().apply { moveTo(1f, 18.6f); lineTo(13f, 17f); quadraticTo(15f, 30f, 8f, 30.6f); quadraticTo(1f, 30f, 1f, 18.6f); close() }, Color(0xFFFF8CA8)) }
            }
        } }
    }
}
