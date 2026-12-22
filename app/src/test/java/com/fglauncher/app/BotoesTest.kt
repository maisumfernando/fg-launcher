package com.fglauncher.app

import com.fglauncher.app.core.Arm
import com.fglauncher.app.core.ButtonRule
import com.fglauncher.app.core.Config
import com.fglauncher.app.core.Five
import com.fglauncher.app.core.Keymap
import com.fglauncher.app.core.Press
import com.fglauncher.app.core.RemoteButton
import com.fglauncher.app.core.Store
import com.fglauncher.app.core.Swap
import com.fglauncher.app.core.Taps
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Os botões do controle: quem é quem, o que cada toque faz e o que acontece com quem vem de uma versão anterior. */
class BotoesTest {
    /** Um relógio de mentira: o tempo só anda quando o teste manda. */
    private class Clock {
        private class Job(val at: Long, val what: () -> Unit)
        private val jobs = ArrayList<Job>()
        var now = 0L
        fun later(ms: Long, what: () -> Unit): () -> Unit { val j = Job(now + ms, what); jobs += j; return { jobs -= j } }
        fun go(ms: Long) { val end = now + ms; while (true) { val j = jobs.filter { it.at <= end }.minByOrNull { it.at } ?: break; now = j.at; jobs -= j; j.what() }; now = end }
    }

    private fun play(rules: Set<Press>, script: (Clock, down: () -> Unit, up: () -> Unit) -> Unit): List<Press> {
        val c = Clock(); val out = ArrayList<Press>(); val taps = Taps(c::later); val plan = Taps.plan(rules, 280, 480)
        script(c, { taps.down(plan) { out += it } }, { taps.up(plan) { out += it } }); c.go(2_000)
        return out
    }
    private fun tap(c: Clock, down: () -> Unit, up: () -> Unit, gap: Long = 120) { down(); c.go(60); up(); c.go(gap) }

    @Test fun `um botao com os quatro toques acerta cada um`() {
        val all = Press.entries.toSet()
        assertEquals(listOf(Press.SHORT), play(all) { c, d, u -> tap(c, d, u) })
        assertEquals(listOf(Press.DOUBLE), play(all) { c, d, u -> repeat(2) { tap(c, d, u) } })
        assertEquals(listOf(Press.TRIPLE), play(all) { c, d, u -> repeat(3) { tap(c, d, u) } })
        assertEquals(listOf(Press.LONG), play(all) { c, d, u -> d(); c.go(700); u() })
        assertEquals(listOf(Press.SHORT, Press.SHORT), play(all) { c, d, u -> tap(c, d, u, 400); tap(c, d, u) })
    }

    @Test fun `quem so tem um toque responde na hora`() {
        val c = Clock(); val out = ArrayList<Long>(); val taps = Taps(c::later); val plan = Taps.plan(setOf(Press.SHORT), 280, 480)
        taps.down(plan) { out += c.now }; c.go(40); taps.up(plan) { out += c.now }
        assertEquals(listOf(40L), out)
        // Segurar um botão que não tem função para isso vale por um toque.
        assertEquals(listOf(Press.SHORT), play(setOf(Press.SHORT)) { k, d, u -> d(); k.go(1_500); u() })
    }

    @Test fun `segurar responde antes de soltar, uma vez so`() {
        val c = Clock(); val out = ArrayList<Long>(); val taps = Taps(c::later); val plan = Taps.plan(setOf(Press.LONG), 280, 480)
        taps.down(plan) { out += c.now }; c.go(1_000); taps.up(plan) { out += c.now }; c.go(1_000)
        assertEquals(listOf(480L), out)
        // O sinal de soltar que se perdeu não prende o botão.
        assertEquals(listOf(Press.LONG, Press.SHORT), play(setOf(Press.SHORT, Press.LONG)) { k, d, u -> d(); k.go(600); d(); k.go(50); u() })
        // Soltar sem ter apertado não conta.
        assertEquals(emptyList<Press>(), play(setOf(Press.SHORT)) { _, _, u -> u() })
    }

    @Test fun `dois botoes sem nome sao dois botoes`() {
        val globoplay = RemoteButton(0, 586); val disney = RemoteButton(0, 762); val all = listOf(globoplay, disney)
        assertEquals(globoplay, Keymap.find(all, 0, 586)); assertEquals(disney, Keymap.find(all, 0, 762)); assertNull(Keymap.find(all, 0, 242))
        // O mesmo código com sinais diferentes: só o sinal decide.
        val a = RemoteButton(4062, 242); val b = RemoteButton(4062, 243)
        assertEquals(b, Keymap.find(listOf(a, b), 4062, 243)); assertNull(Keymap.find(listOf(a, b), 4062, 999))
        // Um só com aquele código: vale também em outro controle.
        assertEquals(a, Keymap.find(listOf(a), 4062, 0))
        assertEquals(RemoteButton(3), Keymap.find(listOf(RemoteButton(3)), 3, 172))
    }

    @Test fun `o que vale num aplicativo ganha so no toque dele`() {
        val b = RemoteButton(4062, 242)
        var c = Keymap.put(Config(), b, Press.SHORT, "", "app:spotify"); c = Keymap.put(c, b, Press.LONG, "", "panel"); c = Keymap.put(c, b, Press.SHORT, "youtube", "play")
        assertEquals(mapOf(Press.SHORT to "app:spotify", Press.LONG to "panel"), Keymap.rules(c, b, "outro"))
        assertEquals(mapOf(Press.SHORT to "play", Press.LONG to "panel"), Keymap.rules(c, b, "youtube"))
        assertEquals(listOf("youtube"), Keymap.places(c, b))
        // De fábrica em tudo, dentro de um aplicativo: o launcher nem toca na tecla.
        c = Keymap.put(c, b, Press.SHORT, "jogo", Keymap.FACTORY); c = Keymap.put(c, b, Press.LONG, "jogo", Keymap.FACTORY)
        assertEquals(emptyMap<Press, String>(), Keymap.rules(c, b, "jogo"))
        // Trocar não duplica, tirar não apaga o botão, remover leva tudo.
        c = Keymap.put(c, b, Press.SHORT, "", "app:deezer"); assertEquals(1, c.buttons.count { it.press == Press.SHORT && it.app.isEmpty() })
        c = Keymap.put(c, b, Press.SHORT, "", null); assertNull(Keymap.rule(c, b, Press.SHORT)); assertEquals(listOf(b), Keymap.all(c))
        c = Keymap.drop(c, b); assertEquals(emptyList<RemoteButton>(), Keymap.all(c)); assertEquals(emptyList<ButtonRule>(), c.buttons)
    }

    @Test fun `quem vem da versao anterior continua com os botoes que tinha`() {
        val old = """{"buttons":[{"key":3,"press":"DOUBLE","action":"last"},{"key":4062,"press":"SHORT","action":"app:com.spotify.tv.android"},{"key":0,"press":"LONG","action":"panel"}]}"""
        val c = Store.json.decodeFromString(Config.serializer(), old).current(); val all = Keymap.all(c)
        assertEquals(3, all.size)
        assertEquals("last", Keymap.rules(c, Keymap.find(all, 3, 172)!!, "")[Press.DOUBLE])
        assertEquals("app:com.spotify.tv.android", Keymap.rules(c, Keymap.find(all, 4062, 242)!!, "")[Press.SHORT])
        assertEquals("panel", Keymap.rules(c, Keymap.find(all, 0, 586)!!, "")[Press.LONG])
    }

    @Test fun `botoes, paineis e trocas vao e voltam na copia`() {
        val five = Five("p1", "Meu painel", up = "app:a", center = "play", stay = true)
        val c = Config(remotes = listOf(RemoteButton(0, 586, "Globoplay", "com.globo.globotv", true)), fives = listOf(five), swaps = listOf(Swap("com.globo.globotv", "five:p1")), plainApps = setOf("jogo"), buttons = listOf(ButtonRule(0, Press.TRIPLE, "five:p1", scan = 586)), panel = listOf("five:p1", "mute"))
        assertEquals(c, Store.json.decodeFromString(Config.serializer(), Store.json.encodeToString(Config.serializer(), c)))
        assertEquals("app:a", five.at(Arm.UP)); assertEquals("mute", five.with(Arm.LEFT, "mute").left)
        // Apagar o painel não deixa botão apontando para o nada.
        val gone = Keymap.dropFive(c, "p1"); assertEquals(0, gone.fives.size + gone.swaps.size + gone.buttons.size); assertEquals(listOf("mute"), gone.panel)
    }
}
