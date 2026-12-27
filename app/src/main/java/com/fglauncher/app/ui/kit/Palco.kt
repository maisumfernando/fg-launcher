package com.fglauncher.app.ui.kit

import com.fglauncher.app.core.soft
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.HardwareRenderer
import android.graphics.PixelFormat
import android.graphics.RenderNode
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Choreographer
import android.view.PixelCopy
import android.view.SurfaceControl
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import androidx.annotation.RequiresApi
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.platform.ComposeView
import com.fglauncher.app.system.Fluid
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/**
 * O palco. Algumas TVs, como as TCL de 2025, entregam ao aplicativo uma tela de 3840 por 2160 pontos, mas têm uma placa de
 * vídeo modesta: pintar oito milhões de pontos a cada quadro não cabe em 16 milésimos de segundo. Aqui a interface é
 * desenhada numa superfície menor, e quem a amplia é o circuito de vídeo da TV, de graça. As teclas, o foco e o teclado
 * continuam na janela de sempre. Numa tela de 1920 por 1080, ou em caso de erro, o palco se desliga e o desenho segue o
 * caminho comum.
 */
@SuppressLint("ViewConstructor")
class Palco(context: Context) : Firm(context), SurfaceHolder.Callback2, ViewTreeObserver.OnDrawListener {
    val content = ComposeView(context)
    private val screen = SurfaceView(context)
    private var pen: Pen? = null
    private var alive = false
    private var want = 0
    private var failed = false

    // ---- O fundo em movimento ----

    private var live: LiveWall? = null
    /** A imagem parada que o fundo em movimento usa: entra nas fotos da tela que o vidro pede. */
    private var under: Bitmap? = null

    /**
     * Põe o fundo em movimento atrás da interface, ou o tira ([set] nulo). Ele mora numa superfície só dele, atrás da janela, e a interface não é
     * repintada a cada quadro. Com o palco ligado, a janela fica vazia e a interface vem na frente, transparente onde só há fundo.
     */
    fun wall(picture: Bitmap?, set: ((LiveWall) -> Unit)?) {
        under = picture
        live?.let { removeView(it); live = null }
        if (set != null) live = LiveWall(context).also { w -> addView(w, 0, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)); set(w) }
        val clear = set != null
        // A troca de formato refaz a superfície na hora, já com outro desenhista: o antigo sai antes.
        if (seeThrough != clear) { seeThrough = clear; if (want > 0) { shut(); screen.holder.setFormat(if (clear) PixelFormat.TRANSLUCENT else PixelFormat.OPAQUE) } }
        // A imagem em repouso é opaca e esconderia o fundo que anda por trás dela.
        plan(); invalidate(); beat()
    }
    private var seeThrough = false

    // ---- A imagem em repouso ----

    /**
     * Uma segunda superfície, com todos os pontos da tela. Quando nada se mexe, a interface é pintada nela uma única vez, e
     * a TV de 4K mostra fotos e letras em 4K de verdade. No primeiro movimento ela sai de cena e o palco menor, que é o
     * rápido, volta a mandar. Parada, a imagem não custa nada; andando, custa o mesmo de antes.
     */
    private var fine: SurfaceView? = null
    private var finePen: Pen? = null
    private var fineOn = false
    private var changed = 0L

    private val fineLife = object : SurfaceHolder.Callback {
        override fun surfaceCreated(h: SurfaceHolder) = Unit
        override fun surfaceChanged(h: SurfaceHolder, format: Int, w: Int, height: Int) {
            if (Build.VERSION.SDK_INT < 29) return
            runCatching { finePen?.close(); finePen = Pen(h.surface, w, height) }.onFailure { finePen = null }
            fineOn = false; soon()
        }
        override fun surfaceDestroyed(h: SurfaceHolder) { fineOn = false; whole.value = false; if (Build.VERSION.SDK_INT >= 29) runCatching { finePen?.close() }; finePen = null }
    }

    /** Liga ou desliga a imagem em repouso. Só faz diferença quando o palco está ligado. */
    var crisp: Boolean
        get() = crisper.value
        set(v) { if (crisper.value == v) return; crisper.value = v; plan() }
    private val crisper = mutableStateOf(false)
    /** Largura do desenho em movimento, ou 0 quando ele já usa a tela toda. */
    val planned: Int get() = want

    private fun plan() {
        val use = crisp && live == null && want > 0 && Build.VERSION.SDK_INT >= 29
        if (use && fine == null) fine = SurfaceView(context).apply { setZOrderOnTop(true); holder.setFormat(PixelFormat.OPAQUE); holder.addCallback(fineLife) }.also { addView(it, 1, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)) }
        if (!use) { main.removeCallbacks(settle); whole.value = false; fine?.let { removeView(it) }; fine = null }
    }

    private val settle = Runnable { if (pen != null && finePen != null && !fineOn) { if (Pulse.busy) soon() else sharpen() } }
    private fun soon() { main.removeCallbacks(settle); if (finePen != null) main.postDelayed(settle, QUIET) }

    @RequiresApi(29)
    private fun lift(on: Boolean) { val s = fine ?: return; runCatching { val c = s.surfaceControl; if (c.isValid) SurfaceControl.Transaction().setLayer(c, 3).setVisibility(c, on).apply() } }

    /** Pinta todos os pontos e, com a imagem pronta, a põe na frente. */
    private fun sharpen() {
        val p = finePen ?: return
        if (Build.VERSION.SDK_INT < 29 || width == 0) return
        if (!whole.value) { whole.value = true; Snapshot.sendApplyNotifications() }
        dirty = false; fineOn = true
        runCatching { p.paint(p.w / width.toFloat(), System.nanoTime(), { main.post { if (fineOn) lift(true) } }) { c -> drawChild(c, content, drawingTime) } }.onFailure { Log.w("FG", "sem imagem em repouso", it); fineOn = false; crisp = false }
    }

    /** Largura do desenho em pontos, ou 0 quando o palco está desligado. */
    val width1: Int get() = if (pen != null) want else 0

    init {
        clipChildren = false
        screen.setZOrderOnTop(true)
        screen.holder.setFormat(PixelFormat.OPAQUE)
        screen.holder.addCallback(this)
        screen.visibility = View.GONE
        addView(screen, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(content, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    /** Liga o palco com esta largura de desenho; 0 ou uma largura que não economiza nada desligam. */
    fun draw(width: Int) {
        val full = resources.displayMetrics.widthPixels
        val w = if (Build.VERSION.SDK_INT >= 29 && !failed && width in 960 until (full * 0.92f).toInt()) width else 0
        if (w == want) return
        val turned = (want > 0) != (w > 0); want = w
        if (turned) screen.holder.setFormat(if (seeThrough) PixelFormat.TRANSLUCENT else PixelFormat.OPAQUE)
        if (w == 0) { shut(); screen.visibility = View.GONE }
        else {
            screen.holder.setFixedSize(w, w * resources.displayMetrics.heightPixels / full)
            screen.visibility = View.VISIBLE
        }
        plan(); invalidate()
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); viewTreeObserver.addOnDrawListener(this); Pulse.hear(wake) }
    override fun onDetachedFromWindow() { Pulse.forget(wake); viewTreeObserver.removeOnDrawListener(this); main.removeCallbacks(settle); shut(); super.onDetachedFromWindow() }

    override fun surfaceCreated(h: SurfaceHolder) { alive = true }

    override fun surfaceChanged(h: SurfaceHolder, format: Int, w: Int, height: Int) {
        if (Build.VERSION.SDK_INT < 29 || want == 0 || w != want) return
        runCatching { shut(); pen = Pen(h.surface, w, height, seeThrough) }.onFailure(::fail)
        invalidate(); paint()
    }

    override fun surfaceDestroyed(h: SurfaceHolder) { alive = false; shut(); invalidate() }
    override fun surfaceRedrawNeeded(h: SurfaceHolder) = paint()

    private fun shut() { if (Build.VERSION.SDK_INT >= 29) runCatching { pen?.close() }; pen = null }

    private fun fail(e: Throwable) { Log.w("FG", "palco desligado", e); failed = true; want = 0; shut(); screen.visibility = View.GONE; plan(); invalidate() }

    /** A janela vai se redesenhar por conta própria, por exemplo depois de um novo arranjo: o palco vai junto. */
    override fun onDraw() { dirty = false; paint() }

    // ---- O compasso ----

    private val wake: () -> Unit = { beat() }
    private var dirty = false
    private var queued = false
    private var vsync = 0L

    /** Depois de tudo o que o quadro tinha para calcular, pinta. Se nada mudou, o compasso para. */
    private val finish = Runnable {
        queued = false
        if (dirty && pen != null) { dirty = false; paint(); beat() }
    }
    private val frame = Choreographer.FrameCallback { now -> vsync = now; main.postAtFrontOfQueue(finish) }

    private fun beat() { if (!queued && pen != null) { queued = true; Choreographer.getInstance().postFrameCallback(frame) } }

    /**
     * Algo mudou dentro da interface. No caminho comum isso acorda a janela inteira; com o palco ligado, basta pintar aqui,
     * e a janela de 4K nem fica sabendo.
     */
    override fun onDescendantInvalidated(child: View, target: View) {
        if (pen == null || child !== content) return super.onDescendantInvalidated(child, target)
        dirty = true
        beat()
    }

    private fun paint() {
        val p = pen ?: return
        if (Build.VERSION.SDK_INT < 29 || width == 0 || !alive) return
        val now = SystemClock.uptimeMillis(); val alone = now - changed > QUIET && !Fluid.busy(QUIET); changed = now
        // Uma mudança solta, como o cursor de texto que pisca ou o relógio que vira, não tira a imagem de repouso.
        if (fineOn && alone && finePen != null && !Pulse.busy) return sharpen()
        val was = fineOn; fineOn = false
        if (whole.value) { whole.value = false; Snapshot.sendApplyNotifications(); dirty = false }
        // A outra só sai depois que este quadro chegou à tela: ninguém vê um quadro antigo no meio.
        runCatching { p.paint(p.w / width.toFloat(), vsync, if (was) ({ main.post { if (!fineOn) lift(false) } }) else null) { c -> drawChild(c, content, drawingTime) } }.onFailure(::fail)
        soon()
    }

    override fun dispatchDraw(canvas: Canvas) {
        // Com o palco ligado, a janela comum fica vazia: tudo já foi pintado na outra superfície.
        if (pen != null) { drawChild(canvas, screen, drawingTime); live?.let { drawChild(canvas, it, drawingTime) }; fine?.let { drawChild(canvas, it, drawingTime) } } else super.dispatchDraw(canvas)
    }

    @RequiresApi(29)
    private class Pen(surface: android.view.Surface, val w: Int, val h: Int, clear: Boolean = false) {
        private val root = RenderNode("palco").apply { setPosition(0, 0, w, h) }
        private val renderer = HardwareRenderer().apply {
            setName("FG palco"); setContentRoot(root); setSurface(surface); isOpaque = !clear
            setLightSourceGeometry(w / 2f, 0f, 600f, 800f); setLightSourceAlpha(0.04f, 0.16f); start()
        }

        fun paint(scale: Float, vsync: Long, onScreen: (() -> Unit)? = null, draw: (Canvas) -> Unit) {
            val c = root.beginRecording(w, h)
            try { c.scale(scale, scale); draw(c) } finally { root.endRecording() }
            renderer.createRenderRequest().setVsyncTime(if (System.nanoTime() - vsync in 0..40_000_000L) vsync else System.nanoTime()).apply { if (onScreen != null) setFrameCommitCallback({ it.run() }, onScreen) }.syncAndDraw()
        }

        fun close() { renderer.stop(); renderer.setSurface(null); renderer.destroy(); root.discardDisplayList() }
    }

    companion object {
        private val main = Handler(Looper.getMainLooper())

        /** Uma foto pequena do que está na tela agora, para o vidro das janelas. */
        suspend fun shot(activity: Activity, w: Int = 768, h: Int = 432): Bitmap? = withTimeoutOrNull(260) {
            val out = CompletableDeferred<Bitmap?>()
            runCatching {
                val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val palco = activity.window.decorView.findViewWithTag<View>(TAG) as? Palco
                // Com o fundo em movimento, a interface é transparente: a foto dela precisa do fundo por baixo.
                val back = palco?.under?.takeIf { palco.live != null }
                val done = PixelCopy.OnPixelCopyFinishedListener { r -> out.complete(if (r != PixelCopy.SUCCESS) null else if (back == null) b else runCatching { Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { o ->
                    Canvas(o).run { back.soft { drawBitmap(it, null, android.graphics.Rect(0, 0, w, h), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)) }; drawBitmap(b, 0f, 0f, null) } } }.getOrDefault(b)) }
                if (palco != null && palco.width1 > 0) PixelCopy.request(palco.fine?.takeIf { palco.fineOn } ?: palco.screen, b, done, main) else PixelCopy.request(activity.window, b, done, main)
            }.onFailure { out.complete(null) }
            out.await()
        }

        /** A tela toda, na largura em que o launcher a desenha. É a captura do modo desktop: só o que é do launcher aparece nela. */
        suspend fun photo(activity: Activity): Bitmap? = withTimeoutOrNull(3_000) {
            val out = CompletableDeferred<Bitmap?>()
            runCatching {
                val m = activity.resources.displayMetrics; val palco = of(activity); val on = palco != null && palco.width1 > 0
                val w = if (on) palco!!.width1 else m.widthPixels
                val b = Bitmap.createBitmap(w, w * m.heightPixels / m.widthPixels, Bitmap.Config.ARGB_8888)
                val done = PixelCopy.OnPixelCopyFinishedListener { r -> out.complete(if (r == PixelCopy.SUCCESS) b else null) }
                if (on) PixelCopy.request(palco!!.fine?.takeIf { palco.fineOn } ?: palco.screen, b, done, main) else PixelCopy.request(activity.window, b, done, main)
            }.onFailure { out.complete(null) }
            out.await()
        }

        /** Verdadeiro enquanto a tela mostra a imagem de repouso: é a hora de usar a foto maior. */
        val whole = mutableStateOf(false)

        /** Quanto tempo sem mudança nenhuma vale como repouso. */
        private const val QUIET = 420L

        const val TAG = "palco"

        fun of(a: Activity): Palco? = a.window.decorView.findViewWithTag<View>(TAG) as? Palco
    }
}
