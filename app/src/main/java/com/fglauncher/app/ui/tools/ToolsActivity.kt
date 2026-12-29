package com.fglauncher.app.ui.tools

import android.content.Context
import android.content.Intent
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import com.fglauncher.app.Hub
import com.fglauncher.app.core.CardShape
import com.fglauncher.app.core.Config
import com.fglauncher.app.data.WeatherRepo
import com.fglauncher.app.tools.Countdown
import com.fglauncher.app.tools.Drawer
import com.fglauncher.app.tools.Sounds
import com.fglauncher.app.ui.CardFrame
import com.fglauncher.app.ui.CardLabel
import com.fglauncher.app.ui.cardHeight
import com.fglauncher.app.ui.cardWidth
import com.fglauncher.app.ui.games.CakeGame
import com.fglauncher.app.ui.games.CrossGame
import com.fglauncher.app.ui.games.FairGame
import com.fglauncher.app.ui.games.GameCard
import com.fglauncher.app.ui.games.GameCover
import com.fglauncher.app.ui.games.TrainGame
import com.fglauncher.app.ui.kit.Line
import com.fglauncher.app.ui.kit.Pivot
import com.fglauncher.app.ui.kit.Sheet
import com.fglauncher.app.ui.kit.edge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.fglauncher.app.core.k
import com.fglauncher.app.core.t
import com.fglauncher.app.games.GameBook
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.ScreenActivity
import com.fglauncher.app.ui.games.FlightGame
import com.fglauncher.app.ui.games.FloorGame
import com.fglauncher.app.ui.games.GAMES
import com.fglauncher.app.ui.games.RecordsCard
import com.fglauncher.app.ui.games.TwentyGame
import com.fglauncher.app.ui.kit.Chip
import com.fglauncher.app.ui.kit.Glyph
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Icon
import com.fglauncher.app.ui.kit.LocalModals
import com.fglauncher.app.ui.kit.OnBack
import com.fglauncher.app.ui.kit.Txt
import com.fglauncher.app.ui.kit.body
import com.fglauncher.app.ui.kit.keepFocus
import com.fglauncher.app.ui.kit.lane
import com.fglauncher.app.ui.kit.rememberTouch
import com.fglauncher.app.ui.kit.tv
import com.fglauncher.app.ui.rememberClock
import kotlinx.coroutines.delay

/** Uma ferramenta pequena, feita para o controle remoto. [tone] é a cor da capa dela na tela inicial. */
internal class Tool(val id: String, val title: String, val note: String, val glyph: Glyph, val tone: Long)

internal val TOOLS = listOf(
    Tool("weather", k("Previsão do tempo"), k("As próximas horas e a semana"), Ic.cloudSun, 0xFF3E86C6),
    Tool("football", k("Futebol"), k("Tabelas, jogos e o seu time"), Ic.soccer, 0xFF2E8B57),
    Tool("market", k("Cotações"), k("Cripto, dólar, ouro, juros e Tesouro, com gráficos"), Ic.chart, 0xFF1F7A5A),
    Tool("notes", k("Recados"), k("Papeizinhos para a casa toda ver"), Ic.note, 0xFFC99A2E),
    Tool("calc", k("Calculadora"), k("Com histórico e porcentagem"), Ic.calculator, 0xFF8A5A3C),
    Tool("timer", k("Timer e cronômetro"), k("Avisa por cima de qualquer aplicativo"), Ic.timer, 0xFFB5543C),
    Tool("rounds", k("Treino e foco"), k("Esforço e pausa, com aviso sonoro"), Ic.barbell, 0xFFBF4A5E),
    Tool("days", k("Contagem de dias"), k("Quanto falta para o que você espera"), Ic.calendarCheck, 0xFF8656B8),
    Tool("slides", k("Apresentações"), k("PowerPoint, PDF e páginas em HTML na TV"), Ic.slides, 0xFFB4532A),
    Tool("guests", k("Wi-Fi para visitas"), k("Um código na tela, e o celular entra"), Ic.qr, 0xFF2F8F7F),
    Tool("world", k("Relógio mundial"), k("Que horas são do outro lado"), Ic.globe, 0xFF3F6FB5),
    Tool("convert", k("Conversor"), k("Moedas, medidas e temperatura"), Ic.ruler, 0xFF5F7F3A),
    Tool("calendar", k("Calendário"), k("O mês inteiro numa tela"), Ic.calendar, 0xFFB0603A),
    Tool("score", k("Placar"), k("Para jogos em casa"), Ic.trophy, 0xFF5B6BB0),
    Tool("draw", k("Sorteio"), k("Número, nome, moeda ou dado"), Ic.dice, 0xFF9A4F86),
    Tool("sounds", k("Sons para dormir"), k("Chuva, mar, vento e ventilador"), Ic.waves, 0xFF33688F),
    Tool("breath", k("Respirar"), k("Um círculo que dita o ritmo"), Ic.wind, 0xFF4B8C8A),
    Tool("lamp", k("Luminária"), k("A TV vira uma luz suave"), Ic.lamp, 0xFFC27A2C),
    Tool("screen", k("Teste de tela"), k("Pontos mortos, manchas e nitidez"), Ic.monitor, 0xFF5A6270),
)

/** Tudo o que se abre por aqui, ferramentas e jogos: é o que pode ir para a tela inicial, os atalhos, o painel e os botões. */
internal val THINGS: List<Tool> by lazy { TOOLS + GAMES.map { Tool(it.id, it.title, it.note, it.glyph, it.tone) } }
internal fun thing(id: String): Tool? = THINGS.firstOrNull { it.id == id } ?: if (id.startsWith(MARKET)) marketThing(id) else null

/** As ferramentas do launcher. Todas funcionam sem conta; só as cotações, a previsão do tempo e o futebol usam a internet. */
class ToolsActivity : ScreenActivity() {
    private var tool by mutableStateOf("")
    private var direct = false
    /** Qual das duas prateleiras está à mostra, e o último item aberto, para a volta cair nele. */
    private var games by mutableStateOf(false)
    private var last by mutableStateOf("")
    override val staged = true

    private fun read(i: Intent) { val id = i.getStringExtra("tool").orEmpty(); games = id == GAMES_ID || GAMES.any { it.id == id }; tool = if (id == GAMES_ID) "" else id; last = tool; direct = tool.isNotEmpty() }
    override fun onCreate(state: android.os.Bundle?) { read(intent); super.onCreate(state) }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); read(intent) }
    override fun onResume() { super.onResume(); hub.glance() }

    @Composable
    override fun Content() {
        val modals = LocalModals.current
        val opened = remember { booleanArrayOf(false) }
        LaunchedEffect(tool) { if (opened[0]) modals.closeAll(); opened[0] = true }
        LaunchedEffect(tool) { if (tool in AWAKE || GAMES.any { it.id == tool }) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
        // Quem veio por um atalho volta para onde estava; quem veio pela grade volta para ela.
        OnBack(tool.isNotEmpty() && !direct && modals.stack.isEmpty()) { tool = "" }
        if (thing(tool) != null) ToolScreen(hub, tool) { if (direct) finish() else tool = "" }
        else Shelf(hub, games, { games = it }, last) { last = it; tool = it }
    }

    companion object {
        const val GAMES_ID = "games"
        /** Com estas na tela, a TV não apaga por falta de uso: ninguém mexe no controle, mas há quem olhe. */
        private val AWAKE = setOf("timer", "score", "lamp", "rounds", "breath", "guests", "world", "screen", "weather")
        fun open(context: Context, tool: String = "") = context.startActivity(Intent(context, ToolsActivity::class.java).putExtra("tool", tool).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/** A tela de uma ferramenta ou de um jogo, aqui ou numa janela do modo desktop. [close] é para as que ocupam a tela sem moldura. */
@Composable
internal fun ToolScreen(hub: Hub, id: String, close: () -> Unit) = if (id.startsWith(MARKET)) MarketTool(hub, id.removePrefix(MARKET)) else when (id) {
    "calc" -> Calculator()
    "timer" -> TimerTool(hub)
    "convert" -> Converter(hub)
    "calendar" -> CalendarTool()
    "score" -> Scoreboard(hub)
    "draw" -> DrawTool(hub)
    "sounds" -> SoundsTool(hub)
    "lamp" -> Lamp()
    "weather" -> WeatherTool(hub)
    "football" -> FootballTool(hub)
    "market" -> MarketTool(hub)
    "notes" -> NotesTool(hub)
    "world" -> WorldTool()
    "days" -> DaysTool()
    "rounds" -> RoundsTool()
    "slides" -> SlidesTool(hub)
    "guests" -> GuestsTool(hub)
    "breath" -> BreathTool()
    "screen" -> com.fglauncher.app.ui.settings.ScreenTest(close)
    GameBook.TWENTY -> TwentyGame()
    GameBook.FLIGHT -> FlightGame()
    GameBook.FLOOR -> FloorGame()
    GameBook.CAKE -> CakeGame()
    GameBook.CROSS -> CrossGame()
    GameBook.FAIR -> FairGame()
    GameBook.TRAIN -> TrainGame()
    else -> Unit
}

@Composable
private fun Shelf(hub: Hub, games: Boolean, onGames: (Boolean) -> Unit, last: String, onOpen: (String) -> Unit) {
    val modals = LocalModals.current
    ToolFrame(if (games) t("Jogos") else t("Ferramentas")) {
        Row(Modifier.lane(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Chip(t("Ferramentas"), !games, Ic.wrench) { onGames(false) }; Chip(t("Jogos"), games, Ic.game) { onGames(true) }
            Txt(t("Segure OK para pôr na tela inicial"), Type.small, Fg.c.muted, Modifier.weight(1f).padding(start = 8.dp, end = 4.dp), lines = 1, align = TextAlign.End)
        }
        val start = rememberStart(games)
        val here = (if (games) GAMES.map { it.id } else TOOLS.map { it.id }).let { l -> l.indexOf(last).coerceAtLeast(0) }
        // Só aparece para quem tem o que zerar, e não some da mão de quem acabou de zerar.
        val app = LocalContext.current; val marks = remember(games) { GameBook.open(app); GAMES.any { GameBook.number(it.id) > 0 } }
        val hold: (String) -> Unit = { id -> modals.open { close -> ToolMenu(hub, id, close, null) } }
        Pivot(0.30f) {
            key(games) { LazyVerticalGrid(GridCells.Fixed(4), Modifier.fillMaxSize().keepFocus(), rememberLazyGridState((here / 4 * 4 - 4).coerceAtLeast(0)), PaddingValues(4.dp, 4.dp, 4.dp, 40.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                if (games) { itemsIndexed(GAMES, key = { _, g -> g.id }) { i, g -> GameCard(g, if (i == here) start else null, { hold(g.id) }) { onOpen(g.id) } }; if (marks) item(key = "recordes") { RecordsCard() } }
                else itemsIndexed(TOOLS, key = { _, x -> x.id }) { i, x -> ToolCard(hub, x, if (i == here) start else null, { hold(x.id) }) { onOpen(x.id) } }
            } }
        }
    }
}

@Composable
private fun ToolCard(hub: Hub, x: Tool, requester: FocusRequester?, onLong: () -> Unit, onClick: () -> Unit) {
    val touch = rememberTouch()
    val c = Fg.c
    val live = toolNote(hub, x.id)
    Column(Modifier.fillMaxWidth().height(142.dp).edge(24.dp, touch.heat).body(touch, 24.dp, c.surface, sink = 0.03f).tv(touch, 24.dp, fill = true, requester = requester, onLong = onLong, onClick = onClick).padding(horizontal = 18.dp, vertical = 16.dp), Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Icon(x.glyph, 34.dp, c.accent, heat = touch.heat, hot = c.onAccent)
            // O que já está na tela inicial leva a estrela.
            if (Config.TOOL + x.id in Fg.conf.favorites) Icon(Ic.star, 15.dp, c.muted, true, heat = touch.heat, hot = c.onAccentSoft)
        }
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Txt(t(x.title), Type.heading, lines = 1, slide = touch.rested, heat = touch.heat, hot = c.onAccent)
            Txt(live ?: t(x.note), Type.small, if (live != null) c.accent else c.muted, lines = 2, heat = touch.heat, hot = c.onAccentSoft)
        }
    }
}

/** O que uma ferramenta tem a dizer sem ser aberta: quanto falta, quantos graus, quantos recados. Nulo quando não há nada. */
@Composable
internal fun toolNote(hub: Hub, id: String): String? {
    rememberDrawer()
    if (id == "market" || id.startsWith(MARKET)) return marketNote(hub, id)
    return when (id) {
        "weather" -> { val w by hub.weather.now.collectAsState(); w?.let { "${it.temp}°, " + t(WeatherRepo.words(it.code)).replaceFirstChar { c -> c.lowercase() } } }
        "football" -> hub.football.heart?.let { footballNote(hub, it) }
        "timer" -> { val s by Countdown.state.collectAsState(); var left by remember { mutableStateOf(0L) }; LaunchedEffect(s) { do { left = s.now() / 1000; delay(500) } while (s.running) }; if (s.running) t("Faltam {0}", "%d:%02d".format(left / 60, left % 60)) else null }
        "sounds" -> { val now by Sounds.playing.collectAsState(); now?.let { t(it.label) } }
        "notes" -> Drawer.notes.count { !it.done }.let { if (it == 0) null else if (it == 1) t("1 recado") else t("{0} recados", it) }
        "days" -> { val today = java.time.LocalDate.now(); Drawer.next(today)?.let { d -> val n = d.left(today); if (n == 0L) t("{0}: é hoje!", d.name) else if (n == 1L) t("{0}: falta 1 dia", d.name) else t("{0}: faltam {1} dias", d.name, n) } }
        else -> null
    }
}

/** O menu de segurar OK numa ferramenta ou num jogo: onde mais ele aparece. */
@Composable
internal fun ToolMenu(hub: Hub, id: String, close: () -> Unit, onMove: (() -> Unit)?) {
    val x = thing(id) ?: return
    val conf = Fg.conf; val key = Config.TOOL + id
    Sheet(t(x.title), t(x.note), width = 430.dp, glyph = x.glyph) {
        if (onMove != null) Line(t("Mover"), glyph = Ic.move) { close(); onMove() }
        Line(t("Na tela inicial"), t("Junto dos aplicativos favoritos"), Ic.star, on = key in conf.favorites) { val on = key !in hub.store.now.favorites; hub.store.edit { it.copy(favorites = if (on) it.favorites + key else it.favorites - key) }; if (on) hub.toast(t("{0} está na tela inicial", t(x.title))); if (onMove != null) close() }
        Line(t("Nos atalhos"), t("Na fileira de atalhos da tela inicial"), Ic.lightning, on = key in conf.shortcuts || key in conf.shortcutsBelow) { hub.store.edit { if (key in it.shortcuts || key in it.shortcutsBelow) it.withoutShortcut(key) else it.withShortcut(key, below = false) } }
        Line(t("No painel rápido"), t("Abre por cima de qualquer aplicativo"), Ic.sliders, on = key in conf.panel) { hub.store.edit { it.copy(panel = if (key in it.panel) it.panel - key else if (it.panel.lastOrNull() == "notices") it.panel.dropLast(1) + key + "notices" else it.panel + key) } }
        if (onMove != null) Line(t("Abrir"), glyph = Ic.play) { close(); ToolsActivity.open(hub.app, id) }
    }
}

/** Ajustes, Tela inicial: quais ferramentas e jogos ficam entre os aplicativos. */
@Composable
internal fun HomeTools(hub: Hub, close: () -> Unit) {
    val conf = Fg.conf
    com.fglauncher.app.ui.settings.Tall(t("Ferramentas na tela inicial"), t("OK põe junto dos aplicativos favoritos ou tira de lá. Na tela inicial, segure OK para mudar o lugar."), foot = { com.fglauncher.app.ui.kit.Button(t("Pronto"), primary = true) { close() } }) {
        items(THINGS.size, key = { THINGS[it].id }) { i -> val x = THINGS[i]; val key = Config.TOOL + x.id; val on = key in conf.favorites; Line(t(x.title), t(x.note), x.glyph, on = on) { hub.store.edit { it.copy(favorites = if (on) it.favorites - key else it.favorites + key) } } }
    }
}

/** Uma ferramenta ou um jogo entre os aplicativos da tela inicial: uma capa com o símbolo, ou com um desenho do jogo. */
@Composable
internal fun ToolTile(hub: Hub, id: String, modifier: Modifier = Modifier, requester: FocusRequester? = null, moving: Boolean = false, onFocus: ((Color) -> Unit)? = null, onLong: (() -> Unit)? = null, onClick: () -> Unit) {
    val x = thing(id) ?: return
    val touch = rememberTouch(); val conf = Fg.conf
    val tone = Color(x.tone); val name = t(x.title)
    val width = cardWidth(); val height = cardHeight(); val round = conf.cardShape == CardShape.CIRCLE
    val live = toolNote(hub, id)
    if (id == "market" || id.startsWith(MARKET)) LiveQuote(hub, id)
    Column(modifier.width(width), Arrangement.spacedBy(9.dp), Alignment.CenterHorizontally) {
        CardFrame(touch, Modifier.semantics { contentDescription = listOfNotNull(name, live).joinToString(", ") }.size(width, height), if (round) height / 2 else conf.corner.dp, requester, moving, onLong, { onFocus?.invoke(tone) }, onClick) {
            if (GAMES.any { it.id == id }) GameCover(id)
            else if (id.startsWith(MARKET) && id != MARKET + WALL) MarketCover(hub, id.removePrefix(MARKET), height, round, touch.rested)
            else Column(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(lerp(tone, Color.White, 0.10f), lerp(tone, Color.Black, 0.34f)))).padding(6.dp), Arrangement.spacedBy(4.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
                Icon(x.glyph, height * (if (live != null && !round) 0.40f else 0.50f), Color.White, true)
                if (live != null && !round) Txt(live, Type.small.copy(fontSize = Type.small.fontSize * 0.90f), Color.White.copy(alpha = 0.92f), lines = 1, slide = touch.rested)
                else if (!conf.showLabels) Txt(name, Type.small.copy(fontSize = Type.small.fontSize * 0.90f), Color.White.copy(alpha = 0.92f), lines = 1, slide = touch.rested)
            }
        }
        if (conf.showLabels) CardLabel(name, touch)
    }
}

/** A ferramenta está dentro de uma janela, que já tem o nome no alto. */
val LocalEmbedded = staticCompositionLocalOf { false }
/** Quanto a janela do modo desktop encolheu a ferramenta: 1 é o tamanho natural. */
val LocalShrink = staticCompositionLocalOf { 1f }

/** O alto de cada ferramenta: o nome e a hora. */
@Composable
internal fun ToolFrame(title: String, content: @Composable () -> Unit) = Column(Modifier.fillMaxSize().then(if (LocalEmbedded.current) Modifier.padding(16.dp) else Modifier.padding(start = 44.dp, end = 44.dp, top = 28.dp, bottom = 26.dp)), Arrangement.spacedBy(16.dp)) {
    // A letra é mais alta do que a faixa: sem isto, o "g" de Jogos perderia a perna.
    if (!LocalEmbedded.current) Row(Modifier.fillMaxWidth().height(44.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) { Txt(title, Type.hero, modifier = Modifier.wrapContentHeight(unbounded = true), lines = 1); Txt(rememberClock().first, Type.title, Fg.c.muted) }
    content()
}

/** Enquanto isto estiver na tela, a TV não apaga por falta de uso. */
@Composable
internal fun KeepOn() { val view = androidx.compose.ui.platform.LocalView.current; androidx.compose.runtime.DisposableEffect(view) { val before = view.keepScreenOn; view.keepScreenOn = true; onDispose { view.keepScreenOn = before } } }

/** A hora, sozinha, para as telas sem moldura. */
@Composable
internal fun WallClock() = Txt(rememberClock().first, Type.title, lines = 1)

/** Um ponto de partida para o foco, pedido até valer. */
@Composable
internal fun rememberStart(vararg keys: Any?): FocusRequester {
    val f = remember { FocusRequester() }
    LaunchedEffect(*keys) { repeat(14) { delay(30); if (runCatching { f.requestFocus() }.isSuccess && it > 2) return@LaunchedEffect } }
    return f
}

/** Uma tecla grande. */
@Composable
internal fun PadKey(label: String, modifier: Modifier = Modifier, width: Dp = 76.dp, height: Dp = 60.dp, glyph: Glyph? = null, tone: Color = Fg.c.text, strong: Boolean = false, requester: FocusRequester? = null, onLong: (() -> Unit)? = null, onClick: () -> Unit) {
    val touch = rememberTouch()
    val c = Fg.c
    Box(modifier.size(width, height).body(touch, 18.dp, if (strong) c.raised else c.surface).tv(touch, 18.dp, fill = true, requester = requester, onLong = onLong, onClick = onClick), Alignment.Center) {
        if (glyph != null) Icon(glyph, 24.dp, tone, heat = touch.heat, hot = c.onAccent) else Txt(label, Type.title, tone, lines = 1, heat = touch.heat, hot = c.onAccent)
    }
}
