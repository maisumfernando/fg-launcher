package com.fglauncher.app.games

import kotlin.random.Random

/** Uma peça de ladrilhos: as casas que ocupa, a partir do canto de cima à esquerda, e a cor, de 1 a [Floor.COLORS]. */
class Piece(val shape: Int, val turn: Int, val color: Int) {
    val cells: List<Pair<Int, Int>> = Floor.shape(shape, turn)
    val width = cells.maxOf { it.first } + 1
    val height = cells.maxOf { it.second } + 1
    fun turned() = Piece(shape, (turn + 1) % 4, color)
}

/**
 * Ladrilhos: um piso de oito por oito e três peças na mão. A pessoa gira e assenta cada uma onde quiser, sem relógio e sem nada
 * caindo. Fileira ou coluna completa fica pronta e libera o espaço. De uma cor só, vale o triplo. Quando nada cabe, dá para
 * trocar as três peças, e trocas novas se ganham completando fileiras.
 */
class Floor(val cells: IntArray, val hand: List<Piece?>, val score: Int, val lines: Int, val swaps: Int, val streak: Int = 0) {
    /** O que um assentamento fez: as casas que ficaram prontas, os pontos e quantas fileiras saíram de uma cor só. */
    class Done(val floor: Floor, val cleared: List<Int>, val colors: IntArray, val gained: Int, val rows: Int, val pure: Int, val swap: Boolean)

    fun at(x: Int, y: Int) = cells[y * SIZE + x]
    fun fits(p: Piece, x: Int, y: Int) = p.cells.all { (cx, cy) -> val a = x + cx; val b = y + cy; a in 0 until SIZE && b in 0 until SIZE && cells[b * SIZE + a] == 0 }
    fun anywhere(p: Piece) = (0..3).any { r -> val q = Piece(p.shape, r, p.color); (0..SIZE - q.height).any { y -> (0..SIZE - q.width).any { x -> fits(q, x, y) } } }
    /** Nenhuma peça da mão cabe, nem girada. */
    val blocked: Boolean get() = hand.filterNotNull().none(::anywhere)
    val over: Boolean get() = blocked && swaps == 0

    /** As fileiras e colunas que ficariam prontas com a peça ali: servem de aviso antes de assentar. */
    fun closing(p: Piece, x: Int, y: Int): Pair<List<Int>, List<Int>> {
        val v = cells.copyOf(); p.cells.forEach { (a, b) -> v[(y + b) * SIZE + x + a] = p.color }
        return (0 until SIZE).filter { r -> (0 until SIZE).all { v[r * SIZE + it] != 0 } } to (0 until SIZE).filter { c -> (0 until SIZE).all { v[it * SIZE + c] != 0 } }
    }

    fun place(slot: Int, x: Int, y: Int, luck: Random = Random.Default): Done? {
        val p = hand[slot] ?: return null
        if (!fits(p, x, y)) return null
        val v = cells.copyOf(); p.cells.forEach { (a, b) -> v[(y + b) * SIZE + x + a] = p.color }
        val (rows, cols) = closing(p, x, y)
        val sets = rows.map { r -> List(SIZE) { r * SIZE + it } } + cols.map { c -> List(SIZE) { it * SIZE + c } }
        val pure = sets.count { s -> s.all { v[it] == v[s[0]] } }
        val n = sets.size; val run = if (n > 0) streak + 1 else 0
        // Fechar duas de uma vez vale mais que duas em separado, e fechar em lances seguidos vale um pouco mais a cada vez.
        val gained = p.cells.size + 10 * n * (n + 1) / 2 + 20 * pure + (if (run > 1) 5 * (run - 1) else 0)
        val gone = sets.flatten().distinct(); val colors = IntArray(gone.size) { v[gone[it]] }
        gone.forEach { v[it] = 0 }
        val total = lines + n; val swap = total / EVERY > lines / EVERY && swaps < MOST
        val left = hand.toMutableList().also { it[slot] = null }
        return Done(Floor(v, if (left.all { it == null }) deal(v, luck) else left, score + gained, total, swaps + (if (swap) 1 else 0), run), gone, colors, gained, n, pure, swap)
    }

    fun swap(luck: Random = Random.Default): Floor? = if (swaps <= 0) null else Floor(cells, deal(cells, luck), score, lines, swaps - 1, 0)

    fun turn(slot: Int) = Floor(cells, hand.mapIndexed { i, p -> if (i == slot) p?.turned() else p }, score, lines, swaps, streak)

    /** O lugar livre mais perto de um ponto, para a peça já chegar num canto onde cabe. */
    fun near(p: Piece, x: Int, y: Int): Pair<Int, Int>? = (0..SIZE - p.height).flatMap { b -> (0..SIZE - p.width).map { a -> a to b } }.filter { (a, b) -> fits(p, a, b) }.minByOrNull { (a, b) -> (a - x) * (a - x) + (b - y) * (b - y) }

    fun save() = listOf(score, lines, swaps, streak).joinToString(",") + ";" + cells.joinToString("") + ";" + hand.joinToString(",") { if (it == null) "-" else "${it.shape}.${it.turn}.${it.color}" }

    companion object {
        const val SIZE = 8
        const val COLORS = 5
        const val EVERY = 6
        const val MOST = 3

        /** Os formatos, do menor ao maior. O segundo número é o quanto cada um aparece. */
        private val SHAPES: List<Pair<List<Pair<Int, Int>>, Int>> = listOf(
            "x" to 3, "xx" to 5, "xxx" to 6, "x./xx" to 7, "x./.x" to 3, "xx/xx" to 6, "x../xxx" to 5, "..x/xxx" to 5, "xxxx" to 3,
            ".x./xxx/.x." to 2, "x../x../xxx" to 3, "x.x/xxx" to 3, "xxx/xxx" to 3, "x../.x./..x" to 2, "xx/.x" to 3,
        ).map { (s, n) -> s.split('/').flatMapIndexed { y, r -> r.mapIndexedNotNull { x, c -> if (c == 'x') x to y else null } } to n }
        val shapes get() = SHAPES.size

        fun shape(i: Int, turn: Int): List<Pair<Int, Int>> {
            var s = SHAPES[i].first
            repeat(turn) { val h = s.maxOf { it.second }; s = s.map { (x, y) -> h - y to x } }
            return s
        }

        private fun pick(luck: Random): Piece { var n = luck.nextInt(SHAPES.sumOf { it.second }); val i = SHAPES.indexOfFirst { n -= it.second; n < 0 }; return Piece(i, luck.nextInt(4), 1 + luck.nextInt(COLORS)) }

        /** Três peças, com a promessa de que ao menos uma cabe, enquanto houver no piso lugar para alguma. */
        private fun deal(cells: IntArray, luck: Random): List<Piece> {
            val probe = Floor(cells, emptyList(), 0, 0, 0)
            repeat(60) { val h = List(3) { pick(luck) }; if (h.any(probe::anywhere)) return h }
            return List(3) { i -> if (i == 0) Piece(0, 0, 1 + luck.nextInt(COLORS)) else pick(luck) }
        }

        fun start(luck: Random = Random.Default): Floor { val v = IntArray(SIZE * SIZE); return Floor(v, deal(v, luck), 0, 0, 1) }

        fun load(s: String): Floor? = runCatching {
            val (n, v, h) = s.split(';'); val (score, lines, swaps, streak) = n.split(',').map { it.toInt() }
            require(v.length == SIZE * SIZE && v.all { it.digitToInt() in 0..COLORS } && score >= 0 && swaps in 0..MOST)
            val hand = h.split(',').map { if (it == "-") null else it.split('.').map(String::toInt).let { (a, b, c) -> require(a in SHAPES.indices && b in 0..3 && c in 1..COLORS); Piece(a, b, c) } }
            require(hand.size == 3 && hand.any { it != null })
            Floor(IntArray(v.length) { v[it].digitToInt() }, hand, score, lines, swaps, streak)
        }.getOrNull()
    }
}
