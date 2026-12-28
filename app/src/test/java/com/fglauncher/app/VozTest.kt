package com.fglauncher.app

import com.fglauncher.app.core.Speech
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A resposta do assistente de voz, que no Google TV aparece no aplicativo da tela inicial de fábrica. */
class VozTest {
    private val x = "com.google.android.apps.tv.launcherx"
    private fun fica(tela: String, home: Boolean = false, ha: Long = 3_000) = Speech.answers("$x.$tela", x, home, ha)

    @Test fun `a resposta a quem acabou de falar fica na tela`() {
        assertTrue(fica("entity.EntityActivity")); assertTrue(fica("gateway.LauncherDeepLink", ha = 20_000))
        assertTrue("o Gemini, a qualquer hora", fica("gemini.chat.ChatActivity", ha = 9_000_000))
    }

    @Test fun `sem falar com a TV, vale o de sempre`() {
        assertFalse(fica("entity.EntityActivity", ha = 60_000)); assertFalse(fica("dashboard.DashboardActivity", ha = 60_000))
    }

    @Test fun `a tela inicial de fabrica nunca passa por resposta`() {
        assertFalse(fica("home.HomeActivity", home = true)); assertFalse(Speech.answers("android.app.Dialog", x, false, 1_000)); assertFalse(Speech.answers(null, x, false, 1_000))
    }

    @Test fun `o nome do aplicativo nao conta`() = assertFalse(Speech.answers("com.marca.voice.home.Lista", "com.marca.voice.home", false, 90_000))
}
