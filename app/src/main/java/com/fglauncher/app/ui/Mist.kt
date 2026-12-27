package com.fglauncher.app.ui

import com.fglauncher.app.core.soft
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.HandlerThread
import android.os.Process
import android.view.Choreographer
import android.view.Surface
import androidx.compose.foundation.AndroidExternalSurface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Luzes largas que passam devagar, nas cores da capa. É desenhada em 480 por 270 pontos, e quem a amplia é o circuito de
 * vídeo da TV: a placa de vídeo pinta menos de 2% da tela, e o movimento cabe em qualquer aparelho. Como só há degradê, a
 * ampliação não se percebe.
 */
@Composable
fun Mist(colors: List<Int>, ground: Int, moving: Boolean, modifier: Modifier = Modifier) {
    val light = remember { Light() }
    LaunchedEffect(colors, ground) { light.want(colors, ground) }
    light.moving = moving
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { light.awake = false }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { light.awake = true }
    AndroidExternalSurface(modifier, isOpaque = true, surfaceSize = IntSize(Light.W, Light.H)) { onSurface { surface, _, _ -> light.run(surface) } }
}

private class Light {
    @Volatile var moving = true
    @Volatile var awake = true
    private class Mood(val spots: IntArray, val ground: Int)
    @Volatile private var goal = Mood(IntArray(4), Color.BLACK)
    private var now: Mood? = null
    private val paint = Paint(Paint.DITHER_FLAG)
    private val place = Matrix()

    // Um grão de um tom só, para o degradê não mostrar degraus na TV.
    private val grain = Paint().apply {
        val seed = java.util.Random(7); val b = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
        b.setPixels(IntArray(96 * 96) { val v = seed.nextInt(256); Color.argb(5, v, v, v) }, 0, 96, 0, 0, 96, 96)
        shader = BitmapShader(b, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    }

    fun want(colors: List<Int>, ground: Int) { goal = Mood(IntArray(4) { colors.getOrElse(it % colors.size.coerceAtLeast(1)) { ground } }, ground) }

    suspend fun run(surface: Surface) = withContext(line) {
        var time = 12.0; var pace = 0.0; var last = 0L
        while (true) {
            currentCoroutineContext().ensureActive()
            val at = vsync()
            if (!awake) { last = 0L; continue }
            val dt = if (last == 0L) 0.0 else ((at - last) / 1e9).coerceAtMost(0.05)
            last = at
            pace += ((if (moving) 1.0 else 0.18) - pace) * (dt * 1.2).coerceAtMost(1.0)
            time += dt * pace
            // A cor nova chega aos poucos, sem corte.
            val to = goal; val from = now ?: to
            val k = if (now == null) 1f else (dt * 1.1).toFloat().coerceAtMost(1f)
            now = Mood(IntArray(4) { near(from.spots[it], to.spots[it], k, it) }, near(from.ground, to.ground, k, 4))
            if (!surface.isValid) return@withContext
            val c = runCatching { surface.lockHardwareCanvas() }.getOrNull() ?: return@withContext
            try { draw(c, now!!, time) } finally { runCatching { surface.unlockCanvasAndPost(c) } }
        }
        @Suppress("UNREACHABLE_CODE") Unit
    }

    private val held = Array(5) { FloatArray(3) }
    private val met = BooleanArray(5)

    /** Mistura em ponto flutuante: com passos pequenos, os inteiros parariam no meio do caminho. */
    private fun near(a: Int, b: Int, k: Float, slot: Int): Int {
        val h = held[slot]
        if (!met[slot] || k >= 1f) { met[slot] = true; h[0] = Color.red(b).toFloat(); h[1] = Color.green(b).toFloat(); h[2] = Color.blue(b).toFloat() }
        else { h[0] += (Color.red(b) - h[0]) * k; h[1] += (Color.green(b) - h[1]) * k; h[2] += (Color.blue(b) - h[2]) * k }
        return Color.rgb(h[0].toInt(), h[1].toInt(), h[2].toInt())
    }

    private fun draw(c: Canvas, m: Mood, t: Double) {
        val w = W.toFloat(); val h = H.toFloat()
        c.drawColor(m.ground)
        for (i in 0..3) {
            // Cada luz tem o próprio compasso, entre 40 e 70 segundos: o desenho nunca se repete.
            val s = 2 * PI / (41 + i * 9.7)
            val x = w * (SPOTS[i][0] + 0.20 * sin(t * s + i * 1.7)).toFloat()
            val y = h * (SPOTS[i][1] + 0.24 * cos(t * s * 0.83 + i * 2.3)).toFloat()
            val r = w * (SPOTS[i][2] + 0.07 * sin(t * s * 1.31 + i)).toFloat()
            paint.shader = RadialGradient(0f, 0f, 1f, intArrayOf(alpha(m.spots[i], 200), alpha(m.spots[i], 118), alpha(m.spots[i], 34), alpha(m.spots[i], 0)), floatArrayOf(0f, 0.36f, 0.72f, 1f), Shader.TileMode.CLAMP).apply { place.setScale(r, r * 0.86f); place.postTranslate(x, y); setLocalMatrix(place) }
            c.drawRect(0f, 0f, w, h, paint)
        }
        // O lado do texto fica mais escuro, para o nome da música se ler sempre.
        paint.shader = LinearGradient(0f, 0f, w, 0f, intArrayOf(alpha(m.ground, 84), alpha(m.ground, 188)), null, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, paint)
        c.drawRect(0f, 0f, w, h, grain)
    }

    private fun alpha(c: Int, a: Int) = c and 0xFFFFFF or (a shl 24)

    private suspend fun vsync(): Long = suspendCancellableCoroutine { k -> val f = Choreographer.FrameCallback { if (k.isActive) k.resume(it) }; Choreographer.getInstance().postFrameCallback(f); k.invokeOnCancellation { hand.post { Choreographer.getInstance().removeFrameCallback(f) } } }

    companion object {
        const val W = 480
        const val H = 270
        private val SPOTS = arrayOf(doubleArrayOf(0.16, 0.30, 0.62), doubleArrayOf(0.70, 0.12, 0.56), doubleArrayOf(0.88, 0.84, 0.66), doubleArrayOf(0.30, 0.96, 0.54))
        private val hand = android.os.Handler(HandlerThread("FG luz", Process.THREAD_PRIORITY_DISPLAY).apply { start() }.looper)
        private val line = hand.asCoroutineDispatcher()

        /** Até quatro cores de uma capa: as mais vivas e presentes, trazidas para um tom que serve de fundo. */
        fun colors(b: Bitmap): List<Int> {
            val s = b.soft { Bitmap.createScaledBitmap(it, 24, 24, true) }
            val weight = FloatArray(12); val sum = Array(12) { FloatArray(3) }
            val hsv = FloatArray(3)
            for (y in 0 until 24) for (x in 0 until 24) {
                val p = s.getPixel(x, y); Color.colorToHSV(p, hsv)
                val k = hsv[1] * hsv[1] * (0.25f + hsv[2]); val i = (hsv[0] / 30f).toInt().coerceIn(0, 11)
                weight[i] += k; sum[i][0] += Color.red(p) * k; sum[i][1] += Color.green(p) * k; sum[i][2] += Color.blue(p) * k
            }
            val total = weight.sum()
            if (total < 6f) return emptyList()
            return weight.indices.filter { weight[it] > total * 0.05f }.sortedByDescending { weight[it] }.take(4).map { i ->
                Color.RGBToHSV((sum[i][0] / weight[i]).toInt(), (sum[i][1] / weight[i]).toInt(), (sum[i][2] / weight[i]).toInt(), hsv)
                hsv[1] = hsv[1].coerceIn(0.30f, 0.74f); hsv[2] = hsv[2].coerceIn(0.40f, 0.66f)
                Color.HSVToColor(hsv)
            }
        }
    }
}

/** As cores de uma capa, para quem está fora daqui. */
internal fun moods(b: Bitmap): List<Int> = Light.colors(b)
