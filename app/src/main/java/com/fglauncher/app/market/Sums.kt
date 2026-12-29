package com.fglauncher.app.market

import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sqrt

/** As contas das telas de Cotações. */
internal object Sums {
    /** A média dos últimos [n] valores em cada ponto. Antes de haver [n], nulo. */
    fun average(v: List<Double>, n: Int): List<Double?> { var s = 0.0; return v.mapIndexed { i, x -> s += x; if (i >= n) s -= v[i - n]; if (i >= n - 1) s / n else null } }

    /** O índice de força relativa, de 0 a 100, com o alisamento de quem o criou, Welles Wilder. */
    fun strength(v: List<Double>, n: Int = 14): List<Double?> {
        if (v.size <= n) return v.map { null }
        val out = arrayOfNulls<Double>(v.size); var up = 0.0; var down = 0.0
        for (i in 1..n) { val d = v[i] - v[i - 1]; if (d > 0) up += d else down -= d }
        up /= n; down /= n; out[n] = index(up, down)
        for (i in n + 1 until v.size) { val d = v[i] - v[i - 1]; up = (up * (n - 1) + d.coerceAtLeast(0.0)) / n; down = (down * (n - 1) + (-d).coerceAtLeast(0.0)) / n; out[i] = index(up, down) }
        return out.toList()
    }
    private fun index(up: Double, down: Double) = if (down == 0.0) if (up == 0.0) 50.0 else 100.0 else 100 - 100 / (1 + up / down)

    /** Quanto o preço costuma balançar em um ano, em por cento: o desvio das variações diárias. [days] é quantos dias por ano há preço. */
    fun swing(v: List<Double>, days: Int): Double? {
        if (v.size < 10) return null
        val r = v.zipWithNext { a, b -> if (a > 0 && b > 0) ln(b / a) else 0.0 }; val m = r.average()
        return sqrt(r.sumOf { (it - m) * (it - m) } / (r.size - 1)) * sqrt(days.toDouble()) * 100
    }
    /** A maior queda do período, do ponto mais alto ao mais baixo que veio depois, em por cento. */
    fun fall(v: List<Double>): Double { var top = Double.NEGATIVE_INFINITY; var worst = 0.0; for (x in v) { if (x > top) top = x; if (top > 0) worst = minOf(worst, (x / top - 1) * 100) }; return worst }

    /** O último valor até o instante [at]. Antes do primeiro, o primeiro. */
    fun value(bars: List<Bar>, at: Long): Double? { if (bars.isEmpty()) return null; var lo = 0; var hi = bars.size - 1; if (bars[0].at > at) return bars[0].close; while (lo < hi) { val m = (lo + hi + 1) / 2; if (bars[m].at <= at) lo = m else hi = m - 1 }; return bars[lo].close }
    /** Uma história em dólar passada para outra moeda, com o câmbio de cada dia, e não o de hoje. */
    fun turn(bars: List<Bar>, rate: List<Bar>): List<Bar> = if (rate.isEmpty()) bars else bars.map { b -> val r = value(rate, b.at) ?: 1.0; Bar(b.at, b.open * r, b.high * r, b.low * r, b.close * r, b.volume * r) }

    /** Quanto mudou desde [days] dias antes de [end], em por cento. Nulo se a história não vai até lá. O começo é o mesmo ponto em que o gráfico desse período começa, para os dois dizerem o mesmo número. */
    fun since(bars: List<Bar>, days: Int, end: Long = bars.lastOrNull()?.at ?: 0): Double? { val last = bars.lastOrNull() ?: return null; val at = end - days * 86_400L; if (bars.first().at > at + 5 * 86_400L) return null; val v = bars.firstOrNull { it.at >= at }?.close ?: return null; return if (v == 0.0) null else (last.close / v - 1) * 100 }
    /** E desde o começo do ano. */
    fun year(bars: List<Bar>): Double? { val last = bars.lastOrNull() ?: return null; val at = LocalDate.of(dayOf(last.at).year, 1, 1).stamp() - 1; if (bars.first().at > at) return null; return value(bars, at)?.let { (last.close / it - 1) * 100 } }

    /** Uma história comprida demais para a largura do gráfico: junta os vizinhos sem perder a máxima nem a mínima. */
    fun thin(bars: List<Bar>, most: Int): List<Bar> {
        if (bars.size <= most || most < 2) return bars
        val step = (bars.size + most - 1) / most
        // Conta-se do fim para o começo: o último ponto é o de agora, e precisa estar inteiro.
        return bars.reversed().chunked(step).map { g -> val l = g.reversed(); Bar(l.last().at, l.first().open, l.maxOf { it.high }, l.minOf { it.low }, l.last().close, l.sumOf { it.volume }) }.reversed()
    }

    /** Os números redondos da régua, de [low] a [high]. */
    fun ruler(low: Double, high: Double, want: Int): List<Double> {
        val span = high - low; if (span <= 0 || !span.isFinite()) return listOf(low)
        val raw = span / want; val p = 10.0.pow(Math.floor(Math.log10(raw))); val step = listOf(1.0, 2.0, 2.5, 5.0, 10.0).first { it * p >= raw * 0.999 } * p
        val out = ArrayList<Double>(); var v = Math.ceil(low / step) * step; while (v <= high + step * 1e-6 && out.size < 20) { out += if (abs(v) < step * 1e-9) 0.0 else v; v += step }
        return out
    }

    /** O fator de crescimento de um juro por dia, somado dia a dia, entre dois instantes. */
    fun daily(bars: List<Bar>, from: Long): Double = bars.filter { it.at >= from }.fold(1.0) { a, b -> a * (1 + b.close / 100) }
    /** O mesmo com um valor por mês. O mês em que se entrou não conta inteiro: começa no seguinte. */
    fun monthly(bars: List<Bar>, from: Long): Double { val d = dayOf(from); val start = LocalDate.of(d.year, d.month, 1).let { if (d.dayOfMonth > 1) it.plusMonths(1) else it }.stamp(); return bars.filter { it.at >= start }.fold(1.0) { a, b -> a * (1 + b.close / 100) } }
    /** A poupança: rende de aniversário em aniversário, com a taxa do dia em que cada mês começou. */
    fun savings(bars: List<Bar>, from: Long, to: Long): Double {
        val by = bars.associateBy { it.at }; var day = dayOf(from); val end = dayOf(to); var f = 1.0; var n = 0
        // Quem deposita nos dias 29, 30 e 31 faz aniversário no dia 1º do mês seguinte.
        if (day.dayOfMonth > 28) day = day.plusMonths(1).withDayOfMonth(1)
        val start = day
        while (true) { val next = start.plusMonths((n + 1).toLong()); if (next > end) break; val v = by[start.plusMonths(n.toLong()).stamp()]?.close ?: value(bars, start.plusMonths(n.toLong()).stamp()) ?: break; f *= 1 + v / 100; n++ }
        return f
    }

    /** Quanto teria virado cada 100, dia a dia, com um juro por dia; com [monthly], um por mês, que só entra no fim do mês dele. */
    fun grow(bars: List<Bar>, from: Long, monthly: Boolean = false): List<Bar> { var f = 100.0; return listOf(Bar(from, f)) + bars.filter { it.at >= from }.map { b -> f *= 1 + b.close / 100; Bar(if (monthly) dayOf(b.at).plusMonths(1).stamp() - 86_400 else b.at, f) } }
    /** O mesmo com a poupança, um passo em cada aniversário. */
    fun piggy(bars: List<Bar>, from: Long, to: Long): List<Bar> { val out = arrayListOf(Bar(from, 100.0)); var d = dayOf(from); while (true) { d = d.plusMonths(1); if (d.stamp() > to) break; out += Bar(d.stamp(), 100 * savings(bars, from, d.stamp())) }; out += Bar(to, out.last().close); return out }

    // ---- O mapa ----

    /** Um retângulo do mapa, em partes da largura e da altura. */
    class Tile(val index: Int, val x: Float, val y: Float, val w: Float, val h: Float)
    /** Reparte uma folha de [w] por [h] em pedaços do tamanho de cada peso, o mais quadrados que der (Bruls, Huizing e van Wijk). */
    fun map(weights: List<Double>, w: Float, h: Float): List<Tile> {
        val total = weights.sum(); if (weights.isEmpty() || total <= 0) return emptyList()
        val area = weights.map { it / total * w * h }; val out = ArrayList<Tile>(); var x = 0f; var y = 0f; var rw = w; var rh = h; var i = 0
        fun worst(row: List<Double>, side: Float): Double { val s = row.sum(); return maxOf(side * side * row.max() / (s * s), s * s / (side * side * row.min())) }
        while (i < area.size) {
            val side = minOf(rw, rh); val row = ArrayList<Double>(); val from = i; row += area[i]; i++
            while (i < area.size && worst(row + area[i], side) <= worst(row, side)) { row += area[i]; i++ }
            val s = row.sum().toFloat(); val thick = if (side > 0) s / side else 0f; var at = 0f
            row.forEachIndexed { n, a -> val long = if (thick > 0) (a / thick).toFloat() else 0f; out += if (rw >= rh) Tile(from + n, x, y + at, thick, long) else Tile(from + n, x + at, y, long, thick); at += long }
            if (rw >= rh) { x += thick; rw -= thick } else { y += thick; rh -= thick }
        }
        return out
    }

    // ---- Renda fixa ----

    /** O imposto de renda da renda fixa, em por cento do ganho, conforme os dias. */
    fun tax(days: Int) = if (days <= 180) 22.5 else if (days <= 360) 20.0 else if (days <= 720) 17.5 else 15.0
    /** O IOF de quem tira o dinheiro antes de 30 dias, em por cento do ganho. */
    private val IOF = intArrayOf(96, 93, 90, 86, 83, 80, 76, 73, 70, 66, 63, 60, 56, 53, 50, 46, 43, 40, 36, 33, 30, 26, 23, 20, 16, 13, 10, 6, 3)
    fun iof(days: Int) = if (days < 1) 100 else IOF.getOrElse(days - 1) { 0 }
    /** Lei 15.588, de 2026: LCI e LCA emitidas a partir de 1º de janeiro de 2027 pagam 5% sobre o ganho. As de antes continuam isentas. */
    fun letterTax(day: LocalDate) = if (day.year >= 2027) 5.0 else 0.0

    /** Quanto sobra de um investimento, já sem o imposto. */
    class Net(val gross: Double, val tax: Double, val net: Double)
    enum class Paper { SELIC, CDB, LETTER, SAVINGS }
    /**
     * [year] é o juro por ano, em por cento, e [share] a parte dele que o papel paga. A conta supõe que os juros de hoje não mudem até o
     * fim, o que ninguém sabe: a tela diz isso.
     */
    fun net(paper: Paper, amount: Double, months: Int, year: Double, share: Double, savings: Double, today: LocalDate): Net {
        val end = today.plusMonths(months.toLong()); val days = (end.toEpochDay() - today.toEpochDay()).toInt()
        if (paper == Paper.SAVINGS) { val g = amount * (1 + savings / 100).pow(months); return Net(g, 0.0, g) }
        // Os papéis atrelados ao CDI rendem uma parte dele por dia útil: 252 num ano.
        val work = days * 252.0 / 365; val perDay = (1 + year / 100).pow(1 / 252.0) - 1; var g = amount * (1 + perDay * share / 100).pow(work)
        // A bolsa cobra 0,20% por ano para guardar os títulos públicos; no Tesouro Selic, só do que passa de dez mil reais.
        if (paper == Paper.SELIC) g -= (amount - 10_000).coerceAtLeast(0.0) * 0.002 * days / 365
        val gain = (g - amount).coerceAtLeast(0.0); val short = gain * iof(days) / 100; val t = short + (gain - short) * (if (paper == Paper.LETTER) letterTax(today) else tax(days)) / 100
        return Net(g, t, g - t)
    }
}
