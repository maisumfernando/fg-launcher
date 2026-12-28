package com.fglauncher.app.ui.settings

import android.content.Intent
import android.provider.Settings
import android.view.KeyEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.fglauncher.app.BuildConfig
import com.fglauncher.app.Hub
import com.fglauncher.app.MainActivity
import com.fglauncher.app.core.Config
import com.fglauncher.app.core.Five
import com.fglauncher.app.core.Keymap
import com.fglauncher.app.core.Press
import com.fglauncher.app.core.RemoteButton
import com.fglauncher.app.core.Side
import com.fglauncher.app.core.Swap
import com.fglauncher.app.core.Taps
import com.fglauncher.app.core.k
import com.fglauncher.app.core.t
import com.fglauncher.app.system.Actions
import com.fglauncher.app.system.HelperService
import com.fglauncher.app.system.Keys
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.ActionIcon
import com.fglauncher.app.ui.ActionPicker
import com.fglauncher.app.ui.FiveEditor
import com.fglauncher.app.ui.kit.Busy
import com.fglauncher.app.ui.kit.Button
import com.fglauncher.app.ui.kit.Chip
import com.fglauncher.app.ui.kit.Glass
import com.fglauncher.app.ui.kit.enterOn
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Icon
import com.fglauncher.app.ui.kit.Line
import com.fglauncher.app.ui.kit.LocalModals
import com.fglauncher.app.ui.kit.LocalNest
import com.fglauncher.app.ui.kit.Modals
import com.fglauncher.app.ui.kit.Mola
import com.fglauncher.app.ui.kit.Nest
import com.fglauncher.app.ui.kit.Sheet
import com.fglauncher.app.ui.kit.Txt
import com.fglauncher.app.ui.kit.confirm
import com.fglauncher.app.ui.kit.info
import com.fglauncher.app.ui.kit.keepFocus
import com.fglauncher.app.ui.kit.lane
import com.fglauncher.app.ui.kit.pick
import com.fglauncher.app.ui.kit.type
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.UUID

/** A chave do assistente: vira na hora quando o launcher tem licença; quando não tem, abre a tela da TV onde ela fica. */
fun switchHelper(hub: Hub, modals: Modals, explain: Boolean = true) {
    val a = hub.tv.access.value
    if (a.secure && a.helper) hub.tv.setHelper(false)
    else if (a.secure) hub.scope.launch { if (!hub.tv.tryHelper() && explain && hub.tv.access.value.held) modals.open { close -> HelperHeld(hub, close) } }
    else if (a.restricted) modals.open { close -> RestrictedSheet(hub, close) }
    else { hub.tv.askedHelper = true; if (!hub.tv.open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))) hub.tv.openSettings() }
}

/**
 * Nada aqui funciona sem o assistente. Com ele ligado, segue direto; sem ele, a janela explica o que falta, liga e continua de
 * onde a pessoa parou.
 */
private fun withHelper(hub: Hub, m: Modals, next: () -> Unit) {
    if (BuildConfig.LEVE) m.info(t("Edição leve"), t("A edição completa instala por cima desta e mantém tudo o que você ajustou. Ela está no site do FG Launcher."), Ic.house)
    else if (hub.tv.access.value.helper && HelperService.instance != null) next()
    else m.open { close -> TurnOnHelper(hub, close, next) }
}

/** O ponteiro do controle depende do assistente: liga e, em seguida, já mostra o ponteiro. */
@Composable
internal fun needPointer(hub: Hub, close: () -> Unit) = TurnOnHelper(hub, close, { Actions.run(hub, "pointer") }, t("É ele que transforma as setas do controle num ponteiro, em qualquer aplicativo. Assim que ligar, o ponteiro aparece."))

/** A ampliação da tela também depende dele, porque é ele que pode pedir isso ao Android. */
@Composable
internal fun needZoom(hub: Hub, close: () -> Unit) = TurnOnHelper(hub, close, { Actions.run(hub, "zoom") }, t("É ele que amplia a tela e move a imagem com as setas, em qualquer aplicativo. Assim que ligar, a tela já aparece ampliada."))

/** A TV encerrou ou desligou o assistente que a pessoa tinha ligado. Quem responde que não quer não é perguntado de novo. */
@Composable
fun HelperStopped(hub: Hub, close: () -> Unit) = TurnOnHelper(hub, close, {}, t("Ele estava ligado e parou. Sem ele, o botão Início abre a tela original da TV, e não o launcher."), lost = true) { hub.tv.hinted(enough = true); hub.store.edit { it.copy(helperOn = false) } }

/** Quem nunca ligou o assistente acabou de voltar pelo ícone do launcher. */
@Composable
fun HomeHint(hub: Hub, close: () -> Unit) {
    LaunchedEffect(Unit) { hub.tv.hinted() }
    TurnOnHelper(hub, close, {}, t("Você voltou pelo ícone do launcher. Com o assistente do controle ligado, o botão Início traz você para cá de qualquer lugar."))
}

/** A TV fecha o launcher à força, e o botão Início se perde até ele ser aberto de novo: ver [com.fglauncher.app.core.Shut]. */
@Composable
fun ShutByTv(hub: Hub, times: Int, close: () -> Unit) {
    LaunchedEffect(Unit) { hub.tv.shutTold() }
    Sheet(t("Esta TV está fechando o launcher"), t("Foram {0} vezes nos últimos dias. Depois disso, o botão Início abre a tela original da TV até você voltar para cá.", times), width = 620.dp, glyph = Ic.house) {
        Txt(if (android.os.Build.MANUFACTURER.equals("TCL", true)) t("Na TCL, abra também o Guarda de Segurança (Safety Guard, em inglês), entre nas permissões, procure a inicialização automática e libere o FG Launcher.")
            else t("Procure nos ajustes da TV, ou no aplicativo de limpeza dela, a memória, a energia e a inicialização automática, e deixe o FG Launcher de fora da limpeza."), Type.small, Fg.c.muted, Modifier.padding(bottom = 12.dp))
        Row(Modifier.keepFocus(), Arrangement.spacedBy(10.dp)) {
            Button(t("Entendi"), Ic.check, primary = true) { close() }
            Button(t("Não avisar de novo")) { hub.tv.shutTold(enough = true); close() }
        }
    }
}

/** Falta o assistente: diz por quê, liga, espera ele acordar e só então segue com [next]. */
@Composable
private fun TurnOnHelper(hub: Hub, close: () -> Unit, next: () -> Unit, why: String = t("É ele que percebe qual botão você aperta. Assim que ligar, você continua daqui."), lost: Boolean = false, no: () -> Unit = {}) {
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
            // Ligou, e a TV desligou logo em seguida.
            if (before && !now) hub.store.edit { it.copy(helperLost = it.helperLost + 1) }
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
    // Uma vez guardado, a explicação fica até o fim: a janela não troca de assunto enquanto ele volta.
    var held by remember { mutableStateOf(false) }
    if (access.held) SideEffect { held = true }
    if (held || access.held) return HelperHeld(hub, close, no)
    // A TV o desliga toda vez: ligar de novo não adianta. O que resolve é a licença para o launcher religá-lo sozinho.
    if (Fg.conf.helperLost >= 2 && !access.secure && !access.helper) return Sheet(t("A TV desligou o assistente de novo"), t("Algumas TVs desligam sozinhas o que foi instalado por arquivo. Libere tudo uma vez só, e o launcher passa a religar o assistente sem você."), width = 620.dp, glyph = Ic.house) {
        if (android.os.Build.MANUFACTURER.equals("TCL", true)) Txt(t("Na TCL, abra também o Guarda de Segurança (Safety Guard, em inglês), entre nas permissões, procure a inicialização automática e libere o FG Launcher."), Type.small, Fg.c.muted, Modifier.padding(bottom = 12.dp))
        Row(Modifier.keepFocus(), Arrangement.spacedBy(10.dp)) {
            Button(t("Liberar tudo de uma vez"), Ic.lightning, primary = true) { modals.open { done -> com.fglauncher.app.ui.UnlockSheet(hub, done) } }
            Button(t("Ligar agora")) { switchHelper(hub, modals) }
            Button(t("Agora não")) { no(); close() }
        }
    }
    Sheet(t("Falta ligar o assistente do controle"), if (asleep) t("A chave está ligada, mas a TV ainda não iniciou o assistente. Desligue e ligue a chave de novo ou reinicie a TV.") else why, width = if (lost) 620.dp else 460.dp, glyph = Ic.house) {
        if (lost && android.os.Build.MANUFACTURER.equals("TCL", true)) Txt(t("Na TCL, abra também o Guarda de Segurança (Safety Guard, em inglês), entre nas permissões, procure a inicialização automática e libere o FG Launcher."), Type.small, Fg.c.muted, Modifier.padding(bottom = 12.dp))
        Row(Modifier.keepFocus(), Arrangement.spacedBy(10.dp)) {
            Button(if (asleep) t("Tentar de novo") else t("Ligar agora"), Ic.check, primary = true) { if (asleep && access.secure) { hub.tv.setHelper(false); hub.scope.launch { delay(500); hub.tv.setHelper(true) } } else if (asleep) { if (!hub.tv.open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))) hub.tv.openSettings() } else if (!access.helper) switchHelper(hub, modals, explain = false) }
            Button(t("Agora não")) { no(); close() }
        }
    }
}

/**
 * A TV guardou o assistente outra vez, e o launcher não consegue ligá-lo sozinho. Um botão só resolve: abre a depuração por alguns
 * segundos, religa e fecha. Quando nem assim dá certo, resta o passo a passo.
 */
@Composable
private fun HelperHeld(hub: Hub, close: () -> Unit, no: () -> Unit = {}) {
    val modals = LocalModals.current
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    // O pedido da depuração cobre o launcher. Se ele sai da tela sem um sim, a espera acaba ali.
    val covered = remember { booleanArrayOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { covered[0] = busy }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { if (covered[0]) { covered[0] = false; hub.scope.launch { delay(2_500); hub.tv.giveUp() } } }
    Sheet(t("O Android desligou o assistente"), t(when {
        busy -> k("Religando… Se a TV perguntar pela depuração, escolha Permitir.")
        failed -> k("Não deu certo desta vez. O passo a passo resolve: eu mostro cada tela.")
        else -> k("É uma proteção da TV, que volta a valer quando a versão nova é instalada por um arquivo. Para religar, o launcher abre a depuração da TV por alguns segundos e a fecha em seguida. Os seus ajustes estão todos aqui.")
    }), width = 620.dp, glyph = Ic.shield) {
        Row(Modifier.keepFocus(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Button(if (failed) t("Liberar tudo de uma vez") else t("Religar o assistente"), if (failed) Ic.lightning else Ic.check, primary = true) {
                if (busy) Unit else if (failed) modals.open { done -> com.fglauncher.app.ui.UnlockSheet(hub, { done(); if (hub.tv.access.value.helper) close() }) }
                else { busy = true; hub.scope.launch { val ok = hub.tv.reclaim(); busy = false; if (ok) { hub.toast(t("Assistente ligado. A depuração já está fechada.")); close() } else failed = true } }
            }
            Button(t("Agora não")) { if (!busy) { no(); close() } }
            if (busy) Busy(24.dp)
        }
    }
}

/** Combinações prontas, para quem não quer pensar: escolhe uma e já está usando. */
private class Idea(val label: String, val key: Int, val press: Press, val action: String)
private val ideas = listOf(
    Idea(k("Segurar Mudo abre um painel com os seus aplicativos"), KeyEvent.KEYCODE_VOLUME_MUTE, Press.LONG, "five"),
    Idea(k("Dois toques em Início voltam ao último aplicativo"), KeyEvent.KEYCODE_HOME, Press.DOUBLE, "last"),
    Idea(k("Três toques em Início abrem a barra de aplicativos"), KeyEvent.KEYCODE_HOME, Press.TRIPLE, "strip"),
    Idea(k("Segurar Voltar fecha o aplicativo aberto"), KeyEvent.KEYCODE_BACK, Press.LONG, "closeapp"),
    Idea(k("Dois toques em Mudo capturam a tela"), KeyEvent.KEYCODE_VOLUME_MUTE, Press.DOUBLE, "screenshot"),
    Idea(k("Três toques em Mudo ligam o ponteiro na tela"), KeyEvent.KEYCODE_VOLUME_MUTE, Press.TRIPLE, "pointer"),
)

fun summary(hub: Hub, f: Five): String = listOf(f.up, f.right, f.down, f.left, f.center).filter { it.isNotEmpty() }.joinToString(", ") { Actions.info(hub, it).title }

/** Um painel novo, já com alguma coisa dentro: é mais fácil trocar do que começar do nada. */
fun newFive(hub: Hub, m: Modals, onDone: (String) -> Unit) = m.pick<String>(t("Com o que começar?"), listOf("apps" to t("Meus aplicativos"), "media" to t("Som e reprodução"), "empty" to t("Em branco")), null, mapOf("apps" to t("Os cinco primeiros favoritos"), "media" to t("Volume, avançar, retroceder e pausar"))) { v -> onDone(makeFive(hub, v)) }

private fun makeFive(hub: Hub, model: String): String {
    val id = UUID.randomUUID().toString().take(8)
    val c = hub.store.now
    val f = when (model) {
        "apps" -> {
            val own = c.favorites.filter { !it.startsWith(Config.CAM) || c.cameraOf(it) != null }.map { if (it.startsWith(Config.CAM) || it.startsWith(Config.TOOL)) it else "app:$it" } + List(5) { "" }
            Five(id, t("Meus aplicativos"), own[0].ifEmpty { "search" }, own[1].ifEmpty { "last" }, own[2].ifEmpty { "screenshot" }, own[3].ifEmpty { "panel" }, own[4].ifEmpty { "strip" })
        }
        "media" -> Five(id, t("Som e reprodução"), "volup", "ff", "voldown", "rew", "play", stay = true)
        else -> Five(id, t("Painel {0}", c.fives.size + 1))
    }
    hub.store.edit { it.copy(fives = it.fives + f) }
    return id
}

private fun idOf(b: RemoteButton) = "b:${b.key}/${b.scan}"

/**
 * Os botões do controle. À esquerda, cada botão e cada painel; à direita, tudo o que o escolhido faz, com os quatro toques à
 * vista. Escolher uma função é apertar OK na linha dela.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun ButtonsWindow(hub: Hub, close: () -> Unit, start: String = "") {
    val conf = Fg.conf
    val modals = LocalModals.current
    val on = hub.tv.access.collectAsState().value.helper
    // A chave pode já estar ligada, e o assistente ainda acordando.
    val awake by produceState(HelperService.instance != null, on) { while (on && HelperService.instance == null) delay(200); value = on }
    val buttons = remember(conf.buttons, conf.remotes) { Keymap.all(conf) }
    var at by remember { mutableStateOf(start.ifEmpty { buttons.firstOrNull()?.let(::idOf) ?: "new" }) }
    /** Depois de criar algo, o foco vai para a lista e segue para a página. */
    var go by remember { mutableStateOf<String?>(null) }
    /** Depois de apagar algo, o foco volta para este item da lista. */
    var land by remember { mutableStateOf<String?>(null) }
    val inside = remember { FocusRequester() }
    val outer = LocalNest.current
    // A janela lembra o último item: quando outra, por cima dela, fecha, volta-se a ele.
    val whole = remember(outer) { Nest(outer) }
    val aiming = remember { booleanArrayOf(false) }
    /** Leva o foco a um lugar certo, sem passar pelo item lembrado. */
    fun aim(to: FocusRequester): Boolean { aiming[0] = true; return runCatching { to.requestFocus() }.getOrDefault(false).also { aiming[0] = false } }
    val state = rememberLazyListState()

    /** O lugar de cada item da lista. A seta volta sempre para o que está aberto ao lado. */
    val spots = remember { HashMap<String, FocusRequester>() }
    fun spot(id: String) = spots.getOrPut(id) { FocusRequester() }

    /** De fora para dentro: o último item, ou o que se pediu para abrir. Enquanto ele não estiver montado, ninguém fica com o foco. */
    val tries = remember { intArrayOf(0) }
    fun enter(): Boolean { if (aiming[0]) return true; aiming[0] = true; val back = whole.go(); aiming[0] = false; return back || aim(spot(at)) || tries[0]++ > 12 }

    /** Rola a lista até este item, se ele estiver fora da vista: sem isso, a seta não teria como voltar a ele. */
    suspend fun reveal(to: String) {
        if (state.layoutInfo.visibleItemsInfo.any { it.key == to }) return
        val c = hub.store.now
        val order = listOf("titulo") + (if (on) emptyList() else listOf("ligar")) + "new" + Keymap.all(c).map(::idOf) + c.swaps.map { "s:" + it.app } + "paineis" + c.fives.map { "f:" + it.id } + listOf("five", "mais", "ideas", "test", "plain")
        val i = order.indexOf(to); if (i >= 0) state.scrollToItem((i - 2).coerceAtLeast(0))
    }
    /** Tenta até o lugar existir: ele pode ainda estar sendo montado. */
    suspend fun reach(to: () -> FocusRequester) { for (i in 0 until 30) { delay(24); if (aim(to())) return } }

    /** Espera as janelas de cima fecharem e devolverem o foco: quem anda antes disso é puxado de volta. */
    val depth = remember { modals.stack.size }
    suspend fun alone(to: String) { at = to; for (i in 0 until 60) { delay(24); if (modals.stack.size <= depth) break }; delay(48); at = to; delay(24) }

    LaunchedEffect(Unit) { val to = at; alone(to); reveal(to); reach { spot(to) } }
    LaunchedEffect(go) { go?.let { to -> alone(to); reach { inside }; reveal(to); go = null } }
    LaunchedEffect(land) { land?.let { to -> alone(to); reveal(to); reach { spot(to) }; land = null } }
    fun add() = withHelper(hub, modals) { capture(hub, modals, onDone = { go = it }) }
    fun panel() = withHelper(hub, modals) { newFive(hub, modals) { go = "f:$it" } }

    Glass(Modifier.width(892.dp).height(494.dp), corner = 30.dp) {
        Row(Modifier.fillMaxSize().focusProperties { onEnter = { if (!enter()) cancelFocusChange() } }.focusGroup()) {
            CompositionLocalProvider(LocalNest provides whole) {
                LazyColumn(
                    Modifier.width(284.dp).fillMaxHeight()
                        .focusProperties { onEnter = { if (requestedFocusDirection != FocusDirection.Enter) runCatching { spot(at).requestFocus() } }; onExit = { if (requestedFocusDirection == FocusDirection.Up || requestedFocusDirection == FocusDirection.Down) cancelFocusChange() } }.focusGroup(),
                    state, contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 20.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    item(key = "titulo") { Txt(t("Botões do controle"), Type.title, modifier = Modifier.padding(start = 16.dp, end = 8.dp, bottom = 8.dp), lines = 2) }
                    if (!on) item(key = "ligar") { Line(t("Assistente do controle"), t("Sem ele, a TV não deixa ouvir os botões"), Ic.warning, tone = Fg.c.second, requester = spot("ligar"), onFocus = { at = "ligar" }) { withHelper(hub, modals) { go = "new" } } }
                    item(key = "new") { Line(t("Novo botão"), glyph = Ic.plus, requester = spot("new"), onFocus = { at = "new" }) { add() } }
                    items(buttons, key = { idOf(it) }) { b ->
                        val id = idOf(b)
                        val does = conf.buttons.filter { it.key == b.key && it.scan == b.scan && it.action != Keymap.FACTORY }.sortedBy { it.press }.joinToString(", ") { Actions.info(hub, it.action).title }
                        Line(Keys.nameOf(hub, b), if (b.paused) t("Pausado") else does.ifEmpty { t("Como veio de fábrica") }, if (b.paused) Ic.pause else Ic.keyboard, requester = spot(id), onFocus = { at = id }) { go = id }
                    }
                    items(conf.swaps, key = { "s:" + it.app }) { s -> val id = "s:" + s.app; Line(t("Botão do {0}", hub.apps.labelOf(s.app)), Actions.info(hub, s.action).title, Ic.swap, requester = spot(id), onFocus = { at = id }) { go = id } }
                    item(key = "paineis") { Txt(t("Painéis de cinco funções"), Type.heading, modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp), lines = 1) }
                    items(conf.fives, key = { "f:" + it.id }) { f -> val id = "f:" + f.id; Line(f.name.ifEmpty { t("Painel de cinco funções") }, summary(hub, f).ifEmpty { t("Vazio") }, Ic.move, requester = spot(id), onFocus = { at = id }) { go = id } }
                    item(key = "five") { Line(t("Novo painel"), glyph = Ic.plus, requester = spot("five"), onFocus = { at = "five" }) { panel() } }
                    item(key = "mais") { Txt(t("Mais"), Type.heading, modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp)) }
                    item(key = "ideas") { Line(t("Ideias prontas"), glyph = Ic.magic, requester = spot("ideas"), onFocus = { at = "ideas" }) { go = "ideas" } }
                    item(key = "test") { Line(t("Testar o controle"), glyph = Ic.cursorClick, requester = spot("test"), onFocus = { at = "test" }) { at = "test" } }
                    item(key = "plain") { Line(t("Aplicativos sem mudança"), if (conf.plainApps.isEmpty()) null else conf.plainApps.joinToString(", ") { hub.apps.labelOf(it) }, Ic.prohibit, requester = spot("plain"), onFocus = { at = "plain" }) { go = "plain" } }
                }
            }
            Box(Modifier.width(1.dp).fillMaxHeight().padding(vertical = 26.dp).background(Fg.c.line))
            CompositionLocalProvider(LocalNest provides whole) {
                Box(Modifier.weight(1f).fillMaxHeight().focusProperties { onEnter = { if (requestedFocusDirection != FocusDirection.Enter) runCatching { inside.requestFocus() } }; onExit = { if (requestedFocusDirection == FocusDirection.Up || requestedFocusDirection == FocusDirection.Down) cancelFocusChange() } }.focusGroup()) {
                    key(at) {
                        when (at.substringBefore(':')) {
                            "b" -> buttons.firstOrNull { idOf(it) == at }?.let { ButtonPage(hub, it, inside) { go = null; land = "new" } }
                            "s" -> conf.swaps.firstOrNull { "s:" + it.app == at }?.let { SwapPage(hub, it, inside) { land = "new" } }
                            "f" -> conf.fives.firstOrNull { "f:" + it.id == at }?.let { FivePage(hub, it, inside, onButton = { go = it }) { land = "five" } }
                            "ideas" -> IdeasPage(hub, inside)
                            "plain" -> PlainPage(hub, inside)
                            "test" -> if (!awake) Words(t("Testar o controle"), listOf(t("Falta ligar o assistente do controle"))) { Button(t("Ligar o assistente do controle"), Ic.house, primary = true, requester = inside) { withHelper(hub, modals) { } } }
                            else TestPage(hub, inside) { pkg -> offerSwap(hub, modals, pkg) { go = it } }
                            "five" -> Words(t("Cinco funções num botão só"), listOf(t("O painel aparece por cima de qualquer aplicativo, com uma função em cada seta e outra no OK."), t("Você abre com o botão que escolher e aperta a direção: dois apertos, e pronto."), t("Serve para aplicativos, volume, captura de tela, câmeras e tudo o mais que o launcher faz."))) { Button(t("Criar um painel"), Ic.plus, primary = true, requester = inside) { panel() } }
                            else -> Words(t("Dê uma função a qualquer botão"), listOf(t("1. Aperte OK aqui embaixo."), t("2. Aperte o botão que você quer mudar, como o do Globoplay ou o da Netflix."), t("3. Escolha o que ele abre com um toque, dois, três e segurando. Pode ser um aplicativo, a captura de tela, um painel ou outra coisa."))) { Button(t("Novo botão"), Ic.plus, primary = true, requester = inside) { add() } }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Words(title: String, lines: List<String>, foot: @Composable () -> Unit) = Column(Modifier.fillMaxSize().padding(horizontal = 40.dp), Arrangement.spacedBy(12.dp, Alignment.CenterVertically)) {
    Txt(title, Type.title)
    lines.forEach { Txt(it, Type.text, Fg.c.muted) }
    Row(Modifier.padding(top = 10.dp)) { foot() }
}

@Composable
private fun Page(title: String, note: String?, warn: Boolean = false, content: LazyListScope.() -> Unit) = LazyColumn(Modifier.fillMaxSize().keepFocus(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 22.dp, bottom = 26.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
    item(key = "titulo") {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp), Arrangement.spacedBy(4.dp)) {
            Txt(title, Type.title, lines = 1)
            if (note != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { if (warn) Icon(Ic.warning, 18.dp, Fg.c.second, true); Txt(note, Type.text, Fg.c.muted) }
        }
    }
    content()
}

/** O desenho de cada tipo de toque: um, dois ou três pontos, ou uma barra comprida para o botão segurado. */
@Composable
private fun Dots(press: Press, heat: Mola) {
    val c = Fg.c
    Canvas(Modifier.size(48.dp, 22.dp)) {
        val ink = lerp(c.accent, c.onAccent, heat.value.coerceIn(0f, 1f)); val r = 4.6f.dp.toPx(); val y = size.height / 2
        if (press == Press.LONG) drawRoundRect(ink, Offset(4.dp.toPx(), y - r), Size(size.width - 8.dp.toPx(), 2 * r), CornerRadius(r))
        else { val n = press.ordinal + 1; val gap = 14.dp.toPx(); for (i in 0 until n) drawCircle(ink, r, Offset(size.width / 2 + (i - (n - 1) / 2f) * gap, y)) }
    }
}

// ---- Um botão ----

@Composable
private fun ButtonPage(hub: Hub, b: RemoteButton, inside: FocusRequester, onGone: () -> Unit) {
    val conf = Fg.conf
    val modals = LocalModals.current
    val name = Keys.nameOf(hub, b)
    /** Vazio é "em qualquer lugar"; senão, o aplicativo em que o botão muda de função. */
    var place by remember { mutableStateOf("") }
    val spots = remember { com.fglauncher.app.ui.kit.Spots() }
    val places = (Keymap.places(conf, b) + place).filter { it.isNotEmpty() }.distinct()
    val some = conf.buttons.any { it.key == b.key && it.scan == b.scan && it.app.isEmpty() && it.action != Keymap.FACTORY }
    val lost = some && Keymap.rule(conf, b, Press.SHORT) == null && !Keys.returns(hub, b)
    val on = hub.tv.access.collectAsState().value.helper
    val note = when {
        !on -> t("O assistente do controle está desligado. Enquanto isso, o botão faz só o que veio de fábrica.")
        b.paused -> t("Pausado. Ele faz o que fazia de fábrica.")
        lost -> t("Nesta TV, este botão não consegue voltar a fazer o que fazia. Escolha também o que um toque faz.")
        b.opens.isNotEmpty() -> t("A TV também abre o {0} com este botão. O launcher fecha e põe no lugar o que você escolher.", hub.apps.labelOf(b.opens))
        place.isNotEmpty() -> t("Só com {0} aberto. O resto continua como em qualquer lugar.", hub.apps.labelOf(place))
        else -> t("OK escolhe o que acontece em cada toque.")
    }
    Page(name, note, warn = lost || !on) {
        item(key = "onde") {
            LazyRow(Modifier.padding(bottom = 8.dp).enterOn { spots[place] }, contentPadding = PaddingValues(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { Chip(t("Em qualquer lugar"), place == "", requester = spots[""], onFocus = { place = "" }) { place = "" } }
                items(places, key = { it }) { p -> Chip(hub.apps.labelOf(p), place == p, requester = spots[p], onFocus = { place = p }) { place = p } }
                item { Chip(t("Só num aplicativo"), false, Ic.plus) { modals.pick<String>(t("Em que aplicativo o botão muda?"), hub.apps.all.value.map { it.pkg to hub.apps.labelOf(it.pkg) }, null) { place = it } } }
            }
        }
        itemsIndexed(Press.entries, key = { _, p -> p.name }) { i, p ->
            val own = Keymap.rule(conf, b, p, place)
            val general = if (place.isEmpty()) null else Keymap.rule(conf, b, p)
            val shown = own ?: general
            val clear = if (place.isEmpty()) t("Deixar como veio de fábrica") else t("Fazer o mesmo que em qualquer lugar")
            fun put(action: String?) = hub.store.edit { c -> Keymap.put(c, b, p, place, action) }
            Line(
                t(p.label), requester = if (i == 0) inside else null, lead = { Dots(p, it) },
                onLong = if (own != null) ({ put(null) }) else null,
                end = { heat ->
                    val c = Fg.c
                    if (shown == null) Txt(if (p == Press.SHORT || !some) t("O que já fazia") else t("Nada"), Type.label, c.muted, lines = 1, heat = heat, hot = c.onAccent)
                    else {
                        Txt(Actions.info(hub, shown).title, Type.label, if (own != null) c.accent else c.muted, Modifier.widthIn(max = 250.dp), lines = 1, align = TextAlign.End, heat = heat, hot = c.onAccent)
                        ActionIcon(hub, shown, 28.dp, if (own != null) c.accent else c.muted, heat, c.onAccent)
                    }
                },
            ) {
                modals.open { close ->
                    ActionPicker(hub, close, title = "$name, ${t(p.label).lowercase()}", start = "apps", none = if (own != null) clear else if (place.isNotEmpty() && general != null) t("Aqui, fazer o que veio de fábrica") else null,
                        onNone = { put(if (own != null) null else Keymap.FACTORY) }) { id -> put(id) }
                }
            }
        }
        item(key = "nome") { Line(t("Mudar o nome"), glyph = Ic.pencil, modifier = Modifier.padding(top = 10.dp)) { modals.type(t("Nome do botão"), name) { v -> hub.store.edit { c -> Keymap.keep(c, b.copy(name = v)) } } } }
        item(key = "pausa") { Line(t("Pausar este botão"), t("Volta a ser como veio de fábrica, sem perder o que você escolheu"), Ic.pause, on = b.paused) { hub.store.edit { c -> Keymap.keep(c, b.copy(paused = !b.paused)) } } }
        item(key = "fim") { Line(t("Remover este botão"), glyph = Ic.trash) { modals.confirm(t("Remover {0}?", name), t("O botão volta a fazer o que fazia de fábrica."), t("Remover")) { hub.store.edit { c -> Keymap.drop(c, b) }; onGone() } } }
    }
}

// ---- Um botão que a TV não entrega ----

@Composable
private fun SwapPage(hub: Hub, s: Swap, inside: FocusRequester, onGone: () -> Unit) {
    val modals = LocalModals.current
    val app = hub.apps.labelOf(s.app)
    Page(t("Botão do {0}", app), t("A TV abre o {0} sem avisar o launcher. Quando ele aparece por causa do botão, o launcher põe outra coisa no lugar. Por isso este botão tem uma função só, que pode ser um painel de cinco. Pela tela inicial, o {0} abre normalmente.", app)) {
        item(key = "acao") {
            Line(t("Abrir no lugar"), requester = inside, lead = { Icon(Ic.swap, 21.dp, Fg.c.accent, heat = it, hot = Fg.c.onAccent) }, end = { heat ->
                Txt(Actions.info(hub, s.action).title, Type.label, Fg.c.accent, Modifier.widthIn(max = 250.dp), lines = 1, align = TextAlign.End, heat = heat, hot = Fg.c.onAccent); ActionIcon(hub, s.action, 28.dp, Fg.c.accent, heat, Fg.c.onAccent)
            }) { modals.open { close -> ActionPicker(hub, close, title = t("No lugar do {0}", app), start = "apps") { id -> hub.store.edit { c -> c.copy(swaps = c.swaps.map { if (it.app == s.app) it.copy(action = id) else it }) } } } }
        }
        item(key = "fim") { Line(t("Deixar a TV abrir o {0}", app), glyph = Ic.trash) { hub.store.edit { c -> c.copy(swaps = c.swaps.filterNot { it.app == s.app }) }; onGone() } }
    }
}

/** Explica o caso e pergunta o que entra no lugar. */
private fun offerSwap(hub: Hub, m: Modals, pkg: String, onDone: (String) -> Unit) = m.open { close ->
    val app = hub.apps.labelOf(pkg)
    Sheet(t("A TV abre o {0} direto", app), t("Ela não avisa o launcher quando você aperta este botão, então não dá para separar um toque de dois. Mas dá para trocar o que ele abre: na hora em que o {0} aparecer, entra o que você escolher.", app), width = 520.dp, glyph = Ic.swap) {
        Txt(t("Quer várias funções nele? Escolha um painel de cinco."), Type.text, Fg.c.muted, Modifier.padding(bottom = 10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(t("Escolher o que abre"), Ic.swap, primary = true) { close(); m.open { c2 -> ActionPicker(hub, c2, title = t("No lugar do {0}", app), start = "apps") { id -> hub.store.edit { c -> c.copy(swaps = c.swaps.filterNot { it.app == pkg } + Swap(pkg, id)) }; hub.toast(t("Pronto. Experimente o botão.")); onDone("s:$pkg") } } }
            Button(t("Agora não")) { close() }
        }
    }
}

// ---- Apertar o botão que se quer mudar ----

private fun capture(hub: Hub, m: Modals, onDone: (String) -> Unit) = m.open { close ->
    CaptureSheet(hub, close, onApp = { pkg -> close(); if (hub.store.now.swaps.any { it.app == pkg }) onDone("s:$pkg") else offerSwap(hub, m, pkg, onDone) }) { b -> close(); hub.store.edit { c -> if (Keymap.all(c).any { it.same(b) }) c else Keymap.keep(c, b) }; onDone(idOf(b)) }
}

@Composable
private fun CaptureSheet(hub: Hub, close: () -> Unit, onApp: (String) -> Unit, onKey: (RemoteButton) -> Unit) {
    val main = remember { android.os.Handler(android.os.Looper.getMainLooper()) }
    DisposableEffect(Unit) {
        val h = HelperService.instance
        var down = 0
        h?.door?.caught = { pkg -> h.door.caught = null; h.capture = null; onApp(pkg) }
        h?.capture = capture@{ e ->
            if (e.action == KeyEvent.ACTION_DOWN) { down = e.scanCode + 1; return@capture }
            // Só vale o botão que foi apertado aqui: o que abriu esta janela ainda pode estar subindo.
            if (e.action != KeyEvent.ACTION_UP || down != e.scanCode + 1) return@capture
            h.capture = null
            val b = RemoteButton(e.keyCode, if (Keys.plain(e.keyCode)) 0 else e.scanCode)
            // Há TVs em que o botão chega aqui e, mesmo assim, o aplicativo da marca abre. Por alguns segundos, fica-se de olho.
            val watch: (String) -> Unit = { pkg -> h.door.caught = null; hub.store.edit { c -> Keymap.keep(c, (c.remotes.firstOrNull { it.same(b) } ?: b).copy(opens = pkg)) } }
            h.door.caught = watch
            main.postDelayed({ if (h.door.caught === watch) h.door.caught = null }, 5_000)
            onKey(b)
        }
        onDispose { if (h?.capture != null) { h.capture = null; h.door.caught = null } }
    }
    Sheet(t("Aperte o botão do controle"), t("O do Globoplay, o da Netflix, um colorido, um que você nunca usa. Se a TV abrir um aplicativo, espere: o launcher volta sozinho."), width = 560.dp, glyph = Ic.keyboard) {
        Txt(t("Estes andam pela tela. Para mudar um deles, escolha aqui:"), Type.small, Fg.c.muted, Modifier.padding(top = 4.dp))
        LazyRow(Modifier.padding(vertical = 8.dp).lane(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(listOf(KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT)) { code -> Chip(Keys.nameOf(code), false) { onKey(RemoteButton(code)) } }
        }
        Button(t("Cancelar")) { close() }
    }
}

// ---- Painel de cinco funções ----

@Composable
private fun FivePage(hub: Hub, f: Five, inside: FocusRequester, onButton: (String) -> Unit, onGone: () -> Unit) {
    val conf = Fg.conf
    val modals = LocalModals.current
    fun save(change: (Five) -> Five) = hub.store.edit { c -> c.copy(fives = c.fives.map { if (it.id == f.id) change(it) else it }) }
    val used = conf.buttons.filter { it.action == "five:" + f.id }.joinToString(", ") { r -> Keys.nameOf(hub, Keymap.all(conf).first { it.key == r.key && it.scan == r.scan }) + ", " + t(r.press.label).lowercase() }
    Page(f.name.ifEmpty { t("Painel de cinco funções") }, if (used.isEmpty()) t("Falta escolher o botão que abre este painel.") else t("Abre com: {0}", used), warn = used.isEmpty()) {
        item(key = "cruz") {
            Box(Modifier.fillMaxWidth().padding(vertical = 6.dp), Alignment.Center) {
                FiveEditor(hub, f, inside, onClear = { arm -> save { it.with(arm, "") } }) { arm ->
                    modals.open { close -> ActionPicker(hub, close, start = "apps", none = if (f.at(arm).isEmpty()) null else t("Deixar vazio"), onNone = { save { it.with(arm, "") } }) { id -> if (id != "five:" + f.id) save { it.with(arm, id) } } }
                }
            }
        }
        item(key = "botao") {
            Line(t("Pôr num botão"), t("Escolha o botão e o toque que abrem o painel"), Ic.keyboard) {
                withHelper(hub, modals) { modals.open { close ->
                    CaptureSheet(hub, close, onApp = { pkg -> close(); hub.store.edit { c -> c.copy(swaps = c.swaps.filterNot { it.app == pkg } + Swap(pkg, "five:" + f.id)) }; onButton("s:$pkg") }) { b ->
                        close()
                        modals.pick(Keys.nameOf(hub, b), Press.entries.map { it to t(it.label) }, Press.LONG, text = t("Que toque deve acionar?")) { p -> hub.store.edit { c -> Keymap.put(c, Keymap.all(c).firstOrNull { it.same(b) } ?: b, p, "", "five:" + f.id) }; hub.toast(t("Pronto. Experimente o botão.")) }
                    }
                } }
            }
        }
        item(key = "ver") { Line(t("Ver como fica"), glyph = Ic.eye) { Actions.run(hub, "five:" + f.id) } }
        item(key = "lado") { Line(t("Lugar na tela"), glyph = Ic.layout, value = t(f.side.label)) { modals.pick(t("Lugar na tela"), Side.entries.map { it to t(it.label) }, f.side) { v -> save { it.copy(side = v) } } } }
        item(key = "fica") { Line(t("Continuar aberto depois de usar"), t("Para volume, avançar e o que se aperta várias vezes. Voltar fecha"), Ic.repeat, on = f.stay) { save { it.copy(stay = !it.stay) } } }
        item(key = "nome") { Line(t("Mudar o nome"), glyph = Ic.pencil) { modals.type(t("Nome do painel"), f.name) { v -> save { it.copy(name = v) } } } }
        item(key = "fim") { Line(t("Apagar este painel"), glyph = Ic.trash) { modals.confirm(t("Apagar este painel?"), t("Os botões que abrem o painel deixam de abri-lo."), t("Apagar")) { hub.store.edit { c -> Keymap.dropFive(c, f.id) }; onGone() } } }
    }
}

// ---- Ideias, teste e exceções ----

@Composable
private fun IdeasPage(hub: Hub, inside: FocusRequester) {
    val conf = Fg.conf
    val modals = LocalModals.current
    fun does(i: Idea) = Keymap.rule(conf, RemoteButton(i.key), i.press)
    fun match(i: Idea, a: String?) = a != null && (a == i.action || i.action == "five" && a.startsWith("five:"))
    Page(t("Ideias prontas"), t("OK liga e desliga. O toque simples de cada botão continua como sempre.")) {
        itemsIndexed(ideas, key = { _, i -> i.label }) { n, i ->
            val now = does(i); val on = match(i, now)
            Line(t(i.label), if (now != null && !on) t("Hoje faz: {0}", Actions.info(hub, now).title) else null, Ic.magic, on = on, requester = if (n == 0) inside else null) {
                fun put(action: String?) = hub.store.edit { c -> Keymap.put(c, Keymap.all(c).firstOrNull { it.key == i.key && it.scan == 0 } ?: RemoteButton(i.key), i.press, "", action) }
                if (on) put(null) else withHelper(hub, modals) { put(if (i.action == "five") "five:" + (hub.store.now.fives.firstOrNull()?.id ?: makeFive(hub, "apps")) else i.action) }
            }
        }
    }
}

/** Mostra cada botão apertado, sem que ele faça nada: é o jeito de saber o que esta TV entrega ao launcher. */
@Composable
private fun TestPage(hub: Hub, inside: FocusRequester, onApp: (String) -> Unit) {
    class Seen(val name: String, val detail: String, val app: String? = null)
    val seen = remember { mutableStateListOf<Seen>() }
    DisposableEffect(Unit) {
        val h = HelperService.instance
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        val counts = HashMap<Pair<Int, Int>, Taps>()
        val plan = Taps.plan(Press.entries.toSet(), hub.store.now.doubleTapMs, hub.store.now.longPressMs)
        fun add(s: Seen) { seen.add(0, s); while (seen.size > 6) seen.removeAt(seen.lastIndex) }
        val listen: (KeyEvent) -> Unit = { e ->
            val b = Keymap.find(Keymap.all(hub.store.now), e.keyCode, e.scanCode) ?: RemoteButton(e.keyCode, e.scanCode)
            val taps = counts.getOrPut(e.keyCode to e.scanCode) { Taps { ms, what -> val r = Runnable(what); main.postDelayed(r, ms); { main.removeCallbacks(r) } } }
            val tell: (Press) -> Unit = { p -> add(Seen(Keys.nameOf(hub, b), t(p.label) + ", " + t("código {0}", "${e.keyCode}/${e.scanCode}"))) }
            if (e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0) taps.down(plan, tell) else if (e.action == KeyEvent.ACTION_UP) taps.up(plan, tell)
        }
        h?.capture = listen
        h?.door?.caught = { pkg -> add(Seen(hub.apps.labelOf(pkg), t("A TV abriu sozinha. O launcher não ouve este botão, mas dá para trocar o que ele abre"), pkg)) }
        onDispose { if (h?.capture === listen) { h.capture = null; h.door.caught = null } }
    }
    Page(t("Testar o controle"), t("Aperte qualquer botão, menos as setas, OK e Voltar. Ele aparece aqui com o tipo de toque, e nada mais acontece. Se não aparecer, a TV guarda este botão para ela.")) {
        if (seen.isEmpty()) item(key = "nada") { Box(Modifier.fillMaxWidth().padding(top = 60.dp), Alignment.Center) { Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) { Icon(Ic.cursorClick, 44.dp, Fg.c.accent, true); Txt(t("Esperando um botão"), Type.heading, Fg.c.muted) } } }
        itemsIndexed(seen) { i, s ->
            val app = s.app
            if (app == null) Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 9.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { Icon(Ic.checkCircle, 21.dp, if (i == 0) Fg.c.accent else Fg.c.muted, true); Column { Txt(s.name, if (i == 0) Type.heading else Type.label, if (i == 0) Fg.c.text else Fg.c.muted); Txt(s.detail, Type.small, Fg.c.muted) } }
            else Line(s.name, s.detail, Ic.swap, requester = if (i == 0) inside else null) { onApp(app) }
        }
    }
}

@Composable
private fun PlainPage(hub: Hub, inside: FocusRequester) {
    val conf = Fg.conf
    val apps by hub.apps.all.collectAsState()
    Page(t("Aplicativos sem mudança"), t("Nestes, o controle fica como veio de fábrica. Bom para jogos e para aplicativos que usam todos os botões.")) {
        itemsIndexed(apps, key = { _, a -> a.pkg }) { i, a -> Line(hub.apps.labelOf(a.pkg), on = a.pkg in conf.plainApps, requester = if (i == 0) inside else null, lead = { ActionIcon(hub, "app:" + a.pkg, 26.dp) }) { hub.store.edit { c: Config -> c.copy(plainApps = if (a.pkg in c.plainApps) c.plainApps - a.pkg else c.plainApps + a.pkg) } } }
    }
}
