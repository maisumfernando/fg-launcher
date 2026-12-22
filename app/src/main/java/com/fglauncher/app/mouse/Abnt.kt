package com.fglauncher.app.mouse

import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent

/**
 * O teclado brasileiro. A TV trata todo teclado como americano e não tem onde trocar isso: o Ç sai ponto e vírgula, e os
 * acentos não saem. Aqui cada tecla é reconhecida pelo lugar que ocupa no teclado, que é o mesmo em qualquer ABNT2, e o
 * acento espera a letra seguinte.
 */
class Abnt {
    private var dead = 0

    /** O que a tecla escreve, ou nulo se ela não é daqui e deve seguir o caminho dela. Texto vazio é um acento à espera. */
    fun read(e: KeyEvent): String? {
        if (e.isCtrlPressed || e.isMetaPressed) return null
        // O Alt da esquerda é dos atalhos; o da direita é o que dá o terceiro símbolo.
        if (e.isAltPressed && e.metaState and KeyEvent.META_ALT_RIGHT_ON == 0) return null
        val third = e.metaState and KeyEvent.META_ALT_RIGHT_ON != 0
        val shift = e.isShiftPressed
        val row = KEYS[e.scanCode]
        val plain: Char? = when {
            row != null -> (if (third) row.third else if (shift) row.shift else row.plain)
            // Sem um acento à espera, as outras teclas já saem certas da TV.
            third || dead == 0 -> null
            else -> e.unicodeChar.takeIf { it >= 32 && it and KeyCharacterMap.COMBINING_ACCENT == 0 }?.toChar()
        } ?: return if (row != null && third) "" else null
        var ch: Char = plain
        if (row != null && row.letter && e.isCapsLockOn) ch = if (shift) ch.lowercaseChar() else ch.uppercaseChar()
        return type(ch, row != null && isDead(e.scanCode, shift, third))
    }

    /** Junta o acento com a letra. Um acento repetido, ou seguido de espaço, sai sozinho. */
    fun type(ch: Char, accent: Boolean): String {
        val was = dead
        if (accent) { if (was == 0) { dead = ch.code; return "" }; dead = 0; return if (was == ch.code) "$ch" else "${was.toChar()}$ch" }
        if (was == 0) return "$ch"
        dead = 0
        if (ch == ' ') return "${was.toChar()}"
        return join(was.toChar(), ch)?.toString() ?: "${was.toChar()}$ch"
    }

    fun forget() { dead = 0 }

    private class Row(val plain: Char, val shift: Char, val third: Char? = null, val letter: Boolean = false)

    companion object {
        // Números de varredura do teclado USB, como o Linux da TV os entrega.
        private val KEYS = mapOf(
            41 to Row('\'', '"'), 2 to Row('1', '!', '¹'), 3 to Row('2', '@', '²'), 4 to Row('3', '#', '³'), 5 to Row('4', '$', '£'), 6 to Row('5', '%', '¢'), 7 to Row('6', '¨', '¬'), 8 to Row('7', '&'), 9 to Row('8', '*'), 10 to Row('9', '('), 11 to Row('0', ')'), 12 to Row('-', '_'), 13 to Row('=', '+', '§'),
            26 to Row('´', '`'), 27 to Row('[', '{', 'ª'), 39 to Row('ç', 'Ç', letter = true), 40 to Row('~', '^'), 43 to Row(']', '}', 'º'),
            86 to Row('\\', '|'), 51 to Row(',', '<'), 52 to Row('.', '>'), 53 to Row(';', ':'), 89 to Row('/', '?', '°'), 121 to Row('.', '.'), 18 to Row('e', 'E', '€', true), 16 to Row('q', 'Q', '/', true), 17 to Row('w', 'W', '?', true),
        )
        private fun isDead(scan: Int, shift: Boolean, third: Boolean) = !third && (scan == 26 || scan == 40 || scan == 7 && shift)

        private const val FROM = "áéíóúýàèìòùâêîôûãõñäëïöüÿÁÉÍÓÚÝÀÈÌÒÙÂÊÎÔÛÃÕÑÄËÏÖÜ"
        private const val MARK = "´´´´´´`````^^^^^~~~¨¨¨¨¨¨´´´´´´`````^^^^^~~~¨¨¨¨¨"
        private const val BASE = "aeiouyaeiouaeiouaonaeiouyAEIOUYAEIOUAEIOUAONAEIOU"
        fun join(mark: Char, base: Char): Char? { for (i in FROM.indices) if (MARK[i] == mark && BASE[i] == base) return FROM[i]; return null }

        /** Um teclado de verdade, com letras, e não um controle remoto. */
        fun board(d: InputDevice?): Boolean = d != null && !d.isVirtual && d.keyboardType == InputDevice.KEYBOARD_TYPE_ALPHABETIC && d.supportsSource(InputDevice.SOURCE_KEYBOARD) && d.hasKeys(KeyEvent.KEYCODE_Q, KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_ENTER).all { it }

        /** A TV já entende este teclado como brasileiro? Então não há o que traduzir. */
        fun already(d: InputDevice): Boolean = runCatching { d.keyCharacterMap.get(KeyEvent.KEYCODE_SEMICOLON, 0).let { it == 'ç'.code } }.getOrDefault(false)
    }
}
