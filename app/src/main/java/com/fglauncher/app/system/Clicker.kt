package com.fglauncher.app.system

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import android.view.accessibility.AccessibilityWindowInfo
import android.view.inspector.WindowInspector
import com.fglauncher.app.Hub
import com.fglauncher.app.remote.Front
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.hypot

/**
 * O clique do ponteiro. As telas de TV são feitas para o controle remoto, e muitas não respondem a um toque: a animação do
 * clique aparecia e nada abria. Por isso o clique procura o item que está embaixo do ponteiro e o aciona, como o OK do
 * controle faria. O toque fica para onde a posição importa (jogos, mapas, vídeos) e para as telas que não dizem o que há nelas.
 * Só se olha onde cada item está e o que ele aceita. O que está escrito na tela não é lido.
 */
class Clicker(private val service: AccessibilityService, private val hub: Hub) {
    /** Os caminhos de um clique: direto numa tela do launcher, acionar o item, pôr o foco nele e mandar o OK, tocar na tela, e tocar pela conexão avançada. */
    enum class Way { OWN, ITEM, OK, TOUCH, SHELL }

    private class Spot(val node: AccessibilityNodeInfo?, val pkg: String, val ways: List<Way>, val web: Boolean = false)
    private class Try(val x: Float, val y: Float, val at: Long, val pkg: String, val way: Way, val again: Boolean)

    @Volatile private var stirred = 0L
    @Volatile private var before: Try? = null
    /** O caminho que funcionou em cada aplicativo depois de o primeiro falhar. Só vale enquanto a TV está ligada. */
    private val habits = HashMap<String, Way>()
    /** Por onde foi o último clique, para os testes. */
    @Volatile var last: Way? = null
        private set
    /** Os últimos cliques e os avisos que contaram como resposta, só para os testes. */
    internal val diary = java.util.Collections.synchronizedList(ArrayList<String>())
    private fun note(s: String) { if (!com.fglauncher.app.BuildConfig.DEBUG) return; if (diary.size > 11) diary.removeAt(0); diary += "${SystemClock.uptimeMillis() % 100_000} $s" }

    private fun seenX(v: Float) = HelperService.instance?.zoom?.seenX(v) ?: v
    private fun seenY(v: Float) = HelperService.instance?.zoom?.seenY(v) ?: v

    /** A tela mudou: o último clique deu resultado. */
    fun stir(e: AccessibilityEvent) {
        val from = e.packageName?.toString() ?: return
        val opened = e.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && from != service.packageName && from != "com.android.systemui"
        // Só ganhar o foco também avisa uma mudança, sem dizer qual: isso não é resposta ao clique.
        val changed = e.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED && e.contentChangeTypes != AccessibilityEvent.CONTENT_CHANGE_TYPE_UNDEFINED || e.eventType == AccessibilityEvent.TYPE_VIEW_SCROLLED
        if (opened || changed && from == before?.pkg) { stirred = SystemClock.uptimeMillis(); note("aviso de $from: ${e.eventType}/${e.contentChangeTypes} ${e.className}") }
    }

    /**
     * Clica no ponto. Não há como saber, na hora, se um aplicativo aceitou o clique, e clicar duas vezes por conta própria
     * desfaria um "pausar". Então cada clique usa um caminho só; se nada mudou e a pessoa clica de novo, vai o seguinte.
     */
    suspend fun click(atX: Float, atY: Float): Way? = withContext(Dispatchers.Default) {
        if (own(atX, atY, 0)) { before = null; last = Way.OWN; return@withContext last }
        // Com a tela ampliada, o Android conta o lugar de cada coisa como a pessoa a vê. As telas do launcher respondem pelo lugar de sempre.
        val x = seenX(atX); val y = seenY(atY)
        withContext(Dispatchers.Main) { hub.nerd.pressed(android.view.KeyEvent.KEYCODE_DPAD_CENTER) }
        val spot = look(x.toInt(), y.toInt())
        val (order, again) = plan(spot, x, y)
        var done: Way? = null
        for (way in order) {
            before = Try(x, y, SystemClock.uptimeMillis(), spot.pkg, way, again)
            val ok = run(way, spot, x, y); note("$way em ${spot.pkg}: $ok, de novo=$again, ordem $order")
            if (ok) { done = way; break }
        }
        last = done
        done
    }

    /** Os caminhos deste clique, na ordem, e se ele repete um que não deu em nada. */
    private fun plan(spot: Spot, x: Float, y: Float): Pair<List<Way>, Boolean> {
        val past = before
        if (past != null && past.again && stirred > past.at) habits[past.pkg] = past.way
        val again = past?.takeIf { it.pkg == spot.pkg && hypot(it.x - x, it.y - y) < 40f && SystemClock.uptimeMillis() - it.at < 6_000 && stirred <= it.at }
        val order = habits[spot.pkg]?.takeIf { it in spot.ways }?.let { h -> listOf(h) + (spot.ways - h) } ?: spot.ways
        val first = again?.let { (order.indexOf(it.way) + 1) % order.size } ?: 0
        return order.drop(first) + order.take(first) to (again != null)
    }

    // ---- O OK de verdade ----

    private class Aim(val x: Float, val y: Float, val at: Long, val spot: Spot)
    @Volatile private var aim: Aim? = null

    /**
     * Antes do Android 13, um aplicativo não consegue apertar o OK pela pessoa. Mas é ela mesma quem aperta: basta o foco já
     * estar no item e deixar a tecla passar. Como a resposta tem de ser imediata, o que há embaixo do ponteiro é olhado antes,
     * quando ele para. Com a conexão avançada, o OK vai por ela e nada disto é preciso.
     */
    suspend fun ready(atX: Float, atY: Float) {
        val x = seenX(atX); val y = seenY(atY)
        if (Build.VERSION.SDK_INT >= 33 || hub.tv.linked) return
        val old = aim
        if (old != null && old.x == x && old.y == y && stirred <= old.at && SystemClock.uptimeMillis() - old.at < 3_000) return
        withContext(Dispatchers.Default) { val now = SystemClock.uptimeMillis(); aim = Aim(x, y, now, look(x.toInt(), y.toInt())) }
    }

    /** Verdadeiro se o OK que acabou de ser apertado deve seguir para o aplicativo: o foco já está no item certo. */
    fun raw(atX: Float, atY: Float): Boolean {
        val x = seenX(atX); val y = seenY(atY)
        if (Build.VERSION.SDK_INT >= 33) return false
        val a = aim ?: return false
        val node = a.spot.node ?: return false
        if (a.x != x || a.y != y || SystemClock.uptimeMillis() - a.at > 4_000 || a.spot.pkg == service.packageName) return false
        val (order, again) = plan(a.spot, x, y)
        if (order.first() != Way.OK) return false
        val box = Rect()
        if (!runCatching { node.refresh() && box.also(node::getBoundsInScreen).contains(x.toInt(), y.toInt()) && (node.isFocused || node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)) }.getOrDefault(false)) return false
        before = Try(x, y, SystemClock.uptimeMillis(), a.spot.pkg, Way.OK, again); last = Way.OK
        note("OK de verdade em ${a.spot.pkg}, de novo=$again, ordem $order")
        return true
    }

    /** Segurar o clique: o mesmo que segurar OK sobre o item. */
    suspend fun hold(atX: Float, atY: Float): Boolean = withContext(Dispatchers.Default) {
        if (own(atX, atY, 720)) return@withContext true
        val x = seenX(atX); val y = seenY(atY)
        val node = look(x.toInt(), y.toInt()).node
        node != null && node.isLongClickable && node.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK) || touch(x, y, 720)
    }

    /** Rola o que estiver embaixo do ponteiro. Listas de TV não rolam com o dedo; por isso pede-se à lista que role. */
    suspend fun scroll(atX: Float, atY: Float, dx: Int, dy: Int): Boolean = withContext(Dispatchers.Default) {
        val x = seenX(atX); val y = seenY(atY)
        val root = top(x.toInt(), y.toInt()) ?: return@withContext swipe(x, y, dx, dy)
        roller(root, x.toInt(), y.toInt(), dx, dy, SystemClock.uptimeMillis() + PATIENCE)?.let { (node, act) -> if (node.performAction(act)) return@withContext true }
        swipe(x, y, dx, dy)
    }

    private suspend fun run(way: Way, spot: Spot, x: Float, y: Float): Boolean = when (way) {
        Way.OWN -> own(x, y, 0)
        Way.ITEM -> spot.node?.let { n ->
            // Com o controle, um item só é acionado depois de ganhar o foco, e há telas que ignoram o clique antes disso, como os
            // vídeos sugeridos na tela original da TV. O foco vai primeiro, e a tela ganha um instante para se ajeitar.
            if (n.isFocusable && !n.isFocused && !spot.web && n.performAction(AccessibilityNodeInfo.ACTION_FOCUS)) delay(SETTLE)
            n.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        } == true
        Way.OK -> spot.node?.let { n -> if (n.isFocused || n.performAction(AccessibilityNodeInfo.ACTION_FOCUS)) { delay(70); confirm() } else false } == true
        Way.TOUCH -> touch(x, y, 60)
        Way.SHELL -> hub.tv.sh("input tap ${x.toInt()} ${y.toInt()}") != null
    }

    private suspend fun confirm() = Build.VERSION.SDK_INT >= 33 && service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_DPAD_CENTER) || hub.tv.sh("input keyevent 23") != null

    /**
     * Uma tela do próprio launcher embaixo do ponteiro: o clique vai direto a ela, no mesmo instante. Perguntar ao sistema o
     * que há ali teria de esperar a tela terminar cada quadro.
     */
    private suspend fun own(x: Float, y: Float, ms: Long): Boolean = withContext(Dispatchers.Main) {
        val at = IntArray(2)
        val front = Front.now?.window?.decorView
        val all = if (Build.VERSION.SDK_INT >= 29) WindowInspector.getGlobalWindowViews() else listOfNotNull(front)
        val view = all.lastOrNull { v ->
            val lp = v.layoutParams as? WindowManager.LayoutParams
            if (lp == null || !v.isShown || lp.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE != 0 || v !== front && lp.type != WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY) false
            else { v.getLocationOnScreen(at); x >= at[0] && y >= at[1] && x < at[0] + v.width && y < at[1] + v.height }
        } ?: return@withContext false
        view.getLocationOnScreen(at)
        val start = SystemClock.uptimeMillis()
        fun send(action: Int) { val e = MotionEvent.obtain(start, SystemClock.uptimeMillis(), action, x - at[0], y - at[1], 0); e.source = InputDevice.SOURCE_TOUCHSCREEN; view.dispatchTouchEvent(e); e.recycle() }
        send(MotionEvent.ACTION_DOWN)
        if (ms > 0) delay(ms)
        send(MotionEvent.ACTION_UP)
        true
    }

    // ---- O que há embaixo do ponteiro ----

    private fun look(x: Int, y: Int): Spot {
        val root = top(x, y) ?: return Spot(null, "", listOf(Way.TOUCH, Way.SHELL))
        val pkg = root.packageName?.toString().orEmpty()
        val found = target(root, x, y, false, SystemClock.uptimeMillis() + PATIENCE) ?: return Spot(null, pkg, listOf(Way.TOUCH, Way.SHELL))
        val (node, web) = found
        val kind = node.className?.toString().orEmpty()
        val box = Rect().also(node::getBoundsInScreen)
        val screen = service.resources.displayMetrics
        val wide = box.width().toLong() * box.height() > screen.widthPixels.toLong() * screen.heightPixels * 45 / 100
        // Numa barra de progresso, num jogo ou num vídeo de tela inteira, o que vale é onde se clicou.
        val exact = node.rangeInfo != null || kind.endsWith("SurfaceView") || kind.endsWith("TextureView") || kind.endsWith("SeekBar") || wide && !node.isFocusable
        val own = ArrayList<Way>(2)
        if (node.isClickable) own += Way.ITEM
        if (node.isFocusable && !web) own += Way.OK
        return Spot(node, pkg, if (exact) listOf(Way.TOUCH) + own + Way.SHELL else own + Way.TOUCH + Way.SHELL, web)
    }

    /** A janela de cima naquele ponto. O próprio ponteiro e o filtro de imagem não contam: o Android não os lista. */
    private fun top(x: Int, y: Int): AccessibilityNodeInfo? {
        if (Build.VERSION.SDK_INT >= 33) runCatching { service.clearCache() }
        val box = Rect()
        fun covers(w: AccessibilityWindowInfo): Boolean { w.getBoundsInScreen(box); return box.contains(x, y) }
        return runCatching { service.windows }.getOrDefault(emptyList()).sortedByDescending { it.layer }.filter(::covers).firstNotNullOfOrNull { it.root } ?: service.rootInActiveWindow
    }

    /** O item mais de dentro que aceita um clique ou o foco, começando pelo que está desenhado por cima. O segundo valor diz se é de uma página da internet. */
    private fun target(n: AccessibilityNodeInfo, x: Int, y: Int, inWeb: Boolean, until: Long): Pair<AccessibilityNodeInfo, Boolean>? {
        if (SystemClock.uptimeMillis() > until || !n.isVisibleToUser && !inWeb) return null
        val box = Rect().also(n::getBoundsInScreen)
        val inside = box.contains(x, y)
        if (!inside && !box.isEmpty) return null
        val web = inWeb || n.className?.contains("WebView") == true
        for (k in kids(n)) target(k, x, y, web, until)?.let { return it }
        if (!inside || !n.isEnabled) return null
        return if (n.isClickable || n.isFocusable && alone(n)) n to web else null
    }

    private fun kids(n: AccessibilityNodeInfo) = (n.childCount - 1 downTo 0).mapNotNull { runCatching { n.getChild(it) }.getOrNull() }.sortedByDescending { it.drawingOrder }

    /** Uma lista também recebe foco, mas não é um item: num vão entre dois cartões, o OK abriria o cartão errado. */
    private fun alone(n: AccessibilityNodeInfo): Boolean {
        if (n.isScrollable || n.collectionInfo != null) return false
        val line = ArrayDeque(listOf(n)); var seen = 0
        while (line.isNotEmpty() && seen++ < 40) { for (k in kids(line.removeFirst())) { if (k.isFocusable || k.isClickable) return false; line += k } }
        return true
    }

    private fun roller(n: AccessibilityNodeInfo, x: Int, y: Int, dx: Int, dy: Int, until: Long): Pair<AccessibilityNodeInfo, Int>? {
        if (SystemClock.uptimeMillis() > until || !n.isVisibleToUser) return null
        val box = Rect().also(n::getBoundsInScreen)
        if (!box.contains(x, y)) return null
        for (k in kids(n)) roller(k, x, y, dx, dy, until)?.let { return it }
        if (!n.isScrollable) return null
        val can = n.actionList.map { it.id }
        val exact = when { dy > 0 -> AccessibilityAction.ACTION_SCROLL_DOWN; dy < 0 -> AccessibilityAction.ACTION_SCROLL_UP; dx > 0 -> AccessibilityAction.ACTION_SCROLL_RIGHT; else -> AccessibilityAction.ACTION_SCROLL_LEFT }.id
        if (exact in can) return n to exact
        val sides = AccessibilityAction.ACTION_SCROLL_LEFT.id in can || AccessibilityAction.ACTION_SCROLL_RIGHT.id in can || n.collectionInfo?.let { it.rowCount in 0..1 && it.columnCount > 1 } == true
        val plain = if (dx + dy > 0) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        return if (sides == (dx != 0) && plain in can) n to plain else null
    }

    // ---- O toque na tela ----

    private suspend fun touch(x: Float, y: Float, ms: Long) = gesture(Path().apply { moveTo(x, y) }, ms)

    private suspend fun swipe(x: Float, y: Float, dx: Int, dy: Int): Boolean {
        val m = service.resources.displayMetrics
        val far = m.heightPixels * 0.39f
        // O dedo vai para o lado contrário do que se quer ver.
        fun end(v: Float, d: Int, max: Int) = (v - d * far).coerceIn(2f, max - 2f)
        fun start(v: Float, d: Int, max: Int) = if (abs(end(v, d, max) - v) < far * 0.6f) (v + d * far * 0.7f).coerceIn(2f, max - 2f) else v
        return gesture(Path().apply { moveTo(start(x, dx, m.widthPixels), start(y, dy, m.heightPixels)); lineTo(end(x, dx, m.widthPixels), end(y, dy, m.heightPixels)) }, 260)
    }

    private suspend fun gesture(path: Path, ms: Long): Boolean = suspendCancellableCoroutine { go: CancellableContinuation<Boolean> ->
        val sent = service.dispatchGesture(GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, ms)).build(), object : AccessibilityService.GestureResultCallback() {
            override fun onCompleted(g: GestureDescription?) { if (go.isActive) go.resume(true) }
            override fun onCancelled(g: GestureDescription?) { if (go.isActive) go.resume(false) }
        }, null)
        if (!sent && go.isActive) go.resume(false)
    }

    private companion object { const val PATIENCE = 900L; const val SETTLE = 350L }
}
