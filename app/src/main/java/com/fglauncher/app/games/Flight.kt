package com.fglauncher.app.games

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * O voo do tucano. OK bate as asas; no caminho há buritis, que sobem do chão, e galhos com ninhos de guaxe, que descem do alto.
 * Pequi vale chapéu, e cafezinho dá um turbo em que nada segura o tucano. As medidas são as de uma tela de [WIDE] por [HIGH],
 * e tudo anda por tempo: o jogo é o mesmo numa TV rápida ou lenta.
 */
class Flight(private val luck: Random = Random.Default) {
    enum class Phase { READY, FLYING, FALLING, DOWN }
    enum class Prize { PEQUI, COFFEE }
    enum class Beat { FLAP, GATE, PEQUI, COFFEE, CALM, HIT, GROUND }

    /** Uma passagem. O vão vai de [top] a [foot]; [bend] é o quanto o buriti ainda balança depois de um turbo ter passado por ele. */
    class Gate(var x: Float, val top: Float, val foot: Float, val look: Int) { var passed = false; var bend = 0f }
    class Treat(var x: Float, val y: Float, val kind: Prize) { var taken = 0f }
    /** Uma visita: algum bicho ou coisa que cruza a cena só pela graça. */
    class Guest(val kind: Int, var x: Float) { var age = 0f; val follow = floatArrayOf(1f, 1f, 0.32f, 0.22f)[kind]; val own = floatArrayOf(95f, 0f, 14f, 30f)[kind] }

    var phase = Phase.READY; private set
    var y = HIGH * 0.46f; private set
    var speedY = 0f; private set
    /** Quanto já voou. As camadas do cenário e a hora do dia andam por aqui. */
    var far = 0f; private set
    var score = 0; private set
    var pequis = 0; private set
    var turbo = 0f; private set
    /** Tempo de folga em que nada o derruba, no fim do turbo. */
    var ghost = 0f; private set
    var time = 0f; private set
    /** Há quanto tempo bateu as asas pela última vez. */
    var wing = 9f; private set
    var tilt = 0f; private set
    val gates = ArrayList<Gate>()
    val treats = ArrayList<Treat>()
    val guests = ArrayList<Guest>()
    val beats = ArrayDeque<Beat>()
    private var lastGap = HIGH * 0.46f
    private var made = 0
    private var sinceCoffee = 0
    private var sinceGuest = 0
    private var rest = 0f

    /** De 0 a 1, uma volta inteira do dia: manhã, tarde, noite e madrugada. */
    val day: Float get() = (far / (GAP * 44)) % 1f
    val pace: Float get() = 205f + 85f * (min(score, 50) / 50f)

    fun flap() {
        if (phase == Phase.READY) phase = Phase.FLYING
        if (phase != Phase.FLYING) return
        speedY = LIFT; wing = 0f; beats += Beat.FLAP
    }

    /** Anda em passos curtos e iguais, para a trajetória não depender da taxa de quadros. */
    fun step(dt: Float) { rest += min(dt, 0.1f); while (rest >= TICK) { rest -= TICK; tick(TICK) } }

    private fun tick(dt: Float) {
        time += dt; wing += dt
        guests.removeAll { g -> g.age += dt; g.x -= g.own * dt; g.x < -160f }
        treats.removeAll { t -> if (t.taken > 0f) t.taken += dt; t.taken > 0.5f || t.x < -60f }
        for (g in gates) if (g.bend > 0f) g.bend = max(0f, g.bend - dt * 1.1f)
        when (phase) {
            Phase.READY -> { y = HIGH * 0.46f + sin(time * 3.2f) * 9f; if (time % 0.62f < dt) wing = 0f; advance(120f * dt) }
            Phase.DOWN -> Unit
            Phase.FALLING -> { fall(dt); if (y >= FLOOR - BODY * 0.6f) { y = FLOOR - BODY * 0.6f; speedY = 0f; phase = Phase.DOWN; beats += Beat.GROUND } }
            Phase.FLYING -> {
                fall(dt)
                if (y < BODY) { y = BODY; speedY = max(speedY, 0f) }
                if (turbo > 0f) { turbo -= dt; if (turbo <= 0f) { turbo = 0f; ghost = 1.1f; beats += Beat.CALM } } else if (ghost > 0f) ghost -= dt
                advance(pace * (if (turbo > 0f) 1f + 0.95f * min(1f, turbo * 2.5f) else 1f) * dt)
                build(); touch()
                if (phase == Phase.FLYING && y > FLOOR - BODY * 0.7f) { if (turbo > 0f || ghost > 0f) { y = FLOOR - BODY * 0.7f; speedY = LIFT * 0.8f } else crash() }
            }
        }
        val want = when { phase == Phase.DOWN -> 78f; phase == Phase.FALLING -> min(82f, tilt + 420f * dt); turbo > 0f -> (speedY / 26f).coerceIn(-14f, 14f); else -> (speedY / 9.5f - 6f).coerceIn(-26f, 62f) }
        tilt += (want - tilt) * min(1f, dt * (if (want < tilt) 16f else 7f))
    }

    private fun fall(dt: Float) { speedY = min(speedY + FALL * (if (turbo > 0f) 0.72f else 1f) * dt, 620f); y += speedY * dt }

    private fun advance(by: Float) { far += by; guests.forEach { it.x -= by * it.follow }; gates.forEach { it.x -= by }; treats.forEach { it.x -= by }; gates.removeAll { it.x < -120f } }

    private fun build() {
        while (gates.isEmpty() || gates.last().x < WIDE + 160f) {
            val x = gates.lastOrNull()?.let { it.x + GAP + luck.nextFloat() * 46f } ?: (WIDE + 60f)
            val open = 214f - 52f * (min(made, 45) / 45f)
            // O vão seguinte fica ao alcance do anterior: difícil, mas nunca impossível.
            val low = 58f + open / 2; val high = FLOOR - 62f - open / 2
            val mid = (lastGap + (luck.nextFloat() * 2 - 1) * 150f).coerceIn(low, high)
            gates += Gate(x, mid - open / 2, mid + open / 2, luck.nextInt(1_000))
            made++; sinceCoffee++; sinceGuest++
            val between = x - GAP / 2; val way = (lastGap + mid) / 2
            when {
                sinceCoffee >= 8 && luck.nextInt(3) == 0 -> { sinceCoffee = 0; treats += Treat(between, way, Prize.COFFEE) }
                luck.nextInt(10) < 6 -> { val n = if (luck.nextInt(4) == 0) 3 else 1; for (i in 0 until n) treats += Treat(between + (i - (n - 1) / 2f) * 40f, way - (if (n == 3 && i == 1) 20f else 0f), Prize.PEQUI) }
            }
            if (sinceGuest >= 6 && luck.nextInt(3) == 0) { sinceGuest = 0; val k = luck.nextInt(GUESTS); guests += Guest(k, WIDE + 140f) }
            lastGap = mid
        }
    }

    private fun touch() {
        for (t in treats) if (t.taken == 0f && hypot(t.x - AT, t.y - y) < BODY + 21f) {
            t.taken = 0.001f
            if (t.kind == Prize.PEQUI) { pequis++; beats += Beat.PEQUI } else { turbo = 3.4f; ghost = 0f; beats += Beat.COFFEE }
        }
        for (g in gates) {
            if (!g.passed && g.x < AT - 8f) { g.passed = true; score++; beats += Beat.GATE }
            if (abs(g.x - AT) > POST + BODY) continue
            val near = max(0f, abs(g.x - AT) - POST)
            fun hits(edge: Float) = near * near + edge * edge < REACH * REACH
            if (hits(max(0f, y - g.top)) || hits(max(0f, g.foot - y))) { if (turbo > 0f || ghost > 0f) g.bend = 1f else crash() }
        }
    }

    private fun crash() { if (phase != Phase.FLYING) return; phase = Phase.FALLING; speedY = -210f; beats += Beat.HIT }

    companion object {
        const val WIDE = 960f
        const val HIGH = 540f
        const val FLOOR = 486f
        /** Onde o tucano fica na tela, e o tamanho dele. */
        const val AT = 270f
        const val BODY = 19f
        private const val REACH = 14f
        /** Meia largura de um tronco. */
        const val POST = 19f
        const val GAP = 318f
        const val GUESTS = 4
        private const val FALL = 1_270f
        private const val LIFT = -392f
        private const val TICK = 1 / 120f

        /** Os chapéus e quantos pequis cada um pede ao todo. Nada é gasto: o que se junta fica. */
        val HATS = listOf(0, 10, 30, 60, 100, 160, 240)
        fun hats(pequis: Int) = HATS.count { it <= pequis }
    }
}
