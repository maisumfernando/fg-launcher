package com.fglauncher.app

import android.app.Activity
import android.app.ActivityOptions
import android.content.Intent
import android.graphics.Rect
import android.os.ParcelFileDescriptor
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.fglauncher.app.mouse.MouseEvents
import com.fglauncher.app.mouse.OwnHand
import com.fglauncher.app.remote.Front
import com.fglauncher.app.ui.kit.Palco
import com.fglauncher.app.ui.tools.ToolsActivity
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Perguntas ao Android antes de desenhar o modo desktop. Não aprova nem reprova: só anota o que a TV responde. */
@RunWith(AndroidJUnit4::class)
class SondaDesktopTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val app = ins.targetContext.applicationContext
    private fun sh(c: String): String = ParcelFileDescriptor.AutoCloseInputStream(ins.getUiAutomation(android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES).executeShellCommand(c)).bufferedReader().readText()
    private fun shot(name: String, wait: Long = 900) { Thread.sleep(wait); sh("mkdir -p /data/local/tmp/telas"); sh("timeout 20 screencap -p /data/local/tmp/telas/$name.png") }
    private fun log(s: String) = android.util.Log.i("FGTESTE", s)
    private fun <T> main(f: () -> T): T { var r: Any? = null; ins.runOnMainSync { r = f() }; @Suppress("UNCHECKED_CAST") return r as T }
    private fun js(w: WebView, code: String): String { val l = CountDownLatch(1); var r = "?"; ins.runOnMainSync { w.evaluateJavascript(code) { r = it; l.countDown() } }; l.await(8, TimeUnit.SECONDS); return r }
    private fun screen(): Activity { ins.runOnMainSync { ToolsActivity.open(app, "calc") }; for (i in 0 until 40) { Thread.sleep(250); (Front.now as? ToolsActivity)?.let { Thread.sleep(1_500); return it } }; error("sem tela") }

    private val measure = "JSON.stringify({w:innerWidth,dpr:devicePixelRatio,cw:document.documentElement.clientWidth,s:visualViewport.scale,mq1200:matchMedia('(min-width:1200px)').matches,hover:matchMedia('(hover:hover)').matches,fino:matchMedia('(pointer:fine)').matches})"
    private fun force(n: Int) = "(function(){var f=function(){var m=document.querySelector('meta[name=viewport]');if(!m){m=document.createElement('meta');m.name='viewport';(document.head||document.documentElement).appendChild(m)}if(m.content!=='width=$n')m.content='width=$n'};f();document.addEventListener('DOMContentLoaded',f)})()"
    private fun page(meta: Boolean) = "<!doctype html><html><head>${if (meta) "<meta name=viewport content='width=device-width,initial-scale=1'>" else ""}<style>body{margin:0;font:16px sans-serif;background:#fff}i{display:block;width:1280px;height:20px;background:linear-gradient(90deg,red,blue)}</style></head><body><i></i><h1>Página de teste</h1><p>Um texto de dezesseis pontos, para ver se as letras saem nítidas.</p><input id=c placeholder='campo'><select id=s><option>Um<option>Dois<option>Três</select><p id=log></p></body></html>"

    private fun web(a: Activity, desktop: Boolean = true): WebView = WebView(a).apply {
        settings.javaScriptEnabled = true; settings.domStorageEnabled = true; settings.useWideViewPort = true; settings.loadWithOverviewMode = true
        settings.setSupportZoom(true); settings.builtInZoomControls = true; settings.displayZoomControls = false
        if (desktop) settings.userAgentString = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/" + (Regex("Chrome/([\\d.]+)").find(settings.userAgentString)?.groupValues?.get(1) ?: "120.0.0.0") + " Safari/537.36"
        webViewClient = WebViewClient(); webChromeClient = WebChromeClient()
    }

    @Test fun s01_paginas() {
        val a = screen(); val m = a.resources.displayMetrics
        log("tela ${m.widthPixels}x${m.heightPixels} densidade ${m.density}; navegador ${WebView.getCurrentWebViewPackage()?.versionName}; script no início=${WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)}; escuro=${WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)}; pacote do mouse=${MouseEvents.exact}")
        val box = main { FrameLayout(a).also { a.setContentView(it) } }
        val w = main { web(a).also { box.addView(it, FrameLayout.LayoutParams(m.widthPixels / 2, m.heightPixels / 2)) } }
        log("agente de fábrica: " + main { android.webkit.WebSettings.getDefaultUserAgent(a) })
        for (meta in listOf(true, false)) { main { w.loadDataWithBaseURL("https://exemplo.test/$meta", page(meta), "text/html", "utf-8", null) }; Thread.sleep(2_000); log("meia tela, meta=$meta: ${js(w, measure)}") }
        for (n in listOf(960, 1280, 1600)) { js(w, force(n)); Thread.sleep(700); log("largura trocada depois para $n: ${js(w, measure)}") }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            val h = main { WebViewCompat.addDocumentStartJavaScript(w, force(1280), setOf("*")) }
            for (meta in listOf(true, false)) { main { w.loadDataWithBaseURL("https://exemplo.test/i$meta", page(meta), "text/html", "utf-8", null) }; Thread.sleep(2_000); log("no início, 1280, meta=$meta: ${js(w, measure)}") }
            shot("s01-meia-1280", 300)
            main { w.layoutParams = FrameLayout.LayoutParams(m.widthPixels, m.heightPixels) }; Thread.sleep(900); log("janela cresceu, ainda 1280: ${js(w, measure)}"); js(w, force(1920)); Thread.sleep(700); log("janela cresceu, 1920: ${js(w, measure)}"); shot("s01-inteira-1920", 300)
            main { h.remove() }
        }
        // A mesma página dentro do palco, que desenha numa superfície menor.
        main { box.removeAllViews(); val p = Palco(a); p.tag = Palco.TAG; a.setContentView(p); p.content.setContent { AndroidView({ w }, Modifier.fillMaxSize()) }; p.draw(1280) }
        Thread.sleep(2_500); shot("s01-palco", 300); js(w, "document.body.style.background='#cfe';document.querySelector('h1').textContent='Mudou dentro do palco'"); shot("s01-palco-mudou", 900)
        log("palco ligado: ${main { (a.window.decorView.findViewWithTag<View>(Palco.TAG) as Palco).width1 }}")
        main { (w.parent as? ViewGroup)?.removeView(w); w.destroy(); a.finish() }
    }

    @Test fun s02_mouse() {
        val a = screen(); val w = main { web(a).also { a.setContentView(it) } }
        main { w.loadDataWithBaseURL("https://exemplo.test/m", page(true), "text/html", "utf-8", null) }; Thread.sleep(2_500)
        js(w, "window.L=[];['mousedown','mouseup','click','dblclick','auxclick','contextmenu','wheel','mousemove','touchstart','pointerdown','focusin'].forEach(function(t){document.addEventListener(t,function(e){if(t!=='mousemove'||L[L.length-1]!=='mousemove')L.push(t==='mousemove'?t:t+(e.button!==undefined?':'+e.button:'')+(e.pointerType?':'+e.pointerType:'')+(e.deltaY?':'+Math.round(e.deltaY):''))},{passive:true})})")
        val hand = OwnHand(a); fun read() = js(w, "(function(){var r=L.join(' ');L.length=0;return r})()")
        val at = IntArray(2); main { w.getLocationOnScreen(at) }
        val r = js(w, "(function(){var b=document.getElementById('c').getBoundingClientRect();return (b.left+b.width/2)*devicePixelRatio*visualViewport.scale+','+(b.top+b.height/2)*devicePixelRatio*visualViewport.scale})()").trim('"').split(',').map { it.toFloat() }
        val x = r[0] + at[0]; val y = r[1] + at[1]; log("campo em $x,$y; pacote=${MouseEvents.exact}")
        main { hand.move(x - 30, y - 30); hand.move(x, y) }; Thread.sleep(300); log("mover: ${read()}")
        main { hand.click() }; Thread.sleep(600); log("clicar: ${read()}; foco=${js(w, "document.activeElement.id")}"); shot("s02-campo", 900)
        main { hand.click(); hand.click() }; Thread.sleep(400); log("dois cliques: ${read()}")
        main { hand.click(MouseEvents.RIGHT) }; Thread.sleep(600); log("botão direito: ${read()}")
        main { hand.click(MouseEvents.MIDDLE) }; Thread.sleep(400); log("botão do meio: ${read()}")
        main { hand.scroll(0f, 120f) }; Thread.sleep(400); log("rodinha: ${read()}")
        // Escrever por onde o celular e o teclado brasileiro vão escrever.
        val text = main { val c = w.onCreateInputConnection(android.view.inputmethod.EditorInfo()); c?.commitText("ação e coração", 1) }; Thread.sleep(500); log("escrever: aceito=$text valor=${js(w, "document.getElementById('c').value")}")
        main { w.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL)); w.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DEL)) }; Thread.sleep(300); log("apagar: ${js(w, "document.getElementById('c').value")}")
        // A lista de opções abre em outra janela: o ponteiro alcança?
        val s = js(w, "(function(){var b=document.getElementById('s').getBoundingClientRect();return (b.left+b.width/2)*devicePixelRatio*visualViewport.scale+','+(b.top+b.height/2)*devicePixelRatio*visualViewport.scale})()").trim('"').split(',').map { it.toFloat() }
        main { hand.move(s[0] + at[0], s[1] + at[1]); hand.click() }; shot("s02-lista", 1_200)
        val roots = main { if (android.os.Build.VERSION.SDK_INT >= 29) android.view.inspector.WindowInspector.getGlobalWindowViews().map { v -> val p = IntArray(2); v.getLocationOnScreen(p); "${v.javaClass.simpleName} ${p[0]},${p[1]} ${v.width}x${v.height} visível=${v.isShown} tipo=${(v.layoutParams as? android.view.WindowManager.LayoutParams)?.type}" } else emptyList() }; log("janelas: $roots")
        main { val m = a.resources.displayMetrics; hand.move(m.widthPixels / 2f, m.heightPixels / 2f + 30 * m.density); hand.click() }; Thread.sleep(800); log("escolheu: ${js(w, "document.getElementById('s').value")}"); shot("s02-escolhida", 300)
        main { w.destroy(); a.finish() }
    }

    @Test fun s03_servicos() {
        val a = screen(); val w = main { web(a).also { a.setContentView(it) } }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) main { WebViewCompat.addDocumentStartJavaScript(w, force(1366), setOf("*")) }
        val sites = listOf(
            "cryptpad" to "https://cryptpad.fr/pad/", "cryptpad-planilha" to "https://cryptpad.fr/sheet/", "excalidraw" to "https://excalidraw.com/", "drawio" to "https://app.diagrams.net/", "geogebra" to "https://www.geogebra.org/classic", "desmos" to "https://www.desmos.com/calculator?lang=pt-BR",
            "tradutor" to "https://translate.google.com/?hl=pt-BR", "wikipedia" to "https://pt.wikipedia.org/", "whatsapp" to "https://web.whatsapp.com/", "word" to "https://word.cloud.microsoft/", "m365" to "https://m365.cloud.microsoft/", "onenote" to "https://www.onenote.com/notebooks", "canva" to "https://www.canva.com/pt_br/",
            "notion" to "https://www.notion.so/login", "googledocs" to "https://docs.google.com/document/", "googlekeep" to "https://keep.google.com/", "photopea" to "https://www.photopea.com/", "outlook" to "https://outlook.live.com/mail/", "youtube" to "https://www.youtube.com/", "simplenote" to "https://app.simplenote.com/login/", "protondocs" to "https://docs.proton.me/",
            "khan" to "https://pt.khanacademy.org/", "jspaint" to "https://jspaint.app/", "duckduckgo" to "https://duckduckgo.com/?q=palmas+tocantins", "google" to "https://www.google.com/search?q=palmas+tocantins", "etherpad" to "https://framapad.org/", "govbr" to "https://www.gov.br/pt-br", "dominio" to "https://www.dominiopublico.gov.br/", "dicionario" to "https://www.dicio.com.br/",
        )
        for ((name, url) in sites) {
            main { w.loadUrl(url) }; Thread.sleep(if ("cryptpad" in name || name == "geogebra" || name == "photopea") 16_000 else 9_000)
            log("$name: ${main { w.url }} título=${main { w.title }} medidas=${js(w, measure)}"); shot("s03-$name", 0)
        }
        main { w.destroy(); a.finish() }
    }

    @Test fun s04_janelas_livres() {
        val a = screen()
        fun state() = sh("dumpsys activity activities").lines().filter { "Task{" in it && "mode=" in it && ("OutroApp" in it || "test" in it || "A=" in it) }.map { it.trim().take(170) }.distinct().take(4)
        for (on in listOf(false, true)) {
            sh("settings put global enable_freeform_support ${if (on) 1 else 0}"); sh("settings put global force_resizable_activities ${if (on) 1 else 0}"); Thread.sleep(800)
            val m = a.resources.displayMetrics; val box = Rect(m.widthPixels / 8, m.heightPixels / 8, m.widthPixels * 5 / 8, m.heightPixels * 5 / 8)
            val i = Intent().setClassName(app.packageName + ".test", "com.fglauncher.app.OutroCampo").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
            val o = ActivityOptions.makeBasic().setLaunchBounds(box).toBundle().apply { putInt("android.activity.windowingMode", 5) }
            log("livre=$on recurso=${app.packageManager.hasSystemFeature("android.software.freeform_window_management")} abre: " + main { runCatching { a.startActivity(i, o) }.exceptionOrNull()?.toString() ?: "ok" })
            shot("s04-livre-$on", 3_000); log("estado: ${state()}")
            // O que acontece ao tocar na nossa tela, fora da janela.
            sh("input tap ${m.widthPixels - 60} ${m.heightPixels - 60}"); shot("s04-livre-$on-toque-fora", 1_500); log("depois do toque fora: ${state()}"); sh("input keyevent 4"); Thread.sleep(800)
        }
        sh("settings delete global enable_freeform_support"); sh("settings delete global force_resizable_activities")
        main { a.finish() }
    }
}
