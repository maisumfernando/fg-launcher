package com.fglauncher.ponte

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.GradientDrawable
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.PowerManager
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * O FG Ponte é o lado do celular. Ele abre a página que a própria TV serve, repassa as notificações, se a pessoa quiser, e
 * mantém o som da TV tocando com a tela apagada. Só conversa com a TV que foi lida no código, na rede da casa.
 */
object Tv {
    private fun prefs(c: Context) = c.getSharedPreferences("ponte", Context.MODE_PRIVATE)
    fun address(c: Context): String? = prefs(c).getString("tv", null)
    fun set(c: Context, v: String?) = prefs(c).edit().putString("tv", v).apply()

    /** Aceita só IP de rede local, com porta e chave: "192.168.0.20:8765/abc123". */
    fun clean(raw: String): String? {
        val v = raw.trim().removePrefix("http://").removePrefix("fgponte://tv/").trimEnd('/').substringBefore('#')
        val m = Regex("""^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3}):(\d{2,5})/([a-z0-9]{8,32})$""").find(v) ?: return null
        val (a, b) = m.groupValues[1].toInt() to m.groupValues[2].toInt()
        val home = a == 10 || (a == 192 && b == 168) || (a == 172 && b in 16..31) || (a == 100 && b in 64..127)
        return if (home) "http://$v" else null
    }
}

class MainActivity : Activity() {
    private lateinit var root: FrameLayout
    private var web: WebView? = null
    private var chooser: ValueCallback<Array<Uri>>? = null

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        root = FrameLayout(this)
        root.setOnApplyWindowInsetsListener { v, i ->
            if (Build.VERSION.SDK_INT >= 30) i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime()).let { v.setPadding(it.left, it.top, it.right, it.bottom) } else @Suppress("DEPRECATION") v.setPadding(i.systemWindowInsetLeft, i.systemWindowInsetTop, i.systemWindowInsetRight, i.systemWindowInsetBottom)
            i
        }
        setContentView(root)
        take(intent)
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); take(intent) }
    override fun onResume() { super.onResume(); if (Tv.address(this) != null && web == null) show() }
    /** Voltou para cá com um texto copiado: com a opção ligada, ele já segue para a TV. */
    override fun onWindowFocusChanged(has: Boolean) { super.onWindowFocusChanged(has); if (has) Copia.send(this) }

    private fun take(i: Intent) {
        i.data?.toString()?.let { Tv.clean(it) }?.let { Tv.set(this, it); post(it) }
        show()
    }

    /** Avisa a TV que este celular vai mandar notificações. */
    private fun post(address: String) = Net.run { Net.send("$address/pair", "{}") }

    private val dp get() = resources.displayMetrics.density
    private fun label(text: Int, size: Float, color: Int) = TextView(this).apply { setText(text); textSize = size; setTextColor(color); setLineSpacing(0f, 1.15f) }
    private fun pill(text: String, main: Boolean, action: () -> Unit) = Button(this).apply {
        this.text = text; isAllCaps = false; textSize = 16f; setTextColor(if (main) INK else MILK); stateListAnimator = null
        background = GradientDrawable().apply { cornerRadius = 26 * dp; setColor(if (main) CREMA else RAISED) }
        setPadding((20 * dp).toInt(), (14 * dp).toInt(), (20 * dp).toInt(), (14 * dp).toInt()); setOnClickListener { action() }
    }

    private fun show() {
        root.removeAllViews()
        web?.destroy(); web = null
        val address = Tv.address(this)
        if (address == null) return welcome()
        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val on = isListening()
        column.addView(LinearLayout(this).apply {
            setPadding((14 * dp).toInt(), (10 * dp).toInt(), (14 * dp).toInt(), (6 * dp).toInt()); gravity = Gravity.CENTER_VERTICAL
            addView(pill(getString(if (on) R.string.notices_on else R.string.notices_off), !on) { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }.apply { textSize = 13f }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(View(context), LinearLayout.LayoutParams((8 * dp).toInt(), 1))
            addView(pill(getString(R.string.change), false) { stopService(Intent(this@MainActivity, Som::class.java)); Tv.set(this@MainActivity, null); show() }.apply { textSize = 13f })
        })
        column.addView(page(address), LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(column)
    }

    private fun isListening() = Settings.Secure.getString(contentResolver, "enabled_notification_listeners").orEmpty().contains(ComponentName(this, Avisos::class.java).flattenToString())

    private fun welcome() {
        val field = EditText(this).apply { hint = "192.168.0.20:8765/..."; setTextColor(MILK); setHintTextColor(MUTED); textSize = 17f; isSingleLine = true; background = GradientDrawable().apply { cornerRadius = 18 * dp; setColor(RAISED) }; setPadding((18 * dp).toInt(), (15 * dp).toInt(), (18 * dp).toInt(), (15 * dp).toInt()) }
        root.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_VERTICAL
            setPadding((28 * dp).toInt(), 0, (28 * dp).toInt(), 0)
            fun add(v: View, top: Int) = addView(v, LinearLayout.LayoutParams(-1, -2).apply { topMargin = (top * dp).toInt() })
            add(label(R.string.title, 30f, MILK), 0); add(label(R.string.steps, 17f, MUTED), 14); add(label(R.string.manual, 14f, MUTED), 34); add(field, 10)
            add(pill(getString(R.string.connect), true) { val a = Tv.clean(field.text.toString()); if (a == null) field.error = "192.168.0.20:8765/abc..." else { Tv.set(this@MainActivity, a); post(a); show() } }, 14)
        })
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun page(address: String) = WebView(this).apply {
        web = this
        setBackgroundColor(ROAST)
        settings.javaScriptEnabled = true
        settings.allowFileAccess = false
        addJavascriptInterface(Bridge(), "FG")
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest) = !r.url.toString().startsWith(address)
            override fun onReceivedError(v: WebView, r: WebResourceRequest, e: WebResourceError) { if (r.isForMainFrame) away() }
        }
        webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(v: WebView, back: ValueCallback<Array<Uri>>, p: FileChooserParams): Boolean {
                chooser?.onReceiveValue(null); chooser = back
                return runCatching { @Suppress("DEPRECATION") startActivityForResult(p.createIntent().putExtra(Intent.EXTRA_ALLOW_MULTIPLE, p.mode == FileChooserParams.MODE_OPEN_MULTIPLE), 5) }.onFailure { chooser = null }.isSuccess
            }
        }
        loadUrl("$address/")
    }

    @Deprecated("API antiga, suficiente aqui")
    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        val many = data?.clipData?.let { c -> Array(c.itemCount) { c.getItemAt(it).uri } }
        chooser?.onReceiveValue(many ?: WebChromeClient.FileChooserParams.parseResult(result, data)); chooser = null
    }

    private fun away() {
        root.removeAllViews()
        root.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding((30 * dp).toInt(), 0, (30 * dp).toInt(), 0)
            addView(label(R.string.away, 19f, MILK).apply { gravity = Gravity.CENTER })
            addView(pill(getString(R.string.again), true) { show() }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = (22 * dp).toInt() })
            addView(pill(getString(R.string.change), false) { Tv.set(this@MainActivity, null); show() }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = (10 * dp).toInt() })
        })
    }

    inner class Bridge {
        /** A página pede: o som passa a tocar num serviço, que continua com a tela apagada. */
        @JavascriptInterface fun ouvir(on: Boolean) = runOnUiThread {
            if (on && Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 3)
            val i = Intent(this@MainActivity, Som::class.java)
            if (on) startForegroundService(i) else stopService(i)
        }

        /** "nao", "aberto" (só com o FG Ponte na tela) ou "sempre". */
        @JavascriptInterface fun copia(): String = if (!Copia.on(this@MainActivity)) "nao" else if (Copia.everywhere(this@MainActivity)) "sempre" else "aberto"

        /** Um botão só: liga, depois pede a permissão que falta e, com tudo ligado, desliga. */
        @JavascriptInterface fun mudaCopia() = runOnUiThread {
            when (copia()) {
                "nao" -> { Copia.set(this@MainActivity, true); Copia.send(this@MainActivity) }
                "aberto" -> startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                else -> Copia.set(this@MainActivity, false)
            }
        }
    }

    private companion object { const val ROAST = 0xFF1C0F08.toInt(); const val RAISED = 0xFF3B291F.toInt(); const val MILK = 0xFFF9EEE4.toInt(); const val MUTED = 0xFFC1AFA1.toInt(); const val CREMA = 0xFFE4AB6B.toInt(); const val INK = 0xFF211203.toInt() }
}

object Net {
    private val pool = Executors.newSingleThreadExecutor()
    fun run(block: () -> Unit) { pool.execute { runCatching(block) } }
    fun send(url: String, body: String) = (URL(url).openConnection() as HttpURLConnection).run {
        connectTimeout = 2_500; readTimeout = 4_000; requestMethod = "POST"; doOutput = true
        try { outputStream.use { it.write(body.toByteArray()) }; responseCode } finally { disconnect() }
    }
}

/** Repassa cada notificação à TV. Fora de casa a TV não responde e nada é enviado a lugar nenhum. */
class Avisos : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val address = Tv.address(this) ?: return
        val n = sbn.notification
        if (sbn.isOngoing || sbn.packageName == packageName || n.flags and Notification.FLAG_GROUP_SUMMARY != 0 || n.category == Notification.CATEGORY_TRANSPORT) return
        val title = n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = (n.extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: n.extras.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
        if (title.isBlank() && text.isBlank()) return
        val app = runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(sbn.packageName, 0)).toString() }.getOrDefault(sbn.packageName)
        val body = JSONObject().put("key", sbn.key).put("app", app).put("title", title).put("text", text.take(500)).toString()
        Net.run { Net.send("$address/notice", body) }
    }
}

/** O som da TV no fone deste celular. */
class Som : Service() {
    @Volatile private var running = false
    private var wake: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "parar") { stopSelf(); return START_NOT_STICKY }
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("som", getString(R.string.listening), NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 1, Intent(this, Som::class.java).setAction("parar"), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(this, "som").setSmallIcon(R.drawable.ic_mark).setContentTitle(getString(R.string.listening)).setContentIntent(open).setOngoing(true).addAction(Notification.Action.Builder(null, getString(R.string.stop), stop).build()).build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(3, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK) else startForeground(3, n)
        if (!running) { running = true; Thread(::play).start() }
        return START_NOT_STICKY
    }

    private fun play() {
        val address = Tv.address(this) ?: return stopSelf()
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO)
        wake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "fgponte:som").apply { acquire(6 * 3_600_000L) }
        val rate = 48_000
        val size = maxOf(AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT), rate / 50 * 4 * 4)
        val track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(rate).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY).setBufferSizeInBytes(size).build()
        track.play()
        var tries = 0
        while (running && tries < 8) {
            try {
                Net.send("$address/action?id=listen".takeIf { tries == 0 && !live(address) } ?: "$address/state", "")
                val c = URL("$address/listen").openConnection() as HttpURLConnection
                c.connectTimeout = 3_000; c.readTimeout = 60_000
                c.inputStream.use { input ->
                    val b = ByteArray(rate / 50 * 4)
                    while (running) {
                        var at = 0
                        while (at < b.size) { val got = input.read(b, at, b.size - at); if (got < 0) throw java.io.EOFException(); at += got }
                        tries = 0
                        // Se a rede acumulou mais de 160 ms, pula o atraso em vez de carregá-lo para sempre.
                        if (input.available() > rate / 50 * 4 * 8) continue
                        track.write(b, 0, b.size)
                    }
                }
            } catch (_: Exception) {
                tries++
                Thread.sleep(700)
            }
        }
        runCatching { track.stop(); track.release() }
        stopSelf()
    }

    private fun live(address: String) = runCatching { JSONObject(URL("$address/state").openStream().bufferedReader().use { it.readText() }).getBoolean("listening") }.getOrDefault(false)

    override fun onDestroy() { running = false; runCatching { wake?.release() }; super.onDestroy() }
}
