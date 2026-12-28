package com.fglauncher.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.fglauncher.app.Hub
import com.fglauncher.app.camera.Mood
import com.fglauncher.app.camera.Previews
import com.fglauncher.app.core.Camera
import com.fglauncher.app.core.CardShape
import com.fglauncher.app.core.Config
import com.fglauncher.app.core.I18n
import com.fglauncher.app.core.Lens
import com.fglauncher.app.core.t
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.kit.Button
import com.fglauncher.app.ui.kit.Empty
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Icon
import com.fglauncher.app.ui.kit.Line
import com.fglauncher.app.ui.kit.LocalModals
import com.fglauncher.app.ui.kit.Modals
import com.fglauncher.app.ui.kit.Sheet
import com.fglauncher.app.ui.kit.Txt
import com.fglauncher.app.ui.kit.pick
import com.fglauncher.app.ui.kit.rememberTouch
import com.fglauncher.app.ui.kit.type
import com.fglauncher.app.ui.settings.Tall
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import kotlin.math.roundToInt

/** Altura do cartão de um aplicativo: na fileira de favoritos, a câmera tem a mesma. */
@Composable
fun cardHeight(): Dp = cardWidth() * (if (Fg.conf.cardShape == CardShape.BANNER) 0.5625f else 1f)

/**
 * Uma câmera na tela inicial. Mostra a imagem ao vivo ou, com a prévia desligada, a última vista, sempre com a hora dela: numa
 * câmera de segurança, uma foto antiga não pode passar por imagem de agora. OK abre em tela cheia.
 */
@Composable
fun CameraCard(hub: Hub, cam: Camera, modifier: Modifier = Modifier, height: Dp = cardHeight(), requester: FocusRequester? = null, moving: Boolean = false, onFocus: (() -> Unit)? = null, onLong: (() -> Unit)? = null, onClick: () -> Unit) {
    val touch = rememberTouch()
    val p = remember(cam.id) { hub.previews.of(cam.id) }
    val spot = remember(cam.id) { Previews.Spot(cam.id) }
    val conf = Fg.conf
    DisposableEffect(spot) { hub.previews.add(spot); onDispose { hub.previews.drop(spot) } }
    LaunchedEffect(touch.rested) { if (spot.focused != touch.rested) { spot.focused = touch.rested; hub.previews.moved() } }
    val width = height * 16 / 9
    val mood = p.mood
    val state = when (mood) { Mood.LIVE -> t("Ao vivo"); Mood.AWAY -> t("Sem resposta"); Mood.LOCKED -> t("Senha recusada"); Mood.BLIND -> t("Sem imagem"); else -> null }
    Column(modifier.width(width), Arrangement.spacedBy(9.dp), Alignment.CenterHorizontally) {
        CardFrame(
            touch, Modifier.semantics { contentDescription = listOfNotNull(cam.name, state).joinToString(", ") }.size(width, height).onGloballyPositioned { c ->
                val r = c.boundsInWindow(); spot.box = r
                val seen = r.width > c.size.width * 0.35f && r.height > c.size.height * 0.35f
                val rank = r.top * 8 + r.left
                if (seen != spot.seen || seen && (rank != spot.rank || c.size.width != spot.wide)) { spot.seen = seen; spot.rank = rank; spot.wide = c.size.width; hub.previews.moved() }
            },
            conf.corner.dp, requester, moving, onLong, onFocus, onClick,
        ) {
            val whole = cam.dual && cam.lens == Lens.BOTH
            // Lê a imagem só ao pintar: a cada quadro, nada além deste retângulo é refeito.
            Spacer(Modifier.fillMaxSize().background(Color.Black).drawBehind { p.tick.intValue; p.front?.let { picture(it, whole, if (mood.trouble) 0.4f else 1f) } })
            if (mood.trouble || !p.any) Column(Modifier.align(Alignment.Center).padding(horizontal = 8.dp).padding(top = if (p.any) 12.dp else 0.dp), Arrangement.spacedBy(3.dp), Alignment.CenterHorizontally) {
                Icon(when (mood) { Mood.AWAY -> Ic.wifiOff; Mood.LOCKED -> Ic.key; else -> Ic.camera }, if (state == null || !mood.trouble) 28.dp else 19.dp, Color.White.copy(alpha = 0.85f))
                if (mood.trouble) Txt(state.orEmpty(), Type.small, Color.White, lines = 2, align = TextAlign.Center)
            }
            if (p.any) Stamp(p.seen, mood, Modifier.align(Alignment.TopStart))
            else if (mood == Mood.WAKING) { var late by remember { mutableStateOf(false) }; LaunchedEffect(Unit) { delay(2_500); late = true }; if (late) Tag(t("Conectando…"), null, Modifier.align(Alignment.TopStart)) }
            if (!conf.showLabels) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f)))).padding(start = 8.dp, end = 8.dp, top = 12.dp, bottom = 5.dp)) { Txt(cam.name, Type.small, Color.White, lines = 1, slide = touch.rested) }
        }
        if (conf.showLabels) CardLabel(cam.name, touch)
    }
}

/** "Ao vivo", ou a hora da imagem. */
@Composable
private fun Stamp(seen: Long, mood: Mood, modifier: Modifier) {
    if (mood == Mood.LIVE) return Tag(t("Ao vivo"), LIVE, modifier)
    val h24 = Fg.conf.clock24; val locale = I18n.locale
    val text = remember(seen, mood == Mood.SLOW, h24, locale) { stamp(seen, System.currentTimeMillis(), h24, mood == Mood.SLOW) }
    if (seen > 0) Tag(text, null, modifier)
}

/** A hora de hoje, ou o dia. Com [exact], também os segundos: é o que mostra que a imagem se renova. */
internal fun stamp(at: Long, now: Long, h24: Boolean, exact: Boolean, locale: java.util.Locale = I18n.locale): String {
    val a = Calendar.getInstance().apply { timeInMillis = at }; val b = Calendar.getInstance().apply { timeInMillis = now }
    val today = a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
    val clock = if (h24) (if (exact) "HH:mm:ss" else "HH:mm") else if (exact) "h:mm:ss" else "h:mm a"
    return if (today) SimpleDateFormat(clock, locale).format(Date(at)) else java.text.DateFormat.getDateInstance(java.text.DateFormat.SHORT, locale).format(Date(at))
}

private val LIVE = Color(0xFFFF4D4D)

@Composable
private fun Tag(text: String, dot: Color?, modifier: Modifier) = Row(modifier.padding(5.dp).background(Color.Black.copy(alpha = 0.58f), CircleShape).padding(horizontal = 7.dp, vertical = 1.dp), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) {
    if (dot != null) Box(Modifier.size(6.dp).background(dot, CircleShape))
    Txt(text, Type.small.copy(fontSize = Type.small.fontSize * 0.84f), Color.White, lines = 1)
}

/** Preenche o cartão com a imagem, ou a mostra inteira quando ela traz as duas lentes, uma sobre a outra. */
internal fun DrawScope.picture(b: ImageBitmap, whole: Boolean, light: Float = 1f) {
    val k = if (whole) minOf(size.width / b.width, size.height / b.height) else maxOf(size.width / b.width, size.height / b.height)
    val w = b.width * k; val h = b.height * k
    if (whole) drawImage(b, dstOffset = IntOffset(((size.width - w) / 2).roundToInt(), ((size.height - h) / 2).roundToInt()), dstSize = IntSize(w.roundToInt(), h.roundToInt()), alpha = light)
    else {
        val sw = (size.width / k).roundToInt().coerceIn(1, b.width); val sh = (size.height / k).roundToInt().coerceIn(1, b.height)
        drawImage(b, IntOffset((b.width - sw) / 2, (b.height - sh) / 2), IntSize(sw, sh), dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()), alpha = light)
    }
}

// ---- Nome e favoritos ----

/** Um nome para a câmera: os lugares de sempre num toque, ou qualquer outro pelo teclado. */
fun nameCamera(hub: Hub, modals: Modals, cam: Camera, title: String = t("Mudar o nome")) {
    fun save(n: String) { if (n.isNotEmpty()) hub.store.edit { s -> s.copy(cameras = s.cameras.map { if (it.id == cam.id) it.copy(name = n) else it }) } }
    val taken = hub.store.now.cameras.filter { it.id != cam.id }.map { it.name }.toSet()
    val places = listOf(t("Portão"), t("Garagem"), t("Quintal"), t("Porta da frente"), t("Sala"), t("Cozinha"), t("Quarto"), t("Corredor"), t("Varanda"), t("Rua")).filter { it !in taken && it != cam.name }
    modals.pick(title, listOf("=" to cam.name, "+" to t("Escrever outro nome")) + places.map { it to it }, "=", mapOf("+" to t("Com o teclado da tela ou pelo celular"))) { v ->
        when (v) { "=" -> Unit; "+" -> modals.type(title, cam.name, t("Exemplo: Portão")) { save(it) }; else -> save(v) }
    }
}

/** Logo depois de cadastrar: é a hora em que faz sentido perguntar. */
fun offerFavorite(hub: Hub, modals: Modals, id: String) = modals.open { close ->
    val cam = Fg.conf.cameras.firstOrNull { it.id == id }
    if (cam == null) { LaunchedEffect(Unit) { close() }; return@open }
    Sheet(t("Pôr {0} na tela inicial?", cam.name), t("Ela fica junto dos aplicativos favoritos, com a imagem na miniatura. OK abre em tela cheia."), glyph = Ic.star) {
        // O foco começa no sim também nos idiomas que se leem da direita para a esquerda.
        val yes = remember { FocusRequester() }
        LaunchedEffect(Unit) { delay(60); runCatching { yes.requestFocus() } }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(t("Pôr nos favoritos"), Ic.star, primary = true, requester = yes) { hub.store.edit { it.starred(id, true) }; close(); hub.toast(t("{0} está nos favoritos", cam.name)) }
            Button(t("Agora não")) { close() }
        }
    }
}

/** Ajustes, Tela inicial: quais câmeras ficam entre os favoritos e se elas aparecem ao vivo. */
@Composable
fun HomeCameras(hub: Hub, close: () -> Unit) {
    val conf = Fg.conf
    val modals = LocalModals.current
    val first = remember { FocusRequester() }
    Tall(t("Câmeras na tela inicial"), if (conf.cameras.isEmpty()) null else t("OK põe a câmera nos favoritos ou a tira de lá. Segure OK para mudar o nome e o resto."), main = first, foot = {
        Button(t("Adicionar câmera"), Ic.plus, primary = conf.cameras.isEmpty(), requester = first) { modals.open { c2 -> CameraGuide(hub, c2) } }
        Button(t("Pronto"), primary = conf.cameras.isNotEmpty()) { close() }
    }) {
        if (conf.cameras.isEmpty()) item { Box(Modifier.fillMaxWidth().padding(top = 40.dp), Alignment.Center) { Empty(Ic.camera, t("Nenhuma câmera ainda"), t("Adicione a primeira e ela pode ficar a um OK de distância, junto dos aplicativos.")) } }
        else item(key = "live") { LiveLine(hub) }
        items(conf.cameras, key = { it.id }) { c ->
            val on = Config.CAM + c.id in conf.favorites
            Line(c.name, if (on) t("Nos favoritos") else null, Ic.camera, on = on, onLong = { modals.open { c2 -> CameraMenu(hub, c, c2) } }) { hub.store.edit { it.starred(c.id, !on) } }
        }
    }
}

/** A chave da prévia, a mesma em todo lugar em que aparece. */
@Composable
fun LiveLine(hub: Hub) = Line(t("Prévia ao vivo"), if (Fg.conf.cameraLive) t("As miniaturas mostram o que acontece agora. Vale para todas as câmeras") else t("As miniaturas mostram a última imagem vista, com a hora dela"), Ic.eye, on = Fg.conf.cameraLive) { hub.store.edit { it.copy(cameraLive = !it.cameraLive) } }
