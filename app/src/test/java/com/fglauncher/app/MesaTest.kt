package com.fglauncher.app

import com.fglauncher.app.desk.Area
import com.fglauncher.app.desk.Geometry
import com.fglauncher.app.desk.Limits
import com.fglauncher.app.desk.Shape
import com.fglauncher.app.desk.Zone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** As contas das janelas do modo desktop. */
class MesaTest {
    private val mesa = Area(0f, 0f, 1230f, 620f)
    private fun dentro(b: Area) = b.x >= mesa.x - 0.01f && b.y >= mesa.y - 0.01f && b.right <= mesa.right + 0.01f && b.bottom <= mesa.bottom + 0.01f
    private fun cruza(a: Area, b: Area) = a.x < b.right - 0.01f && b.x < a.right - 0.01f && a.y < b.bottom - 0.01f && b.y < a.bottom - 0.01f

    @Test fun encaixes_cabem_e_nao_se_cobrem() {
        Zone.entries.forEach { assertTrue("$it", dentro(Geometry.zone(it, mesa))) }
        for (par in listOf(Zone.LEFT to Zone.RIGHT, Zone.TOP to Zone.BOTTOM, Zone.TOP_LEFT to Zone.BOTTOM_RIGHT, Zone.THIRD_LEFT to Zone.THIRD_MIDDLE, Zone.THIRD_MIDDLE to Zone.THIRD_RIGHT))
            assertTrue("$par", !cruza(Geometry.zone(par.first, mesa), Geometry.zone(par.second, mesa)))
        assertEquals(mesa, Geometry.zone(Zone.FULL, mesa))
    }

    @Test fun soltar_na_borda_encaixa() {
        assertEquals(Zone.LEFT, Geometry.snap(3f, 300f, mesa)); assertEquals(Zone.RIGHT, Geometry.snap(1228f, 300f, mesa))
        assertEquals(Zone.FULL, Geometry.snap(600f, 2f, mesa)); assertEquals(Zone.FREE, Geometry.snap(600f, 300f, mesa))
        assertEquals(Zone.TOP_LEFT, Geometry.snap(2f, 40f, mesa)); assertEquals(Zone.BOTTOM_RIGHT, Geometry.snap(1229f, 600f, mesa))
    }

    @Test fun setas_do_teclado_encaixam_e_desfazem() {
        assertEquals(Zone.LEFT, Geometry.step(Zone.FREE, -1, 0)); assertEquals(Zone.FREE, Geometry.step(Zone.LEFT, 1, 0))
        assertEquals(Zone.TOP_LEFT, Geometry.step(Zone.LEFT, 0, -1)); assertEquals(Zone.FULL, Geometry.step(Zone.FREE, 0, -1))
        assertEquals(Zone.FREE, Geometry.step(Zone.FULL, 0, 1)); assertEquals(null, Geometry.step(Zone.FREE, 0, 1))
    }

    @Test fun a_barra_de_titulo_nunca_some() {
        for (b in listOf(Area(-5000f, -90f, 400f, 300f), Area(9000f, 9000f, 400f, 300f), Area(10f, 10f, 9000f, 9000f), Area(0f, 0f, 1f, 1f))) {
            val k = Geometry.keep(b, mesa)
            assertTrue("$k", k.y >= mesa.y && k.y + Geometry.BAR <= mesa.bottom && k.right >= mesa.x + 60 && k.x <= mesa.right - 60)
            assertTrue("$k", k.w in Geometry.MIN_W..mesa.w && k.h in Geometry.MIN_H..mesa.h)
        }
    }

    @Test fun puxar_a_borda_segura_o_lado_oposto() {
        val b = Area(200f, 100f, 500f, 300f)
        for (edge in listOf(Geometry.L, Geometry.R, Geometry.T, Geometry.B, Geometry.L or Geometry.T, Geometry.R or Geometry.B, Geometry.L or Geometry.B, Geometry.R or Geometry.T))
            for (d in listOf(-900f, -60f, 0f, 45f, 900f)) for (s in Shape.entries) {
                val n = Geometry.resize(b, edge, d, d, mesa, s)
                assertTrue("$edge $d $s $n", dentro(n))
                if (edge and Geometry.L != 0) assertEquals(b.right, n.right, 0.01f) else assertEquals(b.x, n.x, 0.01f)
                if (edge and Geometry.T != 0) assertEquals(b.bottom, n.bottom, 0.01f) else assertEquals(b.y, n.y, 0.01f)
                if (s == Shape.ANY) assertTrue("$n", n.w >= Geometry.MIN_W - 0.01f && n.h >= Geometry.MIN_H - 0.01f)
                else assertEquals("$edge $d $s $n", s.ratio, n.w / (n.h - Geometry.BAR), 0.01f)
            }
        assertEquals(Area(200f, 100f, 560f, 340f), Geometry.resize(b, Geometry.R or Geometry.B, 60f, 40f, mesa))
    }

    @Test fun proporcoes_valem_para_o_conteudo() {
        for (s in Shape.entries.drop(1)) { val n = Geometry.shaped(Area(300f, 80f, 640f, 420f), s, mesa); assertTrue("$s $n", dentro(n)); assertEquals("$s", s.ratio, n.w / (n.h - Geometry.BAR), 0.01f) }
    }

    @Test fun janelas_novas_nao_cobrem_a_barra_das_outras() {
        val abertas = ArrayList<Area>()
        repeat(12) { abertas += Geometry.next(620f, 420f, mesa, abertas) }
        assertTrue(abertas.all(::dentro))
        assertTrue("sete primeiras em lugares diferentes", abertas.take(7).distinct().size == 7)
    }

    @Test fun organizar_divide_a_mesa_sem_sobra() {
        for (n in 1..12) {
            val t = Geometry.tile(n, mesa)
            assertEquals(n, t.size); assertTrue("$n", t.all(::dentro))
            for (i in t.indices) for (j in i + 1 until n) assertTrue("$n: $i e $j", !cruza(t[i], t[j]))
            val area = t.sumOf { (it.w * it.h).toDouble() } / (mesa.w * mesa.h)
            assertTrue("$n: $area", area > 0.93)
        }
    }

    @Test fun visao_geral_cabe_e_nao_se_cobre() {
        for (n in 1..12) {
            val todas = List(n) { Area(20f * it, 10f * it, 300f + 60 * (it % 5), 240f + 50 * (it % 4)) }
            val v = Geometry.overview(todas, mesa)
            assertTrue("$n", v.all(::dentro))
            for (i in v.indices) { assertEquals(todas[i].w / todas[i].h, v[i].w / v[i].h, 0.01f); for (j in i + 1 until n) assertTrue("$n: $i e $j", !cruza(v[i], v[j])) }
        }
    }

    @Test fun mudar_o_tamanho_da_interface_leva_as_janelas_junto() {
        val outra = Area(0f, 0f, 960f, 480f)
        val n = Geometry.move(Area(615f, 310f, 400f, 300f), mesa, outra)
        assertEquals(480f, n.x, 1f); assertEquals(240f, n.y, 1f); assertTrue(n.right <= outra.right && n.w >= Geometry.MIN_W)
    }

    @Test fun limites_crescem_com_a_memoria() {
        val l = listOf(900, 1_900, 2_900, 3_900).map(Limits::of)
        assertEquals(l, l.sortedBy { it.windows }); assertEquals(l, l.sortedBy { it.pages }); assertTrue(l.all { it.pages >= 1 && it.windows >= 4 })
    }
}

/** Os acentos do teclado brasileiro. */
class AbntTest {
    private fun escreve(vararg t: Pair<Char, Boolean>): String { val a = com.fglauncher.app.mouse.Abnt(); return t.joinToString("") { (c, morta) -> a.type(c, morta) } }

    @Test fun acento_espera_a_letra() {
        assertEquals("ação", escreve('a' to false, 'ç' to false, '~' to true, 'a' to false, 'o' to false))
        assertEquals("É", escreve('´' to true, 'E' to false)); assertEquals("às", escreve('`' to true, 'a' to false, 's' to false))
        assertEquals("ü", escreve('¨' to true, 'u' to false)); assertEquals("ô", escreve('^' to true, 'o' to false))
    }

    @Test fun acento_sozinho_e_repetido() {
        assertEquals("~", escreve('~' to true, ' ' to false)); assertEquals("^", escreve('^' to true, '^' to true)); assertEquals("´t", escreve('´' to true, 't' to false))
        assertEquals("~´a", escreve('~' to true, '´' to true, 'a' to false))
    }
}

/** A barra de endereço: o que é endereço e o que é assunto. */
class EnderecoTest {
    private fun r(s: String) = com.fglauncher.app.desk.Links.resolve(s, "duckduckgo")
    @Test fun enderecos() {
        assertEquals("https://ifto.edu.br", r(" ifto.edu.br ")); assertEquals("https://www.gov.br/pt-br", r("www.gov.br/pt-br")); assertEquals("http://exemplo.com/a?b=c", r("http://exemplo.com/a?b=c"))
        assertEquals("http://192.168.0.1:8080/x", r("192.168.0.1:8080/x")); assertEquals("https://câmara.leg.br", r("câmara.leg.br"))
    }
    @Test fun assuntos() {
        assertEquals("https://duckduckgo.com/?q=o+que+%C3%A9+entulho", r("o que é entulho")); assertEquals("https://duckduckgo.com/?q=palmas", r("palmas")); assertEquals("https://duckduckgo.com/?q=1.5%2B2", r("1.5+2")); assertEquals("", r("  "))
        assertTrue(r("javascript:alert(1)").startsWith("https://duckduckgo.com/?q=")); assertTrue(r("file:///sdcard").startsWith("https://duckduckgo.com/?q="))
    }
}

/** Ícones, pastas e widgets da área de trabalho. */
class AreaDeTrabalhoTest {
    private val g = com.fglauncher.app.desk.Grid
    private fun p(id: Int, what: String, x: Int, y: Int, w: Int = 1, h: Int = 1) = com.fglauncher.app.desk.Piece(id, what, x, y, w, h)
    private fun limpo(l: List<com.fglauncher.app.desk.Piece>, c: Int = 10, r: Int = 5): Boolean { for (i in l.indices) { val a = l[i]; if (a.x < 0 || a.y < 0 || a.x + a.w > c || a.y + a.h > r) return false; for (j in i + 1 until l.size) if (a.hits(l[j])) return false }; return l.map { it.id }.distinct().size == l.size }

    @Test fun casa_vaga_desce_a_coluna() { val l = listOf(p(1, "a", 0, 0), p(2, "b", 0, 1)); assertEquals(0 to 2, g.free(l, 1, 1, 10, 5)); assertEquals(1 to 0, g.free(l, 2, 5, 10, 5)); assertEquals(null, g.free(listOf(p(1, "w:x", 0, 0, 10, 5)), 1, 1, 10, 5)) }

    @Test fun um_sobre_o_outro_vira_pasta() {
        val l = g.move(listOf(p(1, "a", 0, 0), p(2, "b", 3, 0)), 1, 3, 0, 10, 5)
        assertEquals(1, l.size); assertEquals(listOf("b", "a"), l[0].inside); assertEquals(3, l[0].x)
        val m = g.move(l + p(9, "c", 0, 0), 9, 3, 0, 10, 5); assertEquals(listOf("b", "a", "c"), m.single().inside)
        val fora = g.takeOut(m, m[0].id, "a", 10, 5); assertEquals(2, fora.size); assertTrue(limpo(fora)); val so = g.takeOut(fora, fora.first { it.folder }.id, "b", 10, 5); assertTrue(so.none { it.folder }); assertEquals(setOf("a", "b", "c"), so.map { it.what }.toSet())
    }

    @Test fun widget_empurra_os_icones_sem_perder_nenhum() {
        val l = (0 until 5).map { p(it + 1, "a$it", 0, it) } + p(10, "w:relogio", 4, 0, 3, 2)
        val n = g.move(l, 10, 0, 0, 10, 5); assertEquals(6, n.size); assertTrue("$n", limpo(n)); assertEquals(0 to 0, n.first { it.id == 10 }.let { it.x to it.y })
        val cheio = listOf(p(1, "w:a", 0, 0, 5, 5), p(2, "w:b", 5, 0, 5, 5)); assertTrue(limpo(g.move(cheio, 1, 5, 0, 10, 5)))
    }

    @Test fun mudar_o_tamanho_da_tela_nao_perde_nada() {
        val l = (0 until 20).map { p(it + 1, "a$it", it / 5, it % 5) } + p(30, "w:clima", 7, 3, 3, 2)
        val n = g.fit(l, 8, 4); assertEquals(l.size, n.size); assertTrue("$n", limpo(n, 8, 4))
        assertTrue(limpo(g.tidy(n, 8, 4) { it.what }, 8, 4)); assertTrue(limpo(g.grow(n, 30, 4, 2, 8, 4), 8, 4))
    }
}
