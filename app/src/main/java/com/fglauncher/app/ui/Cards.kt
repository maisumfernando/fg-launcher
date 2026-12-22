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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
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
import com.fglauncher.app.ui.kit.Touch
import com.fglauncher.app.ui.kit.Txt
import com.fglauncher.app.ui.kit.ease
import com.fglauncher.app.ui.kit.rememberTouch
import com.fglauncher.app.ui.kit.tint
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

@Composable
fun rememberArt(hub: Hub, pkg: String): AppArt? {
    val cover = Fg.conf.covers[pkg]
    val v by produceState(hub.apps.cached(pkg), pkg, cover) { value = hub.apps.art(pkg) }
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
        CardFrame(touch, Modifier.size(width, height), if (round) height / 2 else conf.corner.dp, requester, moving, onLong, { onFocus(color) }, onClick) {
            if (banner && art?.banner != null) Image(art.banner.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else if (art != null) {
                if (banner) Row(Modifier.fillMaxSize().background(cover(color)).padding(horizontal = 12.dp), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) {
                    art.icon?.let { Image(it.asImageBitmap(), null, Modifier.size(height * 0.50f).clip(RoundedCornerShape(10.dp))) }
                    Txt(name, Type.label.copy(fontSize = Type.small.fontSize, lineHeight = Type.small.lineHeight), Color.White, lines = 3)
                } else art.icon?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            }
            if (pkg in conf.locked) Box(Modifier.align(Alignment.TopEnd).padding(6.dp).size(20.dp).background(Color.Black.copy(alpha = 0.6f), CircleShape), Alignment.Center) { Icon(Ic.lock, 12.dp, Color.White, true) }
        }
        if (conf.showLabels) {
            val a = ease(if (touch.focused || moving) 1f else 0.62f)
            Txt(name, Type.small, Fg.c.text.copy(alpha = a.coerceIn(0f, 1f)), Modifier.fillMaxWidth(), lines = 1, align = TextAlign.Center, slide = touch.focused)
        }
    }
}

/** Fundo da capa quando o aplicativo não traz arte larga: a cor do ícone, escurecida até o texto branco ficar legível. */
private fun cover(c: Color): Brush {
    val argb = android.graphics.Color.rgb((c.red * 255).toInt(), (c.green * 255).toInt(), (c.blue * 255).toInt())
    val (_, chroma, hue) = Oklch.of(argb)
    return Brush.linearGradient(listOf(Color(Oklch.argb(0.46, chroma.coerceAtMost(0.13), hue)), Color(Oklch.argb(0.27, chroma.coerceAtMost(0.09), hue))))
}

/** Cartão de base: cresce em foco, afunda ao apertar e recebe uma passada de luz. */
@Composable
fun CardFrame(touch: Touch, modifier: Modifier, corner: Dp, requester: FocusRequester? = null, moving: Boolean = false, onLong: (() -> Unit)? = null, onFocus: (() -> Unit)? = null, onClick: () -> Unit, content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit) {
    val grow = 1.09f
    val s = ease(when { touch.pressed -> 1.02f; moving -> 1.16f; touch.focused -> grow; else -> 1f })
    val shine = ease(if (touch.focused) 1f else 0f, 60f, 1f)
    Box(
        modifier.tv(touch, corner, grow = if (moving) 1.16f else grow, requester = requester, onLong = onLong, onFocus = onFocus, onClick = onClick)
            .graphicsLayer { scaleX = s; scaleY = s; shape = RoundedCornerShape(corner); clip = true }.background(Fg.c.raised)
            .drawWithContent {
                drawContent()
                // A luz atravessa a capa uma vez, na chegada do foco.
                if (shine > 0.02f && shine < 0.98f) {
                    val x = size.width * (shine * 2.2f - 0.6f)
                    drawRect(Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.26f), Color.Transparent), Offset(x - size.width * 0.35f, 0f), Offset(x, size.height * 0.8f)))
                }
            },
        content = content,
    )
}

/** Cartão de ação, entrada ou câmera: ícone em cima, nome embaixo. */
@Composable
fun GlyphCard(glyph: Glyph, label: String, detail: String? = null, on: Boolean = false, width: Dp = 116.dp, height: Dp = 74.dp, requester: FocusRequester? = null, moving: Boolean = false, onLong: (() -> Unit)? = null, onFocus: (() -> Unit)? = null, onClick: () -> Unit) {
    val touch = rememberTouch()
    val c = Fg.c
    val ink = tint(if (touch.focused) c.onAccent else if (on) c.accent else c.text)
    val s = ease(if (touch.pressed) 0.95f else if (moving) 1.1f else 1f)
    Column(
        Modifier.size(width, height).graphicsLayer { scaleX = s; scaleY = s }.clip(RoundedCornerShape(18.dp)).background(if (touch.focused) Color.Transparent else c.glassLow).tv(touch, 18.dp, fill = true, requester = requester, onLong = onLong, onFocus = onFocus, onClick = onClick).padding(12.dp),
        Arrangement.SpaceBetween,
    ) {
        Icon(glyph, 22.dp, ink, touch.focused || on)
        Column {
            Txt(label, Type.small, ink, lines = if (detail == null) 2 else 1)
            if (detail != null) Txt(detail, Type.small.copy(fontSize = Type.small.fontSize * 0.86f), if (touch.focused) ink.copy(alpha = 0.8f) else c.muted, lines = 1)
        }
    }
}

fun greeting(name: String): String {
    val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    val hello = when (h) { in 5..11 -> t("Bom dia"); in 12..17 -> t("Boa tarde"); else -> t("Boa noite") }
    return if (name.isBlank()) hello else "$hello, $name"
}
