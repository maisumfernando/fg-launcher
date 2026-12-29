package com.fglauncher.app

import android.content.Intent
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.KeyEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.fglauncher.app.core.AmbientKind
import com.fglauncher.app.core.Config
import com.fglauncher.app.core.Http
import com.fglauncher.app.core.I18n
import com.fglauncher.app.football.Moment
import com.fglauncher.app.market.Assets
import com.fglauncher.app.market.Bell
import com.fglauncher.app.market.Rates
import com.fglauncher.app.market.Show
import com.fglauncher.app.market.Source
import com.fglauncher.app.market.Span
import com.fglauncher.app.system.Actions
import com.fglauncher.app.system.Notices
import com.fglauncher.app.system.Overs
import com.fglauncher.app.tools.Drawer
import com.fglauncher.app.ui.scoreShown
import com.fglauncher.app.ui.tools.ToolsActivity
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/** As Cotações, da 1.9, na TV: só com as setas e o OK, com as respostas verdadeiras de um dia guardadas, e no fim com as fontes de verdade. */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class CotacoesTelasTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val app = ins.targetContext.applicationContext
    private val hub get() = Hub.get(app)
    private val repo get() = hub.market
    private val leitor by lazy { Leitor(ins) }
    private val falso by lazy { MercadoFalso(ins.context.assets.open("cotacoes.zip")) }
    private val up = KeyEvent.KEYCODE_DPAD_UP; private val down = KeyEvent.KEYCODE_DPAD_DOWN; private val left = KeyEvent.KEYCODE_DPAD_LEFT; private val right = KeyEvent.KEYCODE_DPAD_RIGHT
    private val ok = KeyEvent.KEYCODE_DPAD_CENTER; private val back = KeyEvent.KEYCODE_BACK
    private val fraca get() = Runtime.getRuntime().availableProcessors() <= 2

    private fun sh(c: String): String = ParcelFileDescriptor.AutoCloseInputStream(ins.getUiAutomation(android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES).executeShellCommand(c)).bufferedReader().readText()
    private val cortadas = ArrayList<String>()
    private fun shot(name: String, wait: Long = 900) { Thread.sleep(wait); sh("timeout 20 screencap -p /data/local/tmp/telas/$name.png"); leitor.cortados().ifEmpty { null }?.let { log("LETRA CORTADA em $name: $it"); cortadas += "$name: $it" }; leitor.encurtados().ifEmpty { null }?.let { log("encurtado em $name: ${it.take(12)}") }; leitor.confere(name) }
    private fun key(vararg k: Int, gap: Long = 280) = k.forEach { sh("input keyevent $it"); Thread.sleep(gap) }
    /** Um dedo que segura de verdade, com o tempo passando: numa TV lenta, o "--longpress" chega como um toque curto. */
    private fun hold() {
        val t = SystemClock.uptimeMillis(); val ui = ins.getUiAutomation(android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        fun manda(action: Int, n: Int) = ui.injectInputEvent(KeyEvent(t, SystemClock.uptimeMillis(), action, ok, n, 0, android.view.KeyCharacterMap.VIRTUAL_KEYBOARD, 0, if (n > 0) KeyEvent.FLAG_LONG_PRESS or KeyEvent.FLAG_FROM_SYSTEM else KeyEvent.FLAG_FROM_SYSTEM, android.view.InputDevice.SOURCE_DPAD), false)
        manda(KeyEvent.ACTION_DOWN, 0); Thread.sleep(550); manda(KeyEvent.ACTION_DOWN, 1); Thread.sleep(450); manda(KeyEvent.ACTION_UP, 0); Thread.sleep(700)
    }
    private fun conf(change: (Config) -> Config) { ins.runOnMainSync { hub.store.edit(change) }; Thread.sleep(250) }
    private fun home() { ins.runOnMainSync { Actions.home(app) }; leitor.espera(12_000) { MainActivity.visible }; Thread.sleep(1_000) }
    private fun log(s: String) = android.util.Log.i("FGTESTE", s)
    // Entre "R$" e o número vai um espaço que não quebra a linha: aqui, ele se lê como o comum.
    private fun textos() = leitor.textos().map { it.replace('\u00A0', ' ') }
    private fun tem(texto: String) = textos().any { texto in it }
    /** O Android 8 ainda põe São Paulo no horário de verão: a hora dele, na tela, é uma a mais, no relógio da TV também. */
    private fun das1616() = tem("16:16") || tem("17:16")
    private fun foco() = leitor.foco()?.texto.orEmpty().replace('\u00A0', ' ')
    private fun main(f: () -> Unit) = ins.runOnMainSync(f)
    private fun abre(id: String = "market") { main { ToolsActivity.open(app, id) }; ate("as cotações abrem com foco", 20_000) { leitor.foco() != null } }
    private fun toca(texto: String) { ate("há \"$texto\"", 9_000) { leitor.focarTitulo(texto) }; Thread.sleep(350); key(ok); Thread.sleep(500) }
    /** O que estava à mostra só é lido depois da espera: antes, a tela ainda está mudando. */
    private fun ate(o_que: String, prazo: Long = 25_000, f: () -> Boolean) { val veio = leitor.espera(prazo) { f() }; if (!veio) shot("falha-" + o_que.filter { it.isLetterOrDigit() || it == ' ' }.trim().replace(' ', '-').take(40)); assertTrue("$o_que; foco em ${foco()}: ${textos().take(70)}; sem resposta guardada: ${falso.falta}", veio) }
    /** O telão não tem botões: o que prova que ele abriu são os preços. */
    private fun telao() { fecha(); main { ToolsActivity.open(app, "market:wall") }; ate("o telão abre com os preços", 40_000) { com.fglauncher.app.remote.Front.now is ToolsActivity && textos().count { "R$" in it } > 3 } }
    /** Volta à tela inicial das Cotações numa aba, sem depender de onde o teste anterior parou. */
    private fun aba(nome: String) { Drawer.put("cotacoes.aba", nome); fecha(); abre() }
    private fun fecha() { main { com.fglauncher.app.remote.Front.now?.takeIf { it is ToolsActivity }?.finish() }; Thread.sleep(700) }

    @Before fun ready() {
        androidx.test.uiautomator.Configurator.getInstance().uiAutomationFlags = android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        sh("mkdir -p /data/local/tmp/telas"); sh("appops set ${app.packageName} SYSTEM_ALERT_WINDOW allow"); java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("America/Sao_Paulo"))
        main { hub.apps.demo(TelasTest.apps, TelasTest.covers, TelasTest.inputs); I18n.load(app, "pt-BR"); Overs.closeAll(); Notices.clear() }
        conf { TelasTest.start.copy(ambient = AmbientKind.LIVING, calmStyle = AmbientKind.LIVING) }
        main { Drawer.open(app); Drawer.clear(); falso.liga(repo) }; runBlocking { repo.forget() }; Drawer.put("cotacoes.moeda", "BRL"); falso.fora = false; falso.troca = { _, s -> s }
    }
    @After fun arruma() { log("sem resposta guardada: ${falso.falta}"); fecha(); main { hub.bells.heard = null; Moment.clock = { System.currentTimeMillis() / 1000 }; Drawer.clear() }; runBlocking { repo.forget() }; assertEquals("a letra do item em foco se lê em toda captura", emptyList<String>(), Leitor.acerto().take(12)); assertEquals("nenhuma letra cortada", emptyList<String>(), cortadas.toList()) }

    /** A lista, a página de um ativo, o gráfico lido com as setas e a volta ao mesmo lugar. */
    @Test fun q01_lista_e_pagina() {
        abre(); ate("os preços chegam") { tem("R$ 272.211") && tem("R$ 656,53") }; assertTrue("começa no primeiro: ${foco()}", foco().startsWith("Bitcoin")); shot("q01-1-lista", 2_000)
        key(down, down); assertTrue("a seta desce: ${foco()}", foco().startsWith("XRP")); ate("e o lado mostra o que está em foco") { tem("R$ 4,2427") }; shot("q01-2-lista-xrp", 2_000)
        key(ok); ate("a página abre no período") { foco() == "1 dia" && tem("Faixa de um ano") }; shot("q01-3-pagina", 2_200); assertTrue("diz de quando é o preço", tem("muda a cada 2 minutos") && (tem("Preço das 16:16") || tem("Preço das 17:16")))
        toca("6 meses"); ate("o período muda") { textos().any { it.startsWith("6 meses: ") } }; toca("Velas"); toca("Médias"); toca("Força"); shot("q01-4-velas", 2_000)
        assertTrue(leitor.focarTitulo("3 meses")); key(down); ate("o gráfico recebe o foco e mostra o último ponto") { tem("abriu") || tem("OK marca este ponto") }; repeat(6) { key(left, gap = 90) }; shot("q01-5-cursor"); key(ok); repeat(9) { key(left, gap = 90) }; ate("mede entre dois pontos") { textos().any { it.startsWith("de ") && " para " in it } }; shot("q01-6-medida")
        key(ok); repeat(30) { if (leitor.foco()?.texto?.startsWith("Faixa") != true) key(right, gap = 60) }; assertTrue("na ponta, a seta vai para os números: ${foco()}", leitor.foco()!!.texto.isNotEmpty()); repeat(16) { if (!foco().startsWith("Quanto balança")) key(down, gap = 200) }; toca("Quanto balança"); ate("explica o número") { tem("A volatilidade") }; shot("q01-7-explica"); key(back)
        key(back); ate("a volta cai no mesmo ativo") { foco().startsWith("XRP") }; for (x in listOf("Ethereum", "Bitcoin", "Minha lista")) { key(up); ate("para cima, $x", 6_000) { foco().startsWith(x) } }; key(back); ate("sai para onde estava") { com.fglauncher.app.remote.Front.now !is ToolsActivity }
    }

    /** Cada aba, com o que ela tem de verdade. */
    @Test fun q02_as_abas() {
        for ((nome, espera) in listOf("COINS" to "BNB", "MONEY" to "Paládio", "RATES" to "CDI", "BONDS" to "Tesouro Selic 2031", "FUNDS" to "Bradesco Ações")) { aba(nome); ate("a aba $nome enche", 40_000) { tem(espera) && leitor.foco() != null }; shot("q02-$nome-1", 2_500); repeat(6) { key(down, gap = 200) }; ate("e anda") { leitor.foco() != null }; shot("q02-$nome-2", 1_500) }
        // Um título e um juro, que têm explicação própria, e um fundo, que só é lido quando se abre.
        fecha(); abre("market:bond:ipca-2035-05-15"); ate("o título", 40_000) { tem("IPCA + 7,38%") && tem("Vencimento") }; shot("q02-titulo", 2_500); fecha(); abre("market:rate:selic"); ate("o juro real aparece", 40_000) { tem("Acima da inflação") }; shot("q02-selic", 2_500)
        aba("FUNDS"); ate("os fundos") { leitor.foco()?.texto?.startsWith("Bradesco") == true }; assertTrue("nada da CVM até aqui", falso.perguntas.none { "cvm.gov.br" in it }); key(ok); ate("a cota chega", 90_000) { tem("Patrimônio") && tem("Cotistas") }; shot("q02-fundo", 2_500)
    }

    @Test fun q03_panorama() {
        aba("VIEW"); ate("os números e o mapa") { tem("Mapa das criptomoedas") && textos().any { it.startsWith("ETH") } && tem("Medo extremo") }; shot("q03-1-alto", 2_500); assertTrue("começa no dólar: ${foco()}", foco().startsWith("Dólar"))
        key(down); shot("q03-2-mapa", 1_200); val pedaco = foco(); log("no mapa: $pedaco"); repeat(3) { key(right) }; shot("q03-3-mapa-foco"); repeat(9) { key(down, gap = 220) }; ate("as altas e as baixas") { tem("O que os bancos esperam") }; shot("q03-4-fim", 1_200); assertTrue("o foco não se perde", leitor.foco() != null)
    }

    @Test fun q04_simular() {
        fun carta(n: Int) { aba("PLAY"); ate("o foco no primeiro cartão") { foco().startsWith("E se eu tivesse investido?") }; Thread.sleep(400); if (n and 1 == 1) key(right); if (n > 1) key(down); val nome = listOf("E se", "Quanto rende", "Comparar", "Telão")[n]; ate("e as setas chegam em $nome") { foco().startsWith(nome) } }
        aba("PLAY"); shot("q04-0-simular", 1_200); carta(0); key(ok); ate("as contas do passado", 60_000) { tem("teriam virado hoje") && tem("Poupança") && tem("linha tracejada") }; shot("q04-1-passado", 2_000); key(down); key(ok); ate("diz quanto sobrou da inflação") { tem("Descontada a inflação") }; shot("q04-2-passado-explica"); key(back)
        carta(1); key(ok); ate("quanto rende", 40_000) { tem("No bolso em") }; shot("q04-3-rende", 1_500); key(down); repeat(12) { key(right, gap = 90) }; ate("o prazo muda a conta") { tem("dez. de 2028") || tem("2028") }; shot("q04-4-rende-24")
        carta(2); key(ok); ate("comparar", 60_000) { leitor.pecas().count { it.texto.endsWith("%") || "%" in it.texto } >= 4 }; shot("q04-5-comparar", 2_500); toca("Pôr mais um"); toca("Poupança"); ate("o quinto entra", 30_000) { textos().any { it.startsWith("Poupança | ") && "%" in it } }; shot("q04-6-comparar-cinco", 2_000)
        carta(3); key(ok); ate("o telão") { tem("R$ 272.211") && tem("OK mostra um por vez") }; shot("q04-7-telao", 1_800); key(ok); ate("um por vez") { tem("R$ 272.210,84") }; shot("q04-8-telao-um", 2_500); key(right); ate("a seta troca") { tem("Ethereum") }; key(ok); key(back); ate("volta") { tem("Telão") }
    }

    /** Um ativo na tela inicial, nos atalhos e no painel, e as Cotações na segunda fileira de fábrica. */
    @Test fun q05_em_casa() {
        conf { it.copy(shortcuts = Config.defaultShortcuts, shortcutsBelow = Config.defaultBelow) }; home(); assertTrue("Cotações nos atalhos de fábrica, na segunda fileira", hub.store.now.shortcutsBelow.last() == "tool:market")
        abre(); ate("os preços") { tem("R$ 272.211") }; hold(); ate("o menu do ativo") { tem("Pôr na tela inicial e nos atalhos") }; shot("q05-1-menu"); toca("Pôr na tela inicial e nos atalhos"); ate("onde pôr") { tem("Na tela inicial") }; toca("Na tela inicial"); toca("Nos atalhos"); shot("q05-2-onde"); assertTrue("tool:market:coin:90" in hub.store.now.favorites && "tool:market:coin:90" in hub.store.now.shortcuts)
        conf { it.copy(favorites = listOf("tool:market:coin:90", "tool:market:fx:USD", "tool:market:metal:XAU", "tool:market:rate:selic", "tool:market") + it.favorites.filter { f -> !f.startsWith("tool:market") }) }; home(); ate("os cartões têm o preço") { textos().any { "R$ 272.211" in it } && textos().any { "13,75%" in it } }; shot("q05-3-inicio", 2_500)
        assertTrue(leitor.focar { "BTC" in it && "272.211" in it }); shot("q05-4-inicio-foco"); key(ok); ate("abre na página dele") { tem("Faixa de um ano") }; key(back); ate("e volta para a tela inicial") { MainActivity.visible }
        home(); assertTrue("o atalho está à mostra: ${textos()}", leitor.espera(9_000) { leitor.focarTitulo("Cotações") || run { key(down, gap = 200); false } }); shot("q05-5-atalhos", 1_200)
        conf { it.copy(shortcuts = listOf("tool:market:coin:90", "tool:market:fx:USD") + it.shortcuts.filter { x -> !x.startsWith("tool:market") }) }; ate("o atalho diz o preço") { textos().any { it == "R$ 5,6786" } }; key(up); shot("q05-7-atalho-com-preco", 1_200)
        conf { it.copy(cardShape = com.fglauncher.app.core.CardShape.CIRCLE) }; home(); shot("q05-6-redondos", 2_000); assertTrue("o ativo removido some sem quebrar nada", run { conf { it.copy(favorites = listOf("tool:market:coin:999999") + it.favorites) }; home(); leitor.foco() != null })
        // Fora do launcher, ninguém pergunta preço.
        sh("am start -a android.settings.SETTINGS"); Thread.sleep(4_000); val n = falso.perguntas.size; main { repo.hurry() }; Thread.sleep(25_000); assertEquals("com outro aplicativo na frente, nenhuma pergunta: ${falso.perguntas.drop(n)}", n, falso.perguntas.size)
    }

    @Test fun q06_avisos_e_carteira() {
        abre("market:coin:90"); ate("a página") { tem("Faixa de um ano") }; toca("Avisar do preço"); ate("as sugestões") { tem("Se subir 5%") }; shot("q06-1-aviso"); toca("Se subir 5%"); assertEquals(1, repo.bells.size); assertTrue(repo.bells[0].above && repo.bells[0].price in 285_000.0..286_000.0); fecha()
        val ouvidos = ArrayList<Bell>(); main { hub.bells.heard = { b, _ -> ouvidos += b } }; runBlocking { hub.bells.check() }; assertEquals("ainda não chegou", 0, ouvidos.size)
        falso.troca = { u, s -> if ("/ticker" in u) s.replace("272210.8378942379", "287000.5") else s }; main { repo.hurry() }; runBlocking { hub.bells.check() }; assertTrue("chegou", leitor.espera(9_000) { ouvidos.isNotEmpty() }); Thread.sleep(1_500); assertEquals("uma vez só", 1, ouvidos.size); assertTrue("e se desliga sozinho", repo.bells.isEmpty())
        // De verdade, por cima de outro aplicativo.
        sh("am start -a android.settings.SETTINGS"); Thread.sleep(3_500); main { hub.bells.heard = null; repo.bells = listOf(Bell("coin:90", 286_000.0, "BRL", true, 7)) }; assertTrue("a vigia faz a faixa surgir por cima dos ajustes da TV", leitor.espera(20_000) { scoreShown() }); shot("q06-2-por-cima", 1_100); assertTrue("some sozinha", leitor.espera(20_000) { !scoreShown() }); assertTrue("e se desliga", repo.bells.isEmpty()); assertEquals("fica na lista de avisos", 1, Notices.all.value.count { it.key.startsWith("cotacoes:") })
        // A carteira: uma quantidade e o preço pago.
        falso.troca = { _, s -> s }; main { repo.hurry(); repo.holds = listOf(com.fglauncher.app.market.Hold("coin:90", 0.05, 300_000.0, "BRL"), com.fglauncher.app.market.Hold("fx:USD", 2_000.0, 5.20, "BRL")) }; home(); aba("MINE"); ate("a soma") { tem("Minha carteira") && tem("R$ 24.9") }; shot("q06-3-carteira", 1_500); key(up); assertTrue("a carteira tem foco: ${foco()}", foco().startsWith("Minha carteira")); key(ok); ate("por dentro") { tem("desde a compra") }; shot("q06-4-carteira-dentro"); toca("Esconder os valores"); assertFalse("nenhum valor à mostra", leitor.pecas().any { "24.9" in it.texto || "13.610" in it.texto }); shot("q06-5-escondida")
    }

    @Test fun q07_sem_internet() {
        falso.fora = true; abre(); ate("sem nada guardado, diz que ninguém respondeu") { tem("Nenhuma fonte respondeu") }; shot("q07-1-nada", 1_500); for (a in listOf("VIEW", "COINS", "BONDS", "PLAY")) { aba(a); Thread.sleep(2_500); assertTrue("$a abre com foco", leitor.foco() != null); shot("q07-2-$a", 300) }
        falso.fora = false; main { repo.hurry() }; aba("MINE"); ate("a internet voltou", 60_000) { tem("R$ 272.211") }; runBlocking { repo.save(true) }; falso.fora = true; Moment.clock = { MercadoFalso.AGORA + 40 * 60 }; main { repo.hurry() }; fecha(); abre(); ate("o preço velho leva a hora dele") { das1616() && tem("Nenhuma fonte respondeu") }; shot("q07-3-parado", 1_500); key(ok); ate("e a página diz que parou") { tem("Parado: ") }; shot("q07-4-pagina-parada", 1_500)
        conf { it.copy(favorites = listOf("tool:market:coin:90", "tool:market:fx:USD") + it.favorites) }; home(); shot("q07-5-inicio-parado", 2_000)
    }

    /** As letras em cada língua: nada cortado, e a leitura da direita para a esquerda. */
    @Test fun q08_idiomas() {
        for (l in listOf("en-US", "de-DE", "ru-RU", "ar", "hi-IN", "ja-JP", "zh-CN", "fr-FR", "tr-TR", "id-ID", "it-IT", "pt-PT", "es-ES")) {
            conf { it.copy(language = l) }; Thread.sleep(2_500); aba("MINE"); leitor.espera(9_000) { textos().any { "272" in it } }; shot("q08-$l-1", 1_800); key(ok); leitor.espera(9_000) { leitor.pecas().count { it.botao } > 12 }; shot("q08-$l-2", 1_800); aba("VIEW"); shot("q08-$l-3", 2_300); if (l == "en-US" || l == "ar") { aba("PLAY"); shot("q08-$l-4", 900); telao(); shot("q08-$l-5", 1_800) }
        }
    }

    /** Os temas: no claro, no Café e no contraste do vidro, com o mesmo desenho. */
    @Test fun q09_temas() { for ((t, d) in listOf("vidro" to com.fglauncher.app.core.LightMode.LIGHT, "cafe" to com.fglauncher.app.core.LightMode.DARK, "grafite" to com.fglauncher.app.core.LightMode.DARK)) { conf { it.copy(theme = t, light = d) }; aba("MINE"); ate("os preços") { tem("R$ 272.211") }; shot("q09-$t-1", 1_800); key(ok); shot("q09-$t-2", 2_200); aba("VIEW"); shot("q09-$t-3", 2_200) } }

    /** O peso: quanto tempo a tela leva para abrir e quantos quadros atrasam ao andar pela lista e pelo gráfico. */
    @Test fun q10_leveza() {
        fun quadros(nome: String, f: () -> Unit) { sh("dumpsys gfxinfo ${app.packageName} reset"); f(); log("LEVEZA $nome: " + sh("dumpsys gfxinfo ${app.packageName}").lines().filter { "Total frames" in it || "Janky frames:" in it || "50th" in it || "90th" in it }.joinToString("; ") { it.trim() }) }
        // O futebol, que já existia, serve de medida: a tela nova não pode pesar mais do que ele.
        abre("football"); Thread.sleep(5_000); quadros("futebol, para comparar") { repeat(24) { key(if (it < 12) down else up, gap = 130) } }; fecha()
        abre(); ate("os preços", 60_000) { tem("R$ 272.211") }; Thread.sleep(3_000); quadros("lista") { repeat(24) { key(if (it < 12) down else up, gap = 130) } }
        aba("COINS"); ate("as cem maiores", 60_000) { tem("BNB") }; Thread.sleep(3_000); quadros("cem moedas") { repeat(40) { key(down, gap = 110) } }; aba("VIEW"); Thread.sleep(6_000); quadros("panorama") { repeat(10) { key(down, gap = 200) }; repeat(10) { key(up, gap = 200) } }
        fecha(); abre("market:coin:90"); ate("a página", 60_000) { tem("Faixa de um ano") }; toca("1 ano"); Thread.sleep(3_000); key(down); quadros("cursor no gráfico") { repeat(40) { key(left, gap = 70) } }
        // Parada, a tela não pode gastar nada: nenhum relógio nem animação esquecidos.
        val c0 = android.os.Process.getElapsedCpuTime(); Thread.sleep(8_000); log("LEVEZA página parada por 8 s: ${android.os.Process.getElapsedCpuTime() - c0} ms de processador"); telao(); Thread.sleep(4_000); val c1 = android.os.Process.getElapsedCpuTime(); Thread.sleep(8_000); log("LEVEZA telão parado por 8 s: ${android.os.Process.getElapsedCpuTime() - c1} ms de processador")
    }

    /** O relógio e a internet desta TV, no lugar das respostas guardadas. */
    private fun deVerdade() = main { Moment.clock = { System.currentTimeMillis() / 1000 }; repo.web = { Http.text(it) }; repo.start = { u, n -> Http.text(u, mapOf("Range" to "bytes=0-$n")) }; repo.stream = { u, f -> Http.pour(u, f) }; repo.breath = { if (it == Source.COINLORE) 1_100 else 250 } }

    /**
     * Uns cinco minutos com a tela aberta e ninguém mexendo nela: a hora do preço avança sozinha. Depois a fonte se cala, e a mesma tela, sem
     * ser reaberta, passa a dizer que o preço parou; quando ela volta, o preço também volta.
     */
    @Test fun q12_ao_vivo() {
        deVerdade(); abre(); ate("o primeiro preço de verdade", 90_000) { repo.quotes["coin:90"] != null && tem("Preço das ") }; shot("q12-1-primeiro", 500)
        fun hora(at: Long) = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.ROOT).format(java.util.Date(at * 1000))
        val vistos = LinkedHashSet<Long>(); var pior = 0L; val fim = android.os.SystemClock.elapsedRealtime() + 330_000
        while (android.os.SystemClock.elapsedRealtime() < fim) {
            val q = repo.quotes["coin:90"]!!; pior = maxOf(pior, Moment.now() - q.at)
            if (vistos.add(q.at)) { val h = Show.stamp(q, true, Moment.now()); ate("a tela acompanha: $h", 6_000) { tem("Preço das $h") }; log("AO VIVO relógio ${hora(Moment.now())}, preço das ${hora(q.at)}, ${q.price} ${q.unit}; na tela: ${textos().first { "Preço das" in it }}") }
            Thread.sleep(2_000)
        }
        log("AO VIVO ${vistos.size} preços em cinco minutos e meio; no pior momento, o da tela tinha $pior s"); shot("q12-2-depois", 300)
        assertTrue("a hora do preço avança sozinha: ${vistos.map(::hora)}", vistos.size >= 3); assertTrue("e nunca fica longe do relógio: $pior s", pior < 240)
        // As fotos que o Fernando vê saem daqui: nelas, a hora do preço e a do canto são do mesmo dia.
        aba("VIEW"); ate("o panorama", 60_000) { tem("Mapa das criptomoedas") }; shot("q12-6-panorama", 6_000); fecha(); abre("market:coin:58"); ate("a página", 60_000) { tem("Faixa de um ano") }; toca("6 meses"); ate("o período muda", 60_000) { textos().any { it.startsWith("6 meses: ") } }; toca("Velas"); toca("Médias"); toca("Força"); shot("q12-7-velas", 2_000); telao(); shot("q12-8-telao", 6_000); aba("MINE"); ate("de volta à lista") { tem("Preço das ") }
        val antes = repo.quotes["coin:90"]!!.at; main { repo.web = { throw java.io.IOException("sem internet") }; Moment.clock = { System.currentTimeMillis() / 1000 + 20 * 60 } }
        ate("com a tela aberta, o preço velho diz que parou", 75_000) { tem("Parado: preço das") }; shot("q12-3-parado", 300)
        deVerdade(); ate("o aviso some quando a fonte volta", 60_000) { !tem("Parado: ") }; ate("e o próximo preço da fonte chega sozinho", 240_000) { repo.quotes["coin:90"]!!.at > antes }; shot("q12-4-de-volta", 300); fecha()
        // O mesmo num cartão da tela inicial.
        conf { it.copy(favorites = listOf("tool:market:coin:90", "tool:market:fx:USD", "tool:market:metal:XAU", "tool:market:rate:selic", "tool:market") + it.favorites) }; home(); ate("o cartão com o preço e a variação", 60_000) { textos().any { it.startsWith("R$ ") } && textos().any { Show.change(Assets.of("coin:90")!!, repo.quotes["coin:90"]!!)!! in it } }; shot("q12-9-inicio", 5_000)
        main { repo.web = { throw java.io.IOException("sem internet") }; Moment.clock = { System.currentTimeMillis() / 1000 + 20 * 60 } }; val muda = Show.change(Assets.of("coin:90")!!, repo.quotes["coin:90"]!!)!!; ate("o cartão deixa de dizer $muda", 90_000) { textos().none { muda in it } }; shot("q12-5-cartao-parado", 300)
        assertTrue("e o do dólar, que muda uma vez por dia, continua inteiro: ${textos()}", textos().any { Show.change(Assets.of("fx:USD")!!, repo.quotes["fx:USD"]!!)!! in it })
        // De volta: assim que há internet, o cartão também volta, sem ninguém apertar nada.
        deVerdade(); ate("e o cartão volta", 240_000) { !repo.stale(Assets.of("coin:90")!!, repo.quotes["coin:90"]!!) && textos().any { Show.change(Assets.of("coin:90")!!, repo.quotes["coin:90"]!!)!! in it } }
    }

    /** As fontes de verdade, agora, desta TV. Uma que mudou de jeito aparece aqui; uma que recusa os computadores do GitHub só é anotada. */
    @Test fun q11_fontes_de_verdade() {
        deVerdade()
        val todos = Assets.coins.take(6) + Assets.monies.filter { it.code != "BRL" } + Assets.metals + Assets.rates; runBlocking { repo.refresh(todos.map { it.key } + "bond:x", true); repo.picture(); repo.lines(todos.map { it.key }) }
        val sem = todos.filter { repo.quotes[it.key] == null }.map { it.key }; log("FONTES sem preço: $sem; não responderam: ${repo.lost.keys.toList()}; ${repo.top.size} maiores, ${repo.bonds.size} títulos, humor ${repo.mood}, ${repo.guesses.size} do Focus"); for (a in todos) repo.quotes[a.key]?.let { q -> log("FONTES ${a.key}: ${q.price} ${q.unit}, ${q.move}, ${java.time.Instant.ofEpochSecond(q.at)}${if (q.day) " (dia)" else ""}, parado ${repo.stale(a, q)}") }
        assertNotNull("a CoinLore responde", repo.quotes["coin:90"]); assertTrue("o Tesouro responde, também num Android que não traz a autoridade do certificado dele: ${repo.bonds.size}", repo.bonds.size > 40); assertTrue("os bancos centrais respondem", sem.none { it.startsWith("fx:") || it.startsWith("metal:") } || repo.lost.containsKey(Source.FRANKFURTER)); assertTrue("nenhum preço com mais de um dia nas criptomoedas", Moment.now() - repo.quotes["coin:90"]!!.at < 1_800)
        runBlocking { for (k in listOf("coin:90", "fx:USD", "metal:XAU", "rate:selic")) { val a = Assets.of(k)!!; for (s in repo.spans(a)) { val h = repo.history(a, s); log("FONTES história $k ${s.name}: ${h?.bars?.size} pontos, ${h?.unit}") } } }; Rates.all.size
        abre(); shot("q11-1-de-verdade", 6_000); aba("VIEW"); shot("q11-2-de-verdade", 5_000); if (!fraca) assertTrue("a tela enche", tem("Mapa das criptomoedas")); Span.entries.size
    }
}
