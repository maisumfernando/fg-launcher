package com.fglauncher.app.desk

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fglauncher.app.Hub
import com.fglauncher.app.Place
import com.fglauncher.app.core.I18n
import com.fglauncher.app.core.k
import com.fglauncher.app.core.t
import com.fglauncher.app.data.WeatherRepo
import com.fglauncher.app.system.Actions
import com.fglauncher.app.system.Notices
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.kit.Glyph
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Icon
import com.fglauncher.app.ui.kit.LocalShade
import com.fglauncher.app.ui.kit.Meter
import com.fglauncher.app.ui.kit.Txt
import com.fglauncher.app.ui.rememberClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Calendar
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Os widgets da área de trabalho. Regra de todos: parados, não gastam nada. Cada um só se refaz quando o que ele mostra
 * muda, e nenhum tem animação contínua.
 */
object Widgets {
    /** @param sizes largura, altura e nome de cada tamanho; o primeiro é o de fábrica. */
    class Info(val id: String, val title: String, val note: String, val glyph: Glyph, val sizes: List<Triple<Int, Int, String>>, val looks: List<String> = emptyList())

    private val small = k("Pequeno"); private val mid = k("Médio"); private val big = k("Grande")
    val all = listOf(
        Info("w:clock", k("Relógio"), k("Hora e data"), Ic.clock, listOf(Triple(3, 2, big), Triple(2, 1, small)), listOf(k("Números"), k("Ponteiros"), k("Só a hora"))),
        Info("w:month", k("Calendário do mês"), k("O mês com o dia de hoje marcado"), Ic.calendar, listOf(Triple(3, 3, mid), Triple(2, 2, small))),
        Info("w:tasks", k("Tarefas"), k("Uma lista para marcar o que já foi feito"), Ic.checkSquare, listOf(Triple(3, 3, mid), Triple(3, 2, small), Triple(3, 4, big))),
        Info("w:note", k("Lembrete"), k("Um papel para anotar na própria tela"), Ic.pencil, listOf(Triple(2, 2, small), Triple(3, 2, mid), Triple(3, 3, big)), listOf(k("Papel creme"), k("Papel verde"), k("Papel azul"), k("Papel rosa"))),
        Info("w:weather", k("Clima"), k("Agora e nas próximas horas"), Ic.cloudSun, listOf(Triple(3, 2, mid), Triple(2, 1, small))),
        Info("w:photo", k("Porta-retratos"), k("Uma foto sua na tela"), Ic.image, listOf(Triple(2, 2, small), Triple(3, 2, mid), Triple(4, 3, big))),
        Info("w:search", k("Busca"), k("Procura na internet sem abrir o navegador antes"), Ic.search, listOf(Triple(4, 1, mid), Triple(3, 1, small))),
        Info("w:drives", k("Memória e pendrives"), k("Quanto espaço resta em cada lugar"), Ic.usb, listOf(Triple(3, 2, mid), Triple(3, 3, big))),
        Info("w:playing", k("Tocando agora"), k("Controla a música de qualquer aplicativo"), Ic.music, listOf(Triple(3, 1, mid))),
    )
    fun of(id: String) = all.firstOrNull { it.id == id }
}

/** A chapa de um widget: opaca o bastante para se ler sobre qualquer foto. */
@Composable
private fun Slab(tone: Color = Fg.c.surface.copy(alpha = 0.90f), content: @Composable ColumnScope.() -> Unit) = CompositionLocalProvider(LocalShade provides null) { Column(Modifier.fillMaxSize().clip(RoundedCornerShape(18.dp)).background(tone).border(1.dp, Fg.c.line.copy(alpha = 0.6f), RoundedCornerShape(18.dp)).padding(12.dp), content = content) }

@Composable
fun Widget(hub: Hub, desk: Desk, p: Piece, ink: Color) {
    when (p.what) {
        "w:clock" -> Clock(p, ink)
        "w:month" -> Slab { Month() }
        "w:tasks" -> Slab { Tasks(desk, p) }
        "w:note" -> Note(desk, p)
        "w:weather" -> Slab { WeatherNow(hub, p) }
        "w:photo" -> Frame(hub, p)
        "w:search" -> Search(desk)
        "w:drives" -> Slab { Space(hub, desk) }
        "w:playing" -> Slab { Playing(hub) }
    }
}

/** O que o clique num widget faz, fora dos botões dele. */
fun widgetTap(hub: Hub, desk: Desk, p: Piece) { when (p.what) { "w:clock" -> desk.open("timer"); "w:month" -> desk.open("calendar"); "w:photo" -> desk.choosing = Choosing(false, listOf("image/*")) { f -> f.firstOrNull()?.let { x -> desk.floor.edit(p.id) { it.copy(data = x.path) } } }; "w:weather" -> if (hub.weather.now.value == null) { desk.away = true; Actions.show(hub, Place.SETTINGS) }; "w:drives" -> desk.open("files") } }

@Composable
private fun Clock(p: Piece, ink: Color) = BoxWithConstraints(Modifier.fillMaxSize(), Alignment.Center) {
    val (time, day) = rememberClock(); val h = maxHeight.value; val wide = maxWidth.value
    if (p.look == 1) {
        val now = remember(time) { Calendar.getInstance() }; val hot = Fg.c.accent; val face = Fg.c.surface.copy(alpha = 0.90f); val line = Fg.c.text; val soft = Fg.c.muted
        Canvas(Modifier.size(minOf(maxWidth, maxHeight))) {
            val r = size.minDimension / 2; drawCircle(face); drawCircle(soft.copy(alpha = 0.5f), r - 1.dp.toPx(), style = Stroke(1.5f.dp.toPx()))
            fun at(part: Float, far: Float): Offset { val a = part * 2 * PI - PI / 2; return center + Offset((cos(a) * r * far).toFloat(), (sin(a) * r * far).toFloat()) }
            for (i in 0..11) drawLine(if (i % 3 == 0) line else soft, at(i / 12f, if (i % 3 == 0) 0.80f else 0.86f), at(i / 12f, 0.91f), (if (i % 3 == 0) 3f else 1.6f).dp.toPx(), StrokeCap.Round)
            val m = now.get(Calendar.MINUTE); val hr = now.get(Calendar.HOUR) + m / 60f
            drawLine(line, center, at(hr / 12f, 0.50f), 5.dp.toPx(), StrokeCap.Round); drawLine(hot, center, at(m / 60f, 0.74f), 3.4f.dp.toPx(), StrokeCap.Round); drawCircle(hot, 5.dp.toPx())
        }
    } else Column(horizontalAlignment = Alignment.CenterHorizontally) {
        // O tamanho da letra acompanha o do widget.
        val big = (h * if (p.look == 2) 0.62f else 0.50f).coerceAtMost(wide * 0.36f)
        Txt(time, Type.clock.copy(fontSize = big.sp, lineHeight = big.sp), ink, lines = 1)
        if (p.look == 0) Txt(day, Type.label.copy(fontSize = (big * 0.21f).coerceIn(10f, 20f).sp), ink, lines = 1)
    }
}

@Composable
private fun ColumnScope.Month() {
    val c = Fg.c; val (_, day) = rememberClock(); val locale = I18n.locale
    val now = remember(day) { Calendar.getInstance() }
    val name = remember(day, locale) { java.text.SimpleDateFormat("LLLL yyyy", locale).format(now.time).replaceFirstChar { it.titlecase(locale) } }
    val first = remember(day, locale) { (now.clone() as Calendar).apply { set(Calendar.DAY_OF_MONTH, 1) } }
    val start = Calendar.getInstance(locale).firstDayOfWeek; val pad = (first.get(Calendar.DAY_OF_WEEK) - start + 7) % 7; val days = now.getActualMaximum(Calendar.DAY_OF_MONTH); val today = now.get(Calendar.DAY_OF_MONTH)
    val heads = remember(locale) { val s = java.text.DateFormatSymbols(locale).shortWeekdays; (0..6).map { s[(start - 1 + it) % 7 + 1].take(1).uppercase(locale) } }
    Txt(name, Type.label, c.accent, Modifier.padding(start = 4.dp, bottom = 4.dp), lines = 1)
    Row(Modifier.fillMaxWidth()) { heads.forEach { Txt(it, Type.small, c.muted, Modifier.weight(1f), lines = 1, align = TextAlign.Center) } }
    val rows = (pad + days + 6) / 7
    for (r in 0 until rows) Row(Modifier.fillMaxWidth().weight(1f), verticalAlignment = Alignment.CenterVertically) { for (i in 0..6) { val d = r * 7 + i - pad + 1; Box(Modifier.weight(1f), Alignment.Center) { if (d in 1..days) Box(if (d == today) Modifier.size(22.dp).background(c.accent, RoundedCornerShape(11.dp)) else Modifier, Alignment.Center) { Txt("$d", Type.small, if (d == today) c.onAccent else c.text, lines = 1) } } } }
}

/** As tarefas ficam na própria configuração, uma por linha; as feitas começam com um sinal. */
@Composable
private fun ColumnScope.Tasks(desk: Desk, p: Piece) {
    val c = Fg.c; val list = remember(p.data) { p.data.lines().filter { it.isNotEmpty() } }
    var text by remember { mutableStateOf("") }
    fun save(l: List<String>) = desk.floor.edit(p.id) { it.copy(data = l.joinToString("\n")) }
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) { Txt(t("Tarefas"), Type.label, c.accent, lines = 1); val left = list.count { !it.startsWith("✓") }; Txt(if (list.isEmpty()) "" else if (left == 0) t("Tudo feito") else "$left", Type.small, c.muted, lines = 1) }
    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
        list.forEachIndexed { i, x ->
            key(i, x) {
                val done = x.startsWith("✓"); val over = rememberOver()
                Row(Modifier.fillMaxWidth().wash(over, 8.dp).mouse(over, x) { save(list.toMutableList().also { it[i] = if (done) x.drop(1) else "✓$x" }) }.padding(horizontal = 4.dp, vertical = 4.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    Icon(if (done) Ic.checkSquare else Ic.square, 16.dp, if (done) c.accent else c.muted, done)
                    Txt(if (done) x.drop(1) else x, Type.text.copy(textDecoration = if (done) TextDecoration.LineThrough else null), if (done) c.muted else c.text, Modifier.weight(1f), lines = 2)
                    if (over.inside) Tap(Ic.x, t("Apagar"), 20.dp) { save(list.filterIndexed { n, _ -> n != i }) }
                }
            }
        }
    }
    Input(text, { text = it }, Modifier.fillMaxWidth().height(30.dp), t("Nova tarefa"), Ic.plus, style = Type.small) { if (text.isNotBlank()) { save(list + text.trim().replace('\n', ' ').take(120)); text = "" } }
}

@Composable
private fun Note(desk: Desk, p: Piece) {
    val paper = listOf(Color(0xFFF6E3B4), Color(0xFFCFE6C4), Color(0xFFC6DDF0), Color(0xFFF3CFD2))[p.look.coerceIn(0, 3)]; val ink = Color(0xFF2B2016)
    var text by remember(p.id) { mutableStateOf(p.data) }
    LaunchedEffect(text) { delay(700); if (text != p.data) desk.floor.edit(p.id) { it.copy(data = text.take(1_500)) } }
    Slab(paper) { Box(Modifier.fillMaxSize()) { if (text.isEmpty()) Txt(t("Escreva um lembrete"), Type.text, ink.copy(alpha = 0.5f)); BasicTextField(text, { text = it }, Modifier.fillMaxSize(), textStyle = Type.text.copy(color = ink, fontWeight = FontWeight(500)), cursorBrush = SolidColor(ink)) } }
}

@Composable
private fun ColumnScope.WeatherNow(hub: Hub, p: Piece) {
    val c = Fg.c; val w by hub.weather.now.collectAsState(); val v = w
    if (v == null) { Box(Modifier.fillMaxSize(), Alignment.Center) { Txt(if (Fg.conf.city.isEmpty()) t("Escolha a sua cidade nos ajustes do launcher") else t("Buscando o clima"), Type.small, c.muted, align = TextAlign.Center) }; return }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Icon(WeatherRepo.glyph(v.code, v.day), if (p.h == 1) 26.dp else 34.dp, c.accent, true)
        Txt("${v.temp}°", if (p.h == 1) Type.title else Type.hero, lines = 1)
        Column(Modifier.weight(1f)) { Txt(t(WeatherRepo.words(v.code)), Type.small, lines = 1); Txt("${v.max}° / ${v.min}°", Type.small, c.muted, lines = 1) }
    }
    if (p.h > 1) { Spacer(Modifier.weight(1f)); Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { v.hours.drop(1).take(if (p.w > 2) 6 else 4).forEach { h -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) { Txt("${h.hour}h", Type.small, c.muted, lines = 1); Icon(WeatherRepo.glyph(h.code, h.hour in 6..17), 17.dp, c.accent); Txt("${h.temp}°", Type.small, lines = 1) } } } }
}

@Composable
private fun Frame(hub: Hub, p: Piece) {
    val pic by produceState<ImageBitmap?>(null, p.data) { value = if (p.data.isEmpty()) null else withContext(Dispatchers.IO) { photo(File(p.data), 640) } }
    val v = pic
    if (v == null) Slab { Column(Modifier.fillMaxSize(), Arrangement.spacedBy(6.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) { Icon(Ic.image, 28.dp, Fg.c.accent); Txt(t("Clique para escolher uma foto"), Type.small, Fg.c.muted, align = TextAlign.Center) } }
    else Box(Modifier.fillMaxSize().clip(RoundedCornerShape(16.dp)).background(Color(0xFFF4EDE4)).padding(6.dp)) { Image(v, null, Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp)), contentScale = ContentScale.Crop) }
    @Suppress("UNUSED_EXPRESSION") hub
}

@Composable
private fun Search(desk: Desk) = Box(Modifier.fillMaxSize(), Alignment.Center) {
    var text by remember { mutableStateOf("") }
    CompositionLocalProvider(LocalShade provides null) { Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Fg.c.surface.copy(alpha = 0.94f)).padding(5.dp)) { Input(text, { text = it }, Modifier.fillMaxWidth().height(38.dp), t("Endereço ou assunto"), Ic.search, style = Type.label, url = true) { if (text.isNotBlank()) { desk.open("browser", text); text = "" } } } }
}

@Composable
private fun ColumnScope.Space(hub: Hub, desk: Desk) {
    val c = Fg.c; val turn = desk.drives.turn
    val inner by produceState(0L to 1L, turn) { value = withContext(Dispatchers.IO) { runCatching { android.os.StatFs(android.os.Environment.getDataDirectory().path).let { it.availableBytes to it.totalBytes } }.getOrDefault(0L to 1L) } }
    @Composable fun line(g: Glyph, name: String, free: Long, total: Long, onClick: () -> Unit) { val over = rememberOver(); Column(Modifier.fillMaxWidth().wash(over, 9.dp).mouse(over, name, onClick = onClick).padding(horizontal = 4.dp, vertical = 4.dp), Arrangement.spacedBy(4.dp)) { Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) { Icon(g, 15.dp, c.accent); Txt(name, Type.small, modifier = Modifier.weight(1f), lines = 1); Txt(t("{0} livres", heft(free)), Type.small, c.muted, lines = 1) }; Meter(1f - free / total.coerceAtLeast(1).toFloat(), Modifier.fillMaxWidth().height(4.dp)) } }
    line(Ic.tv, t("Memória da TV"), inner.first, inner.second) { desk.open("files") }
    desk.drives.list.forEach { v -> line(Ic.usb, v.name, v.free, v.total) { desk.open("files", v.root.path) } }
    if (desk.drives.list.isEmpty()) Txt(desk.drives.strange ?: t("Nenhum pendrive ligado"), Type.small, c.muted, Modifier.padding(4.dp))
    @Suppress("UNUSED_EXPRESSION") hub
}

@Composable
private fun ColumnScope.Playing(hub: Hub) {
    val c = Fg.c; val n by Notices.playing.collectAsState()
    Row(Modifier.fillMaxSize(), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) {
        Icon(Ic.music, 24.dp, c.accent, true)
        Column(Modifier.weight(1f)) { Txt(n?.title ?: t("Nada tocando"), Type.small, lines = 1); if (!n?.artist.isNullOrBlank()) Txt(n!!.artist, Type.small, c.muted, lines = 1) }
        Tap(Ic.prev, t("Faixa anterior"), 26.dp) { Actions.run(hub, "prev") }; Tap(Ic.play, t("Tocar ou pausar"), 30.dp) { Actions.run(hub, "play") }; Tap(Ic.next, t("Próxima faixa"), 26.dp) { Actions.run(hub, "next") }
    }
}

