package com.fglauncher.app

import android.content.Intent
import android.os.ParcelFileDescriptor
import android.view.KeyEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.fglauncher.app.core.AmbientKind
import com.fglauncher.app.core.Config
import com.fglauncher.app.core.Http
import com.fglauncher.app.core.I18n
import com.fglauncher.app.football.Alert
import com.fglauncher.app.football.Badges
import com.fglauncher.app.football.Club
import com.fglauncher.app.football.Cups
import com.fglauncher.app.football.Diff
import com.fglauncher.app.football.FootballRepo
import com.fglauncher.app.football.Game
import com.fglauncher.app.football.Latin
import com.fglauncher.app.football.Moment
import com.fglauncher.app.football.Season
import com.fglauncher.app.football.Team
import com.fglauncher.app.system.Actions
import com.fglauncher.app.system.Notices
import com.fglauncher.app.system.Overs
import com.fglauncher.app.tools.Drawer
import com.fglauncher.app.ui.scoreShown
import com.fglauncher.app.ui.showScore
import com.fglauncher.app.ui.tools.ToolsActivity
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/** O futebol da 1.6, com a Wikipédia de verdade: as tabelas, o time do coração, os avisos e o que acontece sem internet. */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class FutebolTelasTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val app = ins.targetContext.applicationContext
    private val hub get() = Hub.get(app)
    private val repo get() = hub.football
    private val leitor by lazy { Leitor(ins) }
    private val up = KeyEvent.KEYCODE_DPAD_UP; private val down = KeyEvent.KEYCODE_DPAD_DOWN; private val left = KeyEvent.KEYCODE_DPAD_LEFT; private val right = KeyEvent.KEYCODE_DPAD_RIGHT
    private val ok = KeyEvent.KEYCODE_DPAD_CENTER; private val back = KeyEvent.KEYCODE_BACK

    private fun sh(c: String): String = ParcelFileDescriptor.AutoCloseInputStream(ins.getUiAutomation(android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES).executeShellCommand(c)).bufferedReader().readText()
    private val cortadas = ArrayList<String>()
    private fun shot(name: String, wait: Long = 900) { Thread.sleep(wait); sh("timeout 20 screencap -p /data/local/tmp/telas/$name.png"); leitor.cortados().ifEmpty { null }?.let { log("LETRA CORTADA em $name: $it"); cortadas += "$name: $it" }; leitor.encurtados().ifEmpty { null }?.let { log("encurtados em $name: $it") }; leitor.confere(name) }
    private fun key(vararg k: Int, gap: Long = 280) = k.forEach { sh("input keyevent $it"); Thread.sleep(gap) }
    private fun hold() { sh("input keyevent --longpress $ok"); Thread.sleep(700) }
    private fun conf(change: (Config) -> Config) { ins.runOnMainSync { hub.store.edit(change) }; Thread.sleep(250) }
    private fun home() { ins.runOnMainSync { Actions.home(app) }; leitor.espera(12_000) { MainActivity.visible }; Thread.sleep(1_000) }
    private fun log(s: String) = android.util.Log.i("FGTESTE", s)
    private fun foco() = leitor.foco()?.texto.orEmpty()
    private fun main(f: () -> Unit) = ins.runOnMainSync(f)
    private fun abre() { main { ToolsActivity.open(app, "football") }; assertTrue("o futebol abre com foco", leitor.espera(15_000) { leitor.foco() != null }) }
    private fun toca(texto: String) { assertTrue("há \"$texto\": ${leitor.textos().take(60)}", leitor.espera(9_000) { leitor.focarTitulo(texto) }); Thread.sleep(350); key(ok); Thread.sleep(500) }
    /** Anda pela tela até o cartão de um campeonato e o abre, como quem está no sofá. */
    private fun vai(texto: String) { for (i in 0..15) { if (leitor.focarTitulo(texto)) { Thread.sleep(400); key(ok); return }; key(if (i < 8) down else up, gap = 350); if (i < 8) for (j in 0..1) if (!leitor.focarTitulo(texto)) key(right, right, right, gap = 160) }; org.junit.Assert.fail("não cheguei a \"$texto\": ${leitor.textos().take(60)}") }
    /** Desce fileira por fileira e anda por cada uma até o cartão que tem [texto], no nome ou no país, e o abre. */
    private fun procura(texto: String) {
        fun achou() = leitor.focar { it.contains(" | ") && texto in it && !it.startsWith("Escolha") } && run { Thread.sleep(350); texto in foco() }
        repeat(14) { key(up, gap = 60) }
        for (i in 0..13) { key(down, gap = 260); for (j in 0..14) { if (achou()) { key(ok); return }; val antes = foco(); key(right, gap = 130); if (foco() == antes) break } }
        org.junit.Assert.fail("não cheguei a \"$texto\": ${leitor.textos().take(60)}")
    }
    /** O país, na fileira de cima da escolha do time: ela rola, e só o que está à vista existe para o leitor. */
    private fun pais(nome: String) {
        // A janela põe o foco no primeiro time logo depois de abrir: quem anda antes disso é levado de volta para ele.
        Thread.sleep(1_200); fun sobe() = leitor.textos().toSet().let { la -> (listOf("Todos os países", nome) + listOf("México", "Honduras", "Argentina", "Uruguai", "Peru", "Venezuela", "Costa Rica")).any { it in la && leitor.focarTitulo(it) } }
        assertTrue("a fileira de países: ${leitor.textos().take(40)}", leitor.espera(6_000) { sobe() }); Thread.sleep(300)
        for (i in 0..60) { val f = foco(); if (f == nome) { key(ok); Thread.sleep(500); return }; if (" | " in f || f.startsWith("Procurar")) { key(up); sobe(); Thread.sleep(200) } else key(if (i < 24) right else left, gap = 200) }
        org.junit.Assert.fail("não cheguei ao país $nome: ${foco()}")
    }
    /** Baixa, sem passar pela tela, o que o teste vai mostrar. */
    private fun baixa(vararg cups: String) = runBlocking { repo.survey(); for (c in cups) { val cup = Cups.of(c)!!
        // A rede da TV simulada às vezes ainda está subindo.
        var e = repo.current(cup); for (vez in 1..6) { if (e != null) break; kotlinx.coroutines.delay(3_000); repo.survey(); e = repo.current(cup) }; e!!; repo.load(e); assertTrue("$c responde", repo.season(e) != null) } }

    private val palmeiras = Badges.popular.first { it.name == "Palmeiras" }; private val flamengo = Badges.popular.first { it.name == "Flamengo" }

    @Before fun ready() {
        androidx.test.uiautomator.Configurator.getInstance().uiAutomationFlags = android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        sh("mkdir -p /data/local/tmp/telas"); sh("appops set ${app.packageName} SYSTEM_ALERT_WINDOW allow")
        main { hub.apps.demo(TelasTest.apps, TelasTest.covers, TelasTest.inputs); I18n.load(app, "pt-BR"); Overs.closeAll(); Notices.clear() }
        conf { TelasTest.start.copy(ambient = AmbientKind.LIVING, calmStyle = AmbientKind.LIVING) }
        runBlocking { repo.open() }
        main { repo.heart = null; repo.followed = emptyList(); repo.pinned = emptyList(); repo.tellResults = false; repo.tellStarts = false; repo.tellAll = true; Drawer.put("futebol.avisados", "") }
    }
    @After fun rede() {
        Http.lost = { null }; if (falsa) { falsa = false; Moment.clock = { System.currentTimeMillis() / 1000 }; main { repo.tellResults = false; repo.tellStarts = false; repo.heart = null; repo.web = { Http.json(it) } }; runBlocking { repo.forget() } }; main { hub.pitch.heard = null; hub.pitch.clock = { Moment.now() } }
        assertEquals("a letra do item em foco se lê em toda captura", emptyList<String>(), Leitor.acerto().take(12)); assertEquals("nenhuma letra cortada", emptyList<String>(), cortadas.toList())
    }

    /** Todos os campeonatos do catálogo, um por um, com o tempo de cada leitura nesta TV. Uma página que mudou de jeito aparece aqui. */
    @Test fun f01_todos_os_campeonatos() {
        runBlocking { repo.forget(); assertTrue("a Wikipédia responde", repo.survey()) }
        val vazios = ArrayList<String>(); val tortas = ArrayList<String>(); var n = 0
        // Na TV fraca, só a edição de agora de cada um: o que se mede lá é o tempo de leitura.
        val fraca = Runtime.getRuntime().availableProcessors() <= 2
        for (cup in Cups.all) for ((i, e) in repo.editions(cup).filter { !fraca || it == repo.current(cup) }.withIndex()) {
            val t0 = System.currentTimeMillis(); runBlocking { repo.load(e) }; val ms = System.currentTimeMillis() - t0; val s = repo.season(e)
            log("${cup.id} ${e.label}: ${s?.let { "${it.tables.size} tabelas, ${it.tables.sumOf { t -> t.rows.size }} linhas, ${it.games.size} jogos, ${it.cross.size} cruzados, ${it.ties.size} confrontos, ${it.scorers.size} artilheiros, ${it.air.size} emissoras, campeão ${it.champion}" }} em $ms ms")
            n++; if (s == null || s.empty) vazios += "${cup.id} ${e.label}"
            if (s != null && s.started && i > 0) for (t in s.tables) for (r in t.rows) if (r.played != r.won + r.drawn + r.lost) tortas += "${cup.id} ${e.label}: ${r.club.name}"
        }
        log("contas que não fecham na própria página: $tortas"); assertTrue("$tortas", tortas.size < 8); log("sem conteúdo: $vazios"); val fora = Cups.all.filter { !it.rare && repo.editions(it).isEmpty() }.map { it.id }; log("sem página: $fora"); log("raros: " + Cups.all.filter { it.rare }.map { it.id + repo.editions(it).map { e -> e.label } })
        assertTrue("quase todos têm página: $fora", fora.size <= 2); assertTrue("$n edições, vazias: $vazios", vazios.size <= n / 5)
        val br = repo.season(Cups.of("serie-a")!!.let { c -> repo.current(c)!! })!!; assertEquals(20, br.tables.single().rows.size); assertEquals(380, br.cross.size + 0)
    }

    /** Da entrada até cada aba, só com as setas e o OK. */
    @Test fun f02_a_entrada_e_as_tabelas() {
        abre(); assertTrue("diz quem lidera ou ganhou", leitor.espera(60_000) { leitor.textos().count { "Líder: " in it || "Campeão: " in it } >= 2 }); assertTrue("começa no time do coração: ${foco()}", foco().startsWith("Escolha o time do coração")); shot("f02-1-entrada", 2_500)
        key(down); assertTrue("para baixo, os campeonatos do Brasil: ${foco()}", foco().startsWith("Brasileirão")); shot("f02-2-entrada-foco");
        // Depois de andar pela fileira, ela devolve o foco a quem o tinha; a de baixo, em que ainda não se entrou, começa pelo primeiro.
        key(right); val outro = foco(); assertFalse("a seta anda: $outro", outro.startsWith("Brasileirão")); key(up); assertTrue("para cima, o time: ${foco()}", foco().startsWith("Escolha o time")); key(down); assertEquals("a fileira lembra onde estava", outro, foco()); key(left); assertTrue(foco(), foco().startsWith("Brasileirão")); val card = foco(); key(ok)
        assertTrue("a tabela aparece", leitor.espera(40_000) { leitor.tem("PTS") && leitor.pecas().count { it.botao } > 12 }); shot("f02-3-tabela", 1_800)
        assertTrue("o foco começa nas abas: ${foco()}", foco().startsWith("Tabela")); key(down); val primeiro = foco(); assertTrue("a seta entra na tabela: $primeiro", primeiro.startsWith("1")); key(down, down); shot("f02-4-tabela-foco"); repeat(12) { key(down, gap = 120) }; shot("f02-5-tabela-fim")
        for (aba in listOf("Partidas", "Artilharia", "Estatísticas", "Onde passa")) { repeat(20) { if (!leitor.focarTitulo(aba)) key(up, gap = 90) }; if (leitor.focarTitulo(aba)) { Thread.sleep(250); key(ok); shot("f02-6-${aba.lowercase().replace(' ', '-')}", 1_300); key(down); shot("f02-6-${aba.lowercase().replace(' ', '-')}-foco", 500) } else log("sem a aba $aba: ${leitor.textos().take(20)}") }
        key(back); Thread.sleep(900); assertEquals("a volta cai no mesmo cartão", card.substringBefore(" |"), foco().substringBefore(" |"))
        for ((nome, id) in listOf("Copa do Brasil" to "copa", "Libertadores" to "libertadores", "Paulista" to "paulista")) { vai(nome); assertTrue("$nome abre", leitor.espera(40_000) { leitor.focarTitulo("Mata-mata") }); shot("f02-7-$id-1", 1_500); toca("Mata-mata"); shot("f02-7-$id-2", 1_200); key(down); if (foco().startsWith("Chave final")) key(down); log("$nome: abre ${foco()}"); key(ok); assertTrue("o confronto abre: ${leitor.textos().takeLast(12)}", leitor.espera { leitor.tem("Fechar") }); shot("f02-7-$id-3", 1_200); key(back); Thread.sleep(400); toca("Partidas"); shot("f02-7-$id-4", 1_200); key(back); Thread.sleep(900) }
    }

    @Test fun f03_europa_e_mundo() {
        abre(); leitor.espera(40_000) { leitor.textos().any { "Líder: " in it || "Campeão: " in it } }
        vai("Liga dos Campeões"); assertTrue(leitor.espera(40_000) { leitor.tem("PTS") }); shot("f03-1-champions", 1_500); toca("Partidas"); shot("f03-2-champions-jogos", 1_200); key(back); Thread.sleep(900)
        vai("Premier League"); assertTrue(leitor.espera(40_000) { leitor.tem("PTS") }); shot("f03-3-ingles", 1_500); toca("Simular"); shot("f03-4-simular", 1_500); key(down, down, ok, ok, gap = 400); key(down, ok, gap = 400); key(down, ok, gap = 400); shot("f03-5-simular-escolhas", 900); key(back); Thread.sleep(900)
        vai("Copa do Mundo"); assertTrue(leitor.espera(40_000) { leitor.focarTitulo("Mata-mata") }); toca("Mata-mata"); shot("f03-6-copa-chave", 1_500); key(back); Thread.sleep(900)
        vai("Mundial de Clubes"); assertTrue(leitor.espera(40_000) { leitor.focarTitulo("Tabela") }); shot("f03-7-mundial", 1_500); key(back)
    }

    /** México, vizinhos e América Central: dois campeões por ano, cada turno com a sua tabela, a sua chave e os seus jogos. */
    @Test fun f10_mexico_e_vizinhos() = passeio(listOf("Liga MX" to "mexico", "Liga Profesional" to "argentina", "LigaPro" to "equador", "Liga AUF Uruguaya" to "uruguai")) {
        val mx = Cups.of("mexico")!!; val s = repo.season(repo.current(mx)!!)!!; log("Liga MX: ${s.tables.map { it.title }}, campeão ${s.champion}, ${s.games.size} jogos, ${s.ties.map { it.phase }.distinct()}, repescagem do Italiano: ${s.tables[0].rows.map { it.zone }.distinct()}")
        assertTrue("o turno que vale vem primeiro: ${s.tables.map { it.title }}", s.halves && s.tables[0].title.substringBefore(" · ") in listOf("Apertura", "Clausura")); assertTrue("todas as rodadas, com dia: ${s.games.size}", s.games.count { it.day.isNotEmpty() } > 100)
    }

    @Test fun f12_america_central() = passeio(listOf("Costa Rica" to "costa-rica", "Honduras" to "honduras", "Panamá" to "panama", "República Dominicana" to "dominicana")) { }

    private fun passeio(cups: List<Pair<String, String>>, fim: () -> Unit) {
        abre(); leitor.espera(40_000) { leitor.textos().any { "Líder: " in it || "Campeão: " in it } }
        for ((nome, id) in cups) {
            procura(nome); assertTrue("$nome abre: ${leitor.textos().take(20)}", leitor.espera(40_000) { leitor.tem("PTS") }); shot("f10-$id-1-tabela", 1_500); val abas = leitor.textos()
            for (aba in listOf("Mata-mata", "Partidas", "Artilharia", "Estatísticas")) if (abas.any { it == aba }) { toca(aba); shot("f10-$id-${aba.lowercase().replace('á', 'a').replace('í', 'i')}", 1_300) }
            key(back); Thread.sleep(1_000); assertTrue("a volta cai no cartão de $nome: ${foco()}", nome in foco())
        }
        fim()
    }

    /** O time do coração de fora: escolhe-se pelo país, sem abrir o campeonato antes, e os homônimos não se misturam. */
    @Test fun f11_time_de_fora() {
        main { repo.heart = null }; abre(); Thread.sleep(1_500); key(ok); assertTrue(leitor.espera { leitor.tem("Qual é o time do coração?") })
        pais("México"); assertTrue("os times do México: ${leitor.textos().take(40)}", leitor.espera(9_000) { leitor.tem("Guadalajara") && leitor.tem("Toluca") }); assertFalse("só os do México", leitor.textos().any { it == "Flamengo" }); shot("f11-1-mexico", 1_800)
        key(up, up, up, gap = 200); pais("Equador"); assertTrue("os do Equador: ${leitor.textos().take(40)}", leitor.espera(9_000) { leitor.tem("Barcelona") && leitor.tem("Emelec") }); shot("f11-2-equador", 1_500); toca("Barcelona")
        assertTrue(leitor.espera(6_000) { leitor.tem("Avisar dos jogos do Barcelona?") }); assertEquals("o de Guayaquil", "equador", Latin.of(repo.heart!!.id)?.cup); key(ok); Thread.sleep(500)
        assertTrue("traz os jogos ou a posição: ${leitor.textos().take(30)}", leitor.espera(90_000) { leitor.tem("Último: ") || leitor.tem("Próximo: ") }); shot("f11-3-entrada", 2_500)
        val jogos = main2 { repo.agenda(repo.heart!!) }; log("Barcelona de Guayaquil: ${jogos.size} jogos, ${jogos.map { it.title }.distinct()}"); assertTrue("os jogos são os dele: ${jogos.size}", jogos.size >= 20 && jogos.none { j -> listOf("Real Madrid", "Atlético de Madrid", "Girona").any { it == j.game.home.name || it == j.game.away.name } })
        toca("Barcelona"); assertTrue(leitor.espera(9_000) { leitor.tem("Calendário") }); shot("f11-4-time", 3_000); assertTrue("a posição no campeonato: ${leitor.textos().take(40)}", leitor.tem("LigaPro") || leitor.tem("Campeonato Equatoriano")); key(back); Thread.sleep(900)
        // Um da América Central, que só existe depois de ler o campeonato, e um argentino com xará no Brasil e no Uruguai.
        for ((pais, time, cup) in listOf(Triple("Honduras", "Olimpia", "honduras"), Triple("Argentina", "River Plate", "argentina"), Triple("Uruguai", "Nacional", "uruguai"))) {
            main { repo.heart = null }; Thread.sleep(700); repeat(6) { if (!foco().startsWith("Escolha o time")) key(up) }; toca("Escolha o time do coração"); assertTrue(leitor.espera { leitor.tem("Qual é o time do coração?") })
            pais(pais); assertTrue("$time em $pais: ${leitor.textos().take(40)}", leitor.espera(60_000) { leitor.textos().any { it == time } }); shot("f11-5-$cup", 1_200); toca(time); Thread.sleep(700); if (leitor.tem("Avisar dos jogos")) key(back); Thread.sleep(600)
            val h = repo.heart!!; assertEquals("$time: ${h.id}", cup, repo.homes(h).firstOrNull()?.id); // A Wikipédia recusa por pressa as máquinas do GitHub, e aí o launcher descansa um minuto antes de tentar de novo.
            assertTrue("$time tem jogos ou posição", leitor.espera(240_000) { leitor.tem("Último: ") || leitor.tem("Próximo: ") }); shot("f11-6-$cup", 1_800); log("$time ($pais): ${main2 { repo.agenda(h) }.size} jogos")
        }
    }
    private fun <T> main2(f: () -> T): T { var x: T? = null; ins.runOnMainSync { x = f() }; @Suppress("UNCHECKED_CAST") return x as T }

    /** A pessoa escolhe o time, aceita os avisos e segue outro. */
    @Test fun f04_time_do_coracao() {
        main { repo.heart = null }; abre(); Thread.sleep(1_500); assertTrue(foco().startsWith("Escolha o time")); key(ok); assertTrue(leitor.espera { leitor.tem("Qual é o time do coração?") }); shot("f04-1-escolher", 1_500)
        toca("Palmeiras"); assertTrue("pergunta dos avisos: ${leitor.textos().take(30)}", leitor.espera(6_000) { leitor.tem("Avisar dos jogos do Palmeiras?") }); shot("f04-2-avisar"); assertEquals("Palmeiras", repo.heart?.name); assertFalse("nada se liga sozinho", repo.telling)
        key(ok); Thread.sleep(500); assertTrue("ligou os dois", repo.tellResults && repo.tellStarts); assertFalse("o gol na hora não existe ainda", repo.tellGoals)
        assertTrue("traz os jogos: ${leitor.textos().take(30)}", leitor.espera(60_000) { leitor.tem("Último: ") || leitor.tem("Próximo: ") }); shot("f04-3-entrada", 2_500); assertTrue("a volta cai no time: ${foco()}", foco().startsWith("Palmeiras"))
        key(ok); assertTrue(leitor.espera(9_000) { leitor.tem("Time do coração") || leitor.tem("é o time do coração") }); shot("f04-4-time", 2_500); key(down); shot("f04-5-time-jogos", 700); key(right, up, up); key(ok); assertTrue("o jogo abre: ${leitor.textos().takeLast(12)}", leitor.espera { leitor.tem("Fechar") }); shot("f04-6-jogo", 1_000); key(back, back); Thread.sleep(900)
        toca("Seguir outro time"); assertTrue(leitor.espera { leitor.tem("Que time você quer seguir?") }); toca("Flamengo"); Thread.sleep(500); toca("Corinthians"); key(back); Thread.sleep(700); assertEquals(listOf("Flamengo", "Corinthians"), repo.followed.map { it.name }); shot("f04-7-seguidos", 6_000)
        toca("Avisos"); assertTrue(leitor.espera { leitor.tem("Resultado dos jogos") }); shot("f04-8-avisos"); for (w in listOf("Gol na hora", "ao vivo", "Ao vivo")) assertFalse("não promete $w", leitor.tem(w)); toca("Ver um exemplo"); assertTrue("o exemplo aparece", leitor.espera(4_000) { scoreShown() }); shot("f04-9-exemplo", 900); assertTrue("o exemplo não fica na lista", Notices.all.value.none { "exemplo" in it.key })
        key(back, back, back); home(); shot("f04-10-inicio", 1_500)
        // De fábrica, o futebol já está na fileira de atalhos, e abre dali.
        assertTrue("está nos atalhos: ${hub.store.now.shortcuts}", "tool:football" in hub.store.now.shortcuts); key(down, down); shot("f04-11-atalhos", 1_200)
        toca("Futebol"); assertTrue("abriu pelo atalho", leitor.espera(9_000) { leitor.tem("Meus campeonatos") })
    }

    /** O resultado que aparece na página vira um aviso por cima do que estiver aberto, uma vez só. */
    @Test fun f05_avisos() {
        val ouvidos = ArrayList<Alert>(); val watch = hub.pitch
        main { watch.start(); repo.heart = palmeiras; repo.tellResults = true; repo.tellStarts = true; watch.heard = { ouvidos += it } }
        runBlocking { repo.load(palmeiras, true) }; assertTrue("os jogos chegaram", leitor.espera(90_000) { repo.busy.isEmpty() && repo.seasons.keys.any { it.startsWith("clube|${palmeiras.id}|2026") } })
        val key = repo.seasons.keys.first { it.startsWith("clube|${palmeiras.id}|2026") }; val s = repo.seasons[key]!!; val last = s.games.filter { it.done && it.at > 0 }.maxByOrNull { it.at }!!; log("último jogo do Palmeiras em 2026: ${last.home.name} ${last.homeGoals} × ${last.awayGoals} ${last.away.name}, ${last.day}")
        // A página de ontem: o mesmo jogo, ainda sem placar.
        fun mudar() = main { repo.seasons[key] = s.copy(changed = "ontem", read = last.at - 3600, games = s.games.map { if (it === last) it.copy(homeGoals = null, awayGoals = null, goals = emptyList()) else it }); repo.checked.clear(); watch.clock = { last.at + 3 * 3600 } }
        fun ontem() { assertTrue("sem leitura no meio", leitor.espera(90_000) { repo.busy.isEmpty() }); Thread.sleep(300); mudar() }
        ontem(); runBlocking { watch.check() }; assertTrue("o resultado novo vira aviso", leitor.espera(40_000) { ouvidos.isNotEmpty() }); Thread.sleep(1_000); val a = ouvidos.single(); assertTrue(a.score, a.score.startsWith("${last.homeGoals} × ${last.awayGoals}")); assertEquals(Alert.Kind.RESULT, a.kind); log("aviso: ${a.home} ${a.score} ${a.away}, ${a.cup}, ${a.phase}")
        ontem(); runBlocking { watch.check() }; Thread.sleep(4_000); assertEquals("o mesmo resultado não avisa duas vezes", 1, ouvidos.size)
        // O ritmo das conferidas, com um time inventado e um jogo só.
        val x = last.at; val eu = Team("teste futebol clube", "Teste"); main { repo.seasons["clube|${eu.id}|2026"] = Season("clube", "2026", games = listOf(Game(Club(eu.id, eu.name), Club("outro", "Outro"), "Série A · 1ª rodada", day = last.day, at = x))); repo.heart = eu }
        assertEquals("depois do jogo, a cada dez minutos", 600, watch.pause(x + Diff.LENGTH + 60)); assertEquals("no dia do jogo, a cada quarenta", 2_400, watch.pause(x - 3_600)); assertEquals("longe dele, a cada três horas", 10_800, watch.pause(x - 86_400)); main { repo.heart = palmeiras; repo.seasons.remove("clube|${eu.id}|2026") }
        // Com o aviso de verdade, por cima de outro aplicativo.
        main { watch.heard = null; Drawer.put("futebol.avisados", "") }; ontem(); app.startActivity(Intent(android.provider.Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); Thread.sleep(3_500)
        val t = Thread { runBlocking { watch.check() } }.apply { start() }; assertTrue("surge por cima dos ajustes da TV", leitor.espera(40_000) { scoreShown() }); shot("f05-1-por-cima", 1_100); t.join(30_000); assertTrue("some sozinho", leitor.espera(15_000) { !scoreShown() }); assertEquals("fica na lista", 1, Notices.all.value.count { it.key.startsWith("futebol:") })
        // Nas horas de silêncio, só vai para a lista.
        val h = java.time.LocalTime.now().hour; conf { it.copy(quietFrom = h, quietTo = (h + 2) % 24) }
        main { showScore(hub, Alert(Alert.Kind.RESULT, "Flamengo", "Santos", "1 × 0", "Final", "Copa do Brasil", "calado")) }; Thread.sleep(1_500); assertFalse("no silêncio, nada surge", scoreShown()); assertEquals(2, Notices.all.value.count { it.key.startsWith("futebol:") })
        conf { it.copy(quietFrom = -1, quietTo = -1) }; home(); main { showScore(hub, Alert(Alert.Kind.START, "Flamengo", "Palmeiras", "", "Semifinais", "Libertadores", "comeco")) }; assertTrue(leitor.espera { scoreShown() }); shot("f05-2-no-inicio", 1_100)
    }

    /** Sem internet, fica o que já se leu; sem nada lido, a tela explica e não trava. */
    @Test fun f06_sem_internet() {
        baixa("serie-a", "libertadores"); val e = repo.current(Cups.of("serie-a")!!)!!; val linhas = repo.season(e)!!.tables.single().rows.size
        main { repo.seasons.clear(); repo.checked.clear() }; Http.lost = { h -> if ("wikipedia" in h) "127.0.0.1" else null }
        abre(); assertTrue("a entrada usa o que está guardado", leitor.espera(15_000) { leitor.textos().any { "Líder: " in it || "Campeão: " in it } }); vai("Brasileirão"); assertTrue(leitor.espera(15_000) { leitor.tem("PTS") }); assertEquals(linhas, repo.season(e)!!.tables.single().rows.size); shot("f06-1-guardado", 1_500); key(back, back); Thread.sleep(700)
        runBlocking { repo.forget() }; abre(); assertTrue("avisa que não há internet: ${leitor.textos().take(20)}", leitor.espera(40_000) { leitor.tem("Sem resposta da internet") }); shot("f06-2-nada"); key(down, ok); assertTrue("a tabela explica: ${leitor.textos().take(20)}", leitor.espera(40_000) { leitor.tem("Confira a internet da TV") }); shot("f06-3-tabela-nada")
        Http.lost = { null }; toca("Atualizar"); assertTrue("a internet volta e o campeonato vem: ${leitor.textos().take(20)}", leitor.espera(60_000) { leitor.tem("PTS") || leitor.tem("Chave final") }); shot("f06-4-voltou"); key(back)
    }

    @Test fun f07_idiomas() {
        baixa("serie-a", "libertadores", "champions", "copa-do-brasil"); main { repo.heart = palmeiras; repo.followed = listOf(flamengo) }; runBlocking { repo.load(palmeiras); repo.load(flamengo) }
        for (l in listOf("pt-PT", "en-US", "de-DE", "ru-RU", "ar", "hi-IN", "ja-JP", "fr-FR", "tr-TR")) {
            conf { it.copy(language = l) }; Thread.sleep(500); abre(); shot("f07-$l-1", 2_500); key(down, ok); leitor.espera(9_000) { leitor.pecas().count { it.botao } > 12 }; shot("f07-$l-2", 1_300); key(back); Thread.sleep(800); key(up, ok); shot("f07-$l-3", 1_800); key(back, back); Thread.sleep(500)
        }
    }

    /**
     * A virada de 2026 para 2027 numa TV que ficou ligada: o relógio anda, uma Wikipédia de mentira é escrita como a de verdade costuma
     * ser, e ninguém toca no controle. Cada campeonato passa para a edição nova no primeiro jogo dela, e só o que é novo avisa.
     */
    @Test fun f09_a_virada_do_ano() {
        falsa = true; val w = WikiFalsa(); val pal = WikiFalsa.PAL; val san = WikiFalsa.SAN; val gua = WikiFalsa.GUA; val cor = WikiFalsa.COR
        fun hora(s: String) = java.time.OffsetDateTime.parse("$s:00-03:00").toEpochSecond()
        // O relógio continua andando a partir da hora escolhida, como o de uma TV.
        fun relogio(s: String) { val t = hora(s); val zero = android.os.SystemClock.elapsedRealtime(); Moment.clock = { t + (android.os.SystemClock.elapsedRealtime() - zero) / 1000 } }
        fun cup(id: String) = Cups.of(id)!!
        fun ano(id: String) = repo.current(cup(id))?.year
        val sp26 = WikiFalsa.tabela(listOf(pal to "20 8 6 2 0 15 4 +11", san to "16 8 5 1 2 12 7 +5", cor to "11 8 3 2 3 9 9 0", gua to "4 8 1 1 6 5 14 -9"), campeao = pal) + WikiFalsa.rodada("Final", WikiFalsa.jogo("8 de março", pal, "2 – 0", san, "16:00"))
        val rj26 = WikiFalsa.tabela(listOf(WikiFalsa.FLA to "18 8 6 0 2 14 5 +9", WikiFalsa.FLU to "15 8 5 0 3 11 8 +3", WikiFalsa.VAS to "12 8 4 0 4 9 9 0", WikiFalsa.BOT to "7 8 2 1 5 6 12 -6"), campeao = WikiFalsa.FLA)
        val quatro = listOf(pal, san, cor, WikiFalsa.FLA); val br26 = WikiFalsa.tabela(listOf(WikiFalsa.FLA to "15 6 5 0 1 12 4 +8", pal to "12 6 4 0 2 10 6 +4", san to "6 6 2 0 4 5 9 -4", cor to "3 6 1 0 5 4 12 -8"), campeao = WikiFalsa.FLA) + WikiFalsa.cruzada(quatro, mapOf((pal to san) to "2–1", (san to pal) to "0–1"))
        w.poe("pt", "Campeonato Paulista de Futebol de 2026", sp26); w.poe("pt", "Campeonato Carioca de Futebol de 2026", rj26); w.poe("pt", "Campeonato Brasileiro de Futebol de 2026 - Série A", br26)
        w.poe("pt", "Campeonato Paulista de Futebol de 2027", WikiFalsa.zerada(cor, gua, pal, san) + WikiFalsa.rodada("Primeira rodada", WikiFalsa.jogo("10 de janeiro", pal, "v", gua, "16:00"), WikiFalsa.jogo("10 de janeiro", cor, "v", san, "18:30")))
        w.poe("pt", "Campeonato Brasileiro de Futebol de 2027 - Série A", WikiFalsa.zerada(cor, WikiFalsa.FLA, pal, san) + WikiFalsa.cruzada(quatro, emptyMap()))
        w.poe("pt", "Premier League de 2026–27", WikiFalsa.tabela(listOf("Arsenal Football Club" to "9 3 3 0 0 7 1 +6", "Chelsea Football Club" to "4 3 1 1 1 3 3 0", "Everton Football Club" to "1 3 0 1 2 1 7 -6")))
        fun temporada26(novembro: String) = WikiFalsa.temporada("Série A" to WikiFalsa.ficha("29 November 2026", san, novembro, pal) + WikiFalsa.ficha("6 December 2026", pal, "1–0", cor))
        w.poe("en", "2026 SE Palmeiras season", temporada26("v")); w.poe("en", "2027 SE Palmeiras season", WikiFalsa.temporada("Campeonato Paulista" to WikiFalsa.ficha("10 January 2027", pal, "v", gua) + WikiFalsa.ficha("14 January 2027", san, "v", pal)))

        // 30 de dezembro. A pessoa abre o futebol, escolhe o Palmeiras, liga os avisos e deixa a tela aberta.
        relogio("2026-12-30T20:00"); runBlocking { repo.forget() }; val ouvidos = java.util.Collections.synchronizedList(ArrayList<Alert>()); val watch = hub.pitch
        main { repo.web = { w.resposta(it) }; watch.heard = { ouvidos += it }; watch.start(); repo.heart = palmeiras; repo.tellResults = true; repo.tellStarts = true }; abre()
        assertTrue("o ano que vem já foi lido antes de começar: ${repo.seasons.keys}", leitor.espera(90_000) { listOf("paulista|2027", "serie-a|2027", "clube|${palmeiras.id}|2027").all { it in repo.seasons } && listOf("paulista|2026", "serie-a|2026", "carioca|2026").all { it in repo.seasons } })
        fun quem() = listOf("paulista", "serie-a", "carioca").map(::ano)
        assertEquals("em dezembro, valem as de 2026", listOf(2026, 2026, 2026), quem()); assertTrue("a estreia de janeiro já está na entrada: ${leitor.textos().take(30)}", leitor.espera(15_000) { leitor.tem("Próximo: Palmeiras × Guarani") }); assertTrue(leitor.tem("Último: Palmeiras 1 × 0 Corinthians")); shot("f09-1-dezembro", 1_500)

        // Meia-noite e pouco. Um resultado velho só agora é escrito na página de 2026, e a página de 2027 do Carioca nasce como cópia da de 2026.
        w.poe("en", "2026 SE Palmeiras season", temporada26("0–3")); w.poe("pt", "Campeonato Carioca de Futebol de 2027", rj26); val antes = w.perguntas.size; relogio("2027-01-01T00:10")
        assertTrue("a TV ligada confere sozinha depois da meia-noite", leitor.espera(80_000) { synchronized(w.perguntas) { w.perguntas.drop(antes).any { "2028" in it } } && repo.agenda(palmeiras).any { it.game.day == "2026-11-29" && it.game.done } }); Thread.sleep(3_000)
        runBlocking { repo.follow(cup("carioca")) }; assertEquals("em 1º de janeiro nenhuma de 2027 começou, e a cópia não conta", listOf(2026, 2026, 2026), quem()); assertTrue("a cópia foi vista e recusada", repo.seasons["carioca|2027"]?.started == false)
        assertTrue("a entrada segue com o campeão: ${leitor.textos().take(40)}", leitor.tem("Campeão: Palmeiras")); assertTrue(leitor.tem("Último: Palmeiras 1 × 0 Corinthians")); assertEquals("resultado velho não avisa", emptyList<Alert>(), ouvidos.toList()); shot("f09-2-ano-novo")
        // A TV é desligada e ligada em janeiro: o que estava guardado basta, sem internet.
        val outra = FootballRepo(app, hub.scope).apply { web = { throw java.io.IOException("sem internet") } }; runBlocking { outra.open(); outra.recall(); outra.bring(palmeiras) }
        assertEquals("depois de religar", listOf(2026, 2026), listOf("paulista", "serie-a").map { outra.current(cup(it))?.year }); assertEquals("2026-12-06", Diff.last(outra.agenda(palmeiras).map { it.game }, palmeiras)?.day); assertEquals("2027-01-10", Diff.next(outra.agenda(palmeiras).map { it.game }, palmeiras, Moment.now())?.day)

        // 10 de janeiro, dez minutos antes da estreia.
        relogio("2027-01-10T15:50"); assertTrue("avisa a estreia: $ouvidos", leitor.espera(80_000) { ouvidos.isNotEmpty() }); Thread.sleep(2_000); val a = ouvidos.single(); assertEquals(Alert.Kind.START, a.kind); assertEquals("Palmeiras Guarani", "${a.home} ${a.away}"); assertEquals(2026, ano("paulista"))
        // Fim de jogo: o resultado entra na página do campeonato e na do clube.
        w.poe("pt", "Campeonato Paulista de Futebol de 2027", WikiFalsa.tabela(listOf(pal to "3 1 1 0 0 2 1 +1", cor to "0 0 0 0 0 0 0 0", san to "0 0 0 0 0 0 0 0", gua to "0 1 0 0 1 1 2 -1")) + WikiFalsa.rodada("Primeira rodada", WikiFalsa.jogo("10 de janeiro", pal, "2 – 1", gua, "16:00"), WikiFalsa.jogo("10 de janeiro", cor, "v", san, "18:30")))
        w.poe("en", "2027 SE Palmeiras season", WikiFalsa.temporada("Campeonato Paulista" to WikiFalsa.ficha("10 January 2027", pal, "2–1", gua) + WikiFalsa.ficha("14 January 2027", san, "v", pal))); relogio("2027-01-10T18:40")
        assertTrue("avisa o resultado", leitor.espera(80_000) { ouvidos.size > 1 }); assertTrue("o Paulista passa sozinho para 2027", leitor.espera(30_000) { ano("paulista") == 2027 }); Thread.sleep(3_000)
        assertEquals("um aviso só, embora o placar esteja em duas páginas: $ouvidos", listOf("2 × 1"), ouvidos.drop(1).map { it.score }); assertEquals("os outros ainda esperam", listOf(2027, 2026, 2026), quem())
        assertTrue("na tela, sem ninguém mexer: ${leitor.textos().take(40)}", leitor.espera(20_000) { leitor.tem("2027") && leitor.tem("Último: Palmeiras 2 × 1 Guarani") }); shot("f09-3-estreia")

        // O Brasileirão, aberto na tabela final de 2026, vira para 2027 com a tela aberta. O resultado dele vem sem data, só na tabela cruzada.
        relogio("2027-01-28T20:00"); vai("Brasileirão"); assertTrue(leitor.espera(20_000) { leitor.tem("PTS") && leitor.tem("2026") }); shot("f09-4-brasileirao-antes"); runBlocking { watch.check() }
        w.poe("pt", "Campeonato Brasileiro de Futebol de 2027 - Série A", WikiFalsa.tabela(listOf(pal to "3 1 1 0 0 3 0 +3", cor to "0 0 0 0 0 0 0 0", WikiFalsa.FLA to "0 0 0 0 0 0 0 0", san to "0 1 0 0 1 0 3 -3")) + WikiFalsa.cruzada(quatro, mapOf((pal to san) to "3–0"))); relogio("2027-01-28T23:30"); runBlocking { watch.check() }
        assertTrue("a tela aberta mostra 2027: ${leitor.textos().take(30)}", leitor.espera(20_000) { ano("serie-a") == 2027 && leitor.tem("2027") }); assertTrue("avisa a estreia no Brasileirão: $ouvidos", leitor.espera(10_000) { ouvidos.size == 3 }); assertEquals("3 × 0", ouvidos.last().score); shot("f09-5-brasileirao-depois", 1_500); key(back); Thread.sleep(700)

        // Uma página que nasce com outro nome é achada pela procura, e a da segunda divisão não a confunde. A cópia do Carioca, já reescrita, passa a valer.
        w.poe("pt", "Campeonato Paraibano de Futebol de 2027 - Segunda Divisão", rj26); w.poe("pt", "Campeonato Paraibano de Futebol de 2027 - Primeira Divisão", WikiFalsa.tabela(listOf("Botafogo Futebol Clube (João Pessoa)" to "3 1 1 0 0 2 0 +2", "Treze Futebol Clube" to "0 1 0 0 1 0 2 -2")))
        w.poe("pt", "Campeonato Carioca de Futebol de 2027", WikiFalsa.tabela(listOf(WikiFalsa.VAS to "3 1 1 0 0 1 0 +1", WikiFalsa.FLA to "0 1 0 0 1 0 1 -1", WikiFalsa.FLU to "0 0 0 0 0 0 0 0", WikiFalsa.BOT to "0 0 0 0 0 0 0 0"))); relogio("2027-01-30T10:00")
        runBlocking { repo.survey(0); repo.follow(cup("paraibano")); repo.follow(cup("carioca")) }; assertEquals("Campeonato Paraibano de Futebol de 2027 - Primeira Divisão", repo.current(cup("paraibano"))?.let(repo::season)?.page); assertEquals(2027, ano("carioca"))
        // Numa TV nova, em janeiro, sem nada guardado, a cópia também não engana.
        runBlocking { repo.forget() }; w.poe("pt", "Campeonato Carioca de Futebol de 2027", rj26); relogio("2027-01-03T10:00"); runBlocking { repo.follow(cup("carioca")) }; assertEquals("TV nova", 2026, ano("carioca"))

        // Agosto: a temporada europeia nova toma o lugar no primeiro jogo dela.
        relogio("2027-07-20T10:00"); w.poe("pt", "Premier League de 2027–28", WikiFalsa.zerada("Arsenal Football Club", "Chelsea Football Club", "Everton Football Club")); runBlocking { repo.follow(cup("inglaterra")) }; assertEquals("em julho ainda é a que acabou", "2026–27", repo.current(cup("inglaterra"))?.label)
        w.poe("pt", "Premier League de 2027–28", WikiFalsa.tabela(listOf("Everton Football Club" to "3 1 1 0 0 1 0 +1", "Arsenal Football Club" to "0 1 0 0 1 0 1 -1", "Chelsea Football Club" to "0 0 0 0 0 0 0 0"))); relogio("2027-08-15T20:00"); runBlocking { repo.follow(cup("inglaterra")) }; assertEquals("2027–28", repo.current(cup("inglaterra"))?.label)
        assertEquals("três avisos em oito meses, nenhum repetido: $ouvidos", 3, ouvidos.size)
    }
    private var falsa = false

    /** O mesmo desenho no claro e nos outros temas. */
    @Test fun f08_temas() {
        baixa("serie-a", "copa-do-brasil"); main { repo.heart = flamengo }; runBlocking { repo.load(flamengo) }
        for ((m, x, l) in listOf(Triple("cafe-claro", "cafe", com.fglauncher.app.core.LightMode.LIGHT), Triple("vidro", "vidro", com.fglauncher.app.core.LightMode.DARK), Triple("azulejo", "azulejo", com.fglauncher.app.core.LightMode.DARK), Triple("grafite-claro", "grafite", com.fglauncher.app.core.LightMode.LIGHT))) { conf { it.copy(theme = x, light = l) }; abre(); shot("f08-$m-1", 2_000); key(down, ok); leitor.espera(9_000) { leitor.tem("PTS") }; key(down); shot("f08-$m-2", 1_200); key(back, back); Thread.sleep(500) }
    }
}
