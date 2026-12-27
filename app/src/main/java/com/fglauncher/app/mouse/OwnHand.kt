package com.fglauncher.app.mouse

import android.app.Activity
import android.os.Build
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.inspector.WindowInspector

/** Quem executa o que o ponteiro manda: numa tela do launcher ou num aplicativo qualquer. Posições em pontos da tela. */
interface Hand {
    /** O ponteiro foi para este lugar; com um botão apertado, arrasta. */
    fun move(x: Float, y: Float)
    fun press(button: Int = MouseEvents.LEFT)
    fun release()
    /** Rola o que está sob o ponteiro, em pontos da tela. Positivo desce e vai para a direita. */
    fun scroll(dx: Float, dy: Float)
    fun click(button: Int = MouseEvents.LEFT) { press(button); release() }
}

/**
 * A mão que mexe nas telas do próprio launcher. Entrega os eventos à janela que estiver por cima naquele ponto, porque um
 * menu ou uma lista aberta dentro da tela é, para o Android, outra janela.
 */
class OwnHand(private val activity: Activity) : Hand {
    var x = 0f; private set
    var y = 0f; private set
    /** O botão que está apertado agora. */
    var button = 0; private set
    /** Ctrl, Shift e Alt do teclado, para o Ctrl com clique. */
    var meta = 0
    private var since = 0L
    private var held: View? = null
    private var over: View? = null
    /** As janelas que são do ponteiro, e não da tela: ele não pode clicar em si mesmo. */
    var ignore: Set<View> = emptySet()

    val dragging: Boolean get() = held != null
    /** A janela sob o ponteiro. */
    val beneath: View? get() = held ?: over

    private fun windows(): List<View> = (if (Build.VERSION.SDK_INT >= 29) runCatching { WindowInspector.getGlobalWindowViews() }.getOrNull() else older()).orEmpty().ifEmpty { listOf(activity.window.decorView) }

    /** Antes do Android 10 não havia pergunta pronta para isso; a lista estava num campo que o sistema ainda deixava ler. */
    @Suppress("PrivateApi", "DiscouragedPrivateApi", "UNCHECKED_CAST")
    private fun older(): List<View>? = runCatching {
        val c = Class.forName("android.view.WindowManagerGlobal"); val g = c.getMethod("getInstance").invoke(null)
        (c.getDeclaredField("mViews").apply { isAccessible = true }.get(g) as List<View>).toList()
    }.getOrNull()

    /** A janela à mostra mais de cima que contém este ponto e aceita toques. */
    private fun under(px: Float, py: Float): View? {
        val at = IntArray(2)
        return windows().asReversed().firstOrNull { v ->
            if (v in ignore || !v.isShown || v.width == 0) return@firstOrNull false
            val lp = v.layoutParams as? WindowManager.LayoutParams
            if (lp != null && lp.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE != 0) return@firstOrNull false
            // Só as desta tela: a de outra atividade do launcher, parada atrás, não conta.
            if (v !== activity.window.decorView && lp != null && lp.type == WindowManager.LayoutParams.TYPE_BASE_APPLICATION) return@firstOrNull false
            v.getLocationOnScreen(at)
            px >= at[0] && py >= at[1] && px < at[0] + v.width && py < at[1] + v.height
        }
    }

    private fun send(v: View, action: Int, changed: Int = 0, sideways: Float = 0f, upward: Float = 0f, time: Long = SystemClock.uptimeMillis()): Boolean {
        val at = IntArray(2).also(v::getLocationOnScreen)
        val e = MouseEvents.make(action, x - at[0], y - at[1], button, changed, if (button != 0) since else time, meta, sideways = sideways, upward = upward, at = time)
        return try { if (e.isTouch()) v.dispatchTouchEvent(e) else v.dispatchGenericMotionEvent(e) } finally { e.recycle() }
    }

    private fun MotionEvent.isTouch() = actionMasked in setOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL)

    override fun move(x: Float, y: Float) {
        this.x = x; this.y = y
        held?.let { send(it, MotionEvent.ACTION_MOVE); return }
        val v = under(x, y)
        if (v !== over) { over?.let { send(it, MotionEvent.ACTION_HOVER_EXIT) }; over = v; v?.let { send(it, MotionEvent.ACTION_HOVER_ENTER) } }
        v?.let { send(it, MotionEvent.ACTION_HOVER_MOVE) }
        com.fglauncher.app.ui.kit.Glow.sweep(x, y)
    }

    override fun press(button: Int) {
        if (held != null) release()
        val v = under(x, y) ?: return
        // A saída que antecede um aperto leva a mesma hora dele. É por ela que as telas sabem que o ponteiro não foi embora:
        // com horas diferentes, o item sob ele ficaria aceso para sempre.
        val now = SystemClock.uptimeMillis()
        over?.let { send(it, MotionEvent.ACTION_HOVER_EXIT, time = now) }; over = null
        this.button = button; since = now; held = v
        send(v, MotionEvent.ACTION_DOWN, time = now)
        send(v, MotionEvent.ACTION_BUTTON_PRESS, button)
    }

    override fun release() {
        val v = held ?: return
        val was = button
        button = 0
        // O botão já não está apertado, mas o evento ainda pertence a este aperto.
        send(v, MotionEvent.ACTION_BUTTON_RELEASE, was)
        val at = IntArray(2).also(v::getLocationOnScreen)
        val up = MouseEvents.make(MotionEvent.ACTION_UP, x - at[0], y - at[1], 0, 0, since)
        try { v.dispatchTouchEvent(up) } finally { up.recycle() }
        held = null
        move(x, y)
    }

    override fun scroll(dx: Float, dy: Float) {
        val v = held ?: under(x, y) ?: return
        val c = ViewConfiguration.get(activity)
        send(v, MotionEvent.ACTION_SCROLL, sideways = dx / c.scaledHorizontalScrollFactor, upward = -dy / c.scaledVerticalScrollFactor)
    }

    /** A roda de um mouse de verdade, nos degraus dela. */
    fun wheel(h: Float, v: Float) { val to = held ?: under(x, y) ?: return; send(to, MotionEvent.ACTION_SCROLL, sideways = h, upward = v) }

    /** O ponteiro saiu da tela: nada mais fica aceso embaixo dele. */
    fun leave() { com.fglauncher.app.ui.kit.Glow.sweep(-1f, -1f); if (held != null) release(); over?.let { send(it, MotionEvent.ACTION_HOVER_EXIT) }; over = null }
}
