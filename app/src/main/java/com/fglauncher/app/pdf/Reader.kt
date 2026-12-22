package com.fglauncher.app.pdf

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.fglauncher.app.Hub
import com.fglauncher.app.core.t
import com.fglauncher.app.ui.kit.Palco
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/** Por que um documento não abriu. */
enum class Trouble { GONE, LOCKED, BROKEN }
class Opened(val reader: Reader?, val trouble: Trouble?)

/** Um lugar em que as palavras procuradas aparecem. */
class Hit(val page: Int, val zones: List<Zone4>)

/**
 * Um documento aberto: em que página se está, o tamanho, o giro, o que se procura e o que se marcou. É o mesmo na janela do
 * modo desktop e na tela da TV; só os botões e as teclas mudam de um para o outro.
 * @param origin o arquivo da pessoa.
 * @param file o que está aberto de verdade, que pode ser uma cópia de passagem.
 * @param sofa lido de longe, na tela da TV: o tamanho da letra escolhido ali é outro, e fica guardado à parte.
 */
class Reader private constructor(private val hub: Hub, val origin: File, private val file: File, val pages: Pages, private val was: Reading?, private val sofa: Boolean) : AutoCloseable {
    val count get() = pages.count
    val name: String get() = origin.name
    /** 100 é a folha da largura da janela. */
    var zoom by mutableIntStateOf((if (sofa) was?.sofa else was?.zoom) ?: 100); private set
    /** A folha inteira à vista, uma por vez. */
    var whole by mutableStateOf((if (sofa) was?.sofaWhole else was?.whole) ?: false); private set
    var turn by mutableIntStateOf(was?.turn ?: 0); private set
    /** Duas folhas lado a lado, como num livro aberto. */
    var pair by mutableStateOf(was?.pair ?: false); private set
    var dark by mutableStateOf(was?.dark ?: false); private set
    val marks = mutableStateListOf<Int>().apply { addAll(was?.marks.orEmpty().filter { it in 0 until pages.count }) }
    val resumed = was != null && was.page > 0
    /** A página em que a leitura tinha parado, a partir de 0. */
    val left = was?.page ?: 0

    // Este relógio é o da tela: sem ele, a rolagem animada não teria quadros para seguir.
    private val scope = CoroutineScope(SupervisorJob() + androidx.compose.ui.platform.AndroidUiDispatcher.Main)

    // ---- As medidas ----

    internal var sight by mutableStateOf(IntSize.Zero)
    internal var gap = 0f; internal var pad = 0f
    internal var frame: LayoutCoordinates? = null
    val listState get() = list
    internal val list = LazyListState((was?.let { if (it.top >= 0) it.top else it.page } ?: 0).coerceIn(0, pages.count - 1) / (if (was?.pair == true) 2 else 1), 0)
    internal val side = ScrollState(0)
    private var wantPart = was?.part ?: 0f
    internal var wantSide by mutableFloatStateOf(-1f)

    private val cols get() = if (pair) 2 else 1
    internal val rows get() = (count + cols - 1) / cols
    internal fun pagesOf(row: Int) = (row * cols until minOf(count, (row + 1) * cols))
    private fun column() = ((sight.width - 2 * pad - (cols - 1) * gap) / cols).coerceAtLeast(40f)
    internal fun wide(i: Int): Float = if (whole) minOf(column(), (sight.height - 2 * pad).coerceAtLeast(40f) * pages.ratio(i, turn)) else column() * zoom / 100
    internal fun tall(i: Int): Float = wide(i) / pages.ratio(i, turn)
    internal fun rowTall(row: Int): Float = if (whole) sight.height.toFloat() else pagesOf(row).maxOf(::tall)
    internal fun rowWide(): Float = if (whole) sight.width.toFloat() else maxOf(sight.width.toFloat(), cols * column() * zoom / 100 + (cols - 1) * gap + 2 * pad)
    /** A folha é mais larga que a janela: as setas dos lados passeiam por ela. */
    val spills: Boolean get() = !whole && rowWide() > sight.width + 2

    /** A página em que se está, a partir de 0. */
    val page: Int by derivedStateOf { rowAt(sight.height * 0.4f)?.let { (r, _) -> (r * cols).coerceIn(0, count - 1) } ?: (list.firstVisibleItemIndex * cols).coerceIn(0, count - 1) }

    /** Que fileira está nesta altura da janela, e em que parte dela. */
    private fun rowAt(y: Float): Pair<Int, Float>? { val v = list.layoutInfo.visibleItemsInfo; val at = v.lastOrNull { it.offset <= y } ?: v.firstOrNull() ?: return null; return at.index to ((y - at.offset) / at.size.coerceAtLeast(1)).coerceIn(0f, 1f) }

    // ---- Ver ----

    /** Muda o jeito de ver sem sair do lugar: o que está sob [x] e [y] continua ali. */
    private fun change(x: Float = sight.width / 2f, y: Float = sight.height * 0.4f, how: () -> Unit) {
        if (sight == IntSize.Zero) { how(); return }
        val at = rowAt(y); val p = at?.let { (r, _) -> r * cols } ?: 0; val part = at?.second ?: 0f; val left = (side.value + x) / rowWide()
        how()
        val row = p / cols; val h = rowTall(row)
        list.requestScrollToItem(row, if (whole) 0 else (part * h - y).roundToInt())
        wantSide = (left * rowWide() - x).coerceAtLeast(0f)
        note()
    }
    fun zoomTo(z: Int, x: Float = sight.width / 2f, y: Float = sight.height * 0.4f) { val n = z.coerceIn(25, 500); if (n != zoom || whole) change(x, y) { zoom = n; whole = false } }
    /** Um degrau a mais ou a menos. Partindo da folha inteira, começa do tamanho em que ela está. */
    fun step(by: Int) { val now = if (whole) (wide(page) / column() * 100).roundToInt() else zoom; zoomTo(if (by > 0) STEPS.firstOrNull { it > now + 1 } ?: STEPS.last() else STEPS.lastOrNull { it < now - 1 } ?: STEPS.first()) }
    fun fitPage() = change { whole = true }
    fun fitWidth() = change { whole = false; zoom = 100 }
    fun rotate(by: Int = 1) = change { turn = (turn + by + 4) % 4 }
    fun book(on: Boolean) = change { pair = on }
    fun night(on: Boolean) { dark = on; note() }

    // ---- Andar ----

    fun go(p: Int, smooth: Boolean = false) { val row = p.coerceIn(0, count - 1) / cols; scope.launch { if (smooth && kotlin.math.abs(row - list.firstVisibleItemIndex) < 3) list.animateScrollToItem(row, -edge()) else list.scrollToItem(row, -edge()) } }
    private fun edge() = if (whole) 0 else pad.roundToInt()
    fun turnPage(by: Int) { val row = (rowAt(sight.height * 0.4f)?.first ?: 0) + by; if (row in 0 until rows) go(row * cols, smooth = true) }
    /** Rola um tanto da altura da janela. Com a folha inteira à vista, passa para a seguinte. */
    fun glide(part: Float) { if (whole) turnPage(if (part > 0) 1 else -1) else { slide?.cancel(); slide = scope.launch { list.animateScrollBy(sight.height * part, tween(240)) } } }
    fun pan(part: Float) { scope.launch { side.animateScrollBy(sight.width * part, tween(220)) } }
    private var slide: Job? = null
    /** Rola sem parar, no ritmo de quem lê depressa, até [rest]. */
    fun roll(way: Int) { slide?.cancel(); slide = scope.launch { var last = 0L; while (isActive) androidx.compose.runtime.withFrameNanos { n -> if (last != 0L) list.dispatchRawDelta(way * sight.height * 0.95f * ((n - last) / 1e9f).coerceAtMost(0.05f)); last = n } } }
    fun rest() { slide?.cancel(); slide = null }
    fun drag(dx: Float, dy: Float) { if (dy != 0f) list.dispatchRawDelta(-dy); if (dx != 0f) side.dispatchRawDelta(-dx) }

    // ---- Marcar ----

    fun marked(p: Int = page) = p in marks
    fun mark(p: Int = page) { if (!marks.remove(p)) { marks += p; marks.sort() }; note() }

    // ---- As palavras ----

    private val hand = Executors.newSingleThreadExecutor { Thread(it, "palavras").apply { priority = Thread.MIN_PRIORITY + 1 } }.asCoroutineDispatcher()
    private var book: PdfBook? = null
    private var tried = false
    private suspend fun <T> read(f: (PdfBook) -> T): T? = withContext(hand) { if (!tried) { tried = true; book = PdfBook.open(file)?.takeIf { it.count == count } }; book?.let(f) }
    private val texts = object : LinkedHashMap<Int, PageText>(32, 0.75f, true) { override fun removeEldestEntry(e: MutableMap.MutableEntry<Int, PageText>) = size > 24 }
    private fun text(b: PdfBook, i: Int): PageText = texts.getOrPut(i) { b.text(i) }

    /** O sumário do livro; nulo até ele ser lido. */
    var topics by mutableStateOf<List<Topic>?>(null); private set
    var copyable by mutableStateOf(true); private set

    val hits = mutableStateListOf<Hit>()
    var asked by mutableStateOf(""); private set
    /** Qual dos achados está em destaque, a partir de 0. */
    var at by mutableIntStateOf(-1); private set
    var searching by mutableStateOf(false); private set
    /** Verdadeiro quando o documento é só imagem: não há palavras para achar. */
    var blank by mutableStateOf(false); private set
    private var hunt: Job? = null

    /** Procura a partir da página em que se está e dá a volta no documento. Cada achado aparece assim que surge. */
    fun find(what: String) {
        hunt?.cancel(); hits.clear(); at = -1; asked = what.trim(); blank = false; if (asked.isEmpty()) { searching = false; return }
        searching = true; val from = page; val q = asked
        hunt = scope.launch {
            var any = false; var before = 0
            val fine = read { true } != null
            if (fine) for (k in 0 until count) {
                val i = (from + k) % count
                val r = read { b -> val x = text(b, i); any = any || !x.empty; x.find(q) } ?: break
                if (r.isNotEmpty()) {
                    // A lista fica na ordem do livro; o que está em destaque não muda quando surgem outros antes dele.
                    val to = if (i >= from) hits.size else before
                    hits.addAll(to, r.map { Hit(i, it) })
                    if (at < 0) { at = to; reveal() } else if (at >= to) at += r.size
                    if (i < from) before += r.size
                }
                if (hits.size >= 3_000) break
            }
            blank = !any; searching = false
        }
    }
    fun next(by: Int) { if (hits.isEmpty()) return; at = (at + by + hits.size) % hits.size; reveal() }
    fun stopFinding() { hunt?.cancel(); hits.clear(); at = -1; asked = ""; searching = false; blank = false }

    private fun reveal() {
        val h = hits.getOrNull(at) ?: return; val z = h.zones.firstOrNull()?.turned(turn) ?: return; val row = h.page / cols
        scope.launch {
            val high = tall(h.page); val y = z.t * high; val seen = list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == row }
            val now = seen?.let { it.offset + y }
            // Já à vista, a página não se mexe: quem lê não perde o lugar.
            if (now == null || now < sight.height * 0.08f || now > sight.height * 0.8f) list.scrollToItem(row, if (whole) 0 else (y - sight.height * 0.33f).roundToInt())
            if (spills) { val c = (z.l + z.r) / 2 * wide(h.page) + (h.page % cols) * (column() * zoom / 100 + gap) + (rowWide() - cols * column() * zoom / 100 - (cols - 1) * gap) / 2; if (c < side.value + sight.width * 0.1f || c > side.value + sight.width * 0.9f) side.scrollTo((c - sight.width / 2f).roundToInt().coerceAtLeast(0)) }
        }
    }

    /** Copia o texto da página para colar em outro lugar. */
    fun copyPage(p: Int = page) { scope.launch {
        val s = read { b -> if (b.copyable) text(b, p).plain else null }
        if (s.isNullOrBlank()) hub.toast(if (!copyable) t("O autor deste PDF não permite copiar o texto") else t("Esta página é uma imagem, sem texto para copiar")) else { hub.app.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("PDF", s)); hub.toast(t("Texto da página {0} copiado", p + 1)) }
    } }

    // ---- Vida ----

    private var noting: Job? = null
    /** Anota onde se está. Chamado a cada mudança, escreve uma vez só. */
    internal fun note() { noting?.cancel(); noting = scope.launch { delay(900); write() } }
    private fun write() {
        if (sight.height == 0) return
        val r = rowAt(0f); hub.readings.save(Reading(origin.path, size, page, count, if (whole) 0f else r?.second ?: 0f, if (sofa) was?.zoom ?: 100 else zoom, if (sofa) was?.whole ?: false else whole, turn, pair, dark, marks.toList(), System.currentTimeMillis(), if (sofa) zoom else was?.sofa ?: 100, if (sofa) whole else was?.sofaWhole ?: false, if (r != null && !whole) (r.first * cols).coerceIn(0, count - 1) else page))
    }
    private val size = origin.length()

    /** Na primeira vez que a janela tem tamanho, vai para o ponto exato em que a leitura parou. */
    internal fun settle() { if (wantPart > 0f) { val row = list.firstVisibleItemIndex; list.requestScrollToItem(row, (wantPart * rowTall(row)).roundToInt()); wantPart = 0f }; if (spills) wantSide = (rowWide() - sight.width) / 2 }

    init {
        scope.launch {
            // Com calma, depois de a primeira página aparecer.
            delay(500)
            val r = read { b -> Triple(FloatArray(b.count) { b.ratio(it) }, b.topics(), b.copyable) }
            if (r != null) { change { pages.shape(r.first) }; topics = r.second; copyable = r.third } else topics = emptyList()
        }
    }

    override fun close() {
        runCatching { write() }; scope.cancel(); pages.close()
        val b = book; val e = hand.executor as java.util.concurrent.ExecutorService; e.execute { runCatching { (b ?: book)?.close() }; Passage.drop(file, hub.app) }; e.shutdown()
    }

    companion object {
        /** Os tamanhos dos botões de aumentar e diminuir. */
        val STEPS = listOf(25, 33, 50, 67, 80, 90, 100, 110, 125, 150, 175, 200, 250, 300, 400, 500)

        suspend fun open(hub: Hub, f: File, sofa: Boolean = false, onPart: (Float) -> Unit = {}): Opened {
            val was = hub.readings.of(f)
            return withContext(Dispatchers.IO) {
                if (!f.isFile) return@withContext Opened(null, Trouble.GONE)
                val file = try { Passage.take(hub, f, onPart) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Throwable) { return@withContext Opened(null, if (f.isFile) Trouble.BROKEN else Trouble.GONE) }
                val p = runCatching { Pages(file, Load.of(hub.app)) }.getOrNull()
                if (p == null) { val shut = runCatching { PdfBook.open(file)?.use { it.locked } }.getOrNull() == true; Passage.drop(file, hub.app); return@withContext Opened(null, if (shut) Trouble.LOCKED else Trouble.BROKEN) }
                withContext(Dispatchers.Main) { Opened(Reader(hub, f, file, p, was, sofa), null) }
            }
        }
    }
}

/**
 * O mouse, ou o dedo no trackpad do celular, sobre as folhas: arrastar passeia, e Ctrl com a rodinha aproxima para onde o
 * ponteiro está. [onHover] diz a altura do ponteiro, e [onTap], que houve um clique sem arrastar.
 */
fun Modifier.leafed(r: Reader, onHover: (y: Float, height: Int) -> Unit = { _, _ -> }, onTap: (() -> Unit)? = null): Modifier = pointerInput(r) {
    awaitPointerEventScope {
        var from: Offset? = null; var gone = 0f
        fun go(p: androidx.compose.ui.input.pointer.PointerInputChange) { from?.let { f -> val d = p.position - f; gone += d.getDistance(); r.drag(d.x, d.y); from = p.position } }
        while (true) {
            val e = awaitPointerEvent(PointerEventPass.Initial); val p = e.changes.first()
            when (e.type) {
                PointerEventType.Scroll -> if (e.keyboardModifiers.isCtrlPressed) { p.consume(); val z = r.zoom * (if (p.scrollDelta.y > 0) 0.9f else 1.112f); r.zoomTo(z.toInt() + if (p.scrollDelta.y > 0) 0 else 1, p.position.x, p.position.y) }
                PointerEventType.Press -> if (e.buttons.isPrimaryPressed) { from = p.position; gone = 0f }
                PointerEventType.Move -> { onHover(p.position.y, size.height); go(p) }
                PointerEventType.Enter -> go(p)
                PointerEventType.Release -> { if (from != null && gone < 12f) onTap?.invoke(); from = null }
                PointerEventType.Exit -> if (p.pressed) go(p) else { from = null; onHover(0f, size.height) }
            }
        }
    }
}

// ---- As folhas na tela ----

/** Papel claro à noite cansa: aqui o branco vira um marrom quase preto, e a letra, um branco morno. */
private val NIGHT = ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(-0.82f, 0f, 0f, 0f, 236f, 0f, -0.83f, 0f, 0f, 230f, 0f, 0f, -0.82f, 0f, 222f, 0f, 0f, 0f, 1f, 0f)))
private val NIGHT_PAPER = Color(27, 18, 13)
// Tinta de marca-texto: multiplica o papel e deixa a letra preta. O Modulate, ao contrário do Multiply, existe desde o Android 8.
private val PEN = Color(0xFFFFE27A)
private val PEN_NOW = Color(0xFFFFB061)

private class Sharp(val image: ImageBitmap, val clip: IntRect, val wide: Int)

/**
 * As folhas de um documento. Andar só move o que já está desenhado; quando tudo para, o que estiver ampliado é desenhado de
 * novo com todos os pontos.
 */
@Composable
fun PagesView(r: Reader, modifier: Modifier = Modifier, pad: Dp = 14.dp, gap: Dp = 12.dp) {
    val d = LocalDensity.current
    r.pad = with(d) { pad.toPx() }; r.gap = with(d) { gap.toPx() }
    val activity = LocalContext.current as? Activity
    val palco = remember(activity) { activity?.let(Palco::of) }
    // Numa TV de 4K a interface anda numa tela menor: desenhar a folha maior do que isso seria trabalho perdido.
    val part = palco?.planned?.takeIf { it > 0 }?.let { it / (activity?.resources?.displayMetrics?.widthPixels ?: it).toFloat() } ?: 1f
    val full = if (palco?.crisp == true) 1f else part
    Box(modifier.clipToBounds().onSizeChanged { val first = r.sight == IntSize.Zero; r.sight = it; if (first) r.settle() }.onGloballyPositioned { r.frame = it }) {
        if (r.sight == IntSize.Zero) return@Box
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            val wide = r.rowWide()
            LazyColumn(Modifier.fillMaxHeight().horizontalScroll(r.side), r.list, contentPadding = PaddingValues(vertical = if (r.whole) 0.dp else pad), verticalArrangement = Arrangement.spacedBy(if (r.whole) 0.dp else gap)) {
                items(r.rows, key = { it }) { row ->
                    Row(Modifier.width(with(d) { wide.toDp() }).height(with(d) { r.rowTall(row).toDp() }), Arrangement.spacedBy(gap, Alignment.CenterHorizontally), Alignment.CenterVertically) { for (i in r.pagesOf(row)) Leaf(r, i, part, full) }
                }
            }
        }
    }
    LaunchedEffect(r.wantSide) { if (r.wantSide >= 0f) { androidx.compose.runtime.withFrameNanos { }; r.side.scrollTo(r.wantSide.roundToInt()); r.wantSide = -1f } }
    LaunchedEffect(r) { snapshotFlow { r.list.firstVisibleItemIndex to r.list.firstVisibleItemScrollOffset / 40 }.collectLatest { r.note() } }
    // Parado, adianta as folhas vizinhas: virar a página não espera.
    LaunchedEffect(r) { snapshotFlow { Triple(r.page, r.list.isScrollInProgress, listOf(r.zoom, r.turn, r.sight.width, if (r.whole) 1 else 0, if (r.pair) 1 else 0)) }.collectLatest { (p, moving, _) -> if (moving || r.sight == IntSize.Zero) return@collectLatest; delay(350); for (i in listOf(p + 1, p + 2, p - 1)) if (i in 0 until r.count) r.pages.whole(i, r.turn, r.pages.base(r.wide(i) * part)) } }
}

@Composable
private fun Leaf(r: Reader, i: Int, part: Float, full: Float) {
    val d = LocalDensity.current; val w = r.wide(i); val h = r.tall(i); val turn = r.turn
    val want = r.pages.base(w * part)
    var pic by remember(i, turn) { mutableStateOf(r.pages.peek(i, turn, want)) }
    LaunchedEffect(i, turn, want) { r.pages.peek(i, turn, want)?.let { pic = it; return@LaunchedEffect }; delay(if (pic == null) 20 else 90); r.pages.whole(i, turn, want)?.let { pic = it } }
    val fine = (w * full).roundToInt()
    var sharp by remember(i, turn) { mutableStateOf<Sharp?>(null) }
    val spot = remember { arrayOfNulls<LayoutCoordinates>(1) }
    if (fine > want * 1.04f) LaunchedEffect(i, turn, fine) {
        snapshotFlow { listOf(r.list.firstVisibleItemIndex, r.list.firstVisibleItemScrollOffset, r.side.value, r.sight.width, r.sight.height, if (r.list.isScrollInProgress || r.side.isScrollInProgress) 1 else 0) }.collectLatest { now ->
            if (now[5] == 1) return@collectLatest
            delay(130)
            val me = spot[0]?.takeIf { it.isAttached } ?: return@collectLatest; val f = r.frame?.takeIf { it.isAttached } ?: return@collectLatest
            val o = f.localPositionOf(me, Offset.Zero); val k = fine / w
            val clip = IntRect((maxOf(0f, -o.x) * k).toInt(), (maxOf(0f, -o.y) * k).toInt(), (minOf(w, r.sight.width - o.x) * k).toInt(), (minOf(h, r.sight.height - o.y) * k).toInt())
            if (clip.width < 8 || clip.height < 8) { sharp = null; return@collectLatest }
            sharp?.let { if (it.wide == fine && it.clip.left <= clip.left && it.clip.top <= clip.top && it.clip.right >= clip.right && it.clip.bottom >= clip.bottom) return@collectLatest }
            r.pages.part(i, turn, fine, clip)?.let { sharp = Sharp(it, clip, fine) }
        }
    } else if (sharp != null) sharp = null
    Box(Modifier.size(with(d) { w.toDp() }, with(d) { h.toDp() }).onGloballyPositioned { spot[0] = it }.drawBehind {
        val night = if (r.dark) NIGHT else null
        drawRect(if (r.dark) NIGHT_PAPER else Color.White)
        pic?.let { drawImage(it, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()), colorFilter = night, filterQuality = FilterQuality.Low) }
        sharp?.takeIf { it.wide == fine }?.let { s -> val k = size.width / fine; drawImage(s.image, dstOffset = IntOffset((s.clip.left * k).roundToInt(), (s.clip.top * k).roundToInt()), dstSize = IntSize((s.clip.width * k).roundToInt(), (s.clip.height * k).roundToInt()), colorFilter = night, filterQuality = FilterQuality.Low) }
        if (r.hits.isNotEmpty()) { val now = r.hits.getOrNull(r.at); r.hits.forEach { x -> if (x.page == i) x.zones.forEach { z0 -> val z = z0.turned(turn); val p = 1.5f.dp.toPx(); drawRoundRect(if (x === now) PEN_NOW else PEN, Offset(z.l * size.width - p, z.t * size.height - p), Size((z.r - z.l) * size.width + 2 * p, (z.b - z.t) * size.height + 2 * p), CornerRadius(3.dp.toPx()), alpha = if (r.dark) 0.45f else 1f, blendMode = if (r.dark) BlendMode.SrcOver else BlendMode.Modulate) } } }
        if (i in r.marks) { val s = 20.dp.toPx(); val x = size.width - 1.7f * s; drawPath(androidx.compose.ui.graphics.Path().apply { moveTo(x, 0f); lineTo(x + s, 0f); lineTo(x + s, 1.5f * s); lineTo(x + s / 2, 1.1f * s); lineTo(x, 1.5f * s); close() }, PEN_NOW) }
    })
}
