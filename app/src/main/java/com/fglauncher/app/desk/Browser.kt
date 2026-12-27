package com.fglauncher.app.desk

import android.app.Activity
import android.view.KeyEvent
import android.webkit.WebView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.fglauncher.app.Hub
import com.fglauncher.app.core.t
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.kit.Busy
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Icon
import com.fglauncher.app.ui.kit.Palco
import com.fglauncher.app.ui.kit.Txt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** As abas da janela, criadas quando ela abre. */
fun tabsOf(hub: Hub, desk: Desk, w: Win): Tabs = w.own as? Tabs ?: Tabs(hub, desk, w, listOf("")).also { w.own = it; if (w.arg.isNotEmpty()) { it.go(w.arg); w.arg = "" } }

/** As abas moram na barra de título: sobra mais altura para a página. */
@Composable
fun BrowserHead(hub: Hub, w: Win) {
    val desk = LocalDesk.current; val tabs = remember(w) { tabsOf(hub, desk, w) }; val c = Fg.c
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val each = ((maxWidth - 84.dp) / tabs.list.size.coerceAtLeast(1)).coerceIn(38.dp, 210.dp)
        Row(Modifier.fillMaxHeight().padding(start = 6.dp), verticalAlignment = Alignment.Bottom) {
            tabs.list.forEachIndexed { i, tab ->
                key(tab) {
                    val over = rememberOver(); val on = i == tabs.at
                    Row(Modifier.width(each).height(31.dp).padding(end = 2.dp).background(if (on) c.surface else androidx.compose.ui.graphics.Color.Transparent, RoundedCornerShape(topStart = 11.dp, topEnd = 11.dp)).wash(over, 9.dp).mouse(over, tab.title, onMiddle = { tabs.close(i) }) { tabs.pick(i) }.padding(start = 9.dp, end = 3.dp), Arrangement.spacedBy(7.dp), Alignment.CenterVertically) {
                        if (tab.progress < 100) Busy(15.dp) else tab.icon?.let { Image(it.asImageBitmap(), null, Modifier.size(15.dp).clip(RoundedCornerShape(3.dp))) } ?: Icon(if (tab.blank) Ic.house else Ic.globe, 14.dp, if (on) c.accent else c.muted)
                        if (each > 70.dp) Txt(tab.title.ifEmpty { t("Nova aba") }, Type.small, if (on) c.text else c.muted, Modifier.weight(1f), lines = 1)
                        if (each > 60.dp && (on || over.inside)) Tap(Ic.x, t("Fechar a aba"), 20.dp) { tabs.close(i) }
                    }
                }
            }
            Box(Modifier.height(31.dp), Alignment.Center) { Tap(Ic.plus, t("Nova aba"), 26.dp) { tabs.add() } }
        }
    }
}

@Composable
fun Browser(hub: Hub, w: Win) {
    val desk = LocalDesk.current; val tabs = remember(w) { tabsOf(hub, desk, w) }; val c = Fg.c
    val tab = tabs.now
    val field = remember { FocusRequester() }
    var editing by remember { mutableStateOf(false) }
    var typed by remember { mutableStateOf("") }
    var finding by remember { mutableStateOf(false) }
    // Outro lugar pediu para abrir um endereço nesta janela.
    LaunchedEffect(w.arg) { if (w.arg.isNotEmpty()) { val a = w.arg; w.arg = ""; if (tabs.now.blank) tabs.go(a) else tabs.go(a, tabs.add()) } }
    LaunchedEffect(tab, tab.url) { if (!editing) typed = tab.url.trim() }

    fun zoom(by: Int) { w.zoom = if (by == 0) 100 else zoomStep(w.zoom, by) }
    fun back(): Boolean { val v = tabs.now.web ?: return false; if (tabs.now.error != null) { tabs.now.error = null; if (v.canGoBack()) v.goBack(); return true }; if (!v.canGoBack()) return false; v.goBack(); return true }
    DisposableEffect(w) {
        w.backwards = { if (finding) { finding = false; true } else back() }
        w.pinch = { f -> tabs.now.web?.zoomBy(f.coerceIn(0.5f, 2f)) != null }
        w.keys = keys@{ e ->
            if (e.isAltPressed && !e.isCtrlPressed) when (e.keyCode) { KeyEvent.KEYCODE_DPAD_LEFT -> { back(); return@keys true }; KeyEvent.KEYCODE_DPAD_RIGHT -> { tabs.now.web?.goForward(); return@keys true } }
            if (e.keyCode == KeyEvent.KEYCODE_F5) { tabs.now.web?.reload(); return@keys true }
            if (!e.isCtrlPressed || e.isAltPressed) return@keys false
            when (e.keyCode) {
                KeyEvent.KEYCODE_T -> { tabs.add(); runCatching { field.requestFocus() } }
                KeyEvent.KEYCODE_W -> tabs.close(tabs.at)
                KeyEvent.KEYCODE_L -> { typed = tabs.now.url.trim(); runCatching { field.requestFocus() } }
                KeyEvent.KEYCODE_R -> tabs.now.web?.reload()
                KeyEvent.KEYCODE_F -> finding = true
                KeyEvent.KEYCODE_TAB -> tabs.pick((tabs.at + if (e.isShiftPressed) tabs.list.size - 1 else 1) % tabs.list.size)
                KeyEvent.KEYCODE_PLUS, KeyEvent.KEYCODE_EQUALS, KeyEvent.KEYCODE_NUMPAD_ADD -> zoom(1)
                KeyEvent.KEYCODE_MINUS, KeyEvent.KEYCODE_NUMPAD_SUBTRACT -> zoom(-1)
                KeyEvent.KEYCODE_0, KeyEvent.KEYCODE_NUMPAD_0 -> zoom(0)
                else -> return@keys false
            }
            true
        }
        onDispose { w.keys = null; w.backwards = null; w.pinch = null }
    }

    Column(Modifier.fillMaxSize().background(c.surface)) {
        if (desk.cinema !== w) Row(Modifier.fillMaxWidth().height(42.dp).padding(horizontal = 7.dp), Arrangement.spacedBy(3.dp), Alignment.CenterVertically) {
            Tap(Ic.arrowLeft, t("Voltar"), enabled = tab.back) { back() }
            Tap(Ic.arrowRight, t("Avançar"), enabled = tab.next) { tab.web?.goForward() }
            if (tab.progress < 100) Tap(Ic.x, t("Parar")) { tab.web?.stopLoading(); tab.progress = 100 } else Tap(Ic.refresh, t("Recarregar"), enabled = !tab.blank) { tab.error = null; tab.web?.reload() ?: tabs.go(tab.url) }
            val saved = Fg.conf.desk.sites.any { it.url == tab.url }
            Input(typed, { typed = it }, Modifier.weight(1f).padding(horizontal = 5.dp).drawBehind { if (tab.progress < 100) drawRect(c.accent, Offset(14.dp.toPx(), size.height - 2.dp.toPx()), Size((size.width - 28.dp.toPx()) * tab.progress / 100f, 2.dp.toPx())) }, t("Endereço ou assunto"), if (tab.url.startsWith("https")) Ic.lock else Ic.search, field, url = true, onFocus = { editing = it; if (!it) typed = tab.url.trim() }, end = {
                if (!tab.blank) Tap(Ic.star, if (saved) t("Tirar dos favoritos") else t("Guardar nos favoritos"), 24.dp, on = saved) { desk.edit { d -> d.copy(sites = if (saved) d.sites.filter { it.url != tab.url } else d.sites + Site(tab.title.ifEmpty { hostOf(tab.url) }.take(60), tab.url)) } }
            }) { editing = false; tabs.go(typed); runCatching { w.focus.requestFocus() } }
            if (w.zoom != 100) Word("${w.zoom}%") { zoom(0) }
            val busy = desk.downloads.list.count { it.busy }
            if (desk.downloads.list.isNotEmpty()) Tap(Ic.download, t("Downloads"), on = busy > 0) { desk.popup = Popup(w.side(w.w - 330, 340f), w.y + 80) { close -> LoadsPanel(hub, close) } }
            Tap(Ic.dotsV, t("Mais")) { desk.popup = Popup(w.side(w.w - 290, 290f), w.y + 80) { close -> BrowserMenu(hub, desk, w, tabs, close) { finding = true } } }
        }
        if (finding) FindBar(tab) { finding = false; tab.web?.clearMatches(); tab.found = null }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                tab.custom != null -> key(tab.custom) { AndroidView({ tab.custom!!.also { v -> (v.parent as? android.view.ViewGroup)?.removeView(v) } }, Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black)) }
                tab.blank -> StartPage(hub, tabs)
                tab.error != null -> Box(Modifier.fillMaxSize().padding(20.dp), Alignment.Center) { Hollow(Ic.wifiOff, t("A página não abriu"), tab.error.orEmpty()) { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Word(t("Tentar de novo"), Ic.refresh, primary = true) { val u = tab.url; tab.error = null; tab.web?.loadUrl(u) }; Word(t("Página inicial"), Ic.house) { tabs.add() } } } }
                else -> Page(tabs, tab, w)
            }
        }
    }
}

/** A página em si. Dormindo, ela mostra um respiro e acorda. */
@Composable
private fun Page(tabs: Tabs, tab: Tab, w: Win) {
    val activity = LocalContext.current as Activity
    val part = remember { (activity.window.decorView.findViewWithTag<android.view.View>(Palco.TAG) as? Palco)?.width1?.takeIf { it > 0 }?.let { it / activity.resources.displayMetrics.widthPixels.toFloat() } ?: 1f }
    BoxWithConstraints(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.White)) {
        val css = (maxWidth.value * 100 / w.zoom).roundToInt()
        // Durante o ajuste do tamanho a largura muda várias vezes; a página só é refeita quando ela para.
        LaunchedEffect(css, tab) { delay(if (tab.web == null) 0 else 120); tabs.width(css) }
        if (!w.small || tab.web != null) {
            val page: WebView = remember(tab, tab.web) { tabs.width(css); tabs.wake(tab, activity) }
            AndroidView({ WebBox(it, part) }, Modifier.fillMaxSize(), onRelease = { it.page = null }) { box -> box.page = page }
        }
    }
}

/** Só aparece nas TVs em que o motor de internet ficou para trás. */
@Composable
fun EngineNote(hub: Hub, modifier: Modifier = Modifier) {
    val desk = LocalDesk.current; val old by produceState(Engine.behind) { value = withContext(Dispatchers.Default) { Engine.old(hub.app) } }
    if (old) Row(modifier.fillMaxWidth().background(Fg.c.raised, RoundedCornerShape(12.dp)).padding(start = 14.dp, end = 8.dp, top = 7.dp, bottom = 7.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Icon(Ic.info, 18.dp, Fg.c.accent)
        Txt(t("O navegador desta TV está desatualizado, e alguns sites não abrem. A atualização é gratuita, na loja da TV."), Type.small, modifier = Modifier.weight(1f), lines = 2)
        Word(t("Atualizar"), Ic.download) { desk.away = true; if (!Engine.update(hub)) { desk.away = false; hub.toast(t("Esta TV não tem a loja para atualizar")) } }
    }
}

/** A página de uma aba nova: busca e os lugares de sempre. */
@Composable
private fun StartPage(hub: Hub, tabs: Tabs) {
    val conf = Fg.conf.desk; val c = Fg.c; val desk = LocalDesk.current
    var ask by remember { mutableStateOf("") }
    val scroll = rememberScrollState()
    Column(Modifier.fillMaxSize().thumb(scroll).verticalScroll(scroll).padding(horizontal = 36.dp, vertical = 30.dp), Arrangement.spacedBy(20.dp), Alignment.CenterHorizontally) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Ic.bean, 34.dp, c.accent, true); Txt(t("O que você procura?"), Type.title, lines = 1) }
        Input(ask, { ask = it }, Modifier.widthIn(max = 560.dp).fillMaxWidth().height(44.dp), t("Endereço ou assunto"), Ic.search, style = Type.label, url = true) { tabs.go(ask) }
        EngineNote(hub)
        val sites = conf.sites.map { Link(it.name, hostOf(it.url), it.url, Ic.globe) }
        // Um grupo por quadro: numa TV lenta, a janela aparece na hora e os atalhos chegam em seguida.
        var most by remember { mutableIntStateOf(0) }; LaunchedEffect(Unit) { repeat(Links.groups.size + 1) { withFrameNanos { }; most++ } }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val cols = (maxWidth / 132.dp).toInt().coerceIn(2, 8)
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                (listOf(t("Favoritos") to sites) + Links.groups.map { t(it.title) to it.links }).filter { it.second.isNotEmpty() }.take(most).forEach { (title, links) ->
                    Caption(title)
                    links.chunked(cols).forEach { line -> Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) { line.forEach { l -> SiteTile(l, Modifier.weight(1f), { x, y -> desk.popup = Popup(x, y) { close -> SiteMenu(desk, l, close) } }) { if (l.outside) Outside.open(hub, desk, l.url) else tabs.go(l.url) } }; repeat(cols - line.size) { Spacer(Modifier.weight(1f)) } } }
                }
            }
        }
    }
}

@Composable
private fun SiteTile(l: Link, modifier: Modifier, onRight: (Float, Float) -> Unit, onClick: () -> Unit) {
    val over = rememberOver()
    Column(modifier.height(84.dp).wash(over, 14.dp).mouse(over, t(l.name), onRight = onRight, onClick = onClick).padding(8.dp), Arrangement.spacedBy(7.dp), Alignment.CenterHorizontally) {
        if (l.glyph === Ic.globe) Letter(hostOf(l.url), 38.dp) else Badge(l.glyph, androidx.compose.ui.graphics.Color.hsl(((l.url.hashCode() % 360) + 360) % 360f, 0.34f, 0.42f), 38.dp)
        Txt(t(l.name), Type.small, lines = 1)
    }
}

@Composable
private fun SiteMenu(desk: Desk, l: Link, close: () -> Unit) = Panel(Modifier.width(240.dp)) {
    val id = "web:${l.url}"; val on = desk.pinned(id)
    Item(if (on) t("Tirar da barra") else t("Manter na barra"), Ic.bookmark, on = on) { close(); desk.pin(id, !on) }
    Item(t("Pôr na área de trabalho"), Ic.frame) { close(); desk.floor.put(id) }
    if (desk.conf.sites.any { it.url == l.url }) Item(t("Tirar dos favoritos"), Ic.trash, danger = true) { close(); desk.edit { d -> d.copy(sites = d.sites.filter { it.url != l.url }) } }
}

@Composable
private fun FindBar(tab: Tab, close: () -> Unit) {
    var text by remember { mutableStateOf("") }
    val field = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { field.requestFocus() } }
    LaunchedEffect(tab) { snapshotFlow { text }.collect { delay(160); tab.web?.findAllAsync(it) } }
    Row(Modifier.fillMaxWidth().height(40.dp).padding(horizontal = 10.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        Input(text, { text = it }, Modifier.width(280.dp), t("Procurar na página"), Ic.search, field) { tab.web?.findNext(true) }
        tab.found?.let { (i, n) -> if (text.isNotEmpty()) Txt(if (n == 0) t("Nada encontrado") else "${i + 1} / $n", Type.small, Fg.c.muted, lines = 1) }
        Tap(Ic.up, t("Anterior")) { tab.web?.findNext(false) }; Tap(Ic.down, t("Seguinte")) { tab.web?.findNext(true) }
        Spacer(Modifier.weight(1f)); Tap(Ic.x, t("Fechar")) { close() }
    }
}

@Composable
private fun BrowserMenu(hub: Hub, desk: Desk, w: Win, tabs: Tabs, close: () -> Unit, find: () -> Unit) = Panel(Modifier.width(290.dp)) {
    val tab = tabs.now
    Item(t("Nova aba"), Ic.plus, hint = "Ctrl+T") { close(); tabs.add() }
    Item(t("Nova janela"), Ic.frame) { close(); desk.open("browser", fresh = true) }
    Zoomer(w)
    Rule()
    Item(t("Procurar na página"), Ic.search, hint = "Ctrl+F", enabled = tab.web != null) { close(); find() }
    Item(t("Tela cheia, sem barras"), Ic.monitorPlay, hint = "F11") { close(); desk.toggleCinema(w) }
    Item(t("Copiar o endereço"), Ic.copy, enabled = !tab.blank) { close(); copy(hub, tab.url) }
    Item(t("Pôr na área de trabalho"), Ic.layout, enabled = !tab.blank) { close(); desk.floor.put("web:${tab.url}", tab.title.take(40)) }
    Rule()
    Item(t("Downloads"), Ic.download) { close(); desk.open("files", desk.downloads.folder().path) }
    Item(t("Ajustes do navegador"), Ic.sliders) { close(); desk.open("prefs", "browser") }
}

fun copy(hub: Hub, text: String) { hub.app.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText("", text)); hub.toast(t("Copiado")) }

/** Os downloads desta vez, do mais novo ao mais antigo. */
@Composable
private fun LoadsPanel(hub: Hub, close: () -> Unit) = Panel(Modifier.width(340.dp)) {
    val desk = LocalDesk.current
    Caption(t("Downloads"))
    desk.downloads.list.take(8).forEach { l ->
        Item(l.name, Ic.file, l.error ?: if (l.file != null) t("Pronto") else if (l.part >= 0) "${(l.part * 100).roundToInt()}%" else t("Baixando"), end = { if (l.busy) Tap(Ic.x, t("Cancelar"), 24.dp) { desk.downloads.cancel(l) } }) { l.file?.let { f -> close(); openFile(hub, desk, f) } }
    }
    Rule()
    Item(t("Abrir a pasta"), Ic.folder) { close(); desk.open("files", desk.downloads.folder().path) }
}
