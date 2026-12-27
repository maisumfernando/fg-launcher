package com.fglauncher.app.core

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.json.jsonObject
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Idiomas. O texto em português do Brasil é a própria chave da tradução: o código continua legível e, quando falta uma
 * tradução, aparece o inglês ou, em último caso, o português. As variações por país (México, Argentina, Reino Unido...)
 * guardam só o que muda em relação ao idioma de base.
 */
object I18n {
    data class Language(val tag: String, val name: String, val base: String? = null)

    val languages = listOf(
        Language("pt-BR", "Português (Brasil)"),
        Language("pt-PT", "Português (Portugal)"),
        Language("en-US", "English (United States)"),
        Language("en-GB", "English (United Kingdom)", "en-US"),
        Language("es-419", "Español (Latinoamérica)"),
        Language("es-MX", "Español (México)", "es-419"),
        Language("es-AR", "Español (Argentina)", "es-419"),
        Language("es-ES", "Español (España)", "es-419"),
        Language("fr-FR", "Français"),
        Language("fr-CA", "Français (Canada)", "fr-FR"),
        Language("de-DE", "Deutsch"),
        Language("it-IT", "Italiano"),
        Language("nl-NL", "Nederlands"),
        Language("pl-PL", "Polski"),
        Language("ro-RO", "Română"),
        Language("sv-SE", "Svenska"),
        Language("cs-CZ", "Čeština"),
        Language("el-GR", "Ελληνικά"),
        Language("tr-TR", "Türkçe"),
        Language("ru-RU", "Русский"),
        Language("uk-UA", "Українська"),
        Language("ar", "العربية"),
        Language("fa-IR", "فارسی"),
        Language("hi-IN", "हिन्दी"),
        Language("bn-BD", "বাংলা"),
        Language("ur-PK", "اردو"),
        Language("id-ID", "Bahasa Indonesia"),
        Language("vi-VN", "Tiếng Việt"),
        Language("th-TH", "ไทย"),
        Language("zh-CN", "简体中文"),
        Language("zh-TW", "繁體中文"),
        Language("ja-JP", "日本語"),
        Language("ko-KR", "한국어"),
    )

    private var table by mutableStateOf<Map<String, String>>(emptyMap())
    /** O idioma em uso, para quem não é tela. */
    val now = MutableStateFlow(languages.first().tag)

    var current by mutableStateOf(languages.first())
        private set
    var locale: Locale by mutableStateOf(Locale.forLanguageTag("pt-BR"))
        private set
    val rtl: Boolean get() = current.tag.substringBefore('-') in setOf("ar", "fa", "ur")

    /** [tag] vazio segue o idioma da TV. */
    fun load(context: Context, tag: String) {
        val available = available(context)
        val pick = available.firstOrNull { it.tag == tag } ?: match(Locale.getDefault(), available)
        val merged = HashMap<String, String>()
        if (pick.tag != "pt-BR") {
            // Cada idioma traz todos os textos, e a variante de um país só os que mudam: nada mais precisa ser lido na abertura, que numa TV lenta espera
            // por isto. Se um dia faltar algum, um teste avisa antes de a versão sair.
            pick.base?.let { base -> read(context, base)?.let(merged::putAll) }
            read(context, pick.tag)?.let(merged::putAll)
        }
        table = merged
        locale = Locale.forLanguageTag(pick.tag)
        current = pick
        now.value = pick.tag
    }

    fun available(context: Context): List<Language> {
        val files = runCatching { context.assets.list("i18n")?.toSet() }.getOrNull().orEmpty()
        return languages.filter { it.tag == "pt-BR" || "${it.tag}.json" in files }
    }

    fun match(system: Locale, among: List<Language>): Language {
        val exact = system.toLanguageTag()
        val same = among.filter { it.tag.substringBefore('-') == system.language }
        return among.firstOrNull { it.tag == exact }
            ?: same.firstOrNull { it.tag.endsWith("-" + system.country) }
            ?: when (system.language) {
                "zh" -> same.firstOrNull { it.tag == if (system.script == "Hant" || system.country in setOf("TW", "HK", "MO")) "zh-TW" else "zh-CN" }
                "es" -> same.firstOrNull { it.tag == "es-419" }
                else -> same.firstOrNull()
            }
            ?: among.firstOrNull { it.tag == "en-US" }
            ?: among.first()
    }

    private fun read(context: Context, tag: String): Map<String, String>? = runCatching {
        val all = context.assets.open("i18n/$tag.json").use { Store.json.parseToJsonElement(String(it.readBytes(), Charsets.UTF_8)) }.jsonObject
        HashMap<String, String>(all.size * 2).also { out -> for ((k, v) in all) v.str?.takeIf { it.isNotEmpty() }?.let { out[k] = it } }
    }.getOrNull()

    fun translate(key: String): String = table[key] ?: key
}

/** Traduz [text]. Os argumentos entram no lugar de {0}, {1}... */
fun t(text: String, vararg args: Any?): String {
    var out = I18n.translate(text)
    args.forEachIndexed { i, a -> out = out.replace("{$i}", a.toString()) }
    return out
}

/** Marca um texto traduzível numa definição fixa; quem mostra chama [t]. */
fun k(text: String): String = text

/** Um número com uma casa, com a vírgula ou o ponto da língua escolhida no launcher, e não o da TV. */
fun tenth(x: Number): String = "%.1f".format(Locale.ROOT, x.toDouble()).replace('.', java.text.DecimalFormatSymbols.getInstance(I18n.locale).decimalSeparator)
