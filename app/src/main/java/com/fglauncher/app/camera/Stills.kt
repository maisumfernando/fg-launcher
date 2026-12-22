package com.fglauncher.app.camera

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File

/**
 * A última imagem vista de cada câmera, para a miniatura nunca ficar vazia. Mora na área reservada do launcher, e não entre
 * os arquivos provisórios, que o Android apaga quando falta espaço. Sai da TV junto com a câmera.
 */
object Stills {
    private fun folder(c: Context) = File(c.filesDir, "cameras").apply { mkdirs() }
    private fun safe(id: String) = id.filter { it.isLetterOrDigit() || it == '-' || it == '_' }.ifEmpty { "x" }

    private fun file(c: Context, id: String): File {
        val f = File(folder(c), safe(id) + ".jpg")
        // Até a versão 1.3, ela ficava entre os provisórios.
        val old = File(c.cacheDir, "camera-${safe(id)}.jpg")
        if (old.exists()) runCatching { if (!f.exists()) { old.copyTo(f); f.setLastModified(old.lastModified()) }; old.delete() }
        return f
    }

    /** A imagem e a hora dela. */
    fun read(c: Context, id: String): Pair<Bitmap, Long>? { val f = file(c, id); return BitmapFactory.decodeFile(f.path)?.let { it to f.lastModified() } }

    @Synchronized
    fun keep(c: Context, id: String, b: Bitmap) {
        runCatching {
            val f = file(c, id); val temp = File(f.path + ".novo")
            temp.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 82, it) }
            check(temp.renameTo(f))
        }
    }

    /** Apaga as imagens das câmeras que não existem mais. */
    @Synchronized
    fun sweep(c: Context, alive: Collection<String>) {
        val names = alive.map { safe(it) + ".jpg" }.toSet()
        folder(c).listFiles().orEmpty().filter { it.name !in names }.forEach { it.delete() }
    }
}
