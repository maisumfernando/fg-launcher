package com.fglauncher.app.desk

import kotlinx.serialization.Serializable

/**
 * Algo na área de trabalho: um ícone, uma pasta ou um widget. [what] diz o que é, com os mesmos nomes da barra ("browser",
 * "app:…", "web:…"), mais "file:…", "folder" e "w:…". O lugar é contado em casas, e não em pontos: assim tudo continua
 * alinhado quando muda o tamanho dos ícones ou da tela.
 */
@Serializable
data class Piece(val id: Int, val what: String, val x: Int, val y: Int, val w: Int = 1, val h: Int = 1, val name: String = "", val inside: List<String> = emptyList(), val look: Int = 0, val data: String = "") {
    val widget get() = what.startsWith("w:")
    val folder get() = what == "folder"
    fun hits(o: Piece) = x < o.x + o.w && o.x < x + w && y < o.y + o.h && o.y < y + h
    fun has(cx: Int, cy: Int) = cx in x until x + w && cy in y until y + h
}

/** As contas da área de trabalho: achar casa vaga, mover, juntar em pasta. Sem tela, para ser conferido por testes. */
object Grid {
    fun next(all: List<Piece>) = (all.maxOfOrNull { it.id } ?: 0) + 1

    private fun fits(p: Piece, others: List<Piece>, cols: Int, rows: Int) = p.x >= 0 && p.y >= 0 && p.x + p.w <= cols && p.y + p.h <= rows && others.none { it.id != p.id && it.hits(p) }

    /** A primeira casa vaga, de cima para baixo e da esquerda para a direita, como no Windows. Nula se não couber. */
    fun free(all: List<Piece>, w: Int, h: Int, cols: Int, rows: Int): Pair<Int, Int>? {
        for (x in 0..cols - w) for (y in 0..rows - h) if (fits(Piece(-1, "", x, y, w, h), all, cols, rows)) return x to y
        return null
    }

    fun put(all: List<Piece>, p: Piece, cols: Int, rows: Int): List<Piece>? { val (x, y) = free(all, p.w, p.h, cols, rows) ?: return null; return all + p.copy(id = next(all), x = x, y = y) }

    /**
     * Leva uma peça a outra casa. Sobre um ícone, os dois viram pasta; sobre uma pasta, entra nela. Se a casa é de um widget
     * ou não cabe, quem estava ali procura a casa vaga mais próxima; sem nenhuma, nada muda.
     */
    fun move(all: List<Piece>, id: Int, x: Int, y: Int, cols: Int, rows: Int, join: Boolean = true): List<Piece> {
        val p = all.firstOrNull { it.id == id } ?: return all
        val to = p.copy(x = x.coerceIn(0, (cols - p.w).coerceAtLeast(0)), y = y.coerceIn(0, (rows - p.h).coerceAtLeast(0)))
        val there = all.filter { it.id != id && it.hits(to) }
        if (there.isEmpty()) return all.map { if (it.id == id) to else it }
        val one = there.singleOrNull()
        if (join && one != null && !p.widget && !p.folder && !one.widget) return if (one.folder) all.filter { it.id != id }.map { if (it.id == one.id) it.copy(inside = (it.inside - p.what) + p.what) else it }
            else if (one.what == p.what) all.filter { it.id != id }
            else all.filter { it.id != id && it.id != one.id } + Piece(next(all), "folder", one.x, one.y, inside = listOf(one.what, p.what))
        var now = all.filter { it.id != id } + to
        for (t in there) {
            val rest = now.filter { it.id != t.id }
            var best: Pair<Int, Int>? = null; var far = Int.MAX_VALUE
            for (cx in 0..cols - t.w) for (cy in 0..rows - t.h) { val d = (cx - t.x) * (cx - t.x) + (cy - t.y) * (cy - t.y); if (d < far && fits(t.copy(x = cx, y = cy), rest, cols, rows)) { best = cx to cy; far = d } }
            val b = best ?: return all
            now = rest + t.copy(x = b.first, y = b.second)
        }
        return now
    }

    fun grow(all: List<Piece>, id: Int, w: Int, h: Int, cols: Int, rows: Int): List<Piece> { val p = all.firstOrNull { it.id == id } ?: return all; val n = p.copy(w = w.coerceIn(1, cols), h = h.coerceIn(1, rows)).let { it.copy(x = it.x.coerceAtMost(cols - it.w), y = it.y.coerceAtMost(rows - it.h)) }; return move(all.map { if (it.id == id) n else it }, id, n.x, n.y, cols, rows, join = false) }

    /** Tira um ícone da pasta e o põe na mesa. Uma pasta com um ícone só volta a ser esse ícone. */
    fun takeOut(all: List<Piece>, id: Int, what: String, cols: Int, rows: Int): List<Piece> {
        val f = all.firstOrNull { it.id == id && it.folder } ?: return all
        val left = f.inside - what
        val now = all.mapNotNull { if (it.id != id) it else if (left.isEmpty()) null else if (left.size == 1) it.copy(what = left[0], inside = emptyList(), name = "") else it.copy(inside = left) }
        return put(now, Piece(0, what, 0, 0), cols, rows) ?: all
    }

    /** Traz para dentro o que ficou de fora quando a tela ou os ícones mudaram de tamanho. Nada se perde: o que não cabe fica guardado. */
    fun fit(all: List<Piece>, cols: Int, rows: Int): List<Piece> {
        val done = ArrayList<Piece>(); val late = ArrayList<Piece>()
        for (p in all) { val q = p.copy(w = p.w.coerceAtMost(cols), h = p.h.coerceAtMost(rows)); if (fits(q, done, cols, rows)) done += q else late += q }
        for (p in late) { val (x, y) = free(done, p.w, p.h, cols, rows) ?: continue; done += p.copy(x = x, y = y) }
        return done
    }

    /** Põe tudo em ordem: widgets onde estão, ícones em colunas a partir da esquerda. */
    fun tidy(all: List<Piece>, cols: Int, rows: Int, by: (Piece) -> String): List<Piece> {
        val done = ArrayList(all.filter { it.widget })
        for (p in all.filter { !it.widget }.sortedWith(compareBy({ !it.folder }, { by(it) }))) { val (x, y) = free(done, 1, 1, cols, rows) ?: return all; done += p.copy(x = x, y = y) }
        return done
    }
}
