package com.fglauncher.app.ui.kit

import android.view.KeyEvent as AndroidKey
import android.view.SoundEffectConstants
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.fglauncher.app.mouse.Right
import com.fglauncher.app.theme.Colors
import com.fglauncher.app.theme.Fg
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * O foco líquido. Em vez de cada item acender e apagar, existe um só realce, que escorre de um item para o outro: a borda
 * da frente chega primeiro e a de trás vem puxada, como uma gota. Em cartões ele é um contorno por cima; em listas e
 * botões, um preenchimento por baixo do texto. Mora numa folha própria, do tamanho dele: mover o realce não refaz a tela.
 */
class Halo : Moving {
    private val now = FloatArray(4)
    private val goal = FloatArray(4)
    private val speed = FloatArray(4)
    private val pull = FloatArray(4) { LEAD }
    private var radius = 0f
    private var radiusGoal = 0f
    private var solid = 0f
    private var solidGoal = 0f
    private var alpha = 0f
    private var alphaGoal = 0f
    private var owner: Any? = null
    private var fresh = true
    private val frame = mutableIntStateOf(0)
    internal var origin = Offset.Zero

    fun aim(key: Any, r: Rect, corner: Float, fill: Boolean) {
        val same = owner === key && !fresh
        // Quem volta ao mesmo item, depois de fechar uma janela, encontra o realce apagado: aí ele precisa acender de novo.
        if (same && alphaGoal == 1f && goal[0] == r.left && goal[1] == r.top && goal[2] == r.right && goal[3] == r.bottom) return
        val next = floatArrayOf(r.left, r.top, r.right, r.bottom)
        if (same) {
            // O mesmo item se mexeu com a rolagem: o realce vai junto, sem atraso.
            for (i in 0..3) { now[i] += next[i] - goal[i]; goal[i] = next[i] }
        } else {
            val dx = next[0] + next[2] - goal[0] - goal[2]
            val dy = next[1] + next[3] - goal[1] - goal[3]
            next.copyInto(goal)
            pull[0] = if (dx < 0) LEAD else TRAIL; pull[2] = if (dx > 0) LEAD else TRAIL
            pull[1] = if (dy < 0) LEAD else TRAIL; pull[3] = if (dy > 0) LEAD else TRAIL
            if (abs(dx) < 1f) { pull[0] = LEAD; pull[2] = LEAD }
            if (abs(dy) < 1f) { pull[1] = LEAD; pull[3] = LEAD }
            if (fresh || alpha < 0.05f || Pulse.pace <= 0f) { goal.copyInto(now); speed.fill(0f); radius = corner; solid = if (fill) 1f else 0f; fresh = false }
        }
        owner = key
        radiusGoal = corner
        solidGoal = if (fill) 1f else 0f
        alphaGoal = 1f
        frame.intValue++
        if (!same || moving()) Pulse.wake(this) else Snapshot.sendApplyNotifications()
    }

    fun leave(key: Any) {
        if (owner !== key) return
        alphaGoal = 0f
        Pulse.wake(this)
    }

    private fun moving() = abs(alphaGoal - alpha) > 0.01f || (0..3).any { abs(goal[it] - now[it]) > 0.35f }

    override fun step(dt: Float): Boolean {
        var going = false
        val h = dt / 6
        for (i in 0..3) {
            val brake = 2f * sqrt(pull[i]) * 0.92f
            repeat(6) { speed[i] += ((goal[i] - now[i]) * pull[i] - speed[i] * brake) * h; now[i] += speed[i] * h }
            if (abs(goal[i] - now[i]) > 0.35f || abs(speed[i]) > 8f) going = true else { now[i] = goal[i]; speed[i] = 0f }
        }
        val k = 1 - exp(-dt * 26f)
        radius += (radiusGoal - radius) * k
        solid += (solidGoal - solid) * k
        alpha += (alphaGoal - alpha) * (1 - exp(-dt * 34f))
        if (abs(alphaGoal - alpha) > 0.01f || abs(solidGoal - solid) > 0.01f || abs(radiusGoal - radius) > 0.3f) going = true else { alpha = alphaGoal; solid = solidGoal; radius = radiusGoal }
        frame.intValue++
        return going
    }

    /** O quanto deste realce cabe a cada folha: preenchimento por baixo, contorno por cima. */
    private fun share(under: Boolean) = alpha * if (under) solid else 1 - solid

    /** A folha que contém o realce, em pixels a partir da origem do grupo, com folga para o brilho. */
    internal fun sheet(under: Boolean, margin: Int): IntRect? {
        frame.intValue
        if (share(under) < 0.01f) return null
        val m = if (under) 2 else margin
        val l = min(now[0], now[2]) - origin.x; val t = min(now[1], now[3]) - origin.y
        // O tamanho anda em degraus: assim a folha quase nunca precisa ser refeita, só deslizada.
        fun up(v: Float) = ((v.toInt() + 2 * m + STEP) / STEP + 1) * STEP
        return IntRect(IntOffset(floor(l).toInt() - m, floor(t).toInt() - m), IntSize(up(abs(now[2] - now[0])), up(abs(now[3] - now[1]))))
    }

    internal fun DrawScope.paint(under: Boolean, margin: Int, c: Colors, glow: Boolean, glass: Float) {
        val box = sheet(under, margin) ?: return
        if (Cut.on("realce")) return
        val a = share(under)
        val at = Offset(min(now[0], now[2]) - origin.x - box.left, min(now[1], now[3]) - origin.y - box.top)
        val s = Size(max(1f, abs(now[2] - now[0])), max(1f, abs(now[3] - now[1])))
        if (under) {
            drawRoundRect(c.accent.copy(alpha = a), at, s, CornerRadius(radius))
            if (glass > 0f) {
                // Sobre um destaque escuro a letra é clara, e o brilho não pode chegar perto dela.
                drawRoundRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = a * (if (c.dark) 0.42f else 0.14f) * glass), Color.Transparent), at.y, at.y + s.height * 0.62f), at, s, CornerRadius(radius))
                val e = 1.dp.toPx()
                drawRoundRect(Color.White.copy(alpha = a * 0.55f * glass), at + Offset(e / 2, e / 2), Size(s.width - e, s.height - e), CornerRadius(radius), style = Stroke(e))
            }
            return
        }
        if (glow) for (i in 3 downTo 1) {
            val w = i * 4.6f.dp.toPx()
            drawRoundRect(c.accent.copy(alpha = a * 0.095f), at - Offset(w / 2, w / 2), Size(s.width + w, s.height + w), CornerRadius(radius + w / 2), style = Stroke(w))
        }
        val ring = Brush.linearGradient(listOf(c.text.copy(alpha = a), c.accent.copy(alpha = a), c.accent.copy(alpha = a)), at, at + Offset(s.width, s.height))
        drawRoundRect(ring, at, s, CornerRadius(radius), style = Stroke(2.8f.dp.toPx()))
    }

    private companion object { const val LEAD = 1500f; const val TRAIL = 560f; const val STEP = 24 }
}

val LocalHalo = compositionLocalOf<Halo?> { null }

/** Verdadeiro onde quem manda é um ponteiro: o item clareia sob ele, e o botão direito faz o que segurar OK faz. */
val LocalHover = compositionLocalOf { false }

/**
 * No modo desktop, o realce de foco só aparece para quem anda pelas janelas com o Tab ou as setas de um teclado. Com o
 * ponteiro na mão, quem mostra onde se está é ele mesmo.
 */
object Lead {
    var keys by mutableStateOf(false)
    /** O começo do último toque que o assistente já viu terminar. */
    @Volatile var lifted = 0L
}

/**
 * O que está aceso sob o ponteiro. Depois de um clique, o Compose nem sempre avisa que o ponteiro foi embora, e o botão
 * ficaria aceso. Por isso, a cada movimento, quem está aceso confere se o ponteiro ainda está sobre ele.
 */
object Glow {
    class Lit(val spot: () -> LayoutCoordinates?, val off: () -> Unit)
    private val lit = ArrayList<Lit>()
    fun add(l: Lit) { if (l !in lit) lit += l }
    fun drop(l: Lit) { lit -= l }
    /** O ponteiro está neste ponto da tela. */
    fun sweep(x: Float, y: Float) {
        for (i in lit.indices.reversed()) {
            val l = lit.getOrNull(i) ?: continue; val s = l.spot()?.takeIf { it.isAttached }
            val at = s?.localToScreen(Offset.Zero); val to = s?.localToScreen(Offset(s.size.width.toFloat(), s.size.height.toFloat()))
            if (at == null || to == null || x < at.x - 1 || y < at.y - 1 || x > to.x + 1 || y > to.y + 1) { lit.remove(l); l.off() }
        }
    }
}

/** Falso nas telas que ficam prontas nos bastidores, à espera de serem abertas. */
val LocalActive = compositionLocalOf { true }

@Composable
fun HaloHost(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val halo = remember { Halo() }
    Box(modifier.onGloballyPositioned { halo.origin = it.positionInRoot() }) {
        HaloSheet(halo, true, Modifier.align(AbsoluteAlignment.TopLeft))
        CompositionLocalProvider(LocalHalo provides halo) { content() }
        HaloSheet(halo, false, Modifier.align(AbsoluteAlignment.TopLeft))
    }
}

/** A folha do realce. Para o resto da tela ela tem tamanho zero: crescer ou andar não mexe com mais ninguém. */
@Composable
private fun HaloSheet(halo: Halo, under: Boolean, modifier: Modifier) {
    val c = Fg.c
    val glow = Fg.conf.focusGlow
    val glass = Fg.conf.glass / 100f
    val margin = with(LocalDensity.current) { 18.dp.roundToPx() }
    Layout({ Spacer(Modifier.drawBehind { with(halo) { paint(under, margin, c, glow, glass) } }) }, modifier) { m, _ ->
        val box = halo.sheet(under, margin)
        val p = if (box == null) null else m[0].measure(Constraints.fixed(box.width, box.height))
        layout(0, 0) { if (box != null) p?.placeWithLayer(box.left, box.top) { if (Cut.on("recorte")) clip = true } }
    }
}

/** Estado de um item sob o controle. [heat] e [push] são lidos só ao desenhar; [rested] vira verdadeiro quando o foco para nele. */
class Touch {
    var focused by mutableStateOf(false)
        internal set
    var pressed by mutableStateOf(false)
        internal set
    var rested by mutableStateOf(false)
        private set
    val heat = Mola(0f, 1500f)
    val push = Mola(0f, 2600f, 0.8f)
    private val settle = Runnable { rested = true }

    internal fun focus(on: Boolean) {
        focused = on
        heat.to(if (on) 1f else 0f)
        clock.removeCallbacks(settle)
        if (on) clock.postDelayed(settle, 700) else { if (rested) rested = false; press(false) }
    }

    internal fun press(on: Boolean) { pressed = on; push.to(if (on) 1f else 0f) }

    private companion object { val clock = android.os.Handler(android.os.Looper.getMainLooper()) }
}

@Composable fun rememberTouch() = remember { Touch() }

/**
 * Lembra o item em foco de uma camada da tela (o conteúdo, uma janela por cima dele) ou de uma lista. Quando o que estava na
 * frente fecha, ou a seta volta para a lista, o foco cai exatamente nesse item. Pedir o foco à tela inteira não serve: o Android escolheria o mais próximo do canto.
 */
class Nest(private val outer: Nest? = null) {
    private var at: FocusRequester? = null
    private var touch: Touch? = null
    /**
     * Há uma janela por cima. Até o foco voltar, nada muda aqui: quando uma janela fecha, o sistema dá o foco, por um
     * instante, ao primeiro item da tela, e ele tomaria o lugar do item de antes.
     */
    internal var over = false
        set(v) { if (field && !v) coming = true; field = v }
    /** A janela de cima fechou, e o foco ainda não voltou ao item de antes. */
    internal var coming = false
        private set
    private var asking = false
    /**
     * Ninguém de fora pode dar o foco a esta camada: há uma janela por cima, ou ela acabou de fechar e o item de antes ainda vai
     * pedi-lo. O instante em que o sistema escolhia o primeiro item bastava para a tela rolar até ele e ali ficar, com o item em
     * foco fora da vista.
     */
    internal val shielded get() = over || coming && !asking
    private var late: (() -> Unit)? = null
    private val shut: Nest? get() = if (over || coming) this else outer?.shut
    /** [seen] é o que o item faz ao ganhar o foco. */
    internal fun mark(to: FocusRequester, by: Touch, seen: () -> Unit = {}) {
        shut?.let { it.late = { if (by.focused) mark(to, by, seen) }; return }
        at = to; touch = by; outer?.mark(to, by); seen()
    }
    /**
     * A janela de cima fechou: devolve o foco ao item de antes. Um grupo que está sem foco desvia o pedido para o item que ele
     * mesmo lembra, ou para o primeiro. Depois do desvio o grupo já tem o foco, e o pedido repetido chega ao item certo.
     */
    internal suspend fun restore(): Boolean = try {
        val to = at; val by = touch; val other = next; next = null
        if (other != null && lead(other)) true
        else {
        if (to != null && by != null) for (i in 1..4) {
            asking = true
            repeat(4) { runCatching { to.requestFocus() } }
            asking = false
            if (by.focused) break
            withFrameNanos { }
            if (by.focused) break
        }
        by?.focused == true
        }
    } finally {
        coming = false; asking = false
        if (!over) late?.let { late = null; it() }
    }
    private var next: FocusRequester? = null
    /** Quando a janela de cima fechar, o foco vai para [to], e não para o item de antes: ele mudou de lugar ou saiu da tela. */
    fun then(to: FocusRequester) { next = to }
    private suspend fun lead(to: FocusRequester): Boolean {
        for (i in 1..5) {
            asking = true
            // Pelo mesmo motivo de baixo, mais de uma vez: o grupo desvia o primeiro pedido.
            var ok = false; repeat(4) { ok = runCatching { to.requestFocus() }.getOrDefault(false) }
            asking = false
            if (ok) return true
            withFrameNanos { }
        }
        return false
    }
    /** Leva o foco ao item de antes. Verdadeiro se ele ainda existe e aceitou. */
    internal fun go(): Boolean = at?.let { runCatching { it.requestFocus() }.getOrDefault(false) } ?: false
    /** Verdadeiro se o item ainda existe e ficou com o foco. */
    fun back(): Boolean { runCatching { at?.requestFocus() }; return touch?.focused == true }
}
val LocalNest = staticCompositionLocalOf<Nest?> { null }

/**
 * Torna qualquer coisa clicável pelo controle remoto, pelo ponteiro e por leitores de tela, com o realce líquido.
 * [grow] é quanto o desenho cresce em foco, para o contorno acompanhar. Segurar OK chama [onLong].
 */
@Composable
fun Modifier.tv(
    touch: Touch,
    corner: Dp = 14.dp,
    fill: Boolean = false,
    grow: Float = 1f,
    gap: Dp = 4.dp,
    enabled: Boolean = true,
    requester: FocusRequester? = null,
    onLong: (() -> Unit)? = null,
    onFocus: (() -> Unit)? = null,
    onClick: () -> Unit,
): Modifier {
    val halo = LocalHalo.current
    val view = LocalView.current
    val sound = Fg.conf.clickSound
    val density = LocalDensity.current
    val click by rememberUpdatedState(onClick)
    val long by rememberUpdatedState(onLong)
    val focus by rememberUpdatedState(onFocus)
    val key = remember { Any() }
    val spot = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val own = remember { FocusRequester() }
    val held = remember { booleanArrayOf(false) }
    val asked = remember { longArrayOf(0L) }
    val nest = LocalNest.current

    fun aim() {
        val c = spot[0]?.takeIf { it.isAttached } ?: return
        val at = c.positionInRoot()
        val w = c.size.width.toFloat()
        val h = c.size.height.toFloat()
        val g = if (fill) 0f else with(density) { gap.toPx() }
        val ex = w * (grow - 1) / 2 + g
        val ey = h * (grow - 1) / 2 + g
        halo?.aim(key, Rect(at.x - ex, at.y - ey, at.x + w + ex, at.y + h + ey), with(density) { corner.toPx() } * grow + g, fill)
    }
    DisposableEffect(halo) { onDispose { halo?.leave(key) } }
    val hover = LocalHover.current
    val here = remember { booleanArrayOf(false) }
    /** Acende ou apaga o realce conforme o item tem o foco e quem está mandando. */
    fun show() {
        val on = here[0] && (!hover || Lead.keys)
        if (on == touch.focused) return
        touch.focus(on)
        if (on) aim() else halo?.leave(key)
    }
    if (hover) { val lead = Lead.keys; androidx.compose.runtime.SideEffect { if (lead == Lead.keys) show() } }
    return (if (hover) hovered(corner, enabled) { long?.invoke() } else this)
        .onGloballyPositioned { spot[0] = it; if (touch.focused) aim() }
        .focusRequester(requester ?: own)
        .onFocusChanged {
            if (it.isFocused == here[0]) return@onFocusChanged
            here[0] = it.isFocused; show()
            if (it.isFocused) {
                val seen = { if (sound && touch.focused) view.playSoundEffect(SoundEffectConstants.NAVIGATION_DOWN); focus?.invoke(); Unit }
                if (nest == null) seen() else nest.mark(requester ?: own, touch, seen)
            }
        }
        .onKeyEvent { e ->
            val n = e.nativeKeyEvent
            if (n.keyCode !in CONFIRM) return@onKeyEvent false
            if (!enabled) { touch.press(false); return@onKeyEvent true }
            when (n.action) {
                AndroidKey.ACTION_DOWN -> {
                    if (n.repeatCount == 0) { touch.press(true); held[0] = false }
                    // As teclas passam antes pelo assistente. Se a tela engasga no meio de um toque curto, o Android ainda não soube que o botão subiu e o
                    // repete, como se estivesse seguro: abria o menu em vez de fazer o que se pediu. A pergunta espera a vez do assistente contar que ele subiu.
                    else if (touch.pressed && !held[0] && long != null && asked[0] != n.downTime) {
                        val since = n.downTime; asked[0] = since
                        view.post { if (touch.pressed && !held[0] && asked[0] == since && Lead.lifted != since) { held[0] = true; touch.press(false); long?.invoke() } }
                    }
                    true
                }
                AndroidKey.ACTION_UP -> { val was = touch.pressed; touch.press(false); if (was && !held[0]) { if (sound) view.playSoundEffect(SoundEffectConstants.CLICK); click() }; true }
                else -> false
            }
        }
        .pointerInput(enabled) {
            // O botão direito do mouse é o mesmo que segurar OK. Num item sem opções ele não faz nada aqui, e a tela abre o menu dela.
            if (enabled) detectTapGestures(onLongPress = { if (long != null) Right.taken = true; long?.invoke() }, onTap = { runCatching { (requester ?: own).requestFocus() }; if (!Right.on) click() else long?.let { Right.taken = true; it() } })
        }
        .semantics { role = Role.Button; onClick { click(); true } }
        // Desligado, o item só não age: se perdesse o foco, o controle o pularia sem explicação, ou ficaria sem lugar nenhum.
        .focusable()
}

private val CONFIRM = setOf(AndroidKey.KEYCODE_DPAD_CENTER, AndroidKey.KEYCODE_ENTER, AndroidKey.KEYCODE_NUMPAD_ENTER, AndroidKey.KEYCODE_BUTTON_A)

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
/** Mantém o item em foco sempre no mesmo ponto da tela: os olhos param e a lista é que anda. */
@Composable
fun Pivot(fraction: Float, content: @Composable () -> Unit) {
    val spec = remember(fraction) {
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
                val target = (containerSize * fraction).coerceAtMost((containerSize - size).coerceAtLeast(0f))
                return offset - target
            }
        }
    }
    CompositionLocalProvider(LocalBringIntoViewSpec provides spec, content = content)
}

/** O brilho de quem está sob o ponteiro. Nada é refeito: só a folha do item é pintada de novo. */
@Composable
private fun Modifier.hovered(corner: Dp, enabled: Boolean, onRight: () -> Unit): Modifier {
    val heat = remember { Mola(0f, 1800f) }
    val hue = Fg.c.accent
    val right by rememberUpdatedState(onRight)
    val spot = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val lit = remember { Glow.Lit({ spot[0] }) { heat.to(0f) } }
    DisposableEffect(Unit) { onDispose { Glow.drop(lit) } }
    return onGloballyPositioned { spot[0] = it }.drawWithContent { drawContent(); val a = heat.value.coerceIn(0f, 1f) * 0.15f; if (a > 0.004f) drawRoundRect(hue.copy(alpha = a), cornerRadius = CornerRadius(corner.toPx())) }
        .pointerInput(enabled) {
            if (enabled) awaitPointerEventScope { while (true) {
                val e = awaitPointerEvent(PointerEventPass.Initial)
                when (e.type) {
                    PointerEventType.Enter -> { heat.to(1f); Glow.add(lit) }
                    PointerEventType.Exit -> { heat.to(0f); Glow.drop(lit) }
                    PointerEventType.Press -> if (e.buttons.isSecondaryPressed) { e.changes.forEach { it.consume() }; right() }
                }
            } }
        }
}
