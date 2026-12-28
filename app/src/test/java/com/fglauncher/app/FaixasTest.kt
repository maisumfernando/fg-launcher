package com.fglauncher.app

import com.fglauncher.app.core.SLOW
import com.fglauncher.app.core.Slices
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A pintura dos fundos em faixas: igual à de sempre numa placa boa, e sem prender a interface numa fraca. */
class FaixasTest {
    /** Pinta [h] linhas numa placa que leva [send] ms por recado e [line] ms por linha, mais [ready] para preparar o desenho. Devolve as faixas e o tempo de cada uma. */
    private fun paint(send: Double, line: Double, h: Int = 1080, ready: Long = 300): List<Pair<Int, Long>> {
        val s = Slices(h / 40 + 1); var y = 0; val out = ArrayList<Pair<Int, Long>>()
        while (y < h) { val n = minOf(s.step, h - y); val ms = (send + line * n).toLong() + if (out.isEmpty()) ready else 0; s.took(n, ms); out += n to ms; y += n }
        assertEquals(h, out.sumOf { it.first }); assertTrue(out.all { it.first in 1..h / 40 + 1 }); return out
    }

    @Test fun placaBoa() { for ((a, b) in listOf(1.0 to 0.1, 2.0 to 0.4, 5.0 to 0.6)) assertTrue("quase as mesmas quarenta faixas", paint(a, b).size <= 42) }

    @Test fun desenhoPesado() { val p = paint(5.0, 8.0); assertTrue("nenhuma faixa segura a placa: ${p.drop(1).maxOf { it.second }} ms", p.drop(4).all { it.second < SLOW * 2 }); assertTrue(p.size < 170) }

    @Test fun recadoDemorado() { assertTrue("faixas finas só somariam recados", paint(60.0, 0.5).size <= 48); assertTrue(paint(40.0, 0.2).size <= 48) }

    @Test fun pequenos() { for (h in listOf(8, 40, 90, 135, 270, 512, 576, 720)) paint(3.0, 0.5, h) }
}
