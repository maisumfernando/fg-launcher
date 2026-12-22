package com.fglauncher.app.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.view.KeyEvent
import android.view.TextureView
import androidx.annotation.OptIn
import androidx.compose.foundation.Image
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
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
import com.fglauncher.app.camera.Found
import com.fglauncher.app.camera.Onvif
import com.fglauncher.app.camera.Setup
import com.fglauncher.app.core.Camera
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
import com.fglauncher.app.ui.kit.LocalModals
import com.fglauncher.app.ui.kit.OnBack
import com.fglauncher.app.ui.kit.Sheet
import com.fglauncher.app.ui.kit.Txt
import com.fglauncher.app.ui.kit.confirm
import com.fglauncher.app.ui.kit.keepFocus
import com.fglauncher.app.ui.kit.pick
import com.fglauncher.app.ui.kit.rememberTouch
import com.fglauncher.app.ui.kit.tv
import com.fglauncher.app.ui.kit.type
import com.fglauncher.app.ui.settings.Tall
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.ceil
import kotlin.math.sqrt

/** O vídeo de uma câmera. Reconecta sozinho e, em câmeras de duas lentes, mostra só a metade pedida. */
@OptIn(UnstableApi::class)
@Composable
fun CameraView(hub: Hub, cam: Camera, modifier: Modifier = Modifier, high: Boolean = true, sound: Boolean = false, zoom: Float = 1f, lens: Lens = cam.lens) {
    val context = LocalContext.current
    var video by remember { mutableStateOf<VideoSize?>(null) }
    var status by remember { mutableStateOf("load") }
    var attempt by remember { mutableIntStateOf(0) }
    var view by remember { mutableStateOf<TextureView?>(null) }
    val url = if (high || cam.lowUrl.isBlank()) cam.url else cam.lowUrl
    val player = remember(cam.id, url, attempt) {
        // Folga mínima: em câmera de segurança, o que vale é ver agora.
        ExoPlayer.Builder(context).setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(700, 2_500, 250, 400).build()).build().apply {
            val tcp = cam.transport == "tcp" || (cam.transport == "auto" && attempt % 2 == 0)
            setMediaSource(RtspMediaSource.Factory().setForceUseRtpTcp(tcp).setTimeoutMs(9_000).createMediaSource(MediaItem.Builder().setUri(url).setLiveConfiguration(MediaItem.LiveConfiguration.Builder().setTargetOffsetMs(400).build()).build()))
            playWhenReady = true
            prepare()
        }
    }
    player.volume = if (sound) 1f else 0f
    DisposableEffect(player) {
        val l = object : Player.Listener {
            override fun onVideoSizeChanged(size: VideoSize) { if (size.width > 0) video = size }
            override fun onRenderedFirstFrame() { status = "ok" }
            override fun onPlayerError(error: PlaybackException) { status = if (attempt < 1) "load" else "off" }
        }
        player.addListener(l)
        onDispose {
            player.removeListener(l)
            player.release()
        }
    }
    // Uma cópia pequena do quadro vira a capa da câmera na tela inicial, renovada enquanto ela está aberta.
    LaunchedEffect(player, status) {
        if (status == "ok") { delay(2_200); while (true) { view?.let { keepFrame(hub, cam, it) }; delay(30_000) } }
    }
    LaunchedEffect(player) {
        while (true) { delay(1_000); if (player.playerError != null || player.playbackState == Player.STATE_ENDED) { delay((1_500L * (attempt + 1)).coerceAtMost(12_000)); attempt++; break } }
    }
    Box(modifier.background(Color.Black)) {
        AndroidView({ TextureView(it).also { v -> view = v } }, Modifier.fillMaxSize(), update = { v ->
            player.setVideoTextureView(v)
            v.setTransform(frame(v.width.toFloat(), v.height.toFloat(), video, lens, zoom))
        })
        LaunchedEffect(video, lens, zoom) { view?.let { v -> v.setTransform(frame(v.width.toFloat(), v.height.toFloat(), video, lens, zoom)) } }
        if (status != "ok") Column(Modifier.align(Alignment.Center), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) { Busy(28.dp); if (status == "off") Txt(t("Tentando reconectar…"), Type.small, Color.White.copy(alpha = 0.8f)) }
    }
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
private fun LensBox(hub: Hub, cam: Camera, modifier: Modifier, high: Boolean, sound: Boolean, zoom: Float, lens: Lens = cam.lens) = Box(modifier.clip(RoundedCornerShape(0.dp)), Alignment.Center) { CameraView(hub, cam, Modifier.fillMaxSize(), high, sound, zoom, lens) }

private val fresh = kotlinx.coroutines.flow.MutableStateFlow(0)

private suspend fun keepFrame(hub: Hub, cam: Camera, v: TextureView) {
    if (v.width <= 0) return
    val b = runCatching { v.getBitmap(480, 480 * v.height / v.width) }.getOrNull() ?: return
    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { thumb(hub, cam).outputStream().use { o -> b.compress(Bitmap.CompressFormat.JPEG, 82, o) } } }
    fresh.value++
}

private fun thumb(hub: Hub, c: Camera) = File(hub.app.cacheDir, "camera-${c.id}.jpg")

@Composable
fun CameraCard(hub: Hub, cam: Camera, width: Dp = 168.dp, onClick: () -> Unit) {
    val touch = rememberTouch()
    val stamp by fresh.collectAsState()
    val still by produceState<Bitmap?>(null, cam.id, stamp) { value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { BitmapFactory.decodeFile(thumb(hub, cam).path) } }
    var live by remember { mutableStateOf(false) }
    // Parou em cima por um instante: o cartão já mostra a câmera ao vivo.
    LaunchedEffect(touch.rested) { live = touch.rested }
    Column(Modifier.width(width), Arrangement.spacedBy(9.dp)) {
        CardFrame(touch, Modifier.size(width, width * 0.5625f), Fg.conf.corner.dp, onClick = onClick) {
            still?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } ?: Box(Modifier.fillMaxSize(), Alignment.Center) { Icon(Ic.camera, 30.dp, Fg.c.muted) }
            if (live) CameraView(hub, cam, Modifier.fillMaxSize(), high = false)
        }
        Txt(cam.name, Type.small, lines = 1)
    }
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

    override fun onCreate(state: android.os.Bundle?) { target = intent.getStringExtra("id"); super.onCreate(state) }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); target = intent.getStringExtra("id") }

    @Composable
    override fun Content() {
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
                        Box(Modifier.weight(1f).fillMaxSize().clip(RoundedCornerShape(12.dp)).tv(touch, 12.dp, gap = 0.dp, onLong = { modals.open { close -> CameraMenu(hub, c, close) } }) { target = c.id }) {
                            LensBox(hub, c, Modifier.fillMaxSize(), high = shown.size == 1, sound = false, zoom = 1f)
                            Row(Modifier.align(Alignment.BottomStart).padding(12.dp).background(Color.Black.copy(alpha = 0.55f), CircleShape).padding(horizontal = 12.dp, vertical = 5.dp)) { Txt(c.name, Type.small, Color.White, lines = 1) }
                        }
                    }
                    repeat(cols - line.size) { Box(Modifier.weight(1f)) }
                }
            }
            Row(Modifier.fillMaxWidth().keepFocus(), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) {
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
            LensBox(hub, c, Modifier.fillMaxSize(), high = true, sound = c.sound, zoom = zoom)
            if (bar) Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f)))).padding(horizontal = 44.dp, vertical = 26.dp), Arrangement.SpaceBetween, Alignment.Bottom) {
                Column { Txt(c.name, Type.title, Color.White); if (c.dual) Txt(t(c.lens.label), Type.label, Fg.c.accent) }
                Txt(when { steer -> t("Setas giram a câmera. Voltar termina."); lenses.size > 1 -> t("Cima e baixo trocam a lente. OK abre as opções."); all.size > 1 -> t("Lados trocam de câmera. Cima aproxima. OK abre as opções."); else -> t("Cima aproxima. OK abre as opções.") }, Type.small, Color.White.copy(alpha = 0.8f))
            }
        }
    }

    companion object { fun open(context: Context, id: String? = null) = context.startActivity(Intent(context, CameraActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).apply { if (id != null) putExtra("id", id) }) }
}

@Composable
private fun CameraMenu(hub: Hub, start: Camera, close: () -> Unit, onSteer: (() -> Unit)? = null) {
    val c = Fg.conf.cameras.firstOrNull { it.id == start.id } ?: return
    val modals = LocalModals.current
    fun save(n: Camera) = hub.store.edit { s -> s.copy(cameras = s.cameras.map { if (it.id == c.id) n else it }) }
    Tall(c.name, width = 520, foot = { Button(t("Fechar"), primary = true) { close() } }) {
        if (onSteer != null) item { Line(t("Girar a câmera"), t("Com as setas do controle"), Ic.move) { close(); onSteer() } }
        item { Line(t("Câmera de duas lentes"), t("Uma fixa e outra que gira, na mesma imagem"), Ic.splitV, on = c.dual) { save(c.copy(dual = !c.dual, lens = if (!c.dual) Lens.TOP else Lens.BOTH)) } }
        if (c.dual) items(Lens.entries) { l -> Line(t(l.label), glyph = Ic.eye, end = { heat -> if (c.lens == l) Icon(Ic.check, 17.dp, Fg.c.accent, true, heat = heat, hot = Fg.c.onAccent) }) { save(c.copy(lens = l)) } }
        if (Brands.secondLens(c).isNotEmpty()) item { Line(t("Adicionar a segunda lente"), t("Nesta marca, cada lente tem um endereço"), Ic.plus) { hub.store.edit { s -> s.copy(cameras = s.cameras + c.copy(id = c.id + "b", name = c.name + " 2", url = Brands.secondLens(c).first(), lowUrl = Brands.secondLens(c).getOrElse(1) { "" })) }; close() } }
        item { Line(t("Som da câmera"), glyph = Ic.volume, on = c.sound) { save(c.copy(sound = !c.sound)) } }
        item { Line(t("Flutuar sobre os aplicativos"), t("Continua no canto enquanto você assiste a outra coisa"), Ic.copy) { close(); com.fglauncher.app.system.Actions.run(hub, "camfloat:${c.id}") } }
        item { Line(t("Mudar o nome"), glyph = Ic.pencil) { modals.type(t("Mudar o nome"), c.name) { n -> if (n.isNotEmpty()) save(c.copy(name = n)) } } }
        item { Line(t("Transmissão"), t("Se travar ou não abrir, experimente outra"), Ic.broadcast, c.transport.uppercase()) { save(c.copy(transport = when (c.transport) { "auto" -> "tcp"; "tcp" -> "udp"; else -> "auto" })) } }
        item { Line(t("Endereço do vídeo"), c.url.replace(Regex("//[^@/]*@"), "//"), Ic.link) { modals.type(t("Endereço do vídeo"), c.url) { u -> if (u.startsWith("rtsp")) save(c.copy(url = u)) } } }
        item { Line(t("Remover câmera"), glyph = Ic.trash) { modals.confirm(t("Remover {0}?", c.name), t("Ela sai só da TV. A câmera continua funcionando no aplicativo dela."), t("Remover"), danger = true) { hub.store.edit { s -> s.copy(cameras = s.cameras.filterNot { it.id == c.id }) }; close() } } }
    }
}

/** Cadastro em três perguntas: qual câmera, qual marca e a senha. O resto é o launcher quem descobre. */
@Composable
fun AddCamera(hub: Hub, close: () -> Unit) {
    val modals = LocalModals.current
    val net by hub.net.now.collectAsState()
    var found by remember { mutableStateOf<List<Found>>(emptyList()) }
    var searching by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) { runCatching { Onvif.discover(hub.app, net.ip) { found = it } }; searching = false }
    fun brand(f: Found?) = modals.open { c2 ->
        Tall(t("Qual é a marca?"), t("Está no aplicativo que você usa para ver a câmera."), foot = { Button(t("Cancelar")) { c2() } }) {
            val order = Brands.all.sortedBy { if (it.id == f?.brand) 0 else 1 }
            items(order, key = { it.id }) { b -> Line(t(b.name), if (b.id == f?.brand) t("Parece ser esta") else null, Ic.camera) { c2(); modals.open { c3 -> CameraForm(hub, b, f) { ok -> c3(); if (ok) close() } } } }
        }
    }
    Tall(t("Adicionar câmera"), if (searching) t("Procurando câmeras na sua rede…") else if (found.isEmpty()) t("Não encontrei nenhuma sozinho. Escolha a marca e siga os passos.") else t("Escolha a sua câmera."), foot = {
        Button(t("Digitar o IP"), Ic.keyboard, primary = found.isEmpty() && !searching) { brand(null) }
        Button(t("Preencher pelo celular"), Ic.phone) { modals.open { c2 -> PhoneSheet(hub, c2, "#mais") } }
        Button(t("Fechar")) { close() }
    }) {
        items(found, key = { it.host }) { f -> Line(f.name.ifBlank { f.brand?.let { t(Brands.byId(it).name) } ?: t("Câmera") }, f.host, Ic.camera, if (Fg.conf.cameras.any { it.host.startsWith(f.host) }) t("Já adicionada") else null) { brand(f) } }
        if (searching) item { Row(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Busy(24.dp); Txt(t("Leva uns quinze segundos"), Type.small, Fg.c.muted) } }
    }
}

@Composable
private fun CameraForm(hub: Hub, b: Brand, f: Found?, onEnd: (Boolean) -> Unit) {
    val modals = LocalModals.current
    val scope = rememberCoroutineScope()
    var host by remember { mutableStateOf(f?.host.orEmpty()) }
    var user by remember { mutableStateOf(b.user) }
    var pass by remember { mutableStateOf("") }
    var channel by remember { mutableIntStateOf(1) }
    var state by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    Glass(Modifier.width(820.dp).height(480.dp)) {
        Row(Modifier.padding(26.dp), Arrangement.spacedBy(30.dp)) {
            Column(Modifier.width(330.dp), Arrangement.spacedBy(11.dp)) {
                Txt(t(b.name), Type.title)
                b.steps.forEachIndexed { i, s -> Row(horizontalArrangement = Arrangement.spacedBy(11.dp)) { Txt("${i + 1}", Type.label, Fg.c.accent); Txt(t(s), Type.text, Fg.c.muted) } }
            }
            Column(Modifier.weight(1f).keepFocus(), Arrangement.spacedBy(3.dp)) {
                Line(t("IP da câmera"), glyph = Ic.wifi, value = host.ifBlank { t("Digitar") }) { modals.type(t("IP da câmera"), host, t("Exemplo: 192.168.1.50. Também aceita um endereço rtsp:// completo.")) { host = it } }
                Line(t("Usuário"), glyph = Ic.user, value = user.ifBlank { t("Digitar") }) { modals.type(t("Usuário"), user) { user = it } }
                Line(t(b.secret), glyph = Ic.key, value = if (pass.isEmpty()) t("Digitar") else "•".repeat(pass.length.coerceAtMost(12))) { modals.type(t(b.secret), pass, secret = true) { pass = it } }
                if (b.channels) Line(t("Canal"), t("Em gravadores, o número da câmera"), Ic.list, "$channel") { modals.pick(t("Canal"), (1..16).map { it to "$it" }, channel) { channel = it } }
                Box(Modifier.weight(1f).fillMaxWidth().padding(16.dp), Alignment.CenterStart) {
                    if (state != null) Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) { Busy(26.dp); Txt(state.orEmpty(), Type.label) }
                    else error?.let { Txt(it, Type.text, Fg.c.danger) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    Button(t("Testar e adicionar"), Ic.check, primary = true, enabled = state == null) {
                        error = null
                        state = t("Procurando o vídeo da câmera…")
                        scope.launch {
                            when (val r = Setup.find(b.id, "", host, user, pass, channel, f?.onvif) { i, n -> state = t("Testando {0} de {1}…", i, n) }) {
                                is Setup.Result.Done -> { state = null; modals.type(t("Funcionou. Que nome dar a ela?"), hint = t("Exemplo: Portão"), action = t("Salvar")) { n -> hub.store.edit { s -> s.copy(cameras = s.cameras + r.camera.copy(name = n.ifBlank { t(b.name) })) }; hub.toast(t("Câmera adicionada")); onEnd(true) } }
                                is Setup.Result.Fail -> { state = null; error = t(r.reason) }
                            }
                        }
                    }
                    Button(t("Voltar")) { onEnd(false) }
                }
            }
        }
    }
}

/** Ver de longe: o caminho seguro é juntar as duas redes, e não abrir a câmera para a internet. */
@Composable
private fun Remote(close: () -> Unit) = Sheet(t("Câmera em outro lugar"), t("Chácara, loja ou casa dos pais: a TV precisa enxergar aquela rede. O jeito simples e seguro é uma rede privada gratuita, como o Tailscale.\n\n1. Instale o Tailscale na TV, pela Play Store, e entre com a sua conta.\n2. No local da câmera, deixe um aparelho ligado com o Tailscale na mesma conta: um computador, uma TV box ou um roteador compatível.\n3. Nesse aparelho, ative \"Subnet router\" para a rede da câmera.\n4. Aqui, adicione a câmera com o mesmo IP que ela tem lá.\n\nEvite abrir a porta da câmera no roteador: qualquer pessoa na internet poderia tentar entrar."), width = 660.dp, glyph = Ic.globe) { Button(t("Entendi"), primary = true) { close() } }
