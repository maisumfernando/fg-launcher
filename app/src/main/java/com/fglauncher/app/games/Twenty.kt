package com.fglauncher.app.games

import kotlin.random.Random

/** Uma peça do 2048. [from] é a casa de onde ela veio neste lance, para o desenho deslizar; [born], se acabou de surgir. */
data class Tile(val id: Int, val value: Int, val cell: Int, val from: Int = cell, val merged: Boolean = false, val born: Boolean = false)

/**
 * As regras do 2048: as peças correm juntas para um lado, e duas iguais que se encostam viram uma só, com a soma. Cada estado é
 * imutável, e por isso desfazer é só voltar ao anterior. [gone] são as peças engolidas neste lance: ainda deslizam até a que
 * as recebeu e somem embaixo dela.
 */
class Twenty(val tiles: List<Tile>, val score: Int, private val next: Int, val gone: List<Tile> = emptyList(), val gained: Int = 0) {
    enum class Way { LEFT, RIGHT, UP, DOWN }

    val top: Int get() = tiles.maxOfOrNull { it.value } ?: 0

    /** O lance, já com a peça nova. Nulo quando nada sai do lugar: aí não conta e nenhuma peça nasce. */
    fun move(way: Way, luck: Random = Random.Default): Twenty? {
        val grid = arrayOfNulls<Tile>(16); tiles.forEach { grid[it.cell] = it }
        val out = ArrayList<Tile>(); val eaten = ArrayList<Tile>(); var gain = 0; var id = next; var moved = false
        for (line in 0..3) {
            // As casas desta fila, a partir do lado para onde tudo corre.
            val cells = IntArray(4) { i -> when (way) { Way.LEFT -> line * 4 + i; Way.RIGHT -> line * 4 + 3 - i; Way.UP -> i * 4 + line; Way.DOWN -> (3 - i) * 4 + line } }
            val row = cells.toList().mapNotNull { grid[it] }; var at = 0; var i = 0
            while (i < row.size) {
                val a = row[i]; val b = row.getOrNull(i + 1); val to = cells[at++]
                if (b != null && a.value == b.value) {
                    eaten += a.copy(cell = to, from = a.cell, merged = false, born = false); eaten += b.copy(cell = to, from = b.cell, merged = false, born = false)
                    out += Tile(id++, a.value * 2, to, to, merged = true); gain += a.value * 2; moved = true; i += 2
                } else { if (a.cell != to) moved = true; out += a.copy(cell = to, from = a.cell, merged = false, born = false); i++ }
            }
        }
        if (!moved) return null
        return Twenty(out, score + gain, id, eaten, gain).spawn(luck)
    }

    /** Uma peça nova numa casa vazia: quase sempre 2, de vez em quando 4. */
    fun spawn(luck: Random = Random.Default): Twenty {
        val free = (0..15) - tiles.map { it.cell }.toSet()
        if (free.isEmpty()) return this
        return Twenty(tiles + Tile(next, if (luck.nextInt(10) == 0) 4 else 2, free[luck.nextInt(free.size)], born = true), score, next + 1, gone, gained)
    }

    /** Não há casa vazia nem duas iguais encostadas. */
    val stuck: Boolean get() {
        if (tiles.size < 16) return false
        val v = IntArray(16); tiles.forEach { v[it.cell] = it.value }
        return (0..15).none { c -> c % 4 < 3 && v[c] == v[c + 1] || c < 12 && v[c] == v[c + 4] }
    }

    /** Este estado de volta à mesa, depois de desfazer [after]. Peças novas não podem repetir o número de nenhuma que já apareceu. */
    fun again(after: Twenty) = Twenty(tiles.map { it.copy(from = it.cell, merged = false, born = false) }, score, maxOf(next, after.next))

    fun save(): String { val v = IntArray(16); tiles.forEach { v[it.cell] = it.value }; return "$score;" + v.joinToString(",") }

    companion object {
        fun start(luck: Random = Random.Default) = Twenty(emptyList(), 0, 1).spawn(luck).spawn(luck).let { Twenty(it.tiles, 0, 3) }
        /** Lê uma partida guardada. O que não fizer sentido é descartado, e começa outra. */
        fun load(s: String): Twenty? = runCatching {
            val v = s.substringAfter(';').split(',').map { it.toInt() }
            require(v.size == 16 && v.all { it == 0 || it in 2..131_072 && it and (it - 1) == 0 } && v.any { it > 0 })
            Twenty(v.withIndex().filter { it.value > 0 }.mapIndexed { i, (c, n) -> Tile(i + 1, n, c) }, s.substringBefore(';').toInt().also { require(it >= 0) }, 17)
        }.getOrNull()
    }
}
