package com.fglauncher.app.core

import kotlin.math.floor

/**
 * As contas da barra do alto. Cada botão em foco se abre e mostra o nome dele, e a barra guarda sempre o lugar do nome mais comprido: com ela
 * cheia, focar qualquer um mostra o nome inteiro, sem passar da beirada nem subir no relógio. Tudo aqui é em dp.
 */
object Bar {
    const val PLAYING = "playing"
    const val NET = "net"
    /** O que o nome aberto ocupa além do texto: o respiro dos dois lados. */
    const val AIR = 14f
    /** Os nomes que vêm de fora, como o da música, o da rede e o de um aplicativo, param aqui. */
    const val NAME = 26

    /** Como a barra se desenha: o lado de cada botão, o vão entre eles e quantos ficam à vista. */
    data class Fit(val side: Float, val gap: Float, val seen: Int)

    /** Do jeito de sempre ao mais apertado. Só se aperta quem já tinha a barra cheia e aumentou a letra ou o relógio, ou trocou de idioma. */
    private val STEPS = listOf(42f to 9f, 38f to 7f, 34f to 5f)

    private fun need(count: Int, side: Float, gap: Float, name: Float) = count * side + (count - 1).coerceAtLeast(0) * gap + name + AIR

    /** Quantos botões a pessoa pode pôr. Os que não cabem à vista ficam a uma seta de distância, e a barra desliza até eles. */
    const val MOST = 20

    /** Cabem [count] botões do tamanho normal em [room], com o nome mais comprido ([name]) aberto? */
    fun fits(count: Int, room: Float, name: Float) = need(count, STEPS[0].first, STEPS[0].second, name) <= room

    fun fit(count: Int, room: Float, name: Float): Fit {
        STEPS.forEach { (side, gap) -> if (need(count, side, gap, name) <= room) return Fit(side, gap, count) }
        val (side, gap) = STEPS.last()
        return Fit(side, gap, floor((room - name - AIR + gap) / (side + gap)).toInt().coerceIn(1, count.coerceAtLeast(1)))
    }

    /** O que sobra para o nome aberto com [count] botões desenhados como em [f]. */
    fun left(count: Int, room: Float, f: Fit) = room - need(count, f.side, f.gap, 0f)

    /** Põe [id] na ponta de fora, para onde a barra cresce. */
    fun plus(bar: List<String>, id: String) = if (id in bar) bar else listOf(id) + bar

    /** Troca [old] por [new] sem mudar o lugar. Se o novo já estava em outro ponto da barra, os dois trocam de lugar. */
    fun swap(bar: List<String>, old: String, new: String) = bar.map { when (it) { old -> new; new -> old; else -> it } }

    /** Para onde vai o foco quando [id] sai: o vizinho de dentro ou, na ponta, o de fora. Nulo quando não sobra nenhum. */
    fun next(bar: List<String>, id: String): String? { val i = bar.indexOf(id); return bar.getOrNull(i + 1) ?: bar.getOrNull(i - 1) }
}
