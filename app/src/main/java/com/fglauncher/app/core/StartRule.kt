package com.fglauncher.app.core

/**
 * O que pode acontecer sozinho quando a TV liga. Quase tudo, menos desligar e reiniciar: a TV ligaria, o launcher a desligaria, e a pessoa
 * não teria tempo de chegar aos ajustes para desfazer a escolha.
 */
object StartRule {
    /** As teclas que desligam ou adormecem a TV: encerrar, ligar e desligar, ligar a TV, ligar o decodificador, adormecer e adormecer de leve. */
    private val keys = setOf(6, 26, 177, 179, 223, 276)
    private val shell = Regex("""reboot|shutdown|powerctl|forcesuspend|\bkeyevent\b[^;&|]*(?:\b(?:${keys.joinToString("|")})\b|POWER|SLEEP|ENDCALL)""", RegexOption.IGNORE_CASE)

    fun ok(id: String, macros: List<Macro>, depth: Int = 0): Boolean {
        val arg = id.substringAfter(':', "")
        return when (id.substringBefore(':')) {
            "off", "reboot" -> false
            "key" -> (arg.trim().toIntOrNull() ?: 0) !in keys
            "sh" -> !shell.containsMatchIn(arg)
            // Uma macro pode chamar outra. O launcher para na quarta, e aqui também.
            "macro" -> depth >= 4 || macros.firstOrNull { it.id == arg }?.steps.orEmpty().all { ok(it, macros, depth + 1) }
            else -> true
        }
    }
}
