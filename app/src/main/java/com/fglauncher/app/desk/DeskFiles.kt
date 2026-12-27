package com.fglauncher.app.desk

import android.os.Environment
import android.view.KeyEvent
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.fglauncher.app.Hub
import com.fglauncher.app.core.I18n
import com.fglauncher.app.core.t
import com.fglauncher.app.files.Entry
import com.fglauncher.app.files.FileKind
import com.fglauncher.app.files.SortBy
import com.fglauncher.app.files.howMany
import com.fglauncher.app.system.Permissions
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.PlayerActivity
import com.fglauncher.app.ui.kit.Glyph
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Icon
import com.fglauncher.app.ui.kit.Meter
import com.fglauncher.app.ui.kit.Txt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date

/** Abre um arquivo no que a mesa tiver de melhor para ele. */
fun openFile(hub: Hub, desk: Desk, f: File, among: List<File> = emptyList()) {
    val ext = f.extension.lowercase()
    when {
        !f.exists() -> hub.toast(t("{0} não existe mais", f.name))
        ext == "pdf" -> desk.open("pdf", f.path)
        ext in TABLES -> desk.open("table", "file:${f.path}", fresh = true)
        ext in READABLE -> desk.open("write", "file:${f.path}", fresh = true)
        else -> when (hub.files.entry(f).kind) {
            FileKind.FOLDER -> desk.open("files", f.path)
            FileKind.PHOTO -> desk.open("photo", f.path)
            FileKind.MUSIC -> desk.open("music", f.path)
            // Um vídeo pede a placa de vídeo inteira: vai para o reprodutor de tela cheia, que já existe.
            FileKind.VIDEO -> { desk.away = true; desk.lent = "filme"; val l = among.ifEmpty { listOf(f) }.map { it.path }; PlayerActivity.play(hub.app, FileKind.VIDEO, l, l.indexOf(f.path)) }
            FileKind.DECK -> { desk.away = true; desk.lent = "slides"; com.fglauncher.app.ui.StageActivity.show(hub, hub.app, f) }
            FileKind.APP -> hub.files.install(f)
            FileKind.LIST -> if (!hub.files.openWith(f)) hub.toast(t("Nenhum aplicativo abre este arquivo"))
            else -> if (ext == "doc" || ext == "xls") hub.toast(t("Este formato antigo não abre aqui. Num computador, salve como {0} e traga de novo.", if (ext == "doc") "docx" else "xlsx")) else if (!hub.files.openWith(f)) hub.toast(t("Nenhum aplicativo abre este arquivo"))
        }
    }
}

private class Spot(val name: String, val glyph: Glyph, val root: File)

/**
 * O gerenciador de arquivos da mesa. Um clique abre, como no celular; a caixinha ao lado escolhe vários. Aceita mais de uma
 * janela, para copiar de um pendrive para outro vendo os dois.
 */
@Composable
fun DeskFiles(hub: Hub, w: Win, pick: Choosing? = null) {
    val desk = LocalDesk.current; val c = Fg.c; val drives = desk.drives
    var allowed by remember { mutableStateOf(hub.files.allowed) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { allowed = hub.files.allowed }
    val inbox = remember { File(hub.app.getExternalFilesDir(null) ?: hub.app.filesDir, "recebidos").apply { mkdirs() } }
    val own = remember { File(hub.app.getExternalFilesDir(null) ?: hub.app.filesDir, "downloads") }
    val tv = remember { Environment.getExternalStorageDirectory() }
    val spots = remember(allowed, own.exists()) {
        buildList {
            if (allowed) { add(Spot(t("Downloads"), Ic.download, File(tv, Environment.DIRECTORY_DOWNLOADS))); add(Spot(t("Documentos"), Ic.file, File(tv, Environment.DIRECTORY_DOCUMENTS))); add(Spot(t("Fotos"), Ic.image, File(tv, Environment.DIRECTORY_PICTURES))); add(Spot(t("Músicas"), Ic.music, File(tv, Environment.DIRECTORY_MUSIC))); add(Spot(t("Vídeos"), Ic.film, File(tv, Environment.DIRECTORY_MOVIES))) }
            else if (own.exists()) add(Spot(t("Downloads"), Ic.download, own))
            add(Spot(t("Recebidos do celular"), Ic.phone, inbox))
            if (allowed) add(Spot(t("Toda a memória da TV"), Ic.storage, tv))
        }
    }
    var here by remember { mutableStateOf(w.arg.takeIf { it.isNotEmpty() && pick == null }?.let(::File) ?: spots.first().root) }
    LaunchedEffect(w.arg) { if (pick == null && w.arg.isNotEmpty() && w.arg != here.path) here = File(w.arg) }
    // O pendrive saiu: a janela volta para um lugar que existe, em vez de ficar vazia.
    LaunchedEffect(drives.turn, drives.left, spots) { if (drives.lost(here)) { here = spots.first().root.also { it.mkdirs() } } }
    LaunchedEffect(here) { if (pick == null) { w.arg = here.path; w.title = nameOf(here, spots, drives); desk.save() } }
    var sort by remember { mutableStateOf(SortBy.NAME) }
    var tiles by remember { mutableStateOf(false) }
    var ask by remember { mutableStateOf("") }
    var chosen by remember(here) { mutableStateOf<Set<File>>(emptySet()) }
    var turn by remember { mutableStateOf(0) }
    var naming by remember { mutableStateOf<File?>(null) }
    val all by produceState<List<Entry>?>(null, here, sort, turn, drives.turn, allowed) { value = hub.files.list(here, sort) }
    val list = all.orEmpty().filter { (ask.isBlank() || fold(ask) in fold(it.name)) && (pick == null || it.kind == FileKind.FOLDER || accepts(pick, it.file)) }
    val past = remember { ArrayList<File>() }
    fun go(f: File) { if (f != here) { past += here; here = f; ask = "" } }
    fun up(): Boolean { val p = here.parentFile; if (spots.any { it.root == here } || drives.list.any { it.root == here } || p == null || !p.canRead()) return false; go(p); return true }
    fun back(): Boolean { while (past.isNotEmpty()) { val f = past.removeAt(past.lastIndex); if (!drives.lost(f)) { here = f; return true } }; return up() }
    fun toggle(f: File) { chosen = if (f in chosen) chosen - f else if (pick != null && !pick.many) setOf(f) else chosen + f }
    fun open(e: Entry) { if (e.kind == FileKind.FOLDER) go(e.file) else if (pick != null) { if (pick.many) toggle(e.file) else pick.done(listOf(e.file)) } else openFile(hub, desk, e.file, list.filter { it.kind == e.kind }.map { it.file }) }
    fun paste() { val (files, move) = drives.clip ?: return; if (move) drives.clip = null; drives.send(files, here, move) }
    fun delete(files: Collection<File>) { desk.popup = Popup(w.x + w.w / 2, w.y + w.h / 2, Way.MIDDLE) { close -> DeletePanel(hub, files, close) { turn++; chosen = emptySet() } } }
    if (pick == null) DisposableEffect(w) {
        w.backwards = { if (chosen.isNotEmpty()) { chosen = emptySet(); true } else back() }
        w.keys = keys@{ e ->
            when {
                naming != null -> return@keys false
                e.isCtrlPressed && e.keyCode == KeyEvent.KEYCODE_C && chosen.isNotEmpty() -> { drives.clip = chosen.toList() to false; hub.toast(t("Copiado. Agora cole na pasta de destino.")) }
                e.isCtrlPressed && e.keyCode == KeyEvent.KEYCODE_X && chosen.isNotEmpty() -> { drives.clip = chosen.toList() to true; hub.toast(t("Recortado. Agora cole na pasta de destino.")) }
                e.isCtrlPressed && e.keyCode == KeyEvent.KEYCODE_V && drives.clip != null -> paste()
                e.isCtrlPressed && e.keyCode == KeyEvent.KEYCODE_A -> chosen = list.map { it.file }.toSet()
                e.keyCode == KeyEvent.KEYCODE_FORWARD_DEL && chosen.isNotEmpty() -> delete(chosen)
                e.keyCode == KeyEvent.KEYCODE_F2 && chosen.size == 1 -> naming = chosen.first()
                e.keyCode == KeyEvent.KEYCODE_F5 -> turn++
                else -> return@keys false
            }
            true
        }
        onDispose { w.keys = null; w.backwards = null }
    }

    fun menu(e: Entry?, x: Float, y: Float) {
        val on = if (e == null) emptyList() else if (e.file in chosen) chosen.toList() else listOf(e.file)
        desk.popup = Popup(x, y) { close ->
            Panel(Modifier.width(264.dp)) {
                if (e == null) {
                    Item(t("Pasta nova"), Ic.plus) { close(); newFolder(here)?.let { naming = it; turn++ } ?: hub.toast(t("Esta pasta não aceita gravação")) }
                    Item(t("Colar aqui"), Ic.clipboard, enabled = drives.clip != null) { close(); paste() }
                    Rule(); SortBy.entries.forEach { s -> Item(t("Por {0}", t(s.label).lowercase()), Ic.sort, on = sort == s) { close(); sort = s } }
                    Rule(); Item(t("Abrir em outra janela"), Ic.openOut) { close(); desk.open("files", here.path, fresh = true) }
                } else {
                    Caption(if (on.size > 1) t("{0} escolhidos", on.size) else e.name)
                    if (on.size == 1) { Item(t("Abrir"), Ic.openOut) { close(); open(e) }; if (e.kind == FileKind.FOLDER) Item(t("Abrir em outra janela"), Ic.frame) { close(); desk.open("files", e.file.path, fresh = true) } else Item(t("Abrir com outro aplicativo"), Ic.apps) { close(); if (!hub.files.openWith(e.file)) hub.toast(t("Nenhum aplicativo abre este arquivo")) } }
                    Rule()
                    Item(t("Copiar"), Ic.copy, hint = "Ctrl+C") { close(); drives.clip = on to false }
                    Item(t("Recortar"), Ic.scissors, hint = "Ctrl+X") { close(); drives.clip = on to true }
                    drives.list.filter { v -> !here.path.startsWith(v.root.path) }.forEach { v -> Item(t("Copiar para {0}", v.name), Ic.usb) { close(); drives.send(on, v.root, false) } }
                    if (drives.list.any { here.path.startsWith(it.root.path) }) Item(t("Copiar para a TV"), Ic.tv) { close(); drives.send(on, desk.downloads.folder(), false) }
                    Rule()
                    if (on.size == 1) Item(t("Mudar o nome"), Ic.pencil, hint = "F2") { close(); naming = e.file }
                    if (on.size == 1) Item(t("Pôr na área de trabalho"), Ic.layout) { close(); desk.floor.put("file:${e.file.path}", e.name) }
                    if (e.kind == FileKind.PHOTO && on.size == 1) Item(t("Usar como papel de parede"), Ic.image) { close(); Pictures.own(hub, desk, e.file) }
                    Item(t("Apagar"), Ic.trash, danger = true) { close(); delete(on) }
                }
            }
        }
    }

    Row(Modifier.fillMaxSize()) {
        if (w.w > 520 || pick != null) Column(Modifier.width(206.dp).fillMaxHeight().background(c.deep.copy(alpha = if (c.dark) 0.35f else 0.05f)).verticalScroll(rememberScrollState()).padding(8.dp)) {
            Caption(t("Nesta TV")); spots.forEach { s -> Item(s.name, s.glyph, on = here == s.root) { s.root.mkdirs(); go(s.root) } }
            if (allowed) { Caption(t("Pendrives e cartões")); if (drives.list.isEmpty()) Txt(drives.strange ?: t("Nenhum ligado agora"), Type.small, c.muted, Modifier.padding(horizontal = 11.dp, vertical = 4.dp)) }
            else { Spacer(Modifier.height(8.dp)); Need(t("Para ver pendrives, a TV pede a sua confirmação."), t("Liberar")) { Permissions.files(hub) } }
            if (allowed) drives.list.forEach { v ->
                Item(v.name, Ic.usb, if (v.total > 0) t("{0} livres de {1}", heft(v.free), heft(v.total)) else null, on = here.path.startsWith(v.root.path), end = { Tap(Ic.eject, t("Preparar para retirar"), 26.dp) { drives.eject(v) } }) { go(v.root) }
                if (v.total > 0) Meter(1f - v.free / v.total.toFloat(), Modifier.fillMaxWidth().padding(horizontal = 12.dp).height(3.dp))
            }
        }
        Column(Modifier.weight(1f).fillMaxHeight()) {
            Row(Modifier.fillMaxWidth().height(42.dp).padding(horizontal = 8.dp), Arrangement.spacedBy(3.dp), Alignment.CenterVertically) {
                Tap(Ic.arrowLeft, t("Voltar"), enabled = past.isNotEmpty() || here.parentFile?.canRead() == true) { back() }
                Tap(Ic.up, t("Pasta de cima")) { up() }
                Txt(nameOf(here, spots, drives), Type.label, modifier = Modifier.weight(1f).padding(horizontal = 6.dp), lines = 1)
                if (chosen.isNotEmpty()) { Txt(t("{0} escolhidos", chosen.size), Type.small, c.accent, lines = 1); if (pick == null) { Tap(Ic.copy, t("Copiar")) { drives.clip = chosen.toList() to false; chosen = emptySet() }; Tap(Ic.scissors, t("Recortar")) { drives.clip = chosen.toList() to true; chosen = emptySet() }; Tap(Ic.trash, t("Apagar"), hot = c.danger) { delete(chosen) } }; Tap(Ic.x, t("Desmarcar")) { chosen = emptySet() } }
                else Input(ask, { ask = it }, Modifier.width(150.dp).height(30.dp), t("Procurar aqui"), Ic.search, style = Type.small)
                if (drives.clip != null && pick == null) Word(t("Colar aqui"), Ic.clipboard, primary = true) { paste() }
                Tap(if (tiles) Ic.list else Ic.grid, if (tiles) t("Ver em lista") else t("Ver em miniaturas")) { tiles = !tiles }
                if (pick == null) Tap(Ic.plus, t("Pasta nova")) { newFolder(here)?.let { naming = it; turn++ } ?: hub.toast(t("Esta pasta não aceita gravação")) }
            }
            Box(Modifier.weight(1f).fillMaxWidth().pointerInput(here) { awaitPointerEventScope { while (true) { val e = awaitPointerEvent(); val p = e.changes.first(); if (e.type == PointerEventType.Press && !p.isConsumed) { p.consume(); if (e.buttons.isSecondaryPressed) menu(null, w.x + (if (w.w > 520) 206 else 0) + p.position.x / density, w.y + 78 + p.position.y / density) else chosen = emptySet() } } } }) {
                val none = all?.isEmpty() == true
                if (none || all != null && list.isEmpty()) Box(Modifier.fillMaxSize(), Alignment.Center) { Hollow(Ic.folder, if (none) t("Pasta vazia") else t("Nada encontrado"), if (here == inbox) t("O que você enviar pelo celular aparece aqui.") else "") }
                else if (tiles) { val s = rememberLazyGridState(); LazyVerticalGrid(GridCells.Adaptive(104.dp), Modifier.fillMaxSize().thumb(s).padding(horizontal = 8.dp), s) { items(list, key = { it.file.path }) { e -> FileTile(hub, e, e.file in chosen, naming == e.file, { x, y -> menu(e, x, y) }, { toggle(e.file) }, { n -> naming = null; if (n != null) { rename(hub, e.file, n); turn++ } }) { open(e) } } } }
                else { val s = rememberLazyListState(); LazyColumn(Modifier.fillMaxSize().thumb(s).padding(horizontal = 8.dp), s) { items(list, key = { it.file.path }) { e -> FileRow(hub, e, e.file in chosen, naming == e.file, { x, y -> menu(e, x, y) }, { toggle(e.file) }, { n -> naming = null; if (n != null) { rename(hub, e.file, n); turn++ } }) { open(e) } } } }
            }
            drives.jobs.firstOrNull { it.busy }?.let { m -> Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Txt(m.name.ifEmpty { t("Preparando") }, Type.small, modifier = Modifier.weight(1f), lines = 1); Meter(m.part, Modifier.width(150.dp)); Txt("${(m.part * 100).toInt()}%", Type.small, lines = 1); Tap(Ic.x, t("Cancelar"), 24.dp) { m.stop() } } }
            if (pick != null) Row(Modifier.fillMaxWidth().padding(12.dp), Arrangement.spacedBy(8.dp, Alignment.End)) { Word(t("Cancelar")) { pick.done(emptyList()) }; Word(t("Escolher"), Ic.check, primary = true, enabled = chosen.isNotEmpty()) { pick.done(chosen.toList()) } }
        }
    }
}


private fun nameOf(f: File, spots: List<Spot>, drives: Drives) = spots.firstOrNull { it.root == f }?.name ?: drives.list.firstOrNull { it.root == f }?.name ?: f.name

private fun accepts(p: Choosing, f: File): Boolean {
    val t = p.types.flatMap { it.split(',') }.map { it.trim().lowercase() }.filter { it.isNotEmpty() }
    if (t.isEmpty() || "*/*" in t) return true
    val mime = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension.lowercase()).orEmpty()
    return t.any { x -> if (x.startsWith(".")) f.name.lowercase().endsWith(x) else if (x.endsWith("/*")) mime.startsWith(x.dropLast(1)) else mime == x }
}

private fun newFolder(here: File): File? { val f = com.fglauncher.app.files.freeName(here, t("Pasta nova")); return f.takeIf { it.mkdirs() } }

private fun rename(hub: Hub, f: File, name: String) {
    val n = name.trim().replace(Regex("""[/\\:*?"<>|]"""), ""); if (n.isEmpty() || n == f.name) return
    val to = File(f.parentFile, n)
    if (to.exists() && !n.equals(f.name, true)) hub.toast(t("Já existe um arquivo com esse nome")) else if (!f.renameTo(to)) hub.toast(t("Não foi possível mudar o nome"))
}

/** Uma miniatura leve: decodificada já no tamanho em que aparece, e só para o que está à vista. */
@Composable
private fun thumbOf(e: Entry, side: Int): ImageBitmap? {
    if (e.kind != FileKind.PHOTO) return null
    val v by produceState<ImageBitmap?>(Thumbs[e.file], e.file, e.modified) { if (value == null) value = withContext(Dispatchers.IO) { Thumbs.read(e.file, side) } }
    return v
}

/** Miniaturas lembradas, com teto de memória. */
object Thumbs {
    private val kept = object : android.util.LruCache<String, ImageBitmap>(6 * 1024) { override fun sizeOf(k: String, v: ImageBitmap) = v.width * v.height * 2 / 1024 + 1 }
    operator fun get(f: File): ImageBitmap? = kept[f.path + f.lastModified()]
    fun clear() = kept.evictAll()
    fun read(f: File, side: Int): ImageBitmap? = runCatching {
        val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }; android.graphics.BitmapFactory.decodeFile(f.path, o)
        var s = 1; while (minOf(o.outWidth, o.outHeight) / (s * 2) >= side) s *= 2
        android.graphics.BitmapFactory.decodeFile(f.path, android.graphics.BitmapFactory.Options().apply { inSampleSize = s; inPreferredConfig = android.graphics.Bitmap.Config.RGB_565 })?.asImageBitmap()?.also { kept.put(f.path + f.lastModified(), it) }
    }.getOrNull()
}

private fun toneOf(k: FileKind) = when (k) { FileKind.FOLDER -> Color(0xFF3F8F86); FileKind.PHOTO -> Color(0xFF5B7FB5); FileKind.VIDEO -> Color(0xFF7A5BB5); FileKind.MUSIC -> Color(0xFF9A4F86); FileKind.APP -> Color(0xFF4C8A4A); FileKind.TEXT -> Color(0xFFC98A1B); FileKind.PDF -> Color(0xFFB5483E); else -> Color(0xFF6D7480) }

@Composable
private fun Mark(on: Boolean, show: Boolean, onClick: () -> Unit) {
    val over = rememberOver()
    Box(Modifier.size(26.dp).wash(over, 8.dp).mouse(over, t("Escolher"), onClick = onClick), Alignment.Center) { if (on || show || over.inside) Icon(if (on) Ic.checkSquare else Ic.square, 17.dp, if (on) Fg.c.accent else Fg.c.muted, on) }
}

@Composable
private fun FileRow(hub: Hub, e: Entry, on: Boolean, naming: Boolean, onRight: (Float, Float) -> Unit, onMark: () -> Unit, onName: (String?) -> Unit, onOpen: () -> Unit) {
    val over = rememberOver(); val c = Fg.c
    val date = remember { DateFormat.getDateInstance(DateFormat.SHORT, I18n.locale) }
    Row(Modifier.fillMaxWidth().height(36.dp).wash(over, 9.dp, on).mouse(over, e.name, onRight = onRight, onClick = onOpen).padding(horizontal = 6.dp), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) {
        Mark(on, over.inside, onMark)
        Icon(e.kind.glyph, 19.dp, toneOf(e.kind).let { if (c.dark) androidx.compose.ui.graphics.lerp(it, Color.White, 0.3f) else it }, true)
        if (naming) Rename(e.name, Modifier.weight(1f), onName) else Txt(e.name, Type.text, modifier = Modifier.weight(1f), lines = 1)
        Txt(if (e.kind == FileKind.FOLDER) howMany(e.count) else heft(e.size), Type.small, c.muted, Modifier.width(74.dp), lines = 1, align = TextAlign.End)
        Txt(date.format(Date(e.modified)), Type.small, c.muted, Modifier.width(76.dp), lines = 1, align = TextAlign.End)
    }
    @Suppress("UNUSED_EXPRESSION") hub
}

@Composable
private fun FileTile(hub: Hub, e: Entry, on: Boolean, naming: Boolean, onRight: (Float, Float) -> Unit, onMark: () -> Unit, onName: (String?) -> Unit, onOpen: () -> Unit) {
    val over = rememberOver(); val pic = thumbOf(e, 160)
    Box(Modifier.height(118.dp).padding(2.dp)) {
        Column(Modifier.fillMaxSize().wash(over, 12.dp, on).mouse(over, e.name, onRight = onRight, onClick = onOpen).padding(7.dp), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
            Box(Modifier.height(68.dp).fillMaxWidth(), Alignment.Center) { if (pic != null) Image(pic, null, Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp)), contentScale = ContentScale.Crop) else Badge(if (e.file.extension.equals("pdf", true)) Ic.file else e.kind.glyph, toneOf(e.kind), 52.dp) }
            if (naming) Rename(e.name, Modifier.fillMaxWidth(), onName) else Txt(e.name, Type.small, lines = 2, align = TextAlign.Center)
        }
        if (on || over.inside) Box(Modifier.padding(4.dp)) { Mark(on, true, onMark) }
    }
    @Suppress("UNUSED_EXPRESSION") hub
}

@Composable
private fun Rename(name: String, modifier: Modifier, onDone: (String?) -> Unit) {
    var v by remember { mutableStateOf(name) }; val f = remember { FocusRequester() }; val held = remember { booleanArrayOf(false) }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(60); f.grab() }
    Input(v, { v = it }, modifier.height(30.dp), requester = f, style = Type.small, onFocus = { if (it) held[0] = true else if (held[0]) { held[0] = false; onDone(v) } }) { held[0] = false; onDone(v) }
}

/** Apagar não tem volta no Android: a pergunta diz o que e quanto vai embora. */
@Composable
private fun DeletePanel(hub: Hub, files: Collection<File>, close: () -> Unit, after: () -> Unit) = Panel(Modifier.width(340.dp), pad = 18.dp) {
    val count by produceState(0, files) { value = withContext(Dispatchers.IO) { files.sumOf { f -> f.walkTopDown().count { it.isFile } } } }
    Txt(if (files.size == 1) t("Apagar {0}?", files.first().name) else t("Apagar {0} itens?", files.size), Type.heading, lines = 3)
    Txt(if (count > files.size) t("São {0} arquivos no total. Não há lixeira: eles não voltam.", count) else t("Não há lixeira: o que for apagado não volta."), Type.text, Fg.c.muted, Modifier.padding(top = 6.dp, bottom = 14.dp))
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp, Alignment.End)) {
        Word(t("Cancelar")) { close() }
        val scope = hub.scope
        Word(t("Apagar"), Ic.trash, danger = true) { close(); val l = files.toList(); scope.launch { if (!hub.files.delete(l)) hub.toast(t("Alguns arquivos não puderam ser apagados")); after() } }
    }
}
