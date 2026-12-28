package com.fglauncher.app

import com.fglauncher.app.core.Macro
import com.fglauncher.app.core.StartRule
import com.fglauncher.app.system.Learner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** O que não pode deixar uma TV presa ao ligar. O resto se vê na TV simulada: tools/partida.py. */
class PartidaTest {
    private val macros = listOf(
        Macro("cinema", "Cinema", listOf("input:hdmi1", "wait:700", "volume")),
        Macro("noite", "Noite", listOf("dim", "wait:300", "off")),
        Macro("dentro", "Uma dentro da outra", listOf("home", "macro:noite")),
        Macro("volta", "Chama a si mesma", listOf("home", "macro:volta")),
    )
    private fun ok(id: String) = StartRule.ok(id, macros)

    @Test fun `a TV nao se desliga nem reinicia sozinha ao ligar`() {
        for (id in listOf("off", "reboot", "key:26", "key: 223", "key:177", "macro:noite", "macro:dentro", "sh:reboot", "sh:svc power reboot", "sh:svc power shutdown", "sh:input keyevent 26", "sh:input keyevent --longpress KEYCODE_POWER",
            "sh:am force-stop a.b; input keyevent 223", "sh:setprop sys.powerctl reboot")) assertFalse(id, ok(id))
    }

    @Test fun `o resto continua podendo abrir quando a TV liga`() {
        for (id in listOf("app:com.google.android.youtube.tv", "input:hdmi2", "cam:1", "tool:recados", "channels", "sleep", "black", "key:3", "key:126", "macro:cinema", "macro:volta", "macro:apagada", "url:https://exemplo.com", "sh:am start -n a/b",
            "sh:svc power stayon true", "sh:input keyevent 3; sleep 26; input keyevent 4", "sh:input keyevent KEYCODE_WAKEUP")) assertTrue(id, ok(id))
    }

    @Test fun `um ajuste que nao existia volta a nao existir, e nao a um texto vazio`() {
        assertNull(Learner.real("")); assertNull(Learner.real("null")); assertNull(Learner.real(null)); assertEquals("0", Learner.real("0")); assertEquals("a b", Learner.real("a b"))
    }
}
