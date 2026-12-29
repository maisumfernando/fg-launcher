package com.fglauncher.app.ui.tools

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.fglauncher.app.Hub
import com.fglauncher.app.core.k
import com.fglauncher.app.core.t
import com.fglauncher.app.football.Moment
import com.fglauncher.app.market.Asset
import com.fglauncher.app.market.Assets
import com.fglauncher.app.market.Bonds
import com.fglauncher.app.market.Kind
import com.fglauncher.app.market.MarketRepo
import com.fglauncher.app.market.Quote
import com.fglauncher.app.market.Rates
import com.fglauncher.app.market.Show
import com.fglauncher.app.market.Source
import com.fglauncher.app.market.Span
import com.fglauncher.app.market.Sums
import com.fglauncher.app.market.Track
import com.fglauncher.app.market.dayOf
import com.fglauncher.app.market.stamp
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
import com.fglauncher.app.ui.kit.OnBack
import com.fglauncher.app.ui.kit.Pivot
import com.fglauncher.app.ui.kit.Qr
import com.fglauncher.app.ui.kit.Sheet
import com.fglauncher.app.ui.kit.Spots
import com.fglauncher.app.ui.kit.Txt
import com.fglauncher.app.ui.kit.body
import com.fglauncher.app.ui.kit.enterOn
import com.fglauncher.app.ui.kit.keepFocus
import com.fglauncher.app.ui.kit.pick
import com.fglauncher.app.ui.kit.rememberTouch
import com.fglauncher.app.ui.kit.tv
import com.fglauncher.app.ui.kit.type
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Aonde se foi a partir das listas. */
internal sealed interface Stop { class Page(val key: String) : Stop; class Race(val keys: List<String>) : Stop; data object Past : Stop; data object Future : Stop; data object Wall : Stop; class Find(val words: String) : Stop }

internal enum class Shelf(val title: String) { MINE(k("Minha lista")), VIEW(k("Panorama")), COINS(k("Cripto")), MONEY(k("Moedas e ouro")), RATES(k("Juros e inflação")), BONDS(k("Tesouro Direto")), FUNDS(k("Fundos")), PLAY(k("Simular")) }

/** Cotações: as listas, a página de cada ativo e as contas em cima deles. [start] é o ativo de um cartão da tela inicial, que já abre na página dele. */
@Composable
internal fun MarketTool(hub: Hub, start: String = "") {
    rememberDrawer()
    val repo = hub.market; val modals = LocalModals.current
    val trail = remember(start) { mutableStateListOf<Stop>().apply { if (start == WALL) add(Stop.Wall) else if (start.isNotEmpty()) add(Stop.Page(start)) } }
    // Abre na aba em que a pessoa a deixou: quem só olha o panorama não passa pela lista toda vez.
    var shelf by rememberSaveable { mutableStateOf(runCatching { Shelf.valueOf(Drawer.text("cotacoes.aba")) }.getOrDefault(Shelf.MINE)) }
    /** O item de onde a pessoa saiu, para a volta cair nele. */
    var last by rememberSaveable { mutableStateOf("") }
    OnBack(trail.size > (if (start.isEmpty()) 0 else 1) && modals.stack.isEmpty()) { trail.removeAt(trail.lastIndex) }
    DisposableEffect(Unit) { onDispose { hub.scope.launch { repo.save(true) } } }
    val go: (Stop) -> Unit = { trail += it }
    key(trail.size) { when (val at = trail.lastOrNull()) {
        is Stop.Page -> AssetScreen(hub, at.key, go)
        is Stop.Race -> RaceScreen(hub, at.keys, go)
        is Stop.Past -> PastScreen(hub)
        is Stop.Future -> FutureScreen(hub)
        is Stop.Wall -> WallScreen(hub)
        is Stop.Find -> FindScreen(hub, at.words, { trail[trail.lastIndex] = Stop.Find(it) }) { go(Stop.Page(it)) }
        null -> Lists(hub, shelf, { shelf = it; last = ""; Drawer.put("cotacoes.aba", it.name) }, last) { last = (it as? Stop.Page)?.key ?: it::class.java.simpleName; go(it) }
    } }
}
/** O telão também pode ser um atalho. */
internal const val WALL = "wall"

// ---- As listas ----

@Composable
private fun Lists(hub: Hub, shelf: Shelf, onShelf: (Shelf) -> Unit, last: String, go: (Stop) -> Unit) {
    val repo = hub.market; val modals = LocalModals.current; val spots = remember { Spots() }
    val shelves = Shelf.entries.filter { repo.brazil || it != Shelf.BONDS && it != Shelf.FUNDS }
    ToolFrame(t("Cotações")) { Column(Modifier.fillMaxSize(), Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            LazyRow(Modifier.weight(1f).enterOn { spots[shelf.name] }, rememberLazyListState((shelves.indexOf(shelf) - 3).coerceAtLeast(0)), PaddingValues(horizontal = 2.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(shelves, key = { it.name }) { s -> Chip(t(s.title), s == shelf, if (s == Shelf.MINE) Ic.star else null, spots[s.name]) { onShelf(s) } }
            }
            Bud(Ic.search, t("Procurar")) { modals.type(t("Que ativo você procura?"), "", t("Exemplo: XRP, dólar, IPCA+ 2035")) { if (it.isNotBlank()) go(Stop.Find(it.trim())) } }
            Bud(if (repo.bells.isEmpty()) Ic.bellOff else Ic.bell, t("Avisos"), on = repo.bells.isNotEmpty()) { modals.open { close -> BellsSheet(hub, close) } }
            Bud(Ic.gear, t("Opções")) { modals.open { close -> OptionsSheet(hub, close) } }
        }
        Box(Modifier.fillMaxWidth().weight(1f)) { key(shelf) {
            when (shelf) {
                Shelf.VIEW -> Panorama(hub, last, go)
                Shelf.PLAY -> PlayShelf(repo.brazil && repo.money == "BRL", last, { modals.open { close -> ToolMenu(hub, MARKET + WALL, close, null) } }, go)
                else -> Quotes(hub, shelf, last, go)
            }
        } }
        Foot(repo, shelf)
    } }
}

/** A linha de baixo: o que não respondeu, e o lembrete de que isto é informação. */
@Composable
private fun Foot(repo: MarketRepo, shelf: Shelf) {
    val c = Fg.c
    val from = when (shelf) { Shelf.COINS -> listOf(Source.COINLORE); Shelf.MONEY -> listOf(Source.FRANKFURTER) + if (repo.money == "BRL") listOf(Source.BACEN) else emptyList(); Shelf.RATES -> listOf(Source.BACEN, Source.TREASURY); Shelf.BONDS -> listOf(Source.TESOURO); Shelf.FUNDS -> listOf(Source.CVM); Shelf.MINE -> repo.mine.mapNotNull(Assets::of).map { repo.source(it, repo.quotes[it.key]) }.distinct(); Shelf.VIEW -> listOf(Source.COINLORE, Source.FRANKFURTER) + if (repo.brazil) listOf(Source.BACEN) else emptyList(); Shelf.PLAY -> emptyList() }
    // Só quem esta aba usa: a falta do Tesouro não muda nada em quem olha as criptomoedas.
    val lost = from.filter { repo.lost[it] == true }
    val busy = repo.busy.isNotEmpty() || repo.funds.loading
    Row(Modifier.fillMaxWidth().height(18.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        if (busy) Busy(13.dp)
        val text = if (repo.funds.loading) t("Lendo o arquivo do mês da CVM, que tem uns 10 MB…") else if (lost.size > 1 && lost.size == from.size) t("Nenhuma fonte respondeu. Confira a internet da TV.") else if (lost.isNotEmpty()) t("Sem resposta de {0}. O que aparece é o último valor lido, com a hora dele.", lost.joinToString(", ") { it.title }) else t("Informação, e não recomendação de investimento.")
        Txt(text, Type.small, if (lost.isNotEmpty() && !repo.funds.loading) c.danger else c.muted, Modifier.weight(1f), lines = 1)
        if (from.isNotEmpty()) Txt((if (from == listOf(Source.COINLORE)) Source.COINLORE.terms else t("Fontes: {0}", from.joinToString(", ") { it.title })), Type.small, c.muted, lines = 1)
    }
}

/** Os ativos de uma aba, em grupos com nome. */
private fun groups(repo: MarketRepo, shelf: Shelf): List<Pair<String, List<Asset>>> = when (shelf) {
    Shelf.MINE -> listOf("" to repo.mine.mapNotNull(Assets::of))
    Shelf.COINS -> listOf("" to repo.top.ifEmpty { Assets.coins })
    Shelf.MONEY -> listOf(k("Ouro e metais") to Assets.metals, k("Moedas") to Assets.monies.filter { it.code != repo.money })
    Shelf.RATES -> { val (br, us) = Assets.rates.partition { Rates.of(it.code)?.from == com.fglauncher.app.market.Rate.From.BACEN }; val a = k("Brasil") to br; val b = k("Estados Unidos") to us; if (repo.brazil) listOf(a, b) else listOf(b, a) }
    Shelf.BONDS -> Bonds.Family.entries.map { f -> f.title to repo.bonds.filter { Bonds.sort(it.code)?.family == f }.sortedWith(compareBy({ Bonds.sort(it.code)?.coupon }, { Bonds.due(it.code) })) }.filter { it.second.isNotEmpty() }
    Shelf.FUNDS -> { val mine = repo.mine.mapNotNull(Assets::of).filter { it.kind == Kind.FUND }; listOf(k("Os que você segue") to mine, k("Os que têm mais gente") to repo.funds.all().filter { f -> mine.none { it.key == f.key } }.take(150)).filter { it.second.isNotEmpty() } }
    else -> emptyList()
}

/** Uma aba de ativos: a lista à esquerda e, à direita, o que está em foco visto de perto. */
@Composable
private fun Quotes(hub: Hub, shelf: Shelf, last: String, go: (Stop) -> Unit) {
    val repo = hub.market; val modals = LocalModals.current; val c = Fg.c
    val groups = groups(repo, shelf); val all = groups.flatMap { it.second }; val keys = all.map { it.key }
    val asked = if (shelf == Shelf.COINS) emptyList() else if (shelf == Shelf.FUNDS) groups.firstOrNull { it.first == k("Os que você segue") }?.second.orEmpty().map { it.key } else if (shelf == Shelf.BONDS) listOf("bond:") else keys
    if (shelf == Shelf.FUNDS) LaunchedEffect(Unit) { repo.funds.open() }
    LaunchedEffect(asked, repo.money) { repo.follow(asked, shelf == Shelf.COINS) { repo.lines(if (shelf == Shelf.COINS) repo.top.map { it.key } else keys) } }
    val here = keys.indexOf(last).coerceAtLeast(0); val start = rememberStart(shelf, all.isEmpty())
    var focus by remember { mutableStateOf(keys.getOrNull(here).orEmpty()) }; var seen by remember { mutableStateOf(focus) }
    // Quem passa correndo pela lista não pede o gráfico de cada um por onde passou.
    LaunchedEffect(focus) { delay(140); seen = focus }
    /** O ativo que a pessoa está levando para outro lugar da lista. */
    var moving by remember { mutableStateOf("") }
    OnBack(moving.isNotEmpty() && modals.stack.isEmpty()) { moving = "" }
    if (all.isEmpty()) { Box(Modifier.fillMaxSize(), Alignment.Center) {
        if (shelf == Shelf.MINE) Empty(Ic.star, t("Sua lista está vazia"), t("Procure um ativo ou abra uma das abas de cima, e aperte OK na estrela dele."), t("Voltar à lista de fábrica")) { repo.mine = MarketRepo.starter(repo.money) }
        else if (repo.lost.isNotEmpty() && repo.busy.isEmpty()) Empty(Ic.wifiOff, t("Sem resposta"), t("Confira a internet da TV e tente de novo."), t("Tentar de novo")) { repo.hurry(); hub.scope.launch { repo.refresh(asked) } }
        else Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) { Busy(); Txt(t("Buscando os preços…"), Type.text, c.muted) }
    }; return }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth > 700.dp
        Row(Modifier.fillMaxSize(), Arrangement.spacedBy(20.dp)) {
            Column(if (wide) Modifier.width(430.dp).fillMaxHeight() else Modifier.weight(1f).fillMaxHeight(), Arrangement.spacedBy(8.dp)) {
                if (shelf == Shelf.MINE && repo.holds.isNotEmpty()) Wallet(repo) { modals.open { close -> WalletSheet(hub, close) { close(); go(Stop.Page(it)) } } }
                val heads = groups.count { it.first.isNotEmpty() } > 1
                val at = if (!heads) here else { var n = 0; var found = 0; for ((_, l) in groups) { n++; val i = l.indexOfFirst { it.key == last }; if (i >= 0) { found = n + i; break }; n += l.size }; found }
                Pivot(0.38f) { LazyColumn(Modifier.weight(1f).fillMaxWidth().keepFocus(), rememberLazyListState((at - 3).coerceAtLeast(0)), PaddingValues(2.dp, 2.dp, 2.dp, 60.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    var n = 0
                    for ((title, list) in groups) {
                        if (heads) item(key = "titulo $title") { Txt(t(title), Type.heading, modifier = Modifier.padding(start = 6.dp, top = if (title == groups.first().first) 0.dp else 10.dp, bottom = 2.dp), lines = 1) }
                        val from = n; n += list.size
                        itemsIndexed(list, key = { _, a -> "$title ${a.key}" }) { i, a ->
                            AssetRow(repo, a, if (from + i == here) start else null, moving == a.key, { focus = a.key }, onKey = { by -> if (moving == a.key) { repo.move(a.key, by); true } else false }, onLong = { modals.open { close -> AssetMenu(hub, a, close, go, if (shelf == Shelf.MINE) ({ moving = a.key }) else null) } }) { if (moving.isNotEmpty()) moving = "" else go(Stop.Page(a.key)) }
                        }
                    }
                    if (shelf == Shelf.MINE) item(key = "mais") { MoreRow(t("Pôr mais um ativo"), t("Procure pelo nome ou pela sigla")) { modals.type(t("Que ativo você procura?"), "", t("Exemplo: XRP, dólar, IPCA+ 2035")) { if (it.isNotBlank()) go(Stop.Find(it.trim())) } } }
                } }
            }
            if (wide) Assets.of(seen.ifEmpty { keys.first() })?.let { a -> Peek(hub, a, Modifier.weight(1f).fillMaxHeight()) } ?: all.firstOrNull { it.key == seen }?.let { a -> Peek(hub, a, Modifier.weight(1f).fillMaxHeight()) }
        }
    }
}

/** Uma linha da lista: o símbolo, o nome, o traço do período e o preço. */
@Composable
internal fun AssetRow(repo: MarketRepo, a: Asset, requester: FocusRequester? = null, moving: Boolean = false, onFocus: () -> Unit = {}, onKey: (Int) -> Boolean = { false }, onLong: (() -> Unit)? = null, onClick: () -> Unit) {
    val touch = rememberTouch(); val c = Fg.c; val heat = touch.heat; val q = repo.quotes[a.key]; val stale = q != null && repo.stale(a, q)
    Row(Modifier.fillMaxWidth().height(54.dp).body(touch, 16.dp, if (moving) lerp(c.surface, c.accent, 0.30f) else c.glassLow, sink = 0.012f).steps(moving, onKey).tv(touch, 16.dp, fill = true, requester = requester, onFocus = onFocus, onLong = onLong, onClick = onClick).padding(horizontal = 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        if (moving) Icon(Ic.move, 24.dp, c.accent, heat = heat, hot = c.onAccent) else AssetMark(a, 34.dp)
        Column(Modifier.weight(1f)) {
            Txt(a.title, Type.label, lines = 1, slide = touch.rested, heat = heat, hot = c.onAccent)
            Txt(under(a, repo.grams), Type.small, c.muted, lines = 1, heat = heat, hot = c.onAccentSoft)
        }
        // O nome de um título é comprido, e a linha do mês dele é quase sempre a mesma subida: o lugar vale mais para o nome.
        if (a.kind != Kind.BOND) Spark(repo.sparks[a.key].orEmpty(), Modifier.size(if (a.kind == Kind.FUND && q == null) 0.dp else 70.dp, 28.dp), neutral = a.kind != Kind.COIN, heat = heat)
        // De um fundo que ninguém segue não se sabe a cota: o arquivo dela é grande, e só é lido para quem pede.
        if (a.kind != Kind.FUND || q != null) Column(Modifier.width(118.dp), horizontalAlignment = Alignment.End) {
            if (q == null) { Txt("–", Type.label, c.muted, lines = 1, heat = heat, hot = c.onAccentSoft); return@Column }
            Txt(Show.main(a, q, true), Type.label.copy(fontFeatureSettings = "tnum"), if (stale) c.muted else c.text, lines = 1, heat = heat, hot = c.onAccent)
            if (stale) Txt(Show.stamp(q, Fg.conf.clock24, Moment.now()), Type.small, c.danger, lines = 1, heat = heat, hot = c.onAccentSoft)
            else if (a.kind == Kind.RATE) Txt(Rates.of(a.code)?.let { if (it.monthly) Show.month(dayOf(q.at), true) else t(it.form.words) }.orEmpty(), Type.small, c.muted, lines = 1, heat = heat, hot = c.onAccentSoft)
            else if (a.kind == Kind.BOND) Txt(Show.money(q.price, "BRL", places = 2), Type.small, c.muted, lines = 1, heat = heat, hot = c.onAccentSoft)
            else Move(a, q, Type.small.copy(fontFeatureSettings = "tnum"), heat, c.onAccent)
        }
    }
}

/** A segunda linha do nome: a sigla, ou o que ajuda a saber do que se trata. */
internal fun under(a: Asset, grams: Boolean? = null): String = when (a.kind) {
    Kind.COIN -> a.symbol
    Kind.MONEY -> a.code
    Kind.METAL -> if (grams == null) a.symbol else a.symbol + " · " + if (grams) t("por grama") else t("por onça")
    Kind.RATE -> t(Rates.of(a.code)?.form?.words.orEmpty())
    Kind.BOND -> Bonds.due(a.code)?.let { t("Vence em {0}", Show.write(it, "ddMMyyyy")) }.orEmpty()
    // Há fundos de nomes quase iguais: o CNPJ é o que os distingue.
    Kind.FUND -> when (a.symbol) { "Ações" -> t("Fundo de ações"); "Multi" -> t("Fundo multimercado"); "Câmbio" -> t("Fundo cambial"); else -> t("Fundo de renda fixa") } + " · " + cnpj(a.code)
}

@Composable
private fun MoreRow(title: String, note: String, onClick: () -> Unit) {
    val touch = rememberTouch(); val c = Fg.c
    Row(Modifier.fillMaxWidth().height(54.dp).body(touch, 16.dp, c.glassLow, sink = 0.012f).tv(touch, 16.dp, fill = true, onClick = onClick).padding(horizontal = 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Box(Modifier.size(34.dp), Alignment.Center) { Icon(Ic.plus, 22.dp, c.accent, heat = touch.heat, hot = c.onAccent) }
        Column(Modifier.weight(1f)) { Txt(title, Type.label, lines = 1, heat = touch.heat, hot = c.onAccent); Txt(note, Type.small, c.muted, lines = 1, heat = touch.heat, hot = c.onAccentSoft) }
    }
}

/** O período que o gráfico ao lado da lista mostra. */
private fun peekSpan(repo: MarketRepo, a: Asset): Span = when (a.kind) { Kind.COIN -> Span.WEEK; Kind.MONEY, Kind.METAL -> Span.QUARTER; Kind.RATE -> repo.spans(a).let { if (Span.FIVE in it) Span.FIVE else Span.YEAR }; else -> Span.MONTH }

/** O ativo em foco, visto de perto sem sair da lista. */
@Composable
private fun Peek(hub: Hub, a: Asset, modifier: Modifier) {
    val repo = hub.market; val c = Fg.c; val q = repo.quotes[a.key]; val span = peekSpan(repo, a); val turn = repo.money
    var track by remember(a.key, turn) { mutableStateOf(repo.track(a.key, span)) }; var over by remember(a.key, turn) { mutableStateOf(false) }
    LaunchedEffect(a.key, turn) { if (a.kind == Kind.FUND && a.key !in repo.mine) { over = true; return@LaunchedEffect }; if (track == null) delay(180); track = repo.history(a, span); over = true }
    Column(modifier.padding(top = 2.dp), Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            AssetMark(a, 42.dp)
            Column(Modifier.weight(1f)) { Txt(a.title, Type.heading, lines = 1); Txt(under(a, repo.grams), Type.small, c.muted, lines = 1) }
            if (a.key in repo.mine) Icon(Ic.star, 16.dp, c.accent, true)
        }
        if (q != null) Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            // Um preço parado fica apagado e sem a variação: "em 24 horas" já não seria verdade.
            val stale = repo.stale(a, q); Txt(Show.main(a, q), Type.hero.copy(fontSize = Type.hero.fontSize * 0.86f), if (stale) c.muted else c.text, lines = 1)
            if (a.kind == Kind.RATE || !stale) Row(Modifier.padding(bottom = 7.dp), Arrangement.spacedBy(7.dp), Alignment.CenterVertically) { if (a.kind != Kind.RATE) Move(a, q, Type.label); Txt(since(a, q), Type.small, c.muted, lines = 1) }
        }
        Box(Modifier.fillMaxWidth().weight(1f), Alignment.Center) {
            val l = track?.upTo(q)
            if (l != null) PriceChart(a, l, span, Modifier.fillMaxSize()) else if (!over) Busy() else Txt(if (a.kind == Kind.FUND) t("Aperte OK para ler as cotas deste fundo no arquivo da CVM.") else t("Sem gráfico agora"), Type.text, c.muted, align = TextAlign.Center)
        }
        if (a.kind != Kind.RATE) track?.let { l -> Txt(t(span.title) + ": " + Show.move(l.upTo(q).change), Type.small, c.muted, lines = 1) }
        val facts = quick(repo, a, q, track, over)
        if (facts.isNotEmpty()) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) { facts.forEach { (name, value, move) -> Column(Modifier.weight(1f).body(rememberTouch(), 14.dp, c.glassLow).padding(horizontal = 12.dp, vertical = 8.dp)) { Txt(name, Type.small, c.muted, lines = 1); Txt(value, Type.label, if (move != null) Hue.ink(c, move) else c.text, lines = 1) } } }
        val note = if (a.kind == Kind.RATE) Rates.of(a.code)?.note else if (a.kind == Kind.BOND) Bonds.sort(a.code)?.family?.note else null
        if (note != null) Txt(t(note), Type.small, c.muted, lines = 3)
        Fresh(repo, a, q)
    }
}

/** O período a que a variação se refere. */
/** O período da variação ao lado do número principal. Num título público o número é a taxa, e o que variou foi o preço: quando um sobe, o outro cai. */
internal fun since(a: Asset, q: Quote): String = when (a.kind) { Kind.COIN -> t("em 24 horas"); Kind.RATE -> Rates.of(a.code)?.let { t(it.form.words) }.orEmpty(); Kind.BOND -> t("no preço, em um dia"); else -> t("no dia") }

/** Três números curtos embaixo do gráfico da lista. */
private fun quick(repo: MarketRepo, a: Asset, q: Quote?, track: Track?, over: Boolean): List<Triple<String, String, Double?>> {
    if (q == null) return emptyList()
    fun move(name: String, v: Double?) = v?.let { Triple(name, Show.move(it), it as Double?) }
    // Os números que saem do gráfico esperam por ele no lugar deles, para nada pular quando ele chega.
    fun later(name: String, v: Double?) = if (track == null && !over) Triple(name, "…", null) else move(name, v)
    val rate = if (q.usd > 0) q.price / q.usd else 1.0
    return when (a.kind) {
        // Quanto mudou na semana já está escrito embaixo do gráfico: aqui, só se ele não veio.
        Kind.COIN -> listOfNotNull(move(t("1 hora"), q.hour.takeIf { !repo.stale(a, q) }), if (track == null && over) move(t("7 dias"), q.week) else null, Show.large(q.cap * rate, q.unit).takeIf { q.cap > 0 }?.let { Triple(t("Valor de mercado"), it, null) }, Show.large(q.volume * rate, q.unit).takeIf { q.volume > 0 }?.let { Triple(t("Volume em 24 h"), it, null) }).take(3)
        Kind.MONEY, Kind.METAL -> {
            val l = track?.upTo(q)?.bars.orEmpty(); fun ago(n: Int) = Sums.since(l, n, Moment.today().stamp())
            listOfNotNull(later(t("7 dias"), ago(7)), later(t("30 dias"), ago(30)), if (a.kind == Kind.METAL) Triple(if (repo.grams) t("A onça") else t("O grama"), Show.money(if (repo.grams) q.price * MarketRepo.OUNCE else q.price / MarketRepo.OUNCE, q.unit, true), null) else null)
        }
        Kind.RATE -> listOfNotNull(q.before?.let { Triple(if (Rates.of(a.code)?.monthly == true) t("Mês anterior") else t("Antes"), Show.rate(a, it), null) }, if (q.since > 0) Triple(if (Rates.of(a.code)?.monthly == true) t("Mês") else t("Desde"), if (Rates.of(a.code)?.monthly == true) Show.month(dayOf(q.since), true) else Show.day(dayOf(q.since), true), null) else null)
        Kind.BOND -> listOfNotNull(Triple(t("Para comprar"), Show.money(q.price, "BRL", places = 2), null), if (q.sell > 0) Triple(t("Para vender"), Show.money(q.sell, "BRL", places = 2), null) else null)
        Kind.FUND -> listOfNotNull(if (q.cap > 0) Triple(t("Patrimônio"), Show.large(q.cap, "BRL"), null) else null, if (q.supply > 0) Triple(t("Cotistas"), Show.number(q.supply, 0), null) else null)
    }
}

/** De quando é o preço, de quanto em quanto tempo ele muda e quem o publica. É a linha que impede um número velho de se passar por novo. */
@Composable
internal fun Fresh(repo: MarketRepo, a: Asset, q: Quote?, modifier: Modifier = Modifier) {
    val c = Fg.c; if (q == null) { Txt(if (repo.lost[repo.source(a, null)] == true) t("Sem resposta de {0}.", repo.source(a, null).title) else " ", Type.small, c.danger, modifier, lines = 1); return }
    val stale = repo.stale(a, q); val at = Show.stamp(q, Fg.conf.clock24, Moment.now()); val from = repo.source(a, q).title
    val pace = when (a.kind) { Kind.COIN -> t("muda a cada 2 minutos"); Kind.MONEY -> if (q.day) t("uma taxa por dia") else t("até 5 boletins por dia útil"); Kind.METAL -> t("um preço por dia"); Kind.RATE -> if (Rates.of(a.code)?.monthly == true) t("um valor por mês") else t("um valor por dia"); Kind.BOND -> t("preço da manhã, um por dia útil"); Kind.FUND -> t("a cota sai uns 2 dias úteis depois") }
    val when_ = if (a.kind == Kind.RATE && Rates.of(a.code)?.monthly == true) Show.month(dayOf(q.at)) else if (q.day) t("Valor de {0}", at.replaceFirstChar { it.lowercase() }) else t("Preço das {0}", at)
    Row(modifier, Arrangement.spacedBy(7.dp), Alignment.CenterVertically) { Icon(if (stale) Ic.wifiOff else Ic.clock, 13.dp, if (stale) c.danger else c.muted); Txt(listOf(if (stale) t("Parado: {0}", when_.replaceFirstChar { it.lowercase() }) else when_, pace, from).joinToString(" · "), Type.small, if (stale) c.danger else c.muted, lines = 1) }
}

// ---- Os menus ----

/** Segurar OK num ativo: tudo o que se faz com ele sem abrir a página. */
@Composable
internal fun AssetMenu(hub: Hub, a: Asset, close: () -> Unit, go: (Stop) -> Unit, onMove: (() -> Unit)?) {
    val repo = hub.market; val modals = LocalModals.current; val on = a.key in repo.mine
    Sheet(a.title, under(a), width = 440.dp, lead(a)) { LazyColumn(Modifier.weight(1f, false), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        item { Line(t("Na minha lista"), glyph = Ic.star, on = on) { repo.toggle(a) } }
        if (on && onMove != null) item { Line(t("Mudar de lugar"), t("Setas para cima e para baixo; OK para soltar"), Ic.move) { close(); onMove() } }
        item { Line(t("Avisar do preço"), t("Quando ele passar do valor que você disser"), Ic.bell) { close(); modals.open { c2 -> BellSheet(hub, a, c2) } } }
        if (a.kind != Kind.RATE) item { Line(t("Quanto você tem"), t("Soma na sua carteira, que fica só nesta TV"), Ic.wallet) { close(); modals.open { c2 -> HoldSheet(hub, a, c2) } } }
        if (racer(a)) item { Line(t("Comparar com outro"), t("Os dois no mesmo gráfico, em por cento"), Ic.chart) { close(); go(Stop.Race(listOf(a.key))) } }
        item { Line(t("Pôr na tela inicial e nos atalhos"), t("O preço aparece no próprio cartão"), Ic.house) { close(); Assets.keep(a); modals.open { c2 -> ToolMenu(hub, MARKET + a.key, c2, null) } } }
    } }
}
private fun lead(@Suppress("UNUSED_PARAMETER") a: Asset) = Ic.chart

@Composable
private fun OptionsSheet(hub: Hub, close: () -> Unit) {
    rememberDrawer(); val repo = hub.market; val modals = LocalModals.current
    Sheet(t("Opções das Cotações"), glyph = Ic.gear, width = 520.dp) { LazyColumn(Modifier.weight(1f, false), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        item { Line(t("Moeda dos preços"), Assets.money(repo.money), Ic.coin, value = repo.money) { modals.pick(t("Moeda dos preços"), Assets.monies.map { it.code to Assets.money(it.code) }, repo.money, Assets.monies.associate { it.code to it.code }) { repo.money = it } } }
        item { Line(t("Ouro e metais"), t("O peso a que o preço se refere"), Ic.coin, value = if (repo.grams) t("por grama") else t("por onça")) { repo.grams = !repo.grams } }
        if (repo.holds.isNotEmpty()) item { Line(t("Esconder os valores da carteira"), t("Com visita na sala, no lugar deles aparecem bolinhas"), Ic.eyeOff, on = repo.veiled) { repo.veiled = !repo.veiled } }
        item { Line(t("Buscar tudo de novo"), t("Sem esperar a hora de cada fonte"), Ic.refresh) { repo.hurry(); close(); hub.toast(t("Buscando os preços…")) } }
        item { Line(t("Voltar à lista de fábrica"), t("Só a ordem e os ativos da Minha lista"), Ic.undo) { repo.mine = MarketRepo.starter(repo.money); close() } }
        item { Line(t("De onde vêm os preços"), t("As fontes e o atraso de cada uma"), Ic.info) { close(); modals.open { c2 -> AboutQuotes(repo, c2) } } }
    } }
}

@Composable
internal fun AboutQuotes(repo: MarketRepo, close: () -> Unit) = Sheet(t("De onde vêm os preços"), t("Só de fontes abertas, que permitem este uso e não pedem conta. A TV fala direto com elas: a sua lista, a sua carteira e os seus avisos não saem daqui."), glyph = Ic.info, width = 640.dp) {
    val c = Fg.c
    val rows = listOf(Source.COINLORE to t("Criptomoedas. Preço novo a cada 2 minutos."), Source.BACEN to t("Dólar e outras moedas, até 5 vezes por dia útil. Selic, CDI, inflação e o que os bancos esperam."), Source.FRANKFURTER to t("As outras moedas, o ouro e os metais, uma vez por dia, pelos bancos centrais."), Source.TESOURO to t("Os títulos do Tesouro Direto, com o preço da manhã do último dia útil."), Source.CVM to t("As cotas dos fundos, uns 2 dias úteis depois."), Source.TREASURY to t("Os juros dos Estados Unidos, uma vez por dia."), Source.FEAR to t("O índice de medo e ganância, uma vez por dia."))
    LazyColumn(Modifier.weight(1f, false).keepFocus(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        items(rows.filter { repo.brazil || it.first != Source.CVM && it.first != Source.TESOURO }, key = { it.first.name }) { (s, note) -> val modals = LocalModals.current; Line(s.title, note, Ic.globe, value = s.terms) { modals.open { c2 -> Sheet(s.title, note) { Row(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) { Qr(s.link, 120.dp); Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) { Txt(s.link.removePrefix("https://").trimEnd('/'), Type.label, lines = 2); Txt(t("Aponte o celular para abrir a página da fonte."), Type.small, c.muted) } }; Spacer(Modifier.height(8.dp)); Button(t("Entendi"), primary = true) { c2() } } } } }
    }
    Txt(t("Isto é informação, e não recomendação de comprar nem de vender. Quem opera precisa do preço na hora, na corretora dela."), Type.small, c.text, Modifier.padding(top = 6.dp, bottom = 6.dp))
    Button(t("Entendi"), primary = true) { close() }
}

// ---- A busca ----

@Composable
private fun FindScreen(hub: Hub, words: String, onWords: (String) -> Unit, open: (String) -> Unit) {
    val repo = hub.market; val modals = LocalModals.current; val c = Fg.c
    var found by remember(words) { mutableStateOf<List<Asset>?>(null) }; val start = rememberStart(found == null)
    LaunchedEffect(words) { repo.open(); found = repo.find(words) }
    val keys = found.orEmpty().map { it.key }
    LaunchedEffect(keys) { if (keys.isNotEmpty()) { val near = keys.filter { !it.startsWith("fund:") }.take(24); repo.refresh(near); repo.lines(near) } }
    ToolFrame(t("Procurar")) { Column(Modifier.fillMaxSize(), Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { Chip(words, true, Ic.search) { modals.type(t("Que ativo você procura?"), words, t("Exemplo: XRP, dólar, IPCA+ 2035")) { if (it.isNotBlank()) onWords(it.trim()) } }; if (found == null) Busy(18.dp) else Txt(t("OK abre; segure OK para pôr na sua lista"), Type.small, c.muted, lines = 1) }
        val l = found
        if (l != null && l.isEmpty()) Box(Modifier.fillMaxSize(), Alignment.Center) { Empty(Ic.search, t("Nada com esse nome"), t("Procure pela sigla, como BTC, ou por um pedaço do nome. Ações, fundos imobiliários e índices de bolsa não estão aqui: as bolsas não dão esses preços de graça."), t("Procurar de novo")) { modals.type(t("Que ativo você procura?"), words) { if (it.isNotBlank()) onWords(it.trim()) } } }
        else if (l != null) Pivot(0.36f) { LazyColumn(Modifier.fillMaxSize().keepFocus(), contentPadding = PaddingValues(2.dp, 2.dp, 2.dp, 40.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            itemsIndexed(l, key = { _, a -> a.key }) { i, a -> AssetRow(repo, a, if (i == 0) start else null, onLong = { val on = a.key in repo.mine; repo.toggle(a); hub.toast(if (on) t("{0} saiu da sua lista", a.title) else t("{0} está na sua lista", a.title)) }) { Assets.keep(a); open(a.key) } }
        } }
    } }
}
