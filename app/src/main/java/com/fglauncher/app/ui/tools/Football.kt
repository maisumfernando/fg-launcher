package com.fglauncher.app.ui.tools

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.fglauncher.app.Hub
import com.fglauncher.app.core.k
import com.fglauncher.app.core.t
import com.fglauncher.app.football.Air
import com.fglauncher.app.football.Alert
import com.fglauncher.app.core.I18n
import com.fglauncher.app.football.Badges
import com.fglauncher.app.football.Club
import com.fglauncher.app.football.Cross
import com.fglauncher.app.football.Cup
import com.fglauncher.app.football.Cups
import com.fglauncher.app.football.Diff
import com.fglauncher.app.football.Edition
import com.fglauncher.app.football.Fixture
import com.fglauncher.app.football.FootballRepo
import com.fglauncher.app.football.Game
import com.fglauncher.app.football.Latin
import com.fglauncher.app.football.Moment
import com.fglauncher.app.football.Scorer
import com.fglauncher.app.football.Season
import com.fglauncher.app.football.Standing
import com.fglauncher.app.football.Standings
import com.fglauncher.app.football.Sums
import com.fglauncher.app.football.Team
import com.fglauncher.app.football.Tie
import com.fglauncher.app.football.WikiRead
import com.fglauncher.app.system.Floats
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.kit.Bud
import com.fglauncher.app.ui.kit.Busy
import com.fglauncher.app.ui.kit.Button
import com.fglauncher.app.ui.kit.Chip
import com.fglauncher.app.ui.kit.Empty
import com.fglauncher.app.ui.kit.Glyph
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Icon
import com.fglauncher.app.ui.kit.Line
import com.fglauncher.app.ui.kit.LocalModals
import com.fglauncher.app.ui.kit.Modals
import com.fglauncher.app.ui.kit.OnBack
import com.fglauncher.app.ui.kit.Pivot
import com.fglauncher.app.ui.kit.Qr
import com.fglauncher.app.ui.kit.Sheet
import com.fglauncher.app.ui.kit.Spots
import com.fglauncher.app.ui.kit.Txt
import com.fglauncher.app.ui.kit.body
import com.fglauncher.app.ui.kit.enterOn
import com.fglauncher.app.ui.kit.keepFocus
import com.fglauncher.app.ui.kit.lane
import com.fglauncher.app.ui.kit.rememberTouch
import com.fglauncher.app.ui.kit.tv
import com.fglauncher.app.ui.kit.type
import com.fglauncher.app.ui.showScore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private class InCup(val id: String)
private class InTeam(val team: Team)
private class Picking(val heart: Boolean)

/** Os campeonatos de futebol: a entrada, cada campeonato, cada time e a escolha dos times. */
@Composable
internal fun FootballTool(hub: Hub) {
    rememberDrawer()
    val repo = hub.football; val modals = LocalModals.current
    val trail = remember { mutableStateListOf<Any>() }
    /** O cartão de onde a pessoa saiu, para a volta cair nele. */
    var last by remember { mutableStateOf("") }
    OnBack(trail.isNotEmpty() && modals.stack.isEmpty()) { trail.removeAt(trail.lastIndex) }
    LaunchedEffect(Unit) { repo.open(); repo.recall(); while (true) { repo.ready((repo.pinned + FIRST).mapNotNull(Cups::of)); repo.teams.forEach { repo.load(it) }; delay(if (repo.lost["indice"] == true) 30_000 else 300_000) } }
    // Os jogos do time chegam sem esperar pela fila dos campeonatos.
    LaunchedEffect(repo.heart?.id, repo.followed.size) { repo.open(); repo.teams.forEach { repo.load(it) } }
    val toTeam: (Team) -> Unit = { trail += InTeam(it) }; val toCup: (Cup) -> Unit = { last = it.id; trail += InCup(it.id) }
    when (val at = trail.lastOrNull()) {
        is InCup -> Cups.of(at.id)?.let { CupScreen(hub, it, toTeam) }
        is InTeam -> TeamScreen(hub, at.team, toCup)
        is Picking -> PickTeam(hub, at.heart) { trail.removeAt(trail.lastIndex) }
        else -> Start(hub, last, toCup, { last = "time"; toTeam(it) }) { heart -> last = if (heart) "time" else "mais"; trail += Picking(heart) }
    }
}

/** O que o cartão da ferramenta diz sem ser aberto: o próximo jogo do time do coração. Usa só o que já está na TV. */
@Composable
internal fun footballNote(hub: Hub, team: Team): String? {
    val repo = hub.football
    LaunchedEffect(team.id) { repo.bring(team) }
    val next = remember(team, repo.turn) { Diff.next(repo.agenda(team).map { it.game }, team, Moment.now()) } ?: return null
    return "${gameTime(next)}: ${if (team.isIt(next.home)) next.away.name else next.home.name}"
}

// ---- A entrada ----

@Composable
private fun Start(hub: Hub, last: String, onCup: (Cup) -> Unit, onTeam: (Team) -> Unit, onPick: (Boolean) -> Unit) {
    val repo = hub.football; val modals = LocalModals.current; val c = Fg.c
    val heart = repo.heart; val others = repo.followed
    val pinned = repo.pinned
    val here = if (last.isEmpty()) "time" else last
    val start = rememberStart(Unit)
    val mine = remember(heart, others, repo.turn) { repo.teams.flatMap { t -> repo.agenda(t).mapNotNull { it.cup } }.distinct().sortedBy(Cups.all::indexOf) }
    val top = (pinned.mapNotNull(Cups::of) + mine).distinct()
    val soon = repo.soon
    LaunchedEffect(repo.turn) { repo.soon = withContext(Dispatchers.Default) { repo.around(Moment.now()) } }
    ToolFrame(t("Futebol")) {
        val rows = buildList { if (top.isNotEmpty()) add(k("Meus campeonatos") to top); Cup.Group.entries.forEach { g -> add(g.title to Cups.all.filter { it.group == g && (!it.rare || repo.editions(it).any { e -> repo.season(e)?.empty != true }) }) } }
        val at = rows.indexOfFirst { (_, l) -> l.any { it.id == here } }
        Pivot(0.36f) {
            LazyColumn(Modifier.fillMaxSize().keepFocus(), rememberLazyListState(if (at > 0) at + 1 + listOf(soon.first, soon.second).count { it.isNotEmpty() } else 0), PaddingValues(4.dp, 4.dp, 4.dp, 60.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                item(key = "time") {
                    Row(Modifier.fillMaxWidth().height(164.dp).keepFocus(), Arrangement.spacedBy(14.dp)) {
                        HeartCard(repo, heart, if (here == "time" || at < 0 && here != "mais") start else null, Modifier.weight(1f)) { if (heart == null) onPick(true) else onTeam(heart) }
                        Column(Modifier.width(330.dp).fillMaxHeight(), Arrangement.spacedBy(8.dp)) {
                            others.take(if (others.size > 2) 1 else 2).forEach { o -> SmallTeam(repo, o, Modifier.weight(1f)) { onTeam(o) } }
                            if (others.size > 2) Tile(Ic.users, t("Mais {0} times", others.size - 1), null, Modifier.weight(1f)) { modals.open { close -> Sheet(t("Times que você segue")) { LazyColumn { items(others, key = { it.id }) { o -> Line(o.name, lead = { Crest(o.name, 28.dp, id = o.id) }) { close(); onTeam(o) } } } } } }
                            if (others.size < 2) Tile(Ic.plus, t("Seguir outro time"), if (others.isEmpty()) t("Quantos você quiser") else null, Modifier.weight(1f), if (here == "mais") start else null) { onPick(false) }
                            Row(Modifier.weight(1f), Arrangement.spacedBy(8.dp)) {
                                if (others.size >= 2) Tile(Ic.plus, t("Seguir"), null, Modifier.weight(1f), if (here == "mais") start else null) { onPick(false) }
                                Tile(if (repo.telling) Ic.bell else Ic.bellOff, t("Avisos"), if (others.size >= 2) null else if (repo.telling) t("Ligados") else t("Desligados"), Modifier.weight(1f)) { modals.open { close -> AlertsSheet(hub, close) } }
                            }
                        }
                    }
                }
                if (repo.lost["indice"] == true && repo.seasons.isEmpty()) item(key = "rede") { Txt(t("Sem resposta da internet. Confira a conexão da TV."), Type.text, c.danger, Modifier.padding(4.dp)) }
                val live = repo.live.filter { it.on }
                if (live.isNotEmpty()) item(key = "agora") { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { Txt(t("Acontecendo agora"), Type.heading); LazyRow(Modifier.lane(), horizontalArrangement = Arrangement.spacedBy(12.dp)) { items(live, key = { it.id }) { g -> LiveCard(g.home, g.away, "${g.homeGoals} × ${g.awayGoals}", if (g.clock == "HT") t("Intervalo") else g.clock) } } } }
                val row: LazyListScope.(Int) -> Unit = { i ->
                    val (title, cups) = rows[i]
                    item(key = title) { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Txt(t(title), Type.heading, modifier = Modifier.padding(start = 4.dp))
                        LazyRow(Modifier.lane(), rememberLazyListState(if (i == at) cups.indexOfFirst { it.id == here }.coerceAtLeast(0) else 0), PaddingValues(horizontal = 4.dp, vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(cups, key = { it.id }) { cup -> CupCard(repo, cup, if (i == at && cup.id == here) start else null, { modals.open { close -> CupMenu(repo, cup, close) } }) { onCup(cup) } }
                        }
                    } }
                }
                // As tabelas vêm primeiro; os jogos de todos os campeonatos ficam logo abaixo da primeira fileira.
                row(0)
                if (soon.second.isNotEmpty()) item(key = "proximos") { GameLane(t("Próximos jogos"), soon.second, heart, others) { f -> modals.open { close -> GameSheet(hub, f.game.copy(phase = f.stage), f.title, close) } } }
                if (soon.first.isNotEmpty()) item(key = "ultimos") { GameLane(t("Últimos resultados"), soon.first, heart, others) { f -> modals.open { close -> GameSheet(hub, f.game.copy(phase = f.stage), f.title, close) } } }
                for (i in 1 until rows.size) row(i)
                item(key = "fonte") { Txt(t("Resultados da Wikipédia, atualizados por voluntários. Podem levar alguns minutos ou horas depois do jogo."), Type.small, c.muted, Modifier.padding(4.dp)) }
            }
        }
    }
}

private fun laneKey(f: Fixture) = "${f.game.home.id}|${f.game.away.id}|${f.game.day}"

/** Uma fileira de jogos de todos os campeonatos, com os dos times da pessoa em destaque. */
@Composable
private fun GameLane(title: String, list: List<Fixture>, heart: Team?, others: List<Team>, open: (Fixture) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    val mine = listOfNotNull(heart) + others; val c = Fg.c
    Txt(title, Type.heading, modifier = Modifier.padding(start = 4.dp))
    LazyRow(Modifier.lane(), contentPadding = PaddingValues(horizontal = 4.dp, vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(list.distinctBy(::laneKey), key = ::laneKey) { f ->
            val g = f.game; val touch = rememberTouch(); val heat = touch.heat; val my = mine.any { it.isIt(g.home) || it.isIt(g.away) }
            Column(Modifier.width(250.dp).height(112.dp).body(touch, 20.dp, if (my) lerp(c.surface, c.accent, 0.20f) else c.surface, sink = 0.02f).tv(touch, 20.dp, fill = true) { open(f) }.padding(horizontal = 14.dp, vertical = 10.dp), Arrangement.SpaceBetween) {
                Txt(gameTime(g), Type.small, c.accent, lines = 1, slide = touch.rested, heat = heat, hot = c.onAccent)
                for ((who, goals, won) in listOf(Triple(g.home, g.homeGoals, (g.homeGoals ?: 0) >= (g.awayGoals ?: 0)), Triple(g.away, g.awayGoals, (g.awayGoals ?: 0) >= (g.homeGoals ?: 0)))) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    Crest(who.name, 21.dp, id = who.id); Txt(who.name, Type.text, if (won) c.text else c.muted, Modifier.weight(1f), lines = 1, heat = heat, hot = if (won) c.onAccent else c.onAccentSoft); if (goals != null) Txt("$goals", Type.label, if (won) c.text else c.muted, lines = 1, heat = heat, hot = c.onAccent)
                }
                Txt(t(f.title), Type.small, c.muted, lines = 1, slide = touch.rested, heat = heat, hot = c.onAccentSoft)
            }
        }
    }
}

/** O que se abre primeiro para quem ainda não escolheu nada. */
private val FIRST = listOf("serie-a", "copa-do-brasil", "libertadores", "champions")

@Composable
private fun HeartCard(repo: FootballRepo, team: Team?, requester: FocusRequester?, modifier: Modifier, onClick: () -> Unit) {
    val touch = rememberTouch(); val c = Fg.c; val heat = touch.heat
    Row(modifier.fillMaxHeight().body(touch, 26.dp, c.surface, sink = 0.014f).tv(touch, 26.dp, fill = true, requester = requester, onClick = onClick).padding(horizontal = 22.dp), Arrangement.spacedBy(20.dp), Alignment.CenterVertically) {
        if (team == null) {
            Icon(Ic.heart, 54.dp, c.accent, true, heat = heat, hot = c.onAccent)
            Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) { Txt(t("Escolha o time do coração"), Type.title, lines = 1, heat = heat, hot = c.onAccent); Txt(t("O próximo jogo, os resultados e a posição dele aparecem aqui"), Type.text, c.muted, lines = 2, heat = heat, hot = c.onAccentSoft) }
            return@Row
        }
        val games = remember(team, repo.turn) { repo.agenda(team) }
        val now = Moment.now()
        val next = remember(games) { Diff.next(games.map { it.game }, team, now) }; val prior = remember(games) { Diff.last(games.map { it.game }, team) }
        Crest(team.name, 104.dp, id = team.id)
        Column(Modifier.weight(1f), Arrangement.spacedBy(5.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) { Txt(team.name, Type.title, modifier = Modifier.weight(1f, false), lines = 1, heat = heat, hot = c.onAccent); FormDots(form(games, team)) }
            fun name(g: Game) = games.firstOrNull { it.game === g }?.title.orEmpty()
            if (next != null) { Txt(t("Próximo: {0} × {1}", next.home.name, next.away.name), Type.label, c.accent, lines = 1, slide = touch.rested, heat = heat, hot = c.onAccent); Txt(listOf(gameTime(next), t(name(next))).filter(String::isNotEmpty).joinToString(" · "), Type.text, c.muted, lines = 1, slide = touch.rested, heat = heat, hot = c.onAccentSoft) }
            // Entre uma temporada e outra, ou quando a página ainda não diz os dias, a posição no campeonato ocupa o lugar do próximo jogo.
            val spot = remember(team, repo.turn) { Cups.all.filter { it.land.isNotEmpty() && it.group != Cup.Group.STATES }.firstNotNullOfOrNull { cup -> repo.current(cup)?.let(repo::season)?.let { s -> s.clubs.firstOrNull(team::isIt)?.let { s.row(it.id) }?.let { cup to it.second } } } }
            if (next == null && spot != null && spot.second.played > 0) Txt(listOf(t("{0}º", spot.second.pos), t(spot.first.short), t("{0} pontos em {1} jogos", spot.second.points, spot.second.played)).joinToString(" · "), Type.label, c.accent, lines = 1, slide = touch.rested, heat = heat, hot = c.onAccent)
            if (prior != null) Txt(t("Último: {0} {1} {2}", prior.home.name, "${prior.homeGoals} × ${prior.awayGoals}", prior.away.name), Type.text, c.text, lines = 1, slide = touch.rested, heat = heat, hot = c.onAccent)
            if (next == null && prior == null && spot == null) Txt(if (repo.busy["clube|${team.id}"] == true || repo.busy["indice"] == true) t("Buscando os jogos…") else t("Nenhum jogo com data ainda"), Type.text, c.muted, lines = 1, heat = heat, hot = c.onAccentSoft)
        }
    }
}

private fun form(games: List<Fixture>, team: Team): List<Int> = games.map { it.game }.filter { it.done && it.day.isNotEmpty() }.takeLast(5).mapNotNull { g -> if (team.isIt(g.home)) g.outcome(g.home.id) else g.outcome(g.away.id) }

@Composable
private fun SmallTeam(repo: FootballRepo, team: Team, modifier: Modifier, onClick: () -> Unit) {
    val touch = rememberTouch(); val c = Fg.c
    val next = remember(team, repo.turn) { Diff.next(repo.agenda(team).map { it.game }, team, Moment.now()) }
    Row(modifier.fillMaxWidth().body(touch, 18.dp, c.glassLow, sink = 0.02f).tv(touch, 18.dp, fill = true, onClick = onClick).padding(horizontal = 14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Crest(team.name, 32.dp, id = team.id)
        Column(Modifier.weight(1f)) { Txt(team.name, Type.label, lines = 1, heat = touch.heat, hot = c.onAccent); if (next != null) Txt("${gameTime(next)} · ${if (team.isIt(next.home)) next.away.name else next.home.name}", Type.small, c.muted, lines = 1, slide = touch.rested, heat = touch.heat, hot = c.onAccentSoft) }
    }
}

@Composable
private fun Tile(glyph: Glyph, title: String, note: String?, modifier: Modifier, requester: FocusRequester? = null, onClick: () -> Unit) {
    val touch = rememberTouch(); val c = Fg.c
    Row(modifier.fillMaxSize().body(touch, 18.dp, c.glassLow, sink = 0.02f).tv(touch, 18.dp, fill = true, requester = requester, onClick = onClick).padding(horizontal = 14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Icon(glyph, 22.dp, c.accent, heat = touch.heat, hot = c.onAccent)
        Column(Modifier.weight(1f)) { Txt(title, Type.label, lines = 1, slide = touch.rested, heat = touch.heat, hot = c.onAccent); if (note != null) Txt(note, Type.small, c.muted, lines = 1, heat = touch.heat, hot = c.onAccentSoft) }
    }
}

@Composable
private fun LiveCard(home: String, away: String, score: String, clock: String) {
    val touch = rememberTouch(); val c = Fg.c
    Row(Modifier.width(330.dp).height(66.dp).body(touch, 20.dp, c.surface, sink = 0.02f).tv(touch, 20.dp, fill = true) { }.padding(horizontal = 16.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Crest(home, 38.dp); Column(horizontalAlignment = Alignment.CenterHorizontally) { Txt(score, Type.title, lines = 1, heat = touch.heat, hot = c.onAccent); Txt(clock, Type.small, c.accent, lines = 1, heat = touch.heat, hot = c.onAccent) }; Crest(away, 38.dp)
    }
}

@Composable
private fun CupCard(repo: FootballRepo, cup: Cup, requester: FocusRequester?, onLong: () -> Unit, onClick: () -> Unit) {
    val touch = rememberTouch(); val c = Fg.c; val heat = touch.heat
    val e = repo.current(cup); val s = e?.let(repo::season)
    val lead = remember(s) { s?.let(::leader) }
    val tone = toneOf(cup.tone)
    Column(Modifier.width(212.dp).height(104.dp).body(touch, 22.dp, lerp(c.surface, tone, 0.20f), sink = 0.03f).tv(touch, 22.dp, fill = true, requester = requester, onLong = onLong, onClick = onClick).padding(horizontal = 16.dp, vertical = 13.dp), Arrangement.SpaceBetween) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            CupMark(cup.tone, 28.dp)
            Txt(t(cup.short), Type.heading, modifier = Modifier.weight(1f), lines = 1, slide = touch.rested, heat = heat, hot = c.onAccent)
            if (cup.id in repo.pinned) Icon(Ic.star, 13.dp, c.muted, true, heat = heat, hot = c.onAccentSoft)
        }
        Column {
            Txt(listOf(if (cup.where.isEmpty()) "" else t(cup.where), e?.let(repo::label).orEmpty()).filter(String::isNotEmpty).joinToString(" · "), Type.small, c.muted, lines = 1, heat = heat, hot = c.onAccentSoft)
            Txt(lead ?: t("Abrir a tabela"), Type.label, if (lead != null) c.text else c.muted, lines = 1, slide = touch.rested, heat = heat, hot = c.onAccent)
        }
    }
}

/** Quem está na frente ou já ganhou, para o cartão do campeonato. */
private fun leader(s: Season): String? {
    val half = s.tables.firstOrNull()?.title?.substringBefore(" · ").orEmpty()
    // Com dois campeões por ano, o do turno que passou dá a vez a quem está na frente deste.
    s.champion?.takeIf { it.isNotBlank() && (!s.halves || !it.endsWith(")") || it.endsWith("($half)")) }?.let { return t("Campeão: {0}", it) }
    if (s.halves) s.ties.lastOrNull { it.phase.startsWith("$half · ") && it.total.isNotEmpty() }?.let { return phaseWords(it.phase) }
    val r = (s.tables.singleOrNull() ?: s.tables.firstOrNull()?.takeIf { s.halves && it.title == half })?.rows?.firstOrNull()?.takeIf { it.played > 0 }
    if (r != null) return t("Líder: {0}", r.club.name)
    val now = Moment.now()
    s.games.filter { !it.done && it.day.isNotEmpty() && Diff.stamp(it) > now }.minByOrNull(Diff::stamp)?.let { return "${it.home.name} × ${it.away.name}" }
    // Numa taça de um jogo só, o placar diz tudo.
    if (s.tables.isEmpty() && s.games.size <= 2) s.games.lastOrNull { it.done }?.let { return "${it.home.name} ${it.homeGoals} × ${it.awayGoals} ${it.away.name}" }
    s.ties.lastOrNull { it.total.isNotEmpty() }?.let { return phaseWords(it.phase) }
    return null
}

@Composable
private fun CupMenu(repo: FootballRepo, cup: Cup, close: () -> Unit) = Sheet(t(cup.name), glyph = Ic.trophy) {
    val on = cup.id in repo.pinned
    Line(if (on) t("Tirar dos meus campeonatos") else t("Pôr nos meus campeonatos"), t("Os seus ficam na primeira fileira"), Ic.star) { repo.pinned = if (on) repo.pinned - cup.id else repo.pinned + cup.id; close() }
}

// ---- Um campeonato ----

private enum class Tab(val title: String) { TABLE(k("Tabela")), GAMES(k("Partidas")), TIES(k("Mata-mata")), SCORERS(k("Artilharia")), NUMBERS(k("Estatísticas")), AIR(k("Onde passa")), GUESS(k("Simular")) }

private fun tabs(s: Season, games: List<Game>): List<Tab> = buildList {
    // Numa copa só de mata-mata, a tabela é um resumo de todos: a chave vem na frente.
    val cup = s.ties.isNotEmpty() && s.tables.singleOrNull()?.title == WikiRead.GENERAL
    if (cup) add(Tab.TIES)
    if (s.tables.isNotEmpty()) add(Tab.TABLE)
    if (games.isNotEmpty() || s.cross.isNotEmpty()) add(Tab.GAMES)
    if (s.ties.isNotEmpty() && !cup) add(Tab.TIES)
    if (s.scorers.isNotEmpty() || s.assists.isNotEmpty()) add(Tab.SCORERS)
    if (guessable(s)) add(Tab.GUESS)
    if (s.facts.keys.any { it in FACTS } && s.started) add(Tab.NUMBERS)
    if (s.air.isNotEmpty()) add(Tab.AIR)
}

/** Dá para imaginar resultados quando é tudo numa tabela só, em turno e returno, e ainda falta jogo. */
private fun guessable(s: Season): Boolean { val t = s.tables.singleOrNull() ?: return false; val n = t.rows.size; return n >= 16 && s.cross.isNotEmpty() && s.cross.size > n && s.cross.size < n * (n - 1) && t.rows.all { it.played <= 2 * (n - 1) } && t.rows.sumOf { it.played } / 2 <= s.cross.size + n }

@Composable
private fun CupScreen(hub: Hub, cup: Cup, onTeam: (Team) -> Unit) {
    val repo = hub.football; val modals = LocalModals.current; val c = Fg.c
    var year by remember(cup.id) { mutableStateOf<Int?>(null) }
    val all = repo.editions(cup); val e = all.firstOrNull { it.year == year } ?: repo.current(cup)
    // Quem abre vê o que já estava guardado e, logo em seguida, o que mudou; com a tela aberta, confere-se de novo a cada cinco minutos.
    LaunchedEffect(e?.key, year) { while (true) { if (e == null) repo.survey(20) else if (year != null) repo.load(e) else repo.follow(cup); delay(if (e == null || repo.lost[e.key] == true) 30_000 else 300_000) } }
    val s = e?.let(repo::season); val games = remember(s, repo.turn) { e?.let(repo::games).orEmpty() }
    val tabs = remember(s, games.size) { s?.let { tabs(it, games) }.orEmpty() }
    var pick by remember(cup.id) { mutableStateOf<Tab?>(null) }
    val tab = pick?.takeIf { it in tabs } ?: tabs.firstOrNull()
    val busy = e == null && repo.lost["indice"] != true || e != null && (repo.busy[e.key] == true || s == null && repo.lost[e.key] != true)
    val start = rememberStart(tabs.isEmpty())
    ToolFrame(if (all.size == 1 && e != null) "${t(cup.name)} ${repo.label(e)}" else t(cup.name)) { Column(Modifier.fillMaxSize(), Arrangement.spacedBy(12.dp)) {
        // De onde quer que a seta venha, entra-se pela aba aberta.
        Row(Modifier.fillMaxWidth().enterOn { start }, Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            tabs.forEach { x -> Chip(t(x.title), x == tab, requester = if (x == tab) start else null) { pick = x } }
            Spacer(Modifier.weight(1f))
            if (all.size > 1) Chip(e?.let(repo::label).orEmpty(), false, Ic.calendar) { modals.open { close -> Sheet(t("Temporada")) { all.forEach { x -> Line(repo.label(x), value = if (repo.season(x)?.started == false) t("Ainda não começou") else null, glyph = if (x == e) Ic.check else Ic.calendar) { close(); year = x.year; pick = null } } } } }
            Bud(Ic.refresh, t("Atualizar"), requester = if (tabs.isEmpty()) start else null) { if (e != null) hub.scope.launch { if (year != null) repo.load(e, true) else repo.follow(cup, force = true); hub.toast(if (repo.lost[e.key] == true) t("Sem resposta agora. Fica o que já estava na TV.") else t("Conferido agora")) } }
            Bud(Ic.info, t("Sobre os dados")) { modals.open { close -> AboutData(s, close) } }
        }
        Box(Modifier.fillMaxWidth().weight(1f)) {
            when {
                s == null || tab == null -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                    if (busy) Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) { Busy(); Txt(t("Buscando a tabela mais nova…"), Type.text, c.muted) }
                    else if (s != null) Empty(Ic.calendar, t("A tabela ainda não saiu"), t("Ela aparece aqui sozinha quando os jogos forem marcados."))
                    else Empty(Ic.wifiOff, t("Sem resposta"), t("Confira a internet da TV e tente de novo."))
                }
                tab == Tab.TABLE -> TableTab(repo, s, games, onTeam)
                tab == Tab.GAMES -> GamesTab(hub, cup, s, games)
                tab == Tab.TIES -> TiesTab(hub, cup, s, games)
                tab == Tab.SCORERS -> ScorersTab(s)
                tab == Tab.NUMBERS -> NumbersTab(s)
                tab == Tab.AIR -> AirTab(hub, s.air)
                tab == Tab.GUESS -> GuessTab(repo, s)
            }
        }
        if (s != null) Row(Modifier.fillMaxWidth().height(20.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            if (busy) Busy(14.dp)
            Txt(if (busy) t("Conferindo se mudou alguma coisa…") else if (repo.lost[e.key] == true) t("Sem internet: mostrando o que foi lido {0}", ago(s.read)) else t("Conferido {0}", ago(repo.checked[e.key] ?: s.read)) + " · " + t("Fonte: Wikipédia, CC BY-SA"), Type.small, if (repo.lost[e.key] == true) c.danger else c.muted, lines = 1)
        }
    } }
}

@Composable
private fun AboutData(s: Season?, close: () -> Unit) = Sheet(t("Sobre os dados"), t("Tabelas, jogos e artilheiros vêm da Wikipédia, escritos por voluntários e livres para uso, com a licença CC BY-SA 4.0. Eles costumam ser atualizados logo depois dos jogos, mas podem atrasar ou ter erros."), glyph = Ic.info) {
    if (s != null && s.page.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
        val lang = if (Cups.of(s.cup)?.english == true) "en" else "pt"
        Qr("https://$lang.wikipedia.org/wiki/" + Uri.encode(s.page.replace(' ', '_')), 120.dp)
        Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) { Txt(s.page, Type.label, lines = 3); Txt(t("Aponte o celular para abrir a página, ver quem escreveu ou corrigir um erro."), Type.small, Fg.c.muted) }
    }
    Spacer(Modifier.height(8.dp))
    Button(t("Entendi"), primary = true) { close() }
}

// ---- Tabela ----

private val COLUMNS = listOf(k("PTS"), k("J"), k("V"), k("E"), k("D"), k("GP"), k("GC"), k("SG"), "%")
private val WIDE = 42.dp

@Composable
private fun TableTab(repo: FootballRepo, s: Season, games: List<Game>, onTeam: (Team) -> Unit) {
    val teams = repo.teams; val c = Fg.c
    val form = remember(s, games.size) { val x = s.copy(games = games); s.tables.flatMap { it.rows }.map { it.club.id }.distinct().associateWith { x.form(it) } }
    val shape = form.values.count { it.size >= 3 } * 2 >= form.size && form.isNotEmpty()
    // Com muitos grupos, o do time da pessoa abre à vista.
    val at = remember(s) { var i = 0; var found = 0; for (t in s.tables) { if (t.rows.any { r -> teams.any { it.isIt(r.club) } } && found == 0 && s.tables.size > 1) found = i; i += t.rows.size + 2 }; found }
    Pivot(0.4f) {
        LazyColumn(Modifier.fillMaxSize().keepFocus(), rememberLazyListState(at), PaddingValues(4.dp, 2.dp, 4.dp, 40.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            s.tables.forEachIndexed { n, table ->
                item(key = "cabeca$n") {
                    Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = if (n == 0) 0.dp else 12.dp).height(28.dp), Arrangement.Start, Alignment.CenterVertically) {
                        Txt(phaseText(table.title), Type.heading, modifier = Modifier.weight(1f), lines = 1)
                        if (shape) Txt(t("Últimos jogos"), Type.small, c.muted, Modifier.width(112.dp), lines = 1, align = TextAlign.Center)
                        COLUMNS.forEach { Txt(if (it == "%") it else t(it), Type.small, c.muted, Modifier.width(WIDE), lines = 1, align = TextAlign.Center) }
                    }
                }
                itemsIndexed(table.rows, key = { i, r -> "$n|$i|${r.club.id}" }) { _, r -> StandingRow(r, if (shape) form[r.club.id].orEmpty() else null, teams.any { it.isIt(r.club) }) { onTeam(repo.team(r.club, s)) } }
                item(key = "pe$n") { Legend(table) }
            }
        }
    }
}

@Composable
private fun Legend(table: Standings) {
    val zones = remember(table) { table.rows.mapNotNull { Zone.of(it.zone) }.distinct() }
    if (zones.isNotEmpty()) Row(Modifier.padding(start = 14.dp, top = 6.dp), Arrangement.spacedBy(18.dp)) { zones.forEach { z -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) { Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(Color(z.tone))); Txt(t(z.title), Type.small, Fg.c.muted, lines = 1) } } }
    else Spacer(Modifier.height(1.dp))
}

@Composable
private fun StandingRow(r: Standing, form: List<Int>?, mine: Boolean, moved: Int = 0, onClick: () -> Unit) {
    val touch = rememberTouch(); val c = Fg.c; val heat = touch.heat
    val zone = remember(r.zone) { Zone.of(r.zone) }
    Row(Modifier.fillMaxWidth().height(37.dp).body(touch, 12.dp, if (mine) lerp(c.surface, c.accent, 0.20f) else c.glassLow, sink = 0.01f).tv(touch, 12.dp, fill = true, onClick = onClick).padding(end = 14.dp), Arrangement.Start, Alignment.CenterVertically) {
        Box(Modifier.padding(start = 6.dp).width(4.dp).height(22.dp).clip(RoundedCornerShape(2.dp)).background(zone?.let { Color(it.tone) } ?: Color.Transparent))
        Txt("${r.pos}", Type.label, c.text, Modifier.width(38.dp), lines = 1, align = TextAlign.Center, heat = heat, hot = c.onAccent)
        Crest(r.club.name, 26.dp, id = r.club.id)
        Row(Modifier.weight(1f).padding(start = 10.dp, end = 6.dp), Arrangement.spacedBy(7.dp), Alignment.CenterVertically) {
            Txt(r.club.name, Type.label, c.text, Modifier.weight(1f, false), lines = 1, slide = touch.rested, heat = heat, hot = c.onAccent)
            if ('C' in r.mark) Icon(Ic.trophy, 14.dp, c.accent, true, heat = heat, hot = c.onAccent)
            if (moved != 0) Icon(if (moved > 0) Ic.up else Ic.down, 13.dp, if (moved > 0) Color(0xFF2F9E5B) else c.danger, true, heat = heat, hot = c.onAccent)
        }
        if (form != null) Box(Modifier.width(112.dp), Alignment.Center) { FormDots(form, 16.dp) }
        Txt("${r.points}", Type.label, c.accent, Modifier.width(WIDE), lines = 1, align = TextAlign.Center, heat = heat, hot = c.onAccent)
        listOf(r.played, r.won, r.drawn, r.lost, r.goals, r.against).forEach { Txt("$it", Type.text, c.text, Modifier.width(WIDE), lines = 1, align = TextAlign.Center, heat = heat, hot = c.onAccent) }
        // A marca segura o sinal à esquerda também nos idiomas que se leem da direita para a esquerda.
        Txt("\u200E" + if (r.balance > 0) "+${r.balance}" else "${r.balance}".replace('-', '−'), Type.text, c.text, Modifier.width(WIDE), lines = 1, align = TextAlign.Center, heat = heat, hot = c.onAccent)
        Txt(r.rate?.toString() ?: "–", Type.text, c.muted, Modifier.width(WIDE), lines = 1, align = TextAlign.Center, heat = heat, hot = c.onAccentSoft)
    }
}

// ---- Jogos ----

@Composable
private fun GamesTab(hub: Hub, cup: Cup, s: Season, games: List<Game>) {
    val repo = hub.football; val modals = LocalModals.current; val teams = repo.teams
    val mine: (Club) -> Boolean = { cl -> teams.any { it.isIt(cl) } }
    // As fases vêm na ordem dos dias; os grupos, que correm juntos, na ordem das letras.
    val phases = remember(games) {
        val all = games.sortedWith(compareBy({ it.day.ifEmpty { "9" } }, { it.at })).groupBy { it.phase }; val groups = all.keys.filter { it.startsWith("Grupo ") }.sorted().iterator()
        LinkedHashMap<String, List<Game>>().apply { for (k in all.keys) { val x = if (k.startsWith("Grupo ")) groups.next() else k; put(x, all.getValue(x)) } }
    }
    val now = Moment.now()
    // Abre na fase do próximo jogo; com tudo jogado, na última. Quem só tem resultados sem data começa por eles.
    val first = remember(games) { val next = games.filter { !it.done && it.day.isNotEmpty() && Diff.stamp(it) > now - Diff.LENGTH }.minByOrNull(Diff::stamp); (next ?: games.filter { it.done }.maxByOrNull(Diff::stamp))?.phase }
    val bare = s.cross.isNotEmpty() && s.cross.size > games.size
    var phase by remember(s.cup, s.label) { mutableStateOf<String?>(null) }
    val at = phase ?: if (bare && games.size < 5) CROSS else first ?: phases.keys.firstOrNull() ?: CROSS
    val keys = phases.keys.toList(); val chips = rememberLazyListState((keys.indexOf(at) - 1).coerceAtLeast(0))
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val open = remember { FocusRequester() }
        if (keys.size + (if (bare) 1 else 0) > 1) LazyRow(Modifier.fillMaxWidth().enterOn { open }, chips, PaddingValues(horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (bare) item(key = "todos") { Chip(t("Por time"), at == CROSS, Ic.shieldStar, if (at == CROSS) open else null) { phase = CROSS } }
            items(keys, key = { it.ifEmpty { "-" } }) { p -> Chip(phaseText(p).ifEmpty { t("Partidas") }, p == at, requester = if (p == at) open else null) { phase = p } }
        }
        if (at == CROSS) CrossList(repo, s) else {
            val list = phases[at].orEmpty()
            Pivot(0.4f) { LazyColumn(Modifier.fillMaxSize().keepFocus(), rememberLazyListState((list.indexOfFirst { !it.done } - 2).coerceAtLeast(0)), PaddingValues(4.dp, 2.dp, 4.dp, 30.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { items(list, key = { it.key + it.day }) { g -> GameRow(g, listOf(if (g.leg.isNotEmpty()) t(g.leg) else "", g.place.substringBefore(',')).filter(String::isNotEmpty).joinToString(" · ").ifEmpty { null }, mine = mine) { modals.open { close -> GameSheet(hub, g, cup.name, close) } } } } }
        }
    }
}

private const val CROSS = "\u0000"
/** As pernas de um confronto, que a leitura escreve assim. */
private val LEGS = listOf(k("Ida"), k("Volta"))

/** Os resultados que a fonte dá sem dia, mostrados pelo lado de um time: em casa e fora. */
@Composable
private fun CrossList(repo: FootballRepo, s: Season) {
    val rows = remember(s) { s.tables.flatMap { t -> t.rows.map { it.club } }.ifEmpty { s.clubs }.distinctBy { it.id } }
    val mine = rows.firstOrNull { cl -> repo.teams.any { it.isIt(cl) } }
    var club by remember(s.cup, s.label) { mutableStateOf(mine ?: rows.firstOrNull()) }
    val who = club ?: return; val c = Fg.c
    val home = s.cross.filter { it.home.id == who.id }.associateBy { it.away.id }; val away = s.cross.filter { it.away.id == who.id }.associateBy { it.home.id }
    Row(Modifier.fillMaxSize(), Arrangement.spacedBy(16.dp)) {
        val open = remember { FocusRequester() }
        LazyColumn(Modifier.width(236.dp).fillMaxHeight().enterOn { open }, rememberLazyListState((rows.indexOf(who) - 2).coerceAtLeast(0)), PaddingValues(4.dp, 2.dp, 4.dp, 30.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) { items(rows, key = { it.id }) { r -> PickRow(r, r.id == who.id, requester = if (r.id == who.id) open else null) { club = r } } }
        key(who.id) { LazyColumn(Modifier.weight(1f).fillMaxHeight().keepFocus(), contentPadding = PaddingValues(4.dp, 2.dp, 4.dp, 30.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            item(key = "cabeca") { Row(Modifier.fillMaxWidth().height(26.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) { Txt(t("Adversário"), Type.small, c.muted, Modifier.weight(1f)); Txt(t("Em casa"), Type.small, c.muted, Modifier.width(110.dp), align = TextAlign.Center); Txt(t("Fora"), Type.small, c.muted, Modifier.width(110.dp), align = TextAlign.Center) } }
            items(rows.filter { it.id != who.id && (it.id in home || it.id in away) }, key = { it.id }) { r -> ResultRow(r, home[r.id]?.let { it.homeGoals to it.awayGoals }, away[r.id]?.let { it.awayGoals to it.homeGoals }) }
        } }
    }
}

@Composable
private fun PickRow(club: Club, on: Boolean, note: String? = null, requester: FocusRequester? = null, onClick: () -> Unit) {
    val touch = rememberTouch(); val c = Fg.c
    Row(Modifier.fillMaxWidth().height(38.dp).body(touch, 12.dp, if (on) lerp(c.surface, c.accent, 0.20f) else c.glassLow, sink = 0.02f).tv(touch, 12.dp, fill = true, requester = requester, onClick = onClick).padding(horizontal = 10.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { Crest(club.name, 26.dp, id = club.id); Txt(club.name, Type.label, modifier = Modifier.weight(1f), lines = 1, slide = touch.rested, heat = touch.heat, hot = c.onAccent); if (note != null) Txt(note, Type.small, c.accent, lines = 1, heat = touch.heat, hot = c.onAccent) }
}

/** Um adversário e o placar em casa e fora, sempre com os gols do time escolhido primeiro. */
@Composable
private fun ResultRow(club: Club, home: Pair<Int, Int>?, away: Pair<Int, Int>?) {
    val touch = rememberTouch(); val c = Fg.c; val heat = touch.heat
    Row(Modifier.fillMaxWidth().height(38.dp).body(touch, 12.dp, c.glassLow, sink = 0.01f).tv(touch, 12.dp, fill = true) { }.padding(horizontal = 14.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Crest(club.name, 26.dp, id = club.id); Txt(club.name, Type.text, modifier = Modifier.weight(1f), lines = 1, heat = heat, hot = c.onAccent)
        for (r in listOf(home, away)) Row(Modifier.width(110.dp), Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) { if (r == null) Txt("–", Type.text, c.muted, heat = heat, hot = c.onAccentSoft) else { FormDots(listOf(r.first.compareTo(r.second))); Txt("${r.first} × ${r.second}", Type.label, lines = 1, heat = heat, hot = c.onAccent) } }
    }
}

/** Um jogo de perto: os gols, o estádio e o caminho para os melhores momentos. */
@Composable
internal fun GameSheet(hub: Hub, g: Game, cup: String, close: () -> Unit) = Sheet(listOf(t(cup), phaseText(g.phase)).filter(String::isNotEmpty).joinToString(" · "), listOf(gameTime(g, true), g.place).filter(String::isNotEmpty).joinToString(" · "), width = 560.dp) {
    val c = Fg.c
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
        Column(Modifier.width(170.dp), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) { Crest(g.home.name, 62.dp, id = g.home.id); Txt(g.home.name, Type.label, lines = 2, align = TextAlign.Center) }
        Column(horizontalAlignment = Alignment.CenterHorizontally) { Txt(if (g.homeGoals != null) "${g.homeGoals} × ${g.awayGoals}" else "×", Type.hero, lines = 1); if (g.shootHome != null) Txt(t("Pênaltis: {0} × {1}", g.shootHome, g.shootAway ?: 0), Type.small, c.muted) }
        Column(Modifier.width(170.dp), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) { Crest(g.away.name, 62.dp, id = g.away.id); Txt(g.away.name, Type.label, lines = 2, align = TextAlign.Center) }
    }
    if (g.goals.isNotEmpty()) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(20.dp)) {
        for (side in listOf(true, false)) Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp), if (side) Alignment.End else Alignment.Start) {
            g.goals.filter { it.home == side }.take(9).forEach { x -> Txt(listOf(x.who, if (x.minute.isEmpty()) "" else "${x.minute}'", if (x.own) t("(contra)") else if (x.penalty) t("(pênalti)") else "").filter(String::isNotEmpty).joinToString(" "), Type.small, c.muted, lines = 1) }
        }
    }
    Spacer(Modifier.height(10.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (g.done) Button(t("Melhores momentos"), Ic.play, primary = true) { close(); watch(hub, "${g.home.name} ${g.homeGoals} x ${g.awayGoals} ${g.away.name} melhores momentos ${g.day.take(4)}") }
        Button(t("Fechar")) { close() }
    }
}

/** Procura no YouTube, com o aplicativo dele se houver. */
private fun watch(hub: Hub, words: String) {
    val at = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(words)))
    val tv = hub.app.packageManager.getLaunchIntentForPackage(YOUTUBE) ?: hub.app.packageManager.getLeanbackLaunchIntentForPackage(YOUTUBE)
    if (!hub.tv.open(if (tv != null) at.setPackage(YOUTUBE) else at)) hub.toast(t("Nenhum aplicativo desta TV abre este vídeo."))
}
private const val YOUTUBE = "com.google.android.youtube.tv"

// ---- Mata-mata ----

@Composable
private fun TiesTab(hub: Hub, cup: Cup, s: Season, games: List<Game>) {
    val modals = LocalModals.current; val repo = hub.football
    // Cada torneio dentro do campeonato, como a Taça Rio, tem a sua chave.
    val sets = remember(s) { val keys = s.ties.filter { WikiRead.rank(it.phase) >= 10 && " · " in it.phase }.map { it.phase.substringBeforeLast(" · ") }.distinct(); listOf("") + keys }
    val main = remember(s) { bracket(s.ties, "") }
    val views = remember(s) { sets.filter { bracket(s.ties, it).isNotEmpty() }.map { "#$it" } + s.ties.map { it.phase }.distinct().filter { WikiRead.rank(it) < 10 } }
    var pick by remember(s.cup, s.label) { mutableStateOf<String?>(null) }
    val at = pick?.takeIf { it in views } ?: if (main.isNotEmpty() && main.any { l -> l.any { it.total.isNotEmpty() } }) "#" else if (s.halves) views.first() else views.lastOrNull { v -> !v.startsWith("#") } ?: views.firstOrNull() ?: return
    val open: (Tie) -> Unit = { x -> modals.open { close -> TieSheet(hub, cup, x, games, close) } }
    val mine: (Club) -> Boolean = { cl -> repo.teams.any { it.isIt(cl) } }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val here = remember { FocusRequester() }
        if (views.size > 1) LazyRow(Modifier.fillMaxWidth().enterOn { here }, contentPadding = PaddingValues(horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { items(views, key = { it }) { v -> Chip(if (v == "#") t("Chave final") else if (v.startsWith("#")) phaseText(v.drop(1)) else phaseText(v), v == at, requester = if (v == at) here else null) { pick = v } } }
        if (at.startsWith("#")) Bracket(bracket(s.ties, at.drop(1)), mine, open)
        else key(at) { LazyVerticalGrid(GridCells.Fixed(3), Modifier.fillMaxSize().keepFocus(), contentPadding = PaddingValues(4.dp, 2.dp, 4.dp, 30.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { items(s.ties.filter { it.phase == at }) { x -> TieCard(x, mine, Modifier.fillMaxWidth().height(62.dp)) { open(x) } } } }
    }
}

private val ROAD = listOf("Oitavas de final", "Quartas de final", "Semifinais", "Final")

/** As fases da chave, com cada confronto em frente ao que veio dele. */
internal fun bracket(ties: List<Tie>, set: String): List<List<Tie>> {
    val out = ArrayList<List<Tie>>()
    for (name in ROAD.reversed()) {
        val l = ties.filter { it.phase == if (set.isEmpty()) name else "$set · $name" }
        if (l.isEmpty()) { if (out.isEmpty()) continue else break }
        val next = out.firstOrNull()
        val sorted = if (next == null) l else { val left = l.toMutableList(); next.flatMap { n -> listOf(n.one, n.two).mapNotNull { cl -> left.firstOrNull { it.one.id == cl.id || it.two.id == cl.id }?.also { left -= it } } } + left }
        out.add(0, sorted)
    }
    return out
}

@Composable
private fun Bracket(rounds: List<List<Tie>>, mine: (Club) -> Boolean, open: (Tie) -> Unit) {
    val c = Fg.c
    Row(Modifier.fillMaxSize().keepFocus()) {
        rounds.forEachIndexed { i, l ->
            Column(Modifier.weight(1f).fillMaxHeight(), Arrangement.spacedBy(4.dp)) {
                Txt(phaseText(l[0].phase.substringAfterLast(" · ")), Type.small, c.muted, Modifier.fillMaxWidth(), lines = 1, align = TextAlign.Center)
                Column(Modifier.fillMaxWidth().weight(1f), Arrangement.SpaceAround) { l.forEach { x -> TieCard(x, mine, Modifier.fillMaxWidth().then(if (l.size > 6) Modifier.weight(1f, false).height(40.dp).padding(vertical = 1.dp) else Modifier.height(54.dp)), l.size > 6) { open(x) } } }
            }
            val next = rounds.getOrNull(i + 1)
            if (next != null) Canvas(Modifier.width(26.dp).fillMaxHeight().padding(top = 20.dp)) {
                if (l.size == next.size * 2) next.indices.forEach { n ->
                    val a = size.height * (2 * n + 0.5f) / l.size; val b = size.height * (2 * n + 1.5f) / l.size; val m = size.width / 2; val w = 1.5.dp.toPx()
                    listOf(Offset(4f, a) to Offset(m, a), Offset(4f, b) to Offset(m, b), Offset(m, a) to Offset(m, b), Offset(m, (a + b) / 2) to Offset(size.width - 4f, (a + b) / 2)).forEach { (x, y) -> drawLine(c.line, x, y, w, StrokeCap.Round) }
                }
            }
        }
    }
}

/** Os gols de cada lado num confronto, com os pênaltis entre parênteses. */
internal fun sides(total: String): Pair<String, String> {
    val n = Regex("(\\d+)–(\\d+)").findAll(total).toList(); if (n.isEmpty()) return "" to ""
    val pens = n.getOrNull(1)?.takeIf { '(' in total }
    return (n[0].groupValues[1] + (pens?.let { " (${it.groupValues[1]})" } ?: "")) to (n[0].groupValues[2] + (pens?.let { " (${it.groupValues[2]})" } ?: ""))
}

@Composable
private fun TieCard(x: Tie, mine: (Club) -> Boolean, modifier: Modifier, tight: Boolean = false, onClick: () -> Unit) {
    val touch = rememberTouch(); val c = Fg.c; val heat = touch.heat; val (a, b) = remember(x.total) { sides(x.total) }
    Column(modifier.body(touch, 14.dp, if (mine(x.one) || mine(x.two)) lerp(c.surface, c.accent, 0.20f) else c.surface, sink = 0.02f).tv(touch, 14.dp, fill = true, onClick = onClick).padding(horizontal = 10.dp, vertical = if (tight) 0.dp else 5.dp), Arrangement.SpaceEvenly) {
        listOf(Triple(x.one, a, x.ahead != 2), Triple(x.two, b, x.ahead != 1)).forEach { (who, goals, alive) ->
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(7.dp), Alignment.CenterVertically) {
                Crest(who.name, if (tight) 15.dp else 19.dp, id = who.id)
                Txt(who.name, if (tight) Type.small else Type.label.copy(fontSize = Type.text.fontSize), if (alive) c.text else c.muted, Modifier.weight(1f), lines = 1, slide = touch.rested, heat = heat, hot = if (alive) c.onAccent else c.onAccentSoft)
                Txt(goals, if (tight) Type.small else Type.label, if (alive && x.ahead > 0) c.accent else c.muted, lines = 1, heat = heat, hot = c.onAccent)
            }
        }
    }
}

@Composable
private fun TieSheet(hub: Hub, cup: Cup, x: Tie, games: List<Game>, close: () -> Unit) {
    val modals = LocalModals.current
    val met = games.filter { g -> (g.home.id == x.one.id && g.away.id == x.two.id || g.home.id == x.two.id && g.away.id == x.one.id) && (g.phase == x.phase || g.phase.substringAfterLast(" · ") == x.phase.substringAfterLast(" · ")) }.sortedBy { it.day }
    Sheet(phaseText(x.phase), when { x.ahead > 0 -> t("{0} passou", if (x.ahead == 1) x.one.name else x.two.name).takeIf { !x.phase.endsWith("Final") } ?: t("{0} foi campeão", if (x.ahead == 1) x.one.name else x.two.name); else -> null }, width = 640.dp, glyph = Ic.trophy) {
        val (a, b) = sides(x.total)
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
            Column(Modifier.width(190.dp), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) { Crest(x.one.name, 56.dp, id = x.one.id); Txt(x.one.name, Type.label, lines = 1, align = TextAlign.Center) }
            Txt(if (a.isEmpty()) "×" else "$a × $b", Type.title, lines = 1)
            Column(Modifier.width(190.dp), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) { Crest(x.two.name, 56.dp, id = x.two.id); Txt(x.two.name, Type.label, lines = 1, align = TextAlign.Center) }
        }
        if (met.isEmpty()) x.legs.forEachIndexed { i, l -> Txt("${if (i == 0) t("Ida") else t("Volta")}: ${l.replace("–", " × ")}", Type.text, Fg.c.muted) }
        met.forEach { g -> GameRow(g, if (g.leg.isNotEmpty()) t(g.leg) else g.place.substringBefore(',').ifEmpty { null }) { modals.open { c2 -> GameSheet(hub, g, cup.name, c2) } } }
        Spacer(Modifier.height(8.dp))
        Button(t("Fechar")) { close() }
    }
}

// ---- Artilharia, números e onde passa ----

@Composable
private fun ScorersTab(s: Season) = Row(Modifier.fillMaxSize(), Arrangement.spacedBy(20.dp)) {
    val ids = remember(s) { s.clubs.associate { it.name to it.id } }
    if (s.scorers.isNotEmpty()) ScorerList(t("Gols"), s.scorers, ids, Modifier.weight(1f))
    if (s.assists.isNotEmpty()) ScorerList(t("Assistências"), s.assists, ids, Modifier.weight(1f))
}

@Composable
private fun ScorerList(title: String, list: List<Scorer>, ids: Map<String, String>, modifier: Modifier) = Column(modifier, Arrangement.spacedBy(8.dp)) {
    val c = Fg.c; val most = list.maxOf { it.goals }.coerceAtLeast(1)
    Txt(title, Type.heading, modifier = Modifier.padding(start = 14.dp))
    Pivot(0.4f) { LazyColumn(Modifier.fillMaxSize().keepFocus(), contentPadding = PaddingValues(4.dp, 2.dp, 4.dp, 30.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { items(list) { x ->
        val touch = rememberTouch(); val heat = touch.heat
        Row(Modifier.fillMaxWidth().height(48.dp).body(touch, 14.dp, c.glassLow, sink = 0.01f).tv(touch, 14.dp, fill = true) { }.padding(horizontal = 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Txt("${x.pos}", Type.label, c.muted, Modifier.width(24.dp), lines = 1, align = TextAlign.Center, heat = heat, hot = c.onAccentSoft)
            Crest(x.club, 30.dp, id = ids[x.club].orEmpty())
            Column(Modifier.weight(1f)) { Txt(x.name, Type.label, lines = 1, slide = touch.rested, heat = heat, hot = c.onAccent); Txt(x.club, Type.small, c.muted, lines = 1, heat = heat, hot = c.onAccentSoft) }
            Canvas(Modifier.width(80.dp).height(6.dp)) { val h = heat.value.coerceIn(0f, 1f); val w = size.width * x.goals / most; val rtl = layoutDirection == LayoutDirection.Rtl; val round = CornerRadius(size.height / 2); drawRoundRect(lerp(c.line, c.onAccent.copy(alpha = 0.18f), h), cornerRadius = round); drawRoundRect(lerp(c.accent, c.onAccent, h), Offset(if (rtl) size.width - w else 0f, 0f), Size(w, size.height), round) }
            Txt("${x.goals}", Type.heading, c.accent, Modifier.width(32.dp), lines = 1, align = TextAlign.End, heat = heat, hot = c.onAccent)
        }
    } } }
}

private val FACTS = linkedMapOf("campeao" to k("Campeão"), "vice" to k("Vice-campeão"), "artilheiro" to k("Artilheiro"), "craque" to k("Melhor jogador"), "gols" to k("Gols"), "partidas" to k("Partidas"), "ataque" to k("Melhor ataque"), "defesa" to k("Melhor defesa"), "goleadas" to k("Maiores goleadas"), "publico" to k("Público"), "rebaixados" to k("Rebaixados"), "periodo" to k("Período"))
private val MARKS: Map<String, Glyph> = mapOf("campeao" to Ic.trophy, "vice" to Ic.star, "artilheiro" to Ic.soccer, "craque" to Ic.sparkle, "gols" to Ic.soccer, "partidas" to Ic.flag, "ataque" to Ic.fire, "defesa" to Ic.shield, "goleadas" to Ic.lightning, "publico" to Ic.users, "rebaixados" to Ic.down, "periodo" to Ic.calendar)

@Composable
private fun NumbersTab(s: Season) {
    val c = Fg.c
    val list = remember(s) {
        val f = LinkedHashMap(s.facts); val rows = s.tables.filter { it.rows.size >= 8 }.maxByOrNull { it.rows.size }?.rows.orEmpty().filter { it.played > 0 }
        if (rows.isNotEmpty()) { val a = rows.maxOf { it.goals }; val d = rows.minOf { it.against }; f.putIfAbsent("ataque", rows.filter { it.goals == a }.joinToString("\n") { it.club.name } + "\n$a"); f.putIfAbsent("defesa", rows.filter { it.against == d }.joinToString("\n") { it.club.name } + "\n$d") }
        FACTS.keys.mapNotNull { key -> f[key]?.let { key to it } }
    }
    LazyVerticalGrid(GridCells.Fixed(3), Modifier.fillMaxSize().keepFocus(), contentPadding = PaddingValues(4.dp, 2.dp, 4.dp, 30.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        items(list, key = { it.first }) { (key, v) ->
            val touch = rememberTouch(); val lines = v.lines()
            Column(Modifier.fillMaxWidth().height(128.dp).body(touch, 20.dp, c.surface, sink = 0.02f).tv(touch, 20.dp, fill = true) { }.padding(16.dp), Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { Icon(MARKS.getValue(key), 17.dp, c.accent, true, heat = touch.heat, hot = c.onAccent); Txt(t(FACTS.getValue(key)), Type.small, c.muted, lines = 1, heat = touch.heat, hot = c.onAccentSoft) }
                Txt(lines[0].trimEnd(':', ' '), Type.heading, lines = 2, heat = touch.heat, hot = c.onAccent)
                if (lines.size > 1) Txt(lines.drop(1).take(if (key == "goleadas") 2 else 3).joinToString(if (key == "goleadas") "\n" else ", "), Type.small, c.muted, lines = 3, heat = touch.heat, hot = c.onAccentSoft)
            }
        }
    }
}

/** Os aplicativos de TV que transmitem futebol no Brasil. */
private val APPS = listOf("cazétv" to YOUTUBE, "youtube" to YOUTUBE, "ge tv" to YOUTUBE, "getv" to YOUTUBE, "goat" to YOUTUBE, "globoplay" to "com.globo.globotv", "tv globo" to "com.globo.globotv", "sportv" to "com.globo.globotv", "premiere" to "com.globo.globotv", "prime video" to "com.amazon.amazonvideo.livingroom", "disney" to "com.disney.disneyplus", "espn" to "com.disney.disneyplus", "hbo" to "com.wbd.stream", "max" to "com.wbd.stream", "tnt" to "com.wbd.stream", "paramount" to "com.cbs.ca", "apple tv" to "com.apple.atve.androidtv.appletv")

@Composable
private fun AirTab(hub: Hub, air: List<Air>) {
    val pm = hub.app.packageManager
    LazyColumn(Modifier.fillMaxSize().keepFocus(), contentPadding = PaddingValues(4.dp, 2.dp, 4.dp, 30.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        items(air, key = { it.name }) { a ->
            val app = remember(a) { APPS.firstOrNull { (w, _) -> Club.key(w) in Club.key(a.name) }?.second }
            val go = remember(app) { app?.let { pm.getLeanbackLaunchIntentForPackage(it) ?: pm.getLaunchIntentForPackage(it) } }
            Line(a.name, a.what, Ic.tv, value = if (go != null) t("Abrir") else null) { if (go != null) hub.tv.open(go) else hub.toast(if (app != null) t("O aplicativo de {0} não está nesta TV", a.name) else t("Procure {0} nos canais da TV", a.name)) }
        }
    }
}

// ---- Simular ----

/** A pessoa escolhe o que daria nos jogos que faltam, e a tabela se refaz ao lado. Nada disso é guardado. */
@Composable
private fun GuessTab(repo: FootballRepo, s: Season) {
    val table = s.tables[0]; val c = Fg.c
    val picks = remember(s.cup, s.label) { mutableStateMapOf<String, Int>() }
    val rows = table.rows
    var club by remember(s.cup, s.label) { mutableStateOf(rows.firstOrNull { r -> repo.teams.any { it.isIt(r.club) } }?.club ?: rows.first().club) }
    val missing = remember(s) { Sums.missing(s, table) }
    val mine = missing.filter { it.first.id == club.id || it.second.id == club.id }
    val sum = remember(picks.toMap(), s) { Sums.simulate(rows, missing.mapNotNull { (h, a) -> picks["${h.id}|${a.id}"]?.let { r -> Cross(h, a, if (r == 1) 1 else 0, if (r == 2) 1 else 0) } }) }
    val modals = LocalModals.current
    Row(Modifier.fillMaxSize(), Arrangement.spacedBy(18.dp)) {
        Column(Modifier.weight(1f).fillMaxHeight(), Arrangement.spacedBy(8.dp)) {
            Row(Modifier.lane(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Chip(club.name, true, Ic.shieldStar) { modals.open { close -> Sheet(t("Jogos de que time?")) { LazyColumn(verticalArrangement = Arrangement.spacedBy(3.dp)) { items(rows, key = { it.club.id }) { r -> PickRow(r.club, r.club.id == club.id, "${missing.count { it.first.id == r.club.id || it.second.id == r.club.id }}") { close(); club = r.club } } } } } }
                if (picks.isNotEmpty()) Chip(t("Limpar"), false, Ic.undo) { picks.clear() }
                Txt(t("OK muda o resultado"), Type.small, c.muted, Modifier.weight(1f), lines = 1, align = TextAlign.End)
            }
            LazyColumn(Modifier.fillMaxSize().keepFocus(), contentPadding = PaddingValues(4.dp, 2.dp, 4.dp, 30.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(mine, key = { "${it.first.id}|${it.second.id}" }) { (h, a) -> val key = "${h.id}|${a.id}"; GuessRow(h, a, picks[key]) { val r = picks[key]; if (r == null) picks[key] = 1 else if (r == 1) picks[key] = 0 else if (r == 0) picks[key] = 2 else picks.remove(key) } }
            }
        }
        LazyColumn(Modifier.width(330.dp).fillMaxHeight().keepFocus(), contentPadding = PaddingValues(4.dp, 2.dp, 4.dp, 30.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            items(sum, key = { it.club.id }) { r ->
                val touch = rememberTouch(); val heat = touch.heat; val was = rows.first { it.club.id == r.club.id }; val up = rows.indexOf(was) - sum.indexOf(r); val zone = Zone.of(r.zone)
                Row(Modifier.animateItem().fillMaxWidth().height(32.dp).body(touch, 11.dp, if (r.club.id == club.id) lerp(c.surface, c.accent, 0.20f) else c.glassLow, sink = 0.01f).tv(touch, 11.dp, fill = true) { club = r.club }.padding(end = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    Box(Modifier.padding(start = 6.dp).width(4.dp).height(20.dp).clip(RoundedCornerShape(2.dp)).background(zone?.let { Color(it.tone) } ?: Color.Transparent))
                    Txt("${r.pos}", Type.label, modifier = Modifier.width(24.dp), lines = 1, align = TextAlign.Center, heat = heat, hot = c.onAccent); Crest(r.club.name, 22.dp, id = r.club.id)
                    Txt(r.club.name, Type.text, modifier = Modifier.weight(1f), lines = 1, heat = heat, hot = c.onAccent)
                    if (up != 0) { Icon(if (up > 0) Ic.up else Ic.down, 12.dp, if (up > 0) Color(0xFF2F9E5B) else c.danger, true, heat = heat, hot = c.onAccent); Txt("${Math.abs(up)}", Type.small, c.muted, lines = 1, heat = heat, hot = c.onAccentSoft) }
                    Txt("${r.points}", Type.label, c.accent, Modifier.width(34.dp), lines = 1, align = TextAlign.End, heat = heat, hot = c.onAccent)
                }
            }
        }
    }
}

@Composable
private fun GuessRow(home: Club, away: Club, pick: Int?, onClick: () -> Unit) {
    val touch = rememberTouch(); val c = Fg.c; val heat = touch.heat
    Row(Modifier.fillMaxWidth().height(42.dp).body(touch, 13.dp, c.glassLow, sink = 0.01f).tv(touch, 13.dp, fill = true, onClick = onClick).padding(horizontal = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Txt(home.name, if (pick == 1) Type.label else Type.text, if (pick == 1) c.accent else if (pick == null) c.text else c.muted, Modifier.weight(1f), lines = 1, align = TextAlign.End, heat = heat, hot = c.onAccent); Crest(home.name, 24.dp, id = home.id)
        Txt(when (pick) { null -> "×"; 0 -> t("Empate"); else -> t("Vence") }, Type.small, if (pick == null) c.muted else c.accent, Modifier.width(64.dp), lines = 1, align = TextAlign.Center, heat = heat, hot = c.onAccent)
        Crest(away.name, 24.dp, id = away.id); Txt(away.name, if (pick == 2) Type.label else Type.text, if (pick == 2) c.accent else if (pick == null) c.text else c.muted, Modifier.weight(1f), lines = 1, heat = heat, hot = c.onAccent)
    }
}

// ---- Um time ----

@Composable
private fun TeamScreen(hub: Hub, team: Team, onCup: (Cup) -> Unit) {
    val repo = hub.football; val modals = LocalModals.current; val c = Fg.c
    LaunchedEffect(team.id) { repo.load(team) }
    val heart = repo.heart?.id == team.id; val follow = repo.followed.any { it.id == team.id }
    val games = remember(team, repo.turn) { repo.agenda(team).filter { it.game.day.isNotEmpty() } }
    val now = Moment.now()
    val next = games.indexOfFirst { !it.game.done && Diff.stamp(it.game) > now - Diff.LENGTH }
    val places = remember(team, repo.turn) { Cups.all.mapNotNull { cup -> repo.current(cup)?.let(repo::season)?.let { s -> s.clubs.firstOrNull(team::isIt)?.let { cl -> Triple(cup, s, cl) } } } }
    val start = rememberStart(Unit)
    ToolFrame(team.name) {
        Row(Modifier.lane(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Chip(if (heart) t("Time do coração") else t("Marcar como time do coração"), heart, Ic.heart, start) { if (heart) repo.heart = null else { repo.heart = team; repo.followed = repo.followed.filter { it.id != team.id }; hub.toast(t("{0} é o time do coração", team.name)) } }
            if (!heart) Chip(if (follow) t("Seguindo") else t("Seguir"), follow, if (follow) Ic.check else Ic.plus) { repo.followed = if (follow) repo.followed.filter { it.id != team.id } else repo.followed + team }
            Chip(t("Melhores momentos"), false, Ic.play) { watch(hub, "${team.name} melhores momentos") }
        }
        Row(Modifier.fillMaxSize(), Arrangement.spacedBy(20.dp)) {
            LazyColumn(Modifier.width(300.dp).fillMaxHeight().keepFocus(), contentPadding = PaddingValues(4.dp, 2.dp, 4.dp, 30.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item(key = "escudo") { Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) { Crest(team.name, 84.dp, id = team.id); Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { Txt(t("Últimos jogos"), Type.small, c.muted); FormDots(form(games, team), 22.dp) } } }
                items(places, key = { it.first.id }) { (cup, s, cl) -> PlaceCard(cup, s, cl) { onCup(cup) } }
                if (places.isEmpty()) item(key = "nada") { Txt(t("Abra um campeonato em que ele joga para ver a posição aqui."), Type.text, c.muted) }
            }
            Column(Modifier.weight(1f).fillMaxHeight(), Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) { Txt(t("Calendário"), Type.heading); if (repo.busy["clube|${team.id}"] == true) Busy(16.dp) }
                if (games.isEmpty()) Txt(if (repo.busy["clube|${team.id}"] == true) t("Buscando os jogos…") else t("Este time não tem uma página com o calendário. Os jogos aparecem dentro de cada campeonato."), Type.text, c.muted)
                else { val at = if (next < 0) games.lastIndex else next; val state = rememberLazyListState((at - 2).coerceAtLeast(0)); LaunchedEffect(at) { state.scrollToItem((at - 2).coerceAtLeast(0)) }
                    Pivot(0.4f) { LazyColumn(Modifier.fillMaxSize().keepFocus(), state, PaddingValues(4.dp, 2.dp, 4.dp, 30.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) { itemsIndexed(games, key = { i, f -> "$i|${f.game.key}" }) { _, f -> GameRow(f.game, listOf(t(f.cup?.short ?: f.title), phaseText(f.stage)).filter(String::isNotEmpty).joinToString(" · "), mine = team::isIt) { modals.open { close -> GameSheet(hub, f.game, f.title, close) } } } } } }
            }
        }
    }
}

/** Como o time está num campeonato: a posição, a campanha em casa e fora, até onde ainda pode ir e a subida rodada a rodada. */
@Composable
private fun PlaceCard(cup: Cup, s: Season, club: Club, onClick: () -> Unit) {
    val touch = rememberTouch(); val c = Fg.c; val heat = touch.heat
    // Numa copa, o lugar no resumo geral diz pouco: vale até onde o time foi.
    val found = remember(s, club) { s.row(club.id)?.takeIf { it.first.title != WikiRead.GENERAL || s.ties.isEmpty() } }
    val x = remember(s, club) { s.ties.lastOrNull { it.one.id == club.id || it.two.id == club.id } }
    val road = x?.let { phaseText(it.phase) + if (it.ahead == 0) "" else if ((it.ahead == 1) == (it.one.id == club.id)) " · " + (if (it.phase == "Final") t("Campeão") else t("Passou")) else " · " + (if (it.phase == "Final") t("Vice-campeão") else t("Eliminado")) }
    Column(Modifier.fillMaxWidth().body(touch, 20.dp, c.surface, sink = 0.014f).tv(touch, 20.dp, fill = true, onClick = onClick).padding(16.dp), Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) { CupMark(cup.tone, 24.dp); Txt("${t(cup.name)} ${s.label}", Type.label, modifier = Modifier.weight(1f), lines = 1, slide = touch.rested, heat = heat, hot = c.onAccent) }
        if (x != null && road != null) Txt(road, Type.text, if (x.ahead > 0 && (x.ahead == 1) == (x.one.id == club.id)) c.accent else c.muted, lines = 1, slide = touch.rested, heat = heat, hot = c.onAccent)
        if (found == null) {
            return@Column
        }
        val (table, r) = found
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Txt(t("{0}º", r.pos), Type.hero, c.accent, lines = 1, heat = heat, hot = c.onAccent)
            Column { Txt(t("{0} pontos em {1} jogos", r.points, r.played), Type.text, lines = 1, heat = heat, hot = c.onAccent); Txt(t("{0} V · {1} E · {2} D", r.won, r.drawn, r.lost), Type.small, c.muted, lines = 1, heat = heat, hot = c.onAccentSoft); Zone.of(r.zone)?.let { Txt(t(it.title), Type.small, c.muted, lines = 1, heat = heat, hot = c.onAccentSoft) } }
        }
        if (r.played > 0) {
            val home = s.record(club.id, true); val away = s.record(club.id, false)
            if (home.first + home.second + home.third + away.first + away.second + away.third > 0) Txt(t("Em casa {0}V {1}E {2}D · Fora {3}V {4}E {5}D", home.first, home.second, home.third, away.first, away.second, away.third), Type.small, c.muted, lines = 1, heat = heat, hot = c.onAccentSoft)
            val reach = remember(s, club) { if (guessable(s)) Sums.reach(table.rows, club.id, Sums.rounds(s, table)) else null }
            if (reach != null && reach.left > 0) Txt(t("Faltam {0} jogos: pode terminar entre {1}º e {2}º", reach.left, reach.best, reach.worst), Type.small, c.muted, lines = 2, heat = heat, hot = c.onAccentSoft)
        }
        val climb = s.climb[club.id]
        if (climb != null && climb.size > 2) { val n = table.rows.size; Txt(t("Posição rodada a rodada"), Type.small, c.muted, heat = heat, hot = c.onAccentSoft); val ink = c.accent; val hot = c.onAccent; val grid = c.line
            Canvas(Modifier.fillMaxWidth().height(54.dp)) {
                fun p(i: Int) = Offset(size.width * i / (climb.size - 1), 3.dp.toPx() + (size.height - 6.dp.toPx()) * (climb[i] - 1) / (n - 1).coerceAtLeast(1))
                val h = heat.value.coerceIn(0f, 1f)
                listOf(0f, 1f).forEach { y -> val at = 3.dp.toPx() + (size.height - 6.dp.toPx()) * y; drawLine(lerp(grid, hot.copy(alpha = 0.3f), h), Offset(0f, at), Offset(size.width, at), 1.dp.toPx()) }
                for (i in 1 until climb.size) drawLine(lerp(ink, hot, h), p(i - 1), p(i), 2.5.dp.toPx(), StrokeCap.Round)
                drawCircle(lerp(ink, hot, h), 4.dp.toPx(), p(climb.lastIndex))
            } }
    }
}

// ---- Escolher um time ----

@Composable
private fun PickTeam(hub: Hub, heart: Boolean, done: () -> Unit) {
    val repo = hub.football; val modals = LocalModals.current; val c = Fg.c
    var find by remember { mutableStateOf("") }
    /** O país escolhido; vazio, todos. */
    var land by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val all = remember(repo.turn) { repo.known() }; val lands = remember(repo.turn) { repo.lands() }
    // Quem escolhe um país espera achar todos os times de lá, mesmo sem nunca ter aberto o campeonato.
    LaunchedEffect(land) {
        busy = false; if (land.isEmpty()) return@LaunchedEffect
        busy = true; try { for (cup in Cups.all) if (cup.land == land && cup.group != Cup.Group.STATES && !cup.rare && repo.current(cup)?.let(repo::season) == null) repo.follow(cup, only = true) } finally { busy = false }
    }
    val list = remember(all, lands, find, land, I18n.current) {
        val here = if (land.isEmpty()) all else all.filter { lands[it.id] == land }
        if (find.isBlank()) { val first = here.filter { Badges.popular.any { p -> p.id == it.id } || land.isNotEmpty() && Latin.of(it.id) != null }; first + (here - first.toSet()).sortedBy { Club.key(it.name) } }
        else { val f = Club.key(find); all.filter { x -> f in Club.key(x.name) || f in Club.key(x.article) || Latin.of(x.id)?.nick?.contains(f) == true || lands[x.id]?.let { f in Club.key(t(it)) } == true }.sortedBy { !Club.key(it.name).startsWith(f) } }
    }
    val start = rememberStart(find); val spots = remember { Spots() }
    ToolFrame(if (heart) t("Qual é o time do coração?") else t("Que time você quer seguir?")) {
        Row(Modifier.lane(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Chip(if (find.isBlank()) t("Procurar pelo nome") else find, find.isNotBlank(), Ic.search) { modals.type(t("Nome do time ou do país"), find) { find = it.trim(); if (find.isNotEmpty()) land = "" } }
            if (find.isNotBlank()) Chip(t("Mostrar todos"), false, Ic.x) { find = "" }
            if (busy) Busy(18.dp)
            Txt(t("A escolha fica só nesta TV"), Type.small, c.muted, Modifier.weight(1f), lines = 1, align = TextAlign.End)
        }
        if (find.isBlank()) LazyRow(Modifier.fillMaxWidth().enterOn { spots[land] }, contentPadding = PaddingValues(horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(LANDS, key = { it }) { x -> Chip(if (x.isEmpty()) t("Todos os países") else t(x), x == land, requester = spots[x]) { land = x } }
        }
        if (list.isEmpty()) Empty(Ic.search, if (busy) t("Buscando os times…") else t("Nenhum time com esse nome"), if (busy) "" else t("Abra o campeonato em que ele joga e procure de novo: os times dele passam a aparecer aqui."))
        else Pivot(0.35f) {
            key(find, land) { LazyVerticalGrid(GridCells.Fixed(5), Modifier.fillMaxSize().keepFocus(), contentPadding = PaddingValues(4.dp, 4.dp, 4.dp, 40.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(list.size, key = { list[it].id }) { i ->
                    val x = list[i]; val touch = rememberTouch(); val on = if (heart) repo.heart?.id == x.id else repo.teams.any { it.id == x.id }
                    Column(Modifier.fillMaxWidth().height(126.dp).body(touch, 20.dp, if (on) lerp(c.surface, c.accent, 0.20f) else c.surface, sink = 0.03f).tv(touch, 20.dp, fill = true, requester = if (i == 0) start else null) {
                        if (heart) { repo.heart = x; repo.followed = repo.followed.filter { it.id != x.id }; done(); offer(hub, modals, x) }
                        else { repo.followed = if (on) repo.followed.filter { it.id != x.id } else repo.followed + x; if (!on) hub.toast(t("Seguindo {0}", x.name)) }
                        hub.scope.launch { repo.load(x) }
                    }.padding(horizontal = 10.dp, vertical = 8.dp), Arrangement.spacedBy(4.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
                        Crest(x.name, 54.dp, id = x.id); Txt(x.name, Type.label, lines = 1, slide = touch.rested, align = TextAlign.Center, heat = touch.heat, hot = c.onAccent)
                        // Há um Barcelona na Espanha e outro no Equador, e um Nacional em cada vizinho.
                        Txt(lands[x.id]?.let { t(it) } ?: " ", Type.small, c.muted, lines = 1, align = TextAlign.Center, heat = touch.heat, hot = c.onAccentSoft)
                    }
                }
            } }
        }
    }
}

/** Os países que têm campeonato aqui, com o Brasil na frente e os vizinhos antes da Europa. */
private val LANDS: List<String> by lazy { listOf("") + listOf(Cup.Group.BRAZIL, Cup.Group.SOUTH, Cup.Group.NORTH, Cup.Group.EUROPE).flatMap { g -> Cups.all.filter { it.group == g }.map { it.land } }.filter { it.isNotEmpty() }.distinct() }

/** Escolhido o time, pergunta-se uma vez só sobre os avisos. */
private fun offer(hub: Hub, modals: Modals, team: Team) {
    val repo = hub.football; if (repo.telling) return
    modals.open { close ->
        Sheet(t("Avisar dos jogos do {0}?", team.name), t("Um aviso pequeno aparece por cima do que estiver na tela quando o jogo vai começar e quando o resultado sai. Dá para desligar quando quiser."), glyph = Ic.bell) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Button(t("Avisar"), Ic.bell, primary = true) { repo.tellResults = true; repo.tellStarts = true; close(); hub.toast(t("Avisos ligados")) }; Button(t("Agora não")) { close() } }
        }
    }
}

@Composable
private fun AlertsSheet(hub: Hub, close: () -> Unit) {
    rememberDrawer()
    val repo = hub.football
    Sheet(t("Avisos de futebol"), t("Aparecem por cima de qualquer aplicativo, só dos times que você escolheu."), glyph = Ic.bell, width = 520.dp) {
        LazyColumn(Modifier.weight(1f, false), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            item { Line(t("Resultado dos jogos"), t("Quando a tabela é atualizada, alguns minutos ou horas depois do jogo"), Ic.trophy, on = repo.tellResults) { repo.tellResults = !repo.tellResults } }
            item { Line(t("Jogo vai começar"), t("15 minutos antes, quando a hora já está marcada"), Ic.clock, on = repo.tellStarts) { repo.tellStarts = !repo.tellStarts } }
            // O gol na hora depende de um servidor de placar ao vivo. Enquanto ele não existe, a opção não aparece.
            if (repo.liveAt.isNotEmpty()) item { Line(t("Gol na hora"), t("Durante o jogo, com o placar"), Ic.soccer, on = repo.tellGoals) { repo.tellGoals = !repo.tellGoals } }
            item { Line(t("De todos os times que sigo"), t("Desligado, só os do time do coração"), Ic.users, on = repo.tellAll) { repo.tellAll = !repo.tellAll } }
            item { Line(t("Ver um exemplo"), glyph = Ic.eye) { val x = repo.heart?.name ?: "Flamengo"; val y = if (x == "Santos") "Grêmio" else "Santos"; showScore(hub, Alert(Alert.Kind.RESULT, x, y, "2 × 1", "1ª rodada", "Brasileirão Série A", "exemplo"), force = true) } }
            if (!Floats.can(hub)) item { Line(t("Permitir avisos por cima dos aplicativos"), t("Sem isso, eles só aparecem com o launcher na tela"), Ic.copy, tone = Fg.c.danger) { close(); hub.tv.openSettings(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, hub.app.packageName) } }
        }
        Spacer(Modifier.height(6.dp))
        Button(t("Pronto"), primary = true) { close() }
    }
}
