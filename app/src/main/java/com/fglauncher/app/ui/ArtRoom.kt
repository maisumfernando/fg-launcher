package com.fglauncher.app.ui

import android.content.Context
import android.graphics.Bitmap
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
import com.fglauncher.app.core.Sky
import com.fglauncher.app.core.k
import com.fglauncher.app.system.Fluid
import com.fglauncher.app.theme.Palette
import kotlinx.coroutines.CompletableDeferred
import java.nio.ByteBuffer
import java.nio.ByteOrder

data class Living(val id: String, val name: String, val note: String)

val livings = listOf(
    Living("brisa", k("Brisa"), k("Um degradê limpo, com luz de um lado")),
    Living("crema", k("Crema"), k("Leite se abrindo no café")),
    Living("fumaca", k("Fumaça"), k("Véus que se dobram no escuro")),
    Living("dunas", k("Dunas"), k("Areia em camadas, luz baixa")),
    Living("aurora", k("Aurora"), k("Cortinas de luz no escuro")),
    Living("lanternas", k("Lanternas"), k("Luzes fora de foco")),
)

/** O papel de parede do tempo, que não é um fundo do tema: as cores são as do céu. Ver [SkyWall]. */
val skyLiving = Living(Sky.ID, k("Céu da sua cidade"), k("Sol, chuva ou tempestade, como está lá fora"))

/** Tudo o que define a aparência de um fundo num instante: qual é, os tons do tema e o véu de leitura. */
data class Look(val id: String, val dark: Boolean, val deep: Int, val base: Int, val swirl: Int, val accent: Int, val veil: Float, val rtl: Boolean) {
    companion object {
        fun of(id: String, p: Palette, veil: Int, rtl: Boolean) = Look(id, p.dark, p.deep, p.base, p.swirl, p.accent, veil / 100f * if (p.dark) 1f else 0.8f, rtl)
        /** O céu da cidade tem as cores dele, e não as do tema, e a letra por cima é sempre clara. As peças que se movem recebem o véu depois. */
        fun of(sky: Sky, part: Sky.Part, veil: Int, rtl: Boolean) = sky.paint.let { p -> Look(sky.id(part), true, p.deep, p.top, p.low, p.glow, if (part.ordinal >= Sky.Part.HEAVEN.ordinal) 0f else veil / 100f, rtl) }
    }
}

/**
 * O ateliê dos fundos. Pinta cada fundo uma vez só, com a placa de vídeo, numa linha de trabalho própria e de baixa
 * prioridade, e guarda o resultado: dali em diante é uma imagem parada, que não custa nada à TV. A pintura é feita em faixas
 * finas e espera a pessoa parar de navegar.
 */
object ArtRoom {
    private const val STRIPS = 40
    /** Uma faixa que leva mais do que isto, em milissegundos, já atrasa a interface. */
    private const val SLOW = 45L
    /** O instante do desenho em que cada fundo fica mais bonito. */
    private const val MOMENT = 40f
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

    fun attach(c: Context) { app = c.applicationContext }

    /** O fundo pronto, da memória da TV ou pintado agora. */
    suspend fun still(look: Look, w: Int, h: Int, solid: Boolean = false): Bitmap? {
        val out = CompletableDeferred<Bitmap?>()
        hand.post { out.complete(runCatching { kept(look, w, h, solid) ?: paintStill(look, w, h, MOMENT)?.also { keep(look, w, h, it) }?.let { if (solid) firm(it) else it } }.onFailure { Log.w("FG", "fundo", it) }.getOrNull()); rest() }
        return out.await()
    }

    /**
     * A imagem só na memória da placa de vídeo. Uma imagem comum ocupa o dobro: ela mesma e a cópia que a placa faz para mostrá-la. São oito megabytes
     * numa tela Full HD, parados ali enquanto a TV estivesse ligada.
     */
    fun firm(b: Bitmap): Bitmap = runCatching { b.copy(Bitmap.Config.HARDWARE, false) }.getOrNull()?.also { b.recycle() } ?: b

    /** Sem trabalho por alguns segundos, o ateliê fecha: aberto, ele prende memória da placa de vídeo à toa. */
    private fun rest() { hand.removeCallbacks(close); hand.postDelayed(close, 8_000) }
    private val close = Runnable {
        if (context == EGL14.EGL_NO_CONTEXT) return@Runnable
        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        if (idle != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, idle)
        EGL14.eglDestroyContext(display, context); EGL14.eglReleaseThread()
        idle = EGL14.EGL_NO_SURFACE; context = EGL14.EGL_NO_CONTEXT; programs.clear()
    }

    /** A pasta de antes pode guardar um fundo cortado: a TV desligada no meio da gravação deixava a imagem pela metade, e ela voltava assim para sempre. */
    private val folder by lazy { java.io.File(app.cacheDir, "fundos").deleteRecursively(); java.io.File(app.cacheDir, "fundos2").apply { mkdirs() } }
    private fun file(look: Look, w: Int, h: Int) = java.io.File(folder.apply { mkdirs() }, "${look.id}-${Integer.toHexString(look.hashCode())}-$w-$h.png")

    private fun kept(look: Look, w: Int, h: Int, solid: Boolean): Bitmap? = file(look, w, h).takeIf { it.exists() }?.let { f ->
        fun read(c: Bitmap.Config) = runCatching { android.graphics.BitmapFactory.decodeFile(f.path, android.graphics.BitmapFactory.Options().apply { inPreferredConfig = c }) }.getOrNull()
        ((if (solid) read(Bitmap.Config.HARDWARE) else null) ?: read(Bitmap.Config.ARGB_8888))?.also { it.setHasAlpha(false); f.setLastModified(System.currentTimeMillis()) }
    }

    private fun keep(look: Look, w: Int, h: Int, b: Bitmap) {
        val f = file(look, w, h)
        // Sem perdas: o grão que desfaz as faixas do degradê não sobreviveria a uma compressão comum.
        val half = java.io.File(f.path + ".parte")
        // Só ganha o nome certo depois de inteira.
        if (!half.outputStream().use { o -> b.compress(Bitmap.CompressFormat.PNG, 100, o).also { o.fd.sync() } } || !half.renameTo(f)) half.delete()
        var room = 60L shl 20
        f.parentFile?.listFiles().orEmpty().sortedByDescending { it.lastModified() }.forEach { x -> room -= x.length(); if (room < 0) x.delete() }
    }

    private fun paintStill(look: Look, w: Int, h: Int, at: Float): Bitmap? {
        // Ao abrir o launcher, o primeiro quadro da interface vem antes de qualquer pintura.
        giveWay(0, 4_000, 4_000)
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
            // Uma faixa de cada vez, com pausas: a interface nunca espera pela pintura.
            GLES30.glEnable(GLES30.GL_SCISSOR_TEST)
            val strips = if (h < 500) 4 else STRIPS; val tall = h / strips + 1
            // Cada faixa é lida assim que fica pronta: há placas que perdem o começo da pintura quando ela demora, e o fundo saía cortado.
            val picture = ByteBuffer.allocateDirect(w * h * 4); val row = ByteArray(w * 4); val strip = ByteBuffer.allocateDirect(w * 4 * tall).order(ByteOrder.nativeOrder())
            // A primeira faixa é fininha: numa placa fraca, só preparar o desenho já demora.
            var y0 = 0; var step = maxOf(tall / 8, 3); var patience = 14_000L; val clock = SystemClock.uptimeMillis()
            while (y0 < h) {
                val y1 = minOf(h, y0 + step); var tries = 0; val began = SystemClock.uptimeMillis()
                GLES30.glScissor(0, y0, w, y1 - y0); GLES30.glClearColor(0f, 0f, 0f, 0f)
                while (true) {
                    GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT); if (!one(look, w, h, at)) return null
                    strip.rewind(); GLES30.glReadPixels(0, y0, w, y1 - y0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, strip)
                    // O desenho é todo opaco: um ponto transparente é uma faixa que a placa não pintou.
                    if ((0 until (y1 - y0)).all { y -> (0..4).all { x -> strip.get((y * w + x * (w - 1) / 4) * 4 + 3) == (-1).toByte() } }) break
                    if (++tries > 6) { Log.w("FG", "fundo ${look.id}: a placa não pintou a faixa em $y0"); return null }
                    Thread.sleep(40L * tries)
                }
                val spent = SystemClock.uptimeMillis() - began
                // A placa conta as linhas de baixo para cima.
                for (y in y0 until y1) { strip.position((y - y0) * w * 4); strip.get(row); picture.position((h - 1 - y) * w * 4); picture.put(row) }
                y0 = y1
                var waited = 0
                while (Fluid.busy(260) && waited < 40) { Thread.sleep(50); waited++ }
                if (tries == 0 && spent > SLOW) { patience -= giveWay(spent, patience); step = maxOf(step / 2, 3) } else { Thread.sleep(3); if (spent < SLOW / 4) step = minOf(step * 2, tall) }
            }
            Log.i("FG", "fundo ${look.id} pintado em ${SystemClock.uptimeMillis() - clock} ms; esperou ${14_000L - patience} pela interface")
            GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
            picture.rewind()
            return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { copyPixelsFromBuffer(picture); setHasAlpha(false) }
        } finally {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
            GLES30.glDeleteFramebuffers(1, ids, 0); GLES30.glDeleteTextures(1, ids, 1)
        }
    }

    /**
     * Numa placa fraca, uma faixa demorada prende a interface, que divide a placa com a pintura: com um desenho pesado, a tela inicial levava segundos para
     * responder ao abrir. Aqui a pintura para até a linha principal dar sinal de vida, e ainda descansa um pouco. Devolve quanto esperou.
     */
    private fun giveWay(spent: Long, patience: Long, atMost: Long = 1_500): Long {
        val began = SystemClock.uptimeMillis()
        if (patience > 0) { val free = java.util.concurrent.CountDownLatch(1); main.post { free.countDown() }; runCatching { free.await(minOf(patience, atMost), java.util.concurrent.TimeUnit.MILLISECONDS) } }
        Thread.sleep((spent / 2).coerceIn(3, 120)); return SystemClock.uptimeMillis() - began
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

    private fun program(id: String): Program? = (if (Sky.read(id) != null) Sky.ID else if (livings.any { it.id == id }) id else livings.first().id).let { art -> programs.getOrPut(art) {
        fun read(n: String) = app.assets.open("arte/$n.glsl").bufferedReader().use { it.readText() }
        fun shader(kind: Int, text: String): Int { val s = GLES30.glCreateShader(kind); GLES30.glShaderSource(s, text); GLES30.glCompileShader(s); return s }
        val p = GLES30.glCreateProgram()
        GLES30.glAttachShader(p, shader(GLES30.GL_VERTEX_SHADER, "#version 300 es\nlayout(location=0) in vec2 p;\nvoid main(){gl_Position=vec4(p,0.0,1.0);}"))
        GLES30.glAttachShader(p, shader(GLES30.GL_FRAGMENT_SHADER, read("base") + read(art)))
        GLES30.glLinkProgram(p)
        val ok = IntArray(1); GLES30.glGetProgramiv(p, GLES30.GL_LINK_STATUS, ok, 0)
        if (ok[0] == 0) { Log.w("FG", "fundo $art: ${GLES30.glGetProgramInfoLog(p)}"); null } else Program(p)
    } }

    private fun one(l: Look, w: Int, h: Int, at: Float): Boolean {
        val p = program(l.id) ?: return false
        GLES30.glUseProgram(p.id); GLES30.glViewport(0, 0, w, h)
        fun color(n: String, v: Int) = GLES30.glUniform3f(p.spot(n), (v shr 16 and 255) / 255f, (v shr 8 and 255) / 255f, (v and 255) / 255f)
        GLES30.glUniform2f(p.spot("size"), w.toFloat(), h.toFloat())
        GLES30.glUniform1f(p.spot("time"), at)
        color("deep", l.deep); color("base", l.base); color("swirl", l.swirl); color("accent", l.accent)
        GLES30.glUniform1f(p.spot("dark"), if (l.dark) 1f else 0f)
        GLES30.glUniform1f(p.spot("veil"), l.veil)
        GLES30.glUniform1f(p.spot("side"), if (l.rtl) 1f else 0f)
        Sky.read(l.id)?.let { (sky, part) ->
            val s = sky.paint; val still = part == Sky.Part.STILL; val piece = when (part) { Sky.Part.STILL, Sky.Part.BARE -> 0f; Sky.Part.HEAVEN -> 1f; Sky.Part.CLOUDS -> 2f; Sky.Part.DROPS -> 3f }
            GLES30.glUniform4f(p.spot("air"), s.cloud, s.fog, s.stars, if (sky.light == Sky.Light.NIGHT) 1f else 0f); GLES30.glUniform2f(p.spot("star"), s.x, s.y)
            GLES30.glUniform4f(p.spot("fall"), if (still) s.rain else 0f, if (still || part == Sky.Part.DROPS) s.snow else 0f, if (still) s.bolt else 0f, piece)
        }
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
            }.getOrNull()); rest()
        }
        return out.await()
    }
}
