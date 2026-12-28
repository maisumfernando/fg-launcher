package com.fglauncher.app.football

import kotlinx.serialization.Serializable
import java.text.Normalizer
import java.time.LocalDate

/** Um clube. [id] é o nome do artigo dele, sem acentos nem maiúsculas: não muda de um campeonato para outro, e o nome à vista muda. */
@Serializable
data class Club(val id: String, val name: String) {
    companion object {
        private val marks = Regex("\\p{Mn}+")
        fun key(title: String): String = marks.replace(Normalizer.normalize(title.replace('_', ' ').trim(), Normalizer.Form.NFD), "").lowercase()
    }
}

/** Uma linha da classificação. [zone] é o que aquela posição vale, como "Fase de grupos da Copa Libertadores"; [mark] é C de campeão, R de rebaixado. */
@Serializable
data class Standing(val pos: Int, val club: Club, val points: Int, val played: Int, val won: Int, val drawn: Int, val lost: Int, val goals: Int, val against: Int, val zone: String = "", val mark: String = "") {
    val balance: Int get() = goals - against
    /** De cada cem pontos em disputa, quantos ficaram. Nulo para quem ainda não jogou. */
    val rate: Int? get() = if (played == 0) null else Math.round(points * 100f / (played * 3)).coerceIn(0, 100)
}

@Serializable
data class Standings(val title: String, val rows: List<Standing>)

/** Um gol. [minute] é como a súmula escreve, por exemplo "90+3". */
@Serializable
data class Goal(val who: String, val minute: String, val home: Boolean, val own: Boolean = false, val penalty: Boolean = false)

/**
 * Um jogo. [day] é ano-mês-dia; [at] é o instante do apito, em segundos, e só existe quando a hora já foi marcada. Sem placar, o
 * jogo ainda não aconteceu. [shootHome] e [shootAway] são os pênaltis depois do empate.
 */
@Serializable
data class Game(
    val home: Club, val away: Club, val phase: String = "", val leg: String = "", val day: String = "", val at: Long = 0,
    val homeGoals: Int? = null, val awayGoals: Int? = null, val shootHome: Int? = null, val shootAway: Int? = null,
    val goals: List<Goal> = emptyList(), val place: String = "", val note: String = "",
    /** Só nos jogos ao vivo: o minuto, ou "HT" no intervalo. Vazio quando não está acontecendo. */
    val clock: String = "",
) {
    val done: Boolean get() = homeGoals != null && awayGoals != null && clock.isEmpty()
    val live: Boolean get() = clock.isNotEmpty()
    val key: String get() = "${home.id}|${away.id}|$phase|$leg"
    val date: LocalDate? get() = runCatching { LocalDate.parse(day) }.getOrNull()
    fun has(club: String) = home.id == club || away.id == club
    /** 1 se [club] venceu, 0 no empate, -1 se perdeu; nulo sem placar. Nos pênaltis, o jogo em si continua empatado. */
    fun outcome(club: String): Int? { val h = homeGoals ?: return null; val a = awayGoals ?: return null; if (!done) return null; return if (home.id == club) h.compareTo(a) else a.compareTo(h) }
}

/** Um confronto de mata-mata, com um jogo só ou com ida e volta. [ahead] é 1 ou 2 para quem passou, e 0 enquanto não se sabe. */
@Serializable
data class Tie(val phase: String, val one: Club, val two: Club, val total: String = "", val legs: List<String> = emptyList(), val ahead: Int = 0)

@Serializable
data class Scorer(val pos: Int, val name: String, val club: String, val goals: Int)

/** Um resultado da tabela cruzada, que diz quem recebeu quem e o placar, mas não o dia. */
@Serializable
data class Cross(val home: Club, val away: Club, val homeGoals: Int, val awayGoals: Int)

/** Quem transmite, e o quê. */
@Serializable
data class Air(val name: String, val what: String)

/** Tudo o que se sabe de uma edição de um campeonato. */
@Serializable
data class Season(
    val cup: String, val label: String, val page: String = "",
    val tables: List<Standings> = emptyList(), val games: List<Game> = emptyList(), val ties: List<Tie> = emptyList(),
    val scorers: List<Scorer> = emptyList(), val assists: List<Scorer> = emptyList(), val cross: List<Cross> = emptyList(),
    /** A posição de cada clube no fim de cada rodada. */
    val climb: Map<String, List<Int>> = emptyMap(),
    val air: List<Air> = emptyList(),
    /** Os números do quadro da página: campeão, período, gols, maior goleada. */
    val facts: Map<String, String> = emptyMap(),
    /** Quando a página mudou lá, e quando foi lida aqui, em segundos. */
    val changed: String = "", val read: Long = 0,
    /** O nome do artigo de cada clube, como a Wikipédia escreve: é por ele que se acha o clube em outro idioma. */
    val articles: Map<String, String> = emptyMap(),
) {
    val started: Boolean get() = tables.any { t -> t.rows.any { it.played > 0 } } || games.any { it.done } || ties.any { t -> t.total.any(Char::isDigit) }
    val empty: Boolean get() = tables.isEmpty() && games.isEmpty() && ties.isEmpty() && scorers.isEmpty()
    /** Um campeonato de dois campeões por ano, como o Apertura e o Clausura. A primeira tabela é sempre a do turno que vale agora. */
    val halves: Boolean get() = tables.any { WikiRead.turnOf(it.title) > 0 }
    /** O campeão: o que o quadro da página diz ou, sem ele, o marcado na tabela. Com uma fase inteira por jogar, essa marca é só de quem venceu um turno. */
    val champion: String? get() = facts["campeao"]?.lines()?.first()?.ifBlank { null } ?: if (halves || tables.any { t -> t.rows.all { it.played == 0 } }) null else tables.firstNotNullOfOrNull { t -> t.rows.firstOrNull { 'C' in it.mark }?.club?.name }

    val clubs: List<Club> get() = (tables.flatMap { t -> t.rows.map { it.club } } + games.flatMap { listOf(it.home, it.away) } + ties.flatMap { listOf(it.one, it.two) }).distinctBy { it.id }
    fun row(club: String): Pair<Standings, Standing>? = tables.firstNotNullOfOrNull { t -> t.rows.firstOrNull { it.club.id == club }?.let { t to it } }
    fun gamesOf(club: String): List<Game> = games.filter { it.has(club) }

    /** As últimas cinco partidas com data, da mais antiga para a mais nova: 1, 0 ou -1. */
    fun form(club: String): List<Int> = games.filter { it.has(club) && it.done && it.day.isNotEmpty() }.sortedWith(compareBy({ it.day }, { it.at })).takeLast(5).mapNotNull { it.outcome(club) }

    /** Vitórias, empates e derrotas em casa ([home]) ou fora, pela tabela cruzada ou, sem ela, pelos jogos. */
    fun record(club: String, home: Boolean): Triple<Int, Int, Int> {
        val all = if (cross.isNotEmpty()) cross.filter { (if (home) it.home.id else it.away.id) == club }.map { if (home) it.homeGoals.compareTo(it.awayGoals) else it.awayGoals.compareTo(it.homeGoals) }
        else games.filter { (if (home) it.home.id else it.away.id) == club }.mapNotNull { it.outcome(club) }
        return Triple(all.count { it > 0 }, all.count { it == 0 }, all.count { it < 0 })
    }

    /** Todo resultado que existe, com a chave que o identifica: é a diferença entre duas leituras que gera um aviso. */
    fun results(): Map<String, Score> {
        val out = LinkedHashMap<String, Score>()
        cross.forEach { out["x|${it.home.id}|${it.away.id}"] = Score(it.home, it.away, it.homeGoals, it.awayGoals) }
        games.filter { it.done }.forEach { out["x|${it.home.id}|${it.away.id}".takeIf { k -> cross.isNotEmpty() && k in out } ?: it.key] = Score(it.home, it.away, it.homeGoals!!, it.awayGoals!!, it.shootHome, it.shootAway, it.phase, it) }
        return out
    }
}

@Serializable
data class Score(val home: Club, val away: Club, val homeGoals: Int, val awayGoals: Int, val shootHome: Int? = null, val shootAway: Int? = null, val phase: String = "", val game: Game? = null) {
    fun has(club: String) = home.id == club || away.id == club
    val text: String get() = "$homeGoals × $awayGoals" + if (shootHome != null && shootAway != null) " ($shootHome × $shootAway)" else ""
}

/** O clube que a pessoa escolheu. [article] é o nome do artigo dele, que serve para achar a página da temporada; [cup], o campeonato nacional, quando se sabe qual é. */
@Serializable
data class Team(val id: String, val name: String, val article: String = "", val cup: String = "") {
    /** O mesmo clube pode estar com outro endereço noutra página; o nome igual vale, a não ser nos que se repetem pelo mundo. */
    fun isIt(c: Club): Boolean { if (c.id == id) return true; val n = Club.key(c.name); return n == Club.key(name) && n !in SHARED && women(c.id) == women(id) }
    private fun women(id: String) = "feminin" in id || "femen" in id || "women" in id
    /** Nomes que mais de um clube usa pelo mundo: neles, só o endereço diz qual é. */
    companion object { internal val SHARED = setOf("nacional", "guarani", "america", "santa cruz", "sao jose", "independiente", "atletico", "racing", "river plate", "libertad", "barcelona", "everton", "internacional", "operario", "confianca", "vitoria", "portuguesa", "santa fe", "liverpool", "nacional-am", "universidad catolica", "olimpia", "san lorenzo", "union", "huracan", "platense", "alianza", "juventud", "universitario", "san martin", "talleres", "zamora", "victoria", "leon", "estudiantes", "municipal", "cerro", "aurora", "san jose", "real espana", "wanderers", "defensor", "progreso", "deportivo cuenca", "central cordoba", "sarmiento", "junior", "santos", "bolivar", "delfin", "atlas", "racing club", "fortaleza", "portuguesa", "caracas", "sport", "cerro porteno", "sporting", "platense", "san carlos", "san marcos", "san francisco", "san pedro", "aguila", "inter", "comunicaciones") }
}
