package com.fglauncher.app.camera

import com.fglauncher.app.core.k

/** O caminho do guia de câmera: uma pergunta ou uma tarefa por tela, só com as que valem para a marca escolhida. */
object Guide {
    /** O aviso que evita meia hora de tentativas: aparece no guia, antes de tudo, e no cadastro pelo celular. */
    val BATTERY = k("Câmeras que funcionam só com bateria ou com chip de celular não mandam imagem para a TV.")

    enum class Stop { LIMIT, APP, WHICH, USER, PASS, CHANNEL, TEST }

    /** Uma tela do guia. [step] é o passo da marca, em [Stop.APP]. */
    data class At(val stop: Stop, val step: Int = -1)

    /** @param picked a câmera já foi escolhida entre as da rede, antes da marca: não se pergunta de novo. */
    fun path(b: Brand, picked: Boolean = false): List<At> = buildList {
        if (b.home) add(At(Stop.LIMIT))
        b.todo.forEach { add(At(Stop.APP, it)) }
        if (!picked) add(At(Stop.WHICH))
        // Quase toda marca usa sempre o mesmo usuário: ele vai preenchido, à vista na tela da senha. Só pergunta quem não tem um de fábrica.
        if (b.user.isBlank()) add(At(Stop.USER))
        add(At(Stop.PASS))
        if (b.channels) add(At(Stop.CHANNEL))
        add(At(Stop.TEST))
    }

    /** Uma câmera achada pela busca nova não apaga as de antes: a que respondeu uma vez continua ao alcance. */
    fun join(old: List<Found>, new: List<Found>): List<Found> = (new + old.filter { o -> new.none { it.host == o.host } }).sortedBy { it.host.substringAfterLast('.').toIntOrNull() ?: 0 }
}
