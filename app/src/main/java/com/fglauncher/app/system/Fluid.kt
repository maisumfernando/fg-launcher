package com.fglauncher.app.system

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
}
