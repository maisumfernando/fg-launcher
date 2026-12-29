package com.fglauncher.app.market

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.fglauncher.app.core.Http
import com.fglauncher.app.core.I18n
import com.fglauncher.app.core.Patience
import com.fglauncher.app.core.Refused
import com.fglauncher.app.football.Moment
import com.fglauncher.app.tools.Drawer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import java.io.File
import java.io.InputStream
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * As cotações. Só fontes abertas, que dão permissão por escrito e não pedem conta nem chave: ver [Source]. A TV fala direto com elas e
 * pede a lista inteira de cada tipo, ou os ativos pelo número deles; o que a pessoa segue, quanto tem e os avisos dela não saem daqui.
 *
 * Trocar uma fonte ou somar outra é mexer em uma das funções de "As perguntas": o resto só conhece [Quote] e [Track].
 */
class MarketRepo(private val folder: () -> File, private val scope: CoroutineScope) {
    @Serializable private data class Line(val at: List<Long>, val c: List<Double>, val o: List<Double> = emptyList(), val h: List<Double> = emptyList(), val l: List<Double> = emptyList(), val v: List<Double> = emptyList(), val unit: String = "", val read: Long = 0)
    @Serializable private data class Kept(val unit: String = "", val quotes: Map<String, Quote> = emptyMap(), val sparks: Map<String, List<Double>> = emptyMap(), val top: List<String> = emptyList(), val names: List<Asset> = emptyList(), val checked: Map<String, Long> = emptyMap())

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
    private val dir by lazy { File(folder(), "cotacoes").apply { mkdirs() } }

    /** O preço de agora de cada ativo, pela chave dele. */
    val quotes = mutableStateMapOf<String, Quote>()
    /** A linha pequena das listas: um dia nas criptomoedas, um mês nos outros, dois anos nos juros. */
    val sparks = mutableStateMapOf<String, List<Double>>()
    /** As maiores criptomoedas, da maior para a menor, sem as repetidas. */
    var top by mutableStateOf<List<Asset>>(emptyList())
        private set
    /** Os títulos à venda ou em circulação hoje, na ordem da fonte. */
    var bonds by mutableStateOf<List<Asset>>(emptyList())
        private set
    internal var world by mutableStateOf<CoinRead.World?>(null)
        private set
    /** O índice de medo e ganância e o dia dele. */
    var mood by mutableStateOf<Pair<Int, Long>?>(null)
        private set
    internal var guesses by mutableStateOf<List<BankRead.Guess>>(emptyList())
        private set
    /** Muda sempre que chega um preço novo: é por aqui que as contas em cima de vários ativos sabem que há o que refazer. */
    var turn by mutableIntStateOf(0)
        private set
    val busy = mutableStateMapOf<Source, Boolean>()
    /** As fontes que não responderam na última tentativa. */
    val lost = mutableStateMapOf<Source, Boolean>()
    /** Quando cada fonte respondeu pela última vez, em segundos. */
    val checked = mutableStateMapOf<Source, Long>()

    // ---------------------------------------------------------------- escolhas

    /** A moeda em que os preços aparecem. De fábrica, a do país da TV. */
    var money: String
        get() = Drawer.text("cotacoes.moeda").ifEmpty { native() }
        set(v) { Drawer.put("cotacoes.moeda", v); quotes.clear(); sparks.clear(); due.clear(); tracks.clear(); derive() }
    /** Os ativos da pessoa, na ordem dela. */
    var mine: List<String>
        get() = Drawer.text("cotacoes.lista").let { s -> if (s.isEmpty()) starter(money) else s.split('|').filter { it.isNotEmpty() && it != NONE } }
        set(v) = Drawer.put("cotacoes.lista", v.joinToString("|").ifEmpty { NONE })
    fun toggle(a: Asset) { Assets.keep(a); mine = if (a.key in mine) mine - a.key else mine + a.key }
    /** Leva um ativo para outro lugar da lista. */
    fun move(key: String, by: Int) { val l = mine.toMutableList(); val i = l.indexOf(key); val j = i + by; if (i < 0 || j !in l.indices) return; l.removeAt(i); l.add(j, key); mine = l }

    var bells: List<Bell>
        get() = runCatching { json.decodeFromString(ListSerializer(Bell.serializer()), Drawer.text("cotacoes.avisos")) }.getOrDefault(emptyList())
        set(v) = Drawer.put("cotacoes.avisos", if (v.isEmpty()) "" else json.encodeToString(ListSerializer(Bell.serializer()), v))
    var holds: List<Hold>
        get() = runCatching { json.decodeFromString(ListSerializer(Hold.serializer()), Drawer.text("cotacoes.carteira")) }.getOrDefault(emptyList())
        set(v) = Drawer.put("cotacoes.carteira", if (v.isEmpty()) "" else json.encodeToString(ListSerializer(Hold.serializer()), v))
    /** Com visita na sala, os valores da carteira viram bolinhas. */
    var veiled: Boolean get() = Drawer.text("cotacoes.esconder") == "1"; set(v) = Drawer.put("cotacoes.esconder", if (v) "1" else "")

    // ---------------------------------------------------------------- memória

    private val gate = Mutex()
    private var opened = false
    /** Traz o que já foi lido, para a tela aparecer pronta antes de qualquer resposta. Cada preço vem com a hora dele, e não com a de agora. */
    suspend fun open() = gate.withLock {
        if (opened) return@withLock
        val (now, fx) = withContext(Dispatchers.IO) { read("agora", Kept.serializer()) to read("cambio", MapSerializer(String.serializer(), Line.serializer())) }
        if (fx != null) rates = fx.mapValues { bars(it.value) }
        if (now != null && now.unit == money) { quotes.putAll(now.quotes); sparks.putAll(now.sparks); now.names.associateBy { it.key }.let { n -> top = now.top.mapNotNull { n[it] ?: Assets.of(it) } }; bonds = now.quotes.keys.filter { it.startsWith("bond:") }.mapNotNull(Assets::of); now.checked.forEach { (k, v) -> runCatching { checked[Source.valueOf(k)] = v } } }
        opened = true; derive()
    }
    private var saved = 0L
    /** Guarda o que está na memória. No meio do uso, uma vez a cada cinco minutos; [now] é para quando a tela fecha. */
    suspend fun save(now: Boolean = false) {
        if (!opened || !now && Moment.now() - saved < 300 || quotes.isEmpty()) return
        saved = Moment.now(); val k = Kept(money, quotes.toMap(), sparks.toMap(), top.map { it.key }, top.filter { Assets.of(it.key) == null }, checked.toMap().mapKeys { it.key.name })
        withContext(Dispatchers.IO) { write("agora", Kept.serializer(), k) }
    }
    private fun <T> read(name: String, how: kotlinx.serialization.KSerializer<T>): T? = runCatching { json.decodeFromString(how, File(dir, "$name.json").readText()) }.getOrNull()
    private fun <T> write(name: String, how: kotlinx.serialization.KSerializer<T>, v: T) { runCatching { val temp = File(dir, "$name.novo"); temp.writeText(json.encodeToString(how, v)); temp.renameTo(File(dir, "$name.json")) } }
    private fun bars(x: Line): List<Bar> = x.at.mapIndexed { i, t -> if (x.o.size == x.at.size) Bar(t, x.o[i], x.h[i], x.l[i], x.c[i], x.v.getOrElse(i) { 0.0 }) else Bar(t, x.c[i]) }
    private fun line(b: List<Bar>, candles: Boolean, unit: String, at: Long = Moment.now()) = Line(b.map { it.at }, b.map { it.close }, if (candles) b.map { it.open } else emptyList(), if (candles) b.map { it.high } else emptyList(), if (candles) b.map { it.low } else emptyList(), if (candles) b.map { it.volume } else emptyList(), unit, at)
    /** Apaga o que foi lido. As escolhas da pessoa ficam. */
    suspend fun forget() { gate.withLock { withContext(Dispatchers.IO) { dir.listFiles()?.forEach { it.delete() } } }; quotes.clear(); sparks.clear(); tracks.clear(); due.clear(); top = emptyList(); bonds = emptyList(); rates = emptyMap(); world = null; mood = null; guesses = emptyList(); checked.clear(); turn++ }

    // ------------------------------------------------------------ as perguntas

    /** Só nos testes: respondem no lugar da internet. */
    internal var web: suspend (String) -> String = { Http.text(it) }
    internal var start: suspend (String, Int) -> String = { u, n -> Http.text(u, mapOf("Range" to "bytes=0-$n")) }
    internal var stream: suspend (String, (InputStream) -> Unit) -> Unit = { u, f -> Http.pour(u, f) }

    /** Uma pergunta por vez a cada fonte, com um respiro entre elas: a CoinLore pede no máximo uma por segundo. */
    private class Gate { val lock = Mutex(); var last = 0L; var rest = 0L }
    private val gates = Source.entries.associateWith { Gate() }
    /** Só nos testes, que não falam com ninguém, muda. */
    internal var breath: (Source) -> Long = { if (it == Source.COINLORE) 1_100 else 250 }
    private suspend fun <T : Any> ask(from: Source, limit: Long = 20_000, what: suspend () -> T): T? {
        val g = gates.getValue(from)
        return g.lock.withLock {
            val wait = maxOf(g.last + breath(from), g.rest) - System.currentTimeMillis(); if (wait > 5_000) { lost[from] = true; return@withLock null }; if (wait > 0) delay(wait)
            busy[from] = true
            try { val r = withContext(Dispatchers.Default) { Http.within(limit) { what() } }; lost.remove(from); checked[from] = Moment.now(); r }
            catch (e: CancellationException) { throw e }
            // Quem recusou por pressa descansa um minuto: insistir só alonga a espera.
            catch (e: Exception) { if (e is Refused && e.code == 429) g.rest = System.currentTimeMillis() + 60_000; lost[from] = true; runCatching { android.util.Log.w("FG", "cotações, ${from.title}: ${e.message}") }; null }
            finally { g.last = System.currentTimeMillis(); busy.remove(from) }
        }
    }
    /** Uma página de recusa escrita em HTML, com o código de que deu tudo certo, também é uma recusa: o Banco Central às vezes faz isso. */
    private suspend fun json(url: String): JsonElement { val s = web(url).trimStart(); if (s.isEmpty() || s[0] != '{' && s[0] != '[') throw java.io.IOException("resposta sem dados"); return json.parseToJsonElement(s) }

    /** Quando vale a pena perguntar de novo cada coisa, em segundos. */
    private val due = HashMap<String, Long>()
    private fun ready(what: String) = Moment.now() >= (due[what] ?: 0)
    private fun again(what: String, after: Long) { due[what] = Moment.now() + after }
    /** Se deu certo, só depois de [good]; se não, dali a pouco. */
    private fun settle(what: String, ok: Boolean, good: Long, bad: Long = 45) = again(what, if (ok) good else bad)

    /** As maiores criptomoedas na moeda da pessoa, e as que ela segue fora dessa lista. */
    private suspend fun coins(keys: Set<String>, all: Boolean) {
        val ids = keys.filter { it.startsWith("coin:") }.map { it.substringAfter(':') }
        if (all && ready("maiores")) {
            val u = money; val r = ask(Source.COINLORE) { CoinRead.top(json("$LORE/tickers/?start=0&limit=100&currency=${coinUnit(u)}"), coinUnit(u)) }
            if (r != null && u == money) { take(r); top = r.map { it.first }.filter { !Assets.shadow(it.symbol, it.name) }; pace("maiores", r) } else settle("maiores", false, 0, 20)
        }
        // Com a lista grande na tela, a pequena só busca na hora o que falta nela: a vez dela é um minuto depois.
        if (all && due["cripto"] == null) due["maiores"]?.let { due["cripto"] = if (it - 60 >= Moment.now() + 8) it - 60 else it + 60 }
        val left = (if (ready("cripto")) ids else ids.filter { quotes["coin:$it"] == null }).distinct(); val u = money
        suspend fun some(l: List<String>) = ask(Source.COINLORE) { CoinRead.some(json("$LORE/ticker/?id=${l.joinToString(",")}&currencies=${coinUnit(u)}"), coinUnit(u)) }
        if (left.isNotEmpty()) {
            var got = emptyList<Pair<Asset, Quote>>(); for (part in left.chunked(40)) got = got + (some(part) ?: break)
            if (got.isNotEmpty() && u == money) { take(got); if (ready("cripto")) pace("cripto", got, !all) } else settle("cripto", false, 0, 20)
        }
        // Só com a pequena, não se vê em qual dos dois minutos o preço nasce: uma pergunta de duas moedas, no outro minuto, diz. De meia em meia hora.
        if (!all && ids.isNotEmpty() && Moment.now() - learnt !in 0..1_800) {
            if (due["vez"] == null || left.isNotEmpty()) due["vez"] = maxOf((quotes["coin:${ids[0]}"]?.at ?: 0) + 66, Moment.now() + 8)
            else if (ready("vez")) { val two = listOf(ids[0], if (ids[0] == "90") "80" else "90"); val r = some(if (two == ids) two.take(1) else two); due.remove("vez"); if (r != null && u == money) take(r.filter { it.first.key in keys }) }
        } else due.remove("vez")
        // As duas nunca na mesma vez.
        if (all) due["maiores"]?.let { a -> due["cripto"]?.let { b -> if (Math.floorMod(b - a + 30, 120L) < 60) due["cripto"] = b + 60 } }
    }
    /**
     * A CoinLore carimba tudo de minuto em minuto, com preço novo num sim e no outro não, e a internet guarda por dois minutos cada resposta dela.
     * Perguntar antes disso traz a mesma cópia; perguntar no meio do minuto prende a TV num atraso que se repete. Então: logo depois da virada, e
     * de novo quando a cópia vence. Com a lista grande na tela, ela e a pequena se alternam, cada uma num minuto, e uma delas pega o preço no começo.
     * [alone]: só a pequena pergunta, e então ela procura o minuto em que o preço nasce.
     */
    private fun pace(what: String, got: List<Pair<Asset, Quote>>, alone: Boolean = false) {
        val now = Moment.now(); val at = got.maxOf { it.second.at }; if (now - at in 0..20) return again(what, if (alone && born >= 0 && turnOf(at) != born) LORE_STEP + 60L else LORE_STEP + 1L)
        var turn = maxOf(at, now - 3_600) + LORE_STEP + 6; while (turn < now + 8) turn += 60; again(what, (turn - now).coerceAtMost(LORE_STEP + 70L))
    }
    /** Em qual dos dois minutos o preço nasce, no par ou no ímpar, e quando se soube. Duas respostas com um minuto entre elas dizem. */
    private var born = -1; private var learnt = 0L
    private fun turnOf(at: Long) = Math.floorMod(Math.floorDiv(at, 60L), 2)
    private fun learn(old: Quote, q: Quote) { if (q.volume > 0 && q.at - old.at in 50..70) { born = turnOf(if (old.usd == q.usd && old.volume == q.volume) old.at else q.at); learnt = Moment.now() } }
    /** Um preço que já se tem não é trocado por uma cópia mais velha dele. */
    private fun take(got: List<Pair<Asset, Quote>>) { got.forEach { (a, q) -> quotes[a.key] = quotes[a.key]?.let { old -> learn(old, q); if (old.unit == q.unit && old.at - q.at in 1..600) old else since(old, q) } ?: q }; turn++ }
    /**
     * Um minuto depois, a CoinLore põe um carimbo novo nos mesmos números: quando o preço e o volume são idênticos, vale a hora em que eles
     * apareceram pela primeira vez. Entre as cem maiores, o volume nunca fica igual: se ficou, é a fonte que parou, mesmo dizendo que não.
     */
    private fun since(old: Quote, q: Quote): Quote? = if (old.unit == q.unit && q.volume > 0 && old.usd == q.usd && old.volume == q.volume && (q.at - old.at <= LORE_STEP || q.rank in 1..100)) q.copy(at = minOf(old.at, q.at)) else null
    /** A CoinLore não conhece todas as moedas do mundo: nas que faltam, os preços aparecem em dólar. */
    private fun coinUnit(u: String) = if (u in LORE_MONEY) u else "USD"

    /** As linhas pequenas das criptomoedas, até vinte por pergunta. */
    suspend fun lines(keys: List<String>) {
        val ids = keys.filter { it.startsWith("coin:") && ready("linha $it") }.map { it.substringAfter(':') }
        for (part in ids.distinct().chunked(20)) {
            val r = ask(Source.COINLORE) { CoinRead.sparks(json("$LORE/sparklines/?ids=${part.joinToString(",")}&period=24h")) }
            part.forEach { settle("linha coin:$it", r != null, 1500, 60) }; if (r == null) return; sparks.putAll(r)
        }
    }

    /** De cada moeda e metal, quanto vale um dólar em cada dia do último mês. */
    private var rates: Map<String, List<Bar>> = emptyMap()
    private suspend fun exchange() {
        if (!ready("cambio")) return
        val all = (Assets.monies.map { it.code } + Assets.metals.map { it.code } + money).filter { it != "USD" }.distinct()
        val r = ask(Source.FRANKFURTER) { MoneyRead.rates(json("$BANKS/rates?base=USD&from=${Moment.today().minusDays(35)}&quotes=${all.joinToString(",")}")) }
        settle("cambio", !r.isNullOrEmpty(), 3 * 3600, 60)
        if (r.isNullOrEmpty()) return
        rates = r; derive(); withContext(Dispatchers.IO) { write("cambio", MapSerializer(String.serializer(), Line.serializer()), r.mapValues { line(it.value, false, "USD") }) }
    }
    /** Das taxas por dólar saem os preços de todas as moedas e dos metais na moeda da pessoa. */
    private fun derive() {
        val unit = money; val to = if (unit == "USD") null else rates[unit] ?: return
        fun each(code: String): List<Bar>? { val from = if (code == "USD") null else rates[code] ?: return null; val days = (from ?: to ?: return null).map { it.at }; return days.map { d -> Bar(d, (if (to == null) 1.0 else Sums.value(to, d) ?: 1.0) / (if (from == null) 1.0 else Sums.value(from, d) ?: 1.0)) } }
        for (a in Assets.monies + Assets.metals) {
            if (a.kind == Kind.MONEY && a.code == unit) { quotes.remove(a.key); continue }
            val l = each(a.code)?.let { b -> if (a.kind == Kind.METAL && grams) b.map { Bar(it.at, it.close / OUNCE) } else b } ?: continue; val (last, prior) = MoneyRead.pair(l) ?: continue
            // O boletim do Banco Central, quando há um de hoje, é mais novo do que a taxa do dia: ele fica.
            if (quotes[a.key]?.let { !it.day && it.unit == unit && Instant.ofEpochSecond(it.at).atZone(BRASILIA).toLocalDate() >= dayOf(last.at) } != true) quotes[a.key] = Quote(last.close, unit, prior?.let { (last.close / it.close - 1) * 100 }, last.at, true)
            sparks[a.key] = l.map { it.close }
        }
        turn++
    }
    /** No Brasil o ouro é vendido por grama; no resto do mundo, por onça. */
    var grams: Boolean get() = Drawer.text("cotacoes.ouro").let { if (it.isEmpty()) money == "BRL" else it == "g" }; set(v) { Drawer.put("cotacoes.ouro", if (v) "g" else "oz"); tracks.clear(); derive() }

    /** O dólar e as outras moedas pelos boletins do Banco Central, que saem umas cinco vezes por dia útil. */
    private suspend fun bulletins(keys: Set<String>) {
        if (money != "BRL") return
        val here = Instant.ofEpochSecond(Moment.now()).atZone(BRASILIA); val open = here.dayOfWeek !in setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY) && here.hour in 10..13
        for (code in PTAX) { val key = "fx:$code"; if (key !in keys || !ready("ptax $code")) continue
            val day = DateTimeFormatter.ofPattern("MM-dd-yyyy", Locale.ROOT)
            val r = ask(Source.BACEN) { BankRead.pair(BankRead.ptax(json("$OLINDA/PTAX/versao/v1/odata/CotacaoMoedaPeriodo(moeda=@moeda,dataInicial=@dataInicial,dataFinalCotacao=@dataFinalCotacao)?@moeda='$code'&@dataInicial='${here.toLocalDate().minusDays(7).format(day)}'&@dataFinalCotacao='${here.toLocalDate().format(day)}'&\$top=60&\$orderby=dataHoraCotacao%20desc&\$format=json"))) ?: throw java.io.IOException("sem boletim") }
            settle("ptax $code", r != null, if (open) 600 else 2 * 3600, 120); val (last, prior) = r ?: continue
            quotes[key] = Quote(last.sell, "BRL", prior?.let { (last.sell / it.sell - 1) * 100 }, last.at, sell = last.buy); turn++
        }
    }

    private fun sgs(series: Int, from: LocalDate) = "$SGS.$series/dados?formato=json&dataInicial=${from.format(BR)}&dataFinal=${Moment.today().format(BR)}"
    /** Os juros e os índices de preços do Banco Central. */
    private suspend fun indexes(keys: Set<String>) {
        for (x in Rates.all) { val key = "rate:${x.code}"; if (x.from != Rate.From.BACEN || key !in keys || !ready(key)) continue
            val r = ask(Source.BACEN) { BankRead.series(json(sgs(x.series, Moment.today().minusDays(if (x.monthly) 1130 else 760))), Moment.today()).ifEmpty { throw java.io.IOException("série vazia") } }
            settle(key, r != null, 6 * 3600, 120); if (r == null) continue
            BankRead.quote(r, x.monthly)?.let { quotes[key] = it }; sparks[key] = Sums.thin(r, 60).map { it.close }; turn++
        }
    }
    private fun treasury(what: String) = "https://home.treasury.gov/resource-center/data-chart-center/interest-rates/pages/xml?data=daily_treasury_yield_curve&$what"
    private suspend fun yields(keys: Set<String>) {
        val mine = Rates.all.filter { it.from == Rate.From.TREASURY && "rate:${it.code}" in keys }; if (mine.isEmpty() || !ready("tesouro americano")) return
        val d = Moment.today(); val all = HashMap<Int, List<Bar>>()
        for (m in listOf(d.minusMonths(1), d)) { val r = ask(Source.TREASURY) { YieldRead.days(web(treasury("field_tdr_date_value_month=${m.format(MONTH)}"))) } ?: continue; r.forEach { (k, v) -> all[k] = all[k].orEmpty() + v } }
        settle("tesouro americano", all.isNotEmpty(), 6 * 3600, 120)
        for (x in Rates.all) { val l = all[x.series] ?: continue; if (x.from != Rate.From.TREASURY) continue; val last = l.last(); val prior = l.getOrNull(l.size - 2); quotes["rate:${x.code}"] = Quote(last.close, "%", prior?.let { last.close - it.close }, last.at, true, before = prior?.close, since = last.at); sparks["rate:${x.code}"] = l.map { it.close } }
        turn++
    }

    private suspend fun papers() {
        if (!ready("titulos")) return
        val r = ask(Source.TESOURO, 30_000) { BondRead.rows(start(BONDS, 190_000)).ifEmpty { throw java.io.IOException("arquivo sem títulos") } }
        settle("titulos", r != null, 3 * 3600, 120); if (r == null) return
        val (q, s) = withContext(Dispatchers.Default) { BondRead.quotes(r) to r.groupBy { it.code }.mapValues { (_, l) -> l.sortedBy { it.at }.filter { it.sell > 0 }.map { it.sell } } }
        quotes.keys.filter { it.startsWith("bond:") }.forEach { quotes.remove(it) }
        q.forEach { (code, v) -> quotes["bond:$code"] = v; s[code]?.let { sparks["bond:$code"] = it } }
        months = r.groupBy { it.code }.mapValues { (_, l) -> l.filter { it.sell > 0 }.sortedBy { it.at }.map { Bar(it.at, it.sell) } }
        bonds = q.keys.mapNotNull { Bonds.of(it) }; turn++
    }
    /** O último mês de cada título, que já veio junto com os preços de hoje. */
    private var months: Map<String, List<Bar>> = emptyMap()

    /** O retrato do mercado: o tamanho do mundo cripto, o medo e a ganância, e o que os bancos esperam da economia. */
    suspend fun picture() {
        if (ready("mundo")) { val r = ask(Source.COINLORE) { CoinRead.world(json("$LORE/global/")) ?: throw java.io.IOException("sem resumo") }; settle("mundo", r != null, 600); if (r != null) world = r }
        if (ready("humor")) { val r = ask(Source.COINLORE) { CoinRead.mood(json("$LORE/fear-and-greed/")) ?: throw java.io.IOException("sem índice") }; settle("humor", r != null, 3 * 3600); if (r != null) mood = r }
        if (brazil && ready("focus")) {
            val f = "baseCalculo%20eq%200%20and%20(" + listOf("Selic", "IPCA", "C%C3%A2mbio", "PIB%20Total").joinToString("%20or%20") { "Indicador%20eq%20'$it'" } + ")"
            val r = ask(Source.BACEN) { BankRead.guesses(json("$OLINDA/Expectativas/versao/v1/odata/ExpectativasMercadoAnuais?\$top=80&\$orderby=Data%20desc&\$format=json&\$filter=$f")) }
            settle("focus", !r.isNullOrEmpty(), 12 * 3600, 300); if (!r.isNullOrEmpty()) guesses = r
        }
    }
    /** O que é só do Brasil aparece para quem usa o real ou lê em português do Brasil. */
    val brazil: Boolean get() = money == "BRL" || I18n.current.tag == "pt-BR"

    /**
     * Confere os ativos pedidos, cada fonte no tempo dela: o que ainda está fresco não é pedido de novo. [all] traz também a lista das
     * maiores criptomoedas.
     */
    suspend fun refresh(keys: Collection<String>, all: Boolean = false) {
        open(); mature(); val k = keys.toSet()
        coins(k, all)
        if (k.any { it.startsWith("fx:") || it.startsWith("metal:") }) exchange()
        bulletins(k); indexes(k); yields(k)
        if (k.any { it.startsWith("bond:") }) papers()
        funds.refresh(k)
        mature(); save()
    }
    /** Pede tudo de novo, porque a pessoa apertou Atualizar. */
    fun hurry() { due.keys.filter { !it.startsWith("linha") && !it.startsWith("fundos") }.forEach { due.remove(it) } }
    /** Quantos segundos até valer a pena perguntar de novo alguma coisa. */
    fun rest(): Long = ((due.values.minOrNull() ?: 0) - Moment.now()).coerceIn(5, 600)
    /** As esperas daqui, pelo relógio que não para com a TV dormindo. */
    internal var patience = Patience { System.nanoTime() / 1_000_000 }
    /** A TV acendeu, ou o launcher voltou à frente: o que envelheceu nesse tempo aparece logo como parado, e o que já passou da hora é pedido agora. */
    fun look() { mature(); patience.nudge() }
    /** Mantém os ativos em dia enquanto a tela que os mostra estiver aberta. Com outro aplicativo por cima dela, ninguém é perguntado. */
    suspend fun follow(keys: Collection<String>, all: Boolean = false, more: suspend () -> Unit = {}) {
        while (true) { refresh(keys, all); more(); idle { next(keys, all) }; while (!awake()) patience.rest(20_000, eager = true) }
    }
    /** Espera a próxima pergunta. A cada meio minuto, confere se o que está na tela envelheceu: isso não pergunta nada a ninguém. */
    private suspend fun idle(left: () -> Long) { while (true) { val s = left(); if (patience.rest(minOf(s, beat) * 1000) || s <= beat) return; mature() } }
    /** O meio minuto. Só os testes mudam. */
    internal var beat = 30L
    /** Em quantos segundos vale a pena conferir de novo estes ativos. */
    fun wait(keys: Collection<String>): Long = next(keys, false).coerceAtLeast(30)
    /** Em quanto tempo o próximo preço destes ativos fica pronto. */
    private fun next(keys: Collection<String>, all: Boolean): Long {
        val now = Moment.now(); val on = listOfNotNull(if (all) due["maiores"] else null, if (keys.any { it.startsWith("coin:") }) due["cripto"] else null, if (!all && keys.any { it.startsWith("coin:") }) due["vez"] else null) + due.filterKeys { it in keys || it.startsWith("ptax ") && "fx:" + it.substringAfter(' ') in keys || it == "cambio" && keys.any { k -> k.startsWith("fx:") || k.startsWith("metal:") } || it == "titulos" && keys.any { k -> k.startsWith("bond:") } }.values
        return ((on.minOrNull() ?: (now + 300)) - now).coerceIn(5, 600)
    }

    // ---- O que está na tela inicial ----

    private val shown = HashMap<String, Int>(); private var job: Job? = null
    /** Só nos testes e no launcher: se há alguém vendo a tela. */
    var awake: () -> Boolean = { true }
    /** Um cartão com este ativo apareceu. Enquanto houver um, os preços dele são conferidos, mas só com o launcher na frente. */
    fun show(key: String) { shown[key] = (shown[key] ?: 0) + 1; job?.cancel(); job = scope.launch { delay(400); open(); while (isActive) { if (awake()) { val on = shown.keys.toList(); refresh(on); lines(on) }; if (awake()) idle { next(shown.keys, false).coerceAtLeast(30) } else patience.rest(20_000, eager = true) } } }
    fun hide(key: String) { val n = (shown[key] ?: 1) - 1; if (n <= 0) shown.remove(key) else shown[key] = n; if (shown.isEmpty()) { job?.cancel(); job = null } }

    // ---- A história ----

    private val tracks = object : LinkedHashMap<String, Pair<Long, Track>>(16, 0.75f, true) { override fun removeEldestEntry(e: MutableMap.MutableEntry<String, Pair<Long, Track>>?) = size > 40 }

    /** Os períodos que a fonte de cada ativo alcança. */
    fun spans(a: Asset): List<Span> = when (a.kind) {
        Kind.COIN -> listOf(Span.DAY, Span.WEEK, Span.MONTH, Span.QUARTER, Span.HALF, Span.YEAR) + if (a.symbol in Assets.long && Assets.isCoin(a.symbol)) listOf(Span.FIVE, Span.ALL) else emptyList()
        Kind.MONEY, Kind.METAL -> listOf(Span.MONTH, Span.QUARTER, Span.HALF, Span.YEAR, Span.FIVE, Span.ALL)
        Kind.RATE -> if (Rates.of(a.code)?.from == Rate.From.TREASURY) listOf(Span.QUARTER, Span.YEAR) else listOf(Span.YEAR, Span.FIVE, Span.TEN)
        Kind.BOND -> listOf(Span.MONTH, Span.QUARTER, Span.HALF, Span.YEAR)
        Kind.FUND -> listOf(Span.MONTH, Span.QUARTER)
    }
    private fun name(key: String, span: Span, unit: String) = "h-" + (key + "-" + span.name + "-" + unit + if (key.startsWith("metal") && grams) "-g" else "").replace(Regex("[^A-Za-z0-9-]+"), "_").take(110)
    /** O que já se sabe da história de um ativo, sem perguntar nada. */
    fun track(key: String, span: Span): Track? = tracks[name(key, span, money)]?.second
    /** Quanto uma criptomoeda mudou em sete dias: o número do gráfico da semana, na moeda da pessoa, quando ele já veio. Sem ele, o da fonte, que é em dólar. */
    fun week(a: Asset, q: Quote): Double? = track(a.key, Span.WEEK)?.upTo(q)?.change ?: q.week
    /** A história de um ativo na moeda da pessoa. Sem internet, a última que foi lida, com [Track.last] no dia em que ela parou. */
    suspend fun history(a: Asset, span: Span): Track? {
        val unit = money; val id = name(a.key, span, unit); val now = Moment.now()
        val fresh = when { a.kind != Kind.COIN -> 3 * 3600L; span == Span.DAY -> 600L; span == Span.WEEK -> 1800L; else -> 3600L }
        tracks[id]?.let { (at, t) -> if (now - at < fresh) return t }
        val old = tracks[id]?.second ?: withContext(Dispatchers.IO) { read(id, Line.serializer()) }?.takeIf { it.at.size > 1 }?.let { l -> val t = Track(bars(l), l.unit, l.o.isNotEmpty(), daily(span)); tracks[id] = l.read to t; if (now - l.read < fresh) return t; t }
        val got = load(a, span, unit)?.takeIf { it.bars.size > 1 } ?: return old
        if (unit != money) return got
        tracks[id] = now to got; withContext(Dispatchers.IO) { write(id, Line.serializer(), line(got.bars, got.candles, got.unit, now)) }; tidy()
        return got
    }
    private var tidied = false
    /** O que ninguém abre há dois meses sai do disco. */
    private suspend fun tidy() { if (tidied) return; tidied = true; withContext(Dispatchers.IO) { dir.listFiles()?.filter { (it.name.startsWith("h-") || it.name.startsWith("f-")) && System.currentTimeMillis() - it.lastModified() > 60L * 86_400_000 }?.forEach { it.delete() } } }

    /** Se cada ponto é um dia. Só assim a média de vinte dias é mesmo de vinte dias: nos períodos longos, cada ponto é uma semana ou um mês. */
    private fun daily(span: Span) = span.days in 30..365
    private suspend fun load(a: Asset, span: Span, unit: String): Track? = when (a.kind) {
        Kind.COIN -> coin(a, span, unit)
        Kind.MONEY -> reference(a.code, span, unit)?.let { Track(it, unit, daily = daily(span)) }
        Kind.METAL -> reference(a.code, span, unit)?.let { l -> Track(if (grams) l.map { Bar(it.at, it.close / OUNCE) } else l, unit, daily = daily(span)) }
        Kind.RATE -> Rates.of(a.code)?.let { x -> (if (x.from == Rate.From.BACEN) ask(Source.BACEN, 30_000) { BankRead.series(json(sgs(x.series, Moment.today().minusDays(span.days.toLong() + if (x.monthly) 31 else 0))), Moment.today()) } else american(x, span))?.let { Track(it, "%") } }
        // Um dia do arquivo tem uns 5 mil caracteres, e um ano, uns 252 dias.
        Kind.BOND -> months[a.code]?.takeIf { span == Span.MONTH }?.filter { it.at >= Moment.today().minusDays(span.days.toLong()).stamp() }?.takeIf { it.size > 1 }?.let { Track(it, "BRL") } ?: run { val n = (span.days * 0.72 * 5_100).toInt() + 20_000; ask(Source.TESOURO, 60_000) { BondRead.history(BondRead.rows(start(BONDS, n)), a.code) }?.let { l -> val from = Moment.today().minusDays(span.days.toLong()).stamp(); Track(l.filter { it.at >= from }, "BRL") } }
        Kind.FUND -> funds.history(a.code, span)?.let { Track(it, "BRL") }
    }
    /** A taxa de referência entre duas moedas. Nos períodos longos, um valor por semana ou por mês, que é o que cabe na tela. */
    private suspend fun reference(from: String, span: Span, to: String): List<Bar>? {
        val group = if (span == Span.FIVE || span == Span.TEN) "&group=week" else if (span == Span.ALL) "&group=month" else ""
        val since = if (span == Span.ALL) LocalDate.of(1994, 7, 1) else Moment.today().minusDays(span.days.toLong())
        return ask(Source.FRANKFURTER, 30_000) { MoneyRead.rates(json("$BANKS/rates?base=$from&quotes=$to&from=$since$group"))[to].orEmpty() }
    }
    private suspend fun american(x: Rate, span: Span): List<Bar>? {
        val today = Moment.today(); val out = ArrayList<Bar>()
        if (span == Span.QUARTER) for (n in 3 downTo 0) out += ask(Source.TREASURY) { YieldRead.days(web(treasury("field_tdr_date_value_month=${today.minusMonths(n.toLong()).format(MONTH)}"))) }?.get(x.series).orEmpty()
        else for (y in listOf(today.year - 1, today.year)) out += ask(Source.TREASURY, 40_000) { YieldRead.days(web(treasury("field_tdr_date_value=$y"))) }?.get(x.series).orEmpty()
        val from = today.minusDays(span.days.toLong()).stamp(); return out.filter { it.at >= from }.distinctBy { it.at }.sortedBy { it.at }
    }
    private suspend fun coin(a: Asset, span: Span, unit: String): Track? {
        val u = coinUnit(unit)
        if (span == Span.FIVE || span == Span.ALL) return reference(a.symbol, span, u)?.let { Track(it, u, daily = false) }
        val dollars = when (span) {
            Span.DAY -> ask(Source.COINLORE) { CoinRead.day(json("$LORE/coin/history/?id=${a.code}&interval=30m")) }
            Span.WEEK -> ask(Source.COINLORE) { CoinRead.line(json("$LORE/sparklines/?ids=${a.code}&period=7d"), a.code) }
            // Um ano de cada vez: os períodos menores saem dele, sem outra pergunta.
            else -> year(a)
        } ?: return null
        val q = quotes[a.key]; val now = q?.takeIf { it.usd > 0 && it.at > (dollars.lastOrNull()?.at ?: 0) }; val candles = span != Span.DAY && span != Span.WEEK
        val from = if (candles) Moment.today().minusDays(span.days.toLong()).stamp() else 0
        val l = dollars.filter { it.at >= from } + if (now != null && !candles) listOf(Bar(now.at, now.usd)) else emptyList()
        if (u == "USD") return Track(l, "USD", candles, candles)
        // Num dia, o câmbio é o da própria fonte. Nos outros, o de cada dia: o gráfico em reais não é o em dólar com outra régua.
        val fx = if (span == Span.DAY) emptyList() else rate(u, if (span == Span.WEEK) Span.MONTH else Span.YEAR) ?: return null
        val flat = if (q != null && q.usd > 0 && q.unit == u) q.price / q.usd else null
        return Track(if (span == Span.DAY) l.map { Bar(it.at, it.close * (flat ?: return null)) } else Sums.turn(l, fx), u, candles, candles)
    }
    private val years = object : LinkedHashMap<String, Pair<Long, List<Bar>>>(8, 0.75f, true) { override fun removeEldestEntry(e: MutableMap.MutableEntry<String, Pair<Long, List<Bar>>>?) = size > 12 }
    private suspend fun year(a: Asset): List<Bar>? { years[a.code]?.let { (at, l) -> if (Moment.now() - at < 3600) return l }; val r = ask(Source.COINLORE) { CoinRead.candles(json("$LORE/coin/ohlcv/?coin=${a.code}&limit=365")) } ?: return null; years[a.code] = Moment.now() to r; return r }
    /** Quanto valia um dólar em cada dia, na moeda [unit]. */
    private suspend fun rate(unit: String, span: Span): List<Bar>? = Assets.of("fx:USD")?.let { usd -> if (unit == money) history(usd, span)?.bars else reference("USD", span, unit) }
    /** Uma série do Banco Central inteira, desde [from]: serve às contas de rendimento. */
    internal suspend fun series(number: Int, from: LocalDate): List<Bar>? {
        val id = "s-$number-$from"; val at = tracks[id]; if (at != null && Moment.now() - at.first < 6 * 3600) return at.second.bars
        val r = ask(Source.BACEN, 40_000) { BankRead.series(json(sgs(number, from)), Moment.today()) }?.takeIf { it.isNotEmpty() } ?: return at?.second?.bars
        tracks[id] = Moment.now() to Track(r, "%"); return r
    }
    /** O preço mais alto da história de uma criptomoeda, na fonte, em dólar. */
    internal val peaks = mutableStateMapOf<String, Pair<Double, Long>>()
    suspend fun peak(a: Asset) { if (a.kind != Kind.COIN || a.code in peaks) return; ask(Source.COINLORE) { CoinRead.peak(json("$LORE/coin/info/?id=${a.code}")) ?: (0.0 to 0L) }?.let { peaks[a.code] = it } }

    // ---- Procurar ----

    /** Procura em tudo: primeiro no que a TV já sabe, depois na CoinLore, que conhece mais de quinze mil moedas digitais. */
    suspend fun find(words: String): List<Asset> {
        val w = Text.key(words); if (w.isEmpty()) return emptyList()
        if (brazil) funds.open()
        val here = (Assets.coins + Assets.monies.filter { it.code != money } + Assets.metals + Assets.rates.filter { brazil || Rates.of(it.code)?.from == Rate.From.TREASURY } + (if (brazil) bonds + funds.all() else emptyList()) + top).distinctBy { it.key }
        fun score(a: Asset): Int { val n = Text.key(a.title); val s = Text.key(a.symbol); val c = Text.key(a.code); return when { s == w || c == w -> 0; n == w -> 1; n.startsWith(w) -> 2; s.startsWith(w) -> 3; w.split(' ').all { it in n } -> 4; a.kind == Kind.FUND && w.length > 7 && a.code.startsWith(w.filter { it.isDigit() }.ifEmpty { "x" }) -> 1; else -> 9 } }
        val known = here.map { it to score(it) }.filter { it.second < 9 }.sortedBy { it.second }.map { it.first }.take(60)
        val far = if (w.length < 2) null else ask(Source.COINLORE) { CoinRead.found(json("$LORE/search/?q=${Http.enc(words.trim())}")) }
        return (known + far.orEmpty().filter { !Assets.shadow(it.symbol, it.name) }).distinctBy { it.key }.take(80)
    }

    /** Os fundos de investimento, que vêm num arquivo por mês. */
    val funds = Funds(this)
    internal suspend fun <T : Any> asking(from: Source, limit: Long, what: suspend () -> T): T? = ask(from, limit, what)
    internal fun isReady(what: String) = ready(what)
    internal fun settled(what: String, ok: Boolean, good: Long, bad: Long) = settle(what, ok, good, bad)
    internal val place get() = dir
    internal fun changed() { turn++ }

    /** De onde veio o preço que está na tela. */
    fun source(a: Asset, q: Quote?): Source = when (a.kind) { Kind.COIN -> Source.COINLORE; Kind.MONEY -> if (q != null && !q.day) Source.BACEN else Source.FRANKFURTER; Kind.METAL -> Source.FRANKFURTER; Kind.RATE -> if (Rates.of(a.code)?.from == Rate.From.TREASURY) Source.TREASURY else Source.BACEN; Kind.BOND -> Source.TESOURO; Kind.FUND -> Source.CVM }
    /** Um preço que já devia ter mudado e não mudou: a internet caiu ou a fonte parou. */
    fun stale(a: Asset, q: Quote, now: Long = Moment.now()): Boolean { age; return gone(a.kind, a.code, q, now) }
    private fun gone(kind: Kind, code: String, q: Quote, now: Long): Boolean = when (kind) { Kind.COIN -> now - q.at > 10 * 60; Kind.MONEY, Kind.METAL, Kind.BOND -> now - q.at > 6 * 86_400; Kind.RATE -> now - q.at > (if (Rates.of(code)?.monthly == true) 100 else 12) * 86_400L; Kind.FUND -> now - q.at > 12 * 86_400 }
    /** Muda quando um preço passa da hora sem ter chegado outro, e quando vira o dia: sem isto, numa tela aberta, um preço parado continuaria com cara de novo. */
    private var age by mutableIntStateOf(0)
    private var elders: Set<String> = emptySet(); private var today: LocalDate? = null; private var latest = 0L
    internal fun mature() {
        // Uma TV que ligou com a hora adiantada e a acertou para trás ficaria esperando uma hora que já não vem: tudo volta a ser pedido.
        val now = Moment.now(); if (now < latest - 60) due.clear(); latest = now; val old = quotes.entries.filter { (key, q) -> val tag = key.substringBefore(':'); Kind.entries.firstOrNull { it.tag == tag }?.let { gone(it, key.substringAfter(':'), q, now) } == true }.mapTo(HashSet()) { it.key }
        val day = Moment.today(); if (old != elders || day != today) { elders = old; today = day; age++ }
    }

    companion object {
        /** A lista que a pessoa apagou inteira: vazia por escolha, e não por nunca ter sido mexida. */
        private const val NONE = "-"
        const val LORE_STEP = 120
        const val OUNCE = 31.1034768
        private const val LORE = "https://api.coinlore.net/api/v2"
        private const val BANKS = "https://api.frankfurter.dev/v2"
        private const val SGS = "https://api.bcb.gov.br/dados/serie/bcdata.sgs"
        private const val OLINDA = "https://olinda.bcb.gov.br/olinda/servico"
        private const val BONDS = "https://www.tesourotransparente.gov.br/ckan/dataset/df56aa42-484a-4a59-8184-7676580c81e3/resource/796d2059-14e9-44e3-80c9-2d9e30b405c1/download/precotaxatesourodireto.csv"
        private val BR = DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.ROOT)
        private val MONTH = DateTimeFormatter.ofPattern("yyyyMM", Locale.ROOT)
        private val BRASILIA = ZoneId.of("America/Sao_Paulo")
        private val PTAX = listOf("USD", "EUR", "GBP", "JPY", "CHF", "CAD", "AUD", "SEK", "NOK", "DKK")
        private val LORE_MONEY = setOf("USD", "BRL", "EUR", "GBP", "JPY", "CHF", "CAD", "AUD", "CNY", "ARS", "PYG", "UYU", "CLP", "COP", "PEN", "BOB", "MXN", "INR", "KRW", "RUB", "TRY", "ZAR", "NZD", "SEK", "NOK", "DKK", "PLN", "CZK", "HUF", "ILS", "SGD", "HKD", "TWD", "THB", "IDR", "SAR", "AED", "EGP", "UAH", "VES")

        /** A moeda do país da TV, se as fontes a conhecem. */
        fun native(system: Locale = Locale.getDefault()): String = runCatching { java.util.Currency.getInstance(system).currencyCode }.getOrNull()?.takeIf { it in LORE_MONEY } ?: if (I18n.current.tag == "pt-BR") "BRL" else "USD"
        /** A lista de quem abre pela primeira vez: um pouco de cada tipo, para a tela já mostrar o que sabe fazer. */
        fun starter(unit: String): List<String> = (listOf("coin:90", "coin:80", "coin:58", "fx:USD", "fx:EUR", "metal:XAU") + if (unit == "BRL") listOf("rate:selic", "rate:ipca12") else listOf("metal:XAG", "rate:us10y")).filter { it != "fx:$unit" }
    }
}

/** A busca não liga para acento nem para maiúscula. */
internal object Text { private val marks = Regex("\\p{Mn}+"); fun key(s: String) = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replace(marks, "").lowercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{Nd}+ ]+"), " ").replace(Regex(" +"), " ").trim() }
