package com.fglauncher.app.ui.tools

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.fglauncher.app.Hub
import com.fglauncher.app.core.t
import com.fglauncher.app.football.Moment
import com.fglauncher.app.market.Asset
import com.fglauncher.app.market.Assets
import com.fglauncher.app.market.Kind
import com.fglauncher.app.market.MarketRepo
import com.fglauncher.app.market.Show
import com.fglauncher.app.market.Track
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.tools.Drawer
import com.fglauncher.app.ui.kit.Empty
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Txt
import kotlinx.coroutines.delay

/**
 * O telão: a lista da pessoa em letras que se leem do outro lado da sala. Fica na tela sem que ela apague, e por isso nada para no mesmo
 * lugar: a cada minuto tudo anda uns pontos, para não marcar uma tela OLED.
 */
@Composable
internal fun WallScreen(hub: Hub) {
    val repo = hub.market; val c = Fg.c; rememberDrawer(); KeepOn()
    val all = repo.mine.mapNotNull(Assets::of); var single by remember { mutableStateOf(Drawer.text("cotacoes.telao") == "1") }
    val per = if (single) 1 else 8; val pages = ((all.size + per - 1) / per).coerceAtLeast(1); var page by remember { mutableIntStateOf(0) }; var turned by remember { mutableIntStateOf(0) }
    LaunchedEffect(all.map { it.key }, repo.money) { repo.follow(all.map { it.key }, true) { repo.lines(all.map { it.key }) } }
    LaunchedEffect(pages, single, turned) { while (pages > 1) { delay(if (single) 14_000 else 18_000); page = (page + 1) % pages } }
    var hint by remember { mutableStateOf(true) }; LaunchedEffect(Unit) { delay(9_000); hint = false }
    var shift by remember { mutableIntStateOf(0) }; LaunchedEffect(Unit) { while (true) { delay(60_000); shift = (shift + 1) % 8 } }
    val start = rememberStart(); val at = page.coerceIn(0, pages - 1)
    Box(Modifier.fillMaxSize().focusRequester(start).onPreviewKeyEvent { e ->
        val ok = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter; val by = if (e.key == Key.DirectionLeft) -1 else if (e.key == Key.DirectionRight) 1 else 0; if (!ok && by == 0) return@onPreviewKeyEvent false
        if (e.type == KeyEventType.KeyDown) { if (ok) { single = !single; Drawer.put("cotacoes.telao", if (single) "1" else ""); page = if (single) (at * 8).coerceAtMost((all.size - 1).coerceAtLeast(0)) else at / 8 } else page = (page + by + pages) % pages; turned++ }; true
    }.focusable()) {
        Column(Modifier.fillMaxSize().offset((listOf(0, 3, 6, 6, 6, 3, 0, 0)[shift]).dp, (listOf(0, 0, 0, 3, 6, 6, 6, 3)[shift]).dp).padding(start = 40.dp, end = 46.dp, top = 24.dp, bottom = 24.dp), Arrangement.spacedBy(14.dp)) {
            Row(Modifier.fillMaxWidth().height(40.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                Txt(t("Cotações"), Type.title, c.muted, lines = 1); if (pages > 1) Txt("${at + 1}/$pages", Type.label, c.muted, lines = 1)
                Txt(if (hint) t("OK mostra um por vez; as setas trocam a página") else repo.quotes.values.maxOfOrNull { if (it.day) 0L else it.at }?.takeIf { it > 0 }?.let { t("Preço mais novo: {0}", Show.hour(it, Fg.conf.clock24)) }.orEmpty(), Type.small, c.muted, Modifier.weight(1f), lines = 1, align = TextAlign.Center)
                WallClock()
            }
            if (all.isEmpty()) Box(Modifier.fillMaxWidth().weight(1f), Alignment.Center) { Empty(Ic.star, t("Sua lista está vazia"), t("Ponha ativos na Minha lista, e eles aparecem aqui.")) }
            else if (single) Box(Modifier.fillMaxWidth().weight(1f)) { key(at) { WallOne(repo, all[at.coerceIn(all.indices)]) } }
            else { val list = all.drop(at * 8).take(8); val cols = if (list.size <= 2) list.size else if (list.size <= 4) 2 else if (list.size <= 6) 3 else 4
                val long = list.maxOfOrNull { priceOf(repo, it).length } ?: 1 // Todos do tamanho que cabe no maior: os preços ficam na mesma linha.
                Column(Modifier.fillMaxWidth().weight(1f), Arrangement.spacedBy(12.dp)) { list.chunked(cols).forEach { row -> Row(Modifier.fillMaxWidth().weight(1f), Arrangement.spacedBy(12.dp)) { row.forEach { WallCard(repo, it, Modifier.weight(1f).fillMaxHeight(), cols, long) }; repeat(cols - row.size) { Spacer(Modifier.weight(1f)) } } } }
            }
            Tape(repo)
        }
    }
}

private fun priceOf(repo: MarketRepo, a: Asset) = repo.quotes[a.key]?.let { Show.main(a, it, true) } ?: "–"
@Composable
private fun WallCard(repo: MarketRepo, a: Asset, modifier: Modifier, cols: Int, long: Int) {
    val c = Fg.c; val q = repo.quotes[a.key]; val stale = q != null && repo.stale(a, q)
    Column(modifier.drawBehind { drawRoundRect(c.glassLow, cornerRadius = CornerRadius(20.dp.toPx())) }.padding(horizontal = 16.dp, vertical = 14.dp), Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) { AssetMark(a, 28.dp); Txt(a.title, Type.label, c.muted, Modifier.weight(1f), lines = 1) }
        val text = priceOf(repo, a); val k = (if (cols >= 4) 8.6f else if (cols == 3) 12.2f else 19f) / long
        Txt(text, Type.hero.copy(fontSize = Type.hero.fontSize * k.coerceIn(0.5f, if (cols <= 2) 1.5f else if (cols == 3) 1.2f else 1f), fontFeatureSettings = "tnum"), if (stale) c.muted else c.text, lines = 1)
        if (q != null) if (stale) Txt(Show.stamp(q, Fg.conf.clock24, Moment.now()), Type.label, c.danger, lines = 1) else if (a.kind == Kind.RATE) Txt(since(a, q), Type.label, c.muted, lines = 1) else Move(a, q, Type.heading.copy(fontFeatureSettings = "tnum"))
        Spark(repo.sparks[a.key].orEmpty(), Modifier.fillMaxWidth().weight(1f), a.kind != Kind.COIN, wash = true)
    }
}

/** Um ativo ocupando a tela, com o gráfico atrás do preço. */
@Composable
private fun WallOne(repo: MarketRepo, a: Asset) {
    val c = Fg.c; val q = repo.quotes[a.key]; val span = when (a.kind) { Kind.COIN -> com.fglauncher.app.market.Span.DAY; Kind.RATE -> repo.spans(a).let { if (com.fglauncher.app.market.Span.FIVE in it) com.fglauncher.app.market.Span.FIVE else it.last() }; Kind.BOND, Kind.FUND -> com.fglauncher.app.market.Span.MONTH; else -> com.fglauncher.app.market.Span.QUARTER }
    var track by remember(a.key) { mutableStateOf<Track?>(repo.track(a.key, span)) }; LaunchedEffect(a.key) { track = repo.history(a, span) ?: track }
    Column(Modifier.fillMaxSize(), Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(20.dp), Alignment.CenterVertically) {
            AssetMark(a, 72.dp)
            Column(Modifier.weight(1f)) { Txt(a.title, Type.title, c.muted, lines = 1); Txt(q?.let { Show.main(a, it) } ?: "–", Type.hero.copy(fontSize = Type.hero.fontSize * 1.9f, lineHeight = Type.hero.lineHeight * 1.8f, fontFeatureSettings = "tnum"), if (q != null && repo.stale(a, q)) c.muted else c.text, lines = 1) }
            if (q != null && (a.kind == Kind.RATE || !repo.stale(a, q))) Column(Modifier.width(200.dp), horizontalAlignment = Alignment.End) { if (a.kind != Kind.RATE) Move(a, q, Type.title.copy(fontFeatureSettings = "tnum")); Txt(since(a, q), Type.label, c.muted, lines = 1) }
        }
        Fresh(repo, a, q)
        Box(Modifier.fillMaxWidth().weight(1f)) { track?.upTo(q)?.let { PriceChart(a, it, span, Modifier.fillMaxSize()) } }
    }
}

/** A fita de baixo: as maiores criptomoedas passando devagar. Só anda a camada, sem redesenhar nada; com as animações reduzidas, troca de grupo em vez de andar. */
@Composable
private fun Tape(repo: MarketRepo) {
    val c = Fg.c; val list = repo.top.filter { it.symbol.uppercase() !in Assets.steady }.take(18); if (list.isEmpty()) { Spacer(Modifier.height(24.dp)); return }
    var from by remember { mutableIntStateOf(0) }; LaunchedEffect(Unit) { while (true) { delay(8_000); from += 5 } }
    Row(Modifier.fillMaxWidth().height(24.dp).clipToBounds(), Arrangement.SpaceBetween, Alignment.CenterVertically) { for (i in 0 until 5) { val a = list[(from + i) % list.size]; val q = repo.quotes[a.key]; Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) { Txt(a.symbol, Type.small, c.muted, lines = 1); if (q != null) { val stale = repo.stale(a, q); Txt(Show.main(a, q, true), Type.small.copy(fontFeatureSettings = "tnum"), if (stale) c.muted else c.text, lines = 1); if (stale) Txt(Show.stamp(q, Fg.conf.clock24, Moment.now()), Type.small, c.danger, lines = 1) else Move(a, q, Type.small.copy(fontFeatureSettings = "tnum")) } } } }
}
