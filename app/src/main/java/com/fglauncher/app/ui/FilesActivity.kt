package com.fglauncher.app.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import coil3.compose.AsyncImage
import com.fglauncher.app.core.I18n
import com.fglauncher.app.core.t
import com.fglauncher.app.files.Entry
import com.fglauncher.app.files.FileKind
import com.fglauncher.app.files.FilesRepo
import com.fglauncher.app.files.SortBy
import com.fglauncher.app.files.howMany
import com.fglauncher.app.files.Volume
import com.fglauncher.app.system.Permissions
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.kit.Bud
import com.fglauncher.app.ui.kit.Empty
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Icon
import com.fglauncher.app.ui.kit.Line
import com.fglauncher.app.ui.kit.LocalModals
import com.fglauncher.app.ui.kit.Meter
import com.fglauncher.app.ui.kit.OnBack
import com.fglauncher.app.ui.kit.Pivot
import com.fglauncher.app.ui.kit.Sheet
import com.fglauncher.app.ui.kit.Txt
import com.fglauncher.app.ui.kit.confirm
import com.fglauncher.app.ui.kit.info
import com.fglauncher.app.ui.kit.keepFocus
import com.fglauncher.app.ui.kit.lane
import com.fglauncher.app.ui.kit.pick
import com.fglauncher.app.ui.kit.type
import com.fglauncher.app.ui.settings.Tall
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.text.DateFormat
import java.util.Date

/** Arquivos da TV e do pendrive. À esquerda, os lugares e as mídias prontas para tocar; à direita, as pastas. */
class FilesActivity : ScreenActivity() {
    @Composable
    override fun Content() {
        val modals = LocalModals.current
        var tick by remember { mutableIntStateOf(0) }
        var allowed by remember { mutableStateOf(hub.files.allowed) }
        LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { allowed = hub.files.allowed; tick++ }
        DisposableEffect(Unit) {
            val r = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { tick++; if (i.action == Intent.ACTION_MEDIA_MOUNTED) hub.toast(t("Pendrive conectado")) } }
            registerReceiver(r, IntentFilter().apply { addAction(Intent.ACTION_MEDIA_MOUNTED); addAction(Intent.ACTION_MEDIA_UNMOUNTED); addAction(Intent.ACTION_MEDIA_REMOVED); addDataScheme("file") })
            onDispose { unregisterReceiver(r) }
        }
        val received = remember { File(getExternalFilesDir(null) ?: filesDir, "recebidos").apply { mkdirs() } }
        val volumes = remember(tick) { hub.files.volumes().sortedByDescending { it.removable } }
        var root by remember { mutableStateOf<File?>(null) }
        var folder by remember { mutableStateOf<File?>(null) }
        LaunchedEffect(volumes, allowed) { if (folder == null || !folder!!.exists()) { val v = if (allowed) volumes.firstOrNull()?.root else received; root = v; folder = v } }
        var sort by remember { mutableStateOf(SortBy.NAME) }
        var chosen by remember { mutableStateOf<Set<File>>(emptySet()) }
        var clip by remember { mutableStateOf<Pair<Set<File>, Boolean>?>(null) }
        var progress by remember { mutableFloatStateOf(-1f) }
        var focused by remember { mutableStateOf<Entry?>(null) }
        val list by produceState<List<Entry>?>(null, folder, sort, tick, allowed) { value = folder?.let { hub.files.list(it, sort) } ?: emptyList() }
        val first = remember { FocusRequester() }
        LaunchedEffect(folder, list == null) { repeat(10) { delay(50); if (runCatching { first.requestFocus() }.isSuccess) return@LaunchedEffect } }
        OnBack(chosen.isNotEmpty()) { chosen = emptySet() }
        OnBack(chosen.isEmpty() && folder != root && folder != null) { folder = folder?.parentFile }

        fun play(e: Entry) {
            val same = list.orEmpty().filter { it.kind == e.kind }.map { it.file.path }
            when (e.kind) {
                FileKind.FOLDER -> folder = e.file
                FileKind.PHOTO, FileKind.VIDEO, FileKind.MUSIC -> PlayerActivity.play(this, e.kind, same, same.indexOf(e.file.path))
                FileKind.APP -> modals.confirm(t("Instalar {0}?", e.name), t("Instale só aplicativos de quem você confia. A TV ainda vai pedir a sua confirmação."), t("Instalar")) { hub.files.install(e.file) }
                FileKind.LIST -> { hub.toast(t("Adicionando a lista…")); hub.scope.launch { hub.toast(hub.iptv.add(e.file.nameWithoutExtension, e.file.path)?.let { t(it) } ?: t("Lista adicionada em Canais")) } }
                FileKind.TEXT -> modals.info(e.name, runCatching { e.file.bufferedReader().use { r -> CharArray(1_400).let { String(it, 0, r.read(it).coerceAtLeast(0)) } } }.getOrDefault(""), Ic.file)
                FileKind.PDF, FileKind.DECK -> StageActivity.show(hub, this, e.file)
                FileKind.OTHER -> if (!hub.files.openWith(e.file)) hub.toast(t("Nenhum aplicativo abre este arquivo"))
            }
        }
        fun media(v: Volume, k: FileKind) = hub.scope.launch { hub.toast(t("Procurando em {0}…", v.name)); val f = hub.files.collect(v.root, k); if (f.isEmpty()) hub.toast(t("Nada encontrado")) else PlayerActivity.play(this@FilesActivity, k, f.map { it.path }, 0) }

        fun papers(v: Volume) = hub.scope.launch {
            hub.toast(t("Procurando em {0}…", v.name)); val f = hub.files.collect(v.root, FileKind.PDF, 600).sortedBy { it.name.lowercase() }
            if (f.isEmpty()) hub.toast(t("Nada encontrado")) else modals.open { close -> val go = remember { FocusRequester() }; LaunchedEffect(Unit) { repeat(10) { delay(40); if (runCatching { go.requestFocus() }.isSuccess) return@LaunchedEffect } }; Tall(t("Documentos em {0}", v.name)) { itemsIndexed(f) { i, x -> Line(x.nameWithoutExtension, x.parentFile?.takeIf { it != v.root }?.name, Ic.pdf, value = FilesRepo.size(x.length()), requester = if (i == 0) go else null) { close(); StageActivity.show(hub, this@FilesActivity, x) } } } }
        }
        val reading by produceState<List<com.fglauncher.app.pdf.Reading>>(emptyList(), tick) { value = hub.readings.recent(3) }

        Row(Modifier.fillMaxSize().padding(start = 30.dp)) {
            LazyColumn(Modifier.width(272.dp).fillMaxHeight().keepFocus(), contentPadding = PaddingValues(top = 28.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                item { Txt(t("Arquivos"), Type.hero, modifier = Modifier.padding(start = 16.dp, bottom = 10.dp)) }
                volumes.forEach { v ->
                    item(v.root.path) { Line(v.name, if (v.total > 0) t("{0} livres de {1}", FilesRepo.size(v.free), FilesRepo.size(v.total)) else null, if (v.removable) Ic.usb else Ic.storage) { if (allowed) { root = v.root; folder = v.root } else Permissions.list(hub).first { it.id == "files" }.ask() } }
                    // O nome do botão em foco sai embaixo da fileira: ao lado, com quatro botões, ele não caberia.
                    if (allowed) item(v.root.path + "m") { var told by remember { mutableStateOf<String?>(null) }; val say: (String?) -> Unit = { told = it }
                        Column(Modifier.padding(start = 14.dp, top = 4.dp, bottom = 6.dp), Arrangement.spacedBy(3.dp)) {
                            Row(Modifier.lane(), Arrangement.spacedBy(9.dp)) { Bud(Ic.image, t("Ver fotos"), say = say) { media(v, FileKind.PHOTO) }; Bud(Ic.film, t("Ver vídeos"), say = say) { media(v, FileKind.VIDEO) }; Bud(Ic.music, t("Ouvir músicas"), say = say) { media(v, FileKind.MUSIC) }; Bud(Ic.pdf, t("Ler documentos"), say = say) { papers(v) } }
                            Txt(told ?: " ", Type.small, Fg.c.muted, Modifier.padding(start = 4.dp), lines = 1)
                        } }
                }
                items(reading, key = { "l" + it.path }) { x -> Line(x.name.substringBeforeLast('.'), t("Continuar na página {0} de {1}", x.page + 1, x.count), Ic.pdf) { PdfActivity.open(this@FilesActivity, File(x.path)) } }
                item { Line(t("Recebidos do celular"), glyph = Ic.phone) { root = received; folder = received } }
                item { Line(t("Receber arquivos"), t("Envie pelo celular, sem fio"), Ic.download) { modals.open { close -> PhoneSheet(hub, close, "#enviar") } } }
            }
            Column(Modifier.weight(1f).fillMaxHeight().padding(start = 16.dp, top = 26.dp)) {
                Row(Modifier.padding(start = 14.dp, end = 44.dp, bottom = 6.dp).fillMaxWidth().keepFocus(), Arrangement.spacedBy(7.dp), Alignment.CenterVertically) {
                    Txt(if (chosen.isNotEmpty()) t("{0} escolhidos", chosen.size) else folder?.let { f -> volumes.firstOrNull { it.root == f }?.name ?: if (f == received) t("Recebidos do celular") else f.name }.orEmpty(), Type.title, modifier = Modifier.weight(1f), lines = 1)
                    if (progress >= 0) Meter(progress, Modifier.width(150.dp))
                    clip?.let { (files, move) -> Bud(Ic.checkSquare, if (move) t("Mover para cá") else t("Copiar para cá")) { val to = folder ?: return@Bud; clip = null; hub.scope.launch { progress = 0f; val ok = hub.files.transfer(files, to, move) { progress = it }; progress = -1f; tick++; hub.toast(if (ok) t("Pronto") else t("Alguns arquivos não puderam ser copiados")) } }; Bud(Ic.x, t("Cancelar")) { clip = null } }
                    Bud(Ic.plus, t("Nova pasta")) { modals.type(t("Nome da pasta")) { n -> if (n.isNotBlank()) hub.scope.launch { if (!hub.files.makeFolder(folder ?: return@launch, n)) hub.toast(t("Não deu para criar a pasta aqui")); tick++ } } }
                    Bud(Ic.sort, t("Ordem: {0}", t(sort.label))) { modals.pick(t("Ordenar por"), SortBy.entries.map { it to t(it.label) }, sort) { sort = it } }
                }
                when {
                    !allowed && folder != received -> Box(Modifier.fillMaxSize(), Alignment.Center) { Empty(Ic.folder, t("Libere os arquivos"), t("O Android pede a sua confirmação para o launcher ver o pendrive e as pastas da TV."), t("Liberar")) { Permissions.list(hub).first { it.id == "files" }.ask() } }
                    list?.isEmpty() == true -> Box(Modifier.fillMaxSize(), Alignment.Center) { Empty(Ic.folder, t("Pasta vazia"), if (folder == received) t("O que você enviar pelo celular aparece aqui.") else t("Não há nada nesta pasta.")) }
                    else -> Pivot(0.38f) {
                        key(folder) { LazyColumn(Modifier.fillMaxSize().keepFocus(), contentPadding = PaddingValues(end = 40.dp, top = 6.dp, bottom = 60.dp), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            itemsIndexed(list.orEmpty(), key = { _, e -> e.file.path }) { i, e ->
                                val on = e.file in chosen
                                Line(e.name, glyph = if (on) Ic.checkSquare else e.kind.glyph, requester = if (i == 0) first else null, onFocus = { focused = e }, onLong = { modals.open { close -> FileMenu(e, chosen.ifEmpty { setOf(e.file) }, close, { chosen = if (on) chosen - e.file else chosen + e.file }, { move -> clip = chosen.ifEmpty { setOf(e.file) } to move; chosen = emptySet(); hub.toast(t("Agora abra a pasta de destino e escolha \"para cá\" no alto")) }, { tick++; chosen = emptySet() }) } }, end = { heat ->
                                    Txt(if (e.kind == FileKind.FOLDER) howMany(e.count) else FilesRepo.size(e.size), Type.small, Fg.c.muted, heat = heat, hot = Fg.c.onAccent)
                                    Txt(DateFormat.getDateInstance(DateFormat.SHORT, I18n.locale).format(Date(e.modified)), Type.small, Fg.c.muted, Modifier.width(74.dp), heat = heat, hot = Fg.c.onAccent)
                                }) { if (chosen.isNotEmpty()) chosen = if (on) chosen - e.file else chosen + e.file else play(e) }
                            }
                        } }
                    }
                }
            }
            focused?.takeIf { it.kind == FileKind.PHOTO }?.let { e -> Box(Modifier.width(230.dp).padding(end = 34.dp, top = 80.dp)) { AsyncImage(e.file, null, Modifier.fillMaxWidth().aspectRatio(4f / 3).clip(RoundedCornerShape(16.dp)).background(Fg.c.surface), contentScale = ContentScale.Crop) } }
        }
    }

    @Composable
    private fun FileMenu(e: Entry, files: Set<File>, close: () -> Unit, onChoose: () -> Unit, onClip: (Boolean) -> Unit, onChanged: () -> Unit) {
        val modals = LocalModals.current
        Tall(if (files.size > 1) t("{0} escolhidos", files.size) else e.name, width = 480) {
            item { Line(t("Escolher vários"), t("Marca este; depois, OK marca os outros"), Ic.checkSquare) { close(); onChoose() } }
            item { Line(t("Copiar"), glyph = Ic.copy) { close(); onClip(false) } }
            item { Line(t("Mover"), glyph = Ic.scissors) { close(); onClip(true) } }
            if (files.size == 1) item { Line(t("Mudar o nome"), glyph = Ic.pencil) { close(); modals.type(t("Mudar o nome"), e.name) { n -> if (n.isNotBlank()) hub.scope.launch { if (!hub.files.rename(e.file, n)) hub.toast(t("Não deu para mudar o nome")); onChanged() } } } }
            if (e.kind != FileKind.FOLDER) item { Line(t("Compartilhar"), glyph = Ic.share) { close(); if (!hub.files.share(files.toList())) hub.toast(t("Nenhum aplicativo recebe este arquivo")) } }
            if (e.kind != FileKind.FOLDER) item { Line(t("Abrir com outro aplicativo"), glyph = Ic.openOut) { close(); if (!hub.files.openWith(e.file)) hub.toast(t("Nenhum aplicativo abre este arquivo")) } }
            if (e.kind == FileKind.PHOTO) item { Line(t("Usar como papel de parede"), glyph = Ic.image) { close(); hub.scope.launch { val to = File(hub.photos.mine, e.file.name); runCatching { e.file.copyTo(to, overwrite = true) }; hub.photos.pin(com.fglauncher.app.data.Photo(to.path, to.nameWithoutExtension, "", "", to.path, to.path)); hub.toast(t("Papel de parede trocado")) } } }
            item { Line(t("Detalhes"), glyph = Ic.info) { close(); modals.info(e.name, listOf(e.file.parent, if (e.kind == FileKind.FOLDER) howMany(e.count) else FilesRepo.size(e.size), DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, I18n.locale).format(Date(e.modified))).joinToString("\n"), Ic.file) } }
            item { Line(t("Apagar"), glyph = Ic.trash) { close(); modals.confirm(if (files.size > 1) t("Apagar {0} itens?", files.size) else t("Apagar {0}?", e.name), t("Não há lixeira: o que for apagado não volta."), t("Apagar"), danger = true) { hub.scope.launch { if (!hub.files.delete(files)) hub.toast(t("Alguns itens não puderam ser apagados")); onChanged() } } } }
        }
    }

    companion object { fun open(context: Context) = context.startActivity(Intent(context, FilesActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}
