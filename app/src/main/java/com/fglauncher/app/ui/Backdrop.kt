package com.fglauncher.app.ui

import android.graphics.Bitmap
import android.view.Surface
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.AndroidExternalSurface
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.fglauncher.app.Hub
import com.fglauncher.app.core.AmbientKind
import com.fglauncher.app.core.Http
import com.fglauncher.app.core.Motion
import com.fglauncher.app.data.Aerial
import com.fglauncher.app.data.AerialRepo
import com.fglauncher.app.data.Photo
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.kit.Txt
import kotlinx.coroutines.delay

/** Tudo o que fica atrás da interface: fundo vivo, foto ou vídeo, o véu que garante a leitura e o reflexo do aplicativo em foco. */
@Composable
fun Backdrop(hub: Hub, veiled: Boolean, glow: Color?) {
    val conf = Fg.conf
    val c = Fg.c
    Box(Modifier.fillMaxSize().background(c.deep)) {
        when (conf.ambient) {
            AmbientKind.LIVING -> Crossfade(conf.living, animationSpec = tween(900), label = "fundo") { LivingArt(it, Modifier.fillMaxSize()) }
            AmbientKind.PHOTO -> PhotoWall(hub)
            AmbientKind.AERIAL -> AerialWall(hub) {}
            AmbientKind.PLAIN -> Unit
        }
        val veil = conf.veil / 100f
        val strong by animateColorAsState(c.deep.copy(alpha = if (veiled) 0.80f else 0f), tween(420), label = "véu")
        if (conf.ambient != AmbientKind.PLAIN) Box(Modifier.fillMaxSize().drawBehind {
            drawRect(Brush.verticalGradient(0f to c.deep.copy(alpha = veil * 0.55f), 0.42f to c.deep.copy(alpha = veil * 0.42f), 1f to c.deep.copy(alpha = (veil * 1.75f).coerceAtMost(0.94f))))
            // O véu mais forte fica do lado do relógio, também nas línguas escritas da direita para a esquerda.
            val side = c.deep.copy(alpha = veil * 0.85f)
            drawRect(if (layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl) Brush.horizontalGradient(0.4f to Color.Transparent, 1f to side) else Brush.horizontalGradient(0f to side, 0.6f to Color.Transparent))
        })
        val shine by animateColorAsState(glow?.copy(alpha = if (c.dark) 0.20f else 0.13f) ?: Color.Transparent, tween(520), label = "reflexo")
        Box(Modifier.fillMaxSize().drawBehind { if (shine.alpha > 0.01f) drawRect(Brush.radialGradient(listOf(shine, Color.Transparent), Offset(size.width * 0.5f, size.height * 1.04f), size.width * 0.62f)) })
        Box(Modifier.fillMaxSize().background(strong))
    }
}

@Composable
private fun rememberPhoto(hub: Hub): Pair<Photo, Bitmap>? {
    val conf = Fg.conf
    val photo by hub.photos.now.collectAsState()
    LaunchedEffect(conf.photoSource, conf.photoTopic, conf.photoPinned, conf.photoEvery) {
        while (true) {
            runCatching { hub.photos.next() }
            if (conf.photoPinned.isNotEmpty() || conf.photoEvery <= 0) break
            delay(conf.photoEvery * 60_000L)
        }
    }
    val shown by produceState<Pair<Photo, Bitmap>?>(null, photo) { photo?.let { p -> hub.photos.bitmap(p, 1920, 1080)?.let { value = p to it } } }
    return shown
}

@Composable
private fun PhotoWall(hub: Hub) {
    val shown = rememberPhoto(hub)
    if (shown == null) LivingArt("crema", Modifier.fillMaxSize())
    val still = Fg.conf.motion == Motion.REDUCED
    AnimatedContent(shown, transitionSpec = { fadeIn(tween(1400)) togetherWith fadeOut(tween(1400)) }, label = "foto") { s ->
        if (s != null) {
            // Aproxima-se quase sem se notar: dá vida à foto e evita imagem parada na tela.
            val zoom = remember { Animatable(1f) }
            LaunchedEffect(Unit) { if (!still) zoom.animateTo(1.07f, tween(90_000, easing = LinearEasing)) }
            Image(s.second.asImageBitmap(), null, Modifier.fillMaxSize().graphicsLayer { scaleX = zoom.value; scaleY = zoom.value }, contentScale = ContentScale.Crop)
        }
    }
}

/** Vídeos em sequência, com escurecimento suave na troca. Sem internet, cai no fundo vivo. */
@OptIn(UnstableApi::class)
@Composable
fun AerialWall(hub: Hub, onPlace: (Pair<String, String>?) -> Unit) {
    val context = LocalContext.current
    val conf = Fg.conf
    var failed by remember { mutableStateOf(false) }
    val cover = remember { Animatable(1f) }
    val player = remember {
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(DefaultDataSource.Factory(context, DefaultHttpDataSource.Factory().setUserAgent(Http.AGENT).setAllowCrossProtocolRedirects(true))))
            .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(8_000, 24_000, 1_200, 2_500).setTargetBufferBytes(28 * 1024 * 1024).build())
            .build().apply { volume = 0f; playWhenReady = true; repeatMode = Player.REPEAT_MODE_OFF }
    }
    DisposableEffect(player) { onDispose { player.release() } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { player.pause() }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { player.play() }
    var ratio by remember { mutableStateOf(16f / 9) }
    DisposableEffect(player) {
        val l = object : Player.Listener { override fun onVideoSizeChanged(v: androidx.media3.common.VideoSize) { if (v.height > 0) ratio = (v.width * v.pixelWidthHeightRatio / v.height).coerceIn(1.2f, 3f) } }
        player.addListener(l)
        onDispose { player.removeListener(l) }
    }
    LaunchedEffect(player, conf.aerialSources, conf.aerialQuality, conf.aerialCustom) {
        val list = runCatching { hub.aerial.list() }.getOrDefault(emptyList()).shuffled()
        if (list.isEmpty()) { failed = true; return@LaunchedEffect }
        var errors = 0
        var at = 0
        while (errors < 6) {
            val a: Aerial = list[at++ % list.size]
            val url = hub.aerial.pick(a) ?: continue
            onPlace(AerialRepo.place(a, 0) to a.credit)
            player.setMediaItem(MediaItem.fromUri(url))
            player.prepare()
            var waited = 0
            while (player.playbackState != Player.STATE_READY && player.playerError == null && waited < 400) { delay(60); waited++ }
            if (player.playbackState != Player.STATE_READY) {
                // Uma segunda chance no arquivo mais compatível antes de pular.
                val safe = a.safe ?: a.hd
                if (safe != null && safe != url) { player.setMediaItem(MediaItem.fromUri(safe)); player.prepare(); waited = 0; while (player.playbackState != Player.STATE_READY && player.playerError == null && waited < 300) { delay(60); waited++ } }
                if (player.playbackState != Player.STATE_READY) { errors++; continue }
            }
            errors = 0
            failed = false
            delay(180)
            cover.animateTo(0f, tween(1_300))
            var second = -1
            while (player.playbackState == Player.STATE_READY || player.playbackState == Player.STATE_BUFFERING) {
                val s = (player.currentPosition / 1000).toInt()
                if (s != second) { second = s; onPlace(AerialRepo.place(a, s) to a.credit) }
                if (player.duration > 0 && player.duration - player.currentPosition < 1_600) break
                delay(400)
            }
            cover.animateTo(1f, tween(1_100))
        }
        failed = true
        onPlace(null)
    }
    Box(Modifier.fillMaxSize()) {
        if (failed) LivingArt(conf.living, Modifier.fillMaxSize())
        else {
            // Cobre a tela sem esticar: o que passa do 16:9 fica para fora das bordas.
            androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize().clipToBounds(), androidx.compose.ui.Alignment.Center) {
                val wide = maxWidth / maxHeight
                val w = if (ratio > wide) maxHeight * ratio else maxWidth
                AndroidExternalSurface(Modifier.requiredSize(w, w / ratio)) {
                    onSurface { surface: Surface, _, _ -> player.setVideoSurface(surface); surface.onDestroyed { player.setVideoSurface(null) } }
                }
            }
            val dark = Fg.c.deep
            Box(Modifier.fillMaxSize().drawBehind { drawRect(dark.copy(alpha = cover.value)) })
        }
    }
}

/** O modo calmo: a imagem toma a tela, só com a hora e o lugar. É também a proteção de tela da TV. */
@Composable
fun CalmScreen(hub: Hub, style: AmbientKind) {
    val conf = Fg.conf
    var place by remember { mutableStateOf<Pair<String, String>?>(null) }
    var corner by remember { mutableIntStateOf(0) }
    // Muda de canto de tempos em tempos: nada fica marcado na tela.
    LaunchedEffect(Unit) { while (true) { delay(240_000); corner = (corner + 1) % 4 } }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        when (style) {
            AmbientKind.AERIAL -> AerialWall(hub) { place = it }
            AmbientKind.PHOTO -> if (conf.artFrame) Gallery(hub) { place = it } else { PhotoWall(hub); val p by hub.photos.now.collectAsState(); LaunchedEffect(p) { place = p?.let { it.title to listOf(it.author, it.license).filter(String::isNotBlank).joinToString(", ") } } }
            AmbientKind.LIVING -> LivingArt(conf.living, Modifier.fillMaxSize())
            AmbientKind.PLAIN -> Unit
        }
        if (style != AmbientKind.PHOTO || !conf.artFrame) {
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.55f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.55f))))
            val where = listOf(Alignment.BottomStart, Alignment.BottomEnd, Alignment.TopEnd, Alignment.TopStart)[corner]
            AnimatedContent(where, Modifier.fillMaxSize(), transitionSpec = { fadeIn(tween(1500)) togetherWith fadeOut(tween(1500)) }, contentAlignment = Alignment.Center, label = "canto") { a ->
                Box(Modifier.fillMaxSize().padding(horizontal = 52.dp, vertical = 40.dp), a) {
                    Column(horizontalAlignment = if (a == Alignment.BottomEnd || a == Alignment.TopEnd) Alignment.End else Alignment.Start) {
                        val soft = Shadow(Color.Black.copy(alpha = 0.5f), Offset(0f, 2f), 14f)
                        if (conf.aerialClock) Txt(rememberClock().first, Type.clock.copy(fontSize = Type.clock.fontSize * 0.62f, lineHeight = Type.clock.lineHeight * 0.62f, shadow = soft), Color.White)
                        if (conf.aerialPlace) place?.let { (title, credit) ->
                            if (title.isNotBlank()) Txt(title, Type.heading.copy(shadow = soft), Color.White.copy(alpha = 0.94f), lines = 1)
                            if (credit.isNotBlank()) Txt(credit, Type.small.copy(shadow = soft), Color.White.copy(alpha = 0.68f), lines = 1)
                        }
                    }
                }
            }
        }
    }
}

/** Modo galeria: a obra inteira, emoldurada com passe-partout, como um quadro na parede. */
@Composable
private fun Gallery(hub: Hub, onPlace: (Pair<String, String>?) -> Unit) {
    val shown = rememberPhoto(hub)
    LaunchedEffect(shown?.first?.id) { onPlace(null) }
    val mat = Color(0xFFEDE8DF)
    Box(Modifier.fillMaxSize().background(mat)) {
        AnimatedContent(shown, Modifier.fillMaxSize(), transitionSpec = { fadeIn(tween(2200)) togetherWith fadeOut(tween(1600)) }, contentAlignment = Alignment.Center, label = "quadro") { s ->
            if (s != null) Column(Modifier.fillMaxSize().padding(top = 44.dp, bottom = 26.dp), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) {
                Box(Modifier.weight(1f).aspectRatio((s.second.width.toFloat() / s.second.height).coerceIn(0.6f, 1.72f), matchHeightConstraintsFirst = true).shadow(3.dp).border(1.dp, Color(0x33000000)).padding(1.dp)) {
                    Image(s.second.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    Box(Modifier.fillMaxSize().background(Brush.linearGradient(0f to Color(0x30000000), 0.035f to Color.Transparent)))
                }
                Txt(listOf(s.first.title, s.first.author).filter(String::isNotBlank).joinToString(". "), Type.small, Color(0xFF5B5247), lines = 1)
            }
        }
    }
}
