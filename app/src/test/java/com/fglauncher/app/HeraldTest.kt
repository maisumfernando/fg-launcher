package com.fglauncher.app

import com.fglauncher.app.core.Diag
import com.fglauncher.app.core.Herald
import com.fglauncher.app.core.Herald.Say
import com.fglauncher.app.core.Herald.Voice
import com.fglauncher.app.core.Range
import com.fglauncher.app.core.Stats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** O aviso do vídeo, com o que o Fernando viu na TCL dele no YouTube: piscava, mudava de número e aparecia sem vídeo nenhum. */
class HeraldTest {
    private val yt = "com.google.android.youtube.tv"
    private fun s(h: Int = 2160, w: Int = 3840, fps: Float? = 30f, video: String? = "AV1", range: Range? = Range.SDR) = Stats(width = w, height = h, fps = fps, video = video, range = range)

    /** Uma tela de mentira: anda de 450 em 450 ms, como o launcher, e anota o que o aviso fez. */
    private inner class Tv(blind: Boolean = true) { val h = Herald(blind = blind); var now = 100_000L; val did = ArrayList<String>(); private val t0 = now
        var title = "Vídeo A"; var voice = Voice.PLAYING; var stats: Stats? = null; var pkg: String? = yt; var layer = "SurfaceView#1"
        fun run(ms: Long) { val to = now + ms; while (now < to) { now += 450; when (val x = h.see(now, Herald.Look(pkg, title, voice, if (stats == null) null else layer, stats))) { is Say.Show -> did += "${(now - t0) / 1000.0} mostra ${x.stats.short().joinToString(" ")}"; is Say.Drop -> did += "${(now - t0) / 1000.0} some"; else -> Unit } } }
        val shows get() = did.filter { "mostra" in it }.map { it.substringAfter("mostra ") }
    }

    @Test fun `um aviso so, com o valor firme, entre dois e tres segundos`() = Tv().run {
        // O título do vídeo anterior ainda estava lá, os primeiros quadros saem a 33, e o YouTube passa por "esperando" no meio.
        title = "Vídeo de antes"; stats = s(fps = 33.1f); run(900); voice = Voice.STILL; run(450); voice = Voice.PLAYING; title = "Vídeo A"; stats = s(fps = 32.2f); run(450); stats = s(fps = 30f); run(1_350); stats = s(fps = 29.97f); run(20_000)
        assertEquals("$did", listOf("4K 30 fps AV1"), shows); assertTrue("$did", did[0].substringBefore(" ").toDouble() <= 3.2); assertEquals("$did", 2, did.size); assertFalse(h.up)
    }

    @Test fun `o nome que chega depois do aviso nao faz outro`() = Tv().run { title = "Vídeo de antes"; stats = s(); run(2_700); assertEquals(1, shows.size); title = "Vídeo A"; run(15_000); assertEquals("$did", 1, shows.size) }

    @Test fun `de 30 para 60 avisa de novo, e a resolucao que sobe se corrige no lugar`() {
        Tv().run { stats = s(1080, 1920); run(2_250); stats = s(); run(2_250); assertEquals("$did", listOf("Full HD 30 fps AV1", "4K 30 fps AV1"), shows); assertTrue("sem sumir no meio: $did", did.none { "some" in it }); run(12_000); assertEquals("$did", 3, did.size) }
        Tv().run { stats = s(fps = 30f); run(12_000); assertEquals("$did", 2, did.size); stats = s(fps = 45f); run(900); stats = s(fps = 59.94f); run(10_000); assertEquals("$did", listOf("4K 30 fps AV1", "4K 60 fps AV1"), shows) }
        Tv().run { stats = s(1080, 1920, 24f); run(12_000); stats = s(fps = 24f); run(12_000); assertEquals("só a resolução, depois de sumir, não volta: $did", 1, shows.size); stats = s(fps = 24f, range = Range.HDR10); run(3_000); assertEquals("o HDR, sim: $did", 2, shows.size) }
    }

    @Test fun `ao sair do video nada aparece, nem com as amostras da lista tocando`() = Tv().run {
        stats = s(); run(12_000); assertEquals(2, did.size)
        // Voltar: a sessão para, a camada do vídeo some, e a lista toca a amostra do que estiver em foco.
        h.back(now); voice = Voice.STILL; stats = null; run(900); title = "Amostra"; voice = Voice.PLAYING; stats = s(1080, 1920, 30f, "VP9"); run(5_000); h.wander(now); title = "Outra amostra"; run(30_000); h.wander(now); run(200_000)
        assertEquals("$did", 2, did.size)
        // Escolheu outro: aí, sim.
        h.chosen(now, yt); title = "Vídeo B"; run(3_000); assertEquals("$did", listOf("4K 30 fps AV1", "Full HD 30 fps VP9"), shows)
    }

    @Test fun `o Voltar que so fecha os botoes do video nao e uma saida`() = Tv().run {
        stats = s(); run(12_000); h.back(now); run(6_000); assertFalse(h.left); assertEquals("$did", 1, shows.size); title = "Vídeo B"; stats = s(fps = 60f); run(4_000); assertEquals("o seguinte avisa: $did", 2, shows.size)
    }

    @Test fun `entrar e sair depressa so faz o aviso sumir`() {
        Tv().run { stats = s(); run(1_350); h.back(now); stats = null; voice = Voice.STILL; run(20_000); assertEquals("$did", 0, did.size) }
        Tv().run { stats = s(); run(2_700); assertTrue(h.up); voice = Voice.STILL; stats = null; run(20_000); assertEquals("$did", listOf("mostra", "some"), did.map { it.split(" ")[1] }); assertTrue(did[1].substringBefore(" ").toDouble() < 5) }
    }

    @Test fun `o mesmo video, reaberto ou depois de um painel`() {
        Tv().run { stats = s(); run(10_000); h.back(now); stats = null; voice = Voice.STILL; run(3_000); h.chosen(now, yt); voice = Voice.PLAYING; stats = s(); run(3_000); assertEquals("reaberto, avisa: $did", 2, shows.size) }
        Tv().run { stats = s(); run(10_000); pkg = "com.google.android.apps.tv.launcherx"; stats = null; run(4_000); pkg = yt; stats = s(); run(10_000); assertEquals("de volta do painel, não: $did", 1, shows.size) }
        Tv().run { stats = s(); run(10_000); voice = Voice.STILL; run(60_000); voice = Voice.PLAYING; run(10_000); assertEquals("de volta da pausa, não: $did", 1, shows.size) }
        Tv().run { stats = s(); run(10_000); title = "Vídeo B"; run(10_000); assertEquals("o seguinte, sozinho, avisa: $did", 2, shows.size) }
        Tv().run { stats = s(); run(3_000); h.chosen(now, yt); title = "Vídeo B"; run(10_000); assertEquals("trocado logo no começo, também: $did", 2, shows.size) }
    }

    @Test fun `aplicativo que nao diz o nome`() = Tv().run {
        title = ""; voice = Voice.SILENT; stats = s(); run(10_000); stats = null; run(2_700); stats = s(fps = 24f); run(3_000); assertEquals("$did", listOf("4K 30 fps AV1", "4K 24 fps AV1"), shows)
        layer = "SurfaceView#2"; stats = s(fps = 24f); run(9_000); assertEquals("$did", 3, shows.size); pkg = null; run(900); assertFalse(h.up)
    }

    @Test fun `ritmo que nao firma ou que a tv nao conta`() {
        Tv().run { stats = s(fps = null); run(4_000); assertEquals("$did", listOf("4K AV1"), shows) }
        Tv().run { stats = s(fps = 12.8f); run(900); stats = s(fps = 13.3f); run(900); stats = s(fps = 13f); run(2_700); assertEquals("$did", listOf("4K AV1"), shows); assertTrue("$did", did[0].substringBefore(" ").toDouble() <= 3.7) }
        Tv().run { var i = 0; repeat(20) { stats = s(fps = if (i++ % 2 == 0) 11f else 19f); run(450) }; assertEquals("não se inventa: $did", listOf("4K AV1"), shows) }
        // Uma TV lenta, que ora mostra 24 quadros, ora 19: o aviso sai logo, sem o número, e ele entra quando firma. Depois, não sai mais.
        Tv().run { var i = 0; repeat(9) { stats = s(fps = if (i++ % 2 == 0) 24f else 19f); run(450) }; assertEquals("$did", listOf("4K AV1"), shows); assertTrue("$did", did[0].substringBefore(" ").toDouble() <= 4.1)
            stats = s(fps = 24f); run(900); repeat(4) { stats = s(fps = 21f); run(450); stats = s(fps = 25f); run(900) }; stats = s(fps = 24f); run(9_000); assertEquals("$did", listOf("4K AV1", "4K 24 fps AV1"), shows) }
    }

    @Test fun `a amostra que toca sozinha na lista nao avisa`() {
        // O YouTube acaba de abrir, e as amostras tocam conforme se anda. Um OK abre o vídeo, e aí, sim.
        Tv(false).run { stats = s(1080, 1920, 30f, "VP9"); repeat(6) { title = "Amostra $it"; h.wander(now); run(7_000) }; assertEquals("$did", 0, did.size); h.chosen(now, yt); title = "Vídeo A"; stats = s(); run(3_200); assertEquals("$did", listOf("4K 30 fps AV1"), shows)
            run(8_000); title = "Vídeo B"; run(3_200); assertEquals("o seguinte, sozinho, avisa: $did", 2, shows.size) }
        // O OK foi no perfil, e depois só se andou.
        Tv(false).run { h.chosen(now, yt); stats = null; run(4_000); stats = s(1080, 1920, 30f, "VP9"); repeat(6) { h.wander(now); run(900); title = "Amostra $it"; run(7_000) }; assertTrue("$did", shows.size <= 1) }
        // Um canal ao vivo, que já abre tocando: ninguém deu OK, mas ele fica.
        Tv(false).run { stats = s(); run(15_000); assertEquals("$did", 0, shows.size); run(15_000); assertEquals("$did", 1, shows.size) }
        // De volta à tela inicial, o que se escolheu antes não vale mais; o OK dado antes do som, sim.
        Tv(false).run { h.chosen(now, yt); stats = s(); run(10_000); assertEquals(1, shows.size); pkg = null; stats = null; h.away(); run(3_000); pkg = yt; title = "Amostra"; stats = s(); run(9_000); assertEquals("$did", 1, shows.size) }
        Tv(false).run { h.chosen(now, "com.google.android.apps.tv.launcherx"); stats = s(); run(9_000); assertEquals("$did", 0, shows.size) }
    }

    @Test fun `o nome que chega tarde nao atrasa o aviso`() = Tv().run {
        title = "Amostra"; stats = s(fps = 24f); run(8_000); val before = shows.size; val zero = now; h.chosen(now, yt); voice = Voice.STILL; run(450); voice = Voice.PLAYING; stats = s(fps = 30f); run(1_350); title = "Vídeo A"; run(20_000)
        assertEquals("$did", before + 1, shows.size); assertEquals("4K 30 fps AV1", shows.last()); assertTrue("$did", did.last { "mostra" in it }.substringBefore(" ").toDouble() - (zero - 100_000) / 1000.0 <= 3.2)
    }

    @Test fun `os quadros por segundo no comeco do video, e 50 numa tela de 60`() {
        fun list(gaps: List<Double>): String { var at = 90_000_000_000.0; return "16666666\n" + gaps.joinToString("\n") { at += it * 1e6; "${at.toLong()}\t${at.toLong()}\t${at.toLong()}" } }
        val v = 1000 / 60.0
        assertEquals("os trancos do começo não contam", "30", Stats.rate(Diag.fps(list(listOf(v, v, 5 * v, v, v, v, 3 * v) + List(60) { 2 * v }))!!))
        assertEquals("50", Stats.rate(Diag.fps(list(List(100) { if (it % 5 == 0) 2 * v else v }))!!)); assertEquals("48", Stats.rate(Diag.fps(list(List(100) { if (it % 4 == 0) 2 * v else v }))!!))
        assertEquals("um atraso solto não muda o ritmo", "60", Stats.rate(Diag.fps(list(List(100) { if (it == 80) 2 * v else v }))!!)); assertEquals("24", Stats.rate(Diag.fps(list(List(100) { if (it % 2 == 0) 2 * v else 3 * v }))!!)); assertEquals("25", Stats.rate(Diag.fps(list(List(100) { if (it % 5 in 1..2) 3 * v else 2 * v }))!!))
        // Um quadro que atrasa uma volta da tela e o seguinte, que vem depressa: era o 33. E os de sempre, com atrasos, faltas e a tela de 50.
        val r = java.util.Random(7); for ((fps, hz) in listOf(30 to 60, 24 to 60, 25 to 60, 60 to 60, 30 to 50, 25 to 50, 24 to 50, 50 to 50, 24 to 120, 30 to 120, 60 to 120)) { var right = 0; var wrong = 0; repeat(40) { n ->
            val tick = 1000.0 / hz; val real = if (n % 2 == 0) fps.toDouble() else fps * 1000 / 1001.0
            val at = (0 until 60).filter { r.nextInt(30) != 0 }.map { k -> kotlin.math.ceil(k * 1000.0 / real / tick) * tick + (if (fps < hz && r.nextInt(6) == 0) tick else 0.0) }.distinct().sorted()
            val text = "${(tick * 1e6).toLong()}\n" + at.joinToString("\n") { val x = 80_000_000_000L + (it * 1e6).toLong(); "$x\t$x\t$x" }
            val seen = Herald.steady(Diag.fps(text)); if (seen == fps) right++ else if (seen != null) wrong++
        }; assertTrue("$fps numa tela de $hz: $right certos e $wrong errados em 40", right >= 26 && wrong <= 2) }
        assertEquals(30, Herald.steady(29.97f)); assertEquals(24, Herald.steady(23.976f)); assertNull(Herald.steady(33f)); assertNull(Herald.steady(27f)); assertNull(Herald.steady(null))
    }

    @Test fun `a interface do aplicativo nao e um video`() = listOf("28", "31", "34").forEach { a ->
        val f = HeraldTest::class.java.getResource("/diag/$a-h264.txt")!!.readText().split("\n§§§\n")[0]; val l = Diag.layers(f, "com.fglauncher.app"); assertEquals(a, 1, l.size)
        val painted = f.replace(Regex("""(activeBuffer=\[\s*1920x\s*10\d\d:\s*\d+,)Unknown 0x\w+]"""), "$1RGBA_8888]"); assertTrue(a, painted != f); assertTrue(a, Diag.layers(painted, "com.fglauncher.app").isEmpty())
    }
}
