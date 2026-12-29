package com.fglauncher.app.ui.tools

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.fglauncher.app.Hub
import com.fglauncher.app.core.k
import com.fglauncher.app.core.t
import com.fglauncher.app.football.Moment
import com.fglauncher.app.market.Asset
import com.fglauncher.app.market.Assets
import com.fglauncher.app.market.Bar
import com.fglauncher.app.market.Kind
import com.fglauncher.app.market.MarketRepo
import com.fglauncher.app.market.Show
import com.fglauncher.app.market.Span
import com.fglauncher.app.market.Sums
import com.fglauncher.app.market.dayOf
import com.fglauncher.app.market.stamp
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.tools.Drawer
import com.fglauncher.app.ui.kit.Bud
import com.fglauncher.app.ui.kit.Busy
import com.fglauncher.app.ui.kit.Chip
import com.fglauncher.app.ui.kit.Empty
import com.fglauncher.app.ui.kit.Glyph
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Icon
import com.fglauncher.app.ui.kit.Line
import com.fglauncher.app.ui.kit.LocalModals
import com.fglauncher.app.ui.kit.Pivot
import com.fglauncher.app.ui.kit.Sheet
import com.fglauncher.app.ui.kit.SliderLine
import com.fglauncher.app.ui.kit.Spots
import com.fglauncher.app.ui.kit.Txt
import com.fglauncher.app.ui.kit.Typing
import com.fglauncher.app.ui.kit.body
import com.fglauncher.app.ui.kit.edge
import com.fglauncher.app.ui.kit.info
import com.fglauncher.app.ui.kit.enterOn
import com.fglauncher.app.ui.kit.keepFocus
import com.fglauncher.app.ui.kit.lane
import com.fglauncher.app.ui.kit.rememberTouch
import com.fglauncher.app.ui.kit.tv
import com.fglauncher.app.ui.kit.type
import kotlin.math.abs
import kotlin.math.pow

// ---- O panorama ----

/** O dia do mercado numa tela só: os números que todo mundo olha, o mapa das criptomoedas, o humor, as altas e as baixas e o que os bancos esperam. */
@Composable
internal fun Panorama(hub: Hub, last: String, go: (Stop) -> Unit) {
    val repo = hub.market; val c = Fg.c; val modals = LocalModals.current
    val heads = (if (repo.money == "BRL") listOf("fx:USD", "fx:EUR", "coin:90", "metal:XAU", "rate:selic", "rate:ipca12") else listOf("coin:90", "coin:80", "metal:XAU", if (repo.money == "EUR") "fx:USD" else "fx:EUR", "metal:XAG", "rate:us10y")).mapNotNull(Assets::of)
    LaunchedEffect(repo.money) { repo.follow(heads.map { it.key }, true) { repo.picture(); repo.lines(heads.map { it.key }) } }
    val start = rememberStart(repo.top.isEmpty()); val turn = repo.turn
    val coins = remember(turn, repo.top) { repo.top.filter { it.symbol.uppercase() !in Assets.steady }.mapNotNull { a -> repo.quotes[a.key]?.let { a to it } } }
    val open: (Asset) -> Unit = { Assets.keep(it); go(Stop.Page(it.key)) }
    Pivot(0.30f) { LazyColumn(Modifier.fillMaxSize().keepFocus(), rememberLazyListState(), PaddingValues(2.dp, 2.dp, 2.dp, 40.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        item(key = "numeros") { Row(Modifier.lane(), Arrangement.spacedBy(10.dp)) { heads.forEachIndexed { i, a -> HeadCard(repo, a, Modifier.weight(1f), if (i == 0) start else null) { open(a) } } } }
        item(key = "mapa") { Row(Modifier.fillMaxWidth().height(284.dp), Arrangement.spacedBy(18.dp)) {
            Column(Modifier.weight(1f).fillMaxHeight(), Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) { Txt(t("Mapa das criptomoedas"), Type.heading, lines = 1); Txt(t("O tamanho é o valor de mercado; a cor, a variação em 24 horas"), Type.small, c.muted, Modifier.padding(bottom = 3.dp), lines = 1) }
                if (coins.isEmpty()) Box(Modifier.fillMaxSize(), Alignment.Center) { if (repo.lost[com.fglauncher.app.market.Source.COINLORE] == true) Txt(t("Sem resposta de {0}.", com.fglauncher.app.market.Source.COINLORE.title), Type.text, c.muted) else Busy() } else CoinMap(coins.take(26), Modifier.fillMaxSize(), open)
            }
            Column(Modifier.width(226.dp).fillMaxHeight(), Arrangement.spacedBy(10.dp)) {
                Mood(repo, Modifier.fillMaxWidth().weight(1f)) { modals.info(t("Medo e ganância"), t("Um índice de 0 a 100 que resume o humor de quem negocia criptomoedas, feito com a volatilidade, o volume, as redes sociais e o peso do Bitcoin. Perto de zero, há medo; perto de cem, euforia. Descreve o momento, e não diz o que o preço vai fazer.")) }
                World(repo) { modals.info(t("Todas as criptomoedas juntas"), t("A soma do valor de mercado de todas as moedas digitais, e quanto dela é só Bitcoin. Quando a parte do Bitcoin sobe, o dinheiro está saindo das moedas menores.")) }
            }
        } }
        if (coins.size > 20) item(key = "altas") {
            val order = remember(coins) { coins.filter { it.second.move != null }.sortedByDescending { it.second.move } }
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(18.dp)) { for ((title, list) in listOf(t("Maiores altas em 24 horas") to order.take(5), t("Maiores baixas em 24 horas") to order.takeLast(5).reversed())) Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) { Txt(title, Type.heading, modifier = Modifier.padding(start = 6.dp), lines = 1); list.forEach { (a, _) -> AssetRow(repo, a, onLong = { modals.open { close -> AssetMenu(hub, a, close, go, null) } }) { open(a) } } } }
        }
        if (repo.brazil && repo.guesses.isNotEmpty()) item(key = "focus") { Guesses(repo) { modals.info(t("O que os bancos esperam"), t("Toda semana, o Banco Central pergunta a mais de cem bancos, corretoras e consultorias o que eles esperam da economia, e publica o valor do meio de todas as respostas, no Boletim Focus. É a opinião deles, e costuma mudar durante o ano.")) } }
    } }
}

@Composable
private fun HeadCard(repo: MarketRepo, a: Asset, modifier: Modifier, requester: FocusRequester?, onClick: () -> Unit) {
    val touch = rememberTouch(); val c = Fg.c; val heat = touch.heat; val q = repo.quotes[a.key]
    Column(modifier.height(104.dp).body(touch, 18.dp, c.glassLow, sink = 0.02f).tv(touch, 18.dp, fill = true, requester = requester, onClick = onClick).padding(horizontal = 13.dp, vertical = 10.dp), Arrangement.SpaceBetween) {
        Txt(if (a.kind == Kind.MONEY) short(a) else if (a.kind == Kind.RATE && a.code == "ipca12") t("Inflação, 12 meses") else if (a.code == "us10y") t("Juros dos EUA, 10 anos") else a.title, Type.small, c.muted, lines = 1, heat = heat, hot = c.onAccent)
        Txt(q?.let { if (a.kind == Kind.MONEY) Show.money(it.price, it.unit, places = if (it.price >= 100) 2 else 4) else Show.main(a, it, true) } ?: "–", Type.heading.copy(fontFeatureSettings = "tnum"), lines = 1, heat = heat, hot = c.onAccent)
        Spark(repo.sparks[a.key].orEmpty(), Modifier.fillMaxWidth().height(20.dp), a.kind != Kind.COIN, heat)
        if (q != null && repo.stale(a, q)) Txt(Show.stamp(q, Fg.conf.clock24, com.fglauncher.app.football.Moment.now()), Type.small, c.danger, lines = 1, heat = heat, hot = c.onAccent)
        else if (q != null && a.kind != Kind.RATE) Move(a, q, Type.small.copy(fontFeatureSettings = "tnum"), heat, c.onAccent) else Txt(q?.let { since(a, it) } ?: " ", Type.small, c.muted, lines = 1, heat = heat, hot = c.onAccent)
    }
}
/** "Dólar" cabe onde "Dólar americano" não cabe. */
private fun short(a: Asset) = when (a.code) { "USD" -> t("Dólar"); "EUR" -> t("Euro"); else -> a.title }

/** O mapa: cada moeda é um pedaço do tamanho do valor de mercado dela, e a cor diz se subiu ou caiu, e quanto. */
@Composable
private fun CoinMap(coins: List<Pair<Asset, com.fglauncher.app.market.Quote>>, modifier: Modifier, open: (Asset) -> Unit) = BoxWithConstraints(modifier) {
    // Com o tamanho verdadeiro, o Bitcoin e mais três ocupariam tudo: a raiz encolhe as gigantes e mantém a ordem. A legenda não promete a proporção exata.
    val tiles = remember(coins.map { it.first.key }, maxWidth, maxHeight) { Sums.map(coins.map { it.second.cap.coerceAtLeast(1.0).pow(0.62) }, maxWidth.value, maxHeight.value) }
    tiles.forEach { p -> val (a, q) = coins[p.index]; key(a.key) {
        val touch = rememberTouch(); val c = Fg.c; val m = q.move ?: 0.0; val k = (abs(m) / 6).coerceIn(0.0, 1.0).toFloat(); val base = if (c.dark) Color(0xFF3A3F47) else Color(0xFF5F6670); val back = lerp(base, Hue.fill(m >= 0), if (abs(m) < 0.05) 0f else 0.35f + 0.65f * k); val ink = inkOn(back)
        Box(Modifier.offset(p.x.dp, p.y.dp).size((p.w - 3).coerceAtLeast(1f).dp, (p.h - 3).coerceAtLeast(1f).dp).body(touch, 8.dp, back, sink = 0.02f).tv(touch, 8.dp, fill = true) { open(a) }, Alignment.Center) {
            val big = p.w > 92 && p.h > 56
            val fits = p.w > 9 * a.symbol.length.coerceIn(3, 6) && p.h > 24
            if (fits) Column(horizontalAlignment = Alignment.CenterHorizontally) { Txt(a.symbol.take(6), if (big) Type.heading else Type.small, ink, lines = 1, heat = touch.heat, hot = c.onAccent); if (p.h > 38 && p.w > 44) Txt(Show.move(m, if (big) 2 else 1), Type.small.copy(fontFeatureSettings = "tnum", fontSize = Type.small.fontSize * if (p.w < 60) 0.86f else 1f), ink, lines = 1, heat = touch.heat, hot = c.onAccent) }
        }
    } }
}

@Composable
private fun Mood(repo: MarketRepo, modifier: Modifier, onClick: () -> Unit) {
    val touch = rememberTouch(); val c = Fg.c; val (v, day) = repo.mood ?: (null to 0L)
    Column(modifier.body(touch, 18.dp, c.glassLow, sink = 0.02f).tv(touch, 18.dp, gap = 4.dp, onClick = onClick).padding(horizontal = 14.dp, vertical = 11.dp), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
        Txt(t("Medo e ganância"), Type.label, modifier = Modifier.fillMaxWidth(), lines = 1)
        if (v == null) { Spacer(Modifier.weight(1f)); Txt("–", Type.title, c.muted); Spacer(Modifier.weight(1f)); return@Column }
        MoodDial(v, Modifier.fillMaxWidth().weight(1f))
        Txt("$v · " + t(if (v < 25) k("Medo extremo") else if (v < 45) k("Medo") else if (v < 56) k("Neutro") else if (v < 76) k("Ganância") else k("Ganância extrema")), Type.label, lines = 1)
        Txt("alternative.me" + if (day > 0) ", " + Show.day(dayOf(day)) else "", Type.small, c.muted, lines = 1)
    }
}

@Composable
private fun World(repo: MarketRepo, onClick: () -> Unit) {
    val w = repo.world ?: return; val touch = rememberTouch(); val c = Fg.c; val q = repo.quotes["coin:90"]; val rate = if (q != null && q.usd > 0) q.price / q.usd else 1.0; val unit = if (q != null && q.usd > 0) q.unit else "USD"
    Column(Modifier.fillMaxWidth().body(touch, 18.dp, c.glassLow, sink = 0.02f).tv(touch, 18.dp, onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp), Arrangement.spacedBy(5.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { Txt(t("Todas juntas"), Type.small, c.muted, lines = 1); Txt(Show.move(w.move), Type.small, Hue.ink(c, w.move), lines = 1) }
        Txt(Show.large(w.cap * rate, unit), Type.label, lines = 1)
        val ether = lerp(c.accent, c.surface, 0.45f)
        Canvas(Modifier.fillMaxWidth().height(8.dp)) { val r = CornerRadius(size.height / 2); val gap = 2.dp.toPx(); val b = size.width * (w.bitcoin / 100).toFloat(); val e = size.width * (w.ether / 100).toFloat(); drawRoundRect(c.line, cornerRadius = r); drawRoundRect(c.accent, size = Size(b - gap, size.height), cornerRadius = r); drawRoundRect(ether, Offset(b, 0f), Size(e - gap, size.height), r) }
        Txt("Bitcoin ${Show.percent(w.bitcoin, 0)} · Ethereum ${Show.percent(w.ether, 0)}", Type.small, c.muted, lines = 1)
    }
}

@Composable
private fun Guesses(repo: MarketRepo, onClick: () -> Unit) {
    val touch = rememberTouch(); val c = Fg.c; val now = Moment.today().year; val years = repo.guesses.map { it.year }.distinct().filter { it >= now }.sorted().take(4)
    val rows = listOf(Triple("Selic", t("Selic no fim do ano")) { v: Double -> Show.percent(v) }, Triple("IPCA", t("Inflação no ano")) { v: Double -> Show.percent(v) }, Triple("Câmbio", t("Dólar no fim do ano")) { v: Double -> Show.money(v, "BRL", places = 2) }, Triple("PIB Total", t("Crescimento do PIB")) { v: Double -> Show.percent(v) })
    Column(Modifier.fillMaxWidth().body(touch, 20.dp, c.glassLow, sink = 0.01f).tv(touch, 20.dp, onClick = onClick).padding(horizontal = 18.dp, vertical = 14.dp), Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.Bottom) { Txt(t("O que os bancos esperam"), Type.heading, lines = 1); Txt(t("Boletim Focus de {0}, do Banco Central", Show.day(repo.guesses.maxOf { it.day }, true)), Type.small, c.muted, Modifier.weight(1f).padding(bottom = 3.dp), lines = 1) }
        Row(Modifier.fillMaxWidth()) { Spacer(Modifier.weight(1.6f)); years.forEach { Txt("$it", Type.small, c.muted, Modifier.weight(1f), lines = 1, align = TextAlign.End) } }
        rows.forEach { (id, name, show) -> Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Txt(name, Type.text, modifier = Modifier.weight(1.6f), lines = 1); years.forEach { y -> Txt(repo.guesses.firstOrNull { it.what == id && it.year == y }?.let { show(it.value) } ?: "–", Type.label.copy(fontFeatureSettings = "tnum"), modifier = Modifier.weight(1f), lines = 1, align = TextAlign.End) } } }
    }
}

// ---- As simulações ----

@Composable
internal fun PlayShelf(brazil: Boolean, last: String, onWall: () -> Unit, go: (Stop) -> Unit) {
    val start = rememberStart()
    class Card(val stop: Stop, val title: String, val note: String, val glyph: Glyph, val art: Int)
    val cards = listOfNotNull(Card(Stop.Past, t("E se eu tivesse investido?"), t("Quanto valeria hoje o dinheiro posto lá atrás em Bitcoin, ouro, dólar ou renda fixa"), Ic.hourglass, 0), if (brazil) Card(Stop.Future, t("Quanto rende"), t("CDB, Tesouro Selic, LCI e poupança lado a lado, já com o imposto"), Ic.calculator, 1) else null,
        Card(Stop.Race(emptyList()), t("Comparar"), t("Até cinco ativos no mesmo gráfico, e a renda fixa junto"), Ic.chart, 2), Card(Stop.Wall, t("Telão"), t("A sua lista em letras grandes, para deixar a TV ligada de olho no mercado. Segure OK para pôr na tela inicial"), Ic.monitor, 3))
    val here = when { last.contains("Future") -> 1; last.contains("Race") -> cards.indexOfFirst { it.art == 2 }; last.contains("Wall") -> cards.lastIndex; else -> 0 }.coerceIn(0, cards.lastIndex)
    // Entra-se pelo cartão de onde a pessoa veio; dali, cada seta vai para o vizinho de verdade.
    Column(Modifier.fillMaxSize().padding(2.dp).enterOn { start }, Arrangement.spacedBy(14.dp)) { cards.chunked(2).forEachIndexed { r, row -> Row(Modifier.fillMaxWidth().weight(1f), Arrangement.spacedBy(14.dp)) { row.forEachIndexed { i, x ->
        val touch = rememberTouch(); val c = Fg.c; val heat = touch.heat
        Row(Modifier.weight(1f).fillMaxHeight().body(touch, 24.dp, c.glassLow, sink = 0.02f).tv(touch, 24.dp, fill = true, requester = if (r * 2 + i == here) start else null, onLong = if (x.stop == Stop.Wall) onWall else null) { go(x.stop) }.padding(20.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f), Arrangement.spacedBy(7.dp)) { Icon(x.glyph, 28.dp, c.accent, heat = heat, hot = c.onAccent); Txt(x.title, Type.heading, lines = 2, heat = heat, hot = c.onAccent); Txt(x.note, Type.small, c.muted, lines = 4, heat = heat, hot = c.onAccentSoft) }
            Sketch(x.art, Modifier.size(112.dp, 84.dp), heat)
        }
    } } } }
}

/** Um desenho pequeno do que cada conta mostra. */
@Composable
private fun Sketch(art: Int, modifier: Modifier, heat: com.fglauncher.app.ui.kit.Mola) {
    val c = Fg.c; val shades = Hue.series(c)
    Canvas(modifier) {
        val h = heat.value.coerceIn(0f, 1f)
        fun hue(x: Color) = lerp(x, c.onAccent, h)
        val w = size.width; val t = size.height; val pen = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun line(k: Color, vararg y: Float) { val p = Path(); y.forEachIndexed { i, v -> val px = w * i / (y.size - 1); if (i == 0) p.moveTo(px, t * (1 - v)) else p.lineTo(px, t * (1 - v)) }; drawPath(p, hue(k), style = pen) }
        fun bar(i: Int, n: Int, v: Float, k: Color) { val g = 7.dp.toPx(); val bw = (w - g * (n - 1)) / n; drawRoundRect(hue(k), Offset(i * (bw + g), t * (1 - v)), Size(bw, t * v), CornerRadius(4.dp.toPx())) }
        when (art) {
            0 -> { line(c.accent, 0.08f, 0.14f, 0.10f, 0.34f, 0.26f, 0.58f, 0.46f, 0.94f); drawLine(hue(c.muted), Offset(0f, t * 0.92f), Offset(w, t * 0.84f), 2.dp.toPx(), StrokeCap.Round, PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx()))) }
            1 -> listOf(0.86f, 0.94f, 0.90f, 0.55f).forEachIndexed { i, v -> bar(i, 4, v, if (i == 1) c.accent else lerp(c.accent, c.surface, 0.55f)) }
            2 -> { line(shades[0], 0.30f, 0.52f, 0.44f, 0.72f, 0.92f); line(shades[1], 0.30f, 0.22f, 0.40f, 0.34f, 0.55f); line(shades[2], 0.30f, 0.33f, 0.36f, 0.39f, 0.42f) }
            else -> { val g = 6.dp.toPx(); val bw = (w - g * 2) / 3; val bh = (t - g) / 2; for (y in 0..1) for (x in 0..2) drawRoundRect(hue(if ((x + y) % 3 == 0) c.accent else lerp(c.accent, c.surface, 0.62f)), Offset(x * (bw + g), y * (bh + g)), Size(bw, bh), CornerRadius(6.dp.toPx())) }
        }
    }
}

/** A renda fixa e a inflação entram nas comparações como se fossem um ativo: quanto um real, ou cem, teria virado. */
internal suspend fun grown(repo: MarketRepo, a: Asset, span: Span): List<Bar>? {
    if (a.kind != Kind.RATE) return repo.history(a, span)?.upTo(repo.quotes[a.key])?.bars
    val today = Moment.today(); val years = if (span.days <= 365) 1L else if (span.days <= 1826) 5L else 10L; val from = today.minusDays(span.days.toLong()).coerceAtLeast(today.minusYears(years)).stamp()
    return when (a.code) {
        "cdi", "selic" -> repo.series(12, today.minusYears(years))?.let { Sums.grow(it.filter { b -> b.at >= from }, from) }
        "ipca", "ipca12" -> repo.series(433, today.minusYears(years))?.let { Sums.grow(it.filter { b -> b.at >= from }, from, monthly = true) }
        "poupanca" -> repo.series(195, today.minusYears(years))?.let { Sums.piggy(it, from, today.stamp()) }
        else -> null
    }?.takeIf { it.size > 1 }
}
/** O que pode entrar numa comparação. */
internal fun racer(a: Asset) = a.kind != Kind.RATE || a.code in setOf("cdi", "selic", "ipca", "ipca12", "poupanca")
private fun nick(a: Asset) = if (a.kind == Kind.RATE) (when (a.code) { "cdi", "selic" -> "CDI"; "poupanca" -> t("Poupança"); else -> t("Inflação (IPCA)") }) else if (a.kind == Kind.MONEY) short(a) else a.title

/** Vários ativos no mesmo gráfico, todos partindo do zero. */
@Composable
internal fun RaceScreen(hub: Hub, first: List<String>, go: (Stop) -> Unit) {
    val repo = hub.market; val modals = LocalModals.current; val c = Fg.c
    var keys by remember { mutableStateOf(if (first.isEmpty()) Drawer.text("cotacoes.comparar").split('|').filter { Assets.of(it) != null }.ifEmpty { listOf("coin:90", "metal:XAU", "fx:USD", "rate:cdi").filter { (repo.brazil || it != "rate:cdi") && it != "fx:${repo.money}" } } else first + partner(repo, first.first())) }
    fun put(l: List<String>) { keys = l.distinct().take(5); Drawer.put("cotacoes.comparar", keys.joinToString("|")) }
    val list = keys.mapNotNull(Assets::of); val spans = Span.entries.filter { s -> s.days in 30..5000 && s != Span.TEN && list.all { a -> if (a.kind == Kind.RATE) true else s in repo.spans(a) } }
    var span by remember { mutableStateOf(Span.YEAR) }; LaunchedEffect(spans) { if (span !in spans && spans.isNotEmpty()) span = if (Span.YEAR in spans) Span.YEAR else spans.last() }
    var lines by remember { mutableStateOf<Map<String, List<Bar>>>(emptyMap()) }; var busy by remember { mutableStateOf(true) }
    LaunchedEffect(keys, span, repo.money) { busy = true; repo.refresh(keys); val out = LinkedHashMap<String, List<Bar>>(); for (a in list) { grown(repo, a, span)?.let { out[a.key] = it } }; lines = out; busy = false }
    // Todos partem do mesmo dia: o do que tem a história mais curta. Sem isto, quem nasceu depois pareceria ter rendido menos ou mais do que rendeu.
    val shown = remember(lines, keys) { val from = keys.mapNotNull { lines[it]?.first()?.at }.maxOrNull() ?: 0L; keys.mapNotNull { k -> val l = lines[k] ?: return@mapNotNull null; val cut = l.filter { it.at >= from }.let { x -> if (x.isEmpty() || x.first().at > from) listOf(Bar(from, Sums.value(l, from) ?: return@mapNotNull null)) + x else x }; if (cut.size < 2) null else k to cut } }
    val pin = remember(span, keys) { mutableStateOf(Pin()) }; val at = remember(span, keys) { mutableIntStateOf(-1) }; at.intValue = pin.value.at
    val start = rememberStart(); val longest = shown.maxByOrNull { it.second.size }?.second.orEmpty()
    ToolFrame(t("Comparar")) { Row(Modifier.fillMaxSize(), Arrangement.spacedBy(20.dp)) {
        Column(Modifier.weight(1f).fillMaxHeight(), Arrangement.spacedBy(10.dp)) {
            Row(Modifier.lane(), Arrangement.spacedBy(7.dp), Alignment.CenterVertically) { spans.forEach { s -> Chip(t(s.title), s == span, requester = if (s == span) start else null) { span = s } }; if (busy) Busy(18.dp) }
            Txt(longest.getOrNull(pin.value.at)?.let { t("Em {0}", Show.day(dayOf(it.at), true)) } ?: longest.firstOrNull()?.let { t("Quanto cada um mudou desde {0}, em {1}", Show.day(dayOf(it.at), true), Assets.money(repo.money).replaceFirstChar { x -> x.lowercase() }) } ?: " ", Type.small, c.muted, lines = 1)
            Box(Modifier.fillMaxWidth().weight(1f), Alignment.Center) { if (shown.isEmpty()) { if (busy) Busy() else Empty(Ic.chart, t("Nada para comparar"), t("Ponha pelo menos um ativo ao lado.")) } else ChartPad(pin, longest.size) { RaceChart(shown, span, Modifier.fillMaxSize(), at, keys.map { it to keys.indexOf(it) }.toMap()) } }
        }
        Column(Modifier.width(280.dp).fillMaxHeight().keepFocus(), Arrangement.spacedBy(7.dp)) {
            val shades = Hue.series(c); val time = longest.getOrNull(pin.value.at)?.at
            keys.forEachIndexed { i, id -> val a = Assets.of(id) ?: return@forEachIndexed; val l = shown.firstOrNull { it.first == id }?.second; val v = l?.let { b -> ((if (time != null) Sums.value(b, time) ?: b.last().close else b.last().close) / b.first().close - 1) * 100 }
                val touch = rememberTouch(); val heat = touch.heat
                Row(Modifier.fillMaxWidth().height(50.dp).body(touch, 15.dp, c.glassLow, sink = 0.012f).tv(touch, 15.dp, fill = true) { modals.open { close -> Sheet(nick(a), under(a), width = 420.dp, Ic.chart) { if (a.kind != Kind.RATE) Line(t("Abrir a página"), glyph = Ic.arrowRight) { close(); go(Stop.Page(id)) }; Line(t("Trocar por outro"), glyph = Ic.swap) { close(); modals.open { c2 -> PickSheet(hub, keys, c2) { n -> put(keys.map { if (it == id) n else it }) } } }; if (keys.size > 1) Line(t("Tirar da comparação"), glyph = Ic.x) { close(); put(keys - id) } } } }.padding(horizontal = 12.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                    Canvas(Modifier.size(16.dp, 4.dp)) { drawRoundRect(shades[i % shades.size], cornerRadius = CornerRadius(size.height)) }
                    Txt(nick(a), Type.label, modifier = Modifier.weight(1f), lines = 1, slide = touch.rested, heat = heat, hot = c.onAccent)
                    Txt(v?.let { Show.move(it, if (abs(it) >= 100) 0 else 1) } ?: if (busy) "…" else "–", Type.label.copy(fontFeatureSettings = "tnum"), if (v == null) c.muted else Hue.ink(c, v), lines = 1, heat = heat, hot = c.onAccent)
                }
            }
            if (keys.size < 5) Line(t("Pôr mais um"), glyph = Ic.plus) { modals.open { close -> PickSheet(hub, keys, close) { put(keys + it) } } }
            Spacer(Modifier.weight(1f)); Txt(t("O que passou não diz o que vem. Impostos e taxas não entram."), Type.small, c.muted, lines = 2)
        }
    } }
}
/** Com quem vale a pena comparar primeiro. */
private fun partner(repo: MarketRepo, key: String): List<String> = (if (key == "coin:90") listOf("metal:XAU") else if (key.startsWith("coin:")) listOf("coin:90") else if (key == "metal:XAU") listOf("fx:USD") else if (key.startsWith("metal:")) listOf("metal:XAU") else if (key == "fx:USD") listOf("fx:EUR") else if (key.startsWith("fx:")) listOf("fx:USD") else emptyList()).filter { it != "fx:${repo.money}" } + if (repo.brazil && !key.startsWith("rate:")) listOf("rate:cdi") else if (key.startsWith("rate:")) listOf("rate:ipca12").filter { it != key } else emptyList()

/** Escolher um ativo entre os da pessoa e os mais conhecidos. */
@Composable
internal fun PickSheet(hub: Hub, not: List<String>, close: () -> Unit, onPick: (String) -> Unit) {
    val repo = hub.market
    val all = remember { ((repo.mine.mapNotNull(Assets::of)).filter { racer(it) && it.kind != Kind.RATE } + (if (repo.brazil) listOf("rate:cdi", "rate:ipca12", "rate:poupanca").mapNotNull(Assets::of) else emptyList()) + Assets.metals.take(2) + Assets.monies.filter { it.code != repo.money }.take(8) + Assets.coins.take(20)).distinctBy { it.key }.filter { it.key !in not } }
    Sheet(t("Escolher um ativo"), width = 460.dp, glyph = Ic.chart) { LazyColumn(Modifier.weight(1f, false).keepFocus(), verticalArrangement = Arrangement.spacedBy(2.dp)) { items(all, key = { it.key }) { a -> Line(nick(a), if (a.kind == Kind.RATE) t("Quanto o dinheiro teria rendido nela") else under(a), lead = { AssetMark(a, 28.dp) }) { onPick(a.key); close() } } } }
}

// ---- E se eu tivesse investido? ----

/** Uma barra com nome: serve às duas contas. [mark] é onde fica a linha do que empata com a inflação. */
@Composable
private fun ResultBar(name: String, lead: @Composable () -> Unit, value: String, note: String, noteInk: Color, part: Float, best: Boolean, mark: Float?, height: Dp, requester: FocusRequester? = null, onClick: () -> Unit) {
    val touch = rememberTouch(); val c = Fg.c; val heat = touch.heat
    Row(Modifier.fillMaxWidth().height(height).body(touch, 15.dp, c.glassLow, sink = 0.012f).tv(touch, 15.dp, fill = true, requester = requester, onClick = onClick).padding(horizontal = 13.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        lead(); Txt(name, Type.label, modifier = Modifier.width(118.dp), lines = 2, heat = heat, hot = c.onAccent)
        Canvas(Modifier.weight(1f).height(14.dp)) {
            val k = heat.value.coerceIn(0f, 1f); val r = CornerRadius(4.dp.toPx()); val hue = if (best) c.accent else lerp(c.accent, c.surface, 0.42f)
            drawRoundRect(lerp(hue, c.onAccent, k), size = Size((size.width * part.coerceIn(0f, 1f)).coerceAtLeast(3.dp.toPx()), size.height), cornerRadius = r)
            if (mark != null) { val x = size.width * mark.coerceIn(0f, 1f); drawLine(lerp(c.text, c.onAccent, k), Offset(x, -8.dp.toPx()), Offset(x, size.height + 8.dp.toPx()), 1.6.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))) }
        }
        Column(Modifier.width(132.dp), horizontalAlignment = Alignment.End) { Txt(value, Type.label.copy(fontFeatureSettings = "tnum"), lines = 1, heat = heat, hot = c.onAccent); Txt(note, Type.small, noteInk, lines = 1, heat = heat, hot = c.onAccentSoft) }
    }
}

@Composable
internal fun PastScreen(hub: Hub) {
    val repo = hub.market; val modals = LocalModals.current; val c = Fg.c; val unit = repo.money
    var amount by remember { mutableStateOf(Drawer.text("cotacoes.quanto").toDoubleOrNull() ?: 1000.0) }; var years by remember { mutableIntStateOf(Drawer.text("cotacoes.anos").toIntOrNull() ?: 5) }
    val ids = listOf("coin:90", "coin:80", "metal:XAU", "metal:XAG", "fx:USD", "fx:EUR", "rate:cdi", "rate:poupanca").filter { (repo.brazil && unit == "BRL" || !it.startsWith("rate:")) && it != "fx:$unit" && !(unit == "BRL" && (it == "fx:EUR" || it == "metal:XAG")) }
    var grew by remember { mutableStateOf<Map<String, Double>>(emptyMap()) }; var price by remember { mutableStateOf<Double?>(null) }; var busy by remember { mutableStateOf(true) }
    val from = Moment.today().minusYears(years.toLong())
    LaunchedEffect(years, unit) {
        busy = true; grew = emptyMap(); price = null; val span = if (years == 1) Span.YEAR else if (years <= 5) Span.FIVE else Span.ALL
        repo.refresh(ids)
        suspend fun factor(a: Asset): Double? { if (a.kind == Kind.RATE) return grown(repo, a, if (years == 1) Span.YEAR else if (years <= 5) Span.FIVE else Span.TEN)?.let { l -> val v = Sums.value(l, from.stamp()) ?: return null; l.last().close / v }
            val l = grown(repo, a, span) ?: return null; if (l.first().at > from.stamp() + 40 * 86_400L) return null; val v = Sums.value(l, from.stamp()) ?: return null; return if (v > 0) l.last().close / v else null }
        if (unit == "BRL") Assets.of("rate:ipca12")?.let { price = factor(it) }
        for (id in ids) { val a = Assets.of(id) ?: continue; factor(a)?.let { grew = grew + (id to it) } }
        busy = false
    }
    val order = grew.entries.sortedByDescending { it.value }; val top = maxOf(order.firstOrNull()?.value ?: 1.0, price ?: 1.0); val start = rememberStart()
    ToolFrame(t("E se eu tivesse investido?")) { Column(Modifier.fillMaxSize(), Arrangement.spacedBy(12.dp)) {
        Row(Modifier.lane(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Chip(Show.money(amount, unit, places = 0), true, Ic.pencil, start) { modals.type(t("Quanto dinheiro?"), "", Show.money(amount, unit, places = 0), Typing.NUMBER) { s -> numberOf(s)?.takeIf { it > 0 }?.let { amount = it; Drawer.put("cotacoes.quanto", "$it") } } }
            Txt(t("há"), Type.text, c.muted); listOf(1, 2, 3, 5, 10).forEach { n -> Chip(if (n == 1) t("1 ano") else t("{0} anos", n), n == years) { years = n; Drawer.put("cotacoes.anos", "$n") } }; if (busy) Busy(18.dp)
        }
        Txt(if (order.isEmpty()) " " else t("{0} em {1} teriam virado hoje:", Show.money(amount, unit, places = 0), Show.day(from, true)), Type.text, c.muted, lines = 1)
        if (order.isEmpty()) Box(Modifier.fillMaxWidth().weight(1f), Alignment.Center) { if (busy) Busy() else Empty(Ic.wifiOff, t("Sem resposta"), t("Confira a internet da TV e tente de novo.")) }
        else LazyColumn(Modifier.fillMaxWidth().weight(1f).keepFocus(), contentPadding = PaddingValues(2.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { itemsIndexed(order, key = { _, e -> e.key }) { i, (id, f) -> val a = Assets.of(id)!!; val v = amount * f; val real = price?.let { (f / it - 1) * 100 }
            ResultBar(nick(a), { AssetMark(a, 30.dp) }, Show.money(v, unit, places = if (v >= 100_000) 0 else 2), Show.move((f - 1) * 100, 0), Hue.ink(c, f - 1), (f / top).toFloat(), i == 0, price?.let { (it / top).toFloat() }, 46.dp) { modals.info(nick(a), t("{0} viraram {1}, uma mudança de {2}.", Show.money(amount, unit, places = 0), Show.money(v, unit, places = 2), Show.move((f - 1) * 100, 1)) + (if (real != null) " " + (if (real >= 0) t("Descontada a inflação, o ganho de verdade foi de {0}.", Show.percent(real, 1)) else t("Descontada a inflação, a perda foi de {0}: o dinheiro compra menos do que antes.", Show.percent(-real, 1))) else ""), Ic.chart) }
        } }
        price?.let { Txt(t("A linha tracejada é a inflação: menos do que {0} é perder poder de compra.", Show.money(amount * it, unit, places = 0)), Type.small, c.text, lines = 1) }
        Txt(t("Sem impostos nem taxas, e com o câmbio de cada dia. O que passou não diz o que vem."), Type.small, c.muted, lines = 1)
    } }
}

// ---- Quanto rende ----

@Composable
internal fun FutureScreen(hub: Hub) {
    val repo = hub.market; val modals = LocalModals.current; val c = Fg.c; rememberDrawer()
    fun saved(id: String, or: Int) = Drawer.text("cotacoes.$id").toIntOrNull() ?: or
    var amount by remember { mutableStateOf(Drawer.text("cotacoes.quanto").toDoubleOrNull() ?: 1000.0) }; var months by remember { mutableIntStateOf(saved("meses", 12)) }; var cdb by remember { mutableIntStateOf(saved("cdb", 100)) }; var letter by remember { mutableIntStateOf(saved("lci", 90)) }
    LaunchedEffect(Unit) { repo.follow(listOf("rate:cdi", "rate:poupanca", "rate:ipca12")) }
    val cdi = repo.quotes["rate:cdi"]?.price; val pig = repo.quotes["rate:poupanca"]?.price; val ipca = repo.quotes["rate:ipca12"]?.price; val start = rememberStart(); val today = Moment.today()
    fun money(v: Double) = Show.money(v, "BRL", places = 2)
    ToolFrame(t("Quanto rende")) { Row(Modifier.fillMaxSize(), Arrangement.spacedBy(22.dp)) {
        Column(Modifier.width(390.dp).fillMaxHeight().keepFocus(), Arrangement.spacedBy(4.dp)) {
            Line(t("Quanto dinheiro?"), glyph = Ic.wallet, value = Show.money(amount, "BRL", places = 0), requester = start) { modals.type(t("Quanto dinheiro?"), "", Show.money(amount, "BRL", places = 0), Typing.NUMBER) { s -> numberOf(s)?.takeIf { it > 0 }?.let { amount = it; Drawer.put("cotacoes.quanto", "$it") } } }
            SliderLine(t("Prazo"), months, 1..60, 1, "", Ic.calendar, t("Em meses"), bar = 120.dp) { months = it; Drawer.put("cotacoes.meses", "$it") }
            SliderLine("CDB", cdb, 80..130, 1, "%", Ic.chart, t("Parte do CDI"), bar = 120.dp) { cdb = it; Drawer.put("cotacoes.cdb", "$it") }
            SliderLine(t("LCI ou LCA"), letter, 70..110, 1, "%", Ic.house, t("Parte do CDI"), bar = 120.dp) { letter = it; Drawer.put("cotacoes.lci", "$it") }
            Spacer(Modifier.height(6.dp))
            Txt(if (cdi == null) t("Buscando os juros de hoje…") else t("Com o CDI de hoje, {0} ao ano, e a poupança a {1} ao mês. Ninguém sabe se eles ficam assim até o fim.", Show.percent(cdi), Show.percent(pig ?: 0.0)), Type.small, c.muted, Modifier.padding(horizontal = 16.dp), lines = 3)
            Txt(t("O CDB e a LCI têm a garantia do FGC até R$ 250 mil por banco; o Tesouro, a do governo."), Type.small, c.muted, Modifier.padding(horizontal = 16.dp), lines = 2)
        }
        Column(Modifier.weight(1f).fillMaxHeight(), Arrangement.spacedBy(8.dp)) {
            if (cdi == null || pig == null) Box(Modifier.fillMaxSize(), Alignment.Center) { if (repo.lost.isNotEmpty()) Empty(Ic.wifiOff, t("Sem resposta"), t("Confira a internet da TV e tente de novo.")) else Busy() }
            else {
                val end = today.plusMonths(months.toLong()); val all = listOf(Triple(Sums.Paper.SELIC, "Tesouro Selic", 100), Triple(Sums.Paper.CDB, t("CDB de {0}%", cdb), cdb), Triple(Sums.Paper.LETTER, t("LCI ou LCA de {0}%", letter), letter), Triple(Sums.Paper.SAVINGS, t("Poupança"), 100)).map { (p, n, s) -> Triple(p, n, Sums.net(p, amount, months, cdi, s.toDouble(), pig, today)) }
                val best = all.maxOf { it.third.net }; val least = 0.0; val most = (best - amount).coerceAtLeast(0.01)
                Txt(t("No bolso em {0}", Show.day(end, true)), Type.heading, lines = 1)
                all.sortedByDescending { it.third.net }.forEach { (p, name, n) -> val gain = n.net - amount
                    ResultBar(name, {}, money(n.net), t("{0} de ganho", money(gain)), if (n.net == best) c.text else c.muted, ((gain - least) / most).toFloat(), n.net == best, null, 56.dp) { modals.info(name, t("Rende {0}. De imposto, {1}. Sobra {2} de ganho.", money(n.gross - amount), money(n.tax), money(gain)) + " " + t(when (p) { Sums.Paper.SELIC -> k("O Tesouro Selic pode ser vendido em qualquer dia útil. A conta já tira a taxa de 0,20% ao ano da bolsa, cobrada só do que passa de R$ 10 mil."); Sums.Paper.CDB -> k("O imposto cai com o tempo: 22,5% até seis meses, 20% até um ano, 17,5% até dois anos e 15% depois disso."); Sums.Paper.LETTER -> k("As LCI e LCA emitidas a partir de 1º de janeiro de 2027 pagam 5% de imposto; as de antes continuam isentas. Costumam prender o dinheiro por alguns meses."); else -> k("A poupança não paga imposto, mas só rende na data de aniversário do depósito: quem tira antes perde o mês.") }), Ic.info) }
                }
                Spacer(Modifier.height(2.dp))
                // O ganho da LCI não paga imposto, ou paga pouco; o do CDB paga. Esta é a conta que faz os dois se encontrarem.
                val l = all.first { it.first == Sums.Paper.LETTER }.third.net; var even = 70.0; while (even < 200 && Sums.net(Sums.Paper.CDB, amount, months, cdi, even, pig, today).net < l) even += 0.5
                Txt(t("Nesse prazo, uma LCI de {0}% do CDI empata com um CDB de {1}%.", letter, Show.number(even, 1)), Type.text, lines = 2)
                if (ipca != null) { val need = amount * (1 + ipca / 100).pow(months / 12.0); Txt(t("Se a inflação ficar em {0} ao ano, é preciso chegar a {1} só para não perder poder de compra.", Show.percent(ipca), money(need)), Type.small, c.muted, lines = 2) }
            }
        }
    } }
}
