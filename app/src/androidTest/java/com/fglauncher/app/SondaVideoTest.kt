package com.fglauncher.app

import android.os.Build
import android.os.Debug
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.fglauncher.app.files.FileKind
import com.fglauncher.app.ui.PlayerActivity
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.concurrent.thread

/** O que o Android conta a um aplicativo sobre o vídeo que está tocando, com e sem a licença de diagnóstico. Só anota; os textos viram exemplos dos testes de leitura. */
@RunWith(AndroidJUnit4::class)
class SondaVideoTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val app = ins.targetContext.applicationContext
    private fun sh(c: String): String = ParcelFileDescriptor.AutoCloseInputStream(ins.getUiAutomation(android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES).executeShellCommand(c)).bufferedReader().readText()
    private fun log(s: String) = android.util.Log.i("FGTESTE", s)
    private fun dump(service: String, vararg args: String): String {
        val (read, write) = ParcelFileDescriptor.createPipe().let { it[0] to it[1] }
        var text = ""
        val t = thread { text = ParcelFileDescriptor.AutoCloseInputStream(read).bufferedReader().readText() }
        val from = System.nanoTime(); var ok: Any = false
        try { ok = Debug.dumpService(service, write.fileDescriptor, args) } catch (e: Throwable) { ok = e } finally { write.close() }
        t.join(6_000); log("$service ${args.toList()} -> $ok, ${text.length} letras em ${(System.nanoTime() - from) / 1_000_000} ms: ${text.take(160).replace('\n', '|')}")
        return text
    }

    private val erros = ArrayList<String>()
    @Test fun v01_o_que_o_android_conta() {
        val out = File(app.getExternalFilesDir(null), "sonda").apply { deleteRecursively(); mkdirs() }
        // Só com a licença: um serviço que recusa uma vez guarda a recusa até reiniciar, e o que se quer aqui é a resposta.
        for (round in listOf("com")) {
            log("$round: " + sh("pm ${if (round == "com") "grant" else "revoke"} ${app.packageName} android.permission.DUMP") + " tem=" + (app.checkSelfPermission("android.permission.DUMP") == 0)); Thread.sleep(800)
            for (f in File("/sdcard/Movies/sonda").listFiles().orEmpty().sorted().let { if (round == "sem") it.take(1) else it }) {
                ins.runOnMainSync { PlayerActivity.play(app, FileKind.VIDEO, listOf(f.path), 0) }; Thread.sleep(3_000)
                fun keep(name: String, text: String) = File(out, "${Build.VERSION.SDK_INT}-$round-${f.nameWithoutExtension}-$name.txt").writeText(text)
                dump("SurfaceFlinger", "--timestats", "-clear", "-enable"); Thread.sleep(4_000)
                val all = dump("SurfaceFlinger"); keep("sf", all); keep("tempos", dump("SurfaceFlinger", "--timestats", "-dump", "-maxlayers", "8"))
                val list = dump("SurfaceFlinger", "--list"); keep("lista", list)
                list.lines().filter { "SurfaceView" in it }.forEachIndexed { i, n -> keep("latencia$i", n + "\n" + dump("SurfaceFlinger", "--latency", n.trim())) }
                dump("SurfaceFlinger", "--timestats", "-disable")
                keep("recursos", dump("media.resource_manager")); keep("som", dump("media.audio_flinger")); keep("medidas", dump("media.metrics")); keep("audio", dump("audio")); keep("tela", dump("display"))
                keep("sessoes", dump("media_session"))
                // O painel e o aviso, como a pessoa os vê.
                fun photo(name: String) { ins.getUiAutomation(android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES).takeScreenshot()?.let { b -> File(out, "$name.webp").outputStream().use { b.copy(android.graphics.Bitmap.Config.ARGB_8888, false).compress(@Suppress("DEPRECATION") android.graphics.Bitmap.CompressFormat.WEBP, 55, it) } } }
                val hub = Hub.get(app); val tag = "${Build.VERSION.SDK_INT}-${f.nameWithoutExtension}"
                ins.runOnMainSync { hub.nerd.toggle() }; Thread.sleep(6_000); val toca = hub.nerd.now.value.video != null; log("PAINEL $tag aberto=${hub.nerd.open} ${hub.nerd.now.value} | ${hub.nerd.now.value.short()}"); photo("$tag-painel"); ins.runOnMainSync { hub.nerd.close() }
                fun fecha() { ins.runOnMainSync { com.fglauncher.app.remote.Front.now?.takeIf { it is PlayerActivity }?.finish() }; Thread.sleep(1_500) }; fecha()
                // O aviso, contado de quando o vídeo foi pedido até ele aparecer; e o que ele diz enquanto fica.
                ins.runOnMainSync { hub.vigil.hush(); hub.store.edit { it.copy(statsBanner = true) } }; Thread.sleep(600)
                val t0 = android.os.SystemClock.uptimeMillis(); ins.runOnMainSync { PlayerActivity.play(app, FileKind.VIDEO, listOf(f.path), 0) }; fun passou() = android.os.SystemClock.uptimeMillis() - t0
                // Conta-se de quando o som sai: abrir o reprodutor, no emulador, leva o seu próprio tempo.
                val som = app.getSystemService(android.media.AudioManager::class.java); var tocou = -1L
                while (!hub.nerd.telling && passou() < 20_000) { if (tocou < 0 && som.isMusicActive) tocou = passou(); Thread.sleep(40) }; val saiu = passou(); val disse = ArrayList<String>(); photo("$tag-aviso")
                while (hub.nerd.telling && passou() < 40_000) { hub.nerd.now.value.short().joinToString(" ").let { if (it != disse.lastOrNull()) { disse += it } }; Thread.sleep(100) }
                log("AVISO $tag: em $saiu ms, com som desde $tocou, ficou ${passou() - saiu} ms, e disse $disse"); ins.runOnMainSync { hub.store.edit { it.copy(statsBanner = false) } }; fecha()
                // O emulador leva até dois segundos para mostrar o primeiro quadro, e não abre todos os formatos: sem vídeo na tela, o certo é não haver aviso.
                if (!toca) { if (disse.isNotEmpty()) erros += "$tag: aviso sem vídeo" } else if (saiu - tocou.coerceAtLeast(0) > 6_500) erros += "$tag: o aviso levou $saiu ms"
            }
        }
        org.junit.Assert.assertEquals("o aviso sai logo", emptyList<String>(), erros)
    }
}
