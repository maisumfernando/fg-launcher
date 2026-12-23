package com.fglauncher.app.theme

import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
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
import com.fglauncher.app.system.Reader
import com.fglauncher.app.ui.kit.Pulse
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
    val danger: Color,
) {
    /** Vidro: a superfície deixa passar um pouco do papel de parede. */
    val glass: Color = surface.copy(alpha = if (dark) 0.84f else 0.90f)
    val glassLow: Color = surface.copy(alpha = if (dark) 0.54f else 0.74f)
    /** A segunda linha de um item em foco. No claro, o destaque é escuro, e a letra só se lê bem quase cheia. */
    val onAccentSoft: Color = onAccent.copy(alpha = if (dark) 0.84f else 0.95f)

    companion object {
        fun of(p: Palette) = Colors(p.dark, Color(p.base), Color(p.surface), Color(p.raised), Color(p.line), Color(p.text), Color(p.muted), Color(p.accent), Color(p.onAccent), Color(p.second), Color(p.deep), Color(p.danger))
    }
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

val LocalColors = staticCompositionLocalOf<Colors> { error("Sem tema") }
val LocalPalette = staticCompositionLocalOf<Palette> { error("Sem tema") }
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
    val p = remember(config.theme, config.photoHue.takeIf { config.theme == "papel" }, dark) { Palette.of(Themes.of(config.theme, config.photoHue), dark) }
    val colors = remember(p) { Colors.of(p) }
    SideEffect { Pulse.pace = config.motion.factor }
    val d = LocalDensity.current
    val density = remember(d, config.textScale) { Density(d.density, d.fontScale * config.textScale / 100f) }
    CompositionLocalProvider(LocalPalette provides p, LocalColors provides colors, LocalConfig provides config, LocalDensity provides density) {
        // Sem ninguém lendo a tela, ela não é descrita a cada passo do controle; ver [Reader].
        val view = LocalView.current; val needed = Reader.needed; val turn = Reader.turn
        DisposableEffect(view, needed, turn) {
            // Já, e de novo quando a folha acaba de entrar na tela: é nessa hora que a biblioteca pergunta quem está ligado.
            val again = Runnable { Reader.tell(view) }
            val enters = object : View.OnAttachStateChangeListener { override fun onViewAttachedToWindow(v: View) { v.post(again) }; override fun onViewDetachedFromWindow(v: View) = Unit }
            again.run(); view.post(again); view.addOnAttachStateChangeListener(enters)
            onDispose { view.removeCallbacks(again); view.removeOnAttachStateChangeListener(enters) }
        }
        Box(if (needed) Modifier else Modifier.clearAndSetSemantics { }, propagateMinConstraints = true) { content() }
    }
}
