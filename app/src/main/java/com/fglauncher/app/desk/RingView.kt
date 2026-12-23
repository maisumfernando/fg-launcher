package com.fglauncher.app.desk

import android.view.KeyEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.fglauncher.app.core.t
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.kit.Glyph
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Icon
import com.fglauncher.app.ui.kit.Mola
import com.fglauncher.app.ui.kit.Txt

/** A roda do controle: o que um mouse faz com o botão direito, a rodinha e o arrastar, a uma seta de distância. */
@Composable
fun RingView(a: DesktopActivity) {
    val r = a.ring ?: return
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { a.ringGone() } }
    val base = LocalDensity.current; val c = Fg.c
    val k = remember { Mola(0f, 900f, 0.82f) }; LaunchedEffect(r) { k.jump(0f); k.to(1f) }
    CompositionLocalProvider(LocalDensity provides Density(base.density * Fg.conf.desk.scale / 100f, base.fontScale)) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val side = 236.dp; val half = side / 2
            val x = r.x.dp.coerceIn(half + 8.dp, (maxWidth - half - 8.dp).coerceAtLeast(half + 8.dp)); val y = r.y.dp.coerceIn(half + 8.dp, (maxHeight - half - 8.dp).coerceAtLeast(half + 8.dp))
            Box(Modifier.align(AbsoluteAlignment.TopLeft).absoluteOffset(x - half, y - half).size(side).graphicsLayer { val v = k.value; scaleX = 0.7f + 0.3f * v; scaleY = scaleX; alpha = v.coerceIn(0f, 1f) }.background(c.surface.copy(alpha = 0.96f), CircleShape).border(1.5f.dp, c.accent, CircleShape)) {
                Canvas(Modifier.fillMaxSize()) { drawCircle(c.line, 40.dp.toPx(), style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx())) }
                @androidx.compose.runtime.Composable fun part(at: Alignment, g: Glyph, name: String, key: Int, off: Pair<Int, Int>) { val over = rememberOver(); Column(Modifier.align(at).absoluteOffset(off.first.dp, off.second.dp).size(84.dp, 66.dp).wash(over, 18.dp).mouse(over, name) { a.choose(key) }, Arrangement.spacedBy(4.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) { Icon(g, 22.dp, c.accent); Txt(name, Type.small, lines = 1) } }
                part(Alignment.TopCenter, Ic.sort, t("Rolar"), KeyEvent.KEYCODE_DPAD_UP, 0 to 9)
                part(Alignment.BottomCenter, Ic.move, t("Arrastar"), KeyEvent.KEYCODE_DPAD_DOWN, 0 to -9)
                part(AbsoluteAlignment.CenterLeft, Ic.keyboard, t("Digitar"), KeyEvent.KEYCODE_DPAD_LEFT, 5 to 0)
                part(AbsoluteAlignment.CenterRight, Ic.list, t("Opções"), KeyEvent.KEYCODE_DPAD_RIGHT, -5 to 0)
                Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) { Txt("OK", Type.label, c.accent, lines = 1); Txt("2×", Type.small, c.muted, lines = 1) }
            }
        }
    }
}
