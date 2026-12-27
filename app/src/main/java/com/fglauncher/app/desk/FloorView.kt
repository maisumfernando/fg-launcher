package com.fglauncher.app.desk

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.fglauncher.app.Hub
import com.fglauncher.app.core.t
import com.fglauncher.app.system.Actions
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.Backdrop
import com.fglauncher.app.ui.kit.Backing
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.LocalShade
import com.fglauncher.app.ui.kit.Palco
import com.fglauncher.app.ui.kit.Icon
import com.fglauncher.app.ui.kit.Txt
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * A área de trabalho: o papel de parede, os ícones, as pastas e os widgets. Tudo pode ser arrastado; ao soltar, cada coisa
 * se ajeita na casa mais próxima. Um ícone solto sobre outro vira pasta.
 */
@Composable
fun FloorView(hub: Hub, desk: Desk, leave: () -> Unit) {
    val conf = Fg.conf.desk
    Box(Modifier.fillMaxSize().pointerInput(Unit) {
        awaitPointerEventScope { while (true) { val e = awaitPointerEvent(); val p = e.changes.first(); if (e.type == PointerEventType.Press && !p.isConsumed) { p.consume(); desk.layer = Layer.NONE; desk.popup = if (e.buttons.isSecondaryPressed) Popup(p.position.x / density, p.position.y / density) { close -> FloorMenu(hub, desk, leave, close) } else null } } }
    }) { Wall(hub, desk) }

    // As casas: largas o bastante para o nome caber em duas linhas. Num ícone pequeno, quem manda é o nome, que não encolhe junto.
    val k = conf.iconSize / 100f; val a = desk.roomOf(LocalScreen.current)
    val cw = if (conf.iconNames) max(98f * k, 78f) else 98f * k; val ch = if (conf.iconNames) max(98f * k, 52f * k + 44f) else 78f * k
    val cols = floor(a.w / cw).toInt().coerceAtLeast(2); val rows = floor(a.h / ch).toInt().coerceAtLeast(2)
    val gx = a.w / cols; val gy = a.h / rows
    LaunchedEffect(cols, rows) { desk.floor.cols = cols; desk.floor.rows = rows }
    if (desk.floor.cols != cols || desk.floor.rows != rows) return
    val pieces = remember(conf.floor, cols, rows) { Grid.fit(desk.floor.all, cols, rows) }
    // Sobre foto, a letra é sempre clara com sombra; sobre uma cor clara, escura.
    val wall = conf.wall; val pale = if (wall.startsWith("color:")) colorOf(wall).luminance() > 0.45f else wall.isEmpty() && !Fg.c.dark
    val ink = if (pale) Color(0xFF241710) else Color.White
    CompositionLocalProvider(LocalShade provides if (pale) null else Shadow(Color(0xD9000000), Offset(0f, 1.5f), 7f)) {
        pieces.forEach { p ->
            key(p.id) {
                var lift by remember { mutableStateOf<Offset?>(null) }
                val over = rememberOver()
                val at = lift
                Box(Modifier.zIndex(if (at != null) 0.9f else 0f).absoluteOffset((a.x + p.x * gx).dp, (a.y + p.y * gy).dp).size((p.w * gx).dp, (p.h * gy).dp).graphicsLayer { if (at != null) { translationX = at.x * density; translationY = at.y * density; scaleX = 1.05f; scaleY = 1.05f; alpha = 0.92f } }) {
                    val drag = if (conf.fixed) null else Drag(by = { dx, dy, _, _ -> lift = Offset(dx, dy) }) {
                        lift?.let { o -> val nx = p.x + (o.x / gx).roundToInt(); val ny = p.y + (o.y / gy).roundToInt(); if (nx != p.x || ny != p.y) desk.floor.change { Grid.move(Grid.fit(it, cols, rows), p.id, nx, ny, cols, rows) } }
                        lift = null
                    }
                    val menu: (Float, Float) -> Unit = { x, y -> desk.popup = Popup(x, y) { close -> PieceMenu(hub, desk, p, close) } }
                    if (p.widget) Box(Modifier.fillMaxSize().padding(5.dp).mouse(over, onRight = menu, drag = drag) { widgetTap(hub, desk, p) }) { Widget(hub, desk, p, ink) }
                    else if (p.folder) Column(Modifier.fillMaxSize().padding(2.dp).wash(over, 14.dp, tone = ink).mouse(over, p.name.ifEmpty { t("Pasta") }, onRight = menu, drag = drag) { desk.popup = Popup(a.x + p.x * gx + gx, a.y + p.y * gy) { close -> FolderPanel(hub, desk, p.id, close) } }.padding(top = 7.dp * k), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
                        Pile(hub, p, 52.dp * k); if (conf.iconNames) Txt(p.name.ifEmpty { t("Pasta") }, Type.small, ink, lines = 1, align = TextAlign.Center)
                    }
                    else { val name = p.name.ifEmpty { faceName(hub, p.what) }; Column(Modifier.fillMaxSize().padding(2.dp).wash(over, 14.dp, tone = ink).mouse(over, name, tip = !conf.iconNames, onRight = menu, drag = drag) { desk.floor.open(p.what) }.padding(top = 7.dp * k, start = 3.dp, end = 3.dp), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
                        Face(hub, p.what, 52.dp * k); if (conf.iconNames) Txt(name, Type.small, ink, lines = 2, align = TextAlign.Center)
                    } }
                }
            }
        }
    }
}

/** O rosto de uma pasta: até quatro dos ícones que estão nela. */
@Composable
private fun Pile(hub: Hub, p: Piece, size: androidx.compose.ui.unit.Dp) = Column(Modifier.size(size).clip(RoundedCornerShape(size * 0.28f)).background(Fg.c.surface.copy(alpha = 0.78f)).border(1.dp, Fg.c.line, RoundedCornerShape(size * 0.28f)).padding(size * 0.12f), Arrangement.SpaceBetween) {
    for (r in 0..1) Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { for (i in 0..1) { val x = p.inside.getOrNull(r * 2 + i); Box(Modifier.size(size * 0.35f)) { if (x != null) Face(hub, x, size * 0.35f) } } }
}

@Composable
private fun FolderPanel(hub: Hub, desk: Desk, id: Int, close: () -> Unit) {
    val p = desk.floor.all.firstOrNull { it.id == id && it.folder } ?: return
    Panel(Modifier.width(372.dp), corner = 24.dp, pad = 14.dp) {
        var name by remember { mutableStateOf(p.name) }
        Input(name, { v -> name = v; desk.floor.edit(id) { it.copy(name = v.take(40)) } }, Modifier.fillMaxWidth(), t("Nome da pasta"), Ic.pencil, style = Type.label)
        Column(Modifier.padding(top = 10.dp), Arrangement.spacedBy(4.dp)) {
            p.inside.chunked(4).forEach { line ->
                Row { line.forEach { x ->
                    val over = rememberOver(); val label = faceName(hub, x)
                    Column(Modifier.size(86.dp, 84.dp).wash(over, 14.dp).mouse(over, label, onRight = { mx, my -> desk.popup = Popup(mx, my) { c -> Panel(Modifier.width(230.dp)) { Item(t("Abrir"), Ic.openOut) { c(); desk.floor.open(x) }; Item(t("Tirar da pasta"), Ic.arrowRight) { c(); desk.floor.change { Grid.takeOut(it, id, x, desk.floor.cols, desk.floor.rows) } } } } }) { close(); desk.floor.open(x) }.padding(6.dp), Arrangement.spacedBy(5.dp), Alignment.CenterHorizontally) { Face(hub, x, 42.dp); Txt(label, Type.small, lines = 2, align = TextAlign.Center) }
                } }
            }
        }
    }
}

@Composable
private fun PieceMenu(hub: Hub, desk: Desk, p: Piece, close: () -> Unit) = Panel(Modifier.width(262.dp)) {
    if (p.widget) {
        val k = Widgets.of(p.what)
        Caption(k?.let { t(it.title) }.orEmpty())
        k?.looks?.forEachIndexed { i, l -> Item(t(l), Ic.palette, on = p.look == i) { close(); desk.floor.edit(p.id) { it.copy(look = i) } } }
        k?.sizes?.forEach { (w, h, label) -> Item(t(label), Ic.frame, on = p.w == w && p.h == h) { close(); desk.floor.change { Grid.grow(it, p.id, w, h, desk.floor.cols, desk.floor.rows) } } }
        Rule()
        Item(t("Tirar da área de trabalho"), Ic.trash, danger = true) { close(); desk.floor.drop(p.id) }
    } else {
        Caption(p.name.ifEmpty { if (p.folder) t("Pasta") else faceName(hub, p.what) })
        if (!p.folder) { Item(t("Abrir"), Ic.openOut) { close(); desk.floor.open(p.what) }; val on = desk.pinned(p.what); Item(if (on) t("Tirar da barra") else t("Manter na barra"), Ic.bookmark, on = on) { close(); desk.pin(p.what, !on) } }
        else Item(t("Desfazer a pasta"), Ic.copy) { close(); desk.floor.change { l -> var n = l.filter { it.id != p.id }; for (x in p.inside) n = Grid.put(n, Piece(0, x, 0, 0), desk.floor.cols, desk.floor.rows) ?: return@change l; n } }
        Rule()
        IconStep(desk)
        Rule()
        Item(t("Tirar da área de trabalho"), Ic.trash, p.what.takeIf { it.startsWith("file:") }?.let { t("O arquivo continua onde está") }, danger = true) { close(); desk.floor.drop(p.id) }
    }
}

/** O tamanho dos ícones, sem sair do menu: cada clique já muda o que está atrás. */
@Composable
fun IconStep(desk: Desk) {
    val now = Fg.conf.desk.iconSize; val steps = ICON_STEPS
    fun to(v: Int?) { if (v != null) desk.edit { it.copy(iconSize = v) } }
    Row(Modifier.fillMaxWidth().padding(start = 11.dp, end = 5.dp, top = 3.dp, bottom = 3.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        Icon(Ic.grid, 18.dp, Fg.c.accent)
        Txt(t("Tamanho dos ícones"), Type.text.copy(fontWeight = Type.label.fontWeight), modifier = Modifier.padding(start = 5.dp).weight(1f), lines = 1)
        Tap(Ic.minus, t("Diminuir os ícones"), 30.dp) { to(steps.lastOrNull { it < now }) }
        Txt("$now%", Type.small, Fg.c.muted, Modifier.width(38.dp), lines = 1, align = TextAlign.Center)
        Tap(Ic.plus, t("Aumentar os ícones"), 30.dp) { to(steps.firstOrNull { it > now }) }
    }
}
val ICON_STEPS = listOf(45, 55, 65, 75, 85, 100, 115, 130, 150, 170)

@Composable
private fun FloorMenu(hub: Hub, desk: Desk, leave: () -> Unit, close: () -> Unit) = Panel(Modifier.width(300.dp)) {
    IconStep(desk)
    Switch(desk.floor.clock, t("Hora na área de trabalho"), glyph = Ic.clock) { on -> desk.floor.clock(on) }
    Rule()
    Item(t("Papel de parede"), Ic.image) { close(); desk.open("prefs", "wall") }
    Item(t("Colocar um widget"), Ic.plus) { close(); desk.open("prefs", "widgets") }
    Item(t("Pasta nova"), Ic.folder) { close(); desk.floor.change { l -> Grid.put(l, Piece(0, "folder", 0, 0), desk.floor.cols, desk.floor.rows) ?: l } }
    Item(t("Pôr os ícones em ordem"), Ic.sort) { close(); desk.floor.change { Grid.tidy(Grid.fit(it, desk.floor.cols, desk.floor.rows), desk.floor.cols, desk.floor.rows) { p -> p.name.ifEmpty { Catalog.of(p.what)?.let { a -> t(a.title) } ?: p.what } } } }
    Switch(desk.conf.fixed, t("Travar no lugar"), glyph = Ic.lock) { on -> desk.edit { it.copy(fixed = on) } }
    Rule()
    Item(t("Organizar janelas"), Ic.layout, enabled = desk.wins.any { !it.small }) { close(); desk.arrange() }
    Item(t("Mostrar ou esconder todas"), Ic.copy, hint = "Ctrl+Alt+D") { close(); desk.bare() }
    Item(t("Capturar a tela"), Ic.frame, hint = "Ctrl+Alt+S") { close(); Snip.begin(hub, desk) }
    Item(t("Alternar claro e escuro"), Ic.sun) { close(); Actions.run(hub, "light") }
    Item(t("Personalizar"), Ic.sliders) { close(); desk.open("prefs") }
    Rule()
    Item(t("Voltar para a TV"), Ic.tv) { close(); leave() }
}

// ---- Papel de parede ----

fun colorOf(wall: String): Color = runCatching { Color(android.graphics.Color.parseColor(wall.substringAfter(':'))) }.getOrDefault(Color(0xFF1C0F08))

/** O papel de parede é uma imagem parada, já no tamanho da tela: depois de pintada, não custa mais nada. */
@Composable
private fun Wall(hub: Hub, desk: Desk) {
    val conf = Fg.conf.desk; val wall = conf.wall
    if (wall.isEmpty()) { val backing = remember { mutableStateOf<Backing?>(null) }; val dark = remember { mutableStateOf(false) }; Backdrop(hub, veiled = false, glow = { null }, backing = backing, darkWall = dark); Dim(conf.wallDim); return }
    if (wall.startsWith("color:")) { Box(Modifier.fillMaxSize().background(colorOf(wall))); return }
    // Duas medidas da mesma foto: a do desenho em movimento e, numa tela de 4K, a que aparece com todos os pontos em repouso.
    val full = LocalContext.current.resources.displayMetrics.widthPixels; val desktop = LocalContext.current as? android.app.Activity; val palco = remember { desktop?.let(Palco::of) }
    val wide = palco?.planned?.takeIf { it > 0 } ?: full
    val pic by produceState<ImageBitmap?>(null, wall, wide) { if (value == null) value = Pictures.of(hub, wall)?.let { Pictures.mini(hub, it) }; value = Pictures.load(hub, wall, wide) ?: value }
    val big by produceState<ImageBitmap?>(null, wall, wide, palco?.crisp) { value = null; if (palco?.crisp == true && wide < full) { kotlinx.coroutines.delay(900); value = Pictures.load(hub, wall, full) } }
    LaunchedEffect(conf.wallEvery, wall) { if (conf.wallEvery > 0 && wall.startsWith("pic:")) { kotlinx.coroutines.delay(conf.wallEvery * 60_000L); Pictures.after(hub, wall)?.let { n -> desk.edit { it.copy(wall = n) } } } }
    Box(Modifier.fillMaxSize().background(Fg.c.deep)) { Spacer(Modifier.fillMaxSize().drawBehind { (big?.takeIf { Palco.whole.value } ?: pic)?.let { cover(it) } }) }
    Dim(conf.wallDim)
}

/** Enche a tela com a foto, sem deformar: sobra o que não couber, igual dos dois lados. */
private fun DrawScope.cover(b: ImageBitmap) {
    val k = max(size.width / b.width, size.height / b.height); val w = size.width / k; val h = size.height / k
    drawImage(b, IntOffset(((b.width - w) / 2).roundToInt(), ((b.height - h) / 2).roundToInt()), IntSize(w.roundToInt().coerceAtMost(b.width), h.roundToInt().coerceAtMost(b.height)), dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()), filterQuality = FilterQuality.Medium)
}

@Composable private fun Dim(v: Int) { if (v > 0) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = v / 100f))) }

