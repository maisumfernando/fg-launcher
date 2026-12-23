package com.fglauncher.app

import android.accessibilityservice.AccessibilityServiceInfo
import com.fglauncher.app.system.Reader
import com.fglauncher.app.system.Reader.Helper
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A tela só deixa de ser descrita quando quem está ligado, com certeza, não a lê. */
class LeituraTest {
    private val me = "com.fglauncher.app"
    private val plain = AccessibilityServiceInfo.FEEDBACK_GENERIC
    private val mine = Helper(me, plain, 32, seesWindows = true, fromMaker = false)

    @Test fun soOAssistenteDoLauncher() = assertFalse(Reader.needs(listOf(mine), me, touch = false))
    @Test fun semServicoNenhumFicaComoEsta() = assertTrue(Reader.needs(emptyList(), me, touch = false))
    @Test fun comLeitorDeTela() {
        assertTrue(Reader.needs(listOf(mine, Helper("com.google.android.marvin.talkback", AccessibilityServiceInfo.FEEDBACK_SPOKEN, -1, true, false)), me, touch = false))
        assertTrue(Reader.needs(listOf(mine), me, touch = true))
        // Um leitor de outra casa, que fala ou vibra.
        assertTrue(Reader.needs(listOf(mine, Helper("org.leitor", AccessibilityServiceInfo.FEEDBACK_HAPTIC, 32, true, true)), me, touch = false))
        // Quem acompanha o foco e lê janelas pode estar comandando a tela pela voz.
        assertTrue(Reader.needs(listOf(mine, Helper("org.comando", plain, -1, true, false)), me, touch = false))
    }
    @Test fun outroRemapeadorDeBotoesNaoLe() = assertFalse(Reader.needs(listOf(mine, Helper("org.botoes", plain, 32, seesWindows = true, fromMaker = false), Helper("com.fabrica.tv", plain, -1, seesWindows = true, fromMaker = true)), me, touch = false))
}
