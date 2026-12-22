package com.fglauncher.app

import com.fglauncher.app.camera.Sdp
import com.fglauncher.app.camera.Units
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RtpTest {
    private fun rtp(seq: Int, ts: Int, mark: Boolean, vararg body: Int) = ByteArray(12 + body.size).also {
        it[0] = 0x80.toByte(); it[1] = (96 or if (mark) 0x80 else 0).toByte(); it[2] = (seq shr 8).toByte(); it[3] = seq.toByte()
        it[4] = (ts shr 24).toByte(); it[5] = (ts shr 16).toByte(); it[6] = (ts shr 8).toByte(); it[7] = ts.toByte()
        body.forEachIndexed { i, b -> it[12 + i] = b.toByte() }
    }

    @Test fun apresentacaoSemCabecalhos() {
        val s = Sdp.read("v=0\r\nm=audio 0 RTP/AVP 8\r\na=control:trackID=1\r\nm=video 0 RTP/AVP 96\r\na=rtpmap:96 H264/90000\r\na=control:trackID=0\r\n")!!
        assertEquals("trackID=0", s.control); assertTrue(s.headers.isEmpty()); assertTrue(!s.h265)
    }

    @Test fun quadroEmPedacos() {
        val got = ArrayList<Pair<ByteArray, Boolean>>()
        val u = Units(Sdp(false, "", emptyList())) { d, k, _ -> got += d to k }
        fun send(p: ByteArray) = u.packet(p, p.size)
        send(rtp(1, 100, false, 0x67, 1, 2)); send(rtp(2, 100, false, 0x68, 3))
        send(rtp(3, 100, false, 0x7C, 0x85, 9, 9)); send(rtp(4, 100, false, 0x7C, 0x05, 8)); send(rtp(5, 100, true, 0x7C, 0x45, 7))
        send(rtp(6, 3100, true, 0x41, 5, 5))
        assertEquals(2, got.size)
        assertArrayEquals(byteArrayOf(0, 0, 0, 1, 0x67, 1, 2, 0, 0, 0, 1, 0x68, 3, 0, 0, 0, 1, 0x65, 9, 9, 8, 7), got[0].first); assertTrue(got[0].second)
        assertArrayEquals(byteArrayOf(0, 0, 0, 1, 0x41, 5, 5), got[1].first)
        // Faltou um pacote: nada sai até o próximo quadro inteiro.
        send(rtp(8, 6100, true, 0x41, 6)); send(rtp(9, 9100, true, 0x41, 6)); assertEquals(2, got.size)
        send(rtp(10, 12100, true, 0x65, 4)); assertEquals(3, got.size)
    }
}
