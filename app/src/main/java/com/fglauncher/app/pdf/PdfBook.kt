package com.fglauncher.app.pdf

import java.io.Closeable
import java.io.File
import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** Um lugar da folha, em partes dela: 0 é a borda de cima ou da esquerda, e 1, a outra. Vale para qualquer tamanho de tela. */
data class Zone4(val l: Float, val t: Float, val r: Float, val b: Float) {
    /** O mesmo lugar depois de a pessoa girar a folha, em quartos de volta. */
    fun turned(q: Int): Zone4 = when (((q % 4) + 4) % 4) { 1 -> Zone4(1 - b, l, 1 - t, r); 2 -> Zone4(1 - r, 1 - b, 1 - l, 1 - t); 3 -> Zone4(t, 1 - r, b, 1 - l); else -> this }
}

/** Um item do sumário. */
class Topic(val title: String, val level: Int, val page: Int)

/** As palavras de uma folha, com o lugar de cada letra. */
class PageText internal constructor(private val raw: String, private val box: FloatArray, private val spot: IntArray) {
    /** O texto corrido, com as linhas juntas em parágrafos. */
    val plain: String get() = raw.replace(Regex("(\\p{L})-\\n(\\p{Ll})"), "$1$2").replace(Regex("[ ]*\\n(?!\\n)(?<!\\n\\n)"), " ").replace(Regex("\\n{2,}"), "\n").replace(Regex(" {2,}"), " ").trim()
    val empty: Boolean get() = raw.isBlank()

    private val map: IntArray; private val flat: String
    init {
        val b = StringBuilder(raw.length); val m = IntArray(raw.length * 4 + 4); var n = 0; var i = 0
        while (i < raw.length) {
            val c = raw[i]
            // Uma palavra partida no fim da linha é uma palavra só.
            if (c == '-' && i > 0 && raw[i - 1].isLetter()) { var j = i + 1; while (j < raw.length && raw[j] == ' ') j++; if (j < raw.length && raw[j] == '\n') { while (j < raw.length && raw[j].isWhitespace()) j++; if (j < raw.length && raw[j].isLowerCase()) { i = j; continue } } }
            if (c.isWhitespace()) { if (n > 0 && b[n - 1] != ' ') { b.append(' '); m[n++] = i } } else for (x in Fold.of(c)) if (n < m.size) { b.append(x); m[n++] = i }
            i++
        }
        flat = b.toString(); map = m.copyOf(n)
    }

    /** Onde estas palavras aparecem. Acento e maiúscula não importam. Cada achado vem com um retângulo por linha. */
    fun find(what: String): List<List<Zone4>> {
        val q = Fold.all(what); if (q.isEmpty()) return emptyList(); val out = ArrayList<List<Zone4>>(); var at = flat.indexOf(q)
        while (at >= 0 && out.size < 2_000) { out += rects(map[at], map[at + q.length - 1]); at = flat.indexOf(q, at + q.length) }
        return out
    }
    fun has(what: String) = Fold.all(what).let { it.isNotEmpty() && it in flat }

    private fun rects(from: Int, to: Int): List<Zone4> {
        val out = ArrayList<Zone4>(); var l = 0f; var t = 0f; var r = -1f; var b = 0f
        for (i in from..to) {
            val k = spot[i]; if (k < 0) continue; val a = box[k * 4]; val c = box[k * 4 + 1]; val d = box[k * 4 + 2]; val e = box[k * 4 + 3]
            if (r < 0) { l = a; t = c; r = d; b = e } else if (min(b, e) - max(t, c) > 0.4f * min(b - t, e - c) && a > l - 0.02f) { l = min(l, a); t = min(t, c); r = max(r, d); b = max(b, e) } else { out += Zone4(l, t, r, b); l = a; t = c; r = d; b = e }
        }
        if (r >= 0) out += Zone4(l, t, r, b)
        return out
    }
}

/** Letras sem acento e minúsculas, para procurar. */
internal object Fold {
    private val known = HashMap<Char, String>()
    @Synchronized fun of(c: Char): String = if (c in 'a'..'z' || c in '0'..'9') c.toString() else known.getOrPut(c) { if (c == '\u00ad') "" else Normalizer.normalize(c.toString(), Normalizer.Form.NFKD).filter { Character.getType(it) != Character.NON_SPACING_MARK.toInt() }.lowercase().replace('’', '\'').replace('‘', '\'').replace('“', '"').replace('”', '"').replace('–', '-').replace('—', '-') }
    fun all(s: String) = s.trim().replace(Regex("\\s+"), " ").flatMap { of(it).toList() }.joinToString("")
}

/** Um PDF aberto para ler as palavras. Deve ser usado por uma tarefa de cada vez. */
class PdfBook private constructor(private val src: Source) : Closeable {
    private val f = PdfFile(src)
    private class Leaf(val ref: Any?, val d: Map<String, Any?>, val res: Any?, val x: Double, val y: Double, val w: Double, val h: Double, val turn: Int)
    private val leaves = ArrayList<Leaf>()
    private val order = HashMap<Int, Int>()
    val locked get() = f.closed
    val copyable get() = f.copyable
    val count get() = leaves.size

    init { if (!f.closed) runCatching { walk() } }

    private fun walk() {
        class Step(val v: Any?, val res: Any?, val media: Any?, val crop: Any?, val turn: Any?)
        val todo = ArrayDeque<Step>(); val seen = HashSet<Int>(); todo.add(Step(f.dict(f.trailer["Root"])!!["Pages"], null, null, null, null))
        while (todo.isNotEmpty() && leaves.size < 50_000) {
            val s = todo.removeFirst(); if (s.v is Ref && !seen.add(s.v.n)) continue
            val d = f.dict(s.v) ?: continue; val res = d["Resources"] ?: s.res; val media = d["MediaBox"] ?: s.media; val crop = d["CropBox"] ?: s.crop; val turn = d["Rotate"] ?: s.turn
            val kids = f.list(d["Kids"])
            if (kids != null && f.name(d["Type"]) != "Page") { for (i in kids.indices.reversed()) todo.addFirst(Step(kids[i], res, media, crop, turn)); continue }
            fun rect(v: Any?): DoubleArray? = f.list(v)?.mapNotNull(f::num)?.takeIf { it.size >= 4 }?.let { doubleArrayOf(min(it[0], it[2]), min(it[1], it[3]), max(it[0], it[2]), max(it[1], it[3])) }?.takeIf { it[2] - it[0] > 1 && it[3] - it[1] > 1 }
            val m = rect(media) ?: doubleArrayOf(0.0, 0.0, 612.0, 792.0); val c = rect(crop)?.let { doubleArrayOf(max(it[0], m[0]), max(it[1], m[1]), min(it[2], m[2]), min(it[3], m[3])) }?.takeIf { it[2] - it[0] > 1 && it[3] - it[1] > 1 } ?: m
            if (s.v is Ref) order[s.v.n] = leaves.size
            leaves += Leaf(s.v, d, res, c[0], c[1], c[2] - c[0], c[3] - c[1], ((((f.num(turn) ?: 0.0) / 90).toInt() % 4) + 4) % 4)
        }
    }

    /** Largura dividida pela altura, já com o giro que o próprio arquivo pede. */
    fun ratio(i: Int): Float = leaves[i].let { (if (it.turn % 2 == 0) it.w / it.h else it.h / it.w).toFloat() }

    // ---- O sumário ----

    fun topics(cap: Int = 3_000): List<Topic> {
        val out = ArrayList<Topic>(); val seen = HashSet<Int>()
        fun go(v: Any?, level: Int) {
            var x = v; while (x != null && out.size < cap && level < 12) {
                if (x is Ref && !seen.add(x.n)) return
                val d = f.dict(x) ?: return; val p = goal(d["Dest"] ?: f.dict(d["A"])?.takeIf { f.name(it["S"]) == "GoTo" }?.get("D"))
                val t = (f.see(d["Title"]) as? ByteArray)?.let(::words)?.trim().orEmpty(); if (t.isNotEmpty()) out += Topic(t, level, p)
                go(d["First"], level + 1); x = d["Next"]
            }
        }
        runCatching { go(f.dict(f.dict(f.trailer["Root"])?.get("Outlines"))?.get("First"), 0) }
        return out
    }

    private val named by lazy {
        val m = HashMap<String, Any?>(); val root = f.dict(f.trailer["Root"]); f.dict(root?.get("Dests"))?.let { m.putAll(it) }; val seen = HashSet<Int>()
        fun go(v: Any?) { if (v is Ref && !seen.add(v.n) || m.size > 60_000) return; val d = f.dict(v) ?: return; f.list(d["Names"])?.let { l -> for (i in 0 until l.size - 1 step 2) (f.see(l[i]) as? ByteArray)?.let { m[String(it, Charsets.ISO_8859_1)] = l[i + 1] } }; f.list(d["Kids"])?.forEach(::go) }
        go(f.dict(root?.get("Names"))?.get("Dests")); m
    }
    private fun goal(v: Any?, n: Int = 0): Int {
        val x = f.see(v); if (n > 4) return -1
        return when (x) { is List<*> -> when (val p = x.firstOrNull()) { is Ref -> order[p.n] ?: -1; is Number -> p.toInt().takeIf { it in leaves.indices } ?: -1; else -> -1 }; is Name -> goal(named[x.s], n + 1); is ByteArray -> goal(named[String(x, Charsets.ISO_8859_1)], n + 1); is Map<*, *> -> goal(x["D"], n + 1); else -> -1 }
    }
    private fun words(b: ByteArray): String = if (b.size >= 2 && b[0] == (-2).toByte() && b[1] == (-1).toByte()) String(b, 2, b.size - 2, Charsets.UTF_16BE) else if (b.size >= 3 && b[0] == 0xEF.toByte() && b[1] == 0xBB.toByte()) String(b, 3, b.size - 3) else buildString { b.forEach { append(when (val c = it.toInt() and 255) { 0x84 -> '—'; 0x85 -> '–'; 0x8D -> '“'; 0x8E -> '”'; 0x8F -> '‘'; 0x90 -> '’'; 0x80 -> '•'; 0xA0 -> '€'; else -> c.toChar() }) } }

    // ---- As palavras ----

    private val fonts = HashMap<Any, Face?>()

    fun text(i: Int): PageText {
        val p = leaves[i]; val out = Ink(p)
        runCatching {
            val c = f.see(p.d["Contents"]); val b = java.io.ByteArrayOutputStream()
            (if (c is List<*>) c.map(f::see) else listOf(c)).forEach { if (it is Flow && b.size() < 12 shl 20) { b.write(f.data(it)); b.write(10) } }
            run(b.toByteArray(), f.dict(p.res), doubleArrayOf(1.0, 0.0, 0.0, 1.0, 0.0, 0.0), out, 0)
        }
        return out.done()
    }

    private fun mul(a: DoubleArray, b: DoubleArray) = doubleArrayOf(a[0] * b[0] + a[1] * b[2], a[0] * b[1] + a[1] * b[3], a[2] * b[0] + a[3] * b[2], a[2] * b[1] + a[3] * b[3], a[4] * b[0] + a[5] * b[2] + b[4], a[4] * b[1] + a[5] * b[3] + b[5])

    private class Look { var ctm = doubleArrayOf(1.0, 0.0, 0.0, 1.0, 0.0, 0.0); var face: Face? = null; var size = 0.0; var gap = 0.0; var word = 0.0; var wide = 1.0; var lead = 0.0; var rise = 0.0; fun copy() = Look().also { it.ctm = ctm; it.face = face; it.size = size; it.gap = gap; it.word = word; it.wide = wide; it.lead = lead; it.rise = rise } }

    private fun run(b: ByteArray, res: Map<String, Any?>?, ctm: DoubleArray, out: Ink, deep: Int) {
        val s = Ram(b); val x = Lexer(s); var g = Look().also { it.ctm = ctm }; val past = ArrayList<Look>(); val a = ArrayList<Any?>(); var tm = doubleArrayOf(1.0, 0.0, 0.0, 1.0, 0.0, 0.0); var line = tm
        val faces = f.dict(res?.get("Font")); val forms = f.dict(res?.get("XObject"))
        fun n(i: Int) = (a.getOrNull(i) as? Number)?.toDouble() ?: 0.0
        fun six() = DoubleArray(6, ::n)
        fun move(dx: Double, dy: Double) { line = mul(doubleArrayOf(1.0, 0.0, 0.0, 1.0, dx, dy), line); tm = line }
        fun show(t: ByteArray) {
            val face = g.face ?: return
            face.each(t) { text, w, space ->
                val m = mul(doubleArrayOf(g.size * g.wide, 0.0, 0.0, g.size, 0.0, g.rise), mul(tm, g.ctm))
                if (text.isNotEmpty()) out.put(text, m, w, face.up, face.down)
                tm = mul(doubleArrayOf(1.0, 0.0, 0.0, 1.0, (w * g.size + g.gap + if (space) g.word else 0.0) * g.wide, 0.0), tm)
            }
        }
        while (true) {
            val v = x.next(); if (v === END || out.full) break
            if (v !is Word1) { if (a.size < 64) a += v; continue }
            when (v.s) {
                "q" -> if (past.size < 200) past += g.copy()
                "Q" -> past.removeLastOrNull()?.let { g = it }
                "cm" -> g.ctm = mul(six(), g.ctm)
                "BT" -> { tm = doubleArrayOf(1.0, 0.0, 0.0, 1.0, 0.0, 0.0); line = tm }
                "Tf" -> { g.size = n(1); (a.getOrNull(0) as? Name)?.s?.let { k -> val r = faces?.get(k); g.face = if (r == null) null else fonts.getOrPut(r) { runCatching { Face.of(f, f.dict(r)!!) }.getOrNull() } } }
                "Td" -> move(n(0), n(1)); "TD" -> { g.lead = -n(1); move(n(0), n(1)) }; "Tm" -> { line = six(); tm = line }; "T*" -> move(0.0, -g.lead)
                "Tc" -> g.gap = n(0); "Tw" -> g.word = n(0); "Tz" -> g.wide = n(0) / 100; "TL" -> g.lead = n(0); "Ts" -> g.rise = n(0)
                "Tj" -> (a.lastOrNull() as? ByteArray)?.let(::show)
                "'" -> { move(0.0, -g.lead); (a.lastOrNull() as? ByteArray)?.let(::show) }
                "\"" -> { g.word = n(0); g.gap = n(1); move(0.0, -g.lead); (a.lastOrNull() as? ByteArray)?.let(::show) }
                "TJ" -> (a.lastOrNull() as? List<*>)?.forEach { e -> if (e is ByteArray) show(e) else if (e is Number) tm = mul(doubleArrayOf(1.0, 0.0, 0.0, 1.0, -e.toDouble() / 1000 * g.size * g.wide, 0.0), tm) }
                "Do" -> if (deep < 6) (a.lastOrNull() as? Name)?.s?.let { k -> val o = f.see(forms?.get(k)) as? Flow; if (o != null && f.name(o.dict["Subtype"]) == "Form") { val m = f.list(o.dict["Matrix"])?.mapNotNull(f::num)?.takeIf { it.size == 6 }?.toDoubleArray(); run(f.data(o), f.dict(o.dict["Resources"]) ?: res, if (m != null) mul(m, g.ctm) else g.ctm, out, deep + 1) } }
                // Uma imagem no meio do texto: os bytes dela não são comandos.
                "ID" -> { var p = x.pos + 1; while (p < s.size && !(s.at(p) == 'E'.code && s.at(p + 1) == 'I'.code && s.at(p - 1) <= 32 && s.at(p + 2) <= 32)) p++; x.pos = p + 2 }
            }
            a.clear()
        }
    }

    /** Junta as letras na ordem em que foram escritas e descobre os espaços e as linhas, que um PDF não diz. */
    private inner class Ink(private val p: Leaf) {
        private val s = StringBuilder(); private val spot = ArrayList<Int>(); private val box = ArrayList<Float>(); private var k = 0
        private var ex = 0.0; private var ey = 0.0; private var ox = 0.0; private var oy = 0.0; private var dx = 1.0; private var dy = 0.0; private var em = 0.0; private var was = ""
        val full get() = s.length > 400_000

        fun put(t: String, m: DoubleArray, w: Double, up: Double, down: Double) {
            val x = m[4]; val y = m[5]; val h = hypot(m[2], m[3]); val run = hypot(m[0], m[1]); if (h < 0.01 || run < 0.01) return
            val ux = m[0] / run; val uy = m[1] / run
            if (em > 0) {
                // Negrito feito de duas passadas: a mesma letra no mesmo lugar conta uma vez.
                if (t == was && hypot(x - ox, y - oy) < 0.08 * h) return
                val gx = x - ex; val gy = y - ey; val along = (gx * dx + gy * dy) / em; val off = abs(gx * -dy + gy * dx) / em
                if (off > 0.45 || ux * dx + uy * dy < 0.9 || along < -1.2) { mark('\n'); if (off > 1.75 || abs(h - em) > 0.15 * em) mark('\n') } else if (along > 0.17 && s.isNotEmpty() && !s.last().isWhitespace() && !t[0].isWhitespace()) mark(' ')
            }
            var l = 9.0; var tp = 9.0; var r = -9.0; var b = -9.0
            for (i in 0..3) { val a = if (i % 2 == 0) 0.0 else w; val c = if (i < 2) down else up; val px = a * m[0] + c * m[2] + x; val py = a * m[1] + c * m[3] + y; val u = (px - p.x) / p.w; val v = 1 - (py - p.y) / p.h; val (uu, vv) = when (p.turn) { 1 -> 1 - v to u; 2 -> 1 - u to 1 - v; 3 -> v to 1 - u; else -> u to v }; l = min(l, uu); r = max(r, uu); tp = min(tp, vv); b = max(b, vv) }
            // Fora da folha ninguém vê, e a busca não pode levar até lá.
            if (r > 0 && l < 1 && b > 0 && tp < 1) { box += l.toFloat(); box += tp.toFloat(); box += r.toFloat(); box += b.toFloat(); for (c in t) { s.append(c); spot += k }; k++ }
            ox = x; oy = y; ex = x + w * m[0]; ey = y + w * m[1]; dx = ux; dy = uy; em = h; was = t
        }
        private fun mark(c: Char) { s.append(c); spot += -1 }
        fun done() = PageText(s.toString(), box.toFloatArray(), spot.toIntArray())
    }

    override fun close() { (src as? Closeable)?.close() }

    companion object {
        /** Abre um arquivo. Nulo quando ele não é um PDF que se entenda. */
        fun open(file: File): PdfBook? = runCatching { val d = Disk(file); runCatching { PdfBook(d) }.onFailure { d.close() }.getOrThrow() }.getOrNull()
        internal fun of(b: ByteArray): PdfBook = PdfBook(Ram(b))
    }
}

/** Uma fonte: que letra é cada código, e quanto ela ocupa. */
internal class Face(private val two: Boolean, private val words: Map<Int, String>, private val base: Array<String?>?, private val wide: Map<Int, Double>, private val other: Double, private val rule: DoubleArray?, val up: Double, val down: Double) {
    inline fun each(b: ByteArray, f: (text: String, w: Double, space: Boolean) -> Unit) {
        var i = 0
        while (i < b.size) {
            val c = if (two) { if (i + 1 >= b.size) break; (b[i].toInt() and 255 shl 8 or (b[i + 1].toInt() and 255)).also { i += 2 } } else (b[i].toInt() and 255).also { i++ }
            f(text(c), width(c), !two && c == 32)
        }
    }
    fun text(c: Int): String = words[c] ?: base?.getOrNull(c) ?: ""
    fun width(c: Int): Double = wide[c] ?: rule?.getOrNull(c - 32)?.takeIf { c >= 32 } ?: other

    companion object {
        fun of(f: PdfFile, d: Map<String, Any?>): Face {
            val kind = f.name(d["Subtype"]); val words = (f.see(d["ToUnicode"]) as? Flow)?.let { Cmap.read(f.data(it)) }.orEmpty()
            if (kind == "Type0") {
                val k = f.dict(f.list(d["DescendantFonts"])?.firstOrNull()).orEmpty(); val w = HashMap<Int, Double>(); val l = f.list(k["W"]).orEmpty(); var i = 0
                while (i < l.size) { val a = f.num(l[i])?.toInt() ?: break; val n = f.see(l.getOrNull(i + 1)); if (n is List<*>) { n.forEachIndexed { j, v -> f.num(v)?.let { w[a + j] = it / 1000 } }; i += 2 } else { val z = (n as? Number)?.toInt() ?: break; val v = f.num(l.getOrNull(i + 2)) ?: break; for (c in a..min(z, a + 70_000)) w[c] = v / 1000; i += 3 } }
                val (u, n) = tall(f, f.dict(k["FontDescriptor"])); return Face(true, words, null, w, (f.num(k["DW"]) ?: 1000.0) / 1000, null, u, n)
            }
            val desc = f.dict(d["FontDescriptor"]); val e = f.see(d["Encoding"]); val name = f.name(d["BaseFont"]).orEmpty()
            val start = when (e) { is Name -> e.s; is Map<*, *> -> f.name(e["BaseEncoding"]); else -> null } ?: if (kind == "TrueType") "WinAnsiEncoding" else "StandardEncoding"
            val base = Letters.table(start)
            if (e is Map<*, *>) { var c = 0; f.list(e["Differences"])?.forEach { v -> when (val x = f.see(v)) { is Number -> c = x.toInt(); is Name -> { if (c in 0..255) base[c] = Letters.of(x.s); c++ } } } }
            val w = HashMap<Int, Double>(); val first = f.num(d["FirstChar"])?.toInt() ?: 0; val unit = if (kind == "Type3") abs(f.list(d["FontMatrix"])?.firstOrNull()?.let(f::num) ?: 0.001) else 0.001
            f.list(d["Widths"])?.forEachIndexed { i, v -> f.num(v)?.let { w[first + i] = it * unit } }
            val (u, n) = tall(f, desc)
            return Face(false, words, base, w, (f.num(desc?.get("MissingWidth")) ?: if ("Courier" in name) 600.0 else 500.0) / 1000, if (w.isEmpty() && "Courier" !in name) (if ("Times" in name) Letters.TIMES else Letters.SANS) else null, u, n)
        }
        private fun tall(f: PdfFile, d: Map<String, Any?>?): Pair<Double, Double> { val a = (f.num(d?.get("Ascent")) ?: 0.0) / 1000; val b = (f.num(d?.get("Descent")) ?: 0.0) / 1000; return (if (a in 0.5..1.3) a else 0.85) to (if (b in -0.5..-0.05) b else -0.22) }
    }
}

/** A tabela que diz que letra é cada código. */
internal object Cmap {
    fun read(b: ByteArray): Map<Int, String> {
        val x = Lexer(Ram(b)); val m = HashMap<Int, String>(); val a = ArrayList<Any?>()
        fun code(v: Any?) = (v as? ByteArray)?.fold(0) { n, c -> n shl 8 or (c.toInt() and 255) }
        fun say(v: Any?) = (v as? ByteArray)?.let { if (it.size == 1) (it[0].toInt() and 255).toChar().toString() else String(it, Charsets.UTF_16BE) }?.replace("\u0000", "")
        while (true) {
            val v = x.next(); if (v === END) break; if (v !is Word1) { a += v; continue }
            when (v.s) {
                "endbfchar" -> for (i in 0 until a.size - 1 step 2) { val c = code(a[i]) ?: continue; m[c] = say(a[i + 1]) ?: continue }
                "endbfrange" -> for (i in 0 until a.size - 2 step 3) { val c = code(a[i]) ?: continue; val z = code(a[i + 1]) ?: continue; when (val to = a[i + 2]) { is List<*> -> to.forEachIndexed { j, t -> say(t)?.let { m[c + j] = it } }; is ByteArray -> { val s = say(to) ?: continue; if (s.isEmpty()) continue; for (j in 0..min(z - c, 65_535)) m[c + j] = s.dropLast(1) + (s.last() + j) } } }
            }
            a.clear()
        }
        return m
    }
}

/** Os alfabetos de fábrica dos PDFs e os nomes das letras. */
internal object Letters {
    fun table(name: String): Array<String?> {
        val set = when (name) { "MacRomanEncoding" -> runCatching { charset("x-MacRoman") }.getOrElse { charset("windows-1252") }; "WinAnsiEncoding" -> charset("windows-1252"); else -> null }
        val t = arrayOfNulls<String>(256)
        if (set != null) for (i in 32..255) t[i] = String(byteArrayOf(i.toByte()), set).takeIf { it != "\ufffd" }
        else { for (i in 32..126) t[i] = i.toChar().toString(); t[39] = "’"; t[96] = "‘"; STANDARD.forEach { (k, v) -> t[k] = v } }
        return t
    }
    private val STANDARD = mapOf(0xA1 to "¡", 0xA2 to "¢", 0xA3 to "£", 0xA5 to "¥", 0xA7 to "§", 0xA9 to "'", 0xAA to "“", 0xAB to "«", 0xAE to "fi", 0xAF to "fl", 0xB1 to "–", 0xB6 to "¶", 0xB7 to "•", 0xBA to "”", 0xBB to "»", 0xBC to "…", 0xBF to "¿", 0xD0 to "—", 0xE1 to "Æ", 0xE3 to "ª", 0xE9 to "Ø", 0xEA to "Œ", 0xEB to "º", 0xF1 to "æ", 0xF5 to "ı", 0xF9 to "ø", 0xFA to "œ", 0xFB to "ß")
    private val NAMES = ("space= ;exclam=!;quotedbl=\";numbersign=#;dollar=$;percent=%;ampersand=&;quotesingle=';quoteright=’;quoteleft=‘;parenleft=(;parenright=);asterisk=*;plus=+;comma=,;hyphen=-;minus=−;period=.;slash=/;zero=0;one=1;two=2;three=3;four=4;five=5;six=6;seven=7;eight=8;nine=9;colon=:;less=<;equal==;greater=>;question=?;at=@;bracketleft=[;backslash=\\;bracketright=];asciicircum=^;underscore=_;grave=`;braceleft={;bar=|;braceright=};asciitilde=~;" +
        "endash=–;emdash=—;quotedblleft=“;quotedblright=”;quotedblbase=„;quotesinglbase=‚;guillemotleft=«;guillemotright=»;guilsinglleft=‹;guilsinglright=›;bullet=•;periodcentered=·;ellipsis=…;dagger=†;daggerdbl=‡;section=§;paragraph=¶;degree=°;ordfeminine=ª;ordmasculine=º;copyright=©;registered=®;trademark=™;Euro=€;sterling=£;cent=¢;yen=¥;fi=fi;fl=fl;ff=ff;ffi=ffi;ffl=ffl;germandbls=ß;AE=Æ;ae=æ;OE=Œ;oe=œ;Oslash=Ø;oslash=ø;Lslash=Ł;lslash=ł;Eth=Ð;eth=ð;Thorn=Þ;thorn=þ;dotlessi=ı;" +
        "multiply=×;divide=÷;plusminus=±;onehalf=½;onequarter=¼;threequarters=¾;onesuperior=¹;twosuperior=²;threesuperior=³;exclamdown=¡;questiondown=¿;mu=µ;pi=π;summation=∑;integral=∫;radical=√;infinity=∞;notequal=≠;lessequal=≤;greaterequal=≥;arrowright=→;arrowleft=←;nbspace= ;sfthyphen=\u00ad").split(';').associate { val i = it.indexOf('=', 1); it.substring(0, i) to it.substring(i + 1) }
    private val MARKS = listOf("acute" to '\u0301', "grave" to '\u0300', "circumflex" to '\u0302', "tilde" to '\u0303', "dieresis" to '\u0308', "cedilla" to '\u0327', "caron" to '\u030C', "ring" to '\u030A', "ogonek" to '\u0328', "macron" to '\u0304', "breve" to '\u0306', "dotaccent" to '\u0307', "hungarumlaut" to '\u030B')

    fun of(name: String): String {
        val n = name.substringBefore('.'); if (n.length == 1) return n
        NAMES[n]?.let { return it }
        for ((m, c) in MARKS) if (n.length == m.length + 1 && n.endsWith(m)) return Normalizer.normalize("${n[0]}$c", Normalizer.Form.NFC)
        if ('_' in n) return n.split('_').joinToString("", transform = ::of)
        val h = when { n.startsWith("uni") && n.length >= 7 -> n.substring(3, 7); n.startsWith("u") && n.length in 5..7 -> n.substring(1); else -> return "" }
        return h.toIntOrNull(16)?.let { runCatching { String(Character.toChars(it)) }.getOrNull() }.orEmpty()
    }

    private fun row(s: String) = s.split(' ').map { it.toDouble() / 1000 }.toDoubleArray()
    /** Larguras das letras das fontes que o PDF usa sem trazer junto, do espaço ao til. */
    val SANS = row("278 278 355 556 556 889 667 191 333 333 389 584 278 333 278 278 556 556 556 556 556 556 556 556 556 556 278 278 584 584 584 556 1015 667 667 722 722 667 611 778 722 278 500 667 556 833 722 778 667 778 722 667 611 722 667 944 667 667 611 278 278 278 469 556 333 556 556 500 556 556 278 556 556 222 222 500 222 833 556 556 556 556 333 500 278 556 500 722 500 500 500 334 260 334 584")
    val TIMES = row("250 333 408 500 500 833 778 180 333 333 500 564 250 333 250 278 500 500 500 500 500 500 500 500 500 500 278 278 564 564 564 444 921 722 667 667 722 611 556 722 722 333 389 722 611 889 722 722 556 722 667 556 611 722 722 944 722 722 611 333 278 333 469 500 333 444 500 444 500 444 333 500 500 278 278 500 278 778 500 500 500 500 333 389 278 500 500 722 500 500 444 480 200 480 541")
}
