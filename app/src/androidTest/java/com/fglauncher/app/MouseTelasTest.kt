package com.fglauncher.app

import android.os.Build
import android.os.Debug
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.WindowManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.UiDevice
import com.fglauncher.app.core.Config
import com.fglauncher.app.core.I18n
import com.fglauncher.app.desk.Desk
import com.fglauncher.app.desk.DeskConf
import com.fglauncher.app.desk.DesktopActivity
import com.fglauncher.app.remote.Front
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File
import kotlin.math.hypot

/** O mouse de verdade, simulado por USB: quanto o ponteiro anda, quanto custa andar e o que o botão direito faz. */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class MouseTelasTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val app = ins.targetContext.applicationContext
    private val hub get() = Hub.get(app)
    private val ui = UiDevice.getInstance(ins)
    private val desk: Desk get() = hub.desk
    private val auto get() = ins.getUiAutomation(android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
    private fun sh(c: String): String = ParcelFileDescriptor.AutoCloseInputStream(auto.executeShellCommand(c)).bufferedReader().readText()
    private fun shot(name: String, wait: Long = 700) { Thread.sleep(wait); sh("timeout 20 screencap -p /data/local/tmp/telas/$name.png") }
    private fun log(s: String) = android.util.Log.i("FGTESTE", s)
    private fun <T> main(f: () -> T): T { var r: Any? = null; ins.runOnMainSync { r = f() }; @Suppress("UNCHECKED_CAST") return r as T }
    private fun until(what: String, ms: Long = 12_000, f: () -> Boolean) { val end = SystemClock.uptimeMillis() + ms; while (SystemClock.uptimeMillis() < end) { if (main(f)) return; Thread.sleep(80) }; shot("falha", 0); error("não aconteceu: $what") }

    private fun enter(speed: Int = 100, change: (DeskConf) -> DeskConf = { it }): DesktopActivity {
        main { (Front.now as? DesktopActivity)?.finish() }; Thread.sleep(500)
        File(app.filesDir, "desk-session.json").delete()
        main { hub.store.edit { Config(language = "pt-BR", onboarded = true, clickSound = false, mouseSpeed = speed, desk = change(DeskConf(met = true, known = true, restore = false))) }; I18n.load(app, "pt-BR"); Desk.enter(hub) }
        for (i in 0 until 160) { Thread.sleep(150); (Front.now as? DesktopActivity)?.let { a -> until("ponteiro à vista") { a.cursor.on }; Thread.sleep(900); return a } }
        error("a mesa não abriu")
    }

    // ---- O mouse de mentira ----

    private val NL = "\n"
    private fun step(dx: Int, dy: Int, ms: Int) = "{\"id\":1,\"command\":\"inject\",\"events\":[2,0,$dx,2,1,$dy,0,0,0]}$NL{\"id\":1,\"command\":\"delay\",\"duration\":$ms}"
    private fun click(button: Int) = "{\"id\":1,\"command\":\"inject\",\"events\":[1,$button,1,0,0,0]}$NL{\"id\":1,\"command\":\"delay\",\"duration\":80}$NL{\"id\":1,\"command\":\"inject\",\"events\":[1,$button,0,0,0,0]}$NL{\"id\":1,\"command\":\"delay\",\"duration\":80}"
    private fun wheel(by: Int) = "{\"id\":1,\"command\":\"inject\",\"events\":[2,8,$by,0,0,0]}$NL{\"id\":1,\"command\":\"delay\",\"duration\":60}"
    private fun wait(ms: Int) = "{\"id\":1,\"command\":\"delay\",\"duration\":$ms}"
    private fun mouse(vararg what: String): Thread = Thread {
        val f = File(app.getExternalFilesDir(null), "rato.json")
        f.writeText("{\"id\":1,\"command\":\"register\",\"name\":\"Mouse de teste\",\"vid\":6421,\"pid\":4661,\"bus\":\"usb\",\"configuration\":[{\"type\":100,\"data\":[1,2]},{\"type\":101,\"data\":[272,273,274,275]},{\"type\":102,\"data\":[0,1,8]}]}$NL${wait(2_000)}$NL" + what.joinToString(NL) + NL + wait(700))
        sh("cp ${f.path} /data/local/tmp/rato.json"); val said = sh("uinput /data/local/tmp/rato.json").take(200); if (said.isNotBlank()) log("uinput: $said")
    }.apply { start() }

    @Before fun ready() { Configurator.getInstance().setWaitForIdleTimeout(0); sh("mkdir -p /data/local/tmp/telas"); sh("settings put global hide_error_dialogs 1"); sh("appops set com.fglauncher.app MANAGE_EXTERNAL_STORAGE allow") }
    @After fun out() { main { (Front.now as? DesktopActivity)?.finish() }; Thread.sleep(400) }

    private class Trip(val slow: Float, val fast: Float, val own: Boolean, val quick: Boolean, val cpu: Float)

    /** O mesmo gesto, devagar e depressa, e onde o ponteiro foi parar. */
    private fun trip(a: DesktopActivity, name: String): Trip {
        val r = a.reins!!
        fun at() = main { r.spot }
        // Primeiro ao canto, para sobrar espaço; depois 40 passos lentos e 12 rápidos.
        val t = mouse((1..12).joinToString(NL) { step(-300, -300, 12) }, (1..4).joinToString(NL) { step(20, 14, 40) }, wait(900), (1..40).joinToString(NL) { step(4, 0, 30) }, wait(900), (1..12).joinToString(NL) { step(40, 0, 12) }, wait(900))
        val seen = ArrayList<Pair<Float, Float>>(); var cpu0 = 0L; var cpu1 = 0L; var still = 0; var last = -1f to -1f
        var moved = false; val stops = ArrayList<Pair<Float, Float>>()
        while (t.isAlive) {
            val p = at(); if (p != last) { if (!moved) { moved = true; if (stops.size == 1) cpu0 = main { Debug.threadCpuTimeNanos() } }; still = 0; last = p; seen += p } else if (moved && ++still > 11) { moved = false; stops += p; if (stops.size == 2) cpu1 = main { Debug.threadCpuTimeNanos() } }
            Thread.sleep(40)
        }
        val own = main { r.held || a.cursor.on }; val quick = main { a.cursor.quick }
        if (moved) stops += last
        log("$name: paradas $stops, ponteiro ${if (own) "nosso" else "da TV"}${if (quick) ", na folha rápida" else ""}")
        assertTrue("$name: três paradas em $stops", stops.size >= 3)
        fun gap(i: Int) = hypot(stops[i].first - stops[i - 1].first, stops[i].second - stops[i - 1].second)
        return Trip(gap(1), gap(2), own, quick, (cpu1 - cpu0) / 1e6f)
    }

    @Test fun r01_velocidade() {
        if (Build.VERSION.SDK_INT < 31) return log("sem simulador de USB nesta versão")
        val big = ui.displayHeight > 1_400
        var a = enter(change = { it.copy(tvPointer = true) }); log("tela ${ui.displayWidth} x ${ui.displayHeight}")
        val tv = trip(a, "ponteiro da TV"); shot("r01-1-ponteiro-da-tv", 0)
        assertTrue("com o ajuste ligado, o ponteiro é o da TV", !tv.own)
        a = enter(100); val same = trip(a, "100 por cento"); shot("r01-2-cem", 0)
        assertEquals("em 4K o launcher assume; em 1080p, não", big, same.own)
        a = enter(200); val twice = trip(a, "200 por cento"); shot("r01-3-duzentos", 0)
        assertTrue("em 200% o ponteiro é o nosso", twice.own); assertTrue("e mora na folha rápida", twice.quick)
        val k = if (big) 2f else 1f
        log("devagar: TV ${tv.slow}, 100% ${same.slow}, 200% ${twice.slow}; depressa: ${tv.fast}, ${same.fast}, ${twice.fast}; processador da tela em 40 passos: ${tv.cpu}, ${same.cpu}, ${twice.cpu} ms")
        assertEquals("devagar, 100%", tv.slow * k, same.slow, tv.slow * 0.16f * k); assertEquals("devagar, 200%", tv.slow * 2 * k, twice.slow, tv.slow * 0.3f * k)
        assertTrue("depressa, 200% anda mais que 100%", twice.fast > same.fast * 1.5f)
        // Quem volta ao controle continua com o ponteiro.
        sh("input keyevent ${KeyEvent.KEYCODE_DPAD_RIGHT}"); until("a seta move o ponteiro") { a.cursor.on }
    }

    /** O atraso achado na 1.6: um pedido repetido à janela, a cada movimento, fazia o Android arrumar a tela inteira. */
    @Test fun r02_custo_do_movimento() {
        val a = enter()
        fun cost(name: String, f: () -> Unit): Float { val c0 = main { Debug.threadCpuTimeNanos() }; var worst = 0L; repeat(90) { val t = SystemClock.elapsedRealtimeNanos(); main(f); main { }; worst = maxOf(worst, SystemClock.elapsedRealtimeNanos() - t); Thread.sleep(16) }; val ms = (main { Debug.threadCpuTimeNanos() } - c0) / 90 / 1e6f; log("custo de $name: %.2f ms por movimento, pior volta %.1f ms".format(ms, worst / 1e6f)); return ms }
        val idle = cost("nada") { }
        val old = cost("pedir de novo à janela, como na 1.6") { a.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
        main { a.cursor.to(300f, 300f) }; var i = 0
        val window = cost("andar com a janelinha") { a.cursor.slide(if (i++ % 2 == 0) 9f else -9f, 0f) }
        main { a.cursor.show(quick = true) }; if (Build.VERSION.SDK_INT >= 29) until("folha rápida") { a.cursor.quick }; shot("r02-1-folha-rapida")
        val sheet = cost("andar com a folha rápida") { a.cursor.slide(if (i++ % 2 == 0) 9f else -9f, 0f) }
        log("resumo do custo: parado $idle, 1.6 $old, janelinha $window, folha $sheet")
        main { a.cursor.hide(); a.cursor.show() }; assertTrue(main { a.cursor.on && !a.cursor.quick })
    }
}
