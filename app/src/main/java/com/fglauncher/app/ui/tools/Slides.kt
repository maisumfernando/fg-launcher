package com.fglauncher.app.ui.tools

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.fglauncher.app.BuildConfig
import com.fglauncher.app.Hub
import com.fglauncher.app.core.t
import com.fglauncher.app.files.Entry
import com.fglauncher.app.files.FileKind
import com.fglauncher.app.files.FilesRepo
import com.fglauncher.app.files.SortBy
import com.fglauncher.app.files.Volume
import com.fglauncher.app.files.howMany
import com.fglauncher.app.slides.DeckKind
import com.fglauncher.app.slides.DeckNote
import com.fglauncher.app.slides.Decks
import com.fglauncher.app.slides.Sample
import com.fglauncher.app.system.Permissions
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.PhoneSheet
import com.fglauncher.app.ui.StageActivity
import com.fglauncher.app.ui.kit.Busy
import com.fglauncher.app.ui.kit.Button
import com.fglauncher.app.ui.kit.Glass
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Icon
import com.fglauncher.app.ui.kit.Line
import com.fglauncher.app.ui.kit.LocalEntry
import com.fglauncher.app.ui.kit.LocalModals
import com.fglauncher.app.ui.kit.Txt
import com.fglauncher.app.ui.kit.keepFocus
import com.fglauncher.app.ui.kit.pick
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** As apresentações ao alcance da TV: as abertas há pouco, as que chegaram do celular e as que estão na memória ou num pendrive. */
@Composable
internal fun SlidesTool(hub: Hub) {
    val modals = LocalModals.current; val activity = LocalActivity.current ?: return; val start = rememberStart(); val slim = LocalEmbedded.current
    var tick by remember { mutableIntStateOf(0) }; LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { tick++ }
    val recent by produceState<List<DeckNote>?>(null, tick) { value = hub.decks.recent(8) }
    val found by produceState<List<Pair<File, String>>?>(null, tick, hub.files.allowed) { value = find(hub) }
    val old = recent.orEmpty().map { it.path }.toSet(); val fresh = found.orEmpty().filter { it.first.path !in old }
    fun show(f: File) = StageActivity.show(hub, activity, f)
    fun sample() { hub.scope.launch { Sample.ready(hub)?.let { StageActivity.open(activity, it, 0) } ?: hub.toast(t("Esta apresentação não abriu")) } }
    // O pendrive ligado com esta tela aberta já aparece, com as apresentações dele.
    DisposableEffect(Unit) {
        val ear = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { tick++ } }
        activity.registerReceiver(ear, IntentFilter().apply { addAction(Intent.ACTION_MEDIA_MOUNTED); addAction(Intent.ACTION_MEDIA_UNMOUNTED); addAction(Intent.ACTION_MEDIA_REMOVED); addDataScheme("file") })
        onDispose { activity.unregisterReceiver(ear) }
    }
    val places = remember(tick, hub.files.allowed) { hub.files.volumes() }; val sticks = places.filter { it.removable }; val inside = places.firstOrNull { !it.removable }
    fun browse(v: Volume) { if (hub.files.allowed) modals.open { close -> DeckFolders(hub, v, close, ::show) } else Permissions.files(hub) }
    fun send() = modals.open { close -> PhoneSheet(hub, close, "#apresentar") }

    ToolFrame(t("Apresentações")) {
        Row(Modifier.fillMaxSize(), Arrangement.spacedBy(26.dp)) {
            LazyColumn(Modifier.weight(1f).fillMaxHeight().keepFocus(), contentPadding = PaddingValues(bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                item("amostra") { Line("FG Launcher ${BuildConfig.VERSION_NAME}", listOf(t("Painel rápido"), t("Modo desktop"), t("Câmeras"), t("Futebol")).joinToString(", "), Ic.sparkle, value = t("Ver um exemplo"), requester = start) { sample() } }
                item("enviar") { Line(t("Enviar do celular"), t("Escolha o arquivo no celular, e ele abre aqui na hora"), Ic.phone) { send() } }
                // Os três caminhos ficam sempre à vista: do celular, da memória da TV e de um pendrive, mesmo sem nenhum ligado.
                val ask = if (hub.files.allowed) null else t("Permita o acesso aos arquivos para eles aparecerem aqui")
                if (inside != null) item("tv") { Line(t("Arquivos da TV"), ask ?: t("Escolha uma apresentação nas pastas da TV"), Ic.storage) { browse(inside) } }
                if (sticks.isEmpty()) item("pendrive") { Line(t("Pendrive"), t("Ligue um pendrive na entrada USB da TV, e as apresentações dele aparecem aqui"), Ic.usb) { hub.toast(t("Nenhum pendrive ligado à TV")) } }
                else itemsIndexed(sticks, key = { _, v -> "u" + v.root.path }) { _, v -> Line(t("Pendrive"), ask ?: listOf(v.name, t("Escolha uma apresentação do pendrive")).filter { it.isNotBlank() && it != t("Pendrive") }.joinToString("  •  "), Ic.usb) { browse(v) } }
                if (!recent.isNullOrEmpty()) {
                    item("continuar") { Head(t("Abertas há pouco")) }
                    itemsIndexed(recent.orEmpty(), key = { _, d -> "r" + d.path }) { _, d ->
                        Line(d.name.ifEmpty { File(d.path).nameWithoutExtension }, if (d.count > 1) t("Slide {0} de {1}", d.at + 1, d.count) else kind(File(d.path)), glyph(File(d.path)), onLong = {
                            modals.pick(d.name, listOf("abrir" to t("Abrir"), "inicio" to t("Abrir do primeiro slide"), "tirar" to t("Tirar da lista")), "abrir") { w -> when (w) { "abrir" -> show(File(d.path)); "inicio" -> StageActivity.open(activity, File(d.path), 0); "tirar" -> { hub.decks.forget(d); tick++ } } }
                        }) { show(File(d.path)) }
                    }
                }
                if (fresh.isNotEmpty()) { item("achadas") { Head(t("Na TV e nos pendrives")) }; itemsIndexed(fresh, key = { _, f -> "a" + f.first.path }) { _, (f, where) -> Line(f.nameWithoutExtension, kind(f) + "  •  " + where, glyph(f), value = FilesRepo.size(f.length())) { show(f) } } }
                if (found == null) item("procurando") { Row(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Busy(22.dp); Txt(t("Procurando apresentações…"), Type.text, Fg.c.muted) } }
                else if (fresh.isEmpty() && recent.isNullOrEmpty()) item("nenhuma") { Txt(t("Nenhuma apresentação por aqui ainda. Ligue um pendrive ou envie uma do celular."), Type.text, Fg.c.muted, Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) }
            }
            if (!slim) Glass(Modifier.width(300.dp)) { Column(Modifier.padding(24.dp), Arrangement.spacedBy(12.dp)) {
                Icon(Ic.slides, 40.dp, Fg.c.accent, true)
                Txt(t("O que abre aqui"), Type.heading)
                for ((a, b) in listOf("HTML" to t("com as animações da página"), "PDF" to t("um slide por vez"), ".pptx, .odp" to t("PowerPoint e LibreOffice"))) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Txt(a, Type.label, Fg.c.accent, lines = 1); Txt(b, Type.text, lines = 2) }
                Txt(t("Durante a apresentação, segure OK para ver as ferramentas. O celular pode virar passador, com apontador e cronômetro."), Type.small, Fg.c.muted)
            } }
        }
    }
}

/** As pastas da TV ou de um pendrive, só com o que abre como apresentação. Voltar sobe uma pasta, e na primeira fecha. */
@Composable
private fun DeckFolders(hub: Hub, place: Volume, close: () -> Unit, show: (File) -> Unit) {
    var folder by remember { mutableStateOf(place.root) }
    /** A pasta de onde se veio, que recebe o foco na volta. */
    var from by remember { mutableStateOf<File?>(null) }
    val list by produceState<Pair<File, List<Entry>>?>(null, folder) {
        val all = hub.files.list(folder, SortBy.NAME); val here = folder == place.root
        value = folder to all.filter { it.kind != FileKind.FOLDER && Decks.kindOf(it.file) != null } + all.filter { it.kind == FileKind.FOLDER && !(here && it.name == "Android") }
    }
    val items = list?.takeIf { it.first == folder }?.second; val state = rememberLazyListState(); val spot = remember { FocusRequester() }; val exit = remember { FocusRequester() }
    fun up(): Boolean { if (folder == place.root) return false; from = folder; folder = folder.parentFile ?: place.root; return true }
    LocalEntry.current?.let { e -> DisposableEffect(e) { e.back = ::up; onDispose { e.back = null } } }
    val at = items?.indexOfFirst { it.file == from }?.coerceAtLeast(0) ?: 0
    LaunchedEffect(items) { if (items == null) return@LaunchedEffect; if (items.isNotEmpty()) state.scrollToItem((at - 2).coerceAtLeast(0)); repeat(10) { withFrameNanos { }; if (runCatching { (if (items.isEmpty()) exit else spot).requestFocus() }.isSuccess) return@LaunchedEffect } }
    Glass(Modifier.width(600.dp).height(480.dp)) { Column(Modifier.padding(24.dp)) {
        Txt(if (folder == place.root) place.name else folder.name, Type.title, lines = 1)
        Txt(if (folder == place.root) t("Aparecem aqui os arquivos {0}", ".html, .pdf, .pptx, .odp") else (listOf(place.name) + folder.relativeTo(place.root).path.split('/')).dropLast(1).joinToString(" / "), Type.text, Fg.c.muted, Modifier.padding(top = 4.dp), lines = 1)
        Box(Modifier.weight(1f).fillMaxWidth().padding(top = 12.dp)) {
            if (items == null) Busy(22.dp)
            else if (items.isEmpty()) Txt(t("Nenhuma apresentação nesta pasta"), Type.text, Fg.c.muted, Modifier.padding(16.dp))
            else LazyColumn(Modifier.fillMaxSize().keepFocus(), state, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                itemsIndexed(items, key = { _, e -> e.file.path }) { i, e ->
                    if (e.kind == FileKind.FOLDER) Line(e.name, howMany(e.count), Ic.folder, requester = if (i == at) spot else null) { from = null; folder = e.file }
                    else Line(e.file.nameWithoutExtension, kind(e.file), glyph(e.file), value = FilesRepo.size(e.size), requester = if (i == at) spot else null) { close(); show(e.file) }
                }
            }
        }
        Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(10.dp)) {
            if (folder != place.root) Button(t("Pasta de cima"), Ic.folder) { up() }
            Button(t("Fechar"), requester = exit) { close() }
        }
    } }
}

@Composable private fun Head(s: String) = Txt(s, Type.small, Fg.c.muted, Modifier.padding(start = 16.dp, top = 14.dp, bottom = 4.dp), lines = 1)
private fun glyph(f: File) = when (Decks.kindOf(f)) { DeckKind.PDF -> Ic.pdf; DeckKind.HTML -> Ic.globe; else -> Ic.slides }
private fun kind(f: File): String = when (Decks.kindOf(f)) { DeckKind.OFFICE -> if (f.extension.lowercase().startsWith("o")) "LibreOffice" else "PowerPoint"; null -> ""; else -> t(Decks.kindOf(f)!!.label) }

/** Procura nas pastas da TV e nos pendrives. De HTML e PDF, só entram os que têm cara de slides; os outros continuam em Arquivos. */
private suspend fun find(hub: Hub): List<Pair<File, String>> = withContext(Dispatchers.IO) {
    val got = File(hub.app.getExternalFilesDir(null) ?: hub.app.filesDir, "recebidos"); val out = LinkedHashMap<String, Triple<File, String, Long>>()
    fun add(f: File, where: String) { val ok = when (Decks.kindOf(f)) { DeckKind.OFFICE, DeckKind.OLD -> true; DeckKind.HTML -> f.length() in 400..(200L shl 20) && Decks.deckLike(f); DeckKind.PDF -> paged(f); null -> false }; if (ok) out[f.path] = Triple(f, where, f.lastModified()) }
    got.listFiles().orEmpty().filter { it.isFile }.forEach { add(it, t("Recebida do celular")) }
    if (hub.files.allowed) for (v in hub.files.volumes()) for (k in listOf(FileKind.DECK, FileKind.PDF)) for (f in hub.files.collect(v.root, k, 300)) { if (out.size > 200) break; add(f, v.name + (f.parentFile?.takeIf { it != v.root }?.let { " / " + it.name }.orEmpty())) }
    out.values.sortedByDescending { it.third }.map { it.first to it.second }
}
private val shapes = java.util.concurrent.ConcurrentHashMap<String, Boolean>()
private fun paged(f: File): Boolean = shapes.getOrPut(f.path + f.length()) { runCatching { android.graphics.pdf.PdfRenderer(android.os.ParcelFileDescriptor.open(f, android.os.ParcelFileDescriptor.MODE_READ_ONLY)).use { p -> Decks.slideLike(FloatArray(minOf(p.pageCount, 6)) { i -> p.openPage(i).use { it.width / it.height.toFloat() } }) } }.getOrDefault(false) }
