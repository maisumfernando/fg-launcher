package com.fglauncher.app.data

import com.fglauncher.app.core.Http
import com.fglauncher.app.core.I18n
import com.fglauncher.app.core.Patience
import com.fglauncher.app.core.Store
import com.fglauncher.app.core.get
import com.fglauncher.app.core.k
import com.fglauncher.app.core.list
import com.fglauncher.app.core.num
import com.fglauncher.app.core.str
import com.fglauncher.app.ui.kit.Glyph
import com.fglauncher.app.ui.kit.Ic
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

data class Hour(val hour: Int, val temp: Int, val code: Int, val rain: Int)
/** Um dia da semana que vem. [date] é ano-mês-dia. */
data class Day(val date: String, val code: Int, val max: Int, val min: Int, val rain: Int)
data class Weather(val temp: Int, val feels: Int, val code: Int, val day: Boolean, val max: Int, val min: Int, val rain: Int, val humidity: Int, val hours: List<Hour>, val sunrise: String, val sunset: String, val wind: Int = 0, val days: List<Day> = emptyList(), /** Quando chegou, no relógio que não para com a TV em descanso. */ val at: Long = 0)
data class Place(val name: String, val region: String, val lat: Double, val lon: Double)

/** Previsão do Open-Meteo: gratuita, sem cadastro e sem chave. Só a coordenada da cidade escolhida é enviada. */
class WeatherRepo(private val store: Store, scope: CoroutineScope) {
    private val patience = Patience(android.os.SystemClock::elapsedRealtime)
    private val state = MutableStateFlow<Weather?>(null)
    val now: StateFlow<Weather?> = state

    init {
        scope.launch {
            combine(store.config.map { it.lat to it.lon }.distinctUntilChanged(), I18n.now.map { fahrenheit(it) }.distinctUntilChanged()) { at, _ -> at }.collectLatest { (lat, lon) ->
                state.value = null
                if (lat == 0.0 && lon == 0.0) return@collectLatest
                var fails = 0
                while (true) {
                    fails = if (runCatching { state.value = fetch(lat, lon) }.isSuccess) 0 else fails + 1
                    if (patience.rest(Patience.wait(fails, 20 * 60_000L), eager = fails > 0)) fails = 0
                }
            }
        }
    }

    /** O céu de agora, para o papel de parede do tempo. [minute] é a hora do relógio da TV, em minutos. */
    fun sky(w: Weather?, minute: Int): com.fglauncher.app.core.Sky = com.fglauncher.app.core.Sky.of(w?.code, w?.day, w?.sunrise.orEmpty(), w?.sunset.orEmpty(), minute, if (w == null) 0 else (android.os.SystemClock.elapsedRealtime() - w.at) / 60_000, w?.hours.orEmpty().associate { it.hour to it.code })

    /** A TV acendeu, ou o launcher voltou à frente: se a previsão já passou da hora, ela é pedida agora. */
    fun look() = patience.nudge()

    private fun fahrenheit(language: String = I18n.now.value) = language == "en-US"

    private suspend fun fetch(lat: Double, lon: Double): Weather {
        val unit = if (fahrenheit()) "&temperature_unit=fahrenheit" else ""
        val j = Http.json("https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=temperature_2m,apparent_temperature,weather_code,is_day,relative_humidity_2m,wind_speed_10m&hourly=temperature_2m,weather_code,precipitation_probability&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,sunrise,sunset&timezone=auto&forecast_days=7$unit")
        val c = j["current"]
        val now = c["time"].str?.take(13).orEmpty()
        val times = j["hourly"]["time"].list.map { it.str.orEmpty() }
        val start = times.indexOfFirst { it.startsWith(now) }.coerceAtLeast(0)
        fun h(name: String, i: Int) = j["hourly"][name][i].num?.toInt() ?: 0
        return Weather(
            at = android.os.SystemClock.elapsedRealtime(),
            temp = c["temperature_2m"].num!!.let(Math::round).toInt(), feels = c["apparent_temperature"].num?.let(Math::round)?.toInt() ?: 0, code = c["weather_code"].num?.toInt() ?: 0, day = c["is_day"].num != 0.0,
            max = j["daily"]["temperature_2m_max"][0].num?.let(Math::round)?.toInt() ?: 0, min = j["daily"]["temperature_2m_min"][0].num?.let(Math::round)?.toInt() ?: 0,
            rain = j["daily"]["precipitation_probability_max"][0].num?.toInt() ?: 0, humidity = c["relative_humidity_2m"].num?.toInt() ?: 0,
            hours = (1..8).filter { start + it < times.size }.map { Hour(times[start + it].substring(11, 13).toInt(), h("temperature_2m", start + it), h("weather_code", start + it), h("precipitation_probability", start + it)) },
            sunrise = j["daily"]["sunrise"][0].str?.takeLast(5).orEmpty(), sunset = j["daily"]["sunset"][0].str?.takeLast(5).orEmpty(), wind = c["wind_speed_10m"].num?.let(Math::round)?.toInt() ?: 0,
            days = j["daily"]["time"].list.mapIndexedNotNull { i, d ->
                val daily = j["daily"]; fun whole(name: String) = daily[name][i].num?.let(Math::round)?.toInt()
                Day(d.str ?: return@mapIndexedNotNull null, whole("weather_code") ?: 0, whole("temperature_2m_max") ?: return@mapIndexedNotNull null, whole("temperature_2m_min") ?: return@mapIndexedNotNull null, whole("precipitation_probability_max") ?: 0)
            },
        )
    }

    suspend fun search(name: String): List<Place> = Http.json("https://geocoding-api.open-meteo.com/v1/search?name=${Http.enc(name)}&count=8&language=${I18n.locale.language}")["results"].list.mapNotNull { r ->
        Place(r["name"].str ?: return@mapNotNull null, listOfNotNull(r["admin1"].str, r["country"].str).joinToString(", "), r["latitude"].num ?: return@mapNotNull null, r["longitude"].num ?: return@mapNotNull null)
    }

    companion object {
        fun glyph(code: Int, day: Boolean): Glyph = when (code) {
            0, 1 -> if (day) Ic.sun else Ic.moonStars
            2 -> if (day) Ic.cloudSun else Ic.cloudMoon
            3 -> Ic.cloud
            45, 48 -> Ic.fog
            in 71..77, 85, 86 -> Ic.snow
            95, 96, 99 -> Ic.storm
            in 51..67, in 80..82 -> Ic.rain
            else -> Ic.cloud
        }

        fun words(code: Int): String = when (code) {
            0 -> k("Céu limpo"); 1 -> k("Quase limpo"); 2 -> k("Parcialmente nublado"); 3 -> k("Nublado"); 45, 48 -> k("Neblina")
            in 51..57 -> k("Garoa"); in 61..67 -> k("Chuva"); in 71..77, 85, 86 -> k("Neve"); in 80..82 -> k("Pancadas de chuva"); 95, 96, 99 -> k("Tempestade"); else -> k("Tempo instável")
        }
    }
}
