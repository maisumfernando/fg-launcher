package com.fglauncher.app.ui.kit

import android.content.Context
import android.provider.Settings
import com.fglauncher.app.BuildConfig

/** Só na bancada: tira do desenho um pedaço de cada vez, para saber quanto cada um pesa. Nada disto vai para uma versão. */
object Cut {
    @Volatile private var set = emptySet<String>()
    fun read(c: Context) { if (BuildConfig.BANCADA) set = Settings.Global.getString(c.contentResolver, "fg_corte").orEmpty().split(",").filter { it.isNotBlank() }.toSet() }
    fun on(x: String) = BuildConfig.BANCADA && x in set
}
