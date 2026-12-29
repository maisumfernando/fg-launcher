package com.fglauncher.app

import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import com.fglauncher.app.core.Config
import com.fglauncher.app.core.Patience
import com.fglauncher.app.core.Store
import com.fglauncher.app.football.Moment
import com.fglauncher.app.market.Asset
import com.fglauncher.app.market.Assets
import com.fglauncher.app.market.BankRead
import com.fglauncher.app.market.Bar
import com.fglauncher.app.market.Bell
import com.fglauncher.app.market.BondRead
import com.fglauncher.app.market.Bonds
import com.fglauncher.app.market.CoinRead
import com.fglauncher.app.market.Kind
import com.fglauncher.app.market.MarketRepo
import com.fglauncher.app.market.MarketWatch
import com.fglauncher.app.market.Quote
import com.fglauncher.app.market.Rates
import com.fglauncher.app.market.Show
import com.fglauncher.app.market.Source
import com.fglauncher.app.market.Span
import com.fglauncher.app.market.Sums
import com.fglauncher.app.market.Track
import com.fglauncher.app.market.dayOf
import com.fglauncher.app.market.stamp
import com.fglauncher.app.ui.tools.numberOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

/** As Cotações sem tela: o que cada fonte respondeu num dia de verdade, as contas em cima disso e o que acontece quando ninguém responde. */
class CotacoesTest {
    private val zone = TimeZone.getDefault(); private val lingua = Locale.getDefault()
    private val dir = File(System.getProperty("java.io.tmpdir"), "cotacoes-${System.nanoTime()}")
    private val scope = CoroutineScope(Dispatchers.Default)
    private val falso by lazy { MercadoFalso(File("src/androidTest/assets/cotacoes.zip").inputStream()) }
    private fun repo(money: String = "BRL"): MarketRepo { Locale.setDefault(if (money == "BRL") Locale.forLanguageTag("pt-BR") else Locale.US); return MarketRepo({ dir }, scope).also { falso.liga(it); it.funds.shelf = { File("src/main/assets/fundos.txt").readText() } } }
    private fun moeda(id: String) = Assets.of("coin:$id")!!

    @Before fun arruma() {
        TimeZone.setDefault(TimeZone.getTimeZone("America/Sao_Paulo")); Locale.setDefault(Locale.forLanguageTag("pt-BR"))
        Show.forTests({ v -> val a = abs(v); if (a >= 1e12) "%.2f tri".format(v / 1e12) else if (a >= 1e9) "%.2f bi".format(v / 1e9) else if (a >= 1e6) "%.2f mi".format(v / 1e6) else "%.0f".format(v) }, { _, s -> mapOf("dMMM" to "d MMM", "dMMMyyyy" to "d MMM yyyy", "Hm" to "HH:mm", "hm" to "h:mm a").getOrDefault(s, s) })
    }
    @After fun desfaz() { TimeZone.setDefault(zone); Locale.setDefault(lingua); Moment.clock = { System.currentTimeMillis() / 1000 }; scope.cancel(); dir.deleteRecursively() }

    // ---- As fontes ----

    @Test fun `cada fonte e lida e cada preco leva a hora dela e nao a da TV`() = runBlocking {
        val r = repo(); r.refresh(Assets.coins.map { it.key } + listOf("fx:USD", "fx:EUR", "fx:ARS", "metal:XAU", "bond:x") + Assets.rates.map { it.key }, true); r.picture()
        val btc = r.quotes["coin:90"]!!; assertEquals("BRL", btc.unit); assertEquals(272210.8378942379, btc.price, 0.01); assertEquals(47918.571578947, btc.usd, 0.01); assertEquals(-1.07, btc.move!!, 0.01); assertEquals(1, btc.rank); assertEquals(21_000_000.0, btc.most, 0.0)
        assertTrue("a hora é a da fonte, antes da de agora: ${btc.at}", btc.at < MercadoFalso.AGORA && MercadoFalso.AGORA - btc.at < 600); assertFalse(r.stale(moeda("90"), btc))
        val usd = r.quotes["fx:USD"]!!; assertEquals("a PTAX do Banco Central", Source.BACEN, r.source(Assets.of("fx:USD")!!, usd)); assertFalse("ela tem hora", usd.day); assertTrue("a compra é menor do que a venda", usd.sell in 5.0..usd.price)
        val ars = r.quotes["fx:ARS"]!!; assertTrue("o peso só tem dia", ars.day); assertEquals(Source.FRANKFURTER, r.source(Assets.of("fx:ARS")!!, ars))
        val ouro = r.quotes["metal:XAU"]!!; assertTrue("no Brasil, por grama: ${ouro.price}", ouro.price in 500.0..900.0); r.grams = false
        assertEquals(13.75, r.quotes["rate:selic"]!!.price, 0.001); assertEquals(14.0, r.quotes["rate:selic"]!!.before!!, 0.001); assertEquals(LocalDate.of(2026, 9, 17), dayOf(r.quotes["rate:selic"]!!.since)); assertEquals(4.82, r.quotes["rate:ipca12"]!!.price, 0.001)
        for (x in Rates.all) assertNotNull("a taxa ${x.code} chegou", r.quotes["rate:${x.code}"])
        assertTrue("mais de cinquenta títulos: ${r.bonds.size}", r.bonds.size > 50); val b = r.quotes["bond:ipca-2035-05-15"]!!; assertTrue("o preço de comprar é maior do que o de vender", b.price > b.sell && b.rate!! < b.sellRate!!)
        assertTrue("as repetidas saem das maiores", r.top.size in 70..100 && r.top.none { it.symbol in setOf("WBTC", "STETH", "WETH") }); assertEquals("coin:90", r.top.first().key)
        assertEquals(12, r.mood!!.first); assertTrue(r.world!!.bitcoin in 40.0..70.0); assertEquals(setOf("Selic", "IPCA", "Câmbio", "PIB Total"), r.guesses.map { it.what }.toSet()); assertEquals("nenhuma fonte falhou: ${r.lost.keys} ${falso.falta}", 0, r.lost.size)
    }

    @Test fun `quem usa outra moeda ve tudo nela e as taxas dos Estados Unidos`() = runBlocking {
        val r = repo("USD"); assertEquals("USD", r.money); r.refresh(r.mine); assertEquals(47918.57, r.quotes["coin:90"]!!.price, 0.01); assertTrue(r.quotes["fx:EUR"]!!.price in 0.9..1.3); assertNull("o dólar em dólar não é um preço", r.quotes["fx:USD"]); assertTrue("por onça", r.quotes["metal:XAU"]!!.price > 2_000)
        assertTrue("rate:us10y" in r.mine && "rate:selic" !in r.mine); assertTrue(r.quotes["rate:us10y"]!!.price in 1.0..9.0)
    }

    @Test fun `a historia de cada ativo alcanca o periodo pedido na moeda da pessoa`() = runBlocking {
        val r = repo(); r.refresh(listOf("coin:90", "fx:USD"))
        for ((k, spans) in listOf("coin:90" to listOf(Span.DAY, Span.WEEK, Span.MONTH, Span.YEAR, Span.FIVE, Span.ALL), "fx:USD" to listOf(Span.MONTH, Span.YEAR, Span.FIVE, Span.ALL), "metal:XAU" to listOf(Span.YEAR), "rate:selic" to listOf(Span.YEAR, Span.FIVE), "bond:ipca-2035-05-15" to listOf(Span.YEAR))) for (s in spans) {
            val a = Assets.of(k)!!; val h = r.history(a, s); assertNotNull("$k em $s: ${falso.falta}", h); h!!
            assertEquals(if (a.kind == Kind.RATE) "%" else "BRL", h.unit); assertEquals("os dias em ordem, sem repetir", h.bars.map { it.at }.distinct().sorted(), h.bars.map { it.at })
            if (s != Span.ALL) { val dias = (h.bars.last().at - h.bars.first().at) / 86_400.0; assertTrue("$k em $s cobre $dias dias", dias > s.days * 0.8 && dias < s.days * 1.1 + 2) }
            if (a.kind != Kind.RATE) assertEquals("médias por dia só em pontos por dia: $k $s", s.days in 30..365, h.daily) // Um juro não tem médias na tela.
        }
        val ano = r.history(moeda("90"), Span.YEAR)!!; assertTrue(ano.candles && ano.bars.all { it.low <= minOf(it.open, it.close) * 1.0001 && it.high >= maxOf(it.open, it.close) * 0.9999 })
        val antes = falso.perguntas.size; r.history(moeda("90"), Span.MONTH); r.history(moeda("90"), Span.HALF); assertTrue("os períodos menores saem do ano já lido: ${falso.perguntas.drop(antes)}", falso.perguntas.drop(antes).none { "ohlcv" in it })
    }

    // ---- Quando ninguém responde ----

    @Test fun `sem internet fica o ultimo preco com a hora dele e a tela diz que parou`() = runBlocking {
        val r = repo(); r.refresh(r.mine); r.save(true); val btc = r.quotes["coin:90"]!!
        falso.fora = true; r.hurry(); r.refresh(r.mine); assertEquals("o preço continua o mesmo, com a mesma hora", btc, r.quotes["coin:90"]); assertTrue(r.lost.containsKey(Source.COINLORE))
        // Vinte minutos depois, o preço já não vale como de agora.
        Moment.clock = { MercadoFalso.AGORA + 20 * 60 }; assertTrue(r.stale(moeda("90"), r.quotes["coin:90"]!!)); assertFalse("a Selic não envelhece em vinte minutos", r.stale(Assets.of("rate:selic")!!, r.quotes["rate:selic"]!!))
        // A TV foi desligada e ligada: o que estava guardado volta, ainda com a hora antiga.
        val outro = MarketRepo({ dir }, scope).also { falso.liga(it) }; Moment.clock = { MercadoFalso.AGORA + 3 * 86_400 }; outro.open(); assertEquals(btc.at, outro.quotes["coin:90"]!!.at); assertTrue(outro.stale(moeda("90"), outro.quotes["coin:90"]!!)); assertNull("e o que nunca foi lido não aparece inventado", outro.quotes["coin:80000"])
        falso.fora = false; outro.breath = { 0 }; outro.hurry(); outro.refresh(listOf("coin:90")); assertTrue("a internet voltou, e a marca some", outro.lost.isEmpty())
    }

    /** O que uma tela aberta estaria mostrando: ela só se refaz quando algo que ela leu muda. */
    private fun naTela(ler: () -> Boolean): List<Boolean> { val l = java.util.Collections.synchronizedList(ArrayList<Boolean>()); scope.launch { snapshotFlow(ler).collect { l += it } }; return l }
    private fun logo(o_que: String, f: () -> Boolean) { val fim = System.nanoTime() + 5_000_000_000; while (!f()) { Snapshot.sendApplyNotifications(); assertTrue(o_que, System.nanoTime() < fim); Thread.sleep(10) } }

    @Test fun `com a tela aberta e a fonte calada o preco passa a parado sem ninguem mexer`() = runBlocking {
        val r = repo(); r.refresh(listOf("coin:90")); val q = r.quotes["coin:90"]!!; val vi = naTela { r.stale(moeda("90"), q) }; logo("começa em dia") { vi.toList() == listOf(false) }
        falso.fora = true; Moment.clock = { MercadoFalso.AGORA + 11 * 60 }; r.refresh(listOf("coin:90")); logo("a tela percebe: $vi") { vi.lastOrNull() == true }
    }

    @Test fun `o mesmo preco com um carimbo mais novo continua com a hora em que apareceu`() = runBlocking {
        val r = repo(); val l = listOf("coin:90"); r.refresh(l); val at = r.quotes["coin:90"]!!.at
        fun depois(s: Long, preco: String? = null) { Moment.clock = { MercadoFalso.AGORA + s }; falso.troca = { u, j -> if ("/ticker/" !in u) j else j.replace("19:16:02Z", java.time.Instant.ofEpochSecond(at + s).toString().substringAfter('T')).let { if (preco == null) it else it.replace("47918.571578947", preco) } }; r.hurry() }
        depois(60); r.refresh(l); assertEquals("os mesmos números, um minuto depois", at, r.quotes["coin:90"]!!.at)
        depois(11 * 60); r.refresh(l); assertTrue("a fonte responde, mas parou", r.stale(moeda("90"), r.quotes["coin:90"]!!)); assertTrue(r.lost.isEmpty())
        depois(13 * 60, "47920.5"); r.refresh(l); assertEquals("um preço novo leva a hora nova", at + 13 * 60, r.quotes["coin:90"]!!.at); assertFalse(r.stale(moeda("90"), r.quotes["coin:90"]!!))
    }

    @Test fun `entre uma pergunta e a outra a idade do preco tambem e conferida`() = runBlocking {
        val r = repo(); r.beat = 1; scope.launch { r.follow(listOf("coin:90")) }; logo("o primeiro preço") { r.quotes["coin:90"] != null }
        val q = r.quotes["coin:90"]!!; val tela = naTela { r.stale(moeda("90"), q) }; logo("em dia") { tela.toList() == listOf(false) }; val n = falso.perguntas.size
        // Onze minutos em que nada está para ser perguntado.
        r.settled("cripto", true, 100_000, 0); Moment.clock = { MercadoFalso.AGORA + 11 * 60 }; logo("percebe sozinha: $tela") { tela.lastOrNull() == true }; assertEquals("e sem perguntar nada", emptyList<String>(), falso.perguntas.drop(n))
    }

    @Test fun `a TV que acerta o relogio para tras nao fica com o preco preso`() = runBlocking {
        val r = repo(); Moment.clock = { MercadoFalso.AGORA + 86_400 }; r.refresh(listOf("coin:90")); val n = falso.perguntas.size; Moment.clock = { MercadoFalso.AGORA }; r.refresh(listOf("coin:90")); assertTrue("pergunta de novo", falso.perguntas.size > n)
        val m = falso.perguntas.size; r.refresh(listOf("coin:90")); assertEquals("uma vez só", m, falso.perguntas.size)
    }

    @Test fun `a TV acende e o preco da vespera aparece parado na hora e um novo e pedido`() = runBlocking {
        val r = repo(); var ms = 0L; r.patience = Patience { ms }; var frente = true; r.awake = { frente }; val l = listOf("coin:90"); scope.launch { r.follow(l) }; logo("o primeiro preço") { r.quotes["coin:90"] != null }; val q = r.quotes["coin:90"]!!; val vi = naTela { r.stale(moeda("90"), q) }
        logo("em dia") { vi.toList() == listOf(false) }; Thread.sleep(200); val n = falso.perguntas.size; r.look(); Thread.sleep(200); assertEquals("ainda não passou da hora", n, falso.perguntas.size)
        // Oito horas com a TV apagada: o relógio das corrotinas não andou, os outros dois sim. A internet dela ainda não voltou.
        falso.fora = true; Moment.clock = { MercadoFalso.AGORA + 8 * 3600 }; ms += 8 * 3600_000L; r.look(); logo("o velho aparece parado") { vi.lastOrNull() == true }; logo("e um novo é pedido") { falso.perguntas.size > n }
        // Com outro aplicativo na frente, silêncio; na volta, a pergunta sai logo.
        frente = false; Moment.clock = { MercadoFalso.AGORA + 9 * 3600 }; ms += 3600_000L; r.look(); Thread.sleep(300); val m = falso.perguntas.size; Moment.clock = { MercadoFalso.AGORA + 10 * 3600 }; ms += 3600_000L; r.look(); Thread.sleep(300); assertEquals("ninguém é perguntado", m, falso.perguntas.size)
        frente = true; r.look(); logo("e volta a perguntar") { falso.perguntas.size > m }
    }

    @Test fun `uma pagina de recusa com codigo de que deu certo nao vira preco`() = runBlocking {
        val r = repo(); r.refresh(listOf("rate:selic")); val antes = r.quotes["rate:selic"]!!
        falso.troca = { _, _ -> "<!DOCTYPE html><html><body>Acesso negado</body></html>" }; r.hurry(); r.refresh(listOf("rate:selic", "rate:cdi")); assertEquals(antes, r.quotes["rate:selic"]); assertNull(r.quotes["rate:cdi"]); assertTrue(r.lost.containsKey(Source.BACEN))
    }

    @Test fun `ninguem e perguntado antes da hora`() = runBlocking {
        val r = repo(); val l = listOf("coin:90", "coin:58", "fx:USD", "fx:ARS", "rate:selic", "bond:x"); r.refresh(l); val n = falso.perguntas.size; repeat(5) { r.refresh(l) }; assertEquals("nada mudou, nada se pergunta: ${falso.perguntas.drop(n)}", n, falso.perguntas.size)
        Moment.clock = { MercadoFalso.AGORA + 131 }; r.refresh(l); assertEquals("dois minutos depois, só as criptomoedas: ${falso.perguntas.drop(n)}", listOf("/ticker/"), falso.perguntas.drop(n).map { "/" + it.substringAfter("/v2/").substringBefore('/') + "/" })
        assertTrue("nenhuma pergunta leva o que a pessoa tem", falso.perguntas.none { "0.05" in it })
    }

    /**
     * A CoinLore como ela é: um carimbo por minuto, um preço novo a cada dois, e a internet guardando dois minutos cada resposta dela. Uma hora
     * com a tela aberta: em quantos segundos cada preço novo aparece, um por um, depois dos primeiros cinco minutos.
     */
    private fun demora(todas: Boolean, comeca: Long): List<Long> = runBlocking {
        val r = repo(); val copias = HashMap<String, Pair<Long, String>>(); val l = listOf("coin:90"); var visto = -1L; val vi = ArrayList<Long>()
        falso.troca = { u, j -> if ("/ticker" !in u) j else copias[u]?.takeIf { Moment.now() - it.first < 120 }?.second ?: run { val m = (Moment.now() - 2) / 60
            j.replace(Regex("\"synced_at\":\"[^\"]+\""), "\"synced_at\":\"${java.time.Instant.ofEpochSecond(m * 60 + 2)}\"").replace(Regex("(\"id\":\"90\".*?\"price_usd\":)\"[^\"]+\""), "$1\"${m / 2}\"").also { copias[u] = Moment.now() to it } } }
        for (s in 0L until 3600) { val now = MercadoFalso.AGORA + comeca + s; Moment.clock = { now }; r.refresh(l, todas); val q = r.quotes["coin:90"]!!.usd.toLong(); if (q != visto) { if (s > 300) { assertTrue("um preço nunca volta atrás: $visto e $q", q > visto); vi += now - (q * 120 + 2) }; visto = q } }
        falso.troca = { _, j -> j }; vi
    }
    @Test fun `o preco novo de uma criptomoeda aparece segundos depois de existir`() {
        for (comeca in listOf(0L, 17L, 55L, 71L, 104L)) {
            val todas = demora(true, comeca); val uma = demora(false, comeca)
for ((onde, vi) in listOf("com a lista grande" to todas, "num ativo só" to uma)) { assertTrue("$onde: $vi", vi.size >= 24 && vi.sorted()[vi.size / 2] <= 21 && vi.count { it > 25 } <= 5 && vi.max() <= 150) }
        }
    }

    @Test fun `os fundos so sao baixados por quem segue um e so as linhas dele ficam`() = runBlocking {
        val r = repo(); r.refresh(r.mine); assertTrue("sem fundo na lista, nada da CVM", falso.perguntas.none { "cvm.gov.br" in it })
        r.funds.open(); assertTrue(r.funds.all().size > 3_000); val f = r.funds.all().first { it.code == "47178058000193" }; assertEquals("Bradesco Ações", f.name)
        r.refresh(listOf(f.key)); val q = r.quotes[f.key]; assertNotNull("a cota chegou: ${falso.falta}", q); assertTrue(q!!.day && q.price in 3.0..6.0 && q.supply > 500_000); assertTrue("no disco, só o fundo dele: ${File(dir, "cotacoes").list()!!.toList()}", File(dir, "cotacoes").list()!!.filter { it.startsWith("f-") }.all { f.code in it })
        val h = r.history(f, Span.QUARTER)!!; assertTrue("três meses de cotas: ${h.bars.size}", h.bars.size > 45)
    }

    @Test fun `a busca acha pela sigla pelo nome e sem acento`() = runBlocking {
        val r = repo(); r.refresh(listOf("bond:x")); assertEquals("coin:58", r.find("xrp").first().key); assertEquals("metal:XAU", r.find("ouro").first().key); assertEquals("fx:USD", r.find("dolar").first { it.kind == Kind.MONEY }.key)
        assertTrue(r.find("ipca+ 2035").any { it.key == "bond:ipca-2035-05-15" }); assertTrue(r.find("bradesco acoes").first().kind == Kind.FUND); assertEquals(emptyList<Asset>(), r.find("  "))
        falso.fora = true; assertEquals("sem internet, o que a TV já sabe continua", "coin:90", r.find("bitcoin").first().key)
    }

    // ---- A lista, a carteira e os avisos ----

    @Test fun `o aviso toca do lado certo e nunca com preco parado nem de outra moeda`() {
        val at = MercadoFalso.AGORA; Moment.clock = { at }; val r = repo(); fun q(v: Double, u: String = "BRL", quando: Long = at) = mapOf("coin:90" to Quote(v, u, at = quando))
        val sobe = Bell("coin:90", 300_000.0, "BRL", true, 1); val desce = Bell("coin:90", 250_000.0, "BRL", false, 2); fun toca(m: Map<String, Quote>) = MarketWatch.rung(listOf(sobe, desce), m) { a, x -> r.stale(a, x) }.map { it.first.id }
        assertEquals(emptyList<Long>(), toca(q(272_000.0))); assertEquals(listOf(1L), toca(q(300_000.0))); assertEquals(listOf(1L), toca(q(310_000.0))); assertEquals(listOf(2L), toca(q(249_999.0)))
        assertEquals("em dólar, o número é outro", emptyList<Long>(), toca(q(52_000.0, "USD"))); assertEquals("um preço de uma hora atrás não toca", emptyList<Long>(), toca(q(310_000.0, quando = at - 3600))); assertEquals(emptyList<Long>(), toca(emptyMap()))
    }

    @Test fun `quem ja arrumou os atalhos nao ganha o das cotacoes ao atualizar`() {
        fun le(text: String) = Store.parse(text)!!.current()
        fun volta(c: Config) = le(Store.json.encodeToString(Config.serializer(), c))
        val base = """"onboarded":true,"desk":{"known":true,"bare":true},"panelGrid":true,"panelTrio":true,"rowsWatch":true,"shortcutsTwo":true"""
        val fabrica = le("{$base}"); assertEquals("quem nunca mexeu recebe", "tool:market", fabrica.shortcutsBelow.last()); assertEquals(fabrica, volta(fabrica))
        val cima = le("""{$base,"shortcuts":["games","tools"]}"""); assertFalse("quem arrumou a fileira de cima fica com a de baixo como era", "tool:market" in cima.shortcutsBelow); assertEquals(Config.defaultBelow - "tool:market", cima.shortcutsBelow); assertEquals("e continua assim", cima, volta(cima))
        val baixo = le("""{$base,"shortcutsBelow":["sleep"]}"""); assertEquals(listOf("sleep"), baixo.shortcutsBelow); assertEquals(baixo, volta(baixo))
        val nova = Config().current().copy(shortcuts = listOf("tools")); assertTrue("numa instalação nova, mexer na de cima não tira nada da de baixo", "tool:market" in volta(nova).shortcutsBelow)
        val tirou = fabrica.copy(shortcutsBelow = fabrica.shortcutsBelow - "tool:market"); assertFalse("tirado, não volta", "tool:market" in volta(volta(tirou)).shortcutsBelow)
    }

    // ---- As contas ----

    @Test fun `o numero do periodo e o mesmo no grafico e na lista ao lado`() = runBlocking {
        val r = repo(); r.refresh(listOf("coin:90", "coin:58", "fx:USD", "fx:EUR", "metal:XAU", "bond:ipca-2035-05-15"), true); val today = Moment.today().stamp(); var seen = 0
        for (key in listOf("coin:90", "coin:58", "fx:USD", "fx:EUR", "metal:XAU", "bond:ipca-2035-05-15")) {
            val a = Assets.of(key)!!; val q = r.quotes[key]!!; val year = r.history(a, Span.YEAR) ?: continue; val all = year.upTo(q).bars
            for (s in listOf(Span.MONTH, Span.HALF, Span.YEAR)) { val l = r.history(a, s) ?: continue; val v = Sums.since(all, s.days, today) ?: continue; seen++; assertEquals("$key, $s", l.upTo(q).change, v, 0.005) }
        }
        assertTrue("conferidos: $seen", seen >= 10); val b = r.quotes["coin:90"]!!; r.history(moeda("90"), Span.WEEK); assertEquals("a semana, em reais, é a do gráfico", r.track("coin:90", Span.WEEK)!!.upTo(b).change, r.week(moeda("90"), b)!!, 1e-9)
    }

    @Test fun `as contas batem com as feitas a mao`() {
        assertEquals(listOf(null, null, 2.0, 3.0), Sums.average(listOf(1.0, 2.0, 3.0, 4.0), 3)); assertEquals(100.0, Sums.strength((1..20).map { it.toDouble() }).last()!!, 0.0); assertEquals(50.0, Sums.strength(List(20) { 5.0 }).last()!!, 0.0)
        // O exemplo do livro de Wilder, com 14 dias.
        val w = listOf(44.34, 44.09, 44.15, 43.61, 44.33, 44.83, 45.10, 45.42, 45.84, 46.08, 45.89, 46.03, 45.61, 46.28, 46.28, 46.00, 46.03, 46.41, 46.22, 45.64); val f = Sums.strength(w); assertEquals(70.46, f[14]!!, 0.1); assertEquals(66.25, f[15]!!, 0.1); assertEquals(57.92, f[19]!!, 0.1)
        assertEquals(-50.0, Sums.fall(listOf(10.0, 20.0, 10.0, 30.0, 16.0)), 1e-9); assertEquals(0.0, Sums.fall(listOf(1.0, 2.0, 3.0)), 0.0); assertEquals(0.0, Sums.swing(List(30) { 7.0 }, 252)!!, 1e-9)
        val d = 86_400L; val b = (0..400).map { Bar(it * d, 100.0 + it) }; assertEquals((500.0 / 470 - 1) * 100, Sums.since(b, 30)!!, 1e-9); assertNull("a história não vai até lá", Sums.since(b, 900))
        assertEquals(10.0, Track(listOf(Bar(0, 100.0), Bar(1, 110.0)), "BRL").change, 1e-9); val t = Track(listOf(Bar(0, 100.0), Bar(d, 110.0)), "BRL"); assertEquals("o preço de agora entra na ponta", 3, t.upTo(Quote(120.0, "BRL", at = 2 * d)).bars.size); assertEquals("mas não o de outra moeda", 2, t.upTo(Quote(20.0, "USD", at = 2 * d)).bars.size)
        assertEquals(listOf(0.0, 20.0, 40.0, 60.0, 80.0, 100.0), Sums.ruler(0.0, 100.0, 5)); val fino = Sums.thin(b, 50); assertTrue(fino.size <= 50); assertEquals("o último ponto é o de agora", 500.0, fino.last().close, 0.0); assertEquals(100.0, fino.minOf { it.low }, 0.0)
    }

    @Test fun `o mapa ocupa a folha inteira sem um pedaco por cima do outro`() {
        val pesos = listOf(956.0, 185.0, 63.0, 60.0, 58.0, 31.0, 28.0, 14.0, 12.0, 9.0, 8.0, 5.0, 3.0, 1.0); val l = Sums.map(pesos, 620f, 250f); assertEquals(pesos.size, l.size)
        assertEquals(620.0 * 250, l.sumOf { it.w.toDouble() * it.h }, 5.0); for (p in l) { assertTrue(p.x >= -0.01 && p.y >= -0.01 && p.x + p.w <= 620.1 && p.y + p.h <= 250.1); assertEquals("o tamanho é o do peso", pesos[p.index] / pesos.sum(), p.w.toDouble() * p.h / (620 * 250), 1e-3) }
        for (a in l) for (c in l) if (a.index < c.index) assertTrue("${a.index} e ${c.index}", a.x + a.w <= c.x + 0.05 || c.x + c.w <= a.x + 0.05 || a.y + a.h <= c.y + 0.05 || c.y + c.h <= a.y + 0.05)
    }

    @Test fun `a renda fixa sai com o imposto e o prazo certos`() {
        val hoje = LocalDate.of(2026, 12, 29); assertEquals(listOf(22.5, 20.0, 17.5, 15.0), listOf(180, 360, 720, 721).map(Sums::tax)); assertEquals(96, Sums.iof(1)); assertEquals(3, Sums.iof(29)); assertEquals(0, Sums.iof(30))
        val cdb = Sums.net(Sums.Paper.CDB, 1000.0, 12, 13.65, 100.0, 0.67, hoje); assertEquals("um ano de CDI", 1136.5, cdb.gross, 0.6); assertEquals(0.175, cdb.tax / (cdb.gross - 1000), 1e-6)
        val lci = Sums.net(Sums.Paper.LETTER, 1000.0, 12, 13.65, 100.0, 0.67, hoje); assertEquals("emitida em 2026, isenta", 0.0, lci.tax, 0.0); assertEquals(0.05, Sums.net(Sums.Paper.LETTER, 1000.0, 12, 13.65, 100.0, 0.67, LocalDate.of(2027, 1, 4)).let { it.tax / (it.gross - 1000) }, 1e-6)
        assertEquals(1000 * Math.pow(1.0067, 12.0), Sums.net(Sums.Paper.SAVINGS, 1000.0, 12, 13.65, 100.0, 0.67, hoje).net, 1e-6)
        assertEquals("até dez mil, o Tesouro Selic não paga custódia", Sums.net(Sums.Paper.CDB, 10_000.0, 12, 13.65, 100.0, 0.67, hoje).net, Sums.net(Sums.Paper.SELIC, 10_000.0, 12, 13.65, 100.0, 0.67, hoje).net, 1e-6); assertTrue(Sums.net(Sums.Paper.SELIC, 50_000.0, 12, 13.65, 100.0, 0.67, hoje).net < Sums.net(Sums.Paper.CDB, 50_000.0, 12, 13.65, 100.0, 0.67, hoje).net)
        val g = Sums.grow(listOf(Bar(0, 1.0), Bar(86_400, 1.0)), 0); assertEquals(102.01, g.last().close, 1e-9)
    }

    // ---- O que se lê ----

    @Test fun `os numeros aparecem como no Brasil e um preco pequeno nao vira zero`() {
        fun limpo(s: String) = s.replace('\u00A0', ' ').replace('\u202F', ' ')
        assertEquals("R$ 272.210,84", limpo(Show.money(272210.8379, "BRL"))); assertEquals("R$ 272.211", limpo(Show.money(272210.8379, "BRL", true))); assertEquals("R$ 4,2427", limpo(Show.money(4.24271, "BRL"))); assertEquals("R$ 0,00002418", limpo(Show.money(0.00002418, "BRL")))
        assertEquals("+1,50%", Show.move(1.5)); assertEquals("−1,07%", Show.move(-1.0747)); assertEquals("zero não tem sinal", "0,00%", Show.move(-0.001)); assertEquals("IPCA + 7,38%", Show.bond(Assets.of("bond:ipca-2035-05-15")!!, 7.38))
        assertEquals("16:16", Show.stamp(Quote(1.0, "BRL", at = MercadoFalso.AGORA - 120), true, MercadoFalso.AGORA)); assertEquals("um valor só com dia não ganha hora", "Hoje", Show.stamp(Quote(1.0, "BRL", at = LocalDate.of(2026, 12, 29).stamp(), day = true), true, MercadoFalso.AGORA)); assertEquals("Ontem", Show.stamp(Quote(1.0, "BRL", at = LocalDate.of(2026, 12, 28).stamp(), day = true), true, MercadoFalso.AGORA))
        for ((s, v) in listOf("1.500" to 1500.0, "1.500,50" to 1500.5, "0,015" to 0.015, "0.015" to 0.015, "300000" to 300000.0, "R$ 5,68" to 5.68, "1,234,567.8" to 1234567.8, "12.5" to 12.5)) assertEquals(s, v, numberOf(s)!!, 1e-9); assertNull(numberOf("abc"))
    }

    @Test fun `os titulos tem o nome que a pessoa ve no site do Tesouro`() {
        fun nome(k: String) = Assets.of(k)?.title
        assertEquals("Tesouro IPCA+ 2035", nome("bond:ipca-2035-05-15")); assertEquals("Tesouro Selic 2031", nome("bond:selic-2031-03-01")); assertEquals(LocalDate.of(2035, 5, 15), Bonds.due("ipca-2035-05-15"))
        assertTrue("os que só mudam de nome não se confundem", nome("bond:ipcaj-2035-05-15") != nome("bond:ipca-2035-05-15"))
        val r = BondRead.rows("Tipo Titulo;Data Vencimento;Data Base;Taxa Compra Manha;Taxa Venda Manha;PU Compra Manha;PU Venda Manha;PU Base Manha\nTesouro Selic;01/03/2027;28/12/2026;0,07;0,08;20602,80;20591,88;20591,88\nTesouro Selic;01/03/20"); assertEquals("a linha cortada no fim do pedaço não entra", 1, r.size); assertEquals(20602.80, r[0].buy, 0.0)
    }

    @Test fun `todo ativo de fabrica tem nome e explicacao`() {
        assertEquals("sem chave repetida", (Assets.coins + Assets.monies + Assets.metals + Assets.rates).size, (Assets.coins + Assets.monies + Assets.metals + Assets.rates).map { it.key }.distinct().size); for (x in Rates.all) assertTrue(x.code, x.note.length > 30)
        assertEquals(CoinRead.sparks(kotlinx.serialization.json.JsonObject(emptyMap())), emptyMap<String, List<Double>>()); assertNull(BankRead.quote(emptyList(), true))
    }
}
