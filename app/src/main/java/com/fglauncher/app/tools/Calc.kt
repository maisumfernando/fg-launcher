package com.fglauncher.app.tools

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/**
 * A calculadora. A conta é guardada como texto, com ponto decimal e os sinais que aparecem na tela (+ − × ÷ % √ ² ^ π), e
 * resolvida na ordem certa, em decimal: 0,1 + 0,2 dá 0,3. A porcentagem funciona como nas calculadoras de mesa: 200 + 10% dá 220.
 */
object Calc {
    private val M = MathContext(24, RoundingMode.HALF_EVEN)
    private val PI = BigDecimal("3.14159265358979323846264338")
    private const val OPS = "+−×÷^"

    class Bad(val zero: Boolean = false) : ArithmeticException()

    /** O resultado, ou nulo se a conta ainda não faz sentido. */
    fun value(text: String): BigDecimal? = runCatching { solve(text) }.getOrNull()

    fun solve(text: String): BigDecimal {
        var s = text.trimEnd { it in OPS || it == '(' || it == '√' }
        repeat(s.count { it == '(' } - s.count { it == ')' }) { s += ")" }
        if (s.isEmpty()) throw Bad()
        return Reader(s).all()
    }

    private class Term(val v: BigDecimal, val percent: Boolean)

    private class Reader(val s: String) {
        var i = 0
        fun peek() = s.getOrNull(i)
        fun all(): BigDecimal { val v = sum(); if (i < s.length) throw Bad(); return v.also { if (it.precision() - it.scale() > 60) throw Bad() } }

        fun sum(): BigDecimal {
            var v = product().v
            while (peek() == '+' || peek() == '−') { val minus = s[i++] == '−'; val t = product(); val x = if (t.percent) v.multiply(t.v, M) else t.v; v = if (minus) v.subtract(x, M) else v.add(x, M) }
            return v
        }

        fun product(): Term {
            val first = sign()
            var v = first.v; var alone = first.percent
            while (true) {
                val c = peek() ?: break
                when {
                    c == '×' -> { i++; v = v.multiply(sign().v, M); alone = false }
                    c == '÷' -> { i++; val d = sign().v; if (d.signum() == 0) throw Bad(zero = true); v = v.divide(d, M); alone = false }
                    // 2(3 + 4), 2π e 3√4 também são multiplicação.
                    c == '(' || c == 'π' || c == '√' || c.isDigit() -> { v = v.multiply(sign().v, M); alone = false }
                    else -> break
                }
            }
            return Term(v, alone)
        }

        fun sign(): Term = when (peek()) { '−' -> { i++; val t = sign(); Term(t.v.negate(), t.percent) }; '+' -> { i++; sign() }; else -> power() }

        fun power(): Term {
            var v: BigDecimal
            var percent = false
            v = when (peek()) { '√' -> { i++; root(power().v) }; '(' -> { i++; val x = sum(); if (peek() != ')') throw Bad(); i++; x }; 'π' -> { i++; PI }; else -> number() }
            while (true) when (peek()) {
                '²' -> { i++; v = v.multiply(v, M); percent = false }
                '%' -> { i++; v = v.divide(BigDecimal(100), M); percent = true }
                '^' -> { i++; v = raise(v, sign().v); percent = false }
                else -> break
            }
            return Term(v, percent)
        }

        fun number(): BigDecimal {
            val from = i
            while (peek()?.let { it.isDigit() || it == '.' } == true) i++
            return s.substring(from, i).let { if (it == ".") "0" else it }.toBigDecimalOrNull() ?: throw Bad()
        }

        fun root(x: BigDecimal): BigDecimal { if (x.signum() < 0) throw Bad(); return if (x.signum() == 0) x else x.sqrtBy() }

        private fun BigDecimal.sqrtBy(): BigDecimal {
            var g = BigDecimal(Math.sqrt(toDouble())).round(M)
            if (g.signum() == 0) return g
            repeat(4) { g = g.add(this.divide(g, M), M).divide(BigDecimal(2), M) }
            return g
        }

        fun raise(b: BigDecimal, e: BigDecimal): BigDecimal {
            val whole = runCatching { e.intValueExact() }.getOrNull()
            if (whole != null && whole in -999..999) { if (whole < 0 && b.signum() == 0) throw Bad(zero = true); return if (whole >= 0) b.pow(whole, M) else BigDecimal.ONE.divide(b.pow(-whole, M), M) }
            val r = Math.pow(b.toDouble(), e.toDouble())
            if (r.isNaN() || r.isInfinite()) throw Bad()
            return BigDecimal(r).round(MathContext(14))
        }
    }

    /** Aperta uma tecla: [text] é a conta até agora. Impede as combinações que só gerariam erro. */
    fun press(text: String, key: String): String {
        val last = text.lastOrNull()
        return when (key) {
            "C" -> ""
            "<" -> text.dropLast(1)
            "( )" -> { val open = text.count { it == '(' } - text.count { it == ')' }; if (open > 0 && last != null && (last.isDigit() || last in ")%²π.")) "$text)" else "$text(" }
            "±" -> flip(text)
            "." -> { val n = text.takeLastWhile { it.isDigit() || it == '.' }; if ('.' in n) text else if (n.isEmpty()) text + "0." else "$text." }
            "%", "²" -> if (last != null && (last.isDigit() || last in ")π²%")) text + key else text
            "+", "×", "÷", "−", "^" -> when {
                last == null || last == '(' || last == '√' -> if (key == "−") text + key else text
                last == '−' && text.dropLast(1).lastOrNull().let { it == null || it in "(√×÷^" } -> if (key == "−") text else text.dropLast(1).let { if (it.isEmpty() || it.last() in "(√") it else it.dropLast(1) + key }
                last in OPS -> if (key == "−" && last in "×÷^") text + key else text.dropLast(1) + key
                else -> text + key
            }
            else -> if (text.length >= 80) text else if (text.takeLastWhile { it.isDigit() || it == '.' } == "0" && key.all { it.isDigit() }) text.dropLast(1) + key else text + key
        }
    }

    private fun flip(text: String): String {
        val n = text.takeLastWhile { it.isDigit() || it == '.' }
        if (n.isEmpty()) return text
        val head = text.dropLast(n.length)
        return if (head.endsWith("(−")) head.dropLast(2) + n else if (head == "−") n else if (head.isEmpty()) "−$n" else "$head(−$n"
    }

    /** O número como se escreve no idioma: até doze casas, sem zeros sobrando; os muito grandes, em potência de dez. */
    fun show(v: BigDecimal, locale: Locale, places: Int = 10): String {
        val sym = DecimalFormatSymbols(locale)
        val r = v.round(MathContext(14, RoundingMode.HALF_EVEN))
        if (r.signum() == 0) return "0"
        val size = r.precision() - r.scale()
        if (size > 15 || size < -7) return DecimalFormat("0.########E0", sym).format(r).replace("E", " × 10^").replace('-', '−')
        return DecimalFormat("#,##0." + "#".repeat(if (size < 0) 14 else places), sym).apply { roundingMode = RoundingMode.HALF_UP }.format(r).replace('-', '−')
    }

    /** O resultado de volta para dentro da conta. */
    fun raw(v: BigDecimal): String = v.round(MathContext(14, RoundingMode.HALF_EVEN)).stripTrailingZeros().toPlainString().replace('-', '−')

    /** A conta como aparece na tela, com separador de milhar e o decimal do idioma. */
    fun pretty(text: String, locale: Locale): String {
        val sym = DecimalFormatSymbols(locale)
        return Regex("""\d+\.?\d*""").replace(text) { m ->
            val whole = m.value.substringBefore('.')
            val group = whole.reversed().chunked(3).joinToString(sym.groupingSeparator.toString()) { it }.reversed()
            if ('.' in m.value) group + sym.decimalSeparator + m.value.substringAfter('.') else group
        }.replace(Regex("([+×÷])"), " $1 ").replace(Regex("(?<=[\\d)%²π])−"), " − ")
    }
}

/** Uma unidade: quanto vale na unidade de base da categoria e, para temperatura, o deslocamento. */
data class Measure(val id: String, val name: String, val factor: BigDecimal, val shift: BigDecimal = BigDecimal.ZERO)

object Convert {
    /** Primeiro para a base, depois para a outra. */
    fun run(v: BigDecimal, from: Measure, to: Measure): BigDecimal {
        val m = MathContext(24)
        return v.multiply(from.factor, m).add(from.shift, m).subtract(to.shift, m).divide(to.factor, m)
    }
}

/** Feriados nacionais do Brasil. [free] marca os que são ponto facultativo. */
data class Holiday(val day: Int, val month: Int, val name: String, val free: Boolean = false)

object Holidays {
    /** A Páscoa, pelo algoritmo de Meeus, Jones e Butcher. */
    fun easter(y: Int): java.time.LocalDate {
        val a = y % 19; val b = y / 100; val c = y % 100
        val h = (19 * a + b - b / 4 - (b - (b + 8) / 25 + 1) / 3 + 15) % 30
        val l = (32 + 2 * (b % 4) + 2 * (c / 4) - h - c % 4) % 7
        val m = (a + 11 * h + 22 * l) / 451
        return java.time.LocalDate.of(y, (h + l - 7 * m + 114) / 31, (h + l - 7 * m + 114) % 31 + 1)
    }

    fun brazil(y: Int): List<Holiday> {
        val e = easter(y)
        fun at(days: Long, name: String, free: Boolean = false) = e.plusDays(days).let { Holiday(it.dayOfMonth, it.monthValue, name, free) }
        return listOfNotNull(
            Holiday(1, 1, "Confraternização Universal"), at(-48, "Carnaval", true), at(-47, "Carnaval", true), at(-2, "Sexta-feira Santa"),
            Holiday(21, 4, "Tiradentes"), Holiday(1, 5, "Dia do Trabalho"), at(60, "Corpus Christi", true), Holiday(7, 9, "Independência do Brasil"),
            Holiday(12, 10, "Nossa Senhora Aparecida"), Holiday(2, 11, "Finados"), Holiday(15, 11, "Proclamação da República"),
            Holiday(20, 11, "Dia da Consciência Negra").takeIf { y >= 2024 }, Holiday(25, 12, "Natal"),
        ).sortedBy { it.month * 100 + it.day }
    }
}
