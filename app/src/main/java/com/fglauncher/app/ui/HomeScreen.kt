package com.fglauncher.app.ui

import android.view.KeyEvent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.unit.dp
import com.fglauncher.app.Hub
import com.fglauncher.app.Place
import com.fglauncher.app.core.CardShape
import com.fglauncher.app.core.ClockStyle
import com.fglauncher.app.core.HeroSize
import com.fglauncher.app.core.RowKind
import com.fglauncher.app.core.RowSpec
import com.fglauncher.app.core.t
import com.fglauncher.app.data.ProgramCard
import com.fglauncher.app.data.WeatherRepo
import com.fglauncher.app.system.Actions
import com.fglauncher.app.system.Link
import com.fglauncher.app.system.Notices
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.kit.Bud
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
    val inputs by hub.apps.inputs.collectAsState()
    val cine = rememberCinePhone(hub)
    val modals = LocalModals.current
    val active = LocalActive.current
    val first = remember { FocusRequester() }
    val home = remember { FocusRequester() }
    val scroll = rememberScrollState()
    var moving by remember { mutableStateOf<String?>(null) }
    val continueList by produceState(emptyList<ProgramCard>(), conf.rows) { if (conf.rows.any { it.kind == RowKind.CONTINUE && it.visible }) value = hub.apps.continueWatching() }

    val installed = remember(apps) { apps.map { it.pkg }.toSet() }
    val lists = remember(conf.rows, conf.uses, conf.favorites, conf.hidden, installed) {
        conf.rows.associate { r ->
            r.id to when (r.kind) { RowKind.FAVORITES -> conf.favorites; RowKind.NOW -> hub.apps.forNow(conf); RowKind.RECENTS -> hub.apps.recents(conf); RowKind.GROUP -> r.apps; else -> emptyList() }.filter { it in installed && it !in conf.hidden }
        }
    }
    val rows = conf.rows.filter { r ->
        r.visible && when (r.kind) {
            RowKind.FAVORITES -> true
            RowKind.NOW -> lists[r.id].orEmpty().size > 1
            RowKind.RECENTS, RowKind.GROUP -> lists[r.id].orEmpty().isNotEmpty()
            RowKind.INPUTS -> inputs.isNotEmpty()
            RowKind.CONTINUE -> continueList.isNotEmpty()
            RowKind.SHORTCUTS -> conf.shortcuts.isNotEmpty()
            RowKind.CAMERAS -> conf.cameras.isNotEmpty() || cine != null
        }
    }
    LaunchedEffect(again) {
        if (again > 0) scroll.animateScrollTo(0)
        repeat(20) { if (runCatching { first.requestFocus() }.isSuccess) return@LaunchedEffect; delay(30) }
    }
    // De volta de outra tela, o foco retoma o item em que estava.
    val been = remember { booleanArrayOf(false) }
    LaunchedEffect(active) { if (active && been[0]) runCatching { home.requestFocus() }; been[0] = true }
    // As fileiras entram uma por quadro, para a primeira tela aparecer logo.
    var ready by remember { mutableIntStateOf(1) }
    LaunchedEffect(rows.size) { while (ready < rows.size) { withFrameNanos { }; ready++ } }

    Box(Modifier.fillMaxSize().focusRequester(home).keepFocus()) {
        Pivot(0.60f) {
            Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(bottom = 70.dp), Arrangement.spacedBy(18.dp)) {
                Hero(hub, onOpen, Modifier.graphicsLayer { val gone = (scroll.value / (size.height * 0.7f)).coerceIn(0f, 1f); alpha = 1 - gone; translationY = gone * 40f; compositingStrategy = CompositingStrategy.ModulateAlpha })
                rows.take(ready).forEachIndexed { i, row -> key(row.id) {
                    HomeRow(row, showTitle = i > 0 && row.kind != RowKind.FAVORITES, pieces = when (row.kind) {
                        RowKind.FAVORITES, RowKind.NOW, RowKind.RECENTS, RowKind.GROUP -> {
                            val list = lists[row.id].orEmpty()
                            val canMove = row.kind == RowKind.FAVORITES || row.kind == RowKind.GROUP
                            val banner = conf.cardShape == CardShape.BANNER
                            list.mapIndexed { n, pkg -> Piece(pkg) {
                                val lifted = moving == row.id + pkg
                                AppCard(
                                    hub, pkg, Modifier.glide().then(if (lifted) Modifier.onPreviewKeyEvent { e -> steer(e.nativeKeyEvent, { by -> shift(hub, row, pkg, by, list) }) { moving = null } } else Modifier),
                                    requester = if (i == 0 && n == 0) first else null, moving = lifted, onFocus = onGlow,
                                    onLong = { modals.open { close -> AppMenu(hub, pkg, row, close, onMove = if (canMove) ({ moving = row.id + pkg }) else null) } },
                                ) { openApp(hub, modals, pkg) }
                            } } + if (row.kind != RowKind.FAVORITES) emptyList() else listOf(Piece("mais") {
                                GlyphCard(Ic.grid, t("Todos"), width = cardWidth() * (if (banner) 0.72f else 1f), height = cardWidth() * (if (banner) 0.5625f else 1f), requester = if (i == 0 && list.isEmpty()) first else null, onFocus = { onGlow(null) }) { onOpen(Place.APPS) }
                            })
                        }
                        RowKind.INPUTS -> inputs.mapIndexed { n, x -> Piece(x.id) { GlyphCard(if (x.hdmi) Ic.input else Ic.tv, x.label, if (x.connected) t("Ligado") else null, on = x.connected, onFocus = { onGlow(null) }) { Actions.openInput(hub, x.id) } } }
                        RowKind.SHORTCUTS -> conf.shortcuts.mapIndexed { n, id -> Piece(id) {
                            val a = remember(id, conf.names, conf.cameras, conf.macros) { Actions.info(hub, id) }
                            val state = shortcutState(hub, id)
                            GlyphCard(a.glyph, a.title, state, on = state != null, onFocus = { onGlow(null) }, onLong = { modals.open { close -> ShortcutMenu(hub, id, close) } }) { Actions.run(hub, id) }
                        } }
                        RowKind.CAMERAS -> listOfNotNull(cine?.let { name -> Piece("cine") { GlyphCard(Ic.record, name, t("Ao vivo"), on = true, onFocus = { onGlow(null) }) { hub.cine.open(com.fglauncher.app.cine.CineWhere.FULL) } } }) + conf.cameras.map { cam -> Piece(cam.id) { CameraCard(hub, cam) { CameraActivity.open(hub.app, cam.id) } } }
                        RowKind.CONTINUE -> continueList.map { p -> Piece(p.id) { ProgramTile(p, onFocus = { onGlow(null) }) { hub.apps.openProgram(p) } } }
                    })
                } }
            }
        }
        if (moving != null) Glass(Modifier.align(Alignment.BottomCenter).padding(bottom = 22.dp), corner = 40.dp) { Txt(t("Setas para mover, OK para soltar"), Type.label, c.accent, Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) }
    }
}

/** As teclas enquanto um aplicativo está sendo mudado de lugar. */
private fun steer(k: KeyEvent, move: (Int) -> Unit, drop: () -> Unit): Boolean {
    if (k.keyCode !in MOVE_KEYS) return false
    if (k.action == KeyEvent.ACTION_DOWN) when (k.keyCode) {
        KeyEvent.KEYCODE_DPAD_LEFT -> move(-1)
        KeyEvent.KEYCODE_DPAD_RIGHT -> move(1)
        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_BACK -> drop()
    }
    return true
}

private val MOVE_KEYS = setOf(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_BACK)

private fun shift(hub: Hub, row: RowSpec, pkg: String, by: Int, shown: List<String>) {
    val at = shown.indexOf(pkg)
    val other = shown.getOrNull(at + by) ?: return
    fun swap(l: List<String>): List<String> = l.toMutableList().apply { val a = indexOf(pkg); val b = indexOf(other); if (a >= 0 && b >= 0) { this[a] = other; this[b] = pkg } }
    hub.store.edit { c -> if (row.kind == RowKind.FAVORITES) c.copy(favorites = swap(c.favorites)) else c.copy(rows = c.rows.map { if (it.id == row.id) it.copy(apps = swap(it.apps)) else it }) }
}

@Composable
private fun HomeRow(row: RowSpec, showTitle: Boolean, pieces: List<Piece>) = Column {
    if (showTitle) Txt(t(row.title), Type.heading.copy(fontSize = Type.label.fontSize), Fg.c.muted, Modifier.padding(start = 52.dp, bottom = 10.dp))
    Pivot(0.06f) {
        // Uma fileira de até vinte e quatro itens cabe inteira na memória e desliza sem montar nada no caminho.
        if (pieces.size <= 24) Row(Modifier.fillMaxWidth().keepFocus().horizontalScroll(rememberScrollState()).padding(horizontal = 52.dp, vertical = 8.dp), Arrangement.spacedBy(14.dp)) { pieces.forEach { p -> key(p.key) { p.show() } } }
        else LazyRow(Modifier.fillMaxWidth().keepFocus(), contentPadding = PaddingValues(horizontal = 52.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) { items(pieces, key = { it.key }) { it.show() } }
    }
}

@Composable
private fun shortcutState(hub: Hub, id: String): String? {
    val c = Fg.conf
    val ends by hub.sleep.endsAt.collectAsState()
    return when (id) { "sleep" -> ends?.let { t("{0} min", hub.sleep.minutesLeft) }; "warm" -> if (c.warmth > 0) "${c.warmth}%" else null; "dim" -> if (c.dim > 0) "${c.dim}%" else null; else -> null }
}

// ---- Topo ----

@Composable
private fun Hero(hub: Hub, onOpen: (Place) -> Unit, modifier: Modifier) {
    val conf = Fg.conf
    val c = Fg.c
    val height = 540.dp * conf.hero.fraction
    val notices by Notices.all.collectAsState()
    val playing by Notices.playing.collectAsState()
    val net by hub.net.now.collectAsState()
    val weather by hub.weather.now.collectAsState()
    val (time, day) = rememberClock()
    Box(modifier.fillMaxWidth().height(height.coerceAtLeast(96.dp)).padding(start = 52.dp, end = 44.dp, top = 30.dp)) {
        // Botões do alto: um toque para cima a partir dos aplicativos.
        Row(Modifier.align(Alignment.TopEnd).keepFocus(), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) {
            if (playing != null) Bud(Ic.music, playing!!.title.take(26), on = playing!!.playing) { PlayerActivity.nowPlaying(hub.app) }
            Bud(Ic.search, t("Buscar")) { onOpen(Place.SEARCH) }
            Bud(Ic.image, t("Papel de parede")) { onOpen(Place.AMBIENT) }
            Bud(Ic.phone, t("Usar o celular")) { onOpen(Place.PHONE) }
            Bud(Ic.sliders, t("Painel rápido"), badge = notices.size) { onOpen(Place.CENTRAL) }
            Bud(if (net.link == Link.NONE) Ic.wifiOff else Ic.gear, if (net.link == Link.NONE) t("Sem internet") else t("Ajustes"), on = net.link == Link.NONE) { onOpen(Place.SETTINGS) }
            Bud(Ic.coffee, t("Apoiar o projeto")) { onOpen(Place.SUPPORT) }
        }
        val short = conf.hero == HeroSize.SHORT
        if (conf.clock != ClockStyle.HIDDEN) Column(Modifier.align(if (short) Alignment.TopStart else Alignment.BottomStart).padding(bottom = if (short) 0.dp else 14.dp)) {
            if (conf.greeting && !short) Txt(greeting(conf.owner), Type.heading, c.accent)
            val size = when { short || conf.clock == ClockStyle.COMPACT -> 0.36f; conf.hero == HeroSize.MEDIUM -> 0.66f; else -> 1f }
            val style = Type.clock.copy(fontSize = Type.clock.fontSize * size, lineHeight = Type.clock.lineHeight * size, fontWeight = if (conf.clock == ClockStyle.LIGHT) androidx.compose.ui.text.font.FontWeight(300) else Type.clock.fontWeight)
            if (conf.clock == ClockStyle.STACKED && !short) { Txt(time.substringBefore(':'), style.copy(lineHeight = style.lineHeight * 0.82f)); Txt(time.substringAfter(':'), style.copy(lineHeight = style.lineHeight * 0.82f), c.accent) } else Txt(time, style)
            Row(Modifier.padding(start = 3.dp, top = 2.dp), Arrangement.spacedBy(18.dp), Alignment.CenterVertically) {
                if (conf.showDate) Txt(day, Type.heading, c.text.copy(alpha = 0.86f), lines = 1)
                weather?.let { w ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(WeatherRepo.glyph(w.code, w.day), 22.dp, c.accent, true)
                        Txt("${w.temp}°", Type.heading)
                        Txt(if (w.rain >= 40) t("{0}% de chuva", w.rain) else t(WeatherRepo.words(w.code)), Type.label, c.muted, lines = 1)
                    }
                }
            }
        }
    }
}

@Composable
fun ProgramTile(p: ProgramCard, onFocus: () -> Unit, onClick: () -> Unit) {
    val touch = rememberTouch()
    Column(Modifier.width(184.dp), Arrangement.spacedBy(9.dp)) {
        CardFrame(touch, Modifier.size(184.dp, 103.dp), Fg.conf.corner.dp, onFocus = onFocus, onClick = onClick) {
            coil3.compose.AsyncImage(p.art, null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
            if (p.progress > 0.01f) com.fglauncher.app.ui.kit.Meter(p.progress, Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(8.dp))
        }
        Column { Txt(p.title, Type.small, lines = 1, slide = touch.rested); if (p.detail.isNotBlank()) Txt(p.detail, Type.small, Fg.c.muted, lines = 1) }
    }
}
