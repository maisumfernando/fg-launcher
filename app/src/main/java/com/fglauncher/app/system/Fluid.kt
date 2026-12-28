package com.fglauncher.app.system

import android.app.ActivityManager
import android.content.Context
import android.os.SystemClock
import android.view.KeyEvent

/**
 * O ritmo da interface. Guarda quando a pessoa mexeu no controle pela última vez, para que tudo o que pode esperar espere:
 * fundo animado, reflexos, letreiros, telas que se montam nos bastidores.
 */
object Fluid {
    @Volatile private var last = 0L

    fun touch() { last = SystemClock.uptimeMillis() }

    /** A pessoa está navegando agora: nada além da navegação deve gastar a placa de vídeo. */
    fun busy(ms: Long = 650): Boolean = SystemClock.uptimeMillis() - last < ms

    /** Há quantos milésimos foi a última tecla. */
    fun since(): Long = SystemClock.uptimeMillis() - last

    @Volatile private var key = 0L
    /** Uma tecla em qualquer lugar da TV, vista pelo assistente: não diz que o launcher está ocupado. */
    fun pressed() { key = SystemClock.uptimeMillis() }
    /** Houve uma tecla depois deste instante, aqui ou em outro aplicativo? */
    fun pressedSince(at: Long): Boolean = maxOf(last, key) >= at

    private var small: Boolean? = null
    /** Uma TV com pouca memória ou pouco processador. O que muda nela é quanto se guarda e quando se trabalha, nunca o que aparece. */
    fun weak(c: Context): Boolean = small ?: run {
        val m = c.getSystemService(ActivityManager::class.java); val i = ActivityManager.MemoryInfo().also(m::getMemoryInfo)
        (m.isLowRamDevice || i.totalMem < 1_700L * 1_048_576 || Runtime.getRuntime().availableProcessors() <= 2).also { small = it }
    }
}

/** O ritmo de quem segura uma seta. */
class Pace {
    private var step = 0L

    /** Esta repetição deve ser dispensada? */
    fun skips(e: KeyEvent, now: Long = SystemClock.uptimeMillis()): Boolean {
        if (e.action != KeyEvent.ACTION_DOWN || e.repeatCount == 0 || e.keyCode !in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_RIGHT) return false
        // A primeira repetição que chega atrasada costuma ser de um toque curto que a tela, ocupada, demorou a ver terminar: andaria duas casas em vez de uma.
        if (now - e.eventTime > (if (e.repeatCount == 1) 24 else 90) || now - step < 62) return true
        step = now
        return false
    }
}
