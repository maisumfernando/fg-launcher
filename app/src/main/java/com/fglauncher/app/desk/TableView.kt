package com.fglauncher.app.desk

import android.util.TypedValue
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.fglauncher.app.Hub
import com.fglauncher.app.core.I18n
import com.fglauncher.app.core.t
import com.fglauncher.app.table.Block
import com.fglauncher.app.table.Err
import com.fglauncher.app.table.Look
import com.fglauncher.app.table.Papers
import com.fglauncher.app.table.Shape
import com.fglauncher.app.table.Spot
import com.fglauncher.app.table.Style
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Txt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date
import kotlin.math.abs

/** A planilha da mesa: sem conta, sem internet, com contas em português e cópia em Excel, PDF ou csv. */
@Composable
fun TableView(hub: Hub, w: Win) {
    val desk = LocalDesk.current; val c = Fg.c
    val b = remember(w) { (w.own as? Board) ?: Board(hub, desk, w).also { w.own = it } }
    var side by remember { mutableStateOf(false) }
    fun keep() { b.end(); desk.popup = Popup(w.side(w.w - 330, 320f), w.y + 80) { close -> SaveTable(hub, b, close) } }
    LaunchedEffect(w.arg) {
        val a = w.arg
        if (a.isNotEmpty() && a == b.file.path) return@LaunchedEffect
        val f = File(a.removePrefix("file:"))
        when {
            a.isEmpty() -> withContext(Dispatchers.IO) { b.trays.list().firstOrNull() }?.let { b.open(it.file) } ?: b.fresh()
            f.parentFile == b.trays.folder && f.exists() -> b.open(f)
            f.exists() -> { val x = withContext(Dispatchers.IO) { runCatching { check(f.length() < 24L shl 20); Papers.read(f.name, f.readBytes(), b.locale).also(b::fit) }.getOrNull() }; if (x == null) { hub.toast(t("Este arquivo não pôde ser lido")); b.fresh() } else b.fresh(x, f.nameWithoutExtension, f.path) }
            else -> b.fresh()
        }
    }
    DisposableEffect(w) {
        w.closing = { b.flush().also { if (it && Board.held?.table in b.book.tables) Board.held = null } }
        w.backwards = { if (b.edit != null) { b.end(); true } else false }
        w.keys = { e -> val ctrl = e.isCtrlPressed && !e.isAltPressed; if (ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_S) { keep(); true } else if (ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_O) { side = !side; true } else b.key(e) }
        onDispose { b.flush(); w.closing = null; w.keys = null; w.backwards = null; b.slot = null }
    }
    // O campo escondido segura o foco enquanto a janela está na frente, para a primeira letra já cair na casa escolhida.
    val calm = desk.active === w && desk.layer == Layer.NONE && desk.popup == null && desk.brief == null && desk.choosing == null && b.naming < 0
    LaunchedEffect(calm, b.file) { if (calm) { delay(60); b.slot?.requestFocus() } else if (desk.layer != Layer.NONE) b.slot?.clearFocus() }
    Row(Modifier.fillMaxSize()) {
        if (side && w.w > 560) Column(Modifier.width(184.dp).fillMaxHeight().background(c.deep.copy(alpha = if (c.dark) 0.35f else 0.05f)).padding(8.dp)) {
            val scope = rememberCoroutineScope(); val rows by androidx.compose.runtime.produceState(emptyList<Trays.Row>(), b.turn) { value = withContext(Dispatchers.IO) { b.trays.list() } }
            Word(t("Planilha nova"), Ic.plus, modifier = Modifier.fillMaxWidth()) { b.fresh(); b.slot?.requestFocus() }
            Spacer(Modifier.height(8.dp))
            val state = rememberLazyListState(); val day = remember { DateFormat.getDateInstance(DateFormat.MEDIUM, I18n.locale) }
            LazyColumn(Modifier.weight(1f).thumb(state), state, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                items(rows, key = { it.file.name }) { r -> Item(r.name.ifEmpty { t("Planilha nova") }, detail = day.format(Date(r.time)), on = r.file == b.file, onRight = { x, y -> desk.popup = Popup(x, y) { close -> TrayMenu(desk, b, r, scope, close) } }) { scope.launch { b.open(r.file) } } }
            }
        }
        Column(Modifier.weight(1f).fillMaxHeight()) {
            TableTools(desk, w, b, { side = !side }, ::keep)
            if (b.source.isNotEmpty()) Row(Modifier.fillMaxWidth().background(c.accent.copy(alpha = 0.12f)).padding(horizontal = 12.dp, vertical = 5.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                val f = File(b.source); Txt(if (b.lost) t("Cópia de {0}. Gráficos e imagens do original não aparecem aqui.", f.name) else t("Cópia de {0}, guardada na TV.", f.name), Type.small, modifier = Modifier.weight(1f), lines = 2)
                if (!b.lost && f.extension.lowercase() in setOf("xlsx", "csv")) Word(t("Guardar no arquivo")) { b.end(); val x = b.book.twin(); val i = b.on; writeBack(hub, f) { o -> writeTable(b, x, i, f.extension.lowercase(), o) } }
            }
            // A casa ativa e o que há nela, por inteiro.
            Row(Modifier.fillMaxWidth().height(30.dp).padding(horizontal = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                val place by remember(b) { derivedStateOf { b.tick; b.edit?.let { Spot.name(it.r, it.c) } ?: b.sel.let { if (it.rows == Spot.ROWS || it.cols == Spot.COLS) Spot.name(b.r, b.c) else it.name } } }
                val line by remember(b) { derivedStateOf { b.tick; b.line } }
                Box(Modifier.width(78.dp).fillMaxHeight().padding(vertical = 3.dp).background(c.raised.copy(alpha = 0.6f), RoundedCornerShape(8.dp)), Alignment.Center) { Txt(place, Type.small, lines = 1) }
                val over = rememberOver()
                Box(Modifier.weight(1f).fillMaxHeight().padding(vertical = 3.dp).wash(over, 8.dp, rest = c.raised.copy(alpha = 0.35f)).pointerHoverIcon(PointerIcon.Text).mouse(over, t("Escrever nesta casa")) { b.begin(); b.slot?.ask() }.padding(horizontal = 10.dp), Alignment.CenterStart) { Txt(line, Type.small, lines = 1) }
            }
            Sheets(hub, desk, w, b, Modifier.weight(1f).fillMaxWidth())
            Foot(desk, b)
        }
    }
}

/** A folha: o desenho, o mouse e o campo em que se escreve. */
@Composable
private fun Sheets(hub: Hub, desk: Desk, w: Win, b: Board, modifier: Modifier) {
    val c = Fg.c; val d = LocalDensity.current; val font = d.fontScale
    val grid = remember(b) { Ruled(b) }
    val inks = remember(c) { Inks(c.surface.toArgb(), c.raised.toArgb(), c.line.copy(alpha = if (c.dark) 0.55f else 0.8f).toArgb(), c.text.toArgb(), c.muted.toArgb(), c.accent.toArgb(), c.danger.toArgb(), c.dark) }
    remember(b, font) { b.row = 24f * maxOf(1f, font); b.pen.textSize = 13f * font; b.redraw() }
    var pull by remember { mutableStateOf<Block?>(null) }
    var edge by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope();
    val host = androidx.activity.compose.LocalActivity.current as? DesktopActivity
    val icon = remember(edge) { if (edge) PointerIcon(android.view.PointerIcon.TYPE_HORIZONTAL_DOUBLE_ARROW) else PointerIcon.Default }
    Box(modifier.clipToBounds().onGloballyPositioned { b.where = it }.onSizeChanged { b.vw = (it.width / d.density - Board.SIDE).coerceAtLeast(40f); b.vh = (it.height / d.density - Board.HEAD).coerceAtLeast(30f); b.redraw() }) {
        Box(Modifier.fillMaxSize().pointerHoverIcon(icon).drawBehind { b.tick; b.roll; drawIntoCanvas { grid.draw(it.nativeCanvas, size.width, size.height, density, 13f * font * density, inks, pull) } }
            .pointerInput(b) {
                var act = Doing.NOTHING; var last = 0L; var spotted = -1; var col = 0; var wide = 0f; var from = Offset.Zero; var again = false; var from2: Block? = null; var push: Job? = null; var right = false
                // Onde o ponteiro está, em pontos da folha, sem a rolagem.
                fun row(y: Float) = b.rowAt((y - Board.HEAD + b.sy).coerceAtLeast(0f))
                fun column(x: Float) = b.colAt((x - Board.SIDE + b.sx).coerceAtLeast(0f))
                /** A coluna cuja borda direita está sob o ponteiro, ou -1. */
                fun border(x: Float, y: Float): Int { if (y >= Board.HEAD || x < Board.SIDE) return -1; val q = column(x); val a = Board.SIDE + b.left(q) - b.sx; return if (a + b.width(q) - x < 5f) q else if (x - a < 5f && q > 0) q - 1 else -1 }
                fun handle(x: Float, y: Float): Boolean { val s = b.sel; if (b.edit != null || s.rows == Spot.ROWS || s.cols == Spot.COLS) return false; return abs(x - (Board.SIDE + b.left(s.c2 + 1) - b.sx)) < 6f && abs(y - (Board.HEAD + (s.r2 + 1) * b.row - b.sy)) < 6f }
                fun drag(x: Float, y: Float) { val r = row(y); val q = column(x)
                    when (act) {
                        Doing.CELLS -> { if (r != b.r2 || q != b.c2) again = false; b.reach(r, q) }; Doing.COLUMNS -> b.reach(Spot.ROWS - 1, q); Doing.ROWS -> b.reach(r, Spot.COLS - 1)
                        Doing.WIDTH -> b.widen(col, wide + x - from.x)
                        Doing.AIM -> if (b.mark?.let { it.r2 != r || it.c2 != q || !it.one } != false) b.aim(r, q, true)
                        Doing.PULL -> { val s = from2!!; val down = if (r > s.r2) r - s.r2 else if (r < s.r1) s.r1 - r else 0; val over = if (q > s.c2) q - s.c2 else if (q < s.c1) s.c1 - q else 0; pull = if (down == 0 && over == 0) s else if (down * b.row >= over * 60f) Block(minOf(r, s.r1), s.c1, maxOf(r, s.r2), s.c2) else Block(s.r1, minOf(q, s.c1), s.r2, maxOf(q, s.c2)) }
                        Doing.NOTHING -> Unit
                    } }
                awaitPointerEventScope { while (true) {
                    val e = awaitPointerEvent(); val p = e.changes.first(); val x = p.position.x / density; val y = p.position.y / density
                    when (e.type) {
                        PointerEventType.Scroll -> { p.consume(); val s = p.scrollDelta; if (e.keyboardModifiers.isShiftPressed) b.scroll(s.y * b.row * 3, 0f) else b.scroll(s.x * b.row * 3, s.y * b.row * 3) }
                        PointerEventType.Press -> if (!p.isConsumed) {
                            p.consume(); right = e.buttons.isSecondaryPressed; b.slot?.let { v -> if (!v.hasFocus()) { v.requestFocus(); v.post { if (!v.hasFocus() && b.naming < 0) v.requestFocus() } } }
                            if (right) continue
                            val shift = e.keyboardModifiers.isShiftPressed; val r = row(y); val q = column(x); val k = Spot.key(r, q); val twice = p.uptimeMillis - last < 420 && spotted == k; last = p.uptimeMillis; spotted = k; from = Offset(x, y); again = false
                            val line = border(x, y)
                            when {
                                line >= 0 -> { b.end(); if (twice) { b.fit(line); b.changed() } else { act = Doing.WIDTH; col = line; wide = b.width(line) } }
                                x < Board.SIDE && y < Board.HEAD -> { b.end(); b.pick(Block(0, 0, Spot.ROWS - 1, Spot.COLS - 1), false) }
                                y < Board.HEAD -> if (b.aims()) b.aim(0, q, false, Spot.ROWS - 1 to q) else { b.end(); if (shift) b.reach(Spot.ROWS - 1, q) else b.pick(Block(0, q, Spot.ROWS - 1, q), false); act = Doing.COLUMNS }
                                x < Board.SIDE -> if (b.aims()) b.aim(r, 0, false, r to Spot.COLS - 1) else { b.end(); if (shift) b.reach(r, Spot.COLS - 1) else b.pick(Block(r, 0, r, Spot.COLS - 1), false); act = Doing.ROWS }
                                handle(x, y) -> { act = Doing.PULL; from2 = b.sel; pull = b.sel }
                                b.aims() -> { b.aim(r, q); act = Doing.AIM }
                                else -> { b.end(); val same = b.sel.one && b.r == r && b.c == q; if (twice && !shift) { b.begin(); b.slot?.ask() } else { if (shift) b.reach(r, q) else b.go(r, q); act = Doing.CELLS; again = same && !shift && host?.held != true } }
                            }
                            // Arrastar para fora da folha faz ela andar.
                            if (act == Doing.CELLS || act == Doing.AIM || act == Doing.PULL || act == Doing.COLUMNS || act == Doing.ROWS) { push?.cancel(); push = scope.launch { while (true) { delay(70); val gx = from.x; val gy = from.y; val dx = if (gx > Board.SIDE + b.vw - 2) 40f else if (gx < Board.SIDE && act != Doing.ROWS) -40f else 0f; val dy = if (gy > Board.HEAD + b.vh - 2) b.row else if (gy < Board.HEAD && act != Doing.COLUMNS) -b.row else 0f; if (dx != 0f || dy != 0f) { b.scroll(dx, dy); drag(gx, gy) } } } }
                        }
                        PointerEventType.Release -> {
                            push?.cancel(); push = null
                            if (right) { right = false; p.consume(); val r = row(y); val q = column(x); val s = b.sel
                                if (y < Board.HEAD) { if (s.rows != Spot.ROWS || q !in s.c1..s.c2) { b.end(); b.pick(Block(0, q, Spot.ROWS - 1, q), false) } } else if (x < Board.SIDE) { if (s.cols != Spot.COLS || r !in s.r1..s.r2) { b.end(); b.pick(Block(r, 0, r, Spot.COLS - 1), false) } } else if (!s.has(r, q)) { b.end(); b.go(r, q) } else b.end()
                                host?.spot()?.let { at -> desk.brief = Popup(at.first, at.second) { close -> CellMenu(b, close) } } }
                            else if (act != Doing.NOTHING) { p.consume(); when (act) { Doing.PULL -> { val z = pull; pull = null; if (z != null) b.fill(z) }; Doing.WIDTH -> if (b.width(col) != wide) b.changed(); Doing.CELLS -> if (again) { b.begin(); b.slot?.ask() }; else -> Unit }; act = Doing.NOTHING }
                        }
                        in GOING -> if (act != Doing.NOTHING) { p.consume(); if (act != Doing.WIDTH) from = Offset(x, y); drag(x, y) } else { val on = e.type != PointerEventType.Exit && border(x, y) >= 0; if (on != edge) edge = on }
                    }
                } }
            })
        Box(Modifier.fillMaxSize().absolutePadding(left = Board.SIDE.dp, top = Board.HEAD.dp).clipToBounds()) {
            val ink = (if (c.dark) c.text else Color(Ruled.DARK)).toArgb(); val back = c.surface.toArgb(); val light = c.accent.copy(alpha = 0.35f).toArgb(); val tint = c.accent.toArgb()
            AndroidView({ ctx -> Slot(ctx, b).also { s -> b.slot = s; if (b.edit != null) s.put(b.text); if (desk.active === w) s.requestFocus()
                s.onMenu = { host?.spot()?.let { (x, y) -> desk.brief = Popup(x, y) { close -> fun act(id: Int) { s.requestFocus(); s.onTextContextMenuItem(id) }; EditMenu(s.selectionStart != s.selectionEnd, s.length() > 0, close = close, cut = { act(android.R.id.cut) }, copy = { act(android.R.id.copy) }, paste = { act(android.R.id.paste) }, all = { act(android.R.id.selectAll) }) } } } } },
                Modifier.graphicsLayer { alpha = if (b.edit != null && b.edit?.sheet == b.on) 1f else 0f }.layout { m, box ->
                    val e = b.edit; if (e != null) { b.tick; b.roll }; val shown = e != null && e.sheet == b.on
                    val i = m.measure(if (shown) Constraints.fixed((b.slotWide * density - 2 * density).toInt().coerceAtLeast(1), (b.row * density - 2 * density).toInt()) else Constraints.fixed(2, 2))
                    layout(box.maxWidth, box.maxHeight) { if (e != null && shown) i.place(((b.left(e.c) - b.sx + 1) * density).toInt(), ((e.r * b.row - b.sy + 1) * density).toInt()) else i.place(0, 0) }
                }) { s -> s.setTextColor(ink); s.setBackgroundColor(back); s.highlightColor = light; s.setTextSize(TypedValue.COMPLEX_UNIT_PX, 13f * font * d.density); val pad = (5 * d.density).toInt(); s.setPadding(pad, 0, pad, 0); if (android.os.Build.VERSION.SDK_INT >= 29) s.textCursorDrawable?.mutate()?.let { it.setTint(tint); s.textCursorDrawable = it } }
            // Os nomes das contas, enquanto se escreve um deles.
            if (b.words.isNotEmpty()) Box(Modifier.layout { m, box -> b.tick; b.roll; val i = m.measure(Constraints(maxWidth = box.maxWidth, maxHeight = box.maxHeight)); layout(box.maxWidth, box.maxHeight) { val e = b.edit ?: return@layout; val x = ((b.left(e.c) - b.sx) * density).toInt().coerceIn(0, (box.maxWidth - i.width).coerceAtLeast(0)); val y = ((e.r + 1) * b.row - b.sy + 4) * density; i.place(x, if (y + i.height <= box.maxHeight) y.toInt() else ((e.r * b.row - b.sy - 4) * density - i.height).toInt().coerceAtLeast(0)) } }) {
                Panel(Modifier.width(210.dp), corner = 12.dp, pad = 5.dp) { b.words.forEachIndexed { i, n -> Item(n, hint = if (i == 0) "Tab" else null) { b.take(n) } } }
            }
        }
    }
    @Suppress("UNUSED_EXPRESSION") hub
}
private enum class Doing { NOTHING, CELLS, COLUMNS, ROWS, WIDTH, PULL, AIM }

/** O rodapé: as folhas, a soma do que está escolhido e o que deu errado numa conta, em palavras. */
@Composable
private fun Foot(desk: Desk, b: Board) {
    val c = Fg.c
    Row(Modifier.fillMaxWidth().height(32.dp).padding(start = 8.dp, end = 18.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        val names by remember(b) { derivedStateOf { b.tick; b.book.tables.map { it.name } } }
        Row(Modifier.weight(1f), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) { Row(Modifier.weight(1f, fill = false).horizontalScroll(rememberScrollState()), Arrangement.spacedBy(3.dp), Alignment.CenterVertically) {
            names.forEachIndexed { i, n ->
                if (b.naming == i) { var s by remember { mutableStateOf(n) }; val ask = remember { androidx.compose.ui.focus.FocusRequester() }; LaunchedEffect(Unit) { runCatching { ask.requestFocus() } }; fun done() { b.naming = -1; b.nameSheet(i, s); b.slot?.requestFocus() }
                    Input(s, { s = it }, Modifier.width(150.dp).height(27.dp), requester = ask, style = Type.small, end = { Tap(Ic.check, t("Guardar"), 20.dp) { done() } }) { done() } }
                else { val over = rememberOver(); val on = i == b.on
                    Box(Modifier.height(25.dp).wash(over, 8.dp, on).mouse(over, n, onDouble = { b.end(); b.naming = i }, onRight = { x, y -> desk.popup = Popup(x, y, Way.ABOVE) { close -> SheetMenu(b, i, close) { b.end(); b.naming = i } } }) { b.turn(i) }.padding(horizontal = 11.dp), Alignment.Center) { Txt(n, Type.small, if (on) c.accent else c.muted, lines = 1) } }
            }
        }
        Tap(Ic.plus, t("Folha nova"), 25.dp) { b.addSheet() } }
        val wrong by remember(b) { derivedStateOf { b.tick; if (b.edit == null) (b.value(b.r, b.c) as? Err)?.s else null } }
        val gist by remember(b) { derivedStateOf { b.tick; if (b.edit != null || b.sel.one) null else b.work.gist(b.table, b.sel) } }
        val g = gist
        if (wrong != null) Txt(why(wrong!!), Type.small, c.danger, lines = 1)
        else if (g != null && g.first > 0) { val n = { x: Double -> Look.number(x, Style.shape(b.style).let { if (it == Shape.MONEY) it else Shape.NUMBER }, -1, b.locale) }; Txt(if (g.second > 0) t("Soma: {0}   Média: {1}   Quantidade: {2}", n(g.third), n(g.third / g.second), g.first) else t("Quantidade: {0}", g.first), Type.small, c.text, lines = 1) }
        else Txt(if (b.saved) t("Guardado na TV") else t("Guardando"), Type.small, c.muted, lines = 1)
    }
}

/** O que cada erro quer dizer, para quem nunca usou uma planilha. */
@Composable
private fun why(e: String) = when (e) {
    "#DIV/0!" -> t("A conta divide por zero ou por uma casa vazia"); "#NAME?" -> t("A conta tem um nome ou sinal desconhecido"); "#REF!" -> t("A conta usa uma casa que não existe mais")
    "#VALUE!" -> t("A conta usa um texto no lugar de um número"); "#N/A" -> t("O valor procurado não foi encontrado"); "#CYCLE!" -> t("A conta depende dela mesma"); else -> t("O resultado não cabe ou não existe")
}

@Composable
private fun TableTools(desk: Desk, w: Win, b: Board, list: () -> Unit, keep: () -> Unit) {
    val c = Fg.c; val pt = I18n.current.tag.startsWith("pt")
    val s by remember(b) { derivedStateOf { b.tick; b.style } }; val shape = Style.shape(s)
    val can by remember(b) { derivedStateOf { b.tick; b.work.canUndo to b.work.canRedo } }
    @Composable fun mark(text: String, name: String, on: Boolean = false, bold: Boolean = false, lean: Boolean = false, act: () -> Unit) { val over = rememberOver(); Box(Modifier.size(if (text.length > 2) 34.dp else 28.dp, 28.dp).wash(over, 8.dp, on).mouse(over, name, tip = true, onClick = act), Alignment.Center) { Txt(text, Type.small.copy(fontWeight = FontWeight(if (bold) 800 else 600), fontStyle = if (lean) FontStyle.Italic else null), if (on) c.accent else c.text, lines = 1) } }
    fun shape(x: Shape) { val off = shape == x; b.paint { Style.digits(Style.shape(it, if (off) Shape.AUTO else x), if (off) -1 else if (x == Shape.MONEY) 2 else -1) } }
    fun digits(by: Int) { val now = Style.digits(s).let { if (it >= 0) it else b.shown(b.r, b.c).let { v -> val dot = java.text.DecimalFormatSymbols.getInstance(b.locale).decimalSeparator; if (dot in v) v.substringAfterLast(dot).count(Char::isDigit) else 0 } }; b.paint { Style.digits(it, (now + by).coerceIn(0, 6)) } }
    Row(Modifier.fillMaxWidth().height(42.dp).padding(horizontal = 8.dp), Arrangement.spacedBy(2.dp), Alignment.CenterVertically) {
        Tap(Ic.list, t("Minhas planilhas")) { list() }
        Tap(Ic.undo, t("Desfazer"), 28.dp, enabled = can.first) { b.undo() }
        if (w.w > 620) Box(Modifier.graphicsLayer { scaleX = -1f }) { Tap(Ic.undo, t("Refazer"), 28.dp, enabled = can.second) { b.redo() } }
        Spacer(Modifier.width(4.dp))
        mark(if (pt) "N" else "B", t("Negrito"), s and Style.BOLD != 0, bold = true) { b.toggle(Style.BOLD) }
        mark("I", t("Itálico"), s and Style.ITALIC != 0, lean = true) { b.toggle(Style.ITALIC) }
        Swatch(desk, w, b, Style.fill(s))
        if (w.w > 760) listOf(1 to t("À esquerda"), 2 to t("No centro"), 3 to t("À direita")).forEach { (i, n) -> Aligned(i, n, Style.side(s) == i) { b.paint { Style.side(it, if (Style.side(s) == i) 0 else i) } } }
        Spacer(Modifier.width(4.dp))
        mark(Look.money(b.locale).take(3), t("Dinheiro"), shape == Shape.MONEY) { shape(Shape.MONEY) }
        mark("%", t("Porcentagem"), shape == Shape.PERCENT) { shape(Shape.PERCENT) }
        if (w.w > 700) { val dot = b.tongue.dot; mark("${dot}0", t("Menos casas decimais")) { digits(-1) }; mark("${dot}00", t("Mais casas decimais")) { digits(1) } }
        Spacer(Modifier.width(4.dp))
        Word("Σ", on = false) { b.end(); desk.popup = Popup(w.side((w.w * 0.5f).coerceAtMost(430f), 230f), w.y + 80) { close -> Panel(Modifier.width(230.dp)) { listOf("SUM" to t("Soma"), "AVERAGE" to t("Média"), "COUNT" to t("Quantidade"), "MAX" to t("Maior"), "MIN" to t("Menor")).forEach { (n, x) -> Item(x, hint = if (n == "SUM") "Alt+=" else null) { close(); b.total(n) } } } } }
        Tap(Ic.sort, t("Ordenar"), 28.dp) { b.end(); desk.popup = Popup(w.side((w.w * 0.5f).coerceAtMost(470f), 250f), w.y + 80) { close -> Panel(Modifier.width(250.dp)) { Item(t("Do menor para o maior, de A a Z"), Ic.down) { close(); b.sort(true) }; Item(t("Do maior para o menor, de Z a A"), Ic.up) { close(); b.sort(false) } } } }
        Spacer(Modifier.weight(1f))
        if (w.w > 720) Word(t("Guardar cópia"), Ic.download, primary = true, onClick = keep) else Tap(Ic.download, t("Guardar cópia"), tone = c.accent, onClick = keep)
    }
}

@Composable
private fun Aligned(way: Int, name: String, on: Boolean, act: () -> Unit) { val over = rememberOver(); val c = Fg.c
    Box(Modifier.size(28.dp).wash(over, 8.dp, on).mouse(over, name, tip = true, onClick = act), Alignment.Center) { Box(Modifier.size(15.dp, 12.dp).drawBehind { for (i in 0..3) { val l = if (i % 2 == 0) size.width else size.width * 0.62f; val x = when (way) { 2 -> (size.width - l) / 2; 3 -> size.width - l; else -> 0f }; val y = size.height * i / 3f; drawLine(if (on) c.accent else c.text, Offset(x, y), Offset(x + l, y), 1.6f.dp.toPx()) } }) }
}

/** A cor de fundo das casas. */
@Composable
private fun Swatch(desk: Desk, w: Win, b: Board, now: Int) {
    val over = rememberOver(); val c = Fg.c
    @Composable fun dot(i: Int, size: Int) = Box(Modifier.size(size.dp).background(if (i == 0) Color.Transparent else Color(Ruled.tint(i, c.dark)), CircleShape).border(1.4f.dp, if (i == now) c.accent else c.muted.copy(alpha = 0.7f), CircleShape))
    Box(Modifier.size(28.dp).wash(over, 8.dp).mouse(over, t("Cor de fundo"), tip = true) { b.end(); desk.popup = Popup(w.side(150f, 196f), w.y + 80) { close -> Panel(Modifier.width(196.dp)) { for (l in listOf(0..3, 4..7)) Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly) { l.forEach { i -> val o = rememberOver(); Box(Modifier.size(40.dp).wash(o, 10.dp).mouse(o, if (i == 0) t("Sem cor") else null, tip = i == 0) { close(); b.paint { Style.fill(it, i) } }, Alignment.Center) { dot(i, 24) } } } } } }, Alignment.Center) { dot(now, 16) }
}

@Composable
private fun CellMenu(b: Board, close: () -> Unit) {
    val s = b.sel; val rows = s.cols == Spot.COLS; val cols = s.rows == Spot.ROWS; val all = rows && cols
    fun go(f: () -> Unit) { close(); f() }
    Panel(Modifier.width(262.dp)) {
        Item(t("Recortar"), Ic.scissors, hint = "Ctrl+X") { go { b.copy(true) } }
        Item(t("Copiar"), Ic.copy, hint = "Ctrl+C") { go { b.copy() } }
        Item(t("Colar"), Ic.clipboard, hint = "Ctrl+V") { go { b.paste() } }
        if (Board.held != null) Item(t("Colar só os valores"), Ic.clipboard, hint = "Ctrl+Shift+V") { go { b.paste(true) } }
        if (!all) Rule()
        if (!cols) { Item(if (s.rows == 1) t("Pôr linha acima") else t("Pôr {0} linhas acima", s.rows), Ic.plus) { go { b.grow(true, true) } }; Item(if (s.rows == 1) t("Tirar a linha") else t("Tirar {0} linhas", s.rows), Ic.minus) { go { b.grow(true, false) } } }
        if (!rows) { Item(if (s.cols == 1) t("Pôr coluna antes") else t("Pôr {0} colunas antes", s.cols), Ic.plus) { go { b.grow(false, true) } }; Item(if (s.cols == 1) t("Tirar a coluna") else t("Tirar {0} colunas", s.cols), Ic.minus) { go { b.grow(false, false) } } }
        if (cols && !all) Item(t("Ajustar a largura"), Ic.swap) { go { for (i in s.c1..s.c2) b.fit(i); b.changed() } }
        Rule()
        Item(t("Ordenar por esta coluna"), Ic.sort, enabled = !rows) { go { b.sort(true) } }
        Item(t("Limpar"), Ic.trash, hint = "Delete") { go { b.wipe() } }
    }
}

@Composable
private fun SheetMenu(b: Board, i: Int, close: () -> Unit, name: () -> Unit) {
    var sure by remember { mutableStateOf(false) }
    Panel(Modifier.width(230.dp)) {
        Item(t("Mudar o nome"), Ic.pencil) { close(); name() }
        Item(if (sure) t("Clique de novo para apagar") else t("Apagar a folha"), Ic.trash, danger = true, enabled = b.book.tables.size > 1) { if (!sure) sure = true else { close(); b.dropSheet(i) } }
    }
}

@Composable
private fun TrayMenu(desk: Desk, b: Board, r: Trays.Row, scope: kotlinx.coroutines.CoroutineScope, close: () -> Unit) {
    var sure by remember { mutableStateOf(false) }; val name = r.name.ifEmpty { t("Planilha nova") }
    Panel(Modifier.width(260.dp)) {
        Caption(name)
        Item(t("Abrir em outra janela"), Ic.openOut) { close(); desk.open("table", r.file.path, fresh = true) }
        Item(t("Pôr na área de trabalho"), Ic.layout) { close(); desk.floor.put("table:${r.file.path}", name) }
        Item(if (sure) t("Clique de novo para apagar") else t("Apagar"), Ic.trash, danger = true) { if (!sure) sure = true else { close(); if (b.file == r.file) { b.end(); b.saved = true }; r.file.delete(); if (b.file == r.file) scope.launch { withContext(Dispatchers.IO) { b.trays.list().firstOrNull() }?.let { b.open(it.file) } ?: b.fresh() } else b.turn++ } }
    }
}

@Composable
private fun SaveTable(hub: Hub, b: Board, close: () -> Unit) = SavePanel(hub, b.title.ifEmpty { t("Planilha") }, listOf("xlsx" to "Excel", "pdf" to "PDF", "csv" to "CSV"), close, { b.name = it; b.changed() }) { val x = b.book.twin(); val i = b.on; { kind, o -> writeTable(b, x, i, kind, o) } }

private fun writeTable(b: Board, x: com.fglauncher.app.table.Book, i: Int, kind: String, o: java.io.OutputStream) { when (kind) { "xlsx" -> Papers.xlsx(x, b.locale, o); "pdf" -> Ruled.pdf(x, b.tongue, b.locale, o); else -> o.write(("\uFEFF" + Papers.csv(x, i, b.locale, b.tongue)).toByteArray()) } }
