package com.fglauncher.app.market

import com.fglauncher.app.core.I18n
import com.fglauncher.app.core.t
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Currency
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.log10

/** Como os números aparecem: com a vírgula, o símbolo e a ordem da língua escolhida no launcher. */
internal object Show {
    /** Segura o sinal à esquerda também nos idiomas que se leem da direita para a esquerda. */
    private const val MARK = "\u200E"
    private val rtl get() = I18n.rtl
    private fun signs(l: Locale) = DecimalFormatSymbols.getInstance(l).apply { zeroDigit = '0' }

    /** Quantas casas um preço pede: as moedas de centavo de centavo precisam de muitas, e as de milhares, de nenhuma. */
    fun places(v: Double, tight: Boolean = false): Int { val a = abs(v); return when { a == 0.0 -> 2; a >= 10_000 -> if (tight) 0 else 2; a >= 10 -> 2; a >= 1 -> if (tight) 2 else 4; a >= 0.1 -> 4; else -> (3 - floor(log10(a)).toInt()).coerceAtMost(12) } }

    /** Um valor em dinheiro. [tight] é para onde o espaço é curto. [places], quando é preciso o mesmo número de casas em vários. */
    fun money(v: Double, unit: String, tight: Boolean = false, places: Int = places(v, tight)): String {
        val f = NumberFormat.getCurrencyInstance(I18n.locale) as? DecimalFormat ?: return "$unit ${number(v, places)}"
        runCatching { f.currency = Currency.getInstance(unit) }
        f.decimalFormatSymbols = f.decimalFormatSymbols.apply { zeroDigit = '0'; currencySymbol = symbol(unit).let { if (rtl) MARK + it + MARK else it } }
        // Em árabe, sem a marca dos dois lados, R$ aparece ao contrário, com o cifrão antes do R.
        f.minimumFractionDigits = if (abs(v) >= 0.1) minOf(places, 2) else places.coerceAtMost(2); f.maximumFractionDigits = places; f.roundingMode = RoundingMode.HALF_EVEN
        // Um preço de quatro casas mostra as quatro: 5,6800 e não 5,68, para a coluna não dançar.
        if (places in 3..4 && abs(v) >= 0.1) f.minimumFractionDigits = places
        val s = f.format(v).replace('-', '−'); if (I18n.locale.language != "pt") return s
        // O Android 8 ainda escrevia R$5,68, com o símbolo colado no número.
        val mark = symbol(unit); val end = s.indexOf(mark) + mark.length; return if (end > mark.length - 1 && s.getOrNull(end)?.isDigit() == true) s.substring(0, end) + "\u00A0" + s.substring(end) else s
    }
    fun symbol(unit: String): String = if (unit == "%") "%" else runCatching { Currency.getInstance(unit).getSymbol(I18n.locale) }.getOrDefault(unit)
    fun number(v: Double, places: Int = 2, least: Int = places): String = DecimalFormat("#,##0", signs(I18n.locale)).apply { minimumFractionDigits = least; maximumFractionDigits = places; roundingMode = RoundingMode.HALF_EVEN }.format(v)
    fun percent(v: Double, places: Int = 2): String = number(v, places) + "%"
    /** Uma variação, sempre com o sinal: a cor sozinha não chega a quem não distingue o verde do vermelho. */
    fun move(v: Double, places: Int = 2, unit: String = "%"): String { val r = number(abs(v), if (abs(v) >= 1000) 0 else if (abs(v) >= 100) minOf(places, 1) else places); val zero = r.none { it in '1'..'9' }; return (if (rtl) MARK else "") + (if (zero) "" else if (v > 0) "+" else "−") + r + unit }

    /** Um valor grande, abreviado: 5,4 tri. As palavras são as do próprio Android, em cada língua. */
    var brief: (Double) -> String = { v -> android.icu.text.CompactDecimalFormat.getInstance(I18n.locale, android.icu.text.CompactDecimalFormat.CompactStyle.SHORT).apply { maximumSignificantDigits = 3; decimalFormatSymbols = decimalFormatSymbols.apply { zeroDigit = '0' } }.format(v) }
    fun large(v: Double, unit: String): String = if (abs(v) < 100_000) money(v, unit, true) else symbol(unit) + "\u00A0" + brief(v)

    // ---- O tempo ----

    private var pattern: (Locale, String) -> String = { l, s -> android.text.format.DateFormat.getBestDateTimePattern(l, s) }
    internal fun forTests(big: (Double) -> String, dates: (Locale, String) -> String) { brief = big; pattern = dates }

    /** Um dia, escrito como na língua escolhida. Com [year], o ano entra sempre; sem ele, só quando não é o de agora. */
    fun day(d: LocalDate, year: Boolean = false, today: LocalDate = LocalDate.now()): String = write(d, if (year || d.year != today.year) "dMMMyyyy" else "dMMM")
    fun month(d: LocalDate, short: Boolean = false): String = write(d, if (short) "MMMyyyy" else "MMMMyyyy").replaceFirstChar { it.titlecase(I18n.locale) }
    fun write(d: LocalDate, skeleton: String): String = SimpleDateFormat(pattern(I18n.locale, skeleton), I18n.locale).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date(d.stamp() * 1000))
    fun hour(at: Long, h24: Boolean): String = SimpleDateFormat(pattern(I18n.locale, if (h24) "Hm" else "hm"), I18n.locale).format(Date(at * 1000))

    /** De quando é um preço, em palavras. Um valor que só tem dia não ganha uma hora inventada. */
    fun stamp(q: Quote, h24: Boolean, now: Long): String {
        if (q.at <= 0) return ""
        val today = Instant.ofEpochSecond(now).atZone(ZoneId.systemDefault()).toLocalDate()
        if (q.day) { val d = dayOf(q.at); return if (d == today) t("Hoje") else if (d == today.minusDays(1)) t("Ontem") else day(d, today = today) }
        val d = Instant.ofEpochSecond(q.at).atZone(ZoneId.systemDefault()).toLocalDate(); val h = hour(q.at, h24)
        return if (d == today) h else day(d, today = today) + ", " + h
    }

    // ---- Os valores de cada tipo ----

    /** O número principal de um ativo. */
    fun main(a: Asset, q: Quote, tight: Boolean = false): String = when (a.kind) {
        Kind.RATE -> rate(a, q.price)
        Kind.BOND -> q.rate?.let { bond(a, it) } ?: money(q.price, q.unit, places = 2)
        Kind.FUND -> money(q.price, q.unit, places = if (q.price >= 1000) 2 else 4)
        Kind.MONEY -> money(q.price, q.unit, places = if (abs(q.price) >= 100) 2 else if (abs(q.price) >= 0.1) 4 else places(q.price))
        else -> money(q.price, q.unit, tight)
    }
    fun rate(a: Asset, v: Double): String = when (Rates.of(a.code)?.form) { Rate.Form.INDEX -> number(v, 1); else -> percent(v, if (a.code == "poupanca") 4 else 2) }
    /** A taxa de um título, do jeito que o Tesouro a escreve: IPCA + 7,12%. */
    fun bond(a: Asset, rate: Double): String { val p = Bonds.sort(a.code)?.family?.prefix.orEmpty(); return if (p.isEmpty()) percent(rate) else "$p + ${percent(rate, if (p == "Selic") 2 else 2)}" }
    /** O que mudou, já com a unidade certa: um juro muda em pontos, e não em por cento. */
    fun change(a: Asset, q: Quote): String? { val m = q.move ?: return null; return if (a.kind == Kind.RATE && Rates.of(a.code)?.form != Rate.Form.INDEX) move(m, 2, "") else move(m) }
    /** Um valor na escala do gráfico de um ativo. */
    fun scale(a: Asset?, v: Double, unit: String, step: Double = 0.0): String {
        val places = if (step <= 0) places(v, true) else (-floor(log10(step)).toInt() + if (step / Math.pow(10.0, floor(log10(step))) in 2.4..2.6) 1 else 0).coerceIn(0, 12)
        return if (unit == "%") number(v, places) + (if (a != null && Rates.of(a.code)?.form == Rate.Form.INDEX) "" else "%") else if (abs(v) >= 1_000_000) brief(v) else number(v, places)
    }
}
