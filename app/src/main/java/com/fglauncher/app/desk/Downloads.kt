package com.fglauncher.app.desk

import android.os.Environment
import android.util.Base64
import android.webkit.CookieManager
import android.webkit.URLUtil
import android.webkit.WebView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.fglauncher.app.Hub
import com.fglauncher.app.core.t
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.coroutineContext

/** O que o navegador da mesa baixou, com o andamento de cada arquivo. */
class Downloads(private val hub: Hub, private val desk: Desk) {
    class Load(val name: String) {
        var part by mutableFloatStateOf(-1f)
        var file by mutableStateOf<File?>(null)
        var error by mutableStateOf<String?>(null)
        internal var job: Job? = null
        val busy get() = file == null && error == null
    }

    val list = mutableStateListOf<Load>()

    /** A pasta de downloads da TV ou, sem a licença de arquivos, uma pasta do próprio launcher, que o Arquivos também mostra. */
    fun folder(): File = (if (hub.files.allowed) Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS) else File(hub.app.getExternalFilesDir(null) ?: hub.app.filesDir, "downloads")).apply { mkdirs() }

    private fun free(name: String): File {
        val clean = name.replace(Regex("""[/\\:*?"<>|\u0000-\u001f]"""), "_").trim('.', ' ').ifEmpty { "arquivo" }.take(120)
        val f = folder(); var out = File(f, clean); var i = 2
        while (out.exists()) out = File(f, clean.substringBeforeLast('.') + " ($i)" + clean.substringAfterLast('.', "").let { if (it.isEmpty() || '.' !in clean) "" else ".$it" }).also { i++ }
        return out
    }

    fun web(tab: Tab, view: WebView, url: String, agent: String, where: String?, type: String?, size: Long) {
        val name = runCatching { URLUtil.guessFileName(url, where, type) }.getOrDefault("arquivo")
        if (url.startsWith("blob:") || url.startsWith("data:")) return page(view, url, name)
        val l = Load(name); list.add(0, l)
        hub.toast(t("Baixando {0}", name))
        l.job = hub.scope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    val c = (URL(url).openConnection() as HttpURLConnection).apply { connectTimeout = 15_000; readTimeout = 30_000; setRequestProperty("User-Agent", agent); CookieManager.getInstance().getCookie(url)?.let { setRequestProperty("Cookie", it) }; setRequestProperty("Referer", tab.url) }
                    if (c.responseCode !in 200..299) error("${c.responseCode}")
                    val whole = c.contentLengthLong.takeIf { it > 0 } ?: size
                    if (whole > folder().usableSpace - (80L shl 20)) error(t("A TV está sem espaço para este arquivo"))
                    val to = free(name); val temp = File(to.path + ".parte")
                    try {
                        c.inputStream.use { i -> temp.outputStream().use { o -> pump(i, o, whole, l) } }
                        check(temp.renameTo(to)); to
                    } catch (e: Throwable) { temp.delete(); throw e } finally { c.disconnect() }
                }
            }
            r.onSuccess { l.file = it; hub.toast(t("{0} está pronto, em Downloads", it.name)); show(it) }.onFailure { l.error = if (it is kotlinx.coroutines.CancellationException) t("Cancelado") else t("O download não terminou") }
        }
    }

    private suspend fun pump(i: java.io.InputStream, o: OutputStream, whole: Long, l: Load) {
        val b = ByteArray(64 * 1024); var done = 0L; var told = 0L
        while (true) {
            coroutineContext.ensureActive()
            val n = i.read(b); if (n < 0) break
            o.write(b, 0, n); done += n
            if (done - told > 400_000) { told = done; if (whole > 0) l.part = done / whole.toFloat() }
        }
        if (whole > 0 && done < whole) error("curto")
    }

    /** Um PDF aberto num site chega aqui como download, porque o navegador do Android não o mostra: ele abre no leitor. */
    private fun show(f: File) { if (f.extension.equals("pdf", true) && list.none { it.busy } && com.fglauncher.app.remote.Front.now is DesktopActivity) desk.open("pdf", f.path) }

    fun cancel(l: Load) { l.job?.cancel(); if (l.busy) l.error = t("Cancelado") }

    // ---- Arquivos montados pela própria página ----

    private val open = ConcurrentHashMap<String, Pair<Load, File>>()

    private fun page(view: WebView, url: String, name: String) {
        val id = java.util.UUID.randomUUID().toString()
        val l = Load(name); list.add(0, l)
        val to = free(name); open[id] = l to File(to.path + ".parte")
        val q = org.json.JSONObject.quote(url); val n = org.json.JSONObject.quote(name)
        view.evaluateJavascript("(async function(){try{var a=document.querySelector('a[download][href='+JSON.stringify($q)+']');var n=(a&&a.download)||$n;var r=await fetch($q);var b=await r.blob();var s=393216;for(var i=0;i<b.size||i===0;i+=s){var u=new Uint8Array(await b.slice(i,i+s).arrayBuffer());var t='';for(var j=0;j<u.length;j+=8192)t+=String.fromCharCode.apply(null,u.subarray(j,j+8192));FGGuardar.parte('$id',n,btoa(t),i+s>=b.size)}}catch(e){FGGuardar.parte('$id','','!',true)}})()", null)
    }

    /** Um pedaço chegou. Só vale para um download que a TV acabou de pedir; qualquer outro é ignorado. */
    fun piece(id: String, name: String, data: String, last: Boolean) {
        val (l, temp) = open[id] ?: return
        val ok = data != "!" && temp.length() < (300L shl 20) && runCatching { java.io.FileOutputStream(temp, true).use { it.write(Base64.decode(data, Base64.DEFAULT)) } }.isSuccess
        if (!ok) { open.remove(id); temp.delete(); hub.scope.launch { l.error = t("O download não terminou") }; return }
        if (last) { open.remove(id); val to = free(name.ifBlank { l.name }); val done = temp.renameTo(to); hub.scope.launch { if (done) { l.file = to; hub.toast(t("{0} está pronto, em Downloads", to.name)); show(to) } else l.error = t("O download não terminou") } }
    }
}
