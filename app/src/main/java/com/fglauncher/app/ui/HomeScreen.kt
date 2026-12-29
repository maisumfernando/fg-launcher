package com.fglauncher.app.ui

import com.fglauncher.app.ui.tools.thing
import com.fglauncher.app.ui.tools.ToolsActivity
import com.fglauncher.app.ui.tools.ToolTile
import com.fglauncher.app.ui.tools.ToolMenu
import android.view.KeyEvent
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.fglauncher.app.Hub
import com.fglauncher.app.Place
import com.fglauncher.app.core.CardShape
import com.fglauncher.app.core.Config
import com.fglauncher.app.core.RowKind
import com.fglauncher.app.core.RowSpec
import com.fglauncher.app.core.t
import com.fglauncher.app.data.detailOf
import com.fglauncher.app.data.nameOf
import com.fglauncher.app.data.shown
import com.fglauncher.app.system.Actions
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.kit.lamp
import com.fglauncher.app.ui.kit.Glass
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Icon
import com.fglauncher.app.ui.kit.LocalActive
import com.fglauncher.app.ui.kit.LocalModals
import com.fglauncher.app.ui.kit.Pivot
import com.fglauncher.app.ui.kit.Txt
import com.fglauncher.app.ui.kit.keepFocus
import com.fglauncher.app.ui.kit.rememberTouch
import kotlinx.coroutines.delay

/** Uma peça de uma fileira: a chave que a identifica e o que ela mostra. */
private class Piece(val key: Any, val show: @Composable () -> Unit)

/**
 * A tela inicial: hora, clima e, já em foco, os aplicativos da casa. Nada de propaganda nem de nome de launcher. As
 * fileiras de baixo só aparecem se tiverem conteúdo. Tudo fica montado de uma vez: ao navegar, a tela só desliza o que já
 * está pronto.
 */
@Composable
fun HomeScreen(hub: Hub, again: Long, onGlow: (Color?) -> Unit, onOpen: (Place) -> Unit) {
    val conf = Fg.conf
    val c = Fg.c
    val apps by hub.apps.all.collectAsState()
    val everyInput by hub.apps.inputs.collectAsState()
    val inputs = remember(everyInput, conf.inputsHidden, conf.inputsOrder) { conf.shown(everyInput) }
    val cine = rememberCinePhone(hub)
    val modals = LocalModals.current
    val active = LocalActive.current
    val first = remember { FocusRequester() }
    val home = remember { FocusRequester() }
    val scroll = rememberScrollState()
    /** O item na mão: a fileira dele e o próprio, para o mesmo aplicativo em duas fileiras não se mexer nas duas. */
    var moving by remember { mutableStateOf<Pair<String, String>?>(null) }
    /** O que o pé da tela diz enquanto se arrumam os botões do alto. */
    var tip by remember { mutableStateOf<String?>(null) }
    /** Um atalho mudou de fileira ou saiu dela: o foco vai para ele, ou para o vizinho, em vez de voltar ao começo da tela. */
    val track = remember { FocusRequester() }
    var follow by remember { mutableStateOf<String?>(null) }
    val nest = com.fglauncher.app.ui.kit.LocalNest.current
    /** Lembra o item das fileiras em que a pessoa estava. */
    val below = remember(nest) { com.fglauncher.app.ui.kit.Nest(nest) }
    val continueList by hub.watch.cards.collectAsState()
    val access by hub.tv.access.collectAsState()
    val blind = remember(access, active, continueList) { hub.watch.blind(access.notifications) }

    val installed = remember(apps) { apps.map { it.pkg }.toSet() }
    LaunchedEffect(conf.rows, conf.watchOff, conf.watchKeep, conf.hidden, conf.locked, installed) { hub.watch.refresh() }
    val lists = remember(conf.rows, conf.uses, conf.favorites, conf.hidden, conf.cameras, installed) {
        conf.rows.associate { r ->
            r.id to when (r.kind) { RowKind.FAVORITES -> conf.favorites; RowKind.NOW -> hub.apps.forNow(conf); RowKind.RECENTS -> hub.apps.recents(conf); RowKind.GROUP -> r.apps; else -> emptyList() }.filter { it in installed && it !in conf.hidden || conf.cameraOf(it) != null || it.startsWith(Config.TOOL) && thing(it.removePrefix(Config.TOOL)) != null }
        }
    }
    val rows = conf.rows.filter { r ->
        r.visible && when (r.kind) {
            RowKind.FAVORITES -> true
            RowKind.NOW -> lists[r.id].orEmpty().size > 1
            RowKind.RECENTS, RowKind.GROUP -> lists[r.id].orEmpty().isNotEmpty()
            RowKind.INPUTS -> inputs.isNotEmpty()
            RowKind.CONTINUE -> continueList.isNotEmpty() || blind
            RowKind.SHORTCUTS -> conf.shortcuts.isNotEmpty() || conf.shortcutsBelow.isNotEmpty()
            RowKind.CAMERAS -> conf.cameras.isNotEmpty() || cine != null
        }
    }
    LaunchedEffect(again) {
        if (again > 0) scroll.animateScrollTo(0)
        // Vindo dos botões do alto, as fileiras desviam o primeiro pedido para o item de antes. O segundo já chega ao começo.
        repeat(20) { if (runCatching { repeat(3) { first.requestFocus() } }.isSuccess) return@LaunchedEffect; delay(30) }
    }
    // Quando a TV liga, a lista de aplicativos chega um instante depois da tela, e o foco já estava num dos poucos itens de então: "Todos", uma
    // ferramenta ou uma câmera. Enquanto ninguém mexe no controle, ele acompanha o primeiro da fileira.
    val lead = rows.firstOrNull()?.let { lists[it.id].orEmpty().firstOrNull() }
    val early = remember { booleanArrayOf(true) }
    LaunchedEffect(lead) { if (lead != null && early[0] && active && modals.stack.isEmpty()) runCatching { first.requestFocus() } }
    // De volta de outra tela, o foco retoma o item em que estava.
    val been = remember { booleanArrayOf(false) }
    LaunchedEffect(active) { if (active && been[0]) runCatching { home.requestFocus() }; been[0] = true }
    // As fileiras entram uma por quadro, para a primeira tela aparecer logo.
    var ready by remember { mutableIntStateOf(1) }
    LaunchedEffect(rows.size) { while (ready < rows.size) { withFrameNanos { }; ready++ } }

    /** O que torna um item da fileira móvel. [list] é a ordem à vista, e [keep] guarda a ordem nova. */
    @Composable
    fun hand(row: RowSpec, id: String, list: List<String>, keep: (Config, (List<String>) -> List<String>) -> Config): Modifier = Modifier.carried(moving == row.id to id, list.indexOf(id), { by ->
        list.getOrNull(list.indexOf(id) + by)?.let { other -> hub.store.edit { c -> keep(c) { l -> swapped(l, id, other) } } }
    }) { moving = null }

    /** Uma das duas fileiras de atalhos. */
    fun shortcuts(row: RowSpec, below: Boolean): List<Piece> { val list = if (below) conf.shortcutsBelow else conf.shortcuts; return list.map { id -> Piece(id) {
        val a = remember(id, conf.names, conf.cameras, conf.macros) { Actions.info(hub, id) }
        val state = shortcutState(hub, id); val price = if (state == null) com.fglauncher.app.ui.tools.shortcutPrice(hub, id) else null
        val place = hand(row, id, list) { c, order -> if (below) c.copy(shortcutsBelow = order(c.shortcutsBelow)) else c.copy(shortcuts = order(c.shortcuts)) }
        GlyphCard(a.glyph, a.title, state ?: price, place, on = state != null, moving = moving == row.id to id, onFocus = { onGlow(null) }, onLong = { modals.open { close -> ShortcutMenu(hub, id, close, below, onFollow = { follow = it; nest?.then(track) }) { moving = row.id to id } } }, requester = if (follow == id) track else null) { Actions.run(hub, id) }
    } } }

    Box(Modifier.fillMaxSize().onPreviewKeyEvent { early[0] = false; false }.focusRequester(home).keepFocus()) {
        Pivot(0.60f) {
            Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(bottom = 70.dp), Arrangement.spacedBy(18.dp)) {
                Hero(hub, onOpen, { tip = it }, Modifier.graphicsLayer { val gone = (scroll.value / (size.height * 0.7f)).coerceIn(0f, 1f); alpha = 1 - gone; translationY = gone * 40f; compositingStrategy = CompositingStrategy.ModulateAlpha })
                // As fileiras formam um grupo só. Quem sobe para os botões do alto e desce volta ao item em que estava, e não ao que calhou de ficar
                // mais perto do botão; o primeiro só vale quando ainda não houve nenhum.
                CompositionLocalProvider(com.fglauncher.app.ui.kit.LocalNest provides below) { Column(Modifier.fillMaxWidth().focusProperties { onEnter = { if (requestedFocusDirection != FocusDirection.Enter && !below.back()) runCatching { first.requestFocus() } } }.focusGroup(), Arrangement.spacedBy(18.dp)) { rows.take(ready).forEachIndexed { i, row -> key(row.id) {
                    HomeRow(row, showTitle = i > 0 && row.kind != RowKind.FAVORITES, busy = moving?.first == row.id, pieces = when (row.kind) {
                        RowKind.FAVORITES, RowKind.NOW, RowKind.RECENTS, RowKind.GROUP -> {
                            val list = lists[row.id].orEmpty()
                            val canMove = row.kind == RowKind.FAVORITES || row.kind == RowKind.GROUP
                            val banner = conf.cardShape == CardShape.BANNER
                            list.mapIndexed { n, pkg -> Piece(pkg) {
                                val lifted = moving == row.id to pkg
                                val place = if (!canMove) Modifier.glide() else hand(row, pkg, list) { c, order -> if (row.kind == RowKind.FAVORITES) c.copy(favorites = order(c.favorites)) else c.copy(rows = c.rows.map { if (it.id == row.id) it.copy(apps = order(it.apps)) else it }) }
                                val cam = conf.cameraOf(pkg)
                                if (pkg.startsWith(Config.TOOL)) pkg.removePrefix(Config.TOOL).let { id -> ToolTile(
                                    hub, id, place, requester = if (i == 0 && n == 0) first else null, moving = lifted, onFocus = onGlow,
                                    onLong = { modals.open { close -> ToolMenu(hub, id, close, onMove = { if (canMove) moving = row.id to pkg }) } },
                                ) { ToolsActivity.open(hub.app, id) } }
                                else if (cam != null) CameraCard(
                                    hub, cam, place, requester = if (i == 0 && n == 0) first else null, moving = lifted, onFocus = { onGlow(null) },
                                    onLong = { modals.open { close -> CameraMenu(hub, cam, close, onMove = if (canMove) ({ moving = row.id to pkg }) else null) } },
                                ) { openCamera(hub, cam.id) }
                                else AppCard(
                                    hub, pkg, place,
                                    requester = if (i == 0 && n == 0) first else null, moving = lifted, onFocus = onGlow,
                                    onLong = { modals.open { close -> AppMenu(hub, pkg, row, close, onMove = if (canMove) ({ moving = row.id to pkg }) else null) } },
                                ) { openApp(hub, modals, pkg) }
                            } } + if (row.kind != RowKind.FAVORITES) emptyList() else listOf(Piece("mais") {
                                GlyphCard(Ic.grid, t("Todos"), width = cardWidth() * (if (banner) 0.72f else 1f), height = cardWidth() * (if (banner) 0.5625f else 1f), requester = if (i == 0 && list.isEmpty()) first else null, onFocus = { onGlow(null) }) { onOpen(Place.APPS) }
                            })
                        }
                        RowKind.INPUTS -> inputs.map { it.id }.let { list -> inputs.map { x -> Piece(x.id) {
                            val place = hand(row, x.id, list) { c, order -> val ids = c.shown(everyInput).map { it.id }; c.copy(inputsOrder = order(ids) + c.inputsOrder.filter { it !in ids }) }
                            GlyphCard(if (x.hdmi) Ic.input else Ic.tv, conf.nameOf(x), conf.detailOf(x), place, on = x.connected, moving = moving == row.id to x.id, onFocus = { onGlow(null) }, onLong = { modals.open { close -> InputMenu(hub, x, close) { moving = row.id to x.id } } }) { Actions.run(hub, "input:" + x.id) }
                        } } }
                        // Quem esvaziou a fileira de cima vê a de baixo no lugar dela, com o mesmo nome.
                        RowKind.SHORTCUTS -> shortcuts(row, below = conf.shortcuts.isEmpty())
                        RowKind.CAMERAS -> listOfNotNull(cine?.let { name -> Piece("cine") { GlyphCard(Ic.record, name, t("Ao vivo"), on = true, onFocus = { onGlow(null) }) { hub.cine.open(com.fglauncher.app.cine.CineWhere.FULL) } } }) + conf.cameras.map { cam -> Piece(cam.id) {
                            val place = hand(row, cam.id, conf.cameras.map { it.id }) { c, order -> c.copy(cameras = order(c.cameras.map { it.id }).mapNotNull { id -> c.cameras.firstOrNull { it.id == id } }) }
                            CameraCard(hub, cam, place, height = 94.dp, moving = moving == row.id to cam.id, onFocus = { onGlow(null) }, onLong = { modals.open { close -> CameraMenu(hub, cam, close, onMove = if (conf.cameras.size > 1) ({ moving = row.id to cam.id }) else null) } }) { openCamera(hub, cam.id) }
                        } }
                        RowKind.CONTINUE -> if (continueList.isEmpty()) listOf(Piece("ligar") { GlyphCard(Ic.play, t("Mostrar o que você estava assistindo"), width = 164.dp * (conf.cardSize / 100f), height = 92.dp * (conf.cardSize / 100f), onFocus = { onGlow(null) }, onLong = { modals.open { close -> WatchSheet(hub, close) } }) { modals.open { close -> WatchSheet(hub, close) } } })
                        else continueList.mapIndexed { n, p -> Piece(p.key) {
                            WatchTile(hub, p, Modifier.glide(), requester = if (i == 0 && n == 0) first else null, onFocus = onGlow, onLong = { modals.open { close -> WatchMenu(hub, p, close) } }) { if (!hub.watch.open(p)) hub.toast(t("Este aplicativo não pôde ser aberto")) }
                        } }
                    }, below = if (row.kind == RowKind.SHORTCUTS && conf.shortcuts.isNotEmpty() && conf.shortcutsBelow.isNotEmpty()) shortcuts(row, below = true) else null)
                } } } }
            }
        }
        (if (moving != null) t("Setas para mover, OK para soltar") else tip)?.let { say -> CompositionLocalProvider(com.fglauncher.app.ui.kit.LocalSolid provides true) { Glass(Modifier.align(Alignment.BottomCenter).padding(bottom = 22.dp), corner = 40.dp) { Txt(say, Type.label, c.accent, Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) } } }
    }
}

/**
 * O item na mão. As setas o levam pela fileira, OK o solta e, a cada passo, a fileira rola para ele ficar à vista: sem isso,
 * ele saía pela beirada e ninguém sabia onde tinha parado. [at] é o lugar dele agora.
 */
@Composable
internal fun Modifier.carried(lifted: Boolean, at: Int, move: (Int) -> Unit, drop: () -> Unit): Modifier {
    val view = remember { BringIntoViewRequester() }
    // Num idioma que se lê da direita para a esquerda, a seta da esquerda leva para o fim da fileira.
    val ahead = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
    LaunchedEffect(lifted, at) {
        if (!lifted) return@LaunchedEffect
        // A ordem acabou de mudar: o lugar novo só existe depois que a tela se arruma.
        repeat(2) { withFrameNanos { } }
        view.bringIntoView()
    }
    return bringIntoViewRequester(view).glide().then(if (!lifted) Modifier else Modifier.onPreviewKeyEvent { e ->
        val k = e.nativeKeyEvent
        if (k.keyCode !in MOVE_KEYS) return@onPreviewKeyEvent false
        if (k.action == KeyEvent.ACTION_DOWN) when (k.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> move(-ahead)
            KeyEvent.KEYCODE_DPAD_RIGHT -> move(ahead)
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> Unit
            else -> if (k.repeatCount == 0) drop()
        }
        true
    })
}

private val MOVE_KEYS = setOf(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BACK)

/** Diz aos avisos que aqui há o que ver. */
@Composable
internal fun Modifier.occupies(id: String): Modifier {
    androidx.compose.runtime.DisposableEffect(id) { onDispose { com.fglauncher.app.system.Vacant.mark(id, null) } }
    return onGloballyPositioned { val b = it.boundsInWindow(); com.fglauncher.app.system.Vacant.mark(id, com.fglauncher.app.system.Patch(b.left, b.top, b.right, b.bottom)) }
}

/** Os dois trocam de lugar. O que não está à vista, como um aplicativo escondido, fica onde estava. */
internal fun swapped(l: List<String>, one: String, other: String): List<String> { val a = l.indexOf(one); val b = l.indexOf(other); return if (a < 0 || b < 0) l else l.toMutableList().apply { this[a] = other; this[b] = one } }

/** Uma fileira. Com um item na mão ([busy]), ele anda pelo meio da tela, para se ver o que há dos dois lados. */
@Composable
private fun HomeRow(row: RowSpec, showTitle: Boolean, busy: Boolean, pieces: List<Piece>, below: List<Piece>? = null) = Column {
    if (showTitle) Txt(t(row.title), Type.heading.copy(fontSize = Type.label.fontSize), Fg.c.muted, Modifier.padding(start = 52.dp, bottom = 10.dp))
    Lane(pieces, busy)
    // A segunda fileira de atalhos pertence à primeira: fica logo embaixo, sem outro título.
    if (below != null) Lane(below, busy)
}

@Composable
private fun Lane(pieces: List<Piece>, busy: Boolean) {
    Pivot(if (busy) 0.42f else 0.06f) {
        // Uma fileira de até vinte e quatro itens cabe inteira na memória e desliza sem montar nada no caminho.
        if (pieces.size <= 24) Row(Modifier.fillMaxWidth().keepFocus().horizontalScroll(rememberScrollState()).padding(horizontal = 52.dp, vertical = 8.dp), Arrangement.spacedBy(14.dp)) { pieces.forEach { p -> key(p.key) { p.show() } } }
        // Na fileira comprida, a rolagem muda o lugar de cada item: ali ninguém desliza por conta própria.
        else CompositionLocalProvider(LocalGlide provides false) { LazyRow(Modifier.fillMaxWidth().keepFocus(), contentPadding = PaddingValues(horizontal = 52.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) { items(pieces, key = { it.key }) { it.show() } } }
    }
}

@Composable
private fun shortcutState(hub: Hub, id: String): String? {
    val c = hub.store.lamp()
    val ends by hub.sleep.endsAt.collectAsState()
    return when (id) { "sleep" -> ends?.let { t("{0} min", hub.sleep.minutesLeft) }; "warm" -> if (c.warmth > 0) "${c.warmth}%" else null; "dim" -> if (c.dim > 0) "${c.dim}%" else null; else -> null }
}

// ---- Topo ----

@Composable
private fun Hero(hub: Hub, onOpen: (Place) -> Unit, onTip: (String?) -> Unit, modifier: Modifier) {
    val conf = Fg.conf
    val weather by hub.weather.now.collectAsState()
    val (time, day) = rememberClock()
    val density = LocalDensity.current
    var whole by remember { mutableStateOf(IntSize.Zero) }
    var clock by remember { mutableStateOf(IntSize.Zero) }
    // Com o topo baixo, o relógio sobe até a faixa dos botões, e eles ficam com o que sobra ao lado dele.
    val room = with(density) { (if (whole.width == 0) WIDTH else whole.width.toDp()).let { all -> if (clock.height > 0 && whole.height - clock.height < 40.dp.roundToPx()) all - clock.width.toDp() - 22.dp else all } }
    Box(modifier.fillMaxWidth().heightIn(min = conf.heroHeight).padding(start = 52.dp, end = 44.dp, top = 30.dp).onSizeChanged { whole = it }) {
        TopBar(hub, room, onOpen, onTip, Modifier.align(Alignment.TopEnd))
        HeroClock(time, day, weather, Modifier.align(Alignment.BottomStart).occupies("hora").onSizeChanged { clock = it })
    }
}

/** A largura da faixa do alto antes de a tela dizer a verdadeira: 960, menos as duas margens. */
private val WIDTH = 864.dp
