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
import com.fglauncher.app.football.Game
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
    private fun vai(texto: String) { for (i in 0..11) { if (leitor.focarTitulo(texto)) { Thread.sleep(400); key(ok); return }; key(if (i < 6) down else up, gap = 350); if (i < 6) for (j in 0..1) if (!leitor.focarTitulo(texto)) key(right, right, right, gap = 160) }; org.junit.Assert.fail("não cheguei a \"$texto\": ${leitor.textos().take(60)}") }
    /** Baixa, sem passar pela tela, o que o teste vai mostrar. */
    private fun baixa(vararg cups: String) = runBlocking { repo.survey(); for (c in cups) { val cup = Cups.of(c)!!; val e = repo.current(cup)!!; repo.load(e); assertTrue("$c responde", repo.season(e) != null) } }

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
        Http.lost = { null }; main { hub.pitch.heard = null; hub.pitch.clock = { System.currentTimeMillis() / 1000 } }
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
        key(down); assertTrue("para baixo, os campeonatos do Brasil: ${foco()}", foco().startsWith("Brasileirão") || foco().startsWith("Copa do Brasil")); if (!foco().startsWith("Brasileirão")) key(left); assertTrue(foco(), foco().startsWith("Brasileirão")); shot("f02-2-entrada-foco"); val card = foco(); key(ok)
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

    /** O mesmo desenho no claro e nos outros temas. */
    @Test fun f08_temas() {
        baixa("serie-a", "copa-do-brasil"); main { repo.heart = flamengo }; runBlocking { repo.load(flamengo) }
        for ((m, x, l) in listOf(Triple("cafe-claro", "cafe", com.fglauncher.app.core.LightMode.LIGHT), Triple("vidro", "vidro", com.fglauncher.app.core.LightMode.DARK), Triple("azulejo", "azulejo", com.fglauncher.app.core.LightMode.DARK), Triple("grafite-claro", "grafite", com.fglauncher.app.core.LightMode.LIGHT))) { conf { it.copy(theme = x, light = l) }; abre(); shot("f08-$m-1", 2_000); key(down, ok); leitor.espera(9_000) { leitor.tem("PTS") }; key(down); shot("f08-$m-2", 1_200); key(back, back); Thread.sleep(500) }
    }
}
