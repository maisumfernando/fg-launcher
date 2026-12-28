package com.fglauncher.app.core

/**
 * O botão de voz. No Google TV, parte das respostas do assistente aparece em telas do mesmo aplicativo da tela inicial de fábrica, e o launcher passa à frente
 * dela. Estas são da pessoa, que acabou de falar com a TV: ficam onde estão até ela apertar Voltar ou Início. Nada do Android aqui, para se poder testar.
 */
object Speech {
    /** Quanto tempo entre o botão, ou a última janela do assistente, e a resposta: quem fala devagar e uma internet lenta cabem aqui. */
    const val REPLY = 25_000L
    private val NAMES = Regex("gemini|assistant|voice|speech", RegexOption.IGNORE_CASE)

    /**
     * Esta tela do aplicativo de fábrica é uma resposta do assistente?
     * @param window o nome da tela, e [pkg] o do aplicativo, que não conta: há fabricantes com "voice" nele.
     * @param home é a tela inicial dele. Essa nunca conta: é o que aparece quando a TV não entrega o botão Início.
     * @param heardAgo há quanto tempo o botão de voz foi apertado ou o assistente se mostrou.
     */
    fun answers(window: String?, pkg: String, home: Boolean, heardAgo: Long): Boolean =
        window != null && !home && '.' in window && !window.startsWith("android.") && (heardAgo in 0..REPLY || NAMES.containsMatchIn(window.removePrefix(pkg)))
}
