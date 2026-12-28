package com.fglauncher.app.football

/** As duas cores e as três letras de um clube. São desenhados aqui: os escudos têm dono e não vêm junto. */
class Badge(val letters: String, val one: Long, val two: Long)

object Badges {
    private val table: Map<String, Badge> by lazy {
        """
        flamengo FLA c3161c 111111;palmeiras PAL 0b6b3a f2f2f2;corinthians COR f4f4f4 111111;sao paulo SAO d8232a 151515;santos SAN f4f4f4 1a1a1a;vasco da gama VAS 111111 f4f4f4;fluminense FLU 7a1330 0f6b45;botafogo BOT 151515 f4f4f4
        gremio GRE 1c86c8 111111;internacional INT d01c24 f4f4f4;cruzeiro CRU 1a4fb0 f4f4f4;atletico mineiro CAM 151515 f4f4f4;bahia BAH 1660b8 d8232a;vitoria VIT c8202a 111111;athletico paranaense CAP c4141c 111111;coritiba CFC 0b7a45 f4f4f4;red bull bragantino RBB f4f4f4 c8102e
        mirassol MIR f2c81e 0c7a3e;remo REM 14305c f4f4f4;chapecoense CHA 0b8a45 f4f4f4;fortaleza FOR 1a4fa8 d01c24;ceara CEA 111111 f4f4f4;sport SPT c8161c 111111;nautico NAU c8161c f4f4f4;santa cruz STA c8161c 111111;juventude JUV 0f8a48 f4f4f4;goias GOI 0b7a3e f4f4f4
        vila nova VNO d01c24 f4f4f4;atletico goianiense ACG c8161c 111111;novorizontino NOV f0c020 111111;criciuma CRI f0c81e 111111;crb CRB d01c24 f4f4f4;csa CSA 1a5cb8 f4f4f4;operario-pr OPE 111111 f4f4f4;sao bernardo SBE f0c81e 111111;botafogo-sp BSP d01c24 111111
        athletic ATH 111111 f4f4f4;cuiaba CUI 0f7a3c f0c81e;avai AVA 1460b0 f4f4f4;londrina LON 2a90d0 f4f4f4;america mineiro AME 0b8a48 111111;ponte preta PON 111111 f4f4f4;guarani GUA 0b7a3e f4f4f4;paysandu PAY 4aa0e0 f4f4f4;figueirense FIG 111111 f4f4f4;abc ABC 111111 f4f4f4
        america de natal ARN c8161c f4f4f4;botafogo-pb BPB 111111 d01c24;sampaio correa SAM d01c24 f0c81e;ferroviaria AFE 7a1a2a f4f4f4;maringa MGA 1a1a1a d01c24;brusque BRU f0c81e d01c24;portuguesa POR c8161c 0b7a3e;volta redonda VRE f0c81e 111111;amazonas AMA f0c020 111111
        confianca CON 1a4fb0 f4f4f4;itabaiana ITA 1a4fb0 d01c24;sergipe SER d01c24 f4f4f4;manaus MAN 0b8a48 f4f4f4;nacional NAC 1a4fb0 f4f4f4;campinense CAM d01c24 111111;treze TRE 111111 f4f4f4;tocantinopolis TOC 0b8a48 f4f4f4;gama GAM 0b8a48 f4f4f4;brasiliense BRS f0c81e 1a4fb0
        joinville JEC d01c24 111111;caxias CAX 7a1330 1a5cb8;ypiranga de erechim YPI f0c81e 0b8a48;inter de limeira ITL 111111 f4f4f4;ituano ITU d01c24 111111;anapolis ANA d01c24 1a4fb0;tombense TOM d01c24 f4f4f4;retro RET 14305c f0c020;bangu BAN d01c24 f4f4f4;madureira MAD 1a4fb0 f0c81e
        nova iguacu NIG e87a1e 111111;boavista-rj BOA 0b8a48 f4f4f4;marica MAR d01c24 f4f4f4;portuguesa-rj PRJ d01c24 0b7a3e;noroeste NOR d01c24 f4f4f4;velo clube VEL d01c24 0b7a3e;capivariano CAP d01c24 f4f4f4;primavera PRI d01c24 111111;agua santa AGS 1a5cb8 f4f4f4
        real madrid RMA f4f4f4 c9a24a;barcelona BAR a01c44 1a3f8c;atletico de madrid ATM c8202a f4f4f4;atletico madrid ATM c8202a f4f4f4;sevilla SEV f4f4f4 d01c24;betis BET 0b8a48 f4f4f4;valencia VAL f4f4f4 111111;villarreal VIL f0dc3a 1a4fa8;athletic bilbao ATB d01c24 f4f4f4;real sociedad RSO 1a5cb8 f4f4f4
        arsenal ARS d8202a f4f4f4;manchester city MCI 7ab8e8 f4f4f4;manchester united MUN d01c24 111111;liverpool LIV c8161c f0c020;chelsea CHE 1a4fb8 f4f4f4;tottenham TOT f4f4f4 14264c;newcastle NEW 111111 f4f4f4;aston villa AVL 7a1a3a 8cc0e8;everton EVE 1a4fa8 f4f4f4;west ham WHU 7a1a3a 8cc0e8
        brighton & hove albion BHA 1a5cc8 f4f4f4;leeds united LEE f4f4f4 f0c81e;nottingham forest NFO d01c24 f4f4f4;crystal palace CRY 1a4fb0 c8161c;fulham FUL f4f4f4 111111;brentford BRE d01c24 f4f4f4;bournemouth BOU c8161c 111111;sunderland SUN d01c24 f4f4f4
        bayern de munique BAY d01c34 f4f4f4;borussia dortmund BVB f0dc1e 111111;bayer leverkusen B04 d8202a 111111;rb leipzig RBL f4f4f4 d01c34;eintracht frankfurt SGE 111111 d01c24;stuttgart VFB f4f4f4 d01c24;werder bremen SVW 0b8a5a f4f4f4;schalke 04 S04 1a4fb0 f4f4f4;hamburgo HSV 1a4fa0 f4f4f4
        juventus JUV f4f4f4 111111;internazionale INT 1a4fb0 111111;inter milan INT 1a4fb0 111111;ac milan MIL c8161c 111111;milan MIL c8161c 111111;napoli NAP 2a90dc f4f4f4;roma ROM 8a1a2a f0b01e;lazio LAZ 8cc8f0 f4f4f4;atalanta ATA 1a4fa0 111111;fiorentina FIO 5a2a90 f4f4f4;como COM 1a5cb8 f4f4f4;bologna BOL a01c30 1a3060
        paris saint-germain PSG 14305c d8202a;olympique de marseille OM f4f4f4 3aa8e0;marseille OM f4f4f4 3aa8e0;lyon OL f4f4f4 1a3f90;monaco ASM d8202a f4f4f4;lille LIL d01c34 14264c;lens LEN f0c81e d01c24
        benfica SLB d8202a f4f4f4;porto FCP 1a4fb0 f4f4f4;sporting SCP 0b8a50 f4f4f4;sporting cp SCP 0b8a50 f4f4f4;braga SCB d01c24 f4f4f4;psv eindhoven PSV d8202a f4f4f4;feyenoord FEY d01c24 111111;ajax AJA f4f4f4 d01c34;galatasaray GAL a01c2a f0a81e;fenerbahce FEN 14264c f0dc1e;celtic CEL 0b8a50 f4f4f4
        boca juniors BOC 14408c f0c01e;river plate RIV f4f4f4 d01c24;racing RAC 6ab4e8 f4f4f4;independiente IND d01c24 f4f4f4;san lorenzo SLO 1a3f8c c8202a;estudiantes EST d01c24 f4f4f4;penarol PEN 111111 f0c81e;colo-colo COL f4f4f4 111111;ldu quito LDU f4f4f4 d01c24;lanus LAN 7a1a30 f4f4f4;al-hilal HIL 1a4fb8 f4f4f4;inter miami MIA f0a8c0 111111
        deportivo saprissa SAP 6a1f4a f4f4f4;liga deportiva alajuelense ALA d01c24 111111;club sport herediano HER d01c24 f0c81e;club sport cartagines CAR 1a4fa8 f4f4f4;puntarenas futbol club PUN f07a1e 1a4fa8;club social y deportivo municipal MUN d01c24 1a4fa8;comunicaciones futbol club COM f4f4f4 111111;xelaju mario camposeco XEL 1a4fa8 d01c24;antigua gfc ANT 0b8a48 f4f4f4;coban imperial COB 1a4fa8 f4f4f4
        club deportivo olimpia OLI f4f4f4 1a3f8c;futbol club motagua MOT 14264c f4f4f4;real club deportivo espana RES f0c81e 111111;club deportivo marathon MAR 0b8a48 f4f4f4;club deportivo victoria VIC 6ab4e8 f4f4f4;club deportivo fas FAS 1a4fa8 d01c24;club deportivo luis angel firpo FIR d01c24 1a4fa8;club deportivo aguila AGU f07a1e 111111;alianza futbol club (el salvador) ALI f4f4f4 1a3f8c
        tauro futbol club TAU f4f4f4 111111;club deportivo arabe unido ARA 1a3f8c f4f4f4;diriangen futbol club DIR f4f4f4 111111;real esteli futbol club EST d01c24 f4f4f4;cibao futbol club CIB f07a1e 14305c
        brasil BRA f0d81e 0b8a48;argentina ARG 7ac0f0 f4f4f4;portugal POR c8161c 0b7a3e;espanha ESP c8161c f0c01e;franca FRA 1a3f90 f4f4f4;alemanha ALE f4f4f4 111111;inglaterra ING f4f4f4 c8161c;uruguai URU 6ab4e8 f4f4f4;colombia COL f0d01e 1a3f90;italia ITA 1a5cb8 f4f4f4;marrocos MAR c1272d 006233;holanda HOL f07a1e f4f4f4;paises baixos HOL f07a1e f4f4f4
        """.trim().split(';', '\n').mapNotNull { l -> val p = l.trim().split(' '); if (p.size < 4) null else p.dropLast(3).joinToString(" ") to Badge(p[p.size - 3], 0xFF000000 or p[p.size - 2].toLong(16), 0xFF000000 or p.last().toLong(16)) }.toMap()
    }
    private val quiet = longArrayOf(0xFF4A5A78, 0xFF5A4A78, 0xFF4A7868, 0xFF786A4A, 0xFF784A58, 0xFF4A6F78)
    private val small = setOf("fc", "ec", "sc", "ac", "de", "da", "do", "dos", "e", "clube", "club", "esporte", "futebol", "atletico", "real", "sao", "santa", "santo", "the", "united", "city")

    /** De quem são as cores de um nome que muitos clubes usam. Os outros, quando o launcher não os conhece, ficam com as sóbrias. */
    private val owners = mapOf("barcelona" to "futbol club barcelona", "liverpool" to "liverpool football club", "everton" to "everton football club", "arsenal" to "arsenal football club", "santos" to "santos futebol clube", "guarani" to "guarani futebol clube", "fortaleza" to "fortaleza esporte clube",
        "internacional" to "sport club internacional", "botafogo" to "botafogo de futebol e regatas", "portuguesa" to "associacao portuguesa de desportos", "sporting" to "sporting clube de portugal", "racing" to "racing club", "independiente" to "club atletico independiente", "river plate" to "club atletico river plate", "san lorenzo" to "club atletico san lorenzo de almagro", "estudiantes" to "club estudiantes de la plata", "nacional" to "nacional futebol clube", "vitoria" to "esporte clube vitoria")

    /** [id] é o endereço do clube, para quem tem o mesmo nome de outro não vestir as cores dele. */
    fun of(name: String, id: String = ""): Badge {
        Latin.of(id)?.badge?.let { return it }; if (id.isNotEmpty()) table[id]?.let { return it }
        val n = Club.key(name); if (id.isEmpty() || Latin.of(id) == null && (owners[n] ?: id) == id) table[n]?.let { return it }
        val words = n.split(' ', '-', '.').filter { it.isNotEmpty() }
        val best = words.firstOrNull { it !in small && it.length > 2 } ?: words.firstOrNull().orEmpty()
        return Badge(best.filter(Char::isLetterOrDigit).take(3).uppercase(), quiet[Math.floorMod(n.hashCode(), quiet.size)], 0xFFE8EAF0)
    }

    /** Os clubes que mais gente procura, na ordem em que aparecem para escolher, com o nome do artigo de cada um. */
    val popular: List<Team> = listOf(
        "Flamengo" to "Clube de Regatas do Flamengo", "Corinthians" to "Sport Club Corinthians Paulista", "Palmeiras" to "Sociedade Esportiva Palmeiras", "São Paulo" to "São Paulo Futebol Clube", "Santos" to "Santos Futebol Clube",
        "Vasco da Gama" to "Club de Regatas Vasco da Gama", "Fluminense" to "Fluminense Football Club", "Botafogo" to "Botafogo de Futebol e Regatas", "Grêmio" to "Grêmio Foot-Ball Porto Alegrense", "Internacional" to "Sport Club Internacional",
        "Cruzeiro" to "Cruzeiro Esporte Clube", "Atlético Mineiro" to "Clube Atlético Mineiro", "Bahia" to "Esporte Clube Bahia", "Vitória" to "Esporte Clube Vitória", "Fortaleza" to "Fortaleza Esporte Clube",
        "Ceará" to "Ceará Sporting Club", "Sport" to "Sport Club do Recife", "Athletico Paranaense" to "Club Athletico Paranaense", "Coritiba" to "Coritiba Foot Ball Club", "Remo" to "Clube do Remo",
        "Red Bull Bragantino" to "Red Bull Bragantino", "Goiás" to "Goiás Esporte Clube", "Paysandu" to "Paysandu Sport Club", "Santa Cruz" to "Santa Cruz Futebol Clube", "Chapecoense" to "Associação Chapecoense de Futebol",
        "Juventude" to "Esporte Clube Juventude", "Avaí" to "Avaí Futebol Clube", "Vila Nova" to "Vila Nova Futebol Clube", "Mirassol" to "Mirassol Futebol Clube", "Atlético Goianiense" to "Atlético Clube Goianiense",
        "América Mineiro" to "América Futebol Clube (Belo Horizonte)", "Novorizontino" to "Grêmio Novorizontino", "Criciúma" to "Criciúma Esporte Clube", "CRB" to "Clube de Regatas Brasil", "Náutico" to "Clube Náutico Capibaribe",
        "Ponte Preta" to "Associação Atlética Ponte Preta", "Guarani" to "Guarani Futebol Clube", "Figueirense" to "Figueirense Futebol Clube", "Botafogo-PB" to "Botafogo Futebol Clube (João Pessoa)", "Tocantinópolis" to "Tocantinópolis Esporte Clube",
        "Real Madrid" to "Real Madrid Club de Fútbol", "Barcelona" to "Futbol Club Barcelona", "Manchester City" to "Manchester City Football Club", "Liverpool" to "Liverpool Football Club", "Arsenal" to "Arsenal Football Club",
        "Chelsea" to "Chelsea Football Club", "Manchester United" to "Manchester United Football Club", "Bayern de Munique" to "FC Bayern München", "Borussia Dortmund" to "Borussia Dortmund", "Paris Saint-Germain" to "Paris Saint-Germain Football Club",
        "Internazionale" to "Football Club Internazionale Milano", "Benfica" to "Sport Lisboa e Benfica", "Porto" to "Futebol Clube do Porto", "Sporting" to "Sporting Clube de Portugal",
    ).map { (name, article) -> Team(Club.key(article), name, article) }
    private val abroad = mapOf("Real Madrid" to "espanha", "Barcelona" to "espanha", "Manchester City" to "inglaterra", "Liverpool" to "inglaterra", "Arsenal" to "inglaterra", "Chelsea" to "inglaterra", "Manchester United" to "inglaterra", "Bayern de Munique" to "alemanha", "Borussia Dortmund" to "alemanha",
        "Paris Saint-Germain" to "franca", "Internazionale" to "italia", "Benfica" to "portugal", "Porto" to "portugal", "Sporting" to "portugal")
    /** O país de um dos clubes mais procurados. */
    fun land(t: Team): String = abroad[t.name]?.let { Cups.of(it)?.where } ?: Cup.Group.BRAZIL.title
}
