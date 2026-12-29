package com.fglauncher.app.ui.tools

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fglauncher.app.core.I18n
import com.fglauncher.app.core.t
import com.fglauncher.app.market.Asset
import com.fglauncher.app.market.Bar
import com.fglauncher.app.market.Bonds
import com.fglauncher.app.market.Kind
import com.fglauncher.app.market.Quote
import com.fglauncher.app.market.Rate
import com.fglauncher.app.market.Rates
import com.fglauncher.app.market.Show
import com.fglauncher.app.market.Span
import com.fglauncher.app.market.Sums
import com.fglauncher.app.market.Track
import com.fglauncher.app.market.dayOf
import com.fglauncher.app.theme.Colors
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Icon
import com.fglauncher.app.ui.kit.Mola
import com.fglauncher.app.ui.kit.Txt
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** As cores de subir e cair. Na China, em Taiwan, no Japão e na Coreia é ao contrário: lá, o vermelho é a alta. */
internal object Hue {
    private val swapped get() = I18n.current.tag.substringBefore('-') in setOf("zh", "ja", "ko")
    private fun green(c: Colors) = if (c.dark) Color(0xFF4FC46A) else Color(0xFF00701A)
    private fun red(c: Colors) = if (c.dark) Color(0xFFFF7B76) else Color(0xFFBE2A2C)
    /** A cor de uma letra. Parado, o tom de apoio: zero não é nem uma coisa nem outra. */
    fun ink(c: Colors, v: Double): Color = if (abs(v) < 0.005) c.muted else if ((v > 0) != swapped) green(c) else red(c)
    /** A cor de uma barra ou de um pedaço do mapa, com letra por cima. */
    fun fill(up: Boolean): Color = if (up != swapped) Color(0xFF1B873C) else Color(0xFFC94042)
    fun line(c: Colors, up: Boolean): Color = if (up != swapped) (if (c.dark) Color(0xFF3FBF5E) else Color(0xFF12842F)) else if (c.dark) Color(0xFFF0696A) else Color(0xFFD03B3D)
    /** As linhas de ativos diferentes no mesmo gráfico, sempre nesta ordem: foram escolhidas para se distinguirem também por quem é daltônico. */
    fun series(c: Colors): List<Color> = if (c.dark) listOf(Color(0xFF338CED), Color(0xFFE76624), Color(0xFF00A888), Color(0xFFD28E05), Color(0xFFE24D8B)) else listOf(Color(0xFF257DE0), Color(0xFFF47230), Color(0xFF00B894), Color(0xFFF2A600), Color(0xFFEE7FAC))
}

// ---- O símbolo de um ativo ----

private val TONES = mapOf("BTC" to 0xFFF08A24, "ETH" to 0xFF6B7FD7, "XRP" to 0xFF4A5A6A, "SOL" to 0xFF8A5CF0, "BNB" to 0xFFD9A514, "DOGE" to 0xFFB99A3A, "ADA" to 0xFF2A62C9, "TRX" to 0xFFD23B3B, "LINK" to 0xFF2F5FD8, "XLM" to 0xFF3D4650, "LTC" to 0xFF5F7DA8, "BCH" to 0xFF3FA66B,
    "AVAX" to 0xFFD8484A, "HBAR" to 0xFF4B4F58, "SUI" to 0xFF4C9BE8, "DOT" to 0xFFD23A86, "UNI" to 0xFFE0468F, "NEAR" to 0xFF2E9E7C, "SHIB" to 0xFFE0672A, "PEPE" to 0xFF4C9A45, "AAVE" to 0xFF8B72C8, "XMR" to 0xFFE0762A, "ZEC" to 0xFFC99B2B, "USDT" to 0xFF2E9A7F, "USDC" to 0xFF2F78C8)
internal fun tone(a: Asset): Color = when (a.kind) {
    Kind.COIN -> Color(TONES[a.symbol] ?: listOf(0xFF3E7CB8, 0xFF8A5FB8, 0xFF2F8F83, 0xFFB5663A, 0xFF5C7A3E, 0xFFB04C74, 0xFF5B6BB0)[abs(a.symbol.hashCode()) % 7])
    Kind.MONEY -> Color(0xFF2F7D64)
    Kind.METAL -> Color(when (a.code) { "XAU" -> 0xFFC8962B; "XAG" -> 0xFF8C97A3; "XPT" -> 0xFF6F8594; else -> 0xFF94838C })
    Kind.RATE -> if (Rates.of(a.code)?.form == Rate.Form.YEAR) Color(0xFF4A67B0) else Color(0xFFB0603A)
    Kind.BOND -> Color(when (Bonds.sort(a.code)?.family) { Bonds.Family.SELIC -> 0xFF3F7F9E; Bonds.Family.FIXED -> 0xFF7A5BB0; Bonds.Family.RETIRE -> 0xFFB0703A; Bonds.Family.STUDY -> 0xFF4B8C4E; else -> 0xFF9C5570 })
    Kind.FUND -> Color(0xFF55708C)
}
private fun letters(a: Asset): String = when (a.kind) {
    Kind.MONEY -> Show.symbol(a.code).let { s -> s.filter { !it.isLetter() && it != '.' && !it.isWhitespace() && it != '\u200F' && it != '\u200E' }.ifEmpty { if (a.code == "CHF") "Fr" else a.code } }
    Kind.RATE -> "%"
    Kind.BOND -> Bonds.sort(a.code)?.let { if (it.family == Bonds.Family.SELIC) "S" else if (it.family == Bonds.Family.FIXED) "P" else if (it.family == Bonds.Family.RETIRE) "R+" else if (it.family == Bonds.Family.STUDY) "E+" else "+" } ?: "T"
    else -> a.symbol.take(5)
}

/**
 * O símbolo de um ativo: uma moeda desenhada aqui, com a cor e a sigla dele. Os logotipos de verdade têm dono. Quem ouve a tela já tem o
 * nome ao lado.
 */
@Composable
internal fun AssetMark(a: Asset, size: Dp, modifier: Modifier = Modifier) {
    val base = remember(a.key) { tone(a) }; val text = remember(a.key, I18n.current) { letters(a) }
    val pen = rememberTextMeasurer(1); val k = when (text.length) { 1 -> 0.50f; 2 -> 0.40f; 3 -> 0.31f; 4 -> 0.255f; else -> 0.21f }
    val style = Type.label.copy(fontSize = (size.value * k).sp, lineHeight = (size.value * k * 1.1f).sp, letterSpacing = 0.sp, color = Color.White, fontWeight = androidx.compose.ui.text.font.FontWeight(700))
    val laid = remember(text, style) { pen.measure(text, style, softWrap = false) }
    Canvas(modifier.size(size)) {
        val r = this.size.minDimension / 2
        drawCircle(Brush.linearGradient(listOf(lerp(base, Color.White, 0.16f), lerp(base, Color.Black, 0.18f))), r)
        drawCircle(Color.White.copy(alpha = 0.22f), r * 0.93f, style = Stroke(r * 0.05f))
        drawText(laid, topLeft = Offset((this.size.width - laid.size.width) / 2f, (this.size.height - laid.size.height) / 2f))
    }
}

// ---- Números ----

/** A variação, com a seta e o sinal: a cor é só um reforço. */
@Composable
internal fun Move(a: Asset, q: Quote, style: TextStyle = Type.label, heat: Mola? = null, hot: Color = Color.Unspecified) {
    val c = Fg.c; val m = q.move ?: return; val text = Show.change(a, q) ?: return
    val ink = if (a.kind == Kind.RATE) c.muted else Hue.ink(c, m)
    Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
        if (abs(m) >= 0.005) Icon(if (m > 0) Ic.up else Ic.down, (style.fontSize.value * 0.86f).dp, ink, true, heat = heat, hot = if (heat != null) hot else ink)
        Txt(text, style, ink, lines = 1, heat = heat, hot = if (heat != null) hot else ink)
    }
}

/** A linha pequena das listas. A cor diz se o fim está acima ou abaixo do começo. */
@Composable
internal fun Spark(values: List<Double>, modifier: Modifier, neutral: Boolean = false, heat: Mola? = null, wash: Boolean = false, ink: Color = Color.Unspecified) {
    val c = Fg.c; if (values.size < 2) { Spacer(modifier); return }
    val hue = if (ink != Color.Unspecified) ink else if (neutral) c.accent else Hue.line(c, values.last() >= values.first()); val hot = c.onAccent
    Spacer(modifier.drawWithCache {
        if (size.width < 24.dp.toPx() || size.height < 6.dp.toPx()) return@drawWithCache onDrawBehind { } // Num canto tão pequeno, seria só um risco.
        val low = values.min(); val high = values.max(); val span = (high - low).takeIf { it > 0 } ?: 1.0; val pad = 2.dp.toPx(); val w = size.width - pad * 2; val h = size.height - pad * 2
        // Mais pontos do que a largura mostra só pesam: um a cada dois pontos da tela basta.
        val step = ((values.size / (w / 1.5.dp.toPx())).roundToInt()).coerceAtLeast(1); val path = Path(); var i = 0; var first = true
        while (true) { val at = minOf(i, values.size - 1); val x = pad + w * at / (values.size - 1); val y = pad + (h * (1 - (values[at] - low) / span)).toFloat() + if (high == low) -h / 2 else 0f; if (first) path.moveTo(x, y) else path.lineTo(x, y); first = false; if (at == values.size - 1) break; i += step }
        val area = if (!wash) null else Path().apply { addPath(path); lineTo(size.width - pad, size.height); lineTo(pad, size.height); close() }
        val stroke = Stroke(1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        onDrawBehind { val k = heat?.value?.coerceIn(0f, 1f) ?: 0f; if (area != null) drawPath(area, Brush.verticalGradient(listOf(hue.copy(alpha = 0.22f * (1 - k)), hue.copy(alpha = 0f)))); drawPath(path, lerp(hue, hot, k), style = stroke) }
    })
}

// ---- O gráfico ----

/** Onde a pessoa está no gráfico: o ponto que ela lê e, quando mede, o ponto de onde partiu. */
internal class Pin(val at: Int = -1, val from: Int = -1)

/** O que se pode ligar por cima do preço. */
internal data class Layers(val candles: Boolean = false, val averages: Boolean = false, val strength: Boolean = false, val volume: Boolean = true)

/** Uma linha parada no gráfico, com nome: o preço de um aviso, ou o que se pagou. */
internal class Mark(val value: Double, val name: String)

/**
 * O gráfico de um ativo. Tudo o que não muda com o cursor é medido uma vez e guardado: andar com as setas só redesenha a folha, sem
 * refazer nada, e continua leve numa TV lenta.
 */
@Composable
internal fun PriceChart(a: Asset?, track: Track, span: Span, modifier: Modifier, layers: Layers = Layers(), pin: State<Pin>? = null, marks: List<Mark> = emptyList(), quiet: Boolean = false) {
    val c = Fg.c; val pen = rememberTextMeasurer(48); val small = Type.small.copy(color = c.muted, fontFeatureSettings = "tnum"); val h24 = Fg.conf.clock24; val lang = I18n.current
    val up = track.last >= track.first; val neutral = a?.kind == Kind.RATE; val hue = if (neutral) c.accent else Hue.line(c, up)
    // O traço se desenha da esquerda para a direita uma vez, quando o período muda.
    val show = remember(track) { Mola(0f, 60f) }; LaunchedEffect(track) { show.to(1f) }
    val chart = remember(track) { track.bars }
    Spacer(modifier.drawWithCache {
        val axis = if (quiet) 0f else 62.dp.toPx(); val foot = if (quiet) 0f else 20.dp.toPx(); val rsi = if (layers.strength && !quiet) 58.dp.toPx() else 0f; val gap = if (rsi > 0) 12.dp.toPx() else 0f
        val w = size.width - axis; val h = size.height - foot - rsi - gap; val top = 8.dp.toPx(); val body = h - top - 6.dp.toPx()
        val bars = if (layers.candles) Sums.thin(chart, (w / 6.5.dp.toPx()).toInt().coerceAtLeast(8)) else Sums.thin(chart, (w / 2.dp.toPx()).toInt().coerceAtLeast(8)); val n = bars.size
        val closes = chart.map { it.close }
        val means = if (!layers.averages) emptyList() else listOf(20, 50, 200).filter { it < closes.size }.map { it to Sums.average(closes, it) }
        var low = bars.minOf { if (layers.candles) it.low else it.close }; var high = bars.maxOf { if (layers.candles) it.high else it.close }
        marks.forEach { m -> if (m.value > low - (high - low) && m.value < high + (high - low)) { low = minOf(low, m.value); high = maxOf(high, m.value) } }
        if (high == low) { val d = abs(high) * 0.01 + 1e-9; low -= d; high += d }
        val room = (high - low) * 0.05; low -= room; high += room
        // Os volumes ocupam o quarto de baixo, por trás do preço, sem régua própria: ali só importa quais dias foram maiores.
        val hasVolume = layers.volume && layers.candles && !quiet && bars.any { it.volume > 0 }; val peak = if (hasVolume) bars.maxOf { it.volume } else 1.0
        fun x(i: Int, of: Int) = if (layers.candles) w * (i + 0.5f) / of else if (of < 2) 0f else (w - 3.dp.toPx()) * i / (of - 1) + 1.5.dp.toPx()
        fun y(v: Double) = top + (body * (1 - (v - low) / (high - low))).toFloat()

        val ticks = if (quiet) emptyList() else Sums.ruler(low, high, if (h > 190.dp.toPx()) 5 else 3); val step = if (ticks.size > 1) ticks[1] - ticks[0] else 0.0
        val rows = ticks.map { v -> y(v) to pen.measure(Show.scale(a, v, track.unit, step), small) }.filter { it.first > 6.dp.toPx() && it.first < h - 4.dp.toPx() }
        val dates = if (quiet) emptyList() else calendar(chart, span, h24).map { (i, s) -> x(i, chart.size) to pen.measure(s, small) }.let { l -> val out = ArrayList<Pair<Float, TextLayoutResult>>(); var end = -1e9f; for ((px, r) in l) { val from = (px - r.size.width / 2f).coerceIn(0f, w - r.size.width); if (from > end + 14.dp.toPx()) { out += from to r; end = from + r.size.width } }; out }

        val line = Path(); bars.forEachIndexed { i, b -> if (i == 0) line.moveTo(x(0, n), y(b.close)) else line.lineTo(x(i, n), y(b.close)) }
        val area = Path().apply { addPath(line); lineTo(x(n - 1, n), h); lineTo(x(0, n), h); close() }
        val stroke = Stroke((if (quiet) 2.dp else 2.2.dp).toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val shades = Hue.series(c); val curves = means.mapIndexed { k, (days, l) -> val p = Path(); var on = false; val jump = (l.size / (w / 3.dp.toPx())).roundToInt().coerceAtLeast(1); l.forEachIndexed { i, v -> if (v != null && (i % jump == 0 || i == l.size - 1)) { val px = x(i, l.size); val py = y(v); if (on) p.lineTo(px, py) else p.moveTo(px, py); on = true } }; Triple(p, shades[k], pen.measure(t("Média de {0} dias", days), small.copy(color = c.text))) }
        val force = if (rsi > 0) Sums.strength(closes) else emptyList()
        val rsiTop = h + foot + gap; val rsiPath = Path().apply { var on = false; val jump = (force.size / (w / 2.5.dp.toPx())).roundToInt().coerceAtLeast(1); force.forEachIndexed { i, v -> if (v != null && (i % jump == 0 || i == force.size - 1)) { val py = rsiTop + (rsi * (1 - v / 100)).toFloat(); if (on) lineTo(x(i, force.size), py) else moveTo(x(i, force.size), py); on = true } } }
        val rsiWords = if (rsi > 0) listOf(70, 30).map { it to pen.measure("$it", small) } else emptyList(); val rsiName = if (rsi > 0) pen.measure(t("Força, de 0 a 100") + (force.lastOrNull()?.let { ": " + Show.number(it, 0) } ?: ""), small) else null
        val labels = marks.mapNotNull { m -> val py = y(m.value); if (py < top || py > h) null else Triple(py, pen.measure(m.name, small.copy(color = c.text)), m) }
        val hair = 1.dp.toPx(); val wide = if (layers.candles) (w / n * 0.68f).coerceIn(1.5.dp.toPx(), 14.dp.toPx()) else 0f; val dash = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())); val grid = c.text.copy(alpha = 0.10f)

        onDrawBehind {
            rows.forEach { (py, r) -> drawLine(grid, Offset(0f, py), Offset(w, py), hair); drawText(r, topLeft = Offset(w + 8.dp.toPx(), py - r.size.height / 2f)) }
            dates.forEach { (px, r) -> drawText(r, topLeft = Offset(px, h + 4.dp.toPx())) }
            clipRect(right = w * show.value.coerceIn(0f, 1f) + 1f) {
                if (hasVolume) bars.forEachIndexed { i, b -> val vh = (body * 0.24f * (b.volume / peak)).toFloat(); drawRect(c.text.copy(alpha = 0.13f), Offset(x(i, n) - wide / 2, h - vh), Size(wide, vh)) }
                if (layers.candles) bars.forEachIndexed { i, b ->
                    val px = x(i, n); val rise = b.close >= b.open; val k = Hue.line(c, rise); val y1 = y(maxOf(b.open, b.close)); val y2 = y(minOf(b.open, b.close))
                    drawLine(k, Offset(px, y(b.high)), Offset(px, y(b.low)), hair * 1.2f); drawRoundRect(k, Offset(px - wide / 2, y1), Size(wide, (y2 - y1).coerceAtLeast(hair * 1.4f)), CornerRadius(minOf(wide / 4, 2.dp.toPx())))
                } else { drawPath(area, Brush.verticalGradient(listOf(hue.copy(alpha = if (c.dark) 0.26f else 0.18f), hue.copy(alpha = 0f)), top, h)); drawPath(line, hue, style = stroke) }
                curves.forEach { (p, k, _) -> drawPath(p, k, style = Stroke(1.7.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)) }
                if (rsi > 0) { drawRect(c.text.copy(alpha = 0.05f), Offset(0f, rsiTop + rsi * 0.3f), Size(w, rsi * 0.4f)); drawPath(rsiPath, c.accent, style = Stroke(1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)) }
            }
            // O nome de cada média vem ao lado da cor dela, no alto: a letra fica na cor da letra.
            var px = 6.dp.toPx(); curves.forEach { (_, k, r) -> drawRoundRect(k, Offset(px, 9.dp.toPx()), Size(14.dp.toPx(), 3.dp.toPx()), CornerRadius(2.dp.toPx())); drawText(r, topLeft = Offset(px + 19.dp.toPx(), 10.5.dp.toPx() - r.size.height / 2f)); px += 19.dp.toPx() + r.size.width + 16.dp.toPx() }
            rsiWords.forEach { (v, r) -> val py = rsiTop + rsi * (1 - v / 100f); drawLine(grid, Offset(0f, py), Offset(w, py), hair); drawText(r, topLeft = Offset(w + 8.dp.toPx(), py - r.size.height / 2f)) }
            rsiName?.let { drawText(it, topLeft = Offset(4.dp.toPx(), rsiTop - it.size.height * 0.55f)) }
            labels.forEach { (py, r, _) -> drawLine(c.muted, Offset(0f, py), Offset(w, py), 1.5.dp.toPx(), pathEffect = dash); plate(r, Offset(8.dp.toPx(), py - r.size.height - 3.dp.toPx()), c) }
            if (!layers.candles && show.value > 0.98f && (pin == null || pin.value.at < 0)) { val at = Offset(x(n - 1, n), y(bars[n - 1].close)); drawCircle(c.surface, 6.dp.toPx(), at); drawCircle(hue, 4.dp.toPx(), at) }
            val p = pin?.value; if (p != null && p.at in chart.indices) {
                val i = p.at; val mx = x(i, chart.size); val my = y(chart[i].close)
                if (p.from in chart.indices && p.from != i) { val fx = x(p.from, chart.size); val rise = chart[maxOf(p.from, i)].close >= chart[minOf(p.from, i)].close; drawRect(Hue.line(c, rise).copy(alpha = 0.16f), Offset(minOf(fx, mx), top), Size(abs(mx - fx), h - top)); drawLine(c.text.copy(alpha = 0.55f), Offset(fx, top), Offset(fx, h), hair); val o = Offset(fx, y(chart[p.from].close)); drawCircle(c.surface, 6.dp.toPx(), o); drawCircle(c.text, 4.dp.toPx(), o) }
                drawLine(c.text.copy(alpha = 0.75f), Offset(mx, top), Offset(mx, h + if (rsi > 0) foot + gap + rsi else 0f), hair * 1.4f); drawCircle(c.surface, 7.dp.toPx(), Offset(mx, my)); drawCircle(c.accent, 5.dp.toPx(), Offset(mx, my))
            }
        }
    })
}

/** Uma palavra sobre o gráfico, com um fundo que a separa das linhas. */
private fun DrawScope.plate(r: TextLayoutResult, at: Offset, c: Colors) { val p = 4.dp.toPx(); drawRoundRect(c.surface.copy(alpha = 0.82f), Offset(at.x - p, at.y - p / 3), Size(r.size.width + p * 2, r.size.height + p / 1.5f), CornerRadius(6.dp.toPx())); drawText(r, topLeft = at) }

/** As datas da régua de baixo: onde o dia, o mês ou o ano vira. */
private fun calendar(bars: List<Bar>, span: Span, h24: Boolean): List<Pair<Int, String>> {
    if (bars.size < 2) return emptyList(); val zone = java.time.ZoneId.systemDefault()
    fun local(at: Long) = java.time.Instant.ofEpochSecond(at).atZone(zone)
    val all = when (span) {
        Span.DAY -> bars.indices.filter { i -> i > 0 && local(bars[i].at).let { it.minute < 30 && it.hour % 4 == 0 } }.map { it to Show.hour(bars[it].at, h24) }
        Span.WEEK -> bars.indices.filter { i -> i > 0 && local(bars[i].at).dayOfYear != local(bars[i - 1].at).dayOfYear }.map { it to Show.write(local(bars[it].at).toLocalDate(), "EEEd") }
        Span.MONTH -> bars.indices.filter { i -> i % (bars.size / 5).coerceAtLeast(1) == 0 }.map { it to Show.write(dayOf(bars[it].at), "dMMM") }
        Span.QUARTER, Span.HALF, Span.YEAR -> bars.indices.filter { i -> i > 0 && dayOf(bars[i].at).month != dayOf(bars[i - 1].at).month }.map { it to dayOf(bars[it].at).let { d -> if (d.monthValue == 1) "${d.year}" else Show.write(d, "MMM") } }
        else -> bars.indices.filter { i -> i > 0 && dayOf(bars[i].at).year != dayOf(bars[i - 1].at).year }.map { it to "${dayOf(bars[it].at).year}" }
    }
    val most = 8; return if (all.size <= most) all else all.filterIndexed { i, _ -> (all.size - 1 - i) % ((all.size + most - 1) / most) == 0 }
}

/** Vários ativos no mesmo gráfico: quanto cada um mudou, em por cento, desde o começo do período. */
@Composable
internal fun RaceChart(lines: List<Pair<String, List<Bar>>>, span: Span, modifier: Modifier, pin: State<Int>? = null, order: Map<String, Int> = emptyMap()) {
    val c = Fg.c; val pen = rememberTextMeasurer(48); val small = Type.small.copy(color = c.muted, fontFeatureSettings = "tnum"); val h24 = Fg.conf.clock24; val lang = I18n.current; val hues = Hue.series(c)
    // A cor é do ativo, e não da posição: quando um não responde, os outros não trocam de cor.
    val shades = lines.mapIndexed { i, (id, _) -> hues[(order[id] ?: i) % hues.size] }
    val show = remember(lines) { Mola(0f, 60f) }; LaunchedEffect(lines) { show.to(1f) }
    Spacer(modifier.drawWithCache {
        val axis = 58.dp.toPx(); val foot = 20.dp.toPx(); val w = size.width - axis; val h = size.height - foot; val top = 8.dp.toPx(); val body = h - top - 6.dp.toPx()
        val from = lines.minOf { it.second.first().at }; val to = lines.maxOf { it.second.last().at }.coerceAtLeast(from + 1)
        val sets = lines.map { (_, b) -> val base = b.first().close; Sums.thin(b, (w / 2.dp.toPx()).toInt()).map { it.at to (it.close / base - 1) * 100 } }
        var low = minOf(0.0, sets.minOf { s -> s.minOf { it.second } }); var high = maxOf(0.0, sets.maxOf { s -> s.maxOf { it.second } }); val room = ((high - low) * 0.06).coerceAtLeast(0.05); low -= room; high += room
        fun x(at: Long): Float = w * (at - from).toFloat() / (to - from)
        fun y(v: Double): Float = top + (body * (1 - (v - low) / (high - low))).toFloat()
        val rows = Sums.ruler(low, high, 5).let { l -> val step = if (l.size > 1) l[1] - l[0] else 1.0; l.map { v -> Triple(y(v), pen.measure(Show.move(v, if (step < 0.1) 2 else if (step < 1) 1 else 0), small), abs(v) < 1e-9) } }
        val longest = lines.maxBy { it.second.size }.second
        val dates = calendar(longest, span, h24).map { (i, s) -> x(longest[i].at) to pen.measure(s, small) }.let { l -> val out = ArrayList<Pair<Float, TextLayoutResult>>(); var end = -1e9f; for ((px, r) in l) { val a = (px - r.size.width / 2f).coerceIn(0f, w - r.size.width); if (a > end + 14.dp.toPx()) { out += a to r; end = a + r.size.width } }; out }
        val paths = sets.map { s -> Path().apply { s.forEachIndexed { i, (at, v) -> if (i == 0) moveTo(x(at), y(v)) else lineTo(x(at), y(v)) } } }; val stroke = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        onDrawBehind {
            rows.forEach { (py, r, zero) -> drawLine(c.text.copy(alpha = if (zero) 0.34f else 0.10f), Offset(0f, py), Offset(w, py), 1.dp.toPx()); drawText(r, topLeft = Offset(w + 8.dp.toPx(), py - r.size.height / 2f)) }
            dates.forEach { (px, r) -> drawText(r, topLeft = Offset(px, h + 4.dp.toPx())) }
            clipRect(right = w * show.value.coerceIn(0f, 1f) + 1f) { paths.forEachIndexed { i, p -> drawPath(p, shades[i % shades.size], style = stroke) } }
            val i = pin?.value ?: -1; if (i in longest.indices) { val at = longest[i].at; drawLine(c.text.copy(alpha = 0.75f), Offset(x(at), top), Offset(x(at), h), 1.4.dp.toPx()); lines.forEachIndexed { k, (_, b) -> val v = Sums.value(b, at) ?: return@forEachIndexed; val o = Offset(x(at), y((v / b.first().close - 1) * 100)); drawCircle(c.surface, 6.dp.toPx(), o); drawCircle(shades[k % shades.size], 4.dp.toPx(), o) } }
            else if (show.value > 0.98f) sets.forEachIndexed { k, s -> val o = Offset(x(s.last().first), y(s.last().second)); drawCircle(c.surface, 6.dp.toPx(), o); drawCircle(shades[k % shades.size], 4.dp.toPx(), o) }
        }
    })
}

/** Onde o preço está entre a mínima e a máxima. */
@Composable
internal fun RangeBar(low: Double, high: Double, now: Double, modifier: Modifier, heat: Mola? = null) {
    val c = Fg.c
    Canvas(modifier) {
        val k = heat?.value?.coerceIn(0f, 1f) ?: 0f; val r = size.height / 2; val h = 5.dp.toPx(); val part = if (high > low) ((now - low) / (high - low)).toFloat().coerceIn(0f, 1f) else 0.5f; val x = r + (size.width - 2 * r) * part
        drawRoundRect(lerp(c.line, c.onAccent.copy(alpha = 0.30f), k), Offset(0f, r - h / 2), Size(size.width, h), CornerRadius(h)); drawRoundRect(lerp(c.accent.copy(alpha = 0.55f), c.onAccent.copy(alpha = 0.7f), k), Offset(0f, r - h / 2), Size(x, h), CornerRadius(h))
        drawCircle(lerp(c.surface, c.accent, k), r, Offset(x, r)); drawCircle(lerp(c.accent, c.onAccent, k), r * 0.68f, Offset(x, r))
    }
}

/** O índice de medo e ganância, num mostrador: do medo, à esquerda, à ganância, à direita. */
@Composable
internal fun MoodDial(value: Int, modifier: Modifier) {
    val c = Fg.c; val needle = remember { Mola(0f, 40f, 0.8f) }; LaunchedEffect(value) { needle.to(value / 100f) }
    val hues = listOf(Color(0xFFD2494B), Color(0xFFE08A3C), Color(0xFFD9B23C), Color(0xFF8DB04A), Color(0xFF1F9A45))
    Canvas(modifier) {
        val thick = size.height * 0.15f; val r = minOf(size.width / 2, size.height * 0.92f) - thick / 2; val o = Offset(size.width / 2, size.height * 0.94f); val box = Size(r * 2, r * 2); val at = Offset(o.x - r, o.y - r)
        hues.forEachIndexed { i, h -> drawArc(h, 180f + i * 36f + 1.2f, 33.6f, false, at, box, style = Stroke(thick)) }
        val g = Math.PI * (1 + needle.value.coerceIn(0f, 1f)); val tip = Offset(o.x + (cos(g) * (r - thick)).toFloat(), o.y + (sin(g) * (r - thick)).toFloat()); drawLine(c.text, o, tip, 3.dp.toPx(), StrokeCap.Round); drawCircle(c.text, 6.dp.toPx(), o); drawCircle(c.surface, 2.5.dp.toPx(), o)
    }
}

/** Preto ou branco, o que se lê melhor sobre [back]. */
internal fun inkOn(back: Color): Color = if (back.luminance() > 0.36f) Color(0xFF101216) else Color.White
