package com.fglauncher.app.slides

import android.content.Context
import com.fglauncher.app.BuildConfig
import com.fglauncher.app.Hub
import com.fglauncher.app.core.I18n
import com.fglauncher.app.system.Fluid
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.io.OutputStream

/**
 * A apresentação que vem com o launcher, a primeira do leitor: mostra os recursos dele e serve para a pessoa experimentar as teclas, o
 * laser e o celular sem ter arquivo nenhum. É uma página HTML como as outras, que roda no mesmo isolamento e funciona sem internet.
 * Ela sai de tools/amostra, e cada versão nova do launcher ganha a dela: ver docs-dev/apresentacao-de-amostra.md.
 */
object Sample {
    internal const val ASSET = "slides/amostra.html"
    private fun home(c: Context) = File(c.filesDir, "amostra")
    fun file(c: Context) = File(home(c), "FG Launcher ${BuildConfig.VERSION_NAME}.html")
    /** Esta não entra em "Abertas há pouco" nem volta ao slide em que parou: tem lugar fixo na lista e começa sempre do começo. */
    fun mine(path: String, c: Context) = File(path).parentFile == home(c)

    /** Tira a página do APK, no idioma do launcher. É refeita a cada vez: o idioma pode ter mudado, e o launcher, sido atualizado. */
    suspend fun ready(hub: Hub): File? = withContext(Dispatchers.IO) {
        runCatching {
            val f = file(hub.app); f.parentFile!!.mkdirs(); f.parentFile!!.listFiles().orEmpty().filter { it != f }.forEach { it.delete() }
            val temp = File(f.path + ".novo"); hub.app.assets.open(ASSET).use { i -> temp.outputStream().use { o -> dress(i, o, I18n.current.tag, Fluid.weak(hub.app)) } }
            check(temp.renameTo(f)); f
        }.getOrNull()
    }

    /** Escreve no alto da página o idioma e se a TV é fraca. O resto passa como está, sem a página inteira na memória. */
    internal fun dress(i: InputStream, o: OutputStream, tag: String, weak: Boolean) {
        val b = ByteArray(1_024); var n = 0; while (n < b.size) { val r = i.read(b, n, b.size - n); if (r < 0) break; n += r }
        val end = String(b, 0, n, Charsets.ISO_8859_1).indexOf("<head>").coerceAtLeast(0)
        o.write(String(b, 0, end, Charsets.ISO_8859_1).replace("lang=\"auto\"", "lang=\"$tag\"").replace("data-leve=\"auto\"", "data-leve=\"${if (weak) 1 else 0}\"").toByteArray(Charsets.ISO_8859_1)); o.write(b, end, n - end); i.copyTo(o, 64 * 1_024)
    }
}
