package com.fglauncher.app.ui.games

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Uma figura desenhada uma vez, na nitidez da tela, e depois só carimbada. É o que deixa um cenário cheio de detalhes andar liso
 * numa TV: por quadro, a placa de vídeo só copia imagens prontas.
 * @param w largura e [h] altura, nas medidas do jogo; @param k quantos pontos da tela valem uma dessas medidas.
 */
class Cel(val w: Float, val h: Float, private val k: Float, draw: DrawScope.() -> Unit) {
    private val image = ImageBitmap(ceil(w * k).toInt().coerceAtLeast(1), ceil(h * k).toInt().coerceAtLeast(1)).also { b ->
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(b).apply { scale(k, k) }, Size(w, h), draw)
    }
    private val source = IntSize(image.width, image.height)

    /** Carimba com o canto de cima à esquerda em [x], [y], nas medidas do jogo: quem chama já ampliou o desenho em [k]. */
    fun DrawScope.stamp(x: Float, y: Float, wide: Float = w, tall: Float = h, alpha: Float = 1f, filter: ColorFilter? = null) {
        // A ampliação é desfeita, para cada ponto da imagem cair num ponto da tela.
        scale(1 / k, 1 / k, Offset.Zero) { drawImage(image, IntOffset.Zero, source, IntOffset((x * k).roundToInt(), (y * k).roundToInt()), IntSize((wide * k).roundToInt(), (tall * k).roundToInt()), alpha, colorFilter = filter, filterQuality = FilterQuality.Low) }
    }
}

internal fun mix(a: Color, b: Color, t: Float) = androidx.compose.ui.graphics.lerp(a, b, t.coerceIn(0f, 1f))
