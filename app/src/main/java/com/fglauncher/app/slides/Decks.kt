package com.fglauncher.app.slides

import com.fglauncher.app.Hub
import com.fglauncher.app.core.Store
import com.fglauncher.app.core.k
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.File
import java.io.InputStream
import kotlin.math.abs

/** Os tipos de apresentação que o launcher conhece. [OLD] é o PowerPoint de antes de 2007, que ele explica, mas não abre. */
enum class DeckKind(val label: String) { HTML(k("Página HTML")), PDF("PDF"), OFFICE(k("PowerPoint ou LibreOffice")), OLD(k("PowerPoint antigo")) }

/** Uma apresentação que já foi aberta: onde a pessoa parou e o que ela respondeu sobre este arquivo. */
@Serializable
data class DeckNote(
    val path: String, val size: Long = 0, val name: String = "", val at: Int = 0, val count: Int = 0, val time: Long = 0,
    /** Buscar na internet as partes que a apresentação pede: 0 não perguntado, 1 sim, 2 não. */
    val online: Int = 0,
    /** Tema claro (1) ou escuro (2) escolhido para esta; 0 segue o do launcher. */
    val tone: Int = 0,
)

object Decks {
    private val HTML = setOf("html", "htm", "xhtml")
    private val OFFICE = setOf("pptx", "ppsx", "potx", "pptm", "ppsm", "potm", "odp", "otp")
    private val OLD = setOf("ppt", "pps", "pot")

    fun kindOf(f: File): DeckKind? = kindOf(f.name)
    fun kindOf(name: String): DeckKind? = when (name.substringAfterLast('.', "").lowercase()) { in HTML -> DeckKind.HTML; "pdf" -> DeckKind.PDF; in OFFICE -> DeckKind.OFFICE; in OLD -> DeckKind.OLD; else -> null }
    /** Pelo começo do arquivo, quando o nome não diz: o que chega por "abrir com" às vezes vem sem ele. */
    fun kindOf(head: ByteArray, name: String): DeckKind? {
        fun starts(vararg b: Int) = head.size >= b.size && b.indices.all { head[it].toInt() and 255 == b[it] }
        return when {
            starts(0x25, 0x50, 0x44, 0x46) -> DeckKind.PDF; // Um .pptx com senha vem na mesma embalagem do .ppt antigo.
            starts(0xD0, 0xCF, 0x11, 0xE0) -> if (kindOf(name) == DeckKind.OFFICE) DeckKind.OFFICE else DeckKind.OLD
            starts(0x50, 0x4B, 3, 4) -> DeckKind.OFFICE.takeIf { kindOf(name).let { k -> k == null || k == DeckKind.OFFICE } }
            Regex("<(!doctype\\s+html|html|head|body|section|div)", RegexOption.IGNORE_CASE).containsMatchIn(String(head, Charsets.ISO_8859_1).trimStart('\uFEFF', 'ï', '»', '¿', ' ', '\n', '\r', '\t').take(1_500)) -> DeckKind.HTML
            else -> null
        }
    }

    /** Uma folha com a forma de um slide: 16:9, 16:10 ou 4:3. A folha A4 deitada, de contrato e planilha, fica de fora. */
    fun slideLike(ratio: Float) = floatArrayOf(16 / 9f, 16 / 10f, 4 / 3f).any { abs(ratio - it) < it * 0.015f }
    /** Um PDF que nasceu como apresentação: duas folhas ou mais, todas com a mesma forma de slide. */
    fun slideLike(ratios: FloatArray) = ratios.size > 1 && slideLike(ratios[0]) && ratios.all { abs(it - ratios[0]) < 0.02f }

    /** Uma página salva da internet também é HTML. Só entra na lista a que tem cara de apresentação. */
    fun deckLike(f: File): Boolean = runCatching { f.inputStream().use(::deckLike) }.getOrDefault(false)
    fun deckLike(i: InputStream): Boolean {
        val b = ByteArray(64 * 1_024); var tail = ""; var read = 0; var slides = 0; var keys = false; var full = false
        while (read < 6 shl 20) {
            val n = i.read(b); if (n < 0) break; read += n; val s = tail + String(b, 0, n, Charsets.ISO_8859_1)
            slides += SLIDE.findAll(s).take(8).count(); if (!keys) keys = KEYS.containsMatchIn(s); if (!full) full = "requestFullscreen" in s || "Reveal.initialize" in s || "impress(" in s
            if (slides >= 2 && (keys || full) || slides >= 6) return true
            tail = s.takeLast(200)
        }
        return false
    }
    private val SLIDE = Regex("<(section|div|article)\\b[^>]{0,160}?(class|id)=[\"'][^\"'>]{0,80}?\\bslides?\\b|<section\\b", RegexOption.IGNORE_CASE)
    private val KEYS = Regex("ArrowRight|PageDown|keyCode\\s*={2,3}\\s*39")
}

/** O que se sabe das apresentações já abertas, num arquivo pequeno do próprio launcher. Nada disso sai da TV. */
class DeckNotes(private val hub: Hub) {
    @Serializable private data class Book(val list: List<DeckNote> = emptyList())
    private val file = File(hub.app.filesDir, "apresentacoes.json")
    private var all: MutableList<DeckNote>? = null
    private var job: Job? = null
    private fun list() = all ?: (runCatching { Store.json.decodeFromString(Book.serializer(), file.readText()).list }.getOrDefault(emptyList()).toMutableList()).also { all = it }

    fun of(f: File): DeckNote = list().firstOrNull { it.path == f.path && it.size == f.length() } ?: DeckNote(f.path, f.length(), f.nameWithoutExtension)
    suspend fun recent(n: Int = 12): List<DeckNote> { val l = list().sortedByDescending { it.time }; return withContext(Dispatchers.IO) { l.asSequence().filter { File(it.path).let { f -> f.isFile && f.length() == it.size } }.take(n).toList() } }
    fun save(d: DeckNote) { if (Sample.mine(d.path, hub.app)) return; val l = list(); l.removeAll { it.path == d.path }; l.add(0, d); while (l.size > 80) l.removeAt(l.lastIndex); keep() }
    fun forget(d: DeckNote) { if (list().removeAll { it.path == d.path }) keep() }
    private fun keep() {
        job?.cancel(); job = hub.scope.launch { delay(500); val b = Book(list().toList()); withContext(Dispatchers.IO) { runCatching { val temp = File(file.path + ".novo"); temp.writeText(Store.json.encodeToString(Book.serializer(), b)); temp.renameTo(file) } } }
    }
}
