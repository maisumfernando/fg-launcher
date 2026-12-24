package com.fglauncher.app.core

import kotlinx.serialization.Serializable

/**
 * Um botão do controle que a pessoa personalizou. Os botões de aplicativo costumam chegar com um número do fabricante, ou
 * com número nenhum: aí quem diz qual é o botão é o sinal dele, [scan], que é diferente em cada um.
 * @param opens o aplicativo que a TV abre com este botão, mesmo com o launcher ouvindo.
 */
@Serializable
data class RemoteButton(val key: Int, val scan: Int = 0, val name: String = "", val opens: String = "", val paused: Boolean = false) {
    fun same(o: RemoteButton) = key == o.key && scan == o.scan
}

/** Um painel de cinco funções: uma em cada seta do controle e uma no OK. */
@Serializable
data class Five(
    val id: String,
    val name: String = "",
    val up: String = "",
    val right: String = "",
    val down: String = "",
    val left: String = "",
    val center: String = "",
    val side: Side = Side.CENTER,
    /** Continua na tela depois de usar: para volume, avançar e outras coisas que se aperta várias vezes. */
    val stay: Boolean = false,
) {
    fun at(a: Arm): String = when (a) { Arm.UP -> up; Arm.RIGHT -> right; Arm.DOWN -> down; Arm.LEFT -> left; Arm.CENTER -> center }
    fun with(a: Arm, id: String): Five = when (a) { Arm.UP -> copy(up = id); Arm.RIGHT -> copy(right = id); Arm.DOWN -> copy(down = id); Arm.LEFT -> copy(left = id); Arm.CENTER -> copy(center = id) }
}

enum class Arm { UP, RIGHT, DOWN, LEFT, CENTER }

@Serializable
enum class Side(val label: String) { LEFT(k("Esquerda")), CENTER(k("Centro")), RIGHT(k("Direita")) }

/**
 * Um botão que a TV não entrega a ninguém: ela abre o aplicativo da marca direto. Quando [app] aparece por causa dele, o
 * launcher faz [action] no lugar.
 */
@Serializable
data class Swap(val app: String, val action: String)

/** Que botão é este e o que ele faz. Só contas, sem Android, para poder ser conferido sem uma TV. */
object Keymap {
    /** Devolve ao botão o que ele fazia de fábrica. */
    const val FACTORY = "factory"

    /** Todos os botões com alguma função, com nome ou não. Quem vem de uma versão anterior só tem as funções. */
    fun all(c: Config): List<RemoteButton> = (c.remotes + c.buttons.map { RemoteButton(it.key, it.scan) }).distinctBy { it.key to it.scan }

    /**
     * O botão apertado. Primeiro o que tem o mesmo código e o mesmo sinal. Senão, o único que tem o mesmo código: é o mesmo
     * botão em outro controle, ou no celular. Com dois botões de código igual, só o sinal decide.
     */
    fun find(all: List<RemoteButton>, key: Int, scan: Int): RemoteButton? {
        if (scan != 0) all.firstOrNull { it.key == key && it.scan == scan }?.let { return it }
        val same = all.filter { it.key == key }
        same.firstOrNull { it.scan == 0 }?.let { return it }
        return if (key == 0) null else same.singleOrNull()
    }

    /** O que vale agora, com [app] na frente. O que foi escolhido para um aplicativo ganha do que vale em qualquer lugar. */
    fun rules(c: Config, b: RemoteButton, app: String): Map<Press, String> {
        val out = HashMap<Press, String>()
        for (r in c.buttons) if (r.key == b.key && r.scan == b.scan && r.app.isEmpty()) out[r.press] = r.action
        if (app.isNotEmpty()) for (r in c.buttons) if (r.key == b.key && r.scan == b.scan && r.app == app) out[r.press] = r.action
        // De fábrica em tudo é o mesmo que não ter função: a tecla nem precisa ser segurada pelo launcher.
        return if (out.values.all { it == FACTORY }) emptyMap() else out
    }

    fun rule(c: Config, b: RemoteButton, press: Press, app: String = ""): String? = c.buttons.firstOrNull { it.key == b.key && it.scan == b.scan && it.press == press && it.app == app }?.action

    /** Muda, põe ou tira ([action] nulo) uma função. O botão fica na lista mesmo sem nenhuma. */
    fun put(c: Config, b: RemoteButton, press: Press, app: String, action: String?): Config {
        val rest = c.buttons.filterNot { it.key == b.key && it.scan == b.scan && it.press == press && it.app == app }
        return keep(c.copy(buttons = if (action == null) rest else rest + ButtonRule(b.key, press, action, app, scan = b.scan)), b)
    }

    /** Guarda o nome e o resto que se sabe do botão. */
    fun keep(c: Config, b: RemoteButton): Config = c.copy(remotes = if (c.remotes.any { it.same(b) }) c.remotes.map { if (it.same(b)) b else it } else c.remotes + b)

    fun drop(c: Config, b: RemoteButton): Config = c.copy(remotes = c.remotes.filterNot { it.same(b) }, buttons = c.buttons.filterNot { it.key == b.key && it.scan == b.scan })

    /** Os aplicativos em que este botão faz algo diferente. */
    fun places(c: Config, b: RemoteButton): List<String> = c.buttons.filter { it.key == b.key && it.scan == b.scan && it.app.isNotEmpty() }.map { it.app }.distinct()

    fun dropFive(c: Config, id: String): Config {
        val gone = "five:$id"
        return c.copy(fives = c.fives.filterNot { it.id == id }, buttons = c.buttons.filterNot { it.action == gone }, swaps = c.swaps.filterNot { it.action == gone }, panel = c.panel - gone, shortcuts = c.shortcuts - gone, shortcutsBelow = c.shortcutsBelow - gone)
    }
}

/**
 * Conta os toques de um botão e decide a hora de responder. Quem só tem um toque responde assim que se solta o botão; quem
 * tem dois ou três espera o tempo do toque seguinte. O relógio vem de fora: [later] agenda e devolve como cancelar.
 */
class Taps(private val later: (Long, () -> Unit) -> (() -> Unit)) {
    /** @param most até quantos toques têm função. @param long segurar tem função. */
    class Plan(val most: Int, val long: Boolean, val doubleMs: Long, val longMs: Long)

    private var count = 0
    private var down = false
    private var held = false
    private var stopLong: (() -> Unit)? = null
    private var stopWait: (() -> Unit)? = null

    fun down(plan: Plan, fire: (Press) -> Unit) {
        stopWait?.invoke(); stopWait = null
        stopLong?.invoke(); stopLong = null
        down = true; held = false
        if (plan.long) stopLong = later(plan.longMs) { if (down) { held = true; count = 0; fire(Press.LONG) } }
    }

    fun up(plan: Plan, fire: (Press) -> Unit) {
        stopLong?.invoke(); stopLong = null
        // Soltar sem ter apertado: o botão mudou de função com o dedo nele.
        if (!down) return
        down = false
        if (held) { held = false; return }
        count++
        fun answer() { val n = count; count = 0; stopWait = null; fire(when (n) { 1 -> Press.SHORT; 2 -> Press.DOUBLE; else -> Press.TRIPLE }) }
        if (count >= plan.most) answer() else stopWait = later(plan.doubleMs) { answer() }
    }

    fun drop() { stopLong?.invoke(); stopWait?.invoke(); stopLong = null; stopWait = null; count = 0; down = false; held = false }

    companion object {
        fun plan(rules: Set<Press>, doubleMs: Int, longMs: Int) = Plan(if (Press.TRIPLE in rules) 3 else if (Press.DOUBLE in rules) 2 else 1, Press.LONG in rules, doubleMs.toLong(), longMs.toLong())
    }
}
