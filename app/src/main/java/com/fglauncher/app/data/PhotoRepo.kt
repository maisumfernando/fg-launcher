package com.fglauncher.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.SystemClock
import com.fglauncher.app.core.Http
import com.fglauncher.app.core.Refused
import com.fglauncher.app.core.Store
import com.fglauncher.app.core.get
import com.fglauncher.app.core.k
import com.fglauncher.app.core.list
import com.fglauncher.app.core.num
import com.fglauncher.app.core.str
import com.fglauncher.app.core.t
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonElement
import java.io.File
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.MessageDigest

/** Uma imagem de papel de parede com os créditos que a licença pede. [full] é a versão grande; [thumb], a da galeria. */
data class Photo(val id: String, val title: String, val author: String, val license: String, val thumb: String, val full: String)

/** [who] é o serviço de onde as imagens vêm: é dele que a tela fala quando elas não chegam. */
data class PhotoSource(val id: String, val name: String, val note: String, val topics: List<Pair<String, String>>, val who: String = name)

/** Uma comunidade de fotos. [id] é nome@servidor. */
data class Community(val id: String, val title: String, val people: Int)

/** O acervo respondeu, mas sem nenhuma imagem. */
class NoPictures : java.io.IOException("sem imagens")

/** A lista veio, mas nenhuma das imagens dela carregou. */
class Blank : java.io.IOException("imagens não carregam")

/** Acervos gratuitos. Nenhum pede cadastro nem chave. */
class PhotoRepo(private val app: Context, private val store: Store) {
    private val folder = File(app.cacheDir, "papeis").apply { mkdirs() }
    val mine = File(app.filesDir, "minhas-fotos").apply { mkdirs() }
    private val current = MutableStateFlow<Photo?>(null)
    val now: StateFlow<Photo?> = current
    private var queue = ArrayDeque<Photo>()
    private var queueKey = ""
    private val lock = Mutex()

    /** Por que os "Mais votados" vêm agora de outro lugar. Nulo: vêm do Wallhaven, como devem. */
    val detour = MutableStateFlow<Throwable?>(null)
    private val notes by lazy { app.getSharedPreferences("acervos", Context.MODE_PRIVATE) }

    /**
     * O Wallhaven não chega a esta TV: por meio dia, nem se tenta, e a lista já abre com as fotos da Wikipédia. A casa em que ele não responde
     * hoje costuma ser a mesma em que não vai responder amanhã, e ninguém deve pagar essa espera a cada vez.
     */
    fun leave(why: Throwable) { detour.value = why; notes.edit().putLong("wallhaven", System.currentTimeMillis() + 12 * 3_600_000L).putString("motivo", if (why is UnknownHostException) "nome" else if (why is Refused) "recusa" else "demora").apply() }
    fun comeBack() { detour.value = null; notes.edit().remove("wallhaven").remove("motivo").apply() }
    private fun resting(): Boolean {
        if (System.currentTimeMillis() >= notes.getLong("wallhaven", 0L)) return false
        if (detour.value == null) detour.value = if (notes.getString("motivo", "") == "nome") UnknownHostException("wallhaven.cc") else SocketTimeoutException()
        return true
    }

    /**
     * Uma página de um acervo. A espera tem fim: poucos segundos para a primeira, que é a que deixa a tela girando, e um pouco mais para as
     * seguintes. O The Met pede as obras uma por uma e ganha mais tempo.
     */
    suspend fun page(source: String, topic: String, page: Int): List<Photo> = (if (source == "mine" || source == "liked") ask(source, topic, page) else Http.within(if (source == "met") 20_000 else if (page == 0) 12_000 else 18_000) { ask(source, topic, page) }).let { l -> if (source == "mine" || source == "liked") l else l.filterNot { rude(it.title) || rude(it.author) } }

    private suspend fun ask(source: String, topic: String, page: Int): List<Photo> = when (source) {
        "best" -> best(topic, page)
        "bing" -> bing(page)
        "community" -> community(topic.ifEmpty { suggested.first() }, page)
        "commons" -> commons(topic, page)
        "lands" -> commons(topic.ifEmpty { "landscape" }, page)
        "nasa" -> nasa(topic.ifEmpty { "nebula" }, page)
        "met" -> met(topic.ifEmpty { "landscape" }, page)
        "cleveland" -> cleveland(topic.ifEmpty { "landscape" }, page)
        "mine" -> mine.listFiles().orEmpty().sortedByDescending { it.lastModified() }.map { Photo(it.path, it.nameWithoutExtension, "", "", it.path, it.path) }
        "liked" -> store.now.photoFavorites.map { it.split('\u001f') }.filter { it.size == 6 }.map { Photo(it[0], it[1], it[2], it[3], it[4], it[5]) }
        else -> emptyList()
    }

    // ---- Acervos ----

    /** Com muita gente buscando, a Wikipédia responde "ocupada" com cara de resposta certa. Vale esperar um pouco antes de desistir. */
    private suspend fun wiki(url: String): JsonElement {
        for (rest in listOf(0L, 1_500L, 4_000L)) { delay(rest); val j = Http.json(url); if (j["error"] == null) return j }
        throw Refused(429, url)
    }

    private val members = java.util.concurrent.ConcurrentHashMap<String, List<String>>()

    /** As fotos das categorias prontas da Wikipédia, as mais novas primeiro. É uma lista curta de números, pedida uma vez só. */
    private suspend fun members(topic: String): List<String> = members[topic] ?: ready.getValue(topic).split('|').map { c ->
        wiki("$WIKI&list=categorymembers&cmtitle=${Http.enc("Category:Featured pictures of $c")}&cmtype=file&cmprop=ids&cmlimit=500&cmsort=timestamp&cmdir=desc")["query"]["categorymembers"].list.mapNotNull { it["pageid"].str }
    }.let { all -> (0 until (all.maxOfOrNull { it.size } ?: 0)).flatMap { i -> all.mapNotNull { it.getOrNull(i) } }.distinct() }.also { if (it.isNotEmpty()) members[topic] = it }

    /** Fotos em destaque da Wikipédia. Os temas da tela têm categoria pronta; um assunto digitado passa pela busca. */
    private suspend fun commons(topic: String, page: Int): List<Photo> {
        if (topic in ready) return pictures(members(topic).drop(page * 40).take(40))
        val j = wiki(WIKI + INFO + "&generator=search&gsrnamespace=6&gsrlimit=30&gsroffset=${page * 30}&gsrsearch=${Http.enc("incategory:\"Featured pictures on Wikimedia Commons\" filemime:jpeg filew:>3000 $topic")}")
        return (j["query"]["pages"] as? kotlinx.serialization.json.JsonObject)?.values.orEmpty().mapNotNull(::picture)
    }

    /** As finalistas da Foto do Ano, que a comunidade da Wikipédia elege com milhares de votos: dois anos por página, do mais novo ao mais antigo. */
    private suspend fun yearly(page: Int): List<Photo> {
        val last = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR) - 1
        val years = (last downTo 2008).drop(page * 2).take(2)
        val ids = coroutineScope { years.map { y -> async { members["ano $y"] ?: wiki("$WIKI&list=categorymembers&cmtitle=${Http.enc("Category:Pictures of the Year/$y (finalist)")}&cmtype=file&cmprop=ids&cmlimit=100")["query"]["categorymembers"].list.mapNotNull { it["pageid"].str }.also { if (it.isNotEmpty()) members["ano $y"] = it } } }.awaitAll() }
        return coroutineScope { ids.flatten().distinct().chunked(50).map { few -> async { pictures(few) } }.awaitAll() }.flatten()
    }

    private suspend fun pictures(ids: List<String>): List<Photo> {
        if (ids.isEmpty()) return emptyList()
        val found = (wiki(WIKI + INFO + "&pageids=${ids.joinToString("%7C")}")["query"]["pages"] as? kotlinx.serialization.json.JsonObject)?.values.orEmpty()
        return ids.mapNotNull { id -> found.firstOrNull { it["pageid"].str == id } }.mapNotNull(::picture)
    }

    /** Uma foto da Wikipédia que serve de papel de parede: grande, deitada e em JPEG. */
    private fun picture(p: JsonElement): Photo? {
        val i = p["imageinfo"][0]
        val w = i["width"].num ?: 0.0
        val h = i["height"].num ?: 1.0
        if (w < 2560 || w / h !in 1.3..2.4 || i["mime"].str != "image/jpeg") return null
        val thumb = i["thumburl"].str ?: return null
        val meta = i["extmetadata"]
        return Photo("c" + p["pageid"].str, clean(meta["ObjectName"]["value"].str ?: p["title"].str.orEmpty()), credit(meta["Artist"]["value"].str.orEmpty()), meta["LicenseShortName"]["value"].str.orEmpty(), thumb, if (w >= 3840) thumb.replace(Regex("""/\d+px-"""), "/3840px-") else i["url"].str ?: thumb)
    }

    /** A NASA guarda cada imagem em vários tamanhos, e nem todas têm todos. Fica o maior que não pesa demais, e as pequenas para uma TV ficam de fora. */
    private suspend fun nasa(topic: String, page: Int) = Http.json("https://images-api.nasa.gov/search?q=${Http.enc(topic)}&media_type=image&page_size=100&page=${page + 1}")["collection"]["items"].list.mapNotNull { r ->
        val d = r["data"][0]
        fun url(l: JsonElement) = l["href"].str.orEmpty().replace("http://", "https://").replace(" ", "%20")
        val sizes = r["links"].list.filter { l -> url(l).let { it.endsWith(".jpg", true) || it.endsWith(".png", true) } }
        val best = sizes.filter { (it["size"].num ?: 0.0) in 1.0..12_000_000.0 }.maxByOrNull { it["width"].num ?: 0.0 } ?: return@mapNotNull null
        val w = best["width"].num ?: 0.0
        if (w < 1280 || w / (best["height"].num ?: (w / 1.6)) !in 1.2..2.6) return@mapNotNull null
        val thumb = sizes.filter { (it["width"].num ?: 0.0) >= 480 }.minByOrNull { it["width"].num ?: 0.0 } ?: best
        Photo("n" + d["nasa_id"].str, d["title"].str.orEmpty(), d["photographer"].str ?: "NASA", "NASA", url(thumb), url(best))
    }

    private var metIds: Pair<String, List<String>>? = null

    private suspend fun met(topic: String, page: Int): List<Photo> {
        val base = "https://collectionapi.metmuseum.org/public/collection/v1"
        val ask = "${base}.1/search?hasImages=true&medium=Paintings&limit=400&q=${Http.enc(topic)}"
        val ids = metIds?.takeIf { it.first == topic }?.second
            // Depois de muitos pedidos seguidos, o museu recusa por uns segundos.
            ?: (try { Http.json(ask) } catch (e: Refused) { if (e.code != 403 && e.code != 429) throw e; delay(4_000); Http.json(ask) })["objectIDs"].list.mapNotNull { it.str }.take(400).shuffled().also { metIds = topic to it }
        // Cada obra é um pedido, e nem todas têm imagem livre. De três em três, a tela enche sem demorar; mais que isso, o museu recusa.
        return ids.drop(page * 12).take(12).chunked(3).flatMap { few -> coroutineScope { few.map { id -> async { work(base, id) } }.awaitAll() } }.filterNotNull()
    }

    private suspend fun work(base: String, id: String): Photo? = try {
        val o = Http.json("$base/objects/$id")
        o["primaryImage"].str?.takeIf { it.isNotBlank() }?.let { full ->
            Photo("m$id", o["title"].str.orEmpty(), listOfNotNull(o["artistDisplayName"].str, o["objectDate"].str).filter { it.isNotBlank() }.joinToString(", "), "The Met", o["primaryImageSmall"].str ?: full, full)
        }
    } catch (e: CancellationException) { throw e } catch (e: Exception) { null }

    private suspend fun cleveland(topic: String, page: Int) = Http.json("https://openaccess-api.clevelandart.org/api/artworks/?q=${Http.enc(topic)}&type=Painting&has_image=1&cc0=1&limit=40&skip=${page * 40}&fields=id,title,creators,creation_date,images")["data"].list.mapNotNull { r ->
        val web = r["images"]["web"]
        val ratio = (web["width"].num ?: 1.0) / (web["height"].num ?: 1.0)
        if (ratio !in 1.1..2.6) return@mapNotNull null
        val thumb = web["url"].str ?: return@mapNotNull null
        Photo("v" + r["id"].str, r["title"].str.orEmpty(), listOfNotNull(r["creators"][0]["description"].str?.substringBefore(" ("), r["creation_date"].str).filter { it.isNotBlank() }.joinToString(", "), "Cleveland Museum of Art", thumb, r["images"]["print"]["url"].str ?: thumb)
    }

    /**
     * Os mais votados. O Wallhaven tem quatro segundos e meio para responder. A Wikipédia começa a ser perguntada antes disso, para a troca não
     * custar outra espera, e entra no lugar dele com as fotos do ano, que também são as mais votadas. A tela diz de quem são e por quê.
     */
    private suspend fun best(topic: String, page: Int): List<Photo> = coroutineScope {
        if (page > 0) return@coroutineScope if (detour.value == null) wallhaven(topic, page) else voted(topic, page)
        if (resting()) return@coroutineScope voted(topic, 0)
        val gone = CompletableDeferred<Unit>()
        val spare = async { withTimeoutOrNull(1_800) { gone.await() }; runCatching { voted(topic, 0) } }
        val why: Throwable = try {
            val got = Http.within(4_500) { wallhaven(topic, 0) }
            if (got.isNotEmpty()) { detour.value = null; spare.cancel(); return@coroutineScope got }
            NoPictures()
        } catch (e: CancellationException) { throw e } catch (e: Exception) { e }
        gone.complete(Unit)
        val got = spare.await().getOrElse { if (it is CancellationException) throw it; throw why }
        if (got.isEmpty()) throw why
        if (why is NoPictures) detour.value = why else leave(why)
        got
    }

    /** As fotos mais votadas da Wikipédia: sem tema, as finalistas da Foto do Ano; com tema, as que ganharam o selo de destaque. */
    private suspend fun voted(topic: String, page: Int): List<Photo> = if (topic.isEmpty()) yearly(page) else commons(topic, page).ifEmpty { if (page == 0) commons("landscape", 0) else emptyList() }

    /** Wallhaven: os papéis de parede mais bem votados, só os próprios para todos, em 16:9 e a partir de 1440 linhas. */
    private suspend fun wallhaven(topic: String, page: Int): List<Photo> {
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
            // O próprio Bing diz quais podem ser baixadas como papel de parede.
            if (r["wp"].str == "false") return@mapNotNull null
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
        // As medidas são as da miniatura, e dizem só o formato. As fotos em pé saem, e as que não trazem medida vão para o fim da lista.
        val wide = r["image_details"]["width"].num; val tall = r["image_details"]["height"].num
        if (wide != null && tall != null && wide / tall !in 1.25..2.6) return@mapNotNull null
        (if (wide == null || tall == null) 1 else 0) to Photo("l" + p["id"].str, clean(p["name"].str.orEmpty()).replace(Regex("""\s*[\[(](OC|\d{3,5} ?[x×] ?\d{3,5}|\d+ ?MP)[])]""", RegexOption.IGNORE_CASE), ""), r["creator"]["name"].str.orEmpty(), "Lemmy, $id", p["thumbnail_url"].str?.takeIf(::known) ?: full, full)
    }.sortedBy { it.first }.map { it.second }

    /** Numa comunidade, qualquer pessoa publica qualquer endereço. Só valem imagens guardadas nos servidores conhecidos da rede, sempre por HTTPS. */
    private fun known(url: String) = url.startsWith("https://") && url.removePrefix("https://").substringBefore('/').lowercase().let { h -> h in HOSTS }

    /** Procura comunidades pelo nome. Aceita o jeito do Reddit, com "r/" na frente. */
    suspend fun communities(words: String): List<Community> {
        val q = words.trim().removePrefix("/").replace(Regex("^(r|c)/", RegexOption.IGNORE_CASE), "").removePrefix("!")
        return Http.json("$LEMMY/search?q=${Http.enc(q)}&type_=Communities&limit=30&sort=TopAll&listing_type=All")["communities"].list.mapNotNull { r ->
            val c = r["community"]
            if (c["nsfw"].str == "true" || c["removed"].str == "true" || rude(c["name"].str.orEmpty()) || rude(c["title"].str.orEmpty()) || (r["counts"]["posts"].num ?: 0.0) < 10) return@mapNotNull null
            val home = c["actor_id"].str?.substringAfter("://")?.substringBefore('/') ?: return@mapNotNull null
            Community(c["name"].str.orEmpty() + "@" + home, c["title"].str.orEmpty(), r["counts"]["subscribers"].num?.toInt() ?: 0)
        }.sortedByDescending { it.people }
    }

    private fun clean(html: String) = html.replace(Regex("<[^>]+>"), "").replace("&amp;", "&").replace("&quot;", "\"").replace("File:", "").replace(Regex("""\.jpe?g$""", RegexOption.IGNORE_CASE), "").replace('_', ' ').trim().take(90)

    // ---- Troca e arquivo local ----

    /**
     * As paisagens que acompanham o aplicativo, as mesmas do modo desktop: todas de licença livre, com o autor. São o que se vê na primeira vez que o
     * launcher abre e enquanto não há internet.
     */
    private val own by lazy {
        runCatching { app.assets.open("paisagens/lista.json").bufferedReader().use { com.fglauncher.app.core.Store.json.decodeFromString(kotlinx.serialization.builtins.ListSerializer(com.fglauncher.app.desk.Picture.serializer()), it.readText()) } }.getOrDefault(emptyList())
            .sortedByDescending { it.id == FIRST }.map { Photo("p" + it.id, t(it.name) + ", " + t(it.place), it.author, it.license, OWN + "mini/" + it.id + ".webp", OWN + it.id + ".webp") }
    }
    /** A foto na tela é das que vieram com o aplicativo, e não do acervo escolhido. */
    val lent: Boolean get() = current.value?.full?.startsWith(OWN) == true

    /** O acervo que se reveza agora, e a partir de quando pedir outra lista. */
    private var pool = emptyList<Photo>()
    private var due = 0L; private var misses = 0
    private var fetched = -FRESH
    /** A internet voltou: vale pedir de novo já. */
    fun stir() { if (misses > 0 || pool.firstOrNull()?.full?.startsWith(OWN) == true) { due = 0; misses = 0; if (ahead?.second?.full?.startsWith(OWN) == true) ahead = null } }
    private fun now() = SystemClock.elapsedRealtime()

    private suspend fun fill(c: com.fglauncher.app.core.Config) {
        val key = c.photoSource + "|" + c.photoTopic; val mine = c.photoSource in setOf("mine", "liked"); val quick = c.photoTurn in 1 until 300
        if (key != queueKey) {
            pool = emptyList(); queue.clear(); queueKey = key; due = 0; misses = 0
            // Ao ligar a TV, a internet costuma chegar depois do launcher. As fotos da última vez já estão aqui, e a lista delas vale por um dia.
            if (!mine && notes.getString("lista", "") == key) {
                val (here, away) = notes.getString("fotos", "").orEmpty().split('\u001e').mapNotNull(::decodePhoto).partition(::kept); val age = System.currentTimeMillis() - notes.getLong("listaDe", 0L)
                if (here.isNotEmpty()) { pool = here + away; queue = ArrayDeque(here.shuffled() + away.shuffled()); due = now() + if (age in 0 until lasts(c.photoSource)) lasts(c.photoSource) - age else AGAIN; return }
            }
        }
        if (queue.isNotEmpty() && now() < due) return
        if (pool.isEmpty() || now() >= due || mine || c.photoSource != "bing" && !quick) {
            suspend fun leaf(n: Int) = runCatching { page(c.photoSource, c.photoTopic, n) }.getOrDefault(emptyList())
            val new = when (c.photoSource) {
                "bing" -> (leaf(0) + leaf(1)).distinctBy { it.id }
                "mine", "liked", "community" -> leaf(0)
                else -> leaf((0..2).random()).ifEmpty { leaf(0) }
                // Trocando a toda hora, a lista não passa do que cabe guardado: senão, a mesma foto seria baixada de novo a cada volta.
            }.let { l -> if (quick && !mine) l.shuffled().take(if (wide in 1..1920) 30 else 18) else l }
            // Sem internet, ou com o acervo mudo, as que já se conhecem continuam se revezando. Quem não tem nenhuma vê as que vieram com o aplicativo.
            if (new.isNotEmpty()) { pool = new; due = now() + lasts(c.photoSource); misses = 0 } else { if (pool.isEmpty() && !mine) pool = own; due = now() + minOf(AGAIN shl misses.coerceAtMost(5), 600_000L); misses++ }
            if (new.isNotEmpty() && !mine) notes.edit().putString("lista", key).putLong("listaDe", System.currentTimeMillis()).putString("fotos", new.take(40).joinToString("\u001e", transform = ::encodePhoto)).apply()
        }
        val on = current.value?.id; queue = ArrayDeque(pool.shuffled().sortedBy { it.id == on })
    }
    /** As do Bing mudam uma vez por dia; os outros acervos quase não mudam. */
    private fun lasts(source: String) = if (source == "bing") 6 * 3_600_000L else 24 * 3_600_000L

    /** A próxima da fila que pode aparecer já. Numa troca de poucos minutos, só de vez em quando se baixa uma nova: as outras vezes são das que já estão na TV. */
    private suspend fun pull(c: com.fglauncher.app.core.Config, turn: Int): Photo? {
        fill(c)
        val rare = turn in 1 until 300 && now() - fetched < FRESH
        if (rare) { val here = queue.filter { kept(it) }; if (here.isNotEmpty() || pool.count(::kept) >= FEW) { val p = here.firstOrNull() ?: pool.filter { kept(it) && it.id != current.value?.id }.randomOrNull(); if (p != null) { queue.remove(p); file(p); return p } } }
        repeat(6) { val p = queue.removeFirstOrNull() ?: return null; if (!kept(p)) fetched = now(); if (runCatching { file(p) }.getOrNull() != null) return p }
        return null
    }

    private var ahead: Pair<String, Photo>? = null
    private fun sign(c: com.fglauncher.app.core.Config) = c.photoSource + "|" + c.photoTopic + "|" + c.photoPinned
    /** Deixa a próxima já na TV. */
    suspend fun ready(turn: Int): Unit = lock.withLock { val c = store.now; if (c.photoPinned.isEmpty() && ahead?.first != sign(c)) pull(c, turn)?.let { ahead = sign(c) to it } }

    /** Escolhe a próxima imagem do acervo atual, já baixada. Sem internet, usa o que já está guardado. [turn] é de quantos em quantos segundos elas trocam. */
    suspend fun next(turn: Int = 0): Photo? = lock.withLock {
        val c = store.now
        if (c.photoPinned.isNotEmpty()) {
            decodePhoto(c.photoPinned)?.let { p -> if (file(p) != null) { current.value = p; return@withLock p } }
        }
        // Na primeira vez que o launcher abre, a primeira foto não espera pela internet: é uma das que vieram com ele, e a seguinte já é do acervo.
        if (current.value == null && c.photoPinned.isEmpty() && turn in 1 until 300 && c.photoSource !in setOf("mine", "liked") && notes.getString("lista", "") != c.photoSource + "|" + c.photoTopic) own.firstOrNull()?.let { p -> if (file(p) != null) { current.value = p; return@withLock p } }
        val p = ahead?.takeIf { it.first == sign(c) }?.second?.takeIf { file(it) != null } ?: pull(c, turn); ahead = null
        if (p != null) current.value = p
        current.value
    }

    fun show(p: Photo) { current.value = p }

    /** A largura em que a tela inteira é desenhada nesta TV. */
    @Volatile var wide = 0
    /** O endereço do tamanho que a TV usa: numa tela Full HD, uma foto de 4K custava muito mais internet e tempo para abrir, e era reduzida em seguida. */
    private fun url(p: Photo) = fit(p, wide)
    private fun place(p: Photo) = File(folder, MessageDigest.getInstance("MD5").digest(url(p).toByteArray()).joinToString("") { "%02x".format(it) } + ".jpg")
    private fun kept(p: Photo) = if (p.full.startsWith(OWN)) true else if (p.full.startsWith("/")) File(p.full).exists() else place(p).let { it.exists() && it.length() > 0 }

    suspend fun file(p: Photo): File? = withContext(Dispatchers.IO) {
        if (p.full.startsWith("/")) return@withContext File(p.full).takeIf { it.exists() }
        val f = place(p)
        if (p.full.startsWith(OWN)) { if (f.length() == 0L) runCatching { val new = File(f.path + ".parte"); app.assets.open(p.full.removePrefix("file:///android_asset/")).use { i -> new.outputStream().use(i::copyTo) }; new.renameTo(f) }; return@withContext f.takeIf { it.length() > 0 } }
        // A que está em uso conta como recente, e não é apagada para dar lugar a outra.
        if (f.exists()) f.setLastModified(System.currentTimeMillis()) else {
            runCatching { Http.download(url(p), f) }.onFailure { if (p.full != p.thumb) runCatching { Http.download(p.thumb, f) } }
            // Guarda as mais recentes, até quarenta ou cem megabytes: papel de parede não pode encher a memória da TV.
            var sum = 0L; folder.listFiles().orEmpty().sortedByDescending { it.lastModified() }.forEachIndexed { i, x -> sum += x.length(); if (i > 0 && (i >= 40 || sum > 100_000_000L)) x.delete() }
        }
        f.takeIf { it.exists() && it.length() > 0 }
    }

    suspend fun bitmap(p: Photo, width: Int, height: Int, room: kotlinx.coroutines.CoroutineDispatcher = Dispatchers.IO): Bitmap? = file(p)?.let { f ->
        withContext(room) {
            com.fglauncher.app.system.Diary.mark("foto aberta"); val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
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
        /** Onde moram as paisagens do aplicativo, e a que abre: um lago calmo, em que a letra se lê bem. */
        private const val OWN = "file:///android_asset/paisagens/"
        private const val FIRST = "kungsleden"

        private val step = Regex("""/\d+px-""")
        /** O endereço da foto no tamanho que esta tela usa. Os da Wikipédia só existem em larguras certas, e 1920 é uma delas. */
        fun fit(p: Photo, wide: Int): String = when {
            wide !in 1..1920 -> p.full
            p.full.startsWith("https://www.bing.com/") && p.full.endsWith("_UHD.jpg") -> p.full.removeSuffix("_UHD.jpg") + "_1920x1080.jpg"
            p.full.startsWith("https://upload.wikimedia.org/") && step.containsMatchIn(p.thumb) -> p.thumb.replace(step, "/1920px-")
            else -> p.full
        }

        /** Numa troca de poucos minutos, de quanto em quanto tempo entra uma foto que ainda não está na TV; e quantas bastam para se revezarem. */
        private const val FRESH = 240_000L
        /** Sem a lista nova na mão, daqui a quanto pedi-la outra vez; a cada recusa, o dobro. */
        private const val AGAIN = 20_000L
        private const val FEW = 6

        /** O campo de autor do Commons às vezes traz um parágrafo inteiro; aqui fica só o nome. */
        fun credit(html: String): String {
            val s = html.replace(Regex("<br ?/?>|</(p|div|li|tr|td)>"), ". ").replace(Regex("<[^>]+>"), "").replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&nbsp;", " ").replace(Regex("\\s+"), " ").trim(' ', '.', ',')
            return s.replace(Regex("(?i)^(this|the) (photo|picture|image|video|file) (was |is )?(taken|made|created|shot|filmed)? ?by "), "").replace(Regex("(?i)^(video|photo|photograph|author|audio|image)s?( by)?: ?"), "").split(". ", " Feel free", " - ", " Audio:").first().trim(' ', '.', ',').take(48)
        }

        private val HOSTS = setOf("lemmy.world", "lemmy.ml", "sh.itjust.works", "lemmy.ca", "feddit.org", "lemmy.zip", "programming.dev", "discuss.tchncs.de", "sopuli.xyz", "beehaw.org", "aussie.zone", "slrpnk.net", "lemmy.dbzer0.com", "i.imgur.com")
        private const val LEMMY = "https://lemmy.world/api/v3"
        val suggested = listOf("photography@lemmy.world", "travelphotography@lemmy.world", "wildlifephotography@lemmy.world", "astrophotography@lemmy.world")
        private val called = mapOf("photography" to k("Fotografia"), "travelphotography" to k("Viagens"), "wildlifephotography" to k("Vida selvagem"), "astrophotography" to k("Céu noturno"))

        /** O tema tem categoria pronta: não depende da busca da Wikipédia. */
        internal fun steady(topic: String) = topic in ready

        /** O nome de uma comunidade na tela. As sugeridas têm nome no idioma da TV. */
        fun label(community: String) = community.substringBefore('@').let { n -> called[n]?.takeIf { community in suggested }?.let { t(it) } ?: n }

        /** Há comunidades de fotos com um palavrão no nome. São fotos comuns, mas a palavra não aparece na TV da família. */
        fun rude(name: String) = name.contains("porn", ignoreCase = true)

        /** Por que as imagens de [who] não vieram, numa frase que serve para a pessoa decidir o que fazer. */
        fun why(e: Throwable?, who: String): String = when {
            e is NoPictures -> t("{0} não tem imagens deste tema agora.", who)
            e is Blank -> t("As imagens deste acervo ({0}) não chegaram a esta TV.", who)
            e is UnknownHostException -> t("A rede da TV não achou o endereço deste acervo ({0}). Um filtro de internet ou o provedor pode estar bloqueando.", who)
            e is SocketTimeoutException -> t("{0} demorou demais para responder.", who)
            e is Refused && e.code == 429 -> t("{0} está com pedidos demais agora. Espere um pouco e tente de novo.", who)
            e is Refused && e.code in setOf(401, 403, 451) -> t("{0} recusou o pedido desta rede (código {1}).", who, e.code)
            e is Refused -> t("{0} está com defeito agora (código {1}).", who, e.code)
            else -> t("Não deu para falar com este acervo ({0}).", who)
        }
        private val walls = listOf(k("Em alta") to "", k("Montanhas") to "mountains", k("Praias") to "beach", k("Mar") to "ocean", k("Florestas") to "forest", k("Cachoeiras") to "waterfall", k("Pôr do sol") to "sunset", k("Auroras") to "aurora", k("Espaço") to "space", k("Cidades à noite") to "city night", k("Animais") to "animals", k("Outono") to "autumn", k("Neve") to "snow", k("Minimalista") to "minimalism", k("Abstrato") to "abstract", k("Tons escuros") to "dark nature")
        private const val WIKI = "https://commons.wikimedia.org/w/api.php?action=query&format=json"
        private const val INFO = "&prop=imageinfo&iiprop=url%7Cextmetadata%7Csize%7Cmime&iiextmetadatafilter=ObjectName%7CArtist%7CLicenseShortName&iiurlwidth=500"

        /** Os temas com categoria pronta na Wikipédia ("Featured pictures of ..."). Vários nomes juntos entram intercalados. */
        private val ready = mapOf(
            "" to "landscapes|birds in flight|lakes|bridges|flowers|cityscapes", "landscape" to "landscapes",
            "beach" to "beaches", "waterfall" to "waterfalls", "lake" to "lakes", "sunset" to "sunsets", "sunrise" to "sunrises", "snow" to "snow", "volcano" to "volcanoes", "lighthouse" to "lighthouses", "castle" to "castles", "bridge" to "bridges",
            "mountain" to "mountains", "sea" to "coasts", "forest" to "forests", "animal" to "animals in Brazil|animals in Namibia|animals in Tanzania|birds in flight", "city" to "cityscapes", "night" to "twilights",
            "Brazil" to "Brazil by User:Wilfredor|São Paulo|Mato Grosso|animals in Brazil", "flower" to "flowers", "architecture" to "palaces|architecture|castles",
        )
        private val lands = listOf(k("Tudo") to "", k("Praias") to "beach", k("Cachoeiras") to "waterfall", k("Lagos") to "lake", k("Pôr do sol") to "sunset", k("Amanhecer") to "sunrise", k("Neve") to "snow", k("Vulcões") to "volcano", k("Faróis") to "lighthouse", k("Castelos") to "castle", k("Pontes") to "bridge")
        private val nature = listOf(k("Tudo") to "", k("Montanhas") to "mountain", k("Mar") to "sea", k("Florestas") to "forest", k("Animais") to "animal", k("Cidades") to "city", k("Noite") to "night", k("Brasil") to "Brazil", k("Flores") to "flower", k("Arquitetura") to "architecture")
        private val space = listOf(k("Nebulosas") to "nebula", k("Terra") to "earth from space", k("Galáxias") to "galaxy", k("Marte") to "mars surface", k("Lua") to "moon", k("Auroras") to "aurora", k("Foguetes") to "launch")
        private val art = listOf(k("Paisagens") to "landscape", k("Mar") to "sea", k("Flores") to "flowers", k("Impressionismo") to "impressionism", k("Japão") to "japan", k("Jardins") to "garden", k("Cenas de rua") to "city")
        val sources = listOf(
            PhotoSource("bing", k("Foto do dia"), k("A do Bing, nova a cada dia"), emptyList(), "Bing"),
            PhotoSource("lands", k("Paisagens"), k("Fotos em destaque da Wikipédia, com o autor e a licença de cada uma"), lands, "Wikimedia Commons"),
            PhotoSource("best", k("Mais votados"), k("Os papéis de parede mais votados do ano no Wallhaven, um site aberto onde as pessoas publicam e votam"), walls, "Wallhaven"),
            PhotoSource("community", k("Comunidades"), k("Fotos que as pessoas publicam e votam no Lemmy, uma rede aberta parecida com o Reddit"), emptyList(), "Lemmy"),
            PhotoSource("nasa", "NASA", k("Espaço e Terra vistos pela agência"), space),
            PhotoSource("commons", "Wikimedia Commons", k("As fotografias em destaque da Wikipédia"), nature),
            PhotoSource("met", "The Met", k("Pinturas em domínio público, para o modo galeria"), art),
            PhotoSource("cleveland", "Cleveland Museum of Art", k("Obras em domínio público"), art),
            PhotoSource("liked", k("Favoritas"), k("As que você marcou com o coração"), emptyList()),
            PhotoSource("mine", k("Minhas fotos"), k("Enviadas pelo celular"), emptyList()),
        )
    }
}
