package com.fglauncher.app.core

/** Uma faixa de pintura que leva mais do que isto, em milissegundos, já atrasa a interface. */
const val SLOW = 45L

/**
 * De quantas em quantas linhas pintar um fundo, para que nenhuma faixa segure a placa de vídeo. Numa placa boa, todas têm o tamanho [tall] de sempre. Numa
 * fraca, um desenho pesado vai em faixas mais finas; mas, se o que demora é o recado até a placa, e não o desenho, faixas finas só somariam recados.
 */
class Slices(private val tall: Int) {
    private val least = maxOf(tall / 4, 3).coerceAtMost(tall)
    private var seen = 0; private var lines = 0; private var spent = 0L
    /** Quantas linhas pintar agora. A primeira faixa é fininha: só preparar o desenho já demora. */
    var step = maxOf(tall / 8, 3).coerceAtMost(tall); private set

    /** A faixa de [n] linhas levou [ms]. */
    fun took(n: Int, ms: Long) {
        val before = lines; val then = spent; seen++; if (seen > 1) { lines = n; spent = ms }
        step = when {
            seen == 1 -> least
            seen == 2 -> minOf(n * 2, tall)
            n != before -> {
                val line = ((ms - then).toFloat() / (n - before)).coerceAtLeast(0.02f); val send = (ms - line * n).coerceAtLeast(0f)
                (maxOf(SLOW - send, send) / line).toInt().coerceIn(least, tall)
            }
            ms < SLOW / 2 -> minOf(step * 2, tall)
            ms > SLOW * 2 && step > least -> maxOf(step / 2, least)
            else -> step
        }
    }
}
