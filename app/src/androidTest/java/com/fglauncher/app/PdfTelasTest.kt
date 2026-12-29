package com.fglauncher.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.KeyEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.fglauncher.app.core.Config
import com.fglauncher.app.core.I18n
import com.fglauncher.app.desk.Desk
import com.fglauncher.app.desk.DeskConf
import com.fglauncher.app.desk.DesktopActivity
import com.fglauncher.app.desk.Pace
import com.fglauncher.app.desk.Win
import com.fglauncher.app.desk.Zone
import com.fglauncher.app.pdf.Load
import com.fglauncher.app.pdf.Pages
import com.fglauncher.app.pdf.Reader
import com.fglauncher.app.remote.Front
import com.fglauncher.app.ui.FilesActivity
import com.fglauncher.app.ui.PdfActivity
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File

/** O leitor de PDF nos dois lugares: na janela do modo desktop e na tela da TV, só com as teclas do controle. */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class PdfTelasTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val app = ins.targetContext.applicationContext
    private val hub get() = Hub.get(app)
    private val ui = UiDevice.getInstance(ins)
    private val desk: Desk get() = hub.desk
    private val ok = KeyEvent.KEYCODE_DPAD_CENTER; private val back = KeyEvent.KEYCODE_BACK; private val down = KeyEvent.KEYCODE_DPAD_DOWN; private val up = KeyEvent.KEYCODE_DPAD_UP; private val right = KeyEvent.KEYCODE_DPAD_RIGHT; private val left = KeyEvent.KEYCODE_DPAD_LEFT
    private fun sh(c: String): String = ParcelFileDescriptor.AutoCloseInputStream(ins.getUiAutomation(android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES).executeShellCommand(c)).bufferedReader().readText()
    private fun shot(name: String, wait: Long = 900) { Thread.sleep(wait); sh("timeout 20 screencap -p /data/local/tmp/telas/$name.png"); Leitor(ins).confere(name) }
    private fun key(vararg codes: Int, gap: Long = 260) = codes.forEach { sh("input keyevent $it"); Thread.sleep(gap) }
    private fun log(s: String) = android.util.Log.i("FGTESTE", s)
    private fun <T> main(f: () -> T): T { var r: Result<T>? = null; ins.runOnMainSync { r = runCatching(f) }; return r!!.getOrThrow() }
    private fun until(what: String, ms: Long = 12_000, f: () -> Boolean) { val t = SystemClock.uptimeMillis(); while (SystemClock.uptimeMillis() - t < ms) { if (main(f)) return; Thread.sleep(60) }; shot("falha-" + what.take(20).replace(' ', '-'), 0); error("não aconteceu: $what") }

    private val book = File("/sdcard/Documents/Biologia do Cerrado.pdf"); private val scanned = File("/sdcard/Documents/Apostila escaneada.pdf")

    @Before fun ready() {
        Configurator.getInstance().setWaitForIdleTimeout(0); sh("mkdir -p /data/local/tmp/telas"); sh("settings put global hide_error_dialogs 1"); sh("appops set com.fglauncher.app MANAGE_EXTERNAL_STORAGE allow")
        File(app.filesDir, "leituras.json").delete(); book.parentFile!!.mkdirs(); if (!book.exists()) write(book, 180); if (!scanned.exists()) scan(scanned, 12)
        main { hub.store.edit { Config(language = "pt-BR", onboarded = true, clickSound = false, desk = DeskConf(met = true, known = true, restore = false)) }; I18n.load(app, "pt-BR") }
    }
    @After fun letras() = org.junit.Assert.assertEquals("a letra do item em foco se lê em toda captura", emptyList<String>(), Leitor.acerto().take(12))
    @After fun out() { main { Front.now?.takeIf { it is DesktopActivity || it is PdfActivity || it is FilesActivity }?.finish() }; Thread.sleep(500) }

    /** Um livro comprido, com letra de livro. As páginas 20 e 21 são deitadas. */
    private fun write(f: File, n: Int) {
        val d = PdfDocument(); val t = Paint().apply { isAntiAlias = true; color = Color.rgb(30, 30, 30) }
        for (i in 1..n) {
            val wide = i in 20..21; val p = d.startPage(PdfDocument.PageInfo.Builder(if (wide) 842 else 595, if (wide) 595 else 842, i).create()); val c = p.canvas; val w = p.info.pageWidth
            t.textSize = 22f; t.typeface = android.graphics.Typeface.DEFAULT_BOLD; c.drawText(if (i % 12 == 1) "Capítulo ${i / 12 + 1}" else "Biologia do Cerrado", 60f, 90f, t); t.typeface = android.graphics.Typeface.SERIF; t.textSize = 12f
            var y = 130f; var k = 0
            while (y < p.info.pageHeight - 90) { val s = LINES[(i * 7 + k) % LINES.size]; c.drawText(s, 60f, y, t); y += 18f; k++; if (k % 6 == 0) y += 10f }
            if (i in setOf(3, 57, 101)) c.drawText("A fotossíntese acontece nos cloroplastos.", 60f, y + 6f, t)
            t.color = Color.rgb(200, 120, 40); c.drawRect(60f, 100f, w - 60f, 102f, t); t.color = Color.rgb(30, 30, 30); c.drawText("$i", w / 2f, p.info.pageHeight - 40f, t); d.finishPage(p)
        }
        f.outputStream().use(d::writeTo); d.close()
    }
    /** Folhas fotografadas: cada uma é uma imagem de página inteira, a parte mais pesada para uma TV. */
    private fun scan(f: File, n: Int) {
        val d = PdfDocument(); val b = Bitmap.createBitmap(1_654, 2_339, Bitmap.Config.RGB_565); val c = Canvas(b); val t = Paint().apply { isAntiAlias = true; textSize = 34f; color = Color.rgb(50, 45, 40) }
        for (i in 1..n) { c.drawColor(Color.rgb(244, 240, 230)); var y = 200f; var k = 0; while (y < 2_150) { c.drawText(LINES[(i * 5 + k++) % LINES.size], 160f, y, t); y += 52f }; val p = d.startPage(PdfDocument.PageInfo.Builder(595, 842, i).create()); p.canvas.drawBitmap(b, null, android.graphics.Rect(0, 0, 595, 842), null); d.finishPage(p) }
        f.outputStream().use(d::writeTo); d.close(); b.recycle()
    }

    private fun enter(): DesktopActivity { main { (Front.now as? DesktopActivity)?.finish() }; Thread.sleep(400); File(app.filesDir, "desk-session.json").delete(); main { Desk.enter(hub) }; until("mesa", 25_000) { (Front.now as? DesktopActivity)?.cursor?.on == true }; Thread.sleep(700); return Front.now as DesktopActivity }
    private fun read(f: File): Pair<Win, Reader> { val t = SystemClock.uptimeMillis(); val w = main { desk.open("pdf", f.path) }!!; until("documento aberto") { w.own is Reader }; val r = w.own as Reader; until("primeira página") { r.pages.peek(r.page, r.turn, r.pages.base(1f)) != null || r.list.layoutInfo.visibleItemsInfo.isNotEmpty() }; log("abrir ${f.name}: ${SystemClock.uptimeMillis() - t} ms, ${r.count} páginas"); return w to r }
    private fun px(a: DesktopActivity) = a.resources.displayMetrics.density * desk.conf.scale / 100f

    @Test fun p01_na_janela() {
        val a = enter(); val (w, r) = read(book); assertEquals(180, r.count); shot("p01-1-janela", 1_800)
        main { desk.place(w, Zone.FULL) }; shot("p01-2-maximizada", 1_600)
        // Aumentar e diminuir não tiram a página do lugar.
        main { r.go(56) }; until("na página 57") { r.page == 56 }; repeat(4) { main { r.step(1) }; Thread.sleep(160) }; assertEquals(175, r.zoom); assertEquals(56, main { r.page }); shot("p01-3-aproximada", 1_500); main { r.fitPage() }; Thread.sleep(500); assertEquals(56, main { r.page }); shot("p01-4-folha-inteira", 1_200)
        main { r.rotate() }; Thread.sleep(400); assertEquals(1, r.turn); assertEquals(56, main { r.page }); shot("p01-5-girada", 1_300); main { r.rotate(-1); r.book(true) }; Thread.sleep(400); shot("p01-6-duas-paginas", 1_500); assertTrue(main { r.page } in 56..57); main { r.book(false); r.fitWidth() }
        // Uma folha deitada no meio do livro tem o formato dela.
        main { r.go(19) }; Thread.sleep(500); assertTrue(main { r.pages.ratio(19, 0) } > 1.3f); shot("p01-7-deitada", 1_200)
        main { r.go(0) }; until("no começo") { r.page == 0 }; main { r.find("fotossintese") }; until("achou as três", 30_000) { r.hits.size == 3 && !r.searching }; assertEquals(listOf(2, 56, 100), main { r.hits.map { it.page } }); until("foi até a primeira") { r.page == 2 }; shot("p01-8-busca", 1_200); main { r.next(1) }; until("segunda") { r.page == 56 }; main { r.stopFinding() }
        main { r.mark(); r.night(true) }; shot("p01-9-fundo-escuro", 900); main { r.night(false) }
        main { desk.toggleCinema(w) }; shot("p01-10-tela-cheia", 1_600)
        // Em tela cheia, um clique na folha dá as setas à leitura.
        main { a.cursor.to(a.resources.displayMetrics.widthPixels / 2f, a.resources.displayMetrics.heightPixels / 2f) }; key(ok); Thread.sleep(400); val was = main { r.page }; key(right); until("a seta virou a página") { r.page == was + 1 }; assertTrue("o ponteiro saiu da frente", main { !a.cursor.on }); key(back); until("o ponteiro voltou") { a.cursor.on }; key(back); assertEquals(null, desk.cinema)
        // Fechar e abrir de novo volta ao mesmo lugar, com a marca.
        main { r.go(70) }; until("página 71") { r.page == 70 }; main { r.find("fotossintese") }; until("achou de novo", 30_000) { r.hits.size == 3 && !r.searching }; assertEquals("na ordem do livro", listOf(2, 56, 100), main { r.hits.map { it.page } }); assertEquals("a partir de onde se está", 2, main { r.at }); main { r.stopFinding(); r.go(100) }; until("página 101") { r.page == 100 }; Thread.sleep(300); main { desk.close(w) }; until("fechou") { w !in desk.wins }; Thread.sleep(900); val (_, s) = read(book); until("de onde parou") { s.page == 100 }; assertEquals("o aviso diz a mesma página", 100, main { s.left }); assertEquals(listOf(56), main { s.marks.toList() }); shot("p01-11-de-volta", 1_200)
        main { desk.closeAll() }; Thread.sleep(500); main { desk.open("pdf") }; shot("p01-12-estante", 1_800)
        assertTrue(px(a) > 0)
    }

    @Test fun p02_na_tela_da_tv() {
        main { hub.readings.of(book)?.let(hub.readings::forget) }
        app.startActivity(android.content.Intent(app, FilesActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)); until("arquivos") { Front.now is FilesActivity }; Thread.sleep(1_800)
        // Só com o controle: sobe até a memória da TV, e o botão de documentos ao lado das músicas lista os PDFs dela.
        val eyes = Leitor(ins); fun lit(what: String, code: Int) { for (i in 0..9) { if (eyes.foco()?.texto?.contains(what) == true) return; if (code == up && eyes.foco()?.texto?.contains("Nova pasta") == true) key(left, gap = 700) else key(code, gap = 320) }; shot("falha-foco", 0); error("o foco não chegou a $what: ${eyes.foco()}") }
        key(left, gap = 500); lit("Memória da TV", up); key(down, gap = 400); lit("Ler documentos", right); shot("p02-0-arquivos", 500); key(ok); assertTrue("a lista de documentos", eyes.espera(20_000) { eyes.tem("Documentos em") }); Thread.sleep(700); shot("p02-1-documentos", 300); key(ok)
        until("algum documento abriu", 20_000) { (Front.now as? PdfActivity)?.open != null }; val any = Front.now as PdfActivity; if (any.open!!.origin.path != book.path) { log("abriu primeiro ${any.open!!.origin.name}"); main { any.finish() }; Thread.sleep(900); main { PdfActivity.open(app, book) } }
        until("o leitor abriu", 20_000) { (Front.now as? PdfActivity)?.open?.origin?.path == book.path }; val a = Front.now as PdfActivity; val r = a.open!!; shot("p02-2-leitor", 1_500)
        key(down); Thread.sleep(500); assertTrue("para baixo rola", main { r.list.firstVisibleItemScrollOffset } > 40); key(right); until("para o lado troca de página") { r.page == 1 }; key(left); until("e volta") { r.page == 0 }
        key(ok); shot("p02-3-ferramentas", 900); assertNotNull("as ferramentas têm nome", Leitor(ins).pecas().firstOrNull { "Girar" in it.texto })
        // Anda até Aumentar: ir, páginas, menos, mais.
        key(right, right, right); shot("p02-4-aumentar", 300); key(ok, ok); assertEquals(125, main { r.zoom }); key(right, right); key(ok); Thread.sleep(400); assertEquals("girou", 1, main { r.turn }); shot("p02-5-girada", 1_200); key(ok, ok, ok); assertEquals(0, main { r.turn }); key(left); key(ok); Thread.sleep(400); assertTrue("folha inteira", main { r.whole }); shot("p02-6-inteira", 1_200)
        // Voltar fecha as ferramentas sem sair do documento, e a folha inteira passa de uma em uma.
        key(back); Thread.sleep(400); assertTrue(Front.now is PdfActivity); key(down); until("folha seguinte") { r.page == 1 }
        // Ir para uma página: pelos números e pelas setas.
        key(KeyEvent.KEYCODE_5, KeyEvent.KEYCODE_7); shot("p02-7-ir", 900); key(ok); until("página 57") { r.page == 56 }; Thread.sleep(700)
        key(ok); key(*IntArray(8) { left }); key(ok); Thread.sleep(500); key(up, right, right); shot("p02-8-setas", 500); key(ok); until("mais doze: ${main { r.page }}") { r.page == 68 }; Thread.sleep(700)
        key(ok); Thread.sleep(700); key(right); key(ok); shot("p02-9-paginas", 2_500); key(right); key(ok); until("a miniatura leva até ela") { r.page == 69 }; Thread.sleep(700)
        // A busca, com o texto vindo do teclado da TV ou do celular.
        main { r.find("fotossintese") }; until("achou", 30_000) { r.hits.size == 3 }; main { r.stopFinding(); r.go(69) }; until("de volta à 70") { r.page == 69 }
        main { r.fitWidth(); r.night(true) }; shot("p02-10-escuro", 1_500); main { r.night(false) }
        // A pinça do trackpad do celular, na tela normal da TV.
        val seen = main { r.zoom }; main { for (i in 0..5) a.pinch(1.08f) }; Thread.sleep(300); assertTrue("a pinça aproximou: $seen para ${main { r.zoom }}", main { r.zoom } in seen + 40..seen + 75); assertEquals(69, main { r.page }); main { r.fitWidth() }; Thread.sleep(300)
        val p = main { r.page }; assertEquals("nada aberto por cima", 69, p); key(back); until("um Voltar sai do documento") { Front.now !is PdfActivity }; Thread.sleep(1_000); main { PdfActivity.open(app, book) }; until("abriu de novo", 20_000) { (Front.now as? PdfActivity)?.open?.let { it !== r } == true }; until("de onde parou") { (Front.now as PdfActivity).open!!.page == p }; shot("p02-11-de-volta", 1_300)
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

    @Test fun p03_do_pendrive() {
        log("disco: " + sh("sm set-virtual-disk true")); Thread.sleep(2_500); val disk = disco() ?: error("sem disco"); sh("sm partition $disk public"); var v: com.fglauncher.app.files.Volume? = null
        for (i in 0 until 60) { v = hub.files.volumes().firstOrNull { it.removable && it.root.canRead() }; if (v != null) break; Thread.sleep(400) }; assertNotNull("pendrive", v); val f = File(v!!.root, "Livro do pendrive.pdf"); Thread.sleep(800); book.copyTo(f, true); sh("sync")
        main { PdfActivity.open(app, f) }; until("abriu do pendrive", 25_000) { (Front.now as? PdfActivity)?.open != null }; val r = (Front.now as PdfActivity).open!!; shot("p03-1-do-pendrive", 1_500)
        log("retirar: " + sh("sm set-virtual-disk false")); Thread.sleep(6_000); assertTrue("o launcher continua de pé e o documento, aberto", Front.now is PdfActivity)
        main { r.go(149) }; until("página 150") { r.page == 149 }; val pic = runBlocking { r.pages.whole(149, 0, r.pages.base(900f)) }; assertNotNull("continua lendo depois de retirado", pic); shot("p03-2-retirado", 1_500)
        main { Front.now?.finish() }; until("a cópia de passagem foi apagada", 15_000) { File(app.cacheDir, "pdf").list().isNullOrEmpty() }
    }

    /** O tempo que uma folha leva para aparecer, e a memória. Vale sobretudo para a TV fraca. */
    @Test fun p04_leveza() {
        val before = Pace.memory(); val load = Load.of(app); log("LEVEZA PDF: folhas de ${load.cap} pontos, ${load.keep} MB para elas")
        for (f in listOf(book, scanned)) { val t = SystemClock.uptimeMillis(); val p = Pages(f, load); val open = SystemClock.uptimeMillis() - t; val times = ArrayList<Long>(); for (i in 0 until 10) { val x = SystemClock.uptimeMillis(); assertNotNull(runBlocking { p.whole(i, 0, p.base(1_900f)) }); times += SystemClock.uptimeMillis() - x }; times.sort(); val y = SystemClock.uptimeMillis(); runBlocking { p.part(3, 0, 1_900, androidx.compose.ui.unit.IntRect(0, 300, 1_900, 1_380)) }; log("LEVEZA PDF ${f.name}, ${f.length() / 1024} KB: abrir $open ms, uma folha ${times[5]} ms na metade e ${times[9]} ms na pior, tela nítida ${SystemClock.uptimeMillis() - y} ms"); p.close() }
        main { PdfActivity.open(app, book) }; until("abriu", 20_000) { (Front.now as? PdfActivity)?.open != null }; val r = (Front.now as PdfActivity).open!!; Thread.sleep(1_500); sh("dumpsys gfxinfo com.fglauncher.app reset")
        for (i in 0 until 30) { main { r.turnPage(1) }; Thread.sleep(280) }; Thread.sleep(700); log("LEVEZA PDF depois de 30 páginas: ${Pace.memory()} MB, antes $before MB, na página ${main { r.page } + 1}"); assertTrue(main { r.page } >= 28)
        sh("dumpsys gfxinfo com.fglauncher.app reset"); val c0 = android.os.Process.getElapsedCpuTime(); Thread.sleep(6_000); log("LEVEZA PDF parado por 6 s: ${android.os.Process.getElapsedCpuTime() - c0} ms de processador, ${Regex("Total frames rendered: (\\d+)").find(sh("dumpsys gfxinfo com.fglauncher.app"))?.groupValues?.get(1)} quadros")
        val t = SystemClock.uptimeMillis(); main { r.find("fotossintese") }; until("achou as três", 60_000) { !r.searching }; log("LEVEZA PDF procurar em ${r.count} páginas: ${SystemClock.uptimeMillis() - t} ms, ${r.hits.size} achados"); shot("p04-busca", 800)
        main { PdfActivity.open(app, scanned) }; until("escaneada", 20_000) { (Front.now as? PdfActivity)?.open?.origin?.path == scanned.path }; shot("p04-escaneada", 2_000)
    }

    private companion object {
        val LINES = listOf(
            "O Cerrado cobre cerca de um quarto do território brasileiro e guarda as nascentes de", "três das maiores bacias do continente. Debaixo de árvores baixas e tortas há raízes que", "descem até vinte metros, à procura da água que falta na superfície durante a seca.", "Por isso muita gente o chama de floresta de cabeça para baixo.",
            "No fim da estiagem, depois das primeiras chuvas, os ipês e os pequizeiros florescem ao", "mesmo tempo, e os insetos voltam. O fogo natural, causado por raios, abre a casca de", "algumas sementes e ajuda a renovar o capim; o fogo de origem humana, na época errada,", "faz o contrário e empobrece o solo.", "Entre os mamíferos, o lobo-guará é o mais conhecido. Ele come tanto pequenos animais", "quanto a fruta-do-lobo, e espalha as sementes dela por onde passa.",
        )
    }
}
