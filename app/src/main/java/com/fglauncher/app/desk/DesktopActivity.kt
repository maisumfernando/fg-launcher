package com.fglauncher.app.desk

import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.fglauncher.app.UiEvent
import com.fglauncher.app.core.I18n
import com.fglauncher.app.core.t
import com.fglauncher.app.mouse.Abnt
import com.fglauncher.app.mouse.Cursor
import com.fglauncher.app.mouse.Glide
import com.fglauncher.app.mouse.MouseEvents
import com.fglauncher.app.mouse.OwnHand
import com.fglauncher.app.mouse.Quill
import com.fglauncher.app.mouse.Reins
import com.fglauncher.app.remote.PadTarget
import com.fglauncher.app.system.Actions
import com.fglauncher.app.ui.ScreenActivity
import com.fglauncher.app.ui.kit.Glow
import com.fglauncher.app.ui.kit.Lead
import com.fglauncher.app.ui.kit.LocalModals
import com.fglauncher.app.ui.kit.Modals
import com.fglauncher.app.ui.kit.Palco
import com.fglauncher.app.ui.kit.type
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** A roda aberta em volta do ponteiro quando se segura OK. As medidas são as da mesa. */
class Ring(val x: Float, val y: Float)

/**
 * A tela do modo desktop. Aqui se decide de quem é cada tecla: do ponteiro, quando vem do controle; do texto ou da janela,
 * quando vem de um teclado de verdade; do jogo, quando se está jogando.
 */
class DesktopActivity : ScreenActivity(), PadTarget {
    override val staged = true
    private val desk get() = hub.desk
    private val hand by lazy { OwnHand(this) }
    internal val cursor by lazy { Cursor(this, hand) }
    internal val devices by lazy { Devices(this) }
    internal var reins: Reins? = null; private set
    private val main = Handler(Looper.getMainLooper())
    private var modals: Modals? = null
    private var born = 0L

    var ring by mutableStateOf<Ring?>(null)
        private set
    private var mode = Cursor.Mode.POINT

    // ---- Vida ----

    override fun onCreate(state: Bundle?) {
        born = SystemClock.uptimeMillis()
        super.onCreate(state)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN)
        desk.drives.start()
        Palco.of(this)?.let { p -> reins = Reins(this, p, cursor, hand).also { p.reins = it; lead(it) } }
        devices.onNew = { d -> hub.toast(if (d.mouse && d.board) t("Mouse e teclado prontos: {0}", d.name) else if (d.board) t("Teclado pronto: {0}", d.name) else t("Mouse pronto: {0}", d.name)) }
        read(intent)
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); read(intent) }

    /** Alguém pediu um aplicativo da mesa: um atalho da tela inicial, um arquivo, um endereço. */
    private fun read(i: Intent?) { val app = i?.getStringExtra("app").orEmpty(); if (app.isEmpty()) return; val arg = i?.getStringExtra("arg").orEmpty(); i?.removeExtra("app"); hub.scope.launch { delay(120); desk.open(app, arg) } }

    @Composable
    override fun Content() {
        val m = LocalModals.current; modals = m
        LaunchedEffect(Unit) { hub.events.collect { if (it is UiEvent.Show) m.open { close -> it.content(close) } } }
        val fine = com.fglauncher.app.theme.Fg.conf.desk.fine; LaunchedEffect(fine) { Palco.of(this@DesktopActivity)?.crisp = fine && desk.canFine }
        LaunchedEffect(Unit) { Palco.of(this@DesktopActivity)?.early = ::early }
        val conf = com.fglauncher.app.theme.Fg.conf; LaunchedEffect(conf.mouseSpeed, conf.desk.tvPointer) { reins?.review() }
        LaunchedEffect(Unit) { hub.phone.pad.on.collect { devices.phone = it } }
        LaunchedEffect(Unit) { withFrame(); android.util.Log.i("FG", "mesa pronta em ${SystemClock.uptimeMillis() - born} ms"); runCatching { reportFullyDrawn() } }
        DeskShell(hub, desk, devices, ::exit)
        RingView(this)
    }

    private suspend fun withFrame() { androidx.compose.runtime.withFrameNanos { }; androidx.compose.runtime.withFrameNanos { } }

    override fun onResume() {
        super.onResume()
        main.removeCallbacks(nap)
        desk.away = false; desk.lent = ""; Lead.keys = false; desk.drives.start()
        desk.wins.forEach { (it.own as? Tabs)?.let { t -> if (!it.small) t.resume() } }
        stir()
    }

    override fun onWindowFocusChanged(has: Boolean) {
        super.onWindowFocusChanged(has)
        if (has && !cursor.on && !mouse) cursor.show()
        if (!has) calm()
    }

    override fun onPause() { calm(); super.onPause() }

    /** Fora da tela, as páginas param na hora; dois minutos depois, devolvem também a memória. */
    override fun onStop() {
        super.onStop()
        if (leaving && !isFinishing) { main.removeCallbacks(gone); finish() }
        desk.store(); desk.wins.forEach { (it.own as? Tabs)?.pause() }
        if (!isFinishing) main.postDelayed(nap, 120_000)
    }

    private val nap = Runnable { desk.rest(); desk.drives.stop() }

    @Deprecated("Deprecated in Java")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        @Suppress("DEPRECATION")
        if (level >= TRIM_MEMORY_BACKGROUND || level == TRIM_MEMORY_RUNNING_CRITICAL) desk.rest(all = level >= TRIM_MEMORY_BACKGROUND)
        else if (level >= TRIM_MEMORY_RUNNING_LOW) desk.rest(all = false)
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null); cursor.hide(); devices.close()
        if (isFinishing) desk.end()
        super.onDestroy()
    }

    /** Volta para a tela da TV e desmonta a mesa. */
    private fun exit() {
        if (leaving || !Ending.ready(desk)) return
        // A mesa só se fecha quando a tela inicial já está à mostra. Fechada antes, a tela de baixo aparecia no intervalo, e numa TV em que
        // o launcher não é a inicial de fábrica essa tela é a do Google.
        leaving = true; Actions.home(this); main.postDelayed(gone, 2_500)
    }
    private var leaving = false
    private val gone = Runnable { if (leaving && !isFinishing) finish() }

    /**
     * Quem mexeu por último foi um mouse de verdade: o ponteiro é o do Android, e o nosso fica guardado. Não basta haver um
     * mouse ligado, porque alguns controles de TV se apresentam como mouse sem ser.
     */
    private var mouse = false
    /** O ponteiro na tela é o nosso, mas quem o move é o mouse: ver [Reins]. */
    private var driven = false
    /** Há um mouse de verdade na mão, e não o ponteiro do controle ou do celular. */
    val held get() = mouse || driven

    private fun lead(r: Reins) {
        r.stir = { press -> stir(); driven = true; if (mode != Cursor.Mode.POINT) mode(Cursor.Mode.POINT); if (press) { Lead.keys = false; game = null; ring = null } }
        r.turned = { on -> if (on) { mouse = false; driven = true } else if (driven) { driven = false; mouse = true; cursor.hide() } }
        r.back = ::back
    }

    // ---- Descanso da tela ----

    private val dark = Runnable { lit = false; window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    private var lit = false; private var stirred = 0L
    /**
     * Ler um texto longo não pode chamar a proteção de tela; esquecer a mesa aberta, sim. O pedido à janela é feito uma vez só: o Android
     * a arruma inteira a cada pedido, mesmo repetido, e com um pedido por movimento do mouse a tela toda andava atrasada.
     */
    private fun stir() {
        com.fglauncher.app.system.Fluid.touch()
        val now = SystemClock.uptimeMillis(); if (lit && now - stirred < 2_000) return
        stirred = now
        if (!lit) { lit = true; window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
        main.removeCallbacks(dark); main.postDelayed(dark, if (desk.cinema != null) 4 * 3_600_000L else 25 * 60_000L)
    }

    // ---- O ponteiro do controle ----

    private var push = 0f
    private val glide = Glide({ resources.displayMetrics.widthPixels }, { desk.conf.speed }) { dx, dy, dt ->
        if (mode == Cursor.Mode.SCROLL) hand.scroll(0f, dy * 0.8f)
        else {
            val (ox, oy) = cursor.by(dx, dy)
            // Contra a borda, o que está sob o ponteiro rola. A pequena demora deixa encostar num botão do canto sem rolar nada.
            if (ox != 0f || oy != 0f) { push += dt; if (push > 0.28f && !hand.dragging) hand.scroll(ox * 0.9f, oy * 0.9f) } else push = 0f
        }
    }

    private fun mode(m: Cursor.Mode) { if (mode == m) return; mode = m; cursor.mode(m) }
    /** Solta tudo o que estiver apertado. */
    private fun calm() { glide.stop(); main.removeCallbacks(hold); pressed = false; if (hand.dragging) hand.release(); mode(Cursor.Mode.POINT); parting = null; ring = null }

    private var pressed = false
    private val hold = Runnable { if (pressed) { pressed = false; openRing() } }
    private fun openRing() { val d = density(); ring = Ring(cursor.x / d, cursor.y / d) }
    /** O lugar do ponteiro, seja ele o nosso ou o da TV, nas medidas da mesa. */
    fun spot(): Pair<Float, Float> { val d = density(); return (reins?.spot ?: (cursor.x to cursor.y)).let { it.first / d to it.second / d } }
    /** Quantos pontos da tela valem uma medida da mesa. */
    private fun density() = resources.displayMetrics.density * desk.conf.scale / 100f

    private fun clickAt() { Lead.keys = false; cursor.pulse(); hand.click(); main.postDelayed({ play() }, 60) }

    /** Clicar dentro de um jogo entrega as setas a ele. */
    private var game: Win? = null
    private fun play() {
        val w = desk.active ?: return; val reads = w.app == "pdf" && desk.cinema === w; if (w.app !in PLAYED && !reads || w.small || desk.popup != null || desk.layer != Layer.NONE) return
        val d = density(); val x = cursor.x / d; val y = cursor.y / d; if (!reads && (x < w.x || x > w.x + w.w || y < w.y + Geometry.BAR || y > w.y + w.h) || reads && y > desk.whole.h - 96) return
        game = w; cursor.hide(); hub.toast(if (reads) t("As setas agora movem a página. Voltar devolve o ponteiro.") else t("As setas agora são do jogo. Voltar devolve o ponteiro."))
    }
    private fun playing(): Boolean { val g = game ?: return false; if (g in desk.wins && desk.active === g && !g.small) return true; game = null; if (!mouse) cursor.show(); return false }

    /** Em tela cheia, um documento é lido com as setas, como na tela da TV. */
    private fun reading(e: KeyEvent): Boolean { val down = e.action == KeyEvent.ACTION_DOWN; when (e.keyCode) { KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> { if (!down) { game = null; cursor.show() }; return true }; KeyEvent.KEYCODE_CHANNEL_UP -> { if (down) (game?.own as? com.fglauncher.app.pdf.Reader)?.turnPage(-1); return true }; KeyEvent.KEYCODE_CHANNEL_DOWN -> { if (down) (game?.own as? com.fglauncher.app.pdf.Reader)?.turnPage(1); return true } }; return if (down) game?.keys?.invoke(e) == true || super.dispatchKeyEvent(e) else super.dispatchKeyEvent(e) }

    private var parted = 0L

    /** Voltar: fecha o que está por cima, depois volta dentro da janela, e só então oferece a saída. */
    private fun back() {
        val w = desk.active
        when {
            desk.snip != null -> desk.snip = null
            ring != null -> ring = null
            mode != Cursor.Mode.POINT -> { if (hand.dragging) hand.release(); mode(Cursor.Mode.POINT) }
            modals?.stack?.isNotEmpty() == true -> modals?.stack?.let { it.removeAt(it.lastIndex) }
            desk.choosing != null -> desk.choosing?.let { it.done(emptyList()); desk.choosing = null }
            desk.brief != null -> desk.brief = null
            desk.popup != null -> desk.popup = null
            desk.layer != Layer.NONE -> desk.layer = Layer.NONE
            playing() -> if (onBackPressedDispatcher.hasEnabledCallbacks()) onBackPressedDispatcher.onBackPressed() else { game = null; cursor.show() }
            desk.cinema != null -> desk.cinema?.let(desk::toggleCinema)
            w != null && w.backwards?.invoke() == true -> Unit
            SystemClock.uptimeMillis() - parted < 2_600 -> exit()
            else -> { parted = SystemClock.uptimeMillis(); hub.toast(t("Voltar de novo sai do modo desktop. As janelas ficam guardadas.")) }
        }
    }

    // ---- A roda ----

    /** As quatro direções da roda, mais OK. Cada escolha já faz o que diz. */
    fun choose(key: Int) {
        // Neste instante a roda ainda está na tela, por cima do que a pessoa quer alcançar: a escolha espera ela sair. Se o
        // ponteiro andar nesse meio-tempo, ela continua valendo para onde a roda foi aberta.
        val x = cursor.x; val y = cursor.y
        fun here(f: () -> Unit) { val nx = cursor.x; val ny = cursor.y; val went = nx != x || ny != y; if (went) hand.move(x, y); f(); if (went) hand.move(nx, ny) }
        parting = { when (key) {
            KeyEvent.KEYCODE_DPAD_UP -> { mode(Cursor.Mode.SCROLL); hub.toast(t("Setas rolam e aproximam. OK termina.")) }
            KeyEvent.KEYCODE_DPAD_RIGHT -> { cursor.pulse(); here { hand.click(MouseEvents.RIGHT) } }
            KeyEvent.KEYCODE_DPAD_DOWN -> { mode(Cursor.Mode.DRAG); here { hand.press() }; hub.toast(t("Leve com as setas. OK solta.")) }
            KeyEvent.KEYCODE_DPAD_LEFT -> ask()
            else -> { cursor.pulse(); hand.click(); main.postDelayed({ hand.click() }, 90) }
        } }
        ring = null; main.postDelayed({ ringGone() }, 700)
    }
    /** O que fazer quando a roda tiver saído mesmo da tela. Contar quadros não basta: numa TV 4K lenta, ela ainda pode estar lá. */
    private var parting: (() -> Unit)? = null
    internal fun ringGone() { val f = parting ?: return; parting = null; main.post { if (!isFinishing) f() } }


    /** Escreve com o teclado do launcher, que também aceita o celular, no campo em que o ponteiro está. */
    private fun ask() {
        val x = cursor.x; val y = cursor.y; val had = Quill.waiting(this)
        modals?.type(t("Digitar na mesa"), hint = t("O texto entra no campo que está sob o ponteiro")) { text ->
            hub.scope.launch {
                delay(260)
                if (!Quill.waiting(this@DesktopActivity) || !had) { cursor.to(x, y); hand.click(); delay(220) }
                if (Quill.waiting(this@DesktopActivity)) Quill.write(this@DesktopActivity, text) else hub.toast(t("Clique num campo de texto e tente de novo"))
            }
        }
    }

    // ---- Teclas ----

    private val abnt = Abnt()
    /** Teclas que passeiam pelos botões de uma janela. */
    private val WALK = setOf(KeyEvent.KEYCODE_TAB, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN)
    /** Teclados que já mostraram ter letras. Antes disso, as setas deles valem como as de um controle. */
    private val boards = HashSet<Int>()
    private val eaten = HashSet<Int>()

    private fun lettered(e: KeyEvent) = e.keyCode in KeyEvent.KEYCODE_A..KeyEvent.KEYCODE_Z || e.keyCode == KeyEvent.KEYCODE_SPACE || e.keyCode == KeyEvent.KEYCODE_TAB || e.keyCode == KeyEvent.KEYCODE_ESCAPE || e.isCtrlPressed || e.isShiftPressed || e.isAltPressed || KeyEvent.isModifierKey(e.keyCode)

    /** Vem de um teclado de verdade? */
    private fun fromBoard(e: KeyEvent): Boolean {
        val d: InputDevice = e.device ?: return false
        if (d.id in boards) return true
        if (!Abnt.board(d) || !lettered(e)) return false
        boards += d.id
        return true
    }

    // ---- O teclado da tela ----

    /**
     * O teclado da TV só entra em cena para quem está com o controle. Para quem escreve num teclado de verdade ou no
     * celular, ele cobriria metade da mesa e ainda ficaria com as letras.
     */
    private var soft = true
    private fun soft(on: Boolean) {
        if (soft == on) return
        soft = on
        if (on) window.clearFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM)
        else { getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(window.decorView.windowToken, 0); window.addFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM) }
    }

    /** As teclas de um teclado de verdade são lidas aqui, antes de o teclado da tela poder ficar com elas. */
    private fun early(e: KeyEvent): Boolean {
        if (e.flags and KeyEvent.FLAG_SOFT_KEYBOARD != 0 || !fromBoard(e)) return false
        if (dispatchKeyEvent(e)) return true
        passed = e
        return false
    }
    private var passed: KeyEvent? = null

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        // Já passou por aqui e não era de ninguém: segue para o Android, que cuida do volume e do resto.
        if (e === passed) { passed = null; return false }
        if (reins?.key(e) == true) return true
        stir()
        // O que o próprio launcher escreve, vindo do celular ou do teclado da tela, vai direto ao campo.
        if (e.flags and KeyEvent.FLAG_SOFT_KEYBOARD != 0) return shortcut(e) || super.dispatchKeyEvent(e)
        if (fromBoard(e)) { soft(false); devices.typed = true; return typed(e) }
        if (Quill.waiting(this) && lettered(e)) return typed(e)
        return remote(e)
    }

    private fun typed(e: KeyEvent): Boolean {
        val down = e.action == KeyEvent.ACTION_DOWN
        if (down) { LastKey.name = KeyEvent.keyCodeToString(e.keyCode).removePrefix("KEYCODE_").replace('_', ' ').lowercase().replaceFirstChar { it.titlecase() } + if (e.unicodeChar >= 32) "  ${e.unicodeChar.and(0xFFFF).toChar()}" else "" }
        if (!down && eaten.remove(e.scanCode * 1_000 + e.keyCode)) { if (e.keyCode == KeyEvent.KEYCODE_META_LEFT || e.keyCode == KeyEvent.KEYCODE_META_RIGHT) shortcut(e); return true }
        if (e.keyCode == KeyEvent.KEYCODE_BACK) { if (!down) back(); return true }
        if (shortcut(e)) { if (down) eaten += e.scanCode * 1_000 + e.keyCode; return true }
        // Com o menu aberto, a primeira letra já é busca.
        if (down && desk.layer == Layer.MENU && !Quill.waiting(this) && e.unicodeChar > 32 && !e.isCtrlPressed && !e.isAltPressed) { desk.seek += e.unicodeChar.toChar(); return true }
        if (down && Quill.waiting(this) && brazilian(e.device)) {
            val s = abnt.read(e)
            if (s != null) { if (s.isNotEmpty()) Quill.write(this, s); eaten += e.scanCode * 1_000 + e.keyCode; return true }
        }
        if (down && e.keyCode in WALK && !Quill.waiting(this)) Lead.keys = true
        return super.dispatchKeyEvent(e)
    }

    private fun brazilian(d: InputDevice?): Boolean = when (desk.conf.keys) { "br" -> true; "tv" -> false; else -> I18n.current.tag == "pt-BR" && d != null && !Abnt.already(d) }

    /** Atalhos da mesa e, depois deles, os da janela à frente. Só na descida da tecla. */
    private fun shortcut(e: KeyEvent): Boolean {
        val w = desk.active; val ctrl = e.isCtrlPressed; val alt = e.isAltPressed; val busy = modals?.stack?.isNotEmpty() == true
        val down = e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0
        // A tecla do Windows abre o menu ao ser solta: apertada junto com outra, ela faz parte do atalho.
        if (e.keyCode == KeyEvent.KEYCODE_META_LEFT || e.keyCode == KeyEvent.KEYCODE_META_RIGHT) { if (down) alone = true else if (e.action == KeyEvent.ACTION_UP && alone) { alone = false; menu() }; return true }
        if (down) alone = false
        // Com a foto da tela à espera, só valem as teclas dela.
        desk.snip?.let { b -> if (down) when (e.keyCode) { KeyEvent.KEYCODE_ESCAPE -> back(); KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> Snip.keep(hub, desk, b, Snip.part(b, desk, Area(0f, 0f, 0f, 0f))) }; return true }
        val hit = when (e.keyCode) {
            KeyEvent.KEYCODE_ESCAPE -> if (ctrl) ({ menu() }) else if (busy || desk.brief != null || desk.popup != null || desk.layer != Layer.NONE || desk.cinema != null || desk.choosing != null) ({ back() }) else null
            KeyEvent.KEYCODE_ALL_APPS -> ({ menu() })
            KeyEvent.KEYCODE_S -> if (ctrl && alt || e.isMetaPressed && e.isShiftPressed) ({ Snip.begin(hub, desk, bare = false) }) else null
            KeyEvent.KEYCODE_SYSRQ -> ({ Snip.begin(hub, desk, if (alt) w else null, bare = false) })
            KeyEvent.KEYCODE_E -> if (e.isMetaPressed) ({ desk.launch("files") }) else null
            KeyEvent.KEYCODE_F9, KeyEvent.KEYCODE_APP_SWITCH -> ({ desk.layer = if (desk.layer == Layer.OVERVIEW) Layer.NONE else Layer.OVERVIEW })
            KeyEvent.KEYCODE_F11 -> w?.let { x -> ({ desk.toggleCinema(x) }) }
            KeyEvent.KEYCODE_F4 -> if (alt) w?.let { x -> ({ desk.close(x) }) } else null
            KeyEvent.KEYCODE_TAB -> if (alt) ({ desk.cycle(if (e.isShiftPressed) -1 else 1) }) else null
            KeyEvent.KEYCODE_D -> if (ctrl && alt || e.isMetaPressed) ({ desk.bare() }) else null
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> if ((ctrl && alt || e.isMetaPressed) && w != null) ({ desk.nudge(w, when (e.keyCode) { KeyEvent.KEYCODE_DPAD_LEFT -> -1; KeyEvent.KEYCODE_DPAD_RIGHT -> 1; else -> 0 }, when (e.keyCode) { KeyEvent.KEYCODE_DPAD_UP -> -1; KeyEvent.KEYCODE_DPAD_DOWN -> 1; else -> 0 }) }) else null
            else -> null
        }
        if (hit != null) { if (e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0) hit(); return true }
        if (e.action != KeyEvent.ACTION_DOWN || busy || desk.brief != null || desk.popup != null || desk.layer != Layer.NONE || w == null) return false
        if (w.keys?.invoke(e) == true) return true
        if (ctrl && !alt && w.own !is Tabs) when (e.keyCode) { KeyEvent.KEYCODE_PLUS, KeyEvent.KEYCODE_EQUALS, KeyEvent.KEYCODE_NUMPAD_ADD -> { w.size(1); return true }; KeyEvent.KEYCODE_MINUS, KeyEvent.KEYCODE_NUMPAD_SUBTRACT -> { w.size(-1); return true }; KeyEvent.KEYCODE_0 -> { w.size(0); return true } }
        return false
    }

    private var alone = false
    private fun menu() { desk.popup = null; desk.brief = null; desk.layer = if (desk.layer == Layer.MENU) Layer.NONE else Layer.MENU }

    private fun remote(e: KeyEvent): Boolean {
        val down = e.action == KeyEvent.ACTION_DOWN; val code = e.keyCode
        if (code == KeyEvent.KEYCODE_BACK) { if (!down) back(); return true }
        if (playing()) return if (game?.app == "pdf") reading(e) else super.dispatchKeyEvent(e)
        val arrow = when (code) { KeyEvent.KEYCODE_DPAD_LEFT -> -1 to 0; KeyEvent.KEYCODE_DPAD_RIGHT -> 1 to 0; KeyEvent.KEYCODE_DPAD_UP -> 0 to -1; KeyEvent.KEYCODE_DPAD_DOWN -> 0 to 1; else -> null }
        val ok = code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER || code == KeyEvent.KEYCODE_BUTTON_A
        if (arrow != null) {
            if (ring != null) { if (down && e.repeatCount == 0) choose(code); return true }
            mouse = false; driven = false; soft(true); cursor.show()
            if (mode == Cursor.Mode.SCROLL && arrow.first != 0) { if (down) near(arrow.first); return true }
            if (down) glide.press(code, arrow.first, arrow.second) else glide.release(code)
            return true
        }
        if (ok) {
            soft(true)
            main.removeCallbacks(hold)
            if (ring != null) { if (down && e.repeatCount == 0) choose(code); return true }
            if (mode != Cursor.Mode.POINT) { if (!down) { if (hand.dragging) hand.release(); mode(Cursor.Mode.POINT) }; return true }
            if (!down) { if (pressed) { pressed = false; cursor.show(); clickAt() } }
            else if (e.repeatCount == 0) { pressed = true; main.postDelayed(hold, 620) }
            // A primeira pausa de uma TV lenta não pode virar um toque longo por engano.
            else if (pressed) main.postDelayed(hold, (620 - (e.eventTime - e.downTime)).coerceAtLeast(0))
            return true
        }
        when (code) {
            KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_BUTTON_Y -> { if (!down) { cursor.show(); cursor.pulse(); hand.click(MouseEvents.RIGHT) }; return true }
            KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_PAGE_UP -> { if (down) { cursor.show(); hand.scroll(0f, -resources.displayMetrics.heightPixels * 0.22f) }; return true }
            KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_PAGE_DOWN -> { if (down) { cursor.show(); hand.scroll(0f, resources.displayMetrics.heightPixels * 0.22f) }; return true }
            in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> if (Quill.waiting(this)) { if (down) Quill.write(this, "${code - KeyEvent.KEYCODE_0}"); return true }
        }
        return super.dispatchKeyEvent(e)
    }

    /** No modo de rolar, as setas dos lados aproximam e afastam o conteúdo da janela. */
    private fun near(by: Int) { desk.active?.let { it.size(by); desk.save() } }

    // ---- Mouse de verdade ----

    private fun real(e: MotionEvent) { if (MouseEvents.real(e)) Glow.sweep(e.rawX, e.rawY); if (!MouseEvents.real(e)) return; mouse = true; stir(); if (e.actionMasked == MotionEvent.ACTION_DOWN) Lead.keys = false; if (cursor.on) { if (hand.dragging) hand.release(); cursor.hide() }; if (game != null && e.actionMasked == MotionEvent.ACTION_DOWN) game = null }
    override fun dispatchTouchEvent(e: MotionEvent): Boolean { real(e); return super.dispatchTouchEvent(e) }
    override fun dispatchGenericMotionEvent(e: MotionEvent): Boolean { real(e); return super.dispatchGenericMotionEvent(e) }

    // ---- O celular ----

    override val where = "desk"
    override val typing get() = com.fglauncher.app.ui.kit.Ask.now.value != null || Quill.waiting(this)
    override fun move(dx: Float, dy: Float) { stir(); soft(false); if (game != null) game = null; mouse = false; driven = false; cursor.show(); cursor.by(dx, dy) }
    override fun press(button: Int) { stir(); soft(false); Lead.keys = false; cursor.show(); cursor.pulse(); hand.press(button) }
    override fun release() { if (hand.dragging) hand.release() }
    override fun scroll(dx: Float, dy: Float) { stir(); hand.scroll(dx, dy) }

    private var spread = 1f
    override fun pinch(phase: Int, by: Float) {
        stir()
        if (phase != 1) { spread = 1f; return }
        val d = density(); val x = cursor.x / d; val y = cursor.y / d
        val w = desk.wins.filter { !it.small && x >= it.x && x <= it.x + it.w && y >= it.y && y <= it.y + it.h }.maxByOrNull(desk::order) ?: return
        if (w.pinch?.invoke(by) == true) return
        // Nas outras janelas, a pinça muda o tamanho do conteúdo em degraus.
        spread *= by
        if (spread > 1.16f) { w.size(1); spread = 1f } else if (spread < 0.86f) { w.size(-1); spread = 1f }
    }

    override fun sweep(way: String) { stir(); when (way) { "up" -> desk.layer = if (desk.layer == Layer.OVERVIEW) Layer.NONE else Layer.OVERVIEW; "down" -> if (desk.layer != Layer.NONE) desk.layer = Layer.NONE else desk.bare(); "left" -> desk.cycle(1); else -> desk.cycle(-1) } }
    override fun key(code: Int, meta: Int) { val a = com.fglauncher.app.ui.kit.Ask.now.value; if (code == KeyEvent.KEYCODE_BACK) back() else if (a != null && code == KeyEvent.KEYCODE_ENTER) a.finish() else Quill.key(this, code, meta) }
    override fun write(text: String) { com.fglauncher.app.ui.kit.Ask.now.value?.put(text) ?: Quill.write(this, text) }
    override fun erase(n: Int) = repeat(n) { com.fglauncher.app.ui.kit.Ask.now.value?.back() ?: Quill.erase(this) }

    override fun onConfigurationChanged(c: Configuration) { super.onConfigurationChanged(c); if (!mouse && !cursor.on) cursor.show() }
}

/** Confere se dá para sair: um texto que não pôde ser guardado segura a porta. */
private object Ending { fun ready(desk: Desk) = desk.wins.toList().all { w -> runCatching { w.closing?.invoke() }.getOrNull() != false } }
