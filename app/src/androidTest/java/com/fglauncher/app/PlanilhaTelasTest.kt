package com.fglauncher.app

import android.os.Build
import android.os.Debug
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.KeyEvent
import androidx.compose.ui.geometry.Offset
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.fglauncher.app.core.Config
import com.fglauncher.app.core.I18n
import com.fglauncher.app.core.LightMode
import com.fglauncher.app.desk.Board
import com.fglauncher.app.desk.Desk
import com.fglauncher.app.desk.DeskConf
import com.fglauncher.app.desk.DesktopActivity
import com.fglauncher.app.desk.Trays
import com.fglauncher.app.desk.Win
import com.fglauncher.app.desk.openFile
import com.fglauncher.app.mouse.MouseEvents
import com.fglauncher.app.mouse.Quill
import com.fglauncher.app.remote.Front
import com.fglauncher.app.system.Clip
import com.fglauncher.app.table.Block
import com.fglauncher.app.table.Papers
import com.fglauncher.app.table.Spot
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File

/** A planilha da mesa, com o teclado, o mouse e o controle: escrever, apontar, copiar, ordenar, guardar e abrir de volta. */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class PlanilhaTelasTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val app = ins.targetContext.applicationContext
    private val hub get() = Hub.get(app)
    private val ui = UiDevice.getInstance(ins)
    private val desk: Desk get() = hub.desk
    private val auto get() = ins.getUiAutomation(android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
    private fun sh(c: String): String = ParcelFileDescriptor.AutoCloseInputStream(auto.executeShellCommand(c)).bufferedReader().readText()
    private fun shot(name: String, wait: Long = 700) { Thread.sleep(wait); sh("timeout 20 screencap -p /data/local/tmp/telas/$name.png") }
    private fun log(s: String) = android.util.Log.i("FGTESTE", s)
    private fun <T> main(f: () -> T): T { var r: Any? = null; ins.runOnMainSync { r = f() }; @Suppress("UNCHECKED_CAST") return r as T }
    private fun until(what: String, ms: Long = 12_000, f: () -> Boolean) { val end = SystemClock.uptimeMillis() + ms; while (SystemClock.uptimeMillis() < end) { if (main(f)) return; Thread.sleep(80) }; shot("falha", 0); error("não aconteceu: $what") }

    private fun enter(change: (Config) -> Config = { it }): DesktopActivity {
        main { (Front.now as? DesktopActivity)?.finish() }; Thread.sleep(500)
        File(app.filesDir, "desk-session.json").delete(); File(app.filesDir, "planilhas").listFiles()?.forEach { it.delete() }
        main { hub.store.edit { change(Config(language = "pt-BR", onboarded = true, clickSound = false, desk = DeskConf(met = true, known = true, restore = false))) }; I18n.load(app, "pt-BR"); Desk.enter(hub) }
        for (i in 0 until 160) { Thread.sleep(150); (Front.now as? DesktopActivity)?.let { a -> until("ponteiro à vista") { a.cursor.on }; Thread.sleep(900); return a } }
        error("a mesa não abriu")
    }
    private val leitor = Leitor(ins)
    @Before fun ready() { Configurator.getInstance().setWaitForIdleTimeout(0); sh("mkdir -p /data/local/tmp/telas"); sh("settings put global hide_error_dialogs 1"); sh("appops set com.fglauncher.app MANAGE_EXTERNAL_STORAGE allow") }
    @After fun out() { main { (Front.now as? DesktopActivity)?.finish() }; Thread.sleep(400) }

    private fun table(a: DesktopActivity, arg: String = "", big: Boolean = false): Pair<Win, Board> { val w = main { desk.open("table", arg, fresh = true) }!!; until("planilha de pé") { (w.own as? Board)?.let { it.slot != null && it.where != null && it.file.name.isNotEmpty() } == true }; if (big) main { w.box = desk.room }; Thread.sleep(700); val b = w.own as Board; until("o campo tem o foco") { b.slot?.hasFocus() == true }; log("aberta: espera texto ${main { Quill.waiting(a) }}"); return w to b }
    private fun px(a: DesktopActivity) = a.resources.displayMetrics.density * desk.conf.scale / 100f
    /** O meio de uma casa, em pontos da tela; [fx] e [fy] dizem que parte dela. */
    private fun cell(a: DesktopActivity, b: Board, name: String, fx: Float = 0.5f, fy: Float = 0.5f): Pair<Float, Float> { val k = Spot.of(name)!!; val r = Spot.row(k); val c = Spot.col(k); return at(a, b, Board.SIDE + b.left(c) - b.sx + b.width(c) * fx, Board.HEAD + (r + fy) * b.row - b.sy) }
    private fun at(a: DesktopActivity, b: Board, x: Float, y: Float): Pair<Float, Float> = main { b.where!!.localToRoot(Offset(x * px(a), y * px(a))) }.let { it.x to it.y }
    private fun tap(a: DesktopActivity, p: Pair<Float, Float>, button: Int = MouseEvents.LEFT, wait: Long = 350) { main { a.cursor.show(); a.cursor.to(p.first, p.second) }; Thread.sleep(60); main { a.press(button) }; Thread.sleep(40); main { a.release() }; Thread.sleep(wait) }
    private fun drag(a: DesktopActivity, p: Pair<Float, Float>, q: Pair<Float, Float>) { main { a.cursor.to(p.first, p.second); a.press(MouseEvents.LEFT) }; for (i in 1..12) { main { a.cursor.by((q.first - p.first) / 12, (q.second - p.second) / 12) }; Thread.sleep(24) }; main { a.release() }; Thread.sleep(350) }
    private fun item(name: String): Pair<Float, Float> { for (i in 0 until 40) { leitor.pecas().lastOrNull { it.botao && it.texto.startsWith(name) }?.let { return it.caixa.center.x to it.caixa.center.y }; Thread.sleep(120) }; shot("falha-" + name.take(12).replace(' ', '-'), 0); error("não achei \"$name\" entre ${leitor.pecas().map { it.texto }.take(60)}") }
    private fun DesktopActivity.type(s: String, code: Int = KeyEvent.KEYCODE_ENTER, meta: Int = 0) { main { write(s) }; Thread.sleep(40); if (code != 0) { main { key(code, meta) }; Thread.sleep(40) } }
    private fun DesktopActivity.hit(vararg codes: Int, meta: Int = 0) { for (c in codes) { main { key(c, meta) }; Thread.sleep(40) } }
    private fun Board.see(name: String): String { val k = Spot.of(name)!!; return main { shown(Spot.row(k), Spot.col(k)) } }
    private val ctrl = KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON; private val shift = KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON

    @Test fun p01_escrever() {
        val a = enter(); val (w, b) = table(a, big = true); shot("p01-1-vazia")
        // Uma tabela pequena, com Tab e Enter, como se faz em qualquer planilha.
        for ((x, y) in listOf("Gastos do mês" to "Valor", "Mercado" to "1.234,5", "Luz" to "R$ 180,90", "Internet" to "R$ 99,90")) { a.type(x, KeyEvent.KEYCODE_TAB); a.type(y) }
        assertEquals("o Enter volta à primeira coluna", "A5", main { Spot.name(b.r, b.c) }); a.type("Total", KeyEvent.KEYCODE_TAB); a.type("=soma(b2:b4")
        assertEquals("R$ 180,90", b.see("B3")); assertEquals("a conta fecha o parêntese, soma e sai em reais", "R$ 1.515,30", b.see("B5"))
        assertEquals("SUM(B2:B4)", main { b.table[4, 1]!!.f }); shot("p01-2-tabela")
        // Desfazer, refazer e escrever por cima.
        a.hit(KeyEvent.KEYCODE_Z, meta = ctrl); assertEquals("", b.see("B5")); a.hit(KeyEvent.KEYCODE_Y, meta = ctrl); assertEquals("R$ 1.515,30", b.see("B5"))
        main { b.go(1, 1) }; a.type("1000"); assertEquals("R$ 1.280,80", b.see("B5"))
        // F2 edita o que há; Esc desiste.
        main { b.go(0, 0) }; a.hit(KeyEvent.KEYCODE_F2); main { a.write(" de dezembro") }; assertEquals("Gastos do mês de dezembro", main { b.text }); a.hit(KeyEvent.KEYCODE_ESCAPE); assertEquals("Gastos do mês", b.see("A1")); assertTrue(main { b.edit == null })
        // Os nomes de contas aparecem enquanto se escreve, e Tab aceita.
        main { b.go(6, 1) }; main { a.write("=mé") }; Thread.sleep(300); assertTrue("sugere MÉDIA: ${main { b.words }}", main { "MÉDIA" in b.words }); shot("p01-3-sugestao", 200); a.hit(KeyEvent.KEYCODE_TAB); assertTrue(main { b.text }, main { b.text.startsWith("=MÉDIA") }); a.hit(KeyEvent.KEYCODE_ESCAPE); if (main { b.edit != null }) a.hit(KeyEvent.KEYCODE_ESCAPE)
        // As setas apontam casas no meio de uma conta.
        main { b.go(6, 1) }; main { a.write("=") }; a.hit(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_UP); assertEquals("=B5", main { b.text }); main { a.write("*2") }; a.hit(KeyEvent.KEYCODE_ENTER); assertEquals("R$ 2.561,60", b.see("B7"))
        // Um erro explica em palavras.
        a.type("=B7/0"); main { b.go(7, 1) }; Thread.sleep(300); assertTrue("explica o erro", leitor.pecas().any { it.texto.contains("divide por zero") }); shot("p01-4-erro", 200)
        // Guarda sozinha e volta igual.
        until("guardada") { b.saved && b.file.length() > 100 }; val f = main { b.file }; log("arquivo de ${f.length()} bytes: ${main { w.title }}"); assertEquals("Gastos do mês", main { w.title }); main { desk.closeAll() }; Thread.sleep(800)
        val (_, c) = table(a, f.path); assertEquals("R$ 1.280,80", c.see("B5")); assertEquals("#DIV/0!", c.see("B8"))
    }

    @Test fun p02_mouse() {
        val a = enter(); val (w, b) = table(a, big = true)
        main { b.paste0("Nome\tNota\tFaltas\nZélia\t7,5\t2\nBruno\t9\t0\nÁlvaro\t6\t4\nCarla\t8,5\t1") }; assertEquals("6", b.see("B4"))
        // Arrastar escolhe, e o rodapé soma.
        drag(a, cell(a, b, "B2"), cell(a, b, "C5")); assertEquals("B2:C5", main { b.sel.name }); Thread.sleep(300); val foot = leitor.pecas().map { it.texto }.first { it.startsWith("Soma") }; assertTrue(foot, "38" in foot && "8" in foot); shot("p02-1-escolha", 200)
        // Soma de um clique, no botão e embaixo de cada coluna.
        tap(a, item("Σ")); tap(a, item("Média")); assertEquals("7,75", b.see("B6")); assertEquals("1,75", b.see("C6"))
        // O cantinho continua a sequência.
        main { b.go(0, 4) }; a.type("janeiro"); main { b.go(0, 4) }; Thread.sleep(200); drag(a, cell(a, b, "E1", 1f, 1f), cell(a, b, "E6")); assertEquals("junho", b.see("E6")); shot("p02-2-sequencia", 200)
        // O botão direito: ordenar, pôr linha, tirar coluna.
        tap(a, cell(a, b, "A3")); tap(a, cell(a, b, "A3"), MouseEvents.RIGHT); until("menu da casa") { desk.brief != null }; shot("p02-3-menu", 400); tap(a, item("Ordenar por esta coluna")); log("ordem: ${(2..6).map { b.see("A$it") }}"); assertEquals("Álvaro", b.see("A2")); assertEquals("6", b.see("B2"))
        tap(a, cell(a, b, "A2"), MouseEvents.RIGHT); tap(a, item("Pôr linha acima")); assertEquals("Álvaro", b.see("A3")); assertEquals("as contas acompanham", "7,75", b.see("B7"))
        tap(a, cell(a, b, "C1"), MouseEvents.RIGHT); tap(a, item("Tirar a coluna")); assertEquals("janeiro", b.see("D1")); a.hit(KeyEvent.KEYCODE_Z, meta = ctrl); assertEquals("Faltas", b.see("C1"))
        // A largura, pela borda do cabeçalho; clique duplo ajusta ao texto.
        val was = main { b.width(0) }; val y = Board.HEAD / 2; drag(a, at(a, b, Board.SIDE + main { b.left(1) } - 1, y), at(a, b, Board.SIDE + main { b.left(1) } + 60, y)); log("largura de $was para ${main { b.width(0) }}"); assertEquals(was + 61, main { b.width(0) }, 8f)
        // Copiar com contas e colar em outro lugar.
        main { b.pick(Block(6, 1, 6, 2)) }; a.hit(KeyEvent.KEYCODE_C, meta = ctrl); main { b.go(6, 6) }; a.hit(KeyEvent.KEYCODE_V, meta = ctrl); assertEquals("AVERAGE(G3:G6)", main { b.table[6, 6]!!.f }); tap(a, cell(a, b, "G7")); tap(a, cell(a, b, "G7"), MouseEvents.RIGHT); tap(a, item("Limpar")); assertEquals("", b.see("G7"))
        // Apontar com o mouse no meio de uma conta, com a casa colorida.
        main { b.go(8, 0) }; main { a.write("=SOMA(") }; Thread.sleep(200); drag(a, cell(a, b, "B3"), cell(a, b, "B6")); assertEquals("=SOMA(B3:B6", main { b.text }); shot("p02-4-apontar", 200); a.hit(KeyEvent.KEYCODE_ENTER); assertEquals("31", b.see("A9")); assertTrue("escrever encerra a cópia", main { Board.held == null })
        // Os botões de aparência, a cor e as folhas.
        main { b.pick(Block(0, 0, 0, 2)) }; tap(a, item("Negrito")); tap(a, item("Cor de fundo")); shot("p02-5-cores", 300); main { desk.popup = null; b.paint { com.fglauncher.app.table.Style.fill(it, 3) }; b.pick(Block(2, 1, 5, 1)) }; tap(a, item("Dinheiro")); assertEquals("R$ 6,00", b.see("B3")); tap(a, item("Folha nova")); assertEquals(2, main { b.book.tables.size }); a.type("='Folha 1'!B3*2"); assertEquals("em reais, como a outra casa", "R$ 12,00", b.see("A1")); tap(a, item("Folha 1"))
        tap(a, item("Folha 2"), MouseEvents.RIGHT); tap(a, item("Mudar o nome"), wait = 700); main { a.key(KeyEvent.KEYCODE_A, ctrl) }; Thread.sleep(250); main { a.write("Resumo") }; Thread.sleep(300); main { a.key(KeyEvent.KEYCODE_ENTER, 0) }; Thread.sleep(500); assertEquals("Resumo", main { b.book.tables[1].name }); assertEquals("ainda na primeira folha", 0, main { b.on }); shot("p02-6-pronta", 400)
        // Numa janela estreita, os botões que sobram saem de vista.
        main { w.box = com.fglauncher.app.desk.Area(200f, 80f, 520f, 380f) }; shot("p02-7-estreita", 700)
        val cut = leitor.pecas().filter { it.letras.right > it.caixa.right + 2 }.map { it.texto }; log("textos cortados: $cut")
    }
    private fun Board.paste0(s: String) { pick(work.paste(table, Block(0, 0, 0, 0), s)); changed() }

    @Test fun p03_arquivos() {
        val a = enter(); val (w, b) = table(a); main { b.paste0("Conta\tValor\tVence\nÁgua\tR$ 45,10\t10/01/2027\nLuz\tR$ 180,90\t12/01/2027\nTotal\t=SOMA(B2:B3)") }; val dir = main { desk.downloads.folder() }; dir.listFiles()?.filter { it.name.startsWith("Conta") }?.forEach { it.delete() }
        // Pelo botão, nos três formatos.
        for (kind in listOf("Excel", "PDF", "CSV")) { tap(a, item("Guardar cópia")); if (kind == "Excel") shot("p03-1-guardar", 500); tap(a, item(kind)); tap(a, item("Downloads, na TV"), wait = 1_200) }
        until("três arquivos") { dir.listFiles().orEmpty().count { it.name.startsWith("Conta") } == 3 }; val l = dir.listFiles()!!.filter { it.name.startsWith("Conta") }; log("guardados: ${l.map { "${it.name} ${it.length()}" }}"); sh("cp ${l.joinToString(" ") { "'" + it.path + "'" }} /data/local/tmp/telas/")
        val csv = l.first { it.extension == "csv" }.readText(); assertTrue(csv, "Água;45,1;10/01/2027" in csv)
        val back = Papers.read("x.xlsx", l.first { it.extension == "xlsx" }.readBytes(), I18n.locale); assertEquals("SUM(B2:B3)", back.tables[0][3, 1]!!.f)
        // Dos Arquivos, o Excel e o csv abrem na planilha, e o PDF, no leitor.
        main { desk.closeAll(); openFile(hub, desk, l.first { it.extension == "xlsx" }) }; until("Excel aberto") { (desk.active?.own as? Board)?.source?.endsWith("xlsx") == true && (desk.active?.own as? Board)?.shown(3, 1) == "R$ 226,00" }; shot("p03-2-excel", 900)
        // De volta para o mesmo arquivo.
        val c = desk.active!!.own as Board; log("antes de escrever: foco ${main { c.slot?.hasFocus() }}"); main { c.go(1, 1) }; a.type("50"); assertEquals("R$ 50,00", c.see("B2")); val x = l.first { it.extension == "xlsx" }; tap(a, item("Guardar no arquivo")); for (i in 0 until 60) { if (runCatching { Papers.read("x.xlsx", x.readBytes(), I18n.locale).tables[0][1, 1]!!.n }.getOrNull() == 50.0) break; Thread.sleep(150) }; assertEquals(50.0, Papers.read("x.xlsx", l.first { it.extension == "xlsx" }.readBytes(), I18n.locale).tables[0][1, 1]!!.n!!, 0.0)
        main { openFile(hub, desk, l.first { it.extension == "pdf" }) }; shot("p03-3-pdf", 2_500); main { openFile(hub, desk, l.first { it.extension == "csv" }) }; until("csv aberto") { (desk.active?.own as? Board)?.shown(1, 0) == "Água" }
        // O que não dá para abrir avisa, e nada quebra.
        val bad = File(dir, "Conta ruim.xlsx").apply { writeText("isto não é uma planilha") }; main { openFile(hub, desk, bad) }; Thread.sleep(1_200); assertTrue(main { desk.active?.own is Board }); bad.delete(); l.forEach { it.delete() }
        // A lista das guardadas e o ícone na área de trabalho.
        val n = main { Trays(hub).list().size }; log("guardadas na TV: $n"); assertTrue("ficam guardadas: $n", n >= 1)
    }

    /** Uma planilha grande numa TV modesta: abrir, rolar e escrever sem engasgo. */
    @Test fun p04_grande() {
        val a = enter(); val f = File(app.cacheDir, "grande.csv"); f.bufferedWriter().use { o -> o.write("Dia;Produto;Quantidade;Preço;Total;Loja;Cidade;Nota\n"); for (i in 1..8_000) o.write("%02d/%02d/2026;Produto %d;%d;%d,%02d;%d,%02d;Loja %d;Palmas;Observação da linha %d\n".format(i % 28 + 1, i % 12 + 1, i % 90, i % 13, i % 40, i % 100, i % 500, i % 100, i % 7, i)) }
        val t0 = SystemClock.uptimeMillis(); val w = main { desk.open("table", "file:${f.path}", fresh = true) }!!; until("aberta", 60_000) { (w.own as? Board)?.shown(8_000, 1) == "Produto 80" }; log("abrir 8 mil linhas: ${SystemClock.uptimeMillis() - t0} ms, memória ${Debug.getNativeHeapAllocatedSize() shr 20} + ${(Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) shr 20} MB")
        val b = w.own as Board; main { w.box = desk.room }; Thread.sleep(1_200); sh("dumpsys gfxinfo com.fglauncher.app reset")
        fun cost(name: String, f: (Int) -> Unit) { val c0 = main { Debug.threadCpuTimeNanos() }; var worst = 0L; repeat(60) { val t = SystemClock.elapsedRealtimeNanos(); main { f(it) }; main { }; worst = maxOf(worst, SystemClock.elapsedRealtimeNanos() - t); Thread.sleep(16) }; log("custo de $name: ${(main { Debug.threadCpuTimeNanos() } - c0) / 60 / 1e6f} ms por vez, pior ${worst / 1e6f} ms") }
        cost("nada") { }; cost("rolar três linhas") { b.scroll(0f, b.row * 3) }; cost("andar com a seta") { b.go(b.r + 1, 2) }; cost("rolar para o lado") { b.scroll(if (it % 2 == 0) 30f else -30f, 0f) }
        main { b.go(8_001, 4) }; a.type("=SOMA(E2:E8001)"); cost("escrever uma casa que refaz a soma") { b.work.type(b.table, 1, 4, "$it"); b.changed() }; shot("p04-1-fim", 300); log("soma ${b.see("E8002")}")
        log(sh("dumpsys gfxinfo com.fglauncher.app").lines().filter { "Total frames" in it || "Janky" in it || "90th" in it || "99th" in it }.joinToString("; ") { it.trim() })
        val t1 = SystemClock.uptimeMillis(); val o = java.io.ByteArrayOutputStream(); Papers.xlsx(main { b.book.twin() }, I18n.locale, o); log("Excel de ${o.size() / 1024} KB em ${SystemClock.uptimeMillis() - t1} ms"); val t2 = SystemClock.uptimeMillis(); Papers.read("g.xlsx", o.toByteArray(), I18n.locale); log("ler de volta: ${SystemClock.uptimeMillis() - t2} ms")
        val t3 = SystemClock.uptimeMillis(); val ok = main { b.flush() }; log("guardar agora: ${SystemClock.uptimeMillis() - t3} ms, $ok, ${b.file.length() / 1024} KB"); f.delete()
    }

    @Test fun p05_google_e_claro() {
        // Tema claro, a janela de serviços e o aviso de quem não tem navegador.
        val a = enter { it.copy(light = LightMode.LIGHT) }; val (_, b) = table(a, big = true); main { b.paste0("Lista\tPreço\nArroz\t28,9\nFeijão\t9,5\nCafé\t31\nTotal\t=SOMA(B2:B4)"); b.pick(Block(0, 0, 0, 1)); b.paint { com.fglauncher.app.table.Style.fill(it, 2) or 1 }; b.pick(Block(1, 1, 4, 1)) }; shot("p05-1-clara", 600)
        tap(a, cell(a, b, "B3"), MouseEvents.RIGHT); shot("p05-2-menu", 500); main { desk.brief = null }
        main { desk.closeAll(); desk.open("study") }; shot("p05-3-servicos", 1_200); assertTrue("nada do editor em inglês", leitor.pecas().none { "CryptPad" in it.texto })
        val who = com.fglauncher.app.desk.Outside.able(app, "https://docs.google.com/document/"); log("quem abre o Google Docs aqui: $who")
        tap(a, item("Google Docs"), wait = 1_500); shot("p05-4-google-docs", 300); if (who.isEmpty()) { tap(a, item("Usar o editor daqui")); assertEquals("write", main { desk.active?.app }) } else log("foi para ${sh("dumpsys activity activities").lines().firstOrNull { "mResumedActivity" in it || "topResumedActivity" in it }?.trim()}")
    }

    /** Só com o controle: escolher uma casa, escrever pelo teclado da TV e sair com Voltar. */
    @Test fun p06_controle() {
        val a = enter(); val (_, b) = table(a, big = true); fun say(c: Int) { sh("input keyevent $c"); Thread.sleep(250) }
        say(KeyEvent.KEYCODE_DPAD_RIGHT); val p = cell(a, b, "B2"); main { a.cursor.to(p.first, p.second) }; say(KeyEvent.KEYCODE_DPAD_CENTER); assertEquals("B2", main { Spot.name(b.r, b.c) }); assertTrue("o primeiro OK só escolhe", main { b.edit == null }); Thread.sleep(500)
        say(KeyEvent.KEYCODE_DPAD_CENTER); Thread.sleep(1_200); assertTrue("o segundo OK escreve", main { b.edit != null }); log("teclado da TV à vista: ${"mInputShown=true" in sh("dumpsys input_method")}"); shot("p06-1-teclado", 300)
        main { a.write("42") }; say(KeyEvent.KEYCODE_BACK); Thread.sleep(500); if (main { b.edit != null }) say(KeyEvent.KEYCODE_BACK); Thread.sleep(500); assertEquals("Voltar guarda o que foi escrito", "42", b.see("B2")); assertTrue("e a janela continua", main { desk.wins.any { it.own === b && !it.small } })
    }
}
