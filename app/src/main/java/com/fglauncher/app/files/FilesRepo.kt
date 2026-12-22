package com.fglauncher.app.files

import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import com.fglauncher.app.core.k
import com.fglauncher.app.core.t
import com.fglauncher.app.ui.kit.Glyph
import com.fglauncher.app.ui.kit.Ic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Quantas coisas há numa pasta. */
fun howMany(n: Int): String = if (n == 1) t("1 item") else t("{0} itens", n)

enum class FileKind(val glyph: Glyph) { FOLDER(Ic.folder), PHOTO(Ic.image), VIDEO(Ic.film), MUSIC(Ic.music), APP(Ic.box), LIST(Ic.list), TEXT(Ic.newspaper), OTHER(Ic.copy) }

data class Volume(val name: String, val root: File, val removable: Boolean, val free: Long, val total: Long)

data class Entry(val file: File, val kind: FileKind, val size: Long, val modified: Long, val count: Int = 0) { val name: String get() = file.name }

enum class SortBy(val label: String) { NAME(k("Nome")), DATE(k("Data")), SIZE(k("Tamanho")), KIND(k("Tipo")) }

class FilesRepo(private val app: Context) {
    val allowed: Boolean get() = if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager() else app.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) == android.content.pm.PackageManager.PERMISSION_GRANTED

    fun volumes(): List<Volume> {
        val manager = app.getSystemService(StorageManager::class.java)
        val found = manager.storageVolumes.mapNotNull { v ->
            val root = if (Build.VERSION.SDK_INT >= 30) v.directory else if (v.isPrimary) Environment.getExternalStorageDirectory() else v.uuid?.let { File("/storage/$it") }
            root?.takeIf { it.exists() }?.let { Volume(if (v.isPrimary) t("Memória da TV") else v.getDescription(app) ?: t("Pendrive"), it, v.isRemovable, 0, 0) }
        }
        return found.map { v -> runCatching { StatFs(v.root.path).let { s -> v.copy(free = s.availableBytes, total = s.totalBytes) } }.getOrDefault(v) }
    }

    suspend fun list(folder: File, sort: SortBy, hidden: Boolean = false): List<Entry> = withContext(Dispatchers.IO) {
        folder.listFiles().orEmpty().filter { hidden || !it.name.startsWith(".") }.map(::entry).sortedWith(
            compareBy<Entry> { it.kind != FileKind.FOLDER }.then(when (sort) {
                SortBy.NAME -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }
                SortBy.DATE -> compareByDescending { it.modified }
                SortBy.SIZE -> compareByDescending { it.size }
                SortBy.KIND -> compareBy<Entry> { it.kind }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
            }),
        )
    }

    fun entry(f: File) = if (f.isDirectory) Entry(f, FileKind.FOLDER, 0, f.lastModified(), f.list()?.size ?: 0) else Entry(f, kindOf(f), f.length(), f.lastModified())

    /** Todas as mídias de um tipo num volume, para as telas de fotos, músicas e vídeos do pendrive. */
    suspend fun collect(root: File, kind: FileKind, limit: Int = 3_000): List<File> = withContext(Dispatchers.IO) {
        root.walkTopDown().maxDepth(8).onEnter { !it.name.startsWith(".") && it.name != "Android" }.filter { it.isFile && kindOf(it) == kind }.take(limit).toList()
    }

    suspend fun makeFolder(parent: File, name: String): Boolean = withContext(Dispatchers.IO) { File(parent, clean(name)).mkdirs() }
    suspend fun rename(f: File, name: String): Boolean = withContext(Dispatchers.IO) { val to = File(f.parentFile, clean(name)); !to.exists() && f.renameTo(to) }
    suspend fun delete(files: Collection<File>): Boolean = withContext(Dispatchers.IO) { files.all { it.deleteRecursively() } }

    suspend fun transfer(files: Collection<File>, to: File, move: Boolean, onProgress: (Float) -> Unit): Boolean = withContext(Dispatchers.IO) {
        val total = files.sumOf { f -> f.walkBottomUp().filter { it.isFile }.sumOf { it.length() } }.coerceAtLeast(1)
        var done = 0L
        files.all { source ->
            if (to.canonicalPath.startsWith(source.canonicalPath + "/") || to == source) return@all false
            val target = free(File(to, source.name))
            if (move && source.renameTo(target)) return@all true
            runCatching {
                source.walkTopDown().forEach { f ->
                    val out = if (f == source) target else File(target, f.relativeTo(source).path)
                    if (f.isDirectory) out.mkdirs() else {
                        out.parentFile?.mkdirs()
                        f.inputStream().use { i -> out.outputStream().use { o -> val b = ByteArray(256 * 1024); while (true) { val n = i.read(b); if (n < 0) break; o.write(b, 0, n); done += n; onProgress(done.toFloat() / total) } } }
                        out.setLastModified(f.lastModified())
                    }
                }
                if (move) source.deleteRecursively()
            }.isSuccess
        }
    }

    private fun free(f: File): File {
        if (!f.exists()) return f
        val ext = f.extension.let { if (it.isEmpty() || f.isDirectory) "" else ".$it" }
        return generateSequence(2) { it + 1 }.map { File(f.parentFile, f.name.removeSuffix(ext) + " ($it)$ext") }.first { !it.exists() }
    }

    private fun clean(n: String) = n.trim().replace(Regex("""[/\\:*?"<>|\u0000]"""), "").ifBlank { "pasta" }

    fun uri(f: File): android.net.Uri = FileProvider.getUriForFile(app, "${app.packageName}.arquivos", f)
    private fun mime(f: File) = MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension.lowercase()) ?: "*/*"

    fun openWith(f: File): Boolean = runCatching { app.startActivity(Intent.createChooser(Intent(Intent.ACTION_VIEW).setDataAndType(uri(f), mime(f)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)) }.isSuccess
    fun share(files: List<File>): Boolean = runCatching {
        val uris = ArrayList(files.filter { it.isFile }.map(::uri))
        app.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND_MULTIPLE).setType(if (files.size == 1) mime(files.first()) else "*/*").putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION))
    }.isSuccess

    /** O instalador do Android abre e pede a confirmação da pessoa. */
    fun install(apk: File): Boolean = runCatching {
        app.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri(apk), "application/vnd.android.package-archive").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION))
    }.isSuccess

    data class Tag(val title: String, val artist: String, val album: String, val art: ByteArray?, val length: Long)

    suspend fun tag(f: File): Tag = withContext(Dispatchers.IO) {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(f.path)
            fun m(k: Int) = r.extractMetadata(k)?.trim().orEmpty()
            Tag(m(MediaMetadataRetriever.METADATA_KEY_TITLE).ifBlank { f.nameWithoutExtension }, m(MediaMetadataRetriever.METADATA_KEY_ARTIST), m(MediaMetadataRetriever.METADATA_KEY_ALBUM), r.embeddedPicture, m(MediaMetadataRetriever.METADATA_KEY_DURATION).toLongOrNull() ?: 0)
        } catch (_: Exception) {
            Tag(f.nameWithoutExtension, "", "", null, 0)
        } finally {
            runCatching { r.release() }
        }
    }

    companion object {
        private val PHOTO = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif")
        private val VIDEO = setOf("mp4", "mkv", "avi", "mov", "webm", "m4v", "ts", "m2ts", "mpg", "mpeg", "3gp", "wmv", "flv")
        private val MUSIC = setOf("mp3", "flac", "m4a", "aac", "ogg", "opus", "wav", "wma")
        private val TEXT = setOf("txt", "md", "log", "json", "xml", "csv", "srt", "ini", "conf")

        fun kindOf(f: File): FileKind = when (f.extension.lowercase()) {
            in PHOTO -> FileKind.PHOTO; in VIDEO -> FileKind.VIDEO; in MUSIC -> FileKind.MUSIC; "apk" -> FileKind.APP; "m3u", "m3u8" -> FileKind.LIST; in TEXT -> FileKind.TEXT; else -> FileKind.OTHER
        }

        fun size(b: Long): String = when { b >= 1L shl 30 -> com.fglauncher.app.core.tenth(b / 1073741824.0) + " GB"; b >= 1L shl 20 -> "%.0f MB".format(b / 1048576.0); b >= 1024 -> "%.0f KB".format(b / 1024.0); else -> "$b B" }
        fun clock(ms: Long): String { val s = ms / 1000; return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60) }
    }
}
