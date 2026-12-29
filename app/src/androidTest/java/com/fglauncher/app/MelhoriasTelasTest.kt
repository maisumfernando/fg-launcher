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
    /** Um dedo que segura de verdade, com o tempo passando. O "--longpress" do Android 8 manda apertar, repetir e soltar no mesmo instante, e uma TV lenta recebe isso como um toque curto. */
    private fun hold() {
        val t = android.os.SystemClock.uptimeMillis(); val ui = ins.getUiAutomation(android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        fun manda(action: Int, n: Int) = ui.injectInputEvent(KeyEvent(t, android.os.SystemClock.uptimeMillis(), action, ok, n, 0, android.view.KeyCharacterMap.VIRTUAL_KEYBOARD, 0, if (n > 0) KeyEvent.FLAG_LONG_PRESS or KeyEvent.FLAG_FROM_SYSTEM else KeyEvent.FLAG_FROM_SYSTEM, android.view.InputDevice.SOURCE_DPAD), false)
        manda(KeyEvent.ACTION_DOWN, 0); Thread.sleep(550); manda(KeyEvent.ACTION_DOWN, 1); Thread.sleep(450); manda(KeyEvent.ACTION_UP, 0); Thread.sleep(700)
    }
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
        val erros = ArrayList<String>()
        // Toda fileira de botões da parte de cima, na ordem em que aparece na tela.
        fun linhas() = leitor.pecas().filter { it.botao && it.caixa.height < 130 && it.caixa.top > 60 }.groupBy { Math.round(it.caixa.center.y / 12f) }.toSortedMap().values.filter { it.size >= 2 }.map { l -> l.sortedBy { it.caixa.left } }
        // Cada aba tem as suas fileiras: numa, os acervos e os temas; em outra, o botão Ver agora acima da lista.
        for (aba in listOf("Fotografia", "Vídeo aéreo")) {
            assertTrue(leitor.focarTitulo(aba)); Thread.sleep(1_500)
            val all = linhas(); assertTrue("fileiras de cima para baixo em $aba: ${all.size}", all.size >= if (aba == "Fotografia") 3 else 2); log("linhas em $aba: " + all.joinToString(" / ") { l -> l.joinToString(",") { it.texto.take(14) } })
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

    // ---- Os atalhos em duas fileiras, da 1.6 ----

    @Test fun x11_atalhos_em_duas_fileiras() {
        conf { it.copy(shortcuts = Config.defaultShortcuts, shortcutsBelow = Config.defaultBelow) }; home()
        val cima = Actions.info(hub, Config.defaultShortcuts.first()).title; val baixo = Actions.info(hub, Config.defaultBelow.first()).title
        for (i in 1..7) { if (foco().startsWith(cima)) break; key(down) }; assertTrue("o foco entra pela primeira: ${foco()}", foco().startsWith(cima)); shot("x11-de-fabrica"); val y = leitor.foco()!!.caixa.center.y
        key(down); assertTrue("e a segunda fica logo abaixo: ${foco()}", foco().startsWith(baixo)); assertTrue(leitor.foco()!!.caixa.center.y > y || leitor.foco()!!.caixa.center.y > 300); shot("x11-segunda", 500)
        assertFalse("a busca não está mais nos atalhos", leitor.pecas().any { it.botao && it.texto == Actions.info(hub, "search").title && it.caixa.top > 300 })
        // Passar de uma para a outra, pelo menu.
        hold(); assertTrue("menu: ${leitor.textos().take(30)}", leitor.tem("Passar para a fileira de cima")); shot("x11-menu"); toca("Passar para a fileira de cima"); Thread.sleep(600)
        assertEquals("subiu", Config.defaultBelow.first(), hub.store.now.shortcuts.last()); assertFalse(Config.defaultBelow.first() in hub.store.now.shortcutsBelow); assertTrue("o foco vai com ele: ${foco()}", leitor.espera { foco().startsWith(baixo) }); shot("x11-passou", 700); assertTrue("e continua nele: ${foco()}", foco().startsWith(baixo))
        // Mover anda só na fileira dele.
        val antes = hub.store.now.shortcutsBelow; assertTrue(leitor.focarTitulo(Actions.info(hub, antes.first()).title)); Thread.sleep(300); hold(); toca("Mover"); key(right, right, ok); assertEquals("andou duas casas", antes.first(), hub.store.now.shortcutsBelow[2])
        // Voltar ao arranjo de fábrica, perguntando antes.
        hold(); toca("Atalhos de fábrica"); assertTrue(leitor.espera { leitor.tem("Voltar aos atalhos de fábrica?") }); shot("x11-pergunta"); toca("Voltar aos de fábrica"); Thread.sleep(500); assertEquals(Config.defaultShortcuts, hub.store.now.shortcuts); assertEquals(Config.defaultBelow, hub.store.now.shortcutsBelow)
        // Sem a de cima, a de baixo ocupa o lugar dela, com o mesmo título.
        conf { it.copy(shortcuts = emptyList()) }; home(); for (i in 1..7) { if (foco().startsWith(baixo)) break; key(down) }; assertTrue("só a segunda: ${foco()}", foco().startsWith(baixo)); shot("x11-so-uma")
        // Nos ajustes, uma lista para cada fileira.
        conf { it.copy(shortcuts = listOf("tools"), shortcutsBelow = listOf("sleep")) }; open(Place.SETTINGS); toca("Controle e botões"); Thread.sleep(500); assertTrue(leitor.espera { leitor.focarTitulo("Mais atalhos") }); shot("x11-ajustes"); key(back, back)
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

    /** Começar do zero, nos sete jogos: na pausa e ao abrir uma partida guardada. O recorde só some para quem pede. */
    @Test fun x10_recomecar() {
        val book = com.fglauncher.app.games.GameBook; ins.runOnMainSync { book.open(app); for (g in listOf("feira", "tatu", "bolo", "trem", "tucano", "2048", "ladrilhos")) book.put(g, 0); for (g in listOf("feira", "2048", "ladrilhos")) book.put("$g-partida", ""); book.put("pequis", 7) }
        val anew = "Começar outra partida"; val prontos = mapOf("feira" to "OK solta", "tatu" to "Cima começa", "bolo" to "OK solta a camada", "trem" to "Setas viram o trem", "tucano" to "OK bate as asas")
        fun abre(id: String) { ins.runOnMainSync { ToolsActivity.open(app, id) }; Thread.sleep(1_200) }
        fun ponto(id: String) { ins.runOnMainSync { book.put(id, 3) } }
        for ((id, dica) in prontos) {
            abre(id); assertTrue("$id abre direto: ${leitor.textos().take(20)}", leitor.espera(12_000) { leitor.tem(dica) }); assertFalse("sem partida guardada, não pergunta", leitor.tem(anew)); ponto(id)
            com.fglauncher.app.ui.games.robot = Jogadores.todos(); com.fglauncher.app.ui.games.pilot = { f -> val g = f.gates.firstOrNull { it.x > 235f }; f.y > (if (g == null) 250f else (g.top + g.foot) / 2 + 26f) && f.speedY > -60f }
            key(if (id == "tatu") up else ok); Thread.sleep(5_000)
            key(back); assertTrue("$id: Voltar pausa: ${leitor.textos().take(20)}", leitor.espera { leitor.tem("Pausado") }); com.fglauncher.app.ui.games.robot = null; com.fglauncher.app.ui.games.pilot = null
            assertTrue("a pausa oferece outra partida", leitor.tem(anew)); shot("x10-$id-pausa", 300); key(down); shot("x10-$id-outra", 300); key(ok)
            assertTrue("$id volta ao começo: ${leitor.textos().take(20)}", leitor.espera(6_000) { leitor.tem(dica) && !leitor.tem("Pausado") }); assertTrue("o recorde de $id fica: ${book.number(id)}", book.number(id) >= 3); shot("x10-$id-zero", 500)
            key(back); Thread.sleep(900)
        }
        // A feira guardada: quem abre escolhe. Continuar mantém o caixote; a outra opção o esvazia.
        abre("feira"); leitor.espera(9_000) { leitor.tem("OK solta") }; com.fglauncher.app.ui.games.robot = Jogadores.todos(); key(ok); Thread.sleep(8_000); key(back); leitor.espera { leitor.tem("Pausado") }; com.fglauncher.app.ui.games.robot = null; key(back); Thread.sleep(1_200)
        val cesto = book.text("feira-partida"); log("feira guardada: $cesto"); assertTrue("a partida foi guardada", cesto.count { it == ';' } > 2); val marca = book.number("feira")
        abre("feira"); assertTrue("pergunta ao abrir: ${leitor.textos().take(20)}", leitor.espera(9_000) { leitor.tem(anew) && leitor.tem("Há uma partida guardada") }); shot("x10-feira-guardada", 900); key(ok); assertTrue("continua", leitor.espera { !leitor.tem(anew) }); shot("x10-feira-continua", 1_200)
        key(back); leitor.espera { leitor.tem("Pausado") }; key(back); Thread.sleep(1_200); assertTrue("o caixote continua cheio", book.text("feira-partida").count { it == ';' } > 2)
        abre("feira"); leitor.espera(9_000) { leitor.tem(anew) }; Thread.sleep(500); key(down, ok); assertTrue("caixote vazio: ${leitor.textos().take(20)}", leitor.espera(6_000) { leitor.tem("OK solta") && !leitor.tem(anew) }); shot("x10-feira-vazia", 900); assertEquals("", book.text("feira-partida")); assertTrue("o recorde fica", book.number("feira") >= marca)
        key(back); Thread.sleep(1_000); abre("feira"); assertTrue(leitor.espera(9_000) { leitor.tem("OK solta") }); assertFalse("vazio, abre direto", leitor.tem(anew)); key(back); Thread.sleep(900)
        // Os dois de tabuleiro perguntam do mesmo jeito.
        ins.runOnMainSync { book.put("2048", 5_000); book.put("ladrilhos", 900); book.put("2048-partida", "900;2,4,8,16,0,0,0,0,8,16,0,0,0,0,0,0"); book.put("ladrilhos-partida", "120,5,1,1;1111111022334400220303041111000100000000003300000044000000550000;0.0.1,3.0.2,5.0.4") }
        for (id in listOf("2048", "ladrilhos")) {
            abre(id); assertTrue("$id pergunta: ${leitor.textos().take(20)}", leitor.espera(9_000) { leitor.tem(anew) }); shot("x10-$id-guardada", 900); val antes = book.text("$id-partida"); key(ok); assertTrue(leitor.espera { !leitor.tem(anew) }); assertEquals("continuar não mexe em nada", antes, book.text("$id-partida")); key(back); Thread.sleep(900)
            abre(id); leitor.espera(9_000) { leitor.tem(anew) }; Thread.sleep(500); key(down, ok); assertTrue(leitor.espera { !leitor.tem(anew) }); Thread.sleep(500); shot("x10-$id-zero", 700); assertTrue("$id do zero: ${book.text("$id-partida")}", book.text("$id-partida").startsWith("0")); key(back); Thread.sleep(900)
            abre(id); Thread.sleep(1_500); assertFalse("$id novo abre direto", leitor.tem(anew)); key(back); Thread.sleep(900)
        }
        assertEquals(5_000, book.number("2048")); assertEquals(900, book.number("ladrilhos"))
        // Zerar os recordes: pergunta, e só mexe neles.
        ins.runOnMainSync { book.put("feira-partida", cesto) }; abre("games"); assertTrue(leitor.espera(9_000) { leitor.focarTitulo("Zerar os recordes") || leitor.textos().any { it.startsWith("Seu recorde") } }); if (!leitor.focarTitulo("Zerar os recordes")) { key(down, down, right, right, right) }; assertTrue("a opção na estante: ${leitor.textos().takeLast(20)}", leitor.focarTitulo("Zerar os recordes")); shot("x10-estante", 900)
        key(ok); assertTrue(leitor.espera { leitor.tem("voltam a zero") }); shot("x10-zerar-pergunta", 600); key(ok); Thread.sleep(500); assertEquals("cancelar vem escolhido", 5_000, book.number("2048"))
        key(ok); leitor.espera { leitor.tem("voltam a zero") }; Thread.sleep(400); key(right, ok); Thread.sleep(700); for (g in prontos.keys + listOf("2048", "ladrilhos")) assertEquals("recorde de $g", 0, book.number(g))
        assertEquals("a partida guardada fica", cesto, book.text("feira-partida")); assertEquals("os pequis ficam", 7, book.number("pequis")); assertTrue("o foco continua na estante: ${leitor.foco()}", leitor.foco() != null); shot("x10-estante-zerada", 900); key(back)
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

    // ---- A capa que a pessoa escolhe ----

    private fun foto(nome: String, cor: Int, w: Int = 3000, h: Int = 2000) = java.io.File(hub.photos.mine, nome).also { f ->
        val b = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.RGB_565); b.eraseColor(cor); f.outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it) }; b.recycle()
    }
    private fun perto(a: Int, b: Int) = listOf(16, 8, 0).all { abs((a shr it and 255) - (b shr it and 255)) < 40 }
    private fun pontos(cor: Int) = leitor.imagem()!!.first.count { perto(it, cor) }
    /** O launcher que acaba de abrir, sem nada na memória: só o que está gravado. */
    private fun aberto(pkg: String): Int? = kotlinx.coroutines.runBlocking {
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO)
        com.fglauncher.app.data.AppsRepo(app, com.fglauncher.app.core.Store(app, scope), scope).art(pkg)?.banner?.copy(android.graphics.Bitmap.Config.ARGB_8888, false)?.let { it.getPixel(it.width / 2, it.height / 2) }
    }

    /** Relatado na 1.6: "até dá para adicionar, mas depois, quando reinicia, ele sai". A capa fica com a foto apagada, com outra do mesmo nome e nos três formatos. */
    @Test fun x12_trocar_a_capa() {
        val pkg = "com.fglauncher.app.test"; val verde = 0xFF00E000.toInt(); val rosa = 0xFFFF00C8.toInt(); val capas = java.io.File(app.filesDir, "capas")
        hub.photos.mine.listFiles().orEmpty().forEach { it.delete() }; capas.deleteRecursively()
        ins.runOnMainSync { hub.apps.demo(listOf(com.fglauncher.app.data.AppEntry(pkg, "Minha Música", com.fglauncher.app.data.AppKind.MUSIC, true, false, 1)) + TelasTest.apps, TelasTest.covers, TelasTest.inputs) }
        conf { it.copy(favorites = listOf(pkg) + TelasTest.apps.take(3).map { a -> a.pkg }, covers = emptyMap()) }; home()
        val nome = hub.apps.labelOf(pkg); fun menu() { leitor.espera(6_000) { leitor.focarTitulo(nome) }; Thread.sleep(300); hold(); toca("Trocar a capa") }
        val um = foto("image.jpg", verde); menu(); shot("x12-lista"); toca("image")
        assertTrue("a capa aparece", leitor.espera(8_000) { pontos(verde) > 4_000 }); shot("x12-larga")
        val copia = java.io.File(hub.store.now.covers.getValue(pkg)); log("a cópia: ${copia.name}, ${copia.length()} bytes, de ${um.length()}"); assertEquals("a cópia é do launcher", capas, copia.parentFile); assertTrue("e pequena", copia.length() in 1..200_000)
        menu(); assertTrue("a lista sabe qual está em uso: ${foco()}", foco().startsWith("image")); key(back); Thread.sleep(500)
        // O caminho do relato: a foto sai da TV, ou outra chega com o mesmo nome, e o launcher abre de novo.
        um.delete(); assertTrue("sem a foto, a capa fica", perto(aberto(pkg)!!, verde))
        val dois = foto("image.jpg", rosa); assertTrue("outra foto com o mesmo nome não a troca", perto(aberto(pkg)!!, verde))
        for (forma in listOf(com.fglauncher.app.core.CardShape.SQUARE, com.fglauncher.app.core.CardShape.CIRCLE)) { conf { it.copy(cardShape = forma) }; assertTrue("e vale no formato $forma", leitor.espera(6_000) { pontos(verde) > 4_000 }); shot("x12-$forma") }
        conf { it.copy(cardShape = com.fglauncher.app.core.CardShape.BANNER) }; Thread.sleep(800)
        menu(); toca("image"); assertTrue("a nova entra quando a pessoa a escolhe", leitor.espera(8_000) { pontos(rosa) > 4_000 && pontos(verde) < 200 })
        // Um arquivo que não é imagem não muda nada; e, sem foto nenhuma na TV, ainda se volta à original.
        val ruim = java.io.File(hub.photos.mine, "ruim.jpg").apply { writeText("isto não é uma imagem") }; assertFalse("não abriu", kotlinx.coroutines.runBlocking { hub.apps.covers.wear(pkg, ruim) }); assertTrue("e a capa continua", perto(aberto(pkg)!!, rosa))
        ruim.delete(); dois.delete(); menu(); toca("Capa original"); assertTrue("volta à original", leitor.espera(6_000) { pontos(rosa) < 200 }); assertFalse("e o ajuste sai", pkg in hub.store.now.covers); shot("x12-original")
        // Quem vem da 1.6 tem só o caminho da foto: com ela na TV, ganha a cópia; sem ela, fica a original.
        val velha = foto("ferias.jpg", verde); conf { it.copy(covers = mapOf(pkg to velha.path, "app.que.saiu" to "/data/nada.jpg")) }; kotlinx.coroutines.runBlocking { hub.apps.covers.settle() }
        assertEquals("só a que ainda tem foto", setOf(pkg), hub.store.now.covers.keys); assertEquals("ganhou a cópia", capas.path, java.io.File(hub.store.now.covers.getValue(pkg)).parent); velha.delete(); hub.store.flush(); assertTrue("e ela fica", perto(aberto(pkg)!!, verde))
        conf { it.copy(covers = emptyMap()) }
    }

    /** Numa TV lenta, os aplicativos chegam depois da tela, e uma ferramenta favorita já estava lá: o foco vai para o primeiro, até alguém mexer no controle. */
    @Test fun x13_a_lista_chega_depois() {
        val pkg = "com.fglauncher.app.test"; fun chega(vararg mais: com.fglauncher.app.data.AppEntry) = ins.runOnMainSync { hub.apps.demo(mais.toList(), TelasTest.covers, TelasTest.inputs) }
        val musica = com.fglauncher.app.data.AppEntry(pkg, "Minha Música", com.fglauncher.app.data.AppKind.MUSIC, true, false, 1)
        home(); ins.runOnMainSync { MainActivity.current?.finish() }; Thread.sleep(1_500)
        chega(); conf { it.copy(favorites = listOf(pkg, Config.TOOL + "calc", TelasTest.apps[0].pkg)) }; home()
        assertTrue("só a ferramenta, e já em foco: ${foco()}", leitor.espera(8_000) { foco().startsWith("Calculadora") }); shot("x13-antes")
        chega(musica); assertTrue("o primeiro chegou, e o foco foi para ele: ${foco()}", leitor.espera(6_000) { foco().startsWith("Minha Música") }); shot("x13-depois")
        key(right); assertTrue("andou: ${foco()}", leitor.espera(4_000) { foco().startsWith("Calculadora") })
        chega(); Thread.sleep(700); chega(musica); Thread.sleep(1_200); assertTrue("depois de alguém mexer, o foco fica onde está: ${foco()}", foco().startsWith("Calculadora"))
    }

    // ---- As telas de imagem e de som da TV ----

    private fun fabricante(modo: Int) { sh("am start -W -n com.fglauncher.app.test/com.fglauncher.app.OutroJogo --ei fabricante $modo"); Thread.sleep(1_500) }
    /** A tela que está na frente, pelo nome da classe. */
    private fun ativa(): String = Regex("ResumedActivity[=:].*? ([\\w.]+)/([\\w.$]+)").find(sh("dumpsys activity activities"))?.let { it.groupValues[1] + "/" + it.groupValues[2].substringAfterLast('.') }.orEmpty()
    private fun ate(what: String, ms: Long = 9_000, ok: () -> Boolean) { val t0 = android.os.SystemClock.uptimeMillis(); while (!ok()) { assertTrue("$what (na frente: ${ativa()}, textos ${leitor.textos().take(12)})", android.os.SystemClock.uptimeMillis() - t0 < ms); Thread.sleep(120) }; log("$what: ${android.os.SystemClock.uptimeMillis() - t0} ms") }
    private fun volta() { key(back); ate("voltou ao launcher") { "com.fglauncher.app/" in ativa() }; Thread.sleep(700) }

    /** Na TCL do Fernando, nada abria: as telas dela se fecham sozinhas quando chamadas sem a ação que têm no manifesto. */
    @Test fun x14_imagem_e_som_do_fabricante() {
        val som = com.fglauncher.app.system.Original.Menu.SOUND; val imagem = com.fglauncher.app.system.Original.Menu.PICTURE; val o = com.fglauncher.app.system.Original
        fabricante(1); home(); conf { it.copy(screens = mapOf("som" to "com.fglauncher.app.test/com.fglauncher.app.fabricante.SoundEffectActivity")) }
        val portas = o.doors(hub, som); log("portas de som: " + portas.map { "${it.label} ${it.at.className} ${it.calls}" } + " | de imagem: " + o.doors(hub, imagem).map { "${it.label} ${it.calls}" })
        assertEquals("a ação vem do manifesto", listOf("com.tcl.teste.VER_SOM"), portas.first { it.at.className.endsWith(".SoundActivity") }.calls)
        // Pelo botão, pelo controle e pelo painel: as duas abrem, com o assistente e sem ele.
        for (ligado in listOf(true, false)) {
            sh(if (ligado) "settings put secure enabled_accessibility_services com.fglauncher.app/com.fglauncher.app.system.HelperService" else "settings delete secure enabled_accessibility_services"); sh("settings put secure accessibility_enabled ${if (ligado) 1 else 0}"); ate("assistente ligado: $ligado", 25_000) { (HelperService.instance != null) == ligado }; Thread.sleep(1_500); log("assistente: ${HelperService.instance != null}"); home()
            for ((acao, tela) in listOf("tvpicture" to "PictureActivity", "tvsound" to "SoundActivity", "tvsound" to "SoundActivity")) { ins.runOnMainSync { Actions.run(hub, acao) }; ate("$acao abre a tela do fabricante", 15_000) { ativa() == "com.fglauncher.app.test/$tela" }; Thread.sleep(1_800); assertTrue("e ela fica: ${ativa()}", ativa().endsWith("/$tela")); volta() }
        }
        log("guardado: ${hub.store.now.screens}")
        // Nos ajustes, com o controle.
        com.fglauncher.app.ui.settings.openAt.value = "imagem"; open(Place.SETTINGS); Thread.sleep(900); key(right); toca("Ajustes originais de imagem"); ate("imagem, nos ajustes", 12_000) { ativa().endsWith("/PictureActivity") }; shot("x14-imagem", 1_200); volta(); toca("Ajustes originais de som"); ate("som, nos ajustes", 12_000) { ativa().endsWith("/SoundActivity") }; volta()
        // A lista: marcar abre e guarda; marcar de novo desmarca; a que não abre nada não fica marcada, e avisa.
        toca("Abriu a tela de som errada?"); assertTrue(leitor.espera { leitor.tem("Automático") }); shot("x14-lista"); toca("Som do fabricante"); ate("a escolhida abre", 12_000) { ativa().endsWith("/SoundActivity") }; Thread.sleep(1_500); volta()
        fun ensinada(): String = hub.store.now.screens["som"].orEmpty()
        assertTrue("e fica guardada: ${ensinada()}", ensinada().contains(".SoundActivity|")); shot("x14-marcada"); toca("Som do fabricante"); Thread.sleep(900); assertEquals("apertar de novo desmarca", "", ensinada()); assertTrue("sem sair do launcher: ${ativa()}", "com.fglauncher.app/" in ativa()); shot("x14-desmarcada")
        toca("Efeitos do fabricante"); assertTrue("avisa que ela não abre: ${leitor.textos().take(30)}", leitor.espera(20_000) { leitor.tem("não abre nesta TV") }); assertEquals("e não a guarda", "", ensinada()); shot("x14-nao-abre", 200); key(back); Thread.sleep(700)
        // Nenhuma do fabricante abre: entra a do Android, e nunca um clique que não dá em nada.
        fabricante(2); home(); conf { it.copy(screens = emptyMap()) }; ins.runOnMainSync { Actions.run(hub, "tvsound") }; ate("sem nenhuma, a do Android", 45_000) { ativa().let { "settings" in it && "fabricante" !in it } }; shot("x14-android", 1_500); volta()
        // Na terceira vez, já não se espera por quem recusou as duas primeiras.
        ins.runOnMainSync { Actions.run(hub, "tvsound") }; ate("de novo, a do Android", 45_000) { ativa().let { "settings" in it && "fabricante" !in it } }; Thread.sleep(1_500); volta()
        ins.runOnMainSync { Actions.run(hub, "tvsound") }; ate("e depois, na hora", 4_000) { ativa().let { "settings" in it && "fabricante" !in it } }; Thread.sleep(1_500); volta(); fabricante(0)
    }
}
