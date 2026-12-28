package com.fglauncher.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.fglauncher.app.Hub
import com.fglauncher.app.core.CardShape
import com.fglauncher.app.core.I18n
import com.fglauncher.app.core.t
import com.fglauncher.app.data.AppArt
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Oklch
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.kit.Glyph
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Icon
import com.fglauncher.app.ui.kit.LocalShade
import com.fglauncher.app.ui.kit.Mola
import com.fglauncher.app.ui.kit.Solid
import com.fglauncher.app.ui.kit.Touch
import com.fglauncher.app.ui.kit.Txt
import com.fglauncher.app.ui.kit.body
import com.fglauncher.app.ui.kit.edge
import com.fglauncher.app.ui.kit.pane
import com.fglauncher.app.ui.kit.rememberMola
import com.fglauncher.app.ui.kit.rememberTouch
import com.fglauncher.app.ui.kit.tv
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date

/** Hora e data, atualizadas na virada do minuto. */
@Composable
fun rememberClock(): Pair<String, String> {
    val h24 = Fg.conf.clock24
    val locale = I18n.locale
    fun read(): Pair<String, String> {
        val now = Date()
        val day = SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(locale, "EEEEdMMMM"), locale).format(now)
        return SimpleDateFormat(if (h24) "HH:mm" else "h:mm", locale).format(now) to day.replaceFirstChar { it.titlecase(locale) }
    }
    var v by remember(h24, locale) { mutableStateOf(read()) }
    LaunchedEffect(h24, locale) { while (true) { v = read(); val c = Calendar.getInstance(); delay(60_000L - c.get(Calendar.SECOND) * 1000L - c.get(Calendar.MILLISECOND) + 20) } }
    return v
}

/** O dia, em poucas letras: "qui., 24 de dez.". */
@Composable
fun rememberDay(): String {
    val locale = I18n.locale
    val clock = rememberClock().first
    return remember(clock, locale) { SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(locale, "EEEdMMM"), locale).format(Date()).replaceFirstChar { it.titlecase(locale) } }
}

@Composable
fun rememberArt(hub: Hub, pkg: String): AppArt? {
    val cover = Fg.conf.covers[pkg]
    val conf = Fg.conf
    val v by produceState(hub.apps.cached(pkg), pkg, cover, conf.cardSize, conf.cardShape) { value = hub.apps.art(pkg) }
    return v
}

/** Largura de um cartão de aplicativo, conforme formato e tamanho escolhidos. */
@Composable
fun cardWidth(): Dp = (if (Fg.conf.cardShape == CardShape.BANNER) 138 else 86).dp * (Fg.conf.cardSize / 100f)

@Composable
fun AppCard(hub: Hub, pkg: String, modifier: Modifier = Modifier, width: Dp = cardWidth(), requester: FocusRequester? = null, moving: Boolean = false, onFocus: (Color) -> Unit = {}, onLong: (() -> Unit)? = null, onClick: () -> Unit) {
    val art = rememberArt(hub, pkg)
    val conf = Fg.conf
    val touch = rememberTouch()
    val name = hub.apps.labelOf(pkg)
    val color = art?.let { Color(it.color) } ?: Fg.c.raised
    val banner = conf.cardShape == CardShape.BANNER
    val round = conf.cardShape == CardShape.CIRCLE
    val height = if (banner) width * 0.5625f else width
    Column(modifier.width(width), Arrangement.spacedBy(9.dp), Alignment.CenterHorizontally) {
        CardFrame(touch, Modifier.semantics { contentDescription = name }.size(width, height), if (round) height / 2 else conf.corner.dp, requester, moving, onLong, { onFocus(color) }, onClick) {
            if (banner && art?.banner != null) Image(remember(art) { art.banner.asImageBitmap() }, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else if (art != null) {
                if (banner) Row(Modifier.fillMaxSize().background(remember(color) { cover(color) }).padding(horizontal = 12.dp), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) {
                    art.icon?.let { Image(remember(it) { it.asImageBitmap() }, null, Modifier.size(height * 0.50f).clip(RoundedCornerShape(10.dp))) }
                    Txt(name, Type.label.copy(fontSize = Type.small.fontSize, lineHeight = Type.small.lineHeight), Color.White, lines = 3)
                } else art.icon?.let { Image(remember(it) { it.asImageBitmap() }, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            }
            if (pkg in conf.locked) Box(Modifier.align(Alignment.TopEnd).padding(6.dp).size(20.dp).background(Color.Black.copy(alpha = 0.6f), CircleShape), Alignment.Center) { Icon(Ic.lock, 12.dp, Color.White, true) }
        }
        if (conf.showLabels) CardLabel(name, touch)
    }
}

/** O nome embaixo de um cartão: acende e desce um pouco quando ele cresce. */
@Composable
fun CardLabel(name: String, touch: Touch) = Txt(name, Type.small, Fg.c.text.copy(alpha = if (LocalShade.current != null) 0.94f else if (Fg.c.dark) 0.66f else 0.74f), Modifier.fillMaxWidth().graphicsLayer { translationY = 5.dp.toPx() * touch.heat.value }, lines = 1, align = TextAlign.Center, slide = touch.rested, heat = touch.heat, hot = Fg.c.text)

/** Fundo da capa quando o aplicativo não traz arte larga: a cor do ícone, escurecida até o texto branco ficar legível. */
internal fun cover(c: Color): Brush {
    val argb = android.graphics.Color.rgb((c.red * 255).toInt(), (c.green * 255).toInt(), (c.blue * 255).toInt())
    val (_, chroma, hue) = Oklch.of(argb)
    return Brush.linearGradient(listOf(Color(Oklch.argb(0.52, chroma.coerceAtMost(0.17), hue)), Color(Oklch.argb(0.40, chroma.coerceAtMost(0.15), hue + 12))))
}

/** Cartão de base: cresce em foco, afunda ao apertar e recebe uma passada de luz. Nada disso refaz o conteúdo dele. */
@Composable
fun CardFrame(touch: Touch, modifier: Modifier, corner: Dp, requester: FocusRequester? = null, moving: Boolean = false, onLong: (() -> Unit)? = null, onFocus: (() -> Unit)? = null, onClick: () -> Unit, content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit) {
    val grow = 1.09f
    val lift = rememberMola(if (moving) 1f else 0f, 700f, 0.8f)
    val still = Fg.conf.motion == com.fglauncher.app.core.Motion.REDUCED
    Box(
        modifier.tv(touch, corner, grow = if (moving) 1.16f else grow, requester = requester, onLong = onLong, onFocus = onFocus, onClick = onClick)
            .graphicsLayer { val s = 1f + (grow - 1f) * touch.heat.value + 0.07f * lift.value - 0.06f * touch.push.value; scaleX = s; scaleY = s; shape = RoundedCornerShape(corner); clip = true }.background(Fg.c.raised),
    ) {
        Solid { content() }
        // A luz atravessa a capa uma vez, na chegada do foco. É uma faixa pronta que desliza.
        if (!still) Box(Modifier.matchParentSize().graphicsLayer {
            val k = touch.heat.value
            alpha = if (touch.heat.goal > 0.5f && k > 0.02f && k < 0.985f) 1f else 0f
            translationX = size.width * (k * 1.9f - 0.95f); compositingStrategy = CompositingStrategy.ModulateAlpha
        }.background(Shine))
    }
}

private val Shine = Brush.linearGradient(0.30f to Color.Transparent, 0.5f to Color.White.copy(alpha = 0.34f), 0.70f to Color.Transparent)

/** Cartão de ação, entrada ou câmera: ícone em cima, nome embaixo. */
@Composable
fun GlyphCard(glyph: Glyph, label: String, detail: String? = null, modifier: Modifier = Modifier, on: Boolean = false, width: Dp = 110.dp, height: Dp = 74.dp, requester: FocusRequester? = null, moving: Boolean = false, onLong: (() -> Unit)? = null, onFocus: (() -> Unit)? = null, onClick: () -> Unit) {
    val touch = rememberTouch()
    val c = Fg.c
    val glass = Fg.conf.glass > 0
    val hot = c.onAccent
    val back = if (glass) Color.Transparent else if (on) lerp(c.surface, c.accent, 0.20f).copy(alpha = 0.86f) else c.glassLow
    Column(
        modifier.size(width, height).then(if (glass) Modifier.pane(18.dp, strong = false, heat = touch.heat) else Modifier.edge(18.dp, touch.heat, on)).body(touch, 18.dp, back).tv(touch, 18.dp, fill = true, requester = requester, onLong = onLong, onFocus = onFocus, onClick = onClick).padding(horizontal = 12.dp, vertical = 10.dp),
        Arrangement.SpaceBetween,
    ) {
        // Na mão, o ícone fica entre duas setas: é para os lados que ele anda.
        if (moving) Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) { Icon(Ic.left, 17.dp, hot, true); Icon(glyph, 21.dp, hot, true); Icon(Ic.right, 17.dp, hot, true) }
        else Icon(glyph, 21.dp, if (on) c.accent else c.text, on, heat = touch.heat, hot = hot)
        // Ligado e sem vidro, o cartão é de cor quase cheia, e a letra não está mais sobre a foto.
        CompositionLocalProvider(LocalShade provides LocalShade.current?.takeIf { glass || !on }) { Column {
            Txt(label, Type.small, c.text, lines = if (detail == null) 2 else 1, heat = touch.heat, hot = hot)
            if (detail != null) Txt(detail, Type.small.copy(fontSize = Type.small.fontSize * 0.86f), c.muted, lines = 1, heat = touch.heat, hot = c.onAccentSoft)
        } }
    }
}

/** Falso onde a própria rolagem muda o lugar dos itens dentro do grupo, como numa fileira que só monta o que está à vista. */
val LocalGlide = staticCompositionLocalOf { true }

/** Um item que trocou de lugar desliza até o novo, em vez de saltar. */
@Composable
fun Modifier.glide(): Modifier {
    if (!LocalGlide.current) return this
    val x = remember { Mola(0f, 500f, 0.85f, 0.5f) }
    val last = remember { floatArrayOf(Float.NaN) }
    return onPlaced { val at = it.positionInParent().x; if (!last[0].isNaN() && last[0] != at) x.push(last[0] - at); last[0] = at }.graphicsLayer { translationX = x.value }
}

fun greeting(name: String): String {
    val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    val hello = when (h) { in 5..11 -> t("Bom dia"); in 12..17 -> t("Boa tarde"); else -> t("Boa noite") }
    return if (name.isBlank()) hello else "$hello, $name"
}
