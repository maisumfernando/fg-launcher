package com.fglauncher.app

/**
 * Mede a letra de um item pintado de cor cheia, na própria imagem da tela. A letra boa tem em volta exatamente a cor do item;
 * um contorno ou uma sombra que sobrou ali muda essa cor, e é isso que atrapalha a leitura.
 */
object Tinta {
    /** [contorno] diz quanto o fundo muda em volta da letra: 1 é nada. [contraste] é o da letra com esse fundo. */
    class Letra(val texto: String, val contorno: Double, val contraste: Double) {
        val limpa get() = contorno <= 1.12 && contraste >= 4.5
        override fun toString() = "\"${texto.take(28)}\" contorno=%.2f contraste=%.1f".format(contorno, contraste)
    }

    private val part = DoubleArray(256) { val v = it / 255.0; if (v <= 0.04045) v / 12.92 else Math.pow((v + 0.055) / 1.055, 2.4) }
    fun lum(p: Int) = 0.2126 * part[p shr 16 and 255] + 0.7152 * part[p shr 8 and 255] + 0.0722 * part[p and 255]
    private fun ratio(a: Double, b: Double) = (maxOf(a, b) + 0.05) / (minOf(a, b) + 0.05)
    private fun near(a: Int, b: Int) = intArrayOf(16, 8, 0).all { Math.abs((a shr it and 255) - (b shr it and 255)) <= 16 }

    /**
     * O item, de [x0],[y0] a [x1],[y1], está pintado de uma destas cores? Olha as duas laterais, abaixo do brilho do vidro: uma
     * sombra forte perto da letra chega a manchar a borda do lado dela, e nem por isso o item deixa de ser cheio.
     */
    fun cheio(px: IntArray, w: Int, x0: Int, y0: Int, x1: Int, y1: Int, d: Float, cores: List<Int>): Boolean {
        val m = (7 * d).toInt(); if (x1 - x0 < 2 * m) return false
        return listOf(x0 + m, x1 - 1 - m).any { x -> val spots = (64..78 step 2).map { px[(y0 + (y1 - y0) * it / 100) * w + x] }; cores.any { c -> spots.count { near(it, c) } >= spots.size * 3 / 4 } }
    }

    /** Onde há letra, dentro da caixa dela: o que mais se afasta do fundo limpo da mesma linha do item. */
    fun letra(texto: String, px: IntArray, w: Int, item: IntArray, caixa: IntArray, d: Float): Letra? {
        val m = (6 * d).toInt(); val x0 = maxOf(item[0], caixa[0] - m); val x1 = minOf(item[2], caixa[2] + m); val y0 = maxOf(item[1], caixa[1]); val y1 = minOf(item[3], caixa[3])
        val cw = x1 - x0; val ch = y1 - y0; if (cw < 12 || ch < 8) return null
        // De cada lado do item sai uma amostra. Vale a que a sombra não alcançou: a mais clara, se a letra é escura, ou a mais escura.
        fun side(r: Int, x: (Int) -> Int) = (6..8).map { k -> lum(px[(y0 + r) * w + x((k * d).toInt())]) }.sorted()[1]
        val escura = lum(px[((item[1] + item[3]) / 2) * w + item[2] - 1 - (7 * d).toInt()]) > 0.3
        val clean = DoubleArray(ch) { r -> val a = side(r) { item[0] + it }; val b = side(r) { item[2] - 1 - it }; if (escura) maxOf(a, b) else minOf(a, b) }
        val l = DoubleArray(cw * ch) { i -> lum(px[(y0 + i / cw) * w + x0 + i % cw]) }
        val far = DoubleArray(l.size) { ratio(l[it], clean[it / cw]) }
        val most = far.copyOf().also { it.sort() }[(far.size * 0.992).toInt()]; if (most < 1.4) return Letra(texto, 1.0, most)
        val cut = Math.sqrt(most)
        // Letra nenhuma cobre metade da própria caixa: se cobriu, é a sombra que tomou conta.
        if (far.count { it > cut } > far.size * 0.45) return Letra(texto, 9.9, most)
        // A distância de cada ponto à letra mais próxima, em dois passes.
        val gap = IntArray(l.size) { if (far[it] > cut) 0 else 99 }
        for (i in gap.indices) { val x = i % cw; if (gap[i] == 0) continue; if (x > 0) gap[i] = minOf(gap[i], gap[i - 1] + 1); if (i >= cw) { gap[i] = minOf(gap[i], gap[i - cw] + 1); if (x > 0) gap[i] = minOf(gap[i], gap[i - cw - 1] + 1); if (x < cw - 1) gap[i] = minOf(gap[i], gap[i - cw + 1] + 1) } }
        for (i in gap.indices.reversed()) { val x = i % cw; if (gap[i] == 0) continue; if (x < cw - 1) gap[i] = minOf(gap[i], gap[i + 1] + 1); if (i + cw < gap.size) { gap[i] = minOf(gap[i], gap[i + cw] + 1); if (x > 0) gap[i] = minOf(gap[i], gap[i + cw - 1] + 1); if (x < cw - 1) gap[i] = minOf(gap[i], gap[i + cw + 1] + 1) } }
        // O anel em volta da letra, já fora do serrilhado dela.
        val a = Math.round(1.5f * d); val b = Math.round(3 * d); val ring = gap.indices.filter { gap[it] in a..b }; if (ring.size < 24) return null
        val halo = ring.map { far[it] }.sorted()[ring.size * 3 / 4]
        val ink = gap.indices.filter { gap[it] == 0 }.map { l[it] }.sorted(); val back = ring.map { l[it] }.sorted()[ring.size / 2]
        val core = if (ink[ink.size / 2] < back) ink[ink.size / 12] else ink[ink.size - 1 - ink.size / 12]
        return Letra(texto, halo, ratio(core, back))
    }

    /** O brilho médio, em cada imagem, dos pontos em volta da letra que [ultima] mostra pronta. Serve para ver a troca de cor andar. */
    fun volta(imagens: List<IntArray>, ultima: IntArray, w: Int, item: IntArray, caixa: IntArray, d: Float): List<Double> {
        val pts = ArrayList<Int>(); val r = Math.round(2 * d)
        fun ink(x: Int, y: Int) = ratio(lum(ultima[y * w + x]), lum(ultima[y * w + item[0] + (7 * d).toInt()])) > 1.8
        for (y in caixa[1] + r until caixa[3] - r step 2) for (x in caixa[0] + r until caixa[2] - r step 2) if ((-r..r).none { dy -> (-r..r).any { dx -> ink(x + dx, y + dy) } }) pts += y * w + x
        return imagens.map { im -> if (pts.isEmpty()) -1.0 else pts.sumOf { lum(im[it]) } / pts.size }
    }
}
