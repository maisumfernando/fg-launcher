package com.fglauncher.app.football

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.fglauncher.app.core.Http
import com.fglauncher.app.core.Refused
import com.fglauncher.app.core.get
import com.fglauncher.app.core.list
import com.fglauncher.app.core.str
import com.fglauncher.app.tools.Drawer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

/** Um jogo na agenda de um time, com o campeonato a que ele pertence. */
class Fixture(val game: Game, val cup: Cup?, val title: String, val stage: String)

/**
 * Os campeonatos de futebol. A fonte é a Wikipédia, que qualquer programa pode ler sem conta e sem chave: cada edição tem uma página,
 * e os voluntários a atualizam depois dos jogos. A TV pede só as páginas do que a pessoa abre, guarda o que leu e pergunta antes se
 * mudou alguma coisa. O time escolhido não sai daqui: o que se pede lá é a página do campeonato e a da temporada do clube.
 */
class FootballRepo(private val app: Context, private val scope: CoroutineScope) {
    @Serializable private data class Page(val title: String, val touched: String)
    @Serializable private data class Index(val at: Long = 0, val pt: Map<String, Page> = emptyMap(), val en: Map<String, Page> = emptyMap(), val es: Map<String, Page> = emptyMap())
    @Serializable private data class Names(val pt: Map<String, String> = emptyMap(), val seasons: Map<String, String> = emptyMap(), val tried: Map<String, Long> = emptyMap(), val pages: Map<String, String> = emptyMap())

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
    private val dir by lazy { File(app.filesDir, "futebol").apply { mkdirs() } }

    /** As edições já lidas, pela chave de [Edition.key], e as temporadas dos clubes, por "clube|id|ano". */
    val seasons = mutableStateMapOf<String, Season>()
    /** Muda sempre que uma temporada nova chega: é por aqui que as telas sabem que há o que refazer. */
    var turn by mutableIntStateOf(0)
        private set
    /** O que está sendo buscado agora, e o que não respondeu. */
    val busy = mutableStateMapOf<String, Boolean>()
    val lost = mutableStateMapOf<String, Boolean>()
    /** Quando cada coisa foi conferida pela última vez, em segundos. */
    val checked = mutableStateMapOf<String, Long>()
    /** Os jogos de agora, quando há um servidor de placar ao vivo. */
    var live by mutableStateOf<List<LiveGame>>(emptyList())
        internal set
    /**
     * O endereço de um servidor de placar ao vivo, para uma versão futura. Não há nenhum: a fonte de hoje só traz o resultado depois
     * do jogo. Enquanto estiver vazio, nada na tela fala em ao vivo nem em aviso de gol.
     */
    var liveAt by mutableStateOf("")
        internal set
    /** Os últimos resultados e os próximos jogos de todos os campeonatos lidos, como a entrada os mostra. */
    internal var soon by mutableStateOf<Pair<List<Fixture>, List<Fixture>>>(emptyList<Fixture>() to emptyList())
    private var index by mutableStateOf(Index())
    private var names = Names()
    private var opened = false
    private val gate = Mutex()
    private val asking = Mutex()

    /** Recebe cada temporada que mudou, com o que se sabia antes. Vale para qualquer leitura, também a que a pessoa fez abrindo a tela. */
    internal var news: ((Season, Season) -> Unit)? = null

    // ---------------------------------------------------------------- escolhas

    /** O time do coração. */
    var heart: Team?
        get() = runCatching { json.decodeFromString(Team.serializer(), Drawer.text("futebol.time")) }.getOrNull()
        set(v) = Drawer.put("futebol.time", if (v == null) "" else json.encodeToString(Team.serializer(), v))
    /** Os outros times que a pessoa acompanha. */
    var followed: List<Team>
        get() = runCatching { json.decodeFromString(ListSerializer(Team.serializer()), Drawer.text("futebol.times")) }.getOrDefault(emptyList())
        set(v) = Drawer.put("futebol.times", json.encodeToString(ListSerializer(Team.serializer()), v))
    val teams: List<Team> get() = (listOfNotNull(heart) + followed).distinctBy { it.id }
    /** Os campeonatos que ficam em cima, na ordem em que a pessoa os marcou. */
    var pinned: List<String>
        get() = Drawer.text("futebol.campeonatos").split('|').filter { it.isNotEmpty() }
        set(v) = Drawer.put("futebol.campeonatos", v.joinToString("|"))

    private fun flag(key: String, start: Boolean) = Drawer.text("futebol.$key").let { if (it.isEmpty()) start else it == "1" }
    /** Os avisos ficam desligados até a pessoa ligar. */
    var tellResults: Boolean get() = flag("resultado", false); set(v) = Drawer.put("futebol.resultado", if (v) "1" else "0")
    var tellStarts: Boolean get() = flag("comeco", false); set(v) = Drawer.put("futebol.comeco", if (v) "1" else "0")
    var tellGoals: Boolean get() = flag("gol", false); set(v) = Drawer.put("futebol.gol", if (v) "1" else "0")
    /** Só os do time do coração, ou também os dos outros times seguidos. */
    var tellAll: Boolean get() = flag("todos", true); set(v) = Drawer.put("futebol.todos", if (v) "1" else "0")
    val telling: Boolean get() = tellResults || tellStarts || tellGoals && liveAt.isNotEmpty()
    val told: List<Team> get() = if (tellAll) teams else listOfNotNull(heart)

    // ---------------------------------------------------------------- memória

    /** Abre o que já foi lido, para a tela aparecer pronta antes de qualquer resposta da internet. */
    suspend fun open() = gate.withLock {
        if (opened) return@withLock
        Drawer.open(app)
        val (i, n) = withContext(Dispatchers.IO) { (read("indice", Index.serializer()) ?: Index()) to (read("nomes", Names.serializer()) ?: Names()) }
        index = i; names = n
        opened = true
    }

    /** Traz para a tela as edições de cada campeonato que já foram lidas um dia, uma por vez, sem pedir nada à internet. O que ninguém lê há mais de um ano sai do disco. */
    suspend fun recall() {
        open()
        withContext(Dispatchers.IO) { dir.listFiles()?.filter { it.name.startsWith("t-") && System.currentTimeMillis() - it.lastModified() > 400L * 86_400_000 }?.forEach { it.delete() } }
        for (cup in Cups.all) for (e in cup.editions(today())) if (seasons[e.key] == null) withContext(Dispatchers.IO) { read(file(e.key), Season.serializer()) }?.let { if (seasons[e.key] == null) { seasons[e.key] = it; turn++ } }
    }

    private fun <T> read(name: String, how: kotlinx.serialization.KSerializer<T>): T? = runCatching { json.decodeFromString(how, File(dir, "$name.json").readText()) }.getOrNull()
    private suspend fun <T> write(name: String, how: kotlinx.serialization.KSerializer<T>, v: T) = withContext(Dispatchers.IO) { runCatching { val f = File(dir, "$name.json"); val temp = File(dir, "$name.novo"); temp.writeText(json.encodeToString(how, v)); temp.renameTo(f) } }
    private fun file(key: String) = "t-" + key.replace(Regex("[^A-Za-z0-9]+"), "-").trim('-').take(90)

    /** Apaga tudo o que foi lido. As escolhas da pessoa ficam. */
    suspend fun forget() = gate.withLock { withContext(Dispatchers.IO) { dir.listFiles()?.forEach { it.delete() } }; seasons.clear(); lost.clear(); checked.clear(); index = Index(); names = Names(); turn++ }

    // ------------------------------------------------------------ as perguntas

    /** Só nos testes: responde no lugar da internet. */
    internal var web: suspend (String) -> kotlinx.serialization.json.JsonElement = { Http.json(it) }
    private fun host(lang: String) = "https://$lang.wikipedia.org/w/api.php?format=json&formatversion=2"
    /** Uma pergunta pequena, fora da linha que desenha a tela. */
    private suspend fun <T : Any> wiki(ask: suspend () -> T): T = withContext(Dispatchers.Default) { kindly { Http.within(15_000) { ask() } } }

    /** Até quando não se pede nada: a Wikipédia responde 429 a quem pergunta depressa demais, e insistir só prolonga a espera. */
    @Volatile private var rest = 0L
    private val resting get() = now() < rest
    private suspend fun <T> kindly(ask: suspend () -> T): T = try { ask() } catch (x: Refused) { if (x.code == 429) rest = now() + REST; throw x }
    private fun now() = Moment.now()
    private fun today() = Moment.today()

    /** De cada título pedido, a página que responde por ele e quando ela mudou. Um título que não existe fica de fora. */
    private suspend fun look(lang: String, titles: List<String>): Map<String, Page> = withContext(Dispatchers.Default) {
        val out = HashMap<String, Page>()
        for (part in titles.distinct().chunked(50)) {
            val q = wiki { web("${host(lang)}&action=query&prop=info&redirects=1&titles=" + Http.enc(part.joinToString("|"))) }["query"]
            val to = HashMap<String, String>(); val inside = HashSet<String>()
            for (k in listOf("normalized", "redirects")) q[k].list.forEach { r -> val from = r["from"].str; val t = r["to"].str; if (from != null && t != null) { to[from] = t; if (r["tofragment"].str != null) inside += t } }
            val pages = q["pages"].list.filter { it["missing"].str != "true" }.associate { it["title"].str.orEmpty() to it["touched"].str.orEmpty() }
            for (t in part) { val n = to[t] ?: t; val end = to[n] ?: n; pages[end]?.let { touched -> if (end !in inside) out[t] = Page(end, touched) } }
        }
        out
    }

    private suspend fun html(lang: String, title: String, on: CoroutineDispatcher = Dispatchers.Default): String = withContext(on) {
        // O minuto de validade deixa os servidores deles responderem a mesma página a várias TVs sem montá-la de novo.
        kindly { Http.within(40_000) { web("${host(lang)}&action=parse&prop=text&disableeditsection=1&disablelimitreport=1&redirects=1&maxage=60&smaxage=60&page=" + Http.enc(title)) } }["parse"]["text"].str ?: throw java.io.IOException("página vazia: $title")
    }

    /** Pergunta de uma vez por todas as páginas de todos os campeonatos: quais existem e quais mudaram. */
    suspend fun survey(old: Long = 240): Boolean {
        open()
        if (now() - index.at < old && index.pt.isNotEmpty()) return true
        return asking.withLock {
            if (now() - index.at < old && index.pt.isNotEmpty()) return@withLock true
            if (resting && index.pt.isNotEmpty()) return@withLock true
            busy["indice"] = true
            try {
                val all = Cups.all.flatMap { it.editions(today()) }
                val pt = all.filter { it.cup.lang == "pt" }.flatMap(::titles); val en = all.filter { it.cup.lang == "en" }.flatMap(::titles) + all.flatMap { it.games }; val es = all.filter { it.cup.lang == "es" }.flatMap(::titles) + all.flatMap { it.rounds }
                val a = scope.async { runCatching { look("pt", pt) } }; val b = scope.async { runCatching { look("en", en) } }; val c = scope.async { runCatching { look("es", es) } }
                val x = a.await().getOrThrow(); val y = b.await().getOrNull() ?: index.en
                index = Index(now(), x, y, c.await().getOrNull() ?: index.es); lost.remove("indice")
                try { seek(all) } catch (e: CancellationException) { throw e } catch (e: Exception) { android.util.Log.w("FG", "procura de campeonatos", e) }
                write("indice", Index.serializer(), index); true
            } catch (e: CancellationException) { throw e } catch (e: Exception) { if (resting && index.pt.isNotEmpty()) true else { lost["indice"] = true; false } } finally { busy.remove("indice") }
        }
    }

    // ------------------------------------------------------------ as temporadas

    private fun titles(e: Edition): List<String> = e.pages + listOfNotNull(names.pages[e.key])
    private fun page(e: Edition): Page? = titles(e).firstNotNullOfOrNull { t -> (when (e.cup.lang) { "en" -> index.en; "es" -> index.es; else -> index.pt })[t]?.takeIf { Turn.fits(e, it.title) } }

    /**
     * Procura pelo nome as edições desta época cuja página não está onde se esperava: de um ano para o outro, quem escreve a
     * Wikipédia às vezes muda o título. Uma vez por dia, com uma pergunta para cada grupo de campeonatos.
     */
    private suspend fun seek(all: List<Edition>) {
        val today = today(); val now = now()
        val missing = all.filter { !it.cup.spanish && page(it) == null && today in it.first.minusDays(20)..it.last }.groupBy { e -> "${if (e.cup.english) "en" else "pt"}|${e.label}|${Turn.word(e.cup)}" }.filterKeys { now - (names.tried["busca|$it"] ?: 0) > 86_400 }
        val found = HashMap<String, String>()
        for ((k, group) in missing) {
            val (lang, label, word) = k.split('|')
            val hits = wiki { web("${host(lang)}&action=query&list=search&srlimit=500&srprop=&srsearch=" + Http.enc("intitle:\"$label\" intitle:$word")) }["query"]["search"].list.mapNotNull { it["title"].str }
            for (e in group) Turn.find(e, hits)?.let { found[e.key] = it }
            names = names.copy(tried = names.tried + ("busca|$k" to now))
        }
        if (missing.isEmpty()) return
        names = names.copy(pages = names.pages + found, tried = names.tried.filterValues { now - it < 40L * 86_400 }); write("nomes", Names.serializer(), names)
        for ((lang, keys) in found.keys.groupBy { k -> if (Cups.of(k.substringBefore('|'))!!.english) "en" else "pt" }) { val more = look(lang, keys.map { found.getValue(it) }); index = if (lang == "en") index.copy(en = index.en + more) else index.copy(pt = index.pt + more) }
    }

    /** O dia em que uma edição pode ter o primeiro jogo. Há estadual que começa em outubro, e o nome da página dele diz os dois anos. */
    private fun opens(e: Edition): LocalDate { val s = Turn.span(page(e)?.title ?: seasons[e.key]?.page.orEmpty()); return if (!e.cup.winter && s != null && s.first < e.year) LocalDate.of(s.first, 7, 1) else e.first }
    /** Como se escreve o ano de uma edição: "2027", ou "2026–27" para a que começa num ano e acaba no outro. */
    fun label(e: Edition): String = if (opens(e) < e.first) "${e.year - 1}–${e.year % 100}" else e.label

    /** As edições que têm página, da mais nova para a mais antiga. Sem resposta ainda, as que já foram lidas. */
    fun editions(cup: Cup): List<Edition> = cup.editions(today()).filter { page(it) != null || seasons[it.key] != null }

    /** A edição que se mostra primeiro: a mais nova que já teve jogo. */
    fun current(cup: Cup): Edition? = Turn.current(editions(cup), today(), ::opens, ::season)
    /** As que se conferem: a que se mostra e as que estão para tomar o lugar dela. */
    fun watched(cup: Cup): List<Edition> = Turn.watched(editions(cup), today(), ::opens, ::season)

    /**
     * Confere a edição que se mostra e as mais novas. Ler uma pode mudar qual é a de agora, e aí há outra para conferir. Com [rest],
     * pula as conferidas há menos segundos que isso e dá folga entre uma página e outra; com [only], fica só na que se mostra.
     */
    suspend fun follow(cup: Cup, force: Boolean = false, calm: Boolean = false, rest: Long = 0, only: Boolean = false) {
        open(); if (watched(cup).isEmpty()) survey()
        val seen = HashSet<String>()
        while (true) {
            val e = (if (only) listOfNotNull(current(cup)) else watched(cup)).firstOrNull { it.key !in seen } ?: return; seen += e.key
            if (rest > 0 && now() - (checked[e.key] ?: 0) <= rest) continue
            val (old, new) = load(e, force, calm); if (calm && resting) return
            // Uma página de cada vez, com folga entre elas: é a primeira visita que pesa, porque depois só vem o que mudou.
            if (rest > 0) delay(if (old === new) 40 else 2_000)
        }
    }

    fun season(e: Edition): Season? = seasons[e.key]

    /** Lê uma edição do que está guardado e, se a página mudou, busca de novo. Devolve o que era antes e o que é agora. */
    suspend fun load(e: Edition, force: Boolean = false, calm: Boolean = false, tries: Int = 3): Pair<Season?, Season?> {
        open()
        val key = e.key
        if (seasons[key] == null) withContext(Dispatchers.IO) { read(file(key), Season.serializer()) }?.let { if (seasons[key] == null) { seasons[key] = it; turn++ } }
        val old = seasons[key]
        if (busy[key] == true || resting && (calm || old != null)) return old to old
        busy[key] = true
        try {
            // Quem abre um campeonato nunca lido espera a pausa acabar, em vez de receber um erro.
            if (resting) delay((rest - now()).coerceAtLeast(1) * 1000)
            val ok = survey(if (force) 20 else 240)
            val main = page(e)
            if (main == null) { if (ok) lost.remove(key) else if (old == null) lost[key] = true; return old to old }
            val extra = e.games.mapNotNull { t -> index.en[t]?.takeIf { Turn.extra(e, it.title) }?.let { "en" to it } } + e.rounds.mapNotNull { t -> index.es[t]?.takeIf { Turn.extra(e, it.title) }?.let { "es" to it } }
            val stamp = (listOf(main) + extra.map { it.second }).joinToString("|") { it.touched }
            if (old != null && old.changed == stamp) { checked[key] = index.at; lost.remove(key); return old to old }
            val lang = e.cup.lang
            val raw = fetch(e, lang, main, extra, stamp, if (calm) hand else Dispatchers.Default)
            // Nas primeiras semanas, uma página que já traz resultados é comparada com a da edição anterior: ela pode ser só uma cópia.
            val copied = raw.started && today() < opens(e).plusDays(60) && earlier(e, calm)?.let { Turn.copied(raw, it) } == true
            val new = if (copied) Season(raw.cup, raw.label, raw.page, changed = raw.changed, read = raw.read) else Turn.sane(raw, now())
            if (copied && old != null && !old.empty) { seasons[key] = old.copy(changed = stamp); checked[key] = now(); lost.remove(key); return old to old }
            // Uma página estragada por um instante não apaga o que já se sabia.
            if (new.empty && old != null && !old.empty) { lost[key] = true; return old to old }
            // O que se sabia valia até a última conferida, e não só até o dia em que a página tinha mudado.
            val known = old?.copy(read = maxOf(old.read, checked[key] ?: 0))
            seasons[key] = new; checked[key] = now(); lost.remove(key); turn++; if (known != null) news?.invoke(known, new)
            write(file(key), Season.serializer(), new)
            return old to new
        } catch (x: CancellationException) { throw x } catch (x: Exception) {
            android.util.Log.w("FG", "campeonato $key", x)
            val hurry = x is Refused && x.code == 429
            if (hurry && !calm && old == null && tries > 1) { busy.remove(key); return load(e, force, tries = tries - 1) }
            if (!hurry || !calm && old == null) lost[key] = true
            return old to old
        } finally { busy.remove(key) }
    }

    /** A edição anterior a esta: a que está na TV ou, sem ela, a da internet. */
    private suspend fun earlier(e: Edition, calm: Boolean): Season? {
        val b = e.before; seasons[b.key]?.let { return it }
        withContext(Dispatchers.IO) { read(file(b.key), Season.serializer()) }?.let { return it }
        return if (page(b) == null) null else load(b, calm = calm).second
    }

    private suspend fun fetch(e: Edition, lang: String, main: Page, extra: List<Pair<String, Page>>, stamp: String, on: CoroutineDispatcher): Season {
        // As páginas de jogos são complemento: se uma não vier, o campeonato aparece sem ela.
        val more = extra.map { (l, p) -> scope.async { runCatching { html(l, p.title, on) } } }
        val text = html(lang, main.title, on)
        val zone = e.cup.zone; val called = HashMap<String, Club>()
        val first = opens(e); val label = label(e)
        var s = withContext(on) { WikiRead(text, first, e.last, zone, spanish = lang == "es").season(e.cup.id, label, main.title) }
        if (lang != "pt") s = home(s, lang = lang, called = called)
        var partial = false
        for ((x, m) in extra.zip(more)) {
            val (l, p) = x; val h = m.await().getOrNull(); if (h == null) { partial = true; continue }
            val y = home(withContext(on) { if (l == "es") WikiRead(if (e.cup.spanish) h else WikiRead.rounds(h), first, e.last, zone, spanish = true).season(e.cup.id, label, p.title) else WikiRead(h, first, e.last, zone).season(e.cup.id, label, p.title) }, s, l, called)
            // Na América Central, a segunda página é a do outro turno, com a tabela e as finais dela.
            s = if (e.cup.spanish) Turn.join(s, y) else s.copy(games = Diff.merge(s.games, y.games), ties = s.ties.ifEmpty { y.ties }, articles = y.articles + s.articles)
        }
        // Sem uma das páginas, a marca fica incompleta, e a próxima abertura tenta de novo.
        return s.copy(changed = if (partial) "$stamp?" else stamp, read = now())
    }

    /**
     * Troca os clubes de uma página em inglês ou em espanhol pelos artigos em português, perguntando só os que ainda não se conhecem. Os
     * dos países vizinhos o launcher já sabe quais são. [called] guarda como a página principal chama cada um: nas rodadas em espanhol,
     * quase todos estão só com o nome, sem endereço.
     */
    private suspend fun home(s: Season, near: Season? = null, lang: String = "en", called: HashMap<String, Club> = HashMap()): Season {
        val mark = if (lang == "en") "" else "$lang|"
        fun sure(id: String) = if (lang == "en") Latin.english(id) else Latin.spanish(id)
        val unknown = s.articles.filterKeys { mark + it !in names.pt && sure(it) == null }
        if (unknown.isNotEmpty()) runCatching {
            val found = HashMap(names.pt)
            for (part in unknown.entries.chunked(50)) {
                val q = wiki { web("${host(lang)}&action=query&prop=langlinks&lllang=pt&lllimit=500&redirects=1&titles=" + Http.enc(part.joinToString("|") { it.value })) }["query"]
                val to = HashMap<String, String>()
                for (k in listOf("normalized", "redirects")) q[k].list.forEach { r -> val from = r["from"].str; val t = r["to"].str; if (from != null && t != null) to[from] = t }
                val pt = q["pages"].list.associate { it["title"].str.orEmpty() to it["langlinks"][0]["title"].str.orEmpty() }
                for ((id, title) in part) { val n = to[title] ?: title; found[mark + id] = pt[to[n] ?: n].orEmpty() }
            }
            names = names.copy(pt = found); write("nomes", Names.serializer(), names)
        }
        // O nome à vista é o daqui, quando algum campeonato já lido o traz.
        val shown = HashMap<String, String>()
        (listOfNotNull(near) + seasons.values).forEach { x -> x.clubs.forEach { shown.putIfAbsent(it.id, it.name) } }
        Badges.popular.forEach { shown.putIfAbsent(it.id, it.name) }
        val byName = (near?.clubs.orEmpty()).associateBy { Club.key(it.name) }
        val titles = HashMap<String, String>(); val said = HashMap<String, Club>()
        fun here(c: Club): Club {
            if (c.id.startsWith(OWN)) return Club(c.id.drop(1), c.name)
            // O nome da página principal vem antes: no campeonato feminino, o endereço das rodadas às vezes é o do time masculino.
            if (lang == "es") called[Club.key(c.name)]?.let { return it }
            sure(c.id)?.takeIf { c.id in s.articles }?.let { k -> if (k.team.article.isNotEmpty()) titles[k.team.id] = k.team.article; return Club(k.team.id, k.team.name) }
            if (lang == "es") Latin.named(c.name, s.cup, called)?.let { return it }
            val pt = names.pt[mark + c.id].orEmpty(); val id = if (pt.isEmpty()) c.id else Club.key(pt)
            if (lang == "es" && id !in shown) { if (pt.isNotEmpty()) titles[id] = pt; return Club(id, Latin.short(c.name)) }
            if (pt.isNotEmpty()) titles[id] = pt
            return if (id !in shown) byName[Club.key(c.name)] ?: Club(id, c.name) else Club(id, shown[id] ?: c.name)
        }
        val done = HashMap<String, Club>()
        fun to(c: Club) = if (c.id.isEmpty()) said[c.name] ?: here(c) else done.getOrPut("${c.id}|${c.name}") { here(c) }
        // Primeiro os da classificação, que são clubes diferentes; os outros nomes da página podem ser os mesmos, escritos de outro jeito.
        for (c in s.tables.flatMap { t -> t.rows.map { it.club } }.distinctBy { it.id }) { said[c.name] = to(c); if (near == null) called.putIfAbsent(Club.key(c.name), said.getValue(c.name)) }
        for (c in s.clubs) if (c.name !in said) { said[c.name] = to(c); if (near == null) called.putIfAbsent(Club.key(c.name), said.getValue(c.name)) }
        // A artilharia só diz o nome do clube, e os quadros da página também: eles acompanham o que mudou.
        val out = Diff.rename(s, ::to)
        val other = said.filter { (n, c) -> n != c.name && c.name.isNotEmpty() }.entries.sortedByDescending { it.key.length }
        fun line(l: String) = other.firstOrNull { l == it.key || l.startsWith(it.key + " (") }?.let { it.value.name + l.substring(it.key.length) } ?: l
        return out.copy(articles = titles, facts = out.facts.mapValues { (_, v) -> v.lines().joinToString("\n", transform = ::line) })
    }

    // ---------------------------------------------------------------- os times

    /** Os clubes que se podem escolher: os mais procurados, os dos países vizinhos e todos os dos campeonatos já lidos. */
    fun known(): List<Team> {
        val out = LinkedHashMap<String, Team>(); Badges.popular.forEach { out[it.id] = it }; Latin.all.forEach { out.putIfAbsent(it.team.id, it.team) }
        seasons.filterKeys { !it.startsWith("clube|") }.values.forEach { s -> s.clubs.forEach { c -> if (c.id !in out) out[c.id] = team(c, s) } }
        return out.values.toList()
    }

    /** Um clube de uma temporada, como time que se pode escolher. */
    fun team(c: Club, s: Season): Team = Latin.of(c.id)?.team ?: Team(c.id, c.name, s.articles[c.id].orEmpty(), Cups.of(s.cup)?.takeIf { it.rounds.isNotEmpty() || it.spanish }?.id.orEmpty())

    /** De que país é cada clube conhecido, para o Barcelona de Guayaquil não ser confundido com o da Espanha. */
    fun lands(): Map<String, String> {
        val out = HashMap<String, String>(); Latin.all.forEach { out[it.team.id] = Cups.of(it.cup)!!.where }; Badges.popular.forEach { out[it.id] = Badges.land(it) }
        for (s in seasons.values) { val land = Cups.of(s.cup)?.land.orEmpty(); if (land.isNotEmpty()) s.clubs.forEach { out.putIfAbsent(it.id, land) } }
        return out
    }

    /** O campeonato nacional de um clube dos países vizinhos: é dele que vêm os jogos, porque quase nenhum tem uma página só da temporada. */
    fun homes(team: Team): List<Cup> = listOfNotNull(Cups.of(Latin.of(team.id)?.cup ?: team.cup))

    private fun labels(): List<Pair<String, ClosedRange<LocalDate>>> {
        val t = today(); val m = t.monthValue; val w = if (m >= 7) t.year else t.year - 1
        fun year(y: Int) = "$y" to LocalDate.of(y, 1, 1)..LocalDate.of(y, 12, 31)
        fun winter(y: Int) = "$y–${(y + 1) % 100}" to LocalDate.of(y, 6, 20)..LocalDate.of(y + 1, 6, 30)
        // Na virada, a página que acabou ainda diz os últimos jogos do time, e a do ano que vem já diz os primeiros.
        return listOfNotNull(if (m == 12) year(t.year + 1) else null, year(t.year), if (m <= 2) year(t.year - 1) else null, winter(w), if (m in 7..8) winter(w - 1) else null)
    }

    /** Traz o que já se sabe dos jogos de um time, sem pedir nada à internet. */
    suspend fun bring(team: Team) { open(); for ((label, _) in labels()) { val k = "clube|${team.id}|$label"; if (seasons[k] == null) withContext(Dispatchers.IO) { read(file(k), Season.serializer()) }?.let { seasons[k] = it; turn++ } } }

    /**
     * Lê a página da temporada de um clube, que traz todos os jogos dele com data, hora e gols, em todos os campeonatos. Nem todo clube
     * tem uma: os menores ficam só com o que os campeonatos dizem.
     */
    suspend fun load(team: Team, force: Boolean = false): List<Pair<Season?, Season>> {
        open()
        val busyKey = "clube|${team.id}"; if (busy[busyKey] == true) return emptyList()
        val out = ArrayList<Pair<Season?, Season>>()
        bring(team)
        if (resting || !force && now() - (checked[busyKey] ?: 0) < 240) return emptyList()
        busy[busyKey] = true
        try {
            for (cup in homes(team)) follow(cup, only = true)
            val pages = find(team); if (pages.isEmpty()) { checked[busyKey] = now(); lost.remove(busyKey); return emptyList() }
            val stamps = look("en", pages.map { it.second })
            for ((label, title) in pages) {
                val key = "$busyKey|$label"; val old = seasons[key]; val p = stamps[title] ?: continue
                if (old != null && old.changed == p.touched) continue
                val days = labels().firstOrNull { it.first == label }?.second ?: continue
                val zone = homes(team).firstOrNull()?.zone ?:  ZoneId.of(if (label.length > 4) "Europe/Paris" else "America/Sao_Paulo")
                val text = html("en", p.title)
                val raw = withContext(Dispatchers.Default) { WikiRead(text, days.start, days.endInclusive, zone, club = true).season("clube", label, p.title) }
                val s = home(own(raw, team)).copy(changed = p.touched, read = now(), tables = emptyList(), scorers = emptyList(), assists = emptyList(), cross = emptyList(), climb = emptyMap(), facts = emptyMap(), air = emptyList(), ties = emptyList())
                seasons[key] = s; turn++; if (old != null) news?.invoke(old, s); write(file(key), Season.serializer(), s); out += old to s
            }
            checked[busyKey] = now(); lost.remove(busyKey)
        } catch (x: CancellationException) { throw x } catch (x: Exception) { android.util.Log.w("FG", "time ${team.name}", x); if (!resting) lost[busyKey] = true } finally { busy.remove(busyKey) }
        return out
    }

    /** Na página do próprio clube, o nome dele não leva a lugar nenhum: é quem está em todos os jogos. */
    private fun own(s: Season, team: Team): Season {
        val me = s.games.flatMap { listOf(it.home, it.away) }.groupingBy { it.id }.eachCount().maxByOrNull { it.value }?.key ?: return s
        val mine = Club(OWN + team.id, team.name)
        return Diff.rename(s) { c -> if (c.id == me) mine else c }
    }

    /** Os títulos das páginas de temporada de um clube, guardados depois de achados. */
    private suspend fun find(team: Team): List<Pair<String, String>> {
        if (homes(team).any { it.spanish }) return emptyList()
        val t = now(); val out = ArrayList<Pair<String, String>>(); var seasonsKnown = names.seasons; var tried = names.tried
        val open = labels().map { it.first }.filter { l -> val k = "${team.id}|$l"; seasonsKnown[k]?.let { out += l to it }; seasonsKnown[k] == null && t - (tried[k] ?: 0) > 86_400 }
        if (open.isEmpty()) return out
        val sure = Latin.of(team.id)
        val english = seasonsKnown["${team.id}|en"] ?: sure?.english ?: team.article.takeIf { it.isNotEmpty() }?.let { a ->
            wiki { web("${host("pt")}&action=query&prop=langlinks&lllang=en&redirects=1&titles=" + Http.enc(a)) }["query"]["pages"][0]["langlinks"][0]["title"].str
        } ?: team.name
        seasonsKnown = seasonsKnown + ("${team.id}|en" to english)
        val straight = look("en", open.map { "$it $english season" })
        for (l in open) {
            val title = straight["$l $english season"]?.title ?: if (homes(team).isEmpty()) search(l, english, team.name) else null // Com "Club Nacional", a busca acharia o de outro país.
            tried = tried + ("${team.id}|$l" to t)
            if (title != null) { seasonsKnown = seasonsKnown + ("${team.id}|$l" to title); out += l to title }
        }
        names = names.copy(seasons = seasonsKnown, tried = tried); write("nomes", Names.serializer(), names)
        return out
    }

    private suspend fun search(label: String, english: String, name: String): String? {
        val hits = wiki { web("${host("en")}&action=query&list=search&srlimit=8&srprop=&srsearch=" + Http.enc("intitle:\"$label\" intitle:season $name")) }["query"]["search"].list.mapNotNull { it["title"].str }
        return pick(hits, label, listOf(name, english))
    }

    /** Os jogos de um time em todos os campeonatos, sem repetição, do mais antigo para o mais novo. */
    fun agenda(team: Team): List<Fixture> {
        val out = ArrayList<Fixture>()
        val mine = seasons.filterKeys { it.startsWith("clube|${team.id}|") }.values.flatMap { it.games }
        val cups = seasons.values.filter { it.cup != "clube" && it.games.isNotEmpty() }
        val told = HashSet<String>()
        fun key(g: Game) = "${g.home.id}|${g.away.id}|${g.day}"
        for (s in cups) { val cup = Cups.of(s.cup) ?: continue; for (g in s.games) if ((team.isIt(g.home) || team.isIt(g.away)) && told.add(key(g))) out += Fixture(g, cup, cup.name, g.phase) }
        for (g in mine) if (told.add(key(g))) { val title = g.phase.substringBefore(" · "); val cup = Cups.named(title); out += Fixture(g, cup, cup?.name ?: Cups.title(title), g.phase.substringAfter(" · ", "")) }
        return out.sortedWith(compareBy({ it.game.day.ifEmpty { "0" } }, { it.game.at }))
    }

    /** Os jogos com data de todos os campeonatos já lidos, sem repetição: os dos últimos dias, do mais novo para trás, e os que vêm por aí. */
    fun around(now: Long): Pair<List<Fixture>, List<Fixture>> {
        val all = ArrayList<Fixture>(); val told = HashSet<String>()
        fun add(g: Game, cup: Cup?, title: String, stage: String) { val at = Diff.stamp(g); if (g.day.isNotEmpty() && at in now - 4 * 86_400..now + 45 * 86_400 && told.add("${g.home.id}|${g.away.id}|${g.day}")) all += Fixture(g, cup, title, stage) }
        // Dos países vizinhos vêm todas as rodadas: aqui, elas só entram para quem acompanha o campeonato ou tem um time nele.
        val mine = pinned.toSet() + teams.flatMap(::homes).map { it.id }
        for (s in seasons.values.filter { it.cup != "clube" }) { val cup = Cups.of(s.cup) ?: continue; if (cup.rounds.isEmpty() && !cup.spanish || cup.id in mine) for (g in s.games) add(g, cup, cup.name, g.phase) }
        for (s in seasons.values.filter { it.cup == "clube" }) for (g in s.games) { val title = g.phase.substringBefore(" · "); val cup = Cups.named(title); add(g, cup, cup?.name ?: Cups.title(title), g.phase.substringAfter(" · ", "")) }
        val (done, open) = all.partition { it.game.done }
        return done.sortedByDescending { Diff.stamp(it.game) }.take(20) to open.filter { Diff.stamp(it.game) > now - Diff.LENGTH }.sortedBy { Diff.stamp(it.game) }.take(20)
    }

    /** Uma linha de trabalho só, em segundo plano: a leitura adiantada não disputa a TV com quem está mexendo nela. */
    private val hand by lazy { java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread({ runCatching { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND) }; r.run() }, "futebol").apply { isDaemon = true } }.asCoroutineDispatcher() }
    private val weak by lazy { val m = app.getSystemService(android.app.ActivityManager::class.java); val i = android.app.ActivityManager.MemoryInfo().also(m::getMemoryInfo); m.isLowRamDevice || i.totalMem < 1_500L * 1_048_576 || Runtime.getRuntime().availableProcessors() <= 2 }

    /**
     * Lê com calma, um por vez, a edição de agora de cada campeonato, para qualquer um deles abrir já pronto. Os de [first] vão na
     * frente; numa TV fraca, só eles e os dos times da pessoa são adiantados, e os outros são lidos quando se abrem.
     */
    suspend fun ready(first: List<Cup>) {
        if (!survey()) return
        val own = teams.flatMap { t -> homes(t).flatMap { listOf(it) + (if (it.group == Cup.Group.SOUTH) listOf("libertadores", "sul-americana") else listOf("concacaf")).mapNotNull(Cups::of) } + agenda(t).mapNotNull { it.cup } }
        val cups = (first + own + if (weak) emptyList() else Cups.all).distinct()
        // Primeiro o que cada cartão mostra; depois, na época da virada, as edições que vêm aí.
        for (only in listOf(true, false)) for (cup in cups) { follow(cup, calm = true, rest = 600, only = only); if (resting) return }
    }

    /** Os jogos de um campeonato, com os que só a página do time escolhido traz com data. */
    fun games(e: Edition): List<Game> {
        val s = season(e) ?: return emptyList(); val first = opens(e)
        val extra = seasons.filterKeys { it.startsWith("clube|") }.values.flatMap { it.games }.filter { g -> val d = g.date; d != null && d in first..e.last && Cups.named(g.phase.substringBefore(" · ")) === e.cup }.map { it.copy(phase = it.phase.substringAfter(" · ", "")) }
        return Diff.merge(s.games, extra)
    }

    companion object {
        /** A pausa depois de um pedido recusado por pressa, em segundos. */
        private const val REST = 60L
        /** Das páginas que a busca trouxe, a da temporada do clube principal: nem a do time feminino, nem a da base, nem a de outro clube. */
        internal fun pick(hits: List<String>, label: String, called: List<String>): String? {
            val sets = called.map { c -> Club.key(c).split(' ', '-').filter { it.length > 2 && it !in setOf("clube", "club", "esporte", "futebol", "football", "sport") } }.filter { it.isNotEmpty() }
            return hits.firstOrNull { h -> val k = Club.key(h); h.startsWith("$label ") && h.endsWith(" season") && OTHERS.none { it in k } && sets.any { s -> s.all { it in k } } }
        }
        /** Marca o próprio clube da página, que já está com o endereço daqui. */
        private const val OWN = "="
        private val OTHERS = listOf("women", "femen", "femin", "ladies", "reserve", "academy", "under-", "u20", "u-20", "ii season", " b season")
    }
}
