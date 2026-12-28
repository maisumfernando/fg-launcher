package com.fglauncher.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.ui.input.key.onPreviewKeyEvent
import android.view.KeyEvent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.fglauncher.app.Hub
import com.fglauncher.app.core.Config
import com.fglauncher.app.core.Macro
import com.fglauncher.app.core.RowKind
import com.fglauncher.app.core.RowSpec
import com.fglauncher.app.core.k
import com.fglauncher.app.core.t
import com.fglauncher.app.system.Actions
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.ActionPicker
import com.fglauncher.app.ui.kit.Button
import com.fglauncher.app.ui.kit.Empty
import com.fglauncher.app.ui.kit.Glass
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Icon
import com.fglauncher.app.ui.kit.Line
import com.fglauncher.app.ui.kit.LocalModals
import com.fglauncher.app.ui.kit.Txt
import com.fglauncher.app.ui.kit.keepFocus
import com.fglauncher.app.ui.kit.pick
import com.fglauncher.app.ui.kit.rememberTouch
import com.fglauncher.app.ui.kit.tv
import com.fglauncher.app.ui.kit.type
import java.util.UUID

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun Tall(title: String, text: String? = null, width: Int = 600, main: FocusRequester? = null, foot: (@Composable () -> Unit)? = null, content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) = Glass(Modifier.width(width.dp).height(480.dp)) {
    Column(Modifier.padding(24.dp)) {
        Txt(title, Type.title)
        if (text != null) Txt(text, Type.small.copy(fontSize = Type.text.fontSize), Fg.c.muted, Modifier.padding(top = 4.dp))
        LazyColumn(Modifier.weight(1f).padding(top = 12.dp).keepFocus(), verticalArrangement = Arrangement.spacedBy(2.dp), content = content)
        // Quem desce da lista cai no botão principal da janela, e não no que estiver mais perto.
        val enter = if (main == null) Modifier else Modifier.focusProperties { onEnter = { if (requestedFocusDirection == FocusDirection.Down) main.requestFocus() } }.focusGroup()
        if (foot != null) Row(Modifier.padding(top = 12.dp).then(enter), Arrangement.spacedBy(10.dp)) { foot() }
    }
}

/** Setas para os lados mudam a ordem de uma linha; OK abre o que ela faz. */
private fun <T> List<T>.moved(i: Int, by: Int): List<T> = if (i + by !in indices) this else toMutableList().apply { add(i + by, removeAt(i)) }

@Composable
fun RowsEditor(hub: Hub, close: () -> Unit) {
    val rows = Fg.conf.rows
    val modals = LocalModals.current
    fun put(l: List<RowSpec>) = hub.store.edit { it.copy(rows = l) }
    Tall(t("Fileiras da tela inicial"), t("Setas para os lados mudam a ordem. OK mostra ou esconde. Segure OK para mais."), foot = {
        Button(t("Criar um grupo"), Ic.plus) { modals.type(t("Nome do grupo"), hint = t("Exemplo: Crianças")) { n -> if (n.isNotEmpty()) { put(rows + RowSpec(UUID.randomUUID().toString().take(8), RowKind.GROUP, n)); hub.toast(t("Grupo criado. Ponha aplicativos nele segurando OK sobre cada um.")) } } }
        Button(t("Pronto"), primary = true) { close() }
    }) {
        itemsIndexed(rows, key = { _, r -> r.id }) { i, r ->
            Line(t(r.title), if (r.kind == RowKind.GROUP) t("Grupo com {0} aplicativos", r.apps.size) else null, Ic.list, on = r.visible, modifier = Modifier.animateItem(), onKey = { k ->
                when (k) { KeyEvent.KEYCODE_DPAD_LEFT -> { put(rows.moved(i, -1)); true }; KeyEvent.KEYCODE_DPAD_RIGHT -> { put(rows.moved(i, 1)); true }; else -> false }
            }, onLong = {
                modals.pick<String>(t(r.title), buildList { if (r.kind == RowKind.CONTINUE) add("watch" to t("O que aparece aqui")); add("name" to t("Mudar o nome")); if (r.kind == RowKind.GROUP) add("del" to t("Apagar o grupo")) }, null) { v ->
                    if (v == "watch") modals.open { c -> com.fglauncher.app.ui.WatchSheet(hub, c) } else if (v == "del") put(hub.store.now.rows.filterNot { it.id == r.id }) else modals.type(t("Mudar o nome"), t(r.title)) { n -> if (n.isNotEmpty()) put(hub.store.now.rows.map { if (it.id == r.id) it.copy(title = n) else it }) }
                }
            }) { put(rows.map { if (it.id == r.id) it.copy(visible = !it.visible) else it }) }
        }
    }
}

@Composable
fun ListEditor(hub: Hub, close: () -> Unit, title: String, get: (Config) -> List<String>, put: (Config, List<String>) -> Config) {
    val list = get(Fg.conf)
    val modals = LocalModals.current
    fun save(l: List<String>) = hub.store.edit { put(it, l) }
    Tall(title, t("Setas para os lados mudam a ordem. OK tira da lista."), foot = {
        Button(t("Adicionar"), Ic.plus) { modals.open { c2 -> ActionPicker(hub, c2) { id -> if (id !in get(hub.store.now)) save(get(hub.store.now) + id) } } }
        Button(t("Pronto"), primary = true) { close() }
    }) {
        itemsIndexed(list, key = { _, id -> id }) { i, id ->
            val a = Actions.info(hub, id)
            Line(a.title, glyph = a.glyph, modifier = Modifier.animateItem(), onKey = { k -> when (k) { KeyEvent.KEYCODE_DPAD_LEFT -> { save(list.moved(i, -1)); true }; KeyEvent.KEYCODE_DPAD_RIGHT -> { save(list.moved(i, 1)); true }; else -> false } }, end = { heat -> Icon(Ic.minus, 16.dp, Fg.c.muted, heat = heat, hot = Fg.c.onAccent) }) { save(list - id) }
        }
    }
}

@Composable
fun MacrosEditor(hub: Hub, close: () -> Unit) {
    val modals = LocalModals.current
    val macros = Fg.conf.macros
    val first = remember { FocusRequester() }
    Tall(t("Macros"), t("Exemplo: \"Noite de filme\" escurece a tela, abre a Netflix e liga o adormecer."), main = first, foot = {
        Button(t("Criar macro"), Ic.plus, requester = first) { modals.type(t("Nome da macro"), hint = t("Exemplo: Noite de filme")) { n -> if (n.isNotEmpty()) { val m = Macro(UUID.randomUUID().toString().take(8), n, emptyList()); hub.store.edit { it.copy(macros = it.macros + m) }; modals.open { c2 -> MacroSteps(hub, m.id, c2) } } } }
        Button(t("Fechar"), primary = true) { close() }
    }) {
        if (macros.isEmpty()) item { Box(Modifier.fillMaxWidth().padding(top = 40.dp), Alignment.Center) { Empty(Ic.lightning, t("Nenhuma macro ainda"), t("Junte ações numa só e ponha num botão do controle, no painel ou na tela inicial.")) } }
        itemsIndexed(macros, key = { _, m -> m.id }) { _, m -> Line(m.name, m.steps.joinToString(", ") { Actions.info(hub, it).title }.ifEmpty { t("Sem passos") }, Ic.lightning, onLong = { hub.store.edit { it.copy(macros = it.macros.filterNot { x -> x.id == m.id }) } }) { modals.open { c2 -> MacroSteps(hub, m.id, c2) } } }
        if (macros.isNotEmpty()) item { Txt(t("Segure OK para apagar uma macro"), Type.small, Fg.c.muted, Modifier.padding(start = 16.dp, top = 8.dp)) }
    }
}

@Composable
private fun MacroSteps(hub: Hub, id: String, close: () -> Unit) {
    val m = Fg.conf.macros.firstOrNull { it.id == id } ?: return
    val modals = LocalModals.current
    fun save(l: List<String>) = hub.store.edit { c -> c.copy(macros = c.macros.map { if (it.id == id) it.copy(steps = l) else it }) }
    Tall(m.name, t("Setas para os lados mudam a ordem. OK tira o passo."), foot = {
        Button(t("Adicionar passo"), Ic.plus, primary = m.steps.isEmpty()) { modals.open { c2 -> ActionPicker(hub, c2, withWait = true) { a -> save((hub.store.now.macros.firstOrNull { it.id == id }?.steps ?: emptyList()) + a) } } }
        Button(t("Testar"), Ic.play) { Actions.run(hub, "macro:$id") }
        Button(t("Pronto"), primary = m.steps.isNotEmpty()) { close() }
    }) {
        itemsIndexed(m.steps) { i, s -> val a = Actions.info(hub, s); Line("${i + 1}. ${a.title}", glyph = a.glyph, onKey = { k -> when (k) { KeyEvent.KEYCODE_DPAD_LEFT -> { save(m.steps.moved(i, -1)); true }; KeyEvent.KEYCODE_DPAD_RIGHT -> { save(m.steps.moved(i, 1)); true }; else -> false } }, end = { heat -> Icon(Ic.minus, 16.dp, Fg.c.muted, heat = heat, hot = Fg.c.onAccent) }) { save(m.steps.filterIndexed { n, _ -> n != i }) } }
    }
}

/** Uma tela do teste: o que ela mostra e o que procurar nela. */
private class Check(val name: String, val seek: String, val moving: Boolean = false, val draw: androidx.compose.ui.graphics.drawscope.DrawScope.(Float) -> Unit)

private fun flat(name: String, seek: String, c: Color) = Check(name, seek) { drawRect(c) }
private val CHECKS = listOf(
    flat(k("Preto"), k("Procure pontos acesos e luz vazando pelas bordas."), Color.Black),
    flat(k("Branco"), k("Procure pontos escuros, manchas e bordas mais escuras."), Color.White),
    flat(k("Vermelho"), k("Um ponto de outra cor é um pixel com defeito."), Color.Red), flat(k("Verde"), k("Um ponto de outra cor é um pixel com defeito."), Color.Green), flat(k("Azul"), k("Um ponto de outra cor é um pixel com defeito."), Color.Blue),
    flat(k("Cinza"), k("A cor tem de ser igual na tela toda, sem faixas nem nuvens."), Color(0xFF808080)), flat(k("Cinza escuro"), k("É aqui que as manchas da luz de fundo mais aparecem."), Color(0xFF1C1C1C)),
    Check(k("Degraus de cinza"), k("Todos os degraus têm de ser diferentes dos vizinhos.")) { drawRect(Color.Black); for (n in 0..32) { val g = n / 32f; drawRect(Color(g, g, g), Offset(size.width * n / 33, 0f), Size(size.width / 33 + 1, size.height)) } },
    Check(k("Sombras"), k("Conte os quadrados. Se faltar algum, o brilho está baixo demais.")) { drawRect(Color.Black); for (n in 1..10) { val g = n * 2 / 255f; val w = size.width / 13; drawRect(Color(g, g, g), Offset(w * (n + 0.75f), size.height * 0.36f), Size(w * 0.7f, w * 0.7f)) } },
    Check(k("Luzes"), k("Conte os quadrados. Se faltar algum, o contraste está alto demais.")) { drawRect(Color.White); for (n in 1..10) { val g = 1 - n * 2 / 255f; val w = size.width / 13; drawRect(Color(g, g, g), Offset(w * (n + 0.75f), size.height * 0.36f), Size(w * 0.7f, w * 0.7f)) } },
    Check(k("Degradê"), k("A passagem tem de ser lisa, sem listras.")) { val h = size.height / 4; listOf(Color.White, Color.Red, Color.Green, Color.Blue).forEachIndexed { i, c -> drawRect(Brush.horizontalGradient(listOf(Color.Black, c)), Offset(0f, h * i), Size(size.width, h + 1)) } },
    Check(k("Barras de cor"), k("Oito cores, sem uma manchar a outra.")) { val w = size.width / 8; listOf(Color.White, Color.Yellow, Color.Cyan, Color.Green, Color.Magenta, Color.Red, Color.Blue, Color.Black).forEachIndexed { i, c -> drawRect(c, Offset(w * i, 0f), Size(w + 1, size.height)) } },
    Check(k("Grade"), k("As linhas têm de ser retas, e a moldura, aparecer inteira nas quatro bordas.")) { drawRect(Color.Black); val s = size.width / 32; for (n in 0..32) drawLine(Color.White.copy(alpha = 0.6f), Offset(n * s, 0f), Offset(n * s, size.height)); var y = 0f; while (y <= size.height) { drawLine(Color.White.copy(alpha = 0.6f), Offset(0f, y), Offset(size.width, y)); y += s }; drawRect(Color(0xFFFF4D4D), Offset(1f, 1f), Size(size.width - 2f, size.height - 2f), style = androidx.compose.ui.graphics.drawscope.Stroke(2f)); drawCircle(Color.White, size.height * 0.42f, style = androidx.compose.ui.graphics.drawscope.Stroke(2f)) },
    Check(k("Nitidez"), k("As linhas finas têm de ficar separadas. Se borrarem, procure nitidez ou modo jogo na TV.")) { drawRect(Color.White); for (i in 1..4) { val y = size.height * (0.10f + (i - 1) * 0.17f); val h = size.height * 0.13f; var x = size.width * 0.06f; while (x < size.width * 0.47f) { drawRect(Color.Black, Offset(kotlin.math.floor(x), y), Size(i.toFloat(), h)); x += i * 2 }; var v = kotlin.math.floor(y); while (v < y + h) { drawRect(Color.Black, Offset(size.width * 0.53f, v), Size(size.width * 0.41f, i.toFloat())); v += i * 2 } } },
    Check(k("Movimento"), k("As barras têm de correr lisas, sem tremer nem deixar rastro."), true) { time -> drawRect(Color(0xFF20242C)); for (i in 0..2) { val speed = size.width * (0.16f + 0.17f * i); val x = (time * speed) % (size.width + 200f) - 100f; drawRect(Color.White, Offset(x, size.height * (0.12f + 0.22f * i)), Size(size.width * 0.02f, size.height * 0.15f)); drawRect(Color(0xFFFFB13B), Offset(x + size.width * 0.03f, size.height * (0.12f + 0.22f * i)), Size(size.width * 0.05f, size.height * 0.15f)) } },
)

/** Telas de teste. As setas para os lados passam, para cima e para baixo escondem a explicação, e OK vai para a próxima. */
@Composable
fun ScreenTest(close: () -> Unit) {
    var i by remember { mutableIntStateOf(0) }
    var told by remember { mutableStateOf(true) }
    val touch = rememberTouch(); val at = remember { FocusRequester() }
    var time by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val now = CHECKS[i.coerceIn(CHECKS.indices)]
    androidx.compose.runtime.LaunchedEffect(Unit) { repeat(14) { kotlinx.coroutines.delay(30); if (runCatching { at.requestFocus() }.isSuccess) return@LaunchedEffect } }
    androidx.compose.runtime.LaunchedEffect(now) { time = 0f; var last = 0L; while (now.moving) androidx.compose.runtime.withFrameNanos { n -> if (last != 0L) time += (n - last) / 1e9f; last = n } }
    fun next(by: Int) { val n = i + by; if (n > CHECKS.lastIndex) close() else i = n.coerceAtLeast(0) }
    Box(Modifier.fillMaxSize().onPreviewKeyEvent { e ->
        val k = e.nativeKeyEvent; val by = when (k.keyCode) { KeyEvent.KEYCODE_DPAD_LEFT -> -1; KeyEvent.KEYCODE_DPAD_RIGHT -> 1; KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> 0; else -> return@onPreviewKeyEvent false }
        if (k.action == KeyEvent.ACTION_DOWN && k.repeatCount == 0) { if (by == 0) told = !told else next(by) }
        true
    }.tv(touch, 0.dp, gap = 200.dp, requester = at) { next(1) }.drawBehind { now.draw(this, time) }, Alignment.BottomCenter) {
        if (told) Column(Modifier.padding(bottom = 26.dp).background(Color.Black.copy(alpha = 0.72f), androidx.compose.foundation.shape.RoundedCornerShape(24.dp)).padding(horizontal = 24.dp, vertical = 12.dp), Arrangement.spacedBy(3.dp), Alignment.CenterHorizontally) {
            Txt("${i + 1}/${CHECKS.size}  " + t(now.name), Type.label, Color.White, lines = 1)
            Txt(t(now.seek), Type.small, Color.White.copy(alpha = 0.82f), align = TextAlign.Center)
            Txt(t("◀ ▶ passam, ▲ ▼ escondem isto, Voltar sai"), Type.small, Color.White.copy(alpha = 0.55f), align = TextAlign.Center)
        }
    }
}
