package com.fglauncher.app

import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.Debug
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.KeyEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.fglauncher.app.core.AmbientKind
import com.fglauncher.app.core.Config
import com.fglauncher.app.system.Actions
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/** Os vídeos aéreos: o que a TV recebe, o que eles gastam e o que sobra ligado quando se sai deles. */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class AereosTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val app = ins.targetContext.applicationContext
    private val hub get() = Hub.get(app)
    private fun sh(c: String): String = ParcelFileDescriptor.AutoCloseInputStream(ins.getUiAutomation(android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES).executeShellCommand(c)).bufferedReader().readText()
    private fun shot(name: String, wait: Long = 0) { Thread.sleep(wait); sh("timeout 20 screencap -p /data/local/tmp/telas/$name.png") }
    private fun log(s: String) = android.util.Log.i("FGTESTE", s)
    private fun home() { ins.runOnMainSync { Actions.home(app) }; repeat(60) { if (!MainActivity.visible) Thread.sleep(250) }; Thread.sleep(2_000) }

    @Before fun ready() { sh("mkdir -p /data/local/tmp/telas"); sh("settings put global hide_error_dialogs 1"); ins.runOnMainSync { hub.store.edit { Config(language = "pt-BR", onboarded = true, clickSound = false, aerialSources = setOf("apple"), calmStyle = AmbientKind.AERIAL) } } }

    @Test fun a01_ficha() {
        val all = runBlocking { hub.aerial.list() }; log("AEREOS ${all.size} vídeos, os três primeiros: ${all.take(3).map { it.title }}")
        for (a in all.filterIndexed { i, _ -> i % 14 == 0 }) for ((n, u) in listOf("4K" to a.uhd, "1080" to a.hd, "h264" to a.safe)) if (u != null) {
            val e = MediaExtractor(); val t = SystemClock.uptimeMillis()
            val r = runCatching { e.setDataSource(u, null); (0 until e.trackCount).joinToString(" + ") { i -> val f = e.getTrackFormat(i); fun n(k: String) = if (f.containsKey(k)) runCatching { f.getInteger(k) }.getOrElse { runCatching { f.getFloat(k).toInt() }.getOrDefault(-1) } else null
                "${f.getString(MediaFormat.KEY_MIME)} ${n("width")}x${n("height")} ${n("frame-rate")} quadros/s, ${n("bitrate")?.div(1000)} kbps, perfil ${n("profile")} nível ${n("level")}, maior ${n("max-input-size")?.div(1024)} KB, ${if (f.containsKey("durationUs")) f.getLong("durationUs") / 1_000_000 else 0} s" } }
            log("AEREOS ${a.title} $n: ${r.getOrElse { it.toString() }} (${SystemClock.uptimeMillis() - t} ms)"); e.release()
        }
    }

    /** Como a TV fica enquanto [what] acontece: a demora da linha principal, a memória e os decodificadores presos. */
    private fun watch(name: String, seconds: Int, every: Int = 5) {
        var worst = 0L; val h = android.os.Handler(android.os.Looper.getMainLooper())
        for (s in 1..seconds) {
            val t = SystemClock.uptimeMillis(); val done = java.util.concurrent.CountDownLatch(1); h.post { done.countDown() }; done.await(20, java.util.concurrent.TimeUnit.SECONDS); val d = SystemClock.uptimeMillis() - t; worst = maxOf(worst, d)
            if (s % every == 0) { val m = Debug.MemoryInfo(); Debug.getMemoryInfo(m); log("AEREOS $name ${s}s: linha principal até $worst ms, ${m.totalPss / 1024} MB (gráficos ${m.getMemoryStat("summary.graphics")?.toIntOrNull()?.div(1024)}), ${codecs()}, livre ${sh("cat /proc/meminfo").lineSequence().firstOrNull { "MemAvailable" in it }?.filter(Char::isDigit)?.toLong()?.div(1024)} MB, carga ${sh("cat /proc/loadavg").take(14)}"); worst = 0 }
            Thread.sleep((1_000 - d).coerceAtLeast(1))
        }
    }
    private fun codecs(): String { val pid = android.os.Process.myPid().toString(); val l = sh("dumpsys media.resource_manager").lines(); val i = l.indexOfFirst { "Pid: $pid" in it }; val mine = if (i < 0) emptyList() else l.drop(i + 1).takeWhile { "Pid:" !in it && "Events" !in it }; return "decodificadores ${mine.count { "codec" in it && "secure" in it || "video" in it }}" }

    @Test fun a02_tocar() {
        home(); watch("antes", 5)
        sh("dumpsys gfxinfo com.fglauncher.app reset"); ins.runOnMainSync { hub.events.tryEmit(UiEvent.Calm) }; watch("tocando", 60)
        shot("a02-tocando"); log("AEREOS quadros da interface: " + sh("dumpsys gfxinfo com.fglauncher.app").lines().filter { "Total frames" in it || "Janky frames:" in it || "50th" in it || "90th" in it }.joinToString { it.trim() })
        log("AEREOS camadas: " + sh("dumpsys SurfaceFlinger").lines().filter { "fglauncher" in it && ("DEVICE" in it || "CLIENT" in it || "Surface" in it) }.take(8).joinToString(" | ") { it.trim().take(110) })
        // Sair para outro aplicativo sem fechar o vídeo: nada pode continuar preso na TV.
        sh("am start -a android.settings.SETTINGS"); watch("fora do launcher", 15)
        home(); watch("de volta", 10)
        val t = SystemClock.uptimeMillis(); ins.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK); log("AEREOS a tecla que acorda levou ${SystemClock.uptimeMillis() - t} ms"); watch("depois de acordar", 10); shot("a02-depois")
    }

    /** A compilação que o launcher pede uma vez por versão, vinte segundos depois de ganhar a conexão avançada, junto com o vídeo. */
    @Test fun a03_compilando_junto() {
        home(); ins.runOnMainSync { hub.events.tryEmit(UiEvent.Calm) }; Thread.sleep(12_000); val t = SystemClock.uptimeMillis(); var r = ""
        val job = Thread { r = sh("cmd package compile -m speed -f com.fglauncher.app"); log("AEREOS a compilação levou ${SystemClock.uptimeMillis() - t} ms: ${r.trim()}") }.apply { start() }
        watch("compilando", 40); job.join(120_000); ins.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK); Thread.sleep(1_500)
    }
}
