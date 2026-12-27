package com.fglauncher.app.desk

import android.content.Context
import android.media.AudioManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.fglauncher.app.Hub
import com.fglauncher.app.UiEvent
import com.fglauncher.app.core.LightMode
import com.fglauncher.app.core.t
import com.fglauncher.app.system.Link as Net
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Icon
import com.fglauncher.app.ui.kit.Mola
import com.fglauncher.app.ui.kit.Txt
import com.fglauncher.app.ui.kit.rememberMola
import com.fglauncher.app.ui.rememberClock
import java.io.File
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.roundToInt

/** O rosto de qualquer coisa que se abre: aplicativo da mesa, da TV, endereço, arquivo ou texto. */
@Composable
fun Face(hub: Hub, id: String, size: Dp) {
    when {
        id.startsWith("app:") -> {
            val pkg = id.substring(4)
            val art by produceState<ImageBitmap?>(null, pkg) { value = hub.apps.art(pkg)?.icon?.asImageBitmap() }
            art?.let { Image(it, null, Modifier.size(size).clip(RoundedCornerShape(size * 0.26f))) } ?: Badge(Ic.apps, Fg.c.muted, size)
        }
        id.startsWith("web:") -> { val u = id.substring(4); val l = remember(u) { Links.groups.flatMap { it.links }.firstOrNull { it.url == u } }; if (l != null) Badge(l.glyph, hueOf(u), size) else Letter(hostOf(u), size) }
        id.startsWith("file:") -> { val f = remember(id) { File(id.substring(5)) }; Badge(when { f.isDirectory -> Ic.folder; f.extension.lowercase() in TABLES -> Ic.grid; f.extension.lowercase() in READABLE -> Ic.pencil; else -> hub.files.entry(f).kind.glyph.let { if (f.extension.equals("pdf", true)) Ic.file else it } }, if (f.isDirectory) Color(0xFF3F8F86) else Color(0xFF6D7480), size) }
        id.startsWith("text:") -> Badge(Ic.file, Color(0xFFC98A1B), size)
        id.startsWith("table:") -> Badge(Ic.grid, Color(0xFF3F8A5F), size)
        else -> Catalog.of(id)?.let { Badge(it.glyph, it.tone, size) }
    }
}

fun hueOf(s: String) = Color.hsl(((s.hashCode() % 360) + 360) % 360f, 0.36f, 0.43f)

@Composable
fun faceName(hub: Hub, id: String): String = when { id.startsWith("app:") -> hub.apps.labelOf(id.substring(4)); id.startsWith("web:") -> Links.nameOf(id.substring(4), Fg.conf.desk); id.startsWith("file:") -> File(id.substring(5)).name; id.startsWith("text:") -> t("Texto"); id.startsWith("table:") -> t("Planilha"); else -> Catalog.of(id)?.let { t(it.title) }.orEmpty() }

/** Uma inicial sobre a cor tirada do próprio endereço. */
@Composable
fun Letter(name: String, size: Dp) = Box(Modifier.size(size).clip(RoundedCornerShape(size * 0.30f)).background(remember(name) { hueOf(name) }), Alignment.Center) { Txt(name.removePrefix("www.").take(1).uppercase(), Type.title.copy(fontSize = Type.title.fontSize * (size.value / 46f)), Color.White, lines = 1) }

fun hostOf(url: String): String = runCatching { android.net.Uri.parse(url).host }.getOrNull().orEmpty().removePrefix("www.").removePrefix("m.").ifEmpty { url }

/** O estado da onda: onde está a crista e quanto ela sobe. Lido só ao desenhar. */
private class Wave { val crest = Mola(0f, 1_300f, 0.9f); val swell = Mola(0f, 520f, 0.8f); fun at(x: Float, density: Float): Float { val s = swell.value; if (s < 0.01f) return 0f; val d = (x - crest.value) / (46f * density); return s * exp(-d * d) } }

/**
 * A barra. Ela é como a superfície do café na xícara: sobe do pé da tela com as laterais em curva e faz uma onda sob o
 * ícone que o ponteiro procura, levando os vizinhos junto. Pode morar em três bordas e tomar três formas.
 */
@Composable
fun BoxScope.DockBar(hub: Hub, desk: Desk, leave: () -> Unit) {
    val c = Fg.c; val conf = Fg.conf.desk; val edge = conf.dockSide; val tall = edge != "bottom"
    val installed by hub.apps.all.collectAsState()
    val fixed = remember(conf.dock, Fg.conf.favorites, installed) { desk.dock().filter { !it.startsWith("app:") || installed.isEmpty() || installed.any { a -> a.pkg == it.substring(4) } } }
    val loose = desk.wins.map { it.app }.distinct().filter { it !in fixed }
    val whole = LocalScreen.current; val thick = desk.thick; val k = conf.dockSize / 100f
    val room = (if (tall) whole.h - 300f * k else whole.w - 420f * k)
    val side = min(46f * k, room / (fixed.size + loose.size).coerceAtLeast(1) - 6f).coerceAtLeast(22f)
    val wave = remember { Wave() }; val start = remember { mutableFloatStateOf(0f) }

    // Escondida, ela espera o ponteiro encostar na borda.
    var near by remember { mutableStateOf(false) }
    val down = conf.dockHide && !near && desk.layer == Layer.NONE && desk.popup == null || desk.cinema != null
    val sink = rememberMola(if (down) 1f else 0f, 420f, 0.92f)
    val spot = when (edge) { "left" -> AbsoluteAlignment.CenterLeft; "right" -> AbsoluteAlignment.CenterRight; else -> Alignment.BottomCenter }
    if (conf.dockHide) Box(Modifier.align(spot).then(if (tall) Modifier.fillMaxHeight().width(if (near) (thick + 16).dp else 3.dp) else Modifier.fillMaxWidth().height(if (near) (thick + 16).dp else 3.dp)).zIndex(3.4f).pointerInput(Unit) { awaitPointerEventScope { while (true) { val e = awaitPointerEvent(PointerEventPass.Initial); if (e.type == PointerEventType.Enter) near = true; if (e.type == PointerEventType.Exit) near = false } } })

    val look = conf.dockLook; val body = c.surface.copy(alpha = (conf.dockSolid / 100f).coerceIn(0.3f, 1f)); val rim = c.line; val hot = c.accent
    val gapOut = if (look == "island") 7.dp else 0.dp
    val shape = Modifier.align(spot).zIndex(3.5f)
        .then(if (tall) Modifier.absolutePadding(left = if (edge == "left") gapOut else 0.dp, right = if (edge == "right") gapOut else 0.dp) else Modifier.padding(bottom = gapOut))
        .graphicsLayer { val far = sink.value * (thick + 24).dp.toPx(); when (edge) { "left" -> translationX = -far; "right" -> translationX = far; else -> translationY = far } }
        .then(if (tall) Modifier.width(thick.dp).then(if (look == "strip") Modifier.fillMaxHeight() else Modifier) else Modifier.height(thick.dp).then(if (look == "strip") Modifier.fillMaxWidth() else Modifier))
        .onGloballyPositioned { val b = it.boundsInRoot(); start.floatValue = if (tall) b.top else b.left }
        .pointerInput(conf.dockWave, tall) {
            awaitPointerEventScope {
                while (true) {
                    val e = awaitPointerEvent(PointerEventPass.Initial); val p = e.changes.first(); val at = if (tall) p.position.y else p.position.x
                    when (e.type) {
                        PointerEventType.Enter, PointerEventType.Move -> { near = true; if (conf.dockWave) { if (wave.swell.goal == 0f) wave.crest.jump(at) else wave.crest.to(at); wave.swell.to(1f) } }
                        PointerEventType.Exit -> { wave.swell.to(0f); near = false }
                    }
                }
            }
        }
        .drawBehind {
            // As contas valem para a barra deitada; de pé, só se troca quem é comprimento e quem é altura.
            val long = if (tall) size.height else size.width; val h = if (tall) size.width else size.height
            fun o(a: Float, d: Float) = when (edge) { "left" -> Offset(h - d, a); "right" -> Offset(d, a); else -> Offset(a, d) }
            val up = 11.dp.toPx(); val line = Path(); val fill = Path()
            fun Path.to(a: Float, d: Float) { val q = o(a, d); lineTo(q.x, q.y) }
            fun Path.go(a: Float, d: Float) { val q = o(a, d); moveTo(q.x, q.y) }
            fun Path.arc(a1: Float, d1: Float, a2: Float, d2: Float, a: Float, d: Float) { val x = o(a1, d1); val y = o(a2, d2); val z = o(a, d); cubicTo(x.x, x.y, y.x, y.y, z.x, z.y) }
            fun Path.crest(from: Float, to: Float) { var x = from; val step = 6.dp.toPx(); while (x < to) { to(x, -wave.at(x, density) * up); x += step }; to(to, 0f) }
            when (look) {
                "strip" -> { for (p in listOf(line, fill)) { p.go(0f, 0f); p.crest(0f, long) }; fill.to(long, h); fill.to(0f, h); fill.close() }
                "island" -> { val r = h * 0.36f; for (p in listOf(line, fill)) { p.go(0f, h - r); p.to(0f, r); p.arc(0f, r * 0.4f, r * 0.4f, 0f, r, 0f); p.crest(r, long - r); p.arc(long - r * 0.4f, 0f, long, r * 0.4f, long, r); p.to(long, h - r); p.arc(long, h - r * 0.4f, long - r * 0.4f, h, long - r, h); p.to(r, h); p.arc(r * 0.4f, h, 0f, h - r * 0.4f, 0f, h - r); p.close() } }
                else -> { val f = 30.dp.toPx(); val r = 24.dp.toPx(); for (p in listOf(line, fill)) { p.go(-f, h); p.arc(-f * 0.35f, h, 0f, h * 0.80f, 0f, h * 0.52f); p.arc(0f, h * 0.18f, r * 0.45f, 0f, r, 0f); p.crest(r, long - r); p.arc(long - r * 0.45f, 0f, long, h * 0.18f, long, h * 0.52f); p.arc(long, h * 0.80f, long + f * 0.35f, h, long + f, h) }; fill.close() }
            }
            drawPath(fill, body)
            val a = o(0f, 0f); val b = o(long, 0f)
            drawPath(line, Brush.linearGradient(0f to rim.copy(alpha = 0.15f), 0.14f to rim, 0.5f to hot, 0.86f to rim, 1f to rim.copy(alpha = 0.15f), start = a, end = b), style = Stroke(1.6f.dp.toPx()))
        }

    @Composable fun parts() {
        Lifted(wave, start, edge) { Bean(desk, 46.dp * k) }
        Bar(tall)
        (fixed + loose).forEachIndexed { i, id ->
            if (i == fixed.size && loose.isNotEmpty()) Bar(tall)
            key(id) { Lifted(wave, start, edge) { DockIcon(hub, desk, id, side.dp, thick.dp, tall, i < fixed.size) } }
        }
        Bar(tall)
        Tray(hub, desk, leave, tall, k)
    }
    val between = Arrangement.spacedBy(4.dp * k, Alignment.CenterHorizontally); val stack = Arrangement.spacedBy(4.dp * k, Alignment.CenterVertically)
    if (tall) Column(shape.padding(vertical = 14.dp), stack, Alignment.CenterHorizontally) { parts() } else Row(shape.padding(horizontal = 16.dp), between, Alignment.CenterVertically) { parts() }
}

/** Acompanha a onda da barra. */
@Composable
private fun Lifted(wave: Wave, start: FloatState, edge: String, content: @Composable () -> Unit) {
    var center by remember { mutableFloatStateOf(0f) }
    Box(Modifier.onGloballyPositioned { val b = it.boundsInRoot(); center = (if (edge == "bottom") b.center.x else b.center.y) - start.floatValue }.graphicsLayer {
        val k = wave.at(center, density); val far = k * 10.dp.toPx(); val s = 1f + 0.09f * k; scaleX = s; scaleY = s
        when (edge) { "left" -> { translationX = far; transformOrigin = TransformOrigin(0f, 0.5f) }; "right" -> { translationX = -far; transformOrigin = TransformOrigin(1f, 0.5f) }; else -> { translationY = -far; transformOrigin = TransformOrigin(0.5f, 1f) } }
    }) { content() }
}

@Composable private fun Bar(tall: Boolean) = Box(Modifier.padding(4.dp).then(if (tall) Modifier.size(24.dp, 1.dp) else Modifier.size(1.dp, 24.dp)).background(Fg.c.line))

@Composable
private fun Bean(desk: Desk, size: Dp) {
    val over = rememberOver(); val on = desk.layer == Layer.MENU
    Box(Modifier.size(size).wash(over, size * 0.3f, on).mouse(over, t("Tudo"), tip = true, onRight = { x, y -> desk.popup = desk.fromDock(x, y) { close -> DockLookMenu(desk, close) } }) { desk.popup = null; desk.layer = if (on) Layer.NONE else Layer.MENU }, Alignment.Center) { Icon(Ic.bean, size * 0.62f, Fg.c.accent, true) }
}

@Composable
private fun DockLookMenu(desk: Desk, close: () -> Unit) = Panel(Modifier.width(250.dp)) {
    Item(t("Personalizar a barra"), Ic.sliders) { close(); desk.open("prefs", "dock") }
    Item(if (desk.conf.dockHide) t("Deixar sempre à vista") else t("Esconder sozinha"), Ic.eye) { close(); desk.edit { it.copy(dockHide = !it.dockHide) } }
}

@Composable
private fun DockIcon(hub: Hub, desk: Desk, id: String, side: Dp, thick: Dp, tall: Boolean, fixed: Boolean) {
    val over = rememberOver(); val c = Fg.c
    val mine = desk.wins.filter { it.app == id }
    val on = desk.active != null && desk.active in mine
    val name = faceName(hub, id); val density = LocalDensity.current.density
    // Puxar um ícone para o lado muda a ordem; ele troca de lugar assim que passa do meio do vizinho.
    val slip = remember { mutableFloatStateOf(0f) }; var last by remember { mutableFloatStateOf(0f) }
    val drag = if (!fixed) null else Drag(start = { last = 0f }, by = { dx, dy, _, _ ->
        val at = (if (tall) dy else dx) - last; val step = side.value + 4f; val d = desk.dock(); val i = d.indexOf(id)
        val by = if (at > step * 0.6f && i < d.size - 1) 1 else if (at < -step * 0.6f && i > 0) -1 else 0
        if (by != 0) { last += by * step; desk.shift(id, by) }
        slip.floatValue = (if (tall) dy else dx) - last
    }) { slip.floatValue = 0f }
    Box((if (tall) Modifier.size(thick, side) else Modifier.size(side, thick)).graphicsLayer { if (tall) translationY = slip.floatValue * density else translationX = slip.floatValue * density }.onGloballyPositioned { val b = it.boundsInRoot(); desk.spots[id] = b.center.x / density to b.center.y / density }
        .mouse(over, name, tip = true, onRight = { x, y -> desk.popup = desk.fromDock(x, y) { close -> DockMenu(hub, desk, id, fixed, close) } }, onMiddle = { if (Catalog.of(id)?.many == true) desk.open(id, fresh = true) else desk.floor.open(id) }, drag = drag) { if (Catalog.of(id) != null) desk.launch(id) else desk.floor.open(id) }, Alignment.Center) {
        Box(Modifier.graphicsLayer { val s = 1f - 0.09f * over.push.value; scaleX = s; scaleY = s }) { Face(hub, id, side * 0.88f) }
        // As janelas abertas: uma gota para cada, e a da frente se alonga.
        if (mine.isNotEmpty()) {
            val at = when (desk.conf.dockSide) { "left" -> AbsoluteAlignment.CenterLeft; "right" -> AbsoluteAlignment.CenterRight; else -> Alignment.BottomCenter }
            @Composable fun drops() = repeat(mine.size.coerceAtMost(3)) { i -> val l = if (on && i == 0) 14.dp else 4.dp; Box((if (tall) Modifier.size(4.dp, l) else Modifier.size(l, 4.dp)).background(if (on && i == 0) c.accent else c.muted, RoundedCornerShape(2.dp))) }
            if (tall) Column(Modifier.align(at).padding(horizontal = 2.dp), Arrangement.spacedBy(3.dp)) { drops() } else Row(Modifier.align(at).padding(bottom = 3.dp), Arrangement.spacedBy(3.dp)) { drops() }
        }
    }
}

@Composable
private fun DockMenu(hub: Hub, desk: Desk, id: String, fixed: Boolean, close: () -> Unit) = Panel(Modifier.width(262.dp)) {
    val mine = desk.wins.filter { it.app == id }
    Caption(faceName(hub, id))
    mine.forEach { w -> Item(w.title.ifEmpty { faceName(hub, id) }, Ic.frame, on = w === desk.active) { close(); desk.show(w) } }
    if (mine.isNotEmpty()) Rule()
    if (mine.isEmpty()) Item(t("Abrir"), Ic.openOut) { close(); desk.floor.open(id) } else if (Catalog.of(id)?.many == true) Item(t("Nova janela"), Ic.plus) { close(); desk.open(id, fresh = true) }
    Item(if (fixed) t("Tirar da barra") else t("Manter na barra"), Ic.bookmark, on = fixed) { close(); desk.pin(id, !fixed) }
    Item(t("Pôr na área de trabalho"), Ic.layout) { close(); desk.floor.put(id) }
    if (fixed) { val d = desk.dock(); Item(t("Mover para trás"), Ic.arrowLeft, enabled = d.first() != id) { desk.shift(id, -1) }; Item(t("Mover para a frente"), Ic.arrowRight, enabled = d.last() != id) { desk.shift(id, 1) } }
    Item(t("Personalizar a barra"), Ic.sliders) { close(); desk.open("prefs", "dock") }
    if (mine.isNotEmpty()) { Rule(); Item(if (mine.size > 1) t("Fechar as janelas") else t("Fechar"), Ic.x, danger = true) { close(); mine.forEach(desk::close) } }
}

/** O fim da barra: janelas, celular, som e hora. */
@Composable
private fun Tray(hub: Hub, desk: Desk, leave: () -> Unit, tall: Boolean, k: Float) {
    val devices = LocalDevices.current
    val drives = desk.drives
    if (drives.list.isNotEmpty()) Tap(Ic.usb, if (drives.list.size == 1) drives.list[0].name else t("{0} aparelhos ligados", drives.list.size), 34.dp * k, on = drives.fresh != null, onRight = { x, y -> desk.popup = desk.fromDock(x, y) { close -> DrivesPanel(desk, close) } }) { drives.fresh = null; if (drives.list.size == 1) desk.open("files", drives.list[0].root.path) else desk.spots["tray"]?.let { (x, y) -> desk.popup = desk.fromDock(x, y) { close -> DrivesPanel(desk, close) } } }
    Tap(Ic.copy, t("Todas as janelas"), 34.dp * k, on = desk.layer == Layer.OVERVIEW) { desk.layer = if (desk.layer == Layer.OVERVIEW) Layer.NONE else Layer.OVERVIEW }
    Tap(Ic.phone, t("Usar o celular como trackpad"), 34.dp * k, on = devices.phone) { hub.events.tryEmit(UiEvent.Show { close -> com.fglauncher.app.ui.PadSheet(hub, close) }) }
    Tap(Ic.sliders, t("Personalizar"), 34.dp * k) { desk.open("prefs", "floor") }
    val over = rememberOver(); val (time, _) = rememberClock(); val density = LocalDensity.current.density
    val net by hub.net.now.collectAsState()
    val icon = when (net.link) { Net.CABLE -> Ic.ethernet; Net.NONE -> Ic.wifiOff; else -> Ic.wifi }
    val at = Modifier.onGloballyPositioned { val b = it.boundsInRoot(); desk.spots["tray"] = b.center.x / density to b.center.y / density }.wash(over, 12.dp).mouse(over, t("Som, rede e aparelhos")) { val (x, y) = desk.spots["tray"] ?: (0f to 0f); desk.popup = desk.fromDock(x, y) { close -> TrayPanel(hub, desk, leave, close) } }
    if (tall) Column(at.padding(vertical = 7.dp, horizontal = 4.dp), Arrangement.spacedBy(5.dp), Alignment.CenterHorizontally) { Icon(icon, 16.dp, Fg.c.muted); Txt(time.replace(":", "\n"), Type.label.copy(lineHeight = Type.small.lineHeight), align = TextAlign.Center) }
    else Row(at.height(38.dp * k).padding(horizontal = 9.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { if (devices.boards.isNotEmpty()) Icon(Ic.keyboard, 16.dp, Fg.c.muted); Icon(icon, 16.dp, Fg.c.muted); Txt(time, Type.label, lines = 1) }
}

@Composable
private fun DrivesPanel(desk: Desk, close: () -> Unit) = Panel(Modifier.width(300.dp)) {
    Caption(t("Pendrives e cartões"))
    desk.drives.list.forEach { v -> Item(v.name, Ic.usb, if (v.total > 0) t("{0} livres de {1}", heft(v.free), heft(v.total)) else null, end = { Tap(Ic.eject, t("Preparar para retirar"), 26.dp) { close(); desk.drives.eject(v) } }) { close(); desk.open("files", v.root.path) } }
}

@Composable
private fun TrayPanel(hub: Hub, desk: Desk, leave: () -> Unit, close: () -> Unit) = Panel(Modifier.width(330.dp), pad = 12.dp) {
    val c = Fg.c; val devices = LocalDevices.current
    val (time, day) = rememberClock()
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), Arrangement.SpaceBetween, Alignment.Bottom) { Txt(time, Type.hero, lines = 1); Txt(day, Type.text, c.muted, Modifier.padding(bottom = 6.dp), lines = 1) }
    VolumeRow()
    Rule()
    val net by hub.net.now.collectAsState()
    Item(net.label.ifEmpty { t("Sem rede") }, if (net.link == Net.NONE) Ic.wifiOff else Ic.wifi, if (net.online) t("Com internet") else t("Sem internet")) { close(); hub.tv.openSettings() }
    Item(t("Mouse e teclado"), Ic.keyboard, devices.summary()) { close(); desk.open("devices") }
    desk.drives.list.forEach { v -> Item(v.name, Ic.usb, t("{0} livres", heft(v.free)), end = { Tap(Ic.eject, t("Preparar para retirar"), 26.dp) { close(); desk.drives.eject(v) } }) { close(); desk.open("files", v.root.path) } }
    Rule()
    Row(Modifier.fillMaxWidth().padding(horizontal = 11.dp, vertical = 4.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) { Txt(t("Tamanho da interface"), Type.text, lines = 1); ScaleChoice(desk) }
    IconStep(desk)
    Switch(desk.floor.clock, t("Hora na área de trabalho"), glyph = Ic.clock) { on -> desk.floor.clock(on) }
    Switch(!c.dark, t("Cores claras"), glyph = Ic.sun) { on -> hub.store.edit { it.copy(light = if (on) LightMode.LIGHT else LightMode.DARK) } }
    Item(t("Personalizar"), Ic.sliders) { close(); desk.open("prefs") }
    Item(t("Como usar"), Ic.info) { close(); desk.open("help") }
    Rule()
    Item(t("Voltar para a TV"), Ic.tv, t("As janelas ficam guardadas")) { close(); leave() }
}

@Composable
fun VolumeRow() {
    val c = Fg.c; val ctx = LocalContext.current
    val audio = remember { ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val max = remember { audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
    var level by remember { mutableFloatStateOf(audio.getStreamVolume(AudioManager.STREAM_MUSIC) / max.toFloat()) }
    if (audio.isVolumeFixed) Caption(t("O volume desta TV é controlado pelo aparelho de som")) else Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Icon(if (level == 0f) Ic.mute else if (level < 0.5f) Ic.volumeLow else Ic.volume, 20.dp, c.accent)
        Slide(level, Modifier.weight(1f), t("Volume")) { v -> level = v; audio.setStreamVolume(AudioManager.STREAM_MUSIC, (v * max).roundToInt(), 0) }
        Txt("${(level * 100).roundToInt()}", Type.small, c.muted, Modifier.width(24.dp), lines = 1, align = TextAlign.End)
    }
}

@Composable
fun ScaleChoice(desk: Desk) = Choice(listOf(66 to "A", 78 to "A+", 92 to "A++"), listOf(66, 78, 92).minBy { kotlin.math.abs(it - Fg.conf.desk.scale) }) { v -> desk.edit { it.copy(scale = v) } }
