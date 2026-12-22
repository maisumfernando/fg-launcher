package com.fglauncher.app

import com.fglauncher.app.camera.Dye
import com.fglauncher.app.camera.Lag
import com.fglauncher.app.camera.RtpSession
import com.fglauncher.app.core.Camera
import com.fglauncher.app.core.Config
import com.fglauncher.app.core.Lens
import com.fglauncher.app.core.Store
import com.fglauncher.app.ui.stamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.ByteBuffer
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.math.abs

/** As contas das câmeras na tela inicial que não dependem do Android. */
class CamerasTest {
    private fun plane(w: Int, h: Int, step: Int = 1, row: Int = w * step, v: (Int, Int) -> Int) = Dye.Plane(ByteBuffer.allocateDirect(row * h).also { b -> for (y in 0 until h) for (x in 0 until w) b.put(y * row + x * step, v(x, y).toByte()) }, row, step)
    private fun rgb(p: Int) = Triple(p and 255, p shr 8 and 255, p shr 16 and 255)
    private fun near(want: Triple<Int, Int, Int>, got: Triple<Int, Int, Int>) = assertTrue("$want e veio $got", abs(want.first - got.first) <= 3 && abs(want.second - got.second) <= 3 && abs(want.third - got.third) <= 3)

    @Test fun coresDaCamera() {
        // Branco, preto, vermelho e azul puros, na escala que as câmeras usam.
        val cases = listOf(listOf(235, 128, 128) to Triple(255, 255, 255), listOf(16, 128, 128) to Triple(0, 0, 0), listOf(81, 90, 240) to Triple(255, 0, 0), listOf(41, 240, 110) to Triple(0, 0, 255))
        for ((yuv, want) in cases) {
            val out = IntArray(8 * 4)
            Dye().paint(plane(8, 4) { _, _ -> yuv[0] }, plane(4, 2) { _, _ -> yuv[1] }, plane(4, 2) { _, _ -> yuv[2] }, Dye.Cut(0, 0, 8, 4), 1, false, false, out)
            out.forEach { near(want, rgb(it)); assertEquals(255, it ushr 24) }
        }
        // Na escala inteira, 255 já é branco, e 235 ainda é cinza.
        val out = IntArray(8); val gray = plane(4, 1) { _, _ -> 128 }
        Dye().paint(plane(8, 1) { x, _ -> if (x < 4) 255 else 235 }, gray, gray, Dye.Cut(0, 0, 8, 1), 1, true, false, out); near(Triple(255, 255, 255), rgb(out[0])); near(Triple(235, 235, 235), rgb(out[7]))
    }

    @Test fun miniaturaMenorQueOQuadro() {
        // Um xadrez de pontos vira o cinza do meio, e não uma das duas cores. As cores vêm intercaladas, como em muitos aparelhos.
        val out = IntArray(4 * 2); val gray = plane(4, 2, step = 2, row = 10) { _, _ -> 128 }
        Dye().paint(plane(8, 4, row = 12) { x, y -> if ((x + y) % 2 == 0) 235 else 16 }, gray, gray, Dye.Cut(0, 0, 8, 4), 2, false, false, out)
        out.forEach { near(Triple(127, 127, 127), rgb(it)) }
        assertEquals(1, Dye.step(640)); assertEquals(1, Dye.step(704)); assertEquals(2, Dye.step(1280)); assertEquals(3, Dye.step(1920)); assertEquals(4, Dye.step(2560))
        // Não mais pontos do que o cartão mostra: 334 de largura numa TV de 1080p, 668 numa de 4K.
        assertEquals(2, Dye.step(640, 334)); assertEquals(1, Dye.step(640, 668)); assertEquals(4, Dye.step(1280, 334)); assertEquals(1, Dye.step(352, 334))
    }

    @Test fun soALenteEscolhida() {
        assertEquals(Dye.Cut(0, 0, 640, 360), Dye.cut(640, 720, Lens.TOP)); assertEquals(Dye.Cut(0, 360, 640, 360), Dye.cut(640, 720, Lens.BOTTOM)); assertEquals(Dye.Cut(640, 0, 640, 360), Dye.cut(1280, 360, Lens.RIGHT)); assertEquals(Dye.Cut(0, 0, 640, 720), Dye.cut(640, 720, Lens.BOTH))
        val y = plane(4, 8) { _, r -> if (r < 4) 16 else 235 }; val gray = plane(2, 4) { _, _ -> 128 }; val out = IntArray(16)
        Dye().paint(y, gray, gray, Dye.cut(4, 8, Lens.BOTTOM), 1, false, false, out); out.forEach { near(Triple(255, 255, 255), rgb(it)) }
        Dye().paint(y, gray, gray, Dye.cut(4, 8, Lens.TOP), 1, false, false, out); out.forEach { near(Triple(0, 0, 0), rgb(it)) }
    }

    @Test fun atrasoPulaParaOQuadroInteiro() {
        var now = 0L; val l = Lag { now }
        fun put(t: Long, wall: Long, key: Boolean = false): Boolean { now = wall; return l.keep(t * 1_000, key) }
        for (i in 0..20) assertTrue(put(i * 66L, i * 66L))
        // O processador travou: dois segundos de atraso. Nada até o próximo quadro inteiro, e só quando o atraso se desfaz.
        assertFalse(put(1_400, 3_500)); assertFalse(put(1_460, 3_510)); assertFalse(put(1_500, 3_520, key = true)); assertEquals(1, l.falls)
        assertTrue(put(3_500, 3_600, key = true)); assertTrue(put(3_560, 3_660))
        // Uma câmera com o relógio atrasado para sempre: depois de um tempo, a conta recomeça e a imagem volta.
        assertFalse(put(3_600, 9_000)); assertFalse(put(3_700, 10_000, key = true)); assertTrue(put(7_200, 13_100, key = true)); assertTrue(put(7_300, 13_200)); assertEquals(1, l.falls)
    }

    @Test fun favoritosComCameras() {
        val c = Config(favorites = listOf("app.um", "app.dois"), cameras = listOf(Camera("a1", "Garagem", "tapo"), Camera("b2", "Quintal", "tapo")))
        val on = c.starred("a1", true).starred("b2", true)
        assertEquals(listOf("app.um", "app.dois", "cam:a1", "cam:b2"), on.favorites); assertEquals(listOf("app.um", "app.dois"), on.favoriteApps)
        assertEquals("Garagem", on.cameraOf("cam:a1")?.name); assertEquals(null, on.cameraOf("app.um")); assertEquals(null, on.cameraOf("cam:zz"))
        assertEquals("duas vezes não repete", on.favorites, on.starred("b2", true).favorites); assertEquals(listOf("app.um", "app.dois", "cam:b2"), on.starred("a1", false).favorites)
        val gone = on.without("a1"); assertEquals(listOf("app.um", "app.dois", "cam:b2"), gone.favorites); assertEquals(1, gone.cameras.size)
        // Uma configuração antiga, sem câmera nos favoritos e sem o ajuste novo, continua valendo; a nova vai e volta inteira.
        val old = Store.json.decodeFromString(Config.serializer(), """{"favorites":["app.um"],"cameras":[{"id":"a1","name":"Garagem","brand":"tapo"}]}""").current()
        assertEquals(listOf("app.um"), old.favorites); assertTrue(old.cameraLive)
        assertEquals(on.copy(cameraLive = false), Store.json.decodeFromString(Config.serializer(), Store.json.encodeToString(Config.serializer(), on.copy(cameraLive = false))))
    }

    @Test fun horaDaImagem() {
        val pt = Locale.forLanguageTag("pt-BR")
        fun at(d: Int, h: Int, m: Int, s: Int = 7) = Calendar.getInstance().apply { clear(); set(2026, Calendar.DECEMBER, d, h, m, s) }.timeInMillis
        assertEquals("14:32", stamp(at(22, 14, 32), at(22, 18, 0), true, false, pt)); assertEquals("14:32:07", stamp(at(22, 14, 32), at(22, 18, 0), true, true, pt))
        assertTrue(stamp(at(21, 23, 59), at(22, 0, 1), true, false, pt).startsWith("21/12"))
    }

    /** As câmeras baratas aceitam uma pessoa por vez: sem o aviso de saída, a vaga fica presa, e a tela cheia não abre depois da miniatura. */
    @Test fun avisaACameraAoSair() = repeat(12) {
        val said = LinkedBlockingQueue<String>()
        ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { server ->
            thread(isDaemon = true) {
                val c = server.accept(); val r = c.getInputStream().bufferedReader(Charsets.ISO_8859_1); val o = c.getOutputStream()
                runCatching {
                    while (true) {
                        val m = (r.readLine() ?: break).substringBefore(' '); var seq = ""
                        while (true) { val l = r.readLine() ?: break; if (l.isEmpty()) break; if (l.startsWith("CSeq")) seq = l }
                        said.put(m)
                        val body = if (m == "DESCRIBE") "v=0\r\nm=video 0 RTP/AVP 96\r\na=rtpmap:96 H264/90000\r\na=control:track1\r\n" else ""
                        synchronized(o) { o.write("RTSP/1.0 200 OK\r\n$seq\r\nSession: 9;timeout=60\r\nContent-Length: ${body.length}\r\n\r\n$body".toByteArray()); o.flush() }
                        if (m == "PLAY") thread(isDaemon = true) { runCatching { while (true) { synchronized(o) { o.write(byteArrayOf(36, 0, 0, 13, -128, 96, 0, 1, 0, 0, 0, 0, 0, 0, 0, 1, 9)); o.flush() }; Thread.sleep(2) } } }
                    }
                }
                said.put("fechou")
            }
            val s = RtpSession("rtsp://127.0.0.1:${server.localPort}/onvif1", false, {}, { _, _, _ -> }); val run = thread(isDaemon = true) { runCatching { s.run() } }
            assertEquals(listOf("OPTIONS", "DESCRIBE", "SETUP", "PLAY"), List(4) { said.poll(5, TimeUnit.SECONDS) })
            Thread.sleep(20); s.leave(); run.join(5_000)
            assertEquals("avisa antes de fechar", listOf("TEARDOWN", "fechou"), List(2) { said.poll(5, TimeUnit.SECONDS) })
        }
    }
}
