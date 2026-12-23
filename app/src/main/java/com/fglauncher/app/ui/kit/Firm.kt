package com.fglauncher.app.ui.kit

import android.content.Context
import android.widget.FrameLayout

/**
 * A moldura de toda janela do launcher. Quando o Android já tirou uma janela da tela e ainda não avisou, ele diz por um instante que ela
 * tem zero de largura. Acontece, por exemplo, se a TV desliga o assistente com o painel rápido aberto. Uma interface medida assim faz contas
 * negativas e derruba o launcher inteiro, e com ele a tela inicial. Aqui essa medida para na porta: o conteúdo fica com a última que valia.
 */
open class Firm(context: Context) : FrameLayout(context) {
    private var blank = false

    override fun onMeasure(w: Int, h: Int) {
        blank = guard && (none(w) || none(h))
        if (blank) setMeasuredDimension(MeasureSpec.getSize(w), MeasureSpec.getSize(h)) else super.onMeasure(w, h)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) { if (!blank) super.onLayout(changed, l, t, r, b) }

    private fun none(spec: Int) = MeasureSpec.getMode(spec) != MeasureSpec.UNSPECIFIED && MeasureSpec.getSize(spec) < LEAST

    internal companion object {
        const val LEAST = 24
        /** Só os testes desligam, para saber o que aconteceria sem ela. */
        @Volatile var guard = true
    }
}
