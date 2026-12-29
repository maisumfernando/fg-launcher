package com.fglauncher.app.football

import android.content.Context
import android.os.PowerManager
import androidx.compose.runtime.snapshotFlow
import com.fglauncher.app.Hub
import com.fglauncher.app.core.Http
import com.fglauncher.app.tools.Drawer
import com.fglauncher.app.ui.showScoreNow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Quem acompanha os jogos dos times escolhidos e avisa. Só trabalha com algum aviso ligado e com a tela acesa: longe dos jogos, uma
 * conferida a cada três horas; depois de um jogo, a cada dez minutos, até o resultado aparecer.
 */
class FootballWatch(private val hub: Hub) {
    private val repo get() = hub.football
    private var job: Job? = null
    /** Um aviso espera o outro sair da tela. */
    private val line = Mutex()
    /** Só nos testes: o relógio. */
    internal var clock: () -> Long = { Moment.now() }
    /** Só nos testes: recebe os avisos no lugar da tela. */
    internal var heard: ((Alert) -> Unit)? = null

    fun start() {
        if (job != null) return
        job = hub.scope.launch {
            Drawer.open(hub.app); repo.open(); repo.news = ::tell
            snapshotFlow { Triple(repo.telling, repo.told.map { it.id }, repo.tellGoals) }.distinctUntilChanged().collectLatest { (on, teams, _) -> if (on && teams.isNotEmpty()) watch() }
        }
    }

    private suspend fun watch() {
        var next = 0L; var before: List<LiveGame>? = null
        while (true) {
            if (!awake()) { before = null; delay(60_000); continue }
            val now = clock()
            try {
                if (now >= next) { check(); next = clock() + pause(clock()) }
                if (repo.tellStarts) line.withLock { Diff.starting(games(), repo.told, clock()).forEach { say(it) } }
                if (repo.liveAt.isNotEmpty() && repo.tellGoals && near(clock())) before = pulse(before)
            } catch (e: CancellationException) { throw e } catch (e: Exception) { android.util.Log.w("FG", "avisos de futebol", e) }
            delay(if (before != null) 30_000 else 60_000)
        }
    }

    private fun awake() = hub.app.getSystemService(Context.POWER_SERVICE).let { (it as? PowerManager)?.isInteractive != false }
    private fun games(): List<Game> = repo.told.flatMap { t -> repo.agenda(t).map { f -> f.game.copy(phase = listOf(f.title, f.stage).filter(String::isNotEmpty).joinToString(" · ")) } }

    /** Confere os times e os campeonatos em que eles estão. O que mudou chega por [tell]. */
    internal suspend fun check() {
        val teams = repo.told
        for (t in teams) repo.load(t)
        // Um time sem página própria só é achado dentro dos campeonatos, e para isso eles precisam estar na memória.
        if (teams.any { t -> repo.seasons.keys.none { it.startsWith("clube|${t.id}|") } }) repo.recall()
        teams.flatMap { t -> repo.homes(t) + repo.agenda(t).mapNotNull { it.cup } + Cups.all.filter { c -> repo.watched(c).any { e -> repo.season(e)?.clubs?.any(t::isIt) == true } } }.distinct().forEach { repo.follow(it, calm = true) }
    }

    /** Uma temporada mudou: os resultados novos dos times da pessoa viram avisos, um de cada vez. O mesmo resultado, vindo da página do clube e da do campeonato, tem o mesmo nome e sai uma vez só. */
    private fun tell(old: Season, new: Season) {
        if (!repo.tellResults) return
        val fresh = Diff.results(old, new, repo.told, clock()).map { a ->
            val title = a.phase.substringBefore(" · "); val cup = if (new.cup == "clube") Cups.named(title) else Cups.of(new.cup)
            a.copy(id = a.id.replaceFirst("|${new.cup}|", "|${cup?.id ?: title}|"), cup = cup?.name ?: Cups.title(title), phase = if (new.cup == "clube") a.phase.substringAfter(" · ", "") else a.phase)
        }
        if (fresh.isNotEmpty()) hub.scope.launch { line.withLock { fresh.take(4).forEach { say(it) } } }
    }

    /** Quanto esperar até a próxima conferida: pouco depois de um jogo sem resultado, bastante quando não há jogo por perto. */
    internal fun pause(now: Long): Long {
        val open = games().filter { !it.done && it.at > 0 }
        return when {
            open.any { now - it.at in Diff.LENGTH..(Diff.LENGTH + 5 * 3600) } -> 10 * 60
            open.any { it.at - now in -Diff.LENGTH..(8 * 3600) } -> 40 * 60
            else -> 3 * 3600
        }
    }

    /** Há jogo de um dos times agora, ou quase. */
    internal fun near(now: Long) = games().any { !it.done && it.at > 0 && now - it.at in -600..(Diff.LENGTH + 45 * 60) }

    /** Uma leitura do placar ao vivo. Devolve o que leu, para a próxima comparação. */
    internal suspend fun pulse(before: List<LiveGame>?): List<LiveGame>? {
        val now = runCatching { LiveRead.games(Http.within(10_000) { Http.json(repo.liveAt) }) }.getOrElse { if (it is CancellationException) throw it; return before }
        repo.live = now
        line.withLock { LiveRead.news(before, now, repo.told).forEach { say(it) } }
        return now
    }

    private suspend fun say(a: Alert) {
        if (hub.pact.refused) return
        val told = Drawer.text("futebol.avisados").split('\n')
        if (a.id in told) return
        Drawer.put("futebol.avisados", (listOf(a.id) + told).take(80).joinToString("\n"))
        heard?.let { it(a); return }
        showScoreNow(hub, a)
    }
}
