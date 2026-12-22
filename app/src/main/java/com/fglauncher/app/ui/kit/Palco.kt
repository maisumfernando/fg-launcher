package com.fglauncher.app.ui.kit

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
import android.util.Log
import android.view.Choreographer
import android.view.PixelCopy
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import androidx.annotation.RequiresApi
import androidx.compose.ui.platform.ComposeView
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
class Palco(context: Context) : FrameLayout(context), SurfaceHolder.Callback2, ViewTreeObserver.OnDrawListener {
    val content = ComposeView(context)
    private val screen = SurfaceView(context)
    private var pen: Pen? = null
    private var alive = false
    private var want = 0
    private var failed = false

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
        want = w
        if (w == 0) { shut(); screen.visibility = View.GONE }
        else {
            screen.holder.setFixedSize(w, w * resources.displayMetrics.heightPixels / full)
            screen.visibility = View.VISIBLE
        }
        invalidate()
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); viewTreeObserver.addOnDrawListener(this); Pulse.hear(wake) }
    override fun onDetachedFromWindow() { Pulse.forget(wake); viewTreeObserver.removeOnDrawListener(this); shut(); super.onDetachedFromWindow() }

    override fun surfaceCreated(h: SurfaceHolder) { alive = true }

    override fun surfaceChanged(h: SurfaceHolder, format: Int, w: Int, height: Int) {
        if (Build.VERSION.SDK_INT < 29 || want == 0 || w != want) return
        runCatching { shut(); pen = Pen(h.surface, w, height) }.onFailure(::fail)
        invalidate(); paint()
    }

    override fun surfaceDestroyed(h: SurfaceHolder) { alive = false; shut(); invalidate() }
    override fun surfaceRedrawNeeded(h: SurfaceHolder) = paint()

    private fun shut() { if (Build.VERSION.SDK_INT >= 29) runCatching { pen?.close() }; pen = null }

    private fun fail(e: Throwable) { Log.w("FG", "palco desligado", e); failed = true; want = 0; shut(); screen.visibility = View.GONE; invalidate() }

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
        runCatching { p.paint(p.w / width.toFloat(), vsync) { c -> drawChild(c, content, drawingTime) } }.onFailure(::fail)
    }

    override fun dispatchDraw(canvas: Canvas) {
        // Com o palco ligado, a janela comum fica vazia: tudo já foi pintado na outra superfície.
        if (pen != null) drawChild(canvas, screen, drawingTime) else super.dispatchDraw(canvas)
    }

    @RequiresApi(29)
    private class Pen(surface: android.view.Surface, val w: Int, val h: Int) {
        private val root = RenderNode("palco").apply { setPosition(0, 0, w, h) }
        private val renderer = HardwareRenderer().apply {
            setName("FG palco"); setContentRoot(root); setSurface(surface); isOpaque = true
            setLightSourceGeometry(w / 2f, 0f, 600f, 800f); setLightSourceAlpha(0.04f, 0.16f); start()
        }

        fun paint(scale: Float, vsync: Long, draw: (Canvas) -> Unit) {
            val c = root.beginRecording(w, h)
            try { c.scale(scale, scale); draw(c) } finally { root.endRecording() }
            renderer.createRenderRequest().setVsyncTime(if (System.nanoTime() - vsync in 0..40_000_000L) vsync else System.nanoTime()).syncAndDraw()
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
                val done = PixelCopy.OnPixelCopyFinishedListener { r -> out.complete(if (r == PixelCopy.SUCCESS) b else null) }
                val palco = activity.window.decorView.findViewWithTag<View>(TAG) as? Palco
                if (palco != null && palco.width1 > 0) PixelCopy.request(palco.screen, b, done, main) else PixelCopy.request(activity.window, b, done, main)
            }.onFailure { out.complete(null) }
            out.await()
        }

        const val TAG = "palco"
    }
}
