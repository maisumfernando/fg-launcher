package com.fglauncher.app

import com.fglauncher.app.core.Config
import com.fglauncher.app.core.Http
import com.fglauncher.app.core.Store
import com.fglauncher.app.desk.DeskConf
import com.fglauncher.app.desk.Piece
import com.fglauncher.app.system.Patch
import com.fglauncher.app.system.Quiet
import com.fglauncher.app.system.Quiet.Sort
import com.fglauncher.app.system.Rhythm
import com.fglauncher.app.system.Vacant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException
import java.net.ServerSocket
import java.net.SocketTimeoutException
import kotlin.concurrent.thread

/** O que mudou na 1.5.1 e não precisa de tela para ser conferido. */
class AvisosTest {
    // ---- Quem pode avisar ----

    private fun speaks(pkg: String, factory: Boolean, opens: Boolean, label: String = pkg, choices: Map<String, Boolean> = emptyMap()) = Quiet.speaks(pkg, choices, Sort(factory, opens, label))

    @Test fun osInternosDaTvFicamCalados() {
        for ((p, name) in listOf("com.tcl.ginga" to "MoPA Ginga Service", "com.mopa.middleware" to "MoPA Ginga Service", "br.org.ginga.player" to "Player", "com.tcl.messagebox" to "Mensagens", "com.tcl.ttvs" to "T-Channel", "com.mediatek.tvinput" to "TV", "com.google.android.gms" to "Google Play Services", "com.android.tv.settings" to "Configurações", "android" to "Sistema Android"))
            for (opens in listOf(true, false)) assertFalse("$p, com ícone: $opens", speaks(p, factory = true, opens = opens, label = name))
        // Um Ginga instalado por fora também é o Ginga.
        assertFalse(speaks("org.exemplo", factory = false, opens = true, label = "Ginga TV"))
        // Uma peça sem ícone, venha de onde vier.
        assertFalse(speaks("com.qualquer.servico", factory = true, opens = false))
    }

    @Test fun osQueAPessoaInstalouContinuamAvisando() {
        for (p in listOf("com.whatsapp", "org.telegram.messenger", "com.spotify.tv.android", "com.tclima.app", "br.com.meuapp")) assertTrue(p, speaks(p, factory = false, opens = true))
        // Os que vêm na TV, mas são de uso, também: vídeo, música e a loja.
        for (p in listOf("com.netflix.ninja", "com.google.android.youtube.tv", "com.android.vending", "com.amazon.amazonvideo.livingroom")) assertTrue(p, speaks(p, factory = true, opens = true))
        assertTrue("um nome que só contém as letras não é o Ginga", speaks("com.jogos", factory = false, opens = true, label = "Gingado"))
    }

    @Test fun aEscolhaDaPessoaVale() {
        assertTrue(speaks("com.tcl.messagebox", factory = true, opens = false, choices = mapOf("com.tcl.messagebox" to true)))
        assertFalse(speaks("com.whatsapp", factory = false, opens = true, choices = mapOf("com.whatsapp" to false)))
    }

    // ---- Onde o aviso surge ----

    @Test fun oAvisoNaoCobreOsBotoesNemAHora() {
        val w = 1920f; val h = 1080f; val edge = 40f
        val buttons = Patch(1250f, 56f, 1876f, 140f); val clock = Patch(104f, 210f, 700f, 520f)
        for ((ww, hh) in listOf(700f to 120f, 860f to 150f)) {
            val (x, y) = Vacant.find(ww, hh, w, h, listOf(buttons, clock), edge); val me = Patch(x, y, x + ww, y + hh)
            assertEquals("cobriu os botões", 0f, buttons.over(me), 0f); assertEquals("cobriu a hora", 0f, clock.over(me), 0f)
            assertTrue("saiu da tela", x >= 0f && y >= 0f && x + ww <= w && y + hh <= h)
            assertEquals("há lugar no alto", edge, y, 0f)
        }
        // Com nada marcado, o lugar de sempre: o canto direito, no alto.
        assertEquals(w - 700f - edge to edge, Vacant.find(700f, 120f, w, h, emptyList(), edge))
        // Com o alto inteiro ocupado, vai para baixo.
        assertTrue(Vacant.find(700f, 120f, w, h, listOf(Patch(0f, 0f, w, 300f)), edge).second > h / 2)
        // No painel rápido, que toma o lado direito, ele fica do outro lado.
        val (x, _) = Vacant.find(700f, 120f, w, h, listOf(buttons, clock, Patch(1100f, 0f, w, h)), edge); assertTrue(x + 700f <= 1100f)
    }

    // ---- A hora na área de trabalho ----

    private fun read(text: String) = Store.json.decodeFromString(Config.serializer(), text).current()

    @Test fun aHoraDeFabricaSaiUmaVezSo() {
        val old = Config(desk = DeskConf(known = true, floor = listOf(Piece(1, "write", 0, 0), Piece(10, "w:clock", 9, 0, 3, 2), Piece(11, "browser", 0, 1))))
        val now = old.current()
        assertEquals(listOf("write", "browser"), now.desk.floor!!.map { it.what })
        // Quem a pôs de volta fica com ela, também depois de reabrir o launcher.
        val back = now.copy(desk = now.desk.copy(floor = now.desk.floor!! + Piece(12, "w:clock", 9, 0, 3, 2)))
        assertTrue(read(Store.json.encodeToString(Config.serializer(), back)).desk.floor!!.any { it.what == "w:clock" })
    }

    // ---- Um site que não responde ----

    /** Um servidor que aceita a ligação e nunca diz nada, como o que deixava "Mais votados" carregando para sempre. */
    @Test fun quemNaoRespondeNaoPrendeATela() = runBlocking(Dispatchers.Default) {
        ServerSocket(0).use { s ->
            val held = ArrayList<java.net.Socket>(); thread(isDaemon = true) { runCatching { while (true) held += s.accept() } }
            val t = System.nanoTime()
            try { Http.within(700) { Http.text("http://127.0.0.1:${s.localPort}/") }; fail("respondeu") } catch (_: SocketTimeoutException) { }
            val ms = (System.nanoTime() - t) / 1_000_000; assertTrue("esperou $ms ms", ms in 600..2_500)
            held.forEach { it.close() }
        }
    }

    /** Um que solta uma letra por vez: cada pedaço chega no prazo, e a resposta nunca acaba. */
    @Test fun quemRespondeAosPingosTambemNao() = runBlocking(Dispatchers.Default) {
        ServerSocket(0).use { s ->
            thread(isDaemon = true) { runCatching { val c = s.accept(); val o = c.getOutputStream(); o.write("HTTP/1.1 200 OK\r\nContent-Length: 100000\r\n\r\n".toByteArray()); while (true) { o.write('a'.code); o.flush(); Thread.sleep(60) } } }
            val t = System.nanoTime()
            try { Http.within(900) { Http.text("http://127.0.0.1:${s.localPort}/") }; fail("respondeu") } catch (_: SocketTimeoutException) { }
            assertTrue((System.nanoTime() - t) / 1_000_000 < 2_500)
        }
    }

    @Test fun quemRecusaALigacaoFalhaNaHora() = runBlocking(Dispatchers.Default) {
        val port = ServerSocket(0).use { it.localPort }; val t = System.nanoTime()
        try { Http.within(5_000) { Http.text("http://127.0.0.1:$port/") }; fail("respondeu") } catch (_: IOException) { }
        assertTrue((System.nanoTime() - t) / 1_000_000 < 2_000)
    }

    // ---- A conta dos quadros ----

    @Test fun quadrosPerdidosSaoOsQueNaoChegaram() {
        val c = Rhythm.Count(); repeat(90) { c.add(16.7f, 16.67f) }; repeat(5) { c.add(33.4f, 16.67f) }; c.add(83.4f, 16.67f)
        assertEquals(96, c.came); assertEquals(5 + 4, c.lost); assertEquals(83.4f, c.worst, 0.1f); assertEquals(9 * 100f / 105, c.missing, 0.01f)
    }

    // ---- A fila dos vídeos da proteção de tela ----

    private fun videos(n: Int) = List(n) { com.fglauncher.app.data.Aerial("v$it", "", "", false, null, "x", null, "") }

    @Test fun a_esquerda_volta_ao_que_acabou_de_passar() {
        val r = com.fglauncher.app.data.Reel(); r.fill(videos(9)); val vistos = List(5) { r.at(it).id }; assertEquals(5, vistos.toSet().size)
        repeat(4) { r.step(1, now = it * 1_000L) }; assertEquals(4, r.aim.value)
        for (i in 3 downTo 0) { r.step(-1, now = 9_000L); assertEquals(vistos[i], r.at(r.aim.value).id) }
        // Antes do primeiro, o último da ordem: a tecla nunca fica sem resposta.
        r.step(-1, now = 9_000L); assertEquals(r.at(8).id, r.at(-1).id)
    }

    @Test fun a_fila_continua_de_onde_parou() {
        val r = com.fglauncher.app.data.Reel(); r.fill(videos(9)); repeat(3) { r.pass(it) }; val era = r.at(3).id
        r.fill(videos(9).reversed()); assertEquals("a mesma coleção, noutra ordem de chegada", 4, r.aim.value); assertEquals(era, r.at(3).id)
        // Sem vídeo na tela, a seta escolhe por onde recomeçar, e a fila não anda mais um por conta própria.
        r.step(1, now = 1_000L); r.fill(videos(9)); assertEquals(5, r.aim.value); r.onward(); r.fill(videos(9)); assertEquals(6, r.aim.value)
        r.fill(videos(5)); assertEquals("outra coleção começa do começo", 0, r.aim.value)
    }

    @Test fun o_fim_do_video_nao_atropela_a_escolha() {
        val r = com.fglauncher.app.data.Reel(); r.fill(videos(9)); r.step(1, now = 1_000L); r.step(1, now = 1_100L); r.pass(0); assertEquals(2, r.aim.value)
        // Quem voltava e cai num vídeo que não abre continua voltando.
        r.step(-1, now = 1_200L); r.pass(1, r.way); assertEquals(0, r.aim.value); r.onward(); r.pass(0, r.way); assertEquals(1, r.aim.value)
        // Com a seta segurada, um por vez, com calma.
        assertFalse(r.step(1, held = true, now = 1_300L)); assertTrue(r.step(1, held = true, now = 1_700L))
    }
}
