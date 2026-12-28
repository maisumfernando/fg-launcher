package com.fglauncher.app.ui

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import android.os.SystemClock
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.fglauncher.app.Hub
import com.fglauncher.app.core.AmbientKind
import com.fglauncher.app.core.Sky
import com.fglauncher.app.core.skyWall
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
import com.fglauncher.app.ui.kit.SkySet
import com.fglauncher.app.ui.kit.Tone
import com.fglauncher.app.ui.kit.Txt
import com.fglauncher.app.ui.kit.frost
import com.fglauncher.app.ui.kit.rememberMola
import kotlin.math.ceil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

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
    // O céu da cidade tem a sua própria pintura (ver [SkyWall]). Onde ele não cabe, como atrás de uma foto que ainda não chegou, fica o primeiro da lista.
    return remember(id, p, veil, rtl) { Look.of(if (id == Sky.ID) livings.first().id else id, p, veil, rtl) }
}

/** O céu de agora na cidade da pessoa, conferido uma vez por minuto enquanto alguém pode ver. */
@Composable
fun rememberSky(hub: Hub): Sky {
    val w by hub.weather.now.collectAsState()
    val life = LocalLifecycleOwner.current; val screen = LocalContext.current
    fun look(): Sky {
        // Só na bancada, para ver todos os céus sem esperar pelo tempo.
        if (com.fglauncher.app.BuildConfig.DEBUG) android.provider.Settings.Global.getString(screen.contentResolver, "fg_ceu")?.let { Sky.read("${Sky.ID}-$it-0") }?.let { return it.first }
        return hub.weather.sky(w, java.util.Calendar.getInstance().let { it.get(java.util.Calendar.HOUR_OF_DAY) * 60 + it.get(java.util.Calendar.MINUTE) })
    }
    val sky by produceState(look(), w) { while (true) { life.lifecycle.currentStateFlow.first { it.isAtLeast(Lifecycle.State.STARTED) }; value = look(); delay(if (com.fglauncher.app.BuildConfig.DEBUG) 5_000 else 60_000) } }
    return sky
}

/** O papel de parede do tempo. A letra por cima dele é sempre clara, em qualquer tema. */
@Composable
fun SkyWall(hub: Hub, modifier: Modifier = Modifier, veil: Int = 0, backing: MutableState<Backing?>? = null, darkWall: MutableState<Boolean>? = null, moves: (() -> Boolean)? = null, cover: Cover? = null) {
    val sky = rememberSky(hub); val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    if (darkWall != null) SideEffect { darkWall.value = true }
    LivingWall(remember(sky, veil, rtl, moves != null) { Look.of(sky, if (moves == null) Sky.Part.STILL else Sky.Part.BARE, veil, rtl) }, modifier, backing, moves, cover = cover, sky = sky, skyVeil = veil)
}

/**
 * A imagem de fundo cobre a tela inteira? Enquanto cobre, o que fica embaixo dela não é pintado, e o tom que acalma o fundo entra na própria imagem, em
 * vez de ser outra tela inteira por cima. Lido só ao desenhar.
 */
class Cover {
    internal var test by mutableStateOf<() -> Boolean>({ false })
    /** O tom por cima do fundo neste quadro. */
    internal var wash: () -> Color = { Color.Transparent }
    val full: Boolean get() = test()
}

/** Uma imagem do tamanho da tela, já com o tom que a acalma. */
private fun DrawScope.wall(image: ImageBitmap, cover: Cover?) {
    val w = if (cover != null && cover.full) cover.wash() else Color.Transparent
    drawImage(image, dstSize = IntSize(ceil(size.width).toInt(), ceil(size.height).toInt()), colorFilter = if (w.alpha > 0.002f) ColorFilter.tint(w, BlendMode.SrcAtop) else null)
}

/**
 * Tudo o que fica atrás da interface: fundo do tema ou foto, sempre parados e com o véu de leitura já pintado neles, o reflexo do
 * aplicativo em foco e a camada que acalma o fundo nas outras telas. Entrega em [backing] a cópia que o vidro usa.
 * @param still o fundo em movimento deve parar: há outra tela ou uma janela na frente, ou o launcher não está à vista.
 * @param onFull a imagem passou a cobrir a tela inteira, ou deixou de cobrir.
 */
@Composable
fun Backdrop(hub: Hub, veiled: Boolean, glow: () -> Color?, backing: MutableState<Backing?>, darkWall: MutableState<Boolean>, still: () -> Boolean = { false }, onFull: (Boolean) -> Unit = {}) {
    val cover = remember { Cover() }
    DisposableEffect(Fg.conf.ambient, Fg.conf.wallMoves, Fg.conf.skyWall, Fg.conf.skyMoves) { onDispose { cover.test = { false }; onFull(false) } }
    LaunchedEffect(Unit) { snapshotFlow { cover.full }.collect(onFull) }
    val moves: () -> Boolean = { !still() }
    val conf = Fg.conf
    val c = Fg.c
    Box(Modifier.fillMaxSize().then(if (conf.ambient == AmbientKind.PLAIN) Modifier.background(c.base) else Modifier)) {
        when (conf.ambient) {
            AmbientKind.LIVING -> if (conf.skyWall) SkyWall(hub, Modifier.fillMaxSize(), conf.veil, backing, darkWall, if (conf.skyMoves && conf.motion != com.fglauncher.app.core.Motion.REDUCED) moves else null, cover) else LivingWall(rememberLook(conf.living, conf.veil), Modifier.fillMaxSize(), backing, if (conf.wallMoves && conf.motion != com.fglauncher.app.core.Motion.REDUCED) moves else null, cover = cover)
            AmbientKind.PHOTO -> PhotoWall(hub, conf.veil, backing, darkWall, cover)
            else -> LaunchedEffect(Unit) { backing.value = null }
        }
        if (conf.tintFromApp) Reflection(glow, cover)
        val calm = rememberMola(if (veiled) 1f else 0f, 420f)
        val wash = c.deep.copy(alpha = if (conf.glass > 0) (backing.value?.let { Tone.cover(it.extreme(0f, 0f, 1f, 1f, c.dark), c.deep, c) } ?: 0.6f).coerceIn(0.42f, 0.88f) else if (c.dark) 0.80f else 0.76f)
        cover.wash = { wash.copy(alpha = wash.alpha * calm.value.coerceIn(0f, 1f)) }
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = if (cover.full) 0f else calm.value.coerceIn(0f, 1f); compositingStrategy = CompositingStrategy.ModulateAlpha }.background(wash))
    }
}

/** O tom escuro do tema em uso, para o véu de fotos escuras e de vídeos. */
@Composable
private fun rememberDarkDeep(): Color { val conf = Fg.conf; return remember(conf.theme, conf.photoHue) { Color(Palette.of(Themes.of(conf.theme, conf.photoHue), true).deep) } }

/**
 * O reflexo, na base da tela, da cor do aplicativo em foco. Só aparece depois que o foco para: enquanto a pessoa passa pelos
 * aplicativos, ele não gasta nada.
 */
@Composable
private fun BoxScope.Reflection(glow: () -> Color?, cover: Cover) {
    val dark = Fg.c.dark
    val shown = remember { mutableStateOf(Color.Transparent) }
    val k = remember { Mola(0f, 160f) }
    LaunchedEffect(Unit) {
        snapshotFlow { glow() }.collectLatest { c ->
            delay(260)
            while (Fluid.busy(240)) delay(80)
            com.fglauncher.app.system.Diary.mark("reflexo")
            if (c == null) k.to(0f) else { if (k.goal > 0f && shown.value != c) { k.to(0f); delay(170) }; shown.value = c; k.to(1f) }
        }
    }
    Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(0.44f).graphicsLayer { alpha = k.value.coerceIn(0f, 1f) * (if (dark) 0.24f else 0.20f) * (if (cover.full) 1f - cover.wash().alpha else 1f); compositingStrategy = CompositingStrategy.ModulateAlpha }.drawBehind {
        val c = shown.value
        if (c.alpha > 0f) drawImage(Pool, dstSize = IntSize(ceil(size.width).toInt(), ceil(size.height).toInt()), colorFilter = ColorFilter.tint(c))
    })
}

/**
 * A forma do reflexo: uma elipse que se apaga antes de chegar à borda de cima, para não aparecer um corte. Fica pronta numa imagem pequena.
 * Assim a placa de vídeo só copia pontos, em vez de fazer uma conta para cada um deles em quase metade da tela.
 */
private val Pool: ImageBitmap by lazy {
    val w = 480; val h = 119; val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    fun white(a: Float) = ((a * 255).toInt() shl 24) or 0xFFFFFF
    val round = android.graphics.RadialGradient(w * 0.5f, h * 1.08f, h * 1.06f, intArrayOf(white(1f), white(0.38f), white(0f)), floatArrayOf(0f, 0.45f, 1f), android.graphics.Shader.TileMode.CLAMP)
    round.setLocalMatrix(android.graphics.Matrix().apply { setScale(2.1f, 1f, w * 0.5f, h.toFloat()) })
    android.graphics.Canvas(b).drawPaint(android.graphics.Paint(android.graphics.Paint.DITHER_FLAG).apply { shader = round })
    b.asImageBitmap()
}

/** Uma imagem de fundo: [dim] diz se ela é do lado escuro do tema, e [shown], quanto dela já apareceu. */
private class Sheet(val image: ImageBitmap, val dim: Boolean, val shown: Mola) { /** Saiu mesmo da tela, e não só da lista. */ @Volatile var gone = false }

/**
 * O fundo do tema: uma imagem parada, pintada uma vez pelo [ArtRoom]. Ao trocar de tema, a nova aparece por cima da antiga. Do
 * claro para o escuro, ou o contrário, a antiga sai na hora: a letra já mudou de cor e sumiria sobre ela.
 */
private val walls = mutableStateOf<((Boolean) -> Unit)?>(null)

/** A TV mostrou o movimento a esta quantidade de quadros por segundo. Se não ficou fluido três vezes seguidas, ele se desliga e avisa: um fundo que engasga é pior do que um parado. */
private var slow = 0
private fun insists() = com.fglauncher.app.BuildConfig.DEBUG && android.provider.Settings.Global.getInt(com.fglauncher.app.MainActivity.current?.contentResolver, "fg_fundo_insiste", 0) == 1
private fun paced(fps: Float) {
    android.util.Log.i("FG", "fundo em movimento a %.1f quadros por segundo".format(java.util.Locale.ROOT, fps))
    if (fps >= com.fglauncher.app.ui.kit.LiveWall.SMOOTH) { slow = 0; com.fglauncher.app.ui.kit.Truce.fits(); return }
    // Logo depois de ligada, a TV ainda está abrindo tudo, e qualquer coisa engasga: esse começo não diz nada sobre ela.
    if (android.os.SystemClock.elapsedRealtime() < 120_000 && fps > 0f) return
    slow += if (fps < com.fglauncher.app.ui.kit.LiveWall.CRAWL) 2 else 1
    if (slow < 3 && fps > 0f) return
    // Só na bancada: o emulador desenha no processador, e ali é preciso ver o movimento mesmo lento.
    if (insists()) return
    slow = 0
    val hub = com.fglauncher.app.MainActivity.current?.let(Hub::get) ?: return
    val sky = hub.store.now.skyWall
    if (if (sky) hub.store.now.skyMoves else hub.store.now.wallMoves) { hub.store.edit { if (sky) it.copy(skyMoves = false) else it.copy(wallMoves = false) }; hub.toast(com.fglauncher.app.core.t("Nesta TV o movimento não ficou fluido, e o fundo voltou a ficar parado")) }
}

@Composable
fun LivingWall(look: Look, modifier: Modifier = Modifier, backing: MutableState<Backing?>? = null, moves: (() -> Boolean)? = null, patience: Long = 0, cover: Cover? = null, sky: Sky? = null, skyVeil: Int = 0) {
    val (w, h) = wallSize().let { (w, h) -> if (w > 1920) 1920 to 1920 * h / w else w to h }
    val glass = Fg.conf.glass > 0
    val blur = Fg.conf.glassBlur
    val dim = look.dark
    val layers = remember { mutableStateListOf<Sheet>() }
    var last by remember { mutableStateOf<Bitmap?>(null) }
    // As peças do céu em movimento, e de que imagem elas são.
    var parts by remember { mutableStateOf<Pair<Bitmap, SkySet>?>(null) }
    // Só o fundo em movimento precisa da imagem fora da placa de vídeo.
    LaunchedEffect(look, w, h, moves != null) {
        if (patience > 0) delay(patience)
        val b = ArtRoom.still(look, w, h, solid = moves == null) ?: return@LaunchedEffect
        last = b
        layers += Sheet(b.asImageBitmap(), dim, Mola(0f, 60f))
        if (sky != null && moves != null) {
            val p = sky.paint
            suspend fun piece(s: Sky, part: Sky.Part, w: Int, h: Int) = ArtRoom.still(Look.of(s, part, 0, look.rtl), w, h)
            val heaven = piece(sky, Sky.Part.HEAVEN, 1280, 720); val clouds = piece(sky, Sky.Part.CLOUDS, 1024, 576)
            val drops = if (p.rain > 0 || p.snow > 0) piece(Sky(if (p.snow > 0) Sky.Kind.SNOW else Sky.Kind.STORM, Sky.Light.DAY), Sky.Part.DROPS, 512, 512) else null
            if (heaven != null && clouds != null) parts = b to SkySet(heaven, clouds, drops, sky, skyVeil, look.rtl)
        }
        if (layers.size > 1) { delay(900); while (layers.size > 1) layers.removeAt(0) }
    }
    if (cover != null) SideEffect { cover.test = { moves == null && layers.any { it.dim == dim && it.shown.value >= 1f } } }
    // Em movimento, o desenho mora numa superfície atrás da interface. A imagem parada fica até o primeiro quadro dele chegar, e volta se a TV não der conta.
    val live = remember { mutableStateOf(false) }
    val activity = LocalContext.current as? android.app.Activity
    if (moves != null) {
        val palco = remember(activity) { activity?.let(com.fglauncher.app.ui.kit.Palco::of) }
        val set = parts?.takeIf { sky != null && it.first === last }?.second
        DisposableEffect(palco, last, set) {
            val b = last; var wall: com.fglauncher.app.ui.kit.LiveWall? = null
            if (palco != null && b != null && (sky == null || set != null)) palco.wall(b) { w -> wall = w; w.onReady = { live.value = true }; w.onPace = ::paced; w.stubborn = insists(); if (set != null) w.show(set) else w.show(b, look.id, look.accent, look.dark); w.run(moves()) }
            walls.value = { on -> wall?.run(on) }
            onDispose { walls.value = null; live.value = false; palco?.wall(null, null) }
        }
        LaunchedEffect(last) { snapshotFlow { moves() }.collect { walls.value?.invoke(it) } }
        val screen = LocalContext.current
        LaunchedEffect(Unit) {
            com.fglauncher.app.ui.kit.Truce.attach(screen); val due = (1e9f / (runCatching { @Suppress("DEPRECATION") activity?.windowManager?.defaultDisplay?.refreshRate }.getOrNull()?.takeIf { it > 20f } ?: 60f)).toLong()
            while (!com.fglauncher.app.ui.kit.Truce.settled) {
                if (!live.value || !moves() || !Fluid.busy(250)) { delay(120); continue }
                var a = 0L; while (Fluid.busy(250) && moves()) { val n = androidx.compose.runtime.withFrameNanos { it }; if (a > 0) com.fglauncher.app.ui.kit.Truce.frame(n - a, due); a = n }
            }
        }
    }
    if (backing != null) LaunchedEffect(last, glass, blur) { backing.value = if (glass) last?.let { withContext(Dispatchers.Default) { frost(it, blur) } } else null }
    // Enquanto a primeira não chega, um degradê simples nas mesmas cores.
    val top = Color(look.base); val bottom = Color(look.deep)
    // Com a imagem inteira à vista, ele fica por baixo dela e não precisa ser pintado: seria uma tela inteira pintada à toa em cada quadro.
    if (live.value) return
    Box(modifier.drawWithCache { val b = Brush.linearGradient(listOf(top, bottom), Offset.Zero, Offset(size.width * 0.5f, size.height)); onDrawBehind { if (layers.none { it.dim == dim && it.shown.value >= 1f }) drawRect(b) } }) {
        layers.forEach { l -> key(l) {
            LaunchedEffect(Unit) { l.shown.to(1f) }
            Spacer(Modifier.fillMaxSize().graphicsLayer { alpha = if (l.dim == dim) l.shown.value.coerceIn(0f, 1f) else 0f; compositingStrategy = CompositingStrategy.ModulateAlpha }.drawBehind { wall(l.image, cover) })
        } }
    }
}

/**
 * Espera a tela estar à vista e em descanso há [ms]. Quem acaba de voltar de um aplicativo vai apertar uma seta: o tempo que a TV passou fora daqui não
 * conta como descanso, e a primeira coisa que se via na volta era a tela arrastar.
 */
private suspend fun Lifecycle.still(ms: Long) {
    while (true) {
        currentStateFlow.first { it.isAtLeast(Lifecycle.State.STARTED) }
        if (!Fluid.busy(ms) && SystemClock.elapsedRealtime() - com.fglauncher.app.MainActivity.cameAt > ms) return
        delay(150)
    }
}

/** A foto da vez, trocada de tempos em tempos. */
@Composable
private fun rememberTurn(hub: Hub): Photo? {
    val conf = Fg.conf
    val photo by hub.photos.now.collectAsState()
    val life = LocalLifecycleOwner.current.lifecycle; val turn = conf.photoTurn
    LaunchedEffect(Unit) { hub.net.now.map { it.link }.distinctUntilChanged().drop(1).collect { if (it != com.fglauncher.app.system.Link.NONE) hub.photos.stir() } }
    LaunchedEffect(conf.photoSource, conf.photoTopic, conf.photoPinned, turn) {
        val quick = turn in 1 until 300; var misses = 0
        while (true) {
            val got = runCatching { hub.photos.next(turn) }.getOrNull(); val from = SystemClock.elapsedRealtime()
            // Sem nenhuma foto do acervo escolhido, a volta da internet vale mais do que o relógio.
            val lent = got == null || conf.photoPinned.isEmpty() && hub.photos.lent; if (!lent) misses = 0
            if (!lent && (conf.photoPinned.isNotEmpty() || turn <= 0)) break
            if (lent && !quick) { val was = hub.net.now.value.link; withTimeoutOrNull(minOf(60_000L * ++misses, 600_000L)) { hub.net.now.first { it.link != was && it.link != com.fglauncher.app.system.Link.NONE } } }
            else {
                // A seguinte chega antes da hora dela, sem pressa: a troca não espera pela internet.
                delay(minOf(5_000L, turn * 200L)); life.still(1_200); runCatching { hub.photos.ready(turn) }
                delay((turn * 1_000L - (SystemClock.elapsedRealtime() - from)).coerceAtLeast(0))
            }
            // Só troca à vista de alguém, e nunca no meio da navegação. Com outro aplicativo na frente, nada se baixa nem se desenha.
            life.still(1_200)
        }
    }
    return photo
}

@Composable
private fun rememberPhoto(hub: Hub, w: Int = 1920, h: Int = 1080): Pair<Photo, Bitmap>? {
    val photo = rememberTurn(hub)
    val shown by produceState<Pair<Photo, Bitmap>?>(null, photo) { photo?.let { p -> hub.photos.bitmap(p, w, h)?.let { value = p to ArtRoom.firm(it) } } }
    return shown
}

/**
 * Onde a próxima foto é aberta, recortada e borrada para o vidro: uma linha só, que passa a vez à interface. Nas de costume, ela disputava o processador
 * da TV com a navegação a cada troca, que de fábrica é de meio em meio minuto. É um degrau antes do grupo dos serviços de fundo, que só recebe sobras.
 */
private val darkroom by lazy { java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread({ runCatching { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND - 1) }; r.run() }, "FG foto") }.asCoroutineDispatcher() }

/** Uma foto pronta para a tela, e a cópia dela que o vidro usa, feita com o desfoque [blur]. */
private class Print(val id: String, val image: Bitmap, val glass: Backing?, val blur: Int)

/** Recorta a foto no tamanho da tela e pinta o véu nela de uma vez: na hora de desenhar, é uma imagem só. */
private fun bake(photo: Bitmap, w: Int, h: Int, deep: Int, veil: Float, rtl: Boolean, even: Float = 0f): Bitmap {
    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(out)
    val k = maxOf(w / photo.width.toFloat(), h / photo.height.toFloat())
    val m = android.graphics.Matrix().apply { setScale(k, k); postTranslate((w - photo.width * k) / 2, (h - photo.height * k) / 2) }
    canvas.drawBitmap(photo, m, android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG or android.graphics.Paint.DITHER_FLAG))
    if (even > 0.02f) canvas.drawColor((deep and 0xFFFFFF) or ((even * 255).toInt() shl 24))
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
    return out
}

@Composable
private fun PhotoWall(hub: Hub, veil: Int = 0, backing: MutableState<Backing?>? = null, darkWall: MutableState<Boolean>? = null, cover: Cover? = null) {
    val conf = Fg.conf
    val (w, h) = wallSize()
    hub.photos.wide = w
    val photo = rememberTurn(hub)
    val light = LocalPalette.current.deep
    val night = rememberDarkDeep().toArgb()
    val always = Fg.c.dark
    val v = veil / 100f
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    // A foto como veio do arquivo. Fica à mão só por um instante, para quem está mexendo no véu: guardada, ela pesaria mais do que a tela inteira.
    val raw = remember { arrayOfNulls<Pair<String, Bitmap>>(1) }
    // Foto escura ou de meio-tom ganha véu escuro e letra clara; só as bem claras ficam com letra escura.
    val life = LocalLifecycleOwner.current.lifecycle
    val ready by produceState<Print?>(null, photo, w, h, light, night, always, v, rtl) {
        val p = photo ?: return@produceState
        // A troca de tempos em tempos, com outra foto na tela: ninguém a espera, e tudo o que ela custa pode esperar.
        val turn = value?.let { it.id != p.id } ?: false; val room = if (turn) darkroom else Dispatchers.Default
        val b = raw[0]?.takeIf { it.first == p.id }?.second ?: hub.photos.bitmap(p, w, h, if (turn) darkroom else Dispatchers.IO) ?: return@produceState
        raw[0] = p.id to b
        val shine = withContext(room) { AppsRepo.brightness(b) }
        val dim = always || shine < 0.66f
        // Neve, nuvens e praia pedem mais véu para a letra clara, que vale na tela toda: os nomes ficam em qualquer lugar.
        val soft = withContext(room) { bake(b, w, h, if (dim) night else light, v, rtl, if (dim) ((shine - 0.34f) * 1.15f).coerceIn(0f, 0.44f) else 0f) }
        // A cópia do vidro sai daqui, e não da imagem já entregue à placa de vídeo: lê-la de volta parava a linha que desenha a tela.
        val blur = hub.store.now.glassBlur; val glass = if (backing != null && hub.store.now.glass > 0) withContext(room) { frost(soft, blur) } else null
        if (turn) life.still(QUIET)
        com.fglauncher.app.system.Diary.mark("troca de foto")
        value = Print(p.id, withContext(room) { ArtRoom.firm(soft) }, glass, blur)
        darkWall?.value = dim
        // O matiz da foto alimenta o tema "Da foto".
        // Com a foto trocando a toda hora, ele só é procurado para quem o usa: seriam uma conta e uma escrita no armazenamento da TV a cada troca.
        if (hub.store.now.let { it.theme == "papel" || it.photoPinned.isNotEmpty() || it.photoTurn >= 900 }) { val hue = withContext(room) { AppsRepo.hueOf(b) }; if (hue >= 0 && hue != hub.store.now.photoHue) hub.store.edit { it.copy(photoHue = hue) } }
        // Devolvida na hora: parada à espera da limpeza do Android, ela ocupava por minutos o mesmo que uma tela inteira.
        if (!turn) delay(6_000); if (raw[0]?.second === b) { raw[0] = null; b.recycle() }
    }
    LaunchedEffect(ready, conf.glass > 0, conf.glassBlur) { ready?.let { r -> backing?.value = if (conf.glass > 0) r.glass?.takeIf { r.blur == conf.glassBlur } ?: withContext(Dispatchers.Default) { frost(r.image, conf.glassBlur) } else null } }
    // Até a foto chegar, um degradê nas cores do tema. O fundo desenhado só entra se ela demorar: pintá-lo a cada abertura, para ser coberto em
    // seguida, custava segundos de trabalho a uma TV lenta.
    if (ready == null) LivingWall(rememberLook(conf.living, veil), Modifier.fillMaxSize(), backing, patience = if (conf.photoSource in setOf("mine", "liked")) 2_500 else 10_000)
    // Duas camadas: a nova aparece por cima da antiga.
    val layers = remember { mutableStateListOf<Sheet>() }; val tidy = androidx.compose.runtime.rememberCoroutineScope()
    LaunchedEffect(ready) { ready?.let { r ->
        val s = Sheet(r.image.asImageBitmap(), true, Mola(0f, 40f)); layers += s; delay(1_500)
        // A folha antiga é uma tela inteira na memória da placa de vídeo. Esperando a limpeza do Android, várias delas se juntavam. Ela só é devolvida
        // depois de sair mesmo da tela: com outro aplicativo na frente, isso espera a volta, e uma folha já devolvida não pode ser pintada.
        while (layers.size > 1 && layers.first() !== s) { val old = layers.removeAt(0); tidy.launch { while (!old.gone) delay(1_000); delay(1_000); old.image.asAndroidBitmap().recycle() } }
    } }
    if (cover != null) SideEffect { cover.test = { layers.any { it.shown.value >= 1f } } }
    layers.forEach { l -> key(l) {
        DisposableEffect(Unit) { onDispose { l.gone = true } }
        // Enquanto uma foto entra por cima da outra, a tela inteira é pintada a cada quadro. Se a pessoa volta a mexer no meio disso, a troca termina já.
        LaunchedEffect(Unit) { l.shown.to(1f); while (l.shown.value < 1f) { androidx.compose.runtime.withFrameNanos { }; if (Fluid.busy(60)) { l.shown.hurry(1_600f); break } } }
        Spacer(Modifier.fillMaxSize().graphicsLayer { alpha = l.shown.value.coerceIn(0f, 1f); compositingStrategy = CompositingStrategy.ModulateAlpha }.drawBehind { wall(l.image, cover) })
    } }
}

/** Quanto tempo sem ninguém mexer no controle até a foto trocar à vista. */
private const val QUIET = 2_500L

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
            AmbientKind.LIVING -> if (conf.living == Sky.ID) SkyWall(hub, Modifier.fillMaxSize()) else LivingWall(rememberLook(conf.living), Modifier.fillMaxSize())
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
