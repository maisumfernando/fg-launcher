package com.fglauncher.app.games

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/**
 * O bolo nas alturas. O beija-flor traz uma camada de cada vez, de um lado para o outro, e o OK a solta. O que fica para fora é
 * cortado e cai; quem acerta em cheio não perde nada e, acertando em seguida, ganha um pedaço de volta. As medidas são as de uma
 * tela de 960 por 540, com a altura contada da mesa para cima, e tudo anda por tempo.
 */
class Cake(private val luck: Random = Random.Default) {
    enum class Phase { READY, STACKING, OVER }
    enum class Kind { DROP, CUT, PERFECT, GROW, MISS, STAGE }
    class Beat(val kind: Kind, val x: Float = 0f, val y: Float = 0f, val w: Float = 0f, val combo: Int = 0)

    /** Uma camada: o meio dela, a largura, o sabor e de que ponto da camada inteira ela foi cortada. */
    class Layer(val x: Float, val w: Float, val taste: Int, val from: Float)
    /** Um pedaço que caiu fora. */
    class Slice(var x: Float, var y: Float, val w: Float, val taste: Int, val from: Float, var speedX: Float, var speedY: Float, val spin: Float) { var turn = 0f }

    var phase = Phase.READY; private set
    val layers = ArrayList<Layer>()
    val slices = ArrayList<Slice>()
    val beats = ArrayDeque<Beat>()
    /** A camada no ar: o meio, a largura, o sabor. [drop] vai de 0 a 1 enquanto ela cai. */
    var x = 0f; private set
    var w = FULL; private set
    var taste = 1; private set
    var from = 0f; private set
    var way = 1; private set
    var drop = 0f; private set
    val falling: Boolean get() = drop > 0f
    /** Acertos em cheio seguidos. */
    var combo = 0; private set
    var time = 0f; private set
    var gone = 0f; private set
    /** Até onde a câmera subiu, em medidas do jogo. */
    var rise = 0f; private set
    /** O quanto o bolo ainda balança depois de um corte. */
    var sway = 0f; private set
    private var rest = 0f

    val score: Int get() = layers.size - 1
    val pace: Float get() = min(620f, 250f + 8.5f * score)

    init { layers += Layer(MID, FULL, 0, 0f); bring() }

    private fun bring() {
        val top = layers.last(); way = if (layers.size % 2 == 0) -1 else 1
        w = top.w; from = top.from; taste = (top.taste + 1 + luck.nextInt(TASTES - 1)) % TASTES; drop = 0f
        x = if (way > 0) MID - REACH else MID + REACH
    }

    /** O primeiro OK só começa: o cartão do começo cobre metade do caminho, e soltar ali seria no escuro. */
    fun release() {
        if (phase == Phase.OVER || falling) return
        if (phase == Phase.READY) { phase = Phase.STACKING; bring(); return }
        drop = 0.001f; beats += Beat(Kind.DROP, x, height)
    }

    /** A altura da parte de baixo da camada que está no ar. */
    val height: Float get() = layers.size * HIGH

    fun step(dt: Float) { rest += min(dt, 0.1f); while (rest >= TICK) { rest -= TICK; tick(TICK) } }

    private fun tick(h: Float) {
        time += h; sway *= 0.985f
        val want = max(0f, (layers.size - 5) * HIGH); rise += (want - rise) * min(1f, h * 5f)
        for (s in slices) { s.speedY -= 1_500f * h; s.x += s.speedX * h; s.y += s.speedY * h; s.turn += s.spin * h }
        slices.removeAll { it.y < rise - 260f }
        if (phase == Phase.OVER) { gone += h; return }
        if (falling) { drop += h / FALL; if (drop >= 1f) settle(); return }
        x += way * pace * h
        if (x > MID + REACH) { x = MID + REACH; way = -1 } else if (x < MID - REACH) { x = MID - REACH; way = 1 }
    }

    private fun settle() {
        val top = layers.last(); val off = x - top.x; val y = height
        if (abs(off) >= top.w) { slices += Slice(x, y, w, taste, from, way * 60f, -40f, way * 90f); phase = Phase.OVER; gone = 0f; beats += Beat(Kind.MISS, x, y, w); return }
        if (abs(off) <= NEAR) {
            combo++
            // A partir do terceiro acerto seguido, o bolo volta a crescer um pouco.
            val more = if (combo >= 3) min(FULL - top.w, 14f) else 0f; val big = top.w + more; val at = (top.from - more / 2).coerceIn(0f, FULL - big)
            layers += Layer(top.x.coerceIn(MID - 190f, MID + 190f), big, taste, at)
            beats += Beat(Kind.PERFECT, top.x, y, big, combo); if (more > 0f) beats += Beat(Kind.GROW, top.x, y, big, combo)
        } else {
            combo = 0; val left = top.w - abs(off); val cut = abs(off)
            val center = top.x + off / 2
            // Passou para a direita: sobra a parte da esquerda da camada nova, e a direita dela cai.
            layers += Layer(center, left, taste, if (off > 0) from else from + cut)
            val edge = if (off > 0) center + left / 2 + cut / 2 else center - left / 2 - cut / 2
            slices += Slice(edge, y, cut, taste, if (off > 0) from + left else from, (if (off > 0) 1 else -1) * (70f + luck.nextFloat() * 50f), 60f, (if (off > 0) 1 else -1) * (120f + luck.nextFloat() * 160f))
            sway = (if (off > 0) 1 else -1) * min(1f, cut / 60f)
            beats += Beat(Kind.CUT, edge, y, cut)
        }
        if (score in STAGES) beats += Beat(Kind.STAGE, combo = STAGES.indexOf(score) + 1)
        bring()
    }

    companion object {
        const val FULL = 236f
        const val HIGH = 32f
        const val MID = 400f
        const val TASTES = 8
        /** De quanto em quanto o beija-flor vai para cada lado. */
        const val REACH = 330f
        /** De que altura a camada é solta, e quanto demora a cair. */
        const val DROP = 40f
        private const val FALL = 0.13f
        /** Até onde ainda é um acerto em cheio. */
        private const val NEAR = 5.5f
        private const val TICK = 1 / 120f
        /** Os andares em que a paisagem muda: telhados, nuvens, aviões, estrelas e a Lua. */
        val STAGES = listOf(12, 26, 46, 72, 100)
    }
}
