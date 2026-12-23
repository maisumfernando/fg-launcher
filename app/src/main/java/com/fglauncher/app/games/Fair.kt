package com.fglauncher.app.games

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * A feira de frutas. A capivara solta uma fruta por vez dentro do caixote; duas iguais que se encostam viram a próxima, maior.
 * O caixote enche até uma linha, e a partida acaba quando uma fruta fica acima dela. As medidas são as de uma tela de 960 por
 * 540, e tudo anda por tempo, em passos iguais: o jogo é o mesmo numa TV rápida ou lenta.
 */
class Fair(private val luck: Random = Random.Default) {
    enum class Phase { READY, PLAYING, OVER }
    enum class Kind { DROP, JOIN, BUMP, FULL, SWAP }
    /** O que acabou de acontecer, para o som e as faíscas. */
    class Beat(val kind: Kind, val x: Float = 0f, val y: Float = 0f, val size: Int = 0, val chain: Int = 0)

    class Fruit(val id: Int, val kind: Int, var x: Float, var y: Float) {
        var speedX = 0f; var speedY = 0f
        var turn = 0f; var spin = 0f
        /** Há quanto tempo existe, e há quanto tempo está acima da linha. */
        var age = 0f; var over = 0f
        /** Só conta para a linha depois de encostar em algo. */
        var landed = false
        /** Quanto está amassada agora, só para o desenho. */
        var squash = 0f
        internal var lastX = x; internal var lastY = y
        /** A fruta que nasce de uma junção cresce até o tamanho dela, para não empurrar as outras de uma vez. */
        val radius: Float get() = SIZES[kind] * (if (born) 0.72f + 0.28f * min(1f, age / 0.16f) else 1f)
        var born = false
    }

    var phase = Phase.READY; private set
    var score = 0; private set
    val fruits = ArrayList<Fruit>()
    val beats = ArrayDeque<Beat>()
    /** A fruta na mão e a seguinte. */
    var now = pick(); private set
    var next = pick(); private set
    /** Onde a mão está. */
    var hand = (LEFT + RIGHT) / 2; private set
    /** Para onde a seta segurada leva: -1, 0 ou 1. */
    var push = 0
    var time = 0f; private set
    /** Quanto falta para a mão ter outra fruta. */
    var wait = 0f; private set
    /** A maior fruta que já apareceu nesta partida. */
    var top = 0; private set
    /** O perigo, de 0 a 1: o quanto a fruta mais alta passou do tempo acima da linha. */
    var danger = 0f; private set
    /** Junções em seguida, enquanto a mesma fruta ainda rende. */
    var chain = 0; private set
    private var calm = 0f
    private var made = 0
    private var held = 0f
    private var swapped = false
    private var rest = 0f

    private fun pick() = PICKS[luck.nextInt(PICKS.size)]
    private fun clampHand() { val r = SIZES[now]; hand = hand.coerceIn(LEFT + r + 1, RIGHT - r - 1) }

    /** Um toque na seta: um passo curto. Segurando, [push] leva a mão. */
    fun nudge(way: Int) { if (phase == Phase.OVER) return; hand += way * 13f; clampHand(); held = 0f }

    fun drop() {
        if (phase == Phase.OVER || wait > 0f) return
        phase = Phase.PLAYING; clampHand()
        fruits += Fruit(made++, now, hand + (luck.nextFloat() - 0.5f) * 0.6f, HANG).also { it.speedY = 60f }
        beats += Beat(Kind.DROP, hand, HANG, now)
        now = next; next = pick(); wait = 0.46f; swapped = false; chain = 0
    }

    /** Troca a fruta da mão pela seguinte, uma vez por fruta. */
    fun swap() { if (phase == Phase.OVER || swapped || wait > 0f || now == next) return; val a = now; now = next; next = a; swapped = true; clampHand(); beats += Beat(Kind.SWAP) }

    fun step(dt: Float) { rest += min(dt, 0.1f); while (rest >= TICK) { rest -= TICK; tick(TICK) } }

    private fun tick(h: Float) {
        time += h; if (wait > 0f) wait = max(0f, wait - h)
        if (push != 0 && phase != Phase.OVER) { held += h; hand += push * h * min(430f, 170f + held * 620f); clampHand() } else held = 0f
        for (f in fruits) {
            f.age += h; f.squash = max(0f, f.squash - h * 5f)
            f.speedY = min(f.speedY + PULL * h, 1_100f)
            f.lastX = f.x; f.lastY = f.y
            f.x += f.speedX * h; f.y += f.speedY * h
        }
        repeat(PASSES) { walls(); pairs() }
        walls()
        for (f in fruits) {
            var vx = (f.x - f.lastX) / h; var vy = (f.y - f.lastY) / h
            // O que o corpo empurra para fora nunca vira um salto.
            val hit = f.speedY - vy; if (hit > 260f && f.squash < 0.2f) { f.squash = min(1f, hit / 900f); if (hit > 420f) beats += Beat(Kind.BUMP, f.x, f.y, f.kind) }
            val v = hypot(vx, vy); val most = 1_100f; if (v > most) { vx *= most / v; vy *= most / v }
            if (vy < -160f) vy = -160f
            f.speedX = vx * CALM; f.speedY = vy * CALM
            f.turn += f.spin * h; f.spin *= 0.992f
        }
        rub(); merge()
        calm += h; if (calm > 0.9f) chain = 0
        watch(h)
    }

    private fun walls() {
        for (f in fruits) {
            val r = f.radius
            if (f.x < LEFT + r) f.x = LEFT + r else if (f.x > RIGHT - r) f.x = RIGHT - r
            if (f.y > FLOOR - r) { f.y = FLOOR - r; f.landed = true }
        }
    }

    private fun pairs() {
        for (i in fruits.indices) { val a = fruits[i]; val ra = a.radius
            for (j in i + 1 until fruits.size) { val b = fruits[j]; val reach = ra + b.radius
                val dx = b.x - a.x; if (abs(dx) >= reach) continue; val dy = b.y - a.y; if (abs(dy) >= reach) continue
                val d2 = dx * dx + dy * dy; if (d2 >= reach * reach) continue
                val d = sqrt(d2).coerceAtLeast(0.01f); val nx = dx / d; val ny = dy / d
                // Uma folga mínima deixa a pilha quieta; a mais leve é a que mais se afasta.
                val deep = (reach - d - 0.05f).coerceAtLeast(0f) * 0.62f
                val ma = ra * ra; val mb = b.radius * b.radius; val share = mb / (ma + mb)
                a.x -= nx * deep * share; a.y -= ny * deep * share; b.x += nx * deep * (1 - share); b.y += ny * deep * (1 - share)
                if (a.landed || b.landed) { a.landed = true; b.landed = true }
            }
        }
    }

    /** O atrito: quem encosta rola, e aos poucos para. */
    private fun rub() {
        fun roll(f: Fruit, dx: Float, dy: Float, vx: Float, vy: Float) { val want = -(vx * -dy + vy * dx) / f.radius; f.spin += (want - f.spin) * 0.22f; f.speedX *= 0.9975f }
        for (i in fruits.indices) { val a = fruits[i]
            if (a.y > FLOOR - a.radius - 0.6f) { roll(a, 0f, 1f, a.speedX, a.speedY); a.speedX *= 0.994f }
            for (j in i + 1 until fruits.size) { val b = fruits[j]; val dx = b.x - a.x; val dy = b.y - a.y; val reach = a.radius + b.radius + 0.6f
                if (dx * dx + dy * dy >= reach * reach) continue
                val d = hypot(dx, dy).coerceAtLeast(0.01f); val vx = a.speedX - b.speedX; val vy = a.speedY - b.speedY
                roll(a, dx / d, dy / d, vx, vy); roll(b, -dx / d, -dy / d, -vx, -vy)
            }
        }
    }

    private fun merge() {
        var i = 0
        while (i < fruits.size) {
            val a = fruits[i]; var done = false
            if (!a.born || a.age > 0.09f) for (j in i + 1 until fruits.size) {
                val b = fruits[j]; if (b.kind != a.kind || b.born && b.age <= 0.09f) continue
                if (hypot(b.x - a.x, b.y - a.y) > a.radius + b.radius + 0.7f) continue
                val x = (a.x + b.x) / 2; val y = (a.y + b.y) / 2; val k = a.kind + 1
                fruits.removeAt(j); fruits.removeAt(i)
                chain++; calm = 0f
                // Depois de transbordar, o que ainda se junta não conta: o recorde já foi anotado.
                if (phase != Phase.OVER) score += k * (k + 1) / 2 * (if (chain > 2) 2 else 1)
                // Duas das maiores somem de uma vez, e abrem espaço.
                if (k < SIZES.size) { val r = SIZES[k] * 0.72f; fruits += Fruit(made++, k, x.coerceIn(LEFT + r, RIGHT - r), min(y, FLOOR - r)).also { it.born = true; it.landed = true; it.speedX = (a.speedX + b.speedX) / 2; it.speedY = min(0f, (a.speedY + b.speedY) / 2); it.turn = (a.turn + b.turn) / 2 }; if (k > top) top = k } else score += 60
                beats += Beat(Kind.JOIN, x, y, k, chain)
                done = true; break
            }
            if (!done) i++
        }
    }

    private fun watch(h: Float) {
        if (phase != Phase.PLAYING) { if (phase == Phase.READY) danger = 0f; return }
        var worst = 0f
        for (f in fruits) { f.over = if (f.landed && f.y - f.radius < LINE) f.over + h else max(0f, f.over - h * 3); if (f.over > worst) worst = f.over }
        danger = min(1f, worst / LIMIT)
        if (worst >= LIMIT) { phase = Phase.OVER; push = 0; beats += Beat(Kind.FULL) }
    }

    /** A altura da fruta mais alta já pousada, para a capivara se preocupar a tempo. */
    val peak: Float get() = fruits.filter { it.landed }.minOfOrNull { it.y - it.radius } ?: FLOOR

    /** A partida em texto, para continuar outro dia. Vazio quando não há o que guardar. */
    fun save(): String = if (phase != Phase.PLAYING || fruits.isEmpty()) "" else "$score,$top,$now,$next;" + fruits.joinToString(";") { "${it.kind},${it.x.toInt()},${it.y.toInt()},${(it.turn * 100).toInt()}" }

    companion object {
        /** Refaz uma partida guardada. Nulo se o texto não servir. */
        fun load(text: String, luck: Random = Random.Default): Fair? = runCatching {
            val parts = text.split(';'); val (a, b, c, d) = parts[0].split(',').map { it.toInt() }
            Fair(luck).apply {
                score = a; top = b.coerceIn(SIZES.indices); now = c.coerceIn(SIZES.indices); next = d.coerceIn(SIZES.indices); phase = Phase.PLAYING; clampHand()
                for (p in parts.drop(1)) { val (k, x, y, t) = p.split(',').map { it.toInt() }; fruits += Fruit(made++, k.coerceIn(SIZES.indices), x.toFloat().coerceIn(LEFT, RIGHT), y.toFloat().coerceIn(0f, FLOOR)).also { it.turn = t / 100f; it.landed = true } }
            }.takeIf { it.fruits.isNotEmpty() }
        }.getOrNull()

        const val LEFT = 312f
        const val RIGHT = 648f
        const val FLOOR = 506f
        /** Acima desta linha não pode ficar nada. */
        const val LINE = 168f
        /** De onde a fruta cai. */
        const val HANG = 112f
        private const val LIMIT = 1.8f
        private const val PULL = 1_500f
        private const val CALM = 0.9985f
        private const val PASSES = 5
        private const val TICK = 1 / 240f

        /** O raio de cada fruta: jabuticaba, acerola, pitanga, pequi, limão, goiaba, laranja, maracujá, manga, coco e melancia. */
        val SIZES = floatArrayOf(13f, 18f, 24f, 30f, 36f, 44f, 52f, 61f, 71f, 83f, 97f)
        /** Só as menores saem da mão, e as miúdas mais vezes. */
        private val PICKS = intArrayOf(0, 0, 0, 1, 1, 1, 2, 2, 3, 3, 4)
    }
}
