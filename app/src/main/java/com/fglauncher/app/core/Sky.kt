package com.fglauncher.app.core

import kotlin.math.abs

/**
 * O céu da cidade, para o papel de parede do tempo: que tempo faz e que parte do dia é. Tudo sai da mesma previsão que o relógio já mostra, sem
 * nenhum pedido a mais pela internet. A letra por cima dele é sempre clara: nenhum destes céus é claro o bastante para apagá-la, e o véu de leitura
 * vale aqui como vale nas fotos.
 */
data class Sky(val kind: Kind, val light: Light) {
    enum class Kind { CLEAR, PARTLY, CLOUDY, FOG, DRIZZLE, RAIN, STORM, SNOW }
    enum class Light { DAY, DUSK, NIGHT }

    /** As cores e as medidas de um céu: o alto, o horizonte, a luz e o tom do véu; nuvens, neblina e estrelas; chuva, neve e raio; onde fica o sol ou a lua. */
    class Paint(val top: Int, val low: Int, val glow: Int, val deep: Int, val cloud: Float, val fog: Float, val stars: Float, val rain: Float, val snow: Float, val bolt: Float, val x: Float, val y: Float)

    val paint: Paint get() {
        val night = light == Light.NIGHT; val dusk = light == Light.DUSK
        fun of(day: LongArray, eve: LongArray, dark: LongArray) = if (night) dark else if (dusk) eve else day
        fun p(c: LongArray, cloud: Float, fog: Float = 0f, stars: Float = 0f, rain: Float = 0f, snow: Float = 0f, bolt: Float = 0f) =
            Paint(c[0].toInt(), c[1].toInt(), c[2].toInt(), c[3].toInt(), cloud, fog, if (night) stars else 0f, rain, snow, bolt, if (dusk) 0.74f else if (night) 0.78f else 0.76f, if (dusk && cloud < 0.6f) 0.58f else 0.24f)
        val shut = of(longArrayOf(0x4F5E69, 0x8E9AA4, 0xDCDCD6, 0x10181F), longArrayOf(0x3B3C52, 0x94777A, 0xE2B59A, 0x100E18), longArrayOf(0x0D131B, 0x2B3541, 0x98A6BC, 0x05080C))
        val wet = of(longArrayOf(0x33414F, 0x6B7E90, 0xB9C6D2, 0x0A1118), longArrayOf(0x2A2D40, 0x6E6070, 0xC09C94, 0x0B0B13), longArrayOf(0x090E15, 0x212D3A, 0x6C7E95, 0x04070B))
        return when (kind) {
            Kind.CLEAR -> p(of(longArrayOf(0x1A569F, 0x74A8D2, 0xFFEBB8, 0x071A33), longArrayOf(0x283262, 0xB56C47, 0xEEAE69, 0x150C20), longArrayOf(0x050B1C, 0x1B2E57, 0xE9EEFF, 0x02050D)), if (dusk) 0.22f else if (night) 0.06f else 0.10f, stars = 1f)
            Kind.PARTLY -> p(of(longArrayOf(0x255C9C, 0x6E9CC4, 0xE4DCC4, 0x0A1B30), longArrayOf(0x2B3460, 0xB87556, 0xF0B57E, 0x140E20), longArrayOf(0x070D1D, 0x202F50, 0xDDE5F7, 0x03060E)), 0.50f, stars = 0.8f)
            Kind.CLOUDY -> p(shut, 0.92f)
            Kind.FOG -> p(of(longArrayOf(0x59646D, 0x828C92, 0xC8C6BC, 0x182027), longArrayOf(0x4E4E5E, 0x937C79, 0xD8B498, 0x15141C), longArrayOf(0x141A21, 0x39434D, 0x8E9BAC, 0x070A0E)), 0.45f, fog = 0.9f)
            Kind.DRIZZLE -> p(wet, 0.90f, fog = 0.14f, rain = 0.55f)
            Kind.RAIN -> p(wet, 0.96f, fog = 0.10f, rain = 1f)
            Kind.STORM -> p(of(longArrayOf(0x1D2532, 0x4D586A, 0x8D9BB0, 0x070B12), longArrayOf(0x1D1E30, 0x52465A, 0x9A8088, 0x09080F), longArrayOf(0x05080E, 0x1B2433, 0x66768E, 0x020409)), 1f, fog = 0.06f, rain = 1f, bolt = 1f)
            Kind.SNOW -> p(of(longArrayOf(0x57677A, 0x94A2B0, 0xDDE4EA, 0x131B26), longArrayOf(0x4A4C66, 0xA88F98, 0xF0CDBE, 0x13121C), longArrayOf(0x121927, 0x3B4960, 0xB8C6DC, 0x060A12)), 0.90f, fog = 0.30f, snow = 1f)
        }
    }

    /** O nome da imagem deste céu. [part]: o céu inteiro parado (com os pingos no ar), a mesma imagem sem eles, ou uma das peças do que se move. */
    fun id(part: Part) = "$ID-${kind.ordinal}-${light.ordinal}-${part.ordinal}"
    enum class Part { STILL, BARE, HEAVEN, CLOUDS, DROPS }

    companion object {
        const val ID = "tempo"
        fun read(id: String): Pair<Sky, Part>? = id.split('-').takeIf { it.size == 4 && it[0] == ID }?.let { p -> Sky(Kind.entries.getOrNull(p[1].toInt()) ?: return null, Light.entries.getOrNull(p[2].toInt()) ?: return null) to (Part.entries.getOrNull(p[3].toInt()) ?: return null) }

        /** Os códigos da previsão (WMO) em céus. */
        fun kind(code: Int): Kind = when (code) {
            0, 1 -> Kind.CLEAR; 2 -> Kind.PARTLY; 3 -> Kind.CLOUDY; 45, 48 -> Kind.FOG
            in 51..57 -> Kind.DRIZZLE; in 61..67, in 80..82 -> Kind.RAIN; in 71..77, 85, 86 -> Kind.SNOW; 95, 96, 99 -> Kind.STORM
            else -> Kind.CLOUDY
        }

        private const val EDGE = 35
        private fun minutes(clock: String): Int? = clock.split(':').takeIf { it.size == 2 }?.let { (h, m) -> (h.toIntOrNull() ?: return null) * 60 + (m.toIntOrNull() ?: return null) }
        private fun apart(a: Int, b: Int): Int { val d = abs(a - b) % 1440; return minOf(d, 1440 - d) }

        /** A parte do dia, pelo sol da cidade. Se o relógio da TV não combina com ele (a cidade é de outro fuso), vale o que a previsão disse. */
        fun light(minute: Int, sunrise: String, sunset: String, told: Boolean?): Light {
            val up = minutes(sunrise); val down = minutes(sunset)
            if (up == null || down == null || up >= down) return if (told ?: (minute in 360 until 1080)) Light.DAY else Light.NIGHT
            val day = minute in up until down
            if (told != null && told != day && apart(minute, up) > 45 && apart(minute, down) > 45) return if (told) Light.DAY else Light.NIGHT
            return if (apart(minute, up) <= EDGE || apart(minute, down) <= EDGE) Light.DUSK else if (day) Light.DAY else Light.NIGHT
        }

        /**
         * O céu de agora. [code] nulo é não haver previsão: sem cidade, ou sem internet há horas. Aí ele segue só a hora do dia, com algumas nuvens, que não
         * prometem sol nem chuva. [age] é há quantos minutos a previsão chegou: passadas duas horas, vale o que ela previu para esta hora em [ahead].
         */
        fun of(code: Int?, told: Boolean?, sunrise: String, sunset: String, minute: Int, age: Long, ahead: Map<Int, Int>): Sky {
            val now = when { code == null -> null; age <= 120 -> code; age <= 9 * 60 -> ahead[minute / 60]; else -> null }
            return Sky(now?.let(::kind) ?: Kind.PARTLY, light(minute, sunrise, sunset, told.takeIf { age <= 40 }))
        }
    }
}

/**
 * Os raios da tempestade. Poucos, de força contida e nunca mais de dois clarões num segundo: luz que pisca depressa faz mal a quem tem epilepsia
 * fotossensível, e o papel de parede fica horas na tela.
 */
object Thunder {
    private const val EVERY = 11.0
    /** O clarão no céu, a força do traço e qual dos dois desenhos, com o lugar dele na largura da tela. */
    class Flash(val sky: Float, val line: Float, val second: Boolean, val x: Float)
    private val none = Flash(0f, 0f, false, 0f)
    private fun dice(n: Long, k: Int): Float { var h = n * 0x9E3779B97F4A7C15uL.toLong() + k * 0x632BE59BD9B4E019L; h = h xor (h ushr 31); h *= 0x2545F4914F6CDD1DL; h = h xor (h ushr 29); return ((h ushr 40) and 0xFFFFFF) / 16_777_216f }

    /** [time] em segundos de tempestade na tela. */
    fun at(time: Double): Flash {
        val n = (time / EVERY).toLong(); if (dice(n, 0) < 0.18f) return none
        val t = (time - n * EVERY - 1.5 - dice(n, 1) * 6.0).toFloat(); if (t < 0f || t > 1.1f) return none
        // Um primeiro clarão, um respiro e um segundo mais fraco, que se apaga devagar.
        fun beat(from: Float, rise: Float, fall: Float) = if (t < from) 0f else if (t < from + rise) (t - from) / rise else (1f - (t - from - rise) / fall).coerceIn(0f, 1f).let { it * it }
        val sky = maxOf(beat(0f, 0.07f, 0.30f), 0.62f * beat(0.34f, 0.08f, 0.62f)) * (0.55f + 0.45f * dice(n, 2))
        return Flash(sky, maxOf(beat(0f, 0.05f, 0.34f), 0.55f * beat(0.34f, 0.06f, 0.22f)), dice(n, 3) > 0.5f, 0.30f + 0.42f * dice(n, 4))
    }
}
