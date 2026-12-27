package com.fglauncher.app.write

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Build
import android.text.Editable
import android.text.InputType
import android.text.Layout
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextWatcher
import android.text.style.AlignmentSpan
import android.text.style.LeadingMarginSpan
import android.text.style.MetricAffectingSpan
import android.text.style.StyleSpan
import android.text.style.UnderlineSpan
import android.view.ActionMode
import android.view.Gravity
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import java.io.OutputStream

/** O tipo de um parágrafo, no desenho: tamanho, peso, recuo e o marcador das listas. */
class KindSpan(val kind: Kind, private val density: Float) : MetricAffectingSpan(), LeadingMarginSpan {
    var number = 1
    private val scale = when (kind) { Kind.TITLE -> 1.75f; Kind.HEAD -> 1.38f; Kind.SUB -> 1.15f; Kind.QUOTE -> 0.92f; else -> 1f }
    private val bold = kind == Kind.TITLE || kind == Kind.HEAD || kind == Kind.SUB
    private fun dress(p: TextPaint) { p.textSize *= scale; if (bold) p.isFakeBoldText = true }
    override fun updateMeasureState(p: TextPaint) = dress(p)
    override fun updateDrawState(p: TextPaint) = dress(p)
    override fun getLeadingMargin(first: Boolean): Int = ((when (kind) { Kind.BULLET, Kind.NUMBER -> 26f; Kind.QUOTE -> 60f; else -> 0f }) * density).toInt()
    override fun drawLeadingMargin(c: Canvas, p: Paint, x: Int, dir: Int, top: Int, base: Int, bottom: Int, text: CharSequence, start: Int, end: Int, first: Boolean, l: Layout?) {
        if (!first || kind != Kind.BULLET && kind != Kind.NUMBER || (text as Spanned).getSpanStart(this) != start) return
        val style = p.style; p.style = Paint.Style.FILL
        val s = if (kind == Kind.BULLET) "•" else "$number."
        val w = p.measureText(s); val at = 20f * density
        c.drawText(s, if (dir > 0) x + at - w else x - at, base.toFloat(), p)
        p.style = style
    }
}

/**
 * A folha onde se escreve. É o campo de texto do próprio Android, que já sabe de seleção, área de transferência, desfazer e
 * teclado, e aguenta um texto longo numa TV fraca; aqui ele ganha estilos de parágrafo e de letra.
 */
@SuppressLint("ViewConstructor", "AppCompatCustomView")
class Sheet(c: Context) : EditText(c) {
    private val density = c.resources.displayMetrics.density
    private var quiet = false
    /** O campo do Android já avisa de seleção enquanto nasce, quando nada desta folha existe ainda. */
    private var whole = false
    /** Avisado a cada mudança no texto ou nos estilos. */
    var onEdit: (() -> Unit)? = null
    /** O botão direito, ou a tecla de menu do teclado, pediu o menu. */
    var onMenu: (() -> Unit)? = null
    /** A barrinha do Android, de recortar e copiar, apareceria por cima do texto e do menu daqui, que já faz o mesmo. A escolha continua à vista. */
    override fun startActionMode(f: ActionMode.Callback?, type: Int): ActionMode? = if (type == ActionMode.TYPE_FLOATING) null else super.startActionMode(f, type)
    override fun showContextMenu(): Boolean { (onMenu ?: return super.showContextMenu())(); return true }
    override fun showContextMenu(x: Float, y: Float): Boolean {
        val f = onMenu ?: return super.showContextMenu(x, y)
        // Fora do trecho escolhido, o clique também leva o cursor, como em qualquer editor.
        requestFocus(); val at = getOffsetForPosition(x, y); if (at >= 0 && at !in selectionStart..selectionEnd) setSelection(at)
        f(); return true
    }
    /** Avisado quando o cursor anda: os botões mostram o estilo do lugar. */
    var onPlace: (() -> Unit)? = null
    /** Estilo escolhido para o que vai ser escrito agora; nulo segue a letra anterior. */
    private var pen: Int? = null
    private var added = 0 to 0

    init {
        background = null; gravity = Gravity.TOP or Gravity.START
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN
        setLineSpacing(0f, 1.25f); isVerticalScrollBarEnabled = false
        if (Build.VERSION.SDK_INT >= 26) importantForAutofill = IMPORTANT_FOR_AUTOFILL_NO
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence, a: Int, n: Int, m: Int) = Unit
            override fun onTextChanged(s: CharSequence, a: Int, n: Int, m: Int) { if (!quiet) added = a to a + m }
            override fun afterTextChanged(s: Editable) { if (!quiet) { quiet = true; settle(s); quiet = false; onEdit?.invoke() } }
        })
        whole = true
    }

    /** Depois de cada mudança: o que entrou ganha o estilo da caneta, a lista continua na linha nova e tudo se renumera. */
    private fun settle(s: Editable) {
        val (from, to) = added
        if (to > from && to <= s.length) {
            // Texto colado de uma página traz cores e tamanhos dela; fica só o que o editor conhece.
            for (x in s.getSpans(from, to, Any::class.java)) if (x is android.text.style.CharacterStyle && x !is StyleSpan && x !is UnderlineSpan && x !is KindSpan && s.getSpanFlags(x) and Spanned.SPAN_COMPOSING == 0 && x !is android.text.style.SuggestionSpan) s.removeSpan(x)
            pen?.let { p -> style(s, from, to, p); if (s.subSequence(from, to).contains('\n')) pen = null }
            if (to - from == 1 && s[from] == '\n') enter(s, from)
        }
        paragraphs(s)
    }

    private fun enter(s: Editable, at: Int) {
        val a = lineStart(s, at); val k = kindAt(s, a)
        if ((k == Kind.BULLET || k == Kind.NUMBER) && at == a) { set(s, a, at, Kind.TEXT); s.delete(at, at + 1); return }
        // Depois de um título vem texto comum; depois de um item, outro item.
        val side = sideAt(s, a)
        set(s, at + 1, at + 1, if (k == Kind.BULLET || k == Kind.NUMBER || k == Kind.QUOTE) k else Kind.TEXT); lay(s, at + 1, at + 1, if (k == Kind.TITLE) Side.LEFT else side)
    }

    // ---- Parágrafos ----

    private fun lineStart(s: CharSequence, at: Int): Int { var i = at.coerceIn(0, s.length); while (i > 0 && s[i - 1] != '\n') i--; return i }
    private fun lineEnd(s: CharSequence, at: Int): Int { var i = at.coerceIn(0, s.length); while (i < s.length && s[i] != '\n') i++; return i }

    private fun spanAt(s: Spanned, start: Int) = s.getSpans(start, start, KindSpan::class.java).firstOrNull { s.getSpanStart(it) == start }
    private fun kindAt(s: Spanned, start: Int) = spanAt(s, start)?.kind ?: Kind.TEXT
    private fun sideAt(s: Spanned, start: Int) = when (s.getSpans(start, start, AlignmentSpan.Standard::class.java).firstOrNull { s.getSpanStart(it) == start }?.alignment) { Layout.Alignment.ALIGN_CENTER -> Side.CENTER; Layout.Alignment.ALIGN_OPPOSITE -> Side.RIGHT; else -> Side.LEFT }

    private fun set(s: Editable, a: Int, b: Int, k: Kind) = lines(s, a, b) { i, e -> s.getSpans(i, i, KindSpan::class.java).filter { s.getSpanStart(it) == i }.forEach(s::removeSpan); if (k != Kind.TEXT) s.setSpan(KindSpan(k, density), i, (e + 1).coerceAtMost(s.length), FLAG) }
    private fun lay(s: Editable, a: Int, b: Int, side: Side) = lines(s, a, b) { i, e -> s.getSpans(i, i, AlignmentSpan.Standard::class.java).filter { s.getSpanStart(it) == i }.forEach(s::removeSpan); if (side == Side.CENTER || side == Side.RIGHT) s.setSpan(AlignmentSpan.Standard(if (side == Side.CENTER) Layout.Alignment.ALIGN_CENTER else Layout.Alignment.ALIGN_OPPOSITE), i, (e + 1).coerceAtMost(s.length), FLAG) }

    private inline fun lines(s: Editable, a: Int, b: Int, f: (Int, Int) -> Unit) { var i = lineStart(s, a); while (true) { val e = lineEnd(s, i); f(i, e); if (e >= b || e >= s.length) break; i = e + 1 } }

    /** Cada estilo de parágrafo cobre um parágrafo inteiro, e só um. Apagar uma quebra de linha junta dois, e vale o de cima. */
    private fun paragraphs(s: Editable) {
        for (x in s.getSpans(0, s.length, Any::class.java)) {
            if (x !is KindSpan && x !is AlignmentSpan.Standard) continue
            val a = s.getSpanStart(x); val e = (lineEnd(s, a) + 1).coerceAtMost(s.length)
            if (lineStart(s, a) != a || s.getSpans(a, a, x.javaClass).any { it !== x && s.getSpanStart(it) == a }) { s.removeSpan(x); continue }
            if (s.getSpanEnd(x) != e) s.setSpan(x, a, e, FLAG)
        }
        var n = 0; var i = 0
        while (i <= s.length) { val k = spanAt(s, i); if (k?.kind == Kind.NUMBER) k.number = ++n else n = 0; val e = lineEnd(s, i); if (e >= s.length) break; i = e + 1 }
    }

    // ---- Letras ----

    private fun style(s: Editable, a: Int, b: Int, style: Int) {
        for (bit in listOf(Doc.BOLD, Doc.ITALIC, Doc.UNDER)) put(s, a, b, bit, style and bit != 0)
    }

    private fun mine(x: Any, bit: Int) = when (bit) { Doc.UNDER -> x is UnderlineSpan; Doc.BOLD -> x is StyleSpan && x.style == Typeface.BOLD; else -> x is StyleSpan && x.style == Typeface.ITALIC }
    private fun fresh(bit: Int): Any = when (bit) { Doc.UNDER -> UnderlineSpan(); Doc.BOLD -> StyleSpan(Typeface.BOLD); else -> StyleSpan(Typeface.ITALIC) }

    private fun put(s: Editable, a: Int, b: Int, bit: Int, on: Boolean) {
        var from = a; var to = b
        for (x in s.getSpans(a, b, Any::class.java)) if (mine(x, bit) && s.getSpanFlags(x) and Spanned.SPAN_COMPOSING == 0) {
            val i = s.getSpanStart(x); val e = s.getSpanEnd(x); s.removeSpan(x)
            if (on) { from = minOf(from, i); to = maxOf(to, e) } else { if (i < a) s.setSpan(fresh(bit), i, a, LETTER); if (e > b) s.setSpan(fresh(bit), b, e, LETTER) }
        }
        if (on && to > from) s.setSpan(fresh(bit), from, to, LETTER)
    }

    private fun styleAt(i: Int): Int { val s = text ?: return 0; var r = 0; if (i < 0 || i >= s.length) return 0; for (x in s.getSpans(i, i + 1, Any::class.java)) for (bit in listOf(Doc.BOLD, Doc.ITALIC, Doc.UNDER)) if (mine(x, bit) && s.getSpanStart(x) <= i && s.getSpanEnd(x) > i) r = r or bit; return r }

    /** O estilo no lugar do cursor, ou comum a tudo o que está selecionado. */
    val style: Int get() { val a = selectionStart; val b = selectionEnd; if (a < 0) return 0; if (a == b) return pen ?: styleAt(a - 1); var r = 7; for (i in a until b) r = r and styleAt(i); return r }
    val kind: Kind get() = text?.let { kindAt(it, lineStart(it, selectionStart.coerceAtLeast(0))) } ?: Kind.TEXT
    val side: Side get() = text?.let { sideAt(it, lineStart(it, selectionStart.coerceAtLeast(0))) } ?: Side.LEFT

    fun toggle(bit: Int) {
        val s = text ?: return; val a = selectionStart; val b = selectionEnd; if (a < 0) return
        val on = style and bit == 0
        if (a == b) pen = if (on) style or bit else style and bit.inv() else { put(s, a, b, bit, on); onEdit?.invoke() }
        onPlace?.invoke()
    }

    fun make(k: Kind) { val s = text ?: return; val a = selectionStart.coerceAtLeast(0); set(s, a, selectionEnd.coerceAtLeast(a), if (kind == k) Kind.TEXT else k); paragraphs(s); reflow(s); onEdit?.invoke(); onPlace?.invoke() }
    fun align(d: Side) { val s = text ?: return; val a = selectionStart.coerceAtLeast(0); lay(s, a, selectionEnd.coerceAtLeast(a), d); reflow(s); onEdit?.invoke(); onPlace?.invoke() }

    /** Num parágrafo vazio no fim do texto, o estilo não tem letra onde se apoiar; o desenho precisa ser refeito à força. */
    private fun reflow(@Suppress("UNUSED_PARAMETER") s: Editable) { requestLayout(); invalidate() }

    override fun onSelectionChanged(a: Int, b: Int) { super.onSelectionChanged(a, b); if (!whole) return; if (!quiet && a == b && a != added.second) pen = null; onPlace?.invoke() }

    override fun onKeyDown(code: Int, e: KeyEvent): Boolean {
        if (e.isCtrlPressed && !e.isAltPressed) when (code) { KeyEvent.KEYCODE_B, KeyEvent.KEYCODE_N -> { toggle(Doc.BOLD); return true }; KeyEvent.KEYCODE_I -> { toggle(Doc.ITALIC); return true }; KeyEvent.KEYCODE_U -> { toggle(Doc.UNDER); return true } }
        if (code == KeyEvent.KEYCODE_TAB) { text?.replace(selectionStart.coerceAtLeast(0), selectionEnd.coerceAtLeast(0), "\t"); return true }
        // Apagar no começo de um item tira o marcador antes de juntar as linhas.
        if (code == KeyEvent.KEYCODE_DEL && selectionStart == selectionEnd && kind != Kind.TEXT && lineStart(text!!, selectionStart) == selectionStart) { make(kind); return true }
        return super.onKeyDown(code, e)
    }

    // ---- Entrar e sair ----

    var doc: Doc
        get() = read(text ?: SpannableStringBuilder(""))
        set(d) { quiet = true; setText(spanned(d, density), BufferType.SPANNABLE); quiet = false; pen = null; setSelection(0) }

    private fun read(s: Spanned): Doc {
        val out = ArrayList<Par>(); var i = 0
        while (true) {
            val e = lineEnd(s, i); val marks = ArrayList<Mark>()
            for (x in s.getSpans(i, e, Any::class.java)) { val a = s.getSpanStart(x).coerceAtLeast(i) - i; val b = s.getSpanEnd(x).coerceAtMost(e) - i; if (b <= a || s.getSpanFlags(x) and Spanned.SPAN_COMPOSING != 0) continue; for (bit in listOf(Doc.BOLD, Doc.ITALIC, Doc.UNDER)) if (mine(x, bit)) marks += Mark(a, b, bit) }
            out += Par(s.subSequence(i, e).toString(), kindAt(s, i), sideAt(s, i), Doc.tidy(marks, e - i))
            if (e >= s.length) break; i = e + 1
        }
        return Doc(out)
    }

    companion object {
        private const val FLAG = Spanned.SPAN_INCLUSIVE_EXCLUSIVE
        private const val LETTER = Spanned.SPAN_EXCLUSIVE_INCLUSIVE

        /** O texto com os estilos no desenho do Android; serve à folha e ao PDF. */
        fun spanned(d: Doc, density: Float): SpannableStringBuilder {
            val s = SpannableStringBuilder(); var n = 0
            d.pars.forEachIndexed { i, p ->
                val a = s.length; s.append(p.text)
                for (m in p.marks) { if (m.style and Doc.BOLD != 0) s.setSpan(StyleSpan(Typeface.BOLD), a + m.from, a + m.to, LETTER); if (m.style and Doc.ITALIC != 0) s.setSpan(StyleSpan(Typeface.ITALIC), a + m.from, a + m.to, LETTER); if (m.style and Doc.UNDER != 0) s.setSpan(UnderlineSpan(), a + m.from, a + m.to, LETTER) }
                if (i < d.pars.size - 1) s.append('\n')
                n = if (p.kind == Kind.NUMBER) n + 1 else 0
                if (p.kind != Kind.TEXT) s.setSpan(KindSpan(p.kind, density).apply { number = n }, a, s.length, FLAG)
                if (p.side == Side.CENTER || p.side == Side.RIGHT) s.setSpan(AlignmentSpan.Standard(if (p.side == Side.CENTER) Layout.Alignment.ALIGN_CENTER else Layout.Alignment.ALIGN_OPPOSITE), a, s.length, FLAG)
            }
            return s
        }

        /** Folhas A4, com as margens dos trabalhos escolares: 3 cm em cima e à esquerda, 2 cm embaixo e à direita. */
        fun pdf(d: Doc, out: OutputStream) {
            val w = 595; val h = 842; val left = 85f; val top = 85f; val right = 57f; val bottom = 57f
            val ink = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF000000.toInt(); textSize = 12f; typeface = Typeface.SANS_SERIF }
            val text = spanned(d, 1f)
            val l = StaticLayout.Builder.obtain(text, 0, text.length, ink, (w - left - right).toInt()).setLineSpacing(0f, 1.35f).setIncludePad(false).build()
            val pdf = PdfDocument(); var line = 0; var page = 1; val room = h - top - bottom
            do {
                val from = l.getLineTop(line); var last = line
                while (last + 1 < l.lineCount && l.getLineBottom(last + 1) - from <= room) last++
                val p = pdf.startPage(PdfDocument.PageInfo.Builder(w, h, page).create())
                p.canvas.apply {
                    save(); translate(left, top - from); clipRect(-left, from.toFloat() - 2, w.toFloat(), l.getLineBottom(last).toFloat()); l.draw(this); restore()
                    if (page > 1) drawText("$page", w - right - ink.measureText("$page"), top - 28, ink)
                }
                pdf.finishPage(p); page++; line = last + 1
            } while (line < l.lineCount)
            try { pdf.writeTo(out) } finally { pdf.close() }
        }
    }
}
