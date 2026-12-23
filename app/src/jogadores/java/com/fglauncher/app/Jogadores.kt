package com.fglauncher.app

import com.fglauncher.app.games.Cake
import com.fglauncher.app.games.Cross
import com.fglauncher.app.games.Fair
import com.fglauncher.app.games.Train
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.random.Random

/** Quem joga no lugar da pessoa, nos testes das regras e nos do emulador. Cada um é chamado a cada quadro. */
object Jogadores {
    /** Solta cada fruta em cima de uma igual, se houver, ou num lugar qualquer. */
    class Feirante(seed: Int = 1) : (Fair) -> Unit {
        private val luck = Random(seed); private var goal = 480f; private var pondered = -1
        override fun invoke(g: Fair) {
            if (g.phase == Fair.Phase.OVER || g.wait > 0f) return
            if (pondered != g.fruits.size * 100 + g.now) { pondered = g.fruits.size * 100 + g.now; goal = g.fruits.filter { it.kind == g.now && it.landed }.minByOrNull { it.y }?.x ?: (Fair.LEFT + luck.nextFloat() * (Fair.RIGHT - Fair.LEFT)) }
            val r = Fair.SIZES[g.now]; val x = goal.coerceIn(Fair.LEFT + r + 2, Fair.RIGHT - r - 2)
            if (abs(g.hand - x) < 14f) { g.drop(); pondered = -1 } else g.nudge(if (x > g.hand) 1 else -1)
        }
    }

    /** Olha antes de pular, e anda de lado quando a frente está fechada. */
    class Tatu(seed: Int = 1) : (Cross) -> Unit {
        private val luck = Random(seed); private var tick = 0; private var stuck = 0; private var best = 0
        private fun safe(g: Cross, r: Int, x: Float): Boolean {
            val l = g.lane(r) ?: return true; val c = x.roundToInt()
            return when (l.land) {
                Cross.Land.GRASS -> c in 0 until Cross.COLS && c !in l.things
                Cross.Land.ROAD -> c in 0 until Cross.COLS && (0..5).all { k -> val t = 0.07f * k; l.movers.none { m -> val mx = m.x + l.speed * t; c + 0.9f > mx && c + 0.1f < mx + m.w } }
                Cross.Land.RIVER -> l.movers.any { m -> val mx = m.x + l.speed * 0.14f; x + 0.5f > mx + 0.05f && x + 0.5f < mx + m.w - 0.05f }
                Cross.Land.PADS -> c in l.things
                Cross.Land.RAIL -> l.train.isNaN() && !l.warning
            }
        }
        override fun invoke(g: Cross) {
            if (g.score > best) { best = g.score; stuck = 0 } else stuck++
            if (g.phase == Cross.Phase.OVER || g.hop < 1f || tick++ % 5 != 0) return
            if (safe(g, g.row + 1, g.x)) { g.go(0); return }
            val way = if (luck.nextBoolean()) 1 else 3; if (stuck > 25 && safe(g, g.row, g.x + if (way == 1) 1 else -1)) g.go(way)
        }
    }

    /** Solta perto do meio; [skill] é o quanto erra, em medidas do jogo, e [eye], a pontaria. */
    class Confeiteiro(private val skill: Float, seed: Int = 1, private val eye: Float = 90f) : (Cake) -> Unit {
        private val luck = Random(seed); private var layer = -1; private var off = 0f
        override fun invoke(g: Cake) {
            if (g.phase == Cake.Phase.OVER || g.falling) return
            if (g.layers.size != layer) { layer = g.layers.size; off = (luck.nextFloat() * 2 - 1) * skill }
            if (abs(g.x - g.layers.last().x - off) < g.pace / eye) g.release()
        }
    }

    /** Vai pelo caminho mais curto até o passageiro ou, com o trem cheio, até a estação. */
    class Maquinista(private val full: Int = 8) : (Train) -> Unit {
        private var last = -1
        override fun invoke(g: Train) {
            val head = g.path.first().at; if (g.phase == Train.Phase.OVER || head == last) return; last = head
            val goal = if (g.station >= 0 && g.wagons >= full) g.station else g.guestAt
            val body = g.riders.indices.map { g.path[it.coerceAtMost(g.path.size - 1)].at }.toSet() + g.rocks.keys
            val from = HashMap<Int, Pair<Int, Int>>(); val open = ArrayDeque(listOf(head)); from[head] = -1 to -1
            while (open.isNotEmpty() && goal !in from) { val c = open.removeFirst(); for (w in 0..3) { if (c == head && w == (g.way + 2) % 4) continue; val n = Train.go(c, w); if (n in from || n in body) continue; from[n] = c to w; open += n } }
            var c = goal; var way = -1
            if (goal in from) while (c != head) { way = from.getValue(c).second; c = from.getValue(c).first } else way = (0..3).firstOrNull { it != (g.way + 2) % 4 && Train.go(head, it) !in body } ?: -1
            if (way >= 0) g.turn(way)
        }
    }

    /** O jogador de qualquer um dos quatro. */
    fun todos(): (Any) -> Unit { val a = Feirante(3); val b = Tatu(3); val c = Confeiteiro(7f, 3); val d = Maquinista(9); return { g -> when (g) { is Fair -> a(g); is Cross -> b(g); is Cake -> c(g); is Train -> d(g) } } }
}
