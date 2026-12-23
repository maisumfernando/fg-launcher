package com.fglauncher.app.ui.games

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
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
import com.fglauncher.app.games.Cake
import com.fglauncher.app.games.GameBook
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.kit.Glass
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Txt
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

private val MISSES = listOf(
    k("O cachorro agradece."), k("Era para ser um bolinho simples."), k("Cinco segundos no chão ainda vale."), k("A receita não dizia nada sobre vento."), k("O beija-flor fingiu que não viu."),
    k("Faltou fermento. Sobrou coragem."), k("Caiu, mas caiu bonito."), k("Quem quer uma fatia?"), k("Da próxima, com calma e com glacê."),
)
/** O que se lê quando a paisagem muda. */
private val PLACES = listOf(k("Já dá para ver os telhados!"), k("Bom dia, nuvens!"), k("Cuidado com os aviões!"), k("Boa noite, estrelas!"), k("Um pedaço para a Lua!"))

private fun title(score: Int) = when { score < 6 -> k("Bolo de caneca"); score < 14 -> k("Bolo de festa"); score < 28 -> k("Confeiteiro de mão cheia"); score < 48 -> k("Mestre das camadas"); score < 74 -> k("Arquiteto de glacê"); score < 100 -> k("Bolo espacial"); else -> k("Aniversário da Lua") }

@Composable
internal fun CakeGame() {
    val speaker = rememberSpeaker()
    var game by remember { mutableStateOf(Cake()) }
    val puffs = remember { ArrayList<Puff>() }
    val lines = remember { Lines(MISSES) }
    var phase by remember { mutableStateOf(Cake.Phase.READY) }
    var score by remember { mutableIntStateOf(0) }
    var combo by remember { mutableIntStateOf(0) }
    var said by remember { mutableStateOf("") }
    var cheer by remember { mutableStateOf("") }
    var left by remember { mutableFloatStateOf(0f) }
    var record by remember { mutableStateOf(false) }
    var party by remember { mutableIntStateOf(0) }

    fun again() { game = Cake(); puffs.clear(); phase = Cake.Phase.READY; score = 0; combo = 0; cheer = ""; record = false }
    fun react(b: Cake.Beat) {
        val luck = Random.Default
        fun crumbs(n: Int, tones: List<Color>, wide: Float, wild: Float) = repeat(n) { puffs += Puff(b.x + (luck.nextFloat() - 0.5f) * wide, -b.y - 4f, (luck.nextFloat() - 0.5f) * wild * 2, -luck.nextFloat() * wild, tones[luck.nextInt(tones.size)], 0.6f + luck.nextFloat() * 0.3f, 2f + luck.nextFloat() * 2.6f, pull = 420f) }
        when (b.kind) {
            Cake.Kind.DROP -> speaker.play(Blip.SLIDE, volume = 0.5f)
            Cake.Kind.CUT -> { speaker.play(Blip.PLOP, -2); combo = 0; crumbs(9, listOf(Color(0xFFF9EBCB), Color(0xFFE0B984)), 20f, 110f) }
            // Cada acerto seguido toca uma nota acima.
            Cake.Kind.PERFECT -> { speaker.play(Blip.JOIN, min(14, b.combo * 2) - 4, 0.8f); combo = b.combo; crumbs(8 + min(12, b.combo * 2), listOf(Color(0xFFFFE27A), Color.White, Color(0xFFFFB4C8)), b.w, 130f) }
            Cake.Kind.GROW -> speaker.play(Blip.FRUIT, min(8, b.combo), 0.4f)
            Cake.Kind.STAGE -> { cheer = PLACES[b.combo - 1]; left = 2.6f; speaker.play(Blip.COFFEE, 0, 0.6f); if (b.combo >= 4) party++ }
            Cake.Kind.MISS -> { speaker.play(Blip.THUD); combo = 0; record = GameBook.best(GameBook.CAKE, game.score) && game.score > 0; said = lines.next(); if (record) speaker.play(Blip.WIN, volume = 0.6f) }
        }
    }

    // Quem larga a partida no meio não perde o recorde que já tinha passado.
    DisposableEffect(Unit) { onDispose { GameBook.best(GameBook.CAKE, game.score) } }
    Arena(t("Bolo nas alturas"), phase == Cake.Phase.STACKING, { CakeArt(it).also { a -> a.warm() } },
        onStep = { dt ->
            robot?.invoke(game)
            game.step(dt); while (game.beats.isNotEmpty()) react(game.beats.removeFirst())
            puffs.removeAll { !it.step(dt) }
            if (left > 0f) { left = max(0f, left - dt); if (left == 0f) cheer = "" }
            if (game.phase != phase && (game.phase != Cake.Phase.OVER || game.gone > 0.5f)) phase = game.phase
            if (game.score != score) score = game.score
        },
        onPress = { p -> if (p == Press.OK || p == Press.DOWN) { if (phase == Cake.Phase.OVER) { if (p == Press.OK && game.gone > 1f) again() } else game.release() } },
        onAgain = { GameBook.best(GameBook.CAKE, game.score); again() },
        draw = { a -> with(a) { scene(game, puffs) } },
    ) {
        val shade = Shadow(Color.Black.copy(alpha = 0.5f), Offset(0f, 3f), 12f)
        // Numa placa, e não solto sobre as bandeirinhas: ali o número brigava com o fundo.
        if (phase == Cake.Phase.STACKING) Column(Modifier.align(Alignment.TopEnd).padding(end = 40.dp, top = 34.dp), Arrangement.spacedBy(10.dp), Alignment.End) {
            Score(if (score == 1) t("andar") else t("andares"), "$score", Modifier.width(150.dp), strong = true)
            if (combo >= 2) Glass(corner = 18.dp) { Txt(t("{0} em cheio seguidos", combo), Type.label, Fg.c.accent, Modifier.padding(horizontal = 16.dp, vertical = 9.dp), lines = 1) }
        }
        if (cheer.isNotEmpty() && phase == Cake.Phase.STACKING) Txt(t(cheer), Type.title.copy(shadow = shade), Color.White, Modifier.align(Alignment.TopStart).padding(start = 48.dp, top = 34.dp), lines = 1)
        when (phase) {
            Cake.Phase.READY -> Slip(Alignment.CenterEnd) {
                Txt(t("Bolo nas alturas"), Type.hero, lines = 2)
                Txt(t("O que sobra para fora é cortado. Três camadas em cheio seguidas fazem o bolo crescer de novo."), Type.text, Fg.c.muted)
                Hint(Ic.play, t("OK começa")); Hint(Ic.cursorClick, t("OK solta a camada"))
                if (GameBook.number(GameBook.CAKE) > 0) Hint(Ic.trophy, t("Seu recorde: {0}", GameBook.number(GameBook.CAKE)))
            }
            Cake.Phase.OVER -> Slip(Alignment.CenterEnd) { Ending(t(title(score)), t(said), score, GameBook.number(GameBook.CAKE), record, t("OK faz outro bolo")) }
            else -> Unit
        }
    }
    Confetti(party)
}
