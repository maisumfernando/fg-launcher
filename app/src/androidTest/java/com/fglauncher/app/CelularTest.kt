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
        acha("Digitar")?.click(); Thread.sleep(700); shot("c01-3-digitar", 300); for (vez in 1..4) if (runCatching { ui.findObject(By.clazz("android.widget.EditText"))!!.click() }.isSuccess) break else Thread.sleep(600); Thread.sleep(2_000); val aberto = teclado(); shot("c01-4-teclado", 0)
        val altura = sh("dumpsys window InputMethod").let { d -> Regex("mGivenContentInsets=\\[\\d+,(\\d+)\\]").find(d)?.groupValues?.get(1) ?: "?" }
        log("teclado aberto=$aberto, campo em ${runCatching { ui.findObject(By.clazz("android.widget.EditText"))?.visibleBounds }.getOrNull()}, tela ${ui.displayWidth}x${ui.displayHeight}, teclado a partir de $altura, tela cheia ainda: ${ui.hasObject(By.textContains("Sair da tela cheia"))}"); if (!aberto) falhas += "teclado não abriu"
        sh("input text pao"); Thread.sleep(600); shot("c01-5-digitado", 0); if (acha("pao", 4_000) == null) falhas += "não digitou"
        sh("input keyevent 4"); Thread.sleep(900); log("depois do Voltar: teclado=${teclado()}, cheia=${ui.hasObject(By.textContains("Sair da tela cheia"))}"); shot("c01-6-teclado-fechado", 0)
        // Um campo no fim de uma página comprida.
        acha("Câmeras")?.click(); Thread.sleep(1_200); for (vez in 1..4) if (runCatching { val baixo = ui.findObjects(By.clazz("android.widget.EditText")).filter { it.visibleBounds.bottom < ui.displayHeight * 0.92 }.maxByOrNull { it.visibleBounds.bottom }; log("campo de baixo antes: ${baixo?.visibleBounds}"); baixo!!.click() }.isSuccess) break else Thread.sleep(600); Thread.sleep(2_500); shot("c01-7-campo-de-baixo", 0)
        fun comLetra() = runCatching { ui.findObjects(By.clazz("android.widget.EditText")).firstOrNull { it.isFocused }?.visibleBounds }.getOrNull()
        var la = comLetra(); for (i in 1..12) { if (la != null) break; Thread.sleep(500); la = comLetra() }  // o Chrome conta a novidade ao leitor de tela com atraso
        log("campo de baixo com o teclado: $la, teclado=${teclado()}"); if (altura.toIntOrNull()?.let { la.let { r -> r == null || r.bottom > it } } == true) falhas += "o teclado cobriu o campo de baixo: $la"
        if (teclado()) { sh("input keyevent 4"); Thread.sleep(900) }
        // Sair pelo gesto de voltar e pelo botão.
        acha("Controle")?.click(); Thread.sleep(400); sh("input keyevent 4"); Thread.sleep(1_200); val saiu = !ui.hasObject(By.textContains("Sair da tela cheia")); shot("c01-8-saiu", 0); log("Voltar tira da tela cheia: $saiu")
        // Voltar à página: basta tocar.
        sh("input keyevent 3"); Thread.sleep(1_000); abre(); Thread.sleep(2_500); shot("c01-9-de-volta", 0); val lembra = acha("Toque na tela para voltar", 3_000) != null; log("lembra e oferece: $lembra"); if (!lembra) falhas += "não ofereceu voltar"
        (acha("Controle") ?: error("a página sumiu")).click(); if (acha("Sair da tela cheia") == null) falhas += "um toque não voltou à tela cheia"; shot("c01-10-voltou", 1_200)
        acha("Sair da tela cheia")?.click(); Thread.sleep(1_200); shot("c01-11-botao-de-sair", 0); if (ui.hasObject(By.textContains("Sair da tela cheia"))) falhas += "o botão não tirou da tela cheia"
        // O Chrome grava a escolha ao sair da frente, como quando a pessoa fecha o navegador.
        sh("input keyevent 3"); Thread.sleep(4_000); sh("am force-stop com.android.chrome"); abre(); acha("Falando com a TV", 20_000); Thread.sleep(1_500); if (ui.hasObject(By.textContains("Use em tela cheia")) || ui.hasObject(By.textContains("Toque na tela para voltar"))) falhas += "insistiu depois de a pessoa sair pelo botão"; if (acha("Tela cheia") == null) falhas += "o botão sumiu"; shot("c01-12-recusado", 0)
        assertEquals("tela cheia no celular", emptyList<String>(), falhas)
    }
}
