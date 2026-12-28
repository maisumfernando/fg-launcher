package com.fglauncher.app.core

/** As decisões de quando a TV liga, sem nada do Android: ver [com.fglauncher.app.system.Dawn], que mede os tempos. */
object Morning {
    /** O que fazer com uma janela da TV que parece ser o painel de configurações rápidas dela. */
    enum class Verdict {
        /** A pessoa apertou a engrenagem: sai o painel da TV, entra o do launcher. */
        TRADE,
        /** Ninguém pediu, e o launcher é quem estava à mostra: ele só volta para a frente. */
        HOME,
        /** Ninguém pediu, e há um jogo ou um filme atrás: não se mexe em nada. */
        LEAVE,
    }

    /** Logo depois de a TV acender, as janelas dela ainda estão se arrumando. */
    const val DAWN = 20_000L
    /** O mesmo, para uma janela que a TV chama de painel, numa TV em que o botão da engrenagem nunca passou pelo launcher: ali só resta o tempo para separar uma coisa da outra. */
    const val EARLY = 8_000L
    /** Um botão apertado nos primeiros instantes foi o de ligar a TV, ou um que ela mesma mandou. */
    const val GROGGY = 2_500L
    /** Quanto o painel da TV pode demorar a aparecer depois do botão. */
    const val ANSWER = 4_000L

    /**
     * @param named a janela tem nome de painel; se não, é só uma janela da tela inicial da TV que o launcher não conhece.
     * @param pressedAgo há quanto tempo o botão da engrenagem foi apertado.
     * @param reaches o botão da engrenagem desta TV passa pelo launcher: se tivesse sido apertado, ele saberia.
     * @param litAgo há quanto tempo a tela acendeu; zero, com ela apagada.
     * @param mine o launcher é quem estava à mostra.
     * @param waking é a janela com que a TV escolhe onde vai amanhecer: ver [wakes].
     */
    fun judge(named: Boolean, pressedAgo: Long, reaches: Boolean, litAgo: Long, mine: Boolean, waking: Boolean = false): Verdict {
        val calm = if (mine) Verdict.HOME else Verdict.LEAVE
        return when {
            waking -> calm
            pressedAgo in 0..ANSWER -> Verdict.TRADE
            reaches && !named -> calm
            litAgo < (if (reaches || !named) DAWN else EARLY) -> calm
            else -> Verdict.TRADE
        }
    }

    /**
     * O Google TV, quando a TV é desligada pelo controle, põe na frente uma janela dele que ninguém vê ("bootmode.DispatchActivity"): é ela que, ao
     * ligar, decide entre a tela inicial e a última entrada usada. Até a 1.7, o launcher a tomava pelo painel da TV e abria o dele, com a tela apagada.
     */
    fun wakes(window: String?): Boolean = window != null && "bootmode" in window.lowercase()

    /** O nome de uma tela inicial: "HomeActivity", "VanillaModeHomeActivity", "HomeScreen". */
    fun homely(window: String): Boolean = HOMELY.containsMatchIn(window.substringAfterLast('.'))
    private val HOMELY = Regex("(^|[a-z0-9])Home(Screen|Page)?(Activity)?$")

    /** Uma tela que ficou apagada menos do que isto não é uma TV que foi desligada: alguém se arrependeu, ou foi só um piscar. */
    const val NAP = 4_000L

    /**
     * A TV ligou. O aplicativo escolhido para abrir ao ligar entra agora?
     * @param before quem estava na frente quando ela desligou; nulo quando não se sabe.
     * @param now quem está na frente depois de a TV se arrumar; nulo quando não se sabe.
     * @param home este aplicativo é o launcher ou uma tela inicial da TV.
     */
    fun opens(start: String, slept: Long, before: String?, now: String?, home: (String) -> Boolean): Boolean = when {
        start.isEmpty() || slept < NAP -> false
        now != null && start == "app:$now" -> false
        // Um celular que manda um vídeo, um videogame que liga ou o botão da Netflix também acendem a TV, e já trazem o que a pessoa quer.
        now != null && before != null && now != before && !home(now) -> false
        else -> true
    }
}
