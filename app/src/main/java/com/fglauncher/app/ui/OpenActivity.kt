package com.fglauncher.app.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.fglauncher.app.Hub
import com.fglauncher.app.core.t
import com.fglauncher.app.slides.Decks
import com.fglauncher.app.slides.DeckKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * A porta para o "abrir com" do Android: outro aplicativo, como um gerenciador de arquivos, entrega uma apresentação ou um PDF, e o launcher
 * a abre. Só entram documentos: o arquivo é copiado para uma pasta de passagem, e nada do que é do próprio launcher sai por aqui.
 */
class OpenActivity : ComponentActivity() {
    private val hub by lazy { Hub.get(this) }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val from = when (intent.action) { Intent.ACTION_SEND -> if (android.os.Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) else @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_STREAM); else -> intent.data }
        if (from == null) return finish()
        lifecycleScope.launch {
            val f = try { withContext(Dispatchers.IO) { bring(from) } } catch (e: CancellationException) { throw e } catch (_: Throwable) { null }
            if (f == null) hub.toast(t("Este arquivo não abriu no FG Launcher")) else StageActivity.show(hub, this@OpenActivity, f)
            finish()
        }
    }

    private fun bring(u: Uri): File? {
        if (u.scheme == "file") {
            // Um caminho direto só vale para o que é da pessoa: as pastas do launcher guardam os ajustes e as câmeras dela.
            val f = File(u.path ?: return null).canonicalFile; val mine = listOfNotNull(filesDir.parentFile, cacheDir, dataDir, externalCacheDir).map { it.canonicalPath }
            return f.takeIf { x -> x.isFile && x.canRead() && mine.none { x.path.startsWith("$it/") } && Decks.kindOf(x) != null }
        }
        if (u.scheme != "content" || u.authority.orEmpty().startsWith(packageName)) return null
        var name = ""; var size = -1L
        runCatching { contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c -> if (c.moveToFirst()) { name = c.getString(0).orEmpty(); size = if (c.isNull(1)) -1 else c.getLong(1) } } }
        val folder = File(cacheDir, "abertos").apply { mkdirs() }; folder.listFiles().orEmpty().sortedByDescending { it.lastModified() }.drop(5).forEach { it.delete() }
        val room = minOf(700L shl 20, folder.usableSpace - (150L shl 20)); if (size > room) { hub.toast(t("A TV está sem espaço para este arquivo")); return null }
        name = name.ifEmpty { u.lastPathSegment.orEmpty() }.substringAfterLast('/').replace(Regex("""[^\p{L}\p{N}._ ()-]"""), "_").trim('.', ' ').take(120).ifEmpty { t("Apresentação") }
        val temp = File(folder, "chegando-${System.nanoTime()}"); var done = 0L; var kind: DeckKind? = null
        try {
            contentResolver.openInputStream(u)?.use { i -> temp.outputStream().use { o -> val b = ByteArray(256 * 1_024); while (true) { val n = i.read(b); if (n < 0) break; if (done == 0L && n > 0) kind = Decks.kindOf(b.copyOf(minOf(n, 4_096)), name) ?: Decks.kindOf(name) ?: return null; done += n; if (done > room) return null; o.write(b, 0, n) } } } ?: return null
            if (done == 0L) return null
            if (Decks.kindOf(name) == null) name += when (kind) { DeckKind.PDF -> ".pdf"; DeckKind.HTML -> ".html"; DeckKind.OLD -> ".ppt"; else -> ".pptx" }
            val to = File(folder, name); to.delete(); return if (temp.renameTo(to)) to else null
        } finally { temp.delete() }
    }
}
