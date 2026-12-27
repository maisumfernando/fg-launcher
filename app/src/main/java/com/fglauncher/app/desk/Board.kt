package com.fglauncher.app.desk

import android.view.KeyEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.fglauncher.app.Hub
import com.fglauncher.app.core.I18n
import com.fglauncher.app.core.t
import com.fglauncher.app.system.Clip
import com.fglauncher.app.table.Block
import com.fglauncher.app.table.Book
import com.fglauncher.app.table.Copied
import com.fglauncher.app.table.Formula
import com.fglauncher.app.table.Look
import com.fglauncher.app.table.Names
import com.fglauncher.app.table.Spot
import com.fglauncher.app.table.Style
import com.fglauncher.app.table.Table
import com.fglauncher.app.table.Tongue
import com.fglauncher.app.table.Work
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.File
import java.util.Locale

/** As planilhas guardadas na TV. Cada uma é um arquivo pequeno na pasta do launcher; nada vai para a internet. */
class Trays(hub: Hub) {
    val folder = File(hub.app.filesDir, "planilhas").apply { mkdirs() }
    class Row(val file: File, val name: String, val time: Long)

    @Serializable class Data(val name: String = "", val given: String = "", val source: String = "", val lost: Boolean = false, val on: Int = 0, val tables: List<Book.Leaf> = emptyList())
    @Serializable private class Head(val name: String = "")

    fun list(): List<Row> = folder.listFiles().orEmpty().filter { it.extension == "json" }.sortedByDescending { it.lastModified() }.map { f -> Row(f, runCatching { JSON.decodeFromString(Head.serializer(), f.readText()).name }.getOrDefault(""), f.lastModified()) }
    fun load(f: File): Data? = runCatching { JSON.decodeFromString(Data.serializer(), f.readText()) }.getOrNull()
    fun fresh() = File(folder, "${System.currentTimeMillis()}.json")
    fun save(f: File, x: Data): Boolean = runCatching { val temp = File(f.path + ".novo"); temp.writeText(JSON.encodeToString(Data.serializer(), x)); check(temp.renameTo(f)) }.isSuccess

    private companion object { val JSON = kotlinx.serialization.json.Json { ignoreUnknownKeys = true; encodeDefaults = false } }
}

/**
 * A planilha aberta numa janela: a folha à vista, o que está escolhido, o que se escreve agora e a rolagem. As medidas são em
 * pontos da janela, e o desenho as multiplica. Guarda sozinha, pouco depois de a pessoa parar de mexer.
 */
class Board(val hub: Hub, private val desk: Desk, private val w: Win) {
    val trays = Trays(hub); val locale: Locale = I18n.locale; val tongue = Tongue.of(locale)
    var work = Work(Book(), tongue, locale); private set
    val book get() = work.book
    var on by mutableIntStateOf(0); private set
    val table: Table get() = book.tables[on.coerceIn(0, book.tables.size - 1)]
    /** Muda a cada vez que o desenho precisa ser refeito. Só quem desenha e os botões o leem. */
    var tick by mutableIntStateOf(0); private set
    fun redraw() { tick++ }
    /** Muda quando a folha só rola. Quem não depende do lugar não precisa saber. */
    var roll by mutableIntStateOf(0); private set

    // ---- Abrir e guardar ----

    var file by mutableStateOf(File("")); private set
    var source by mutableStateOf(""); private set
    var lost by mutableStateOf(false); private set
    var saved by mutableStateOf(true)
    var turn by mutableIntStateOf(0)
    var name = ""
    /** A folha que está ganhando outro nome no rodapé, ou -1. */
    var naming by mutableIntStateOf(-1)
    private var job: Job? = null

    /** O nome que a pessoa deu ou o primeiro texto da primeira folha. */
    val title: String get() = name.ifEmpty { first(book) }

    suspend fun open(f: File) { flush(); val x = withContext(Dispatchers.IO) { trays.load(f)?.let { it to Book.of(it.tables) } }; if (x == null) { fresh(); return }; file = f; name = x.first.given; source = x.first.source; lost = x.first.lost; show(x.second, x.first.on) }
    fun fresh(b: Book = Book(arrayListOf(Table(t("Folha {0}", 1)))), called: String = "", from: String = "") { flush(); file = trays.fresh(); name = called; source = from; lost = b.lost; show(b, 0) }

    private fun show(b: Book, i: Int) {
        edit = null; slot?.put(""); work = Work(b, tongue, locale); on = i.coerceIn(0, b.tables.size - 1); r = 0; c = 0; r2 = 0; c2 = 0; sx = 0f; sy = 0f; saved = true; lay()
        w.arg = file.path; w.title = title.ifEmpty { t("Planilha nova") }; desk.save(); turn++; tick++
    }

    private fun data() = Trays.Data(title, name, source, lost, on) to book.twin()
    private fun whole(x: Pair<Trays.Data, Book>) = Trays.Data(x.first.name, x.first.given, x.first.source, x.first.lost, x.first.on, x.second.leaves())

    /** Algo mudou nas casas: refaz as contas, o desenho e, daqui a pouco, o arquivo. */
    fun changed() {
        cache.clear(); if (on >= book.tables.size) on = book.tables.size - 1; lay(); tick++; saved = false; job?.cancel()
        job = hub.scope.launch { delay(900); val x = data(); val f = file; w.title = title.ifEmpty { t("Planilha nova") }; val now = tick; withContext(Dispatchers.IO) { trays.save(f, whole(x)) }.let { if (now == tick || !it) saved = it; if (!it) full() }; turn++ }
    }
    private fun full() = hub.toast(t("A TV está sem espaço e a planilha não foi guardada"))

    /** Guarda agora, antes de trocar de planilha ou de fechar. */
    fun flush(): Boolean { end(); job?.cancel(); if (saved) return true; saved = trays.save(file, whole(data())); if (!saved) full(); return saved }

    // ---- As medidas ----

    var row = 24f
    var sx = 0f; private set
    var sy = 0f; private set
    /** Onde a folha está na tela. */
    var where: androidx.compose.ui.layout.LayoutCoordinates? = null
    /** O tamanho da área das casas, sem os cabeçalhos. */
    var vw = 600f; var vh = 300f
    private val xs = FloatArray(Spot.COLS + 1)
    val pen = android.text.TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textSize = 13f }

    /** A largura do campo em que se escreve: cresce com o texto até a borda da janela. */
    val slotWide: Float get() { val e = edit ?: return 0f; val w = width(e.c); return maxOf(w, minOf(pen.measureText(text) + 18f, vw - (left(e.c) - sx))) }

    private fun lay() { val t = table; for (c in 0 until Spot.COLS) xs[c + 1] = xs[c] + (t.wide[c] ?: WIDE) }
    init { lay() }
    fun left(c: Int) = xs[c.coerceIn(0, Spot.COLS)]
    fun width(c: Int) = xs[c + 1] - xs[c]
    fun colAt(x: Float): Int { var a = 0; var b = Spot.COLS - 1; while (a < b) { val m = (a + b + 1) / 2; if (xs[m] <= x) a = m else b = m - 1 }; return a }
    fun rowAt(y: Float): Int = (y / row).toInt().coerceIn(0, Spot.ROWS - 1)

    /** A largura em que tudo o que está na coluna aparece. */
    fun fit(c: Int) { val t = table; pen(t, c, 480, 5_000) { shown(it, c) } }
    /** Um arquivo sem larguras, como o csv, ganha as que mostram o começo dele. Pode correr fora da tela. */
    fun fit(b: Book) = b.tables.forEach { t -> if (t.wide.isEmpty()) for (c in 0 until minOf(t.cols, 40)) pen(t, c, 260, 300) { r -> t[r, c]?.let { x -> Look.show(x.n ?: x.b ?: x.t, x.s, tongue, locale) }.orEmpty() } }
    private fun pen(t: Table, c: Int, most: Int, rows: Int, text: (Int) -> String) { val p = android.text.TextPaint(pen); var x = 0f; for (r in 0 until minOf(t.rows, rows)) { val s = text(r); if (s.isEmpty()) continue; Ruled.dress(p, t[r, c]?.s ?: 0); x = maxOf(x, p.measureText(s.substringBefore('\n'))) }; if (x > 0f) t.wide[c] = (x + 18f).toInt().coerceIn(44, most) }
    /** Um número que não caberia alarga a coluna: ninguém precisa saber o que é um "####". */
    private fun roomy(b: Block) { val t = table; val z = work.clip(t, b); if (z.rows * z.cols > 3_000) return; val p = android.text.TextPaint(pen); for (c in z.c1..z.c2) { var x = 0f; for (r in z.r1..z.r2) if (value(r, c) is Double) { Ruled.dress(p, t[r, c]?.s ?: 0); x = maxOf(x, p.measureText(work.shown(t, r, c)) + 14f) }; if (x > (t.wide[c] ?: WIDE)) t.wide[c] = x.toInt().coerceAtMost(260) + 1 } }
    fun widen(c: Int, v: Float) { table.wide[c] = v.toInt().coerceIn(20, 900); lay(); tick++ }

    fun scroll(dx: Float, dy: Float) { val t = table; val ex = left(maxOf(t.cols + 6, c2 + 4, 26).coerceAtMost(Spot.COLS)); val ey = maxOf(t.rows + 40, minOf(r2, Spot.ROWS - 2) + 10, 100).coerceAtMost(Spot.ROWS) * row; val x = (sx + dx).coerceIn(0f, (ex - vw).coerceAtLeast(0f)); val y = (sy + dy).coerceIn(0f, (ey - vh).coerceAtLeast(0f)); if (x != sx || y != sy) { sx = x; sy = y; roll++ } }
    fun reveal(r: Int, c: Int) { val x = left(c); val e = left(c + 1); if (x < sx || e - x > vw) sx = x else if (e > sx + vw) sx = e - vw; val y = r * row; if (y < sy) sy = y else if (y + row > sy + vh) sy = y + row - vh; sy = sy.coerceAtLeast(0f) }

    /** Uma casa pronta para desenhar: o que mostra, de que tipo é e a largura, contada em letras de tamanho 1. */
    class Seen(val text: String, val value: Any?) { val line = text.substringBefore('\n'); var wide = -1f }
    private val cache = HashMap<Int, Seen>()
    /** Fica lembrado até algo mudar: rolar a folha não refaz as contas nem as medidas. */
    fun seen(r: Int, c: Int): Seen? { val k = Spot.key(r, c); return cache[k] ?: table.cells[k]?.takeIf { !it.empty }?.let { Seen(work.shown(table, r, c), value(r, c)).also { x -> cache[k] = x } } }
    fun shown(r: Int, c: Int): String = seen(r, c)?.text.orEmpty()
    fun value(r: Int, c: Int): Any? = work.calc.value(on, r, c)

    // ---- O que está escolhido ----

    var r = 0; private set
    var c = 0; private set
    var r2 = 0; private set
    var c2 = 0; private set
    val sel get() = Block.of(r, c, r2, c2)
    /** A coluna em que uma fila de Tabs começou: o Enter volta para ela. */
    private var home = -1

    fun pick(b: Block, show: Boolean = true) { r = b.r1; c = b.c1; r2 = b.r2; c2 = b.c2; home = -1; if (show) { reveal(r2.coerceAtMost(r + 200), c2.coerceAtMost(c + 50)); reveal(r, c) }; tick++ }
    fun go(nr: Int, nc: Int, extend: Boolean = false) { r2 = nr.coerceIn(0, Spot.ROWS - 1); c2 = nc.coerceIn(0, Spot.COLS - 1); if (!extend) { r = r2; c = c2 }; reveal(r2, c2); tick++ }
    /** Leva a outra ponta da seleção, sem mexer na rolagem de quem escolhe colunas ou linhas inteiras. */
    fun reach(nr: Int, nc: Int) { val a = nr.coerceIn(0, Spot.ROWS - 1); val b = nc.coerceIn(0, Spot.COLS - 1); if (a != r2 || b != c2) { r2 = a; c2 = b; tick++ } }

    /** Ctrl com seta: até a beira do que está preenchido. */
    private fun jump(dr: Int, dc: Int, extend: Boolean) {
        val t = table; val a = maxOf(t.rows - 1, 0); val b = maxOf(t.cols - 1, 0); var y = if (extend) r2 else r; var x = if (extend) c2 else c
        fun full(p: Int, q: Int) = t[p, q]?.empty == false
        fun out(p: Int, q: Int) = p < 0 || q < 0 || p > a && dr > 0 || q > b && dc > 0
        if (out(y + dr, x + dc)) { if (dr < 0) y = 0; if (dc < 0) x = 0 } else if (full(y, x) && full(y + dr, x + dc)) while (!out(y + dr, x + dc) && full(y + dr, x + dc)) { y += dr; x += dc } else { y += dr; x += dc; while (!out(y + dr, x + dc) && !full(y, x)) { y += dr; x += dc } }
        go(y, x, extend)
    }

    fun turn(i: Int) { if (i == on) return; val e = edit; if (e != null && !(aims() || on != e.sheet)) end(); on = i; if (e == null || edit == null) { r = 0; c = 0; r2 = 0; c2 = 0 }; sx = 0f; sy = 0f; cache.clear(); lay(); tick++ }

    // ---- Escrever ----

    /** A casa em que se escreve. [typed] diz se a pessoa começou digitando por cima, e então as setas terminam a escrita. */
    class Edit(val sheet: Int, val r: Int, val c: Int, val first: String, val typed: Boolean)
    var edit by mutableStateOf<Edit?>(null); private set
    var text by mutableStateOf(""); private set
    /** Os nomes de contas que começam com o que foi escrito. */
    var words by mutableStateOf(emptyList<String>()); private set
    var slot: Slot? = null

    private fun now() = Look.edit(table[r, c], tongue, locale)
    /** O que a barra de cima mostra. */
    val line: String get() = if (edit != null) text else now()

    /** O campo mudou pelas mãos da pessoa. A primeira letra numa casa parada começa uma escrita nova. */
    fun wrote(s: String) { if (edit == null) { if (s.isEmpty()) return; edit = Edit(on, r, c, now(), true); r2 = r; c2 = c; reveal(r, c) }; text = s; a = -1; mark = null; seek(); tick++ }
    fun begin(content: String? = null) { if (edit != null) return; val n = now(); edit = Edit(on, r, c, n, content != null); r2 = r; c2 = c; text = content ?: n; reveal(r, c); slot?.put(text); slot?.requestFocus(); seek(); tick++ }

    /** Termina a escrita. Devolve falso se não havia nenhuma. */
    fun end(keep: Boolean = true): Boolean {
        val e = edit ?: return false; val s = slot?.text?.toString() ?: text; edit = null; slot?.put(""); text = ""; a = -1; mark = null; words = emptyList()
        if (on != e.sheet) { on = e.sheet; cache.clear(); lay(); reveal(e.r, e.c) }; r = e.r; c = e.c; r2 = r; c2 = c
        // Escrever encerra a cópia, e o tracejado em volta dela some. Ctrl+V ainda cola o que foi copiado, como texto.
        if (keep && s != e.first) { work.type(table, r, c, s); held = null; roomy(sel); changed() } else tick++
        return true
    }
    private fun step(dr: Int, dc: Int) { end(); if (dc != 0) { val h = if (home < 0) c else home; go(r, c + dc); home = h } else { val h = home; go(r + dr, if (h >= 0 && dr > 0) h else c); home = -1 } }
    fun next() = step(1, 0)

    /** Procura os nomes de contas que combinam com a palavra antes do cursor. */
    private fun seek() { val s = text; val p = slot?.selectionStart ?: s.length; val m = if (s.startsWith("=")) Regex("""(?<![\p{L}\d.$!'"])([\p{L}][\p{L}.]*)$""").find(s.take(p.coerceIn(0, s.length))) else null; words = if (m == null || s.take(m.range.first).count { it == '"' } % 2 == 1) emptyList() else Names.like(m.value, tongue).take(6).let { l -> if (l.size == 1 && l[0].equals(m.value, true)) emptyList() else l } }
    fun take(word: String) { val s = slot ?: return; val p = s.selectionStart.coerceIn(0, text.length); val from = Regex("""[\p{L}.]+$""").find(text.take(p))?.range?.first ?: p; val open = text.getOrNull(p) == '('; val new = text.take(from) + word + (if (open) "" else "(") + text.drop(p); text = new; words = emptyList(); s.put(new, from + word.length + 1); tick++ }

    // ---- Apontar casas enquanto se escreve uma conta ----

    private var a = -1; private var z = -1
    private var m1 = 0; private var n1 = 0
    /** O pedaço apontado agora. */
    var mark: Block? = null; private set
    private var m2 = 0; private var n2 = 0

    /** Um clique numa casa põe o endereço dela na conta? Só onde um endereço cabe. */
    fun aims(): Boolean {
        if (edit == null || !text.startsWith("=")) return false; val s = slot ?: return false; val p = s.selectionStart; if (p != s.selectionEnd || p > text.length) return false
        if (a >= 0 && p == z) return true
        val before = text.take(p); if (before.count { it == '"' } % 2 == 1) return false
        return before.trimEnd().lastOrNull()?.let { it in "=(+-*/^&<>;,:×÷" } == true
    }
    fun aim(y: Int, x: Int, extend: Boolean = false, end: Pair<Int, Int> = y to x) {
        val s = slot ?: return; val e = edit ?: return; val p = s.selectionStart; if (a < 0 || p != z) { a = p; z = p }
        if (!extend) { m1 = y; n1 = x }; m2 = end.first.coerceIn(0, Spot.ROWS - 1); n2 = end.second.coerceIn(0, Spot.COLS - 1); val b = Block.of(m1, n1, m2, n2); mark = b
        val name = when { b.r1 == 0 && b.r2 == Spot.ROWS - 1 -> Spot.letters(b.c1) + ":" + Spot.letters(b.c2); b.c1 == 0 && b.c2 == Spot.COLS - 1 -> "${b.r1 + 1}:${b.r2 + 1}"; else -> b.name }
        val full = (if (on != e.sheet) Formula.quote(table.name) + "!" else "") + name; text = text.replaceRange(a, z, full); z = a + full.length; words = emptyList(); s.put(text, z); tick++
    }
    private fun aimBy(dr: Int, dc: Int, extend: Boolean) { val b = mark; val y = if (b == null) r else m2; val x = if (b == null) c else n2; val ny = (y + dr).coerceIn(0, Spot.ROWS - 1); val nx = (x + dc).coerceIn(0, Spot.COLS - 1); aim(ny, nx, extend && b != null); reveal(ny, nx) }

    /** Os endereços da conta que está sendo escrita, para a folha mostrar cada um com uma cor. */
    fun hints(): List<Block> {
        val e = edit ?: return emptyList(); if (!text.startsWith("=")) return emptyList()
        return Formula.cut(text.drop(1), tongue).filter { it.k == com.fglauncher.app.table.K.REF }.mapNotNull { k ->
            val sheet = k.s.substringBeforeLast('!', ""); if ((if (sheet.isEmpty()) e.sheet else book.tables.indexOfFirst { it.name.equals(Formula.sheetOf(sheet), true) }) != on) return@mapNotNull null
            val p = k.s.substringAfterLast('!').split(':').map { Formula.place(it) ?: return@mapNotNull null }; val f = p.first(); val l = p.last()
            Block.of(if (f.first < 0) 0 else f.first, if (f.second < 0) 0 else f.second, if (l.first < 0) Spot.ROWS - 1 else l.first, if (l.second < 0) Spot.COLS - 1 else l.second)
        }
    }

    // ---- O que os botões fazem ----

    /** A aparência da casa ativa. */
    val style: Int get() = table[r, c]?.s ?: 0
    fun paint(f: (Int) -> Int) { end(); work.style(table, sel, f); roomy(sel); changed() }
    fun toggle(bit: Int) { val on = style and bit == 0; paint { if (on) it or bit else it and bit.inv() } }
    fun wipe() { work.clear(table, sel); changed() }
    fun undo() { if (end(false)) return; back(work.undo()) }
    fun redo() { end(); back(work.redo()) }
    private fun back(x: Pair<Int, Block>?) { if (on >= book.tables.size) on = book.tables.size - 1; if (x != null) { on = x.first; changed(); pick(x.second) } else changed() }

    /** Soma ou outra conta de um clique. Sem números por perto, começa a conta e espera a pessoa apontar as casas. */
    fun total(name: String) { end(); val b = work.total(table, sel, name); if (b != null) { roomy(b); changed(); pick(b) } else { r2 = r; c2 = c; begin("=" + Names.show(name, tongue) + "(") } }

    fun copy(cut: Boolean = false) { val x = work.copy(table, sel, cut); held = x; Clip.copy(hub.app, x.text); tick++ }
    fun paste(values: Boolean = false) {
        end(); val s = Clip.read(hub.app); val h = held?.takeIf { s == null || s == it.text.take(200_000) }
        val b = if (h != null && !(values && h.table !in book.tables)) work.paste(table, sel, h, values) else work.paste(table, sel, s ?: return)
        if (h?.cut == true) held = null; roomy(b); changed(); pick(b)
    }
    fun sort(up: Boolean) { end(); val was = sel; val b = work.sort(table, was, c, up); changed(); if (was.rows > 1) pick(b, false) }
    /** Abre ou tira linhas ou colunas inteiras, tantas quantas estão escolhidas. */
    fun grow(rows: Boolean, open: Boolean) { end(); val b = sel; val n = (if (rows) b.rows else b.cols).coerceAtMost(500); work.grow(table, rows, if (rows) b.r1 else b.c1, if (open) n else -n); changed(); go(b.r1, b.c1) }
    fun fill(to: Block) { val b = sel; if (to != b) { work.fill(table, b, to); roomy(to); changed(); pick(to, false) } }

    fun addSheet() { end(); on = work.add(t("Folha {0}", book.tables.size + 1)); r = 0; c = 0; r2 = 0; c2 = 0; sx = 0f; sy = 0f; changed() }
    fun dropSheet(i: Int) { end(); work.drop(i); on = on.coerceAtMost(book.tables.size - 1); r = 0; c = 0; r2 = 0; c2 = 0; changed() }
    fun nameSheet(i: Int, s: String) { end(); work.rename(i, s); changed() }

    // ---- O teclado ----

    fun key(e: KeyEvent): Boolean {
        if (slot?.hasFocus() != true) return false
        val code = e.keyCode; val ctrl = e.isCtrlPressed; val shift = e.isShiftPressed
        if (e.isAltPressed || e.isMetaPressed) { if (e.isAltPressed && code == KeyEvent.KEYCODE_EQUALS && edit == null) { total("SUM"); return true }; return false }
        val dr = if (code == KeyEvent.KEYCODE_DPAD_UP) -1 else if (code == KeyEvent.KEYCODE_DPAD_DOWN) 1 else 0; val dc = if (code == KeyEvent.KEYCODE_DPAD_LEFT) -1 else if (code == KeyEvent.KEYCODE_DPAD_RIGHT) 1 else 0; val arrow = dr != 0 || dc != 0
        val enter = code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER
        edit?.let { ed ->
            when {
                enter -> step(if (shift) -1 else 1, 0)
                code == KeyEvent.KEYCODE_TAB -> words.firstOrNull()?.let(::take) ?: step(0, if (shift) -1 else 1)
                code == KeyEvent.KEYCODE_ESCAPE -> if (words.isNotEmpty()) words = emptyList() else end(false)
                arrow && !ctrl && (ed.typed || a >= 0) && aims() -> aimBy(dr, dc, shift)
                arrow && !ctrl && ed.typed && !text.startsWith("=") -> { end(); go(r + dr, c + dc) }
                else -> return false
            }
            return true
        }
        val t = table; val y = if (shift) r2 else r; val x = if (shift) c2 else c
        when {
            enter || code == KeyEvent.KEYCODE_TAB -> { if (enter) step(if (shift) -1 else 1, 0) else step(0, if (shift) -1 else 1); return true }
            arrow -> if (ctrl) jump(dr, dc, shift) else go(y + dr, x + dc, shift)
            code == KeyEvent.KEYCODE_PAGE_DOWN -> go(y + (vh / row).toInt(), x, shift); code == KeyEvent.KEYCODE_PAGE_UP -> go(y - (vh / row).toInt(), x, shift)
            code == KeyEvent.KEYCODE_MOVE_HOME -> go(if (ctrl) 0 else y, 0, shift); code == KeyEvent.KEYCODE_MOVE_END -> go(if (ctrl) maxOf(t.rows - 1, 0) else y, maxOf(t.cols - 1, 0), shift)
            code == KeyEvent.KEYCODE_F2 -> begin(); code == KeyEvent.KEYCODE_DEL && !ctrl -> begin(""); code == KeyEvent.KEYCODE_FORWARD_DEL -> wipe()
            code == KeyEvent.KEYCODE_ESCAPE -> if (held != null) { held = null; tick++ } else return false
            ctrl -> when (code) {
                KeyEvent.KEYCODE_C, KeyEvent.KEYCODE_INSERT -> copy(); KeyEvent.KEYCODE_X -> copy(true); KeyEvent.KEYCODE_V -> paste(shift); KeyEvent.KEYCODE_Z -> if (shift) redo() else undo(); KeyEvent.KEYCODE_Y -> redo()
                KeyEvent.KEYCODE_B, KeyEvent.KEYCODE_N -> toggle(Style.BOLD); KeyEvent.KEYCODE_I -> toggle(Style.ITALIC); KeyEvent.KEYCODE_D -> { work.down(table, sel); changed() }
                KeyEvent.KEYCODE_A -> { val b = work.around(t, r, c); pick(if (b.one || b == sel) Block(0, 0, Spot.ROWS - 1, Spot.COLS - 1) else b, false) }
                else -> return false
            }
            else -> return false
        }
        home = -1
        return true
    }

    companion object {
        const val WIDE = 92; const val HEAD = 24f; const val SIDE = 42f
        /** O último pedaço copiado, com contas e aparência. Vale entre janelas. */
        var held: Copied? = null
        private fun first(b: Book) = b.tables[0].let { t -> (0..4).firstNotNullOfOrNull { r -> (0..5).firstNotNullOfOrNull { c -> t[r, c]?.t?.trim()?.takeIf { it.isNotEmpty() } } } }?.take(48).orEmpty()
    }
}
