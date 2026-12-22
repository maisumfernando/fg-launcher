package com.fglauncher.app.desk

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.fglauncher.app.Hub
import com.fglauncher.app.Place
import com.fglauncher.app.core.k
import com.fglauncher.app.core.t
import com.fglauncher.app.system.Actions
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.kit.Glyph
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Icon
import com.fglauncher.app.ui.kit.Meter
import com.fglauncher.app.ui.kit.Txt
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private class Section(val id: String, val title: String, val glyph: Glyph)

private val SECTIONS = listOf(
    Section("wall", k("Papel de parede"), Ic.image),
    Section("floor", k("Ícones"), Ic.grid),
    Section("widgets", k("Widgets"), Ic.magic),
    Section("dock", k("Barra"), Ic.coffee),
    Section("windows", k("Janelas"), Ic.frame),
    Section("pointer", k("Ponteiro e teclado"), Ic.pointer),
    Section("browser", k("Navegador"), Ic.globe),
    Section("speed", k("Desempenho"), Ic.gauge),
)

/** Tudo o que se pode mudar na mesa. Cada mudança vale na hora, com a mesa à vista atrás da janela. */
@Composable
fun DeskPrefs(hub: Hub, w: Win) {
    val desk = LocalDesk.current; val c = Fg.c
    val now = SECTIONS.firstOrNull { it.id == w.arg } ?: SECTIONS[0]
    Row(Modifier.fillMaxSize()) {
        Column(Modifier.width(186.dp).fillMaxHeight().background(c.deep.copy(alpha = if (c.dark) 0.35f else 0.05f)).padding(8.dp)) {
            SECTIONS.forEach { s -> Item(t(s.title), s.glyph, on = s === now) { w.arg = s.id } }
            Spacer(Modifier.weight(1f))
            Item(t("Voltar ao de fábrica"), Ic.undo) { desk.popup = Popup(w.x + w.w / 2, w.y + w.h / 2, Way.MIDDLE) { close -> Reset(desk, close) } }
        }
        val scroll = remember(now.id) { androidx.compose.foundation.ScrollState(0) }
        Column(Modifier.weight(1f).fillMaxHeight().thumb(scroll).verticalScroll(scroll).padding(horizontal = 18.dp, vertical = 16.dp), Arrangement.spacedBy(8.dp)) {
            when (now.id) {
                "wall" -> Walls(hub, desk)
                "floor" -> Icons(desk)
                "widgets" -> Shop(desk)
                "dock" -> DockPrefs(desk)
                "windows" -> WindowPrefs(hub, desk)
                "pointer" -> PointerPrefs(desk)
                "browser" -> BrowserPrefs(desk)
                else -> Speed(hub, desk)
            }
        }
    }
}

@Composable
private fun Reset(desk: Desk, close: () -> Unit) = Panel(Modifier.width(360.dp), pad = 18.dp) {
    Txt(t("Voltar ao de fábrica?"), Type.heading); Spacer(Modifier.height(6.dp))
    Txt(t("Papel de parede, ícones, widgets, barra e ajustes voltam a ser os do primeiro dia. Seus textos, arquivos e endereços guardados ficam."), Type.text, Fg.c.muted)
    Row(Modifier.fillMaxWidth().padding(top = 14.dp), Arrangement.spacedBy(8.dp, Alignment.End)) { Word(t("Cancelar")) { close() }; Word(t("Voltar ao de fábrica"), danger = true) { close(); desk.edit { d -> DeskConf(met = true, known = true, sites = d.sites) } } }
}

/** Uma linha: o nome à esquerda e a escolha à direita. */
@Composable
private fun Line(label: String, note: String? = null, content: @Composable () -> Unit) = Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) { Txt(label, Type.label, lines = 1); if (note != null) Txt(note, Type.small, Fg.c.muted, lines = 2) }
    content()
}

/** Uma medida em porcentagem ou em pontos, que só é guardada quando se solta a barra. */
@Composable
private fun Dial(label: String, value: Int, range: IntRange, note: String? = null, unit: String = "%", onEnd: (Int) -> Unit) {
    var v by remember(value) { mutableFloatStateOf(value.toFloat()) }
    val span = (range.last - range.first).toFloat()
    Line(label, note) { Slide((v - range.first) / span, Modifier.width(190.dp), label, onEnd = { onEnd((range.first + it * span).roundToInt()) }) { v = range.first + it * span }; Txt("${v.roundToInt()}$unit", Type.small, Fg.c.muted, Modifier.width(40.dp), lines = 1) }
}

@Composable
private fun ColumnScope.Walls(hub: Hub, desk: Desk) {
    val conf = Fg.conf.desk; val all = remember { Pictures.all(hub) }
    if (all.isNotEmpty()) {
        Txt(t("Paisagens do norte"), Type.heading)
        Txt(t("Fotos reais da Noruega, da Finlândia e dos vizinhos, com licença livre."), Type.small, Fg.c.muted)
        Grid3(all) { p -> WallCard(hub, desk, p) }
        Pictures.of(hub, conf.wall)?.let { p -> Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) { Txt("${t(p.name)}, ${t(p.place)}. ${p.author}, ${p.license}", Type.small, Fg.c.muted, Modifier.weight(1f), lines = 2); Tap(Ic.openOut, t("Ver a página da foto")) { desk.open("browser", p.page) } } }
        Line(t("Trocar sozinho"), t("Entre as paisagens que já estão na TV")) { Choice(listOf(0 to t("Não"), 60 to t("1 hora"), 1_440 to t("1 dia")), conf.wallEvery) { v -> desk.edit { it.copy(wallEvery = v) } } }
        Rule()
    }
    North(hub, desk)
    Rule()
    Txt(t("Outros fundos"), Type.heading)
    Row(Modifier.padding(vertical = 4.dp), Arrangement.spacedBy(8.dp)) {
        Word(t("O mesmo do launcher"), Ic.house, on = conf.wall.isEmpty()) { desk.edit { it.copy(wall = "") } }
        Word(t("Uma foto minha"), Ic.folder, on = conf.wall.startsWith("file:")) { desk.choosing = Choosing(false, listOf("image/*")) { l -> l.firstOrNull()?.let { f -> Pictures.own(hub, desk, f) } } }
    }
    Row(Modifier.padding(vertical = 4.dp), Arrangement.spacedBy(9.dp)) { COLORS.forEach { hex -> Swatch(hex, conf.wall == "color:$hex") { desk.edit { it.copy(wall = "color:$hex") } } } }
    Dial(t("Escurecer o fundo"), conf.wallDim, 0..70, t("Ajuda a ler os nomes dos ícones")) { v -> desk.edit { it.copy(wallDim = v) } }
}

private val COLORS = listOf("#1C0F08", "#24303A", "#1F3A34", "#3A2440", "#4A2A22", "#5A6B7A", "#8A7A64", "#E9DFD0")

@Composable
private fun Swatch(hex: String, on: Boolean, onClick: () -> Unit) { val over = rememberOver(); val hue = remember(hex) { colorOf("color:$hex") }; Box(Modifier.size(38.dp).wash(over, 19.dp).border(2.5f.dp, if (on) Fg.c.accent else Color.Transparent, CircleShape).mouse(over, hex, onClick = onClick).padding(5.dp).background(hue, CircleShape).border(1.dp, Fg.c.line, CircleShape)) }

@Composable
private fun <T> Grid3(list: List<T>, content: @Composable (T) -> Unit) = BoxWithConstraints(Modifier.fillMaxWidth()) {
    val n = (maxWidth / 165.dp).toInt().coerceIn(2, 6)
    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) { list.chunked(n).forEach { line -> Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) { line.forEach { x -> Box(Modifier.weight(1f)) { content(x) } }; repeat(n - line.size) { Spacer(Modifier.weight(1f)) } } } }
}

@Composable
private fun WallCard(hub: Hub, desk: Desk, p: Picture) {
    val over = rememberOver(); val c = Fg.c; val on = Fg.conf.desk.wall == "pic:" + p.id; val scope = rememberCoroutineScope()
    val mini by produceState<ImageBitmap?>(null, p.id) { value = Pictures.mini(hub, p) }
    var part by remember { mutableStateOf<Float?>(null) }; var here by remember { mutableStateOf(Pictures.here(hub, p)) }
    Column(Modifier.fillMaxWidth().wash(over, 14.dp).mouse(over, t(p.name)) {
        if (part == null) scope.launch { part = 0f; val ok = Pictures.fetch(hub, p) { part = it }; part = null; here = Pictures.here(hub, p); if (ok) desk.edit { it.copy(wall = "pic:" + p.id) } else hub.toast(t("A foto não pôde ser baixada. Confira a internet da TV.")) }
    }.padding(4.dp), Arrangement.spacedBy(4.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16 / 9f).clip(RoundedCornerShape(11.dp)).background(c.raised).border(if (on) 3.dp else 0.dp, if (on) c.accent else Color.Transparent, RoundedCornerShape(11.dp))) {
            mini?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            part?.let { v -> Meter(v, Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(8.dp).height(5.dp)) }
            if (!here && part == null) Box(Modifier.align(Alignment.TopEnd).padding(6.dp).background(Color(0xA6000000), CircleShape).padding(5.dp)) { Icon(Ic.download, 13.dp, Color.White) }
        }
        Txt("${t(p.name)}, ${t(p.place)}", Type.small, lines = 1)
    }
}

@Composable
private fun ColumnScope.Icons(desk: Desk) {
    val conf = Fg.conf.desk
    Txt(t("Arraste um ícone para mudar o lugar. Solte sobre outro para criar uma pasta."), Type.text, Fg.c.muted)
    Dial(t("Tamanho dos ícones"), conf.iconSize, 70..170) { v -> desk.edit { it.copy(iconSize = v) } }
    Switch(conf.iconNames, t("Mostrar os nomes"), glyph = Ic.textSize) { v -> desk.edit { it.copy(iconNames = v) } }
    Switch(conf.fixed, t("Travar no lugar"), t("Ninguém tira nada do lugar sem querer"), Ic.lock) { v -> desk.edit { it.copy(fixed = v) } }
    Rule()
    Caption(t("Pôr na área de trabalho"))
    val put = desk.floor.all.flatMap { listOf(it.what) + it.inside }
    Catalog.all.filter { !it.hidden }.forEach { a -> val on = a.id in put; Item(t(a.title), a.glyph, on = on, end = { Icon(if (on) Ic.check else Ic.plus, 16.dp, if (on) Fg.c.accent else Fg.c.muted) }) { if (on) desk.floor.all.firstOrNull { it.what == a.id }?.let { desk.floor.drop(it.id) } else desk.floor.put(a.id) } }
    Caption(t("Aplicativos da TV e endereços entram pelo botão direito, no menu dos grãos."))
}

@Composable
private fun ColumnScope.Shop(desk: Desk) {
    val c = Fg.c
    Txt(t("Clique para pôr na área de trabalho. O botão direito sobre um widget muda o tamanho e o jeito dele."), Type.text, c.muted)
    Widgets.all.forEach { x ->
        val n = desk.floor.all.count { it.what == x.id }
        Item(t(x.title), x.glyph, t(x.note), on = n > 0, end = { if (n > 0) Txt("$n", Type.label, c.accent, lines = 1); Icon(Ic.plus, 16.dp, c.muted) }) { val (w, h) = x.sizes[0]; desk.floor.put(x.id, w = w, h = h) }
    }
}

@Composable
private fun ColumnScope.DockPrefs(desk: Desk) {
    val conf = Fg.conf.desk
    Line(t("Lugar")) { Choice(listOf("left" to t("Esquerda"), "bottom" to t("Embaixo"), "right" to t("Direita")), conf.dockSide) { v -> desk.edit { it.copy(dockSide = v) } } }
    Line(t("Forma")) { Choice(listOf("cup" to t("Xícara"), "island" to t("Ilha"), "strip" to t("Faixa")), conf.dockLook) { v -> desk.edit { it.copy(dockLook = v) } } }
    Dial(t("Tamanho"), conf.dockSize, 75..150) { v -> desk.edit { it.copy(dockSize = v) } }
    Dial(t("Opacidade"), conf.dockSolid, 40..100) { v -> desk.edit { it.copy(dockSolid = v) } }
    Switch(conf.dockWave, t("Onda sob o ponteiro"), glyph = Ic.waves) { v -> desk.edit { it.copy(dockWave = v) } }
    Switch(conf.dockHide, t("Esconder sozinha"), t("Volta quando o ponteiro encosta na borda"), Ic.eyeOff) { v -> desk.edit { it.copy(dockHide = v) } }
    Rule()
    Caption(t("Arraste os ícones na própria barra para mudar a ordem. O botão direito tira."))
}

@Composable
private fun ColumnScope.WindowPrefs(hub: Hub, desk: Desk) {
    val conf = Fg.conf.desk
    Line(t("Tamanho da interface"), t("Letras e botões de todas as janelas")) { ScaleChoice(desk) }
    Dial(t("Ajuste fino"), conf.scale, 60..110) { v -> desk.edit { it.copy(scale = v) } }
    Dial(t("Cantos arredondados"), conf.corner, 0..26, unit = "") { v -> desk.edit { it.copy(corner = v) } }
    Switch(conf.restore, t("Reabrir as janelas da última vez"), glyph = Ic.refresh) { v -> desk.edit { it.copy(restore = v) } }
    Rule()
    Item(t("Cores e tema"), Ic.palette, t("São os mesmos do launcher, para não escolher duas vezes")) { desk.away = true; Actions.show(hub, Place.SETTINGS) }
}

@Composable
private fun ColumnScope.PointerPrefs(desk: Desk) {
    val conf = Fg.conf.desk
    Dial(t("Velocidade com o controle"), conf.speed, 40..220) { v -> desk.edit { it.copy(speed = v) } }
    Dial(t("Velocidade com o celular"), conf.phoneSpeed, 40..220) { v -> desk.edit { it.copy(phoneSpeed = v) } }
    Switch(conf.natural, t("Rolagem invertida no celular"), t("Dois dedos para cima sobem a página"), Ic.swap) { v -> desk.edit { it.copy(natural = v) } }
    Rule()
    Line(t("Teclado"), t("Se o Ç ou os acentos saírem errados, escolha aqui")) { Choice(listOf("auto" to t("Automático"), "br" to "ABNT2", "tv" to t("Da TV")), conf.keys) { v -> desk.edit { it.copy(keys = v) } } }
    Switch(conf.offer, t("Oferecer o modo desktop"), t("Quando um mouse ou teclado é ligado à TV"), Ic.usb) { v -> desk.edit { it.copy(offer = v) } }
    Item(t("Testar mouse e teclado"), Ic.keyboard) { desk.open("devices") }
}

@Composable
private fun ColumnScope.BrowserPrefs(desk: Desk) {
    val conf = Fg.conf.desk
    Line(t("Buscador")) { Choice(Links.finders.map { it.first to it.second }, conf.finder) { v -> desk.edit { it.copy(finder = v) } } }
    Line(t("Páginas abertas de verdade"), t("As outras dormem e voltam ao serem escolhidas. Mais páginas gastam mais memória.")) { Choice(listOf(0 to t("Automático"), 1 to "1", 2 to "2", 4 to "4", 6 to "6"), conf.pages) { v -> desk.edit { it.copy(pages = v) } } }
    var gone by remember { mutableStateOf(false) }
    Item(if (gone) t("Apagado") else t("Sair das contas e apagar o que os sites guardaram"), Ic.broom, t("Faça isso se outras pessoas usam a TV"), danger = !gone) { Tabs.forget(desk.wins.firstNotNullOfOrNull { (it.own as? Tabs)?.now?.web }); gone = true }
    if (conf.sites.isNotEmpty()) { Rule(); Caption(t("Seus endereços")); conf.sites.forEach { s -> Item(s.name, Ic.globe, hostOf(s.url), end = { Tap(Ic.trash, t("Apagar"), 24.dp) { desk.edit { d -> d.copy(sites = d.sites - s) } } }) { desk.open("browser", s.url) } } }
}

/** Como a mesa está andando nesta TV. A medida é curta, feita na hora e não sai daqui. */
@Composable
private fun ColumnScope.Speed(hub: Hub, desk: Desk) {
    val c = Fg.c; val scope = rememberCoroutineScope()
    var run by remember { mutableStateOf(false) }; var part by remember { mutableFloatStateOf(0f) }; var got by remember { mutableStateOf<Pace?>(null) }
    val facts = remember { Pace.facts(hub) }
    LaunchedEffect(Unit) { got = Pace.last }
    Txt(t("Esta TV"), Type.heading)
    Txt(facts, Type.text, c.muted)
    Txt(t("Até {0} janelas abertas e {1} páginas acordadas ao mesmo tempo, pela memória que ela tem.", desk.limits.windows, desk.limits.pages), Type.text, c.muted)
    val screen = LocalContext.current as? android.app.Activity
    if (desk.canFine && remember { screen?.let { com.fglauncher.app.ui.kit.Palco.of(it) }?.planned ?: 0 } > 0) Switch(Fg.conf.desk.fine, t("Imagem em 4K quando parada"), t("Fotos e letras usam todos os pontos da tela quando nada se mexe. Em movimento, a imagem fica mais leve."), Ic.monitorPlay) { v -> desk.edit { it.copy(fine = v) } }
    Rule()
    Txt(t("Medir a fluidez"), Type.heading)
    Txt(t("Uma janela passeia sozinha pela tela por alguns segundos, muda de tamanho e se fecha. Não mexa no ponteiro enquanto isso."), Type.text, c.muted)
    if (run) Meter(part, Modifier.fillMaxWidth().padding(vertical = 10.dp)) else Row { Word(t("Medir por 12 segundos"), Ic.gauge, primary = true) { run = true; scope.launch { got = Pace.measure(hub, desk) { part = it }; run = false; part = 0f } } }
    got?.let { p -> Column(Modifier.fillMaxWidth().padding(top = 8.dp).background(c.raised.copy(alpha = 0.45f), RoundedCornerShape(14.dp)).padding(14.dp), Arrangement.spacedBy(4.dp)) { p.lines().forEach { (a, b) -> Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { Txt(a, Type.text, c.muted, lines = 1); Txt(b, Type.label, lines = 1) } } } }
}

private val NORTH = listOf(k("Noruega") to "Norway landscape", k("Finlândia") to "Finland landscape", k("Suécia") to "Sweden landscape", k("Islândia") to "Iceland landscape", k("Auroras") to "aurora borealis")

/** Paisagens dos países nórdicos no acervo livre da Wikipédia, só as que ela pôs em destaque. A escolhida é baixada e fica na TV. */
@Composable
private fun ColumnScope.North(hub: Hub, desk: Desk) {
    val c = Fg.c; val scope = rememberCoroutineScope(); val conf = Fg.conf.desk
    var at by remember { mutableStateOf<Int?>(null) }; var busy by remember { mutableStateOf<String?>(null) }
    Txt(t("Paisagens nórdicas da Wikipédia"), Type.heading)
    Txt(t("Fotos reais em destaque, com autor e licença. Precisa de internet só na hora de escolher."), Type.small, c.muted)
    Row(Modifier.padding(vertical = 4.dp), Arrangement.spacedBy(7.dp)) { NORTH.forEachIndexed { i, (n, _) -> Word(t(n), on = at == i) { at = i } } }
    if ("fundo-da-mesa" in conf.wall && conf.wallNote.isNotEmpty()) Txt(t("Agora: {0}", conf.wallNote.substringAfter('|')), Type.small, c.muted, lines = 2)
    val i = at ?: return
    val list by produceState<List<com.fglauncher.app.data.Photo>?>(null, i) { value = null; value = runCatching { hub.photos.page("commons", NORTH[i].second, 0) }.getOrDefault(emptyList()) }
    val l = list
    if (l == null) Txt(t("Buscando"), Type.text, c.muted) else if (l.isEmpty()) Txt(t("Nada chegou. Confira a internet da TV."), Type.text, c.muted)
    else Grid3(l.take(18)) { p ->
        val over = rememberOver(); val on = "fundo-da-mesa" in conf.wall && conf.wallNote.startsWith(p.id + "|")
        Column(Modifier.fillMaxWidth().wash(over, 14.dp).mouse(over, p.title) {
            if (busy == null) scope.launch { busy = p.id; val f = hub.photos.file(p); busy = null; if (f == null) hub.toast(t("A foto não pôde ser baixada. Confira a internet da TV.")) else Pictures.keep(hub, f)?.let { k -> desk.edit { it.copy(wall = "file:${k.path}", wallNote = "${p.id}|${p.title}. ${p.author}, ${p.license}") } } }
        }.padding(4.dp), Arrangement.spacedBy(4.dp)) {
            Box(Modifier.fillMaxWidth().aspectRatio(16 / 9f).clip(RoundedCornerShape(11.dp)).background(c.raised).border(if (on) 3.dp else 0.dp, if (on) c.accent else Color.Transparent, RoundedCornerShape(11.dp)), Alignment.Center) { coil3.compose.AsyncImage(p.thumb, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop); if (busy == p.id) com.fglauncher.app.ui.kit.Busy() }
            Txt(p.title, Type.small, lines = 1); Txt("${p.author}, ${p.license}", Type.small, c.muted, lines = 1)
        }
    }
}
