package com.fglauncher.app.ui.settings

import android.content.Intent
import android.provider.Settings
import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.fglauncher.app.BuildConfig
import com.fglauncher.app.Hub
import com.fglauncher.app.MainActivity
import com.fglauncher.app.core.ButtonRule
import com.fglauncher.app.core.Config
import com.fglauncher.app.core.Macro
import com.fglauncher.app.core.Press
import com.fglauncher.app.core.RowKind
import com.fglauncher.app.core.RowSpec
import com.fglauncher.app.core.k
import com.fglauncher.app.core.t
import com.fglauncher.app.system.Actions
import com.fglauncher.app.system.HelperService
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
import com.fglauncher.app.ui.kit.Modals
import com.fglauncher.app.ui.kit.Sheet
import com.fglauncher.app.ui.kit.Txt
import com.fglauncher.app.ui.kit.info
import com.fglauncher.app.ui.kit.keepFocus
import com.fglauncher.app.ui.kit.pick
import com.fglauncher.app.ui.kit.rememberTouch
import com.fglauncher.app.ui.kit.tv
import com.fglauncher.app.ui.kit.type
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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
                modals.pick<String>(t(r.title), buildList { add("name" to t("Mudar o nome")); if (r.kind == RowKind.GROUP) add("del" to t("Apagar o grupo")) }, null) { v ->
                    if (v == "del") put(hub.store.now.rows.filterNot { it.id == r.id }) else modals.type(t("Mudar o nome"), t(r.title)) { n -> if (n.isNotEmpty()) put(hub.store.now.rows.map { if (it.id == r.id) it.copy(title = n) else it }) }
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

// ---- Botões do controle ----

fun keyName(code: Int): String = when (code) {
    KeyEvent.KEYCODE_HOME -> t("Início"); KeyEvent.KEYCODE_BACK -> t("Voltar"); KeyEvent.KEYCODE_MENU -> "Menu"; KeyEvent.KEYCODE_DPAD_CENTER -> "OK"
    KeyEvent.KEYCODE_DPAD_UP -> t("Seta para cima"); KeyEvent.KEYCODE_DPAD_DOWN -> t("Seta para baixo"); KeyEvent.KEYCODE_DPAD_LEFT -> t("Seta para a esquerda"); KeyEvent.KEYCODE_DPAD_RIGHT -> t("Seta para a direita")
    KeyEvent.KEYCODE_VOLUME_UP -> t("Volume +"); KeyEvent.KEYCODE_VOLUME_DOWN -> t("Volume −"); KeyEvent.KEYCODE_VOLUME_MUTE -> t("Mudo"); KeyEvent.KEYCODE_CHANNEL_UP -> t("Canal +"); KeyEvent.KEYCODE_CHANNEL_DOWN -> t("Canal −")
    KeyEvent.KEYCODE_PROG_RED -> t("Vermelho"); KeyEvent.KEYCODE_PROG_GREEN -> t("Verde"); KeyEvent.KEYCODE_PROG_YELLOW -> t("Amarelo"); KeyEvent.KEYCODE_PROG_BLUE -> t("Azul")
    KeyEvent.KEYCODE_TV_INPUT -> t("Entradas"); KeyEvent.KEYCODE_SETTINGS -> t("Ajustes"); KeyEvent.KEYCODE_INFO -> t("Informação"); KeyEvent.KEYCODE_GUIDE -> t("Guia"); KeyEvent.KEYCODE_BOOKMARK -> t("Favoritos")
    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> t("Tocar ou pausar"); in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> t("Número {0}", code - KeyEvent.KEYCODE_0)
    else -> KeyEvent.keyCodeToString(code).removePrefix("KEYCODE_").lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }
}

/** Combinações prontas, para quem não quer pensar: escolhe uma e já está usando. */
private val ideas = listOf(
    Triple(k("Segurar Início abre o painel rápido"), KeyEvent.KEYCODE_HOME to Press.LONG, "panel"),
    Triple(k("Dois toques em Início voltam ao último aplicativo"), KeyEvent.KEYCODE_HOME to Press.DOUBLE, "last"),
    Triple(k("Segurar Voltar fecha o aplicativo aberto"), KeyEvent.KEYCODE_BACK to Press.LONG, "closeapp"),
    Triple(k("Segurar Mudo liga o ponteiro na tela"), KeyEvent.KEYCODE_VOLUME_MUTE to Press.LONG, "pointer"),
)

@Composable
fun ButtonsEditor(hub: Hub, close: () -> Unit) {
    val rules = Fg.conf.buttons
    val modals = LocalModals.current
    val on = hub.tv.access.collectAsState().value.helper
    fun save(l: List<ButtonRule>) = hub.store.edit { it.copy(buttons = l) }
    // Nada aqui funciona sem o assistente. Em vez de apagar o botão, que o controle então pula sem dizer por quê, a escolha
    // explica o que falta, liga e continua de onde parou.
    fun withHelper(then: () -> Unit) {
        if (BuildConfig.LEVE) modals.info(t("Edição leve"), t("A edição completa instala por cima desta e mantém tudo o que você ajustou. Ela está no site do FG Launcher."), Ic.house)
        else if (hub.tv.access.value.helper && HelperService.instance != null) then()
        else modals.open { c2 -> TurnOnHelper(hub, c2, then) }
    }
    val first = remember { FocusRequester() }
    Tall(t("Botões do controle"), if (on || rules.isEmpty()) t("Escolha uma ideia pronta ou aperte \"Novo botão\".") else t("Ligue primeiro o assistente do controle, em Controle e botões."), width = 640, main = first, foot = {
        Button(t("Novo botão"), Ic.plus, primary = true, requester = first) { withHelper { modals.open { c2 -> CaptureButton(hub, c2) } } }
        Button(t("Fechar")) { close() }
    }) {
        itemsIndexed(rules) { _, r ->
            val a = Actions.info(hub, r.action)
            Line(keyName(r.key) + ", " + t(r.press.label).lowercase(), a.title + if (r.app.isEmpty()) "" else ". " + t("Só em {0}", hub.apps.labelOf(r.app)), a.glyph, end = { heat -> Icon(Ic.dots, 17.dp, Fg.c.muted, true, heat = heat, hot = Fg.c.onAccent) }) {
                modals.pick<String>(keyName(r.key), listOf("act" to t("Trocar a ação"), "press" to t("Trocar o tipo de toque"), "app" to t("Valer só em um aplicativo"), "del" to t("Remover")), null) { v ->
                    fun swap(n: ButtonRule) = save(hub.store.now.buttons.map { if (it == r) n else it })
                    when (v) {
                        "act" -> modals.open { c2 -> ActionPicker(hub, c2) { id -> swap(r.copy(action = id)) } }
                        "press" -> modals.pick(t("Tipo de toque"), Press.entries.map { it to t(it.label) }, r.press) { swap(r.copy(press = it)) }
                        "app" -> modals.pick(t("Valer só em"), listOf("" to t("Qualquer lugar")) + hub.apps.all.value.map { it.pkg to hub.apps.labelOf(it.pkg) }, r.app) { swap(r.copy(app = it)) }
                        else -> save(hub.store.now.buttons - r)
                    }
                }
            }
        }
        val left = ideas.filter { (_, at, _) -> rules.none { it.key == at.first && it.press == at.second && it.app.isEmpty() } }
        if (left.isNotEmpty()) item { Txt(t("Ideias prontas"), Type.heading, modifier = Modifier.padding(start = 16.dp, top = 14.dp, bottom = 4.dp)) }
        itemsIndexed(left) { _, (label, at, action) -> Line(t(label), glyph = Ic.magic, end = { heat -> Icon(Ic.plus, 17.dp, Fg.c.muted, heat = heat, hot = Fg.c.onAccent) }) { withHelper { save(hub.store.now.buttons + ButtonRule(at.first, at.second, action)) } } }
    }
}

/** A chave do assistente: vira na hora quando o launcher tem licença; quando não tem, abre a tela da TV onde ela fica. */
fun switchHelper(hub: Hub, modals: Modals) {
    val a = hub.tv.access.value
    if (a.secure) hub.tv.setHelper(!a.helper)
    else if (a.restricted) modals.open { close -> RestrictedSheet(hub, close) }
    else { hub.tv.askedHelper = true; if (!hub.tv.open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))) hub.tv.openSettings() }
}

/** Falta o assistente: diz por quê, liga, espera ele acordar e só então segue com [next]. */
@Composable
private fun TurnOnHelper(hub: Hub, close: () -> Unit, next: () -> Unit) {
    val modals = LocalModals.current
    val access by hub.tv.access.collectAsState()
    // O passo a passo das permissões pode abrir por cima desta janela. Enquanto ele estiver lá, ela espera.
    val depth = remember { modals.stack.size }
    val front = modals.stack.size == depth
    var asleep by remember { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { hub.tv.refresh() }
    LaunchedEffect(Unit) {
        var before = hub.tv.access.value.helper
        while (true) {
            delay(600); hub.tv.refresh()
            val now = hub.tv.access.value.helper
            // Ligou nas telas da TV: o launcher volta sozinho para a frente.
            if (now && !before && !MainActivity.visible) { delay(900); runCatching { Actions.home(hub.app, reset = false) } }
            before = now
        }
    }
    LaunchedEffect(access.helper, front) {
        asleep = false
        if (!access.helper || !front) return@LaunchedEffect
        while (!MainActivity.visible) delay(150)
        repeat(40) { if (HelperService.instance != null) { close(); next(); return@LaunchedEffect }; delay(150) }
        asleep = true
    }
    Sheet(t("Falta ligar o assistente do controle"), if (asleep) t("A chave está ligada, mas a TV ainda não iniciou o assistente. Desligue e ligue a chave de novo ou reinicie a TV.") else t("É ele que percebe qual botão você aperta. Assim que ligar, você continua daqui."), glyph = Ic.house) {
        Row(Modifier.keepFocus(), Arrangement.spacedBy(10.dp)) {
            Button(if (asleep) t("Tentar de novo") else t("Ligar agora"), Ic.check, primary = true) { if (asleep && access.secure) { hub.tv.setHelper(false); hub.scope.launch { delay(500); hub.tv.setHelper(true) } } else if (asleep) { if (!hub.tv.open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))) hub.tv.openSettings() } else if (!access.helper) switchHelper(hub, modals) }
            Button(t("Agora não")) { close() }
        }
    }
}

@Composable
private fun CaptureButton(hub: Hub, close: () -> Unit) {
    val modals = LocalModals.current
    DisposableEffect(Unit) {
        val h = HelperService.instance
        h?.capture = { code ->
            close()
            modals.pick(keyName(code), Press.entries.map { it to t(it.label) }, Press.LONG, text = t("Que toque deve acionar?")) { p ->
                modals.open { c2 -> ActionPicker(hub, c2) { id -> hub.store.edit { c -> c.copy(buttons = c.buttons.filterNot { it.key == code && it.press == p && it.app.isEmpty() } + ButtonRule(code, p, id)) }; hub.toast(t("Pronto. Experimente o botão.")) } }
            }
        }
        onDispose { h?.capture = null }
    }
    Sheet(t("Aperte o botão do controle"), t("Qualquer um: um colorido, o da Netflix, um que você nunca usa. Alguns botões são reservados pela TV e não chegam aos aplicativos."), glyph = Ic.keyboard) { Button(t("Cancelar")) { close() } }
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

/** Telas de teste: OK passa para a próxima. */
@Composable
fun ScreenTest(close: () -> Unit) {
    var i by remember { mutableIntStateOf(0) }
    val touch = rememberTouch()
    val flat = listOf(Color.Black, Color.White, Color.Red, Color.Green, Color.Blue, Color(0xFF808080), Color(0xFF0A0A0A))
    Box(Modifier.fillMaxSize().tv(touch, 0.dp, gap = 200.dp) { if (i < flat.size + 2) i++ else close() }.drawBehind {
        when {
            i < flat.size -> drawRect(flat[i])
            i == flat.size -> { drawRect(Color.Black); for (n in 0..32) { val g = n / 32f; drawRect(Color(g, g, g), Offset(size.width * n / 33, 0f), Size(size.width / 33 + 1, size.height)) } }
            i == flat.size + 1 -> drawRect(Brush.horizontalGradient(listOf(Color.Black, Color.White)))
            else -> { drawRect(Color.Black); val s = size.width / 32; for (n in 0..32) drawLine(Color.White, Offset(n * s, 0f), Offset(n * s, size.height)); var y = 0f; while (y <= size.height) { drawLine(Color.White, Offset(0f, y), Offset(size.width, y)); y += s } }
        }
    }, Alignment.BottomCenter) { if (i == 0) Txt(t("Procure pontos acesos, manchas ou vazamento de luz. OK passa para a próxima tela, Voltar sai."), Type.label, Color(0xFF9A9A9A), Modifier.padding(bottom = 30.dp), align = TextAlign.Center) }
}
