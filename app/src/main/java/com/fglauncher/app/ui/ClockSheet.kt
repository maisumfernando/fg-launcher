package com.fglauncher.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.fglauncher.app.Hub
import com.fglauncher.app.core.ClockStyle
import com.fglauncher.app.core.Config
import com.fglauncher.app.core.HeroSize
import com.fglauncher.app.core.t
import com.fglauncher.app.data.Weather
import com.fglauncher.app.data.WeatherRepo
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.LocalConfig
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.kit.Chip
import com.fglauncher.app.ui.kit.Glass
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Icon
import com.fglauncher.app.ui.kit.Line
import com.fglauncher.app.ui.kit.LocalShade
import com.fglauncher.app.ui.kit.SliderLine
import com.fglauncher.app.ui.kit.Txt
import com.fglauncher.app.ui.kit.keepFocus
import com.fglauncher.app.ui.kit.lane
import kotlinx.coroutines.delay

/** A altura mínima do topo. Se o relógio escolhido pedir mais, o topo cresce, e as fileiras descem: nada fica cortado. */
val Config.heroHeight: Dp get() = (540.dp * hero.fraction).coerceAtLeast(96.dp)

/** Hora, data e clima, no estilo da configuração. O mesmo desenho serve à tela inicial e à prévia. */
@Composable
fun HeroClock(time: String, day: String, weather: Weather?, modifier: Modifier = Modifier) {
    val conf = Fg.conf
    val c = Fg.c
    if (conf.clock == ClockStyle.HIDDEN) return
    val short = conf.hero == HeroSize.SHORT
    val stacked = conf.clock == ClockStyle.STACKED
    CompositionLocalProvider(LocalShade provides LocalShade.current?.takeIf { conf.clockShade }) { Column(modifier.padding(bottom = if (short) 6.dp else 14.dp)) {
        if (conf.greeting && !short) Txt(greeting(conf.owner), Type.heading, c.accent)
        val room = when (conf.hero) { HeroSize.TALL -> 1f; HeroSize.MEDIUM -> 0.66f; HeroSize.SHORT -> 0.42f }
        val size = conf.clockSize / 100f * when (conf.clock) { ClockStyle.COMPACT -> 0.36f; ClockStyle.STACKED -> room * 0.84f; else -> room }
        val style = Type.clock.copy(fontSize = Type.clock.fontSize * size, lineHeight = Type.clock.lineHeight * size * if (stacked) 0.83f else 1f, fontWeight = if (conf.clock == ClockStyle.LIGHT) FontWeight(300) else Type.clock.fontWeight)
        // Um texto só, de duas linhas: assim a distância entre a hora e os minutos é a que se pede, sem a folga que sobra em volta de cada linha solta.
        if (stacked) Txt(buildAnnotatedString { append(time.substringBefore(':')); append('\n'); withStyle(SpanStyle(color = c.accent)) { append(time.substringAfter(':')) } }, style, Modifier.padding(top = 2.dp)) else Txt(time, style, lines = 1)
        Row(Modifier.padding(start = 3.dp, top = if (stacked) 6.dp else 2.dp), Arrangement.spacedBy(18.dp), Alignment.CenterVertically) {
            if (conf.showDate) Txt(day, Type.heading, c.text.copy(alpha = 0.86f), lines = 1)
            weather?.let { w ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(WeatherRepo.glyph(w.code, w.day), 22.dp, c.accent, true)
                    Txt("${w.temp}°", Type.heading)
                    Txt(if (w.rain >= 40) t("{0}% de chuva", w.rain) else t(WeatherRepo.words(w.code)), Type.label, c.muted, lines = 1)
                }
            }
        }
    } }
}

/** A tela inicial em miniatura, com as proporções de verdade: o que couber aqui cabe na TV. */
@Composable
fun HomePreview(conf: Config, weather: Weather?, width: Dp) {
    val d = LocalDensity.current
    val c = Fg.c
    val (time, day) = rememberClock()
    CompositionLocalProvider(LocalDensity provides Density(d.density * (width / 960.dp), d.fontScale), LocalConfig provides conf) {
        Box(Modifier.size(960.dp, 540.dp).clip(RoundedCornerShape(34.dp)).background(Brush.linearGradient(listOf(c.raised, c.base, c.deep))).border(3.dp, c.line, RoundedCornerShape(34.dp))) {
            Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(18.dp)) {
                Box(Modifier.fillMaxWidth().heightIn(min = conf.heroHeight).padding(start = 52.dp, end = 44.dp, top = 30.dp)) {
                    Row(Modifier.align(Alignment.TopEnd), Arrangement.spacedBy(9.dp)) { repeat(6) { Box(Modifier.size(42.dp).background(lerp(c.raised, c.text, 0.07f), CircleShape)) } }
                    HeroClock(time, day, weather, Modifier.align(Alignment.BottomStart))
                }
                repeat(3) { r -> Row(Modifier.padding(start = 52.dp), Arrangement.spacedBy(14.dp)) { repeat(7) { i -> Box(Modifier.size(142.dp, 80.dp).background(if (r == 0 && i == 0) c.accent else lerp(c.raised, c.text, 0.07f), RoundedCornerShape(conf.corner.dp))) } } }
            }
        }
    }
}

/** A escolha do relógio. A miniatura acompanha o foco: dá para ver cada estilo antes de aplicar. */
@Composable
fun ClockSheet(hub: Hub, close: () -> Unit) {
    val conf = Fg.conf
    var look by remember { mutableStateOf(conf.clock) }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { repeat(24) { delay(30); if (runCatching { first.requestFocus() }.isSuccess && it > 4) return@LaunchedEffect } }
    Glass(Modifier.width(880.dp)) {
        Row(Modifier.padding(26.dp), Arrangement.spacedBy(26.dp)) {
            Column(Modifier.width(470.dp), Arrangement.spacedBy(12.dp)) {
                Txt(t("Relógio"), Type.title)
                HomePreview(conf.copy(clock = look), hub.weather.now.value, 470.dp)
                Txt(if (look == conf.clock) t("É assim que está agora.") else t("Só uma prévia. OK aplica."), Type.small, Fg.c.muted)
            }
            Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                Column(Modifier.keepFocus()) {
                    ClockStyle.entries.forEach { s -> Line(t(s.label), requester = if (s == conf.clock) first else null, onFocus = { look = s }, end = { heat -> if (s == conf.clock) Icon(Ic.check, 18.dp, Fg.c.accent, true, heat = heat, hot = Fg.c.onAccent) }) { hub.store.edit { it.copy(clock = s) }; close() } }
                }
                if (conf.clock != ClockStyle.HIDDEN) Line(t("Sombra nas letras"), t("Ajuda a ler a hora sobre uma foto"), on = conf.clockShade) { hub.store.edit { it.copy(clockShade = !it.clockShade) } }
                SliderLine(t("Tamanho"), conf.clockSize, 60..140, 10, bar = 90.dp) { v -> hub.store.edit { it.copy(clockSize = v) } }
                Txt(t("Altura do topo"), Type.small, Fg.c.muted, Modifier.padding(start = 16.dp, top = 6.dp))
                Row(Modifier.padding(start = 10.dp, top = 4.dp).lane(), Arrangement.spacedBy(8.dp)) { HeroSize.entries.forEach { h -> Chip(t(h.label), conf.hero == h) { hub.store.edit { it.copy(hero = h) } } } }
            }
        }
    }
}
