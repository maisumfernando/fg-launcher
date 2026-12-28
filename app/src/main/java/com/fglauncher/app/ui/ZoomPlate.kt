package com.fglauncher.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.fglauncher.app.Hub
import com.fglauncher.app.core.I18n
import com.fglauncher.app.core.t
import com.fglauncher.app.system.Zoom
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.FgTheme
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.kit.Glass
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Icon
import com.fglauncher.app.ui.kit.Txt
import java.text.NumberFormat

/** "1,5×", com a vírgula ou o ponto de cada idioma. */
fun times(scale: Float): String = NumberFormat.getInstance(I18n.locale).apply { maximumFractionDigits = 1 }.format(scale) + "×"

/** O que cada botão faz com a tela ampliada. Ela é ampliada junto com o resto; por isso a densidade é dividida pelo tamanho. */
@Composable
fun ZoomPlate(hub: Hub, zoom: Zoom) {
    val conf by hub.store.config.collectAsState(); val d = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(d.density * Zoom.LARGE / zoom.size, d.fontScale.coerceAtMost(1.15f)), LocalLayoutDirection provides if (I18n.rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
        FgTheme(conf) {
            val a by animateFloatAsState(if (zoom.shown) 1f else 0f, tween(if (zoom.shown) 180 else 60), label = "placa"); val c = Fg.c
            Glass(Modifier.fillMaxWidth().graphicsLayer { alpha = a }, corner = 20.dp) {
                Row(Modifier.padding(horizontal = 18.dp, vertical = 13.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                    Icon(Ic.zoomIn, 26.dp, c.accent, true)
                    if (zoom.mode == Zoom.Mode.MOVE) {
                        Txt(times(zoom.size), Type.heading)
                        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                            Txt(t("Setas movem a imagem, OK muda o tamanho"), Type.label, lines = 2)
                            Txt(t("Voltar usa a TV assim, segurar OK desliga"), Type.label, c.muted, lines = 2)
                        }
                    } else Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                        Txt(if (conf.zoomFollow) t("A imagem acompanha o item em foco") else t("O controle voltou ao normal"), Type.label, lines = 2)
                        Txt(t("Para mover ou desligar, abra o painel rápido"), Type.label, c.muted, lines = 2)
                    }
                }
            }
        }
    }
}
