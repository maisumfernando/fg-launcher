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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import java.io.File

data class Aerial(val id: String, val title: String, val place: String, val night: Boolean, val uhd: String?, val hd: String?, val safe: String?, val credit: String, val points: Map<Int, String> = emptyMap())

data class AerialSource(val id: String, val name: String, val note: String, val built: Boolean = false, val categories: List<String> = emptyList())

/**
 * A ordem em que os vídeos passam. É sorteada uma vez e fica guardada enquanto o launcher estiver aberto: voltar leva sempre ao que se
 * acabou de ver, e a proteção de tela, quando entra de novo, continua de onde parou, sem repetir os do começo.
 */
class Reel {
    private var list = emptyList<Aerial>()
    private var begun = false
    private var stepped = 0L
    /** A pessoa já escolheu o vídeo por onde continuar: a fila, ao recomeçar, não anda mais um. */
    private var asked = false
    private val spot = MutableStateFlow(0)
    /** O lugar, na ordem, do vídeo que deve estar na tela. */
    val aim: StateFlow<Int> get() = spot
    /** Para onde a pessoa ia da última vez: 1 para a frente, -1 para trás. É para lá que se pula um vídeo que não abre. */
    var way = 1; private set
    /** Cada seta que a pessoa aperta. */
    val steps = MutableSharedFlow<Int>(extraBufferCapacity = 8, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    /** Os vídeos estão na tela. Sem eles, as setas não têm o que trocar. */
    @Volatile var live = false

    /** O vídeo que está mesmo tocando, e quantos já foram abertos: é o que os testes conferem. */
    @Volatile internal var shown: Int? = null
    @Volatile internal var opened = 0

    /** A lista de agora. Se ela é a mesma de antes, a ordem continua, a partir do seguinte. */
    fun fill(all: List<Aerial>) {
        if (all.size == list.size && all.mapTo(HashSet()) { it.id } == list.mapTo(HashSet()) { it.id }) { if (begun && !asked) spot.value++ } else { list = all.shuffled(); spot.value = 0 }
        begun = true; asked = false
    }

    fun at(i: Int): Aerial = list[i.mod(list.size)]

    /** A pessoa pediu o próximo (1) ou o anterior (-1). Com a seta segurada, um a cada meio segundo. */
    fun step(by: Int, held: Boolean = false, now: Long = android.os.SystemClock.uptimeMillis()): Boolean {
        if (held && now - stepped < 480) return false
        stepped = now; way = by; spot.value += by; if (shown == null) asked = true; steps.tryEmit(by); return true
    }

    /** Um vídeo abriu: daqui em diante, a fila anda para a frente. */
    fun onward() { way = 1; asked = false }

    /** O vídeo [from] acabou, ou não abriu: passa adiante, a menos que a pessoa já tenha escolhido outro. */
    fun pass(from: Int, by: Int = 1) { spot.compareAndSet(from, from + by) }
}

/**
 * Vídeos aéreos em repetição. As coleções tocam direto do servidor de quem as publica, com o crédito na tela. Também entende o formato aberto "entries.json", criado pelo projeto Aerial, para quem quiser
 * somar outras coleções. Nenhum vídeo acompanha o aplicativo.
 */
class AerialRepo(private val app: Context, private val store: Store) {
    private var cache: Pair<String, List<Aerial>>? = null

    suspend fun list(): List<Aerial> {
        val c = store.now
        val key = c.aerialSources.sorted().joinToString() + c.aerialCustom
        cache?.takeIf { it.first == key && it.second.isNotEmpty() }?.let { return it.second }
        val out = mutableListOf<Aerial>()
        for (s in sources.filter { it.id in c.aerialSources && it.built }) out += runCatching { built(s) }.getOrDefault(emptyList())
        for (s in sources.filter { it.id in c.aerialSources && it.categories.isNotEmpty() }) for (cat in s.categories) out += runCatching { commons(saved(s.id + cat.hashCode(), commonsUrl(cat))) }.getOrDefault(emptyList())
        if ("mine" in c.aerialSources) out += local()
        if (c.aerialCustom.isNotBlank()) out += runCatching { custom(c.aerialCustom.trim()) }.getOrDefault(emptyList())
        val unique = out.distinctBy { it.id }
        cache = key to unique
        return unique
    }

    val guard by lazy { VideoGuard(app) }
    val reel = Reel()

    /** A TV mostra 4K e tem um decodificador próprio para isso. Numa TV mais simples, baixar 4K só gasta internet e memória. */
    val sharp: Boolean by lazy { runCatching {
        val screen = androidx.media3.common.util.Util.getCurrentDisplayModeSize(app)
        minOf(screen.x, screen.y) >= 2160 && !app.getSystemService(android.app.ActivityManager::class.java).isLowRamDevice && android.media.MediaCodecList(android.media.MediaCodecList.REGULAR_CODECS).codecInfos.any { c ->
            !c.isEncoder && (android.os.Build.VERSION.SDK_INT < 29 || c.isHardwareAccelerated) && c.supportedTypes.any { it.equals(HEVC, true) } && c.getCapabilitiesForType(HEVC).videoCapabilities?.areSizeAndRateSupported(3840, 2160, 30.0) == true
        }
    }.getOrDefault(false) }

    /** O endereço certo para esta TV. [care] é o cuidado que o [VideoGuard] pede. */
    fun pick(a: Aerial, care: Int = guard.care): String? = when {
        care >= 2 -> a.safe ?: a.hd ?: a.uhd
        care == 1 || store.now.aerialQuality == "1080p" || store.now.aerialQuality == "auto" && !sharp -> a.hd ?: a.safe ?: a.uhd
        else -> a.uhd ?: a.hd ?: a.safe
    }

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
        val author = PhotoRepo.credit(meta["Artist"]["value"].str.orEmpty())
        Aerial("w" + p["pageid"].str, title.take(70), "", false, near(1400..2400) ?: v["url"].str?.takeIf { w >= 2500 }, near(1000..1200) ?: v["url"].str, near(700..1200), listOf(author, meta["LicenseShortName"]["value"].str.orEmpty()).filter { it.isNotBlank() }.joinToString(", "))
    }

    private fun one(url: String) = Aerial(url, "", "", false, url, null, null, "")

    private fun local(): List<Aerial> = File(app.filesDir, "meus-videos").listFiles().orEmpty().map { Aerial(it.path, it.nameWithoutExtension, "", false, it.path, null, null, "") }

    /** As coleções que o launcher já conhece: um arquivo só com nomes e endereços. Os vídeos tocam direto do servidor de cada uma. */
    private suspend fun built(s: AerialSource): List<Aerial> = withContext(Dispatchers.IO) {
        val all = Store.json.parseToJsonElement(app.assets.open("aereos.json").bufferedReader().use { it.readText() })
        val pt = com.fglauncher.app.core.I18n.current.tag.startsWith("pt")
        fun url(v: String?) = v?.replace(Regex("^~"), "https://sylvan.apple.com/")?.replace(Regex("^\\^"), "https://github.com/")
        all[s.id].list.map { a -> Aerial(s.id + a["i"].str, (if (pt) a["p"].str else null) ?: a["n"].str.orEmpty(), "", a["e"].str == "1", url(a["4"].str), url(a["2"].str), url(a["h"].str), s.name) }
    }

    companion object {
        private const val HEVC = "video/hevc"
        val sources = listOf(
            AerialSource("apple", "Apple TV", k("Os 158 vídeos da Apple TV: paisagens, cidades, fundo do mar e a Terra vista do espaço"), built = true),
            AerialSource("jetson", "Jetson Creative", k("Cidades e estradas dos Estados Unidos, em 4K"), built = true),
            AerialSource("fourcade", "Robin Fourcade", k("Noruega, Alpes e Ilha da Reunião, em 4K"), built = true),
            AerialSource("commons", "Wikimedia Commons", k("Voos em destaque, com licença livre"), categories = listOf("Featured media of drone videos", "Drone videos of bodies of water", "Drone videos from Iceland", "Drone videos of mountains", "Drone videos of beaches")),
            AerialSource("mine", k("Meus vídeos"), k("Enviados pelo celular")),
        )
        fun place(a: Aerial, second: Int): String = a.points.entries.filter { it.key <= second }.maxByOrNull { it.key }?.value ?: listOf(a.title, a.place).filter { it.isNotBlank() }.distinct().joinToString(", ").ifEmpty { t("Vídeo aéreo") }
    }
}
