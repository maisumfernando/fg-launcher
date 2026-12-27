package com.fglauncher.app

import android.content.Intent
import android.os.ParcelFileDescriptor
import android.view.KeyEvent
import androidx.compose.runtime.Composable
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.Configurator
import com.fglauncher.app.TelasTest.Companion.apps
import com.fglauncher.app.TelasTest.Companion.covers
import com.fglauncher.app.TelasTest.Companion.inputs
import com.fglauncher.app.TelasTest.Companion.start
import com.fglauncher.app.core.Config
import com.fglauncher.app.core.I18n
import com.fglauncher.app.system.Original
import com.fglauncher.app.ui.CopiesSheet
import com.fglauncher.app.ui.NewsSheet
import com.fglauncher.app.ui.OriginalSheet
import com.fglauncher.app.ui.StatsSheet
import com.fglauncher.app.ui.UpdateSheet
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/** As telas que a 1.7 trouxe, no português e nos idiomas de palavra comprida e de escrita da direita para a esquerda. Cada foto confere letra cortada. */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class SeteTelasTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val app = ins.targetContext.applicationContext
    private val hub get() = Hub.get(app)
    private fun sh(c: String): String = ParcelFileDescriptor.AutoCloseInputStream(ins.getUiAutomation(android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES).executeShellCommand(c)).bufferedReader().readText()
    private val cut = ArrayList<String>()
    private fun shot(name: String, wait: Long = 1_100) { Thread.sleep(wait); sh("timeout 20 screencap -p /data/local/tmp/telas/$name.png"); runCatching { Leitor(ins).cortados() }.getOrDefault(emptyList()).forEach { cut += "$name: $it" } }
    private fun key(vararg codes: Int, gap: Long = 300) = codes.forEach { sh("input keyevent $it"); Thread.sleep(gap) }
    private fun conf(change: (Config) -> Config) { ins.runOnMainSync { hub.store.edit(change) }; Thread.sleep(300) }
    private fun home() { ins.runOnMainSync { app.startActivity(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)) }; repeat(40) { if (!MainActivity.visible) Thread.sleep(150) }; Thread.sleep(900) }
    private fun settings(id: String) { com.fglauncher.app.ui.settings.openAt.value = id; ins.runOnMainSync { hub.pending.value = Place.SETTINGS }; Thread.sleep(1_500) }
    private fun sheet(name: String, what: @Composable (() -> Unit) -> Unit) { ins.runOnMainSync { hub.events.tryEmit(UiEvent.Show(what)) }; shot(name, 1_600); key(back, gap = 600) }
    private val up = KeyEvent.KEYCODE_DPAD_UP; private val down = KeyEvent.KEYCODE_DPAD_DOWN; private val left = KeyEvent.KEYCODE_DPAD_LEFT; private val right = KeyEvent.KEYCODE_DPAD_RIGHT
    private val ok = KeyEvent.KEYCODE_DPAD_CENTER; private val back = KeyEvent.KEYCODE_BACK

    @Before fun ready() { Configurator.getInstance().setWaitForIdleTimeout(0); sh("mkdir -p /data/local/tmp/telas"); ins.runOnMainSync { hub.apps.demo(apps, covers, inputs) }; conf { start } }
    @org.junit.After fun letters() { ins.runOnMainSync { I18n.load(app, "pt-BR") }; org.junit.Assert.assertEquals("nenhuma letra cortada", emptyList<String>(), cut.take(12)) }

    private fun walk(lang: String) {
        val dir = if (lang == "ar") left else right
        ins.runOnMainSync { I18n.load(app, lang) }; conf { start.copy(language = lang) }; home()
        for (id in listOf("mouse", "imagem", "sistema", "versao", "inicio", "papel")) { settings(id); key(dir); shot("70-$lang-$id"); repeat(3) { key(down, down, down); shot("70-$lang-$id-${it + 1}", 600) }; key(back, back, gap = 500) }
        home()
        sheet("71-$lang-estatisticas") { StatsSheet(hub, it) }; sheet("71-$lang-som") { OriginalSheet(hub, Original.Menu.SOUND, it) }; sheet("71-$lang-atualizar") { UpdateSheet(hub, it) }
        sheet("71-$lang-novidades") { NewsSheet(hub, it) }; sheet("71-$lang-copias") { CopiesSheet(hub, it) }
        home(); key(up); sh("input keyevent --longpress $ok"); shot("72-$lang-arrumar", 1_800); key(ok); shot("72-$lang-botao"); key(back)
    }

    @Test fun s01_portugues() = walk("pt-BR")
    @Test fun s02_alemao() = walk("de-DE")
    @Test fun s03_arabe() = walk("ar")
    @Test fun s04_outros() = listOf("ru-RU", "ja-JP", "tr-TR").forEach(::walk)

    /** O painel de fábrica e o Bluetooth, com aparelhos de mentira: a TV emulada não tem nenhum. */
    @Test fun s05_painel() = try { for (lang in listOf("pt-BR", "de-DE", "ar", "ja-JP", "ru-RU", "hi-IN")) {
        val fones = listOf(com.fglauncher.app.system.Gadget("a", "WH-1000XM4", com.fglauncher.app.system.Gadget.Kind.SOUND, true, true, 80), com.fglauncher.app.system.Gadget("b", "Caixa da sala", com.fglauncher.app.system.Gadget.Kind.SOUND, true), com.fglauncher.app.system.Gadget("c", "DualSense Wireless Controller", com.fglauncher.app.system.Gadget.Kind.GAME, true), com.fglauncher.app.system.Gadget("d", "Galaxy Buds2 Pro", com.fglauncher.app.system.Gadget.Kind.SOUND, false))
        ins.runOnMainSync { I18n.load(app, lang); hub.blue.staged = emptyList() }; conf { start.copy(language = lang) }; home()
        ins.runOnMainSync { hub.events.tryEmit(UiEvent.Open(Place.CENTRAL)) }; shot("73-$lang-painel", 1_800); key(ok); shot("73-$lang-bluetooth-vazio", 2_600); key(back, back, gap = 600)
        ins.runOnMainSync { hub.blue.staged = fones; hub.events.tryEmit(UiEvent.Open(Place.CENTRAL)) }; shot("73-$lang-painel-fone", 1_800); repeat(7) { key(down, gap = 160) }; shot("73-$lang-painel-fim", 700); repeat(8) { key(KeyEvent.KEYCODE_DPAD_UP, gap = 160) }; key(down, ok); shot("73-$lang-bluetooth", 1_500)
        key(ok); shot("73-$lang-bluetooth-menu", 900); key(back, down, ok, gap = 500); shot("73-$lang-bluetooth-trocando", 100); Thread.sleep(1_500); shot("73-$lang-bluetooth-trocado", 300); key(back, back)
        conf { it.copy(glass = 45) }; ins.runOnMainSync { hub.events.tryEmit(UiEvent.Open(Place.CENTRAL)) }; shot("73-$lang-painel-vidro", 1_800); key(back)
    } } finally { ins.runOnMainSync { hub.blue.staged = null } }
}
