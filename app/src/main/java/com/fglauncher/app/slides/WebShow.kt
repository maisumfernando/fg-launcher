package com.fglauncher.app.slides

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.SystemClock
import android.view.ContextThemeWrapper
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.GeolocationPermissions
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.UserAgentMetadata
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import com.fglauncher.app.Hub
import com.fglauncher.app.core.t
import com.fglauncher.app.ui.kit.Palco
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlin.math.roundToInt

/** Um WebView que só sabe conversar com o launcher: tudo o que a página pede passa por [answer], e o que não for respondido ali não existe. */
@SuppressLint("SetJavaScriptEnabled")
internal class Vitrine(activity: Activity, private val night: Boolean, private val answer: (WebResourceRequest) -> WebResourceResponse?) {
    var shown by mutableStateOf(false); private set
    var gone by mutableStateOf(false); private set
    /** Um elemento da página que ela pôs em tela cheia, como um vídeo. */
    var cover by mutableStateOf<View?>(null); private set
    private var leave: WebChromeClient.CustomViewCallback? = null
    var onReady: () -> Unit = {}

    val web: WebView = WebView(ContextThemeWrapper(activity, if (night) android.R.style.Theme_Material_NoActionBar else android.R.style.Theme_Material_Light_NoActionBar)).apply {
        settings.apply {
            javaScriptEnabled = true; domStorageEnabled = true; useWideViewPort = true; loadWithOverviewMode = true
            setSupportZoom(false); setSupportMultipleWindows(false); javaScriptCanOpenWindowsAutomatically = false
            allowFileAccess = false; allowContentAccess = false; setGeolocationEnabled(false); saveFormData = false
            @Suppress("DEPRECATION") run { allowFileAccessFromFileURLs = false; allowUniversalAccessFromFileURLs = false }
            mediaPlaybackRequiresUserGesture = false; mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW; textZoom = 100
            // Sem isto, um endereço que escapasse de [answer] ainda sairia para a rede.
            blockNetworkLoads = true
            val chrome = Regex("Chrome/([\\d.]+)").find(userAgentString)?.groupValues?.get(1) ?: "120.0.0.0"
            userAgentString = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$chrome Safari/537.36"
            if (WebViewFeature.isFeatureSupported(WebViewFeature.USER_AGENT_METADATA)) runCatching { WebSettingsCompat.setUserAgentMetadata(this, UserAgentMetadata.Builder(WebSettingsCompat.getUserAgentMetadata(this)).setMobile(false).setPlatform("Linux").setModel("").build()) }
        }
        isVerticalScrollBarEnabled = false; isHorizontalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER; isLongClickable = false; isHapticFeedbackEnabled = false
        // As teclas chegam à página pelas mãos do launcher. Com o foco nela, as ferramentas por cima ficariam sem ele.
        isFocusable = false; isFocusableInTouchMode = false
        // Nenhuma função do launcher é oferecida à página: ele pergunta, ela responde, e nunca o contrário.
        setDownloadListener { _, _, _, _, _ -> }
        webViewClient = Client(); webChromeClient = Chrome()
    }

    private inner class Client : WebViewClient() {
        override fun shouldInterceptRequest(view: WebView, r: WebResourceRequest): WebResourceResponse? = answer(r)
        // Sair da apresentação por um link levaria a pessoa a um site no meio da aula. Os que apontam para dentro dela não passam por aqui.
        override fun shouldOverrideUrlLoading(view: WebView, r: WebResourceRequest) = r.isForMainFrame
        override fun shouldOverrideKeyEvent(view: WebView, e: KeyEvent) = false
        // A tecla que a página não quis já foi tratada antes de chegar a ela.
        override fun onUnhandledKeyEvent(view: WebView, e: KeyEvent) = Unit
        override fun onPageCommitVisible(view: WebView, url: String) { shown = true }
        override fun onPageFinished(view: WebView, url: String) { shown = true; onReady() }
        override fun onRenderProcessGone(view: WebView, d: RenderProcessGoneDetail): Boolean { gone = true; return true }
    }

    private inner class Chrome : WebChromeClient() {
        override fun onPermissionRequest(r: PermissionRequest) = r.deny()
        override fun onGeolocationPermissionsShowPrompt(origin: String, cb: GeolocationPermissions.Callback) = cb.invoke(origin, false, false)
        override fun onShowFileChooser(view: WebView, cb: android.webkit.ValueCallback<Array<Uri>>, p: FileChooserParams): Boolean { cb.onReceiveValue(null); return true }
        // Uma janela de aviso taparia os slides, e o controle não teria como fechá-la.
        override fun onJsAlert(view: WebView, url: String, m: String, r: JsResult): Boolean { r.confirm(); return true }
        override fun onJsConfirm(view: WebView, url: String, m: String, r: JsResult): Boolean { r.cancel(); return true }
        override fun onJsPrompt(view: WebView, url: String, m: String, v: String?, r: JsPromptResult): Boolean { r.cancel(); return true }
        override fun onJsBeforeUnload(view: WebView, url: String, m: String, r: JsResult): Boolean { r.confirm(); return true }
        override fun onConsoleMessage(m: ConsoleMessage) = true
        override fun onShowCustomView(view: View, cb: CustomViewCallback) { cover = view; leave = cb }
        override fun onHideCustomView() { cover = null; leave = null }
        override fun getDefaultVideoPoster(): Bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
    }

    fun uncover(): Boolean { val l = leave ?: return false; leave = null; cover = null; runCatching { l.onCustomViewHidden() }; return true }

    /** O que a página responde, já como JSON; nulo quando ela não respondeu a tempo. */
    suspend fun ask(js: String): JsonElement? = withTimeoutOrNull(2_500) {
        val raw = suspendCancellableCoroutine<String?> { c -> runCatching { web.evaluateJavascript(js) { if (c.isActive) c.resume(it) } }.onFailure { if (c.isActive) c.resume(null) } } ?: return@withTimeoutOrNull null
        val v = runCatching { Json.parseToJsonElement(raw.take(600_000)) }.getOrNull() ?: return@withTimeoutOrNull null
        if (v is JsonPrimitive && v.isString) runCatching { Json.parseToJsonElement(v.content) }.getOrDefault(v) else v
    }

    /** Uma tecla de verdade, e não uma imitação feita pela página: com ela, um vídeo pode tocar com som. */
    fun type(code: Int) { val now = SystemClock.uptimeMillis(); web.dispatchKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0)); web.dispatchKeyEvent(KeyEvent(now, now + 10, KeyEvent.ACTION_UP, code, 0)) }

    fun tap(x: Float, y: Float) {
        // Um toque pode cair num campo de texto, e o teclado só abre para quem pode ter o foco.
        web.isFocusable = true; web.isFocusableInTouchMode = true
        val v = cover ?: web; val now = SystemClock.uptimeMillis(); val px = x * v.width; val py = y * v.height
        for ((a, d) in listOf(MotionEvent.ACTION_DOWN to 0L, MotionEvent.ACTION_UP to 40L)) MotionEvent.obtain(now, now + d, a, px, py, 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN; v.dispatchTouchEvent(this); recycle() }
    }

    fun close() { uncover(); onReady = {}; (web.parent as? ViewGroup)?.removeView(web); web.stopLoading(); web.webChromeClient = null; web.loadUrl("about:blank"); web.destroy() }

    companion object {
        fun reply(type: String, body: InputStream, code: Int = 200, charset: String? = null, extra: Map<String, String> = emptyMap()) = WebResourceResponse(type, charset, code, if (code == 206) "Partial Content" else if (code < 300) "OK" else "Not Found", mapOf("Cache-Control" to "no-store", "X-Content-Type-Options" to "nosniff") + extra, body)
        fun nothing(code: Int = 404) = reply("text/plain", ByteArrayInputStream(ByteArray(0)), code)

        fun type(path: String): String = when (path.substringAfterLast('.').lowercase()) {
            "html" -> "text/html"; "css" -> "text/css"; "js" -> "text/javascript"; "json" -> "application/json"; "woff2" -> "font/woff2"; "ttf", "fntdata" -> "font/ttf"; "png" -> "image/png"; "jpg", "jpeg", "jfif" -> "image/jpeg"; "gif" -> "image/gif"; "webp" -> "image/webp"; "svg" -> "image/svg+xml"; "bmp" -> "image/bmp"; "ico" -> "image/x-icon"
            "mp4", "m4v" -> "video/mp4"; "mov" -> "video/quicktime"; "webm" -> "video/webm"; "ogv" -> "video/ogg"; "mp3" -> "audio/mpeg"; "m4a", "aac" -> "audio/mp4"; "wav" -> "audio/wav"; "ogg", "oga", "opus" -> "audio/ogg"; else -> "application/octet-stream"
        }
    }
}

/** Mostra o [Vitrine] no tamanho em que ele é visto: nas TVs de 4K a tela é desenhada menor e esticada pelo circuito de vídeo. */
@SuppressLint("ViewConstructor")
internal class Easel(c: Context, private val part: Float) : FrameLayout(c) {
    fun put(v: View) { if (childCount == 1 && getChildAt(0) === v) return; removeAllViews(); (v.parent as? ViewGroup)?.removeView(v); addView(v, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)); v.pivotX = 0f; v.pivotY = 0f; v.scaleX = 1f / part; v.scaleY = 1f / part }
    override fun onMeasure(w: Int, h: Int) { val ww = MeasureSpec.getSize(w); val hh = MeasureSpec.getSize(h); for (i in 0 until childCount) getChildAt(i).measure(MeasureSpec.makeMeasureSpec((ww * part).roundToInt(), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec((hh * part).roundToInt(), MeasureSpec.EXACTLY)); setMeasuredDimension(ww, hh) }
    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) { for (i in 0 until childCount) getChildAt(i).let { it.layout(0, 0, it.measuredWidth, it.measuredHeight) } }

    companion object { fun part(a: Activity): Float = Palco.of(a)?.width1?.takeIf { it > 0 }?.let { it / a.resources.displayMetrics.widthPixels.toFloat() } ?: 1f }
}

/** O que as apresentações desenhadas por uma página têm em comum. */
abstract class WebShow(protected val hub: Hub, protected val activity: Activity, file: File, name: String) : Show(file, name) {
    protected val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    internal var glass by mutableStateOf<Vitrine?>(null); private set
    private var watch: Job? = null
    @Volatile protected var closed = false

    internal fun set(g: Vitrine?) { watch?.cancel(); glass?.close(); glass = g; if (g != null) watch = scope.launch { while (true) { look(g); delay(pace()) } } }
    private var quick = 0L
    /** O launcher está procurando um slide de passo em passo, e a cada um precisa saber onde a página chegou. */
    protected var hunting = false
    /**
     * Cada olhada interrompe a página por alguns milésimos, e no meio de uma passagem isso vira um engasgo. Por isso, depois de um comando, ela é
     * olhada logo, para saber em que slide se está, e outra vez quando a passagem costuma ter acabado; de perto, só à procura de um slide.
     */
    private fun pace(): Long { val d = SystemClock.uptimeMillis() - quick; return if (hunting && d < 1_600) 110 else if (!ready) 200 else if (d < 300) 330 else if (d < 1_500) 1_000 else 900 }
    protected fun nudge() { quick = SystemClock.uptimeMillis(); val g = glass ?: return; watch?.cancel(); watch = scope.launch { delay(24); while (true) { look(g); delay(pace()) } } }
    private suspend fun look(g: Vitrine) { if (g.gone) { trouble = t("Faltou memória e a apresentação foi fechada. Você pode abrir de novo."); return }; (g.ask(question) as? JsonObject)?.let(::told) }
    protected abstract val question: String
    protected abstract fun told(o: JsonObject)
    protected fun JsonObject.int(k: String): Int? = (get(k) as? JsonPrimitive)?.intOrNull
    protected fun JsonObject.yes(k: String): Boolean = (get(k) as? JsonPrimitive)?.contentOrNull == "true"
    protected fun JsonObject.str(k: String): String = (get(k) as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull.orEmpty()

    @Composable
    override fun Face(modifier: Modifier) = Box(modifier.background(Color.Black)) {
        val g = glass ?: return@Box
        androidx.compose.runtime.key(g) {
            AndroidView({ Easel(it, Easel.part(activity)) }, Modifier.fillMaxSize(), onRelease = { it.removeAllViews() }) { it.put(g.cover ?: g.web) }
            // A página nasce branca: até o primeiro desenho dela, a tela fica escura.
            if (!g.shown) Box(Modifier.fillMaxSize().background(Color.Black))
        }
    }

    override fun close() { closed = true; scope.cancel(); set(null) }
}
