package com.fglauncher.app.ui.kit

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.fglauncher.app.Hub
import com.fglauncher.app.core.t
import com.fglauncher.app.system.Clip
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** O que se vai digitar: muda o teclado que aparece na TV e o que aparece no celular. */
enum class Typing { TEXT, SECRET, NUMBER, IP, URL }

/** Um campo aberto na TV, à espera de texto. O teclado da tela, um teclado de verdade e o celular escrevem todos aqui. */
class Ask(val title: String, val hint: String, val kind: Typing, start: String, private val done: (String) -> Unit) {
    val id: String = java.lang.Long.toString(System.nanoTime(), 36)
    var text by mutableStateOf(start)
        private set
    var at by mutableIntStateOf(start.length)
        private set

    fun put(s: String) { text = text.take(at) + s + text.drop(at); at += s.length }
    fun back() { if (at > 0) { text = text.take(at - 1) + text.drop(at); at-- } }
    fun move(by: Int) { at = (at + by).coerceIn(0, text.length) }
    fun set(s: String) { text = s.take(4_000); at = text.length }
    fun finish() = done(text.trim())

    companion object {
        private val open = ArrayList<Ask>()
        private val state = MutableStateFlow<Ask?>(null)
        /** O campo que está na tela agora, se houver. */
        val now: StateFlow<Ask?> = state
        internal fun open(a: Ask) { open += a; state.value = a }
        internal fun close(a: Ask) { open -= a; state.value = open.lastOrNull() }
    }
}

/**
 * Endereços ficam escondidos até a pessoa pedir para ver: quem grava a tela da TV não precisa mostrar a própria rede. O olho
 * vale para tudo o que está na tela e se fecha sozinho depois de um minuto.
 */
object Peek {
    var on by mutableStateOf(false)
        private set
    private val hand = android.os.Handler(android.os.Looper.getMainLooper())
    private val shut = Runnable { on = false }
    fun toggle() { on = !on; hand.removeCallbacks(shut); if (on) hand.postDelayed(shut, 60_000) }
}

@Composable
fun veiled(text: String): String = if (Fg.conf.hideAddresses == 0 || Peek.on || text.isBlank()) text else "••••••••••"

/** O mesmo, para quem não desenha: o endereço some de dentro de uma frase. */
fun veil(text: String, level: Int): String = if (level == 0 || Peek.on || text.isBlank()) text else text.replace(Regex("""\b\d{1,3}(\.\d{1,3}){3}\b"""), "•••••••")

@Composable
fun PeekBud() { if (Fg.conf.hideAddresses > 0) Bud(if (Peek.on) Ic.eyeOff else Ic.eye, if (Peek.on) t("Esconder") else t("Mostrar")) { Peek.toggle() } }

/** O código QR leva o endereço dentro dele. Quem escolheu esconder também os códigos vê só um olho, até pedir. */
@Composable
fun AddressQr(text: String, size: Dp) {
    if (Fg.conf.hideAddresses < 2 || Peek.on) Qr(text, size)
    else HaloHost(Modifier.size(size).background(Fg.c.raised, RoundedCornerShape(size * 0.09f))) { Box(Modifier.size(size), Alignment.Center) { PeekBud() } }
}

/** Pede um texto. O teclado é do próprio launcher, já aberto, e o código para usar o celular fica sempre à vista. */
fun Modals.type(title: String, start: String = "", hint: String = "", kind: Typing = Typing.TEXT, action: String? = null, onDone: (String) -> Unit) = open { close -> TypeWindow(title, start, hint, kind, action, close, onDone) }

/** Uma janela de IP como a das câmeras, para os testes. */
internal fun Modals.typeForTest(onDone: (String) -> Unit) = type("IP da câmera", "", "Exemplo: 192.168.1.50", Typing.IP, onDone = onDone)

@Composable
private fun BoxScope.TypeWindow(title: String, start: String, hint: String, kind: Typing, action: String?, close: () -> Unit, onDone: (String) -> Unit) {
    val hub = Hub.get(LocalContext.current)
    val ask = remember { Ask(title, hint, kind, start) { close(); onDone(it) } }
    DisposableEffect(ask) { Ask.open(ask); onDispose { Ask.close(ask) } }
    LaunchedEffect(Unit) { hub.phone.key; hub.phone.start() }
    val address by hub.phone.address.collectAsState()
    val visit by hub.phone.lastVisit.collectAsState()
    val opened = remember { android.os.SystemClock.elapsedRealtime() }
    var system by remember { mutableStateOf(false) }
    val private = kind == Typing.SECRET || (Fg.conf.hideAddresses > 0 && (kind == Typing.IP || kind == Typing.URL))
    var show by remember { mutableStateOf(!private || Peek.on) }
    // Com o teclado da TV, a janela sobe: ele ocupa a metade de baixo da tela.
    Box(Modifier.fillMaxSize().padding(vertical = 18.dp), if (system) Alignment.TopCenter else Alignment.Center) {
        Glass(Modifier.width(872.dp).onPreviewKeyEvent { e -> !system && hard(hub, e.nativeKeyEvent, ask) }) {
            Column(Modifier.padding(horizontal = 26.dp, vertical = 20.dp), Arrangement.spacedBy(14.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(26.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), Arrangement.spacedBy(9.dp)) {
                        Txt(title, Type.title, lines = 2)
                        if (hint.isNotEmpty()) Txt(hint, Type.small, Fg.c.muted, lines = 2)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(1f)) { if (system) SystemField(ask, show) else Shown(ask, show) }
                            if (private) Bud(if (show) Ic.eyeOff else Ic.eye, if (show) t("Esconder") else t("Mostrar")) { show = !show }
                        }
                    }
                    if (address != null) Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        AddressQr("$address#digitar", 122.dp)
                        if (visit > opened) Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Ic.checkCircle, 15.dp, Fg.c.accent, true); Txt(t("Celular conectado"), Type.small, Fg.c.accent) }
                        else Txt(t("Digitar pelo celular"), Type.small, Fg.c.muted)
                    }
                }
                if (system) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(action ?: t("Pronto"), Ic.check, primary = true) { ask.finish() }
                    Button(t("Teclado do launcher"), Ic.keyboard) { system = false }
                    Button(t("Cancelar")) { close() }
                } else Keys(hub, ask, action) { system = true }
            }
        }
    }
}

/** Um teclado de verdade, ou os números do controle, escrevem direto, sem passar pelas teclas da tela. */
private fun hard(hub: Hub, e: KeyEvent, ask: Ask): Boolean {
    if (e.isCtrlPressed && !e.isAltPressed && (e.keyCode == KeyEvent.KEYCODE_V || e.keyCode == KeyEvent.KEYCODE_C || e.keyCode == KeyEvent.KEYCODE_X)) {
        if (e.action != KeyEvent.ACTION_DOWN || e.repeatCount > 0) return true
        if (e.keyCode == KeyEvent.KEYCODE_V) Clip.read(hub.app)?.let { ask.put(it.replace('\n', ' ').trim()) }
        // Aqui não há trecho escolhido: vale o texto todo. Uma senha não sai da caixa.
        else if (ask.kind != Typing.SECRET && ask.text.isNotEmpty()) { Clip.copy(hub.app, ask.text); if (e.keyCode == KeyEvent.KEYCODE_X) ask.set("") }
        return true
    }
    if (e.keyCode == KeyEvent.KEYCODE_DEL) { if (e.action == KeyEvent.ACTION_DOWN) ask.back(); return true }
    if (e.keyCode in setOf(KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_TAB, KeyEvent.KEYCODE_ESCAPE)) return false
    val c = e.unicodeChar
    if (c < 32 || e.isCtrlPressed || e.isAltPressed) return false
    if (e.action == KeyEvent.ACTION_DOWN) ask.put(c.toChar().toString())
    return true
}

/** O que já foi digitado, com o cursor. Escondido, mostra por um instante só a última letra. */
@Composable
private fun Shown(ask: Ask, show: Boolean) {
    val c = Fg.c
    var fresh by remember { mutableIntStateOf(-1) }
    val before = remember { intArrayOf(ask.text.length) }
    LaunchedEffect(ask.text) { if (ask.text.length == before[0] + 1) { fresh = ask.at - 1; before[0] = ask.text.length; delay(1_100); fresh = -1 } else { before[0] = ask.text.length; fresh = -1 } }
    val seen = if (show) ask.text else ask.text.mapIndexed { i, ch -> if (i == fresh) ch else '•' }.joinToString("")
    val head = seen.take(ask.at).let { if (it.length > 38) "…" + it.takeLast(37) else it }
    val tail = seen.drop(ask.at).take((42 - head.length).coerceAtLeast(4))
    CompositionLocalProvider(LocalLayoutDirection provides if (ask.kind == Typing.TEXT) LocalLayoutDirection.current else LayoutDirection.Ltr) {
        Row(Modifier.fillMaxWidth().height(52.dp).background(c.deep.copy(alpha = 0.5f), RoundedCornerShape(16.dp)).border(2.dp, c.accent, RoundedCornerShape(16.dp)).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Txt(head, Type.heading, lines = 1)
            Box(Modifier.padding(horizontal = 1.dp).size(2.dp, 26.dp).background(c.accent))
            Txt(tail, Type.heading, lines = 1)
        }
    }
}

/** O teclado da própria TV, para quem prefere, dita por voz ou escreve em outro alfabeto. */
@Composable
private fun SystemField(ask: Ask, show: Boolean) {
    val field = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val view = LocalView.current
    LaunchedEffect(Unit) {
        val manager = view.context.getSystemService(android.view.inputmethod.InputMethodManager::class.java)
        // Nas TVs o teclado costuma ignorar o primeiro pedido, feito antes de o campo estar pronto.
        repeat(12) { runCatching { field.requestFocus() }; delay(90); keyboard?.show(); if (it > 3 && android.os.Build.VERSION.SDK_INT >= 30 && view.rootWindowInsets?.isVisible(android.view.WindowInsets.Type.ime()) == true) return@LaunchedEffect; if (it == 6) manager?.showSoftInput(view, 0) }
    }
    Field(ask.text, { ask.set(it) }, field, secret = !show, number = ask.kind == Typing.NUMBER || ask.kind == Typing.IP) { ask.finish() }
}

private const val LETTERS = "1234567890|qwertyuiop|asdfghjkl@|zxcvbnm.-_"
private const val SIGNS = "1234567890|!#$%&*()+=|/:;,?\"'\\|~|[]{}<>^`´¨"
private const val ACCENTS = "1234567890|áàâãäéêèëç|íîïóôõöúüñ|ìòùû¿¡ºª€£"

@Composable
private fun Keys(hub: Hub, ask: Ask, action: String?, onSystem: () -> Unit) {
    var page by remember { mutableIntStateOf(0) }
    var pad by remember { mutableStateOf(ask.kind == Typing.IP || ask.kind == Typing.NUMBER) }
    // 0 minúsculas, 1 só a próxima maiúscula, 2 todas maiúsculas.
    var shift by remember { mutableIntStateOf(0) }
    val first = remember { FocusRequester() }
    var inside by remember { mutableStateOf(false) }
    LaunchedEffect(pad) { repeat(60) { runCatching { first.requestFocus() }; delay(24); if (inside) return@LaunchedEffect } }
    Column(Modifier.fillMaxWidth().onFocusChanged { inside = it.hasFocus }, Arrangement.spacedBy(6.dp)) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            // As fileiras de teclas não lembram a última usada: a seta tem de ir à tecla vizinha, e não voltar a uma lá longe.
            if (pad) Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                Column(Modifier.width(380.dp), Arrangement.spacedBy(6.dp)) {
                    listOf("123", "456", "789", ".0<").forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { row.forEach { d ->
                        when (d) {
                            '<' -> Key(glyph = Ic.backspace, name = t("Apagar"), onLong = { ask.set("") }) { ask.back() }
                            '.' -> if (ask.kind == Typing.IP) Key(".") { ask.put(".") } else Box(Modifier.weight(1f))
                            else -> Key("$d", requester = if (d == '1') first else null) { ask.put("$d") }
                        }
                    } } }
                }
                Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
                    // Quase toda câmera tem o mesmo começo de IP que a TV: um toque escreve essa parte.
                    val net = hub.net.now.collectAsState().value.ip.substringBeforeLast('.', "")
                    if (ask.kind == Typing.IP && net.isNotEmpty()) Row { Key(if (Fg.conf.hideAddresses > 0 && !Peek.on) t("Mesmo começo do IP da TV") else "$net.") { ask.set("$net.") } }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { Key(t("Letras e símbolos"), glyph = Ic.keyboard, weight = 2f) { pad = false }; Key(t("Colar"), glyph = Ic.clipboard) { com.fglauncher.app.system.Clip.latest(hub)?.let { ask.put(it) } ?: hub.toast(t("Nada copiado ainda. Copie um texto no celular conectado.")) } }
                    Row { Key(action ?: t("Pronto"), glyph = Ic.check, strong = true) { ask.finish() } }
                }
            } else {
                if (ask.kind == Typing.URL) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf("https://", "http://", "rtsp://", "www.", ".com", ".com.br", ".m3u").forEach { s -> Key(s, small = true) { if (s.endsWith("//")) ask.set(s + ask.text.substringAfter("//", "")) else ask.put(s) } } }
                listOf(LETTERS, SIGNS, ACCENTS)[page].split('|').forEachIndexed { r, row -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEachIndexed { i, ch ->
                        val s = if (shift > 0) ch.toString().uppercase() else ch.toString()
                        Key(s, requester = if (r == 1 && i == 0) first else null, onLong = { ask.put(ch.toString().uppercase()) }) { ask.put(s); if (shift == 1) shift = 0 }
                    }
                } }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Key(glyph = Ic.up, name = t("Maiúsculas"), on = shift > 0) { shift = (shift + 1) % 3 }
                    Key(if (page == 1) "abc" else "#+=", on = page == 1) { page = if (page == 1) 0 else 1 }
                    Key(if (page == 2) "abc" else "áç", on = page == 2) { page = if (page == 2) 0 else 2 }
                    Key(glyph = Ic.left, name = t("Para a esquerda")) { ask.move(-1) }
                    Key(glyph = Ic.right, name = t("Para a direita")) { ask.move(1) }
                    Key(glyph = Ic.space, name = t("Espaço"), weight = 2.2f) { ask.put(" ") }
                    Key(glyph = Ic.backspace, name = t("Apagar"), onLong = { ask.set("") }) { ask.back() }
                    Key(glyph = Ic.clipboard, name = t("Colar")) { com.fglauncher.app.system.Clip.latest(hub)?.let { ask.put(it) } ?: hub.toast(t("Nada copiado ainda. Copie um texto no celular conectado.")) }
                    Key(glyph = Ic.keyboard, name = t("Teclado da TV")) { onSystem() }
                    Key(action ?: t("Pronto"), glyph = Ic.check, strong = true, weight = 2.4f) { ask.finish() }
                }
            }
        }
    }
}

@Composable
private fun RowScope.Key(label: String = "", glyph: Glyph? = null, name: String = label, on: Boolean = false, strong: Boolean = false, small: Boolean = false, weight: Float = 1f, requester: FocusRequester? = null, onLong: (() -> Unit)? = null, onClick: () -> Unit) {
    val touch = rememberTouch()
    val c = Fg.c
    val ink = if (on || strong) c.accent else c.text
    Row(
        Modifier.weight(weight).height(if (small) 36.dp else 42.dp).body(touch, 12.dp, if (on) c.line else c.raised.copy(alpha = 0.7f)).tv(touch, 12.dp, fill = true, requester = requester, onLong = onLong, onClick = onClick),
        Arrangement.spacedBy(9.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
    ) {
        if (glyph != null) Icon(glyph, 20.dp, ink, on || strong, heat = touch.heat, hot = c.onAccent)
        if (label.isNotEmpty()) Txt(label, if (label.length > 2) Type.label else Type.heading, ink, lines = 1, heat = touch.heat, hot = c.onAccent)
    }
}
