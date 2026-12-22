package com.fglauncher.app.desk

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.fglauncher.app.Hub
import com.fglauncher.app.core.t
import com.fglauncher.app.games.GameBook
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.games.FlightGame
import com.fglauncher.app.ui.games.FloorGame
import com.fglauncher.app.ui.games.TwentyGame
import com.fglauncher.app.ui.kit.HaloHost
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.LocalHover
import com.fglauncher.app.ui.kit.Txt
import com.fglauncher.app.ui.tools.CalendarTool
import com.fglauncher.app.ui.tools.Calculator
import com.fglauncher.app.ui.tools.Converter
import com.fglauncher.app.ui.tools.DrawTool
import com.fglauncher.app.ui.tools.LocalEmbedded
import com.fglauncher.app.ui.tools.LocalShrink
import com.fglauncher.app.ui.tools.Scoreboard
import com.fglauncher.app.ui.tools.SoundsTool
import com.fglauncher.app.ui.tools.TimerTool
import kotlin.math.min

/** O que vai dentro de cada janela. */
@Composable
fun WindowContent(w: Win) {
    val hub = Hub.get(LocalContext.current)
    when (w.app) {
        "browser" -> Browser(hub, w)
        "study" -> Study(hub)
        "write" -> Writer(hub, w)
        "files" -> DeskFiles(hub, w)
        "photo" -> PhotoView(hub, w)
        "pdf" -> PdfView(hub, w)
        "music" -> MusicView(hub, w)
        "devices" -> DevicesView(hub)
        "prefs" -> DeskPrefs(hub, w)
        "help" -> HelpView()
        else -> ToolHost(hub, w)
    }
}

/** O que mora na barra de título no lugar do nome, ou nulo para o nome. */
@Composable
fun headOf(w: Win): (@Composable () -> Unit)? { val hub = Hub.get(LocalContext.current); return if (w.app == "browser") ({ BrowserHead(hub, w) }) else null }

/** As janelas em que as setas são do jogo, e não do ponteiro. */
val PLAYED = setOf("2048", "tucano", "ladrilhos")

/**
 * As ferramentas e os jogos que o launcher já tem, sem segunda versão: a janela os encolhe por igual até caberem. Os que
 * foram desenhados para a tela toda da TV continuam com as mesmas proporções.
 */
@Composable
private fun ToolHost(hub: Hub, w: Win) = BoxWithConstraints(Modifier.fillMaxSize().background(Fg.c.base)) {
    val (dw, dh) = when (w.app) { "tucano" -> 960f to 540f; "ladrilhos" -> 904f to 470f; "calendar" -> 904f to 470f; "calc" -> 860f to 440f; else -> 904f to 458f }
    val d = LocalDensity.current
    val k = min(maxWidth.value / dw, maxHeight.value / dh).coerceIn(0.35f, 1.7f)
    CompositionLocalProvider(LocalDensity provides Density(d.density * k, d.fontScale), LocalEmbedded provides true, LocalShrink provides k, LocalHover provides true) {
        // Cada janela tem o seu realce: ele não pode passar por cima das outras.
        HaloHost(Modifier.fillMaxSize()) {
            when (w.app) {
                "calc" -> Calculator()
                "timer" -> TimerTool(hub)
                "convert" -> Converter(hub)
                "calendar" -> CalendarTool()
                "score" -> Scoreboard(hub)
                "draw" -> DrawTool(hub)
                "sounds" -> SoundsTool(hub)
                "2048" -> TwentyGame()
                "tucano" -> FlightGame()
                "ladrilhos" -> FloorGame()
            }
        }
    }
    @Suppress("UNUSED_EXPRESSION") GameBook
}

/** Os serviços da internet para escrever, calcular e estudar, e os endereços que a pessoa guardou. */
@Composable
private fun Study(hub: Hub) {
    val desk = LocalDesk.current; val c = Fg.c; val conf = Fg.conf.desk
    var adding by remember { mutableStateOf(false) }
    val state = rememberLazyGridState()
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Txt(t("Tudo gratuito. Os que pedem conta avisam."), Type.text, c.muted, Modifier.weight(1f), lines = 1)
            Word(t("Escrever sem internet"), Ic.pencil, primary = true) { desk.open("write") }
            Word(t("Novo endereço"), Ic.plus) { adding = !adding }
        }
        EngineNote(hub, Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp))
        if (adding) AddSite(desk) { adding = false }
        LazyVerticalGrid(GridCells.Adaptive(220.dp), Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp).thumb(state), state, verticalArrangement = Arrangement.spacedBy(6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (conf.sites.isNotEmpty()) { item(span = { GridItemSpan(maxLineSpan) }) { Caption(t("Seus endereços")) }; items(conf.sites, key = { "s" + it.url }) { s -> LinkCard(hub, desk, Link(s.name, hostOf(s.url), s.url, Ic.globe), true) } }
            Links.groups.forEach { g ->
                item(key = g.title, span = { GridItemSpan(maxLineSpan) }) { Caption(t(g.title)) }
                items(g.links, key = { it.url }) { l -> LinkCard(hub, desk, l, false) }
            }
            item(span = { GridItemSpan(maxLineSpan) }) { Spacer(Modifier.height(12.dp)) }
        }
    }
}

@Composable
private fun LinkCard(hub: Hub, desk: Desk, l: Link, own: Boolean) {
    val over = rememberOver(); val c = Fg.c; val id = "web:" + l.url
    Row(Modifier.fillMaxWidth().height(62.dp).background(c.raised.copy(alpha = 0.45f), RoundedCornerShape(14.dp)).wash(over, 14.dp).mouse(over, t(l.name), onRight = { x, y -> desk.popup = Popup(x, y) { close -> LinkMenu(desk, id, l, own, close) } }) { desk.launch(id) }.padding(horizontal = 11.dp), Arrangement.spacedBy(11.dp), Alignment.CenterVertically) {
        Face(hub, id, 38.dp)
        Column(Modifier.weight(1f)) { Txt(t(l.name), Type.label, lines = 1); Txt(if (l.account) t("{0}. Pede conta", t(l.note)) else t(l.note), Type.small, c.muted, lines = 2) }
    }
}

@Composable
private fun LinkMenu(desk: Desk, id: String, l: Link, own: Boolean, close: () -> Unit) = Panel(Modifier.width(262.dp)) {
    Item(t("Abrir"), Ic.openOut) { close(); desk.launch(id) }
    Item(t("Pôr na área de trabalho"), Ic.layout) { close(); desk.floor.put(id, t(l.name)) }
    val on = desk.pinned(id); Item(if (on) t("Tirar da barra") else t("Manter na barra"), Ic.bookmark, on = on) { close(); desk.pin(id, !on) }
    if (own) Item(t("Apagar"), Ic.trash, danger = true) { close(); desk.edit { d -> d.copy(sites = d.sites.filter { it.url != l.url }) } }
}

/** Guarda um endereço da pessoa. */
@Composable
fun AddSite(desk: Desk, done: () -> Unit) {
    var name by remember { mutableStateOf("") }; var url by remember { mutableStateOf("") }
    val full = Links.resolve(url, "duckduckgo").takeIf { url.isNotBlank() && !it.startsWith("https://duckduckgo.com/?q=") }
    fun save() { val u = full ?: return; desk.edit { d -> d.copy(sites = d.sites.filter { it.url != u } + Site(name.trim().ifEmpty { hostOf(u) }.take(60), u)) }; done() }
    Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, bottom = 10.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Input(name, { name = it }, Modifier.width(190.dp), t("Nome"), style = Type.text) { save() }
        Input(url, { url = it }, Modifier.weight(1f), t("Endereço, por exemplo ifto.edu.br"), Ic.globe, style = Type.text, url = true) { save() }
        Word(t("Guardar"), Ic.check, primary = true, enabled = full != null) { save() }
    }
}

/** O seletor de arquivos que uma página ou um widget pediu, por cima de tudo. */
@Composable
fun Chooser(hub: Hub, desk: Desk, ask: Choosing) {
    fun done(l: List<java.io.File>) { if (desk.choosing === ask) desk.choosing = null; ask.done(l) }
    val pick = remember(ask) { Choosing(ask.many, ask.types) { done(it) } }
    val w = remember(ask) { Win(-1, "files", "", Area(0f, 0f, 760f, 470f)) }
    Box(Modifier.fillMaxSize().background(Fg.c.deep.copy(alpha = 0.55f)).catchAll(), Alignment.Center) {
        Panel(Modifier.width(780.dp).height(500.dp), corner = 20.dp, pad = 0.dp) {
            Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) { Txt(if (ask.many) t("Escolha os arquivos") else t("Escolha um arquivo"), Type.heading, lines = 1); Tap(Ic.x, t("Cancelar")) { done(emptyList()) } }
            Box(Modifier.weight(1f)) { CompositionLocalProvider(LocalWin provides w) { DeskFiles(hub, w, pick) } }
        }
    }
}
