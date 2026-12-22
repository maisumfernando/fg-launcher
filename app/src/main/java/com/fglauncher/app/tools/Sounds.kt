package com.fglauncher.app.tools

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.SystemClock
import com.fglauncher.app.core.k
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

enum class Tune(val label: String) { RAIN(k("Chuva")), SEA(k("Mar")), WIND(k("Vento")), FIRE(k("Fogueira")), FAN(k("Ventilador")), PINK(k("Ruído rosa")), BROWN(k("Ruído marrom")), WHITE(k("Ruído branco")) }

/**
 * Sons para dormir, criados na hora por conta: não há arquivo, repetição nem internet. Cada um é ruído moldado por filtros
 * simples, com um movimento lento por cima.
 */
object Sounds {
    private val flow = MutableStateFlow<Tune?>(null)
    val playing: StateFlow<Tune?> = flow
    @Volatile var volume = 0.7f
    @Volatile private var worker: Any? = null

    /** Até quando toca, no relógio de [SystemClock.elapsedRealtime]; nulo é sem hora para acabar. */
    @Volatile var until: Long? = null

    fun toggle(app: Context, t: Tune) { if (flow.value == t) stop(app) else play(app, t) }
    fun stop(app: Context) { worker = null; flow.value = null; until = null; ask?.let { app.getSystemService(AudioManager::class.java).abandonAudioFocusRequest(it) }; ask = null }
    private var ask: AudioFocusRequest? = null

    fun play(app: Context, t: Tune) {
        val me = Any()
        worker = me; flow.value = t
        // Se um filme ou uma música começar, o som de dormir sai de cena.
        if (ask == null) ask = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setOnAudioFocusChangeListener { if (it == AudioManager.AUDIOFOCUS_LOSS) stop(app) }.build().also { app.getSystemService(AudioManager::class.java).requestAudioFocus(it) }
        thread(name = "FG sons") {
            val rate = 32_000
            val size = maxOf(AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT), rate)
            val track = runCatching {
                AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                    .setAudioFormat(AudioFormat.Builder().setSampleRate(rate).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
                    .setBufferSizeInBytes(size).build()
            }.getOrNull() ?: return@thread
            val ears = arrayOf(Voice(t, rate, 11), Voice(t, rate, 97))
            val out = ShortArray(2_048)
            var gain = 0f
            track.play()
            // Ao trocar ou parar, o som some em um segundo em vez de ser cortado.
            while (worker === me || gain > 0.002f) {
                until?.let { if (worker === me && SystemClock.elapsedRealtime() > it) stop(app) }
                val goal = if (worker === me) volume else 0f
                for (i in 0 until out.size / 2) {
                    gain += (goal - gain) * (1f / (rate * 0.35f))
                    out[2 * i] = (ears[0].next() * gain * 30_000).toInt().coerceIn(-32_000, 32_000).toShort()
                    out[2 * i + 1] = (ears[1].next() * gain * 30_000).toInt().coerceIn(-32_000, 32_000).toShort()
                }
                if (track.write(out, 0, out.size) < 0) break
            }
            runCatching { track.stop() }; track.release()
        }
    }
}

/** Um ouvido: cada lado tem o próprio sorteio, e por isso o som abre em volta em vez de sair do centro. */
class Voice(private val t: Tune, private val rate: Int, seed: Int) {
    private var s = seed.toLong() * 2_654_435_761L or 1L
    private var time = seed * 0.37
    private val p = FloatArray(7)
    private var brown = 0f
    private var low = 0f; private var band = 0f; private var slow = 0f
    private var drop = 0f; private var dropAt = 0f; private var dropTone = 0f
    private var spark = 0f

    private fun white(): Float { s = s xor (s shl 13); s = s xor (s ushr 7); s = s xor (s shl 17); return ((s ushr 40) and 0xFFFFFF).toFloat() / 0x7FFFFF - 1f }
    private fun chance(perSecond: Float) = (white() + 1f) / 2f < perSecond / rate

    private fun pink(w: Float): Float {
        p[0] = 0.99886f * p[0] + w * 0.0555179f; p[1] = 0.99332f * p[1] + w * 0.0750759f; p[2] = 0.96900f * p[2] + w * 0.1538520f
        p[3] = 0.86650f * p[3] + w * 0.3104856f; p[4] = 0.55000f * p[4] + w * 0.5329522f; p[5] = -0.7616f * p[5] - w * 0.0168980f
        val v = p[0] + p[1] + p[2] + p[3] + p[4] + p[5] + p[6] + w * 0.5362f; p[6] = w * 0.115926f
        return v * 0.11f
    }
    private fun brown(w: Float): Float { brown = (brown + 0.02f * w) / 1.02f; return brown * 3.2f }
    private fun wave(period: Double, shift: Double = 0.0) = (0.5 + 0.5 * sin(2 * PI * (time / period + shift))).toFloat()

    fun next(): Float {
        time += 1.0 / rate
        val w = white()
        return when (t) {
            Tune.WHITE -> w * 0.16f
            Tune.PINK -> pink(w) * 0.62f
            Tune.BROWN -> brown(w) * 0.85f
            Tune.RAIN -> {
                // O chiado da água caindo mais as gotas que batem perto.
                val base = pink(w); low += (base - low) * 0.10f
                if (chance(26f)) { drop = 0.10f + 0.16f * wave(0.013); dropAt = 0f; dropTone = 900f + 2_600f * wave(0.0071) }
                drop *= 0.9972f; dropAt += dropTone / rate
                (base - low * 0.7f) * (0.52f + 0.10f * wave(17.0)) + drop * sin(2 * PI * dropAt).toFloat() * 0.35f
            }
            Tune.SEA -> {
                // Uma onda grande e outra menor, fora de compasso, para nunca se repetirem iguais.
                val swell = wave(9.7).let { it * it * it } * 0.8f + wave(14.3, 0.4).let { it * it } * 0.35f
                val base = pink(w); low += (base - low) * (0.03f + 0.30f * swell.coerceAtMost(1f))
                low * (0.16f + 0.95f * swell) + brown(w) * 0.16f
            }
            Tune.WIND -> {
                val gust = 0.35f + 0.4f * wave(11.0) + 0.25f * wave(4.3, 0.2)
                val f = 2f * sin(PI * (240 + 620 * gust) / rate).toFloat()
                low += f * band; val high = brown(w) * 0.6f + w * 0.05f - low - 0.32f * band; band += f * high
                (band * 1.1f + low * 0.5f) * (0.25f + 0.85f * gust)
            }
            Tune.FIRE -> {
                if (chance(9f)) spark = 0.5f + 0.5f * wave(0.009)
                if (chance(2.2f)) drop = 0.8f
                spark *= 0.990f; drop *= 0.9992f
                val base = brown(w); slow += (base - slow) * 0.06f
                slow * (0.55f + 0.18f * wave(3.1)) + w * spark * 0.34f + w * drop * 0.05f
            }
            Tune.FAN -> {
                val hum = sin(2 * PI * 118 * time) * 0.030 + sin(2 * PI * 236 * time) * 0.014 + sin(2 * PI * 59 * time) * 0.034
                low += (pink(w) - low) * 0.22f
                low * (0.56f + 0.05f * wave(0.21)) + hum.toFloat()
            }
        }
    }
}
