package com.fglauncher.app

import android.content.Intent
import android.os.ParcelFileDescriptor
import android.view.KeyEvent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.fglauncher.app.camera.Setup
import com.fglauncher.app.core.AmbientKind
import com.fglauncher.app.core.Camera
import com.fglauncher.app.core.ClockStyle
import com.fglauncher.app.core.Config
import com.fglauncher.app.core.HeroSize
import com.fglauncher.app.core.I18n
import com.fglauncher.app.core.LightMode
import com.fglauncher.app.system.Actions
import com.fglauncher.app.system.Clip
import com.fglauncher.app.system.HelperService
import com.fglauncher.app.ui.CameraActivity
import com.fglauncher.app.ui.ClockSheet
import com.fglauncher.app.ui.kit.Ask
import com.fglauncher.app.ui.kit.typeForTest
import com.fglauncher.app.ui.settings.withTheme
import com.fglauncher.app.ui.tools.ToolsActivity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.net.HttpURLConnection
import java.net.URL

/** O que mudou na 1.2, conferido com teclas de controle, com um celular de mentira e com câmeras cheias de manias. */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class NovidadesTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val app = ins.targetContext.applicationContext
    private val hub get() = Hub.get(app)
    private val ui get() = UiDevice.getInstance(ins)

    private fun sh(c: String): String = ParcelFileDescriptor.AutoCloseInputStream(ins.getUiAutomation(android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES).executeShellCommand(c)).bufferedReader().readText()
    private fun shot(name: String, wait: Long = 900) { Thread.sleep(wait); sh("screencap -p /data/local/tmp/telas/$name.png") }
    private fun key(vararg codes: Int, gap: Long = 260) = codes.forEach { sh("input keyevent $it"); Thread.sleep(gap) }
    private fun conf(change: (Config) -> Config) { ins.runOnMainSync { hub.store.edit(change) }; Thread.sleep(200) }
    private fun home() { ins.runOnMainSync { Actions.home(app) }; repeat(40) { if (!MainActivity.visible) Thread.sleep(250) }; Thread.sleep(1_500) }
    private fun open(p: Place) { ins.runOnMainSync { hub.pending.value = p }; Thread.sleep(1_300) }
    private fun log(s: String) = android.util.Log.i("FGTESTE", s)
    private val up = KeyEvent.KEYCODE_DPAD_UP; private val down = KeyEvent.KEYCODE_DPAD_DOWN; private val left = KeyEvent.KEYCODE_DPAD_LEFT; private val right = KeyEvent.KEYCODE_DPAD_RIGHT
    private val ok = KeyEvent.KEYCODE_DPAD_CENTER; private val back = KeyEvent.KEYCODE_BACK

    @Before fun ready() {
        Configurator.getInstance().setWaitForIdleTimeout(0)
        // Sem isto, a ferramenta de teste desligaria o assistente do launcher.
        Configurator.getInstance().uiAutomationFlags = android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        sh("mkdir -p /data/local/tmp/telas")
        ins.runOnMainSync { hub.apps.demo(TelasTest.apps, TelasTest.covers, TelasTest.inputs) }
        conf { TelasTest.start }
        ins.runOnMainSync { I18n.load(app, "pt-BR") }
    }

    /** Um pedido como o que a página do celular faz. */
    private fun phone(path: String, body: String? = null): String {
        val a = runBlocking { withTimeoutOrNull(8_000) { ins.runOnMainSync { hub.phone.key; hub.phone.start() }; hub.phone.address.first { it != null } } }!!
        val key = a.substringAfterLast('/'); val port = a.substringAfterLast(':').substringBefore('/')
        return (URL("http://127.0.0.1:$port/$key/$path").openConnection() as HttpURLConnection).run {
            connectTimeout = 4_000; readTimeout = 30_000
            if (body != null) { requestMethod = "POST"; doOutput = true; outputStream.use { it.write(body.toByteArray()) } }
            inputStream.bufferedReader().readText()
        }
    }
    private fun field(j: String, name: String) = Regex("\"$name\":\"([^\"]*)\"").find(j)?.groupValues?.get(1).orEmpty()

    private fun helper() {
        sh("appops set ${app.packageName} ACCESS_RESTRICTED_SETTINGS allow"); sh("pm grant ${app.packageName} android.permission.WRITE_SECURE_SETTINGS"); sh("appops set ${app.packageName} SYSTEM_ALERT_WINDOW allow")
        sh("settings put secure enabled_accessibility_services ${app.packageName}/com.fglauncher.app.system.HelperService"); sh("settings put secure accessibility_enabled 1")
        repeat(20) { if (HelperService.instance == null) Thread.sleep(300) }
        ins.runOnMainSync { hub.tv.refresh() }
        assertNotNull("assistente ligado", HelperService.instance)
    }

    @Test fun n01_inicio_e_botao_home() {
        home(); shot("n01-inicio", 3_000); key(down, down); shot("n01-recentes")
        for (p in listOf(Place.SETTINGS, Place.APPS, Place.AMBIENT)) { open(p); assertEquals(p, MainActivity.current?.where); key(right, down); key(KeyEvent.KEYCODE_HOME, gap = 1_800); log("home em $p: ${MainActivity.current?.where} visivel=${MainActivity.visible}"); if (!MainActivity.visible) home() }
        // O caminho do assistente: a tela original aparece e o launcher volta. Tem de voltar para o começo.
        open(Place.SETTINGS); ins.runOnMainSync { Actions.home(app) }; Thread.sleep(1_200)
        assertEquals("Início sai dos ajustes", Place.HOME, MainActivity.current?.where)
    }

    @Test fun n02_relogio() {
        home(); ins.runOnMainSync { hub.events.tryEmit(UiEvent.Show { close -> Box(Modifier.fillMaxSize(), Alignment.Center) { ClockSheet(hub, close) } }) }
        shot("n02-escolha", 1_800); key(down, down); shot("n02-escolha-empilhado"); key(down); shot("n02-escolha-discreto"); key(back)
        for (h in HeroSize.entries) { conf { it.copy(clock = ClockStyle.STACKED, hero = h, greeting = h == HeroSize.MEDIUM, owner = "Ana") }; shot("n02-empilhado-${h.name.lowercase()}", 1_200) }
        conf { it.copy(hero = HeroSize.TALL, clockSize = 140, textScale = 115) }; shot("n02-empilhado-140", 1_200)
        conf { it.copy(clock = ClockStyle.WIDE) }; shot("n02-amplo-140", 1_000)
    }

    @Test fun n03_permissoes() {
        hub.tv.fromFile = true
        conf { Config(language = "pt-BR", favorites = TelasTest.apps.map { it.pkg }.take(6), clickSound = false) }
        home(); for (i in 0..5) { if (ui.hasObject(By.text("O que o launcher pode fazer"))) break; key(ok, gap = 1_700) }; shot("n03-escolha")
        key(ok); shot("n03-tudo", 1_500); key(right); shot("n03-tudo-direita"); key(left, up, down); shot("n03-tudo-de-volta")
        key(ok); shot("n03-aceite", 4_000)
        // A janela "Permitir a depuração?" da TV: aceita como a pessoa aceitaria.
        ui.findObject(By.res("android:id/button1"))?.click() ?: run { key(down, down, ok) }
        repeat(30) { if (!hub.tv.access.value.secure) Thread.sleep(700) }
        log("depuracao: ${hub.tv.access.value}"); shot("n03-pronto", 3_000)
        if (!MainActivity.visible) home()
        hub.tv.fromFile = true; ins.runOnMainSync { hub.tv.refresh() }
        key(back, gap = 900); shot("n03-escolha-depois"); key(down, ok, gap = 900); shot("n03-uma-por-uma"); key(down, down); shot("n03-uma-por-uma-foco")
        ins.runOnMainSync { hub.events.tryEmit(UiEvent.Toast("")) }
        hub.tv.fromFile = false
    }

    @Test fun n04_digitar_no_launcher() {
        home(); open(Place.SETTINGS); com.fglauncher.app.ui.settings.openAt.value = "inicio"; Thread.sleep(900)
        var got: String? = null
        ins.runOnMainSync { hub.events.tryEmit(UiEvent.Show { close -> androidx.compose.runtime.LaunchedEffect(Unit) { close() } }) }
        val idle = field(phone("ask?v="), "id"); assertEquals("-", idle)
        // O celular espera; a TV abre o campo; o celular fica sabendo na hora.
        val before = System.currentTimeMillis()
        val waiter = java.util.concurrent.Executors.newSingleThreadExecutor().submit<String> { phone("ask?v=-") }
        Thread.sleep(600)
        ins.runOnMainSync { hub.events.tryEmit(UiEvent.Show { _ -> val m = com.fglauncher.app.ui.kit.LocalModals.current; androidx.compose.runtime.LaunchedEffect(Unit) { m.stack.clear(); m.typeForTest { got = it } } }) }
        val ask = waiter.get(); log("campo avisado em ${System.currentTimeMillis() - before} ms: $ask")
        val id = field(ask, "id"); assertTrue(id != "-" && id.isNotEmpty())
        shot("n04-janela", 1_200)
        // As setas mexem só na janela, nunca no que está atrás.
        key(right, right, down, down, left, up, gap = 120); assertEquals(Place.SETTINGS, MainActivity.current?.where); assertNotNull(Ask.now.value); shot("n04-setas")
        phone("text?id=$id&live=1", "192.168."); Thread.sleep(300); assertEquals("192.168.", Ask.now.value?.text)
        log("fim: " + phone("text?id=$id", "192.168.0.77")); Thread.sleep(600)
        assertEquals("192.168.0.77", got); assertEquals(null, Ask.now.value)
        assertTrue("atrasado não cai em outro lugar", "\"ok\":false" in phone("text?id=$id", "tarde"))
        // Sem campo aberto, vira busca.
        home(); log("busca: " + phone("text", "ajustes")); Thread.sleep(900); assertEquals(Place.SEARCH, MainActivity.current?.where); shot("n04-busca")
        // Teclas do celular em qualquer tela do launcher.
        ins.runOnMainSync { ToolsActivity.open(app) }; Thread.sleep(1_800); phone("key?c=$right", ""); phone("key?c=$ok", ""); shot("n04-controle-do-celular", 1_500)
    }

    @Test fun n05_digitar_e_colar_em_outro_aplicativo() {
        helper()
        for (web in listOf(false, true)) {
            sh("am start -W -n com.fglauncher.app.test/com.fglauncher.app.OutroCampo --activity-clear-task --activity-new-task --ez pagina $web"); Thread.sleep(3_500)
            val ask = phone("ask?v="); log("campo de fora (página=$web): $ask")
            ins.runOnMainSync { HelperService.instance?.let { h -> log("janelas=${h.getWindows().map { "${it.type}:${it.root?.packageName}" }} ativa=${h.rootInActiveWindow?.packageName} frente=${com.fglauncher.app.remote.Front.now} foco=${h.rootInActiveWindow?.findFocus(1)?.className}") } ?: log("sem assistente") }
            shot("n05-aberto-$web", 200)
            val id = field(ask, "id"); assertTrue("enxerga o campo", id.startsWith("c"))
            log("escreve: " + phone("text?id=$id&live=1", "Cidade de")); Thread.sleep(500)
            log("escreve: " + phone("text?id=$id&live=1", "Cidade de Deus")); Thread.sleep(700)
            val want = if (web) "digitado:Cidade de Deus" else "Cidade de Deus"
            shot("n05-escrito-$web"); assertTrue("escreveu (página=$web)", ui.wait(Until.hasObject(By.textContains(want)), 3_000))
            log("cola: " + phone("clip?paste=1", " 2002 ação")); Thread.sleep(700)
            assertTrue("colou (página=$web)", ui.wait(Until.hasObject(By.textContains("Deus 2002 ação")), 3_000)); shot("n05-colado-$web")
        }
        assertEquals(" 2002 ação", Clip.all.value.first())
        // Pelo painel rápido, com o controle.
        ins.runOnMainSync { HelperService.instance?.togglePanel() }; shot("n05-painel-colar", 2_000)
        ins.runOnMainSync { HelperService.instance?.closePanel() }; Actions.run(hub, "paste"); Thread.sleep(1_500)
        assertTrue("colou pelo painel", ui.wait(Until.hasObject(By.textContains("ação 2002 ação")), 3_000)); shot("n05-colado-painel")
        ins.runOnMainSync { Clip.forget() }
    }

    @Test fun n06_cameras() {
        fun find(host: String, pass: String) = runBlocking { Setup.find("yoosee", "", host, "admin", pass, 1, null) { _, _ -> } }
        val good = find("10.0.2.2:8555", "segredo#1"); log("teimosa udp: $good"); assertTrue(good is Setup.Result.Done)
        val bad = find("10.0.2.2:8555", "errada"); log("senha errada: $bad"); assertTrue(bad is Setup.Result.Fail)
        ins.runOnMainSync { Setup.keep(hub, (good as Setup.Result.Done).let { it.copy(camera = it.camera.copy(name = "Portão")) }) }
        assertEquals("a senha ficou guardada", "segredo#1", hub.store.now.cameras.single().password)
        ins.runOnMainSync { CameraActivity.open(app) }; shot("n06-udp", 14_000); log("caminho: ${hub.store.now.cameras.single().way.ifEmpty { "o primeiro" }}")
        val tcp = find("10.0.2.2:8556", "segredo#1") as Setup.Result.Done
        conf { it.copy(cameras = listOf(tcp.camera.copy(id = "t", name = "Quintal", transport = "auto"))) }; home(); ins.runOnMainSync { CameraActivity.open(app) }; shot("n06-tcp-sem-aviso", 16_000)
        log("caminho: ${hub.store.now.cameras.single().way.ifEmpty { "o primeiro" }}")
        conf { it.copy(cameras = listOf(tcp.camera.copy(id = "e", name = "Garagem", url = tcp.camera.url.replace("segredo%231", "errada"), transport = "auto"))) }; home(); ins.runOnMainSync { CameraActivity.open(app) }; shot("n06-senha-recusada", 9_000)
        conf { it.copy(cameras = emptyList()) }; home(); ins.runOnMainSync { CameraActivity.open(app) }; Thread.sleep(2_000); key(ok); shot("n06-adicionar", 9_000)
    }

    @Test fun n07_ferramentas() {
        ins.runOnMainSync { ToolsActivity.open(app) }; shot("n07-ferramentas", 2_500)
        fun tool(id: String, wait: Long = 1_600) { ins.runOnMainSync { ToolsActivity.open(app, id) }; Thread.sleep(wait) }
        tool("calc"); key(ok); key(up, ok, gap = 160); key(right, right, right, gap = 120); key(ok, gap = 160); sh("input text 12"); sh("input keyevent ${KeyEvent.KEYCODE_PERIOD}"); sh("input text 5"); shot("n07-calculadora-conta"); sh("input keyevent ${KeyEvent.KEYCODE_EQUALS}"); shot("n07-calculadora")
        tool("timer"); shot("n07-timer"); key(ok); shot("n07-timer-andando", 1_600); ins.runOnMainSync { com.fglauncher.app.tools.Countdown.start(hub, 1_500) }; shot("n07-timer-fim", 3_200); key(ok); assertEquals(0L, com.fglauncher.app.tools.Countdown.state.value.now())
        tool("convert", 6_000); shot("n07-conversor-moeda"); key(right, right, right, ok); shot("n07-conversor-temperatura")
        tool("calendar"); shot("n07-calendario"); tool("score"); key(ok, ok, right, ok); shot("n07-placar")
        tool("draw"); key(ok); shot("n07-sorteio", 3_500); key(up, right, right, right, ok, gap = 200); key(down, ok); shot("n07-dado", 3_500)
        tool("sounds"); key(right, ok); shot("n07-sons"); ins.runOnMainSync { com.fglauncher.app.tools.Sounds.stop(app) }
        tool("lamp"); key(right); shot("n07-luminaria"); key(back)
    }

    @Test fun n08_vidro_e_leitura() {
        home(); conf { it.withTheme("vidro").copy(light = LightMode.DARK, ambient = AmbientKind.PHOTO, photoSource = "bing") }; Thread.sleep(14_000)
        for (g in listOf(10, 50, 100)) { conf { it.copy(glass = g) }; key(up); shot("n08-vidro-$g-topo", 1_500); key(down); open(Place.SETTINGS); shot("n08-vidro-$g-ajustes", 1_500); key(back, gap = 700) }
        conf { it.copy(glass = 80, glassBlur = 0) }; open(Place.SETTINGS); key(right); shot("n08-vidro-sem-desfoque", 1_800); key(back, back, gap = 700)
        conf { it.copy(light = LightMode.LIGHT, glassBlur = 60, glass = 100) }; Thread.sleep(2_500); open(Place.SETTINGS); shot("n08-vidro-claro", 1_800); key(back)
    }

    @Test fun n09_fundos_e_temas() {
        home(); for (t in listOf("pequi", "jatoba")) for (l in listOf(LightMode.DARK, LightMode.LIGHT)) { conf { it.withTheme(t).copy(light = l) }; shot("n09-$t-${l.name.lowercase()}", 2_500) }
        conf { it.withTheme("cafe").copy(light = LightMode.DARK) }
        open(Place.AMBIENT); shot("n09-fotografias", 9_000); key(right); shot("n09-fundos", 3_000); key(right); shot("n09-aereos", 5_000); key(back)
        for (s in com.fglauncher.app.data.PhotoRepo.sources.map { it.id }) runBlocking { val r = runCatching { hub.photos.page(s, "", 0) }; log("acervo $s: ${r.getOrNull()?.size ?: r.exceptionOrNull()}"); r.getOrNull()?.firstOrNull()?.let { p -> val f = runCatching { hub.photos.file(p)?.length() }; log("imagem $s: ${f.getOrNull() ?: f.exceptionOrNull()}") } }
        runBlocking { log("comunidades: " + runCatching { hub.photos.communities("landscape").take(4) }.getOrElse { it.toString() }) }
        conf { it.copy(calmStyle = AmbientKind.AERIAL, aerialSources = setOf("apple"), aerialQuality = "1080p") }; ins.runOnMainSync { hub.events.tryEmit(UiEvent.Calm) }; shot("n09-apple", 26_000); key(back)
    }

    @Test fun n10_enderecos_escondidos() {
        home(); open(Place.PHONE); shot("n10-celular", 1_800); key(back)
        com.fglauncher.app.ui.settings.openAt.value = "rede"; open(Place.SETTINGS); shot("n10-rede", 1_500)
        conf { it.copy(hideAddresses = 2) }; key(back); open(Place.PHONE); shot("n10-celular-qr", 1_500); key(back)
    }

    @Test fun n11_musica() {
        sh("appops set ${app.packageName} MANAGE_EXTERNAL_STORAGE allow")
        repeat(20) { if (java.io.File("/sdcard/Midia").listFiles().isNullOrEmpty()) Thread.sleep(300) }
        val music = java.io.File("/sdcard/Midia").listFiles().orEmpty().filter { it.extension == "mp3" }.map { it.path }.sorted(); log("musicas=${music.size}")
        ins.runOnMainSync { com.fglauncher.app.ui.PlayerActivity.play(app, com.fglauncher.app.files.FileKind.MUSIC, music, 0) }
        shot("n11-musica-1", 5_000); shot("n11-musica-2", 400); shot("n11-musica-3", 400); key(KeyEvent.KEYCODE_MEDIA_NEXT); shot("n11-musica-outra", 5_000); key(back)
    }
}
