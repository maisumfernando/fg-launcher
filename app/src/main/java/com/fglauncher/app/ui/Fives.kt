package com.fglauncher.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.fglauncher.app.Hub
import com.fglauncher.app.core.Arm
import com.fglauncher.app.core.Five
import com.fglauncher.app.core.I18n
import com.fglauncher.app.core.t
import com.fglauncher.app.system.Actions
import com.fglauncher.app.system.HelperService
import com.fglauncher.app.system.LiveFive
import com.fglauncher.app.system.Overs
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.FgTheme
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.kit.Glass
import com.fglauncher.app.ui.kit.Glyph
import com.fglauncher.app.ui.kit.HaloHost
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Icon
import com.fglauncher.app.ui.kit.Mola
import com.fglauncher.app.ui.kit.Txt
import com.fglauncher.app.ui.kit.keepFocus
import com.fglauncher.app.ui.kit.rememberTouch
import com.fglauncher.app.ui.kit.tv
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Tema, idioma e realce para o que aparece por cima dos outros aplicativos. */
@Composable
private fun Floating(hub: Hub, content: @Composable () -> Unit) {
    val conf by hub.store.config.collectAsState()
    FgTheme(conf) { CompositionLocalProvider(LocalLayoutDirection provides if (I18n.rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) { HaloHost { content() } } }
}

/** O desenho de uma ação: o ícone do aplicativo, quando é um; senão, o símbolo dela. */
@Composable
fun ActionIcon(hub: Hub, id: String, size: Dp, tint: Color = Fg.c.accent, heat: Mola? = null, hot: Color = tint) {
    val pkg = id.takeIf { it.startsWith("app:") }?.removePrefix("app:")
    val icon = pkg?.let { rememberArt(hub, it)?.icon }
    if (icon != null) Image(remember(icon) { icon.asImageBitmap() }, null, Modifier.size(size).clip(RoundedCornerShape(size * 0.24f)))
    else Icon(Actions.info(hub, id).glyph, size * 0.86f, tint, heat = heat, hot = hot)
}

private val WIDE = 178.dp
private val MIDDLE = 122.dp
private val TALL = 76.dp
private val GAP = 8.dp
private val AIR = 48.dp
/** O tamanho da janela vai escrito: sem ele, o Android a corta na largura de um diálogo. */
val FIVE_WIDTH = WIDE * 2 + MIDDLE + GAP * 2 + AIR * 2
val FIVE_HEIGHT = TALL * 3 + GAP * 2 + AIR * 2

/** A direção de cada lado a partir do meio, para o painel se abrir de dentro para fora. */
private fun Arm.way(): Pair<Int, Int> = when (this) { Arm.UP -> 0 to -1; Arm.DOWN -> 0 to 1; Arm.LEFT -> -1 to 0; Arm.RIGHT -> 1 to 0; Arm.CENTER -> 0 to 0 }
private fun Arm.arrow(): Glyph? = when (this) { Arm.UP -> Ic.up; Arm.DOWN -> Ic.down; Arm.LEFT -> Ic.left; Arm.RIGHT -> Ic.right; Arm.CENTER -> null }

fun Arm.title(): String = when (this) { Arm.UP -> t("Seta para cima"); Arm.DOWN -> t("Seta para baixo"); Arm.LEFT -> t("Seta para a esquerda"); Arm.RIGHT -> t("Seta para a direita"); Arm.CENTER -> "OK" }

/** A cruz: cada lado fica onde está a seta que o aciona. Esquerda é esquerda em qualquer idioma. */
@Composable
fun FiveCross(modifier: Modifier = Modifier, tile: @Composable (Arm, Modifier) -> Unit) = CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
    Column(modifier, Arrangement.spacedBy(GAP), Alignment.CenterHorizontally) {
        tile(Arm.UP, Modifier.size(WIDE, TALL))
        Row(horizontalArrangement = Arrangement.spacedBy(GAP)) { tile(Arm.LEFT, Modifier.size(WIDE, TALL)); tile(Arm.CENTER, Modifier.size(MIDDLE, TALL)); tile(Arm.RIGHT, Modifier.size(WIDE, TALL)) }
        tile(Arm.DOWN, Modifier.size(WIDE, TALL))
    }
}

/** O miolo de um lado: a seta na borda, o ícone e o nome. */
@Composable
fun FiveFace(hub: Hub, arm: Arm, id: String, heat: Mola, empty: String? = null) {
    val c = Fg.c
    val hot = c.onAccent
    val info = if (id.isEmpty()) null else Actions.info(hub, id)
    Box(Modifier.size(if (arm == Arm.CENTER) MIDDLE else WIDE, TALL)) {
        arm.arrow()?.let { a ->
            Icon(a, 11.dp, c.muted, true, Modifier.align(when (arm) { Arm.UP -> Alignment.TopCenter; Arm.DOWN -> Alignment.BottomCenter; Arm.LEFT -> Alignment.CenterStart; else -> Alignment.CenterEnd }).padding(6.dp), heat = heat, hot = hot.copy(alpha = 0.7f))
        }
        if (arm == Arm.CENTER) Column(Modifier.align(Alignment.Center).padding(horizontal = 14.dp), Arrangement.spacedBy(5.dp), Alignment.CenterHorizontally) {
            if (info != null) ActionIcon(hub, id, 28.dp, c.accent, heat, hot) else if (empty != null) Icon(Ic.plus, 20.dp, c.muted, heat = heat, hot = hot)
            if (info != null || empty != null) Txt(info?.title ?: empty.orEmpty(), Type.small, if (info != null) c.text else c.muted, lines = 1, align = TextAlign.Center, heat = heat, hot = hot)
        } else Row(Modifier.align(Alignment.Center).padding(start = if (arm == Arm.LEFT) 25.dp else 14.dp, end = if (arm == Arm.RIGHT) 25.dp else 14.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            if (info != null) ActionIcon(hub, id, 34.dp, c.accent, heat, hot) else if (empty != null) Icon(Ic.plus, 20.dp, c.muted, heat = heat, hot = hot)
            if (info != null || empty != null) Txt(info?.title ?: empty.orEmpty(), Type.small.copy(fontSize = Type.small.fontSize * 1.06f), if (info != null) c.text else c.muted, lines = 2, heat = heat, hot = hot)
        }
    }
}

/**
 * O painel por cima do aplicativo aberto. As setas e o OK acionam direto, sem passear pelos itens.
 * @param close preenchido quando ele aparece dentro do launcher, sem janela própria: aí é ele mesmo que ouve as teclas.
 */
@Composable
fun FivePanel(hub: Hub, live: LiveFive, close: (() -> Unit)? = null) = Floating(hub) {
    val k = remember { Mola(0f, 640f, 0.76f) }
    val own = remember { FocusRequester() }
    LaunchedEffect(Unit) { k.to(1f); if (close != null) repeat(20) { if (runCatching { own.requestFocus() }.isSuccess) return@LaunchedEffect; delay(24) } }
    val deep = Color.Black
    val five = live.five
    Box(
        (if (close == null) Modifier else Modifier.onPreviewKeyEvent { e -> val n = e.nativeKeyEvent; val a = Overs.arm(n.keyCode) ?: return@onPreviewKeyEvent false; if (n.action == android.view.KeyEvent.ACTION_DOWN && n.repeatCount == 0) Overs.use(live, a, close); true }.focusRequester(own).focusable())
            // Uma sombra larga e macia, em elipse: some antes da borda da janela e separa o painel de uma cena clara.
            .drawBehind {
                val a = k.value.coerceIn(0f, 1f); val r = size.width / 2
                scale(1f, size.height / size.width) { drawCircle(Brush.radialGradient(0f to deep.copy(alpha = 0.6f * a), 0.58f to deep.copy(alpha = 0.34f * a), 0.8f to deep.copy(alpha = 0.1f * a), 1f to Color.Transparent, center = center, radius = r), r) }
            }
            .size(FIVE_WIDTH, FIVE_HEIGHT),
        Alignment.Center,
    ) {
        FiveCross { arm, size ->
            val heat = remember { Mola(0f, 2200f) }
            LaunchedEffect(live.hit, live.hits) { heat.to(if (live.hit == arm) 1f else 0f) }
            val (x, y) = arm.way()
            val id = five.at(arm)
            val c = Fg.c
            val round = if (arm == Arm.CENTER) TALL / 2 else 22.dp
            val title = if (id.isEmpty()) "" else Actions.info(hub, id).title
            Box(size.graphicsLayer {
                val v = k.value; val s = (0.72f + 0.28f * v) * (1f + 0.05f * heat.value); scaleX = s; scaleY = s
                translationX = -x * (1 - v) * 64.dp.toPx(); translationY = -y * (1 - v) * 44.dp.toPx()
                alpha = v.coerceIn(0f, 1f) * if (id.isEmpty()) 0.42f else 1f
            }.clip(RoundedCornerShape(round)).drawBehind { drawRect(lerp(c.surface.copy(alpha = 0.965f), c.accent, heat.value.coerceIn(0f, 1f))) }
                .semantics { contentDescription = title; onClick { Overs.use(live, arm, close ?: Overs::closeFive); true } }
                .pointerInput(arm) { detectTapGestures { Overs.use(live, arm, close ?: Overs::closeFive) } }) { FiveFace(hub, arm, id, heat) }
        }
    }
}

/** A mesma cruz, para montar o painel nos ajustes: aqui as setas passeiam e o OK escolhe. */
@Composable
fun FiveEditor(hub: Hub, five: Five, first: FocusRequester? = null, onClear: (Arm) -> Unit, onPick: (Arm) -> Unit) = FiveCross { arm, size ->
    val touch = rememberTouch()
    val c = Fg.c
    val id = five.at(arm)
    val round = if (arm == Arm.CENTER) TALL / 2 else 22.dp
    val say = arm.title() + ": " + if (id.isEmpty()) t("Vazio") else Actions.info(hub, id).title
    Box(size.graphicsLayer { val s = 1f - 0.03f * touch.push.value; scaleX = s; scaleY = s }.clip(RoundedCornerShape(round)).drawBehind { val a = 1f - touch.heat.value.coerceIn(0f, 1f); if (a > 0.004f) drawRect(c.raised.copy(alpha = (if (id.isEmpty()) 0.4f else 0.86f) * a)) }
        .tv(touch, round, fill = true, requester = if (arm == Arm.UP) first else null, onLong = { onClear(arm) }) { onPick(arm) }.semantics { contentDescription = say }) { FiveFace(hub, arm, id, touch.heat, t("Escolher")) }
}

/** Os últimos aplicativos abertos e os favoritos, numa fileira por cima do que estiver na tela. */
@Composable
fun AppStrip(hub: Hub, onClose: () -> Unit) = Floating(hub) {
    val conf = Fg.conf
    val first = remember { FocusRequester() }
    val y = remember { Mola(1f, 560f, 0.9f) }
    // A lista é a do instante em que a barra abriu: ela não pode mudar de lugar debaixo do dedo.
    val (recent, rest) = remember {
        val front = HelperService.instance?.front
        val r = hub.apps.recents(conf).filter { it != front && it !in conf.hidden }.take(4)
        r to conf.favoriteApps.filter { it !in r && it != front }.take(14)
    }
    LaunchedEffect(Unit) { y.to(0f); repeat(24) { if (runCatching { first.requestFocus() }.isSuccess) return@LaunchedEffect; delay(24) } }
    Box(Modifier.fillMaxWidth().graphicsLayer { translationY = y.value * size.height }.drawBehind { drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f)))) }.padding(start = 40.dp, end = 40.dp, top = 40.dp, bottom = 26.dp), Alignment.BottomCenter) {
        Glass(corner = 28.dp) {
            Column(Modifier.padding(vertical = 14.dp)) {
                LazyRow(Modifier.keepFocus(), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    fun open(p: String) { onClose(); Actions.run(hub, "app:$p") }
                    fun stop(p: String) { onClose(); hub.scope.launch { hub.apps.stop(p); hub.toast(t("{0} foi encerrado", hub.apps.labelOf(p))) } }
                    itemsIndexed(recent, key = { _, p -> "r$p" }) { i, p -> AppCard(hub, p, width = 116.dp, requester = if (i == 0) first else null, onLong = { stop(p) }) { open(p) } }
                    if (recent.isNotEmpty() && rest.isNotEmpty()) item { Box(Modifier.width(2.dp).height(46.dp).background(Fg.c.line, RoundedCornerShape(1.dp))) }
                    itemsIndexed(rest, key = { _, p -> "f$p" }) { i, p -> AppCard(hub, p, width = 116.dp, requester = if (i == 0 && recent.isEmpty()) first else null, onLong = { stop(p) }) { open(p) } }
                }
                Txt(if (recent.isEmpty() && rest.isEmpty()) t("Ponha aplicativos nos favoritos para eles aparecerem aqui") else t("OK abre. Segurar OK encerra o aplicativo. Voltar fecha a barra."), Type.small, Fg.c.muted, Modifier.padding(horizontal = 24.dp))
            }
        }
    }
}
