package com.fglauncher.app

import android.os.Build
import android.os.Debug
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.WindowManager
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
import com.fglauncher.app.desk.Shelf
import com.fglauncher.app.desk.Snip
import com.fglauncher.app.desk.Tabs
import com.fglauncher.app.mouse.MouseEvents
import com.fglauncher.app.mouse.OwnHand
import com.fglauncher.app.remote.Front
import com.fglauncher.app.system.Clip
import com.fglauncher.app.ui.kit.Ask
import com.fglauncher.app.ui.kit.type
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
import kotlin.math.hypot

/** O mouse de verdade, simulado por USB: quanto o ponteiro anda, quanto custa andar e o que o botão direito faz. */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class MouseTelasTest {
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

    private fun enter(speed: Int = 100, change: (DeskConf) -> DeskConf = { it }): DesktopActivity {
        main { (Front.now as? DesktopActivity)?.finish() }; Thread.sleep(500)
        File(app.filesDir, "desk-session.json").delete()
        main { hub.store.edit { Config(language = "pt-BR", onboarded = true, clickSound = false, mouseSpeed = speed, desk = change(DeskConf(met = true, known = true, restore = false))) }; I18n.load(app, "pt-BR"); Desk.enter(hub) }
        for (i in 0 until 160) { Thread.sleep(150); (Front.now as? DesktopActivity)?.let { a -> until("ponteiro à vista") { a.cursor.on }; Thread.sleep(900); return a } }
        error("a mesa não abriu")
    }

    private val leitor = Leitor(ins)

    // ---- O mouse de mentira ----

    private val NL = "\n"
    private fun step(dx: Int, dy: Int, ms: Int) = "{\"id\":1,\"command\":\"inject\",\"events\":[2,0,$dx,2,1,$dy,0,0,0]}$NL{\"id\":1,\"command\":\"delay\",\"duration\":$ms}"
    private fun click(button: Int) = "{\"id\":1,\"command\":\"inject\",\"events\":[1,$button,1,0,0,0]}$NL{\"id\":1,\"command\":\"delay\",\"duration\":80}$NL{\"id\":1,\"command\":\"inject\",\"events\":[1,$button,0,0,0,0]}$NL{\"id\":1,\"command\":\"delay\",\"duration\":80}"
    private fun wheel(by: Int) = "{\"id\":1,\"command\":\"inject\",\"events\":[2,8,$by,0,0,0]}$NL{\"id\":1,\"command\":\"delay\",\"duration\":60}"
    private fun wait(ms: Int) = "{\"id\":1,\"command\":\"delay\",\"duration\":$ms}"
    private fun mouse(vararg what: String): Thread = Thread {
        val f = File(app.getExternalFilesDir(null), "rato.json")
        f.writeText("{\"id\":1,\"command\":\"register\",\"name\":\"Mouse de teste\",\"vid\":6421,\"pid\":4661,\"bus\":\"usb\",\"configuration\":[{\"type\":100,\"data\":[1,2]},{\"type\":101,\"data\":[272,273,274,275]},{\"type\":102,\"data\":[0,1,8]}]}$NL${wait(2_000)}$NL" + what.joinToString(NL) + NL + wait(700))
        sh("cp ${f.path} /data/local/tmp/rato.json"); val said = sh("uinput /data/local/tmp/rato.json").take(200); if (said.isNotBlank()) log("uinput: $said")
    }.apply { start() }

    @Before fun ready() { Configurator.getInstance().setWaitForIdleTimeout(0); sh("mkdir -p /data/local/tmp/telas"); sh("settings put global hide_error_dialogs 1"); sh("appops set com.fglauncher.app MANAGE_EXTERNAL_STORAGE allow") }
    @After fun out() { main { (Front.now as? DesktopActivity)?.finish() }; Thread.sleep(400) }

    private class Trip(val slow: Float, val fast: Float, val own: Boolean, val quick: Boolean, val cpu: Float)

    /** O mesmo gesto, devagar e depressa, e onde o ponteiro foi parar. */
    private fun trip(a: DesktopActivity, name: String, again: Boolean = true): Trip {
        val r = a.reins!!
        fun look() = "foco ${main { a.currentFocus?.javaClass?.simpleName }}"
        fun at() = main { r.spot }
        // Primeiro ao canto, para sobrar espaço; depois 40 passos lentos e 12 rápidos.
        val rest = if (ui.displayHeight > 1_400) 3_200 else 1_800; val t = mouse((1..12).joinToString(NL) { step(-300, -300, 12) }, (1..4).joinToString(NL) { step(6, 14, 40) }, wait(rest), (1..40).joinToString(NL) { step(4, 0, 30) }, wait(rest), (1..8).joinToString(NL) { step(30, 0, 12) }, wait(rest))
        val seen = ArrayList<Pair<Float, Float>>(); var cpu0 = 0L; var cpu1 = 0L; var since = 0L; var last = -1f to -1f
        var moved = false; val stops = ArrayList<Pair<Float, Float>>()
        while (t.isAlive) {
            val p = at(); if (p != last) { if (!moved) { moved = true; if (stops.size == 1) cpu0 = main { Debug.threadCpuTimeNanos() } }; since = SystemClock.uptimeMillis(); last = p; seen += p } else if (moved && SystemClock.uptimeMillis() - since > 800) { moved = false; stops += p; if (stops.size == 2) cpu1 = main { Debug.threadCpuTimeNanos() } }
            Thread.sleep(40)
        }
        val own = main { r.held || a.cursor.on }; val quick = main { a.cursor.quick }
        if (moved) stops += last
        // O lugar de partida também conta como parada, se o ponteiro já estava à vista.
        while (stops.size > 3) stops.removeAt(0)
        log("$name: paradas $stops, ponteiro ${if (own) "nosso" else "da TV"}${if (quick) ", na folha rápida" else ""}")
        if ((stops.size < 3 || stops[0].first > ui.displayWidth * 0.4f) && again) { log("$name: o mouse de teste não chegou a tempo (${look()}), mais uma vez"); return trip(a, name, false) }
        assertTrue("$name: três paradas em $stops", stops.size >= 3)
        fun gap(i: Int) = hypot(stops[i].first - stops[i - 1].first, stops[i].second - stops[i - 1].second)
        return Trip(gap(1), gap(2), own, quick, (cpu1 - cpu0) / 1e6f)
    }

    /** Conta no registro cada troca de foco e quem a pediu, até a função devolvida ser chamada. */
    private fun spy(a: DesktopActivity): () -> Unit {
        val seen = android.view.ViewTreeObserver.OnGlobalFocusChangeListener { x, y -> log("foco de ${x?.javaClass?.simpleName} para ${y?.javaClass?.simpleName}: " + Throwable().stackTrace.drop(3).take(26).joinToString(" < ") { it.className.substringAfterLast('.') + "." + it.methodName }) }
        val mode = android.view.ViewTreeObserver.OnTouchModeChangeListener { log("modo de toque $it") }; val tree = main { a.window.decorView.viewTreeObserver }
        main { tree.addOnGlobalFocusChangeListener(seen); tree.addOnTouchModeChangeListener(mode) }
        return { main { if (tree.isAlive) { tree.removeOnGlobalFocusChangeListener(seen); tree.removeOnTouchModeChangeListener(mode) } } }
    }
    private fun fields() = leitor.campos().let { "$it escolha ${leitor.ultimaEscolha}" }

    /** Onde o foco foi parar depois de cada clique: com o mouse de verdade, o Android muda para o modo de toque, e um campo não pode ficar sem o teclado por isso. */
    @Test fun r00_foco() {
        val a = enter()
        runCatching { val c = Class.forName("androidx.compose.ui.ComposeUiFlags"); val o = runCatching { c.getDeclaredField("INSTANCE").get(null) }.getOrNull(); log("chaves: " + c.declaredFields.filter { it.type == Boolean::class.javaPrimitiveType }.joinToString(" ") { it.isAccessible = true; it.name + "=" + it.getBoolean(o) }) }.onFailure { log("chaves: $it") }
        val still = spy(a)
        main { desk.open("devices") }; Thread.sleep(1_400); var n = 0
        // O teclado de verdade ligado empurra o campo para baixo: ele é achado pelo título logo acima.
        fun field() = leitor.pecas().first { it.texto == "Experimente o teclado" }.caixa.let { it.left + 220f to it.center.y + ui.displayHeight * 46f / 720f }
        fun go(name: String): Boolean { n++; tap(a, field(), wait = 60); val soon = focus(a); Thread.sleep(700); main { a.write("letra$n ") }; Thread.sleep(300); val l = leitor.campos(); val ok = l.any { it.second && "letra$n" in it.first }; log("$name: $soon; depois ${focus(a)}; campos $l"); if (!ok) shot("r00-falha-$n", 0); return ok }
        val out = ArrayList<Boolean>(); out += go("sem mouse"); out += go("de novo")
        if (Build.VERSION.SDK_INT >= 31) mouse((1..12).joinToString(NL) { step(-300, -300, 12) }, (1..40).joinToString(NL) { step(12, 1, 12) }, wait(300), click(272)).join()
        Thread.sleep(500); log("depois do clique de verdade: ${focus(a)}"); out += go("depois do clique de verdade"); out += go("de novo")
        ins.setInTouchMode(false); Thread.sleep(400); out += go("fora do modo de toque"); ins.setInTouchMode(true); Thread.sleep(400); out += go("no modo de toque"); out += go("de novo")
        // O caminho em que ele se perdia: um menu fechado pelo botão direito que a TV transforma em Voltar, e a janela aberta depois.
        main { desk.closeAll() }; Thread.sleep(500); key(KeyEvent.KEYCODE_BACK, source = InputDevice.SOURCE_MOUSE); Thread.sleep(500); log("menu do fundo: ${main { desk.popup != null }}"); main { desk.popup = null }; Thread.sleep(300); main { desk.open("devices") }; Thread.sleep(1_200); out += go("janela aberta depois do menu"); out += go("de novo")
        // No editor de textos: dois cliques seguidos no texto, e um num botão da barra, não tiram o teclado dele.
        val text = main { desk.open("write") }!!; Thread.sleep(1_200); val page = (text.x + text.w * 0.6f) * px(a) to (text.y + text.h * 0.45f) * px(a)
        for (i in 1..2) { tap(a, page); log("texto, clique $i: ${focus(a)}") }; main { a.write("Um texto") }; Thread.sleep(300); tap(a, leitor.pecas().last { it.botao && it.texto.startsWith("Negrito") }.caixa.center.let { it.x to it.y }); log("depois do botão da barra: ${focus(a)}"); main { a.write(" e mais") }; Thread.sleep(1_500); val had = main { Shelf(hub).load(File(text.arg))?.doc?.plain.orEmpty().trim() }; log("o texto ficou \"$had\""); out += had == "Um texto e mais"
        // Na planilha, clicar numa casa e escrever, e puxar a borda de uma coluna e usar um atalho.
        val w = main { desk.open("table", "", fresh = true) }!!; until("planilha de pé") { (w.own as? com.fglauncher.app.desk.Board)?.let { it.slot != null && it.where != null && it.file.name.isNotEmpty() } == true }; Thread.sleep(900); val b = w.own as com.fglauncher.app.desk.Board
        fun place(x: Float, y: Float) = main { b.where!!.localToRoot(androidx.compose.ui.geometry.Offset(x * px(a), y * px(a))) }.let { it.x to it.y }
        for (i in 1..3) { tap(a, place(com.fglauncher.app.desk.Board.SIDE + 40f, com.fglauncher.app.desk.Board.HEAD + (i + 0.5f) * b.row), wait = 40); val soon = main { b.slot?.hasFocus() }; Thread.sleep(500); log("casa $i: foco $soon, depois ${main { b.slot?.hasFocus() }}, ${focus(a)}"); main { a.write("casa $i"); a.key(KeyEvent.KEYCODE_ENTER, 0) }; Thread.sleep(200); val got = main { b.shown(i, 0) }; log("casa $i ficou com \"$got\""); out += got == "casa $i" }
        val hold = com.fglauncher.app.desk.Board.SIDE + main { b.left(1) } - 1; val from = place(hold, com.fglauncher.app.desk.Board.HEAD / 2); main { a.cursor.to(from.first, from.second); a.press(MouseEvents.LEFT) }; repeat(6) { main { a.cursor.by(10f, 0f) }; Thread.sleep(24) }; main { a.release() }; Thread.sleep(400)
        log("depois de puxar a coluna: foco ${main { b.slot?.hasFocus() }}, ${focus(a)}"); main { b.go(1, 0); a.key(KeyEvent.KEYCODE_C, KeyEvent.META_CTRL_ON) }; Thread.sleep(200); val kept = main { Clip.read(app) }; log("copiou \"$kept\""); out += kept == "casa 1"
        shot("r00-1-fim", 300); still(); ins.setInTouchMode(false)
        assertTrue("todo clique dá o teclado ao campo: $out", out.all { it })
    }

    @Test fun r01_velocidade() {
        if (Build.VERSION.SDK_INT < 31) { log("sem simulador de USB nesta versão"); return }
        val big = ui.displayHeight > 1_400
        var a = enter(change = { it.copy(tvPointer = true) }); log("tela ${ui.displayWidth} x ${ui.displayHeight}")
        val tv = trip(a, "ponteiro da TV"); shot("r01-1-ponteiro-da-tv", 0)
        assertTrue("com o ajuste ligado, o ponteiro é o da TV", !tv.own)
        a = enter(100); val same = trip(a, "100 por cento"); shot("r01-2-cem", 0)
        assertEquals("em 4K o launcher assume; em 1080p, não", big, same.own)
        a = enter(112); val near = trip(a, "112 por cento")
        a = enter(200); val twice = trip(a, "200 por cento"); shot("r01-3-duzentos", 0)
        assertTrue("em 200% o ponteiro é o nosso", twice.own); assertTrue("e mora na folha rápida", twice.quick)
        // A barra de um telefone encurta a tela emulada em 4K; numa TV, ela é inteira.
        val k = if (big) a.resources.displayMetrics.heightPixels / 1080f else 1f
        log("devagar: TV ${tv.slow}, 100% ${same.slow}, 200% ${twice.slow}; depressa: ${tv.fast}, ${same.fast}, ${twice.fast}; processador da tela em 40 passos: ${tv.cpu}, ${same.cpu}, ${twice.cpu} ms")
        assertEquals("devagar, na TV", 160f, tv.slow, 24f); assertEquals("devagar, 100%", 160f * k, same.slow, 24f * k); assertEquals("devagar, 200%", 320f * k, twice.slow, 48f * k)
        assertTrue("em 112% o ponteiro já é o nosso", near.own); log("112 por cento: devagar ${near.slow}, depressa ${near.fast}; a TV já acelera o movimento cru: ${com.fglauncher.app.mouse.Reins.cooked}")
        // O embalo do nosso é o mesmo do Android: o gesto rápido também cresce na medida pedida.
        if (!big) assertEquals("depressa, 112%", tv.fast * 1.12f, near.fast, tv.fast * 0.16f)
        // Quem volta ao controle continua com o ponteiro.
        sh("input keyevent ${KeyEvent.KEYCODE_DPAD_RIGHT}"); until("a seta move o ponteiro") { a.cursor.on }
    }

    /** O atraso achado na 1.6: um pedido repetido à janela, a cada movimento, fazia o Android arrumar a tela inteira. */
    @Test fun r02_custo_do_movimento() {
        val a = enter()
        fun cost(name: String, f: () -> Unit): Float { val c0 = main { Debug.threadCpuTimeNanos() }; var worst = 0L; repeat(90) { val t = SystemClock.elapsedRealtimeNanos(); main(f); main { }; worst = maxOf(worst, SystemClock.elapsedRealtimeNanos() - t); Thread.sleep(16) }; val ms = (main { Debug.threadCpuTimeNanos() } - c0) / 90 / 1e6f; log("custo de $name: %.2f ms por movimento, pior volta %.1f ms".format(ms, worst / 1e6f)); return ms }
        val idle = cost("nada") { }
        val old = cost("pedir de novo à janela, como na 1.6") { a.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
        main { a.cursor.to(300f, 300f) }; var i = 0
        val window = cost("andar com a janelinha") { a.cursor.slide(if (i++ % 2 == 0) 9f else -9f, 0f) }
        main { a.cursor.show(quick = true) }; if (Build.VERSION.SDK_INT >= 29) until("folha rápida") { a.cursor.quick }; shot("r02-1-folha-rapida")
        val sheet = cost("andar com a folha rápida") { a.cursor.slide(if (i++ % 2 == 0) 9f else -9f, 0f) }
        log("resumo do custo: parado $idle, 1.6 $old, janelinha $window, folha $sheet")
        main { a.cursor.hide(); a.cursor.show() }; assertTrue(main { a.cursor.on && !a.cursor.quick })
    }

    // ---- O botão direito ----

    private fun find(name: String, ms: Long = 5_000) = ui.wait(Until.findObject(By.desc(name)), ms) ?: ui.wait(Until.findObject(By.text(name)), 1_500) ?: run { shot("falha-" + name.take(12).replace(' ', '-'), 0); error("não achei \"$name\"") }
    private fun at(name: String): Pair<Float, Float> { for (i in 0 until 12) { leitor.pecas().lastOrNull { it.botao && it.texto.startsWith(name) }?.let { return it.caixa.center.x to it.caixa.center.y }; Thread.sleep(120) }; for (i in 0 until 6) try { val b = find(name).visibleBounds; return b.exactCenterX() to b.exactCenterY() } catch (_: androidx.test.uiautomator.StaleObjectException) { Thread.sleep(250) }; error("\"$name\" não para quieto") }
    private fun tap(a: DesktopActivity, p: Pair<Float, Float>, button: Int = MouseEvents.LEFT, wait: Long = 450) { main { a.cursor.show(); a.cursor.to(p.first, p.second) }; Thread.sleep(80); main { a.press(button) }; Thread.sleep(50); main { a.release() }; Thread.sleep(wait) }
    private fun key(code: Int, meta: Int = 0, source: Int = InputDevice.SOURCE_KEYBOARD) { val t = SystemClock.uptimeMillis(); for (act in intArrayOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) { auto.injectInputEvent(KeyEvent(t, SystemClock.uptimeMillis(), act, code, 0, meta, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0, source), true); Thread.sleep(60) } }
    private fun focus(a: DesktopActivity): String = main { "foco em ${a.currentFocus?.javaClass?.simpleName}, espera texto ${com.fglauncher.app.mouse.Quill.waiting(a)}, janela ${a.hasWindowFocus()}, toque ${a.window.decorView.isInTouchMode}, rédeas ${a.reins?.held}" }
    private fun px(a: DesktopActivity) = a.resources.displayMetrics.density * desk.conf.scale / 100f

    @Test fun r03_direito_na_mesa() {
        val a = enter(); val still = spy(a)
        if (Build.VERSION.SDK_INT >= 31) {
            // Com o botão direito de verdade.
            val t = mouse((1..12).joinToString(NL) { step(-300, -300, 12) }, (1..20).joinToString(NL) { step(24, 14, 20) }, wait(300), click(273)); until("menu do fundo com o botão direito", 15_000) { desk.popup != null }; shot("r03-1-menu-do-fundo", 500); t.join(); main { desk.popup = null }
        }
        // Numa TV que transforma o botão direito em Voltar, o que chega é uma tecla que vem do mouse.
        Thread.sleep(700); key(KeyEvent.KEYCODE_BACK, source = InputDevice.SOURCE_MOUSE)
        until("o Voltar do mouse virou botão direito") { desk.popup != null }
        main { desk.popup = null }
        // Um campo comum da mesa.
        main { desk.open("devices") }; Thread.sleep(1_200)
        // O campo muda de lugar quando a janela rola para mostrá-lo inteiro.
        fun box() = leitor.pecas().first { it.texto == "Experimente o teclado" }.caixa.let { it.left + 220f to it.center.y + ui.displayHeight * 46f / 720f }
        log("antes do clique: ${focus(a)}, ${fields()}, com foco ${leitor.pecas().filter { it.foco }.map { it.texto.take(20) }}"); tap(a, box()); log("depois do clique: ${focus(a)}, ${fields()}"); shot("r03-1b-campo", 0)
        if (leitor.campos().none { it.second }) { tap(a, box()); log("segundo clique: ${focus(a)}, ${fields()}") }
        main { a.write("Olá, mundo") }; Thread.sleep(300); log("depois de escrever: ${focus(a)}, ${fields()}")
        tap(a, box(), MouseEvents.RIGHT); until("menu do texto") { desk.brief != null }; shot("r03-2-menu-do-texto", 400); log("com o menu: ${fields()}"); val all = at("Selecionar tudo"); tap(a, all, wait = 0); val seen = ArrayList<String>(); for (i in 0 until 14) { seen += "${main { desk.brief != null }} ${fields()}"; Thread.sleep(25) }; log("escolheu tudo: ${focus(a)}, ${seen.distinct()}"); assertEquals("a escolha dura", "TextRange(0, 10)", leitor.campos().let { leitor.ultimaEscolha })
        tap(a, box(), MouseEvents.RIGHT); log("menu de novo: ${focus(a)}, ${fields()}"); shot("r03-2b-escolhido", 300); tap(a, at("Copiar")); still(); assertEquals("Olá, mundo", main { Clip.read(app) })
        tap(a, box(), MouseEvents.RIGHT); tap(a, at("Recortar")); Thread.sleep(400); assertTrue("recortou: ${fields()}", leitor.campos().none { "Olá" in it.first })
        tap(a, box(), MouseEvents.RIGHT); tap(a, at("Colar")); Thread.sleep(500); assertTrue("colou de volta: ${fields()}", leitor.campos().any { it.first == "Olá, mundo" })
    }

    /** No editor de textos, a escolha e o cursor são os do próprio Android. */
    @Test fun r03b_direito_no_editor() {
        val a = enter()
        val w = main { desk.open("write") }!!; Thread.sleep(1_200); val page = (w.x + w.w * 0.6f) * px(a) to (w.y + w.h * 0.45f) * px(a); tap(a, page); main { a.write("Uma carta") }; Thread.sleep(1_500)
        // O editor reabre o último texto: o que já havia nele vai junto.
        fun plain() = main { Shelf(hub).load(File(w.arg))?.doc?.plain.orEmpty().trim() }
        val full = plain(); assertTrue(full, "Uma carta" in full)
        tap(a, page, MouseEvents.RIGHT); until("menu da folha") { desk.brief != null }; shot("r03-3-menu-da-folha", 400); tap(a, at("Selecionar tudo")); shot("r03-4-escolhido", 500); tap(a, page, MouseEvents.RIGHT); shot("r03-5-menu-com-escolha", 300); tap(a, at("Recortar")); assertEquals(full, main { Clip.read(app) })
        tap(a, page, MouseEvents.RIGHT); tap(a, at("Colar")); Thread.sleep(1_500); assertEquals(full, plain())
        // Pelo celular, os atalhos com Ctrl também chegam.
        main { a.key(KeyEvent.KEYCODE_A, KeyEvent.META_CTRL_ON); a.key(KeyEvent.KEYCODE_X, KeyEvent.META_CTRL_ON) }; Thread.sleep(1_300); assertEquals("", plain())
    }

    @Test fun r04_direito_na_pagina() {
        val a = enter(); val w = main { desk.open("browser", "https://example.com/") }!!; Thread.sleep(1_500)
        val tabs = w.own as Tabs; until("página de pé", 20_000) { tabs.now.web != null }; Thread.sleep(2_500)
        val html = "<body style='margin:0;font:28px sans-serif'><a id=l href='https://pagina.teste/dois' style='display:block;height:110px;background:#ddd'>Um endereço</a><textarea id=t style='display:block;width:96%;height:110px;font:28px sans-serif'>antes</textarea><p style='height:110px;background:#eee'>Um parágrafo</p><div id=d style='height:110px;background:#cde' oncontextmenu='event.preventDefault();document.title=\"proprio\"'>Menu próprio</div>"
        main { tabs.now.web!!.loadDataWithBaseURL("https://pagina.teste/", html, "text/html", "utf-8", null) }; Thread.sleep(2_500)
        fun js(s: String): String { var r = ""; val l = java.util.concurrent.CountDownLatch(1); main { tabs.now.web!!.evaluateJavascript(s) { r = it.orEmpty(); l.countDown() } }; l.await(5, java.util.concurrent.TimeUnit.SECONDS); return r }
        fun spot(id: String): Pair<Float, Float> { val b = js("(function(){var r=document.querySelector('$id').getBoundingClientRect();return [r.left+r.width/2,r.top+r.height/2,innerWidth,innerHeight].join(',')})()").trim('"').split(',').map { it.toFloat() }; val o = IntArray(2); val v = tabs.now.web!!; main { v.getLocationOnScreen(o) }; val s = main { (v.parent as android.view.View).width.toFloat() }; return o[0] + b[0] / b[2] * s to o[1] + b[1] / b[2] * s }
        tap(a, spot("#l"), MouseEvents.RIGHT, 700); until("menu do endereço") { desk.brief != null }; shot("r04-1-endereco", 300); tap(a, at("Copiar o endereço")); assertEquals("https://pagina.teste/dois", main { Clip.read(app) })
        main { Clip.copy(app, " e depois") }; tap(a, spot("#t")); js("t.setSelectionRange(5,5)"); tap(a, spot("#t"), MouseEvents.RIGHT, 700); until("menu do campo") { desk.brief != null }; shot("r04-2-campo", 300); tap(a, at("Colar"), wait = 900); val v = js("t.value"); log("campo depois de colar: $v, ${focus(a)}, ativo ${js("document.activeElement.id+' '+document.hasFocus()+' '+t.selectionStart")}"); if ("e depois" !in v) { log("ordem direta: ${js("document.execCommand('insertText',false,'x')")} ${js("t.value")}"); log("com foco: ${js("(t.focus(),document.execCommand('insertText',false,'y'))")} ${js("t.value")}") }; assertTrue(v, "e depois" in v)
        tap(a, spot("p"), MouseEvents.RIGHT, 700); until("menu da página") { desk.brief != null }; shot("r04-3-pagina", 300); main { desk.brief = null }
        tap(a, spot("#d"), MouseEvents.RIGHT, 900); assertTrue("a página com menu próprio fica com ele", main { desk.brief == null }); assertEquals("\"proprio\"", js("document.title"))
    }

    @Test fun r05_captura() {
        val a = enter(); val dir = main { Snip.folder(hub) }; dir.listFiles()?.forEach { it.delete() }; val w = main { desk.open("calc") }!!; Thread.sleep(1_000)
        fun shots() = dir.listFiles().orEmpty().filter { it.extension == "png" }.sortedBy { it.lastModified() }
        fun size(f: File): Pair<Int, Int> { val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }; android.graphics.BitmapFactory.decodeFile(f.path, o); return o.outWidth to o.outHeight }
        fun kept(n: Int) { until("captura $n guardada") { shots().size == n && desk.snapped != null }; val s = shots().last(); log("captura $n: ${size(s)}, ${s.length() / 1024} KB") }
        // Pelo menu do botão direito, puxando um pedaço.
        val free = (w.x + w.w + 40f).coerceAtMost(desk.whole.w - 30f) * px(a) to 40f * px(a); tap(a, free, MouseEvents.RIGHT); until("menu do fundo") { desk.popup != null }; tap(a, at("Capturar a tela"), wait = 300); until("a foto espera") { desk.snip != null }; shot("r05-1-escolher", 500)
        main { a.cursor.to(300f, 260f); a.press(MouseEvents.LEFT) }; for (i in 1..10) { main { a.cursor.by(40f, 24f) }; Thread.sleep(24) }; shot("r05-2-puxando", 0); main { a.release() }; kept(1); shot("r05-3-guardada", 900)
        val k = main { desk.whole.w } * px(a) / size(shots()[0]).first; log("recorte de 400 x 240 pontos virou ${size(shots()[0])}, escala $k")
        // Uma janela, com um clique, e a tela inteira, com Enter.
        key(KeyEvent.KEYCODE_S, KeyEvent.META_CTRL_ON or KeyEvent.META_ALT_ON); main { if (desk.snip == null) Snip.begin(hub, desk) }; until("a foto espera de novo") { desk.snip != null }; Thread.sleep(300); main { desk.snapped = null }
        tap(a, (w.x + w.w / 2) * px(a) to (w.y + w.h / 2) * px(a)); kept(2)
        main { desk.snapped = null; Snip.begin(hub, desk) }; until("mais uma") { desk.snip != null }; Thread.sleep(200); tap(a, at("Tela inteira")); kept(3); val (sw, sh) = size(shots()[2]); assertTrue("a tela inteira tem a proporção da TV: $sw x $sh", sw >= 1280 && kotlin.math.abs(sw * 9 - sh * 16) < 32)
        val one = size(shots()[1]); assertTrue("a janela é menor que a tela: $one", one.first < sw && one.second < sh)
        // Desistir não guarda nada.
        main { desk.snapped = null; Snip.begin(hub, desk) }; until("a última") { desk.snip != null }; key(KeyEvent.KEYCODE_BACK); until("desistiu") { desk.snip == null }; Thread.sleep(600); assertEquals(3, shots().size)
    }

    @Test fun r06_direito_nas_telas() {
        main { hub.store.edit { Config(language = "pt-BR", onboarded = true, clickSound = false) }; I18n.load(app, "pt-BR") }
        app.startActivity(android.content.Intent(app, MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)); until("tela inicial") { MainActivity.visible && Front.now is MainActivity }; Thread.sleep(2_500)
        val home = MainActivity.current!!; val hand = main { OwnHand(home) }; val wide = home.resources.displayMetrics.widthPixels.toFloat(); val tall = home.resources.displayMetrics.heightPixels.toFloat()
        fun seen(name: String): Pair<Float, Float> { for (i in 0 until 40) { leitor.pecas().firstOrNull { it.botao && it.texto.startsWith(name) }?.let { return it.caixa.center.x to it.caixa.center.y }; Thread.sleep(120) }; shot("falha-" + name.take(12).replace(' ', '-'), 0); error("não achei \"$name\" entre ${leitor.pecas().map { it.texto }.take(40)}") }
        fun right(x: Float, y: Float) { main { hand.move(x, y); hand.press(MouseEvents.RIGHT) }; Thread.sleep(60); main { hand.release(); hand.leave() }; Thread.sleep(900) }
        right(wide * 0.5f, tall * 0.02f); seen("Modo desktop"); shot("r06-1-fundo-da-tela-inicial", 0); key(KeyEvent.KEYCODE_BACK); Thread.sleep(600)
        main { hub.events.tryEmit(UiEvent.Open(Place.SETTINGS)) }; Thread.sleep(2_000); right(wide * 0.985f, tall * 0.5f); val (x, y) = seen("Voltar"); shot("r06-2-ajustes", 0)
        main { hand.move(x, y); hand.click() }; Thread.sleep(1_200); assertEquals("o Voltar do menu voltou", Place.HOME, main { home.where })
        // Na caixa de digitar do launcher: colar com o botão direito e com Ctrl+V.
        main { Clip.copy(app, "texto colado"); hub.events.tryEmit(UiEvent.Show { close -> com.fglauncher.app.ui.kit.LocalModals.current.let { m -> androidx.compose.runtime.LaunchedEffect(Unit) { close(); m.type("Teste") { } } } }) }; until("caixa de digitar") { Ask.now.value != null }; Thread.sleep(900)
        key(KeyEvent.KEYCODE_V, KeyEvent.META_CTRL_ON); until("Ctrl+V colou") { Ask.now.value?.text == "texto colado" }
        right(wide * 0.5f, tall * 0.985f); val c = seen("Apagar tudo"); shot("r06-3-digitar", 0); main { hand.move(c.first, c.second); hand.click() }; until("apagou tudo") { Ask.now.value?.text == "" }
        key(KeyEvent.KEYCODE_BACK)
    }
}
