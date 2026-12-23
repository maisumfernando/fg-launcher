package com.fglauncher.app.ui.tools

import android.view.KeyEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.fglauncher.app.Hub
import com.fglauncher.app.core.I18n
import com.fglauncher.app.core.k
import com.fglauncher.app.core.t
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.tools.Countdown
import com.fglauncher.app.tools.Holidays
import com.fglauncher.app.tools.Sounds
import com.fglauncher.app.tools.Stopwatch
import com.fglauncher.app.tools.Tune
import com.fglauncher.app.ui.GlyphCard
import com.fglauncher.app.ui.kit.Bud
import com.fglauncher.app.ui.kit.Button
import com.fglauncher.app.ui.kit.Chip
import com.fglauncher.app.ui.kit.Glass
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Icon
import com.fglauncher.app.ui.kit.Line
import com.fglauncher.app.ui.kit.LocalModals
import com.fglauncher.app.ui.kit.OnBack
import com.fglauncher.app.ui.kit.Sheet
import com.fglauncher.app.ui.kit.SliderLine
import com.fglauncher.app.ui.kit.Txt
import com.fglauncher.app.ui.kit.Typing
import com.fglauncher.app.ui.kit.keepFocus
import com.fglauncher.app.ui.kit.lane
import com.fglauncher.app.ui.kit.rememberTouch
import com.fglauncher.app.ui.kit.body
import com.fglauncher.app.ui.kit.tv
import com.fglauncher.app.ui.kit.type
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.security.SecureRandom
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle as DayStyle
import java.time.temporal.WeekFields

private fun digits(ms: Long, up: Boolean = true): String {
    val s = if (up) (ms + 999) / 1000 else ms / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

private val Huge @Composable get() = Type.clock.copy(fontSize = Type.clock.fontSize * 1.18f, lineHeight = Type.clock.lineHeight * 1.18f)

// ---- Timer e cronômetro ----

@Composable
internal fun TimerTool(hub: Hub) {
    var watch by rememberSaveable { mutableStateOf(Stopwatch.state.value.from != null && !Countdown.state.value.running) }
    ToolFrame(t("Timer e cronômetro")) {
        Row(Modifier.lane(), Arrangement.spacedBy(8.dp)) { Chip(t("Timer"), !watch, Ic.hourglass) { watch = false }; Chip(t("Cronômetro"), watch, Ic.timer) { watch = true } }
        if (watch) Watch() else Down(hub)
    }
}

@Composable
private fun Down(hub: Hub) {
    val s by Countdown.state.collectAsState()
    var wish by rememberSaveable { mutableLongStateOf(5 * 60_000L) }
    var now by remember { mutableLongStateOf(s.now()) }
    LaunchedEffect(s) { do { now = s.now(); delay(200) } while (s.running) }
    val busy = s.running || s.left > 0
    val start = rememberStart(busy)
    Column(Modifier.fillMaxSize(), Arrangement.spacedBy(18.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        val c = Fg.c
        Box(Modifier.size(228.dp), Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val w = 10.dp.toPx(); val p = if (busy && s.total > 0) now / s.total.toFloat() else 1f
                drawArc(c.line, 0f, 360f, false, Offset(w, w), androidx.compose.ui.geometry.Size(size.width - 2 * w, size.height - 2 * w), style = Stroke(w))
                drawArc(c.accent, -90f, 360f * p, false, Offset(w, w), androidx.compose.ui.geometry.Size(size.width - 2 * w, size.height - 2 * w), style = Stroke(w, cap = StrokeCap.Round))
            }
            Txt(digits(if (busy) now else wish), Type.clock.copy(fontSize = Type.clock.fontSize * if ((if (busy) now else wish) >= 3_600_000) 0.42f else 0.62f, lineHeight = Type.clock.lineHeight * 0.76f), lines = 1)
        }
        Row(Modifier.lane(), Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
            if (!busy) {
                Bud(Ic.minus, t("Menos um minuto")) { wish = (wish - 60_000).coerceAtLeast(60_000) }
                Button(t("Começar"), Ic.play, primary = true, requester = start) { Countdown.start(hub, wish) }
                Bud(Ic.plus, t("Mais um minuto")) { wish = (wish + 60_000).coerceAtMost(12 * 3_600_000L) }
            } else {
                Button(if (s.running) t("Pausar") else t("Continuar"), if (s.running) Ic.pause else Ic.play, primary = true, requester = start) { if (s.running) Countdown.pause() else Countdown.resume(hub) }
                Button(t("Mais um minuto"), Ic.plus) { Countdown.add(hub, 60_000) }
                Button(t("Parar"), Ic.stop) { Countdown.stop() }
            }
        }
        if (!busy) Row(Modifier.lane(), Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) { listOf(1, 3, 5, 10, 15, 20, 30, 45, 60).forEach { m -> Chip(t("{0} min", m), wish == m * 60_000L) { wish = m * 60_000L } } }
        else Txt(t("Pode sair daqui: o aviso aparece por cima do que estiver aberto."), Type.small, c.muted)
    }
}

@Composable
private fun Watch() {
    val s by Stopwatch.state.collectAsState()
    var now by remember { mutableLongStateOf(s.now()) }
    LaunchedEffect(s) { do { now = s.now(); withFrameNanos { } } while (s.from != null) }
    val start = rememberStart()
    Row(Modifier.fillMaxSize(), Arrangement.spacedBy(30.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(24.dp), Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.Bottom) { Txt(digits(now, up = false), Huge, lines = 1); Txt(".%02d".format(now / 10 % 100), Type.hero, Fg.c.muted, Modifier.padding(bottom = 18.dp), lines = 1) }
            Row(Modifier.lane(), Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)) {
                Button(if (s.from != null) t("Pausar") else if (s.before > 0) t("Continuar") else t("Começar"), if (s.from != null) Ic.pause else Ic.play, primary = true, requester = start) { Stopwatch.toggle() }
                Button(t("Marcar volta"), Ic.flag) { Stopwatch.lap() }
                Button(t("Zerar"), Ic.undo) { Stopwatch.reset() }
            }
        }
        if (s.laps.isNotEmpty()) Glass(Modifier.width(300.dp).fillMaxHeight(), corner = 28.dp) {
            LazyColumn(Modifier.padding(14.dp).keepFocus()) { itemsIndexed(s.laps) { i, at -> Line(t("Volta {0}", s.laps.size - i), t("Total {0}", digits(at, up = false)), value = (at - (s.laps.getOrNull(i + 1) ?: 0)).let { "${digits(it, up = false)}.%02d".format(it / 10 % 100) }) {} } }
        }
    }
}

/** O aviso do fim, por cima do que estiver aberto. */
@Composable
internal fun TimeUp(hub: Hub, total: Long, close: () -> Unit) {
    val first = rememberStart()
    Sheet(t("O tempo acabou"), t("Timer de {0}", digits(total)), width = 440.dp, glyph = Ic.timer) {
        Row(Modifier.keepFocus(), Arrangement.spacedBy(10.dp)) { Button(t("Parar"), Ic.check, primary = true, requester = first) { close() }; Button(t("Mais 5 minutos")) { close(); Countdown.start(hub, 5 * 60_000L) } }
    }
}

// ---- Calendário ----

@Composable
internal fun CalendarTool() {
    val today = remember { LocalDate.now() }
    var month by remember { mutableStateOf(YearMonth.now()) }
    val locale = I18n.locale
    val start = rememberStart()
    val monday = remember(locale) { WeekFields.of(locale).firstDayOfWeek }
    val brazil = I18n.current.tag == "pt-BR"
    val feasts = remember(month.year) { if (brazil) Holidays.brazil(month.year) else emptyList() }
    ToolFrame(t("Calendário")) {
        Row(Modifier.fillMaxSize(), Arrangement.spacedBy(28.dp)) {
            Glass(Modifier.weight(1f).fillMaxHeight(), corner = 28.dp) {
                Column(Modifier.fillMaxSize().padding(22.dp), Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth()) { for (i in 0L..6L) { val d = monday.plus(i); Txt(d.getDisplayName(DayStyle.SHORT, locale).trimEnd('.'), Type.label, if (d == DayOfWeek.SUNDAY) Fg.c.accent else Fg.c.muted, Modifier.weight(1f), lines = 1, align = TextAlign.Center) } }
                    val before = (month.atDay(1).dayOfWeek.value - monday.value + 7) % 7
                    for (week in 0 until (before + month.lengthOfMonth() + 6) / 7) Row(Modifier.fillMaxWidth().weight(1f)) {
                        for (i in 0..6) {
                            val n = week * 7 + i - before + 1
                            Box(Modifier.weight(1f).fillMaxHeight(), Alignment.Center) {
                                if (n in 1..month.lengthOfMonth()) {
                                    val d = month.atDay(n); val now = d == today; val feast = feasts.any { it.month == d.monthValue && it.day == n && !it.free }
                                    if (now) Box(Modifier.size(46.dp).background(Fg.c.accent, CircleShape))
                                    Txt("$n", Type.title, if (now) Fg.c.onAccent else if (feast || d.dayOfWeek == DayOfWeek.SUNDAY) Fg.c.accent else Fg.c.text, lines = 1)
                                }
                            }
                        }
                    }
                }
            }
            Column(Modifier.width(300.dp).fillMaxHeight(), Arrangement.spacedBy(14.dp)) {
                Txt(month.month.getDisplayName(DayStyle.FULL_STANDALONE, locale).replaceFirstChar { it.titlecase(locale) }, Type.hero, lines = 1)
                Txt("${month.year}", Type.title, Fg.c.muted)
                Row(Modifier.keepFocus(), Arrangement.spacedBy(8.dp)) { Bud(Ic.arrowLeft, t("Mês anterior")) { month = month.minusMonths(1) }; Bud(Ic.calendar, t("Hoje"), requester = start) { month = YearMonth.now() }; Bud(Ic.arrowRight, t("Próximo mês")) { month = month.plusMonths(1) } }
                feasts.filter { it.month == month.monthValue }.distinctBy { it.name }.forEach { f ->
                    val days = feasts.filter { it.month == f.month && it.name == f.name }.joinToString(" e ") { "${it.day}" }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Txt(days, Type.label, Fg.c.accent); Column { Txt(f.name, Type.label); if (f.free) Txt("Ponto facultativo", Type.small, Fg.c.muted) } }
                }
            }
        }
    }
}

// ---- Placar ----

/** Fica na memória enquanto a TV estiver ligada: sair para ver uma mensagem não apaga o jogo. */
private object Match { var a by mutableIntStateOf(0); var b by mutableIntStateOf(0); var winsA by mutableIntStateOf(0); var winsB by mutableIntStateOf(0); var nameA by mutableStateOf(""); var nameB by mutableStateOf(""); var step by mutableIntStateOf(1) }

@Composable
internal fun Scoreboard(hub: Hub) {
    val modals = LocalModals.current
    val first = rememberStart()
    val a = Match.nameA.ifEmpty { t("Nós") }; val b = Match.nameB.ifEmpty { t("Eles") }
    ToolFrame(t("Placar")) {
        Row(Modifier.fillMaxWidth().weightless(330).keepFocus(), Arrangement.spacedBy(22.dp)) {
            Side(a, Match.a, Match.winsA, Modifier.weight(1f), first, { Match.a = (Match.a - Match.step).coerceAtLeast(0) }) { Match.a += Match.step }
            Side(b, Match.b, Match.winsB, Modifier.weight(1f), null, { Match.b = (Match.b - Match.step).coerceAtLeast(0) }) { Match.b += Match.step }
        }
        Row(Modifier.fillMaxWidth().keepFocus(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Button(t("Cada ponto vale {0}", Match.step), Ic.plus) { Match.step = when (Match.step) { 1 -> 2; 2 -> 3; 3 -> 5; 5 -> 10; else -> 1 } }
            Button(t("Fim da partida"), Ic.trophy) { if (Match.a != Match.b) { val won = Match.a > Match.b; if (won) Match.winsA++ else Match.winsB++; hub.toast(t("Vitória: {0}", if (won) a else b)); Match.a = 0; Match.b = 0 } else hub.toast(t("Está empatado")) }
            Button(t("Zerar"), Ic.undo) { if (Match.a == 0 && Match.b == 0) { Match.winsA = 0; Match.winsB = 0 } else { Match.a = 0; Match.b = 0 } }
            Button(t("Nomes"), Ic.pencil) { modals.type(t("Primeiro time"), Match.nameA) { x -> Match.nameA = x.take(18); modals.type(t("Segundo time"), Match.nameB) { y -> Match.nameB = y.take(18) } } }
            Txt(t("OK soma, segurar OK tira"), Type.small, Fg.c.muted, lines = 1)
        }
    }
}

private fun Modifier.weightless(h: Int) = height(h.dp)

@Composable
private fun Side(name: String, score: Int, wins: Int, modifier: Modifier, requester: FocusRequester?, onLess: () -> Unit, onMore: () -> Unit) {
    val touch = rememberTouch()
    val c = Fg.c
    Column(modifier.fillMaxHeight().body(touch, 30.dp, c.surface, sink = 0.02f).tv(touch, 30.dp, fill = true, requester = requester, onLong = onLess, onClick = onMore).padding(24.dp), Arrangement.SpaceBetween, Alignment.CenterHorizontally) {
        Txt(name, Type.title, lines = 1, heat = touch.heat, hot = c.onAccent)
        Txt("$score", Type.clock.copy(fontSize = Type.clock.fontSize * if (score > 99) 1.4f else 1.55f, lineHeight = Type.clock.lineHeight * if (score > 99) 1.4f else 1.55f), lines = 1, heat = touch.heat, hot = c.onAccent)
        Txt(if (wins == 0) " " else if (wins == 1) t("1 vitória") else t("{0} vitórias", wins), Type.label, c.muted, lines = 1, heat = touch.heat, hot = c.onAccent)
    }
}

// ---- Sorteio ----

private object Urn { var from by mutableIntStateOf(1); var to by mutableIntStateOf(100); var names by mutableStateOf(emptyList<String>()); var once by mutableStateOf(true); var out by mutableStateOf(emptyList<String>()) }

@Composable
internal fun DrawTool(hub: Hub) {
    val modals = LocalModals.current
    val scope = rememberCoroutineScope()
    val luck = remember { SecureRandom() }
    var mode by rememberSaveable { mutableStateOf("number") }
    var shown by remember(mode) { mutableStateOf("") }
    var rolling by remember { mutableStateOf(false) }
    val go = rememberStart()
    fun pool(): List<String> = when (mode) {
        "number" -> { val lo = minOf(Urn.from, Urn.to); val hi = maxOf(Urn.from, Urn.to); if (hi - lo > 9_999) emptyList() else (lo..hi).map { "$it" } }
        "names" -> Urn.names; "coin" -> listOf(t("Cara"), t("Coroa")); else -> (1..6).map { "$it" }
    }
    fun roll() {
        if (rolling) return
        val keeps = mode == "number" || mode == "names"
        val all = pool().let { l -> if (keeps && Urn.once) l.filter { it !in Urn.out } else l }
        val wide = mode == "number" && all.isEmpty() && kotlin.math.abs(Urn.to - Urn.from) > 9_999
        if (all.isEmpty() && !wide) { hub.toast(if (mode == "names" && Urn.names.isEmpty()) t("Escreva os nomes primeiro") else t("Todos já saíram. Limpe os resultados para recomeçar.")); return }
        fun one() = if (wide) "${minOf(Urn.from, Urn.to) + luck.nextInt(kotlin.math.abs(Urn.to - Urn.from) + 1)}" else all[luck.nextInt(all.size)]
        rolling = true
        scope.launch {
            // Primeiro sai o resultado; o que passa na tela até ele é só suspense.
            val end = one()
            var wait = 38L
            while (wait < 210) { shown = one(); delay(wait); wait = wait * 118 / 100 + 1 }
            shown = end
            if (keeps) Urn.out = (listOf(end) + Urn.out).take(60)
            rolling = false
        }
    }
    ToolFrame(t("Sorteio")) {
        Row(Modifier.lane(), Arrangement.spacedBy(8.dp)) { listOf(Triple("number", k("Número"), Ic.sort), Triple("names", k("Nomes"), Ic.users), Triple("coin", k("Cara ou coroa"), Ic.coin), Triple("dice", k("Dado"), Ic.dice)).forEach { (id, n, g) -> Chip(t(n), mode == id, g) { if (!rolling) { mode = id; Urn.out = emptyList() } } } }
        Row(Modifier.fillMaxSize(), Arrangement.spacedBy(28.dp)) {
            Column(Modifier.weight(1f).fillMaxHeight().keepFocus(), Arrangement.spacedBy(18.dp), Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(30.dp)).background(Fg.c.surface), Alignment.Center) {
                    val c = Fg.c
                    if (mode == "dice" && shown.isNotEmpty()) Canvas(Modifier.size(190.dp)) {
                        drawRoundRect(if (rolling) c.line else c.accent, cornerRadius = CornerRadius(size.width * 0.2f))
                        val n = shown.toInt(); val u = size.width / 4
                        val at = buildList { if (n % 2 == 1) add(2f to 2f); if (n > 1) { add(1f to 1f); add(3f to 3f) }; if (n > 3) { add(3f to 1f); add(1f to 3f) }; if (n == 6) { add(1f to 2f); add(3f to 2f) } }
                        at.forEach { (x, y) -> drawCircle(if (rolling) c.muted else c.onAccent, u * 0.36f, Offset(x * u, y * u)) }
                    } else Txt(shown.ifEmpty { "?" }, if (shown.length <= 6) Type.clock.copy(fontSize = Type.clock.fontSize * 1.5f, lineHeight = Type.clock.lineHeight * 1.5f) else Type.clock.copy(fontSize = Type.clock.fontSize * 0.55f, lineHeight = Type.clock.lineHeight * 0.6f), if (rolling || shown.isEmpty()) c.muted else c.accent, Modifier.padding(horizontal = 24.dp), lines = 2, align = TextAlign.Center)
                }
                Button(if (rolling) t("Sorteando…") else t("Sortear"), Ic.shuffle, primary = true, requester = go) { roll() }
            }
            if (mode == "number" || mode == "names") Glass(Modifier.width(330.dp).fillMaxHeight(), corner = 28.dp) {
                Column(Modifier.padding(14.dp).keepFocus(), Arrangement.spacedBy(2.dp)) {
                    if (mode == "number") {
                        Line(t("De"), value = "${Urn.from}") { modals.type(t("Menor número"), "${Urn.from}", kind = Typing.NUMBER) { v -> v.toIntOrNull()?.let { Urn.from = it.coerceIn(0, 9_999_999) } } }
                        Line(t("Até"), value = "${Urn.to}") { modals.type(t("Maior número"), "${Urn.to}", kind = Typing.NUMBER) { v -> v.toIntOrNull()?.let { Urn.to = it.coerceIn(0, 9_999_999) } } }
                    } else Line(t("Nomes"), if (Urn.names.isEmpty()) t("Escreva ou cole pelo celular, separados por vírgula") else Urn.names.joinToString(", "), Ic.pencil, "${Urn.names.size}") { modals.type(t("Nomes"), Urn.names.joinToString(", "), t("Separe com vírgula. Pelo celular é mais rápido: dá para colar uma lista inteira.")) { v -> Urn.names = v.split(',', '\n', ';').map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(2_000); Urn.out = emptyList() } }
                    Line(t("Não repetir"), t("Quem já saiu não volta"), on = Urn.once) { Urn.once = !Urn.once }
                    if (Urn.out.isNotEmpty()) {
                        Line(t("Limpar os resultados"), glyph = Ic.broom) { Urn.out = emptyList(); shown = "" }
                        Txt(Urn.out.joinToString("   "), Type.label, Fg.c.muted, Modifier.padding(16.dp), lines = 6)
                    }
                }
            }
        }
    }
}

// ---- Sons para dormir ----

@Composable
internal fun SoundsTool(hub: Hub) {
    val now by Sounds.playing.collectAsState()
    var volume by remember { mutableIntStateOf((Sounds.volume * 100).toInt()) }
    var span by rememberSaveable { mutableIntStateOf(60) }
    var off by rememberSaveable { mutableStateOf(false) }
    var night by remember { mutableStateOf(false) }
    val first = rememberStart(night)
    fun time() { val on = Sounds.playing.value != null; Sounds.until = if (on && span > 0) android.os.SystemClock.elapsedRealtime() + span * 60_000L else null; if (off && on && span > 0) hub.sleep.start(span) else if (off) hub.sleep.cancel() }
    if (night) { Blackout { night = false }; return }
    ToolFrame(t("Sons para dormir")) {
        Column(Modifier.keepFocus(), Arrangement.spacedBy(12.dp)) {
            Tune.entries.chunked(4).forEachIndexed { r, line -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { line.forEachIndexed { i, x ->
                GlyphCard(when (x) { Tune.RAIN -> Ic.rain; Tune.SEA -> Ic.waves; Tune.WIND -> Ic.leaf; Tune.FIRE -> Ic.flame; Tune.FAN -> Ic.fan; else -> Ic.sound }, t(x.label), if (now == x) t("Tocando") else null, on = now == x, width = 209.dp, height = 92.dp, requester = if (r == 0 && i == 0) first else null) { Sounds.toggle(hub.app, x); time() }
            } } }
        }
        SliderLine(t("Volume"), volume, 5..100, 5, glyph = Ic.volume) { volume = it; Sounds.volume = it / 100f }
        Row(Modifier.fillMaxWidth().keepFocus(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Txt(t("Tocar por"), Type.label, Fg.c.muted, Modifier.padding(start = 16.dp, end = 6.dp)); listOf(15, 30, 60, 120, 0).forEach { m -> Chip(if (m == 0) t("Sem parar") else t("{0} min", m), span == m) { span = m; time() } }
            Spacer(Modifier.weight(1f)); Button(t("Escurecer a tela"), Ic.moon) { night = true }
        }
        Line(t("Desligar a TV no fim"), if (span == 0) t("Escolha um tempo acima") else null, Ic.power, on = off && span > 0) { off = !off; if (!off) hub.sleep.cancel() else time() }
    }
}

/** Tela toda preta, com o som tocando. Qualquer botão traz tudo de volta. */
@Composable
private fun Blackout(onWake: () -> Unit) {
    val f = rememberStart()
    OnBack { onWake() }
    Box(Modifier.fillMaxSize().background(Color.Black).focusRequester(f).onPreviewKeyEvent { e -> val n = e.nativeKeyEvent; if (n.keyCode in KeyEvent.KEYCODE_VOLUME_UP..KeyEvent.KEYCODE_VOLUME_DOWN || n.keyCode == KeyEvent.KEYCODE_VOLUME_MUTE) false else { if (n.action == KeyEvent.ACTION_UP) onWake(); true } }.focusable())
}

// ---- Luminária ----

private class Glow(val name: String, val top: Color, val bottom: Color = top)

private val GLOWS = listOf(
    Glow(k("Luz de vela"), Color(0xFFFF9A3C), Color(0xFFE8641B)), Glow(k("Luz quente"), Color(0xFFFFCB94)), Glow(k("Luz do dia"), Color(0xFFFFF6EA)), Glow(k("Luz fria"), Color(0xFFE4EEFF)),
    Glow(k("Pôr do sol"), Color(0xFFFFB45E), Color(0xFFC63B52)), Glow(k("Vermelha"), Color(0xFFE5301C)), Glow(k("Rosa"), Color(0xFFFF7FB2)), Glow(k("Azul"), Color(0xFF3566F2)), Glow(k("Verde"), Color(0xFF35C97E)),
)

@Composable
internal fun Lamp() {
    var at by rememberSaveable { mutableIntStateOf(1) }
    var light by rememberSaveable { mutableIntStateOf(80) }
    var hint by remember { mutableIntStateOf(1) }
    var told by remember { mutableStateOf(true) }
    val f = rememberStart()
    LaunchedEffect(hint) { told = true; delay(3_500); told = false }
    val g = GLOWS[at]
    val a = com.fglauncher.app.ui.kit.tint(g.top); val b = com.fglauncher.app.ui.kit.tint(g.bottom)
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(a, b))).focusRequester(f).onPreviewKeyEvent { e ->
        val n = e.nativeKeyEvent
        if (n.keyCode !in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_CENTER && n.keyCode != KeyEvent.KEYCODE_ENTER) return@onPreviewKeyEvent false
        if (n.action == KeyEvent.ACTION_DOWN) { when (n.keyCode) { KeyEvent.KEYCODE_DPAD_LEFT -> at = (at + GLOWS.size - 1) % GLOWS.size; KeyEvent.KEYCODE_DPAD_RIGHT -> at = (at + 1) % GLOWS.size; KeyEvent.KEYCODE_DPAD_UP -> light = (light + 10).coerceAtMost(100); KeyEvent.KEYCODE_DPAD_DOWN -> light = (light - 10).coerceAtLeast(5) }; hint++ }
        true
    }.focusable()) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = (1f - light / 100f) * 0.96f)))
        if (told) Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 34.dp).background(Color.Black.copy(alpha = 0.62f), RoundedCornerShape(40.dp)).padding(horizontal = 24.dp, vertical = 13.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            Icon(Ic.lamp, 22.dp, Color.White); Txt(t(g.name), Type.label, Color.White); Txt("$light%", Type.label, Color.White); Txt(t("Esquerda e direita mudam a cor; cima e baixo, a força"), Type.small, Color.White.copy(alpha = 0.8f), lines = 1)
        }
    }
}
