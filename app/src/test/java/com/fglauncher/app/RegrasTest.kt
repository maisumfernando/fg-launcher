package com.fglauncher.app

import com.fglauncher.app.camera.Brands
import com.fglauncher.app.camera.Onvif
import com.fglauncher.app.camera.Rtsp
import com.fglauncher.app.core.AmbientKind
import com.fglauncher.app.core.Config
import com.fglauncher.app.core.Panel
import com.fglauncher.app.core.Span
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
import com.fglauncher.app.ui.kit.Mola
import com.fglauncher.app.ui.settings.withTheme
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

    @Test fun `sao dezenove temas com texto legivel no claro e no escuro`() {
        assertEquals(19, Themes.all.map { it.id }.toSet().size)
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
        assertEquals("cafe", Store.parse("""{"campoNovo":1}""")!!.theme)
    }

    @Test fun `quem vem da versao anterior nao perde as fileiras nem o fundo`() {
        val old = """{"onboarded":true,"photoSource":"pexels","ambient":"AERIAL","shortcuts":["search"],"rows":[{"id":"fav","kind":"FAVORITES","title":"Favoritos"},{"id":"now","kind":"NOW","title":"Para agora"},{"id":"recents","kind":"RECENTS","title":"Usados há pouco","visible":false}]}"""
        val c = Store.json.decodeFromString(Config.serializer(), old).current()
        assertEquals("bing", c.photoSource); assertEquals(com.fglauncher.app.core.AmbientKind.LIVING, c.ambient); assertTrue("tools" in c.shortcuts); assertTrue("desktop" in c.shortcuts)
        assertEquals(listOf("Favoritos", "Continuar assistindo", "Mais usados neste horário", "Abertos recentemente"), c.rows.map { it.title }); assertEquals(listOf(true, true, false, false), c.rows.map { it.visible })
        assertEquals(c, c.current())
    }

    @Test fun `quem nao mexeu nos atalhos recebe o botao de papeis de parede ao atualizar`() {
        fun le(text: String) = Store.parse(text)!!.current()
        // O arquivo de quem deixou as listas de fábrica, da 1.1 e da 1.3: elas não estão escritas nele.
        for (old in listOf("""{"onboarded":true,"favorites":["a"]}""", """{"onboarded":true,"desk":{"known":true}}""")) {
            val c = le(old); assertEquals(Config.defaultShortcuts, c.shortcuts); assertEquals(Config.defaultPanel, c.panel); assertEquals(Config.defaultBelow, c.shortcutsBelow); assertTrue("ambient" in c.shortcutsBelow && "ambient" in c.panel)
            assertTrue("a proteção de tela continua", "screensaver" in c.shortcutsBelow && "screensaver" in c.panel)
        }
        assertFalse("shortcuts" in Store.json.encodeToString(Config.serializer(), Config(theme = "acai"))); assertFalse("\"panel\"" in Store.json.encodeToString(Config.serializer(), Config(theme = "acai")))
        // Quem mudou as listas à mão fica com as suas, e quem tirar o botão novo não o vê voltar.
        val own = le("""{"onboarded":true,"desk":{"known":true},"shortcuts":["search","warm"],"panel":["mute","off"]}"""); assertEquals(listOf("search", "warm"), own.shortcuts); assertEquals("uma fileira só, a dela", emptyList<String>(), own.shortcutsBelow); assertEquals("e continua assim na vez seguinte", own, le(Store.json.encodeToString(Config.serializer(), own))); assertEquals("o que o painel já mostrava por fora da lista entra nela, uma vez só", listOf("volume", "warm", "dim", "playing", "mute", "off", "bt", "tvpicture", "tvsound", "notices"), own.panel)
        val slim = own.copy(panel = listOf("mute")); assertEquals("tirado depois, não volta", listOf("mute"), le(Store.json.encodeToString(Config.serializer(), slim)).panel)
        val without = Config(shortcutsBelow = Config.defaultBelow - "ambient", shortcutsTwo = true, panel = Config.defaultPanel - "ambient").let { it.copy(desk = it.desk.copy(known = true)) }
        le(Store.json.encodeToString(Config.serializer(), without)).let { assertFalse("ambient" in it.shortcutsBelow); assertFalse("ambient" in it.panel) }
    }

    @Test fun `bluetooth imagem e som chegam ao painel de quem vem da 1_6 uma vez so`() {
        fun le(text: String) = Store.parse(text)!!.current()
        fun volta(c: Config) = le(Store.json.encodeToString(Config.serializer(), c))
        val base = """"onboarded":true,"desk":{"known":true,"bare":true},"panelGrid":true,"shortcutsTwo":true"""
        // Quem nunca arrumou: a ordem nova, com os três em cima.
        val novo = le("{$base}"); assertEquals(Config.defaultPanel, novo.panel); assertEquals(listOf("bt", "tvpicture", "tvsound"), novo.panel.take(3)); assertEquals(novo, volta(novo))
        // Quem arrumou fica com o dele, e os três entram no fim, antes dos avisos.
        val dele = le("""{$base,"panel":["games","volume","off","notices"]}"""); assertEquals(listOf("games", "volume", "off", "bt", "tvpicture", "tvsound", "notices"), dele.panel)
        assertEquals("quem já tinha um deles não o ganha de novo", listOf("tvsound", "off", "bt", "tvpicture"), le("""{$base,"panel":["tvsound","off"]}""").panel)
        // Só mudou um tamanho: a ordem que ele via continua.
        val medida = le("""{$base,"panelSizes":{"phone":"BIG"}}"""); assertEquals("volume", medida.panel.first()); assertEquals(listOf("bt", "tvpicture", "tvsound", "notices"), medida.panel.takeLast(4)); assertEquals(medida, volta(medida))
        // Tirados, não voltam.
        val sem = dele.copy(panel = dele.panel - "bt" - "tvsound"); assertEquals(sem.panel, volta(sem).panel); assertEquals(sem.panel, volta(volta(sem)).panel)
        val enxuto = novo.copy(panel = novo.panel - "bt"); assertEquals(enxuto.panel, volta(enxuto).panel)
    }

    @Test fun `os atalhos vem em duas fileiras sem a busca e cada um esta numa so`() {
        val c = Config(); assertFalse("search" in c.shortcuts + c.shortcutsBelow); assertTrue(c.shortcuts.containsAll(listOf("tools", "games", "tool:guests", "tool:calendar"))); assertTrue(c.shortcutsBelow.containsAll(listOf("sleep", "warm", "clean")))
        assertEquals(emptySet<String>(), c.shortcuts.toSet() intersect c.shortcutsBelow.toSet())
        val down = c.withShortcut("phone", below = true); assertFalse("phone" in down.shortcuts); assertEquals("phone", down.shortcutsBelow.last()); assertEquals(1, (down.shortcuts + down.shortcutsBelow).count { it == "phone" })
        val up = down.withShortcut("sleep", below = false); assertEquals("sleep", up.shortcuts.last()); assertFalse("sleep" in up.shortcutsBelow); assertEquals("repetir não duplica", up, up.withShortcut("sleep", below = false))
        val none = up.withoutShortcut("sleep").withoutShortcut("phone"); assertFalse("sleep" in none.shortcuts + none.shortcutsBelow); assertFalse("phone" in none.shortcuts + none.shortcutsBelow)
        // Quem esvaziou a fileira de baixo não a vê voltar.
        val one = Config(shortcutsBelow = emptyList(), shortcutsTwo = true); assertEquals(emptyList<String>(), Store.json.decodeFromString(Config.serializer(), Store.json.encodeToString(Config.serializer(), one)).current().shortcutsBelow)
    }

    @Test fun `o painel rapido de fabrica nao deixa buraco`() {
        val spots = Panel.place(Config.defaultPanel.map { it to Panel.sizeOf(it, emptyMap()) })
        val rows = spots.maxOf { it.row + it.span.h }; assertEquals("cada casa tem um bloco", rows * Panel.COLS, spots.sumOf { it.span.w * it.span.h })
        assertEquals(Config.defaultPanel, spots.map { it.id })
        // Sem música e sem avisos, esses dois somem, e o resto continua fechado.
        val calm = Panel.place((Config.defaultPanel - Panel.live).map { it to Panel.sizeOf(it, emptyMap()) }); assertEquals(0, calm.sumOf { it.span.w * it.span.h } % Panel.COLS)
    }

    @Test fun `os blocos do painel nunca se sobrepoem, seja qual for o tamanho`() {
        val r = java.util.Random(7); val ids = Config.defaultPanel + listOf("weather", "tool:calc", "app:a", "app:b", "cine", "speed")
        repeat(400) {
            val list = ids.shuffled(r).take(1 + r.nextInt(ids.size)); val sizes = list.associateWith { id -> Panel.sizes(id).let { it[r.nextInt(it.size)] }.name }
            val spots = Panel.place(list.map { it to Panel.sizeOf(it, sizes) }); val seen = HashSet<Int>()
            assertEquals(list.toSet(), spots.map { it.id }.toSet())
            for (s in spots) { assertTrue(s.col + s.span.w <= Panel.COLS); for (x in 0 until s.span.w) for (y in 0 until s.span.h) assertTrue("$list $sizes", seen.add((s.row + y) * Panel.COLS + s.col + x)) }
            // Um bloco de ponta a ponta é uma divisa: quem vem depois fica abaixo.
            for ((i, a) in list.withIndex()) if (Panel.sizeOf(a, sizes) == Span.FULL) for (b in list.drop(i + 1)) assertTrue(spots.first { it.id == b }.row > spots.first { it.id == a }.row)
        }
    }

    @Test fun `mover um bloco com as setas leva a qualquer lugar e nao perde nenhum`() {
        fun spots(l: List<String>) = Panel.place(l.map { it to Panel.sizeOf(it, emptyMap()) })
        val r = java.util.Random(3); var list = Config.defaultPanel
        repeat(600) { val id = list[r.nextInt(list.size)]; val (dx, dy) = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)[r.nextInt(4)]; list = Panel.step(list, spots(list), id, dx, dy); assertEquals(Config.defaultPanel.sorted(), list.sorted()) }
        // Subindo sempre, chega ao topo; descendo sempre, chega ao fim.
        list = Config.defaultPanel; repeat(20) { list = Panel.step(list, spots(list), "games", 0, -1) }; assertEquals(0, spots(list).first { it.id == "games" }.row)
        repeat(20) { list = Panel.step(list, spots(list), "games", 0, 1) }; assertEquals("games", list.last())
        // Para os lados, troca de lugar com o vizinho.
        assertEquals(listOf("b", "a", "c"), Panel.step(listOf("a", "b", "c"), spots(listOf("a", "b", "c")), "a", 1, 0))
    }

    @Test fun `a mola chega ao destino em qualquer taxa de quadros`() {
        for (hz in listOf(24, 60, 144)) for (damp in listOf(0.8f, 1f)) {
            val m = Mola(0f, 900f, damp)
            m.jump(1f); m.jump(0f)
            var n = 0
            val goal = Mola::class.java.getDeclaredField("goal").apply { isAccessible = true }
            goal.setFloat(m, 1f)
            while (m.step(1f / hz) && n < hz) n++
            assertEquals(1f, m.value, 0.001f)
            assertTrue("$hz Hz levou $n quadros", n < hz * 0.6f)
        }
    }

    // ---- O que vem de fábrica na 1.7: vidro líquido, a 95% e com 10% de desfoque, sobre as Paisagens da Wikipédia, trocadas a cada 30 segundos ----

    @Test fun `de fabrica, vidro liquido sobre as Paisagens`() {
        val c = Config(); assertEquals(listOf("vidro", 95, 10, AmbientKind.PHOTO, "lands", "", "", 30, false), listOf(c.theme, c.glass, c.glassBlur, c.ambient, c.photoSource, c.photoTopic, c.photoPinned, c.photoTurn, c.wallMoves))
        assertEquals("o primeiro da lista, com o Café logo depois", listOf("vidro", "cafe", "papel"), Themes.all.take(3).map { it.id })
        // Uma TV nova grava, desliga e liga: continua igual. E "Voltar ao padrão" é o mesmo começo.
        val again = Store.parse(Store.json.encodeToString(Config.serializer(), c.copy(onboarded = true)))!!.current()
        assertEquals(listOf("vidro", 95, 10, AmbientKind.PHOTO, "lands", "", "", 30, false), listOf(again.theme, again.glass, again.glassBlur, again.ambient, again.photoSource, again.photoTopic, again.photoPinned, again.photoTurn, again.wallMoves))
        val bing = Store.parse(Store.json.encodeToString(Config.serializer(), c.copy(onboarded = true, photoSource = "bing")))!!.current(); assertEquals("quem escolhe a do Bing logo no começo continua nela", "bing", bing.photoSource)
        assertEquals(again, Store.parse(Store.json.encodeToString(Config.serializer(), again))!!.current())
    }

    @Test fun `quem ja usava o launcher fica com o que via`() {
        // Um arquivo antigo não diz o que a pessoa nunca trocou: ela via o Café, sem vidro, sobre o Crema.
        val velho = Store.parse("""{"onboarded":true}""")!!.current()
        fun look(c: Config) = listOf(c.theme, c.glass, c.glassBlur, c.ambient, c.living, c.photoTurn)
        assertEquals(listOf("cafe", 0, 60, AmbientKind.LIVING, "crema", 1_800), look(velho))
        assertEquals("gravado por esta versão e lido de novo", look(velho), look(Store.parse(Store.json.encodeToString(Config.serializer(), velho))!!.current()))
        // Os dois APKs de teste já diziam o fundo, e só ele.
        assertEquals(listOf("cafe", 0, 60, AmbientKind.LIVING, "brisa", 1_800), look(Store.parse("""{"onboarded":true,"living":"brisa","desk":{"known":true}}""")!!.current()))
        assertEquals("o vidro com os ajustes da pessoa", listOf("vidro", 70, 60, AmbientKind.LIVING, "fumaca", 1_800), look(Store.parse("""{"onboarded":true,"theme":"vidro","glass":70,"living":"fumaca","livingKept":"crema"}""")!!.current()))
        val foto = Store.parse("""{"onboarded":true,"ambient":"PHOTO","photoEvery":180,"desk":{"known":true}}""")!!.current(); assertEquals("bing" to 10_800, foto.photoSource to foto.photoTurn); assertEquals("cafe", foto.theme)
        assertEquals("dunas", Store.parse("""{"onboarded":true,"living":"dunas"}""")!!.living)
        assertEquals("um valor estranho não leva os outros", listOf("cafe", 0), Store.parse("""{"onboarded":true,"cardSize":"grande"}""")!!.let { listOf(it.theme, it.glass) })
    }

    @Test fun `trocar de tema liga e desliga o vidro, e cada um guarda os seus ajustes`() {
        val velho = Store.parse("""{"onboarded":true}""")!!
        fun glass(c: Config) = c.glass to c.glassBlur
        assertEquals("quem escolhe o vidro na lista recebe os de fábrica", 95 to 10, glass(velho.withTheme("vidro"))); assertEquals(0 to 60, glass(velho.withTheme("vidro").withTheme("ipe")))
        assertEquals("quem já o usa fica com os seus", 70 to 60, glass(velho.copy(theme = "vidro", glass = 70).withTheme("vidro"))); assertEquals(70 to 60, glass(velho.copy(theme = "vidro", glass = 70).withTheme("ipe").withTheme("caju").withTheme("vidro")))
        assertEquals("e quem pôs vidro em outro tema também", 40 to 80, glass(velho.copy(glass = 40, glassBlur = 80).withTheme("vidro").withTheme("cafe")))
        assertEquals("de fábrica, sair do vidro o desliga", 0 to 60, glass(Config().withTheme("cafe"))); assertEquals(95 to 10, glass(Config().withTheme("cafe").withTheme("mata").withTheme("vidro")))
        // O rodízio dos temas passa por todos e volta ao começo.
        var c = Config(); repeat(Themes.all.size) { val i = Themes.all.indexOfFirst { t -> t.id == c.theme }; c = c.withTheme(Themes.all[(i + 1) % Themes.all.size].id) }; assertEquals("vidro", c.theme); assertEquals(95 to 10, glass(c))
        // O vidro pede um fundo com contraste, e devolve o de antes; o que a pessoa escolheu à mão fica.
        assertEquals("fumaca", velho.withTheme("vidro").living); assertEquals("crema", velho.withTheme("vidro").withTheme("ipe").living); assertEquals("aurora", velho.copy(living = "aurora").withTheme("vidro").withTheme("ipe").living)
        assertEquals("fumaca", velho.copy(living = "fumaca").withTheme("vidro").withTheme("ipe").living); assertEquals("brisa", Config().withTheme("vidro").withTheme("cafe").living)
    }

    @Test fun `a foto troca de meio minuto a um dia, e o que ja estava escolhido vale igual`() {
        for (s in listOf(30, 60, 180, 300, 900, 1_800, 3_600, 10_800, 86_400)) { val c = Config().turning(s); assertEquals(s, c.photoTurn); assertEquals(s, Store.parse(Store.json.encodeToString(Config.serializer(), c))!!.photoTurn) }
        assertEquals(900, Store.parse("""{"photoEvery":15}""")!!.photoTurn); assertEquals(0, Config(photoEvery = 0, photoSeconds = 0).photoTurn)
        assertEquals("de meio minuto para uma hora", 3_600, Config().turning(30).turning(3_600).photoTurn)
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

    @Test fun `os textos nao quebram a pagina do celular`() {
        val html = java.io.File("src/main/assets/celular.html").readText(); val plain = com.fglauncher.app.remote.PhonePanel.fill(html) { "x" }
        // O programa, sem o que está entre aspas simples: se um texto fechar as aspas antes da hora, sobra um pedaço dele do lado de fora.
        fun outside(page: String) = page.substringAfter("<script>").replace(Regex("""'(?:[^'\\\n]|\\.)*'"""), "''")
        fun tags(page: String) = page.substringBefore("<script>").replace(Regex("""="[^"]*""""), "=").filter { it == '<' || it == '"' }.length
        val files = java.io.File("src/main/assets/i18n").listFiles()!!.filter { it.extension == "json" }; assertTrue(files.size >= 18)
        for (f in files) {
            val texts = kotlinx.serialization.json.Json.parseToJsonElement(f.readText()) as kotlinx.serialization.json.JsonObject
            val page = com.fglauncher.app.remote.PhonePanel.fill(html) { (texts[it] as? kotlinx.serialization.json.JsonPrimitive)?.content ?: it }
            assertEquals(f.name, outside(plain), outside(page)); assertEquals(f.name, tags(plain), tags(page))
        }
        assertEquals("<b title=\"&quot;a&quot;\"><script>say('didn\\'t \\\\ ok')", com.fglauncher.app.remote.PhonePanel.fill("<b title=\"{{a}}\"><script>say('{{b}}')") { if (it == "a") "\"a\"" else "didn't \\ ok" })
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

    @Test fun `a capa e guardada no tamanho em que aparece`() {
        assertEquals(com.fglauncher.app.data.Fit(320, 112), com.fglauncher.app.data.Fit.of(1920, 100, true)); assertEquals("em 4K, a de sempre", 480, com.fglauncher.app.data.Fit.of(3840, 100, true).wide)
        for (tela in listOf(1280, 1920, 2560, 3840)) for (t in 70..150 step 10) for (larga in listOf(true, false)) {
            val f = com.fglauncher.app.data.Fit.of(tela, t, larga); val cartao = (if (larga) 138f else 86f) * t / 100 * 1.08f * tela / 960
            if (larga) assertTrue("$tela $t: ${f.wide}", f.wide >= minOf(cartao, 480f)) else assertTrue("$tela $t: ${f.icon}", f.icon >= minOf(cartao, 192f))
        }
    }

    /** Na abertura, só o arquivo do idioma escolhido é lido, sem o inglês por baixo: nenhum idioma pode ficar sem texto. */
    @Test fun nenhum_idioma_fica_sem_texto() {
        val files = java.io.File("src/main/assets/i18n").listFiles()!!.filter { it.extension == "json" }; assertTrue(files.size >= 18)
        val keys = files.associate { f -> f.nameWithoutExtension to (kotlinx.serialization.json.Json.parseToJsonElement(f.readText()) as kotlinx.serialization.json.JsonObject).filterValues { (it as kotlinx.serialization.json.JsonPrimitive).content.isNotEmpty() }.keys }
        val whole = keys.getValue("en-US"); assertTrue(whole.size > 3_000)
        for (l in com.fglauncher.app.core.I18n.languages) { val t = keys[l.tag] ?: continue; if (l.tag != "pt-PT") assertEquals(l.tag, emptySet<String>(), whole - t - l.base?.let(keys::getValue).orEmpty()) }
    }
}
