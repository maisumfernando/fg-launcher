package com.fglauncher.app.slides

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.fglauncher.app.Hub
import com.fglauncher.app.core.I18n
import com.fglauncher.app.core.t
import com.fglauncher.app.slides.office.Deck
import com.fglauncher.app.slides.office.Eot
import com.fglauncher.app.slides.office.Forms
import com.fglauncher.app.slides.office.Html
import com.fglauncher.app.slides.office.Odp
import com.fglauncher.app.slides.office.Pptx
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import java.io.File
import java.io.FilterInputStream
import java.io.InputStream
import java.util.Locale

/** Uma apresentação do PowerPoint ou do LibreOffice. O launcher lê o arquivo e a página de dentro dele só desenha os slides. */
class OfficeShow private constructor(hub: Hub, activity: Activity, file: File, name: String, private val deck: Deck, private val from: Int) : WebShow(hub, activity, file, name) {
    private val warned = java.util.concurrent.atomic.AtomicBoolean(); private val notes = HashMap<Int, String>(); private val titles = HashMap<Int, String>()
    internal val light = hub.app.getSystemService(android.app.ActivityManager::class.java).let { m -> android.app.ActivityManager.MemoryInfo().also(m::getMemoryInfo).totalMem < 1_600L shl 20 }

    init {
        count = deck.count; at = from.coerceIn(0, deck.count - 1)
        val v = Vitrine(activity, true, ::answer); v.onReady = { v.web.evaluateJavascript("P.open($at)", null) }; set(v); v.web.loadUrl(HOME)
        // Os títulos vêm aos poucos, com a apresentação já na tela.
        scope.launch { delay(1_200); for (i in 0 until count) { val s = withContext(Dispatchers.IO) { if (closed) "" else runCatching { deck.title(i) }.getOrDefault("") }; titles[i] = s; if (i % 12 == 11) delay(30) } }
    }

    override val question = "P.state()"
    override fun told(o: JsonObject) { val i = o.int("i") ?: -1; if (i in 0 until count) { if (!ready) ready = true; at = i }; step = o.int("step") ?: 0; playing = o.yes("media") }

    private fun tell(js: String) { val g = glass ?: return; scope.launch { val r = g.ask(js); if (r?.toString() == "\"end\"" || r?.toString() == "end") ends++; nudge() } }
    override fun next() = tell("P.next()")
    override fun prev() = tell("P.prev()")
    override fun go(i: Int) = tell("P.go(${i.coerceIn(0, count - 1)})")
    override fun playPause(): Boolean { if (!playing) return false; tell("P.stop()"); return true }
    override fun title(i: Int) = titles[i].orEmpty()
    override fun notes(i: Int) = notes[i].orEmpty()

    // ---- O que a página pede ----

    private fun answer(r: WebResourceRequest): WebResourceResponse? {
        val u = r.url; if (u.scheme != "https" || u.host != HOST || closed) return Vitrine.nothing(403)
        val path = u.path.orEmpty().trimStart('/')
        return runCatching {
            when {
                // A página das miniaturas é pequena: na largura de um projetor, o Android não a encolheria até o fim, e o slide sairia do quadro.
                path.isEmpty() -> Vitrine.reply("text/html", if (u.query == "mini") asset("palco.html").use { it.bufferedReader().readText() }.replace("width=1920", "width=960").byteInputStream() else asset("palco.html"), charset = "utf-8", extra = mapOf("Content-Security-Policy" to "default-src 'self' data:; style-src 'self' 'unsafe-inline'; script-src 'self'; frame-src 'none'; object-src 'none'"))
                path == "palco.css" || path == "palco.js" -> Vitrine.reply(Vitrine.type(path), asset(path), charset = "utf-8")
                path.startsWith("f/") -> Vitrine.reply("font/woff2", asset(path.removePrefix("f/").substringAfterLast('/')), extra = KEEP)
                path == "d" -> json("{\"w\":${deck.wide},\"h\":${deck.high},\"n\":${deck.count},\"fonts\":[${deck.fonts.take(24).joinToString(",") { "[${Html.q(it.name)},${Html.q("m/" + it.path.split('/').joinToString("/") { p -> java.net.URLEncoder.encode(p, "UTF-8").replace("+", "%20") })},${if (it.bold) 1 else 0},${if (it.italic) 1 else 0}]" }}]}")
                path.startsWith("s/") -> { val i = path.drop(2).toInt(); val s = Html(deck, i).json(); val n = deck.slide(i).notes; if (n.isNotEmpty()) scope.launch { notes[i] = n }; if (deck.lost && warned.compareAndSet(false, true)) hub.toast(t("Uma figura desta apresentação é de um tipo que a TV não mostra. Salva em PDF, ela aparece.")); json(s) }
                path.startsWith("m/") -> media(path.drop(2), r)
                else -> Vitrine.nothing()
            }
        }.getOrElse { Vitrine.nothing(500) }
    }
    private fun asset(n: String): InputStream = hub.app.assets.open("slides/$n")
    private fun json(s: String) = Vitrine.reply("application/json", s.byteInputStream(), charset = "utf-8")

    private fun media(path: String, r: WebResourceRequest): WebResourceResponse {
        val type = Vitrine.type(path); val size = deck.size(path)
        if (path.endsWith(".fntdata", true)) return deck.file(path)?.use { Eot.open(it.readBytes()) }?.let { Vitrine.reply(type, it.inputStream(), extra = KEEP) } ?: Vitrine.nothing()
        val i = deck.file(path) ?: return Vitrine.nothing(); if (size <= 0 || !type.startsWith("video") && !type.startsWith("audio")) return Vitrine.reply(type, i, extra = KEEP)
        // Um vídeo é pedido aos pedaços, para poder voltar ao começo sem ser lido de novo inteiro.
        val want = Regex("bytes=(\\d+)-(\\d*)").find(r.requestHeaders.entries.firstOrNull { it.key.equals("Range", true) }?.value.orEmpty()) ?: return Vitrine.reply(type, i, extra = mapOf("Accept-Ranges" to "bytes", "Content-Length" to "$size"))
        val a = want.groupValues[1].toLong(); val z = (want.groupValues[2].toLongOrNull() ?: (size - 1)).coerceAtMost(size - 1); if (a > z) { i.close(); return Vitrine.nothing(416) }
        var skip = a; while (skip > 0) { val k = i.skip(skip); if (k <= 0) break; skip -= k }
        return Vitrine.reply(type, Some(i, z - a + 1), 206, extra = mapOf("Accept-Ranges" to "bytes", "Content-Range" to "bytes $a-$z/$size", "Content-Length" to "${z - a + 1}"))
    }
    private class Some(i: InputStream, private var left: Long) : FilterInputStream(i) {
        override fun read(): Int = if (left <= 0) -1 else super.read().also { if (it >= 0) left-- }
        override fun read(b: ByteArray, off: Int, len: Int): Int { if (left <= 0) return -1; val n = super.read(b, off, minOf(len.toLong(), left).toInt()); if (n > 0) left -= n; return n }
    }

    // ---- Miniaturas: uma segunda página, pequena e escondida atrás do slide, desenha os que ninguém está vendo ----

    private var small by mutableStateOf<Vitrine?>(null); private val turn = Mutex(); private val kept = android.util.LruCache<Int, Bitmap>(60); private var bad = 0; private var rest: Job? = null

    override suspend fun picture(i: Int, wide: Int): Bitmap? = kept[i] ?: if (light || bad > 2 || i !in 0 until count) null else turn.withLock {
        kept[i]?.let { return it }; if (closed) return null; rest?.cancel()
        try {
            val v = small ?: Vitrine(activity, true, ::answer).also { n -> val up = CompletableDeferred<Unit>(); n.onReady = { up.complete(Unit) }; n.web.settings.offscreenPreRaster = true; small = n; delay(60); n.web.loadUrl("$HOME?mini#parado"); withTimeoutOrNull(6_000) { up.await() }; n.ask("P.open(0)"); delay(120) }
            v.ask("P.shot($i)"); val end = SystemClock.uptimeMillis() + 5_000; while (v.ask("P.shot()")?.toString() != "$i") { if (SystemClock.uptimeMillis() > end || v.gone) { bad++; return null }; delay(40) }
            val seen = CompletableDeferred<Unit>(); v.web.postVisualStateCallback(i.toLong(), object : WebView.VisualStateCallback() { override fun onComplete(id: Long) { seen.complete(Unit) } }); withTimeoutOrNull(900) { seen.await() }; delay(20)
            if (v.web.width < 2) { bad++; return null }
            val b = Bitmap.createBitmap(384, (384 * deck.high / deck.wide).toInt().coerceIn(120, 640), Bitmap.Config.ARGB_8888); val c = Canvas(b); val k = 384f / minOf(v.web.width.toFloat(), (v.web.height * deck.wide / deck.high).toFloat())
            c.translate(192f - v.web.width * k / 2, b.height / 2f - v.web.height * k / 2); c.scale(k, k); c.translate(-v.web.scrollX.toFloat(), -v.web.scrollY.toFloat()); v.web.draw(c)
            kept.put(i, b); b
        } catch (e: CancellationException) { throw e } catch (_: Throwable) { bad++; null } finally {
            // Sem ninguém pedindo miniaturas, ela sai da memória.
            if (!closed) rest = scope.launch { delay(30_000); turn.withLock { small?.close(); small = null } }
        }
    }

    @Composable
    override fun Face(modifier: Modifier) = Box(modifier) {
        small?.let { s -> AndroidView({ Easel(it, 1f) }, Modifier.size(384.dp, 216.dp), onRelease = { it.removeAllViews() }) { it.put(s.web) } }
        super.Face(Modifier.matchParentSize())
    }

    override fun close() { super.close(); small?.close(); small = null; kept.evictAll(); Thread { runCatching { Thread.sleep(400); deck.close() } }.start() }

    companion object {
        private const val HOST = "slides.fg.invalid"
        private const val HOME = "https://$HOST/"
        private val KEEP = mapOf("Cache-Control" to "max-age=3600")
        @Volatile private var forms: Forms? = null

        /** Lê o arquivo fora da linha que desenha. Lança quando ele não é uma apresentação que se possa ler. */
        /** Com senha, o PowerPoint tranca o arquivo inteiro, e o LibreOffice, as partes dele. */
        internal fun locked(f: File): Boolean {
            val b = ByteArray(4); f.inputStream().use { it.read(b) }; if (b[0].toInt() and 255 == 0xD0 && b[1].toInt() and 255 == 0xCF) return true
            return java.util.zip.ZipFile(f).use { z -> z.getEntry("META-INF/manifest.xml")?.takeIf { it.size < 4L shl 20 }?.let { e -> "encryption-data" in z.getInputStream(e).use { i -> String(i.readBytes()) } } == true }
        }

        suspend fun open(hub: Hub, activity: Activity, file: File, name: String, from: Int): OfficeShow {
            val deck = withContext(Dispatchers.IO) {
                if (locked(file)) throw SecurityException("com senha")
                Html.locale = Locale.forLanguageTag(I18n.current.tag); val f = forms ?: Forms { hub.app.assets.open("slides/formas.txt").bufferedReader().use { it.readText() } }.also { forms = it }
                val odf = java.util.zip.ZipFile(file).use { it.getEntry("content.xml") != null && it.getEntry("[Content_Types].xml") == null }; if (odf) Odp(file, f) else Pptx(file, f)
            }
            return OfficeShow(hub, activity, file, name, deck, from)
        }
    }
}
