package com.fglauncher.app

import com.fglauncher.app.core.AmbientKind
import com.fglauncher.app.core.Config
import com.fglauncher.app.core.Macro
import com.fglauncher.app.core.Power
import com.fglauncher.app.core.Store
import com.fglauncher.app.core.Turn
import com.fglauncher.app.system.Falls
import com.fglauncher.app.system.Learner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** A TV que liga não pode ser desligada pelo que se abre com ela, nem ficar presa reiniciando. */
class PartidaTest {
    @get:Rule val pasta = TemporaryFolder()
    private val macros = listOf(Macro("a", "Cinema", listOf("warm:40", "app:x")), Macro("b", "Noite", listOf("app:x", "wait:300", "off")), Macro("c", "Por dentro", listOf("macro:b")), Macro("d", "Volta em si", listOf("macro:d")))
    private fun corta(id: String) = Power.cuts(id, macros)

    @Test fun `o que desliga ou reinicia a TV nao serve para quando ela liga`() {
        for (x in listOf("off", "reboot", "key:26", "key:223", "key:276", "key: 177", "key:179", "key:6", "macro:b", "macro:c", "sh:reboot", "sh:svc power reboot", "sh:svc power shutdown", "sh:sleep 5; reboot -p", "sh:/system/bin/reboot", "sh:input keyevent 26",
            "sh:input keyevent --longpress KEYCODE_POWER", "sh:input keyevent SLEEP", "sh:setprop sys.powerctl reboot", "sh:am restart", "sh:am force-stop a.b; input keyevent 223", "sh:input keyevent ENDCALL")) assertTrue(x, corta(x))
    }

    @Test fun `o resto continua servindo`() {
        for (x in listOf("", "app:com.netflix.ninja", "input:HW5", "cam:1", "sleep", "sleep:30", "black", "screensaver", "macro:a", "macro:d", "macro:nenhuma", "key:3", "key:164", "wait:500", "url:https://exemplo.com/reboot", "http:http://10.0.0.2/reboot", "text:reboot",
            "sh:input keyevent 3", "sh:am start -n a.b/.C", "sh:settings put global x 26", "sh:svc wifi enable", "sh:am force-stop com.reboot.app", "sh:cmd bluetooth_manager enable", "sh:sleep 5; input keyevent 24", "sh:svc power stayon true", "sh:input keyevent 3; sleep 26; input keyevent 4", "sh:input keyevent KEYCODE_WAKEUP")) assertFalse(x, corta(x))
    }

    @Test fun `um ajuste que nao existia volta a nao existir, e nao a um texto vazio`() {
        assertNull(Learner.real("")); assertNull(Learner.real("null")); assertNull(Learner.real(null)); assertEquals("0", Learner.real("0")); assertEquals("a b", Learner.real("a b"))
    }

    private val dia = 1_798_500_000_000L

    /** Uma TV que reinicia [vezes] seguidas, e a conta que o launcher faz ao nascer em cada partida. */
    private fun presa(vezes: Int, desde: Turn?, dura: Long, completa: Boolean = true): Turn {
        var t = desde; var wall = dia; var n = 7
        repeat(vezes) { i ->
            t = Turn.next(t, 31_000L + i % 3 * 400, wall, n); if (completa) n++
            t = t!!.beat(31_000L + i % 3 * 400 + dura, wall + dura).copy(count = n); wall += dura + 40_000
        }
        return Turn.next(t, 31_000, wall, n)
    }

    @Test fun `tres partidas curtas seguidas sao uma TV presa`() {
        val boa = Turn(30_000, 9_000_000, dia - 30_000, 7, 0, true)
        assertEquals(1, presa(1, boa, 12_000).short); assertFalse(presa(2, boa, 12_000).looping)
        assertTrue("na quarta, ela já sabe", presa(3, boa, 12_000).looping); assertTrue("sem o Android terminar de abrir", presa(3, boa, 12_000, completa = false).looping); assertTrue("e sem nada anotado antes", presa(3, null, 12_000).looping)
    }

    @Test fun `ligar e desligar com calma nao e estar presa`() {
        assertFalse("três minutos de pé bastam", presa(9, null, Turn.LASTS).looping)
        // Ligada por um minuto e tirada da tomada, uma vez por hora.
        var t: Turn? = null; repeat(9) { i -> t = Turn.next(t, 30_000, dia + i * 3_600_000L, 7 + i).beat(90_000, dia + i * 3_600_000L + 60_000) }; assertFalse(t!!.looping); assertEquals(0, t!!.short)
        // O launcher que cai e volta na mesma partida, ou que o Android fecha para dar memória, não é a TV reiniciando.
        var s = Turn.next(null, 30_000, dia, 7); repeat(9) { i -> s = Turn.next(s, 34_000L + i * 4_000, dia + 4_000L + i * 4_000, 7) }; assertEquals(0, s.short); assertEquals(30_000, s.born)
        assertTrue("e a partida se completa", Turn.next(s, 215_000, dia + 185_000, 7).held)
        // Aberto muito depois de a TV ligar: não nasceu com ela.
        assertTrue(Turn.next(s, 400_000, dia, 9).held)
    }

    @Test fun `a anotacao vai e volta, e uma torta nao atrapalha`() {
        val t = Turn(30_000, 45_000, dia, 12, 2, false); assertEquals(t, Turn.read(t.toString())); assertEquals(t.copy(held = true), Turn.read(t.copy(held = true).toString() + "\n"))
        for (x in listOf("", "1|2", "a|b|c|d|e|f", "1|2|3|4|5")) assertNull(x, Turn.read(x))
    }

    @Test fun `presa, ela abre leve e guarda o que a pessoa tinha`() {
        val dir = pasta.root; val f = File(dir, "config.json"); val dela = Config(onboarded = true, startApp = "app:x", ambient = AmbientKind.AERIAL, cameraLive = true, favorites = listOf("a.b"), glass = 95, helperOn = true)
        f.writeText(Store.json.encodeToString(Config.serializer(), dela)); assertTrue(Falls.turning(dir) { "config-1-1890.json" })
        val c = Store.parse(f.readText())!!; assertEquals("", c.startApp); assertEquals(AmbientKind.PLAIN, c.ambient); assertFalse(c.cameraLive); assertEquals(0, c.glass); assertEquals(dela.favorites, c.favorites); assertTrue(c.onboarded && c.helperOn)
        assertEquals(Falls.Saved("config-1-1890.json", Falls.Mode.TURNS), Falls.saved(dir))
        // Já leve, não há mais o que tirar, e a cópia boa continua sendo a primeira.
        assertFalse(Falls.turning(dir) { error("não se copia de novo") }); assertEquals("config-1-1890.json", Falls.saved(dir)!!.copy)
        f.writeText("{ torto"); assertFalse(Falls.turning(dir) { null })
    }
}
