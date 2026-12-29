package com.fglauncher.app.core

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable

enum class LightMode(val label: String) { DARK(k("Escuro")), LIGHT(k("Claro")), AUTO(k("Automático, pelo horário")) }

/** O papel de parede do tempo: o céu da cidade. Ele é um fundo do tema com nome próprio, e não um tipo novo: quem volta a uma versão antiga vê o Brisa no lugar. */
val Config.skyWall: Boolean get() = ambient == AmbientKind.LIVING && living == Sky.ID

enum class AmbientKind(val label: String) { LIVING(k("Fundo do tema")), PHOTO(k("Fotografia")), AERIAL(k("Vídeo aéreo")), PLAIN(k("Cor lisa")) }

enum class CardShape(val label: String) { BANNER(k("Capa larga")), SQUARE(k("Quadrado")), CIRCLE(k("Círculo")) }

enum class ClockStyle(val label: String) { WIDE(k("Amplo")), LIGHT(k("Leve")), STACKED(k("Empilhado")), COMPACT(k("Discreto")), HIDDEN(k("Sem relógio")) }

enum class Motion(val label: String, val factor: Float) { FLUID(k("Fluida"), 1f), QUICK(k("Rápida"), 0.55f), REDUCED(k("Reduzida"), 0f) }

enum class HeroSize(val label: String, val fraction: Float) { TALL(k("Alto"), 0.50f), MEDIUM(k("Médio"), 0.34f), SHORT(k("Baixo"), 0.17f) }

enum class RowKind(val label: String) {
    FAVORITES(k("Favoritos")),
    NOW(k("Mais usados neste horário")),
    RECENTS(k("Abertos recentemente")),
    INPUTS(k("Entradas")),
    CONTINUE(k("Continuar assistindo")),
    SHORTCUTS(k("Atalhos")),
    CAMERAS(k("Câmeras")),
    GROUP(k("Grupo de aplicativos")),
}

/** Como as versões novas do launcher chegam. */
enum class UpdateMode(val label: String) { NOTICE(k("Avisar, e eu aperto OK")), AUTO(k("Instalar sozinho")), MANUAL(k("Só quando eu pedir")) }

/** Uma fileira da tela inicial. A ordem na lista é a ordem na tela. */
@Serializable
data class RowSpec(
    val id: String,
    val kind: RowKind,
    val title: String,
    val visible: Boolean = true,
    val apps: List<String> = emptyList(),
)

/** Um ajuste do fabricante que a pessoa ensinou ao launcher: ver [com.fglauncher.app.system.Learner]. */
@Serializable
data class LearnedSetting(
    val id: String,
    val title: String,
    val space: String,
    val key: String,
    val options: List<LearnedOption>,
)

@Serializable
data class LearnedOption(val label: String, val value: String)

/** O que um botão do controle faz. [app] vazio vale em qualquer lugar; preenchido, só dentro daquele aplicativo. [scan]: ver [RemoteButton]. */
@Serializable
data class ButtonRule(val key: Int, val press: Press, val action: String, val app: String = "", val name: String = "", val scan: Int = 0)

@Serializable
enum class Press(val label: String) { SHORT(k("Um toque")), DOUBLE(k("Dois toques")), TRIPLE(k("Três toques")), LONG(k("Segurar")) }

/** Uma sequência de ações com nome: "Noite de filme", "Modo jogo"... */
@Serializable
data class Macro(val id: String, val name: String, val steps: List<String>)

/** Lente à mostra numa câmera de imagem dupla, que manda as duas empilhadas num vídeo só. */
@Serializable
enum class Lens(val label: String) { BOTH(k("As duas")), TOP(k("Só a de cima")), BOTTOM(k("Só a de baixo")), LEFT(k("Só a da esquerda")), RIGHT(k("Só a da direita")) }

@Serializable
data class Camera(
    val id: String,
    val name: String,
    val brand: String,
    val host: String = "",
    val user: String = "",
    val password: String = "",
    val url: String = "",
    val lowUrl: String = "",
    val dual: Boolean = false,
    val lens: Lens = Lens.BOTH,
    val sound: Boolean = false,
    val transport: String = "auto",
    val control: String = "",
    val profile: String = "",
    /** O jeito de abrir que funcionou da última vez: ver [com.fglauncher.app.camera.Way]. */
    val way: String = "",
    /** A câmera atende uma conversa por vez: a miniatura termina antes de a tela cheia abrir. */
    val solo: Boolean = false,
)

/** Uma lista de canais. O conteúdo baixado fica num arquivo à parte: aqui só o que a pessoa escolheu. */
@Serializable
data class Playlist(
    val id: String,
    val name: String,
    val url: String,
    val guide: String = "",
    val hiddenGroups: Set<String> = emptySet(),
    val groupOrder: List<String> = emptyList(),
    val groupNames: Map<String, String> = emptyMap(),
    val updated: Long = 0,
)

@Serializable
data class AppUse(val count: Int = 0, val last: Long = 0, val hours: List<Int> = List(24) { 0 })

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class Config(
    val version: Int = 1,
    val onboarded: Boolean = false,
    val language: String = "",

    // Aparência
    /*
     * Os marcados com [EncodeDefault] mudaram de valor de fábrica na 1.7, e por isso vão sempre escritos. Num arquivo que não os traz, valem os de
     * antes: é o que a pessoa via. Ver [Store.parse].
     */
    @EncodeDefault val theme: String = "vidro",
    val light: LightMode = LightMode.DARK,
    /** Intensidade do vidro líquido nas janelas e nos blocos; 0 é a superfície comum. */
    @EncodeDefault val glass: Int = GLASS,
    /** Quanto o vidro borra o que está atrás dele. */
    @EncodeDefault val glassBlur: Int = GLASS_BLUR,
    /** A intensidade e o desfoque do outro lado: os do vidro líquido, enquanto se usa outro tema, e os de antes, enquanto se usa ele. Vazia, valem os de fábrica. */
    val glassKept: List<Int> = emptyList(),
    /** Matiz que predomina na foto de fundo, para o tema "Da foto"; -1 enquanto não houve foto. */
    val photoHue: Int = -1,
    val motion: Motion = Motion.FLUID,
    val cardShape: CardShape = CardShape.BANNER,
    val cardSize: Int = 100,
    val corner: Int = 14,
    val showLabels: Boolean = true,
    val tintFromApp: Boolean = true,
    val textScale: Int = 100,
    val focusGlow: Boolean = true,
    val clickSound: Boolean = true,
    /** Largura em pixels em que a interface é desenhada: 0 deixa o launcher escolher o que a TV aguenta com folga. */
    val sharpness: Int = 0,
    /** Taxa da tela pedida ao sistema, em quadros por segundo: 0 não pede nada. */
    val rate: Int = 0,

    // Tela inicial
    val clock: ClockStyle = ClockStyle.WIDE,
    val clockSize: Int = 100,
    /** A sombra em volta da hora e da data, sobre uma foto. Há quem prefira a letra limpa. */
    val clockShade: Boolean = true,
    val clock24: Boolean = true,
    val showDate: Boolean = true,
    val greeting: Boolean = false,
    val owner: String = "",
    val hero: HeroSize = HeroSize.TALL,
    val rows: List<RowSpec> = defaultRows,
    /** "Continuar assistindo" já tomou o lugar de "Abertos recentemente", o que aconteceu na 1.8. */
    @EncodeDefault val rowsWatch: Boolean = true,
    /** Aplicativos que a pessoa não quer ver em "Continuar assistindo". */
    val watchOff: Set<String> = emptySet(),
    /** O launcher lembra o que se assistiu, só dentro da TV, para os aplicativos que não contam isso a ela. */
    val watchKeep: Boolean = true,
    /** Aplicativos, pelo nome do pacote, câmeras, como "cam:id", e ferramentas e jogos, como "tool:id", na ordem em que aparecem. */
    val favorites: List<String> = emptyList(),
    val hidden: Set<String> = emptySet(),
    /** Os atalhos, em duas fileiras: a de cima, com o que mais se usa, e a de baixo. Um atalho está numa ou na outra. */
    val shortcuts: List<String> = defaultShortcuts,
    val shortcutsBelow: List<String> = defaultBelow,
    /** Este arquivo já é de uma versão com o atalho das Cotações: ver [current]. */
    val shortcutsMarket: Boolean = false,
    /** Um resumo do vídeo (resolução, quadros, HDR e som) aparece por uns segundos quando ele começa. */
    val statsBanner: Boolean = false,
    /** O canto das estatísticas do vídeo. Vazio: o painel à esquerda, no alto, e o aviso curto no meio. */
    val statsSpot: String = "",
    /** Os botões do alto, da ponta de fora para o canto. "Apoiar o projeto" não está aqui: ele fica sempre no fim. Ver [Bar]. */
    val bar: List<String> = defaultBar,
    /** A lista já é a de duas fileiras, que chegaram na 1.6. */
    val shortcutsTwo: Boolean = false,
    val calmAfter: Int = 3,
    /** Os vídeos do launcher entram no lugar da proteção de tela da TV, também por cima de outros aplicativos. */
    val calmOver: Boolean = true,
    /** Por quantas horas, sem ninguém mexer e sem música, a proteção de tela segura a TV ligada. Zero é sem limite. */
    val calmHours: Int = 8,
    /** Com música tocando, a TV não apaga nem desliga por falta de uso. */
    val musicAwake: Boolean = true,
    val startApp: String = "",

    // Papel de parede e vídeos
    @EncodeDefault val ambient: AmbientKind = AmbientKind.PHOTO,
    /** O fundo desenhado. Com uma fotografia, ele é o que aparece enquanto não há foto nenhuma. */
    @EncodeDefault val living: String = "brisa",
    /** O fundo de antes do tema de vidro, que volta quando ela sai dele. */
    val livingKept: String = "",
    /** O fundo do tema se move devagar. Só fica ligado na TV que o mostra sem engasgo: ver [com.fglauncher.app.ui.kit.LiveWall]. */
    val wallMoves: Boolean = false,
    /** O céu da cidade, em [living], se move: é o que se espera dele. Também se desliga na TV que não dá conta. */
    val skyMoves: Boolean = true,
    @EncodeDefault val photoSource: String = "lands",
    val photoTopic: String = "",
    /** De quantos em quantos minutos a foto troca. */
    val photoEvery: Int = 30,
    /** Trocas de menos de um minuto, em segundos. Zero: valem os minutos. */
    @EncodeDefault val photoSeconds: Int = 30,
    val photoPinned: String = "",
    val photoFavorites: List<String> = emptyList(),
    val veil: Int = 35,
    val artFrame: Boolean = false,
    /** Comunidades do Lemmy escolhidas pela pessoa, no formato nome@servidor. */
    val communities: List<String> = emptyList(),
    val aerialSources: Set<String> = setOf("jetson", "fourcade"),
    /** "auto", "4K" ou "1080p". */
    val aerialQuality: String = "auto",
    val aerialCustom: String = "",
    val aerialClock: Boolean = true,
    val aerialPlace: Boolean = true,
    val calmStyle: AmbientKind = AmbientKind.AERIAL,

    // Clima
    val city: String = "",
    val lat: Double = 0.0,
    val lon: Double = 0.0,

    // Controle remoto
    val buttons: List<ButtonRule> = emptyList(),
    /** Os botões personalizados, com o nome que a pessoa deu. Um que só aparece em [buttons] vale do mesmo jeito: ver [Keymap.all]. */
    val remotes: List<RemoteButton> = emptyList(),
    val fives: List<Five> = emptyList(),
    val swaps: List<Swap> = emptyList(),
    /** Aplicativos em que o controle é só da TV: nenhum botão personalizado vale neles. */
    val plainApps: Set<String> = emptySet(),
    val macros: List<Macro> = emptyList(),
    /** Os blocos do painel rápido, na ordem, e o tamanho dos que não estão no de fábrica: ver [Panel]. */
    val panel: List<String> = defaultPanel,
    val panelSizes: Map<String, String> = emptyMap(),
    /** Quantas vezes o painel rápido já foi aberto, até a dica dele deixar de aparecer. */
    val panelOpens: Int = 0,
    /** A lista já traz as barras, a música e os avisos, que até a 1.4 o painel mostrava por conta própria. */
    val panelGrid: Boolean = false,
    /** A lista já recebeu Bluetooth, imagem e som, que chegaram na 1.7. */
    val panelTrio: Boolean = false,
    val doubleTapMs: Int = 280,
    val longPressMs: Int = 480,
    val pointerSpeed: Int = 100,
    /** O último tamanho da ampliação da tela, e se a imagem acompanha o item em foco. */
    val zoomScale: Float = 2f,
    val zoomFollow: Boolean = true,
    /** Quanto o ponteiro anda com um mouse de verdade; cem é a velocidade da TV. */
    val mouseSpeed: Int = 100,
    /** O botão de configurações rápidas do controle abre o painel do launcher, e não o da TV. */
    val quickKey: Boolean = true,
    /** Nesta TV, esse botão passa pelo launcher. Quando ele não foi apertado, uma janela da TV que apareça sozinha não é o painel que a pessoa pediu. */
    val quickSeen: Boolean = false,
    /** As telas da TV que a pessoa mostrou ao launcher: ver [com.fglauncher.app.system.Original]. */
    val screens: Map<String, String> = emptyMap(),

    // Câmeras e celular
    val cameras: List<Camera> = emptyList(),
    val cameraGrid: Int = 4,
    /** Na tela inicial, a miniatura mostra a câmera ao vivo. Desligado, mostra a última imagem vista. */
    val cameraLive: Boolean = true,
    val phoneKey: String = "",
    val phoneNotices: Boolean = false,
    val noticeSeconds: Int = 7,
    val noticePrivate: Boolean = false,
    /** Aplicativos sobre os quais a pessoa já decidiu: verdadeiro mostra os avisos, falso esconde. Os outros seguem a regra de [com.fglauncher.app.system.Quiet]. */
    val noticeApps: Map<String, Boolean> = emptyMap(),
    /** Os que já tentaram avisar alguma vez, para a lista dos ajustes. */
    val noticeSeen: List<String> = emptyList(),
    /** Onde o aviso aparece: "auto" procura um lugar vago no launcher e usa o alto à direita nos outros aplicativos. */
    val noticeSpot: String = "auto",
    val quietFrom: Int = -1,
    val quietTo: Int = -1,

    // Câmera do FG Cine
    val cineOn: Boolean = true,
    /** O que fazer quando o aplicativo abre no celular: "ask", "full", "float" ou "none". */
    val cineOpen: String = "ask",
    val cineSize: Int = 1,
    /** Canto da janela pequena, a partir do de baixo à direita, no sentido do relógio. */
    val cineCorner: Int = 0,

    // Canais (IPTV)
    val playlists: List<Playlist> = emptyList(),
    val channelFavorites: List<String> = emptyList(),
    val channelRecents: List<String> = emptyList(),
    val hiddenChannels: Set<String> = emptySet(),
    val adultLocked: Boolean = true,

    // Imagem
    val warmth: Int = 0,
    val dim: Int = 0,
    val warmAuto: Boolean = false,

    // Privacidade
    /** Esconder IPs e endereços na tela: 0 não esconde, 1 esconde o texto, 2 esconde também os códigos QR. */
    val hideAddresses: Int = 1,
    /** O texto copiado no celular entra sozinho no campo vazio que estiver aberto na TV. */
    val clipPaste: Boolean = false,
    val pinHash: String = "",
    val locked: Set<String> = emptySet(),
    val lockSettings: Boolean = false,

    val covers: Map<String, String> = emptyMap(),
    val names: Map<String, String> = emptyMap(),
    /** As entradas da TV que a pessoa escondeu e a ordem que ela deu às outras. */
    val inputsHidden: List<String> = emptyList(),
    val inputsOrder: List<String> = emptyList(),
    val learned: List<LearnedSetting> = emptyList(),
    val uses: Map<String, AppUse> = emptyMap(),
    val adbPort: Int = 5555,
    /** Ajustes da TV mudados pelo launcher, com o valor que tinham antes. */
    val undo: Map<String, String> = emptyMap(),
    val homeGuard: Boolean = true,
    /** O assistente já esteve ligado por escolha da pessoa, e ela quer que volte sozinho se a TV o desligar ao reiniciar. */
    val helperOn: Boolean = false,
    val helperKeep: Boolean = true,
    /** Quantas vezes seguidas a TV desligou o assistente que a pessoa ligou. Volta a zero quando ele fica de pé. */
    val helperLost: Int = 0,

    /** Como as versões novas chegam: ver [com.fglauncher.app.system.Updater]. */
    val updates: UpdateMode = UpdateMode.NOTICE,

    /** Modo desktop: ver [com.fglauncher.app.desk.DeskConf]. */
    val desk: com.fglauncher.app.desk.DeskConf = com.fglauncher.app.desk.DeskConf(),
) {
    /** Só os aplicativos entre os favoritos. */
    val favoriteApps: List<String> get() = favorites.filterNot { it.startsWith(CAM) || it.startsWith(TOOL) }

    /** A câmera deste favorito, ou nulo se ele é um aplicativo ou se a câmera já foi removida. */
    fun cameraOf(favorite: String): Camera? = if (favorite.startsWith(CAM)) cameras.firstOrNull { it.id == favorite.substring(CAM.length) } else null

    /** Põe a câmera nos favoritos, no fim da fileira, ou a tira de lá. */
    fun starred(camera: String, on: Boolean): Config = copy(favorites = (favorites - (CAM + camera)).let { if (on) it + (CAM + camera) else it })

    /** Sem esta câmera, em lugar nenhum da tela inicial. */
    fun without(camera: String): Config = copy(cameras = cameras.filterNot { it.id == camera }, favorites = favorites - (CAM + camera))

    /** Traz para hoje o que uma versão anterior deixou gravado: acervos que saíram e o vídeo atrás da tela inicial. */
    fun current(): Config = copy(
        ambient = if (ambient == AmbientKind.AERIAL) AmbientKind.LIVING else ambient,
        photoSource = when { photoSource in setOf("pexels", "unsplash", "picsum") -> "bing"; photoSource == "community" && retired(photoTopic) -> "lands"
            else -> photoSource },
        photoTopic = if (photoSource in setOf("pexels", "unsplash", "picsum") || retired(photoTopic)) "" else photoTopic,
        communities = communities.filterNot(::retired),
        photoFavorites = photoFavorites.map(::unnamed),
        photoPinned = unnamed(photoPinned),
        rows = renamed().let { if (rowsWatch || it == defaultRows) it else watchFirst(it) }, rowsWatch = true,
        shortcuts = shortcuts.let { if ("tools" !in it && rows.any { r -> r.title == "Para agora" }) it + "tools" + "games" else it }.let { if (!desk.known && "desktop" !in it) it + "desktop" else it },
        // Quem já arrumou os atalhos fica com os dele, numa fileira só; quem não mexeu recebe as duas de fábrica.
        // O mesmo com o atalho das Cotações, da 1.9: a fileira de baixo que não foi mexida não está no arquivo, e quem só arrumou a de cima a vê como era.
        shortcutsBelow = if (!shortcutsTwo && shortcuts != defaultShortcuts) emptyList() else if (!shortcutsMarket && shortcuts != defaultShortcuts && shortcutsBelow == defaultBelow) defaultBelow - "tool:market" else shortcutsBelow,
        shortcutsTwo = true, shortcutsMarket = true,
        desk = desk.copy(known = true, bare = true, floor = if (desk.bare) desk.floor else desk.floor?.filterNot { it.id == 10 && it.what == "w:clock" }),
        panel = trio(if (panelGrid || panel == defaultPanel || panel == oldPanel) panel else (listOf("volume", "warm", "dim", "playing") + panel + "notices").distinct()),
        panelGrid = true, panelTrio = true,
        aerialSources = (aerialSources - "pexels").let { if (it == setOf("commons") || it.isEmpty()) setOf("jetson", "fourcade") else it },
    )

    /**
     * Bluetooth, imagem e som, da 1.7. Quem nunca arrumou o painel recebe a ordem nova; quem arrumou fica com a dele e os recebe uma vez só, no
     * fim, antes dos avisos. Se os tirar, eles não voltam.
     */
    private fun trio(now: List<String>): List<String> {
        if (panelTrio) return now
        // O arquivo não escreve a lista de fábrica. Quem só mudou tamanhos também arrumou: vale a ordem que ele via.
        val before = if (now == defaultPanel) oldPanel else now
        if (before == oldPanel && panelSizes.isEmpty()) return defaultPanel
        val new = listOf("bt", "tvpicture", "tvsound") - before.toSet()
        return if (before.lastOrNull() == "notices") before.dropLast(1) + new + "notices" else before + new
    }

    /** A comunidade de paisagens que saiu na 1.4: o nome dela incomodava. Quem a usava passa às Paisagens. */
    private fun retired(community: String) = community.substringBefore('@').equals("earthporn", ignoreCase = true)

    /** Uma imagem guardada continua guardada, e só o nome daquela comunidade sai dos créditos. */
    private fun unnamed(photo: String) = if (!photo.contains("earthporn", ignoreCase = true)) photo else photo.split('\u001f').mapIndexed { i, v -> if (i in 1..3) v.replace(Regex(",? *#?earthporn(@[\\w.-]+)?", RegexOption.IGNORE_CASE), "").trim(' ', ',') else v }.joinToString("\u001f")

    /** "Para agora" confundia. No lugar dela entra "Abertos recentemente", e quem já tinha mudado as fileiras mantém o que escolheu. */
    private fun renamed(): List<RowSpec> {
        val now = rows.indexOfFirst { it.kind == RowKind.NOW && it.title == "Para agora" }
        val recent = rows.indexOfFirst { it.kind == RowKind.RECENTS && it.title == "Usados há pouco" }
        if (now < 0 && recent < 0) return rows
        val l = rows.toMutableList()
        if (now >= 0) l[now] = l[now].copy(title = RowKind.NOW.label)
        if (recent >= 0) l[recent] = l[recent].copy(title = RowKind.RECENTS.label)
        if (now >= 0 && recent >= 0 && l[now].visible && !l[recent].visible) { val a = l[now].copy(visible = false); l[now] = l[recent].copy(visible = true); l[recent] = a }
        return l
    }

    /**
     * "Continuar assistindo" entra no lugar de "Abertos recentemente", se ela ainda está onde veio de fábrica, logo abaixo dos favoritos. Quem a mudou
     * de lugar ou a tirou fica com a tela como arrumou.
     */
    private fun watchFirst(now: List<RowSpec>): List<RowSpec> {
        val seen = now.filter { it.visible }; val at = seen.indexOfFirst { it.kind == RowKind.FAVORITES }
        val old = seen.getOrNull(at + 1)?.takeIf { at >= 0 && it.kind == RowKind.RECENTS } ?: return now
        val new = (now.firstOrNull { it.kind == RowKind.CONTINUE } ?: defaultRows.first { it.kind == RowKind.CONTINUE }).copy(visible = true)
        return now.mapNotNull { if (it.id == old.id) new else if (it.id == new.id) null else it } + old.copy(visible = false)
    }

    /** De quantos em quantos segundos a foto troca. Zero: não troca. */
    val photoTurn: Int get() = if (photoSeconds > 0) photoSeconds else photoEvery * 60
    fun turning(seconds: Int): Config = copy(photoEvery = maxOf(1, seconds / 60), photoSeconds = if (seconds < 60) seconds else 0)

    /** O atalho [id] passa a existir numa das fileiras, e só nela. */
    fun withShortcut(id: String, below: Boolean): Config = if (below) copy(shortcuts = shortcuts - id, shortcutsBelow = if (id in shortcutsBelow) shortcutsBelow else shortcutsBelow + id) else copy(shortcuts = if (id in shortcuts) shortcuts else shortcuts + id, shortcutsBelow = shortcutsBelow - id)
    fun withoutShortcut(id: String): Config = copy(shortcuts = shortcuts - id, shortcutsBelow = shortcutsBelow - id)

    companion object {
        /** Começo do nome de uma câmera entre os favoritos: o mesmo da ação que a abre em tela cheia. */
        const val CAM = "cam:"
        /** Começo do nome de uma ferramenta ou de um jogo, nos favoritos, nos atalhos, no painel e nos botões. */
        const val TOOL = "tool:"

        /** A intensidade e o desfoque com que o tema de vidro líquido vem de fábrica. */
        const val GLASS = 95
        const val GLASS_BLUR = 10
        /** O desfoque do vidro nos outros temas, para quem aumentar a intensidade neles. */
        const val PLAIN_BLUR = 60
        val defaultRows = listOf(
            RowSpec("favorites", RowKind.FAVORITES, k("Favoritos")),
            RowSpec("continue", RowKind.CONTINUE, k("Continuar assistindo")),
            RowSpec("shortcuts", RowKind.SHORTCUTS, k("Atalhos")),
            RowSpec("cameras", RowKind.CAMERAS, k("Câmeras")),
            RowSpec("inputs", RowKind.INPUTS, k("Entradas")),
            RowSpec("now", RowKind.NOW, k("Mais usados neste horário"), visible = false),
            RowSpec("recents", RowKind.RECENTS, k("Abertos recentemente"), visible = false),
        )
        // As listas de fábrica nunca vão para o arquivo (ver encodeDefaults, em Store): quem não mexeu nelas recebe o botão novo ao atualizar, e quem mexeu fica com a sua.
        /** Em cima, o que se procura no meio de um jogo ou de um filme; embaixo, rolando, o que se usa menos. */
        val defaultPanel = listOf("bt", "tvpicture", "tvsound", "volume", "warm", "dim", "playing", "sleep", "mute", "last", "pointer", "phone", "cameras", "tools", "games", "screensaver", "ambient", "off", "notices")
        /** O de fábrica até a 1.6. */
        internal val oldPanel = listOf("volume", "warm", "dim", "playing", "sleep", "mute", "pointer", "last", "screensaver", "ambient", "phone", "cameras", "tools", "games", "off", "notices")
        val defaultBar = listOf(Bar.PLAYING, "search", "ambient", "phone", "panel", "settings")
        // A busca não está aqui: ela já fica no alto da tela.
        val defaultShortcuts = listOf("tool:football", "tools", "games", "tool:guests", "tool:calendar", "phone", "desktop")
        val defaultBelow = listOf("screensaver", "ambient", "sleep", "warm", "speed", "clean", "tool:market")
    }
}
