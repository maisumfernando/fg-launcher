package com.fglauncher.app.write

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.io.StringReader
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.xml.parsers.SAXParserFactory

@Serializable enum class Kind { TEXT, TITLE, HEAD, SUB, BULLET, NUMBER, QUOTE }
@Serializable enum class Side { LEFT, CENTER, RIGHT, EVEN }

/** Um trecho com estilo, contado em letras dentro do parágrafo. */
@Serializable data class Mark(val from: Int, val to: Int, val style: Int)

@Serializable data class Par(val text: String, val kind: Kind = Kind.TEXT, val side: Side = Side.LEFT, val marks: List<Mark> = emptyList())

/**
 * Um texto do editor da mesa. Sabe virar arquivo do Word e ler de volta o que importa dele: letras, negrito, itálico,
 * sublinhado, títulos, listas e alinhamento. Imagens e tabelas elaboradas ficam de fora, e quem abre é avisado disso.
 */
@Serializable
data class Doc(val pars: List<Par> = listOf(Par(""))) {
    /** O que foi deixado de fora ao ler um arquivo de outro programa. */
    @kotlinx.serialization.Transient var lost = false

    val plain: String get() { var n = 0; return pars.joinToString("\n") { p -> n = if (p.kind == Kind.NUMBER) n + 1 else 0; when (p.kind) { Kind.BULLET -> "• " + p.text; Kind.NUMBER -> "$n. " + p.text; else -> p.text } } }
    val name: String get() = pars.firstOrNull { it.text.isNotBlank() }?.text?.trim()?.take(60).orEmpty()
    val words: Int get() = pars.sumOf { p -> p.text.split(Regex("\\s+")).count { it.any(Char::isLetterOrDigit) } }

    fun json(): String = JSON.encodeToString(serializer(), this)

    // ---- Word ----

    fun docx(out: OutputStream) = ZipOutputStream(com.fglauncher.app.table.Loan(out)).use { z ->
        fun put(name: String, text: String) { z.putNextEntry(ZipEntry(name)); z.write(text.toByteArray()); z.closeEntry() }
        put("[Content_Types].xml", """$XML<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/><Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/><Override PartName="/word/numbering.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.numbering+xml"/></Types>""")
        put("_rels/.rels", """$XML<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/></Relationships>""")
        put("word/_rels/document.xml.rels", """$XML<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/><Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/numbering" Target="numbering.xml"/></Relationships>""")
        fun style(id: String, name: String, size: Int, bold: Boolean, before: Int, more: String = "") = """<w:style w:type="paragraph" w:styleId="$id"><w:name w:val="$name"/><w:basedOn w:val="Normal"/><w:next w:val="Normal"/><w:qFormat/><w:pPr><w:keepNext/><w:spacing w:before="$before" w:after="120"/>$more</w:pPr><w:rPr>${if (bold) "<w:b/>" else ""}<w:sz w:val="$size"/></w:rPr></w:style>"""
        put("word/styles.xml", """$XML<w:styles $W><w:docDefaults><w:rPrDefault><w:rPr><w:rFonts w:ascii="Arial" w:hAnsi="Arial" w:cs="Arial"/><w:sz w:val="24"/></w:rPr></w:rPrDefault><w:pPrDefault><w:pPr><w:spacing w:after="120" w:line="300" w:lineRule="auto"/></w:pPr></w:pPrDefault></w:docDefaults><w:style w:type="paragraph" w:default="1" w:styleId="Normal"><w:name w:val="Normal"/><w:qFormat/></w:style>${style("Title", "Title", 44, true, 0)}${style("Heading1", "heading 1", 32, true, 280)}${style("Heading2", "heading 2", 27, true, 200)}<w:style w:type="paragraph" w:styleId="Quote"><w:name w:val="Quote"/><w:basedOn w:val="Normal"/><w:qFormat/><w:pPr><w:ind w:left="2268"/></w:pPr><w:rPr><w:sz w:val="20"/></w:rPr></w:style></w:styles>""")
        fun list(id: Int, kind: String, text: String) = """<w:abstractNum w:abstractNumId="$id"><w:lvl w:ilvl="0"><w:start w:val="1"/><w:numFmt w:val="$kind"/><w:lvlText w:val="$text"/><w:lvlJc w:val="left"/><w:pPr><w:ind w:left="720" w:hanging="360"/></w:pPr></w:lvl></w:abstractNum>"""
        // Cada lista numerada recomeça do 1: para o Word, é uma lista nova.
        val lists = pars.indices.count { starts(it) }
        put("word/numbering.xml", """$XML<w:numbering $W>${list(0, "bullet", "•")}${list(1, "decimal", "%1.")}<w:num w:numId="1"><w:abstractNumId w:val="0"/></w:num>${(0 until lists).joinToString("") { """<w:num w:numId="${it + 2}"><w:abstractNumId w:val="1"/><w:lvlOverride w:ilvl="0"><w:startOverride w:val="1"/></w:lvlOverride></w:num>""" }}</w:numbering>""")
        var number = 1
        val body = pars.withIndex().joinToString("") { (i, p) ->
            if (starts(i)) number++
            val pr = when (p.kind) { Kind.TITLE -> """<w:pStyle w:val="Title"/>"""; Kind.HEAD -> """<w:pStyle w:val="Heading1"/>"""; Kind.SUB -> """<w:pStyle w:val="Heading2"/>"""; Kind.QUOTE -> """<w:pStyle w:val="Quote"/>"""; Kind.BULLET -> """<w:numPr><w:ilvl w:val="0"/><w:numId w:val="1"/></w:numPr>"""; Kind.NUMBER -> """<w:numPr><w:ilvl w:val="0"/><w:numId w:val="$number"/></w:numPr>"""; else -> "" } + when (p.side) { Side.CENTER -> """<w:jc w:val="center"/>"""; Side.RIGHT -> """<w:jc w:val="right"/>"""; Side.EVEN -> """<w:jc w:val="both"/>"""; else -> "" }
            "<w:p>${if (pr.isEmpty()) "" else "<w:pPr>$pr</w:pPr>"}${p.runs().joinToString("") { (t, s) -> "<w:r>${if (s == 0) "" else "<w:rPr>${if (s and BOLD != 0) "<w:b/>" else ""}${if (s and ITALIC != 0) "<w:i/>" else ""}${if (s and UNDER != 0) "<w:u w:val=\"single\"/>" else ""}</w:rPr>"}${t.split('\t').joinToString("<w:tab/>") { """<w:t xml:space="preserve">${esc(it)}</w:t>""" }}</w:r>" }}</w:p>"
        }
        put("word/document.xml", """$XML<w:document $W><w:body>$body<w:sectPr><w:pgSz w:w="11906" w:h="16838"/><w:pgMar w:top="1417" w:right="1134" w:bottom="1134" w:left="1701" w:header="708" w:footer="708" w:gutter="0"/></w:sectPr></w:body></w:document>""")
    }

    private fun starts(i: Int) = pars[i].kind == Kind.NUMBER && (i == 0 || pars[i - 1].kind != Kind.NUMBER)

    companion object {
        const val BOLD = 1
        const val ITALIC = 2
        const val UNDER = 4
        private const val XML = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>"""
        private const val W = """xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main""""
        private val JSON = Json { ignoreUnknownKeys = true; encodeDefaults = false }
        private fun esc(s: String) = buildString { for (c in s) when { c == '&' -> append("&amp;"); c == '<' -> append("&lt;"); c == '>' -> append("&gt;"); c < ' ' -> Unit; else -> append(c) } }

        fun of(json: String): Doc = JSON.decodeFromString(serializer(), json)
        fun text(s: String): Doc = Doc(s.replace("\r\n", "\n").replace('\r', '\n').removePrefix("\uFEFF").split('\n').map { Par(it) })

        /** Junta os trechos vizinhos e iguais. */
        fun tidy(marks: List<Mark>, length: Int): List<Mark> {
            val s = IntArray(length); for (m in marks) for (i in m.from.coerceAtLeast(0) until m.to.coerceAtMost(length)) s[i] = s[i] or m.style
            val out = ArrayList<Mark>(); var i = 0
            while (i < length) { var e = i; while (e < length && s[e] == s[i]) e++; if (s[i] != 0) out += Mark(i, e, s[i]); i = e }
            return out
        }

        /** Lê um arquivo do Word (.docx) ou do LibreOffice (.odt). */
        fun zip(input: InputStream): Doc {
            val parts = HashMap<String, ByteArray>()
            ZipInputStream(input).use { z -> while (true) { val e = z.nextEntry ?: break; if (e.name in setOf("word/document.xml", "word/styles.xml", "word/numbering.xml", "content.xml")) parts[e.name] = z.readBytes().also { check(it.size < 60_000_000) } } }
            parts["word/document.xml"]?.let { d -> val r = Word(names(parts["word/styles.xml"]), bullets(parts["word/numbering.xml"])); parse(d, r); return r.doc() }
            parts["content.xml"]?.let { d -> val r = Odt(); parse(d, r); return r.doc() }
            error("não é um documento")
        }

        private fun parse(xml: ByteArray, h: DefaultHandler) = SAXParserFactory.newInstance().apply { isNamespaceAware = false }.newSAXParser().parse(ByteArrayInputStream(xml), h)

        /** O nome de cada estilo: num Word em português, "Heading1" se chama "Ttulo1", mas o nome de dentro é sempre o mesmo. */
        private fun names(xml: ByteArray?): Map<String, String> {
            val m = HashMap<String, String>(); if (xml == null) return m
            parse(xml, object : Quiet() { var id = ""; override fun startElement(u: String?, l: String?, q: String, a: Attributes) { if (q == "w:style") id = a.getValue("w:styleId").orEmpty(); if (q == "w:name" && id.isNotEmpty()) m[id] = a.getValue("w:val").orEmpty().lowercase() } })
            return m
        }

        /** As listas que usam marcador em vez de número. */
        private fun bullets(xml: ByteArray?): Set<String> {
            val out = HashSet<String>(); if (xml == null) return out
            val kinds = HashMap<String, Boolean>()
            parse(xml, object : Quiet() {
                var abs = ""; var level = ""; var num = ""
                override fun startElement(u: String?, l: String?, q: String, a: Attributes) { when (q) { "w:abstractNum" -> abs = a.getValue("w:abstractNumId").orEmpty(); "w:lvl" -> level = a.getValue("w:ilvl").orEmpty(); "w:numFmt" -> if (level == "0" && abs.isNotEmpty() && abs !in kinds) kinds[abs] = a.getValue("w:val") == "bullet"; "w:num" -> num = a.getValue("w:numId").orEmpty(); "w:abstractNumId" -> if (kinds[a.getValue("w:val")] == true) out += num } }
            })
            return out
        }
    }

    /** Nada de fora do arquivo é lido, mesmo que ele peça. */
    private open class Quiet : DefaultHandler() { override fun resolveEntity(publicId: String?, systemId: String?) = InputSource(StringReader("")) }

    private abstract class Reader : Quiet() {
        val pars = ArrayList<Par>(); val text = StringBuilder(); var marks = ArrayList<Mark>(); var kind = Kind.TEXT; var side = Side.LEFT; var lost = false
        fun add(s: String, style: Int) { if (s.isEmpty()) return; if (style != 0) marks += Mark(text.length, text.length + s.length, style); text.append(s) }
        fun end() { pars += Par(text.toString(), kind, side, tidy(marks, text.length)); text.clear(); marks = ArrayList(); kind = Kind.TEXT; side = Side.LEFT }
        fun doc() = Doc(pars.ifEmpty { listOf(Par("")) }).also { it.lost = lost }
    }

    private class Word(val names: Map<String, String>, val bullets: Set<String>) : Reader() {
        var style = 0; var into = false; var inRun = false; var cell = 0; var skip = 0
        fun on(a: Attributes) = a.getValue("w:val").let { it == null || it !in setOf("0", "false", "none", "off") }
        override fun startElement(u: String?, l: String?, q: String, a: Attributes) {
            if (skip > 0 || q == "mc:Fallback") { skip++; return }
            when (q) {
                "w:p" -> if (cell > 0 && text.isNotEmpty() && !text.endsWith("\t")) add(" ", 0)
                "w:pStyle" -> { val n = names[a.getValue("w:val")] ?: a.getValue("w:val").orEmpty().lowercase(); kind = when { n == "title" -> Kind.TITLE; n.startsWith("heading 1") || n == "heading1" -> Kind.HEAD; n.startsWith("heading") -> Kind.SUB; "quote" in n || "cita" in n -> Kind.QUOTE; "bullet" in n -> Kind.BULLET; "list number" in n -> Kind.NUMBER; else -> kind } }
                "w:numId" -> a.getValue("w:val").orEmpty().let { if (it != "0" && kind !in setOf(Kind.TITLE, Kind.HEAD, Kind.SUB)) kind = if (it in bullets) Kind.BULLET else Kind.NUMBER }
                "w:jc" -> if (!inRun) side = when (a.getValue("w:val")) { "center" -> Side.CENTER; "right", "end" -> Side.RIGHT; "both", "distribute" -> Side.EVEN; else -> Side.LEFT }
                "w:r" -> { inRun = true; style = 0 }
                "w:b" -> if (inRun && on(a)) style = style or BOLD
                "w:i" -> if (inRun && on(a)) style = style or ITALIC
                "w:u" -> if (inRun && on(a)) style = style or UNDER
                "w:t" -> into = true
                "w:tab" -> if (inRun) add("\t", 0)
                "w:br", "w:cr" -> if (inRun && cell == 0) { val k = kind; val s = side; end(); kind = k; side = s } else add(" ", 0)
                "w:tc" -> { cell++; lost = true; if (text.isNotEmpty()) add("\t", 0) }
                "w:drawing", "w:pict", "w:object" -> lost = true
            }
        }
        override fun endElement(u: String?, l: String?, q: String) {
            if (skip > 0) { skip--; return }
            when (q) { "w:t" -> into = false; "w:r" -> { inRun = false; style = 0 }; "w:p" -> if (cell == 0) end(); "w:tc" -> cell--; "w:tr" -> if (cell == 0) end() }
        }
        override fun characters(c: CharArray, s: Int, n: Int) { if (into && skip == 0) add(String(c, s, n), style) }
    }

    private class Odt : Reader() {
        /** Estilos automáticos: o LibreOffice guarda o negrito num estilo com nome sorteado. */
        val looks = HashMap<String, Int>(); val sides = HashMap<String, Side>(); var naming = ""; val stack = ArrayDeque<Int>(); var deep = 0; var list = false; var cell = 0; var note = 0
        override fun startElement(u: String?, l: String?, q: String, a: Attributes) {
            when (q) {
                "style:style" -> naming = a.getValue("style:name").orEmpty()
                "style:text-properties" -> if (naming.isNotEmpty()) looks[naming] = (if (a.getValue("fo:font-weight") == "bold") BOLD else 0) or (if (a.getValue("fo:font-style") == "italic") ITALIC else 0) or (if (a.getValue("style:text-underline-style").let { it != null && it != "none" }) UNDER else 0)
                "style:paragraph-properties" -> when (a.getValue("fo:text-align")) { "center" -> sides[naming] = Side.CENTER; "end", "right" -> sides[naming] = Side.RIGHT; "justify" -> sides[naming] = Side.EVEN }
                "text:list" -> list = true
                "text:note" -> note++
                "text:p", "text:h" -> if (note == 0) { deep++; val s = a.getValue("text:style-name").orEmpty(); stack.addLast(looks[s] ?: 0); if (cell == 0) { side = sides[s] ?: Side.LEFT; kind = if (q == "text:h") { if (a.getValue("text:outline-level") == "1") Kind.HEAD else Kind.SUB } else if (s == "Title") Kind.TITLE else if (list) Kind.BULLET else Kind.TEXT } else if (text.isNotEmpty() && !text.endsWith("\t")) add(" ", 0) }
                "text:span" -> stack.addLast((stack.lastOrNull() ?: 0) or (looks[a.getValue("text:style-name").orEmpty()] ?: 0))
                "text:tab" -> add("\t", 0); "text:s" -> add(" ".repeat(a.getValue("text:c")?.toIntOrNull()?.coerceIn(1, 80) ?: 1), 0); "text:line-break" -> if (cell == 0) { val k = kind; val s = side; end(); kind = k; side = s } else add(" ", 0)
                "table:table-cell" -> { cell++; lost = true; if (text.isNotEmpty()) add("\t", 0) }
                "draw:image" -> lost = true
            }
        }
        override fun endElement(u: String?, l: String?, q: String) {
            when (q) { "style:style" -> naming = ""; "text:list" -> list = false; "text:note" -> note--; "text:p", "text:h" -> if (note == 0) { deep--; stack.removeLastOrNull(); if (cell == 0) end() }; "text:span" -> stack.removeLastOrNull(); "table:table-cell" -> cell--; "table:table-row" -> end() }
        }
        override fun characters(c: CharArray, s: Int, n: Int) { if (deep > 0 && note == 0) add(String(c, s, n), stack.lastOrNull() ?: 0) }
    }
}

/** O parágrafo em pedaços de um estilo só. */
fun Par.runs(): List<Pair<String, Int>> {
    if (text.isEmpty()) return emptyList()
    val out = ArrayList<Pair<String, Int>>(); var at = 0
    for (m in Doc.tidy(marks, text.length)) { if (m.from > at) out += text.substring(at, m.from) to 0; out += text.substring(m.from, m.to) to m.style; at = m.to }
    if (at < text.length) out += text.substring(at) to 0
    return out
}

@Suppress("unused") internal fun Doc.docxBytes(): ByteArray = ByteArrayOutputStream().also { docx(it) }.toByteArray()
