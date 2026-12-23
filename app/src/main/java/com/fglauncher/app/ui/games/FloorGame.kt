package com.fglauncher.app.ui.games

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.fglauncher.app.core.k
import com.fglauncher.app.core.t
import com.fglauncher.app.games.Blip
import com.fglauncher.app.games.Floor
import com.fglauncher.app.games.GameBook
import com.fglauncher.app.games.Piece
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.kit.Glyph
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Icon
import com.fglauncher.app.ui.kit.LocalModals
import com.fglauncher.app.ui.kit.Mola
import com.fglauncher.app.ui.kit.Moving
import com.fglauncher.app.ui.kit.OnBack
import com.fglauncher.app.ui.kit.Pulse
import com.fglauncher.app.ui.kit.Txt
import com.fglauncher.app.ui.kit.rememberMola
import com.fglauncher.app.ui.tools.ToolFrame
import kotlinx.coroutines.delay
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

private const val SAVED = "ladrilhos-partida"
private const val CELL = 52f
private const val SWAP = 3
private const val MENU = 4

private val SORRY = listOf(k("A bandeja lotou. Ninguém se mexe."), k("Sobrou gelatina e faltou geladeira."), k("Ficou lindo até onde deu."), k("Elas prometeram encolher da próxima vez."))

/** As fileiras que ficaram prontas neste lance: cada gelatina brilha e some, um logo depois do outro. */
private class Shine : Moving {
    class Spot(val cell: Int, val color: Int, var wait: Float)
    val spots = ArrayList<Spot>()
    private val beat = mutableIntStateOf(0)
    val now: Int get() = beat.intValue
    fun light(d: Floor.Done) { if (Pulse.pace <= 0f) return; val first = d.cleared.first(); d.cleared.forEachIndexed { i, c -> spots += Spot(c, d.colors[i], (kotlin.math.abs(c % 8 - first % 8) + kotlin.math.abs(c / 8 - first / 8)) * 0.028f) }; Pulse.wake(this) }
    override fun step(dt: Float): Boolean { spots.forEach { it.wait -= dt }; spots.removeAll { it.wait < -0.42f }; beat.intValue++; return spots.isNotEmpty() }
}

@Composable
internal fun FloorGame() {
    val speaker = rememberSpeaker()
    val modals = LocalModals.current
    var floor by remember { mutableStateOf(Floor.load(GameBook.text(SAVED)) ?: Floor.start()) }
    val past = remember { ArrayDeque<Floor>() }
    var slot by remember { mutableIntStateOf(floor.hand.indexOfFirst { it != null }.coerceAtLeast(0)) }
    var held by remember { mutableStateOf(false) }
    var x by remember { mutableIntStateOf(3) }; var y by remember { mutableIntStateOf(3) }
    var said by remember { mutableStateOf("") }
    val mx = remember { Mola(3f, 1_500f) }; val my = remember { Mola(3f, 1_500f) }; val lift = rememberMola(if (held) 1f else 0f, 700f, 0.7f); val spin = remember { Mola(0f, 900f, 0.75f) }; val shake = remember { Mola(0f, 900f, 0.25f) }
    val shine = remember { Shine() }; val bits = remember { Bits() }
    val c = Fg.c

    fun keep(f: Floor) { floor = f; GameBook.put(SAVED, f.save()) }
    fun fresh() { past.clear(); said = ""; held = false; keep(Floor.start()); slot = 0 }
    fun undo() { val b = past.removeLastOrNull(); held = false; if (b == null) speaker.play(Blip.NOPE) else { said = ""; keep(b); if (b.hand.getOrNull(slot) == null) slot = b.hand.indexOfFirst { it != null }; speaker.play(Blip.SLIDE) } }
    fun remembering(next: Floor) { past.addLast(floor); if (past.size > 30) past.removeFirst(); keep(next) }
    fun aim(p: Piece, jump: Boolean = false) { x = x.coerceIn(0, Floor.SIZE - p.width); y = y.coerceIn(0, Floor.SIZE - p.height); if (jump) { mx.jump(x.toFloat()); my.jump(y.toFloat()) } else { mx.to(x.toFloat()); my.to(y.toFloat()) } }
    fun turn() { val p = floor.hand[slot] ?: return; keep(floor.turn(slot)); aim(p.turned()); spin.jump(-90f); spin.to(0f); speaker.play(Blip.TURN) }
    fun swap() {
        val n = floor.swap() ?: run { speaker.play(Blip.NOPE); said = t("Complete mais fileiras para ganhar uma troca."); return }
        remembering(n); said = t("Peças novas na mão."); speaker.play(Blip.COFFEE, volume = 0.5f); slot = 0
    }
    LaunchedEffect(Unit) { if ((floor.score > 0 || floor.cells.any { it != 0 }) && !floor.over) modals.resume(t("Gelatinas"), floor.score, ::fresh) }
    fun menu() = modals.menu(t("Gelatinas"), null, Triple(t("Continuar"), Ic.play) {}, Triple(t("Desfazer o último lance"), Ic.undo, ::undo), Triple(t("Começar outra partida"), Ic.refresh, ::fresh))
    fun lay() {
        val p = floor.hand[slot] ?: return
        val d = floor.place(slot, x, y) ?: run { speaker.play(Blip.NOPE); shake.push(0.35f); return }
        remembering(d.floor); held = false; GameBook.best(GameBook.FLOOR, d.floor.score)
        speaker.play(Blip.TAP, -p.cells.size)
        if (d.rows > 0) {
            shine.light(d); speaker.play(Blip.LINE, min(d.floor.streak - 1 + d.rows - 1, 7))
            val luck = Random.Default; bits.add(*d.cleared.flatMapIndexed { i, cell -> List(2) { Puff((cell % 8 + 0.5f) * CELL, (cell / 8 + 0.5f) * CELL, luck.nextInt(-130, 130).toFloat(), luck.nextInt(-190, 10).toFloat(), FloorArt.INK[d.colors[i] - 1], 0.75f, 2.8f) } }.toTypedArray())
            said = when { d.swap -> t("Você ganhou uma troca de peças."); d.pure > 0 -> t("Tudo de uma cor só! Vale o triplo."); d.rows == 2 -> t("Duas de uma vez!"); d.rows > 2 -> t("{0} de uma vez!", d.rows); d.floor.streak > 1 -> t("{0} lances seguidos!", d.floor.streak); else -> t("Fileira pronta.") }
        } else said = ""
        // O foco segue para a próxima peça da mão.
        if (d.floor.hand[slot] == null) slot = (1..2).map { (slot + it) % 3 }.firstOrNull { d.floor.hand[it] != null } ?: 0
    }
    fun step(by: Int) {
        // Pela mão, pula as peças já usadas; depois delas vêm a troca e o menu.
        var s = slot + by; while (s in 0..2 && floor.hand[s] == null) s += by
        if (s in 0..MENU) { slot = s; speaker.play(Blip.TURN, volume = 0.35f) }
    }

    OnBack(held) { held = false }
    LaunchedEffect(floor) {
        if (floor.over) { delay(1_000); speaker.play(Blip.THUD); modals.menu(t("Não cabe mais nenhuma peça"), t(SORRY[floor.score % SORRY.size]) + " " + t("{0} pontos.", floor.score), Triple(t("Começar outra partida"), Ic.refresh, ::fresh), Triple(t("Desfazer o último lance"), Ic.undo, ::undo)) }
        else if (floor.blocked) { delay(500); said = t("Nenhuma destas cabe. Use uma troca."); slot = SWAP; speaker.play(Blip.NOPE) }
    }

    ToolFrame(t("Gelatinas")) {
        Table(t("Bandeja de gelatinas"), Modifier.fillMaxSize(), repeats = true, onPress = { p ->
            val piece = floor.hand.getOrNull(slot)
            if (held && piece != null) when (p) {
                Press.LEFT -> { x--; aim(piece) }; Press.RIGHT -> { x++; aim(piece) }; Press.UP -> { y--; aim(piece) }; Press.DOWN -> { y++; aim(piece) }
                Press.OK -> lay(); Press.HOLD -> turn()
            } else when (p) {
                Press.LEFT -> step(-1); Press.RIGHT -> step(1)
                Press.UP -> if (slot >= SWAP) slot = floor.hand.indexOfFirst { it != null }.coerceAtLeast(0) else turn()
                Press.DOWN -> if (slot < SWAP) turn()
                Press.HOLD -> if (slot < SWAP) turn()
                Press.OK -> when (slot) { SWAP -> swap(); MENU -> menu(); else -> if (piece != null) { floor.near(piece, x, y)?.let { (a, b) -> x = a; y = b }; aim(piece, jump = true); held = true; speaker.play(Blip.TAP, 7, 0.4f) } }
            }
        }) {
            Row(Modifier.fillMaxSize().padding(start = 24.dp), Arrangement.spacedBy(44.dp), Alignment.CenterVertically) {
                val density = LocalDensity.current.density
                val art = remember(density) { FloorArt(CELL, min(density, 2f)) }
                val faces = remember(floor) { FloorArt.faces(floor.cells) }
                // Uma piscada de vez em quando: a tela só se refaz nesses dois instantes.
                var blink by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) { while (Pulse.pace > 0f) { delay(2_200L + Random.nextInt(3_400)); blink = true; delay(130); blink = false } }
                Ltr {
                    Canvas(Modifier.size((CELL * Floor.SIZE).dp).clip(RoundedCornerShape(12.dp)).border(3.dp, if (held) c.accent.copy(alpha = 0.55f) else c.line, RoundedCornerShape(12.dp))) {
                        shine.now; bits.now
                        scale(density, density, Offset.Zero) {
                            with(art) {
                                floor()
                                val f = floor; val p = if (held) f.hand.getOrNull(slot) else null; val ok = p != null && f.fits(p, x, y)
                                // Os olhos seguem a peça que está passando por cima.
                                board(f.cells, faces, p?.let { Offset((mx.value + it.width / 2f) * CELL, (my.value + it.height / 2f) * CELL) }, blink)
                                if (p != null) {
                                    // Onde ela vai cair e o que ela vai completar.
                                    if (ok) { val (rows, cols) = f.closing(p, x, y); val glow = Color.White.copy(alpha = 0.26f); rows.forEach { r -> drawRect(glow, Offset(0f, r * CELL), Size(8 * CELL, CELL)) }; cols.forEach { q -> drawRect(glow, Offset(q * CELL, 0f), Size(CELL, 8 * CELL)) } }
                                    p.cells.forEach { (a, b) -> drawRoundRect(if (ok) c.accent.copy(alpha = 0.50f) else c.danger.copy(alpha = 0.34f), Offset((x + a) * CELL + 2f, (y + b) * CELL + 2f), Size(CELL - 4f, CELL - 4f), CornerRadius(14f)) }
                                    val up = lift.value; val at = Offset((mx.value + shake.value * 0.25f) * CELL + 5f * up, my.value * CELL - 9f * up); val middle = at + Offset(p.width * CELL / 2, p.height * CELL / 2)
                                    rotate(spin.value, middle) {
                                        p.cells.forEach { (a, b) -> drawRoundRect(Color.Black.copy(alpha = 0.34f), at + Offset(a * CELL - 3f, b * CELL + 11f), Size(CELL, CELL), CornerRadius(14f)) }
                                        piece(p, at.x, at.y, filter = if (ok) null else ColorFilter.tint(Color(0xFFB59A95), BlendMode.Modulate), glad = ok)
                                        if (!ok) p.cells.forEach { (a, b) -> drawRoundRect(c.danger, at + Offset(a * CELL + 1.5f, b * CELL + 1.5f), Size(CELL - 3f, CELL - 3f), CornerRadius(14f), style = Stroke(2.4f)) }
                                    }
                                }
                                shine.spots.forEach { s -> val u = (-s.wait / 0.42f).coerceIn(0f, 1f); one(s.color, s.cell % 8 * CELL, s.cell / 8 * CELL, 1f - u * u); drawRoundRect(Color.White.copy(alpha = (1 - u) * (if (s.wait > 0) 0f else 0.85f)), Offset(s.cell % 8 * CELL + 2f, s.cell / 8 * CELL + 2f), Size(CELL - 4f, CELL - 4f), CornerRadius(14f)) }
                                bits.all.forEach { b -> drawCircle(b.color.copy(alpha = (1 - b.age / b.life).coerceIn(0f, 1f)), b.size, Offset(b.x, b.y)) }
                            }
                        }
                    }
                }
                Column(Modifier.weight(1f).fillMaxHeight().padding(vertical = 2.dp), Arrangement.spacedBy(11.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { Score(t("Pontos"), "${floor.score}", Modifier.weight(1f), strong = true); Score(t("Recorde"), "${GameBook.number(GameBook.FLOOR)}", Modifier.weight(1f)); Score(t("Fileiras"), "${floor.lines}", Modifier.weight(1f)) }
                    Ltr {
                        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
                            for (i in 0..2) {
                                val p = floor.hand[i]; val here = slot == i
                                Box(Modifier.weight(1f).height(112.dp).background(if (here) c.raised else c.surface, RoundedCornerShape(20.dp)).border(if (here) 3.dp else 1.dp, if (here) c.accent else c.line, RoundedCornerShape(20.dp)), Alignment.Center) {
                                    if (p != null && !(held && here)) Canvas(Modifier.fillMaxSize()) {
                                        val s = min(0.54f, min(100f / (p.width * CELL), 92f / (p.height * CELL))); val w = p.width * CELL * s; val h = p.height * CELL * s; val dw = size.width / density; val dh = size.height / density
                                        scale(density, density, Offset.Zero) { rotate(if (here) spin.value else 0f, Offset(dw / 2, dh / 2)) { with(art) { piece(p, (dw - w) / 2, (dh - h) / 2, s, blink = blink) } } }
                                    }
                                }
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) { Pad(t("Trocar as peças ({0})", floor.swaps), Ic.shuffle, slot == SWAP, floor.swaps > 0, Modifier.weight(1.5f)); Pad(t("Menu"), Ic.list, slot == MENU, true, Modifier.weight(1f)) }
                    Txt(said.ifEmpty { t("Complete fileiras e colunas. Sem pressa.") }, Type.heading, if (said.isEmpty()) c.muted else c.text, Modifier.padding(top = 4.dp), lines = 2)
                    Spacer(Modifier.weight(1f))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (held) { Hint(Ic.move, t("As setas levam a peça")); Hint(Ic.cursorClick, t("OK assenta, e segurar OK gira")); Hint(Ic.arrowLeft, t("Voltar devolve a peça para a mão")) }
                        else { Hint(Ic.space, t("Esquerda e direita escolhem a peça")); Hint(Ic.refresh, t("Para cima ou para baixo, ela gira")); Hint(Ic.cursorClick, t("OK pega a peça")) }
                    }
                }
            }
        }
    }
}

/** Um botão da mesa, que acende quando é a vez dele. */
@Composable
private fun Pad(label: String, glyph: Glyph, here: Boolean, usable: Boolean, modifier: Modifier) {
    val c = Fg.c; val ink = if (here) c.onAccent else if (usable) c.text else c.muted
    Row(modifier.height(48.dp).background(if (here) c.accent else c.surface, RoundedCornerShape(24.dp)).padding(horizontal = 18.dp), Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) { Icon(glyph, 18.dp, ink); Txt(label, Type.label, ink, lines = 1) }
}
