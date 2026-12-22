package com.fglauncher.app.ui.games

import android.view.KeyEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.fglauncher.app.core.t
import com.fglauncher.app.games.GameBook
import com.fglauncher.app.games.Speaker
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.kit.Glass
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
 */
@Composable
internal fun Table(name: String, modifier: Modifier = Modifier, fast: Boolean = false, repeats: Boolean = false, onPress: (Press) -> Unit, content: @Composable BoxScope.() -> Unit) {
    val first = rememberStart()
    val act by rememberUpdatedState(onPress)
    val held = remember { booleanArrayOf(false, false) }
    Box(modifier.onPreviewKeyEvent { e ->
        val n = e.nativeKeyEvent; val down = n.action == KeyEvent.ACTION_DOWN
        val way = when (n.keyCode) { KeyEvent.KEYCODE_DPAD_LEFT -> Press.LEFT; KeyEvent.KEYCODE_DPAD_RIGHT -> Press.RIGHT; KeyEvent.KEYCODE_DPAD_UP -> Press.UP; KeyEvent.KEYCODE_DPAD_DOWN -> Press.DOWN; KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_BUTTON_A -> Press.OK; else -> return@onPreviewKeyEvent false }
        when {
            way != Press.OK -> if (down && (n.repeatCount == 0 || repeats)) act(way)
            fast -> if (down && n.repeatCount == 0) act(Press.OK)
            down && n.repeatCount == 0 -> { held[0] = true; held[1] = false }
            down -> if (held[0] && !held[1]) { held[1] = true; act(Press.HOLD) }
            else -> { if (held[0] && !held[1]) act(Press.OK); held[0] = false }
        }
        true
    }.focusRequester(first).semantics { contentDescription = name }.focusable(), content = content)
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
