package com.fglauncher.app

import com.fglauncher.app.core.Config
import com.fglauncher.app.core.NextRow
import com.fglauncher.app.core.RowKind
import com.fglauncher.app.core.Seen
import com.fglauncher.app.core.Store
import com.fglauncher.app.core.Viewer
import com.fglauncher.app.core.Watching
import com.fglauncher.app.core.Watching.DAY
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** "Continuar assistindo": só o que foi visto há pouco, do mais novo para o mais antigo, sem repetir nem inventar. */
class AssistindoTest {
    private val now = 1_800_000_000_000L
    private val hour = 3_600_000L
    private fun row(id: Int, title: String, ago: Long, pkg: String = "prime", type: Int = Watching.CONTINUE, length: Long = 100, position: Long = 40, shown: Boolean = true, detail: String = "", engaged: Long = now - ago) = NextRow(id.toLong(), pkg, type, title, detail, "https://x/$id.jpg", "intent:#Intent;end", length, position, engaged, shown)
    private fun cards(rows: List<NextRow> = emptyList(), seen: List<Seen> = emptyList(), off: Set<String> = emptySet(), gone: Map<String, Long> = emptyMap(), here: Set<String>? = null) = Watching.merge(rows, seen, off, gone, now, { here == null || it in here }, { it.uppercase() })

    @Test fun `o mural da TV vira so o que foi assistido`() {
        val l = cards(listOf(
            row(1, "Filme de anteontem", 2 * DAY), row(2, "Filme de hoje", hour), row(3, "Sugestão da semana", hour, type = 2), row(4, "Da minha lista", hour, type = 3),
            row(5, "De dois anos atrás", 700 * DAY), row(6, "Sem data", 0, engaged = 0), row(7, "Que a pessoa tirou na TV", hour, shown = false), row(8, "Já nos créditos", hour, position = 97),
            row(9, "Série", 3 * hour, type = Watching.NEXT, position = 0, detail = "Episódio 4"), row(10, "", hour), row(11, "Data do futuro", -3 * DAY),
        ))
        assertEquals(listOf("Filme de hoje", "Série", "Filme de anteontem"), l.map { it.title }); assertEquals(0.4f, l[0].progress!!, 0.001f); assertEquals("Episódio 4", l[1].detail)
    }

    @Test fun `o que o launcher viu tocar completa o que falta, sem repetir`() {
        val rows = listOf(row(1, "The Boys", hour, detail = "O nome do jogo"))
        val seen = listOf(
            Seen("youtube", "Como fazer pão", "Canal da Cozinha", at = now - 60_000, position = 754_000), Seen("prime", "O nome do jogo", "", at = now - hour + 30 * 60_000),
            Seen("prime", "amzn1.dv.gti.123".let { "" }, at = now - hour), Seen("netflix", "", at = now - 2 * hour), Seen("disney", "Moana", "", at = now - 40 * DAY), Seen("globo", "Fim", "", at = now - hour, length = 100, position = 99),
        )
        val l = cards(rows, seen)
        assertEquals(listOf("Como fazer pão", "The Boys", "NETFLIX"), l.map { it.title }); assertNull("sem duração, sem barra", l[0].progress); assertEquals(754_000, l[0].position); assertEquals("Canal da Cozinha", l[0].detail)
        assertEquals("quem tirou o aplicativo não o vê", listOf("The Boys", "NETFLIX"), cards(rows, seen, off = setOf("youtube")).map { it.title })
        assertEquals("nem o que não está mais instalado", listOf("The Boys"), cards(rows, seen, here = setOf("prime")).map { it.title })
        val key = l[0].key; assertEquals(2, cards(rows, seen, gone = mapOf(key to now - 30_000)).size); assertEquals("assistiu de novo, volta", 3, cards(rows, seen, gone = mapOf(key to now - 90_000)).size)
    }

    @Test fun `nenhum aplicativo toma a fileira`() {
        val l = cards((1..20).map { row(it, "Filme número $it", it * hour) } + row(30, "Do outro", 5 * DAY, pkg = "disney"))
        assertEquals(Watching.EACH, l.count { it.pkg == "prime" }); assertEquals("Do outro", l.last().title)
    }

    @Test fun `so nome de verdade e nome`() {
        for (x in listOf("amzn1.dv.gti.8cb6b1a5-aaaa", "OK", "null", "", " ", "3f2504e0-4f89-11d3-9a0c-0305e82c3301", "123456789", "Netflix", "https://x.y/z")) assertEquals("[$x]", "", Watching.named(x, "Netflix"))
        for (x in listOf("Moana", "1917", "Ghosts US", "24 horas", "#Alive", "O Auto da Compadecida", "千と千尋の神隠し")) assertEquals(x, Watching.named(x, "Netflix"))
    }

    @Test fun `a imagem do YouTube conta qual e o video`() {
        assertEquals("https://www.youtube.com/watch?v=aqz-KE-bpKQ", Watching.link("com.google.android.youtube.tv", "https://i.ytimg.com/vi/aqz-KE-bpKQ/hqdefault.jpg")); assertNull(Watching.link("com.google.android.youtube.tv", "/data/x.webp")); assertNull(Watching.link("outro", "https://i.ytimg.com/vi/aqz-KE-bpKQ/hqdefault.jpg"))
        assertEquals("12:34", Watching.clock(754_000)); assertEquals("1:02:03", Watching.clock(3_723_000)); assertEquals("0:09", Watching.clock(9_900))
    }

    private fun take(title: String, playing: Boolean = true, position: Long = 0, length: Long = 0, pkg: String = "youtube", art: String? = null) = Viewer.Take(pkg, title, "Canal", playing, position, length, art)

    @Test fun `passar os olhos nao e assistir`() {
        val v = Viewer(); var at = 0L
        repeat(10) { n -> assertNull(v.see(take("Amostra $n"), at, now, 0).keep); at += 15_000 }
        assertNull("um anúncio", v.see(take("Compre já"), at, now, 0).keep); at += 30_000; assertNull(v.see(take("O vídeo"), at, now, 0).keep)
        at += 59_000; assertNull(v.tick(at, now).keep); at += 2_000; val s = v.tick(at, now).keep!!; assertEquals("O vídeo", s.title); assertEquals(61_000, s.position)
        val short = Viewer(); short.see(take("Um curto", length = 58_000), 0, now, 0); assertNull(short.tick(400_000, now).keep)
    }

    @Test fun `a pausa nao conta e a posicao fica certa`() {
        val v = Viewer(); v.see(take("Filme", position = 600_000), 0, now, 0); v.see(take("Filme", playing = false, position = 650_000), 50_000, now, 0)
        assertNull("cinquenta segundos e uma hora parado", v.tick(3_650_000, now).keep); v.see(take("Filme", position = 650_000), 3_650_000, now, 0)
        val s = v.see(null, 3_670_000, now, 0).keep!!; assertEquals("fechou: ficou onde estava", 670_000, s.position)
    }

    @Test fun `o que chegou ao fim sai da fileira`() {
        val v = Viewer(); v.see(take("Episódio 1", length = 1_000_000), 0, now, 0); assertNotNull(v.tick(500_000, now).keep); val n = v.tick(960_000, now); assertNull(n.keep); assertEquals("youtube|episodio 1", n.drop)
        // O YouTube não diz a duração: um vídeo que dá lugar a outro sem ninguém apertar nada chegou ao fim; se alguém trocou, ficou pela metade.
        val y = Viewer(); y.see(take("A"), 0, now, 0); y.tick(300_000, now); val auto = y.see(take("B"), 301_000, now, idle = 290_000); assertNull(auto.keep); assertEquals("youtube|a", auto.drop)
        y.tick(600_000, now); val hand = y.see(take("C"), 601_000, now, idle = 800); assertEquals("B", hand.keep!!.title); assertNull(hand.drop)
    }

    @Test fun `o aplicativo que nao diz o nome precisa de mais tempo`() {
        val v = Viewer(); v.see(take("", pkg = "netflix"), 0, now, 0); assertNull(v.tick(120_000, now).keep); assertEquals("", v.tick(181_000, now).keep!!.title)
    }

    @Test fun `a fileira nova fica abaixo dos favoritos`() {
        val shown = { c: Config -> c.rows.filter { it.visible }.map { it.kind } }
        assertEquals(listOf(RowKind.FAVORITES, RowKind.CONTINUE), shown(Config()).take(2)); assertTrue(RowKind.RECENTS !in shown(Config())); assertTrue("continua disponível", Config().rows.any { it.kind == RowKind.RECENTS })
        // Quem vem da 1.7 sem ter mexido nas fileiras: o arquivo não as traz.
        assertEquals(Config().rows, Store.parse("""{"onboarded":true}""")!!.current().rows)
        fun row(id: String, kind: String, on: Boolean = true) = """{"id":"$id","kind":"$kind","title":"$id","visible":$on}"""
        fun from(vararg r: String) = Store.parse("""{"onboarded":true,"rows":[${r.joinToString(",")}]}""")!!.current()
        // Quem arrumou, mas deixou "Abertos recentemente" no lugar de fábrica: a troca é feita, e o nome que ela deu à outra fica.
        val a = from(row("favorites", "FAVORITES"), row("now", "NOW", false), row("recents", "RECENTS"), row("cameras", "CAMERAS"), row("Meus filmes", "CONTINUE"))
        assertEquals(listOf(RowKind.FAVORITES, RowKind.CONTINUE, RowKind.CAMERAS), shown(a)); assertEquals("Meus filmes", a.rows.first { it.kind == RowKind.CONTINUE }.title); assertEquals(5, a.rows.size)
        // Quem a pôs em outro canto, ou a tirou, fica como está.
        val b = from(row("favorites", "FAVORITES"), row("cameras", "CAMERAS"), row("recents", "RECENTS"), row("continue", "CONTINUE", false)); assertEquals(listOf(RowKind.FAVORITES, RowKind.CAMERAS, RowKind.RECENTS), shown(b))
        val c = from(row("favorites", "FAVORITES"), row("recents", "RECENTS", false), row("cameras", "CAMERAS")); assertEquals(listOf(RowKind.FAVORITES, RowKind.CAMERAS), shown(c))
        // E só uma vez: quem voltar atrás não é contrariado na próxima ligada da TV.
        val back = a.copy(rows = listOf(a.rows[0], a.rows.first { it.kind == RowKind.RECENTS }.copy(visible = true)) + a.rows.drop(1).filter { it.kind != RowKind.RECENTS })
        val again = Store.parse(Store.json.encodeToString(Config.serializer(), back))!!.current(); assertEquals(back.rows, again.rows)
        // Uma instalação nova que pôs "Abertos recentemente" em cima também não.
        val fresh = Config().let { f -> f.copy(rows = listOf(f.rows[0], f.rows.first { it.kind == RowKind.RECENTS }.copy(visible = true)) + f.rows.drop(1).filter { it.kind != RowKind.RECENTS }) }
        assertEquals(fresh.rows, Store.parse(Store.json.encodeToString(Config.serializer(), fresh))!!.current().rows)
    }
}
