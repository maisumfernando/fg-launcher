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

data class PhotoSource(val id: String, val name: String, val note: String, val topics: List<Pair<String, String>>, val needsKey: Boolean = false)

/** Acervos gratuitos. Os cinco primeiros não pedem cadastro; os dois últimos usam a chave gratuita da própria pessoa. */
class PhotoRepo(private val app: Context, private val store: Store) {
    private val folder = File(app.cacheDir, "papeis").apply { mkdirs() }
    val mine = File(app.filesDir, "minhas-fotos").apply { mkdirs() }
    private val current = MutableStateFlow<Photo?>(null)
    val now: StateFlow<Photo?> = current
    private var queue = ArrayDeque<Photo>()
    private var queueKey = ""
    private val lock = Mutex()

    suspend fun page(source: String, topic: String, page: Int): List<Photo> = when (source) {
        "commons" -> commons(topic, page)
        "nasa" -> nasa(topic.ifEmpty { "nebula" }, page)
        "met" -> met(topic.ifEmpty { "landscape" }, page)
        "cleveland" -> cleveland(topic.ifEmpty { "landscape" }, page)
        "picsum" -> picsum(page)
        "pexels" -> pexels(topic.ifEmpty { "landscape" }, page)
        "unsplash" -> unsplash(topic.ifEmpty { "landscape" }, page)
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

    private suspend fun picsum(page: Int) = Http.json("https://picsum.photos/v2/list?page=${page + 1}&limit=40").list.mapNotNull { r ->
        val id = r["id"].str ?: return@mapNotNull null
        if ((r["width"].num ?: 0.0) < (r["height"].num ?: 0.0) * 1.2) return@mapNotNull null
        Photo("p$id", "", r["author"].str.orEmpty(), "Unsplash / Lorem Picsum", "https://picsum.photos/id/$id/480/270", "https://picsum.photos/id/$id/3840/2160")
    }

    private suspend fun pexels(topic: String, page: Int) = Http.json("https://api.pexels.com/v1/search?query=${Http.enc(topic)}&orientation=landscape&size=large&per_page=40&page=${page + 1}", mapOf("Authorization" to store.now.keyPexels))["photos"].list.mapNotNull { r ->
        val o = r["src"]["original"].str ?: return@mapNotNull null
        Photo("x" + r["id"].str, r["alt"].str.orEmpty(), r["photographer"].str.orEmpty(), "Pexels", "$o?auto=compress&w=480", "$o?auto=compress&w=3840")
    }

    private suspend fun unsplash(topic: String, page: Int) = Http.json("https://api.unsplash.com/search/photos?query=${Http.enc(topic)}&orientation=landscape&per_page=30&page=${page + 1}", mapOf("Authorization" to "Client-ID ${store.now.keyUnsplash}"))["results"].list.mapNotNull { r ->
        val raw = r["urls"]["raw"].str ?: return@mapNotNull null
        Photo("u" + r["id"].str, r["description"].str ?: r["alt_description"].str.orEmpty(), r["user"]["name"].str.orEmpty(), "Unsplash", "$raw&w=480&q=70", "$raw&w=3840&q=85")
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
            queue = ArrayDeque(runCatching { page(c.photoSource, c.photoTopic, (0..2).random().takeIf { c.photoSource !in setOf("mine", "liked") } ?: 0) }.getOrDefault(emptyList()).ifEmpty { runCatching { page(c.photoSource, c.photoTopic, 0) }.getOrDefault(emptyList()) }.shuffled())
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

        private val nature = listOf(k("Tudo") to "", k("Montanhas") to "mountain", k("Mar") to "sea", k("Florestas") to "forest", k("Animais") to "animal", k("Cidades") to "city", k("Noite") to "night", k("Brasil") to "Brazil", k("Flores") to "flower", k("Arquitetura") to "architecture")
        private val space = listOf(k("Nebulosas") to "nebula", k("Terra") to "earth from space", k("Galáxias") to "galaxy", k("Marte") to "mars surface", k("Lua") to "moon", k("Auroras") to "aurora", k("Foguetes") to "launch")
        private val art = listOf(k("Paisagens") to "landscape", k("Mar") to "sea", k("Flores") to "flowers", k("Impressionismo") to "impressionism", k("Japão") to "japan", k("Jardins") to "garden", k("Cenas de rua") to "street")
        val sources = listOf(
            PhotoSource("commons", "Wikimedia Commons", k("As fotografias em destaque da Wikipédia"), nature),
            PhotoSource("nasa", "NASA", k("Espaço e Terra vistos pela agência"), space),
            PhotoSource("met", "The Met", k("Pinturas em domínio público, para o modo galeria"), art),
            PhotoSource("cleveland", "Cleveland Museum of Art", k("Obras em domínio público"), art),
            PhotoSource("picsum", "Lorem Picsum", k("Fotos do Unsplash, sem cadastro"), listOf(k("Tudo") to "")),
            PhotoSource("pexels", "Pexels", k("Com a sua chave gratuita"), nature, needsKey = true),
            PhotoSource("unsplash", "Unsplash", k("Com a sua chave gratuita"), nature, needsKey = true),
            PhotoSource("liked", k("Favoritas"), k("As que você marcou com o coração"), emptyList()),
            PhotoSource("mine", k("Minhas fotos"), k("Enviadas pelo celular"), emptyList()),
        )
    }
}
