package com.fglauncher.app.desk

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaPlayer
import android.view.KeyEvent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.fglauncher.app.Hub
import com.fglauncher.app.core.t
import com.fglauncher.app.files.FileKind
import com.fglauncher.app.files.FilesRepo
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.kit.Busy
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Icon
import com.fglauncher.app.ui.kit.Txt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

// ---- Fotos ----

/** Uma foto e as vizinhas dela na pasta. A rodinha aproxima, arrastar passeia por ela. */
@Composable
fun PhotoView(hub: Hub, w: Win) {
    val desk = LocalDesk.current
    val file = File(w.arg)
    val all by produceState<List<File>>(listOf(file), file.parentFile) { value = file.parentFile?.let { p -> hub.files.list(p, com.fglauncher.app.files.SortBy.NAME).filter { it.kind == FileKind.PHOTO }.map { it.file } }?.ifEmpty { listOf(file) } ?: listOf(file) }
    fun step(by: Int) { val i = all.indexOf(file); if (i >= 0 && all.size > 1) w.arg = all[(i + by + all.size) % all.size].path }
    DisposableEffect(w) { w.keys = { e -> when (e.keyCode) { KeyEvent.KEYCODE_DPAD_LEFT -> { step(-1); true }; KeyEvent.KEYCODE_DPAD_RIGHT -> { step(1); true }; else -> false } }; onDispose { w.keys = null } }
    LaunchedEffect(w.arg) { w.title = file.name }
    var zoom by remember(w.arg) { mutableFloatStateOf(1f) }; var at by remember(w.arg) { mutableStateOf(Offset.Zero) }; var turn by remember(w.arg) { mutableIntStateOf(0) }
    DisposableEffect(w) { w.pinch = { f -> zoom = (zoom * f).coerceIn(1f, 8f); if (zoom == 1f) at = Offset.Zero; true }; onDispose { w.pinch = null } }
    BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xFF111111)).clipToBounds()) {
        val side = with(LocalDensity.current) { maxOf(maxWidth, maxHeight).roundToPx() }.coerceIn(480, 1920)
        val pic by produceState<ImageBitmap?>(null, w.arg, side / 480) { value = withContext(Dispatchers.IO) { photo(file, side) } }
        Box(Modifier.fillMaxSize().pointerInput(w.arg) {
            awaitPointerEventScope {
                var from: Offset? = null
                while (true) {
                    val e = awaitPointerEvent(); val p = e.changes.first()
                    when (e.type) {
                        PointerEventType.Scroll -> { p.consume(); zoom = (zoom * if (p.scrollDelta.y > 0) 0.87f else 1.15f).coerceIn(1f, 8f); if (zoom == 1f) at = Offset.Zero }
                        PointerEventType.Press -> if (!p.isConsumed) { p.consume(); from = p.position }
                        PointerEventType.Move -> from?.let { f -> if (zoom > 1f) { at += p.position - f; from = p.position; p.consume() } }
                        PointerEventType.Release -> from = null
                    }
                }
            }
        }, Alignment.Center) { pic?.let { Image(it, file.name, Modifier.fillMaxSize().graphicsLayer { scaleX = zoom; scaleY = zoom; translationX = at.x; translationY = at.y; rotationZ = turn * 90f }, contentScale = ContentScale.Fit) } ?: Busy() }
        Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp).background(Color(0xB3111111), RoundedCornerShape(20.dp)).padding(horizontal = 6.dp, vertical = 3.dp), Arrangement.spacedBy(2.dp)) {
            val ink = Color.White
            Tap(Ic.arrowLeft, t("Anterior"), tone = ink, enabled = all.size > 1) { step(-1) }; Tap(Ic.minus, t("Diminuir"), tone = ink) { zoom = (zoom / 1.3f).coerceAtLeast(1f); if (zoom == 1f) at = Offset.Zero }; Tap(Ic.plus, t("Aumentar"), tone = ink) { zoom = (zoom * 1.3f).coerceAtMost(8f) }
            Tap(Ic.refresh, t("Girar"), tone = ink) { turn = (turn + 1) % 4 }; Tap(Ic.image, t("Usar como papel de parede"), tone = ink) { Pictures.own(hub, desk, file) }; Tap(Ic.arrowRight, t("Seguinte"), tone = ink, enabled = all.size > 1) { step(1) }
        }
    }
}

/** Lê uma foto no tamanho em que vai ser vista e já de pé: a câmera guarda deitada e anota o lado. */
fun photo(f: File, side: Int, best: Boolean = false): ImageBitmap? = runCatching {
    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeFile(f.path, o)
    var s = 1; while (maxOf(o.outWidth, o.outHeight) / (s * 2) >= side) s *= 2
    val b = BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = s; inPreferredConfig = if (best) Bitmap.Config.ARGB_8888 else Bitmap.Config.RGB_565 }) ?: return null
    val turn = runCatching { when (android.media.ExifInterface(f.path).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1)) { 3 -> 180f; 6 -> 90f; 8 -> 270f; else -> 0f } }.getOrDefault(0f)
    (if (turn == 0f) b else Bitmap.createBitmap(b, 0, 0, b.width, b.height, android.graphics.Matrix().apply { postRotate(turn) }, true)).asImageBitmap()
}.getOrNull()

// ---- Música ----

/** O tocador pequeno: a pasta inteira vira a fila. */
private class Tune(private val hub: Hub, private val w: Win) : AutoCloseable {
    var list by mutableStateOf<List<File>>(emptyList()); var at by mutableIntStateOf(0); var on by mutableStateOf(false); var tag by mutableStateOf<FilesRepo.Tag?>(null)
    var length by mutableIntStateOf(0)
    private var player: MediaPlayer? = null
    val now get() = runCatching { player?.currentPosition ?: 0 }.getOrDefault(0)

    suspend fun load(f: File) { list = hub.files.list(f.parentFile ?: return, com.fglauncher.app.files.SortBy.NAME).filter { it.kind == FileKind.MUSIC }.map { it.file }.ifEmpty { listOf(f) }; play(list.indexOf(f).coerceAtLeast(0)) }
    fun play(i: Int) {
        if (list.isEmpty()) return
        at = (i + list.size) % list.size; val f = list[at]; player?.release(); length = 0
        player = MediaPlayer().apply {
            setAudioAttributes(android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_MEDIA).setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC).build())
            setOnPreparedListener { length = duration; start(); on = true }; setOnCompletionListener { if (at < list.size - 1) play(at + 1) else on = false }; setOnErrorListener { _, _, _ -> hub.toast(t("{0} não pôde ser tocada", f.name)); on = false; true }
            runCatching { setDataSource(f.path); prepareAsync() }.onFailure { hub.toast(t("{0} não pôde ser tocada", f.name)) }
        }
        w.arg = f.path; hub.scope.launch { val x = hub.files.tag(f); if (list.getOrNull(at) == f) { tag = x; w.title = x.title } }
    }
    fun toggle() { player?.let { runCatching { if (it.isPlaying) { it.pause(); on = false } else { it.start(); on = true } } } }
    fun seek(part: Float) { runCatching { player?.seekTo((part * length).toInt()) } }
    override fun close() { player?.release(); player = null; on = false }
}

@Composable
fun MusicView(hub: Hub, w: Win) {
    val c = Fg.c
    val tune = remember(w) { (w.own as? Tune) ?: Tune(hub, w).also { w.own = it } }
    LaunchedEffect(w.arg) { val f = File(w.arg); if (tune.list.getOrNull(tune.at) != f) tune.load(f) }
    var part by remember { mutableFloatStateOf(0f) }; var held by remember { mutableStateOf(false) }
    LaunchedEffect(tune.on, tune.at) { while (true) { if (!held && tune.length > 0) part = tune.now / tune.length.toFloat(); if (!tune.on) break; delay(500) } }
    DisposableEffect(w) { w.keys = { e -> if (e.keyCode == KeyEvent.KEYCODE_SPACE) { tune.toggle(); true } else false }; onDispose { w.keys = null } }
    Column(Modifier.fillMaxSize().padding(16.dp), Arrangement.SpaceBetween) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            val art = remember(tune.tag) { tune.tag?.art?.let { b -> runCatching { BitmapFactory.decodeByteArray(b, 0, b.size, BitmapFactory.Options().apply { inSampleSize = if (b.size > 400_000) 4 else 2 })?.asImageBitmap() }.getOrNull() } }
            if (art != null) Image(art, null, Modifier.size(84.dp).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Crop) else Badge(Ic.music, Color(0xFF9A4F86), 84.dp)
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) { Txt(tune.tag?.title ?: File(w.arg).nameWithoutExtension, Type.heading, lines = 2); Txt(listOf(tune.tag?.artist, tune.tag?.album).filter { !it.isNullOrBlank() }.joinToString(", "), Type.small, c.muted, lines = 1); Txt("${tune.at + 1} / ${tune.list.size.coerceAtLeast(1)}", Type.small, c.muted, lines = 1) }
        }
        Column {
            Slide(part, Modifier.fillMaxWidth(), t("Posição na música"), onEnd = { tune.seek(it); held = false }) { held = true; part = it }
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Txt(FilesRepo.clock((part * tune.length).toLong()), Type.small, c.muted, Modifier.width(48.dp), lines = 1)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) { Tap(Ic.prev, t("Faixa anterior"), 36.dp) { tune.play(tune.at - 1) }; Tap(if (tune.on) Ic.pause else Ic.play, t("Tocar ou pausar"), 44.dp, on = true) { tune.toggle() }; Tap(Ic.next, t("Próxima faixa"), 36.dp) { tune.play(tune.at + 1) } }
                Txt(FilesRepo.clock(tune.length.toLong()), Type.small, c.muted, Modifier.width(48.dp), lines = 1, align = androidx.compose.ui.text.style.TextAlign.End)
            }
        }
    }
}
