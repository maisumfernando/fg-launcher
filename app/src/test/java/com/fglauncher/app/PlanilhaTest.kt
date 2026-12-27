package com.fglauncher.app

import com.fglauncher.app.table.Block
import com.fglauncher.app.table.Book
import com.fglauncher.app.table.Calc
import com.fglauncher.app.table.Cell
import com.fglauncher.app.table.Days
import com.fglauncher.app.table.Err
import com.fglauncher.app.table.Formula
import com.fglauncher.app.table.Look
import com.fglauncher.app.table.Papers
import com.fglauncher.app.table.Shape
import com.fglauncher.app.table.Spot
import com.fglauncher.app.table.Style
import com.fglauncher.app.table.Table
import com.fglauncher.app.table.Tongue
import com.fglauncher.app.table.Work
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** A planilha da mesa: o que se digita, as contas em português e os arquivos dos outros programas. */
class PlanilhaTest {
    private val br: Locale = Locale.forLanguageTag("pt-BR"); private val pt = Tongue.of(br)
    private val hoje = LocalDateTime.of(2026, 12, 27, 10, 30)

    /** Preenche uma folha como quem digita: "A1" to "12,5". */
    private fun folha(vararg x: Pair<String, String>, l: Locale = br): Book { val g = Tongue.of(l); val t = Table("Plan"); x.forEach { (n, s) -> t.put(Spot.of(n)!!, Look.typed(s, 0, g, l)) }; return Book(arrayListOf(t)) }
    private fun Book.ver(n: String, l: Locale = br): String { val g = Tongue.of(l); val k = Spot.of(n)!!; return Look.show(Calc(this, g) { hoje }.value(0, Spot.row(k), Spot.col(k)), tables[0].cells[k]?.s ?: 0, g, l) }
    private fun conta(f: String, vararg x: Pair<String, String>) = folha("Z99" to f, *x).ver("Z99")

    @Test fun o_que_se_digita() {
        fun lido(s: String, l: Locale = br) = Look.read(s, l)
        assertEquals(1234.56, lido("1.234,56").n!!, 0.0); assertEquals(1234.0, lido("1.234").n!!, 0.0); assertEquals(1.5, lido("1.5").n!!, 0.0); assertEquals(-3.0, lido("-3").n!!, 0.0); assertEquals(-7.5, lido("(7,5)").n!!, 0.0)
        assertEquals(0.125, lido("12,5%").n!!, 0.0); assertEquals(Shape.PERCENT, Style.shape(lido("12,5%").s)); assertEquals(1500.0, lido("R$ 1.500").n!!, 0.0); assertEquals(Shape.MONEY, Style.shape(lido("r$1.500,00").s))
        assertEquals(Days.of(LocalDate.of(2026, 12, 25)), lido("25/12/2026").n!!, 0.0); assertEquals(Days.of(LocalDate.of(2026, 12, 25)), lido("12/25/2026", Locale.US).n!!, 0.0); assertEquals(Shape.DATE, Style.shape(lido("5/3/26").s)); assertEquals(0.5, lido("12:00").n!!, 0.0)
        for (s in listOf("31/02/2026", "Rua 7", "7a", "1,2,3", "12/2026/1", "abc", "1..2", "-", "R$", "%")) assertNull(s, lido(s).n)
        assertEquals("007", lido("'007").t); assertEquals(true, lido("verdadeiro").b); assertEquals(1234.5, lido("1,234.5", Locale.US).n!!, 0.0)
        // O que se edita é o que foi digitado.
        for (s in listOf("1234,56", "12,5%", "25/12/2026", "14:30", "texto", "=SOMA(A1:A3;1,5)", "'007", "VERDADEIRO", "-0,1", "'=x")) assertEquals(s, Look.edit(Look.typed(s, 0, pt, br), pt, br))
        val pct = Style.shape(0, Shape.PERCENT); assertEquals(0.15, Look.typed("15", pct, pt, br).n!!, 0.0); assertEquals(pct, Look.typed("15", pct, pt, br).s)
    }

    @Test fun o_que_aparece() {
        fun visto(n: Double, s: Shape, d: Int = -1, l: Locale = br) = Look.number(n, s, d, l)
        assertEquals("0,3", visto(0.1 + 0.2, Shape.AUTO)); assertEquals("R$ 1.234,50", visto(1234.5, Shape.MONEY)); assertEquals("-R$ 10,00", visto(-10.0, Shape.MONEY)); assertEquals("12,50%", visto(0.125, Shape.PERCENT, 2)); assertEquals("1.000.000", visto(1e6, Shape.NUMBER, 0))
        assertEquals("25/12/2026", visto(Days.of(LocalDate.of(2026, 12, 25)), Shape.DATE)); assertEquals("12/25/2026", visto(Days.of(LocalDate.of(2026, 12, 25)), Shape.DATE, l = Locale.US)); assertEquals("26:30", visto(26.5 / 24, Shape.TIME)); assertEquals("$1,234.50", visto(1234.5, Shape.MONEY, l = Locale.US).replace(" ", ""))
        assertEquals("1,15", visto(1.145000001, Shape.AUTO, 2)); assertEquals("0,00", visto(-0.001, Shape.AUTO, 2)); assertEquals("1E15", visto(1e15, Shape.AUTO)); assertEquals("333,33333333", visto(1000 / 3.0, Shape.AUTO))
    }

    @Test fun contas() {
        assertEquals("7", conta("=1+2*3")); assertEquals("9", conta("=(1+2)*3")); assertEquals("4", conta("=-2^2")); assertEquals("0,5", conta("=50%")); assertEquals("0,3", conta("=0,1+0,2")); assertEquals("0", conta("=0,3-0,1-0,2")); assertEquals("ab1,5", conta("=\"a\"&\"b\"&1,5")); assertEquals("VERDADEIRO", conta("=2>=1")); assertEquals("2000", conta("=1.000*2")); assertEquals("6", conta("=SOMA(1;2;3")) 
        val n = arrayOf("A1" to "10", "A2" to "20", "A3" to "30", "A4" to "texto", "B1" to "a", "B2" to "b", "B3" to "a")
        assertEquals("60", conta("=SOMA(A1:A4)", *n)); assertEquals("20", conta("=MÉDIA(A1:A4)", *n)); assertEquals("20", conta("=media(a1:a4)", *n)); assertEquals("30", conta("=MÁXIMO(A:A)", *n)); assertEquals("10", conta("=MÍNIMO(A1:A3)", *n)); assertEquals("3", conta("=CONT.NÚM(A1:A9)", *n)); assertEquals("4", conta("=CONT.VALORES(A1:A9)", *n)); assertEquals("5", conta("=CONTAR.VAZIO(A1:A9)", *n))
        assertEquals("40", conta("=SOMASE(B1:B3;\"a\";A1:A3)", *n)); assertEquals("2", conta("=CONT.SE(A1:A3;\">=20\")", *n)); assertEquals("30", conta("=SOMASES(A1:A3;B1:B3;\"a\";A1:A3;\">15\")", *n)); assertEquals("20", conta("=MÉDIASE(B1:B3;\"A\";A1:A3)", *n))
        assertEquals("alto", conta("=SE(A3>25;\"alto\";\"baixo\")", *n)); assertEquals("0", conta("=SEERRO(A1/0;0)", *n)); assertEquals("#DIV/0!", conta("=A1/0", *n)); assertEquals("#NOME?", conta("=XPTO(1)")); assertEquals("#VALOR!", conta("=A4+1", *n)); assertEquals("#N/D", conta("=PROCV(\"z\";B1:B3;1;FALSO)", *n))
        assertEquals("20", conta("=PROCV(\"b\";D1:E3;2;0)", "D1" to "a", "E1" to "10", "D2" to "b", "E2" to "20")); assertEquals("20", conta("=ÍNDICE(A1:A3;CORRESP(\"b\";B1:B3;0))", *n)); assertEquals("B", conta("=PROCV(75;D1:E3;2)", "D1" to "0", "E1" to "C", "D2" to "70", "E2" to "B", "D3" to "90", "E3" to "A")); assertEquals("20", conta("=PROCX(\"b\";B1:B3;A1:A3)", *n))
        assertEquals("2,35", conta("=ARRED(2,345;2)")); assertEquals("-3", conta("=ARRED(-2,5;0)")); assertEquals("1,005", conta("=ARRED(1,005;3)")); assertEquals("1,01", conta("=ARRED(1,005;2)")); assertEquals("2", conta("=MOD(-1;3)")); assertEquals("20", conta("=MED(A1:A3)", *n)); assertEquals("20", conta("=MAIOR(A1:A3;2)", *n)); assertEquals("1", conta("=ORDEM(30;A1:A3)", *n))
        assertEquals("Maria Da Silva", conta("=PRI.MAIÚSCULA(\"maria da silva\")")); assertEquals("ão", conta("=DIREITA(\"João\";2)")); assertEquals("a, b", conta("=UNIRTEXTO(\", \";VERDADEIRO;B1:B2)", *n)); assertEquals("1.234,50", conta("=TEXTO(1234,5;\"#.##0,00\")")); assertEquals("27/12/2026", conta("=TEXTO(HOJE();\"dd/mm/aaaa\")")); assertEquals("domingo", conta("=TEXTO(HOJE();\"dddd\")")); assertEquals("5%", conta("=TEXTO(0,05;\"0%\")"))
        assertEquals("2026", conta("=ANO(HOJE())")); assertEquals("31", conta("=DIA(FIMMÊS(HOJE();0))")); assertEquals("4", conta("=DIAS(DATA(2026;12;31);HOJE())")); assertEquals("1", conta("=DIA.DA.SEMANA(HOJE())")); assertEquals("5", conta("=DIATRABALHOTOTAL(HOJE();DATA(2027;1;1))"))
        assertEquals("-188,71", conta("=ARRED(PGTO(1%;12;2124,00);2)")); assertEquals("1", conta("=ARRED(TAXA(12;-188,712;2124)*100;2)")); assertEquals("0", conta("=A50")); assertEquals("#CICLO!", folha("A1" to "=B1", "B1" to "=A1+1").ver("A1"))
        assertEquals("3", folha("A1" to "=SUM(1,2)", l = Locale.US).ver("A1", Locale.US)); assertEquals("1.5", folha("A1" to "=AVERAGE(1,2)", l = Locale.US).ver("A1", Locale.US))
    }

    @Test fun uma_conta_que_depende_da_anterior_por_milhares_de_linhas() {
        val t = Table("Plan"); t[0, 0] = Cell(n = 1.0); for (r in 1 until 8_000) t[r, 0] = Cell(f = "A$r+1"); val b = Book(arrayListOf(t)); assertEquals(8_000.0, Calc(b).value(0, 7_999, 0))
        val u = Table("Plan"); for (r in 0 until 7_999) u[r, 0] = Cell(f = "A${r + 2}+1"); u[7_999, 0] = Cell(n = 1.0); assertEquals(8_000.0, Calc(Book(arrayListOf(u))).value(0, 0, 0))
        val t0 = System.nanoTime(); val c = Calc(b); for (i in 0 until 10) { c.clear(); for (r in 0 until 8_000) c.value(0, r, 0) }; println("8 mil contas em cadeia: ${(System.nanoTime() - t0) / 10_000_000} ms por vez")
    }

    @Test fun os_enderecos_andam() {
        assertEquals("B3+\$A2+B\$1+\$A\$1", Formula.shift("A2+\$A1+A\$1+\$A\$1", 1, 1)); assertEquals("#REF!+1", Formula.shift("A1+1", -1, 0)); assertEquals("SUM(B:B)", Formula.shift("SUM(A:A)", 3, 1)); assertEquals("LOG10(B2)", Formula.shift("LOG10(A1)", 1, 1)); assertEquals("\"A1\"&B1", Formula.shift("\"A1\"&A1", 0, 1))
        // Linhas que entram e saem.
        fun linha(f: String, at: Int, by: Int, own: Boolean = true) = Formula.stretch(f, own, "Plan", true, at, by)
        assertEquals("SUM(A1:A6)", linha("SUM(A1:A5)", 2, 1)); assertEquals("SUM(A1:A4)", linha("SUM(A1:A5)", 2, -1)); assertEquals("SUM(A3:A5)", linha("SUM(A3:A6)", 2, -1)); assertEquals("SUM(A1:A2)", linha("SUM(A1:A3)", 2, -1)); assertEquals("#REF!+A1", linha("A3+A1", 2, -1)); assertEquals("A3", linha("A2", 0, 1)); assertEquals("\$A\$3", linha("\$A\$2", 0, 1))
        assertEquals("A5", linha("A5", 1, 1, own = false)); assertEquals("Plan!A6", linha("Plan!A5", 1, 1, own = false)); assertEquals("SUM(#REF!)", linha("SUM(A3:A4)", 2, -2)); assertEquals("SUM(D1:D3)", Formula.stretch("SUM(C1:C3)", true, "Plan", false, 0, 1)); assertEquals("SUM(A:A)", linha("SUM(A:A)", 2, 1))
        assertEquals("=SOMA(A1:A3;1,5)&\"x\"", "=" + Formula.show(Formula.file("soma( a1:a3 ;1,5 )&\"x\"", pt), pt).replace(" ", "")); assertEquals("SUM(A1,A2)", Formula.file("SOMA(A1,A2)", pt)); assertEquals("AA10", Spot.name(9, 26)); assertEquals("A1:C3", Block.of(2, 2, 0, 0).name)
    }

    private fun livro(): Book { val a = Table("Gastos & contas"); val b = Table("Resumo"); var s = Style.BOLD or Style.ITALIC; s = Style.fill(Style.side(s, 2), 3)
        a[0, 0] = Cell(t = "Item <1>", s = s); a[0, 1] = Cell(t = " com \"aspas\"\ne linha "); a[1, 0] = Cell(n = 1234.5, s = Style.digits(Style.shape(0, Shape.MONEY), 2)); a[2, 0] = Cell(n = 0.1); a[3, 0] = Cell(f = "SUM(A2:A3)*2", s = Style.digits(Style.shape(0, Shape.NUMBER), 1)); a[4, 0] = Cell(b = true); a[5, 0] = Cell(n = Days.of(LocalDate.of(2026, 12, 25)), s = Style.shape(0, Shape.DATE)); a[6, 0] = Cell(n = 0.25, s = Style.digits(Style.shape(0, Shape.PERCENT), 1)); a[7, 3] = Cell(t = "007", s = Style.shape(0, Shape.TEXT)); a[8, 0] = Cell(f = "TEXTJOIN(\"-\",TRUE,B1,\"x\")"); a[9, 0] = Cell(f = "1/0"); a.wide[1] = 210
        b[0, 0] = Cell(f = "'Gastos & contas'!A4+1"); return Book(arrayListOf(a, b)) }

    @Test fun excel_ida_e_volta() {
        val l = livro(); val o = ByteArrayOutputStream(); Papers.xlsx(l, br, o); val r = Papers.read("x.xlsx", o.toByteArray(), br); assertFalse(r.lost); assertEquals(listOf("Gastos & contas", "Resumo"), r.tables.map { it.name })
        for ((i, t) in l.tables.withIndex()) for ((k, x) in t.cells) assertEquals(Spot.name(Spot.row(k), Spot.col(k)), x, r.tables[i].cells[k]); assertEquals(l.tables[0].cells.size, r.tables[0].cells.size); assertTrue(r.tables[0].wide[1]!! in 205..215)
        assertEquals(2470.2, Calc(r).value(1, 0, 0) as Double, 1e-9); assertEquals(Err("#DIV/0!"), Calc(r).value(0, 9, 0)); System.getProperty("grava")?.let { java.io.File(it).writeBytes(o.toByteArray()) }
        val s = Book.of(l.leaves()); for ((i, t) in l.tables.withIndex()) assertEquals(t.cells, s.tables[i].cells)
    }

    private fun zip(vararg f: Pair<String, String>): ByteArray { val o = ByteArrayOutputStream(); ZipOutputStream(o).use { z -> f.forEach { (n, s) -> z.putNextEntry(ZipEntry(n)); z.write(s.toByteArray()); z.closeEntry() } }; return o.toByteArray() }

    @Test fun excel_de_outro_programa() {
        val b = zip("xl/workbook.xml" to "<workbook xmlns:r='r'><sheets><sheet name='Notas' sheetId='1' r:id='rId3'/></sheets></workbook>", "xl/_rels/workbook.xml.rels" to "<Relationships><Relationship Id='rId3' Target='/xl/worksheets/sheet7.xml'/></Relationships>",
            "xl/sharedStrings.xml" to "<sst><si><t>Ana</t></si><si><r><t>Jo</t></r><r><t>ão</t></r><rPh><t>x</t></rPh></si></sst>", "xl/styles.xml" to "<styleSheet><numFmts><numFmt numFmtId='170' formatCode='[\$R\$-416]\\ #,##0.00'/><numFmt numFmtId='171' formatCode='dd/mm/yyyy;@'/></numFmts><fonts><font/><font><b/></font></fonts><fills><fill/><fill/><fill><patternFill><fgColor rgb='FFFFFF00'/></patternFill></fill></fills><cellStyleXfs><xf numFmtId='9'/></cellStyleXfs><cellXfs><xf numFmtId='0' fontId='0'/><xf numFmtId='170' fontId='1' fillId='2'/><xf numFmtId='171' fontId='0'/></cellXfs></styleSheet>",
            "xl/worksheets/sheet7.xml" to "<worksheet><sheetData><row r='1'><c r='A1' t='s'><v>0</v></c><c r='B1'><v>5</v></c><c r='C1'><f t='shared' ref='C1:C3' si='0'>B1*\$B\$1</f><v>25</v></c></row><row r='2'><c r='A2' t='s'><v>1</v></c><c r='B2' s='1'><v>7</v></c><c r='C2'><f t='shared' si='0'/><v>35</v></c></row><row r='3'><c r='B3' s='2'><v>46381</v></c><c r='C3'><f>_xlfn.CONCAT(A1,A2)</f><v>x</v></c></row></sheetData><mergeCells><mergeCell ref='A1:B1'/></mergeCells></worksheet>")
        val r = Papers.read("notas.xlsx", b, br); val t = r.tables.single(); assertTrue(r.lost); assertEquals("João", t[1, 0]?.t); assertEquals("B2*\$B\$1", t[1, 2]?.f); assertEquals(35.0, Calc(r).value(0, 1, 2)); assertEquals("AnaJoão", Calc(r).value(0, 2, 2))
        assertEquals(Shape.MONEY, Style.shape(t[1, 1]!!.s)); assertEquals(Style.BOLD, t[1, 1]!!.s and 3); assertEquals(1, Style.fill(t[1, 1]!!.s)); assertEquals("25/12/2026", Look.show(t[2, 1]!!.n, t[2, 1]!!.s, pt, br))
    }

    @Test fun libreoffice() {
        val b = zip("content.xml" to "<office:document-content><office:automatic-styles><number:currency-style style:name='N1'><number:number number:decimal-places='2' number:grouping='true'/></number:currency-style><style:style style:name='ce1' style:family='table-cell' style:data-style-name='N1'><style:text-properties fo:font-weight='bold'/></style:style></office:automatic-styles><office:body><office:spreadsheet><table:table table:name='Folha 1'>" +
            "<table:table-row><table:table-cell office:value-type='string'><text:p>Pão</text:p></table:table-cell><table:table-cell table:style-name='ce1' office:value-type='currency' office:value='8.5'><text:p>R\$ 8,50</text:p></table:table-cell><table:table-cell table:number-columns-repeated='1000'/></table:table-row><table:table-row table:number-rows-repeated='2'><table:table-cell/><table:table-cell office:value-type='float' office:value='2'/></table:table-row>" +
            "<table:table-row><table:table-cell office:value-type='date' office:date-value='2026-12-25'><text:p>25/12/26</text:p></table:table-cell><table:table-cell table:formula='of:=SUM([.B1:.B3];1.5)' office:value-type='float' office:value='14'/><table:table-cell table:formula='of:=[\$\"Folha 1\".B1]*2' office:value-type='float' office:value='17'/></table:table-row><table:table-row table:number-rows-repeated='1048572'><table:table-cell table:number-columns-repeated='1024'/></table:table-row></table:table></office:spreadsheet></office:body></office:document-content>".replace("\\\"Folha 1\\\"", "'Folha 1'").replace("\"Folha 1\"", "&apos;Folha 1&apos;"))
        val r = Papers.read("casa.ods", b, br); val t = r.tables.single(); assertEquals("Pão", t[0, 0]?.t); assertEquals(8.5, t[0, 1]?.n); assertEquals(Shape.MONEY, Style.shape(t[0, 1]!!.s)); assertEquals(Style.BOLD, t[0, 1]!!.s and 3); assertEquals("SUM(B1:B3,1.5)", t[3, 1]?.f); assertEquals(14.0, Calc(r).value(0, 3, 1)); assertEquals(17.0, Calc(r).value(0, 3, 2)); assertEquals("25/12/2026", Look.show(t[3, 0]!!.n, t[3, 0]!!.s, pt, br)); assertEquals(4, t.rows)
    }

    @Test fun csv() {
        val t = Papers.csv("Nome;Valor;CPF\r\n\"Silva; Ana\";1.234,50;01234567890\r\n\"diz \"\"oi\"\"\";25/12/2026;\r\n", br); assertEquals("Silva; Ana", t[1, 0]?.t); assertEquals(1234.5, t[1, 1]?.n); assertEquals("01234567890", t[1, 2]?.t); assertEquals("diz \"oi\"", t[2, 0]?.t); assertEquals(Shape.DATE, Style.shape(t[2, 1]!!.s))
        val u = Papers.csv("a,b\n1.5,2\n3,\"x,y\"\n", br); assertEquals(1.5, u[1, 0]?.n); assertEquals("x,y", u[2, 1]?.t); assertEquals("Conceição", Papers.read("x.csv", "Conceição;1".toByteArray(charset("windows-1252")), br).tables[0][0, 0]?.t)
        assertEquals("a;1,5\r\n;\"x;y\"\r\n3\r\n", Papers.csv(folha("A1" to "a", "B1" to "1,5", "B2" to "x;y", "A3" to "=1+2"), 0, br, pt))
    }

    // ---- O que a pessoa faz ----

    private fun work(vararg rows: String): Pair<Work, Table> { val b = Book(); val t = b.tables[0]; rows.forEachIndexed { r, l -> l.split('|').forEachIndexed { c, s -> if (s.isNotEmpty()) t[r, c] = Look.typed(s, 0, pt, br) } }; return Work(b, pt, br) to t }
    private fun Work.see(t: Table, at: String): String { val k = Spot.of(at)!!; return shown(t, Spot.row(k), Spot.col(k)) }
    private fun bl(s: String): Block { val p = s.split(':').map { Spot.of(it)!! }; return Block.of(Spot.row(p[0]), Spot.col(p[0]), Spot.row(p.last()), Spot.col(p.last())) }

    @Test fun desfazer_e_refazer() {
        val (w, t) = work("1|2"); w.type(t, 2, 0, "=A1+B1"); w.type(t, 0, 0, "10"); assertEquals("12", w.see(t, "A3"))
        w.undo(); assertEquals("3", w.see(t, "A3")); w.undo(); assertEquals("", w.see(t, "A3")); assertFalse(w.canUndo); w.redo(); w.redo(); assertEquals("12", w.see(t, "A3")); assertFalse(w.canRedo)
        val i = w.add("Folha"); assertEquals(2, w.book.tables.size); w.undo(); assertEquals(1, w.book.tables.size); w.redo(); assertEquals("Folha", w.book.tables[i].name)
        w.type(w.book.tables[1], 0, 0, "='1'!A1*2"); w.rename(0, "Casa"); assertEquals("Casa!A1*2", w.book.tables[1][0, 0]!!.f); assertEquals("20", w.see(w.book.tables[1], "A1")); w.undo(); assertEquals("'1'!A1*2", w.book.tables[1][0, 0]!!.f)
    }

    @Test fun linhas_e_colunas_entram_e_saem() {
        val (w, t) = work("1|5", "2|6", "3|7", "=SOMA(A1:A3)|=A1+B3"); t.wide[1] = 200
        w.grow(t, true, 1, 2); assertEquals("6", w.see(t, "A6")); assertEquals("SUM(A1:A5)", t[5, 0]!!.f); assertEquals("8", w.see(t, "B6"))
        w.grow(t, false, 0, 1); assertEquals("6", w.see(t, "B6")); assertEquals(200, t.wide[2]); w.grow(t, false, 0, -1); w.grow(t, true, 1, -2); assertEquals("6", w.see(t, "A4")); assertEquals("8", w.see(t, "B4"))
        w.grow(t, true, 2, -1); assertEquals("3", w.see(t, "A3")); assertEquals("#REF!", w.see(t, "B3")); repeat(5) { w.undo() }; assertEquals("SUM(A1:A3)", t[3, 0]!!.f); assertEquals("8", w.see(t, "B4"))
    }

    @Test fun copiar_e_colar() {
        val (w, t) = work("1|=A1*2", "2|", "3|"); w.paste(t, bl("B2:B3"), w.copy(t, bl("B1"))); assertEquals("4", w.see(t, "B2")); assertEquals("6", w.see(t, "B3"))
        assertEquals("1\t2\n2\t4", w.copy(t, bl("A1:B2")).text)
        w.paste(t, bl("D1"), w.copy(t, bl("B1:B3")), values = true); assertEquals("", t[1, 3]!!.f); assertEquals("4", w.see(t, "D2"))
        w.paste(t, bl("F1"), w.copy(t, bl("B1:B3"), cut = true)); assertEquals("A1*2", t[0, 5]!!.f); assertNull("saiu de lá", t[0, 1])
        assertEquals("A10:C11", w.paste(t, bl("A10"), "Nome\tValor\tDia\r\nLuz\tR$ 120,50\t25/12/2026\r\n").name); assertEquals("R$ 120,50", w.see(t, "B11")); assertEquals("25/12/2026", w.see(t, "C11"))
        w.paste(t, bl("A20"), "\"duas\nlinhas\"\tb"); assertEquals("duas\nlinhas", w.see(t, "A20")); assertEquals("b", w.see(t, "B20"))
        w.paste(t, bl("A30"), "\"citação\" no texto"); assertEquals("\"citação\" no texto", w.see(t, "A30"))
    }

    @Test fun continuar_a_sequencia() {
        val (w, t) = work("1|2|10|Item 1|janeiro|Seg|25/12/2026|=A1*2|x|5", "3|2||||||||", "||||||||")
        w.fill(t, bl("A1:A2"), bl("A1:A5")); assertEquals("9", w.see(t, "A5")); w.fill(t, bl("C1"), bl("C1:C3")); assertEquals("10", w.see(t, "C3")); w.fill(t, bl("D1"), bl("D1:D3")); assertEquals("Item 3", w.see(t, "D3"))
        w.fill(t, bl("E1"), bl("E1:E3")); assertEquals("março", w.see(t, "E3")); w.fill(t, bl("G1"), bl("G1:G8")); assertEquals("01/01/2027", w.see(t, "G8")); w.fill(t, bl("H1"), bl("H1:H5")); assertEquals("18", w.see(t, "H5"))
        w.fill(t, bl("I1"), bl("I1:I3")); assertEquals("x", w.see(t, "I3")); t[10, 0] = Cell(n = 5.0); t[11, 0] = Cell(n = 6.0); w.fill(t, bl("A11:A12"), bl("A9:A12")); assertEquals("3", w.see(t, "A9")); assertEquals("4", w.see(t, "A10"))
        w.down(t, bl("H6")); assertEquals("A6*2", t[5, 7]!!.f)
    }

    @Test fun ordenar_e_somar() {
        val (w, t) = work("Nome|Valor", "Zé|3", "Ana|1", "Ágata|2", "|", "x"); assertEquals("A1:B4", w.around(t, 1, 0).name)
        w.sort(t, bl("A2"), 0, true); assertEquals("Ágata Ana Zé", listOf("A2", "A3", "A4").joinToString(" ") { w.see(t, it) }); assertEquals("Nome", w.see(t, "A1")); w.sort(t, bl("B2"), 1, false); assertEquals("Zé", w.see(t, "A2"))
        assertEquals("B5", w.total(t, bl("B5"), "SUM")!!.name); assertEquals("SUM(B2:B4)", t[4, 1]!!.f); assertEquals("6", w.see(t, "B5"))
        w.undo(); w.total(t, bl("B2:B4"), "AVERAGE"); assertEquals("2", w.see(t, "B5")); assertEquals(Triple(2, 1, 2.0), w.gist(t, bl("A5:B6")).let { it }); assertNull("não há números", w.total(t, bl("D9"), "SUM"))
    }

    /** Uma conta nasce com o formato das casas que usa, e uma casa que já tinha formato fica com o dela. */
    @Test fun conta_herda_o_formato() {
        val b = Book(arrayListOf(Table("Folha 1"))); val w = Work(b, Tongue.of(br), br); val t = b.tables[0]
        w.paste(t, Block(0, 0, 0, 0), "Conta\tValor\tVence\tDesconto\nÁgua\tR$ 45,10\t10/01/2027\t10%\nLuz\tR$ 180,90\t12/01/2027\t5%\nTotal\t=SOMA(B1:B3)")
        fun put(name: String, raw: String): String { val k = Spot.of(name)!!; w.type(t, Spot.row(k), Spot.col(k), raw); return w.shown(t, Spot.row(k), Spot.col(k)).replace('\u00a0', ' ') }
        assertEquals("R$ 226,00", w.shown(t, 3, 1).replace('\u00a0', ' '))
        assertEquals("R$ 4,51", put("E2", "=B2*D2")); assertEquals("R$ 40,59", put("E3", "=B2-B2*D2")); assertEquals("R$ 113,00", put("E4", "=MÉDIA(B2:B3)")); assertEquals("2", put("E5", "=C3-C2"))
        assertEquals("09/02/2027", put("E6", "=C2+30")); assertEquals("2", put("E7", "=CONT.NÚM(B2:B3)")); assertEquals("0,25", put("E8", "=1/4")); assertEquals("10%", put("E9", "=10%")); assertEquals("R$ 180,90", put("E10", "=PROCV(\"Luz\";A1:C3;2;FALSO)"))
        assertTrue(put("E11", "=HOJE()").matches(Regex("\\d\\d/\\d\\d/\\d{4}"))); assertFalse("R$" in put("E12", "=B3/B2")); put("G1", "1.234,5"); put("G2", "R$ 180,90"); assertEquals("R$ 1.415,40", put("G3", "=SOMA(G1:G2)"))
        w.style(t, Block(12, 4, 12, 4)) { Style.shape(it, Shape.NUMBER) }; assertEquals("226", put("E13", "=B4"))
    }

    /** Na 1.6, um texto guardado em docx dizia que tinha falhado: o arquivo era fechado antes de se garantir a gravação. */
    @Test fun o_arquivo_fica_aberto_para_quem_o_abriu() {
        val f = java.io.File.createTempFile("folha", ".xlsx"); try { f.outputStream().use { o -> Papers.xlsx(livro(), br, o); o.fd.sync() }; assertEquals(2, Papers.read(f.name, f.readBytes(), br).tables.size) } finally { f.delete() }
    }
}
