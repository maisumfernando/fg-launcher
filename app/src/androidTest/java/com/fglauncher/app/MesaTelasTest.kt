package com.fglauncher.app

import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.KeyEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import com.fglauncher.app.core.Config
import com.fglauncher.app.core.I18n
import com.fglauncher.app.core.LightMode
import com.fglauncher.app.core.t
import com.fglauncher.app.desk.Catalog
import com.fglauncher.app.desk.Desk
import com.fglauncher.app.desk.DeskConf
import com.fglauncher.app.desk.DesktopActivity
import com.fglauncher.app.desk.Grid
import com.fglauncher.app.desk.Layer
import com.fglauncher.app.desk.Pace
import com.fglauncher.app.desk.Piece
import com.fglauncher.app.desk.Tabs
import com.fglauncher.app.desk.Widgets
import com.fglauncher.app.desk.Win
import com.fglauncher.app.desk.Zone
import com.fglauncher.app.mouse.Quill
import com.fglauncher.app.remote.Front
import com.fglauncher.app.write.Kind
import com.fglauncher.app.write.Par
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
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

/**
 * O modo desktop numa TV emulada, usado como uma pessoa usa: só com as teclas do controle, com um mouse e um teclado de USB
 * simulados, e pelo celular. Cada passo confere o estado da mesa e guarda uma captura.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class MesaTelasTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val app = ins.targetContext.applicationContext
    private val hub get() = Hub.get(app)
    private val ui = UiDevice.getInstance(ins)
    private val desk: Desk get() = hub.desk
    private fun sh(c: String): String = ParcelFileDescriptor.AutoCloseInputStream(ins.getUiAutomation(android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES).executeShellCommand(c)).bufferedReader().readText()
    private fun shot(name: String, wait: Long = 700) { Thread.sleep(wait); sh("timeout 20 screencap -p /data/local/tmp/telas/$name.png") }
    private fun key(vararg codes: Int, gap: Long = 220) = codes.forEach { sh("input keyevent $it"); Thread.sleep(gap) }
    /** Segura a tecla de verdade. O comando do Android só finge, e em versões antigas solta na hora. */
    private fun hold(code: Int, ms: Long = 900) {
        val t = SystemClock.uptimeMillis()
        fun send(action: Int) { ins.getUiAutomation(android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES).injectInputEvent(KeyEvent(t, SystemClock.uptimeMillis(), action, code, 0, 0, android.view.KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0, android.view.InputDevice.SOURCE_DPAD), true) }
        send(KeyEvent.ACTION_DOWN); Thread.sleep(ms); send(KeyEvent.ACTION_UP)
    }
    private fun log(s: String) = android.util.Log.i("FGTESTE", s)
    private fun <T> main(f: () -> T): T { var r: Any? = null; ins.runOnMainSync { r = f() }; @Suppress("UNCHECKED_CAST") return r as T }
    private fun conf(f: (DeskConf) -> DeskConf) { main { desk.edit(f) }; Thread.sleep(350) }
    private val ok = KeyEvent.KEYCODE_DPAD_CENTER; private val back = KeyEvent.KEYCODE_BACK

    private fun until(what: String, ms: Long = 12_000, f: () -> Boolean) { val end = SystemClock.uptimeMillis() + ms; while (SystemClock.uptimeMillis() < end) { if (main(f)) return; Thread.sleep(120) }; shot("falha", 0); error("não aconteceu: $what") }

    private fun enter(met: Boolean = true, tag: String = "pt-BR", change: (DeskConf) -> DeskConf = { it }): DesktopActivity {
        main { (Front.now as? DesktopActivity)?.finish() }; Thread.sleep(500)
        File(app.filesDir, "desk-session.json").delete()
        main { hub.store.edit { Config(language = tag, onboarded = true, clickSound = false, desk = change(DeskConf(met = met, known = true, restore = false))) }; I18n.load(app, tag); Desk.enter(hub) }
        for (i in 0 until 160) { Thread.sleep(150); (Front.now as? DesktopActivity)?.let { a -> until("ponteiro à vista") { a.cursor.on }; Thread.sleep(900); return a } }
        error("a mesa não abriu")
    }

    /** Leva o ponteiro até o que tem este nome e aperta OK, como quem usa o controle. */
    private fun find(name: String, ms: Long = 5_000): UiObject2 = ui.wait(Until.findObject(By.desc(name)), ms) ?: ui.findObject(By.text(name)) ?: run { shot("falha-" + name.take(12).replace(' ', '-'), 0); error("não achei \"$name\"") }
    private fun aim(a: DesktopActivity, name: String) { var b = android.graphics.Rect(); for (i in 0..4) { b = runCatching { find(name).visibleBounds }.getOrNull() ?: run { Thread.sleep(300); null } ?: continue; break }; main { a.cursor.to(b.exactCenterX(), b.exactCenterY()) }; Thread.sleep(120) }
    private fun tap(a: DesktopActivity, name: String, wait: Long = 500) { aim(a, name); key(ok); Thread.sleep(wait) }
    private fun px(a: DesktopActivity) = a.resources.displayMetrics.density * desk.conf.scale / 100f
    private fun to(a: DesktopActivity, x: Float, y: Float) = main { a.cursor.to(x * px(a), y * px(a)) }
    private fun open(id: String, arg: String = ""): Win { val w = main { desk.open(id, arg) }; assertNotNull("abriu $id", w); Thread.sleep(700); return w!! }

    @Before fun ready() { Configurator.getInstance().setWaitForIdleTimeout(0); sh("mkdir -p /data/local/tmp/telas"); sh("settings put global hide_error_dialogs 1"); sh("appops set com.fglauncher.app MANAGE_EXTERNAL_STORAGE allow"); File(app.filesDir, "textos").deleteRecursively() }
    @After fun out() { main { (Front.now as? DesktopActivity)?.finish() }; Thread.sleep(400) }

    @Test fun m01_primeira_vez() {
        val t = SystemClock.uptimeMillis(); val a = enter(met = false); log("entrar pela primeira vez: ${SystemClock.uptimeMillis() - t} ms, contando 1,5 s de esperas do teste")
        shot("m01-1-boas-vindas"); tap(a, "Começar"); assertTrue(desk.conf.met); shot("m01-2-mesa", 1_200)
        // Na primeira abertura, a barra ainda ganha os aplicativos favoritos, e o botão anda um pouco para o lado.
        for (i in 0..2) if (desk.layer != Layer.MENU) tap(a, "Tudo", 700); assertEquals(Layer.MENU, desk.layer); shot("m01-3-menu", 1_000)
        key(back); until("o Voltar fechou o menu") { desk.layer == Layer.NONE }
        // As setas movem; contra a borda, nada some.
        val x = main { a.cursor.x }; key(KeyEvent.KEYCODE_DPAD_RIGHT); assertTrue("a seta moveu o ponteiro", main { a.cursor.x } > x)
        // Segurar OK abre a roda; para a direita é o botão direito.
        to(a, 500f, 300f); hold(ok); until("roda aberta") { a.ring != null }; shot("m01-4-roda"); key(KeyEvent.KEYCODE_DPAD_RIGHT); until("menu da área de trabalho") { desk.popup != null }; shot("m01-5-menu-do-fundo")
        key(back); until("o Voltar fechou o menu do botão direito") { desk.popup == null }
    }

    @Test fun m02_janelas() {
        val a = enter(); tap(a, "Calculadora", 1_200); val w = desk.wins.single(); assertEquals("calc", w.app); shot("m02-1-calculadora")
        for (n in listOf("7", "8")) tap(a, n, 150); shot("m02-2-conta")
        tap(a, "Maximizar"); assertEquals(Zone.FULL, w.zone); shot("m02-3-maximizada"); tap(a, "Restaurar"); assertEquals(Zone.FREE, w.zone)
        // Arrastar pela roda até a borda da esquerda: encaixa na metade.
        to(a, w.x + 200f, w.y + 14f); hold(ok); until("roda") { a.ring != null }; val began = w.box; key(KeyEvent.KEYCODE_DPAD_DOWN); Thread.sleep(1_800)
        // Em passos, com quadros no meio, como quem segura a seta. Numa TV 4K, é aqui que a imagem em repouso dá lugar à de movimento.
        val x0 = a.cursor.x; val y0 = a.cursor.y; for (i in 1..8) { main { a.cursor.to(x0 * (1f - i / 8f) + 1f, y0 + (a.resources.displayMetrics.heightPixels * 0.4f - y0) * i / 8f) }; Thread.sleep(120); log("passo $i: ${main { w.box }}, encaixe ${main { desk.hint }}, ponteiro ${a.cursor.x}, ${a.cursor.y}") }
        until("a janela foi junto: de $began para ${w.box}") { w.x < began.x - 200f }; shot("m02-4-encaixe", 500); key(ok); until("encaixou na metade") { w.zone == Zone.LEFT }; Thread.sleep(500); shot("m02-5-metade")
        tap(a, "Minimizar"); assertTrue(w.small); shot("m02-6-minimizada"); tap(a, "Calculadora"); assertTrue(!w.small)
        open("write"); open("files"); open("calendar"); shot("m02-7-quatro-janelas", 1_500)
        main { desk.arrange() }; shot("m02-8-organizadas", 1_200)
        main { desk.layer = Layer.OVERVIEW }; shot("m02-9-todas", 1_200); key(back)
        main { desk.show(w); desk.toggleCinema(w) }; shot("m02-10-tela-cheia", 900); key(back); assertEquals(null, desk.cinema)
        to(a, w.x + w.w - 15f, w.y + 14f); Thread.sleep(200); key(ok); until("fechou") { w !in desk.wins }
        // Puxar o canto muda o tamanho.
        val r = desk.active!!; main { desk.center(r) }; Thread.sleep(700); val was = r.w; to(a, r.x + r.w + 2f, r.y + r.h + 2f); Thread.sleep(150); main { a.press() }; for (i in 1..12) { main { a.move(12f, 8f) }; Thread.sleep(24) }; shot("m02-11-puxando", 0); main { a.release() }; Thread.sleep(500); assertTrue("cresceu de $was para ${r.w}", r.w > was + 40); shot("m02-12-maior")
    }

    @Test fun m03_aplicativos() {
        enter()
        for (x in Catalog.all.filter { !it.hidden && it.id != "browser" }) { val w = open(x.id); shot("m03-${x.id}", 1_100); main { desk.close(w) }; Thread.sleep(300) }
        conf { it.copy(scale = 78) }; main { hub.store.edit { it.copy(light = LightMode.LIGHT) } }; open("study"); open("calc"); shot("m03-claro", 1_500)
    }

    /** A mesa em uso, para o site e para julgar o conjunto: um texto, a pasta da escola e a calculadora sobre o lago. */
    @Test fun m13_em_uso() {
        val school = File("/sdcard/Documents/Escola").apply { deleteRecursively(); mkdirs() }
        val doc = com.fglauncher.app.write.Doc(listOf(Par("O lago e a montanha", Kind.TITLE), Par("Trabalho de Geografia, 9º ano", Kind.SUB), Par("Os lagos do norte da Noruega guardam a água do degelo. No outono, quando o vento para, a superfície vira um espelho e repete a montanha inteira."), Par("O que observar", Kind.HEAD), Par("A cor da vegetação em cada altura da encosta", Kind.BULLET), Par("As marcas que o gelo deixou na pedra", Kind.BULLET), Par("A linha da água nas margens", Kind.BULLET)))
        File(school, "O lago e a montanha.docx").outputStream().use { com.fglauncher.app.desk.writeDoc(doc, "docx", it) }; File(school, "Resumo de História.pdf").outputStream().use { com.fglauncher.app.desk.writeDoc(doc, "pdf", it) }
        for (n in listOf("Biologia", "Fotos da visita", "Matemática")) File(school, n).apply { mkdirs(); File(this, "aula.txt").writeText("aula") }; File(school, "Lista de exercícios.txt").writeText("1. Quanto é 15% de 240?")
        enter(); val r = main { desk.room }
        fun at(w: Win, x: Float, y: Float, width: Float, h: Float) = main { w.x = r.x + r.w * x; w.y = r.y + r.h * y; w.w = r.w * width; w.h = r.h * h }
        at(open("files", school.path), 0.40f, 0.05f, 0.50f, 0.56f); val shelf = com.fglauncher.app.desk.Shelf(hub); val f = shelf.fresh(); shelf.save(f, com.fglauncher.app.desk.Shelf.Text(doc)); at(open("write", f.path), 0.09f, 0.16f, 0.53f, 0.74f)
        val c = open("calc"); at(c, 0.66f, 0.36f, 0.28f, 0.56f); val k = main { c.box }; (Front.now as DesktopActivity).let { a -> for (d in listOf("2", "4", "0", "×", "1", "5", "%", "=")) tap(a, d); to(a, k.x + k.w * 0.4f, k.y + k.h * 0.93f) }
        shot("m13-em-uso", 1_500)
    }

    @Test fun m14_idiomas() {
        // Todas as telas da mesa e do leitor em cada idioma: nenhuma letra pode sair cortada, e o que terminou em reticências fica anotado.
        val pdf = File(app.cacheDir, "Folha.pdf"); android.graphics.pdf.PdfDocument().apply { repeat(3) { val g = startPage(android.graphics.pdf.PdfDocument.PageInfo.Builder(595, 842, it + 1).create()); g.canvas.drawText("Página ${it + 1}", 60f, 90f, android.graphics.Paint().apply { textSize = 28f }); finishPage(g) }; pdf.outputStream().use(::writeTo); close() }
        val reads = Leitor(ins); val bad = ArrayList<String>(); val short = LinkedHashSet<String>(); var seen = 0
        fun look(tag: String, where: String, wait: Long) {
            Thread.sleep(wait); seen++; val cut = reads.cortados().filter { Regex("\\p{L}").containsMatchIn(it.substringBeforeLast(" (")) }
            if (cut.isNotEmpty()) { bad += "$tag $where: $cut" }; reads.encurtados().forEach { short += "$tag $where: $it" }
            if (cut.isNotEmpty() || tag in setOf("de-DE", "ar") || tag == "ja-JP" && where in setOf("write", "pdf", "tv")) shot("m14-$tag-$where", 0)
        }
        for (l in I18n.available(app).filter { it.base == null && it.tag != "pt-BR" }) {
            val a = enter(tag = l.tag)
            for (x in listOf("write", "files", "browser", "study", "calc", "devices", "help")) {
                val w = open(x); look(l.tag, x, 500)
                // Os botões da janela têm de estar dentro dela, também nos idiomas que se escrevem da direita para a esquerda.
                val b = main { w.box }; val k = px(a); val low = reads.pecas().firstOrNull { it.botao && t("Minimizar") in it.texto }
                if (low == null) bad += "${l.tag} $x: sem botão de minimizar à mostra" else if (low.caixa.left / k < b.x - 1 || low.caixa.right / k > b.right + 1) bad += "${l.tag} $x: a janela está em $b e o botão de minimizar em ${low.caixa.left / k}"
                main { desk.close(w) }; Thread.sleep(200)
            }
            val w = open("pdf", pdf.path); look(l.tag, "pdf", 900); main { desk.close(w) }; val e = open("pdf"); look(l.tag, "estante", 900); main { desk.close(e) }
            val c = open("prefs"); for (q in listOf("wall", "floor", "dock", "windows", "pointer", "browser", "speed")) { main { c.arg = q }; look(l.tag, "prefs-$q", 450) }; main { desk.close(c) }
            main { desk.layer = Layer.MENU }; look(l.tag, "menu", 700); main { desk.layer = Layer.NONE; a.finish() }; Thread.sleep(900)
            main { com.fglauncher.app.ui.PdfActivity.open(app, pdf) }; until("o leitor em ${l.tag}") { (Front.now as? com.fglauncher.app.ui.PdfActivity)?.open != null }; look(l.tag, "tv", 900); key(ok); look(l.tag, "tv-ferramentas", 900); main { Front.now?.finish() }; Thread.sleep(600)
        }
        log("telas conferidas: $seen, com letra cortada: ${bad.size}"); bad.forEach { log("cortada: $it") }; short.forEach { log("reticências: $it") }
        assertEquals("letra cortada", emptyList<String>(), bad)
    }

    @Test fun m04_personalizar() {
        enter(); val w = open("prefs")
        for (s in listOf("wall", "floor", "widgets", "dock", "windows", "pointer", "browser", "speed")) { main { w.arg = s }; shot("m04-$s", 800) }
        main { desk.close(w) }; Thread.sleep(300)
        // Todos os widgets de uma vez, uma pasta e ícones grandes.
        main { var l = desk.floor.first(); for (x in Widgets.all.drop(1)) { val (cw, ch) = x.sizes[0]; l = Grid.put(l, Piece(0, x.id, 0, 0, cw, ch, data = if (x.id == "w:tasks") "Estudar para a prova\n✓Enviar o currículo\nImprimir o boleto" else if (x.id == "w:note") "Reunião na escola, quinta às 19h" else ""), desk.floor.cols, desk.floor.rows) ?: l }; desk.edit { it.copy(floor = l) } }; shot("m04-widgets-na-mesa", 1_800)
        main { desk.edit { it.copy(floor = null, dockSide = "left", dockLook = "island", iconSize = 130) } }; shot("m04-barra-esquerda", 1_200)
        main { desk.edit { it.copy(dockSide = "right", dockLook = "strip", wall = "color:#24303A", iconNames = false) } }; shot("m04-barra-direita", 1_200)
        main { desk.edit { it.copy(dockSide = "bottom", dockLook = "island", wall = "color:#E9DFD0", iconNames = true, iconSize = 100) } }; shot("m04-ilha-clara", 1_200)
        // Um ícone solto sobre outro vira pasta.
        main { desk.edit { it.copy(wall = "", dockLook = "cup", floor = null) }; val l = desk.floor.all.filter { !it.widget }; desk.floor.move(l[1].id, l[0].x, l[0].y) }
        assertEquals(1, desk.floor.all.count { it.folder }); shot("m04-pasta", 900)
    }

    /** A área de trabalho enxuta: sem a hora de fábrica, com ícones que diminuem ali mesmo e a hora só para quem a quiser. */
    @Test fun m16_enxuta() {
        val a = enter(); assertTrue("sem a hora", main { desk.floor.all.none { it.what == "w:clock" } }); shot("m16-1-de-fabrica", 1_200)
        val w = main { desk.room.w }; val h = main { desk.room.h }
        // Segurar OK num lugar vazio abre a roda; a seta da direita, as opções, com o tamanho dos ícones em cima.
        to(a, w * 0.62f, h * 0.4f); hold(ok); shot("m16-2a-roda", 300); key(KeyEvent.KEYCODE_DPAD_RIGHT); find("Tamanho dos ícones"); shot("m16-2-menu", 500); val antes = main { desk.conf.iconSize }
        repeat(3) { tap(a, "Diminuir os ícones", 350) }; val menor = main { desk.conf.iconSize }; assertTrue("diminuiu: $antes para $menor", menor < antes); assertEquals(3, com.fglauncher.app.desk.ICON_STEPS.count { it in menor until antes }); shot("m16-3-menores", 500)
        repeat(8) { tap(a, "Diminuir os ícones", 200) }; assertEquals("o menor", com.fglauncher.app.desk.ICON_STEPS.first(), main { desk.conf.iconSize })
        // A hora entra e sai pelo mesmo menu.
        tap(a, "Hora na área de trabalho", 700); assertTrue(main { desk.floor.clock }); key(back); shot("m16-4-menor-com-hora", 900)
        to(a, w * 0.5f, h * 0.55f); hold(ok); key(KeyEvent.KEYCODE_DPAD_RIGHT); tap(a, "Hora na área de trabalho", 700); assertFalse(main { desk.floor.clock }); key(back)
        // Uma tela cheia de ícones, no menor tamanho: nenhum nome cortado, nenhum por cima do outro.
        main { desk.edit { c -> var l = desk.floor.first(); for (id in com.fglauncher.app.desk.Catalog.all.map { it.id }) l = Grid.put(l, Piece(0, id, 0, 0), desk.floor.cols, desk.floor.rows) ?: l; c.copy(floor = l) } }; shot("m16-5-cheia-menor", 1_500)
        main { desk.edit { it.copy(iconSize = 170) } }; shot("m16-6-maior", 1_500)
        // Pela barra: o botão que leva a essas escolhas.
        main { desk.edit { it.copy(iconSize = 85, floor = null) } }; tap(a, "Personalizar", 1_200); assertTrue("abre a parte certa", main { desk.wins.any { it.app == "prefs" && it.arg == "floor" } }); shot("m16-7-personalizar", 900)
    }

    @Test fun m05_escrever() {
        val a = enter(); val w = open("write"); Thread.sleep(800); val b = main { w.box }; to(a, b.x + b.w * 0.6f, b.y + b.h * 0.5f); key(ok); until("campo esperando texto") { Quill.waiting(a) }
        main { Quill.write(a, "Relatório da visita\nA praça ficou limpa: ação, coração, você e 100% de presença.") }; Thread.sleep(1_500); shot("m05-1-texto")
        val f = File(w.arg); assertTrue("guardou sozinho", f.exists() && "praça" in f.readText())
        val d = com.fglauncher.app.desk.Shelf(hub).load(f)!!.doc
        for (k in listOf("docx", "pdf", "txt")) { val o = File(app.cacheDir, "teste.$k"); val e = runCatching { main { o.outputStream().use { com.fglauncher.app.desk.writeDoc(d, k, it) } } }; log("$k: ${o.length()} bytes ${e.exceptionOrNull() ?: ""}"); assertTrue(k, o.length() > 60) }
        assertTrue("o Word volta igual", "coração" in com.fglauncher.app.desk.readDoc(File(app.cacheDir, "teste.docx")).plain)
        val p = File(app.cacheDir, "teste.pdf"); val v = open("pdf", p.path); shot("m05-2-pdf", 1_800); main { desk.close(v) }
    }

    @Test fun m06_navegador() {
        val a = enter(); val w = open("browser"); shot("m06-1-inicio", 1_200)
        main { (w.own as Tabs).go("pt.wikipedia.org/wiki/Palmas") }; shot("m06-2-wikipedia", 14_000)
        val tabs = main { w.own as Tabs }; log("página: ${main { tabs.now.title }} | ${main { tabs.now.error }} | ${main { tabs.now.url }}")
        val b = main { w.box }; to(a, b.x + b.w * 0.5f, b.y + b.h * 0.6f); key(KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_CHANNEL_DOWN); shot("m06-3-rolou", 900)
        main { desk.place(w, Zone.LEFT) }; shot("m06-4-metade", 2_500)
        // Mais páginas do que a TV aguenta acordadas: as antigas dormem, e voltam.
        for (u in listOf("https://duckduckgo.com/?q=ifto", "https://www.dicio.com.br/", "https://pt.khanacademy.org/", "https://www.geogebra.org/classic", "https://excalidraw.com/")) { main { tabs.go(u, tabs.add()) }; Thread.sleep(9_000); log("$u -> ${main { tabs.now.title }} ${main { tabs.now.error }.orEmpty()}"); shot("m06-5-" + u.substringAfter("//").substringBefore('.').ifEmpty { "x" } + u.length, 0) }
        val live = main { tabs.list.count { it.web != null } }; log("acordadas $live de ${tabs.list.size}, limite ${desk.limits.pages}, memória ${Pace.memory()} MB"); assertTrue(live <= desk.limits.pages)
        main { tabs.pick(0) }; Thread.sleep(6_000); shot("m06-6-voltou", 0); assertTrue(main { tabs.now.web != null })
    }

    /** Todos os serviços sugeridos, abertos no navegador da mesa: só fica na lista o que abre. */
    @Test fun m12_servicos() {
        enter(); val w = open("browser"); main { desk.maximize(w) }; val tabs = main { w.own as Tabs }; log("navegador da TV: ${android.webkit.WebView.getCurrentWebViewPackage()?.versionName}")
        for (l in com.fglauncher.app.desk.Links.groups.flatMap { it.links }) {
            main { tabs.go(l.url) }; Thread.sleep(if ("cryptpad" in l.url || "geogebra" in l.url || "microsoft" in l.url || "live.com" in l.url) 20_000 else 11_000)
            val text = java.util.concurrent.CompletableFuture<String>(); main { tabs.now.web?.evaluateJavascript("(document.body?document.body.innerText:'').length+' letras, '+document.images.length+' imagens, '+innerWidth+' de largura'") { text.complete(it) } ?: text.complete("sem página") }
            log("SERVICO ${l.url} -> \"${main { tabs.now.title }}\" ${main { tabs.now.url }.take(90)} | ${runCatching { text.get(6, java.util.concurrent.TimeUnit.SECONDS) }.getOrDefault("não respondeu")} | erro: ${main { tabs.now.error } ?: "nenhum"}"); shot("m12-" + java.net.URI(l.url).host.removePrefix("www.").replace('.', '-') + "-" + l.url.length, 0)
        }
    }

    // ---- Mouse e teclado de verdade ----

    /** Um aparelho USB simulado pelo próprio Android: para o launcher, é igual a um dongle encaixado. */
    private fun usb(name: String, body: String) { File(app.getExternalFilesDir(null), "usb.json").writeText("{\"id\":1,\"command\":\"register\",\"name\":\"$name\",\"vid\":6421,\"pid\":4660,\"bus\":\"usb\",$body"); sh("cp ${File(app.getExternalFilesDir(null), "usb.json").path} /data/local/tmp/usb.json"); log("usb: " + sh("uinput /data/local/tmp/usb.json").take(300)) }
    private fun keys(vararg scans: Any): String = scans.joinToString("\n") { s -> val ev = if (s is Pair<*, *>) "1,${s.first},1,0,0,0,1,${s.second},1,0,0,0,1,${s.second},0,0,0,0,1,${s.first},0,0,0,0" else "1,$s,1,0,0,0,1,$s,0,0,0,0"; "{\"id\":1,\"command\":\"inject\",\"events\":[$ev]}\n{\"id\":1,\"command\":\"delay\",\"duration\":90}" }

    @Test fun m07_teclado_e_mouse_usb() {
        if (Build.VERSION.SDK_INT < 31) { log("sem simulador de USB nesta versão"); return }
        val a = enter(); val w = open("write"); Thread.sleep(700); val b = main { w.box }; to(a, b.x + b.w * 0.6f, b.y + b.h * 0.5f); key(ok); until("campo") { Quill.waiting(a) }
        val shift = 42; val all = (1..127).joinToString(",")
        // "Ação, você" no teclado brasileiro: Shift+A, Ç, til, A, O, vírgula, espaço, V, O, C, circunflexo, E.
        val said = ArrayList<String>()
        val t = Thread { usb("Teclado de teste", "\"configuration\":[{\"type\":100,\"data\":[1]},{\"type\":101,\"data\":[$all]}]}\n{\"id\":1,\"command\":\"delay\",\"duration\":2500}\n" + keys(shift to 30, 39, 40, 30, 24, 51, 57, 47, 24, 46, shift to 40, 18, 57, 6, shift to 6) + "\n{\"id\":1,\"command\":\"delay\",\"duration\":2500}") }
        t.start(); until("teclado reconhecido", 9_000) { a.devices.boards.isNotEmpty() }; said += main { a.devices.summary() }; t.join()
        Thread.sleep(1_200); val text = main { com.fglauncher.app.desk.Shelf(hub).load(File(w.arg))?.doc?.plain.orEmpty() }; log("aparelho: $said; escrito: \"$text\""); shot("m07-1-abnt2", 0)
        assertEquals("Ação, você 5%", text.trim())
        // O mouse: anda, clica no menu e some com o ponteiro desenhado.
        val m = Thread { usb("Mouse de teste", "\"configuration\":[{\"type\":100,\"data\":[1,2]},{\"type\":101,\"data\":[272,273,274]},{\"type\":102,\"data\":[0,1,8]}]}\n{\"id\":1,\"command\":\"delay\",\"duration\":2500}\n" + (1..12).joinToString("\n") { "{\"id\":1,\"command\":\"inject\",\"events\":[2,0,-14,2,1,6,0,0,0]}\n{\"id\":1,\"command\":\"delay\",\"duration\":30}" } + "\n{\"id\":1,\"command\":\"delay\",\"duration\":2500}") }
        m.start(); until("mouse reconhecido", 9_000) { a.devices.mice.isNotEmpty() }; for (i in 0 until 60) { if (!main { a.cursor.on }) break; Thread.sleep(100) }; val drawn = main { a.cursor.on }; shot("m07-2-mouse", 0); m.join(); assertTrue("com mouse de verdade, o ponteiro desenhado sai", !drawn)
        key(KeyEvent.KEYCODE_DPAD_RIGHT); assertTrue("a seta do controle traz o ponteiro de volta", main { a.cursor.on })
    }

    // ---- Celular ----

    @Test fun m08_trackpad() {
        val a = enter(); main { hub.phone.key; hub.phone.start() }; val address = runBlocking { withTimeoutOrNull(10_000) { hub.phone.address.first { it != null } } }!!
        val port = address.substringAfterLast(':').substringBefore('/').toInt(); val secret = address.substringAfterLast('/')
        fun dial(path: String, origin: String): Pair<java.net.Socket, String> { val s = java.net.Socket("127.0.0.1", port); s.tcpNoDelay = true; s.soTimeout = 6_000; s.getOutputStream().write("GET /$path/pad HTTP/1.1\r\nHost: 127.0.0.1:$port\r\nOrigin: $origin\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==\r\nSec-WebSocket-Version: 13\r\n\r\n".toByteArray()); val b = StringBuilder(); while (!b.endsWith("\r\n\r\n")) { val c = s.getInputStream().read(); if (c < 0) break; b.append(c.toChar()) }; return s to b.lines().first() }
        // Quem não tem a chave, ou vem de outra página, fica de fora.
        assertTrue("404" in dial("chaveerrada12", "http://127.0.0.1:$port").second); assertTrue("400" in dial(secret, "http://pagina.estranha").second)
        val (s, head) = dial(secret, "http://127.0.0.1:$port"); assertTrue(head, "101" in head)
        fun say(m: String) { val b = m.toByteArray(); val o = java.io.ByteArrayOutputStream(); o.write(0x81); if (b.size < 126) o.write(0x80 or b.size) else { o.write(0xFE); o.write(b.size shr 8); o.write(b.size and 255) }; o.write(byteArrayOf(1, 2, 3, 4)); b.forEachIndexed { i, x -> o.write(x.toInt() xor (i % 4 + 1)) }; s.getOutputStream().write(o.toByteArray()); s.getOutputStream().flush() }
        until("conectado") { hub.phone.pad.on.value }
        main { a.cursor.to(400f, 400f) }
        // Atraso: do envio até o ponteiro andar, contado no próprio aparelho.
        val lag = ArrayList<Long>(); repeat(40) { val x = main { a.cursor.x }; val t = System.nanoTime(); say("m,3,0,0.2"); while (a.cursor.x == x && System.nanoTime() - t < 1_000_000_000L) Thread.sleep(0, 200_000); lag += (System.nanoTime() - t) / 1_000; Thread.sleep(20) }
        lag.sort(); log("trackpad: metade dos movimentos em até ${lag[20] / 1000f} ms, 90% em até ${lag[36] / 1000f} ms")
        val w = open("calc"); main { desk.center(w) }; Thread.sleep(700); to(a, w.x + 200f, w.y + 14f); val was = w.x; say("d"); repeat(12) { say("m,6,2,0.4"); Thread.sleep(16) }; say("u"); Thread.sleep(400); assertTrue("dois toques e arrastar leva a janela", w.x > was + 30); shot("m08-1-arrastou")
        say("g,up"); until("três dedos para cima") { desk.layer == Layer.OVERVIEW }; shot("m08-2-todas"); say("g,down"); until("três dedos para baixo") { desk.layer == Layer.NONE }
        say("z,0,1"); repeat(6) { say("z,1,1.08"); Thread.sleep(20) }; say("z,2,1"); Thread.sleep(300); assertTrue("a pinça aumentou o conteúdo: ${w.zoom}", w.zoom > 100)
        open("write"); Thread.sleep(600); val b = desk.active!!; to(a, b.x + b.w * 0.6f, b.y + b.h * 0.5f); say("c,1"); until("campo") { Quill.waiting(a) }; say("t,Olá, você"); say("b,4"); say("t,mãe"); Thread.sleep(1_600)
        val text = main { com.fglauncher.app.desk.Shelf(hub).load(File(b.arg))?.doc?.plain.orEmpty() }; log("escrito pelo celular: \"$text\""); assertEquals("Olá, mãe", text.trim()); shot("m08-3-escreveu")
        s.close(); until("desligou") { !hub.phone.pad.on.value }
        // Nas telas de TV, o mesmo dedo move um ponteiro que aparece sozinho.
        main { a.finish(); app.startActivity(android.content.Intent(app, MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }; Thread.sleep(2_500)
        val (s2, _) = dial(secret, "http://127.0.0.1:$port"); s2.getOutputStream().let { }; fun say2(m: String) { val by = m.toByteArray(); val o = java.io.ByteArrayOutputStream(); o.write(0x81); o.write(0x80 or by.size); o.write(byteArrayOf(0, 0, 0, 0)); o.write(by); s2.getOutputStream().write(o.toByteArray()) }
        repeat(8) { say2("m,-8,4,0.5"); Thread.sleep(16) }; shot("m08-4-na-tela-inicial", 600); s2.close()
    }

    // ---- Pendrives ----

    @Test fun m09_pendrive() {
        val a = enter(); log("disco virtual: " + sh("sm set-virtual-disk true")); Thread.sleep(3_000); val disk = sh("sm list-disks adoptable").trim().lines().firstOrNull().orEmpty().ifEmpty { sh("sm list-disks").trim().lines().firstOrNull().orEmpty() }; log("disco: \"$disk\"")
        if (disk.isEmpty()) { log("sem disco virtual nesta imagem"); return }
        log("partir: " + sh("sm partition $disk public"))
        until("pendrive reconhecido", 25_000) { desk.drives.list.isNotEmpty() }; shot("m09-1-convite", 900)
        val v = desk.drives.list.first(); log("pendrive ${v.name} em ${v.root}, ${v.free} livres"); tap(a, "Ver arquivos", 1_500); shot("m09-2-arquivos")
        val from = File(app.cacheDir, "copia").apply { deleteRecursively(); mkdirs() }; File(from, "grande.bin").outputStream().use { o -> val b = ByteArray(1 shl 20) { it.toByte() }; repeat(24) { o.write(b) } }; File(from, "trabalho.txt").writeText("ação")
        main { desk.drives.send(listOf(from), v.root, false) }; until("copiou", 60_000) { desk.drives.jobs.first().let { it.done || it.error != null } }; val job = desk.drives.jobs.first(); log("cópia: pronta=${job.done} erro=${job.error}"); assertTrue(job.done)
        assertEquals(24L shl 20, File(v.root, "copia/grande.bin").length()); assertEquals("ação", File(v.root, "copia/trabalho.txt").readText()); shot("m09-3-copiado", 900)
        // Retirado no meio de uma cópia: a mesa avisa, não trava, e não deixa um arquivo pela metade com cara de inteiro.
        File(from, "enorme.bin").outputStream().use { o -> val b = ByteArray(1 shl 20); repeat(400) { o.write(b) } }
        main { desk.drives.send(listOf(File(from, "enorme.bin")), v.root, false) }; Thread.sleep(200); log("no meio: ${desk.drives.jobs.first().part}"); log("tirar: " + sh("sm set-virtual-disk false")); until("percebeu a retirada", 25_000) { desk.drives.list.isEmpty() }; Thread.sleep(1_800)
        log("cópia interrompida: ${desk.drives.jobs.first().let { "pronta=${it.done} erro=${it.error}" }}"); until("a janela saiu do pendrive", 10_000) { main { desk.wins.all { !it.arg.startsWith(v.root.path) } } }; shot("m09-4-retirado", 0)
    }

    // ---- Leveza ----

    @Test fun m10_leveza() {
        val before = Pace.memory(); val t = SystemClock.uptimeMillis(); main { hub.store.edit { Config(language = "pt-BR", onboarded = true, desk = DeskConf(met = true, known = true, restore = false)) }; I18n.load(app, "pt-BR"); Desk.enter(hub) }
        until("mesa aberta", 30_000) { (Front.now as? DesktopActivity)?.cursor?.on == true }; log("LEVEZA ${Pace.facts(hub)}"); log("LEVEZA entrar: ${SystemClock.uptimeMillis() - t} ms até o ponteiro aparecer")
        Thread.sleep(2_500); log("LEVEZA memória antes de entrar $before MB, com a mesa vazia ${Pace.memory()} MB")
        sh("dumpsys gfxinfo com.fglauncher.app reset"); val one = measure("uma janela"); cost("uma janela"); for (i in listOf("write", "files", "calc")) open(i); Thread.sleep(1_500); log("LEVEZA memória com três janelas ${Pace.memory()} MB"); sh("dumpsys gfxinfo com.fglauncher.app reset"); val four = measure("com mais três abertas"); cost("com mais três abertas")
        shot("m10-carregada", 300)
        // Parada, a mesa não pode gastar nada: nem um quadro.
        sh("dumpsys gfxinfo com.fglauncher.app reset"); val c0 = cpu(); Thread.sleep(8_000); val c1 = cpu(); val idle = Regex("Total frames rendered: (\\d+)").find(sh("dumpsys gfxinfo com.fglauncher.app"))?.groupValues?.get(1); log("LEVEZA parada por 8 s: $idle quadros, ${c1 - c0} ms de processador")
        main { (Front.now as DesktopActivity).finish() }; Thread.sleep(3_000); main { Runtime.getRuntime().gc() }; Thread.sleep(1_500); val d0 = cpu(); Thread.sleep(6_000); log("LEVEZA depois de sair: ${Pace.memory()} MB, janelas ${desk.wins.size}, ${cpu() - d0} ms de processador em 6 s"); assertEquals(0, desk.wins.size)
        log("LEVEZA resumo: $one | $four")
    }
    /** Quanto cada janela demora entre o clique e o primeiro desenho dela, na primeira vez e na segunda. */
    @Test fun m15_aberturas() {
        enter(); Thread.sleep(3_000); val e0 = SystemClock.uptimeMillis(); com.fglauncher.app.desk.Engine.old(app); log("ABRIR perguntar a versão do navegador: ${SystemClock.uptimeMillis() - e0} ms")
        fun time(id: String): Long {
            val done = java.util.concurrent.CountDownLatch(1); var t0 = 0L; var t1 = 0L
            ins.runOnMainSync { t0 = SystemClock.uptimeMillis(); desk.open(id); val c = android.view.Choreographer.getInstance(); c.postFrameCallback { c.postFrameCallback { t1 = SystemClock.uptimeMillis(); done.countDown() } } }
            done.await(30, java.util.concurrent.TimeUnit.SECONDS); Thread.sleep(900); main { desk.closeAll() }; Thread.sleep(500); return t1 - t0
        }
        val all = Catalog.all.filter { !it.hidden }.map { x -> val one = time(x.id); val two = time(x.id); log("ABRIR ${x.id}: $one ms na primeira vez, $two ms depois"); x.id to two }
        // Folga grande, porque o emulador pinta com o processador. Mais que isto é defeito.
        assertEquals("janelas lentas para abrir", emptyList<Any>(), all.filter { it.second > 900 })
    }
    private fun cpu() = android.os.Process.getElapsedCpuTime()
    /**
     * Quanto cada quadro custa ao processador, sem contar a pintura: no emulador quem pinta é o próprio processador, e numa TV
     * é a placa de vídeo. As contas são do Android, coluna a coluna.
     */
    private fun cost(name: String) {
        val rows = sh("dumpsys gfxinfo com.fglauncher.app framestats").lines().map { it.trimEnd(',').split(',') }
        val head = rows.firstOrNull { "IntendedVsync" in it } ?: return; fun col(n: String) = head.indexOf(n)
        val input = col("HandleInputStart"); val sync = col("SyncQueued"); val issue = col("IssueDrawCommandsStart"); val start = col("SyncStart"); if (input < 0 || sync < 0 || issue < 0 || start < 0) return
        val all = rows.filter { it.size == head.size && it[0] == "0" }.mapNotNull { r -> runCatching { (r[sync].toLong() - r[input].toLong()) / 1e6f to (r[issue].toLong() - r[start].toLong()) / 1e6f }.getOrNull() }.filter { it.first in 0f..2_000f && it.second in 0f..2_000f }
        if (all.isEmpty()) return; val ui = all.map { it.first }.sorted(); val up = all.map { it.second }.sorted()
        log("LEVEZA $name, por quadro: interface ${"%.1f".format(ui[ui.size / 2])} ms na metade e ${"%.1f".format(ui[ui.size * 9 / 10])} ms em 90%; envio ${"%.1f".format(up[up.size / 2])} ms; ${all.size} quadros")
    }
    private fun measure(name: String): Pace { var p: Pace? = null; val job = java.util.concurrent.CountDownLatch(1); ins.runOnMainSync { hub.scope.launch { p = Pace.measure(hub, desk, 10); job.countDown() } }; job.await(60, java.util.concurrent.TimeUnit.SECONDS); log("LEVEZA $name: $p"); return p!! }

    @Test fun m11_volta() {
        // As janelas voltam como estavam, e o botão Início leva à tela da TV sem perder nada.
        // As janelas do teste anterior ainda podem estar sendo guardadas: começa da mesa vazia.
        Thread.sleep(1_500); val a = enter { it.copy(restore = true) }; main { desk.closeAll() }; until("mesa vazia") { desk.wins.isEmpty() }; val w = open("calc"); main { desk.place(w, Zone.RIGHT) }; val f = open("write"); Thread.sleep(500); val ids = desk.wins.map { it.app to it.zone }
        log("início: " + sh("cmd package set-home-activity com.fglauncher.app/.MainActivity").trim()); sh("am start -a android.intent.action.MAIN -c android.intent.category.HOME -n com.fglauncher.app/.MainActivity"); Thread.sleep(2_500); assertTrue("Início mostra a tela da TV", Front.now is MainActivity); main { Desk.enter(hub) }; until("de volta") { Front.now is DesktopActivity }; Thread.sleep(800); assertEquals(ids, desk.wins.map { it.app to it.zone })
        main { a.finish() }; Thread.sleep(2_500); assertEquals(0, desk.wins.size); main { Desk.enter(hub) }; until("restaurou") { desk.wins.size == 2 }; Thread.sleep(900); shot("m11-restaurada"); assertEquals(ids.toSet(), desk.wins.map { it.app to it.zone }.toSet()); assertTrue(f !in desk.wins)
        // Voltar duas vezes sai.
        key(back, gap = 300); key(back); until("saiu") { Front.now !is DesktopActivity }
    }
}
