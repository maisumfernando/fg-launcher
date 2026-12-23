package com.fglauncher.app

import android.os.Build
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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

    /** Como a TV fica nos próximos segundos: a demora da linha principal, a memória e os decodificadores presos. */
    private fun watch(name: String, seconds: Int, every: Int = 5) {
        var worst = 0L; val h = android.os.Handler(android.os.Looper.getMainLooper())
        for (s in 1..seconds) {
            val t = SystemClock.uptimeMillis(); val done = java.util.concurrent.CountDownLatch(1); h.post { done.countDown() }; done.await(20, java.util.concurrent.TimeUnit.SECONDS); val d = SystemClock.uptimeMillis() - t; worst = maxOf(worst, d)
            if (s % every == 0) { val m = Debug.MemoryInfo(); Debug.getMemoryInfo(m); log("AEREOS $name ${s}s: linha principal até $worst ms, ${m.totalPss / 1024} MB (gráficos ${m.getMemoryStat("summary.graphics")?.toIntOrNull()?.div(1024)}), decodificadores ${codecs()}, livre ${sh("cat /proc/meminfo").lineSequence().firstOrNull { "MemAvailable" in it }?.filter(Char::isDigit)?.toLong()?.div(1024)} MB, carga ${sh("cat /proc/loadavg").take(14)}"); worst = 0 }
            Thread.sleep((1_000 - d).coerceAtLeast(1))
        }
    }
    private var told = false
    /** Quantos decodificadores a TV diz que este aplicativo está segurando. */
    private fun codecs(): Int {
        val d = sh("dumpsys media.resource_manager"); val n = decodificadores(d); if (n > 0 && !told) { told = true; log("AEREOS recursos: " + d.lines().dropWhile { "Pid: ${android.os.Process.myPid()}" !in it }.take(14).joinToString(" / ") { it.trim() }.take(600)) }; return n
    }

    @Test fun a02_tocar() {
        ins.runOnMainSync { hub.store.edit { it.copy(aerialQuality = "4K") } }; home(); watch("antes", 5)
        sh("dumpsys gfxinfo com.fglauncher.app reset"); ins.runOnMainSync { hub.events.tryEmit(UiEvent.Calm) }; watch("tocando", 40)
        shot("a02-tocando"); log("AEREOS quadros da interface: " + sh("dumpsys gfxinfo com.fglauncher.app").lines().filter { "Total frames" in it || "Janky frames:" in it || "50th" in it || "90th" in it }.joinToString { it.trim() })
        // Sair para outro aplicativo sem fechar o vídeo: nada pode continuar preso na TV.
        ins.runOnMainSync { com.fglauncher.app.ui.tools.ToolsActivity.open(app) }; watch("fora do launcher", 10)
        home(); watch("de volta", 10)
        val t = SystemClock.uptimeMillis(); ins.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK); log("AEREOS a tecla que acorda levou ${SystemClock.uptimeMillis() - t} ms"); watch("depois de acordar", 5); shot("a02-depois")
    }

    /** A compilação que o launcher pede uma vez por versão, vinte segundos depois de ganhar a conexão avançada, junto com o vídeo. */
    @Test fun a03_compilando_junto() {
        ins.runOnMainSync { hub.store.edit { it.copy(aerialQuality = "4K") } }; home(); ins.runOnMainSync { hub.events.tryEmit(UiEvent.Calm) }; Thread.sleep(12_000); val t = SystemClock.uptimeMillis(); var r = ""
        val job = Thread { r = sh("cmd package compile -m speed -f com.fglauncher.app"); log("AEREOS a compilação levou ${SystemClock.uptimeMillis() - t} ms: ${r.trim()}") }.apply { start() }
        watch("compilando", 20); job.join(120_000); ins.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK); Thread.sleep(1_500)
    }

    // ---- As proteções ----

    private val leitor by lazy { Leitor(ins) }
    private fun calm() = ins.runOnMainSync { hub.events.tryEmit(UiEvent.Calm) }
    private fun wake() { val t = SystemClock.uptimeMillis(); ins.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK); val d = SystemClock.uptimeMillis() - t; log("AEREOS a tecla que acorda levou $d ms"); assertTrue("a tela não respondeu ao controle: $d ms", d < 3_000); Thread.sleep(1_500) }
    private fun disk() = java.io.File(app.dataDir, "shared_prefs/videos.xml").let { if (it.exists()) it.readText() else "" }
    /** A tela ainda some por um instante depois da tecla, e o Android grava quando pode: num aparelho lento, isso leva segundos. */
    private fun limpo() = waitFor("a anotação sobrou no disco", 12) { "abrindo" !in disk() }
    private fun waitFor(what: String, limit: Int, ok: () -> Boolean) { repeat(limit * 2) { if (ok()) return; Thread.sleep(500) }; shot("aereos-falha"); throw AssertionError("$what: ${leitor.textos()}") }

    /** A TV parou enquanto um vídeo abria: na volta há uma imagem parada e o motivo, e só o pedido da pessoa tenta de novo. */
    @Test fun b01_depois_de_travar() {
        home(); ins.runOnMainSync { hub.aerial.guard.trust() }
        calm(); waitFor("a anotação não foi para o disco antes de o vídeo abrir", 10) { "abrindo" in disk() }; wake()
        waitFor("a anotação ficou depois de uma saída normal", 5) { "abrindo" !in disk() }
        // Como se a TV tivesse sido desligada na tomada naquele instante.
        runBlocking { hub.aerial.guard.opening("https://exemplo/video.mov") }; ins.runOnMainSync { hub.aerial.guard.reopen() }; assertTrue(hub.aerial.guard.halted.value)
        calm(); waitFor("o motivo não apareceu", 10) { leitor.textos().any { "a TV parou enquanto" in it } }; shot("b01-parada", 1_500); assertEquals("um vídeo abriu mesmo assim", 0, codecs()); assertTrue("abrindo" in disk()); wake()
        ins.runOnMainSync { hub.events.tryEmit(UiEvent.Open(Place.AMBIENT)) }; Thread.sleep(2_500); repeat(2) { ins.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT); Thread.sleep(700) }; shot("b01-aba", 1_500)
        ins.runOnMainSync { hub.aerial.guard.retry() }; assertEquals("a nova tentativa não veio mais leve", 1, hub.aerial.guard.care)
        calm(); waitFor("o vídeo não tocou na nova tentativa", 60) { codecs() == 1 }; waitFor("o vídeo tocou bem e a anotação continuou", 90) { "abrindo" !in disk() }; shot("b01-tocando"); wake(); ins.runOnMainSync { hub.aerial.guard.trust() }; home()
    }

    /** Fora da tela, nenhum decodificador fica preso; e a proteção de tela da TV não abre um segundo vídeo por cima do primeiro. */
    @Test fun b02_um_por_vez() {
        home(); calm(); waitFor("o vídeo não abriu", 60) { codecs() == 1 }
        // Os ajustes da TV abrem como uma faixa ao lado, com o vídeo ainda à vista. Aqui precisa de uma tela inteira por cima.
        ins.runOnMainSync { com.fglauncher.app.ui.tools.ToolsActivity.open(app) }; waitFor("o decodificador ficou preso fora do launcher", 15) { codecs() == 0 }
        ins.runOnMainSync { Actions.home(app, reset = false) }; Thread.sleep(3_000); if (!MainActivity.visible) home()
        calm(); waitFor("o vídeo não voltou", 60) { codecs() == 1 }
        sh("settings put secure screensaver_enabled 1"); sh("settings put secure screensaver_components com.fglauncher.app/com.fglauncher.app.system.Screensaver"); log("AEREOS proteção: ${sh("am start -n com.android.systemui/.Somnambulator").trim().take(160)}")
        var most = 0; repeat(24) { most = maxOf(most, codecs()); Thread.sleep(500) }; shot("b02-protecao"); log("AEREOS com a proteção de tela por cima: até $most decodificador"); assertTrue("dois vídeos ao mesmo tempo", most <= 1)
        ins.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK); Thread.sleep(1_500); ins.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK); home()
    }

    /** O que a TV recusa e o que não chega: em pouco tempo há uma imagem parada, com o motivo, e o controle responde. */
    @Test fun b03_recusado_e_sem_rede() {
        val dir = java.io.File(app.filesDir, "meus-videos").apply { mkdirs() }; val bad = java.io.File(dir, "impossivel.webm")
        // Um vídeo de 8K com quadros sem sentido, que nenhuma TV abre.
        android.media.MediaMuxer(bad.path, android.media.MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM).apply {
            val i = addTrack(MediaFormat.createVideoFormat("video/x-vnd.on2.vp9", 7680, 4320)); start(); val b = java.nio.ByteBuffer.wrap(ByteArray(4_000) { (it * 31).toByte() })
            repeat(300) { n -> writeSampleData(i, b, android.media.MediaCodec.BufferInfo().apply { set(0, 4_000, n * 33_333L, if (n % 30 == 0) 1 else 0) }) }; stop(); release()
        }
        try {
            ins.runOnMainSync { hub.store.edit { it.copy(aerialSources = setOf("mine")) } }; home(); calm(); waitFor("o aviso de vídeo recusado não apareceu", 90) { leitor.textos().any { "não conseguiu abrir os vídeos" in it } }; shot("b03-recusado", 1_000); assertEquals(0, codecs()); wake()
            ins.runOnMainSync { hub.store.edit { it.copy(aerialSources = emptySet(), aerialCustom = "http://10.0.2.2:9/nada.mp4") } }; home(); calm(); waitFor("o aviso de falta de rede não apareceu", 60) { leitor.textos().any { "não chegaram" in it } }; shot("b03-sem-rede", 1_000); wake()
            ins.runOnMainSync { hub.store.edit { it.copy(aerialSources = emptySet(), aerialCustom = "") } }; home(); calm(); waitFor("o aviso de nenhuma coleção não apareceu", 15) { leitor.textos().any { "Nenhuma coleção" in it } }; wake()
        } finally { bad.delete() }
        limpo()
    }

    // ---- As setas ----

    private val reel get() = hub.aerial.reel
    private fun seta(code: Int) { val t = SystemClock.uptimeMillis(); sh("input keyevent $code"); log("AEREOS seta $code em ${SystemClock.uptimeMillis() - t} ms, alvo ${reel.aim.value}") }
    /** Espera o vídeo [n] tocar e devolve quem ele é. */
    private fun tocando(n: Int, limit: Int = 60): String { repeat(limit * 2) { if (reel.shown == n) return reel.at(n).id; Thread.sleep(500) }; shot("aereos-falha"); throw AssertionError("o vídeo $n não tocou, e sim o ${reel.shown}, com alvo ${reel.aim.value}, na tela: ${leitor.textos().take(12)}") }

    /** Espera tocar um vídeo desta faixa da fila. O decodificador do emulador recusa um ou outro, e o launcher então segue na mesma direção. */
    private fun entre(faixa: IntRange): Int { waitFor("nada tocou entre $faixa, e sim o ${reel.shown}, com alvo ${reel.aim.value}", 60) { val v = reel.shown; v != null && v == reel.aim.value && v in faixa }; return reel.shown!! }

    /** Chegou ao vídeo [n], ou ao que vem logo depois, quando o decodificador do emulador recusa um no caminho. */
    private fun chegou(n: Int) = waitFor("o vídeo $n não tocou, e sim o ${reel.shown}", 60) { val v = reel.shown; v != null && v == reel.aim.value && kotlin.math.abs(v - n) <= 5 }

    /** Pelo atalho Proteção de tela: a direita passa, a esquerda volta ao que se acabou de ver, e as outras teclas saem. */
    @Test fun b04_setas_trocam_o_video() {
        fun descansa() = MainActivity.current?.resting == true
        ins.runOnMainSync { hub.store.edit { it.copy(aerialQuality = "1080p") } }; home(); calm(); waitFor("o primeiro vídeo não tocou", 60) { reel.shown != null }
        val n = reel.shown!!; val a = tocando(n); Thread.sleep(3_000)
        seta(KeyEvent.KEYCODE_DPAD_RIGHT); shot("b04-1-passando", 250); assertTrue("saiu da proteção de tela", descansa()); val m1 = entre(n + 1..n + 4); shot("b04-2-seguinte", 2_000); assertTrue("é o mesmo vídeo", a != reel.at(m1).id)
        seta(KeyEvent.KEYCODE_DPAD_LEFT); val v1 = entre(n - 3..m1 - 1); if (v1 == n) assertEquals("não voltou ao que tinha acabado de passar", a, reel.at(v1).id); assertTrue(descansa()); shot("b04-3-anterior", 2_000)
        // Muitas setas seguidas: um vídeo só é aberto, o último, e nunca há dois decodificadores presos.
        var most = 0; var fim = false; val olho = Thread { while (!fim) { most = maxOf(most, codecs()); Thread.sleep(200) } }.apply { start() }
        val antes = reel.opened; repeat(12) { ins.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT); Thread.sleep(110) }; chegou(v1 + 12); log("AEREOS doze setas seguidas: ${reel.opened - antes} aberturas"); assertTrue("abriu demais: ${reel.opened - antes}", reel.opened - antes <= 6)  // Os que o emulador recusa são pulados, e contam.
        // E sem pressa, uma a cada vez que o vídeo mal começou a abrir.
        repeat(10) { ins.sendKeyDownUpSync(if (it < 6) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT); Thread.sleep(900) }; chegou(v1 + 10); assertTrue(descansa())
        fim = true; olho.join(5_000); log("AEREOS no meio das setas: até $most decodificador"); assertTrue("dois vídeos ao mesmo tempo: $most", most <= 1); watch("depois das setas", 5)
        // Antes do primeiro também há o que mostrar.
        val la = reel.aim.value; repeat(la + 1) { ins.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_LEFT); Thread.sleep(60) }
        // Se este não abre no decodificador do emulador, quem voltava continua voltando.
        waitFor("nada tocou antes do primeiro", 60) { (reel.shown ?: 0) < 0 }
        for (k in listOf(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_BACK)) { waitFor("a proteção não abriu", 20) { descansa() }; ins.sendKeyDownUpSync(k); waitFor("a tecla $k não saiu", 6) { !descansa() }; Thread.sleep(800); calm(); Thread.sleep(1_500) }
        // De volta à proteção, a fila continua de onde estava, e a esquerda leva ao último que passou.
        waitFor("o vídeo não voltou", 60) { reel.shown != null }; val m = reel.shown!!; seta(KeyEvent.KEYCODE_DPAD_LEFT); waitFor("a esquerda não levou ao que passou antes", 60) { (reel.shown ?: m) < m }; wake()
        limpo()
    }

    /** Como proteção de tela da TV, que entra sozinha quando ninguém mexe: as mesmas setas, sem a TV acordar. */
    @Test fun b05_setas_na_protecao_da_tv() {
        fun sonha() = "mWakefulness=Dreaming" in sh("dumpsys power")
        ins.runOnMainSync { hub.store.edit { it.copy(aerialQuality = "1080p") } }; home()
        sh("settings put secure screensaver_enabled 1"); sh("settings put secure screensaver_components com.fglauncher.app/com.fglauncher.app.system.Screensaver"); sh("am start -n com.android.systemui/.Somnambulator"); Thread.sleep(3_000); if (!sonha()) log("AEREOS sonhar: " + sh("cmd dreams start-dreaming").take(160))
        // No Android 14 só o computador que testa, como dono da TV, liga a proteção: ali quem confere as setas é tools/inicio_firme.py.
        org.junit.Assume.assumeTrue("o emulador não deixa ligar a proteção daqui", Build.VERSION.SDK_INT < 34 || sonha())
        waitFor("a proteção de tela não entrou", 20) { sonha() }; waitFor("o vídeo da proteção não tocou", 60) { reel.shown != null }; val n = reel.shown!!; val a = reel.at(n).id; Thread.sleep(2_000)
        seta(KeyEvent.KEYCODE_DPAD_RIGHT); shot("b05-1-passando", 250); assertTrue("a TV acordou com a seta", sonha()); val m1 = entre(n + 1..n + 4); assertTrue(a != reel.at(m1).id)
        seta(KeyEvent.KEYCODE_DPAD_LEFT); val v1 = entre(n - 3..m1 - 1); if (v1 == n) assertEquals(a, reel.at(v1).id); shot("b05-2-anterior", 2_000)
        repeat(8) { sh("input keyevent 22") }; chegou(v1 + 8); assertTrue("a TV acordou com as setas", sonha()); assertTrue("decodificadores: ${codecs()}", codecs() <= 1)
        Thread.sleep(12_000); assertTrue("a proteção saiu sozinha", sonha())
        sh("input keyevent 4"); waitFor("Voltar não acordou a TV", 10) { !sonha() }; Thread.sleep(2_000); home(); limpo()
    }
}
