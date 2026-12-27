package com.fglauncher.app.slides.office

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/** Um traço que vira texto de SVG. Cada arco sai como uma ou mais curvas "A", que todo navegador desenha igual. */
class Path2(private val sx: Double, private val sy: Double) {
    private val b = StringBuilder(); var x = 0.0; private set; var y = 0.0; private set; private var x0 = 0.0; private var y0 = 0.0
    val empty get() = b.isEmpty()
    private fun p(a: Double, c: Double) { b.append(n(a * sx)).append(' ').append(n(c * sy)) }
    fun move(a: Double, c: Double) { b.append('M'); p(a, c); x = a; y = c; x0 = a; y0 = c }
    private fun begin() { if (b.isEmpty()) move(0.0, 0.0) }
    fun line(a: Double, c: Double) { begin(); b.append('L'); p(a, c); x = a; y = c }
    fun quad(a: Double, c: Double, e: Double, f: Double) { begin(); b.append('Q'); p(a, c); b.append(' '); p(e, f); x = e; y = f }
    fun cube(a: Double, c: Double, e: Double, f: Double, g: Double, h: Double) { begin(); b.append('C'); p(a, c); b.append(' '); p(e, f); b.append(' '); p(g, h); x = g; y = h }
    fun close() { if (b.isEmpty()) return; b.append('Z'); x = x0; y = y0 }

    /** Um arco de elipse a partir de onde se está. Os ângulos, em radianos, são os da figura já esticada, como o PowerPoint os conta. */
    fun arc(rx: Double, ry: Double, start: Double, sweep: Double) {
        begin(); if (rx == 0.0 || ry == 0.0 || sweep == 0.0) return
        val s = skew(start, rx, ry); val e = skew(start + sweep.coerceIn(-2 * PI, 2 * PI), rx, ry)
        turn(x - rx * cos(s), y - ry * sin(s), rx, ry, s, e)
    }
    /** Um arco em volta de um centro, com ângulos da própria elipse. */
    fun turn(cx: Double, cy: Double, rx: Double, ry: Double, s: Double, e: Double) {
        val parts = Math.ceil(abs(e - s) / (PI * 0.75)).toInt().coerceIn(1, 8)
        for (i in 1..parts) { val t = s + (e - s) * i / parts; val nx = cx + rx * cos(t); val ny = cy + ry * sin(t); b.append('A').append(n(abs(rx * sx))).append(' ').append(n(abs(ry * sy))).append(" 0 0 ").append(if ((e > s) == (sx * sy >= 0)) 1 else 0).append(' '); p(nx, ny); x = nx; y = ny }
    }
    override fun toString() = b.toString()

    private companion object {
        fun skew(a: Double, rx: Double, ry: Double): Double { val k = Math.round(a / (PI / 2)); val q = k * (PI / 2); if (abs(a - q) < 1e-7) return q; val t = atan2(rx * sin(a), ry * cos(a)); val turns = Math.round((a - t) / (2 * PI)); return t + turns * 2 * PI }
    }
}

/** As contas que descrevem uma forma do Office. Tudo em EMU, a medida dele. */
private class Guides(val w: Double, val h: Double) {
    private val v = HashMap<String, Double>(64)
    init {
        val ss = minOf(w, h); val ls = maxOf(w, h)
        v["w"] = w; v["h"] = h; v["l"] = 0.0; v["t"] = 0.0; v["r"] = w; v["b"] = h; v["hc"] = w / 2; v["vc"] = h / 2; v["ss"] = ss; v["ls"] = ls
        for (k in intArrayOf(2, 3, 4, 5, 6, 8, 10, 12, 32)) { v["wd$k"] = w / k; v["hd$k"] = h / k }
        for (k in intArrayOf(2, 4, 6, 8, 16, 32)) v["ssd$k"] = ss / k
        v["cd2"] = 10_800_000.0; v["cd4"] = 5_400_000.0; v["cd8"] = 2_700_000.0; v["3cd4"] = 16_200_000.0; v["3cd8"] = 8_100_000.0; v["5cd8"] = 13_500_000.0; v["7cd8"] = 18_900_000.0
    }
    operator fun get(s: String): Double = v[s] ?: s.toDoubleOrNull() ?: 0.0
    fun put(name: String, x: Double) { v[name] = if (x.isFinite()) x else 0.0 }
    fun work(name: String, f: String) {
        val p = f.trim().split(' ').filter { it.isNotEmpty() }; fun a(i: Int) = p.getOrNull(i)?.let(::get) ?: 0.0
        val x = a(1); val y = a(2); val z = a(3)
        put(name, when (p.firstOrNull()) {
            "val" -> x; "*/" -> if (z == 0.0) 0.0 else x * y / z; "+-" -> x + y - z; "+/" -> if (z == 0.0) 0.0 else (x + y) / z; "?:" -> if (x > 0) y else z
            "abs" -> abs(x); "min" -> minOf(x, y); "max" -> maxOf(x, y); "mod" -> sqrt(x * x + y * y + z * z); "pin" -> if (y < x) x else if (y > z) z else y; "sqrt" -> sqrt(maxOf(0.0, x))
            "sin" -> x * sin(rad(y)); "cos" -> x * cos(rad(y)); "tan" -> x * tan(rad(y)); "at2" -> atan2(y, x) * 10_800_000 / PI
            "cat2" -> x * cos(atan2(z, y)); "sat2" -> x * sin(atan2(z, y)); else -> 0.0
        })
    }
    fun rad(a: Double) = a * PI / 10_800_000
}

/** As 187 formas prontas do Office, e as que a pessoa desenhou. */
class Forms(private val source: () -> String) {
    private val lines: Map<String, String> by lazy { source().lineSequence().filter { '|' in it }.associateBy { it.substringBefore('|') } }

    /** Os nomes dos ajustes de uma forma, na ordem em que ela os declara; nulo quando ela não é uma das prontas. */
    fun knobs(name: String): List<String>? = lines[name]?.split('|')?.get(1)?.split(';')?.filter { it.isNotEmpty() }?.map { it.substringBefore(' ') }

    /** @param w e [h] em EMU; o resultado sai em pontos de tela. */
    fun preset(name: String, adjust: List<Pair<String, String>>, w: Double, h: Double): Shape {
        if (name == "rect") return rect(w, h)
        val p = lines[name]?.split('|') ?: return rect(w, h); val g = Guides(w, h)
        for (x in p[1].split(';')) if (x.isNotEmpty()) g.work(x.substringBefore(' '), x.substringAfter(' '))
        for ((k, f) in adjust) g.work(k, f)
        for (x in p[2].split(';')) if (x.isNotEmpty()) g.work(x.substringBefore(' '), x.substringAfter(' '))
        val strokes = ArrayList<Stroke>()
        for (part in p[4].split('[').drop(1)) {
            val head = part.substringBefore(']').split(','); val pw = head.getOrNull(0)?.toDoubleOrNull() ?: 0.0; val ph = head.getOrNull(1)?.toDoubleOrNull() ?: 0.0
            val out = Path2(if (pw > 0) w / pw / EMU else 1 / EMU, if (ph > 0) h / ph / EMU else 1 / EMU)
            for (c in part.substringAfter(']').split(';')) { val a = c.split(' '); draw(out, a[0].firstOrNull() ?: continue, a.drop(1), g) }
            strokes += Stroke(out.toString(), head.getOrNull(2).orEmpty(), head.getOrNull(3) != "0")
        }
        val box = p[3].split(' ').takeIf { it.size == 4 }?.let { r -> DoubleArray(4) { g[r[it]] / EMU } }
        return Shape(strokes, box)
    }

    private fun draw(out: Path2, c: Char, a: List<String>, g: Guides) { fun v(i: Int) = a.getOrNull(i)?.let { g[it] } ?: 0.0
         when (c) { 'M' -> out.move(v(0), v(1)); 'L' -> out.line(v(0), v(1)); 'A' -> out.arc(v(0), v(1), g.rad(v(2)), g.rad(v(3))); 'Q' -> out.quad(v(0), v(1), v(2), v(3)); 'C' -> out.cube(v(0), v(1), v(2), v(3), v(4), v(5)); 'Z' -> out.close() } }

    fun custom(n: Node, w: Double, h: Double): Shape {
        val g = Guides(w, h); for (l in listOf("avLst", "gdLst")) n.kid(l)?.all("gd")?.forEach { g.work(it["name"].orEmpty(), it["fmla"].orEmpty()) }
        val strokes = n.kid("pathLst")?.all("path").orEmpty().map { p ->
            val pw = p.num("w") ?: 0.0; val ph = p.num("h") ?: 0.0; val out = Path2(if (pw > 0) w / pw / EMU else 1 / EMU, if (ph > 0) h / ph / EMU else 1 / EMU)
            for (c in p.kids) { val a = if (c.name == "arcTo") listOf("wR", "hR", "stAng", "swAng").map { c[it].orEmpty() } else c.all("pt").flatMap { listOf(it["x"].orEmpty(), it["y"].orEmpty()) }; draw(out, when (c.name) { "moveTo" -> 'M'; "lnTo" -> 'L'; "arcTo" -> 'A'; "quadBezTo" -> 'Q'; "cubicBezTo" -> 'C'; else -> 'Z' }, a, g) }
            Stroke(out.toString(), when (p["fill"]) { "none" -> "n"; "lighten" -> "l"; "lightenLess" -> "ll"; "darken" -> "d"; "darkenLess" -> "dl"; else -> "" }, p.flag("stroke") != false)
        }
        val r = n.kid("rect")?.let { r -> DoubleArray(4) { i -> g[r["ltrb"[i].toString()].orEmpty()] / EMU } }
        return Shape(strokes, r?.takeIf { it[2] > it[0] && it[3] > it[1] })
    }

    companion object {
        const val EMU = 9525.0
        fun rect(w: Double, h: Double): Shape { val a = n(w / EMU); val b = n(h / EMU); return Shape(listOf(Stroke("M0 0L$a 0L$a ${b}L0 ${b}Z")), box = true) }
    }
}

/** O comprimento de um risco reto, para as pontas de seta. */
internal fun far(x: Double, y: Double) = hypot(x, y)
