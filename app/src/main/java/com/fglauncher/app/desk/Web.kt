package com.fglauncher.app.desk

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.os.Bundle
import android.os.Message
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.webkit.ScriptHandler
import androidx.webkit.UserAgentMetadata
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.fglauncher.app.Hub
import com.fglauncher.app.core.t
import com.fglauncher.app.remote.Front
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.roundToInt

/** Uma aba. A página só existe de fato enquanto cabe na memória; dormindo, sobra o endereço e o caminho de volta. */
class Tab(start: String) {
    var url by mutableStateOf(start)
    var title by mutableStateOf("")
    var icon by mutableStateOf<Bitmap?>(null)
    /** De 0 a 100; 100 é página pronta. */
    var progress by mutableIntStateOf(100)
    var back by mutableStateOf(false)
    var next by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var web by mutableStateOf<WebView?>(null)
    /** Um vídeo que a página pôs em tela cheia. */
    var custom by mutableStateOf<View?>(null)
    var found by mutableStateOf<Pair<Int, Int>?>(null)
    internal var leaveCustom: WebChromeClient.CustomViewCallback? = null
    internal var state: Bundle? = null
    internal var script: ScriptHandler? = null
    internal var scripted = 0
    internal var menued = false
    internal var used = 0L
    val blank get() = url.isEmpty()
}

/**
 * O motor de internet da TV. Ele é do Android, e não do launcher, e se atualiza pela loja. Nos muito antigos, sites como o
 * WhatsApp se recusam a abrir, e a pessoa precisa saber por quê.
 */
object Engine {
    private const val ENOUGH = 110
    private fun pack(c: Context) = runCatching { WebViewCompat.getCurrentWebViewPackage(c) }.getOrNull()
    /** A última resposta de [old], para o aviso já nascer no lugar. */
    @Volatile var behind = false; private set
    /** Pergunta ao sistema, e ele pode demorar: nunca na linha que desenha. */
    fun old(c: Context): Boolean = (pack(c)?.versionName?.substringBefore('.')?.toIntOrNull()?.let { it < ENOUGH } == true).also { behind = it }
    /** Abre a página dele na loja. Falso quando a TV não tem loja. */
    fun update(hub: Hub): Boolean = pack(hub.app)?.let { hub.tv.open(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=${it.packageName}"))) } == true
}

/** As abas de uma janela do navegador. */
class Tabs(private val hub: Hub, private val desk: Desk, private val win: Win, start: List<String>, first: Int = 0) : AutoCloseable {
    val list = mutableStateListOf<Tab>().apply { addAll(start.map(::Tab)); if (isEmpty()) add(Tab("")) }
    var at by mutableIntStateOf(first.coerceIn(0, list.size - 1))
        private set
    val now: Tab get() = list[at.coerceIn(0, list.size - 1)]
    /** Largura, nas medidas da página, em que os sites são montados. Muda com a janela e com o zoom. */
    private var wide = 0

    fun pick(i: Int) { if (i !in list.indices) return; list.getOrNull(at)?.web?.takeIf { i != at }?.onPause(); at = i; now.web?.onResume(); win.title = now.title.ifEmpty { t("Nova aba") }; desk.save() }

    fun add(url: String = "", front: Boolean = true): Tab { val n = Tab(url); list.add((at + 1).coerceAtMost(list.size), n); if (front) pick(at + 1); return n }

    fun close(i: Int) {
        val gone = list.getOrNull(i) ?: return
        if (list.size == 1) { desk.close(win); return }
        list.removeAt(i); drop(gone)
        at = (if (i < at) at - 1 else at).coerceIn(0, list.size - 1); pick(at)
    }

    /** Abre um endereço ou procura um assunto. */
    fun go(text: String, tab: Tab = now) {
        val u = Links.resolve(text, hub.store.now.desk.finder); if (u.isEmpty()) return
        tab.error = null; tab.url = u; tab.title = hostOf(u); if (tab === now) win.title = tab.title
        val w = tab.web
        if (w != null) w.loadUrl(u) else tab.state = null
        desk.save()
    }

    // ---- Páginas vivas ----

    /** A página da aba, criada agora se ela dormia. Só a aba à mostra pede isto. */
    fun wake(tab: Tab, activity: Activity): WebView {
        tab.used = ++clock
        tab.web?.let { return it }
        room(tab)
        val w = make(tab, activity)
        tab.web = w
        val s = tab.state
        if (s == null || w.restoreState(s) == null) w.loadUrl(tab.url)
        tab.state = null
        return w
    }

    /** Abre lugar na memória: dorme a página que está há mais tempo sem ser vista, de qualquer janela. */
    private fun room(keep: Tab) {
        val all = desk.wins.mapNotNull { it.own as? Tabs }.flatMap { t -> t.list.map { t to it } }.filter { it.second.web != null && it.second !== keep }
        // As que estão à mostra em outra janela só dormem se não houver mais nenhuma.
        val order = all.sortedWith(compareBy({ (t, x) -> t.now === x && !t.win.small }, { it.second.used }))
        order.take((all.size + 1 - desk.limits.pages).coerceAtLeast(0)).forEach { (t, x) -> t.sleep(x) }
    }

    fun sleep(tab: Tab) { val w = tab.web ?: return; val b = Bundle(); if (w.saveState(b) != null) tab.state = b; drop(tab) }
    fun sleep() = list.forEach(::sleep)
    fun pause() = list.forEach { it.web?.onPause() }
    fun resume() { now.web?.onResume() }

    private fun drop(tab: Tab) {
        val w = tab.web ?: return
        tab.leaveCustom?.let { runCatching { it.onCustomViewHidden() } }; tab.leaveCustom = null; tab.custom = null
        tab.web = null; tab.script = null; tab.scripted = 0; tab.menued = false
        (w.parent as? ViewGroup)?.removeView(w)
        w.stopLoading(); w.webChromeClient = null; w.destroy()
    }

    override fun close() { list.forEach(::drop) }

    // ---- A largura da página ----

    /**
     * Uma TV se apresenta aos sites como um celular enorme, e eles respondem com a versão de telefone. Aqui a página é
     * montada na largura da janela, como num computador. Nas TVs com navegador recente isso é dito antes de a página
     * começar; nas outras, assim que ela aparece.
     */
    fun width(css: Int) { if (css == wide || css < 200) return; wide = css; now.web?.let { fit(now, it) } }

    private fun fit(tab: Tab, w: WebView) {
        if (wide == 0) return
        if (tab.scripted != wide && WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) runCatching { tab.script?.remove(); tab.script = WebViewCompat.addDocumentStartJavaScript(w, viewport(wide), setOf("*")); tab.scripted = wide }
        w.evaluateJavascript(viewport(wide), null)
        if (!tab.menued && WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) runCatching { WebViewCompat.addDocumentStartJavaScript(w, MENU, setOf("*")); tab.menued = true }
        w.evaluateJavascript(MENU, null)
    }

    private fun viewport(n: Int) = "(function(){if(window.top!==window)return;var f=function(){var h=document.head||document.documentElement;if(!h)return;var a=document.querySelectorAll('meta[name=viewport]'),m=a[a.length-1];if(!m){m=document.createElement('meta');m.name='viewport';h.appendChild(m)}if(m.content!=='width=$n')m.content='width=$n'};f();document.addEventListener('DOMContentLoaded',f)})()"

    // ---- O motor ----

    @SuppressLint("SetJavaScriptEnabled")
    private fun make(tab: Tab, activity: Activity): WebView {
        val w = WebView(activity)
        w.setBackgroundColor(0xFFFFFFFF.toInt())
        w.settings.apply {
            javaScriptEnabled = true; domStorageEnabled = true; useWideViewPort = true; loadWithOverviewMode = true
            setSupportZoom(true); builtInZoomControls = true; displayZoomControls = false
            setSupportMultipleWindows(true); javaScriptCanOpenWindowsAutomatically = false
            allowFileAccess = false; allowContentAccess = false; setGeolocationEnabled(false)
            mediaPlaybackRequiresUserGesture = true; mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            val chrome = Regex("Chrome/([\\d.]+)").find(userAgentString)?.groupValues?.get(1) ?: "120.0.0.0"
            userAgentString = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$chrome Safari/537.36"
            if (WebViewFeature.isFeatureSupported(WebViewFeature.USER_AGENT_METADATA)) runCatching { WebSettingsCompat.setUserAgentMetadata(this, UserAgentMetadata.Builder(WebSettingsCompat.getUserAgentMetadata(this)).setMobile(false).setPlatform("Linux").setModel("").build()) }
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(w, true)
        w.addJavascriptInterface(Keeper(tab), "FGGuardar")
        w.webViewClient = Client(tab); w.webChromeClient = Chrome(tab)
        w.setFindListener { i, n, _ -> tab.found = i to n }
        w.setDownloadListener { url, agent, where, type, size -> desk.downloads.web(tab, w, url, agent, where, type, size) }
        return w
    }

    private fun refresh(tab: Tab, w: WebView) { tab.back = w.canGoBack(); tab.next = w.canGoForward() }

    private inner class Client(private val tab: Tab) : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, r: WebResourceRequest): Boolean {
            val u = r.url; val kind = u.scheme?.lowercase()
            if (kind == "http" || kind == "https" || kind == "about" || kind == "blob") return false
            // Um site não abre aplicativos da TV por conta própria. Se ele oferece uma página no lugar, vai para ela.
            if (kind == "intent") Regex("S\\.browser_fallback_url=([^;]+)").find(u.toString())?.groupValues?.get(1)?.let { f -> Uri.decode(f).takeIf { it.startsWith("http") }?.let(view::loadUrl) }
            else if (r.isForMainFrame && r.hasGesture()) hub.toast(t("Este endereço é de outro tipo de aplicativo e não abre aqui"))
            return true
        }
        override fun onPageStarted(view: WebView, url: String, icon: Bitmap?) { tab.error = null; if (url != "about:blank") tab.url = url; tab.icon = null; tab.progress = 8; fit(tab, view); refresh(tab, view) }
        override fun onPageCommitVisible(view: WebView, url: String) { fit(tab, view) }
        override fun onPageFinished(view: WebView, url: String) { fit(tab, view); tab.progress = 100; refresh(tab, view); desk.save() }
        override fun doUpdateVisitedHistory(view: WebView, url: String, again: Boolean) { if (url != "about:blank") tab.url = url; refresh(tab, view) }
        override fun onReceivedError(view: WebView, r: WebResourceRequest, e: WebResourceError) { if (r.isForMainFrame) { tab.error = when (e.errorCode) { ERROR_HOST_LOOKUP -> t("Este endereço não existe ou a TV está sem internet."); ERROR_TIMEOUT -> t("O site demorou demais para responder."); ERROR_CONNECT, ERROR_IO -> t("Não foi possível falar com o site."); else -> t("O site não abriu. {0}", e.description) }; tab.progress = 100 } }
        override fun onReceivedSslError(view: WebView, h: SslErrorHandler, e: SslError) { h.cancel(); if (e.url == view.url || e.url == tab.url || view.url == null) tab.error = t("A conexão com este site não é segura, e por isso ele não foi aberto. Confira também a data e a hora da TV.") }
        override fun onRenderProcessGone(view: WebView, d: RenderProcessGoneDetail): Boolean { val s = tab.url; drop(tab); tab.state = null; tab.url = s; tab.error = t("Faltou memória e a página foi fechada. Você pode abrir de novo."); return true }
    }

    private inner class Chrome(private val tab: Tab) : WebChromeClient() {
        override fun onProgressChanged(view: WebView, p: Int) { tab.progress = p; if (p in 20..90) fit(tab, view) }
        override fun onReceivedTitle(view: WebView, title: String?) { tab.title = title.orEmpty().takeIf { it.isNotBlank() && it != "about:blank" } ?: hostOf(tab.url); if (tab === now) win.title = tab.title }
        override fun onReceivedIcon(view: WebView, icon: Bitmap?) { tab.icon = icon }
        override fun onCreateWindow(view: WebView, dialog: Boolean, gesture: Boolean, m: Message): Boolean {
            if (!gesture) return false
            val n = add(front = true); n.url = " "
            val a = Front.now ?: return false
            n.used = ++clock; room(n)
            val w = make(n, a); n.web = w; fit(n, w)
            (m.obj as WebView.WebViewTransport).webView = w; m.sendToTarget()
            return true
        }
        override fun onCloseWindow(view: WebView) { list.indexOf(tab).takeIf { it >= 0 }?.let { close(it) } }
        // Câmera, microfone e lugar: o navegador da mesa não entrega nenhum dos três.
        override fun onPermissionRequest(r: PermissionRequest) { r.deny(); hub.toast(t("O navegador da mesa não usa câmera nem microfone")) }
        override fun onGeolocationPermissionsShowPrompt(origin: String, cb: GeolocationPermissions.Callback) = cb.invoke(origin, false, false)
        override fun onShowFileChooser(view: WebView, cb: ValueCallback<Array<Uri>>, p: FileChooserParams): Boolean {
            desk.choosing?.done?.invoke(emptyList())
            desk.choosing = Choosing(p.mode == FileChooserParams.MODE_OPEN_MULTIPLE, p.acceptTypes.orEmpty().toList()) { files -> cb.onReceiveValue(if (files.isEmpty()) null else files.map(hub.files::uri).toTypedArray()) }
            return true
        }
        override fun onShowCustomView(view: View, cb: CustomViewCallback) { tab.custom = view; tab.leaveCustom = cb; if (desk.cinema !== win) desk.toggleCinema(win) }
        override fun onHideCustomView() { tab.custom = null; tab.leaveCustom = null; if (desk.cinema === win) desk.toggleCinema(win) }
        override fun getDefaultVideoPoster(): Bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
    }

    /** Recebe, em pedaços, um arquivo que a própria página montou, como um texto exportado por um editor. */
    private inner class Keeper(private val tab: Tab) {
        /** O botão direito numa página que não tem um menu dela. O que chega são só palavras para mostrar: quem decide é a pessoa. */
        @JavascriptInterface fun menu(link: String, image: String, text: String, edit: Boolean) = hub.scope.launch {
            val (x, y) = (Front.now as? DesktopActivity)?.spot() ?: return@launch
            if (now !== tab || desk.active !== win) return@launch
            fun web(s: String) = s.takeIf { it.startsWith("http://") || it.startsWith("https://") }.orEmpty().take(4_000)
            val u = Under(web(link), web(image), text.take(100_000), edit)
            desk.brief = Popup(x, y) { close -> WebMenu(hub, desk, this@Tabs, tab, u, close) }
        }.let { }
        @JavascriptInterface fun parte(id: String, name: String, data: String, last: Boolean) = desk.downloads.piece(id, name, data, last)
    }

    companion object {
        private var clock = 0L

        /** Avisa do botão direito por último, e só se a página não o usou: quem tem menu próprio, como o Google Docs, continua com ele. */
        private const val MENU = "(function(){if(window.__fgm)return;window.__fgm=1;window.addEventListener('contextmenu',function(e){if(e.defaultPrevented||!window.FGGuardar)return;var n=e.target;if(n&&n.nodeType!==1)n=n.parentElement;if(!n)return;var a=n.closest('a[href]'),i=n.tagName==='IMG'?(n.currentSrc||n.src||''):'',f=/^(INPUT|TEXTAREA)$/.test(n.tagName)&&!/^(button|submit|checkbox|radio|range|color|file|image|reset)$/.test(n.type||''),d=(f&&!n.readOnly&&!n.disabled)||n.isContentEditable,s='';try{s=f?(n.type==='password'?'':n.value.substring(n.selectionStart,n.selectionEnd)):String(getSelection()||'')}catch(x){}window.__fge=d?n:null;e.preventDefault();FGGuardar.menu(a?a.href:'',i,s,!!d)},false)})()"

        /** Apaga o que os sites guardaram: entradas em contas, preferências e arquivos temporários. */
        fun forget(web: WebView?) { CookieManager.getInstance().removeAllCookies(null); WebStorage.getInstance().deleteAllData(); web?.clearCache(true); web?.clearHistory() }
    }
}

/** Uma página pediu um arquivo da TV. */
class Choosing(val many: Boolean, val types: List<String>, val done: (List<File>) -> Unit)

/**
 * A moldura da página. Nas TVs de 4K a tela é desenhada numa largura menor; montar a página em 4K para depois encolher
 * gastaria quatro vezes a memória. Aqui ela é montada no tamanho em que vai ser vista.
 */
@SuppressLint("ViewConstructor")
class WebBox(c: Context, private val part: Float) : FrameLayout(c) {
    var page: View? = null
        set(v) { if (field === v) return; field?.let(::removeView); field = v; if (v != null) { (v.parent as? ViewGroup)?.removeView(v); addView(v, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)); shape(v) } }

    private fun shape(v: View) { v.pivotX = 0f; v.pivotY = 0f; v.scaleX = 1f / part; v.scaleY = 1f / part }

    override fun onMeasure(w: Int, h: Int) {
        val ww = MeasureSpec.getSize(w); val hh = MeasureSpec.getSize(h)
        page?.measure(MeasureSpec.makeMeasureSpec((ww * part).roundToInt(), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec((hh * part).roundToInt(), MeasureSpec.EXACTLY))
        setMeasuredDimension(ww, hh)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) { page?.let { it.layout(0, 0, it.measuredWidth, it.measuredHeight) } }
}
