package com.fglauncher.app.desk

import android.content.Context
import android.media.AudioManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.fglauncher.app.Hub
import com.fglauncher.app.core.LightMode
import com.fglauncher.app.core.t
import com.fglauncher.app.system.Actions
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.Backdrop
import com.fglauncher.app.ui.kit.Backing
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Icon
import com.fglauncher.app.ui.kit.Mola
import com.fglauncher.app.ui.kit.Txt
import com.fglauncher.app.ui.rememberClock
import kotlinx.coroutines.delay
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.roundToInt

/** A tela inteira nas medidas da mesa, incluindo o lugar da barra. */
val LocalScreen = staticCompositionLocalOf { Area(0f, 0f, 1230f, 692f) }

/** A mesa inteira: fundo, janelas, barra e o que abre por cima. */
@Composable
fun DeskShell(hub: Hub, desk: Desk, devices: Devices, leave: () -> Unit) {
    val conf = Fg.conf.desk
    val base = LocalDensity.current
    val tips = remember { Tips() }
    CompositionLocalProvider(LocalDensity provides Density(base.density * conf.scale / 100f, base.fontScale), LocalDesk provides desk, LocalTips provides tips, LocalDevices provides devices) {
        // As medidas da mesa contam sempre a partir da esquerda, também nos idiomas que se escrevem da direita para a esquerda.
        BoxWithConstraints(Modifier.fillMaxSize(), AbsoluteAlignment.TopLeft) {
            val whole = Area(0f, 0f, maxWidth.value, maxHeight.value)
            LaunchedEffect(whole, conf.dockHide, conf.dockSide, conf.dockSize, conf.dockLook) { desk.whole = whole; desk.fit(desk.roomOf(whole)); desk.restore() }
            CompositionLocalProvider(LocalScreen provides whole) {
                FloorView(hub, desk, leave)
                Box(Modifier.fillMaxSize().zIndex(if (desk.cinema != null) 5f else 1f), AbsoluteAlignment.TopLeft) {
                    desk.wins.forEach { w -> key(w.id) { WindowFrame(w) } }
                }
                Marks(desk)
                DockBar(hub, desk, leave)
                Overview(desk)
                if (desk.layer == Layer.MENU) Menu(hub, desk, leave)
                desk.popup?.let { p -> key(p) { Loose(p) { if (desk.popup === p) desk.popup = null } } }
                // O teclado da tela ficaria por cima do menu.
                val soft = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current; LaunchedEffect(desk.brief) { if (desk.brief != null) soft?.hide() }
                desk.brief?.let { p -> key(p) { Loose(p, 22f) { if (desk.brief === p) desk.brief = null } } }
                if (desk.cinema != null) Curtain(desk)
                if (!conf.met) Welcome(desk, devices)
                desk.choosing?.let { x -> Box(Modifier.fillMaxSize().zIndex(14f)) { Chooser(hub, desk, x) } }
                Arrived(desk)
                Snapped(hub, desk)
                desk.snip?.let { b -> SnipView(hub, desk, b) }
                Tip(tips)
            }
        }
    }
}

/** O encaixe que vem aí e o contorno de quem está mudando de tamanho. */
@Composable
private fun BoxScope.Marks(desk: Desk) {
    val c = Fg.c
    val spot = remember { mutableStateOf(Area(0f, 0f, 1f, 1f)) }
    val show = remember { Mola(0f, 900f) }
    LaunchedEffect(desk.hint) { val z = desk.hint; if (z != null) { spot.value = Geometry.zone(z, desk.room); show.to(1f) } else show.to(0f) }
    Canvas(Modifier.fillMaxSize().zIndex(6f)) {
        val k = show.value.coerceIn(0f, 1f)
        if (k > 0.01f) {
            val b = spot.value; val m = (1 - k) * 26.dp.toPx(); val r = CornerRadius(14.dp.toPx()); val at = Offset(b.x.dp.toPx() + m, b.y.dp.toPx() + m); val s = Size(b.w.dp.toPx() - 2 * m, b.h.dp.toPx() - 2 * m)
            drawRoundRect(c.accent.copy(alpha = 0.22f * k), at, s, r); drawRoundRect(c.accent.copy(alpha = 0.9f * k), at, s, r, style = Stroke(2.dp.toPx()))
        }
        desk.ghost?.let { b -> val r = CornerRadius(14.dp.toPx()); val at = Offset(b.x.dp.toPx(), b.y.dp.toPx()); val s = Size(b.w.dp.toPx(), b.h.dp.toPx()); drawRoundRect(c.accent.copy(alpha = 0.14f), at, s, r); drawRoundRect(c.accent, at, s, r, style = Stroke(2.4f.dp.toPx())) }
    }
    desk.ghost?.let { b ->
        Box(Modifier.zIndex(7f).align(AbsoluteAlignment.TopLeft).absoluteOffset(b.cx.dp - 60.dp, b.cy.dp - 17.dp).width(120.dp), Alignment.Center) {
            Box(Modifier.background(c.surface, RoundedCornerShape(17.dp)).border(1.dp, c.accent, RoundedCornerShape(17.dp)).padding(horizontal = 14.dp, vertical = 7.dp)) { Txt("${b.w.roundToInt()} × ${(b.h - Geometry.BAR).roundToInt()}", Type.label, lines = 1) }
        }
    }
}

// ---- O que abre por cima ----

/** Põe um menu perto do clique, sempre inteiro dentro da tela. */
@Composable
private fun Loose(p: Popup, z: Float = 20f, close: () -> Unit) {
    val k = remember { Mola(0f, 1_300f) }; LaunchedEffect(Unit) { k.to(1f) }
    Box(Modifier.fillMaxSize().zIndex(z).pointerInput(p) { awaitPointerEventScope { while (true) { val e = awaitPointerEvent(); if (e.type == PointerEventType.Press && e.changes.none { it.isConsumed }) { e.changes.forEach { it.consume() }; close() } } } }) {
        Layout({ p.content(close) }, Modifier.fillMaxSize()) { m, box ->
            val pad = 8.dp.roundToPx()
            val i = m.map { it.measure(Constraints(maxWidth = (box.maxWidth - 2 * pad).coerceAtLeast(0), maxHeight = (box.maxHeight - 2 * pad).coerceAtLeast(0))) }.firstOrNull()
            layout(box.maxWidth, box.maxHeight) {
                if (i == null) return@layout
                val dx = when (p.way) { Way.ABOVE, Way.MIDDLE -> i.width / 2; Way.LEFT -> i.width; else -> 0 }; val dy = when (p.way) { Way.ABOVE -> i.height; Way.RIGHT, Way.LEFT, Way.MIDDLE -> i.height / 2; Way.HERE -> 0 }
                val x = (p.x.dp.roundToPx() - dx).coerceIn(pad, (box.maxWidth - i.width - pad).coerceAtLeast(pad))
                val y = (p.y.dp.roundToPx() - dy).coerceIn(pad, (box.maxHeight - i.height - pad).coerceAtLeast(pad))
                i.placeWithLayer(x, y) { val v = k.value.coerceIn(0f, 1f); alpha = v; compositingStrategy = CompositingStrategy.ModulateAlpha; val far = (1 - v) * 10.dp.toPx(); when (p.way) { Way.ABOVE -> translationY = far; Way.RIGHT -> translationX = -far; Way.LEFT -> translationX = far; else -> translationY = -far } }
            }
        }
    }
}

@Composable
private fun BoxScope.Tip(tips: Tips) {
    val text = tips.text ?: return
    val whole = LocalScreen.current; val c = Fg.c; val side0 = Fg.conf.desk.dockSide
    Layout({ Box(Modifier.background(if (c.dark) c.raised else c.text, RoundedCornerShape(9.dp)).padding(horizontal = 10.dp, vertical = 5.dp)) { Txt(text, Type.small, if (c.dark) c.text else c.base, lines = 1) } }, Modifier.fillMaxSize().zIndex(30f)) { m, box ->
        val i = m[0].measure(Constraints(maxWidth = 360.dp.roundToPx()))
        layout(box.maxWidth, box.maxHeight) {
            val low = tips.y > whole.h - 90f; val mid = ((tips.y + tips.top) / 2).dp.roundToPx() - i.height / 2; val side = side0
            if (side == "left" && tips.x < 80f) return@layout i.place((tips.x + 40f).dp.roundToPx(), mid)
            if (side == "right" && tips.x > whole.w - 80f) return@layout i.place((tips.x - 40f).dp.roundToPx() - i.width, mid)
            i.place((tips.x.dp.roundToPx() - i.width / 2).coerceIn(6, (box.maxWidth - i.width - 6).coerceAtLeast(6)), if (low) tips.top.dp.roundToPx() - i.height - 12.dp.roundToPx() else tips.y.dp.roundToPx() + 6.dp.roundToPx())
        }
    }
}

/** Todas as janelas à vista, inclusive as recolhidas. */
@Composable
private fun Overview(desk: Desk) {
    val on = desk.layer == Layer.OVERVIEW
    val whole = LocalScreen.current
    val list = desk.wins.toList()
    LaunchedEffect(on, list.size, whole) { if (on) { val a = desk.room.let { r -> Area(r.x + 30f, r.y + 26f, r.w - 60f, r.h - 46f) }; val l = list.sortedBy { it.id }; Geometry.overview(l.map { it.box }, a).forEachIndexed { i, b -> desk.thumbs[l[i].id] = b } } }
    if (!on) return
    val c = Fg.c
    Box(Modifier.fillMaxSize().zIndex(0.5f).background(c.deep.copy(alpha = 0.62f)))
    Box(Modifier.fillMaxSize().zIndex(3f).pointerInput(Unit) { awaitPointerEventScope { while (true) { val e = awaitPointerEvent(); if (e.type == PointerEventType.Press && e.changes.none { it.isConsumed }) { e.changes.forEach { it.consume() }; desk.layer = Layer.NONE } } } }, AbsoluteAlignment.TopLeft) {
        if (list.isEmpty()) Box(Modifier.fillMaxSize(), Alignment.Center) { Txt(t("Nenhuma janela aberta"), Type.title, Color.White) }
        list.forEach { w ->
            val b = desk.thumbs[w.id] ?: return@forEach
            key(w.id) {
                val over = rememberOver()
                Box(Modifier.absoluteOffset(b.x.dp - 6.dp, b.y.dp - 32.dp).size(b.w.dp + 12.dp, b.h.dp + 38.dp).drawBehind { val a = over.heat.value; drawRoundRect(c.accent.copy(alpha = if (over.focused) 1f else a), Offset(0f, 26.dp.toPx()), Size(size.width, size.height - 26.dp.toPx()), CornerRadius(16.dp.toPx()), style = Stroke(3.dp.toPx())) }.mouse(over, w.title, onMiddle = { desk.close(w) }) { desk.layer = Layer.NONE; desk.show(w) }) {
                    Row(Modifier.fillMaxWidth().height(28.dp).padding(horizontal = 6.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                        Catalog.of(w.app)?.let { Badge(it.glyph, it.tone, 20.dp) }
                        Txt(w.title, Type.text, Color.White, Modifier.weight(1f), lines = 1)
                        Tap(Ic.x, t("Fechar"), 24.dp, tone = Color.White, hot = c.danger) { desk.close(w) }
                    }
                }
            }
        }
    }
}

/** Em tela cheia, a saída mora no alto da tela, para quem não tem teclado. */
@Composable
private fun BoxScope.Curtain(desk: Desk) {
    var out by remember { mutableStateOf(true) }
    LaunchedEffect(out) { if (out) { delay(2_600); out = false } }
    Box(Modifier.align(Alignment.TopCenter).zIndex(8f).fillMaxWidth(0.5f).height(4.dp).pointerInput(Unit) { awaitPointerEventScope { while (true) { val e = awaitPointerEvent(PointerEventPass.Initial); if (e.type == PointerEventType.Enter || e.type == PointerEventType.Move) out = true } } })
    AnimatedVisibility(out, Modifier.align(Alignment.TopCenter).zIndex(8.5f).padding(top = 10.dp), enter = fadeIn(tween(140)), exit = fadeOut(tween(200))) { Panel(corner = 20.dp, pad = 4.dp) { Word(t("Sair da tela cheia"), Ic.x) { desk.cinema?.let(desk::toggleCinema) } } }
}

/** Tudo o que se pode abrir, com busca. */
@Composable
private fun Menu(hub: Hub, desk: Desk, leave: () -> Unit) {
    val whole = LocalScreen.current; val c = Fg.c; val devices = LocalDevices.current
    var ask by remember { mutableStateOf("") }
    val field = remember { FocusRequester() }
    val activity = LocalContext.current as? android.app.Activity
    // Com teclado, já se pode escrever. Sem ele, pedir o foco abriria o teclado da TV por cima de tudo.
    LaunchedEffect(Unit) { desk.seek = ""; if (devices.typed) { delay(60); runCatching { field.requestFocus() } } }
    LaunchedEffect(desk.seek) { if (desk.seek.isNotEmpty()) { runCatching { field.requestFocus() }; delay(40); val s = desk.seek; desk.seek = ""; activity?.let { com.fglauncher.app.mouse.Quill.write(it, s) } } }
    val apps by hub.apps.all.collectAsState()
    val plain = remember(ask) { fold(ask) }
    val mine = Catalog.all.filter { !it.hidden && (plain.isEmpty() || plain in fold(t(it.title))) }
    val tv = apps.filter { it.pkg != hub.app.packageName && it.pkg !in Fg.conf.hidden && (plain.isEmpty() || plain in fold(it.label)) }.sortedBy { fold(it.label) }
    val links = if (plain.isEmpty()) emptyList() else Links.all(Fg.conf.desk).filter { plain in fold(t(it.name)) }.take(6)
    fun first() { when { ask.isBlank() -> Unit; mine.isNotEmpty() -> desk.launch(mine[0].id); tv.isNotEmpty() -> desk.launch("app:" + tv[0].pkg); else -> { desk.layer = Layer.NONE; desk.open("browser", ask) } } }
    Box(Modifier.fillMaxSize().zIndex(12f).pointerInput(Unit) { awaitPointerEventScope { while (true) { val e = awaitPointerEvent(); if (e.type == PointerEventType.Press && e.changes.none { it.isConsumed }) { e.changes.forEach { it.consume() }; desk.layer = Layer.NONE } } } }) {
        val k = remember { Mola(0f, 900f, 0.92f) }; LaunchedEffect(Unit) { k.to(1f) }
        val side = Fg.conf.desk.dockSide; val out = (desk.thick + 12f).dp
        Panel(Modifier.align(when (side) { "left" -> AbsoluteAlignment.CenterLeft; "right" -> AbsoluteAlignment.CenterRight; else -> Alignment.BottomCenter }).absolutePadding(left = if (side == "left") out else 0.dp, right = if (side == "right") out else 0.dp, bottom = if (side == "bottom") out else 0.dp).size(700.dp.coerceAtMost((whole.w - 40).dp), 500.dp.coerceAtMost((whole.h - desk.thick - 30).dp)).graphicsLayer { val v = k.value; alpha = v.coerceIn(0f, 1f); translationY = (1 - v) * 40.dp.toPx() }, corner = 24.dp, pad = 16.dp) {
            Input(ask, { ask = it }, Modifier.fillMaxWidth().height(40.dp), t("Procurar aplicativos, sites ou qualquer coisa"), Ic.search, field, Type.label) { first() }
            Spacer(Modifier.height(10.dp))
            val state = rememberLazyGridState()
            LazyVerticalGrid(GridCells.Fixed(6), Modifier.weight(1f).fillMaxWidth().thumb(state), state, verticalArrangement = Arrangement.spacedBy(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (mine.isNotEmpty()) { item(span = { GridItemSpan(6) }) { Caption(t("Na mesa")) }; items(mine, key = { it.id }) { a -> Tile(hub, desk, a.id, t(a.title)) } }
                if (links.isNotEmpty()) { item(span = { GridItemSpan(6) }) { Caption(t("Na internet")) }; items(links, key = { "l" + it.url }) { l -> Tile(hub, desk, "web:" + l.url, t(l.name)) } }
                if (tv.isNotEmpty()) { item(span = { GridItemSpan(6) }) { Caption(t("Aplicativos da TV, em tela cheia")) }; items(tv, key = { it.pkg }) { a -> Tile(hub, desk, "app:" + a.pkg, a.label) } }
                if (ask.isNotBlank()) item(span = { GridItemSpan(6) }) { Item(t("Procurar \"{0}\" na internet", ask), Ic.globe) { desk.layer = Layer.NONE; desk.open("browser", ask) } }
            }
            Rule()
            Row(Modifier.fillMaxWidth().padding(top = 3.dp), Arrangement.spacedBy(8.dp)) {
                Word(t("Voltar para a TV"), Ic.tv) { leave() }
                Spacer(Modifier.weight(1f))
                Word(t("Personalizar"), Ic.sliders) { desk.launch("prefs") }
                Word(t("Como usar"), Ic.info) { desk.launch("help") }
            }
        }
    }
}

@Composable
private fun Tile(hub: Hub, desk: Desk, id: String, name: String) {
    val over = rememberOver()
    Column(Modifier.fillMaxWidth().height(100.dp).wash(over, 14.dp).mouse(over, name, onRight = { x, y -> desk.popup = Popup(x, y) { close -> TileMenu(desk, id, close) } }) { desk.launch(id) }.padding(horizontal = 3.dp, vertical = 8.dp), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
        Face(hub, id, 44.dp)
        Txt(name, Type.small, lines = 2, align = TextAlign.Center)
    }
}

@Composable
private fun TileMenu(desk: Desk, id: String, close: () -> Unit) = Panel(Modifier.width(240.dp)) {
    Item(t("Abrir"), Ic.openOut) { close(); desk.launch(id) }
    val on = desk.pinned(id)
    Item(if (on) t("Tirar da barra") else t("Manter na barra"), Ic.bookmark, on = on) { close(); desk.pin(id, !on) }
}

/** Sem acento e em minúsculas, para a busca não depender disso. */
fun fold(s: String): String = java.text.Normalizer.normalize(s.trim().lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")

/** Na primeira vez, o essencial em quatro linhas. */
@Composable
private fun Welcome(desk: Desk, devices: Devices) {
    val c = Fg.c
    Box(Modifier.fillMaxSize().zIndex(15f).background(c.deep.copy(alpha = 0.6f)).pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } } }, Alignment.Center) {
        Panel(Modifier.width(560.dp), corner = 26.dp, pad = 28.dp) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) { Badge(Ic.bean, c.accent, 48.dp); Column { Txt(t("Modo desktop"), Type.title); Txt(t("A TV como um computador simples"), Type.text, c.muted) } }
            Spacer(Modifier.height(16.dp))
            listOf(
                Triple(Ic.pointer, t("Controle remoto"), t("As setas movem o ponteiro e OK clica. Segure OK para rolar, arrastar ou usar o botão direito.")),
                Triple(Ic.usb, t("Mouse e teclado"), if (devices.mice.isEmpty() && devices.boards.isEmpty()) t("Ligue o adaptador USB ou o Bluetooth na TV. Funciona na hora.") else devices.summary()),
                Triple(Ic.phone, t("Celular ou tablet"), t("O botão do celular, na barra, transforma a tela dele em trackpad.")),
                Triple(Ic.house, t("Botão Início"), t("Volta para a tela da TV. As janelas ficam esperando.")),
            ).forEach { (g, a, b) -> Row(Modifier.padding(vertical = 7.dp), Arrangement.spacedBy(16.dp)) { Icon(g, 24.dp, c.accent); Column { Txt(a, Type.label); Txt(b, Type.text, c.muted) } } }
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), Arrangement.End) { Word(t("Começar"), Ic.check, primary = true) { desk.edit { it.copy(met = true) } } }
        }
    }
}

/** Um pendrive acabou de ser ligado: um convite discreto, que some sozinho. */
@Composable
private fun BoxScope.Arrived(desk: Desk) {
    val v = desk.drives.fresh ?: return
    LaunchedEffect(v) { delay(9_000); if (desk.drives.fresh === v) desk.drives.fresh = null }
    Box(Modifier.align(Alignment.TopEnd).zIndex(11f).padding(14.dp)) {
        Panel(Modifier.width(330.dp), pad = 14.dp) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Icon(Ic.usb, 26.dp, Fg.c.accent, true); Column(Modifier.weight(1f)) { Txt(v.name, Type.label, lines = 1); Txt(t("{0} livres de {1}", heft(v.free), heft(v.total)), Type.small, Fg.c.muted, lines = 1) }; Tap(Ic.x, t("Fechar"), 26.dp) { desk.drives.fresh = null } }
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), Arrangement.End) { Word(t("Ver arquivos"), Ic.folder, primary = true) { desk.drives.fresh = null; desk.open("files", v.root.path) } }
        }
    }
}
