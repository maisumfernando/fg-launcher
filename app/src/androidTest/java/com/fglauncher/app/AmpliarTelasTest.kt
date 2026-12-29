package com.fglauncher.app

import android.content.Intent
import android.graphics.Bitmap
import android.os.ParcelFileDescriptor
import android.view.KeyEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.UiDevice
import com.fglauncher.app.TelasTest.Companion.apps
import com.fglauncher.app.TelasTest.Companion.covers
import com.fglauncher.app.TelasTest.Companion.inputs
import com.fglauncher.app.TelasTest.Companion.start
import com.fglauncher.app.core.AmbientKind
import com.fglauncher.app.core.ButtonRule
import com.fglauncher.app.core.Config
import com.fglauncher.app.core.Press
import com.fglauncher.app.system.HelperService
import com.fglauncher.app.system.Zoom
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import kotlin.math.abs

/**
 * A ampliação da tela, com um controle de verdade: os botões passam pelo assistente. O que se vê é conferido pela imagem da tela, comparada com a de antes,
 * e não só pelo que o launcher diz de si.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class AmpliarTelasTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val app = ins.targetContext.applicationContext
    private val hub get() = Hub.get(app)
    private val eyes by lazy { Leitor(ins) }
    private val ui by lazy { UiDevice.getInstance(ins) }
    private val auto get() = ins.getUiAutomation(android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
    private fun sh(c: String): String = ParcelFileDescriptor.AutoCloseInputStream(auto.executeShellCommand(c)).bufferedReader().readText()
    private fun log(s: String) { android.util.Log.i("FGTESTE", s) }
    private fun shot(name: String, wait: Long = 500) { Thread.sleep(wait); sh("timeout 20 screencap -p /data/local/tmp/telas/$name.png") }
    private fun conf(change: (Config) -> Config) { ins.runOnMainSync { hub.store.edit(change) }; Thread.sleep(300) }
    private fun home() { ins.runOnMainSync { app.startActivity(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)) }; repeat(40) { if (!MainActivity.visible) Thread.sleep(150) }; Thread.sleep(1_200) }
    private fun frente() = sh("dumpsys activity activities").lineSequence().firstOrNull { "topResumedActivity" in it || "mResumedActivity" in it || "ResumedActivity:" in it }?.substringAfter("u0 ")?.substringBefore(' ').orEmpty()
    private val up = KeyEvent.KEYCODE_DPAD_UP; private val down = KeyEvent.KEYCODE_DPAD_DOWN; private val left = KeyEvent.KEYCODE_DPAD_LEFT; private val right = KeyEvent.KEYCODE_DPAD_RIGHT
    private val ok = KeyEvent.KEYCODE_DPAD_CENTER; private val back = KeyEvent.KEYCODE_BACK; private val casa = KeyEvent.KEYCODE_HOME; private val lupa = KeyEvent.KEYCODE_PROG_RED
    private val z get() = HelperService.instance!!.zoom
    private val w get() = app.resources.displayMetrics.widthPixels.toFloat(); private val h get() = app.resources.displayMetrics.heightPixels.toFloat()

    @Before fun ready() {
        Configurator.getInstance().setWaitForIdleTimeout(0).setUiAutomationFlags(android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES); sh("mkdir -p /data/local/tmp/telas"); ins.runOnMainSync { hub.apps.demo(apps, covers, inputs) }
        conf { start.copy(ambient = AmbientKind.PLAIN, glass = 0, calmAfter = 0, homeGuard = true, panelOpens = 9, buttons = listOf(ButtonRule(lupa, Press.SHORT, "zoom"))) }
        sh("appops set ${app.packageName} ACCESS_RESTRICTED_SETTINGS allow"); sh("pm grant ${app.packageName} android.permission.WRITE_SECURE_SETTINGS"); sh("appops set ${app.packageName} SYSTEM_ALERT_WINDOW allow")
        sh("settings put secure enabled_accessibility_services ${app.packageName}/com.fglauncher.app.system.HelperService"); sh("settings put secure accessibility_enabled 1")
        assertTrue("assistente ligado", eyes.espera(9_000) { HelperService.instance != null }); ins.runOnMainSync { hub.tv.refresh(); z.stop() }; Thread.sleep(700)
    }
    @org.junit.After fun sai() { ins.runOnMainSync { HelperService.instance?.zoom?.stop() }; Thread.sleep(500) }

    /** A tela agora, pequena, em cinza: basta para dizer se uma é um pedaço da outra. */
    private fun imagem(): Bitmap = auto.takeScreenshot()!!.copy(Bitmap.Config.ARGB_8888, false)
    private fun cinza(b: Bitmap, l: Float, t: Float, r: Float, d: Float): IntArray {
        val k = b.width / w; val x = (l * k).toInt().coerceIn(0, b.width - 2); val y = (t * k).toInt().coerceIn(0, b.height - 2)
        val c = Bitmap.createBitmap(b, x, y, ((r - l) * k).toInt().coerceIn(1, b.width - x), ((d - t) * k).toInt().coerceIn(1, b.height - y)); val s = Bitmap.createScaledBitmap(c, 96, 54, true)
        return IntArray(96 * 54).also { s.getPixels(it, 0, 96, 0, 0, 96, 54) }.map { p -> ((p shr 16 and 255) * 3 + (p shr 8 and 255) * 6 + (p and 255)) / 10 }.toIntArray()
    }
    /** A diferença média entre o pedaço que devia estar ampliado e o que está na tela, só na parte de cima, onde a placa nunca fica. */
    /** A TV simulada leva segundos para chegar ao tamanho pedido: mede até a imagem assentar. */
    private fun erro(antes: Bitmap): Float { var e = 255f; repeat(9) { e = agora(antes); if (e < 8f) return e }; return e }
    private fun agora(antes: Bitmap, s: Float = z.size): Float {
        Thread.sleep(700); val (x, y) = centro(); val l = x - w / 2 / s; val t = y - h / 2 / s
        val a = cinza(antes, l, t, l + w / s, t + h / s * 0.6f); val b = cinza(imagem(), 0f, 0f, w, h * 0.6f); return a.indices.map { abs(a[it] - b[it]) }.average().toFloat()
    }
    /** A tela, depois que ela terminou de surgir: duas fotos seguidas iguais. */
    private fun parada(): Bitmap {
        fun miudo(b: Bitmap) = cinza(b, 0f, 0f, w, h)
        var a = imagem(); repeat(14) { Thread.sleep(900); val b = imagem(); val x = miudo(a); val y = miudo(b); a = b; if (it > 0 && y.average() > 12 && x.indices.map { i -> abs(x[i] - y[i]) }.average() < 0.6) return b }; return a
    }
    private fun centro(): Pair<Float, Float> { var c = 0f to 0f; ins.runOnMainSync { val m = HelperService.instance!!.magnificationController; c = m.centerX to m.centerY }; return c }
    private fun escala(): Float { var c = 0f; ins.runOnMainSync { c = HelperService.instance!!.magnificationController.scale }; return c }
    private fun modo(m: Zoom.Mode, ms: Long = 4_000) = eyes.espera(ms) { z.mode == m }

    /** Ligar, mover, mudar o tamanho, usar e desligar, na tela inicial. */
    @Test fun a01_na_tela_inicial() {
        home(); Controle(ins).use { c ->
            assertEquals("desligada, a escala é 1", 1f, escala(), 0.01f); val antes = parada(); eyes.espera(8_000) { eyes.foco() != null }; val foco = eyes.foco()?.texto; shot("a01-1-antes", 0)
            c.aperta(lupa); assertTrue("ligou", modo(Zoom.Mode.MOVE)); shot("a01-2-ligou", 1_600); assertEquals("de fábrica, 2 vezes", 2f, escala(), 0.02f)
            erro(antes).let { e -> log("AMPLIAR: 2x, erro $e, centro ${centro()}"); assertTrue("a tela mostra o pedaço certo, ampliado: $e", e < 9f) }
            val x0 = centro().first; c.aperta(right); Thread.sleep(700); val x1 = centro().first; assertTrue("um aperto anda um pedaço: $x0 para $x1", x1 - x0 in w * 0.03f..w * 0.2f)
            c.aperta(right, hold = 2_200); Thread.sleep(700); assertEquals("segurando, chega à borda e para nela", w * 0.75f, centro().first, 3f); erro(antes).let { e -> log("AMPLIAR: borda, erro $e"); assertTrue("na borda: $e", e < 9f) }; shot("a01-3-borda", 300)
            c.aperta(ok); Thread.sleep(900); assertEquals("OK passa a 3 vezes", 3f, escala(), 0.02f); erro(antes).let { e -> log("AMPLIAR: 3x, erro $e"); assertTrue("a 3x: $e", e < 11f) }; shot("a01-4-tres", 300)
            c.aperta(ok, ok, ok, gap = 500); Thread.sleep(700); assertEquals("depois do maior, volta ao menor", 1.5f, escala(), 0.02f); c.aperta(ok); Thread.sleep(700)
            assertEquals("nada disto chegou à tela inicial", foco, eyes.foco()?.texto); assertTrue(MainActivity.visible)
            c.aperta(back); assertTrue("Voltar devolve o controle", modo(Zoom.Mode.USE)); shot("a01-5-usar", 900); assertEquals("e a tela continua ampliada", 2f, escala(), 0.02f); assertTrue("sem sair da tela inicial", MainActivity.visible)
            for ((i, k) in listOf(down, down, right, right, right, up, up, left, down, down, down).withIndex()) { c.aperta(k); Thread.sleep(1_300); dentro("tela inicial, passo $i") }
            shot("a01-6-acompanhou"); assertTrue("as setas voltaram a andar", eyes.foco()?.texto != foco)
            val onde = eyes.foco()?.texto; c.aperta(lupa); assertTrue("o botão volta a mover", modo(Zoom.Mode.MOVE)); c.aperta(ok, hold = 1_100); assertTrue("segurar OK desliga", modo(Zoom.Mode.OFF)); Thread.sleep(1_200)
            assertEquals("escala de volta", 1f, escala(), 0.01f); assertEquals("e o OK não abriu nada", onde, eyes.foco()?.texto); assertTrue(MainActivity.visible); shot("a01-7-desligou")
            c.aperta(up, down); Thread.sleep(500); assertNotNull("o controle continua normal", eyes.foco())
        }
    }

    /** O item em foco está inteiro no que se vê? */
    private fun dentro(onde: String) {
        val f = eyes.foco()?.caixa ?: return log("AMPLIAR: $onde sem foco"); val (x, y) = centro(); val s = escala(); val l = x - w / 2 / s; val t = y - h / 2 / s; val r = l + w / s; val b = t + h / s
        val coube = (f.width > w / s || f.left >= l - 2 && f.right <= r + 2) && (f.height > h / s || f.top >= t - 2 && f.bottom <= b + 2)
        log("AMPLIAR: $onde: foco ${f.left.toInt()},${f.top.toInt()} a ${f.right.toInt()},${f.bottom.toInt()}; vê-se ${l.toInt()},${t.toInt()} a ${r.toInt()},${b.toInt()}"); assertTrue("$onde: o foco está à vista", coube)
    }

    /** Em outro aplicativo: a imagem acompanha o foco dele, e o ponteiro clica no lugar certo. */
    @Test fun a02_em_outro_aplicativo() {
        val hs = HelperService.instance!!; Controle(ins).use { c ->
            sh("am start -W -n ${app.packageName}.test/com.fglauncher.app.OutroAlvo --activity-clear-task"); Thread.sleep(1_800); val antes = imagem()
            val nomes = listOf("botao", "cartao", "tecla", "falso", "desenho"); val lugar = nomes.mapNotNull { n -> ui.findObject(By.desc(n))?.visibleBounds?.let { n to it } }.toMap(); log("AMPLIAR: sem ampliar $lugar")
            c.aperta(lupa); assertTrue("liga em outro aplicativo", modo(Zoom.Mode.MOVE)); Thread.sleep(1_000); erro(antes).let { e -> log("AMPLIAR: outro aplicativo, erro $e"); assertTrue("a imagem certa: $e", e < 9f) }; shot("a02-1-ligou")
            c.aperta(ok); Thread.sleep(700); c.aperta(back); assertTrue(modo(Zoom.Mode.USE)); assertTrue("Voltar não saiu do aplicativo: ${frente()}", "OutroAlvo" in frente())
            // As setas são do aplicativo de novo. O lugar de cada item é o que se mediu antes de ampliar.
            var vistos = 0
            for (k in listOf(right, right, left, down, right, up, left, left)) {
                c.aperta(k); Thread.sleep(1_400); val n = nomes.firstOrNull { ui.findObject(By.desc(it))?.isFocused == true } ?: continue; val f = lugar[n] ?: continue; val (x, y) = centro(); val s = escala()
                log("AMPLIAR: foco em $n $f; vê-se ${(x - w / 2 / s).toInt()} a ${(x + w / 2 / s).toInt()}; ampliado ${ui.findObject(By.desc(n))?.visibleBounds}")
                assertTrue("$n à vista", f.width() > w / s || f.left >= x - w / 2 / s - 2 && f.right <= x + w / 2 / s + 2); vistos++
            }
            assertTrue("o foco andou por mais de um item: $vistos", vistos >= 3); shot("a02-2-acompanhou")
            // O ponteiro, com a tela ampliada.
            ins.runOnMainSync { hs.togglePointer() }; Thread.sleep(400)
            for (n in listOf("botao", "cartao")) {
                val f = lugar[n] ?: continue; ins.runOnMainSync { hs.pointAt(f.exactCenterX(), f.exactCenterY()); z.trail(f.exactCenterX(), f.exactCenterY()) }; Thread.sleep(900)
                for (i in 1..3) { c.aperta(ok, gap = 100); if (eyes.espera(1_600) { ui.findObject(By.textStartsWith("abriu:"))?.text == "abriu:$n" }) break }
                assertEquals("o ponteiro clica em $n", "abriu:$n", ui.findObject(By.textStartsWith("abriu:"))?.text)
            }
            shot("a02-3-ponteiro"); ins.runOnMainSync { hs.togglePointer() }
        }
    }

    /** Ninguém fica preso: Início funciona em qualquer momento, o painel rápido desliga, e a TV apagada volta ao normal. */
    @Test fun a03_sair_sempre_da() {
        Controle(ins).use { c ->
            sh("am start -W -n ${app.packageName}.test/com.fglauncher.app.OutroAlvo --activity-clear-task"); Thread.sleep(1_500)
            c.aperta(lupa); assertTrue(modo(Zoom.Mode.MOVE)); c.aperta(casa); assertTrue("Início leva ao launcher, mesmo movendo a imagem", eyes.espera(8_000) { MainActivity.visible }); assertTrue("e o controle volta a ser dele", modo(Zoom.Mode.USE)); shot("a03-1-inicio", 1_500)
            // O Android desfaz a ampliação a cada troca de aplicativo: o launcher a refaz, e o que ele diz é o que se vê.
            assertEquals("a troca de aplicativo não tira a ampliação", Zoom.Mode.USE, z.mode); assertTrue("e a tela segue ampliada: ${escala()}", escala() > 1.3f)
            c.aperta(casa, hold = 1_000); if (!eyes.espera(8_000) { eyes.tem("Tela ampliada") }) { shot("a03-falha-painel", 0); throw AssertionError("segurar Início abre o painel: ${eyes.textos().take(30)}, ${z.mode}, launcher na frente ${MainActivity.visible}, guarda ${hub.store.now.homeGuard}, frente ${HelperService.instance?.front}") }; Thread.sleep(1_200); assertTrue("com o caminho de volta em foco: ${eyes.foco()}", eyes.foco()?.texto.orEmpty().startsWith("Tela ampliada")); dentro("painel"); shot("a03-2-painel")
            c.aperta(ok); assertTrue("de volta a mover", modo(Zoom.Mode.MOVE)); c.aperta(ok, hold = 1_100); assertTrue("e desliga", modo(Zoom.Mode.OFF)); assertTrue("desligada, o painel não fala dela", run { Thread.sleep(800); c.aperta(casa, hold = 1_000); Thread.sleep(1_500); !eyes.tem("Tela ampliada") }); c.aperta(back); Thread.sleep(700)
            c.aperta(lupa); assertTrue(modo(Zoom.Mode.MOVE)); Thread.sleep(1_500); sh("input keyevent 223"); Thread.sleep(3_000); sh("input keyevent 224"); Thread.sleep(1_500); sh("wm dismiss-keyguard"); log("AMPLIAR: depois de apagar a TV: ${z.mode} ${escala()}")
            assertEquals("a TV apagada desfaz a ampliação", Zoom.Mode.OFF, z.mode); assertEquals(1f, escala(), 0.01f)
            // Sem o assistente, nada sobra: o Android desfaz tudo quando ele sai.
            Thread.sleep(1_500); home(); c.aperta(lupa); assertTrue(modo(Zoom.Mode.MOVE)); val antigo = HelperService.instance; sh("settings put secure enabled_accessibility_services ''"); assertTrue(eyes.espera(6_000) { HelperService.instance == null }); assertFalse("a ampliação saiu com ele", antigo!!.zoom.on)
        }
    }

    /** Nos ajustes: liga por ali, com as opções da acessibilidade. */
    @Test fun a04_nos_ajustes() {
        home(); com.fglauncher.app.ui.settings.openAt.value = "acesso"; ins.runOnMainSync { hub.pending.value = Place.SETTINGS }; Thread.sleep(1_800)
        assertTrue("as três opções: ${eyes.textos()}", eyes.tem("Ampliar a tela") && eyes.tem("Ampliar por um botão do controle") && eyes.tem("A imagem acompanha o item em foco")); shot("a04-1-ajustes"); assertEquals("nenhuma letra cortada", emptyList<String>(), eyes.cortados())
        Controle(ins).use { c ->
            assertTrue(eyes.focarTitulo("Ampliar a tela")); Thread.sleep(400); c.aperta(ok); assertTrue("ligou pelos ajustes", modo(Zoom.Mode.MOVE)); shot("a04-2-ligou", 1_600)
            c.aperta(back); assertTrue(modo(Zoom.Mode.USE)); c.aperta(down, down, gap = 900); Thread.sleep(700); dentro("ajustes"); assertTrue("só um Voltar foi gasto: os ajustes continuam abertos", eyes.tem("Ampliar a tela")); shot("a04-3-usar"); ins.runOnMainSync { z.stop() }; Thread.sleep(900)
        }
    }
}
