package com.fglauncher.app

import com.fglauncher.app.football.Alert
import com.fglauncher.app.football.Badges
import com.fglauncher.app.football.Club
import com.fglauncher.app.football.Cross
import com.fglauncher.app.football.Cup
import com.fglauncher.app.football.Cups
import com.fglauncher.app.football.Diff
import com.fglauncher.app.football.Edition
import com.fglauncher.app.football.Game
import com.fglauncher.app.football.Latin
import com.fglauncher.app.football.LiveRead
import com.fglauncher.app.football.Season
import com.fglauncher.app.football.Standing
import com.fglauncher.app.football.Standings
import com.fglauncher.app.football.Sums
import com.fglauncher.app.football.Team
import com.fglauncher.app.football.Turn
import com.fglauncher.app.football.WikiRead
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * A leitura dos campeonatos e as contas em cima deles. As páginas daqui são inventadas, com as mesmas formas das de verdade: a
 * tabela, a caixa de jogo em português e em inglês, a tabela cruzada, os confrontos, a chave e a página da temporada de um clube.
 */
class FutebolTest {
    private val zone = ZoneId.of("America/Sao_Paulo")
    private fun read(html: String, year: Int = 2026, club: Boolean = false, winter: Boolean = false, zone: ZoneId = this.zone): Season =
        (if (winter) WikiRead(html, LocalDate.of(year, 6, 20), LocalDate.of(year + 1, 6, 19), zone, club) else WikiRead(html, LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31), zone, club)).season("teste", "$year", "Página")

    private fun link(to: String, name: String) = "<a href=\"/wiki/${java.net.URLEncoder.encode(to.replace(' ', '_'), "UTF-8")}\" title=\"$to\">$name</a>"
    private val head = "<tr><th scope=\"col\"><abbr title=\"Posição\">Pos</abbr></th><th>Equipe<div class=\"navbar hlist\"><ul><li><a href=\"/wiki/X\"><abbr>v</abbr></a></li><li>d</li></ul></div></th>" + listOf("Pts", "J", "V", "E", "D", "GP", "GC", "SG").joinToString("") { "<th><abbr>$it</abbr></th>" } + "<th>Classificação ou descenso</th></tr>"
    private fun row(pos: Int, to: String, name: String, n: String, zone: String = "", extra: String = "") = "<tr><th scope=\"row\">$pos</th><td><span class=\"flagicon\"><a href=\"/wiki/Brasil\"><img src=\"x.png\" alt=\"a > b\"></a></span>&#160;${link(to, name)}$extra</td>" + n.split(' ').joinToString("") { "<td>$it</td>" } + zone + "</tr>"

    private val league = "<h2><span class=\"mw-headline\">Classificação</span></h2><table class=\"wikitable\"><tbody>$head" +
        row(1, "Clube de Regatas do Flamengo", "Flamengo", "7 3 2 1 0 5 1 +4", "<td rowspan=\"2\">Fase de grupos da ${link("Copa Libertadores", "Copa Libertadores")} de 2027<sup class=\"reference\">[1]</sup></td>", " <b>(C)</b>") +
        row(2, "Sociedade Esportiva Palmeiras", "Palmeiras", "6 3 2 0 1 4 2 +2") +
        row(3, "Santos Futebol Clube", "Santos", "4 3 1 1 1 3 4 &#8722;1", "<td></td>") +
        row(4, "Clube do Remo", "Remo", "0 3 0 0 3 0 5 −5", "<td>Rebaixados à Série B de 2027</td>") + "</tbody></table>"

    @Test fun aClassificacaoSaiInteira() {
        val s = read(league); val t = s.tables.single(); assertEquals("Classificação", t.title); assertEquals(4, t.rows.size)
        val f = t.rows[0]; assertEquals("Flamengo", f.club.name); assertEquals("clube de regatas do flamengo", f.club.id)
        assertEquals(listOf(1, 7, 3, 2, 1, 0, 5, 1, 4), listOf(f.pos, f.points, f.played, f.won, f.drawn, f.lost, f.goals, f.against, f.balance)); assertEquals("C", f.mark); assertEquals(78, f.rate)
        assertEquals("Fase de grupos da Copa Libertadores de 2027", f.zone); assertEquals("a faixa vale para as duas primeiras", f.zone, t.rows[1].zone); assertEquals("", t.rows[2].zone)
        assertEquals("o sinal de menos da página não é o hífen", -1, t.rows[2].balance); assertEquals("Flamengo", s.champion); assertTrue(s.started)
        assertEquals("Clube de Regatas do Flamengo", s.articles[f.club.id])
    }

    private fun box(day: String, home: Pair<String, String>, score: String, away: Pair<String, String>, time: String, hg: String = "", ag: String = "", place: String = "Maracanã, Rio de Janeiro") =
        "<table><tbody><tr><td>$day</td><td><b>${link(home.first, home.second)}</b></td><td><b>$score</b></td><td><b>${link(away.first, away.second)}</b></td><td>$place</td></tr><tr><td>$time<br /></td><td>$hg</td><td><a class=\"external text\" href=\"https://exemplo.org\">Súmula</a></td><td>$ag</td><td><b>Público:</b> 10 000</td></tr></tbody></table>"
    private val fla = "Clube de Regatas do Flamengo" to "Flamengo"; private val pal = "Sociedade Esportiva Palmeiras" to "Palmeiras"; private val san = "Santos Futebol Clube" to "Santos"

    /** Aconteceu na Costa Rica: dois times com o elo do mesmo artigo fechavam a tela. */
    @Test fun doisTimesComOMesmoElo() {
        val s = read("<h2>Classificação</h2><table class=\"wikitable\"><tbody>$head" + row(1, "Clube A", "Alfa", "9 3 3 0 0 5 1 +4") + row(2, "Clube A", "Beta", "6 3 2 0 1 4 2 +2") + row(3, "Clube C", "Gama", "4 3 1 1 1 3 4 -1") + row(4, "Clube C", "Gama", "4 3 1 1 1 3 4 -1") + "</tbody></table>")
        assertEquals(listOf("clube a" to "Alfa", "beta" to "Beta", "clube c" to "Gama"), s.tables.single().rows.map { it.club.id to it.club.name })
    }

    @Test fun osJogosTrazemDataHoraEGols() {
        val s = read("<h2>Primeira fase</h2><h3>Primeira rodada</h3>" + box("14 de janeiro", fla, "2 – 1", pal, "21:30&#160;(<a href=\"/wiki/UTC\">UTC−3</a>)", "<a href=\"/wiki/Pedro\">Pedro</a> <span> 12'</span>, <span>90+4'&#160;(<a href=\"/wiki/P\">pen</a>)</span>", "Fulano <span>33' (contra)</span>") +
            "<h3>Rodada 2</h3>" + box("01 de fevereiro", san, "v", fla, "16:00") + "<h2>Fase final</h2><h3>Final</h3><dl><dt>Ida</dt></dl>" + box("7 de março de 2026", pal, "0 — 0", san, "18:00") + "<dl><dt>Volta</dt></dl>" + box("14 de março", san, "1 − 1", pal, "18:00") +
            "<table><tbody><tr><td rowspan=\"2\"> </td><td></td><td><b><a href=\"/wiki/P\">Penalidades</a></b></td><td></td></tr><tr><td>A<br>B</td><td><b>4 – 5</b></td><td>C</td></tr></tbody></table>")
        assertEquals(4, s.games.size); val g = s.games[0]
        assertEquals("1ª rodada", g.phase); assertEquals("2026-01-14", g.day); assertEquals(Instant.parse("2026-01-15T00:30:00Z").epochSecond, g.at); assertEquals(2, g.homeGoals); assertEquals(1, g.awayGoals); assertEquals("Maracanã, Rio de Janeiro", g.place)
        assertEquals(listOf("Pedro 12", "Pedro 90+4", "Fulano 33"), g.goals.map { "${it.who} ${it.minute}" }); assertTrue(g.goals[1].penalty); assertTrue(g.goals[2].own); assertFalse(g.goals[2].home)
        assertEquals("2ª rodada", s.games[1].phase); assertFalse(s.games[1].done); assertEquals("2026-02-01", s.games[1].day)
        assertEquals(listOf("Ida", "Volta"), s.games.drop(2).map { it.leg }); assertEquals(4, s.games[3].shootHome); assertEquals(5, s.games[3].shootAway)
        val t = s.ties.single(); assertEquals("Final", t.phase); assertEquals("1–1 (5–4 p)", t.total); assertEquals("nos pênaltis, passou o Palmeiras", if (t.one.name == "Palmeiras") 1 else 2, t.ahead)
        assertEquals("sem o fuso escrito, vale o do campeonato", Instant.parse("2026-02-01T19:00:00Z").epochSecond, s.games[1].at)
    }

    @Test fun aTabelaCruzadaDizQuemRecebeuQuem() {
        val names = listOf(fla to "FLA", pal to "PAL", san to "SAN")
        val s = read(league + "<h2>Confrontos</h2><table class=\"wikitable plainrowheaders\"><tr><th>Mandante \\ Visitante</th>" + names.joinToString("") { "<th>${link(it.first.first, it.second)}</th>" } + "</tr>" +
            "<tr><th>${link(fla.first, fla.second)}</th><td>—</td><td>1–0</td><td></td></tr><tr><th>${link(pal.first, pal.second)}</th><td>2–2</td><td>—</td><td>a</td></tr><tr><th>${link(san.first, san.second)}</th><td>0–3</td><td>X</td><td>—</td></tr></table>" +
            "<h2>Desempenho por rodada</h2><table class=\"wikitable\"><tr><th>Rodada ↓</th><th>FLA</th><th>PAL</th><th>SAN</th></tr><tr><th>1.ª</th><td>2</td><td>1</td><td>3</td></tr><tr><th>2.ª</th><td>1</td><td>2</td><td>3</td></tr><tr><th>3.ª</th><td></td><td></td><td></td></tr></table>")
        assertEquals(listOf("Flamengo 1-0 Palmeiras", "Palmeiras 2-2 Flamengo", "Santos 0-3 Flamengo"), s.cross.map { "${it.home.name} ${it.homeGoals}-${it.awayGoals} ${it.away.name}" })
        assertEquals(Triple(1, 0, 0), s.record("clube de regatas do flamengo", true)); assertEquals(Triple(1, 1, 0), s.record("clube de regatas do flamengo", false)); assertEquals(listOf(2, 1), s.climb["clube de regatas do flamengo"])
    }

    @Test fun osConfrontosDeIdaEVolta() {
        val s = read("<h2>Fases iniciais</h2><h3>Quinta fase</h3><table class=\"wikitable\"><tr><th>Equipe 1</th><th><abbr>Total</abbr></th><th>Equipe 2</th><th>1.º jogo</th><th>2.º jogo</th></tr>" +
            "<tr><td><b>${link(fla.first, fla.second)}</b></td><td>3–3 (4–2 <abbr>p</abbr>)</td><td>${link(san.first, san.second)}</td><td>2–1</td><td>1–2</td></tr><tr><td>${link("Clube do Remo", "Remo")}</td><td>0–2</td><td><b>${link(pal.first, pal.second)}</b></td><td>0–1</td><td>0–1</td></tr><tr><td>A definir</td><td>–</td><td>A definir</td><td></td><td></td></tr></table>")
        assertEquals(2, s.ties.size); val t = s.ties[0]; assertEquals("5ª fase", t.phase); assertEquals("3–3 (4–2 p)", t.total); assertEquals(listOf("2–1", "1–2"), t.legs); assertEquals(1, t.ahead); assertEquals(2, s.ties[1].ahead)
    }

    @Test fun aChaveDesenhada() {
        fun cell(c: Pair<String, String>, goals: String, bold: Boolean = false) = "<td bgcolor=\"#f2f2f2\">1</td><td bgcolor=\"#f9f9f9\">&#160;${if (bold) "<b>" else ""}${link(c.first, c.second)}${if (bold) "</b>" else ""}</td>" + goals.split('|').joinToString("") { "<td>$it</td>" }
        val s = read("<h2>Fase final</h2><table border=\"0\"><tr><td></td><td colspan=\"3\">Semifinais</td><td></td><td colspan=\"4\">Final</td></tr>" +
            "<tr><td></td>${cell(fla, "2", true)}<td></td>${cell(fla, "0|1")}</tr><tr><td></td>${cell(san, "1")}<td></td>${cell(pal, "1|2", true)}</tr><tr><td></td>${cell(pal, "1 <span>(5)</span>", true)}<td></td><td colspan=\"4\">9 de março – Rio</td></tr><tr><td></td>${cell("Clube do Remo" to "Remo", "1 (4)")}<td></td></tr></table>")
        assertEquals(listOf("Semifinais: Flamengo 2–1 Santos > 1", "Semifinais: Palmeiras 1–1 (5–4 p) Remo > 1", "Final: Flamengo 1–3 Palmeiras > 2"), s.ties.map { "${it.phase}: ${it.one.name} ${it.total} ${it.two.name} > ${it.ahead}" })
        assertEquals(listOf("0–1", "1–2"), s.ties.last().legs)
    }

    @Test fun artilheirosOndePassaENumeros() {
        val s = read("<table class=\"infobox\"><tr><th>Período</th><td>28 de janeiro – 2 de dezembro</td></tr><tr><th>Gol(o)s</th><td>1011 (2,66 por partida)</td></tr><tr><th>Campeão</th><td>${link(fla.first, fla.second)} (9.º título)</td></tr><tr><th>Vice-campeão</th><td>Palmeiras</td></tr></table>" +
            "<h2>Transmissão televisiva</h2><table class=\"wikitable\"><tr><th>Emissora</th><th>Todos os jogos + fase final</th></tr><tr><td>TV Exemplo</td><td>Exibição em TV aberta aos domingos</td></tr></table>" +
            "<h2>Estatísticas</h2><h3>Artilharia</h3><table class=\"wikitable\"><tr><th>Pos.</th><th>Jogador</th><th>Equipe</th><th>Gols</th></tr><tr><td rowspan=\"2\">1</td><td>${link("Fulano", "Fulano")}</td><td>${link(fla.first, fla.second)}</td><td rowspan=\"2\">21</td></tr><tr><td>Beltrano</td><td>Palmeiras</td></tr><tr><td>3</td><td>Sicrano</td><td>Santos</td><td>16</td></tr></table>")
        assertEquals("Flamengo", s.facts["campeao"]); assertEquals("Palmeiras", s.facts["vice"]); assertEquals("TV Exemplo", s.air.single().name)
        assertEquals(listOf("1 Fulano (Flamengo) 21", "1 Beltrano (Palmeiras) 21", "3 Sicrano (Santos) 16"), s.scorers.map { "${it.pos} ${it.name} (${it.club}) ${it.goals}" })
        assertTrue("a tabela de quem transmite não é uma chave", s.ties.isEmpty())
    }

    @Test fun aCaixaDeJogoEmIngles() {
        val s = read("<h2>Matches</h2><div class=\"mw-heading\"><h3>Matchday 1</h3></div><div itemscope class=\"footballbox\"><div class=\"fleft\"><time><div class=\"fdate\">8&#160;September&#160;2026<span style=\"display:none\">&#160;(<span class=\"bday dtstart\">2026-09-08</span>)</span></div><div class=\"ftime\">18:45&#160;<span>(19:45 <a href=\"/wiki/U\">UTC+3</a>)</span></div></time></div>" +
            "<table class=\"fevent\"><tbody><tr><th class=\"fhome\">${link("AEK Athens F.C.", "AEK Athens")}</th><th class=\"fscore\">1–0</th><th class=\"faway\">${link("LASK", "LASK")}</th></tr><tr class=\"fgoals\"><td><div class=\"plainlist\"><ul><li>${link("M", "Marin")} <span class=\"fb-goal\">21'</span></li></ul></div></td><td>Report</td><td></td></tr></tbody></table><div class=\"fright\"><div itemprop=\"location\"><span>Agia Sophia Stadium, Athens</span></div><div>Attendance: 30,221</div></div></div>", winter = true, zone = ZoneId.of("Europe/Paris"))
        val g = s.games.single(); assertEquals("1ª rodada", g.phase); assertEquals("vale a primeira hora, a do torneio", Instant.parse("2026-09-08T16:45:00Z").epochSecond, g.at); assertEquals("Marin", g.goals.single().who); assertEquals("Agia Sophia Stadium, Athens", g.place)
    }

    @Test fun aPaginaDaTemporadaDeUmClube() {
        val card = "<a href=\"/wiki/File:Yellow_card.svg\"><img></a>"
        fun g(day: String, n: String, home: String, score: String, away: String, hg: String = "") = "<table class=\"mw-collapsible vevent tmpl-football-box-collapsible\"><tr><td>$day <small>$n</small></td><td><b>$home</b></td><td><b>$score</b></td><td><b>$away</b></td><td>São Paulo</td></tr><tr><td>21:30 UTC−3</td><td><ul>$hg</ul></td><td>Report</td><td></td><td>Stadium: Arena<br>Attendance: 1</td></tr></table>"
        val s = read("<h2>Competitions</h2><h3>Overview</h3><h3>Série A</h3><h4>Matches</h4>" + g("28 January 2026", "1", "Palmeiras", "2–0", link("Santos FC", "Santos"), "<li>Fulano $card 5'</li><li>Beltrano <span class=\"fb-goal\"></span> 41'</li><li>Sicrano <span class=\"fb-goal\"></span> 60' (pen.)</li>") +
            "<h3>Copa Libertadores</h3><h4>Round of 16</h4>" + g("11 August 2026", "First leg", link("Santos FC", "Santos"), "v", "Palmeiras") + "<h2>Pre-season and friendlies</h2>" + g("3 July 2026", "", "Palmeiras", "2–3 (2–4 agg.)", link("X", "Exemplo")), club = true)
        assertEquals(listOf("Série A · 1ª rodada", "Copa Libertadores · Oitavas de final", "Pre-season and friendlies"), s.games.map { it.phase }); assertEquals("cartão não é gol", listOf("Beltrano", "Sicrano"), s.games[0].goals.map { it.who }); assertEquals("Ida", s.games[1].leg); assertNull("a soma dos dois jogos não é pênalti", s.games[2].shootHome)
        assertEquals("serie-a", Cups.named("Série A")?.id); assertEquals("libertadores", Cups.named("Copa CONMEBOL Libertadores")?.id); assertEquals("sul-americana", Cups.named("Copa CONMEBOL Sudamericana")?.id); assertEquals("carioca", Cups.named("Campeonato Carioca")?.id); assertEquals("champions", Cups.named("UEFA Champions League")?.id); assertEquals("inglaterra", Cups.named("Premier League")?.id); assertEquals("serie-a", Cups.named("Campeonato Brasileiro")?.id); assertNull(Cups.named("Copa del Rey"))
    }

    @Test fun paginaTortaNaoDerruba() {
        assertTrue(read("").empty); assertTrue(read("<table><tr><td>").empty); assertTrue(read("<table class=\"wikitable\"><tr><th>Pos</th></tr></table><h2>").empty); assertTrue(read("<a href=\"x").empty)
        for (cut in listOf(200, 700, 1500, league.length - 40)) read(league.take(cut))
        assertEquals("comentário e estilo não são texto", 4, read("<!-- <table> --><style>table > td{}</style>$league").tables.single().rows.size)
    }

    // ---- O que mudou ----

    private val f = Club("clube de regatas do flamengo", "Flamengo"); private val p = Club("sociedade esportiva palmeiras", "Palmeiras"); private val v = Club("santos futebol clube", "Santos")
    private val heart = Team(p.id, p.name)
    private val noon = Instant.parse("2026-03-10T15:00:00Z").epochSecond
    private fun game(h: Club, a: Club, at: Long, hg: Int? = null, ag: Int? = null) = Game(h, a, "1ª rodada", day = Instant.ofEpochSecond(at).atZone(zone).toLocalDate().toString(), at = at, homeGoals = hg, awayGoals = ag)
    private fun season(vararg g: Game, read: Long = noon - 3600, cross: List<Cross> = emptyList()) = Season("serie-a", "2026", games = g.toList(), cross = cross, read = read)

    @Test fun soOResultadoNovoViraAviso() {
        val start = noon - 3 * 3600; val open = season(game(p, v, start)); val done = season(game(p, v, start, 2, 1), game(f, v, start, 1, 0))
        val a = Diff.results(open, done, listOf(heart), noon).single(); assertEquals("2 × 1", a.score); assertEquals("Palmeiras", a.home); assertEquals(Alert.Kind.RESULT, a.kind)
        assertTrue("o mesmo resultado, lido de novo, não avisa", Diff.results(done, done, listOf(heart), noon).isEmpty())
        assertTrue("a primeira leitura não avisa", Diff.results(null, done, listOf(heart), noon).isEmpty()); assertTrue("sem time, sem aviso", Diff.results(open, done, emptyList(), noon).isEmpty())
        assertTrue("resultado de semanas atrás não é notícia", Diff.results(season(game(p, v, start - 30 * 86_400)), season(game(p, v, start - 30 * 86_400, 2, 1)), listOf(heart), noon).isEmpty())
        val now = start + 40 * 60; assertTrue("placar parcial, com o jogo correndo, não é resultado", Diff.results(open, done, listOf(heart), now).isEmpty())
    }

    @Test fun osMesmosTimesEmDoisCampeonatos() {
        val one = game(p, f, noon - 40 * 86_400, 1, 0).copy(phase = "Libertadores · Final"); val two = game(p, f, noon - 4 * 3600).copy(phase = "Série A · 1ª rodada")
        val a = Diff.results(season(one, two), season(one, two.copy(homeGoals = 1, awayGoals = 0)), listOf(heart), noon); assertEquals("o outro jogo entre eles não esconde este", listOf("Série A · 1ª rodada"), a.map { it.phase })
    }

    @Test fun semDataValeAFaltaDeNovidadeRecente() {
        val c = listOf(Cross(p, v, 1, 0)); assertEquals(1, Diff.results(season(), season(cross = c), listOf(heart), noon).size)
        assertTrue("depois de muitos dias sem ler, não se sabe se é novo", Diff.results(season(read = noon - 10 * 86_400), season(cross = c), listOf(heart), noon).isEmpty())
        val many = listOf(Cross(p, v, 1, 0), Cross(v, p, 1, 0), Cross(p, f, 1, 0), Cross(f, p, 0, 0)); assertTrue("uma enxurrada é a página sendo preenchida", Diff.results(season(), season(cross = many), listOf(heart), noon).isEmpty())
    }

    @Test fun oJogoQueVaiComecar() {
        val g = listOf(game(p, v, noon + 600), game(p, f, noon + 7200), game(f, v, noon + 600)); assertEquals(listOf("Palmeiras Santos"), Diff.starting(g, listOf(heart), noon).map { "${it.home} ${it.away}" })
        assertEquals("Santos", Diff.next(g, heart, noon)?.away?.name); assertNull(Diff.last(g, heart)); assertEquals("Flamengo", Diff.next(g, heart, noon + 600 + Diff.LENGTH)?.away?.name)
    }

    @Test fun duasFontesUmJogoSo() {
        val a = game(p, v, noon, 2, 1).copy(at = 0); val b = game(p, v, noon, 2, 1).copy(goals = listOf(com.fglauncher.app.football.Goal("Fulano", "10", true)), place = "Arena", phase = "")
        val m = Diff.merge(listOf(a), listOf(b, game(v, p, noon + 30 * 86_400))); assertEquals(2, m.size); assertEquals("1ª rodada", m[0].phase); assertEquals(noon, m[0].at); assertEquals("Arena", m[0].place); assertEquals(1, m[0].goals.size)
    }

    // ---- Contas ----

    private fun st(c: Club, points: Int, played: Int, pos: Int, won: Int = points / 3) = Standing(pos, c, points, played, won, points - 3 * won, played - won - (points - 3 * won), 10, 10, if (pos == 1) "Libertadores" else "")

    @Test fun ateOndeAindaSePodeIr() {
        val rows = listOf(st(f, 82, 37, 1, 24), st(p, 80, 37, 2, 24), st(v, 40, 37, 3, 11)); val r = Sums.reach(rows, p.id, 38)!!; assertEquals(1, r.left); assertEquals(83, r.most); assertEquals(1, r.best); assertEquals(2, r.worst)
        assertEquals("o terceiro não alcança ninguém nem é alcançado", 3 to 3, Sums.reach(rows, v.id, 38)!!.let { it.best to it.worst })
        val end = listOf(st(f, 82, 38, 1, 24), st(p, 82, 38, 2, 24)); assertEquals("tudo jogado, vale a posição", 2 to 2, Sums.reach(end, p.id, 38)!!.let { it.best to it.worst })
    }

    @Test fun simularRefazATabela() {
        val rows = listOf(st(f, 9, 5, 1), st(p, 8, 5, 2, 2), st(v, 3, 5, 3)); val out = Sums.simulate(rows, listOf(Cross(p, f, 1, 0))); assertEquals(listOf("Palmeiras", "Flamengo", "Santos"), out.map { it.club.name })
        assertEquals(11, out[0].points); assertEquals(6, out[1].played); assertEquals("a zona é do lugar, e não do time", "Libertadores", out[0].zone); assertEquals(listOf(1, 2, 3), out.map { it.pos })
        val s = Season("x", "2026", tables = listOf(Standings("", rows)), cross = listOf(Cross(f, p, 1, 0))); assertEquals(5, Sums.missing(s, s.tables[0]).size)
    }

    @Test fun oDesempateEhODoCampeonato() {
        fun row(pos: Int, c: Club, won: Int, balance: Int) = Standing(pos, c, 10, 6, won, 10 - 3 * won, won + won - 4, 10 + balance, 10)
        val england = listOf(row(1, f, 2, 5), row(2, p, 3, 1)); assertEquals("sem palpite, nada se mexe", england.map { it.club }, Sums.simulate(england, emptyList()).map { it.club })
        val brazil = listOf(row(1, p, 3, 1), row(2, f, 2, 5)); assertEquals(brazil.map { it.club }, Sums.simulate(brazil, emptyList()).map { it.club })
        val spain = listOf(row(1, v, 2, 1), row(2, f, 2, 5), row(3, p, 3, 1)); assertEquals("confronto direto: fica a ordem de antes", spain.map { it.club }, Sums.simulate(spain, emptyList()).map { it.club })
        assertEquals("com o palpite, sobe quem ganhou", p, Sums.simulate(spain, listOf(Cross(p, f, 1, 0))).first().club)
    }

    // ---- A virada do ano ----

    private fun d(s: String) = LocalDate.parse(s)
    private fun ed(cup: String, year: Int) = Edition(Cups.of(cup)!!, year)
    private val idle = Season("x", "2027", tables = listOf(Standings("Classificação", listOf(st(f, 0, 0, 1), st(p, 0, 0, 2))))); private val going = idle.copy(tables = listOf(Standings("Classificação", listOf(st(f, 3, 1, 1), st(p, 0, 1, 2)))))

    @Test fun aEdicaoNovaTomaOLugarNoPrimeiroJogo() {
        val cup = Cups.of("paulista")!!; val read = HashMap<Int, Season>(); fun now(day: String) = Turn.current(cup.editions(d(day)), d(day), { it.first }) { read[it.year] }?.year
        fun look(day: String) = Turn.watched(cup.editions(d(day)), d(day), { it.first }) { read[it.year] }.map { it.year }
        read[2026] = going
        assertEquals(2026, now("2026-12-24")); assertEquals("a do ano que vem já é lida antes de começar", listOf(2026, 2027), look("2026-12-24")); assertEquals("mas não em novembro", listOf(2026), look("2026-11-30"))
        for (day in listOf("2026-12-31", "2027-01-01", "2027-01-08")) assertEquals("$day: sem ler a nova, fica a que se conhece", 2026, now(day))
        read[2027] = idle
        for (day in listOf("2027-01-01", "2027-01-08", "2027-01-20")) { assertEquals("$day: a nova ainda não teve jogo", 2026, now(day)); assertEquals("$day: a nova continua sendo conferida, senão a troca nunca aconteceria", listOf(2026, 2027), look(day)) }
        read[2027] = going; assertEquals(2027, now("2027-01-10")); assertEquals(listOf(2027), look("2027-01-10")); assertEquals(2027, now("2027-12-31")); assertEquals(2027, now("2028-01-01")); assertEquals(listOf(2027, 2028), look("2028-01-01"))
        // Numa TV nova, em janeiro, nada foi lido ainda: lê-se a nova e, vendo que não começou, a anterior.
        read.clear(); assertEquals(2027, now("2027-01-03")); read[2027] = idle; assertEquals(2026, now("2027-01-03")); read[2026] = going; assertEquals(2026, now("2027-01-03"))
    }

    @Test fun aTemporadaEuropeiaViraEmJulho() {
        val cup = Cups.of("inglaterra")!!; val read = hashMapOf(2026 to going); fun now(day: String) = Turn.current(cup.editions(d(day)), d(day), { it.first }) { read[it.year] }?.label
        assertEquals("2026–27", now("2027-01-01")); assertEquals("2026–27", now("2027-06-30")); assertEquals("2026–27", now("2027-07-01")); assertTrue(2027 in Turn.watched(cup.editions(d("2027-07-01")), d("2027-07-01"), { it.first }) { read[it.year] }.map { it.year })
        read[2027] = idle; assertEquals("2026–27", now("2027-08-10")); read[2027] = going; assertEquals("2027–28", now("2027-08-16"))
    }

    @Test fun nenhumAnoFicaSemEdicao() {
        var day = d("2026-12-24"); val end = d("2034-12-31")
        while (day < end) {
            for (c in Cups.all) { val all = c.editions(day); assertEquals("${c.id} $day", all.sortedByDescending { it.year }, all); if (c.every == 1) { assertTrue("${c.id} $day", all.any { day in it.first..it.last }); assertTrue(all.size in 2..3) } else assertTrue(all.size <= 2)
                for (e in all) for (t in e.pages + e.games) { assertFalse(t, '{' in t); assertTrue("${c.id} $day: $t", Turn.span(t) != null) } }
            day = day.plusDays(9)
        }
        fun years(id: String, on: String) = Cups.of(id)!!.editions(d(on)).map { it.year }
        assertEquals(listOf(2030, 2026), years("copa-do-mundo", "2029-02-01")); assertEquals(listOf(2034, 2030), years("copa-do-mundo", "2034-06-01")); assertEquals(listOf(2031, 2027), years("copa-feminina", "2031-07-01")); assertEquals(listOf(2029, 2025), years("mundial", "2029-06-15")); assertEquals(listOf(2032, 2028), years("eurocopa", "2032-06-10")); assertEquals(emptyList<Int>(), years("copa-america", "2026-12-24"))
        assertEquals("Campeonato Pernambucano de Futebol de 2026–27", ed("pernambucano", 2027).pages[1]); assertEquals("Premier League de 2029–30", ed("inglaterra", 2029).pages[0])
    }

    /** Os títulos que existiam na Wikipédia em português em 24 de dezembro de 2026. */
    private val real = ("Campeonato Acreano de Futebol de 2027;Campeonato Amazonense de Futebol de 2027;Campeonato Baiano de Futebol de 2027;Campeonato Baiano de Futebol de 2027 - Segunda Divisão;Campeonato Brasileiro de Futebol de 2027 - Série A;Campeonato Brasileiro de Futebol de 2027 - Série B;Campeonato Brasileiro de Futebol de 2027 - Série C;Campeonato Brasileiro de Futebol de 2027 - Série D;" +
        "Campeonato Carioca de Futebol de 2027;Campeonato Catarinense de Futebol de 2027 - Série A;Campeonato Colombiano de Futebol de 2027 – Primeira Divisão;Campeonato Gaúcho de Futebol de 2027 - Série A;Campeonato Goiano de Futebol de 2027;Campeonato Mineiro de Futebol de 2027 - Módulo I;Campeonato Paraense de Futebol de 2027;Campeonato Paranaense de Futebol de 2027;Campeonato Paulista de Futebol de 2027;Campeonato Pernambucano de Futebol de 2026–27;Campeonato Sergipano de Futebol de 2027;" +
        "Copa do Brasil de Futebol de 2027;Copa do Nordeste de Futebol de 2027;Supercopa Rei de 2027;Copa Libertadores da América de 2027;Copa Sul-Americana de 2027;Recopa Sul-Americana de 2027;Copa Intercontinental da FIFA de 2027;Copa do Mundo Feminina da FIFA de 2027;" +
        "Fases preliminares da Copa Libertadores da América de 2027;Primeira fase da Copa Sul-Americana de 2027;Copa do Mundo Feminina FIFA de 2027 – Grupo A;Eliminatórias da Copa do Mundo Feminina da FIFA de 2027;Eleição da sede da Copa do Mundo de Futebol Feminino de 2027;Copa dos Campeões Feminina da FIFA de 2027;Copa do Mundo de Rugby Union de 2027;Copa da Ásia de Futebol de 2027;Copa Ouro da CONCACAF de 2027;Campeonato Mundial de Voleibol Feminino de 2027;" +
        "2027 AFA Liga Profesional de Fútbol;2027 FBF División Profesional;2027 Liga de Primera;2027 Liga DIMAYOR;2027 LigaPro Serie A;2027 Copa de Primera;2027 Liga 1 (Peru);2027 Liga AUF Uruguaya;2027 Liga FUTVE;2027 CONCACAF Champions Cup;2027 Copa Argentina;2027 CONCACAF W Champions Cup").split(';')

    @Test fun asPaginasDe2027TemONomeEsperado() {
        val day = d("2027-01-05"); val year = Cups.all.filter { !it.winter && it.every == 1 && !it.rare }.map { Edition(it, 2027) } + ed("copa-feminina", 2027)
        val there = year.filter { e -> e.pages.any { it in real } }.map { it.cup.id }
        assertEquals("só estes ainda não tinham página em dezembro", setOf("feminino", "sul-sudeste", "verde", "paraibano", "roraimense"), year.map { it.cup.id }.toSet() - there.toSet())
        for (e in year) { val hit = Turn.find(e, real); assertEquals("${e.cup.id}: a procura pelo nome acha a mesma página, e nenhuma outra", e.pages.firstOrNull { it in real }, hit) }
        assertTrue(year.all { e -> e.cup.editions(day).contains(e) })
    }

    @Test fun aPaginaComOutroNomeEhAchada() {
        fun find(id: String, year: Int, vararg t: String) = Turn.find(ed(id, year), t.toList())
        assertEquals("Campeonato Paraense de Futebol de 2027 - Primeira Divisão", find("paraense", 2027, "Campeonato Paraense de Futebol de 2027 - Série A2", "Campeonato Paraense de Futebol de 2027 - Primeira Divisão", "Campeonato Paraense de Futebol Feminino de 2027"))
        assertEquals("Campeonato Maranhense de Futebol Masculino de 2026", find("maranhense", 2026, "Campeonato Maranhense de Futebol Masculino de 2026")); assertEquals("Campeonato Mineiro de Futebol de 2027 – Primeira Divisão", find("mineiro", 2027, "Campeonato Mineiro de Futebol de 2027 – Módulo II", "Campeonato Mineiro de Futebol de 2027 – Primeira Divisão"))
        assertEquals("Copa do Nordeste de 2027", find("nordeste", 2027, "Copa do Nordeste de 2027")); assertEquals("Copa Libertadores de 2027", find("libertadores", 2027, "Copa Libertadores de 2027")); assertEquals("Liga dos Campeões da UEFA de 2027/28", find("champions", 2027, "Final da Liga dos Campeões da UEFA de 2027–28", "Liga dos Campeões Feminina da UEFA de 2027–28", "Liga dos Campeões da UEFA de 2027/28"))
        assertEquals("Campeonato Carioca de Futebol de 2027–28", find("carioca", 2028, "Campeonato Carioca de Futebol de 2027–28", "Campeonato Carioca de Futebol de 2027")); assertEquals("2027–28 Serie A", find("italia", 2027, "2027–28 Serie A (women)", "2027–28 Serie A", "2027–28 Serie B"))
        // O que não pode ser tomado pelo campeonato: outra divisão, o feminino, a base, a final, outro estado, outro ano.
        for ((id, t) in listOf("serie-a" to "Campeonato Brasileiro de Futebol Sub-20 de 2027 - Série A", "serie-a" to "Campeonato Brasileiro de Futebol de 2027 - Série B", "serie-a" to "Campeonato Brasileiro de Futebol Feminino de 2027", "serie-b" to "Campeonato Brasileiro de Futebol de 2027 - Série A", "serie-b" to "Campeonato Brasileiro de Futebol de 2027", "feminino" to "Campeonato Brasileiro de Futebol Feminino de 2027 - Série A2", "feminino" to "Campeonato Brasileiro de Futebol Feminino Sub-20 de 2027",
            "mineiro" to "Final do Campeonato Mineiro de Futebol de 2027 - Módulo I", "mineiro" to "Campeonato Mineiro de Futebol Feminino de 2027", "piauiense" to "Campeonato Piauiense de Futebol de 2027 - Segunda Divisão", "mato-grossense" to "Campeonato Sul-Mato-Grossense de Futebol de 2027", "paulista" to "Campeonato Paulista de Futebol de 2026", "paulista" to "Campeonato Paulista de Futebol", "libertadores" to "Copa Libertadores da América Sub-20 de 2027", "libertadores" to "Copa Libertadores da América de Futebol Feminino de 2027",
            "copa-do-brasil" to "Copa do Brasil de Futebol Feminino de 2027", "copa-do-brasil" to "Copa do Brasil de Futsal de 2027", "sul-americana" to "Recopa Sul-Americana de 2027", "supercopa" to "Supercopa do Brasil de Futebol Feminino de 2027", "intercontinental" to "Copa Intercontinental Sub-20 de 2027", "alemanha" to "2. Bundesliga de 2027–28", "inglaterra" to "Premier League Russa de 2027–28", "liga-europa" to "2027–28 UEFA Europa League qualifying")) assertNull("$id: $t", find(id, 2027, t))
    }

    @Test fun oAnoDoTitulo() {
        assertEquals(2027..2027, Turn.span("Campeonato Paulista de Futebol de 2027")); assertEquals(2026..2027, Turn.span("Campeonato Pernambucano de Futebol de 2026–27")); assertEquals(2026..2027, Turn.span("Copa de 2026-2027")); assertEquals(2099..2100, Turn.span("La Liga de 2099–00"))
        for (t in listOf("Copa Verde de Futebol", "Copa do Mundo FIFA Sub-17", "De 2014 a 2027", "Copa de 2020–27")) assertNull(t, Turn.span(t))
        assertTrue(Turn.fits(ed("pernambucano", 2027), "Campeonato Pernambucano de Futebol de 2026–27")); assertFalse("não é a de 2026", Turn.fits(ed("pernambucano", 2026), "Campeonato Pernambucano de Futebol de 2026–27")); assertFalse("o artigo geral não é uma edição", Turn.fits(ed("verde", 2027), "Copa Verde de Futebol")); assertTrue(Turn.fits(ed("champions", 2026), "Liga dos Campeões da UEFA de 2026–27")); assertFalse(Turn.fits(ed("champions", 2026), "Final da Liga dos Campeões da UEFA de 2027"))
    }

    @Test fun aPaginaCopiadaDoAnoAnteriorNaoVale() {
        val clubs = (1..6).map { Club("c$it", "C$it") }; val rows = clubs.mapIndexed { i, c -> st(c, 18 - 2 * i, 8, i + 1) }; val old = Season("paulista", "2026", tables = listOf(Standings("Grupo A", rows)))
        assertTrue("a tabela veio igual", Turn.copied(old.copy(label = "2027"), old)); assertTrue("com uma linha já trocada, também", Turn.copied(old.copy(tables = listOf(Standings("Grupo A", rows.dropLast(1) + st(Club("novo", "Novo"), 0, 0, 6)))), old))
        assertFalse("a tabela nova, com um jogo de cada, vale", Turn.copied(old.copy(tables = listOf(Standings("Grupo A", clubs.mapIndexed { i, c -> st(c, if (i < 3) 3 else 0, 1, i + 1) }))), old)); assertFalse("zerada, também", Turn.copied(idle, old))
        val at = noon; val was = Season("copa-do-brasil", "2026", games = listOf(game(p, v, at, 2, 1), game(f, v, at, 1, 0), game(v, f, at, 0, 0))); assertTrue("os placares vieram iguais", Turn.copied(was.copy(label = "2027"), was)); assertFalse("um placar repetido é acaso", Turn.copied(was.copy(games = listOf(game(p, v, at, 2, 1))), was))
        val ahead = Turn.sane(Season("paulista", "2027", games = listOf(game(p, v, noon + 5 * 86_400, 2, 1), game(f, v, noon - 86_400, 1, 0))), noon); assertEquals("jogo de daqui a cinco dias não tem placar", listOf(false, true), ahead.games.map { it.done })
    }

    @Test fun naViradaResultadoVelhoNaoAvisa() {
        val jan = Instant.parse("2027-01-10T15:00:00Z").epochSecond; val c = listOf(Cross(p, v, 1, 0)); val old = season(read = jan - 3600)
        assertTrue("placar sem data escrito em janeiro na página de 2026 é correção", Diff.results(old, old.copy(cross = c), listOf(heart), jan).isEmpty()); assertEquals("na de 2027 é notícia", 1, Diff.results(old.copy(label = "2027"), old.copy(label = "2027", cross = c), listOf(heart), jan).size)
        val dec = Instant.parse("2026-12-06T19:00:00Z").epochSecond; assertTrue("resultado de dezembro, com data", Diff.results(season(game(p, v, dec)), season(game(p, v, dec, 2, 0)), listOf(heart), jan).isEmpty())
        val g = jan - 4 * 3600; fun ids(label: String, cup: String) = Diff.results(Season(cup, label, games = listOf(game(p, v, g)), read = jan - 7200), Season(cup, label, games = listOf(game(p, v, g, 1, 0)), read = jan), listOf(heart), jan).map { it.id }
        assertEquals("2027 e 2026–27 são a mesma temporada, na página do clube e na do campeonato", ids("2027", "pernambucano"), ids("2026–27", "pernambucano")); assertFalse("o mesmo placar noutro ano é outro aviso", ids("2027", "paulista") == ids("2026", "paulista"))
        assertFalse(Diff.over("2026", Instant.parse("2027-01-02T12:00:00Z").epochSecond)); assertTrue(Diff.over("2026–27", Instant.parse("2027-08-01T12:00:00Z").epochSecond)); assertFalse(Diff.over("2026–27", jan))
    }

    @Test fun oNomeDoCampeaoVemSozinho() {
        fun champion(v: String) = read("<table class=\"infobox\"><tbody><tr><th>Período</th><td>1 a 2</td></tr><tr><th>Campeão</th><td>$v</td></tr></tbody></table>").champion
        assertEquals("IAPE", champion("IAPE 1.º título")); assertEquals("Flamengo", champion("Flamengo (9.º título)")); assertEquals("Palmeiras", champion("Palmeiras")); assertNull(champion("(?.º título)"))
    }

    @Test fun campeaoDeTurnoNaoEhCampeao() {
        val won = Standings("1º turno", listOf(st(f, 6, 2, 1).copy(mark = "C"), st(p, 0, 2, 2))); assertEquals("Flamengo", Season("x", "2026", tables = listOf(won)).champion); assertNull(Season("x", "2026", tables = listOf(won, idle.tables[0])).champion)
    }

    // ---- O catálogo e os clubes ----

    @Test fun oCatalogoNaoSeRepete() {
        assertEquals(Cups.all.size, Cups.all.map { it.id }.toSet().size); assertTrue("${Cups.all.size}", Cups.all.size >= 38)
        val day = LocalDate.of(2026, 12, 24); assertEquals(listOf("2027", "2026", "2025"), Cups.of("serie-a")!!.editions(day).map { it.label }); assertEquals(listOf("2026–27", "2025–26"), Cups.of("champions")!!.editions(day).map { it.label }); assertEquals("2025–26", Cups.of("espanha")!!.editions(LocalDate.of(2026, 5, 1)).first().label)
        assertEquals("Campeonato Brasileiro de Futebol de 2026 - Série A", Cups.of("serie-a")!!.editions(day)[1].pages.first()); assertEquals("Liga dos Campeões da UEFA de 2026–27", Cups.of("champions")!!.editions(day).first().pages.first()); assertEquals(listOf(2025), Cups.of("mundial")!!.editions(day).map { it.year })
        for (g in Cup.Group.entries) assertTrue("$g", Cups.all.any { it.group == g })
    }

    // ---- México e América do Sul: dois campeões por ano ----

    private fun english(vararg rows: String) = "<table class=\"wikitable\"><tbody><tr>" + listOf("Pos", "Team", "Pld", "W", "D", "L", "GF", "GA", "GD", "Pts", "Qualification").joinToString("") { "<th>$it</th>" } + "</tr>" + rows.joinToString("") + "</tbody></table>"
    private fun line(pos: Int, to: String, name: String, n: String, zone: String = "") = "<tr><td>$pos</td><td>${link(to, name)}</td>" + n.split(' ').joinToString("") { "<td>$it</td>" } + "<td>$zone</td></tr>"
    private fun grid(vararg cells: Pair<String, List<String>>) = "<table class=\"wikitable\"><tbody><tr><th>Home \\ Away</th>" + cells.joinToString("") { (c, _) -> "<th>${link("Club $c", c.take(3).uppercase())}</th>" } + "</tr>" + cells.joinToString("") { (c, r) -> "<tr><th>${link("Club $c", c)}</th>" + r.joinToString("") { "<td>$it</td>" } + "</tr>" } + "</tbody></table>"
    private fun turn(name: String, first: String, second: String, played: Int, score: String, scorer: String) = "<h2>Torneo $name</h2><h3>Regular phase</h3><h4>League table</h4>" + english(line(1, "Club $first", first, "$played 1 0 0 2 1 1 3", "Advance to the semi-finals"), line(2, "Club $second", second, "$played 0 0 1 1 2 -1 0")) +
        "<h4>Results</h4>" + grid(first to listOf("—", score), second to listOf(score, "—")) + "<h3>Regular season statistics</h3><table><tbody><tr><th>Rank</th><th>Player</th><th>Club</th><th>Goals</th></tr>" + (if (scorer.isEmpty()) "<tr><td>1</td><td>TBD</td><td>TBD</td><td>0</td></tr>" else "<tr><td>1</td><td>$scorer</td><td>$first</td><td>9</td></tr>") + "</tbody></table>" +
        "<h3>Final phase</h3><h4>Finals</h4>" + (if (scorer.isEmpty()) "" else "<table><tbody><tr><th>Team 1</th><th>Agg.</th><th>Team 2</th><th>1st leg</th><th>2nd leg</th></tr><tr><td>${link("Club $first", first)}</td><td>3–1</td><td>${link("Club $second", second)}</td><td>1–0</td><td>2–1</td></tr></tbody></table>")
    private val info = "<table class=\"infobox\"><tbody><tr><th>Champions</th><td>Apertura: Toluca (12th title)<br>Clausura: Cruz Azul (10th title)</td></tr><tr><th>Champions Cup</th><td>León</td></tr><tr><th>Matches</th><td>306</td></tr><tr><th>Relegated</th><td>Estudiantes (RC)</td></tr></tbody></table>"
    private val sum = "<h2>Aggregate tables</h2><h3>2026 aggregate table</h3>" + english(line(1, "Club Toluca", "Toluca", "34 9 0 0 9 1 8 27"), line(2, "Club Cruz Azul", "Cruz Azul", "34 8 0 0 8 1 7 24"))

    @Test fun oTurnoQueValeVemNaFrente() {
        val s = read(info + turn("Apertura", "Toluca", "Cruz Azul", 1, "2–1", "Paulinho") + turn("Clausura", "Cruz Azul", "Toluca", 1, "0–0", "João Pedro") + sum, winter = true)
        assertEquals(listOf("Clausura", "Classificação geral · 2026", "Apertura"), s.tables.map { it.title }); assertTrue(s.halves)
        assertEquals("cada turno tem a sua chave, a mais nova antes", listOf("Clausura · Final", "Apertura · Final"), s.ties.map { it.phase }); assertEquals("a mesma final, trocada, não se confunde", listOf(1, 1), s.ties.map { it.ahead })
        assertEquals("a artilharia é a do turno mais novo", "João Pedro", s.scorers.single().name)
        assertEquals("os dois turnos são de ida e volta: ficam os resultados do que vale", listOf(0, 0), s.cross.map { it.homeGoals }); assertEquals(2, s.cross.size)
        assertEquals("Cruz Azul (Clausura)", s.champion); assertEquals("Cruz Azul (Clausura)\nToluca (Apertura)", s.facts["campeao"]); assertEquals("306", s.facts["partidas"]); assertEquals("a sigla que separa dois clubes de mesmo nome fica", "Estudiantes (RC)", s.facts["rebaixados"])
    }

    @Test fun oTurnoQueNaoComecouFicaPorUltimo() {
        val s = read(turn("Apertura", "Toluca", "Cruz Azul", 1, "2–1", "Paulinho") + turn("Clausura", "Cruz Azul", "Toluca", 0, "", "") + sum, winter = true)
        assertEquals(listOf("Apertura", "Classificação geral · 2026", "Clausura"), s.tables.map { it.title }); assertEquals("Paulinho", s.scorers.single().name); assertEquals(2, s.cross.size); assertNull("ninguém é campeão do ano no meio dele", s.champion)
    }

    @Test fun zonasEDecisaoDoAno() {
        val groups = "<h2>Torneo Clausura</h2><h3>Group stage</h3><h4>Zone A</h4>" + english(line(1, "Club A", "Alfa", "1 1 0 0 2 1 1 3"), line(2, "Club B", "Beta", "1 0 0 1 1 2 -1 0")) + "<h4>Zone B</h4>" + english(line(1, "Club C", "Gama", "1 1 0 0 2 1 1 3"), line(2, "Club D", "Delta", "1 0 0 1 1 2 -1 0"))
        val end = "<h2>Championship playoff</h2><h3>Finals</h3><table><tbody><tr><th>Team 1</th><th>Agg.</th><th>Team 2</th></tr><tr><td>${link("Club A", "Alfa")}</td><td>3–1</td><td>${link("Club C", "Gama")}</td></tr></tbody></table>"
        val s = read(groups + end); assertEquals(listOf("Clausura · Grupo A", "Clausura · Grupo B"), s.tables.map { it.title }); assertEquals("Final", s.ties.single().phase)
        val seeds = read("<h2>Semi-finals</h2>" + english(line(1, "Club A", "Alfa", "1 1 0 0 2 1 1 3"), line(2, "Club B", "Beta", "1 0 0 1 1 2 -1 0"))); assertTrue("a lista dos cabeças de chave não é classificação", seeds.tables.isEmpty())
    }

    @Test fun osPaisesVizinhosEOMexico() {
        for (id in listOf("argentina", "bolivia", "chile", "colombia", "equador", "paraguai", "peru", "uruguai", "venezuela")) { val c = Cups.of(id)!!; assertEquals(Cup.Group.SOUTH, c.group); assertTrue(c.english); assertTrue(c.where.isNotEmpty()); assertTrue(Turn.fits(Edition(c, 2027), Edition(c, 2027).pages[0])) }
        val mx = Edition(Cups.of("mexico")!!, 2026); assertEquals(listOf("2026–27 Liga MX season"), mx.pages); assertEquals(listOf("Apertura 2026 Liga MX final phase", "Clausura 2027 Liga MX final phase"), mx.games)
        assertTrue(mx.games.all { Turn.extra(mx, it) }); assertFalse("a do ano passado não serve", Turn.extra(mx, "Clausura 2025 Liga MX final phase")); assertFalse(Turn.fits(mx, mx.games[0]))
        assertEquals("mexico", Cups.named("Liga MX")!!.id); assertEquals("mexico-feminino", Cups.named("Liga MX Femenil")!!.id); assertNull("Apertura há em sete países: sozinho, não diz de qual se fala", Cups.named("Torneo Apertura"))
        assertEquals("peru", Cups.named("Liga 1 (Peru)")!!.id); assertEquals("franca", Cups.named("Ligue 1")!!.id); assertEquals("concacaf", Cups.named("CONCACAF Champions Cup")!!.id); assertEquals("champions", Cups.named("UEFA Champions League")!!.id)
    }

    @Test fun cadaClubeTemCoresELetras() {
        val b = Badges.popular; assertEquals(b.size, b.map { it.id }.toSet().size); assertEquals("FLA", Badges.of("Flamengo").letters); assertEquals("Sao Paulo sem acento é o mesmo", Badges.of("São Paulo").one, Badges.of("Sao Paulo").one)
        for (n in listOf("Clube Inventado", "FC X", "", "1º de Maio")) assertTrue(n, Badges.of(n).letters.length <= 3); assertTrue(b.all { Badges.of(it.name).letters.length in 2..3 })
    }

    @Test fun oTimeEhReconhecido() {
        assertTrue(heart.isIt(Club("se palmeiras", "Palmeiras"))); assertFalse("o time feminino é outro", heart.isIt(Club("sociedade esportiva palmeiras (futebol feminino)", "Palmeiras"))); assertFalse("há muitos com este nome", Team("nacional futebol clube (amazonas)", "Nacional").isIt(Club("club nacional de football", "Nacional")))
        val hits = listOf("2026 São Paulo Grand Prix", "2026 São Paulo FC (women) season", "2026 São Paulo FC season", "2026 SE Palmeiras season"); assertEquals("2026 São Paulo FC season", com.fglauncher.app.football.FootballRepo.pick(hits, "2026", listOf("São Paulo", "São Paulo FC"))); assertNull(com.fglauncher.app.football.FootballRepo.pick(hits, "2027", listOf("São Paulo")))
    }

    // ---- O placar ao vivo, pronto para uma versão futura ----

    @Test fun oPlacarAoVivo() {
        fun read(h: Int, a: Int, st: String, min: Int = 30) = LiveRead.games(Json.parseToJsonElement("""{"v":1,"matches":[{"id":"1","cup":"Paulista","t":1,"st":"$st","min":$min,"h":"Palmeiras","a":"Santos","hs":$h,"as":$a,"ev":[{"m":"31","x":"GOAL","s":"h","p":"Fulano"},{"m":"32","x":"CARD","s":"h","p":"B"}]},{"id":2},{"id":"3","h":"A","a":"B","hs":99}]}"""))
        val none = read(0, 0, "NS"); val on = read(0, 0, "LIVE"); val goal = read(1, 0, "LIVE", 31); assertEquals("o jogo sem times é deixado de lado", 2, on.size); assertEquals("placar impossível vira zero", 0, on[1].homeGoals)
        val t = listOf(heart); assertTrue(LiveRead.news(null, goal, t).isEmpty()); assertEquals(Alert.Kind.START, LiveRead.news(none, on, t).single().kind); val g = LiveRead.news(on, goal, t).single(); assertEquals(Alert.Kind.GOAL, g.kind); assertEquals("1 × 0", g.score); assertEquals("Fulano, 31", g.phase)
        assertTrue("gol anulado não avisa", LiveRead.news(goal, on, t).isEmpty()); assertEquals(Alert.Kind.OVER, LiveRead.news(goal, read(1, 0, "FT", 90), t).single().kind); assertTrue(LiveRead.news(on, goal, listOf(Team("x", "Flamengo"))).isEmpty()); assertNotNull(on.first { it.has(heart) })
    }

    // ---- As páginas em espanhol e os clubes de fora ----

    private fun tabla(n: Int, vararg r: String) = "<table class=\"wikitable\"><tr><th colspan=\"6\">Fecha $n</th></tr><tr><th>Local</th><th>Resultado</th><th>Visitante</th><th>Estadio</th><th>Fecha</th><th>Hora</th></tr>" + r.joinToString("") { x -> val c = x.split('|'); "<tr><td><a href=\"/wiki/${c[0]}\" title=\"${c[0]}\">${c[0]}</a></td><td>${c[1]}</td><td><a href=\"/wiki/${c[2]}\" title=\"${c[2]}\">${c[2]}</a></td><td>${c[3]}</td><td>${c[4]}</td><td>${c[5]}</td></tr>" } + "</table>"

    @Test fun asRodadasDaPaginaEmEspanhol() {
        val html = "<h2>Torneo Apertura</h2><h3>Resultados</h3>" + tabla(1, "Peñarol|2:1|Nacional|Campeón del Siglo|7 de febrero|21:30") + tabla(2, "Nacional|Postergado|Cerro|Gran Parque Central|14 de febrero|19:00")
        val s = WikiRead(html, java.time.LocalDate.of(2026, 1, 1), java.time.LocalDate.of(2026, 12, 31), java.time.ZoneId.of("America/Montevideo"), spanish = true).season("uruguai", "2026", "Liga")
        assertEquals(2, s.games.size); val a = s.games[0]; assertEquals("Apertura · 1ª rodada", a.phase); assertEquals(2, a.homeGoals); assertEquals(1, a.awayGoals); assertEquals("2026-02-07", a.day); assertEquals("Campeón del Siglo", a.place)
        assertEquals("a hora é a de lá", java.time.ZonedDateTime.of(2026, 2, 7, 21, 30, 0, 0, java.time.ZoneId.of("America/Montevideo")).toEpochSecond(), a.at)
        assertEquals(null, s.games[1].homeGoals); assertEquals("Adiado", s.games[1].note); assertEquals("Apertura · 2ª rodada", s.games[1].phase)
    }

    @Test fun osHomonimosNaoSeMisturam() {
        val quem = Latin.all.filter { it.team.name == "Barcelona" || it.team.name == "Nacional" || it.team.name == "River Plate" }; assertTrue("$quem", quem.size >= 5)
        assertEquals("cada um com o seu número", Latin.all.size, Latin.all.map { it.team.id }.toSet().size); assertTrue("todos num campeonato que existe", Latin.all.all { Cups.of(it.cup) != null })
        val eq = quem.first { it.cup == "equador" }; val es = Badges.popular.first { it.name == "Barcelona" }; assertFalse("o de Guayaquil não é o da Espanha", eq.team.isIt(Club(es.id, es.name))); assertFalse(es.isIt(Club(eq.team.id, eq.team.name))); assertTrue(eq.team.isIt(Club(eq.team.id, eq.team.name)))
        val nac = quem.filter { it.team.name == "Nacional" }; for (a in nac) for (b in nac) assertEquals("${a.cup} e ${b.cup}", a.cup == b.cup, a.team.isIt(Club(b.team.id, b.team.name)))
    }

    @Test fun aTemporadaDaAmericaCentral() {
        val e = Edition(Cups.of("honduras")!!, 2026); assertEquals(listOf("Torneo Apertura 2026 (Honduras)"), e.pages); assertEquals(listOf("Torneo Clausura 2027 (Honduras)"), e.rounds); assertEquals("2026–27", e.label); assertEquals("Liga Dominicana de Fútbol 2026-27", Edition(Cups.of("dominicana")!!, 2026).pages.single())
        assertTrue(Turn.fits(e, "Torneo Apertura 2026 (Honduras)")); assertFalse("o Clausura do mesmo ano é da temporada de antes", Turn.fits(e, "Torneo Clausura 2026 (Honduras)"))
        fun half(n: String, w: String) = Season("honduras", "2026–27", tables = listOf(Standings(n, listOf(Standing(1, Club(w, w), 30, 16, 9, 3, 4, 20, 10)))), facts = mapOf("campeao" to "$w ($n)"))
        val s = Turn.join(half("Apertura", "olimpia"), half("Clausura", "motagua")); assertEquals("o turno novo vem na frente", listOf("Clausura", "Apertura"), s.tables.map { it.title }); assertEquals("motagua (Clausura)\nolimpia (Apertura)", s.facts["campeao"])
    }
}
