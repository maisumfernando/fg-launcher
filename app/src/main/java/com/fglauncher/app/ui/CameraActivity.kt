package com.fglauncher.app.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Matrix
import android.view.KeyEvent
import android.view.TextureView
import androidx.annotation.OptIn
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.rtsp.RtspMediaSource
import com.fglauncher.app.Hub
import com.fglauncher.app.camera.Brand
import com.fglauncher.app.camera.Brands
import com.fglauncher.app.camera.Doors
import com.fglauncher.app.camera.Dye
import com.fglauncher.app.camera.Found
import com.fglauncher.app.camera.Mood
import com.fglauncher.app.camera.Onvif
import com.fglauncher.app.camera.RawView
import com.fglauncher.app.camera.Rtsp
import com.fglauncher.app.camera.Setup
import com.fglauncher.app.camera.Way
import com.fglauncher.app.core.Camera
import com.fglauncher.app.core.Config
import com.fglauncher.app.core.Lens
import com.fglauncher.app.core.t
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.FgTheme
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.kit.Bud
import com.fglauncher.app.ui.kit.Busy
import com.fglauncher.app.ui.kit.Button
import com.fglauncher.app.ui.kit.Empty
import com.fglauncher.app.ui.kit.Glass
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Icon
import com.fglauncher.app.ui.kit.Line
import com.fglauncher.app.ui.kit.enterAt
import com.fglauncher.app.ui.kit.LocalModals
import com.fglauncher.app.ui.kit.OnBack
import com.fglauncher.app.ui.kit.PeekBud
import com.fglauncher.app.ui.kit.Sheet
import com.fglauncher.app.ui.kit.Txt
import com.fglauncher.app.ui.kit.confirm
import com.fglauncher.app.ui.kit.keepFocus
import com.fglauncher.app.ui.kit.lane
import com.fglauncher.app.ui.kit.pick
import com.fglauncher.app.ui.kit.rememberTouch
import com.fglauncher.app.ui.kit.tv
import com.fglauncher.app.ui.kit.Typing
import com.fglauncher.app.ui.kit.type
import com.fglauncher.app.ui.kit.veiled
import com.fglauncher.app.ui.settings.Tall
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.ceil
import kotlin.math.sqrt

/**
 * O vídeo de uma câmera. Se um jeito de abrir não der imagem, tenta o próximo, e o que funcionar fica guardado para abrir de
 * primeira. Quando nenhum funciona, diz o motivo em vez de deixar a tela preta. Em câmeras de duas lentes, mostra a metade pedida.
 */
@Composable
fun CameraView(hub: Hub, cam: Camera, modifier: Modifier = Modifier, high: Boolean = true, sound: Boolean = false, zoom: Float = 1f, lens: Lens = cam.lens, cover: Boolean = false) {
    val url = remember(cam.url, cam.lowUrl, high) { Rtsp.tidy(if (high || cam.lowUrl.isBlank()) cam.url else cam.lowUrl) }
    val ways = remember(cam.id, url, cam.transport, sound) { Way.order(cam) }
    var video by remember(cam.id, url) { mutableStateOf<VideoSize?>(null) }
    var ok by remember(cam.id, url, cam.transport, sound) { mutableStateOf(false) }
    var why by remember(cam.id, url, cam.transport, sound) { mutableStateOf<String?>(null) }
    var step by remember(cam.id, url, cam.transport, sound) { mutableIntStateOf(0) }
    var round by remember(cam.id, url, cam.transport, sound) { mutableIntStateOf(0) }
    var fall by remember(cam.id, url, cam.transport, sound) { mutableStateOf<Throwable?>(null) }
    var fallen by remember(cam.id, url, cam.transport, sound) { mutableIntStateOf(-1) }
    var view by remember { mutableStateOf<TextureView?>(null) }
    val way = ways[step % ways.size]
    // Sempre pelo valor de agora: quem guarda esta função (a imagem, o efeito abaixo) não pode ficar com a lente antiga.
    val shape by rememberUpdatedState(Triple(video, lens, zoom))
    val place = remember { { v: TextureView -> val (size, half, near) = shape; v.setTransform(frame(v.width.toFloat(), v.height.toFloat(), size, half, near)); v.invalidate() } }

    // A miniatura que já estava ao vivo continua, e é ela que se vê até a imagem nítida chegar: ver [Previews.hold].
    val small = remember(cam.id) { hub.previews.of(cam.id) }
    val moving = cover && !ok && small.mood == Mood.LIVE && hub.previews.streams(cam.id)
    /** A câmera não deu a segunda imagem com a primeira aberta: agora se tenta só com uma. */
    var alone by remember(cam.id, url) { mutableStateOf(false) }
    if (cover) {
        DisposableEffect(cam.id) { if (cam.solo) hub.previews.release(cam.id); onDispose { hub.previews.release(cam.id) } }
        LifecycleEventEffect(Lifecycle.Event.ON_STOP) { hub.previews.release(cam.id) }
    }
    // Uma conversa com esta câmera ainda se despede? Espera-se por ela, em vez de disputar a vaga.
    val door = remember(url) { Doors.of(url) }
    var clear by remember(cam.id, url, cam.transport, sound, round) { mutableStateOf(!(cover && cam.solo) && !Doors.busy(door)) }
    if (!clear) LaunchedEffect(cam.id, url, cam.transport, sound, round) { withContext(Dispatchers.IO) { Doors.await(door, 1_800); if (cam.solo) delay(120) }; clear = true }

    LaunchedEffect(url, cam.transport, sound, round) { delay(if (hub.previews.streams(cam.id)) 6_500 else if (way.own) 11_000 else 9_500); if (!ok) { fall = null; fallen = round } }
    LaunchedEffect(url, cam.transport, sound, fallen) {
        if (fallen < 0 || fallen != round) return@LaunchedEffect
        val worked = ok
        ok = false
        val refused = (fall as? com.fglauncher.app.camera.RtpSession.Refused)?.code in setOf(401, 403)
        // O reprodutor não entendeu a câmera: não é falta de vaga, e a miniatura segue na tela enquanto se tenta de outro jeito.
        // Só o que aconteceu, sem endereço nem senha.
        android.util.Log.i("FG", "câmera: ${way.name} ${if (worked) "caiu" else "não veio"}, ${fall?.let { e -> generateSequence(e) { it.cause }.take(5).joinToString(" de ") { it.javaClass.simpleName } } ?: "sem resposta a tempo"}; miniatura ${hub.previews.streams(cam.id)}, sozinha $alone")
        val odd = (step + 1) % ways.size != 0 && generateSequence(fall) { it.cause }.take(8).any { it is IllegalArgumentException || it is androidx.media3.common.ParserException }
        when {
            // Caiu depois de funcionar: a rede oscilou. Volta pelo mesmo caminho.
            worked -> delay(1_200)
            // Com a miniatura aberta, a outra não veio: pode ser só uma vaga por vez. Termina-se a primeira, e tenta-se de novo do mesmo jeito.
            !refused && !odd && cover && !alone && hub.previews.streams(cam.id) -> { alone = true; hub.previews.release(cam.id) }
            !refused && (step + 1) % ways.size != 0 -> { step++; delay(250) }
            else -> {
                val a = if (refused) Rtsp.Answer.WRONG_PASSWORD else Rtsp.probe(url)
                why = when (a) { Rtsp.Answer.WRONG_PASSWORD -> t("A câmera recusou a senha."); Rtsp.Answer.UNREACHABLE -> t("A câmera não responde. Ela está ligada e na mesma rede?"); Rtsp.Answer.NOT_FOUND -> t("A câmera respondeu, mas não tem vídeo neste endereço."); Rtsp.Answer.OK -> t("A câmera respondeu, mas a imagem não chegou.") }
                // Insistir com a senha errada faz muitas câmeras bloquearem o acesso.
                delay(if (a == Rtsp.Answer.WRONG_PASSWORD) 90_000 else (2_500L * (1 + step / ways.size)).coerceAtMost(15_000))
                step++
            }
        }
        round++
    }
    // Uma cópia pequena do quadro vira a miniatura da câmera na tela inicial: a cada pouco, enquanto ela está aberta, e na saída.
    // Fora da tela, a câmera para e o último quadro continua ali: ele não pode ser guardado de novo, com a hora de agora.
    val now = remember { booleanArrayOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { now[0] = false }
    val copy by rememberUpdatedState { if (ok && now[0]) view?.let { take(hub, cam, it, video, lens) } }
    LaunchedEffect(url, ok, round) { if (ok) { delay(2_200); while (true) { copy(); delay(20_000) } } }
    DisposableEffect(Unit) { val f = { copy(); Unit }; takers += f; onDispose { takers -= f } }

    Box(modifier.background(Color.Black)) {
        androidx.compose.runtime.key(cam.id, url, cam.transport, sound, round) {
            val mine = round
            val onFirst = {
                if (mine == round) { ok = true; now[0] = true; why = null; if (alone && !cam.solo) hub.store.edit { s -> s.copy(cameras = s.cameras.map { if (it.id == cam.id) it.copy(solo = true) else it }) }; if (cam.way != way.name && (cam.way.isNotEmpty() || step > 0)) hub.store.edit { s -> s.copy(cameras = s.cameras.map { if (it.id == cam.id) it.copy(way = way.name) else it }) } }
            }
            val onEnd = { e: Throwable? -> if (mine == round && fallen != round) { fall = e; fallen = round } }
            if (!clear) Unit
            else if (way.own) OwnFeed(url, way.udp, { view = it; place(it) }, { w, h -> video = VideoSize(w, h) }, onFirst, onEnd)
            else CommonFeed(url, way.udp, sound, { view = it; place(it) }, { video = it }, onFirst, onEnd)
        }
        LaunchedEffect(view, video, lens, zoom) { view?.let { place(it) } }
        // Enquanto a imagem nítida não chega, a da miniatura, inteira. Ao vivo, ela aparece como é, e já é a câmera de agora. Parada, fica
        // mais escura e com o sinal de espera, para ninguém tomar por ao vivo o que já passou; e só se for de há pouco.
        val veil = remember(cam.id) { Animatable(1f) }
        LaunchedEffect(cam.id, ok) { if (!ok) veil.snapTo(1f) else { veil.animateTo(0f, tween(260)); if (cover) hub.previews.release(cam.id) } }
        if (cover && veil.value > 0f && small.any && (moving || ok || System.currentTimeMillis() - small.seen < 60_000)) {
            val light = if (moving || ok) 1f else 0.6f
            androidx.compose.foundation.layout.Spacer(Modifier.fillMaxSize().graphicsLayer { alpha = veil.value }.drawBehind { small.tick.intValue; drawRect(Color.Black); small.front?.let { picture(it, true, light) } })
        }
        if (moving) {
            var late by remember(cam.id) { mutableStateOf(false) }
            LaunchedEffect(cam.id) { delay(2_500); late = true }
            if (late || why != null) Row(Modifier.align(Alignment.TopEnd).padding(26.dp).background(Color.Black.copy(alpha = 0.55f), CircleShape).padding(horizontal = 14.dp, vertical = 8.dp), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) {
                Busy(15.dp, Color.White); Txt(if (why == null) t("Ao vivo. A imagem nítida está chegando") else t("Ao vivo, na imagem leve. A nítida ainda não veio"), Type.small, Color.White, lines = 1)
            }
        }
        if (!ok && !moving) Column(Modifier.align(Alignment.Center).padding(18.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
            Busy(28.dp, Color.White)
            why?.let { Txt(it, Type.label, Color.White, lines = 3, align = androidx.compose.ui.text.style.TextAlign.Center); Txt(t("Tentando de novo. OK abre as opções."), Type.small, Color.White.copy(alpha = 0.75f), lines = 2, align = androidx.compose.ui.text.style.TextAlign.Center) }
        }
    }
}

/** Pelo reprodutor do Android: imagem e som. */
@OptIn(UnstableApi::class)
@Composable
private fun CommonFeed(url: String, udp: Boolean, sound: Boolean, place: (TextureView) -> Unit, onSize: (VideoSize) -> Unit, onFirst: () -> Unit, onEnd: (Throwable?) -> Unit) {
    val context = LocalContext.current
    val hand = remember { android.os.Handler(android.os.Looper.getMainLooper()) }; val over = remember { booleanArrayOf(false) }; val tell by rememberUpdatedState(onEnd)
    // Uma câmera que responde fora do padrão fazia o reprodutor cair numa linha só dele, e o launcher inteiro ia junto. Aqui isso é só um caminho que não serviu.
    val loop = remember { com.fglauncher.app.camera.SafeLoop { e -> hand.post { if (!over[0]) tell(e) } } }
    val player = remember {
        // Folga mínima: em câmera de segurança, o que vale é ver agora.
        ExoPlayer.Builder(context).setPlaybackLooper(loop.looper).setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(700, 2_500, 250, 400).build()).build().apply {
            setMediaSource(RtspMediaSource.Factory().setForceUseRtpTcp(!udp).setTimeoutMs(7_000).createMediaSource(MediaItem.Builder().setUri(url).setLiveConfiguration(MediaItem.LiveConfiguration.Builder().setTargetOffsetMs(400).build()).build()))
            playWhenReady = true
            prepare()
        }
    }
    player.volume = if (sound) 1f else 0f
    DisposableEffect(player) {
        val l = object : Player.Listener {
            override fun onVideoSizeChanged(size: VideoSize) { if (size.width > 0) onSize(size) }
            override fun onRenderedFirstFrame() = onFirst()
            override fun onPlayerError(error: PlaybackException) = onEnd(error)
            override fun onPlaybackStateChanged(state: Int) { if (state == Player.STATE_ENDED) onEnd(null) }
        }
        player.addListener(l)
        onDispose { over[0] = true; player.removeListener(l); player.release(); loop.quit() }
    }
    // Fora da tela, a câmera para de verdade: o decodificador da TV e a internet ficam livres para outro aplicativo. Na volta, ela reconecta.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { player.stop() }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { if (player.playbackState == Player.STATE_IDLE && player.playerError == null) player.prepare() }
    AndroidView({ TextureView(it).also { v -> player.setVideoTextureView(v) } }, Modifier.fillMaxSize(), update = { v -> place(v) })
}

/** Pelo caminho do próprio launcher, para as câmeras que o reprodutor comum recusa. Só imagem. */
@Composable
private fun OwnFeed(url: String, udp: Boolean, place: (TextureView) -> Unit, onSize: (Int, Int) -> Unit, onFirst: () -> Unit, onEnd: (Throwable?) -> Unit) {
    val alive = remember { booleanArrayOf(true) }
    val raw = remember { arrayOfNulls<RawView>(1) }
    val open = remember { arrayOfNulls<() -> Unit>(1) }
    DisposableEffect(Unit) { onDispose { alive[0] = false; raw[0]?.close(); raw[0] = null } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { raw[0]?.close(); raw[0] = null }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { if (raw[0] == null) open[0]?.invoke() }
    AndroidView({ context ->
        TextureView(context).apply {
            val hand = android.os.Handler(android.os.Looper.getMainLooper())
            fun main(f: () -> Unit) { hand.post { if (alive[0]) f() } }
            surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                private var surface: android.view.Surface? = null
                override fun onSurfaceTextureAvailable(t: android.graphics.SurfaceTexture, w: Int, h: Int) {
                    if (!alive[0]) return
                    surface = android.view.Surface(t).also { s -> open[0] = { runCatching { RawView(url, udp, s, { x, y -> main { onSize(x, y) } }, { main(onFirst) }, { e -> main { onEnd(e) } }) }.onSuccess { raw[0] = it }.onFailure { e -> main { onEnd(e) } } }; open[0]?.invoke() }
                }
                override fun onSurfaceTextureSizeChanged(t: android.graphics.SurfaceTexture, w: Int, h: Int) = place(this@apply)
                override fun onSurfaceTextureDestroyed(t: android.graphics.SurfaceTexture): Boolean { open[0] = null; raw[0]?.close(); raw[0] = null; surface?.release(); surface = null; return true }
                override fun onSurfaceTextureUpdated(t: android.graphics.SurfaceTexture) = Unit
            }
        }
    }, Modifier.fillMaxSize(), update = { v -> place(v) })
}

/**
 * Encaixa o vídeo na área e, com uma lente escolhida, amplia só aquela metade. A TextureView estica o quadro para a área
 * toda; a matriz desfaz o esticamento e recorta.
 */
private fun frame(w: Float, h: Float, size: VideoSize?, lens: Lens, zoom: Float): Matrix {
    val m = Matrix()
    if (size == null || w <= 0 || h <= 0 || size.width <= 0) return m
    val vertical = lens == Lens.TOP || lens == Lens.BOTTOM
    val side = lens == Lens.LEFT || lens == Lens.RIGHT
    val vw = size.width * size.pixelWidthHeightRatio * (if (side) 0.5f else 1f)
    val vh = size.height * (if (vertical) 0.5f else 1f)
    val fit = minOf(w / vw, h / vh) * zoom
    m.setScale(vw * fit * (if (side) 2 else 1) / w, vh * fit * (if (vertical) 2 else 1) / h)
    val full = floatArrayOf(vw * fit * (if (side) 2 else 1), vh * fit * (if (vertical) 2 else 1))
    val x = (w - vw * fit) / 2 - (if (lens == Lens.RIGHT) full[0] / 2 else 0f)
    val y = (h - vh * fit) / 2 - (if (lens == Lens.BOTTOM) full[1] / 2 else 0f)
    m.postTranslate(x, y)
    return m
}

/** Recorte de uma metade sem deixar a outra vazar para fora da área. */
@Composable
private fun LensBox(hub: Hub, cam: Camera, modifier: Modifier, high: Boolean, sound: Boolean, zoom: Float, lens: Lens = cam.lens, cover: Boolean = false) = Box(modifier.clip(RoundedCornerShape(0.dp)), Alignment.Center) { CameraView(hub, cam, Modifier.fillMaxSize(), high, sound, zoom, lens, cover = cover) }

/** Quem está mostrando uma câmera agora: ao sair da tela, cada um entrega a última imagem. */
private val takers = ArrayList<() -> Unit>()

/** A imagem inteira da câmera, sem o recorte da tela, e só a lente escolhida. */
private fun take(hub: Hub, cam: Camera, v: TextureView, size: VideoSize?, lens: Lens) {
    if (size == null || size.width <= 0 || !v.isAvailable) return
    val ratio = size.height / (size.width * size.pixelWidthHeightRatio)
    val b = runCatching { v.getBitmap(640, (640 * ratio).toInt().coerceIn(90, 1280)) }.getOrNull() ?: return
    runCatching { val c = Dye.cut(b.width, b.height, lens); hub.previews.keep(cam.id, if (c.w == b.width && c.h == b.height) b else Bitmap.createBitmap(b, c.x, c.y, c.w, c.h)) }
}

/** Janela pequena sobre outro aplicativo: o portão no canto enquanto o filme continua. */
@Composable
fun FloatingCamera(hub: Hub, cam: Camera) {
    val conf by hub.store.config.collectAsState()
    FgTheme(conf) { Box(Modifier.fillMaxSize().clip(RoundedCornerShape(16.dp)).background(Color.Black)) { CameraView(hub, cam, Modifier.fillMaxSize(), high = false, sound = cam.sound); Txt(cam.name, Type.small, Color.White, Modifier.align(Alignment.BottomStart).padding(9.dp), lines = 1) } }
}

class CameraActivity : ScreenActivity() {
    override val keepOn = true
    private var target by mutableStateOf<String?>(null)

    // Desistiram dela antes de ela aparecer.
    override fun onResume() { super.onResume(); if (hub.previews.going?.quit == true) finish() }
    override fun onPause() { takers.toList().forEach { it() }; super.onPause() }
    override fun onCreate(state: android.os.Bundle?) { target = intent.getStringExtra("id"); super.onCreate(state) }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); target = intent.getStringExtra("id") }

    @Composable
    override fun Content() {
        // Nasce transparente, para não haver clarão entre a miniatura que cresceu e esta tela (ver Fg.Swift). Já pintada, vira uma tela comum, e o
        // que está atrás dela pode parar.
        LaunchedEffect(Unit) { repeat(3) { androidx.compose.runtime.withFrameNanos { } }; if (android.os.Build.VERSION.SDK_INT >= 30) runCatching { setTranslucent(false) } }
        val cams = Fg.conf.cameras
        val modals = LocalModals.current
        val one = cams.firstOrNull { it.id == target }
        when {
            cams.isEmpty() -> Box(Modifier.fillMaxSize(), Alignment.Center) { Empty(Ic.camera, t("Suas câmeras na TV"), t("Procuro as câmeras na sua rede e testo o endereço certo de cada marca. Você só digita a senha."), t("Adicionar câmera")) { modals.open { close -> AddCamera(hub, close) } } }
            one != null -> Single(one, cams, onSwitch = { target = it.id }, onBack = { if (intent.hasExtra("id")) finish() else target = null })
            else -> Mosaic(cams)
        }
    }

    @Composable
    private fun Mosaic(cams: List<Camera>) {
        val modals = LocalModals.current
        val limit = Fg.conf.cameraGrid
        var page by remember { mutableIntStateOf(0) }
        val pages = ceil(cams.size / limit.toFloat()).toInt().coerceAtLeast(1)
        val shown = cams.drop((page % pages) * limit).take(limit)
        val cols = ceil(sqrt(shown.size.toDouble())).toInt().coerceAtLeast(1)
        Column(Modifier.fillMaxSize().padding(10.dp), Arrangement.spacedBy(10.dp)) {
            shown.chunked(cols).forEach { line ->
                Row(Modifier.weight(1f).fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                    line.forEach { c ->
                        val touch = rememberTouch()
                        Box(Modifier.weight(1f).fillMaxSize().clip(RoundedCornerShape(12.dp)).tv(touch, 12.dp, gap = 0.dp, onLong = { modals.open { close -> CameraMenu(hub, c, close) } }) { takers.toList().forEach { it() }; target = c.id }) {
                            LensBox(hub, c, Modifier.fillMaxSize(), high = shown.size == 1, sound = false, zoom = 1f)
                            Row(Modifier.align(Alignment.BottomStart).padding(12.dp).background(Color.Black.copy(alpha = 0.55f), CircleShape).padding(horizontal = 12.dp, vertical = 5.dp)) { Txt(c.name, Type.small, Color.White, lines = 1) }
                        }
                    }
                    repeat(cols - line.size) { Box(Modifier.weight(1f)) }
                }
            }
            Row(Modifier.lane(), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) {
                Bud(Ic.plus, t("Adicionar câmera")) { modals.open { close -> AddCamera(hub, close) } }
                Bud(Ic.grid, t("Quantas por vez")) { modals.pick(t("Câmeras na tela"), listOf(1, 2, 4, 6, 9).map { it to "$it" }, limit) { v -> hub.store.edit { it.copy(cameraGrid = v) } } }
                if (pages > 1) Bud(Ic.right, t("Próximas câmeras")) { page++ }
                Bud(Ic.globe, t("Câmera em outro lugar")) { modals.open { close -> Remote(close) } }
                Txt(t("OK amplia. Segure OK para ajustar."), Type.small, Fg.c.muted, Modifier.padding(start = 8.dp))
            }
        }
    }

    @Composable
    private fun Single(c: Camera, all: List<Camera>, onSwitch: (Camera) -> Unit, onBack: () -> Unit) {
        val modals = LocalModals.current
        val touch = rememberTouch()
        val scope = rememberCoroutineScope()
        val focus = remember { FocusRequester() }
        var zoom by remember(c.id) { mutableFloatStateOf(1f) }
        var bar by remember { mutableStateOf(true) }
        var steer by remember(c.id) { mutableStateOf(false) }
        var wake by remember { mutableIntStateOf(0) }
        LaunchedEffect(Unit) { repeat(12) { delay(50); if (runCatching { focus.requestFocus() }.isSuccess) return@LaunchedEffect } }
        LaunchedEffect(wake, steer) { bar = true; delay(4_500); bar = false }
        OnBack { if (steer) steer = false else onBack() }
        fun save(n: Camera) = hub.store.edit { s -> s.copy(cameras = s.cameras.map { if (it.id == c.id) n else it }) }
        val lenses = if (c.dual) (if (c.lens == Lens.LEFT || c.lens == Lens.RIGHT) listOf(Lens.BOTH, Lens.LEFT, Lens.RIGHT) else listOf(Lens.BOTH, Lens.TOP, Lens.BOTTOM)) else listOf(Lens.BOTH)
        Box(Modifier.fillMaxSize().onPreviewKeyEvent { e ->
            val k = e.nativeKeyEvent
            val down = k.action == KeyEvent.ACTION_DOWN
            wake++
            if (steer) {
                val x = when (k.keyCode) { KeyEvent.KEYCODE_DPAD_LEFT -> -0.5f; KeyEvent.KEYCODE_DPAD_RIGHT -> 0.5f; else -> 0f }
                val y = when (k.keyCode) { KeyEvent.KEYCODE_DPAD_UP -> 0.5f; KeyEvent.KEYCODE_DPAD_DOWN -> -0.5f; else -> 0f }
                if (x == 0f && y == 0f) return@onPreviewKeyEvent false
                if (down && k.repeatCount == 0) scope.launch { Onvif.move(c.control, c.profile, c.user, c.password, x, y) }
                if (!down) scope.launch { Onvif.stop(c.control, c.profile, c.user, c.password) }
                return@onPreviewKeyEvent true
            }
            if (!down) return@onPreviewKeyEvent false
            when (k.keyCode) {
                KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> { if (all.size > 1) { val i = all.indexOf(c) + if (k.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) 1 else -1; onSwitch(all[(i + all.size) % all.size]) }; true }
                KeyEvent.KEYCODE_DPAD_UP -> { if (lenses.size > 1) save(c.copy(lens = lenses[(lenses.indexOf(c.lens) + 1) % lenses.size])) else zoom = (zoom + 0.5f).coerceAtMost(4f); true }
                KeyEvent.KEYCODE_DPAD_DOWN -> { if (lenses.size > 1) save(c.copy(lens = lenses[(lenses.indexOf(c.lens) + lenses.size - 1) % lenses.size])) else zoom = (zoom - 0.5f).coerceAtLeast(1f); true }
                else -> false
            }
        }.tv(touch, 0.dp, gap = 300.dp, requester = focus) { modals.open { close -> CameraMenu(hub, c, close, onSteer = if (c.control.isNotEmpty()) ({ steer = true }) else null) } }) {
            LensBox(hub, c, Modifier.fillMaxSize(), high = true, sound = c.sound, zoom = zoom, cover = true)
            if (bar) Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f)))).padding(horizontal = 44.dp, vertical = 26.dp), Arrangement.SpaceBetween, Alignment.Bottom) {
                Column { Txt(c.name, Type.title, Color.White); if (c.dual) Txt(t(c.lens.label), Type.label, Fg.c.accent) }
                Txt(when { steer -> t("Setas giram a câmera. Voltar termina."); lenses.size > 1 -> t("Cima e baixo trocam a lente. OK abre as opções."); all.size > 1 -> t("Lados trocam de câmera. Cima aproxima. OK abre as opções."); else -> t("Cima aproxima. OK abre as opções.") }, Type.small, Color.White.copy(alpha = 0.8f))
            }
        }
    }

    // A conversa da miniatura é segurada antes de a tela inicial sair da frente: depois, ela já teria terminado.
    // [plain]: a miniatura já cresceu até a tela inteira, e uma animação de troca de tela só atrapalharia.
    companion object { fun open(context: Context, id: String? = null, plain: Boolean = false) {
        if (id != null) Hub.get(context).previews.hold(id)
        context.startActivity(Intent(context, CameraActivity::class.java).addFlags(if (plain) Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION else Intent.FLAG_ACTIVITY_NEW_TASK).apply { if (id != null) putExtra("id", id) }, if (plain) android.app.ActivityOptions.makeCustomAnimation(context, 0, 0).toBundle() else null)
    } }
}

/** Tudo o que se faz com uma câmera: abre com OK sobre a imagem, ou segurando OK sobre a miniatura. */
@Composable
fun CameraMenu(hub: Hub, start: Camera, close: () -> Unit, onSteer: (() -> Unit)? = null, onMove: (() -> Unit)? = null) {
    val c = Fg.conf.cameras.firstOrNull { it.id == start.id } ?: return
    val modals = LocalModals.current
    fun save(n: Camera) = hub.store.edit { s -> s.copy(cameras = s.cameras.map { if (it.id == c.id) n else it }) }
    val fav = Config.CAM + c.id in Fg.conf.favorites
    Tall(c.name, width = 520, foot = { Button(t("Fechar"), primary = true) { close() } }) {
        if (onMove != null) item { Line(t("Mover"), glyph = Ic.move) { close(); onMove() } }
        item { Line(if (fav) t("Tirar dos favoritos") else t("Pôr nos favoritos"), if (fav) null else t("Na tela inicial, junto dos aplicativos"), Ic.star) { hub.store.edit { it.starred(c.id, !fav) }; hub.toast(if (fav) t("{0} saiu dos favoritos", c.name) else t("{0} está nos favoritos", c.name)); if (fav && onMove != null) close() } }
        item { Line(t("Mudar o nome"), glyph = Ic.pencil) { nameCamera(hub, modals, c) } }
        item { LiveLine(hub) }
        if (onSteer != null) item { Line(t("Girar a câmera"), t("Com as setas do controle"), Ic.move) { close(); onSteer() } }
        item { Line(t("Câmera de duas lentes"), t("Uma fixa e outra que gira, na mesma imagem"), Ic.splitV, on = c.dual) { save(c.copy(dual = !c.dual, lens = if (!c.dual) Lens.TOP else Lens.BOTH)) } }
        if (c.dual) items(Lens.entries) { l -> Line(t(l.label), glyph = Ic.eye, end = { heat -> if (c.lens == l) Icon(Ic.check, 17.dp, Fg.c.accent, true, heat = heat, hot = Fg.c.onAccent) }) { save(c.copy(lens = l)) } }
        if (Brands.secondLens(c).isNotEmpty()) item { Line(t("Adicionar a segunda lente"), t("Nesta marca, cada lente tem um endereço"), Ic.plus) { hub.store.edit { s -> s.copy(cameras = s.cameras + c.copy(id = c.id + "b", name = c.name + " 2", url = Brands.secondLens(c).first(), lowUrl = Brands.secondLens(c).getOrElse(1) { "" })) }; close() } }
        item { Line(t("Endereço e senha"), t("Se a câmera mudou de IP ou de senha"), Ic.key) { modals.open { c2 -> CameraForm(hub, Brands.byId(c.brand), null, c) { c2() } } } }
        item { Line(t("Som da câmera"), if (c.way.startsWith("OWN")) t("Esta câmera manda só a imagem para a TV") else null, Ic.volume, on = c.sound) { save(c.copy(sound = !c.sound, way = if (c.sound) c.way else "")) } }
        item { Line(t("Flutuar sobre os aplicativos"), t("Continua no canto enquanto você assiste a outra coisa"), Ic.copy) { close(); com.fglauncher.app.system.Actions.run(hub, "camfloat:${c.id}") } }
        item { Line(t("Transmissão"), t("Se travar ou não abrir, experimente outra"), Ic.broadcast, c.transport.uppercase()) { save(c.copy(way = "", transport = when (c.transport) { "auto" -> "tcp"; "tcp" -> "udp"; else -> "auto" })) } }
        item { Line(t("Endereço do vídeo"), veiled(c.url.replace(Regex("//[^@/]*@"), "//")), Ic.link) { modals.type(t("Endereço do vídeo"), c.url, kind = Typing.URL) { u -> if (u.startsWith("rtsp")) save(c.copy(url = u, way = "")) } } }
        item { Line(t("Remover câmera"), glyph = Ic.trash) { modals.confirm(t("Remover {0}?", c.name), t("Ela sai só da TV. A câmera continua funcionando no aplicativo dela."), t("Remover"), danger = true) { hub.store.edit { s -> s.without(c.id) }; close() } } }
    }
}

/** Cadastro em três perguntas: qual câmera, qual marca e a senha. O resto é o launcher quem descobre. */
@Composable
fun AddCamera(hub: Hub, close: () -> Unit) {
    val modals = LocalModals.current
    val net by hub.net.now.collectAsState()
    var found by remember { mutableStateOf<List<Found>>(emptyList()) }
    var searching by remember { mutableStateOf(true) }
    var part by remember { mutableFloatStateOf(0f) }
    var turn by remember { mutableIntStateOf(0) }
    LaunchedEffect(turn) { searching = true; part = 0f; runCatching { Onvif.discover(hub.app, net.ip, { part = it }) { found = it } }; searching = false }
    fun brand(f: Found?) = modals.open { c2 ->
        Tall(t("Qual é a marca?"), t("Está no aplicativo que você usa para ver a câmera."), foot = { Button(t("Cancelar")) { c2() } }) {
            val order = Brands.all.sortedBy { if (it.id == f?.brand) 0 else 1 }
            items(order, key = { it.id }) { b -> Line(t(b.name), if (b.id == f?.brand) t("Parece ser esta") else null, Ic.camera) { c2(); modals.open { c3 -> CameraForm(hub, b, f) { ok -> c3(); if (ok) close() } } } }
        }
    }
    Tall(t("Adicionar câmera"), if (searching) t("Espere um pouco: a busca leva uns quinze segundos") else if (found.isEmpty()) t("Escolha a marca e siga os passos, ou busque de novo.") else t("Escolha a sua câmera."), foot = {
        Button(t("Digitar o IP"), Ic.keyboard, primary = found.isEmpty() && !searching) { brand(null) }
        Button(t("Preencher pelo celular"), Ic.phone) { modals.open { c2 -> PhoneSheet(hub, c2, "#mais") } }
        Button(t("Fechar")) { close() }
    }) {
        item(key = "busca") { Search(searching, part, found.size, net.ip.isEmpty()) }
        items(found, key = { it.host }) { f -> Line(f.name.ifBlank { f.brand?.let { t(Brands.byId(it).name) } ?: t("Câmera") }, veiled(f.host), Ic.camera, if (Fg.conf.cameras.any { it.host.startsWith(f.host) }) t("Já adicionada") else null) { brand(f) } }
        if (!searching) item(key = "outra") { Line(t("Buscar de novo"), t("Se a câmera acabou de ser ligada, ela pode demorar um pouco a responder"), Ic.refresh) { turn++ } }
    }
}

/**
 * O que a busca está fazendo, para quem não sabe o que é uma rede: que a TV procura sozinha, o quanto já procurou de verdade e o que
 * achou até agora. No fim, o que aconteceu e o que dá para tentar.
 */
@Composable
private fun Search(on: Boolean, part: Float, count: Int, offline: Boolean) {
    val c = Fg.c
    val some = when (count) { 0 -> t("Nenhuma encontrada até agora"); 1 -> t("1 câmera encontrada até agora"); else -> t("{0} câmeras encontradas até agora", count) }
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(18.dp)).background(if (on) lerp(c.raised, c.accent, if (c.dark) 0.16f else 0.10f) else c.raised.copy(alpha = 0.6f)).padding(horizontal = 18.dp, vertical = 14.dp), Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            if (on) Busy(28.dp) else Icon(if (offline || count == 0) Ic.camera else Ic.check, 28.dp, c.accent, true)
            Column(Modifier.weight(1f)) {
                Txt(when { on -> t("Buscando câmeras na sua rede…"); offline -> t("A TV está sem rede"); count == 0 -> t("Nenhuma câmera respondeu"); else -> t("Busca terminada") }, Type.heading, lines = 2)
                Txt(when {
                    on -> t("A TV procura sozinha as câmeras ligadas no mesmo Wi-Fi. Você não precisa fazer nada.")
                    offline -> t("Ligue a TV no Wi-Fi ou no cabo e busque de novo.")
                    count == 0 -> t("Veja se a câmera está ligada e no mesmo Wi-Fi da TV. Se estiver, digite o IP ou escolha a marca.")
                    else -> t("Aperte OK na sua câmera para continuar.")
                }, Type.small, c.muted, lines = 3)
            }
        }
        if (on) { com.fglauncher.app.ui.kit.Meter(part, Modifier.fillMaxWidth()); Txt(some, Type.small, if (count > 0) c.accent else c.muted, lines = 1) }
    }
}

/** Os dados de uma câmera. Com [edit], corrige uma que já existe em vez de criar outra. */
@Composable
private fun CameraForm(hub: Hub, b: Brand, f: Found?, edit: Camera? = null, onEnd: (Boolean) -> Unit) {
    val modals = LocalModals.current
    val scope = rememberCoroutineScope()
    val draft = remember { Setup.draft?.takeIf { edit == null && it.brand == b.id && (f == null || f.host == it.host) } }
    var host by remember { mutableStateOf(edit?.host ?: f?.host ?: draft?.host.orEmpty()) }
    var user by remember { mutableStateOf(edit?.user ?: draft?.user ?: b.user) }
    var pass by remember { mutableStateOf(edit?.password ?: draft?.password.orEmpty()) }
    var channel by remember { mutableIntStateOf(draft?.channel ?: 1) }
    var state by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(host, user, pass, channel) { if (edit == null && (host.isNotEmpty() || pass.isNotEmpty())) Setup.draft = Setup.Draft(b.id, host, user, pass, channel) }
    /** A câmera entra na lista agora. O nome é só um detalhe que pode vir depois. */
    fun keep(done: Setup.Result.Done, tested: Boolean) {
        Setup.keep(hub, done, f?.onvif, edit)
        onEnd(true)
        if (edit != null) hub.toast(t("Câmera atualizada"))
        else if (done.more.isNotEmpty()) hub.toast(t("{0} câmeras adicionadas", done.more.size + 1))
        else {
            // Por baixo fica a pergunta dos favoritos: ela aparece quando a do nome fecha, de qualquer jeito.
            offerFavorite(hub, modals, done.camera.id)
            nameCamera(hub, modals, done.camera, if (tested) t("Funcionou. Que nome dar a ela?") else t("Que nome dar à câmera?"))
        }
    }
    val fields = remember { FocusRequester() }; val go = remember { FocusRequester() }
    Glass(Modifier.width(820.dp).height(480.dp)) {
        Row(Modifier.padding(26.dp), Arrangement.spacedBy(30.dp)) {
            Column(Modifier.width(330.dp), Arrangement.spacedBy(11.dp)) {
                Txt(t(b.name), Type.title)
                b.steps.forEachIndexed { i, s -> Row(horizontalArrangement = Arrangement.spacedBy(11.dp)) { Txt("${i + 1}", Type.label, Fg.c.accent); Txt(t(s), Type.text, Fg.c.muted) } }
            }
            Column(Modifier.weight(1f).keepFocus(), Arrangement.spacedBy(3.dp)) {
                Column(Modifier.focusRequester(fields).keepFocus(), Arrangement.spacedBy(3.dp)) {
                    Line(t("IP da câmera"), glyph = Ic.wifi, value = if (host.isBlank()) t("Digitar") else veiled(host)) { modals.type(t("IP da câmera"), host, t("Exemplo: 192.168.1.50. Também aceita um endereço rtsp:// completo."), Typing.IP) { host = it } }
                    Line(t("Usuário"), glyph = Ic.user, value = user.ifBlank { t("Digitar") }) { modals.type(t("Usuário"), user) { user = it } }
                    Line(t(b.secret), glyph = Ic.key, value = if (pass.isEmpty()) t("Digitar") else "•".repeat(pass.length.coerceAtMost(12))) { modals.type(t(b.secret), pass, kind = Typing.SECRET) { pass = it } }
                    if (b.channels && edit == null) Line(t("Canal"), t("Em gravadores, o número da câmera"), Ic.list, if (channel == 0) t("Todos") else "$channel") { modals.pick(t("Canal"), listOf(0 to t("Todos")) + (1..32).map { it to "$it" }, channel) { channel = it } }
                }
                Box(Modifier.weight(1f).fillMaxWidth().padding(16.dp), Alignment.CenterStart) {
                    if (state != null) Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) { Busy(26.dp); Txt(state.orEmpty(), Type.label) }
                    else error?.let { Txt(it, Type.text, Fg.c.danger, lines = 4) }
                }
                Row(Modifier.enterAt(go, fields), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) {
                    Button(if (edit == null) t("Testar e adicionar") else t("Testar e salvar"), Ic.check, primary = true, enabled = state == null, requester = go) {
                        error = null
                        state = t("Procurando o vídeo da câmera…")
                        scope.launch {
                            when (val r = Setup.find(b.id, f?.name.orEmpty(), host, user, pass, channel, f?.onvif) { i, n -> state = if (channel == 0 && n == 32) t("Procurando a câmera {0}…", i) else t("Testando {0} de {1}…", i, n) }) {
                                is Setup.Result.Done -> { state = null; keep(r, true) }
                                is Setup.Result.Fail -> { state = null; error = t(r.reason) }
                            }
                        }
                    }
                    if (error != null && host.isNotBlank()) Button(t("Salvar assim mesmo")) { keep(Setup.Result.Done(Setup.asTold(b.id, host, user, pass, channel)), false) }
                    Button(t("Voltar")) { onEnd(false) }
                    PeekBud()
                }
            }
        }
    }
}

/** Ver de longe: o caminho seguro é juntar as duas redes, e não abrir a câmera para a internet. */
@Composable
private fun Remote(close: () -> Unit) = Sheet(t("Câmera em outro lugar"), t("Chácara, loja ou casa dos pais: a TV precisa enxergar aquela rede. O jeito simples e seguro é uma rede privada gratuita, como o Tailscale.\n\n1. Instale o Tailscale na TV, pela Play Store, e entre com a sua conta.\n2. No local da câmera, deixe um aparelho ligado com o Tailscale na mesma conta: um computador, uma TV box ou um roteador compatível.\n3. Nesse aparelho, ative \"Subnet router\" para a rede da câmera.\n4. Aqui, adicione a câmera com o mesmo IP que ela tem lá.\n\nEvite abrir a porta da câmera no roteador: qualquer pessoa na internet poderia tentar entrar."), width = 660.dp, glyph = Ic.globe) { Button(t("Entendi"), primary = true) { close() } }
