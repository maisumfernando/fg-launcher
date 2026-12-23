package com.fglauncher.app.ui.games

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.fglauncher.app.core.k
import com.fglauncher.app.core.t
import com.fglauncher.app.games.Blip
import com.fglauncher.app.games.Flight
import com.fglauncher.app.games.GameBook
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.kit.Busy
import com.fglauncher.app.ui.kit.Glass
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Icon
import com.fglauncher.app.ui.kit.Meter
import com.fglauncher.app.ui.kit.OnBack
import com.fglauncher.app.ui.kit.Txt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

private const val PEQUIS = "pequis"
private const val HAT = "chapeu"

private val HATS = listOf(k("Sem chapéu"), k("Chapéu de palha"), k("Boné de torcedor"), k("Óculos escuros"), k("Chapéu de couro"), k("Coroa"), k("Capacete de astronauta"))

/** O que se ouve depois de cada tombo. Uma por vez, sem repetir até acabarem. */
private val FALLS = listOf(
    k("O buriti não se mexeu. Eu vi."), k("Bico grande, freio pequeno."), k("Gravidade 1, tucano 0."), k("Faltou café."), k("Pouso de emergência no capim dourado."),
    k("Ele tirou a carteira ontem."), k("Os guaxes pediram para tocar a campainha da próxima vez."), k("Foi de propósito. Queria descansar."), k("O tucano está bem. O orgulho, nem tanto."),
    k("Culpa do controle. É sempre culpa do controle."), k("A capivara viu tudo e não vai comentar."), k("Mais um pouco e virava avião."), k("Ninguém filmou, pode ficar tranquilo."), k("O vento mudou. Só naquele pedaço."),
)

private fun title(score: Int) = when { score < 3 -> k("Saiu do ninho"); score < 10 -> k("Aprendiz de voo"); score < 25 -> k("Bico firme"); score < 50 -> k("Dono do céu"); score < 100 -> k("Lenda do cerrado"); else -> k("Isso já é um avião") }

/** Só nos testes: quem bate as asas no lugar da pessoa. */
internal var pilot: ((Flight) -> Boolean)? = null

@Composable
internal fun FlightGame() {
    val speaker = rememberSpeaker()
    var flight by remember { mutableStateOf(Flight()) }
    val puffs = remember { ArrayList<Puff>() }
    var frame by remember { mutableIntStateOf(0) }
    // O que os números da tela mostram: muda poucas vezes por segundo, e só então a tela se refaz.
    var phase by remember { mutableStateOf(Flight.Phase.READY) }
    var score by remember { mutableIntStateOf(0) }
    var pequis by remember { mutableIntStateOf(0) }
    var turbo by remember { mutableFloatStateOf(0f) }
    var paused by remember { mutableStateOf(false) }
    val rest = remember { Rest() }
    var record by remember { mutableStateOf(false) }
    var gift by remember { mutableIntStateOf(0) }
    var said by remember { mutableStateOf("") }
    var downAt by remember { mutableFloatStateOf(0f) }
    val lines = remember { ArrayDeque<String>() }
    val hats = Flight.hats(GameBook.number(PEQUIS)); val hat = GameBook.number(HAT).coerceIn(0, hats - 1)

    fun again() { flight = Flight(); puffs.clear(); phase = Flight.Phase.READY; score = 0; pequis = 0; record = false; gift = 0 }
    fun wear(by: Int) { if (hats > 1) { GameBook.put(HAT, (hat + by + hats) % hats); speaker.play(Blip.TURN) } else speaker.play(Blip.NOPE) }
    fun react(b: Flight.Beat) {
        val luck = Random.Default; val f = flight
        when (b) {
            Flight.Beat.FLAP -> speaker.play(Blip.FLAP, luck.nextInt(-1, 2), 0.45f)
            Flight.Beat.GATE -> { speaker.play(Blip.POINT, min(f.score / 10, 7), 0.55f) }
            Flight.Beat.PEQUI -> { speaker.play(Blip.FRUIT, luck.nextInt(0, 3), 0.6f); repeat(7) { puffs += Puff(Flight.AT + 24f, f.y, luck.nextInt(-90, 200).toFloat(), luck.nextInt(-190, 40).toFloat(), Color(0xFFFFC93A), 0.55f, 2.6f) } }
            Flight.Beat.COFFEE -> { speaker.play(Blip.COFFEE); repeat(12) { puffs += Puff(Flight.AT, f.y, luck.nextInt(-240, 60).toFloat(), luck.nextInt(-130, 130).toFloat(), Color.White.copy(alpha = 0.7f), 0.8f, 6f, pull = -80f) } }
            Flight.Beat.CALM -> speaker.play(Blip.SLIDE)
            Flight.Beat.HIT -> { speaker.play(Blip.KNOCK); repeat(11) { puffs += Puff(Flight.AT + luck.nextInt(-14, 14), f.y + luck.nextInt(-10, 10), luck.nextInt(-190, 170).toFloat(), luck.nextInt(-230, 20).toFloat(), if (it % 4 == 0) Color(0xFFF58A1C) else if (it % 3 == 0) Color(0xFFFDF7E6) else Color(0xFF2A2533), 1.7f, feather = true) } }
            Flight.Beat.GROUND -> { speaker.play(Blip.THUD); repeat(10) { puffs += Puff(Flight.AT + luck.nextInt(-26, 26), Flight.FLOOR - 4f, luck.nextInt(-110, 110).toFloat(), luck.nextInt(-90, -10).toFloat(), Color(0xAAC98A5A), 0.7f, 5f, pull = 60f) } }
        }
    }
    fun land() {
        record = GameBook.best(GameBook.FLIGHT, flight.score) && flight.score > 0
        val before = GameBook.number(PEQUIS); if (flight.pequis > 0) GameBook.put(PEQUIS, before + flight.pequis)
        val now = Flight.hats(before + flight.pequis); gift = if (now > Flight.hats(before)) now - 1 else 0
        if (gift > 0) GameBook.put(HAT, gift)
        if (lines.isEmpty()) lines.addAll(FALLS.shuffled()); said = lines.removeFirst(); downAt = 0f
        if (record || gift > 0) speaker.play(Blip.WIN, volume = 0.6f)
    }

    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { if (phase == Flight.Phase.FLYING) paused = true }
    OnBack(phase == Flight.Phase.FLYING && !paused) { rest.again = false; paused = true }
    // Quem larga o voo no meio não perde o recorde que já tinha passado.
    val anew = { GameBook.best(GameBook.FLIGHT, flight.score); again() }
    DisposableEffect(Unit) { onDispose { GameBook.best(GameBook.FLIGHT, flight.score) } }
    LaunchedEffect(Unit) {
        var last = 0L
        while (true) withFrameNanos { now ->
            val dt = if (last == 0L) 0f else ((now - last) / 1e9f).coerceIn(0f, 0.1f); last = now
            if (!paused) {
                pilot?.let { if (it(flight)) flight.flap() }
                flight.step(dt); while (flight.beats.isNotEmpty()) react(flight.beats.removeFirst())
                puffs.removeAll { !it.step(dt) }; downAt += dt
                if (flight.phase != phase) { phase = flight.phase; if (phase == Flight.Phase.DOWN) land() }
                if (flight.score != score) score = flight.score
                if (flight.pequis != pequis) pequis = flight.pequis
                val left = (flight.turbo * 20).toInt() / 20f; if (left != turbo) turbo = left
                frame++
            }
        }
    }

    Table(t("Voo do tucano"), Modifier.fillMaxSize(), fast = true, onPress = { p ->
        when {
            paused -> rest.press(p, anew) { paused = false }
            phase == Flight.Phase.FLYING -> if (p == Press.OK || p == Press.UP) flight.flap()
            phase == Flight.Phase.READY -> when (p) { Press.OK, Press.UP -> flight.flap(); Press.LEFT -> wear(-1); Press.RIGHT -> wear(1); else -> Unit }
            // Quem estava batendo as asas ainda aperta OK por reflexo: o resultado fica ao menos um instante na tela.
            phase == Flight.Phase.DOWN && downAt > 0.7f -> when (p) { Press.OK -> again(); Press.LEFT -> wear(-1); Press.RIGHT -> wear(1); else -> Unit }
        }
    }) {
        Ltr {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val scale = max(constraints.maxWidth / Flight.WIDE, constraints.maxHeight / Flight.HIGH)
                // As figuras não passam da nitidez de 1080 linhas: acima disso ninguém nota, e a memória da TV agradece.
                val art by produceState<SkyArt?>(null, scale) { value = withContext(Dispatchers.Default) { SkyArt(min(scale, 2f)).also { it.warm() } } }
                val a = art
                if (a == null) Box(Modifier.fillMaxSize(), Alignment.Center) { Busy(44.dp) }
                else Canvas(Modifier.fillMaxSize()) { frame; scale(scale, scale, Offset.Zero) { translate(0f, size.height / scale - Flight.HIGH) { with(a) { scene(flight, hat, puffs) } } } }
            }
        }
        val shade = Shadow(Color.Black.copy(alpha = 0.45f), Offset(0f, 3f), 12f)
        if (phase != Flight.Phase.READY) Txt("$score", Type.clock.copy(fontSize = Type.clock.fontSize * 0.72f, lineHeight = Type.clock.lineHeight * 0.76f, shadow = shade), Color.White, Modifier.align(Alignment.TopCenter).padding(top = 18.dp), lines = 1, align = TextAlign.Center)
        Pequis(pequis + if (phase == Flight.Phase.READY) GameBook.number(PEQUIS) else 0, shade)
        if (turbo > 0f) Column(Modifier.align(Alignment.TopCenter).padding(top = 104.dp).width(200.dp), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) { Txt(t("Turbo de cafezinho!"), Type.label.copy(shadow = shade), Color.White, lines = 1); Meter(turbo / 3.4f, Modifier.fillMaxWidth(), Color(0xFFFFC23A)) }
        when {
            paused -> Card(Alignment.Center) { rest.Card(anew) { paused = false } }
            phase == Flight.Phase.READY -> Card(Alignment.CenterEnd) {
                Txt(t("Voo do tucano"), Type.hero, lines = 1)
                Txt(t("Passe pelos vãos, junte pequis e aproveite o cafezinho."), Type.text, Fg.c.muted)
                Wardrobe(hat, hats)
                Hint(Ic.cursorClick, t("OK bate as asas"))
                if (GameBook.number(GameBook.FLIGHT) > 0) Hint(Ic.trophy, t("Seu recorde: {0}", GameBook.number(GameBook.FLIGHT)))
            }
            phase == Flight.Phase.DOWN -> Card(Alignment.CenterEnd) {
                Txt(t(title(score)), Type.label, Fg.c.accent, lines = 1)
                Txt(t(said), Type.title, lines = 3)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { Score(t("Pontos"), "$score", Modifier.weight(1f), strong = record); Score(if (record) t("Recorde novo!") else t("Recorde"), "${GameBook.number(GameBook.FLIGHT)}", Modifier.weight(1f), strong = record) }
                if (gift > 0) Row(horizontalArrangement = Arrangement.spacedBy(11.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Ic.sparkle, 20.dp, Fg.c.accent, true); Txt(t("Você ganhou: {0}", t(HATS[gift])), Type.label, lines = 2) }
                Wardrobe(hat, hats)
                Hint(Ic.cursorClick, t("OK voa de novo"))
            }
        }
    }
}

@Composable
private fun BoxScope.Card(at: Alignment, content: @Composable () -> Unit) = Box(Modifier.align(at).padding(end = if (at == Alignment.Center) 0.dp else 48.dp).width(390.dp)) { Glass(Modifier.fillMaxWidth(), corner = 30.dp) { Column(Modifier.padding(26.dp), Arrangement.spacedBy(13.dp)) { content() } } }

@Composable
private fun BoxScope.Pequis(n: Int, shade: Shadow) = Row(Modifier.align(Alignment.TopStart).padding(start = 40.dp, top = 30.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
    Canvas(Modifier.size(32.dp)) { val r = size.minDimension / 2; drawCircle(Color(0xFF5E8F2E), r); drawCircle(Color(0xFFE9F0B8), r * 0.78f); drawCircle(Color(0xFFF8B31A), r * 0.62f); drawCircle(Color.White.copy(alpha = 0.7f), r * 0.16f, center + Offset(-r * 0.2f, -r * 0.24f)) }
    Txt("$n", Type.title.copy(shadow = shade), Color.White, lines = 1)
}

/** O guarda-chapéu: o tucano de perto, com o que está usando, e quanto falta para o próximo. */
@Composable
private fun Wardrobe(hat: Int, have: Int) {
    val art = remember { SkyArt(1f) }
    val total = GameBook.number(PEQUIS); val next = Flight.HATS.getOrNull(have)
    Row(Modifier.fillMaxWidth().height(84.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Icon(Ic.left, 18.dp, if (have > 1) Fg.c.accent else Fg.c.line)
        Canvas(Modifier.size(118.dp, 80.dp)) { val k = size.width / 118f; scale(k, k, Offset.Zero) { translate(50f, 56f) { with(art) { toucan(9f, hat) } } } }
        Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
            Txt(t(HATS[hat]), Type.label, lines = 2)
            Txt(if (next == null) t("Você tem todos os chapéus") else t("Faltam {0} pequis para o próximo", next - total), Type.small, Fg.c.muted, lines = 2)
        }
        Icon(Ic.right, 18.dp, if (have > 1) Fg.c.accent else Fg.c.line)
    }
}
