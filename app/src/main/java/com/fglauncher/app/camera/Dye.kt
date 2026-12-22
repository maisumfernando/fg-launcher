package com.fglauncher.app.camera

import java.nio.ByteBuffer

/**
 * Do quadro como sai do decodificador, com luz e cor separadas, para os pontos da miniatura. Quando o quadro é maior do que
 * ela, cada ponto é a média dos que cobre. Não depende do Android, para poder ser testado fora dele.
 */
internal class Dye {
    /** Um dos três planos do quadro: [row] bytes por linha e [step] bytes entre um ponto e o seguinte. */
    class Plane(val data: ByteBuffer, val row: Int, val step: Int)
    /** O pedaço do quadro que interessa: numa câmera de duas lentes, só a metade escolhida. */
    data class Cut(val x: Int, val y: Int, val w: Int, val h: Int)

    private val light = IntArray(256); private val redV = IntArray(256); private val greenU = IntArray(256); private val greenV = IntArray(256); private val blueU = IntArray(256)
    private var known = -1
    private var sums = IntArray(0); private var line = ByteArray(0); private var us = ByteArray(0); private var vs = ByteArray(0)

    /** @param full a câmera usa a escala inteira de luz, de 0 a 255; @param hd as cores seguem o padrão dos vídeos em alta definição. */
    private fun tables(full: Boolean, hd: Boolean) {
        val k = (if (full) 1 else 0) + (if (hd) 2 else 0)
        if (k == known) return
        known = k
        val gain = if (full) 224.0 / 255 else 1.0
        val m = if (hd) doubleArrayOf(458.8, -54.6, -136.4, 540.7) else doubleArrayOf(408.6, -100.3, -208.1, 516.4)
        for (i in 0..255) {
            light[i] = if (full) i shl 8 else 298 * (i - 16)
            val c = i - 128
            redV[i] = (m[0] * gain * c).toInt(); greenU[i] = (m[1] * gain * c).toInt(); greenV[i] = (m[2] * gain * c).toInt(); blueU[i] = (m[3] * gain * c).toInt()
        }
    }

    /**
     * Pinta em [out], na ordem de bytes de um bitmap do Android. Um ponto da miniatura cobre [step] por [step] pontos do quadro.
     */
    fun paint(y: Plane, u: Plane, v: Plane, cut: Cut, step: Int, full: Boolean, hd: Boolean, out: IntArray) {
        tables(full, hd)
        val w = cut.w / step; val h = cut.h / step; val wide = w * step
        if (sums.size < w) { sums = IntArray(w) }
        if (line.size < wide * y.step) line = ByteArray(wide * y.step)
        val halfW = (wide + 1) / 2 + 1
        if (us.size < halfW * u.step) us = ByteArray(halfW * u.step)
        if (vs.size < halfW * v.step) vs = ByteArray(halfW * v.step)
        val share = 65_536 / (step * step) + if (step == 1) 0 else 1
        for (oy in 0 until h) {
            java.util.Arrays.fill(sums, 0, w, 0)
            for (s in 0 until step) {
                read(y, (cut.y + oy * step + s) * y.row + cut.x * y.step, line, wide * y.step)
                var at = 0
                if (step == 1 && y.step == 1) for (x in 0 until w) sums[x] = line[x].toInt() and 255
                else if (step == 2 && y.step == 1) for (x in 0 until w) { sums[x] += (line[at].toInt() and 255) + (line[at + 1].toInt() and 255); at += 2 }
                else for (x in 0 until w) { var t = 0; for (n in 0 until step) { t += line[at].toInt() and 255; at += y.step }; sums[x] += t }
            }
            val cy = (cut.y + oy * step) / 2
            read(u, cy * u.row + cut.x / 2 * u.step, us, halfW * u.step); read(v, cy * v.row + cut.x / 2 * v.step, vs, halfW * v.step)
            var o = oy * w
            for (x in 0 until w) {
                val c = x * step / 2
                val l = light[if (step == 1) sums[x] else (sums[x] * share ushr 16).coerceAtMost(255)] + 128
                val cu = us[c * u.step].toInt() and 255; val cv = vs[c * v.step].toInt() and 255
                var r = l + redV[cv] shr 8; var g = l + greenU[cu] + greenV[cv] shr 8; var b = l + blueU[cu] shr 8
                if (r and 255 != r) r = if (r < 0) 0 else 255
                if (g and 255 != g) g = if (g < 0) 0 else 255
                if (b and 255 != b) b = if (b < 0) 0 else 255
                out[o++] = -0x1000000 or (b shl 16) or (g shl 8) or r
            }
        }
    }

    /** A última linha de um plano pode ser mais curta do que as outras. */
    private fun read(p: Plane, at: Int, to: ByteArray, n: Int) { val d = p.data; if (at >= d.limit()) return; d.position(at); d.get(to, 0, n.coerceAtMost(d.limit() - at)) }

    companion object {
        /**
         * Quantos pontos do quadro cabem em um da miniatura. Ela nunca passa de 704 de largura e não precisa ter mais pontos do
         * que o cartão mostra, [need]: numa TV de 1080p, isso é um quarto do trabalho.
         */
        fun step(w: Int, need: Int = 0): Int = maxOf(1, (w + 703) / 704, if (need > 0) w * 10 / (need * 9) else 1)

        fun cut(w: Int, h: Int, lens: com.fglauncher.app.core.Lens): Cut = when (lens) {
            com.fglauncher.app.core.Lens.TOP -> Cut(0, 0, w, h / 2)
            com.fglauncher.app.core.Lens.BOTTOM -> Cut(0, (h / 2) and 1.inv(), w, h / 2)
            com.fglauncher.app.core.Lens.LEFT -> Cut(0, 0, w / 2, h)
            com.fglauncher.app.core.Lens.RIGHT -> Cut((w / 2) and 1.inv(), 0, w / 2, h)
            com.fglauncher.app.core.Lens.BOTH -> Cut(0, 0, w, h)
        }
    }
}
