package com.fglauncher.app

import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.Gravity
import android.view.KeyEvent
import android.view.WindowManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.Configurator
import com.fglauncher.app.core.Config
import com.fglauncher.app.core.I18n
import com.fglauncher.app.remote.Front
import com.fglauncher.app.slides.Aim
import com.fglauncher.app.slides.HtmlShow
import com.fglauncher.app.slides.OfficeShow
import com.fglauncher.app.slides.PdfShow
import com.fglauncher.app.slides.Talk
import com.fglauncher.app.slides.WebShow
import com.fglauncher.app.ui.PdfActivity
import com.fglauncher.app.ui.StageActivity
import com.fglauncher.app.ui.tools.ToolsActivity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** As apresentações na TV: HTML, PDF, PowerPoint e LibreOffice, só com as teclas do controle, e o celular como passador. */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class SlidesTelasTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val app = ins.targetContext.applicationContext
    private val hub get() = Hub.get(app)
    private val ok = KeyEvent.KEYCODE_DPAD_CENTER; private val back = KeyEvent.KEYCODE_BACK; private val down = KeyEvent.KEYCODE_DPAD_DOWN; private val up = KeyEvent.KEYCODE_DPAD_UP; private val right = KeyEvent.KEYCODE_DPAD_RIGHT; private val left = KeyEvent.KEYCODE_DPAD_LEFT
    private fun sh(c: String): String = ParcelFileDescriptor.AutoCloseInputStream(ins.getUiAutomation(android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES).executeShellCommand(c)).bufferedReader().readText()
    private fun shot(name: String, wait: Long = 900) { Thread.sleep(wait); sh("timeout 20 screencap -p /data/local/tmp/telas/$name.png"); Leitor(ins).confere(name) }
    private fun key(vararg codes: Int, gap: Long = 300) = codes.forEach { sh("input keyevent $it"); Thread.sleep(gap) }
    private fun log(s: String) = android.util.Log.i("FGTESTE", s)
    /** Uma tela parada prenderia o teste até o fim do prazo do aparelho. Aqui ela diz onde parou, e o teste acaba. */
    private fun <T> main(f: () -> T): T {
        var r: Result<T>? = null; val done = java.util.concurrent.CountDownLatch(1); android.os.Handler(android.os.Looper.getMainLooper()).post { r = runCatching(f); done.countDown() }
        if (!done.await(45, java.util.concurrent.TimeUnit.SECONDS)) { android.os.Looper.getMainLooper().thread.stackTrace.take(40).chunked(8).forEach { log("PAROU em " + it.joinToString(" < ")) }; Thread.sleep(500); android.os.Process.killProcess(android.os.Process.myPid()) }
        return r!!.getOrThrow()
    }
    private fun until(what: String, ms: Long = 12_000, f: () -> Boolean) { val t = SystemClock.uptimeMillis(); while (SystemClock.uptimeMillis() - t < ms) { if (main(f)) return; Thread.sleep(60) }; shot("falha-" + what.take(24).replace(Regex("[^a-zç-ú0-9]+", RegexOption.IGNORE_CASE), "-"), 0); error("não aconteceu: $what") }

    private val room = File("/sdcard/Documents"); private fun doc(n: String) = File(room, n)
    private val deckPdf = doc("Resultados do ano.pdf"); private val bookPdf = doc("Contrato deitado.pdf")

    @Before fun ready() {
        Configurator.getInstance().setWaitForIdleTimeout(0); sh("mkdir -p /data/local/tmp/telas"); sh("settings put global hide_error_dialogs 1"); sh("appops set com.fglauncher.app MANAGE_EXTERNAL_STORAGE allow")
        for (p in listOf("READ_EXTERNAL_STORAGE", "WRITE_EXTERNAL_STORAGE")) if (android.os.Build.VERSION.SDK_INT < 30) sh("pm grant com.fglauncher.app android.permission.$p")
        room.mkdirs(); for (n in listOf("aula.html", "aula.pptx", "aula.odp", "passos.pptx", "passos.odp", "intrusa.html", "video.html")) doc(n).let { f -> ins.context.assets.open(n).use { i -> f.outputStream().use(i::copyTo) } }
        pdf(deckPdf, 960, 540, 9); pdf(bookPdf, 842, 595, 4); doc("Velha.ppt").writeBytes(byteArrayOf(0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte()) + ByteArray(4_000))
        main { hub.decks.let { d -> runBlocking { d.recent(80) }.forEach(d::forget) }; for (f in listOf(deckPdf, bookPdf)) hub.readings.of(f)?.let(hub.readings::forget); hub.store.edit { Config(language = "pt-BR", onboarded = true, clickSound = false) }; I18n.load(app, "pt-BR") }
    }
    @After fun letras() = assertEquals("a letra do item em foco se lê em toda captura", emptyList<String>(), Leitor.acerto().take(12))
    @After fun out() { main { Front.now?.takeIf { it is StageActivity || it is PdfActivity || it is ToolsActivity }?.finish() }; Thread.sleep(500) }

    private fun pdf(f: File, w: Int, h: Int, n: Int) {
        val d = PdfDocument(); val t = Paint().apply { isAntiAlias = true }
        for (i in 1..n) { val p = d.startPage(PdfDocument.PageInfo.Builder(w, h, i).create()); val c = p.canvas; c.drawColor(if (i % 2 == 1) Color.rgb(16, 38, 66) else Color.rgb(250, 246, 238)); t.color = if (i % 2 == 1) Color.WHITE else Color.rgb(30, 30, 40); t.textSize = 54f; c.drawText("Resultado $i", 70f, 130f, t); t.textSize = 26f; c.drawText("Folha de slide feita para a TV", 70f, 190f, t); t.color = Color.rgb(228, 150, 70); for (k in 0..5) c.drawRect(80f + k * 120, h - 60f - (k + i) * 18, 160f + k * 120, h - 60f, t); d.finishPage(p) }
        f.outputStream().use(d::writeTo); d.close()
    }

    private val talk: Talk? get() = (Front.now as? StageActivity)?.open
    private fun enter(f: File, wait: Long = 40_000): Talk {
        val t0 = SystemClock.uptimeMillis(); main { StageActivity.show(hub, Front.now ?: app, f) }; until("abriu ${f.name}", wait) { talk?.show?.let { it.ready && it.count > 0 } == true }; val t = talk!!
        log("LEVEZA abrir ${f.name}: ${SystemClock.uptimeMillis() - t0} ms, ${t.show.count} slides, ${com.fglauncher.app.desk.Pace.memory()} MB"); return t
    }
    private fun at(t: Talk, i: Int, why: String) = until("$why: slide ${i + 1}, está no ${main { t.show.at } + 1}") { t.show.at == i }
    /** Segurar OK, como o dedo segura. */
    private fun tools() { sh("input keyevent --longpress $ok"); if (!eyes.espera(4_000) { eyes.foco() != null }) { shot("falha-ferramentas", 0); error("as ferramentas não abriram") }; Thread.sleep(400) }
    private val eyes by lazy { Leitor(ins) }
    private fun lit(what: String, code: Int = right) { for (i in 0..14) { if (eyes.foco()?.texto?.contains(what) == true) return; key(code, gap = 220) }; shot("falha-foco", 0); error("o foco não chegou a $what: ${eyes.foco()}") }
    private fun pick(what: String) { tools(); repeat(12) { key(left, gap = 60) }; lit(what); key(ok); Thread.sleep(400) }
    private fun ask(t: Talk, js: String) = main { (t.show as WebShow).glass }!!.let { g -> var r: kotlinx.serialization.json.JsonElement? = null; val done = java.util.concurrent.CountDownLatch(1); hub.scope.launchMain { r = g.ask(js); done.countDown() }; done.await(6, java.util.concurrent.TimeUnit.SECONDS); r }
    private fun kotlinx.coroutines.CoroutineScope.launchMain(f: suspend () -> Unit) = launch(kotlinx.coroutines.Dispatchers.Main) { f() }
    private fun leave(t: Talk) { key(back, gap = 500); assertTrue("um Voltar só não fecha", Front.now is StageActivity); key(back); until("dois fecham") { Front.now !is StageActivity } }

    @Test fun s01_html_so_com_o_controle() {
        val t = enter(doc("aula.html")); assertTrue(t.show is HtmlShow); assertEquals(4, main { t.show.count }); shot("s01-1-abriu", 1_200); assertEquals("a página ocupa a tela inteira, mesmo com slides esperando ao lado", "1920", ask(t, "Math.round((window.visualViewport||{width:1920}).width)").toString()); shot("s01-2-sem-a-dica", 6_500)
        key(right); at(t, 1, "a seta avança"); shot("s01-3-segundo"); assertEquals("nenhum item ainda", "0", ask(t, "document.querySelectorAll('.frag.on').length").toString())
        key(right, ok); Thread.sleep(500); assertEquals("seta e OK disparam os itens do slide", "2", ask(t, "document.querySelectorAll('.frag.on').length").toString()); assertEquals("sem trocar de slide", 1, main { t.show.at }); shot("s01-4-itens")
        key(right, right); at(t, 2, "acabaram os itens"); key(left); at(t, 1, "a seta volta")
        // Os números do controle levam direto a um slide.
        key(KeyEvent.KEYCODE_4); shot("s01-5-numero", 300); key(ok); at(t, 3, "o número leva"); shot("s01-6-quarto"); key(right); shot("s01-7-fim", 1_300)
        // As ferramentas: segurar OK, ver todos, tema, tela preta.
        tools(); shot("s01-8-ferramentas", 500); key(back); Thread.sleep(400); assertTrue("Voltar fecha as ferramentas e fica", Front.now is StageActivity)
        pick("Ver todos"); shot("s01-9-todos", 2_500); key(left, left); key(ok); at(t, 1, "a miniatura leva")
        val was = ask(t, "document.body.className"); pick("claro e escuro"); Thread.sleep(1_200); log("tema: $was para ${ask(t, "document.body.className")}, fundo ${ask(t, "getComputedStyle(document.body).backgroundColor")}"); assertTrue("o botão da própria página", ask(t, "document.body.className").toString() != was.toString()); shot("s01-10-tema")
        key(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE); until("escureceu") { t.dark }; shot("s01-11-preta", 500); key(right); until("e acende") { !t.dark }; assertEquals("sem perder o lugar", 1, main { t.show.at })
        // O botão de tela cheia da página não muda nada de lugar, e Esc chega a ela.
        ask(t, "document.getElementById('fs').click()"); Thread.sleep(600); assertEquals("true", ask(t, "!!document.fullscreenElement").toString()); shot("s01-12-tela-cheia", 300)
        leave(t); Thread.sleep(600); val again = enter(doc("aula.html")); at(again, 1, "volta de onde parou")
    }

    @Test fun s02_html_de_ma_fe() {
        main { hub.phone.key; hub.phone.start() }; val panel = runBlocking { withTimeoutOrNull(10_000) { hub.phone.address.first { it != null } } }!!.let { "http://127.0.0.1:" + it.substringAfterLast(':').trimEnd('/') + "/" }; val t = enter(doc("intrusa.html")); val visit = hub.phone.lastVisit.value
        ask(t, "prova({painel:'$panel',ajustes:'${File(app.filesDir, "config.json").path}'});1"); var got: Map<String, String> = emptyMap(); for (i in 0..24) { got = (ask(t, "document.getElementById('r').textContent") as? JsonObject)?.mapValues { it.value.jsonPrimitive.content }.orEmpty(); if (got.size >= 19) break; Thread.sleep(700) }; val said = got.entries.joinToString()
        log("a página de má-fé: $said"); shot("s02-1-intrusa", 300); assertTrue("todas as tentativas rodaram: $said", got.size >= 19); assertEquals("nada deu certo", emptyList<String>(), got.filter { "CONSEGUIU" in it.value }.keys.toList()); assertEquals("nenhum pedido chegou ao painel do celular", visit, hub.phone.lastVisit.value)
        // Ela pediu algo de fora, e o launcher perguntou à pessoa em vez de decidir sozinho.
        assertTrue("pergunta antes de buscar na internet", eyes.espera(3_000) { eyes.tem("Buscar partes na internet") }); lit("Abrir sem internet"); key(ok); Thread.sleep(700); assertFalse(eyes.tem("Buscar partes na internet"))
        // Sair para outro endereço também não: a apresentação continua na tela.
        for (way in listOf("location.href='https://example.com/'", "location.replace('file:///sdcard/')", "document.body.insertAdjacentHTML('beforeend','<a id=l href=\"intent:#Intent;component=com.fglauncher.app/.ui.SettingsActivity;end\">x</a>');document.getElementById('l').click()")) { ask(t, "$way;1"); Thread.sleep(900); assertEquals(way, "Intrusa", ask(t, "document.title").toString().trim('"')); assertTrue(Front.now is StageActivity) }
        // Uma pergunta da página não para a apresentação.
        ask(t, "setTimeout(()=>{alert('a');confirm('b');prompt('c');document.title='passou'},50);1"); Thread.sleep(900); assertEquals("passou", ask(t, "document.title").toString().trim('"')); key(right); at(t, 1, "e as teclas seguem"); shot("s02-2-segue", 300)
        // O que ela grava não é visto por outra apresentação.
        ask(t, "localStorage.setItem('segredo','1');1"); leave(t); val u = enter(doc("aula.html")); assertEquals("null", ask(u, "localStorage.getItem('segredo')").toString())
    }

    /** Uma página montada como as dos vídeos do Fernando: cortina entre os slides, letras do Google, endereço que muda sozinho. */
    @Test fun s12_html_como_os_do_canal() {
        val t = enter(doc("video.html")); assertTrue("as letras do Google pedem licença", eyes.espera(8_000) { eyes.tem("Buscar partes na internet") }); shot("s12-1-pergunta", 300); lit("Abrir sem internet"); key(ok); Thread.sleep(700); assertEquals(4, main { t.show.count }); assertEquals("É pesado", main { t.show.title(1) })
        key(right); at(t, 1, "avança"); key(right, right, gap = 1_200); at(t, 3, "OK e seta"); shot("s12-2-fim"); main { t.go(1) }; at(t, 1, "vai direto"); shot("s12-3-direto", 1_200); main { t.go(0) }; at(t, 0, "volta ao começo"); key(KeyEvent.KEYCODE_PAGE_DOWN); at(t, 1, "o passador do computador também serve"); leave(t); Thread.sleep(500)
        val u = enter(doc("video.html")); assertFalse("não pergunta de novo", eyes.espera(3_000) { eyes.tem("Buscar partes na internet") }); at(u, 1, "volta de onde parou")
    }

    @Test fun s03_powerpoint() {
        val t = enter(doc("aula.pptx")); assertTrue(t.show is OfficeShow); assertEquals(8, main { t.show.count }); shot("s03-01", 7_500)
        for (i in 1..7) { key(right); at(t, i, "avança"); shot("s03-0${i + 1}", 1_300) }
        key(right); shot("s03-10-fim", 700); assertTrue("o fim não fecha sozinho", Front.now is StageActivity)
        // Todas as miniaturas aparecem de verdade.
        pick("Ver todos"); shot("s03-11-todos", 5_000); val leaves = (0 until 8).map { i -> runBlocking { withTimeoutOrNull(15_000) { t.leaf(i) } } }; if (main { (t.show as OfficeShow).light }) assertTrue("com pouca memória, os títulos", eyes.tem("Receita e despesa")) else { assertEquals("miniaturas", emptyList<Int>(), leaves.indices.filter { leaves[it] == null }); assertTrue("cada uma é uma", leaves.map { it!!.contentHashCode() }.toSet().size == 8) }; key(back); Thread.sleep(400)
        // O apontador, com as setas do controle.
        pick("Apontador laser"); until("laser") { t.aim == Aim.DOT }; val x = main { t.x }; sh("input keyevent --longpress $right"); Thread.sleep(300); assertTrue("a seta move o ponto", main { t.x } > x); assertEquals("e não troca de slide", 7, main { t.show.at }); shot("s03-12-laser", 100); key(back); until("Voltar guarda") { t.aim == Aim.OFF }
        pick("Holofote"); until("holofote") { t.aim == Aim.SPOT }; key(up, up); shot("s03-13-holofote", 300); key(ok); Thread.sleep(300); key(back); until("apagou") { t.aim == Aim.OFF }
        leave(t)
    }

    @Test fun s04_passos_e_passagens() {
        for (n in listOf("passos.pptx", "passos.odp")) { val e = n.substringAfter('.'); val t = enter(doc(n)); assertEquals(4, main { t.show.count }); shot("s04-$e-1", 6_800)
            key(right); Thread.sleep(600); assertEquals("o primeiro ponto entra no mesmo slide", 0 to 1, main { t.show.at to t.show.step }); shot("s04-$e-2", 300); key(right, right, gap = 700); assertEquals(0 to 3, main { t.show.at to t.show.step }); key(left); Thread.sleep(500); assertEquals("voltar desfaz um passo", 0 to 2, main { t.show.at to t.show.step }); key(right, right, gap = 700)
            at(t, 1, "passou"); shot("s04-$e-3", 1_300); key(right); shot("s04-$e-4", 1_500); key(right); shot("s04-$e-5", 1_300); key(right); at(t, 2, "terceiro"); shot("s04-$e-6", 1_100); key(right); at(t, 3, "quarto"); assertEquals("Agradecer à turma e abrir para perguntas.", main { t.show.notes(3) })
            key(KeyEvent.KEYCODE_1, ok); at(t, 0, "o número volta ao começo"); assertEquals("do primeiro passo", 0, main { t.show.step }); leave(t); Thread.sleep(500) }
        val t = enter(doc("aula.odp")); shot("s04-aula-1", 7_000); key(right, right, gap = 700); at(t, 2, "terceiro"); shot("s04-aula-3", 1_200); main { t.go(4) }; at(t, 4, "quinto"); shot("s04-aula-5", 1_200); main { t.go(5) }; at(t, 5, "sexto"); shot("s04-aula-6", 1_200)
    }

    /** Um clique duplo na mesa abre a apresentação em tela cheia, e Voltar devolve à mesa. */
    @Test fun s13_da_mesa() {
        main { com.fglauncher.app.desk.Desk.enter(hub) }; until("a mesa abriu") { Front.now is com.fglauncher.app.desk.DesktopActivity }; Thread.sleep(1_500)
        main { com.fglauncher.app.desk.openFile(hub, hub.desk, doc("aula.pptx")) }; until("abriu da mesa", 40_000) { talk?.show?.let { it.ready && it.count > 0 } == true }
        val t = talk!!; shot("s13-da-mesa"); main { t.go(0) }; key(right); at(t, 1, "a seta avança"); leave(t); until("volta à mesa") { Front.now is com.fglauncher.app.desk.DesktopActivity }; shot("s13-de-volta")
        // Um vídeo aberto pela mesa volta para ela do mesmo jeito.
        doc("Filme.mp4").writeBytes(ByteArray(900)); main { com.fglauncher.app.desk.openFile(hub, hub.desk, doc("Filme.mp4")) }; until("o reprodutor abriu") { Front.now is com.fglauncher.app.ui.PlayerActivity }; Thread.sleep(1_200)
        main { Front.now?.takeIf { it is com.fglauncher.app.ui.PlayerActivity }?.finish() }; until("volta do vídeo à mesa") { Front.now is com.fglauncher.app.desk.DesktopActivity }; doc("Filme.mp4").delete(); main { Front.now?.finish() }
    }

    @Test fun s05_pdf_que_nasceu_como_slides() {
        val t = enter(deckPdf); assertTrue("um PDF de 16:9 abre como apresentação", t.show is PdfShow); assertEquals(9, main { t.show.count }); shot("s05-1-abriu", 1_000); key(right); at(t, 1, "avança"); shot("s05-2-segundo", 7_000); key(right, right, right, gap = 90); at(t, 4, "toques seguidos não se perdem"); key(left); at(t, 3, "volta"); shot("s05-3-quarto")
        pick("Ver todos"); shot("s05-4-todos", 1_800); key(back, gap = 500); assertTrue("um Voltar fecha os slides todos", eyes.espera(2_000) { eyes.foco() == null }); tools(); key(back, gap = 500); assertTrue("um Voltar fecha as ferramentas", eyes.espera(2_000) { eyes.foco() == null } && Front.now is StageActivity); pick("Ler como documento"); until("vai para o leitor", 20_000) { (Front.now as? PdfActivity)?.open?.origin?.path == deckPdf.path }; shot("s05-5-leitor", 1_200)
        // A escolha fica guardada, e o leitor leva de volta à apresentação.
        main { Front.now?.finish() }; Thread.sleep(800); main { StageActivity.show(hub, app, deckPdf) }; until("agora abre para ler", 20_000) { (Front.now as? PdfActivity)?.open?.origin?.path == deckPdf.path }; Thread.sleep(800); key(ok); Thread.sleep(700); lit("Apresentar"); shot("s05-6-botao", 300); key(ok); until("e apresenta", 20_000) { talk?.show?.ready == true }; shot("s05-7-de-volta"); main { Front.now?.finish() }; Thread.sleep(700)
        // A folha A4 deitada, de contrato, continua abrindo no leitor de sempre.
        main { StageActivity.show(hub, app, bookPdf) }; until("o contrato abre para ler", 20_000) { (Front.now as? PdfActivity)?.open?.origin?.path == bookPdf.path }; shot("s05-8-contrato")
    }

    @Test fun s06_ppt_antigo_e_arquivo_ruim() {
        main { StageActivity.show(hub, app, doc("Velha.ppt")) }; assertTrue("explica o .ppt", eyes.espera(15_000) { eyes.tem("PowerPoint antigo") }); shot("s06-1-ppt"); assertTrue(eyes.tem(".pptx ou PDF")); key(ok); until("Voltar sai") { Front.now !is StageActivity }; Thread.sleep(500)
        val bad = doc("Cortada.pptx").apply { writeBytes(doc("aula.pptx").readBytes().copyOf(30_000)) }; main { StageActivity.show(hub, app, bad) }; assertTrue("diz que não abriu", eyes.espera(15_000) { eyes.tem("não abriu") }); shot("s06-2-cortada"); main { Front.now?.finish() }; Thread.sleep(500)
        val shut = doc("Trancada.pptx").apply { writeBytes(doc("Velha.ppt").readBytes()) }; main { StageActivity.show(hub, app, shut) }; assertTrue("diz que tem senha", eyes.espera(15_000) { eyes.tem("pede uma senha") }); main { Front.now?.finish() }; shut.delete(); Thread.sleep(500)
        main { StageActivity.show(hub, app, doc("Sumiu.pptx")) }; assertTrue(eyes.espera(15_000) { eyes.tem("não está mais aqui") }); main { Front.now?.finish() }; bad.delete()
    }

    @Test fun s07_abrir_com_e_a_ferramenta() {
        val pm = app.packageManager; fun opens(mime: String, u: String = "content://x/y") = pm.queryIntentActivities(Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(u), mime), 0).any { it.activityInfo.packageName == app.packageName && it.activityInfo.name.endsWith("OpenActivity") }
        for (m in listOf("text/html", "application/pdf", "application/vnd.openxmlformats-officedocument.presentationml.presentation", "application/vnd.oasis.opendocument.presentation", "application/vnd.ms-powerpoint")) assertTrue("o Android oferece o FG Launcher para $m", opens(m)); assertFalse(opens("image/png"))
        sh("am start -a android.intent.action.VIEW -t text/html -d file:///sdcard/Documents/aula.html -n com.fglauncher.app/.ui.OpenActivity"); until("abriu pelo caminho", 25_000) { talk?.show?.ready == true && talk?.show?.count == 4 }; shot("s07-1-abrir-com"); main { Front.now?.finish() }; Thread.sleep(700)
        // Os arquivos do próprio launcher não saem por esta porta.
        sh("am start -a android.intent.action.VIEW -t text/html -d file://${File(app.filesDir, "config.json").path} -n com.fglauncher.app/.ui.OpenActivity"); Thread.sleep(2_500); assertFalse("não abre os ajustes", Front.now is StageActivity)
        app.startActivity(Intent(app, ToolsActivity::class.java).putExtra("tool", "slides").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); val found = eyes.espera(25_000) { eyes.tem("Na TV e nos pendrives") && eyes.tem("PowerPoint") }; shot("s07-2-ferramenta", 1_500); assertTrue("a ferramenta acha os arquivos: ${eyes.pecas().map { it.texto }}", found); assertTrue("a aberta há pouco vem antes", eyes.tem("Abertas há pouco")); assertFalse("o contrato não é apresentação", eyes.tem("Contrato deitado"))
        for (i in 0..14) { val on = eyes.foco()?.texto.orEmpty(); if ("PowerPoint" in on && "antigo" !in on) break; key(down) }; shot("s07-3-lista", 400); key(ok); until("abriu pela lista", 30_000) { talk?.show?.ready == true }; shot("s07-4-abriu")
    }

    // ---- A amostra que vem com o launcher ----

    /**
     * O navegador do Android, em qualquer página, fica uns segundos ligado à letra dos emojis dos serviços do Google, e o Android encerra quem está
     * ligado a eles quando eles caem. No Android 14 emulado eles recomeçam sozinhos uma vez depois de ligar: aqui isso é feito antes, para não cair no meio.
     */
    private fun servicosDePe() {
        fun pid() = sh("pidof com.google.android.gms.persistent").trim()
        if (pid().isEmpty()) return
        sh("am force-stop com.google.android.gms"); Thread.sleep(1_000); var antes = pid(); var desde = SystemClock.uptimeMillis(); val fim = desde + 60_000
        while (SystemClock.uptimeMillis() < fim) { Thread.sleep(1_000); val p = pid(); if (p != antes) { antes = p; desde = SystemClock.uptimeMillis() }; if (SystemClock.uptimeMillis() - desde > 15_000) break }
        log("LETRAS serviços do Google de pé: ${antes.ifEmpty { "parados" }}")
    }

    /** Pela ferramenta, só com o controle: a amostra é a primeira linha, já em foco, abre num OK e começa sempre do começo. */
    @Test fun s14_amostra() {
        fun ferramenta() { app.startActivity(Intent(app, ToolsActivity::class.java).putExtra("tool", "slides").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); assertTrue("a amostra é a primeira e já vem em foco: ${eyes.pecas().map { it.texto }}", eyes.espera(20_000) { "FG Launcher ${BuildConfig.VERSION_NAME}" in eyes.foco()?.texto.orEmpty() }) }
        servicosDePe(); ferramenta(); shot("s14-00-ferramenta", 700)
        val t0 = SystemClock.uptimeMillis(); key(ok, gap = 0); until("abriu num OK", 40_000) { talk?.show?.let { it.ready && it.count > 9 } == true }; val t = talk!!; val n = main { t.show.count }; log("LEVEZA amostra: ${SystemClock.uptimeMillis() - t0} ms até abrir, $n slides, ${com.fglauncher.app.desk.Pace.memory()} MB, tv fraca ${com.fglauncher.app.system.Fluid.weak(app)}; na página ${ask(t, "(()=>{const p=performance.timing,z=p.navigationStart;return [p.responseEnd-z,p.domInteractive-z,p.loadEventEnd-z].join(' ')})()")} ms")
        assertFalse("não pede nada da internet", main { (t.show as HtmlShow).wants }); assertEquals("no idioma do launcher", "pt-BR", ask(t, "document.documentElement.lang").toString()); assertEquals("FG Launcher ${BuildConfig.VERSION_NAME}", main { t.show.name }); shot("s14-01-0", 2_600)
        // O teto desta TV: uma única peça do tamanho da tela, sem mais nada. É com ele que a amostra se compara.
        ask(t, "(()=>{const d=document,p=d.querySelector('#palco');p.style.display='none';const e=d.createElement('div');e.style.cssText='position:fixed;left:0;top:0;width:100%;height:100%;background:#4a3325';d.body.appendChild(e);e.animate([{transform:'none'},{transform:'translate3d(300px,0,0)'}],{duration:900,iterations:9,direction:'alternate'});setTimeout(()=>{e.remove();p.style.display=''},3400)})()"); Thread.sleep(600)
        log("LEVEZA amostra teto da TV: ${quadros(t)}"); Thread.sleep(900); val rate = ArrayList<Int>()
        for (i in 1 until n) { key(right, gap = 0); at(t, i, "a seta avança"); shot("s14-%02d-0".format(i + 1), 2_300)
            // Quantos quadros a TV mostra com a cena andando, sem captura no meio.
            ask(t, "(()=>{let n=0,a=0,p=0,m=0;window.__r=0;const f=t=>{if(!a)a=t;else{n++;m=Math.max(m,t-p)}p=t;if(t-a<2000)requestAnimationFrame(f);else window.__r=Math.round(n*1000/(t-a))+' maior espera '+Math.round(m)};requestAnimationFrame(f)})()"); Thread.sleep(2_500); val r = ask(t, "window.__r").toString().trim('"'); assertTrue("a imagem parou no slide ${i + 1}", r != "0"); r.substringBefore(' ').toIntOrNull()?.let(rate::add)
            log("LEVEZA amostra slide ${i + 1} ${main { t.show.title(i) }.take(30)}: $r ms"); shot("s14-%02d-1".format(i + 1), 0) }
        log("LEVEZA amostra: ${rate.sorted()} quadros por segundo, leve ${ask(t, "document.documentElement.classList.contains('leve')")}, ${com.fglauncher.app.desk.Pace.memory()} MB no fim")
        assertTrue("as anotações dizem onde fica: ${main { t.show.notes(2) }}", main { (0 until t.show.count).any { "Painel rápido" in t.show.notes(it) } }); main { t.go(4) }; at(t, 4, "direto a um slide"); Thread.sleep(900); key(left); at(t, 3, "a seta volta"); key(ok); at(t, 4, "OK avança"); leave(t)
        assertFalse("não ocupa as abertas há pouco", runBlocking { hub.decks.recent(80) }.any { "FG Launcher" in it.name })
        ferramenta(); key(ok, gap = 0); until("abre de novo", 30_000) { talk?.let { it !== t && it.show.ready && it.show.count == n } == true }; assertEquals("sempre do começo", 0, main { talk!!.show.at })
    }

    /**
     * A primeira passagem de cada slide contra a segunda: quanto tempo a imagem ficou parada, somado e no pior momento, da tecla até três segundos
     * depois. A primeira volta é a de quem abriu a apresentação agora.
     */
    @Test fun s16_primeira_passagem() {
        servicosDePe(); val f = runBlocking { com.fglauncher.app.slides.Sample.ready(hub) }!!; main { StageActivity.open(app, f, 0) }; until("abriu", 40_000) { talk?.show?.let { it.ready && it.count > 9 } == true }; val t = talk!!; val n = main { t.show.count }; Thread.sleep(6_000)
        // O que atrasa com a cortina fechada ninguém vê: conta-se à parte, desde a troca do slide até a primeira peça da cortina começar a sair.
        val olho = "(()=>{let a=0,p=0,s=document.querySelector('.slide.na'),d=0;const g=window.__g=[],v=window.__v=[],l=window.__l=[];window.__c=0;const c=document.querySelector('#cortina'),i=performance.now();" +
            "if(!window.__anima){const o=window.__anima=Element.prototype.animate;Element.prototype.animate=function(){if(window.__tapa&&this.parentElement===c)window.__tapa=false;return o.apply(this,arguments)}}window.__tapa=false;" +
            "const f=x=>{const n=document.querySelector('.slide.na');if(n!==s){s=n;d=1;l.push(Math.round(x-i)+' troca');if(c.childElementCount)window.__tapa=true}if(!a)a=x;else{g.push(Math.round(x-p));if(x-p>140)l.push(Math.round(x-i)+(window.__tapa?' coberto':' à vista')+' parou '+Math.round(x-p));if(!window.__tapa&&!d)v.push(Math.round(x-p));if(d&&!window.__tapa)l.push(Math.round(x-i)+' abre')}d=window.__tapa?1:0;p=x;if(!window.__c&&x-i>400&&c.style.display==='none')window.__c=Math.round(x-i);if(x-i<3000)requestAnimationFrame(f)};requestAnimationFrame(f)})()"
        fun numeros(js: String) = ask(t, js).toString().trim('"', '[', ']').split(',').mapNotNull { it.trim().toIntOrNull() }
        val voltas = List(2) { v ->
            if (v == 1) { main { t.go(0) }; at(t, 0, "de volta ao começo"); Thread.sleep(6_000) }
            (1 until n).map { i -> sh("dumpsys gfxinfo com.fglauncher.app reset"); ask(t, olho); key(right, gap = 0); at(t, i, "avança"); Thread.sleep(3_400); val g = numeros("window.__g"); val c = numeros("window.__c").firstOrNull() ?: 0; val vista = numeros("window.__v")
                val x = sh("dumpsys gfxinfo com.fglauncher.app"); fun de(k: String) = Regex("$k: (\\d+)").find(x)?.groupValues?.get(1) ?: "?"
                val parada = g.filter { it > 34 }.sumOf { it - 17 }; log("PASSAGEM ${v + 1} slide ${i + 1}: parada $parada ms, pior ${g.maxOrNull()} ms, cortina $c ms, ${g.size} quadros; à vista: parada ${vista.filter { it > 34 }.sumOf { it - 17 }} ms, pior ${vista.maxOrNull()} ms [${ask(t, "window.__l.join(', ')")}]; interface ${de("Total frames rendered")} quadros, ${de("Janky frames")} atrasados"); listOf(parada, g.maxOrNull() ?: 0, c, vista.filter { it > 34 }.sumOf { it - 17 }, vista.maxOrNull() ?: 0) } }
        for ((v, l) in voltas.withIndex()) log("PASSAGEM volta ${v + 1}: parada média ${l.map { it[0] }.average().toInt()} ms, pior média ${l.map { it[1] }.average().toInt()} ms, pior ${l.maxOf { it[1] }} ms, cortina média ${l.map { it[2] }.average().toInt()} ms; à vista: parada média ${l.map { it[3] }.average().toInt()} ms, pior média ${l.map { it[4] }.average().toInt()} ms, pior ${l.maxOf { it[4] }} ms")
        leave(t)
    }

    private fun quadros(t: Talk): String { ask(t, "(()=>{let n=0,a=0,p=0,m=0;window.__r=0;const f=t=>{if(!a)a=t;else{n++;m=Math.max(m,t-p)}p=t;if(t-a<1500)requestAnimationFrame(f);else window.__r=Math.round(n*1000/(t-a))+' maior espera '+Math.round(m)};requestAnimationFrame(f)})()"); Thread.sleep(2_600); return ask(t, "window.__r+' '+document.visibilityState").toString() }

    /** Em alemão, árabe e japonês: o texto da amostra segue o launcher, e o árabe vem da direita para a esquerda. */
    @Test fun s15_amostra_em_outros_idiomas() {
        servicosDePe()
        for (tag in listOf("de-DE", "ar", "ja-JP")) {
            main { hub.store.edit { it.copy(language = tag) }; I18n.load(app, tag) }; val f = runBlocking { com.fglauncher.app.slides.Sample.ready(hub) }!!; main { StageActivity.open(app, f, 0) }; until("abriu em $tag", 40_000) { talk?.show?.let { it.ready && it.count > 9 } == true }; val t = talk!!
            assertEquals(tag, ask(t, "document.documentElement.lang").toString()); for (i in listOf(2, 4, 13)) { main { t.go(i) }; at(t, i, "vai"); shot("s15-$tag-${i + 1}", 6_500) }
            key(right); at(t, 14, "a seta para a direita avança em $tag, como nas outras apresentações"); key(left); at(t, 13, "e a da esquerda volta"); main { Front.now?.finish() }; until("fechou") { Front.now !is StageActivity }; Thread.sleep(500)
        }
    }

    // ---- O celular ----

    private fun panel(): String { main { hub.phone.key; hub.phone.start() }; return runBlocking { withTimeoutOrNull(10_000) { hub.phone.address.first { it != null } } }!!.let { "http://127.0.0.1:" + it.substringAfterLast(':').trimEnd('/') + "/" } }
    private fun call(u: String, body: ByteArray? = null): Pair<Int, ByteArray> { val c = URL(u).openConnection() as HttpURLConnection; c.readTimeout = 30_000; if (body != null) { c.requestMethod = "POST"; c.doOutput = true; c.setFixedLengthStreamingMode(body.size); c.outputStream.use { it.write(body) } }; val n = c.responseCode; return n to (if (n < 400) c.inputStream else c.errorStream)?.use { it.readBytes() }.let { it ?: ByteArray(0) } }
    private fun told(u: String, v: Int = 0): JsonObject = kotlinx.serialization.json.Json.parseToJsonElement(String(call("${u}deck?v=$v").second)).jsonObject
    private fun JsonObject.s(k: String) = this[k]?.jsonPrimitive?.content

    @Test fun s08_celular_envia_e_comanda() {
        val u = panel(); val file = doc("aula.pptx").readBytes(); val t0 = SystemClock.uptimeMillis(); val (code, r) = call("${u}upload?kind=deck&name=" + Uri.encode("Aula do celular.pptx"), file); assertEquals(200, code); assertTrue(String(r), "Abrindo" in String(r))
        until("abriu sozinha", 40_000) { talk?.show?.ready == true }; log("LEVEZA do envio até o primeiro slide: ${SystemClock.uptimeMillis() - t0} ms"); val t = talk!!; assertEquals("Aula do celular", main { t.show.name })
        val a = told(u); assertEquals("true", a.s("open")); assertEquals("8", a.s("n")); assertEquals("0", a.s("i")); val (c1, pic) = run { var p = call("${u}deck/pic"); for (i in 0..20) { if (p.first == 200) break; Thread.sleep(400); p = call("${u}deck/pic") }; p }; assertEquals("a imagem do slide", 200, c1); val b = BitmapFactory.decodeByteArray(pic, 0, pic.size); assertTrue("${b.width}x${b.height}", b.width in 380..960)
        for (what in listOf("next", "next", "prev")) assertEquals(what, 200, call("${u}deck/$what", ByteArray(0)).first); at(t, 1, "avançar, avançar, voltar"); val s = told(u); assertEquals("1", s.s("i")); assertTrue("as anotações vão só para o celular: ${s.s("notes")}", "PPA e LOA" in s.s("notes").orEmpty())
        // A resposta que espera chega na hora da mudança, e não no fim do prazo.
        val v = s.s("v")!!.toInt(); val turned = java.util.concurrent.atomic.AtomicLong(); val press = Thread { Thread.sleep(700); key(right, gap = 0) }.apply { start() }; Thread { while (turned.get() == 0L) { if (t.show.at == 2) turned.set(SystemClock.uptimeMillis()) else Thread.sleep(15) } }.apply { isDaemon = true; start() }
        val w0 = SystemClock.uptimeMillis(); var n = told(u, v); while (n.s("i") == "1" && SystemClock.uptimeMillis() - w0 < 20_000) n = told(u, n.s("v")!!.toInt()); val heard = SystemClock.uptimeMillis(); assertEquals("o celular soube do slide novo", "2", n.s("i")); Thread.sleep(60); val late = heard - turned.get(); log("LEVEZA o celular soube em $late ms"); assertTrue("avisou $late ms depois", late < 1_500)
        press.join(); at(t, 2, "a seta do controle")
        call("${u}deck/go?i=5", ByteArray(0)); at(t, 5, "ir para"); call("${u}deck/spot", ByteArray(0)); until("holofote") { t.aim == Aim.SPOT }; call("${u}deck/dark", ByteArray(0)); until("escureceu") { t.dark }; call("${u}deck/dark", ByteArray(0)); call("${u}deck/off", ByteArray(0)); until("apagou") { t.aim == Aim.OFF && !t.dark }
        val (c2, leaf) = call("${u}deck/pic?i=2"); if (main { (t.show as OfficeShow).light }) assertEquals("com pouca memória, só os títulos", 404, c2) else { assertEquals("miniatura", 200, c2); val small = BitmapFactory.decodeByteArray(leaf, 0, leaf.size); assertTrue(small.width in 200..480); for ((px, py) in listOf(3 to 3, 3 to small.height / 2, small.width / 2 to 3, small.width - 4 to small.height - 4)) assertTrue("a miniatura está inteira em $px,$py", Color.red(small.getPixel(px, py)) > 240) }; assertEquals(200, call("${u}deck/inventado", ByteArray(0)).first); assertEquals("um pedido sem função não muda nada", 5, main { t.show.at })
        // O mesmo arquivo, corrigido e enviado de novo, troca o que está na tela.
        call("${u}upload?kind=deck&name=" + Uri.encode("Aula do celular.pptx"), doc("passos.pptx").readBytes()); until("trocou pelo novo", 30_000) { talk?.let { it !== t && it.show.ready && it.show.count == 4 } == true }
        call("${u}upload?kind=deck&name=" + Uri.encode("lista.txt"), "leite".toByteArray()).let { assertTrue(String(it.second), "não é uma apresentação" in String(it.second)) }; call("${u}deck/exit", ByteArray(0)); until("encerrou") { Front.now !is StageActivity }; assertEquals("false", told(u, 1).s("open"))
    }

    /** A página de verdade do celular, aberta num canto da tela, comandando a TV pela rede. */
    @Test fun s09_a_pagina_do_celular_e_a_tv() {
        val u = panel(); val t = enter(doc("aula.pptx")); val stage = Front.now!!; var web: WebView? = null; val d = app.resources.displayMetrics
        // Do tamanho de um celular, 390 por 800, e encolhida para caber ao lado do slide.
        val w = (390 * d.density).toInt(); val h = (800 * d.density).toInt(); val k = d.heightPixels * 0.94f / h; val frame = android.widget.FrameLayout(stage)
        main { web = WebView(stage).apply { settings.javaScriptEnabled = true; settings.domStorageEnabled = true; webViewClient = WebViewClient(); pivotX = 0f; pivotY = 0f; scaleX = k; scaleY = k; loadUrl("$u#apresentar") }; frame.addView(web, android.widget.FrameLayout.LayoutParams(w, h))
            stage.windowManager.addView(frame, WindowManager.LayoutParams((w * k).toInt(), (h * k).toInt(), WindowManager.LayoutParams.TYPE_APPLICATION_PANEL, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED, android.graphics.PixelFormat.OPAQUE).apply { gravity = Gravity.END or Gravity.CENTER_VERTICAL; x = 24; token = stage.window.decorView.windowToken }) }
        fun js(s: String): String { var r = ""; val l = java.util.concurrent.CountDownLatch(1); main { web!!.evaluateJavascript(s) { r = it.orEmpty(); l.countDown() } }; l.await(8, java.util.concurrent.TimeUnit.SECONDS); return r }
        fun wait(what: String, s: String, ms: Long = 20_000) { val e = SystemClock.uptimeMillis() + ms; while (SystemClock.uptimeMillis() < e) { if (js(s) == "true") return; Thread.sleep(250) }; shot("falha-pagina", 0); error("na página do celular não aconteceu: $what") }
        try {
            main { web!!.evaluateJavascript("try{localStorage.setItem('fg-cheia','0')}catch(e){}", null) }; wait("o passador abriu", "document.body.classList.contains('ap')&&document.getElementById('quantos').textContent==='1 / 8'"); wait("o slide apareceu", "document.getElementById('slide').naturalWidth>300", 30_000); shot("s09-1-passador", 2_500)
            js("document.getElementById('depois').click()"); at(t, 1, "o botão Avançar"); wait("a página acompanha", "document.getElementById('quantos').textContent==='2 / 8'&&document.getElementById('nota').textContent.includes('PPA e LOA')"); shot("s09-2-anotacoes", 4_000)
            // O dedo no slide da página acende o laser na TV, no mesmo lugar.
            js("(()=>{const e=document.getElementById('tela'),r=e.getBoundingClientRect(),f=(t,x,y)=>e.dispatchEvent(new PointerEvent(t,{pointerId:7,bubbles:true,cancelable:true,clientX:r.left+r.width*x,clientY:r.top+r.height*y}));e.setPointerCapture=()=>{};f('pointerdown',.3,.3);f('pointermove',.62,.44);window.larga=()=>f('pointerup',.62,.44)})()")
            until("o laser acendeu na TV") { t.aim == Aim.DOT }; js("(()=>{const e=document.getElementById('tela'),r=e.getBoundingClientRect();e.dispatchEvent(new PointerEvent('pointermove',{pointerId:7,bubbles:true,clientX:r.left+r.width*.62,clientY:r.top+r.height*.44}))})()"); until("no lugar do dedo: ${main { t.x }} ${main { t.y }}") { kotlin.math.abs(t.x - 0.62f) < 0.02f && kotlin.math.abs(t.y - 0.44f) < 0.03f }; shot("s09-3-laser", 200); js("larga()"); until("solto, o laser apaga") { t.aim == Aim.OFF }
            js("document.getElementById('todos').click()"); wait("as miniaturas chegam", "document.querySelectorAll('#filme img').length>=6", 40_000); shot("s09-4-miniaturas", 800); js("document.querySelector('#filme button:nth-child(6)').click()"); at(t, 5, "a miniatura leva"); shot("s09-5-sexto", 2_500)
            js("document.getElementById('fim').click()"); Thread.sleep(400); assertTrue("um toque só não encerra", Front.now is StageActivity)
            log("LEVEZA com o passador aberto: ${com.fglauncher.app.desk.Pace.memory()} MB")
        } finally { main { runCatching { stage.windowManager.removeViewImmediate(frame); web!!.destroy() } } }
    }

    /** O pendrive de mentira. Numa TV simulada lenta ele demora a aparecer, e às vezes é preciso pedi-lo de novo. */
    private fun disco(): String? {
        for (i in 0..20) {
            sh("sm list-disks").trim().lines().lastOrNull { it.startsWith("disk:") }?.let { return it }
            if (i % 7 == 6) { sh("sm set-virtual-disk false"); Thread.sleep(800); sh("sm set-virtual-disk true") }
            Thread.sleep(1_500)
        }
        return null
    }

    @Test fun s10_do_pendrive() {
        // A tela já aberta percebe o pendrive que acabou de ser ligado.
        app.startActivity(Intent(app, ToolsActivity::class.java).putExtra("tool", "slides").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); assertTrue("diz o que fazer com um pendrive", eyes.espera(25_000) { eyes.tem("Ligue um pendrive na entrada USB da TV") })
        log("disco: " + sh("sm set-virtual-disk true")); Thread.sleep(2_500); val disk = disco() ?: error("sem disco"); sh("sm partition $disk public"); var v: com.fglauncher.app.files.Volume? = null
        for (i in 0 until 60) { v = hub.files.volumes().firstOrNull { it.removable && it.root.canRead() }; if (v != null) break; Thread.sleep(400) }; assertNotNull("pendrive", v); Thread.sleep(800); val f = File(v!!.root, "Aula do pendrive.pptx"); doc("aula.pptx").copyTo(f, true); sh("sync")
        assertTrue("a tela aberta percebeu: ${eyes.textos()}", eyes.espera(15_000) { eyes.tem("Escolha uma apresentação do pendrive") }); shot("s10-0-percebeu", 500); main { Front.now?.finish() }; Thread.sleep(700)
        app.startActivity(Intent(app, ToolsActivity::class.java).putExtra("tool", "slides").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); assertTrue("aparece na ferramenta", eyes.espera(25_000) { eyes.tem("Aula do pendrive") }); shot("s10-1-ferramenta", 500)
        lit("Escolha uma apresentação do pendrive", down); key(ok); assertTrue("as pastas do pendrive", eyes.espera(9_000) { eyes.tem("Aparecem aqui os arquivos") && eyes.tem("Aula do pendrive") }); shot("s10-1-pastas"); key(back); Thread.sleep(700)
        val t = enter(f); shot("s10-2-abriu"); log("retirar: " + sh("sm set-virtual-disk false")); Thread.sleep(6_000); assertTrue("o launcher continua de pé e a aula, aberta", Front.now is StageActivity && talk === t)
        main { t.go(6) }; at(t, 6, "continua lendo depois de retirado"); shot("s10-3-retirado", 1_200); main { Front.now?.finish() }; until("a cópia de passagem foi apagada", 15_000) { File(app.cacheDir, "pdf").list().isNullOrEmpty() }
    }

    /** A primeira tela diz que há apresentações na TV e no pendrive, mesmo sem nenhuma, e leva às pastas só com o controle. */
    @Test fun s17_arquivos_da_tv() {
        val pasta = File(room, "Aulas/Física"); pasta.mkdirs(); doc("aula.pptx").copyTo(File(pasta, "Ondas.pptx"), true); File(pasta, "Lista de compras.txt").writeText("pão"); File(room, "Aulas/Vazia").mkdirs()
        main { hub.files.staged = false }
        fun ferramenta() { app.startActivity(Intent(app, ToolsActivity::class.java).putExtra("tool", "slides").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); assertTrue("abre com foco", eyes.espera(15_000) { eyes.tem("Enviar do celular") && eyes.foco() != null }) }
        ferramenta(); assertTrue("sem permissão, os caminhos já aparecem: ${eyes.textos()}", eyes.tem("Arquivos da TV") && eyes.tem("Pendrive") && eyes.tem("Permita o acesso aos arquivos")); shot("s17-1-sem-permissao", 900)
        main { hub.files.staged = null; Front.now?.finish() }; Thread.sleep(700); ferramenta()
        assertTrue("diz o que fazer com um pendrive: ${eyes.textos()}", eyes.tem("Ligue um pendrive na entrada USB da TV")); shot("s17-2-com-permissao", 900); lit("Arquivos da TV", down); key(ok); assertTrue("abre as pastas", eyes.espera(9_000) { eyes.tem("Aparecem aqui os arquivos") && eyes.tem("Documents") }); shot("s17-3-pastas", 900)
        lit("Documents", down); key(ok); assertTrue("abre a pasta: ${eyes.textos()}", eyes.espera(20_000) { eyes.tem("Pasta de cima") && eyes.tem("aula") }); shot("s17-4-documentos"); lit("passos", down); assertFalse("a página comum de internet e o que não é apresentação ficam de fora", eyes.tem("Lista de compras"))
        lit("Aulas", down); key(ok); assertTrue(eyes.espera(6_000) { eyes.tem("Física") && eyes.tem("Vazia") }); lit("Vazia", down); key(ok); assertTrue("a pasta vazia explica", eyes.espera(6_000) { eyes.tem("Nenhuma apresentação nesta pasta") }); Thread.sleep(500); assertNotNull("e tem foco", eyes.foco()); shot("s17-5-vazia")
        key(back); assertTrue("Voltar sobe uma pasta: ${eyes.textos()}", eyes.espera(6_000) { eyes.tem("Física") }); Thread.sleep(500); assertTrue("na pasta de onde se veio: ${eyes.foco()}", eyes.foco()?.texto.orEmpty().startsWith("Vazia"))
        lit("Física", up); key(ok); assertTrue(eyes.espera(6_000) { eyes.tem("Ondas") }); assertFalse("só o que se apresenta", eyes.tem("Lista de compras")); lit("Ondas", down); key(ok); until("a aula abriu da pasta", 40_000) { talk?.show?.let { it.ready && it.count > 0 } == true }; shot("s17-6-abriu"); main { Front.now?.finish() }; Thread.sleep(1_200)
        // Fechar uma tela do launcher leva à tela inicial dele, desde sempre: a lista é aberta de novo, e já traz a aula.
        ferramenta(); val volta = eyes.espera(9_000) { eyes.tem("Abertas há pouco") && eyes.tem("Ondas") }; shot("s17-7-abertas", 0)
        assertTrue("e passa a aparecer entre as abertas: ${eyes.textos()}, na frente ${Front.now}, lista ${kotlinx.coroutines.runBlocking { hub.decks.recent() }.map { it.name }}", volta); main { Front.now?.finish() }; File(room, "Aulas").deleteRecursively()
    }

    /** O peso de cada tipo na TV: memória, processador com o slide parado e o tempo de uma passagem. */
    @Test fun s11_leveza() {
        for (n in listOf("aula.html", "aula.pptx", "passos.pptx", deckPdf.name)) { val t = enter(doc(n)); Thread.sleep(8_000); val c0 = android.os.Process.getElapsedCpuTime(); Thread.sleep(6_000); log("LEVEZA $n parado por 6 s: ${android.os.Process.getElapsedCpuTime() - c0} ms de processador")
            sh("dumpsys gfxinfo com.fglauncher.app reset"); val t0 = SystemClock.uptimeMillis(); for (i in 1 until main { t.show.count }) { main { t.go(i) }; at(t, i, "vai"); Thread.sleep(900) }; log("LEVEZA $n: ${(SystemClock.uptimeMillis() - t0) / (main { t.show.count } - 1) - 900} ms até cada slide, ${com.fglauncher.app.desk.Pace.memory()} MB; " + sh("dumpsys gfxinfo com.fglauncher.app").lines().filter { "Total frames" in it || "Janky frames:" in it || "95th" in it }.joinToString { it.trim() }); main { Front.now?.finish() }; Thread.sleep(900) }
    }
}
