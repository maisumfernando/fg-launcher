package com.fglauncher.app.desk

import android.view.KeyEvent as AndroidKey
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isTertiaryPressed
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.fglauncher.app.core.tenth
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.kit.Glow
import com.fglauncher.app.ui.kit.Glyph
import com.fglauncher.app.ui.kit.Icon
import com.fglauncher.app.ui.kit.Mola
import com.fglauncher.app.ui.kit.Txt
import kotlinx.coroutines.delay

/*
 * As peças do modo desktop. Nas telas de TV, quem manda é o foco do controle; aqui, o ponteiro. Um item clareia quando o
 * ponteiro passa por cima, afunda no clique e conhece o botão direito e o clique duplo. Com um teclado, o Tab também anda
 * por eles.
 */

val LocalDesk = staticCompositionLocalOf<Desk> { error("Sem mesa") }
val LocalWin = staticCompositionLocalOf<Win> { error("Sem janela") }

/** O que o ponteiro está fazendo com um item. */
class Over {
    var inside by mutableStateOf(false)
        private set
    var focused by mutableStateOf(false)
        internal set
    val heat = Mola(0f, 1800f)
    val push = Mola(0f, 2600f, 0.8f)
    internal fun enter(on: Boolean) { inside = on; if (!on) presses = 0; heat.to(if (on) 1f else 0f); if (!on) push.to(0f) }
    /** Quem acabou de clicar já sabe o nome do botão: a etiqueta não volta até o ponteiro sair e entrar. */
    internal var presses by mutableStateOf(0); private set
    internal fun press(on: Boolean) { push.to(if (on) 1f else 0f); if (on) presses++ }
}

@Composable fun rememberOver() = remember { Over() }

/** A etiqueta que aparece quando o ponteiro para sobre um botão sem nome. */
class Tips { var text by mutableStateOf<String?>(null); var x by mutableStateOf(0f); var y by mutableStateOf(0f); var top by mutableStateOf(0f) }

val LocalTips = staticCompositionLocalOf { Tips() }

/** O que acontece quando se arrasta um item: começa, anda (nas medidas da mesa) e solta. */
class Drag(val start: () -> Unit = {}, val by: (dx: Float, dy: Float, x: Float, y: Float) -> Unit, val end: (Boolean) -> Unit)

/**
 * Torna um item clicável pelo mouse, pelo ponteiro e pelo teclado. O botão direito recebe o lugar do clique, nas medidas da
 * mesa. O foco do teclado não sai do campo em que se escreve por causa de um clique aqui.
 */
@Composable
fun Modifier.mouse(over: Over, label: String? = null, tip: Boolean = false, enabled: Boolean = true, onRight: ((Float, Float) -> Unit)? = null, onDouble: (() -> Unit)? = null, onMiddle: (() -> Unit)? = null, drag: Drag? = null, onClick: () -> Unit): Modifier {
    val pull by rememberUpdatedState(drag)
    val click by rememberUpdatedState(onClick)
    val right by rememberUpdatedState(onRight)
    val double by rememberUpdatedState(onDouble)
    val middle by rememberUpdatedState(onMiddle)
    val spot = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val lit = remember(over) { Glow.Lit({ spot[0] }) { over.enter(false) } }
    val tips = LocalTips.current
    val density = LocalDensity.current.density
    if (tip && label != null) LaunchedEffect(over.inside, over.presses, label) {
        if (over.inside && over.presses == 0) { delay(520); spot[0]?.takeIf { it.isAttached }?.let { val p = it.localToRoot(Offset(it.size.width / 2f, it.size.height.toFloat())); tips.x = p.x / density; tips.y = p.y / density; tips.top = (p.y - it.size.height) / density; tips.text = label } }
        else if (tips.text == label) tips.text = null
    }
    DisposableEffect(Unit) { onDispose { Glow.drop(lit); over.enter(false); if (tips.text == label) tips.text = null } }
    return this.onGloballyPositioned { spot[0] = it }
        .pointerInput(enabled) {
            if (!enabled) return@pointerInput
            val slop = 9.dp.toPx()
            var last = 0L
            awaitPointerEventScope {
                var start: Offset? = null; var which = 0; var hold: Offset? = null; var moved = false
                fun root(p: Offset) = spot[0]?.takeIf { it.isAttached }?.localToRoot(p)?.let { Offset(it.x / density, it.y / density) } ?: p
                fun go(p: androidx.compose.ui.input.pointer.PointerInputChange) { val h = hold; val d = pull
                    if (h != null && d != null) { val at = root(p.position); if (!moved && (at - h).getDistance() > 7f) { moved = true; start = null; over.press(false); d.start() }; if (moved) { p.consume(); d.by(at.x - h.x, at.y - h.y, at.x, at.y) } }
                    else start?.let { if ((p.position - it).getDistance() > slop) { start = null; over.press(false) } } }
                while (true) {
                    val e = awaitPointerEvent(); val p = e.changes.first()
                    when (e.type) {
                        PointerEventType.Enter -> { over.enter(true); Glow.add(lit); go(p) }
                        PointerEventType.Exit -> { over.enter(false); Glow.drop(lit); go(p) }
                        PointerEventType.Press -> if (!p.isConsumed) { p.consume(); if (tips.text == label) tips.text = null; start = p.position; which = when { e.buttons.isSecondaryPressed -> 2; e.buttons.isTertiaryPressed -> 3; else -> 1 }; over.press(true); hold = if (which == 1 && pull != null) root(p.position) else null; moved = false }
                        PointerEventType.Move -> go(p)
                        PointerEventType.Release -> {
                            over.press(false)
                            if (moved) { moved = false; p.consume(); pull?.end(true) }
                            hold = null
                            if (start != null && !p.isConsumed) {
                                p.consume()
                                when (which) {
                                    2 -> right?.let { r -> spot[0]?.takeIf { it.isAttached }?.localToRoot(p.position)?.let { r(it.x / density, it.y / density) } }
                                    3 -> (middle ?: click)()
                                    else -> { val twice = double != null && p.uptimeMillis - last < 420; last = if (twice) 0 else p.uptimeMillis; if (twice) double?.invoke() else click() }
                                }
                            }
                            start = null
                        }
                    }
                }
            }
        }
        .onFocusChanged { over.focused = it.isFocused }
        .onKeyEvent { k ->
            val n = k.nativeKeyEvent
            if (!enabled || n.keyCode !in PRESS) return@onKeyEvent false
            if (n.action == AndroidKey.ACTION_UP) click()
            true
        }
        .semantics { role = Role.Button; if (label != null) contentDescription = label; onClick { click(); true } }
        .focusable(enabled)
}

/**
 * O ponteiro andou. Num passo que atravessa a borda do item, o Compose avisa uma entrada ou uma saída no lugar do movimento:
 * quem arrasta precisa ouvir as três, ou perde um passo, e às vezes o último, justo o que encosta a janela na borda da tela.
 */
internal val GOING = setOf(PointerEventType.Move, PointerEventType.Enter, PointerEventType.Exit)
private val PRESS = setOf(AndroidKey.KEYCODE_ENTER, AndroidKey.KEYCODE_NUMPAD_ENTER, AndroidKey.KEYCODE_SPACE, AndroidKey.KEYCODE_DPAD_CENTER)

/** O fundo de um item: clareia sob o ponteiro, fica marcado quando escolhido e ganha um contorno quando o Tab para nele. */
@Composable
fun Modifier.wash(over: Over, corner: Dp = 10.dp, on: Boolean = false, tone: Color = Color.Unspecified, rest: Color = Color.Transparent): Modifier {
    val c = Fg.c
    val hue = tone.takeOrElse { c.accent }
    return graphicsLayer { val s = 1f - 0.035f * over.push.value; scaleX = s; scaleY = s }.drawBehind {
        val r = CornerRadius(corner.toPx())
        if (rest.alpha > 0f) drawRoundRect(rest, cornerRadius = r)
        val a = over.heat.value.coerceIn(0f, 1f) * 0.15f + (if (on) 0.20f else 0f)
        if (a > 0.004f) drawRoundRect(hue.copy(alpha = a), cornerRadius = r)
        if (over.focused && com.fglauncher.app.ui.kit.Lead.keys) drawRoundRect(hue, cornerRadius = r, style = Stroke(1.6f.dp.toPx()))
    }
}

/** Botão só de ícone, com o nome numa etiqueta. */
@Composable
fun Tap(glyph: Glyph, label: String, size: Dp = 30.dp, on: Boolean = false, enabled: Boolean = true, tone: Color = Color.Unspecified, hot: Color = Color.Unspecified, icon: Dp = size * 0.58f, onRight: ((Float, Float) -> Unit)? = null, onClick: () -> Unit) {
    val over = rememberOver(); val c = Fg.c
    Box(Modifier.size(size).wash(over, size * 0.32f, on, hot).mouse(over, label, tip = true, enabled = enabled, onRight = onRight, onClick = onClick), Alignment.Center) {
        Icon(glyph, icon, if (on) c.accent else tone.takeOrElse { c.text }.let { if (enabled) it else it.copy(alpha = 0.32f) }, on, heat = over.heat, hot = hot.takeOrElse { if (on) c.accent else tone.takeOrElse { c.text } }.let { if (enabled) it else it.copy(alpha = 0.32f) })
    }
}

/** Botão com nome. */
@Composable
fun Word(label: String, glyph: Glyph? = null, primary: Boolean = false, danger: Boolean = false, on: Boolean = false, enabled: Boolean = true, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val over = rememberOver(); val c = Fg.c
    val ink = when { primary -> c.onAccent; danger -> c.danger; on -> c.accent; else -> c.text }
    Row(modifier.graphicsLayer { alpha = if (enabled) 1f else 0.4f }.wash(over, 12.dp, on, if (primary) c.onAccent else if (danger) c.danger else Color.Unspecified, if (primary) c.accent else c.raised.copy(alpha = if (c.dark) 0.7f else 1f)).mouse(over, label, enabled = enabled, onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
        if (glyph != null) Icon(glyph, 17.dp, ink)
        Txt(label, Type.label.copy(fontSize = Type.text.fontSize), ink, lines = 1)
    }
}

/** Uma linha de menu ou de lista. */
@Composable
fun Item(label: String, glyph: Glyph? = null, detail: String? = null, hint: String? = null, on: Boolean = false, danger: Boolean = false, enabled: Boolean = true, modifier: Modifier = Modifier, onRight: ((Float, Float) -> Unit)? = null, onDouble: (() -> Unit)? = null, end: (@Composable RowScope.() -> Unit)? = null, onClick: () -> Unit) {
    val over = rememberOver(); val c = Fg.c
    val ink = if (danger) c.danger else c.text
    Row(modifier.fillMaxWidth().graphicsLayer { alpha = if (enabled) 1f else 0.4f }.wash(over, 10.dp, on, if (danger) c.danger else Color.Unspecified).mouse(over, label, enabled = enabled, onRight = onRight, onDouble = onDouble, onClick = onClick).padding(horizontal = 11.dp, vertical = 7.dp), Arrangement.spacedBy(11.dp), Alignment.CenterVertically) {
        if (glyph != null) Icon(glyph, 18.dp, if (danger) c.danger else c.accent, on)
        Column(Modifier.weight(1f)) {
            Txt(label, Type.text.copy(fontWeight = Type.label.fontWeight), ink, lines = if (detail == null) 2 else 1)
            if (!detail.isNullOrEmpty()) Txt(detail, Type.small, c.muted, lines = 1)
        }
        if (hint != null) Txt(hint, Type.small, c.muted, lines = 1)
        end?.invoke(this)
    }
}

@Composable fun Rule() = Box(Modifier.fillMaxWidth().padding(vertical = 5.dp, horizontal = 8.dp).height(1.dp).background(Fg.c.line.copy(alpha = 0.7f)))

@Composable fun Caption(text: String, modifier: Modifier = Modifier) = Txt(text, Type.small, Fg.c.muted, modifier.padding(horizontal = 11.dp, vertical = 5.dp), lines = 1)

/** Escolha entre poucas opções, todas à vista. */
@Composable
fun <T> Choice(options: List<Pair<T, String>>, current: T, modifier: Modifier = Modifier, onPick: (T) -> Unit) {
    val c = Fg.c
    Row(modifier.background(c.deep.copy(alpha = if (c.dark) 0.45f else 0.08f), RoundedCornerShape(12.dp)).padding(3.dp), Arrangement.spacedBy(2.dp)) {
        options.forEach { (v, label) ->
            val over = rememberOver(); val on = v == current
            Box(Modifier.wash(over, 9.dp, rest = if (on) c.accent else Color.Transparent, tone = if (on) c.onAccent else Color.Unspecified).mouse(over, label) { onPick(v) }.padding(horizontal = 12.dp, vertical = 6.dp), Alignment.Center) { Txt(label, Type.small, if (on) c.onAccent else c.text, lines = 1) }
        }
    }
}

@Composable
fun Switch(on: Boolean, label: String, detail: String? = null, glyph: Glyph? = null, onChange: (Boolean) -> Unit) {
    val c = Fg.c
    val k = com.fglauncher.app.ui.kit.rememberMola(if (on) 1f else 0f, 1100f, 0.8f)
    Item(label, glyph, detail, end = {
        Canvas(Modifier.size(36.dp, 20.dp)) {
            val o = k.value.coerceIn(0f, 1f)
            drawRoundRect(androidx.compose.ui.graphics.lerp(c.line, c.accent, o), cornerRadius = CornerRadius(size.height))
            drawCircle(androidx.compose.ui.graphics.lerp(if (c.dark) c.muted else Color.White, c.onAccent, o), size.height / 2 - 3.dp.toPx(), Offset(size.height / 2 + (size.width - size.height) * k.value, size.height / 2))
        }
    }) { onChange(!on) }
}

/** Barra de arrastar: o clique já leva o valor até ali. */
@Composable
fun Slide(value: Float, modifier: Modifier = Modifier, label: String = "", onEnd: ((Float) -> Unit)? = null, onChange: (Float) -> Unit) {
    val c = Fg.c
    val change by rememberUpdatedState(onChange); val end by rememberUpdatedState(onEnd)
    val over = rememberOver()
    Canvas(modifier.height(26.dp).semantics { contentDescription = label }.pointerInput(Unit) {
        awaitPointerEventScope {
            var held = false; var last = 0f
            fun at(x: Float) = (x / size.width).coerceIn(0f, 1f)
            fun go(p: androidx.compose.ui.input.pointer.PointerInputChange) { if (held) { p.consume(); last = at(p.position.x); change(last) } }
            while (true) {
                val e = awaitPointerEvent(); val p = e.changes.first()
                when (e.type) {
                    PointerEventType.Enter -> { over.enter(true); go(p) }; PointerEventType.Exit -> { over.enter(false); go(p) }
                    PointerEventType.Press -> { held = true; p.consume(); last = at(p.position.x); change(last) }
                    PointerEventType.Move -> go(p)
                    PointerEventType.Release -> if (held) { held = false; p.consume(); end?.invoke(last) }
                    PointerEventType.Scroll -> { p.consume(); last = (value - p.scrollDelta.y * 0.04f).coerceIn(0f, 1f); change(last); end?.invoke(last) }
                }
            }
        }
    }) {
        val h = (5 + 2 * over.heat.value).dp.toPx(); val y = size.height / 2; val r = 7.dp.toPx(); val x = r + (size.width - 2 * r) * value.coerceIn(0f, 1f)
        drawRoundRect(c.line, Offset(0f, y - h / 2), Size(size.width, h), CornerRadius(h))
        drawRoundRect(c.accent, Offset(0f, y - h / 2), Size(x, h), CornerRadius(h))
        drawCircle(c.accent, r + over.heat.value * 1.5f.dp.toPx(), Offset(x, y)); drawCircle(c.surface, r * 0.42f, Offset(x, y))
    }
}

/** Um campo de texto compacto, para barras de endereço e de busca. */
@Composable
fun Input(value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, hint: String = "", glyph: Glyph? = null, requester: FocusRequester = remember { FocusRequester() }, style: TextStyle = Type.text, number: Boolean = false, url: Boolean = false, onFocus: ((Boolean) -> Unit)? = null, end: (@Composable RowScope.() -> Unit)? = null, onDone: () -> Unit = {}) {
    val c = Fg.c
    var focused by remember { mutableStateOf(false) }
    Row(modifier.height(34.dp).background(c.deep.copy(alpha = if (c.dark) 0.5f else 0.07f), RoundedCornerShape(17.dp)).border(1.4f.dp, if (focused) c.accent else Color.Transparent, RoundedCornerShape(17.dp)).padding(horizontal = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        if (glyph != null) Icon(glyph, 16.dp, if (focused) c.accent else c.muted)
        Box(Modifier.weight(1f), Alignment.CenterStart) {
            if (value.isEmpty() && hint.isNotEmpty()) Txt(hint, style, c.muted, lines = 1)
            BasicTextField(value, onChange, Modifier.fillMaxWidth().focusRequester(requester).onFocusChanged { if (it.isFocused != focused) { focused = it.isFocused; onFocus?.invoke(focused) } }.pointerHoverIcon(PointerIcon.Text), textStyle = style.copy(color = c.text), singleLine = true, cursorBrush = SolidColor(c.accent),
                keyboardOptions = KeyboardOptions(keyboardType = if (number) KeyboardType.Decimal else if (url) KeyboardType.Uri else KeyboardType.Text, imeAction = ImeAction.Go), keyboardActions = KeyboardActions(onAny = { onDone() }))
        }
        end?.invoke(this)
    }
}

/** Um painel solto sobre a mesa: menus, bandeja, visão das janelas. Sempre opaco, para se ler sobre qualquer janela. */
@Composable
fun Panel(modifier: Modifier = Modifier, corner: Dp = 18.dp, pad: Dp = 8.dp, content: @Composable ColumnScope.() -> Unit) {
    val c = Fg.c
    // O clique dentro do painel fica nele: não fecha o painel nem chega à janela de trás.
    Column(modifier.graphicsLayer { shadowElevation = 18.dp.toPx(); shape = RoundedCornerShape(corner); clip = true }.background(c.surface).border(1.dp, c.line.copy(alpha = 0.8f), RoundedCornerShape(corner)).pointerInput(Unit) { awaitPointerEventScope { while (true) { val e = awaitPointerEvent(); if (e.type == PointerEventType.Press || e.type == PointerEventType.Release) e.changes.forEach { it.consume() } } } }.padding(pad), content = content)
}

/** O indicador de rolagem: diz que há mais para baixo, e onde se está. */
@Composable
fun Modifier.thumb(state: ScrollableState): Modifier {
    val c = Fg.c
    return drawWithContent {
        drawContent()
        val (part, at) = when (state) {
            is ScrollState -> { val whole = state.maxValue + size.height; size.height / whole to state.value / whole }
            is LazyListState -> { val i = state.layoutInfo; val n = i.totalItemsCount; if (n == 0 || i.visibleItemsInfo.isEmpty()) 1f to 0f else { val seen = i.visibleItemsInfo.size.toFloat(); val f = state.firstVisibleItemIndex + state.firstVisibleItemScrollOffset / i.visibleItemsInfo[0].size.coerceAtLeast(1).toFloat(); (seen / n) to (f / n) } }
            is LazyGridState -> { val i = state.layoutInfo; val n = i.totalItemsCount; if (n == 0 || i.visibleItemsInfo.isEmpty()) 1f to 0f else (i.visibleItemsInfo.size.toFloat() / n) to (state.firstVisibleItemIndex.toFloat() / n) }
            else -> 1f to 0f
        }
        if (part < 0.985f) { val w = 4.dp.toPx(); val h = (size.height * part).coerceAtLeast(26.dp.toPx()); val y = ((size.height - h) * (at / (1f - part).coerceAtLeast(0.01f))).coerceIn(0f, (size.height - h).coerceAtLeast(0f)); drawRoundRect(c.muted.copy(alpha = 0.45f), Offset(size.width - w - 2.dp.toPx(), y), Size(w, h), CornerRadius(w)) }
    }
}

/** Um selo redondo com ícone, o rosto dos aplicativos da mesa. */
@Composable
fun Badge(glyph: Glyph, tone: Color, size: Dp, modifier: Modifier = Modifier) {
    val c = Fg.c
    val back = remember(tone, c) { if (c.dark) androidx.compose.ui.graphics.lerp(tone, Color.Black, 0.22f) else tone }
    Box(modifier.size(size).clip(RoundedCornerShape(size * 0.30f)).background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(androidx.compose.ui.graphics.lerp(back, Color.White, 0.16f), back))), Alignment.Center) { Icon(glyph, size * 0.56f, Color.White, true) }
}

/** Um aviso discreto dentro de uma janela vazia. */
@Composable
fun Hollow(glyph: Glyph, title: String, text: String, content: @Composable ColumnScope.() -> Unit = {}) = Column(Modifier.width(360.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
    Icon(glyph, 40.dp, Fg.c.accent, true)
    Txt(title, Type.heading, align = androidx.compose.ui.text.style.TextAlign.Center)
    Txt(text, Type.text, Fg.c.muted, align = androidx.compose.ui.text.style.TextAlign.Center)
    Spacer(Modifier.height(2.dp)); content()
}

@Composable fun Dot(color: Color, size: Dp = 8.dp) = Box(Modifier.size(size).background(color, CircleShape))

/** Tamanho de arquivo em palavras curtas. */
fun heft(bytes: Long): String = when { bytes < 1_024 -> "$bytes B"; bytes < 1_048_576 -> "${bytes / 1_024} KB"; bytes < 1_073_741_824 -> tenth(bytes / 1_048_576f) + " MB"; else -> tenth(bytes / 1_073_741_824f) + " GB" }

/** Um lembrete de que falta uma licença, com o botão que a pede. */
@Composable
fun Need(text: String, action: String, onClick: () -> Unit) = Row(Modifier.fillMaxWidth().background(Fg.c.accent.copy(alpha = 0.14f), RoundedCornerShape(12.dp)).padding(horizontal = 14.dp, vertical = 9.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Txt(text, Type.small, modifier = Modifier.weight(1f)); Word(action, primary = true, onClick = onClick) }


/** Nada do que está atrás recebe cliques enquanto isto está na frente. */
fun Modifier.catchAll(): Modifier = pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } } }
