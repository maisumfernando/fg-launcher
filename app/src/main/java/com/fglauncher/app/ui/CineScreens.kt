package com.fglauncher.app.ui

import android.content.Context
import android.content.Intent
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.view.Gravity
import android.view.KeyEvent
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.TextureView
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.fglauncher.app.Hub
import com.fglauncher.app.MainActivity
import com.fglauncher.app.UiEvent
import com.fglauncher.app.cine.CineAsk
import com.fglauncher.app.cine.CineState
import com.fglauncher.app.cine.CineTrouble
import com.fglauncher.app.cine.CineWhere
import com.fglauncher.app.core.I18n
import com.fglauncher.app.core.t
import com.fglauncher.app.system.Actions
import com.fglauncher.app.system.Floats
import com.fglauncher.app.system.OverlayWindow
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.FgTheme
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.kit.Bud
import com.fglauncher.app.ui.kit.Busy
import com.fglauncher.app.ui.kit.Button
import com.fglauncher.app.ui.kit.Glass
import com.fglauncher.app.ui.kit.HaloHost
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
import com.fglauncher.app.ui.settings.BluetoothSheet
import com.fglauncher.app.ui.settings.Tall
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlin.math.sqrt

/** Onde a câmera do FG Cine aparece: convites, janela pequena e tela cheia. */
object CineWindows {
    private var small: OverlayWindow? = null
    private var question: OverlayWindow? = null

    /** Quanto o painel rápido ocupa do lado da tela, em pontos da TV: a janela pequena sai de cima dele. */
    val beside = MutableStateFlow(0)

    fun canFloat(hub: Hub) = Floats.can(hub)
    fun needPermission(hub: Hub) = hub.toast(t("Para a janela pequena, libere \"Aparecer sobre outros aplicativos\" em Ajustes, Privacidade, Permissões"))

    /** Um celular novo pede autorização: o número aparece por cima do que estiver aberto. */
    suspend fun ask(hub: Hub) {
        val ask = hub.cine.state.value.ask ?: return
        put(hub, onBack = ask::no) { close -> AskSheet(hub, ask, close) } || run { if (hub.cine.state.value.where != CineWhere.FULL) CineActivity.open(hub.app); true }
    }

    /** O FG Cine abriu num celular conhecido. */
    suspend fun arrived(hub: Hub) {
        val conf = hub.store.now
        if (!conf.onboarded) return
        when (conf.cineOpen) {
            "full" -> hub.cine.open(CineWhere.FULL)
            "float" -> hub.cine.open(if (canFloat(hub)) CineWhere.FLOAT else CineWhere.FULL)
            "ask" -> put(hub, onBack = null) { close -> Offer(hub, close) }
        }
    }

    /** Uma pergunta: dentro do launcher, se ele está na tela; senão, no canto, por cima do aplicativo aberto. */
    internal suspend fun put(hub: Hub, onBack: (() -> Unit)?, content: @Composable (close: () -> Unit) -> Unit): Boolean {
        if (MainActivity.visible) { hub.events.emit(UiEvent.Show(content)); return true }
        question?.close()
        fun shut() { question?.close(); question = null }
        // A largura vai escrita: sem ela, o Android corta a janela no tamanho de um diálogo.
        val screen = hub.app.resources.displayMetrics
        question = Floats.open(hub, focus = true, onBack = { onBack?.invoke(); shut() }, place = { gravity = Gravity.BOTTOM or Gravity.END; width = (640 * screen.density).toInt().coerceAtMost(screen.widthPixels) }) {
            Framed(hub) { Box(Modifier.fillMaxWidth().padding(26.dp), Alignment.BottomEnd) { content(::shut) } }
        }
        return question != null
    }

    fun full(hub: Hub) = CineActivity.open(hub.app)

    fun float(hub: Hub) {
        small?.close()
        small = Floats.open(hub, awake = true, place = { spot(hub, hub.cine.state.value.size) }) { Framed(hub) { FloatingCine(hub) } }
        if (small == null) { hub.cine.close(); needPermission(hub) }
    }

    fun closeFloat() { small?.close(); small = null }
    /**
     * O celular saiu. A janela pequena passa a ouvir o controle para se fechar no primeiro botão. Se ela só perdeu o sinal, as
     * setas devolvem o controle ao aplicativo de baixo, e a procura continua.
     */
    fun offerClose(hub: Hub, on: Boolean, lost: Boolean = false, onLeave: () -> Unit = {}) {
        val w = small ?: return
        w.keys = if (!on) null else { e ->
            when {
                e.keyCode in CineActivity.FREE_KEYS -> false
                e.action != KeyEvent.ACTION_UP -> true
                lost && e.keyCode in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_RIGHT -> { w.keys = null; w.listen(false); onLeave(); true }
                else -> { hub.cine.close(); true }
            }
        }
        w.listen(on)
    }
    fun arrange(hub: Hub) { small?.move { spot(hub, hub.cine.state.value.size) } }

    /** Deitada ou em pé, a janela ocupa a mesma área: em pé ela só fica mais alta e mais estreita. */
    private fun WindowManager.LayoutParams.spot(hub: Hub, size: Pair<Int, Int>?) {
        val m = hub.app.resources.displayMetrics
        val conf = hub.store.now
        val wide = m.widthPixels * floatArrayOf(0.22f, 0.30f, 0.42f)[conf.cineSize.coerceIn(0, 2)]
        val ratio = size?.let { it.first.toFloat() / it.second } ?: (16f / 9)
        val area = wide * wide * 9 / 16
        height = sqrt(area / ratio).coerceAtMost(m.heightPixels * 0.72f).toInt()
        width = (height * ratio).toInt()
        val gap = (26 * m.density).toInt()
        // O painel fica no lado em que a leitura termina; só os cantos desse lado precisam andar.
        val onRight = conf.cineCorner == 0 || conf.cineCorner == 3
        x = gap + if (onRight != I18n.rtl) beside.value else 0; y = gap
        gravity = when (conf.cineCorner) { 1 -> Gravity.BOTTOM or Gravity.START; 2 -> Gravity.TOP or Gravity.START; 3 -> Gravity.TOP or Gravity.END; else -> Gravity.BOTTOM or Gravity.END }
    }
}

/** Tema, idioma e realce para o que é desenhado fora das telas do launcher. */
@Composable
private fun Framed(hub: Hub, content: @Composable () -> Unit) {
    val conf by hub.store.config.collectAsState()
    FgTheme(conf) { CompositionLocalProvider(LocalLayoutDirection provides if (I18n.rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) { HaloHost { content() } } }
}

@Composable
private fun rememberFirst(vararg keys: Any?): FocusRequester {
    val first = remember { FocusRequester() }
    LaunchedEffect(*keys) { repeat(16) { if (runCatching { first.requestFocus() }.isSuccess) return@LaunchedEffect; delay(24) } }
    return first
}

/** O convite: aparece quando o FG Cine abre no celular e some sozinho se ninguém responder. */
@Composable
private fun Offer(hub: Hub, close: () -> Unit) {
    val s by hub.cine.state.collectAsState()
    val name = remember { s.phone?.name.orEmpty() }
    val first = rememberFirst(Unit)
    LaunchedEffect(Unit) { delay(14_000); close() }
    LaunchedEffect(s.phone == null, s.where) { if (s.phone == null || s.where != CineWhere.NONE) close() }
    Glass(Modifier.widthIn(max = 560.dp)) {
        Column(Modifier.padding(26.dp), Arrangement.spacedBy(16.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(46.dp).background(Fg.c.raised, CircleShape), Alignment.Center) { Icon(Ic.record, 24.dp, Fg.c.accent, true) }
                Column { Txt(t("FG Cine aberto"), Type.title, lines = 1); Txt(t("Quer ver aqui a câmera de {0}?", name), Type.text, Fg.c.muted, lines = 2) }
            }
            Row(Modifier.keepFocus(), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) {
                Button(t("Ver a câmera"), Ic.play, primary = true, requester = first) { close(); hub.cine.open(CineWhere.FULL) }
                Button(t("Janela pequena"), Ic.copy) { close(); hub.cine.open(CineWhere.FLOAT) }
                Bud(Ic.x, t("Agora não")) { close() }
            }
        }
    }
}

/** A primeira vez de um celular: o mesmo número nas duas telas, e um sim de cada lado. */
@Composable
private fun AskSheet(hub: Hub, ask: CineAsk, close: () -> Unit) {
    val s by hub.cine.state.collectAsState()
    val agreed by ask.agreed.collectAsState()
    val first = rememberFirst(agreed)
    LaunchedEffect(s.ask) { if (s.ask !== ask) close() }
    Glass(Modifier.width(560.dp)) {
        Column(Modifier.padding(30.dp), Arrangement.spacedBy(12.dp)) {
            Txt(t("Autorizar {0}?", ask.name), Type.title)
            Txt(ask.code.chunked(3).joinToString(" "), Type.hero.copy(fontSize = Type.hero.fontSize * 1.9f, lineHeight = Type.hero.fontSize * 2.2f, letterSpacing = Type.hero.fontSize * 0.08f), Fg.c.accent)
            Txt(if (agreed) t("Agora toque em \"É o mesmo\" no celular.") else t("O celular mostra este mesmo número? Então ele é o seu, e vai poder mostrar a câmera nesta TV. É só na primeira vez."), Type.text, Fg.c.muted)
            Row(Modifier.keepFocus().padding(top = 6.dp), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) {
                if (agreed) { Busy(26.dp); Button(t("Cancelar"), requester = first) { ask.no(); close() } }
                else { Button(t("É o mesmo"), Ic.check, primary = true, requester = first) { ask.yes() }; Button(t("Não é")) { ask.no(); close() } }
            }
        }
    }
}

/** A janela pequena: só a imagem, com os cantos redondos. Os botões do controle continuam no que está por baixo dela. */
@Composable
private fun FloatingCine(hub: Hub) {
    val s by hub.cine.state.collectAsState()
    val beside by CineWindows.beside.collectAsState()
    var offer by remember { mutableStateOf(false) }
    LaunchedEffect(s.trouble) {
        offer = false; CineWindows.offerClose(hub, false)
        val lost = s.trouble == CineTrouble.LOST
        if (!lost && s.trouble != CineTrouble.CLOSED) return@LaunchedEffect
        delay(if (lost) 4_000 else 500)
        offer = true; CineWindows.offerClose(hub, true, lost) { offer = false }
    }
    LaunchedEffect(s.size, Fg.conf.cineSize, Fg.conf.cineCorner, beside) { CineWindows.arrange(hub) }
    Box(Modifier.fillMaxSize().clip(RoundedCornerShape(14.dp)).background(Color.Black), Alignment.Center) {
        AndroidView({ context ->
            TextureView(context).apply {
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    private var out: Surface? = null
                    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, w: Int, h: Int) { out = Surface(texture).also(hub.cine::attach) }
                    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, w: Int, h: Int) { setTransform(Matrix()) }
                    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
                    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean { out?.let { hub.cine.detach(it); it.release() }; out = null; return true }
                }
            }
        }, Modifier.fillMaxSize())
        Status(s, small = true, offer = offer) { hub.cine.close() }
    }
}

/** O que dizer quando não há imagem. Com ela na tela, nada. */
@Composable
private fun Status(s: CineState, small: Boolean, offer: Boolean, onClose: () -> Unit) {
    // Uma falha de um instante não merece palavra nenhuma.
    var late by remember { mutableStateOf(false) }
    LaunchedEffect(s.picture, s.trouble) { late = false; if (!s.picture) { delay(if (s.trouble == CineTrouble.LOST) 1_500 else 500); late = true } }
    if (s.picture || !late) return
    val text = when (s.trouble) {
        CineTrouble.LOST -> t("Procurando o celular de novo…")
        CineTrouble.CLOSED -> t("O FG Cine foi fechado no celular.")
        CineTrouble.HELD, CineTrouble.STUCK -> s.reason
        CineTrouble.NONE -> t("Esperando a imagem do celular…")
    }
    val closer = remember { FocusRequester() }
    LaunchedEffect(offer) { if (offer) repeat(20) { delay(40); if (runCatching { closer.requestFocus() }.isSuccess && it > 6) return@LaunchedEffect } }
    HaloHost(Modifier.widthIn(max = if (small) 260.dp else 480.dp).background(Color.Black.copy(alpha = 0.72f), RoundedCornerShape(18.dp))) { Column(Modifier.padding(horizontal = 18.dp, vertical = 14.dp), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
        if (s.trouble == CineTrouble.NONE || s.trouble == CineTrouble.LOST) Busy(if (small) 20.dp else 30.dp)
        Txt(text, if (small) Type.small else Type.label, Color.White, align = androidx.compose.ui.text.style.TextAlign.Center)
        if (offer) Button(t("Fechar"), Ic.x, primary = true, requester = closer) { onClose() }
    } }
}

/** A câmera em tela cheia: só a imagem. Os controles aparecem com qualquer botão e somem sozinhos. */
class CineActivity : ScreenActivity() {
    override val keepOn = true
    private var leaving = false

    @Composable
    override fun Content() {
        val s by hub.cine.state.collectAsState()
        val modals = LocalModals.current
        val root = remember { FocusRequester() }
        var bar by remember { mutableStateOf(true) }
        var picking by remember { mutableStateOf(false) }
        var wake by remember { mutableIntStateOf(0) }
        // O aperto que acende os controles não age: o soltar da mesma tecla também é engolido.
        val eaten = remember { intArrayOf(0) }
        val controls = remember { FocusRequester() }

        LaunchedEffect(Unit) { if (hub.cine.state.value.where != CineWhere.FULL && hub.cine.state.value.ask == null) hub.cine.open(CineWhere.FULL) }
        LaunchedEffect(s.where, s.ask) { if (s.where != CineWhere.FULL && s.ask == null) { if (s.where == CineWhere.FLOAT) delay(350); if (hub.cine.state.value.where != CineWhere.FULL) { leaving = true; finish() } } }
        LaunchedEffect(s.ask) { s.ask?.let { ask -> modals.open { close -> AskSheet(hub, ask, close) } } }
        // O celular saiu: o botão de fechar já vem em foco, sem precisar acender os controles.
        var offer by remember { mutableStateOf(false) }
        LaunchedEffect(s.trouble) {
            offer = false
            if (s.trouble != CineTrouble.LOST && s.trouble != CineTrouble.CLOSED) return@LaunchedEffect
            delay(if (s.trouble == CineTrouble.LOST) 4_000 else 500)
            bar = false; picking = false; offer = true
        }
        LaunchedEffect(wake, picking, modals.stack.size) { if (bar && !picking && modals.stack.isEmpty()) { delay(4_500); bar = false } }
        LaunchedEffect(bar, picking, offer) { if (picking || offer) return@LaunchedEffect; repeat(16) { if (runCatching { (if (bar) controls else root).requestFocus() }.isSuccess) return@LaunchedEffect; delay(24) } }
        OnBack(modals.stack.isEmpty()) { if (picking) picking = false else hub.cine.close() }

        Box(Modifier.fillMaxSize().background(Color.Black).onPreviewKeyEvent { e ->
            val k = e.nativeKeyEvent
            if (k.action == KeyEvent.ACTION_UP && eaten[0] == k.keyCode) { eaten[0] = 0; return@onPreviewKeyEvent true }
            if (k.action != KeyEvent.ACTION_DOWN || k.keyCode in FREE_KEYS) return@onPreviewKeyEvent false
            wake++
            if (bar || picking || offer) return@onPreviewKeyEvent false
            bar = true; eaten[0] = k.keyCode
            true
        }, Alignment.Center) {
            val ratio = s.size?.let { it.first.toFloat() / it.second } ?: (16f / 9)
            AndroidView({ context ->
                SurfaceView(context).apply {
                    holder.addCallback(object : SurfaceHolder.Callback {
                        override fun surfaceCreated(h: SurfaceHolder) = hub.cine.attach(h.surface)
                        override fun surfaceChanged(h: SurfaceHolder, format: Int, w: Int, height: Int) = Unit
                        override fun surfaceDestroyed(h: SurfaceHolder) = hub.cine.detach(h.surface)
                    })
                }
            }, Modifier.then(if (ratio >= 16f / 9) Modifier.fillMaxWidth() else Modifier.fillMaxHeight()).aspectRatio(ratio, matchHeightConstraintsFirst = ratio < 16f / 9))
            Box(Modifier.size(1.dp).focusRequester(root).focusable())
            Status(s, small = false, offer = offer) { hub.cine.close() }

            AnimatedVisibility(bar && !picking, Modifier.align(Alignment.BottomCenter), enter = fadeIn(tween(160)) + slideInVertically { it / 4 }, exit = fadeOut(tween(260)) + slideOutVertically { it / 4 }) {
                Bar(s, controls, onLook = { picking = true }, onSound = { sound(s) })
            }
            AnimatedVisibility(picking, Modifier.align(Alignment.CenterEnd), enter = fadeIn(tween(160)) + slideInHorizontally { it / 3 }, exit = fadeOut(tween(200)) + slideOutHorizontally { it / 3 }) { Looks(s) }
        }
    }

    @Composable
    private fun Bar(s: CineState, first: FocusRequester, onLook: () -> Unit, onSound: () -> Unit) {
        val c = s.camera
        // O realce do foco é desenhado por esta moldura: a da tela fica escondida atrás da imagem.
        HaloHost(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))))) { Row(Modifier.fillMaxWidth().padding(start = 44.dp, end = 44.dp, top = 60.dp, bottom = 28.dp), Arrangement.SpaceBetween, Alignment.Bottom) {
            Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (c.recording) Box(Modifier.size(11.dp).background(if (c.paused) Color.White.copy(alpha = 0.5f) else Fg.c.danger, CircleShape))
                    Txt(if (c.recording) clock(c.seconds) else listOf(c.mode, c.format).filter { it.isNotBlank() }.joinToString("  "), Type.title, Color.White, lines = 1)
                }
                Txt(s.looks.firstOrNull { it.id == c.look }?.name ?: s.phone?.name.orEmpty(), Type.small, Color.White.copy(alpha = 0.72f), lines = 1)
            }
            Row(Modifier.keepFocus(), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) {
                Button(if (c.recording) t("Parar") else if (c.photo) t("Fotografar") else t("Gravar"), if (c.recording) Ic.stop else if (c.photo) Ic.camera else Ic.record, primary = true, enabled = c.ready && !c.busy, requester = first) { hub.cine.shutter() }
                if (c.looks) Bud(Ic.palette, t("Perfil de cor"), on = c.look.isNotEmpty(), onClick = onLook)
                Bud(Ic.swap, t("Espelhar"), on = c.mirrored) { hub.cine.mirror(!c.mirrored) }
                if (c.mic) Bud(Ic.headphones, if (s.sound) t("Desligar o som") else t("Ouvir o som"), on = s.sound, onClick = onSound)
                Bud(Ic.copy, t("Janela pequena")) { hub.cine.open(CineWhere.FLOAT) }
                Bud(Ic.x, t("Fechar")) { hub.cine.close() }
            }
        } }
    }

    /** Os perfis de cor do celular, ao lado da imagem e sem escurecê-la: escolher é olhar. */
    @Composable
    private fun Looks(s: CineState) {
        val first = rememberFirst(Unit)
        val all = listOf(com.fglauncher.app.cine.CineLook("", t("Natural"))) + s.looks
        val now = s.camera.look
        Glass(Modifier.padding(22.dp).width(300.dp).fillMaxHeight(), corner = 28.dp) {
            LazyColumn(Modifier.fillMaxSize().keepFocus(), contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(3.dp), state = androidx.compose.foundation.lazy.rememberLazyListState((all.indexOfFirst { it.id == now } - 3).coerceAtLeast(0))) {
                item { Txt(t("Perfil de cor"), Type.heading, modifier = Modifier.padding(start = 12.dp, top = 6.dp, bottom = 8.dp)) }
                items(all, key = { it.id }) { l -> Line(l.name, requester = if (l.id == now || (now.isNotEmpty() && s.looks.none { it.id == now } && l.id.isEmpty())) first else null, end = { heat -> if (l.id == now) Icon(Ic.check, 17.dp, Fg.c.accent, true, heat = heat, hot = Fg.c.onAccent) }) { hub.cine.look(l.id) } }
            }
        }
    }

    private fun sound(s: CineState) {
        if (s.sound) { hub.cine.setSound(false); return }
        if (hub.cine.setSound(true)) return
        asks.value = true
    }

    private val asks = MutableStateFlow(false)

    @Composable
    override fun Over() {
        val modals = LocalModals.current
        val ask by asks.collectAsState()
        LaunchedEffect(ask) { if (ask) { asks.value = false; modals.open { close -> NeedEars(hub, close) } } }
    }

    override fun onStop() {
        super.onStop()
        // Saiu pelo botão Início ou por outro aplicativo: a imagem para. Trocando para a janela pequena, não.
        if (!leaving && !isChangingConfigurations && hub.cine.state.value.where == CineWhere.FULL) { hub.cine.close(); finish() }
    }

    private fun clock(seconds: Int) = if (seconds >= 3600) "%d:%02d:%02d".format(seconds / 3600, seconds / 60 % 60, seconds % 60) else "%02d:%02d".format(seconds / 60, seconds % 60)

    companion object {
        /** Volume e desligar continuam sendo da TV e não acendem nada. */
        internal val FREE_KEYS = setOf(KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE, KeyEvent.KEYCODE_POWER, KeyEvent.KEYCODE_HOME)
        fun open(context: Context) = context.startActivity(Intent(context, CineActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/** Sem fone, o som da TV entraria de novo no microfone. */
@Composable
private fun NeedEars(hub: Hub, close: () -> Unit) {
    val modals = LocalModals.current
    Sheet(t("Use um fone na TV"), t("Pela caixa de som, o microfone do celular ouviria a própria TV. Isso vira um apito agudo e ainda entra na sua gravação. Com um fone, você se ouve sem esse problema. O vídeo continua sendo gravado com som de qualquer jeito."), width = 600.dp, glyph = Ic.headphones) {
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            Button(t("Conectar um fone"), Ic.bluetooth, primary = true) { close(); modals.open { c -> BluetoothSheet(hub, c) } }
            Button(t("Já estou de fone")) { close(); if (!hub.cine.setSound(true, sure = true)) hub.toast(t("Esta TV não abriu a saída de som.")) }
            Button(t("Fechar")) { close() }
        }
    }
}

/** O bloco do painel rápido: é por ele que se comanda a janela pequena, que não recebe os botões do controle. */
@Composable
fun CineCard(hub: Hub, first: FocusRequester? = null, onClose: () -> Unit) {
    val s by hub.cine.state.collectAsState()
    val phone = s.phone ?: return
    val small = s.where == CineWhere.FLOAT
    // Cinco botões numa linha estreita: o nome do que está em foco aparece embaixo do nome do celular.
    var name by remember { mutableStateOf<String?>(null) }
    val say: (String?) -> Unit = { name = it }
    Column(Modifier.fillMaxWidth().padding(bottom = 6.dp).clip(RoundedCornerShape(20.dp)).background(Fg.c.raised.copy(alpha = 0.6f)), Arrangement.Top) { HaloHost(Modifier.fillMaxWidth()) { Column(Modifier.fillMaxWidth().padding(12.dp), Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(42.dp).background(Fg.c.line, CircleShape), Alignment.Center) { Icon(Ic.record, 21.dp, if (s.camera.recording) Fg.c.danger else Fg.c.accent, true) }
            Column(Modifier.weight(1f)) { Txt(phone.name, Type.label, lines = 1, slide = true); Txt(name ?: if (s.camera.recording) t("Gravando") else t("Câmera do FG Cine"), Type.small, if (name != null) Fg.c.accent else Fg.c.muted, lines = 1) }
        }
        Row(Modifier.fillMaxWidth().onFocusChanged { if (!it.hasFocus) name = null }.keepFocus(), Arrangement.spacedBy(8.dp)) {
            Bud(Ic.openOut, t("Tela cheia"), requester = first, say = say) { onClose(); hub.cine.open(CineWhere.FULL) }
            if (!small) Bud(Ic.copy, t("Janela pequena"), say = say) { onClose(); hub.cine.open(CineWhere.FLOAT) }
            else {
                Bud(Ic.move, t("Outro canto"), say = say) { hub.store.edit { it.copy(cineCorner = (it.cineCorner + 1) % 4) } }
                Bud(Ic.zoomIn, t("Tamanho"), say = say) { hub.store.edit { it.copy(cineSize = (it.cineSize + 1) % 3) } }
            }
            if (s.camera.ready) Bud(if (s.camera.recording) Ic.stop else if (s.camera.photo) Ic.camera else Ic.record, if (s.camera.recording) t("Parar") else if (s.camera.photo) t("Fotografar") else t("Gravar"), say = say) { hub.cine.shutter() }
            if (small) Bud(Ic.x, t("Fechar"), say = say) { hub.cine.close() }
        }
    } } }
}

/** Ajustes e explicação, num lugar só. */
@Composable
fun CineSheet(hub: Hub, close: () -> Unit) {
    val s by hub.cine.state.collectAsState()
    val conf = Fg.conf
    val modals = LocalModals.current
    val opens = listOf("ask" to t("Perguntar"), "full" to t("Mostrar em tela cheia"), "float" to t("Mostrar na janela pequena"), "none" to t("Não fazer nada"))
    val sizes = listOf(0 to t("Pequena"), 1 to t("Média"), 2 to t("Grande"))
    val corners = listOf(0 to t("Embaixo, à direita"), 1 to t("Embaixo, à esquerda"), 2 to t("Em cima, à esquerda"), 3 to t("Em cima, à direita"))
    fun set(change: (com.fglauncher.app.core.Config) -> com.fglauncher.app.core.Config) = hub.store.edit(change)
    Tall(t("Câmera do FG Cine"), t("Grave-se com a câmera traseira e veja aqui o enquadramento e o perfil de cor, sem nada por cima."), width = 620, foot = { Button(t("Fechar"), primary = s.phone == null) { close() } }) {
        s.phone?.let { p -> item { Line(p.name, t("Conectado. OK mostra a câmera"), Ic.record) { close(); hub.cine.open(CineWhere.FULL) } } }
        if (s.phones.isEmpty()) item {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), Arrangement.spacedBy(7.dp)) {
                listOf(t("No celular, abra o FG Cine 0.7 ou mais novo, no mesmo Wi-Fi da TV."), t("Toque no painel rápido, no alto à direita, e em \"Ver na TV\"."), t("Escolha esta TV e confira se o número é igual nas duas telas.")).forEachIndexed { i, step -> Row(horizontalArrangement = Arrangement.spacedBy(11.dp)) { Txt("${i + 1}", Type.label, Fg.c.accent); Txt(step, Type.text, Fg.c.muted) } }
            }
        }
        item { Line(t("Receber a câmera do FG Cine"), t("Só de celulares autorizados, pela rede da casa e com a imagem cifrada"), Ic.broadcast, on = conf.cineOn) { set { it.copy(cineOn = !it.cineOn) } } }
        item { Line(t("Quando o FG Cine abrir"), glyph = Ic.play, value = opens.firstOrNull { it.first == conf.cineOpen }?.second) { modals.pick(t("Quando o FG Cine abrir"), opens, conf.cineOpen) { v -> set { it.copy(cineOpen = v) } } } }
        item { Line(t("Tamanho da janela pequena"), glyph = Ic.frame, value = sizes[conf.cineSize.coerceIn(0, 2)].second) { modals.pick(t("Tamanho da janela pequena"), sizes, conf.cineSize) { v -> set { it.copy(cineSize = v) } } } }
        item { Line(t("Lugar da janela pequena"), glyph = Ic.move, value = corners[conf.cineCorner.coerceIn(0, 3)].second) { modals.pick(t("Lugar da janela pequena"), corners, conf.cineCorner) { v -> set { it.copy(cineCorner = v) } } } }
        items(s.phones, key = { it.id }) { p -> Line(p.name, t("Celular autorizado"), Ic.phone) { modals.confirm(t("Esquecer {0}?", p.name), t("Para mostrar a câmera aqui de novo, será preciso conferir o número outra vez."), t("Esquecer"), danger = true) { hub.cine.forget(p.id) } } }
    }
}

/** O cartão na tela inicial, só enquanto o FG Cine está aberto no celular. */
@Composable
fun rememberCinePhone(hub: Hub): String? {
    val name by remember { hub.cine.state.map { it.phone?.name }.distinctUntilChanged() }.collectAsState(hub.cine.state.value.phone?.name)
    return name
}
