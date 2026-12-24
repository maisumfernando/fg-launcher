package com.fglauncher.app

import android.net.Uri
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** Uma Wikipédia de mentira, com poucas páginas e as mesmas respostas da de verdade: é nela que o ano vira num teste de minutos. */
internal class WikiFalsa {
    private class Folha(val html: String, val vez: Int)
    private val folhas = java.util.concurrent.ConcurrentHashMap<String, Folha>()
    /** Tudo o que se perguntou, na ordem. */
    val perguntas: MutableList<String> = java.util.Collections.synchronizedList(ArrayList())
    /** Escreve ou muda uma página. [lingua] é "pt" ou "en". */
    fun poe(lingua: String, titulo: String, html: String) { val k = "$lingua|$titulo"; folhas[k] = Folha(html, (folhas[k]?.vez ?: 0) + 1) }
    fun tira(lingua: String, titulo: String) { folhas.remove("$lingua|$titulo") }

    private fun responde(f: JsonObjectBuilder.() -> Unit): JsonElement = buildJsonObject(f)
    fun resposta(url: String): JsonElement {
        val u = Uri.parse(url); val lingua = u.host!!.substringBefore('.'); perguntas += Uri.decode(url)
        fun q(n: String) = u.getQueryParameter(n).orEmpty()
        val titulos = q("titles").split('|').filter { it.isNotEmpty() }
        return when {
            q("action") == "parse" -> folhas["$lingua|${q("page")}"].let { f -> responde { if (f == null) putJsonObject("error") { put("code", "missingtitle") } else putJsonObject("parse") { put("title", q("page")); put("text", f.html) } } }
            q("list") == "search" -> { val palavras = Regex("intitle:(\"[^\"]+\"|\\S+)").findAll(q("srsearch")).map { it.groupValues[1].trim('"') }.toList()
                responde { putJsonObject("query") { putJsonArray("search") { folhas.keys.filter { it.startsWith("$lingua|") }.map { it.substringAfter('|') }.filter { t -> palavras.all { it.lowercase() in t.lowercase() } }.forEach { addJsonObject { put("title", it) } } } } } }
            q("prop") == "langlinks" -> responde { putJsonObject("query") { putJsonArray("pages") { titulos.forEach { t -> addJsonObject { put("title", t); PARES.firstOrNull { (en, pt) -> t == if (q("lllang") == "pt") en else pt }?.let { (en, pt) -> putJsonArray("langlinks") { addJsonObject { put("title", if (q("lllang") == "pt") pt else en) } } } } } } } }
            else -> responde { putJsonObject("query") { putJsonArray("pages") { titulos.forEach { t -> val f = folhas["$lingua|$t"]; addJsonObject { put("title", t); if (f == null) put("missing", true) else put("touched", "vez ${f.vez}") } } } } }
        }
    }

    companion object {
        const val PAL = "Sociedade Esportiva Palmeiras"; const val SAN = "Santos Futebol Clube"; const val GUA = "Guarani Futebol Clube"; const val COR = "Sport Club Corinthians Paulista"; const val FLA = "Clube de Regatas do Flamengo"; const val FLU = "Fluminense Football Club"; const val VAS = "Club de Regatas Vasco da Gama"; const val BOT = "Botafogo de Futebol e Regatas"
        private val CURTO = mapOf(PAL to "Palmeiras", SAN to "Santos", GUA to "Guarani", COR to "Corinthians", FLA to "Flamengo", FLU to "Fluminense", VAS to "Vasco da Gama", BOT to "Botafogo")
        private val PARES = listOf("SE Palmeiras" to PAL, "Santos FC" to SAN, "Guarani FC" to GUA, "SC Corinthians Paulista" to COR)

        private fun link(to: String, nome: String) = "<a href=\"/wiki/${java.net.URLEncoder.encode(to.replace(' ', '_'), "UTF-8")}\" title=\"$to\">$nome</a>"
        /** A classificação: cada clube com "pontos jogos vitórias empates derrotas gols sofridos saldo"; o de [campeao] leva a marca. */
        fun tabela(linhas: List<Pair<String, String>>, campeao: String = "") = "<h2>Classificação</h2><table class=\"wikitable\"><tbody><tr><th>Pos</th><th>Equipe</th>" + listOf("Pts", "J", "V", "E", "D", "GP", "GC", "SG").joinToString("") { "<th>$it</th>" } + "</tr>" +
            linhas.mapIndexed { i, (c, n) -> "<tr><th>${i + 1}</th><td>${link(c, CURTO[c] ?: c)}${if (c == campeao) " <b>(C)</b>" else ""}</td>" + n.split(' ').joinToString("") { "<td>$it</td>" } + "</tr>" }.joinToString("") + "</tbody></table>"
        fun zerada(vararg clubes: String) = tabela(clubes.map { it to "0 0 0 0 0 0 0 0" })
        /** Os jogos de uma rodada, como as páginas em português os trazem. */
        fun rodada(titulo: String, vararg jogos: String) = "<h2>$titulo</h2>" + jogos.joinToString("")
        fun jogo(dia: String, casa: String, placar: String, fora: String, hora: String) = "<table><tbody><tr><td>$dia</td><td><b>${link(casa, CURTO[casa]!!)}</b></td><td><b>$placar</b></td><td><b>${link(fora, CURTO[fora]!!)}</b></td><td>Allianz Parque, São Paulo</td></tr><tr><td>$hora<br /></td><td></td><td>Súmula</td><td></td><td></td></tr></tbody></table>"
        /** A tabela cruzada, que diz o placar e não diz o dia. */
        fun cruzada(clubes: List<String>, placares: Map<Pair<String, String>, String>) = "<h2>Confrontos</h2><table class=\"wikitable\"><tbody><tr><th>Mandante \\ Visitante</th>" + clubes.joinToString("") { "<th>${link(it, CURTO[it]!!.take(3).uppercase())}</th>" } + "</tr>" + clubes.joinToString("") { c -> "<tr><th>${link(c, CURTO[c]!!)}</th>" + clubes.joinToString("") { f -> "<td>${if (c == f) "—" else placares[c to f].orEmpty()}</td>" } + "</tr>" } + "</tbody></table>"
        /** Um jogo na página em inglês da temporada do Palmeiras, em que o nome dele não leva a lugar nenhum. */
        fun ficha(dia: String, casa: String, placar: String, fora: String, hora: String = "16:00") = "<table class=\"mw-collapsible vevent tmpl-football-box-collapsible\"><tr><td>$dia <small>1</small></td><td><b>${lado(casa)}</b></td><td><b>$placar</b></td><td><b>${lado(fora)}</b></td><td>São Paulo</td></tr><tr><td>$hora UTC−3</td><td></td><td>Report</td><td></td><td>Stadium: Arena</td></tr></table>"
        private fun lado(c: String) = if (c == PAL) "Palmeiras" else link(PARES.first { it.second == c }.first, CURTO[c]!!)
        fun temporada(vararg copas: Pair<String, String>) = "<h2>Competitions</h2>" + copas.joinToString("") { (n, h) -> "<h3>$n</h3><h4>Matches</h4>$h" }
    }
}
