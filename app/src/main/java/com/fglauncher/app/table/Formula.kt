package com.fglauncher.app.table

import java.text.DecimalFormatSymbols
import java.util.Locale

/** Como a pessoa escreve uma conta: a vírgula ou o ponto das casas decimais e os nomes das funções no idioma dela. */
class Tongue(val dot: Char, val pt: Boolean, val locale: Locale = Locale.ROOT) {
    /** O que separa as partes de uma função: ponto e vírgula onde a vírgula é das casas decimais. */
    val sep get() = if (dot == ',') ';' else ','
    companion object {
        /** Como fica guardado, igual ao arquivo do Excel. */
        val FILE = Tongue('.', false)
        fun of(l: Locale) = Tongue(DecimalFormatSymbols.getInstance(l).decimalSeparator.let { if (it == ',' || it == '٫') ',' else '.' }, l.language == "pt", l)
    }
}

enum class K { NUM, STR, NAME, REF, OP, OPEN, CLOSE, SEP, BOOL, ERR, GAP, ODD }
class Tok(val k: K, val s: String)

/** Os nomes das funções, em inglês e em português. As duas formas são aceitas; na tela aparece a do idioma. */
object Names {
    private const val ALL = "SUM SOMA|AVERAGE MÉDIA|MIN MÍNIMO|MAX MÁXIMO|COUNT CONT.NÚM|COUNTA CONT.VALORES|COUNTBLANK CONTAR.VAZIO|COUNTIF CONT.SE|COUNTIFS CONT.SES|SUMIF SOMASE|SUMIFS SOMASES|AVERAGEIF MÉDIASE|AVERAGEIFS MÉDIASES|IF SE|IFS SES|AND E|OR OU|NOT NÃO|TRUE VERDADEIRO|FALSE FALSO|IFERROR SEERRO|IFNA SENÃODISP|SWITCH PARÂMETRO|" +
        "ROUND ARRED|ROUNDUP ARREDONDAR.PARA.CIMA|ROUNDDOWN ARREDONDAR.PARA.BAIXO|INT INT|TRUNC TRUNCAR|ABS ABS|SQRT RAIZ|POWER POTÊNCIA|MOD MOD|PRODUCT MULT|SUMPRODUCT SOMARPRODUTO|PI PI|EXP EXP|LN LN|LOG LOG|LOG10 LOG10|SIGN SINAL|CEILING TETO|FLOOR ARREDMULTB|RAND ALEATÓRIO|RANDBETWEEN ALEATÓRIOENTRE|SIN SEN|COS COS|TAN TAN|RADIANS RADIANOS|DEGREES GRAUS|" +
        "MEDIAN MED|MODE MODO|STDEV DESVPAD|STDEV.S DESVPAD.A|STDEV.P DESVPAD.P|VAR VAR|LARGE MAIOR|SMALL MENOR|RANK ORDEM|RANK.EQ ORDEM.EQ|" +
        "TODAY HOJE|NOW AGORA|DAY DIA|MONTH MÊS|YEAR ANO|DATE DATA|WEEKDAY DIA.DA.SEMANA|DAYS DIAS|EDATE DATAM|EOMONTH FIMMÊS|DATEDIF DATADIF|NETWORKDAYS DIATRABALHOTOTAL|HOUR HORA|MINUTE MINUTO|SECOND SEGUNDO|TIME TEMPO|DATEVALUE DATA.VALOR|" +
        "CONCATENATE CONCATENAR|CONCAT CONCAT|TEXTJOIN UNIRTEXTO|LEFT ESQUERDA|RIGHT DIREITA|MID EXT.TEXTO|LEN NÚM.CARACT|UPPER MAIÚSCULA|LOWER MINÚSCULA|PROPER PRI.MAIÚSCULA|TRIM ARRUMAR|SUBSTITUTE SUBSTITUIR|SEARCH LOCALIZAR|FIND PROCURAR|TEXT TEXTO|VALUE VALOR|REPT REPT|EXACT EXATO|" +
        "VLOOKUP PROCV|HLOOKUP PROCH|INDEX ÍNDICE|MATCH CORRESP|XLOOKUP PROCX|CHOOSE ESCOLHER|ROW LIN|COLUMN COL|ROWS LINS|COLUMNS COLS|" +
        "PMT PGTO|FV VF|PV VP|NPER NPER|RATE TAXA|ISBLANK ÉCÉL.VAZIA|ISNUMBER ÉNÚM|ISTEXT ÉTEXTO|ISERROR ÉERROS|ISNA É.NÃO.DISP|NA NÃO.DISP"
    private val pt = ALL.split('|').associate { val (a, b) = it.split(' '); a to b }
    private fun bare(s: String) = java.text.Normalizer.normalize(s.uppercase(Locale.ROOT), java.text.Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")
    private val back = HashMap<String, String>().apply { pt.forEach { (a, b) -> put(bare(b), a) }; pt.keys.forEach { put(it, it) } }
    val known: Set<String> get() = pt.keys
    /** O nome guardado de uma função, venha ela em português ou em inglês, com ou sem acento. */
    fun file(s: String): String { val u = s.uppercase(Locale.ROOT).removePrefix("_XLFN.").removePrefix("_XLWS.").removePrefix("COM.MICROSOFT.").removePrefix("ORG.LIBREOFFICE.").removePrefix("ORG.OPENOFFICE."); return back[bare(u)] ?: u }
    fun show(s: String, tongue: Tongue) = if (tongue.pt) pt[s] ?: s else s
    val errors = listOf("#DIV/0!" to "#DIV/0!", "#VALUE!" to "#VALOR!", "#REF!" to "#REF!", "#NAME?" to "#NOME?", "#N/A" to "#N/D", "#NUM!" to "#NÚM!", "#CYCLE!" to "#CICLO!")
    /** As que começam pela letra ou palavra escrita, para o editor sugerir. */
    fun like(s: String, tongue: Tongue): List<String> { val b = bare(s); return pt.keys.filter { it != "TRUE" && it != "FALSE" }.map { show(it, tongue) }.filter { bare(it).startsWith(b) }.sortedBy { !it.startsWith(s, true) } }
}

object Formula {
    private val REF = Regex("""(?:(?:'(?:[^']|'')+'|[\p{L}_][\p{L}\d_.]*|\d+)!)?(?:\$?[A-Za-z]{1,3}\$?\d+(?::\$?[A-Za-z]{1,3}\$?\d+)?|\$?[A-Za-z]{1,3}:\$?[A-Za-z]{1,3}|\$?\d+:\$?\d+)(?![\p{L}\d_(.!])""")
    private val THOUSANDS = Regex("""\d{1,3}(?:\.\d{3})+(?:,\d+)?""")
    private val WORD = Regex("""[\p{L}_][\p{L}\d_.]*""")

    /** Separa uma conta em pedaços. Nunca falha: o que não entende sai como [K.ODD]. */
    fun cut(s: String, g: Tongue): List<Tok> {
        val out = ArrayList<Tok>(); var i = 0
        val num = Regex(if (g.dot == ',') """\d{1,3}(?:\.\d{3})+(?:,\d+)?(?!\d)|\d+(?:[.,]\d+)?(?:[eE][+-]?\d+)?|,\d+""" else """\d+(?:\.\d*)?(?:[eE][+-]?\d+)?|\.\d+""")
        while (i < s.length) {
            val ch = s[i]
            if (ch.isWhitespace()) { var e = i; while (e < s.length && s[e].isWhitespace()) e++; out += Tok(K.GAP, s.substring(i, e)); i = e; continue }
            if (ch == '"') { var e = i + 1; val b = StringBuilder(); while (e < s.length) { if (s[e] == '"') { if (s.getOrNull(e + 1) == '"') { b.append('"'); e += 2; continue }; break }; b.append(s[e]); e++ }; out += Tok(K.STR, b.toString()); i = e + 1; continue }
            if (ch == '#') { val e = Names.errors.firstOrNull { s.startsWith(it.first, i, true) || s.startsWith(it.second, i, true) }; if (e != null) { val n = if (s.startsWith(e.first, i, true)) e.first.length else e.second.length; out += Tok(K.ERR, e.first); i += n; continue } }
            REF.matchAt(s, i)?.let { m -> out += Tok(K.REF, m.value.uppercaseRef()); i = m.range.last + 1; return@let 1 } ?: run {
                val w = WORD.matchAt(s, i); val n = num.matchAt(s, i)
                when {
                    w != null -> { val v = w.value; var e = w.range.last + 1; while (e < s.length && s[e] == ' ') e++
                        if (s.getOrNull(e) == '(') out += Tok(K.NAME, Names.file(v)) else when (v.uppercase(Locale.ROOT)) { "VERDADEIRO", "TRUE" -> out += Tok(K.BOOL, "TRUE"); "FALSO", "FALSE" -> out += Tok(K.BOOL, "FALSE"); else -> out += Tok(K.ODD, v) }
                        i = w.range.last + 1 }
                    n != null -> { out += Tok(K.NUM, (if (g.dot == ',' && THOUSANDS.matches(n.value)) n.value.replace(".", "") else n.value).replace(',', '.').let { if (it.startsWith('.')) "0$it" else it }); i = n.range.last + 1 }
                    ch == '(' -> { out += Tok(K.OPEN, "("); i++ }
                    ch == ')' -> { out += Tok(K.CLOSE, ")"); i++ }
                    ch == ';' || ch == ',' -> { out += Tok(K.SEP, ","); i++ }
                    ch == '<' && s.getOrNull(i + 1) in setOf('=', '>') -> { out += Tok(K.OP, s.substring(i, i + 2)); i += 2 }
                    ch == '>' && s.getOrNull(i + 1) == '=' -> { out += Tok(K.OP, ">="); i += 2 }
                    ch in "+-*/^&=<>%" -> { out += Tok(K.OP, "$ch"); i++ }
                    ch == '×' -> { out += Tok(K.OP, "*"); i++ }
                    ch == '÷' -> { out += Tok(K.OP, "/"); i++ }
                    ch == '−' -> { out += Tok(K.OP, "-"); i++ }
                    else -> { out += Tok(K.ODD, "$ch"); i++ }
                }
            }
        }
        return out
    }
    private fun String.uppercaseRef() = substringBeforeLast('!', "").let { if (it.isEmpty()) uppercase(Locale.ROOT) else "$it!" + substringAfterLast('!').uppercase(Locale.ROOT) }

    fun join(l: List<Tok>, g: Tongue): String = l.joinToString("") { x -> when (x.k) {
        K.NUM -> if (g.dot == ',') x.s.replace('.', ',') else x.s
        K.STR -> "\"" + x.s.replace("\"", "\"\"") + "\""
        K.NAME -> Names.show(x.s, g)
        K.SEP -> "${g.sep}"
        K.BOOL -> if (g.pt) (if (x.s == "TRUE") "VERDADEIRO" else "FALSO") else x.s
        K.ERR -> if (g.pt) Names.errors.first { it.first == x.s }.second else x.s
        else -> x.s
    } }

    /** Do jeito que a pessoa escreveu para o jeito guardado, e de volta. Sem o sinal de igual. */
    fun file(s: String, g: Tongue) = join(cut(s, g).let(::close), Tongue.FILE)
    fun show(s: String, g: Tongue) = join(cut(s, Tongue.FILE), g)

    /** Parênteses que ficaram abertos no fim se fecham sozinhos. */
    private fun close(l: List<Tok>): List<Tok> { val n = l.count { it.k == K.OPEN } - l.count { it.k == K.CLOSE }; return if (n > 0) l + List(n) { Tok(K.CLOSE, ")") } else l }

    // ---- Mudar os endereços ----

    private val ONE = Regex("""(\$?)([A-Z]{1,3})(\$?)(\d+)"""); private val COL = Regex("""(\$?)([A-Z]{1,3})"""); private val ROW = Regex("""(\$?)(\d+)""")

    private fun each(f: String, own: Boolean?, table: String, go: (String) -> String?): String = join(cut(f, Tongue.FILE).map { x ->
        if (x.k != K.REF) return@map x
        val sheet = x.s.substringBeforeLast('!', ""); val spot = x.s.substringAfterLast('!')
        if (own != null && !(if (sheet.isEmpty()) own else sheetOf(sheet).equals(table, true))) return@map x
        val to = go(spot) ?: return@map Tok(K.ERR, "#REF!")
        Tok(K.REF, if (sheet.isEmpty()) to else "$sheet!$to")
    }, Tongue.FILE)

    fun sheetOf(s: String) = s.removeSurrounding("'").replace("''", "'")
    fun quote(name: String) = if (Regex("""[\p{L}_][\p{L}\d_]*""").matches(name) && Spot.of(name) == null) name else "'" + name.replace("'", "''") + "'"

    /** Uma folha mudou de nome. */
    fun rename(f: String, old: String, new: String): String = join(cut(f, Tongue.FILE).map { x -> if (x.k == K.REF && '!' in x.s && sheetOf(x.s.substringBeforeLast('!')).equals(old, true)) Tok(K.REF, quote(new) + "!" + x.s.substringAfterLast('!')) else x }, Tongue.FILE)

    /** A mesma conta em outro lugar: o que não tem cifrão anda junto. */
    fun shift(f: String, dr: Int, dc: Int): String = if (dr == 0 && dc == 0 || f.isEmpty()) f else each(f, null, "") { s -> move(s) { r, c, fr, fc -> (if (fr || r < 0) r else r + dr) to (if (fc || c < 0) c else c + dc) } }

    /** Linhas ou colunas entraram ([by] positivo) ou saíram a partir de [at]: os endereços se ajeitam. */
    fun stretch(f: String, own: Boolean, table: String, rows: Boolean, at: Int, by: Int): String = if (f.isEmpty()) f else each(f, own, table) { s ->
        val ends = s.split(':'); val gone = at until at - by
        fun fix(v: Int, end: Int): Int? = when { v < 0 || v < at -> v; by > 0 -> v + by; v !in gone -> v + by; ends.size == 1 -> null; end == 0 -> at; else -> at - 1 }
        val parts = ends.mapIndexed { i, p -> val (r, c) = place(p) ?: return@each s; val nr = if (rows) fix(r, i) ?: return@each null else r; val nc = if (rows) c else fix(c, i) ?: return@each null; Triple(p, nr, nc) }
        if (parts.size == 2 && (if (rows) parts[1].second < parts[0].second else parts[1].third < parts[0].third)) return@each null
        parts.joinToString(":") { (p, r, c) -> write(p, r, c) }
    }

    /** Linha e coluna de "A1", "$A$1", "A" ou "1"; -1 para o que falta. */
    fun place(p: String): Pair<Int, Int>? { ONE.matchEntire(p)?.let { return it.groupValues[4].toInt() - 1 to Spot.column(it.groupValues[2]) }; COL.matchEntire(p)?.let { return -1 to Spot.column(it.groupValues[2]) }; ROW.matchEntire(p)?.let { return it.groupValues[2].toInt() - 1 to -1 }; return null }
    private fun write(p: String, r: Int, c: Int): String { val a = if (p.startsWith('$') && c >= 0) "$" else ""; val b = if (r >= 0 && (p.lastIndexOf('$') > 0 || c < 0 && p.startsWith('$'))) "$" else ""; return a + (if (c >= 0) Spot.letters(c) else "") + b + if (r >= 0) "${r + 1}" else "" }
    private fun move(s: String, f: (Int, Int, Boolean, Boolean) -> Pair<Int, Int>): String? = s.split(':').map { p -> val (r, c) = place(p) ?: return s; val (nr, nc) = f(r, c, r >= 0 && (p.lastIndexOf('$') > 0 || c < 0 && p.startsWith('$')), p.startsWith('$') && c >= 0); if (r >= 0 && nr !in 0 until Spot.ROWS || c >= 0 && nc !in 0 until Spot.COLS) return null; write(p, nr, nc) }.joinToString(":")

    // ---- Entender ----

    sealed class Node
    class Lit(val v: Any?) : Node()
    class At(val sheet: String?, val r: Int, val c: Int) : Node()
    /** Um retângulo; -1 vale "até onde houver algo". */
    class Span(val sheet: String?, val r1: Int, val c1: Int, val r2: Int, val c2: Int) : Node()
    class Call(val name: String, val args: List<Node>) : Node()
    class Bin(val op: String, val a: Node, val b: Node) : Node()
    class Neg(val a: Node) : Node()
    class Part(val a: Node) : Node()
    object Miss : Node()

    class Odd(message: String) : Exception(message)

    /** A conta pronta para calcular. Lança [Odd] se não der para entender. */
    fun parse(f: String): Node = Reader(cut(f, Tongue.FILE).filter { it.k != K.GAP }).all()

    private class Reader(val l: List<Tok>) {
        var i = 0
        fun peek() = l.getOrNull(i)
        fun op(vararg s: String): String? { val x = peek() ?: return null; return if (x.k == K.OP && x.s in s) { i++; x.s } else null }
        fun all(): Node { if (l.isEmpty()) throw Odd("vazia"); val n = compare(); if (i < l.size) throw Odd("sobrou ${l[i].s}"); return n }
        fun compare(): Node { var a = text(); while (true) { val o = op("=", "<>", "<", ">", "<=", ">=") ?: return a; a = Bin(o, a, text()) } }
        fun text(): Node { var a = sum(); while (true) { op("&") ?: return a; a = Bin("&", a, sum()) } }
        fun sum(): Node { var a = times(); while (true) { val o = op("+", "-") ?: return a; a = Bin(o, a, times()) } }
        fun times(): Node { var a = power(); while (true) { val o = op("*", "/") ?: return a; a = Bin(o, a, power()) } }
        fun power(): Node { var a = sign(); while (true) { op("^") ?: return a; a = Bin("^", a, sign()) } }
        fun sign(): Node = if (op("-") != null) Neg(sign()) else if (op("+") != null) sign() else after()
        fun after(): Node { var a = one(); while (op("%") != null) a = Part(a); return a }
        fun one(): Node {
            val x = peek() ?: throw Odd("acabou"); i++
            return when (x.k) {
                K.NUM -> Lit(x.s.toDoubleOrNull() ?: throw Odd("número")); K.STR -> Lit(x.s); K.BOOL -> Lit(x.s == "TRUE"); K.ERR -> Lit(Err(x.s))
                K.REF -> ref(x.s)
                K.OPEN -> compare().also { if (peek()?.k != K.CLOSE) throw Odd("falta )"); i++ }
                K.NAME -> { if (peek()?.k != K.OPEN) throw Odd("falta ("); i++; val a = ArrayList<Node>()
                    if (peek()?.k == K.CLOSE) i++ else while (true) { a += if (peek()?.k == K.SEP || peek()?.k == K.CLOSE) Miss else compare(); val e = peek() ?: throw Odd("falta )"); i++; if (e.k == K.CLOSE) break; if (e.k != K.SEP) throw Odd("falta ;") }
                    Call(x.s, a) }
                K.ODD -> if (x.s.length > 1 || x.s[0].isLetter()) Lit(Err("#NAME?")) else throw Odd(x.s)
                else -> throw Odd(x.s)
            }
        }
        fun ref(s: String): Node {
            val sheet = s.substringBeforeLast('!', "").takeIf { it.isNotEmpty() }?.let(::sheetOf); val p = s.substringAfterLast('!').split(':').map { place(it) ?: throw Odd(it) }
            val a = p[0]; if (p.size == 1) return At(sheet, a.first, a.second); val b = p[1]
            return Span(sheet, if (a.first < 0) -1 else minOf(a.first, b.first), if (a.second < 0) -1 else minOf(a.second, b.second), if (a.first < 0) -1 else maxOf(a.first, b.first), if (a.second < 0) -1 else maxOf(a.second, b.second))
        }
    }
}

/** Um erro que aparece na casa, com o nome do arquivo do Excel. */
class Err(val s: String) { override fun toString() = s; override fun equals(other: Any?) = other is Err && other.s == s; override fun hashCode() = s.hashCode() }
