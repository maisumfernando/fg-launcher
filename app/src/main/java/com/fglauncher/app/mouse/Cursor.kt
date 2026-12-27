package com.fglauncher.app.mouse

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.Rect
import android.os.Build
import android.view.Choreographer
import android.view.Gravity
import android.view.PointerIcon
import android.view.Surface
import android.view.SurfaceControl
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.annotation.RequiresApi
import kotlin.math.hypot

/**
 * O ponteiro desenhado pelo launcher, para quem não tem mouse: quem o move são as setas do controle ou a tela do celular.
 * Mora numa janelinha própria, do tamanho dele, por cima da tela. Andar com ele é só mudar essa janelinha de lugar: nada do
 * que está embaixo é redesenhado, e por isso ele não engasga nem com várias janelas abertas.
 */
class Cursor(private val activity: Activity, val hand: OwnHand) {
    private val manager = activity.windowManager
    private var arrow: Arrow? = null
    private var lp: WindowManager.LayoutParams? = null
    private val wide get() = activity.resources.displayMetrics.widthPixels
    private val tall get() = activity.resources.displayMetrics.heightPixels
    var x = -1f; private set
    var y = -1f; private set
    val on: Boolean get() = arrow != null

    /**
     * Mostra o ponteiro. Com [quick], ele passa a morar numa folha do circuito de vídeo, assim que ela fica pronta: andar vira uma ordem
     * só, dada na hora, sem esperar o próximo quadro nem o gerente de janelas. É o que um mouse de verdade pede.
     */
    fun show(quick: Boolean = false) {
        if (activity.isFinishing || activity.window.decorView.windowToken == null) return
        if (arrow == null) {
            if (x < 0) { x = wide * 0.5f; y = tall * 0.5f }
            val v = Arrow(activity)
            arrow = v; window(true)
            if (lp == null) { arrow = null; return }
            hand.move(x, y)
        }
        if (quick && sheet == null && !weak && Build.VERSION.SDK_INT >= 29) arrow?.let { v -> sheet = Sheet(activity, v) { seat() }.also { if (!it.attach()) { weak = true; sheet = null } } }
    }

    fun hide() { window(false); if (Build.VERSION.SDK_INT >= 29) sheet?.detach(); sheet = null; arrow = null; hand.leave() }

    /** A janelinha: serve sempre, e é ela que passa por cima de uma lista ou de um aviso aberto noutra janela. */
    private fun window(on: Boolean) {
        val v = arrow ?: return
        if (on == (lp != null)) return
        if (!on) { runCatching { manager.removeViewImmediate(v) }; lp = null; hand.ignore = emptySet(); return }
        val p = WindowManager.LayoutParams(
            v.side, v.side, WindowManager.LayoutParams.TYPE_APPLICATION_SUB_PANEL,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.TOP or Gravity.LEFT; windowAnimations = 0; title = "ponteiro" }
        put(p, v)
        runCatching { manager.addView(v, p) }.onSuccess { lp = p; hand.ignore = setOf(v) }
    }

    /** Escolhe onde o ponteiro mora agora: na folha, se ela está pronta e nada da tela a cobre; se não, na janelinha. */
    private fun seat() {
        val s = sheet ?: return
        if (Build.VERSION.SDK_INT < 29) return
        val over = hand.beneath; val free = s.ready && (over == null || over === activity.window.decorView)
        if (free == (lp == null)) return
        if (free) { s.move(x, y); window(false) } else { window(true); s.move(-9_999f, -9_999f) }
    }
    private var sheet: Sheet? = null
    /** Esta TV não deu a folha: não se pede de novo. */
    private var weak = false
    /** Mora na folha do circuito de vídeo. Só os testes perguntam. */
    internal val quick: Boolean get() = sheet != null && lp == null

    private fun put(p: WindowManager.LayoutParams, v: Arrow) { p.x = (x - v.spot).toInt(); p.y = (y - v.spot).toInt() }

    private fun draw() {
        val v = arrow ?: return; val p = lp
        if (p != null) { put(p, v); runCatching { manager.updateViewLayout(v, p) } } else if (Build.VERSION.SDK_INT >= 29) sheet?.move(x, y)
    }

    /** Só o ponteiro anda. Quem está embaixo é avisado depois, por [to]. */
    fun slide(dx: Float, dy: Float, draw: Boolean = true) {
        x = (x + dx).coerceIn(0f, (wide - 1f).coerceAtLeast(0f)); y = (y + dy).coerceIn(0f, (tall - 1f).coerceAtLeast(0f))
        if (draw) draw()
    }

    /** Leva o ponteiro a um ponto da tela. Devolve quanto dele ficou para fora, em cada direção. */
    fun to(nx: Float, ny: Float): Pair<Float, Float> {
        val cx = nx.coerceIn(0f, (wide - 1f).coerceAtLeast(0f)); val cy = ny.coerceIn(0f, (tall - 1f).coerceAtLeast(0f))
        x = cx; y = cy
        draw()
        hand.move(cx, cy)
        if (sheet != null) seat()
        arrow?.wear(look(cx, cy))
        return nx - cx to ny - cy
    }

    fun by(dx: Float, dy: Float) = to(x + dx, y + dy)

    fun pulse() { arrow?.pulse() }
    fun mode(m: Mode) { arrow?.mode = m }

    // ---- O desenho certo para cada lugar ----

    private val known by lazy { TYPES.map { (type, shape) -> runCatching { PointerIcon.getSystemIcon(activity, type) }.getOrNull() to shape } }

    /** O que as telas pedem ao mouse de verdade (mão num link, traço num texto, setas numa borda) vale também para este. */
    private fun look(px: Float, py: Float): Look {
        if (hand.dragging) return arrow?.look ?: Look.ARROW
        val view = hand.beneath ?: return Look.ARROW
        val at = IntArray(2).also(view::getLocationOnScreen)
        val e = MouseEvents.make(android.view.MotionEvent.ACTION_HOVER_MOVE, px - at[0], py - at[1])
        val icon = try { runCatching { view.onResolvePointerIcon(e, 0) }.getOrNull() } finally { e.recycle() } ?: return Look.ARROW
        return known.firstOrNull { it.first == icon }?.second ?: Look.ARROW
    }

    enum class Look { ARROW, HAND, TEXT, SIDES, UPDOWN, FALL, CLIMB }
    enum class Mode { POINT, SCROLL, DRAG }

    private companion object {
        val TYPES = listOf(PointerIcon.TYPE_HAND to Look.HAND, PointerIcon.TYPE_TEXT to Look.TEXT, PointerIcon.TYPE_HORIZONTAL_DOUBLE_ARROW to Look.SIDES, PointerIcon.TYPE_VERTICAL_DOUBLE_ARROW to Look.UPDOWN, PointerIcon.TYPE_TOP_LEFT_DIAGONAL_DOUBLE_ARROW to Look.FALL, PointerIcon.TYPE_TOP_RIGHT_DIAGONAL_DOUBLE_ARROW to Look.CLIMB)
    }

    /** O ponteiro numa superfície pequena, por cima de tudo o que a tela desenha. O circuito de vídeo da TV a põe no lugar. */
    @RequiresApi(29)
    private class Sheet(private val a: Activity, private val art: Arrow, private val onReady: () -> Unit) : SurfaceHolder.Callback {
        private val view = SurfaceView(a).apply { setZOrderOnTop(true); holder.setFormat(PixelFormat.TRANSLUCENT) }
        private val order = SurfaceControl.Transaction()
        private val whole = Rect(0, 0, art.side, art.side); private val at = Rect()
        var ready = false; private set

        fun attach() = runCatching { view.holder.addCallback(this); a.findViewById<ViewGroup>(android.R.id.content).addView(view, 0, FrameLayout.LayoutParams(art.side, art.side, Gravity.TOP or Gravity.LEFT)) }.isSuccess
        fun detach() { ready = false; art.changed = null; view.holder.removeCallback(this); (view.parent as? ViewGroup)?.removeView(view) }

        fun move(x: Float, y: Float) {
            if (!ready) return
            val l = (x - art.spot).toInt(); val t = (y - art.spot).toInt(); at.set(l, t, l + art.side, t + art.side)
            runCatching { val c = view.surfaceControl; if (c.isValid) order.setGeometry(c, whole, at, Surface.ROTATION_0).setLayer(c, 9).apply() }
        }

        private fun paint() { runCatching { val c = view.holder.lockCanvas() ?: return; try { c.drawColor(0, PorterDuff.Mode.CLEAR); art.paint(c) } finally { view.holder.unlockCanvasAndPost(c) } } }

        override fun surfaceCreated(h: SurfaceHolder) = Unit
        override fun surfaceChanged(h: SurfaceHolder, format: Int, w: Int, height: Int) { ready = true; art.changed = ::paint; paint(); view.post { if (ready) onReady() } }
        override fun surfaceDestroyed(h: SurfaceHolder) { ready = false }
    }

    @SuppressLint("ViewConstructor")
    private class Arrow(c: Context) : View(c) {
        /** Quem mais precisa saber que o desenho mudou. */
        var changed: (() -> Unit)? = null
        private fun renew() { invalidate(); changed?.invoke() }
        private val d = c.resources.displayMetrics.density
        val side = (58 * d).toInt()
        /** Onde fica a ponta, dentro da janelinha. */
        val spot = 20 * d
        var look = Look.ARROW; private set
        var mode = Mode.POINT; set(v) { if (field != v) { field = v; art = null; renew() } }
        private var wave = 0f
        private var art: Bitmap? = null
        private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFE4AB6B.toInt(); style = Paint.Style.STROKE; strokeWidth = 2.4f * d }

        fun wear(l: Look) { if (l != look) { look = l; art = null; renew() } }
        fun pulse() = android.animation.ValueAnimator.ofFloat(0f, 1f).apply { duration = 240; addUpdateListener { wave = it.animatedValue as Float; renew() } }.start()

        override fun onDraw(canvas: Canvas) = paint(canvas)
        fun paint(canvas: Canvas) {
            if (wave > 0f && wave < 1f) { ring.alpha = ((1 - wave) * 255).toInt(); canvas.drawCircle(spot, spot, (5 + wave * 13) * d, ring) }
            canvas.drawBitmap(art ?: draw().also { art = it }, 0f, 0f, null)
        }

        /** Desenhado uma vez por forma; andar com ele é só copiar. */
        private fun draw(): Bitmap {
            val b = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888); val c = Canvas(b)
            val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; setShadowLayer(3.5f * d, 0f, 1.6f * d, 0x8C000000.toInt()) }
            val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF2A1B12.toInt(); style = Paint.Style.STROKE; strokeWidth = 1.5f * d; strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND }
            c.translate(spot, spot)
            fun both(p: Path) { c.drawPath(p, fill); c.drawPath(p, edge) }
            fun two(turn: Float) { c.save(); c.rotate(turn); both(Path().apply { moveTo(-10 * d, 0f); lineTo(-5 * d, -5 * d); lineTo(-5 * d, -1.8f * d); lineTo(5 * d, -1.8f * d); lineTo(5 * d, -5 * d); lineTo(10 * d, 0f); lineTo(5 * d, 5 * d); lineTo(5 * d, 1.8f * d); lineTo(-5 * d, 1.8f * d); lineTo(-5 * d, 5 * d); close() }); c.restore() }
            when {
                mode == Mode.SCROLL -> { two(90f); c.drawCircle(0f, 0f, 1.6f * d, edge) }
                look == Look.SIDES -> two(0f); look == Look.UPDOWN -> two(90f); look == Look.FALL -> two(45f); look == Look.CLIMB -> two(-45f)
                look == Look.TEXT -> { val t = Path().apply { moveTo(-3.4f * d, -9 * d); quadTo(0f, -9 * d, 0f, -7 * d); lineTo(0f, 7 * d); quadTo(0f, 9 * d, -3.4f * d, 9 * d); moveTo(3.4f * d, -9 * d); quadTo(0f, -9 * d, 0f, -7 * d); moveTo(0f, 7 * d); quadTo(0f, 9 * d, 3.4f * d, 9 * d) }; c.drawPath(t, Paint(edge).apply { color = Color.WHITE; strokeWidth = 4 * d }); c.drawPath(t, edge) }
                else -> {
                    both(Path().apply { moveTo(0f, 0f); lineTo(0f, 19 * d); lineTo(5.1f * d, 14.3f * d); lineTo(8.6f * d, 21.8f * d); lineTo(12f * d, 20.2f * d); lineTo(8.7f * d, 13f * d); lineTo(15.4f * d, 12.6f * d); close() })
                    // Num link ou botão, um pingo da cor do café junto à ponta: a seta continua a mesma, e o olho não se perde.
                    if (look == Look.HAND || mode == Mode.DRAG) { fill.color = 0xFFE4AB6B.toInt(); c.drawCircle(19 * d, 4 * d, if (mode == Mode.DRAG) 5f * d else 3.4f * d, fill); c.drawCircle(19 * d, 4 * d, if (mode == Mode.DRAG) 5f * d else 3.4f * d, edge) }
                }
            }
            return b
        }
    }
}

/**
 * Setas do controle viram movimento. O ponteiro anda por tempo, e não por quadro: a velocidade é a mesma numa TV rápida ou
 * lenta. Um toque dá um passo curto, para acertar o alvo; segurando, ele logo atravessa a tela.
 */
class Glide(private val width: () -> Int, private val speed: () -> Int, private val go: (dx: Float, dy: Float, dt: Float) -> Unit) : Choreographer.FrameCallback {
    private var dx = 0; private var dy = 0
    private var held = 0f; private var tick = 0L; private var running = false
    val moving: Boolean get() = running
    /** Direções apertadas agora: duas setas juntas andam na diagonal. */
    private val down = LinkedHashMap<Int, Pair<Int, Int>>()

    fun press(key: Int, x: Int, y: Int) { if (down.put(key, x to y) == null) turn() }
    fun release(key: Int) { if (down.remove(key) != null) turn() }
    fun stop() { down.clear(); turn() }

    private fun turn() {
        val was = dx != 0 || dy != 0
        dx = down.values.sumOf { it.first }.coerceIn(-1, 1); dy = down.values.sumOf { it.second }.coerceIn(-1, 1)
        if (dx == 0 && dy == 0) { running = false; return }
        // Trocar de seta sem soltar mantém parte do embalo.
        held = if (was) held * 0.5f else 0f
        // O primeiro passo sai com a tecla, sem esperar um quadro: um toque muito curto também anda.
        if (!running) { running = true; tick = System.nanoTime(); step(0.03f); Choreographer.getInstance().postFrameCallback(this) }
    }

    override fun doFrame(now: Long) {
        if (!running) return
        val dt = ((now - tick) / 1e9f).coerceIn(0.002f, 0.08f)
        tick = now; step(dt)
        Choreographer.getInstance().postFrameCallback(this)
    }

    private fun step(dt: Float) {
        held += dt
        val k = (held / 0.42f).coerceAtMost(1f)
        val n = hypot(dx.toFloat(), dy.toFloat()).coerceAtLeast(1f)
        val step = width() * (0.17f + 1.15f * k * k) * dt * speed() / 100f / n
        go(dx * step, dy * step, dt)
    }
}
