package com.fglauncher.app.core

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Uma espera pelo relógio de verdade. O das corrotinas para enquanto a TV dorme: até a 1.7, ela acordava com a temperatura da véspera e ainda esperava, já
 * ligada, o resto dos vinte minutos. Nada do Android aqui, para se poder testar.
 * @param clock o tempo que não para com a TV dormindo.
 */
class Patience(private val clock: () -> Long) {
    private val poke = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** Um chamado: a TV acendeu, ou o launcher voltou à frente. */
    fun nudge() { poke.tryEmit(Unit) }

    /** Espera [ms]. Um chamado acaba com a espera se a hora já passou ou se quem espera tem pressa. Diz se foi um chamado que acabou com ela. */
    suspend fun rest(ms: Long, eager: Boolean = false): Boolean {
        val until = clock() + ms
        while (true) {
            val left = until - clock(); if (left <= 0) return false
            if (withTimeoutOrNull(left) { poke.first() } != null && (eager || clock() >= until)) return true
        }
    }

    companion object {
        /** Depois de uma resposta, [calm]. Sem resposta, como na TV que acendeu antes de a rede voltar, tenta logo, e cada vez com mais calma. */
        fun wait(fails: Int, calm: Long): Long = if (fails == 0) calm else listOf(4_000L, 8_000L, 15_000L, 30_000L).getOrElse(fails - 1) { 60_000L }
    }
}
