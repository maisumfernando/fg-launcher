package com.fglauncher.app.ui.games

import com.fglauncher.app.ui.kit.Icon
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Glyph
import com.fglauncher.app.core.Config
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.fglauncher.app.core.k
import com.fglauncher.app.core.t
import com.fglauncher.app.games.GameBook
import com.fglauncher.app.games.Piece
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.kit.LocalModals
import com.fglauncher.app.ui.kit.Txt
import com.fglauncher.app.ui.kit.body
import com.fglauncher.app.ui.kit.confirm
import com.fglauncher.app.ui.kit.edge
import com.fglauncher.app.ui.kit.ease
import com.fglauncher.app.ui.kit.keepFocus
import com.fglauncher.app.ui.kit.rememberTouch
import com.fglauncher.app.ui.kit.tv
import com.fglauncher.app.ui.tools.rememberStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Os jogos da casa: funcionam sem internet, sem anúncio e só com as setas e o OK. */
internal class Game(val id: String, val title: String, val note: String, val glyph: Glyph, val tone: Long)

internal val GAMES = listOf(
    Game(GameBook.FLIGHT, k("Voo do tucano"), k("Desvie dos buritis, junte pequis e ganhe chapéus"), Ic.leaf, 0xFF3F8A5F),
    Game(GameBook.TWENTY, "2048", k("Junte os iguais e dobre os números"), Ic.grid, 0xFFB5733A),
    Game(GameBook.FAIR, k("Feira de frutas"), k("Duas iguais viram uma maior. Não deixe transbordar"), Ic.orange, 0xFFD0682A),
    Game(GameBook.CROSS, k("Travessia do tatu"), k("Estrada, rio e trilho, um pulo de cada vez"), Ic.paw, 0xFF6E8F3A),
    Game(GameBook.CAKE, k("Bolo nas alturas"), k("Solte cada camada na hora certa e suba até o espaço"), Ic.cake, 0xFFC25580),
    Game(GameBook.TRAIN, k("Trem comprido"), k("Busque os passageiros e cuidado com o último vagão"), Ic.train, 0xFF4B6FB0),
    Game(GameBook.FLOOR, k("Gelatinas"), k("Encaixe as peças e complete fileiras, sem pressa"), Ic.apps, 0xFF8A5AA8),
)

@Composable
internal fun GameCard(g: Game, requester: FocusRequester?, onLong: () -> Unit, onClick: () -> Unit) {
    val context = LocalContext.current
    remember { GameBook.open(context) }
    val touch = rememberTouch(); val c = Fg.c
    Column(Modifier.fillMaxWidth().graphicsLayer { val s = 1f - 0.03f * touch.push.value; scaleX = s; scaleY = s }.tv(touch, 22.dp, requester = requester, onLong = onLong, onClick = onClick).clip(RoundedCornerShape(22.dp)).background(c.surface)) {
        Box(Modifier.fillMaxWidth().height(122.dp)) {
            GameCover(g.id)
            if (Config.TOOL + g.id in Fg.conf.favorites) Box(Modifier.align(Alignment.TopEnd).padding(8.dp).size(24.dp).background(Color.Black.copy(alpha = 0.45f), CircleShape), Alignment.Center) { Icon(Ic.star, 13.dp, Color.White, true) }
        }
        Column(Modifier.padding(horizontal = 15.dp, vertical = 10.dp).height(58.dp), Arrangement.spacedBy(2.dp)) {
            Txt(t(g.title), Type.label, lines = 1, slide = touch.rested)
            val best = GameBook.number(g.id)
            Txt(if (best > 0) t("Seu recorde: {0}", best) else t(g.note), Type.small, if (best > 0) c.accent else c.muted, lines = 2)
        }
    }
}

/** O último lugar da estante: os recordes de todos os jogos voltam a zero, depois de uma pergunta. */
@Composable
internal fun RecordsCard() {
    val modals = LocalModals.current; val touch = rememberTouch(); val c = Fg.c
    Column(Modifier.fillMaxWidth().height(200.dp).edge(22.dp, touch.heat).body(touch, 22.dp, c.surface, sink = 0.03f).tv(touch, 22.dp, fill = true, onClick = {
        modals.confirm(t("Zerar os recordes"), t("Os recordes de todos os jogos voltam a zero. As partidas guardadas e tudo o que você já liberou continuam."), t("Zerar"), danger = true) { GameBook.forget(GAMES.map { it.id }) }
    }).padding(horizontal = 18.dp, vertical = 18.dp), Arrangement.spacedBy(10.dp)) {
        Icon(Ic.trophy, 30.dp, c.muted, heat = touch.heat, hot = c.onAccent)
        Txt(t("Zerar os recordes"), Type.label, lines = 2, heat = touch.heat, hot = c.onAccent)
        Txt(t("As partidas guardadas continuam"), Type.small, c.muted, lines = 3, heat = touch.heat, hot = c.onAccentSoft)
    }
}

/** A capa de um jogo, no tamanho que houver: na vitrine ou entre os aplicativos da tela inicial. */
@Composable
internal fun GameCover(id: String) = when (id) {
    GameBook.TWENTY -> Digits()
    GameBook.FLIGHT -> Poster { glimpse() }
    GameBook.FLOOR -> Poster { corner() }
    GameBook.CAKE -> Poster { slice() }
    GameBook.CROSS -> Poster { crossing() }
    GameBook.FAIR -> Poster { stall() }
    else -> Poster { bend() }
}

/** Um desenho cheio de detalhes, feito uma vez só e fora da linha principal: a vitrine abre na hora, e ele aparece em seguida. */
@Composable
private fun Poster(draw: DrawScope.() -> Unit) {
    var size by remember { mutableStateOf(IntSize.Zero) }
    val image by produceState<ImageBitmap?>(null, size) {
        if (size.width > 0) value = withContext(Dispatchers.Default) {
            ImageBitmap(size.width, size.height).also { b -> CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(b), Size(size.width.toFloat(), size.height.toFloat()), draw) }
        }
    }
    val shown = ease(if (image != null) 1f else 0f)
    Canvas(Modifier.fillMaxSize().onSizeChanged { size = it }) { image?.let { drawImage(it, alpha = shown.coerceIn(0f, 1f)) } }
}

/** Quatro peças do 2048, um pouco tortas, como quem as largou na mesa. */
@Composable
private fun Digits() {
    val c = Fg.c
    Ltr {
        BoxWithConstraints(Modifier.fillMaxSize().clearAndSetSemantics { }.background(Brush.linearGradient(listOf(mix(c.surface, c.accent, 0.20f), mix(c.surface, c.second, 0.16f)))), Alignment.Center) {
            val u = minOf(maxWidth / 280f, maxHeight / 100f)
            Row(horizontalArrangement = Arrangement.spacedBy(u * 8f)) {
                listOf(Triple("2", Color(0xFFE8B36B), -7f), Triple("0", Color(0xFFE58A5B), 5f), Triple("4", Color(0xFF7CB98A), -4f), Triple("8", Color(0xFF7FA6DA), 8f)).forEachIndexed { i, (d, tone, tilt) ->
                    Box(Modifier.graphicsLayer { rotationZ = tilt; translationY = (u * (if (i % 2 == 0) -9f else 9f)).toPx() }.size(u * 57f).background(Brush.verticalGradient(listOf(mix(tone, Color.White, 0.18f), tone)), RoundedCornerShape(u * 13f)), Alignment.Center) { Txt(d, Type.hero.copy(fontSize = Type.hero.fontSize * u.value, lineHeight = Type.hero.lineHeight * u.value), Color(0xFF1C130C), lines = 1) }
                }
            }
        }
    }
}

/** Um pedaço do cerrado com o tucano no ar. */
internal fun DrawScope.glimpse() {
    drawRect(Brush.verticalGradient(listOf(Color(0xFF4A78C2), Color(0xFFFFC98A), Color(0xFFFFE3B8))))
    val u = size.width / 280f
    scale(u, u, Offset.Zero) {
        val h = size.height / u
        drawCircle(Color(0x55FFF3C4), 46f, Offset(222f, 62f)); drawCircle(Color(0xFFFFF0B8), 25f, Offset(222f, 62f))
        drawPath(Path().apply { moveTo(-4f, h); lineTo(-4f, h - 52f); lineTo(30f, h - 56f); lineTo(44f, h - 92f); lineTo(132f, h - 94f); lineTo(146f, h - 54f); lineTo(196f, h - 46f); lineTo(212f, h - 70f); lineTo(284f, h - 72f); lineTo(284f, h); close() }, Color(0xFF9A6A6E))
        drawPath(Path().apply { moveTo(-4f, h); lineTo(-4f, h - 30f); cubicTo(70f, h - 46f, 150f, h - 14f, 284f, h - 34f); lineTo(284f, h); close() }, Color(0xFF5E6B3C))
        translate(108f, 82f) { rotate(-9f, Offset.Zero) { scale(1.72f, 1.72f, Offset.Zero) { with(SkyArt(1f)) { toucan(0.05f, 1) } } } }
    }
}

/** Um canto da bandeja, com uma gelatina a caminho. */
internal fun DrawScope.corner() {
    val u = size.width / 280f; val s = 47f; val art = FloorArt(s, u)
    drawRect(Brush.verticalGradient(listOf(Color(0xFF3F3950), Color(0xFF262233))))
    scale(u, u, Offset.Zero) { with(art) {
        for (y in 0..2) for (x in 0..5) drawRoundRect(Color(0xFF453E5A), Offset(x * s + 2f, y * s - 14f), Size(s - 4, s - 4), CornerRadius(12f))
        piece(Piece(6, 0, 1), -4f, 32f); piece(Piece(7, 3, 5), 184f, -16f); piece(Piece(2, 0, 3), 43f, 80f + 0f); piece(Piece(1, 0, 2), 184f, 80f)
        rotate(-9f, Offset(140f, 44f)) { val p = Piece(3, 1, 4); for ((x, y) in p.cells) drawRoundRect(Color.Black.copy(alpha = 0.32f), Offset(88f + x * s, 8f + y * s), Size(s, s), CornerRadius(13f)); piece(p, 92f, -2f) }
    } }
}
