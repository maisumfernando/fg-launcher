package com.fglauncher.app.remote

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import com.fglauncher.app.Hub
import com.fglauncher.app.MainActivity
import com.fglauncher.app.mouse.Cursor
import com.fglauncher.app.mouse.MouseEvents
import com.fglauncher.app.mouse.OwnHand
import com.fglauncher.app.mouse.Quill
import com.fglauncher.app.system.Actions
import com.fglauncher.app.system.HelperService
import com.fglauncher.app.ui.kit.Ask

/** O que o trackpad do celular pode fazer com a tela que está na TV agora. Medidas em pontos da tela. */
interface PadTarget {
    /** "desk", "fg" ou "app": o celular muda a ajuda conforme o lugar. */
    val where: String
    /** Há um campo de texto esperando. */
    val typing: Boolean
    fun move(dx: Float, dy: Float)
    fun press(button: Int = MouseEvents.LEFT)
    fun release()
    fun click(button: Int) { press(button); release() }
    fun scroll(dx: Float, dy: Float)
    /** Pinça: 0 começa, 1 anda (com o fator desde o último aviso), 2 termina. */
    fun pinch(phase: Int, by: Float)
    /** Três dedos: "up", "down", "left" ou "right". */
    fun sweep(way: String)
    fun key(code: Int, meta: Int)
    fun write(text: String)
    fun erase(n: Int)
    fun leave() {}
}

/** Uma tela de TV com algo que se aproxima com dois dedos. */
fun interface Pinched { fun pinch(by: Float) }

/** As outras telas do launcher: início, ajustes, câmeras, canais. O ponteiro aparece quando o dedo encosta no celular e some sozinho. */
class ScreenTarget(private val hub: Hub, private val a: Activity) : PadTarget {
    private val hand = OwnHand(a)
    private val cursor = Cursor(a, hand)
    private val main = Handler(Looper.getMainLooper())
    private val rest = Runnable { cursor.hide() }
    override val where = "fg"
    override val typing get() = Ask.now.value != null || Quill.waiting(a)

    private fun stir() { cursor.show(); main.removeCallbacks(rest); main.postDelayed(rest, 9_000) }
    override fun move(dx: Float, dy: Float) { stir(); cursor.by(dx, dy) }
    override fun press(button: Int) { stir(); cursor.pulse(); hand.press(button) }
    override fun release() = hand.release()
    override fun scroll(dx: Float, dy: Float) { stir(); hand.scroll(dx, dy) }
    // As telas de TV têm o tamanho certo para a distância: a pinça só tem o que aumentar num documento.
    override fun pinch(phase: Int, by: Float) { if (phase == 1) (a as? Pinched)?.pinch(by) }
    override fun sweep(way: String) = when (way) { "up" -> Actions.run(hub, "panel"); "down" -> Actions.run(hub, "home"); else -> Actions.run(hub, "last") }
    override fun key(code: Int, meta: Int) { if (Ask.now.value != null && code == KeyEvent.KEYCODE_ENTER) Ask.now.value?.finish() else if (meta == 0 && a is MainActivity) a.press(code) else Quill.key(a, code, meta) }
    override fun write(text: String) { Ask.now.value?.put(text) ?: Quill.write(a, text) }
    override fun erase(n: Int) = repeat(n.coerceAtMost(200)) { Ask.now.value?.back() ?: Quill.erase(a) }
    override fun leave() { main.removeCallbacks(rest); cursor.hide() }
}

/** Outros aplicativos: só o assistente alcança. O que ele faz é tocar na tela e pedir que as listas rolem. */
class AppTarget(private val hub: Hub, private val s: HelperService) : PadTarget {
    private var fall = 0f; private var side = 0f; private var last = 0L; private var zoom = 1f
    override val where = "app"
    override val typing get() = false
    override fun move(dx: Float, dy: Float) = s.padMove(dx, dy)
    override fun press(button: Int) { if (button == MouseEvents.LEFT) s.padDrag(true) }
    override fun release() = s.padDrag(false)
    override fun click(button: Int) { if (button == MouseEvents.RIGHT) s.padHold() else s.padClick() }
    override fun scroll(dx: Float, dy: Float) {
        fall += dy; side += dx; val now = SystemClock.uptimeMillis()
        // Uma lista de TV anda de item em item: junta-se o movimento até valer um passo.
        if (now - last < 160) return
        if (kotlin.math.abs(fall) > STEP) { s.padScroll(0, if (fall > 0) 1 else -1); fall = 0f; side = 0f; last = now }
        else if (kotlin.math.abs(side) > STEP) { s.padScroll(if (side > 0) 1 else -1, 0); fall = 0f; side = 0f; last = now }
    }
    override fun pinch(phase: Int, by: Float) { when (phase) { 0 -> zoom = 1f; 1 -> zoom *= by; else -> if (zoom < 0.9f || zoom > 1.1f) s.padPinch(zoom) } }
    override fun sweep(way: String) { when (way) { "up" -> if (!s.recents()) Actions.run(hub, "panel"); "down" -> Actions.run(hub, "home"); else -> Actions.run(hub, "last") } }
    override fun key(code: Int, meta: Int) { if (code == KeyEvent.KEYCODE_BACK) s.back() else Actions.run(hub, "key:$code") }
    override fun write(text: String) { s.paste(text) }
    override fun erase(n: Int) = s.erase(n)
    override fun leave() = s.padLeave()
    private companion object { const val STEP = 70f }
}
