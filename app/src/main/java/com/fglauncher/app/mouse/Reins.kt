package com.fglauncher.app.mouse

import android.app.Activity
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.view.Choreographer
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowInsets
import com.fglauncher.app.Hub
import com.fglauncher.app.ui.kit.Firm
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.pow

/**
 * O embalo do mouse, igual ao do Android: devagar, cada passo do mouse vale um ponto, para acertar o alvo; rápido, vale até
 * três. Sem ele, a mesma mão que acerta um botão não atravessaria a tela.
 */
class Swift {
    private var last = 0L; private var pace = 0f
    fun of(dx: Float, dy: Float, at: Long): Float {
        val gap = at - last; last = at
        if (gap > 120 || gap < 0) pace = 0f
        val dt = gap.coerceIn(1, 120)
        pace += (hypot(dx, dy) * 1_000f / dt - pace) * (dt / 24f).coerceAtMost(1f)
        return 1f + ((pace - SLOW) / (FAST - SLOW)).coerceIn(0f, 1f) * 2f
    }
    private companion object { const val SLOW = 500f; const val FAST = 3_000f }
}

/** O clique com o botão direito que está passando pelas telas do launcher, e se algum item já respondeu a ele. */
object Right { var on = false; var taken = false }

/**
 * As rédeas do mouse de verdade. O Android anda com o ponteiro contando pontos da tela, e não o tamanho dela: numa TV que
 * entrega 4K, o mesmo gesto atravessa só metade do caminho. E nenhum aplicativo pode mudar essa velocidade. O que ele pode é
 * pedir para receber o movimento cru do mouse, como fazem os jogos, e mover o ponteiro do launcher no lugar do da TV.
 *
 * Isso só acontece quando a velocidade pedida é mesmo outra. Se a da TV já serve, ou se a TV não deixar, quem anda é o ponteiro
 * dela, como sempre. O teclado da tela, os outros aplicativos e as janelas do sistema também ficam com o ponteiro da TV.
 */
class Reins(private val activity: Activity, private val root: Firm, private val cursor: Cursor, private val hand: OwnHand) : Choreographer.FrameCallback {
    /** As rédeas estão na mão: o movimento cru do mouse chega em [drive]. */
    var held = false; private set
    /** O mouse mexeu, clicou ou rolou. */
    var stir: (press: Boolean) -> Unit = {}
    /** As rédeas foram tomadas ou soltas. */
    var turned: (Boolean) -> Unit = {}
    /** O clique direito não caiu em nenhum item que tenha opções. Posição em pontos da tela. */
    var menu: ((Float, Float) -> Unit)? = null
    /** O que fazer quando o botão lateral do mouse pede para voltar. */
    var back: () -> Unit = {}
    /** Nesta hora as teclas e os cliques têm outro dono, como a proteção de tela. */
    var asleep: () -> Boolean = { false }

    private var x = 0f; private var y = 0f
    /** Onde o ponteiro está, seja ele o nosso ou o da TV. */
    internal val spot: Pair<Float, Float> get() = if (held || cursor.on) cursor.x to cursor.y else x to y
    private var asked = 0L; private var refused = 0
    private var buttons = 0
    private val swift = Swift()
    private var gain = 1f
    private var due = false; private var drawn = 0L

    // ---- Quanto andar ----

    /** Verdadeiro se a velocidade pedida é outra que não a da TV. */
    private fun wanted(): Boolean {
        val want = wish(activity); val tv = system(activity)
        gain = if (cooked) want / tv else want
        return abs(want / tv - 1f) > 0.07f
    }

    /** O ajuste mudou, ou a janela voltou: confere se ainda é preciso. */
    fun review() { refused = 0; if (!wanted() && held) release() }

    // ---- O caminho comum ----

    /** Um evento de mouse como o Android o entrega. Se for o caso, pede as rédeas. */
    fun see(e: MotionEvent) {
        if (!MouseEvents.real(e) || !e.isFromSource(InputDevice.SOURCE_MOUSE)) return
        x = e.rawX; y = e.rawY
        note(e)
        if (held || refused > 2 || e.buttonState != 0 || e.getToolType(0) != MotionEvent.TOOL_TYPE_MOUSE || e.actionMasked == MotionEvent.ACTION_HOVER_EXIT || !root.hasWindowFocus()) return
        val now = SystemClock.uptimeMillis()
        if (now - asked < 700 || !wanted() || keyboard()) return
        asked = now; refused++
        root.grip(); root.requestPointerCapture()
    }

    /** Um clique ou toque. O do botão direito que nenhum item quis abre o menu da tela. */
    fun touch(e: MotionEvent, pass: (MotionEvent) -> Boolean): Boolean {
        see(e)
        if (e.actionMasked == MotionEvent.ACTION_DOWN) { Right.on = e.buttonState and (MouseEvents.LEFT or MouseEvents.RIGHT) == MouseEvents.RIGHT; Right.taken = false }
        val on = Right.on
        val used = pass(e)
        if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) { if (on && !Right.taken && e.actionMasked == MotionEvent.ACTION_UP && !asleep()) menu?.invoke(e.x, e.y); Right.on = false }
        // Quem recusa o aperto não recebe a soltura, e é nela que o menu abre.
        return used || on && menu != null
    }

    // ---- O movimento cru ----

    fun hold(on: Boolean) {
        if (held == on) return
        held = on
        if (on) {
            refused = 0; buttons = 0; root.grip(); root.viewTreeObserver.addOnGlobalFocusChangeListener(eyes)
            // Cada movimento chega na hora, sem esperar o próximo quadro.
            if (Build.VERSION.SDK_INT >= 30) root.requestUnbufferedDispatch(InputDevice.SOURCE_CLASS_TRACKBALL)
            turned(true); cursor.show(quick = true); cursor.to(x, y)
        } else {
            if (Build.VERSION.SDK_INT >= 30) root.requestUnbufferedDispatch(InputDevice.SOURCE_CLASS_NONE)
            root.viewTreeObserver.removeOnGlobalFocusChangeListener(eyes)
            if (hand.dragging) hand.release(); buttons = 0; hand.meta = 0
            turned(false)
        }
    }

    /** O movimento cru só chega a quem está no caminho do foco. Se o campo em foco some da tela, a moldura o segura no lugar dele. */
    private val eyes = android.view.ViewTreeObserver.OnGlobalFocusChangeListener { _, _ -> if (held && !root.hasFocus()) root.post { if (held) root.grip() } }

    fun release() { if (held) root.releasePointerCapture() }

    fun drive(e: MotionEvent): Boolean {
        if (!held) return false
        // Um trackpad com vários dedos manda a posição de cada dedo, e não um movimento: esse fica com o ponteiro da TV.
        if (!e.isFromSource(InputDevice.SOURCE_MOUSE_RELATIVE)) { refused = 9; release(); return true }
        note(e)
        val act = e.actionMasked
        var dx = 0f; var dy = 0f
        if (act != MotionEvent.ACTION_SCROLL && act != MotionEvent.ACTION_BUTTON_PRESS && act != MotionEvent.ACTION_BUTTON_RELEASE) {
            for (i in 0..e.historySize) {
                val last = i == e.historySize
                val mx = if (last) e.x else e.getHistoricalX(i); val my = if (last) e.y else e.getHistoricalY(i)
                if (mx == 0f && my == 0f) continue
                // O sensor só conta passos inteiros. Um passo quebrado mostra que a TV já pôs a velocidade e o embalo dela.
                if (!cooked && (mx % 1f != 0f || my % 1f != 0f)) { cooked = true; wanted() }
                val k = gain * if (cooked) 1f else swift.of(mx, my, if (last) e.eventTime else e.getHistoricalEventTime(i))
                dx += mx * k; dy += my * k
            }
        }
        hand.meta = e.metaState
        if (dx != 0f || dy != 0f) { stir(false); if (!cursor.on) cursor.show(quick = true); travel(dx, dy, e.eventTime) }
        press(e.buttonState and (MouseEvents.LEFT or MouseEvents.RIGHT or MouseEvents.MIDDLE))
        if (act == MotionEvent.ACTION_SCROLL) { stir(false); flush(); hand.wheel(e.getAxisValue(MotionEvent.AXIS_HSCROLL), e.getAxisValue(MotionEvent.AXIS_VSCROLL)) }
        return true
    }

    /**
     * O ponteiro anda já; quem está embaixo dele só é avisado uma vez por quadro. Um mouse bom manda mil posições por segundo,
     * e acender e apagar botões mil vezes por segundo é o que faria a TV engasgar.
     */
    private fun travel(dx: Float, dy: Float, at: Long) {
        val soon = at - drawn in 0..2
        cursor.slide(dx, dy, draw = !soon)
        if (!soon) drawn = at
        if (!due) { due = true; Choreographer.getInstance().postFrameCallback(this) }
    }

    override fun doFrame(now: Long) = flush()

    private fun flush() { if (!due) return; due = false; Choreographer.getInstance().removeFrameCallback(this); if (cursor.on) cursor.to(cursor.x, cursor.y) }

    private fun press(now: Int) {
        if (now == buttons) return
        flush()
        val up = buttons and now.inv(); val down = now and buttons.inv()
        if (up != 0 && hand.dragging && up and hand.button != 0) hand.release()
        for (b in ALL) if (down and b != 0) { stir(true); if (!cursor.on) { cursor.show(quick = true); cursor.to(cursor.x, cursor.y) }; if (b == MouseEvents.LEFT) cursor.pulse(); hand.press(b); break }
        buttons = now
        if (up != 0 && keyboard()) release()
    }

    /** Com o teclado da TV aberto, o ponteiro precisa ser o dela: só ele alcança as teclas. */
    fun keyboard(): Boolean = if (Build.VERSION.SDK_INT >= 30) root.rootWindowInsets?.isVisible(WindowInsets.Type.ime()) == true
        else { root.getWindowVisibleDisplayFrame(seen); seen.height() > 0 && seen.bottom < activity.resources.displayMetrics.heightPixels * 0.82f }
    private val seen = android.graphics.Rect()

    /** A tela se arrumou de novo: pode ter sido o teclado que subiu. */
    fun settled() { if (held && keyboard()) release() }

    // ---- O botão direito ----

    private var right = 0L
    private fun note(e: MotionEvent) { if (e.buttonState and MouseEvents.RIGHT != 0) { right = SystemClock.uptimeMillis(); plain(activity, e.device) } }

    /**
     * Muitas TVs transformam o botão direito em Voltar, antes de qualquer aplicativo saber. Aqui ele volta a ser o botão direito. Já o
     * botão lateral dos mouses maiores é mesmo de voltar: um mouse que mostrou ter o direito separado continua voltando com o lateral.
     */
    fun key(e: KeyEvent): Boolean {
        if (e.keyCode != KeyEvent.KEYCODE_BACK || !mine(e) || asleep()) return false
        if (e.action != KeyEvent.ACTION_UP || e.isCanceled) return true
        when {
            // O clique já chegou também como clique: a tecla sobra.
            right > 0 && right >= e.downTime - 400 -> Unit
            e.scanCode != BTN_RIGHT && known(activity, e.device) -> back()
            else -> {
                val px = if (held || cursor.on) cursor.x else x; val py = if (held || cursor.on) cursor.y else y
                stir(true); flush(); hand.meta = 0; hand.move(px, py); hand.click(MouseEvents.RIGHT)
                if (!cursor.on) hand.leave()
            }
        }
        return true
    }

    private fun mine(e: KeyEvent) = e.scanCode == BTN_RIGHT || e.isFromSource(InputDevice.SOURCE_MOUSE) || e.isFromSource(InputDevice.SOURCE_MOUSE_RELATIVE)

    companion object {
        private const val BTN_RIGHT = 0x111
        /** O movimento cru já vem com a velocidade e o embalo da TV. É assim até o Android 11 e, depois dele, em algumas TVs. */
        internal var cooked = Build.VERSION.SDK_INT < 31
        private val ALL = intArrayOf(MouseEvents.LEFT, MouseEvents.RIGHT, MouseEvents.MIDDLE)

        /** Quantas vezes mais longe do que na TV de 1920 por 1080: a velocidade escolhida e o tamanho da tela. */
        fun wish(a: Activity): Float { val c = Hub.get(a).store.now; return if (c.desk.tvPointer) system(a) else c.mouseSpeed / 100f * (a.resources.displayMetrics.heightPixels / 1080f).coerceAtLeast(1f) }

        /** A velocidade que a própria TV já aplica, de um ajuste que nem toda TV mostra. */
        private fun system(a: Activity): Float = 2f.pow(runCatching { Settings.System.getInt(a.contentResolver, "pointer_speed", 0) }.getOrDefault(0).coerceIn(-7, 7) * 0.25f)

        private fun notes(a: Activity) = a.getSharedPreferences("mouse", 0)
        private val plain = HashSet<String>()
        private fun plain(a: Activity, d: InputDevice?) { val id = d?.descriptor ?: return; if (plain.add(id)) notes(a).edit().putBoolean(id, true).apply() }
        private fun known(a: Activity, d: InputDevice?): Boolean { val id = d?.descriptor ?: return false; return id in plain || notes(a).getBoolean(id, false) }

        /** Dá as rédeas a uma tela do launcher que não é a mesa. O ponteiro some quando a pessoa volta ao controle. */
        fun fit(a: Activity, root: Firm): Reins {
            val hand = OwnHand(a); val cursor = Cursor(a, hand); val r = Reins(a, root, cursor, hand)
            val rest = Runnable { if (!hand.dragging) cursor.hide() }
            r.stir = { root.removeCallbacks(rest); root.postDelayed(rest, 15_000) }
            r.turned = { on -> root.removeCallbacks(rest); if (on) root.postDelayed(rest, 15_000) else cursor.hide() }
            r.back = { for (act in intArrayOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) a.dispatchKeyEvent(KeyEvent(act, KeyEvent.KEYCODE_BACK)) }
            r.other = { cursor.hide() }
            root.reins = r
            return r
        }
    }

    /** Uma tecla do controle ou do teclado, que não é do mouse. */
    var other: () -> Unit = {}
}
