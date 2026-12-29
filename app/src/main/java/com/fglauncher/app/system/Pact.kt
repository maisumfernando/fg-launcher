package com.fglauncher.app.system

import android.content.Context
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.fglauncher.app.BuildConfig
import com.fglauncher.app.core.Terms

/**
 * A resposta da pessoa ao termo de uso. Fica só nesta TV e fora das configurações: quem as copia para outra TV não aceita o termo por quem a usa, e
 * voltar ao padrão de fábrica não pergunta de novo. Nada disso sai daqui.
 */
class Pact(private val app: Context) {
    enum class Answer { NONE, YES, NO }

    private val notes = app.getSharedPreferences("termo", Context.MODE_PRIVATE)
    var answer by mutableStateOf(read())
        private set
    /** Aceito: o launcher é o de sempre. */
    val open: Boolean get() = answer == Answer.YES
    /** Recusado: o launcher sai da frente e não age mais, até a pessoa abri-lo e aceitar. */
    val refused: Boolean get() = answer == Answer.NO
    /** Quando foi aceito; zero, se não foi. */
    val at: Long get() = notes.getLong("quando", 0)

    private fun read(): Answer = runCatching {
        // Na bancada, as provas abrem o launcher centenas de vezes, e só as do termo o pedem. Na versão que vai ao público, isto não existe.
        if (BuildConfig.BANCADA && Settings.Global.getInt(app.contentResolver, "fg_termo", 0) != 1) Answer.YES
        else if (notes.getInt("aceito", 0) >= Terms.EDITION) Answer.YES
        else if (notes.getInt("recusado", 0) >= Terms.EDITION) Answer.NO
        else Answer.NONE
    }.getOrDefault(Answer.NONE)

    fun accept() { notes.edit().putInt("aceito", Terms.EDITION).putLong("quando", System.currentTimeMillis()).remove("recusado").commit(); answer = Answer.YES }
    fun refuse() { notes.edit().putInt("recusado", Terms.EDITION).remove("aceito").remove("quando").commit(); answer = Answer.NO }
}
