package com.fglauncher.app

import com.fglauncher.app.core.Config
import com.fglauncher.app.core.Feed
import com.fglauncher.app.core.Http
import com.fglauncher.app.core.Parcel
import com.fglauncher.app.core.Refused
import com.fglauncher.app.core.Release
import com.fglauncher.app.core.Releases
import com.fglauncher.app.core.Store
import com.fglauncher.app.core.UpdateMode
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Qual versão nova serve a cada TV, e o que acontece com as configurações quando ela entra. */
class AtualizarTest {
    private val sha = "a".repeat(64)
    private fun r(code: Int, share: Int = 100, sdk: Int = 26, pulled: Boolean = false, url: String = Releases.HOME + "v1/FG.apk", hash: String = sha) = Release(code, "1.x", sdk = sdk, share = share, pulled = pulled, files = mapOf("completa" to Parcel(url, hash, 10)))
    private fun pick(vararg l: Release, mine: Int = 1790, sdk: Int = 34, slot: Int = 50, asked: Boolean = false, edition: String = "completa") = Releases.pick(Feed(1, l.toList()), mine, sdk, edition, slot, asked)?.code

    @Test fun `so a mais nova que serve`() {
        assertEquals(1890, pick(r(1790), r(1890), r(1850)))
        assertNull(pick(r(1790), r(1701)))
        assertEquals(1850, pick(r(1890, sdk = 35), r(1850)))
        assertEquals(1850, pick(r(1890, pulled = true), r(1850)))
        assertNull(pick(r(1890), edition = "leve"))
    }

    @Test fun `so baixa do endereco do projeto e com impressao digital`() {
        assertNull(pick(r(1890, url = "https://exemplo.com/FG.apk")))
        assertNull(pick(r(1890, url = Releases.HOME + "../../outro/x.apk")))
        assertNull(pick(r(1890, url = "http://github.com/maisumfernando/fg-launcher/releases/download/v1/FG.apk")))
        assertNull(pick(r(1890, hash = "abc")))
    }

    @Test fun `aos poucos cada TV tem a sua vez, e quem pede nao espera`() {
        val got = (0..99).count { pick(r(1890, share = 20), slot = it) != null }
        assertTrue("recebem $got em 100", got in 10..30)
        assertEquals(100, (0..99).count { pick(r(1890, share = 100), slot = it) != null })
        assertEquals(0, (0..99).count { pick(r(1890, share = 0), slot = it) != null })
        assertEquals(100, (0..99).count { pick(r(1890, share = 0), slot = it, asked = true) != null })
        // Quem ainda não chegou à vez da nova recebe a anterior, já liberada para todos.
        assertEquals(1850, pick(r(1890, share = 0), r(1850)))
        // As primeiras TVs a receber mudam de uma versão para outra.
        val a = (0..99).filter { Releases.turn(it, 1890) < 10 }.toSet(); val b = (0..99).filter { Releases.turn(it, 1950) < 10 }.toSet()
        assertTrue(a != b)
    }

    @Test fun `pergunta uma vez por dia e de novo mais cedo se falhou`() {
        val h = 3_600_000L; val now = 1_000 * h
        assertTrue(Releases.due(0, now, false, 0))
        assertFalse(Releases.due(now - 12 * h, now, false, 0))
        assertTrue(Releases.due(now - 30 * h, now, false, 99))
        assertTrue(Releases.due(now - 4 * h, now, true, 99))
        // O relógio da TV voltou no tempo: não fica anos sem perguntar.
        assertTrue(Releases.due(now + 5 * h, now, false, 0))
    }

    @Test fun `le o arquivo da pagina, tambem com o que ainda nao existe hoje`() {
        val f = Releases.read("""{"esquema":1,"novo":true,"versoes":[{"codigo":1890,"nome":"1.8","parte":30,"outra":[1],"novidades":{"pt-BR":["Uma"],"en-US":["One"]},"arquivos":{"completa":{"url":"${Releases.HOME}v1.8/a.apk","sha256":"$sha","tamanho":3}}}]}""")
        assertNotNull(f); val v = f!!.releases.single()
        assertEquals(1890, v.code); assertEquals(30, v.share)
        assertEquals(listOf("Uma"), Releases.news(v, "pt-BR")); assertEquals(listOf("Uma"), Releases.news(v, "pt-PT")); assertEquals(listOf("One"), Releases.news(v, "ja-JP"))
        assertNull(Releases.read("""{"esquema":2,"versoes":[]}""")); assertNull(Releases.read("<html>"))
    }

    // ---- As configurações da 1.6 ----

    private val old = """{"onboarded":true,"theme":"vidro","glass":70,"clock":"STACKED","favorites":["com.netflix.ninja","cam:abc"],"rows":[{"id":"favorites","kind":"FAVORITES","title":"Favoritos"},{"id":"g1","kind":"GROUP","title":"Crianças","apps":["a.b"]}],
        "buttons":[{"key":0,"press":"SHORT","action":"app:x.y","scan":586}],"remotes":[{"key":0,"scan":586,"name":"Globoplay"}],"cameras":[{"id":"abc","name":"Garagem","brand":"yoosee","host":"192.168.0.9","password":"s3gr3d0","dual":true,"lens":"TOP"}],
        "panel":["volume","warm","sleep"],"panelGrid":true,"shortcuts":["tools"],"shortcutsBelow":["clean"],"shortcutsTwo":true,"helperOn":true,"pinHash":"abc","pointerSpeed":160,"desk":{"known":true,"bare":true}}"""

    @Test fun `quem vem da 1_6 encontra tudo como deixou`() {
        val c = Store.parse(old)!!.current()
        assertEquals("vidro", c.theme); assertEquals(70, c.glass); assertEquals(listOf("com.netflix.ninja", "cam:abc"), c.favorites)
        assertEquals("Crianças", c.rows[1].title); assertEquals("app:x.y", c.buttons.single().action); assertEquals("s3gr3d0", c.cameras.single().password)
        assertEquals(listOf("volume", "warm", "sleep", "bt", "tvpicture", "tvsound"), c.panel); assertEquals(listOf("tools"), c.shortcuts); assertEquals(listOf("clean"), c.shortcutsBelow)
        assertTrue(c.helperOn); assertEquals(160, c.pointerSpeed)
        // O que é novo nasce no de fábrica.
        assertEquals(UpdateMode.NOTICE, c.updates); assertTrue(c.quickKey); assertEquals(100, c.mouseSpeed); assertTrue(c.screens.isEmpty())
        // Abrir de novo não muda mais nada.
        assertEquals(c, Store.parse(Store.json.encodeToString(Config.serializer(), c))!!.current())
    }

    @Test fun `um ajuste estranho nao leva os outros junto`() {
        val broken = old.replace("\"glass\":70", "\"glass\":\"setenta\"").replace("\"panel\":[\"volume\",\"warm\",\"sleep\"]", "\"panel\":{\"a\":1}")
        val c = Store.parse(broken)!!
        assertEquals(0, c.glass); assertEquals(Config.defaultPanel, c.panel)
        assertEquals("vidro", c.theme); assertEquals(2, c.favorites.size); assertEquals(1, c.cameras.size); assertTrue(c.onboarded)
        // Uma escolha que só existe numa versão mais nova volta à de fábrica.
        assertEquals(Config().clock, Store.parse(old.replace("STACKED", "HOLOGRAMA"))!!.clock)
        assertNull(Store.parse("")); assertNull(Store.parse("{\"theme\":\"va")); assertNull(Store.parse("[1,2]"))
    }

    /** A lista que ainda não está na página não pode virar "confira a internet": o launcher só sabe a diferença se a recusa chegar inteira até ele. */
    @Test fun `pagina sem a lista nao e falta de internet`() = runBlocking {
        java.net.ServerSocket(0, 4, java.net.InetAddress.getByName("127.0.0.1")).use { s ->
            Thread { runCatching { s.accept().use { c -> c.getInputStream().read(ByteArray(4096)); c.getOutputStream().apply { write("HTTP/1.1 404 Not Found\r\nContent-Length: 2\r\nConnection: close\r\n\r\nna".toByteArray()); flush() } } } }.apply { isDaemon = true }.start()
            val e = runCatching { Http.within(15_000) { Http.text("http://127.0.0.1:${s.localPort}/atualizacao.json") } }.exceptionOrNull()
            assertEquals(404, (e as? Refused)?.code)
        }
        val mute = runCatching { Http.within(15_000) { Http.text("http://127.0.0.1:1/atualizacao.json") } }.exceptionOrNull()
        assertTrue("$mute", mute != null && mute !is Refused)
    }
}
