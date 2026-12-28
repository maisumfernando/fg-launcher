package com.fglauncher.app.football

/** Um clube que o launcher já conhece antes de ler qualquer página: [cup] é o campeonato nacional dele, e [also], como mais ele é chamado. */
class Known(val cup: String, val team: Team, val badge: Badge?, val english: String, val nick: String, internal val also: List<String>, internal val spanish: String)

/**
 * Os clubes da primeira divisão dos vizinhos e do México, com o artigo de cada um nas duas línguas em que o launcher lê. Sem isto, um
 * torcedor da Liga MX só acharia o time dele depois de abrir a Liga MX, e o Barcelona de Guayaquil teria as cores do da Catalunha.
 * Em cada linha: nome, artigo em inglês, artigo em português, letras e cores, por que nome também se procura, outros endereços do artigo em inglês e
 * o endereço do artigo em espanhol, quando ele é outro.
 */
object Latin {
    private const val LIST = """
        #argentina
        Boca Juniors|Boca Juniors|Club Atlético Boca Juniors|BOC 14408c f0c01e|xeneize
        River Plate|Club Atlético River Plate|Club Atlético River Plate|RIV f4f4f4 d01c24|millonario
        Racing|Racing Club de Avellaneda|Racing Club|RAC 6ab4e8 f4f4f4|avellaneda
        Independiente|Club Atlético Independiente|Club Atlético Independiente|IND d01c24 f4f4f4|avellaneda
        San Lorenzo|San Lorenzo de Almagro|Club Atlético San Lorenzo de Almagro|SLO 1a3f8c c8202a|almagro
        Estudiantes de La Plata|Estudiantes de La Plata|Club Estudiantes de La Plata|EST d01c24 f4f4f4
        Vélez Sarsfield|Club Atlético Vélez Sarsfield|Club Atlético Vélez Sarsfield|VEL f4f4f4 1a4fa8
        Rosario Central|Rosario Central|Club Atlético Rosario Central|ROS 1a4fa8 f0c81e
        Newell's Old Boys|Newell's Old Boys|Club Atlético Newell's Old Boys|NOB d01c24 111111|rosario
        Huracán|Club Atlético Huracán|Club Atlético Huracán|HUR f4f4f4 d01c24
        Talleres|Talleres de Córdoba|Club Atlético Talleres|TAL 14264c f4f4f4|cordoba||club atletico talleres (cordoba)
        Belgrano|Club Atlético Belgrano|Club Atlético Belgrano|BEL 6ab4e8 111111|cordoba
        Lanús|Club Atlético Lanús|Club Atlético Lanús|LAN 7a1a30 f4f4f4
        Argentinos Juniors|Argentinos Juniors|Asociación Atlética Argentinos Juniors|ARG d01c24 f4f4f4
        Gimnasia La Plata|Club de Gimnasia y Esgrima La Plata|Club de Gimnasia y Esgrima La Plata|GIM f4f4f4 14264c|esgrima
        Banfield|Club Atlético Banfield|Club Atlético Banfield|BAN 0b8a48 f4f4f4
        Unión|Unión de Santa Fe|Club Atlético Unión|UNI d01c24 f4f4f4|santa fe||club atletico union (santa fe)
        Instituto|Instituto Atlético Central Córdoba|Instituto Atlético Central Córdoba|INS d01c24 f4f4f4|cordoba
        Platense|Club Atlético Platense|Club Atlético Platense|PLA f4f4f4 5a3420
        Tigre|Club Atlético Tigre|Club Atlético Tigre|TIG 1a4fa8 d01c24
        Atlético Tucumán|Atlético Tucumán|Club Atlético Tucumán|ATU 6ab4e8 f4f4f4
        Central Córdoba|Central Córdoba de Santiago del Estero|Club Atlético Central Córdoba|CCO 111111 f4f4f4|santiago del estero||club atletico central cordoba (santiago del estero)
        Defensa y Justicia|Defensa y Justicia|Club Social y Deportivo Defensa y Justicia|DYJ f0dc1e 0b8a48
        Godoy Cruz|Godoy Cruz Antonio Tomba|Club Deportivo Godoy Cruz Antonio Tomba|GOD 1a4fa8 f4f4f4|mendoza
        Independiente Rivadavia|Independiente Rivadavia|Club Sportivo Independiente Rivadavia|IRI 1a4fa8 f4f4f4|mendoza
        Gimnasia Mendoza|Gimnasia y Esgrima de Mendoza|Club Atlético Gimnasia y Esgrima (Mendoza)|GMZ f4f4f4 111111|esgrima
        San Martín de San Juan|San Martín de San Juan|Club Atlético San Martín (San Juan)|SMA 0b8a48 111111
        Sarmiento|Club Atlético Sarmiento|Club Atlético Sarmiento|SAR 0b8a48 f4f4f4|junin||club atletico sarmiento (junin)
        Aldosivi|Club Atlético Aldosivi|Club Atlético Aldosivi|ALD 0b8a48 f0dc1e|mar del plata
        Barracas Central|Barracas Central|Club Atlético Barracas Central|BAR d01c24 f4f4f4
        Deportivo Riestra|Deportivo Riestra|Club Deportivo Riestra|RIE 111111 f4f4f4|||deportivo riestra
        Estudiantes de Río Cuarto|Estudiantes de Río Cuarto|Asociación Atlética Estudiantes|ERC 6ab4e8 f4f4f4
        #bolivia
        Bolívar|Club Bolívar|Club Bolívar|BOL 6ab4e8 f4f4f4|la paz
        The Strongest|The Strongest|Club The Strongest|STR f0c81e 111111|la paz
        Always Ready|Club Always Ready|Club Always Ready|ALW d01c24 f4f4f4|el alto
        Blooming|Club Blooming|Club Social, Cultural y Deportivo Blooming|BLO 6ab4e8 f4f4f4|santa cruz||club blooming
        Oriente Petrolero|Oriente Petrolero|Club Deportivo Oriente Petrolero|ORI 0b8a48 f4f4f4|santa cruz
        Jorge Wilstermann|C.D. Jorge Wilstermann|Club Deportivo Jorge Wilstermann|WIL d01c24 1a4fa8|cochabamba
        Aurora|Club Aurora|Club Aurora|AUR 6ab4e8 f4f4f4|cochabamba||club deportivo aurora
        Real Potosí|Club Real Potosí|Club Real Potosí|RPO 8c5ab8 f4f4f4
        Nacional Potosí|C.A. Nacional Potosí|Club Atlético Nacional Potosí|NPO d01c24 f4f4f4
        Guabirá|Club Deportivo Guabirá|Club Deportivo Guabirá|GUA d01c24 1a4fa8|||club deportivo socio cultural guabira
        Independiente Petrolero|Club Independiente Petrolero|Club Independiente Petrolero|INP d01c24 f4f4f4|sucre
        San José|GV San José|Club Gualberto Villarroel Club Deportivo San José|SJO 1a4fa8 f4f4f4|oruro||gv san jose
        Universitario de Vinto|F.C. Universitario de Vinto|Fútbol Club Universitario
        Real Oruro|CDT Real Oruro|Club Deportivo Totora Real Oruro
        San Antonio Bulo Bulo|C.D. San Antonio Bulo Bulo|Club Deportivo San Antonio Bulo Bulo
        Real Tomayapo|C.D. Real Tomayapo|Club Deportivo Real Tomayapo||tarija
        Academia del Balompié|Academia del Balompié Boliviano|Academia do Balompié Boliviano||abb||club abb
        #chile
        Colo-Colo|Colo-Colo|Club Social y Deportivo Colo-Colo|COL f4f4f4 111111
        Universidad de Chile|Club Universidad de Chile|Club Universidad de Chile|UCH 1a3f8c d01c24|la u
        Universidad Católica|Club Deportivo Universidad Católica|Club Deportivo Universidad Católica|UCA f4f4f4 1a4fa8|||club deportivo universidad catolica (futbol)
        Palestino|Club Deportivo Palestino|Club Deportivo Palestino|PAL 0b8a48 d01c24
        Unión Española|Unión Española|Unión Española|UES d01c24 f0c81e
        Everton|Everton de Viña del Mar|Everton de Viña del Mar|EVE 1a4fa8 f0c81e|vina del mar
        Coquimbo Unido|Coquimbo Unido|Coquimbo Unido|COQ f0c81e 111111
        Cobresal|C.D. Cobresal|Club de Deportes Cobresal|COB f07a1e 0b8a48||cobresal
        O'Higgins|O'Higgins F.C.|Club Deportivo O'Higgins|OHI 6ab4e8 f4f4f4|rancagua
        Huachipato|Huachipato FC|Club Deportivo Huachipato|HUA 1a4fa8 111111|talcahuano
        Audax Italiano|Audax Italiano|Audax Italiano La Florida|AUD 0b8a48 f4f4f4|||audax italiano
        Ñublense|Ñublense|Club Deportivo Ñublense|NUB d01c24 f4f4f4|chillan
        Deportes La Serena|Deportes La Serena|Club de Deportes La Serena|SER 9a1a30 f4f4f4
        Unión La Calera|Unión La Calera|Club de Deportes Unión La Calera|CAL d01c24 f4f4f4
        Deportes Iquique|Deportes Iquique|Club Deportes Iquique|IQU 6ab4e8 f4f4f4|||club de deportes iquique
        Deportes Limache|Deportes Limache|Club de Deportes Limache|LIM d01c24 f4f4f4
        Deportes Concepción|Deportes Concepción (Chile)|Club Social y de Deportes Concepción|CON 6a2a90 f4f4f4
        Universidad de Concepción|C.D. Universidad de Concepción|Club Deportivo Universidad de Concepción|UDC f0c81e 1a4fa8|||club deportivo universidad de concepcion (futbol)
        #colombia
        Atlético Nacional|Atlético Nacional|Atlético Nacional|NAC 0b8a48 f4f4f4|medellin
        Millonarios|Millonarios F.C.|Millonarios Fútbol Club|MIL 1a4fb0 f4f4f4|bogota
        América de Cali|América de Cali|América de Cali|AME d01c24 f4f4f4
        Junior|Atlético Junior|Club Junior FC|JUN d01c24 f4f4f4|barranquilla||junior de barranquilla
        Deportivo Cali|Deportivo Cali|Deportivo Cali|CAL 0b8a48 f4f4f4
        Santa Fe|Independiente Santa Fe|Independiente Santa Fe|SFE d01c24 f4f4f4|bogota||club independiente santa fe
        Independiente Medellín|Independiente Medellín|Deportivo Independiente Medellín|DIM d01c24 1a4fa8|dim
        Once Caldas|Once Caldas|Once Caldas|ONC f4f4f4 111111|manizales
        Deportes Tolima|Deportes Tolima|Club Deportes Tolima|TOL 8a1a2a f0c81e|ibague||deportes tolima
        Atlético Bucaramanga|Atlético Bucaramanga|Atlético Bucaramanga|BUC f0c81e 0b8a48
        Cúcuta Deportivo|Cúcuta Deportivo|Cúcuta Deportivo|CUC d01c24 111111
        Deportivo Pereira|Deportivo Pereira|Deportivo Pereira|PER f0c81e d01c24
        Deportivo Pasto|Deportivo Pasto|Asociación Deportivo Pasto|PAS d01c24 1a4fa8|||deportivo pasto
        Águilas Doradas|Águilas Doradas|Águilas Doradas Rionegro|AGU f0c020 111111|rionegro||aguilas doradas
        Envigado|Envigado F.C.|Envigado Fútbol Club|ENV f07a1e 0b8a48
        La Equidad|La Equidad|Club Deportivo La Equidad Seguros|EQU 0b8a48 f4f4f4|bogota||club deportivo la equidad
        Internacional de Bogotá|Internacional de Bogotá
        Boyacá Chicó|Boyacá Chicó F.C.|Boyacá Chicó Fútbol Club|BCH 1a4fa8 f4f4f4|tunja||boyaca chico
        Alianza Valledupar|Alianza Valledupar F.C.|Alianza Fútbol Club (Colômbia)||petrolera||alianza valledupar
        Jaguares|Jaguares de Córdoba|Jaguares de Córdoba|JAG 4aa0e0 0b8a48|monteria
        Fortaleza CEIF|Fortaleza F.C.|Fortaleza C. E. I. F.|FOR 1a4fa8 d01c24|bogota|fortaleza c.e.i.f.|fortaleza futbol club
        Llaneros|Llaneros F.C.|Llaneros Fútbol Club||villavicencio||club llaneros
        Unión Magdalena|Unión Magdalena|Unión Magdalena|UMA 1a4fa8 d01c24|santa marta
        #equador
        Barcelona|Barcelona S.C.|Barcelona Sporting Club|BSC f0dc1e 111111|guayaquil
        LDU Quito|LDU Quito|Liga Deportiva Universitaria (Quito)|LDU f4f4f4 d01c24|liga de quito|l.d.u. quito|liga deportiva universitaria de quito
        Emelec|Club Sport Emelec|Club Sport Emelec|EME 1a4fa8 8c9098|guayaquil|c.s. emelec
        Independiente del Valle|Independiente del Valle|Independiente del Valle|IDV 111111 1a4fa8
        Aucas|S.D. Aucas|Sociedad Deportiva Aucas|AUC f0c020 d01c24|quito
        El Nacional|C.D. El Nacional|Club Deportivo El Nacional|NAC d01c24 1a4fa8|quito|club deportivo el nacional
        Universidad Católica|C.D. Universidad Católica (Ecuador)|Club Deportivo Universidad Católica (Equador)|UCE 6ab4e8 f4f4f4|quito|c.d. universidad catolica del ecuador|club deportivo universidad catolica (ecuador)
        Deportivo Cuenca|Deportivo Cuenca|Club Deportivo Cuenca|CUE d01c24 f0c81e||c.d. cuenca|club deportivo cuenca (ecuador)
        Delfín|Delfín S.C.|Delfín Sporting Club|DEL f0c81e 1a4fa8|manta
        Macará|Club Deportivo Macará|Club Deportivo Macará|MAC 6ab4e8 f4f4f4|ambato|c.s.d. macara
        Técnico Universitario|C.D. Técnico Universitario|Club Técnico Universitario|TEC d01c24 f4f4f4|ambato
        Mushuc Runa|Mushuc Runa S.C.|Mushuc Runa Sporting Club|MUS d01c24 0b8a48|ambato|mushuc runa
        Orense|Orense S.C.|Orense Sporting Club||machala
        Libertad|Libertad F.C. (Ecuador)|Libertad Fútbol Club||loja||libertad futbol club (ecuador)
        Manta|Manta F.C.|Manta Fútbol Club|MAN 6ab4e8 f4f4f4
        Guayaquil City|Guayaquil City F.C.|Guayaquil City Fútbol Club
        Vinotinto|Vinotinto F.C. Ecuador|Vinotinto del Ecuador Fútbol Club|VIN 7a1a30 f4f4f4
        Leones del Norte|Leones F.C. (Ecuador)|Club Deportivo Leones del Norte||||leones futbol club
        #paraguai
        Olimpia|Club Olimpia|Club Olimpia|OLI f4f4f4 111111|assuncao
        Cerro Porteño|Cerro Porteño|Club Cerro Porteño|CCP 1a3f8c c8202a|assuncao
        Libertad|Club Libertad|Club Libertad|LIB 111111 f4f4f4|assuncao
        Guaraní|Club Guaraní|Club Guaraní|GUA f0c81e 111111|assuncao
        Nacional|Club Nacional|Club Nacional|NAC f4f4f4 d01c24|assuncao||club nacional (paraguay)
        Sportivo Luqueño|Sportivo Luqueño|Club Sportivo Luqueño|LUQ 1a4fa8 f0c81e|luque
        Sportivo Trinidense|Sportivo Trinidense|Club Sportivo Trinidense|TRI f0c81e 1a4fa8
        Sportivo Ameliano|Sportivo Ameliano|Club Sportivo Ameliano
        Recoleta|Recoleta FC|Recoleta Football Club
        2 de Mayo|Club 2 de Mayo|Club Sportivo 2 de Mayo|DOS 3a4a68 e8eaf0|pedro juan caballero
        Rubio Ñu|Club Rubio Ñu|Club Rubio Ñu|RUB 0b8a48 f4f4f4
        San Lorenzo|Club Sportivo San Lorenzo|Club Sportivo San Lorenzo|SLO d01c24 1a4fa8
        General Caballero|Club General Caballero (Juan León Mallorquín)|Club General Caballero (Juan León Mallorquín)|GCA d01c24 f4f4f4|||club general caballero (j. leon mallorquin)
        Tembetary|Club Atlético Tembetary
        #peru
        Alianza Lima|Alianza Lima|Club Alianza Lima|ALI 14305c f4f4f4||club alianza lima
        Universitario|Club Universitario de Deportes|Club Universitario de Deportes|UNI f0e6c8 8a1a2a|la u lima
        Sporting Cristal|Sporting Cristal|Club Sporting Cristal|CRI 6ab4e8 f4f4f4|lima
        Melgar|FBC Melgar|Foot Ball Club Melgar|MEL d01c24 111111|arequipa
        Cienciano|Cienciano|Club Sportivo Cienciano|CIE d01c24 f4f4f4|cusco||club cienciano
        Cusco|Cusco FC|Cusco Fútbol Club|CUS f0b01e 111111|garcilaso
        Sport Boys|Sport Boys|Sport Boys Association|BOY f0a8c0 111111|callao
        Sport Huancayo|Sport Huancayo|Club Sport Huancayo|HUA d01c24 f4f4f4
        ADT|Asociación Deportiva Tarma|Asociación Deportiva Tarma|ADT 6ab4e8 f4f4f4|tarma
        Deportivo Garcilaso|Deportivo Garcilaso|Club Deportivo Garcilaso|GAR 6ab4e8 f4f4f4|cusco
        Alianza Atlético|Alianza Atlético|Club Alianza Atlético de Sullana||sullana||club alianza atletico sullana
        Atlético Grau|Atlético Grau|Club Atlético Grau|GRA f4f4f4 d01c24|piura
        UTC|Club Universidad Técnica de Cajamarca|Universidad Técnica de Cajamarca|UTC 7a1a30 f0e6c8|cajamarca|universidad tecnica de cajamarca|club universidad tecnica de cajamarca
        Los Chankas|Club Deportivo Los Chankas|Club Deportivo Los Chankas||andahuaylas
        Comerciantes Unidos|Comerciantes Unidos|||cutervo||club deportivo comerciantes unidos
        Juan Pablo II|ADC Juan Pablo II College|||||asociacion club deportivo juan pablo ii college
        Deportivo Moquegua|Club Deportivo Moquegua
        Cajamarca|FC Cajamarca|||||futbol club cajamarca
        Ayacucho|Ayacucho FC|Ayacucho Fútbol Club
        Binacional|Deportivo Binacional FC|Escuela Municipal Deportivo Binacional||juliaca||deportivo binacional futbol club
        Alianza Universidad|Alianza Universidad|Club Alianza Universidad de Huánuco||huanuco||alianza universidad de huanuco
        #uruguai
        Peñarol|Peñarol|Club Atlético Peñarol|PEN 111111 f0c81e|montevideu
        Nacional|Club Nacional de Football|Club Nacional de Football|NAC f4f4f4 1a4fa8|montevideu
        Defensor Sporting|Defensor Sporting|Defensor Sporting Club|DEF 5a2a90 f4f4f4|montevideu
        Danubio|Danubio F.C.|Danubio Fútbol Club|DAN f4f4f4 111111|montevideu
        Liverpool|Liverpool F.C. (Montevideo)|Liverpool Fútbol Club|LIV 111111 1a4fa8|montevideu
        Montevideo Wanderers|Montevideo Wanderers F.C.|Montevideo Wanderers Fútbol Club|WAN 111111 f4f4f4
        Racing|Racing Club de Montevideo|Racing Club de Montevideo|RAC 0b8a48 f4f4f4|montevideu
        River Plate|Club Atlético River Plate (Montevideo)|Club Atlético River Plate (Uruguai)|RIV d01c24 f4f4f4|montevideu||club atletico river plate (uruguay)
        Montevideo City Torque|Montevideo City Torque|Montevideo City Torque|TOR 6ab4e8 f4f4f4
        Cerro|C.A. Cerro|Club Atlético Cerro|CER 6ab4e8 f4f4f4|montevideu
        Cerro Largo|Cerro Largo F.C.|Cerro Largo Fútbol Club|CLA 1a4fa8 f4f4f4|melo
        Boston River|Boston River|Boston River|BOS d01c24 0b8a48|||club atletico boston river
        Progreso|C.A. Progreso|Club Atlético Progreso|PRO d01c24 f0c81e
        Juventud|Juventud de Las Piedras|Club Atlético Juventud (Uruguai)|JUV 1a4fa8 f4f4f4|las piedras||club atletico juventud (las piedras)
        Plaza Colonia|Club Plaza Colonia de Deportes|Club Plaza Colonia de Deportes|PLA 0b8a48 f4f4f4
        Miramar Misiones|Miramar Misiones|Club Sportivo Miramar Misiones|MIS 111111 f4f4f4
        Albion|Albion F.C.|Albion Football Club|ALB 1a4fa8 d01c24
        Deportivo Maldonado|Deportivo Maldonado|Club Deportivo Maldonado|MAL d01c24 0b8a48
        Central Español|Central Español|Central Español Fútbol Club|CEN 1a4fa8 d01c24
        #venezuela
        Caracas|Caracas F.C.|Caracas Fútbol Club|CAR d01c24 111111
        Deportivo Táchira|Deportivo Táchira F.C.|Deportivo Táchira Fútbol Club|TAC f0c81e 111111|san cristobal
        Carabobo|Carabobo F.C.|Carabobo Fútbol Club|CBO 8a1a2a f4f4f4|valencia
        Deportivo La Guaira|Deportivo La Guaira F.C.|Deportivo La Guaira|GUA f07a1e 111111|||deportivo la guaira futbol club
        Zamora|Zamora F.C.|Zamora Fútbol Club|ZAM f4f4f4 111111|barinas
        Estudiantes de Mérida|Estudiantes de Mérida F.C.|Estudiantes de Mérida Fútbol Club|EDM d01c24 f4f4f4
        Portuguesa|Portuguesa F.C.|Portuguesa Fútbol Club|POR d01c24 111111|acarigua
        Monagas|Monagas S.C.|Monagas Sport Club|MON 1a4fa8 8a1a2a|maturin
        Metropolitanos|Metropolitanos F.C.|Metropolitanos Fútbol Club|MET 5a2a90 f4f4f4|caracas
        Puerto Cabello|Academia Puerto Cabello|Academia Puerto Cabello||||academia puerto cabello club de futbol
        Universidad Central|Universidad Central de Venezuela F.C.|Universidad Central de Venezuela Fútbol Club||ucv
        Trujillanos|Trujillanos F.C.|Trujillanos Fútbol Club|TRU f0c81e 5a3420|valera
        Rayo Zuliano|Deportivo Rayo Zuliano|Deportivo Rayo Zuliano||maracaibo
        Anzoátegui|Anzoátegui F.C.|Anzoátegui Fútbol Club||||anzoategui futbol club (2021)
        Yaracuyanos|Yaracuyanos F.C.|Yaracuyanos Fútbol Club
        #mexico
        América|Club América|Club de Fútbol América|AME f0dc3a 14305c|aguilas||club america
        Guadalajara|C.D. Guadalajara|Club Deportivo Guadalajara|GDL d01c24 f4f4f4|chivas||club deportivo guadalajara (mexico)
        Cruz Azul|Cruz Azul|Club de Fútbol Cruz Azul|CAZ 1a4fb0 f4f4f4
        Pumas UNAM|Pumas UNAM|Club Universidad Nacional|PUM 14305c c9a24a
        Tigres UANL|Tigres UANL|Club Tigres de la Universidad Autónoma de Nuevo León|TIG f0b01e 1a4fa8|||tigres de la uanl
        Monterrey|C.F. Monterrey|Club de Fútbol Monterrey|MTY 14305c f4f4f4|rayados
        Toluca|Deportivo Toluca F.C.|Deportivo Toluca Fútbol Club|TOL c8161c f4f4f4|diablos|toluca fc
        Santos Laguna|Santos Laguna|Club Santos Laguna|SAN 0b8a48 f4f4f4|torreon
        León|Club León|Club León|LEO 0b7a3e f4f4f4
        Pachuca|C.F. Pachuca|Club de Fútbol Pachuca|PAC 1a4fa8 f4f4f4|tuzos
        Atlas|Atlas F.C.|Atlas Fútbol Club|ATS c8161c 111111
        Tijuana|Club Tijuana|Club Tijuana Xoloitzcuintles de Caliente|TIJ c8161c 111111|xolos||club tijuana
        Necaxa|Club Necaxa|Club Necaxa|NEC d01c24 f4f4f4|rayos
        Puebla|Club Puebla|Club Puebla|PUE 1a4fa8 f4f4f4
        Querétaro|Querétaro F.C.|Querétaro Fútbol Club|QRO 1a4fa8 111111|gallos
        Atlético San Luis|Atlético San Luis|Club Atlético de San Luis|ASL d01c24 f4f4f4
        Juárez|FC Juárez|Fútbol Club Juárez|JUA 0b8a48 111111|bravos
        Atlante|Atlante F.C.|Atlante Fútbol Club|ATL 14305c a01c44|potros
        Mazatlán|Mazatlán F.C.|Mazatlán Fútbol Club|MAZ 5a2a90 f4f4f4
    """

    val all: List<Known> by lazy {
        var cup = ""
        LIST.trim().lines().mapNotNull { l ->
            val s = l.trim(); if (s.startsWith("#")) { cup = s.drop(1); return@mapNotNull null }
            val p = s.split('|'); fun at(i: Int) = p.getOrNull(i).orEmpty()
            val b = at(3).split(' ').takeIf { it.size == 3 }?.let { Badge(it[0], 0xFF000000 or it[1].toLong(16), 0xFF000000 or it[2].toLong(16)) }
            Known(cup, Team(Club.key(at(2).ifEmpty { at(1) }), at(0), at(2)), b, at(1), at(4), at(5).split(';').filter { it.isNotEmpty() }, at(6))
        }
    }
    private val byId by lazy { all.associateBy { it.team.id } }
    private val byEnglish by lazy { HashMap<String, Known>().also { m -> all.forEach { k -> (k.also + Club.key(k.english)).forEach { m[it] = k } } } }
    private val bySpanish by lazy { all.filter { it.spanish.isNotEmpty() }.associateBy { it.spanish } }

    fun of(id: String): Known? = byId[id]
    /** O clube de um artigo em inglês. Não pergunta nada à internet, e o endereço dele não muda com o nome do artigo daqui. */
    fun english(key: String): Known? = byEnglish[key]
    /** O mesmo para um artigo em espanhol, que quase sempre tem o nome do daqui. */
    fun spanish(key: String): Known? = bySpanish[key] ?: byId[key]

    private val DULL = setOf("fc", "f", "c", "cf", "cd", "ca", "cs", "sc", "ac", "ad", "sd", "fbc", "club", "de", "del", "la", "el", "los", "deportes", "deportivo", "ld", "gfc", "mc")
    private val ASIDE = Regex("\\s*\\([^)]*\\)")
    /** "C. D. Águila" e "Sporting F. C.": as iniciais dizem que é um clube, e não qual. */
    private val LETTERS = Regex("(?:\\b[a-z]\\. ?){2,}")
    private val LONG = Regex("^(?:(?:C|A|L|S)\\. ?(?:D|S|A|F)\\. ?|CD |CS |AD |LD |Club (?:Deportivo|Sport|Atlético) )|(?: F\\. ?C\\.?| FC)$")
    fun short(name: String): String = LONG.replace(name, "").trim().ifEmpty { name }
    private fun words(name: String) = LETTERS.replace(Club.key(name)) { it.value.filter(Char::isLetter) + " " }.split(' ', '.', '-', '(', ')').filter { it.isNotEmpty() && it !in DULL }.toSet()

    /**
     * De quem é um nome sem endereço, como quase todos das rodadas em espanhol. [called] são os nomes da página principal do mesmo
     * campeonato. Vale o nome igual; sem ele, o que só um clube de lá pode ser. Na dúvida entre dois, nenhum.
     */
    fun named(name: String, cup: String, called: Map<String, Club>): Club? {
        fun same(n: String): Club? = called[Club.key(n)] ?: all.firstOrNull { it.cup == cup && Club.key(n).let { k -> k == Club.key(it.team.name) || k == Club.key(it.english) || k == Club.key(it.nick) } }?.let { Club(it.team.id, it.team.name) }
        same(name)?.let { return it }
        val bare = ASIDE.replace(name, "").trim(); if (bare != name && bare.isNotEmpty()) same(bare)?.let { return it }
        val w = words(bare).ifEmpty { return null }
        val pool = called.entries.map { words(it.key) to it.value } + all.filter { it.cup == cup && called.values.none { c -> c.id == it.team.id } && called.isEmpty() }.map { words(it.team.name) to Club(it.team.id, it.team.name) }
        for (fit in listOf<(Set<String>) -> Boolean>({ it == w }, { it.isNotEmpty() && (w.containsAll(it) || it.containsAll(w)) })) pool.filter { fit(it.first) }.map { it.second }.distinctBy { it.id }.let { if (it.size == 1) return it[0]; if (it.size > 1) return null }
        return null
    }
}
