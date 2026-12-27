package com.fglauncher.app.ui

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.view.KeyEvent
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.AndroidExternalSurface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import coil3.compose.AsyncImage
import com.fglauncher.app.core.t
import com.fglauncher.app.files.FileKind
import com.fglauncher.app.files.FilesRepo
import com.fglauncher.app.system.Notices
import com.fglauncher.app.system.NowPlaying
import com.fglauncher.app.system.Permissions
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.kit.Bud
import com.fglauncher.app.ui.kit.Empty
import com.fglauncher.app.ui.kit.HaloHost
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Icon
import com.fglauncher.app.ui.kit.LocalModals
import com.fglauncher.app.ui.kit.Line
import com.fglauncher.app.ui.kit.Meter
import com.fglauncher.app.ui.kit.OnBack
import com.fglauncher.app.ui.kit.Sheet
import com.fglauncher.app.ui.kit.Txt
import com.fglauncher.app.ui.kit.ease
import com.fglauncher.app.ui.kit.keepFocus
import com.fglauncher.app.ui.kit.lane
import com.fglauncher.app.ui.kit.pick
import com.fglauncher.app.ui.kit.rememberTouch
import com.fglauncher.app.ui.kit.tv
import kotlinx.coroutines.delay
import java.io.File

/** O reprodutor: o que toca em outros aplicativos, em tela cheia, e as fotos, músicas e vídeos da pessoa. */
class PlayerActivity : ScreenActivity() {
    override fun finish() { hub.backToDesk("filme"); super.finish() }
    override val keepOn = true
    private var kind by mutableStateOf<FileKind?>(null)
    private var files by mutableStateOf<List<String>>(emptyList())
    private var start by mutableIntStateOf(0)

    override fun onCreate(state: android.os.Bundle?) { take(intent); super.onCreate(state) }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); take(intent) }
    private fun take(i: Intent) { kind = i.getStringExtra("tipo")?.let(FileKind::valueOf); files = queue; start = i.getIntExtra("inicio", 0) }

    @Composable
    override fun Content() = when (kind) {
        FileKind.PHOTO -> Photos(files, start)
        FileKind.VIDEO -> Video(files, start)
        FileKind.MUSIC -> Music(files, start)
        else -> Elsewhere()
    }

    // ---- O que toca em outros aplicativos ----

    @Composable
    private fun Elsewhere() {
        val p by Notices.playing.collectAsState()
        val now = p
        if (now == null) {
            val allowed = hub.tv.access.collectAsState().value.notifications
            Box(Modifier.fillMaxSize(), Alignment.Center) { if (allowed) Empty(Ic.music, t("Nada tocando agora"), t("Abra o Spotify, o Deezer ou outro aplicativo de música e volte aqui."), t("Músicas do pendrive")) { FilesActivity.open(this@PlayerActivity) } else Empty(Ic.music, t("Falta uma permissão"), t("Para mostrar o que está tocando, o launcher precisa do acesso às notificações."), t("Liberar")) { Permissions.list(hub).first { it.id == "notices" }.ask() } }
            return
        }
        val c = now.controller.transportControls
        val position = rememberPosition(now)
        val cover = remember(now.art) { now.art?.asImageBitmap() }
        Disc(now.title, now.artist, now.album, cover, now.playing, position, now.duration, hub.apps.labelOf(now.pkg), onSeek = { by -> if (now.canSeek) c.seekTo((now.positionNow() + by).coerceIn(0, now.duration.coerceAtLeast(0))) }) { first ->
            Bud(Ic.prev, t("Anterior")) { c.skipToPrevious() }
            Bud(if (now.playing) Ic.pause else Ic.play, if (now.playing) t("Pausar") else t("Tocar"), requester = first) { if (now.playing) c.pause() else c.play() }
            Bud(Ic.next, t("Próxima")) { c.skipToNext() }
            Bud(Ic.openOut, t("Abrir {0}", hub.apps.labelOf(now.pkg))) { hub.apps.launch(now.pkg) }
        }
    }

    /** A capa grande de um lado, o disco saindo dela, e a cor da capa tomando a sala. */
    @Composable
    private fun Disc(title: String, artist: String, album: String, art: ImageBitmap?, playing: Boolean, position: Long, length: Long, source: String, onSeek: (Long) -> Unit, buttons: @Composable (FocusRequester) -> Unit) {
        val first = remember { FocusRequester() }
        LaunchedEffect(Unit) { repeat(12) { delay(50); if (runCatching { first.requestFocus() }.isSuccess) return@LaunchedEffect } }
        val spin = rememberInfiniteTransition(label = "disco")
        val turn by spin.animateFloat(0f, 360f, infiniteRepeatable(tween(9_000, easing = LinearEasing)), label = "giro")
        val out = ease(if (playing) 1f else 0.25f, 60f, 1f)
        Box(Modifier.fillMaxSize()) {
            // As cores saem da capa uma vez por música. Sem capa, ou com uma em preto e branco, valem as do tema.
            val own = listOf(Fg.c.accent, Fg.c.second, Fg.c.accent).map { androidx.compose.ui.graphics.lerp(it, Fg.c.deep, 0.45f).toArgb() }
            val tones by produceState(own, title, artist, art?.width) { value = art?.let { a -> kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { runCatching { moods(a.asAndroidBitmap()) }.getOrDefault(emptyList()) } }?.ifEmpty { null } ?: own }
            Mist(tones, Fg.c.deep.toArgb(), playing && Fg.conf.motion != com.fglauncher.app.core.Motion.REDUCED, Modifier.fillMaxSize())
            HaloHost(Modifier.fillMaxSize()) { Row(Modifier.fillMaxSize().padding(horizontal = 72.dp), Arrangement.spacedBy(64.dp), Alignment.CenterVertically) {
                Box(Modifier.width(400.dp).height(300.dp)) {
                    Canvas(Modifier.align(Alignment.CenterStart).size(280.dp).graphicsLayer { translationX = (20 + 108 * out).dp.toPx(); rotationZ = if (playing) turn else 0f }) {
                        drawCircle(Color(0xFF0C0A09))
                        for (i in 0..8) drawCircle(Color.White.copy(alpha = 0.055f), size.width * (0.47f - i * 0.03f), style = androidx.compose.ui.graphics.drawscope.Stroke(1.2.dp.toPx()))
                        drawCircle(Brush.sweepGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.13f), Color.Transparent, Color.Transparent, Color.White.copy(alpha = 0.10f), Color.Transparent)))
                        drawCircle(accentOf, size.width * 0.16f); drawCircle(Color(0xFF0C0A09), size.width * 0.02f)
                    }
                    Box(Modifier.align(Alignment.CenterStart).size(292.dp).shadow(26.dp, RoundedCornerShape(24.dp)).clip(RoundedCornerShape(24.dp)).background(Fg.c.raised), Alignment.Center) { if (art != null) Image(art, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) else Icon(Ic.disc, 110.dp, Fg.c.accent) }
                }
                Column(Modifier.weight(1f), Arrangement.spacedBy(8.dp)) {
                    if (source.isNotBlank()) Txt(source, Type.label, Fg.c.accent)
                    Txt(title, Type.hero.copy(fontSize = Type.hero.fontSize * 1.12f, lineHeight = Type.hero.lineHeight * 1.12f), lines = 3)
                    if (artist.isNotBlank()) Txt(artist, Type.title, Fg.c.text.copy(alpha = 0.82f), lines = 1)
                    if (album.isNotBlank() && album != title) Txt(album, Type.label, Fg.c.muted, lines = 1)
                    if (length > 0) {
                        val touch = rememberTouch()
                        Column(Modifier.padding(top = 20.dp).onPreviewKeyEvent { e -> val k = e.nativeKeyEvent; if (k.keyCode == KeyEvent.KEYCODE_DPAD_LEFT || k.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) { if (k.action == KeyEvent.ACTION_DOWN) onSeek(if (k.keyCode == KeyEvent.KEYCODE_DPAD_LEFT) -10_000 else 10_000); true } else false }.tv(touch, 14.dp, gap = 9.dp) { }) { Meter(position.toFloat() / length, Modifier.fillMaxWidth()) }
                        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { Txt(FilesRepo.clock(position), Type.small, Fg.c.muted); Txt(FilesRepo.clock(length), Type.small, Fg.c.muted) }
                    }
                    Row(Modifier.padding(top = 14.dp).lane(), Arrangement.spacedBy(10.dp)) { buttons(first) }
                }
            } }
        }
    }

    private val accentOf = Color(0xFFE4AB6B)

    // ---- Músicas da pessoa ----

    @Composable
    private fun Music(files: List<String>, start: Int) {
        val context = LocalContext.current
        val modals = LocalModals.current
        var at by remember { mutableIntStateOf(start) }
        var playing by remember { mutableStateOf(true) }
        var position by remember { mutableLongStateOf(0L) }
        var shuffle by remember { mutableStateOf(false) }
        var repeatAll by remember { mutableStateOf(true) }
        val player = remember(files) {
            ExoPlayer.Builder(context).build().apply { setAudioAttributes(androidx.media3.common.AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true); setMediaItems(files.map { MediaItem.fromUri(android.net.Uri.fromFile(File(it))) }, start, 0); repeatMode = Player.REPEAT_MODE_ALL; playWhenReady = true; prepare() }
        }
        DisposableEffect(player) {
            val l = object : Player.Listener {
                override fun onMediaItemTransition(i: MediaItem?, reason: Int) { at = player.currentMediaItemIndex }
                override fun onIsPlayingChanged(on: Boolean) { playing = on }
                override fun onPlayerError(e: PlaybackException) { hub.toast(t("Esta música não pôde ser aberta")); if (player.hasNextMediaItem()) { player.seekToNextMediaItem(); player.prepare() } }
            }
            player.addListener(l)
            onDispose { player.release() }
        }
        LaunchedEffect(player) { while (true) { position = player.currentPosition; delay(400) } }
        if (files.isEmpty()) { LaunchedEffect(Unit) { finish() }; return }
        val tag by produceState<FilesRepo.Tag?>(null, at) { value = hub.files.tag(File(files[at])) }
        val art = remember(tag) { tag?.art?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() } }
        // Os botões de música do controle, quando ele tem.
        fun media(code: Int): Boolean { when (code) {
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> if (player.playWhenReady) player.pause() else player.play()
            KeyEvent.KEYCODE_MEDIA_PLAY -> player.play()
            KeyEvent.KEYCODE_MEDIA_PAUSE, KeyEvent.KEYCODE_MEDIA_STOP -> player.pause()
            KeyEvent.KEYCODE_MEDIA_NEXT -> player.seekToNext()
            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> player.seekToPrevious()
            else -> return false
        }; return true }
        Box(Modifier.fillMaxSize().onPreviewKeyEvent { e -> e.nativeKeyEvent.let { it.action == KeyEvent.ACTION_DOWN && it.repeatCount == 0 && media(it.keyCode) } }) { Disc(tag?.title ?: File(files[at]).nameWithoutExtension, tag?.artist.orEmpty(), tag?.album.orEmpty(), art, playing, position, tag?.length ?: 0, t("{0} de {1}", at + 1, files.size), onSeek = { by -> player.seekTo((player.currentPosition + by).coerceAtLeast(0)) }) { first ->
            Bud(Ic.prev, t("Anterior")) { player.seekToPrevious() }
            Bud(if (playing) Ic.pause else Ic.play, if (playing) t("Pausar") else t("Tocar"), requester = first) { if (playing) player.pause() else player.play() }
            Bud(Ic.next, t("Próxima")) { player.seekToNext() }
            Bud(Ic.shuffle, t("Embaralhar"), on = shuffle) { shuffle = !shuffle; player.shuffleModeEnabled = shuffle }
            Bud(Ic.repeat, if (repeatAll) t("Repetir todas") else t("Repetir esta"), on = !repeatAll) { repeatAll = !repeatAll; player.repeatMode = if (repeatAll) Player.REPEAT_MODE_ALL else Player.REPEAT_MODE_ONE }
            Bud(Ic.list, t("Lista")) { modals.pick(t("Lista"), files.mapIndexed { i, f -> i to File(f).nameWithoutExtension }, at) { player.seekTo(it, 0); player.play() } }
        } }
    }

    // ---- Vídeos da pessoa ----

    @OptIn(UnstableApi::class)
    @Composable
    private fun Video(files: List<String>, start: Int) {
        val context = LocalContext.current
        val modals = LocalModals.current
        var at by remember { mutableIntStateOf(start) }
        var playing by remember { mutableStateOf(true) }
        var position by remember { mutableLongStateOf(0L) }
        var ratio by remember { mutableFloatStateOf(16f / 9) }
        var cues by remember { mutableStateOf("") }
        var bar by remember { mutableIntStateOf(1) }
        var shown by remember { mutableStateOf(true) }
        var error by remember { mutableStateOf(false) }
        val marks = remember { getSharedPreferences("posicoes", MODE_PRIVATE) }
        val focus = remember { FocusRequester() }
        val touch = rememberTouch()
        val player = remember { ExoPlayer.Builder(context).setSeekBackIncrementMs(10_000).setSeekForwardIncrementMs(10_000).build().apply { setAudioAttributes(androidx.media3.common.AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true); playWhenReady = true } }
        fun note() { if (player.duration > 0) marks.edit().putLong(files[at], if (player.duration - player.currentPosition < 60_000) 0 else player.currentPosition).apply() }
        DisposableEffect(player) {
            val l = object : Player.Listener {
                override fun onVideoSizeChanged(s: VideoSize) { if (s.height > 0) ratio = s.width * s.pixelWidthHeightRatio / s.height }
                override fun onIsPlayingChanged(on: Boolean) { playing = on; bar++ }
                override fun onCues(c: CueGroup) { cues = c.cues.mapNotNull { it.text }.joinToString("\n") }
                override fun onPlayerError(e: PlaybackException) { error = true }
                override fun onPlaybackStateChanged(s: Int) { if (s == Player.STATE_ENDED) { note(); if (at < files.lastIndex) at++ else finish() } }
            }
            player.addListener(l)
            onDispose { note(); player.release() }
        }
        LaunchedEffect(at) {
            error = false
            val f = File(files[at])
            // Legenda com o mesmo nome do vídeo, ao lado dele, entra sozinha.
            val subs = f.parentFile?.listFiles().orEmpty().filter { it.nameWithoutExtension.startsWith(f.nameWithoutExtension) && it.extension.lowercase() in setOf("srt", "vtt", "ass", "ssa") }.map { s ->
                MediaItem.SubtitleConfiguration.Builder(android.net.Uri.fromFile(s)).setMimeType(when (s.extension.lowercase()) { "vtt" -> MimeTypes.TEXT_VTT; "srt" -> MimeTypes.APPLICATION_SUBRIP; else -> MimeTypes.TEXT_SSA }).setLabel(s.name).setSelectionFlags(C.SELECTION_FLAG_DEFAULT).build()
            }
            player.setMediaItem(MediaItem.Builder().setUri(android.net.Uri.fromFile(f)).setSubtitleConfigurations(subs).build(), marks.getLong(files[at], 0))
            player.prepare()
        }
        LaunchedEffect(player) { while (true) { position = player.currentPosition; delay(400) } }
        LaunchedEffect(bar, playing) { shown = true; if (playing) { delay(3_800); shown = false } }
        LaunchedEffect(Unit) { repeat(12) { delay(50); if (runCatching { focus.requestFocus() }.isSuccess) return@LaunchedEffect } }
        // Fora da tela, devolve o decodificador: muitas TVs só têm um de 4K. A posição continua guardada no reprodutor.
        LifecycleEventEffect(Lifecycle.Event.ON_STOP) { note(); player.pause(); player.stop() }
        LifecycleEventEffect(Lifecycle.Event.ON_START) { if (player.mediaItemCount > 0 && player.playbackState == Player.STATE_IDLE && player.playerError == null) player.prepare() }
        Box(Modifier.fillMaxSize().background(Color.Black).onPreviewKeyEvent { e ->
            val k = e.nativeKeyEvent
            if (k.action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
            val jump = if (k.repeatCount > 8) 60_000L else if (k.repeatCount > 2) 30_000L else 10_000L
            when (k.keyCode) {
                KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MEDIA_REWIND -> { player.seekTo((player.currentPosition - jump).coerceAtLeast(0)); bar++; true }
                KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> { player.seekTo((player.currentPosition + jump).coerceAtMost(player.duration.coerceAtLeast(0))); bar++; true }
                KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_UP -> { modals.open { close -> Sheet(File(files[at]).nameWithoutExtension) { TrackLines(player, close); Line(t("Velocidade"), glyph = Ic.gauge, value = "${player.playbackParameters.speed}x") { close(); modals.pick(t("Velocidade"), listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f).map { it to "${it}x" }, player.playbackParameters.speed) { player.setPlaybackSpeed(it) } }; if (files.size > 1) Line(t("Outros vídeos"), glyph = Ic.list) { close(); modals.pick(t("Outros vídeos"), files.mapIndexed { i, f -> i to File(f).nameWithoutExtension }, at) { note(); at = it } }; Line(t("Começar de novo"), glyph = Ic.undo) { player.seekTo(0); close() } } }; true }
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> { player.playWhenReady = !player.playWhenReady; true }
                else -> false
            }
        }, Alignment.Center) {
            Box(Modifier.fillMaxSize().tv(touch, 0.dp, gap = 300.dp, requester = focus) { player.playWhenReady = !player.playWhenReady })
            AndroidExternalSurface(Modifier.aspectRatio(ratio.coerceIn(0.4f, 3.2f), matchHeightConstraintsFirst = ratio < 16f / 9)) { onSurface { s, _, _ -> player.setVideoSurface(s); s.onDestroyed { player.setVideoSurface(null) } } }
            if (cues.isNotBlank()) Txt(cues, Type.title.copy(shadow = androidx.compose.ui.graphics.Shadow(Color.Black, blurRadius = 10f)), Color.White, Modifier.align(Alignment.BottomCenter).padding(bottom = if (shown) 120.dp else 40.dp, start = 80.dp, end = 80.dp), align = TextAlign.Center)
            if (error) Txt(t("Esta TV não consegue abrir este vídeo"), Type.heading, Color.White)
            AnimatedVisibility(shown, Modifier.align(Alignment.BottomCenter), fadeIn(), fadeOut()) {
                Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f)))).padding(horizontal = 52.dp, vertical = 32.dp), Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) { Icon(if (playing) Ic.play else Ic.pause, 24.dp, Fg.c.accent, true); Txt(File(files[at]).nameWithoutExtension, Type.title, Color.White, lines = 1) }
                    Meter(position.toFloat() / player.duration.coerceAtLeast(1), Modifier.fillMaxWidth())
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { Txt("${FilesRepo.clock(position)} / ${FilesRepo.clock(player.duration.coerceAtLeast(0))}", Type.small, Color.White.copy(alpha = 0.85f)); Txt(t("Lados avançam e voltam. Baixo abre legendas e áudio."), Type.small, Color.White.copy(alpha = 0.7f)) }
                }
            }
        }
    }

    // ---- Fotos da pessoa ----

    @Composable
    private fun Photos(files: List<String>, start: Int) {
        var at by remember { mutableIntStateOf(start) }
        var show by remember { mutableStateOf(false) }
        var hint by remember { mutableStateOf(true) }
        var zoom by remember(at) { mutableFloatStateOf(1f) }
        val z = ease(zoom)
        val focus = remember { FocusRequester() }
        val touch = rememberTouch()
        LaunchedEffect(Unit) { repeat(12) { delay(50); if (runCatching { focus.requestFocus() }.isSuccess) return@LaunchedEffect } }
        LaunchedEffect(at, hint) { if (hint) { delay(3_500); hint = false } }
        LaunchedEffect(at, show) { if (show) { delay(6_000); at = (at + 1) % files.size } }
        Box(Modifier.fillMaxSize().background(Color.Black).onPreviewKeyEvent { e ->
            val k = e.nativeKeyEvent
            if (k.action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
            when (k.keyCode) {
                KeyEvent.KEYCODE_DPAD_RIGHT -> { at = (at + 1) % files.size; true }
                KeyEvent.KEYCODE_DPAD_LEFT -> { at = (at + files.size - 1) % files.size; true }
                KeyEvent.KEYCODE_DPAD_UP -> { zoom = (zoom + 0.5f).coerceAtMost(4f); true }
                KeyEvent.KEYCODE_DPAD_DOWN -> { zoom = (zoom - 0.5f).coerceAtLeast(1f); true }
                else -> false
            }
        }.tv(touch, 0.dp, gap = 300.dp, requester = focus) { show = !show; hint = true }) {
            AnimatedContent(at, transitionSpec = { (fadeIn(tween(700)) + scaleIn(tween(1_100), 1.05f)) togetherWith fadeOut(tween(700)) }, label = "foto") { i -> AsyncImage(File(files[i]), null, Modifier.fillMaxSize().graphicsLayer { if (i == at) { scaleX = z; scaleY = z } }, contentScale = ContentScale.Fit) }
            if (hint) Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 30.dp).background(Color.Black.copy(alpha = 0.6f), CircleShape).padding(horizontal = 20.dp, vertical = 10.dp)) { Txt(if (show) t("Apresentação ligada. OK para.") else t("{0} de {1}. OK começa a apresentação. Cima aproxima.", at + 1, files.size), Type.small, Color.White) }
        }
    }

    companion object {
        /** A fila vai por aqui: milhares de caminhos não cabem num pedido entre telas. */
        private var queue: List<String> = emptyList()
        fun nowPlaying(context: Context) = context.startActivity(Intent(context, PlayerActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        fun play(context: Context, kind: FileKind, files: List<String>, at: Int) { queue = files; context.startActivity(Intent(context, PlayerActivity::class.java).putExtra("tipo", kind.name).putExtra("inicio", at.coerceAtLeast(0)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}
