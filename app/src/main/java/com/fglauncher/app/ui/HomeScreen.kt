package com.fglauncher.app.ui

import android.view.KeyEvent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.unit.dp
import com.fglauncher.app.Hub
import com.fglauncher.app.Place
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
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Icon
import com.fglauncher.app.ui.kit.LocalModals
import com.fglauncher.app.ui.kit.Pivot
import com.fglauncher.app.ui.kit.Txt
import com.fglauncher.app.ui.kit.ease
import com.fglauncher.app.ui.kit.keepFocus
import com.fglauncher.app.ui.kit.rememberTouch
import kotlinx.coroutines.delay

/**
 * A tela inicial: hora, clima e, já em foco, os aplicativos da casa. Nada de propaganda nem de nome de launcher. As
 * fileiras de baixo só aparecem se tiverem conteúdo.
 */
@Composable
fun HomeScreen(hub: Hub, again: Long, onGlow: (Color?) -> Unit, onOpen: (Place) -> Unit) {
    val conf = Fg.conf
    val apps by hub.apps.all.collectAsState()
    val inputs by hub.apps.inputs.collectAsState()
    val modals = LocalModals.current
    val first = remember { FocusRequester() }
    val list = rememberLazyListState()
    var moving by remember { mutableStateOf<String?>(null) }
    val continueList by produceState(emptyList<ProgramCard>(), conf.rows) { if (conf.rows.any { it.kind == RowKind.CONTINUE && it.visible }) value = hub.apps.continueWatching() }

    val installed = remember(apps) { apps.map { it.pkg }.toSet() }
    val rows = conf.rows.filter { r ->
        r.visible && when (r.kind) {
            RowKind.FAVORITES -> true
            RowKind.NOW -> hub.apps.forNow(conf).size > 2
            RowKind.RECENTS -> hub.apps.recents(conf).isNotEmpty()
            RowKind.INPUTS -> inputs.isNotEmpty()
            RowKind.CONTINUE -> continueList.isNotEmpty()
            RowKind.SHORTCUTS -> conf.shortcuts.isNotEmpty()
            RowKind.CAMERAS -> conf.cameras.isNotEmpty()
            RowKind.GROUP -> r.apps.any { it in installed }
        }
    }
    LaunchedEffect(again) {
        if (again > 0) list.animateScrollToItem(0)
        repeat(20) { if (runCatching { first.requestFocus() }.isSuccess) return@LaunchedEffect; delay(40) }
    }
    LaunchedEffect(moving) { if (moving == null) onGlow(null) }

    Box(Modifier.fillMaxSize()) {
        Pivot(0.60f) {
            LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(bottom = 70.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                item("topo") { Hero(hub, onOpen, Modifier.graphicsLayer { val gone = if (list.firstVisibleItemIndex > 0) 1f else (list.firstVisibleItemScrollOffset / (size.height * 0.7f)).coerceIn(0f, 1f); alpha = 1 - gone; translationY = gone * 40f }) }
                itemsIndexed(rows, key = { _, r -> r.id }) { i, row ->
                    HomeRow(row, showTitle = i > 0 && row.kind != RowKind.FAVORITES) { content ->
                        when (row.kind) {
                            RowKind.FAVORITES, RowKind.NOW, RowKind.RECENTS, RowKind.GROUP -> {
                                val list0 = when (row.kind) {
                                    RowKind.FAVORITES -> conf.favorites
                                    RowKind.NOW -> hub.apps.forNow(conf)
                                    RowKind.RECENTS -> hub.apps.recents(conf)
                                    else -> row.apps
                                }.filter { it in installed && it !in conf.hidden }
                                val canMove = row.kind == RowKind.FAVORITES || row.kind == RowKind.GROUP
                                content {
                                    itemsIndexed(list0, key = { _, p -> p }) { n, pkg ->
                                        val lifted = moving == row.id + pkg
                                        AppCard(
                                            hub, pkg, Modifier.animateItem().then(if (lifted) Modifier.onPreviewKeyEvent { e ->
                                                val k = e.nativeKeyEvent
                                                if (k.action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent k.keyCode in MOVE_KEYS
                                                when (k.keyCode) {
                                                    KeyEvent.KEYCODE_DPAD_LEFT -> { shift(hub, row, pkg, -1, list0); true }
                                                    KeyEvent.KEYCODE_DPAD_RIGHT -> { shift(hub, row, pkg, 1, list0); true }
                                                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_BACK -> { moving = null; true }
                                                    KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> true
                                                    else -> false
                                                }
                                            } else Modifier),
                                            requester = if (i == 0 && n == 0) first else null, moving = lifted, onFocus = onGlow,
                                            onLong = { modals.open { close -> AppMenu(hub, pkg, row, close, onMove = if (canMove) ({ moving = row.id + pkg }) else null) } },
                                        ) { openApp(hub, modals, pkg) }
                                    }
                                    if (row.kind == RowKind.FAVORITES) item("mais") {
                                        GlyphCard(Ic.grid, t("Todos"), width = cardWidth() * (if (conf.cardShape == com.fglauncher.app.core.CardShape.BANNER) 0.72f else 1f), height = cardWidth() * (if (conf.cardShape == com.fglauncher.app.core.CardShape.BANNER) 0.5625f else 1f), requester = if (i == 0 && list0.isEmpty()) first else null, onFocus = { onGlow(null) }) { onOpen(Place.APPS) }
                                    }
                                }
                            }
                            RowKind.INPUTS -> content { itemsIndexed(inputs, key = { _, x -> x.id }) { _, x -> GlyphCard(if (x.hdmi) Ic.input else Ic.tv, x.label, if (x.connected) t("Ligado") else null, on = x.connected, onFocus = { onGlow(null) }) { Actions.openInput(hub, x.id) } } }
                            RowKind.SHORTCUTS -> content {
                                itemsIndexed(conf.shortcuts, key = { _, x -> x }) { _, id ->
                                    val a = Actions.info(hub, id)
                                    GlyphCard(a.glyph, a.title, shortcutState(hub, id), on = shortcutOn(hub, id), onFocus = { onGlow(null) }, onLong = { modals.open { close -> ShortcutMenu(hub, id, close) } }) { Actions.run(hub, id) }
                                }
                            }
                            RowKind.CAMERAS -> content { itemsIndexed(conf.cameras, key = { _, x -> x.id }) { _, cam -> CameraCard(hub, cam) { CameraActivity.open(hub.app, cam.id) } } }
                            RowKind.CONTINUE -> content { itemsIndexed(continueList, key = { _, x -> x.id }) { _, p -> ProgramTile(p, onFocus = { onGlow(null) }) { hub.apps.openProgram(p) } } }
                        }
                    }
                }
            }
        }
        if (moving != null) Txt(t("Setas para mover, OK para soltar"), Type.label, Fg.c.accent, Modifier.align(Alignment.BottomCenter).padding(bottom = 26.dp))
    }
}

private val MOVE_KEYS = setOf(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_BACK)

private fun shift(hub: Hub, row: RowSpec, pkg: String, by: Int, shown: List<String>) {
    val at = shown.indexOf(pkg)
    val other = shown.getOrNull(at + by) ?: return
    fun swap(l: List<String>): List<String> = l.toMutableList().apply { val a = indexOf(pkg); val b = indexOf(other); if (a >= 0 && b >= 0) { this[a] = other; this[b] = pkg } }
    hub.store.edit { c -> if (row.kind == RowKind.FAVORITES) c.copy(favorites = swap(c.favorites)) else c.copy(rows = c.rows.map { if (it.id == row.id) it.copy(apps = swap(it.apps)) else it }) }
}

@Composable
private fun HomeRow(row: RowSpec, showTitle: Boolean, content: @Composable (@Composable (androidx.compose.foundation.lazy.LazyListScope.() -> Unit) -> Unit) -> Unit) = Column {
    if (showTitle) Txt(t(row.title), Type.heading.copy(fontSize = Type.label.fontSize), Fg.c.muted, Modifier.padding(start = 52.dp, bottom = 10.dp))
    content { items -> Pivot(0.06f) { LazyRow(Modifier.fillMaxWidth().keepFocus(), contentPadding = PaddingValues(horizontal = 52.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), content = items) } }
}

@Composable
private fun shortcutState(hub: Hub, id: String): String? {
    val c = Fg.conf
    val ends by hub.sleep.endsAt.collectAsState()
    return when (id) { "sleep" -> ends?.let { t("{0} min", hub.sleep.minutesLeft) }; "warm" -> if (c.warmth > 0) "${c.warmth}%" else null; "dim" -> if (c.dim > 0) "${c.dim}%" else null; else -> null }
}

@Composable
private fun shortcutOn(hub: Hub, id: String): Boolean = shortcutState(hub, id) != null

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
        Column { Txt(p.title, Type.small, lines = 1, slide = touch.focused); if (p.detail.isNotBlank()) Txt(p.detail, Type.small, Fg.c.muted, lines = 1) }
    }
}
