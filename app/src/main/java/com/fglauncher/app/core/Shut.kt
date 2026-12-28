package com.fglauncher.app.core

/**
 * A TV que fecha o launcher à força. Algumas marcas trazem uma limpeza de memória que faz isso com o que foi instalado por arquivo, assim que a pessoa
 * abre outro aplicativo. O Android então desliga o assistente do controle, e o botão Início abre a tela original até alguém abrir o launcher de novo:
 * para a pessoa, ele "perde o botão Início". Do 11 em diante, o Android conta por que cada processo terminou, e dá para dizer a ela o que houve.
 */
object Shut {
    /** O fim de um processo do launcher: quando foi, se foi a pedido de alguém, e a explicação do Android. */
    data class End(val at: Long, val asked: Boolean, val why: String)

    const val BACK = 3 * 86_400_000L
    /** Uma vez pode ter sido a própria pessoa, nos ajustes da TV. */
    const val OFTEN = 2
    /** Entre um aviso e outro. */
    const val REST = 7 * 86_400_000L
    const val TELLS = 2

    /** Instalar a versão nova, dar uma licença ou tirar da lista de abertos também encerra, e nada disso é a TV fechando o launcher. */
    fun forced(e: End) = e.asked && "from pid" in e.why

    /** Quantas vezes a TV o fechou desde [since]. As que vêm coladas são uma só. */
    fun times(ends: List<End>, now: Long, since: Long): Int {
        var last = Long.MIN_VALUE / 2; var n = 0
        for (e in ends.filter { forced(it) && it.at > maxOf(since, now - BACK) && it.at <= now }.sortedBy { it.at }) { if (e.at - last >= 60_000) n++; last = e.at }
        return n
    }

    /**
     * A TV desligou o assistente com o launcher de pé. Ele volta em seguida, mas não para sempre: três vezes em dez minutos, e a TV está decidida.
     * Devolve as voltas que contam, já com esta, ou nulo quando é hora de parar.
     */
    fun again(turns: List<Long>, now: Long): List<Long>? = turns.filter { now - it < 600_000 }.let { if (it.size >= 3) null else it + now }
}
