package com.fglauncher.app.games

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/** Os sons dos jogos, criados por conta: madeira, marimba e louça. Curtos e baixos, para jogar sem incomodar a casa. */
enum class Blip(val seconds: Float) {
    FLAP(0.16f), POINT(0.34f), FRUIT(0.42f), COFFEE(0.62f), KNOCK(0.30f), THUD(0.30f), SLIDE(0.09f), JOIN(0.38f), TAP(0.16f), LINE(0.80f), NOPE(0.24f), WIN(1.30f), TURN(0.07f), HOP(0.12f), SPLASH(0.50f), BELL(0.55f), HORN(0.75f), WHOOSH(0.70f), PLOP(0.22f);

    /** O som, amostra por amostra, em 22.050 por segundo. */
    fun wave(): ShortArray {
        val rate = RATE; val n = (seconds * rate).toInt(); val out = FloatArray(n); val luck = Random(ordinal + 5)
        /** Uma nota de marimba: o som principal e um agudo que some logo. */
        fun note(at: Float, hz: Float, gain: Float, fade: Float = 9f) { val s = (at * rate).toInt(); for (i in s until n) { val t = (i - s) / rate.toFloat(); val hit = min(1f, t * 400f); out[i] += gain * hit * ((sin(2 * PI * hz * t) * exp(-fade * t)) + 0.35 * sin(2 * PI * hz * 3.93 * t) * exp(-fade * 4.2 * t)).toFloat() } }
        fun noise(gain: Float, fade: Float, soft: Float, rise: Float = 500f) { var low = 0f; for (i in 0 until n) { val t = i / rate.toFloat(); low += (luck.nextFloat() * 2 - 1 - low) * soft; out[i] += low * gain * min(1f, t * rise) * exp(-fade * t) } }
        fun drop(from: Float, to: Float, gain: Float, fade: Float) { var a = 0.0; for (i in 0 until n) { val t = i / rate.toFloat(); a += 2 * PI * (to + (from - to) * exp(-22f * t)) / rate; out[i] += (sin(a) * gain * exp(-fade * t) * min(1f, t * 600f)).toFloat() } }
        when (this) {
            FLAP -> { noise(1.0f, 26f, 0.16f, 60f); drop(330f, 190f, 0.16f, 22f) }
            POINT -> { note(0f, 784f, 0.42f); note(0.06f, 1_047f, 0.30f) }
            FRUIT -> { note(0f, 1_319f, 0.36f, 12f); note(0.07f, 1_760f, 0.38f, 11f) }
            COFFEE -> listOf(523f, 659f, 784f, 1_047f, 1_319f).forEachIndexed { i, h -> note(i * 0.062f, h, 0.34f, 8f) }
            KNOCK -> { drop(420f, 130f, 0.8f, 16f); noise(0.9f, 55f, 0.5f) }
            THUD -> { drop(150f, 62f, 0.9f, 13f); noise(0.6f, 30f, 0.10f) }
            SLIDE -> noise(0.55f, 42f, 0.22f, 90f)
            JOIN -> note(0f, 523f, 0.52f, 10f)
            TAP -> { note(0f, 1_480f, 0.20f, 42f); drop(520f, 240f, 0.45f, 38f); noise(0.4f, 90f, 0.6f) }
            LINE -> listOf(784f, 988f, 1_175f, 1_568f, 1_976f).forEachIndexed { i, h -> note(i * 0.055f, h, 0.30f, 6.5f) }
            NOPE -> { note(0f, 196f, 0.42f, 16f); note(0.10f, 185f, 0.42f, 16f) }
            WIN -> listOf(523f to 0f, 659f to 0.12f, 784f to 0.24f, 1_047f to 0.36f, 784f to 0.50f, 1_047f to 0.62f, 1_319f to 0.62f).forEach { (h, at) -> note(at, h, 0.30f, 4.6f) }
            TURN -> { note(0f, 990f, 0.22f, 60f) }
            HOP -> { drop(300f, 620f, 0.40f, 26f); noise(0.25f, 70f, 0.3f) }
            SPLASH -> { noise(1.0f, 9f, 0.22f, 90f); drop(520f, 120f, 0.35f, 14f); note(0.10f, 740f, 0.10f, 20f); note(0.17f, 980f, 0.08f, 20f) }
            BELL -> { note(0f, 1_175f, 0.30f, 14f); note(0.26f, 1_175f, 0.30f, 14f) }
            // A buzina do trem: três notas juntas, que incham e somem.
            HORN -> for (i in 0 until n) { val t = i / rate.toFloat(); val shape = min(1f, t * 14f) * min(1f, (seconds - t) * 6f); for (h in listOf(311f, 392f, 466f)) { val p = (t * h) % 1f; out[i] += ((p * 2 - 1) * 0.10f + sin(2 * PI * h * t).toFloat() * 0.13f) * shape } }
            WHOOSH -> { var low = 0f; for (i in 0 until n) { val t = i / rate.toFloat() / seconds; low += (luck.nextFloat() * 2 - 1 - low) * (0.05f + 0.22f * sin(PI * t).toFloat()); out[i] += low * 1.5f * sin(PI * t).toFloat() } }
            PLOP -> { drop(240f, 90f, 0.75f, 18f); note(0.02f, 392f, 0.16f, 26f) }
        }
        // O fim chega a zero, para não estalar.
        val tail = min(n, 260); for (i in 0 until tail) out[n - 1 - i] *= i / tail.toFloat()
        return ShortArray(n) { (out[it].coerceIn(-1f, 1f) * 22_000).toInt().toShort() }
    }

    companion object { const val RATE = 22_050 }
}

/** Toca os sons dos jogos. Os arquivos são gerados na primeira vez e ficam na área temporária do launcher. */
class Speaker(private val app: Context) {
    private val pool = SoundPool.Builder().setMaxStreams(5).setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build()
    private val ids = IntArray(Blip.entries.size)
    @Volatile private var open = true

    init {
        thread(name = "FG jogos") {
            runCatching {
                val folder = File(app.cacheDir, "sons-2").apply { mkdirs() }
                for (b in Blip.entries) { val f = File(folder, b.name.lowercase() + ".wav"); if (f.length() < 100) f.writeBytes(wav(b.wave())); if (open) ids[b.ordinal] = pool.load(f.path, 1) }
            }
        }
    }

    /** @param up quantos semitons acima. */
    fun play(b: Blip, up: Int = 0, volume: Float = 0.8f) { if (open && GameBook.sound && ids[b.ordinal] != 0) runCatching { pool.play(ids[b.ordinal], volume, volume, 1, 0, 2f.pow(up / 12f).coerceIn(0.5f, 2f)) } }

    fun close() { open = false; pool.release() }

    private fun wav(s: ShortArray): ByteArray = ByteBuffer.allocate(44 + s.size * 2).order(ByteOrder.LITTLE_ENDIAN).apply {
        put("RIFF".toByteArray()); putInt(36 + s.size * 2); put("WAVEfmt ".toByteArray()); putInt(16); putShort(1); putShort(1); putInt(Blip.RATE); putInt(Blip.RATE * 2); putShort(2); putShort(16); put("data".toByteArray()); putInt(s.size * 2); s.forEach(::putShort)
    }.array()
}
