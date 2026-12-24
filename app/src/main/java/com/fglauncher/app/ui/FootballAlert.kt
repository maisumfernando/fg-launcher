package com.fglauncher.app.ui

import android.view.Gravity
import android.view.WindowManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.fglauncher.app.Hub
import com.fglauncher.app.core.t
import com.fglauncher.app.football.Alert
import com.fglauncher.app.remote.Front
import com.fglauncher.app.system.Floats
import com.fglauncher.app.system.Notice
import com.fglauncher.app.system.Notices
import com.fglauncher.app.system.OverlayWindow
import com.fglauncher.app.system.Vacant
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.FgTheme
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.kit.Glass
import com.fglauncher.app.ui.kit.Mola
import com.fglauncher.app.ui.kit.Txt
import com.fglauncher.app.ui.tools.Crest
import com.fglauncher.app.ui.tools.phaseWords
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** A faixa do futebol que está na tela, para uma nova tomar o lugar dela. */
private var showing: OverlayWindow? = null
/** Só nos testes: onde está a faixa. */
internal fun scoreShown() = showing != null

/** O que aconteceu, em poucas palavras. */
internal fun alertTitle(a: Alert): String = when (a.kind) { Alert.Kind.RESULT -> t("Resultado"); Alert.Kind.START -> t("Vai começar"); Alert.Kind.GOAL -> t("Gol!"); Alert.Kind.OVER -> t("Fim de jogo") }

/**
 * Mostra o placar por cima do que estiver aberto e o guarda na lista de avisos. Nas horas de silêncio, ele só vai para a lista.
 * [force] é o exemplo que a própria pessoa pediu para ver: aparece sempre e não fica guardado.
 */
internal suspend fun showScoreNow(hub: Hub, a: Alert, force: Boolean = false) {
    val line = listOf(a.home, a.score.ifEmpty { "×" }, a.away).joinToString(" "); val where = listOf(t(a.cup), phaseWords(a.phase)).filter(String::isNotEmpty).joinToString(" · ")
    if (!force) { Notices.add(hub, Notice("futebol:" + a.id, t("Futebol"), alertTitle(a) + ": " + line, where, System.currentTimeMillis(), true), popup = false); if (Notices.quiet(hub)) return }
    val conf = hub.store.now; val d = hub.app.resources.displayMetrics; val here = Front.now != null && conf.noticeSpot == "auto"
    val seconds = conf.noticeSeconds.coerceAtLeast(5)
    val window = Floats.open(hub, place = {
        width = (372 * d.density).toInt(); height = WindowManager.LayoutParams.WRAP_CONTENT; x = (30 * d.density).toInt(); y = (26 * d.density).toInt()
        @Suppress("RtlHardcoded")
        gravity = when (conf.noticeSpot) { "topleft" -> Gravity.TOP or Gravity.LEFT; "bottomright" -> Gravity.BOTTOM or Gravity.RIGHT; "bottomleft" -> Gravity.BOTTOM or Gravity.LEFT; else -> Gravity.TOP or Gravity.RIGHT }
        // Numa tela do launcher, a faixa procura um lugar onde não cobre nenhum botão.
        if (here) { gravity = Gravity.TOP or Gravity.LEFT; val (px, py) = Vacant.find(width.toFloat(), 96 * d.density, d.widthPixels.toFloat(), d.heightPixels.toFloat(), Vacant.taken(), 24 * d.density); x = px.toInt(); y = py.toInt() }
    }) { ScoreBand(hub, a, where, seconds) }
    if (window == null) { hub.toast(alertTitle(a) + ": " + line); if (!force) delay(3_500); return }
    showing?.close(); showing = window
    delay(seconds * 1000L)
    window.close(); if (showing === window) showing = null
}

internal fun showScore(hub: Hub, a: Alert, force: Boolean = false) { hub.scope.launch { showScoreNow(hub, a, force) } }

@Composable
private fun ScoreBand(hub: Hub, a: Alert, where: String, seconds: Int) {
    val conf by hub.store.config.collectAsState()
    FgTheme(conf) {
        val k = remember { Mola(0f, 520f, 0.80f) }
        LaunchedEffect(Unit) { k.to(1f); delay(seconds * 1000L - 420); k.to(0f) }
        Glass(Modifier.fillMaxWidth().graphicsLayer { alpha = k.value.coerceIn(0f, 1f); translationY = (k.value - 1) * 46.dp.toPx() }, corner = 24.dp) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 11.dp), Arrangement.spacedBy(5.dp)) {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { Txt(alertTitle(a), Type.small, Fg.c.accent, lines = 1); Txt(where, Type.small, Fg.c.muted, Modifier.weight(1f).padding(start = 14.dp), lines = 1, align = TextAlign.End) }
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) {
                    Txt(a.home, Type.label, modifier = Modifier.weight(1f), lines = 1, align = TextAlign.End); Crest(a.home, 34.dp)
                    Txt(a.score.ifEmpty { "×" }, Type.heading, lines = 1)
                    Crest(a.away, 34.dp); Txt(a.away, Type.label, modifier = Modifier.weight(1f), lines = 1)
                }
                if (a.kind == Alert.Kind.GOAL && a.phase.isNotEmpty()) Txt(a.phase, Type.small, Fg.c.text, Modifier.fillMaxWidth(), lines = 1, align = TextAlign.Center)
            }
        }
    }
}
