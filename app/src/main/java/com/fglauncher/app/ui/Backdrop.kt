package com.fglauncher.app.ui

import android.graphics.Bitmap
import android.view.Surface
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.AndroidExternalSurface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.MediaItem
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
import com.fglauncher.app.data.AppsRepo
import com.fglauncher.app.data.Photo
import com.fglauncher.app.system.Fluid
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.LocalPalette
import com.fglauncher.app.theme.Palette
import com.fglauncher.app.theme.Themes
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.kit.Backing
import com.fglauncher.app.ui.kit.Mola
import com.fglauncher.app.ui.kit.Txt
import com.fglauncher.app.ui.kit.frost
import com.fglauncher.app.ui.kit.rememberMola
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext

/** As medidas, em pontos, em que o fundo é desenhado: as mesmas da interface. */
@Composable
private fun wallSize(): Pair<Int, Int> {
    val m = LocalContext.current.resources.displayMetrics
    val w = LocalDrawWidth.current.takeIf { it > 0 } ?: m.widthPixels.coerceAtMost(2560)
    return w to (w.toLong() * m.heightPixels / m.widthPixels).toInt()
}

/** Largura em que a tela está sendo desenhada, quando é menor que a da TV; ver [com.fglauncher.app.ui.kit.Palco]. */
val LocalDrawWidth = staticCompositionLocalOf { 0 }

@Composable
fun rememberLook(id: String, veil: Int = 0): Look {
    val p = LocalPalette.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    return remember(id, p, veil, rtl) { Look.of(id, p, veil, rtl) }
}

/**
 * Tudo o que fica atrás da interface: fundo vivo, foto ou vídeo, com o véu de leitura já pintado neles, o reflexo do
 * aplicativo em foco e a camada que acalma o fundo nas outras telas. Entrega em [backing] a cópia que o vidro usa.
 */
@Composable
fun Backdrop(hub: Hub, veiled: Boolean, glow: () -> Color?, backing: MutableState<Backing?>, darkWall: MutableState<Boolean>) {
    val conf = Fg.conf
    val c = Fg.c
    Box(Modifier.fillMaxSize().then(if (conf.ambient == AmbientKind.PLAIN) Modifier.background(c.base) else Modifier)) {
        when (conf.ambient) {
            AmbientKind.LIVING -> LivingWall(rememberLook(conf.living, conf.veil), Modifier.fillMaxSize(), backing)
            AmbientKind.PHOTO -> PhotoWall(hub, conf.veil, backing, darkWall)
            AmbientKind.AERIAL -> { AerialWall(hub) {}; Veil(conf.veil); LaunchedEffect(Unit) { backing.value = null; darkWall.value = true } }
            AmbientKind.PLAIN -> LaunchedEffect(Unit) { backing.value = null }
        }
        if (conf.tintFromApp && conf.ambient != AmbientKind.AERIAL) Reflection(glow)
        val calm = rememberMola(if (veiled) 1f else 0f, 420f)
        val wash = c.deep.copy(alpha = if (conf.glass > 0) 0.42f else if (c.dark) 0.80f else 0.76f)
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = calm.value.coerceIn(0f, 1f); compositingStrategy = CompositingStrategy.ModulateAlpha }.background(wash))
    }
}

/** O tom escuro do tema em uso, para o véu de fotos escuras e de vídeos. */
@Composable
private fun rememberDarkDeep(): Color { val conf = Fg.conf; return remember(conf.theme, conf.photoHue) { Color(Palette.of(Themes.of(conf.theme, conf.photoHue), true).deep) } }

/** O véu para quando o fundo é um vídeo e não dá para pintá-lo antes. */
@Composable
private fun Veil(amount: Int) {
    val v = amount / 100f
    val deep = rememberDarkDeep()
    Box(Modifier.fillMaxSize().drawWithCache {
        val down = Brush.verticalGradient(0f to deep.copy(alpha = v * 0.75f), 0.42f to deep.copy(alpha = v * 0.60f), 1f to deep.copy(alpha = (v * 1.75f).coerceAtMost(0.94f)))
        onDrawBehind { drawRect(down) }
    })
}

/**
 * O reflexo, na base da tela, da cor do aplicativo em foco. Só aparece depois que o foco para: enquanto a pessoa passa pelos
 * aplicativos, ele não gasta nada.
 */
@Composable
private fun BoxScope.Reflection(glow: () -> Color?) {
    val dark = Fg.c.dark
    val shown = remember { mutableStateOf(Color.Transparent) }
    val k = remember { Mola(0f, 160f) }
    LaunchedEffect(Unit) {
        snapshotFlow { glow() }.collectLatest { c ->
            delay(260)
            while (Fluid.busy(240)) delay(80)
            if (c == null) k.to(0f) else { if (k.goal > 0f && shown.value != c) { k.to(0f); delay(170) }; shown.value = c; k.to(1f) }
        }
    }
    Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(0.44f).graphicsLayer { alpha = k.value.coerceIn(0f, 1f) * (if (dark) 0.24f else 0.20f); compositingStrategy = CompositingStrategy.ModulateAlpha }.drawBehind {
        val c = shown.value
        // Uma elipse que se apaga antes de chegar à borda de cima: não pode aparecer um corte.
        if (c.alpha > 0f) scale(2.1f, 1f, Offset(size.width * 0.5f, size.height)) { drawRect(Brush.radialGradient(0f to c, 0.45f to c.copy(alpha = 0.38f), 1f to Color.Transparent, center = Offset(size.width * 0.5f, size.height * 1.08f), radius = size.height * 1.06f)) }
    })
}

/** Um fundo vivo: imagens em resolução cheia que chegam prontas do [ArtRoom]. */
@Composable
fun LivingWall(look: Look, modifier: Modifier = Modifier, backing: MutableState<Backing?>? = null) {
    val (w, h) = wallSize()
    val still = Fg.conf.motion == Motion.REDUCED
    val glass = Fg.conf.glass > 0
    val picture = remember { mutableStateOf<ImageBitmap?>(null) }
    val live = remember(w, h) { ArtRoom.Live(w, h) { picture.value = it.asImageBitmap() } }
    DisposableEffect(live) { onDispose { live.close() } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { live.awake(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { live.awake(true) }
    LaunchedEffect(live, look, still) { live.moving = !still; live.show(look) }
    if (backing != null) LaunchedEffect(look, glass) {
        if (!glass) { backing.value = null; return@LaunchedEffect }
        while (true) { ArtRoom.still(look, 480, 270)?.let { b -> backing.value = withContext(Dispatchers.Default) { frost(b) } }; do delay(6_000) while (Fluid.busy(3_000)) }
    }
    val blank = Color(look.deep)
    Canvas(modifier) { picture.value?.let { drawImage(it, dstSize = IntSize(size.width.toInt(), size.height.toInt()), filterQuality = FilterQuality.Low, blendMode = BlendMode.Src) } ?: drawRect(blank) }
}

/** Um relógio lento que só anda enquanto ninguém navega: move a foto sem disputar a placa de vídeo com a interface. */
@Composable
private fun rememberDrift(key: Any?, seconds: Int, on: Boolean): State<Float> {
    val v = remember(key) { mutableFloatStateOf(0f) }
    LaunchedEffect(key, on) { while (on && v.floatValue < 1f) { delay(66); if (!Fluid.busy(900)) v.floatValue = (v.floatValue + 0.066f / seconds).coerceAtMost(1f) } }
    return v
}

@Composable
private fun rememberPhoto(hub: Hub, w: Int = 1920, h: Int = 1080): Pair<Photo, Bitmap>? {
    val conf = Fg.conf
    val photo by hub.photos.now.collectAsState()
    LaunchedEffect(conf.photoSource, conf.photoTopic, conf.photoPinned, conf.photoEvery) {
        while (true) {
            runCatching { hub.photos.next() }
            if (conf.photoPinned.isNotEmpty() || conf.photoEvery <= 0) break
            delay(conf.photoEvery * 60_000L)
        }
    }
    val shown by produceState<Pair<Photo, Bitmap>?>(null, photo) { photo?.let { p -> hub.photos.bitmap(p, w, h)?.let { value = p to it } } }
    return shown
}

/** Recorta a foto no tamanho da tela e pinta o véu nela de uma vez: na hora de desenhar, é uma imagem só. */
private suspend fun bake(photo: Bitmap, w: Int, h: Int, deep: Int, veil: Float, rtl: Boolean): Bitmap = withContext(Dispatchers.Default) {
    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(out)
    val k = maxOf(w / photo.width.toFloat(), h / photo.height.toFloat())
    val m = android.graphics.Matrix().apply { setScale(k, k); postTranslate((w - photo.width * k) / 2, (h - photo.height * k) / 2) }
    canvas.drawBitmap(photo, m, android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG or android.graphics.Paint.DITHER_FLAG))
    if (veil > 0f) {
        fun tone(a: Float) = (deep and 0xFFFFFF) or ((a.coerceIn(0f, 0.94f) * 255).toInt() shl 24)
        val paint = android.graphics.Paint(android.graphics.Paint.DITHER_FLAG)
        paint.shader = android.graphics.LinearGradient(0f, 0f, 0f, h.toFloat(), intArrayOf(tone(veil * 0.55f), tone(veil * 0.42f), tone(veil * 1.75f)), floatArrayOf(0f, 0.42f, 1f), android.graphics.Shader.TileMode.CLAMP)
        canvas.drawPaint(paint)
        // O véu mais forte fica do lado do relógio, também nas línguas escritas da direita para a esquerda.
        paint.shader = android.graphics.LinearGradient(if (rtl) w.toFloat() else 0f, 0f, if (rtl) w * 0.4f else w * 0.6f, 0f, tone(veil * 0.85f), tone(0f), android.graphics.Shader.TileMode.CLAMP)
        canvas.drawPaint(paint)
    }
    out.setHasAlpha(false)
    out.copy(Bitmap.Config.HARDWARE, false)?.also { out.recycle() } ?: out
}

@Composable
private fun PhotoWall(hub: Hub, veil: Int = 0, backing: MutableState<Backing?>? = null, darkWall: MutableState<Boolean>? = null) {
    val conf = Fg.conf
    val (w, h) = wallSize()
    val shown = rememberPhoto(hub, w, h)
    val light = LocalPalette.current.deep
    val night = rememberDarkDeep().toArgb()
    val always = Fg.c.dark
    val v = veil / 100f
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    // Foto escura ou de meio-tom ganha véu escuro e letra clara; só as bem claras ficam com letra escura.
    val ready by produceState<Bitmap?>(null, shown, light, night, always, v, rtl) {
        shown?.let { s ->
            val dim = always || withContext(Dispatchers.Default) { AppsRepo.brightness(s.second) } < 0.66f
            value = bake(s.second, w, h, if (dim) night else light, v, rtl)
            darkWall?.value = dim
        }
    }
    LaunchedEffect(ready, conf.glass > 0) { backing?.value = if (conf.glass > 0) ready?.let { withContext(Dispatchers.Default) { frost(it) } } else null }
    // O matiz da foto alimenta o tema "Da foto".
    LaunchedEffect(shown?.first?.id) { shown?.let { s -> val hue = withContext(Dispatchers.Default) { AppsRepo.hueOf(s.second) }; if (hue >= 0 && hue != hub.store.now.photoHue) hub.store.edit { it.copy(photoHue = hue) } } }
    if (ready == null) LivingWall(rememberLook(conf.living, veil), Modifier.fillMaxSize())
    // Duas camadas: a nova aparece por cima da antiga.
    val layers = remember { mutableStateListOf<Bitmap>() }
    LaunchedEffect(ready) { ready?.let { b -> layers += b; delay(1_500); while (layers.size > 1 && layers.first() !== b) layers.removeAt(0) } }
    layers.forEach { b ->
        key(b) {
            val k = remember { Mola(0f, 14f) }
            LaunchedEffect(Unit) { k.to(1f) }
            val drift = rememberDrift(b, 90, conf.motion != Motion.REDUCED)
            Image(remember(b) { b.asImageBitmap() }, null, Modifier.fillMaxSize().graphicsLayer { alpha = k.value.coerceIn(0f, 1f); val z = 1f + 0.07f * drift.value; scaleX = z; scaleY = z; compositingStrategy = CompositingStrategy.ModulateAlpha }, contentScale = ContentScale.FillBounds)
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
        if (failed) LivingWall(rememberLook(conf.living), Modifier.fillMaxSize())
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
            AmbientKind.LIVING -> LivingWall(rememberLook(conf.living), Modifier.fillMaxSize())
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
