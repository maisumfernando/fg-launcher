package com.fglauncher.app.football

/** Um endereço dentro de uma célula: o artigo a que leva e o que está escrito nele. */
internal class Link(val title: String, val text: String)

internal class Cell(val head: Boolean, val span: Int, val down: Int, val tag: String) {
    val raw = StringBuilder()
    val links = ArrayList<Link>()
    /** O que está em negrito, que nas chaves é quem passou. */
    val strong = StringBuilder()
    val text: String by lazy { tidy(raw) }
    val lines: List<String> by lazy { raw.split('\n').map(::tidy).filter { it.isNotEmpty() } }
}

/** Uma tabela da página, com o caminho de títulos até ela e o rótulo solto logo acima, que é onde se escreve "Ida" e "Volta". */
internal class Grid(val kind: String, val path: List<String>, val leg: String) {
    val rows = ArrayList<ArrayList<Cell>>()
    val head: List<String> get() = rows.firstOrNull()?.map { it.text }.orEmpty()

    /** As células no lugar em que aparecem: a que ocupa várias linhas ou colunas se repete em cada uma. */
    fun laid(): List<List<Cell?>> {
        val out = ArrayList<ArrayList<Cell?>>()
        rows.forEachIndexed { r, row ->
            while (out.size <= r) out += ArrayList<Cell?>()
            var c = 0
            for (cell in row) {
                while (c < out[r].size && out[r][c] != null) c++
                for (dy in 0 until minOf(cell.down, rows.size - r)) {
                    while (out.size <= r + dy) out += ArrayList<Cell?>()
                    val l = out[r + dy]
                    for (dx in 0 until cell.span) { while (l.size <= c + dx) l += null; l[c + dx] = cell }
                }
                c += cell.span
            }
        }
        return out
    }
}

/** Uma caixa de jogo da Wikipédia em inglês, que não é uma tabela só. */
internal class Box(val path: List<String>) { var day = ""; val time = StringBuilder(); var fevent: Grid? = null; val side = StringBuilder(); val place = StringBuilder() }

/** Marcas que ficam no texto de uma célula para dizer o que o desenho ao lado de um minuto é: um cartão ou um gol. */
internal const val CARD = '\u0001'
internal const val GOAL = '\u0002'

private fun tidy(s: CharSequence): String {
    val out = StringBuilder(s.length); var gap = false
    for (ch in s) if (ch == CARD || ch == GOAL) continue else if (ch == ' ' || ch == '\n' || ch == '\t' || ch == '\r' || ch == '\u00a0' || ch == '\u2009' || ch == '\u202f' || ch == '\u200b' || ch == '\ufeff') gap = out.isNotEmpty() else { if (gap) out.append(' '); gap = false; out.append(ch) }
    return out.toString()
}

/**
 * Lê uma página da Wikipédia já montada, e guarda só as tabelas, as caixas de jogo e os títulos que levam a elas. As páginas são
 * grandes, e a TV é modesta: passa-se uma vez pelo texto, sem montar a árvore inteira nem usar expressões regulares no caminho.
 */
internal class Page(private val s: String, private val say: (String) -> String? = { it }) {
    val grids = ArrayList<Grid>()
    val boxes = ArrayList<Box>()

    private val path = arrayOfNulls<String>(7)
    private var heading: StringBuilder? = null
    private var level = 0
    private var leg = ""
    private var label: StringBuilder? = null
    private val open = ArrayList<Grid>()
    private val cells = ArrayList<Cell?>()
    private var link: Pair<String, StringBuilder>? = null
    private var bold = 0
    private var box: Box? = null
    /** Dentro de uma caixa: a peça que se está lendo e em que profundidade de [depth] ela acaba. */
    private var piece = ""; private var pieceEnd = 0; private var depth = 0; private var boxEnd = 0
    /** Um pedaço que não se lê: estilo, nota de rodapé, texto escondido. */
    private var mute = ""; private var muted = 0

    init { read() }

    private fun where() = path.mapNotNull { it?.let(say) }

    private fun read() {
        var i = 0; val n = s.length
        while (i < n) {
            val lt = s.indexOf('<', i)
            if (lt < 0) { put(i, n); break }
            if (lt > i) put(i, lt)
            if (s.startsWith("<!--", lt)) { i = s.indexOf("-->", lt).let { if (it < 0) n else it + 3 }; continue }
            val gt = close(lt, n); if (gt < 0) break
            if (s[lt + 1] == '/') end(name(lt + 2, gt)) else { val t = name(lt + 1, gt); start(t, lt, gt, s[gt - 1] == '/' || t in VOID) }
            i = gt + 1
        }
    }

    /** O fim da marca que começa em [lt]: um sinal de maior entre aspas não conta. */
    private fun close(lt: Int, n: Int): Int {
        var i = lt + 1; var q = ' '
        while (i < n) { val c = s[i]; if (q != ' ') { if (c == q) q = ' ' } else if (c == '"' || c == '\'') q = c else if (c == '>') return i; i++ }
        return -1
    }

    private fun name(from: Int, to: Int): String { var i = from; while (i < to && (s[i].isLetterOrDigit() || s[i] == '-')) i++; return s.substring(from, i).lowercase() }

    private fun attr(key: String, lt: Int, gt: Int): String {
        var i = lt
        while (true) {
            i = s.indexOf(key, i + 1); if (i < 0 || i >= gt) return ""
            val e = i + key.length
            if (s[i - 1].isWhitespace() && e < gt && s[e] == '=') { val q = s[e + 1]; if (q != '"' && q != '\'') return s.substring(e + 1, minOf(gt, s.indexOfAny(charArrayOf(' ', '>'), e).let { if (it < 0) gt else it })); val z = s.indexOf(q, e + 2); return if (z in 0..gt) s.substring(e + 2, z) else "" }
        }
    }

    private fun put(from: Int, to: Int) {
        if (mute.isNotEmpty()) return
        val h = heading; val l = label; val b = box; val c = cells.lastOrNull()
        if (h == null && l == null && c == null && (b == null || piece.isEmpty())) return
        val t = decode(from, to)
        if (h != null) h.append(t) else if (l != null) l.append(t) else if (c != null) { c.raw.append(t); if (bold > 0 || c.head) c.strong.append(t); link?.second?.append(t) } else if (b != null && piece.isNotEmpty()) (when (piece) { "time" -> b.time; "place" -> b.place; else -> b.side }).append(t) else l?.append(t)
    }

    private fun decode(from: Int, to: Int): String {
        if (s.indexOf('&', from).let { it < 0 || it >= to }) return s.substring(from, to)
        val out = StringBuilder(to - from); var i = from
        while (i < to) {
            val c = s[i]
            if (c != '&') { out.append(c); i++; continue }
            val e = s.indexOf(';', i); if (e < 0 || e >= to || e - i > 9) { out.append(c); i++; continue }
            val w = s.substring(i + 1, e)
            val code = if (w.startsWith("#x") || w.startsWith("#X")) w.substring(2).toIntOrNull(16) else if (w.startsWith("#")) w.substring(1).toIntOrNull() else NAMED[w]
            if (code == null) { out.append(c); i++ } else { out.appendCodePoint(code); i = e + 1 }
        }
        return out.toString()
    }

    private fun start(t: String, lt: Int, gt: Int, alone: Boolean) {
        if (mute.isNotEmpty()) { if (t == mute && !alone) muted++; return }
        if (!alone && box != null && t == "div") depth++
        when (t) {
            "style", "script" -> if (!alone) { mute = t; muted = 1 }
            "sup", "span", "div" -> {
                val k = attr("class", lt, gt)
                if (!alone && (t == "sup" && "reference" in k || "navbar" in k || "sortkey" in k || "mw-editsection" in k || "noprint" in k && t == "span" || t != "div" && "bday" !in k && "display:none" in attr("style", lt, gt).replace(" ", ""))) {
                    if (t == "span" && s.startsWith("<span class=\"bday", s.indexOf('<', gt + 1).coerceAtLeast(0))) return
                    if (t == "div" && box != null) depth--
                    mute = t; muted = 1; return
                }
                if (t == "div") {
                    if (k == "footballbox" || k.startsWith("footballbox ")) { box = Box(where()); depth = 1; boxEnd = 0; piece = "" }
                    else if (box != null) { if ("fdate" in k) piece("day") else if ("ftime" in k) piece("time") else if (piece.isEmpty() && "location" == attr("itemprop", lt, gt)) piece("place") }
                    cells.lastOrNull()?.raw?.append('\n')
                } else if ("fb-goal" in k) cells.lastOrNull()?.raw?.append(GOAL)
                else if ("bday" in k) box?.let { b -> val e = s.indexOf('<', gt); if (e > 0) b.day = s.substring(gt + 1, e).trim() }
            }
            "h1", "h2", "h3", "h4", "h5", "h6" -> if (open.isEmpty()) { heading = StringBuilder(); level = t[1] - '0' }
            "dt" -> label = StringBuilder()
            "table" -> { open += Grid(attr("class", lt, gt), where(), leg); cells += null }
            "tr" -> open.lastOrNull()?.rows?.add(ArrayList())
            "td", "th" -> open.lastOrNull()?.let { g ->
                if (g.rows.isEmpty()) g.rows += ArrayList<Cell>()
                val cell = Cell(t == "th", attr("colspan", lt, gt).toIntOrNull()?.coerceIn(1, 60) ?: 1, attr("rowspan", lt, gt).toIntOrNull()?.coerceIn(1, 400) ?: 1, attr("class", lt, gt))
                g.rows.last() += cell; cells[cells.lastIndex] = cell; bold = 0
            }
            "br", "hr", "li", "p" -> { cells.lastOrNull()?.raw?.append('\n') }
            "b", "strong" -> bold++
            "a" -> cells.lastOrNull()?.let { cell ->
                val to = attr("href", lt, gt)
                if (("File:" in to || "Ficheiro:" in to) && (to.contains("card", true) || "Cart" in to)) cell.raw.append(CARD) else if ("occerball" in to) cell.raw.append(GOAL)
                link = title(to) to StringBuilder()
            }
        }
    }

    private fun piece(what: String) { piece = what; pieceEnd = depth }

    private fun end(t: String) {
        if (mute.isNotEmpty()) { if (t == mute && --muted == 0) mute = ""; return }
        when (t) {
            "h1", "h2", "h3", "h4", "h5", "h6" -> heading?.let { h -> path[level] = tidy(h); for (i in level + 1..6) path[i] = null; heading = null; leg = "" }
            "dt" -> { label?.let { leg = tidy(it) }; label = null }
            "td", "th" -> { if (cells.isNotEmpty()) cells[cells.lastIndex] = null; link = null; bold = 0 }
            "table" -> if (open.isNotEmpty()) { val g = open.removeAt(open.lastIndex); cells.removeAt(cells.lastIndex); bold = 0; if (box != null && "fevent" in g.kind) box!!.fevent = g else grids += g }
            "li", "p" -> cells.lastOrNull()?.raw?.append('\n')
            "b", "strong" -> if (bold > 0) bold--
            "a" -> { link?.let { (to, words) -> val w = tidy(words); if (w.isNotEmpty() && to.isNotEmpty()) cells.lastOrNull()?.links?.add(Link(to, w)) }; link = null }
            "div" -> {
                cells.lastOrNull()?.raw?.append('\n')
                val b = box ?: return
                if (piece.isNotEmpty() && depth == pieceEnd) { if (piece == "place") b.place.append('\n'); piece = "" }
                if (--depth == boxEnd) { boxes += b; box = null; piece = "" }
            }
        }
    }

    /** O nome do artigo a que um endereço da Wikipédia leva, também quando ele ainda não foi escrito. */
    private fun title(href: String): String {
        val raw = if (href.startsWith("/wiki/") || href.startsWith("https://pt.wikipedia.org/wiki/")) href.substringAfter("/wiki/").substringBefore('#') else if ("redlink=1" in href) href.substringAfter("title=").substringBefore('&') else return ""
        val t = runCatching { java.net.URLDecoder.decode(raw.replace("+", "%2B").replace("&amp;", "&"), "UTF-8") }.getOrDefault(raw).replace('_', ' ')
        return if (t.startsWith("Ficheiro:") || t.startsWith("File:") || t.startsWith("Especial:") || t.startsWith("Special:")) "" else t
    }

    private companion object {
        val VOID = setOf("br", "hr", "img", "link", "meta", "input", "wbr", "col", "area", "source", "base", "embed", "track", "param")
        val NAMED = mapOf("amp" to 38, "lt" to 60, "gt" to 62, "quot" to 34, "apos" to 39, "nbsp" to 160, "ndash" to 8211, "mdash" to 8212, "minus" to 8722, "thinsp" to 8201, "times" to 215)
    }
}
