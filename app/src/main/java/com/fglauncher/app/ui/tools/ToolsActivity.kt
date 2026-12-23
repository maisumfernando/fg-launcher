package com.fglauncher.app.ui.tools

import android.content.Context
import android.content.Intent
import android.view.WindowManager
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.fglauncher.app.ui.games.GameShelf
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

/** Uma ferramenta pequena, feita para o controle remoto. */
private class Tool(val id: String, val title: String, val note: String, val glyph: Glyph)

private val TOOLS = listOf(
    Tool("calc", k("Calculadora"), k("Com histórico e porcentagem"), Ic.calculator),
    Tool("timer", k("Timer e cronômetro"), k("Avisa por cima de qualquer aplicativo"), Ic.timer),
    Tool("convert", k("Conversor"), k("Moedas, medidas e temperatura"), Ic.ruler),
    Tool("calendar", k("Calendário"), k("O mês inteiro numa tela"), Ic.calendar),
    Tool("score", k("Placar"), k("Para jogos em casa"), Ic.trophy),
    Tool("draw", k("Sorteio"), k("Número, nome, moeda ou dado"), Ic.dice),
    Tool("sounds", k("Sons para dormir"), k("Chuva, mar, vento e ventilador"), Ic.waves),
    Tool("lamp", k("Luminária"), k("A TV vira uma luz suave"), Ic.lamp),
)

/** As ferramentas do launcher. Todas funcionam sem conta; só a cotação das moedas usa a internet. */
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

    @Composable
    override fun Content() {
        val modals = LocalModals.current
        val opened = remember { booleanArrayOf(false) }
        LaunchedEffect(tool) { if (opened[0]) modals.closeAll(); opened[0] = true }
        LaunchedEffect(tool) { if (tool in setOf("timer", "score", "lamp") || GAMES.any { it.id == tool }) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
        // Quem veio por um atalho volta para onde estava; quem veio pela grade volta para ela.
        OnBack(tool.isNotEmpty() && !direct && modals.stack.isEmpty()) { tool = "" }
        when (tool) {
            "calc" -> Calculator()
            "timer" -> TimerTool(hub)
            "convert" -> Converter(hub)
            "calendar" -> CalendarTool()
            "score" -> Scoreboard(hub)
            "draw" -> DrawTool(hub)
            "sounds" -> SoundsTool(hub)
            "lamp" -> Lamp()
            GameBook.TWENTY -> TwentyGame()
            GameBook.FLIGHT -> FlightGame()
            GameBook.FLOOR -> FloorGame()
            else -> Shelf(games, { games = it }, last) { last = it; tool = it }
        }
    }

    companion object {
        const val GAMES_ID = "games"
        fun open(context: Context, tool: String = "") = context.startActivity(Intent(context, ToolsActivity::class.java).putExtra("tool", tool).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

@Composable
private fun Shelf(games: Boolean, onGames: (Boolean) -> Unit, last: String, onOpen: (String) -> Unit) {
    ToolFrame(if (games) t("Jogos") else t("Ferramentas")) {
        Row(Modifier.lane(), Arrangement.spacedBy(8.dp)) { Chip(t("Ferramentas"), !games, Ic.wrench) { onGames(false) }; Chip(t("Jogos"), games, Ic.game) { onGames(true) } }
        if (games) GameShelf(last, onOpen) else {
            val first = rememberStart()
            Column(Modifier.fillMaxWidth().keepFocus(), Arrangement.spacedBy(16.dp)) {
                TOOLS.chunked(4).forEachIndexed { r, line -> Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) { line.forEachIndexed { i, x -> ToolCard(x, if (x.id == last || r == 0 && i == 0 && TOOLS.none { it.id == last }) first else null) { onOpen(x.id) } } } }
            }
        }
    }
}

@Composable
private fun ToolCard(x: Tool, requester: FocusRequester?, onClick: () -> Unit) {
    val touch = rememberTouch()
    val c = Fg.c
    Column(Modifier.size(206.dp, 162.dp).body(touch, 24.dp, c.surface, sink = 0.03f).tv(touch, 24.dp, fill = true, requester = requester, onClick = onClick).padding(20.dp), Arrangement.SpaceBetween) {
        Icon(x.glyph, 38.dp, c.accent, heat = touch.heat, hot = c.onAccent)
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Txt(t(x.title), Type.heading, lines = 1, slide = touch.rested, heat = touch.heat, hot = c.onAccent)
            Txt(t(x.note), Type.small, c.muted, lines = 2, heat = touch.heat, hot = c.onAccentSoft)
        }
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
