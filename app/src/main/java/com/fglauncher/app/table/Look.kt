package com.fglauncher.app.table

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.LocalDate
import java.time.chrono.IsoChronology
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.time.format.FormatStyle
import java.util.Currency
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor

/** Como um valor entra e aparece: o que a pessoa digita vira número, dinheiro, data ou texto, e volta a aparecer do jeito dela. */
object Look {
    /** O que o idioma pede. Perguntar ao Android a cada casa custaria segundos numa planilha grande: cada fio de execução pergunta uma vez. */
    private class Ways(val l: Locale) {
        val signs: DecimalFormatSymbols = DecimalFormatSymbols.getInstance(l)
        val dot = if (signs.decimalSeparator == ',' || signs.decimalSeparator == '٫') ',' else '.'; val group = if (dot == ',') '.' else ','
        val money = runCatching { Currency.getInstance(l).getSymbol(l) }.getOrDefault("$").replace("\u00a0", " ").trim()
        val cash = listOf(money, "R$", "US$", "$", "€", "£")
        val short = runCatching { DateTimeFormatterBuilder.getLocalizedDateTimePattern(FormatStyle.SHORT, null, IsoChronology.INSTANCE, l) }.getOrDefault("dd/MM/yyyy")
        val monthFirst = short.indexOf('M').let { it >= 0 && it < short.indexOf('d') } && !short.startsWith("y")
        val number: Regex; init { val g = Regex.escape("$group"); val d = Regex.escape("$dot"); number = Regex("(\\d{1,3}(?:[$g ]\\d{3})+|\\d+)?(?:$d(\\d*))?(?:[eE]([+-]?\\d{1,3}))?") }
        val day: DateTimeFormatter = DateTimeFormatter.ofPattern(short.replace(Regex("y+"), "yyyy").replace(Regex("(?<!M)M(?!M)"), "MM").replace(Regex("(?<!d)d(?!d)"), "dd"), l)
        private val forms = HashMap<Int, DecimalFormat>()
        fun form(digits: Int, grouped: Boolean) = forms.getOrPut(digits * 2 + if (grouped) 1 else 0) { DecimalFormat(if (grouped) "#,##0" else "0", signs).apply { minimumFractionDigits = digits; maximumFractionDigits = digits; roundingMode = RoundingMode.HALF_UP } }
        val plain by lazy { DecimalFormat("0.##########", signs) }
    }
    private val here = ThreadLocal<Ways>()
    private fun ways(l: Locale) = here.get()?.takeIf { it.l == l } ?: Ways(l).also(here::set)

    private fun signs(l: Locale) = ways(l).signs
    fun money(l: Locale): String = ways(l).money

    // ---- O que a pessoa digita ----

    /** O texto digitado, já entendido. O estilo só traz o formato: quem recebe decide se o aceita. */
    fun read(raw: String, l: Locale): Cell {
        val s = raw.trim().replace('\u00a0', ' ')
        if (s.isEmpty()) return Cell(t = if (raw.isEmpty()) "" else raw)
        if (raw.startsWith("'")) return Cell(t = raw.drop(1), s = Style.shape(0, Shape.TEXT))
        when (s.uppercase(Locale.ROOT)) { "VERDADEIRO", "TRUE" -> return Cell(b = true); "FALSO", "FALSE" -> return Cell(b = false) }
        if (s.length > 40 || s.none(Char::isDigit) || s[0].isLetter() && !s.startsWith(money(l), true)) return Cell(t = raw)
        number(s, l)?.let { return it }
        date(s, l)?.let { return it }
        return Cell(t = raw)
    }

    private fun number(text: String, l: Locale): Cell? {
        var s = text; var shape = Shape.AUTO; var minus = false
        if (s.startsWith("(") && s.endsWith(")")) { s = s.drop(1).dropLast(1).trim(); minus = true }
        fun sign() { if (s.startsWith("-") || s.startsWith("−")) { minus = !minus; s = s.drop(1).trim() } else if (s.startsWith("+")) s = s.drop(1).trim() }
        sign(); for (m in ways(l).cash) if (s.startsWith(m, true)) { s = s.drop(m.length).trim(); shape = Shape.MONEY; sign(); break }
        if (s.endsWith("%")) { s = s.dropLast(1).trim(); shape = Shape.PERCENT }
        val k = ways(l); val m = k.number.matchEntire(s) ?: return if (k.group == '.' && LOOSE.matches(s)) wrap(s.toDouble(), s.substringAfter('.').length, shape, minus, false) else null
        val whole = m.groupValues[1]; val part = m.groupValues[2]; if (whole.isEmpty() && part.isEmpty()) return null
        val n = (whole.filter(Char::isDigit).ifEmpty { "0" } + "." + part.ifEmpty { "0" } + if (m.groupValues[3].isEmpty()) "" else "E" + m.groupValues[3]).toDoubleOrNull() ?: return null
        return wrap(n, part.length, shape, minus, whole.any { !it.isDigit() })
    }
    private fun wrap(n: Double, digits: Int, shape: Shape, minus: Boolean, grouped: Boolean): Cell {
        val kind = if (shape == Shape.AUTO && grouped) Shape.NUMBER else shape; val v = (if (shape == Shape.PERCENT) BigDecimal(n.toString()).divide(BigDecimal(100)).toDouble() else n) * if (minus) -1 else 1
        return Cell(n = if (v == 0.0) 0.0 else v, s = if (kind == Shape.AUTO) 0 else Style.digits(Style.shape(0, kind), if (kind == Shape.MONEY) 2 else digits.coerceAtMost(6)))
    }

    /** Um número com ponto no lugar da vírgula, que não pode ser milhar. */
    private val LOOSE = Regex("""\d+\.\d{1,2}|\d+\.\d{4,}""")
    private val HOUR = Regex("""(\d{1,2}):(\d{2})(?::(\d{2}))?"""); private val DAY = Regex("""(\d{1,4})([/.\-])(\d{1,2})(?:\2(\d{1,4}))?""")
    private fun hour(s: String): Double? { val m = HOUR.matchEntire(s) ?: return null; val (h, i, c) = m.destructured; val x = h.toInt(); val y = i.toInt(); val z = c.ifEmpty { "0" }.toInt(); return if (y < 60 && z < 60 && x < 100) (x * 3600 + y * 60 + z) / 86_400.0 else null }
    private fun date(s: String, l: Locale): Cell? {
        hour(s)?.let { return Cell(n = it, s = Style.shape(0, Shape.TIME)) }
        val bits = s.split(' ', 'T').filter { it.isNotEmpty() }; if (bits.size > 2) return null
        val at = if (bits.size == 2) hour(bits[1]) ?: return null else null
        val m = DAY.matchEntire(bits[0]) ?: return null; val a = m.groupValues[1]; val b = m.groupValues[3].toInt(); val c = m.groupValues[4]
        if (m.groupValues[2] != "/" && c.isEmpty()) return null
        val d = runCatching {
            if (a.length == 4) LocalDate.of(a.toInt(), b, c.toInt()) else {
                val y = when (c.length) { 0 -> LocalDate.now().year; 1, 2 -> c.toInt().let { if (it < 60) 2000 + it else 1900 + it }; 4 -> c.toInt(); else -> return null }
                if (monthFirst(l)) LocalDate.of(y, a.toInt(), b) else LocalDate.of(y, b, a.toInt())
            }
        }.getOrNull() ?: return null
        return Cell(n = Days.of(d) + (at ?: 0.0), s = Style.shape(0, if (at == null) Shape.DATE else Shape.BOTH))
    }
    private fun monthFirst(l: Locale) = ways(l).monthFirst

    // ---- O que aparece ----

    fun show(v: Any?, style: Int, g: Tongue, l: Locale): String = when (v) {
        null -> ""; is String -> v; is Boolean -> bool(v, g); is Err -> if (g.pt) Names.errors.firstOrNull { it.first == v.s }?.second ?: v.s else v.s
        is Double -> number(v, Style.shape(style), Style.digits(style), l); else -> "$v"
    }
    fun bool(v: Boolean, g: Tongue) = if (g.pt) (if (v) "VERDADEIRO" else "FALSO") else if (v) "TRUE" else "FALSE"

    fun number(n: Double, shape: Shape, digits: Int, l: Locale): String = when (shape) {
        Shape.AUTO -> if (digits < 0) plain(n, l) else fixed(n, digits, false, l)
        Shape.NUMBER -> if (digits < 0) fixed(n, if (n == floor(n)) 0 else 2, true, l) else fixed(n, digits, true, l)
        Shape.MONEY -> (if (n < 0) "-" else "") + money(l) + " " + fixed(abs(n), if (digits < 0) 2 else digits, true, l)
        Shape.PERCENT -> fixed(BigDecimal(n.toString()).multiply(BigDecimal(100)).toDouble(), if (digits < 0) 0 else digits, false, l) + "%"
        Shape.DATE -> day(Days.date(n), l); Shape.TIME -> clock(n, l); Shape.BOTH -> Days.time(n).let { day(it.toLocalDate(), l) + " " + it.toLocalTime().format(DateTimeFormatter.ofPattern("HH:mm")) }
        Shape.TEXT -> plain(n, l)
    }
    private fun clock(n: Double, l: Locale): String { val s = Math.round(n * 86_400); val h = Math.floorDiv(s, 3600L); val m = Math.floorMod(s, 3600L) / 60; val c = Math.floorMod(s, 60L); return String.format(l, if (c == 0L) "%02d:%02d" else "%02d:%02d:%02d", h, m, c) }
    fun day(d: LocalDate, l: Locale): String = d.format(ways(l).day)

    private fun fixed(n: Double, digits: Int, grouped: Boolean, l: Locale): String = ways(l).form(digits, grouped).format(BigDecimal(n.toString())).let { if (it.startsWith("-") && it.none { c -> c in '1'..'9' }) it.drop(1) else it }

    /** Um número sem enfeite: até onze algarismos, sem a poeira das contas do computador. */
    fun plain(n: Double, l: Locale): String {
        if (n == 0.0) return "0"
        val a = abs(n); val b = BigDecimal(n).round(MathContext(if (a >= 1e11) 15 else 11))
        if (a >= 1e15 || a < 1e-7) return DecimalFormat("0.#####E0", signs(l)).format(n)
        return ways(l).plain.format(b)
    }

    /** O que se edita numa casa: o número inteiro, sem arredondar, ou a conta com o sinal de igual. */
    fun edit(x: Cell?, g: Tongue, l: Locale): String = when {
        x == null -> ""; x.f.isNotEmpty() -> "=" + Formula.show(x.f, g)
        x.n != null -> when (Style.shape(x.s)) {
            Shape.DATE -> if (x.n == floor(x.n)) day(Days.date(x.n), l) else number(x.n, Shape.BOTH, -1, l); Shape.TIME -> clock(x.n, l); Shape.BOTH -> number(x.n, Shape.BOTH, -1, l)
            Shape.PERCENT -> exact(BigDecimal(x.n.toString()).multiply(BigDecimal(100)), l) + "%"; else -> exact(BigDecimal(x.n.toString()), l)
        }
        x.b != null -> bool(x.b, g)
        // Um texto que pareceria um número ou uma conta leva o apóstrofo que o Excel usa.
        else -> if (x.t.startsWith("=") || x.t.startsWith("'") || read(x.t, l).let { it.n != null || it.b != null }) "'" + x.t else x.t
    }
    private fun exact(b: BigDecimal, l: Locale) = b.stripTrailingZeros().let { if (it.scale() < 0) it.setScale(0) else it }.toPlainString().replace('.', if (signs(l).decimalSeparator.let { d -> d == ',' || d == '٫' }) ',' else '.')

    /** Uma casa a partir do que foi digitado nela, com o estilo que ela já tinha. */
    fun typed(raw: String, was: Int, g: Tongue, l: Locale): Cell {
        if (raw.isEmpty()) return Cell(s = was)
        if (raw.length > 1 && raw[0] == '=') return Cell(f = Formula.file(raw.drop(1), g), s = was)
        if (Style.shape(was) == Shape.TEXT) return Cell(t = raw.removePrefix("'"), s = was)
        val x = read(raw, l); val hint = Style.shape(x.s)
        // O formato vem junto do que foi digitado, a não ser que a casa já tivesse um.
        val s = if (hint == Shape.AUTO || Style.shape(was) != Shape.AUTO && !(hint in TIMES && Style.shape(was) !in TIMES)) was else Style.digits(Style.shape(was, hint), Style.digits(x.s))
        // Numa casa de porcentagem, "15" é 15%, e não 1500%.
        return if (x.n != null && Style.shape(was) == Shape.PERCENT && hint != Shape.PERCENT) Cell(n = BigDecimal(x.n.toString()).divide(BigDecimal(100)).toDouble(), s = was) else x.copy(s = s)
    }
    private val TIMES = setOf(Shape.DATE, Shape.TIME, Shape.BOTH)

    /** A função TEXTO: "0,00", "#.##0,00", "0%", "dd/mm/aaaa", "mmmm", "hh:mm". */
    fun pattern(n: Double, p: String, l: Locale): String {
        val low = p.lowercase(Locale.ROOT)
        if (low.any { it in "dhay" } && '0' !in low || low.matches(Regex("m+")) ) {
            var minute = false; val b = StringBuilder(); var i = 0
            while (i < low.length) { val c = low[i]; var e = i; while (e < low.length && low[e] == c) e++; val k = e - i; when (c) { 'd' -> b.append(if (k >= 3) "E".repeat(if (k == 3) 3 else 4) else "d".repeat(k)); 'a', 'y' -> b.append(if (k > 2) "yyyy" else "yy"); 'm' -> b.append((if (minute) "m" else "M").repeat(k.coerceAtMost(4))); 'h' -> { b.append("H".repeat(k.coerceAtMost(2))); minute = true }; 's' -> b.append("s".repeat(k.coerceAtMost(2))); '"' -> { val end = p.indexOf('"', i + 1).let { if (it < 0) p.length else it }; b.append("'" + p.substring(i + 1, end).replace("'", "''") + "'"); e = end + 1 }; else -> { if (c.isLetter()) b.append("'").append(p.substring(i, e)).append("'") else b.append(p, i, e); if (c != ':' && c != ' ') minute = false } }; i = e }
            return runCatching { Days.time(n).format(DateTimeFormatter.ofPattern(b.toString(), l)) }.getOrDefault(p)
        }
        val k = signs(l); val dot = if (k.decimalSeparator == ',') ',' else '.'; val group = if (dot == ',') '.' else ','
        val core = Regex("[#0?][#0?.,]*").find(p) ?: return p; val body = core.value.trimEnd(dot, group); val digits = body.substringAfter(dot, "").count { it in "#0?" }; val zeros = body.substringBefore(dot).count { it == '0' }; val pct = '%' in p
        val x = DecimalFormat(if (group in body.substringBefore(dot)) "#,##0" else "0", k).apply { minimumIntegerDigits = zeros.coerceAtLeast(if (body.startsWith("#") && zeros == 0) 0 else 1); minimumFractionDigits = body.substringAfter(dot, "").count { it == '0' }; maximumFractionDigits = digits; roundingMode = RoundingMode.HALF_UP }.format(BigDecimal(n.toString()).multiply(BigDecimal(if (pct) 100 else 1)))
        return p.substring(0, core.range.first).replace("\"", "") + x + p.substring(core.range.first + body.length).replace("\"", "")
    }

}
