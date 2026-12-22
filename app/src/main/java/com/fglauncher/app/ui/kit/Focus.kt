package com.fglauncher.app.ui.kit

import android.view.KeyEvent as AndroidKey
import android.view.SoundEffectConstants
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.fglauncher.app.core.Motion
import com.fglauncher.app.theme.Fg
import kotlinx.coroutines.flow.first
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * O foco líquido. Em vez de cada item acender e apagar, existe um só realce, que escorre de um item para o outro: a borda
 * da frente chega primeiro e a de trás vem puxada, como uma gota. Em cartões ele é um contorno por cima; em listas e
 * botões, um preenchimento por baixo do texto. O custo é o de um retângulo por quadro, e só enquanto se move.
 */
class Halo {
    private val now = FloatArray(4)
    private val goal = FloatArray(4)
    private val speed = FloatArray(4)
    private val pull = FloatArray(4) { 400f }
    private var radius = 0f
    private var radiusGoal = 0f
    private var solid = 0f
    private var solidGoal = 0f
    private var alpha = 0f
    private var alphaGoal = 0f
    private var owner: Any? = null
    private var fresh = true
    internal var frame by mutableLongStateOf(0L)
    internal var awake by mutableStateOf(false)
    internal var still = false

    fun aim(key: Any, r: Rect, corner: Float, fill: Boolean) {
        val next = floatArrayOf(r.left, r.top, r.right, r.bottom)
        if (owner === key && !fresh) {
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
            if (fresh || alpha < 0.05f || still) { goal.copyInto(now); speed.fill(0f); radius = corner; solid = if (fill) 1f else 0f; fresh = false }
        }
        owner = key
        radiusGoal = corner
        solidGoal = if (fill) 1f else 0f
        alphaGoal = 1f
        awake = true
        frame++
    }

    fun leave(key: Any) {
        if (owner !== key) return
        alphaGoal = 0f
        awake = true
    }

    /** Um passo da mola. Devolve falso quando tudo assentou. */
    internal fun step(dt: Float): Boolean {
        var moving = false
        val steps = 2
        val h = min(dt, 0.034f) / steps
        repeat(steps) {
            for (i in 0..3) {
                val a = (goal[i] - now[i]) * pull[i] - speed[i] * 2f * kotlin.math.sqrt(pull[i]) * 0.86f
                speed[i] += a * h
                now[i] += speed[i] * h
            }
        }
        for (i in 0..3) if (abs(goal[i] - now[i]) > 0.35f || abs(speed[i]) > 6f) moving = true else { now[i] = goal[i]; speed[i] = 0f }
        val k = 1 - kotlin.math.exp(-dt * 16f)
        radius += (radiusGoal - radius) * k
        solid += (solidGoal - solid) * k
        alpha += (alphaGoal - alpha) * (if (alphaGoal == 0f) 1 - kotlin.math.exp(-dt * 20f) else 1 - kotlin.math.exp(-dt * 26f))
        if (abs(alphaGoal - alpha) > 0.01f || abs(solidGoal - solid) > 0.01f || abs(radiusGoal - radius) > 0.3f) moving = true else { alpha = alphaGoal; solid = solidGoal; radius = radiusGoal }
        frame++
        return moving
    }

    internal fun DrawScope.behind(origin: Offset, color: Color) {
        if (alpha < 0.01f || solid < 0.01f) return
        drawRoundRect(color.copy(alpha = alpha * solid), topLeft(origin), size(), CornerRadius(radius))
    }

    internal fun DrawScope.above(origin: Offset, color: Color, light: Color, glow: Boolean) {
        val a = alpha * (1 - solid)
        if (a < 0.01f) return
        val at = topLeft(origin)
        val s = size()
        if (glow) for (i in 3 downTo 1) {
            val w = i * 5.dp.toPx()
            drawRoundRect(color.copy(alpha = a * 0.085f), at - Offset(w / 2, w / 2), Size(s.width + w, s.height + w), CornerRadius(radius + w / 2), style = Stroke(w))
        }
        drawRoundRect(Brush.linearGradient(listOf(light.copy(alpha = a), color.copy(alpha = a), color.copy(alpha = a)), at, at + Offset(s.width, s.height)), at, s, CornerRadius(radius), style = Stroke(2.6.dp.toPx()))
    }

    private fun topLeft(o: Offset) = Offset(min(now[0], now[2]) - o.x, min(now[1], now[3]) - o.y)
    private fun size() = Size(max(1f, abs(now[2] - now[0])), max(1f, abs(now[3] - now[1])))

    private companion object { const val LEAD = 620f; const val TRAIL = 250f }
}

val LocalHalo = compositionLocalOf<Halo?> { null }

@Composable
fun HaloHost(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val halo = remember { Halo() }
    halo.still = Fg.conf.motion == Motion.REDUCED
    var origin by remember { mutableStateOf(Offset.Zero) }
    val color = Fg.c.accent
    val light = Fg.c.text
    val glow = Fg.conf.focusGlow
    LaunchedEffect(halo) {
        while (true) {
            snapshotFlow { halo.awake }.first { it }
            var last = withFrameNanos { it }
            var moving = true
            while (moving) withFrameNanos { t -> moving = halo.step((t - last) / 1e9f); last = t }
            halo.awake = false
        }
    }
    Box(
        modifier.onGloballyPositioned { origin = it.positionInRoot() }.drawWithContent {
            halo.frame
            with(halo) { behind(origin, color) }
            drawContent()
            with(halo) { above(origin, color, light, glow) }
        },
    ) { CompositionLocalProvider(LocalHalo provides halo) { content() } }
}

/** Estado de um item sob o controle: em foco e apertado. */
class Touch { var focused by mutableStateOf(false); var pressed by mutableStateOf(false) }

@Composable fun rememberTouch() = remember { Touch() }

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
    var longDone by remember { mutableStateOf(false) }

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
    return this
        .onGloballyPositioned { spot[0] = it; if (touch.focused) aim() }
        .focusRequester(requester ?: own)
        .onFocusChanged {
            if (it.isFocused == touch.focused) return@onFocusChanged
            touch.focused = it.isFocused
            if (it.isFocused) { aim(); if (sound) view.playSoundEffect(SoundEffectConstants.NAVIGATION_DOWN); focus?.invoke() } else { touch.pressed = false; halo?.leave(key) }
        }
        .onKeyEvent { e ->
            val n = e.nativeKeyEvent
            if (!enabled || n.keyCode !in CONFIRM) return@onKeyEvent false
            when (n.action) {
                AndroidKey.ACTION_DOWN -> {
                    if (n.repeatCount == 0) { touch.pressed = true; longDone = false }
                    else if (touch.pressed && !longDone && long != null) { longDone = true; touch.pressed = false; long?.invoke() }
                    true
                }
                AndroidKey.ACTION_UP -> { val was = touch.pressed; touch.pressed = false; if (was && !longDone) { if (sound) view.playSoundEffect(SoundEffectConstants.CLICK); click() }; true }
                else -> false
            }
        }
        .pointerInput(enabled) {
            if (enabled) detectTapGestures(onLongPress = { long?.invoke() }, onTap = { runCatching { (requester ?: own).requestFocus() }; click() })
        }
        .semantics { role = Role.Button; onClick { click(); true } }
        .focusable(enabled = enabled)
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
