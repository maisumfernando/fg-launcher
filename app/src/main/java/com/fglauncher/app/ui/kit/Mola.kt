package com.fglauncher.app.ui.kit

import android.view.Choreographer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/** Algo que anda a cada quadro. Devolve falso quando assentou. */
interface Moving { fun step(dt: Float): Boolean }

/**
 * O relógio único das animações. O movimento começa no mesmo quadro da tecla, e as mudanças chegam ao desenho sem passar
 * pela composição: por quadro, só se refaz o que se mexeu.
 */
object Pulse : Choreographer.FrameCallback {
    private val live = ArrayList<Moving>()
    private var posted = false
    /** Há algum movimento em curso. */
    val busy: Boolean get() = posted
    private var last = 0L

    /** 1 é o andamento normal; menor é mais rápido; 0 corta direto para o fim. */
    var pace = 1f
    /** Duração de um quadro na taxa atual da tela. */
    var frame = 16_666_667L
    /** Avisados quando um movimento começa, para o desenho sair no mesmo quadro. Há um por tela aberta. */
    private val ears = ArrayList<() -> Unit>()
    fun hear(f: () -> Unit) { ears += f }
    fun forget(f: () -> Unit) { ears -= f }

    fun wake(m: Moving) {
        if (m !in live) live += m
        if (!posted) { posted = true; last = 0L; Choreographer.getInstance().postFrameCallback(this); for (i in ears.indices) ears[i]() }
    }

    override fun doFrame(now: Long) {
        val gap = if (last == 0L) frame else (now - last).coerceAtLeast(1_000_000L)
        com.fglauncher.app.system.Diary.frame(gap, frame, last == 0L)
        if (last != 0L) com.fglauncher.app.system.Rhythm.beat(gap, frame)
        last = now
        val dt = (gap / 1e9f).coerceAtMost(0.05f) / pace.coerceAtLeast(0.05f)
        var i = 0
        while (i < live.size) { if (live[i].step(dt)) i++ else live.removeAt(i) }
        Snapshot.sendApplyNotifications()
        if (live.isNotEmpty()) Choreographer.getInstance().postFrameCallback(this) else posted = false
    }
}

/** Um número preso a uma mola. Deve ser lido só ao desenhar ou posicionar. */
class Mola(start: Float = 0f, private var stiff: Float = 900f, private val damp: Float = 1f, private val rest: Float = 0.002f) : Moving {
    private val held = mutableFloatStateOf(start)
    val value: Float get() = held.floatValue
    var goal = start
        private set
    private var speed = 0f

    fun to(v: Float) {
        if (v == goal) return
        goal = v
        if (Pulse.pace <= 0f) { speed = 0f; held.floatValue = v } else Pulse.wake(this)
    }

    fun jump(v: Float) { goal = v; speed = 0f; held.floatValue = v }

    /** Daqui até o destino, com mais pressa: a mola endurece no meio do caminho, sem salto. */
    fun hurry(k: Float) { if (k > stiff) stiff = k }

    /** Desloca o ponto atual sem mudar o destino: serve a itens que trocaram de lugar. */
    fun push(by: Float) { if (Pulse.pace <= 0f) return; held.floatValue += by; Pulse.wake(this) }

    override fun step(dt: Float): Boolean {
        val w = sqrt(stiff)
        val x0 = held.floatValue - goal
        val x: Float
        if (damp >= 1f) {
            val b = speed + w * x0
            val e = exp(-w * dt)
            x = (x0 + b * dt) * e
            speed = (b - w * (x0 + b * dt)) * e
        } else {
            val wd = w * sqrt(1 - damp * damp)
            val e = exp(-damp * w * dt)
            val c = cos(wd * dt); val s = sin(wd * dt)
            val b = (speed + damp * w * x0) / wd
            x = e * (x0 * c + b * s)
            speed = e * ((b * wd - damp * w * x0) * c - (x0 * wd + damp * w * b) * s)
        }
        if (abs(x) < rest && abs(speed) < rest * 40) { held.floatValue = goal; speed = 0f; return false }
        held.floatValue = goal + x
        return true
    }
}

/** Uma mola que persegue [target] sempre que a tela muda de estado. */
@Composable
fun rememberMola(target: Float, stiff: Float = 900f, damp: Float = 1f): Mola {
    val m = remember { Mola(target, stiff, damp) }
    SideEffect { m.to(target) }
    return m
}
