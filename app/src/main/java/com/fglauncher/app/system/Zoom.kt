package com.fglauncher.app.system

import android.accessibilityservice.AccessibilityService.MagnificationController
import android.accessibilityservice.AccessibilityServiceInfo
import android.accessibilityservice.MagnificationConfig
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Choreographer
import android.view.Gravity
import android.view.KeyEvent
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inspector.WindowInspector
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.fglauncher.app.Hub
import com.fglauncher.app.core.I18n
import com.fglauncher.app.core.Magnify
import com.fglauncher.app.core.t
import com.fglauncher.app.remote.Front
import com.fglauncher.app.ui.ZoomPlate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.exp

/**
 * A ampliação da tela, para quem tem baixa visão. Quem amplia é o próprio Android, em qualquer aplicativo; aqui se decide o tamanho e para onde olhar.
 *
 * São dois momentos. Em [Mode.MOVE], o controle é da ampliação: as setas movem a imagem, OK muda o tamanho, segurar OK desliga e Voltar passa ao outro.
 * Em [Mode.USE], a pessoa usa a TV como sempre, com a tela ampliada, e a imagem acompanha o item em foco. O botão Início nunca é tomado: ele sai do
 * primeiro momento e faz o que sempre fez. Se a TV apagar, o Android desfaz a ampliação, e o launcher fica sabendo.
 *
 * Desligada, nada disto roda: nenhum relógio, nenhuma janela, nenhum aviso pedido ao Android.
 */
class Zoom(private val service: HelperService, private val hub: Hub) {
    enum class Mode { OFF, MOVE, USE }

    /** Em que momento está. O painel rápido e os ajustes acompanham por aqui. */
    var mode by mutableStateOf(Mode.OFF); private set
    val on: Boolean get() = mode != Mode.OFF

    private val main = Handler(Looper.getMainLooper())
    private val control: MagnificationController get() = service.magnificationController
    private val w get() = service.resources.displayMetrics.widthPixels.toFloat()
    private val h get() = service.resources.displayMetrics.heightPixels.toFloat()

    // O que está na tela agora, e para onde vai. Lidos também de outra linha, por quem pergunta onde está o foco.
    @Volatile private var scale = 1f; @Volatile private var x = 0f; @Volatile private var y = 0f
    private var toScale = 1f; private var toX = 0f; private var toY = 0f
    /** O tamanho escolhido, para a placa. */
    var size by mutableFloatStateOf(1f); private set

    /** Um ponto da tela, no lugar em que ele aparece com a ampliação ligada. Sem ela, é o mesmo. */
    fun seenX(v: Float) = if (on) Magnify.seen(v, x, w, scale) else v
    fun seenY(v: Float) = if (on) Magnify.seen(v, y, h, scale) else v

    /** Liga; ligada, volta a mover a imagem; movendo a imagem, desliga. */
    fun toggle() = when (mode) { Mode.OFF -> start(); Mode.USE -> move(); Mode.MOVE -> stop() }

    private fun start() {
        if (service.serviceInfo.capabilities and AccessibilityServiceInfo.CAPABILITY_CAN_CONTROL_MAGNIFICATION == 0) return refuse()
        scale = 1f; x = w / 2; y = h / 2; toX = x; toY = y
        // Pedir o tamanho de verdade logo de saída diz se a TV obedece, antes de a pessoa ver qualquer coisa mudar de modo.
        if (!put(1.02f, x, y)) return refuse()
        began = SystemClock.elapsedRealtime(); undone.clear(); runCatching { control.addListener(watcher, main) }
        toScale = Magnify.tidy(hub.store.now.zoomScale); size = toScale; mode = Mode.MOVE
        hub.scope.launch { focus()?.let { r -> if (on) { toX = Magnify.hold(r.exactCenterX(), w, toScale); toY = Magnify.hold(r.exactCenterY(), h, toScale) } }; run() }
    }
    private fun refuse() { runCatching { control.reset(false) }; hub.toast(t("Esta TV não deixa ampliar a tela")) }

    private fun move() { mode = Mode.MOVE; main.removeCallbacksAndMessages(null); run() }

    /** A tela fica como está, e o controle volta a ser do aplicativo. */
    private fun use() { if (mode != Mode.MOVE) return; way = null; mode = Mode.USE; plate(true); main.postDelayed(hide, 7_000) }

    fun stop() { if (!on) return; mode = Mode.OFF; clear(); runCatching { control.reset(true) } }

    /** A ampliação saiu: não sobra nada ligado. */
    private fun clear() {
        mode = Mode.OFF; way = null; running = false; main.removeCallbacksAndMessages(null); Choreographer.getInstance().removeFrameCallback(frame)
        runCatching { control.removeListener(watcher) }; board?.close(); board = null
    }
    /** O assistente está sendo encerrado: o Android já desfaz a ampliação de quem sai. */
    fun gone() { if (on) clear() }

    private var began = 0L
    private val undone = ArrayDeque<Long>()
    private val awake get() = service.getSystemService(android.os.PowerManager::class.java)?.isInteractive != false
    /**
     * Alguém mais mexeu. O Android desfaz a ampliação a cada troca de aplicativo, e quem precisa dela a quer de volta: ela é refeita na hora, no mesmo
     * lugar. Com a TV apagada, ou se a TV insistir em desfazê-la, ela sai de vez, e a tela volta ao tamanho dela.
     */
    private val watcher = MagnificationController.OnMagnificationChangedListener { _, _, s, cx, cy ->
        val now = SystemClock.elapsedRealtime()
        if (!on) return@OnMagnificationChangedListener
        if (s > 1.01f || toScale <= 1f) { if (!running && now - began >= 900) { scale = s; x = cx; y = cy; toX = cx; toY = cy }; return@OnMagnificationChangedListener }
        // Este aviso pode chegar atrasado, com a imagem já refeita pelo movimento: vale o que está na tela agora.
        undone.addLast(now); while (undone.size > 1 && now - undone.first() > 4_000) undone.removeFirst()
        if (com.fglauncher.app.BuildConfig.DEBUG) android.util.Log.i("FGLUPA", "o Android desfez a ampliação: TV acesa $awake, vezes ${undone.size}")
        if (!awake || undone.size > 8) stop() else { put(scale, x, y); look() }
    }

    // ---- O movimento ----

    private var way: Pair<Int, Int>? = null
    private var held = 0f
    private var running = false
    private var tick = 0L
    /** Um aperto anda um pedaço do que se vê; segurando, a imagem corre. */
    private val frame = object : Choreographer.FrameCallback {
        override fun doFrame(now: Long) {
            if (!on) { running = false; return }
            val dt = if (tick == 0L) 0.016f else ((now - tick) / 1e9f).coerceIn(0.004f, 0.08f); tick = now
            way?.let { (dx, dy) -> held += dt; if (held > 0.26f) push(dx * dt * 1.1f, dy * dt * 1.1f) }
            val k = 1 - exp(-dt * 13f); val near = 0.6f / toScale
            scale = if (abs(toScale - scale) < 0.004f) toScale else scale + (toScale - scale) * k
            x = if (abs(toX - x) < near) toX else x + (toX - x) * k; y = if (abs(toY - y) < near) toY else y + (toY - y) * k
            put(scale, x, y)
            if (way != null || scale != toScale || x != toX || y != toY) Choreographer.getInstance().postFrameCallback(this) else { running = false; settled() }
        }
    }
    private fun run() { if (!on || running) return; running = true; tick = 0L; if (mode == Mode.MOVE) seen(false); Choreographer.getInstance().postFrameCallback(frame) }
    /** Anda [dx] e [dy], em partes do que se vê. */
    private fun push(dx: Float, dy: Float) { toX = Magnify.hold(toX + dx * w / toScale, w, toScale); toY = Magnify.hold(toY + dy * h / toScale, h, toScale) }
    private fun settled() { if (mode == Mode.MOVE) { main.removeCallbacks(show); main.postDelayed(show, 260) } }

    private fun put(s: Float, cx: Float, cy: Float): Boolean = runCatching {
        if (Build.VERSION.SDK_INT >= 33) control.setMagnificationConfig(MagnificationConfig.Builder().setMode(MagnificationConfig.MAGNIFICATION_MODE_FULLSCREEN).setScale(s).setCenterX(cx).setCenterY(cy).build(), false)
        else { val a = control.setScale(s, false); control.setCenter(cx, cy, false); a || abs(control.scale - s) < 0.01f }
    }.getOrDefault(false)

    private fun resize(s: Float) {
        toScale = s; size = s; toX = Magnify.hold(toX, w, s); toY = Magnify.hold(toY, h, s); hub.store.edit { it.copy(zoomScale = s) }; run()
    }

    // ---- O controle ----

    /** O OK que desligou a ampliação ainda está apertado: o aplicativo não o recebe pela metade. */
    private var swallow = 0
    private var pressing = false
    private val long = Runnable { if (pressing) { pressing = false; swallow = KeyEvent.KEYCODE_DPAD_CENTER; stop() } }

    /** Verdadeiro se a tecla é da ampliação, e não do aplicativo. */
    fun key(e: KeyEvent): Boolean {
        val down = e.action == KeyEvent.ACTION_DOWN; val ok = e.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || e.keyCode == KeyEvent.KEYCODE_ENTER || e.keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER
        if (swallow != 0) { if (ok && !(down && e.repeatCount == 0)) { if (!down) swallow = 0; return true }; swallow = 0 }
        if (mode == Mode.USE) { look(); return false }
        if (mode != Mode.MOVE) return false
        val dx = when (e.keyCode) { KeyEvent.KEYCODE_DPAD_LEFT -> -1; KeyEvent.KEYCODE_DPAD_RIGHT -> 1; else -> 0 }
        val dy = when (e.keyCode) { KeyEvent.KEYCODE_DPAD_UP -> -1; KeyEvent.KEYCODE_DPAD_DOWN -> 1; else -> 0 }
        when {
            dx != 0 || dy != 0 -> if (!down) way = null else if (way != dx to dy) { way = dx to dy; held = 0f; push(dx * 0.16f, dy * 0.16f); run() }
            ok -> if (down) { if (e.repeatCount == 0) { pressing = true; main.postDelayed(long, 620) } } else { main.removeCallbacks(long); if (pressing) { pressing = false; resize(Magnify.next(toScale)) } }
            e.keyCode == KeyEvent.KEYCODE_CHANNEL_UP || e.keyCode == KeyEvent.KEYCODE_PAGE_UP -> if (down) resize(Magnify.step(toScale, 1))
            e.keyCode == KeyEvent.KEYCODE_CHANNEL_DOWN || e.keyCode == KeyEvent.KEYCODE_PAGE_DOWN -> if (down) resize(Magnify.step(toScale, -1))
            e.keyCode == KeyEvent.KEYCODE_BACK -> if (!down) use()
            e.keyCode == KeyEvent.KEYCODE_HOME -> { use(); return false }
            else -> return false
        }
        return true
    }

    // ---- A imagem acompanha ----

    private val checks = longArrayOf(130, 430, 950)
    private val glance = Runnable { hub.scope.launch { follow() } }
    /** Uma tecla ou uma tela nova: olha logo, e de novo quando a lista tiver parado de rolar. */
    fun look() { if (mode != Mode.USE || !hub.store.now.zoomFollow) return; main.removeCallbacks(glance); checks.forEach { main.postDelayed(glance, it) } }
    /** O ponteiro anda: a imagem vai com ele. */
    fun trail(px: Float, py: Float) { if (mode != Mode.USE) return; val d = 24 * service.resources.displayMetrics.density; aim(Rect((px - d).toInt(), (py - d).toInt(), (px + d).toInt(), (py + d).toInt())) }

    private var asking = false
    private suspend fun follow() {
        if (asking || mode != Mode.USE || service.pointing) return
        asking = true
        try { focus()?.let { if (mode == Mode.USE) aim(it) } } finally { asking = false }
    }
    private fun aim(r: Rect) {
        toX = Magnify.reach(toX, r.left.toFloat(), r.right.toFloat(), w, toScale, I18n.rtl); toY = Magnify.reach(toY, r.top.toFloat(), r.bottom.toFloat(), h, toScale)
        if (com.fglauncher.app.BuildConfig.DEBUG) android.util.Log.i("FGLUPA", "item em $r, centro ${x.toInt()},${y.toInt()} para ${toX.toInt()},${toY.toInt()} a ${toScale}x")
        if (toX != x || toY != y) run()
    }

    /**
     * Onde está o item em foco, na tela sem ampliar. Só o lugar dele: o que está escrito não é lido. Numa tela do launcher, ela mesma responde; nas
     * outras, o Android. Nulo quando o aplicativo não conta, e então a imagem fica onde está.
     */
    private suspend fun focus(): Rect? = (ours() ?: withContext(Dispatchers.Default) { theirs() })?.takeIf { Magnify.tells(it.width().toFloat(), it.height().toFloat(), w, h) }

    private fun ours(): Rect? = runCatching {
        val all = if (Build.VERSION.SDK_INT >= 29) WindowInspector.getGlobalWindowViews() else listOfNotNull(Front.now?.window?.decorView)
        val view = all.lastOrNull { it.hasWindowFocus() && it.isShown }?.findFocus() ?: return null
        val r = Rect(); val at = IntArray(2); view.getFocusedRect(r); view.getLocationOnScreen(at); r.offset(at[0], at[1])
        r.takeIf { it.width() in 1..w.toInt() && it.height() in 1..h.toInt() }
    }.getOrNull()

    private fun theirs(): Rect? = runCatching {
        if (Build.VERSION.SDK_INT >= 33) service.clearCache()
        val s = scale; val cx = x; val cy = y; val r = Rect()
        val node = service.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return null
        node.refresh(); node.getBoundsInScreen(r)
        if (com.fglauncher.app.BuildConfig.DEBUG) android.util.Log.i("FGLUPA", "foco em ${node.packageName} ${node.className}: $r a ${s}x em $cx,$cy")
        // O Android conta o lugar já ampliado. Se a imagem andou no meio da pergunta, a olhada seguinte acerta.
        fun real(v: Int, c: Float, size: Float) = Magnify.real(v.toFloat(), c, size, s).toInt()
        Rect(real(r.left, cx, w), real(r.top, cy, h), real(r.right, cx, w), real(r.bottom, cy, h))
    }.getOrNull()

    // ---- A placa que diz o que cada botão faz ----

    private var board: OverlayWindow? = null
    /** A placa some enquanto a imagem anda. */
    private var visible by mutableStateOf(false)
    private val show = Runnable { plate(true) }
    private val hide = Runnable { board?.close(); board = null; visible = false }
    private fun seen(yes: Boolean) { visible = yes; if (!yes) main.removeCallbacks(show) }

    /** Fica no pé do que se vê, e não da tela: ampliada junto com o resto, ela é desenhada menor para sair do tamanho certo. */
    private fun plate(yes: Boolean) {
        val s = toScale; val d = service.resources.displayMetrics.density * LARGE / s; val vw = w / s; val vh = h / s
        val wide = minOf(vw * 0.94f, 620 * d).toInt()
        fun place(p: WindowManager.LayoutParams) { p.gravity = Gravity.BOTTOM or Gravity.LEFT; p.width = wide; p.height = WindowManager.LayoutParams.WRAP_CONTENT; p.x = (toX - wide / 2f).toInt(); p.y = (h - (toY + vh / 2) + 20 * d).toInt() }
        val old = board
        if (old == null) board = service.plaque(::place) { ZoomPlate(hub, this) } else old.move(::place)
        visible = yes
    }
    internal val shown: Boolean get() = visible

    companion object {
        /** A placa é para quem enxerga pouco: um pouco maior que o normal. */
        const val LARGE = 1.3f
    }
}
