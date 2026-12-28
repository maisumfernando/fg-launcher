package com.fglauncher.app.football

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Um aviso que vale a pena dar: o que aconteceu, e com quem. */
data class Alert(val kind: Kind, val home: String, val away: String, val score: String, val phase: String, val cup: String, val id: String, val homeId: String = "", val awayId: String = "") { enum class Kind { RESULT, START, GOAL, OVER } }

/** O que mudou entre duas leituras do mesmo campeonato, e o que está para começar. Só contas: quem busca e quem avisa ficam de fora. */
object Diff {
    private const val DAY = 86_400L
    /** Um jogo inteiro, com o intervalo e os acréscimos. */
    const val LENGTH = 115 * 60L

    /**
     * Os resultados novos dos clubes de [teams]. Um resultado antigo que só agora foi escrito não é novidade: com a data, vale o que
     * aconteceu nos últimos dois dias; sem ela, só quando a leitura anterior é recente e chegaram poucos de uma vez.
     */
    fun results(old: Season?, new: Season, teams: List<Team>, now: Long): List<Alert> {
        if (old == null || teams.isEmpty()) return emptyList()
        val before = old.results(); val fresh = ArrayList<Alert>()
        for ((k, s) in new.results()) {
            if (k in before || teams.none { it.isIt(s.home) || it.isIt(s.away) }) continue
            val g = s.game
            val ok = if (g != null && g.day.isNotEmpty()) recent(g, now) && !running(g, now) else now - old.read < 3 * DAY && !over(new.label, now)
            if (ok) fresh += Alert(Alert.Kind.RESULT, s.home.name, s.away.name, s.text, s.phase, new.cup, "r|${new.cup}|${new.label.takeLast(2)}|${pair(s.home.id, s.away.id)}|${s.text}", s.home.id, s.away.id)
        }
        return if (fresh.size > 3 * teams.size) emptyList() else fresh.distinctBy { it.id }
    }

    private fun pair(a: String, b: String) = "$a|$b"

    /** A temporada desse nome já acabou: o que se escreve nela agora é correção, e não jogo de ontem. */
    internal fun over(label: String, now: Long): Boolean {
        val years = Turn.span(label) ?: return false; val day = Instant.ofEpochSecond(now).atZone(ZoneId.systemDefault()).toLocalDate()
        return day > (if (years.first == years.last) LocalDate.of(years.last, 12, 31) else LocalDate.of(years.last, 6, 30)).plusDays(3)
    }

    fun recent(g: Game, now: Long): Boolean {
        val end = if (g.at > 0) g.at else g.date?.atStartOfDay(ZoneId.of("America/Sao_Paulo"))?.toEpochSecond() ?: return false
        return now - end in -DAY..(3 * DAY)
    }

    /** O placar foi escrito enquanto o jogo ainda corre: é parcial, e não resultado. */
    fun running(g: Game, now: Long) = g.at > 0 && now in g.at until g.at + LENGTH

    /** Os jogos dos clubes de [teams] que começam dentro de [ahead] segundos. */
    fun starting(games: List<Game>, teams: List<Team>, now: Long, ahead: Long = 15 * 60): List<Alert> =
        games.filter { g -> g.at > 0 && !g.done && teams.any { it.isIt(g.home) || it.isIt(g.away) } && g.at - now in 0..ahead }.distinctBy { pair(it.home.id, it.away.id) + it.day }
            .map { Alert(Alert.Kind.START, it.home.name, it.away.name, "", it.phase, "", "c|${pair(it.home.id, it.away.id)}|${it.day}", it.home.id, it.away.id) }

    /** O próximo jogo de um clube, e o último. */
    fun next(games: List<Game>, team: Team, now: Long): Game? { val today = day(now); return games.filter { (team.isIt(it.home) || team.isIt(it.away)) && !it.done && it.day.isNotEmpty() && it.note.isEmpty() && (if (it.at > 0) it.at + LENGTH > now else it.day >= today) }.minByOrNull { if (it.at > 0) it.at else stamp(it) } }
    fun last(games: List<Game>, team: Team): Game? = games.filter { (team.isIt(it.home) || team.isIt(it.away)) && it.done && it.day.isNotEmpty() }.maxByOrNull { if (it.at > 0) it.at else stamp(it) }

    fun stamp(g: Game): Long = if (g.at > 0) g.at else g.date?.atTime(23, 59)?.atZone(ZoneId.systemDefault())?.toEpochSecond() ?: 0
    private fun day(now: Long) = Instant.ofEpochSecond(now).atZone(ZoneId.systemDefault()).toLocalDate().toString()

    /** Junta jogos de duas fontes: o mesmo mandante, o mesmo visitante e dias vizinhos são o mesmo jogo, e fica o que diz mais. */
    fun merge(one: List<Game>, two: List<Game>): List<Game> {
        if (two.isEmpty()) return one
        val out = ArrayList(one); val at = HashMap<String, MutableList<Int>>()
        out.forEachIndexed { i, g -> at.getOrPut(pair(g.home.id, g.away.id)) { ArrayList() } += i }
        for (g in two) {
            val i = at[pair(g.home.id, g.away.id)]?.firstOrNull { close(out[it], g) }
            if (i == null) { at.getOrPut(pair(g.home.id, g.away.id)) { ArrayList() } += out.size; out += g } else out[i] = best(out[i], g)
        }
        return out
    }

    private fun close(a: Game, b: Game): Boolean { val x = a.date; val y = b.date; return x == null || y == null || Math.abs(x.toEpochDay() - y.toEpochDay()) <= 2 }

    private fun best(a: Game, b: Game): Game {
        val c = if (a.homeGoals == null && b.homeGoals != null) b else a; val d = if (c === a) b else a
        return c.copy(home = a.home, away = a.away, phase = a.phase.ifEmpty { b.phase }, leg = a.leg.ifEmpty { b.leg }, day = c.day.ifEmpty { d.day }, at = if (c.at > 0) c.at else d.at, goals = if (c.goals.size >= d.goals.size) c.goals else d.goals, place = c.place.ifEmpty { d.place }, shootHome = c.shootHome ?: d.shootHome, shootAway = c.shootAway ?: d.shootAway)
    }

    /** Troca o nome e o endereço dos clubes de uma temporada lida noutro idioma pelos daqui. */
    fun rename(s: Season, to: (Club) -> Club): Season = s.copy(
        tables = s.tables.map { t -> t.copy(rows = t.rows.map { it.copy(club = to(it.club)) }) }, games = s.games.map { it.copy(home = to(it.home), away = to(it.away)) },
        ties = s.ties.map { it.copy(one = to(it.one), two = to(it.two)) }, cross = s.cross.map { it.copy(home = to(it.home), away = to(it.away)) },
        climb = s.climb.mapKeys { to(Club(it.key, "")).id }, scorers = s.scorers.map { x -> x.copy(club = to(Club("", x.club)).name.ifEmpty { x.club }) }, assists = s.assists.map { x -> x.copy(club = to(Club("", x.club)).name.ifEmpty { x.club }) })
}

/** As contas que o torcedor faz de cabeça: até onde o time ainda pode ir, e como fica a tabela se os jogos que faltam derem isto ou aquilo. */
object Sums {
    /** Quantos jogos cada um faz nesta tabela. Nos pontos corridos, todos contra todos em casa e fora; nos grupos, quem diz é quem já jogou mais. */
    fun rounds(s: Season, t: Standings): Int { val n = t.rows.size; val most = t.rows.maxOf { it.played }; val full = 2 * (n - 1); val single = n - 1; return if (s.cross.isNotEmpty() && n >= 16 && s.cross.size > n * (n - 1) / 2 || n >= 18) full else if (most <= single && n <= 16) single else maxOf(full, most) }

    class Reach(val left: Int, val most: Int, val best: Int, val worst: Int)
    /** Quantos jogos faltam, o máximo de pontos, e a melhor e a pior posição ainda possíveis só pelos pontos. */
    fun reach(rows: List<Standing>, club: String, rounds: Int): Reach? {
        val me = rows.firstOrNull { it.club.id == club } ?: return null
        val left = (rounds - me.played).coerceAtLeast(0); val top = me.points + 3 * left
        fun most(r: Standing) = r.points + 3 * (rounds - r.played).coerceAtLeast(0)
        // Empate em pontos se resolve nos critérios, que só estão decididos quando os dois já jogaram tudo.
        fun settled(r: Standing) = left == 0 && r.played >= rounds
        val others = rows.filter { it.club.id != club }
        val best = 1 + others.count { it.points > top || it.points == top && settled(it) && it.pos < me.pos }
        val worst = 1 + others.count { most(it) > me.points || most(it) == me.points && !(settled(it) && it.pos > me.pos) }
        return Reach(left, top, best, worst)
    }

    /** Os jogos que faltam na tabela cruzada, na ordem dos mandantes. */
    fun missing(s: Season, t: Standings): List<Pair<Club, Club>> { val done = s.cross.mapTo(HashSet()) { it.home.id + "|" + it.away.id }; return t.rows.flatMap { h -> t.rows.filter { it.club.id != h.club.id && h.club.id + "|" + it.club.id !in done }.map { h.club to it.club } } }

    /** Os critérios de desempate mais comuns: o do Brasileirão, com as vitórias na frente, e o da Inglaterra e da Alemanha, com o saldo. */
    private val RULES: List<Comparator<Standing>> = listOf(
        compareByDescending<Standing> { it.points }.thenByDescending { it.won }.thenByDescending { it.balance }.thenByDescending { it.goals },
        compareByDescending<Standing> { it.points }.thenByDescending { it.balance }.thenByDescending { it.goals }.thenByDescending { it.won })

    /** O critério de um campeonato é o que explica a tabela dele como está. Se nenhum explica, como onde vale o confronto direto, quem empata em pontos fica na ordem de antes. */
    private fun rule(rows: List<Standing>): Comparator<Standing> = RULES.firstOrNull { r -> rows.sortedWith(r) == rows } ?: compareByDescending { it.points }

    /** A tabela com os placares imaginados somados. */
    fun simulate(rows: List<Standing>, picks: List<Cross>): List<Standing> {
        val m = LinkedHashMap<String, Standing>(); rows.forEach { m[it.club.id] = it }
        fun add(id: String, f: Int, a: Int) { val r = m[id] ?: return; val w = f > a; val d = f == a; m[id] = r.copy(points = r.points + if (w) 3 else if (d) 1 else 0, played = r.played + 1, won = r.won + if (w) 1 else 0, drawn = r.drawn + if (d) 1 else 0, lost = r.lost + if (f < a) 1 else 0, goals = r.goals + f, against = r.against + a) }
        for (p in picks) { add(p.home.id, p.homeGoals, p.awayGoals); add(p.away.id, p.awayGoals, p.homeGoals) }
        // As zonas são das posições, e não dos clubes: cada um passa a ter a do lugar em que ficou.
        return m.values.sortedWith(rule(rows)).mapIndexed { i, r -> r.copy(pos = rows[i].pos, zone = rows[i].zone, mark = "") }
    }
}
