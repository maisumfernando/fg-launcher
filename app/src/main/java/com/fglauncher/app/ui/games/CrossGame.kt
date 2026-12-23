package com.fglauncher.app.ui.games

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.fglauncher.app.core.k
import com.fglauncher.app.core.t
import com.fglauncher.app.games.Blip
import com.fglauncher.app.games.Cross
import com.fglauncher.app.games.GameBook
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Icon
import com.fglauncher.app.ui.kit.Txt
import kotlin.math.max
import kotlin.random.Random

private const val ANTS = "formigas"
private const val COAT = "casco"

private val COATS = listOf(k("Cor de terra"), k("Goiaba"), k("Céu de junho"), k("Capim dourado"), k("Noite estrelada"))

/** O que se ouve no fim, conforme o que aconteceu. */
private val ENDS = mapOf(
    Cross.End.CAR to listOf(k("O casco aguenta. O fusca, talvez não."), k("Olhou para os dois lados, mas foi pelo terceiro."), k("Virou bola na hora certa. Quase certa."), k("O motorista pediu desculpa. O tatu, não.")),
    Cross.End.WATER to listOf(k("Tatu nada. Este esqueceu."), k("A água estava ótima, dizem."), k("O tronco era logo ali."), k("Banho tomado, dia ganho.")),
    Cross.End.AWAY to listOf(k("Pegou carona e perdeu o ponto."), k("O rio leva. O rio não devolve."), k("Foi conhecer o mar.")),
    Cross.End.TRAIN to listOf(k("O sinal estava piscando. Só para constar."), k("O trem não espera. Nem o tatu."), k("Aquele apito era para você.")),
    Cross.End.WIND to listOf(k("Parou para pensar, e o redemoinho não."), k("Alguém de gorro vermelho mandou um abraço."), k("Foi dar uma volta. Várias.")),
)
private fun title(score: Int) = when { score < 10 -> k("Saiu da toca"); score < 30 -> k("Pedestre atento"); score < 60 -> k("Ligeiro no asfalto"); score < 100 -> k("Tatu de estrada"); score < 160 -> k("Dono do cerrado"); else -> k("Já chegou ao litoral") }

@Composable
internal fun CrossGame() {
    val speaker = rememberSpeaker()
    var game by remember { mutableStateOf(Cross()) }
    val puffs = remember { ArrayList<Puff>() }
    val lines = remember { ENDS.mapValues { Lines(it.value) } }
    var phase by remember { mutableStateOf(Cross.Phase.READY) }
    var score by remember { mutableIntStateOf(0) }
    var ants by remember { mutableIntStateOf(0) }
    var said by remember { mutableStateOf("") }
    var record by remember { mutableStateOf(false) }
    var gift by remember { mutableIntStateOf(0) }
    val have = Cross.coats(GameBook.number(ANTS)); val coat = GameBook.number(COAT).coerceIn(0, have - 1)

    fun again() { game = Cross(); puffs.clear(); phase = Cross.Phase.READY; score = 0; ants = 0; record = false; gift = 0 }
    fun dress(by: Int) { if (have > 1) { GameBook.put(COAT, (coat + by + have) % have); speaker.play(Blip.TURN) } else speaker.play(Blip.NOPE) }
    fun react(b: Cross.Beat) {
        val g = game; val luck = Random.Default; val px = (g.x + 0.5f) * CrossArt.S; val py = 540f - (g.row - g.view) * CrossArt.S - 14f
        fun dust(n: Int, c: Color, wild: Float, long: Float, size: Float, pull: Float = 200f) = repeat(n) { puffs += Puff(px + luck.nextInt(-14, 14), py + luck.nextInt(-6, 6), (luck.nextFloat() - 0.5f) * wild * 2, -luck.nextFloat() * wild, c, long, size * (0.6f + luck.nextFloat() * 0.8f), pull = pull) }
        when (b) {
            Cross.Beat.HOP -> { speaker.play(Blip.HOP, luck.nextInt(-1, 3), 0.40f); if (g.lane(g.fromRow)?.land == Cross.Land.GRASS) dust(3, Color(0xAAC9B06A), 40f, 0.35f, 3.4f, 60f) }
            Cross.Beat.BLOCKED -> speaker.play(Blip.TAP, -5, 0.35f)
            Cross.Beat.LOG -> speaker.play(Blip.PLOP, 3, 0.45f)
            Cross.Beat.ANT -> { speaker.play(Blip.FRUIT, 0, 0.6f); dust(9, Color(0xFFFFD75E), 130f, 0.5f, 3f) }
            Cross.Beat.BELL -> speaker.play(Blip.BELL, 0, 0.5f)
            Cross.Beat.TRAIN -> speaker.play(Blip.HORN, 0, 0.55f)
            Cross.Beat.SPLASH -> { speaker.play(Blip.SPLASH); dust(18, Color(0xDDE8F8FC), 190f, 0.7f, 4.4f, 420f) }
            Cross.Beat.CRASH -> { speaker.play(Blip.KNOCK); dust(14, Color(0xCCEADBC0), 170f, 0.7f, 5f) }
            Cross.Beat.WIND -> speaker.play(Blip.WHOOSH)
        }
        if (g.phase == Cross.Phase.OVER && phase != Cross.Phase.OVER && b in setOf(Cross.Beat.SPLASH, Cross.Beat.CRASH, Cross.Beat.WIND)) {
            record = GameBook.best(GameBook.CROSS, g.score) && g.score > 0
            val before = GameBook.number(ANTS); if (g.ants > 0) GameBook.put(ANTS, before + g.ants)
            val now = Cross.coats(before + g.ants); gift = if (now > Cross.coats(before)) now - 1 else 0; if (gift > 0) GameBook.put(COAT, gift)
            said = lines[g.end]?.next().orEmpty(); if (record || gift > 0) speaker.play(Blip.WIN, volume = 0.6f)
        }
    }

    // Quem larga a partida no meio não perde o recorde que já tinha passado.
    DisposableEffect(Unit) { onDispose { GameBook.best(GameBook.CROSS, game.score) } }
    Arena(t("Travessia do tatu"), phase == Cross.Phase.WALKING, { CrossArt(it).also { a -> a.warm() } },
        onStep = { dt ->
            robot?.invoke(game)
            game.step(dt); while (game.beats.isNotEmpty()) react(game.beats.removeFirst())
            puffs.removeAll { !it.step(dt) }
            // O cartão do fim espera o tatu parar de rolar.
            if (game.phase != phase && (game.phase != Cross.Phase.OVER || game.gone > 0.55f)) phase = game.phase
            if (game.score != score) score = game.score
            if (game.ants != ants) ants = game.ants
        },
        onPress = { p ->
            when (phase) {
                Cross.Phase.WALKING -> when (p) { Press.UP, Press.OK -> game.go(0); Press.RIGHT -> game.go(1); Press.DOWN -> game.go(2); Press.LEFT -> game.go(3); else -> Unit }
                Cross.Phase.READY -> when (p) { Press.UP, Press.OK -> game.go(0); Press.LEFT -> dress(-1); Press.RIGHT -> dress(1); else -> Unit }
                Cross.Phase.OVER -> when (p) { Press.OK -> if (game.gone > 1.1f) again(); Press.LEFT -> dress(-1); Press.RIGHT -> dress(1); else -> Unit }
            }
        },
        onAgain = { GameBook.best(GameBook.CROSS, game.score); again() },
        draw = { a -> with(a) { scene(game, coat, puffs) } },
    ) {
        val shade = Shadow(Color.Black.copy(alpha = 0.5f), Offset(0f, 3f), 12f)
        if (phase != Cross.Phase.READY) Txt("$score", Type.clock.copy(fontSize = Type.clock.fontSize * 0.72f, lineHeight = Type.clock.lineHeight * 0.76f, shadow = shade), Color.White, Modifier.align(Alignment.TopCenter).padding(top = 14.dp), lines = 1, align = TextAlign.Center)
        Row(Modifier.align(Alignment.TopStart).padding(start = 40.dp, top = 28.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Canvas(Modifier.size(36.dp, 30.dp)) { val u = size.width / 26f; translate(size.width / 2, size.height / 2) { scale(u, u, Offset.Zero) { with(CrossArt) { ant() } } } }
            Txt("${ants + if (phase == Cross.Phase.READY) GameBook.number(ANTS) else 0}", Type.title.copy(shadow = shade), Color.White, lines = 1)
        }
        when (phase) {
            Cross.Phase.READY -> Slip(Alignment.CenterEnd) {
                Txt(t("Travessia do tatu"), Type.hero, lines = 2)
                Txt(t("Atravesse a estrada, o rio e o trilho. Não pare muito: atrás vem um redemoinho."), Type.text, Fg.c.muted)
                Closet(coat, have)
                Hint(Ic.up, t("Cima começa")); Hint(Ic.move, t("Cada seta é um pulo"))
                if (GameBook.number(GameBook.CROSS) > 0) Hint(Ic.trophy, t("Seu recorde: {0}", GameBook.number(GameBook.CROSS)))
            }
            Cross.Phase.OVER -> Slip(Alignment.CenterEnd) {
                Ending(t(title(score)), t(said), score, GameBook.number(GameBook.CROSS), record, t("OK joga de novo"))
                if (gift > 0) Row(horizontalArrangement = Arrangement.spacedBy(11.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Ic.sparkle, 20.dp, Fg.c.accent, true); Txt(t("Você ganhou: {0}", t(COATS[gift])), Type.label, lines = 2) }
                Closet(coat, have)
            }
            else -> Unit
        }
    }
}

/** As cores do tatu: a de agora, e quantas formigas faltam para a próxima. */
@Composable
private fun Closet(coat: Int, have: Int) {
    val next = Cross.COATS.getOrNull(have); val total = GameBook.number(ANTS)
    Row(Modifier.fillMaxWidth().height(80.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Icon(Ic.left, 18.dp, if (have > 1) Fg.c.accent else Fg.c.line)
        Canvas(Modifier.size(96.dp, 76.dp)) { val u = size.width / 80f; scale(u, u, Offset.Zero) { translate(37f, 56f) { with(CrossArt) { armadillo(1, coat, 0f) } } } }
        Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
            Txt(t(COATS[coat]), Type.label, lines = 2)
            Txt(if (next == null) t("Você tem todas as cores") else t("Faltam {0} formigas para a próxima cor", max(1, next - total)), Type.small, Fg.c.muted, lines = 2)
        }
        Icon(Ic.right, 18.dp, if (have > 1) Fg.c.accent else Fg.c.line)
    }
}
