package com.fglauncher.app.data

import android.content.Intent
import android.database.ContentObserver
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.PlaybackState
import android.media.tv.TvContract
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.fglauncher.app.Hub
import com.fglauncher.app.MainActivity
import com.fglauncher.app.core.NextRow
import com.fglauncher.app.core.RowKind
import com.fglauncher.app.core.Seen
import com.fglauncher.app.core.Store
import com.fglauncher.app.core.Viewer
import com.fglauncher.app.core.WatchCard
import com.fglauncher.app.core.Watching
import com.fglauncher.app.core.t
import com.fglauncher.app.system.HelperService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.File

/**
 * "Continuar assistindo": a lista que os aplicativos de vídeo escrevem na TV, peneirada, e o que o próprio launcher viu tocar, para os que não escrevem
 * nela. Tudo fica neste aparelho, some depois de um mês, e nada é anotado se a pessoa esconder a fileira ou desligar a memória dela.
 */
class WatchRepo(private val hub: Hub) {
    /** @param since antes disto, nada aparece: a pessoa mandou esquecer. */
    @Serializable
    private data class Memory(val seen: List<Seen> = emptyList(), val gone: Map<String, Long> = emptyMap(), val since: Long = 0)

    private val app = hub.app
    private val folder = File(app.filesDir, "assistindo")
    private val file = File(folder, "memoria.json")
    /** Uma coisa de cada vez: a memória só é lida e mudada daqui. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val line = Dispatchers.IO.limitedParallelism(1)
    private var memory: Memory? = null
    private fun known(): Memory = memory ?: (runCatching { Store.json.decodeFromString(Memory.serializer(), file.readText()) }.getOrNull() ?: Memory()).also { memory = it }

    private val state = MutableStateFlow<List<WatchCard>>(emptyList())
    val cards: StateFlow<List<WatchCard>> = state

    private val conf get() = hub.store.now
    private fun reads() = app.checkSelfPermission("android.permission.READ_TV_LISTINGS") == android.content.pm.PackageManager.PERMISSION_GRANTED
    /** Sem nenhuma das duas licenças, a fileira nunca teria o que mostrar: em vez de sumir sem explicação, ela pergunta. */
    fun blind(notices: Boolean): Boolean = !frozen && !notices && !reads()
    private val wanted get() = conf.rows.any { it.kind == RowKind.CONTINUE && it.visible }
    private val keeps get() = conf.watchKeep && wanted

    // ---- O que os aplicativos escreveram na TV ----

    /** A lista mudou desde a última leitura. Quem a escreve é o aplicativo de vídeo, em geral quando se sai dele. */
    @Volatile private var stale = true
    private var rows: List<NextRow> = emptyList()
    private var listening = false
    private val bell = object : ContentObserver(Handler(Looper.getMainLooper())) { override fun onChange(self: Boolean) { stale = true; if (MainActivity.visible) refresh(900) } }

    private var asking: Job? = null

    /** Refaz a fileira. Só com a tela inicial à vista: por trás de um filme, ninguém a vê. */
    fun refresh(wait: Long = 0) {
        if (frozen) return
        if (!wanted) { if (state.value.isNotEmpty()) state.value = emptyList(); return }
        asking?.cancel()
        asking = hub.scope.launch { delay(wait); state.value = withContext(line) { build() } }
    }

    private fun build(): List<WatchCard> {
        com.fglauncher.app.system.Diary.mark("Continuar assistindo refeito")
        if (!listening) listening = runCatching { app.contentResolver.registerContentObserver(TvContract.WatchNextPrograms.CONTENT_URI, true, bell) }.isSuccess
        if (stale || !listening) { stale = false; rows = runCatching { read(COLUMNS) }.recoverCatching { read(null) }.getOrElse { stale = true; emptyList() } }
        val c = conf; val m = known(); val here = hub.apps.all.value.mapTo(HashSet()) { it.pkg }
        // O que está trancado ou escondido não conta aqui o que andou passando nele.
        return Watching.merge(rows.filter { it.engaged > m.since }, if (c.watchKeep) m.seen.filter { it.at > m.since } else emptyList(), c.watchOff, m.gone, System.currentTimeMillis(), { it in here && it !in c.hidden && it !in c.locked }, hub.apps::labelOf)
    }

    /** Há TVs que recusam pedir todas as colunas de uma vez, e outras que não conhecem alguma delas. */
    private fun read(columns: Array<String>?): List<NextRow> = app.contentResolver.query(TvContract.WatchNextPrograms.CONTENT_URI, columns, null, null, null)?.use { c ->
        fun s(n: String) = c.getColumnIndex(n).takeIf { it >= 0 && !c.isNull(it) }?.let(c::getString)?.trim()?.ifEmpty { null }
        fun l(n: String, none: Long = 0) = c.getColumnIndex(n).takeIf { it >= 0 && !c.isNull(it) }?.let(c::getLong) ?: none
        buildList {
            while (c.moveToNext()) {
                val season = s(TvContract.WatchNextPrograms.COLUMN_SEASON_DISPLAY_NUMBER); val episode = s(TvContract.WatchNextPrograms.COLUMN_EPISODE_DISPLAY_NUMBER)
                val name = s(TvContract.WatchNextPrograms.COLUMN_EPISODE_TITLE)
                val at = l(TvContract.WatchNextPrograms.COLUMN_LAST_ENGAGEMENT_TIME_UTC_MILLIS)
                add(NextRow(
                    l("_id"), s(TvContract.WatchNextPrograms.COLUMN_PACKAGE_NAME).orEmpty(), l(TvContract.WatchNextPrograms.COLUMN_WATCH_NEXT_TYPE, -1).toInt(), s(TvContract.WatchNextPrograms.COLUMN_TITLE).orEmpty(),
                    listOfNotNull(if (season != null && episode != null) t("T{0} E{1}", season, episode) else null, name).joinToString(" · ").ifEmpty { s(TvContract.WatchNextPrograms.COLUMN_SHORT_DESCRIPTION).orEmpty() },
                    s(TvContract.WatchNextPrograms.COLUMN_POSTER_ART_URI) ?: s(TvContract.WatchNextPrograms.COLUMN_THUMBNAIL_URI), s(TvContract.WatchNextPrograms.COLUMN_INTENT_URI),
                    l(TvContract.WatchNextPrograms.COLUMN_DURATION_MILLIS), l(TvContract.WatchNextPrograms.COLUMN_LAST_PLAYBACK_POSITION_MILLIS),
                    // Há quem escreva a hora em segundos.
                    if (at in 1..99_999_999_999L) at * 1000 else at, l(TvContract.WatchNextPrograms.COLUMN_BROWSABLE, 1) != 0L,
                ))
            }
        }
    }.orEmpty()

    // ---- O que o launcher viu tocar ----

    private val viewer = Viewer()
    private var picture: Bitmap? = null
    private var told = false
    private var ticking: Job? = null
    private fun now() = SystemClock.elapsedRealtime()

    private fun kind(pkg: String): AppKind? = hub.apps.all.value.firstOrNull { it.pkg == pkg }?.kind

    /** O que os aplicativos dizem que está tocando mudou. */
    fun heard(all: List<MediaController>) {
        if (!keeps) { rest(); return }
        val mine = all.filter { c -> kind(c.packageName).let { it != null && it !in NOT } }
        val c = mine.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: mine.firstOrNull { it.packageName == viewer.take?.pkg }
        told = c != null; picture = c?.metadata?.let { m -> PICTURES.firstNotNullOfOrNull(m::getBitmap) }
        take(c?.let(::describe))
    }

    private fun describe(c: MediaController): Viewer.Take {
        val m = c.metadata; val s = c.playbackState; val name = hub.apps.labelOf(c.packageName); val on = s?.state == PlaybackState.STATE_PLAYING
        val title = Watching.named(m?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE) ?: m?.getString(MediaMetadata.METADATA_KEY_TITLE), name)
        val by = Watching.named(m?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: m?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE) ?: m?.getString(MediaMetadata.METADATA_KEY_ALBUM), name)
        val at = if (s == null || s.position < 0) 0 else s.position + if (on && s.lastPositionUpdateTime > 0) ((now() - s.lastPositionUpdateTime) * s.playbackSpeed).toLong().coerceAtLeast(0) else 0
        return Viewer.Take(c.packageName, title, if (by == title) "" else by, on, at, (m?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0).coerceAtLeast(0), LINKS.firstNotNullOfOrNull { k -> m?.getString(k)?.takeIf { it.startsWith("http") } })
    }

    /** Um som na TV sem que ninguém diga o que é: se há um aplicativo de vídeo na frente, é ele. Só com o assistente, que sabe quem está na frente. */
    fun glance(sound: Boolean) {
        if (told || !keeps) return
        val pkg = HelperService.instance?.front
        take(if (pkg != null && kind(pkg) in SHOWS) Viewer.Take(pkg, "", "", sound, 0, 0, null) else null)
    }

    /** A TV vai dormir, ou não há mais nada para acompanhar. */
    fun rest() { told = false; if (viewer.take != null) take(null) }

    private fun take(t: Viewer.Take?) {
        if (t == null && viewer.take == null) return
        val shot = picture
        note(viewer.see(t, now(), System.currentTimeMillis(), hub.vigil.idle), shot.takeIf { t != null && viewer.take?.key == t.key })
        if (viewer.take?.playing != true) { ticking?.cancel(); ticking = null }
        else if (ticking?.isActive != true) ticking = hub.scope.launch { while (true) { delay(30_000); note(viewer.tick(now(), System.currentTimeMillis()), picture) } }
    }

    private fun note(n: Viewer.News, shot: Bitmap?) {
        if (n.keep == null && n.drop == null) return
        hub.scope.launch {
            withContext(line) {
                val m = known(); val old = n.keep?.let { k -> m.seen.firstOrNull { it.key == k.key } }
                val art = n.keep?.let { k -> old?.art?.takeIf { it.startsWith("/") } ?: shot?.let { save(k.key, it) } ?: k.art ?: old?.art }
                val rest = m.seen.filter { it.key != n.keep?.key && it.key != n.drop }
                memory = m.copy(seen = (listOfNotNull(n.keep?.copy(art = art, link = n.keep.link ?: old?.link)) + rest).take(40))
            }
            write()
        }
    }

    /** A imagem do vídeo, numa cópia pequena e nossa: a do aplicativo some com ele. */
    private fun save(key: String, b: Bitmap): String? = runCatching {
        if (b.width < 160) return null
        val soft = if (b.config == Bitmap.Config.HARDWARE) b.copy(Bitmap.Config.ARGB_8888, false) else b
        val cut = Covers.cut(soft, 400, 225); if (soft !== b) soft.recycle()
        folder.mkdirs(); val to = File(folder, Integer.toHexString(key.hashCode()) + ".webp"); val part = File(folder, "chegando")
        @Suppress("DEPRECATION") part.outputStream().use { check(cut.compress(Bitmap.CompressFormat.WEBP, 86, it)) }
        cut.recycle(); check(part.renameTo(to)); to.path
    }.getOrNull()

    private var writing: Job? = null
    /** Junta o que mudou nos últimos segundos numa gravação só. */
    private fun write(wait: Long = 12_000) {
        if (writing?.isActive == true && wait > 0) return
        writing = hub.scope.launch {
            delay(wait)
            withContext(line) {
                val old = System.currentTimeMillis() - Watching.KEEP; val m = known().let { k -> k.copy(seen = k.seen.filter { it.at > old }, gone = k.gone.filterValues { it > old }) }; memory = m
                runCatching { folder.mkdirs(); val part = File(folder, "memoria.novo"); part.writeText(Store.json.encodeToString(Memory.serializer(), m)); check(part.renameTo(file)) }
                val used = m.seen.mapNotNull { it.art }.toSet(); folder.listFiles().orEmpty().filter { it.name.endsWith(".webp") && it.path !in used }.forEach { it.delete() }
            }
        }
    }

    // ---- O que a pessoa faz com os cartões ----

    /** Falso: nem o aplicativo abriu. */
    fun open(card: WatchCard): Boolean {
        val go = card.intent?.let { text -> runCatching { Intent.parseUri(text, Intent.URI_INTENT_SCHEME) }.getOrNull() }?.let(::safe)?.let { i -> if (i.component != null || i.`package` != null) i else i.setPackage(card.pkg).takeIf(::opens) ?: i.setPackage(null).takeIf(::opens) }
            ?: (card.link ?: search(card))?.let { Intent(Intent.ACTION_VIEW, Uri.parse(it)).setPackage(card.pkg) }
        if (go != null && runCatching { app.startActivity(go.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) { hub.apps.used(card.pkg); return true }
        return hub.apps.launch(card.pkg)
    }

    /** O YouTube da TV diz o nome do vídeo e não o endereço: a busca por esse nome traz o vídeo em primeiro, e ele retoma de onde parou. */
    private fun search(c: WatchCard): String? = if (c.pkg != "com.google.android.youtube.tv" || c.title == hub.apps.labelOf(c.pkg)) null else "https://www.youtube.com/results?search_query=" + Uri.encode("${c.title} ${c.detail}".trim())

    /** O pedido foi escrito por outro aplicativo: não pode abrir o que é só do launcher, nem emprestar acesso a arquivos. */
    private fun safe(i: Intent): Intent? = i.takeIf { it.component?.packageName != app.packageName && it.`package` != app.packageName }?.apply {
        selector = null; clipData = null
        flags = flags and (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION).inv()
    }

    private fun opens(i: Intent): Boolean = app.packageManager.resolveActivity(i, 0)?.activityInfo?.packageName.let { it != null && it != app.packageName }

    /** Tira o cartão. Ele volta se a pessoa assistir de novo. */
    fun remove(card: WatchCard) { state.value = state.value.filter { it.key != card.key }; change { m -> m.copy(seen = m.seen.filter { it.key != card.key }, gone = m.gone + (card.key to System.currentTimeMillis())) } }

    /** Esquece tudo. O que os aplicativos escreveram na TV é deles, e continua lá; daqui em diante, só o que se assistir de novo aparece. */
    fun forget() { state.value = emptyList(); viewer.see(null, now(), 0, 0); change { Memory(since = System.currentTimeMillis()) } }

    private fun change(how: (Memory) -> Memory) { hub.scope.launch { withContext(line) { memory = how(known()) }; write(0); refresh() } }

    /** Os aplicativos que já puseram algo aqui, e os de filmes e canais desta TV. */
    suspend fun sources(): List<String> = withContext(line) {
        val some = (rows.map { it.pkg } + known().seen.map { it.pkg } + conf.watchOff).toSet()
        hub.apps.all.value.filter { it.pkg in some || it.kind in SHOWS && it.forTv }.sortedByDescending { it.pkg in some }.map { it.pkg }
    }

    private var frozen = false
    /** Cartões inventados, para os testes de tela. */
    internal fun demo(list: List<WatchCard>) { frozen = true; state.value = list }

    private companion object {
        val SHOWS = setOf(AppKind.VIDEO, AppKind.LIVE)
        val NOT = setOf(AppKind.MUSIC, AppKind.GAME, AppKind.TOOL)
        val PICTURES = listOf(MediaMetadata.METADATA_KEY_DISPLAY_ICON, MediaMetadata.METADATA_KEY_ART, MediaMetadata.METADATA_KEY_ALBUM_ART)
        val LINKS = listOf(MediaMetadata.METADATA_KEY_ART_URI, MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI, MediaMetadata.METADATA_KEY_ALBUM_ART_URI)
        val COLUMNS = arrayOf(
            "_id", TvContract.WatchNextPrograms.COLUMN_PACKAGE_NAME, TvContract.WatchNextPrograms.COLUMN_WATCH_NEXT_TYPE, TvContract.WatchNextPrograms.COLUMN_TITLE, TvContract.WatchNextPrograms.COLUMN_EPISODE_TITLE,
            TvContract.WatchNextPrograms.COLUMN_SEASON_DISPLAY_NUMBER, TvContract.WatchNextPrograms.COLUMN_EPISODE_DISPLAY_NUMBER, TvContract.WatchNextPrograms.COLUMN_SHORT_DESCRIPTION, TvContract.WatchNextPrograms.COLUMN_POSTER_ART_URI,
            TvContract.WatchNextPrograms.COLUMN_THUMBNAIL_URI, TvContract.WatchNextPrograms.COLUMN_INTENT_URI, TvContract.WatchNextPrograms.COLUMN_DURATION_MILLIS, TvContract.WatchNextPrograms.COLUMN_LAST_PLAYBACK_POSITION_MILLIS,
            TvContract.WatchNextPrograms.COLUMN_LAST_ENGAGEMENT_TIME_UTC_MILLIS, TvContract.WatchNextPrograms.COLUMN_BROWSABLE,
        )
    }
}
