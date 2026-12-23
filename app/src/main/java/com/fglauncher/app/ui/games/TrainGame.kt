package com.fglauncher.app.ui.games

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.unit.dp
import com.fglauncher.app.core.k
import com.fglauncher.app.core.t
import com.fglauncher.app.games.Blip
import com.fglauncher.app.games.GameBook
import com.fglauncher.app.games.Train
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Txt
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

private val CRASHES = listOf(
    k("O último vagão mandou lembranças."), k("A onça pediu o dinheiro da passagem de volta."), k("Era só virar para o outro lado."), k("O jabuti disse que ia a pé."), k("Trem comprido, memória curta."),
    k("Ninguém se machucou. A capivara nem acordou."), k("O maquinista culpou o vento."), k("Baldeação forçada."), k("A arara contou para todo mundo."),
)
private fun title(score: Int) = when { score < 15 -> k("Trenzinho de parque"); score < 60 -> k("Maquinista novo"); score < 150 -> k("Linha regular"); score < 320 -> k("Expresso do cerrado"); score < 600 -> k("Chefe da estação"); else -> k("Lenda dos trilhos") }

@Composable
internal fun TrainGame() {
    val speaker = rememberSpeaker()
    var game by remember { mutableStateOf(Train()) }
    val smoke = remember { ArrayList<Puff>() }; val sparks = remember { ArrayList<Puff>() }
    val lines = remember { Lines(CRASHES) }
    var phase by remember { mutableStateOf(Train.Phase.READY) }
    var score by remember { mutableIntStateOf(0) }
    var wagons by remember { mutableIntStateOf(0) }
    var open by remember { mutableStateOf(false) }
    var paid by remember { mutableStateOf("") }
    var said by remember { mutableStateOf("") }
    var record by remember { mutableStateOf(false) }
    var party by remember { mutableIntStateOf(0) }
    var steam by remember { mutableFloatStateOf(0f) }

    fun again() { game = Train(); smoke.clear(); sparks.clear(); phase = Train.Phase.READY; score = 0; wagons = 0; open = false; paid = ""; record = false }
    fun spot(a: Int) = Offset(TrainArt.LEFT + (Train.col(a) + 0.5f) * TrainArt.C, TrainArt.TOP + (Train.row(a) + 0.5f) * TrainArt.C)
    fun react(b: Train.Beat) {
        val luck = Random.Default; val o = spot(b.at)
        fun burst(n: Int, tones: List<Color>, wild: Float, size: Float) = repeat(n) { val a = luck.nextFloat() * 6.28f; val v = wild * (0.3f + luck.nextFloat() * 0.7f); sparks += Puff(o.x, o.y, kotlin.math.cos(a) * v, kotlin.math.sin(a) * v - 40f, tones[luck.nextInt(tones.size)], 0.6f + luck.nextFloat() * 0.4f, size * (0.6f + luck.nextFloat() * 0.7f), pull = 240f) }
        when (b.kind) {
            Train.Kind.TURN -> speaker.play(Blip.TAP, 6, 0.18f)
            Train.Kind.BOARD -> { speaker.play(Blip.FRUIT, min(9, b.count) - 4, 0.65f); burst(9, listOf(Color(0xFFFFE27A), Color.White), 120f, 3f) }
            Train.Kind.OPEN -> speaker.play(Blip.BELL, 2, 0.5f)
            Train.Kind.STATION -> { speaker.play(if (b.count >= 12) Blip.WIN else Blip.COFFEE, 0, 0.7f); burst(18 + b.count * 2, FloorArt.INK.toList(), 230f, 4f); if (b.count >= 12) party++ }
            Train.Kind.CRASH -> { speaker.play(Blip.KNOCK); burst(16, listOf(Color(0xFFFFD34A), Color(0xFFEDE4D6), Color(0xFF8A7A6A)), 190f, 4f); record = GameBook.best(GameBook.TRAIN, game.score) && game.score > 0; said = lines.next(); if (record) speaker.play(Blip.WIN, volume = 0.6f) }
        }
    }

    // Quem larga a partida no meio não perde o recorde que já tinha passado.
    DisposableEffect(Unit) { onDispose { GameBook.best(GameBook.TRAIN, game.score) } }
    Arena(t("Trem comprido"), phase == Train.Phase.RUNNING, { TrainArt(it).also { a -> a.warm() } },
        onStep = { dt ->
            robot?.invoke(game)
            val before = game.path.first().at
            game.step(dt); while (game.beats.isNotEmpty()) react(game.beats.removeFirst())
            // A fumaça sai da chaminé a cada casa andada.
            if (game.phase == Train.Phase.RUNNING) { steam += dt; if (game.path.first().at != before || steam > 0.3f) { steam = 0f; val p = spot(game.path.getOrNull(1)?.at ?: before); smoke += Puff(p.x, p.y - 6f, Random.nextInt(-9, 9).toFloat(), -26f, Color(0xB3FFFFFF), 0.9f, 5f, pull = -14f) } }
            smoke.removeAll { !it.step(dt) }; sparks.removeAll { !it.step(dt) }
            if (game.phase != phase && (game.phase != Train.Phase.OVER || game.gone > 0.5f)) phase = game.phase
            if (game.score != score) score = game.score
            if (game.wagons != wagons) wagons = game.wagons
            if ((game.station >= 0) != open) open = game.station >= 0
            val now = if (game.paidFor < 1.9f) "+${game.paid}" else ""; if (now != paid) paid = now
        },
        onPress = { p ->
            when (phase) {
                Train.Phase.OVER -> if (p == Press.OK && game.gone > 1f) again()
                else -> when (p) { Press.UP -> game.turn(0); Press.RIGHT -> game.turn(1); Press.DOWN -> game.turn(2); Press.LEFT -> game.turn(3); Press.OK -> if (phase == Train.Phase.READY) game.turn(1) else speaker.play(Blip.HORN, 3, 0.4f); else -> Unit }
            }
        },
        onAgain = { GameBook.best(GameBook.TRAIN, game.score); again() },
        draw = { a -> with(a) { scene(game, smoke, sparks) } },
    ) {
        // O placar fica sobre a faixa de nuvens do alto, em letra escura.
        val ink = Color(0xFF33424E); val soft = Color(0xFF5E7382)
        if (phase != Train.Phase.READY) Row(Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(horizontal = 34.dp, vertical = 5.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Txt(t("{0} pontos", score), Type.title, ink, lines = 1)
            Txt(if (open) t("{0} passageiros: valem {1} na estação", wagons, wagons * (wagons + 1) / 2) else if (wagons >= Train.OPENS) "" else t("A estação abre com {0} passageiros", Train.OPENS), Type.label, if (open) Color(0xFFB5622A) else soft, lines = 1)
            Txt(t("Recorde: {0}", max(GameBook.number(GameBook.TRAIN), score)), Type.label, soft, lines = 1)
        }
        if (paid.isNotEmpty() && phase == Train.Phase.RUNNING) Txt(paid, Type.clock.copy(shadow = Shadow(Color.Black.copy(alpha = 0.5f), Offset(0f, 3f), 14f)), Color(0xFFFFE27A), Modifier.align(Alignment.Center), lines = 1)
        when (phase) {
            Train.Phase.READY -> Slip(Alignment.CenterEnd) {
                Txt(t("Trem comprido"), Type.hero, lines = 1)
                Txt(t("Cada passageiro é um vagão a mais. Na estação todos descem, e quanto mais comprido o trem, mais vale cada um."), Type.text, Fg.c.muted)
                Hint(Ic.move, t("Setas viram o trem")); Hint(Ic.refresh, t("Quem entra na nuvem volta pelo outro lado")); Hint(Ic.cursorClick, t("OK dá a partida, e depois apita"))
                if (GameBook.number(GameBook.TRAIN) > 0) Hint(Ic.trophy, t("Seu recorde: {0}", GameBook.number(GameBook.TRAIN)))
            }
            Train.Phase.OVER -> Slip(Alignment.CenterEnd) { Ending(t(title(score)), t(said), score, GameBook.number(GameBook.TRAIN), record, t("OK joga de novo")) }
            else -> Unit
        }
    }
    Confetti(party)
}
