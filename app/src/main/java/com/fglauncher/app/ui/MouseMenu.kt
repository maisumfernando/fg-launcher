package com.fglauncher.app.ui

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.fglauncher.app.Hub
import com.fglauncher.app.Place
import com.fglauncher.app.UiEvent
import com.fglauncher.app.core.t
import com.fglauncher.app.desk.Desk
import com.fglauncher.app.system.Actions
import com.fglauncher.app.system.Clip
import com.fglauncher.app.ui.kit.Ask
import com.fglauncher.app.ui.kit.Firm
import com.fglauncher.app.ui.kit.Glass
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Line
import com.fglauncher.app.ui.kit.LocalModals
import com.fglauncher.app.ui.kit.Typing
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * O botão direito do mouse nas telas da TV. Num item, ele abre as opções do item, como segurar OK. Fora de um item, abre este menu:
 * voltar, a tela inicial ou, com um campo de texto aberto, copiar e colar. É o que devolve o Voltar a quem está só com o mouse.
 */
@Composable
fun MouseMenu(hub: Hub, root: Firm, home: () -> Boolean = { false }) {
    val modals = LocalModals.current
    DisposableEffect(root) {
        var open = false
        root.reins?.menu = menu@{ x, y ->
            if (open) return@menu
            val ask = Ask.now.value; val first = home() && modals.stack.isEmpty(); open = true
            modals.open { close ->
                DisposableEffect(Unit) { onDispose { open = false } }
                Near(x, y, close) {
                    // Primeiro o menu sai da tela, depois a escolha vale: um Voltar com ele aberto só o fecharia.
                    fun then(f: () -> Unit) { close(); hub.scope.launch { delay(90); f() } }
                    if (ask != null) {
                        Line(t("Colar"), glyph = Ic.clipboard) { then { Clip.read(hub.app)?.let { ask.put(it.replace('\n', ' ').trim()) } ?: hub.toast(t("Nada copiado ainda. Copie um texto no celular conectado.")) } }
                        if (ask.text.isNotEmpty()) {
                            if (ask.kind != Typing.SECRET) Line(t("Copiar tudo"), glyph = Ic.copy) { then { Clip.copy(hub.app, ask.text); hub.toast(t("Copiado")) } }
                            Line(t("Apagar tudo"), glyph = Ic.backspace) { then { ask.set("") } }
                        }
                    }
                    if (first) {
                        Line(t("Modo desktop"), glyph = Ic.monitor) { then { Desk.enter(hub) } }
                        Line(t("Ajustes"), glyph = Ic.gear) { then { hub.events.tryEmit(UiEvent.Open(Place.SETTINGS)) } }
                    } else {
                        Line(t("Voltar"), glyph = Ic.arrowLeft) { then { root.reins?.back?.invoke() } }
                        Line(t("Tela inicial"), glyph = Ic.house) { then { Actions.run(hub, "home") } }
                    }
                }
            }
        }
        onDispose { root.reins?.menu = null }
    }
}

/** Um cartão junto do clique, sempre inteiro dentro da tela. Clicar fora fecha. */
@Composable
private fun Near(x: Float, y: Float, close: () -> Unit, content: @Composable () -> Unit) = Layout({ Glass(Modifier.width(280.dp), corner = 20.dp) { Column(Modifier.padding(6.dp)) { content() } } }, Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { close() } }) { m, box ->
    val i = m[0].measure(Constraints(maxWidth = box.maxWidth, maxHeight = box.maxHeight)); val pad = 10.dp.roundToPx()
    layout(box.maxWidth, box.maxHeight) { i.place(x.roundToInt().coerceIn(pad, (box.maxWidth - i.width - pad).coerceAtLeast(pad)), y.roundToInt().coerceIn(pad, (box.maxHeight - i.height - pad).coerceAtLeast(pad))) }
}
