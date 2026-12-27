package com.fglauncher.app

import android.media.tv.TvInputInfo
import com.fglauncher.app.core.Config
import com.fglauncher.app.core.Refused
import com.fglauncher.app.core.Store
import com.fglauncher.app.data.Blank
import com.fglauncher.app.data.InputEntry
import com.fglauncher.app.data.Inputs
import com.fglauncher.app.data.NoPictures
import com.fglauncher.app.data.Photo
import com.fglauncher.app.data.PhotoRepo
import com.fglauncher.app.data.RawInput
import com.fglauncher.app.data.arranged
import com.fglauncher.app.data.detailOf
import com.fglauncher.app.data.nameOf
import com.fglauncher.app.data.shown
import com.fglauncher.app.ui.Shelf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/** Os papéis de parede e as entradas da TV, nas regras que não precisam de aparelho. */
class PapeisTest {
    private fun old(json: String) = Store.parse(json)!!.current()
    private fun photo(id: String) = Photo(id, id, "", "", "t$id", "f$id")

    // ---- A categoria que saiu ----

    @Test fun `quem usava a comunidade que saiu cai nas paisagens`() {
        val saved = listOf("l1", "Lago", "ana", "Lemmy, earthporn@lemmy.ml", "https://lemmy.ml/p/1", "https://lemmy.ml/i/1").joinToString("\\u001f")
        val c = old("""{"onboarded":true,"ambient":"PHOTO","photoSource":"community","photoTopic":"EarthPorn@lemmy.ml","communities":["earthporn@lemmy.world","photography@lemmy.world"],"photoFavorites":["$saved"],"photoPinned":"$saved"}""")
        assertEquals("lands", c.photoSource); assertEquals("", c.photoTopic); assertEquals(listOf("photography@lemmy.world"), c.communities)
        assertTrue("o acervo novo existe", PhotoRepo.sources.any { it.id == c.photoSource && it.topics.isNotEmpty() })
        // A imagem guardada continua guardada, com o endereço e o autor.
        for (p in c.photoFavorites + c.photoPinned) { val f = p.split('\u001f'); assertEquals(6, f.size); assertEquals(listOf("l1", "Lago", "ana", "Lemmy", "https://lemmy.ml/p/1", "https://lemmy.ml/i/1"), f) }
        assertFalse(Store.json.encodeToString(Config.serializer(), c).contains("earthporn", ignoreCase = true)); assertEquals(c, c.current())
        // Com a comunidade escolhida antes e outro acervo em uso, nada muda além dela.
        assertEquals("nasa", old("""{"photoSource":"nasa","photoTopic":"earthporn@lemmy.ml"}""").photoSource)
        assertEquals("photography@lemmy.world", old("""{"photoSource":"community","photoTopic":"photography@lemmy.world"}""").photoTopic)
    }

    @Test fun `quem vem da 1_1 com fotografia continua na wikipedia`() {
        assertEquals("commons" to "mountain", old("""{"onboarded":true,"ambient":"PHOTO","photoTopic":"mountain"}""").let { it.photoSource to it.photoTopic })
        assertEquals("sem fotografia no fundo, vale o de fábrica de agora", "bing", old("""{"onboarded":true}""").photoSource)
        val new = old("""{"onboarded":true}""").copy(ambient = com.fglauncher.app.core.AmbientKind.PHOTO); assertEquals("quem escolhe a do Bing depois continua nela", "bing", new.current().photoSource)
    }

    @Test fun `a foto vem no tamanho da tela`() {
        fun p(thumb: String, full: String) = Photo("x", "", "", "", thumb, full)
        val bing = p("https://www.bing.com/th?id=OHR.Neve_PT-BR123_1920x1080.jpg&w=480&h=270", "https://www.bing.com/th?id=OHR.Neve_PT-BR123_UHD.jpg"); val small = "https://www.bing.com/th?id=OHR.Neve_PT-BR123_1920x1080.jpg"
        assertEquals(small, PhotoRepo.fit(bing, 1920)); assertEquals(small, PhotoRepo.fit(bing, 1280)); assertEquals(bing.full, PhotoRepo.fit(bing, 2560)); assertEquals("sem saber a tela, a maior", bing.full, PhotoRepo.fit(bing, 0))
        val w = "https://upload.wikimedia.org/wikipedia/commons/thumb/a/ab/Lago.jpg/"
        // A Wikipédia só guarda certas larguras: 1920 é uma delas, também quando o original não chega a 3840.
        assertEquals(w + "1920px-Lago.jpg", PhotoRepo.fit(p(w + "500px-Lago.jpg", w + "3840px-Lago.jpg"), 1920)); assertEquals(w + "1920px-Lago.jpg", PhotoRepo.fit(p(w + "500px-Lago.jpg", "https://upload.wikimedia.org/wikipedia/commons/a/ab/Lago.jpg"), 1920))
        assertEquals(w + "3840px-Lago.jpg", PhotoRepo.fit(p(w + "500px-Lago.jpg", w + "3840px-Lago.jpg"), 2560))
        for (other in listOf("https://images-assets.nasa.gov/a~orig.jpg", "/data/user/0/minha.jpg", "file:///android_asset/paisagens/reine.webp")) assertEquals(other, PhotoRepo.fit(p(other, other), 1920))
    }

    @Test fun `a palavra nao aparece em lugar nenhum da tela`() {
        val words = PhotoRepo.sources.flatMap { s -> listOf(s.name, s.note, s.who) + s.topics.flatMap { listOf(it.first, it.second) } } + PhotoRepo.suggested + PhotoRepo.suggested.map(PhotoRepo::label)
        assertEquals(emptyList<String>(), words.filter(PhotoRepo::rude))
        for (folder in listOf("src/main/assets", "../docs", "../README.md", "../CHANGELOG.md")) for (f in File(folder).walkTopDown().filter { it.isFile && it.extension in setOf("json", "html", "js", "md", "txt") }) assertFalse(f.path, f.readText().contains("earthporn", ignoreCase = true))
        assertTrue(PhotoRepo.rude("EarthPorn")); assertTrue(PhotoRepo.rude("cityporn")); assertFalse(PhotoRepo.rude("photography"))
    }

    @Test fun `cada tema das paisagens tem fotos certas e nome proprio`() {
        val lands = PhotoRepo.sources.first { it.id == "lands" }
        assertTrue("dez temas ou mais", lands.topics.size > 10); assertEquals(lands.topics.size, lands.topics.map { it.first }.toSet().size)
        for (s in listOf("lands", "commons")) for ((n, w) in PhotoRepo.sources.first { it.id == s }.topics) assertTrue("$n tem categoria pronta", PhotoRepo.steady(w))
        assertEquals("cada comunidade sugerida tem nome na tela", PhotoRepo.suggested.size, PhotoRepo.suggested.map(PhotoRepo::label).filter { it.first().isUpperCase() }.toSet().size)
        assertEquals("a da pessoa mantém o nome", "minhafoto", PhotoRepo.label("minhafoto@lemmy.world"))
    }

    // ---- As imagens que não apareciam ----

    /** Uma pergunta que não para no meio, como as da rede: o cancelamento só é notado quando a resposta chega. */
    private suspend fun slowly(ms: Long) = withContext(Dispatchers.IO) { Thread.sleep(ms) }

    @Test fun `a resposta atrasada de outro acervo nao apaga as imagens`() = runBlocking {
        val shelf = Shelf { source, _, _ -> if (source == "lento") { slowly(500); error("caiu") } else { slowly(60); (1..9).map { photo("$source$it") } } }
        val first = launch { shelf.open("lento", "") }
        delay(80); first.cancel(); shelf.open("best", "")
        assertEquals(Shelf.State.READY, shelf.state); assertEquals(9, shelf.photos.size)
        delay(700)
        assertEquals("continuam na tela", Shelf.State.READY, shelf.state); assertEquals("best1", shelf.photos.first().id); assertNull(shelf.why)
    }

    @Test fun `uma pagina que falha nao estraga as outras`() = runBlocking {
        val shelf = Shelf { _, _, page -> when (page) { 0 -> (1..9).map { photo("a$it") }; 1 -> (8..12).map { photo("a$it") }; else -> throw Refused(500, "x") } }
        shelf.open("best", ""); shelf.more("best", ""); assertEquals("sem repetir", 12, shelf.photos.size)
        shelf.more("best", ""); assertEquals(Shelf.State.READY, shelf.state); assertEquals(12, shelf.photos.size)
    }

    @Test fun `nada fica vazio em silencio`() = runBlocking {
        val none = Shelf { _, _, _ -> emptyList() }; none.open("nasa", ""); assertEquals(Shelf.State.FAILED, none.state); assertTrue(none.why is NoPictures)
        val broken = Shelf { _, _, _ -> throw UnknownHostException("wallhaven.cc") }; broken.open("best", ""); assertEquals(Shelf.State.FAILED, broken.state); assertTrue(broken.why is UnknownHostException)
        // Miniaturas que não carregam: contam só enquanto nenhuma carregou.
        val blind = Shelf { _, _, _ -> (1..9).map { photo("$it") } }; blind.open("best", ""); (1..6).forEach { blind.failed("$it") }; assertEquals(6, blind.blanks); blind.blank(); assertEquals(Shelf.State.FAILED, blind.state); assertTrue(blind.why is Blank)
        val partial = Shelf { _, _, _ -> (1..9).map { photo("$it") } }; partial.open("best", ""); partial.held = "2"; (1..3).forEach { partial.failed("$it") }; assertEquals(3, partial.blanks); partial.loaded(); assertEquals("as que não carregam saem, menos a que está em foco", listOf("2", "4", "5", "6", "7", "8", "9"), partial.photos.map { it.id }); partial.failed("9"); assertEquals(6, partial.photos.size); assertEquals(0, partial.blanks)
        val reasons = listOf(NoPictures(), Blank(), UnknownHostException(), SocketTimeoutException(), Refused(429, ""), Refused(403, ""), Refused(503, ""), IllegalStateException()).map { PhotoRepo.why(it, "Wallhaven") }
        assertEquals("cada motivo tem a própria frase", reasons.size, reasons.toSet().size); assertTrue(reasons.all { "Wallhaven" in it }); assertTrue(reasons.any { "403" in it })
    }

    // ---- As entradas da TV ----

    private val HDMI = TvInputInfo.TYPE_HDMI; private val TUNER = TvInputInfo.TYPE_TUNER; private val OTHER = TvInputInfo.TYPE_OTHER
    private fun pick(vararg r: RawInput) = Inputs.pick(r.toList()) { "globotv" in it }
    private val hdmi1 = RawInput("com.tcl.hdmi/.Hdmi/HW5", "HDMI 1", HDMI, true, "com.tcl.hdmi", "HDMI", connected = true)
    private val hdmi2 = RawInput("com.tcl.hdmi/.Hdmi/HW6", "HDMI 2", HDMI, true, "com.tcl.hdmi", "HDMI")
    private val airplay = RawInput("com.tcl.airplay/.In", "AirPlay", OTHER, true, "com.tcl.airplay", "AirPlay", connected = true)
    private val globo = RawInput("com.globo.globotv/.TvService", "Globoplay", TUNER, false, "com.globo.globotv", "Globoplay", launcher = true, connected = true, target = "com.tv/.Main")
    private val live = RawInput("com.canais/.LiveService", "Live TV", TUNER, false, "com.canais", "Canais", maker = true, connected = true, target = "com.tv/.Main")
    private val tv = RawInput("com.sintonia/.Tuner", "TV", TUNER, false, "com.sintonia", "Sintonia", maker = true, connected = true, target = "com.tv/.Main")

    @Test fun `so entram as entradas da propria tv`() {
        val l = pick(hdmi1, hdmi2, airplay, globo, live.copy(target = "a/.A"), tv.copy(target = "b/.B"), RawInput("com.pluto/.S", "Pluto", TUNER, false, "com.pluto", "Pluto", system = false), RawInput("com.loja/.S", "Filmes", TUNER, false, "com.loja", "Filmes", launcher = true))
        assertEquals("o Globoplay de fábrica também sai", listOf("HDMI 1", "HDMI 2", "AirPlay", "Live TV", "TV"), l.map { it.label })
        assertEquals("ligado só no cabo com aparelho", listOf("HDMI 1"), l.filter { it.connected }.map { it.label })
        assertEquals("Canais", Config().detailOf(l.first { it.label == "Live TV" })); assertEquals("diz de que aplicativo vem", "Canais", l.first { it.label == "Live TV" }.from); assertEquals("não repete o nome", "", l.first { it.label == "AirPlay" }.from)
        assertEquals("a que a pessoa escondeu na TV não volta", emptyList<InputEntry>(), pick(hdmi1.copy(hidden = true)))
    }

    @Test fun `a segunda linha so aparece quando diz algo`() {
        for (app in listOf("AirplayAPK", "AirPlay", "Airplay App", "com.tcl.airplay", "airplay_service", "AirPlayService", "TvInput", "")) assertEquals(app, "", pick(airplay.copy(app = app)).first().from)
        for ((label, app) in listOf("Live TV" to "Canais", "Live TV" to "TCL Channel", "Miracast" to "Tela sem fio", "Rádio" to "Sintonia FM")) assertEquals(app, pick(airplay.copy(label = label, app = app)).first().from)
        assertEquals("o nome dado pela pessoa vence, e o aparelho ligado continua dito", "Videogame" to "Ligado", Config(names = mapOf("input:" + hdmi1.id to "Videogame")).let { c -> pick(hdmi1).first().let { c.nameOf(it) to c.detailOf(it) } })
    }

    @Test fun `duas entradas de canais iguais viram uma, e a da antena nunca se perde`() {
        val one = pick(hdmi1, live, tv); assertEquals(listOf("HDMI 1", "TV"), one.map { it.label }); val x = one.last()
        assertEquals(Inputs.CHANNELS, x.id); assertEquals(listOf("Live TV", "TV"), x.joined.map { it.label }); assertTrue("os dados crus das duas", x.facts.containsAll(listOf(live.id, tv.id)))
        val hw = tv.copy(id = "com.sintonia/.Tuner/HW3"); val two = pick(live, hw)
        assertEquals("sabendo qual é a da antena, ficam as duas", 2, two.size); assertTrue(two.first().antenna); assertEquals("Antena ou cabo", Config().nameOf(two.first())); assertEquals("Live TV", Config().nameOf(two.last()))
        assertEquals("destinos diferentes não se juntam", 2, pick(live, tv.copy(target = "outro/.Main")).size); assertEquals("destino desconhecido também não", 2, pick(live.copy(target = ""), tv.copy(target = "")).size)
    }

    @Test fun `nome, ordem e entradas escondidas valem em todo lugar`() {
        val all = pick(hdmi1, hdmi2, airplay); val c = Config(names = mapOf("input:" + hdmi2.id to "Videogame"), inputsOrder = listOf(airplay.id, hdmi2.id), inputsHidden = listOf(hdmi1.id))
        assertEquals(listOf("AirPlay", "Videogame"), c.shown(all).map { c.nameOf(it) }); assertEquals("nos ajustes, a escondida continua", 3, c.arranged(all).size)
        assertEquals("Ligado", Config().detailOf(all.first())); assertNull(Config().detailOf(all[1]))
        assertEquals("vai e volta no arquivo", c, Store.json.decodeFromString(Config.serializer(), Store.json.encodeToString(Config.serializer(), c)))
    }
}
