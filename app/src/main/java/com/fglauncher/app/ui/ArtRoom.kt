package com.fglauncher.app.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.graphics.PixelFormat
import android.hardware.HardwareBuffer
import android.media.Image
import android.media.ImageReader
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES30
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.util.Log
import com.fglauncher.app.core.k
import com.fglauncher.app.system.Fluid
import com.fglauncher.app.theme.Palette
import kotlinx.coroutines.CompletableDeferred
import java.nio.ByteBuffer
import java.nio.ByteOrder

data class Living(val id: String, val name: String, val note: String)

val livings = listOf(
    Living("fitas", k("Fitas"), k("Faixas de cor ondulando juntas")),
    Living("recortes", k("Recortes"), k("Papéis coloridos que giram devagar")),
    Living("brisa", k("Brisa"), k("Cores que se misturam como aquarela")),
    Living("crema", k("Crema"), k("Leite girando devagar no café")),
    Living("dunas", k("Dunas"), k("Areia em camadas, luz baixa")),
    Living("aurora", k("Aurora"), k("Cortinas de luz no escuro")),
    Living("lanternas", k("Lanternas"), k("Luzes fora de foco, à deriva")),
)

/** Tudo o que define a aparência de um fundo num instante: qual é, as tintas do tema e o véu de leitura. */
data class Look(val id: String, val dark: Boolean, val deep: Int, val base: Int, val inks: List<Int>, val veil: Float, val rtl: Boolean) {
    companion object {
        fun of(id: String, p: Palette, veil: Int, rtl: Boolean) = Look(id, p.dark, p.deep, p.base, p.inks, veil / 100f * if (p.dark) 1f else 0.8f, rtl)
    }
}

/**
 * O ateliê dos fundos. Desenha com a placa de vídeo, numa linha de trabalho própria e de baixa prioridade, em resolução
 * cheia. Cada quadro é feito em faixas: se a pessoa aperta uma tecla no meio, o quadro é largado e a navegação fica com a
 * placa só para ela.
 */
object ArtRoom {
    private const val STRIPS = 8
    private val thread = HandlerThread("FG arte", Process.THREAD_PRIORITY_BACKGROUND).apply { start() }
    private val hand = Handler(thread.looper)
    private val main = Handler(Looper.getMainLooper())
    private lateinit var app: Context

    private var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var context: EGLContext = EGL14.EGL_NO_CONTEXT
    private var config: EGLConfig? = null
    private var idle: EGLSurface = EGL14.EGL_NO_SURFACE
    private var broken = false
    private val programs = HashMap<String, Program?>()
    private val clock0 = SystemClock.uptimeMillis()

    /** Instante da animação. Começa num ponto bonito e só anda enquanto há quem olhe. */
    @Volatile private var time = 40f

    fun attach(c: Context) { app = c.applicationContext }

    // ---- Uma imagem parada ----

    /** Uma imagem do fundo, para miniaturas, para o vidro e para onde não há animação. */
    suspend fun still(look: Look, w: Int, h: Int, at: Float = time): Bitmap? {
        val out = CompletableDeferred<Bitmap?>()
        hand.post { out.complete(runCatching { paintStill(look, w, h, at) }.onFailure { Log.w("FG", "fundo parado", it) }.getOrNull()) }
        return out.await()
    }

    private fun paintStill(look: Look, w: Int, h: Int, at: Float): Bitmap? {
        if (!ready()) return null
        EGL14.eglMakeCurrent(display, idle, idle, context)
        val ids = IntArray(2)
        GLES30.glGenFramebuffers(1, ids, 0); GLES30.glGenTextures(1, ids, 1)
        try {
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, ids[1])
            GLES30.glTexStorage2D(GLES30.GL_TEXTURE_2D, 1, GLES30.GL_RGBA8, w, h)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, ids[0])
            GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, ids[1], 0)
            GLES30.glDisable(GLES30.GL_SCISSOR_TEST); GLES30.glDisable(GLES30.GL_BLEND)
            if (!paint(look, look, 1f, w, h, at)) return null
            val pixels = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder())
            GLES30.glReadPixels(0, 0, w, h, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, pixels)
            // A placa conta as linhas de baixo para cima.
            val row = ByteArray(w * 4); val flipped = ByteBuffer.allocateDirect(w * h * 4)
            for (y in h - 1 downTo 0) { pixels.position(y * w * 4); pixels.get(row); flipped.put(row) }
            flipped.rewind()
            return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { copyPixelsFromBuffer(flipped); setHasAlpha(false) }
        } finally {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
            GLES30.glDeleteFramebuffers(1, ids, 0); GLES30.glDeleteTextures(1, ids, 1)
        }
    }

    // ---- A animação ----

    /** Uma parede que se mexe. [onFrame] recebe, na linha principal, cada imagem pronta. */
    class Live(private val w: Int, private val h: Int, private val onFrame: (Bitmap) -> Unit) {
        private var reader: ImageReader? = null
        private var surface: EGLSurface = EGL14.EGL_NO_SURFACE
        private val kept = ArrayDeque<Pair<Image, Long>>()
        private var from: Look? = null
        private var to: Look? = null
        private var changed = 0L
        private var last = 0L
        private var pace = 0f
        private var cost = 20L
        @Volatile private var closed = false
        @Volatile private var awake = true
        @Volatile var moving = true
        private val loop = Runnable { turn() }

        /** Muda a aparência; a de antes derrete na nova. */
        fun show(look: Look) = hand.post { if (look != to) { from = to ?: look; to = look; changed = SystemClock.uptimeMillis(); wake() } }

        fun awake(on: Boolean) { awake = on; if (on) hand.post { last = 0; wake() } }

        fun close() { closed = true; hand.removeCallbacks(loop); hand.post { release() } }

        private fun wake() { hand.removeCallbacks(loop); hand.post(loop) }

        private fun open(): Boolean {
            if (surface != EGL14.EGL_NO_SURFACE) return true
            if (Build.VERSION.SDK_INT < 29 || !ready()) return false
            val r = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 4, HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE or HardwareBuffer.USAGE_GPU_COLOR_OUTPUT)
            surface = EGL14.eglCreateWindowSurface(display, config, r.surface, intArrayOf(EGL14.EGL_NONE), 0)
            if (surface == EGL14.EGL_NO_SURFACE) { r.close(); return false }
            reader = r
            return true
        }

        private fun turn() {
            if (closed || !awake) return
            val look = to ?: return
            val now = SystemClock.uptimeMillis()
            val melt = ((now - changed) / 420f).coerceIn(0f, 1f)
            // Enquanto a pessoa navega, a parede espera; só uma troca de tema passa na frente.
            if (melt >= 1f && from == look && (Fluid.busy() || !moving)) { pace = 0f; last = 0; if (moving) hand.postDelayed(loop, 140); return }
            val done = runCatching { frame(look, melt) }.onFailure { Log.w("FG", "fundo vivo", it) }.getOrDefault(false)
            if (melt >= 1f) from = look
            val spent = SystemClock.uptimeMillis() - now
            if (done) cost = (cost * 3 + spent) / 4
            if (surface == EGL14.EGL_NO_SURFACE) return
            // No máximo vinte por segundo e nunca mais que um terço do tempo da placa: o movimento é lento, não se percebe.
            hand.postDelayed(loop, if (melt < 1f) 4 else (maxOf(50L, cost * 3) - spent).coerceAtLeast(12))
        }

        private fun frame(look: Look, melt: Float): Boolean {
            if (!open()) {
                val b = paintStill(look, w, h, time) ?: return false
                from = look; main.post { if (!closed) onFrame(b) }
                return true
            }
            val r = reader ?: return false
            val now = SystemClock.uptimeMillis()
            // Imagens antigas só voltam para a fila depois que a tela teve tempo de largá-las.
            while (kept.size > 1 && now - kept.first().second > 90) kept.removeFirst().first.close()
            if (kept.size > 2) return false
            if (moving && last != 0L) { pace = (pace + (now - last) / 1400f).coerceAtMost(1f); time += (now - last).coerceAtMost(200) / 1000f * pace }
            last = now
            EGL14.eglMakeCurrent(display, surface, surface, context)
            GLES30.glEnable(GLES30.GL_SCISSOR_TEST)
            for (s in 0 until STRIPS) {
                val y0 = h * s / STRIPS; val y1 = h * (s + 1) / STRIPS
                GLES30.glScissor(0, y0, w, y1 - y0)
                if (!paint(from ?: look, look, melt, w, h, time)) return false
                GLES30.glFinish()
                if (melt >= 1f && kept.isNotEmpty() && Fluid.busy(120)) return false
            }
            GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
            EGL14.eglSwapBuffers(display, surface)
            val image = r.acquireLatestImage() ?: return false
            val buffer = if (Build.VERSION.SDK_INT >= 28) image.hardwareBuffer else null
            val b = if (buffer != null && Build.VERSION.SDK_INT >= 29) Bitmap.wrapHardwareBuffer(buffer, ColorSpace.get(ColorSpace.Named.SRGB)) else null
            buffer?.close()
            if (b == null) { image.close(); return false }
            kept.addLast(image to now)
            main.post { if (!closed) onFrame(b) }
            return true
        }

        private fun release() {
            if (surface != EGL14.EGL_NO_SURFACE) { EGL14.eglMakeCurrent(display, idle, idle, context); EGL14.eglDestroySurface(display, surface); surface = EGL14.EGL_NO_SURFACE }
            // A tela ainda pode estar mostrando a última: ela é devolvida um pouco depois.
            val images = kept.toList(); val r = reader
            kept.clear(); reader = null
            hand.postDelayed({ images.forEach { runCatching { it.first.close() } }; r?.close() }, 600)
        }
    }

    // ---- A placa de vídeo ----

    private class Program(val id: Int) { val at = HashMap<String, Int>(); fun spot(n: String) = at.getOrPut(n) { GLES30.glGetUniformLocation(id, n) } }

    private fun ready(): Boolean {
        if (context != EGL14.EGL_NO_CONTEXT) return true
        if (broken) return false
        broken = true
        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val v = IntArray(2)
        if (!EGL14.eglInitialize(display, v, 0, v, 1)) return false
        val want = intArrayOf(EGL14.EGL_RENDERABLE_TYPE, 0x40, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT or EGL14.EGL_PBUFFER_BIT, EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8, EGL14.EGL_NONE)
        val found = arrayOfNulls<EGLConfig>(1); val n = IntArray(1)
        if (!EGL14.eglChooseConfig(display, want, 0, found, 0, 1, n, 0) || n[0] == 0) return false
        config = found[0]
        val low = "EGL_IMG_context_priority" in EGL14.eglQueryString(display, EGL14.EGL_EXTENSIONS).orEmpty()
        fun make(vararg extra: Int) = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3) + extra + EGL14.EGL_NONE, 0)
        var c = if (low) make(0x3100, 0x3103) else make()
        if (c == EGL14.EGL_NO_CONTEXT) c = make()
        if (c == null || c == EGL14.EGL_NO_CONTEXT) return false
        context = c
        idle = EGL14.eglCreatePbufferSurface(display, config, intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0)
        EGL14.eglMakeCurrent(display, idle, idle, context)
        // Um triângulo só, maior que a tela, cobre tudo.
        val b = IntArray(1); GLES30.glGenBuffers(1, b, 0); GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, b[0])
        val f = ByteBuffer.allocateDirect(24).order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(floatArrayOf(-1f, -1f, 3f, -1f, -1f, 3f)); rewind() }
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, 24, f, GLES30.GL_STATIC_DRAW)
        GLES30.glEnableVertexAttribArray(0); GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 0, 0)
        Log.i("FG", "ateliê pronto em ${SystemClock.uptimeMillis() - clock0} ms: ${GLES30.glGetString(GLES30.GL_RENDERER)}")
        broken = false
        return true
    }

    private fun program(id: String): Program? = programs.getOrPut(id) {
        val art = if (livings.any { it.id == id }) id else livings.first().id
        fun read(n: String) = app.assets.open("arte/$n.glsl").bufferedReader().use { it.readText() }
        fun shader(kind: Int, text: String): Int { val s = GLES30.glCreateShader(kind); GLES30.glShaderSource(s, text); GLES30.glCompileShader(s); return s }
        val p = GLES30.glCreateProgram()
        GLES30.glAttachShader(p, shader(GLES30.GL_VERTEX_SHADER, "#version 300 es\nlayout(location=0) in vec2 p;\nvoid main(){gl_Position=vec4(p,0.0,1.0);}"))
        GLES30.glAttachShader(p, shader(GLES30.GL_FRAGMENT_SHADER, read("base") + read(art)))
        GLES30.glLinkProgram(p)
        val ok = IntArray(1); GLES30.glGetProgramiv(p, GLES30.GL_LINK_STATUS, ok, 0)
        if (ok[0] == 0) { Log.w("FG", "fundo $art: ${GLES30.glGetProgramInfoLog(p)}"); null } else Program(p)
    }

    /** Pinta [a] e, por cima, [b] na proporção [mix]. Se os dois são o mesmo desenho, mistura só as cores. */
    private fun paint(a: Look, b: Look, mix: Float, w: Int, h: Int, at: Float): Boolean {
        val k = mix * mix * (3 - 2 * mix)
        if (a.id == b.id || k >= 1f) return one(b, a, k, w, h, at)
        GLES30.glDisable(GLES30.GL_BLEND)
        if (!one(a, a, 1f, w, h, at)) return one(b, b, 1f, w, h, at)
        GLES30.glEnable(GLES30.GL_BLEND); GLES30.glBlendColor(0f, 0f, 0f, k); GLES30.glBlendFunc(GLES30.GL_CONSTANT_ALPHA, GLES30.GL_ONE_MINUS_CONSTANT_ALPHA)
        val ok = one(b, b, 1f, w, h, at)
        GLES30.glDisable(GLES30.GL_BLEND)
        return ok
    }

    private fun one(l: Look, before: Look, k: Float, w: Int, h: Int, at: Float): Boolean {
        val p = program(l.id) ?: return false
        GLES30.glUseProgram(p.id); GLES30.glViewport(0, 0, w, h)
        fun mix(x: Float, y: Float) = x + (y - x) * k
        fun color(n: String, x: Int, y: Int) = GLES30.glUniform3f(p.spot(n), mix((x shr 16 and 255) / 255f, (y shr 16 and 255) / 255f), mix((x shr 8 and 255) / 255f, (y shr 8 and 255) / 255f), mix((x and 255) / 255f, (y and 255) / 255f))
        GLES30.glUniform2f(p.spot("size"), w.toFloat(), h.toFloat())
        GLES30.glUniform1f(p.spot("time"), at)
        color("deep", before.deep, l.deep); color("base", before.base, l.base)
        listOf("hueA", "hueB", "hueC", "hueD").forEachIndexed { i, n -> color(n, before.inks[i], l.inks[i]) }
        GLES30.glUniform1f(p.spot("dark"), mix(if (before.dark) 1f else 0f, if (l.dark) 1f else 0f))
        GLES30.glUniform1f(p.spot("veil"), mix(before.veil, l.veil))
        GLES30.glUniform1f(p.spot("side"), if (l.rtl) 1f else 0f)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
        return GLES30.glGetError() == GLES30.GL_NO_ERROR
    }

    /**
     * A força da placa de vídeo, em milhões de pixels por milissegundo: quanto ela pinta de imagem misturada. Serve para
     * escolher a nitidez da interface.
     */
    suspend fun strength(): Float? {
        val out = CompletableDeferred<Float?>()
        hand.post {
            out.complete(runCatching {
                if (!ready()) return@runCatching null
                EGL14.eglMakeCurrent(display, idle, idle, context)
                val w = 1920; val h = 1080; val ids = IntArray(4)
                GLES30.glGenFramebuffers(1, ids, 0); GLES30.glGenTextures(2, ids, 1)
                for (i in 1..2) { GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, ids[i]); GLES30.glTexStorage2D(GLES30.GL_TEXTURE_2D, 1, GLES30.GL_RGBA8, w, h); GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR) }
                fun make(kind: Int, t: String): Int { val s = GLES30.glCreateShader(kind); GLES30.glShaderSource(s, t); GLES30.glCompileShader(s); return s }
                val p = GLES30.glCreateProgram()
                GLES30.glAttachShader(p, make(GLES30.GL_VERTEX_SHADER, "#version 300 es\nlayout(location=0) in vec2 p;out vec2 u;\nvoid main(){u=p*0.5+0.5;gl_Position=vec4(p,0.0,1.0);}"))
                GLES30.glAttachShader(p, make(GLES30.GL_FRAGMENT_SHADER, "#version 300 es\nprecision mediump float;uniform sampler2D s;in vec2 u;out vec4 c;void main(){c=texture(s,u)*0.9;}"))
                GLES30.glLinkProgram(p); GLES30.glUseProgram(p); GLES30.glViewport(0, 0, w, h)
                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, ids[0]); GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, ids[1], 0)
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, ids[2])
                GLES30.glEnable(GLES30.GL_BLEND); GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
                GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3); GLES30.glFinish()
                var best = Float.MAX_VALUE
                repeat(3) { val t = System.nanoTime(); repeat(6) { GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3) }; GLES30.glFinish(); best = minOf(best, (System.nanoTime() - t) / 1e6f) }
                GLES30.glDisable(GLES30.GL_BLEND); GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
                GLES30.glDeleteProgram(p); GLES30.glDeleteFramebuffers(1, ids, 0); GLES30.glDeleteTextures(2, ids, 1)
                (w * h * 6 / 1e6f / best).also { Log.i("FG", "placa de vídeo: %.2f milhões de pixels por ms".format(it)) }
            }.getOrNull())
        }
        return out.await()
    }
}
