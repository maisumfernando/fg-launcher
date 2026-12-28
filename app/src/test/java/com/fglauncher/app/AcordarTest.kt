package com.fglauncher.app

import com.fglauncher.app.core.Morning
import com.fglauncher.app.core.Morning.Verdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A TV que acabou de ligar: o painel rápido não abre sem ninguém pedir, e o aplicativo escolhido abre. */
class AcordarTest {
    private val hour = 3_600_000L

    @Test fun `ao ligar a TV, uma janela dela nao e um pedido de painel`() {
        for (named in listOf(true, false)) for (reaches in listOf(true, false)) for (lit in listOf(0L, 900L, 4_000L, 7_900L)) {
            assertEquals("nome $named, passa $reaches, $lit ms", Verdict.HOME, Morning.judge(named, hour, reaches, lit, mine = true))
            assertEquals("por cima de um filme", Verdict.LEAVE, Morning.judge(named, hour, reaches, lit, mine = false))
        }
        // Uma TV lenta ainda se arruma aos quinze segundos.
        assertEquals(Verdict.HOME, Morning.judge(false, hour, false, 15_000, true)); assertEquals(Verdict.HOME, Morning.judge(true, hour, true, 15_000, true))
    }

    @Test fun `a engrenagem continua abrindo o painel do launcher`() {
        // A TV abre o painel dela junto com o nosso: a pessoa acabou de apertar.
        for (lit in listOf(3_000L, 15_000L, hour)) for (named in listOf(true, false)) for (mine in listOf(true, false)) assertEquals(Verdict.TRADE, Morning.judge(named, 300, true, lit, mine))
        // Numa TV em que o botão não passa pelo launcher, a janela dela é o único sinal.
        assertEquals(Verdict.TRADE, Morning.judge(named = true, hour, reaches = false, litAgo = 9_000, mine = true)); assertEquals(Verdict.TRADE, Morning.judge(named = false, hour, reaches = false, litAgo = hour, mine = false))
        // E um painel que a TV chama de painel, aberto por outro caminho, continua dando lugar ao do launcher.
        assertEquals(Verdict.TRADE, Morning.judge(named = true, hour, reaches = true, litAgo = hour, mine = true))
    }

    @Test fun `uma janela desconhecida sem ninguem apertar nada nunca abre o painel onde o botao passa pelo launcher`() {
        assertEquals(Verdict.HOME, Morning.judge(named = false, hour, reaches = true, litAgo = hour, mine = true)); assertEquals(Verdict.LEAVE, Morning.judge(named = false, hour, reaches = true, litAgo = hour, mine = false))
    }

    @Test fun `a janela com que o Google TV escolhe onde amanhecer nunca e um painel`() {
        val x = "com.google.android.apps.tv.launcherx.coreservices.bootmode.DispatchActivity"
        assertTrue(Morning.wakes(x)); assertFalse(Morning.wakes("com.google.android.apps.tv.launcherx.dashboard.DashboardActivity")); assertFalse(Morning.wakes(null))
        // Ela aparece com a TV desligando, muito depois de a tela ter acendido, e numa TV cuja engrenagem o launcher nunca viu.
        for (reaches in listOf(true, false)) for (lit in listOf(0L, 700L, hour)) { assertEquals(Verdict.HOME, Morning.judge(false, hour, reaches, lit, mine = true, waking = true)); assertEquals(Verdict.LEAVE, Morning.judge(false, hour, reaches, lit, mine = false, waking = true)) }
    }

    private val home = { p: String -> p == "fg" || p == "tv" }

    @Test fun `o aplicativo escolhido abre quando a TV liga pelo controle`() {
        assertTrue(Morning.opens("app:globo", hour, "fg", "fg", home)); assertTrue("dormiu num filme", Morning.opens("app:globo", hour, "netflix", "netflix", home))
        assertTrue("a TV acordou na tela dela", Morning.opens("app:globo", hour, "netflix", "tv", home)); assertTrue("sem o assistente, não se sabe", Morning.opens("app:globo", hour, null, null, home))
        assertTrue("uma entrada", Morning.opens("input:hdmi1", hour, "fg", "fg", home)); assertTrue("ligada da tomada", Morning.opens("app:globo", Long.MAX_VALUE, null, "fg", home))
    }

    @Test fun `e nao abre quando a TV acendeu por outro motivo`() {
        assertFalse("nada escolhido", Morning.opens("", hour, "fg", "fg", home)); assertFalse("a tela só piscou", Morning.opens("app:globo", 1_500, "fg", "fg", home))
        assertFalse("já é ele", Morning.opens("app:globo", hour, "globo", "globo", home)); assertFalse("o celular mandou um vídeo", Morning.opens("app:globo", hour, "fg", "youtube", home))
        assertFalse("o botão da Netflix ligou a TV", Morning.opens("app:globo", hour, "youtube", "netflix", home))
    }
}
