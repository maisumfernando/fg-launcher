package com.fglauncher.app.mouse

import android.os.Build
import android.os.Parcel
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent

/**
 * Eventos de mouse feitos pelo próprio launcher, iguais aos de um mouse de verdade. É com eles que o ponteiro movido pelo
 * controle ou pelo celular clica nas telas do launcher: sem licença nenhuma, porque nunca saem do aplicativo.
 */
object MouseEvents {
    const val LEFT = MotionEvent.BUTTON_PRIMARY
    const val RIGHT = MotionEvent.BUTTON_SECONDARY
    const val MIDDLE = MotionEvent.BUTTON_TERTIARY

    /** Um número que nenhum aparelho usa: assim dá para distinguir estes eventos dos que vêm de um mouse ligado à TV. */
    const val DEVICE = -7

    fun make(action: Int, x: Float, y: Float, buttons: Int = 0, changed: Int = 0, down: Long = SystemClock.uptimeMillis(), meta: Int = 0, sideways: Float = 0f, upward: Float = 0f, at: Long = SystemClock.uptimeMillis()): MotionEvent {
        val who = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_MOUSE })
        val where = arrayOf(MotionEvent.PointerCoords().apply { this.x = x; this.y = y; pressure = if (buttons != 0) 1f else 0f; size = 1f; setAxisValue(MotionEvent.AXIS_HSCROLL, sideways); setAxisValue(MotionEvent.AXIS_VSCROLL, upward) })
        val e = MotionEvent.obtain(down, at, action, 1, who, where, meta, buttons, 1f, 1f, DEVICE, 0, InputDevice.SOURCE_MOUSE, 0)
        return if (changed == 0) e else stamp(e, changed)
    }

    /** O dedo, para o que só entende toque: a pinça e as telas de outros aplicativos dentro da nossa. */
    fun fingers(action: Int, points: List<Pair<Float, Float>>, down: Long): MotionEvent {
        val who = Array(points.size) { i -> MotionEvent.PointerProperties().apply { id = i; toolType = MotionEvent.TOOL_TYPE_FINGER } }
        val where = Array(points.size) { i -> MotionEvent.PointerCoords().apply { x = points[i].first; y = points[i].second; pressure = 1f; size = 1f } }
        return MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, points.size, who, where, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
    }

    // ---- Qual botão mudou ----

    /**
     * As páginas da internet só aceitam um clique de mouse que diga qual botão mudou, e o Android não tem um comando público
     * para escrever esse campo. Mas todo evento pode ser posto num pacote e lido de volta: o campo é escrito ali. Onde ele
     * fica varia com a versão, então o lugar é achado uma vez, com um evento de marcas conhecidas, e conferido.
     */
    private val place: Int by lazy { runCatching(::find).getOrDefault(-1) }

    /** O truque do pacote funcionou nesta TV. Sem ele, o clique nas páginas vai como toque de dedo. */
    val exact: Boolean get() = place >= 0

    private fun find(): Int {
        val who = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_MOUSE })
        val where = arrayOf(MotionEvent.PointerCoords().apply { x = 5f; y = 6f })
        val e = MotionEvent.obtain(1, 2, MotionEvent.ACTION_BUTTON_PRESS, 1, who, where, 0x7001, LEFT, 1f, 1f, 3, 0x0F, InputDevice.SOURCE_MOUSE, 0)
        val p = Parcel.obtain()
        try {
            e.writeToParcel(p, 0)
            val n = p.dataSize() / 4
            val v = IntArray(n).also { p.setDataPosition(0); for (i in it.indices) it[i] = p.readInt() }
            for (i in 0 until n - 5) if (v[i] == MotionEvent.ACTION_BUTTON_PRESS && v[i + 1] == 0 && v[i + 3] == 0x0F && v[i + 4] == 0x7001 && v[i + 5] == LEFT) {
                val at = (i + 1) * 4
                val r = write(e, RIGHT, at) ?: continue
                val good = r.actionButton == RIGHT && r.action == MotionEvent.ACTION_BUTTON_PRESS && r.buttonState == LEFT && r.x == 5f && r.y == 6f
                r.recycle()
                if (good) return at
            }
            return -1
        } finally { p.recycle(); e.recycle() }
    }

    private fun write(e: MotionEvent, button: Int, at: Int): MotionEvent? {
        val p = Parcel.obtain()
        return try {
            e.writeToParcel(p, 0)
            p.setDataPosition(at); p.writeInt(button); p.setDataPosition(0)
            MotionEvent.CREATOR.createFromParcel(p)
        } catch (_: Exception) { null } finally { p.recycle() }
    }

    private fun stamp(e: MotionEvent, button: Int): MotionEvent = if (place < 0) e else write(e, button, place)?.also { e.recycle() } ?: e

    /** Um mouse ligado à TV, por fio, dongle ou Bluetooth. */
    fun real(e: MotionEvent) = e.deviceId != DEVICE && (e.isFromSource(InputDevice.SOURCE_MOUSE) || e.isFromSource(InputDevice.SOURCE_TOUCHPAD) || Build.VERSION.SDK_INT >= 26 && e.isFromSource(InputDevice.SOURCE_MOUSE_RELATIVE))
}
