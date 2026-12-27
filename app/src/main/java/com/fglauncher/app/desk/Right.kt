package com.fglauncher.app.desk

import android.os.SystemClock
import android.view.KeyEvent
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.fglauncher.app.Hub
import com.fglauncher.app.core.t
import com.fglauncher.app.mouse.Quill
import com.fglauncher.app.system.Clip
import com.fglauncher.app.ui.kit.Ic
import kotlinx.coroutines.launch

// O botão direito nos textos e nas páginas.

/** O que se pode fazer com um texto. [some] diz se há algo selecionado e [any], se há texto. */
@Composable
fun EditMenu(some: Boolean, any: Boolean, edit: Boolean = true, close: () -> Unit, cut: () -> Unit = {}, copy: () -> Unit, paste: () -> Unit = {}, all: () -> Unit) = Panel(Modifier.width(236.dp)) {
    val app = LocalContext.current; val ready = remember { Clip.read(app) != null }
    if (edit) Item(t("Recortar"), Ic.scissors, hint = "Ctrl+X", enabled = some) { close(); cut() }
    Item(t("Copiar"), Ic.copy, hint = "Ctrl+C", enabled = some) { close(); copy() }
    if (edit) Item(t("Colar"), Ic.clipboard, hint = "Ctrl+V", enabled = ready) { close(); paste() }
    Rule()
    Item(t("Selecionar tudo"), Ic.checkSquare, hint = "Ctrl+A", enabled = any) { close(); all() }
}

/** Avisa do clique com o botão direito antes de qualquer outro, no lugar em que ele foi, nas medidas da mesa. */
@Composable
fun Modifier.onRight(press: (right: Boolean) -> Unit = {}, f: (Float, Float) -> Unit): Modifier {
    val act by rememberUpdatedState(f); val down by rememberUpdatedState(press); val spot = remember { arrayOfNulls<LayoutCoordinates>(1) }; val density = LocalDensity.current.density
    return onGloballyPositioned { spot[0] = it }.pointerInput(density) { awaitPointerEventScope { var on = false; while (true) {
        val e = awaitPointerEvent(PointerEventPass.Initial)
        if (e.type == PointerEventType.Press) { on = e.buttons.isSecondaryPressed; down(on) }
        if (!on || e.type != PointerEventType.Press && e.type != PointerEventType.Release && e.type != PointerEventType.Move) continue
        e.changes.forEach { it.consume() }
        if (e.type == PointerEventType.Release) { on = false; spot[0]?.takeIf { it.isAttached }?.localToRoot(e.changes.first().position)?.let { act(it.x / density, it.y / density) } }
    } } }
}

/**
 * Pede o foco e insiste: a tela sem foco desvia o primeiro pedido para o último item que o teve, e só o repetido chega aqui.
 * Sem isso, depois de um clique no fundo da mesa, nenhum campo de texto recebia o teclado.
 */
fun FocusRequester.grab() = repeat(3) { runCatching { requestFocus() } }

/** Um campo de texto da mesa, com o menu do botão direito. */
@Composable
fun Words(value: String, onChange: (String) -> Unit, modifier: Modifier, style: TextStyle, tint: Color, single: Boolean = true, requester: FocusRequester = remember { FocusRequester() }, options: KeyboardOptions = KeyboardOptions.Default, actions: KeyboardActions = KeyboardActions.Default) {
    val desk = LocalDesk.current; val app = LocalContext.current
    var held by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    val now = if (held.text == value) held else held.copy(text = value, selection = if (held.selection.end >= held.text.length) TextRange(value.length) else held.selection)
    SideEffect { if (now.selection != held.selection || now.composition != held.composition) held = now }
    fun set(v: TextFieldValue) { val was = now.text; held = v; if (v.text != was) onChange(v.text) }
    // Um clique em outro lugar, mesmo num item do menu, tira o foco do campo e desfaz a escolha: ela é guardada no aperto do botão, e o campo volta como estava.
    val kept = remember { arrayOf(TextRange.Zero) }; val mine = remember { BooleanArray(1) }; val view = LocalView.current; val scope = rememberCoroutineScope()
    // Ao voltar ao campo, alguns teclados de TV recomeçam pondo o cursor no fim, o que desfaria a escolha recém-feita. Por um instante, isso é recusado.
    val firm = remember { LongArray(1) }
    fun heard(v: TextFieldValue) { if (v.text == held.text && v.selection.collapsed && !held.selection.collapsed && SystemClock.uptimeMillis() < firm[0]) return; set(v) }
    BasicTextField(now, ::heard, modifier.onFocusChanged { mine[0] = it.isFocused }.focusRequester(requester).pointerHoverIcon(PointerIcon.Text).onRight({ right -> if (right) kept[0] = held.selection else view.post { if (!mine[0]) requester.grab() }; firm[0] = 0 }) { x, y ->
        fun back(text: String, at: TextRange) { set(TextFieldValue(text, at)); if (!at.collapsed) firm[0] = SystemClock.uptimeMillis() + 1_200; scope.launch { repeat(2) { withFrameNanos { } }; requester.grab() } }
        val s = held.text; val a = kept[0].min.coerceAtMost(s.length); val b = kept[0].max.coerceAtMost(s.length); val some = s.substring(a, b)
        fun put(new: String) = back(s.replaceRange(a, b, new), TextRange(a + new.length))
        back(s, TextRange(a, b))
        desk.brief = Popup(x, y) { close -> EditMenu(a < b, s.isNotEmpty(), close = close, cut = { Clip.copy(app, some); put("") }, copy = { Clip.copy(app, some); back(s, TextRange(a, b)) }, paste = { Clip.read(app)?.let { put(if (single) it.replace('\n', ' ').trim() else it) } }, all = { back(s, TextRange(0, s.length)) }) }
    }, textStyle = style, singleLine = single, cursorBrush = SolidColor(tint), keyboardOptions = options, keyboardActions = actions)
}

/** O que está sob o clique com o botão direito numa página. */
class Under(val link: String, val image: String, val text: String, val edit: Boolean)

/** O menu do botão direito numa página da internet. */
@Composable
fun WebMenu(hub: Hub, desk: Desk, tabs: Tabs, tab: Tab, u: Under, close: () -> Unit) = Panel(Modifier.width(272.dp)) {
    val app = LocalContext.current; val web = tab.web
    // A própria página cumpre a ordem, no campo clicado: ao receber o foco de volta, ela o daria ao primeiro item. Num quadro de outro site dentro dela, isso não alcança, e vai a tecla.
    fun ask(order: String, text: String, code: Int) { close(); val v = web ?: return; if (!v.hasFocus()) v.requestFocus(); v.evaluateJavascript("(function(){var e=window.__fge;if(e&&document.activeElement!==e)e.focus();return document.execCommand('$order',false,${org.json.JSONObject.quote(text)})})()") { if (it != "true") Quill.ctrl(v, code) } }
    if (u.link.isNotEmpty()) {
        Item(t("Abrir em outra aba"), Ic.openOut) { close(); tabs.add(u.link) }
        Item(t("Copiar o endereço"), Ic.link) { close(); Clip.copy(app, u.link); hub.toast(t("Copiado")) }
        Rule()
    }
    if (u.image.isNotEmpty()) { Item(t("Baixar a imagem"), Ic.image) { close(); web?.let { desk.downloads.web(tab, it, u.image, it.settings.userAgentString, null, null, -1) } }; Rule() }
    if (u.edit || u.text.isNotEmpty()) {
        if (u.edit) Item(t("Recortar"), Ic.scissors, hint = "Ctrl+X", enabled = u.text.isNotEmpty()) { Clip.copy(app, u.text); ask("delete", "", KeyEvent.KEYCODE_X) }
        Item(t("Copiar"), Ic.copy, hint = "Ctrl+C", enabled = u.text.isNotEmpty()) { close(); Clip.copy(app, u.text) }
        if (u.edit) Item(t("Colar"), Ic.clipboard, hint = "Ctrl+V", enabled = remember { Clip.read(app) != null }) { ask("insertText", Clip.read(app).orEmpty(), KeyEvent.KEYCODE_V) }
        if (!u.edit) Item(t("Pesquisar este texto"), Ic.search) { close(); tabs.go(u.text.replace('\n', ' ').take(200), tabs.add()) }
        Rule()
    }
    if (u.link.isEmpty() && !u.edit) {
        Item(t("Voltar"), Ic.arrowLeft, hint = "Alt+←", enabled = tab.back) { close(); web?.goBack() }
        Item(t("Avançar"), Ic.arrowRight, hint = "Alt+→", enabled = tab.next) { close(); web?.goForward() }
        Item(t("Recarregar"), Ic.refresh, hint = "F5") { close(); web?.reload() }
        Rule()
    }
    Item(t("Selecionar tudo"), Ic.checkSquare, hint = "Ctrl+A") { ask("selectAll", "", KeyEvent.KEYCODE_A) }
}
