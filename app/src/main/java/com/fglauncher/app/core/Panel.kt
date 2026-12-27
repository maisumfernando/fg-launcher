package com.fglauncher.app.core

/** O tamanho de um bloco do painel rápido, em casas de uma grade de quatro colunas. */
enum class Span(val w: Int, val h: Int, val label: String) {
    SMALL(1, 1, k("Pequeno")),
    WIDE(2, 1, k("Largo")),
    BIG(2, 2, k("Grande")),
    FULL(4, 1, k("De ponta a ponta"));
}

/** Um bloco no lugar dele. */
data class Spot(val id: String, val col: Int, val row: Int, val span: Span)

/** As regras do painel rápido: que tamanhos cada bloco aceita, onde ele cai e para onde a seta o leva. */
object Panel {
    const val COLS = 4

    /** Barras que obedecem às setas. */
    val bars = setOf("volume", "warm", "dim")
    /** Blocos que crescem com o que têm para mostrar, e somem quando não têm nada. */
    val live = setOf("playing", "notices")
    /** O que só existe no painel, para a lista de adicionar. */
    val own = listOf("volume", "warm", "dim", "playing", "notices", "weather")

    fun sizes(id: String): List<Span> = when (id) {
        in bars -> listOf(Span.WIDE, Span.FULL)
        in live -> listOf(Span.FULL)
        "weather" -> listOf(Span.WIDE, Span.BIG, Span.FULL)
        else -> listOf(Span.SMALL, Span.WIDE, Span.BIG)
    }

    /** O tamanho de fábrica. */
    fun usual(id: String): Span = when (id) { "volume" -> Span.FULL; in live -> Span.FULL; "warm", "dim", "weather", "sleep", "bt" -> Span.WIDE; else -> Span.SMALL }

    fun sizeOf(id: String, sizes: Map<String, String>): Span = sizes[id]?.let { n -> Span.entries.firstOrNull { it.name == n } }?.takeIf { it in sizes(id) } ?: usual(id)

    /**
     * Põe cada bloco no primeiro lugar em que ele cabe, na ordem da lista. Um bloco de ponta a ponta é uma divisa: quem vem
     * depois dele nunca sobe para antes.
     */
    fun place(items: List<Pair<String, Span>>): List<Spot> {
        val out = ArrayList<Spot>(); val taken = HashSet<Int>(); var from = 0; var end = 0
        fun free(c: Int, r: Int, s: Span) = c + s.w <= COLS && (0 until s.w).all { x -> (0 until s.h).all { y -> (r + y) * COLS + c + x !in taken } }
        for ((id, s) in items) {
            if (s == Span.FULL) { out += Spot(id, 0, end, s); end++; from = end; continue }
            var r = from; var c = 0
            while (!free(c, r, s)) { c++; if (c >= COLS) { c = 0; r++ } }
            for (x in 0 until s.w) for (y in 0 until s.h) taken += (r + y) * COLS + c + x
            end = maxOf(end, r + s.h); out += Spot(id, c, r, s)
        }
        return out
    }

    /** A lista com [id] levado um passo: para os lados, troca com o vizinho da ordem; para cima e para baixo, vai para o lugar de quem está ali. */
    fun step(list: List<String>, spots: List<Spot>, id: String, dx: Int, dy: Int): List<String> {
        val me = spots.firstOrNull { it.id == id } ?: return list
        val at = list.indexOf(id); if (at < 0) return list
        if (dx != 0) { val to = at + dx; return if (to !in list.indices) list else list.toMutableList().apply { removeAt(at); add(to, id) } }
        val row = if (dy < 0) me.row - 1 else me.row + me.span.h
        val there = spots.filter { it.id != id && row in it.row until it.row + it.span.h }
        val other = there.firstOrNull { me.col in it.col until it.col + it.span.w } ?: there.minByOrNull { kotlin.math.abs(it.col - me.col) }
        val rest = list - id
        if (other == null) return if (dy < 0) list else rest + id
        val to = rest.indexOf(other.id)
        // Para baixo, passa-se por cima dele: ficar antes seria não sair do lugar.
        return rest.toMutableList().apply { add(if (dy > 0) to + 1 else to, id) }
    }
}
