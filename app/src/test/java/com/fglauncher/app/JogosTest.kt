package com.fglauncher.app

import com.fglauncher.app.games.Flight
import com.fglauncher.app.games.Floor
import com.fglauncher.app.games.Piece
import com.fglauncher.app.games.Tile
import com.fglauncher.app.games.Twenty
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** As regras dos três jogos, jogadas por conta milhares de vezes. */
class JogosTest {
    // ---- 2048 ----

    private fun board(vararg v: Int) = Twenty(v.withIndex().filter { it.value > 0 }.mapIndexed { i, (c, n) -> Tile(i + 1, n, c) }, 0, 50)
    private fun values(t: Twenty) = IntArray(16).also { v -> t.tiles.filter { !it.born }.forEach { v[it.cell] = it.value } }.toList()

    @Test fun `no 2048 iguais se juntam uma vez por lance`() {
        val b = board(2, 2, 2, 2, 4, 2, 2, 0, 2, 0, 0, 2, 0, 0, 0, 8)
        assertEquals(listOf(4, 4, 0, 0, 4, 4, 0, 0, 4, 0, 0, 0, 8, 0, 0, 0), values(b.move(Twenty.Way.LEFT)!!))
        assertEquals(listOf(0, 0, 4, 4, 0, 0, 4, 4, 0, 0, 0, 4, 0, 0, 0, 8), values(b.move(Twenty.Way.RIGHT)!!))
        assertEquals(16, b.move(Twenty.Way.LEFT)!!.score)
        val c = board(2, 0, 0, 0, 2, 0, 0, 0, 4, 0, 0, 0, 0, 0, 0, 0)
        assertEquals(listOf(4, 0, 0, 0, 4, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0), values(c.move(Twenty.Way.UP)!!))
        assertEquals(listOf(0, 0, 0, 0, 0, 0, 0, 0, 4, 0, 0, 0, 4, 0, 0, 0), values(c.move(Twenty.Way.DOWN)!!))
    }

    @Test fun `no 2048 lance que nao mexe em nada nao conta`() {
        assertNull(board(2, 4, 8, 16).move(Twenty.Way.LEFT)); assertNull(board(2, 4, 8, 16).move(Twenty.Way.UP)); assertNotNull(board(2, 4, 8, 16).move(Twenty.Way.DOWN))
        assertTrue(board(2, 4, 2, 4, 4, 2, 4, 2, 2, 4, 2, 4, 4, 2, 4, 2).stuck); assertFalse(board(2, 4, 2, 4, 4, 2, 4, 2, 2, 4, 2, 4, 4, 2, 4, 4).stuck)
    }

    @Test fun `no 2048 partidas inteiras fecham as contas`() {
        for (seed in 0 until 300) {
            val luck = Random(seed); var g = Twenty.start(luck); var steps = 0
            while (!g.stuck) {
                val n = Twenty.Way.entries.shuffled(luck).firstNotNullOfOrNull { g.move(it, luck) }!!
                assertEquals("uma casa, uma peça", n.tiles.size, n.tiles.map { it.cell }.toSet().size); assertEquals("cada peça com o seu número", n.tiles.size, n.tiles.map { it.id }.toSet().size)
                assertEquals("a soma cresce só com a peça nova", g.tiles.sumOf { it.value } + n.tiles.single { it.born }.value, n.tiles.sumOf { it.value }); assertEquals(g.score + n.gained, n.score)
                val back = Twenty.load(n.save())!!; assertEquals(n.tiles.associate { it.cell to it.value }, back.tiles.associate { it.cell to it.value }); assertEquals(n.score, back.score)
                g = n; steps++
            }
            assertTrue(steps > 20)
        }
        for (bad in listOf("", "5", "5;1,2", "x;" + List(16) { 2 }.joinToString(","), "5;" + List(16) { 3 }.joinToString(","), "0;" + List(16) { 0 }.joinToString(","))) assertNull(bad, Twenty.load(bad))
    }

    // ---- Tucano ----

    /** Um piloto atento: bate as asas quando está abaixo do meio do próximo vão. */
    private fun fly(seed: Int, most: Int, frame: Float = 1 / 60f): Flight {
        val f = Flight(Random(seed)); f.flap(); var t = 0f
        while (f.phase == Flight.Phase.FLYING && f.score < most && t < 900f) {
            val g = f.gates.firstOrNull { it.x > Flight.AT - Flight.POST - 16f }
            val want = if (g == null) Flight.HIGH * 0.46f else (g.top + g.foot) / 2 + 26f
            if (f.y > want && f.speedY > -60f) f.flap()
            f.step(frame); t += frame
        }
        return f
    }

    @Test fun `o tucano sempre tem por onde passar`() {
        for (seed in 0 until 40) { val f = fly(seed, 80); assertTrue("semente $seed parou em ${f.score}", f.score >= 80); assertTrue("pequis", f.pequis > 15) }
    }

    @Test fun `o voo e o mesmo em qualquer taxa de quadros`() {
        fun height(frame: Float): List<Int> { val f = Flight(Random(3)); val out = ArrayList<Int>(); f.flap(); var n = 0; var t = 0f; while (n < 6) { f.step(frame); t += frame; if (t >= (n + 1) * 0.1f - 1e-4) { out += f.y.toInt(); n++ } }; return out }
        val a = height(1 / 60f); val b = height(1 / 30f); a.zip(b).forEach { (x, y) -> assertTrue("$a $b", kotlin.math.abs(x - y) <= 14) }
    }

    @Test fun `sem bater as asas ele cai e a partida acaba`() {
        val f = Flight(Random(1)); repeat(400) { f.step(1 / 60f) }; assertEquals("espera o primeiro toque", Flight.Phase.READY, f.phase)
        f.flap(); repeat(400) { f.step(1 / 60f) }; assertEquals(Flight.Phase.DOWN, f.phase); val s = f.score; f.flap(); f.step(1f); assertEquals(s, f.score); assertEquals(Flight.Phase.DOWN, f.phase)
        assertTrue(Flight.Beat.HIT in f.beats && Flight.Beat.GROUND in f.beats); assertEquals(1, Flight.hats(0)); assertEquals(Flight.HATS.size, Flight.hats(9_999))
    }

    // ---- Ladrilhos ----

    @Test fun `fileira pronta sai e a de uma cor so vale mais`() {
        val v = IntArray(64); for (x in 0 until 7) v[x] = 1; for (y in 1 until 8) v[y * 8 + 7] = 2
        val same = Floor(v, listOf(Piece(0, 0, 1), Piece(0, 0, 3), null), 0, 0, 0)
        val both = same.place(0, 7, 0, Random(1))!!; assertEquals(2, both.rows); assertEquals(1, both.pure); assertEquals(15, both.cleared.size); assertEquals(1 + 30 + 20, both.gained); assertTrue(both.floor.cells.all { it == 0 })
        assertNull("casa ocupada", same.place(0, 0, 0)); assertNull("fora do piso", same.place(0, 8, 0)); assertNull("mão vazia", same.place(2, 0, 1))
    }

    @Test fun `quatro giros devolvem a peca e nenhum muda o tamanho`() {
        for (s in 0 until Floor.shapes) { val a = Piece(s, 0, 1); var p = a; repeat(4) { p = p.turned(); assertEquals(a.cells.size, p.cells.toSet().size); assertTrue(p.cells.minOf { it.first } == 0 && p.cells.minOf { it.second } == 0) }; assertEquals(a.cells.toSet(), p.cells.toSet()) }
    }

    @Test fun `ladrilhos jogados por conta rendem partidas longas e sem sobreposicao`() {
        var total = 0
        for (seed in 0 until 24) {
            val luck = Random(seed); var f = Floor.start(luck); var steps = 0
            while (!f.over && steps < 500) {
                if (f.blocked) { f = f.swap(luck)!!; continue }
                // Uma pessoa sem pressa: olha todos os lugares e prefere fechar fileiras e deixar poucos buracos.
                var best: Triple<Floor.Done, Int, Int>? = null
                for (slot in 0..2) { val base = f.hand[slot] ?: continue; for (r in 0..3) { val p = Piece(base.shape, r, base.color); val g = Floor(f.cells, f.hand.mapIndexed { i, q -> if (i == slot) p else q }, f.score, f.lines, f.swaps, f.streak)
                    for (y in 0..8 - p.height) for (x in 0..8 - p.width) if (g.fits(p, x, y)) { val d = g.place(slot, x, y, Random(steps))!!; val c = d.floor.cells; val rough = (0 until 64).count { i -> c[i] == 0 && listOf(i % 8 > 0 && c[i - 1] == 0, i % 8 < 7 && c[i + 1] == 0, i > 7 && c[i - 8] == 0, i < 56 && c[i + 8] == 0).count { it } <= 1 }; val v = d.rows * 60 - rough * 7 - c.count { it != 0 }; if (best == null || v > best!!.second) best = Triple(d, v, slot) } } }
                val d = best!!.first; assertEquals(f.cells.count { it != 0 } + f.hand[best!!.third]!!.cells.size - d.cleared.size, d.floor.cells.count { it != 0 }); assertTrue(d.floor.swaps <= Floor.MOST); assertTrue(d.floor.hand.any { it != null })
                f = d.floor; steps++
                val back = Floor.load(f.save())!!; assertEquals(f.save(), back.save())
            }
            total += steps
        }
        assertTrue("média de ${total / 24} peças", total / 24 > 60)
        for (bad in listOf("", "1,2,3", "1,1,1,0;" + "9".repeat(64) + ";-,-,-", "1,1,1,0;" + "0".repeat(64) + ";-,-,-", "1,1,1,0;" + "0".repeat(63) + ";0.0.1,-,-")) assertNull(bad, Floor.load(bad))
    }
}
