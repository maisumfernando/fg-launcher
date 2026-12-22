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

    fun press(a: Activity, code: Int) = BaseInputConnection(a.window.decorView, true).run { sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code)); sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code)) }
}
