package com.fglauncher.app

import com.fglauncher.app.football.Alert
import com.fglauncher.app.football.Badges
import com.fglauncher.app.football.Club
import com.fglauncher.app.football.Cross
import com.fglauncher.app.football.Cup
import com.fglauncher.app.football.Cups
import com.fglauncher.app.football.Diff
import com.fglauncher.app.football.Game
import com.fglauncher.app.football.LiveRead
import com.fglauncher.app.football.Season
import com.fglauncher.app.football.Standing
import com.fglauncher.app.football.Standings
import com.fglauncher.app.football.Sums
import com.fglauncher.app.football.Team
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

    // ---- O catálogo e os clubes ----

    @Test fun oCatalogoNaoSeRepete() {
        assertEquals(Cups.all.size, Cups.all.map { it.id }.toSet().size); assertTrue("${Cups.all.size}", Cups.all.size >= 38)
        val day = LocalDate.of(2026, 12, 24); assertEquals(listOf("2027", "2026", "2025"), Cups.of("serie-a")!!.editions(day).map { it.label }); assertEquals(listOf("2026–27", "2025–26"), Cups.of("champions")!!.editions(day).map { it.label }); assertEquals("2025–26", Cups.of("espanha")!!.editions(LocalDate.of(2026, 5, 1)).first().label)
        assertEquals("Campeonato Brasileiro de Futebol de 2026 - Série A", Cups.of("serie-a")!!.editions(day)[1].pages.first()); assertEquals("Liga dos Campeões da UEFA de 2026–27", Cups.of("champions")!!.editions(day).first().pages.first()); assertEquals(listOf(2025), Cups.of("mundial")!!.editions(day).map { it.year })
        for (g in Cup.Group.entries) assertTrue("$g", Cups.all.any { it.group == g })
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
}
