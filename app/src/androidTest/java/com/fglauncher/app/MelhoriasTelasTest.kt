package com.fglauncher.app

import android.os.ParcelFileDescriptor
import android.view.KeyEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.fglauncher.app.core.AmbientKind
import com.fglauncher.app.core.Config
import com.fglauncher.app.core.I18n
import com.fglauncher.app.core.Panel
import com.fglauncher.app.system.Actions
import com.fglauncher.app.system.HelperService
import com.fglauncher.app.system.Overs
import com.fglauncher.app.ui.kit.type
import com.fglauncher.app.ui.settings.withTheme
import com.fglauncher.app.ui.tools.TOOLS
import com.fglauncher.app.ui.tools.ToolsActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import kotlin.math.abs

/** O que mudou na 1.5: o caminho das setas, mover itens, o painel rápido em blocos e as ferramentas na tela inicial. */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class MelhoriasTelasTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val app = ins.targetContext.applicationContext
    private val hub get() = Hub.get(app)
    private val leitor by lazy { Leitor(ins) }
    private val up = KeyEvent.KEYCODE_DPAD_UP; private val down = KeyEvent.KEYCODE_DPAD_DOWN; private val left = KeyEvent.KEYCODE_DPAD_LEFT; private val right = KeyEvent.KEYCODE_DPAD_RIGHT
    private val ok = KeyEvent.KEYCODE_DPAD_CENTER; private val back = KeyEvent.KEYCODE_BACK

    private fun sh(c: String): String = ParcelFileDescriptor.AutoCloseInputStream(ins.getUiAutomation(android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES).executeShellCommand(c)).bufferedReader().readText()
    private fun shot(name: String, wait: Long = 800) { Thread.sleep(wait); sh("timeout 20 screencap -p /data/local/tmp/telas/$name.png"); leitor.cortados().ifEmpty { null }?.let { log("LETRA CORTADA em $name: $it"); cortadas += "$name: $it" }; leitor.encurtados().ifEmpty { null }?.let { log("encurtados em $name: $it") }; leitor.confere(name) }
    private val cortadas = ArrayList<String>()
    @org.junit.After fun letras() { assertEquals("a letra do item em foco se lê em toda captura", emptyList<String>(), Leitor.acerto().take(12)); assertEquals("nenhuma letra cortada", emptyList<String>(), cortadas.toList()) }
    private fun key(vararg k: Int, gap: Long = 280) = k.forEach { sh("input keyevent $it"); Thread.sleep(gap) }
    private fun hold() { sh("input keyevent --longpress $ok"); Thread.sleep(700) }
    private fun conf(change: (Config) -> Config) { ins.runOnMainSync { hub.store.edit(change) }; Thread.sleep(250) }
    private fun home() { ins.runOnMainSync { Actions.home(app) }; leitor.espera(12_000) { MainActivity.visible }; Thread.sleep(1_000) }
    private fun open(p: Place) { ins.runOnMainSync { hub.pending.value = p }; Thread.sleep(1_300) }
    private fun log(s: String) = android.util.Log.i("FGTESTE", s)
    private fun foco() = leitor.foco()?.texto.orEmpty()
    private fun toca(texto: String) { assertTrue("há \"$texto\": ${leitor.textos().take(40)}", leitor.espera(6_000) { leitor.focarTitulo(texto) }); Thread.sleep(300); key(ok); Thread.sleep(300) }
    private fun anda(texto: String, k: Int, n: Int = 14): Boolean { for (i in 0..n) { if (foco() == texto || foco().startsWith("$texto | ")) return true; if (i < n) key(k, gap = 220) }; return false }

    @Before fun ready() {
        androidx.test.uiautomator.Configurator.getInstance().uiAutomationFlags = android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        sh("mkdir -p /data/local/tmp/telas")
        ins.runOnMainSync { hub.apps.demo(TelasTest.apps, TelasTest.covers, TelasTest.inputs); I18n.load(app, "pt-BR"); Overs.closeAll() }
        conf { TelasTest.start.copy(ambient = AmbientKind.LIVING, calmStyle = AmbientKind.LIVING) }
    }

    // ---- O caminho das setas ----

    /** A fileira de cada item, pela altura dele. */
    private fun fileira(p: Leitor.Peca?) = p?.caixa?.center?.y ?: -1f

    /** A segunda fileira dos papéis de parede, que o controle pulava: de qualquer item da primeira, a seta para baixo entra nela. */
    @Test fun x01_papeis_com_as_setas() {
        home(); open(Place.AMBIENT); leitor.espera(25_000) { leitor.pecas().count { it.botao && it.caixa.height > 150 } >= 4 }
        val nomes = listOf("Foto do dia", "Mais votados", "Trocar sozinho")
        val y = nomes.map { n -> leitor.pecas().first { it.botao && it.texto.startsWith(n) }.caixa.center.y }
        log("fileiras em $y"); assertTrue("três fileiras, de cima para baixo", y[0] < y[1] || y[1] < y[2])
        val erros = ArrayList<String>()
        // Toda fileira de botões da parte de cima, na ordem em que aparece na tela.
        fun linhas() = leitor.pecas().filter { it.botao && it.caixa.height < 130 && it.caixa.top > 60 }.groupBy { Math.round(it.caixa.center.y / 12f) }.toSortedMap().values.filter { it.size >= 2 }.map { l -> l.sortedBy { it.caixa.left } }
        // Cada aba tem as suas fileiras: numa, os acervos e os temas; em outra, o botão Ver agora acima da lista.
        for (aba in listOf("Fotografia", "Vídeo aéreo")) {
            assertTrue(leitor.focarTitulo(aba)); Thread.sleep(1_500)
            val all = linhas(); log("linhas em $aba: " + all.joinToString(" / ") { l -> l.joinToString(",") { it.texto.take(14) } })
            for (i in 0 until all.size - 1) for (item in listOf(all[i].first(), all[i][all[i].size / 2], all[i].last())) {
                if (i == 0 && !item.texto.startsWith(aba) || !leitor.focarPeca(item)) continue; Thread.sleep(250); key(down)
                val f = leitor.foco(); val want = all[i + 1].first().caixa.center.y
                if (abs(fileira(f) - want) > 30) erros += "de \"${item.texto}\" para baixo caiu em $f"
                key(up); if (abs(fileira(leitor.foco()) - item.caixa.center.y) > 30) erros += "e para cima não voltou a \"${item.texto}\": ${leitor.foco()}"
            }
            if (aba == "Vídeo aéreo") { assertTrue(leitor.focarTitulo(aba)); Thread.sleep(300); key(down); assertTrue("Ver agora não é pulado: ${foco()}", foco().startsWith("Ver agora")) }
        }
        shot("x01-papeis"); assertEquals("nenhuma fileira pulada", emptyList<String>(), erros)
    }

    /** No teclado do launcher, a seta vai sempre para a tecla vizinha: a mais próxima na fileira de cima ou de baixo. */
    @Test fun x02_teclado() {
        home(); open(Place.SETTINGS)
        ins.runOnMainSync { hub.events.tryEmit(UiEvent.Show { _ -> val m = com.fglauncher.app.ui.kit.LocalModals.current; androidx.compose.runtime.LaunchedEffect(Unit) { m.stack.clear(); m.type("Um texto") { } } }) }
        Thread.sleep(1_500); vizinhas("janela de texto"); shot("x02-teclado"); key(back); Thread.sleep(500)
        home(); open(Place.SEARCH); Thread.sleep(800); vizinhas("busca"); shot("x02-busca")
    }
    private fun vizinhas(onde: String) {
        // A tela de trás continua montada: o teclado é onde estão as teclas de uma letra só, mais a fileira de baixo.
        val todas = leitor.pecas().filter { it.botao && it.caixa.height in 30f..150f }; val letra = todas.filter { it.texto.length == 1 && it.texto[0].isLetterOrDigit() }.ifEmpty { todas }
        val x0 = letra.minOf { it.caixa.left }; val x1 = letra.maxOf { it.caixa.right }; val y0 = letra.minOf { it.caixa.top } - 4f; val alta = letra.first().caixa.height; val y1 = letra.maxOf { it.caixa.bottom } + alta * 1.4f; val larga = letra.first().caixa.width
        val keys = todas.filter { it.caixa.left >= x0 - larga && it.caixa.right <= x1 + larga * 1.5f && it.caixa.top >= y0 && it.caixa.bottom <= y1 && abs(it.caixa.height - alta) < alta * 0.25f }
        // As fileiras de teclas começam todas na mesma margem; o que é da tela de trás, não.
        val lines = keys.groupBy { Math.round(it.caixa.center.y / 8f) }.toSortedMap().values.map { l -> l.sortedBy { it.caixa.left } }
        val rows = lines.filter { l -> l.size >= 4 && abs(l.first().caixa.left - x0) < larga * 0.8f }
        assertTrue("$onde: achei as fileiras do teclado, e são ${lines.map { l -> l.map { it.texto } }}", rows.size >= 4)
        val erros = ArrayList<String>(); var n = 0
        fun foca(p: Leitor.Peca): Boolean = leitor.focarPeca(p)
        for ((i, row) in rows.withIndex()) for (k in row) for ((code, to) in listOf(down to i + 1, up to i - 1)) {
            val next = rows.getOrNull(to) ?: continue
            if (!foca(k)) continue; Thread.sleep(60); key(code, gap = 130); val f = leitor.foco(); n++
            val c = k.caixa.center.x; val best = next.minOf { p -> maxOf(p.caixa.left - c, c - p.caixa.right, 0f) }
            val d = f?.let { maxOf(it.caixa.left - c, c - it.caixa.right, 0f) } ?: 9_999f
            if (f == null || abs(f.caixa.center.y - next.first().caixa.center.y) > 20 || d > best + k.caixa.width * 0.6f) erros += "de ${k.texto} ${if (code == down) "para baixo" else "para cima"} caiu em $f"
        }
        for (row in rows) for ((a, b) in row.zipWithNext()) { if (!foca(a)) continue; key(right, gap = 110); n++; if (leitor.foco()?.id != b.id) erros += "de ${a.texto} para a direita caiu em ${leitor.foco()}, e não em ${b.texto}" }
        log("$onde: $n passos conferidos em ${rows.map { it.size }}"); assertEquals("$onde: toda seta vai para a tecla vizinha", emptyList<String>(), erros)
    }

    // ---- Mover na tela inicial ----

    private fun naTela(): Boolean { val f = leitor.foco() ?: return false; val w = ins.targetContext.resources.displayMetrics.widthPixels; return f.caixa.left >= -2 && f.caixa.right <= w + 2 }

    /** Um só "Mover", igual em todas as fileiras, e a tela vai junto com o item. */
    @Test fun x03_mover() {
        conf { it.copy(favorites = TelasTest.apps.map { a -> a.pkg }) }; home()
        val nome = TelasTest.apps.last().label
        // Nos aplicativos: do fim ao começo, com a fileira maior que a tela.
        assertTrue("começa pelos favoritos", leitor.espera(6_000) { leitor.focarTitulo(TelasTest.apps.first().label) }); assertTrue("chega ao último: ${foco()}", anda(nome, right, 26)); shot("x03-app-antes"); hold(); assertTrue("menu: ${leitor.textos().take(20)}", leitor.tem("Mover")); toca("Mover"); Thread.sleep(500)
        val id = TelasTest.apps.last().pkg; val pulos = ArrayList<String>()
        for (n in 1 until TelasTest.apps.size) { key(left, gap = 420); if (!naTela()) pulos += "passo $n: ${leitor.foco()}"; if (n == 3 || n == TelasTest.apps.size - 2) shot("x03-app-passo-$n", 300) }
        assertEquals("o item nunca sai da tela", emptyList<String>(), pulos); assertEquals("chegou ao começo", id, hub.store.now.favorites.first()); key(ok); Thread.sleep(400); shot("x03-app-solto")
        key(right); assertEquals("solto, a seta só anda", id, hub.store.now.favorites.first())
        // Nos atalhos: o mesmo gesto.
        val todos = hub.store.now.shortcuts; val um = todos.first(); val titulo = Actions.info(hub, um).title
        for (n in 1..6) { key(down); if (todos.any { Actions.info(hub, it).title == foco().substringBefore(" | ") }) break }
        assertTrue("chega ao primeiro atalho: ${foco()}", anda(titulo, left, 16)); hold()
        assertTrue(leitor.tem("Mover")); assertFalse("sem o jeito antigo", leitor.tem("Mover para a")); shot("x03-atalho-menu"); toca("Mover"); Thread.sleep(400)
        for (n in 1 until todos.size) { key(right, gap = 420); if (!naTela()) pulos += "atalho, passo $n: ${leitor.foco()}"; if (n == 2) shot("x03-atalho-movendo", 300) }
        assertEquals("o atalho nunca sai da tela", emptyList<String>(), pulos); assertEquals("foi até o fim", um, hub.store.now.shortcuts.last()); shot("x03-atalho-fim", 300); key(back); Thread.sleep(400); key(left); assertEquals("Voltar também solta", um, hub.store.now.shortcuts.last())
        assertTrue("continua na tela inicial", MainActivity.current?.where == Place.HOME)
    }

    // ---- O painel rápido ----

    private fun assistente() {
        sh("appops set ${app.packageName} ACCESS_RESTRICTED_SETTINGS allow"); sh("appops set ${app.packageName} SYSTEM_ALERT_WINDOW allow")
        sh("settings put secure enabled_accessibility_services ${app.packageName}/com.fglauncher.app.system.HelperService"); sh("settings put secure accessibility_enabled 1")
        assertTrue("assistente ligado", leitor.espera(12_000) { HelperService.instance != null }); ins.runOnMainSync { hub.tv.refresh() }; Thread.sleep(6_000)
    }

    @Test fun x04_painel_arrumar() {
        home(); open(Place.CENTRAL); shot("x04-painel", 1_500)
        key(down, down, down); shot("x04-painel-foco")
        // Segurar OK: o menu do bloco, com os tamanhos.
        assertTrue(leitor.focarTitulo("Jogos")); Thread.sleep(300); hold(); assertTrue("menu do bloco: ${leitor.textos().take(20)}", leitor.tem("Grande")); shot("x04-menu"); toca("Grande"); assertEquals("BIG", hub.store.now.panelSizes["games"]); shot("x04-menu-grande", 400); key(back); Thread.sleep(500); shot("x04-grande")
        assertTrue("o foco volta ao bloco: ${foco()}", foco().startsWith("Jogos"))
        // Mover pelo menu, com as setas.
        hold(); toca("Mover"); shot("x04-na-mao", 500); val antes = hub.store.now.panel.indexOf("games"); key(up, up, left); assertTrue("subiu", hub.store.now.panel.indexOf("games") < antes); shot("x04-movido", 500); key(ok)
        // Ainda arrumando: OK pega outro, Voltar solta, Voltar termina, e só o seguinte fecha.
        assertTrue(leitor.tem("Arrumar o painel")); assertTrue(leitor.focarTitulo("Ferramentas")); Thread.sleep(300); key(ok); assertTrue(leitor.tem("Setas para mover, OK para soltar")); key(back); assertTrue(leitor.espera { leitor.tem("OK pega. Segure OK para o tamanho") }); shot("x04-arrumando", 500)
        key(back); assertTrue("terminou", leitor.espera { !leitor.tem("Arrumar o painel") }); assertTrue("e o painel continua", leitor.tem("Luz quente"))
        // Tirar e pôr.
        assertTrue(leitor.focarTitulo("Ferramentas")); Thread.sleep(300); hold(); toca("Tirar do painel"); assertFalse("tools" in hub.store.now.panel); assertTrue("o foco fica no painel", leitor.espera { leitor.foco() != null })
        toca("Arrumar"); Thread.sleep(400); toca("Pôr outro bloco"); Thread.sleep(500); shot("x04-adicionar"); toca("Previsão do tempo"); Thread.sleep(500); assertTrue("weather" in hub.store.now.panel); shot("x04-com-tempo")
        key(back, back); assertTrue("fechou", leitor.espera { MainActivity.current?.where == Place.HOME })
        // Uma barra estreita: OK prende, as setas mudam, OK solta.
        open(Place.CENTRAL); Thread.sleep(500); assertTrue(leitor.focarTitulo("Luz quente")); Thread.sleep(300); key(ok); shot("x04-barra-presa", 400); key(right, right, right); assertEquals(30, hub.store.now.warmth); key(ok); key(right); assertEquals("solta, a seta passa ao vizinho", 30, hub.store.now.warmth); assertTrue("no vizinho: ${foco()}", foco().startsWith("Escurecer"))
        conf { it.copy(warmth = 0) }
    }

    /** O painel com muita coisa, nos dois modos de cor e com vidro, e por cima de outro aplicativo. */
    @Test fun x05_painel_cheio() {
        val cheio = listOf("weather", "volume", "warm", "dim", "tool:timer", "tool:notes", "app:" + TelasTest.apps[0].pkg, "app:" + TelasTest.apps[1].pkg, "sleep", "mute", "tool:sounds", "phone", "cameras", "games", "tools", "off", "notices")
        val sizes = mapOf("weather" to "BIG", "app:" + TelasTest.apps[0].pkg to "BIG", "games" to "WIDE")
        conf { it.copy(panel = cheio, panelSizes = sizes) }; home(); open(Place.CENTRAL); shot("x05-escuro", 2_500); key(down, down, down, down); shot("x05-escuro-meio"); repeat(6) { key(down, gap = 160) }; shot("x05-escuro-fim")
        key(back); conf { it.copy(light = com.fglauncher.app.core.LightMode.LIGHT) }; home(); open(Place.CENTRAL); key(down, down); shot("x05-claro", 1_500)
        key(back); conf { it.copy(light = TelasTest.start.light).withTheme("vidro") }; home(); open(Place.CENTRAL); key(down, down); shot("x05-vidro", 1_500); key(back); conf { TelasTest.start.copy(panel = cheio, panelSizes = sizes) }
        assistente(); sh("am start -W -f 0x10008000 -a android.settings.SETTINGS"); assertTrue(leitor.espera(9_000) { !MainActivity.visible }); Thread.sleep(1_200)
        ins.runOnMainSync { HelperService.instance!!.togglePanel() }; assertTrue(leitor.espera(9_000) { leitor.foco() != null }); shot("x05-por-cima", 1_500)
        assertTrue("desce até as câmeras: ${foco()}", anda("Câmeras", down, 14)); key(right); assertTrue("Jogos ao lado: ${foco()}", foco().startsWith("Jogos")); Thread.sleep(300); hold(); assertTrue("o menu abre por cima de outro aplicativo", leitor.espera { leitor.tem("Tirar do painel") }); shot("x05-por-cima-menu"); toca("Mover"); key(up); shot("x05-por-cima-movendo", 400); key(back); key(back); assertTrue(leitor.espera { !leitor.tem("Arrumar o painel") }); assertTrue(HelperService.instance!!.panelOpen); key(back); assertTrue("e o último Voltar fecha", leitor.espera { !HelperService.instance!!.panelOpen })
    }

    // ---- Ferramentas ----

    @Test fun x06_ferramentas() {
        ins.runOnMainSync { ToolsActivity.open(app) }; shot("x06-estante", 2_500); repeat(4) { key(down, gap = 200) }; shot("x06-estante-fim")
        com.fglauncher.app.tools.Drawer.let { d ->
            val hoje = java.time.LocalDate.now().toEpochDay()
            ins.runOnMainSync {
                d.notes = listOf("Comprar pão e café", "Reunião da escola na quinta, às 19h. Levar a caderneta de vacinação", "Regar as plantas").mapIndexed { i, s -> com.fglauncher.app.tools.Drawer.NoteCard(i + 1L, s, i, done = i == 2) }
                d.dates = listOf("Férias em Natal" to 42L, "Prova final" to 6L, "Aniversário da casa" to 0L).mapIndexed { i, (n, l) -> com.fglauncher.app.tools.Drawer.Date(i + 1L, n, hoje + l, false) }
            }
        }
        for (t in TOOLS) { ins.runOnMainSync { ToolsActivity.open(app, t.id) }; Thread.sleep(if (t.id == "weather" || t.id == "convert") 5_000 else 1_800); assertTrue("${t.id} abre com foco", t.id in setOf("breath", "screen", "lamp") || leitor.espera(6_000) { leitor.foco() != null }); shot("x06-${t.id}", 300) }
        key(back)
    }

    /** Os quatro jogos novos: o começo, uma partida jogada por conta, a pausa e o fim. */
    @Test fun x08_jogos() {
        val todos = Jogadores.todos(); val prontos = mapOf("feira" to "OK solta", "tatu" to "Cima começa", "bolo" to "OK solta a camada", "trem" to "Setas viram o trem")
        ins.runOnMainSync { ToolsActivity.open(app, "games") }; leitor.espera(9_000) { leitor.foco() != null }; shot("x08-prateleira", 2_500); key(down, down); shot("x08-prateleira-fim", 1_200)
        for ((id, dica) in prontos) {
            ins.runOnMainSync { ToolsActivity.open(app, id) }; assertTrue("$id abre: ${leitor.textos().take(20)}", leitor.espera(12_000) { leitor.tem(dica) }); shot("x08-$id-comeco", 2_500)
            com.fglauncher.app.ui.games.robot = todos; key(if (id == "tatu") up else ok); shot("x08-$id-1", 7_000); shot("x08-$id-2", 9_000)
            if (leitor.textos().none { it.startsWith("OK ") }) { key(back); assertTrue("$id: Voltar pausa", leitor.espera { leitor.tem("Pausado") }); shot("x08-$id-pausa", 200); key(ok); assertTrue(leitor.espera { !leitor.tem("Pausado") }) }
            shot("x08-$id-3", 14_000)
            // Sem ninguém no controle, a partida acaba: o tatu é alcançado, o trem bate, o bolo e a feira levam uns empurrões.
            com.fglauncher.app.ui.games.robot = null; val fim = { leitor.tem("Recorde") && leitor.textos().any { it.startsWith("OK joga") || it.startsWith("OK faz") } }
            for (n in 1..260) { if (leitor.espera(260, fim)) break; if (id == "bolo" || id == "feira") key(ok, gap = 80) else if (id == "trem") key(up, left, gap = 60) }
            assertTrue("$id acaba: ${leitor.textos().take(20)}", leitor.espera(4_000, fim)); shot("x08-$id-fim", 900); assertTrue("guardou o recorde de $id", com.fglauncher.app.games.GameBook.number(id) > 0)
            Thread.sleep(600); key(ok); assertTrue("$id recomeça", leitor.espera(5_000) { leitor.tem(dica) }); key(back); Thread.sleep(700)
        }
    }

    /** O que é novo, nas línguas de palavras mais compridas e nas de outras letras: nada pode ficar cortado. */
    @Test fun x09_idiomas() {
        for (l in listOf("de-DE", "ru-RU", "fr-FR", "ar", "hi-IN", "ja-JP")) {
            conf { it.copy(language = l) }; home(); open(Place.CENTRAL); shot("x09-$l-painel", 1_300); key(up, ok); shot("x09-$l-arrumar", 700); key(back, back)
            // Em árabe, o leitor de letras procura o nome da rede, em letras latinas, do lado errado: essa tela foi conferida a olho.
            for (t in listOf("", "rounds", "guests", "screen", "feira", "trem").filter { l != "ar" || it != "guests" }) { ins.runOnMainSync { ToolsActivity.open(app, t) }; shot("x09-$l-${t.ifEmpty { "estante" }}", 1_900); key(back); Thread.sleep(400) }
        }
    }

    /** Pôr uma ferramenta na tela inicial, pela própria tela das ferramentas, e abrir por lá. */
    @Test fun x07_ferramentas_em_casa() {
        ins.runOnMainSync { ToolsActivity.open(app) }; assertTrue(leitor.espera(9_000) { leitor.foco() != null }); Thread.sleep(1_500); assertTrue(leitor.espera(9_000) { leitor.focarTitulo("Calculadora") }); Thread.sleep(300); hold(); assertTrue(leitor.espera { leitor.tem("Junto dos aplicativos favoritos") }); shot("x07-menu"); toca("Na tela inicial"); assertTrue("tool:calc" in hub.store.now.favorites)
        conf { it.copy(favorites = it.favorites.take(3) + listOf("tool:weather", "tool:timer", "tool:bolo") + it.favorites.drop(3)) }
        home(); shot("x07-inicio", 3_000); assertTrue(leitor.espera(6_000) { leitor.focarTitulo(TelasTest.apps.first().label) }); assertTrue("na fileira: ${leitor.textos().take(30)}", anda("Calculadora", right, 20)); shot("x07-foco"); hold(); assertTrue("o mesmo menu dos aplicativos: ${leitor.textos().take(20)}", leitor.tem("Mover")); shot("x07-menu-inicio"); key(back); Thread.sleep(400)
        key(ok); assertTrue("abre a ferramenta", leitor.espera(9_000) { !MainActivity.visible }); Thread.sleep(900); shot("x07-aberta"); key(back); assertTrue("Voltar traz a tela inicial", leitor.espera(9_000) { MainActivity.visible }); assertTrue("no mesmo lugar: ${foco()}", leitor.espera { foco().startsWith("Calculadora") })
        conf { it.copy(favorites = listOf("tool:feira", "tool:tatu", "tool:bolo", "tool:trem", "tool:ladrilhos", "tool:tucano", "tool:notes") + it.favorites) }; home(); shot("x07-inicio-jogos", 2_500)
        assertEquals("a grade de fábrica do painel não muda", Config.defaultPanel, hub.store.now.panel); assertTrue(Panel.own.isNotEmpty())
    }
}
