package com.fglauncher.app

import com.fglauncher.app.games.Cake
import com.fglauncher.app.games.Cross
import com.fglauncher.app.games.Fair
import com.fglauncher.app.games.Train
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot
import kotlin.random.Random

/** As regras dos quatro jogos da 1.5, jogadas por conta até o fim muitas vezes. */
class JogosNovosTest {
    private fun <G> joga(g: G, player: (G) -> Unit, step: (G) -> Unit, over: (G) -> Boolean, max: Int = 60 * 600, look: (G) -> Unit = {}) { var n = 0; while (!over(g) && n++ < max) { player(g); step(g); look(g) } }

    // ---- Feira de frutas ----

    @Test fun `na feira as frutas nao se atravessam nem saem do caixote`() {
        val ends = (1..12).map { seed ->
            val g = Fair(Random(seed)); var last = 0
            joga(g, Jogadores.Feirante(seed), { it.step(1 / 60f); it.beats.clear() }, { it.phase == Fair.Phase.OVER }) {
                assertTrue("os pontos só sobem", it.score >= last); last = it.score
                for (f in it.fruits) assertTrue("dentro do caixote", f.x >= Fair.LEFT + f.radius - 0.6f && f.x <= Fair.RIGHT - f.radius + 0.6f && f.y <= Fair.FLOOR - f.radius + 0.6f)
                val calm = it.fruits.filter { f -> f.age > 1f }; for (i in calm.indices) for (j in i + 1 until calm.size) { val a = calm[i]; val b = calm[j]; assertTrue("uma dentro da outra", a.radius + b.radius - hypot(a.x - b.x, a.y - b.y) < 7f) }
            }
            assertEquals("toda partida acaba", Fair.Phase.OVER, g.phase); g.score
        }
        assertTrue("dá para jogar um bom tempo: $ends", ends.average() > 400)
    }

    @Test fun `na feira duas iguais viram a seguinte`() {
        val g = Fair.load("0,0,2,3;2,460,482,0;2,520,482,0")!!; repeat(120) { g.step(1 / 60f) }
        assertEquals("separadas, ficam como estão", listOf(2, 2), g.fruits.map { it.kind })
        val h = Fair.load("0,0,2,3;2,460,482,0;2,506,482,0")!!; repeat(120) { h.step(1 / 60f) }; assertEquals(listOf(3), h.fruits.map { it.kind }); assertEquals(6, h.score)
    }

    @Test fun `a feira guardada volta igual, e texto estragado nao derruba`() {
        val g = Fair(Random(4)); val p = Jogadores.Feirante(4); repeat(60 * 25) { p(g); g.step(1 / 60f) }; val text = g.save(); val back = Fair.load(text)
        assertNotNull(back); assertEquals(g.fruits.map { it.kind }, back!!.fruits.map { it.kind }); assertEquals(g.score, back.score); assertEquals(g.now to g.next, back.now to back.next)
        for (bad in listOf("", "x", "1,2,3", "1,2,3,4", "a,b,c,d;1,2,3,4", "1,1,1,1;9,9")) assertNull(bad, Fair.load(bad)); assertEquals("nada a guardar antes de começar", "", Fair().save())
    }

    // ---- Travessia do tatu ----

    @Test fun `na travessia sempre ha um caminho`() {
        for (seed in 1..60) {
            val g = Cross(Random(seed)); g.build(500f); var reach = setOf(Cross.COLS / 2)
            for (l in g.lanes.filter { it.row >= 0 }) {
                fun free(c: Int) = c in 0 until Cross.COLS && when (l.land) { Cross.Land.GRASS -> c !in l.things; Cross.Land.PADS -> c in l.things; else -> true }
                val next = reach.filter(::free).toMutableSet(); val open = ArrayDeque(next); while (open.isNotEmpty()) { val c = open.removeFirst(); for (n in listOf(c - 1, c + 1)) if (free(n) && next.add(n)) open += n }
                assertTrue("semente $seed, fileira ${l.row} (${l.land}): sem saída", next.isNotEmpty()); reach = next
                // Depois de uma volta inteira, dois carros ou troncos continuam separados.
                if (l.movers.isNotEmpty()) { val m = l.movers.sortedBy { it.x }; for ((a, b) in m.zipWithNext()) assertTrue("${l.land} emendados", b.x - a.x - a.w > 1.2f); assertTrue("a emenda da volta", m.first().x + l.belt - m.last().x - m.last().w > 1.2f) }
            }
        }
    }

    @Test fun `quem fica parado na travessia e alcancado, e quem anda vai longe`() {
        val still = Cross(Random(2)); still.go(0); joga(still, {}, { it.step(1 / 60f) }, { it.phase == Cross.Phase.OVER }, 60 * 90); assertEquals(Cross.Phase.OVER, still.phase); assertTrue("não na hora", still.time > 5f)
        val far = (1..40).map { s -> val g = Cross(Random(s)); joga(g, Jogadores.Tatu(s), { it.step(1 / 60f); it.beats.clear() }, { it.phase == Cross.Phase.OVER || it.score > 400 }, 60 * 240); g.score }
        assertTrue("em média ${far.average()}: $far", far.average() > 20); assertTrue("alguém vai longe: $far", far.max() > 60)
    }

    // ---- Bolo nas alturas ----

    @Test fun `no bolo o que sobra e cortado e o acerto nao perde nada`() {
        for (seed in 1..20) { val g = Cake(Random(seed)); joga(g, Jogadores.Confeiteiro(2f, seed, 230f), { it.step(1 / 120f) }, { it.phase == Cake.Phase.OVER || it.score >= 60 }, 120 * 600); assertEquals("quem acerta sempre não cai", 60, g.score); assertTrue("e quase não perde bolo", g.layers.all { it.w > Cake.FULL * 0.75f }) }
        for (seed in 1..20) { val g = Cake(Random(seed)); joga(g, Jogadores.Confeiteiro(26f, seed), { it.step(1 / 120f); it.beats.clear() }, { it.phase == Cake.Phase.OVER }, 120 * 600)
            assertEquals(Cake.Phase.OVER, g.phase); for ((a, b) in g.layers.zipWithNext()) { assertTrue("cabe em cima da debaixo", b.x - b.w / 2 >= a.x - a.w / 2 - 8f && b.x + b.w / 2 <= a.x + a.w / 2 + 8f); assertTrue(b.from >= -0.01f && b.from + b.w <= Cake.FULL + 0.01f && b.w > 0f) } }
    }

    // ---- Trem comprido ----

    @Test fun `no trem nada nasce em cima de nada e a estacao paga o combinado`() {
        val ends = (1..30).map { seed ->
            val g = Train(Random(seed)); g.turn(1); var last = 0; var paid = 0
            joga(g, Jogadores.Maquinista(6 + seed % 6), { it.step(1 / 60f) }, { it.phase == Train.Phase.OVER || it.score > 900 }) {
                val busy = it.rocks.keys.toList() + listOf(it.guestAt, it.station).filter { a -> a >= 0 } + (if (it.station >= 0) listOf(Train.go(it.station, 1)) else emptyList()); assertEquals("uma coisa por casa", busy.size, busy.toSet().size)
                while (it.beats.isNotEmpty()) { val b = it.beats.removeFirst(); if (b.kind == Train.Kind.STATION) { paid++; assertEquals(b.count * (b.count + 1) / 2, it.paid); assertTrue(b.count >= Train.OPENS) } }
                assertTrue(it.score >= last); last = it.score
            }
            g.score
        }
        assertTrue("em média ${ends.average()}: $ends", ends.average() > 120)
    }

    @Test fun `o trem da a volta no mapa e nao vira para tras`() {
        val g = Train(Random(1)); g.turn(3); assertEquals("começa sem dar ré", 1, g.way); val row = Train.row(g.path.first().at)
        repeat(60 * 6) { if (g.phase == Train.Phase.RUNNING) g.step(1 / 60f) }; assertEquals("na mesma linha, sem bater em nada", Train.Phase.RUNNING, g.phase); assertEquals(row, Train.row(g.path.first().at))
        g.turn(0); g.turn(3); repeat(60) { g.step(1 / 60f) }; assertEquals("a curva em U sai como se pediu", 3, g.way)
    }
}
