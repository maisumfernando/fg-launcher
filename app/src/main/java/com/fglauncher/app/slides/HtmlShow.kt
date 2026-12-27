package com.fglauncher.app.slides

import android.app.Activity
import android.graphics.Bitmap
import android.view.KeyEvent
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.fglauncher.app.Hub
import com.fglauncher.app.core.t
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayInputStream
import java.io.File
import java.io.SequenceInputStream
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Uma apresentação em HTML. Ela é um programa feito por outra pessoa, e roda isolada: num endereço inventado, que só devolve o próprio
 * arquivo; sem os ajustes, os arquivos e as funções do launcher; e sem internet, a não ser que a pessoa deixe.
 */
class HtmlShow private constructor(hub: Hub, activity: Activity, file: File, name: String, private val head: Head, private val from: Int, @Volatile private var online: Int, night: Boolean) : WebShow(hub, activity, file, name) {
    /** A apresentação quer algo da internet, e ainda não se sabe se pode. */
    var wants by mutableStateOf(false); private set
    var night by mutableStateOf(night); private set
    private val asked = AtomicBoolean(); private val missed = AtomicBoolean()
    private val cards = mutableStateListOf<Pair<String, String>>(); private var known = -1
    private var ok = "ArrowRight"; private var typing = false; private var landed = from <= 0; private var walk: Job? = null
    private val host = "a" + java.lang.Long.toHexString((file.path + file.length()).fold(1125899906842597L) { h, c -> 31 * h + c.code } and Long.MAX_VALUE) + ".apresentacao.invalid"
    private val seen = android.util.LruCache<Int, Bitmap>(80)

    init { start() }
    private fun start() { val v = Vitrine(activity, night, ::answer); if (online == 1) v.web.settings.blockNetworkLoads = false; set(v); v.web.loadUrl("https://$host/") }

    // ---- O que a página pede ----

    /** Onde o ajudante entra no arquivo, e em que alfabeto ele está escrito. */
    internal class Head(val cut: Int, val charset: String, val script: ByteArray)

    private fun answer(r: WebResourceRequest): WebResourceResponse? {
        val u = r.url; if (closed) return Vitrine.nothing(403)
        if (u.host == host && u.scheme == "https") {
            if (u.path.orEmpty().trimStart('/').isEmpty() && r.method == "GET") return page()
            if (!u.path.orEmpty().endsWith("favicon.ico") && missed.compareAndSet(false, true)) hub.toast(t("Esta apresentação pede arquivos que não vieram junto com ela. Uma parte pode faltar."))
            return Vitrine.nothing()
        }
        if (u.scheme == "data" || u.scheme == "blob") return null
        if (u.scheme != "https" || !public(u.host.orEmpty())) return Vitrine.nothing(403)
        if (online == 1) return null
        if (online == 0 && asked.compareAndSet(false, true)) scope.launch { wants = true }
        return Vitrine.nothing(403)
    }

    private fun page(): WebResourceResponse {
        val i = file.inputStream(); val first = ByteArray(head.cut); var n = 0; while (n < first.size) { val k = i.read(first, n, first.size - n); if (k < 0) break; n += k }
        val body = SequenceInputStream(java.util.Collections.enumeration(listOf(ByteArrayInputStream(first, 0, n), ByteArrayInputStream(head.script), i)))
        return Vitrine.reply("text/html", body, charset = head.charset, extra = mapOf(
            // Endereços sem cadeado, conversas de rede direta e formulários ficam de fora em qualquer caso.
            "Content-Security-Policy" to "default-src 'self' data: blob: https: 'unsafe-inline' 'unsafe-eval'; connect-src 'self' data: blob: https:; worker-src blob:; object-src 'none'; form-action 'none'; frame-ancestors 'none'",
            "Referrer-Policy" to "no-referrer", "Permissions-Policy" to "camera=(), microphone=(), geolocation=(), usb=(), bluetooth=(), serial=(), hid=(), midi=()",
        ))
    }

    /** A pessoa respondeu se a apresentação pode buscar partes dela na internet. */
    fun allow(yes: Boolean) { wants = false; online = if (yes) 1 else 2; if (yes) again() }
    private fun again() { val here = at; ready = false; landed = here <= 0; goal = here; start() }
    private var goal = from

    /** Claro ou escuro: primeiro pelo botão da própria página; sem ele, a página é aberta de novo, dizendo que a TV está no outro tema. */
    fun flip(onKept: (Boolean) -> Unit) { val g = glass ?: return; scope.launch { if (g.ask("window.__fgSlides?__fgSlides.theme():false")?.toString() == "true") return@launch nudge(); night = !night; onKept(night); again() } }

    // ---- O que se sabe dela ----

    override val question = "window.__fgSlides?__fgSlides.state():'{}'"
    override fun told(o: JsonObject) {
        if (o.isEmpty()) { if (glass?.shown == true && !ready) ready = true; return }
        val n = (o.int("n") ?: 0).coerceIn(0, 999); val i = o.int("i") ?: -1
        count = n; if (n > 0 && i in 0 until n) at = i; step = o.int("s") ?: 0; playing = o.yes("media"); typing = o.yes("typing"); ok = o.str("ok")
        if (n != known) { known = n; if (n > 0) scope.launch { learn() } }
        if (!ready && glass?.shown == true) ready = true
        // Volta ao slide em que a pessoa parou, assim que a página souber contar.
        if (!landed && n > 0) { landed = true; if (goal in 1 until n && at != goal) go(goal) }
    }
    private suspend fun learn() { val a = glass?.ask("__fgSlides.cards()") as? JsonArray ?: return; fun said(c: JsonElement, k: Int): String { return runCatching { (c as JsonArray)[k].jsonPrimitive.contentOrNull }.getOrNull().orEmpty() }
        val l = a.map { said(it, 0).take(90) to said(it, 1).take(4_000) }; cards.clear(); cards.addAll(l) }
    override fun title(i: Int) = cards.getOrNull(i)?.first.orEmpty()
    override fun notes(i: Int) = cards.getOrNull(i)?.second.orEmpty()

    // ---- Comandos: teclas de verdade, como as de um teclado ----

    private fun type(code: Int) { walk?.cancel(); glass?.type(code); nudge() }
    private fun watchEnd() { val a = at; val s = step; if (count > 0 && a == count - 1) scope.launch { hunting = true; try { delay(900) } finally { hunting = false }; if (at == a && step == s && !closed) ends++ } }
    override fun next() { type(KeyEvent.KEYCODE_DPAD_RIGHT); watchEnd() }
    override fun prev() = type(KeyEvent.KEYCODE_DPAD_LEFT)
    override fun press() { type(if (typing || ok == "Enter") KeyEvent.KEYCODE_ENTER else if (ok == " ") KeyEvent.KEYCODE_SPACE else KeyEvent.KEYCODE_DPAD_RIGHT); watchEnd() }
    override fun escape() { if (glass?.uncover() != true) type(KeyEvent.KEYCODE_ESCAPE) }
    override fun key(e: KeyEvent): Boolean { if (e.action == KeyEvent.ACTION_DOWN) walk?.cancel(); glass?.web?.dispatchKeyEvent(e); nudge(); return true }
    override fun tap(x: Float, y: Float) { glass?.tap(x, y); nudge() }

    override fun go(i: Int) {
        val to = i.coerceIn(0, (count - 1).coerceAtLeast(0)); val g = glass ?: return; walk?.cancel()
        walk = scope.launch {
            if (g.ask("__fgSlides.go($to)")?.toString() == "true") { nudge(); return@launch }
            if (to == 0 || to == count - 1) { g.type(if (to == 0) KeyEvent.KEYCODE_MOVE_HOME else KeyEvent.KEYCODE_MOVE_END); nudge(); delay(700) }
            // Sem um caminho direto, as setas levam até lá, no ritmo em que a página troca de slide.
            var stuck = 0; var turns = 0; hunting = true
            try { while (at != to && stuck < 5 && turns++ < 600) { val a = at; val s = step; g.type(if (to > at) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT); nudge()
                // Um passo dentro do slide muda a página sem trocar de slide; já uma passagem demorada muda a página antes de o slide novo contar.
                var w = 0; var m = 0; while (at == a && w++ < 16) { delay(70); if (step != s && ++m >= 8) break }; if (at == a && step == s) stuck++ else stuck = 0
            } } finally { hunting = false }
        }
    }

    // ---- Miniaturas: só dos slides por onde já se passou, porque visitar um slide pode disparar o que há nele ----

    override suspend fun picture(i: Int, wide: Int): Bitmap? = seen[i]
    fun keep(i: Int, b: Bitmap) { if (i in 0 until maxOf(count, 1)) seen.put(i, if (b.width > 400) Bitmap.createScaledBitmap(b, 384, 384 * b.height / b.width, true) else b) }

    companion object {
        @Volatile private var helper: ByteArray? = null

        suspend fun open(hub: Hub, activity: Activity, file: File, name: String, from: Int, online: Int, night: Boolean): HtmlShow {
            val head = withContext(Dispatchers.IO) {
                val js = helper ?: hub.app.assets.open("slides/ajuda.js").bufferedReader().use { it.readText() }.let { s -> "<script>${plain(s)}</script>".toByteArray(Charsets.US_ASCII) }.also { helper = it }
                val b = ByteArray(64 * 1_024); val n = file.inputStream().use { i -> var k = 0; while (k < b.size) { val r = i.read(b, k, b.size - k); if (r < 0) break; k += r }; k }; read(b, n, js)
            }
            return HtmlShow(hub, activity, file, name, head, from, online, night)
        }

        /** Só letras simples: assim o ajudante cabe em qualquer alfabeto em que a página esteja escrita. */
        internal fun plain(s: String) = buildString(s.length + 400) { for (c in s) if (c.code < 128) append(c) else append("\\u%04x".format(c.code)) }

        internal fun read(b: ByteArray, n: Int, js: ByteArray): Head {
            fun at(i: Int) = if (i < n) b[i].toInt() and 255 else -1
            if (at(0) == 0xFF && at(1) == 0xFE) return Head(0, "utf-16le", ByteArray(0)); if (at(0) == 0xFE && at(1) == 0xFF) return Head(0, "utf-16be", ByteArray(0))
            val s = String(b, 0, n, Charsets.ISO_8859_1); val said = Regex("<meta[^>]{0,200}?charset\\s*=\\s*[\"']?\\s*([\\w-]+)", RegexOption.IGNORE_CASE).find(s)?.groupValues?.get(1)?.lowercase()
            val set = if (at(0) == 0xEF && at(1) == 0xBB) "utf-8" else said ?: if (runCatching { Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(b, 0, (n - 4).coerceAtLeast(0).let { k -> var q = k; while (q > 0 && b[q].toInt() and 0xC0 == 0x80) q--; q })) }.isSuccess) "utf-8" else "windows-1252"
            // Depois do <head>, ou do que vier antes dele. Antes do <!doctype> a página inteira mudaria de regras.
            val clean = Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL).replace(s) { " ".repeat(it.value.length) }; val spot = listOf("<head(\\s[^>]*)?>", "<html(\\s[^>]*)?>", "<!doctype[^>]*>").firstNotNullOfOrNull { Regex(it, RegexOption.IGNORE_CASE).find(clean)?.range?.last?.plus(1) } ?: if (at(0) == 0xEF) 3 else 0
            return Head(spot, set, js)
        }

        /** Um endereço da internet de verdade, e não um aparelho da casa: a apresentação não conversa com o roteador nem com as câmeras. */
        internal fun public(host: String): Boolean { val h = host.lowercase().trimEnd('.'); return '.' in h && ':' !in h && '[' !in h && !Regex("[0-9.]+|0x[0-9a-f.]+").matches(h) && LOCAL.none { h.endsWith(it) } }
        private val LOCAL = listOf(".local", ".lan", ".home", ".internal", ".localhost", ".invalid", ".test", ".arpa", ".intranet", ".corp", ".box", ".nip.io", ".sslip.io", ".localtest.me")
    }
}
