package com.fglauncher.app.tools

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.SystemClock
import com.fglauncher.app.Hub
import com.fglauncher.app.ui.CineWindows
import com.fglauncher.app.ui.tools.TimeUp
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/** Contagem regressiva. Continua com a tela fechada e avisa por cima do que estiver aberto. */
object Countdown {
    /** [end] é o instante do fim, ou nulo em pausa; aí [left] guarda quanto falta. */
    data class State(val total: Long = 0, val end: Long? = null, val left: Long = 0) {
        val running: Boolean get() = end != null
        fun now(): Long = end?.let { (it - SystemClock.elapsedRealtime()).coerceAtLeast(0) } ?: left
    }
    private val flow = MutableStateFlow(State())
    val state: StateFlow<State> = flow
    private var job: Job? = null
    private var bell: Bell? = null

    fun start(hub: Hub, ms: Long, total: Long = ms) {
        job?.cancel(); hush()
        val end = SystemClock.elapsedRealtime() + ms
        flow.value = State(total, end)
        job = hub.scope.launch {
            while (true) { val left = end - SystemClock.elapsedRealtime(); if (left <= 0) break; delay(left.coerceAtMost(1_000)) }
            flow.value = State(total, null, 0)
            bell = Bell().also { it.start() }
            CineWindows.put(hub, onBack = ::hush) { close -> TimeUp(hub, total) { hush(); close() } }
            delay(60_000); hush()
        }
    }
    fun pause() { val s = flow.value; if (s.running) { job?.cancel(); flow.value = s.copy(end = null, left = s.now()) } }
    fun resume(hub: Hub) { val s = flow.value; if (!s.running && s.left > 0) start(hub, s.left, s.total) }
    fun add(hub: Hub, ms: Long) { val s = flow.value; val n = (s.now() + ms).coerceAtLeast(1_000); if (s.running) start(hub, n, maxOf(s.total, n)) else if (s.left > 0) flow.value = s.copy(left = n, total = maxOf(s.total, n)) }
    fun stop() { job?.cancel(); hush(); flow.value = State() }
    fun hush() { bell?.stop(); bell = null }
}

/** Cronômetro com voltas. */
object Stopwatch {
    data class State(val from: Long? = null, val before: Long = 0, val laps: List<Long> = emptyList()) { fun now() = before + (from?.let { SystemClock.elapsedRealtime() - it } ?: 0) }
    private val flow = MutableStateFlow(State())
    val state: StateFlow<State> = flow
    fun toggle() { val s = flow.value; flow.value = if (s.from == null) s.copy(from = SystemClock.elapsedRealtime()) else s.copy(from = null, before = s.now()) }
    fun lap() { val s = flow.value; if (s.from != null) flow.value = s.copy(laps = (listOf(s.now()) + s.laps).take(50)) }
    fun reset() { flow.value = State() }
}

/** Três notas suaves que se repetem até alguém apertar um botão. */
private class Bell {
    private var track: AudioTrack? = null
    fun start() {
        val rate = 44_100; val n = rate * 2
        val pcm = ShortArray(n)
        listOf(0.0 to 659.25, 0.22 to 830.61, 0.44 to 987.77).forEach { (at, f) ->
            val s = (at * rate).toInt()
            for (i in s until n) { val t = (i - s) / rate.toDouble(); val v = exp(-t * 3.4) * (sin(2 * PI * f * t) + 0.35 * sin(4 * PI * f * t)) * 0.24; pcm[i] = (pcm[i] + v * 32_000).toInt().coerceIn(-32_000, 32_000).toShort() }
        }
        track = runCatching {
            AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(rate).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(n * 2).build().apply { write(pcm, 0, n); setLoopPoints(0, n, -1); play() }
        }.getOrNull()
    }
    fun stop() { track?.let { runCatching { it.stop() }; it.release() }; track = null }
}
