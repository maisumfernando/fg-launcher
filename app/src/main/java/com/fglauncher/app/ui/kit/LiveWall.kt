package com.fglauncher.app.ui.kit

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.opengl.EGL14
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES30
import android.opengl.GLUtils
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.util.Log
import android.view.Choreographer
import android.view.SurfaceHolder
import android.view.SurfaceView
import com.fglauncher.app.system.Fluid
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI

/**
 * O fundo do tema em movimento. O desenho é o mesmo de sempre, pintado uma vez pelo ateliê; aqui ele só se dobra devagar, como tecido na água.
 * A placa de vídeo copia uma imagem pronta, numa superfície de 1280 por 720 que o circuito da TV amplia, trinta vezes por segundo: é menos trabalho
 * do que pintar a tela inicial uma única vez. Tudo roda numa linha própria, e a interface, que mora em outra superfície, nem é repintada.
 * Quando a pessoa navega, o movimento desacelera até parar e devolve a placa inteira para a navegação; parado, não gasta nada.
 */
@SuppressLint("ViewConstructor")
class LiveWall(context: Context, over: Boolean) : SurfaceView(context), SurfaceHolder.Callback2 {
    /** O primeiro quadro chegou à tela: a imagem parada, que estava no lugar, pode sair. */
    var onReady: (() -> Unit)? = null
    /** Quantos quadros por segundo a TV entregou de verdade, medidos uma vez a cada poucos segundos de movimento sem interrupção. */
    var onPace: ((Float) -> Unit)? = null

    @Volatile private var going = false
    @Volatile private var image: Bitmap? = null
    private var fresh = false
    private val hand = Handler(thread.looper)

    init { if (over) setZOrderOnTop(true); holder.setFormat(PixelFormat.OPAQUE); holder.setFixedSize(W, H); holder.addCallback(this) }

    fun show(b: Bitmap) { hand.post { image = b; fresh = true; kick() } }
    /** Anda ou para. Parado, o último quadro continua na tela. */
    fun run(on: Boolean) { if (going == on) return; going = on; hand.post { kick() } }

    override fun surfaceCreated(h: SurfaceHolder) = Unit
    override fun surfaceChanged(h: SurfaceHolder, format: Int, w: Int, height: Int) { hand.post { open(h); fresh = true; kick() } }
    /** De volta de um aplicativo, a janela só aparece depois de o fundo estar pintado: sem isto, ela piscava preta. */
    override fun surfaceRedrawNeeded(h: SurfaceHolder) { val done = java.util.concurrent.CountDownLatch(1); surfaceRedrawNeededAsync(h) { done.countDown() }; runCatching { done.await(400, java.util.concurrent.TimeUnit.MILLISECONDS) } }
    override fun surfaceRedrawNeededAsync(h: SurfaceHolder, finished: Runnable) { hand.post { if (out != EGL14.EGL_NO_SURFACE && image != null) paint(); finished.run() } }
    override fun surfaceDestroyed(h: SurfaceHolder) {
        // A superfície some quando esta chamada volta: é preciso esperar a linha de desenho largá-la.
        val done = java.util.concurrent.CountDownLatch(1); hand.post { shut(); done.countDown() }; runCatching { done.await(600, java.util.concurrent.TimeUnit.MILLISECONDS) }
    }

    // ---- Na linha de desenho ----

    private var display: EGLDisplay = EGL14.EGL_NO_DISPLAY; private var ctx: EGLContext = EGL14.EGL_NO_CONTEXT; private var out: EGLSurface = EGL14.EGL_NO_SURFACE
    private var program = 0; private var texture = 0; private var grid = 0; private var phases = -1
    private var time = 0.0; private var speed = 0f; private var last = 0L; private var drawn = 0L; private var queued = false; private var told = false
    private var count = 0; private var since = 0L

    private fun open(h: SurfaceHolder) {
        shut()
        runCatching {
            display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY); check(EGL14.eglInitialize(display, IntArray(2), 0, IntArray(2), 1))
            val conf = arrayOfNulls<android.opengl.EGLConfig>(1); val n = IntArray(1)
            check(EGL14.eglChooseConfig(display, intArrayOf(EGL14.EGL_RENDERABLE_TYPE, 0x40, EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_NONE), 0, conf, 0, 1, n, 0) && n[0] > 0)
            ctx = EGL14.eglCreateContext(display, conf[0], EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0)
            out = EGL14.eglCreateWindowSurface(display, conf[0], h.surface, intArrayOf(EGL14.EGL_NONE), 0)
            check(EGL14.eglMakeCurrent(display, out, out, ctx))
            program = GLES30.glCreateProgram()
            for ((kind, code) in listOf(GLES30.GL_VERTEX_SHADER to VERTEX, GLES30.GL_FRAGMENT_SHADER to FRAGMENT)) { val s = GLES30.glCreateShader(kind); GLES30.glShaderSource(s, code); GLES30.glCompileShader(s); GLES30.glAttachShader(program, s) }
            GLES30.glLinkProgram(program); val ok = IntArray(1); GLES30.glGetProgramiv(program, GLES30.GL_LINK_STATUS, ok, 0); check(ok[0] == 1) { GLES30.glGetProgramInfoLog(program) }
            phases = GLES30.glGetUniformLocation(program, "p")
            val ids = IntArray(1); GLES30.glGenTextures(1, ids, 0); texture = ids[0]; GLES30.glGenBuffers(1, ids, 0); grid = ids[0]
            val mesh = ByteBuffer.allocateDirect(COLS * ROWS * 6 * 8).order(ByteOrder.nativeOrder()).asFloatBuffer()
            for (y in 0 until ROWS) for (x in 0 until COLS) for ((a, b) in CORNERS) { mesh.put((x + a) / COLS.toFloat()); mesh.put((y + b) / ROWS.toFloat()) }
            mesh.rewind(); GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, grid); GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, COLS * ROWS * 6 * 8, mesh, GLES30.GL_STATIC_DRAW)
            GLES30.glUseProgram(program); GLES30.glEnableVertexAttribArray(0); GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 0, 0)
        }.onFailure { Log.w("FG", "sem fundo em movimento", it); shut(); post { onPace?.invoke(0f) } }
    }

    private fun shut() {
        if (display != EGL14.EGL_NO_DISPLAY) {
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            if (out != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, out)
            if (ctx != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, ctx)
        }
        out = EGL14.EGL_NO_SURFACE; ctx = EGL14.EGL_NO_CONTEXT; display = EGL14.EGL_NO_DISPLAY; told = false; count = 0
    }

    private fun kick() { if (!queued && out != EGL14.EGL_NO_SURFACE) { queued = true; Choreographer.getInstance().postFrameCallback(beat) } }

    private val beat = Choreographer.FrameCallback { now ->
        queued = false
        val move = going && !Fluid.busy(REST)
        // Trinta por segundo bastam para algo tão lento, e deixam metade dos quadros livres para a TV.
        if (!fresh && now - drawn < 28_000_000L) { again(move); return@FrameCallback }
        val dt = ((now - last) / 1e9f).coerceIn(0f, 0.1f); last = now
        // Acelera e desacelera em pouco mais de um segundo: nunca começa nem para de repente.
        speed = (speed + (if (move) dt else -dt) / 1.3f).coerceIn(0f, 1f)
        if (speed <= 0f && !fresh) { count = 0; if (move) again(true); return@FrameCallback }
        time += dt * speed * speed * (3 - 2 * speed)
        drawn = now
        if (paint()) {
            if (!told) { told = true; post { onReady?.invoke() } }
            if (speed < 1f) count = 0 else { if (count == 0) since = now; if (++count > SAMPLE) { val pace = (count - 1) * 1e9f / (now - since); count = 0; post { onPace?.invoke(pace) } } }
        }
        again(move)
    }
    private fun again(move: Boolean) { if (move || speed > 0f || fresh) kick() }

    private fun paint(): Boolean {
        val b = image ?: return false
        if (fresh) {
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texture)
            for ((k, v) in listOf(GLES30.GL_TEXTURE_MIN_FILTER to GLES30.GL_LINEAR, GLES30.GL_TEXTURE_MAG_FILTER to GLES30.GL_LINEAR, GLES30.GL_TEXTURE_WRAP_S to GLES30.GL_MIRRORED_REPEAT, GLES30.GL_TEXTURE_WRAP_T to GLES30.GL_MIRRORED_REPEAT)) GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, k, v)
            // Uma imagem que mora na placa de vídeo não pode ser lida pela linha comum.
            val plain = if (b.config == Bitmap.Config.HARDWARE) b.copy(Bitmap.Config.ARGB_8888, false) else b
            GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, plain, 0); if (plain !== b) plain.recycle(); fresh = false
        }
        GLES30.glViewport(0, 0, W, H)
        val turn = 2 * PI; val w = FloatArray(WAVES.size) { ((time * WAVES[it]) % 1.0 * turn).toFloat() }
        GLES30.glUniform1fv(phases, w.size, w, 0); GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, COLS * ROWS * 6)
        return EGL14.eglSwapBuffers(display, out)
    }

    companion object {
        private val thread by lazy { HandlerThread("FG fundo", Process.THREAD_PRIORITY_DISPLAY).apply { start() } }
        const val W = 1280; const val H = 720
        /** Abaixo disto, o olho nota: nesse caso o fundo volta a ficar parado. O alvo é 30. */
        const val SMOOTH = 26.5f
        private const val SAMPLE = 90
        private const val REST = 900L
        private const val COLS = 40; private const val ROWS = 24
        private val CORNERS = listOf(0 to 0, 1 to 0, 0 to 1, 1 to 0, 1 to 1, 0 to 1)
        /** Voltas por segundo de cada onda. Nenhuma é múltipla da outra: o desenho não se repete por muitas horas. */
        private val WAVES = doubleArrayOf(0.031, 0.0233, 0.0271, 0.0193, 0.0127)

        /** O deslocamento e a luz são contas feitas em mil cantos de uma malha, e não em cada ponto da tela. */
        private const val VERTEX = """#version 300 es
layout(location = 0) in vec2 a; uniform float p[5]; out vec2 uv; out float glow;
void main() {
  const float T = 6.2831853;
  vec2 d = vec2(sin(T * (a.y * 0.85) + p[0]) + 0.6 * sin(T * (a.x * 1.2 + a.y * 0.3) - p[1] + 1.7), cos(T * (a.x * 0.75) + p[2]) + 0.6 * sin(T * (a.y * 1.05 - a.x * 0.4) + p[3] + 0.6));
  uv = (vec2(a.x, 1.0 - a.y) - 0.5) * 0.95 + 0.5 + d * vec2(0.017, 0.026);
  glow = 1.0 + 0.09 * sin(T * (a.x * 0.6 - a.y * 0.35) - p[4]);
  gl_Position = vec4(a * 2.0 - 1.0, 0.0, 1.0);
}"""
        private const val FRAGMENT = """#version 300 es
precision mediump float; in highp vec2 uv; in float glow; uniform sampler2D t; out vec4 c;
void main() { c = vec4(texture(t, uv).rgb * glow, 1.0); }"""
    }
}
