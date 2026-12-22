package com.fglauncher.app.mouse

import android.app.Activity
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo

/** Escreve no campo em uso de uma tela do launcher: numa nota, numa barra de endereço ou dentro de uma página da internet. */
object Quill {
    private fun target(a: Activity): View? = a.currentFocus

    /** Há um campo de texto esperando? */
    fun waiting(a: Activity): Boolean = target(a)?.onCheckIsTextEditor() == true

    fun write(a: Activity, text: String): Boolean {
        val v = target(a) ?: return false
        val c = runCatching { v.onCreateInputConnection(EditorInfo()) }.getOrNull() ?: return false
        return c.commitText(text, 1)
    }

    fun erase(a: Activity) = key(a, KeyEvent.KEYCODE_DEL)

    /** Uma tecla, com Ctrl, Alt ou Shift, como se viesse de um teclado. */
    fun key(a: Activity, code: Int, meta: Int = 0): Boolean {
        val now = SystemClock.uptimeMillis()
        fun make(action: Int) = KeyEvent(now, SystemClock.uptimeMillis(), action, code, 0, meta, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, KeyEvent.FLAG_SOFT_KEYBOARD, InputDevice.SOURCE_KEYBOARD)
        val used = a.dispatchKeyEvent(make(KeyEvent.ACTION_DOWN))
        return a.dispatchKeyEvent(make(KeyEvent.ACTION_UP)) || used
    }
}
