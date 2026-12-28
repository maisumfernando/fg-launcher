package com.fglauncher.app.ui.kit

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.fglauncher.app.Hub
import com.fglauncher.app.UiEvent
import com.fglauncher.app.core.Motion
import com.fglauncher.app.core.QrMatrix
import com.fglauncher.app.core.Store
import com.fglauncher.app.core.t
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Sombra leve nos textos que ficam direto sobre foto ou vídeo. */
val LocalShade = compositionLocalOf<Shadow?> { null }

/** O que está sobre uma cor cheia, e não sobre a foto: ali a letra dispensa contorno e sombra. */
@Composable
fun Solid(content: @Composable () -> Unit) = CompositionLocalProvider(LocalShade provides null, content = content)

/**
 * Um texto. Quando acompanha um item do controle, [heat] leva a cor de [color] a [hot] só na hora de desenhar, sem refazer
 * a tela.
 */
@Composable
fun Txt(text: String, style: TextStyle = Type.text, color: Color = Fg.c.text, modifier: Modifier = Modifier, lines: Int = Int.MAX_VALUE, align: TextAlign? = null, slide: Boolean = false, heat: Mola? = null, hot: Color = color) {
    // Sobre foto, vídeo ou vidro bem transparente, o tom apagado some: ali ele chega mais perto do texto principal.
    val shade = LocalShade.current
    val tone = if (color == Fg.c.accent && shade == null && Fg.conf.glass > 0) Tone.bright(Fg.c, Fg.conf.glass / 100f) else if (color != Fg.c.muted) color else if (shade != null) lerp(color, Fg.c.text, 0.62f) else if (Fg.conf.glass > 0) Tone.soft(Fg.c, Fg.conf.glass / 100f) else color
    val over = shade?.takeIf { kotlin.math.abs(it.color.luminance() - tone.luminance()) > 0.12f }
    // A cor da letra sobre o realce só existe com o realce cheio por baixo. Ali não há foto atrás da letra: o contorno e a sombra
    // saem de cena junto com a chegada dele. O nome de um cartão continua sobre a foto, em foco ou não, e continua com os dois.
    val covered = heat?.takeIf { over != null && hot.copy(alpha = 1f) == Fg.c.onAccent }
    val laid = remember { mutableStateOf<TextLayoutResult?>(null) }
    BasicText(
        text, modifier.then(if (slide) Modifier.basicMarquee(iterations = 3, initialDelayMillis = 300) else Modifier).then(if (over != null) Modifier.drawBehind { lift(laid.value, over, covered) } else Modifier),
        style.copy(color = tone, textAlign = align ?: style.textAlign, shadow = style.shadow ?: over.takeIf { covered == null }),
        onTextLayout = if (over != null) { r -> laid.value = r } else null,
        maxLines = lines, overflow = if (slide) TextOverflow.Clip else TextOverflow.Ellipsis,
        color = if (heat == null) null else ColorProducer { lerp(tone, hot, heat.value.coerceIn(0f, 1f)) },
    )
}

/**
 * Separa a letra de uma foto clara ou cheia de detalhes: um contorno largo e macio da cor oposta, por baixo dela. Só a sombra
 * da letra, que é fina, não bastava sobre neve, areia ou um céu claro.
 * @param covered o realce que cobre a foto atrás da letra: quanto mais dele chegou, menos se desenha aqui. Nesse caso a sombra
 * fina também sai daqui, porque a do estilo do texto não sabe sumir aos poucos.
 */
private fun DrawScope.lift(text: TextLayoutResult?, shade: Shadow, covered: Mola? = null) {
    if (text == null) return
    // Some um pouco antes de a letra terminar de trocar de cor: no meio do caminho ela tem o tom do próprio contorno.
    val seen = if (covered == null) 1f else (1f - covered.value / 0.7f).coerceIn(0f, 1f)
    if (seen < 0.02f) return
    val type = text.layoutInput.style.fontSize
    val wide = (type.toPx() * 0.33f).coerceIn(3.dp.toPx(), 9.dp.toPx())
    // Letra grande já se lê sozinha: nela, o contorno é só um sopro.
    val big = ((type.value - 20f) / 50f).coerceIn(0f, 1f)
    drawText(text, shade.color.copy(alpha = (0.30f - 0.22f * big) * seen), shadow = Shadow(shade.color.copy(alpha = (1f - 0.62f * big) * seen), blurRadius = wide * 2.2f), drawStyle = Stroke(wide * (1f - 0.35f * big), join = StrokeJoin.Round))
    if (covered != null) drawText(text, shade.color.copy(alpha = seen), shadow = Shadow(shade.color.copy(alpha = seen), shade.offset, shade.blurRadius), drawStyle = Fill)
}

/** Um texto com mais de uma cor. */
@Composable
fun Txt(text: AnnotatedString, style: TextStyle, modifier: Modifier = Modifier, color: Color = Fg.c.text) {
    val over = LocalShade.current?.takeIf { kotlin.math.abs(it.color.luminance() - color.luminance()) > 0.12f }
    // O contorno é o do texto sem as cores dele: a cor de um trecho vale mais que a do contorno, e os minutos ganhavam uma borda grossa da própria cor.
    val measurer = rememberTextMeasurer(1)
    val plain = if (over != null) remember(text.text, style) { measurer.measure(text.text, style, softWrap = false) } else null
    BasicText(text, if (over != null) modifier.drawBehind { lift(plain, over) } else modifier, style.copy(color = color, shadow = style.shadow ?: over), softWrap = false)
}

@Composable
fun Icon(glyph: Glyph, size: Dp = 22.dp, tint: Color = Fg.c.text, solid: Boolean = false, modifier: Modifier = Modifier, heat: Mola? = null, hot: Color = tint) {
    Canvas(modifier.size(size)) {
        val k = heat?.value?.coerceIn(0f, 1f) ?: 0f
        scale(this.size.width / 256f, this.size.height / 256f, androidx.compose.ui.geometry.Offset.Zero) { drawPath(if (solid || k > 0.5f) glyph.filled else glyph.outline, lerp(tint, hot, k)) }
    }
}

/** Mola para o que muda raramente: aqui o valor passa pela composição. O que segue o foco usa [Touch.heat]. */
@Composable
fun ease(target: Float, stiff: Float = 420f, damping: Float = 0.9f): Float = rememberMola(target, stiff, damping).value

@Composable
fun tint(target: Color): Color { val v by animateColorAsState(target, tween(if (Fg.conf.motion == Motion.REDUCED) 0 else 140), label = "cor"); return v }

/** O corpo de um item apertável: afunda ao toque, e o fundo dele dá lugar ao realce que chega por baixo. */
fun Modifier.body(touch: Touch, corner: Dp, back: Color, enabled: Boolean = true, sink: Float = 0.05f): Modifier = graphicsLayer {
    val s = 1f - sink * touch.push.value; scaleX = s; scaleY = s; alpha = if (enabled) 1f else 0.4f; clip = true; shape = RoundedCornerShape(corner)
}.drawBehind { val a = back.alpha * (1f - touch.heat.value.coerceIn(0f, 1f)); if (a > 0.004f) drawRect(back.copy(alpha = a)) }

/** O contorno de um item em repouso: um fio da cor da letra, ou do destaque quando ele está ligado. Some quando o realce chega. [soft] deixa só um brilho na beirada de cima. */
@Composable
fun Modifier.edge(corner: Dp, heat: Mola? = null, on: Boolean = false, soft: Boolean = false): Modifier {
    val c = Fg.c
    val high = if (on) c.accent.copy(alpha = if (soft) 0.38f else 0.62f) else if (soft) c.text.copy(alpha = if (c.dark) 0.09f else 0.07f) else if (c.dark) c.text.copy(alpha = 0.20f) else c.line
    val low = if (on) c.accent.copy(alpha = if (soft) 0.16f else 0.34f) else if (soft) c.text.copy(alpha = if (c.dark) 0.03f else 0.05f) else if (c.dark) c.text.copy(alpha = 0.09f) else c.line.copy(alpha = 0.8f)
    return drawWithContent {
        drawContent()
        val a = 1f - (heat?.value?.coerceIn(0f, 1f) ?: 0f); if (a < 0.01f) return@drawWithContent
        val w = 1.dp.toPx(); val r = (corner.toPx() - w / 2).coerceAtLeast(0f)
        drawRoundRect(Brush.verticalGradient(listOf(high.copy(alpha = high.alpha * a), low.copy(alpha = low.alpha * a))), androidx.compose.ui.geometry.Offset(w / 2, w / 2), androidx.compose.ui.geometry.Size(size.width - w, size.height - w), androidx.compose.ui.geometry.CornerRadius(r), style = Stroke(w))
    }
}

// ---- Botões ----

@Composable
fun Button(label: String, glyph: Glyph? = null, primary: Boolean = false, danger: Boolean = false, enabled: Boolean = true, requester: FocusRequester? = null, modifier: Modifier = Modifier, onLong: (() -> Unit)? = null, onClick: () -> Unit) {
    val touch = rememberTouch()
    val c = Fg.c
    val ink = when { danger -> c.danger; primary -> c.accent; else -> c.text }
    Row(
        modifier.body(touch, 40.dp, if (c.dark) c.raised.copy(alpha = 0.78f) else c.raised, enabled)
            .tv(touch, corner = 40.dp, fill = true, enabled = enabled, requester = requester, onLong = onLong, onClick = onClick).padding(horizontal = 18.dp, vertical = 10.dp),
        Arrangement.spacedBy(9.dp), Alignment.CenterVertically,
    ) {
        if (glyph != null) Icon(glyph, 18.dp, ink, primary, heat = touch.heat, hot = c.onAccent)
        Txt(label, Type.label, ink, lines = 1, heat = touch.heat, hot = c.onAccent)
    }
}

/**
 * Botão só de ícone, que se abre e mostra o nome quando recebe o foco.
 * @param say onde falta largura, o nome vai para quem chamou, em vez de abrir o botão; nulo quando o foco sai.
 */
@Composable
fun Bud(glyph: Glyph, label: String, on: Boolean = false, badge: Int = 0, requester: FocusRequester? = null, tone: Color = Color.Unspecified, say: ((String?) -> Unit)? = null, tall: Dp = 42.dp, back: Color = Color.Unspecified, onLong: (() -> Unit)? = null, modifier: Modifier = Modifier, face: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    val touch = rememberTouch()
    if (say != null) LaunchedEffect(touch.focused, label) { if (touch.focused) say(label) }
    if (say != null) DisposableEffect(Unit) { onDispose { if (touch.focused) say(null) } }
    val c = Fg.c
    val ink = if (on) c.accent else tone.takeOrElse { c.text }
    Box(modifier) {
        Row(
            Modifier.then(if (Fg.conf.glass > 0) Modifier.pane(40.dp, strong = false, heat = touch.heat) else Modifier).body(touch, 40.dp, if (Fg.conf.glass > 0) Color.Transparent else back.takeOrElse { c.glassLow }, sink = 0f)
                .tv(touch, corner = 40.dp, fill = true, requester = requester, onLong = onLong, onClick = onClick).semantics { contentDescription = label }.height(tall).padding(horizontal = (tall - 20.dp) / 2),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (face != null) Box(Modifier.requiredSize(20.dp), Alignment.Center) { face() } else Icon(glyph, 20.dp, ink, on, heat = touch.heat, hot = c.onAccent)
            if (say == null) Unfold(touch.heat) { Txt(label, Type.label, c.onAccent, Modifier.padding(start = 9.dp, end = 5.dp), lines = 1) }
        }
        if (badge > 0) Box(Modifier.align(Alignment.TopEnd).size(16.dp).background(c.second, CircleShape), Alignment.Center) { Solid { Txt(if (badge > 9) "9+" else "$badge", Type.small.copy(fontSize = Type.small.fontSize * 0.75f), if (c.dark) c.deep else Color.White) } }
    }
}

/** Revela o conteúdo na horizontal, sem empurrar o texto para outra linha. */
@Composable
fun Unfold(amount: Mola, content: @Composable () -> Unit) = Layout(content, Modifier.graphicsLayer { alpha = (amount.value * 1.6f - 0.6f).coerceIn(0f, 1f); clip = true; compositingStrategy = CompositingStrategy.ModulateAlpha }) { m, k ->
    val p = m.firstOrNull()?.measure(k.copy(minWidth = 0))
    layout(((p?.width ?: 0) * amount.value.coerceIn(0f, 1f)).toInt(), p?.height ?: 0) { p?.place(0, 0) }
}

@Composable
fun Chip(label: String, on: Boolean, glyph: Glyph? = null, requester: FocusRequester? = null, onFocus: (() -> Unit)? = null, onLong: (() -> Unit)? = null, onClick: () -> Unit) {
    val touch = rememberTouch()
    val c = Fg.c
    val ink = if (on) c.accent else c.muted
    Row(Modifier.body(touch, 40.dp, if (on) lerp(c.surface, c.accent, 0.16f) else c.glassLow, sink = 0.03f).tv(touch, corner = 40.dp, fill = true, requester = requester, onLong = onLong, onFocus = onFocus, onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp), Arrangement.spacedBy(7.dp), Alignment.CenterVertically) {
        if (glyph != null) Icon(glyph, 16.dp, ink, on, heat = touch.heat, hot = c.onAccent)
        Txt(label, Type.label.copy(fontSize = Type.small.fontSize * 1.1f), ink, lines = 1, heat = touch.heat, hot = c.onAccent)
    }
}

/** Uma linha de ajuste: ícone, título, explicação e, à direita, o valor atual. */
@Composable
fun Line(title: String, detail: String? = null, glyph: Glyph? = null, value: String? = null, locked: Boolean = false, on: Boolean? = null, requester: FocusRequester? = null, modifier: Modifier = Modifier, tone: Color = Color.Unspecified, onLong: (() -> Unit)? = null, onFocus: (() -> Unit)? = null, onKey: ((Int) -> Boolean)? = null, lead: (@Composable (Mola) -> Unit)? = null, end: (@Composable RowScope.(Mola) -> Unit)? = null, onClick: () -> Unit) {
    val touch = rememberTouch()
    val c = Fg.c
    val heat = touch.heat
    Row(
        modifier.fillMaxWidth().body(touch, 16.dp, Color.Transparent, sink = 0.012f).then(if (onKey != null) Modifier.onPreviewKeyEvent { e -> e.nativeKeyEvent.action == android.view.KeyEvent.ACTION_DOWN && onKey(e.nativeKeyEvent.keyCode) } else Modifier)
            .tv(touch, corner = 16.dp, fill = true, requester = requester, onLong = onLong, onFocus = onFocus, onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp).defaultMinSize(minHeight = 36.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        if (lead != null) lead(heat) else if (glyph != null) Icon(glyph, 21.dp, tone.takeOrElse { c.accent }, heat = heat, hot = c.onAccent)
        Column(Modifier.weight(1f)) {
            Txt(title, Type.label, c.text, lines = 1, slide = touch.rested, heat = heat, hot = c.onAccent)
            if (!detail.isNullOrEmpty()) Txt(detail, Type.small, c.muted, lines = 3, heat = heat, hot = c.onAccentSoft)
        }
        if (value != null) Txt(value, Type.label, c.accent, Modifier.fillMaxWidth(0.42f), lines = 2, align = TextAlign.End, heat = heat, hot = c.onAccent)
        end?.invoke(this, heat)
        if (on != null) Toggle(on, heat)
        if (locked) Icon(Ic.lock, 16.dp, c.muted, heat = heat, hot = c.onAccent)
    }
}

@Composable
fun Toggle(on: Boolean, heat: Mola) {
    val c = Fg.c
    val x = rememberMola(if (on) 1f else 0f, 1100f, 0.8f)
    Canvas(Modifier.size(42.dp, 24.dp)) {
        val k = x.value; val h = heat.value.coerceIn(0f, 1f); val o = k.coerceIn(0f, 1f)
        drawRoundRect(lerp(lerp(c.line, c.accent, o), c.onAccent.copy(alpha = 0.35f + 0.55f * o), h), cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height))
        val r = size.height / 2 - 3.5.dp.toPx()
        drawCircle(lerp(lerp(if (c.dark) c.muted else Color.White, c.onAccent, o), c.accent, h), r * (0.86f + 0.14f * o), androidx.compose.ui.geometry.Offset(size.height / 2 + (size.width - size.height) * k, size.height / 2))
    }
}

/** Controle deslizante: esquerda e direita mudam na hora. */
@Composable
fun SliderLine(title: String, value: Int, range: IntRange, step: Int, unit: String = "%", glyph: Glyph? = null, detail: String? = null, requester: FocusRequester? = null, bar: Dp = 190.dp, tone: Color = Color.Unspecified, onChange: (Int) -> Unit) {
    val part = rememberMola((value - range.first).toFloat() / (range.last - range.first).coerceAtLeast(1), 1400f, 0.9f)
    val c = Fg.c
    Line(title, detail, glyph, requester = requester, tone = tone, onKey = { k ->
        when (k) {
            android.view.KeyEvent.KEYCODE_DPAD_LEFT -> { if (value > range.first) onChange((value - step).coerceAtLeast(range.first)); true }
            android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> { if (value < range.last) onChange((value + step).coerceAtMost(range.last)); true }
            else -> false
        }
    }, end = { heat ->
        Canvas(Modifier.size(bar, 8.dp)) {
            val r = androidx.compose.ui.geometry.CornerRadius(size.height); val h = heat.value.coerceIn(0f, 1f)
            drawRoundRect(lerp(c.line, c.onAccent.copy(alpha = 0.28f), h), cornerRadius = r)
            drawRoundRect(lerp(tone.takeOrElse { c.accent }, c.onAccent, h), size = size.copy(width = (size.width * part.value).coerceIn(minOf(size.height, size.width), size.width)), cornerRadius = r)
        }
        Txt("$value$unit", Type.label, c.text, Modifier.width(54.dp), lines = 1, align = TextAlign.End, heat = heat, hot = c.onAccent)
    }) { onChange(if (value + step > range.last) range.first else value + step) }
}

@Composable
fun Glass(modifier: Modifier = Modifier, corner: Dp = 26.dp, strong: Boolean = true, content: @Composable BoxScope.() -> Unit) {
    Box(modifier.pane(corner, strong), propagateMinConstraints = true) { CompositionLocalProvider(LocalShade provides null, LocalPane provides strong) { HaloHost(content = content) } }
}

/** Dentro de uma janela, a superfície comum fica opaca: o texto de trás não pode atravessar. O vidro líquido não precisa: ele borra. */
val LocalSolid = staticCompositionLocalOf { false }

@Composable
fun Heading(text: String, modifier: Modifier = Modifier) = Txt(text, Type.heading, modifier = modifier)

// ---- Janelas ----

/** Pilha de janelas de uma tela. Quem abre só chama [open]; o foco volta sozinho ao item de antes ao fechar. */
class Modals {
    class Entry(val content: @Composable BoxScope.(close: () -> Unit) -> Unit) {
        internal val focus = FocusRequester()
        /** A janela tem mesmo o foco: pedir não basta, porque numa TV lenta o pedido pode chegar antes de ela existir. */
        internal var held = false
        /** Quem está nesta janela pode atender o Voltar antes de ela fechar: verdadeiro quando atendeu. */
        var back: (() -> Boolean)? = null
    }
    val stack = mutableStateListOf<Entry>()
    fun open(content: @Composable BoxScope.(close: () -> Unit) -> Unit) { stack += Entry(content) }
    /** Uma tecla chegou a quem está atrás de uma janela: ela não vale, e o foco vai para a janela da frente. */
    internal fun guard(key: Int): Boolean {
        val top = stack.lastOrNull() ?: return false
        if (key == android.view.KeyEvent.KEYCODE_BACK || key in android.view.KeyEvent.KEYCODE_VOLUME_UP..android.view.KeyEvent.KEYCODE_VOLUME_DOWN) return false
        runCatching { top.focus.requestFocus() }
        return true
    }
    fun closeAll() = stack.clear()
}

val LocalModals = compositionLocalOf { Modals() }
/** A janela em que se está, ou nulo fora de uma. */
val LocalEntry = compositionLocalOf<Modals.Entry?> { null }

/** Moldura de toda tela: realce, janelas e avisos por cima. */
@Composable
fun Stage(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val modals = remember { Modals() }
    val root = remember { FocusRequester() }
    val count = modals.stack.size
    val nest = remember { Nest() }
    // Com uma janela por cima, e até o foco voltar ao item de antes, o sistema não escolhe outro. A regra só existe nessa hora:
    // ela toma o lugar da que cada fileira tem para voltar ao item dela, e as setas entrariam sempre pelo mais próximo.
    var shield by remember { mutableStateOf(false) }
    SideEffect { nest.over = count > 0; if (count > 0) shield = true }
    LaunchedEffect(count) {
        if (count > 0) return@LaunchedEffect
        val back = nest.restore()
        val had = shield; shield = false
        if (back) return@LaunchedEffect
        if (had) withFrameNanos { } // Até a regra sair da tela.
        runCatching { root.requestFocus() }
    }
    androidx.compose.runtime.CompositionLocalProvider(LocalModals provides modals) {
        Box(modifier.fillMaxSize()) {
            HaloHost(Modifier.fillMaxSize()) { Box(Modifier.fillMaxSize().onPreviewKeyEvent { modals.guard(it.nativeKeyEvent.keyCode) }.focusRequester(root).keepFocus().then(if (count > 0 || shield) Modifier.focusProperties { onEnter = { if (nest.shielded) cancelFocusChange() } } else Modifier)) { CompositionLocalProvider(LocalNest provides nest) { content() } } }
            modals.stack.toList().forEachIndexed { i, m -> key(m) { ModalFrame(modals, m, i == count - 1) { m.content(this) { modals.stack.remove(m) } } } }
        }
    }
}

/** Grupo que lembra qual filho estava em foco. */
@Composable
fun Modifier.keepFocus(): Modifier = this.then(Modifier.focusRestorerCompat()).focusGroup()

/**
 * Uma fileira com outras em cima ou embaixo: ela ocupa a largura toda, mesmo com poucos itens. Entre fileiras, a seta compara
 * o meio de cada uma com o item em foco; com larguras diferentes, uma fileira curta e mais longe ganhava da comprida logo ao
 * lado, que ficava inalcançável.
 *
 * Na primeira vez que a seta desce até ela, o foco cai no primeiro item: o mais próximo do meio de um cartão largo era o segundo
 * ou o terceiro, e parecia sorte. Depois disso, a fileira devolve o foco a quem o tinha.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun Modifier.lane(): Modifier {
    val row = remember { FocusRequester() }; var seen by rememberSaveable { mutableStateOf(false) }
    // Em árabe, persa e urdu, a fileira começa na direita.
    val first = if (LocalLayoutDirection.current == LayoutDirection.Rtl) FocusDirection.Left else FocusDirection.Right
    val door = if (seen) Modifier else Modifier.focusProperties { onEnter = { if (requestedFocusDirection == FocusDirection.Down) runCatching { row.requestFocus(first) } } }
    return fillMaxWidth().then(door).onFocusChanged { if (it.hasFocus) seen = true }.focusRestorerCompat().focusRequester(row).focusGroup()
}

/** Uma fileira de abas: venha a seta de onde vier, entra-se pela que está aberta, e não pela mais próxima, que trocaria a aba. */
@OptIn(ExperimentalComposeUiApi::class)
fun Modifier.enterOn(open: () -> FocusRequester?): Modifier = this.focusProperties { onEnter = { if (requestedFocusDirection != FocusDirection.Enter) runCatching { open()?.requestFocus() } } }.focusGroup()

/** Um lugar de foco para cada aba, sempre o mesmo. */
class Spots { private val all = HashMap<String, FocusRequester>(); operator fun get(id: String) = all.getOrPut(id) { FocusRequester() } }

/**
 * Uma fileira de botões em que se entra sempre pelo mesmo, venha a seta de onde vier: sem isso, ela cairia no mais próximo.
 * Para cima, volta-se ao que está em [above], no item de antes.
 */
@OptIn(ExperimentalComposeUiApi::class)
fun Modifier.enterAt(main: FocusRequester, above: FocusRequester): Modifier = this.focusProperties {
    onEnter = { if (requestedFocusDirection != FocusDirection.Enter) main.requestFocus() }
    onExit = { if (requestedFocusDirection == FocusDirection.Up) above.requestFocus() }
}.focusGroup()

/** Uma lista em que a seta volta ao item de antes, e da qual a seta da esquerda sai para [to]. */
@Composable
fun SideList(to: FocusRequester, modifier: Modifier = Modifier, content: LazyListScope.() -> Unit) {
    val outer = LocalNest.current
    val nest = remember(outer) { Nest(outer) }
    CompositionLocalProvider(LocalNest provides nest) {
        LazyColumn(
            modifier.focusProperties { onEnter = { nest.back() }; onExit = { if (requestedFocusDirection == FocusDirection.Left) to.requestFocus() } }.focusGroup(),
            verticalArrangement = Arrangement.spacedBy(2.dp), contentPadding = PaddingValues(bottom = 12.dp), content = content,
        )
    }
}

@Composable
private fun ModalFrame(modals: Modals, entry: Modals.Entry, top: Boolean, content: @Composable BoxScope.() -> Unit) {
    val onClose: () -> Unit = { if (entry.back?.invoke() != true) modals.stack.remove(entry) }
    val glass = Fg.conf.glass > 0
    val blur = Fg.conf.glassBlur
    val k = remember { Mola(0f, 900f, 0.92f) }
    val nest = remember { Nest() }
    LaunchedEffect(Unit) { k.to(1f) }
    // Insiste até o foco estar de fato aqui dentro. Enquanto não está, nenhuma tecla passa para o que ficou atrás.
    // Se o item em foco some da janela, como uma linha que acabou de ser apagada, o foco volta para o que restou dela.
    var lost by remember { mutableIntStateOf(0) }
    SideEffect { nest.over = !top }
    LaunchedEffect(top, lost) {
        if (!top) return@LaunchedEffect
        // Voltando de uma janela de cima, o sistema pode já ter dado o foco a um item qualquer daqui: isso não basta.
        if (lost > 0 && !nest.coming) { delay(60); if (entry.held) return@LaunchedEffect }
        if (nest.restore()) return@LaunchedEffect
        repeat(120) { if (entry.held) return@LaunchedEffect; runCatching { entry.focus.requestFocus() }; delay(if (it < 20) 16 else 50) }
    }
    OnBack(top, onClose)
    val armed = remember { booleanArrayOf(false) }
    // No vidro, a janela mostra o que estava atrás dela no instante em que abriu.
    val base = LocalBacking.current
    val behind = remember { mutableStateOf<Backing?>(null) }
    val seen = remember { derivedStateOf { behind.value ?: base.value } }
    val activity = LocalContext.current as? android.app.Activity
    if (glass) LaunchedEffect(Unit) { if (activity != null && base.value != null) Palco.shot(activity)?.let { b -> behind.value = withContext(Dispatchers.Default) { frost(b, blur) } } }
    val shade = if (Fg.c.dark || glass) Color.Black.copy(alpha = if (glass) 0.22f else 0.60f) else lerp(Fg.c.text, Fg.c.accent, 0.2f).copy(alpha = 0.34f)
    CompositionLocalProvider(LocalSolid provides true, LocalBacking provides seen, LocalEntry provides entry) { Box(Modifier.fillMaxSize().onPreviewKeyEvent { e ->
        // O Compose usa Voltar para sair de grupos de foco; aqui Voltar fecha a janela, sempre.
        val n = e.nativeKeyEvent
        // Pergunta à pilha, e não ao último desenho: numa TV engasgada, a tecla chega antes de a janela nova aparecer.
        if (modals.stack.lastOrNull() !== entry) return@onPreviewKeyEvent modals.guard(n.keyCode)
        if (n.keyCode != android.view.KeyEvent.KEYCODE_BACK) return@onPreviewKeyEvent false
        if (n.action == android.view.KeyEvent.ACTION_DOWN) armed[0] = true else if (armed[0]) { armed[0] = false; onClose() }
        true
    }) {
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = k.value.coerceIn(0f, 1f); compositingStrategy = CompositingStrategy.ModulateAlpha }.background(shade)
            // Com um mouse, o clique fora da janela não pode acionar o que ficou atrás dela.
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } } })
        HaloHost(Modifier.fillMaxSize().graphicsLayer { val a = k.value; alpha = a.coerceIn(0f, 1f); scaleX = 0.95f + 0.05f * a; scaleY = 0.95f + 0.05f * a; translationY = (1 - a) * 22.dp.toPx(); compositingStrategy = CompositingStrategy.ModulateAlpha }) {
            // Da janela da frente, o foco não sai. A regra fica no grupo de fora, e só nele: escrita depois do grupo, ela valeria
            // para cada lista e fileira de dentro, e a seta não conseguiria descer da lista para os botões do pé.
            Box(Modifier.fillMaxSize().onFocusChanged { val had = entry.held; entry.held = it.hasFocus; if (had && !it.hasFocus) lost++ }.focusProperties { onExit = { if (top) cancelFocusChange() } }.focusGroup().focusRequester(entry.focus).keepFocus(), Alignment.Center) { CompositionLocalProvider(LocalNest provides nest) { content() } }
        }
    } }
}

/** Voltar. Em janelas criadas por serviço não há quem despache o botão: ali a própria janela cuida disso. */
@Composable
fun OnBack(enabled: Boolean = true, action: () -> Unit) { if (LocalOnBackPressedDispatcherOwner.current != null) BackHandler(enabled, action) }

@Composable
fun Sheet(title: String, text: String? = null, width: Dp = 460.dp, glyph: Glyph? = null, content: @Composable ColumnScope.() -> Unit) = Glass(Modifier.width(width).heightIn(max = 480.dp)) {
    Column(Modifier.padding(26.dp), Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (glyph != null) Icon(glyph, 26.dp, Fg.c.accent, true)
            Txt(title, Type.title, lines = 2)
        }
        if (!text.isNullOrEmpty()) Txt(text, Type.text, Fg.c.muted)
        Spacer(Modifier.height(8.dp))
        content()
    }
}

/** Pergunta com duas saídas. O foco começa na opção segura. */
fun Modals.confirm(title: String, text: String, action: String, danger: Boolean = false, onYes: () -> Unit) = open { close ->
    Sheet(title, text) { Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Button(t("Cancelar")) { close() }; Button(action, danger = danger, primary = !danger) { close(); onYes() } } }
}

fun Modals.info(title: String, text: String, glyph: Glyph = Ic.info) = open { close -> Sheet(title, text, glyph = glyph) { Button(t("Entendi")) { close() } } }

/** Lista de opções com a atual marcada; o foco já começa nela. */
fun <T> Modals.pick(title: String, options: List<Pair<T, String>>, current: T?, notes: Map<T, String> = emptyMap(), text: String? = null, onPick: (T) -> Unit) = open { close ->
    Sheet(title, text) {
        val start = options.indexOfFirst { it.first == current }.coerceAtLeast(0)
        val first = remember { FocusRequester() }
        val state = rememberLazyListState((start - 2).coerceAtLeast(0))
        var there by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { repeat(40) { runCatching { first.requestFocus() }; delay(30); if (there) return@LaunchedEffect } }
        LazyColumn(Modifier.onFocusChanged { if (it.hasFocus) there = true }, state = state, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            itemsIndexed(options) { i, (v, label) -> Line(label, notes[v], requester = if (i == start) first else null, end = { heat -> if (v == current) Icon(Ic.check, 18.dp, Fg.c.accent, true, heat = heat, hot = Fg.c.onAccent) }) { close(); onPick(v) } }
        }
    }
}

@Composable
fun Field(value: String, onChange: (String) -> Unit, requester: FocusRequester, secret: Boolean = false, number: Boolean = false, onDone: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val c = Fg.c
    val edge = tint(if (focused) c.accent else c.line)
    BasicTextField(
        value, onChange,
        Modifier.fillMaxWidth().focusRequester(requester).then(Modifier.onFocus { focused = it }).background(c.deep.copy(alpha = 0.5f), RoundedCornerShape(16.dp)).border(2.dp, edge, RoundedCornerShape(16.dp)).padding(horizontal = 16.dp, vertical = 13.dp),
        textStyle = Type.heading.copy(color = c.text), singleLine = true, cursorBrush = SolidColor(c.accent),
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = if (number) KeyboardType.Decimal else if (secret) KeyboardType.Password else KeyboardType.Text, imeAction = ImeAction.Done, autoCorrectEnabled = false),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
    )
}

/** Teclado de quatro números, no próprio launcher. */
fun Modals.pin(title: String, check: String?, onDone: (String) -> Unit) = open { close ->
    var typed by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    LaunchedEffect(typed) {
        if (typed.length < 4) return@LaunchedEffect
        delay(120)
        if (check == null || Store.hash(typed) == check) { close(); onDone(typed) } else { wrong = true; typed = "" }
    }
    Sheet(title, if (wrong) t("Código errado. Tente de novo.") else null, width = 330.dp, glyph = Ic.lock) {
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp).onPreviewKeyEvent { false }, Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally)) { repeat(4) { i -> Box(Modifier.size(14.dp).background(if (i < typed.length) Fg.c.accent else Fg.c.line, CircleShape)) } }
        Column(Modifier.fillMaxWidth().onPreviewKeyEvent { e ->
            val k = e.nativeKeyEvent
            if (k.action == android.view.KeyEvent.ACTION_DOWN && k.keyCode in android.view.KeyEvent.KEYCODE_0..android.view.KeyEvent.KEYCODE_9 && typed.length < 4) { typed += (k.keyCode - android.view.KeyEvent.KEYCODE_0); true } else false
        }, Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
            listOf("123", "456", "789", "x0<").forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { row.forEach { d -> PinKey(d) { when (d) { 'x' -> close(); '<' -> typed = typed.dropLast(1); else -> if (typed.length < 4) typed += d } } } } }
        }
    }
}

@Composable
private fun PinKey(d: Char, onClick: () -> Unit) {
    val touch = rememberTouch()
    val hot = Fg.c.onAccent
    Box(Modifier.size(74.dp, 48.dp).body(touch, 16.dp, Fg.c.raised).tv(touch, corner = 16.dp, fill = true, onClick = onClick), Alignment.Center) {
        when (d) { 'x' -> Icon(Ic.x, 18.dp, heat = touch.heat, hot = hot); '<' -> Icon(Ic.backspace, 20.dp, heat = touch.heat, hot = hot); else -> Txt("$d", Type.heading, heat = touch.heat, hot = hot) }
    }
}

/** Código QR com cantos macios. Fundo sempre claro, com a margem que os leitores exigem. */
@Composable
fun Qr(text: String, size: Dp, modifier: Modifier = Modifier) {
    val q = remember(text) { QrMatrix(text) }
    Canvas(modifier.size(size).clip(RoundedCornerShape(size * 0.09f)).background(Color.White)) {
        val quiet = 3
        val m = this.size.width / (q.size + quiet * 2)
        val ink = Color(0xFF1A0F08)
        for (y in 0 until q.size) {
            var x = 0
            while (x < q.size) {
                if (!q[x, y]) { x++; continue }
                var end = x
                while (end + 1 < q.size && q[end + 1, y]) end++
                drawRect(ink, androidx.compose.ui.geometry.Offset((x + quiet) * m, (y + quiet) * m), androidx.compose.ui.geometry.Size((end - x + 1) * m + 0.4f, m + 0.4f))
                x = end + 1
            }
        }
    }
}

@Composable
fun Meter(part: Float, modifier: Modifier = Modifier, color: Color = Fg.c.accent, back: Color = Fg.c.line) {
    val v = rememberMola(part.coerceIn(0f, 1f), 200f)
    Canvas(modifier.height(7.dp)) {
        val r = androidx.compose.ui.geometry.CornerRadius(size.height)
        drawRoundRect(back, cornerRadius = r)
        if (v.value > 0) drawRoundRect(color, size = size.copy(width = (size.width * v.value).coerceIn(minOf(size.height, size.width), size.width)), cornerRadius = r)
    }
}

/** Três gotas girando, enquanto algo carrega. */
@Composable
fun Busy(size: Dp = 34.dp, color: Color = Fg.c.accent) {
    val spin = androidx.compose.animation.core.rememberInfiniteTransition(label = "espera")
    val a by spin.animateFloat(0f, 1f, androidx.compose.animation.core.infiniteRepeatable(tween(1100, easing = FastOutSlowInEasing)), label = "giro")
    Canvas(Modifier.size(size)) {
        for (i in 0..2) {
            val angle = (a * 360 + i * 120) * Math.PI / 180
            val r = this.size.width * (0.30f + 0.06f * kotlin.math.sin(a * Math.PI).toFloat())
            drawCircle(color.copy(alpha = 1f - i * 0.28f), this.size.width * (0.13f - i * 0.02f), center + androidx.compose.ui.geometry.Offset((kotlin.math.cos(angle) * r).toFloat(), (kotlin.math.sin(angle) * r).toFloat()))
        }
    }
}

/** Convite para agir quando não há nada na tela. */
@Composable
fun Empty(glyph: Glyph, title: String, text: String, action: String? = null, onAction: () -> Unit = {}) = Column(Modifier.width(460.dp), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
    Icon(glyph, 54.dp, Fg.c.accent, true)
    Txt(title, Type.title, align = TextAlign.Center)
    Txt(text, Type.text, Fg.c.muted, align = TextAlign.Center)
    if (action != null) { Spacer(Modifier.height(6.dp)); Button(action, primary = true, onClick = onAction) }
}
