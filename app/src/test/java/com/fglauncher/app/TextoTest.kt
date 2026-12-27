package com.fglauncher.app

import com.fglauncher.app.write.Doc
import com.fglauncher.app.write.Kind
import com.fglauncher.app.write.Mark
import com.fglauncher.app.write.Par
import com.fglauncher.app.write.Side
import com.fglauncher.app.write.docxBytes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** O editor de texto da mesa: guardar em Word, ler de volta e abrir o que outros programas fizeram. */
class TextoTest {
    private val doc = Doc(listOf(
        Par("Relatório de estágio", Kind.TITLE, Side.CENTER), Par("Introdução", Kind.HEAD), Par("O café & a <cidade>: \"ação\" sem perder acento.", marks = listOf(Mark(2, 6, Doc.BOLD), Mark(4, 11, Doc.ITALIC))),
        Par("primeiro", Kind.NUMBER), Par("segundo", Kind.NUMBER), Par("solto", side = Side.EVEN), Par("de novo", Kind.NUMBER), Par("ponto", Kind.BULLET), Par(""), Par("coluna\toutra", side = Side.RIGHT, marks = listOf(Mark(0, 6, Doc.UNDER))), Par("uma citação", Kind.QUOTE),
    ))

    @Test fun ida_e_volta_pelo_word() {
        val v = Doc.zip(doc.docxBytes().inputStream())
        assertEquals(doc.pars.map { it.text }, v.pars.map { it.text }); assertEquals(doc.pars.map { it.kind }, v.pars.map { it.kind }); assertEquals(doc.pars.map { it.side }, v.pars.map { it.side })
        assertEquals(listOf(Mark(2, 4, 1), Mark(4, 6, 3), Mark(6, 11, 2)), v.pars[2].marks); assertEquals(listOf(Mark(0, 6, 4)), v.pars[9].marks); assertTrue(!v.lost)
    }

    /** Quem grava ainda garante que o arquivo chegou ao disco: ele não pode voltar fechado, ou o editor diz que falhou. */
    @Test fun o_word_devolve_o_arquivo_aberto() {
        val f = java.io.File.createTempFile("texto", ".docx"); try { f.outputStream().use { o -> doc.docx(o); o.fd.sync() }; assertEquals(doc.pars.size, f.inputStream().use(Doc::zip).pars.size) } finally { f.delete() }
    }

    @Test fun ida_e_volta_pelo_arquivo_proprio() { assertEquals(doc.pars, Doc.of(doc.json()).pars) }

    @Test fun texto_simples() {
        assertEquals("1. primeiro\n2. segundo\nsolto\n1. de novo\n• ponto", doc.plain.lines().drop(3).take(5).joinToString("\n"))
        assertEquals(3, Doc.text("um\r\ndois\r\ntrês").pars.size); assertEquals(5, Doc.text("o café, a cidade.\n- e").words); assertEquals("Relatório de estágio", doc.name)
    }

    private fun zip(vararg f: Pair<String, String>) = ByteArrayOutputStream().also { o -> ZipOutputStream(o).use { z -> f.forEach { (n, t) -> z.putNextEntry(ZipEntry(n)); z.write(t.toByteArray()); z.closeEntry() } } }.toByteArray().inputStream()

    @Test fun word_em_portugues_com_tabela_e_imagem() {
        val w = "xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\""
        val v = Doc.zip(zip("word/styles.xml" to "<w:styles $w><w:style w:styleId=\"Ttulo1\"><w:name w:val=\"heading 1\"/></w:style></w:styles>",
            "word/document.xml" to "<w:document $w xmlns:mc=\"x\"><w:body><w:p><w:pPr><w:pStyle w:val=\"Ttulo1\"/></w:pPr><w:r><w:t>Capítulo</w:t></w:r></w:p><w:tbl><w:tr><w:tc><w:p><w:r><w:t>a</w:t></w:r></w:p></w:tc><w:tc><w:p><w:r><w:t>b</w:t></w:r></w:p></w:tc></w:tr></w:tbl><w:p><w:r><w:rPr><w:b w:val=\"0\"/></w:rPr><w:t xml:space=\"preserve\">fim </w:t></w:r><w:r><w:drawing/></w:r></w:p></w:body></w:document>"))
        assertEquals(listOf("Capítulo", "a\tb", "fim "), v.pars.map { it.text }); assertEquals(Kind.HEAD, v.pars[0].kind); assertTrue(v.pars[2].marks.isEmpty()); assertTrue(v.lost)
    }

    @Test fun libreoffice() {
        val v = Doc.zip(zip("content.xml" to "<office:document-content xmlns:office=\"o\" xmlns:text=\"t\" xmlns:style=\"s\" xmlns:fo=\"f\"><office:automatic-styles><style:style style:name=\"T1\"><style:text-properties fo:font-weight=\"bold\"/></style:style><style:style style:name=\"P1\"><style:paragraph-properties fo:text-align=\"center\"/></style:style></office:automatic-styles><office:body><text:h text:outline-level=\"1\">Um</text:h><text:p text:style-name=\"P1\">oi <text:span text:style-name=\"T1\">você</text:span></text:p><text:list><text:list-item><text:p>item</text:p></text:list-item></text:list></office:body></office:document-content>"))
        assertEquals(listOf("Um", "oi você", "item"), v.pars.map { it.text }); assertEquals(listOf(Kind.HEAD, Kind.TEXT, Kind.BULLET), v.pars.map { it.kind }); assertEquals(Side.CENTER, v.pars[1].side); assertEquals(listOf(Mark(3, 7, 1)), v.pars[1].marks)
    }
}
