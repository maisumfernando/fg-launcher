package com.fglauncher.app.ui.games

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.fglauncher.app.core.k
import com.fglauncher.app.core.t
import com.fglauncher.app.games.Blip
import com.fglauncher.app.games.GameBook
import com.fglauncher.app.games.Tile
import com.fglauncher.app.games.Twenty
import com.fglauncher.app.theme.Colors
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Oklch
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.LocalModals
import com.fglauncher.app.ui.kit.Mola
import com.fglauncher.app.ui.kit.Pulse
import com.fglauncher.app.ui.kit.Txt
import com.fglauncher.app.ui.tools.ToolFrame
import kotlinx.coroutines.delay
import kotlin.math.max

private const val SAVED = "2048-partida"

/** O que o jogo comenta quando se chega a cada número. */
private val CHEERS = mapOf(
    128 to k("Esquentou."), 256 to k("Isso já dá para contar para alguém."), 512 to k("Chama a família para ver."),
    1_024 to k("Falta uma dobrada. Respira."), 2_048 to k("Conseguiu! O café de hoje é por conta da casa."), 4_096 to k("Você não tinha nada para fazer hoje?"), 8_192 to k("A TV está começando a ter medo de você."),
)
private val SORRY = listOf(k("Não coube nem mais um 2."), k("Foi por pouco. Ou por muito, mas quem está contando?"), k("O tabuleiro lotou feito ônibus às seis da tarde."), k("Acontece com quem é bom também."))

@Composable
internal fun TwentyGame() {
    val speaker = rememberSpeaker()
    val modals = LocalModals.current
    var game by remember { mutableStateOf(Twenty.load(GameBook.text(SAVED)) ?: Twenty.start()) }
    val past = remember { ArrayDeque<Twenty>() }
    var said by remember { mutableStateOf("") }
    var party by remember { mutableIntStateOf(0) }
    val c = Fg.c

    fun keep(g: Twenty) { game = g; GameBook.put(SAVED, g.save()) }
    fun fresh() { past.clear(); said = ""; keep(Twenty.start()) }
    fun undo() { val b = past.removeLastOrNull(); if (b == null) speaker.play(Blip.NOPE) else { said = ""; keep(b.again(after = game)); speaker.play(Blip.SLIDE) } }
    fun go(way: Twenty.Way) {
        val old = game; val n = old.move(way) ?: return
        past.addLast(old); if (past.size > 40) past.removeFirst()
        keep(n); GameBook.best(GameBook.TWENTY, n.score)
        val joined = n.tiles.filter { it.merged }.maxOfOrNull { it.value }
        // Quanto maior a soma, mais aguda a nota: uma boa sequência vira melodia.
        if (joined == null) speaker.play(Blip.SLIDE) else speaker.play(Blip.JOIN, SCALE[(Integer.numberOfTrailingZeros(joined) - 2).coerceIn(SCALE.indices)] - 7)
        if (n.top > max(64, old.top)) { CHEERS[n.top]?.let { said = it }; if (n.top >= 2_048) { party++; speaker.play(Blip.WIN) } } else if (n.tiles.size < 9) said = said.takeIf { n.top >= 2_048 }.orEmpty()
    }
    LaunchedEffect(Unit) { if ((game.score > 0 || game.tiles.size > 2) && !game.stuck) modals.resume("2048", game.score, ::fresh) }
    fun menu() = modals.menu("2048", null, Triple(t("Continuar"), Ic.play) {}, Triple(t("Desfazer o último lance"), Ic.undo, ::undo), Triple(t("Começar outra partida"), Ic.refresh, ::fresh))

    LaunchedEffect(game) { if (game.stuck) { delay(900); speaker.play(Blip.THUD); modals.menu(t("Acabou o espaço"), t(SORRY[game.score / 4 % SORRY.size]) + " " + t("{0} pontos.", game.score), Triple(t("Começar outra partida"), Ic.refresh, ::fresh), Triple(t("Desfazer o último lance"), Ic.undo, ::undo)) } }

    ToolFrame("2048") {
        Table(t("Tabuleiro do 2048"), Modifier.fillMaxSize(), onPress = { p -> when (p) { Press.LEFT -> go(Twenty.Way.LEFT); Press.RIGHT -> go(Twenty.Way.RIGHT); Press.UP -> go(Twenty.Way.UP); Press.DOWN -> go(Twenty.Way.DOWN); Press.OK -> menu(); Press.HOLD -> undo() } }) {
            Row(Modifier.fillMaxSize().padding(start = 40.dp), Arrangement.spacedBy(56.dp), Alignment.CenterVertically) {
                Ltr {
                    Box(Modifier.size(BOARD).background(c.surface, RoundedCornerShape(26.dp)).padding(GAP)) {
                        for (i in 0..15) Box(Modifier.graphicsLayer { translationX = i % 4 * STEP.toPx(); translationY = i / 4 * STEP.toPx() }.size(SIDE).background(c.line.copy(alpha = if (c.dark) 0.42f else 0.6f), RoundedCornerShape(16.dp)))
                        // As engolidas ficam por baixo e deslizam até quem as recebeu.
                        (game.gone + game.tiles).forEach { x -> key(x.id) { Block(x) } }
                    }
                }
                Column(Modifier.weight(1f).fillMaxHeight().padding(vertical = 6.dp), Arrangement.spacedBy(14.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { Score(t("Pontos"), "${game.score}", Modifier.weight(1f), strong = true); Score(t("Recorde"), "${GameBook.number(GameBook.TWENTY)}", Modifier.weight(1f)) }
                    Txt(if (said.isEmpty()) t("Junte os números iguais até chegar a 2048.") else t(said), Type.title, if (said.isEmpty()) c.muted else c.text, Modifier.padding(top = 10.dp), lines = 3)
                    Spacer(Modifier.weight(1f))
                    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) { Hint(Ic.move, t("As setas empurram todas as peças")); Hint(Ic.hourglass, t("Segurar OK desfaz")); Hint(Ic.cursorClick, t("OK abre o menu")) }
                }
            }
        }
    }
    Confetti(party)
}

private val SCALE = listOf(0, 2, 4, 7, 9, 12, 14, 16, 19, 19, 19)
private val SIDE = 91.dp
private val GAP = 11.dp
private val STEP = SIDE + 10.dp
private val BOARD = SIDE * 4 + 10.dp * 3 + GAP * 2

/** Uma peça. Desliza para a casa dela; a que nasce ou se junta espera as outras chegarem e então salta. */
@Composable
private fun Block(t: Tile) {
    val x = remember { Mola((t.from % 4).toFloat(), 1_700f) }; val y = remember { Mola((t.from / 4).toFloat(), 1_700f) }
    val fresh = t.born || t.merged
    val pop = remember { Mola(if (fresh && Pulse.pace > 0f) 0f else 1f, if (t.merged) 1_100f else 700f, if (t.merged) 0.5f else 0.75f) }
    SideEffect { x.to((t.cell % 4).toFloat()); y.to((t.cell / 4).toFloat()) }
    LaunchedEffect(Unit) { if (fresh) { delay(if (t.merged) 62 else 84); pop.to(1f) } }
    val c = Fg.c
    val (back, ink) = remember(t.value, c) { paint(t.value, c) }
    Box(Modifier.graphicsLayer { translationX = x.value * STEP.toPx(); translationY = y.value * STEP.toPx(); val s = if (t.merged) 0.62f + 0.38f * pop.value else pop.value; scaleX = s; scaleY = s; alpha = if (pop.value < 0.02f) 0f else 1f }
        .size(SIDE).background(Brush.verticalGradient(listOf(mix(back, Color.White, 0.10f), back, mix(back, Color.Black, 0.07f))), RoundedCornerShape(16.dp)), Alignment.Center) {
        val size = when { t.value < 100 -> 42f; t.value < 1_000 -> 35f; t.value < 10_000 -> 28f; else -> 22f }
        Txt("${t.value}", Type.hero.copy(fontSize = Type.hero.fontSize * (size / 38f), lineHeight = Type.hero.lineHeight * (size / 38f)), ink, lines = 1)
    }
}

/** As cores partem das do tema e giram a cada dobra: os números altos se reconhecem de longe. */
private fun paint(v: Int, c: Colors): Pair<Color, Color> {
    val n = Integer.numberOfTrailingZeros(v)
    if (n == 1) return (if (c.dark) mix(c.raised, c.text, 0.10f) else mix(c.raised, c.text, 0.06f)) to c.text
    if (n == 2) return mix(c.raised, c.accent, if (c.dark) 0.34f else 0.30f) to c.text
    val (_, _, h) = Oklch.of(android.graphics.Color.rgb((c.accent.red * 255).toInt(), (c.accent.green * 255).toInt(), (c.accent.blue * 255).toInt()))
    val back = Color(Oklch.argb(0.76 - 0.012 * (n - 3), 0.125 + 0.006 * (n - 3), (h + (n - 3) * 34 + 360) % 360))
    return back to Color(0xFF1C130C)
}
