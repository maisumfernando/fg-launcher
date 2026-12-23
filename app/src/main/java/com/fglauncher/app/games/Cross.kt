package com.fglauncher.app.games

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * A travessia do tatu. Cada seta é um pulo; no caminho há mato, estrada, rio e trilho, e atrás vem um redemoinho que não deixa
 * ninguém parado por muito tempo. As medidas são em casas: o caminho tem [COLS] de largura e não acaba nunca. Tudo anda por
 * tempo, e o jogo é o mesmo numa TV rápida ou lenta.
 */
class Cross(private val luck: Random = Random.Default) {
    enum class Phase { READY, WALKING, OVER }
    enum class Land { GRASS, ROAD, RIVER, PADS, RAIL }
    enum class End { NONE, CAR, WATER, TRAIN, WIND, AWAY }
    enum class Beat { HOP, BLOCKED, ANT, SPLASH, CRASH, WIND, BELL, TRAIN, LOG }

    /** Algo que anda numa faixa: um carro ou um tronco. [x] é a beirada da esquerda, e [w] a largura, em casas. */
    class Mover(var x: Float, val w: Float, val look: Int)
    class Lane(val row: Int, val land: Land, val look: Int) {
        /** Casas por segundo; o sinal é o lado. */
        var speed = 0f
        /** O tamanho da volta inteira: quem sai por um lado entra pelo outro com a mesma distância dos vizinhos. */
        var belt = 0f
        val movers = ArrayList<Mover>()
        /** Moitas, pedras e cupinzeiros, ou as vitórias-régias, pela coluna. */
        val things = HashMap<Int, Int>()
        val ants = HashSet<Int>()
        /** No trilho: quanto falta para o próximo trem, e onde está o que passa agora. */
        var wait = 0f; var train = Float.NaN
        val warning: Boolean get() = train.isNaN() && wait < BELL
    }

    var phase = Phase.READY; private set
    var end = End.NONE; private set
    /** Onde o tatu está, em casas. Na beira do pulo, vai de [fromX], [fromRow] até [x], [row]. */
    var x = (COLS / 2).toFloat(); private set
    var row = 0; private set
    var fromX = x; private set
    var fromRow = 0; private set
    /** Quanto do pulo já passou, de 0 a 1. */
    var hop = 1f; private set
    /** Para onde ele olha: 0 frente, 1 direita, 2 trás, 3 esquerda. */
    var face = 0; private set
    var score = 0; private set
    var ants = 0; private set
    /** A fileira que está na beira de baixo da tela. Só cresce. */
    var view = -2.2f; private set
    var time = 0f; private set
    /** Há quanto tempo acabou. */
    var gone = 0f; private set
    /** O redemoinho: a que distância, em fileiras, ele está da beira de baixo da tela. Acima de zero, já aparece. */
    var wind = -3f; private set
    val lanes = ArrayList<Lane>()
    val beats = ArrayDeque<Beat>()
    private val wish = ArrayDeque<Int>()
    private var trail = COLS / 2
    private var rest = 0f
    private var idle = 0f

    init { while (lanes.size < 5) grass(open = true); build() }

    fun lane(r: Int): Lane? = lanes.getOrNull(r - (lanes.firstOrNull()?.row ?: 0))

    /** 0 em frente, 1 direita, 2 para trás, 3 esquerda. Um pulo apressado espera o outro acabar. */
    fun go(way: Int) { if (phase == Phase.OVER) return; if (phase == Phase.READY) phase = Phase.WALKING; if (wish.size < 2) wish += way }

    fun step(dt: Float) { rest += min(dt, 0.1f); while (rest >= TICK) { rest -= TICK; tick(TICK) } }

    private fun tick(h: Float) {
        time += h; run(h)
        if (phase == Phase.OVER) { gone += h; return }
        if (hop < 1f) { hop = min(1f, hop + h / HOP); if (hop == 1f) land() }
        if (hop >= 1f && wish.isNotEmpty()) leap(wish.removeFirst())
        if (hop >= 1f) ride(h)
        if (phase == Phase.WALKING) { hit(); chase(h) }
        look(h)
        while (lanes.isNotEmpty() && lanes.first().row < view - 3) lanes.removeAt(0)
        build()
    }

    // ---- O tatu ----

    private fun leap(way: Int) {
        face = way
        val c = x.roundToInt(); val nr = row + when (way) { 0 -> 1; 2 -> -1; else -> 0 }; val nx = when (way) { 1 -> x + 1; 3 -> x - 1; else -> x }
        val to = lane(nr); val col = nx.roundToInt()
        val solid = to?.land == Land.GRASS && col in to.things
        if (to == null || nr < view.toInt() || solid || (to.land != Land.RIVER && col !in 0 until COLS)) { beats += Beat.BLOCKED; return }
        fromX = x; fromRow = row; row = nr; hop = 0f
        // Em terra firme, o tatu cai sempre no meio de uma casa.
        x = if (to.land == Land.RIVER) nx else (if (lane(fromRow)?.land == Land.RIVER && way % 2 == 0) x.roundToInt() else if (way % 2 == 0) c else col).toFloat().coerceIn(0f, COLS - 1f)
        // Vindo de um tronco, o meio da casa pode ter uma pedra: aí não dá para pular.
        if (to.land == Land.GRASS && x.toInt() in to.things) { row = fromRow; x = fromX; hop = 1f; beats += Beat.BLOCKED; return }
        idle = 0f; beats += Beat.HOP
        if (row > score) score = row
    }

    private fun land() {
        val l = lane(row) ?: return
        when (l.land) {
            Land.RIVER -> { val log = under(l); if (log == null) finish(End.WATER, Beat.SPLASH) else { // Nos troncos há lugares marcados, um por casa: ninguém fica pendurado na ponta.
                x = log.x + (x - log.x).roundToInt().coerceIn(0, log.w.toInt() - 1); beats += Beat.LOG } }
            Land.PADS -> if (x.roundToInt() !in l.things) finish(End.WATER, Beat.SPLASH) else beats += Beat.LOG
            else -> Unit
        }
        if (phase != Phase.OVER && l.ants.remove(x.roundToInt())) { ants++; beats += Beat.ANT }
    }

    private fun under(l: Lane) = l.movers.firstOrNull { x + 0.5f > it.x - 0.12f && x + 0.5f < it.x + it.w + 0.12f }
    private fun ride(h: Float) { val l = lane(row) ?: return; if (l.land == Land.RIVER) { x += l.speed * h; if (x < -0.9f || x > COLS - 0.1f) finish(End.AWAY, Beat.SPLASH) } }

    private fun hit() {
        val at = if (hop < 0.5f) fromRow else row; val l = lane(at) ?: return
        val here = fromX + (x - fromX) * hop
        when (l.land) {
            Land.ROAD -> if (l.movers.any { here + 0.78f > it.x && here + 0.22f < it.x + it.w }) finish(End.CAR, Beat.CRASH)
            Land.RAIL -> if (!l.train.isNaN() && here + 0.8f > l.train && here + 0.2f < l.train + TRAIN) finish(End.TRAIN, Beat.CRASH)
            else -> Unit
        }
    }

    private fun finish(e: End, b: Beat) { if (phase == Phase.OVER) return; phase = Phase.OVER; end = e; gone = 0f; wish.clear(); beats += b }

    // ---- A tela e o redemoinho ----

    private fun look(h: Float) {
        val want = row - 2.4f
        if (want > view) view += (want - view) * min(1f, h * 3.4f)
    }

    /** Quem fica parado, ou volta demais, é alcançado. */
    private fun chase(h: Float) {
        idle += h
        val slow = 0.20f + 0.30f * min(1f, score / 120f)
        view += slow * h
        val low = row - view
        wind = max(wind + (if (idle > 5f || low < 0.6f) 1.1f else -1.6f) * h, -3f).coerceAtMost(4f)
        if (low < -0.75f || wind > low + 0.6f) finish(End.WIND, Beat.WIND)
    }

    // ---- O mundo ----

    private fun run(h: Float) {
        for (l in lanes) when (l.land) {
            Land.ROAD, Land.RIVER -> for (m in l.movers) { m.x += l.speed * h; if (l.speed > 0 && m.x > COLS + EDGE) m.x -= l.belt else if (l.speed < 0 && m.x + m.w < -EDGE) m.x += l.belt }
            Land.RAIL -> if (l.train.isNaN()) { val before = l.warning; l.wait -= h; if (l.warning && !before && abs(l.row - row) < 7) beats += Beat.BELL; if (l.wait <= 0f) { l.train = if (l.speed > 0) -TRAIN - 1f else COLS + 1f; if (abs(l.row - row) < 7) beats += Beat.TRAIN } } else { l.train += l.speed * h; if (l.speed > 0 && l.train > COLS + 1 || l.speed < 0 && l.train < -TRAIN - 1) { l.train = Float.NaN; l.wait = 3.6f + luck.nextFloat() * 5f } }
            else -> Unit
        }
    }

    /** Põe fileiras à frente, até a de número [to]. */
    internal fun build(to: Float = view + 13) { while (lanes.last().row < to) { grass(); val n = lanes.last().row; when (luck.nextInt(10)) { in 0..4 -> road(1 + luck.nextInt(min(4, 2 + n / 25))); in 5..7 -> river(1 + luck.nextInt(min(3, 1 + n / 20 + 1))); else -> { rail(); if (n > 40 && luck.nextInt(3) == 0) rail() } } } }
    private fun next() = (lanes.lastOrNull()?.row ?: -5) + 1
    /** Há sempre um caminho: ele anda de lado em lado, e nele nunca nasce um obstáculo. */
    private fun wander(): IntRange { val to = (trail + luck.nextInt(-3, 4)).coerceIn(2, COLS - 3); val r = min(trail, to)..max(trail, to); trail = to; return r }
    private fun heat() = min(1f, max(0, next()) / 90f)

    private fun grass(open: Boolean = false) {
        repeat(if (open) 1 else 1 + luck.nextInt(3)) {
            val l = Lane(next(), Land.GRASS, luck.nextInt(1_000)); val free = if (open) trail..trail else wander()
            for (c in 0 until COLS) if (c !in free && !(open && abs(c - COLS / 2) < 3) && luck.nextInt(100) < (if (c < 2 || c > COLS - 3) 52 else 17)) l.things[c] = luck.nextInt(5)
            if (!open && luck.nextInt(5) == 0) l.ants += trail
            lanes += l
        }
    }

    private fun road(n: Int) = repeat(n) {
        val l = Lane(next(), Land.ROAD, luck.nextInt(1_000)); wander()
        l.speed = (1.5f + luck.nextFloat() * 2.1f + heat() * 1.7f) * (if (luck.nextBoolean()) 1 else -1)
        val kind = luck.nextInt(CARS.size); val w = CARS[kind]; val from = luck.nextFloat() * 3f - EDGE; var at = from
        // Sempre cabe um tatu entre dois carros, com tempo de sobra para o pulo.
        while (at < from + LOOP) { l.movers += Mover(at, w, kind * 10 + luck.nextInt(6)); at += w + max(2.4f, abs(l.speed) * 0.85f) + luck.nextFloat() * (5.4f - heat() * 2f) }
        l.belt = at - from
        if (luck.nextInt(7) == 0) l.ants += trail
        lanes += l
    }

    private fun river(n: Int) {
        var way = luck.nextBoolean(); val pads = luck.nextInt(4) == 0
        repeat(n) { i ->
            val still = pads && i % 2 == 0
            val l = Lane(next(), if (still) Land.PADS else Land.RIVER, luck.nextInt(1_000)); val free = wander()
            if (still) { for (c in free) l.things[c] = luck.nextInt(4); for (c in 1 until COLS - 1) if (luck.nextInt(3) == 0) l.things[c] = luck.nextInt(4); if (luck.nextInt(4) == 0) l.ants += trail }
            else {
                way = !way; l.speed = (0.9f + luck.nextFloat() * 1.1f + heat() * 0.8f) * (if (way) 1 else -1)
                val from = luck.nextFloat() * 2f - EDGE; var at = from; while (at < from + LOOP) { val w = (2 + luck.nextInt(3)).toFloat(); l.movers += Mover(at, w, luck.nextInt(1_000)); at += w + 1.5f + luck.nextFloat() * (1.6f + heat() * 1.2f) }
                l.belt = at - from
            }
            lanes += l
        }
    }

    private fun rail() { val l = Lane(next(), Land.RAIL, luck.nextInt(1_000)); wander(); l.speed = (if (luck.nextBoolean()) 1 else -1) * (21f + heat() * 6f); l.wait = 2f + luck.nextFloat() * 5f; lanes += l }

    companion object {
        const val COLS = 16
        /** O quanto passa da tela antes de um carro dar a volta. */
        private const val EDGE = 3f
        /** A volta nunca é menor que isto, para a troca de lado acontecer sempre fora da vista. */
        private const val LOOP = COLS + EDGE + 5f
        private const val HOP = 0.135f
        /** Quanto antes do trem o sinal toca. */
        const val BELL = 1.25f
        /** O comprimento do trem. */
        const val TRAIN = 20f
        private const val TICK = 1 / 120f
        /** As larguras: fusca, moto, picape, caminhão, ônibus e trator. */
        val CARS = floatArrayOf(1.7f, 1.2f, 2f, 3f, 3.4f, 1.7f)
        /** As cores do tatu, e quantas formigas cada uma pede ao todo. */
        val COATS = listOf(0, 8, 25, 60, 120)
        fun coats(ants: Int) = COATS.count { it <= ants }
    }
}
