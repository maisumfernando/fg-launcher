package com.fglauncher.app.desk

import android.view.KeyEvent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.fglauncher.app.Hub
import com.fglauncher.app.core.t
import com.fglauncher.app.files.FileKind
import com.fglauncher.app.pdf.PagesView
import com.fglauncher.app.pdf.Reader
import com.fglauncher.app.pdf.Reading
import com.fglauncher.app.pdf.Trouble
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.kit.Busy
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Icon
import com.fglauncher.app.ui.kit.Meter
import com.fglauncher.app.ui.kit.Txt
import kotlinx.coroutines.delay
import java.io.File

/** O leitor de PDF da mesa. Sem um arquivo, mostra o que a pessoa estava lendo e o que há para ler. */
@Composable
fun PdfView(hub: Hub, w: Win) {
    if (w.arg.isEmpty()) return PdfShelf(hub, w)
    var part by remember(w.arg) { mutableFloatStateOf(0f) }; var trouble by remember(w.arg) { mutableStateOf<Trouble?>(null) }
    val reader by produceState((w.own as? Reader)?.takeIf { it.origin.path == w.arg }, w.arg) {
        val old = w.own as? Reader; if (old != null && old.origin.path == w.arg) { value = old; return@produceState }
        value = null; w.own = null; old?.close(); val f = File(w.arg); w.title = f.name
        val o = Reader.open(hub, f) { part = it }; trouble = o.trouble; w.own = o.reader; value = o.reader
    }
    val r = reader
    if (r != null) return Document(hub, w, r)
    Box(Modifier.fillMaxSize(), Alignment.Center) {
        when (trouble) {
            Trouble.LOCKED -> Hollow(Ic.lock, t("Este PDF pede uma senha"), t("O leitor ainda não abre PDFs com senha.")) { Word(t("Abrir com outro aplicativo"), Ic.openOut) { hub.files.openWith(File(w.arg)) } }
            Trouble.GONE -> Hollow(Ic.usb, t("O arquivo não está mais aqui"), t("Se ele está num pendrive, ligue o pendrive e abra de novo.")) { Word(t("Meus documentos"), Ic.file) { w.arg = "" } }
            Trouble.BROKEN -> Hollow(Ic.pdf, t("Este PDF não abriu"), t("Ele pode estar incompleto.")) { Word(t("Abrir com outro aplicativo"), Ic.openOut) { hub.files.openWith(File(w.arg)) } }
            null -> { Busy(); LaunchedEffect(w.arg) { delay(700) }; if (part in 0.01f..0.99f) Meter(part, Modifier.padding(top = 80.dp).width(180.dp)) }
        }
    }
}

private enum class Aside { NONE, PAGES, TOPICS, MARKS }

@Composable
private fun Document(hub: Hub, w: Win, r: Reader) {
    val desk = LocalDesk.current; val c = Fg.c; val full = desk.cinema === w
    var aside by remember(r) { mutableStateOf(Aside.NONE) }
    var finding by remember(r) { mutableStateOf(false) }; var writing by remember { mutableStateOf(false) }
    var low by remember { mutableStateOf(false) }
    // O tamanho pode ser mudado também de fora: pela roda do controle e pelas teclas da mesa.
    LaunchedEffect(r, w.zoom) { if (w.zoom != 100 || !r.whole) { if (r.whole && w.zoom == ZOOM_PAGE) return@LaunchedEffect; if (w.zoom != r.zoom) r.zoomTo(w.zoom) } }
    LaunchedEffect(r) { w.zoom = r.zoom }
    LaunchedEffect(r.zoom) { w.zoom = r.zoom }
    LaunchedEffect(r) { if (r.resumed) hub.toast(t("Continuando na página {0}", r.page + 1)) }
    DisposableEffect(w, r) {
        w.keys = { e -> keys(e, r, writing, { finding = true }, { desk.toggleCinema(w) }) { ask(desk, w, r) } }
        var spread = 1f
        w.pinch = { f -> spread *= f; val z = (r.zoom * spread).toInt(); if (kotlin.math.abs(z - r.zoom) >= 2) { r.zoomTo(z); spread = 1f }; true }
        w.backwards = { if (finding) { finding = false; r.stopFinding(); true } else if (aside != Aside.NONE) { aside = Aside.NONE; true } else false }
        onDispose { w.keys = null; w.pinch = null; w.backwards = null }
    }
    Column(Modifier.fillMaxSize()) {
        if (!full) Tools(hub, w, r, aside, { aside = it }, finding) { finding = !finding; if (!finding) r.stopFinding() }
        if (finding && !full) FindBar(r, { writing = it }) { finding = false; r.stopFinding() }
        Row(Modifier.weight(1f).fillMaxWidth()) {
            if (aside != Aside.NONE && !full) Side(r, aside, { aside = it }) { r.go(it) }
            Box(Modifier.weight(1f).fillMaxHeight().background(if (c.dark || r.dark) c.deep else c.raised).pointerInput(r) {
                awaitPointerEventScope {
                    var from: Offset? = null
                    while (true) {
                        val e = awaitPointerEvent(PointerEventPass.Initial); val p = e.changes.first()
                        when (e.type) {
                            // Ctrl e a rodinha aproximam para onde o ponteiro está.
                            PointerEventType.Scroll -> if (e.keyboardModifiers.isCtrlPressed) { p.consume(); val z = r.zoom * (if (p.scrollDelta.y > 0) 0.9f else 1.112f); r.zoomTo(z.toInt() + if (p.scrollDelta.y > 0) 0 else 1, p.position.x, p.position.y) }
                            PointerEventType.Press -> if (e.buttons.isPrimaryPressed) from = p.position
                            PointerEventType.Move -> { low = p.position.y > size.height - 96.dp.toPx(); from?.let { f -> r.drag(p.position.x - f.x, p.position.y - f.y); from = p.position } }
                            PointerEventType.Release -> from = null
                            PointerEventType.Exit -> { from = null; low = false }
                        }
                    }
                }
            }) {
                PagesView(r, Modifier.fillMaxSize().thumb(r.listState))
                if (full) Floating(r, low) { desk.toggleCinema(w) }
            }
        }
    }
}

private const val ZOOM_PAGE = 100

private fun keys(e: KeyEvent, r: Reader, writing: Boolean, find: () -> Unit, full: () -> Unit, go: () -> Unit): Boolean {
    if (e.isCtrlPressed) { when (e.keyCode) { KeyEvent.KEYCODE_F -> find(); KeyEvent.KEYCODE_G -> go(); KeyEvent.KEYCODE_R -> r.rotate(if (e.isShiftPressed) -1 else 1); KeyEvent.KEYCODE_D -> r.mark(); KeyEvent.KEYCODE_PLUS, KeyEvent.KEYCODE_EQUALS, KeyEvent.KEYCODE_NUMPAD_ADD -> r.step(1); KeyEvent.KEYCODE_MINUS, KeyEvent.KEYCODE_NUMPAD_SUBTRACT -> r.step(-1); KeyEvent.KEYCODE_0 -> r.fitWidth(); else -> return false }; return true }
    if (writing) return false
    when (e.keyCode) {
        KeyEvent.KEYCODE_PAGE_DOWN -> r.glide(0.9f); KeyEvent.KEYCODE_PAGE_UP -> r.glide(-0.9f)
        KeyEvent.KEYCODE_SPACE -> r.glide(if (e.isShiftPressed) -0.9f else 0.9f)
        KeyEvent.KEYCODE_DPAD_DOWN -> r.glide(0.14f); KeyEvent.KEYCODE_DPAD_UP -> r.glide(-0.14f)
        KeyEvent.KEYCODE_DPAD_RIGHT -> if (r.spills) r.pan(0.2f) else r.turnPage(1); KeyEvent.KEYCODE_DPAD_LEFT -> if (r.spills) r.pan(-0.2f) else r.turnPage(-1)
        KeyEvent.KEYCODE_MOVE_HOME -> r.go(0); KeyEvent.KEYCODE_MOVE_END -> r.go(r.count - 1)
        KeyEvent.KEYCODE_F3 -> r.next(if (e.isShiftPressed) -1 else 1)
        KeyEvent.KEYCODE_F5 -> full()
        else -> return false
    }
    return true
}

/** Pergunta para que página ir. */
private fun ask(desk: Desk, w: Win, r: Reader) {
    desk.popup = Popup(w.x + w.w / 2 - 120, w.y + 78) { close ->
        Panel(Modifier.width(240.dp)) {
            var n by remember { mutableStateOf("") }; val at = remember { FocusRequester() }; LaunchedEffect(Unit) { runCatching { at.requestFocus() } }
            fun go() { n.toIntOrNull()?.let { r.go(it - 1) }; close() }
            Caption(t("Ir para a página, de 1 a {0}", r.count))
            Row(Modifier.padding(6.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Input(n, { v -> n = v.filter(Char::isDigit).take(5) }, Modifier.weight(1f), "${r.page + 1}", requester = at, number = true) { go() }; Word(t("Ir"), primary = true) { go() } }
        }
    }
}

@Composable
private fun Tools(hub: Hub, w: Win, r: Reader, aside: Aside, onAside: (Aside) -> Unit, finding: Boolean, onFind: () -> Unit) {
    val desk = LocalDesk.current; val wide = w.w
    Row(Modifier.fillMaxWidth().height(40.dp).padding(horizontal = 8.dp), Arrangement.spacedBy(3.dp), Alignment.CenterVertically) {
        Tap(Ic.sidebar, t("Páginas, sumário e marcas"), on = aside != Aside.NONE) { onAside(if (aside != Aside.NONE) Aside.NONE else if (!r.topics.isNullOrEmpty()) Aside.TOPICS else Aside.PAGES) }
        Spacer(Modifier.width(4.dp))
        Tap(Ic.minus, t("Diminuir")) { r.step(-1) }
        Word(if (r.whole) t("Folha") else "${r.zoom}%") { desk.popup = Popup(w.x + 40, w.y + 78) { close -> Panel(Modifier.width(230.dp)) { Item(t("Largura da janela"), Ic.space, on = !r.whole && r.zoom == 100) { close(); r.fitWidth() }; Item(t("Folha inteira"), Ic.file, on = r.whole) { close(); r.fitPage() }; Rule(); for (z in listOf(50, 75, 125, 150, 200, 300)) Item("$z%", on = !r.whole && r.zoom == z) { close(); r.zoomTo(z) } } } }
        Tap(Ic.plus, t("Aumentar")) { r.step(1) }
        if (wide > 560) { Spacer(Modifier.width(4.dp)); Tap(Ic.refresh, t("Girar")) { r.rotate() }; Tap(Ic.bookOpen, t("Duas páginas"), on = r.pair) { r.book(!r.pair) } }
        Spacer(Modifier.weight(1f))
        Tap(Ic.up, t("Página anterior"), enabled = r.page > 0) { r.turnPage(-1) }
        Word("${r.page + 1} / ${r.count}") { ask(desk, w, r) }
        Tap(Ic.down, t("Página seguinte"), enabled = r.page < r.count - 1) { r.turnPage(1) }
        Spacer(Modifier.weight(1f))
        Tap(Ic.search, t("Procurar palavras"), on = finding, onClick = onFind)
        Tap(Ic.bookmark, if (r.marked()) t("Tirar a marca") else t("Marcar esta página"), on = r.marked()) { r.mark() }
        Tap(Ic.dots, t("Mais")) { desk.popup = Popup(w.x + w.w - 290, w.y + 78) { close -> Panel(Modifier.width(280.dp)) {
            Item(t("Girar para a direita"), Ic.refresh, hint = "Ctrl+R") { close(); r.rotate() }; Item(t("Girar para a esquerda"), Ic.undo) { close(); r.rotate(-1) }
            Item(t("Duas páginas"), Ic.bookOpen, on = r.pair) { close(); r.book(!r.pair) }
            Item(t("Fundo escuro"), Ic.moon, on = r.dark) { close(); r.night(!r.dark) }
            Rule()
            Item(t("Copiar o texto da página"), Ic.copy) { close(); r.copyPage() }
            Item(t("Ver na pasta"), Ic.folder) { close(); r.origin.parentFile?.let { desk.open("files", it.path) } }
            Item(t("Abrir com outro aplicativo"), Ic.openOut) { close(); desk.away = true; if (!hub.files.openWith(r.origin)) { desk.away = false; hub.toast(t("Nenhum aplicativo abre este arquivo")) } }
            Item(t("Meus documentos"), Ic.file) { close(); w.arg = "" }
        } } }
        Tap(Ic.monitorPlay, t("Tela cheia, sem barras")) { desk.toggleCinema(w) }
    }
}

@Composable
private fun FindBar(r: Reader, onWriting: (Boolean) -> Unit, onClose: () -> Unit) {
    var q by remember { mutableStateOf(r.asked) }; val at = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { at.requestFocus() } }
    DisposableEffect(Unit) { onDispose { onWriting(false) } }
    fun go() { if (q.trim() == r.asked && r.hits.isNotEmpty()) r.next(1) else r.find(q) }
    Row(Modifier.fillMaxWidth().height(42.dp).padding(horizontal = 10.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Input(q, { q = it }, Modifier.weight(1f), t("Palavra ou frase"), Ic.search, at, onFocus = onWriting) { go() }
        Txt(said(r), Type.small, Fg.c.muted, lines = 1)
        Tap(Ic.up, t("Anterior"), enabled = r.hits.size > 1) { r.next(-1) }; Tap(Ic.down, t("Seguinte"), enabled = r.hits.size > 1) { r.next(1) }
        Word(t("Procurar"), primary = true) { go() }
        Tap(Ic.x, t("Fechar a busca"), onClick = onClose)
    }
}

/** Como vai a busca, em poucas palavras. */
fun said(r: Reader): String = when {
    r.asked.isEmpty() -> ""
    r.hits.isNotEmpty() -> t("{0} de {1}", r.at + 1, if (r.searching) "${r.hits.size}…" else "${r.hits.size}")
    r.searching -> t("Procurando…")
    r.blank -> t("Este PDF é feito de imagens, sem palavras para procurar")
    else -> t("Nada encontrado")
}

@Composable
private fun Side(r: Reader, now: Aside, onNow: (Aside) -> Unit, onGo: (Int) -> Unit) {
    val c = Fg.c
    Column(Modifier.width(if (now == Aside.TOPICS) 270.dp else 196.dp).fillMaxHeight().background(c.surface).padding(start = 8.dp, end = 4.dp, bottom = 6.dp)) {
        Row(Modifier.padding(vertical = 4.dp), Arrangement.spacedBy(2.dp)) {
            Tap(Ic.grid, t("Páginas"), on = now == Aside.PAGES) { onNow(Aside.PAGES) }
            if (!r.topics.isNullOrEmpty()) Tap(Ic.list, t("Sumário"), on = now == Aside.TOPICS) { onNow(Aside.TOPICS) }
            Tap(Ic.bookmark, t("Páginas marcadas"), on = now == Aside.MARKS) { onNow(Aside.MARKS) }
            Spacer(Modifier.weight(1f)); Tap(Ic.x, t("Fechar o painel")) { onNow(Aside.NONE) }
        }
        when (now) {
            Aside.TOPICS -> { val l = r.topics.orEmpty(); val at = l.indexOfLast { it.page in 0..r.page }; val s = rememberLazyListState((at - 3).coerceAtLeast(0)); LazyColumn(Modifier.fillMaxSize().thumb(s), s) { itemsIndexed(l) { i, x -> val over = rememberOver(); Row(Modifier.fillMaxWidth().wash(over, 8.dp, i == at).mouse(over, x.title, enabled = x.page >= 0) { onGo(x.page) }.padding(start = (8 + 13 * x.level.coerceAtMost(5)).dp, end = 8.dp, top = 6.dp, bottom = 6.dp), Arrangement.spacedBy(8.dp)) { Txt(x.title, Type.small, if (i == at) c.accent else c.text, Modifier.weight(1f), lines = 2); if (x.page >= 0) Txt("${x.page + 1}", Type.small, c.muted, lines = 1) } } } }
            else -> { val l = if (now == Aside.MARKS) r.marks.toList() else List(r.count) { it }; val s = rememberLazyListState(l.indexOf(r.page).coerceAtLeast(0))
                if (l.isEmpty()) Txt(t("Nenhuma página marcada. O botão de marcador, no alto, marca a que está aberta."), Type.small, c.muted, Modifier.padding(8.dp))
                LazyColumn(Modifier.fillMaxSize().thumb(s), s, contentPadding = PaddingValues(end = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { items(l, key = { it }) { i -> val over = rememberOver(); val on = i == r.page
                    Column(Modifier.fillMaxWidth().wash(over, 10.dp, on).mouse(over, t("Página {0}", i + 1)) { onGo(i) }.padding(6.dp), Arrangement.spacedBy(3.dp), Alignment.CenterHorizontally) { Mini(r, i, Modifier.width(110.dp), on); Txt("${i + 1}", Type.small, if (on) c.accent else c.muted, lines = 1) } } }
            }
        }
    }
}

/** A miniatura de uma página. */
@Composable
fun Mini(r: Reader, i: Int, modifier: Modifier, on: Boolean) {
    val pic by produceState<ImageBitmap?>(r.pages.peek(i, r.turn, 224), i, r.turn) { delay(60); value = r.pages.whole(i, r.turn, 224) }
    Box(modifier.aspectRatio(r.pages.ratio(i, r.turn).coerceIn(0.3f, 3f)).background(Color.White).border(if (on) 2.dp else 1.dp, if (on) Fg.c.accent else Fg.c.line)) { pic?.let { Image(it, null, Modifier.fillMaxSize()) } }
}

/** Em tela cheia, os controles só aparecem quando o ponteiro desce até o pé da tela. */
@Composable
private fun BoxScope.Floating(r: Reader, show: Boolean, onExit: () -> Unit) {
    if (!show) return
    val ink = Color.White
    Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp).background(Color(0xD9181210), RoundedCornerShape(24.dp)).padding(horizontal = 10.dp, vertical = 5.dp), Arrangement.spacedBy(3.dp), Alignment.CenterVertically) {
        Tap(Ic.arrowLeft, t("Página anterior"), 36.dp, tone = ink) { r.turnPage(-1) }; Txt("${r.page + 1} / ${r.count}", Type.label, ink, lines = 1); Tap(Ic.arrowRight, t("Página seguinte"), 36.dp, tone = ink) { r.turnPage(1) }
        Spacer(Modifier.width(10.dp))
        Tap(Ic.minus, t("Diminuir"), 36.dp, tone = ink) { r.step(-1) }; Tap(Ic.plus, t("Aumentar"), 36.dp, tone = ink) { r.step(1) }; Tap(Ic.file, t("Folha inteira"), 36.dp, tone = ink, on = r.whole) { if (r.whole) r.fitWidth() else r.fitPage() }
        Tap(Ic.refresh, t("Girar"), 36.dp, tone = ink) { r.rotate() }; Tap(Ic.bookOpen, t("Duas páginas"), 36.dp, tone = ink, on = r.pair) { r.book(!r.pair) }; Tap(Ic.moon, t("Fundo escuro"), 36.dp, tone = ink, on = r.dark) { r.night(!r.dark) }
        Spacer(Modifier.width(10.dp)); Tap(Ic.x, t("Sair da tela cheia"), 36.dp, tone = ink, onClick = onExit)
    }
}

/** O que a pessoa estava lendo e os PDFs que há na TV e nos pendrives. */
@Composable
private fun PdfShelf(hub: Hub, w: Win) {
    val desk = LocalDesk.current; val c = Fg.c
    LaunchedEffect(Unit) { (w.own as? Reader)?.close(); w.own = null; w.title = t("Leitor de PDF"); desk.save() }
    val past by produceState<List<Reading>?>(null, desk.drives.turn) { value = hub.readings.recent() }
    val there by produceState<List<File>?>(null, desk.drives.turn) { value = library(hub) }
    val s = rememberLazyListState()
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 6.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Txt(t("Abra um PDF da TV, de um pendrive ou da internet."), Type.small, c.muted, Modifier.weight(1f)); Word(t("Procurar nas pastas"), Ic.folder) { desk.open("files", desk.downloads.folder().path) } }
        if (!hub.files.allowed) Box(Modifier.padding(horizontal = 12.dp)) { Need(t("Para ver os documentos da TV e dos pendrives, libere o acesso aos arquivos."), t("Liberar")) { com.fglauncher.app.system.Permissions.files(hub) } }
        LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 10.dp).thumb(s), s, contentPadding = PaddingValues(bottom = 14.dp)) {
            if (!past.isNullOrEmpty()) { item { Caption(t("Continuar lendo")) }; items(past!!, key = { "r" + it.path }) { x -> Item(x.name, Ic.pdf, t("Página {0} de {1}", x.page + 1, x.count) + (if (x.marks.isEmpty()) "" else "  •  " + if (x.marks.size == 1) t("1 marca") else t("{0} marcas", x.marks.size))) { w.arg = x.path } } }
            val rest = there?.filter { f -> past.orEmpty().none { it.path == f.path } }
            if (!rest.isNullOrEmpty()) { item { Caption(t("Na TV e nos pendrives")) }; items(rest, key = { "f" + it.path }) { f -> Item(f.name, Ic.pdf, desk.drives.list.firstOrNull { f.path.startsWith(it.root.path) }?.name ?: f.parentFile?.name.orEmpty(), hint = heft(f.length())) { w.arg = f.path } } }
            if (there != null && rest.isNullOrEmpty() && past.isNullOrEmpty()) item { Box(Modifier.fillMaxWidth().padding(top = 60.dp), Alignment.Center) { Hollow(Ic.pdf, t("Nenhum PDF por aqui"), t("Ligue um pendrive, baixe um pelo navegador ou envie do celular.")) } }
        }
    }
}

/** Os PDFs que há na TV e nos pendrives, dos mais novos para os mais antigos. */
suspend fun library(hub: Hub): List<File> {
    val own = hub.app.getExternalFilesDir(null) ?: hub.app.filesDir
    val roots = listOf(own) + if (hub.files.allowed) hub.files.volumes().map { it.root } else emptyList()
    return roots.flatMap { hub.files.collect(it, FileKind.PDF, 400) }.distinctBy { it.path }.sortedByDescending { it.lastModified() }.take(400)
}
