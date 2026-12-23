package com.fglauncher.app.games

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** O caderno dos jogos: recordes, partidas no meio, pequis juntados e o chapéu escolhido. Fica só nesta TV. */
object GameBook {
    private var notes: SharedPreferences? = null
    /** Muda a cada anotação, para as telas se atualizarem. */
    private var page by mutableStateOf(0)
    private var on by mutableStateOf(true)

    fun open(c: Context) { if (notes == null) { notes = c.applicationContext.getSharedPreferences("jogos", Context.MODE_PRIVATE); on = notes!!.getBoolean("som", true) } }

    fun number(key: String): Int { page; return notes?.getInt(key, 0) ?: 0 }
    fun text(key: String): String { page; return notes?.getString(key, "").orEmpty() }
    fun put(key: String, v: Int) { notes?.edit()?.putInt(key, v)?.apply(); page++ }
    fun put(key: String, v: String) { notes?.edit()?.putString(key, v)?.apply(); page++ }
    /** Guarda se for maior. Devolve verdadeiro quando é mesmo um recorde novo. */
    fun best(key: String, v: Int): Boolean { val old = number(key); if (v <= old) return false; put(key, v); return true }

    /** Os recordes voltam a zero. As partidas no meio e o que se juntou têm outras chaves, e ficam. */
    fun forget(keys: List<String>) { notes?.edit()?.apply { keys.forEach(::remove) }?.apply(); page++ }

    var sound: Boolean
        get() = on
        set(v) { on = v; notes?.edit()?.putBoolean("som", v)?.apply() }

    const val TWENTY = "2048"
    const val FLIGHT = "tucano"
    const val FLOOR = "ladrilhos"
    const val CAKE = "bolo"
    const val CROSS = "tatu"
    const val FAIR = "feira"
    const val TRAIN = "trem"
}
