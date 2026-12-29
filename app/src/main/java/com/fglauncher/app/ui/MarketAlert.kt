package com.fglauncher.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.fglauncher.app.Hub
import com.fglauncher.app.core.t
import com.fglauncher.app.football.Moment
import com.fglauncher.app.market.Asset
import com.fglauncher.app.market.Assets
import com.fglauncher.app.market.Bell
import com.fglauncher.app.market.Quote
import com.fglauncher.app.market.Show
import com.fglauncher.app.system.Notice
import com.fglauncher.app.system.Notices
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.FgTheme
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.kit.Glass
import com.fglauncher.app.ui.kit.Mola
import com.fglauncher.app.ui.kit.Txt
import com.fglauncher.app.ui.tools.AssetMark
import com.fglauncher.app.ui.tools.Move
import com.fglauncher.app.ui.tools.Spark
import com.fglauncher.app.ui.tools.value
import kotlinx.coroutines.delay

/** O preço que a pessoa pediu para ser avisada chegou: uma faixa por cima do que estiver aberto, e uma linha na lista de avisos. Nas horas de silêncio, só a linha. */
internal suspend fun showPriceNow(hub: Hub, b: Bell, q: Quote) {
    val a = Assets.of(b.key) ?: return; val said = if (b.above) t("{0} subiu a {1}", a.title, value(a, b.price, b.unit)) else t("{0} caiu a {1}", a.title, value(a, b.price, b.unit))
    val now = t("Agora: {0}", value(a, q.price, q.unit)) + " · " + Show.stamp(q, hub.store.now.clock24, Moment.now())
    Notices.add(hub, Notice("cotacoes:${b.id}", t("Cotações"), said, now, System.currentTimeMillis(), true), popup = false); if (Notices.quiet(hub)) return
    showBand(hub, said) { seconds -> PriceBand(hub, a, q, said, now, seconds) }
}

@Composable
private fun PriceBand(hub: Hub, a: Asset, q: Quote, said: String, now: String, seconds: Int) {
    val conf by hub.store.config.collectAsState()
    FgTheme(conf) {
        val k = remember { Mola(0f, 520f, 0.80f) }; LaunchedEffect(Unit) { k.to(1f); delay(seconds * 1000L - 420); k.to(0f) }
        Glass(Modifier.fillMaxWidth().graphicsLayer { alpha = k.value.coerceIn(0f, 1f); translationY = (k.value - 1) * 46.dp.toPx() }, corner = 24.dp) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.spacedBy(13.dp), Alignment.CenterVertically) {
                AssetMark(a, 42.dp)
                Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) { Txt(said, Type.label, lines = 2); Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { Txt(now, Type.small, Fg.c.muted, lines = 1); Move(a, q, Type.small) } }
                Spark(hub.market.sparks[a.key].orEmpty(), Modifier.size(56.dp, 26.dp))
            }
        }
    }
}
