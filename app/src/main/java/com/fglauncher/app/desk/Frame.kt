package com.fglauncher.app.desk

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.BiasAbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.fglauncher.app.Hub
import com.fglauncher.app.core.t
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Icon
import com.fglauncher.app.ui.kit.LocalSolid
import com.fglauncher.app.ui.kit.Txt
import kotlin.math.roundToInt

/** A folga em volta da janela onde se pega para mudar o tamanho: um ponteiro movido pelo controle precisa de alvo largo. */
private const val EDGE = 8f

/**
 * Uma janela: barra com o nome e os três botões, bordas que se puxam e o conteúdo. A posição e o tamanho são lidos só na
 * hora de medir e de pôr no lugar, então arrastar uma janela não refaz nada do que está nela.
 */
@Composable
fun WindowFrame(w: Win) {
    val desk = LocalDesk.current
    val info = remember(w.app) { Catalog.of(w.app) } ?: return
    val c = Fg.c
    val active = desk.active === w
    val full = desk.cinema === w
    val whole = LocalScreen.current
    // Recolhida, a janela continua viva, mas sai do desenho.
    val gone by remember(w) { derivedStateOf { w.small && w.fold.value > 0.985f && desk.lift.value < 0.01f } }
    val held = remember { booleanArrayOf(false) }
    val corner = if (full || w.zone == Zone.FULL) 0.dp else Fg.conf.desk.corner.dp
    Box(
        Modifier.zIndex(if (full) 9_000_000f else desk.order(w).toFloat()).layout { m, _ ->
            val b = if (full) whole else w.box
            val e = if (full) 0f else EDGE
            val pw = ((b.w + 2 * e) * density).roundToInt(); val ph = ((b.h + 2 * e) * density).roundToInt()
            val p = m.measure(Constraints.fixed(pw.coerceAtLeast(1), ph.coerceAtLeast(1)))
            layout(p.width, p.height) {
                if (gone) return@layout
                val bx = if (full) whole.x else w.x; val by = if (full) whole.y else w.y
                p.placeWithLayer(((bx - e) * density).roundToInt(), ((by - e) * density).roundToInt()) {
                    var s = if (full) b else w.seen()
                    val f = w.fold.value; val r = w.rise.value.coerceIn(0f, 1.2f)
                    if (f > 0f) desk.spots[w.app]?.let { (sx, sy) ->
                        // Escorre para o ícone da barra: estreita primeiro na largura, depois some.
                        val tw = 46f; val th = 34f
                        s = Area(s.x + (sx - tw / 2 - s.x) * f, s.y + (sy - th / 2 - s.y) * f, s.w + (tw - s.w) * f, s.h + (th - s.h) * f)
                    }
                    val o = if (full) 0f else desk.lift.value; var seen = (1f - f * f).coerceIn(0f, 1f)
                    if (o > 0.001f) desk.thumbs[w.id]?.let { m -> if (f > 0.5f) s = m; s = Area(s.x + (m.x - s.x) * o, s.y + (m.y - s.y) * o, s.w + (m.w - s.w) * o, s.h + (m.h - s.h) * o); seen += (1f - seen) * o }
                    transformOrigin = TransformOrigin(0f, 0f)
                    val g = 0.93f + 0.07f * r
                    val kx = s.w / b.w * g; val ky = s.h / b.h * g
                    scaleX = kx; scaleY = ky
                    translationX = (s.x - bx + e * (1 - kx) + s.w * (1 - g) / 2) * density; translationY = (s.y - by + e * (1 - ky) + s.h * (1 - g) / 2) * density
                    alpha = (r * 1.4f).coerceIn(0f, 1f) * seen
                }
            }
        },
    ) {
        Column(
            Modifier.fillMaxSize().padding(if (full) 0.dp else EDGE.dp)
                .graphicsLayer { shadowElevation = (if (full) 0 else if (active) 20 else 8).dp.toPx(); shape = RoundedCornerShape(corner); clip = true }
                .background(c.surface)
                .then(if (corner > 0.dp) Modifier.border(1.dp, if (active) lerp(c.line, c.accent, 0.55f) else c.line.copy(alpha = 0.8f), RoundedCornerShape(corner)) else Modifier)
                // Qualquer clique dentro da janela a traz para a frente, inclusive o que cai numa página da internet.
                .pointerInput(w) { awaitPointerEventScope { while (true) { val e = awaitPointerEvent(PointerEventPass.Initial); if (e.type == PointerEventType.Press && desk.active !== w) desk.show(w) } } },
        ) {
            if (!full) TitleBar(w, info, active)
            Box(Modifier.fillMaxWidth().weight(1f).clipToBounds().onFocusChanged { held[0] = it.hasFocus }.focusGroup()) {
                // Quem recebe as teclas quando a janela vem para a frente e nada nela pede texto: assim o teclado da tela não abre sozinho.
                Box(Modifier.size(1.dp).focusRequester(w.focus).focusable())
                val d = LocalDensity.current
                val zoomed = remember(d, w.zoom, w.app) { if (w.zoom == 100 || w.own is Tabs || w.app == "pdf") d else Density(d.density * w.zoom / 100f, d.fontScale) }
                CompositionLocalProvider(LocalWin provides w, LocalDensity provides zoomed, LocalSolid provides true) { WindowContent(w) }
            }
        }
        if (!full && w.zone != Zone.FULL) Grips(w)
    }
    val host = androidx.activity.compose.LocalActivity.current
    LaunchedEffect(active) {
        if (active && !w.small && !held[0]) runCatching { w.focus.requestFocus() }
        // Quem escrevia noutra janela deixou o teclado da tela aberto: aqui ele só cobriria o que se quer ver.
        if (active && host != null) { kotlinx.coroutines.delay(250); if (!com.fglauncher.app.mouse.Quill.waiting(host)) host.getSystemService(android.view.inputmethod.InputMethodManager::class.java).hideSoftInputFromWindow(host.window.decorView.windowToken, 0) }
    }
}

@Composable
private fun TitleBar(w: Win, info: AppInfo, active: Boolean) {
    val desk = LocalDesk.current
    val c = Fg.c
    val back = if (active) lerp(c.surface, c.accent, if (c.dark) 0.13f else 0.20f) else c.surface
    Row(Modifier.fillMaxWidth().height(Geometry.BAR.dp).background(back).moves(w), verticalAlignment = Alignment.CenterVertically) {
        val head = headOf(w)
        if (head != null) Box(Modifier.weight(1f).fillMaxHeight(), Alignment.CenterStart) { CompositionLocalProvider(LocalWin provides w) { head() } }
        else Row(Modifier.weight(1f).padding(start = 12.dp), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) {
            Icon(info.glyph, 16.dp, if (active) c.accent else c.muted, true)
            Txt(w.title.ifEmpty { t(info.title) }, Type.text.copy(fontWeight = Type.label.fontWeight), if (active) c.text else c.muted, lines = 1)
        }
        if (w.pinned) Icon(Ic.bookmark, 14.dp, c.accent, true, Modifier.padding(horizontal = 4.dp))
        Row(Modifier.padding(horizontal = 5.dp), Arrangement.spacedBy(2.dp)) {
            val tone = if (active) c.text else c.muted
            Tap(Ic.minus, t("Minimizar"), tone = tone) { desk.minimize(w) }
            WindowButton(w, tone)
            Tap(Ic.x, t("Fechar"), tone = tone, hot = c.danger) { desk.close(w) }
        }
    }
}

/** Maximizar e restaurar. O botão direito abre os encaixes, como parar o ponteiro nele no Windows. */
@Composable
private fun WindowButton(w: Win, tone: Color) {
    val desk = LocalDesk.current
    val over = rememberOver(); val c = Fg.c; val max = w.zone == Zone.FULL
    Box(Modifier.size(30.dp).wash(over, 9.dp).mouse(over, if (max) t("Restaurar") else t("Maximizar"), tip = true, onRight = { x, y -> desk.popup = Popup(x, y) { close -> SizeMenu(w, close) } }) { desk.maximize(w) }, Alignment.Center) {
        Canvas(Modifier.size(13.dp)) {
            val s = androidx.compose.ui.graphics.drawscope.Stroke(1.5f.dp.toPx()); val r = androidx.compose.ui.geometry.CornerRadius(2.5f.dp.toPx()); val hue = lerp(tone, c.text, over.heat.value.coerceIn(0f, 1f))
            if (!max) drawRoundRect(hue, style = s, cornerRadius = r)
            else { val k = size.width * 0.72f; drawRoundRect(hue, Offset(0f, size.height - k), androidx.compose.ui.geometry.Size(k, k), r, style = s); drawPath(androidx.compose.ui.graphics.Path().apply { moveTo(size.width * 0.34f, 0f); lineTo(size.width, 0f); lineTo(size.width, size.height * 0.66f) }, hue, style = s) }
        }
    }
}

/**
 * Arrastar pela barra de título. Encostar na borda da tela mostra o encaixe; o clique duplo maximiza; o botão direito abre o
 * menu da janela.
 */
@Composable
private fun Modifier.moves(w: Win): Modifier {
    val desk = LocalDesk.current
    val spot = remember { arrayOfNulls<LayoutCoordinates>(1) }
    return onGloballyPositioned { spot[0] = it }.pointerInput(w) {
        awaitPointerEventScope {
            var grab: Offset? = null; var from = Offset.Zero; var moving = false; var last = 0L; var where = Offset.Zero
            fun root(p: Offset) = spot[0]?.takeIf { it.isAttached }?.localToRoot(p)?.let { Offset(it.x / density, it.y / density) } ?: p
            while (true) {
                val e = awaitPointerEvent(); val p = e.changes.first()
                when (e.type) {
                    PointerEventType.Press -> if (!p.isConsumed) {
                        p.consume(); where = root(p.position)
                        if (e.buttons.isSecondaryPressed) { val at = where; desk.popup = Popup(at.x, at.y) { close -> WindowMenu(w, close) } }
                        else { grab = where; from = Offset(w.x, w.y); moving = false }
                    }
                    in GOING -> grab?.let { g ->
                        p.consume(); where = root(p.position)
                        if (!moving && (where - g).getDistance() > 6f) {
                            moving = true
                            // Uma janela encaixada volta ao tamanho dela, e a barra continua sob o ponteiro.
                            if (w.zone != Zone.FREE) { val part = ((g.x - w.x) / w.w).coerceIn(0f, 1f); val b = w.back; w.zone = Zone.FREE; val n = Area(where.x - b.w * part, (where.y - Geometry.BAR / 2).coerceAtLeast(desk.room.y), b.w, b.h); w.glide(n); from = Offset(n.x, n.y); grab = where }
                        }
                        if (moving) {
                            val b = Geometry.keep(Area(from.x + where.x - grab!!.x, from.y + where.y - grab!!.y, w.w, w.h), desk.room)
                            w.x = b.x; w.y = b.y
                            desk.hint = Geometry.snap(where.x, where.y, reach(desk)).takeIf { it != Zone.FREE }
                        }
                    }
                    PointerEventType.Release -> if (grab != null) {
                        p.consume(); grab = null
                        val z = desk.hint; desk.hint = null
                        if (moving) { if (z != null) desk.place(w, z) else { w.back = w.box; desk.save() } }
                        else if (p.uptimeMillis - last < 420) { last = 0; desk.maximize(w) } else last = p.uptimeMillis
                        moving = false
                    }
                }
            }
        }
    }
}

/** As bordas que encaixam são as da tela, e não as da mesa: a de baixo fica atrás da barra. */
private fun reach(desk: Desk) = desk.room.let { Area(it.x - Geometry.GAP, it.y - Geometry.GAP, it.w + 2 * Geometry.GAP, it.h + Geometry.GAP) }

/** As oito alças. Enquanto se puxa, só um contorno muda, com a medida no meio; o conteúdo é refeito uma vez, ao soltar. */
@Composable
private fun BoxScope.Grips(w: Win) {
    val ctx = LocalContext.current
    val icons = remember { listOf(android.view.PointerIcon.TYPE_HORIZONTAL_DOUBLE_ARROW, android.view.PointerIcon.TYPE_VERTICAL_DOUBLE_ARROW, android.view.PointerIcon.TYPE_TOP_LEFT_DIAGONAL_DOUBLE_ARROW, android.view.PointerIcon.TYPE_TOP_RIGHT_DIAGONAL_DOUBLE_ARROW).map { PointerIcon(android.view.PointerIcon.getSystemIcon(ctx, it)) } }
    val thick = (EDGE + 3).dp; val nook = 20.dp
    @Composable fun grip(edge: Int, x: Float, y: Float, icon: PointerIcon, size: Modifier) = Box(Modifier.align(BiasAbsoluteAlignment(x, y)).then(size).pointerHoverIcon(icon, true).pulls(w, edge))
    with(Geometry) {
        grip(L, -1f, 0f, icons[0], Modifier.width(thick).fillMaxHeight().padding(vertical = nook)); grip(R, 1f, 0f, icons[0], Modifier.width(thick).fillMaxHeight().padding(vertical = nook))
        grip(T, 0f, -1f, icons[1], Modifier.height(EDGE.dp).fillMaxWidth().padding(horizontal = nook)); grip(B, 0f, 1f, icons[1], Modifier.height(thick).fillMaxWidth().padding(horizontal = nook))
        grip(L or T, -1f, -1f, icons[2], Modifier.size(14.dp)); grip(R or B, 1f, 1f, icons[2], Modifier.size(nook))
        grip(R or T, 1f, -1f, icons[3], Modifier.size(11.dp)); grip(L or B, -1f, 1f, icons[3], Modifier.size(nook))
    }
    // O cantinho riscado, para quem procura onde pegar.
    val tone = Fg.c.muted.copy(alpha = 0.7f)
    Canvas(Modifier.align(AbsoluteAlignment.BottomRight).padding((EDGE + 5).dp).size(8.dp)) { for (i in 0..1) { val k = size.width * (i * 0.5f); drawLine(tone, Offset(size.width, k), Offset(k, size.height), 1.4f.dp.toPx(), androidx.compose.ui.graphics.StrokeCap.Round) } }
}

@Composable
private fun Modifier.pulls(w: Win, edge: Int): Modifier {
    val desk = LocalDesk.current
    val spot = remember { arrayOfNulls<LayoutCoordinates>(1) }
    return onGloballyPositioned { spot[0] = it }.pointerInput(w, edge) {
        awaitPointerEventScope {
            var grab: Offset? = null; var from = w.box
            fun root(p: Offset) = spot[0]?.takeIf { it.isAttached }?.localToRoot(p)?.let { Offset(it.x / density, it.y / density) } ?: p
            while (true) {
                val e = awaitPointerEvent(); val p = e.changes.first()
                when (e.type) {
                    PointerEventType.Press -> if (!e.buttons.isSecondaryPressed) { p.consume(); desk.show(w); grab = root(p.position); from = w.box; desk.ghost = from }
                    in GOING -> grab?.let { g -> p.consume(); val at = root(p.position); desk.ghost = Geometry.resize(from, edge, at.x - g.x, at.y - g.y, desk.room, w.shape) }
                    PointerEventType.Release -> if (grab != null) { p.consume(); grab = null; desk.ghost?.let { b -> desk.ghost = null; if (!b.near(from)) { w.zone = Zone.FREE; w.back = b; w.glide(b); desk.save() } } }
                }
            }
        }
    }
}

// ---- Menus da janela ----

/** Todos os tamanhos prontos: a tela inteira, metades, quartos, terços e o meio. */
@Composable
fun SizeMenu(w: Win, close: () -> Unit) {
    val desk = LocalDesk.current
    Panel(Modifier.width(272.dp)) {
        Caption(t("Tamanho e lugar"))
        listOf(listOf(Zone.FULL, Zone.LEFT, Zone.RIGHT, Zone.MIDDLE), listOf(Zone.TOP_LEFT, Zone.TOP_RIGHT, Zone.BOTTOM_LEFT, Zone.BOTTOM_RIGHT), listOf(Zone.THIRD_LEFT, Zone.THIRD_MIDDLE, Zone.THIRD_RIGHT, Zone.TOP)).forEach { line ->
            Row(Modifier.padding(horizontal = 6.dp, vertical = 3.dp), Arrangement.spacedBy(6.dp)) { line.forEach { z -> ZoneChip(z, w.zone == z) { close(); if (z == Zone.MIDDLE) desk.center(w) else desk.place(w, z) } } }
        }
        Rule()
        Caption(t("Proporção"))
        Row(Modifier.padding(horizontal = 6.dp), Arrangement.spacedBy(3.dp)) {
            listOf(Shape.ANY to t("Livre"), Shape.WIDE to "16:9", Shape.CLASSIC to "4:3", Shape.SQUARE to "1:1", Shape.TALL to "9:16", Shape.PAGE to "A4").forEach { (s, label) ->
                val over = rememberOver(); val on = w.shape == s
                Box(Modifier.wash(over, 8.dp, on).mouse(over, label) { close(); desk.shape(w, s) }.padding(horizontal = 6.dp, vertical = 6.dp)) { Txt(label, Type.small, if (on) Fg.c.accent else Fg.c.text, lines = 1) }
            }
        }
    }
}

@Composable
private fun ZoneChip(z: Zone, on: Boolean, onClick: () -> Unit) {
    val over = rememberOver(); val c = Fg.c
    Canvas(Modifier.size(56.dp, 36.dp).wash(over, 8.dp, on).mouse(over, nameOf(z), tip = true, onClick = onClick).padding(5.dp)) {
        val a = Area(0f, 0f, size.width, size.height); val g = 2.dp.toPx(); val r = androidx.compose.ui.geometry.CornerRadius(3.dp.toPx())
        drawRoundRect(c.line.copy(alpha = 0.55f), cornerRadius = r)
        val b = Geometry.zone(z, a, g)
        drawRoundRect(lerp(c.muted, c.accent, if (on) 1f else over.heat.value.coerceIn(0f, 1f)), Offset(b.x, b.y), androidx.compose.ui.geometry.Size(b.w, b.h), r)
    }
}

@Composable
private fun nameOf(z: Zone) = when (z) {
    Zone.FULL -> t("Tela toda"); Zone.LEFT -> t("Metade esquerda"); Zone.RIGHT -> t("Metade direita"); Zone.TOP -> t("Metade de cima"); Zone.BOTTOM -> t("Metade de baixo")
    Zone.TOP_LEFT -> t("Canto de cima, à esquerda"); Zone.TOP_RIGHT -> t("Canto de cima, à direita"); Zone.BOTTOM_LEFT -> t("Canto de baixo, à esquerda"); Zone.BOTTOM_RIGHT -> t("Canto de baixo, à direita")
    Zone.THIRD_LEFT -> t("Terço da esquerda"); Zone.THIRD_MIDDLE -> t("Terço do meio"); Zone.THIRD_RIGHT -> t("Terço da direita"); Zone.MIDDLE, Zone.FREE -> t("No meio, tamanho normal")
}

@Composable
fun WindowMenu(w: Win, close: () -> Unit) {
    val desk = LocalDesk.current; val hub = Hub.get(LocalContext.current)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Panel(Modifier.width(272.dp)) {
            Item(t("Tela cheia, sem barras"), Ic.monitorPlay, hint = "F11") { close(); desk.toggleCinema(w) }
            Item(if (w.pinned) t("Soltar da frente") else t("Manter na frente das outras"), Ic.bookmark, on = w.pinned) { close(); w.pinned = !w.pinned; desk.show(w) }
            if (Catalog.of(w.app)?.many == true) Item(t("Nova janela"), Ic.plus) { close(); desk.open(w.app, fresh = true) }
            Zoomer(w)
            Item(t("Capturar esta janela"), Ic.frame) { close(); Snip.begin(hub, desk, w) }
            Rule()
            Item(t("Minimizar"), Ic.minus) { close(); desk.minimize(w) }
            Item(t("Fechar"), Ic.x, hint = "Alt+F4", danger = true) { close(); desk.close(w) }
        }
        SizeMenu(w, close)
    }
}

/** O tamanho do que está dentro da janela, sem mexer na janela. */
@Composable
fun Zoomer(w: Win) = Row(Modifier.fillMaxWidth().padding(horizontal = 11.dp, vertical = 3.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
    Icon(Ic.zoomIn, 18.dp, Fg.c.accent)
    Txt(t("Tamanho do conteúdo"), Type.text, modifier = Modifier.weight(1f).padding(start = 5.dp), lines = 1)
    Tap(Ic.minus, t("Diminuir"), 26.dp, enabled = w.zoom > 50) { w.size(-1) }
    Txt("${w.zoom}%", Type.small, lines = 1)
    Tap(Ic.plus, t("Aumentar"), 26.dp, enabled = w.zoom < 300) { w.size(1) }
}

private val STEPS = listOf(50, 67, 80, 90, 100, 110, 125, 150, 175, 200, 250, 300)
fun zoomStep(now: Int, by: Int): Int = if (by > 0) STEPS.firstOrNull { it > now } ?: 300 else STEPS.lastOrNull { it < now } ?: 50
