package com.fglauncher.app.desk

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.fglauncher.app.Hub
import com.fglauncher.app.core.t
import com.fglauncher.app.files.Volume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.coroutineContext

/**
 * Pendrives, cartões de memória e HDs ligados à TV, também vários de uma vez num adaptador com várias entradas. O Android
 * avisa quando um entra ou sai, e as janelas acompanham.
 */
class Drives(private val hub: Hub, private val desk: Desk) {
    var list by mutableStateOf<List<Volume>>(emptyList())
        private set
    /** Muda a cada aparelho que entra ou sai, para as pastas à mostra se atualizarem. */
    var turn by mutableIntStateOf(0)
        private set
    /** Um aparelho que a TV vê mas não consegue ler, com o motivo. */
    var strange by mutableStateOf<String?>(null)
        private set
    /** O aparelho que acabou de ser ligado, para o convite de abrir. */
    var fresh by mutableStateOf<Volume?>(null)
    private var watching: BroadcastReceiver? = null

    fun start() {
        if (watching != null) return
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                val path = i.data?.path.orEmpty(); val came = i.action == Intent.ACTION_MEDIA_MOUNTED
                hub.scope.launch {
                    // O aviso chega um pouco antes de a pasta existir.
                    if (came) delay(500)
                    val was = list; read(); turn++
                    left = left.filter { r -> list.none { it.root.path == r } }.toSet()
                    if (i.action == Intent.ACTION_MEDIA_UNMOUNTABLE || i.action == Intent.ACTION_MEDIA_NOFS) { strange = t("A TV não lê o formato deste aparelho. Num computador, formate em exFAT ou FAT32, depois de copiar o que há nele."); hub.toast(strange!!) }
                    else if (came) { strange = null; fresh = list.firstOrNull { it.root.path == path } ?: list.firstOrNull { n -> was.none { it.root == n.root } } }
                    else { if (fresh?.root?.path == path) fresh = null; was.filter { o -> list.none { it.root == o.root } }.forEach { gone(it) } }
                }
            }
        }
        val f = IntentFilter().apply { listOf(Intent.ACTION_MEDIA_MOUNTED, Intent.ACTION_MEDIA_UNMOUNTED, Intent.ACTION_MEDIA_REMOVED, Intent.ACTION_MEDIA_BAD_REMOVAL, Intent.ACTION_MEDIA_EJECT, Intent.ACTION_MEDIA_UNMOUNTABLE, Intent.ACTION_MEDIA_NOFS).forEach(::addAction); addDataScheme("file") }
        hub.app.registerReceiver(r, f); watching = r
        hub.scope.launch { read(); turn++ }
    }

    fun stop() { watching?.let { runCatching { hub.app.unregisterReceiver(it) } }; watching = null; fresh = null }

    suspend fun read() { list = withContext(Dispatchers.IO) { runCatching { hub.files.volumes().filter { it.removable } }.getOrDefault(emptyList()) } }

    /** Onde estavam os que saíram. A pasta ainda existe por uns instantes, e quem a mostra precisa saber que ela morreu. */
    var left by mutableStateOf<Set<String>>(emptySet())
        private set
    fun lost(f: File) = !f.exists() || left.any { f.path == it || f.path.startsWith("$it/") }

    private fun gone(v: Volume) {
        left = left + v.root.path
        val lost = jobs.filter { it.busy && (it.to.path.startsWith(v.root.path) || it.from.any { f -> f.path.startsWith(v.root.path) }) }
        lost.forEach { it.stop(); it.error = t("{0} foi retirado antes de terminar", v.name) }
        hub.toast(if (lost.isEmpty()) t("{0} foi retirado", v.name) else t("{0} saiu no meio de uma cópia. O que faltava não foi copiado.", v.name))
    }

    /**
     * Prepara para retirar. Um aplicativo comum não pode desligar um pendrive no Android; o que dá para garantir é que tudo
     * já foi gravado nele. Com a conexão avançada, a TV o solta de verdade.
     */
    fun eject(v: Volume) {
        if (jobs.any { it.busy && (it.to.path.startsWith(v.root.path) || it.from.any { f -> f.path.startsWith(v.root.path) }) }) { hub.toast(t("Ainda há uma cópia em andamento em {0}", v.name)); return }
        desk.wins.filter { it.app == "files" && it.arg.startsWith(v.root.path) }.forEach { it.arg = "" }
        hub.scope.launch {
            val id = hub.app.getSystemService(StorageManager::class.java).storageVolumes.firstOrNull { it.uuid != null && v.root.path.endsWith(it.uuid!!) }?.uuid
            val done = withContext(Dispatchers.IO) { runCatching { Runtime.getRuntime().exec("sync").waitFor() == 0 }.getOrDefault(false) }
            val loose = if (id != null && hub.tv.access.value.hasShell) hub.tv.sh("sm list-volumes public")?.lines()?.firstOrNull { id in it }?.substringBefore(' ')?.let { hub.tv.sh("sm unmount $it"); delay(900); read(); list.none { l -> l.root == v.root } } == true else false
            if (loose) return@launch
            if (done) hub.toast(t("Tudo o que você copiou já está gravado em {0}. Pode retirar.", v.name))
            else if (!hub.tv.open(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS))) hub.tv.openSettings()
        }
    }

    // ---- Copiar e mover ----

    /** Uma cópia em andamento. */
    class Move(val from: List<File>, val to: File, val move: Boolean) {
        var part by mutableFloatStateOf(0f)
        var name by mutableStateOf("")
        var done by mutableStateOf(false)
        var error by mutableStateOf<String?>(null)
        internal var job: Job? = null
        val busy get() = !done && error == null
        fun stop() { job?.cancel() }
    }

    val jobs = mutableStateListOf<Move>()

    /** O que foi copiado ou recortado, à espera de colar. */
    var clip by mutableStateOf<Pair<List<File>, Boolean>?>(null)

    fun send(files: List<File>, to: File, move: Boolean, after: () -> Unit = {}) {
        val m = Move(files, to, move); jobs.add(0, m); while (jobs.size > 6) jobs.removeAt(jobs.lastIndex)
        m.job = hub.scope.launch {
            try {
                val r = withContext(Dispatchers.IO) { runCatching { run(m) } }
                r.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
                if (r.isSuccess) { m.done = true; hub.toast(if (move) t("Movido para {0}", called(to)) else t("Copiado para {0}", called(to))) } else if (m.error == null) { m.error = r.exceptionOrNull()?.message?.takeIf { it.startsWith("!") }?.drop(1) ?: t("A cópia não terminou. O original está inteiro."); hub.toast(m.error!!) }
            } catch (e: kotlinx.coroutines.CancellationException) { if (m.error == null) m.error = t("Cancelado") } finally { turn++; read(); after() }
        }
    }

    /** O nome que a pessoa vê para uma pasta: o do pendrive, ou o da lista de lugares. */
    private fun called(f: File): String {
        fun pub(d: String) = f == android.os.Environment.getExternalStoragePublicDirectory(d)
        return list.firstOrNull { it.root == f }?.name ?: when { pub("Download") -> t("Downloads"); pub("Documents") -> t("Documentos"); pub("Pictures") -> t("Fotos"); pub("Music") -> t("Músicas"); pub("Movies") -> t("Vídeos"); else -> f.name }
    }

    private suspend fun run(m: Move) {
        val space = StatFs(m.to.path).availableBytes
        val same = { f: File -> m.move && volumeOf(f) == volumeOf(m.to) }
        val whole = m.from.filter { !same(it) }.sumOf { f -> f.walkBottomUp().filter { it.isFile }.sumOf { it.length() } }
        if (whole > space - (4L shl 20)) error("!" + t("Não há espaço: faltam {0}", heft(whole - space + (4L shl 20))))
        val fat = m.from.any { f -> f.walkTopDown().any { it.isFile && it.length() >= 4L shl 30 } }
        var done = 0L; var told = 0L
        for (src in m.from) {
            if (!src.exists()) error("!" + t("{0} não existe mais", src.name))
            if (m.to.canonicalPath == src.canonicalPath || m.to.canonicalPath.startsWith(src.canonicalPath + "/")) error("!" + t("Uma pasta não pode ir para dentro dela mesma"))
            if (m.move && src.parentFile == m.to) continue
            val target = free(m.to, src.name)
            if (m.move && src.renameTo(target)) continue
            try {
                for (f in src.walkTopDown()) {
                    coroutineContext.ensureActive()
                    val out = if (f == src) target else File(target, f.relativeTo(src).path)
                    if (f.isDirectory) { check(out.isDirectory || out.mkdirs()); continue }
                    m.name = f.name
                    f.inputStream().use { i -> java.io.FileOutputStream(out).use { o ->
                        val b = ByteArray(256 * 1024)
                        while (true) { coroutineContext.ensureActive(); val n = i.read(b); if (n < 0) break; o.write(b, 0, n); done += n; if (done - told > 1_500_000) { told = done; m.part = done / whole.coerceAtLeast(1).toFloat() } }
                        // Só conta como copiado depois de estar mesmo no pendrive.
                        o.fd.sync()
                    } }
                    if (out.length() != f.length()) error("!" + if (fat) t("Este aparelho não aceita arquivos de 4 GB ou mais. Isso é um limite do formato FAT32.") else t("A cópia não terminou. O original está inteiro."))
                    out.setLastModified(f.lastModified())
                }
            } catch (e: Throwable) { target.deleteRecursively(); throw e }
            if (m.move) src.deleteRecursively()
        }
        m.part = 1f
    }

    private fun volumeOf(f: File) = list.firstOrNull { f.path.startsWith(it.root.path) }?.root?.path ?: if (f.path.startsWith("/data")) "/data" else "tv"

    companion object {
        /** Um nome livre na pasta: "foto (2).jpg" quando já existe uma "foto.jpg". */
        fun free(folder: File, name: String): File {
            val f = File(folder, name); if (!f.exists()) return f
            val dot = name.lastIndexOf('.').takeIf { it > 0 } ?: name.length
            var i = 2; while (true) { val n = File(folder, name.substring(0, dot) + " ($i)" + name.substring(dot)); if (!n.exists()) return n; i++ }
        }
        val places = listOf(Environment.DIRECTORY_DOWNLOADS to "Downloads", Environment.DIRECTORY_DOCUMENTS to "Documents", Environment.DIRECTORY_PICTURES to "Pictures", Environment.DIRECTORY_MUSIC to "Music", Environment.DIRECTORY_MOVIES to "Movies")
    }
}
