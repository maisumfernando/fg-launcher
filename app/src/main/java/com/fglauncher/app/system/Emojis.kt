package com.fglauncher.app.system

import android.content.ContentProviderClient
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.Typeface
import android.net.Uri
import android.util.Log
import androidx.emoji2.text.EmojiCompat
import androidx.emoji2.text.MetadataRepo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.FileInputStream
import java.nio.channels.FileChannel

/**
 * Os emojis que a TV não conhece, vindos da letra que os serviços do Google guardam. A biblioteca os pediria sozinha, logo na abertura, e de um
 * jeito que amarra o launcher a esses serviços: se eles caem ou se atualizam bem nessa hora, o Android encerra o launcher junto, e a tela original
 * da TV aparece no lugar. Aqui o pedido é o mesmo, mas sem a amarra: se os serviços caírem, só falta um emoji. E ele espera a tela inicial
 * terminar de abrir.
 */
object Emojis {
    private var asked = false

    suspend fun load(context: Context) {
        if (asked) return
        asked = true
        for (wait in longArrayOf(8_000, 60_000, 600_000)) {
            delay(wait)
            val done = withContext(Dispatchers.IO) {
                runCatching {
                    val repo = fetch(context.applicationContext) ?: return@runCatching true
                    EmojiCompat.init(Ready(repo)); true
                }.onFailure { Log.i("FG", "emojis: ${it.javaClass.simpleName}") }.getOrDefault(false)
            }
            if (done) return
        }
    }

    private class Ready(repo: MetadataRepo) : EmojiCompat.Config({ it.onLoaded(repo) })

    /** Nulo quando esta TV não tem de onde tirar os emojis. */
    private fun fetch(app: Context): MetadataRepo? {
        val from = app.packageManager.queryIntentContentProviders(Intent("androidx.content.action.LOAD_EMOJI_FONT"), 0).firstNotNullOfOrNull { r -> r.providerInfo?.takeIf { it.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM != 0 } }?.authority ?: return null
        val client: ContentProviderClient = app.contentResolver.acquireUnstableContentProviderClient(from) ?: return null
        return client.use { c ->
            val root = Uri.Builder().scheme("content").authority(from).build()
            val file = c.query(root, arrayOf("_id", "file_id", "result_code"), "query = ?", arrayOf("emojicompat-emoji-font"), null)?.use { r ->
                if (!r.moveToFirst()) return@use null
                val code = r.getColumnIndex("result_code"); val id = r.getColumnIndex("file_id")
                if (code >= 0 && r.getInt(code) != 0) null
                else if (id >= 0 && !r.isNull(id)) ContentUris.withAppendedId(root.buildUpon().appendPath("file").build(), r.getLong(id)) else ContentUris.withAppendedId(root, r.getLong(r.getColumnIndexOrThrow("_id")))
            } ?: error("sem letra")
            c.openFile(file, "r")?.use { f ->
                FileInputStream(f.fileDescriptor).channel.let { ch -> MetadataRepo.create(Typeface.Builder(f.fileDescriptor).build(), ch.map(FileChannel.MapMode.READ_ONLY, 0, ch.size())) }
            } ?: error("letra vazia")
        }
    }
}
