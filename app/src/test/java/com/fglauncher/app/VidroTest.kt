package com.fglauncher.app

import com.fglauncher.app.theme.Colors
import com.fglauncher.app.theme.Palette
import com.fglauncher.app.theme.Themes
import com.fglauncher.app.ui.kit.Tone
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** O controle do vidro precisa mudar o que se vê, e nenhuma posição dele pode deixar um texto ilegível. */
class VidroTest {
    private fun under(behind: Float, level: Float, strong: Boolean, c: Colors): Float {
        val tint = Tone.tint(level, strong)
        val k = Tone.give(behind, c.surface, tint, Tone.limit(c.surface, c, level), c.dark)
        val seen = if (c.dark) behind * k else 1 - (1 - behind) * k
        return seen * (1 - tint) + Tone.grey(c.surface) * tint
    }

    @Test fun `todo texto se le em qualquer intensidade e sobre qualquer fundo`() {
        for (t in Themes.all) for (dark in listOf(true, false)) for (strong in listOf(true, false)) for (level in 5..100 step 5) for (b in 0..20) {
            val c = Colors.of(Palette.of(t, dark)); val g = under(b / 20f, level / 100f, strong, c); val at = "${t.id} escuro=$dark intensidade=$level fundo=$b janela=$strong"
            assertTrue("texto: $at", Tone.ratio(Tone.grey(c.text), g) >= 5.2f)
            assertTrue("apoio: $at", Tone.ratio(Tone.grey(Tone.soft(c, level / 100f)), g) >= 3.4f)
            assertTrue("destaque: $at", Tone.ratio(Tone.grey(Tone.bright(c, level / 100f)), g) >= 3f)
        }
    }

    @Test fun `mais intensidade deixa ver mais do que esta atras`() {
        for (t in Themes.all) for (dark in listOf(true, false)) {
            val c = Colors.of(Palette.of(t, dark)); var before = -1f
            for (level in 10..100 step 10) {
                // O quanto o vidro muda entre um pedaço de fundo preto e um branco: é isso que os olhos leem como transparência.
                val clear = abs(under(1f, level / 100f, true, c) - under(0f, level / 100f, true, c))
                assertTrue("${t.id} escuro=$dark $level: $clear depois de $before", clear >= before - 0.004f); before = clear
            }
            assertTrue("${t.id} escuro=$dark cheio: $before", before >= 0.12f)
        }
    }
}
