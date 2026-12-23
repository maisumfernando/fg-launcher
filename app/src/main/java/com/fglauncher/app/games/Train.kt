package com.fglauncher.app.games

import kotlin.math.abs
import kotlin.math.min
import kotlin.random.Random

/**
 * O trem comprido. A máquina nunca para: as setas viram, e cada passageiro que sobe acrescenta um vagão. Na estação, todos
 * descem de uma vez, e quanto mais vagões, mais vale cada um. Quem sai por um lado do mapa volta pelo outro. A partida acaba
 * quando a máquina encontra um vagão ou uma pedra. Tudo anda por tempo, de casa em casa.
 */
class Train(private val luck: Random = Random.Default) {
    enum class Phase { READY, RUNNING, OVER }
    enum class Kind { TURN, BOARD, STATION, CRASH, OPEN }
    class Beat(val kind: Kind, val at: Int = 0, val count: Int = 0)

    /** Uma casa por onde o trem passa: [at] é a casa, [way] o lado para onde se saiu dela. */
    class Step(val at: Int, val way: Int)

    var phase = Phase.READY; private set
    /** A máquina primeiro, depois os vagões. Cada um traz quem viaja nele; -1 é a máquina, e -2 um vagão vazio. */
    val riders = ArrayList<Int>()
    /** O caminho já feito, do mais novo para o mais velho: a máquina está entre [path] 1 e 0. */
    val path = ArrayDeque<Step>()
    var way = 1; private set
    /** De 0 a 1, o quanto já se andou até a próxima casa. */
    var part = 0f; private set
    var guest = 0; private set
    var guestAt = -1; private set
    /** A estação ocupa duas casas de lado; -1 quando fechada. */
    var station = -1; private set
    val rocks = LinkedHashMap<Int, Int>()
    var score = 0; private set
    /** Quantas vezes já se parou na estação. */
    var trips = 0; private set
    /** O último pagamento, para mostrar na tela, e há quanto tempo foi. */
    var paid = 0; private set
    var paidFor = 9f; private set
    var time = 0f; private set
    var gone = 0f; private set
    val beats = ArrayDeque<Beat>()
    private val wish = ArrayDeque<Int>()
    private var rest = 0f

    init {
        val start = at(COLS / 2 - 3, ROWS / 2)
        riders += listOf(-1, -2, -2)
        for (i in 0..4) path += Step(at(COLS / 2 - 3 - i, ROWS / 2), 1)
        part = 0f; path.addFirst(Step(go(start, 1), 1)); place()
    }

    /** Casas por segundo. Cada viagem deixa o trem um pouco mais ligeiro. */
    val pace: Float get() = min(11.5f, 5.4f + trips * 0.55f + riders.size * 0.035f)
    val wagons: Int get() = riders.count { it >= 0 }
    /** O que a estação pagaria agora. */
    val worth: Int get() = wagons * (wagons + 1) / 2

    /** 0 cima, 1 direita, 2 baixo, 3 esquerda. Duas viradas rápidas ficam na fila, para a curva em U sair como se pediu. */
    fun turn(to: Int) {
        if (phase == Phase.OVER) return
        val last = wish.lastOrNull() ?: way
        if (phase == Phase.READY) { phase = Phase.RUNNING; if (to == (way + 2) % 4) return }
        if (to == last || to == (last + 2) % 4 || wish.size >= 3) return
        wish += to
    }

    fun step(dt: Float) { rest += min(dt, 0.1f); while (rest >= TICK) { rest -= TICK; tick(TICK) } }

    private fun tick(h: Float) {
        time += h; paidFor += h
        if (phase == Phase.OVER) gone += h
        if (phase != Phase.RUNNING) return
        part += pace * h
        if (part >= 1f) { part -= 1f; arrive() }
    }

    private fun arrive() {
        val here = path.first().at
        if (here == guestAt) { riders += guest; score++; beats += Beat(Kind.BOARD, here, wagons); guestAt = -1; if (station < 0 && wagons >= OPENS) open(); place() }
        if (station >= 0 && (here == station || here == go(station, 1)) && wagons > 0) {
            val n = wagons; paid = worth; paidFor = 0f; score += paid; trips++
            while (riders.size > 3) riders.removeAt(riders.size - 1); for (i in 1 until riders.size) riders[i] = -2
            beats += Beat(Kind.STATION, here, n); station = -1; hinder()
        }
        val old = way; if (wish.isNotEmpty()) way = wish.removeFirst(); if (way != old) beats += Beat(Kind.TURN)
        // O lado para onde se sai desta casa é o que desenha a curva.
        path[0] = Step(here, way); val next = go(here, way)
        // A cauda sai da casa dela enquanto a máquina entra: seguir o próprio último vagão é permitido.
        val body = (1 until riders.size).map { path[it.coerceAtMost(path.size - 1)].at }.dropLast(1)
        if (next in body || next in rocks) { phase = Phase.OVER; gone = 0f; part = 0f; beats += Beat(Kind.CRASH, next); return }
        path.addFirst(Step(next, way)); while (path.size > riders.size + 3) path.removeLast()
    }

    private fun taken(): Set<Int> = path.map { it.at }.toSet() + rocks.keys + setOfNotNull(guestAt.takeIf { it >= 0 }, station.takeIf { it >= 0 }, station.takeIf { it >= 0 }?.let { go(it, 1) })
    /** Nada nasce colado na frente da máquina. */
    private fun free(room: Int = 1): Int? { val t = taken(); val head = path.first().at; return (0 until COLS * ROWS).filter { it !in t && far(it, head) > 3 && col(it) in room until COLS - room && row(it) in room until ROWS - room }.randomOrNull(luck) }
    private fun far(a: Int, b: Int): Int { val x = abs(col(a) - col(b)); val y = abs(row(a) - row(b)); return min(x, COLS - x) + min(y, ROWS - y) }

    private fun place() { val old = guest; do guest = luck.nextInt(GUESTS) while (guest == old); guestAt = free() ?: -1 }
    private fun open() { val t = taken(); station = (0 until COLS * ROWS).filter { c -> col(c) in 1 until COLS - 2 && row(c) in 1 until ROWS - 1 && c !in t && c + 1 !in t && far(c, path.first().at) > 4 }.randomOrNull(luck) ?: return; beats += Beat(Kind.OPEN, station) }
    /** Depois de cada viagem, o mapa ganha pedras e árvores, nunca duas encostadas, para sempre haver por onde passar. */
    private fun hinder() { repeat(if (trips < 3) 1 else 2) { if (rocks.size >= 14) return; val t = taken(); val c = (0 until COLS * ROWS).filter { c -> c !in t && far(c, path.first().at) > 5 && rocks.keys.none { r -> far(r, c) < 3 } }.randomOrNull(luck) ?: return; rocks[c] = luck.nextInt(4) } }

    companion object {
        const val COLS = 21
        const val ROWS = 11
        const val GUESTS = 8
        /** Com quantos passageiros a estação abre. */
        const val OPENS = 4
        private const val TICK = 1 / 120f
        fun at(c: Int, r: Int) = r * COLS + c
        fun col(a: Int) = a % COLS
        fun row(a: Int) = a / COLS
        /** A casa vizinha, dando a volta no mapa. */
        fun go(a: Int, way: Int): Int { val c = col(a); val r = row(a); return when (way) { 0 -> at(c, (r + ROWS - 1) % ROWS); 1 -> at((c + 1) % COLS, r); 2 -> at(c, (r + 1) % ROWS); else -> at((c + COLS - 1) % COLS, r) } }
    }
}
