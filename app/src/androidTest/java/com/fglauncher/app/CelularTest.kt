package com.fglauncher.app

import android.app.UiAutomation
import android.content.Context
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith

/** A página que o celular abre pelo código QR, num celular emulado com o Chrome: tela cheia, teclado e a saída dela. */
@RunWith(AndroidJUnit4::class)
class CelularTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val app: Context = ins.targetContext
    private val hub by lazy { Hub.get(app) }
    private val ui = UiDevice.getInstance(ins)
    private fun sh(c: String) = ParcelFileDescriptor.AutoCloseInputStream(ins.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES).executeShellCommand(c)).bufferedReader().readText()
    private fun shot(name: String, wait: Long = 900) { Thread.sleep(wait); sh("timeout 20 screencap -p /data/local/tmp/telas/$name.png") }
    private fun log(s: String) = android.util.Log.i("FGTESTE", s)
    /** O navegador troca a página inteira por outra igual, e a peça que se achou deixa de existir antes do toque: acha de novo. */
    private fun clica(texto: String, ms: Long = 5_000): Boolean { for (vez in 1..5) { val r = runCatching { acha(texto, ms)?.click() }; if (r.isSuccess) return r.getOrNull() != null; Thread.sleep(400) }; return false }
    private fun acha(texto: String, ms: Long = 5_000): UiObject2? = ui.wait(Until.findObject(By.textContains(texto)), ms) ?: ui.findObject(By.descContains(texto))
    private fun teclado() = "mInputShown=true" in sh("dumpsys input_method")

    @Test fun c01_tela_cheia() {
        Configurator.getInstance().setWaitForIdleTimeout(0); sh("mkdir -p /data/local/tmp/telas")
        ins.runOnMainSync { hub.store.edit { com.fglauncher.app.core.Config(language = "pt-BR", onboarded = true) }; com.fglauncher.app.core.I18n.load(app, "pt-BR"); hub.phone.key; hub.phone.start() }
        val address = runBlocking { withTimeoutOrNull(10_000) { hub.phone.address.first { it != null } } }!!
        val url = "http://127.0.0.1:" + address.substringAfterLast(':').trimEnd('/') + "/"
        val falhas = ArrayList<String>()
        // O aparelho emulado é lento ao ligar, e o aviso de que a tela inicial dele não responde cobria o Chrome.
        sh("settings put global hide_error_dialogs 1"); sh("pm grant com.android.chrome android.permission.POST_NOTIFICATIONS")
        // Na primeira tela cheia da vida, o Android explica como sair dela, por cima de tudo. Aqui, já foi lido.
        sh("settings put secure immersive_mode_confirmations confirmed")
        fun limpa() { for (b in listOf("Wait", "Close app", "Use without an account", "Accept & continue", "No thanks", "No Thanks", "Got it", "Not now")) ui.findObject(By.text(b))?.let { runCatching { it.click() }; log("tirou da frente: $b"); Thread.sleep(1_200) } }
        fun abre() { sh("am start -W -a android.intent.action.VIEW -d $url com.android.chrome") }
        abre(); shot("c01-0-abrindo", 9_000); log("página: " + runCatching { java.net.URL(url).readText().length }.getOrElse { it.toString() } + ", visitas ${hub.phone.lastVisit.value}, na tela: ${ui.findObjects(By.textContains(" ")).take(12).map { runCatching { it.text }.getOrNull() }}")
        repeat(2) { limpa() }
        val veio = acha("Falando com a TV", 30_000) ?: acha("Controle", 2_000); shot("c01-1-chegada"); assertNotNull("a página abriu no Chrome", veio)
        if (acha("Use em tela cheia") == null) falhas += "não ofereceu a tela cheia"
        // Aceitar.
        ui.findObjects(By.text("Tela cheia")).lastOrNull()?.click(); val foi = acha("Sair da tela cheia") != null; shot("c01-2-cheia", 1_500); if (!foi) falhas += "não entrou na tela cheia"
        log("barra do Chrome à vista: ${ui.hasObject(By.res("com.android.chrome:id/url_bar"))}"); if (ui.hasObject(By.res("com.android.chrome:id/url_bar"))) falhas += "a barra continua"
        // O teclado, dentro da tela cheia: o campo precisa ficar à vista.
        // O Chrome em inglês às vezes oferece traduzir, numa barra que tapa os botões de baixo da página.
        repeat(3) { if (ui.hasObject(By.text("Portuguese"))) { ui.findObject(By.desc("Close"))?.click(); log("fechou a oferta de tradução"); Thread.sleep(900) } }
        clica("Digitar"); Thread.sleep(700); shot("c01-3-digitar", 300); for (vez in 1..4) if (runCatching { ui.findObject(By.clazz("android.widget.EditText"))!!.click() }.isSuccess) break else Thread.sleep(600); Thread.sleep(2_000); val aberto = teclado(); shot("c01-4-teclado", 0)
        val altura = sh("dumpsys window InputMethod").let { d -> Regex("mGivenContentInsets=\\[\\d+,(\\d+)\\]").find(d)?.groupValues?.get(1) ?: "?" }
        log("teclado aberto=$aberto, campo em ${runCatching { ui.findObject(By.clazz("android.widget.EditText"))?.visibleBounds }.getOrNull()}, tela ${ui.displayWidth}x${ui.displayHeight}, teclado a partir de $altura, tela cheia ainda: ${ui.hasObject(By.textContains("Sair da tela cheia"))}"); if (!aberto) falhas += "teclado não abriu"
        sh("input text pao"); Thread.sleep(600); shot("c01-5-digitado", 0); if (acha("pao", 4_000) == null) falhas += "não digitou"
        sh("input keyevent 4"); Thread.sleep(900); log("depois do Voltar: teclado=${teclado()}, cheia=${ui.hasObject(By.textContains("Sair da tela cheia"))}"); shot("c01-6-teclado-fechado", 0)
        // Um campo no fim de uma página comprida.
        clica("Câmeras"); Thread.sleep(1_200); for (vez in 1..4) if (runCatching { val baixo = ui.findObjects(By.clazz("android.widget.EditText")).filter { it.visibleBounds.bottom < ui.displayHeight * 0.92 }.maxByOrNull { it.visibleBounds.bottom }; log("campo de baixo antes: ${baixo?.visibleBounds}"); baixo!!.click() }.isSuccess) break else Thread.sleep(600); Thread.sleep(2_500); shot("c01-7-campo-de-baixo", 0)
        fun comLetra() = runCatching { ui.findObjects(By.clazz("android.widget.EditText")).firstOrNull { it.isFocused }?.visibleBounds }.getOrNull()
        var la = comLetra(); for (i in 1..12) { if (la != null) break; Thread.sleep(500); la = comLetra() }  // o Chrome conta a novidade ao leitor de tela com atraso
        log("campo de baixo com o teclado: $la, teclado=${teclado()}"); if (altura.toIntOrNull()?.let { la.let { r -> r == null || r.bottom > it } } == true) falhas += "o teclado cobriu o campo de baixo: $la"
        if (teclado()) { sh("input keyevent 4"); Thread.sleep(900) }
        // Sair pelo gesto de voltar e pelo botão.
        clica("Controle"); Thread.sleep(400); sh("input keyevent 4"); Thread.sleep(1_200); val saiu = !ui.hasObject(By.textContains("Sair da tela cheia")); shot("c01-8-saiu", 0); log("Voltar tira da tela cheia: $saiu")
        // Voltar à página: basta tocar.
        sh("input keyevent 3"); Thread.sleep(1_000); abre(); Thread.sleep(2_500); shot("c01-9-de-volta", 0); val lembra = acha("Toque na tela para voltar", 3_000) != null; log("lembra e oferece: $lembra"); if (!lembra) falhas += "não ofereceu voltar"
        if (!clica("Controle")) error("a página sumiu"); if (acha("Sair da tela cheia") == null) falhas += "um toque não voltou à tela cheia"; shot("c01-10-voltou", 1_200)
        clica("Sair da tela cheia"); Thread.sleep(1_200); shot("c01-11-botao-de-sair", 0); if (ui.hasObject(By.textContains("Sair da tela cheia"))) falhas += "o botão não tirou da tela cheia"
        // O Chrome grava a escolha ao sair da frente, como quando a pessoa fecha o navegador.
        sh("input keyevent 3"); Thread.sleep(12_000); sh("am force-stop com.android.chrome"); abre(); acha("Falando com a TV", 20_000); Thread.sleep(1_500); if (ui.hasObject(By.textContains("Use em tela cheia")) || ui.hasObject(By.textContains("Toque na tela para voltar"))) falhas += "insistiu depois de a pessoa sair pelo botão"; if (acha("Tela cheia") == null) falhas += "o botão sumiu"; shot("c01-12-recusado", 0)
        assertEquals("tela cheia no celular", emptyList<String>(), falhas)
    }

    // ---- O celular como trackpad ----

    /** Vários dedos ao mesmo tempo, cada um de um ponto a outro, do jeito que a tela os entrega. */
    private fun dedos(vararg caminhos: List<Float>, passos: Int = 14, segura: Long = 0) {
        val t0 = android.os.SystemClock.uptimeMillis(); val auto = ins.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        val quem = Array(caminhos.size) { android.view.MotionEvent.PointerProperties().apply { id = it; toolType = android.view.MotionEvent.TOOL_TYPE_FINGER } }
        fun manda(acao: Int, quantos: Int, f: Float) {
            val onde = Array(quantos) { n -> android.view.MotionEvent.PointerCoords().apply { val c = caminhos[n]; x = c[0] + (c[2] - c[0]) * f; y = c[1] + (c[3] - c[1]) * f; pressure = 1f; size = 1f } }
            val e = android.view.MotionEvent.obtain(t0, android.os.SystemClock.uptimeMillis(), acao, quantos, quem.copyOf(quantos).requireNoNulls(), onde, 0, 0, 1f, 1f, 0, 0, android.view.InputDevice.SOURCE_TOUCHSCREEN, 0)
            auto.injectInputEvent(e, true); e.recycle()
        }
        for (n in caminhos.indices) manda(if (n == 0) android.view.MotionEvent.ACTION_DOWN else android.view.MotionEvent.ACTION_POINTER_DOWN or (n shl android.view.MotionEvent.ACTION_POINTER_INDEX_SHIFT), n + 1, 0f)
        if (segura > 0) Thread.sleep(segura)
        if (passos > 0) for (p in 1..passos) { manda(android.view.MotionEvent.ACTION_MOVE, caminhos.size, p / passos.toFloat()); Thread.sleep(12) }
        for (n in caminhos.indices.reversed()) manda(if (n == 0) android.view.MotionEvent.ACTION_UP else android.view.MotionEvent.ACTION_POINTER_UP or (n shl android.view.MotionEvent.ACTION_POINTER_INDEX_SHIFT), n + 1, 1f)
    }

    @Test fun c02_trackpad() {
        Configurator.getInstance().setWaitForIdleTimeout(0); sh("mkdir -p /data/local/tmp/telas")
        ins.runOnMainSync { hub.store.edit { com.fglauncher.app.core.Config(language = "pt-BR", onboarded = true) }; com.fglauncher.app.core.I18n.load(app, "pt-BR"); hub.phone.key; hub.phone.start() }
        val address = runBlocking { withTimeoutOrNull(10_000) { hub.phone.address.first { it != null } } }!!
        val url = "http://127.0.0.1:" + address.substringAfterLast(':').trimEnd('/') + "/#trackpad"
        val falhas = ArrayList<String>(); val chegou = java.util.concurrent.CopyOnWriteArrayList<String>(); hub.phone.pad.heard = { if (it != "p") chegou += it }
        sh("settings put global hide_error_dialogs 1"); sh("pm grant com.android.chrome android.permission.POST_NOTIFICATIONS"); sh("settings put secure immersive_mode_confirmations confirmed")
        sh("am force-stop com.android.chrome"); sh("am start -W -a android.intent.action.VIEW -d $url com.android.chrome"); Thread.sleep(7_000)
        repeat(3) { for (b in listOf("Wait", "Close app", "Use without an account", "Accept & continue", "No thanks", "No Thanks", "Got it", "Not now")) ui.findObject(By.text(b))?.let { runCatching { it.click() }; Thread.sleep(1_200) } }
        acha("Um dedo move", 30_000).let { if (it == null) shot("c02-0-falha"); assertNotNull("a página abriu no trackpad", it) }; shot("c02-1-trackpad")
        ui.findObjects(By.text("Tela cheia")).lastOrNull()?.click(); Thread.sleep(1_600); shot("c02-2-cheia")
        val espera = runBlocking { withTimeoutOrNull(8_000) { hub.phone.pad.on.first { it } } }; if (espera == null) falhas += "a linha com a TV não abriu"
        val area = acha("Um dedo move")?.parent?.visibleBounds ?: android.graphics.Rect(0, 300, ui.displayWidth, ui.displayHeight / 2); val x = area.exactCenterX(); val y = area.exactCenterY(); log("superfície $area")
        fun confere(nome: String, ms: Long = 900, faz: () -> Unit, certo: (List<String>) -> Boolean) { chegou.clear(); faz(); Thread.sleep(ms); val l = chegou.toList(); log("GESTO $nome: ${l.size} comandos, ${l.take(4)} … ${l.takeLast(2)}"); if (!certo(l)) falhas += "$nome: ${l.take(6)}" }
        confere("mover", faz = { dedos(listOf(x - 200, y, x + 200, y + 60)) }) { l -> l.size > 1 && l.all { it.startsWith("m,") } && l.sumOf { it.split(',')[1].toDouble() } > 40 }
        confere("toque", faz = { dedos(listOf(x, y, x, y), passos = 0) }) { it == listOf("c,1") }
        confere("dois toques", faz = { dedos(listOf(x, y, x, y), passos = 0); Thread.sleep(60); dedos(listOf(x, y, x, y), passos = 0) }) { it == listOf("c,1", "c,1") }
        confere("toque e arrasta", faz = { dedos(listOf(x, y, x, y), passos = 0); Thread.sleep(60); dedos(listOf(x - 100, y, x + 160, y)) }) { l -> l.firstOrNull() == "c,1" && "d" in l && l.last() == "u" && l.any { it.startsWith("m,") } }
        confere("segurar", faz = { dedos(listOf(x, y, x, y), passos = 0, segura = 800) }) { it == listOf("c,2") }
        confere("rolar", 1_500, { dedos(listOf(x - 90, y + 150, x - 90, y - 150), listOf(x + 90, y + 150, x + 90, y - 150)) }) { l -> l.size > 3 && l.all { it.startsWith("s,") } }
        confere("toque com dois", faz = { dedos(listOf(x - 90, y, x - 90, y), listOf(x + 90, y, x + 90, y), passos = 0) }) { it == listOf("c,2") }
        confere("pinça abre", faz = { dedos(listOf(x - 60, y, x - 260, y), listOf(x + 60, y, x + 260, y)) }) { l -> l.firstOrNull() == "z,0,1" && l.last() == "z,2,1" && l.filter { it.startsWith("z,1") }.fold(1.0) { a, m -> a * m.split(',')[2].toDouble() } > 1.8 }
        confere("pinça fecha", faz = { dedos(listOf(x - 260, y, x - 60, y), listOf(x + 260, y, x + 60, y)) }) { l -> l.firstOrNull() == "z,0,1" && l.filter { it.startsWith("z,1") }.fold(1.0) { a, m -> a * m.split(',')[2].toDouble() } < 0.6 }
        for ((nome, dx, dy) in listOf(Triple("up", 0f, -220f), Triple("down", 0f, 220f), Triple("left", -220f, 0f), Triple("right", 220f, 0f))) confere("três dedos $nome", faz = { dedos(*Array(3) { val px = x - 160 + it * 160; listOf(px, y, px + dx, y + dy) }) }) { it == listOf("g,$nome") }
        val zoom = ui.wait(androidx.test.uiautomator.Until.findObject(By.textContains("Botão direito")), 8_000)?.visibleBounds; log("a página não aumentou: botão em $zoom, tela ${ui.displayWidth}")
        if (zoom == null || zoom.right > ui.displayWidth || zoom.width() > ui.displayWidth / 2) falhas += "a pinça mexeu na página"
        confere("botão direito", faz = { ui.findObject(By.textContains("Botão direito"))?.click() }) { "c,2" in it }
        shot("c02-3-depois", 200)
        ui.findObject(By.text("Gestos"))?.click(); shot("c02-4-gestos"); acha("Entendi")?.let { b -> if (b.visibleBounds.bottom > ui.displayHeight) ui.swipe(ui.displayWidth / 2, ui.displayHeight * 3 / 4, ui.displayWidth / 2, ui.displayHeight / 4, 20); clica("Entendi") }; Thread.sleep(500)
        ui.findObject(By.text("Teclado"))?.click(); Thread.sleep(2_000); if (!teclado()) falhas += "o teclado do celular não abriu"; shot("c02-5-teclado", 300)
        confere("escrever", 1_500, { sh("input text casa") }) { l -> l.filter { it.startsWith("t,") }.joinToString("") { it.drop(2) } == "casa" || l.any { it == "t,casa" } }
        confere("apagar", faz = { sh("input keyevent 67") }) { l -> l == listOf("b,1") }
        confere("copiar", faz = { clica("Copiar", 1_500) }) { l -> l.any { it.startsWith("k,31,12288") } }
        shot("c02-6-escrito", 200); sh("input keyevent 4"); Thread.sleep(800); clica("Fechar", 1_500); Thread.sleep(500)
        ui.setOrientationLeft(); shot("c02-7-deitado", 2_200); ui.setOrientationNatural(); Thread.sleep(1_500)
        // Um tablet, na mesma página.
        sh("wm size 1600x2560"); sh("wm density 320"); Thread.sleep(3_500); shot("c02-8-tablet", 500); sh("wm size reset"); sh("wm density reset"); Thread.sleep(1_500)
        hub.phone.pad.heard = null; sh("am force-stop com.android.chrome"); assertEquals("trackpad", emptyList<String>(), falhas)
    }

    /** A página tem de funcionar em cada idioma: o trackpad só abre a linha com a TV se o programa dela rodar inteiro. */
    @Test fun c03_em_cada_idioma() {
        Configurator.getInstance().setWaitForIdleTimeout(0); sh("mkdir -p /data/local/tmp/telas"); ins.runOnMainSync { hub.phone.key; hub.phone.start() }
        val address = runBlocking { withTimeoutOrNull(10_000) { hub.phone.address.first { it != null } } }!!; val url = "http://127.0.0.1:" + address.substringAfterLast(':').trimEnd('/') + "/"
        sh("settings put global hide_error_dialogs 1"); sh("pm grant com.android.chrome android.permission.POST_NOTIFICATIONS"); sh("settings put secure immersive_mode_confirmations confirmed")
        val falhas = ArrayList<String>(); val idiomas = com.fglauncher.app.core.I18n.available(app).map { it.tag }
        for ((i, tag) in idiomas.withIndex()) {
            ins.runOnMainSync { hub.store.edit { it.copy(language = tag, onboarded = true) }; com.fglauncher.app.core.I18n.load(app, tag) }
            var foi = false
            for (vez in 1..2) {
                sh("am force-stop com.android.chrome"); runBlocking { withTimeoutOrNull(6_000) { hub.phone.pad.on.first { !it } } }
                sh("am start -W -a android.intent.action.VIEW -d $url#trackpad com.android.chrome"); val ate = System.currentTimeMillis() + if (i == 0) 40_000 else 14_000
                while (!hub.phone.pad.on.value && System.currentTimeMillis() < ate) { Thread.sleep(300); if (i == 0) for (b in listOf("Wait", "Close app", "Use without an account", "Accept & continue", "No thanks", "No Thanks", "Got it", "Not now")) ui.findObject(By.text(b))?.let { runCatching { it.click() } } }
                foi = hub.phone.pad.on.value; if (foi) break
            }
            log("IDIOMA $tag: ${if (foi) "a página fala com a TV" else "PARADA"}"); if (!foi) falhas += tag; if (!foi || tag in listOf("en-US", "ar", "tr-TR")) shot("c03-$tag", 600)
        }
        ins.runOnMainSync { hub.store.edit { it.copy(language = "pt-BR") }; com.fglauncher.app.core.I18n.load(app, "pt-BR") }; sh("am force-stop com.android.chrome"); assertEquals("a página parou nestes idiomas", emptyList<String>(), falhas)
    }
}
