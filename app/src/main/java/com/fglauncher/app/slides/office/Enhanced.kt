package com.fglauncher.app.slides.office

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/** As formas do LibreOffice: um caminho escrito com contas, que dependem do tamanho da forma e das alças que a pessoa arrastou. */
internal class Enhanced(private val g: Node, private val w: Double, private val h: Double, private val stroked: Boolean, private val filled: Boolean) {
    private val view = g["svg:viewBox"].orEmpty().split(' ').mapNotNull { it.toDoubleOrNull() }.takeIf { it.size == 4 && it[2] != 0.0 && it[3] != 0.0 }
    // Sem caixa própria, o caminho está em centésimos de milímetro.
    private val left = view?.get(0) ?: 0.0
    private val top = view?.get(1) ?: 0.0
    private val vw = view?.get(2) ?: (w / PX)
    private val vh = view?.get(3) ?: (h / PX)
    private val mods = g["draw:modifiers"].orEmpty().trim().split(Regex("[ ,]+")).mapNotNull { it.toDoubleOrNull() }
    private val sums = g.all("equation").associate { it["draw:name"].orEmpty() to it["draw:formula"].orEmpty() }
    private val done = HashMap<String, Double>()

    private fun value(t: String): Double = when { t.startsWith("?") -> sum(t.drop(1)); t.startsWith("$") -> mods.getOrElse(t.drop(1).toIntOrNull() ?: -1) { 0.0 }; else -> t.toDoubleOrNull() ?: name(t) }
    private fun sum(k: String): Double { done[k]?.let { return it }; done[k] = 0.0; val f = sums[k] ?: return 0.0; val v = runCatching { Sum(f).all() }.getOrDefault(0.0).let { if (it.isFinite()) it else 0.0 }; done[k] = v; return v }
    private fun name(t: String): Double = when (t) {
        "pi" -> PI; "left" -> left; "top" -> top; "right" -> left + vw; "bottom" -> top + vh; "width" -> vw; "height" -> vh; "logwidth" -> w / PX; "logheight" -> h / PX
        "hasstroke" -> if (stroked) 1.0 else 0.0; "hasfill" -> if (filled) 1.0 else 0.0; else -> 0.0
    }

    /** Uma conta como `if(0-$0 ,0,?f3 *2)`, lida da esquerda para a direita com a ordem de sempre. */
    private inner class Sum(private val s: String) {
        private var i = 0
        fun all(): Double = plus()
        private fun skip() { while (i < s.length && s[i] <= ' ') i++ }
        private fun eat(c: Char): Boolean { skip(); if (i < s.length && s[i] == c) { i++; return true }; return false }
        private fun plus(): Double { var v = times(); while (true) { if (eat('+')) v += times() else if (eat('-')) v -= times() else return v } }
        private fun times(): Double { var v = one(); while (true) { if (eat('*')) v *= one() else if (eat('/')) { val d = one(); v = if (d == 0.0) 0.0 else v / d } else return v } }
        private fun one(): Double {
            if (eat('-')) return -one(); if (eat('+')) return one()
            if (eat('(')) { val v = plus(); eat(')'); return v }
            skip(); val a = i; check(++deep < 20_000) { "conta sem fim" }
            if (i < s.length && (s[i].isDigit() || s[i] == '.')) { while (i < s.length && (s[i].isDigit() || s[i] == '.' || (s[i] == 'e' || s[i] == 'E') || (s[i] == '-' || s[i] == '+') && s[i - 1].lowercaseChar() == 'e')) i++; return s.substring(a, i).toDoubleOrNull() ?: 0.0 }
            if (i < s.length && (s[i] == '?' || s[i] == '$')) i++
            while (i < s.length && (s[i].isLetterOrDigit() || s[i] == '_')) i++
            val word = s.substring(a, i); if (word.isEmpty()) { i = s.length; return 0.0 }
            if (word[0] == '?' || word[0] == '$' || !eat('(')) return value(word)
            val v = ArrayList<Double>(); do v += plus() while (eat(',')); eat(')'); fun p(k: Int) = v.getOrElse(k) { 0.0 }
            return when (word) { "abs" -> abs(p(0)); "sqrt" -> sqrt(maxOf(0.0, p(0))); "sin" -> sin(p(0)); "cos" -> cos(p(0)); "tan" -> tan(p(0)); "atan" -> atan(p(0)); "atan2" -> atan2(p(0), p(1)); "min" -> minOf(p(0), p(1)); "max" -> maxOf(p(0), p(1)); "if" -> if (p(0) > 0) p(1) else p(2); else -> 0.0 }
        }
    }
    private var deep = 0

    /** Os comandos são letras maiúsculas, às vezes coladas umas nas outras ou no número seguinte; os nomes são sempre minúsculos. */
    private fun cut(s: String): List<String> {
        val out = ArrayList<String>(); var i = 0
        while (i < s.length) {
            val c = s[i]; val a = i
            when {
                c <= ' ' || c == ',' -> { i++; continue }
                c.isUpperCase() -> i++
                c == '?' || c == '$' || c.isLetter() -> { i++; while (i < s.length && (s[i].isLowerCase() || s[i].isDigit() || s[i] == '_')) i++ }
                else -> { i++; while (i < s.length && (s[i].isDigit() || s[i] == '.' || s[i] == 'e' || s[i] == '-' && s[i - 1] == 'e')) i++ }
            }
            out += s.substring(a, i)
        }
        return out
    }

    fun shape(): Shape {
        val kx = w / vw; val ky = h / vh; val words = cut((g["drawooo:enhanced-path"] ?: g["draw:enhanced-path"]).orEmpty())
        val out = ArrayList<Stroke>(); var p = Path2(kx, ky); var fill = true; var line = true; var shade = ""; var fresh = true
        fun x(v: Double) = v - left
        fun y(v: Double) = v - top
        fun end() { if (!p.empty) out += Stroke(p.toString(), if (!fill) "n" else shade, line); p = Path2(kx, ky); fill = true; line = true; fresh = true }
        fun go(a: Double, b: Double) { if (fresh || p.empty) p.move(a, b) else if (abs(p.x - a) > 1e-6 || abs(p.y - b) > 1e-6) p.line(a, b); fresh = false }
        /** Do raio que passa por um ponto ao que passa pelo outro, no sentido do relógio ou no contrário. */
        fun box(v: List<Double>, clock: Boolean, join: Boolean) {
            val cx = x((v[0] + v[2]) / 2); val cy = y((v[1] + v[3]) / 2); val rx = abs(v[2] - v[0]) / 2; val ry = abs(v[3] - v[1]) / 2; if (rx == 0.0 || ry == 0.0) return
            val s = atan2((y(v[5]) - cy) / ry, (x(v[4]) - cx) / rx); var e = atan2((y(v[7]) - cy) / ry, (x(v[6]) - cx) / rx)
            if (clock) while (e <= s + 1e-9) e += 2 * PI else while (e >= s - 1e-9) e -= 2 * PI
            val a = cx + rx * cos(s); val b = cy + ry * sin(s); if (join) go(a, b) else { p.move(a, b); fresh = false }; p.turn(cx, cy, rx, ry, s, e)
        }
        fun turn(v: List<Double>, join: Boolean) {
            val s = v[4] * PI / 180; var e = v[5] * PI / 180; if (abs(e - s) < 1e-9) return; if (e < s) e += 2 * PI; val cx = x(v[0]); val cy = y(v[1])
            val a = cx + v[2] * cos(s); val b = cy + v[3] * sin(s); if (join) go(a, b) else { p.move(a, b); fresh = false }; p.turn(cx, cy, v[2], v[3], s, minOf(e, s + 2 * PI))
        }
        var i = 0; var c = ' '; var flat = true
        while (i < words.size && out.size < 2_000) {
            val t = words[i]; if (t.length == 1 && t[0].isUpperCase()) {
                c = t[0]; i++
                when (c) { 'Z' -> p.close(); 'N' -> end(); 'F' -> fill = false; 'S' -> line = false; 'H' -> shade = "d"; 'I' -> shade = "dl"; 'J' -> shade = "l"; 'K' -> shade = "ll"; 'X' -> flat = true; 'Y' -> flat = false }
                continue
            }
            val need = when (c) { 'M', 'L', 'X', 'Y' -> 2; 'Q', 'G' -> 4; 'C', 'T', 'U' -> 6; 'A', 'B', 'V', 'W' -> 8; else -> 0 }
            if (need == 0) { i++; continue }; if (i + need > words.size) break
            val v = words.subList(i, i + need).map(::value); i += need
            when (c) {
                'M' -> { p.move(x(v[0]), y(v[1])); fresh = false; c = 'L' }
                'L' -> p.line(x(v[0]), y(v[1]))
                'C' -> p.cube(x(v[0]), y(v[1]), x(v[2]), y(v[3]), x(v[4]), y(v[5]))
                'Q' -> p.quad(x(v[0]), y(v[1]), x(v[2]), y(v[3]))
                'G' -> p.arc(v[0], v[1], v[2] * PI / 180, v[3] * PI / 180)
                'T' -> turn(v, true); 'U' -> turn(v, false)
                'A' -> box(v, false, true); 'B' -> box(v, false, false); 'W' -> box(v, true, true); 'V' -> box(v, true, false)
                'X', 'Y' -> { val a = x(v[0]); val b = y(v[1]); val x0 = p.x; val y0 = p.y; val k = 0.5523; if (flat) p.cube(x0 + (a - x0) * k, y0, a, b - (b - y0) * k, a, b) else p.cube(x0, y0 + (b - y0) * k, a - (a - x0) * k, b, a, b); flat = !flat }
            }
        }
        end()
        val area = g["draw:text-areas"].orEmpty().trim().split(Regex(" +")).take(4).takeIf { it.size == 4 }?.map(::value)?.let { doubleArrayOf(x(it[0]) * kx, y(it[1]) * ky, x(it[2]) * kx, y(it[3]) * ky) }
        return Shape(out, area?.takeIf { it[2] > it[0] && it[3] > it[1] })
    }

    companion object {
        /** Um centésimo de milímetro, em pontos de tela. */
        const val PX = 96 / 2540.0

        /** Estica um caminho de SVG já pronto. As letras minúsculas são distâncias, e só as maiúsculas têm de descontar a origem. */
        fun svg(d: String, x0: Double, y0: Double, kx: Double, ky: Double): String {
            val b = StringBuilder(d.length); var i = 0; var c = ' '; var k = 0
            fun num(): Double? { while (i < d.length && (d[i] <= ' ' || d[i] == ',')) i++; val a = i; if (i < d.length && (d[i] == '-' || d[i] == '+')) i++; var dot = false; while (i < d.length && (d[i].isDigit() || d[i] == '.' && !dot || d[i] == 'e' || d[i] == 'E' || (d[i] == '-' || d[i] == '+') && i > a && d[i - 1].lowercaseChar() == 'e')) { if (d[i] == '.') dot = true; i++ }; return if (i == a) null else d.substring(a, i).toDoubleOrNull() }
            while (i < d.length) {
                val s = d[i]; if (s <= ' ' || s == ',') { i++; continue }
                if (s.isLetter()) { c = s; k = 0; b.append(s); i++; continue }
                val v = num() ?: run { i++; null } ?: continue; val big = c.isUpperCase()
                val r = when (c.lowercaseChar()) {
                    'h' -> if (big) (v - x0) * kx else v * kx; 'v' -> if (big) (v - y0) * ky else v * ky
                    'a' -> when (k % 7) { 0 -> abs(v * kx); 1 -> abs(v * ky); 5 -> if (big) (v - x0) * kx else v * kx; 6 -> if (big) (v - y0) * ky else v * ky; else -> v }
                    else -> if (k % 2 == 0) (if (big || b.length <= 1) (v - x0) * kx else v * kx) else (if (big || k == 1 && b.indexOfFirst { it.isLetter() } == b.indexOfLast { it.isLetter() }) (v - y0) * ky else v * ky)
                }
                b.append(n(r)).append(' '); k++
            }
            return b.toString()
        }
        fun points(s: String, x0: Double, y0: Double, kx: Double, ky: Double, close: Boolean): String { val v = s.trim().split(Regex("[ ,]+")).mapNotNull { it.toDoubleOrNull() }; if (v.size < 4) return ""; return "M" + v.chunked(2).filter { it.size == 2 }.joinToString("L") { "${n((it[0] - x0) * kx)} ${n((it[1] - y0) * ky)}" } + if (close) "Z" else "" }
    }
}
