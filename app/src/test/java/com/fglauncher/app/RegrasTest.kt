package com.fglauncher.app

import com.fglauncher.app.camera.Brands
import com.fglauncher.app.camera.Onvif
import com.fglauncher.app.camera.Rtsp
import com.fglauncher.app.core.Config
import com.fglauncher.app.core.Pix
import com.fglauncher.app.core.Store
import com.fglauncher.app.iptv.ChannelKind
import com.fglauncher.app.iptv.M3u
import com.fglauncher.app.system.DebugKeys
import com.fglauncher.app.system.DebugShell
import com.fglauncher.app.system.Net
import com.fglauncher.app.system.Tv
import com.fglauncher.app.theme.Oklch
import com.fglauncher.app.theme.Palette
import com.fglauncher.app.theme.Themes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64

class RegrasTest {
    @Test fun `o CRC do Pix segue o exemplo do padrao`() = assertEquals(0x29B1, Pix.crc16("123456789"))

    @Test fun `o codigo Pix leva a chave certa e fecha a conta`() {
        for (cents in listOf(null, 500, 1000, 2500)) {
            val p = Pix.payload(cents)
            assertTrue(p.startsWith("000201"))
            assertTrue("0116fjgs@outlook.com" in p)
            assertEquals("%04X".format(Pix.crc16(p.dropLast(4))), p.takeLast(4))
            assertEquals(cents != null, "5404" in p || "5405" in p)
        }
    }

    @Test fun `sao quinze temas com texto legivel no claro e no escuro`() {
        assertEquals(15, Themes.all.map { it.id }.toSet().size)
        for (t in Themes.all) for (dark in listOf(true, false)) {
            val p = Palette.of(t, dark)
            assertTrue("${t.id} texto", Oklch.contrast(p.text, p.base) >= 7)
            assertTrue("${t.id} apoio", Oklch.contrast(p.muted, p.raised) >= 4.5)
            assertTrue("${t.id} foco", Oklch.contrast(p.onAccent, p.accent) >= 4.5)
            assertTrue("${t.id} destaque", Oklch.contrast(p.accent, p.surface) >= 4.5)
        }
    }

    @Test fun `a configuracao vai e volta sem perder nada`() {
        val c = Config(theme = "acai", favorites = listOf("a", "b"), pinHash = Store.hash("1234"))
        assertEquals(c, Store.json.decodeFromString(Config.serializer(), Store.json.encodeToString(Config.serializer(), c)))
        assertEquals("cafe", Store.json.decodeFromString(Config.serializer(), """{"campoNovo":1}""").theme)
    }

    @Test fun `a lista M3U real e lida com grupos, numeros e cabecalhos`() {
        val text = """
            #EXTM3U url-tvg="https://exemplo.com/guia.xml.gz"
            #EXTINF:-1 tvg-id="globo.br" tvg-chno="4" tvg-logo="http://l/1.png" group-title="TV aberta",Canal Um, São Paulo
            http://servidor/live/1.ts
            #EXTINF:-1 group-title="Notícias" tvg-name="News",News 24
            #EXTVLCOPT:http-user-agent=Agente/1.0
            https://servidor/news.m3u8|Referer=https://site.com
            #EXTINF:-1 group-title="Filmes",Filme Bom
            http://servidor/movie/a/b/10.mp4
            #EXTINF:-1 group-title="XXX Adultos",Oculto
            http://servidor/live/9.ts
        """.trimIndent()
        val r = M3u.parse(text.reader().buffered())
        assertEquals(4, r.channels.size)
        assertEquals("https://exemplo.com/guia.xml.gz", r.guide)
        assertEquals("Canal Um, São Paulo", r.channels[0].name)
        assertEquals(4, r.channels[0].number)
        assertEquals("Agente/1.0", r.channels[1].agent)
        assertEquals("https://site.com", r.channels[1].referer)
        assertEquals("https://servidor/news.m3u8", r.channels[1].url)
        assertEquals(ChannelKind.MOVIE, r.channels[2].kind)
        assertTrue(M3u.isAdult(r.channels[3].group))
        assertFalse(M3u.isAdult("Esportes"))
        assertEquals(M3u.Theme.NEWS, M3u.themeOf("Notícias"))
    }

    @Test fun `os enderecos das cameras levam a senha com caracteres especiais`() {
        val u = Brands.candidates(Brands.byId("intelbras"), "192.168.1.50", "admin", "a@b#1", 3)
        assertEquals("rtsp://admin:a%40b%231@192.168.1.50:554/cam/realmonitor?channel=3&subtype=0", u.first())
        assertEquals("rtsp://admin:x@192.168.1.9:554/onvif1", Brands.candidates(Brands.byId("yoosee"), "192.168.1.9", "admin", "x", 1).first())
        assertEquals("rtsp://192.168.1.7:8080/h264_ulaw.sdp", Brands.candidates(Brands.byId("phonecam"), "192.168.1.7", "", "", 1).first())
        assertEquals("yoosee", Brands.guess(setOf(554, 5000)))
    }

    @Test fun `a autenticacao Digest segue o exemplo da RFC 2617`() {
        val r = Rtsp.digest("""Digest realm="testrealm@host.com", nonce="dcd98b7102dd2f0e8b11d0f600bfb0c093"""", "Mufasa", "Circle Of Life", "GET", "/dir/index.html")
        assertTrue(r, """response="670fd8c2df070c60b045671b8b24ff02"""" in r)
    }

    @Test fun `a assinatura ONVIF usa o resumo do padrao`() {
        val xml = Onvif.security("admin", "userpassword", Base64.getDecoder().decode("LKqI6G/AikKCQrN0zqZFlg=="), "2010-09-16T07:50:45Z")
        assertTrue(xml, "tuOSpGlFlIXsozq4HFNeeGeFLEI=" in xml)
    }

    @Test fun `a busca de redes entende o que o Android responde`() {
        val saved = Net.parseSaved("Network Id      SSID                         Security type\n0            Casa do Fernando                 wpa2-psk\n")
        assertEquals(0, saved["Casa do Fernando"])
        val list = Net.parseScan("    BSSID              Frequency      RSSI           Age(sec)     SSID                                 Flags\n  00:13:10:85:fe:01       2437        -50    20.311                  Casa do Fernando                [WPA2-PSK-CCMP][RSN-PSK-CCMP][ESS]\n  00:13:10:85:fe:02       5180        -80    20.311                  Aberta  [ESS]\n", saved)
        assertEquals(listOf("Casa do Fernando", "Aberta"), list.map { it.name })
        assertTrue(list[0].secure && list[0].level == 4 && !list[1].secure)
    }

    @Test fun `comandos com aspas nao escapam do texto`() = assertEquals("'a'\\''; reboot'", Tv.quote("a'; reboot"))

    @Test fun `a chave de depuracao confere`() {
        val k = DebugKeys.generate()
        val token = ByteArray(20) { it.toByte() }
        val b = ByteBuffer.wrap(Base64.getDecoder().decode(String(k.publicKey("FG Launcher")).substringBefore(' '))).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(64, b.int)
        val inv = b.int
        val n = BigInteger(1, ByteArray(256).also(b::get).reversedArray())
        assertEquals(-1, inv * n.toInt())
        val rr = BigInteger(1, ByteArray(256).also(b::get).reversedArray())
        assertEquals(BigInteger.ONE.shiftLeft(4096).mod(n), rr)
        val block = BigInteger(1, k.sign(token)).modPow(BigInteger.valueOf(b.int.toLong()), n).toByteArray()
        assertTrue(block.takeLast(20).toByteArray().contentEquals(token))
        val m = ByteBuffer.wrap(DebugShell.encode(DebugShell.CNXN, 1, 2, byteArrayOf(-1, 1))).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(DebugShell.CNXN, m.getInt(0))
        assertEquals(256, m.getInt(16))
        assertEquals(DebugShell.CNXN.inv(), m.getInt(20))
    }
}
