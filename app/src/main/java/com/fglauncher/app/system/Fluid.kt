package com.fglauncher.app.system

import android.app.ActivityManager
import android.content.Context
import android.os.SystemClock

/**
 * O ritmo da interface. Guarda quando a pessoa mexeu no controle pela última vez, para que tudo o que pode esperar espere:
 * fundo animado, reflexos, letreiros, telas que se montam nos bastidores.
 */
object Fluid {
    @Volatile private var last = 0L

    fun touch() { last = SystemClock.uptimeMillis() }

    /** A pessoa está navegando agora: nada além da navegação deve gastar a placa de vídeo. */
    fun busy(ms: Long = 650): Boolean = SystemClock.uptimeMillis() - last < ms

    private var small: Boolean? = null
    /** Uma TV com pouca memória ou pouco processador. O que muda nela é quanto se guarda e quando se trabalha, nunca o que aparece. */
    fun weak(c: Context): Boolean = small ?: run {
        val m = c.getSystemService(ActivityManager::class.java); val i = ActivityManager.MemoryInfo().also(m::getMemoryInfo)
        (m.isLowRamDevice || i.totalMem < 1_700L * 1_048_576 || Runtime.getRuntime().availableProcessors() <= 2).also { small = it }
    }
}
