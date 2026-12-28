package com.fglauncher.app.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.fglauncher.app.Hub
import com.fglauncher.app.Place
import com.fglauncher.app.core.Bar
import com.fglauncher.app.core.Config
import com.fglauncher.app.core.Motion
import com.fglauncher.app.core.t
import com.fglauncher.app.system.Actions
import com.fglauncher.app.system.Link
import com.fglauncher.app.system.Notices
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.kit.Bud
import com.fglauncher.app.ui.kit.Glyph
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Icon
import com.fglauncher.app.ui.kit.Line
import com.fglauncher.app.ui.kit.LocalModals
import com.fglauncher.app.ui.kit.LocalNest
import com.fglauncher.app.ui.kit.Modals
import com.fglauncher.app.ui.kit.OnBack
import com.fglauncher.app.ui.kit.Sheet
import com.fglauncher.app.ui.kit.confirm
import com.fglauncher.app.ui.kit.keepFocus
import com.fglauncher.app.ui.kit.lamp
import com.fglauncher.app.ui.tools.thing
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** Os botões do alto estão sendo arrumados. Mora fora da tela porque os Ajustes também entram nesse modo. */
val barEditing = MutableStateFlow(false)

/** Um botão do alto pronto para desenhar. [loose]: o nome vem de fora e muda sozinho, como o da música; em vez de apertar a barra, é ele que se encurta. */
private class Knob(val id: String, val glyph: Glyph, val label: String, val on: Boolean = false, val badge: Int = 0, val face: Boolean = false, val loose: Boolean = false, val run: () -> Unit)

/** O que esta ação aponta ainda existe? Um aplicativo desinstalado ou uma macro apagada some da barra, e volta se voltar a existir. */
private fun alive(conf: Config, id: String, installed: Set<String>): Boolean = id.substringAfter(':', "").let { arg -> when (id.substringBefore(':')) {
    "app" -> arg in installed
    "cam", "camfloat" -> conf.cameras.any { it.id == arg }
    "macro" -> conf.macros.any { it.id == arg }
    "learn" -> conf.learned.any { it.id == arg }
    "five" -> conf.fives.any { it.id == arg }
    "tool" -> thing(arg) != null
    else -> true
} }

/** Pergunta antes: o arranjo da pessoa se perde. */
fun Modals.factoryBar(hub: Hub, then: () -> Unit = {}) = confirm(t("Voltar aos botões de fábrica?"), t("Os botões do alto que você pôs, tirou ou mudou de lugar voltam ao começo."), t("Voltar aos de fábrica")) { hub.store.edit { it.copy(bar = Config.defaultBar) }; then() }

/**
 * Os botões do alto: um toque para cima a partir dos aplicativos. A pessoa escolhe quais são; só "Apoiar o projeto" fica sempre no canto. Segurar
 * OK em qualquer um entra no modo de arrumar: os botões balançam, aparece o "+", e OK num deles muda de lugar, troca ou tira.
 * @param room a largura livre para a barra, já sem o relógio quando os dois dividem a mesma faixa.
 * @param onTip o que escrever no pé da tela enquanto se arruma, ou nulo.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TopBar(hub: Hub, room: Dp, onOpen: (Place) -> Unit, onTip: (String?) -> Unit, modifier: Modifier = Modifier) {
    val conf = Fg.conf
    val modals = LocalModals.current
    val nest = LocalNest.current
    val notices by Notices.all.collectAsState()
    val playing by Notices.playing.collectAsState()
    val net by hub.net.now.collectAsState()
    val fresh by hub.updater.state.collectAsState()
    val apps by hub.apps.all.collectAsState()
    val editing by barEditing.collectAsState()
    var moving by remember { mutableStateOf<String?>(null) }
    /** O botão que acabou de entrar, de trocar ou de ficar no lugar do que saiu: é para ele que o foco vai quando a janela fecha. */
    var follow by remember { mutableStateOf<String?>(null) }
    val track = remember { FocusRequester() }
    val end = remember { FocusRequester() }
    var inside by remember { mutableStateOf(false) }
    val been = remember { booleanArrayOf(false) }
    val installed = remember(apps) { apps.mapTo(HashSet()) { it.pkg } }

    val places = mapOf("search" to Place.SEARCH, "ambient" to Place.AMBIENT, "phone" to Place.PHONE, "panel" to Place.CENTRAL, "settings" to Place.SETTINGS, "apps" to Place.APPS)
    val offline = net.link == Link.NONE
    val lamp = hub.store.lamp()
    val states = mapOf("sleep" to (hub.sleep.endsAt.collectAsState().value != null), "warm" to (lamp.warmth > 0), "dim" to (lamp.dim > 0))
    fun knob(id: String): Knob? = when {
        id == Bar.PLAYING -> playing?.let { p -> Knob(id, Ic.music, p.title.take(Bar.NAME), p.playing, loose = true) { com.fglauncher.app.ui.PlayerActivity.nowPlaying(hub.app) } } ?: if (editing) Knob(id, Ic.music, t("Tocando agora")) { } else null
        id == "ambient" -> Knob(id, Ic.image, t("Papel de parede")) { onOpen(Place.AMBIENT) }
        id == "panel" -> Knob(id, Ic.sliders, t("Painel rápido"), badge = if (editing) 0 else notices.size) { onOpen(Place.CENTRAL) }
        // Sem rede, quem avisa é o botão da rede; sem ele na barra, o dos ajustes, como sempre foi.
        id == "settings" && offline && Bar.NET !in conf.bar -> Knob(id, Ic.wifiOff, t("Sem internet"), true) { onOpen(Place.SETTINGS) }
        id == Bar.NET -> Knob(id, if (offline) Ic.wifiOff else if (net.link == Link.WIFI) Ic.wifi else Ic.plug, if (offline) t("Sem internet") else net.label.ifBlank { t("Internet e Wi-Fi") }.take(Bar.NAME), offline, loose = true) { Actions.run(hub, id) }
        !alive(conf, id, installed) -> null
        else -> Actions.info(hub, id).let { a -> Knob(id, a.glyph, a.title.take(Bar.NAME + 6), states[id] == true, face = id.startsWith("app:")) { places[id]?.let(onOpen) ?: Actions.run(hub, id) } }
    }

    val knobs = conf.bar.distinct().mapNotNull(::knob)
    val offer = if (editing) null else hub.updater.offers(fresh)
    val offered = offer?.let { t("Atualizar para a {0}", it.name) }
    val help = t("Apoiar o projeto"); val add = t("Adicionar")
    val measurer = rememberTextMeasurer(32)
    val density = LocalDensity.current
    fun wide(text: String) = with(density) { measurer.measure(text, Type.label, softWrap = false, maxLines = 1).size.width.toDp() }.value
    val names = knobs.filterNot { it.loose }.map { it.label } + help + listOfNotNull(offered, if (editing) add else null)
    val widest = remember(names, density) { names.maxOf(::wide) }
    val others = 1 + if (offer != null || editing) 1 else 0
    val fit = Bar.fit(knobs.size + others, room.value, widest)
    // Todo botão que a pessoa pôs continua na barra. Até a 1.7, quando faltava lugar, o mais novo sumia calado: bastava a data ficar mais comprida ao lado
    // dela, ou aparecer o aviso de uma versão nova. Agora, se não cabem todos, a barra desliza.
    val seen = knobs
    val slides = fit.seen < knobs.size + others
    val free = if (slides) room.value * 0.45f else Bar.left(seen.size + others, room.value, fit)
    val loose = seen.filter { it.loose }.map { it.label }
    val short = remember(loose, free.toInt(), density) { loose.associateWith { l -> if (wide(l) <= free) l else { var s = l; while (s.length > 6 && wide("$s…") > free) s = s.dropLast(1).trimEnd(); "$s…" } } }

    /** Grava já: quem arruma a barra e desliga a TV na tomada em seguida encontra tudo no lugar. */
    fun keep() { hub.scope.launch(kotlinx.coroutines.Dispatchers.IO) { hub.store.flush() } }
    fun go(id: String) { follow = id; nest?.then(track) }
    fun pick(title: String, old: String?) = modals.open { close ->
        ActionPicker(hub, close, title = title, blocks = (listOf(Bar.NET) + Config.defaultBar + listOf("sleep", "tvsound", "tvpicture", "speed")).filter { it !in conf.bar }, blocksTitle = t("Sugestões")) { new ->
            when {
                new == "none" || new == old -> Unit
                old == null && new in hub.store.now.bar -> { go(new); hub.toast(t("Este botão já está na barra")) }
                else -> {
                    hub.store.edit { it.copy(bar = if (old == null) Bar.plus(it.bar, new) else Bar.swap(it.bar, old, new)) }; go(new); keep()
                    // Já está posto: não é preciso confirmar nada nem sair de um jeito certo.
                    hub.toast(if (new == Bar.PLAYING) t("Pronto. Este botão aparece quando há música ou vídeo tocando") else t("Pronto: {0} fica aqui no alto", Actions.info(hub, new).title.take(Bar.NAME)))
                }
            }
        }
    }
    fun press(k: Knob) {
        if (!editing) return k.run()
        modals.open { close -> Sheet(k.label, glyph = k.glyph) {
            if (seen.size > 1) Line(t("Mudar de lugar"), glyph = Ic.move) { close(); moving = k.id }
            Line(t("Trocar por outro"), glyph = Ic.swap) { close(); pick(t("O que pôr no lugar?"), k.id) }
            Line(t("Tirar da barra"), glyph = Ic.trash) { Bar.next(seen.map { it.id }, k.id).let { n -> if (n != null) go(n) else nest?.then(end) }; hub.store.edit { it.copy(bar = it.bar - k.id) }; keep(); close() }
            if (conf.bar != Config.defaultBar) Line(t("Botões de fábrica"), t("Volta aos que vêm prontos"), Ic.undo) { close(); modals.factoryBar(hub) { nest?.then(end) } }
        } }
    }
    val hold = { barEditing.value = true }

    // Quem veio dos Ajustes ainda não está na barra: o foco sobe até ela. E quem sai dela com as setas terminou de arrumar.
    LaunchedEffect(editing) { if (editing && !inside) repeat(30) { delay(40); if (inside) return@LaunchedEffect; if (modals.stack.isEmpty()) runCatching { (if (knobs.isEmpty()) end else track).requestFocus() } } }
    LaunchedEffect(editing, inside, modals.stack.isEmpty()) {
        if (!editing) been[0] = false else if (inside) been[0] = true
        else if (been[0] && modals.stack.isEmpty()) { delay(500); barEditing.value = false }
    }
    // A resposta de "Apoiar o projeto" toma o lugar da dica por um instante, para não haver dois avisos um sobre o outro.
    var stays by remember { mutableStateOf(false) }
    LaunchedEffect(stays) { if (stays) { kotlinx.coroutines.delay(3_200); stays = false } }
    LaunchedEffect(editing, moving, stays) { onTip(when { stays && editing && moving == null -> t("Este fica sempre aqui. Os outros, você muda como quiser"); moving != null -> t("Setas para mover, OK para soltar"); editing -> t("OK num botão para mudar, + para pôr outro, Voltar para terminar"); else -> null }) }
    OnBack(editing && modals.stack.isEmpty()) { if (moving != null) moving = null else barEditing.value = false }

    val sway = if (editing && conf.motion != Motion.REDUCED) rememberInfiniteTransition(label = "arrumar").animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(760, easing = LinearEasing)), label = "balanço") else null
    // Na ponta da barra, a seta para o lado não leva a lugar nenhum: antes, ela caía num aplicativo lá embaixo. O grupo de fora é só para esta regra.
    val slide = rememberScrollState(Int.MAX_VALUE)
    if (slides && slide.value > 4) Icon(Ic.left, 17.dp, Fg.c.muted, true, modifier.padding(top = ((fit.side - 17) / 2).dp).offset(x = -(room - 20.dp)))
    Row((if (slides) modifier.widthIn(max = room - 22.dp).horizontalScroll(slide) else modifier).occupies("botoes").onFocusChanged { inside = it.hasFocus }.focusProperties { onExit = { if (requestedFocusDirection == FocusDirection.Left || requestedFocusDirection == FocusDirection.Right) cancelFocusChange() } }.focusGroup().keepFocus(), Arrangement.spacedBy(fit.gap.dp), Alignment.CenterVertically) {
        if (offer != null) key("offer") { Bud(Ic.download, offered!!, on = true, tall = fit.side.dp, onLong = hold) { modals.open { close -> UpdateSheet(hub, close) } } }
        if (editing) key("+") { Bud(Ic.plus, add, on = true, tall = fit.side.dp) { if (conf.bar.size < Bar.MOST) pick(t("O que pôr no alto?"), null) else hub.toast(t("A barra está cheia. Tire ou troque um botão")) } }
        seen.forEachIndexed { i, k -> key(k.id) {
            val place = Modifier.carried(moving == k.id, i, { by -> seen.getOrNull(i + by)?.let { other -> hub.store.edit { c -> c.copy(bar = swapped(c.bar, k.id, other.id)) } } }) { moving = null }
            Bud(k.glyph, short[k.label] ?: k.label, k.on && !editing, k.badge, requester = if (follow == k.id || editing && follow == null && i == seen.lastIndex) track else null, tall = fit.side.dp, onLong = hold, modifier = place.stays(slides).sways(sway, i, editing && moving != k.id), face = if (k.face) ({ ActionIcon(hub, k.id, 22.dp) }) else null) { press(k) }
        } }
        key("support") { Bud(Ic.coffee, help, requester = end, tall = fit.side.dp, onLong = hold) { if (editing) stays = true else onOpen(Place.SUPPORT) } }
    }
    LaunchedEffect(editing) { if (!editing) { if (moving != null) keep(); moving = null; withFrameNanos { }; follow = null } }
}

/** Numa barra que desliza, o nome se abre depois de o foco chegar: a barra acompanha até ele aparecer inteiro. */
@Composable
private fun Modifier.stays(on: Boolean): Modifier {
    if (!on) return this
    val view = remember { BringIntoViewRequester() }; val scope = rememberCoroutineScope(); val held = remember { booleanArrayOf(false) }
    return bringIntoViewRequester(view).onFocusChanged { held[0] = it.hasFocus }.onSizeChanged { if (held[0]) scope.launch { view.bringIntoView() } }
}

/** O balanço discreto de quem pode ser mudado. O botão em foco fica parado: ali se lê o nome. Tudo acontece no desenho, sem recompor nada. */
@Composable
private fun Modifier.sways(time: State<Float>?, i: Int, on: Boolean): Modifier {
    if (!on) return this
    val still = remember { mutableStateOf(false) }
    return onFocusChanged { still.value = it.hasFocus }.graphicsLayer { rotationZ = if (still.value || time == null) 0f else sin(time.value + i * 2.1f) * 4.2f }.border(1.5.dp, Fg.c.accent.copy(alpha = 0.55f), CircleShape)
}
