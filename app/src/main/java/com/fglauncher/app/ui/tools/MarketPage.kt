package com.fglauncher.app.ui.tools

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import com.fglauncher.app.Hub
import com.fglauncher.app.core.k
import com.fglauncher.app.core.t
import com.fglauncher.app.football.Moment
import com.fglauncher.app.market.Asset
import com.fglauncher.app.market.Assets
import com.fglauncher.app.market.Bell
import com.fglauncher.app.market.Bonds
import com.fglauncher.app.market.Hold
import com.fglauncher.app.market.Kind
import com.fglauncher.app.market.MarketRepo
import com.fglauncher.app.market.Quote
import com.fglauncher.app.market.Rate
import com.fglauncher.app.market.Rates
import com.fglauncher.app.market.Show
import com.fglauncher.app.market.Span
import com.fglauncher.app.market.Sums
import com.fglauncher.app.market.stamp
import com.fglauncher.app.market.Track
import com.fglauncher.app.market.dayOf
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.tools.Drawer
import com.fglauncher.app.ui.kit.Bud
import com.fglauncher.app.ui.kit.Busy
import com.fglauncher.app.ui.kit.Button
import com.fglauncher.app.ui.kit.Chip
import com.fglauncher.app.ui.kit.Empty
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Icon
import com.fglauncher.app.ui.kit.Line
import com.fglauncher.app.ui.kit.LocalModals
import com.fglauncher.app.ui.kit.Pivot
import com.fglauncher.app.ui.kit.Sheet
import com.fglauncher.app.ui.kit.Txt
import com.fglauncher.app.ui.kit.Typing
import com.fglauncher.app.ui.kit.body
import com.fglauncher.app.ui.kit.enterOn
import com.fglauncher.app.ui.kit.info
import com.fglauncher.app.ui.kit.keepFocus
import com.fglauncher.app.ui.kit.rememberTouch
import com.fglauncher.app.ui.kit.tv
import com.fglauncher.app.ui.kit.type
import kotlin.math.abs

/** Com um item na mão, as setas para cima e para baixo o levam, em vez de sair dele. */
internal fun Modifier.steps(on: Boolean, move: (Int) -> Boolean): Modifier = if (!on) this else onPreviewKeyEvent { e -> val by = if (e.key == Key.DirectionUp) -1 else if (e.key == Key.DirectionDown) 1 else return@onPreviewKeyEvent false; if (e.type == KeyEventType.KeyDown) move(by); true }

/** Um número da página, com o que ele quer dizer: OK conta em palavras simples. */
internal class Fact(val name: String, val value: String, val note: String, val move: Double? = null, val under: String = "", val low: Double = 0.0, val high: Double = 0.0, val now: Double = 0.0)

/** A página de um ativo: o preço, o gráfico que se lê com as setas e os números, cada um com a sua explicação. */
@Composable
internal fun AssetScreen(hub: Hub, id: String, go: (Stop) -> Unit) {
    val repo = hub.market; val modals = LocalModals.current; val c = Fg.c
    val a = Assets.of(id) ?: repo.top.firstOrNull { it.key == id } ?: repo.funds.all().firstOrNull { it.key == id }
    LaunchedEffect(id) { if (id.startsWith("fund:")) repo.funds.open() }
    if (a == null) { ToolFrame(t("Cotações")) { Box(Modifier.fillMaxSize(), Alignment.Center) { Empty(Ic.search, t("Este ativo não está mais na fonte"), t("Ele pode ter mudado de nome ou vencido. Tire-o da tela inicial segurando OK nele.")) } }; return }
    LaunchedEffect(a.key, repo.money) { Assets.keep(a); repo.follow(listOf(a.key) + if (a.code == "selic" || a.code == "cdi") listOf("rate:ipca12") else emptyList()) }
    LaunchedEffect(a.key) { repo.peak(a) }
    val q = repo.quotes[a.key]; val unit = repo.money; val spans = repo.spans(a)
    var span by remember(a.key) { mutableStateOf(runCatching { Span.valueOf(Drawer.text("cotacoes.periodo.${a.kind.tag}")) }.getOrNull()?.takeIf { it in spans } ?: if (a.kind == Kind.COIN) Span.DAY else if (Span.YEAR in spans) Span.YEAR else spans.last()) }
    var layers by remember { mutableStateOf(read()) }
    var track by remember(a.key, unit, repo.grams) { mutableStateOf<Track?>(null) }; var shown by remember(a.key, unit, repo.grams) { mutableStateOf<Span?>(null) }; var busy by remember { mutableStateOf(true) }
    LaunchedEffect(a.key, unit, repo.grams, span, repo.checked[repo.source(a, q)]?.div(900)) { busy = track == null || shown != span; repo.track(a.key, span)?.let { track = it; shown = span }; val got = repo.history(a, span); if (got != null) { track = got; shown = span } else if (shown != span) track = null; busy = false }
    // Um ano de preços alimenta os números da direita, seja qual for o período do gráfico.
    var week by remember(a.key, unit) { mutableStateOf(repo.track(a.key, Span.WEEK)) }
    var year by remember(a.key, unit, repo.grams) { mutableStateOf(repo.track(a.key, wide(spans))) }
    // A semana de uma criptomoeda vem junto, para "Em 7 dias" dizer o mesmo que o gráfico dela.
    LaunchedEffect(a.key, unit, repo.grams) { year = repo.history(a, wide(spans)); if (a.kind == Kind.COIN) week = repo.history(a, Span.WEEK) }
    val pin = remember(a.key, span) { mutableStateOf(Pin()) }
    val start = rememberStart(a.key)
    val l = track?.takeIf { shown == span || busy }?.let { x -> if (layers.candles && x.candles) x else x.upTo(q) }
    ToolFrame(a.title) { Column(Modifier.fillMaxSize(), Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth().height(56.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            AssetMark(a, 48.dp)
            Column(Modifier.weight(1f)) {
                if (q == null) Txt(if (repo.busy.isNotEmpty()) t("Buscando o preço…") else t("Sem preço agora"), Type.title, c.muted, lines = 1)
                else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) { Txt(Show.main(a, q), Type.title.copy(fontSize = Type.title.fontSize * 1.16f, lineHeight = Type.title.lineHeight * 1.12f), if (repo.stale(a, q)) c.muted else c.text, lines = 1); if (a.kind != Kind.RATE && !repo.stale(a, q)) Move(a, q, Type.label); if (a.kind == Kind.RATE || !repo.stale(a, q)) Txt(since(a, q) + if (a.kind == Kind.METAL) ", " + (if (repo.grams) t("por grama") else t("por onça")) else "", Type.small, c.muted, lines = 1) }
                Fresh(repo, a, q)
            }
            Row(Modifier.keepFocus(), Arrangement.spacedBy(8.dp)) {
                val on = a.key in repo.mine; val bell = repo.bells.any { it.key == a.key }
                Bud(Ic.star, if (on) t("Tirar da minha lista") else t("Pôr na minha lista"), on = on) { repo.toggle(a) }
                Bud(Ic.bell, t("Avisar do preço"), on = bell) { modals.open { close -> BellSheet(hub, a, close) } }
                if (racer(a)) Bud(Ic.chart, t("Comparar")) { go(Stop.Race(listOf(a.key))) }
                Bud(Ic.dots, t("Mais")) { modals.open { close -> AssetMenu(hub, a, close, go, null) } }
            }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            LazyRow(Modifier.weight(1f).enterOn { start }, contentPadding = PaddingValues(horizontal = 2.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) { items(spans, key = { it.name }) { s -> Chip(t(s.title), s == span, requester = if (s == span) start else null) { span = s; Drawer.put("cotacoes.periodo.${a.kind.tag}", s.name) } } }
            if (track?.candles == true) Chip(t("Velas"), layers.candles, Ic.chart) { layers = layers.copy(candles = !layers.candles); keep(layers) }
            if (track?.daily == true && a.kind != Kind.RATE && (track?.bars?.size ?: 0) > 25) { Chip(t("Médias"), layers.averages) { layers = layers.copy(averages = !layers.averages); keep(layers) }; Chip(t("Força"), layers.strength) { layers = layers.copy(strength = !layers.strength); keep(layers) } }
        }
        Row(Modifier.fillMaxWidth().weight(1f), Arrangement.spacedBy(18.dp)) {
            // O espaço deixa o contorno do foco passar sem encostar no que o cursor lê.
            Column(Modifier.weight(1f).fillMaxHeight(), Arrangement.spacedBy(12.dp)) {
                Reading(a, l, span, pin.value)
                Box(Modifier.fillMaxWidth().weight(1f), Alignment.Center) {
                    if (l == null) { if (busy) Busy() else Empty(Ic.wifiOff, t("Sem gráfico agora"), t("A fonte não respondeu. O gráfico aparece quando ela voltar.")) }
                    else ChartPad(pin, l.bars.size) {
                        val marks = repo.bells.filter { it.key == a.key && it.unit == l.unit }.map { Mark(it.price, t("Aviso: {0}", Show.scale(a, it.price, l.unit))) } + repo.holds.filter { it.key == a.key && it.unit == l.unit && it.paid > 0 }.map { Mark(it.paid, t("Você pagou {0}", if (repo.veiled) DOTS else Show.scale(a, it.paid, l.unit))) }
                        PriceChart(a, l, span, Modifier.fillMaxSize(), layers.copy(candles = layers.candles && l.candles, averages = layers.averages && l.daily, strength = layers.strength && l.daily), pin, marks)
                    }
                }
            }
            val facts = remember(a, q, year, week, repo.peaks[a.code], unit, repo.veiled, repo.holds) { facts(repo, a, q, year) }
            Pivot(0.42f) { LazyColumn(Modifier.width(262.dp).fillMaxHeight().keepFocus(), contentPadding = PaddingValues(2.dp, 2.dp, 2.dp, 30.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { items(facts, key = { it.name }) { f -> FactCard(f) { modals.info(f.name, f.note, Ic.info) } } } }
        }
    } }
}
private fun wide(spans: List<Span>) = if (Span.YEAR in spans) Span.YEAR else spans.last()
private fun read() = Drawer.text("cotacoes.camadas").let { Layers(candles = 'v' in it, averages = 'm' in it, strength = 'f' in it) }
private fun keep(l: Layers) = Drawer.put("cotacoes.camadas", (if (l.candles) "v" else "") + (if (l.averages) "m" else "") + if (l.strength) "f" else "")

/** O que o cursor está lendo; sem cursor, o resumo do período. */
@Composable
private fun Reading(a: Asset, l: Track?, span: Span, pin: Pin) {
    val c = Fg.c; if (l == null) { Txt(" ", Type.label); return }
    val at = l.bars.getOrNull(pin.at); val from = l.bars.getOrNull(pin.from); val h24 = Fg.conf.clock24
    fun date(x: Long) = if (span == Span.DAY || span == Span.WEEK) Show.stamp(Quote(0.0, "", at = x), h24, Moment.now()) else if (a.kind == Kind.RATE && Rates.of(a.code)?.monthly == true) Show.month(dayOf(x)) else Show.day(dayOf(x), true)
    fun value(v: Double) = if (a.kind == Kind.RATE) Show.rate(a, v) else Show.money(v, l.unit)
    Row(Modifier.fillMaxWidth().height(20.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        if (at == null) {
            val low = l.bars.minBy { it.low }; val high = l.bars.maxBy { it.high }
            // Num dia, a variação que vale é a das 24 horas, que já está no alto: a do gráfico, que começa uns minutos antes ou depois, seria outro número.
            if (a.kind != Kind.RATE && span != Span.DAY) Txt("${t(span.title)}: ${Show.move(l.change)}", Type.label, Hue.ink(c, l.change), lines = 1)
            Txt(t("mínima {0}, máxima {1}", value(low.low), value(high.high)), Type.small, c.muted, lines = 1)
        } else if (from != null && pin.from != pin.at) {
            val (x, y) = if (from.at < at.at) from to at else at to from; val v = if (x.close != 0.0) (y.close / x.close - 1) * 100 else 0.0
            if (a.kind != Kind.RATE) Txt(Show.move(v), Type.label, Hue.ink(c, v), lines = 1)
            Txt(t("de {0} a {1}: {2} para {3}", date(x.at), date(y.at), value(x.close), value(y.close)), Type.small, c.text, lines = 1)
        } else {
            Txt(value(at.close), Type.label, lines = 1); Txt(date(at.at), Type.small, c.muted, lines = 1)
            if (l.candles && at.high > at.low) Txt(t("abriu {0}, mínima {1}, máxima {2}", Show.scale(a, at.open, l.unit), Show.scale(a, at.low, l.unit), Show.scale(a, at.high, l.unit)), Type.small, c.muted, Modifier.weight(1f), lines = 1)
            else Txt(t("OK marca este ponto para medir"), Type.small, c.muted, Modifier.weight(1f), lines = 1)
        }
    }
}

/** O gráfico em foco: esquerda e direita andam por ele, OK marca o ponto de partida de uma medida, e OK de novo a desfaz. */
@Composable
internal fun ChartPad(pin: androidx.compose.runtime.MutableState<Pin>, size: Int, content: @Composable () -> Unit) {
    val touch = rememberTouch(); val held = remember { intArrayOf(0) }
    LaunchedEffect(touch.focused, size) { if (!touch.focused) pin.value = Pin() else if (pin.value.at !in 0 until size) pin.value = Pin(size - 1) }
    Box(Modifier.fillMaxSize().onPreviewKeyEvent { e ->
        val by = if (e.key == Key.DirectionLeft) -1 else if (e.key == Key.DirectionRight) 1 else return@onPreviewKeyEvent false
        val at = pin.value.at; if (at < 0) return@onPreviewKeyEvent false
        if (e.type == KeyEventType.KeyUp) { held[0] = 0; return@onPreviewKeyEvent true }
        // Na ponta da direita, a seta sai do gráfico e vai para os números.
        if (by > 0 && at >= size - 1 && held[0] == 0) return@onPreviewKeyEvent false
        // Segurando a seta, o passo cresce: um ano de dias não pode levar um minuto.
        held[0]++; val step = if (held[0] > 24) size / 24 else if (held[0] > 6) size / 60 else 1
        pin.value = Pin((at + by * step.coerceAtLeast(1)).coerceIn(0, size - 1), pin.value.from); true
    }.tv(touch, 23.dp, gap = 5.dp) { val p = pin.value; pin.value = if (p.from >= 0) Pin(p.at) else Pin(p.at, p.at) }.padding(start = 6.dp, end = 4.dp, bottom = 3.dp)) { content() }
}

@Composable
private fun FactCard(f: Fact, onClick: () -> Unit) {
    val touch = rememberTouch(); val c = Fg.c; val heat = touch.heat
    Column(Modifier.fillMaxWidth().body(touch, 15.dp, c.glassLow, sink = 0.012f).tv(touch, 15.dp, fill = true, onClick = onClick).padding(horizontal = 13.dp, vertical = 8.dp), Arrangement.spacedBy(2.dp)) {
        Txt(f.name, Type.small, c.muted, lines = 1, heat = heat, hot = c.onAccentSoft)
        Txt(f.value, Type.label.copy(fontFeatureSettings = "tnum"), if (f.move != null) Hue.ink(c, f.move) else c.text, lines = 1, slide = touch.rested, heat = heat, hot = c.onAccent)
        if (f.high > f.low) RangeBar(f.low, f.high, f.now, Modifier.fillMaxWidth().padding(vertical = 3.dp).height(12.dp), heat)
        if (f.under.isNotEmpty()) Txt(f.under, Type.small, c.muted, lines = 1, slide = touch.rested, heat = heat, hot = c.onAccentSoft)
    }
}

internal const val DOTS = "••••"

/** Os números de um ativo, na ordem em que ajudam, com a explicação de cada um. */
private fun facts(repo: MarketRepo, a: Asset, q: Quote?, year: Track?): List<Fact> = buildList {
    val u = q?.unit ?: repo.money; val y = year?.bars.orEmpty(); val now = q?.mark; val today = Moment.today().stamp()
    fun money(v: Double) = Show.money(v, u, tight = true)
    repo.holds.firstOrNull { it.key == a.key }?.let { h -> if (q == null || h.unit != u) return@let; val worth = h.amount * q.price; val gain = if (h.paid > 0) (q.price / h.paid - 1) * 100 else null
        add(Fact(t("O que você tem"), if (repo.veiled) DOTS else Show.money(worth, u, places = 2), t("A quantidade que você anotou, vezes o preço de agora. Fica só nesta TV, e dá para mudar ou apagar em Mais, Quanto você tem."), under = gain?.let { g -> Show.move(g) + (if (repo.veiled) "" else ", " + Show.money(worth - h.amount * h.paid, u, places = 2)) }.orEmpty())) }
    // O lugar dela fica guardado enquanto a história não chega: se entrasse depois, por cima, a lista abriria já rolada.
    if (year == null && a.kind != Kind.RATE && a.kind != Kind.FUND) add(Fact(t("Faixa de um ano"), "…", t("O preço mais baixo e o mais alto do período. A bolinha mostra onde está o de agora: à esquerda, perto do mais baixo; à direita, perto do mais alto.")))
    if (y.size > 20 && now != null && a.kind != Kind.RATE) {
        val low = minOf(y.minOf { it.low }, now); val high = maxOf(y.maxOf { it.high }, now); val long = y.last().at - y.first().at > 300 * 86_400L
        add(Fact(if (long) t("Faixa de um ano") else t("Faixa do período"), "${Show.scale(a, low, u)} – ${Show.scale(a, high, u)}", t("O preço mais baixo e o mais alto do período. A bolinha mostra onde está o de agora: à esquerda, perto do mais baixo; à direita, perto do mais alto."), low = low, high = high, now = now))
    }
    val swing = if (y.size > 60 && a.kind != Kind.RATE) Sums.swing(y.map { it.close }, if (a.kind == Kind.COIN) 365 else 252) else null
    val moves = y.map { it }.let { b -> if (b.isEmpty() || now == null || b.last().at >= q.at) b else b + com.fglauncher.app.market.Bar(q.at, now) }
    fun since(days: Int, name: String, note: String) { if (a.kind != Kind.RATE) Sums.since(moves, days, today)?.let { add(Fact(name, Show.move(it), note, it)) } }
    val period = t("Quanto o preço mudou nesse tempo, já na moeda escolhida. O que passou não diz o que vem.")
    when (a.kind) {
        Kind.COIN -> if (q != null) {
            if (q.hour != null && !repo.stale(a, q)) add(Fact(t("Na última hora"), Show.move(q.hour), t("Quanto o preço em dólar mudou na última hora."), q.hour))
            repo.week(a, q)?.let { add(Fact(t("Em 7 dias"), Show.move(it), if (repo.track(a.key, Span.WEEK) != null) period else t("Quanto o preço em dólar mudou nos últimos sete dias."), it)) }
            since(30, t("Em 30 dias"), period); since(365, t("Em um ano"), period)
            val rate = if (q.usd > 0) q.price / q.usd else 1.0
            if (q.cap > 0) add(Fact(t("Valor de mercado"), Show.large(q.cap * rate, u), t("O preço vezes todas as moedas que existem. Serve para comparar tamanhos: uma moeda de um centavo pode valer, no total, mais do que uma de mil reais."), under = if (q.rank > 0) t("{0}ª maior do mundo", q.rank) else ""))
            if (q.volume > 0) add(Fact(t("Negociado em 24 horas"), Show.large(q.volume * rate, u), t("Quanto foi comprado e vendido no último dia. Com pouco volume, é difícil vender sem derrubar o preço."), under = if (q.cap > 0) t("{0} do valor de mercado", Show.percent(q.volume / q.cap * 100, 1)) else ""))
            repo.peaks[a.code]?.takeIf { it.first > 0 }?.let { (top, at) -> val v = (q.usd / top - 1) * 100; add(Fact(t("Recorde de preço"), Show.money(top, "USD", true), t("O preço mais alto da história, em dólar, e quanto falta para voltar a ele."), under = t("{0} desde {1}", Show.move(v, 1), Show.day(dayOf(at), true)))) }
            if (q.supply > 0) add(Fact(t("Moedas que existem"), Show.brief(q.supply), t("Quantas já foram criadas. Algumas têm um limite que nunca será passado, como o Bitcoin, com 21 milhões; outras são criadas para sempre."), under = if (q.most > 0) t("{0} do limite de {1}", Show.percent(q.supply / q.most * 100, 0), Show.brief(q.most)) else t("Sem limite")))
        }
        Kind.MONEY -> if (q != null) {
            add(Fact(t("Ao contrário"), Show.money(1 / q.price, a.code, places = 4), t("Quanto uma unidade da sua moeda compra desta."), under = t("por {0}", Show.money(1.0, u, places = 0))))
            if (q.sell > 0 && !q.day) add(Fact(t("Compra e venda"), "${Show.number(q.sell, 4)} / ${Show.number(q.price, 4)}", t("A PTAX, a taxa oficial do Banco Central: a média do que os bancos negociam entre si. Na casa de câmbio e no cartão o preço é maior, porque entram a margem deles e o imposto.")))
            since(30, t("Em 30 dias"), period); since(182, t("Em 6 meses"), period); since(365, t("Em um ano"), period); Sums.year(moves)?.let { add(Fact(t("No ano"), Show.move(it), period, it)) }
        }
        Kind.METAL -> if (q != null) {
            add(Fact(if (repo.grams) t("A onça") else t("O grama"), money(if (repo.grams) q.price * MarketRepo.OUNCE else q.price / MarketRepo.OUNCE), t("No mundo, os metais são cotados por onça troy, que tem 31,1 gramas. No Brasil, o ouro é vendido por grama. Dá para trocar em Opções.")))
            since(30, t("Em 30 dias"), period); since(182, t("Em 6 meses"), period); since(365, t("Em um ano"), period); Sums.year(moves)?.let { add(Fact(t("No ano"), Show.move(it), period, it)) }
        }
        Kind.RATE -> if (q != null) {
            val x = Rates.of(a.code); if (x != null) add(Fact(t("O que é"), t(x.name), t(x.note), under = t("OK para ler")))
            q.before?.let { add(Fact(if (x?.monthly == true) t("Mês anterior") else t("Antes"), Show.rate(a, it), if (x?.monthly == true) t("O valor do mês de antes deste.") else t("O valor que valia antes da última mudança."), under = if (x?.monthly != true && q.since > 0) t("mudou em {0}", Show.day(dayOf(q.since), true)) else "")) }
            if (y.size > 5) { val low = y.minOf { it.close }; val high = y.maxOf { it.close }; if (high > low) add(Fact(t("Faixa de um ano"), "${Show.rate(a, low)} – ${Show.rate(a, high)}", t("O menor e o maior valor do último ano."), low = low, high = high, now = q.price)) }
            if (a.code == "selic" || a.code == "cdi") repo.quotes["rate:ipca12"]?.let { p -> val real = ((1 + q.price / 100) / (1 + p.price / 100) - 1) * 100; add(Fact(t("Acima da inflação"), Show.percent(real), t("O juro real: o que sobra da taxa depois de descontar a inflação dos últimos 12 meses. É o que faz o dinheiro crescer de verdade."), under = t("ao ano, com o IPCA de {0}", Show.percent(p.price)))) }
            if (x?.form == Rate.Form.MONTH && x.monthly && y.size >= 12) { val v = (y.takeLast(12).fold(1.0) { s, b -> s * (1 + b.close / 100) } - 1) * 100; add(Fact(t("Em 12 meses"), Show.percent(v), t("Os últimos doze meses somados, um em cima do outro."))) }
        }
        Kind.BOND -> if (q != null) {
            val f = Bonds.sort(a.code)?.family; if (f != null) add(Fact(t("O que é"), t(f.title), t(f.note), under = t("OK para ler")))
            add(Fact(t("Para comprar"), Show.money(q.price, "BRL", places = 2), t("O preço de um título inteiro. Dá para comprar um pedaço dele, a partir de 1%."), under = q.rate?.let { t("rende {0} ao ano", Show.bond(a, it)) }.orEmpty()))
            if (q.sell > 0) add(Fact(t("Para vender"), Show.money(q.sell, "BRL", places = 2), t("Quanto o Tesouro paga hoje a quem vende antes do vencimento. Quando a taxa sobe, este preço cai; quando ela cai, ele sobe.")))
            Bonds.due(a.code)?.let { d -> val left = d.toEpochDay() - Moment.today().toEpochDay(); add(Fact(t("Vencimento"), Show.day(d, true), t("O dia em que o Tesouro devolve o dinheiro. Quem espera até lá recebe exatamente a taxa que combinou, sem depender do preço no caminho."), under = if (left >= 730) t("faltam {0} anos", left / 365) else t("faltam {0} dias", left.coerceAtLeast(0)))) }
            since(30, t("Em 30 dias"), t("Quanto o preço de venda mudou nesse tempo.")); since(365, t("Em um ano"), t("Quanto o preço de venda mudou nesse tempo."))
        }
        Kind.FUND -> if (q != null) {
            since(30, t("Em 30 dias"), period); since(91, t("Em 3 meses"), period)
            if (q.cap > 0) add(Fact(t("Patrimônio"), Show.large(q.cap, "BRL"), t("Todo o dinheiro que está no fundo."))); if (q.supply > 0) add(Fact(t("Cotistas"), Show.number(q.supply, 0), t("Quantas pessoas e empresas têm dinheiro nele.")))
            add(Fact(t("CNPJ"), cnpj(a.code), t("O número do fundo. Confira se é o mesmo do seu banco ou da sua corretora: há fundos de nomes quase iguais.")))
        }
    }
    if (swing != null) add(Fact(t("Quanto balança"), Show.percent(swing, 0), t("A volatilidade: o tamanho das idas e vindas do preço em um ano. Quanto maior, mais ele pode subir ou cair de repente. Para comparar, a poupança tem zero."), under = t(if (swing < 8) k("Muito pouco") else if (swing < 20) k("Pouco") else if (swing < 45) k("Bastante") else k("Muito"))))
    if (y.size > 60 && a.kind != Kind.RATE) Sums.fall(y.map { it.close }).let { if (it < -0.5) add(Fact(t("Maior queda no período"), Show.move(it), t("Quanto perdeu quem comprou no pior dia e vendeu no pior dia depois dele, dentro do período."), it)) }
}
internal fun cnpj(s: String) = if (s.length != 14) s else "${s.substring(0, 2)}.${s.substring(2, 5)}.${s.substring(5, 8)}/${s.substring(8, 12)}-${s.substring(12)}"

// ---- Os avisos ----

/** Um número escrito por gente: com vírgula ou com ponto, com ou sem separar os milhares. */
internal fun numberOf(s: String): Double? {
    val x = s.filter { it.isDigit() || it == ',' || it == '.' }; if (x.none { it.isDigit() }) return null
    val last = maxOf(x.lastIndexOf(','), x.lastIndexOf('.')); if (last < 0) return x.toDoubleOrNull()
    val mark = x[last]; val twice = x.count { it == mark } > 1; val both = ',' in x && '.' in x; val tail = x.length - last - 1
    // Um sinal só, com três casas depois dele, separa milhares na língua que usa esse sinal para isso: 1.500 aqui, 1,500 nos Estados Unidos.
    val thousands = twice || !both && tail == 3 && x.first() != '0' && mark == java.text.DecimalFormatSymbols.getInstance(com.fglauncher.app.core.I18n.locale).groupingSeparator
    return (if (thousands) x.filter { it.isDigit() } else x.substring(0, last).filter { it.isDigit() } + "." + x.substring(last + 1)).toDoubleOrNull()
}

@Composable
internal fun BellSheet(hub: Hub, a: Asset, close: () -> Unit) {
    rememberDrawer(); val repo = hub.market; val modals = LocalModals.current; val q = repo.quotes[a.key]
    val here = repo.bells.filter { it.key == a.key }
    fun put(price: Double, now: Quote) { if (price <= 0 && a.kind != Kind.RATE || price == now.price) return; Assets.keep(a); repo.bells = repo.bells + Bell(a.key, price, now.unit, price > now.price, System.currentTimeMillis()); hub.toast(if (price > now.price) t("Aviso ligado: quando {0} subir a {1}", a.title, value(a, price, now.unit)) else t("Aviso ligado: quando {0} cair a {1}", a.title, value(a, price, now.unit))) }
    Sheet(t("Avisar do preço de {0}", a.title), if (q == null) t("Sem preço agora") else t("Agora: {0}. O aviso aparece por cima do que estiver na tela, com a TV ligada, e segue o atraso da fonte.", value(a, q.price, q.unit)), glyph = Ic.bell, width = 540.dp) { LazyColumn(Modifier.weight(1f, false), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        items(here, key = { it.id }) { b -> Line(if (b.above) t("Quando subir a {0}", value(a, b.price, b.unit)) else t("Quando cair a {0}", value(a, b.price, b.unit)), t("OK para apagar"), if (b.above) Ic.up else Ic.down) { repo.bells = repo.bells - b } }
        if (q != null) {
            if (a.kind != Kind.RATE) for (p in listOf(5, 10, -5, -10)) item(key = "p$p") { val v = round(q.price * (1 + p / 100.0)); Line(if (p > 0) t("Se subir {0}%", p) else t("Se cair {0}%", -p), value(a, v, q.unit), if (p > 0) Ic.up else Ic.down) { put(v, q); close() } }
            item(key = "outro") { Line(t("Escolher o valor"), glyph = Ic.pencil) { modals.type(t("Avisar quando o preço chegar a"), "", value(a, q.price, q.unit), Typing.NUMBER) { s -> numberOf(s)?.let { put(it, q) } } } }
        }
    }; Spacer(Modifier.height(6.dp)); Button(t("Pronto"), primary = true) { close() } }
}
/** Um valor em palavras de quem lê: em dinheiro, ou em por cento quando é um juro. */
internal fun value(a: Asset, v: Double, unit: String) = if (a.kind == Kind.RATE) Show.rate(a, v) else Show.money(v, unit, true)
/** Um aviso em 5% acima não precisa de centavos quebrados: três algarismos significativos a mais do que a diferença bastam. */
private fun round(v: Double): Double { if (v == 0.0) return v; val p = Math.pow(10.0, Math.floor(Math.log10(abs(v))) - 3); return Math.round(v / p) * p }

@Composable
internal fun BellsSheet(hub: Hub, close: () -> Unit) {
    rememberDrawer(); val repo = hub.market
    Sheet(t("Avisos de preço"), if (repo.bells.isEmpty()) t("Nenhum aviso ligado. Segure OK num ativo e escolha Avisar do preço.") else t("Cada um avisa uma vez e se desliga."), glyph = Ic.bell, width = 540.dp) {
        LazyColumn(Modifier.weight(1f, false), verticalArrangement = Arrangement.spacedBy(2.dp)) { items(repo.bells, key = { it.id }) { b -> val a = Assets.of(b.key); Line(a?.title ?: b.key, (if (b.unit != "%" && b.unit != "BRL" && b.unit != repo.money || b.unit == "BRL" && repo.money != "BRL" && a?.kind != Kind.BOND && a?.kind != Kind.FUND) t("Parado: os preços estão em outra moeda") else if (a == null) "" else if (b.above) t("Quando subir a {0}", value(a, b.price, b.unit)) else t("Quando cair a {0}", value(a, b.price, b.unit))) + " · " + t("OK para apagar"), if (b.above) Ic.up else Ic.down) { repo.bells = repo.bells - b } } }
        if (!com.fglauncher.app.system.Floats.can(hub)) Line(t("Permitir avisos por cima dos aplicativos"), t("Sem isso, eles só aparecem com o launcher na tela"), Ic.copy, tone = Fg.c.danger) { close(); hub.tv.openSettings(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, hub.app.packageName) }
        Spacer(Modifier.height(6.dp)); Button(t("Pronto"), primary = true) { close() }
    }
}

// ---- A carteira ----

@Composable
internal fun HoldSheet(hub: Hub, a: Asset, close: () -> Unit) {
    rememberDrawer(); val repo = hub.market; val modals = LocalModals.current; val q = repo.quotes[a.key]; val h = repo.holds.firstOrNull { it.key == a.key }; val unit = h?.unit ?: q?.unit ?: repo.money
    fun put(x: Hold?) { Assets.keep(a); repo.holds = repo.holds.filter { it.key != a.key } + listOfNotNull(x) }
    Sheet(t("Quanto você tem de {0}", a.title), t("Só para a TV fazer as contas. Fica guardado aqui, e em nenhum outro lugar."), glyph = Ic.wallet, width = 540.dp) {
        Line(t("Quantidade"), if (a.kind == Kind.BOND) t("Quantos títulos, com a parte quebrada: 0,35") else if (a.kind == Kind.METAL && repo.grams) t("Em gramas") else t("Pode ser quebrada, como 0,015"), Ic.hash, value = h?.let { Show.number(it.amount, 8, 0) } ?: t("Escrever")) { modals.type(t("Quantidade"), "", h?.let { Show.number(it.amount, 8, 0) }.orEmpty(), Typing.NUMBER) { s -> numberOf(s)?.let { n -> put(if (n <= 0) null else Hold(a.key, n, h?.paid ?: 0.0, unit)) } } }
        Line(t("Preço que pagou, em média"), t("Por unidade. Sem ele, a TV mostra o valor, mas não o ganho"), Ic.coin, value = if (h != null && h.paid > 0) Show.money(h.paid, unit, true) else t("Escrever")) { if (h == null) hub.toast(t("Escreva a quantidade primeiro")) else modals.type(t("Preço que pagou, em média"), "", q?.let { Show.money(it.price, unit, true) }.orEmpty(), Typing.NUMBER) { s -> numberOf(s)?.let { put(h.copy(paid = it)) } } }
        if (h != null && q != null && q.unit == h.unit) { val worth = h.amount * q.price; Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) { Txt(Show.money(worth, unit, places = 2), Type.title, lines = 1); if (h.paid > 0) { val g = worth - h.amount * h.paid; Txt("${Show.money(g, unit, places = 2)} (${Show.move((q.price / h.paid - 1) * 100)})", Type.label, Hue.ink(Fg.c, g), lines = 1) } } }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Button(t("Pronto"), primary = true) { close() }; if (h != null) Button(t("Apagar"), Ic.trash, danger = true) { put(null); close() } }
    }
}

/** Quanto vale tudo o que a pessoa anotou, na moeda dela, e quanto mudou no dia. */
internal fun wallet(repo: MarketRepo): Triple<Double, Double, Double?> { var now = 0.0; var before = 0.0; var paid = 0.0; var known = true; for (h in repo.holds) { val q = repo.quotes[h.key] ?: continue; if (q.unit != h.unit) continue; val v = h.amount * q.price; now += v; before += v / (1 + (q.move ?: 0.0) / 100); if (h.paid > 0) paid += h.amount * h.paid else known = false }; return Triple(now, now - before, if (known && paid > 0) now - paid else null) }

@Composable
internal fun Wallet(repo: MarketRepo, requester: FocusRequester? = null, onClick: () -> Unit) {
    val touch = rememberTouch(); val c = Fg.c; val heat = touch.heat; val turn = repo.turn
    LaunchedEffect(repo.holds.map { it.key }, repo.money) { repo.follow(repo.holds.map { it.key }) }
    val (now, day, gain) = remember(turn, repo.holds, repo.money) { wallet(repo) }
    Row(Modifier.fillMaxWidth().height(58.dp).body(touch, 18.dp, c.surface, sink = 0.012f).tv(touch, 18.dp, fill = true, requester = requester, onClick = onClick).padding(horizontal = 14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Icon(Ic.wallet, 26.dp, c.accent, heat = heat, hot = c.onAccent)
        Column(Modifier.weight(1f)) { Txt(t("Minha carteira"), Type.small, c.muted, lines = 1, heat = heat, hot = c.onAccentSoft); Txt(if (repo.veiled) DOTS else Show.money(now, repo.money, places = 2), Type.heading, lines = 1, heat = heat, hot = c.onAccent) }
        Column(horizontalAlignment = Alignment.End) {
            val p = if (now - day > 0) day / (now - day) * 100 else 0.0; Txt(t("{0} no dia", Show.move(p)), Type.small, Hue.ink(c, p), lines = 1, heat = heat, hot = c.onAccent)
            if (gain != null) Txt(t("{0} no total", if (repo.veiled) Show.move(gain / (now - gain) * 100) else Show.money(gain, repo.money, places = 2)), Type.small, Hue.ink(c, gain), lines = 1, heat = heat, hot = c.onAccent)
        }
    }
}

@Composable
internal fun WalletSheet(hub: Hub, close: () -> Unit, open: (String) -> Unit) {
    rememberDrawer(); val repo = hub.market; val c = Fg.c; val turn = repo.turn; val (now, _, gain) = remember(turn, repo.holds) { wallet(repo) }
    Sheet(t("Minha carteira"), t("Fica só nesta TV. Os impostos e as taxas não estão nesta conta."), glyph = Ic.wallet, width = 600.dp) {
        val list = repo.holds.mapNotNull { h -> val a = Assets.of(h.key) ?: return@mapNotNull null; Triple(a, h, repo.quotes[h.key]?.takeIf { it.unit == h.unit }) }.sortedByDescending { (_, h, q) -> (q?.price ?: 0.0) * h.amount }
        LazyColumn(Modifier.weight(1f, false), verticalArrangement = Arrangement.spacedBy(2.dp)) { items(list, key = { it.first.key }) { (a, h, q) ->
            val worth = q?.let { it.price * h.amount }; val part = if (worth != null && now > 0) worth / now * 100 else null; val g = if (q != null && h.paid > 0) (q.price / h.paid - 1) * 100 else null
            Line(a.title, listOfNotNull(part?.let { t("{0} da carteira", Show.percent(it, 0)) }, g?.let { t("{0} desde a compra", Show.move(it)) }).joinToString(" · "), lead = { AssetMark(a, 30.dp) }, value = if (repo.veiled) DOTS else worth?.let { Show.money(it, h.unit, places = 2) } ?: t("Em outra moeda")) { open(a.key) }
        } }
        if (gain != null && !repo.veiled) Txt(t("No total: {0}", Show.money(gain, repo.money, places = 2)), Type.label, Hue.ink(c, gain), Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Button(t("Pronto"), primary = true) { close() }; Button(if (repo.veiled) t("Mostrar os valores") else t("Esconder os valores"), if (repo.veiled) Ic.eye else Ic.eyeOff) { repo.veiled = !repo.veiled } }
    }
}
