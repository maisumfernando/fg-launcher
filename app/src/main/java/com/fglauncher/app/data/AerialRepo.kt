package com.fglauncher.app.data

import android.content.Context
import com.fglauncher.app.core.Http
import com.fglauncher.app.core.Store
import com.fglauncher.app.core.get
import com.fglauncher.app.core.k
import com.fglauncher.app.core.list
import com.fglauncher.app.core.num
import com.fglauncher.app.core.str
import com.fglauncher.app.core.t
import kotlinx.serialization.json.JsonObject
import java.io.File

data class Aerial(val id: String, val title: String, val place: String, val night: Boolean, val uhd: String?, val hd: String?, val safe: String?, val credit: String, val points: Map<Int, String> = emptyMap())

data class AerialSource(val id: String, val name: String, val note: String, val url: String = "", val categories: List<String> = emptyList())

/**
 * Vídeos aéreos em repetição, como os da Apple TV. De fábrica vêm do Wikimedia Commons, com licença Creative Commons e o
 * crédito do autor na tela. Também entende o formato aberto "entries.json", criado pelo projeto Aerial, para quem quiser
 * somar outras coleções. Nenhum vídeo acompanha o aplicativo.
 */
class AerialRepo(private val app: Context, private val store: Store) {
    private var cache: Pair<String, List<Aerial>>? = null

    suspend fun list(): List<Aerial> {
        val c = store.now
        val key = c.aerialSources.sorted().joinToString() + c.aerialCustom + c.keyPexels
        cache?.takeIf { it.first == key && it.second.isNotEmpty() }?.let { return it.second }
        val out = mutableListOf<Aerial>()
        for (s in sources.filter { it.id in c.aerialSources && it.url.isNotEmpty() }) out += runCatching { parse(saved(s.id, s.url), s.name) }.getOrDefault(emptyList())
        for (s in sources.filter { it.id in c.aerialSources && it.categories.isNotEmpty() }) for (cat in s.categories) out += runCatching { commons(saved(s.id + cat.hashCode(), commonsUrl(cat))) }.getOrDefault(emptyList())
        if ("mine" in c.aerialSources) out += local()
        if (c.aerialCustom.isNotBlank()) out += runCatching { custom(c.aerialCustom.trim()) }.getOrDefault(emptyList())
        if ("pexels" in c.aerialSources && c.keyPexels.isNotBlank()) out += runCatching { pexels(c.keyPexels) }.getOrDefault(emptyList())
        val unique = out.distinctBy { it.id }
        cache = key to unique
        return unique
    }

    /** O endereço certo para esta TV: 4K em HEVC quando dá, senão 1080p. */
    fun pick(a: Aerial): String? = if (store.now.aerialQuality == "4K") a.uhd ?: a.hd ?: a.safe else a.hd ?: a.safe ?: a.uhd

    private suspend fun saved(id: String, url: String): String {
        val f = File(app.filesDir, "aereos-$id.json")
        if (f.exists() && System.currentTimeMillis() - f.lastModified() < 7 * 86_400_000L) return f.readText()
        return runCatching { Http.text(url) }.onSuccess { f.writeText(it) }.getOrElse { if (f.exists()) f.readText() else throw it }
    }

    fun parse(json: String, credit: String): List<Aerial> = Store.json.parseToJsonElement(json)["assets"].list.mapNotNull { a ->
        val uhd = a["url-4K-SDR"].str ?: a["url-4K-SDR-240FPS"].str
        val hd = a["url-1080-SDR"].str
        val safe = a["url-1080-H264"].str
        if (uhd == null && hd == null && safe == null) return@mapNotNull null
        Aerial(a["id"].str.orEmpty(), a["title"].str ?: a["accessibilityLabel"].str.orEmpty(), a["accessibilityLabel"].str.orEmpty(), a["timeOfDay"].str in setOf("night", "sunset"), uhd, hd, safe, credit,
            (a["pointsOfInterest"] as? JsonObject)?.entries?.mapNotNull { (at, v) -> at.toIntOrNull()?.let { it to v.str.orEmpty() } }?.filter { ' ' in it.second }?.toMap().orEmpty())
    }

    /** Aceita um vídeo direto, uma lista de endereços ou uma fonte no formato do Aerial. */
    private suspend fun custom(url: String): List<Aerial> {
        if (Regex("""\.(mp4|mov|m4v|webm|mkv|m3u8)(\?.*)?$""").containsMatchIn(url)) return listOf(one(url))
        val text = Http.text(url)
        if (text.trimStart().startsWith("{")) {
            val manifest = Store.json.parseToJsonElement(text)
            manifest["manifestUrl"].str?.let { return parse(Http.text(it), manifest["name"].str.orEmpty()) }
            return parse(text, "")
        }
        return text.lines().map { it.trim() }.filter { it.startsWith("http") }.map(::one)
    }

    private fun commonsUrl(category: String) = "https://commons.wikimedia.org/w/api.php?action=query&format=json&generator=categorymembers&gcmtype=file&gcmlimit=50&gcmtitle=${Http.enc("Category:$category")}&prop=videoinfo&viprop=url%7Csize%7Cderivatives%7Cextmetadata&viextmetadatafilter=Artist%7CLicenseShortName%7CObjectName"

    /** Só o que serve de fundo: horizontal, em alta e com mais de doze segundos. */
    fun commons(json: String): List<Aerial> = (Store.json.parseToJsonElement(json)["query"]["pages"] as? JsonObject)?.values.orEmpty().mapNotNull { p ->
        val v = p["videoinfo"][0]
        val w = v["width"].num?.toInt() ?: 0
        val h = v["height"].num?.toInt() ?: 1
        val seconds = v["duration"].num ?: 0.0
        if (w < 1900 || w.toFloat() / h !in 1.6f..2.5f || seconds < 12 || seconds > 900) return@mapNotNull null
        val made = v["derivatives"].list.mapNotNull { d -> d["src"].str?.takeIf { ".webm" in it }?.let { (d["height"].num?.toInt() ?: 0) to it } }
        fun near(range: IntRange) = made.filter { it.first in range }.maxByOrNull { it.first }?.second
        val meta = v["extmetadata"]
        val title = (meta["ObjectName"]["value"].str ?: p["title"].str.orEmpty()).replace(Regex("<[^>]+>|^File:|\\.\\w{3,4}$"), "").replace(Regex("(?i)\\b(4k|8k|uhd|hd|video|drone|footage|by|webm)\\b"), "").replace('_', ' ').replace(Regex("[-–\\s]{2,}"), " ").trim(' ', '-', '–')
        val author = meta["Artist"]["value"].str.orEmpty().replace(Regex("<[^>]+>"), "").trim().take(60)
        Aerial("w" + p["pageid"].str, title.take(70), "", false, near(1400..2400) ?: v["url"].str?.takeIf { w >= 2500 }, near(1000..1200) ?: v["url"].str, near(700..1200), listOf(author, meta["LicenseShortName"]["value"].str.orEmpty()).filter { it.isNotBlank() }.joinToString(", "))
    }

    private fun one(url: String) = Aerial(url, "", "", false, url, null, null, "")

    private fun local(): List<Aerial> = File(app.filesDir, "meus-videos").listFiles().orEmpty().map { Aerial(it.path, it.nameWithoutExtension, "", false, it.path, null, null, "") }

    private suspend fun pexels(key: String) = Http.json("https://api.pexels.com/videos/search?query=aerial%20landscape&orientation=landscape&size=large&per_page=40", mapOf("Authorization" to key))["videos"].list.mapNotNull { v ->
        val files = v["video_files"].list.mapNotNull { f -> f["link"].str?.let { (f["width"].str?.toIntOrNull() ?: 0) to it } }
        Aerial("px" + v["id"].str, "", "", false, files.filter { it.first >= 3000 }.maxByOrNull { it.first }?.second, files.filter { it.first in 1900..2600 }.maxByOrNull { it.first }?.second, null, "Pexels, " + v["user"]["name"].str.orEmpty())
    }

    companion object {
        val sources = listOf(
            AerialSource("commons", "Wikimedia Commons", k("Voos em destaque, com licença livre"), categories = listOf("Featured media of drone videos", "Drone videos of bodies of water", "Drone videos from Iceland", "Drone videos of mountains", "Drone videos of beaches")),
            AerialSource("fourcade", "Robin Fourcade", k("Noruega, Alpes e Ilha da Reunião, em 4K"), "https://raw.githubusercontent.com/RobinFrcd/AerialShots/master/entries.json"),
            AerialSource("pexels", "Pexels", k("Com a sua chave gratuita")),
            AerialSource("mine", k("Meus vídeos"), k("Enviados pelo celular")),
        )
        fun place(a: Aerial, second: Int): String = a.points.entries.filter { it.key <= second }.maxByOrNull { it.key }?.value ?: listOf(a.title, a.place).filter { it.isNotBlank() }.distinct().joinToString(", ").ifEmpty { t("Vídeo aéreo") }
    }
}
