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
        // O teclado da TV, mesmo escondido, marca a palavra encostada no cursor para corrigir, e o texto novo tomaria o lugar dela.
        c.finishComposingText()
        return c.commitText(text, 1)
    }

    fun erase(a: Activity) = key(a, KeyEvent.KEYCODE_DEL)

    /** Uma tecla, com Ctrl, Alt ou Shift, como se viesse de um teclado. */
    fun key(a: Activity, code: Int, meta: Int = 0): Boolean {
        val now = SystemClock.uptimeMillis()
        fun make(action: Int) = KeyEvent(now, SystemClock.uptimeMillis(), action, code, 0, meta, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, KeyEvent.FLAG_SOFT_KEYBOARD, InputDevice.SOURCE_KEYBOARD)
        val down = make(KeyEvent.ACTION_DOWN)
        // Ctrl com uma letra é um atalho, e o Android só o oferece ao campo por outra porta.
        val used = a.dispatchKeyEvent(down) || meta and KeyEvent.META_CTRL_ON != 0 && a.window.decorView.dispatchKeyShortcutEvent(down)
        return a.dispatchKeyEvent(make(KeyEvent.ACTION_UP)) || used
    }

    /** Ctrl com uma tecla, direto a quem mostra a página: copiar, colar, recortar, selecionar tudo. */
    fun ctrl(v: View, code: Int) {
        val now = SystemClock.uptimeMillis(); val meta = KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON
        for (act in intArrayOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) { val e = KeyEvent(now, SystemClock.uptimeMillis(), act, code, 0, meta, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0, InputDevice.SOURCE_KEYBOARD); if (!v.dispatchKeyEvent(e) && act == KeyEvent.ACTION_DOWN) v.dispatchKeyShortcutEvent(e) }
    }
}
