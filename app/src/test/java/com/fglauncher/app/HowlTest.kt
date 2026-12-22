package com.fglauncher.app.cine

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/** O som só pode parar sozinho por microfonia de verdade: voz e música passam. */
class HowlTest {
    private fun pcm(seconds: Double, wave: (Double) -> Double) = ShortArray((48_000 * seconds).toInt() * 2) { i -> (wave((i / 2) / 48_000.0).coerceIn(-1.0, 1.0) * 32_767).toInt().toShort() }
    private fun tone(hz: Double, t: Double) = sin(2 * PI * hz * t)

    @Test fun `um apito parado no mesmo tom e reconhecido`() = assertTrue(Howl().hears(pcm(1.0) { 0.3 * tone(2_400.0, it) }))

    @Test fun `o apito que cresce por baixo da voz tambem`() = assertTrue(Howl().hears(pcm(2.0) { t -> 0.01 * exp(2.2 * t) * tone(1_870.0, t) + 0.01 * tone(140.0, t) + 0.008 * tone(280.0, t) }))

    @Test fun `voz, ruido, flauta e silencio passam`() {
        assertFalse(Howl().hears(pcm(3.0) { t -> (1..20).sumOf { k -> 0.25 / k * tone((140 + 20 * sin(3 * t)) * k, t) } * (0.5 + 0.5 * sin(8 * t)) }))
        val dice = Random(1)
        assertFalse(Howl().hears(pcm(3.0) { 0.4 * (dice.nextDouble() * 2 - 1) }))
        assertFalse(Howl().hears(pcm(3.0) { t -> val note = listOf(523.0, 659.0, 784.0, 880.0)[(t / 0.3).toInt() % 4]; 0.3 * tone(note, t) + 0.1 * tone(note * 2, t) }))
        assertFalse(Howl().hears(pcm(3.0) { 0.001 * tone(1_000.0, it) }))
    }
}
