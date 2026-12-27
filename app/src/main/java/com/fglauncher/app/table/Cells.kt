package com.fglauncher.app.table

import kotlinx.serialization.Serializable

/**
 * Uma casa da planilha: um texto, um número, um sim ou não, ou uma conta. A conta é guardada como nos arquivos do Excel, com ponto,
 * vírgula e nomes em inglês; quem lê e escreve na tela traduz. Assim o mesmo arquivo serve em qualquer idioma.
 */
@Serializable
data class Cell(val t: String = "", val n: Double? = null, val f: String = "", val b: Boolean? = null, val s: Int = 0) {
    val empty get() = t.isEmpty() && n == null && f.isEmpty() && b == null
    fun plain(style: Int = s) = Cell(s = style)
}

/** A aparência de uma casa, num número só: negrito, itálico, alinhamento, formato, casas decimais e cor de fundo. */
object Style {
    const val BOLD = 1; const val ITALIC = 2
    fun side(s: Int) = s shr 2 and 3; fun side(s: Int, v: Int) = s and (3 shl 2).inv() or (v shl 2)
    fun shape(s: Int) = Shape.entries[s shr 4 and 7]; fun shape(s: Int, v: Shape) = s and (7 shl 4).inv() or (v.ordinal shl 4)
    /** Casas decimais, ou -1 para as que forem precisas. */
    fun digits(s: Int) = (s shr 7 and 7) - 1; fun digits(s: Int, v: Int) = s and (7 shl 7).inv() or ((v + 1).coerceIn(0, 7) shl 7)
    fun fill(s: Int) = s shr 10 and 7; fun fill(s: Int, v: Int) = s and (7 shl 10).inv() or (v shl 10)
}

enum class Shape { AUTO, NUMBER, MONEY, PERCENT, DATE, TIME, BOTH, TEXT }

/** O lugar de uma casa. A linha e a coluna contam do zero; para a pessoa, "A1". */
object Spot {
    const val COLS = 702; const val ROWS = 20_000
    fun key(r: Int, c: Int) = r * 1_000 + c
    fun row(k: Int) = k / 1_000; fun col(k: Int) = k % 1_000
    fun letters(c: Int): String { var n = c; val b = StringBuilder(); while (n >= 0) { b.insert(0, 'A' + n % 26); n = n / 26 - 1 }; return b.toString() }
    fun column(s: String): Int { var n = 0; for (ch in s) { val u = ch.uppercaseChar(); if (u !in 'A'..'Z') return -1; n = n * 26 + (u - 'A' + 1) }; return n - 1 }
    fun name(r: Int, c: Int) = letters(c) + (r + 1)
    fun of(s: String): Int? { val i = s.indexOfFirst(Char::isDigit); if (i < 1) return null; val c = column(s.take(i)); val r = (s.drop(i).toIntOrNull() ?: return null) - 1; return if (c in 0 until COLS && r in 0 until ROWS) key(r, c) else null }
}

/** Um retângulo de casas. */
data class Block(val r1: Int, val c1: Int, val r2: Int, val c2: Int) {
    val rows get() = r2 - r1 + 1; val cols get() = c2 - c1 + 1; val one get() = r1 == r2 && c1 == c2
    fun has(r: Int, c: Int) = r in r1..r2 && c in c1..c2
    val name get() = if (one) Spot.name(r1, c1) else Spot.name(r1, c1) + ":" + Spot.name(r2, c2)
    companion object { fun of(a: Int, b: Int, c: Int, d: Int) = Block(minOf(a, c), minOf(b, d), maxOf(a, c), maxOf(b, d)) }
}

/** Uma folha: as casas preenchidas e a largura das colunas que a pessoa mudou. */
class Table(var name: String) {
    val cells = HashMap<Int, Cell>()
    val wide = HashMap<Int, Int>()
    private var last = -1 to -1; private var known = false

    operator fun get(r: Int, c: Int): Cell? = cells[Spot.key(r, c)]
    operator fun set(r: Int, c: Int, x: Cell?) = put(Spot.key(r, c), x)
    fun put(k: Int, x: Cell?) { if (x == null || x.empty && x.s == 0) cells.remove(k) else cells[k] = x; known = false }

    /** Uma cópia para guardar ou exportar enquanto a pessoa continua a escrever. */
    fun twin() = Table(name).also { it.cells.putAll(cells); it.wide.putAll(wide) }

    private fun ends(): Pair<Int, Int> { if (!known) { var r = -1; var c = -1; for ((k, x) in cells) if (!x.empty) { r = maxOf(r, Spot.row(k)); c = maxOf(c, Spot.col(k)) }; last = r to c; known = true }; return last }
    /** Quantas linhas e colunas têm alguma coisa. */
    val rows get() = ends().first + 1
    val cols get() = ends().second + 1
}

/** A planilha inteira, com uma ou mais folhas. */
class Book(val tables: ArrayList<Table> = arrayListOf(Table("1"))) {
    /** Ao ler um arquivo de outro programa, algo dele ficou de fora: gráficos, imagens, casas mescladas. */
    var lost = false
    fun twin() = Book(ArrayList(tables.map { it.twin() }))
    fun find(name: String) = tables.firstOrNull { it.name.equals(name, true) }

    @Serializable class Leaf(val name: String, val cells: Map<String, Cell> = emptyMap(), val wide: Map<Int, Int> = emptyMap())
    fun leaves() = tables.map { t -> Leaf(t.name, t.cells.entries.sortedBy { it.key }.associate { (k, x) -> Spot.name(Spot.row(k), Spot.col(k)) to x }, t.wide.toMap()) }
    companion object { fun of(l: List<Leaf>) = Book(ArrayList(l.map { x -> Table(x.name).apply { x.cells.forEach { (n, c) -> Spot.of(n)?.let { put(it, c) } }; wide.putAll(x.wide) } }).also { if (it.isEmpty()) it += Table("1") }) }
}
