package com.fglauncher.app.desk

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Build
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.ActionMode
import android.view.Gravity
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import com.fglauncher.app.table.Block
import com.fglauncher.app.table.Book
import com.fglauncher.app.table.Err
import com.fglauncher.app.table.Papers
import com.fglauncher.app.table.Spot
import com.fglauncher.app.table.Style
import com.fglauncher.app.table.Table
import com.fglauncher.app.table.Tongue
import com.fglauncher.app.table.Work
import java.io.OutputStream
import java.util.Locale
import kotlin.math.ceil

/** As cores da folha, tiradas do tema. */
class Inks(val back: Int, val head: Int, val line: Int, val text: Int, val soft: Int, val accent: Int, val danger: Int, val dark: Boolean)

/**
 * Desenha a folha direto na tela, e só as casas à vista: uma planilha de milhares de linhas custa o mesmo que uma pequena,
 * e a TV não guarda nada além do que mostra.
 */
class Ruled(private val b: Board) {
    private val fill = Paint(); private val line = Paint(); private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val pen = android.text.TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val box = RectF()

    fun draw(k: Canvas, w: Float, h: Float, d: Float, size: Float, ink: Inks, pull: Block?) {
        val t = b.table; val side = Board.SIDE * d; val head = Board.HEAD * d; val row = b.row * d; val sx = b.sx * d; val sy = b.sy * d
        fun x(c: Int) = side + b.left(c) * d - sx
        fun y(r: Int) = head + r * row - sy
        val c0 = b.colAt(b.sx); val r0 = b.rowAt(b.sy); val c1 = b.colAt(b.sx + (w - side) / d); val r1 = b.rowAt(b.sy + (h - head) / d)
        val thin = maxOf(1f, d * 0.7f); val pad = 6f * d
        k.save(); k.clipRect(side, head, w, h)
        fill.color = ink.back; k.drawRect(side, head, w, h, fill)
        for (r in r0..r1) for (c in c0..c1) { val f = Style.fill(t[r, c]?.s ?: continue); if (f != 0) { fill.color = tint(f, ink.dark); k.drawRect(x(c), y(r), x(c + 1), y(r + 1), fill) } }
        line.color = ink.line; line.strokeWidth = thin
        for (r in r0..r1) { val e = y(r + 1); k.drawLine(side, e, w, e, line) }
        for (c in c0..c1) { val e = x(c + 1); k.drawLine(e, head, e, h, line) }
        // As letras. Um texto comprido segue pelas casas vazias ao lado; um número que não cabe vira ###.
        pen.textSize = size; val base = row / 2 - (pen.ascent() + pen.descent()) / 2
        for (r in r0..r1) for (c in (c0 - 8).coerceAtLeast(0)..c1) {
            val z = b.seen(r, c) ?: continue; var s = z.line; if (s.isEmpty()) continue; val v = z.value; if (c < c0 && v !is String) continue
            val cell = t[r, c] ?: continue; dress(pen, cell.s); if (z.wide < 0f) z.wide = pen.measureText(s) / size; pen.color = if (v is Err) ink.danger else if (Style.fill(cell.s) != 0 && !ink.dark) DARK else ink.text
            var a = x(c); var e = x(c + 1); val room = e - a - 2 * pad; val wide = z.wide * size; val way = Style.side(cell.s).let { if (it != 0) it else if (v is Double) 3 else if (v is String) 1 else 2 }
            if (wide > room && v !is String) { if (v is Double) { s = "#".repeat((room / pen.measureText("#")).toInt().coerceAtLeast(1)) } }
            else if (wide > room) {
                if (way != 3) { var n = c + 1; while (n < Spot.COLS && e - a - 2 * pad < wide && n <= c1 && t[r, n]?.empty != false) { e = x(++n) } }
                if (way != 1) { var n = c - 1; while (n >= 0 && e - a - 2 * pad < wide && n >= c0 - 8 && t[r, n]?.empty != false) { a = x(n--) } }
                if (e <= side) continue
                // A linha entre as casas some sob o texto que passa por cima dela.
                if (e > x(c + 1)) { line.color = ink.back; var n = c + 1; while (x(n) < e - 1) { if (Style.fill(t[r, n]?.s ?: 0) == 0) k.drawLine(x(n), y(r) + thin, x(n), y(r + 1) - thin, line); n++ }; line.color = ink.line }
            } else if (c < c0) continue
            val at = when (way) { 3 -> e - pad - minOf(wide, e - a - 2 * pad).let { if (s[0] == '#' && v is Double) pen.measureText(s) else it }; 2 -> (a + e - wide) / 2; else -> a + pad }
            if (wide > e - a - 2 * pad) { k.save(); k.clipRect(a, y(r), e - 2 * thin, y(r + 1)); k.drawText(s, at, y(r) + base, pen); k.restore() } else k.drawText(s, at, y(r) + base, pen)
        }
        pen.typeface = Typeface.SANS_SERIF; pen.isFakeBoldText = false
        // O que está escolhido, com a casa ativa em claro.
        val s = b.sel; val on = b.edit == null
        fun frame(z: Block, o: Float = 0f) { box.set(x(z.c1).coerceAtLeast(-9_999f) - o, y(z.r1).coerceAtLeast(-9_999f) - o, x(z.c2 + 1).coerceAtMost(w + 99_999f) + o, y(z.r2 + 1).coerceAtMost(h + 99_999f) + o) }
        if (!s.one && on) { fill.color = ink.accent and 0xFFFFFF or 0x24000000; frame(s); k.save(); k.clipRect(box); k.save(); frame(Block(b.r, b.c, b.r, b.c)); if (Build.VERSION.SDK_INT >= 26) k.clipOutRect(box); k.drawRect(side, head, w, h, fill); k.restore(); k.restore() }
        edge.strokeWidth = 2f * d; edge.pathEffect = null; edge.color = ink.accent
        if (on) { frame(s); k.drawRect(box, edge); val g = 3.5f * d; fill.color = ink.back; k.drawRect(box.right - g - d, box.bottom - g - d, box.right + g + d, box.bottom + g + d, fill); fill.color = ink.accent; k.drawRect(box.right - g, box.bottom - g, box.right + g, box.bottom + g, fill) }
        else b.edit?.let { e -> if (e.sheet == b.on) { box.set(x(e.c), y(e.r), x(e.c) + b.slotWide * d, y(e.r + 1)); k.drawRect(box, edge) } }
        if (pull != null) { edge.pathEffect = DashPathEffect(floatArrayOf(5 * d, 4 * d), 0f); frame(pull); k.drawRect(box, edge) }
        Board.held?.let { c -> if (c.table === t && on) { edge.pathEffect = DashPathEffect(floatArrayOf(5 * d, 4 * d), 0f); edge.strokeWidth = 1.6f * d; frame(c.at, 1.5f * d); k.drawRect(box, edge) } }
        b.hints().forEachIndexed { i, z -> val hue = HUES[i % HUES.size]; edge.pathEffect = null; edge.strokeWidth = 1.8f * d; edge.color = hue; fill.color = hue and 0xFFFFFF or 0x22000000; frame(z); k.drawRect(box, fill); k.drawRect(box, edge) }
        k.restore()
        // Os cabeçalhos ficam parados.
        fill.color = ink.head; k.drawRect(0f, 0f, w, head, fill); k.drawRect(0f, head, side, h, fill)
        pen.textSize = size * 0.88f; pen.textAlign = Paint.Align.CENTER; val up = head / 2 - (pen.ascent() + pen.descent()) / 2; val mid = row / 2 - (pen.ascent() + pen.descent()) / 2
        k.save(); k.clipRect(side, 0f, w, head)
        for (c in c0..c1) { val hit = c in s.c1..s.c2; if (hit) { fill.color = ink.accent and 0xFFFFFF or 0x33000000; k.drawRect(x(c), 0f, x(c + 1), head, fill) }; pen.color = if (hit) ink.text else ink.soft; k.drawText(Spot.letters(c), (x(c) + x(c + 1)) / 2, up, pen); k.drawLine(x(c + 1), head * 0.25f, x(c + 1), head * 0.75f, line) }
        k.restore(); k.save(); k.clipRect(0f, head, side, h)
        for (r in r0..r1) { val hit = r in s.r1..s.r2; if (hit) { fill.color = ink.accent and 0xFFFFFF or 0x33000000; k.drawRect(0f, y(r), side, y(r + 1), fill) }; pen.color = if (hit) ink.text else ink.soft; k.drawText("${r + 1}", side / 2, y(r) + mid, pen) }
        k.restore(); pen.textAlign = Paint.Align.LEFT
        k.drawLine(0f, head, w, head, line); k.drawLine(side, 0f, side, h, line)
        thumbs(k, w, h, d, ink, t)
    }

    /** Onde se está na folha, quando ela é maior que a janela. */
    private fun thumbs(k: Canvas, w: Float, h: Float, d: Float, ink: Inks, t: Table) {
        fill.color = ink.soft and 0xFFFFFF or 0x73000000; val g = 4 * d
        val tall = maxOf((t.rows + 2) * b.row, b.sy + b.vh); if (tall > b.vh * 1.01f) { val top = Board.HEAD * d; val all = h - top; val l = maxOf(all * b.vh / tall, 26 * d); val y = top + (all - l) * (b.sy / (tall - b.vh)); k.drawRoundRect(w - g - 2 * d, y, w - 2 * d, y + l, g, g, fill) }
        val wide = maxOf(b.left((t.cols + 1).coerceAtMost(Spot.COLS)), b.sx + b.vw); if (wide > b.vw * 1.01f) { val left = Board.SIDE * d; val all = w - left; val l = maxOf(all * b.vw / wide, 26 * d); val x = left + (all - l) * (b.sx / (wide - b.vw)); k.drawRoundRect(x, h - g - 2 * d, x + l, h - 2 * d, g, g, fill) }
    }

    companion object {
        const val DARK = 0xFF1C1B1A.toInt()
        val HUES = intArrayOf(0xFF2F7FD0.toInt(), 0xFFD0602F.toInt(), 0xFF2F9A62.toInt(), 0xFF9A4FC0.toInt(), 0xFFC03F6A.toInt())
        /** A cor de fundo de uma casa. No tema escuro, a mesma cor bem funda, para a letra clara continuar legível. */
        fun tint(i: Int, dark: Boolean): Int { val f = Papers.FILLS[i]; if (!dark) return f; val h = FloatArray(3); android.graphics.Color.colorToHSV(f, h); h[1] = if (i == 7) 0f else (h[1] * 2.2f).coerceIn(0.35f, 0.6f); h[2] = if (i == 7) 0.34f else 0.38f; return android.graphics.Color.HSVToColor(h) }
        fun dress(p: Paint, s: Int) { val i = s and Style.ITALIC != 0; val f = if (s and Style.BOLD != 0) (if (i) STRONG_LEAN else STRONG) else if (i) LEAN else Typeface.SANS_SERIF; if (p.typeface !== f) p.typeface = f }
        private val STRONG = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD); private val LEAN = Typeface.create(Typeface.SANS_SERIF, Typeface.ITALIC); private val STRONG_LEAN = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD_ITALIC)

        /** Folhas A4 com a planilha inteira: deitadas se ela for larga, encolhida até dois terços e, se ainda não couber, em mais páginas. */
        fun pdf(book: Book, g: Tongue, l: Locale, out: OutputStream) {
            val work = Work(book, g, l); val pdf = PdfDocument(); var page = 0; val pen = Paint(Paint.ANTI_ALIAS_FLAG); val line = Paint().apply { color = 0xFFBBBBBB.toInt(); strokeWidth = 0.5f }; val fill = Paint()
            book.tables.forEachIndexed { i, t ->
                val rows = t.rows; val cols = t.cols; if (rows == 0 && (i > 0 || book.tables.size > 1)) return@forEachIndexed
                val xs = FloatArray(cols + 1); for (c in 0 until cols) xs[c + 1] = xs[c] + (t.wide[c] ?: Board.WIDE) * 0.75f
                val lie = xs[cols] > 595 - 72; val w = if (lie) 842 else 595; val h = if (lie) 595 else 842; val m = 36f; val room = w - 2 * m
                val k = (room / xs[cols].coerceAtLeast(1f)).coerceIn(0.66f, 1f); val row = 18f; val per = ((h - 2 * m - 14) / (row * k)).toInt()
                var c0 = 0
                do {
                    var c1 = c0; while (c1 + 1 < cols && (xs[c1 + 2] - xs[c0]) * k <= room) c1++
                    for (part in 0 until ceil(rows / per.toFloat()).toInt().coerceAtLeast(1)) {
                        val p = pdf.startPage(PdfDocument.PageInfo.Builder(w, h, ++page).create()); val z = p.canvas; val r0 = part * per; val r1 = minOf(rows, r0 + per) - 1
                        if (book.tables.count { it.rows > 0 } > 1) { pen.typeface = Typeface.SANS_SERIF; pen.textSize = 9f; pen.color = 0xFF666666.toInt(); z.drawText(t.name, m, m - 8, pen) }
                        z.save(); z.translate(m, m); z.scale(k, k); z.translate(-(xs.getOrElse(c0) { 0f }), -r0 * row)
                        for (r in r0..r1) for (c in c0..minOf(c1, cols - 1)) { val f = Style.fill(t[r, c]?.s ?: continue); if (f != 0) { fill.color = Papers.FILLS[f]; z.drawRect(xs[c], r * row, xs[c + 1], (r + 1) * row, fill) } }
                        for (r in r0..r1 + 1) z.drawLine(xs[c0.coerceAtMost(cols)], r * row, xs[(c1 + 1).coerceAtMost(cols)], r * row, line)
                        for (c in c0..(c1 + 1).coerceAtMost(cols)) z.drawLine(xs[c], r0 * row, xs[c], (r1 + 1) * row, line)
                        for (r in r0..r1) for (c in c0..minOf(c1, cols - 1)) { val x = t[r, c] ?: continue; if (x.empty) continue; val v = work.calc.value(i, r, c); val s = work.shown(t, r, c).substringBefore('\n'); dress(pen, x.s); pen.textSize = 10f; pen.color = 0xFF000000.toInt()
                            val wide = pen.measureText(s); val way = Style.side(x.s).let { if (it != 0) it else if (v is Double) 3 else if (v is String) 1 else 2 }; var e = xs[c + 1]; if (way == 1) { var n = c + 1; while (n <= c1 && n < cols && e - xs[c] - 8 < wide && t[r, n]?.empty != false) e = xs[++n] }
                            z.save(); z.clipRect(xs[c], r * row, e, (r + 1) * row); z.drawText(s, when (way) { 3 -> xs[c + 1] - 4 - wide; 2 -> (xs[c] + xs[c + 1] - wide) / 2; else -> xs[c] + 4 }, r * row + 12.6f, pen); z.restore() }
                        z.restore(); pdf.finishPage(p)
                    }
                    c0 = c1 + 1
                } while (c0 < cols)
            }
            if (page == 0) pdf.finishPage(pdf.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create()))
            try { pdf.writeTo(out) } finally { pdf.close() }
        }
    }
}

/**
 * O campo em que se escreve uma casa. Há um só para a planilha toda: parado, ele fica escondido e com o foco, e a primeira
 * letra, venha do teclado, do celular ou da voz, já começa a escrita. Por ser um campo do Android, os acentos e os teclados
 * de outros idiomas funcionam como em qualquer outro.
 */
class Slot(c: Context, private val b: Board) : EditText(c) {
    private var quiet = true
    private var whole = false
    var onMenu: (() -> Unit)? = null

    init {
        setPadding(0, 0, 0, 0); isSingleLine = true; gravity = Gravity.CENTER_VERTICAL or Gravity.LEFT; showSoftInputOnFocus = false; isFocusableInTouchMode = true
        setRawInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS); imeOptions = EditorInfo.IME_ACTION_NEXT or EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN
        importantForAutofill = IMPORTANT_FOR_AUTOFILL_NO; textDirection = TEXT_DIRECTION_FIRST_STRONG_LTR; if (Build.VERSION.SDK_INT >= 26) defaultFocusHighlightEnabled = false
        addTextChangedListener(object : TextWatcher { override fun beforeTextChanged(s: CharSequence, a: Int, n: Int, m: Int) = Unit; override fun onTextChanged(s: CharSequence, a: Int, n: Int, m: Int) = Unit; override fun afterTextChanged(s: Editable) { if (!quiet) b.wrote(s.toString().replace('\n', ' ')) } })
        setOnEditorActionListener { _, _, e -> if (e == null) b.next(); true }
        quiet = false; whole = true
    }

    /** Troca o texto sem parecer que a pessoa escreveu. */
    fun put(s: String, at: Int = s.length) { quiet = true; setText(s); setSelection(at.coerceIn(0, s.length)); quiet = false }
    /** Abre o teclado da tela, para quem está só com o controle. Com um teclado de verdade ligado, ele não aparece. */
    fun ask() { requestFocus(); post { context.getSystemService(InputMethodManager::class.java).showSoftInput(this, 0) } }

    /** A barrinha do Android, de recortar e copiar, apareceria por cima do texto e do menu daqui, que já faz o mesmo. A escolha continua à vista. */
    override fun startActionMode(f: ActionMode.Callback?, type: Int): ActionMode? = if (type == ActionMode.TYPE_FLOATING) null else super.startActionMode(f, type)
    override fun showContextMenu(): Boolean { (onMenu ?: return super.showContextMenu())(); return true }
    override fun showContextMenu(x: Float, y: Float): Boolean { val f = onMenu ?: return super.showContextMenu(x, y); val at = getOffsetForPosition(x, y); if (whole && at >= 0 && at !in selectionStart..selectionEnd) setSelection(at); f(); return true }
}
