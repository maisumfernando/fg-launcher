package com.fglauncher.app

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.ParcelFileDescriptor
import android.view.KeyEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.fglauncher.app.core.AmbientKind
import com.fglauncher.app.core.Config
import com.fglauncher.app.core.I18n
import com.fglauncher.app.system.Actions
import com.fglauncher.app.system.HelperService
import com.fglauncher.app.system.Space
import com.fglauncher.app.ui.CalmActivity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * O descanso da TV, da 1.6. Os tempos dela são encurtados: a proteção de tela aos 15 segundos sem uso e o desligamento aos 40, no
 * lugar dos 10 e dos 20 minutos de fábrica. O que se confere é o que o próprio Android diz: acordada, sonhando ou dormindo.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class DescansoTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val app = ins.targetContext.applicationContext
    private val hub get() = Hub.get(app)
    private val mine = "${app.packageName}.test"
    private fun sh(c: String): String = ParcelFileDescriptor.AutoCloseInputStream(ins.getUiAutomation(android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES).executeShellCommand(c)).bufferedReader().readText()
    private fun shot(name: String, wait: Long = 500) { Thread.sleep(wait); sh("timeout 20 screencap -p /data/local/tmp/telas/$name.png") }
    private fun log(s: String) = android.util.Log.i("FGTESTE", s)
    private fun conf(change: (Config) -> Config) { ins.runOnMainSync { hub.store.edit(change) }; Thread.sleep(250) }
    private fun ate(ms: Long, ok: () -> Boolean): Boolean { val end = System.currentTimeMillis() + ms; while (System.currentTimeMillis() < end) { if (ok()) return true; Thread.sleep(200) }; return ok() }
    private fun put(k: String, v: String) = sh("settings put $k $v")

    private fun estado() = Regex("mWakefulness=(\\w+)").find(sh("dumpsys power"))?.groupValues?.get(1).orEmpty()
    private fun frente() = Regex("mCurrentFocus=.*?([\\w.]+/[\\w.]+)").find(sh("dumpsys window"))?.groupValues?.get(1).orEmpty()
    /** O que a TV fez durante [secs] segundos: cada mudança de estado, com a hora. */
    private fun olha(nome: String, secs: Int): List<String> {
        val out = ArrayList<String>(); var last = ""; val t = System.currentTimeMillis()
        while (System.currentTimeMillis() - t < secs * 1_000L) {
            val now = estado() + when { CalmActivity.now != null -> "+nossa"; MainActivity.current?.resting == true && MainActivity.visible -> "+calmo"; else -> "" }
            if (now != last) { out += now; log("DESCANSO $nome: aos ${(System.currentTimeMillis() - t) / 1000} s, $now, na frente ${frente()}"); last = now }
            Thread.sleep(700)
        }
        log("SEGURA $nome: ${sh("dumpsys power").lines().filter { l -> listOf("mWakeLockSummary", "mUserActivitySummary", "mStayOn=", "mLastUserActivityTime=", "WAKE_LOCK", "mScreenOffTimeoutSetting", "mHoldingDisplaySuspend").any { it in l } }.joinToString(" | ") { it.trim() }.take(900)}")
        log("JANELA $nome: ${sh("dumpsys window").lines().filter { l -> "mHoldScreen" in l || "KEEP_SCREEN_ON" in l }.joinToString(" | ") { it.trim() }.take(500)}")
        return out
    }
    private fun acorda() { sh("input keyevent 224"); Thread.sleep(600); sh("input keyevent 82"); Thread.sleep(600); assertTrue("acordou", ate(8_000) { estado() == "Awake" }) }
    private fun home() { ins.runOnMainSync { Actions.home(app) }; assertTrue("tela inicial", ate(12_000) { MainActivity.visible }); Thread.sleep(800); sh("input keyevent 20"); Thread.sleep(300) }
    private fun outro() { sh("am start -W -f 0x10008000 -n $mine/com.fglauncher.app.OutroApp"); if (!ate(9_000) { !MainActivity.visible && mine in frente() }) { log("o outro não veio: na frente ${frente()}, o launcher ${MainActivity.visible}"); sh("am start -W -f 0x10008000 -n $mine/com.fglauncher.app.OutroApp") }; assertTrue("outro aplicativo: ${frente()}", ate(12_000) { !MainActivity.visible && mine in frente() }); sh("input keyevent 22"); Thread.sleep(400) }
    private fun assistente(on: Boolean) {
        if (on) { sh("appops set ${app.packageName} ACCESS_RESTRICTED_SETTINGS allow"); put("secure enabled_accessibility_services", "${app.packageName}/com.fglauncher.app.system.HelperService"); put("secure accessibility_enabled", "1"); assertTrue("assistente ligado", ate(12_000) { HelperService.instance != null }) }
        else { conf { it.copy(helperKeep = false) }; sh("settings delete secure enabled_accessibility_services"); assertTrue("assistente desligado", ate(12_000) { HelperService.instance == null }) }
        ins.runOnMainSync { hub.tv.refresh() }; Thread.sleep(800)
    }

    private var som: AudioTrack? = null
    /** Uma música: um tom contínuo, pela mesma porta que qualquer aplicativo usa. */
    private fun toca(on: Boolean) {
        som?.let { runCatching { it.stop() }; it.release() }; som = null
        if (!on) return
        val n = 44_100; val tone = ShortArray(n) { (Math.sin(it * 2 * Math.PI * 220 / n) * 3_000).toInt().toShort() }
        som = AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(n).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(n * 2).build().apply { write(tone, 0, n); setLoopPoints(0, n, -1); play() }
        assertTrue("o Android vê a música: ${sh("dumpsys audio").lines().filter { "state:started" in it }}", ate(6_000) { hub.vigil.music.value })
    }

    @Before fun ready() {
        // Com os tempos encurtados daqui, a tela escurece e volta tantas vezes que o Android 14 acha que a pessoa está lendo e a segura acesa por
        // dez minutos, sozinho ("UndimDetectorWakeLock"). Com os tempos de verdade, isso não acontece.
        for (x in listOf("keep_screen_on_enabled false", "undims_required 100000", "keep_screen_on_for_millis 1000")) sh("device_config put attention_manager_service $x")
        sh("mkdir -p /data/local/tmp/telas"); sh("svc power stayon false"); put("global stay_on_while_plugged_in", "0")
        put("secure screensaver_enabled", "1"); put("secure screensaver_activate_on_sleep", "1"); put("system screen_off_timeout", "15000"); put("secure sleep_timeout", "40000"); put("secure attentive_timeout", "-1")
        ins.runOnMainSync { hub.apps.demo(TelasTest.apps, TelasTest.covers, TelasTest.inputs); I18n.load(app, "pt-BR"); hub.vigil.deaf = false; hub.vigil.hurry = true; hub.vigil.pretend(0); hub.vigil.hush() }
        conf { TelasTest.start.copy(ambient = AmbientKind.LIVING, calmStyle = AmbientKind.LIVING, calmAfter = 1) }
        // O aviso de que a TV ligou pode chegar no meio do teste e trazer o launcher para a frente: não se ele já esteve lá.
        acorda(); home()
    }
    @After fun end() { toca(false); sh("svc power stayon true"); put("system screen_off_timeout", "600000"); put("secure sleep_timeout", "1200000"); put("secure attentive_timeout", "-1"); acorda() }

    /** O que a TV deixa o launcher ler e a proteção de tela que ela usa. */
    @Test fun d00_o_que_se_le() {
        for (k in listOf("sleep_timeout", "attentive_timeout", "screensaver_enabled", "screensaver_components")) log("LEITURA secure $k: launcher lê ${hub.tv.read(Space.SECURE, k)}, a TV diz ${sh("settings get secure $k").trim()}")
        log("LEITURA system screen_off_timeout: ${hub.tv.read(Space.SYSTEM, "screen_off_timeout")}; protetor ${sh("settings get secure screensaver_default_component").trim()}")
    }

    /** Como era: a tela inicial parada. A TV põe a proteção dela e depois desliga, mesmo com os vídeos do launcher à mostra. */
    @Test fun d01_como_era() {
        hub.vigil.deaf = true; conf { it.copy(calmOver = false) }; home(); ins.runOnMainSync { hub.events.tryEmit(UiEvent.Calm) }
        val s = olha("como era, com os vídeos do launcher", 70); shot("d01-como-era", 0)
        assertTrue("a TV entrou com a dela ou desligou: $s", s.any { it.startsWith("Dreaming") || it.startsWith("Asleep") }); log("PROVA como era: $s")
    }

    /** Agora: a proteção do launcher fica, e a TV não troca nem desliga. */
    @Test fun d02_videos_ficam() {
        home(); val s = olha("agora, com os vídeos do launcher", 130); shot("d02-ainda-la", 0); log("PROVA agora: $s")
        assertEquals("sempre acordada, e a proteção entra uma vez", listOf("Awake", "Awake+calmo"), s)
        // Uma tecla volta à tela inicial, e o foco continua onde estava.
        sh("input keyevent 23"); assertTrue("uma tecla acorda", ate(4_000) { MainActivity.current?.resting == false }); Thread.sleep(800); shot("d02-depois")
    }

    /** O segundo relógio da TV, que nem um filme segura: só o assistente o zera. */
    @Test fun d03_segundo_relogio() {
        put("secure attentive_timeout", "50000"); assistente(false); home(); ins.runOnMainSync { hub.events.tryEmit(UiEvent.Calm) }
        val antes = olha("segundo relógio, só pedindo tela acesa", 75); log("PROVA segundo relógio sem o assistente: $antes"); acorda()
        assistente(true); home(); ins.runOnMainSync { hub.events.tryEmit(UiEvent.Calm) }; val s = olha("segundo relógio, com o assistente", 130); shot("d03-ainda-la", 0); log("PROVA segundo relógio com o assistente: $s")
        assertTrue("sem ele, a TV desligou: $antes", antes.any { it.startsWith("Asleep") || it.startsWith("Dozing") })
        assertTrue("com ele, fica acordada: $s", s.all { it.startsWith("Awake") }); assertTrue("e a proteção não sai com o botão do próprio launcher: $s", s.last() == "Awake+calmo")
        // Depois do toque do próprio launcher, a tela inicial ainda responde ao controle.
        sh("input keyevent 23"); assertTrue(ate(4_000) { MainActivity.current?.resting == false }); Thread.sleep(700); shot("d03-depois"); assertTrue("o foco continua na tela inicial", Leitor(ins).foco() != null)
    }

    /** Esta TV tem proteção de tela própria? A emulada sem o Google não tem: aí ela só desliga. */
    private fun sonha(): Boolean {
        val who = listOf("screensaver_components", "screensaver_default_component").map { sh("settings get secure $it").trim() }.firstOrNull { "/" in it }?.substringBefore('/') ?: return false
        return runCatching { app.packageManager.getPackageInfo(who, 0) }.isSuccess.also { log("LEITURA proteção de tela da TV: $who, ${if (it) "instalada" else "não instalada"}") }
    }

    /** Outro aplicativo aberto e parado: no lugar da galeria da TV, entram os vídeos do launcher, e uma tecla devolve o aplicativo. */
    @Test fun d04_por_cima_de_outro() {
        assistente(true); outro(); hub.vigil.hurry = true; val s = olha("outro aplicativo parado", 110); shot("d04-por-cima", 0); log("PROVA por cima de outro aplicativo: $s")
        if (!sonha()) return
        assertTrue("a do launcher tomou o lugar: $s", s.any { it == "Awake+nossa" }); assertEquals("e ficou: $s", "Awake+nossa", s.last()); assertTrue("sem desligar: $s", s.none { it.startsWith("Asleep") })
        sh("input keyevent 23"); assertTrue("a tecla devolve o aplicativo: ${frente()}", ate(6_000) { CalmActivity.now == null && mine in frente() }); shot("d04-de-volta")
        // Desligado nos ajustes, a TV volta a fazer o que fazia.
        conf { it.copy(calmOver = false) }; outro(); val t = olha("desligado nos ajustes", 60); log("PROVA desligado nos ajustes: $t"); assertTrue("a TV segue as regras dela: $t", t.any { it.startsWith("Dreaming") } && t.none { "nossa" in it })
    }

    /** Música tocando: em outro aplicativo e na tela inicial, com e sem o assistente, a TV não desliga. */
    @Test fun d05_musica_com_o_assistente() = musica(true)
    @Test fun d05_musica_sem_o_assistente() = musica(false)
    private fun musica(com: Boolean) {
        run {
            val q = if (com) "com o assistente" else "sem o assistente"; assistente(com)
            hub.vigil.deaf = true; toca(false); outro(); val era = olha("música, como era, $q", 5).let { toca2(); olha("música, como era, $q", 70) }; log("PROVA música, como era, $q: $era"); acorda(); toca(false)
            hub.vigil.deaf = false; hub.vigil.hush(); outro(); toca(true); val s = olha("música em outro aplicativo, $q", 110); shot("d05-outro-${if (com) "com" else "sem"}", 0); log("PROVA música em outro aplicativo, $q: $s")
            assertTrue("$q, a TV não desliga: $s", s.none { it.startsWith("Asleep") || it.startsWith("Dozing") }); acorda()
            conf { it.copy(calmAfter = 0) }; home(); val h = olha("música na tela inicial, sem proteção de tela, $q", 70); log("PROVA música na tela inicial, $q: $h"); assertEquals("$q: $h", listOf("Awake"), h); conf { it.copy(calmAfter = 1) }; toca(false)
            if (com) assertTrue("como era, a TV desligava com a música: $era", era.any { it.startsWith("Asleep") || it.startsWith("Dozing") })
        }
    }
    /** O aviso de que a TV ligou chega tarde numa TV lenta: quem já passou pelo launcher e abriu um aplicativo continua nele. */
    @Test fun d09_a_tv_ligou() {
        assistente(false); home(); outro(); kotlinx.coroutines.runBlocking { com.fglauncher.app.system.BootReceiver.lit(hub) }; Thread.sleep(3_000); assertTrue("o aplicativo continua na frente", !MainActivity.visible && mine in frente())
        home(); kotlinx.coroutines.runBlocking { com.fglauncher.app.system.BootReceiver.lit(hub) }; Thread.sleep(1_500); assertTrue("e o launcher, quando é ele", MainActivity.visible)
    }

    /** Com tempo de sobra entre a proteção de tela da TV e o desligar, como vem de fábrica: a do launcher toma o lugar, e a música segue. */
    @Test fun d08_musica_e_protecao() {
        put("secure sleep_timeout", "100000"); assistente(true); outro(); toca(true); val s = olha("música, com a proteção de tela", 170); shot("d08-musica", 0); log("PROVA música, com a proteção de tela: $s")
        assertTrue("a TV não desliga: $s", s.none { it.startsWith("Asleep") || it.startsWith("Dozing") }); if (sonha()) assertEquals("os vídeos do launcher ficam: $s", "Awake+nossa", s.last())
        assertTrue("e a música continua", som?.playState == AudioTrack.PLAYSTATE_PLAYING); toca(false)
    }
    private fun toca2() { val n = 44_100; som = AudioTrack.Builder().setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(n).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()).setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(n * 2).build().apply { write(ShortArray(n) { 900 }, 0, n); setLoopPoints(0, n, -1); play() } }

    /** O limite de horas: passado ele, sem música e sem ninguém, a TV volta às regras dela e desliga. */
    @Test fun d06_limite() {
        conf { it.copy(calmHours = 1) }; home(); hub.vigil.pretend(50_000); val s = olha("limite de tempo", 130); log("PROVA limite: $s"); assertTrue("segura até o limite e depois deixa a TV descansar: $s", s.first().startsWith("Awake") && s.any { it.startsWith("Asleep") || it.startsWith("Dreaming") })
    }

    /** A proteção de tela do próprio launcher, escolhida nos ajustes da TV, sem o assistente. */
    @Test fun d07_a_nossa_escolhida() {
        assistente(false); val before = sh("settings get secure screensaver_components").trim(); put("secure screensaver_components", "${app.packageName}/com.fglauncher.app.system.Screensaver")
        try { outro(); val s = olha("a nossa, escolhida na TV", 110); shot("d07-nossa", 0); log("PROVA a nossa, escolhida na TV: $s"); assertTrue("entra a do launcher e a TV não desliga: $s", s.none { it.startsWith("Asleep") }) }
        finally { if (before == "null") sh("settings delete secure screensaver_components") else put("secure screensaver_components", before) }
    }
}
