package com.fglauncher.app.system

import android.content.Context
import android.media.AudioManager
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Adormecer: no último minuto o volume desce e a tela escurece aos poucos, e então a TV desliga. */
class SleepTimer(private val app: Context, private val tv: Tv, private val scope: CoroutineScope) {
    private val state = MutableStateFlow<Long?>(null)
    /** Instante do fim, no relógio de [SystemClock.elapsedRealtime]. */
    val endsAt: StateFlow<Long?> = state
    private var job: Job? = null

    val minutesLeft: Int? get() = state.value?.let { ((it - SystemClock.elapsedRealtime()) / 60_000 + 1).toInt().coerceAtLeast(0) }

    fun start(minutes: Int) {
        cancel()
        if (minutes <= 0) return
        val end = SystemClock.elapsedRealtime() + minutes * 60_000L
        state.value = end
        job = scope.launch {
            val fade = 60_000L
            delay((end - fade - SystemClock.elapsedRealtime()).coerceAtLeast(0))
            val audio = app.getSystemService(AudioManager::class.java)
            val before = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
            try {
                while (SystemClock.elapsedRealtime() < end) {
                    val left = ((end - SystemClock.elapsedRealtime()).toFloat() / fade).coerceIn(0f, 1f)
                    HelperService.instance?.sleepShade(1f - left)
                    runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC, (before * left).toInt(), 0) }
                    delay(1_000)
                }
                state.value = null
                tv.screenOff()
                delay(2_500)
            } finally {
                // O volume volta ao que era: amanhã a TV não liga muda.
                runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC, before, 0) }
                HelperService.instance?.sleepShade(0f)
            }
        }
    }

    fun cancel() {
        job?.cancel()
        job = null
        state.value = null
    }

    /** Um botão só: 15, 30, 60, 90 minutos e desligado. */
    fun cycle(): Int {
        val next = when (minutesLeft) { null -> 15; in 0..15 -> 30; in 16..30 -> 60; in 31..60 -> 90; else -> 0 }
        start(next)
        return next
    }
}
