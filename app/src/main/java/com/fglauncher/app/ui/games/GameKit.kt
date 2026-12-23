package com.fglauncher.app.ui.games

import android.view.KeyEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.fglauncher.app.core.t
import com.fglauncher.app.games.GameBook
import com.fglauncher.app.games.Speaker
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.kit.Busy
import com.fglauncher.app.ui.kit.Glass
import com.fglauncher.app.ui.kit.OnBack
import com.fglauncher.app.ui.kit.Glyph
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Icon
import com.fglauncher.app.ui.kit.Line
import com.fglauncher.app.ui.kit.Modals
import com.fglauncher.app.ui.kit.Moving
import com.fglauncher.app.ui.kit.Pulse
import com.fglauncher.app.ui.kit.Sheet
import com.fglauncher.app.ui.kit.Txt
import com.fglauncher.app.ui.tools.rememberStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

@Composable
internal fun rememberSpeaker(): Speaker {
    val app = LocalContext.current.applicationContext
    val s = remember { GameBook.open(app); Speaker(app) }
    DisposableEffect(Unit) { onDispose { s.close() } }
    return s
}

/** O que o controle pede a um jogo. [HOLD] é segurar o OK. */
internal enum class Press { LEFT, RIGHT, UP, DOWN, OK, HOLD }

/**
 * A mesa de um jogo. Recebe as setas e o OK direto, sem passar pelo foco comum. Voltar e volume seguem o caminho de sempre.
 * @param fast o OK age ao apertar, e não ao soltar: para jogos de reflexo.
 * @param repeats se uma seta segurada continua andando.
 * @param onHold avisa quando uma seta é apertada e quando é solta, para o que anda enquanto ela está embaixo.
 */
@Composable
internal fun Table(name: String, modifier: Modifier = Modifier, fast: Boolean = false, repeats: Boolean = false, onHold: (Press, Boolean) -> Unit = { _, _ -> }, onPress: (Press) -> Unit, content: @Composable BoxScope.() -> Unit) {
    val first = rememberStart()
    val hold by rememberUpdatedState(onHold)
    val act by rememberUpdatedState(onPress)
    val held = remember { booleanArrayOf(false, false) }
    Box(modifier.onPreviewKeyEvent { e ->
        val n = e.nativeKeyEvent; val down = n.action == KeyEvent.ACTION_DOWN
        val way = when (n.keyCode) { KeyEvent.KEYCODE_DPAD_LEFT -> Press.LEFT; KeyEvent.KEYCODE_DPAD_RIGHT -> Press.RIGHT; KeyEvent.KEYCODE_DPAD_UP -> Press.UP; KeyEvent.KEYCODE_DPAD_DOWN -> Press.DOWN; KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_BUTTON_A -> Press.OK; else -> return@onPreviewKeyEvent false }
        when {
            way != Press.OK -> { if (down && (n.repeatCount == 0 || repeats)) act(way); if (!down || n.repeatCount == 0) hold(way, down) }
            fast -> if (down && n.repeatCount == 0) act(Press.OK)
            down && n.repeatCount == 0 -> { held[0] = true; held[1] = false }
            down -> if (held[0] && !held[1]) { held[1] = true; act(Press.HOLD) }
            else -> { if (held[0] && !held[1]) act(Press.OK); held[0] = false }
        }
        true
    }.focusRequester(first).semantics { contentDescription = name }.focusable(), content = content)
}

/** Só nos testes: quem joga no lugar da pessoa. Recebe as regras do jogo aberto a cada quadro. */
internal var robot: ((Any) -> Unit)? = null

/**
 * O palco de um jogo de tela cheia: o relógio que anda a cada quadro, a pausa no Voltar e o cenário, ampliado para a TV que
 * houver. As medidas do cenário são sempre 960 por 540.
 * @param playing se há uma partida correndo: só então o Voltar pausa em vez de sair.
 * @param make prepara as figuras, fora da linha principal; o número é a nitidez.
 * @param onAgain larga a partida e começa outra, do zero. O recorde já feito tem de ser anotado antes.
 * @param kept os pontos da partida guardada que acabou de ser aberta: antes de continuar nela, o jogo pergunta. Nulo quando não há nenhuma.
 */
@Composable
internal fun <A : Any> Arena(name: String, playing: Boolean, make: (Float) -> A, onStep: (Float) -> Unit, onPress: (Press) -> Unit, onHold: (Press, Boolean) -> Unit = { _, _ -> }, fast: Boolean = true, onAgain: () -> Unit, kept: Int? = null, draw: DrawScope.(A) -> Unit, over: @Composable BoxScope.() -> Unit) {
    var paused by remember { mutableStateOf(kept != null) }
    val rest = remember { Rest(name.takeIf { kept != null }, kept ?: 0) }
    var frame by remember { mutableIntStateOf(0) }
    val going by rememberUpdatedState(playing); val step by rememberUpdatedState(onStep)
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { if (going) paused = true }
    OnBack(playing && !paused) { rest.again = false; rest.title = null; paused = true }
    LaunchedEffect(Unit) { var last = 0L; while (true) withFrameNanos { now -> val dt = if (last == 0L) 0f else ((now - last) / 1e9f).coerceIn(0f, 0.1f); last = now; if (!paused) { step(dt); frame++ } } }
    Table(name, Modifier.fillMaxSize(), fast = fast, onHold = { p, down -> if (!paused || !down) onHold(p, down) }, onPress = { p -> if (paused) rest.press(p, onAgain) { paused = false } else onPress(p) }) {
        Ltr {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val scale = max(constraints.maxWidth / 960f, constraints.maxHeight / 540f)
                // As figuras não passam da nitidez de 1080 linhas: acima disso ninguém nota, e a memória da TV agradece.
                val art by produceState<A?>(null, scale) { value = withContext(Dispatchers.Default) { make(min(scale, 2f)) } }
                val a = art
                if (a == null) Box(Modifier.fillMaxSize(), Alignment.Center) { Busy(44.dp) }
                else Canvas(Modifier.fillMaxSize()) { frame; scale(scale, scale, Offset.Zero) { translate((size.width / scale - 960f) / 2, (size.height / scale - 540f) / 2) { draw(a) } } }
            }
        }
        if (paused) Slip(Alignment.Center) { rest.Card(onAgain) { paused = false } } else over()
    }
}

/**
 * A pausa de um jogo: continuar, começar outra partida ou sair. As setas e o OK chegam pela mesa do jogo, e não pelo foco comum; por isso a
 * escolha é guardada aqui.
 */
internal class Rest(title: String? = null, private val points: Int = 0) {
    var again by mutableStateOf(false)
    /** O nome do jogo, quando esta não é uma pausa, e sim a pergunta de quem abre um jogo com partida guardada. */
    var title by mutableStateOf(title)

    fun press(p: Press, onAgain: () -> Unit, onGo: () -> Unit) { when (p) { Press.UP -> again = false; Press.DOWN -> again = true; Press.OK -> go(again, onAgain, onGo); else -> Unit } }

    private fun go(anew: Boolean, onAgain: () -> Unit, onGo: () -> Unit) { if (anew) onAgain(); again = false; title = null; onGo() }

    @Composable
    fun Card(onAgain: () -> Unit, onGo: () -> Unit) {
        title?.let { Txt(it, Type.title, lines = 2); Txt(kept(points), Type.text, Fg.c.muted, lines = 4) } ?: Txt(t("Pausado"), Type.hero)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Choice(Ic.play, t("Continuar"), !again) { go(false, onAgain, onGo) }
            Choice(Ic.refresh, t("Começar outra partida"), again) { go(true, onAgain, onGo) }
        }
        Hint(Ic.arrowLeft, t("Voltar sai do jogo"))
    }

    @Composable
    private fun Choice(glyph: Glyph, text: String, on: Boolean, run: () -> Unit) {
        val act by rememberUpdatedState(run)
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(if (on) Fg.c.accent else Color.Transparent).semantics(mergeDescendants = true) { selected = on }.pointerInput(Unit) { detectTapGestures { act() } }.padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Icon(glyph, 20.dp, if (on) Fg.c.onAccent else Fg.c.accent); Txt(text, Type.label, if (on) Fg.c.onAccent else Fg.c.text, lines = 1)
        }
    }
}

/** Um cartão por cima do cenário: o começo, a pausa e o fim. */
@Composable
internal fun BoxScope.Slip(at: Alignment, width: Dp = 380.dp, content: @Composable () -> Unit) = Box(Modifier.align(at).padding(horizontal = if (at == Alignment.Center) 0.dp else 40.dp).width(width)) { Glass(Modifier.fillMaxWidth(), corner = 30.dp) { Column(Modifier.padding(26.dp), Arrangement.spacedBy(13.dp)) { content() } } }

/** O placar do fim: os pontos, o recorde e uma frase. */
@Composable
internal fun Ending(title: String, said: String, score: Int, best: Int, record: Boolean, again: String) {
    Txt(title, Type.label, Fg.c.accent, lines = 1)
    Txt(said, Type.title, lines = 3)
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { Score(t("Pontos"), "$score", Modifier.weight(1f), strong = record); Score(if (record) t("Recorde novo!") else t("Recorde"), "$best", Modifier.weight(1f), strong = record) }
    Hint(Ic.cursorClick, again)
}

/** Frases que não se repetem até acabarem. */
internal class Lines(private val all: List<String>) { private val left = ArrayDeque<String>(); fun next(): String { if (left.isEmpty()) left.addAll(all.shuffled()); return left.removeFirst() } }

/** Quem abre o jogo pode não ser quem o deixou no meio. */
private fun kept(points: Int) = t("Há uma partida guardada, com {0} pontos. Começar outra não apaga o recorde.", points)

/** A mesma pergunta, nos jogos de tabuleiro. Voltar também continua. */
internal fun Modals.resume(title: String, points: Int, onAgain: () -> Unit) = open { close ->
    Sheet(title, kept(points), width = 420.dp, glyph = Ic.game) {
        Line(t("Continuar"), glyph = Ic.play) { close() }
        Line(t("Começar outra partida"), glyph = Ic.refresh) { close(); onAgain() }
    }
}

/** O menu de um jogo, que o OK abre. O som vale para todos. */
internal fun Modals.menu(title: String, text: String? = null, vararg options: Triple<String, Glyph, () -> Unit>) = open { close ->
    Sheet(title, text, width = 420.dp, glyph = Ic.game) {
        options.forEach { (label, glyph, run) -> Line(label, glyph = glyph) { close(); run() } }
        Line(t("Som dos jogos"), glyph = Ic.volume, on = GameBook.sound) { GameBook.sound = !GameBook.sound }
    }
}

/** Um número com o nome embaixo: pontos, recorde. */
@Composable
internal fun Score(label: String, value: String, modifier: Modifier = Modifier, strong: Boolean = false) = Glass(modifier, corner = 22.dp) {
    Column(Modifier.padding(horizontal = 20.dp, vertical = 13.dp)) { Txt(value, Type.hero, if (strong) Fg.c.accent else Fg.c.text, lines = 1); Txt(label, Type.small, Fg.c.muted, lines = 1) }
}

/** Uma linha da legenda: a tecla e o que ela faz. */
@Composable
internal fun Hint(glyph: Glyph, text: String) = Row(horizontalArrangement = Arrangement.spacedBy(11.dp), verticalAlignment = Alignment.CenterVertically) { Icon(glyph, 18.dp, Fg.c.accent); Txt(text, Type.label, Fg.c.muted, lines = 2) }

/** Tabuleiros são iguais em qualquer língua: a esquerda do controle é sempre a esquerda da tela. */
@Composable
internal fun Ltr(content: @Composable () -> Unit) = CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr, content = content)

/** Faíscas, penas e papel picado, soltos pelos jogos. Só gasta quadro enquanto houver algum no ar. */
internal class Bits : Moving {
    val all = ArrayList<Puff>()
    private val beat = mutableIntStateOf(0)
    /** Lido ao desenhar, para a figura se refazer a cada quadro. */
    val now: Int get() = beat.intValue
    fun add(vararg p: Puff) { if (Pulse.pace <= 0f) return; all.addAll(p); Pulse.wake(this) }
    override fun step(dt: Float): Boolean { all.removeAll { !it.step(dt) }; beat.intValue++; return all.isNotEmpty() }
}

/** Papel picado caindo por cima de tudo, a cada vez que [times] muda. */
@Composable
internal fun Confetti(times: Int) {
    val bits = remember { Bits() }
    var seen by remember { mutableStateOf(times) }
    LaunchedEffect(times) {
        if (times == seen) return@LaunchedEffect
        seen = times; val luck = Random(times + 3)
        bits.add(*Array(110) { Puff(luck.nextFloat() * 960f, -20f - luck.nextFloat() * 240f, (luck.nextFloat() - 0.5f) * 120f, 90f + luck.nextFloat() * 120f, FloorArt.INK[it % FloorArt.INK.size], 3.4f + luck.nextFloat() * 1.4f, 4f + luck.nextFloat() * 4f, pull = 60f) })
    }
    Canvas(Modifier.fillMaxSize()) {
        bits.now; val k = size.width / 960f
        scale(k, k, Offset.Zero) { bits.all.forEach { p -> val a = ((p.life - p.age) * 1.6f).coerceIn(0f, 1f); rotate(p.age * 260f + p.turn, Offset(p.x, p.y)) { drawRect(p.color.copy(alpha = a), Offset(p.x - p.size, p.y - p.size / 2), Size(p.size * 2, p.size)) } } }
    }
}

internal val Clear = Color.Transparent
