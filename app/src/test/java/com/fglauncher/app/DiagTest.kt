package com.fglauncher.app

import com.fglauncher.app.core.Diag
import com.fglauncher.app.core.Range
import com.fglauncher.app.core.Stats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A leitura dos relatórios do Android, com o que o Android 9, o 12 e o 14 responderam de verdade enquanto o tocador do launcher passava um vídeo
 * (tools/sondavideo.py). Os emuladores não têm tela HDR nem soundbar: essas linhas usam os nomes que o próprio Android escreve no lugar dos de lá.
 */
class DiagTest {
    private class Sample(name: String) {
        private val parts = DiagTest::class.java.getResource("/diag/$name.txt")!!.readText().split("\n§§§\n")
        val flinger = parts[0]; val pace = parts[1]; val latency = parts[2]; val sound = parts[3]; val codecs = parts[4]
    }
    private val pkg = "com.fglauncher.app"

    @Test fun `acha o vídeo e o tamanho dele em cada Android`() = listOf("28", "31", "34").forEach { a ->
        val h = Diag.layers(Sample("$a-h264").flinger, pkg); val v = Diag.layers(Sample("$a-vp9").flinger, pkg)
        assertEquals("$a: ${h.map { it.name }}", 1, h.size)
        assertEquals(a, listOf(1920, 1080), listOf(h[0].width, h[0].height)); assertEquals(a, listOf(1280, 720), listOf(v[0].width, v[0].height))
        assertEquals(a, Range.SDR, h[0].range); assertTrue(a, Diag.layers(Sample("$a-h264").flinger, "outro.aplicativo").isEmpty())
        assertEquals("Full HD", Stats.size(h[0].height, h[0].width)); assertEquals("HD", Stats.size(v[0].height, v[0].width))
    }

    @Test fun `a amostra num quadro da tela de escolha não é um vídeo na tela inteira`() = listOf("28", "31", "34").forEach { a ->
        val f = Sample("$a-h264").flinger; val l = Diag.layers(f, pkg).first(); assertEquals(a, 1920 to 1080, l.spread); assertTrue(a, Diag.fills(f, l))
        // A região do vídeo é a primeira depois do nome dele. Um aviso por cima a divide em pedaços, e o alcance é o mesmo.
        fun with(r: String): Boolean { val at = f.indexOf("[  0,   0, 1920, 1080]", f.indexOf("Region VisibleRegion", f.indexOf(l.name))); val g = f.replaceRange(at, at + 22, r); return Diag.fills(g, Diag.layers(g, pkg).first()) }
        assertFalse(a, with("[100, 200, 1380, 920]")); assertTrue(a, with("[  0, 138, 1920, 942]")); assertTrue(a, with("[240,   0, 1680, 1080]")); assertTrue(a, with("[  0,   0, 1920, 60]\n    [  0,  60, 700, 120]\n    [1200,  60, 1920, 120]\n    [  0, 120, 1920, 1080]"))
        // Coberto pela lista, que é opaca, ele continua existindo e não alcança pedaço nenhum da tela.
        assertFalse(a, with("[  0,   0,   0,   0]")); assertFalse(a, with(""))
    }

    @Test fun `o ritmo é da camada do vídeo, e não da interface`() = listOf("28", "31", "34").forEach { a ->
        val s = Sample("$a-h264"); val layer = Diag.layers(s.flinger, pkg).first(); val p = Diag.pace(s.pace).filter { Diag.video(it.layer) && Diag.same(it.layer, layer.name) }
        assertEquals("$a: ${Diag.pace(s.pace).map { it.layer }}", 1, p.size); assertTrue(a, p[0].shown > 0 && p[0].lost >= 0)
    }

    @Test fun `os quadros por segundo saem da hora em que cada um chegou`() {
        listOf("28-h264", "28-vp9", "31-h264", "31-vp9", "34-h264", "34-vp9").forEach { n -> val f = Diag.fps(Sample(n).latency); println("$n $f"); assertTrue("$n $f", f == null || f in 5f..61f) }
        fun film(fps: Double, skip: Int = -1) = "16666666\n" + (1..100).filter { it != skip }.joinToString("\n") { i -> val at = 90_000_000_000L + (i * 1e9 / fps).toLong(); "$at\t$at\t${at - 4_000_000}" }
        assertEquals("24", Stats.rate(Diag.fps(film(23.976))!!)); assertEquals("60", Stats.rate(Diag.fps(film(59.94))!!)); assertEquals("30", Stats.rate(Diag.fps(film(30.0, skip = 40))!!))
        // Sem quadro nenhum, ou com um ainda por chegar, não se inventa.
        assertNull(Diag.fps("16666666\n" + "0\t0\t0\n".repeat(128))); assertNull(Diag.fps("16666666\n" + "1\t9223372036854775807\t1\n".repeat(20))); assertNull(Diag.fps(""))
    }

    @Test fun `o cinema numa tela de 60 anda em dois e três passos`() {
        // 24 quadros por segundo em 60 Hz: 33 e 50 ms, alternados. A média é a que vale, e não o passo mais comum.
        var at = 90_000_000_000L; val l = StringBuilder("16666666\n"); repeat(80) { at += if (it % 2 == 0) 33_333_333 else 50_000_000; l.append("$at\t$at\t$at\n") }
        assertEquals("24", Stats.rate(Diag.fps(l.toString())!!))
    }

    @Test fun `brilho e cor pelo nome que o Android escreve`() {
        val f = Sample("34-h264").flinger
        fun with(d: String) = Diag.layers(f.replace("BT709 SMPTE_170M Limited range", d), pkg).first().range
        assertEquals(Range.PQ, with("BT2020 SMPTE 2084 Limited range")); assertEquals(Range.HLG, with("BT2020 HLG Limited range")); assertEquals(Range.PQ, with("BT2020_ITU_PQ")); assertNull(with("Default")); assertNull(with("Unknown"))
    }

    @Test fun `o decodificador e o som`() {
        listOf("28", "31", "34").forEach { a ->
            val names = Diag.codecs(Sample("$a-h264").codecs); println("$a $names")
            if (names.isNotEmpty()) assertNotNull(a, names.firstNotNullOfOrNull { Diag.codec(it, emptyList()) })
            val s = Diag.sound(Sample("$a-h264").sound); assertEquals(a, "PCM 2.0", s?.short); assertTrue(a, s!!.khz == 44.1f || s.khz == 48f)
        }
        // A saída em repouso não conta, e um fluxo que segue inteiro para a soundbar vence a mistura.
        val quiet = Sample("34-h264").sound.replace("Standby: no", "Standby: yes"); assertNull(Diag.sound(quiet))
        assertEquals("Dolby Atmos", Diag.sound(Sample("34-h264").sound.replaceFirst("AUDIO_FORMAT_PCM_16_BIT", "AUDIO_FORMAT_E_AC3_JOC"))?.short)
        assertNull(Diag.sound("")); assertNull(Diag.sound("Permission Denial: can't dump AudioFlinger"))
        assertEquals("Dolby Vision", Diag.codec("c2.mtk.dvhe.decoder", listOf("video/dolby-vision"))); assertEquals("HEVC (H.265)", Diag.codec("c2.mtk.hevc.decoder", listOf("video/hevc"))); assertNull(Diag.codec("c2.outro", emptyList()))
    }

    @Test fun `recusa não vira número`() { val no = "Permission Denial: can't dump SurfaceFlinger from pid=1, uid=2"; assertTrue(Diag.layers(no, null).isEmpty()); assertTrue(Diag.pace(no).isEmpty()); assertNull(Diag.fps(no)); assertTrue(Diag.codecs(no).isEmpty()) }
}
