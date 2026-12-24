package com.fglauncher.app.football

import com.fglauncher.app.core.get
import com.fglauncher.app.core.list
import com.fglauncher.app.core.num
import com.fglauncher.app.core.str
import kotlinx.serialization.json.JsonElement

/** Um jogo que está acontecendo. [state] é NS (vai começar), LIVE, HT (intervalo), ET (prorrogação), PEN, FT (fim) ou PP (adiado). */
data class LiveGame(val id: String, val cup: String, val home: String, val away: String, val homeGoals: Int, val awayGoals: Int, val shootHome: Int?, val shootAway: Int?, val state: String, val minute: Int, val start: Long, val events: List<Goal>) {
    val on: Boolean get() = state in ON
    val over: Boolean get() = state == "FT"
    /** O que se escreve no lugar do relógio. */
    val clock: String get() = when (state) { "HT" -> "HT"; "PEN" -> "PEN"; else -> "$minute'" }
    fun has(t: Team) = same(home, t.name) || same(away, t.name)

    companion object {
        private val ON = setOf("LIVE", "HT", "ET", "PEN")
        private val twins = mapOf("athletico-pr" to "athletico paranaense", "atletico-pr" to "athletico paranaense", "atletico-mg" to "atletico mineiro", "america-mg" to "america mineiro", "atletico-go" to "atletico goianiense", "america-rn" to "america de natal", "rb bragantino" to "red bull bragantino", "bragantino" to "red bull bragantino", "vasco" to "vasco da gama", "sport recife" to "sport", "vitoria-ba" to "vitoria", "gremio novorizontino" to "novorizontino", "chapecoense-sc" to "chapecoense", "bayern munich" to "bayern de munique", "inter" to "internazionale", "atletico madrid" to "atletico de madrid", "sporting cp" to "sporting", "fc porto" to "porto")
        private fun plain(name: String): String { val n = Club.key(name).replace(Regex("[.]"), "").replace(Regex("^(?:fc|ec|sc|cr|ac|se|ca) | (?:fc|ec|sc|cr|ac|cf|saf)$"), "").trim(); return twins[n] ?: n }
        fun same(a: String, b: String) = plain(a) == plain(b)
    }
}

/** A leitura do placar ao vivo, no formato que o servidor do launcher entrega. O que vier errado é deixado de lado. */
object LiveRead {
    fun games(j: JsonElement?): List<LiveGame> = j["matches"].list.mapNotNull { m ->
        LiveGame(
            m["id"].str ?: return@mapNotNull null, m["cup"].str.orEmpty(), m["h"].str?.take(60) ?: return@mapNotNull null, m["a"].str?.take(60) ?: return@mapNotNull null,
            m["hs"].num?.toInt()?.takeIf { it in 0..40 } ?: 0, m["as"].num?.toInt()?.takeIf { it in 0..40 } ?: 0, m["hp"].num?.toInt(), m["ap"].num?.toInt(),
            m["st"].str ?: "NS", m["min"].num?.toInt()?.coerceIn(0, 130) ?: 0, m["t"].num?.toLong() ?: 0,
            m["ev"].list.mapNotNull { e -> if (e["x"].str != "GOAL") null else Goal(e["p"].str.orEmpty().take(40), e["m"].str.orEmpty().take(8), e["s"].str != "a", e["og"].str == "true", e["pen"].str == "true") },
        )
    }

    /**
     * O que aconteceu entre duas leituras com os times de [teams]. Um gol anulado diminui o placar e não vira aviso; a primeira leitura
     * de um jogo que já corria também não, para não avisar de gols velhos.
     */
    fun news(old: List<LiveGame>?, new: List<LiveGame>, teams: List<Team>): List<Alert> {
        if (old == null) return emptyList()
        val before = old.associateBy { it.id }
        return new.filter { g -> teams.any(g::has) }.flatMap { g ->
            val o = before[g.id] ?: return@flatMap emptyList()
            val score = "${g.homeGoals} × ${g.awayGoals}" + if (g.shootHome != null && g.shootAway != null) " (${g.shootHome} × ${g.shootAway})" else ""
            fun alert(kind: Alert.Kind, note: String) = Alert(kind, g.home, g.away, score, note, g.cup, "v|${g.id}|$kind|$score")
            buildList {
                if (!o.on && !o.over && g.on) add(alert(Alert.Kind.START, ""))
                if (g.homeGoals + g.awayGoals > o.homeGoals + o.awayGoals) { val home = g.homeGoals > o.homeGoals; add(alert(Alert.Kind.GOAL, g.events.lastOrNull { it.home == home }?.let { listOf(it.who, it.minute).filter(String::isNotEmpty).joinToString(", ") }.orEmpty())) }
                if (!o.over && g.over) add(alert(Alert.Kind.OVER, ""))
            }
        }
    }
}
