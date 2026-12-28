package com.fglauncher.app.system

import android.net.Uri
import com.fglauncher.app.Hub
import com.fglauncher.app.core.LearnedOption
import com.fglauncher.app.core.LearnedSetting
import com.fglauncher.app.core.t
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * "Aprender um ajuste". Cada fabricante guarda modo de imagem, luz de fundo e som em lugares próprios, sem documentação.
 * O launcher fotografa os ajustes, a pessoa muda o que quiser no menu original e volta: a diferença entre as duas fotos
 * mostra onde aquele ajuste mora. Dali em diante ele vira um botão do launcher.
 */
object Learner {
    data class Change(val space: Space, val key: String, val before: String, val after: String)

    private var snapshot: Map<Pair<Space, String>, String> = emptyMap()

    suspend fun begin(hub: Hub) { snapshot = capture(hub) }

    suspend fun finish(hub: Hub): List<Change> {
        val after = capture(hub)
        return after.mapNotNull { (at, value) ->
            val old = snapshot[at] ?: ""
            if (old == value || at.second in NOISE || NOISE_PARTS.any { it in at.second }) null else Change(at.first, at.second, old, value)
        }.sortedByDescending { score(it.key) }
    }

    /** Passa para a próxima opção já aprendida. */
    suspend fun advance(hub: Hub, s: LearnedSetting) {
        val space = Space.entries.first { it.id == s.space }
        val now = real(hub.tv.read(space, s.key) ?: hub.tv.sh("settings get ${s.space} ${Tv.quote(s.key)}")?.trim())
        val i = s.options.indexOfFirst { real(it.value) == now }
        val next = s.options.getOrNull((i + 1) % s.options.size.coerceAtLeast(1)) ?: return
        apply(hub, s, next)
    }

    suspend fun apply(hub: Hub, s: LearnedSetting, option: LearnedOption) {
        val space = Space.entries.first { it.id == s.space }
        if (hub.tv.write(space, s.key, real(option.value))) hub.toast("${s.title}: ${option.label}") else Actions.needShell(hub)
    }

    /** Um ajuste que não existia antes de a pessoa mexer nele aparece em branco, ou como "null": voltar a essa opção é apagá-lo, e não gravar um texto vazio. */
    fun real(value: String?): String? = value?.takeIf { it.isNotBlank() && it.trim() != "null" }

    private suspend fun capture(hub: Hub): Map<Pair<Space, String>, String> = withContext(Dispatchers.IO) {
        buildMap {
            for (space in Space.entries) {
                val listed = hub.tv.sh("settings list ${space.id}")
                if (listed != null) {
                    listed.lines().forEach { line -> if ('=' in line) put(space to line.substringBefore('='), line.substringAfter('=')) }
                } else runCatching {
                    hub.app.contentResolver.query(Uri.parse("content://settings/${space.id}"), arrayOf("name", "value"), null, null, null)?.use { c ->
                        while (c.moveToNext()) put(space to c.getString(0), c.getString(1).orEmpty())
                    }
                }
            }
        }
    }

    private fun score(key: String): Int = WORDS.count { it in key.lowercase() }
    private val WORDS = listOf("picture", "pic_", "backlight", "bright", "contrast", "color", "sound", "audio", "hdr", "mode", "tcl", "tv_", "motion", "sharp", "gamma", "dolby", "game")
    private val NOISE = setOf("last_setup_shown", "next_alarm_formatted", "volume_music", "volume_music_speaker")
    private val NOISE_PARTS = listOf("timestamp", "_time_ms", "last_", "token", "sync", "phenotype", "gms")

    fun describe(c: Change) = t("{0}: de {1} para {2}", c.key, c.before.ifEmpty { t("vazio") }, c.after.take(24))
}
