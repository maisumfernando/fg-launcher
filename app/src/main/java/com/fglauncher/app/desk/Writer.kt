package com.fglauncher.app.desk

import android.graphics.Typeface
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.fglauncher.app.Hub
import com.fglauncher.app.core.I18n
import com.fglauncher.app.core.t
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Txt
import com.fglauncher.app.write.Doc
import com.fglauncher.app.write.Kind
import com.fglauncher.app.write.Sheet
import com.fglauncher.app.write.Side
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.File
import java.text.DateFormat
import java.util.Date

/** Os textos guardados na TV. Cada um é um arquivo pequeno na pasta do launcher; nada vai para a internet. */
class Shelf(hub: Hub) {
    val folder = File(hub.app.filesDir, "textos").apply { mkdirs() }
    class Row(val file: File, val name: String, val time: Long)

    @Serializable data class Text(val doc: Doc, val name: String = "", val source: String = "")

    fun list(): List<Row> = folder.listFiles().orEmpty().filter { it.extension == "json" }.sortedByDescending { it.lastModified() }.map { f -> Row(f, runCatching { load(f)!!.let { it.name.ifEmpty { it.doc.name } } }.getOrDefault(""), f.lastModified()) }
    fun load(f: File): Text? = runCatching { JSON.decodeFromString(Text.serializer(), f.readText()) }.getOrNull()
    fun fresh() = File(folder, "${System.currentTimeMillis()}.json")
    fun save(f: File, x: Text): Boolean = runCatching { val temp = File(f.path + ".novo"); temp.writeText(JSON.encodeToString(Text.serializer(), x)); check(temp.renameTo(f)) }.isSuccess

    private companion object { val JSON = kotlinx.serialization.json.Json { ignoreUnknownKeys = true; encodeDefaults = false } }
}

/** O texto aberto numa janela. Guarda sozinho, pouco depois de a pessoa parar de escrever. */
private class Paper(private val hub: Hub, private val desk: Desk, private val w: Win) {
    val shelf = Shelf(hub)
    var file: File by mutableStateOf(File(""))
    var name by mutableStateOf("")
    var source by mutableStateOf("")
    var lost by mutableStateOf(false)
    var words by mutableIntStateOf(0)
    var saved by mutableStateOf(true)
    var sheet: Sheet? = null
    var start: Doc = Doc()
    var turn by mutableIntStateOf(0)
    private var job: Job? = null

    fun open(f: File) { flush(); val x = shelf.load(f) ?: Shelf.Text(Doc()); file = f; name = x.name; source = x.source; lost = false; show(x.doc) }
    fun fresh(d: Doc = Doc(), called: String = "", from: String = "") { flush(); file = shelf.fresh(); name = called; source = from; lost = d.lost; show(d) }

    private fun show(d: Doc) { start = d; sheet?.doc = d; words = d.words; saved = true; w.arg = file.path; w.title = name.ifEmpty { d.name }.ifEmpty { t("Texto novo") }; desk.save(); turn++ }

    fun edited() {
        saved = false; job?.cancel()
        job = hub.scope.launch { delay(900); val d = sheet?.doc ?: return@launch; words = d.words; w.title = name.ifEmpty { d.name }.ifEmpty { t("Texto novo") }; val x = Shelf.Text(d, name, source); val f = file; withContext(Dispatchers.IO) { shelf.save(f, x) }.let { saved = it; if (!it) hub.toast(t("A TV está sem espaço e o texto não foi guardado")) }; turn++ }
    }

    /** Guarda agora, antes de trocar de texto ou de fechar. */
    fun flush(): Boolean { job?.cancel(); if (saved) return true; val d = sheet?.doc ?: return true; saved = shelf.save(file, Shelf.Text(d, name, source)); if (!saved) hub.toast(t("A TV está sem espaço e o texto não foi guardado")); return saved }
}

/** O editor de textos da mesa: sem conta, sem internet, com cópia para o pendrive em Word, PDF ou texto simples. */
@Composable
fun Writer(hub: Hub, w: Win) {
    val desk = LocalDesk.current; val c = Fg.c
    val paper = remember(w) { (w.own as? Paper) ?: Paper(hub, desk, w).also { w.own = it } }
    var place by remember { mutableIntStateOf(0) }
    var side by remember { mutableStateOf(true) }
    LaunchedEffect(w.arg) {
        val a = w.arg
        if (a.isNotEmpty() && a == paper.file.path) return@LaunchedEffect
        val f = File(a.removePrefix("file:"))
        when {
            a.isEmpty() -> paper.shelf.list().firstOrNull()?.let { paper.open(it.file) } ?: paper.fresh()
            f.parentFile == paper.shelf.folder && f.exists() -> paper.open(f)
            f.exists() -> { val d = withContext(Dispatchers.IO) { runCatching { readDoc(f) }.getOrNull() }; if (d == null) { hub.toast(t("Este arquivo não pôde ser lido")); paper.fresh() } else paper.fresh(d, f.nameWithoutExtension, f.path) }
            else -> paper.fresh()
        }
    }
    DisposableEffect(w) {
        w.closing = { paper.flush() }
        w.keys = { e -> if (e.isCtrlPressed && !e.isAltPressed && e.keyCode == android.view.KeyEvent.KEYCODE_S) { paper.flush(); desk.popup = Popup(w.side(w.w - 330, 320f), w.y + 80) { close -> SaveText(hub, paper, close) }; true } else if (e.isCtrlPressed && !e.isAltPressed && e.keyCode == android.view.KeyEvent.KEYCODE_O) { side = !side; true } else false }
        onDispose { paper.flush(); w.closing = null; w.keys = null; paper.sheet = null }
    }
    Row(Modifier.fillMaxSize()) {
        if (side && w.w > 560) Column(Modifier.width(184.dp).fillMaxHeight().background(c.deep.copy(alpha = if (c.dark) 0.35f else 0.05f)).padding(8.dp)) {
            Word(t("Texto novo"), Ic.plus, modifier = Modifier.fillMaxWidth()) { paper.fresh(); paper.sheet?.requestFocus() }
            Spacer(Modifier.height(8.dp))
            val rows = remember(paper.turn) { paper.shelf.list() }
            val state = rememberLazyListState(); val day = remember { DateFormat.getDateInstance(DateFormat.MEDIUM, I18n.locale) }
            LazyColumn(Modifier.weight(1f).thumb(state), state, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                items(rows, key = { it.file.name }) { r ->
                    Item(r.name.ifEmpty { t("Texto novo") }, detail = day.format(Date(r.time)), on = r.file == paper.file, onRight = { x, y -> desk.popup = Popup(x, y) { close -> TextMenu(hub, desk, paper, r, close) } }) { paper.open(r.file) }
                }
            }
        }
        Column(Modifier.weight(1f).fillMaxHeight()) {
            place.let { Tools(hub, desk, w, paper, { side = !side }) }
            if (paper.source.isNotEmpty()) Row(Modifier.fillMaxWidth().background(c.accent.copy(alpha = 0.12f)).padding(horizontal = 12.dp, vertical = 5.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                Txt(if (paper.lost) t("Cópia de {0}. Imagens e tabelas do original não aparecem aqui.", File(paper.source).name) else t("Cópia de {0}, guardada na TV.", File(paper.source).name), Type.small, modifier = Modifier.weight(1f), lines = 2)
                if (!paper.lost) Word(t("Guardar no arquivo")) { paper.sheet?.doc?.let { d -> val f = File(paper.source); writeBack(hub, f) { o -> writeDoc(d, f.extension.lowercase(), o) } } }
            }
            val scroll = rememberScrollState()
            Box(Modifier.weight(1f).fillMaxWidth().thumb(scroll).verticalScroll(scroll), Alignment.TopCenter) {
                val ink = c.text.toArgb(); val soft = c.muted.toArgb(); val mark = c.accent.copy(alpha = 0.35f).toArgb(); val edge = c.accent.toArgb()
                val px = with(LocalDensity.current) { 16.sp.toPx() } * w.zoom.let { 1f }; val pad = with(LocalDensity.current) { 34.dp.roundToPx() }
                AndroidView({ ctx -> Sheet(ctx).also { s -> s.typeface = Typeface.SANS_SERIF; paper.sheet = s; s.doc = paper.start; s.onEdit = { paper.edited() }; s.onPlace = { place++ }; s.onMenu = { (ctx as? DesktopActivity)?.spot()?.let { (x, y) -> desk.brief = Popup(x, y) { close -> fun act(id: Int) { s.requestFocus(); s.onTextContextMenuItem(id) }; EditMenu(s.selectionStart != s.selectionEnd, s.length() > 0, close = close, cut = { act(android.R.id.cut) }, copy = { act(android.R.id.copy) }, paste = { act(android.R.id.paste) }, all = { act(android.R.id.selectAll) }) } } } } }, Modifier.widthIn(max = 780.dp).fillMaxWidth().heightIn(min = 320.dp)) { s ->
                    s.setTextColor(ink); s.setHintTextColor(soft); s.highlightColor = mark; s.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, px); s.setPadding(pad, pad * 3 / 4, pad, pad * 2); s.hint = t("Escreva aqui")
                    if (Build.VERSION.SDK_INT >= 29) s.textCursorDrawable?.mutate()?.let { it.setTint(edge); s.textCursorDrawable = it }
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp), Arrangement.SpaceBetween) { Txt(t("{0} palavras", paper.words), Type.small, c.muted, lines = 1); Txt(if (paper.saved) t("Guardado na TV") else t("Guardando"), Type.small, c.muted, lines = 1) }
        }
    }
}

@Composable
private fun Tools(hub: Hub, desk: Desk, w: Win, paper: Paper, list: () -> Unit) {
    val s = paper.sheet; val style = s?.style ?: 0; val kind = s?.kind ?: Kind.TEXT; val side = s?.side ?: Side.LEFT; val c = Fg.c
    val pt = I18n.current.tag.startsWith("pt")
    fun act(f: Sheet.() -> Unit) { s?.let { it.f(); it.requestFocus() } }
    @Composable fun letter(ch: String, name: String, bit: Int) { val over = rememberOver(); val on = style and bit != 0; Box(Modifier.size(28.dp).wash(over, 8.dp, on).mouse(over, name, tip = true) { act { toggle(bit) } }, Alignment.Center) { Txt(ch, Type.label.copy(fontWeight = if (bit == Doc.BOLD) FontWeight(800) else FontWeight(500), fontStyle = if (bit == Doc.ITALIC) FontStyle.Italic else null, textDecoration = if (bit == Doc.UNDER) TextDecoration.Underline else null), if (on) c.accent else c.text) } }
    @Composable fun lay(d: Side, name: String) { val over = rememberOver(); val on = side == d; Box(Modifier.size(28.dp).wash(over, 8.dp, on).mouse(over, name, tip = true) { act { align(d) } }, Alignment.Center) { Canvas(Modifier.size(15.dp, 12.dp)) { for (i in 0..3) { val l = if (i % 2 == 0) size.width else size.width * 0.62f; val x = when (d) { Side.CENTER -> (size.width - l) / 2; Side.RIGHT -> size.width - l; else -> 0f }; val y = size.height * i / 3f; drawLine(if (on) c.accent else c.text, Offset(x, y), Offset(x + l, y), 1.6f.dp.toPx()) } } } }
    Row(Modifier.fillMaxWidth().height(42.dp).padding(horizontal = 8.dp), Arrangement.spacedBy(2.dp), Alignment.CenterVertically) {
        Tap(Ic.list, t("Meus textos")) { list() }
        val names = listOf(Kind.TEXT to t("Texto comum"), Kind.TITLE to t("Título"), Kind.HEAD to t("Seção"), Kind.SUB to t("Subseção"), Kind.QUOTE to t("Citação longa"))
        Word(names.firstOrNull { it.first == kind }?.second ?: names[0].second, Ic.textSize) { desk.popup = Popup(w.side(60f, 210f), w.y + 80) { close -> Panel(Modifier.width(210.dp)) { names.forEach { (k, n) -> Item(n, on = k == kind) { close(); act { if (this.kind != k) make(k) } } } } } }
        Spacer(Modifier.width(4.dp))
        letter(if (pt) "N" else "B", t("Negrito"), Doc.BOLD); letter("I", t("Itálico"), Doc.ITALIC); letter(if (pt) "S" else "U", t("Sublinhado"), Doc.UNDER)
        Spacer(Modifier.width(4.dp))
        Tap(Ic.list, t("Lista com marcadores"), 28.dp, on = kind == Kind.BULLET) { act { make(Kind.BULLET) } }
        val over = rememberOver(); Box(Modifier.size(28.dp).wash(over, 8.dp, kind == Kind.NUMBER).mouse(over, t("Lista numerada"), tip = true) { act { make(Kind.NUMBER) } }, Alignment.Center) { Txt("1.", Type.small.copy(fontWeight = FontWeight(700)), if (kind == Kind.NUMBER) c.accent else c.text) }
        if (w.w > 620) { Spacer(Modifier.width(4.dp)); lay(Side.LEFT, t("À esquerda")); lay(Side.CENTER, t("No centro")); lay(Side.RIGHT, t("À direita")) }
        if (w.w > 700 || w.w in 560f..620f) { Spacer(Modifier.width(4.dp)); Tap(Ic.undo, t("Desfazer"), 28.dp) { act { onTextContextMenuItem(android.R.id.undo) } } }
        Spacer(Modifier.weight(1f))
        val keep = { paper.flush(); desk.popup = Popup(w.side(w.w - 330, 320f), w.y + 80) { close -> SaveText(hub, paper, close) } }
        if (w.w > 720) Word(t("Guardar cópia"), Ic.download, primary = true, onClick = keep) else Tap(Ic.download, t("Guardar cópia"), tone = c.accent, onClick = keep)
    }
}

@Composable
private fun SaveText(hub: Hub, paper: Paper, close: () -> Unit) = SavePanel(hub, paper.name.ifEmpty { paper.sheet?.doc?.name.orEmpty() }.ifEmpty { t("Texto") }, listOf("docx" to "Word", "pdf" to "PDF", "txt" to t("Texto simples")), close, { paper.name = it }) { paper.sheet?.doc?.let { d -> { kind, o -> writeDoc(d, kind, o) } } }

@Composable
private fun TextMenu(hub: Hub, desk: Desk, paper: Paper, r: Shelf.Row, close: () -> Unit) {
    var sure by remember { mutableStateOf(false) }
    Panel(Modifier.width(260.dp)) {
        Caption(r.name.ifEmpty { t("Texto novo") })
        Item(t("Abrir em outra janela"), Ic.openOut) { close(); desk.open("write", r.file.path, fresh = true) }
        Item(t("Pôr na área de trabalho"), Ic.layout) { close(); desk.floor.put("text:${r.file.path}", r.name.ifEmpty { t("Texto novo") }) }
        Item(if (sure) t("Clique de novo para apagar") else t("Apagar"), Ic.trash, danger = true) { if (!sure) sure = true else { close(); r.file.delete(); if (paper.file == r.file) { paper.saved = true; paper.shelf.list().firstOrNull()?.let { paper.open(it.file) } ?: paper.fresh() } else paper.turn++ } }
    }
    @Suppress("UNUSED_EXPRESSION") hub
}

/**
 * Escolhe o formato e o lugar da cópia. Os pendrives ligados agora aparecem pelo nome. [snap] tira a cópia do que está na tela
 * e devolve quem a grava, porque a gravação corre à parte enquanto a pessoa continua a escrever.
 */
@Composable
fun SavePanel(hub: Hub, called: String, kinds: List<Pair<String, String>>, close: () -> Unit, done: (String) -> Unit, snap: () -> ((String, java.io.OutputStream) -> Unit)?) {
    val desk = LocalDesk.current
    var kind by remember { mutableStateOf(kinds[0].first) }
    var name by remember { mutableStateOf(called.replace(Regex("""[/\\:*?"<>|]"""), " ").trim()) }
    val drives = desk.drives.list
    fun go(folder: File, where: String) {
        val write = snap() ?: return; close()
        hub.scope.launch {
            val ok = withContext(Dispatchers.IO) { runCatching { folder.mkdirs(); val to = com.fglauncher.app.files.freeName(folder, "$name.$kind"); to.outputStream().use { o -> write(kind, o); o.fd.sync() }; to }.getOrNull() }
            hub.toast(if (ok != null) t("{0} guardado em {1}", ok.name, where) else t("Não foi possível guardar em {0}. Veja se há espaço e se o pendrive aceita gravação.", where))
            if (ok != null) done(name)
        }
    }
    Panel(Modifier.width(320.dp), pad = 12.dp) {
        Caption(t("Nome do arquivo")); Input(name, { name = it }, Modifier.fillMaxWidth().padding(horizontal = 6.dp))
        Caption(t("Formato")); Choice(kinds, kind, Modifier.padding(horizontal = 6.dp)) { kind = it }
        Rule(); Caption(t("Onde guardar"))
        if (!hub.files.allowed) Need(t("Para guardar em pendrives, a TV precisa liberar o acesso aos arquivos."), t("Liberar")) { close(); com.fglauncher.app.system.Permissions.files(hub) }
        drives.forEach { v -> Item(v.name, Ic.usb, t("{0} livres", heft(v.free)), enabled = hub.files.allowed) { go(v.root, v.name) } }
        Item(t("Downloads, na TV"), Ic.download) { go(desk.downloads.folder(), t("Downloads")) }
    }
}

/** Grava de volta no arquivo de onde a cópia veio. */
fun writeBack(hub: Hub, f: File, write: (java.io.OutputStream) -> Unit) {
    hub.scope.launch {
        // Grava ao lado e só então troca: se faltar energia no meio, o original continua inteiro.
        val ok = withContext(Dispatchers.IO) { runCatching { val temp = File(f.path + ".novo"); temp.outputStream().use { o -> write(o); o.fd.sync() }; check(temp.renameTo(f) || run { temp.copyTo(f, true); temp.delete() }) }.onFailure { File(f.path + ".novo").delete() }.isSuccess }
        hub.toast(if (ok) t("{0} atualizado", f.name) else t("O arquivo não aceitou a gravação. Use Guardar cópia."))
    }
}

fun writeDoc(d: Doc, kind: String, out: java.io.OutputStream) { when (kind) { "docx" -> d.docx(out); "pdf" -> Sheet.pdf(d, out); else -> out.write(d.plain.replace("\n", "\r\n").toByteArray()) } }

/** Lê um texto de qualquer formato que o editor conhece. Textos antigos do Windows não são UTF-8, e os acentos dependem disso. */
fun readDoc(f: File): Doc = when (f.extension.lowercase()) {
    "docx", "odt" -> f.inputStream().buffered().use(Doc::zip)
    else -> { check(f.length() < 8_000_000); val b = f.readBytes(); val u = runCatching { Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(b)).toString() }.getOrNull(); Doc.text(u ?: String(b, charset("windows-1252"))) }
}
val READABLE = setOf("txt", "md", "log", "srt", "json", "xml", "ini", "docx", "odt")
/** Os que a planilha da mesa abre. */
val TABLES = setOf("xlsx", "xlsm", "ods", "csv", "tsv")
