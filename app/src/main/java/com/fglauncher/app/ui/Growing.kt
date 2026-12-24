package com.fglauncher.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.withTransform
import com.fglauncher.app.Hub
import com.fglauncher.app.camera.Mood
import com.fglauncher.app.camera.Previews
import kotlinx.coroutines.delay

/**
 * OK na miniatura de uma câmera. A imagem que já está nela cresce até a tela inteira no mesmo instante, ali mesmo, e a tela cheia abre
 * por baixo, já com ela: a pessoa não vê a troca. Sem imagem de há pouco para mostrar, a tela cheia abre direto.
 */
fun openCamera(hub: Hub, id: String) {
    val v = hub.previews
    if (v.going != null) return
    val p = v.of(id); val box = v.box(id)
    if (!v.hands || box == null || box.isEmpty || !p.any || p.mood != Mood.LIVE && System.currentTimeMillis() - p.seen > 60_000) return CameraActivity.open(hub.app, id)
    v.hold(id)
    v.going = Previews.Going(id, box, if (p.mood == Mood.LIVE) 1f else 0.6f)
}

/** A miniatura crescendo, por cima de tudo na tela inicial. Continua ao vivo enquanto cresce. */
@Composable
fun Growing(hub: Hub) {
    val g = hub.previews.going ?: return
    val p = remember(g) { hub.previews.of(g.id) }
    val k = remember(g) { Animatable(0f) }
    LaunchedEffect(g) {
        k.animateTo(1f, tween(170, easing = FastOutSlowInEasing))
        withFrameNanos { }
        if (g.quit) { hub.previews.landed(); return@LaunchedEffect }
        g.started = true
        CameraActivity.open(hub.app, g.id, plain = true)
        // A tela cheia não veio: a inicial não pode ficar coberta.
        delay(4_000)
        if (hub.previews.going === g) hub.previews.landed()
    }
    Spacer(Modifier.fillMaxSize().drawBehind {
        p.tick.intValue
        val v = k.value; val far = 1 - v
        drawRect(Color.Black.copy(alpha = v))
        p.front?.let { img -> withTransform({ translate(g.from.left * far, g.from.top * far); scale((g.from.width * far + size.width * v) / size.width, (g.from.height * far + size.height * v) / size.height, Offset.Zero) }) { picture(img, true, g.light) } }
    })
}
