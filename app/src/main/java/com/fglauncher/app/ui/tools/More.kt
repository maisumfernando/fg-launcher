package com.fglauncher.app.ui.tools

import android.media.AudioManager
import android.media.ToneGenerator
import android.view.KeyEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.fglauncher.app.Hub
import com.fglauncher.app.core.I18n
import com.fglauncher.app.core.k
import com.fglauncher.app.core.t
import com.fglauncher.app.data.WeatherRepo
import com.fglauncher.app.system.Link
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.tools.Drawer
import com.fglauncher.app.tools.Rounds
import com.fglauncher.app.ui.kit.Bud
import com.fglauncher.app.ui.kit.Button
import com.fglauncher.app.ui.kit.Chip
import com.fglauncher.app.ui.kit.Empty
import com.fglauncher.app.ui.kit.Glass
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Icon
import com.fglauncher.app.ui.kit.Line
import com.fglauncher.app.ui.kit.LocalModals
import com.fglauncher.app.ui.kit.Modals
import com.fglauncher.app.ui.kit.Pivot
import com.fglauncher.app.ui.kit.Qr
import com.fglauncher.app.ui.kit.Sheet
import com.fglauncher.app.ui.kit.SliderLine
import com.fglauncher.app.ui.kit.Txt
import com.fglauncher.app.ui.kit.Typing
import com.fglauncher.app.ui.kit.body
import com.fglauncher.app.ui.kit.edge
import com.fglauncher.app.ui.kit.keepFocus
import com.fglauncher.app.ui.kit.lane
import com.fglauncher.app.ui.kit.rememberTouch
import com.fglauncher.app.ui.kit.tv
import com.fglauncher.app.ui.kit.type
import com.fglauncher.app.ui.settings.askCity
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle as DayStyle
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

@Composable
internal fun rememberDrawer() { val c = LocalContext.current; remember { Drawer.open(c) } }

// ---- Previsão do tempo ----

@Composable
internal fun WeatherTool(hub: Hub) {
    val modals = LocalModals.current
    val now by hub.weather.now.collectAsState()
    val conf = Fg.conf; val c = Fg.c; val locale = I18n.locale
    val w = now
    val start = rememberStart(w == null)
    ToolFrame(t("Previsão do tempo")) {
        if (w == null) {
            Box(Modifier.fillMaxSize(), Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Icon(Ic.cloudSun, 72.dp, c.accent)
                    Txt(if (conf.city.isEmpty()) t("De que cidade?") else t("Buscando a previsão de {0}…", conf.city), Type.title, align = TextAlign.Center)
                    if (conf.city.isNotEmpty()) Txt(t("Se demorar, confira a internet da TV."), Type.text, c.muted)
                    Button(if (conf.city.isEmpty()) t("Escolher a cidade") else t("Trocar a cidade"), Ic.pencil, primary = true, requester = start) { askCity(hub, modals) }
                }
            }
            return@ToolFrame
        }
        Row(Modifier.fillMaxSize(), Arrangement.spacedBy(24.dp)) {
            Column(Modifier.width(300.dp).fillMaxHeight(), Arrangement.SpaceBetween) {
                Column {
                    Txt(conf.city, Type.heading, c.muted, lines = 1)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) { Txt("${w.temp}°", Type.clock, lines = 1); Icon(WeatherRepo.glyph(w.code, w.day), 66.dp, c.accent, true) }
                    Txt(t(WeatherRepo.words(w.code)), Type.title, lines = 2)
                    Txt(t("Sensação de {0}°", w.feels), Type.text, c.muted, lines = 1)
                }
                Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    listOf(Triple(Ic.rain, t("Chance de chuva"), "${w.rain}%"), Triple(Ic.drop, t("Umidade do ar"), "${w.humidity}%"), Triple(Ic.wind, t("Vento"), "${w.wind} km/h"), Triple(Ic.sunrise, t("Nasce e se põe"), "${w.sunrise} · ${w.sunset}")).forEach { (g, name, v) ->
                        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { Icon(g, 18.dp, c.accent); Txt(name, Type.text, c.muted, Modifier.weight(1f), lines = 1); Txt(v, Type.label, lines = 1) }
                    }
                }
                Button(t("Trocar a cidade"), Ic.pencil, requester = start) { askCity(hub, modals) }
            }
            Column(Modifier.weight(1f).fillMaxHeight(), Arrangement.spacedBy(14.dp)) {
                Glass(Modifier.fillMaxWidth(), corner = 26.dp) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 14.dp)) {
                        w.hours.forEach { h -> Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
                            Txt("${h.hour}h", Type.small, c.muted, lines = 1); Icon(WeatherRepo.glyph(h.code, h.hour in 6..17), 24.dp, c.text); Txt("${h.temp}°", Type.label, lines = 1)
                            Txt(if (h.rain >= 20) "${h.rain}%" else " ", Type.small, c.accent, lines = 1)
                        } }
                    }
                }
                Glass(Modifier.fillMaxWidth().weight(1f), corner = 26.dp) {
                    val low = w.days.minOfOrNull { it.min } ?: 0; val high = (w.days.maxOfOrNull { it.max } ?: 1).coerceAtLeast(low + 1)
                    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 10.dp)) {
                        w.days.forEachIndexed { i, d -> Row(Modifier.fillMaxWidth().weight(1f), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                            val day = runCatching { LocalDate.parse(d.date) }.getOrNull()
                            Txt(if (i == 0) t("Hoje") else day?.dayOfWeek?.getDisplayName(DayStyle.FULL, locale)?.replaceFirstChar { it.titlecase(locale) }.orEmpty(), Type.label, modifier = Modifier.width(124.dp), lines = 1)
                            Icon(WeatherRepo.glyph(d.code, true), 21.dp, c.accent)
                            Txt(if (d.rain >= 20) "${d.rain}%" else "", Type.small, c.accent, Modifier.width(38.dp), lines = 1)
                            Txt("${d.min}°", Type.label, c.muted, Modifier.width(38.dp), lines = 1, align = TextAlign.End)
                            Canvas(Modifier.weight(1f).height(6.dp)) {
                                val r = CornerRadius(size.height); fun x(v: Int) = size.width * (v - low) / (high - low)
                                drawRoundRect(c.line, cornerRadius = r); drawRoundRect(Brush.horizontalGradient(listOf(lerp(c.accent, c.second, 0.6f), c.accent)), Offset(x(d.min), 0f), Size((x(d.max) - x(d.min)).coerceAtLeast(size.height), size.height), r)
                            }
                            Txt("${d.max}°", Type.label, modifier = Modifier.width(38.dp), lines = 1)
                        } }
                    }
                }
            }
        }
    }
}

// ---- Recados ----

/** As cores do papel e a da tinta. As mesmas nos dois modos: papel é papel. */
private val PAPERS = listOf(Color(0xFFFFE08A), Color(0xFFFFB9A3), Color(0xFFB7E3B0), Color(0xFFAFD5F2), Color(0xFFD9C2F0), Color(0xFFF6F1E4))
private val INK = Color(0xFF2B2117)

@Composable
internal fun NotesTool(hub: Hub) {
    rememberDrawer()
    val modals = LocalModals.current
    val c = Fg.c
    val notes = Drawer.notes
    val start = rememberStart()
    fun write(old: Drawer.NoteCard?) = modals.type(if (old == null) t("Novo recado") else t("Mudar o recado"), old?.text.orEmpty(), t("Pelo celular é mais rápido: leia o código ao lado.")) { v ->
        val text = v.trim().take(240); if (text.isEmpty()) return@type
        Drawer.notes = if (old == null) listOf(Drawer.NoteCard(System.currentTimeMillis(), text, (Drawer.notes.firstOrNull()?.tone ?: -1).plus(1) % PAPERS.size)) + Drawer.notes else Drawer.notes.map { if (it.id == old.id) it.copy(text = text) else it }
    }
    ToolFrame(t("Recados")) {
        Pivot(0.2f) {
            LazyVerticalGrid(GridCells.Fixed(4), Modifier.fillMaxSize().keepFocus(), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                item(key = "novo") {
                    val touch = rememberTouch()
                    Column(Modifier.fillMaxWidth().height(170.dp).edge(20.dp, touch.heat).body(touch, 20.dp, c.surface).tv(touch, 20.dp, fill = true, requester = start) { write(null) }, Arrangement.spacedBy(10.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
                        Icon(Ic.plus, 30.dp, c.accent, heat = touch.heat, hot = c.onAccent); Txt(t("Novo recado"), Type.label, heat = touch.heat, hot = c.onAccent)
                    }
                }
                if (notes.isEmpty()) item(key = "vazio", span = { GridItemSpan(3) }) { Empty(t("Nenhum recado ainda"), t("Escreva um lembrete para quem ligar a TV: comprar pão, tirar a roupa do varal, ligar para alguém.")) }
                itemsIndexed(notes, key = { _, n -> n.id }) { _, n ->
                    val touch = rememberTouch()
                    val paper = PAPERS[n.tone.mod(PAPERS.size)]
                    Box(Modifier.animateItem().fillMaxWidth().height(170.dp).tv(touch, 20.dp, onLong = { Drawer.notes = Drawer.notes.map { if (it.id == n.id) it.copy(done = !it.done) else it } }) { modals.noteMenu(n) { write(n) } }.clip(RoundedCornerShape(20.dp)).background(Brush.verticalGradient(listOf(lerp(paper, Color.White, 0.22f), paper)))) {
                        Txt(n.text, Type.label.copy(fontSize = Type.label.fontSize * if (n.text.length < 40) 1.25f else 1f, lineHeight = Type.label.lineHeight * if (n.text.length < 40) 1.25f else 1f, textDecoration = if (n.done) androidx.compose.ui.text.style.TextDecoration.LineThrough else null), INK.copy(alpha = if (n.done) 0.5f else 1f), Modifier.padding(18.dp), lines = 6)
                        if (n.done) Icon(Ic.checkCircle, 22.dp, INK.copy(alpha = 0.7f), true, Modifier.align(Alignment.BottomEnd).padding(12.dp).size(22.dp))
                    }
                }
            }
        }
    }
}

/** O que se lê numa lista que ainda está vazia. */
@Composable
private fun Empty(title: String, text: String) = Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp), Arrangement.spacedBy(5.dp)) { Txt(title, Type.heading, lines = 1); Txt(text, Type.text, Fg.c.muted, lines = 3) }

private fun Modals.noteMenu(n: Drawer.NoteCard, onWrite: () -> Unit) = open { close ->
    fun put(change: (Drawer.NoteCard) -> Drawer.NoteCard) { Drawer.notes = Drawer.notes.map { if (it.id == n.id) change(it) else it } }
    Sheet(t("Recado"), n.text.take(90), width = 400.dp, glyph = Ic.note) {
        Line(if (n.done) t("Marcar como não feito") else t("Marcar como feito"), glyph = Ic.checkCircle) { put { it.copy(done = !it.done) }; close() }
        Line(t("Mudar o recado"), glyph = Ic.pencil) { close(); onWrite() }
        Line(t("Trocar a cor"), glyph = Ic.palette) { put { it.copy(tone = (it.tone + 1) % PAPERS.size) } }
        Line(t("Apagar"), glyph = Ic.trash) { Drawer.notes = Drawer.notes.filterNot { it.id == n.id }; close() }
    }
}

// ---- Relógio mundial ----

/** O nome da cidade no idioma do launcher vem do próprio Android. */
private fun cityOf(zone: String): String = runCatching { android.icu.text.TimeZoneNames.getInstance(I18n.locale).getExemplarLocationName(zone) }.getOrNull() ?: zone.substringAfterLast('/').replace('_', ' ')

private val CITIES = listOf(
    "America/Sao_Paulo", "America/Araguaina", "America/Manaus", "America/Rio_Branco", "America/Noronha", "America/Fortaleza", "America/Bahia", "America/Recife", "America/Belem", "America/Cuiaba",
    "Europe/Lisbon", "Europe/London", "Europe/Paris", "Europe/Madrid", "Europe/Rome", "Europe/Berlin", "Europe/Zurich", "Europe/Dublin", "Europe/Amsterdam", "Europe/Athens", "Europe/Istanbul", "Europe/Moscow", "Europe/Kiev",
    "America/New_York", "America/Chicago", "America/Denver", "America/Los_Angeles", "America/Toronto", "America/Vancouver", "America/Mexico_City", "America/Havana", "America/Bogota", "America/Lima", "America/Caracas", "America/La_Paz", "America/Asuncion", "America/Montevideo", "America/Argentina/Buenos_Aires", "America/Santiago", "Pacific/Honolulu",
    "Africa/Luanda", "Africa/Maputo", "Africa/Johannesburg", "Africa/Cairo", "Africa/Lagos", "Atlantic/Cape_Verde",
    "Asia/Tokyo", "Asia/Seoul", "Asia/Shanghai", "Asia/Hong_Kong", "Asia/Singapore", "Asia/Bangkok", "Asia/Jakarta", "Asia/Kolkata", "Asia/Dubai", "Asia/Riyadh", "Asia/Jerusalem", "Australia/Sydney", "Australia/Perth", "Pacific/Auckland",
)

@Composable
internal fun WorldTool() {
    rememberDrawer()
    val modals = LocalModals.current
    val c = Fg.c; val h24 = Fg.conf.clock24; val locale = I18n.locale
    var now by remember { mutableStateOf(ZonedDateTime.now()) }
    LaunchedEffect(Unit) { while (true) { now = ZonedDateTime.now(); delay(1_000L - now.nano / 1_000_000) } }
    val home = remember { ZoneId.systemDefault().id }
    val zones = listOf(home) + Drawer.zones.ifEmpty { listOf("Europe/Lisbon", "America/New_York", "Asia/Tokyo") }.filter { it != home }
    val start = rememberStart()
    fun keep(l: List<String>) { Drawer.zones = l.filter { it != home }.ifEmpty { listOf("Europe/Lisbon") } }
    ToolFrame(t("Relógio mundial")) {
        Pivot(0.2f) { LazyVerticalGrid(GridCells.Fixed(4), Modifier.fillMaxSize().keepFocus(), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            itemsIndexed(zones, key = { _, z -> z }) { i, z ->
                val touch = rememberTouch(); val there = now.withZoneSameInstant(ZoneId.of(z)); val mine = z == home
                val gap = (there.offset.totalSeconds - now.offset.totalSeconds) / 60
                val day = there.toLocalDate().compareTo(now.toLocalDate())
                val diff = if (mine) t("Aqui") else (if (gap == 0) t("Mesma hora") else (if (gap > 0) "+" else "−") + "${kotlin.math.abs(gap) / 60}" + (if (gap % 60 != 0) ":%02d".format(kotlin.math.abs(gap) % 60) else "") + " h") + if (day > 0) ", " + t("amanhã") else if (day < 0) ", " + t("ontem") else ""
                Column(Modifier.animateItem().fillMaxWidth().height(178.dp).edge(22.dp, touch.heat, mine).body(touch, 22.dp, c.surface).tv(touch, 22.dp, fill = true, requester = if (i == 0) start else null) {
                    if (mine) modals.addZone { keep(zones + it) } else modals.open { close -> Sheet(cityOf(z), width = 380.dp, glyph = Ic.clock) {
                        Line(t("Pôr outra cidade"), glyph = Ic.plus) { close(); modals.addZone { keep(zones + it) } }
                        if (zones.size > 2) Line(t("Tirar esta"), glyph = Ic.trash) { close(); keep(zones - z) }
                    } }
                }.padding(16.dp), Arrangement.SpaceBetween) {
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                        // O mostrador fica claro de dia e escuro de noite: dá para saber se é hora de ligar para lá.
                        Dial(there.hour, there.minute, there.second, there.hour in 6..17, Modifier.size(74.dp))
                        Txt(diff, Type.small, c.muted, lines = 2, align = TextAlign.End, heat = touch.heat, hot = c.onAccentSoft)
                    }
                    Column {
                        Txt(there.format(DateTimeFormatter.ofPattern(if (h24) "HH:mm" else "h:mm a", locale)), Type.title, lines = 1, heat = touch.heat, hot = c.onAccent)
                        Txt(cityOf(z), Type.small, c.muted, lines = 1, slide = touch.rested, heat = touch.heat, hot = c.onAccentSoft)
                    }
                }
            }
            item(key = "novo") {
                val touch = rememberTouch()
                Column(Modifier.fillMaxWidth().height(178.dp).edge(22.dp, touch.heat).body(touch, 22.dp, c.surface.copy(alpha = 0.5f)).tv(touch, 22.dp, fill = true) { modals.addZone { keep(zones + it) } }, Arrangement.spacedBy(10.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
                    Icon(Ic.plus, 30.dp, c.accent, heat = touch.heat, hot = c.onAccent); Txt(t("Pôr outra cidade"), Type.label, align = TextAlign.Center, heat = touch.heat, hot = c.onAccent)
                }
            }
        } }
    }
}

private fun Modals.addZone(onPick: (String) -> Unit) = open { close ->
    val all = remember { val here = Drawer.zones; CITIES.filter { it !in here }.map { it to cityOf(it) }.sortedWith(compareBy(java.text.Collator.getInstance(I18n.locale)) { it.second }) }
    com.fglauncher.app.ui.settings.Tall(t("Que cidade?"), width = 460) { items(all.size, key = { all[it].first }) { i -> val (z, name) = all[i]; Line(name, glyph = Ic.globe, value = ZonedDateTime.now(ZoneId.of(z)).format(DateTimeFormatter.ofPattern(if (Fg.conf.clock24) "HH:mm" else "h:mm a", I18n.locale))) { close(); onPick(z) } } }
}

@Composable
private fun Dial(h: Int, m: Int, s: Int, day: Boolean, modifier: Modifier) {
    val accent = Fg.c.accent
    Canvas(modifier) {
        val r = size.minDimension / 2; val face = if (day) Color(0xFFFFF7E8) else Color(0xFF1B2140); val hand = if (day) Color(0xFF2B2117) else Color(0xFFF1EBDD)
        drawCircle(face, r); drawCircle(Color.Black.copy(alpha = 0.18f), r - 0.5.dp.toPx(), style = Stroke(1.dp.toPx()))
        for (i in 0..11) { val a = i * PI / 6; val d = Offset(sin(a).toFloat(), -cos(a).toFloat()); drawLine(hand.copy(alpha = if (i % 3 == 0) 0.8f else 0.35f), center + d * (r * 0.80f), center + d * (r * 0.90f), (if (i % 3 == 0) 2f else 1.2f).dp.toPx(), StrokeCap.Round) }
        fun hand(turn: Double, long: Float, wide: Float, c: Color) { val a = turn * 2 * PI; drawLine(c, center - Offset(sin(a).toFloat(), -cos(a).toFloat()) * (r * 0.10f), center + Offset(sin(a).toFloat(), -cos(a).toFloat()) * (r * long), wide, StrokeCap.Round) }
        hand((h % 12 + m / 60.0) / 12, 0.50f, 3.2f.dp.toPx(), hand); hand((m + s / 60.0) / 60, 0.74f, 2.4f.dp.toPx(), hand); hand(s / 60.0, 0.80f, 1.1f.dp.toPx(), accent)
        drawCircle(accent, 2.6f.dp.toPx())
    }
}

// ---- Contagem de dias ----

@Composable
internal fun DaysTool() {
    rememberDrawer()
    val modals = LocalModals.current
    val c = Fg.c; val locale = I18n.locale
    val today = remember { LocalDate.now() }
    val dates = Drawer.dates.sortedBy { d -> d.left(today).let { if (it < 0) 100_000 - it else it } }
    val start = rememberStart()
    fun edit(old: Drawer.Date?) = modals.type(if (old == null) t("O que você está esperando?") else t("Mudar o nome"), old?.name.orEmpty(), t("Exemplo: Férias")) { name ->
        if (name.isBlank()) return@type
        modals.day(name.trim().take(40), old?.let { LocalDate.ofEpochDay(it.day) } ?: today.plusDays(30), old?.yearly == true) { day, yearly ->
            Drawer.dates = Drawer.dates.filterNot { it.id == old?.id } + Drawer.Date(old?.id ?: System.currentTimeMillis(), name.trim().take(40), day.toEpochDay(), yearly)
        }
    }
    ToolFrame(t("Contagem de dias")) {
        Pivot(0.2f) { LazyVerticalGrid(GridCells.Fixed(3), Modifier.fillMaxSize().keepFocus(), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (dates.isEmpty()) item(key = "vazio", span = { GridItemSpan(2) }) { Box(Modifier.height(116.dp)) { Empty(t("Nada marcado ainda"), t("Ponha uma viagem, uma prova ou um aniversário e veja quantos dias faltam.")) } }
            itemsIndexed(dates, key = { _, d -> d.id }) { i, d ->
                val touch = rememberTouch(); val left = d.left(today); val day = today.plusDays(left)
                Row(Modifier.animateItem().fillMaxWidth().height(116.dp).edge(22.dp, touch.heat, left == 0L).body(touch, 22.dp, c.surface).tv(touch, 22.dp, fill = true, requester = if (i == 0) start else null) {
                    modals.open { close -> Sheet(d.name, width = 380.dp, glyph = Ic.calendarCheck) {
                        Line(t("Mudar o nome ou a data"), glyph = Ic.pencil) { close(); edit(d) }
                        Line(t("Apagar"), glyph = Ic.trash) { close(); Drawer.dates = Drawer.dates.filterNot { it.id == d.id } }
                    } }
                }.padding(horizontal = 18.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                    Column(Modifier.width(88.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        if (left == 0L) Icon(Ic.confetti, 44.dp, c.accent, true, heat = touch.heat, hot = c.onAccent)
                        else { Txt("${kotlin.math.abs(left)}", Type.hero.copy(fontSize = Type.hero.fontSize * if (kotlin.math.abs(left) > 999) 0.9f else 1.2f, lineHeight = Type.hero.lineHeight * 1.2f), c.accent, lines = 1, heat = touch.heat, hot = c.onAccent); Txt(if (kotlin.math.abs(left) == 1L) t("dia") else t("dias"), Type.small, c.muted, lines = 1, heat = touch.heat, hot = c.onAccentSoft) }
                    }
                    Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
                        Txt(d.name, Type.label, lines = 2, heat = touch.heat, hot = c.onAccent)
                        Txt(if (left == 0L) t("É hoje!") else if (left < 0) t("Já passou, foi em {0}", day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))) else day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale)), Type.small, c.muted, lines = 2, heat = touch.heat, hot = c.onAccentSoft)
                    }
                }
            }
            item(key = "novo") {
                val touch = rememberTouch()
                Row(Modifier.fillMaxWidth().height(116.dp).edge(22.dp, touch.heat).body(touch, 22.dp, c.surface.copy(alpha = 0.5f)).tv(touch, 22.dp, fill = true, requester = if (dates.isEmpty()) start else null) { edit(null) }.padding(horizontal = 22.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                    Icon(Ic.plus, 30.dp, c.accent, heat = touch.heat, hot = c.onAccent); Column { Txt(t("Nova data"), Type.label, heat = touch.heat, hot = c.onAccent); Txt(t("Férias, aniversário, prova"), Type.small, c.muted, lines = 1, heat = touch.heat, hot = c.onAccentSoft) }
                }
            }
        } }
    }
}

/** Escolher um dia só com as setas: para os lados passa de dia, mês e ano; para cima e para baixo muda. */
internal fun Modals.day(title: String, from: LocalDate, yearly: Boolean, onDone: (LocalDate, Boolean) -> Unit) = open { close ->
    var d by remember { mutableStateOf(from) }; var every by remember { mutableStateOf(yearly) }; var part by remember { mutableIntStateOf(0) }
    val c = Fg.c; val locale = I18n.locale
    val at = rememberStart()
    Sheet(title, t("▲ ▼ mudam, ◀ ▶ passam de dia, mês e ano."), width = 460.dp, glyph = Ic.calendarCheck) {
        val touch = rememberTouch()
        Row(Modifier.fillMaxWidth().onPreviewKeyEvent { e ->
            val n = e.nativeKeyEvent; val fast = if (n.repeatCount > 14) 5L else 1L
            val by = when (n.keyCode) { KeyEvent.KEYCODE_DPAD_UP -> fast; KeyEvent.KEYCODE_DPAD_DOWN -> -fast; KeyEvent.KEYCODE_DPAD_LEFT -> { if (part == 0) return@onPreviewKeyEvent true; if (n.action == KeyEvent.ACTION_DOWN) part--; return@onPreviewKeyEvent true }; KeyEvent.KEYCODE_DPAD_RIGHT -> { if (n.action == KeyEvent.ACTION_DOWN && part < 2) part++; return@onPreviewKeyEvent true }; else -> return@onPreviewKeyEvent false }
            if (n.action == KeyEvent.ACTION_DOWN) d = when (part) { 0 -> d.plusDays(by); 1 -> d.plusMonths(by); else -> d.plusYears(by) }.let { v -> if (v.year in 1900..2200) v else d }
            true
        }.tv(touch, 20.dp, requester = at) { close(); onDone(d, every) }.background(c.raised.copy(alpha = 0.5f), RoundedCornerShape(20.dp)).padding(vertical = 10.dp), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
            listOf("%02d".format(d.dayOfMonth), d.month.getDisplayName(DayStyle.SHORT, locale).trimEnd('.'), "${d.year}").forEachIndexed { i, v ->
                val on = i == part
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) { Icon(Ic.up, 15.dp, if (on) c.accent else Color.Transparent, true); Txt(v, Type.title, if (on) c.accent else c.text, lines = 1); Icon(Ic.down, 15.dp, if (on) c.accent else Color.Transparent, true) }
            }
        }
        Txt(d.dayOfWeek.getDisplayName(DayStyle.FULL, locale).replaceFirstChar { it.titlecase(locale) }, Type.text, c.muted, Modifier.fillMaxWidth().padding(top = 4.dp), align = TextAlign.Center)
        Button(t("Pronto"), Ic.check, primary = true, modifier = Modifier.align(Alignment.CenterHorizontally)) { close(); onDone(d, every) }
        Line(t("Todo ano"), t("Aniversário ou data que se repete"), Ic.repeat, on = every) { every = !every }
    }
}

// ---- Treino e foco ----

private class Plan(val name: String, val note: String, val r: Rounds)
private val PLANS = listOf(
    Plan(k("Rápido"), k("20 s de esforço, 10 s de pausa"), Rounds(20, 10, 8)), Plan(k("Circuito"), k("40 s de esforço, 20 s de pausa"), Rounds(40, 20, 10)), Plan(k("Alongamento"), k("30 s em cada posição"), Rounds(30, 5, 12)),
    Plan(k("Foco"), k("25 min de atenção, 5 min de pausa"), Rounds(25 * 60, 5 * 60, 4)), Plan(k("Do seu jeito"), k("Escolha os tempos"), Rounds(45, 15, 8)),
)
private fun mmss(s: Int) = "%d:%02d".format(s / 60, s % 60)

@Composable
internal fun RoundsTool() {
    var pick by rememberSaveable { mutableIntStateOf(0) }
    var work by rememberSaveable { mutableIntStateOf(45) }; var rest by rememberSaveable { mutableIntStateOf(15) }; var times by rememberSaveable { mutableIntStateOf(8) }
    var running by rememberSaveable { mutableStateOf(false) }
    val own = pick == PLANS.lastIndex
    val r = if (own) Rounds(work, rest, times) else PLANS[pick].r
    if (running) { com.fglauncher.app.ui.kit.OnBack { running = false }; Session(r) { running = false }; return }
    val start = rememberStart()
    val c = Fg.c
    ToolFrame(t("Treino e foco")) {
        Row(Modifier.fillMaxSize(), Arrangement.spacedBy(26.dp)) {
            Column(Modifier.width(360.dp).fillMaxHeight().keepFocus(), Arrangement.spacedBy(4.dp)) {
                PLANS.forEachIndexed { i, p -> Line(t(p.name), t(p.note), if (i == 3) Ic.graduation else if (i == PLANS.lastIndex) Ic.sliders else Ic.barbell, requester = if (i == pick) start else null, onFocus = { pick = i }, end = { heat -> Icon(Ic.right, 15.dp, c.muted, heat = heat, hot = c.onAccent) }) { pick = i; if (i != PLANS.lastIndex) running = true } }
            }
            Glass(Modifier.weight(1f).fillMaxHeight(), corner = 30.dp) {
                Column(Modifier.fillMaxSize().padding(26.dp), Arrangement.spacedBy(12.dp)) {
                    Txt(t(PLANS[pick].name), Type.hero, lines = 1)
                    Row(horizontalArrangement = Arrangement.spacedBy(26.dp)) { listOf(mmss(r.work) to t("Esforço"), mmss(r.rest) to t("Pausa"), "${r.rounds}" to t("Vezes"), mmss(r.total) to t("Ao todo")).forEach { (v, n) -> Column { Txt(v, Type.title, c.accent, lines = 1); Txt(n, Type.small, c.muted, lines = 1) } } }
                    Strip(r, -1, Modifier.fillMaxWidth().height(22.dp).padding(vertical = 4.dp))
                    if (own) {
                        SliderLine(t("Esforço"), work, 10..180, 5, " s", bar = 150.dp) { work = it }
                        SliderLine(t("Pausa"), rest, 5..120, 5, " s", bar = 150.dp) { rest = it }
                        SliderLine(t("Vezes"), times, 2..20, 1, "", bar = 150.dp) { times = it }
                    } else Txt(t("A TV apita na troca de cada etapa. Deixe na tela, com o volume ligado."), Type.text, c.muted)
                    Spacer(Modifier.weight(1f))
                    Button(t("Começar"), Ic.play, primary = true) { running = true }
                }
            }
        }
    }
}

/** O treino inteiro numa faixa: cada etapa com o tamanho dela. */
@Composable
private fun Strip(r: Rounds, second: Int, modifier: Modifier) {
    val c = Fg.c
    Canvas(modifier) {
        val gap = 2.dp.toPx(); val all = (r.total - r.lead).toFloat(); val u = (size.width - gap * (r.rounds * 2 - 2)) / all; var x = 0f; var at = r.lead
        for (i in 0 until r.rounds * 2 - 1) {
            val span = if (i % 2 == 0) r.work else r.rest; val w = span * u; val tone = if (i % 2 == 0) c.accent else c.second
            val done = ((second - at) / span.toFloat()).coerceIn(0f, 1f); val tall = if (i % 2 == 0) size.height else size.height * 0.5f; val y = (size.height - tall) / 2
            drawRoundRect(tone.copy(alpha = if (second < 0) 1f else 0.28f), Offset(x, y), Size(w, tall), CornerRadius(3.dp.toPx())); if (second >= 0 && done > 0f) drawRoundRect(tone, Offset(x, y), Size(w * done, tall), CornerRadius(3.dp.toPx()))
            x += w + gap; at += span
        }
    }
}

@Composable
private fun Session(r: Rounds, onEnd: () -> Unit) {
    val c = Fg.c
    var gone by remember { mutableLongStateOf(0L) }
    var paused by remember { mutableStateOf(false) }
    val tone = remember { runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 80) }.getOrNull() }
    DisposableEffect(Unit) { onDispose { tone?.release() } }
    LaunchedEffect(paused) { var last = 0L; while (!paused) withFrameNanos { n -> if (last != 0L) gone += (n - last) / 1_000_000; last = n } }
    val second = (gone / 1000).toInt(); val now = r.at(second)
    // Três avisos curtos antes da troca e um longo na hora dela.
    LaunchedEffect(second) { if (second in 1..r.total) runCatching { if (now.part == Rounds.Part.OVER) tone?.startTone(ToneGenerator.TONE_CDMA_ABBR_ALERT, 900) else if (now.left == now.span) tone?.startTone(ToneGenerator.TONE_PROP_BEEP2, 420) else if (now.left <= 3) tone?.startTone(ToneGenerator.TONE_PROP_BEEP, 90) } }
    val over = now.part == Rounds.Part.OVER
    val hue = when (now.part) { Rounds.Part.WORK -> c.accent; Rounds.Part.REST -> c.second; else -> c.muted }
    val start = rememberStart(over)
    val exact = (now.left - (gone % 1000) / 1000f).coerceAtLeast(0f) / now.span
    Column(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(lerp(c.base, hue, 0.20f), c.base))).padding(36.dp), Arrangement.spacedBy(20.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        Txt(when (now.part) { Rounds.Part.LEAD -> t("Prepare-se"); Rounds.Part.WORK -> if (r.work >= 600) t("Foco") else t("Vai!"); Rounds.Part.REST -> t("Pausa"); else -> t("Muito bem!") }, Type.hero, hue, lines = 1)
        Box(Modifier.size(280.dp), Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) { val w = 13.dp.toPx(); val s = Size(size.width - w, size.height - w); drawArc(c.line, 0f, 360f, false, Offset(w / 2, w / 2), s, style = Stroke(w)); drawArc(hue, -90f, 360f * (if (over) 1f else exact), false, Offset(w / 2, w / 2), s, style = Stroke(w, cap = StrokeCap.Round)) }
            if (over) Icon(Ic.trophy, 96.dp, c.accent, true)
            else Column(horizontalAlignment = Alignment.CenterHorizontally) { Txt(if (now.span >= 60) mmss(now.left) else "${now.left}", Type.clock.copy(fontSize = Type.clock.fontSize * if (now.span >= 60) 0.86f else 1.3f, lineHeight = Type.clock.lineHeight * 1.2f), lines = 1); Txt(t("{0} de {1}", now.round, r.rounds), Type.label, c.muted, lines = 1) }
        }
        Strip(r, second, Modifier.width(620.dp).height(18.dp))
        Row(Modifier.lane(), Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)) {
            if (over) Button(t("De novo"), Ic.repeat, primary = true, requester = start) { gone = 0 }
            else Button(if (paused) t("Continuar") else t("Pausar"), if (paused) Ic.play else Ic.pause, primary = true, requester = start) { paused = !paused }
            Button(t("Terminar"), Ic.stop, onClick = onEnd)
        }
    }
}

// ---- Wi-Fi para visitas ----

@Composable
internal fun GuestsTool(hub: Hub) {
    rememberDrawer()
    val modals = LocalModals.current
    val c = Fg.c
    var mode by rememberSaveable { mutableStateOf("wifi") }
    var seen by remember { mutableStateOf(false) }
    val net by hub.net.now.collectAsState()
    val name = Drawer.text("visitas-rede").ifEmpty { if (net.link == Link.WIFI) net.name.trim('"').takeIf { it != "<unknown ssid>" }.orEmpty() else "" }
    val password = Drawer.text("visitas-senha"); val link = Drawer.text("codigo-texto")
    val start = rememberStart(mode)
    val text = if (mode == "wifi") (if (name.isEmpty()) "" else Drawer.wifi(name, password)) else link
    ToolFrame(t("Wi-Fi para visitas")) {
        Row(Modifier.lane(), Arrangement.spacedBy(8.dp)) { Chip(t("Wi-Fi"), mode == "wifi", Ic.wifi) { mode = "wifi" }; Chip(t("Link ou texto"), mode == "texto", Ic.link) { mode = "texto" } }
        Row(Modifier.fillMaxSize(), Arrangement.spacedBy(30.dp), Alignment.CenterVertically) {
            Box(Modifier.size(336.dp).background(if (text.isEmpty()) c.surface else Color.White, RoundedCornerShape(30.dp)), Alignment.Center) { if (text.isEmpty()) Icon(Ic.qr, 110.dp, c.line) else Qr(text, 304.dp) }
            Column(Modifier.weight(1f).keepFocus(), Arrangement.spacedBy(4.dp)) {
                if (mode == "wifi") {
                    Txt(if (text.isEmpty()) t("Escreva o nome da rede e a senha") else t("Aponte a câmera do celular"), Type.hero, modifier = Modifier.padding(start = 16.dp), lines = 2)
                    Txt(t("O celular entra na rede sozinho, sem ninguém ditar a senha."), Type.text, c.muted, Modifier.padding(start = 16.dp, bottom = 12.dp))
                    Line(t("Nome da rede"), glyph = Ic.wifi, value = name.ifEmpty { t("Escrever") }, requester = start) { modals.type(t("Nome da rede"), name, t("Igual ao que aparece no celular, com maiúsculas e minúsculas.")) { Drawer.put("visitas-rede", it.trim()) } }
                    Line(t("Senha"), if (password.isEmpty()) t("Sem senha, o código serve para uma rede aberta") else null, Ic.key, if (password.isEmpty()) t("Escrever") else if (seen) password else "••••••••") { modals.type(t("Senha da rede"), password, kind = Typing.SECRET) { Drawer.put("visitas-senha", it) } }
                    if (password.isNotEmpty()) Line(if (seen) t("Esconder a senha") else t("Mostrar a senha"), glyph = if (seen) Ic.eyeOff else Ic.eye) { seen = !seen }
                    if (password.isNotEmpty()) Line(t("Apagar a senha da TV"), glyph = Ic.trash) { Drawer.put("visitas-senha", ""); Drawer.put("visitas-rede", ""); seen = false }
                    Txt(t("A senha fica guardada só nesta TV. Quem lê o código entra na sua rede: se o roteador tiver uma rede de visitas, prefira ela."), Type.small, c.muted, Modifier.padding(start = 16.dp, top = 10.dp))
                } else {
                    Txt(if (text.isEmpty()) t("Um código com o que você quiser") else t("Aponte a câmera do celular"), Type.hero, modifier = Modifier.padding(start = 16.dp), lines = 2)
                    Txt(t("Um endereço de site, um número, um texto curto."), Type.text, c.muted, Modifier.padding(start = 16.dp, bottom = 12.dp))
                    Line(t("Link ou texto"), link.ifEmpty { null }, Ic.pencil, requester = start) { modals.type(t("Link ou texto"), link, kind = Typing.TEXT) { Drawer.put("codigo-texto", it.trim().take(600)) } }
                    if (link.isNotEmpty()) Line(t("Apagar"), glyph = Ic.trash) { Drawer.put("codigo-texto", "") }
                }
            }
        }
    }
}

// ---- Respirar ----

private class Breath(val name: String, val note: String, val steps: List<Int>)
/** Puxar o ar, segurar, soltar, esperar. */
private val BREATHS = listOf(Breath(k("Calma"), k("4 s puxando, 6 s soltando"), listOf(4, 0, 6, 0)), Breath(k("Quadrada"), k("4 s em cada parte"), listOf(4, 4, 4, 4)), Breath(k("Para dormir"), k("4 s puxando, 7 s segurando, 8 s soltando"), listOf(4, 7, 8, 0)))

@Composable
internal fun BreathTool() {
    val c = Fg.c
    var at by rememberSaveable { mutableIntStateOf(0) }
    var going by remember { mutableStateOf(false) }
    var time by remember { mutableFloatStateOf(0f) }
    val f = rememberStart()
    LaunchedEffect(going, at) { time = 0f; var last = 0L; while (going) withFrameNanos { n -> if (last != 0L) time += (n - last) / 1e9f; last = n } }
    val b = BREATHS[at]; val turn = b.steps.sum(); val into = time % turn
    var step = 0; var from = 0f; while (step < 3 && into >= from + b.steps[step]) { from += b.steps[step]; step++ }
    val k = if (b.steps[step] == 0) 0f else (into - from) / b.steps[step]
    val soft = 0.5f - 0.5f * cos(PI.toFloat() * k)
    val size = if (!going) 0.45f else when (step) { 0 -> 0.45f + 0.55f * soft; 1 -> 1f; 2 -> 1f - 0.55f * soft; else -> 0.45f }
    val word = if (!going) t("OK começa") else when (step) { 0 -> t("Puxe o ar"); 1 -> t("Segure"); 2 -> t("Solte devagar"); else -> t("Espere") }
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(c.deep, lerp(c.base, c.accent, 0.10f)))).focusRequester(f).onPreviewKeyEvent { e ->
        val n = e.nativeKeyEvent
        if (n.keyCode !in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_CENTER && n.keyCode != KeyEvent.KEYCODE_ENTER) return@onPreviewKeyEvent false
        if (n.action == KeyEvent.ACTION_DOWN && n.repeatCount == 0) when (n.keyCode) { KeyEvent.KEYCODE_DPAD_LEFT -> at = (at + BREATHS.size - 1) % BREATHS.size; KeyEvent.KEYCODE_DPAD_RIGHT -> at = (at + 1) % BREATHS.size; KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> going = !going }
        true
    }.focusable(), Alignment.Center) {
        Canvas(Modifier.size(430.dp)) { val r = this.size.minDimension / 2 * size; for (i in 4 downTo 1) drawCircle(lerp(c.accent, c.second, i / 5f).copy(alpha = 0.13f), min(r * (1f + i * 0.09f), this.size.minDimension / 2 * 1.4f)); drawCircle(Brush.radialGradient(listOf(lerp(c.accent, Color.White, 0.25f), c.accent), center - Offset(r * 0.25f, r * 0.3f), r * 1.3f), r * 0.86f) }
        Column(horizontalAlignment = Alignment.CenterHorizontally) { Txt(word, Type.title, c.onAccent, lines = 1, align = TextAlign.Center); if (going) Txt("${(b.steps[step] - (into - from)).toInt() + 1}", Type.hero, c.onAccent, lines = 1) }
        Column(Modifier.align(Alignment.BottomCenter).padding(bottom = 26.dp), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Ic.left, 16.dp, c.accent, true); Txt(t(b.name), Type.heading, lines = 1); Icon(Ic.right, 16.dp, c.accent, true) }
            Txt(t(b.note), Type.small, c.muted, lines = 1)
        }
        Txt(t("Respirar"), Type.hero, modifier = Modifier.align(Alignment.TopStart).padding(start = 44.dp, top = 28.dp), lines = 1)
        if (going) Txt(t("{0} min", (time / 60).toInt()), Type.title, c.muted, Modifier.align(Alignment.TopEnd).padding(end = 44.dp, top = 32.dp), lines = 1)
    }
}
