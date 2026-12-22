package com.fglauncher.app.ui.games

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import com.fglauncher.app.games.Floor
import com.fglauncher.app.games.Piece
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Os ladrilhos. Cada cor tem um desenho próprio, dos pisos antigos de casa de avó: dá para diferenciar sem depender da cor, e
 * vizinhos iguais se completam, como no piso de verdade. [cell] é o lado de um ladrilho, nas medidas da tela dividida por [k].
 */
class FloorArt(val cell: Float, k: Float) {
    private val tiles by lazy { (1..Floor.COLORS).map { c -> Cel(cell, cell, k) { tile(c, cell) } } }
    private val bare by lazy {
        Cel(cell * Floor.SIZE, cell * Floor.SIZE, k) {
            // O contrapiso: cimento alisado, com a linha do pedreiro marcando as casas.
            drawRect(Color(0xFF57504A)); val luck = Random(3)
            for (i in 0..520) drawCircle(if (i % 3 == 0) Color.White.copy(alpha = 0.035f) else Color.Black.copy(alpha = 0.06f), 1f + luck.nextFloat() * 5f, Offset(luck.nextFloat() * size.width, luck.nextFloat() * size.height))
            for (y in 0 until Floor.SIZE) for (x in 0 until Floor.SIZE) { val e = cell * 0.045f; drawRoundRect(Color.Black.copy(alpha = if ((x + y) % 2 == 0) 0.17f else 0.10f), Offset(x * cell + e, y * cell + e), Size(cell - 2 * e, cell - 2 * e), CornerRadius(cell * 0.09f)) }
        }
    }
    /** Prepara as figuras fora da linha principal, para a primeira aparição não engasgar. */
    fun warm() { tiles.size; bare.w }

    fun DrawScope.floor() = with(bare) { stamp(0f, 0f) }
    fun DrawScope.one(color: Int, x: Float, y: Float, s: Float = 1f, alpha: Float = 1f, filter: ColorFilter? = null) = with(tiles[color - 1]) { stamp(x + cell * (1 - s) / 2, y + cell * (1 - s) / 2, cell * s, cell * s, alpha, filter) }
    fun DrawScope.piece(p: Piece, x: Float, y: Float, s: Float = 1f, alpha: Float = 1f, filter: ColorFilter? = null) = p.cells.forEach { (a, b) -> with(tiles[p.color - 1]) { stamp(x + a * cell * s, y + b * cell * s, cell * s, cell * s, alpha, filter) } }

    companion object {
        /** A cor que resume cada ladrilho, para faíscas e contornos. */
        val INK = listOf(Color(0xFF4B8FD8), Color(0xFFD86A3F), Color(0xFF3FA36B), Color(0xFFE8B23A), Color(0xFFB05A8C))

        fun DrawScope.tile(color: Int, s: Float) {
            val e = s * 0.03f; val r = CornerRadius(s * 0.09f); val at = Offset(e, e); val box = Size(s - 2 * e, s - 2 * e); val mid = Offset(s / 2, s / 2)
            fun petal(angle: Float, near: Float, far: Float, wide: Float, c: Color) = rotate(angle, mid) { drawPath(Path().apply { moveTo(mid.x, mid.y - near * s); cubicTo(mid.x + wide * s, mid.y - (near + (far - near) * 0.35f) * s, mid.x + wide * s * 0.7f, mid.y - (near + (far - near) * 0.85f) * s, mid.x, mid.y - far * s); cubicTo(mid.x - wide * s * 0.7f, mid.y - (near + (far - near) * 0.85f) * s, mid.x - wide * s, mid.y - (near + (far - near) * 0.35f) * s, mid.x, mid.y - near * s); close() }, c) }
            fun corners(radius: Float, c: Color, line: Float = 0f) = clipRect(e, e, s - e, s - e) { for (x in listOf(e, s - e)) for (y in listOf(e, s - e)) if (line > 0f) drawCircle(c, radius * s, Offset(x, y), style = Stroke(line * s)) else drawCircle(c, radius * s, Offset(x, y)) }
            fun diamond(q: Float, c: Color) = drawPath(Path().apply { moveTo(mid.x, mid.y - q * s); lineTo(mid.x + q * s, mid.y); lineTo(mid.x, mid.y + q * s); lineTo(mid.x - q * s, mid.y); close() }, c)
            when (color) {
                1 -> { drawRoundRect(Color(0xFFEAF0F4), at, box, r); corners(0.36f, Color(0xFF2E6FBF)); corners(0.20f, Color(0xFFEAF0F4)); corners(0.11f, Color(0xFF7FB2E5)); for (i in 0..3) petal(i * 90f, 0.03f, 0.30f, 0.09f, Color(0xFF2E6FBF)); drawCircle(Color(0xFFF2C14E), s * 0.055f, mid) }
                2 -> { drawRoundRect(Color(0xFFC65A33), at, box, r); for (i in 0..3) petal(45f + i * 90f, 0.05f, 0.56f, 0.15f, Color(0xFFF7E2C8)); for (i in 0..3) petal(45f + i * 90f, 0.14f, 0.44f, 0.06f, Color(0xFFC65A33)); corners(0.12f, Color(0xFF8E3719)); drawCircle(Color(0xFF8E3719), s * 0.085f, mid); drawCircle(Color(0xFFF4B36B), s * 0.04f, mid) }
                3 -> { drawRoundRect(Color(0xFF2F8A57), at, box, r); corners(0.44f, Color(0xFFDDF0D9), 0.055f); corners(0.27f, Color(0xFF8FD0A0), 0.05f); val star = Path().apply { for (i in 0..15) { val a = i * PI / 8; val q = if (i % 2 == 0) 0.25f else 0.12f; val x = mid.x + (cos(a) * q * s).toFloat(); val y = mid.y + (sin(a) * q * s).toFloat(); if (i == 0) moveTo(x, y) else lineTo(x, y) }; close() }; drawPath(star, Color(0xFFF2F8EA)); drawCircle(Color(0xFF2F8A57), s * 0.06f, mid) }
                4 -> { drawRoundRect(Color(0xFFE9B43C), at, box, r); diamond(0.47f, Color(0xFF6E4A1E)); diamond(0.37f, Color(0xFFFBE7B0)); diamond(0.25f, Color(0xFFE08A2A)); diamond(0.12f, Color(0xFF6E4A1E)); corners(0.13f, Color(0xFFFBE7B0)) }
                else -> { drawRoundRect(Color(0xFF7A3560), at, box, r); clipRect(e, e, s - e, s - e) { val h = (s - 2 * e) / 2; for (i in 0..1) for (j in 0..1) { val x = e + i * h; val y = e + j * h; val up = (i + j) % 2 == 0; drawPath(Path().apply { if (up) { moveTo(x, y + h); lineTo(x + h, y); lineTo(x + h, y + h) } else { moveTo(x, y); lineTo(x + h, y + h); lineTo(x, y + h) }; close() }, Color(0xFFE7B8D2)) } }; drawCircle(Color(0xFF7A3560), s * 0.17f, mid); drawCircle(Color(0xFFF7E3EE), s * 0.12f, mid); drawCircle(Color(0xFFC9709F), s * 0.06f, mid) }
            }
            // O esmalte: brilho em cima, sombra embaixo.
            drawRoundRect(Brush.linearGradient(listOf(Color.White.copy(alpha = 0.30f), Color.White.copy(alpha = 0f), Color.Black.copy(alpha = 0.16f)), at, Offset(s, s)), at, box, r)
            drawRoundRect(Color.White.copy(alpha = 0.30f), at + Offset(s * 0.012f, s * 0.012f), Size(box.width - s * 0.024f, box.height - s * 0.024f), r, style = Stroke(s * 0.02f)); drawRoundRect(Color.Black.copy(alpha = 0.35f), at, box, r, style = Stroke(s * 0.014f))
        }
    }
}
