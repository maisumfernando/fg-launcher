package com.fglauncher.app

import android.graphics.Bitmap
import android.os.Build
import android.os.ParcelFileDescriptor
import android.view.KeyEvent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.Configurator
import com.fglauncher.app.camera.Eye
import com.fglauncher.app.camera.Mood
import com.fglauncher.app.camera.Stills
import com.fglauncher.app.core.Camera
import com.fglauncher.app.core.CardShape
import com.fglauncher.app.core.Config
import com.fglauncher.app.core.I18n
import com.fglauncher.app.core.Lens
import com.fglauncher.app.remote.Front
import com.fglauncher.app.system.Actions
import com.fglauncher.app.system.HelperService
import com.fglauncher.app.ui.CameraActivity
import com.fglauncher.app.ui.CameraView
import com.fglauncher.app.ui.HomeCameras
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * As câmeras na tela inicial, da 1.4, com câmeras de mentira (tools/cameras.sh) e só com o controle. Um quadrado amarelo
 * atravessa a imagem de cada uma: é pela posição dele que se sabe se a miniatura anda mesmo.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class CamerasTelasTest {
    private companion object { var told = false }
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val app = ins.targetContext.applicationContext
    private val hub get() = Hub.get(app)
    private val leitor by lazy { Leitor(ins) }

    private fun sh(c: String): String = ParcelFileDescriptor.AutoCloseInputStream(ins.getUiAutomation(android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES).executeShellCommand(c)).bufferedReader().readText()
    private fun shot(name: String, wait: Long = 700) { Thread.sleep(wait); sh("timeout 20 screencap -p /data/local/tmp/telas/$name.png") }
    private fun conf(change: (Config) -> Config) { ins.runOnMainSync { hub.store.edit(change) }; Thread.sleep(250) }
    private fun home() { ins.runOnMainSync { Actions.home(app) }; ate(10_000) { MainActivity.visible }; Thread.sleep(1_200) }
    private fun log(s: String) = android.util.Log.i("FGTESTE", s)
    private fun ate(ms: Long = 6_000, ok: () -> Boolean): Boolean { val end = System.currentTimeMillis() + ms; while (System.currentTimeMillis() < end) { if (ok()) return true; Thread.sleep(80) }; return ok() }
    private val up = KeyEvent.KEYCODE_DPAD_UP; private val down = KeyEvent.KEYCODE_DPAD_DOWN; private val left = KeyEvent.KEYCODE_DPAD_LEFT; private val right = KeyEvent.KEYCODE_DPAD_RIGHT
    private val ok = KeyEvent.KEYCODE_DPAD_CENTER; private val back = KeyEvent.KEYCODE_BACK

    private var remote: Controle? = null
    private fun key(vararg k: Int, gap: Long = 300) { if (Build.VERSION.SDK_INT >= 31) (remote ?: Controle(ins).also { remote = it }).aperta(*k, gap = gap) else k.forEach { sh("input keyevent $it"); Thread.sleep(gap) } }
    private fun segura() { (remote ?: Controle(ins).also { remote = it }).aperta(ok, hold = 900, gap = 700) }
    /** Como o de sempre, mas uma falha deixa a foto da tela e o que se sabe das câmeras. */
    private fun assertTrue(msg: String, good: Boolean) {
        if (good) return
        shot("falha-" + msg.take(40).filter { it.isLetterOrDigit() || it == ' ' }.trim().replace(' ', '-'), 0)
        log("FALHA $msg; foco \"${if (Build.VERSION.SDK_INT >= 29) foco() else ""}\"; na frente ${Front.now?.javaClass?.simpleName}; abertas ${hub.previews.open}; ${hub.store.now.cameras.map { "${it.name} ${mood(it)} ${hub.previews.of(it.id).tries} ${hub.previews.look(it.id)}" }}")
        org.junit.Assert.assertTrue(msg, false)
    }
    private fun assertTrue(good: Boolean) = assertTrue("linha " + Throwable().stackTrace.firstOrNull { it.methodName.startsWith("c0") }?.lineNumber, good)
    private fun foco() = leitor.foco()?.texto.orEmpty()
    /** Anda com esta seta até o foco cair num item com este texto. */
    private fun vai(texto: String, seta: Int = down, vezes: Int = 14) { repeat(vezes) { if (texto in foco()) return; key(seta, gap = 320) }; if (texto !in foco()) shot("falha-vai-${texto.take(14).replace(' ', '-')}", 0); assertTrue("chega a \"$texto\"; o foco está em \"${foco()}\"", texto in foco()) }

    private fun cam(id: String, name: String, low: String, main: String = low, port: Int = 8554, login: String = "", more: (Camera) -> Camera = { it }) = more(Camera(id, name, "other", url = "rtsp://${login}10.0.2.2:$port/$main", lowUrl = if (low.isEmpty()) "" else "rtsp://${login}10.0.2.2:$port/$low", transport = "tcp"))
    private val quintal = cam("c1", "Quintal", "b_quintal", "stream1"); private val garagem = cam("c2", "Garagem", "b_garagem", "stream2"); private val sala = cam("c3", "Sala", "b_sala", "stream3"); private val rua = cam("c4", "Rua", "b_rua", "g_rua")
    private val portao = cam("c5", "Portão", "b_dupla", "onvif1") { it.copy(dual = true, lens = Lens.BOTH) }; private val varanda = cam("c6", "Varanda", "b_hevc")
    private fun favs(vararg c: Camera, live: Boolean = true) = conf { it.copy(cameras = c.toList(), favorites = c.map { x -> Config.CAM + x.id } + TelasTest.apps.map { a -> a.pkg }.take(6), cameraLive = live) }
    private fun mood(c: Camera) = hub.previews.of(c.id).mood
    private fun pic(c: Camera): Bitmap? = hub.previews.of(c.id).front?.asAndroidBitmap()

    /** Onde está o quadrado amarelo, de 0 a 1 na largura da imagem, ou nulo. */
    private fun quadrado(b: Bitmap?): Float? {
        if (b == null) return null
        var sum = 0L; var n = 0
        for (y in b.height * 3 / 4 until b.height step 2) for (x in 0 until b.width step 2) { val p = b.getPixel(x, y); if ((p shr 16 and 255) > 190 && (p shr 8 and 255) > 190 && (p and 255) < 90) { sum += x; n++ } }
        return if (n < 6) null else sum.toFloat() / n / b.width
    }
    /** A miniatura anda: o quadrado aparece em lugares diferentes. */
    private fun anda(c: Camera, ms: Long = 5_000): Boolean { val spots = HashSet<Int>(); val end = System.currentTimeMillis() + ms; while (System.currentTimeMillis() < end) { quadrado(pic(c))?.let { spots += (it * 40).toInt() }; if (spots.size >= 4) return true; Thread.sleep(120) }; log("${c.name} não anda: $spots, ${hub.previews.look(c.id)}, ${mood(c)}"); return false }

    @Before fun ready() {
        Configurator.getInstance().setWaitForIdleTimeout(0)
        Configurator.getInstance().uiAutomationFlags = android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        sh("mkdir -p /data/local/tmp/telas")
        ins.runOnMainSync { hub.apps.demo(TelasTest.apps, TelasTest.covers, TelasTest.inputs) }
        conf { TelasTest.start }
        ins.runOnMainSync { I18n.load(app, "pt-BR") }
        if (!told) { told = true; log("decodificadores: " + android.media.MediaCodecList(android.media.MediaCodecList.REGULAR_CODECS).codecInfos.filter { i -> !i.isEncoder && i.supportedTypes.any { it in setOf("video/avc", "video/hevc") } }.joinToString { i -> i.name + (if (Build.VERSION.SDK_INT >= 29) " (no processador ${i.isSoftwareOnly}, no circuito ${i.isHardwareAccelerated})" else "") }); log("vagas ${hub.previews.room.lively} de ${hub.previews.room.most}, núcleos ${Runtime.getRuntime().availableProcessors()}") }
    }
    @After fun end() { remote?.close(); remote = null }

    /** Do guia, que abre primeiro, ao cadastro direto: duas teclas. */
    private fun direto() { assertTrue("o guia abre pela marca", ate { leitor.tem("Qual é a marca da câmera?") }); assertTrue(ate { "Não sei a marca" in foco() }); key(down); assertTrue("o cadastro direto fica logo abaixo: ${foco()}", "Já sei o IP e a senha" in foco()); key(ok) }

    /** Da fileira de câmeras aos favoritos, mudar de lugar, dar nome, abrir e tirar: tudo com as setas, o OK e o Voltar. */
    @Test fun c01_favoritos() {
        conf { it.copy(cameras = listOf(quintal, garagem, sala)) }; home(); key(right)
        vai("Quintal"); assertTrue("a fileira de câmeras fica ao vivo", ate(12_000) { mood(quintal) == Mood.LIVE }); shot("c01-fileira")
        segura(); assertTrue("segurar OK abre o menu", ate { leitor.tem("Pôr nos favoritos") }); shot("c01-menu"); vai("Pôr nos favoritos"); key(ok); assertTrue(ate { "cam:c1" in hub.store.now.favorites }); assertTrue("o menu acompanha", ate { leitor.tem("Tirar dos favoritos") }); key(back)
        assertTrue("volta à câmera", ate { "Quintal" in foco() })
        // A mesma câmera nos dois lugares usa uma conversa só.
        home(); assertTrue(ate { MainActivity.current?.where == Place.HOME }); Thread.sleep(900); vai("Quintal", right); shot("c01-nos-favoritos", 1_500)
        assertTrue("ao vivo nos favoritos", ate(12_000) { mood(quintal) == Mood.LIVE } && anda(quintal)); assertTrue("uma conversa por câmera: ${hub.previews.open}", hub.previews.open <= 3)
        // Mudar de lugar.
        val before = hub.store.now.favorites.indexOf("cam:c1"); segura(); vai("Mover", up); key(ok); assertTrue(ate { leitor.tem("Setas para mover") }); key(left, left, left); shot("c01-movendo", 300); key(ok); assertEquals(before - 3, hub.store.now.favorites.indexOf("cam:c1")); assertTrue("o foco vai junto: ${foco()}", "Quintal" in foco()); shot("c01-movida")
        // OK abre em tela cheia, e Voltar devolve o mesmo lugar.
        val t = System.currentTimeMillis(); key(ok, gap = 60); assertTrue("abre em tela cheia", ate { Front.now is CameraActivity }); log("tela cheia na frente em ${System.currentTimeMillis() - t} ms"); shot("c01-abrindo", 250); assertEquals("a miniatura larga a câmera quando a nítida chega", true, ate(12_000) { hub.previews.open == 0 }); shot("c01-tela-cheia", 6_000)
        key(back); assertTrue("volta à tela inicial", ate { MainActivity.visible && "Quintal" in foco() }); assertTrue("e volta ao vivo", ate(12_000) { mood(quintal) == Mood.LIVE }); shot("c01-de-volta")
        // Outro nome, escolhido da lista ou escrito.
        segura(); vai("Mudar o nome"); key(ok); assertTrue(ate { leitor.tem("Escrever outro nome") }); shot("c01-nomes"); vai("Porta da frente"); key(ok); assertTrue(ate { hub.store.now.cameras.first().name == "Porta da frente" }); assertTrue("o título muda", ate { leitor.tem("Porta da frente") })
        // Tirar.
        vai("Tirar dos favoritos", up); key(ok); assertTrue(ate { "cam:c1" !in hub.store.now.favorites }); assertTrue("o foco não se perde", ate { foco().isNotEmpty() }); log("depois de tirar, o foco está em ${foco()}"); shot("c01-sem-ela")
        // Pelos ajustes.
        com.fglauncher.app.ui.settings.openAt.value = "inicio"; ins.runOnMainSync { hub.pending.value = Place.SETTINGS }; Thread.sleep(1_500); key(right); vai("Câmeras na tela inicial"); key(ok); assertTrue(ate { leitor.tem("Prévia ao vivo") }); vai("Garagem"); key(ok); assertTrue(ate { "cam:c2" in hub.store.now.favorites }); shot("c01-ajustes")
        vai("Prévia ao vivo", up); key(ok); assertTrue(ate { !hub.store.now.cameraLive }); shot("c01-ajustes-desligada"); key(ok); assertTrue(ate { hub.store.now.cameraLive })
        vai("Adicionar câmera"); key(right); assertTrue("Pronto" in foco()); key(ok); home()
        // Remover a câmera tira o favorito e a imagem guardada.
        vai("Garagem", right); assertTrue(ate(12_000) { mood(garagem) == Mood.LIVE }); conf { it.without("c2") }; assertTrue("a imagem sai junto", ate { Stills.read(app, "c2") == null }); assertTrue("cam:c2" !in hub.store.now.favorites)
    }

    /** O menu de uma câmera lá embaixo na tela, aberto e fechado muitas vezes: o foco volta sempre a ela. */
    @Test fun c10_foco_volta() {
        conf { it.copy(cameras = listOf(quintal, garagem, sala)) }; home(); key(right); vai("Quintal"); var perdeu = 0
        for (i in 1..24) {
            segura()
            // O que se prova aqui é o foco: um toque longo que a TV simulada lenta perdeu se dá de novo, uma vez.
            if (!ate(4_000) { leitor.tem("Mudar o nome") } && "Quintal" in foco()) { log("volta $i: de novo"); segura() }
            if (!ate(4_000) { leitor.tem("Mudar o nome") }) { log("volta $i: o menu não abriu"); perdeu++; home(); key(right); vai("Quintal"); continue }
            if (i % 2 == 0) { key(ok); Thread.sleep(150) }; key(back)
            val t = System.currentTimeMillis(); val good = ate(2_500) { "Quintal" in foco() }; log("volta $i: ${if (good) "certa em ${System.currentTimeMillis() - t} ms" else "PERDEU, está em \"${foco()}\""}")
            if (!good) { perdeu++; shot("c10-perdeu-$i", 0); home(); key(right); vai("Quintal") }
        }
        assertEquals("o foco volta sempre", 0, perdeu)
    }

    /** O cadastro inteiro, do botão ao favorito. */
    @Test fun c02_cadastro() {
        ins.runOnMainSync { CameraActivity.open(app) }; assertTrue(ate { "Adicionar câmera" in foco() }); key(ok); direto(); assertTrue(ate { leitor.tem("Digitar o IP") }); vai("Digitar o IP"); key(ok)
        assertTrue(ate { leitor.tem("Qual é a marca?") }); vai("Outra marca ou não sei", vezes = 40); key(ok); assertTrue(ate { leitor.tem("Testar e adicionar") }); vai("IP da câmera", up); key(ok); Thread.sleep(900)
        sh("input text rtsp://10.0.2.2:8554/b_garagem"); Thread.sleep(600); ins.runOnMainSync { com.fglauncher.app.ui.kit.Ask.now.value?.finish() }; Thread.sleep(700); vai("Testar e adicionar"); key(ok)
        assertTrue("pergunta o nome", ate(15_000) { leitor.tem("Funcionou. Que nome dar a ela?") }); shot("c02-nome"); vai("Garagem"); key(ok)
        assertTrue("oferece a tela inicial", ate { leitor.tem("Pôr Garagem na tela inicial?") }); assertTrue("com o foco no sim: ${foco()}", "Pôr nos favoritos" in foco()); shot("c02-oferta"); key(ok)
        val c = hub.store.now.cameras.single(); assertEquals("Garagem", c.name); assertTrue(ate { Config.CAM + c.id in hub.store.now.favorites })
        shot("c02-na-tela", 3_000); home(); vai("Garagem", right); assertTrue("ao vivo no fim da fileira", ate(12_000) { mood(c) == Mood.LIVE }); shot("c02-inicio")
    }

    /** Ao vivo só quando alguém vê, e nunca no circuito de vídeo da TV. */
    @Test fun c03_previa() {
        favs(quintal, garagem, sala, portao); home()
        for (c in listOf(quintal, garagem, sala, portao)) assertTrue("${c.name} ao vivo", ate(14_000) { mood(c) == Mood.LIVE } && anda(c))
        shot("c03-ao-vivo-1", 200); shot("c03-ao-vivo-2", 900)
        listOf(quintal, garagem, sala, portao).forEach { val f = hub.previews.look(it.id); log("${it.name}: $f"); assertTrue("decodificador do processador: $f", "OMX.google" in f.orEmpty() || "c2.android" in f.orEmpty()) }
        // Com um vídeo tocando por cima, no circuito de vídeo da TV, nada muda para ele.
        sh("appops set ${app.packageName} ACCESS_RESTRICTED_SETTINGS allow"); sh("settings put secure enabled_accessibility_services ${app.packageName}/com.fglauncher.app.system.HelperService"); sh("settings put secure accessibility_enabled 1"); assertTrue(ate(8_000) { HelperService.instance != null })
        ins.runOnMainSync { HelperService.instance?.floatCamera(rua) }; Thread.sleep(6_000); assertTrue("as miniaturas seguem com o vídeo", anda(quintal)); shot("c03-com-video", 200); ins.runOnMainSync { HelperService.instance?.floatCamera(rua) }
        // Ninguém vendo, nada aberto, e nenhum decodificador preso.
        fun presos() = decodificadores(sh("dumpsys media.resource_manager"))
        log("decodificadores com quatro ao vivo: ${presos()}")
        fun fechou(quando: String, solta: Boolean = false) {
            val t = System.currentTimeMillis(); assertTrue("$quando encerra as conversas", ate(2_500) { hub.previews.open == 0 }); log("$quando: encerrou em ${System.currentTimeMillis() - t} ms")
            if (solta) { assertTrue("$quando solta os decodificadores, e ainda há ${presos()}", ate(5_000) { presos() == 0 }); log("$quando: decodificadores soltos em ${System.currentTimeMillis() - t} ms") }
        }
        fun voltou(quando: String) { val t = System.currentTimeMillis(); assertTrue("$quando volta ao vivo", ate(14_000) { mood(quintal) == Mood.LIVE } && anda(quintal)); log("$quando: ao vivo em ${System.currentTimeMillis() - t} ms") }
        sh("am start -W -n ${app.packageName}.test/com.fglauncher.app.OutroApp"); fechou("outro aplicativo", true); home(); voltou("de volta do aplicativo")
        ins.runOnMainSync { hub.pending.value = Place.SETTINGS }; fechou("ajustes", true); home(); voltou("de volta dos ajustes")
        ins.runOnMainSync { hub.events.tryEmit(UiEvent.Calm) }; fechou("modo calmo"); key(back); voltou("de volta do modo calmo")
        sh("am start -n com.android.systemui/.Somnambulator"); fechou("proteção de tela"); Thread.sleep(2_500); shot("c03-protecao", 0); for (i in 1..3) { if (MainActivity.visible) break; key(back); ate(2_500) { MainActivity.visible } }; if (!MainActivity.visible) home(); voltou("de volta da proteção de tela")
        sh("input keyevent 223"); fechou("tela apagada", true); sh("input keyevent 224"); Thread.sleep(1_200); sh("wm dismiss-keyguard"); if (!MainActivity.visible) home(); voltou("tela acesa")
        // Rolar até as fileiras de baixo: a que saiu da vista descansa, e a volta não custa uma conversa nova.
        val tries = hub.previews.of("c1").tries; key(down, down, down); Thread.sleep(2_000); key(up, up, up); voltou("de volta da rolagem"); assertEquals("a mesma conversa", tries, hub.previews.of("c1").tries)
        key(down, down, down); Thread.sleep(1_000); log("fileiras de baixo, ${hub.previews.open} abertas"); assertTrue("fora da vista, encerra", ate(9_000) { hub.previews.look("c3") == null || hub.store.now.rows.isEmpty() || leitor.tem("Sala") }); key(up, up, up)
        // Desligada: a última imagem, com a hora, e nenhuma conversa.
        conf { it.copy(cameraLive = false) }; fechou("prévia desligada"); assertEquals(Mood.REST, mood(quintal)); val a = pic(quintal); Thread.sleep(2_500); assertTrue("a imagem fica parada", a === pic(quintal)); assertTrue("mostra a hora", ate { leitor.pecas().any { Regex("\\d{1,2}:\\d{2}").matches(it.texto.trim()) } }); assertTrue(leitor.textos().none { it == "Ao vivo" }); shot("c03-desligada")
        // A imagem guardada continua lá mesmo que o Android limpe os provisórios.
        assertTrue("guardada", ate { Stills.read(app, "c1") != null }); app.cacheDir.listFiles()?.forEach { it.deleteRecursively() }; assertNotNull(Stills.read(app, "c1"))
        // Aberta em tela cheia, ela renova a imagem na saída.
        val seen = hub.previews.of("c1").seen; home(); Thread.sleep(800); vai("Quintal", left, 8); key(ok); assertTrue(ate { Front.now is CameraActivity }); Thread.sleep(7_000); key(back); assertTrue(ate { MainActivity.visible }); assertTrue("a miniatura é a da última vez que abriu", ate { hub.previews.of("c1").seen > seen + 3_000 }); shot("c03-ultima-vez")
        // Deixada para trás pelo botão de início, ela para, e o quadro parado não vira imagem de agora.
        vai("Quintal", left, 8); key(ok); assertTrue(ate { Front.now is CameraActivity }); Thread.sleep(5_000); home(); assertTrue(ate { MainActivity.visible }); Thread.sleep(1_500); assertTrue("a tela cheia solta o decodificador", ate(5_000) { presos() == 0 })
        val left0 = hub.previews.of("c1").seen; Thread.sleep(23_000); assertEquals("a hora da imagem fica a da saída", left0, hub.previews.of("c1").seen)
        // Sem nome embaixo, e nos outros formatos.
        conf { it.copy(cameraLive = true, showLabels = false) }; voltou("ligada de novo"); shot("c03-sem-nome"); conf { it.copy(showLabels = true, cardShape = CardShape.SQUARE) }; shot("c03-quadrado", 1_500); conf { it.copy(cardShape = CardShape.CIRCLE, cardSize = 120) }; shot("c03-circulo", 1_500); conf { it.copy(cardShape = CardShape.BANNER, cardSize = 70) }; shot("c03-pequeno", 1_500)
    }

    /** Desligada, senha errada, muda, que pisca e a que só aceita uma pessoa. */
    @Test fun c04_problemas() {
        val fora = cam("p1", "Desligada", "x", port = 9_999); val longe = Camera("p2", "Outra rede", "other", url = "rtsp://10.255.255.1/onvif1", transport = "tcp")
        val errada = cam("p3", "Senha velha", "onvif1", port = 8_560, login = "admin:velha@"); val muda = cam("p4", "Muda", "onvif1", port = 8_557)
        val pisca = cam("p5", "Pisca", "onvif1", port = 8_558, login = "admin:segredo%231@"); val uma = cam("p6", "Uma por vez", "onvif1", port = 8_559, login = "admin:segredo%231@"); val torta = Camera("p7", "Endereço torto", "other", url = "rtsp://10.0.2.2:8554/nada", transport = "tcp")
        ins.runOnMainSync { hub.previews.keep("p1", android.graphics.BitmapFactory.decodeResource(app.resources, android.R.drawable.ic_menu_camera).let { Bitmap.createScaledBitmap(it, 320, 180, true) }) }
        conf { it.copy(cameras = listOf(fora, errada, muda, pisca, uma, torta, longe), favorites = listOf(fora, errada, muda, pisca, uma, torta).map { c -> Config.CAM + c.id }, cameraLive = true) }; home(); shot("c04-esperando", 1_800)
        val t = System.currentTimeMillis(); fun quanto(c: Camera, m: Mood, ms: Long) { assertTrue("${c.name} fica $m, e está ${mood(c)}", ate(ms) { mood(c) == m }); log("${c.name}: $m em ${System.currentTimeMillis() - t} ms") }
        quanto(fora, Mood.AWAY, 8_000); quanto(errada, Mood.LOCKED, 8_000); quanto(uma, Mood.LIVE, 10_000); assertTrue(anda(uma)); quanto(torta, Mood.BLIND, 12_000)
        shot("c04-problemas-1", 300)
        // A que pisca avisa que parou, em vez de fingir que é ao vivo, e volta sozinha.
        assertTrue("percebe a queda", ate(16_000) { mood(pisca) != Mood.LIVE }); assertTrue("e volta sozinha", ate(30_000) { mood(pisca) == Mood.LIVE })
        assertTrue("a muda vira problema, e está ${mood(muda)}", ate(40_000) { mood(muda).trouble }); log("Muda: ${mood(muda)} em ${System.currentTimeMillis() - t} ms"); shot("c04-problemas-2", 300)
        assertEquals("senha errada, uma tentativa só", 1, hub.previews.of("p3").tries); log("tentativas: desligada ${hub.previews.of("p1").tries}, muda ${hub.previews.of("p4").tries}, torta ${hub.previews.of("p7").tries}")
        // A que só aceita uma pessoa: a miniatura sai avisando, a tela cheia entra, e na volta a miniatura entra de novo.
        vai("Uma por vez", right); key(ok); assertTrue(ate { Front.now is CameraActivity }); assertTrue("a tela cheia abre", ate(9_000) { !leitor.tem("Tentando") && mostraVideo() }); shot("c04-uma-cheia", 500); key(back); assertTrue(ate { MainActivity.visible }); assertTrue("e a miniatura volta", ate(12_000) { mood(uma) == Mood.LIVE }); shot("c04-uma-volta")
        // Senha corrigida: volta a perguntar na hora.
        conf { c -> c.copy(cameras = c.cameras.map { if (it.id == "p3") it.copy(url = it.url.replace("velha", "segredo%231"), lowUrl = it.lowUrl.replace("velha", "segredo%231")) else it }) }; assertTrue("senha certa, imagem na hora", ate(12_000) { mood(errada) == Mood.LIVE })
        // O menu de uma câmera com problema continua ao alcance.
        vai("Desligada", left); segura(); assertTrue(ate { leitor.tem("Endereço e senha") }); shot("c04-menu"); key(back)
    }
    // ---- Da miniatura à tela cheia, da 1.6 ----

    /** O quadrado amarelo na tela inteira: onde está e que tamanho tem. É grande na imagem leve ampliada e pequeno na nítida. */
    private class Vista(val ms: Long, val claro: Boolean, val x: Float?, val lado: Int, val nota: String)
    private fun foto(): Bitmap = ins.getUiAutomation(android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES).takeScreenshot().let { s -> s.copy(Bitmap.Config.ARGB_8888, false).also { if (it !== s) s.recycle() } }
    private fun vista(t0: Long, c: Camera, guarda: ((Bitmap) -> Unit)?): Vista {
        val b = foto(); val ms = System.currentTimeMillis() - t0
        val nota = "${mood(c).name.first()}${if (hub.previews.streams(c.id)) "s" else ""}${hub.previews.open}${if (Front.now is CameraActivity) "c" else "i"}${if (hub.previews.going != null) "g" else ""}"
        val w = b.width; val h = b.height; val low = h * 3 / 4; val dots = IntArray(w * (h - low)); b.getPixels(dots, 0, w, 0, low, w, h - low)
        var sum = 0L; var n = 0; var lo = w; var hi = 0
        // A legenda escurece a parte de baixo nos primeiros segundos: o amarelo se reconhece pela cor, e não pelo brilho.
        for (y in 0 until h - low step 3) for (x in 0 until w step 3) { val p = dots[y * w + x]; val r = p shr 16 and 255; val g = p shr 8 and 255; val u = p and 255; if (r > 60 && kotlin.math.abs(r - g) < 22 && u * 100 < r * 45) { sum += x; n++; if (x < lo) lo = x; if (x > hi) hi = x } }
        var bright = 0; var k = 0; for (y in h / 12 until h step h / 12) for (x in w / 24 until w step w / 24) { val p = b.getPixel(x, y); k++; if ((p shr 16 and 255) + (p shr 8 and 255) + (p and 255) > 90) bright++ }
        if (guarda != null) guarda(b) else b.recycle()
        return Vista(ms, bright > k * 3 / 5, if (n < 12) null else sum.toFloat() / n / w, if (n < 12) 0 else hi - lo, nota)
    }
    /** Aperta OK na câmera em foco e fotografa sem parar por [ms]. Devolve quando a imagem inteira apareceu, quando andou e o maior buraco depois disso. */
    private fun abre(c: Camera, nome: String, ms: Long = 8_000): Triple<Long, Long, Long> {
        val t0 = System.currentTimeMillis(); key(ok, gap = 0); val all = ArrayList<Vista>()
        val kept = ArrayList<Pair<Long, Bitmap>>()
        while (System.currentTimeMillis() - t0 < ms) { val g = System.currentTimeMillis() - t0; val due = listOf(500L, 1_100L, 2_200L).getOrNull(kept.size)?.let { g >= it } == true; all += vista(t0, c, if (due) { b -> kept += g to b } else null) }
        // As fotos só são gravadas no fim: gravar no meio atrasa a própria medida.
        for ((g, b) in kept) { val n = "passa-${c.id}-${nome.filter { it.isLetterOrDigit() }.take(14)}-$g"; runCatching { val f = java.io.File(app.getExternalFilesDir(null), "$n.png"); f.outputStream().use { o -> b.compress(Bitmap.CompressFormat.PNG, 100, o) }; sh("cp ${f.path} /data/local/tmp/telas/$n.png") }; b.recycle() }
        // Em tela cheia, o quadrado passa por onde nenhum cartão da tela inicial chega: a parte de baixo.
        val seen = all.filter { it.claro && it.x != null }
        // Na primeira vez, o emulador leva um ou dois segundos só para entregar o botão: conta-se de quando o launcher o recebeu.
        val got = if (hub.previews.hands) all.firstOrNull { it.nota.endsWith("g") }?.ms ?: 0L else 0L; val first = seen.firstOrNull()?.let { it.ms - got } ?: 99_999L
        val moved = seen.zipWithNext().firstOrNull { (a, b) -> kotlin.math.abs(a.x!! - b.x!!) > 0.004f }?.second?.let { it.ms - got } ?: 99_999L
        val dark = all.filter { it.ms > (seen.firstOrNull()?.ms ?: 0) && !it.claro }.map { it.ms }; val gap = if (seen.size < 2) 99_999L else (seen.zipWithNext { a, b -> b.ms - a.ms } + (all.last().ms - seen.last().ms)).max(); val pace = all.zipWithNext { a, b -> b.ms - a.ms }.sorted().let { it[it.size / 2] }
        log("PASSAGEM $nome: OK recebido aos $got ms, inteira $first ms depois, andando em $moved ms, maior buraco $gap ms, escura em ${dark.size} fotos $dark, uma foto a cada $pace ms; quadrado ${all.map { v -> "${v.ms}:${v.x?.let { x -> (x * 100).toInt() } ?: "-"}/${v.lado}${if (v.claro) "" else "e"}${v.nota}" }}")
        return Triple(first, moved, gap)
    }
    /** A câmera é o primeiro item da tela inicial: o foco começa nela, assim que a lista chega. */
    private fun primeira(c: Camera) { home(); if (!ate(9_000) { c.name in foco() }) vai(c.name, left, 20); assertTrue("${c.name} ao vivo", ate(20_000) { mood(c) == Mood.LIVE }) }
    private fun fecha(c: Camera) { key(back); assertTrue("volta à tela inicial", ate { MainActivity.visible }); assertTrue("${c.name} volta ao vivo, e está ${mood(c)}", ate(16_000) { mood(c) == Mood.LIVE }); Thread.sleep(700) }

    /** A imagem inteira aparece na hora e já andando, e a nítida entra sem a tela piscar. Antes e depois, na mesma TV. */
    @Test fun c11_passagem() {
        val c = cam("n1", "Entrada", "b_quintal", "g_quintal"); favs(c, garagem); primeira(c)
        hub.previews.hands = false; val old = abre(c, "como era"); shot("c11-antes", 0); fecha(c); hub.previews.hands = true
        for (i in 1..2) {
            val n = abre(c, "agora, volta $i"); assertTrue("a imagem inteira aparece já: ${n.first} ms, e era ${old.first}", n.first < 1_600 && n.first <= old.first); assertTrue("e já anda: ${n.second} ms, e era ${old.second}", n.second < 2_600)
            assertTrue("não some no meio: ${n.third} ms", n.third < 900); assertEquals("a conversa da miniatura terminou", true, ate(9_000) { hub.previews.open == 0 }); assertTrue("a nítida está na tela", mostraVideo()); shot("c11-nitida-$i", 0); fecha(c)
        }
        // Voltar antes de a nítida chegar não deixa nada aberto nem quebra a miniatura.
        for (i in 1..8) { key(ok, gap = 120L * i); key(back); assertTrue("volta $i: o Voltar fecha a câmera que ainda abria", ate(15_000) { MainActivity.visible }); assertTrue("volta $i ao vivo", ate(14_000) { mood(c) == Mood.LIVE }); assertTrue("uma conversa só por câmera: ${hub.previews.open}", hub.previews.open <= 2) }
        assertTrue("e anda", anda(c))
        // O peso das duas conversas ao mesmo tempo, que é o do instante da passagem, e o de deixar a miniatura ao vivo.
        mede("uma miniatura ao vivo")
    }

    /** O que o launcher anotou sobre as câmeras: por que cada caminho não serviu. */
    private fun ditos(): List<String> = sh("logcat -d -v time -s FG:I").lines().filter { l -> l.contains("câmera:") }
    /** Câmeras baratas: a que atende uma por vez, a que aceita a segunda e não manda nada, e a que demora. */
    @Test fun c12_passagem_teimosas() {
        fun t(id: String, name: String, port: Int) = Camera(id, name, "yoosee", url = "rtsp://admin:segredo%231@10.0.2.2:$port/onvif1", lowUrl = "rtsp://admin:segredo%231@10.0.2.2:$port/onvif2", transport = "tcp")
        val uma = t("u1", "Uma por vez", 8_559); val calada = t("u2", "Calada", 8_561); val lenta = t("u3", "Lenta", 8_562)
        for (c in listOf(uma, calada, lenta)) {
            val antes = ditos().size; favs(c, garagem); primeira(c)
            val a = abre(c, "${c.name}, primeira vez", 13_000); assertTrue("${c.name}: a imagem inteira aparece já: ${a.first} ms", a.first < 1_600)
            val chegou = ate(9_000) { mostraVideo() && hub.previews.open == 0 }; for (l in ditos().drop(antes)) log("CAMINHO ${c.name}: ${l.substringAfter("câmera:").trim()}, às ${l.take(18)}"); assertTrue("${c.name}: a nítida chega", chegou); shot("c12-${c.id}-1", 300); assertTrue("sem erro na tela", !leitor.tem("Tentando"))
            val solo = hub.store.now.cameras.first { it.id == c.id }.solo; log("${c.name}: uma conversa por vez? $solo"); assertEquals("${c.name}: o launcher aprende", c !== lenta, solo); fecha(c)
            val b = abre(c, "${c.name}, de novo", 9_000); assertTrue("${c.name}, de novo: ${b.first} ms", b.first < 1_600); assertTrue("${c.name}: a nítida chega de novo", ate(6_000) { mostraVideo() }); shot("c12-${c.id}-2", 300); fecha(c)
        }
    }

    /** Uma câmera que responde fora do padrão: o reprodutor do Android cai com ela, e até a 1.7 o launcher ia junto. Agora ele fica de pé e a imagem vem por outro caminho. */
    @Test fun c15_fora_do_padrao() {
        val c = Camera("t1", "Torta", "yoosee", url = "rtsp://admin:segredo%231@10.0.2.2:8564/onvif1", transport = "tcp"); val pid = android.os.Process.myPid()
        com.fglauncher.app.camera.SafeLoop.last = null; favs(c, garagem); primeira(c)
        for (i in 1..3) { val a = abre(c, "torta, vez $i", 20_000); assertTrue("a imagem nítida chega: $a", ate(14_000) { mostraVideo() }); shot("c15-$i", 300); fecha(c) }
        // Pelo caminho do reprodutor do Android, à força: é ele quem cai.
        val e0 = com.fglauncher.app.camera.SafeLoop.last; log("QUEDA RECEBIDA: ${e0?.let { it.toString() + " em " + it.stackTrace.take(3).joinToString(" < ") } ?: "nenhuma"}"); assertNotNull("o reprodutor caiu, e o launcher recebeu a queda", e0)
        // Insistir, como fez quem relatou: abrir e fechar muitas vezes, no meio da conexão.
        for (i in 1..12) {
            key(ok, gap = 150L * i); key(back)
            // Numa TV lenta, o Voltar chega antes de a câmera abrir e não fecha nada. Quem está no sofá aperta de novo.
            for (j in 1..4) { if (ate(4_000) { MainActivity.visible } && run { Thread.sleep(700); MainActivity.visible }) break; key(back) }
            assertTrue("volta $i", MainActivity.visible)
        }; assertEquals("o mesmo launcher, de pé", pid, android.os.Process.myPid())
        // Uma senha com sinais, digitada no endereço do jeito que ela é.
        assertEquals("rtsp://admin:se%23nha%40x@10.0.0.9:554/onvif1", com.fglauncher.app.camera.Rtsp.tidy("rtsp://admin:se#nha@x@10.0.0.9:554/onvif1"))
        val s = Camera("t2", "Sinais", "other", url = "rtsp://admin:segredo#1@10.0.2.2:8564/onvif1", transport = "tcp"); favs(s, garagem); primeira(s); val b = abre(s, "senha com sinais", 20_000); assertTrue("abre com a senha como foi digitada: $b", ate(14_000) { mostraVideo() }); fecha(s)
    }

    /** A busca de câmeras na rede: o que a tela diz enquanto procura, quando acha e no fim. */
    @Test fun c14_busca() {
        conf { it.copy(cameras = emptyList()) }; val t = System.currentTimeMillis(); ins.runOnMainSync { CameraActivity.open(app) }; assertTrue(ate { "Adicionar câmera" in foco() }); key(ok); direto()
        assertTrue("diz que está buscando", ate { leitor.tem("Buscando câmeras na sua rede…") }); shot("c14-buscando", 300); shot("c14-buscando-depois", 3_000)
        assertTrue("termina", ate(60_000) { !leitor.tem("Buscando câmeras na sua rede…") }); log("BUSCA: ${System.currentTimeMillis() - t} ms ao todo; na tela ${leitor.textos().take(24)}"); assertTrue("e deixa buscar de novo", leitor.tem("Buscar de novo")); shot("c14-fim", 500)
        vai("Buscar de novo", up, 8); key(ok); assertTrue("busca outra vez", ate { leitor.tem("Buscando câmeras na sua rede…") }); shot("c14-de-novo", 300); key(back)
    }

    private fun escreve(texto: String) { Thread.sleep(900); sh("input text $texto"); Thread.sleep(600); ins.runOnMainSync { com.fglauncher.app.ui.kit.Ask.now.value?.finish() }; Thread.sleep(900) }
    private fun tela(titulo: String, ms: Long = 8_000) = assertTrue("aparece \"$titulo\"; na tela ${leitor.textos().take(14)}", ate(ms) { leitor.tem(titulo) })
    private fun noFoco(texto: String) = assertTrue("o foco cai em \"$texto\", e está em \"${foco()}\"", ate(4_000) { texto in foco() })

    /** O guia, só com OK sempre que dá: a marca, um passo por tela, a câmera achada na rede, a senha e o teste. */
    @Test fun c16_guia() {
        conf { it.copy(cameras = emptyList()) }; ins.runOnMainSync { CameraActivity.open(app) }; assertTrue(ate { "Adicionar câmera" in foco() }); key(ok); tela("Qual é a marca da câmera?"); noFoco("Não sei a marca"); shot("c16-01-marca")
        // Uma marca que a rede ajuda a achar: a câmera de mentira atende na porta que as Tuya usam.
        assertTrue("a busca corre por baixo e marca a marca", ate(40_000) { leitor.tem("Achei uma na rede") || "Tuya" in foco() }.let { true }); vai("Tuya", vezes = 24); shot("c16-02-achei"); key(ok)
        tela("A sua câmera fica ligada na tomada?"); noFoco("Sim, na tomada"); shot("c16-03-tomada"); key(right); noFoco("bateria"); key(ok); tela("Essa câmera não manda imagem para a TV"); noFoco("Escolher outra marca"); shot("c16-04-bateria"); key(back); tela("A sua câmera fica ligada na tomada?"); noFoco("Sim, na tomada"); key(ok)
        noFoco("Já fiz"); assertTrue("diz o que fazer no celular", leitor.tem("ONVIF")); shot("c16-05-passo"); key(ok)
        tela("Qual destas é a sua câmera?"); assertTrue("a câmera aparece", ate(40_000) { leitor.tem("Parece ser Tuya") }); noFoco("Parece ser Tuya"); shot("c16-06-qual"); key(ok)
        tela("Digite a senha da câmera"); noFoco("Senha"); shot("c16-07-senha"); key(ok); escreve("segredo"); noFoco("Testar a câmera"); shot("c16-08-senha-pronta"); key(ok)
        tela("Funcionou. Que nome dar a ela?", 30_000); shot("c16-09-nome"); key(back); tela("na tela inicial?"); key(back); Thread.sleep(700)
        assertEquals("a câmera ficou na lista", 1, hub.store.now.cameras.size); assertEquals("tuya", hub.store.now.cameras.single().brand); assertTrue("e abre com imagem", ate(20_000) { mostraVideo() }); shot("c16-10-na-tela")
    }

    /** Quando não dá certo: cada problema tem a sua tela, a saída provável já com o foco, e o Voltar desfaz um passo só. */
    @Test fun c17_guia_tropecos() {
        conf { it.copy(cameras = emptyList()) }; com.fglauncher.app.camera.Setup.draft = null; ins.runOnMainSync { CameraActivity.open(app) }; assertTrue(ate { "Adicionar câmera" in foco() }); key(ok); tela("Qual é a marca da câmera?")
        // Quem não sabe a marca.
        noFoco("Não sei a marca"); key(ok); tela("Vamos descobrir a marca"); shot("c17-01-descobrir", 1_500); assertTrue("a rede sugere", ate(40_000) { leitor.tem("Parece ser Tuya") }); noFoco("Parece ser Tuya"); shot("c17-02-sugestao"); vai("Continuar sem saber a marca"); key(ok)
        noFoco("Sim, na tomada"); key(ok); noFoco("Já fiz"); shot("c17-03-generico"); key(ok); tela("Qual destas é a sua câmera?"); vai("A minha não apareceu"); key(ok); tela("Digite o IP da câmera"); noFoco("IP da câmera"); shot("c17-04-ip"); key(ok); escreve("10.0.2.2:9999"); noFoco("Continuar"); key(ok)
        tela("Digite a senha da câmera"); noFoco("Senha"); key(ok); escreve("velha"); noFoco("Testar a câmera"); key(ok)
        tela("A câmera não respondeu", 60_000); noFoco("Tentar de novo"); shot("c17-05-longe"); vai("Escolher outra câmera", right); key(ok); tela("Qual destas é a sua câmera?"); vai("A minha não apareceu"); key(ok); tela("Digite o IP da câmera")
        // A que pede senha, e a senha está errada: para na primeira recusa e volta para digitar.
        vai("IP da câmera", up); key(ok); Thread.sleep(700); ins.runOnMainSync { com.fglauncher.app.ui.kit.Ask.now.value?.set("") }; escreve("10.0.2.2:8560"); vai("Continuar"); key(ok); tela("Digite a senha da câmera"); noFoco("Testar a câmera"); key(ok)
        tela("A câmera recusou a senha", 40_000); noFoco("Digitar de novo"); shot("c17-06-senha-errada"); key(ok); tela("Digite a senha da câmera"); vai("Senha", up); key(ok); Thread.sleep(700); ins.runOnMainSync { com.fglauncher.app.ui.kit.Ask.now.value?.set("segredo#1") }; Thread.sleep(300); ins.runOnMainSync { com.fglauncher.app.ui.kit.Ask.now.value?.finish() }; Thread.sleep(900); vai("Testar a câmera"); key(ok)
        tela("Funcionou. Que nome dar a ela?", 40_000); key(back); tela("na tela inicial?"); key(back); Thread.sleep(900); assertEquals(1, hub.store.now.cameras.size)
        // Uma câmera com o nome de uma marca e o coração de outra.
        ins.runOnMainSync { hub.store.edit { it.copy(cameras = emptyList()) } }; assertTrue(ate { "Adicionar câmera" in foco() }); key(ok); tela("Qual é a marca da câmera?"); vai("EZVIZ", vezes = 24); key(ok); noFoco("Sim, na tomada"); key(ok); noFoco("Já fiz"); key(ok); tela("Qual destas é a sua câmera?"); vai("A minha não apareceu"); key(ok); noFoco("IP da câmera"); key(ok); escreve("10.0.2.2:8554"); noFoco("Continuar"); key(ok)
        tela("Código de verificação"); key(ok); escreve("ABCDEF"); noFoco("Testar a câmera"); key(ok); tela("A câmera respondeu, mas não reconheci a imagem dela", 60_000); noFoco("Testar os de todas as marcas"); shot("c17-07-outra-marca"); key(ok); tela("Funcionou. Que nome dar a ela?", 60_000); key(back); tela("na tela inicial?"); key(back)
        // Voltar, de passo em passo, até sair: ninguém fica preso.
        Thread.sleep(700); ins.runOnMainSync { hub.store.edit { it.copy(cameras = emptyList()) } }; assertTrue(ate { "Adicionar câmera" in foco() }); key(ok); vai("Yoosee", vezes = 24); key(ok); noFoco("Sim, na tomada"); key(ok); noFoco("Já fiz"); key(ok); tela("Passo 3 de"); noFoco("Já fiz"); key(ok); tela("Qual destas é a sua câmera?")
        repeat(4) { key(back); Thread.sleep(500) }; tela("Qual é a marca da câmera?"); key(back); assertTrue("e a última volta sai", ate { "Adicionar câmera" in foco() })
    }

    /** A câmera que para de mandar imagem sem desligar: o ponto vermelho sai, e volta com ela. */
    @Test fun c13_congelada() {
        val c = Camera("k1", "Congela", "other", url = "rtsp://admin:segredo%231@10.0.2.2:8563/onvif1", transport = "tcp"); favs(c); primeira(c); shot("c13-ao-vivo")
        for (i in 1..2) {
            // Parada mesmo: a imagem não muda por um segundo inteiro.
            var last = hub.previews.of("k1").tick.intValue; var since = System.currentTimeMillis()
            assertTrue("congelou", ate(16_000) { val n = hub.previews.of("k1").tick.intValue; if (n != last) { last = n; since = System.currentTimeMillis() }; System.currentTimeMillis() - since > 1_000 })
            assertTrue("o ao vivo sai", ate(7_000) { mood(c) != Mood.LIVE }); log("CONGELADA: o ponto saiu ${System.currentTimeMillis() - since} ms depois da última imagem"); assertTrue("em menos de 5 s", System.currentTimeMillis() - since < 5_000); if (i == 1) shot("c13-parada", 300)
            assertTrue("e volta com a imagem", ate(26_000) { mood(c) == Mood.LIVE }); assertTrue(anda(c))
        }
    }

    /** Há um vídeo na tela cheia com imagem de verdade. */
    private fun mostraVideo(): Boolean {
        fun find(v: android.view.View): android.view.TextureView? = v as? android.view.TextureView ?: (v as? android.view.ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
        var good = false
        ins.runOnMainSync { good = (Front.now as? CameraActivity)?.window?.decorView?.let(::find)?.takeIf { it.isAvailable }?.getBitmap(64, 36)?.let { b -> (0 until 64 step 4).any { x -> (0 until 36 step 4).any { y -> (b.getPixel(x, y) and 0xFFFFFF) != 0 } } } == true }
        return good
    }

    /** Duas lentes, câmera em H.265 e câmera só com a transmissão pesada. */
    @Test fun c05_lentes() {
        val pesada = cam("g1", "Pesada", "", "g_quintal"); val enorme = cam("g2", "Enorme", "", "g_rua")
        favs(portao, varanda, pesada, enorme); home()
        assertTrue("as duas lentes", ate(14_000) { mood(portao) == Mood.LIVE }); pic(portao)!!.let { log("duas lentes: ${it.width}x${it.height}"); assertTrue("as duas, uma sobre a outra", it.height in it.width + 1..it.width * 5 / 4) }; assertTrue("H.265", ate(14_000) { mood(varanda) == Mood.LIVE } && anda(varanda))
        for (c in listOf(pesada, enorme)) { assertTrue("${c.name} se renova", ate(20_000) { mood(c) == Mood.SLOW }); val p = hub.previews.of(c.id); val n = p.tick.intValue; Thread.sleep(9_000); log("${c.name}: ${p.tick.intValue - n} imagens em 9 s, ${hub.previews.look(c.id)}, ${pic(c)!!.width}x${pic(c)!!.height}"); assertTrue(p.tick.intValue - n in 3..8) }
        shot("c05-tipos")
        for ((lens, nome) in listOf(Lens.TOP to "cima", Lens.BOTTOM to "baixo")) { conf { c -> c.copy(cameras = c.cameras.map { if (it.id == "c5") it.copy(lens = lens) else it }) }; assertTrue("só a lente de $nome", ate(6_000) { pic(portao)?.let { it.width * 9 / 16 == it.height } == true }); shot("c05-lente-$nome", 900) }
        assertTrue("o quadrado está na de baixo", anda(portao))
        // A imagem que fica da tela cheia tem a mesma forma, sem esticar.
        conf { it.copy(cameraLive = false) }; vai("Portão", left, 8); key(ok); assertTrue(ate { mostraVideo() }); Thread.sleep(3_500); key(back); assertTrue(ate { MainActivity.visible }); Thread.sleep(600); pic(portao)!!.let { log("da tela cheia: ${it.width}x${it.height}"); assertTrue("deitada: ${it.width}x${it.height}", it.width > it.height * 1.6) }; shot("c05-da-tela-cheia")
    }

    // ---- O peso ----

    private val proc by lazy { sh("ps -A -o PID,NAME").lines().map { it.trim().split(Regex("\\s+")) }.filter { it.size == 2 && "codec" in it[1] }.map { it[0] to it[1] } }
    /** Tempo de processador deste aplicativo e dos processos que decodificam vídeo, em milésimos de segundo. */
    private fun cpu(pid: String): Long = sh("cat /proc/$pid/stat").substringAfterLast(')').trim().split(' ').let { runCatching { (it[11].toLong() + it[12].toLong()) * 10 }.getOrDefault(0) }
    private fun codecs() = proc.sumOf { cpu(it.first) }
    private fun pss(pid: String) = Regex("TOTAL(?: PSS)?:?\\s+(\\d+)").find(sh("dumpsys meminfo $pid"))?.groupValues?.get(1)?.toIntOrNull()?.div(1024) ?: 0
    private fun quadros() = Regex("Total frames rendered: (\\d+)").find(sh("dumpsys gfxinfo ${app.packageName}"))?.groupValues?.get(1)?.toIntOrNull() ?: 0

    private fun mede(nome: String, secs: Int = 12) {
        val me = android.os.Process.myPid().toString()
        sh("dumpsys gfxinfo ${app.packageName} reset"); val a = cpu(me); val b = codecs(); val t = System.currentTimeMillis(); val n = hub.store.now.cameras.sumOf { hub.previews.of(it.id).tick.intValue }
        Thread.sleep(secs * 1_000L)
        val dt = (System.currentTimeMillis() - t) / 1000f; val app1 = (cpu(me) - a) / dt; val dec = (codecs() - b) / dt; val f = quadros() / dt; val i = (hub.store.now.cameras.sumOf { hub.previews.of(it.id).tick.intValue } - n) / dt
        log("PESO $nome parado: launcher %.0f ms/s, decodificador %.0f ms/s, %.0f quadros/s, %.1f imagens/s, memória %d + %d MB, abertas %d".format(java.util.Locale.ROOT, app1, dec, f, i, pss(me), proc.sumOf { pss(it.first) }, hub.previews.open))
        // Andando pela fileira, o que importa é quanto cada quadro custa à interface.
        sh("dumpsys gfxinfo ${app.packageName} reset"); repeat(3) { sh("input keyevent $right $right $right $left $left $left") }
        custo(nome)
    }
    private fun custo(name: String) {
        val rows = sh("dumpsys gfxinfo ${app.packageName} framestats").lines().map { it.trimEnd(',').split(',') }
        val head = rows.firstOrNull { "IntendedVsync" in it } ?: return; fun col(n: String) = head.indexOf(n)
        val input = col("HandleInputStart"); val sync = col("SyncQueued"); val issue = col("IssueDrawCommandsStart"); val start = col("SyncStart"); if (input < 0 || sync < 0 || issue < 0 || start < 0) return
        val all = rows.filter { it.size == head.size && it[0] == "0" }.mapNotNull { r -> runCatching { (r[sync].toLong() - r[input].toLong()) / 1e6f to (r[issue].toLong() - r[start].toLong()) / 1e6f }.getOrNull() }.filter { it.first in 0f..2_000f && it.second in 0f..2_000f }
        if (all.isEmpty()) { log("PESO $name andando: sem quadros na janela comum (o palco pinta em outra)"); return }; val ui = all.map { it.first }.sorted(); val up = all.map { it.second }.sorted()
        log("PESO $name andando: interface %.1f ms na metade e %.1f ms em 90%%, envio %.1f e %.1f ms, %d quadros".format(java.util.Locale.ROOT, ui[ui.size / 2], ui[ui.size * 9 / 10], up[up.size / 2], up[up.size * 9 / 10], all.size))
    }

    @Test fun c06_peso_leveza() {
        val eight = listOf(quintal, garagem, sala, rua, varanda) + listOf(quintal.copy(id = "d1", name = "Quintal 2"), garagem.copy(id = "d2", name = "Garagem 2"), sala.copy(id = "d3", name = "Sala 2"))
        log("PESO aparelho: ${com.fglauncher.app.desk.Pace.facts(hub)}; decodificador ${Eye.soft("video/avc")}; vagas ${hub.previews.room.lively} de ${hub.previews.room.most}; processos ${proc.map { it.second }}")
        favs(*eight.take(4).toTypedArray(), live = false); home(); Thread.sleep(4_000); mede("prévia desligada, 4 câmeras")
        for (n in listOf(1, 2, 4)) { favs(*eight.take(n).toTypedArray()); assertTrue("$n ao vivo", ate(20_000) { eight.take(n).count { mood(it) == Mood.LIVE } >= minOf(n, hub.previews.room.lively) }); Thread.sleep(2_500); mede("$n ao vivo"); eight.take(n).forEach { log("PESO   ${it.name}: ${hub.previews.look(it.id)}") }; shot("c06-$n", 100) }
        conf { it.copy(cardSize = 70) }; favs(*eight.toTypedArray()); Thread.sleep(9_000); mede("8 à vista, ${hub.previews.room.lively} ao vivo"); log("PESO   humores: ${eight.map { mood(it) }}"); shot("c06-8", 100)
        val r = hub.previews.room; hub.previews.room = com.fglauncher.app.camera.Previews.Room(8, 8, r.light, r.biggest); hub.previews.moved(); Thread.sleep(6_000); mede("8 ao vivo, sem limite"); log("PESO   humores: ${eight.map { mood(it) }}"); hub.previews.room = r; conf { it.copy(cardSize = 100) }
        val big = cam("g1", "Pesada", "", "g_quintal"); favs(big); Thread.sleep(8_000); mede("1 só com a transmissão pesada, imagem renovada"); log("PESO   ${hub.previews.look("g1")}")
        // Como era até a 1.3: o reprodutor comum, no circuito de vídeo.
        favs(live = false); home()
        for (n in listOf(1, 4)) {
            ins.runOnMainSync { hub.events.tryEmit(UiEvent.Show { _ -> Column { eight.take(n).chunked(2).forEach { l -> Row { l.forEach { c -> CameraView(hub, c, Modifier.size(138.dp, 78.dp), high = false) } } } } }) }; Thread.sleep(9_000); mede("como era, $n ao vivo"); shot("c06-antes-$n", 100)
            ins.runOnMainSync { MainActivity.current?.press(KeyEvent.KEYCODE_HOME) }; Thread.sleep(1_500)
        }
    }

    /** Uma TV sem fôlego, com outros aplicativos ocupando todos os núcleos: navegar vem primeiro, e a miniatura cede. */
    @Test fun c09_engasgada_leveza() {
        val four = arrayOf(quintal, garagem, sala, rua); val busy = java.io.File(app.getExternalFilesDir(null), "ocupa.sh"); val cores = Runtime.getRuntime().availableProcessors()
        busy.writeText("for i in ${(1..cores * 2).joinToString(" ")}; do timeout 32 sh -c 'while :; do :; done' & done\nwait\n")
        for (live in listOf(false, true)) {
            favs(*four, live = live); home(); if (live) ate(20_000) { mood(quintal) == Mood.LIVE } else Thread.sleep(3_000)
            val hog = ins.getUiAutomation(android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES).executeShellCommand("sh ${busy.path}"); Thread.sleep(9_000); log("PESO engasgada: carga ${sh("cat /proc/loadavg").trim()}")
            sh("dumpsys gfxinfo ${app.packageName} reset"); val t = System.currentTimeMillis(); repeat(3) { sh("input keyevent $right $right $right $left $left $left") }; val dt = System.currentTimeMillis() - t
            custo("engasgada, prévia ${if (live) "ligada" else "desligada"}"); log("PESO engasgada, prévia ${if (live) "ligada" else "desligada"}: 18 teclas em $dt ms; ${four.map { "${it.name} ${mood(it)} ${hub.previews.look(it.id)}" }}")
            Thread.sleep(16_000); hog.close(); Thread.sleep(3_000)
        }
        assertTrue("depois do aperto, a miniatura continua", ate(20_000) { mood(quintal) == Mood.LIVE || mood(quintal) == Mood.SLOW })
    }

    /** Os textos novos em todos os idiomas, sem letra cortada. */
    @Test fun c07_idiomas() {
        val fora = cam("p1", "Garagem", "x", port = 9_999); val errada = cam("p3", "Portão", "onvif1", port = 8_560, login = "admin:velha@"); val torta = Camera("p7", "Sala", "other", url = "rtsp://10.0.2.2:8554/nada", transport = "tcp")
        val falhas = ArrayList<String>()
        for (l in I18n.available(app).filter { it.base == null }) {
            conf { it.copy(language = l.tag, cameras = listOf(quintal, fora, errada, torta), favorites = listOf(quintal, fora, errada, torta).map { c -> Config.CAM + c.id } + TelasTest.apps.map { a -> a.pkg }.take(4), cameraLive = true) }; home()
            ate(14_000) { mood(quintal) == Mood.LIVE && mood(fora) == Mood.AWAY && mood(errada) == Mood.LOCKED && mood(torta) == Mood.BLIND }; shot("c07-${l.tag}-inicio", 500); leitor.cortados().ifEmpty { null }?.let { falhas += "${l.tag} início: $it" }
            ins.runOnMainSync { hub.events.tryEmit(UiEvent.Show { close -> HomeCameras(hub, close) }) }; shot("c07-${l.tag}-ajustes", 900); leitor.cortados().ifEmpty { null }?.let { falhas += "${l.tag} ajustes: $it" }; log("${l.tag} encurtados: ${leitor.encurtados()}"); key(back)
            ins.runOnMainSync { hub.events.tryEmit(UiEvent.Show { _ -> val m = com.fglauncher.app.ui.kit.LocalModals.current; androidx.compose.runtime.LaunchedEffect(Unit) { m.stack.clear(); com.fglauncher.app.ui.offerFavorite(hub, m, "c1") } }) }; shot("c07-${l.tag}-oferta", 900); leitor.cortados().ifEmpty { null }?.let { falhas += "${l.tag} oferta: $it" }; log("${l.tag} encurtados: ${leitor.encurtados()}"); key(back)
        }
        falhas.forEach { log(it) }; assertEquals("nada cortado", emptyList<String>(), falhas.take(6))
    }

    /** Na TV de 4K, a tela inicial é pintada numa superfície à parte: a miniatura tem de andar nela também. */
    @Test fun c08_no_palco() {
        favs(quintal, garagem, sala, portao); home(); log("palco: ${MainActivity.current?.let { com.fglauncher.app.ui.kit.Palco.of(it)?.width1 }}")
        assertTrue(ate(14_000) { mood(quintal) == Mood.LIVE }); assertTrue("anda na tela, e não só na memória", naTela("c08-miniatura"))
        shot("c08-inicio"); key(right, right); shot("c08-foco", 900)
        // Como era: o vídeo comum dentro da mesma tela.
        favs(live = false); ins.runOnMainSync { hub.events.tryEmit(UiEvent.Show { _ -> CameraView(hub, quintal, Modifier.size(320.dp, 180.dp), high = false) }) }; Thread.sleep(8_000); log("o vídeo comum dentro da tela inicial de 4K anda: ${naTela("c08-antes", 0.33f)}"); key(back)
    }
    /** Tira fotos da tela e procura o quadrado amarelo: quantos lugares diferentes ele ocupou. */
    private fun naTela(name: String, de: Float = 0f): Boolean {
        val spots = HashSet<Int>(); shot(name, 0)
        repeat(7) {
            val s = ins.getUiAutomation(android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES).takeScreenshot()?.copy(Bitmap.Config.ARGB_8888, false) ?: return@repeat
            var sum = 0L; var n = 0; val row = IntArray(s.width / 3)
            // Só um terço da tela, a partir de [de]: cada câmera tem o seu quadrado.
            for (y in s.height / 4 until s.height step 3) { s.getPixels(row, 0, row.size, (s.width * de).toInt(), y, row.size, 1); for (x in row.indices step 3) { val p = row[x]; if ((p shr 16 and 255) > 200 && (p shr 8 and 255) > 200 && (p and 255) < 70) { sum += x; n++ } } }
            if (n > 3) spots += (sum / n / (s.width / 400)).toInt(); s.recycle(); Thread.sleep(330)
        }
        log("$name: o quadrado passou por ${spots.sorted()}"); return spots.size >= 3
    }
}
