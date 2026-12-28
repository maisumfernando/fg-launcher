package com.fglauncher.app.football

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** O dia e a hora em que o futebol acredita estar. Só os testes mexem no relógio, para viver a virada do ano sem esperar por ela. */
internal object Moment {
    @Volatile var clock: () -> Long = { System.currentTimeMillis() / 1000 }
    fun now(): Long = clock()
    fun today(): LocalDate = Instant.ofEpochSecond(now()).atZone(ZoneId.systemDefault()).toLocalDate()
}

/**
 * A passagem de uma temporada para a outra: que edição se mostra, quais se conferem, e que página é a de cada ano. Só contas: quem
 * busca é o [FootballRepo].
 */
object Turn {
    /** Quantos dias antes de começar a edição nova passa a ser lida, para a estreia dela já estar entre os próximos jogos. */
    private const val EARLY = 20L

    /**
     * A edição que se mostra primeiro: a mais nova que já teve jogo. Enquanto a do ano novo não tem nenhum, fica a que acabou, com o
     * campeão e a tabela final. Uma que ainda não foi lida só vem na frente quando não há outra para mostrar.
     */
    fun current(all: List<Edition>, today: LocalDate, opens: (Edition) -> LocalDate, season: (Edition) -> Season?): Edition? {
        val open = all.filter { !opens(it).isAfter(today) }
        return open.firstOrNull { season(it)?.started == true } ?: open.firstOrNull { season(it) == null } ?: open.firstOrNull() ?: all.lastOrNull()
    }

    /** As edições a conferir: a que se mostra e as mais novas, que podem tomar o lugar dela a qualquer jogo. */
    fun watched(all: List<Edition>, today: LocalDate, opens: (Edition) -> LocalDate, season: (Edition) -> Season?): List<Edition> {
        val now = current(all, today, opens, season) ?: return emptyList()
        return listOf(now) + all.takeWhile { it != now }.filter { !opens(it).isAfter(today.plusDays(EARLY)) }
    }

    /**
     * A página de um ano novo às vezes nasce como cópia da do ano anterior, ainda com os resultados velhos. Isso não é um campeonato
     * que começou: quando a maior parte do que ela diz é igual à da outra, ela não vale.
     */
    fun copied(new: Season, old: Season): Boolean {
        fun rows(s: Season) = s.tables.flatMap { it.rows }.filter { it.played > 0 }.map { listOf(it.club.id, it.points, it.played, it.goals, it.against) }
        fun scores(s: Season) = s.results().values.map { listOf(it.home.id, it.away.id, it.homeGoals, it.awayGoals) }.distinct()
        fun same(a: List<List<Any>>, b: List<List<Any>>, least: Int): Boolean { val known = b.toHashSet(); return a.size >= least && a.count { it in known } * 2 > a.size }
        return same(rows(new), rows(old), 4) || same(scores(new), scores(old), 3)
    }

    /** Placar em jogo que só vai acontecer daqui a dias é engano de quem escreveu, ou sobra de outra página. O jogo fica; o placar, não. */
    fun sane(s: Season, now: Long): Season {
        fun odd(g: Game) = g.done && g.day.isNotEmpty() && Diff.stamp(g) > now + 2 * 86_400
        return if (s.games.none(::odd)) s else s.copy(games = s.games.map { if (odd(it)) it.copy(homeGoals = null, awayGoals = null, shootHome = null, shootAway = null, goals = emptyList()) else it })
    }

    private val YEARS = Regex("(?<!\\d)((?:19|20)\\d{2})(?:\\s*[–—/-]\\s*(\\d{4}|\\d{2}))?(?!\\d)")
    /** Os anos que um título diz: 2027 e 2027 em "de 2027", 2026 e 2027 em "de 2026–27". Nulo quando ele não diz nenhum, ou diz dois diferentes. */
    fun span(title: String): IntRange? = spans.getOrPut(title) { read(title) ?: IntRange.EMPTY }.takeIf { !it.isEmpty() }
    /** Os títulos já entendidos: a tela pergunta pelos mesmos a cada desenho. */
    private val spans = java.util.concurrent.ConcurrentHashMap<String, IntRange>()
    private fun read(title: String): IntRange? {
        val m = YEARS.findAll(title).singleOrNull() ?: return null
        val a = m.groupValues[1].toInt(); val b = m.groupValues[2]
        val z = when (b.length) { 0 -> a; 4 -> b.toInt(); else -> (a / 100 * 100 + b.toInt()).let { if (it < a) it + 100 else it } }
        return if (z - a in 0..1) a..z else null
    }

    /** A página é mesmo a dessa edição? Um endereço que leva ao artigo geral do campeonato, ou ao de outro ano, não serve. */
    fun fits(e: Edition, title: String): Boolean { val s = span(title) ?: return false; if (e.cup.spanish && s.first == s.last) return s.first == e.year && WikiRead.half(title) == 1; return if (e.cup.winter) s.first == e.year && s.last == e.year + 1 else s.last == e.year }

    /** Uma página só de jogos também pode ser a de um turno: "Clausura 2027 Liga MX final phase" é da temporada de 2026–27. */
    fun extra(e: Edition, title: String): Boolean = fits(e, title) || e.cup.winter && WikiRead.half(title) > 0 && span(title)?.let { it.first == it.last && it.first in e.year..e.year + 1 } == true

    /** O que se escreve de muitos jeitos e não muda de que campeonato se fala. */
    private val LOOSE = setOf("de", "da", "do", "das", "dos", "futebol", "football", "uefa", "fifa", "conmebol", "masculino")
    /** Os nomes da primeira divisão. Todo o resto depois do nome do campeonato é outra coisa: feminino, sub-20, segunda divisão, final. */
    private val TOP = setOf("", "serie a", "serie a1", "modulo i", "modulo 1", "primeira divisao", "1 divisao", "divisao principal", "divisao especial")
    private val SPLIT = Regex("[^a-z0-9]+")
    private val HOLE = Regex("\\{\\w\\}")
    private fun words(s: String) = Club.key(YEARS.replace(HOLE.replace(s, " "), " ")).replace("da america", " ").split(SPLIT).filter { it.isNotEmpty() && it !in LOOSE }

    /** De uma lista de títulos, o que é a página desta edição com outro nome, como "Campeonato Paraense de Futebol de 2027 - Primeira Divisão". */
    fun find(e: Edition, titles: List<String>): String? = titles.filter { h ->
        fits(e, h) && words(h).let { w -> e.cup.pages.any { p ->
            val core = words(p.substringBefore(" - ")); val rank = words(p.substringAfter(" - ", "")).joinToString(" ")
            w.size >= core.size && w.subList(0, core.size) == core && w.drop(core.size).joinToString(" ").let { it == rank || it in TOP && rank in TOP }
        } }
    }.minByOrNull { it.length }

    /** A palavra pela qual se procuram as páginas de um campeonato: a mesma para todos os estaduais, que assim saem de uma pergunta só. */
    fun word(cup: Cup): String = words(cup.pages[0]).let { w -> w.firstOrNull { it.length > 3 } ?: w.first() }

    /** Os dois turnos de uma temporada, quando cada um tem a sua página: o segundo vem na frente assim que começa. */
    fun join(one: Season, two: Season): Season {
        val sums = two.tables.filter { it.title.startsWith(WikiRead.GENERAL) && it.rows.any { r -> r.played > 0 } }
        val tables = WikiRead.line(one.tables.filter { sums.isEmpty() || !it.title.startsWith(WikiRead.GENERAL) } + two.tables.filter { !it.title.startsWith(WikiRead.GENERAL) } + sums)
        val won = listOfNotNull(two.facts["campeao"], one.facts["campeao"]).joinToString("\n")
        return one.copy(tables = tables, games = Diff.merge(one.games, two.games), ties = one.ties + two.ties, scorers = two.scorers.ifEmpty { one.scorers }, facts = if (won.isEmpty()) one.facts else one.facts + ("campeao" to won), articles = two.articles + one.articles)
    }
}
