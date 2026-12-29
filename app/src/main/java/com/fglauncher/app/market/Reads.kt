package com.fglauncher.app.market

import com.fglauncher.app.core.get
import com.fglauncher.app.core.list
import com.fglauncher.app.core.num
import com.fglauncher.app.core.str
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

// O que cada fonte responde, transformado no que as telas usam. Nada aqui fala com a internet: é o que os testes leem.

/** De onde vem cada coisa: o nome, o endereço e a licença aparecem na tela, porque é isso que as fontes pedem em troca. */
enum class Source(val title: String, val link: String, val terms: String) {
    COINLORE("CoinLore", "https://www.coinlore.com/", "Data provided by CoinLore"),
    FRANKFURTER("Frankfurter", "https://frankfurter.dev/", "MIT"),
    BACEN("Banco Central do Brasil", "https://dadosabertos.bcb.gov.br/", "ODbL"),
    TESOURO("Tesouro Transparente", "https://www.tesourotransparente.gov.br/", "ODbL"),
    CVM("CVM", "https://dados.cvm.gov.br/", "ODbL"),
    TREASURY("U.S. Department of the Treasury", "https://home.treasury.gov/", "Public domain"),
    FEAR("Alternative.me", "https://alternative.me/crypto/fear-and-greed-index/", "Alternative.me"),
}

/** O dia, como as contas de tempo o usam: a meia-noite dele em Londres, em segundos. */
internal fun LocalDate.stamp(): Long = toEpochDay() * 86_400
internal fun dayOf(at: Long): LocalDate = LocalDate.ofEpochDay(Math.floorDiv(at, 86_400L))

/** A CoinLore: criptomoedas, com preço novo a cada dois minutos. */
internal object CoinRead {
    private fun time(v: String?): Long = v?.let { runCatching { Instant.parse(it).epochSecond }.getOrNull() } ?: 0

    private fun quote(x: JsonElement, unit: String, price: Double?, at: Long): Quote? {
        val usd = x["price_usd"].num ?: return null
        return Quote(price ?: usd, if (price != null) unit else "USD", x["percent_change_24h"].num, at, usd = usd, hour = x["percent_change_1h"].num, week = x["percent_change_7d"].num, cap = x["market_cap_usd"].num ?: 0.0,
            volume = x["volume_24h_usd"].num ?: 0.0, supply = x["circulating_supply"].num ?: 0.0, most = x["max_supply"].num ?: 0.0, rank = x["rank"].num?.toInt() ?: 0)
    }
    private fun asset(x: JsonElement): Asset? { val id = x["id"].str ?: return null; val s = x["symbol"].str ?: return null; return Assets.of("coin:$id") ?: Asset(Kind.COIN, id, s, x["name"].str ?: s) }

    /** A lista das maiores, na moeda [unit]. */
    fun top(j: JsonElement, unit: String): List<Pair<Asset, Quote>> { val at = time(j["meta"]["synced_at"].str); return j["data"].list.mapNotNull { x -> val a = asset(x) ?: return@mapNotNull null; val q = quote(x, unit, if (unit == "USD") x["price_usd"].num else x["price"].num, at) ?: return@mapNotNull null; a to q } }
    /** Só as pedidas. */
    fun some(j: JsonElement, unit: String): List<Pair<Asset, Quote>> { val at = time(j["meta"]["synced_at"].str); return j["data"].list.mapNotNull { x -> val a = asset(x) ?: return@mapNotNull null; val q = quote(x, unit, x["prices"][unit].num, at) ?: return@mapNotNull null; a to q } }
    fun found(j: JsonElement): List<Asset> = j["data"].list.filter { it["type"].str != "exchange" }.mapNotNull(::asset)

    /** As linhas pequenas das listas, todas no mesmo passo de tempo. */
    fun sparks(j: JsonElement): Map<String, List<Double>> = (j["data"] as? JsonObject)?.values?.mapNotNull { x -> val id = x["id"].str ?: return@mapNotNull null; "coin:$id" to x["prices"].list.mapNotNull { it.num } }?.filter { it.second.size > 1 }?.toMap().orEmpty()
    /** Uma dessas linhas, com a hora de cada ponto. */
    fun line(j: JsonElement, id: String): List<Bar> { val start = j["start_at"].num?.toLong() ?: return emptyList(); val step = j["interval_seconds"].num?.toLong() ?: return emptyList(); return (j["data"] as? JsonObject)?.values?.firstOrNull { it["id"].str == id }?.get("prices").list.mapIndexedNotNull { i, p -> p.num?.let { Bar(start + i * step, it) } } }
    fun day(j: JsonElement): List<Bar> = j["data"].list.mapNotNull { x -> x["price"].num?.let { Bar(time(x["time"].str), it) } }.filter { it.at > 0 }.sortedBy { it.at }
    /** Um ano de dias, com abertura, máxima, mínima e volume. A fonte manda do mais novo para o mais velho. */
    fun candles(j: JsonElement): List<Bar> = j["data"].list.mapNotNull { x -> val c = x["close"].num ?: return@mapNotNull null; Bar(time(x["time"].str), x["open"].num ?: c, x["high"].num ?: c, x["low"].num ?: c, c, x["volume"].num ?: 0.0) }.filter { it.at > 0 && it.close > 0 }.sortedBy { it.at }

    class World(val cap: Double, val volume: Double, val bitcoin: Double, val ether: Double, val move: Double)
    fun world(j: JsonElement): World? { val d = j["data"]; return World(d["total_mcap"].num ?: return null, d["total_volume"].num ?: 0.0, d["btc_d"].num ?: 0.0, d["eth_d"].num ?: 0.0, d["mcap_change"].num ?: 0.0) }
    /** O índice de medo e ganância: de 0 a 100, e o dia dele. */
    fun mood(j: JsonElement): Pair<Int, Long>? = j["data"]["value"].num?.toInt()?.takeIf { it in 0..100 }?.let { it to time(j["data"]["observed_at"].str) }
    /** A maior cotação de todos os tempos, em dólar, e o dia dela. */
    fun peak(j: JsonElement): Pair<Double, Long>? = j["data"]["ath"].num?.takeIf { it > 0 }?.let { it to time(j["data"]["ath_date"].str) }
}

/** O Frankfurter: a taxa de referência dos bancos centrais, uma por dia. */
internal object MoneyRead {
    /** De cada moeda, os dias e os valores dela, do mais velho para o mais novo. */
    fun rates(j: JsonElement): Map<String, List<Bar>> = j.list.mapNotNull { x -> val q = x["quote"].str ?: return@mapNotNull null; val v = x["rate"].num?.takeIf { it > 0 } ?: return@mapNotNull null; val d = runCatching { LocalDate.parse(x["date"].str) }.getOrNull() ?: return@mapNotNull null; q to Bar(d.stamp(), v) }
        .groupBy({ it.first }, { it.second }).mapValues { (_, l) -> l.sortedBy { it.at }.distinctBy { it.at } }
    /**
     * O último dia e o anterior. Nos fins de semana a fonte repete quase o mesmo número, e comparar o domingo com o sábado diria que
     * nada mudou: a comparação é sempre com o dia útil anterior.
     */
    fun pair(l: List<Bar>): Pair<Bar, Bar?>? {
        val work = l.filter { dayOf(it.at).dayOfWeek.value <= 5 }.ifEmpty { l }
        val last = work.lastOrNull() ?: return null
        return last to work.getOrNull(work.size - 2)
    }
}

/** O Banco Central: a PTAX, os juros e os índices de preços. */
internal object BankRead {
    private val BRASILIA: ZoneId = ZoneId.of("America/Sao_Paulo")
    class Sheet(val buy: Double, val sell: Double, val at: Long, val closing: Boolean)
    /** Os boletins da PTAX, do mais velho para o mais novo. */
    fun ptax(j: JsonElement): List<Sheet> = j["value"].list.mapNotNull { x ->
        val at = runCatching { LocalDateTime.parse(x["dataHoraCotacao"].str.orEmpty().substringBefore('.').replace(' ', 'T')).atZone(BRASILIA).toEpochSecond() }.getOrNull() ?: return@mapNotNull null
        Sheet(x["cotacaoCompra"].num ?: return@mapNotNull null, x["cotacaoVenda"].num ?: return@mapNotNull null, at, x["tipoBoletim"].str?.startsWith("Fechamento") == true)
    }.sortedBy { it.at }
    /** O último boletim e o fechamento do dia anterior a ele. */
    fun pair(l: List<Sheet>): Pair<Sheet, Sheet?>? { val last = l.lastOrNull() ?: return null; val day = Instant.ofEpochSecond(last.at).atZone(BRASILIA).toLocalDate(); return last to l.lastOrNull { it.closing && Instant.ofEpochSecond(it.at).atZone(BRASILIA).toLocalDate() < day } }

    /** Uma série, até hoje: a da Selic já traz os dias que faltam para a próxima reunião. */
    fun series(j: JsonElement, today: LocalDate): List<Bar> = j.list.mapNotNull { x -> val p = x["data"].str?.split('/') ?: return@mapNotNull null; val v = x["valor"].num ?: return@mapNotNull null; if (p.size != 3) null else runCatching { LocalDate.of(p[2].toInt(), p[1].toInt(), p[0].toInt()) }.getOrNull()?.takeIf { it <= today }?.let { Bar(it.stamp(), v) } }.sortedBy { it.at }

    /** O valor de hoje, o de antes dele e o dia em que mudou. */
    fun quote(l: List<Bar>, monthly: Boolean): Quote? {
        val last = l.lastOrNull() ?: return null
        val before = if (monthly) l.getOrNull(l.size - 2) else l.lastOrNull { it.close != last.close }
        val since = if (monthly || before == null) last.at else l.first { it.at > before.at }.at
        return Quote(last.close, "%", before?.let { last.close - it.close }, last.at, true, before = before?.close, since = since)
    }

    /** O que os bancos esperam: de cada indicador, o ano e a mediana das respostas. */
    class Guess(val what: String, val year: Int, val value: Double, val day: LocalDate)
    fun guesses(j: JsonElement): List<Guess> { val all = j["value"].list.mapNotNull { x -> Guess(x["Indicador"].str ?: return@mapNotNull null, x["DataReferencia"].str?.toIntOrNull() ?: return@mapNotNull null, x["Mediana"].num ?: return@mapNotNull null, runCatching { LocalDate.parse(x["Data"].str) }.getOrNull() ?: return@mapNotNull null) }; val last = all.groupBy { it.what }.mapValues { (_, l) -> l.maxOf { it.day } }; return all.filter { it.day == last[it.what] }.distinctBy { it.what to it.year }.sortedBy { it.year } }
}

/**
 * O Tesouro Transparente: todos os títulos, um dia embaixo do outro, com o mais novo em cima. O arquivo inteiro tem 15 MB; como a ordem
 * é essa, a TV pede só o começo, e a última linha, que vem cortada, é jogada fora.
 */
internal object BondRead {
    class Row(val code: String, val at: Long, val buyRate: Double, val sellRate: Double, val buy: Double, val sell: Double)
    fun rows(text: String, whole: Boolean = false): List<Row> {
        val end = if (whole) text.length else text.lastIndexOf('\n').coerceAtLeast(0); val out = ArrayList<Row>(4096); var i = text.indexOf('\n') + 1
        val sorts = Bonds.sorts.associateBy { it.source }
        while (i in 1 until end) { val j = text.indexOf('\n', i).let { if (it < 0 || it > end) end else it }; row(text.substring(i, j).trim('\r', ' '), sorts)?.let(out::add); i = j + 1 }
        return out
    }
    private fun number(v: String) = v.trim().replace(".", "").replace(',', '.').toDoubleOrNull()
    private fun date(v: String): LocalDate? = if (v.length != 10) null else runCatching { LocalDate.of(v.substring(6).toInt(), v.substring(3, 5).toInt(), v.substring(0, 2).toInt()) }.getOrNull()
    private fun row(l: String, sorts: Map<String, Bonds.Sort>): Row? {
        val c = l.split(';'); if (c.size < 7) return null
        val sort = sorts[c[0].trim()] ?: return null; val due = date(c[1]) ?: return null; val day = date(c[2]) ?: return null
        val buy = number(c[5]) ?: 0.0; val sell = number(c[6]) ?: 0.0
        if (sell <= 0 && buy <= 0) return null
        return Row("${sort.id}-$due", day.stamp(), number(c[3]) ?: 0.0, number(c[4]) ?: 0.0, buy, sell)
    }
    /** O preço de cada título no último dia, com a variação sobre o dia útil anterior. */
    fun quotes(rows: List<Row>): Map<String, Quote> = rows.groupBy { it.code }.mapNotNull { (code, l) ->
        val last = l.maxBy { it.at }; if (last.at < rows.maxOf { it.at }) return@mapNotNull null
        val prior = l.filter { it.at < last.at }.maxByOrNull { it.at }; val price = if (last.buy > 0) last.buy else last.sell
        code to Quote(price, "BRL", prior?.let { p -> (last.sell.takeIf { it > 0 && p.sell > 0 }?.div(p.sell) ?: (price / (if (p.buy > 0) p.buy else p.sell))) * 100 - 100 }, last.at, true, rate = last.buyRate.takeIf { last.buy > 0 }, sell = last.sell, sellRate = last.sellRate, before = prior?.buyRate)
    }.toMap()
    fun history(rows: List<Row>, code: String): List<Bar> = rows.filter { it.code == code && it.sell > 0 }.sortedBy { it.at }.map { Bar(it.at, it.sell) }
}

/** O Tesouro dos Estados Unidos: os juros de cada prazo, um dia por item. */
internal object YieldRead {
    private val entry = Regex("<m:properties>.*?</m:properties>", RegexOption.DOT_MATCHES_ALL)
    private val fields = mapOf(3 to "BC_3MONTH", 24 to "BC_2YEAR", 120 to "BC_10YEAR", 360 to "BC_30YEAR")
    fun days(xml: String): Map<Int, List<Bar>> {
        val out = HashMap<Int, ArrayList<Bar>>()
        for (m in entry.findAll(xml)) {
            val x = m.value; val day = runCatching { LocalDate.parse(field(x, "NEW_DATE")?.take(10)) }.getOrNull() ?: continue
            for ((n, f) in fields) field(x, f)?.toDoubleOrNull()?.let { out.getOrPut(n) { ArrayList() } += Bar(day.stamp(), it) }
        }
        return out.mapValues { (_, l) -> l.distinctBy { it.at }.sortedBy { it.at } }
    }
    private fun field(x: String, name: String) = Regex("<d:$name(?: [^>]*)?>([^<]+)</d:$name>").find(x)?.groupValues?.get(1)?.trim()
}

/** A CVM: um arquivo por mês, com a cota de todos os fundos em todos os dias. Vem em ordem de CNPJ, uma linha por dia. */
internal object FundRead {
    class Row(val cnpj: String, val at: Long, val quota: Double, val worth: Double, val people: Int)
    /** Lê o arquivo do mês, que tem mais de 400 mil linhas, guardando só as dos fundos pedidos. Uma linha que não interessa não vira texto. */
    fun rows(input: java.io.InputStream, wanted: Set<String>, going: () -> Boolean = { true }): List<Row> {
        val out = ArrayList<Row>(); if (wanted.isEmpty()) return out
        val keys = wanted.map { it.toByteArray(Charsets.ISO_8859_1) }; val b = input.buffered(64 * 1024); val line = ByteArray(512); var n = 0; var head: List<String>? = null; var seen = 0
        fun close() {
            if (n == 0) return
            if (head == null) head = String(line, 0, n, Charsets.ISO_8859_1).trim('\r').split(';')
            else if (keys.any { has(line, n, it) }) row(String(line, 0, n, Charsets.ISO_8859_1).trim('\r').split(';'), head!!)?.takeIf { it.cnpj in wanted }?.let(out::add)
            n = 0; if (++seen % 20_000 == 0 && !going()) throw java.io.InterruptedIOException()
        }
        while (true) { val c = b.read(); if (c < 0) break; if (c == '\n'.code) close() else if (n < line.size) line[n++] = c.toByte() }
        close(); return out
    }
    /** Procura o CNPJ, que na linha tem pontos, barra e traço, sem criar texto nenhum. */
    private fun has(line: ByteArray, n: Int, key: ByteArray): Boolean {
        var i = 0; while (i < n && line[i] != ';'.code.toByte()) i++
        i++; var k = 0
        while (i < n && line[i] != ';'.code.toByte()) { val c = line[i]; if (c in 48..57) { if (k >= key.size || key[k] != c) return false; k++ }; i++ }
        return k == key.size
    }
    private fun row(c: List<String>, head: List<String>): Row? {
        fun at(name: String) = head.indexOf(name).let { if (it < 0) null else c.getOrNull(it) }
        // Um fundo com subclasses tem uma linha para cada uma no mesmo dia: vale a do fundo inteiro.
        if (!at("ID_SUBCLASSE").isNullOrBlank()) return null
        val id = (at("CNPJ_FUNDO_CLASSE") ?: at("CNPJ_FUNDO"))?.filter { it.isDigit() } ?: return null
        val day = runCatching { LocalDate.parse(at("DT_COMPTC")) }.getOrNull() ?: return null
        return Row(id, day.stamp(), at("VL_QUOTA")?.toDoubleOrNull()?.takeIf { it > 0 } ?: return null, at("VL_PATRIM_LIQ")?.toDoubleOrNull() ?: 0.0, at("NR_COTST")?.toIntOrNull() ?: 0)
    }
    fun quote(l: List<Row>): Quote? { val s = l.sortedBy { it.at }; val last = s.lastOrNull() ?: return null; val prior = s.getOrNull(s.size - 2); return Quote(last.quota, "BRL", prior?.let { (last.quota / it.quota - 1) * 100 }, last.at, true, cap = last.worth, supply = last.people.toDouble()) }
}

internal fun utc(at: Long): LocalDateTime = LocalDateTime.ofEpochSecond(at, 0, ZoneOffset.UTC)
