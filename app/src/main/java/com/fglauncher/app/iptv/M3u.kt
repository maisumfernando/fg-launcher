package com.fglauncher.app.iptv

import com.fglauncher.app.core.k
import java.io.BufferedReader

enum class ChannelKind(val label: String) { LIVE(k("Ao vivo")), MOVIE(k("Filmes")), SERIES(k("Séries")) }

/** Um item de lista. [number] é a posição ou o número que a lista declara, para digitar no controle. */
class Channel(val id: String, val name: String, val group: String, val logo: String, val url: String, val guideId: String, val number: Int, val kind: ChannelKind, val agent: String, val referer: String)

/** Leitor de listas M3U e M3U8 estendidas. Tolera o que as listas da vida real trazem: aspas faltando, linhas soltas, BOM. */
object M3u {
    private val ATTR = Regex("""([\w-]+)=("([^"]*)"|[^\s,]+)""")

    data class Parsed(val channels: List<Channel>, val guide: String?)

    fun parse(reader: BufferedReader): Parsed {
        val out = ArrayList<Channel>()
        val seen = HashMap<String, Int>()
        var guide: String? = null
        var info: String? = null
        var group = ""
        var agent = ""
        var referer = ""
        while (true) {
            val line = (reader.readLine() ?: break).trim().removePrefix("\uFEFF")
            when {
                line.isEmpty() -> Unit
                line.startsWith("#EXTM3U", true) -> guide = attrs(line).let { it["url-tvg"] ?: it["x-tvg-url"] ?: it["tvg-url"] }?.substringBefore(',')
                line.startsWith("#EXTINF", true) -> { info = line; agent = ""; referer = "" }
                line.startsWith("#EXTGRP:", true) -> group = line.substringAfter(':').trim()
                line.startsWith("#EXTVLCOPT:", true) -> line.substringAfter(':').let { o ->
                    if (o.startsWith("http-user-agent=", true)) agent = o.substringAfter('=')
                    if (o.startsWith("http-referrer=", true)) referer = o.substringAfter('=')
                }
                line.startsWith("#") -> Unit
                "://" in line -> {
                    val a = info?.let(::attrs).orEmpty()
                    val name = (info?.let(::title)?.ifBlank { null } ?: a["tvg-name"] ?: line.substringAfterLast('/')).trim()
                    val url = line.substringBefore('|')
                    line.substringAfter('|', "").split('&').forEach { h -> if (h.startsWith("User-Agent=", true)) agent = h.substringAfter('='); if (h.startsWith("Referer=", true)) referer = h.substringAfter('=') }
                    val g = a["group-title"]?.trim()?.ifBlank { null } ?: group
                    val base = (a["tvg-id"].orEmpty().ifBlank { name } + "@" + g).lowercase()
                    val n = seen.merge(base, 1, Int::plus) ?: 1
                    out += Channel(if (n == 1) base else "$base#$n", name, g, a["tvg-logo"].orEmpty(), url, a["tvg-id"].orEmpty(), a["tvg-chno"]?.toIntOrNull() ?: (out.size + 1), kindOf(url, g), agent, referer)
                    info = null
                }
            }
        }
        return Parsed(out, guide)
    }

    private fun attrs(line: String): Map<String, String> = ATTR.findAll(line).associate { it.groupValues[1].lowercase() to it.groupValues[2].trim('"') }

    /** O nome vem depois da última vírgula fora das aspas. */
    private fun title(line: String): String {
        var quoted = false
        for (i in line.indices) { if (line[i] == '"') quoted = !quoted else if (line[i] == ',' && !quoted) return line.substring(i + 1) }
        return line.substringAfterLast(',', "")
    }

    private fun kindOf(url: String, group: String): ChannelKind {
        val u = url.lowercase()
        return when {
            "/series/" in u -> ChannelKind.SERIES
            "/movie/" in u || u.endsWith(".mp4") || u.endsWith(".mkv") || u.endsWith(".avi") -> if (Regex("s[ée]rie", RegexOption.IGNORE_CASE).containsMatchIn(group)) ChannelKind.SERIES else ChannelKind.MOVIE
            else -> ChannelKind.LIVE
        }
    }

    private val ADULT = Regex("""\b(xxx|adult[oa]?s?|\+?18\+?|porn\w*|hot|er[oó]tic[oa]?s?)\b""", RegexOption.IGNORE_CASE)
    fun isAdult(group: String) = ADULT.containsMatchIn(group)

    /** Tema de um grupo, pelo nome: serve para o ícone e para a ordem de fábrica. */
    enum class Theme(val label: String, val words: Regex) {
        OPEN(k("TV aberta"), Regex("aberta|abertos|locais|local|globo|sbt|record|band|general|nacional", RegexOption.IGNORE_CASE)),
        NEWS(k("Notícias"), Regex("not[ií]cia|news|jornal", RegexOption.IGNORE_CASE)),
        SPORT(k("Esportes"), Regex("esporte|sport|futebol|deporte|premiere|nba|ufc", RegexOption.IGNORE_CASE)),
        MOVIES(k("Filmes"), Regex("filme|movie|cine|pel[ií]cula|telecine|hbo", RegexOption.IGNORE_CASE)),
        SERIES(k("Séries"), Regex("s[ée]rie", RegexOption.IGNORE_CASE)),
        KIDS(k("Infantil"), Regex("infantil|kids|crian|desenho|cartoon|animaç", RegexOption.IGNORE_CASE)),
        MUSIC(k("Música"), Regex("m[uú]sica|music|r[aá]dio|clipe", RegexOption.IGNORE_CASE)),
        DOCS(k("Documentários"), Regex("document|ci[eê]ncia|natureza|history|discovery|cultura|educa", RegexOption.IGNORE_CASE)),
        FAITH(k("Religiosos"), Regex("relig|gospel|cat[oó]lic|igreja|church", RegexOption.IGNORE_CASE)),
        VARIETY(k("Variedades"), Regex("variedade|entret|lifestyle|entertain", RegexOption.IGNORE_CASE)),
        OTHER(k("Outros"), Regex("$^")),
    }

    fun themeOf(group: String): Theme = Theme.entries.first { it == Theme.OTHER || it.words.containsMatchIn(group) }
}
