package com.fglauncher.app.data

import android.app.ActivityManager
import android.app.usage.StorageStatsManager
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.media.tv.TvContract
import android.media.tv.TvInputInfo
import android.media.tv.TvInputManager
import android.net.Uri
import android.os.Process
import android.util.LruCache
import com.fglauncher.app.core.AppUse
import com.fglauncher.app.core.Config
import com.fglauncher.app.core.Store
import com.fglauncher.app.core.k
import com.fglauncher.app.core.t
import com.fglauncher.app.system.Tv
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.concurrent.ConcurrentHashMap

enum class AppKind(val label: String) { VIDEO(k("Filmes e séries")), MUSIC(k("Música")), GAME(k("Jogos")), LIVE(k("TV e esportes")), NEWS(k("Notícias")), TOOL(k("Ferramentas")), OTHER(k("Outros")) }

data class AppEntry(val pkg: String, val label: String, val kind: AppKind, val forTv: Boolean, val system: Boolean, val installed: Long, val enabled: Boolean = true)

data class ProgramCard(val id: Long, val title: String, val detail: String, val art: String?, val intent: String?, val pkg: String, val progress: Float)

/** A capa de um aplicativo: a arte larga de TV quando existe; senão, o ícone sobre a cor dele. */
class AppArt(val banner: Bitmap?, val icon: Bitmap?, val color: Int)

/**
 * De que tamanho a capa e o ícone são guardados: o maior em que aparecem, com o cartão crescido, e não um só para todas as TVs. Numa Full HD isso é
 * menos da metade da memória, e a imagem fica até mais nítida, porque a placa de vídeo não precisa reduzi-la a cada quadro.
 */
internal data class Fit(val wide: Int, val icon: Int) {
    companion object {
        fun of(screen: Int, size: Int, banner: Boolean): Fit {
            fun up(dp: Float) = ((dp * size / 100f * 1.12f * screen / 960f).toInt() + 31) / 32 * 32
            // Os ícones também aparecem fora dos cartões: na mesa, nas listas e nos avisos.
            return Fit(up(138f).coerceIn(256, 480), maxOf(up(if (banner) 39f else 86f), (54f * screen / 960f).toInt() / 16 * 16 + 16).coerceIn(96, 192))
        }
    }
}

class AppsRepo(private val app: Context, private val store: Store, private val scope: CoroutineScope) {
    private val pm: PackageManager get() = app.packageManager
    private val state = MutableStateFlow<List<AppEntry>>(emptyList())
    val all: StateFlow<List<AppEntry>> = state
    private val inputState = MutableStateFlow<List<InputEntry>>(emptyList())
    val inputs: StateFlow<List<InputEntry>> = inputState
    private val arts = LruCache<String, AppArt>(if (com.fglauncher.app.system.Fluid.weak(app)) 60 else 120)
    private val labels = ConcurrentHashMap<String, String>()
    private val opened = ArrayDeque<String>()

    val covers = Covers(app, store)

    private var due: kotlinx.coroutines.Job? = null

    init {
        scope.launch { load() }
        val filter = IntentFilter().apply { addAction(Intent.ACTION_PACKAGE_ADDED); addAction(Intent.ACTION_PACKAGE_REMOVED); addAction(Intent.ACTION_PACKAGE_CHANGED); addDataScheme("package") }
        app.registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                i.data?.schemeSpecificPart?.let { pkg -> arts.snapshot().keys.filter { it.startsWith(pkg) }.forEach(arts::remove); labels.remove(pkg) }
                // Uma atualização avisa três vezes, e a loja atualiza vários aplicativos em seguida: uma leitura só serve a todos, e no meio de um filme ela espera mais.
                if (due?.isActive != true) due = scope.launch { delay(if (com.fglauncher.app.MainActivity.visible) 400 else 2_500); due = null; load() }
            }
        }, filter)
        runCatching {
            app.getSystemService(TvInputManager::class.java)?.registerCallback(object : TvInputManager.TvInputCallback() {
                override fun onInputAdded(inputId: String) { scope.launch { loadInputs() } }
                override fun onInputRemoved(inputId: String) { scope.launch { loadInputs() } }
                override fun onInputStateChanged(inputId: String, state: Int) { scope.launch { loadInputs() } }
            }, android.os.Handler(android.os.Looper.getMainLooper()))
        }
    }

    /** Aplicativos inventados, para os testes de tela não dependerem do que há no aparelho. */
    internal fun demo(list: List<AppEntry>, covers: Map<String, AppArt>, inputs: List<InputEntry>) {
        frozen = true
        list.forEach { labels[it.pkg] = it.label }
        staged = covers
        state.value = list
        inputState.value = inputs
    }
    private var frozen = false
    private var staged: Map<String, AppArt> = emptyMap()

    suspend fun load() {
        if (frozen) return
        val list = withContext(Dispatchers.IO) {
            val tv = query(Intent.CATEGORY_LEANBACK_LAUNCHER).associateBy { it.activityInfo.packageName }
            val phone = query(Intent.CATEGORY_LAUNCHER).associateBy { it.activityInfo.packageName }
            (tv.keys + phone.keys).filter { !it.startsWith("com.fglauncher.") && it !in Tv.STOCK }.mapNotNull { pkg ->
                runCatching {
                    val info = (tv[pkg] ?: phone.getValue(pkg)).activityInfo.applicationInfo
                    val label = (tv[pkg] ?: phone.getValue(pkg)).loadLabel(pm).toString().ifBlank { info.loadLabel(pm).toString() }
                    labels[pkg] = label
                    AppEntry(pkg, label, kindOf(info), tv.containsKey(pkg), info.flags and ApplicationInfo.FLAG_SYSTEM != 0, runCatching { pm.getPackageInfo(pkg, 0).firstInstallTime }.getOrDefault(0), info.enabled)
                }.getOrNull()
            }.sortedBy { it.label.lowercase() }
        }
        state.value = list
        loadInputs()
        if (store.now.favorites.isEmpty() && list.isNotEmpty()) store.edit { it.copy(favorites = suggested(list)) }
    }

    private fun query(category: String): List<ResolveInfo> = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(category), 0)

    /** O nome de toda entrada que a TV já mostrou, também das que não ficam na lista: um botão antigo pode apontar para elas. */
    private val inputLabels = ConcurrentHashMap<String, String>()
    fun inputLabel(id: String): String? = inputLabels[id]?.ifBlank { null }

    /** Um serviço de filmes, séries ou canais. Alguns vêm de fábrica e se registram como entrada, mas são aplicativos. */
    private fun streams(pkg: String) = pkg in KNOWN || listOf(AppKind.VIDEO, AppKind.LIVE).any { k -> HINTS.getValue(k).any { it in pkg } }

    private suspend fun loadInputs() = withContext(Dispatchers.IO) {
        if (frozen) return@withContext
        inputState.value = runCatching {
            val manager = app.getSystemService(TvInputManager::class.java) ?: return@runCatching emptyList()
            val raw = manager.tvInputList.filter { it.parentId == null || it.type == TvInputInfo.TYPE_HDMI }.map { i ->
                val pkg = i.serviceInfo?.packageName.orEmpty()
                val custom = runCatching { i.loadCustomLabel(app)?.toString() }.getOrNull()
                RawInput(
                    i.id, custom?.ifBlank { null } ?: runCatching { i.loadLabel(app)?.toString() }.getOrNull().orEmpty(), i.type, i.isPassthroughInput, pkg, labelOf(pkg),
                    system = runCatching { pm.getApplicationInfo(pkg, 0).flags and ApplicationInfo.FLAG_SYSTEM != 0 }.getOrDefault(true),
                    maker = runCatching { pm.checkSignatures("android", pkg) == PackageManager.SIGNATURE_MATCH || TUNER_RIGHTS.any { pm.checkPermission(it, pkg) == PackageManager.PERMISSION_GRANTED } }.getOrDefault(false),
                    launcher = runCatching { pm.getLeanbackLaunchIntentForPackage(pkg) != null || pm.getLaunchIntentForPackage(pkg) != null }.getOrDefault(false),
                    hidden = runCatching { i.isHidden(app) }.getOrDefault(false),
                    connected = runCatching { manager.getInputState(i.id) == TvInputManager.INPUT_STATE_CONNECTED }.getOrDefault(false),
                    target = runCatching { pm.resolveActivity(com.fglauncher.app.system.Actions.inputIntent(i.id, i.isPassthroughInput), PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.takeIf { it.packageName != "android" }?.let { it.packageName + "/" + it.name } }.getOrNull().orEmpty(),
                )
            }
            raw.forEach { inputLabels[it.id] = it.label }
            Inputs.pick(raw, ::streams)
        }.getOrDefault(emptyList())
    }

    fun suggested(list: List<AppEntry> = all.value): List<String> {
        val known = KNOWN.filter { pkg -> list.any { it.pkg == pkg } }
        val rest = list.filter { it.forTv && !it.system && it.pkg !in known }.map { it.pkg }
        return (known + rest).take(10).ifEmpty { list.filter { it.forTv }.map { it.pkg }.take(8) }
    }

    fun labelOf(pkg: String): String = store.now.names[pkg] ?: labels[pkg] ?: runCatching { pm.getApplicationInfo(pkg, 0).loadLabel(pm).toString() }.getOrDefault(pkg)

    // ---- Abrir e acompanhar o uso ----

    /** @param overHome Voltar, no aplicativo aberto, leva à tela inicial, e não ao que estava na frente antes dele. */
    fun launch(pkg: String, overHome: Boolean = false): Boolean {
        val intent = pm.getLeanbackLaunchIntentForPackage(pkg) ?: pm.getLaunchIntentForPackage(pkg) ?: return false
        opening[pkg] = android.os.SystemClock.uptimeMillis()
        return runCatching { app.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or if (overHome) Intent.FLAG_ACTIVITY_TASK_ON_HOME else 0)) }.onSuccess { note(pkg) }.isSuccess
    }

    private val opening = ConcurrentHashMap<String, Long>()
    /** Foi o launcher que abriu este aplicativo agora há pouco. Numa TV lenta, ele demora a aparecer. */
    fun meant(pkg: String): Boolean = opening[pkg]?.let { android.os.SystemClock.uptimeMillis() - it < 15_000 } == true

    fun onFront(pkg: String) { if (all.value.any { it.pkg == pkg } && opened.firstOrNull() != pkg) push(pkg) }

    private fun push(pkg: String) { opened.remove(pkg); opened.addFirst(pkg); while (opened.size > 12) opened.removeLast() }

    private fun note(pkg: String) {
        push(pkg)
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        store.edit { c ->
            val u = c.uses[pkg] ?: AppUse()
            c.copy(uses = c.uses + (pkg to u.copy(count = u.count + 1, last = System.currentTimeMillis(), hours = u.hours.mapIndexed { i, v -> if (i == hour) v + 1 else v })))
        }
    }

    /** O aplicativo aberto antes do atual. */
    fun previous(): String? {
        val front = com.fglauncher.app.system.HelperService.instance?.front
        // O histórico guarda também o que já foi removido da TV: esse não conta.
        fun ok(p: String) = p != front && all.value.any { it.pkg == p }
        return opened.firstOrNull(::ok) ?: store.now.uses.entries.sortedByDescending { it.value.last }.map { it.key }.firstOrNull(::ok)
    }

    fun recents(c: Config): List<String> = c.uses.entries.sortedByDescending { it.value.last }.map { it.key }.filter { p -> all.value.any { it.pkg == p } }.take(10)

    /** O que esta casa costuma abrir por volta desta hora. Conta feita na própria TV, com o histórico do próprio launcher. */
    fun forNow(c: Config, hour: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)): List<String> {
        fun weight(u: AppUse) = u.hours[hour] * 3 + u.hours[(hour + 1) % 24] + u.hours[(hour + 23) % 24] * 2
        return c.uses.entries.map { it.key to weight(it.value) }.filter { (p, w) -> w > 1 && p !in c.favoriteApps.take(5) && all.value.any { it.pkg == p } }.sortedByDescending { it.second }.map { it.first }.take(6)
    }

    // ---- Manutenção ----

    suspend fun stop(pkg: String): Boolean {
        val hub = com.fglauncher.app.Hub.get(app)
        if (hub.tv.sh("am force-stop $pkg") != null) return true
        app.getSystemService(ActivityManager::class.java).killBackgroundProcesses(pkg)
        return true
    }

    /** Encerra o que está parado em segundo plano. Devolve quantos MB voltaram a ficar livres. */
    suspend fun clean(): Int = withContext(Dispatchers.IO) {
        val hub = com.fglauncher.app.Hub.get(app)
        val before = memory().first
        val keep = setOf(app.packageName, com.fglauncher.app.system.HelperService.instance?.front, com.fglauncher.app.system.Notices.playing.value?.pkg)
        val manager = app.getSystemService(ActivityManager::class.java)
        if (hub.tv.sh("am kill-all") == null) all.value.filter { it.pkg !in keep }.forEach { runCatching { manager.killBackgroundProcesses(it.pkg) } }
        kotlinx.coroutines.delay(900)
        (memory().first - before).coerceAtLeast(0)
    }

    /** Memória livre e total, em MB. */
    fun memory(): Pair<Int, Int> {
        val m = ActivityManager.MemoryInfo().also { app.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
        return (m.availMem / 1_048_576).toInt() to (m.totalMem / 1_048_576).toInt()
    }

    data class Size(val code: Long, val data: Long, val cache: Long) { val total get() = code + data }

    suspend fun sizeOf(pkg: String): Size? = withContext(Dispatchers.IO) {
        runCatching {
            val s = app.getSystemService(StorageStatsManager::class.java).queryStatsForPackage(android.os.storage.StorageManager.UUID_DEFAULT, pkg, Process.myUserHandle())
            Size(s.appBytes, s.dataBytes, s.cacheBytes)
        }.getOrNull()
    }

    /** Tempo de tela por aplicativo nos últimos [days] dias, em minutos. */
    suspend fun screenTime(days: Int): List<Pair<String, Int>> = withContext(Dispatchers.IO) {
        runCatching {
            val end = System.currentTimeMillis()
            app.getSystemService(UsageStatsManager::class.java).queryAndAggregateUsageStats(end - days * 86_400_000L, end)
                .map { it.key to (it.value.totalTimeInForeground / 60_000).toInt() }.filter { (p, m) -> m > 0 && p != app.packageName && p !in Tv.STOCK && all.value.any { it.pkg == p } }.sortedByDescending { it.second }
        }.getOrDefault(emptyList())
    }

    fun uninstall(pkg: String) = runCatching { app.startActivity(Intent(Intent.ACTION_DELETE, Uri.fromParts("package", pkg, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess

    // ---- Continuar assistindo ----

    suspend fun continueWatching(): List<ProgramCard> = withContext(Dispatchers.IO) {
        runCatching {
            app.contentResolver.query(TvContract.WatchNextPrograms.CONTENT_URI, null, null, null, null)?.use { c ->
                fun s(n: String) = c.getColumnIndex(n).takeIf { it >= 0 && !c.isNull(it) }?.let(c::getString)
                fun l(n: String) = c.getColumnIndex(n).takeIf { it >= 0 && !c.isNull(it) }?.let(c::getLong) ?: 0L
                buildList {
                    while (c.moveToNext()) {
                        val length = l(TvContract.WatchNextPrograms.COLUMN_DURATION_MILLIS)
                        add(ProgramCard(l("_id"), s(TvContract.WatchNextPrograms.COLUMN_TITLE).orEmpty(), s(TvContract.WatchNextPrograms.COLUMN_EPISODE_TITLE) ?: s(TvContract.WatchNextPrograms.COLUMN_SHORT_DESCRIPTION).orEmpty(),
                            s(TvContract.WatchNextPrograms.COLUMN_POSTER_ART_URI), s(TvContract.WatchNextPrograms.COLUMN_INTENT_URI), s(TvContract.WatchNextPrograms.COLUMN_PACKAGE_NAME).orEmpty(),
                            if (length > 0) (l(TvContract.WatchNextPrograms.COLUMN_LAST_PLAYBACK_POSITION_MILLIS).toFloat() / length).coerceIn(0f, 1f) else 0f))
                    }
                }.filter { it.title.isNotBlank() && it.intent != null }.take(20)
            }
        }.getOrNull().orEmpty()
    }

    fun openProgram(p: ProgramCard): Boolean = runCatching { app.startActivity(Intent.parseUri(p.intent, Intent.URI_INTENT_SCHEME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess || launch(p.pkg)

    // ---- Capas ----

    /** O tamanho em que as capas aparecem agora, com o cartão já crescido. */
    private fun fit(): Fit { val m = app.resources.displayMetrics; val c = store.now; return Fit.of(maxOf(m.widthPixels, m.heightPixels), c.cardSize, c.cardShape == com.fglauncher.app.core.CardShape.BANNER) }
    private fun key(pkg: String, f: Fit) = "$pkg${store.now.covers[pkg]?.let { it + store.now.cardShape }.orEmpty()}@${f.wide}.${f.icon}"

    fun cached(pkg: String): AppArt? = staged[pkg] ?: arts.get(key(pkg, fit()))

    suspend fun art(pkg: String): AppArt? = cached(pkg) ?: withContext(Dispatchers.IO) {
        runCatching {
            val custom = store.now.covers[pkg]; val f = fit(); val key = key(pkg, f)
            val info = pm.getApplicationInfo(pkg, 0)
            // Nos formatos quadrado e redondo só aparece o ícone: a capa escolhida entra no lugar dele.
            val square = store.now.cardShape != com.fglauncher.app.core.CardShape.BANNER
            val own = custom?.let { Covers.read(java.io.File(it), f.wide, maxOf(f.icon, f.wide * 9 / 16)) }
            val banner = own?.let { Covers.cut(it, f.wide, f.wide * 9 / 16) }
                ?: (runCatching { pm.getLeanbackLaunchIntentForPackage(pkg)?.component?.let(pm::getActivityBanner) }.getOrNull() ?: pm.getApplicationBanner(info))?.let { bitmap(it, f.wide, f.wide * 9 / 16) }
            val icon = own?.takeIf { square }?.let { Covers.cut(it, f.icon, f.icon) } ?: info.loadIcon(pm)?.let { bitmap(it, f.icon, f.icon) }
            AppArt(banner?.let(::fast), icon?.let(::fast), dominant(icon ?: banner)).also { arts.put(key, it) }
        }.getOrNull()
    }

    private fun bitmap(d: Drawable, w: Int, h: Int): Bitmap {
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        if (d is AdaptiveIconDrawable) {
            // Sem a máscara do sistema: o recorte (quadrado, círculo) é escolha do tema do launcher.
            val extra = w / 4
            for (layer in listOf(d.background, d.foreground)) layer?.apply { setBounds(-extra, -extra, w + extra, h + extra); draw(canvas) }
        } else { d.setBounds(0, 0, w, h); d.draw(canvas) }
        return out
    }

    /** Deixa a capa já na memória da placa de vídeo: sem isso, a primeira vez que ela aparece na tela custa um tranco. */
    private fun fast(b: Bitmap): Bitmap = runCatching { b.copy(Bitmap.Config.HARDWARE, false) }.getOrNull() ?: b.also { it.prepareToDraw() }

    private fun dominant(b: Bitmap?): Int {
        if (b == null) return 0xFF5A4636.toInt()
        val small = Bitmap.createScaledBitmap(b, 20, 20, true)
        val buckets = HashMap<Int, FloatArray>()
        val hsv = FloatArray(3)
        for (y in 0 until 20) for (x in 0 until 20) {
            val p = small.getPixel(x, y)
            if (android.graphics.Color.alpha(p) < 160) continue
            android.graphics.Color.colorToHSV(p, hsv)
            val w = 0.12f + hsv[1] * hsv[2]
            val slot = buckets.getOrPut((hsv[0] / 24).toInt() + if (hsv[1] < 0.18f) 100 else 0) { FloatArray(4) }
            slot[0] += w; slot[1] += android.graphics.Color.red(p) * w; slot[2] += android.graphics.Color.green(p) * w; slot[3] += android.graphics.Color.blue(p) * w
        }
        val best = buckets.values.maxByOrNull { it[0] } ?: return 0xFF5A4636.toInt()
        return android.graphics.Color.rgb((best[1] / best[0]).toInt(), (best[2] / best[0]).toInt(), (best[3] / best[0]).toInt())
    }

    private fun kindOf(i: ApplicationInfo): AppKind {
        val p = i.packageName
        return when {
            HINTS.entries.any { (_, words) -> words.any { it in p } } -> HINTS.entries.first { (_, words) -> words.any { it in p } }.key
            i.category == ApplicationInfo.CATEGORY_GAME -> AppKind.GAME
            i.category == ApplicationInfo.CATEGORY_AUDIO -> AppKind.MUSIC
            i.category == ApplicationInfo.CATEGORY_VIDEO -> AppKind.VIDEO
            i.category == ApplicationInfo.CATEGORY_NEWS -> AppKind.NEWS
            i.category == ApplicationInfo.CATEGORY_PRODUCTIVITY -> AppKind.TOOL
            i.flags and ApplicationInfo.FLAG_SYSTEM != 0 -> AppKind.TOOL
            else -> AppKind.OTHER
        }
    }

    companion object {
        /** O matiz que mais aparece numa imagem, de 0 a 359, ou -1 se ela quase não tem cor. */
        fun hueOf(b: Bitmap): Int = runCatching {
            val soft = if (b.config == Bitmap.Config.HARDWARE) b.copy(Bitmap.Config.ARGB_8888, false) else b
            val small = Bitmap.createScaledBitmap(soft, 40, 24, true)
            val sum = DoubleArray(36)
            for (y in 0 until 24) for (x in 0 until 40) { val (l, c, h) = com.fglauncher.app.theme.Oklch.of(small.getPixel(x, y)); if (l in 0.15..0.95 && c > 0.025) sum[(h / 10).toInt().coerceIn(0, 35)] += c }
            val at = sum.indices.maxBy { sum[it] + 0.6 * (sum[(it + 1) % 36] + sum[(it + 35) % 36]) }
            if (sum.sum() < 4) -1 else at * 10 + 5
        }.getOrDefault(-1)

        /** Claridade média, de 0 a 1, da parte da foto onde ficam a hora e os aplicativos. */
        fun brightness(b: Bitmap): Float = runCatching {
            val soft = if (b.config == Bitmap.Config.HARDWARE) b.copy(Bitmap.Config.ARGB_8888, false) else b
            val small = Bitmap.createScaledBitmap(soft, 32, 18, true)
            var sum = 0f; var n = 0
            for (y in 3 until 18) for (x in 0 until 22) { val p = small.getPixel(x, y); sum += (android.graphics.Color.red(p) * 0.30f + android.graphics.Color.green(p) * 0.59f + android.graphics.Color.blue(p) * 0.11f) / 255f; n++ }
            sum / n
        }.getOrDefault(0f)

        private val TUNER_RIGHTS = listOf("android.permission.TV_INPUT_HARDWARE", "android.permission.TUNER_RESOURCE_ACCESS")
        val KNOWN = listOf(
            "com.google.android.youtube.tv", "com.netflix.ninja", "com.globo.globotv", "com.amazon.amazonvideo.livingroom", "com.disney.disneyplus", "com.wbd.stream", "com.hbo.hbonow",
            "com.apple.atve.androidtv.appletv", "com.cbs.ca", "com.cbs.ott", "com.spotify.tv.android", "deezer.android.tv", "com.google.android.youtube.tvmusic", "com.plexapp.android", "org.videolan.vlc", "com.crunchyroll.crunchyroid", "tv.pluto.android", "com.mubi", "com.stremio.one", "org.xbmc.kodi",
        )
        private val HINTS = mapOf(
            AppKind.VIDEO to listOf("netflix", "youtube.tv", "globotv", "amazonvideo", "disney", "wbd.stream", "hbo", "appletv", "cbs", "plex", "crunchyroll", "mubi", "stremio", "kodi", "xbmc", "vlc", "pluto", "looke", "telecine", "paramount", "jellyfin", "viki"),
            AppKind.MUSIC to listOf("spotify", "deezer", "tvmusic", "tidal", "soundcloud", "tunein", "radio"),
            AppKind.LIVE to listOf("sportv", "espn", "premiere", "dazn", "iptv", "tvexpress", "onefootball", "cazetv", "sbt", "record", "band"),
            AppKind.NEWS to listOf("news", "g1", "cnn", "jovempan"),
            AppKind.GAME to listOf("game", "retroarch", "geforce", "steamlink", "moonlight", "luna"),
        )
    }
}
