package com.fglauncher.app.ui.kit

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.fglauncher.app.theme.Colors
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * As contas de leitura do vidro. A transparência é a que a pessoa escolheu, sempre; quem cede é a imagem de trás, que escurece
 * nos temas escuros e clareia nos claros só o bastante para a letra se ler. É o que um vidro fumê faz com a rua ao sol.
 */
object Tone {
    /** A claridade percebida, de 0 a 1: cinzas iguais a ela dão o mesmo contraste que a cor. */
    fun grey(r: Float, g: Float, b: Float) = (0.2126f * lin(r) + 0.7152f * lin(g) + 0.0722f * lin(b)).pow(1 / 2.2f)
    fun grey(c: Color) = grey(c.red, c.green, c.blue)
    fun lin(v: Float) = v.coerceIn(0f, 1f).pow(2.2f)
    fun ratio(a: Float, b: Float) = (max(lin(a), lin(b)) + 0.05f) / (min(lin(a), lin(b)) + 0.05f)

    /** Quanta cor o vidro tem na intensidade [level], de 0 a 1. [strong] é para onde há texto corrido. */
    fun tint(level: Float, strong: Boolean) = if (strong) 0.96f + (0.14f - 0.96f) * level else 0.70f + (0.05f - 0.70f) * level

    /** O tom dos textos de apoio. Quanto mais transparente o vidro, mais ele se aproxima do texto principal. */
    fun soft(c: Colors, level: Float) = lerp(c.muted, c.text, 0.5f * level)

    /** O destaque, quando é a cor de uma letra sobre o vidro. Quanto mais transparente o vidro, mais ele se aproxima do texto principal. */
    fun bright(c: Colors, level: Float) = lerp(c.accent, c.text, 0.12f + (if (c.dark) 0.28f else 0.37f) * level)

    /** A claridade mais distante de [base] em que os textos do tema ainda se leem com folga. */
    fun limit(base: Color, c: Colors, level: Float): Float {
        val under = grey(base); val main = grey(c.text); val soft = grey(soft(c, level)); val softly = min(3.7f, ratio(soft, under) * 0.9f); val way = if (c.dark) 0.01f else -0.01f
        var v = under
        while (v + way in 0f..1f && ratio(main, v + way) >= 5.4f && ratio(soft, v + way) >= softly) v += way
        return v
    }

    /** De quanto a imagem de trás precisa ceder, de 0 (some) a 1 (fica como é), para caber em [limit] com a cor [tint] por cima. */
    fun give(behind: Float, base: Color, tint: Float, limit: Float, dark: Boolean): Float {
        val under = grey(base)
        val room = ((limit - under * tint) / (1 - tint).coerceAtLeast(0.02f)).coerceIn(0f, 1f)
        return if (dark) { if (behind <= room) 1f else room / behind } else { if (behind >= room) 1f else (1 - room) / (1 - behind) }
    }

    /** Quanto de [base] é preciso pôr sobre um fundo de claridade [behind] para se ler sem vidro nenhum: o véu das outras telas. */
    fun cover(behind: Float, base: Color, c: Colors): Float {
        val under = grey(base); val edge = limit(base, c, 0f)
        return if (c.dark && behind <= edge || !c.dark && behind >= edge) 0f else ((behind - edge) / (behind - under)).coerceIn(0f, 0.96f)
    }
}
