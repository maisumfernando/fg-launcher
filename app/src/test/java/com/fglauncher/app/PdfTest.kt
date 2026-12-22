package com.fglauncher.app

import com.fglauncher.app.pdf.Load
import com.fglauncher.app.pdf.PdfBook
import com.fglauncher.app.pdf.Zone4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Random

/** As palavras, o sumário e o formato das folhas de um PDF, em arquivos com as manias dos de verdade. */
class PdfTest {
    private fun raw(n: String) = File("src/test/resources/pdf/$n.pdf").readBytes()
    private fun book(n: String) = PdfBook.of(raw(n))

    @Test fun texto_com_acento_e_palavra_partida() { val b = book("simples"); assertEquals(3, b.count); val p = b.text(0).plain; assertTrue(p, "Ação e coração" in p && "açúcar" in p); assertTrue("a palavra partida no fim da linha volta a ser uma só: $p", "energia nas folhas" in p) }
    @Test fun procura_sem_ligar_para_acento_nem_maiuscula() { val b = book("simples"); assertEquals(1, b.text(0).find("fotossintese").size); assertEquals(1, b.text(1).find("Fotossíntese").size); assertEquals(1, b.text(0).find("CORACAO").size); assertEquals(0, b.text(0).find("abacate").size); assertEquals(0, b.text(0).find("  ").size) }
    @Test fun palavra_partida_em_duas_linhas_tem_dois_lugares() = assertEquals(2, book("simples").text(0).find("energia").single().size)
    @Test fun o_lugar_achado_fica_dentro_da_folha() { val b = book("simples"); for (i in 0..2) for (h in b.text(i).find("a")) for (z in h) assertTrue("$z", z.l >= -0.01f && z.t >= -0.01f && z.r <= 1.01f && z.b <= 1.01f && z.r > z.l && z.b > z.t) }
    @Test fun o_lugar_achado_e_o_certo() { val z = book("simples").text(0).find("Ação e coração").single().single(); assertEquals(72 / 595.28f, z.l, 0.01f); assertTrue("na parte de cima: $z", z.t in 0.06f..0.10f) }
    @Test fun formato_das_folhas() { val b = book("simples"); assertEquals(0.707f, b.ratio(0), 0.01f); assertEquals(1.414f, b.ratio(1), 0.01f); assertTrue("a folha que o arquivo manda girar já vem girada", b.ratio(2) < 1f) }
    @Test fun sumario() { val t = book("simples").topics(); assertEquals(listOf("Capítulo 1: Ação" to 0, "Folha deitada" to 1), t.map { it.title to it.page }); assertEquals(listOf(0, 1), t.map { it.level }) }
    @Test fun fonte_propria_e_pecas_em_pacotes() { val b = book("escritorio"); val p = b.text(0).plain; assertTrue(p, "organização das atividades e das avaliações" in p && "35%" in p); assertEquals(listOf("Metodologia", "Conclusão"), b.topics().map { it.title }); assertTrue(p.lines().size >= 5) }

    @Test fun trancado_so_para_edicao_abre() { for (n in listOf("rc4", "aes128", "aes256")) { val b = book(n); assertFalse(n, b.locked); assertTrue(n, "açúcar" in b.text(0).plain); assertEquals(n, "Capítulo 1: Ação", b.topics().first().title) } }
    @Test fun copiar_so_quando_o_autor_deixa() { assertTrue(book("aes256").copyable); assertFalse(book("aes128").copyable) }
    @Test fun com_senha_de_leitura_fica_fechado() { val b = book("senha"); assertTrue(b.locked); assertEquals(0, b.count) }
    @Test fun indice_perdido() { val b = book("torto"); assertEquals(3, b.count); assertTrue("açúcar" in b.text(0).plain); assertEquals(2, b.topics().size) }

    /** Um arquivo estragado nunca pode travar nem derrubar o launcher: aqui, centenas deles. */
    @Test(timeout = 60_000) fun arquivo_estragado_nao_derruba() {
        val r = Random(7)
        for (n in listOf("simples", "escritorio", "aes256", "rc4")) { val good = raw(n); repeat(60) { k -> val b = good.copyOf(if (k % 3 == 0) 20 + r.nextInt(good.size - 20) else good.size); repeat(1 + r.nextInt(30)) { b[r.nextInt(b.size)] = r.nextInt(256).toByte() }; runCatching { PdfBook.of(b) }.getOrNull()?.let { x -> for (i in 0 until minOf(3, x.count)) x.text(i).find("a"); x.topics() } } }
    }

    @Test fun girar_a_folha_leva_o_lugar_junto() { val z = Zone4(0.1f, 0.2f, 0.3f, 0.25f); val q = z.turned(1); assertEquals(0.75f, q.l, 1e-4f); assertEquals(0.1f, q.t, 1e-4f); val back = z.turned(1).turned(1).turned(1).turned(1); assertEquals(z.l, back.l, 1e-4f); assertEquals(z.b, back.b, 1e-4f); assertEquals(z.turned(2).l, z.turned(1).turned(1).l, 1e-4f); assertEquals(z.turned(-1).t, z.turned(3).t, 1e-4f) }
    @Test fun tv_fraca_guarda_menos() { val a = Load.of(1_000); val b = Load.of(3_800); assertTrue(a.cap < b.cap && a.keep < b.keep && a.bytes < b.bytes) }
}
