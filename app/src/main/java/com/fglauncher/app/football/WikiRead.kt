package com.fglauncher.app.football

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * Entende uma página de campeonato da Wikipédia. As páginas são escritas por muita gente, e cada campeonato tem a sua forma; o que
 * se repete são as tabelas: o cabeçalho diz o que cada coluna é. Quando uma tabela não é reconhecida, ela é deixada de lado, e o
 * resto da página continua valendo. [club] é a página da temporada de um clube, em que cada título é um campeonato diferente.
 * [spanish] é a página em espanhol de um campeonato, de onde vêm as rodadas, com o dia e a hora de cada jogo.
 */
internal class WikiRead(html: String, private val first: LocalDate, private val last: LocalDate, private val zone: ZoneId, private val club: Boolean = false, private val spanish: Boolean = false) {
    private val page = if (spanish) Page(html, ::home) else Page(html)
    /** O mesmo clube pode aparecer com dois endereços na mesma página; o nome à vista junta os dois. */
    private val ids = HashMap<String, String>()
    private val games = ArrayList<Game>()
    private val cross = LinkedHashMap<String, Cross>()
    private val ties = ArrayList<Tie>()
    private val tables = ArrayList<Triple<List<String>, Standings, Boolean>>()
    private var scorers = emptyList<Scorer>(); private var assists = emptyList<Scorer>()
    private val short = HashMap<String, Club>()
    private val climb = LinkedHashMap<String, List<Int>>()
    private var air = emptyList<Air>()
    private val facts = LinkedHashMap<String, String>()
    private val articles = HashMap<String, String>()
    /** Na página de um clube, o último campeonato que teve título próprio. */
    private var cup = ""
    /** O turno de que a página inteira trata, como "Apertura 2026 Liga MX final phase". */
    private var half = ""
    /** O turno da artilharia e o da tabela cruzada que já se leram: o seguinte toma o lugar deles. */
    private var struck = 0; private var crossed = ""

    fun season(cup: String, label: String, title: String): Season {
        if (!club) half = TURN.find(Club.key(title))?.let { TURNS[it.groupValues[1]] }.orEmpty()
        for (g in page.grids) runCatching { grid(g) }
        for (b in page.boxes) runCatching { box(b) }
        val parents = tables.filter { !it.third }.map { it.first.dropLast(1).lastOrNull().orEmpty() }.distinct().size > 1
        val named = tables.map { (path, s, general) ->
            val own = path.lastOrNull { !plain(it) }; val above = path.dropLast(1).lastOrNull { !plain(it) }
            val sum = if (club) null else path.mapNotNull { SUM.find(Club.key(it)) }.map { it.groupValues[1] + it.groupValues[2] }.maxByOrNull { it.length }
            val name = if (general) GENERAL else if (club || turn(path).isNotEmpty()) phase(path) else if (sum != null) listOf(GENERAL, sum).filter(String::isNotEmpty).joinToString(" · ") else if (own == null) path.lastOrNull { Club.key(it) in WHOLE } ?: "Classificação" else if (parents && above != null && above != own) "${phase(above)} · ${phase(own)}" else phase(own)
            general to s.copy(title = name)
        }
        val met = settle()
        // As páginas em espanhol não trazem o campeão num quadro que se entenda: ele é quem venceu a final.
        if (spanish && facts["campeao"] == null) met.lastOrNull { it.ahead > 0 && it.phase.substringAfterLast(" · ") == "Final" }?.let { x -> facts["campeao"] = (if (x.ahead == 1) x.one else x.two).name + x.phase.substringBeforeLast(" · ", "").let { t -> if (t.isEmpty()) "" else " ($t)" } }
        return Season(cup, label, title, line(named.map { it.second }).distinctBy { it.title to it.rows.map { r -> r.club.id } }, games.distinctBy { it.key + it.day }, met, scorers, assists, cross.values.toList(), climb, air, facts, articles = articles)
    }

    private fun grid(g: Grid) {
        val k = g.kind
        if ("infobox" in k) { if (facts.isEmpty()) facts(g); return }
        if ("navbox" in k || k.startsWith("box-") || " box-" in k || "sidebar" in k || "multicol" in k || g.rows.size < 2) return
        val head = g.head
        val whole = g.path.joinToString(" ").lowercase()
        if (spanish && fixtures(g)) return
        if (match(g)) return
        if (shoot(g)) return
        if (head.any { it.contains("Mandante", true) || it.startsWith("Home", true) && "\\" in it }) { matrix(g); return }
        if (standings(g, whole)) return
        if (pairs(g)) return
        if (head.any(AIR::containsMatchIn) || g.rows[1].any { it.head && AIR.containsMatchIn(it.text) }) { if (air.isEmpty()) air(g); return }
        if (bracket(g)) return
        if (head.firstOrNull()?.startsWith("Rodada", true) == true && head.size > 3) { climb(g); return }
        people(g, whole)
    }

    // ------------------------------------------------------------------ clubes

    private fun club(cell: Cell): Club? {
        val link = cell.links.firstOrNull { it.text.length > 2 } ?: cell.links.firstOrNull()
        val name = clean(link?.text ?: cell.text)
        if (name.isEmpty() || name.length > 60 || OPEN.containsMatchIn(name) || name.none(Char::isLetter)) return null
        return club(link?.title.orEmpty(), name)
    }

    private fun club(title: String, name: String): Club {
        val id = Club.key(title.ifEmpty { name })
        if (title.isNotEmpty()) articles.putIfAbsent(id, title)
        return Club(if (title.isEmpty()) ids[name] ?: id else ids.getOrPut(name) { id }, name)
    }

    private fun clean(s: String) = NOTE.replace(s, "").replace(MARK, "").trim().trim('*', '†', '‡', '§').trim()

    // ----------------------------------------------------------- classificação

    private fun standings(g: Grid, whole: String): Boolean {
        val field = if (spanish) SPANISH else FIELD
        val at = (0 until minOf(3, g.rows.size)).firstOrNull { r -> g.rows[r].count { field[it.text.lowercase().trim('.', ':')] != null } >= 7 } ?: return false
        if (club) phase(g.path)
        val lay = g.laid(); val head = lay[at].map { it?.text?.lowercase()?.trim('.', ':').orEmpty() }
        if ("classificadas" in whole || "ranking" in whole) return true
        val english = !spanish && ("pld" in head || "w" in head)
        val col = HashMap<String, Int>()
        head.forEachIndexed { i, h -> val f = if (english) ENGLISH[h] ?: FIELD[h].takeIf { h !in setOf("d", "p", "v", "e", "j") } else field[h]; if (f != null && f !in col) col[f] = i }
        val team = col["club"] ?: return false; val pts = col["points"] ?: return false
        val end = listOfNotNull(col["balance"], col["against"], pts, col["played"]).max()
        val zoneAt = head.withIndex().firstOrNull { (i, h) -> i > end && ZONE.containsMatchIn(h) }?.index
        // Nos grupos continentais, a tabela traz ao lado os jogos entre os quatro.
        val mini = lay[at].withIndex().filter { (i, c) -> i > end && i != zoneAt && c != null && c.links.any { it.text.length in 2..4 } }.map { it.index }
        val rows = ArrayList<Standing>(); val lines = ArrayList<List<Cell?>>(); var band = ""
        for (r in at + 1 until lay.size) {
            val l = lay[r]
            val lone = l.filterNotNull().distinct()
            if (lone.size == 1) { band = lone[0].text; continue }
            val cell = l.getOrNull(team) ?: continue
            var club = club(cell) ?: continue
            fun n(f: String) = col[f]?.let { whole(l.getOrNull(it)?.text) }
            val p = n("points") ?: continue
            // Um elo errado na página dá a dois times o mesmo artigo. O segundo passa a valer pelo nome; a linha repetida de verdade sai.
            val twin = rows.firstOrNull { it.club.id == club.id }
            if (twin != null) {
                val id = Club.key(club.name)
                if (Club.key(twin.club.name) == id || rows.any { it.club.id == id }) continue
                ids[club.name] = id; club = Club(id, club.name)
            }
            val zone = zoneAt?.let { l.getOrNull(it) }?.takeIf { it !== cell }?.text?.let { NOTE.replace(it, "").trim() } ?: band
            rows += Standing(n("pos") ?: rows.size + 1, club, p, n("played") ?: 0, n("won") ?: 0, n("drawn") ?: 0, n("lost") ?: 0, n("goals") ?: 0, n("against") ?: 0, zone, MARKS.find(cell.text)?.groupValues?.get(1).orEmpty())
            lines += l
        }
        // Na página em inglês, uma tabela dentro das quartas ou da final é a dos cabeças de chave, e não uma classificação.
        if (rows.size < 2 || english && !club && rank(phase(g.path)) >= 10) return true
        if (mini.size == rows.size) for (i in rows.indices) for (j in rows.indices) SCORE.find(lines[i].getOrNull(mini[j])?.text.orEmpty())?.let { m -> put(rows[i].club, rows[j].club, m) }
        val own = Club.key(g.path.lastOrNull().orEmpty())
        val general = spanish && GENERAL in g.path || own in OVERALL && g.path.size == 1 || g.head.size == 1 && Club.key(g.head[0]) in OVERALL
        val same = tables.indexOfFirst { general && it.third }
        // A classificação geral de uma copa vem partida em duas metades.
        if (same >= 0) { val o = tables[same]; tables[same] = o.copy(second = o.second.copy(rows = (o.second.rows + rows).distinctBy { it.club.id })) } else tables += Triple(g.path, Standings("", rows), general)
        return true
    }

    // -------------------------------------------------------------- confrontos

    private fun matrix(g: Grid) {
        val lay = g.laid(); val top = lay[0]
        val rows = lay.drop(1).mapNotNull { l -> l.firstOrNull()?.let(::club)?.let { it to l } }
        if (rows.size < 2) return
        val turn = turn(g.path); val found = ArrayList<Triple<Club, Club, MatchResult>>()
        // As colunas trazem só a sigla; quem é quem vem do endereço dela ou, sem ele, da ordem, que é a mesma das linhas.
        val away = top.indices.map { c ->
            if (c == 0) return@map null
            val link = top[c]?.links?.firstOrNull(); val id = link?.let { Club.key(it.title) }
            val found = rows.firstOrNull { it.first.id == id }?.first ?: rows.getOrNull(c - 1)?.first
            if (found != null && link != null) short[link.text] = found else if (found != null) top[c]?.text?.let { short[it] = found }
            found
        }
        for ((home, l) in rows) for (c in 1 until l.size) { val to = away.getOrNull(c) ?: continue; if (to.id != home.id) SCORE.find(l[c]?.text.orEmpty())?.let { found += Triple(home, to, it) } }
        if (found.isEmpty()) return
        // Onde cada turno já é de ida e volta, os resultados do novo não se misturam com os do que acabou.
        if (turn.isNotEmpty() && crossed.isNotEmpty() && turn != crossed && found.count { (a, b) -> "${a.id}|${b.id}" in cross } * 2 > found.size) cross.clear()
        for ((a, b, m) in found) put(a, b, m)
        crossed = turn
    }

    private fun put(home: Club, away: Club, m: MatchResult) { if (home.id != away.id) cross["${home.id}|${away.id}"] = Cross(home, away, m.groupValues[1].toInt(), m.groupValues[2].toInt()) }

    // -------------------------------------------------------------------- jogos

    private fun match(g: Grid): Boolean {
        val top = g.rows[0]; if (top.size !in 4..7) return false
        val day = day(top[0].text) ?: return false
        val score = if (spanish) COLONS.replace(top[2].text, "$1–$2") else top[2].text; if (!SCORE.containsMatchIn(score) && !VERSUS.matches(score.trim())) return false
        val home = club(top[1]) ?: return true; val away = club(top[3]) ?: return true
        val low = g.rows[1]; val m = SCORE.find(score)
        val pens = if (spanish) KICKS.find(score) else SHOOT.find(score.substringAfter('('))?.takeIf { '(' in score && "agg" !in score }
        val lines = low.drop(4).flatMap { it.lines } + g.rows.drop(2).flatMap { r -> r.flatMap { it.lines } }
        val ground = lines.firstOrNull { it.startsWith("Estádio:") || it.startsWith("Local:") || it.startsWith("Stadium:") }?.substringAfter(':')?.trim().orEmpty()
        val town = top.getOrNull(4)?.text.orEmpty()
        val g0 = m?.groupValues
        val (stage, leg) = stage(g.path, g.leg, YEAR.replace(top[0].text, "").let { DAY.replace(it.lowercase(), "") })
        games += Game(home, away, stage, leg, day.toString(), at(day, low[0].text), g0?.get(1)?.toInt(), g0?.get(2)?.toInt(), pens?.groupValues?.get(1)?.toInt(), pens?.groupValues?.get(2)?.toInt(),
            if (m == null) emptyList() else goals(low.getOrNull(1), true) + goals(low.getOrNull(3), false), if (ground.isEmpty()) town else if (town.isEmpty() || town in ground) ground else "$ground, $town", if (m == null && low[0].text.contains("adiad", true)) "Adiado" else "")
        if (pens == null) g.rows.drop(2).forEachIndexed { i, r -> if (r.any { SHOOTOUT.containsMatchIn(it.text) }) (r + g.rows.getOrNull(i + 3).orEmpty()).firstNotNullOfOrNull { SHOOT.find(if (spanish) COLONS.replace(it.text, "$1–$2") else it.text) }?.let { shot(it) } }
        return true
    }

    /**
     * Uma rodada das páginas em espanhol: "Fecha 3" ou "Jornada 3" por cima e, embaixo, mandante, resultado, visitante, estádio, dia e
     * hora. O dia que vale para vários jogos ocupa várias linhas, e a hora é a do lugar.
     */
    private fun fixtures(g: Grid): Boolean {
        val lay = g.laid(); val low = lay.map { l -> l.map { it?.text?.lowercase()?.trim('.', ' ').orEmpty() } }
        val at = (0 until minOf(3, low.size)).firstOrNull { "local" in low[it] && ("visitante" in low[it] || "visita" in low[it]) } ?: return false
        val head = low[at]; if (head.any { it.startsWith("jugador") || it.startsWith("minuto") || it.startsWith("denominaci") }) return true
        fun col(vararg n: String) = head.indexOfFirst { it in n }
        val home = col("local"); val score = col("resultado", "marcador"); val away = col("visitante", "visita"); val date = col("fecha", "día", "dia"); val hour = col("hora", "horario"); val ground = col("estadio"); val own = col("jornada")
        if (score < 0 || date < 0 || home > away) return true
        val turn = turn(g.path); val few = g.path.firstOrNull { it == "Quadrangular" || it == "Triangular" }
        val title = if (at == 0) 0 else FECHA.find(lay[0].firstOrNull()?.text?.lowercase().orEmpty())?.groupValues?.get(1)?.toInt() ?: 0
        for (r in at + 1 until lay.size) {
            val l = lay[r]; if (l.filterNotNull().distinct().size < 4) continue
            val a = club(l.getOrNull(home) ?: continue) ?: continue; val b = club(l.getOrNull(away) ?: continue) ?: continue; if (a.id == b.id) continue
            val day = day(l.getOrNull(date)?.text.orEmpty()) ?: continue
            val n = if (own >= 0) whole(l.getOrNull(own)?.text) ?: title else title
            val raw = NOTE.replace(l.getOrNull(score)?.text.orEmpty(), ""); val m = COLON.find(raw)
            games += Game(a, b, listOfNotNull(turn.ifEmpty { null }, few, if (n > 0) "${n}ª rodada" else null).joinToString(" · "), "", day.toString(), if (hour < 0) 0 else at(day, l.getOrNull(hour)?.text.orEmpty().replace('.', ':')),
                m?.groupValues?.get(1)?.toInt(), m?.groupValues?.get(2)?.toInt(), place = if (ground < 0) "" else NOTE.replace(l.getOrNull(ground)?.text.orEmpty(), "").trim().trim('*'), note = if (m == null && LATER.containsMatchIn(raw)) "Adiado" else "")
        }
        return true
    }

    /** A tabela solta de "Penalidades" que vem depois do jogo que terminou empatado. */
    private fun shoot(g: Grid): Boolean {
        if (g.rows.size > 4 || g.rows[0].none { SHOOTOUT.matches(it.text) }) return false
        g.rows.drop(1).firstOrNull()?.firstNotNullOfOrNull { c -> SCORE.matchEntire(c.text) }?.let { shot(it) }
        return true
    }

    private fun shot(m: MatchResult) { val g = games.lastOrNull() ?: return; if (g.shootHome == null && g.homeGoals != null && g.homeGoals == g.awayGoals || g.leg.isNotEmpty()) games[games.lastIndex] = g.copy(shootHome = m.groupValues[1].toInt(), shootAway = m.groupValues[2].toInt()) }

    private fun box(b: Box) {
        val f = b.fevent ?: return; val top = f.rows.firstOrNull() ?: return; if (top.size < 3) return
        val home = club(top[0]) ?: return; val away = club(top[2]) ?: return
        val m = SCORE.find(top[1].text); val low = f.rows.getOrNull(1)
        val day = runCatching { LocalDate.parse(b.day) }.getOrNull() ?: day(b.side.toString()) ?: return
        val g0 = m?.groupValues
        games += Game(home, away, stage(b.path, "", "").first, "", day.toString(), at(day, b.time.toString()), g0?.get(1)?.toInt(), g0?.get(2)?.toInt(), null, null,
            if (m == null) emptyList() else goals(low?.getOrNull(0), true) + goals(low?.getOrNull(2), false), b.place.toString().trim().lines().firstOrNull().orEmpty().trim(), if (top[1].text.startsWith("Postp", true)) "Adiado" else "")
        f.rows.forEachIndexed { i, r -> if (r.any { it.text.startsWith("Penalt", true) }) f.rows.getOrNull(i + 1)?.firstNotNullOfOrNull { SCORE.find(it.text) }?.let { shot(it) } }
    }

    private fun goals(cell: Cell?, home: Boolean): List<Goal> {
        val out = ArrayList<Goal>(); if (cell == null) return out
        var who = ""
        // O que vem depois do desenho de um cartão é o minuto do cartão, até aparecer o desenho de um gol ou acabar a linha.
        for (raw in cell.raw.split('\n')) {
            val cards = raw.split(GOAL).joinToString(" ") { it.substringBefore(CARD).ifBlank { it.substringBefore(CARD) } }
            val line = cards.replace('\u00a0', ' ').trim(); if (line.isEmpty()) continue
            val times = MINUTE.findAll(line).toList()
            val name = clean(NAME.replace(MINUTE.replace(line, " "), " ").replace(',', ' ').replace(Regex("\\s+"), " ").trim()).trim('-', '.', ' ')
            if (name.any(Char::isLetter)) who = name
            if (who.isEmpty()) continue
            // Há quem anote o gol sem o minuto.
            if (times.isEmpty() && name == who && GOAL in raw) out += Goal(who, "", home)
            for (t in times) { val rest = t.groupValues[2].lowercase(); out += Goal(who, t.groupValues[1].replace(" ", ""), home, OWN.containsMatchIn(rest), "pen" in rest || "pên" in rest) }
        }
        return out
    }

    // --------------------------------------------------------------- mata-mata

    private fun pairs(g: Grid): Boolean {
        val lay = g.laid(); val head = lay[0].map { it?.text?.lowercase().orEmpty() }
        val one = head.indexOfFirst { it == "equipe 1" || it == "time 1" || it == "team 1" || it == "mandante" }; val two = head.indexOfFirst { it == "equipe 2" || it == "time 2" || it == "team 2" || it == "visitante" }
        if (one < 0 || two <= one) return false
        val sum = (one + 1 until two).firstOrNull { head[it].startsWith("total") || head[it].startsWith("resultado") || head[it].startsWith("placar") || head[it].startsWith("agg") || head[it].startsWith("score") } ?: return false
        val legs = head.indices.filter { it > two && LEG.containsMatchIn(head[it]) }
        val phase = phase(g.path)
        for (l in lay.drop(1)) {
            if (l.filterNotNull().distinct().size < 3) continue
            val a = l.getOrNull(one)?.let { c -> club(c)?.let { it to c } } ?: continue; val b = l.getOrNull(two)?.let { c -> club(c)?.let { it to c } } ?: continue
            val total = l.getOrNull(sum)?.text.orEmpty().let { if (it.any(Char::isDigit) && !CODE.containsMatchIn(it)) result(it) else "" }
            ties += Tie(phase, a.first, b.first, total, legs.map { result(l.getOrNull(it)?.text.orEmpty()) }.filter { it.any(Char::isDigit) && !CODE.containsMatchIn(it) }, ahead(total, a.second.strong.isNotBlank(), b.second.strong.isNotBlank()))
        }
        return true
    }

    private fun result(s: String) = NOTE.replace(s, "").replace(Regex("\\s*[–—−]\\s*"), "–").replace("( ", "(").replace(Regex("\\s+(?=\\))"), "").trim()

    private fun ahead(total: String, one: Boolean, two: Boolean): Int {
        if (one != two) return if (one) 1 else 2
        val m = SCORE.find(total) ?: return 0
        val pens = if ('(' in total) SHOOT.find(total.substringAfter('(')) else null
        for (x in listOfNotNull(m, pens)) { val c = x.groupValues[1].toInt().compareTo(x.groupValues[2].toInt()); if (c != 0) return if (c > 0) 1 else 2 }
        return 0
    }

    /** O nome da fase no alto da chave. Nas páginas em espanhol, os dias da ida e da volta vêm embaixo dele. */
    private fun head(c: Cell): String = if (spanish) c.lines.firstOrNull().orEmpty() else c.text

    /** O desenho da chave: cada fase é um grupo de colunas, e dentro dele os clubes vêm de dois em dois. */
    private fun bracket(g: Grid): Boolean {
        val top = g.rows[0].map { head(it) }
        if (club || top.none { KNOCKOUT.containsMatchIn(it) } || top.any { it.length > 60 || it.contains("colocado", true) || it.contains("eliminad", true) || it.contains("jogador", true) || it.contains("clube", true) }) return false
        val lay = g.laid(); val wide = lay.maxOf { it.size }; val turn = g.path.filter { TURN.containsMatchIn(Club.key(it)) }.take(1)
        var c = 0
        while (c < wide) {
            val h = lay[0].getOrNull(c); if (h == null || h.text.isBlank()) { c++; continue }
            var e = c; while (e + 1 < wide && lay[0].getOrNull(e + 1) === h) e++
            var phase = phase(turn + g.path.filter { !plain(it) && !known(it) }.takeLast(1) + head(h))
            val seen = HashSet<Cell>(); val sides = ArrayList<Side>()
            for (r in 1 until lay.size) {
                val l = lay[r]
                var i = c
                while (i <= e) {
                    val cell = l.getOrNull(i)
                    if (cell == null || cell.text.isBlank() || !seen.add(cell)) { i++; continue }
                    if (cell.links.isEmpty() && cell.text.length > 5 && THIRD.containsMatchIn(cell.text)) { phase = phase(turn + cell.text); i++; continue }
                    if (DATED.containsMatchIn(cell.text) || cell.text.none(Char::isLetter) || cell.links.none { it.text.length > 2 } && !(cell.span == 1 && l.getOrNull(i + 1)?.text?.firstOrNull()?.isDigit() == true)) { i++; continue }
                    val who = club(cell); if (who == null) { i++; continue }
                    val marks = ArrayList<String>(); var j = i + 1
                    while (j <= e) { val s = l.getOrNull(j); if (s != null && s !== cell && s !in seen && s.text.firstOrNull()?.isDigit() == true) { marks += s.text; seen += s }; j++ }
                    sides += Side(phase, r, who, marks, cell.strong.isNotBlank()); i++
                }
            }
            for ((name, list) in sides.groupBy { it.phase }) for (p in list.chunked(2)) if (p.size == 2) tie(name, p[0], p[1])
            c = e + 1
        }
        return true
    }

    private class Side(val phase: String, val row: Int, val club: Club, val marks: List<String>, val strong: Boolean)

    private fun tie(phase: String, a: Side, b: Side) {
        if (a.club.id == b.club.id) return
        val n = minOf(a.marks.size, b.marks.size)
        // Com ida e volta, a chave traz os dois jogos e, às vezes, também a soma.
        val nums = (0 until n).map { i -> val x = INT.find(a.marks[i])?.value?.toInt(); val y = INT.find(b.marks[i])?.value?.toInt(); if (x == null || y == null) null else x to y }
        val pens = (0 until n).firstNotNullOfOrNull { i -> val x = PAREN.find(a.marks[i])?.groupValues?.get(1); val y = PAREN.find(b.marks[i])?.groupValues?.get(1); if (x != null && y != null) "$x–$y" else null }
        val all = nums.filterNotNull()
        val summed = all.size == 3 && (all[0].first + all[1].first == all[2].first).let { x -> val y = all[0].second + all[1].second == all[2].second; if (spanish) x || y else x && y }
        val legs = if (summed) all.dropLast(1) else all
        val one = legs.sumOf { it.first }; val two = legs.sumOf { it.second }
        val total = if (legs.isEmpty()) "" else "$one–$two" + if (pens != null && (one == two || legs.size == 1)) " ($pens p)" else ""
        ties += Tie(phase, a.club, b.club, total, if (legs.size > 1) legs.map { "${it.first}–${it.second}" } else emptyList(), ahead(total, a.strong, b.strong))
    }

    /** Junta o que as tabelas, a chave e os jogos dizem do mata-mata, sem repetir confronto. */
    private fun settle(): List<Tie> {
        val out = LinkedHashMap<String, Tie>()
        fun key(t: Tie) = tail(t.phase) + "|" + turnOf(t.phase) + "|" + listOf(t.one.id, t.two.id).sorted().joinToString("|")
        for (t in ties) { val k = key(t); val o = out[k]; if (o == null || o.total.isEmpty() || t.legs.size > o.legs.size) out[k] = t }
        for ((phase, list) in games.filter { KNOCKOUT.containsMatchIn(it.phase) && it.homeGoals != null }.groupBy { it.phase }) for ((_, pair) in list.groupBy { g -> listOf(g.home.id, g.away.id).sorted() }) {
            val a = pair[0].home; val b = pair[0].away
            val k = tail(phase) + "|" + turnOf(phase) + "|" + listOf(a.id, b.id).sorted().joinToString("|"); if (k in out && out[k]!!.total.isNotEmpty()) continue
            // Os quadros em espanhol às vezes ficam debaixo do título de outra fase: a chave é que diz qual é.
            if (spanish && out.values.any { it.legs.size == pair.size && turnOf(it.phase) == turnOf(phase) && setOf(it.one.id, it.two.id) == setOf(a.id, b.id) }) continue
            val s = pair.sortedBy { it.day }.map { if (it.home.id == a.id) it.homeGoals!! to it.awayGoals!! else it.awayGoals!! to it.homeGoals!! }
            val shot = pair.firstOrNull { it.shootHome != null }?.let { if (it.home.id == a.id) it.shootHome to it.shootAway else it.shootAway to it.shootHome }
            val total = "${s.sumOf { it.first }}–${s.sumOf { it.second }}" + if (shot != null) " (${shot.first}–${shot.second} p)" else ""
            out[k] = Tie(phase, a, b, total, if (s.size > 1) s.map { "${it.first}–${it.second}" } else emptyList(), if (s.size > 1 || pair[0].leg.isEmpty()) ahead(total, false, false) else 0)
        }
        // "Final" da chave e "Taça Rio · Final" dos jogos são o mesmo confronto quando os clubes são os mesmos.
        // Com dois campeões por ano, a chave do turno mais novo vem na frente, e a decisão entre os dois, antes de todas.
        val turns = out.values.any { turnOf(it.phase) > 0 }
        return out.values.sortedWith(compareBy({ if (!turns) 0 else if (turnOf(it.phase) == 0) -9 else -turnOf(it.phase) }, { rank(it.phase) }))
    }

    private fun tail(phase: String) = phase.substringAfterLast(" · ")

    // --------------------------------------------------------- pessoas e números

    private fun people(g: Grid, whole: String) {
        val at = (0 until minOf(2, g.rows.size)).firstOrNull { r -> g.rows[r].any { it.text.startsWith("Jogador", true) || it.text == "Player" } } ?: return
        val lay = g.laid(); val head = lay[at].map { it?.text?.lowercase()?.trim('.', ' ').orEmpty() }
        val who = head.indexOfFirst { it.startsWith("jogador") || it == "player" }; val club = head.indexOfFirst { it in setOf("equipe", "clube", "time", "team", "club", "equipa") }
        val n = head.indexOfFirst { it.startsWith("gol") || it.startsWith("assist") || it == "goals" || it.startsWith("total") }
        if (who < 0 || n < 0) return
        val out = ArrayList<Scorer>(); var last = -1; var pos = 0
        for (l in lay.drop(at + 1)) {
            val count = whole(l.getOrNull(n)?.text) ?: continue
            val names = l.getOrNull(who)?.lines.orEmpty(); val clubs = l.getOrNull(club)?.lines.orEmpty()
            names.forEachIndexed { i, x ->
                val name = clean(x.substringAfterLast('|')); if (name.isEmpty() || name.none(Char::isLetter) || OPEN.containsMatchIn(name)) return@forEachIndexed
                if (count != last) { pos = out.size + 1; last = count }
                val side = clean(clubs.getOrNull(if (clubs.size == names.size) i else 0).orEmpty())
                if (out.none { it.name == name && it.club == side }) out += Scorer(pos, name, side, count)
            }
        }
        if (out.isEmpty()) return
        val now = turnOf(turn(g.path)); val later = now > struck
        if (head[n].startsWith("assist") || "assist" in g.path.lastOrNull().orEmpty().lowercase()) { if (assists.isEmpty() || later) assists = out.take(40) }
        else if ((scorers.isEmpty() || later) && ("artilh" in whole || "marcador" in whole || "scorer" in whole || "estat" in whole || "goal" in whole || "statistic" in whole && head[n].startsWith("goal"))) { if (later) { struck = now; assists = emptyList() }; scorers = out.take(60) }
    }

    private fun climb(g: Grid) {
        if (climb.isNotEmpty()) return
        val lay = g.laid(); val head = lay[0]
        for (c in 1 until head.size) {
            val who = head[c]?.text?.let { short[it] } ?: head[c]?.let { h -> h.links.firstOrNull()?.let { club(it.title, it.text) } } ?: continue
            val list = lay.drop(1).mapNotNull { l -> whole(l.getOrNull(c)?.text) }.takeWhile { it in 1..40 }
            if (list.size > 1) climb[who.id] = list
        }
    }

    private fun air(g: Grid) {
        val at = (0 until minOf(3, g.rows.size)).firstOrNull { r -> g.rows[r].any { AIR.containsMatchIn(it.text) } } ?: return
        val lay = g.laid(); val who = lay[at].indexOfFirst { it != null && AIR.containsMatchIn(it.text) }; val land = lay[at].indexOfFirst { it != null && LAND.containsMatchIn(it.text) }
        val out = LinkedHashMap<String, String>()
        for (l in lay.drop(at + 1)) {
            // Nos campeonatos de fora, a tabela traz o mundo inteiro; aqui interessa quem passa no Brasil.
            if (land >= 0 && l.getOrNull(land)?.text?.contains("Brasil") != true) continue
            val name = clean(l.getOrNull(who)?.lines?.joinToString(" ").orEmpty()); if (name.isEmpty() || name.length > 60 || AIR.containsMatchIn(name)) continue
            val said = l.filterIndexed { i, _ -> i != who && i != land }.filterNotNull().distinct().map { clean(it.text) }.filter { it.length > 3 }.distinct()
            out[name] = said.joinToString(" ")
        }
        air = out.map { Air(it.key, it.value) }.take(20)
    }

    private fun facts(g: Grid) {
        for (r in g.rows) {
            if (r.size != 2) continue
            val key = Club.key(r[0].text.substringBefore('(')).trim(); if (key in ENFACTS) { said(ENFACTS.getValue(key), r[1]); continue }
            if (spanish) { local(key, r[1]); continue }
            val name = FACTS.entries.firstOrNull { key.startsWith(it.key) }?.value ?: continue
            val v = r[1].lines.map { clean(it) }.filter { it.isNotEmpty() }.joinToString("\n"); if (v.isEmpty() || OPEN.containsMatchIn(v)) continue
            if (name !in facts) facts[name] = if (name == "campeao" || name == "vice") clean(TITLES.replace(v.lines()[0].substringBefore('('), "")) else v
        }
    }

    /** O quadro da página em espanhol: do que ele diz, só o que se entende em qualquer idioma, que são nomes e números. */
    private fun local(key: String, cell: Cell) {
        val lines = cell.lines.map { clean(it) }.filter { it.isNotEmpty() }; if (lines.isEmpty()) return
        val name = when { key == "goles" || key == "goles anotados" || key == "total de goles" -> "gols"; key.startsWith("partidos") -> "partidas"; key.startsWith("goleador") || key.startsWith("maximo goleador") -> "artilheiro"; else -> return }
        if (name in facts) return
        facts[name] = if (name != "artilheiro") lines.sumOf { INT.find(it.replace(".", "").replace(",", ""))?.takeIf { m -> m.range.first == 0 }?.value?.toInt() ?: 0 }.takeIf { it > 0 }?.toString() ?: return
        else { val n = lines.firstNotNullOfOrNull { SCORED.find(it) }?.groupValues?.get(1); val who = lines.map { it.substringBefore('(').trim() }.filter { x -> x.any(Char::isLetter) && !x.endsWith(':') }; if (who.isEmpty()) return; (who + listOfNotNull(n)).joinToString("\n") }
    }

    /** O quadro da página em inglês. Com dois campeões por ano, vem primeiro o do turno mais novo: "River Plate (Clausura)". */
    private fun said(name: String, cell: Cell) {
        val list = ArrayList<Pair<String, String>>(); var turn = ""
        for (raw in cell.lines) {
            var v = clean(raw); val head = v.substringBefore(':'); if (':' in v) { turn = TURN.find(Club.key(head))?.let { TURNS[it.groupValues[1]] } ?: head.trim(); v = v.substringAfter(':').trim() }
            v = ASIDE.replace(v, "").trim(); if (v.isEmpty() || name != "partidas" && OPEN.containsMatchIn(v)) continue
            list += turn to v
        }
        if (list.isEmpty() || name in facts) return
        facts[name] = when (name) {
            "campeao" -> list.filter { turnOf(it.first) > 0 }.ifEmpty { null }?.let { all -> all.sortedByDescending { turnOf(it.first) }.joinToString("\n") { "${it.second} (${it.first})" } } ?: list.first().second
            "partidas" -> INT.find(list.first().second.replace(",", ""))?.value ?: return
            else -> list.joinToString("\n") { it.second }
        }
    }

    // ------------------------------------------------------------ datas e nomes

    /** A data sem ano cai dentro da temporada; sem caber nela, fica no ano mais próximo. */
    private fun day(s: String): LocalDate? {
        val m = DAY.find(NOTE.replace(s, "").trim().lowercase()) ?: return null
        val name = Club.key(m.groupValues[2]).take(3); val month = (if (spanish) listOf(ESMONTHS, ENMONTHS) else listOf(MONTHS, ENMONTHS)).firstNotNullOfOrNull { l -> l.indexOf(name).takeIf { it >= 0 } } ?: -1; if (month < 0) return null
        val d = m.groupValues[1].toInt()
        fun on(y: Int) = runCatching { LocalDate.of(y, month + 1, d) }.getOrNull()
        m.groupValues[3].toIntOrNull()?.let { return on(it) }
        return (first.year..last.year).mapNotNull(::on).firstOrNull { it in first..last } ?: on(last.year)
    }

    private fun at(day: LocalDate, s: String): Long {
        val out = PARENS.replace(s, " "); val main = if (CLOCK.containsMatchIn(out)) out else s
        val c = CLOCK.find(main) ?: return 0
        val time = runCatching { LocalTime.of(c.groupValues[1].toInt(), c.groupValues[2].toInt()) }.getOrNull() ?: return 0
        val own = UTC.find(main) ?: if (CLOCK.findAll(s).count() == 1) UTC.find(s) else null
        val z: ZoneId = own?.let { m -> val h = m.groupValues[2].toInt(); val q = m.groupValues[3].toIntOrNull() ?: 0; val sign = if (m.groupValues[1] == "+") 1 else -1; runCatching { ZoneOffset.ofHoursMinutes(sign * h, sign * q) }.getOrNull() } ?: zone
        return day.atTime(time).atZone(z).toEpochSecond()
    }

    private fun leg(s: String): String = when { s.isEmpty() -> ""; IDA.containsMatchIn(s) -> "Ida"; VOLTA.containsMatchIn(s) -> "Volta"; else -> "" }

    private fun plain(s: String) = Club.key(s).let { it in PLAIN || it in OVERALL || DULL.containsMatchIn(it) || !club && it in ENPLAIN }

    /** A fase e a perna de um jogo: pelo título da seção e, quando ele não diz, pelo rótulo solto acima da caixa ou pelo que vem ao lado da data. */
    private fun stage(path: List<String>, label: String, aside: String): Pair<String, String> {
        val leg = leg(label).ifEmpty { path.lastOrNull()?.takeIf(::plain)?.let(::leg).orEmpty() }
        val turn = if (club) emptyList() else path.filter { TURN.containsMatchIn(Club.key(it)) }.take(1)
        val named = label.split(',', '–', '-', '(').map { it.trim() }.firstOrNull { it.length in 1..29 && leg(it).isEmpty() && (rank(phase(it)) >= 10 || STAGED.matches(phase(it))) }
        if (club) {
            val extra = aside.trim().substringBefore('(').trim()
            val base = phase(path)
            return (if (INT.matches(extra) && extra.length < 3 && " · " !in base) "$base · ${extra}ª rodada" else if (known(extra) && " · " !in base) "$base · ${phase(extra)}" else base) to leg(aside)
        }
        return (if (named != null) phase(turn + path.filter { !plain(it) && !known(it) }.takeLast(1) + named) else phase(path)) to leg
    }

    private fun known(s: String) = rank(phase(s)) > 0

    /** Um título de seção em espanhol, dito daqui; nulo quando ele só diz onde se está na página. */
    private fun home(s: String): String? {
        val k = Club.key(NOTE.replace(s, "")).trim(' ', '.', ':')
        return when {
            k in ESPLAIN || " - " in k && "final" !in k -> null
            "acumulada" in k || k.startsWith("tabla general de la") || k.startsWith("tabla anual") -> GENERAL
            "final ii fase" in k || "final de segunda fase" in k -> "Final da 2ª fase"
            FINAL.matches(k) -> "Final"
            k.startsWith("play-off") || "repechaje" in k || "repesca" in k || "reclasific" in k || k.startsWith("acceso a semifinal") -> "Repescagem"
            "cuartos" in k -> "Quartas de final"; "octavos" in k -> "Oitavas de final"
            k.startsWith("cuadrangular") -> "Quadrangular"; k.startsWith("triangular") -> "Triangular"
            "semifinal" in k -> "Semifinais"
            k.startsWith("conferencia ") || k.startsWith("zona ") && k.length > 7 -> if ("oeste" in k || "occident" in k) "Conferência Oeste" else if ("este" in k || "orient" in k) "Conferência Leste" else s
            else -> s
        }
    }

    private fun phase(path: List<String>): String {
        val names = path.filter { !plain(it) }
        if (club && names.firstOrNull { Club.key(it) !in COMPETITIONS }?.let { Club.key(it) in VAGUE } == true) return cup
        if (club) names.firstOrNull { Club.key(it) !in COMPETITIONS }?.let { cup = it }
        if (club) return listOfNotNull((names.firstOrNull { Club.key(it) !in COMPETITIONS } ?: return "").trim(), names.drop(1).lastOrNull { Club.key(it) !in COMPETITIONS }?.let(::phase)).distinct().let { if (it.size == 2 && names.firstOrNull { n -> Club.key(n) !in COMPETITIONS } == names.lastOrNull()) it.take(1) else it }.joinToString(" · ")
        val turn = turn(path)
        if (turn.isNotEmpty()) return listOfNotNull(turn, names.map { TURN.replace(Club.key(it), "").trim().let { k -> if (k == Club.key(it)) it else k.trimStart('0', '1', '2', '3', '4', '5', '6', '7', '8', '9', ' ') } }.lastOrNull { it.isNotEmpty() }?.let(::phase)).joinToString(" · ")
        val own = names.lastOrNull() ?: return path.lastOrNull { Club.key(it) in WHOLE }.orEmpty()
        val above = names.dropLast(1).lastOrNull()
        val p = phase(own)
        return if (above != null && (known(own) || GROUP.containsMatchIn(above)) && !known(above)) "${phase(above)} · $p" else p
    }

    /** O turno de uma seção, nos campeonatos com dois ou três campeões por ano. */
    private fun turn(path: List<String>): String = if (club) "" else path.firstNotNullOfOrNull { TURN.find(Club.key(it))?.let { m -> TURNS[m.groupValues[1]] } } ?: half

    /** Escreve a fase sempre do mesmo jeito: "Primeira rodada", "Rodada 1", "1.ª Rodada" e "Matchday 1" são a mesma coisa. */
    private fun phase(title: String): String {
        val s = if (spanish) home(WHEN.replace(title, "").trim()) ?: title else title
        val k = Club.key(NOTE.replace(s, "")).trim(' ', '.', ':').removePrefix("classificacao geral da ").removePrefix("classificacao geral do ").removePrefix("classificacao da ")
        ROUND.find(k)?.let { m -> val n = m.groupValues.drop(1).first { it.isNotEmpty() }; val i = n.toIntOrNull() ?: ORDINAL.indexOf(n.substringBefore(' ')) + 1; if (i in 1..60) return "${if (n.startsWith("decima ") ) 10 + ORDINAL.indexOf(n.substringAfter(' ')) + 1 else i}ª rodada" }
        STAGE.find(k)?.let { m -> val i = m.groupValues[1].toIntOrNull()?.minus(1) ?: ORDINAL.indexOf(m.groupValues[1]).let { if (it >= 0) it else if (m.groupValues[3].isEmpty()) ENORDINAL.indexOf(m.groupValues[2]) else listOf("one", "two", "three").indexOf(m.groupValues[3]) }; if (i >= 0) return "${i + 1}ª fase" }
        if (LETTER.containsMatchIn(k)) return "Grupo " + k.substringAfter(' ').uppercase()
        for ((re, name) in PHASES) if (re.containsMatchIn(k)) return name
        return NOTE.replace(s, "").trim()
    }

    companion object {
        /** Só os títulos e as tabelas de rodadas de uma página em espanhol: o resto, que é a maior parte, a TV não precisa entender. */
        fun rounds(s: String): String {
            val out = StringBuilder(s.length / 3); var i = 0
            while (true) {
                val t = s.indexOf("<table", i); val stop = if (t < 0) s.length else t; var h = i
                while (true) {
                    h = s.indexOf("<h", h); if (h < 0 || h + 2 >= stop) break
                    if (s[h + 2] !in '2'..'6') { h += 2; continue }
                    val z = s.indexOf("</h", h); if (z < 0) break
                    out.append(s, h, minOf(z + 5, s.length)); h = z + 5
                }
                if (t < 0) return out.toString()
                val z = s.indexOf("</table>", t).let { if (it < 0) s.length else it + 8 }; val near = minOf(t + 2_500, z)
                fun has(w: String) = s.indexOf(w, t).let { it in 0 until near }
                if (has("Local") && has("Resultado")) out.append(s, t, z)
                i = z
            }
        }
        const val GENERAL = "Classificação geral"
        /** As tabelas na ordem em que interessam: a do turno que se joga, a soma do ano, as dos turnos que passaram e, por fim, a do que não começou. */
        fun line(all: List<Standings>): List<Standings> {
            fun no(t: Standings): Int = turnOf(t.title)
            fun on(t: Standings) = t.rows.any { it.played > 0 }
            val turns = all.filter { no(it) > 0 }; if (turns.isEmpty()) return all.sortedBy { it.title.startsWith(GENERAL) }
            val now = turns.filter(::on).maxOfOrNull(::no) ?: turns.minOf(::no)
            return all.sortedBy { t -> val n = no(t); if (n == now) 0 else if (n == 0) 1 else if (n > now) 9 else 5 - n }
        }
        private val NOTE = Regex("\\[[^\\]]{0,20}\\]")
        private val MARK = Regex("\\s*\\((?:C|R|P|X|Q|E|T|CL|S|A|N)\\)|\\s*\\(\\d+\\)")
        private val MARKS = Regex("\\((C|R|P)\\)")
        private val OPEN = Regex("(?i)a definir|^vencedor|^perdedor|^winner|^loser|^tbd|^tba|^\\?+$|^[A-Z]?\\d+[ºª°]?$|colocado|(?:winners?|losers?)$|-placed ")
        private val SCORE = Regex("(?<![\\d(])(\\d{1,2})\\s*[–—−-]\\s*(\\d{1,2})(?!\\d)")
        /** "R16-1" no lugar do placar é o número do confronto que ainda não foi jogado. */
        private val CODE = Regex("^[A-Z]{1,3}\\d")
        private val COLON = Regex("(?<![\\d(])(\\d{1,2})\\s*[:–—−-]\\s*(\\d{1,2})(?!\\d)")
        private val FECHA = Regex("^(?:fecha|jornada)\\s*(\\d{1,2})")
        private val LATER = Regex("(?i)aplaz|post|susp|pend|reprog")
        private val SHOOT = Regex("(\\d{1,2})\\s*[–—−×x-]\\s*(\\d{1,2})")
        private val VERSUS = Regex("(?i)v|vs\\.?|x|×|[–—−-]|adiad[oa]|suspens[oa]|cancelad[oa]|w\\.?o\\.?")
        private val SHOOTOUT = Regex("(?i)penalidades|p[êe]naltis|disputa por p[êe]naltis|penalty shoot-out|penalties|tiros (?:desde|penales).*|tanda de pena.*")
        private val MINUTE = Regex("(\\d{1,3}(?:\\s*\\+\\s*\\d{1,2})?)\\s*['’′]\\s*(\\([^)]{1,30}\\))?")
        private val NAME = Regex("\\((?:pen|pên|o\\.?g|g\\.?c|contra|gol contra|p)[^)]*\\)", RegexOption.IGNORE_CASE)
        private val OWN = Regex("o\\.?g|g\\.?c|contra|c\\.?\\)")
        private val INT = Regex("\\d+")
        private val PAREN = Regex("\\((\\d+)\\)")
        private val PARENS = Regex("\\([^)]*\\)")
        private val CLOCK = Regex("(?<!\\d)([01]?\\d|2[0-3])[:h]([0-5]\\d)")
        private val UTC = Regex("UTC\\s*([+−–-])\\s*(\\d{1,2})(?::(\\d{2}))?")
        private val DAY = Regex("^(\\d{1,2})[ºª°.]*(?: de)? ([a-zç]{3,9})\\.?(?: de)?(?: (\\d{4}))?")
        private val MONTHS = listOf("jan", "fev", "mar", "abr", "mai", "jun", "jul", "ago", "set", "out", "nov", "dez")
        private val ENMONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
        private val ESMONTHS = listOf("ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sep", "oct", "nov", "dic")
        private val LEG = Regex("jogo|ida|volta|leg|partida")
        private val IDA = Regex("(?i)\\bida\\b|primeir[ao] (?:jogo|partida)|1[.ºª°]+ ?(?:jogo|partida)|(?:first|1st) leg")
        private val VOLTA = Regex("(?i)\\bvolta\\b|segund[ao] (?:jogo|partida)|2[.ºª°]+ ?(?:jogo|partida)|(?:second|2nd) leg")
        private val ZONE = Regex("classific|clasific|^notas|descenso|qualific|promo|acesso")
        private val THIRD = Regex("(?i)terceiro|3[.ºª°]+|third")
        private val GROUP = Regex("(?i)^(?:grupo|group) |segunda fase|terceira fase")
        val KNOCKOUT = Regex("(?i)^(?!.*qualif).*(?:fina(?:l|is)|playoff|play-off|oitavas|quartas|mata-mata|terceiro lugar|round of|knockout|repescagem|\\d+[- ]avos).*")
        private val PLAIN = setOf("confrontos", "confronto", "partidas", "jogos", "tabela", "fase final", "fases finais", "esquema", "jogo", "sorteio", "classificacao", "resultados", "tabela e jogos", "chaveamento", "chave", "matches", "bracket", "fases iniciais", "fases preliminares", "fase de grupos", "fase de liga", "fase eliminatoria", "table", "standings", "league table", "league phase table", "summary", "final rounds", "single-legged rounds", "two-legged rounds", "final stages", "fase preliminar", "tabelas", "fase unica", "group stage", "groups")
        /** Os títulos em inglês que só dizem onde se está na página. */
        private val ENPLAIN = setOf("regular phase", "regular stage", "regular season", "regular season standings", "final phase", "liguilla", "championship playoff", "results", "match", "first legs", "second legs", "first leg", "second leg")
        private val DULL = Regex("^(?:jogos?|partidas?) de (?:ida|volta)$|^(?:ida|volta|partida|partida unica|jogo unico|eliminatorias?)$|^chaveamento |^(?:first|second) leg$|^results |^knockout (?:phase|stage)$")
        private val COMPETITIONS = setOf("competitions", "competicoes", "matches", "overview")
        private val VAGUE = setOf("score overview", "overall record", "results", "fixtures and results")
        /** "3.º título", que alguns quadros põem ao lado do campeão sem parênteses. */
        private val TITLES = Regex("\\s*\\d+\\s*\\.?\\s*[ºª°]?\\s*t[íi]tulos?.*$", RegexOption.IGNORE_CASE)
        private val YEAR = Regex("\\([^)]*\\d{4}-\\d{2}-\\d{2}[^)]*\\)")
        private val ORDINAL = listOf("primeira", "segunda", "terceira", "quarta", "quinta", "sexta", "setima", "oitava", "nona", "decima")
        private val ROUND = Regex("^(?:rodada|matchday|round|jornada) (\\d{1,2})$|^(\\d{1,2})[.ªaº°]* ?(?:rodada|jornada)$|^((?:decima )?(?:primeira|segunda|terceira|quarta|quinta|sexta|setima|oitava|nona|decima)) (?:rodada|jornada)$")
        private val ENORDINAL = listOf("first", "second", "third", "fourth", "fifth", "sixth")
        private val STAGE = Regex("^(primeira|segunda|terceira|quarta|quinta|sexta|\\d)[.aªº]* fase$|^(first|second|third|fourth|fifth|sixth) (?:round|stage)$|^round (one|two|three)$")
        private val STAGED = Regex("\\dª fase")
        private val DATED = Regex("\\d{1,2}[ºª°.]* (?:de |a )?[a-zç]{3,9}\\b|\\d{1,2} (?:e|a) \\d{1,2} de", RegexOption.IGNORE_CASE)
        private val LETTER = Regex("^(?:group|grupo|chave|zone|zona) [a-z]\\d{0,2}$")
        private val PHASES = listOf(
            Regex("oitavas|round of 16") to "Oitavas de final", Regex("quartas|quarter") to "Quartas de final", Regex("semi") to "Semifinais", Regex("terceiro|3.*lugar|third place") to "Disputa do 3º lugar",
            Regex("^play-in|^(?:no\\. )?8(?:th)? seed|^reclassif|^(?:promotion/)?relegation play-?offs?") to "Repescagem", Regex("^(?:championship|first) (?:hexagonal|round|group)$") to "Disputa do título", Regex("^copa sudamericana group$|^second hexagonal$") to "Vaga na Sul-Americana", Regex("^relegation (?:hexagonal|round|group)$") to "Disputa contra o rebaixamento",
            Regex("^copa libertadores play-?off$") to "Pré-Libertadores", Regex("^grand finals?$") to "Final", Regex("^knockout|^mata-mata") to "Mata-mata", Regex("^group (stage|phase)$") to "Fase de grupos", Regex("^league (stage|phase)$") to "Fase de liga", Regex("16.*avos|^dezes?s[ae]?is avos|^deza?s?seis avos|round of 32|segundas? de final") to "16 avos de final", Regex("^(?:a )?(?:grande )?fina(?:l|is|ls)$") to "Final", Regex("knockout.*play|play-?offs? da (?:fase|final)|playoffs? das oitavas|^play-?offs?(?: round)?$") to "Playoffs",
        )
        private val OVERALL = setOf("classificacao geral", "classificacao final", "estatisticas")
        private val AIR = Regex("(?i)^emissora|^empresa|^canal|^canais")
        private val LAND = Regex("(?i)pa[íi]s|territ|regi[ãa]o")
        private val WHOLE = setOf("fase de liga", "fase de grupos", "fase unica", "fase final")
        /** Os turnos, na ordem em que se jogam no ano. O nome é o que cada país usa. */
        private val TURNS = mapOf("apertura" to "Apertura", "intermedio" to "Intermedio", "clausura" to "Clausura", "finalizacion" to "Finalización")
        private val TURN = Regex("^(?:anexo:)?(?:torneo |torneio |campeonato de )?(apertura|intermedio|clausura|finalizacion)(?![a-z])")
        private val SUM = Regex("^(?:(\\d{4}(?:–\\d{2})?) )?aggregated? (?:tables?|standings)(?: (\\d{4}(?:–\\d{2})?))?$")
        /** O lugar de um turno no ano, pelo começo do nome da fase; zero no que não é de turno nenhum. */
        /** O turno de que um título fala, como em "Apertura 2026 Liga MX final phase"; zero quando não fala de nenhum. */
        fun half(title: String): Int = TURN.find(Club.key(title))?.let { TURNS.keys.indexOf(it.groupValues[1]) + 1 } ?: 0
        fun turnOf(phase: String): Int = TURNS.values.indexOf(phase.substringBefore(" · ")) + 1
        private val ASIDE = Regex("\\s*\\([^)]*(?:title|goal|via |each)[^)]*\\)")
        private val ENFACTS = mapOf("champions" to "campeao", "champion" to "campeao", "relegated" to "rebaixados", "matches" to "partidas", "matches played" to "partidas")
        fun rank(phase: String): Int { val p = phase.substringAfterLast(" · "); val i = listOf("16 avos de final", "Oitavas de final", "Quartas de final", "Semifinais", "Disputa do 3º lugar", "Final").indexOf(p); return if (i >= 0) 10 + i else if (p.startsWith("Playoff") || p == "Repescagem") 9 else 0 }
        private val FIELD = mapOf("pos" to "pos", "nº" to "pos", "#" to "pos", "equipe" to "club", "equipes" to "club", "equipa" to "club", "time" to "club", "times" to "club", "clube" to "club", "clubes" to "club", "team" to "club", "pts" to "points", "p" to "points", "pontos" to "points",
            "j" to "played", "pj" to "played", "v" to "won", "e" to "drawn", "d" to "lost", "gp" to "goals", "gm" to "goals", "gc" to "against", "gs" to "against", "sg" to "balance", "pld" to "played", "gf" to "goals", "ga" to "against", "gd" to "balance", "w" to "won", "l" to "lost")
        private val ENGLISH = mapOf("pos" to "pos", "team" to "club", "pld" to "played", "w" to "won", "d" to "drawn", "l" to "lost", "gf" to "goals", "ga" to "against", "gd" to "balance", "pts" to "points")
        private val ESPLAIN = setOf("fase de clasificacion", "fase regular", "fase de grupos", "tabla de posiciones", "tabla de clasificacion", "tabla de posiciones final", "clasificacion", "posiciones", "resultados", "tabla general", "tabla", "tablas", "desarrollo", "jornadas", "fase final", "cuadro de desarrollo", "cuadro final", "todos contra todos", "fase inicial",
            "resumen de resultados", "liguilla", "play-offs", "playoffs", "torneo regular", "primera vuelta", "segunda vuelta", "primera rueda", "segunda rueda", "fixture", "calendario", "llave", "partidos")
        /** "Final Clausura 23 de mayo": o turno e o dia não mudam a fase. */
        /** O placar dos quadros em espanhol: "1:0 (1:0;0:0) (2:4 p.) (Global 1:1)". */
        private val COLONS = Regex("(\\d{1,2})\\s?:\\s?(\\d{1,2})")
        private val KICKS = Regex("\\(\\s*(\\d{1,2})\\s*[–—:-]\\s*(\\d{1,2})\\s*p")
        private val SCORED = Regex("\\((\\d{1,3})(?: gol[a-z]*)?\\)")
        private val WHEN = Regex("(?i) (?:apertura|clausura)(?= \\d|$)| \\d{1,2}(?: y \\d{1,2})? de [a-z]+$")
        private val FINAL = Regex("(?:gran )?final(?:es)?(?: ?-? ?(?:de )?(?:ida|vuelta))?")
        private val SPANISH = mapOf("pos" to "pos", "#" to "pos", "n.º" to "pos", "equipo" to "club", "equipos" to "club", "club" to "club", "pts" to "points", "pj" to "played", "j" to "played", "g" to "won", "pg" to "won", "e" to "drawn", "pe" to "drawn", "p" to "lost", "pp" to "lost", "gf" to "goals", "gc" to "against", "dif" to "balance", "dg" to "balance", "+/-" to "balance")
        private val FACTS = linkedMapOf("participantes" to "participantes", "periodo" to "periodo", "gol" to "gols", "partidas" to "partidas", "jogos" to "partidas", "campeao" to "campeao", "vice" to "vice", "melhor marcador" to "artilheiro", "artilheir" to "artilheiro", "maior marcador" to "artilheiro",
            "melhor ataque" to "ataque", "melhor defesa" to "defesa", "maiores goleadas" to "goleadas", "maior goleada" to "goleadas", "publico" to "publico", "melhor jogador" to "craque", "rebaixado" to "rebaixados")

        fun whole(s: String?): Int? { val t = s?.replace(NOTE, "")?.replace('−', '-')?.replace("+", "")?.replace(" ", "")?.trim('.', 'ª', 'º', '°', '*') ?: return null; return Regex("^-?\\d{1,5}").find(t)?.value?.toIntOrNull() }
    }
}
