package com.fglauncher.app.core

import kotlin.math.abs

/**
 * A conta da ampliação da tela, sem nada do Android, para se poder testar. O que se vê é um pedaço da tela, do tamanho dela dividido pela escala, com o
 * centro em algum ponto. As medidas são sempre as da tela sem ampliar.
 */
object Magnify {
    /** Os tamanhos oferecidos. */
    val SIZES = listOf(1.5f, 2f, 3f, 4f, 6f)
    /** Folga entre o item em foco e a borda do que se vê, em parte do que se vê: o vizinho aparece, e a pessoa sabe que há mais. */
    private const val EDGE = 0.10f

    fun tidy(scale: Float): Float = SIZES.minBy { abs(it - scale) }
    /** O tamanho seguinte. Depois do maior, volta ao menor: um botão só dá a volta em todos. */
    fun next(scale: Float): Float = SIZES[(SIZES.indexOf(tidy(scale)) + 1) % SIZES.size]
    fun step(scale: Float, by: Int): Float = SIZES[(SIZES.indexOf(tidy(scale)) + by).coerceIn(SIZES.indices)]

    /** O centro, sem deixar a vista passar da borda da tela. */
    fun hold(center: Float, size: Float, scale: Float): Float = (size / scale / 2).let { half -> if (half * 2 >= size) size / 2 else center.coerceIn(half, size - half) }

    /** De um ponto da imagem ampliada, como o Android informa, para a tela sem ampliar; e o contrário. */
    fun real(seen: Float, center: Float, size: Float, scale: Float): Float = seen / scale + center - size / scale / 2
    fun seen(real: Float, center: Float, size: Float, scale: Float): Float = (real - center + size / scale / 2) * scale

    /**
     * Para onde o centro vai, num dos eixos, para o trecho de [from] a [to] aparecer inteiro, andando o mínimo. Se ele não cabe na vista, vale o começo dele;
     * com [back], o fim, que é o começo de quem lê da direita para a esquerda. Se a vista já está toda dentro dele, nada se mexe.
     */
    fun reach(center: Float, from: Float, to: Float, size: Float, scale: Float, back: Boolean = false): Float {
        val view = size / scale; val low = center - view / 2; val high = center + view / 2; val edge = view * EDGE
        val want = when {
            to - from > view - 2 * edge -> if (from <= low && to >= high) center else if (back) to + edge - view / 2 else from - edge + view / 2
            from - edge < low -> from - edge + view / 2
            to + edge > high -> to + edge - view / 2
            else -> center
        }
        return hold(want, size, scale)
    }

    /** Um item que ocupa quase a tela toda, como um vídeo ou uma página, não diz para onde olhar. */
    fun tells(w: Float, h: Float, screenW: Float, screenH: Float): Boolean = w > 0 && h > 0 && !(w > screenW * 0.92f && h > screenH * 0.80f)
}
