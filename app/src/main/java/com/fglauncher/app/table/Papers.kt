package com.fglauncher.app.table

import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.xml.parsers.SAXParserFactory

/** Um arquivo emprestado: quem o abriu ainda vai garantir que ele chegou ao disco, e por isso é quem o fecha. */
class Loan(private val to: OutputStream) : OutputStream() {
    override fun write(b: Int) = to.write(b)
    override fun write(b: ByteArray, off: Int, len: Int) = to.write(b, off, len)
    override fun flush() = to.flush()
    override fun close() = to.flush()
}

/** As planilhas de outros programas: Excel (xlsx), LibreOffice (ods) e csv. Lê o que importa delas e grava xlsx e csv. */
object Papers {
    private const val MOST = 80L shl 20
    private const val XML = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"

    /** Abre pelo conteúdo, e não pelo nome: um ods renomeado também abre. */
    fun read(name: String, b: ByteArray, l: Locale): Book = if (b.size > 3 && b[0] == 'P'.code.toByte() && b[1] == 'K'.code.toByte()) { val z = unzip(ByteArrayInputStream(b)); if ("content.xml" in z) ods(z) else xlsx(z) } else Book(arrayListOf(csv(text(b), l, name.substringBeforeLast('.').take(31).ifEmpty { "1" })))

    private fun unzip(i: InputStream): Map<String, ByteArray> {
        val out = HashMap<String, ByteArray>(); var left = MOST
        ZipInputStream(i).use { z -> while (true) { val e = z.nextEntry ?: break; val n = e.name.trimStart('/'); if (e.isDirectory || !(n.endsWith(".xml") || n.endsWith(".rels")) || n.contains("theme")) { if ("chart" in n || "media/" in n || "Pictures/" in n || "drawing" in n) out["!"] = ByteArray(0); continue }
            if ("/charts/" in n || "/drawings/" in n) out["!"] = ByteArray(0)
            val o = java.io.ByteArrayOutputStream(); val b = ByteArray(32_768); while (true) { val k = z.read(b); if (k < 0) break; left -= k; check(left > 0) { "grande demais" }; o.write(b, 0, k) }; out[n] = o.toByteArray() } }
        return out
    }

    private fun walk(b: ByteArray?, h: DefaultHandler) {
        b ?: return
        val f = SAXParserFactory.newInstance().apply { isNamespaceAware = false; for (x in listOf("http://xml.org/sax/features/external-general-entities", "http://xml.org/sax/features/external-parameter-entities")) runCatching { setFeature(x, false) } }
        f.newSAXParser().xmlReader.apply { contentHandler = h; setEntityResolver { _, _ -> InputSource(ByteArrayInputStream(ByteArray(0))) } }.parse(InputSource(ByteArrayInputStream(b)))
    }
    private fun Attributes.of(n: String): String? = getValue(n) ?: (0 until length).firstOrNull { getQName(it).substringAfter(':') == n }?.let(::getValue)

    // ---- Excel ----

    private fun xlsx(z: Map<String, ByteArray>): Book {
        val words = ArrayList<String>()
        walk(z["xl/sharedStrings.xml"], object : DefaultHandler() { val b = StringBuilder(); var on = false; var skip = false
            override fun startElement(u: String?, l: String?, q: String, a: Attributes) { when (q.substringAfter(':')) { "si" -> b.setLength(0); "t" -> on = !skip; "rPh" -> skip = true } }
            override fun characters(c: CharArray, s: Int, n: Int) { if (on) b.append(c, s, n) }
            override fun endElement(u: String?, l: String?, q: String) { when (q.substringAfter(':')) { "si" -> words += b.toString(); "t" -> on = false; "rPh" -> skip = false } } })
        val styles = styles(z["xl/styles.xml"])
        val rels = HashMap<String, String>()
        walk(z["xl/_rels/workbook.xml.rels"], object : DefaultHandler() { override fun startElement(u: String?, l: String?, q: String, a: Attributes) { if (q.substringAfter(':') == "Relationship") rels[a.of("Id").orEmpty()] = a.of("Target").orEmpty().let { if (it.startsWith("/")) it.drop(1) else "xl/$it" } } })
        val sheets = ArrayList<Pair<String, String>>(); var old = false
        walk(z["xl/workbook.xml"], object : DefaultHandler() { override fun startElement(u: String?, l: String?, q: String, a: Attributes) { when (q.substringAfter(':')) { "sheet" -> sheets += a.of("name").orEmpty() to (a.getValue("r:id") ?: (0 until a.length).firstOrNull { a.getQName(it).endsWith(":id") }?.let(a::getValue)).orEmpty(); "workbookPr" -> old = a.of("date1904") in setOf("1", "true") } } })
        val book = Book(ArrayList()); book.lost = "!" in z
        for ((name, id) in sheets) { val t = Table(name.ifEmpty { "${book.tables.size + 1}" }); book.tables += t; walk(z[rels[id]], Leaf(t, words, styles, old) { book.lost = true }) }
        check(book.tables.isNotEmpty()) { "sem folhas" }
        return book
    }

    private class Leaf(val t: Table, val words: List<String>, val styles: List<Int>, val old: Boolean, val lose: () -> Unit) : DefaultHandler() {
        val v = StringBuilder(); val f = StringBuilder(); val inline = StringBuilder(); var on = 0
        var r = -1; var c = -1; var kind = ""; var style = 0; var shared: String? = null; var array = false; val heads = HashMap<String, Triple<Int, Int, String>>()
        override fun startElement(u: String?, l: String?, q: String, a: Attributes) { when (q.substringAfter(':')) {
            "row" -> { r = a.of("r")?.toIntOrNull()?.minus(1) ?: (r + 1); c = -1 }
            "c" -> { val ref = a.of("r"); if (ref != null) { val i = ref.indexOfFirst(Char::isDigit); c = Spot.column(ref.take(i)); r = (ref.drop(i).toIntOrNull() ?: 1) - 1 } else c++; kind = a.of("t").orEmpty(); style = styles.getOrElse(a.of("s")?.toIntOrNull() ?: 0) { 0 }; v.setLength(0); f.setLength(0); inline.setLength(0); shared = null; array = false }
            "v" -> on = 1; "f" -> { on = 2; if (a.of("t") == "shared") shared = a.of("si"); if (a.of("t") == "array" && a.of("ref")?.contains(':') == true) array = true }; "t" -> on = 3
            "col" -> { val w = a.of("width")?.toDoubleOrNull(); val x = a.of("min")?.toIntOrNull(); val y = a.of("max")?.toIntOrNull(); if (w != null && x != null && y != null && a.of("hidden") != "1" && y - x < 200) for (i in x..y) if (i <= Spot.COLS) t.wide[i - 1] = (w * 7.4 + 8).toInt().coerceIn(28, 700) }
            "mergeCell" -> lose()
        } }
        override fun characters(ch: CharArray, s: Int, n: Int) { when (on) { 1 -> v.append(ch, s, n); 2 -> f.append(ch, s, n); 3 -> inline.append(ch, s, n) } }
        override fun endElement(u: String?, l: String?, q: String) { when (q.substringAfter(':')) { "v", "f", "t" -> on = 0; "c" -> keep() } }
        private fun keep() {
            if (r !in 0 until Spot.ROWS || c !in 0 until Spot.COLS) { if (v.isNotEmpty()) lose(); return }
            var form = f.toString().trim(); val s = v.toString()
            shared?.let { id -> if (form.isNotEmpty()) heads[id] = Triple(r, c, form) else heads[id]?.let { (hr, hc, h) -> form = Formula.shift(clean(h), r - hr, c - hc) } }
            if (form.isNotEmpty()) form = clean(form)
            val x = when {
                form.isNotEmpty() && !array -> Cell(f = form, s = style)
                kind == "s" -> Cell(t = words.getOrElse(s.toIntOrNull() ?: -1) { "" }, s = style); kind == "inlineStr" -> Cell(t = inline.toString(), s = style)
                kind == "str" || kind == "e" -> Cell(t = s, s = style); kind == "b" -> Cell(b = s == "1", s = style)
                s.isEmpty() -> Cell(s = style); kind == "d" -> Look.read(s, Locale.ROOT).copy(s = style)
                else -> Cell(n = s.toDoubleOrNull()?.let { if (old && Style.shape(style) in setOf(Shape.DATE, Shape.BOTH)) it + 1462 else it }, s = style)
            }
            t[r, c] = x
        }
        private fun clean(s: String) = Formula.join(Formula.cut(s, Tongue.FILE), Tongue.FILE)
    }

    private class Look2(val shape: Shape, val digits: Int)
    private fun shapeOf(id: Int, code: String?): Look2 {
        when (id) { 0 -> return Look2(Shape.AUTO, -1); 1 -> return Look2(Shape.AUTO, 0); 2 -> return Look2(Shape.AUTO, 2); 3, 37, 38 -> return Look2(Shape.NUMBER, 0); 4, 39, 40 -> return Look2(Shape.NUMBER, 2); 9 -> return Look2(Shape.PERCENT, 0); 10 -> return Look2(Shape.PERCENT, 2); in 5..8, 41, 42, 43, 44 -> return Look2(Shape.MONEY, 2); in 14..17 -> return Look2(Shape.DATE, -1); in 18..21, 45, 46, 47 -> return Look2(Shape.TIME, -1); 22 -> return Look2(Shape.BOTH, -1); 49 -> return Look2(Shape.TEXT, -1) }
        val c = code?.substringBefore(';') ?: return Look2(Shape.AUTO, -1); val bare = c.replace(Regex("\"[^\"]*\"|\\[(?!\\$|h|m|s)[^]]*]|\\\\."), "").replace(Regex("\\[\\$[^]]*]"), "").lowercase(Locale.ROOT)
        val digits = bare.substringAfter('.', "").takeWhile { it == '0' || it == '#' }.length
        val day = 'd' in bare || 'y' in bare; val hour = 'h' in bare || "ss" in bare
        return when { '%' in bare -> Look2(Shape.PERCENT, digits); day && hour -> Look2(Shape.BOTH, -1); day -> Look2(Shape.DATE, -1); hour -> Look2(Shape.TIME, -1); bare == "@" -> Look2(Shape.TEXT, -1); Regex("R\\$|\\$|€|£|\\[\\$[^-]").containsMatchIn(c) -> Look2(Shape.MONEY, digits); ',' in bare -> Look2(Shape.NUMBER, digits); '0' in bare || '#' in bare -> Look2(Shape.AUTO, digits); else -> Look2(Shape.AUTO, -1) }
    }

    /** As cores de fundo da planilha, na ordem do estilo. A primeira é nenhuma. */
    val FILLS = listOf(0, 0xFFFFF2B3.toInt(), 0xFFCDE8C5.toInt(), 0xFFC9DFF5.toInt(), 0xFFF7D0C8.toInt(), 0xFFE2D3F2.toInt(), 0xFFFFDDB0.toInt(), 0xFFDDDDDD.toInt())
    private fun nearest(rgb: String?): Int {
        val v = rgb?.takeLast(6)?.toIntOrNull(16) ?: return 0; var r = v shr 16; var g = v shr 8 and 255; var b = v and 255; if (r > 246 && g > 246 && b > 246) return 0
        // Clareia a cor até a força das nossas, para que o amarelo vivo caia no amarelo claro.
        val far = maxOf(255 - r, 255 - g, 255 - b); r = 255 - (255 - r) * 77 / far; g = 255 - (255 - g) * 77 / far; b = 255 - (255 - b) * 77 / far
        return (1..7).minByOrNull { val f = FILLS[it]; val x = (f shr 16 and 255) - r; val y = (f shr 8 and 255) - g; val z = (f and 255) - b; x * x + y * y + z * z } ?: 0
    }

    private fun styles(b: ByteArray?): List<Int> {
        val codes = HashMap<Int, String>(); val fonts = ArrayList<Int>(); val fills = ArrayList<Int>(); val out = ArrayList<Int>(); var part = ""
        walk(b, object : DefaultHandler() {
            override fun startElement(u: String?, l: String?, q: String, a: Attributes) { when (val n = q.substringAfter(':')) {
                "fonts", "fills", "cellXfs", "cellStyleXfs", "borders", "dxfs", "cellStyles" -> part = n
                "numFmt" -> if (part.isEmpty() || part != "dxfs") codes[a.of("numFmtId")?.toIntOrNull() ?: -1] = a.of("formatCode").orEmpty()
                "font" -> if (part == "fonts") fonts += 0
                "b" -> if (part == "fonts" && a.of("val") != "0") fonts[fonts.lastIndex] = fonts.last() or Style.BOLD
                "i" -> if (part == "fonts" && a.of("val") != "0") fonts[fonts.lastIndex] = fonts.last() or Style.ITALIC
                "fill" -> if (part == "fills") fills += 0
                "fgColor" -> if (part == "fills" && fills.isNotEmpty()) fills[fills.lastIndex] = nearest(a.of("rgb"))
                "xf" -> if (part == "cellXfs") { val x = shapeOf(a.of("numFmtId")?.toIntOrNull() ?: 0, codes[a.of("numFmtId")?.toIntOrNull() ?: 0]); out += Style.fill(Style.digits(Style.shape(fonts.getOrElse(a.of("fontId")?.toIntOrNull() ?: 0) { 0 }, x.shape), x.digits), fills.getOrElse(a.of("fillId")?.toIntOrNull() ?: 0) { 0 }) }
                "alignment" -> if (part == "cellXfs" && out.isNotEmpty()) out[out.lastIndex] = Style.side(out.last(), when (a.of("horizontal")) { "left" -> 1; "center", "centerContinuous" -> 2; "right" -> 3; else -> 0 })
            } }
            override fun endElement(u: String?, l: String?, q: String) { if (q.substringAfter(':') == part) part = "-" }
        })
        return out
    }

    private fun esc(s: String): String { val b = StringBuilder(s.length + 8); for (c in s) when (c) { '&' -> b.append("&amp;"); '<' -> b.append("&lt;"); '>' -> b.append("&gt;"); '"' -> b.append("&quot;"); else -> if (c >= ' ' || c == '\n' || c == '\t') b.append(c) }; return b.toString() }

    fun xlsx(book: Book, l: Locale, out: OutputStream) = ZipOutputStream(Loan(out)).use { z ->
        fun put(name: String, text: String) { z.putNextEntry(ZipEntry(name)); z.write(text.toByteArray()); z.closeEntry() }
        val n = book.tables.size; val calc = Calc(book, Tongue.of(l)); val used = LinkedHashMap<Int, Int>().apply { put(0, 0) }
        book.tables.forEach { t -> t.cells.values.forEach { x -> used.getOrPut(x.s) { used.size } } }
        val main = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"; val rel = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
        put("[Content_Types].xml", "$XML<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/><Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/><Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/>${(1..n).joinToString("") { "<Override PartName=\"/xl/worksheets/sheet$it.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>" }}</Types>")
        put("_rels/.rels", "$XML<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"$rel/officeDocument\" Target=\"xl/workbook.xml\"/></Relationships>")
        put("xl/_rels/workbook.xml.rels", "$XML<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">${(1..n).joinToString("") { "<Relationship Id=\"rId$it\" Type=\"$rel/worksheet\" Target=\"worksheets/sheet$it.xml\"/>" }}<Relationship Id=\"rId${n + 1}\" Type=\"$rel/styles\" Target=\"styles.xml\"/></Relationships>")
        put("xl/workbook.xml", "$XML<workbook xmlns=\"$main\" xmlns:r=\"$rel\"><sheets>${book.tables.withIndex().joinToString("") { (i, t) -> "<sheet name=\"${esc(t.name)}\" sheetId=\"${i + 1}\" r:id=\"rId${i + 1}\"/>" }}</sheets><calcPr calcId=\"191029\" fullCalcOnLoad=\"1\"/></workbook>")
        // Os estilos usados, e só eles.
        val cash = Look.money(l); val codes = LinkedHashMap<String, Int>()
        fun code(s: Int): Int { val d = Style.digits(s); val zeros = if (d > 0) "." + "0".repeat(d) else ""
            val c = when (Style.shape(s)) { Shape.AUTO -> if (d < 0) return 0 else "0$zeros"; Shape.NUMBER -> "#,##0" + if (d < 0) ".##" else zeros; Shape.MONEY -> "\"$cash\" #,##0" + if (d < 0) ".00" else zeros; Shape.PERCENT -> "0$zeros%"; Shape.DATE -> return 14; Shape.TIME -> "[hh]:mm"; Shape.BOTH -> return 22; Shape.TEXT -> return 49 }
            return codes.getOrPut(c) { 164 + codes.size } }
        val xfs = used.keys.joinToString("") { s -> val side = listOf("", "left", "center", "right")[Style.side(s)]; "<xf numFmtId=\"${code(s)}\" fontId=\"${s and 3}\" fillId=\"${Style.fill(s).let { if (it == 0) 0 else it + 1 }}\" borderId=\"0\" xfId=\"0\" applyNumberFormat=\"1\" applyFont=\"1\" applyFill=\"1\"" + if (side.isEmpty()) "/>" else " applyAlignment=\"1\"><alignment horizontal=\"$side\"/></xf>" }
        put("xl/styles.xml", "$XML<styleSheet xmlns=\"$main\">${if (codes.isEmpty()) "" else "<numFmts count=\"${codes.size}\">${codes.entries.joinToString("") { (c, i) -> "<numFmt numFmtId=\"$i\" formatCode=\"${esc(c)}\"/>" }}</numFmts>"}<fonts count=\"4\">${(0..3).joinToString("") { "<font>${if (it and 1 != 0) "<b/>" else ""}${if (it and 2 != 0) "<i/>" else ""}<sz val=\"11\"/><name val=\"Calibri\"/></font>" }}</fonts><fills count=\"9\"><fill><patternFill patternType=\"none\"/></fill><fill><patternFill patternType=\"gray125\"/></fill>${FILLS.drop(1).joinToString("") { "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"${"%08X".format(it)}\"/><bgColor indexed=\"64\"/></patternFill></fill>" }}</fills><borders count=\"1\"><border><left/><right/><top/><bottom/><diagonal/></border></borders><cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs><cellXfs count=\"${used.size}\">$xfs</cellXfs><cellStyles count=\"1\"><cellStyle name=\"Normal\" xfId=\"0\" builtinId=\"0\"/></cellStyles></styleSheet>")
        book.tables.forEachIndexed { i, t ->
            z.putNextEntry(ZipEntry("xl/worksheets/sheet${i + 1}.xml")); val o = z.bufferedWriter()
            o.write("$XML<worksheet xmlns=\"$main\">"); if (t.wide.isNotEmpty()) o.write("<cols>${t.wide.entries.sortedBy { it.key }.joinToString("") { (c, w) -> "<col min=\"${c + 1}\" max=\"${c + 1}\" width=\"${"%.2f".format(Locale.ROOT, (w - 8).coerceAtLeast(8) / 7.4)}\" customWidth=\"1\"/>" }}</cols>")
            o.write("<sheetData>"); var row = -1
            for (k in t.cells.keys.sorted()) { val r = Spot.row(k); val c = Spot.col(k); val x = t.cells[k] ?: continue
                if (r != row) { if (row >= 0) o.write("</row>"); o.write("<row r=\"${r + 1}\">"); row = r }
                val at = "<c r=\"${Spot.name(r, c)}\" s=\"${used[x.s]}\""
                o.write(when {
                    x.f.isNotEmpty() -> { val v = calc.value(i, r, c); val (kind, s) = when (v) { is Double -> "" to num(v); is Boolean -> " t=\"b\"" to (if (v) "1" else "0"); is Err -> " t=\"e\"" to (if (v.s == "#CYCLE!") "#REF!" else v.s); else -> " t=\"str\"" to esc("${v ?: ""}") }; "$at$kind><f>${esc(new(x.f))}</f><v>$s</v></c>" }
                    x.n != null -> "$at><v>${num(x.n)}</v></c>"; x.b != null -> "$at t=\"b\"><v>${if (x.b) 1 else 0}</v></c>"
                    x.t.isNotEmpty() -> "$at t=\"inlineStr\"><is><t xml:space=\"preserve\">${esc(x.t)}</t></is></c>"; else -> "$at/>"
                })
            }
            if (row >= 0) o.write("</row>"); o.write("</sheetData></worksheet>"); o.flush(); z.closeEntry()
        }
    }
    private fun num(n: Double) = if (n == Math.rint(n) && kotlin.math.abs(n) < 1e15) "${n.toLong()}" else "$n"
    /** O Excel só reconhece as funções mais novas com este começo. */
    private val NEW = setOf("CONCAT", "TEXTJOIN", "IFS", "SWITCH", "XLOOKUP", "STDEV.S", "STDEV.P", "RANK.EQ", "IFNA")
    private fun new(f: String) = Formula.cut(f, Tongue.FILE).let { l -> Formula.join(l.map { if (it.k == K.NAME && it.s in NEW) Tok(K.NAME, "_xlfn." + it.s) else it }, Tongue.FILE) }

    // ---- LibreOffice ----

    private fun ods(z: Map<String, ByteArray>): Book {
        val book = Book(ArrayList()); book.lost = "!" in z
        val styles = HashMap<String, Int>(); val shapes = HashMap<String, Look2>()
        for (part in listOf("styles.xml", "content.xml")) walk(z[part], object : DefaultHandler() {
            var symbol = false; var name = ""; var number = ""; var digits = -1; var kind = Shape.AUTO; var hour = false; var day = false
            override fun startElement(u: String?, l: String?, q: String, a: Attributes) { when (q) {
                "number:number-style", "number:currency-style", "number:percentage-style", "number:date-style", "number:time-style" -> { number = a.of("name").orEmpty(); digits = -1; hour = false; day = false; kind = when (q) { "number:currency-style" -> Shape.MONEY; "number:percentage-style" -> Shape.PERCENT; "number:date-style" -> Shape.DATE; "number:time-style" -> Shape.TIME; else -> Shape.AUTO } }
                "number:number" -> { digits = a.of("decimal-places")?.toIntOrNull() ?: digits; if (a.of("grouping") == "true" && kind == Shape.AUTO) kind = Shape.NUMBER }
                "number:text" -> symbol = kind == Shape.AUTO || kind == Shape.NUMBER
                "number:hours" -> hour = true; "number:day" -> day = true
                "style:style" -> if (a.of("family") == "table-cell") { name = a.of("name").orEmpty(); styles[name] = shapes[a.of("data-style-name")]?.let { Style.digits(Style.shape(styles[a.of("parent-style-name")] ?: 0, it.shape), it.digits) } ?: styles[a.of("parent-style-name")] ?: 0 } else name = ""
                "style:text-properties" -> if (name.isNotEmpty()) { var s = styles[name] ?: 0; if (a.of("font-weight") == "bold") s = s or Style.BOLD; if (a.of("font-style") == "italic") s = s or Style.ITALIC; styles[name] = s }
                "style:table-cell-properties" -> if (name.isNotEmpty()) a.of("background-color")?.takeIf { it.startsWith("#") }?.let { styles[name] = Style.fill(styles[name] ?: 0, nearest(it.drop(1))) }
                "style:paragraph-properties" -> if (name.isNotEmpty()) a.of("text-align")?.let { styles[name] = Style.side(styles[name] ?: 0, when (it) { "start", "left" -> 1; "center" -> 2; "end", "right" -> 3; else -> 0 }) }
            } }
            override fun characters(ch: CharArray, s: Int, n: Int) { if (symbol && String(ch, s, n).any { it in "$€£" }) kind = Shape.MONEY }
            override fun endElement(u: String?, l: String?, q: String) { if (q == "number:text") symbol = false; if (q.startsWith("number:") && q.endsWith("-style")) { if (kind == Shape.DATE && hour) kind = Shape.BOTH; shapes[number] = Look2(kind, digits) } else if (q == "style:style") name = "" }
        })
        walk(z["content.xml"], object : DefaultHandler() {
            var t: Table? = null; var r = 0; var c = 0; var many = 1; var again = 1; var cell: Cell? = null; val b = StringBuilder(); var on = false; var kind = ""; var note = false; var row = ArrayList<Pair<Int, Cell>>(); var first = true
            override fun startElement(u: String?, l: String?, q: String, a: Attributes) { when (q) {
                "table:table" -> { t = Table(a.of("name").orEmpty().ifEmpty { "${book.tables.size + 1}" }).also { book.tables += it }; r = 0 }
                "table:table-row" -> { c = 0; again = a.of("number-rows-repeated")?.toIntOrNull() ?: 1; row = ArrayList() }
                "table:covered-table-cell", "table:table-cell" -> { many = a.of("number-columns-repeated")?.toIntOrNull() ?: 1; b.setLength(0); first = true; if (a.of("number-columns-spanned")?.let { it != "1" } == true) book.lost = true
                    kind = a.of("value-type").orEmpty(); val s = styles[a.of("style-name")] ?: 0; val f = a.of("formula")?.let(::formula).orEmpty()
                    cell = if (f.isNotEmpty()) Cell(f = f, s = s) else when (kind) { "float", "currency", "percentage" -> Cell(n = a.of("value")?.toDoubleOrNull(), s = if (Style.shape(s) != Shape.AUTO) s else Style.shape(s, when (kind) { "currency" -> Shape.MONEY; "percentage" -> Shape.PERCENT; else -> Shape.AUTO }))
                        "date" -> a.of("date-value").orEmpty().let { d -> val x = Look.read(d.substringBefore('T').plus(d.substringAfter('T', "").let { h -> if (h.isEmpty()) "" else " " + h.take(8) }), Locale.ROOT); Cell(n = x.n, s = if (Style.shape(s) == Shape.AUTO) Style.shape(s, Style.shape(x.s)) else s) }
                        "time" -> Cell(n = Regex("PT(\\d+)H(\\d+)M([\\d.,]+)S").matchEntire(a.of("time-value").orEmpty())?.let { m -> (m.groupValues[1].toInt() * 3600 + m.groupValues[2].toInt() * 60 + m.groupValues[3].replace(',', '.').toDouble()) / 86_400 }, s = Style.shape(s, Shape.TIME)); "boolean" -> Cell(b = a.of("boolean-value") == "true", s = s); else -> Cell(s = s) } }
                "office:annotation" -> note = true
                "text:p" -> if (!note && cell != null) { on = true; if (!first) b.append('\n'); first = false }
                "text:s" -> if (on) b.append(" ".repeat(a.of("c")?.toIntOrNull() ?: 1)); "text:tab" -> if (on) b.append('\t'); "text:line-break" -> if (on) b.append('\n')
                "draw:frame" -> book.lost = true
            } }
            override fun characters(ch: CharArray, s: Int, n: Int) { if (on) b.append(ch, s, n) }
            override fun endElement(u: String?, l: String?, q: String) { when (q) {
                "text:p" -> on = false; "office:annotation" -> note = false
                "table:covered-table-cell", "table:table-cell" -> { val x = cell; cell = null
                    if (x != null) { val y = if (x.f.isEmpty() && (kind == "string" || kind.isEmpty()) && b.isNotEmpty()) x.copy(t = b.toString()) else x
                        // Uma linha inteira só com cor de fundo vem repetida até o fim da folha: disso basta o que tem conteúdo.
                        if (!y.empty) for (i in 0 until many.coerceAtMost(500)) if (c + i < Spot.COLS) row += c + i to y else book.lost = true else if (y.s != 0 && many < 30) for (i in 0 until many) if (c + i < Spot.COLS) row += c + i to y }
                    c += many }
                "table:table-row" -> { val e = t; if (e != null && row.isNotEmpty()) for (i in 0 until again.coerceAtMost(if (row.any { !it.second.empty }) 2_000 else 30)) if (r + i < Spot.ROWS) row.forEach { (k, x) -> e[r + i, k] = if (i == 0 || x.f.isEmpty()) x else x.copy(f = Formula.shift(x.f, i, 0)) } else book.lost = true; r += again }
                "table:table" -> t = null
            } }
        })
        check(book.tables.isNotEmpty()) { "sem folhas" }
        return book
    }

    /** "of:=SUM([.A1:.B2];[$Folha.C3])" vira "SUM(A1:B2,Folha!C3)". */
    private fun formula(s: String): String {
        val f = s.removePrefix("of:").removePrefix("oooc:").removePrefix("=").replace(Regex("\\[([^]]*)]")) { m ->
            val p = m.groupValues[1].split(':').map { x -> val i = x.lastIndexOf('.'); x.take(i).removePrefix("$") to x.drop(i + 1) }; val sheet = p[0].first
            (if (sheet.isEmpty()) "" else if (sheet.startsWith("'")) "$sheet!" else Formula.quote(sheet) + "!") + p.joinToString(":") { it.second }
        }
        return Formula.join(Formula.cut(f, Tongue.FILE), Tongue.FILE)
    }

    // ---- CSV ----

    fun text(b: ByteArray): String { val u = runCatching { Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(b)).toString() }.getOrNull(); return (u ?: String(b, charset("windows-1252"))).removePrefix("\uFEFF") }

    /** O separador que mais se repete igual nas primeiras linhas: ponto e vírgula, vírgula, tabulação ou barra. */
    private fun mark(s: String): Char { val l = rows(s.take(20_000), '\u0000').map { it[0] }.filter { it.isNotBlank() }.take(12); return ";,\t|".maxByOrNull { c -> val n = l.map { x -> var q = false; x.count { if (it == '"') q = !q; it == c && !q } }; val top = n.groupingBy { it }.eachCount().filterKeys { it > 0 }.maxByOrNull { it.value } ; if (top == null) 0 else top.value * 100 + minOf(top.key, 40) + if (c == ';') 1 else 0 } ?: ';' }

    fun rows(s: String, by: Char): List<List<String>> {
        val out = ArrayList<List<String>>(); var row = ArrayList<String>(); val b = StringBuilder(); var q = false; var i = 0
        while (i < s.length) { val c = s[i]
            when { q -> if (c == '"') { if (s.getOrNull(i + 1) == '"') { b.append('"'); i++ } else { q = false; if (by == '\u0000') b.append('"') } } else b.append(c)
                c == '"' && (b.isEmpty() || by == '\u0000') -> { q = true; if (by == '\u0000') b.append('"') }
                c == by -> { row.add(b.toString()); b.setLength(0) }
                c == '\r' -> Unit; c == '\n' -> { row.add(b.toString()); b.setLength(0); out += row; row = ArrayList() }
                else -> b.append(c) }
            i++ }
        if (b.isNotEmpty() || row.isNotEmpty()) { row.add(b.toString()); out += row }
        return out
    }

    fun csv(s: String, l: Locale, name: String = "1"): Table {
        val by = mark(s); val t = Table(name)
        // Com vírgula separando colunas, as casas decimais só podem estar com ponto, em qualquer idioma.
        val how = if (by == ',') Locale.US else l
        rows(s, by).take(Spot.ROWS).forEachIndexed { r, row -> row.take(Spot.COLS).forEachIndexed { c, x -> if (x.isNotEmpty()) t[r, c] = guess(x, how, l) } }
        return t
    }
    /** Um código com zeros à esquerda ou um CPF é texto: virando número, perderia algarismos. */
    private fun guess(x: String, how: Locale, l: Locale): Cell { val d = x.trim(); if (d.length > 1 && d[0] == '0' && d.all(Char::isDigit) || d.count(Char::isDigit) > 15 || d.startsWith("+")) return Cell(t = x); val v = Look.read(x, how); return if (v.n == null && v.b == null && how !== l) Look.read(x, l).takeIf { Style.shape(it.s) in setOf(Shape.DATE, Shape.BOTH, Shape.MONEY) } ?: Cell(t = x) else v }

    fun csv(book: Book, i: Int, l: Locale, g: Tongue): String { val t = book.tables[i]; val calc = Calc(book, g); val by = g.sep
        return (0 until t.rows).joinToString("\r\n") { r -> val last = (t.cols - 1 downTo 0).firstOrNull { t[r, it]?.empty == false } ?: -1; (0..last).joinToString("$by") { c -> val x = Look.show(calc.value(i, r, c), t[r, c]?.s?.let { if (Style.shape(it) in setOf(Shape.DATE, Shape.TIME, Shape.BOTH, Shape.PERCENT)) it else 0 } ?: 0, g, l); if (x.any { it == by || it == '"' || it == '\n' }) "\"" + x.replace("\"", "\"\"") + "\"" else x } } + "\r\n" }
}
