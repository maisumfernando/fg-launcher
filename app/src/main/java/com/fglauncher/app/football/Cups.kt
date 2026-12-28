package com.fglauncher.app.football

import com.fglauncher.app.core.k
import java.time.LocalDate
import java.time.ZoneId

/** Uma edição de um campeonato: o ano, como se escreve ("2026" ou "2026–27") e os dias em que ela pode ter jogo. */
data class Edition(val cup: Cup, val year: Int) {
    val label: String get() = if (cup.winter) "$year–${(year + 1) % 100}" else "$year"
    val key: String get() = "${cup.id}|$year"
    val first: LocalDate get() = if (cup.winter) LocalDate.of(year, 6, 20) else LocalDate.of(year, 1, 1)
    val last: LocalDate get() = if (cup.winter) LocalDate.of(year + 1, 6, 19) else LocalDate.of(year, 12, 31)
    /** Os nomes que a página principal pode ter, do mais provável ao menos. */
    val pages: List<String> get() = cup.pages.map { it.fill() }
    /** As páginas em inglês que trazem data, hora e gols dos jogos que a página em português só resume. */
    val games: List<String> get() = cup.games.map { it.fill() }
    /** As páginas em espanhol com as rodadas, o dia e a hora de cada jogo. */
    val rounds: List<String> get() = cup.rounds.map { it.fill() }
    private fun String.fill() = replace("{t}", label).replace("{a}", year.toString()).replace("{b}", "${year + 1}").replace("{s}", "${year - 1}–${year % 100}").replace("{c}", "%02d".format((year + 1) % 100))
    /** A edição anterior a esta. */
    val before: Edition get() = Edition(cup, year - cup.every)
}

/**
 * Um campeonato. [pages] são os artigos que têm a tabela, com {a} no lugar do ano, {b} no do seguinte, {t} no da temporada e {s} no da que começa no fim
 * do ano anterior; [english] diz que eles são da Wikipédia em inglês. [winter] é a temporada que começa num ano e acaba no outro.
 * [since] e [every] são de quem não acontece todo ano: a primeira edição e de quantos em quantos anos vem outra.
 * [rare] é o campeonato cuja página nem sempre existe: ele só aparece na TV quando alguém a escreve. [rounds] são as páginas em espanhol
 * dos países vizinhos, em que cada rodada traz o dia, a hora e o estádio dos jogos; [spanish] diz que também a tabela vem delas, uma página para cada turno.
 */
class Cup(val id: String, val name: String, val short: String, val group: Group, val tone: Long, val pages: List<String>, val games: List<String> = emptyList(), val english: Boolean = false, val winter: Boolean = false, zone: String = "America/Sao_Paulo", val since: Int = 0, val every: Int = 1, val where: String = "", val rare: Boolean = false, val rounds: List<String> = emptyList(), val spanish: Boolean = false, called: String) {
    enum class Group(val title: String) { BRAZIL(k("Brasil")), STATES(k("Estaduais")), SOUTH(k("América do Sul")), EUROPE(k("Europa")), NORTH(k("América do Norte e Central")), WORLD(k("Mundo")) }
    val zone: ZoneId = ZoneId.of(zone)
    /** A Wikipédia que tem a página principal. */
    val lang: String get() = if (spanish) "es" else if (english) "en" else "pt"
    /** O país dos clubes que jogam nele; vazio nos que juntam vários. */
    val land: String get() = if (group == Group.BRAZIL || group == Group.STATES) Group.BRAZIL.title else where
    /** Como os outros artigos chamam este campeonato, já sem acentos. */
    val called = Regex(called)

    /** As edições que podem interessar hoje, da mais nova para a mais antiga. */
    fun editions(today: LocalDate): List<Edition> {
        if (every > 1) return generateSequence(since) { it + every }.takeWhile { it <= today.year + 1 }.toList().takeLast(2).reversed().map { Edition(this, it) }
        // A temporada europeia vira no fim de junho; no Brasil, a página do ano seguinte já traz os jogos marcados.
        val now = if (winter && today < Edition(this, today.year).first) today.year - 1 else today.year
        return (if (winter) listOf(now, now - 1) else listOf(now + 1, now, now - 1)).map { Edition(this, it) }
    }
}

object Cups {
    private const val PARIS = "Europe/Paris"
    private fun state(id: String, name: String, page: String, tone: Long, zone: String = "America/Sao_Paulo", vararg more: String) = Cup(id, "Campeonato $name", name, Cup.Group.STATES, tone, listOf(page) + more, zone = zone, called = "^campeonato ${Club.key(name)}(?: |$)")

    private fun few(id: String, name: String, tone: Long, zone: String) = Cup(id, "Campeonato $name", name, Cup.Group.STATES, tone, listOf("Campeonato $name de Futebol de {a}", "Campeonato $name de Futebol de {a} - Série A"), zone = zone, rare = true, called = "^campeonato ${Club.key(name)}(?: |$)")

    /** Os campeonatos nacionais dos vizinhos. A página em inglês é a que traz a temporada inteira; a daqui, quando existe, para no meio. */
    private fun near(id: String, name: String, short: String, tone: Long, page: String, where: String, zone: String, called: String, rounds: List<String>, vararg more: String) = Cup(id, name, short, Cup.Group.SOUTH, tone, listOf(page) + more, english = true, zone = "America/$zone", where = where, rounds = rounds, called = called)

    /** Os da América Central: dois turnos por temporada, cada um com a sua página, toda em espanhol. */
    private fun mid(id: String, name: String, short: String, tone: Long, where: String, zone: String, called: String, one: String = "Torneo Apertura {a} ($where)", two: String? = "Torneo Clausura {b} ($where)") = Cup(id, name, short, Cup.Group.NORTH, tone, listOf(one), rounds = listOfNotNull(two), spanish = true, winter = true, zone = "America/$zone", where = where, called = called)

    val all: List<Cup> = listOf(
        Cup("serie-a", "Brasileirão Série A", "Brasileirão", Cup.Group.BRAZIL, 0xFF2FA866, listOf("Campeonato Brasileiro de Futebol de {a} - Série A"), called = "^(?:campeonato brasileiro|serie a|brasileirao)(?: serie a)?$"),
        Cup("copa-do-brasil", "Copa do Brasil", "Copa do Brasil", Cup.Group.BRAZIL, 0xFFE0A93B, listOf("Copa do Brasil de Futebol de {a}"), listOf("{a} Copa do Brasil"), called = "^copa do brasil$"),
        Cup("serie-b", "Brasileirão Série B", "Série B", Cup.Group.BRAZIL, 0xFF3F8CE8, listOf("Campeonato Brasileiro de Futebol de {a} - Série B"), called = "^(?:campeonato brasileiro )?serie b$"),
        Cup("serie-c", "Brasileirão Série C", "Série C", Cup.Group.BRAZIL, 0xFF8C6BE0, listOf("Campeonato Brasileiro de Futebol de {a} - Série C"), called = "^(?:campeonato brasileiro )?serie c$"),
        Cup("serie-d", "Brasileirão Série D", "Série D", Cup.Group.BRAZIL, 0xFFD06A8C, listOf("Campeonato Brasileiro de Futebol de {a} - Série D"), called = "^(?:campeonato brasileiro )?serie d$"),
        Cup("feminino", "Brasileirão Feminino", "Feminino", Cup.Group.BRAZIL, 0xFFE0689A, listOf("Campeonato Brasileiro de Futebol Feminino de {a}", "Campeonato Brasileiro de Futebol Feminino de {a} - Série A1"), called = "feminino"),
        Cup("supercopa", "Supercopa do Brasil", "Supercopa", Cup.Group.BRAZIL, 0xFFC9A24A, listOf("Supercopa Rei de {a}", "Supercopa do Brasil de {a}"), called = "^supercopa (?:do brasil|rei)$"),
        Cup("nordeste", "Copa do Nordeste", "Nordeste", Cup.Group.BRAZIL, 0xFFE8803A, listOf("Copa do Nordeste de Futebol de {a}"), called = "^copa do nordeste$"),
        Cup("sul-sudeste", "Copa Sul-Sudeste", "Sul-Sudeste", Cup.Group.BRAZIL, 0xFF5FA8D8, listOf("Copa Sul-Sudeste de Futebol de {a}"), called = "^copa sul-sudeste$"),
        Cup("verde", "Copa Verde", "Copa Verde", Cup.Group.BRAZIL, 0xFF4CB86A, listOf("Copa Verde de Futebol de {a}"), called = "^copa verde$"),

        state("paulista", "Paulista", "Campeonato Paulista de Futebol de {a}", 0xFFD8483E),
        state("carioca", "Carioca", "Campeonato Carioca de Futebol de {a}", 0xFF3F8CE8),
        state("mineiro", "Mineiro", "Campeonato Mineiro de Futebol de {a} - Módulo I", 0xFF9A9FB0),
        state("gaucho", "Gaúcho", "Campeonato Gaúcho de Futebol de {a} - Série A", 0xFF2FA866),
        state("paranaense", "Paranaense", "Campeonato Paranaense de Futebol de {a}", 0xFF4CB86A),
        state("baiano", "Baiano", "Campeonato Baiano de Futebol de {a}", 0xFFE0689A, "America/Bahia"),
        state("pernambucano", "Pernambucano", "Campeonato Pernambucano de Futebol de {a}", 0xFFE0A93B, "America/Recife", "Campeonato Pernambucano de Futebol de {s}"),
        state("catarinense", "Catarinense", "Campeonato Catarinense de Futebol de {a} - Série A", 0xFF4FB3A5),
        state("goiano", "Goiano", "Campeonato Goiano de Futebol de {a}", 0xFF8CB83A),
        state("paraense", "Paraense", "Campeonato Paraense de Futebol de {a} - Série A", 0xFF5B7BE0, "America/Belem", "Campeonato Paraense de Futebol de {a}"),
        state("amazonense", "Amazonense", "Campeonato Amazonense de Futebol de {a}", 0xFFE8803A, "America/Manaus"),
        state("paraibano", "Paraibano", "Campeonato Paraibano de Futebol de {a}", 0xFFC04A5A, "America/Fortaleza"),
        state("sergipano", "Sergipano", "Campeonato Sergipano de Futebol de {a}", 0xFF6BA8E0, "America/Maceio"),
        state("roraimense", "Roraimense", "Campeonato Roraimense de Futebol de {a}", 0xFFB08A5A, "America/Boa_Vista"),
        state("acreano", "Acreano", "Campeonato Acreano de Futebol de {a}", 0xFF3FA88C, "America/Rio_Branco"),

        // Estaduais que ainda não têm quem escreva a página de cada ano. No dia em que ela existir, eles aparecem sozinhos.
        few("cearense", "Cearense", 0xFF3F8CE8, "America/Fortaleza"),
        few("brasiliense", "Brasiliense", 0xFF2FA866, "America/Sao_Paulo"),
        few("tocantinense", "Tocantinense", 0xFFE0A93B, "America/Araguaina"),
        few("capixaba", "Capixaba", 0xFFE0689A, "America/Sao_Paulo"),
        few("alagoano", "Alagoano", 0xFFD8483E, "America/Maceio"),
        few("potiguar", "Potiguar", 0xFF4FB3A5, "America/Fortaleza"),
        few("maranhense", "Maranhense", 0xFF8C6BE0, "America/Fortaleza"),
        few("piauiense", "Piauiense", 0xFFE8803A, "America/Fortaleza"),
        few("mato-grossense", "Mato-Grossense", 0xFF4CB86A, "America/Cuiaba"),
        few("sul-mato-grossense", "Sul-Mato-Grossense", 0xFF5B7BE0, "America/Campo_Grande"),
        few("rondoniense", "Rondoniense", 0xFFB08A5A, "America/Porto_Velho"),
        few("amapaense", "Amapaense", 0xFF6BA8E0, "America/Belem"),

        Cup("libertadores", "Copa Libertadores", "Libertadores", Cup.Group.SOUTH, 0xFFC9A24A, listOf("Copa Libertadores da América de {a}"), listOf("{a} Copa Libertadores group stage", "{a} Copa Libertadores final stages", "{a} Copa Libertadores qualifying stages"), called = "libertadores"),
        Cup("sul-americana", "Copa Sul-Americana", "Sul-Americana", Cup.Group.SOUTH, 0xFF3F8CE8, listOf("Copa Sul-Americana de {a}"), listOf("{a} Copa Sudamericana group stage", "{a} Copa Sudamericana final stages", "{a} Copa Sudamericana first stage"), called = "^(?:copa )?(?:conmebol )?(?:sudamericana|sul-americana)$"),
        Cup("recopa", "Recopa Sul-Americana", "Recopa", Cup.Group.SOUTH, 0xFF9A9FB0, listOf("Recopa Sul-Americana de {a}"), called = "^recopa (?:sudamericana|sul-americana)$"),
        near("argentina", k("Campeonato Argentino"), "Liga Profesional", 0xFF6BA8E0, "{a} AFA Liga Profesional de Fútbol", k("Argentina"), "Argentina/Buenos_Aires", "^(?:afa )?liga profesional|^campeonato argentino", listOf("Anexo:Torneo Apertura {a} (Argentina)", "Anexo:Torneo Clausura {a} (Argentina)"), "{a} Argentine Primera División"),
        near("bolivia", k("Campeonato Boliviano"), "División Profesional", 0xFF2FA866, "{a} FBF División Profesional", k("Bolívia"), "La_Paz", "^(?:fbf )?division profesional$|^campeonato boliviano", listOf("Primera División de Bolivia {a}")),
        near("chile", k("Campeonato Chileno"), "Liga de Primera", 0xFFD8483E, "{a} Liga de Primera", k("Chile"), "Santiago", "^liga de primera|^campeonato chileno", listOf("Liga de Primera {a}")),
        near("colombia", k("Campeonato Colombiano"), "Liga DIMAYOR", 0xFFE0A93B, "{a} Liga DIMAYOR", k("Colômbia"), "Bogota", "^liga dimayor|^categoria primera a|^campeonato colombiano", listOf("Torneo Apertura {a} (Colombia)", "Torneo Finalización {a} (Colombia)"), "{a} Categoría Primera A season"),
        near("equador", k("Campeonato Equatoriano"), "LigaPro", 0xFF5B7BE0, "{a} LigaPro Serie A", k("Equador"), "Guayaquil", "^ligapro|^campeonato equatoriano", listOf("Serie A de Ecuador {a}"), "{a} Ecuadorian Serie A"),
        near("paraguai", k("Campeonato Paraguaio"), "Copa de Primera", 0xFFC04A5A, "{a} Copa de Primera", k("Paraguai"), "Asuncion", "^copa de primera|^campeonato paraguaio", listOf("Torneo Apertura {a} (Paraguay)", "Torneo Clausura {a} (Paraguay)")),
        near("peru", k("Campeonato Peruano"), "Liga 1", 0xFFE0689A, "{a} Liga 1 (Peru)", k("Peru"), "Lima", "^liga 1 \\(peru\\)|^campeonato peruano", listOf("Torneo Apertura {a} (Perú)", "Torneo Clausura {a} (Perú)")),
        near("uruguai", k("Campeonato Uruguaio"), "Liga AUF Uruguaya", 0xFF3F8CE8, "{a} Liga AUF Uruguaya", k("Uruguai"), "Montevideo", "^liga auf|^campeonato uruguaio", listOf("Torneo Apertura {a} (Uruguay)", "Torneo Intermedio {a} (Uruguay)", "Torneo Clausura {a} (Uruguay)")),
        near("venezuela", k("Campeonato Venezuelano"), "Liga FUTVE", 0xFF8C4BD0, "{a} Liga FUTVE", k("Venezuela"), "Caracas", "^liga futve|^campeonato venezuelano", listOf("Torneo Apertura {a} (Venezuela)", "Torneo Clausura {a} (Venezuela)")),

        Cup("mexico", k("Campeonato Mexicano"), "Liga MX", Cup.Group.NORTH, 0xFF2FA866, listOf("{t} Liga MX season"), listOf("Apertura {a} Liga MX final phase", "Clausura {b} Liga MX final phase"), english = true, winter = true, zone = "America/Mexico_City", where = k("México"), rounds = listOf("Torneo Apertura {a} (México)", "Torneo Clausura {b} (México)"), called = "^liga mx$|^liga mx (?:apertura|clausura)|^campeonato mexicano$"),
        Cup("mexico-feminino", k("Campeonato Mexicano Feminino"), "Liga MX Femenil", Cup.Group.NORTH, 0xFFE0689A, listOf("{t} Liga MX Femenil season", "{t} Liga Femenil season"), english = true, winter = true, zone = "America/Mexico_City", where = k("México"), rounds = listOf("Torneo Apertura {a} (Liga Femenil)", "Torneo Clausura {b} (Liga Femenil)"), called = "^liga (?:mx )?femenil"),
        Cup("mexico-expansao", k("Segunda divisão do México"), "Liga de Expansión", Cup.Group.NORTH, 0xFF8CB83A, listOf("{t} Liga de Expansión MX season"), english = true, winter = true, zone = "America/Mexico_City", where = k("México"), rounds = listOf("Torneo Apertura {a} Liga de Expansión", "Torneo Clausura {b} Liga de Expansión"), called = "^liga de expansion"),
        mid("costa-rica", k("Campeonato Costa-riquenho"), "Primera División", 0xFF5B7BE0, k("Costa Rica"), "Costa_Rica", "^campeonato costa-riquenho$", "Campeonato de Apertura {a} (Costa Rica)", "Campeonato de Clausura {b} (Costa Rica)"),
        mid("guatemala", k("Campeonato Guatemalteco"), "Liga Nacional", 0xFF3F8CE8, k("Guatemala"), "Guatemala", "^campeonato guatemalteco$"),
        mid("honduras", k("Campeonato Hondurenho"), "Liga Nacional", 0xFF4FB3A5, k("Honduras"), "Tegucigalpa", "^campeonato hondurenho$"),
        mid("el-salvador", k("Campeonato Salvadorenho"), "Primera División", 0xFF6BA8E0, k("El Salvador"), "El_Salvador", "^campeonato salvadorenho$"),
        mid("panama", k("Campeonato Panamenho"), "Liga Panameña", 0xFFD8483E, k("Panamá"), "Panama", "^campeonato panamenho$"),
        mid("nicaragua", k("Campeonato Nicaraguense"), "Liga Primera", 0xFFE0A93B, k("Nicarágua"), "Managua", "^campeonato nicaraguense$", "Torneo Apertura {a} (Nicaragua)", "Torneo Clausura {b} (Nicaragua)"),
        mid("dominicana", k("Campeonato Dominicano"), "Liga Dominicana", 0xFFC04A5A, k("República Dominicana"), "Santo_Domingo", "^campeonato dominicano$", "Liga Dominicana de Fútbol {a}-{c}", null),
        Cup("concacaf", k("Copa dos Campeões da CONCACAF"), "CONCACAF", Cup.Group.NORTH, 0xFF4A62D8, listOf("{a} CONCACAF Champions Cup"), english = true, zone = "America/New_York", called = "^concacaf champions (?:cup|league)$|^copa dos campeoes da concacaf$"),

        Cup("champions", k("Liga dos Campeões"), k("Liga dos Campeões"), Cup.Group.EUROPE, 0xFF4A62D8, listOf("Liga dos Campeões da UEFA de {t}"), listOf("{t} UEFA Champions League league phase", "{t} UEFA Champions League knockout phase"), winter = true, zone = PARIS, called = "^uefa champions league$|liga dos campeoes"),
        Cup("liga-europa", k("Liga Europa"), k("Liga Europa"), Cup.Group.EUROPE, 0xFFE8803A, listOf("{t} UEFA Europa League league phase"), listOf("{t} UEFA Europa League knockout phase"), english = true, winter = true, zone = PARIS, rare = true, called = "^uefa europa league$|liga europa"),
        Cup("inglaterra", k("Campeonato Inglês"), "Premier League", Cup.Group.EUROPE, 0xFF8C4BD0, listOf("Premier League de {t}"), winter = true, zone = "Europe/London", where = k("Inglaterra"), called = "^premier league$"),
        Cup("espanha", k("Campeonato Espanhol"), "La Liga", Cup.Group.EUROPE, 0xFFE8603A, listOf("La Liga de {t}"), winter = true, zone = "Europe/Madrid", where = k("Espanha"), called = "^la liga$"),
        Cup("alemanha", k("Campeonato Alemão"), "Bundesliga", Cup.Group.EUROPE, 0xFFD8383E, listOf("Bundesliga de {t}"), winter = true, zone = "Europe/Berlin", where = k("Alemanha"), called = "^bundesliga$"),
        Cup("italia", k("Campeonato Italiano"), "Serie A", Cup.Group.EUROPE, 0xFF3F8CE8, listOf("{t} Serie A"), english = true, winter = true, zone = "Europe/Rome", where = k("Itália"), called = "^serie a italiana$"),
        Cup("franca", k("Campeonato Francês"), "Ligue 1", Cup.Group.EUROPE, 0xFF5B7BE0, listOf("Ligue 1 de {t}"), winter = true, zone = PARIS, where = k("França"), called = "^ligue 1$"),
        Cup("portugal", k("Campeonato Português"), "Liga Portugal", Cup.Group.EUROPE, 0xFF2FA866, listOf("{t} Primeira Liga"), english = true, winter = true, zone = "Europe/Lisbon", where = k("Portugal"), called = "^(?:primeira liga|liga portugal)$"),

        Cup("copa-do-mundo", k("Copa do Mundo"), k("Copa do Mundo"), Cup.Group.WORLD, 0xFFC9A24A, listOf("Copa do Mundo FIFA de {a}"), since = 2026, every = 4, called = "^(?:fifa world cup|copa do mundo)$"),
        Cup("copa-feminina", k("Copa do Mundo Feminina"), k("Copa Feminina"), Cup.Group.WORLD, 0xFFE0689A, listOf("Copa do Mundo Feminina da FIFA de {a}", "Copa do Mundo de Futebol Feminino de {a}"), since = 2027, every = 4, called = "^fifa women's world cup$"),
        Cup("mundial", k("Mundial de Clubes"), k("Mundial de Clubes"), Cup.Group.WORLD, 0xFFE0A93B, listOf("Mundial de Clubes FIFA de {a}"), since = 2025, every = 4, called = "^(?:fifa )?club world cup$|mundial de clubes"),
        Cup("intercontinental", k("Copa Intercontinental"), "Intercontinental", Cup.Group.WORLD, 0xFF4FB3A5, listOf("Copa Intercontinental da FIFA de {a}"), called = "intercontinental"),
        Cup("copa-america", "Copa América", "Copa América", Cup.Group.WORLD, 0xFF2FA866, listOf("Copa América de {a}"), since = 2028, every = 4, rare = true, called = "^copa america$"),
        Cup("eurocopa", k("Eurocopa"), k("Eurocopa"), Cup.Group.WORLD, 0xFF4A62D8, listOf("Campeonato Europeu de Futebol de {a}"), since = 2028, every = 4, zone = PARIS, rare = true, called = "^uefa euro"),
    )
    private val byId = all.associateBy { it.id }
    fun of(id: String): Cup? = byId[id]

    /** O campeonato que um artigo de clube chama por outro nome, como "Copa CONMEBOL Sudamericana". */
    fun named(name: String): Cup? { val n = Club.key(name); return all.firstOrNull { it.called.containsMatchIn(n) } }

    /** O nome de um campeonato que não está no catálogo, no jeito daqui. */
    fun title(name: String): String { val n = Club.key(name); return if ("friendl" in n || "pre-season" in n || "amistoso" in n) k("Amistosos") else name }
}
