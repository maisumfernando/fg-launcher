package com.fglauncher.app.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

/**
 * Uma anotação em disco, feita antes de cada vídeo de fundo abrir e apagada quando ele está tocando bem. Se a TV travar no meio
 * e for desligada na tomada, a anotação continua lá: o launcher volta com uma imagem parada, em vez de repetir o travamento
 * cada vez que a proteção de tela entrar.
 */
class VideoGuard(app: Context) {
    private val notes = app.getSharedPreferences("videos", Context.MODE_PRIVATE)
    private val stop = MutableStateFlow(notes.contains(OPENING))
    /** Da última vez, um vídeo abria quando tudo parou. */
    val halted: StateFlow<Boolean> get() = stop
    /** O cuidado ao escolher o arquivo: 0, o que a pessoa pediu; 1, nada de 4K; 2, só o formato que toda TV conhece. */
    @Volatile var care = notes.getInt(CARE, 0); private set

    init { if (stop.value) care = minOf(2, care + 1) }

    /** Grava na hora: se a TV travar um segundo depois, a anotação já está em disco. */
    suspend fun opening(url: String) = withContext(Dispatchers.IO) { notes.edit().putString(OPENING, url).commit() }

    fun settled() { if (!stop.value && notes.contains(OPENING)) notes.edit().remove(OPENING).apply() }

    /** A pessoa pediu para ver de novo: tenta, com o arquivo mais leve. */
    fun retry() { if (stop.value) { notes.edit().remove(OPENING).putInt(CARE, care).apply(); stop.value = false } }

    /** A pessoa escolheu a qualidade: vale a escolha dela, desde o começo. */
    fun trust() { care = 0; notes.edit().remove(CARE).remove(OPENING).apply(); stop.value = false }

    /** Só nos testes: relê o disco, como faz um launcher que acabou de abrir. */
    internal fun reopen() { stop.value = notes.contains(OPENING); care = minOf(2, notes.getInt(CARE, 0) + if (stop.value) 1 else 0) }

    private companion object { const val OPENING = "abrindo"; const val CARE = "cuidado" }
}
