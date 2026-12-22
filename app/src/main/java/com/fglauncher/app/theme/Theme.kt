package com.fglauncher.app.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.fglauncher.app.R
import com.fglauncher.app.core.Config
import com.fglauncher.app.core.LightMode
import com.fglauncher.app.core.Motion
import java.util.Calendar

@Immutable
data class Colors(
    val dark: Boolean,
    val base: Color,
    val surface: Color,
    val raised: Color,
    val line: Color,
    val text: Color,
    val muted: Color,
    val accent: Color,
    val onAccent: Color,
    val second: Color,
    val deep: Color,
    val swirl: Color,
    val danger: Color,
) {
    /** Vidro: a superfície deixa passar um pouco do papel de parede. */
    val glass: Color get() = surface.copy(alpha = if (dark) 0.80f else 0.84f)
    val glassLow: Color get() = surface.copy(alpha = if (dark) 0.52f else 0.62f)
}

@OptIn(ExperimentalTextApi::class)
private fun family(res: Int, weights: IntRange) = FontFamily(
    listOf(300, 400, 500, 600, 700, 800).filter { it in weights }.map { w -> Font(res, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w))) },
)

private val display = family(R.font.red_hat_display, 300..800)
private val body = family(R.font.red_hat_text, 300..700)

object Type {
    val clock = TextStyle(fontFamily = display, fontWeight = FontWeight(500), fontSize = 104.sp, letterSpacing = (-0.045).em, lineHeight = 104.sp, fontFeatureSettings = "tnum")
    val hero = TextStyle(fontFamily = display, fontWeight = FontWeight(600), fontSize = 38.sp, letterSpacing = (-0.022).em, lineHeight = 43.sp)
    val title = TextStyle(fontFamily = display, fontWeight = FontWeight(600), fontSize = 25.sp, letterSpacing = (-0.014).em, lineHeight = 30.sp)
    val heading = TextStyle(fontFamily = display, fontWeight = FontWeight(600), fontSize = 18.sp, letterSpacing = (-0.006).em, lineHeight = 23.sp)
    val label = TextStyle(fontFamily = body, fontWeight = FontWeight(500), fontSize = 15.sp, lineHeight = 20.sp)
    val text = TextStyle(fontFamily = body, fontWeight = FontWeight(400), fontSize = 14.sp, lineHeight = 20.sp)
    val small = TextStyle(fontFamily = body, fontWeight = FontWeight(500), fontSize = 12.sp, lineHeight = 16.sp)
}

val LocalColors = compositionLocalOf<Colors> { error("Sem tema") }
val LocalConfig = staticCompositionLocalOf { Config() }

/** Atalhos de leitura: `Fg.c.accent`, `Fg.conf.corner`. */
object Fg {
    val c: Colors @Composable get() = LocalColors.current
    val conf: Config @Composable get() = LocalConfig.current
}

/** No automático, claro das 6h30 às 18h. */
fun Config.isDark(now: Calendar = Calendar.getInstance()): Boolean = when (light) {
    LightMode.DARK -> true
    LightMode.LIGHT -> false
    LightMode.AUTO -> (now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)) !in 390 until 1080
}

@Composable
fun FgTheme(config: Config, dark: Boolean = config.isDark(), content: @Composable () -> Unit) {
    val p = remember(config.theme, dark) { Palette.of(Themes.byId(config.theme), dark) }
    // A troca de tema derrete uma paleta na outra, em vez de piscar.
    val spec = tween<Color>(if (config.motion == Motion.REDUCED) 0 else 620)
    @Composable fun a(v: Int): Color { val x by animateColorAsState(Color(v), spec, label = "tema"); return x }
    val colors = Colors(dark, a(p.base), a(p.surface), a(p.raised), a(p.line), a(p.text), a(p.muted), a(p.accent), a(p.onAccent), a(p.second), a(p.deep), a(p.swirl), a(p.danger))
    val d = LocalDensity.current
    val density = remember(d, config.textScale) { Density(d.density, d.fontScale * config.textScale / 100f) }
    CompositionLocalProvider(LocalColors provides colors, LocalConfig provides config, LocalDensity provides density, content = content)
}
