package com.fglauncher.app

import com.fglauncher.app.football.Moment
import com.fglauncher.app.market.MarketRepo
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipInputStream

/**
 * As fontes das Cotações, com as respostas verdadeiras do dia 29 de dezembro de 2026, guardadas em cotacoes.zip: o nome de cada uma é o
 * começo do SHA-1 do endereço. É com elas que as telas são conferidas sempre com os mesmos números, sem depender da internet.
 */
internal class MercadoFalso(zip: InputStream) {
    private val all = HashMap<String, ByteArray>().also { m -> ZipInputStream(zip).use { z -> while (true) { val e = z.nextEntry ?: break; m[e.name] = z.readBytes() } } }
    /** Tudo o que se perguntou, na ordem. */
    val perguntas: MutableList<String> = java.util.Collections.synchronizedList(ArrayList())
    /** As perguntas que não têm resposta guardada. */
    val falta: MutableSet<String> = java.util.Collections.synchronizedSet(LinkedHashSet())
    /** Com isto ligado, ninguém responde: é a TV sem internet. */
    @Volatile var fora = false
    /** Muda o que uma pergunta responde: para os avisos, o preço que sobe. */
    @Volatile var troca: (String, String) -> String = { _, s -> s }

    private fun nome(u: String) = java.security.MessageDigest.getInstance("SHA-1").digest(u.toByteArray()).joinToString("") { "%02x".format(it) }.take(16)
    private fun rede(u: String) { perguntas += u; if (fora) throw IOException("sem internet") }
    fun web(u: String): String { rede(u); val s = all[nome(u)]?.decodeToString() ?: feita(u) ?: run { falta += u; throw IOException("sem resposta guardada: $u") }; return troca(u, s) }
    private fun comeco(u: String, n: Int): String { rede(u); return all.getValue("tesouro.csv").let { it.copyOf(minOf(it.size, n)) }.toString(Charsets.ISO_8859_1) }
    private fun arquivo(u: String, f: (InputStream) -> Unit) { rede(u); f(ByteArrayInputStream(all[u.substringAfterLast('/')] ?: throw IOException("404"))) }

    private val json = Json { ignoreUnknownKeys = true }
    private val textos by lazy { all.filter { it.key.length == 16 && it.value.size < 400_000 }.map { it.value.decodeToString() } }
    private fun q(u: String, n: String) = u.substringAfter("$n=", "").substringBefore('&').split(',').filter { it.isNotEmpty() }
    private fun id(x: kotlinx.serialization.json.JsonElement) = ((x as JsonObject)["id"] as JsonPrimitive).content
    /** Junta, das respostas guardadas, a de uma lista de moedas que não foi pedida exatamente assim. */
    private fun feita(u: String): String? = when {
        "/ticker/?id=" in u -> { val cur = q(u, "currencies").first(); val de = textos.filter { it.startsWith("{\"data\":[{\"id\"") && "\"prices\":{\"$cur\"" in it }.map { json.parseToJsonElement(it) as JsonObject }; val tem = de.flatMap { it["data"] as JsonArray }.associateBy(::id); val l = q(u, "id").mapNotNull { tem[it] }
            if (l.isEmpty()) null else "{\"data\":[${l.joinToString(",")}],\"meta\":${de.first()["meta"]}}" }
        "/sparklines/?ids=" in u -> { val p = q(u, "period").first(); val de = textos.filter { it.startsWith("{\"period\":\"$p\"") }.map { json.parseToJsonElement(it) as JsonObject }; val ids = q(u, "ids").toSet(); val l = de.flatMap { (it["data"] as JsonObject).entries }.filter { id(it.value) in ids }.distinctBy { it.key }
            if (l.isEmpty()) "{\"period\":\"$p\",\"interval_seconds\":1800,\"start_at\":0,\"data\":{}}" else "{\"period\":\"$p\",\"interval_seconds\":${de.first()["interval_seconds"]},\"start_at\":${de.first()["start_at"]},\"data\":{${l.joinToString(",") { "\"${it.key}\":${it.value}" }}}}" }
        else -> null
    }

    /** Põe estas respostas no lugar da internet, e o relógio no minuto em que elas foram dadas. */
    fun liga(r: MarketRepo) { Moment.clock = { AGORA }; r.web = { web(it) }; r.start = ::comeco; r.stream = ::arquivo; r.breath = { 0 } }

    companion object {
        /** 29 de dezembro de 2026, 16h18 em Brasília. */
        const val AGORA = 1798571900L
    }
}
