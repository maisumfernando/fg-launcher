package com.fglauncher.app.iptv

import android.content.Context
import android.util.Xml
import com.fglauncher.app.core.Http
import com.fglauncher.app.core.Playlist
import com.fglauncher.app.core.Store
import com.fglauncher.app.core.k
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.UUID
import java.util.zip.GZIPInputStream

class Show(val title: String, val text: String, val start: Long, val end: Long)

/** As listas de canais da pessoa. O launcher não traz nem indica nenhuma lista: só organiza e toca a que ela adicionar. */
class IptvRepo(private val app: Context, private val store: Store) {
    private val folder = File(app.filesDir, "listas").apply { mkdirs() }
    private val state = MutableStateFlow<Map<String, List<Channel>>>(emptyMap())
    val channels: StateFlow<Map<String, List<Channel>>> = state
    private val guideState = MutableStateFlow<Map<String, List<Show>>>(emptyMap())
    val guide: StateFlow<Map<String, List<Show>>> = guideState

    suspend fun add(name: String, url: String): String? = runCatching {
        val id = UUID.randomUUID().toString().take(8)
        val parsed = fetch(id, url.trim())
        if (parsed.channels.isEmpty()) { file(id).delete(); return k("O endereço abriu, mas não há canais nele. Confira se é um link M3U.") }
        state.value += id to parsed.channels
        store.edit { it.copy(playlists = it.playlists + Playlist(id, name.ifBlank { hostOf(url) }, url.trim(), parsed.guide.orEmpty(), updated = System.currentTimeMillis())) }
        null
    }.getOrElse { k("Não consegui baixar a lista. Confira o endereço e a internet.") }

    suspend fun refresh(p: Playlist): Boolean = runCatching {
        val parsed = fetch(p.id, p.url)
        if (parsed.channels.isEmpty()) return false
        state.value += p.id to parsed.channels
        store.edit { c -> c.copy(playlists = c.playlists.map { if (it.id == p.id) it.copy(updated = System.currentTimeMillis(), guide = it.guide.ifBlank { parsed.guide.orEmpty() }) else it }) }
        true
    }.getOrDefault(false)

    fun remove(p: Playlist) {
        file(p.id).delete()
        state.value -= p.id
        store.edit { c -> c.copy(playlists = c.playlists.filterNot { it.id == p.id }) }
    }

    /** Abre o que está guardado e atualiza listas com mais de um dia. */
    suspend fun load() {
        for (p in store.now.playlists) {
            if (state.value[p.id] == null && file(p.id).exists()) {
                val parsed = withContext(Dispatchers.IO) { file(p.id).bufferedReader().use(M3u::parse) }
                state.value += p.id to parsed.channels
            }
            if (state.value[p.id] == null || (p.url.startsWith("http") && System.currentTimeMillis() - p.updated > 86_400_000L)) refresh(p)
        }
        store.now.playlists.filter { it.guide.startsWith("http") }.forEach { runCatching { loadGuide(it) } }
    }

    private fun file(id: String) = File(folder, "$id.m3u")
    private fun hostOf(url: String) = url.substringAfter("://").substringBefore('/').substringBefore(':')

    private suspend fun fetch(id: String, url: String): M3u.Parsed = withContext(Dispatchers.IO) {
        if (url.startsWith("/")) File(url).copyTo(file(id), overwrite = true) else Http.download(url, file(id))
        file(id).bufferedReader().use(M3u::parse)
    }

    /** Os canais à mostra: sem os que a pessoa escondeu e, com a trava ligada, sem os adultos. */
    fun shown(c: com.fglauncher.app.core.Config, all: Map<String, List<Channel>> = state.value): List<Channel> =
        c.playlists.flatMap { p -> all[p.id].orEmpty().filter { it.group !in p.hiddenGroups && it.id !in c.hiddenChannels && !(c.adultLocked && M3u.isAdult(it.group)) } }

    fun byId(id: String): Channel? = state.value.values.firstNotNullOfOrNull { list -> list.firstOrNull { it.id == id } }

    fun toggleFavorite(id: String) = store.edit { c -> c.copy(channelFavorites = if (id in c.channelFavorites) c.channelFavorites - id else c.channelFavorites + id) }
    fun noteWatched(id: String) = store.edit { c -> c.copy(channelRecents = (listOf(id) + (c.channelRecents - id)).take(30)) }

    // ---- Guia de programação (XMLTV) ----

    private suspend fun loadGuide(p: Playlist) = withContext(Dispatchers.IO) {
        val f = File(folder, "${p.id}.guia")
        if (!f.exists() || System.currentTimeMillis() - f.lastModified() > 12 * 3_600_000L) Http.download(p.guide, f)
        val wanted = state.value[p.id].orEmpty().mapNotNull { it.guideId.lowercase().ifBlank { null } }.toSet()
        f.inputStream().buffered().use { raw ->
            raw.mark(4)
            val zip = raw.read() == 0x1f && raw.read() == 0x8b
            raw.reset()
            guideState.value += parseGuide(if (zip) GZIPInputStream(raw) else raw, wanted, System.currentTimeMillis())
        }
    }

    companion object {
        /** Só o que interessa agora: das últimas três horas até as próximas vinte e quatro, dos canais da lista. */
        fun parseGuide(input: InputStream, wanted: Set<String>, now: Long): Map<String, List<Show>> {
            val x = Xml.newPullParser().apply { setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false); setInput(input, null) }
            val out = HashMap<String, MutableList<Show>>()
            val format = SimpleDateFormat("yyyyMMddHHmmss Z", Locale.US)
            fun time(v: String?) = v?.let { runCatching { format.parse(if (' ' in it) it else "$it +0000")?.time }.getOrNull() } ?: 0L
            while (x.next() != XmlPullParser.END_DOCUMENT) {
                if (x.eventType != XmlPullParser.START_TAG || x.name != "programme") continue
                val id = x.getAttributeValue(null, "channel")?.lowercase().orEmpty()
                if (id !in wanted) continue
                val start = time(x.getAttributeValue(null, "start"))
                val end = time(x.getAttributeValue(null, "stop"))
                if (end < now - 3 * 3_600_000L || start > now + 86_400_000L) continue
                var title = ""
                var text = ""
                while (!(x.next() == XmlPullParser.END_TAG && x.name == "programme")) {
                    if (x.eventType == XmlPullParser.END_DOCUMENT) break
                    if (x.eventType == XmlPullParser.START_TAG && x.name == "title" && title.isEmpty()) title = x.nextText()
                    else if (x.eventType == XmlPullParser.START_TAG && x.name == "desc" && text.isEmpty()) text = x.nextText().take(300)
                }
                out.getOrPut(id) { mutableListOf() } += Show(title, text, start, end)
            }
            return out.mapValues { (_, v) -> v.sortedBy { it.start } }
        }
    }
}
