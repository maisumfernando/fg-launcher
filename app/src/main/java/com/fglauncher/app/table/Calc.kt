package com.fglauncher.app.table

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sqrt

/** Os dias, como o Excel os conta: o número 1 é 1º de janeiro de 1900, e as horas são a parte depois da vírgula. */
object Days {
    private val ZERO: LocalDate = LocalDate.of(1899, 12, 30)
    fun of(d: LocalDate): Double = ChronoUnit.DAYS.between(ZERO, d).toDouble()
    fun of(d: LocalDateTime): Double = of(d.toLocalDate()) + d.toLocalTime().toSecondOfDay() / 86_400.0
    fun date(n: Double): LocalDate = ZERO.plusDays(floor(n + 1e-9).toLong().coerceIn(-600_000, 2_900_000))
    fun time(n: Double): LocalDateTime { val s = Math.round(n * 86_400); return ZERO.atStartOfDay().plusSeconds(s.coerceIn(-50_000_000_000, 250_000_000_000)) }
}

/**
 * Faz as contas de uma planilha. Cada casa é calculada só quando alguém precisa dela, e o resultado fica guardado até a próxima
 * mudança. O resultado é um número, um texto, sim ou não, um [Err] ou nulo, para a casa vazia.
 */
class Calc(private val book: Book, private val tongue: Tongue = Tongue.FILE, private val now: () -> LocalDateTime = { LocalDateTime.now() }) {
    private val done = HashMap<Long, Any?>()
    private val going = HashSet<Long>()
    private val nodes = HashMap<String, Formula.Node?>()
    private var deep = 0
    private object Deep : Throwable() { private fun readResolve(): Any = Deep; override fun fillInStackTrace(): Throwable = this }

    /** Algo mudou: tudo o que dependia de conta será refeito. */
    fun clear() { done.clear(); if (nodes.size > 20_000) nodes.clear() }

    fun value(t: Int, r: Int, c: Int): Any? {
        if (deep > 0) return cell(t, r, c)
        return try { cell(t, r, c) } catch (_: Deep) {
            // Uma conta que depende da anterior, por milhares de linhas: calcula na ordem, e cada uma já acha a outra pronta.
            deep = 0; going.clear(); for (back in listOf(false, true)) { val order = book.tables[t].cells.entries.filter { it.value.f.isNotEmpty() }.map { it.key }.sorted().let { if (back) it.reversed() else it }; for (k in order) try { cell(t, Spot.row(k), Spot.col(k)) } catch (_: Deep) { deep = 0; going.clear() } }
            try { cell(t, r, c) } catch (_: Deep) { deep = 0; going.clear(); Err("#NUM!") }
        }
    }

    private fun cell(t: Int, r: Int, c: Int): Any? {
        val x = book.tables.getOrNull(t)?.get(r, c) ?: return null
        if (x.f.isEmpty()) return x.n ?: x.b ?: x.t.takeIf { it.isNotEmpty() }
        val k = t.toLong() shl 32 or Spot.key(r, c).toLong()
        if (done.containsKey(k)) return done[k]
        if (!going.add(k)) return Err("#CYCLE!")
        if (++deep > 160) throw Deep
        val v = try { val n = nodes.getOrPut(x.f) { try { Formula.parse(x.f) } catch (_: Formula.Odd) { null } }; if (n == null) Err("#NAME?") else Eval(t, r, c).one(n).let { if (it is Double && !it.isFinite()) Err("#NUM!") else it ?: 0.0 } } catch (e: Stop) { e.err } catch (_: RuntimeException) { Err("#NUM!") }
        deep--; going -= k; done[k] = v
        return v
    }

    private class Stop(val err: Err) : Throwable() { override fun fillInStackTrace(): Throwable = this }

    /** Um retângulo de casas, para as funções que olham muitas de uma vez. */
    private inner class Area(val t: Int, val r1: Int, val c1: Int, val r2: Int, val c2: Int) { val rows get() = (r2 - r1 + 1).coerceAtLeast(0); val cols get() = (c2 - c1 + 1).coerceAtLeast(0); fun at(r: Int, c: Int) = cell(t, r1 + r, c1 + c)
        inline fun each(f: (Any?) -> Unit) { val e = book.tables[t]; val lr = minOf(r2, e.rows - 1); val lc = minOf(c2, e.cols - 1); for (r in r1..lr) for (c in c1..lc) if (e[r, c] != null) f(cell(t, r, c)) } }

    private inner class Eval(val t: Int, val r: Int, val c: Int) {
        fun fail(s: String): Nothing = throw Stop(Err(s))
        fun sheet(s: String?): Int = if (s == null) t else book.tables.indexOfFirst { it.name.equals(s, true) }.also { if (it < 0) fail("#REF!") }

        fun one(n: Formula.Node): Any? = when (n) {
            is Formula.Lit -> n.v
            is Formula.At -> cell(sheet(n.sheet), n.r, n.c)
            is Formula.Span -> { val a = area(n)!!; if (a.rows == 1 && a.cols == 1) a.at(0, 0) else if (a.cols == 1 && r in a.r1..a.r2) cell(a.t, r, a.c1) else if (a.rows == 1 && c in a.c1..a.c2) cell(a.t, a.r1, c) else fail("#VALUE!") }
            is Formula.Neg -> -num(one(n.a)); is Formula.Part -> num(one(n.a)) / 100
            is Formula.Bin -> bin(n); is Formula.Call -> call(n.name, n.args); Formula.Miss -> null
        }

        fun area(n: Formula.Node): Area? = when (n) {
            is Formula.At -> Area(sheet(n.sheet), n.r, n.c, n.r, n.c)
            is Formula.Span -> { val s = sheet(n.sheet); val e = book.tables[s]; Area(s, n.r1.coerceAtLeast(0), n.c1.coerceAtLeast(0), if (n.r2 < 0) (e.rows - 1).coerceAtLeast(0) else n.r2, if (n.c2 < 0) (e.cols - 1).coerceAtLeast(0) else n.c2) }
            else -> null
        }

        fun num(v: Any?): Double = when (v) { is Double -> v; null -> 0.0; is Boolean -> if (v) 1.0 else 0.0; is Err -> throw Stop(v); is String -> Look.read(v, tongue.locale).n ?: fail("#VALUE!"); else -> fail("#VALUE!") }
        fun str(v: Any?): String = when (v) { null -> ""; is String -> v; is Double -> Look.plain(v, tongue.locale); is Boolean -> Look.bool(v, tongue); is Err -> throw Stop(v); else -> "$v" }
        fun yes(v: Any?): Boolean = when (v) { is Boolean -> v; is Double -> v != 0.0; null -> false; is Err -> throw Stop(v); is String -> when (v.uppercase(Locale.ROOT)) { "TRUE", "VERDADEIRO" -> true; "FALSE", "FALSO" -> false; else -> fail("#VALUE!") }; else -> fail("#VALUE!") }

        fun order(a: Any?, b: Any?): Int {
            if (a is Err) throw Stop(a); if (b is Err) throw Stop(b)
            val x = a ?: if (b is String) "" else if (b is Boolean) false else 0.0; val y = b ?: if (a is String) "" else if (a is Boolean) false else 0.0
            fun rank(v: Any) = when (v) { is Double -> 0; is String -> 1; else -> 2 }
            return if (rank(x) != rank(y)) rank(x) - rank(y) else when (x) { is Double -> x.compareTo(y as Double).let { if (abs(x - y) < 1e-12 * maxOf(1.0, abs(x))) 0 else it }; is String -> x.compareTo(y as String, true); else -> (x as Boolean).compareTo(y as Boolean) }
        }

        fun bin(n: Formula.Bin): Any? {
            val a = one(n.a); val b = one(n.b)
            return when (n.op) {
                "+" -> num(a) + num(b); "-" -> tidy(num(a), num(b)); "*" -> num(a) * num(b)
                "/" -> { val d = num(b); val u = num(a); if (d == 0.0) fail("#DIV/0!"); u / d }
                "^" -> num(a).pow(num(b)); "&" -> str(a) + str(b)
                "=" -> order(a, b) == 0; "<>" -> order(a, b) != 0; "<" -> order(a, b) < 0; ">" -> order(a, b) > 0; "<=" -> order(a, b) <= 0; else -> order(a, b) >= 0
            }
        }
        /** 0,3 menos 0,1 menos 0,2 é zero, e não uma poeira de quinze casas. */
        fun tidy(a: Double, b: Double): Double { val d = a - b; return if (d != 0.0 && abs(d) < abs(a) * 1e-15 * 8) 0.0 else d }

        /** Os números de tudo o que foi pedido. Dentro de um retângulo, textos e casas vazias não contam. */
        fun nums(l: List<Formula.Node>): ArrayList<Double> { val out = ArrayList<Double>(); for (n in l) { val a = area(n); if (a != null) a.each { if (it is Double) out += it else if (it is Err) throw Stop(it) } else out += num(one(n)) }; return out }
        fun all(l: List<Formula.Node>, f: (Any?) -> Unit) { for (n in l) { val a = area(n); if (a != null) a.each(f) else f(one(n)) } }

        /** Uma condição como ">10", "<>pago" ou "ma*". */
        fun test(v: Any?): (Any?) -> Boolean {
            if (v is Err) throw Stop(v)
            if (v !is String) { val w = v ?: 0.0; return { x -> x != null && x !is Err && (if (w is Double && x is String) Look.read(x, tongue.locale).n == w else x::class == w::class && order(x, w) == 0) } }
            val op = listOf("<>", "<=", ">=", "=", "<", ">").firstOrNull { v.startsWith(it) } ?: ""; val rest = v.drop(op.length); val n = Look.read(rest, tongue.locale).n
            if (op.isEmpty() || op == "=" || op == "<>") {
                val not = op == "<>"
                if (n != null) return { x -> (x == n || x is String && Look.read(x, tongue.locale).n == n) != not }
                if (rest.isEmpty()) return { x -> (x == null || x == "") != not }
                val like = like(rest); return { x -> (x != null && x !is Err && like.matches(str(x))) != not }
            }
            return { x -> if (n != null) x is Double && when (op) { "<" -> x < n; ">" -> x > n; "<=" -> x <= n; else -> x >= n } else x is String && x.compareTo(rest, true).let { when (op) { "<" -> it < 0; ">" -> it > 0; "<=" -> it <= 0; else -> it >= 0 } } }
        }
        fun like(s: String) = Regex(buildString { var i = 0; while (i < s.length) { val ch = s[i]; when { ch == '~' && i + 1 < s.length -> { append(Regex.escape("${s[i + 1]}")); i++ }; ch == '*' -> append(".*"); ch == '?' -> append('.'); else -> append(Regex.escape("$ch")) }; i++ } }, setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))

        /** As linhas que passam em todas as condições, para as funções terminadas em SES. */
        fun many(l: List<Formula.Node>, go: (Int, Int) -> Unit) {
            val pairs = l.chunked(2).map { (a, b) -> (area(a) ?: fail("#VALUE!")) to test(one(b)) }; val f = pairs.first().first
            if (pairs.any { it.first.rows != f.rows || it.first.cols != f.cols }) fail("#VALUE!")
            val lr = pairs.maxOf { minOf(it.first.r2, book.tables[it.first.t].rows - 1) - it.first.r1 }
            for (i in 0..minOf(lr, f.rows - 1)) for (j in 0 until f.cols) if (pairs.all { (a, t) -> t(a.at(i, j)) }) go(i, j)
        }

        fun call(name: String, a: List<Formula.Node>): Any? {
            fun arg(i: Int): Any? = a.getOrNull(i)?.let(::one)
            fun has(i: Int) = i < a.size && a[i] !== Formula.Miss
            fun n(i: Int, or: Double? = null): Double = if (has(i)) num(arg(i)) else or ?: fail("#VALUE!")
            fun int(i: Int, or: Int? = null): Int = n(i, or?.toDouble()).let { floor(it + 1e-9).coerceIn(-2e9, 2e9).toInt() }
            fun s(i: Int): String = str(arg(i))
            fun box(i: Int): Area = a.getOrNull(i)?.let(::area) ?: fail("#VALUE!")
            fun day(i: Int): LocalDate = Days.date(n(i))
            fun need(k: Int) { if (a.size < k) fail("#VALUE!") }
            return when (name) {
                "SUM" -> nums(a).sum(); "PRODUCT" -> nums(a).let { if (it.isEmpty()) 0.0 else it.reduce(Double::times) }
                "AVERAGE" -> nums(a).let { if (it.isEmpty()) fail("#DIV/0!"); it.sum() / it.size }
                "MIN" -> nums(a).minOrNull() ?: 0.0; "MAX" -> nums(a).maxOrNull() ?: 0.0
                "COUNT" -> { var k = 0; all(a) { if (it is Double) k++ }; k.toDouble() }
                "COUNTA" -> { var k = 0; all(a) { if (it != null) k++ }; k.toDouble() }
                "COUNTBLANK" -> { val b = box(0); var k = 0; b.each { if (it != null && it != "") k++ }; (b.rows.toDouble() * b.cols) - k }
                "COUNTIF" -> { need(2); var k = 0; many(a.take(2)) { _, _ -> k++ }; val b = box(0); val t = test(arg(1)); if (t(null)) k += (b.rows * b.cols) - (minOf(b.r2, book.tables[b.t].rows - 1) - b.r1 + 1).coerceAtLeast(0) * b.cols; k.toDouble() }
                "COUNTIFS" -> { need(2); var k = 0; many(a) { _, _ -> k++ }; k.toDouble() }
                "SUMIF", "AVERAGEIF" -> { need(2); val b = if (has(2)) box(2) else box(0); var sum = 0.0; var k = 0; many(a.take(2)) { i, j -> (cell(b.t, b.r1 + i, b.c1 + j) as? Double)?.let { sum += it; k++ } }; if (name == "SUMIF") sum else if (k == 0) fail("#DIV/0!") else sum / k }
                "SUMIFS", "AVERAGEIFS" -> { need(3); val b = box(0); var sum = 0.0; var k = 0; many(a.drop(1)) { i, j -> (b.at(i, j) as? Double)?.let { sum += it; k++ } }; if (name == "SUMIFS") sum else if (k == 0) fail("#DIV/0!") else sum / k }
                "SUMPRODUCT" -> { val b = a.indices.map(::box); val f = b.firstOrNull() ?: fail("#VALUE!"); if (b.any { it.rows != f.rows || it.cols != f.cols }) fail("#VALUE!"); var sum = 0.0; for (i in 0 until f.rows) for (j in 0 until f.cols) { var p = 1.0; for (x in b) p *= (x.at(i, j).also { if (it is Err) throw Stop(it) } as? Double) ?: 0.0; sum += p }; sum }
                "IF" -> { need(2); if (yes(arg(0))) arg(1) ?: 0.0 else if (a.size > 2) arg(2) ?: 0.0 else false }
                "IFS" -> { for (i in 0 until a.size - 1 step 2) if (yes(arg(i))) return arg(i + 1); fail("#N/A") }
                "SWITCH" -> { need(3); val v = arg(0); var i = 1; while (i + 1 < a.size) { if (order(v, arg(i)) == 0) return arg(i + 1); i += 2 }; if (i < a.size) arg(i) else fail("#N/A") }
                "AND" -> { var k = true; all(a) { if (it != null && it !is String) k = yes(it) && k }; k }
                "OR" -> { var k = false; all(a) { if (it != null && it !is String) k = yes(it) || k }; k }
                "NOT" -> !yes(arg(0)); "TRUE" -> true; "FALSE" -> false
                "IFERROR" -> { val v = try { arg(0) } catch (e: Stop) { e.err }; if (v is Err) arg(1) ?: "" else v }
                "IFNA" -> { val v = try { arg(0) } catch (e: Stop) { e.err }; if (v == Err("#N/A")) arg(1) ?: "" else v }
                "ROUND" -> round(n(0), int(1, 0)) { x -> if (x < 0) -floor(-x + 0.5) else floor(x + 0.5) }
                "ROUNDUP" -> round(n(0), int(1, 0)) { x -> if (x < 0) -ceil(-x - 1e-9) else ceil(x - 1e-9) }
                "ROUNDDOWN", "TRUNC" -> round(n(0), int(1, 0)) { x -> if (x < 0) -floor(-x + 1e-9) else floor(x + 1e-9) }
                "INT" -> floor(n(0) + 1e-12); "ABS" -> abs(n(0)); "SIGN" -> n(0).let { if (it > 0) 1.0 else if (it < 0) -1.0 else 0.0 }
                "SQRT" -> n(0).let { if (it < 0) fail("#NUM!"); sqrt(it) }; "POWER" -> n(0).pow(n(1)); "EXP" -> Math.exp(n(0))
                "MOD" -> { val d = n(1); if (d == 0.0) fail("#DIV/0!"); val x = n(0); x - d * floor(x / d) }
                "PI" -> Math.PI; "LN" -> n(0).let { if (it <= 0) fail("#NUM!"); ln(it) }; "LOG10" -> n(0).let { if (it <= 0) fail("#NUM!"); Math.log10(it) }; "LOG" -> { val x = n(0); if (x <= 0) fail("#NUM!"); ln(x) / ln(n(1, 10.0)) }
                "SIN" -> Math.sin(n(0)); "COS" -> Math.cos(n(0)); "TAN" -> Math.tan(n(0)); "RADIANS" -> Math.toRadians(n(0)); "DEGREES" -> Math.toDegrees(n(0))
                "CEILING" -> { val m = n(1, 1.0); if (m == 0.0) 0.0 else ceil(n(0) / m - 1e-9) * m }; "FLOOR" -> { val m = n(1, 1.0); if (m == 0.0) fail("#DIV/0!"); floor(n(0) / m + 1e-9) * m }
                "RAND" -> Math.random(); "RANDBETWEEN" -> { val x = ceil(n(0)); val y = floor(n(1)); if (y < x) fail("#NUM!"); x + floor(Math.random() * (y - x + 1)) }
                "MEDIAN" -> nums(a).sorted().let { if (it.isEmpty()) fail("#NUM!"); if (it.size % 2 == 1) it[it.size / 2] else (it[it.size / 2 - 1] + it[it.size / 2]) / 2 }
                "MODE" -> nums(a).let { l -> val g = l.groupingBy { it }.eachCount(); val top = g.values.maxOrNull() ?: 0; if (top < 2) fail("#N/A"); l.first { g[it] == top } }
                "STDEV", "STDEV.S", "STDEV.P", "VAR" -> nums(a).let { l -> val less = if (name == "STDEV.P") 0 else 1; if (l.size <= less) fail("#DIV/0!"); val m = l.average(); val v = l.sumOf { (it - m) * (it - m) } / (l.size - less); if (name == "VAR") v else sqrt(v) }
                "LARGE", "SMALL" -> { need(2); val l = nums(a.take(1)).sorted().let { if (name == "LARGE") it.reversed() else it }; l.getOrNull(int(1) - 1) ?: fail("#NUM!") }
                "RANK", "RANK.EQ" -> { need(2); val x = n(0); val l = nums(listOf(a[1])); if (x !in l) fail("#N/A"); val up = has(2) && yes(arg(2)); l.count { if (up) it < x else it > x } + 1.0 }
                "TODAY" -> Days.of(now().toLocalDate()); "NOW" -> Days.of(now())
                "DAY" -> day(0).dayOfMonth.toDouble(); "MONTH" -> day(0).monthValue.toDouble(); "YEAR" -> day(0).year.toDouble()
                "DATE" -> Days.of(LocalDate.of(int(0).let { if (it < 1900) it + 1900 else it }.coerceIn(1900, 9999), 1, 1).plusMonths(int(1) - 1L).plusDays(int(2) - 1L))
                "WEEKDAY" -> { val d = day(0).dayOfWeek.value; when (int(1, 1)) { 2 -> d; 3 -> d - 1; else -> d % 7 + 1 }.toDouble() }
                "DAYS" -> floor(n(0)) - floor(n(1)); "EDATE" -> Days.of(day(0).plusMonths(int(1).toLong())); "EOMONTH" -> Days.of(day(0).plusMonths(int(1) + 1L).withDayOfMonth(1).minusDays(1))
                "DATEDIF" -> { val x = day(0); val y = day(1); if (y < x) fail("#NUM!"); when (s(2).uppercase(Locale.ROOT)) { "D" -> ChronoUnit.DAYS.between(x, y); "M" -> ChronoUnit.MONTHS.between(x, y); "Y" -> ChronoUnit.YEARS.between(x, y); "YM" -> ChronoUnit.MONTHS.between(x, y) % 12; "MD" -> ChronoUnit.DAYS.between(x.plusMonths(ChronoUnit.MONTHS.between(x, y)), y); else -> fail("#NUM!") }.toDouble() }
                "NETWORKDAYS" -> { val x = day(0); val y = day(1); val off = HashSet<LocalDate>(); if (has(2)) nums(a.drop(2)).forEach { off += Days.date(it) }; var k = 0; var d = minOf(x, y); val e = maxOf(x, y); if (ChronoUnit.DAYS.between(d, e) > 80_000) fail("#NUM!"); while (d <= e) { if (d.dayOfWeek.value < 6 && d !in off) k++; d = d.plusDays(1) }; if (y < x) -k.toDouble() else k.toDouble() }
                "HOUR" -> Days.time(n(0)).hour.toDouble(); "MINUTE" -> Days.time(n(0)).minute.toDouble(); "SECOND" -> Days.time(n(0)).second.toDouble(); "TIME" -> (n(0) * 3600 + n(1, 0.0) * 60 + n(2, 0.0)) / 86_400 % 1.0
                "DATEVALUE" -> Look.read(s(0), tongue.locale).n ?: fail("#VALUE!")
                "CONCATENATE", "CONCAT" -> buildString { all(a) { append(str(it)) } }
                "TEXTJOIN" -> { need(3); val skip = yes(arg(1)); val l = ArrayList<String>(); all(a.drop(2)) { val x = str(it); if (x.isNotEmpty() || !skip) l += x }; l.joinToString(s(0)) }
                "LEFT" -> s(0).take(int(1, 1).coerceAtLeast(0)); "RIGHT" -> s(0).takeLast(int(1, 1).coerceAtLeast(0)); "MID" -> { val i = int(1) - 1; if (i < 0) fail("#VALUE!"); s(0).drop(i).take(int(2).coerceAtLeast(0)) }
                "LEN" -> s(0).length.toDouble(); "UPPER" -> s(0).uppercase(tongue.locale); "LOWER" -> s(0).lowercase(tongue.locale); "TRIM" -> s(0).trim().replace(Regex(" +"), " ")
                "PROPER" -> { var up = true; s(0).map { ch -> val x = if (up) ch.uppercaseChar() else ch.lowercaseChar(); up = !ch.isLetter(); x }.joinToString("") }
                "SUBSTITUTE" -> { val x = s(0); val o = s(1); val w = s(2); if (o.isEmpty()) x else if (!has(3)) x.replace(o, w) else { var i = -1; repeat(int(3)) { i = x.indexOf(o, i + 1); if (i < 0) return x }; x.replaceRange(i, i + o.length, w) } }
                "FIND", "SEARCH" -> { val from = int(2, 1) - 1; val x = s(1); val i = if (name == "FIND") x.indexOf(s(0), from) else like(s(0)).find(x, from.coerceIn(0, x.length))?.range?.first ?: -1; if (i < 0) fail("#VALUE!"); i + 1.0 }
                "TEXT" -> { val v = arg(0); if (v is String) v else Look.pattern(num(v), s(1), tongue.locale) }
                "VALUE" -> num(arg(0)); "REPT" -> s(0).repeat(int(1).coerceIn(0, 1_000)); "EXACT" -> s(0) == s(1)
                "VLOOKUP", "HLOOKUP" -> { need(3); val v = arg(0); if (v is Err) throw Stop(v); val b = box(1); val i = int(2) - 1; val near = !has(3) || yes(arg(3)); val down = name == "VLOOKUP"; if (i < 0) fail("#VALUE!"); if (i >= if (down) b.cols else b.rows) fail("#REF!"); val k = seek(v, near, if (down) minOf(b.rows, book.tables[b.t].rows - b.r1) else b.cols) { if (down) b.at(it, 0) else b.at(0, it) }; if (k < 0) fail("#N/A"); (if (down) b.at(k, i) else b.at(i, k)) ?: 0.0 }
                "MATCH" -> { need(2); val b = box(1); val down = b.cols == 1; val mode = int(2, 1); val size = if (down) minOf(b.rows, book.tables[b.t].rows - b.r1) else b.cols; val at = { i: Int -> if (down) b.at(i, 0) else b.at(0, i) }; val v = arg(0); val k = if (mode >= 0) seek(v, mode != 0, size, at) else { var f = -1; for (i in 0 until size) { val x = at(i) ?: continue; if (order(x, v) >= 0) f = i else break }; f }; if (k < 0) fail("#N/A"); k + 1.0 }
                "XLOOKUP" -> { need(3); val b = box(1); val o = box(2); val down = b.cols == 1; val size = if (down) minOf(b.rows, book.tables[b.t].rows - b.r1) else b.cols; val k = seek(arg(0), false, size) { i -> if (down) b.at(i, 0) else b.at(0, i) }; if (k < 0) (if (has(3)) arg(3) else fail("#N/A")) else (if (down) o.at(k, 0) else o.at(0, k)) ?: 0.0 }
                "INDEX" -> { val b = box(0); var i = int(1, 1); var j = int(2, 1); if (!has(2) && b.rows == 1) { j = i; i = 1 }; if (i !in 1..b.rows || j !in 1..b.cols) fail("#REF!"); b.at(i - 1, j - 1) ?: 0.0 }
                "CHOOSE" -> { val i = int(0); if (i !in 1 until a.size) fail("#VALUE!"); arg(i) }
                "ROW" -> (if (has(0)) box(0).r1 else r) + 1.0; "COLUMN" -> (if (has(0)) box(0).c1 else c) + 1.0; "ROWS" -> box(0).rows.toDouble(); "COLUMNS" -> box(0).cols.toDouble()
                "PMT" -> { val i = n(0); val k = n(1); val pv = n(2); val fv = n(3, 0.0); val at = n(4, 0.0); if (k == 0.0) fail("#NUM!"); if (i == 0.0) -(pv + fv) / k else { val q = (1 + i).pow(k); -(pv * q + fv) * i / ((q - 1) * (1 + i * at)) } }
                "FV" -> fv(n(0), n(1), n(2, 0.0), n(3, 0.0), n(4, 0.0)); "PV" -> { val i = n(0); val k = n(1); val p = n(2, 0.0); val f = n(3, 0.0); if (i == 0.0) -(f + p * k) else { val q = (1 + i).pow(k); -(f + p * (1 + i * n(4, 0.0)) * (q - 1) / i) / q } }
                "NPER" -> { val i = n(0); val p = n(1) * (1 + i * n(4, 0.0)); val pv = n(2); val f = n(3, 0.0); if (i == 0.0) -(pv + f) / p else ln((p - f * i) / (p + pv * i)) / ln(1 + i) }
                "RATE" -> { val k = n(0); val p = n(1); val pv = n(2); val f = n(3, 0.0); val g = { i: Double -> if (abs(i) < 1e-12) pv + p * k + f else { val q = (1 + i).pow(k); pv * q + p * (q - 1) / i + f } }; var lo = -0.99; var hi = 10.0; var x = g(lo); if (x * g(hi) > 0) { lo = 1e-12; x = g(lo) }; if (x * g(hi) > 0) fail("#NUM!"); repeat(200) { val m = (lo + hi) / 2; val y = g(m); if (x * y <= 0) hi = m else { lo = m; x = y } }; (lo + hi) / 2 }
                "ISBLANK" -> arg(0) == null; "ISNUMBER" -> arg(0) is Double; "ISTEXT" -> arg(0) is String
                "ISERROR" -> (try { arg(0) } catch (e: Stop) { e.err }) is Err; "ISNA" -> (try { arg(0) } catch (e: Stop) { e.err }) == Err("#N/A"); "NA" -> Err("#N/A")
                else -> fail("#NAME?")
            }
        }
        fun fv(i: Double, k: Double, p: Double, pv: Double, at: Double) = if (i == 0.0) -(pv + p * k) else { val q = (1 + i).pow(k); -(pv * q + p * (1 + i * at) * (q - 1) / i) }
        fun round(x: Double, d: Int, f: (Double) -> Double): Double { val m = 10.0.pow(d.coerceIn(-12, 12)); return f(java.math.BigDecimal(x * m).round(java.math.MathContext(15)).toDouble()) / m }
        /** O lugar de um valor numa lista; [near] aceita o último que não passa dele, numa lista em ordem. */
        fun seek(v: Any?, near: Boolean, size: Int, at: (Int) -> Any?): Int {
            if (near) { var f = -1; for (i in 0 until size) { val x = at(i) ?: continue; if (x is Err || (x is Double) != (v is Double || v == null)) continue; if (order(x, v) <= 0) f = i else break }; return f }
            val t = if (v is String && v.any { it in "<>=" }) { x: Any? -> x is String && x.equals(v, true) } else test(v ?: 0.0)
            for (i in 0 until size) if (t(at(i))) return i
            return -1
        }
    }
}
