package com.fglauncher.app.desk

import android.app.ActivityManager
import android.os.Build
import android.os.Debug
import android.view.Choreographer
import com.fglauncher.app.Hub
import com.fglauncher.app.core.t
import com.fglauncher.app.ui.kit.Pulse
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * A medida da fluidez, igual na TV da pessoa e nos testes. Conta o tempo entre um quadro e o seguinte enquanto uma janela
 * anda, cresce e se fecha.
 * @param frames quadros por segundo, em média; @param late quantos por cento chegaram atrasados; @param worst o pior
 * intervalo, em milésimos de segundo; @param open tempo até uma janela nova aparecer; @param memory memória usada, em MB.
 */
class Pace(val frames: Float, val late: Float, val worst: Float, val resize: Float, val open: Float, val memory: Int) {
    fun lines() = listOf(
        t("Arrastando uma janela") to t("{0} quadros por segundo", frames.toInt()),
        t("Mudando o tamanho") to t("{0} quadros por segundo", resize.toInt()),
        t("Quadros atrasados") to "%.0f%%".format(late),
        t("Maior espera entre dois quadros") to "%.0f ms".format(worst),
        t("Tempo para abrir uma janela") to "%.0f ms".format(open),
        t("Memória em uso") to "$memory MB",
    )
    override fun toString() = "arrastar=%.1f mudar=%.1f atraso=%.1f%% pior=%.0fms abrir=%.0fms memoria=%dMB".format(java.util.Locale.ROOT, frames, resize, late, worst, open, memory)

    /** Os intervalos entre quadros, em milésimos de segundo. */
    private class Ticks : Choreographer.FrameCallback {
        val list = ArrayList<Float>(1_000); private var last = 0L; private var on = true
        init { Choreographer.getInstance().postFrameCallback(this) }
        override fun doFrame(now: Long) { if (!on) return; if (last != 0L) list += (now - last) / 1e6f; last = now; Choreographer.getInstance().postFrameCallback(this) }
        fun stop(): List<Float> { on = false; return list }
    }

    companion object {
        var last: Pace? = null
            private set

        fun facts(hub: Hub): String {
            val m = ActivityManager.MemoryInfo(); hub.app.getSystemService(ActivityManager::class.java).getMemoryInfo(m); val d = hub.app.resources.displayMetrics
            return t("{0}, Android {1}, {2} núcleos, {3} GB de memória, tela de {4} por {5}", Build.MODEL, Build.VERSION.RELEASE, Runtime.getRuntime().availableProcessors(), com.fglauncher.app.core.tenth(m.totalMem / 1_073_741_824f), d.widthPixels, d.heightPixels)
        }

        fun memory(): Int = Debug.MemoryInfo().let { Debug.getMemoryInfo(it); it.totalPss / 1024 }

        suspend fun measure(hub: Hub, desk: Desk, seconds: Int = 12, onPart: (Float) -> Unit = {}): Pace {
            val pace = 1_000_000_000f / Pulse.frame
            val t0 = System.nanoTime()
            val w = desk.open("calendar", fresh = true) ?: desk.wins.first()
            // Aberta: o primeiro quadro em que ela já foi desenhada.
            repeat(2) { frame() }
            val open = (System.nanoTime() - t0) / 1e6f
            delay(500)
            val r = desk.room
            fun fly(k: Float) { val a = k * 2 * PI; w.zone = Zone.FREE; w.x = r.x + (r.w - w.w) * (0.5f + 0.5f * cos(a).toFloat()); w.y = r.y + (r.h - w.h) * (0.5f + 0.5f * sin(a * 2).toFloat()) }
            suspend fun run(ms: Int, from: Float, to: Float, step: (Float) -> Unit): List<Float> { val c = Ticks(); val s = System.nanoTime(); while (true) { val k = (System.nanoTime() - s) / 1e6f / ms; if (k >= 1f) break; step(k); onPart(from + (to - from) * k); frame() }; return c.stop() }
            val drag = run(seconds * 600, 0f, 0.6f) { fly(it * 3) }
            val w0 = w.w; val h0 = w.h; w.x = r.x; w.y = r.y
            val size = run(seconds * 350, 0.6f, 0.95f) { val k = 0.5f + 0.5f * cos(it * 6 * PI).toFloat(); w.w = w0 * (0.7f + 0.6f * k); w.h = (h0 * (0.7f + 0.5f * k)).coerceAtMost(r.h) }
            val mem = memory()
            desk.close(w); delay(400); onPart(1f)
            fun rate(l: List<Float>) = if (l.isEmpty()) 0f else (1000f / l.average().toFloat()).coerceAtMost(pace)
            val limit = 1500f / pace
            return Pace(rate(drag), if (drag.isEmpty()) 0f else drag.count { it > limit } * 100f / drag.size, drag.maxOrNull() ?: 0f, rate(size), open, mem).also { last = it; android.util.Log.i("FG", "mesa: $it") }
        }

        private suspend fun frame() = kotlinx.coroutines.suspendCancellableCoroutine<Unit> { go -> Choreographer.getInstance().postFrameCallback { if (go.isActive) go.resumeWith(Result.success(Unit)) } }
    }
}
