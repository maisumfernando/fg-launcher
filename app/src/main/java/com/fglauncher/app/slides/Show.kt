package com.fglauncher.app.slides

import android.graphics.Bitmap
import android.view.KeyEvent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import com.fglauncher.app.Hub
import com.fglauncher.app.pdf.Load
import com.fglauncher.app.pdf.Pages
import java.io.File

/** Uma apresentação aberta, seja qual for o arquivo dela. Quem comanda é o controle, o mouse ou o celular, e todos falam só com isto. */
abstract class Show(val file: File, val name: String) : AutoCloseable {
    /** Quantos slides há; 0 quando a página não deixa saber. */
    var count by mutableIntStateOf(0); protected set
    var at by mutableIntStateOf(0); protected set
    /** O passo dentro do slide, para quem precisa saber que algo mudou. */
    var step by mutableIntStateOf(0); protected set
    var ready by mutableStateOf(false); protected set
    /** Por que não abriu, já no idioma da pessoa. */
    var trouble by mutableStateOf<String?>(null); protected set
    /** Um vídeo ou som do slide está tocando. */
    var playing by mutableStateOf(false); protected set
    /** Conta as vezes em que se tentou passar do último slide. */
    var ends by mutableIntStateOf(0); protected set

    abstract fun next()
    abstract fun prev()
    abstract fun go(i: Int)
    /** O OK do controle: quase sempre, avançar. */
    open fun press() = next()
    /** Uma tecla que só a apresentação entende. Falso quando ela não interessa. */
    open fun key(e: KeyEvent): Boolean = false
    /** Fecha o que a própria apresentação tiver aberto por cima dos slides. */
    open fun escape() {}
    /** Um toque num ponto da tela, com a mão que o controle move. De 0 a 1. */
    open fun tap(x: Float, y: Float) = next()
    open fun playPause(): Boolean = false

    open fun title(i: Int): String = ""
    open fun notes(i: Int): String = ""
    /** Um slide em miniatura; nulo quando ele ainda não foi visto e não há como desenhá-lo sem passar por ele. */
    abstract suspend fun picture(i: Int, wide: Int): Bitmap?

    @Composable abstract fun Face(modifier: Modifier)
}

/** Um PDF passado folha a folha, com a tela inteira para cada uma. */
class PdfShow(hub: Hub, file: File, name: String) : Show(file, name) {
    private val load = Load.of(hub.app)
    val pages = Pages(file, load)
    private var front by mutableStateOf<Pair<Int, ImageBitmap>?>(null)

    init { count = pages.count }

    override fun next() { if (at + 1 < count) at++ else ends++ }
    override fun prev() { if (at > 0) at-- }
    override fun go(i: Int) { at = i.coerceIn(0, count - 1) }
    override suspend fun picture(i: Int, wide: Int): Bitmap? = pages.whole(i, 0, wide)?.asAndroidBitmap()

    @Composable
    override fun Face(modifier: Modifier) = BoxWithConstraints(modifier, Alignment.Center) {
        val px = with(LocalDensity.current) { maxWidth.toPx() }; val py = with(LocalDensity.current) { maxHeight.toPx() }
        // A folha nova só entra depois de pronta: a que está na tela nunca dá lugar a um branco.
        LaunchedEffect(at) {
            fun wide(i: Int) = pages.base(minOf(px, py * pages.ratio(i, 0)))
            pages.whole(at, 0, wide(at))?.let { front = at to it; ready = true } ?: run { if (!ready) trouble = com.fglauncher.app.core.t("Este PDF não abriu") }
            for (i in listOf(at + 1, at - 1, at + 2)) if (i in 0 until count) pages.whole(i, 0, wide(i))
        }
        AnimatedContent(front, Modifier.fillMaxSize(), contentAlignment = Alignment.Center, contentKey = { it?.first }, label = "folha", transitionSpec = {
            val way = if ((targetState?.first ?: 0) >= (initialState?.first ?: 0)) 1 else -1
            (slideInHorizontally(tween(320, easing = FastOutSlowInEasing)) { it / 12 * way } + fadeIn(tween(260))) togetherWith (slideOutHorizontally(tween(320, easing = FastOutSlowInEasing)) { -it / 16 * way } + fadeOut(tween(220)))
        }) { f -> f?.let { Image(it.second, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit, filterQuality = FilterQuality.High) } }
    }

    override fun close() = pages.close()
}
