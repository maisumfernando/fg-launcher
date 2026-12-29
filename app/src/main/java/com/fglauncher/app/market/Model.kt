package com.fglauncher.app.market

import com.fglauncher.app.core.I18n
import com.fglauncher.app.core.k
import com.fglauncher.app.core.t
import com.fglauncher.app.tools.Drawer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** O tipo de um ativo. [tag] é o começo da chave dele, que vai para a lista da pessoa e para a tela inicial. */
enum class Kind(val tag: String, val title: String) {
    COIN("coin", k("Cripto")), MONEY("fx", k("Moedas")), METAL("metal", k("Ouro e metais")), RATE("rate", k("Juros e inflação")), BOND("bond", k("Tesouro Direto")), FUND("fund", k("Fundos"))
}

/** Um ativo: o tipo, o código dele na fonte, a sigla e o nome. */
@Serializable
data class Asset(val kind: Kind, val code: String, val symbol: String, val name: String) {
    val key: String get() = "${kind.tag}:$code"
    /** O nome na língua do launcher. As moedas têm nome em todas as línguas, dado pelo próprio Android. */
    val title: String get() = if (kind == Kind.MONEY) Assets.money(code) else if (kind == Kind.COIN || kind == Kind.FUND) name else if (kind == Kind.BOND) Bonds.title(this) else t(name)
}

/**
 * O preço de agora de um ativo, e de quando ele é. [at] é a hora que a fonte dá, em segundos: nunca a hora em que a TV perguntou, que
 * faria um preço velho parecer novo. Com [day], a fonte só diz o dia.
 */
@Serializable
data class Quote(
    val price: Double, val unit: String, val move: Double? = null, val at: Long = 0, val day: Boolean = false,
    /** O preço em dólar, para trocar de moeda sem perguntar de novo. */
    val usd: Double = 0.0,
    val hour: Double? = null, val week: Double? = null, val cap: Double = 0.0, val volume: Double = 0.0, val supply: Double = 0.0, val most: Double = 0.0, val rank: Int = 0,
    /** Nos títulos públicos: a taxa de quem compra hoje, o preço de quem vende e a taxa de quem vende. */
    val rate: Double? = null, val sell: Double = 0.0, val sellRate: Double? = null,
    /** Nos juros: o valor de antes e o dia em que ele mudou. */
    val before: Double? = null, val since: Long = 0,
) {
    /** O preço que continua a história: nos títulos públicos ela é a do preço de venda, e o de compra faria um degrau na ponta. */
    val mark: Double get() = if (rate != null && sell > 0) sell else price
}

/** Um ponto da história. Nas fontes que só dão um valor por dia, os quatro preços são o mesmo. */
class Bar(val at: Long, val open: Double, val high: Double, val low: Double, val close: Double, val volume: Double = 0.0) {
    constructor(at: Long, v: Double) : this(at, v, v, v, v)
}

/** A história de um ativo num período. [candles] diz se há abertura, máxima e mínima de verdade. */
class Track(val bars: List<Bar>, val unit: String, val candles: Boolean = false, val daily: Boolean = true) {
    val first: Double get() = bars.first().close
    val last: Double get() = bars.last().close
    val high: Double by lazy { bars.maxOf { it.high } }
    val low: Double by lazy { bars.minOf { it.low } }
    /** A mesma história com o preço de agora na ponta: os dias da fonte só vão até ontem. */
    fun upTo(q: Quote?): Track = if (q == null || q.unit != unit || q.at <= bars.last().at || !q.mark.isFinite()) this else Track(bars + Bar(q.at, q.mark), unit, candles, daily)
    /** Quanto mudou do começo ao fim, em por cento. */
    val change: Double get() = if (first == 0.0) 0.0 else (last / first - 1) * 100
}

/** Os períodos de um gráfico. */
enum class Span(val days: Int, val title: String) {
    DAY(1, k("1 dia")), WEEK(7, k("1 semana")), MONTH(30, k("1 mês")), QUARTER(91, k("3 meses")), HALF(182, k("6 meses")), YEAR(365, k("1 ano")), FIVE(1826, k("5 anos")), TEN(3650, k("10 anos")), ALL(20000, k("Tudo"))
}

/** Um aviso de preço: chama a pessoa quando o ativo passar de [price], para cima ou para baixo. */
@Serializable data class Bell(val key: String, val price: Double, val unit: String, val above: Boolean, val id: Long)

/** O que a pessoa tem de um ativo e quanto pagou por unidade, em média. Fica só na TV. */
@Serializable data class Hold(val key: String, val amount: Double, val paid: Double, val unit: String)

/** Os ativos conhecidos sem perguntar a ninguém, e os que a pessoa achou na busca. */
object Assets {
    private fun coin(id: String, symbol: String, name: String) = Asset(Kind.COIN, id, symbol, name)
    /** As criptomoedas mais seguidas, com o número de cada uma na CoinLore. */
    val coins = listOf(
        coin("90", "BTC", "Bitcoin"), coin("80", "ETH", "Ethereum"), coin("58", "XRP", "XRP"), coin("48543", "SOL", "Solana"), coin("2710", "BNB", "BNB"), coin("2", "DOGE", "Dogecoin"), coin("257", "ADA", "Cardano"),
        coin("2713", "TRX", "TRON"), coin("2751", "LINK", "Chainlink"), coin("89", "XLM", "Stellar"), coin("1", "LTC", "Litecoin"), coin("2321", "BCH", "Bitcoin Cash"), coin("44883", "AVAX", "Avalanche"), coin("48555", "HBAR", "Hedera"),
        coin("93845", "SUI", "Sui"), coin("45219", "DOT", "Polkadot"), coin("47305", "UNI", "Uniswap"), coin("48563", "NEAR", "NEAR Protocol"), coin("45088", "SHIB", "Shiba Inu"), coin("93841", "PEPE", "Pepe"), coin("46018", "AAVE", "Aave"),
        coin("28", "XMR", "Monero"), coin("134", "ZEC", "Zcash"), coin("118", "ETC", "Ethereum Classic"), coin("34406", "ALGO", "Algorand"), coin("33830", "ATOM", "Cosmos"), coin("32607", "FIL", "Filecoin"), coin("111341", "APT", "Aptos"),
        coin("93847", "ARB", "Arbitrum"), coin("121611", "ONDO", "Ondo"), coin("518", "USDT", "Tether"), coin("33285", "USDC", "USD Coin"),
    )
    /** As que acompanham o preço do dólar ou do euro: o preço delas quase não muda, e por isso não entram no mapa nem nas altas e baixas. */
    val steady = setOf("USDT", "USDC", "USDE", "DAI", "FDUSD", "PYUSD", "TUSD", "USDD", "USDG", "RLUSD", "BFUSD", "EURC", "USDS", "USD1", "GUSD", "USDP", "USDY", "USTB", "USDF", "USDTB", "USD0", "FRAX", "LUSD", "CRVUSD", "GHO", "EURS", "EURT", "BUSD", "BUIDL")
    /** As que só repetem o preço de outra moeda, embrulhada ou aplicada: na lista, pareceriam moedas diferentes. */
    fun shadow(symbol: String, name: String): Boolean {
        val s = symbol.uppercase(); val n = name.lowercase()
        return "wrapped" in n || "staked" in n || "bridged" in n || "restaked" in n || n.startsWith("aave ethereum") || n.startsWith("aave v3") || s in setOf("STETH", "WBTC", "WETH", "WBNB", "CBBTC", "BTCB", "WEETH", "RETH", "CBETH", "WSTETH", "WBETH", "TBTC", "LBTC", "SOLVBTC", "MSOL", "JITOSOL", "EETH", "METH", "EZETH", "RSETH", "MATIC", "MKR")
    }
    /** As que têm história longa nos bancos centrais, desde o ano em que nasceram: a CoinLore só vai até um ano atrás. */
    val long = setOf("AAVE", "ADA", "ALGO", "APT", "ARB", "ATOM", "AVAX", "BCH", "BTC", "CRV", "DOT", "ENA", "ETC", "ETH", "FIL", "HBAR", "ICP", "LINK", "LTC", "NEAR", "ONDO", "SOL", "SUI", "UNI", "XLM", "XRP", "XTZ", "ZEC")

    /** As moedas do mundo, das mais procuradas às vizinhas do Brasil. */
    val monies = listOf("USD", "EUR", "GBP", "JPY", "CHF", "CAD", "AUD", "CNY", "BRL", "ARS", "PYG", "UYU", "CLP", "COP", "PEN", "BOB", "MXN", "INR", "KRW", "RUB", "TRY", "ZAR", "NZD", "SEK", "NOK", "DKK", "PLN", "CZK", "HUF", "ILS", "SGD", "HKD", "TWD", "THB", "IDR", "SAR", "AED", "EGP", "UAH", "VES")
        .map { Asset(Kind.MONEY, it, it, it) }
    val metals = listOf(Asset(Kind.METAL, "XAU", "Au", k("Ouro")), Asset(Kind.METAL, "XAG", "Ag", k("Prata")), Asset(Kind.METAL, "XPT", "Pt", k("Platina")), Asset(Kind.METAL, "XPD", "Pd", k("Paládio")))
    val rates: List<Asset> by lazy { Rates.all.map { Asset(Kind.RATE, it.code, it.sign, it.name) } }

    private val known by lazy { (coins + monies + metals + rates).associateBy { it.key } }
    private val json = Json { ignoreUnknownKeys = true }
    /** O que a pessoa escolheu e não está nas listas daqui: o nome precisa continuar aparecendo sem internet. */
    private fun kept(): List<Asset> = runCatching { json.decodeFromString(ListSerializer(Asset.serializer()), Drawer.text("cotacoes.nomes")) }.getOrDefault(emptyList())
    fun keep(a: Asset) { if (a.key in known) return; val now = kept(); if (now.none { it.key == a.key }) Drawer.put("cotacoes.nomes", json.encodeToString(ListSerializer(Asset.serializer()), (listOf(a) + now).take(120))) }

    fun of(key: String): Asset? = known[key] ?: kept().firstOrNull { it.key == key } ?: if (key.startsWith("bond:")) Bonds.of(key.substringAfter(':')) else null
    fun isCoin(symbol: String) = coins.any { it.symbol == symbol }

    /** O nome de uma moeda na língua do launcher. */
    fun money(code: String): String = runCatching { java.util.Currency.getInstance(code).getDisplayName(I18n.locale) }.getOrDefault(code).replaceFirstChar { it.titlecase(I18n.locale) }
}

/** Um juro ou um índice de preços. [form] diz a que tempo o número se refere. */
class Rate(val code: String, val name: String, val sign: String, val from: From, val series: Int, val form: Form, val note: String) {
    enum class From { BACEN, TREASURY }
    enum class Form(val words: String) { YEAR(k("ao ano")), MONTH(k("no mês")), TWELVE(k("em 12 meses")), INDEX(k("pontos")), JOBS(k("dos trabalhadores")), DEBT(k("do PIB")) }
    /** Um valor por mês, com o dia primeiro só para constar. */
    val monthly get() = form != Form.YEAR && code != "poupanca"
}

object Rates {
    val all = listOf(
        Rate("selic", k("Taxa Selic"), "Selic", Rate.From.BACEN, 432, Rate.Form.YEAR, k("O juro básico do Brasil, decidido pelo Banco Central a cada 45 dias. Quando ela sobe, a renda fixa rende mais e o crédito fica mais caro.")),
        Rate("cdi", k("CDI"), "CDI", Rate.From.BACEN, 4389, Rate.Form.YEAR, k("O juro que os bancos cobram entre si. Fica sempre perto da Selic, e é por ele que se mede quanto rende um CDB, uma LCI ou uma conta que rende.")),
        Rate("ipca12", k("IPCA em 12 meses"), "IPCA", Rate.From.BACEN, 13522, Rate.Form.TWELVE, k("A inflação oficial do Brasil no último ano. Um investimento só faz o dinheiro crescer de verdade se render mais do que ela.")),
        Rate("ipca", k("IPCA do mês"), "IPCA", Rate.From.BACEN, 433, Rate.Form.MONTH, k("Quanto os preços subiram no mês, medido pelo IBGE.")),
        Rate("ipca15", k("Prévia da inflação, IPCA-15"), "IPCA", Rate.From.BACEN, 7478, Rate.Form.MONTH, k("Sai antes do IPCA e mostra para onde a inflação do mês está indo.")),
        Rate("igpm", k("IGP-M"), "IGP-M", Rate.From.BACEN, 189, Rate.Form.MONTH, k("Conhecido como a inflação do aluguel, porque muitos contratos são corrigidos por ele.")),
        Rate("inpc", k("INPC"), "INPC", Rate.From.BACEN, 188, Rate.Form.MONTH, k("A inflação das famílias que ganham até cinco salários mínimos. Corrige aposentadorias e o salário mínimo.")),
        Rate("poupanca", k("Poupança"), "Poup.", Rate.From.BACEN, 195, Rate.Form.MONTH, k("Quanto rende em um mês o dinheiro posto na poupança nesse dia. Só rende na data de aniversário do depósito.")),
        Rate("icbr", k("Commodities, IC-Br"), "IC-Br", Rate.From.BACEN, 27574, Rate.Form.INDEX, k("Um índice do Banco Central com os preços em reais do que o Brasil mais vende: soja, carne, café, minério e petróleo, entre outros.")),
        Rate("emprego", k("Desemprego no Brasil"), "IBGE", Rate.From.BACEN, 24369, Rate.Form.JOBS, k("De cada cem pessoas que querem trabalhar, quantas estão sem emprego. Medido pelo IBGE em três meses.")),
        Rate("us3m", k("Tesouro americano de 3 meses"), "3 m", Rate.From.TREASURY, 3, Rate.Form.YEAR, k("O juro que o governo dos Estados Unidos paga por três meses. Acompanha de perto a decisão do banco central de lá.")),
        Rate("us2y", k("Tesouro americano de 2 anos"), "2 a", Rate.From.TREASURY, 24, Rate.Form.YEAR, k("Mostra o que o mercado espera dos juros americanos nos próximos dois anos.")),
        Rate("us10y", k("Tesouro americano de 10 anos"), "10 a", Rate.From.TREASURY, 120, Rate.Form.YEAR, k("O juro mais observado do mundo. Quando ele sobe, o dinheiro tende a ir para os Estados Unidos, e o dólar costuma subir nos outros países.")),
        Rate("us30y", k("Tesouro americano de 30 anos"), "30 a", Rate.From.TREASURY, 360, Rate.Form.YEAR, k("O juro de quem empresta ao governo dos Estados Unidos por trinta anos.")),
    )
    fun of(code: String) = all.firstOrNull { it.code == code }
}

/** Os títulos do Tesouro Direto. O código é o tipo e o vencimento: "ipca-2035-05-15". */
object Bonds {
    class Sort(val id: String, val source: String, val name: String, val family: Family, val coupon: Boolean, val shift: Int = 0)
    enum class Family(val title: String, val prefix: String, val note: String) {
        SELIC(k("Tesouro Selic"), "Selic", k("Rende a Selic. É o mais tranquilo: o preço quase não balança, e serve para a reserva de emergência.")),
        FIXED(k("Prefixado"), "", k("A taxa é combinada na compra. Quem leva até o fim sabe exatamente quanto vai receber; quem vende antes pode ganhar ou perder.")),
        PRICES(k("IPCA+"), "IPCA", k("Rende a inflação e mais uma taxa. Protege o poder de compra, mas o preço balança bastante no caminho.")),
        RETIRE(k("Renda+"), "IPCA", k("Feito para a aposentadoria: junta-se durante anos e, a partir da data do nome, ele paga uma renda por mês durante 20 anos.")),
        STUDY(k("Educa+"), "IPCA", k("Feito para pagar os estudos: a partir da data do nome, paga uma renda por mês durante 5 anos.")),
        RENT(k("IGP-M+"), "IGP-M", k("Rende o IGP-M e mais uma taxa. O Tesouro já não vende este, só compra de volta.")),
    }
    // O nome dos dois últimos traz o ano em que a renda começa, e não o do vencimento, que é o do último pagamento.
    val sorts = listOf(
        Sort("selic", "Tesouro Selic", "Tesouro Selic", Family.SELIC, false), Sort("pre", "Tesouro Prefixado", "Tesouro Prefixado", Family.FIXED, false), Sort("prej", "Tesouro Prefixado com Juros Semestrais", "Tesouro Prefixado", Family.FIXED, true),
        Sort("ipca", "Tesouro IPCA+", "Tesouro IPCA+", Family.PRICES, false), Sort("ipcaj", "Tesouro IPCA+ com Juros Semestrais", "Tesouro IPCA+", Family.PRICES, true), Sort("renda", "Tesouro Renda+ Aposentadoria Extra", "Tesouro Renda+", Family.RETIRE, false, 19),
        Sort("educa", "Tesouro Educa+", "Tesouro Educa+", Family.STUDY, false, 4), Sort("igpmj", "Tesouro IGPM+ com Juros Semestrais", "Tesouro IGP-M+", Family.RENT, true),
    )
    fun sort(code: String): Sort? = sorts.firstOrNull { it.id == code.substringBefore('-') }
    fun due(code: String): java.time.LocalDate? = runCatching { java.time.LocalDate.parse(code.substringAfter('-')) }.getOrNull()
    fun of(code: String): Asset? { val s = sort(code) ?: return null; val d = due(code) ?: return null; return Asset(Kind.BOND, code, if (s.family == Family.FIXED) "Pré" else s.family.prefix.ifEmpty { "TD" }, "${s.name} ${d.year - s.shift}") }
    /** Os que pagam juros a cada seis meses têm o mesmo nome dos outros, e precisam dizer isso. */
    fun title(a: Asset) = if (sort(a.code)?.coupon == true) t("{0} com juros semestrais", a.name) else a.name
}
