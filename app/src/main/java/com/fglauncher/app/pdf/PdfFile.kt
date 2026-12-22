package com.fglauncher.app.pdf

import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.zip.Inflater
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/*
 * A parte de um PDF que o leitor do Android não entrega: as palavras, o sumário e o tamanho de cada folha. Quem desenha as
 * páginas continua sendo o Android. Nada aqui depende dele, e por isso tudo é conferido por testes de unidade.
 *
 * Um arquivo torto não derruba ninguém: o que não se entende fica de fora, e a leitura segue.
 */

/** De onde vêm os bytes. */
internal abstract class Source { abstract val size: Long; abstract fun at(i: Long): Int }

internal class Ram(val b: ByteArray) : Source() { override val size get() = b.size.toLong(); override fun at(i: Long): Int = if (i in 0 until b.size.toLong()) b[i.toInt()].toInt() and 255 else -1 }

/** Lê do disco em blocos, com poucos deles na memória: o arquivo pode ter centenas de megabytes. */
internal class Disk(f: File) : Source(), Closeable {
    private val raf = RandomAccessFile(f, "r")
    override val size = raf.length()
    private val blocks = object : LinkedHashMap<Long, ByteArray>(24, 0.75f, true) { override fun removeEldestEntry(e: MutableMap.MutableEntry<Long, ByteArray>) = size > 16 }
    private var last = -1L; private var now = ByteArray(0)
    private fun block(k: Long): ByteArray = if (k == last) now else (blocks[k] ?: ByteArray(minOf(STEP, size - k * STEP).toInt()).also { raf.seek(k * STEP); raf.readFully(it); blocks[k] = it }).also { last = k; now = it }
    override fun at(i: Long): Int = if (i < 0 || i >= size) -1 else block(i / STEP)[(i % STEP).toInt()].toInt() and 255
    fun copy(from: Long, n: Int): ByteArray { val o = ByteArray(minOf(n.toLong(), size - from).coerceAtLeast(0).toInt()); raf.seek(from); raf.readFully(o); return o }
    override fun close() = raf.close()
    private companion object { const val STEP = 32_768L }
}

internal data class Name(val s: String)
internal data class Ref(val n: Int, val g: Int)
internal class Word1(val s: String)
internal class Flow(val dict: Map<String, Any?>, val from: Long, val ref: Ref)
internal val END = Any()

/** Separa os bytes em números, nomes, textos, listas e palavras de comando. */
internal class Lexer(private val s: Source, var pos: Long = 0) {
    private fun white(c: Int) = c == 32 || c == 10 || c == 13 || c == 9 || c == 12 || c == 0
    private fun edge(c: Int) = c < 0 || white(c) || c == '('.code || c == ')'.code || c == '<'.code || c == '>'.code || c == '['.code || c == ']'.code || c == '{'.code || c == '}'.code || c == '/'.code || c == '%'.code

    fun skip() { while (true) { val c = s.at(pos); if (white(c)) pos++ else if (c == '%'.code) { while (true) { val d = s.at(pos); if (d < 0 || d == 10 || d == 13) break; pos++ } } else return } }

    fun next(depth: Int = 0): Any? {
        skip()
        val c = s.at(pos); if (c < 0) return END
        return when (c.toChar()) {
            '/' -> { pos++; Name(name()) }
            '(' -> { pos++; text() }
            '<' -> if (s.at(pos + 1) == '<'.code) { pos += 2; dict(depth) } else { pos++; hex() }
            '[' -> { pos++; val l = ArrayList<Any?>(); while (true) { val v = value(depth + 1); if (v === END || v is Word1 && v.s == "]") break; if (v !is Word1) l += v; if (l.size > 200_000) break }; l }
            ']' -> { pos++; Word1("]") }
            '>' -> { pos += if (s.at(pos + 1) == '>'.code) 2 else 1; Word1(">>") }
            ')', '{', '}' -> { pos++; Word1(c.toChar().toString()) }
            '+', '-', '.', in '0'..'9' -> number()
            else -> { val b = StringBuilder(); while (!edge(s.at(pos)) && b.length < 128) b.append(s.at(pos++).toChar()); if (b.isEmpty()) { pos++; next(depth) } else when (val w = b.toString()) { "true" -> true; "false" -> false; "null" -> null; else -> Word1(w) } }
        }
    }

    /** Um valor completo. "12 0 R" é um endereço, e não três coisas. */
    fun value(depth: Int = 0): Any? {
        if (depth > 60) return END
        val v = next(depth)
        if (v is Int && v >= 0) { val back = pos; skip(); if (s.at(pos).let { it in 48..57 }) { val g = number(); skip(); if (g is Int && s.at(pos) == 'R'.code && edge(s.at(pos + 1))) { pos++; return Ref(v, g) } }; pos = back }
        return v
    }

    private fun dict(depth: Int): Map<String, Any?> { val m = LinkedHashMap<String, Any?>(); while (true) { val k = next(depth + 1); if (k === END || k is Word1 && k.s == ">>") break; if (k !is Name) continue; val v = value(depth + 1); if (v === END) break; if (v is Word1) { if (v.s == ">>") break; continue }; m[k.s] = v }; return m }

    private fun number(): Any {
        var minus = false; var whole = 0L; var part = 0.0; var unit = 0.1; var dot = false; var any = false
        while (true) {
            val c = s.at(pos)
            when { c == '-'.code -> if (!any) minus = true; c == '+'.code -> Unit; c == '.'.code -> { if (dot) { while (!edge(s.at(pos))) pos++; break }; dot = true }; c in 48..57 -> { any = true; if (dot) { part += (c - 48) * unit; unit /= 10 } else if (whole < 1L shl 50) whole = whole * 10 + (c - 48) }; else -> break }
            pos++
        }
        if (!any && !edge(s.at(pos))) { while (!edge(s.at(pos))) pos++; return Word1("?") }
        return if (dot || whole > Int.MAX_VALUE) (whole + part).let { if (minus) -it else it } else (if (minus) -whole else whole).toInt()
    }

    private fun name(): String { val b = StringBuilder(); while (!edge(s.at(pos))) { val c = s.at(pos++); if (c == '#'.code) { val h = nib(s.at(pos)); val l = nib(s.at(pos + 1)); if (h >= 0 && l >= 0) { b.append((h * 16 + l).toChar()); pos += 2 } else b.append('#') } else b.append(c.toChar()) }; return b.toString() }

    private fun nib(c: Int) = when (c) { in 48..57 -> c - 48; in 65..70 -> c - 55; in 97..102 -> c - 87; else -> -1 }

    private fun hex(): ByteArray { val o = ByteArrayOutputStream(); var h = -1; while (true) { val c = s.at(pos++); if (c < 0 || c == '>'.code) break; val n = nib(c); if (n < 0) continue; if (h < 0) h = n else { o.write(h * 16 + n); h = -1 } }; if (h >= 0) o.write(h * 16); return o.toByteArray() }

    private fun text(): ByteArray {
        val o = ByteArrayOutputStream(); var deep = 1
        while (true) {
            val c = s.at(pos++); if (c < 0) break
            when (c.toChar()) {
                '(' -> { deep++; o.write(c) }
                ')' -> { if (--deep == 0) break; o.write(c) }
                '\\' -> when (val e = s.at(pos++)) {
                    'n'.code -> o.write(10); 'r'.code -> o.write(13); 't'.code -> o.write(9); 'b'.code -> o.write(8); 'f'.code -> o.write(12)
                    13 -> if (s.at(pos) == 10) pos++
                    10 -> Unit
                    in 48..55 -> { var v = e - 48; repeat(2) { val d = s.at(pos); if (d in 48..55) { v = v * 8 + d - 48; pos++ } }; o.write(v and 255) }
                    else -> if (e >= 0) o.write(e)
                }
                else -> o.write(c)
            }
        }
        return o.toByteArray()
    }
}

/** O arquivo: onde está cada peça, como abri-la e, quando ele vem trancado sem senha de leitura, como destrancá-la. */
internal class PdfFile(private val s: Source) {
    /** Onde está cada peça: endereço no arquivo ou, negativo, o pacote que a contém. */
    private val place = HashMap<Int, Long>()
    private val slot = HashMap<Int, Int>()
    private val kept = object : LinkedHashMap<Int, Any?>(64, 0.75f, true) { override fun removeEldestEntry(e: MutableMap.MutableEntry<Int, Any?>) = size > 400 }
    private val packs = object : LinkedHashMap<Int, Map<Int, Any?>>(8, 0.75f, true) { override fun removeEldestEntry(e: MutableMap.MutableEntry<Int, Map<Int, Any?>>) = size > 6 }
    var trailer: Map<String, Any?> = emptyMap(); private set
    private var lock: Lock? = null
    /** Pede senha para abrir. */
    var closed = false; private set
    /** O autor permite copiar o texto. */
    var copyable = true; private set
    private var shift = 0L

    init {
        for (i in 0L until minOf(1_024L, s.size)) if (s.at(i) == '%'.code && s.at(i + 1) == 'P'.code && s.at(i + 2) == 'D'.code && s.at(i + 3) == 'F'.code) { shift = i; break }
        if (runCatching { index() }.isFailure || dict(dict(trailer["Root"])?.get("Pages")) == null) { place.clear(); slot.clear(); kept.clear(); packs.clear(); rebuild() }
        dict(trailer["Encrypt"])?.let { e -> val id = (list(trailer["ID"])?.firstOrNull()?.let(::see) as? ByteArray) ?: ByteArray(0); kept.clear(); packs.clear(); lock = Lock.of(e.mapValues { see(it.value) }, id); if (lock == null) closed = true; kept.clear(); packs.clear(); copyable = (e["P"].let(::see) as? Number)?.toLong()?.toInt()?.let { it and 16 != 0 } ?: true }
    }

    // ---- O índice ----

    private fun index() {
        var at = -1L; val tail = maxOf(0, s.size - 2_048)
        for (i in s.size - 9 downTo tail) if (s.at(i) == 's'.code && s.at(i + 5) == 'x'.code && s.at(i + 1) == 't'.code && s.at(i + 8) == 'f'.code) { at = (Lexer(s, i + 9).next() as Number).toLong(); break }
        check(at >= 0); val seen = HashSet<Long>(); val todo = ArrayDeque<Long>().apply { add(at) }
        while (todo.isNotEmpty()) {
            val p = todo.removeFirst(); if (!seen.add(p) || seen.size > 1_000) continue
            val x = Lexer(s, p + shift); val head = x.next()
            val d: Map<String, Any?> = if (head is Word1 && head.s == "xref") table(x) else { check(head is Int); x.next(); x.next(); val v = x.value(); check(v is Map<*, *>); @Suppress("UNCHECKED_CAST") flow(v as Map<String, Any?>, x)!!.also(::stream).dict }
            trailer = d + trailer
            (d["XRefStm"] as? Number)?.let { todo.addFirst(it.toLong()) }; (d["Prev"] as? Number)?.let { todo.addLast(it.toLong()) }
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun table(x: Lexer): Map<String, Any?> {
        while (true) {
            val a = x.next(); if (a is Word1) { check(a.s == "trailer"); return x.value() as Map<String, Any?> }
            val from = a as Int; val n = x.next() as Int
            for (i in 0 until n) { val o = x.next() as? Number ?: error("índice"); x.next(); val k = x.next() as? Word1 ?: error("índice"); if (k.s == "n" && from + i !in place && o.toLong() > 0) place[from + i] = o.toLong() + shift else if (k.s == "f") place.putIfAbsent(from + i, 0) }
        }
    }

    private fun stream(f: Flow) {
        val b = data(f); val w = list(f.dict["W"])!!.map { (it as Number).toInt() }; val step = w.sum(); val span = list(f.dict["Index"])?.map { (it as Number).toInt() } ?: listOf(0, (f.dict["Size"] as Number).toInt())
        var p = 0; fun take(n: Int): Long { var v = 0L; repeat(n) { v = v shl 8 or (b[p++].toLong() and 255) }; return v }
        for (k in span.indices step 2) for (i in 0 until span[k + 1]) {
            if (p + step > b.size) return
            val kind = if (w[0] == 0) 1L else take(w[0]); val x = take(w[1]); val y = take(w[2]); val n = span[k] + i; if (n in place) continue
            when (kind) { 1L -> place[n] = x + shift; 2L -> { place[n] = -x; slot[n] = y.toInt() }; else -> place[n] = 0 }
        }
    }

    /** O índice está estragado: procura as peças uma a uma. */
    @Suppress("UNCHECKED_CAST")
    private fun rebuild() {
        if (s.size > 120L shl 20) return
        val packed = ArrayList<Int>(); var i = 3L; var root: Map<String, Any?>? = null
        while (i < s.size) {
            if (s.at(i) == 'j'.code && s.at(i - 1) == 'b'.code && s.at(i - 2) == 'o'.code && s.at(i - 3).let { it == 32 || it in 9..13 || it in 48..57 }) {
                var p = i - 3; fun back(): Int? { while (p >= 0 && s.at(p) <= 32) p--; var v = 0L; var u = 1L; var any = false; while (p >= 0 && s.at(p) in 48..57 && u < 10_000_000_000) { v += (s.at(p) - 48) * u; u *= 10; p--; any = true }; return if (any) v.toInt() else null }
                val g = back(); val n = if (g != null) back() else null
                if (n != null) { place[n] = p + 1; val x = Lexer(s, i + 1); x.skip(); if (s.at(x.pos) == '<'.code && s.at(x.pos + 1) == '<'.code) { val d = runCatching { x.value() as? Map<String, Any?> }.getOrNull(); when ((d?.get("Type") as? Name)?.s) { "ObjStm" -> packed += n; "XRef" -> trailer = d!! + trailer; "Catalog" -> root = mapOf("Root" to Ref(n, 0)) }; i = maxOf(i, x.pos - 1) } }
            } else if (s.at(i) == 'r'.code && s.at(i - 1) == 'e'.code && s.at(i - 2) == 'l'.code && s.at(i - 3) == 'i'.code && s.at(i - 6) == 't'.code) (runCatching { Lexer(s, i + 1).value() }.getOrNull() as? Map<String, Any?>)?.let { trailer = trailer + it }
            i++
        }
        if (dict(trailer["Root"]) == null && root != null) trailer = trailer + root
        for (n in packed) runCatching { (see(Ref(n, 0)) as? Flow)?.let { f -> val x = Lexer(Ram(data(f))); repeat((see(f.dict["N"]) as Number).toInt()) { k -> val o = x.next() as Int; x.next(); if (o !in place) { place[o] = -n.toLong(); slot[o] = k } } } }
        if (dict(trailer["Root"]) == null) place.keys.toList().firstOrNull { (dict(Ref(it, 0))?.get("Type") as? Name)?.s == "Catalog" }?.let { trailer = trailer + ("Root" to Ref(it, 0)) }
    }

    // ---- As peças ----

    /** O que está no fim de um endereço. */
    fun see(v: Any?): Any? { var x = v; var n = 0; while (x is Ref && n++ < 12) x = load(x); return if (x is Ref) null else x }
    @Suppress("UNCHECKED_CAST") fun dict(v: Any?): Map<String, Any?>? = when (val x = see(v)) { is Map<*, *> -> x as Map<String, Any?>; is Flow -> x.dict; else -> null }
    fun list(v: Any?): List<Any?>? = see(v) as? List<Any?>
    fun num(v: Any?): Double? = (see(v) as? Number)?.toDouble()
    fun name(v: Any?): String? = (see(v) as? Name)?.s

    private fun load(r: Ref): Any? {
        if (kept.containsKey(r.n)) return kept[r.n]
        val p = place[r.n] ?: return null
        val v = runCatching {
            if (p < 0) pack((-p).toInt())[r.n] else if (p == 0L) null else {
                val x = Lexer(s, p); check(x.next() == r.n); x.next(); check((x.next() as? Word1)?.s == "obj")
                val o = x.value(); @Suppress("UNCHECKED_CAST") (if (o is Map<*, *>) flow(o as Map<String, Any?>, x, r) else null) ?: unlock(o, r)
            }
        }.getOrNull()
        kept[r.n] = v; return v
    }

    private fun flow(d: Map<String, Any?>, x: Lexer, r: Ref = Ref(0, 0)): Flow? {
        val back = x.pos; val w = x.next(); if (w !is Word1 || w.s != "stream") { x.pos = back; return null }
        var p = x.pos; if (s.at(p) == 13) p++; if (s.at(p) == 10) p++
        @Suppress("UNCHECKED_CAST") return Flow(unlock(d, r) as Map<String, Any?>, p, r)
    }

    private fun unlock(v: Any?, r: Ref): Any? { val l = lock ?: return v; return when (v) { is ByteArray -> l.text(v, r); is List<*> -> v.map { unlock(it, r) }; is Map<*, *> -> v.mapValues { unlock(it.value, r) }; else -> v } }

    private fun pack(n: Int): Map<Int, Any?> = packs.getOrPut(n) {
        val f = see(Ref(n, 0)) as? Flow ?: return emptyMap(); val b = Ram(data(f)); val x = Lexer(b); val first = num(f.dict["First"])!!.toLong()
        val heads = List(num(f.dict["N"])!!.toInt().coerceAtMost(100_000)) { (x.next() as Int) to (x.next() as Number).toLong() }
        HashMap<Int, Any?>().also { m -> heads.forEach { (k, at) -> m[k] = Lexer(b, first + at).value() } }
    }

    /** O conteúdo de uma peça, já aberto. */
    fun data(f: Flow, cap: Int = 24 shl 20): ByteArray {
        var n = (see(f.dict["Length"]) as? Number)?.toLong() ?: -1
        fun ends(p: Long): Boolean { val x = Lexer(s, p); x.skip(); return s.at(x.pos) == 'e'.code && s.at(x.pos + 1) == 'n'.code && s.at(x.pos + 2) == 'd'.code }
        if (n < 0 || f.from + n > s.size || !ends(f.from + n)) { var p = f.from; val top = minOf(s.size, f.from + cap); while (p < top && !(s.at(p) == 'e'.code && s.at(p + 1) == 'n'.code && s.at(p + 2) == 'd'.code && s.at(p + 3) == 's'.code && s.at(p + 8) == 'm'.code)) p++; n = p - f.from }
        n = minOf(n, cap.toLong())
        var b = (s as? Disk)?.copy(f.from, n.toInt()) ?: ByteArray(n.toInt()) { s.at(f.from + it).toByte() }
        val names = see(f.dict["Filter"] ?: f.dict["F"]).let { if (it is List<*>) it.map(::name) else listOf((it as? Name)?.s) }.filterNotNull()
        if ("Crypt" !in names && name(f.dict["Type"]) != "XRef") lock?.let { b = it.flow(b, f.ref) }
        val how = see(f.dict["DecodeParms"] ?: f.dict["DP"]).let { if (it is List<*>) it.map(::dict) else listOf(dict(it)) }
        names.forEachIndexed { i, x -> b = when (x) { "FlateDecode", "Fl" -> Codec.guess(Codec.inflate(b, cap), how.getOrNull(i)?.mapValues { see(it.value) }); "LZWDecode", "LZW" -> Codec.guess(Codec.lzw(b, num(how.getOrNull(i)?.get("EarlyChange"))?.toInt() ?: 1, cap), how.getOrNull(i)?.mapValues { see(it.value) }); "ASCII85Decode", "A85" -> Codec.a85(b); "ASCIIHexDecode", "AHx" -> Codec.hex(b); "RunLengthDecode", "RL" -> Codec.runs(b, cap); "Crypt" -> b; else -> return ByteArray(0) } }
        return b
    }
}

/** As formas de apertar bytes que aparecem em textos. As de imagem ficam com o Android. */
internal object Codec {
    fun inflate(b: ByteArray, cap: Int): ByteArray {
        fun go(raw: Boolean): ByteArray { val z = Inflater(raw); val o = ByteArrayOutputStream(b.size * 3); val t = ByteArray(16_384); try { z.setInput(b); while (!z.finished() && o.size() < cap) { val n = z.inflate(t); if (n == 0 && (z.needsInput() || z.needsDictionary())) break; o.write(t, 0, n) } } catch (_: Exception) { } finally { z.end() }; return o.toByteArray() }
        return go(false).ifEmpty { if (b.size > 2) go(true) else it }
    }
    private inline fun ByteArray.ifEmpty(f: (ByteArray) -> ByteArray) = if (isEmpty()) f(this) else this

    /** Desfaz a conta que troca cada valor pela diferença para o vizinho. */
    fun guess(b: ByteArray, d: Map<String, Any?>?): ByteArray {
        val p = (d?.get("Predictor") as? Number)?.toInt() ?: 1; if (p < 2) return b
        val bits = (d?.get("BitsPerComponent") as? Number)?.toInt() ?: 8; val colors = (d?.get("Colors") as? Number)?.toInt() ?: 1; val cols = (d?.get("Columns") as? Number)?.toInt() ?: 1
        val bpp = maxOf(1, colors * bits / 8); val row = (colors * bits * cols + 7) / 8
        if (p == 2) { if (bits == 8) for (y in 0 until b.size / row) for (x in bpp until row) b[y * row + x] = (b[y * row + x] + b[y * row + x - bpp]).toByte(); return b }
        val n = (b.size + row) / (row + 1); val o = ByteArray(n * row); var end = 0
        for (y in 0 until n) {
            val i = y * (row + 1); val k = y * row; val kind = b[i].toInt()
            for (x in 0 until minOf(row, b.size - i - 1)) {
                val v = b[i + 1 + x].toInt() and 255; val l = if (x >= bpp) o[k + x - bpp].toInt() and 255 else 0; val u = if (y > 0) o[k - row + x].toInt() and 255 else 0; val c = if (y > 0 && x >= bpp) o[k - row + x - bpp].toInt() and 255 else 0
                o[k + x] = (v + when (kind) { 1 -> l; 2 -> u; 3 -> (l + u) / 2; 4 -> { val e = l + u - c; val a = kotlin.math.abs(e - l); val g = kotlin.math.abs(e - u); val h = kotlin.math.abs(e - c); if (a <= g && a <= h) l else if (g <= h) u else c }; else -> 0 }).toByte(); end = k + x + 1
            }
        }
        return if (end == o.size) o else o.copyOf(end)
    }

    fun lzw(b: ByteArray, early: Int, cap: Int): ByteArray {
        val o = ByteArrayOutputStream(); val t = arrayOfNulls<ByteArray>(4_097); for (i in 0..255) t[i] = byteArrayOf(i.toByte()); var size = 258; var bits = 9; var hold = 0; var have = 0; var was: ByteArray? = null; var i = 0
        while (o.size() < cap) {
            while (have < bits && i < b.size) { hold = hold shl 8 or (b[i++].toInt() and 255); have += 8 }
            if (have < bits) break
            val c = hold ushr (have - bits) and ((1 shl bits) - 1); have -= bits; hold = hold and ((1 shl have) - 1)
            if (c == 256) { size = 258; bits = 9; was = null; continue }; if (c == 257) break
            val w = was; val now = t[c].takeIf { c < size } ?: w?.let { it + it[0] } ?: break
            o.write(now); if (w != null && size < 4_096) t[size++] = w + now[0]; was = now
            bits = when { size + early >= 2_048 -> 12; size + early >= 1_024 -> 11; size + early >= 512 -> 10; else -> 9 }
        }
        return o.toByteArray()
    }

    fun a85(b: ByteArray): ByteArray { val o = ByteArrayOutputStream(); var v = 0L; var n = 0; for (x in b) { val c = x.toInt() and 255; if (c == '~'.code) break; if (c == 'z'.code && n == 0) { repeat(4) { o.write(0) }; continue }; if (c !in 33..117) continue; v = v * 85 + (c - 33); if (++n == 5) { for (k in 3 downTo 0) o.write((v shr 8 * k).toInt() and 255); v = 0; n = 0 } }; if (n > 1) { repeat(5 - n) { v = v * 85 + 84 }; for (k in 3 downTo 5 - n) o.write((v shr 8 * k).toInt() and 255) }; return o.toByteArray() }
    fun hex(b: ByteArray): ByteArray = Lexer(Ram("<".toByteArray() + b)).next() as ByteArray
    fun runs(b: ByteArray, cap: Int): ByteArray { val o = ByteArrayOutputStream(); var i = 0; while (i < b.size && o.size() < cap) { val n = b[i++].toInt() and 255; if (n == 128) break; if (n < 128) { val k = minOf(n + 1, b.size - i); o.write(b, i, k); i += k } else if (i < b.size) { repeat(257 - n) { o.write(b[i].toInt()) }; i++ } }; return o.toByteArray() }
}

/**
 * Muitos PDFs vêm trancados só para ninguém editar, e abrem sem senha em qualquer leitor. A chave deles sai do próprio
 * arquivo. Quando há uma senha de leitura, esta conta não fecha, e o arquivo continua fechado.
 */
internal class Lock private constructor(private val key: ByteArray, private val flows: String, private val texts: String) {
    fun flow(b: ByteArray, r: Ref) = open(b, r, flows)
    fun text(b: ByteArray, r: Ref) = open(b, r, texts)
    private fun open(b: ByteArray, r: Ref, how: String): ByteArray = when (how) {
        "V2" -> rc4(mine(r, false), b); "AESV2" -> aes(mine(r, true), b); "AESV3" -> aes(key, b); else -> b
    }
    private fun mine(r: Ref, salt: Boolean): ByteArray { val d = MessageDigest.getInstance("MD5"); d.update(key); d.update(byteArrayOf(r.n.toByte(), (r.n shr 8).toByte(), (r.n shr 16).toByte(), r.g.toByte(), (r.g shr 8).toByte())); if (salt) d.update("sAlT".toByteArray()); return d.digest().copyOf(minOf(key.size + 5, 16)) }
    private fun aes(k: ByteArray, b: ByteArray): ByteArray = if (b.size < 32) ByteArray(0) else runCatching { Cipher.getInstance("AES/CBC/NoPadding").run { init(Cipher.DECRYPT_MODE, SecretKeySpec(k, "AES"), IvParameterSpec(b, 0, 16)); val o = doFinal(b, 16, (b.size - 16) / 16 * 16); val n = o.last().toInt(); if (n in 1..16) o.copyOf(o.size - n) else o } }.getOrDefault(ByteArray(0))

    companion object {
        private val PAD = intArrayOf(0x28, 0xBF, 0x4E, 0x5E, 0x4E, 0x75, 0x8A, 0x41, 0x64, 0x00, 0x4E, 0x56, 0xFF, 0xFA, 0x01, 0x08, 0x2E, 0x2E, 0x00, 0xB6, 0xD0, 0x68, 0x3E, 0x80, 0x2F, 0x0C, 0xA9, 0xFE, 0x64, 0x53, 0x69, 0x7A).map { it.toByte() }.toByteArray()
        fun rc4(k: ByteArray, b: ByteArray): ByteArray { val s = IntArray(256) { it }; var j = 0; for (i in 0..255) { j = (j + s[i] + (k[i % k.size].toInt() and 255)) and 255; val t = s[i]; s[i] = s[j]; s[j] = t }; var a = 0; j = 0; return ByteArray(b.size) { a = (a + 1) and 255; j = (j + s[a]) and 255; val t = s[a]; s[a] = s[j]; s[j] = t; (b[it].toInt() xor s[(s[a] + s[j]) and 255]).toByte() } }

        @Suppress("UNCHECKED_CAST")
        fun of(e: Map<String, Any?>, id: ByteArray): Lock? {
            if ((e["Filter"] as? Name)?.s != "Standard") return null
            val v = (e["V"] as? Number)?.toInt() ?: 0; val r = (e["R"] as? Number)?.toInt() ?: 2; val o = e["O"] as? ByteArray ?: return null; val u = e["U"] as? ByteArray ?: return null
            fun how(n: String): String { if (v < 4) return "V2"; val f = (e[n] as? Name)?.s ?: "Identity"; return (((e["CF"] as? Map<String, Any?>)?.get(f) as? Map<String, Any?>)?.get("CFM") as? Name)?.s ?: "None" }
            val key = if (r >= 5) {
                if (u.size < 48) return null; val ue = e["UE"] as? ByteArray ?: return null
                if (!hash(u.copyOfRange(32, 40), r).contentEquals(u.copyOf(32))) return null
                Cipher.getInstance("AES/CBC/NoPadding").run { init(Cipher.DECRYPT_MODE, SecretKeySpec(hash(u.copyOfRange(40, 48), r), "AES"), IvParameterSpec(ByteArray(16))); doFinal(ue, 0, 32) }
            } else {
                val n = if (r == 2) 5 else ((e["Length"] as? Number)?.toInt() ?: if (v >= 4) 128 else 40) / 8; val p = (e["P"] as? Number)?.toLong()?.toInt() ?: 0; val md = MessageDigest.getInstance("MD5")
                md.update(PAD); md.update(o, 0, minOf(32, o.size)); md.update(byteArrayOf(p.toByte(), (p shr 8).toByte(), (p shr 16).toByte(), (p shr 24).toByte())); md.update(id); if (r >= 4 && e["EncryptMetadata"] == false) md.update(ByteArray(4) { -1 })
                var k = md.digest(); if (r >= 3) repeat(50) { k = md.digest(k.copyOf(n)) }; k = k.copyOf(n)
                val good = if (r == 2) rc4(k, PAD).contentEquals(u.copyOf(32)) else { md.update(PAD); md.update(id); var x = rc4(k, md.digest()); for (i in 1..19) x = rc4(ByteArray(n) { (k[it].toInt() xor i).toByte() }, x); x.copyOf(16).contentEquals(u.copyOf(16)) }
                if (!good) return null; k
            }
            return Lock(key, how("StmF"), how("StrF"))
        }

        /** A conta das versões novas, com a senha vazia. */
        private fun hash(salt: ByteArray, r: Int): ByteArray {
            var k = MessageDigest.getInstance("SHA-256").digest(salt); if (r < 6) return k
            var i = 0; var last = 0
            while (i < 64 || last > i - 32) {
                val one = ByteArray(k.size * 64) { k[it % k.size] }
                val e = Cipher.getInstance("AES/CBC/NoPadding").run { init(Cipher.ENCRYPT_MODE, SecretKeySpec(k.copyOf(16), "AES"), IvParameterSpec(k, 16, 16)); doFinal(one) }
                k = MessageDigest.getInstance(when ((0 until 16).sumOf { e[it].toInt() and 255 } % 3) { 0 -> "SHA-256"; 1 -> "SHA-384"; else -> "SHA-512" }).digest(e); last = e.last().toInt() and 255; i++
            }
            return k.copyOf(32)
        }
    }
}
