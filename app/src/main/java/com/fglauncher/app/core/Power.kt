package com.fglauncher.app.core

/**
 * O que desliga ou reinicia a TV. Num botão do controle, é o que a pessoa pediu. Feito sozinho, a cada vez que a TV liga, prende a TV: ela liga,
 * reinicia, liga de novo, e a pessoa não chega aos ajustes para desfazer. Até a 1.7, "Ao ligar a TV, abrir" deixava escolher isso.
 */
object Power {
    /** Encerrar, ligar e desligar, o mesmo só da TV e do decodificador, dormir e dormir de leve. */
    private val KEYS = setOf(6, 26, 177, 179, 223, 276)
    private val SHELL = listOf(
        Regex("""(?i)(^|[\s;&|("'`/])(reboot|shutdown|poweroff|halt)\b"""),
        Regex("""(?i)\bsvc\s+power\s+(reboot|shutdown|forcesuspend)\b"""),
        Regex("""(?i)\bkeyevent\b[^;&|\n]*\b(6|26|177|179|223|276|(KEYCODE_)?((TV|STB)_)?POWER|(KEYCODE_)?(SOFT_)?SLEEP|(KEYCODE_)?ENDCALL)\b"""),
        Regex("""(?i)\b(sys\.powerctl|ctl\.(re)?(start|stop))\b"""),
        Regex("""(?i)\bam\s+(restart|crash|hang)\b"""),
        Regex("""(?i)(^|[;&|])\s*stop\b"""),
    )

    /** Esta ação, ou algum passo da macro, desliga ou reinicia a TV. */
    fun cuts(id: String, macros: List<Macro>, depth: Int = 0): Boolean {
        val arg = id.substringAfter(':', "")
        return when (id.substringBefore(':')) {
            "off", "reboot" -> true
            "key" -> arg.trim().toIntOrNull() in KEYS
            "sh" -> SHELL.any { it.containsMatchIn(arg) }
            "macro" -> depth < 4 && macros.firstOrNull { it.id == arg }?.steps.orEmpty().any { cuts(it, macros, depth + 1) }
            else -> false
        }
    }
}

/**
 * As vezes em que a TV ligou e, logo depois, reiniciou. Pode ser um defeito dela, um cabo ou uma tomada ruim, mas também algo que o launcher põe para
 * funcionar assim que ela liga, como um vídeo no fundo, uma câmera ou o aplicativo escolhido. Depois de três seguidas, ele abre sem nada disso.
 */
data class Turn(val born: Long, val up: Long, val wall: Long, val count: Int, val short: Int, val held: Boolean) {
    override fun toString() = "$born|$up|$wall|$count|$short|${if (held) 1 else 0}"

    companion object {
        /** O launcher de pé por este tempo desde que a TV ligou: ela não está presa. */
        const val LASTS = 180_000L
        /** Um launcher que nasce depois disso não nasceu com a TV. */
        const val YOUNG = 300_000L
        /** Entre uma partida e outra mais do que isto, não é a TV reiniciando sozinha: alguém a desligou. */
        const val QUICK = 10 * 60_000L
        const val MANY = 3

        fun read(line: String): Turn? = line.trim().split('|').let { p ->
            if (p.size != 6) null else Turn(p[0].toLongOrNull() ?: return null, p[1].toLongOrNull() ?: return null, p[2].toLongOrNull() ?: return null, p[3].toIntOrNull() ?: return null, p[4].toIntOrNull() ?: return null, p[5] == "1")
        }

        /**
         * O launcher nasceu. É a mesma partida da TV ou uma nova? O relógio de uma TV sem internet volta para trás, e por isso só serve para dizer
         * que passou muito tempo.
         * @param up há quanto tempo a TV ligou.
         * @param count quantas vezes o Android diz que ela já ligou. O número muda no meio da partida, quando ele termina de abrir.
         */
        fun next(last: Turn?, up: Long, wall: Long, count: Int): Turn {
            val same = last != null && up >= last.up && count == last.count
            if (same) return last!!.copy(up = up, wall = wall, held = last.held || up - last.born >= LASTS)
            val short = if (last == null || last.held || wall - last.wall > QUICK) 0 else last.short + 1
            return Turn(up, up, wall, count, short, held = up >= YOUNG)
        }
    }

    /** A TV continua ligada. */
    fun beat(now: Long, clock: Long) = copy(up = now, wall = clock, held = held || now - born >= LASTS)
    val looping get() = short >= MANY
}
