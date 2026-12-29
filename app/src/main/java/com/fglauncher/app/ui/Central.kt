package com.fglauncher.app.ui

import android.media.AudioManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.key.onPreviewKeyEvent
import com.fglauncher.app.core.Panel
import com.fglauncher.app.ui.kit.LocalEntry
import com.fglauncher.app.ui.kit.LocalModals
import com.fglauncher.app.ui.kit.Stage
import com.fglauncher.app.ui.kit.confirm
import com.fglauncher.app.ui.kit.edge
import com.fglauncher.app.ui.kit.lane
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.fglauncher.app.Hub
import com.fglauncher.app.Place
import com.fglauncher.app.core.I18n
import com.fglauncher.app.core.k
import com.fglauncher.app.core.t
import com.fglauncher.app.system.Actions
import com.fglauncher.app.system.Clip
import com.fglauncher.app.system.Notice
import com.fglauncher.app.system.Notices
import com.fglauncher.app.system.NowPlaying
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.FgTheme
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.kit.Bud
import com.fglauncher.app.ui.kit.Glass
import com.fglauncher.app.ui.kit.HaloHost
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Icon
import com.fglauncher.app.ui.kit.Line
import com.fglauncher.app.ui.kit.Meter
import com.fglauncher.app.ui.kit.Mola
import com.fglauncher.app.ui.kit.Txt
import com.fglauncher.app.ui.kit.keepFocus
import com.fglauncher.app.ui.kit.lamp
import com.fglauncher.app.ui.kit.steady
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Date

/**
 * O painel rápido. Abre com um botão, dentro do launcher ou flutuando sobre qualquer aplicativo, e traz só o que se usa no
 * meio de um filme: som, luz, o que está tocando, avisos e os blocos que a pessoa escolher, do tamanho que ela quiser.
 * @param arrange já abre com os blocos soltos, para arrumar.
 */
@Composable
fun CentralPanel(hub: Hub, floating: Boolean, onClose: () -> Unit, arrange: Boolean = false, onPlace: (Place) -> Unit = { Actions.show(hub, it) }) {
    val conf = hub.store.steady()
    if (!floating) return Board(hub, onClose, onPlace, arrange)
    FgTheme(conf) {
        androidx.compose.runtime.CompositionLocalProvider(LocalLayoutDirection provides if (I18n.rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
            // Por cima de outro aplicativo não há tela nossa embaixo: as janelas do painel, como o menu de um bloco, moram nele.
            Stage(Modifier.background(Fg.c.deep.copy(alpha = 0.35f))) { Box(Modifier.fillMaxSize(), Alignment.TopEnd) { Board(hub, onClose, onPlace, arrange) } }
        }
    }
}

/** Traz o item em foco para dentro com uma folga, para ele nunca ficar colado na beirada nem cortado por ela. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private class Leeway(private val room: Float, private val foot: Float) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = when {
        offset < room -> offset - room
        offset + size > containerSize - foot -> minOf(offset + size - containerSize + foot, offset - room)
        else -> 0f
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun Board(hub: Hub, onClose: () -> Unit, onPlace: (Place) -> Unit, arrange: Boolean) {
    val conf = Fg.conf; val c = Fg.c; val lamp = hub.store.lamp()
    val modals = LocalModals.current
    val audio = remember { hub.app.getSystemService(AudioManager::class.java) }
    val top = remember { audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
    var volume by remember { mutableIntStateOf(audio.getStreamVolume(AudioManager.STREAM_MUSIC)) }
    val playing by Notices.playing.collectAsState()
    val notices by Notices.all.collectAsState()
    val net by hub.net.now.collectAsState()
    val copied by Clip.all.collectAsState()
    val bench = remember { Bench().also { it.editing = arrange } }
    val first = remember { FocusRequester() }
    val x = remember { Mola(1f, 520f, 0.92f) }
    val hinting = remember { conf.panelOpens < LESSONS }
    // A conta das vezes em que ele se abriu é feita na saída: no meio, ela redesenhava o painel inteiro na hora em que se aperta o primeiro botão.
    DisposableEffect(Unit) {
        val since = android.os.SystemClock.uptimeMillis()
        onDispose { if (hinting && android.os.SystemClock.uptimeMillis() - since > 2_500) hub.store.edit { it.copy(panelOpens = it.panelOpens + 1) } }
    }
    // Com a câmera do celular numa janela, é nela que se veio mexer.
    val camera = remember { hub.cine.state.value.where == CineWhere.FLOAT && hub.cine.state.value.phone != null }
    // Com a tela ampliada, o caminho de volta é a primeira coisa do painel.
    val zoomed = com.fglauncher.app.system.HelperService.instance?.zoom?.on == true && !bench.editing
    val room = with(LocalDensity.current) { (BOARD + 22.dp).roundToPx() }
    DisposableEffect(Unit) { CineWindows.beside.value = room; onDispose { CineWindows.beside.value = 0 } }
    LaunchedEffect(Unit) { x.to(0f); repeat(12) { if (runCatching { first.requestFocus() }.isSuccess) return@LaunchedEffect; delay(24) } }
    // O que muda sem avisar, como o volume no botão do controle ou o Wi-Fi, é conferido a cada segundo, mas nunca enquanto se anda pelo painel.
    var beat by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(1_000); while (com.fglauncher.app.system.Fluid.busy(500)) delay(150); volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC); beat++ } }
    LocalEntry.current?.let { e -> DisposableEffect(e) { e.back = bench::back; onDispose { e.back = null } } }

    fun shown(id: String) = when (id) { "playing" -> bench.editing || playing != null; "notices" -> bench.editing || notices.isNotEmpty(); else -> bench.editing || hub.device.offers(id) }
    val items = conf.panel.filter(::shown).let { if (com.fglauncher.app.ui.kit.Cut.on("rolagem")) it.take(9) else it }
    val spots = remember(items, conf.panelSizes) { Panel.place(items.map { it to Panel.sizeOf(it, conf.panelSizes) }) }
    bench.move = { dx, dy -> bench.held?.let { id -> hub.store.edit { k -> val all = k.panel.filter(::shown); k.copy(panel = Panel.step(all, Panel.place(all.map { it to Panel.sizeOf(it, k.panelSizes) }), id, dx, dy) + (k.panel - all.toSet())) } } }
    // Quem pediu o volume, por um botão, já o encontra em foco; quem só abriu o painel começa pelo primeiro bloco.
    val aim = remember { Actions.aim.also { Actions.aim = null } }
    val start = spots.firstOrNull { it.id == aim }?.id ?: spots.firstOrNull { it.id !in Panel.live || bench.editing }?.id
    // O painel não cresce com os blocos: o que se usa menos fica embaixo, a um toque de seta.
    val tall = if (bench.editing) Dp.Unspecified else (if (spots.any { it.id in Panel.live }) 470.dp else 412.dp) * LocalDensity.current.fontScale.coerceIn(1f, 1.15f)
    val ahead = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
    fun loud(v: Int) {
        val want = Math.round(v * top / 100f).let { if (it == volume) volume + (if (v * top > volume * 100) 1 else -1) else it }.coerceIn(0, top)
        runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC, want, 0) }
        volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
    }
    fun light(change: (com.fglauncher.app.core.Config) -> com.fglauncher.app.core.Config) { hub.store.edit(change); if (com.fglauncher.app.system.HelperService.instance == null) Actions.needHelper(hub) }

    // Flutua no canto de cima e tem a altura do que há nele: só vai de ponta a ponta quando a pessoa pôs blocos para isso.
    val snug = com.fglauncher.app.ui.kit.Cut.on("bloco")
    val slide: androidx.compose.ui.graphics.GraphicsLayerScope.() -> Unit = { translationX = ahead * x.value * (BOARD + 30.dp).toPx(); alpha = (1.35f - x.value).coerceIn(0f, 1f); if (snug) clip = true; if (com.fglauncher.app.ui.kit.Cut.on("folha") && x.value == 0f) compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
    Glass((if (snug) Modifier.graphicsLayer(slide) else Modifier).padding(vertical = 18.dp, horizontal = 22.dp).occupies("painel").width(BOARD).heightIn(max = tall).then(if (snug) Modifier else Modifier.graphicsLayer(slide)).onPreviewKeyEvent { bench.keys(it.nativeKeyEvent, ahead) }, corner = 26.dp) {
        Column(Modifier.fillMaxWidth().keepFocus()) {
            var above by remember { mutableStateOf(false) }
            val seat = c.raised.copy(alpha = if (c.dark) 0.85f else 0.95f)
            Row(Modifier.padding(start = INSET + 6.dp, end = INSET, top = 13.dp, bottom = 8.dp).heightIn(min = 46.dp).onFocusChanged { above = it.hasFocus }.lane(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    // O dia e a rede em cima, pequenos, e a hora logo abaixo, como quem olha de relance.
                    if (bench.editing && !above) t("Arrumar o painel").let { Txt(it, fitting(it, Type.heading, BOARD - INSET * 2 - 134.dp, whole = true, least = 0.72f), lines = 1) }
                    val hint = when { bench.held != null -> t("Setas para mover, OK para soltar"); bench.grip != null -> t("Setas mudam, OK termina"); bench.editing -> if (above) "" else t("OK pega. Segure OK para o tamanho"); else -> null }
                    Txt(hint ?: listOf(rememberDay(), net.label.ifEmpty { t("Sem internet") }).joinToString("  ·  "), Type.small, if (bench.held != null || bench.grip != null) c.accent else c.muted, lines = if (bench.editing) 2 else 1)
                    if (!bench.editing) Txt(rememberClock().first, Type.title, lines = 1)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    if (bench.editing) {
                        Bud(Ic.plus, t("Pôr outro bloco"), tall = 36.dp, back = seat) { modals.addTile(hub) }
                        Bud(Ic.undo, t("Como veio de fábrica"), tall = 36.dp, back = seat) { modals.confirm(t("Voltar ao painel de fábrica?"), t("Os blocos que você pôs, tirou ou mudou de tamanho voltam ao começo."), t("Voltar ao de fábrica")) { hub.store.edit { it.copy(panel = com.fglauncher.app.core.Config.defaultPanel, panelSizes = emptyMap()) } } }
                        Bud(Ic.check, t("Pronto"), on = true, tall = 36.dp, back = seat) { bench.editing = false }
                    } else {
                        Bud(Ic.pencil, t("Arrumar"), tall = 36.dp, back = seat) { bench.editing = true }
                        Bud(Ic.gear, t("Ajustes"), tall = 36.dp, back = seat) { onClose(); onPlace(Place.SETTINGS) }
                    }
                }
            }
            val scroll = rememberScrollState()
            val spec = with(LocalDensity.current) { val r = 12.dp.toPx(); remember(r) { Leeway(r, r * 3) } }
            androidx.compose.runtime.CompositionLocalProvider(LocalBringIntoViewSpec provides spec) { Box(Modifier.weight(1f, fill = false)) {
                Column(Modifier.fillMaxWidth().verticalScroll(scroll).padding(start = INSET, end = INSET, top = 2.dp, bottom = INSET), Arrangement.spacedBy(SEAM)) {
                    if (!bench.editing) CineCard(hub, if (camera && !zoomed) first else null, onClose)
                    com.fglauncher.app.system.HelperService.instance?.zoom?.let { z -> if (z.on && !bench.editing) Line(t("Tela ampliada"), t("Mover a imagem, mudar o tamanho ou desligar"), Ic.zoomIn, times(z.size), requester = first) { onClose(); Actions.run(hub, "zoom") } }
                    if (!bench.editing) copied.firstOrNull()?.let { text -> Line(t("Colar"), text.replace(Regex("\\s+"), " ").take(60), Ic.clipboard, onLong = { Clip.forget() }) { onClose(); Actions.run(hub, "paste") } }
                    // Com a letra maior, o bloco cresce junto, e o nome continua cabendo em duas linhas.
                    val big = LocalDensity.current.fontScale.coerceAtLeast(1f)
                    Mosaic(spots, (37f + 27f * big).dp, (30f + 20f * big).dp, SEAM) { s ->
                        val id = s.id; val at = if (id == start && !camera && !zoomed) first else null
                        val menu = { modals.tileMenu(hub, id, bench) }
                        Box(Modifier.followed(bench.held == id, s), propagateMinConstraints = true) { when (id) {
                            "volume" -> Bar(id, t("Volume"), if (volume == 0) Ic.mute else Ic.volume, volume * 100 / top, 100, (100 / top).coerceAtLeast(1), s.span, bench, at, menu, { runCatching { audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_TOGGLE_MUTE, 0) }; volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC) }, ::loud)
                            "warm" -> Bar(id, t("Luz quente"), Ic.sunrise, lamp.warmth, 100, 10, s.span, bench, at, menu, { light { it.copy(warmth = if (it.warmth > 0) 0 else 45) } }) { v -> light { it.copy(warmth = v) } }
                            "dim" -> Bar(id, t("Escurecer"), Ic.moon, lamp.dim, 90, 10, s.span, bench, at, menu, { light { it.copy(dim = if (it.dim > 0) 0 else 35) } }) { v -> light { it.copy(dim = v) } }
                            "weather" -> WeatherTile(hub, s.span, bench, at, menu) { if (bench.editing) bench.held = id else { onClose(); Actions.run(hub, "weather") } }
                            "playing" -> { val p = playing; if (bench.editing || p == null) Placeholder(id, bench, at, menu) else PlayingCard(p) { onClose(); PlayerActivity.nowPlaying(hub.app) } }
                            "notices" -> if (bench.editing) Placeholder(id, bench, at, menu) else NoticeList(hub, notices, onClose)
                            "bt" -> Tile(hub, id, s.span, bench, noteOf(hub, id, beat), at, menu) { if (bench.editing) bench.held = id else modals.open { close -> com.fglauncher.app.ui.settings.BluetoothSheet(hub, close, away = onClose) } }
                            else -> Tile(hub, id, s.span, bench, noteOf(hub, id, beat), at, menu) { if (bench.editing) bench.held = id else { if (id !in STAY) onClose(); Actions.run(hub, id) } }
                        } }
                    }
                    // A dica sai de cena depois das primeiras vezes: quem já sabe não precisa dela, e o painel fica mais limpo.
                    if (!bench.editing && hinting) Txt(t("Segure OK num bloco para mudar o tamanho ou o lugar"), Type.small.copy(fontSize = Type.small.fontSize * 0.92f), c.muted, Modifier.fillMaxWidth().padding(top = 2.dp), align = androidx.compose.ui.text.style.TextAlign.Center)
                }
                // O que continua embaixo some aos poucos: um bloco cortado ao meio parecia defeito.
                val more by remember { derivedStateOf { scroll.canScrollForward } }
                if (more && conf.glass == 0) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(34.dp).background(Brush.verticalGradient(listOf(c.surface.copy(alpha = 0f), c.surface))), Alignment.BottomCenter) { Icon(Ic.down, 14.dp, c.muted) }
            } }
            // No vidro não há como esmaecer: uma seta, numa faixa só dela, diz que há mais.
            if (conf.glass > 0 && scroll.maxValue in 1 until Int.MAX_VALUE) Box(Modifier.fillMaxWidth().height(15.dp), Alignment.TopCenter) { val more by remember { derivedStateOf { scroll.canScrollForward } }; if (more) Icon(Ic.down, 13.dp, c.muted) }
        }
    }
}

/**
 * Uma janela do launcher por cima de um jogo ou de um aplicativo, sem o painel: abre já com [content] e some junto com ela.
 */
@Composable
fun FloatingSheet(hub: Hub, onClose: () -> Unit, content: @Composable (close: () -> Unit) -> Unit) {
    val conf by hub.store.config.collectAsState()
    FgTheme(conf) {
        androidx.compose.runtime.CompositionLocalProvider(LocalLayoutDirection provides if (I18n.rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
            Stage(Modifier.background(Fg.c.deep.copy(alpha = 0.35f))) {
                val modals = LocalModals.current; val open = remember { booleanArrayOf(false) }
                LaunchedEffect(Unit) { modals.open { close -> content(close) }; open[0] = true }
                LaunchedEffect(modals.stack.size) { if (open[0] && modals.stack.isEmpty()) onClose() }
            }
        }
    }
}

/** A largura do painel, a margem de dentro e o vão entre os blocos. */
internal val BOARD = 336.dp
internal val INSET = 12.dp
internal val SEAM = 6.dp
/** Quantas vezes o painel se abre com a dica de segurar OK à mostra. */
private const val LESSONS = 6

/** Os avisos, num quadro só deles. */
@Composable
private fun NoticeList(hub: Hub, notices: List<Notice>, onClose: () -> Unit) {
    val conf = Fg.conf; val modals = com.fglauncher.app.ui.kit.LocalModals.current
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(ROUND)).background(Fg.c.raised.copy(alpha = 0.34f)).edge(ROUND, soft = true).padding(horizontal = 4.dp, vertical = 6.dp), Arrangement.spacedBy(2.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 2.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) { Txt(t("Notificações"), Type.label); Bud(Ic.broom, t("Limpar")) { Notices.clear() } }
        notices.take(12).forEach { n -> androidx.compose.runtime.key(n.key) {
            Line(n.title.ifBlank { n.app }, if (conf.noticePrivate && n.fromPhone) n.app else n.text, if (n.fromPhone) Ic.phone else Ic.bell, DateFormat.getTimeInstance(DateFormat.SHORT, I18n.locale).format(Date(n.at)), onLong = { if (n.source.isEmpty()) Notices.remove(n.key) else modals.open { close -> NoticeMenu(hub, n, close) } }) { if (n.source.isNotEmpty()) { onClose(); hub.apps.launch(n.source) } else Notices.remove(n.key) }
        } }
        Txt(t("Segure OK num aviso para dispensar ou silenciar o aplicativo"), Type.small, Fg.c.muted, Modifier.padding(start = 12.dp, top = 2.dp))
    }
}

@Composable
private fun NoticeMenu(hub: Hub, n: Notice, close: () -> Unit) = com.fglauncher.app.ui.kit.Sheet(n.app, n.title.takeIf { it != n.app }) {
    Line(t("Dispensar este aviso"), glyph = Ic.broom) { close(); Notices.remove(n.key) }
    Line(t("Não mostrar mais avisos deste aplicativo"), t("Dá para voltar atrás em Ajustes, Avisos"), Ic.bellOff) { close(); hub.store.edit { it.copy(noticeApps = it.noticeApps + (n.source to false)) }; Notices.review(hub) }
}

/** Os aplicativos que já tentaram avisar, cada um com a sua chave. Os internos da TV vêm desligados. */
@Composable
fun NoticeApps(hub: Hub, close: () -> Unit) {
    val conf = Fg.conf
    val list = remember(conf.noticeSeen) { conf.noticeSeen.map { p -> Triple(p, hub.apps.labelOf(p), com.fglauncher.app.system.Quiet.sort(hub.app, p, hub.apps.labelOf(p))) }.sortedWith(compareBy({ com.fglauncher.app.system.Quiet.inner(it.first, it.third) }, { it.second.lowercase() })) }
    com.fglauncher.app.ui.settings.Tall(t("Quem pode avisar"), if (list.isEmpty()) t("Nenhum aplicativo da TV avisou nada ainda. Os que avisarem aparecem aqui.") else t("Os aplicativos internos da TV, que rodam no fundo, vêm calados. OK muda."), foot = { com.fglauncher.app.ui.kit.Button(t("Fechar")) { close() } }) {
        items(list.size, key = { list[it].first }) { i -> val (p, label, s) = list[i]; val on = com.fglauncher.app.system.Quiet.speaks(p, conf.noticeApps, s)
            Line(label, if (com.fglauncher.app.system.Quiet.inner(p, s)) t("Interno da TV") else null, if (on) Ic.bell else Ic.bellOff, on = on) { hub.store.edit { it.copy(noticeApps = it.noticeApps + (p to !on)) }; Notices.review(hub) } }
    }
}

/** Blocos que não fecham o painel: dá para apertar várias vezes. */
private val STAY = setOf("sleep", "mute", "volup", "voldown", "theme", "light", "nextphoto", "play", "next", "prev", "wifi", "bluetooth", "clean")

@Composable
fun PlayingCard(p: NowPlaying, onOpen: () -> Unit) {
    val position = rememberPosition(p)
    Column(Modifier.fillMaxWidth().edge(ROUND, soft = true).clip(RoundedCornerShape(ROUND)).background(Fg.c.raised.copy(alpha = 0.6f)), Arrangement.Top) { HaloHost(Modifier.fillMaxWidth()) { Column(Modifier.fillMaxWidth().padding(12.dp), Arrangement.spacedBy(10.dp)) {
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
fun NoticeToast(hub: Hub, n: Notice, slim: Boolean = false) {
    val conf by hub.store.config.collectAsState()
    FgTheme(conf) {
        val a = remember { Mola(0f, 520f, 0.86f) }
        LaunchedEffect(Unit) { a.to(1f); delay(conf.noticeSeconds * 1000L - 420); a.to(0f) }
        // No launcher, uma faixa baixa, em duas linhas; por cima de um filme, o quadro de sempre.
        if (slim) Glass(Modifier.fillMaxWidth().graphicsLayer { alpha = a.value.coerceIn(0f, 1f); translationY = (a.value - 1) * 40.dp.toPx() }, corner = 20.dp) {
            Row(Modifier.padding(horizontal = 14.dp, vertical = 9.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Icon(if (n.fromPhone) Ic.phone else Ic.bell, 20.dp, Fg.c.accent, true)
                val secret = conf.noticePrivate && n.fromPhone
                Column { Txt(if (secret || n.title.isBlank()) n.app else n.title, Type.label, lines = 1); Txt(if (secret) t("Nova notificação") else n.text.ifBlank { n.app }, Type.small, Fg.c.muted, lines = 1) }
            }
        }
        else Glass(Modifier.fillMaxWidth().graphicsLayer { alpha = a.value.coerceIn(0f, 1f); translationX = (1 - a.value) * 90.dp.toPx() }, corner = 22.dp) {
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
