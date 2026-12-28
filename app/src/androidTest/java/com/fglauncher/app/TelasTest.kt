package com.fglauncher.app

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.ParcelFileDescriptor
import android.view.KeyEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.Configurator
import com.fglauncher.app.core.AmbientKind
import com.fglauncher.app.core.AppUse
import com.fglauncher.app.core.Camera
import com.fglauncher.app.core.Config
import com.fglauncher.app.core.I18n
import com.fglauncher.app.core.Lens
import com.fglauncher.app.core.LightMode
import com.fglauncher.app.data.AppArt
import com.fglauncher.app.data.AppEntry
import com.fglauncher.app.data.AppKind
import com.fglauncher.app.data.InputEntry
import com.fglauncher.app.files.FileKind
import com.fglauncher.app.system.HelperService
import com.fglauncher.app.system.Notice
import com.fglauncher.app.system.Notices
import com.fglauncher.app.theme.Themes
import com.fglauncher.app.ui.CameraActivity
import com.fglauncher.app.ui.ChannelsActivity
import com.fglauncher.app.ui.FilesActivity
import com.fglauncher.app.ui.PlayerActivity
import com.fglauncher.app.ui.settings.withTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File

/** Percorre o launcher com teclas de controle remoto, num Android TV emulado, e fotografa cada tela. */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class TelasTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val app = ins.targetContext.applicationContext
    private val hub get() = Hub.get(app)

    private fun sh(c: String): String = ParcelFileDescriptor.AutoCloseInputStream(ins.getUiAutomation(android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES).executeShellCommand(c)).bufferedReader().readText()
    private fun shot(name: String, wait: Long = 900) { Thread.sleep(wait); sh("timeout 20 screencap -p /data/local/tmp/telas/$name.png"); runCatching { Leitor(ins).cortados() }.getOrDefault(emptyList()).ifEmpty { null }?.let { android.util.Log.i("FGTESTE", "LETRA CORTADA em $name: $it") }; Leitor(ins).confere(name) }
    @org.junit.After fun letras() = org.junit.Assert.assertEquals("a letra do item em foco se lê em toda captura", emptyList<String>(), Leitor.acerto().take(12))
    private fun key(vararg codes: Int, gap: Long = 260) = codes.forEach { sh("input keyevent $it"); Thread.sleep(gap) }
    private fun hold(code: Int) { sh("input keyevent --longpress $code"); Thread.sleep(500) }
    private fun conf(change: (Config) -> Config) { ins.runOnMainSync { hub.store.edit(change) }; Thread.sleep(200) }
    private fun home() { ins.runOnMainSync { app.startActivity(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)) }; repeat(40) { if (!MainActivity.visible) Thread.sleep(250) }; Thread.sleep(1_600) }
    /** Como a imagem da câmera está recortada agora: é o que diz qual lente aparece, e não o nome escrito na tela. */
    private fun recorte(): String? {
        fun find(v: android.view.View): android.view.TextureView? = v as? android.view.TextureView ?: (v as? android.view.ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
        var out: String? = null
        ins.runOnMainSync { out = androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED).filterIsInstance<CameraActivity>().firstOrNull()?.let { find(it.window.decorView) }?.getTransform(null)?.toShortString() }
        return out
    }
    private fun open(p: Place) { ins.runOnMainSync { hub.pending.value = p }; Thread.sleep(1_300) }
    private val up = KeyEvent.KEYCODE_DPAD_UP; private val down = KeyEvent.KEYCODE_DPAD_DOWN; private val left = KeyEvent.KEYCODE_DPAD_LEFT; private val right = KeyEvent.KEYCODE_DPAD_RIGHT
    private val ok = KeyEvent.KEYCODE_DPAD_CENTER; private val back = KeyEvent.KEYCODE_BACK

    @Before fun ready() {
        Configurator.getInstance().setWaitForIdleTimeout(0)
        sh("mkdir -p /data/local/tmp/telas")
        ins.runOnMainSync { hub.apps.demo(apps, covers, inputs) }
        conf { base }
        ins.runOnMainSync { I18n.load(app, "pt-BR") }
    }

    private val base = start

    @Test fun t01_inicio() {
        home(); shot("01-inicio", 4_000)
        key(right, right); shot("02-inicio-foco")
        hold(ok); shot("03-menu-do-app"); key(back)
        key(up); shot("04-topo"); key(right, right); shot("05-topo-foco")
        key(down, down); shot("06-recentes"); key(down); shot("07-atalhos"); key(down); shot("08-entradas")
    }

    @Test fun t02_primeiro_uso() {
        conf { Config(language = "pt-BR", favorites = apps.map { it.pkg }.take(6), clickSound = false) }
        home(); shot("10-boas-vindas", 2_500)
        key(ok); shot("11-favoritos", 1_600); key(ok); shot("12-permissoes", 1_600)
    }

    @Test fun t03_lugares() {
        home()
        open(Place.APPS); shot("20-aplicativos"); key(down, right); shot("21-aplicativos-foco"); key(back)
        open(Place.SEARCH); key(ok, right, ok); shot("22-busca"); key(back)
        open(Place.CENTRAL); shot("23-painel", 1_500); key(back)
        open(Place.PHONE); shot("24-celular", 1_800); key(back)
        open(Place.SUPPORT); shot("25-apoiar", 1_500); key(back)
        open(Place.SPEED); shot("26-velocidade", 6_000); key(back)
    }

    @Test fun t04_ajustes() {
        home(); open(Place.SETTINGS); shot("30-ajustes")
        key(right); shot("31-temas")
        for ((id, name) in listOf("controle" to "32", "celular" to "33", "extras" to "34", "rede" to "35", "imagem" to "36", "sistema" to "37", "sobre" to "38", "inicio" to "39")) {
            key(back, gap = 700); com.fglauncher.app.ui.settings.openAt.value = id; open(Place.SETTINGS); shot("$name-ajustes-$id")
        }
        key(right, gap = 700); key(ok); shot("40-fileiras")
    }

    @Test fun t05_papel_de_parede() {
        home(); open(Place.AMBIENT); shot("50-fotografias", 9_000)
        key(down, down, down, right); shot("52-fotografia-foco", 2_500)
        key(back)
        for (l in listOf("fumaca", "dunas", "aurora", "lanternas")) { conf { it.copy(living = l) }; shot("54-$l", 5_000) }
        conf { it.copy(ambient = AmbientKind.PHOTO, photoSource = "commons") }; shot("55-inicio-foto", 16_000)
        conf { it.copy(photoSource = "cleveland", photoTopic = "harbor", artFrame = true, calmStyle = AmbientKind.PHOTO) }
        ins.runOnMainSync { hub.events.tryEmit(UiEvent.Calm) }; shot("56-galeria", 16_000); key(back)
        conf { it.copy(ambient = AmbientKind.LIVING, living = "crema", calmStyle = AmbientKind.AERIAL, artFrame = false, aerialQuality = "1080p") }
        ins.runOnMainSync { hub.events.tryEmit(UiEvent.Calm) }; shot("57-aereo", 26_000); key(back)
        val list = runBlocking { runCatching { hub.aerial.list() }.getOrDefault(emptyList()) }
        android.util.Log.i("FGTESTE", "aereos=${list.size} ${list.take(12).map { it.title + "|" + it.credit }}")
        for (s in listOf("commons", "nasa", "met", "cleveland")) runBlocking { val r = runCatching { hub.photos.page(s, "", 0).size }; android.util.Log.i("FGTESTE", "acervo $s: ${r.getOrNull() ?: r.exceptionOrNull()}"); val f = runCatching { hub.photos.page(s, "", 0).firstOrNull()?.let { hub.photos.file(it)?.length() } }; android.util.Log.i("FGTESTE", "imagem $s: ${f.getOrNull() ?: f.exceptionOrNull()}") }
    }

    @Test fun t06_cameras() {
        sh("rm -f /data/local/tmp/nada")
        ins.runOnMainSync { CameraActivity.open(app) }; shot("60-cameras-vazio", 2_000)
        key(ok); shot("61-procurando", 9_000)
        val r = runBlocking { com.fglauncher.app.camera.Setup.find("yoosee", "Portão", "10.0.2.2:8554", "", "", 1, null) { _, _ -> } }
        android.util.Log.i("FGTESTE", "camera=$r")
        val url = (r as? com.fglauncher.app.camera.Setup.Result.Done)?.camera?.url ?: "rtsp://10.0.2.2:8554/onvif1"
        conf { it.copy(cameras = listOf(Camera("a", "Portão", "yoosee", url = url, dual = true, lens = Lens.BOTH, transport = "tcp"), Camera("b", "Quintal", "tapo", url = "rtsp://10.0.2.2:8554/stream1", transport = "tcp"), Camera("c", "Garagem", "intelbras", url = "rtsp://10.0.2.2:8554/stream2", transport = "tcp"), Camera("d", "Sala", "tapo", url = "rtsp://10.0.2.2:8554/stream3", transport = "tcp"))) }
        key(back, back); home()
        ins.runOnMainSync { CameraActivity.open(app) }; shot("62-mosaico", 9_000)
        key(ok)
        // Sem imagem, o recorte ainda é o neutro. Um aparelho emulado ocupado pode levar mais de dez segundos para abrir o vídeo.
        val neutro = android.graphics.Matrix().toShortString(); repeat(50) { if (recorte().let { it == null || it == neutro }) Thread.sleep(500) }
        shot("63-dupla-inteira", 3_000); val inteira = recorte(); key(up); shot("64-dupla-de-cima", 2_500); val cima = recorte(); key(up); shot("65-dupla-de-baixo", 2_500); val baixo = recorte()
        android.util.Log.i("FGTESTE", "lentes: inteira=$inteira cima=$cima baixo=$baixo")
        assertTrue("cada lente mostra a sua parte da imagem: $inteira / $cima / $baixo", inteira != null && cima != null && baixo != null && setOf(inteira, cima, baixo).size == 3)
        key(ok); shot("66-menu-da-camera"); key(back, back, back); home()
        key(down, down, down, down); shot("67-inicio-cameras", 6_000)
    }

    @Test fun t07_canais() {
        ins.runOnMainSync { ChannelsActivity.open(app) }; shot("70-canais-vazio", 2_000)
        val e = runBlocking { hub.iptv.add("Minha lista", "http://10.0.2.2:8000/lista.m3u") }
        android.util.Log.i("FGTESTE", "lista=$e canais=${hub.iptv.channels.value.values.sumOf { it.size }}")
        runBlocking { hub.iptv.load() }
        shot("71-canais", 3_000); key(right); shot("72-canais-foco", 1_500)
        key(ok); shot("73-assistindo", 7_000); key(left); shot("74-lista-lateral", 1_500); key(back, back, back)
    }

    @Test fun t08_arquivos_e_midia() {
        sh("appops set ${app.packageName} MANAGE_EXTERNAL_STORAGE allow")
        ins.runOnMainSync { FilesActivity.open(app) }; shot("80-arquivos", 2_500)
        val root = File("/sdcard/Midia")
        val music = root.listFiles().orEmpty().filter { it.extension == "mp3" }.map { it.path }.sorted()
        android.util.Log.i("FGTESTE", "midia=${root.list()?.toList()}")
        android.util.Log.i("FGTESTE", "musicas=${music.size}")  // o reprodutor de músicas tem o próprio teste, o n11
        ins.runOnMainSync { PlayerActivity.play(app, FileKind.VIDEO, root.listFiles().orEmpty().filter { it.extension == "mp4" }.map { it.path }, 0) }; shot("82-video", 3_000)
        ins.runOnMainSync { PlayerActivity.play(app, FileKind.PHOTO, root.listFiles().orEmpty().filter { it.extension == "jpg" }.map { it.path }, 0) }; shot("83-foto", 3_000); key(back)
    }

    @Test fun t09_assistente() {
        val me = app.packageName
        for (step in hub.tv.grants()) step.command.replace("'", "").split("; ").forEach { c -> sh(c).let { if (it.isNotBlank()) android.util.Log.i("FGTESTE", "${step.title}: ${it.trim().take(160)}") } }
        sh("settings put secure enabled_accessibility_services $me/com.fglauncher.app.system.HelperService")
        sh("settings put secure accessibility_enabled 1")
        Thread.sleep(2_500)
        ins.runOnMainSync { hub.tv.refresh() }
        android.util.Log.i("FGTESTE", "assistente=${HelperService.instance != null} acesso=${hub.tv.access.value}")
        sh("am start -a android.settings.SETTINGS"); Thread.sleep(2_500)
        ins.runOnMainSync { HelperService.instance?.togglePanel() }; shot("90-painel-flutuante", 2_200); ins.runOnMainSync { HelperService.instance?.closePanel() }
        ins.runOnMainSync { Notices.add(hub, Notice("cel:1", "Mensagens", "Ana", "Já estou chegando. Quer que eu leve pão de queijo?", System.currentTimeMillis(), true), true) }; shot("91-aviso-do-celular", 1_200)
        ins.runOnMainSync { HelperService.instance?.togglePointer() }; shot("92-ponteiro", 900); ins.runOnMainSync { HelperService.instance?.togglePointer() }
        conf { it.copy(warmth = 60, dim = 20) }; shot("93-luz-quente", 900); conf { it.copy(warmth = 0, dim = 0) }
        val off = hub.tv.setHelper(false); Thread.sleep(1_500); val gone = HelperService.instance == null
        hub.store.edit { it.copy(helperOn = true) }; hub.tv.keepHelper(); Thread.sleep(2_500)
        android.util.Log.i("FGTESTE", "assistente desligou=$off/$gone religou=${HelperService.instance != null}")
        val before = hub.tv.read(com.fglauncher.app.system.Space.SYSTEM, "screen_off_timeout")
        val wrote = runBlocking { hub.tv.write(com.fglauncher.app.system.Space.SYSTEM, "screen_off_timeout", "1234567") }
        val mid = hub.tv.read(com.fglauncher.app.system.Space.SYSTEM, "screen_off_timeout")
        val undone = runBlocking { hub.tv.undoAll() }
        android.util.Log.i("FGTESTE", "desfazer: antes=$before gravou=$wrote meio=$mid depois=${hub.tv.read(com.fglauncher.app.system.Space.SYSTEM, "screen_off_timeout")} $undone")
        assertTrue("o ajuste volta ao original", hub.tv.read(com.fglauncher.app.system.Space.SYSTEM, "screen_off_timeout") == before)
        // Um ajuste que não existia antes deixa de existir de novo: um texto vazio no lugar dele não é a TV como estava.
        sh("pm grant $me android.permission.WRITE_SECURE_SETTINGS"); Thread.sleep(600); ins.runOnMainSync { hub.tv.refresh() }; val space = com.fglauncher.app.system.Space.GLOBAL
        assertTrue("grava", runBlocking { hub.tv.write(space, "fg_prova", "1") }); assertTrue("gravado", hub.tv.read(space, "fg_prova") == "1")
        runBlocking { hub.tv.undoAll() }; assertTrue("o que não existia some: ${hub.tv.read(space, "fg_prova")}", hub.tv.read(space, "fg_prova") == null)
        home(); open(Place.CENTRAL); shot("94-painel-completo", 1_500); key(back)
    }

    @Test fun t10_temas() {
        home(); key(right)
        for (t in Themes.all) { conf { it.withTheme(t.id) }; shot("tema-${t.id}", 1_500) }
        for (t in listOf("cafe", "noronha", "azulejo", "grafite")) { conf { it.withTheme(t).copy(light = LightMode.LIGHT) }; shot("tema-$t-claro", 1_500) }
        conf { it.withTheme("cafe").copy(light = LightMode.DARK) }
        // Vidro líquido em três intensidades, com janela, painel e ajustes, no claro e no escuro.
        for (dark in listOf(true, false)) {
            val m = if (dark) "escuro" else "claro"
            conf { it.withTheme("vidro").copy(light = if (dark) LightMode.DARK else LightMode.LIGHT) }; Thread.sleep(2_500)
            shot("vidro-$m-inicio", 2_500); hold(ok); shot("vidro-$m-menu", 1_600); key(back)
            open(Place.CENTRAL); shot("vidro-$m-painel", 1_600); key(back)
            open(Place.SETTINGS); shot("vidro-$m-ajustes", 1_600); key(back)
        }
        conf { it.copy(light = LightMode.DARK, glass = 100) }; Thread.sleep(2_000); key(down); shot("vidro-100-atalhos", 1_600); open(Place.SUPPORT); shot("vidro-100-apoiar", 1_800); key(back)
        conf { it.copy(glass = 30) }; open(Place.CENTRAL); shot("vidro-30-painel", 1_800); key(back)
    }

    /** O app do celular aberto ao lado: conversa com o servidor do launcher como faria na rede de casa. */
    @Test fun t11_ponte() {
        home(); open(Place.PHONE)
        val address = runBlocking { kotlinx.coroutines.withTimeoutOrNull(8_000) { hub.phone.address.first { it != null } } }
        android.util.Log.i("FGTESTE", "celular=$address")
        sh("am start -W -n com.fglauncher.ponte.teste/com.fglauncher.ponte.MainActivity -a android.intent.action.VIEW -d fgponte://tv/${address?.removePrefix("http://")}")
        shot("95-ponte", 7_000); key(back)
    }

    @Test fun t12_idiomas() {
        for (l in com.fglauncher.app.core.I18n.available(app).filter { it.base == null && it.tag != "pt-BR" }) {
            conf { it.copy(language = l.tag) }; home(); shot("idioma-${l.tag}-inicio", 700); open(Place.CENTRAL); shot("idioma-${l.tag}-painel", 700); key(back)
            com.fglauncher.app.ui.settings.openAt.value = "controle"; open(Place.SETTINGS); shot("idioma-${l.tag}-ajustes", 700); key(back, gap = 600)
        }
    }

    companion object {
        private data class Demo(val id: String, val name: String, val kind: AppKind, val a: Int, val b: Int, val mark: String)
        private val demo = listOf(
            Demo("cine", "Cine Praça", AppKind.VIDEO, 0xFFB3261E.toInt(), 0xFF5B0F12.toInt(), "tela"), Demo("radio", "Rádio Sertão", AppKind.MUSIC, 0xFF1F8A5B.toInt(), 0xFF0B3B2A.toInt(), "ondas"),
            Demo("serie", "Série+", AppKind.VIDEO, 0xFF274B9F.toInt(), 0xFF0E1C45.toInt(), "mais"), Demo("bola", "Bola em Campo", AppKind.LIVE, 0xFF2E7D32.toInt(), 0xFF133D18.toInt(), "bola"),
            Demo("fotos", "Álbum", AppKind.TOOL, 0xFFE09F3E.toInt(), 0xFF9E4A1B.toInt(), "sol"), Demo("jogo", "Pixel Mania", AppKind.GAME, 0xFF7B3FC4.toInt(), 0xFF2C1457.toInt(), "bloco"),
            Demo("noticia", "Agora News", AppKind.NEWS, 0xFF37474F.toInt(), 0xFF151C20.toInt(), "linhas"), Demo("infantil", "Turminha", AppKind.VIDEO, 0xFFEC6A9C.toInt(), 0xFF8E2458.toInt(), "balao"),
            Demo("aula", "Sala de Aula", AppKind.TOOL, 0xFF00838F.toInt(), 0xFF003F47.toInt(), "linhas"), Demo("clima", "Tempo Certo", AppKind.TOOL, 0xFF4FA3D9.toInt(), 0xFF1E5078.toInt(), "sol"), Demo("podcast", "Prosa", AppKind.MUSIC, 0xFFD2691E.toInt(), 0xFF5A2A0C.toInt(), "ondas"), Demo("arcade", "Fliper", AppKind.GAME, 0xFFC62828.toInt(), 0xFF301010.toInt(), "bloco"),
        )
        internal val start get() = Config(onboarded = true, language = "pt-BR", favorites = apps.map { it.pkg }.take(7), calmAfter = 0, city = "São Paulo", lat = -23.55, lon = -46.63,
            uses = apps.takeLast(4).mapIndexed { i, a -> a.pkg to AppUse(9 - i, System.currentTimeMillis() - i * 60_000, List(24) { 5 - i }) }.toMap(), clickSound = false, homeGuard = false)
        val apps = demo.mapIndexed { i, d -> AppEntry("demo.${d.id}", d.name, d.kind, true, false, 1_000_000L * i) }
        val inputs = listOf(InputEntry("h1", "HDMI 1", true, true), InputEntry("h2", "HDMI 2", true, false), InputEntry("h3", "HDMI 3", true, false), InputEntry("t", "TV aberta", false, true))
        val covers = demo.associate { d -> "demo.${d.id}" to AppArt(cover(d, 480, 270, true), cover(d, 192, 192, false), d.a) }
        /** Os mesmos aplicativos inventados, com os nomes de outro idioma. */
        internal fun named(names: List<String>) = demo.mapIndexed { i, d -> d.copy(name = names[i]) }.let { l -> l.mapIndexed { i, d -> AppEntry("demo.${d.id}", d.name, d.kind, true, false, 1_000_000L * i) } to l.associate { d -> "demo.${d.id}" to AppArt(cover(d, 480, 270, true), cover(d, 192, 192, false), d.a) } }

        private fun cover(d: Demo, w: Int, h: Int, text: Boolean): Bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { b ->
            val c = Canvas(b)
            c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), Paint().apply { shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), d.a, d.b, Shader.TileMode.CLAMP) })
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
            val s = if (text) 62f else 92f
            val x = if (text) 62f else w / 2f - s / 2
            val y = h / 2f - s / 2
            when (d.mark) {
                "tela" -> { p.style = Paint.Style.STROKE; p.strokeWidth = s / 9; c.drawRoundRect(RectF(x, y + s * .12f, x + s, y + s * .88f), s / 6, s / 6, p); p.style = Paint.Style.FILL; c.drawPath(android.graphics.Path().apply { moveTo(x + s * .40f, y + s * .32f); lineTo(x + s * .68f, y + s * .5f); lineTo(x + s * .40f, y + s * .68f); close() }, p) }
                "ondas" -> for (i in 0..3) { val hh = s * listOf(.4f, .9f, .6f, .3f)[i]; c.drawRoundRect(RectF(x + i * s * .28f, y + (s - hh) / 2, x + i * s * .28f + s * .15f, y + (s + hh) / 2), 9f, 9f, p) }
                "mais" -> { c.drawRoundRect(RectF(x + s * .4f, y, x + s * .6f, y + s), 9f, 9f, p); c.drawRoundRect(RectF(x, y + s * .4f, x + s, y + s * .6f), 9f, 9f, p) }
                "bola" -> { c.drawCircle(x + s / 2, y + s / 2, s / 2, p); p.color = d.b; c.drawCircle(x + s / 2, y + s / 2, s * .16f, p) }
                "sol" -> { c.drawCircle(x + s / 2, y + s / 2, s * .28f, p); for (i in 0..7) { c.save(); c.rotate(i * 45f, x + s / 2, y + s / 2); c.drawRoundRect(RectF(x + s * .46f, y - s * .02f, x + s * .54f, y + s * .14f), 6f, 6f, p); c.restore() } }
                "bloco" -> for ((i, j) in listOf(0 to 1, 1 to 1, 2 to 1, 1 to 0)) c.drawRoundRect(RectF(x + i * s * .34f, y + s * .14f + j * s * .34f, x + i * s * .34f + s * .3f, y + s * .14f + j * s * .34f + s * .3f), 7f, 7f, p)
                "balao" -> { c.drawOval(RectF(x + s * .14f, y, x + s * .86f, y + s * .82f), p); c.drawRect(x + s * .47f, y + s * .8f, x + s * .53f, y + s, p) }
                else -> for (i in 0..2) c.drawRoundRect(RectF(x, y + s * (.12f + i * .3f), x + s * listOf(1f, .72f, .9f)[i], y + s * (.27f + i * .3f)), 8f, 8f, p)
            }
            if (text) { p.color = Color.WHITE; p.style = Paint.Style.FILL; p.typeface = Typeface.create("sans-serif-medium", Typeface.BOLD); p.textSize = 50f; var size = 50f; while (p.measureText(d.name) > w - 190f) { size -= 2; p.textSize = size }; c.drawText(d.name, 150f, h / 2f + size * .35f, p) }
        }
    }
}
