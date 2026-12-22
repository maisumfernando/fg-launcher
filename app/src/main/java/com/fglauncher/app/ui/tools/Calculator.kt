package com.fglauncher.app.ui.tools

import android.view.KeyEvent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.fglauncher.app.Hub
import com.fglauncher.app.core.Http
import com.fglauncher.app.core.I18n
import com.fglauncher.app.core.Store
import com.fglauncher.app.core.get
import com.fglauncher.app.core.k
import com.fglauncher.app.core.str
import com.fglauncher.app.core.t
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.tools.Calc
import com.fglauncher.app.tools.Convert
import com.fglauncher.app.tools.Measure
import com.fglauncher.app.ui.kit.Bud
import com.fglauncher.app.ui.kit.Button
import com.fglauncher.app.ui.kit.Chip
import com.fglauncher.app.ui.kit.Glass
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Line
import com.fglauncher.app.ui.kit.LocalModals
import com.fglauncher.app.ui.kit.Txt
import com.fglauncher.app.ui.kit.keepFocus
import com.fglauncher.app.ui.kit.pick
import kotlinx.serialization.json.JsonObject
import java.io.File
import java.math.BigDecimal
import java.math.MathContext
import java.text.DateFormat
import java.text.DecimalFormatSymbols
import java.util.Currency

/** As contas feitas desde que a TV ligou, da mais nova para a mais antiga. */
private val tape = mutableStateListOf<Pair<String, BigDecimal>>()

@Composable
internal fun Calculator() {
    var text by rememberSaveable { mutableStateOf("") }
    // Depois do "=", um número começa outra conta e um sinal continua a partir do resultado.
    var closed by rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val five = rememberStart()
    val locale = I18n.locale
    val comma = DecimalFormatSymbols(locale).decimalSeparator.toString()
    val live = remember(text) { if (text.any { it in "+−×÷%²^√π(" }) Calc.value(text) else null }

    fun press(key: String) {
        error = null
        if (key == "=") {
            if (text.isEmpty()) return
            val r = runCatching { Calc.solve(text) }
            r.onSuccess { v -> if (live != null) { tape.add(0, text to v); while (tape.size > 30) tape.removeAt(tape.lastIndex) }; text = Calc.raw(v); closed = true }
                .onFailure { error = if ((it as? Calc.Bad)?.zero == true) t("Não dá para dividir por zero") else t("Essa conta está incompleta") }
            return
        }
        val start = closed && (key.all { it.isDigit() } || key in setOf(".", "√", "π", "( )"))
        closed = false
        text = Calc.press(if (start) "" else text, key)
    }

    ToolFrame(t("Calculadora")) {
        Row(Modifier.fillMaxSize().onPreviewKeyEvent { e ->
            // Teclado de verdade e os números do controle também valem.
            val n = e.nativeKeyEvent
            val key = when { n.keyCode == KeyEvent.KEYCODE_DEL -> "<"; else -> when (val c = n.unicodeChar.toChar()) { in '0'..'9' -> "$c"; '+' -> "+"; '-' -> "−"; '*', 'x' -> "×"; '/' -> "÷"; '%' -> "%"; ',', '.' -> "."; '=' -> "="; '(', ')' -> "( )"; '^' -> "^"; else -> null } } ?: return@onPreviewKeyEvent false
            if (n.action == KeyEvent.ACTION_DOWN) press(key)
            true
        }, Arrangement.spacedBy(26.dp)) {
            Glass(Modifier.weight(1f).fillMaxHeight(), corner = 28.dp) {
                Column(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 16.dp)) {
                    // Numa janela pequena, as contas anteriores não encolhem com o resto: senão ninguém as lê do sofá.
                    val d = LocalDensity.current; val shrink = LocalShrink.current
                    androidx.compose.runtime.CompositionLocalProvider(LocalDensity provides androidx.compose.ui.unit.Density(d.density, d.fontScale * (1f / shrink).coerceIn(1f, 1.9f))) { Box(Modifier.weight(1f).fillMaxWidth()) {
                        if (tape.isEmpty()) Txt(t("As contas que você fizer ficam aqui. OK em uma delas usa o resultado de novo."), Type.small, Fg.c.muted, Modifier.padding(12.dp))
                        else LazyColumn(Modifier.fillMaxSize().keepFocus(), state = rememberLazyListState(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            items(tape.toList()) { (sum, v) -> Line(Calc.show(v, locale), Calc.pretty(sum, locale)) { error = null; if (closed || text.isEmpty()) text = Calc.raw(v) else { val r = Calc.raw(v); text += if (r.startsWith("−")) "($r)" else r }; closed = false } }
                        }
                    } }
                    Txt(if (text.isEmpty()) "0" else Calc.pretty(text, locale), if (text.length > 22) Type.heading else Type.hero, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), lines = 3, align = TextAlign.End)
                    Box(Modifier.fillMaxWidth().height(34.dp).padding(horizontal = 12.dp), Alignment.CenterEnd) {
                        error?.let { Txt(it, Type.label, Fg.c.danger, lines = 1) } ?: live?.let { Txt("= " + Calc.show(it, locale), Type.title, Fg.c.accent, lines = 1) }
                    }
                }
            }
            androidx.compose.runtime.CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                // Numa janela, as teclas acompanham a altura dela.
                val embedded = LocalEmbedded.current
                androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxHeight()) { val tall = if (embedded) ((maxHeight - 36.dp) / 5).coerceIn(48.dp, 130.dp) else 76.dp; Column(Modifier.keepFocus(), Arrangement.spacedBy(9.dp)) {
                    listOf(listOf("C", "( )", "%", "÷", "√"), listOf("7", "8", "9", "×", "²"), listOf("4", "5", "6", "−", "^"), listOf("1", "2", "3", "+", "π"), listOf("±", "0", ".", "<", "=")).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                            row.forEach { x ->
                                val digit = x.first().isDigit() || x == "." || x == "±"
                                PadKey(when (x) { "." -> comma; "²" -> "x²"; "^" -> "xʸ"; else -> x }, glyph = if (x == "<") Ic.backspace else null, tone = if (digit) Fg.c.text else Fg.c.accent, strong = digit, width = 82.dp, height = tall, requester = if (x == "5") five else null, onLong = if (x == "<") ({ press("C") }) else null) { press(x) }
                            }
                        }
                    }
                } }
            }
        }
    }
}

// ---- Conversor ----

private fun m(id: String, name: String, factor: String, shift: String = "0") = Measure(id, name, BigDecimal(factor), BigDecimal(shift))
private val FIVE_NINTHS = BigDecimal(5).divide(BigDecimal(9), MathContext(24))

private val KINDS: List<Triple<String, String, List<Measure>>> = listOf(
    Triple("money", k("Moedas"), emptyList()),
    Triple("length", k("Comprimento"), listOf(m("cm", k("centímetros"), "0.01"), m("in", k("polegadas"), "0.0254"), m("mm", k("milímetros"), "0.001"), m("m", k("metros"), "1"), m("km", k("quilômetros"), "1000"), m("ft", k("pés"), "0.3048"), m("yd", k("jardas"), "0.9144"), m("mi", k("milhas"), "1609.344"))),
    Triple("weight", k("Peso"), listOf(m("kg", k("quilos"), "1"), m("lb", k("libras"), "0.45359237"), m("g", k("gramas"), "0.001"), m("mg", k("miligramas"), "0.000001"), m("t", k("toneladas"), "1000"), m("oz", k("onças"), "0.028349523125"), m("@", k("arrobas (15 kg)"), "15"))),
    Triple("heat", k("Temperatura"), listOf(m("°C", k("graus Celsius"), "1"), Measure("°F", k("graus Fahrenheit"), FIVE_NINTHS, FIVE_NINTHS.multiply(BigDecimal(-32))), m("K", k("kelvin"), "1", "-273.15"))),
    Triple("volume", k("Volume e cozinha"), listOf(m("ml", k("mililitros"), "0.001"), m("cup", k("xícaras (240 ml)"), "0.24"), m("tbsp", k("colheres de sopa (15 ml)"), "0.015"), m("tsp", k("colheres de chá (5 ml)"), "0.005"), m("L", k("litros"), "1"), m("gal", k("galões americanos"), "3.785411784"), m("fl oz", k("onças líquidas"), "0.0295735295625"), m("m³", k("metros cúbicos"), "1000"))),
    Triple("area", k("Área"), listOf(m("m²", k("metros quadrados"), "1"), m("ha", k("hectares"), "10000"), m("alq. GO", k("alqueires goianos"), "48400"), m("alq. SP", k("alqueires paulistas"), "24200"), m("km²", k("quilômetros quadrados"), "1000000"), m("ac", k("acres"), "4046.8564224"), m("ft²", k("pés quadrados"), "0.09290304"))),
    Triple("speed", k("Velocidade"), listOf(Measure("km/h", k("quilômetros por hora"), BigDecimal(1).divide(BigDecimal("3.6"), MathContext(24))), m("mph", k("milhas por hora"), "0.44704"), m("m/s", k("metros por segundo"), "1"), Measure("kn", k("nós"), BigDecimal(1852).divide(BigDecimal(3600), MathContext(24))))),
    Triple("data", k("Arquivos"), listOf(m("GB", "gigabytes", "1000000000"), m("MB", "megabytes", "1000000"), m("TB", "terabytes", "1000000000000"), m("KB", "kilobytes", "1000"), m("GiB", "gibibytes", "1073741824"), m("Mbit", "megabits", "125000"), m("B", "bytes", "1"))),
    Triple("time", k("Tempo"), listOf(m("min", k("minutos"), "60"), m("h", k("horas"), "3600"), m("s", k("segundos"), "1"), m("d", k("dias"), "86400"), m("sem", k("semanas"), "604800"))),
)

private class Rates(val date: String, val list: List<Measure>)

/** As cotações de referência do Banco Central Europeu, uma vez por dia. Sem internet, vale a última guardada. */
private suspend fun rates(hub: Hub): Rates? {
    val file = File(hub.app.cacheDir, "cambio.json")
    fun parse(s: String): Rates? = runCatching {
        val j = Store.json.parseToJsonElement(s)
        val all = (j["rates"] as JsonObject).mapNotNull { (code, v) -> v.str?.toBigDecimalOrNull()?.takeIf { it.signum() > 0 }?.let { code to BigDecimal.ONE.divide(it, MathContext(24)) } } + ("USD" to BigDecimal.ONE)
        val top = listOf("BRL", "USD", "EUR", "GBP", "JPY", "CAD", "CHF", "MXN", "CNY")
        Rates(j["date"].str.orEmpty(), all.sortedBy { (c, _) -> top.indexOf(c).let { if (it < 0) 99 else it } }.map { (c, f) -> Measure(c, runCatching { Currency.getInstance(c).getDisplayName(I18n.locale) }.getOrDefault(c), f) })
    }.getOrNull()
    val saved = file.takeIf { it.exists() }?.readText()
    if (saved != null && System.currentTimeMillis() - file.lastModified() < 8 * 3_600_000L) parse(saved)?.let { return it }
    val fresh = runCatching { Http.text("https://api.frankfurter.dev/v1/latest?base=USD") }.getOrNull()
    return fresh?.let { s -> parse(s)?.also { runCatching { file.writeText(s) } } } ?: saved?.let(::parse)
}

@Composable
internal fun Converter(hub: Hub) {
    val modals = LocalModals.current
    val locale = I18n.locale
    var kind by rememberSaveable { mutableStateOf("money") }
    var from by rememberSaveable(kind) { mutableStateOf("") }
    var to by rememberSaveable(kind) { mutableStateOf("") }
    var text by rememberSaveable { mutableStateOf("1") }
    var fresh by remember { mutableStateOf(true) }
    var again by remember { mutableStateOf(0) }
    val money by produceState<Pair<Boolean, Rates?>>(false to null, again) { value = true to rates(hub) }
    val list = if (kind == "money") money.second?.list.orEmpty() else KINDS.first { it.first == kind }.third
    // Na moeda, o ponto de partida é o dólar valendo na moeda da casa.
    val home = remember { runCatching { (if (I18n.locale.country.isNotEmpty()) Currency.getInstance(I18n.locale) else Currency.getInstance(java.util.Locale.getDefault())).currencyCode }.getOrDefault("BRL").let { if (it == "USD") "EUR" else it } }
    val a = list.firstOrNull { it.id == from } ?: if (kind == "money") list.firstOrNull { it.id == "USD" } else list.firstOrNull()
    val b = list.firstOrNull { it.id == to } ?: if (kind == "money") list.firstOrNull { it.id == home } ?: list.firstOrNull { it.id == "EUR" } else list.getOrNull(1)
    val comma = DecimalFormatSymbols(locale).decimalSeparator.toString()
    val first = rememberStart()
    fun press(x: String) {
        text = when (x) { "<" -> if (fresh) "" else text.dropLast(1); "." -> if (fresh) "0." else if ('.' in text) text else text.ifEmpty { "0" } + "."; "±" -> if (text.startsWith("−")) text.drop(1) else "−$text"; else -> if (fresh || text == "0") x else if (text.length < 15) text + x else text }
        fresh = false
    }
    fun choose(title: String, now: Measure?, done: (String) -> Unit) = modals.pick(title, list.map { it.id to (if (kind == "money") "${it.id}  ${it.name}" else t(it.name)) }, now?.id) { done(it) }

    ToolFrame(t("Conversor")) {
        Column(Modifier.fillMaxSize(), Arrangement.spacedBy(16.dp)) {
            Row(Modifier.fillMaxWidth().keepFocus(), Arrangement.spacedBy(7.dp)) { KINDS.forEach { (id, name, _) -> Chip(t(name), kind == id, requester = if (id == "money") first else null) { kind = id } } }
            Row(Modifier.fillMaxSize(), Arrangement.spacedBy(26.dp)) {
                Glass(Modifier.weight(1f).fillMaxHeight(), corner = 28.dp) {
                    if (a == null || b == null) Column(Modifier.fillMaxSize().padding(28.dp), Arrangement.spacedBy(14.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
                        if (!money.first) com.fglauncher.app.ui.kit.Busy() else { Txt(t("As cotações não chegaram. A TV está com internet?"), Type.label, align = TextAlign.Center); Button(t("Tentar de novo"), Ic.refresh, primary = true) { again++ } }
                    } else Column(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 14.dp).keepFocus(), Arrangement.spacedBy(2.dp)) {
                        val v = text.replace('−', '-').trimEnd('.').toBigDecimalOrNull() ?: BigDecimal.ZERO
                        val r = Convert.run(v, a, b)
                        Txt(if (text.isEmpty()) "0" else Calc.pretty(text, locale), Type.hero, modifier = Modifier.padding(horizontal = 16.dp), lines = 1)
                        Line(if (kind == "money") a.name else t(a.name), glyph = Ic.down, value = a.id) { choose(t("De"), a) { from = it } }
                        Box(Modifier.padding(start = 12.dp, bottom = 4.dp)) { Bud(Ic.swap, t("Inverter")) { val x = a.id; from = b.id; to = x } }
                        Txt(Calc.show(r, locale, if (kind == "money" && r.abs() >= BigDecimal("0.1")) 2 else 6), Type.hero, Fg.c.accent, Modifier.padding(horizontal = 16.dp), lines = 1)
                        Line(if (kind == "money") b.name else t(b.name), glyph = Ic.down, value = b.id) { choose(t("Para"), b) { to = it } }
                        if (kind == "money") Txt(t("Referência do Banco Central Europeu de {0}. O valor do banco ou do cartão costuma ser outro.", money.second?.date?.let { d -> runCatching { DateFormat.getDateInstance(DateFormat.MEDIUM, locale).format(java.sql.Date.valueOf(d)) }.getOrDefault(d) }.orEmpty()), Type.small, Fg.c.muted, Modifier.padding(horizontal = 16.dp, vertical = 8.dp), lines = 2)
                    }
                }
                androidx.compose.runtime.CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Column(Modifier.keepFocus(), Arrangement.spacedBy(9.dp)) {
                        listOf("789", "456", "123", ".0<").forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) { row.forEach { x -> PadKey(if (x == '.') comma else "$x", width = 88.dp, glyph = if (x == '<') Ic.backspace else null, strong = true, onLong = if (x == '<') ({ text = ""; fresh = false }) else null) { press("$x") } } } }
                        if (kind == "heat") PadKey("±", width = 282.dp, height = 48.dp) { press("±") }
                    }
                }
            }
        }
    }
}
