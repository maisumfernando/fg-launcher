package com.fglauncher.app.ui.kit

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable

/**
 * O fundo da janela, por baixo de tudo. Quando a imagem de fundo cobre a tela inteira, ninguém o vê, e pintá-lo seria uma tela inteira de trabalho
 * jogada fora a cada quadro. Numa placa de vídeo fraca, isso conta.
 * @param alone a janela é a única a desenhar. Quando o launcher é desenhado noutra camada, como nas TVs 4K, o fundo volta a valer.
 */
class Floor(private val color: Int, private val alone: () -> Boolean) : Drawable() {
    var hidden = false
        set(v) { if (field != v) { field = v; invalidateSelf() } }
    override fun draw(canvas: Canvas) { if (!hidden || !alone()) canvas.drawColor(color) }
    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(filter: ColorFilter?) = Unit
    @Deprecated("O Android já não pergunta") override fun getOpacity() = PixelFormat.OPAQUE
}
