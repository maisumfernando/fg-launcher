package com.fglauncher.app

import com.fglauncher.app.core.Sky
import com.fglauncher.app.core.Sky.Kind
import com.fglauncher.app.core.Sky.Light
import com.fglauncher.app.core.Thunder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** O papel de parede do tempo: que céu mostrar, a letra sempre legível e raios que não fazem mal a ninguém. */
class CeuTest {
    private fun at(h: Int, m: Int = 0) = h * 60 + m
    private fun sky(code: Int?, minute: Int, age: Long = 0, told: Boolean? = null, ahead: Map<Int, Int> = emptyMap()) = Sky.of(code, told, "05:50", "18:20", minute, age, ahead)

    @Test fun cadaTempoTemOSeuCeu() {
        for ((code, kind) in mapOf(0 to Kind.CLEAR, 1 to Kind.CLEAR, 2 to Kind.PARTLY, 3 to Kind.CLOUDY, 45 to Kind.FOG, 48 to Kind.FOG, 51 to Kind.DRIZZLE, 57 to Kind.DRIZZLE, 61 to Kind.RAIN, 67 to Kind.RAIN, 80 to Kind.RAIN, 82 to Kind.RAIN, 71 to Kind.SNOW, 77 to Kind.SNOW, 86 to Kind.SNOW, 95 to Kind.STORM, 96 to Kind.STORM, 99 to Kind.STORM))
            assertEquals("código $code", kind, sky(code, at(12)).kind)
    }

    @Test fun oDiaTemTresLuzes() {
        assertEquals(Light.NIGHT, sky(0, at(3)).light); assertEquals(Light.DUSK, sky(0, at(5, 40)).light); assertEquals(Light.DAY, sky(0, at(9)).light)
        assertEquals(Light.DUSK, sky(0, at(18, 30)).light); assertEquals(Light.NIGHT, sky(0, at(21)).light)
        // A cidade escolhida é de outro fuso: vale o que a previsão diz dela.
        assertEquals(Light.NIGHT, sky(0, at(14), told = false).light); assertEquals(Light.DAY, sky(0, at(23), told = true).light)
        // Sem as horas do sol, o dia vai das 6 às 18.
        assertEquals(Light.DAY, Sky.of(null, null, "", "", at(12), 0, emptyMap()).light); assertEquals(Light.NIGHT, Sky.of(null, null, "", "", at(22), 0, emptyMap()).light)
    }

    @Test fun semPrevisaoNaoPrometeNada() {
        assertEquals(Kind.PARTLY, sky(null, at(12)).kind)
        assertEquals("a de há pouco vale", Kind.STORM, sky(95, at(12), age = 90).kind)
        assertEquals("depois de duas horas, vale o previsto para esta hora", Kind.CLEAR, sky(95, at(15), age = 200, ahead = mapOf(15 to 0)).kind)
        assertEquals("muito velha não vale", Kind.PARTLY, sky(95, at(12), age = 700, ahead = mapOf(12 to 95)).kind)
    }

    @Test fun oNomeVaiEVolta() {
        for (k in Kind.entries) for (l in Light.entries) for (p in Sky.Part.entries) assertEquals(Sky(k, l) to p, Sky.read(Sky(k, l).id(p)))
        assertNull(Sky.read("brisa")); assertNull(Sky.read("tempo"))
    }

    @Test fun aLetraClaraSeLeEmTodos() {
        fun f(v: Int) = (v / 255.0).let { if (it <= 0.04045) it / 12.92 else Math.pow((it + 0.055) / 1.055, 2.4) }
        fun lum(c: Int): Double { return 0.2126 * f(c shr 16 and 255) + 0.7152 * f(c shr 8 and 255) + 0.0722 * f(c and 255) }
        fun mix(a: Int, b: Int, k: Double) = listOf(16, 8, 0).fold(0) { o, s -> o or (((a shr s and 255) * (1 - k) + (b shr s and 255) * k).toInt() shl s) }
        for (k in Kind.entries) for (l in Light.entries) {
            val p = Sky(k, l).paint
            // Do lado do relógio e embaixo, com o véu de fábrica (35%).
            val top = mix(mix(p.top, p.deep, 0.35 * 0.55), p.deep, 0.35 * 0.85); val low = mix(p.low, p.deep, 0.35 * 1.75)
            assertTrue("$k $l, relógio: ${1.05 / (lum(top) + 0.05)}", 1.05 / (lum(top) + 0.05) >= 4.5); assertTrue("$k $l, embaixo: ${1.05 / (lum(low) + 0.05)}", 1.05 / (lum(low) + 0.05) >= 4.5)
        }
    }

    @Test fun osRaiosNaoPiscamDepressa() {
        val step = 1 / 60.0; val all = DoubleArray(60 * 600) { Thunder.at(it * step).sky.toDouble() }
        val peaks = (1 until all.size - 1).filter { all[it] > 0.05 && all[it] >= all[it - 1] && all[it] > all[it + 1] }
        assertTrue("há raios: ${peaks.size}", peaks.size in 40..130)
        assertTrue("nunca três clarões num segundo", peaks.windowed(3).all { (a, _, c) -> c - a > 60 })
        assertTrue("e a força é contida", all.max() <= 1.0 && all.min() >= 0.0)
        assertTrue("a maior parte do tempo é só chuva", all.count { it > 0.02 } < all.size / 8)
    }
}
