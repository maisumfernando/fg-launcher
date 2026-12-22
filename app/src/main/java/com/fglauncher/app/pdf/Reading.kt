package com.fglauncher.app.pdf

import android.content.Context
import com.fglauncher.app.Hub
import com.fglauncher.app.core.Store
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.File

/** Onde a pessoa parou num documento, e como ela gosta de vê-lo. */
@Serializable
data class Reading(
    val path: String, val size: Long = 0, val page: Int = 0, val count: Int = 0, val part: Float = 0f,
    val zoom: Int = 100, val whole: Boolean = false, val turn: Int = 0, val pair: Boolean = false, val dark: Boolean = false,
    val marks: List<Int> = emptyList(), val time: Long = 0,
    /** O tamanho na tela da TV, lida de longe. */
    val sofa: Int = 100, val sofaWhole: Boolean = false,
    /** A folha que está no alto da janela. [page] é a que se lê, que pode ser a de baixo. */
    val top: Int = -1,
) { val name: String get() = path.substringAfterLast('/') }

/** A memória de leitura, num arquivo pequeno do próprio launcher. Nada dela sai da TV. */
class Readings(private val hub: Hub) {
    @Serializable private data class Book(val list: List<Reading> = emptyList())
    private val file = File(hub.app.filesDir, "leituras.json")
    private var all: MutableList<Reading>? = null
    private var job: Job? = null
    private fun list() = all ?: (runCatching { Store.json.decodeFromString(Book.serializer(), file.readText()).list }.getOrDefault(emptyList()).toMutableList()).also { all = it }

    fun of(f: File): Reading? = list().firstOrNull { it.path == f.path && it.size == f.length() }
    /** Os últimos documentos que ainda estão ao alcance. */
    suspend fun recent(n: Int = 12): List<Reading> { val l = list().sortedByDescending { it.time }; return withContext(Dispatchers.IO) { l.asSequence().filter { File(it.path).let { f -> f.isFile && f.length() == it.size } }.take(n).toList() } }

    fun save(r: Reading) { val l = list(); l.removeAll { it.path == r.path }; l.add(0, r); while (l.size > 120) l.removeAt(l.lastIndex); keep() }
    fun forget(r: Reading) { if (list().removeAll { it.path == r.path }) keep() }
    private fun keep() {
        job?.cancel(); job = hub.scope.launch { delay(700); val b = Book(list().toList()); withContext(Dispatchers.IO) { runCatching { val temp = File(file.path + ".novo"); temp.writeText(Store.json.encodeToString(Book.serializer(), b)); temp.renameTo(file) } } }
    }
}

/**
 * Um documento de pendrive é lido de uma cópia de passagem. O Android fecha na hora qualquer aplicativo que esteja com um
 * arquivo do pendrive aberto quando ele é retirado, e o launcher cairia junto. Com a cópia, a pessoa pode até guardar o
 * pendrive e continuar lendo. A cópia é apagada quando o documento é fechado.
 */
object Passage {
    private val inUse = HashSet<String>()
    private fun folder(c: Context) = File(c.cacheDir, "pdf").apply { mkdirs() }

    /** O arquivo que deve ser aberto. [onPart] acompanha a cópia, de 0 a 1. */
    suspend fun take(hub: Hub, f: File, onPart: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val away = runCatching { hub.files.volumes().any { it.removable && f.path.startsWith(it.root.path + "/") } }.getOrDefault(false)
        sweep(hub.app)
        val home = folder(hub.app); val size = f.length()
        if (!away || size > 700L shl 20 || size > home.usableSpace / 2) return@withContext f
        val to = File(home, "${System.nanoTime()}.pdf")
        try {
            f.inputStream().use { i -> to.outputStream().use { o -> val b = ByteArray(256 * 1_024); var done = 0L; while (true) { kotlin.coroutines.coroutineContext[Job]?.let { if (!it.isActive) throw kotlinx.coroutines.CancellationException() }; val n = i.read(b); if (n < 0) break; o.write(b, 0, n); done += n; onPart(done / size.coerceAtLeast(1).toFloat()) } } }
            synchronized(inUse) { inUse += to.path }; to
        } catch (e: Throwable) { to.delete(); throw e }
    }

    fun drop(f: File, c: Context) { if (f.parentFile != File(c.cacheDir, "pdf")) return; synchronized(inUse) { inUse -= f.path }; f.delete() }
    /** O que sobrou de uma leitura que não terminou direito. */
    private fun sweep(c: Context) { val keep = synchronized(inUse) { inUse.toSet() }; folder(c).listFiles()?.filter { it.path !in keep && System.currentTimeMillis() - it.lastModified() > 60_000 }?.forEach { it.delete() } }
}
