package com.fglauncher.app.tools

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** A gaveta das ferramentas: recados, datas, cidades e o Wi-Fi das visitas. Fica só nesta TV. */
object Drawer {
    @Serializable data class NoteCard(val id: Long, val text: String, val tone: Int = 0, val done: Boolean = false)
    /** Uma data esperada. [yearly] é aniversário e feriado: passado o dia, conta-se o do ano seguinte. */
    @Serializable data class Date(val id: Long, val name: String, val day: Long, val yearly: Boolean = false) {
        /** Quantos dias faltam. Negativo quando já passou. */
        fun left(today: LocalDate): Long {
            val d = LocalDate.ofEpochDay(day)
            if (!yearly) return ChronoUnit.DAYS.between(today, d)
            // Quem nasceu em 29 de fevereiro comemora no dia 28 nos outros anos.
            val here = on(d, today.year)
            return ChronoUnit.DAYS.between(today, if (here.isBefore(today)) on(d, today.year + 1) else here)
        }
        private fun on(d: LocalDate, year: Int) = d.withDayOfMonth(minOf(d.dayOfMonth, 28)).withYear(year).let { b -> b.withDayOfMonth(minOf(d.dayOfMonth, b.lengthOfMonth())) }
    }

    private var box: SharedPreferences? = null
    /** Muda a cada anotação, para as telas se atualizarem. */
    private var page by mutableIntStateOf(0)
    private val json = Json { ignoreUnknownKeys = true }

    fun open(c: Context) { if (box == null) box = c.applicationContext.getSharedPreferences("ferramentas", Context.MODE_PRIVATE) }

    fun text(key: String): String { page; return box?.getString(key, "").orEmpty() }
    fun put(key: String, v: String) { box?.edit()?.putString(key, v)?.apply(); page++ }
    /** Voltar ao padrão de fábrica apaga também o que se escreveu nas ferramentas. */
    fun clear() { box?.edit()?.clear()?.apply(); page++ }

    var notes: List<NoteCard>
        get() = runCatching { json.decodeFromString(ListSerializer(NoteCard.serializer()), text("recados")) }.getOrDefault(emptyList())
        set(v) = put("recados", json.encodeToString(ListSerializer(NoteCard.serializer()), v))
    var dates: List<Date>
        get() = runCatching { json.decodeFromString(ListSerializer(Date.serializer()), text("datas")) }.getOrDefault(emptyList())
        set(v) = put("datas", json.encodeToString(ListSerializer(Date.serializer()), v))
    var zones: List<String>
        get() = text("cidades").split('|').filter { it.isNotEmpty() }
        set(v) = put("cidades", v.joinToString("|"))

    /** A data mais próxima entre as que ainda não passaram. */
    fun next(today: LocalDate): Date? = dates.filter { it.left(today) >= 0 }.minByOrNull { it.left(today) }

    /** O texto que o celular entende como uma rede Wi-Fi. Estes sinais têm sentido próprio no código e levam uma barra antes. */
    fun wifi(name: String, password: String): String {
        fun safe(s: String) = s.replace(Regex("""([\\;,:"])""")) { "\\" + it.value }
        return if (password.isEmpty()) "WIFI:T:nopass;S:${safe(name)};;" else "WIFI:T:WPA;S:${safe(name)};P:${safe(password)};;"
    }
}

/** Um treino ou um período de foco: [work] segundos de esforço e [rest] de pausa, [rounds] vezes. */
data class Rounds(val work: Int, val rest: Int, val rounds: Int, val lead: Int = 5) {
    enum class Part { LEAD, WORK, REST, OVER }
    class Now(val part: Part, val round: Int, val left: Int, val span: Int)
    /** A última pausa não existe: depois do último esforço, acabou. */
    val total: Int get() = lead + work * rounds + rest * (rounds - 1)
    fun at(second: Int): Now {
        if (second < lead) return Now(Part.LEAD, 1, lead - second, lead)
        val s = second - lead; val turn = work + rest; val n = s / turn; val into = s - n * turn
        return if (second >= total) Now(Part.OVER, rounds, 0, 1) else if (into < work) Now(Part.WORK, n + 1, work - into, work) else Now(Part.REST, n + 1, turn - into, rest)
    }
}
