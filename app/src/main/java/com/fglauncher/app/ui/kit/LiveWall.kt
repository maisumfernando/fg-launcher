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
import com.fglauncher.app.core.Sky
import com.fglauncher.app.core.Thunder
import com.fglauncher.app.system.Fluid
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI

/**
 * O fundo do tema em movimento. O desenho é o mesmo de sempre, pintado uma vez pelo ateliê; aqui ele se dobra, escorre e recebe uma luz que passa,
 * cada fundo do seu jeito: ver [Way]. A placa de vídeo copia uma imagem pronta, uma ou duas vezes, numa superfície de 1280 por 720 que o circuito da
 * TV amplia, trinta vezes por segundo: é menos trabalho do que pintar a tela inicial uma única vez. Tudo roda numa linha própria, e a interface, que
 * mora em outra superfície, nem é repintada. Enquanto a pessoa navega, ele só continua na TV que provou dar conta dos dois: ver [Truce]. Nas outras,
 * desacelera até parar, devolve a placa inteira para a navegação e retoma quando ela descansa.
 */
@SuppressLint("ViewConstructor")
class LiveWall(context: Context) : SurfaceView(context), SurfaceHolder.Callback2 {
    /** O primeiro quadro chegou à tela: a imagem parada, que estava no lugar, pode sair. */
    var onReady: (() -> Unit)? = null
    /** Quantos quadros por segundo a TV entregou de verdade, medidos uma vez a cada poucos segundos de movimento sem interrupção. */
    var onPace: ((Float) -> Unit)? = null
    /** Só na bancada: anda mesmo onde não dá conta, para se ver o desenho. */
    @Volatile var stubborn = false

    @Volatile private var going = false
    @Volatile private var image: Bitmap? = null
    private var way = Way.of(""); private var ink = 0; private var dark = true
    private var sky: SkySet? = null; private val more = IntArray(2)
    private var fresh = false
    private val hand = Handler(thread.looper)

    init { holder.setFormat(PixelFormat.OPAQUE); holder.setFixedSize(W, H); holder.addCallback(this) }

    /** [id] diz de que fundo é a imagem, e [accent] é a cor da luz que passa por ele. */
    fun show(b: Bitmap, id: String, accent: Int, night: Boolean) { hand.post { image = b; way = Way.of(id); ink = accent; dark = night; fresh = true; kick() } }
    /** O céu da cidade, no lugar de um fundo do tema: as peças dele se movem cada uma do seu jeito. Ver [SkySet]. */
    fun show(s: SkySet) { hand.post { image = s.heaven; sky = s; fresh = true; if (out != EGL14.EGL_NO_SURFACE) open(holder); kick() } }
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
    private var program = 0; private var texture = 0; private var grid = 0; private val at = HashMap<String, Int>()
    private var time = 0.0; private var speed = 0f; private var last = 0L; private var drawn = 0L; private var queued = false; private var told = false
    private var count = 0; private var since = 0L
    /** Os quadros vêm um atrás do outro? Quantos seguidos se arrastaram, desde quando, e até quando ele descansa por causa disso. */
    private var flowing = false; private var drag = 0; private var dragAt = 0L; private var still = 0L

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
            val air = sky
            for ((kind, code) in if (air == null) listOf(GLES30.GL_VERTEX_SHADER to VERTEX, GLES30.GL_FRAGMENT_SHADER to FRAGMENT) else listOf(GLES30.GL_VERTEX_SHADER to SKY_VERTEX, GLES30.GL_FRAGMENT_SHADER to air.fragment(SKY_FRAGMENT))) { val s = GLES30.glCreateShader(kind); GLES30.glShaderSource(s, code); GLES30.glCompileShader(s); GLES30.glAttachShader(program, s) }
            GLES30.glLinkProgram(program); val ok = IntArray(1); GLES30.glGetProgramiv(program, GLES30.GL_LINK_STATUS, ok, 0); check(ok[0] == 1) { GLES30.glGetProgramInfoLog(program) }
            for (n in if (air == null) listOf("p", "k", "f", "m", "ink", "dark") else listOf("t", "n", "d", "v", "s", "o", "r", "w", "b", "lit", "shut", "deep", "glow")) at[n] = GLES30.glGetUniformLocation(program, n)
            val ids = IntArray(1); GLES30.glGenTextures(1, ids, 0); texture = ids[0]; GLES30.glGenBuffers(1, ids, 0); grid = ids[0]; GLES30.glGenTextures(2, more, 0)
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
        out = EGL14.EGL_NO_SURFACE; ctx = EGL14.EGL_NO_CONTEXT; display = EGL14.EGL_NO_DISPLAY; told = false; count = 0; flowing = false; drag = 0
    }

    /** Parado porque a pessoa navega: volta a olhar daqui a pouco. Sem isto, quem navegasse por mais de um segundo o parava para sempre. */
    private val wake = Runnable { kick() }
    private fun nap() { flowing = false; drag = 0; hand.removeCallbacks(wake); if (going) hand.postDelayed(wake, 300) }
    private fun kick() { if (!queued && out != EGL14.EGL_NO_SURFACE) { queued = true; Choreographer.getInstance().postFrameCallback(beat) } }

    private val beat = Choreographer.FrameCallback { now ->
        queued = false
        val busy = Fluid.busy(REST); val move = going && now >= still && !(busy && Truce.pauses())
        // Trinta por segundo bastam para algo tão lento, e deixam metade dos quadros livres para a TV.
        if (!fresh && now - drawn < 28_000_000L) { again(move); return@FrameCallback }
        val gap = if (flowing) now - last else 0L; val dt = (gap / 1e9f).coerceIn(0.03f, 0.3f); last = now
        // Uma TV que se arrasta não pode esperar pela conta de costume: a interface inteira espera junto. Oito quadros assim, e ele para na hora.
        if (gap > DRAG) { if (drag++ == 0) dragAt = now - gap } else drag = 0
        if (drag >= 8 && !stubborn) {
            val pace = drag * 1e9f / (now - dragAt); drag = 0; count = 0; speed = 0f; still = now + 20_000_000_000L; Log.i("FG", "fundo em movimento descansa: %.1f quadros por segundo".format(java.util.Locale.ROOT, pace))
            post { onPace?.invoke(pace) }; nap(); return@FrameCallback
        }
        flowing = true
        // Acelera e desacelera em pouco mais de um segundo: nunca começa nem para de repente.
        speed = (speed + (if (move) dt else -dt) / 1.3f).coerceIn(0f, 1f)
        if (speed <= 0f && !fresh) { count = 0; if (move) again(true) else nap(); return@FrameCallback }
        time += dt * speed * speed * (3 - 2 * speed)
        drawn = now
        if (paint()) {
            if (!told) { told = true; post { onReady?.invoke() } }
            // O ritmo dele se mede com a tela em descanso: durante a navegação, a vez é dela.
            if (speed < 1f || busy) count = 0 else { if (count == 0) since = now; if (++count > SAMPLE || now - since > 4_000_000_000L && count > 12) { val pace = (count - 1) * 1e9f / (now - since); count = 0; post { onPace?.invoke(pace) } } }
        }
        again(move)
    }
    private fun again(move: Boolean) { if (move || speed > 0f || fresh) kick() else nap() }

    private fun paint(): Boolean {
        sky?.let { return paint(it) }
        val b = image ?: return false
        if (fresh) {
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texture)
            for ((k, v) in listOf(GLES30.GL_TEXTURE_MIN_FILTER to GLES30.GL_LINEAR, GLES30.GL_TEXTURE_MAG_FILTER to GLES30.GL_LINEAR, GLES30.GL_TEXTURE_WRAP_S to GLES30.GL_MIRRORED_REPEAT, GLES30.GL_TEXTURE_WRAP_T to GLES30.GL_MIRRORED_REPEAT)) GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, k, v)
            // Uma imagem que mora na placa de vídeo não pode ser lida pela linha comum.
            val plain = if (b.config == Bitmap.Config.HARDWARE) b.copy(Bitmap.Config.ARGB_8888, false) else b
            GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, plain, 0); if (plain !== b) plain.recycle(); fresh = false
        }
        GLES30.glViewport(0, 0, W, H)
        val turn = 2 * PI; val w = FloatArray(WAVES.size) { ((time * WAVES[it]) % 1.0 * turn).toFloat() }; val y = way
        // Duas cópias do desenho escorrem com meia volta de diferença, e uma some enquanto a outra recomeça: o caminho não tem fim nem emenda.
        val a = if (y.cycle > 0) (time / y.cycle % 1.0).toFloat() else 0.5f; val b2 = (a + 0.5f) % 1f
        GLES30.glUniform1fv(at.getValue("p"), w.size, w, 0); GLES30.glUniform4f(at.getValue("k"), y.swayX, y.swayY, y.band, y.light); GLES30.glUniform4f(at.getValue("f"), y.flowX, y.flowY, y.spin, y.roam)
        GLES30.glUniform3f(at.getValue("m"), a - 0.5f, b2 - 0.5f, if (y.cycle > 0) kotlin.math.abs(2 * a - 1) else 0f)
        GLES30.glUniform3f(at.getValue("ink"), (ink shr 16 and 255) / 255f, (ink shr 8 and 255) / 255f, (ink and 255) / 255f); GLES30.glUniform1f(at.getValue("dark"), if (dark) 1f else 0f)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, COLS * ROWS * 6)
        return EGL14.eglSwapBuffers(display, out)
    }

    private fun load(slot: Int, id: Int, b: Bitmap, wrap: Int) {
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + slot); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, id)
        for ((k, v) in listOf(GLES30.GL_TEXTURE_MIN_FILTER to GLES30.GL_LINEAR, GLES30.GL_TEXTURE_MAG_FILTER to GLES30.GL_LINEAR, GLES30.GL_TEXTURE_WRAP_S to wrap, GLES30.GL_TEXTURE_WRAP_T to wrap)) GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, k, v)
        val plain = if (b.config == Bitmap.Config.HARDWARE) b.copy(Bitmap.Config.ARGB_8888, false) else b
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, plain, 0); if (plain !== b) plain.recycle()
    }

    /** Um quadro do céu: as nuvens andam sobre ele, a chuva ou a neve cai em duas distâncias, o raio cruza, e o véu de leitura vem por cima de tudo. */
    private fun paint(s: SkySet): Boolean {
        if (fresh) {
            load(0, texture, s.heaven, GLES30.GL_CLAMP_TO_EDGE); load(1, more[0], s.clouds, GLES30.GL_REPEAT); s.drops?.let { load(2, more[1], it, GLES30.GL_REPEAT) }
            GLES30.glUniform1i(at.getValue("t"), 0); GLES30.glUniform1i(at.getValue("n"), 1); GLES30.glUniform1i(at.getValue("d"), 2); fresh = false
        }
        GLES30.glViewport(0, 0, W, H)
        fun turn(speed: Double) = ((time * speed) % 1.0).toFloat()
        fun wave(k: Double) = kotlin.math.sin((time * k % 1.0) * 2 * PI).toFloat()
        fun color(n: String, v: FloatArray) = GLES30.glUniform3f(at.getValue(n), v[0], v[1], v[2])
        val p = s.paint; val x = if (s.rtl) 1f - p.x else p.x
        GLES30.glUniform4f(at.getValue("v"), s.veil, if (s.rtl) 1f else 0f, turn(0.13), turn(0.047)); GLES30.glUniform4f(at.getValue("s"), x, p.y, if (p.cloud < 0.6f && p.fog < 0.5f) 1f else 0f, p.stars)
        GLES30.glUniform3f(at.getValue("o"), turn(if (p.bolt > 0) 1 / 120.0 else if (p.rain > 0) 1 / 180.0 else 1 / 260.0), 0f, 1f - 0.7f * p.fog)
        if (p.snow > 0) GLES30.glUniform4f(at.getValue("r"), 0.016f * wave(0.11), -turn(0.085), 0.022f * wave(0.083) + 0.37f, 0.37f - turn(0.115))
        else GLES30.glUniform4f(at.getValue("r"), 0f, -turn(2.1), 0.37f, 0.37f - turn(2.7))
        val z = if (p.bolt > 0) Thunder.at(time) else null
        GLES30.glUniform4f(at.getValue("w"), p.rain, p.snow, (z?.sky ?: 0f) * p.bolt, (z?.line ?: 0f) * p.bolt); GLES30.glUniform3f(at.getValue("b"), z?.x ?: 0f, if (z?.second == false) 1f else 0f, if (z?.second == true) 1f else 0f)
        color("lit", s.lit); color("shut", s.shut); color("deep", s.deep); color("glow", s.glow)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, COLS * ROWS * 6)
        return EGL14.eglSwapBuffers(display, out)
    }

    companion object {
        private val thread by lazy { HandlerThread("FG fundo", Process.THREAD_PRIORITY_DISPLAY).apply { start() } }
        const val W = 1280; const val H = 720
        /** Abaixo disto, o olho nota: nesse caso o fundo volta a ficar parado. O alvo é 30. */
        const val SMOOTH = 26.5f
        /** Um quadro que demora mais do que isto não é atraso, é arrasto: menos de sete por segundo. */
        private const val DRAG = 150_000_000L
        /** Abaixo disto, cada medida vale por duas. */
        const val CRAWL = 8f
        private const val SAMPLE = 90
        private const val REST = 900L
        private const val COLS = 40; private const val ROWS = 24
        private val CORNERS = listOf(0 to 0, 1 to 0, 0 to 1, 1 to 0, 1 to 1, 0 to 1)
        /** Voltas por segundo de cada onda. Nenhuma é múltipla da outra: o desenho não se repete por muitas horas. */
        private val WAVES = doubleArrayOf(0.041, 0.0333, 0.0371, 0.0293, 0.0227, 0.071, 0.047)

        /** O deslocamento e a luz são contas feitas em mil cantos de uma malha, e não em cada ponto da tela. Rascunho e medida em tools/fundos.py. */
        private const val VERTEX = """#version 300 es
layout(location = 0) in vec2 a; uniform float p[7]; uniform vec4 k; uniform vec4 f; out vec2 uv; out vec2 to; out float light;
const float T = 6.2831853;
void main() {
  vec2 q = vec2(a.x, 1.0 - a.y);
  vec2 d = vec2(sin(T * (a.y * 0.85) + p[0]) + 0.6 * sin(T * (a.x * 1.2 + a.y * 0.3) - p[1] + 1.7), cos(T * (a.x * 0.75) + p[2]) + 0.6 * sin(T * (a.y * 1.05 - a.x * 0.4) + p[3] + 0.6));
  uv = (q - 0.5) * (1.0 - 2.2 * max(k.x, k.y)) + 0.5 + d * k.xy;
  vec2 c = (q - vec2(0.725, 0.40)) * vec2(1.7778, 1.0);
  to = f.xy + f.z * vec2(-c.y / 1.7778, c.x) * exp(-1.6 * length(c)) + f.w * vec2(0.3 * sin(T * q.y * 1.3 + p[2]), 0.3 * cos(T * q.x * 0.9 + p[3]));
  float b = a.x * k.z + a.y * 0.55 + 0.16 * sin(T * a.y * 0.8 + p[1]) + 0.10 * sin(T * a.x * 1.3 - p[3]);
  light = pow(0.5 + 0.5 * sin(T * b - p[5]), 3.0) * 0.7 + pow(0.5 + 0.5 * sin(T * b * 0.61 + p[6] + 2.0), 4.0) * 0.5;
  light *= k.w * mix(0.55, 1.0, smoothstep(0.0, 0.7, a.x));
  gl_Position = vec4(a * 2.0 - 1.0, 0.0, 1.0);
}"""
        /** Um grão menor que um tom de cor desfaz as faixas que uma luz lenta mostraria num degradê. */
        private const val FRAGMENT = """#version 300 es
precision mediump float; in highp vec2 uv; in highp vec2 to; in float light; uniform sampler2D t; uniform highp vec3 m; uniform vec3 ink; uniform float dark; out vec4 c;
void main() {
  vec3 x = m.z < 0.002 ? texture(t, uv + to * m.x).rgb : mix(texture(t, uv + to * m.x).rgb, texture(t, uv + to * m.y).rgb, m.z);
  x = mix(mix(x, ink, light * 0.55), x + ink * light, dark);
  highp float g = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));
  c = vec4(x + (g - 0.5) / 255.0, 1.0);
}"""

        /** O véu, o respiro do sol e o piscar das estrelas são contas dos cantos da malha. Medidas e figuras em tools/ceus.py. */
        private const val SKY_VERTEX = """#version 300 es
layout(location = 0) in vec2 a; uniform vec4 v; uniform vec4 s; out vec2 uv; out float shade; out float aura; out float blink;
const float T = 6.2831853;
void main() {
  uv = vec2(a.x, 1.0 - a.y);
  float low = uv.y < 0.42 ? mix(0.55, 0.42, uv.y / 0.42) : mix(0.42, 1.75, (uv.y - 0.42) / 0.58);
  float x = v.y > 0.5 ? 1.0 - uv.x : uv.x;
  shade = 1.0 - (1.0 - min(v.x * low, 0.94)) * (1.0 - v.x * 0.85 * clamp(1.0 - x / 0.6, 0.0, 1.0));
  float d = length((uv - s.xy) * vec2(1.7778, 1.0));
  aura = s.z * (1.0 - s.w) * (0.5 + 0.5 * sin(T * v.w * 3.0)) * 0.13 * exp(-3.0 * d);
  blink = s.w * 0.9 * sin(T * (v.z + a.x * 23.7 + a.y * 17.3)) * smoothstep(0.08, 0.16, d);
  gl_Position = vec4(a * 2.0 - 1.0, 0.0, 1.0);
}"""
        private const val SKY_FRAGMENT = """#version 300 es
//PARTES
precision mediump float; in highp vec2 uv; in float shade; in float aura; in float blink; uniform sampler2D t; uniform sampler2D n; uniform sampler2D d;
uniform highp vec3 o; uniform highp vec4 r; uniform vec4 w; uniform highp vec3 b; uniform vec3 lit; uniform vec3 shut; uniform vec3 deep; uniform vec3 glow; out vec4 c;
void main() {
  vec3 x = texture(t, uv).rgb; x += max(x - 0.30, 0.0) * blink + glow * aura;
  vec2 y = texture(n, uv + o.xy).rg; y.r *= o.z;
  x = mix(x, mix(shut, lit, y.g), y.r);
#ifdef RAIO
  x += vec3(0.30, 0.36, 0.48) * w.z * (0.25 + 0.75 * y.g);
  highp vec2 e = (uv - vec2(b.x, 0.0)) / vec2(0.32, 0.72);
  x += vec3(0.80, 0.88, 1.0) * dot(texture(d, e).gb, b.yz) * w.w * step(0.0, e.x) * step(e.x, 1.0) * step(e.y, 1.0);
#endif
#ifdef PINGOS
  highp vec2 q = vec2(uv.x * 2.5 + uv.y * 0.16, uv.y * 1.4);
  float f = texture(d, q + r.xy).r; float g2 = texture(d, q * 1.63 + r.zw).r;
  x += vec3(0.62, 0.72, 0.84) * (f * 0.44 + g2 * 0.28) * w.x;
  x = mix(x, vec3(0.95, 0.97, 1.0), min((f * 0.75 + g2 * 0.5) * w.y, 0.85));
#endif
  highp float g = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));
  c = vec4(mix(x, deep, shade) + (g - 0.5) / 255.0, 1.0);
}"""
    }
}

/**
 * As peças do céu da cidade em movimento, pintadas uma vez pelo ateliê: o céu sem nuvens, o mapa das nuvens e, quando chove, neva ou troveja, os pingos
 * com os raios. São três ou quatro cópias de imagem por ponto da tela, e nenhuma conta de nuvem em movimento.
 */
class SkySet(val heaven: Bitmap, val clouds: Bitmap, val drops: Bitmap?, sky: Sky, veil: Int, val rtl: Boolean) {
    val paint = sky.paint; val veil = veil / 100f; private val night = sky.light == Sky.Light.NIGHT
    private fun rgb(v: Int) = floatArrayOf((v shr 16 and 255) / 255f, (v shr 8 and 255) / 255f, (v and 255) / 255f)
    private fun mix(a: FloatArray, b: FloatArray, k: Float) = FloatArray(3) { a[it] + (b[it] - a[it]) * k }
    val deep = rgb(paint.deep); val glow = rgb(paint.glow)
    /** As duas cores das nuvens, com as mesmas contas de `cover`, em assets/arte/tempo.glsl. */
    val lit = rgb(paint.low).let { low -> mix(mix(low, glow, if (night) 0.18f else 0.62f), FloatArray(3) { low.sum() * 0.33f * 1.25f }, paint.cloud * 0.65f) }
    val shut = mix(rgb(paint.top), rgb(paint.low), 0.35f).let { c -> FloatArray(3) { i -> c[i] * (0.92f - 0.30f * paint.cloud) } }
    internal fun fragment(code: String) = code.replace("//PARTES", listOfNotNull("#define PINGOS".takeIf { drops != null }, "#define RAIO".takeIf { paint.bolt > 0 }).joinToString("\n"))
}

/**
 * Como um fundo se mexe: o quanto balança; a largura e a força da luz que passa; e para onde o desenho escorre, gira e vagueia, dando a volta em
 * [cycle] segundos. Um degradê liso, como o Brisa, só se vê andar pela luz; a fumaça e o leite escorrem; as lanternas sobem.
 */
class Way(val swayX: Float, val swayY: Float, val band: Float, val light: Float, val flowX: Float, val flowY: Float, val spin: Float, val roam: Float, val cycle: Double) {
    companion object {
        private val all = mapOf(
            "brisa" to Way(0.03f, 0.055f, 0.9f, 0.15f, 0f, 0f, 0f, 0f, 0.0),
            "crema" to Way(0.012f, 0.016f, 0.7f, 0.05f, 0f, 0f, 0.46f, 0.06f, 18.0),
            "fumaca" to Way(0.02f, 0.03f, 0.8f, 0.075f, 0.1f, -0.07f, 0f, 0.16f, 15.0),
            "dunas" to Way(0.03f, 0.0035f, 1.1f, 0.085f, 0f, 0f, 0f, 0f, 0.0),
            "aurora" to Way(0.026f, 0.026f, 2.2f, 0.06f, 0f, 0f, 0f, 0f, 0.0),
            "lanternas" to Way(0.012f, 0.012f, 0.7f, 0.04f, 0.015f, 0.16f, 0f, 0.05f, 21.0),
        )
        fun of(id: String) = all[id] ?: all.getValue("brisa")
    }
}

/**
 * O fundo pode continuar andando enquanto a pessoa navega? Só na TV que já o mostrou fluido em descanso, e uma vez por versão: numa parte da navegação ele segue andando,
 * na outra ele para, e os atrasos da interface nos dois casos se comparam. Se andar custa quadros à navegação, ele passa a esperar por ela.
 */
object Truce {
    private const val FRAMES = 260
    private val seen = IntArray(2); private val late = IntArray(2); private var settling = 0
    @Volatile private var keeps: Boolean? = null
    private var notes: android.content.SharedPreferences? = null

    fun attach(c: Context) {
        if (notes != null) return
        notes = c.applicationContext.getSharedPreferences("fluidez", Context.MODE_PRIVATE).also { n -> keeps = when (n.getInt("fundo", 0)) { com.fglauncher.app.BuildConfig.VERSION_CODE -> true; -com.fglauncher.app.BuildConfig.VERSION_CODE -> false; else -> if (Fluid.weak(c)) false else null } }
    }
    val settled get() = keeps != null
    @Volatile private var fit = false
    /** Parado na tela inicial, ele chegou ao ritmo certo. Quem nem assim chega precisa de toda a força para a navegação. */
    fun fits() { fit = true }
    /** Agora, com alguém navegando, ele deve parar? */
    fun pauses(): Boolean = keeps?.not() ?: (!fit || seen[0] >= FRAMES)

    /** Um quadro da interface durante a navegação, com o tempo desde o anterior e o que ele deveria durar. */
    fun frame(gap: Long, due: Long) {
        if (keeps != null || !fit) return
        // Entre um caso e outro, ele ainda está desacelerando: esses quadros não contam.
        val i = if (seen[0] < FRAMES) 0 else 1; if (i == 1 && settling++ < 90) return; seen[i]++; if (gap > due * 3 / 2) late[i]++
        if (seen[1] < FRAMES) return
        val ok = late[0] <= late[1] + FRAMES * 3 / 100; keeps = ok
        Log.i("FG", "fundo durante a navegação: atrasos ${late[0]} andando e ${late[1]} parado, de $FRAMES: ${if (ok) "continua" else "espera"}")
        notes?.edit()?.putInt("fundo", com.fglauncher.app.BuildConfig.VERSION_CODE * if (ok) 1 else -1)?.apply()
    }
}
