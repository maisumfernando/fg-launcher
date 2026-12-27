package com.fglauncher.app.desk

import android.graphics.Bitmap
import android.os.Environment
import android.os.SystemClock
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.fglauncher.app.Hub
import com.fglauncher.app.core.t
import com.fglauncher.app.remote.Front
import com.fglauncher.app.system.Actions
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Palco
import com.fglauncher.app.ui.kit.Txt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * A captura de tela da mesa. A foto é tirada do que o próprio launcher desenhou: não pede licença, não usa a depuração e não sai
 * da TV. Ela fica parada na tela, e a pessoa puxa um retângulo, clica numa janela ou leva a tela inteira.
 */
object Snip {
    /** Começa a captura. Com [only], leva essa janela e pronto. Com [bare], os menus abertos saem antes da foto. */
    fun begin(hub: Hub, desk: Desk, only: Win? = null, bare: Boolean = true) {
        val a = Front.now as? DesktopActivity ?: return
        if (desk.snip != null) return
        if (bare) { desk.popup = null; desk.brief = null; if (desk.layer != Layer.NONE) desk.layer = Layer.NONE }
        hub.scope.launch {
            if (bare) delay(220)
            val b = Palco.photo(a) ?: return@launch hub.toast(t("Esta TV não permitiu a captura"))
            if (only == null) desk.snip = b else keep(hub, desk, b, part(b, desk, only.box))
        }
    }

    /** Um lugar da mesa, em pontos da foto. */
    internal fun part(b: Bitmap, desk: Desk, x: Area): Rect { val k = b.width / desk.whole.w; return if (x.w <= 0f) Rect(0f, 0f, b.width.toFloat(), b.height.toFloat()) else Rect(x.x * k, x.y * k, (x.x + x.w) * k, (x.y + x.h) * k) }

    /** As fotos ficam em Fotos, na pasta Capturas. Sem a licença de arquivos, na pasta de capturas do launcher, que o celular também baixa. */
    fun folder(hub: Hub): File = if (hub.files.allowed) File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "Capturas").apply { mkdirs() } else Actions.shots(hub.app)

    fun keep(hub: Hub, desk: Desk, b: Bitmap, r: Rect) {
        desk.snip = null
        hub.scope.launch {
            val f = withContext(Dispatchers.IO) { runCatching {
                val x = r.left.roundToInt().coerceIn(0, b.width - 1); val y = r.top.roundToInt().coerceIn(0, b.height - 1)
                val w = (r.right.roundToInt() - x).coerceIn(1, b.width - x); val h = (r.bottom.roundToInt() - y).coerceIn(1, b.height - y)
                val cut = if (w == b.width && h == b.height) b else Bitmap.createBitmap(b, x, y, w, h)
                val to = File(folder(hub), "captura-" + SimpleDateFormat("yyyy-MM-dd-HH-mm-ss", Locale.ROOT).format(Date()) + ".png"); val temp = File(to.path + ".parte")
                try { temp.outputStream().use { check(cut.compress(Bitmap.CompressFormat.PNG, 100, it)) }; check(temp.renameTo(to)) } finally { temp.delete() }
                to
            }.getOrNull() }
            if (f == null) hub.toast(t("Não deu para guardar a captura. Confira o espaço da TV.")) else desk.snapped = f to SystemClock.uptimeMillis()
        }
    }
}

/** A foto parada, à espera da escolha. */
@Composable
internal fun SnipView(hub: Hub, desk: Desk, shot: Bitmap) {
    val pic = remember(shot) { shot.asImageBitmap() }; val c = Fg.c
    var from by remember { mutableStateOf<Offset?>(null) }; var to by remember { mutableStateOf(Offset.Zero) }
    var over by remember { mutableStateOf<Win?>(null) }
    val whole = desk.whole; val den = LocalDensity.current.density
    fun frame(): Rect? { val a = from ?: return null; val r = Rect(minOf(a.x, to.x), minOf(a.y, to.y), maxOf(a.x, to.x), maxOf(a.y, to.y)); return r.takeIf { it.width > 10f && it.height > 10f } }
    Box(Modifier.fillMaxSize().zIndex(40f)
        .pointerInput(shot) { awaitPointerEventScope {
            fun under(p: Offset): Win? { val x = p.x / density; val y = p.y / density; return desk.wins.filter { !it.small && x >= it.x && x <= it.x + it.w && y >= it.y && y <= it.y + it.h }.maxByOrNull(desk::order) }
            while (true) {
                val e = awaitPointerEvent(); val p = e.changes.first()
                // Os botões do aviso já ficaram com este clique.
                if (p.isConsumed) continue
                p.consume()
                when (e.type) {
                    PointerEventType.Press -> if (e.buttons.isSecondaryPressed) desk.snip = null else { from = p.position; to = p.position }
                    PointerEventType.Move, PointerEventType.Enter -> if (from != null) to = p.position else over = under(p.position)
                    PointerEventType.Release -> if (from != null) {
                        to = p.position; val r = frame(); from = null
                        if (r != null) { val k = shot.width / size.width.toFloat(); Snip.keep(hub, desk, shot, Rect(r.left * k, r.top * k, r.right * k, r.bottom * k)) } else under(p.position)?.let { Snip.keep(hub, desk, shot, Snip.part(shot, desk, it.box)) }
                    }
                }
            }
        } }
        .drawBehind {
            drawImage(pic, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()))
            val r = frame() ?: over?.takeIf { from == null }?.let { Rect(Offset(it.x * density, it.y * density), Size(it.w * density, it.h * density)).intersect(Rect(Offset.Zero, size)) }
            val veil = Color.Black.copy(alpha = 0.46f)
            if (r == null) drawRect(veil) else {
                drawRect(veil, Offset.Zero, Size(size.width, r.top)); drawRect(veil, Offset(0f, r.bottom), Size(size.width, size.height - r.bottom))
                drawRect(veil, Offset(0f, r.top), Size(r.left, r.height)); drawRect(veil, Offset(r.right, r.top), Size(size.width - r.right, r.height))
                drawRect(c.accent, r.topLeft, r.size, style = Stroke(2.dp.toPx()))
            }
        }) {
        val pulling = from != null
        if (!pulling) Panel(Modifier.align(Alignment.TopCenter).padding(top = 16.dp), corner = 22.dp, pad = 6.dp) {
            Row(Modifier.padding(start = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Txt(t("Puxe para recortar um pedaço ou clique numa janela"), Type.text, lines = 1)
                Word(t("Tela inteira"), Ic.monitor, primary = true) { Snip.keep(hub, desk, shot, Snip.part(shot, desk, Area(0f, 0f, 0f, 0f))) }
                Tap(Ic.x, t("Cancelar")) { desk.snip = null }
            }
        } else frame()?.let { r ->
            // O tamanho do recorte, junto do canto de baixo.
            val k = shot.width / whole.w
            Box(Modifier.padding(start = (r.left / den).dp.coerceIn(8.dp, (whole.w - 130f).dp), top = (r.bottom / den + 8f).dp.coerceAtMost((whole.h - 40f).dp))) { Panel(corner = 12.dp, pad = 6.dp) { Txt("${(r.width / den * k).roundToInt()} × ${(r.height / den * k).roundToInt()}", Type.small, lines = 1) } }
        }
    }
}

/** Depois de guardar: a miniatura, com o que se pode fazer com ela. Sai sozinha. */
@Composable
internal fun BoxScope.Snapped(hub: Hub, desk: Desk) {
    val (f, at) = desk.snapped ?: return
    LaunchedEffect(at) { delay(8_000); if (desk.snapped?.second == at) desk.snapped = null }
    val mini by produceState<ImageBitmap?>(null, f) { value = withContext(Dispatchers.IO) { runCatching { val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }; android.graphics.BitmapFactory.decodeFile(f.path, o); o.inSampleSize = (o.outWidth / 480).coerceAtLeast(1); o.inJustDecodeBounds = false; android.graphics.BitmapFactory.decodeFile(f.path, o)?.asImageBitmap() }.getOrNull() } }
    val side = Fg.conf.desk.dockSide
    Panel(Modifier.align(Alignment.BottomEnd).zIndex(18f).padding(end = if (side == "right") (desk.thick + 14f).dp else 16.dp, bottom = if (side == "bottom") (desk.thick + 14f).dp else 16.dp).width(290.dp), pad = 10.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) { Txt(t("Captura guardada"), Type.label, modifier = Modifier.weight(1f).padding(start = 4.dp), lines = 1); Tap(Ic.x, t("Fechar"), 26.dp) { desk.snapped = null } }
            mini?.let { m -> val over = rememberOver(); Image(m, t("Abrir"), Modifier.fillMaxWidth().height(130.dp).clip(RoundedCornerShape(10.dp)).border(1.dp, Fg.c.line, RoundedCornerShape(10.dp)).mouse(over, t("Abrir")) { desk.snapped = null; openFile(hub, desk, f) }, contentScale = ContentScale.Fit) }
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
                Word(t("Abrir"), Ic.image, primary = true) { desk.snapped = null; openFile(hub, desk, f) }
                Word(t("Abrir a pasta"), Ic.folder) { desk.snapped = null; f.parent?.let { desk.open("files", it) } }
                Tap(Ic.trash, t("Apagar")) { desk.snapped = null; hub.scope.launch(Dispatchers.IO) { f.delete() } }
            }
        }
    }
}
