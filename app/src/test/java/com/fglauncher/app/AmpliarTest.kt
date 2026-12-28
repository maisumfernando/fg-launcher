package com.fglauncher.app

import com.fglauncher.app.core.Magnify
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A conta da ampliação da tela: até onde a imagem anda e como ela acompanha o item em foco. */
class AmpliarTest {
    private val w = 1920f
    private fun perto(a: Float, b: Float) = assertEquals(a, b, 0.51f)

    @Test fun osTamanhosDaoAVolta() {
        assertEquals(listOf(2f, 3f, 4f, 6f, 1.5f), Magnify.SIZES.map(Magnify::next)); assertEquals(2f, Magnify.tidy(2.2f)); assertEquals(6f, Magnify.step(6f, 1)); assertEquals(1.5f, Magnify.step(2f, -1))
    }

    @Test fun aVistaNaoPassaDaBorda() {
        perto(480f, Magnify.hold(0f, w, 2f)); perto(1440f, Magnify.hold(5_000f, w, 2f)); perto(960f, Magnify.hold(100f, w, 1f))
    }

    @Test fun irEVoltarDaNoMesmoLugar() { for (s in Magnify.SIZES) for (x in listOf(0f, 333f, 1919f)) perto(x, Magnify.real(Magnify.seen(x, 700f, w, s), 700f, w, s)) }

    @Test fun acompanhaAndandoOMinimo() {
        // A 2x, com o centro em 960, vê-se de 480 a 1440, com folga de 96.
        perto(960f, Magnify.reach(960f, 700f, 900f, w, 2f)); perto(1500f + 96 - 480, Magnify.reach(960f, 1300f, 1500f, w, 2f)); perto(500f - 96 + 480, Magnify.reach(960f, 500f, 700f, w, 2f))
        perto(480f, Magnify.reach(960f, 0f, 200f, w, 2f)); perto(1440f, Magnify.reach(960f, 1800f, 1920f, w, 2f))
    }

    @Test fun oQueNaoCabeMostraOComeco() {
        perto(600f - 96 + 480, Magnify.reach(200f + 480, 600f, 1700f, w, 2f)); perto(1300f + 96 - 480, Magnify.reach(1440f, 100f, 1300f, w, 2f, back = true))
        // Quem já está dentro de um texto comprido não é levado de volta ao começo dele a cada tecla.
        perto(900f, Magnify.reach(900f, 100f, 1800f, w, 2f))
    }

    @Test fun aTelaInteiraNaoDizParaOndeOlhar() { assertFalse(Magnify.tells(1920f, 1080f, w, 1080f)); assertFalse(Magnify.tells(0f, 40f, w, 1080f)); assertTrue(Magnify.tells(1920f, 120f, w, 1080f)) }
}
