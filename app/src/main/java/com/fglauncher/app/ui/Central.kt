package com.fglauncher.app.ui

import android.media.AudioManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalDensity
import com.fglauncher.app.cine.CineWhere
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.fglauncher.app.Hub
import com.fglauncher.app.Place
import com.fglauncher.app.core.I18n
import com.fglauncher.app.core.t
import com.fglauncher.app.remote.SoundShare
import com.fglauncher.app.system.Actions
import com.fglauncher.app.system.Clip
import com.fglauncher.app.system.Notice
import com.fglauncher.app.system.Notices
import com.fglauncher.app.system.NowPlaying
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.FgTheme
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.kit.Bud
import com.fglauncher.app.ui.kit.Button
import com.fglauncher.app.ui.kit.Glass
import com.fglauncher.app.ui.kit.HaloHost
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Icon
import com.fglauncher.app.ui.kit.Line
import com.fglauncher.app.ui.kit.Meter
import com.fglauncher.app.ui.kit.Mola
import com.fglauncher.app.ui.kit.SliderLine
import com.fglauncher.app.ui.kit.Txt
import com.fglauncher.app.ui.kit.keepFocus
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Date

/**
 * O painel rápido. Abre com um botão, dentro do launcher ou flutuando sobre qualquer aplicativo, e traz só o que se usa no
 * meio de um filme: som, luz, o que está tocando, avisos e os blocos que a pessoa escolher.
 */
@Composable
fun CentralPanel(hub: Hub, floating: Boolean, onClose: () -> Unit, onPlace: (Place) -> Unit = { Actions.show(hub, it) }) {
    val conf by hub.store.config.collectAsState()
    if (!floating) return Panel(hub, onClose, onPlace)
    FgTheme(conf) {
        androidx.compose.runtime.CompositionLocalProvider(LocalLayoutDirection provides if (I18n.rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
            HaloHost(Modifier.fillMaxSize().background(Fg.c.deep.copy(alpha = 0.35f))) { Box(Modifier.fillMaxSize(), Alignment.CenterEnd) { Panel(hub, onClose, onPlace) } }
        }
    }
}

@Composable
private fun Panel(hub: Hub, onClose: () -> Unit, onPlace: (Place) -> Unit) {
    val conf = Fg.conf
    val audio = remember { hub.app.getSystemService(AudioManager::class.java) }
    val top = remember { audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
    var volume by remember { mutableIntStateOf(audio.getStreamVolume(AudioManager.STREAM_MUSIC)) }
    val playing by Notices.playing.collectAsState()
    val notices by Notices.all.collectAsState()
    val net by hub.net.now.collectAsState()
    val ends by hub.sleep.endsAt.collectAsState()
    val listening by SoundShare.active.collectAsState()
    val copied by Clip.all.collectAsState()
    val first = remember { FocusRequester() }
    val x = remember { Mola(1f, 520f, 0.92f) }
    // Com a câmera do celular numa janela, é nela que se veio mexer.
    val camera = remember { hub.cine.state.value.where == CineWhere.FLOAT && hub.cine.state.value.phone != null }
    val room = with(LocalDensity.current) { 394.dp.roundToPx() }
    DisposableEffect(Unit) { CineWindows.beside.value = room; onDispose { CineWindows.beside.value = 0 } }
    LaunchedEffect(Unit) { x.to(0f); repeat(12) { if (runCatching { first.requestFocus() }.isSuccess) return@LaunchedEffect; delay(24) } }
    Glass(Modifier.padding(22.dp).width(372.dp).fillMaxHeight().graphicsLayer { translationX = x.value * 400.dp.toPx() }, corner = 30.dp) {
        LazyColumn(Modifier.fillMaxSize().keepFocus(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            item {
                Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 4.dp, bottom = 8.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Column { Txt(rememberClock().first, Type.hero); Txt(net.label.ifEmpty { t("Sem internet") }, Type.small, Fg.c.muted, lines = 1) }
                    Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) { Bud(Ic.gear, t("Ajustes")) { onClose(); onPlace(Place.SETTINGS) }; Bud(Ic.power, t("Desligar")) { onClose(); Actions.run(hub, "off") } }
                }
            }
            item(key = "cine") { CineCard(hub, if (camera) first else null, onClose) }
            playing?.let { p -> item { PlayingCard(p) { onClose(); PlayerActivity.nowPlaying(hub.app) } } }
            item {
                SliderLine(t("Volume"), volume * 100 / top, 0..100, (100 / top).coerceAtLeast(1), glyph = if (volume == 0) Ic.mute else Ic.volume, requester = if (camera) null else first, bar = 80.dp) { v ->
                    val want = Math.round(v * top / 100f).let { if (it == volume) volume + (if (v * top > volume * 100) 1 else -1) else it }.coerceIn(0, top)
                    runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC, want, 0) }
                    volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
                }
            }
            copied.firstOrNull()?.let { text -> item(key = "colar") { Line(t("Colar"), text.replace(Regex("\\s+"), " ").take(60), Ic.clipboard, onLong = { Clip.forget() }) { onClose(); Actions.run(hub, "paste") } } }
            item { SliderLine(t("Luz quente"), conf.warmth, 0..100, 10, glyph = Ic.sunrise, bar = 80.dp) { v -> hub.store.edit { it.copy(warmth = v) }; if (com.fglauncher.app.system.HelperService.instance == null) Actions.needHelper(hub) } }
            item { SliderLine(t("Escurecer"), conf.dim, 0..90, 10, glyph = Ic.moon, bar = 80.dp) { v -> hub.store.edit { it.copy(dim = v) }; if (com.fglauncher.app.system.HelperService.instance == null) Actions.needHelper(hub) } }
            val tiles = conf.panel.filter { it != "volume" && it != "warm" && it != "dim" }
            itemsIndexed(tiles.chunked(3)) { line, trio ->
                Row(Modifier.padding(top = 6.dp), Arrangement.spacedBy(8.dp)) {
                    trio.forEachIndexed { n, id ->
                        val a = Actions.info(hub, id)
                        val state = when (id) { "sleep" -> ends?.let { t("{0} min", hub.sleep.minutesLeft) }; "listen" -> if (listening) t("Ligado") else null; else -> null }
                        GlyphCard(a.glyph, a.title, state, on = state != null, width = 108.dp, height = 78.dp) { if (id !in STAY) onClose(); Actions.run(hub, id) }
                    }
                }
            }
            if (notices.isNotEmpty()) {
                item { Row(Modifier.fillMaxWidth().padding(start = 8.dp, top = 14.dp, bottom = 2.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) { Txt(t("Notificações"), Type.heading); Bud(Ic.broom, t("Limpar")) { Notices.clear() } } }
                items(notices.take(12), key = { it.key }) { n ->
                    Line(n.title.ifBlank { n.app }, if (conf.noticePrivate && n.fromPhone) n.app else n.text, if (n.fromPhone) Ic.phone else Ic.bell, DateFormat.getTimeInstance(DateFormat.SHORT, I18n.locale).format(Date(n.at)), onLong = { Notices.remove(n.key) }) { if (n.source.isNotEmpty()) { onClose(); hub.apps.launch(n.source) } else Notices.remove(n.key) }
                }
                item { Txt(t("Segure OK para dispensar um aviso"), Type.small, Fg.c.muted, Modifier.padding(start = 8.dp, top = 4.dp)) }
            }
        }
    }
}

/** Blocos que não fecham o painel: dá para apertar várias vezes. */
private val STAY = setOf("sleep", "mute", "volup", "voldown", "theme", "light", "nextphoto", "play", "next", "prev", "wifi", "bluetooth", "clean")

@Composable
fun PlayingCard(p: NowPlaying, onOpen: () -> Unit) {
    val position = rememberPosition(p)
    Column(Modifier.fillMaxWidth().padding(bottom = 6.dp).clip(RoundedCornerShape(20.dp)).background(Fg.c.raised.copy(alpha = 0.6f)), Arrangement.Top) { HaloHost(Modifier.fillMaxWidth()) { Column(Modifier.fillMaxWidth().padding(12.dp), Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(54.dp).clip(RoundedCornerShape(12.dp)).background(Fg.c.line), Alignment.Center) { if (p.art != null) Image(p.art.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) else Icon(Ic.music, 24.dp, Fg.c.accent, true) }
            Column(Modifier.weight(1f)) { Txt(p.title, Type.label, lines = 1, slide = true); if (p.artist.isNotBlank()) Txt(p.artist, Type.small, Fg.c.muted, lines = 1) }
        }
        if (p.duration > 0) Meter(position.toFloat() / p.duration, Modifier.fillMaxWidth())
        Row(Modifier.fillMaxWidth().keepFocus(), Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            Bud(Ic.prev, t("Anterior")) { p.controller.transportControls.skipToPrevious() }
            Bud(if (p.playing) Ic.pause else Ic.play, if (p.playing) t("Pausar") else t("Tocar")) { if (p.playing) p.controller.transportControls.pause() else p.controller.transportControls.play() }
            Bud(Ic.next, t("Próxima")) { p.controller.transportControls.skipToNext() }
            Bud(Ic.openOut, t("Ampliar"), onClick = onOpen)
        }
    } } }
}

@Composable
fun rememberPosition(p: NowPlaying): Long {
    var v by remember(p) { mutableStateOf(p.positionNow()) }
    LaunchedEffect(p) { while (p.playing) { v = p.positionNow(); delay(500) } }
    return v
}

/** O aviso que surge no canto, por cima do que estiver aberto, e some sozinho. */
@Composable
fun NoticeToast(hub: Hub, n: Notice) {
    val conf by hub.store.config.collectAsState()
    FgTheme(conf) {
        val a = remember { Mola(0f, 520f, 0.86f) }
        LaunchedEffect(Unit) { a.to(1f); delay(conf.noticeSeconds * 1000L - 420); a.to(0f) }
        Glass(Modifier.fillMaxWidth().graphicsLayer { alpha = a.value.coerceIn(0f, 1f); translationX = (1 - a.value) * 90.dp.toPx() }, corner = 22.dp) {
            Row(Modifier.padding(16.dp), Arrangement.spacedBy(14.dp)) {
                Icon(if (n.fromPhone) Ic.phone else Ic.bell, 24.dp, Fg.c.accent, true)
                Column {
                    Txt(n.app, Type.small, Fg.c.muted, lines = 1)
                    if (conf.noticePrivate && n.fromPhone) Txt(t("Nova notificação"), Type.label) else { Txt(n.title, Type.label, lines = 1); if (n.text.isNotBlank()) Txt(n.text, Type.text, Fg.c.text.copy(alpha = 0.86f), lines = 3) }
                }
            }
        }
    }
}
