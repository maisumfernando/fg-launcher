package com.fglauncher.app.slides.office

import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler
import java.io.File
import java.io.InputStream
import java.util.zip.ZipFile
import javax.xml.parsers.SAXParserFactory

/** Um pedaço de XML já lido. O nome vem sem o prefixo, que cada programa escolhe como quer; os atributos ficam com ele. */
class Node(val name: String, val attrs: Map<String, String>) {
    val kids = ArrayList<Node>()
    var text = ""
    /** O texto e os filhos na ordem em que aparecem: só o LibreOffice mistura os dois. */
    var flow: ArrayList<Any>? = null

    /** Quem lê um arquivo de outra pessoa não confia nele: o que não for número vale como ausente. */
    operator fun get(k: String): String? = attrs[k]
    fun int(k: String): Int? = attrs[k]?.trim()?.let { it.toIntOrNull() ?: it.toDoubleOrNull()?.toInt() }
    fun num(k: String): Double? = attrs[k]?.trim()?.toDoubleOrNull()?.takeIf { it.isFinite() }
    fun flag(k: String): Boolean? = attrs[k]?.let { it == "1" || it == "true" || it == "on" }
    fun kid(n: String): Node? = kids.firstOrNull { it.name == n }
    /** O caminho de um filho dentro do outro: `at("spPr", "xfrm", "off")`. */
    fun at(vararg path: String): Node? { var n: Node? = this; for (p in path) n = n?.kid(p); return n }
    fun all(n: String): List<Node> = kids.filter { it.name == n }
    fun deep(n: String): Node? { for (k in kids) { if (k.name == n) return k; k.deep(n)?.let { return it } }; return null }
    fun every(n: String, out: ArrayList<Node> = ArrayList()): List<Node> { for (k in kids) { if (k.name == n) out += k; k.every(n, out) }; return out }
    /** Um atributo de relação, como `r:embed`: o prefixo quase sempre é "r", mas não é obrigatório. */
    fun rel(k: String): String? = attrs["r:$k"] ?: attrs.entries.firstOrNull { it.key.endsWith(":$k") }?.value

    companion object {
        private const val DEEP = 200; private const val MANY = 600_000; private const val LONG = 64L shl 20

        /** @param mixed guarda também a ordem entre textos e elementos. */
        fun read(input: InputStream, mixed: Boolean = false): Node {
            val root = Node("", emptyMap()); val path = ArrayList<Node>().apply { add(root) }; var count = 0; var letters = 0L
            val word = StringBuilder()
            fun flush() { if (word.isEmpty()) return; val n = path.last(); val s = word.toString(); word.setLength(0); if (mixed) (n.flow ?: ArrayList<Any>().also { n.flow = it }) += s else if (n.kids.isEmpty()) n.text += s }
            // Nenhum .pptx ou .odp define palavras próprias no começo do XML. Quem faz isso quer que uma linha vire um texto sem fim.
            val safe = input.buffered(64 * 1_024); safe.mark(16 * 1_024); val head = ByteArray(8 * 1_024); val n = safe.read(head); safe.reset(); check(n < 0 || !String(head, 0, n, Charsets.ISO_8859_1).replace("\u0000", "").contains("<!DOCTYPE", true)) { "documento com definições próprias" }
            val f = SAXParserFactory.newInstance().apply { isNamespaceAware = false }
            f.newSAXParser().parse(InputSource(safe), object : DefaultHandler() {
                override fun startElement(u: String?, l: String?, q: String, a: Attributes) {
                    flush(); check(path.size < DEEP && ++count < MANY) { "fundo demais" }
                    val m: Map<String, String> = if (a.length == 0) emptyMap() else HashMap<String, String>(a.length * 2).also { for (i in 0 until a.length) it[a.getQName(i)] = a.getValue(i) }
                    val n = Node(q.substringAfter(':'), m); val up = path.last(); up.kids += n; if (mixed) (up.flow ?: ArrayList<Any>().also { up.flow = it }) += n; path += n
                }
                override fun endElement(u: String?, l: String?, q: String) { flush(); path.removeAt(path.lastIndex) }
                override fun characters(c: CharArray, s: Int, n: Int) { letters += n; check(letters < LONG) { "texto demais" }; word.append(c, s, n) }
                // Nada fora do arquivo é lido, nem quando ele pede.
                override fun resolveEntity(p: String?, s: String?) = InputSource(java.io.StringReader(""))
            })
            return root.kids.firstOrNull() ?: root
        }
    }
}

/** O pacote de um .pptx ou .odp: um zip com XML e imagens dentro. */
class Pack(file: File) : AutoCloseable {
    private val zip = ZipFile(file)
    private val names: Map<String, String> = zip.entries().asSequence().filter { !it.isDirectory }.take(20_000).associate { it.name.trimStart('/').lowercase() to it.name }
    fun has(path: String) = path.lowercase() in names
    fun size(path: String): Long = names[path.lowercase()]?.let { zip.getEntry(it)?.size } ?: -1
    fun open(path: String): InputStream? = names[path.lowercase()]?.let { zip.getEntry(it) }?.let(zip::getInputStream)
    fun list(prefix: String): List<String> = names.entries.filter { it.key.startsWith(prefix.lowercase()) }.map { it.value.trimStart('/') }

    /** Um texto que se abre muito maior do que o zip pode ser uma armadilha para esgotar a memória. */
    fun xml(path: String, mixed: Boolean = false): Node? { if (size(path) > MOST) return null; return open(path)?.use { i -> runCatching { Node.read(i.buffered(64 * 1024), mixed) }.getOrNull() } }

    class Rel(val type: String, val target: String, val outside: Boolean)
    private val rels = HashMap<String, Map<String, Rel>>()
    /** Para onde apontam os códigos "rId" de uma parte do pacote. */
    fun rels(part: String): Map<String, Rel> = rels.getOrPut(part) {
        val folder = part.substringBeforeLast('/', "")
        xml("$folder/_rels/${part.substringAfterLast('/')}.rels".trimStart('/'))?.all("Relationship").orEmpty().associate { r ->
            val out = r["TargetMode"] == "External"; val t = r["Target"].orEmpty()
            r["Id"].orEmpty() to Rel(r["Type"].orEmpty().substringAfterLast('/'), if (out) t else join(folder, t), out)
        }
    }
    fun ofType(part: String, type: String): String? = rels(part).values.firstOrNull { it.type == type && !it.outside }?.target

    override fun close() = zip.close()

    companion object {
        const val MOST = 48L shl 20
        fun join(folder: String, target: String): String {
            if (target.startsWith("/")) return target.trimStart('/')
            val out = ArrayList(folder.split('/').filter { it.isNotEmpty() })
            for (p in target.split('/')) when (p) { "", "." -> Unit; ".." -> if (out.isNotEmpty()) out.removeAt(out.lastIndex); else -> out += p }
            return out.joinToString("/")
        }
    }
}
