package com.fglauncher.app.remote

import android.app.Activity
import android.view.KeyEvent
import android.view.inputmethod.BaseInputConnection
import java.lang.ref.WeakReference

/** A tela do launcher que está à frente, seja qual for: início, câmeras, canais, arquivos. O controle do celular fala com ela. */
object Front {
    private var ref = WeakReference<Activity>(null)
    val now: Activity? get() = ref.get()?.takeIf { !it.isFinishing }
    fun enter(a: Activity) { ref = WeakReference(a); com.fglauncher.app.system.HelperService.instance?.entered() }
    fun leave(a: Activity) { if (ref.get() === a) ref = WeakReference(null) }

    private var held: (() -> Unit)? = null
    private var since = 0L

    /** Um botão que continua apertado, como o dedo de quem segura OK: a tela decide sozinha que foi longo, do mesmo jeito que com o controle. */
    suspend fun hold(a: Activity, code: Int) {
        letGo()
        val link = BaseInputConnection(a.window.decorView, true); val at = android.os.SystemClock.uptimeMillis()
        fun send(action: Int, n: Int) = link.sendKeyEvent(KeyEvent(at, android.os.SystemClock.uptimeMillis(), action, code, n, 0, android.view.KeyCharacterMap.VIRTUAL_KEYBOARD, 0, if (n == 1) KeyEvent.FLAG_LONG_PRESS else 0))
        since = at; send(KeyEvent.ACTION_DOWN, 0); held = { runCatching { send(KeyEvent.ACTION_UP, 0) } }
        kotlinx.coroutines.delay(50); send(KeyEvent.ACTION_DOWN, 1)
    }

    /** O dedo saiu do celular. A mesa conta o tempo do aperto por conta própria: um que acabou de começar espera até ela o reconhecer. */
    suspend fun letGo() {
        val up = held ?: return; held = null
        val least = if (now is com.fglauncher.app.desk.DesktopActivity) 660 else 130
        kotlinx.coroutines.delay((since + least - android.os.SystemClock.uptimeMillis()).coerceAtLeast(0)); up()
    }

    fun press(a: Activity, code: Int) = BaseInputConnection(a.window.decorView, true).run { sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code)); sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code)) }
}
