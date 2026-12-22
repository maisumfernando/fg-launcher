package com.fglauncher.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.fglauncher.app.core.Http
import com.fglauncher.app.core.Store
import com.fglauncher.app.core.get
import com.fglauncher.app.core.k
import com.fglauncher.app.core.list
import com.fglauncher.app.core.num
import com.fglauncher.app.core.str
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

/** Uma imagem de papel de parede com os créditos que a licença pede. [full] é a versão grande; [thumb], a da galeria. */
data class Photo(val id: String, val title: String, val author: String, val license: String, val thumb: String, val full: String)

data class PhotoSource(val id: String, val name: String, val note: String, val topics: List<Pair<String, String>>)

/** Uma comunidade de fotos. [id] é nome@servidor. */
data class Community(val id: String, val title: String, val people: Int)

/** Acervos gratuitos. Nenhum pede cadastro nem chave. */
class PhotoRepo(private val app: Context, private val store: Store) {
    private val folder = File(app.cacheDir, "papeis").apply { mkdirs() }
    val mine = File(app.filesDir, "minhas-fotos").apply { mkdirs() }
    private val current = MutableStateFlow<Photo?>(null)
    val now: StateFlow<Photo?> = current
    private var queue = ArrayDeque<Photo>()
    private var queueKey = ""
    private val lock = Mutex()

    suspend fun page(source: String, topic: String, page: Int): List<Photo> = when (source) {
        "best" -> best(topic, page)
        "bing" -> bing(page)
        "community" -> community(topic.ifEmpty { suggested.first() }, page)
        "commons" -> commons(topic, page)
        "nasa" -> nasa(topic.ifEmpty { "nebula" }, page)
        "met" -> met(topic.ifEmpty { "landscape" }, page)
        "cleveland" -> cleveland(topic.ifEmpty { "landscape" }, page)
        "mine" -> mine.listFiles().orEmpty().sortedByDescending { it.lastModified() }.map { Photo(it.path, it.nameWithoutExtension, "", "", it.path, it.path) }
        "liked" -> store.now.photoFavorites.map { it.split('\u001f') }.filter { it.size == 6 }.map { Photo(it[0], it[1], it[2], it[3], it[4], it[5]) }
        else -> emptyList()
    }

    // ---- Acervos ----

    private suspend fun commons(topic: String, page: Int): List<Photo> {
        val search = "incategory:\"Featured pictures on Wikimedia Commons\" filemime:jpeg filew:>3000 $topic"
        val j = Http.json("https://commons.wikimedia.org/w/api.php?action=query&format=json&generator=search&gsrnamespace=6&gsrlimit=30&gsroffset=${page * 30}&gsrsearch=${Http.enc(search)}${if (topic.isEmpty()) "&gsrsort=random" else ""}&prop=imageinfo&iiprop=url%7Cextmetadata%7Csize&iiurlwidth=500")
        return (j["query"]["pages"] as? kotlinx.serialization.json.JsonObject)?.values.orEmpty().mapNotNull { p ->
            val i = p["imageinfo"][0]
            val w = i["width"].num ?: 0.0
            val h = i["height"].num ?: 1.0
            if (w / h !in 1.3..2.4) return@mapNotNull null
            val thumb = i["thumburl"].str ?: return@mapNotNull null
            val meta = i["extmetadata"]
            Photo("c" + p["pageid"].str, clean(meta["ObjectName"]["value"].str ?: p["title"].str.orEmpty()), credit(meta["Artist"]["value"].str.orEmpty()), meta["LicenseShortName"]["value"].str.orEmpty(), thumb, if (w >= 3840) thumb.replace(Regex("""/\d+px-"""), "/3840px-") else i["url"].str ?: thumb)
        }
    }

    private suspend fun nasa(topic: String, page: Int) = Http.json("https://images-api.nasa.gov/search?q=${Http.enc(topic)}&media_type=image&page_size=40&page=${page + 1}")["collection"]["items"].list.mapNotNull { r ->
        val d = r["data"][0]
        val thumb = r["links"][0]["href"].str?.replace("http://", "https://")?.replace(" ", "%20") ?: return@mapNotNull null
        Photo("n" + d["nasa_id"].str, d["title"].str.orEmpty(), d["photographer"].str ?: "NASA", "NASA", thumb, thumb.replace("~thumb", "~large").replace("~medium", "~large").replace("~small", "~large"))
    }

    private var metIds: Pair<String, List<String>>? = null

    private suspend fun met(topic: String, page: Int): List<Photo> {
        val base = "https://collectionapi.metmuseum.org/public/collection/v1"
        val ids = metIds?.takeIf { it.first == topic }?.second ?: Http.json("${base}.1/search?hasImages=true&medium=Paintings&limit=400&q=${Http.enc(topic)}")["objectIDs"].list.mapNotNull { it.str }.take(400).shuffled().also { metIds = topic to it }
        return ids.drop(page * 12).take(12).mapNotNull { id ->
            runCatching {
                val o = Http.json("$base/objects/$id")
                val full = o["primaryImage"].str?.takeIf { it.isNotBlank() } ?: return@runCatching null
                Photo("m$id", o["title"].str.orEmpty(), listOfNotNull(o["artistDisplayName"].str, o["objectDate"].str).filter { it.isNotBlank() }.joinToString(", "), "The Met", o["primaryImageSmall"].str ?: full, full)
            }.getOrNull()
        }
    }

    private suspend fun cleveland(topic: String, page: Int) = Http.json("https://openaccess-api.clevelandart.org/api/artworks/?q=${Http.enc(topic)}&type=Painting&has_image=1&cc0=1&limit=40&skip=${page * 40}&fields=id,title,creators,creation_date,images")["data"].list.mapNotNull { r ->
        val web = r["images"]["web"]
        val ratio = (web["width"].num ?: 1.0) / (web["height"].num ?: 1.0)
        if (ratio !in 1.1..2.6) return@mapNotNull null
        val thumb = web["url"].str ?: return@mapNotNull null
        Photo("v" + r["id"].str, r["title"].str.orEmpty(), listOfNotNull(r["creators"][0]["description"].str?.substringBefore(" ("), r["creation_date"].str).filter { it.isNotBlank() }.joinToString(", "), "Cleveland Museum of Art", thumb, r["images"]["print"]["url"].str ?: thumb)
    }

    /** Wallhaven: os papéis de parede mais bem votados, só os próprios para todos, em 16:9 e a partir de 1440 linhas. */
    private suspend fun best(topic: String, page: Int): List<Photo> {
        val order = if (topic.isEmpty()) "toplist&topRange=1y" else "favorites"
        val word = topic.ifEmpty { "landscape" }
        return Http.json("https://wallhaven.cc/api/v1/search?q=${Http.enc(word)}&categories=100&purity=100&sorting=$order&atleast=2560x1440&ratios=16x9,16x10&page=${page + 1}")["data"].list.mapNotNull { r ->
            if (r["purity"].str != "sfw") return@mapNotNull null
            // Arquivos enormes demoram para baixar e enchem a memória da TV.
            if ((r["file_size"].num ?: 0.0) > 14_000_000) return@mapNotNull null
            val full = r["path"].str ?: return@mapNotNull null
            Photo("h" + r["id"].str, "", r["source"].str?.substringAfter("://")?.substringBefore('/')?.removePrefix("www.").orEmpty(), "Wallhaven", r["thumbs"]["large"].str ?: full, full)
        }
    }

    /** A foto do dia do Bing e as das duas últimas semanas, já com o texto no idioma da TV. */
    private suspend fun bing(page: Int): List<Photo> {
        if (page > 1) return emptyList()
        val place = com.fglauncher.app.core.I18n.current.tag.let { if ('-' in it && it != "es-419") it else if (it == "es-419") "es-MX" else "en-US" }
        return Http.json("https://www.bing.com/HPImageArchive.aspx?format=js&idx=${page * 7}&n=8&mkt=$place")["images"].list.mapNotNull { r ->
            val base = r["urlbase"].str ?: return@mapNotNull null
            val note = r["copyright"].str.orEmpty()
            Photo("b" + r["hsh"].str, note.substringBefore(" (©").ifBlank { r["title"].str.orEmpty() }, note.substringAfter("(©", "").trim(' ', ')'), "Bing", "https://www.bing.com${base}_1920x1080.jpg&w=480&h=270", "https://www.bing.com${base}_UHD.jpg")
        }
    }

    /** As imagens mais votadas do ano numa comunidade do Lemmy, uma rede aberta parecida com o Reddit. */
    private suspend fun community(id: String, page: Int): List<Photo> = Http.json("$LEMMY/post/list?community_name=${Http.enc(id)}&sort=TopYear&limit=50&page=${page + 1}")["posts"].list.mapNotNull { r ->
        val p = r["post"]
        if (p["nsfw"].str == "true" || r["community"]["nsfw"].str == "true") return@mapNotNull null
        val full = p["url"].str?.takeIf(::known) ?: return@mapNotNull null
        if (p["url_content_type"].str?.startsWith("image/")?.let { !it } ?: !Regex("""\.(jpe?g|png|webp)(\?.*)?$""", RegexOption.IGNORE_CASE).containsMatchIn(full)) return@mapNotNull null
        val ratio = (r["image_details"]["width"].num ?: 16.0) / (r["image_details"]["height"].num ?: 9.0)
        if (ratio !in 1.25..2.6) return@mapNotNull null
        Photo("l" + p["id"].str, clean(p["name"].str.orEmpty()).replace(Regex("""\s*[\[(](OC|\d{3,5} ?[x×] ?\d{3,5}|\d+ ?MP)[])]""", RegexOption.IGNORE_CASE), ""), r["creator"]["name"].str.orEmpty(), "Lemmy, $id", p["thumbnail_url"].str?.takeIf(::known) ?: full, full)
    }

    /** Numa comunidade, qualquer pessoa publica qualquer endereço. Só valem imagens guardadas nos servidores conhecidos da rede, sempre por HTTPS. */
    private fun known(url: String) = url.startsWith("https://") && url.removePrefix("https://").substringBefore('/').lowercase().let { h -> h in HOSTS }

    /** Procura comunidades pelo nome. Aceita o jeito do Reddit, com "r/" na frente. */
    suspend fun communities(words: String): List<Community> {
        val q = words.trim().removePrefix("/").replace(Regex("^(r|c)/", RegexOption.IGNORE_CASE), "").removePrefix("!")
        return Http.json("$LEMMY/search?q=${Http.enc(q)}&type_=Communities&limit=30&sort=TopAll&listing_type=All")["communities"].list.mapNotNull { r ->
            val c = r["community"]
            if (c["nsfw"].str == "true" || c["removed"].str == "true" || (r["counts"]["posts"].num ?: 0.0) < 10) return@mapNotNull null
            val home = c["actor_id"].str?.substringAfter("://")?.substringBefore('/') ?: return@mapNotNull null
            Community(c["name"].str.orEmpty() + "@" + home, c["title"].str.orEmpty(), r["counts"]["subscribers"].num?.toInt() ?: 0)
        }.sortedByDescending { it.people }
    }

    private fun clean(html: String) = html.replace(Regex("<[^>]+>"), "").replace("&amp;", "&").replace("&quot;", "\"").replace("File:", "").replace(Regex("""\.jpe?g$""", RegexOption.IGNORE_CASE), "").replace('_', ' ').trim().take(90)

    // ---- Troca e arquivo local ----

    /** Escolhe a próxima imagem do acervo atual, já baixada. Sem internet, usa o que já está guardado. */
    suspend fun next(): Photo? = lock.withLock {
        val c = store.now
        if (c.photoPinned.isNotEmpty()) {
            decodePhoto(c.photoPinned)?.let { p -> if (file(p) != null) { current.value = p; return@withLock p } }
        }
        val key = c.photoSource + "|" + c.photoTopic
        if (key != queueKey || queue.isEmpty()) {
            queueKey = key
            queue = ArrayDeque(runCatching { page(c.photoSource, c.photoTopic, (0..2).random().takeIf { c.photoSource !in setOf("mine", "liked", "bing", "community") } ?: 0) }.getOrDefault(emptyList()).ifEmpty { runCatching { page(c.photoSource, c.photoTopic, 0) }.getOrDefault(emptyList()) }.shuffled())
        }
        repeat(6) {
            val p = queue.removeFirstOrNull() ?: return@withLock current.value
            if (runCatching { file(p) }.getOrNull() != null) { current.value = p; return@withLock p }
        }
        current.value
    }

    fun show(p: Photo) { current.value = p }

    suspend fun file(p: Photo): File? = withContext(Dispatchers.IO) {
        if (p.full.startsWith("/")) return@withContext File(p.full).takeIf { it.exists() }
        val f = File(folder, MessageDigest.getInstance("MD5").digest(p.full.toByteArray()).joinToString("") { "%02x".format(it) } + ".jpg")
        if (!f.exists()) {
            runCatching { Http.download(p.full, f) }.onFailure { if (p.full != p.thumb) runCatching { Http.download(p.thumb, f) } }
            // Guarda as 24 mais recentes: papel de parede não pode encher a memória da TV.
            folder.listFiles().orEmpty().sortedByDescending { it.lastModified() }.drop(24).forEach { it.delete() }
        }
        f.takeIf { it.exists() && it.length() > 0 }
    }

    suspend fun bitmap(p: Photo, width: Int, height: Int): Bitmap? = file(p)?.let { f ->
        withContext(Dispatchers.IO) {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.path, o)
            if (o.outWidth <= 0) { f.takeIf { it.parentFile == folder }?.delete(); return@withContext null }
            var s = 1
            while (o.outWidth / (s * 2) >= width && o.outHeight / (s * 2) >= height) s *= 2
            BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = s; inPreferredConfig = Bitmap.Config.RGB_565.takeIf { width < 1500 } ?: Bitmap.Config.ARGB_8888 })
        }
    }

    fun encodePhoto(p: Photo) = listOf(p.id, p.title, p.author, p.license, p.thumb, p.full).joinToString("\u001f")
    fun decodePhoto(s: String): Photo? = s.split('\u001f').takeIf { it.size == 6 }?.let { Photo(it[0], it[1], it[2], it[3], it[4], it[5]) }

    fun like(p: Photo) = store.edit { c -> val e = encodePhoto(p); c.copy(photoFavorites = if (c.photoFavorites.any { it.startsWith(p.id + "\u001f") }) c.photoFavorites.filterNot { it.startsWith(p.id + "\u001f") } else c.photoFavorites + e) }
    fun pin(p: Photo) { store.edit { it.copy(photoPinned = encodePhoto(p), ambient = com.fglauncher.app.core.AmbientKind.PHOTO) }; current.value = p }

    companion object {
        /** O campo de autor do Commons às vezes traz um parágrafo inteiro; aqui fica só o nome. */
        fun credit(html: String): String {
            val s = html.replace(Regex("<br ?/?>|</(p|div|li|tr|td)>"), ". ").replace(Regex("<[^>]+>"), "").replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&nbsp;", " ").replace(Regex("\\s+"), " ").trim(' ', '.', ',')
            return s.replace(Regex("(?i)^(this|the) (photo|picture|image|video|file) (was |is )?(taken|made|created|shot|filmed)? ?by "), "").replace(Regex("(?i)^(video|photo|photograph|author|audio|image)s?( by)?: ?"), "").split(". ", " Feel free", " - ", " Audio:").first().trim(' ', '.', ',').take(48)
        }

        private val HOSTS = setOf("lemmy.world", "lemmy.ml", "sh.itjust.works", "lemmy.ca", "feddit.org", "lemmy.zip", "programming.dev", "discuss.tchncs.de", "sopuli.xyz", "beehaw.org", "aussie.zone", "slrpnk.net", "lemmy.dbzer0.com", "i.imgur.com")
        private const val LEMMY = "https://lemmy.world/api/v3"
        val suggested = listOf("earthporn@lemmy.ml", "photography@lemmy.world", "wildlifephotography@lemmy.world", "astrophotography@lemmy.world", "earthporn@lemmy.world")
        private val walls = listOf(k("Em alta") to "", k("Montanhas") to "mountains", k("Praias") to "beach", k("Mar") to "ocean", k("Florestas") to "forest", k("Cachoeiras") to "waterfall", k("Pôr do sol") to "sunset", k("Auroras") to "aurora", k("Espaço") to "space", k("Cidades à noite") to "city night", k("Animais") to "animals", k("Outono") to "autumn", k("Neve") to "snow", k("Minimalista") to "minimalism", k("Abstrato") to "abstract", k("Tons escuros") to "dark nature")
        private val nature = listOf(k("Tudo") to "", k("Montanhas") to "mountain", k("Mar") to "sea", k("Florestas") to "forest", k("Animais") to "animal", k("Cidades") to "city", k("Noite") to "night", k("Brasil") to "Brazil", k("Flores") to "flower", k("Arquitetura") to "architecture")
        private val space = listOf(k("Nebulosas") to "nebula", k("Terra") to "earth from space", k("Galáxias") to "galaxy", k("Marte") to "mars surface", k("Lua") to "moon", k("Auroras") to "aurora", k("Foguetes") to "launch")
        private val art = listOf(k("Paisagens") to "landscape", k("Mar") to "sea", k("Flores") to "flowers", k("Impressionismo") to "impressionism", k("Japão") to "japan", k("Jardins") to "garden", k("Cenas de rua") to "street")
        val sources = listOf(
            PhotoSource("bing", k("Foto do dia"), k("A do Bing, nova a cada dia"), emptyList()),
            PhotoSource("best", k("Mais votados"), k("Papéis de parede publicados e votados pelas pessoas no Wallhaven, com filtro de conteúdo adulto"), walls),
            PhotoSource("community", k("Comunidades"), k("Fotos que as pessoas publicam e votam no Lemmy, uma rede aberta parecida com o Reddit"), emptyList()),
            PhotoSource("nasa", "NASA", k("Espaço e Terra vistos pela agência"), space),
            PhotoSource("commons", "Wikimedia Commons", k("As fotografias em destaque da Wikipédia"), nature),
            PhotoSource("met", "The Met", k("Pinturas em domínio público, para o modo galeria"), art),
            PhotoSource("cleveland", "Cleveland Museum of Art", k("Obras em domínio público"), art),
            PhotoSource("liked", k("Favoritas"), k("As que você marcou com o coração"), emptyList()),
            PhotoSource("mine", k("Minhas fotos"), k("Enviadas pelo celular"), emptyList()),
        )
    }
}
