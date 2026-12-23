package com.fglauncher.app.ui.games

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.dp
import com.fglauncher.app.core.k
import com.fglauncher.app.core.t
import com.fglauncher.app.games.Blip
import com.fglauncher.app.games.Fair
import com.fglauncher.app.games.GameBook
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.kit.Glass
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Txt
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

private const val SAVED = "feira-partida"

internal val FRUITS = listOf(k("Jabuticaba"), k("Acerola"), k("Pitanga"), k("Pequi"), k("Limão"), k("Goiaba"), k("Laranja"), k("Maracujá"), k("Manga"), k("Coco"), k("Melancia"))
private val FRUIT_TONES = listOf(0xFF7A4B86, 0xFFE3262E, 0xFFF0501E, 0xFFFBB417, 0xFF9CC941, 0xFFF0708A, 0xFFFB8B14, 0xFFF3BB1E, 0xFFF4872A, 0xFFB07A4A, 0xFFF23F46)
private val FULL = listOf(
    k("O caixote transbordou. A feira agradece."), k("Hoje tem salada de frutas para o bairro inteiro."), k("A capivara avisou com os olhos."), k("Culpa da jabuticaba. É sempre a jabuticaba."),
    k("Faltou um cantinho. Ou dois."), k("Vende tudo a preço de fim de feira."), k("Foi por um limão."), k("Isso já era mudança, não feira."), k("A xepa começou mais cedo."),
)

@Composable
internal fun FairGame() {
    val speaker = rememberSpeaker()
    var game by remember { mutableStateOf(Fair.load(GameBook.text(SAVED)) ?: Fair()) }
    val puffs = remember { ArrayList<Puff>() }
    val lines = remember { Lines(FULL) }
    var phase by remember { mutableStateOf(game.phase) }
    var score by remember { mutableIntStateOf(game.score) }
    var next by remember { mutableIntStateOf(game.next) }
    var top by remember { mutableIntStateOf(game.top) }
    var said by remember { mutableStateOf("") }
    var record by remember { mutableStateOf(false) }
    var party by remember { mutableIntStateOf(0) }
    var over by remember { mutableFloatStateOf(0f) }
    val glad = remember { floatArrayOf(0f) }

    fun keep() = GameBook.put(SAVED, game.save())
    fun again() { game = Fair(); puffs.clear(); phase = Fair.Phase.READY; score = 0; top = 0; record = false; over = 0f; keep() }
    val kept = remember { game.score.takeIf { game.phase == Fair.Phase.PLAYING } }
    fun react(b: Fair.Beat) {
        val luck = Random.Default
        when (b.kind) {
            Fair.Kind.DROP -> speaker.play(Blip.SLIDE, volume = 0.5f)
            Fair.Kind.SWAP -> speaker.play(Blip.TURN)
            Fair.Kind.BUMP -> speaker.play(Blip.TAP, 4 - b.size, 0.30f)
            // Cada fruta tem a sua nota, e uma sequência sobe a escala.
            Fair.Kind.JOIN -> {
                speaker.play(if (b.size >= 8) Blip.COFFEE else Blip.JOIN, min(12, b.size + (b.chain - 1) * 2) - 4, 0.75f)
                val tone = Color(FRUIT_TONES[(b.size - 1).coerceIn(FRUIT_TONES.indices)]); val r = Fair.SIZES[min(b.size, Fair.SIZES.size - 1)]
                repeat(8 + b.size) { val a = luck.nextFloat() * 6.28f; val v = 60f + luck.nextFloat() * (120f + b.size * 14f); puffs += Puff(b.x + kotlin.math.cos(a) * r * 0.6f, b.y + kotlin.math.sin(a) * r * 0.6f, kotlin.math.cos(a) * v, kotlin.math.sin(a) * v - 70f, mix(tone, Color.White, luck.nextFloat() * 0.4f), 0.5f + luck.nextFloat() * 0.3f, 3f + luck.nextFloat() * 3.4f) }
                if (b.chain >= 2 || b.size >= 7) glad[0] = 1f
                if (b.size >= Fair.SIZES.size - 1) { party++; speaker.play(Blip.WIN, volume = 0.7f) }
            }
            Fair.Kind.FULL -> { speaker.play(Blip.THUD); record = GameBook.best(GameBook.FAIR, game.score) && game.score > 0; said = lines.next(); over = 0f; if (record) speaker.play(Blip.WIN, volume = 0.6f) }
        }
    }
    // Quem sai no meio encontra o caixote como deixou.
    DisposableEffect(Unit) { onDispose { keep() } }

    Arena(t("Feira de frutas"), phase == Fair.Phase.PLAYING, { FairArt(it).also { a -> a.warm() } },
        onStep = { dt ->
            robot?.invoke(game)
            game.step(dt); while (game.beats.isNotEmpty()) react(game.beats.removeFirst())
            puffs.removeAll { !it.step(dt) }; glad[0] = max(0f, glad[0] - dt * 1.1f); over += dt
            if (game.phase != phase) phase = game.phase
            if (game.score != score) score = game.score
            if (game.next != next) { next = game.next; keep() }
            if (game.top != top) top = game.top
        },
        onPress = { p ->
            if (phase == Fair.Phase.OVER) { if (p == Press.OK && over > 0.7f) again() }
            else when (p) { Press.LEFT -> game.nudge(-1); Press.RIGHT -> game.nudge(1); Press.UP -> game.swap(); Press.DOWN, Press.OK -> game.drop(); else -> Unit }
        },
        onHold = { p, down -> if (p == Press.LEFT || p == Press.RIGHT) { val way = if (p == Press.LEFT) -1 else 1; if (down) game.push = way else if (game.push == way) game.push = 0 } },
        // O recorde da partida largada fica.
        onAgain = { GameBook.best(GameBook.FAIR, game.score); again() }, kept = kept,
        draw = { a -> with(a) { scene(game, puffs, glad[0]) } },
    ) {
        if (phase != Fair.Phase.READY) Column(Modifier.align(Alignment.TopStart).padding(start = 40.dp, top = 34.dp).width(210.dp), Arrangement.spacedBy(12.dp)) {
            Score(t("Pontos"), "$score", Modifier.fillMaxWidth(), strong = true)
            Score(t("Recorde"), "${max(GameBook.number(GameBook.FAIR), score)}", Modifier.fillMaxWidth())
        }
        if (phase != Fair.Phase.OVER) Column(Modifier.align(Alignment.TopEnd).padding(end = 40.dp, top = 34.dp).width(210.dp), Arrangement.spacedBy(12.dp)) {
            Glass(Modifier.fillMaxWidth(), corner = 22.dp) { Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Fruit(next, 58); Column(Modifier.weight(1f)) { Txt(t("A seguinte"), Type.small, Fg.c.muted, lines = 1); Txt(t(FRUITS[next]), Type.label, lines = 1, slide = true) } } }
            Glass(Modifier.fillMaxWidth(), corner = 22.dp) { Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), Arrangement.spacedBy(8.dp)) { Txt(t("Da menor para a maior"), Type.small, Fg.c.muted, lines = 1); Ladder(top) } }
        }
        when (phase) {
            Fair.Phase.READY -> Slip(Alignment.CenterStart, 236.dp) { Txt(t("Feira de frutas"), Type.title, lines = 2); Txt(t("Duas frutas iguais viram uma maior. Chegue à melancia sem passar da linha."), Type.small, Fg.c.muted); Hint(Ic.move, t("Setas levam a fruta")); Hint(Ic.cursorClick, t("OK solta")); Hint(Ic.up, t("Cima troca pela seguinte")); if (GameBook.number(GameBook.FAIR) > 0) Hint(Ic.trophy, t("Seu recorde: {0}", GameBook.number(GameBook.FAIR))) }
            Fair.Phase.OVER -> Slip(Alignment.CenterEnd) { Ending(t(rank(top)), t(said), score, GameBook.number(GameBook.FAIR), record, t("OK joga de novo")) }
            else -> Unit
        }
    }
    Confetti(party)
}

private fun rank(top: Int) = when { top < 5 -> k("Freguês da feira"); top < 7 -> k("Ajudante de banca"); top < 8 -> k("Feirante"); top < 9 -> k("Dono da banca"); top < 10 -> k("Rei do caixote"); else -> k("Lenda da feira") }

/** Uma fruta fora do caixote, num espaço de [side] por [side]. */
@Composable
private fun Fruit(kind: Int, side: Int, faded: Boolean = false) = Canvas(Modifier.size(side.dp)) { val u = size.minDimension / 224f; translate(size.width / 2, size.height / 2) { scale(u, u, Offset.Zero) { with(FairArt) { fruit(kind); shine() } } }; if (faded) drawCircle(Color(0xB0101010), size.minDimension * 0.46f) }

/** A escada das frutas. As que ainda não apareceram ficam na sombra. */
@Composable
private fun Ladder(top: Int) = Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { for (r in 0..2) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { for (i in r * 4 until min(r * 4 + 4, FRUITS.size)) Fruit(i, 40, faded = i > max(top, 4)) } }
