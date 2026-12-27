package com.fglauncher.app.table

import java.text.DateFormatSymbols
import java.util.Locale

/** O que foi copiado de uma planilha, com as contas e a aparência. O texto é o que os outros programas recebem. */
class Copied(val table: Table, val at: Block, val cells: List<List<Cell?>>, val text: String, val cut: Boolean)

/** O que a pessoa faz com a planilha, e o caminho de volta de cada passo. */
class Work(val book: Book, private val tongue: Tongue, private val locale: Locale) {
    val calc = Calc(book, tongue)

    // ---- Fazer, desfazer e refazer ----

    private class Face(val tables: List<Table>, val names: List<String>, val wide: List<Map<Int, Int>>) { fun same(o: Face) = tables == o.tables && names == o.names && wide == o.wide }
    private class Step(val was: Face, val now: Face, val before: Map<Table, Map<Int, Cell?>>, val after: Map<Table, Map<Int, Cell?>>)
    private var going: HashMap<Table, HashMap<Int, Cell?>>? = null
    private val past = ArrayDeque<Step>(); private val next = ArrayDeque<Step>()
    val canUndo get() = past.isNotEmpty(); val canRedo get() = next.isNotEmpty()

    private fun face() = Face(book.tables.toList(), book.tables.map { it.name }, book.tables.map { HashMap(it.wide) })

    /** Muda uma casa, lembrando o que havia nela. Só vale dentro de [act]. */
    fun put(t: Table, k: Int, x: Cell?) { val r = Spot.row(k); if (r !in 0 until Spot.ROWS || Spot.col(k) !in 0 until Spot.COLS) return; going!!.getOrPut(t) { HashMap() }.let { if (k !in it) it[k] = t.cells[k] }; t.put(k, x) }

    /** Um passo inteiro: tudo o que mudar aqui dentro volta de uma vez só. */
    fun <R> act(f: () -> R): R {
        if (going != null) return f()
        val was = face(); val g = HashMap<Table, HashMap<Int, Cell?>>(); going = g
        try { return f() } finally {
            going = null; val now = face(); g.values.forEach { m -> m.keys.toList().forEach { k -> val t = g.entries.first { it.value === m }.key; if (t.cells[k] == m[k]) m.remove(k) } }
            if (g.values.any { it.isNotEmpty() } || !was.same(now)) { past += Step(was, now, g, g.mapValues { (t, m) -> m.keys.associateWith { t.cells[it] } }); next.clear(); while (past.size > 100 || past.size > 1 && past.sumOf { s -> s.before.values.sumOf { it.size } } > 300_000) past.removeFirst() }
            calc.clear()
        }
    }

    private fun go(face: Face, cells: Map<Table, Map<Int, Cell?>>): Pair<Int, Block>? {
        book.tables.clear(); book.tables += face.tables; face.tables.forEachIndexed { i, t -> t.name = face.names[i]; t.wide.clear(); t.wide.putAll(face.wide[i]) }
        cells.forEach { (t, m) -> m.forEach { (k, x) -> t.put(k, x) } }; calc.clear()
        val (t, m) = cells.entries.firstOrNull { it.value.isNotEmpty() && it.key in book.tables } ?: return null
        return book.tables.indexOf(t) to Block(m.keys.minOf(Spot::row), m.keys.minOf(Spot::col), m.keys.maxOf(Spot::row), m.keys.maxOf(Spot::col))
    }
    /** Devolve a folha e o pedaço que mudaram, para a tela ir até lá. */
    fun undo(): Pair<Int, Block>? { val s = past.removeLastOrNull() ?: return null; next += s; return go(s.was, s.before) }
    fun redo(): Pair<Int, Block>? { val s = next.removeLastOrNull() ?: return null; past += s; return go(s.now, s.after) }

    // ---- Casas ----

    fun type(t: Table, r: Int, c: Int, raw: String) = act { put(t, Spot.key(r, c), typed(t, raw, t[r, c]?.s ?: 0)) }
    private fun typed(t: Table, raw: String, was: Int) = dress(t, Look.typed(raw, was, tongue, locale))

    /** Uma conta numa casa sem formato nasce com o das casas que ela usa: a soma de reais sai em reais, e o dia de hoje, em data. */
    private fun dress(t: Table, x: Cell): Cell {
        if (x.f.isEmpty() || Style.shape(x.s) != Shape.AUTO || Style.digits(x.s) >= 0) return x
        val k = try { kin(t, Formula.parse(x.f)) } catch (_: Formula.Odd) { 0 }
        return if (k == 0) x else x.copy(s = Style.digits(Style.shape(x.s, Style.shape(k)), Style.digits(k)))
    }
    private fun only(shape: Shape, digits: Int = -1) = Style.digits(Style.shape(0, shape), digits)
    private fun kin(t: Table, n: Formula.Node): Int {
        fun at(sheet: String?, r: Int, c: Int): Int { val s = (if (sheet == null) t else book.find(sheet))?.get(r, c)?.s ?: 0; return if (Style.shape(s) == Shape.AUTO && Style.digits(s) < 0 || Style.shape(s) == Shape.TEXT) 0 else only(Style.shape(s), Style.digits(s)) }
        fun arg(a: List<Formula.Node>, vararg i: Int): Int = i.toList().firstNotNullOfOrNull { a.getOrNull(it)?.let { x -> kin(t, x) }?.takeIf { x -> x != 0 } } ?: 0
        fun day(s: Int) = Style.shape(s).let { it == Shape.DATE || it == Shape.BOTH }
        return when (n) {
            is Formula.At -> at(n.sheet, n.r, n.c)
            // Uma coluna com números soltos e valores em reais soma em reais.
            is Formula.Span -> { var first = 0; for (r in n.r1..minOf(n.r2, n.r1 + 30)) for (c in n.c1..minOf(n.c2, n.c1 + 30)) at(n.sheet, r, c).let { if (Style.shape(it) == Shape.MONEY) return it; if (first == 0) first = it }; first }
            is Formula.Neg -> kin(t, n.a); is Formula.Part -> only(Shape.PERCENT)
            is Formula.Bin -> { val a = kin(t, n.a); val b = kin(t, n.b); val x = Style.shape(a); val y = Style.shape(b)
                when (n.op) {
                    // Uma data menos outra é uma quantidade de dias.
                    "+", "-" -> if (day(a) && day(b)) 0 else if (day(a)) a else if (day(b)) b else if (x == Shape.MONEY) a else if (y == Shape.MONEY) b else if (x == Shape.PERCENT && y != x || y == Shape.PERCENT && x != y) (if (x == Shape.PERCENT) b else a) else if (a != 0) a else b
                    "*" -> if (x == Shape.MONEY) a else if (y == Shape.MONEY) b else if (x == Shape.NUMBER) a else if (y == Shape.NUMBER) b else 0
                    "/" -> if (x == Shape.MONEY && y != Shape.MONEY || x == Shape.NUMBER && y != Shape.MONEY) a else 0
                    else -> 0
                } }
            is Formula.Call -> when (n.name) {
                "TODAY", "DATE", "EDATE", "EOMONTH", "DATEVALUE" -> only(Shape.DATE); "NOW" -> only(Shape.BOTH); "TIME" -> only(Shape.TIME); "PMT", "PV", "FV" -> only(Shape.MONEY)
                "SUM", "AVERAGE", "MIN", "MAX", "MEDIAN", "ABS", "ROUND", "ROUNDUP", "ROUNDDOWN", "LARGE", "SMALL", "IFERROR", "SUMIFS", "AVERAGEIFS", "MINIFS", "MAXIFS", "INDEX" -> arg(n.args, 0)
                "IF" -> arg(n.args, 1, 2); "SUBTOTAL" -> arg(n.args, 1); "SUMIF", "AVERAGEIF" -> if (n.args.size > 2) arg(n.args, 2) else arg(n.args, 0); "XLOOKUP" -> arg(n.args, 2)
                "VLOOKUP" -> { val z = n.args.getOrNull(1) as? Formula.Span; val k = ((n.args.getOrNull(2) as? Formula.Lit)?.v as? Double)?.toInt() ?: 0; if (z == null || k < 1 || z.c1 + k - 1 > z.c2) 0 else kin(t, Formula.Span(z.sheet, z.r1, z.c1 + k - 1, z.r2, z.c1 + k - 1)) }
                else -> 0
            }
            else -> 0
        }
    }

    /** Uma coluna inteira tem milhares de casas vazias: o que se faz com ela alcança as preenchidas e um tanto além. */
    fun clip(t: Table, b: Block) = Block(b.r1, b.c1, if (b.rows > 2_000) maxOf(t.rows - 1, 199, b.r1) else b.r2, if (b.cols > 200) maxOf(t.cols - 1, 25, b.c1) else b.c2)
    private inline fun each(t: Table, b: Block, f: (Int, Cell?) -> Unit) { val z = clip(t, b); for (r in z.r1..z.r2) for (c in z.c1..z.c2) { val k = Spot.key(r, c); f(k, t.cells[k]) } }

    fun clear(t: Table, b: Block) = act { each(t, b) { k, x -> if (x != null && !x.empty) put(t, k, x.plain()) } }
    fun style(t: Table, b: Block, f: (Int) -> Int) = act { each(t, b) { k, x -> put(t, k, (x ?: Cell()).let { it.copy(s = f(it.s)) }) } }

    // ---- Linhas e colunas ----

    /** Abre [by] linhas ou colunas antes de [at] ou, com [by] negativo, tira as que começam ali. As contas de todas as folhas se ajeitam. */
    fun grow(t: Table, rows: Boolean, at: Int, by: Int) = act {
        fun v(k: Int) = if (rows) Spot.row(k) else Spot.col(k)
        val moved = HashMap<Int, Cell>()
        for ((k, x) in t.cells) { val a = v(k); val to = if (a < at) a else if (by < 0 && a < at - by) continue else a + by; moved[if (rows) Spot.key(to, Spot.col(k)) else Spot.key(Spot.row(k), to)] = x }
        // A linha nova nasce com a aparência da anterior, como nas outras planilhas.
        if (by > 0 && at > 0) for ((k, x) in t.cells) if (v(k) == at - 1 && x.s != 0) for (i in 0 until by) moved[if (rows) Spot.key(at + i, Spot.col(k)) else Spot.key(Spot.row(k), at + i)] = x.plain()
        for (k in t.cells.keys.toList()) if (k !in moved) put(t, k, null)
        for ((k, x) in moved) if (t.cells[k] != x) put(t, k, x)
        for (s in book.tables) for ((k, x) in s.cells.toList()) if (x.f.isNotEmpty()) { val f = Formula.stretch(x.f, s === t, t.name, rows, at, by); if (f != x.f) put(s, k, x.copy(f = f)) }
        if (!rows) { val w = t.wide.toMap(); t.wide.clear(); for ((c, x) in w) if (c < at) t.wide[c] = x else if (by > 0 || c >= at - by) t.wide[c + by] = x }
    }

    // ---- Folhas ----

    fun free(base: String): String { if (book.find(base) == null) return base; var i = 2; while (book.find("$base $i") != null) i++; return "$base $i" }
    fun add(name: String): Int { act { book.tables += Table(free(name)) }; return book.tables.size - 1 }
    fun drop(i: Int) { if (book.tables.size > 1) act { book.tables.removeAt(i) } }
    fun rename(i: Int, name: String) { val t = book.tables[i]; val new = name.replace(Regex("""[\[\]*?:/\\!]"""), " ").trim().take(31); if (new.isEmpty() || new == t.name) return; if (book.find(new).let { it != null && it !== t }) return
        act { val old = t.name; t.name = new; for (s in book.tables) for ((k, x) in s.cells.toList()) if ('!' in x.f) { val f = Formula.rename(x.f, old, new); if (f != x.f) put(s, k, x.copy(f = f)) } } }

    // ---- Copiar e colar ----

    private fun index(t: Table) = book.tables.indexOf(t)
    fun shown(t: Table, r: Int, c: Int): String = Look.show(calc.value(index(t), r, c), t[r, c]?.s ?: 0, tongue, locale)

    fun copy(t: Table, b: Block, cut: Boolean = false): Copied {
        val z = Block(b.r1, b.c1, if (b.rows > 2_000) maxOf(t.rows - 1, b.r1) else b.r2, if (b.cols > 200) maxOf(t.cols - 1, b.c1) else b.c2)
        val text = (z.r1..z.r2).joinToString("\n") { r -> (z.c1..z.c2).joinToString("\t") { c -> shown(t, r, c).let { if (it.any { ch -> ch == '\t' || ch == '\n' } || it.startsWith("\"")) "\"" + it.replace("\"", "\"\"") + "\"" else it } } }
        return Copied(t, z, (z.r1..z.r2).map { r -> (z.c1..z.c2).map { c -> t[r, c] } }, text, cut)
    }

    /** Cola o que veio de uma planilha daqui. Sobre uma seleção maior e múltipla dela, repete. */
    fun paste(t: Table, b: Block, x: Copied, values: Boolean = false): Block = act {
        val h = x.cells.size; val w = x.cells.firstOrNull()?.size ?: 0; if (h == 0 || w == 0) return@act b; val z = clip(t, b)
        val rh = if (z.rows % h == 0) z.rows else h; val rw = if (z.cols % w == 0) z.cols else w
        val seen = if (values) x.cells.mapIndexed { i, l -> l.mapIndexed { j, y -> if (y == null) null else { val v = calc.value(index(x.table), x.at.r1 + i, x.at.c1 + j); Cell(t = v as? String ?: "", n = v as? Double, b = v as? Boolean, s = y.s) } } } else x.cells
        if (x.cut && index(x.table) >= 0) for (r in x.at.r1..x.at.r2) for (c in x.at.c1..x.at.c2) put(x.table, Spot.key(r, c), null)
        for (r in 0 until rh) for (c in 0 until rw) { val y = seen[r % h][c % w]; val nr = z.r1 + r; val nc = z.c1 + c; put(t, Spot.key(nr, nc), if (y == null || y.f.isEmpty() || x.cut) y else y.copy(f = Formula.shift(y.f, nr - (x.at.r1 + r % h), nc - (x.at.c1 + c % w)))) }
        Block(z.r1, z.c1, (z.r1 + rh - 1).coerceAtMost(Spot.ROWS - 1), (z.c1 + rw - 1).coerceAtMost(Spot.COLS - 1))
    }

    /** Cola um texto de qualquer outro lugar: uma tabela copiada de uma página vem separada por tabulações. */
    fun paste(t: Table, b: Block, text: String): Block = act {
        val rows = table(text); if (rows.isEmpty()) return@act b
        if (rows.size == 1 && rows[0].size == 1) { each(t, b) { k, x -> put(t, k, typed(t, rows[0][0], x?.s ?: 0)) }; return@act b }
        rows.forEachIndexed { r, l -> l.forEachIndexed { c, s -> val k = Spot.key(b.r1 + r, b.c1 + c); if (b.c1 + c < Spot.COLS) put(t, k, typed(t, s, t.cells[k]?.s ?: 0)) } }
        Block(b.r1, b.c1, (b.r1 + rows.size - 1).coerceAtMost(Spot.ROWS - 1), (b.c1 + rows.maxOf { it.size } - 1).coerceAtMost(Spot.COLS - 1))
    }

    private fun table(text: String): List<List<String>> {
        val s = text.replace("\r\n", "\n").replace('\r', '\n').trimEnd('\n'); if (s.isEmpty()) return emptyList()
        val out = arrayListOf(arrayListOf<String>()); val b = StringBuilder(); var i = 0
        while (i <= s.length) {
            val ch = s.getOrNull(i)
            if (ch == '"' && b.isEmpty() && '\t' in s) { var e = i + 1; val q = StringBuilder(); while (e < s.length) { if (s[e] == '"') { if (s.getOrNull(e + 1) == '"') { q.append('"'); e += 2; continue }; break }; q.append(s[e]); e++ }; if (e < s.length && s.getOrNull(e + 1).let { it == null || it == '\t' || it == '\n' }) { b.append(q); i = e + 1; if (i < s.length) continue } }
            when (s.getOrNull(i)) { null -> { out.last() += b.toString(); break }; '\t' -> { out.last() += b.toString(); b.clear() }; '\n' -> { out.last() += b.toString(); b.clear(); out += arrayListOf<String>() }; else -> b.append(s[i]) }
            i++
        }
        return out.take(Spot.ROWS)
    }

    // ---- Ordenar ----

    /** O bloco preenchido em volta de uma casa, até a primeira linha e a primeira coluna vazias. */
    fun around(t: Table, r: Int, c: Int): Block {
        var b = Block(r, c, r, c); val rows = t.rows; val cols = t.cols
        fun full(r1: Int, c1: Int, r2: Int, c2: Int): Boolean { for (i in r1..r2) for (j in c1..c2) if (t[i, j]?.empty == false) return true; return false }
        while (true) {
            val was = b; val u = (b.r1 - 1).coerceAtLeast(0); val l = (b.c1 - 1).coerceAtLeast(0); val d = (b.r2 + 1).coerceAtMost(maxOf(rows, b.r2)); val e = (b.c2 + 1).coerceAtMost(maxOf(cols, b.c2))
            if (b.r1 > 0 && full(u, l, u, e)) b = b.copy(r1 = u); if (b.r2 + 1 < rows && full(d, l, d, e)) b = b.copy(r2 = d)
            if (b.c1 > 0 && full(b.r1, l, b.r2, l)) b = b.copy(c1 = l); if (b.c2 + 1 < cols && full(b.r1, e, b.r2, e)) b = b.copy(c2 = e)
            if (b == was) return b
        }
    }

    /** Põe as linhas em ordem pela coluna [by]. Os títulos da primeira linha ficam onde estão, e as vazias vão para o fim. */
    fun sort(t: Table, sel: Block, by: Int, up: Boolean): Block = act {
        val b = clip(t, if (sel.rows == 1) around(t, sel.r1, by) else sel).let { if (it.r2 >= t.rows) it.copy(r2 = maxOf(it.r1, t.rows - 1)) else it }
        val i = index(t); fun v(r: Int) = calc.value(i, r, by)
        fun words(r: Int) = (b.c1..b.c2).all { c -> calc.value(i, r, c).let { it == null || it is String } }
        val top = if (b.rows > 1 && words(b.r1) && !words(b.r1 + 1)) b.r1 + 1 else b.r1
        val text = java.text.Collator.getInstance(locale)
        fun rank(x: Any?) = when (x) { is Double -> 0; is String -> 1; is Boolean -> 2; else -> 3 }
        val keys = (top..b.r2).associateWith { v(it) }
        val order = (top..b.r2).sortedWith { p, q -> val x = keys[p]; val y = keys[q]; val k = rank(x) - rank(y); if (x == null || y == null) k else { val z = if (k != 0) k else when (x) { is Double -> x.compareTo(y as Double); is String -> text.compare(x, y as String); is Boolean -> x.compareTo(y as Boolean); else -> 0 }; if (up) z else -z } }
        val rows = order.map { r -> (b.c1..b.c2).map { c -> t[r, c]?.let { if (it.f.isEmpty()) it else it.copy(f = Formula.shift(it.f, top + order.indexOf(r) - r, 0)) } } }
        rows.forEachIndexed { r, l -> l.forEachIndexed { c, x -> val k = Spot.key(top + r, b.c1 + c); if (t.cells[k] != x) put(t, k, x) } }
        Block(top, b.c1, b.r2, b.c2)
    }

    // ---- Continuar uma sequência ----

    private val lists by lazy { val d = DateFormatSymbols.getInstance(locale); listOf(d.months, d.shortMonths, d.weekdays, d.shortWeekdays).map { l -> l.filter { it.isNotEmpty() } } }

    /** O próximo de cada linha: números e datas seguem o passo, "Item 1" vira "Item 2", janeiro vira fevereiro, e o resto se repete. */
    private fun next(l: List<Cell?>, i: Int, back: Boolean, dr: Int, dc: Int): Cell? {
        val n = l.size; val at = if (back) n - 1 - Math.floorMod(i, n) else Math.floorMod(i, n); val x = l[at] ?: return null; val k = if (back) -(i + 1) else n + i
        if (l.all { it != null && it.n != null && it.f.isEmpty() }) {
            val v = l.map { it!!.n!! }; val shape = Style.shape(x.s)
            val step = if (n == 1) (if (shape == Shape.DATE || shape == Shape.BOTH) 1.0 else if (shape == Shape.TIME) 1 / 24.0 else 0.0) else v[1] - v[0]
            if (n == 1 || (1 until n).all { Math.abs(v[it] - v[it - 1] - step) < 1e-9 * maxOf(1.0, Math.abs(step)) }) return x.copy(n = java.math.BigDecimal(v[0] + step * k).round(java.math.MathContext(15)).toDouble())
        }
        if (l.all { it != null && it.t.isNotEmpty() }) {
            for (w in lists) { val p = l.map { c -> w.indexOfFirst { it.equals(c!!.t, true) } }; if (p.any { it < 0 }) continue; val step = if (n == 1) 1 else p[1] - p[0]; val s = w[Math.floorMod(p[0] + step * k, w.size)]; return x.copy(t = if (l[0]!!.t[0].isUpperCase()) s.replaceFirstChar { it.titlecase(locale) } else s) }
            val m = l.map { Regex("(.*?)(\\d{1,9})").matchEntire(it!!.t) }
            if (m.all { it != null && it.groupValues[1] == m[0]!!.groupValues[1] }) { val v = m.map { it!!.groupValues[2].toLong() }; val step = if (n == 1) 1L else v[1] - v[0]; if (n == 1 || (1 until n).all { v[it] - v[it - 1] == step }) { val s = v[0] + step * k; if (s >= 0) return x.copy(t = m[0]!!.groupValues[1] + "$s".padStart(m[0]!!.groupValues[2].let { if (it.startsWith("0")) it.length else 1 }, '0')) } }
        }
        val far = if (back) -(i + 1 + at) else n + i - at
        return if (x.f.isEmpty()) x else x.copy(f = Formula.shift(x.f, if (dr != 0) far else 0, if (dc != 0) far else 0))
    }

    /** Puxar o cantinho da seleção: [to] contém [from] e passa dele para um lado só. */
    fun fill(t: Table, from: Block, to: Block) = act {
        if (to.r1 == from.r1 && to.r2 == from.r2) for (r in from.r1..from.r2) { val l = (from.c1..from.c2).map { t[r, it] }; for (c in from.c2 + 1..to.c2) put(t, Spot.key(r, c), next(l, c - from.c2 - 1, false, 0, 1)); for (c in to.c1 until from.c1) put(t, Spot.key(r, c), next(l, from.c1 - c - 1, true, 0, 1)) }
        else for (c in from.c1..from.c2) { val l = (from.r1..from.r2).map { t[it, c] }; for (r in from.r2 + 1..to.r2) put(t, Spot.key(r, c), next(l, r - from.r2 - 1, false, 1, 0)); for (r in to.r1 until from.r1) put(t, Spot.key(r, c), next(l, from.r1 - r - 1, true, 1, 0)) }
    }

    /** Ctrl+D: a primeira linha da seleção desce por ela toda ou, numa casa só, a de cima vem. */
    fun down(t: Table, sel: Block) = act { val b = clip(t, sel); val top = if (b.rows == 1) b.r1 - 1 else b.r1; if (top >= 0) for (c in b.c1..b.c2) for (r in top + 1..b.r2) put(t, Spot.key(r, c), t[top, c]?.let { x -> if (x.f.isEmpty()) x else x.copy(f = Formula.shift(x.f, r - top, 0)) }) }

    // ---- Somar com um clique ----

    /** Os números acima ou, na falta deles, à esquerda de uma casa vazia. */
    fun near(t: Table, r: Int, c: Int): Block? {
        val i = index(t); fun num(a: Int, b: Int) = calc.value(i, a, b) is Double
        if (r > 0 && num(r - 1, c)) { var a = r - 1; while (a > 0 && num(a - 1, c)) a--; return Block(a, c, r - 1, c) }
        if (c > 0 && num(r, c - 1)) { var a = c - 1; while (a > 0 && num(r, a - 1)) a--; return Block(r, a, r, c - 1) }
        return null
    }

    /** Põe a conta [name] onde ela é esperada: na casa vazia ao lado dos números ou embaixo de cada coluna escolhida. Nulo se não há números. */
    fun total(t: Table, sel: Block, name: String): Block? = act {
        val b = clip(t, sel); val i = index(t)
        if (b.one) { val z = near(t, b.r1, b.c1) ?: return@act null; val at = if (t[b.r1, b.c1]?.empty == false) return@act null else b; sum(t, at.r1, at.c1, name, z); return@act at }
        val last = (b.r2 downTo b.r1).firstOrNull { r -> (b.c1..b.c2).any { c -> t[r, c]?.empty == false } } ?: return@act null
        if (b.rows == 1) { val e = (b.c2 downTo b.c1).first { t[b.r1, it]?.empty == false }; if (e + 1 >= Spot.COLS) return@act null; sum(t, b.r1, e + 1, name, Block(b.r1, b.c1, b.r1, e)); return@act Block(b.r1, e + 1, b.r1, e + 1) }
        val to = last + 1; if (to >= Spot.ROWS) return@act null
        for (c in b.c1..b.c2) if ((b.r1..last).any { calc.value(i, it, c) is Double }) sum(t, to, c, name, Block(b.r1, c, last, c))
        Block(to, b.c1, to, b.c2)
    }
    private fun sum(t: Table, r: Int, c: Int, name: String, z: Block) = put(t, Spot.key(r, c), dress(t, Cell(f = "$name(${z.name})", s = t[r, c]?.s ?: 0)))

    /** Soma, média e quantidade do que está escolhido, para o rodapé: quantas preenchidas, quantos números e a soma deles. */
    fun gist(t: Table, sel: Block): Triple<Int, Int, Double> {
        val i = index(t); var all = 0; var n = 0; var s = 0.0; val b = Block(sel.r1, sel.c1, minOf(sel.r2, t.rows - 1), minOf(sel.c2, t.cols - 1))
        fun see(r: Int, c: Int) { val v = calc.value(i, r, c); if (v != null && v != "") all++; if (v is Double) { n++; s += v } }
        if (b.rows.toLong() * b.cols > t.cells.size) { for (k in t.cells.keys) if (b.has(Spot.row(k), Spot.col(k))) see(Spot.row(k), Spot.col(k)) } else for (r in b.r1..b.r2) for (c in b.c1..b.c2) see(r, c)
        return Triple(all, n, s)
    }
}
