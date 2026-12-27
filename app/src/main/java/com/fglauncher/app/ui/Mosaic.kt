package com.fglauncher.app.ui

import android.media.AudioManager
import android.view.KeyEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.zIndex
import com.fglauncher.app.Hub
import com.fglauncher.app.core.Config
import com.fglauncher.app.core.Panel
import com.fglauncher.app.core.Span
import com.fglauncher.app.core.Spot
import com.fglauncher.app.core.k
import com.fglauncher.app.core.t
import com.fglauncher.app.data.WeatherRepo
import com.fglauncher.app.remote.SoundShare
import com.fglauncher.app.system.Actions
import com.fglauncher.app.system.Space
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.tools.Countdown
import com.fglauncher.app.tools.Sounds
import com.fglauncher.app.ui.kit.Button
import com.fglauncher.app.ui.kit.Glyph
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Icon
import com.fglauncher.app.ui.kit.Line
import com.fglauncher.app.ui.kit.LocalModals
import com.fglauncher.app.ui.kit.Modals
import com.fglauncher.app.ui.kit.Mola
import com.fglauncher.app.ui.kit.Sheet
import com.fglauncher.app.ui.kit.Touch
import com.fglauncher.app.ui.kit.Txt
import com.fglauncher.app.ui.kit.body
import com.fglauncher.app.ui.kit.edge
import com.fglauncher.app.ui.kit.lane
import com.fglauncher.app.ui.kit.pane
import com.fglauncher.app.ui.kit.rememberMola
import com.fglauncher.app.ui.kit.rememberTouch
import com.fglauncher.app.ui.kit.tv

/**
 * O que se está fazendo com o painel: arrumando os blocos ([editing]), levando um deles na mão ([held]) ou mexendo numa barra
 * estreita, que só obedece às setas depois de um OK ([grip]).
 */
internal class Bench {
    var editing by mutableStateOf(false)
    var held by mutableStateOf<String?>(null)
    var grip by mutableStateOf<String?>(null)
    /** Leva o bloco na mão um passo para o lado ou para cima e para baixo. */
    var move: (Int, Int) -> Unit = { _, _ -> }
    /** Muda a barra presa às setas. */
    var pull: (Int) -> Unit = {}
    private var armed = false
    private var swallow = false

    private fun drop(): Boolean { val had = held != null || grip != null; held = null; grip = null; return had }

    /** Voltar solta o que está na mão e, sem nada nela, termina a arrumação. Falso quando o Voltar é para fechar o painel. */
    fun back(): Boolean = drop() || editing.also { editing = false }

    /** As teclas que não são da navegação comum. */
    fun keys(k: KeyEvent, ahead: Int): Boolean {
        val down = k.action == KeyEvent.ACTION_DOWN; val first = down && k.repeatCount == 0; val code = k.keyCode
        if (code in KeyEvent.KEYCODE_VOLUME_UP..KeyEvent.KEYCODE_VOLUME_DOWN || code == KeyEvent.KEYCODE_VOLUME_MUTE) return false
        if (code == KeyEvent.KEYCODE_BACK) {
            // Por cima de outro aplicativo, o Voltar chega aqui; dentro do launcher, a janela pergunta antes por [back].
            if (first) { armed = held == null && grip == null && editing; if (!armed) swallow = drop(); return armed || swallow }
            if (down) return armed || swallow
            if (swallow) { swallow = false; return true }
            if (armed) { armed = false; editing = false; return true }
            return false
        }
        if (held == null && grip == null) return false
        val dx = when (code) { KeyEvent.KEYCODE_DPAD_LEFT -> -ahead; KeyEvent.KEYCODE_DPAD_RIGHT -> ahead; else -> 0 }
        val dy = when (code) { KeyEvent.KEYCODE_DPAD_UP -> -1; KeyEvent.KEYCODE_DPAD_DOWN -> 1; else -> 0 }
        if (down) when {
            dx == 0 && dy == 0 -> if (first) drop()
            held != null -> move(dx, dy)
            dx != 0 -> pull(dx)
            // Para cima e para baixo, a barra é largada e o foco segue.
            else -> { drop(); return false }
        }
        return true
    }
}

/** Uma informação curta sobre o que um bloco faz: ligado, quanto falta, o que toca. */
internal class Note(val text: String, val on: Boolean = true)

@Composable
internal fun noteOf(hub: Hub, id: String, beat: Int): Note? {
    val conf = Fg.conf
    return when (id.removePrefix(Config.TOOL)) {
        "sleep" -> { val ends by hub.sleep.endsAt.collectAsState(); ends?.let { Note(t("{0} min", hub.sleep.minutesLeft)) } }
        "listen" -> { val on by SoundShare.active.collectAsState(); if (on) Note(t("Ligado")) else null }
        "timer" -> { val s by Countdown.state.collectAsState(); remember(beat, s) { val left = s.now() / 1000; if (s.running) Note("%d:%02d".format(left / 60, left % 60)) else null } }
        "sounds" -> { val now by Sounds.playing.collectAsState(); now?.let { Note(t(it.label)) } }
        "mute" -> { val a = remember { hub.app.getSystemService(AudioManager::class.java) }; val off = remember(beat) { a.isStreamMute(AudioManager.STREAM_MUSIC) }; if (off) Note(t("Sem som")) else null }
        "wifi" -> { val on = remember(beat) { hub.tv.read(Space.GLOBAL, "wifi_on") != "0" }; Note(if (on) t("Ligado") else t("Desligado"), on) }
        "bt" -> { val by by hub.blue.sounding.collectAsState(); by?.let { Note(it) } ?: Note(t("OK conecta um fone"), false) }
        "bluetooth" -> { val on = remember(beat) { hub.tv.read(Space.GLOBAL, "bluetooth_on") != "0" }; Note(if (on) t("Ligado") else t("Desligado"), on) }
        "light" -> Note(t(conf.light.label), false)
        else -> null
    }
}

/**
 * A grade: cada bloco no lugar que as regras deram a ele. Os que crescem com o conteúdo esticam só a fileira deles, e uma fileira só de
 * barras ou de blocos largos, que têm o nome ao lado do símbolo, é mais baixa.
 */
@Composable
internal fun Mosaic(spots: List<Spot>, cell: Dp, slim: Dp, gap: Dp, tile: @Composable (Spot) -> Unit) = Layout({ spots.forEach { s -> key(s.id) { Box(Modifier.drift(), propagateMinConstraints = true) { tile(s) } } } }, Modifier.fillMaxWidth()) { all, k ->
    val g = gap.roundToPx(); val h = cell.roundToPx(); val w = ((k.maxWidth - g * (Panel.COLS - 1)) / Panel.COLS).coerceAtLeast(0)
    val tall = IntArray(spots.maxOfOrNull { it.row + it.span.h } ?: 0) { r -> if (spots.any { (it.span == Span.SMALL || it.span == Span.BIG) && r in it.row until it.row + it.span.h }) h else slim.roundToPx() }
    fun wide(n: Int) = if (n == Panel.COLS) k.maxWidth else w * n + g * (n - 1)
    val ready = all.mapIndexed { i, m ->
        val s = spots[i]
        if (s.id in Panel.live) m.measure(Constraints(k.maxWidth, k.maxWidth)).also { tall[s.row] = it.height } else m.measure(Constraints.fixed(wide(s.span.w), (s.row until s.row + s.span.h).sumOf { tall[it] } + g * (s.span.h - 1)))
    }
    val top = IntArray(tall.size + 1); for (r in tall.indices) top[r + 1] = top[r] + tall[r] + if (tall[r] > 0) g else 0
    layout(k.maxWidth, (top.last() - g).coerceAtLeast(0)) { ready.forEachIndexed { i, p -> p.placeRelative((w + g) * spots[i].col, top[spots[i].row]) } }
}

/** Um bloco que mudou de lugar desliza até o novo, nas duas direções. */
@Composable
private fun Modifier.drift(): Modifier {
    val x = remember { Mola(0f, 520f, 0.86f, 0.5f) }; val y = remember { Mola(0f, 520f, 0.86f, 0.5f) }
    val last = remember { floatArrayOf(Float.NaN, 0f) }
    return onPlaced { val p = it.positionInParent(); if (!last[0].isNaN()) { if (last[0] != p.x) x.push(last[0] - p.x); if (last[1] != p.y) y.push(last[1] - p.y) }; last[0] = p.x; last[1] = p.y }.graphicsLayer { translationX = x.value; translationY = y.value }
}

internal val ROUND = 16.dp

/** A placa de um bloco: um fundo só dela, com um brilho leve na beirada, para cada opção ter o seu espaço também sem o foco. */
@Composable
internal fun Modifier.plate(touch: Touch, on: Boolean): Modifier {
    val c = Fg.c
    val back = if (on) lerp(c.raised, c.accent, if (c.dark) 0.22f else 0.16f) else c.raised.copy(alpha = if (c.dark) 0.62f else 0.78f)
    val glass = Fg.conf.glass > 0
    return (if (glass) pane(ROUND, strong = false, heat = touch.heat) else this).edge(ROUND, touch.heat, on, soft = true).body(touch, ROUND, if (glass && !on) Color.Transparent else back)
}

/** O símbolo de um bloco dentro de um círculo, que se enche quando ele está ligado. */
@Composable
private fun Badge(hub: Hub, id: String, size: Dp, on: Boolean, touch: Touch) {
    val c = Fg.c
    val rest = if (on) c.accent else c.text.copy(alpha = if (c.dark) 0.10f else 0.07f)
    Box(Modifier.size(size).drawBehind { drawCircle(lerp(rest, c.onAccent.copy(alpha = 0.16f), touch.heat.value.coerceIn(0f, 1f))) }, Alignment.Center) {
        ActionIcon(hub, id, size * (if (id.startsWith("app:")) 0.86f else 0.60f), if (on) c.onAccent else c.text, touch.heat, c.onAccent)
    }
}

/** O espaço de um bloco pequeno dentro do painel. */
internal val SLOT = (BOARD - INSET * 2 - SEAM * 3) / 4
/** E o de um bloco de meia largura. */
internal val HALF = SLOT * 2 + SEAM

/**
 * O mesmo texto, no mesmo tamanho, a não ser que uma palavra sozinha não caiba na largura: "Bildschirmschoner" num bloco pequeno
 * saía partida ao meio, sem hífen. Só nesse caso a letra encolhe o que falta, e nunca além de [least]. Com [whole], o texto inteiro é que
 * tem de caber numa linha.
 */
@Composable
internal fun fitting(text: String, style: TextStyle, room: Dp, whole: Boolean = false, least: Float = 0.80f): TextStyle {
    val measurer = rememberTextMeasurer(2); val density = androidx.compose.ui.platform.LocalDensity.current
    return remember(text, style, density, room) {
        val wide = (if (whole) listOf(text) else text.split(' ', '-')).maxOfOrNull { w -> measurer.measure(w, style, softWrap = false, maxLines = 1).size.width } ?: 0
        val have = with(density) { room.toPx() }
        if (wide <= have || wide == 0) style else style.copy(fontSize = style.fontSize * (have / wide - 0.005f).coerceAtLeast(least))
    }
}

/** Num bloco, o nome curto basta: o painel já é da TV, e o símbolo diz o resto. */
private val BRIEF = mapOf("tvpicture" to k("Imagem"), "tvsound" to k("Som"))
internal fun blockTitle(hub: Hub, id: String): String = BRIEF[id]?.let { t(it) } ?: Actions.info(hub, id).title

/** Um bloco comum: uma ação, um aplicativo, uma ferramenta. */
@Composable
internal fun Tile(hub: Hub, id: String, span: Span, bench: Bench, note: Note?, requester: FocusRequester?, onLong: () -> Unit, onClick: () -> Unit) {
    val c = Fg.c; val conf = Fg.conf
    val touch = rememberTouch()
    val a = remember(id, conf.names, conf.cameras, conf.macros, conf.fives, conf.language) { Actions.info(hub, id).copy(title = blockTitle(hub, id)) }
    val on = note?.on == true
    val tiny = Type.small.copy(fontSize = Type.small.fontSize * 0.92f, lineHeight = 1.18.em)
    Box(Modifier.fillMaxSize().plate(touch, on || bench.editing).tv(touch, ROUND, fill = true, requester = requester, onLong = onLong, onClick = onClick)) {
        when (span) {
            // O nome começa sempre na mesma altura, com uma linha ou com duas.
            Span.SMALL -> Column(Modifier.fillMaxSize().padding(start = 3.dp, end = 3.dp, top = 9.dp), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
                ActionIcon(hub, id, 22.dp, if (on) c.accent else c.text, touch.heat, c.onAccent)
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Txt(a.title, fitting(a.title, tiny, SLOT - 6.dp), lines = if (on) 1 else 2, align = TextAlign.Center, slide = on && touch.rested, heat = touch.heat, hot = c.onAccent)
                    if (on) Txt(note!!.text, tiny, c.accent, lines = 1, align = TextAlign.Center, heat = touch.heat, hot = c.onAccentSoft)
                }
            }
            Span.BIG -> Column(Modifier.fillMaxSize().padding(12.dp), Arrangement.SpaceBetween) {
                Badge(hub, id, 44.dp, on, touch)
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Txt(a.title, Type.heading.copy(fontSize = Type.label.fontSize * 1.06f, lineHeight = 1.2.em), lines = 2, heat = touch.heat, hot = c.onAccent)
                    Txt(note?.text ?: t(a.hint), tiny, if (on) c.accent else c.muted, lines = 2, heat = touch.heat, hot = c.onAccentSoft)
                }
            }
            else -> Row(Modifier.fillMaxSize().padding(horizontal = 9.dp), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) {
                Badge(hub, id, 32.dp, on, touch)
                Column(Modifier.weight(1f)) {
                    Txt(a.title, Type.small.copy(lineHeight = 1.2.em).let { if (span == Span.WIDE) fitting(a.title, it, HALF - 60.dp) else it }, lines = if (note == null) 2 else 1, slide = note != null && touch.rested, heat = touch.heat, hot = c.onAccent)
                    if (note != null) Txt(note.text, tiny, if (on) c.accent else c.muted, lines = 1, heat = touch.heat, hot = c.onAccentSoft)
                }
            }
        }
        Marks(bench, id, touch)
    }
}

/** Enquanto se arruma: um sinal no canto, e quatro setas em volta do bloco que está na mão. */
@Composable
private fun BoxScope.Marks(bench: Bench, id: String, touch: Touch) {
    val hot = Fg.c.onAccent
    if (bench.held == id) { Icon(Ic.up, 11.dp, hot, true, Modifier.align(Alignment.TopCenter)); Icon(Ic.down, 11.dp, hot, true, Modifier.align(Alignment.BottomCenter)); Icon(Ic.left, 11.dp, hot, true, Modifier.align(Alignment.CenterStart)); Icon(Ic.right, 11.dp, hot, true, Modifier.align(Alignment.CenterEnd)) }
    else if (bench.editing) Icon(Ic.move, 12.dp, Fg.c.muted, modifier = Modifier.align(Alignment.TopEnd).padding(top = 6.dp, end = 6.dp).size(12.dp), heat = touch.heat, hot = hot)
}

/**
 * Uma barra: volume, luz. De ponta a ponta, as setas para os lados mudam na hora. Na metade da largura, ao lado de outro
 * bloco, a seta serve para passar ao vizinho: aí um OK prende a barra às setas, e outro a solta.
 */
@Composable
internal fun Bar(id: String, title: String, glyph: Glyph, value: Int, top: Int, step: Int, span: Span, bench: Bench, requester: FocusRequester?, onLong: () -> Unit, onOk: () -> Unit, onChange: (Int) -> Unit) {
    val c = Fg.c
    val touch = rememberTouch()
    val part = rememberMola(value / top.coerceAtLeast(1).toFloat(), 1400f, 0.9f)
    val gripped = bench.grip == id
    val straight = span == Span.FULL && !bench.editing
    val ahead = if (androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl) -1 else 1
    fun go(by: Int) { val v = (value + by * step).coerceIn(0, top); if (v != value) onChange(v) }
    if (gripped) SideEffect { bench.pull = ::go }
    Box(Modifier.fillMaxSize().plate(touch, bench.editing).then(if (!straight) Modifier else Modifier.onPreviewKeyEvent { e ->
        val k = e.nativeKeyEvent; val dx = when (k.keyCode) { KeyEvent.KEYCODE_DPAD_LEFT -> -ahead; KeyEvent.KEYCODE_DPAD_RIGHT -> ahead; else -> 0 }
        if (dx != 0 && k.action == KeyEvent.ACTION_DOWN) go(dx)
        dx != 0
    }).tv(touch, ROUND, fill = true, requester = requester, onLong = onLong) { if (bench.editing) bench.held = id else if (straight) onOk() else bench.grip = id }) {
        Column(Modifier.fillMaxSize().padding(horizontal = 12.dp), Arrangement.spacedBy(4.dp, Alignment.CenterVertically)) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(7.dp), Alignment.CenterVertically) {
                Icon(glyph, 17.dp, c.accent, heat = touch.heat, hot = c.onAccent)
                // Ao lado de outro bloco, um nome comprido encolhe um pouco para caber. O espaço do valor é sempre o mesmo: o nome não muda de tamanho junto com ele.
                Txt(title, if (span == Span.FULL) Type.small else fitting(title, Type.small, HALF - if (gripped) 108.dp else if (bench.editing) 62.dp else 82.dp, whole = true, least = 0.76f), modifier = Modifier.weight(1f), lines = 1, slide = touch.rested && !gripped, heat = touch.heat, hot = c.onAccent)
                // Enquanto se arruma, o canto é do sinal de mover, e o valor não interessa.
                if (!bench.editing || gripped) Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (gripped) Icon(Ic.left, 12.dp, c.onAccent, true)
                    Txt("$value%", Type.small, c.text, lines = 1, heat = touch.heat, hot = c.onAccent)
                    if (gripped) Icon(Ic.right, 12.dp, c.onAccent, true)
                }
            }
            // O trilho é fino. Com o foco, aparece nele o botão que as setas levam; preso às setas, ele cresce.
            Canvas(Modifier.fillMaxWidth().height(12.dp)) {
                val line = 5.dp.toPx(); val r = CornerRadius(line); val h = touch.heat.value.coerceIn(0f, 1f); val y = (size.height - line) / 2
                val knob = (if (gripped) 6.dp else 5.dp).toPx() * h
                val full = (size.width * part.value).coerceIn(0f, size.width)
                fun flip(from: Float, wide: Float) = if (layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl) size.width - from - wide else from
                drawRoundRect(lerp(if (bench.editing) c.text.copy(alpha = 0.20f) else c.line, c.onAccent.copy(alpha = 0.26f), h), Offset(0f, y), Size(size.width, line), r)
                if (part.value > 0.004f) { val wide = full.coerceIn(minOf(line, size.width), size.width); drawRoundRect(lerp(c.accent, c.onAccent, h), Offset(flip(0f, wide), y), Size(wide, line), r) }
                if (h > 0.02f) { val x = full.coerceIn(knob, maxOf(knob, size.width - knob)); drawCircle(c.onAccent, knob, Offset(flip(x, 0f), size.height / 2)) }
            }
        }
        Marks(bench, id, touch)
    }
}

/** O tempo lá fora. Largo, mostra agora; grande, também a mínima e a máxima; de ponta a ponta, as próximas horas. */
@Composable
internal fun WeatherTile(hub: Hub, span: Span, bench: Bench, requester: FocusRequester?, onLong: () -> Unit, onClick: () -> Unit) {
    val c = Fg.c
    val touch = rememberTouch()
    val w by hub.weather.now.collectAsState()
    val city = Fg.conf.city
    val tiny = Type.small.copy(fontSize = Type.small.fontSize * 0.92f, lineHeight = 1.18.em)
    Box(Modifier.fillMaxSize().semantics { contentDescription = listOfNotNull(t("Previsão do tempo"), w?.let { "${it.temp}°" }).joinToString(", ") }.plate(touch, bench.editing).tv(touch, ROUND, fill = true, requester = requester, onLong = onLong, onClick = onClick)) {
        val now = w
        if (now == null) Row(Modifier.fillMaxSize().padding(horizontal = 11.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Icon(Ic.cloudSun, 24.dp, c.text, heat = touch.heat, hot = c.onAccent)
            Column(Modifier.weight(1f)) { Txt(t("Previsão do tempo"), Type.small.copy(lineHeight = 1.2.em), lines = 1, slide = touch.rested, heat = touch.heat, hot = c.onAccent); Txt(if (city.isEmpty()) t("OK escolhe a cidade") else t("Buscando…"), tiny, c.muted, lines = 1, heat = touch.heat, hot = c.onAccentSoft) }
        } else if (span == Span.BIG) Column(Modifier.fillMaxSize().padding(14.dp), Arrangement.SpaceBetween) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) { Txt("${now.temp}°", Type.hero, lines = 1, heat = touch.heat, hot = c.onAccent); Icon(WeatherRepo.glyph(now.code, now.day), 38.dp, c.accent, true, heat = touch.heat, hot = c.onAccent) }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) { Txt(t(WeatherRepo.words(now.code)), Type.small, lines = 1, heat = touch.heat, hot = c.onAccent); Txt(t("Mínima {0}°, máxima {1}°", now.min, now.max), tiny, c.muted, lines = 2, heat = touch.heat, hot = c.onAccentSoft) }
        } else if (span == Span.WIDE) Row(Modifier.fillMaxSize().padding(horizontal = 12.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Icon(WeatherRepo.glyph(now.code, now.day), 28.dp, c.accent, true, heat = touch.heat, hot = c.onAccent)
            Column(Modifier.weight(1f)) { Txt("${now.temp}°", Type.heading.copy(lineHeight = 1.1.em), lines = 1, heat = touch.heat, hot = c.onAccent); Txt(t(WeatherRepo.words(now.code)), tiny, c.muted, lines = 1, slide = touch.rested, heat = touch.heat, hot = c.onAccentSoft) }
        } else Row(Modifier.fillMaxSize().padding(horizontal = 13.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Icon(WeatherRepo.glyph(now.code, now.day), 28.dp, c.accent, true, heat = touch.heat, hot = c.onAccent)
            Txt("${now.temp}°", Type.title, lines = 1, heat = touch.heat, hot = c.onAccent)
            run { Spacer(Modifier.weight(1f)); now.hours.filterIndexed { i, _ -> i % 2 == 1 }.take(4).forEach { h -> Column(Modifier.width(38.dp), Arrangement.spacedBy(1.dp), Alignment.CenterHorizontally) { Txt("${h.hour}h", tiny, c.muted, lines = 1, heat = touch.heat, hot = c.onAccentSoft); Icon(WeatherRepo.glyph(h.code, h.hour in 6..17), 16.dp, c.text, heat = touch.heat, hot = c.onAccent); Txt("${h.temp}°", tiny, lines = 1, heat = touch.heat, hot = c.onAccent) } } }
        }
        Marks(bench, "weather", touch)
    }
}

/** O lugar guardado de um bloco que só aparece quando tem algo para mostrar. É o que se vê dele enquanto se arruma o painel. */
@Composable
internal fun Placeholder(id: String, bench: Bench, requester: FocusRequester?, onLong: () -> Unit) {
    val c = Fg.c
    val touch = rememberTouch()
    val (title, text, glyph) = if (id == "playing") Triple(t("Tocando agora"), t("Aparece quando há música ou vídeo"), Ic.music) else Triple(t("Notificações"), t("Aparecem quando chegam"), Ic.bell)
    Box(Modifier.fillMaxWidth().height(50.dp).plate(touch, true).tv(touch, ROUND, fill = true, requester = requester, onLong = onLong) { bench.held = id }) {
        Row(Modifier.fillMaxSize().padding(horizontal = 14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Icon(glyph, 22.dp, c.accent, heat = touch.heat, hot = c.onAccent)
            Column { Txt(title, Type.small, lines = 1, heat = touch.heat, hot = c.onAccent); Txt(text, Type.small.copy(fontSize = Type.small.fontSize * 0.92f), c.muted, lines = 1, heat = touch.heat, hot = c.onAccentSoft) }
        }
        Marks(bench, id, touch)
    }
}

/** Segue o bloco que está na mão: por baixo dos outros ele sumiria, e fora da vista ninguém saberia onde ele está. */
@Composable
internal fun Modifier.followed(held: Boolean, spot: Spot): Modifier {
    val view = remember { BringIntoViewRequester() }
    LaunchedEffect(held, spot) { if (!held) return@LaunchedEffect; repeat(2) { withFrameNanos { } }; view.bringIntoView() }
    return (if (held) zIndex(1f) else this).bringIntoViewRequester(view)
}

/** O menu de segurar OK num bloco: mudar de lugar, de tamanho, tirar ou pôr outro. */
internal fun Modals.tileMenu(hub: Hub, id: String, bench: Bench) = open { close ->
    val a = remember(id) { Actions.info(hub, id) }
    val now = Panel.sizeOf(id, Fg.conf.panelSizes)
    val modals = LocalModals.current
    Sheet(a.title, glyph = a.glyph, width = 430.dp) {
        Line(t("Mover"), t("As setas levam, OK solta"), Ic.move) { close(); bench.editing = true; bench.held = id }
        val sizes = Panel.sizes(id)
        if (sizes.size > 1) Row(Modifier.padding(vertical = 6.dp).lane(), Arrangement.spacedBy(10.dp)) { sizes.forEach { s -> SizeCard(s, s == now, Modifier.weight(1f)) { hub.store.edit { c -> c.copy(panelSizes = if (s == Panel.usual(id)) c.panelSizes - id else c.panelSizes + (id to s.name)) } } } }
        Line(t("Pôr outro bloco"), glyph = Ic.plus) { close(); modals.addTile(hub) }
        if (Fg.conf.panel.size > 1) Line(t("Tirar do painel"), glyph = Ic.trash) { close(); hub.store.edit { it.copy(panel = it.panel - id, panelSizes = it.panelSizes - id) } }
    }
}

/** Escolhe o que pôr no painel. O novo entra antes dos avisos, que ficam sempre no fim da tela de quem não os mudou de lugar. */
internal fun Modals.addTile(hub: Hub) = open { close ->
    val conf = Fg.conf
    ActionPicker(hub, close, title = t("O que pôr no painel?"), blocks = Panel.own.filter { it !in conf.panel }) { id ->
        hub.store.edit { c -> if (id in c.panel) c else c.copy(panel = if (c.panel.lastOrNull() == "notices") c.panel.dropLast(1) + id + "notices" else c.panel + id) }
    }
}

/** Um tamanho, desenhado: a grade de quatro colunas com o espaço que o bloco vai ocupar. */
@Composable
private fun SizeCard(s: Span, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val c = Fg.c
    val touch = rememberTouch()
    Column(modifier.plate(touch, on).tv(touch, ROUND, fill = true, onClick = onClick).padding(horizontal = 12.dp, vertical = 11.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
        Canvas(Modifier.size(64.dp, 30.dp)) {
            val g = 3.dp.toPx(); val w = (size.width - 3 * g) / 4; val h = (size.height - g) / 2; val r = CornerRadius(3.dp.toPx()); val hot = touch.heat.value.coerceIn(0f, 1f)
            for (y in 0..1) for (x in 0..3) drawRoundRect(lerp(c.line, c.onAccent.copy(alpha = 0.25f), hot), Offset(x * (w + g), y * (h + g)), Size(w, h), r)
            drawRoundRect(lerp(c.accent, c.onAccent, hot), Offset.Zero, Size(w * s.w + g * (s.w - 1), h * s.h + g * (s.h - 1)), r)
        }
        Txt(t(s.label), Type.small, if (on) c.accent else c.text, lines = 1, align = TextAlign.Center, heat = touch.heat, hot = c.onAccent)
    }
}
