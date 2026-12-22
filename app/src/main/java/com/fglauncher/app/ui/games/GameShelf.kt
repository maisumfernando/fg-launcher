package com.fglauncher.app.ui.games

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
import com.fglauncher.app.ui.kit.Txt
import com.fglauncher.app.ui.kit.ease
import com.fglauncher.app.ui.kit.keepFocus
import com.fglauncher.app.ui.kit.rememberTouch
import com.fglauncher.app.ui.kit.tv
import com.fglauncher.app.ui.tools.rememberStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Os jogos da casa: funcionam sem internet, sem anúncio e só com as setas e o OK. */
internal class Game(val id: String, val title: String, val note: String)

internal val GAMES = listOf(
    Game(GameBook.TWENTY, "2048", k("Junte os iguais e dobre os números")),
    Game(GameBook.FLIGHT, k("Voo do tucano"), k("Desvie dos buritis, junte pequis e ganhe chapéus")),
    Game(GameBook.FLOOR, k("Ladrilhos"), k("Encaixe as peças e complete fileiras, sem pressa")),
)

/** A vitrine dos jogos. [last] é o último que se abriu: a volta cai nele. */
@Composable
internal fun GameShelf(last: String, onOpen: (String) -> Unit) {
    val context = LocalContext.current
    remember { GameBook.open(context) }
    val first = rememberStart()
    Row(Modifier.fillMaxWidth().padding(top = 8.dp, start = 4.dp, end = 4.dp).keepFocus(), Arrangement.spacedBy(20.dp)) {
        GAMES.forEachIndexed { i, g -> GameCard(g, Modifier.weight(1f), if (g.id == last || i == 0 && GAMES.none { it.id == last }) first else null) { onOpen(g.id) } }
    }
}

@Composable
private fun GameCard(g: Game, modifier: Modifier, requester: FocusRequester?, onClick: () -> Unit) {
    val touch = rememberTouch(); val c = Fg.c
    Column(modifier.graphicsLayer { val s = 1f - 0.03f * touch.push.value; scaleX = s; scaleY = s }.tv(touch, 26.dp, requester = requester, onClick = onClick).clip(RoundedCornerShape(26.dp)).background(c.surface)) {
        Box(Modifier.fillMaxWidth().height(188.dp)) {
            when (g.id) { GameBook.TWENTY -> Digits(); GameBook.FLIGHT -> Poster { glimpse() }; else -> Poster { corner() } }
        }
        Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp).height(94.dp), Arrangement.spacedBy(4.dp)) {
            Txt(t(g.title), Type.title, lines = 1)
            Txt(t(g.note), Type.small, c.muted, lines = 2)
            GameBook.number(g.id).let { if (it > 0) Txt(t("Seu recorde: {0}", it), Type.small, c.accent, Modifier.padding(top = 3.dp), lines = 1) }
        }
    }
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
        Box(Modifier.fillMaxSize().clearAndSetSemantics { }.background(Brush.linearGradient(listOf(mix(c.surface, c.accent, 0.20f), mix(c.surface, c.second, 0.16f)))), Alignment.Center) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(Triple("2", Color(0xFFE8B36B), -7f), Triple("0", Color(0xFFE58A5B), 5f), Triple("4", Color(0xFF7CB98A), -4f), Triple("8", Color(0xFF7FA6DA), 8f)).forEachIndexed { i, (d, tone, tilt) ->
                    Box(Modifier.graphicsLayer { rotationZ = tilt; translationY = (if (i % 2 == 0) -9f else 9f).dp.toPx() }.size(57.dp).background(Brush.verticalGradient(listOf(mix(tone, Color.White, 0.18f), tone)), RoundedCornerShape(13.dp)), Alignment.Center) { Txt(d, Type.hero, Color(0xFF1C130C), lines = 1) }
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

/** Um canto do piso, com uma peça a caminho. */
internal fun DrawScope.corner() {
    val u = size.width / 280f; val s = 47f
    drawRect(Color(0xFF57504A))
    scale(u, u, Offset.Zero) {
        with(FloorArt.Companion) {
            for ((x, y, c) in listOf(Triple(0, 3, 1), Triple(1, 3, 1), Triple(2, 3, 3), Triple(3, 3, 4), Triple(4, 3, 4), Triple(5, 3, 2), Triple(0, 2, 5), Triple(1, 2, 1), Triple(2, 2, 3), Triple(5, 2, 2), Triple(0, 1, 5))) translate(x * s, y * s - 4f) { tile(c, s) }
            for (y in 0..3) for (x in 0..5) drawRoundRect(Color.Black.copy(alpha = 0.10f), Offset(x * s + 2, y * s - 2f), Size(s - 4, s - 4), CornerRadius(4f))
            rotate(-8f, Offset(190f, 66f)) { for ((x, y) in Piece(7, 0, 4).cells) { drawRoundRect(Color.Black.copy(alpha = 0.30f), Offset(126f + x * s, 34f + y * s), Size(s, s), CornerRadius(5f)); translate(130f + x * s, 22f + y * s) { tile(4, s) } } }
        }
    }
}
