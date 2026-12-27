package com.fglauncher.app.system

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import com.fglauncher.app.Hub
import com.fglauncher.app.MainActivity
import com.fglauncher.app.core.t
import com.fglauncher.app.remote.Front
import com.fglauncher.app.ui.kit.Ask
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

/**
 * O que foi copiado no celular, pronto para colar na TV. Vai para a área de transferência do Android e fica só na memória:
 * nada é gravado, porque uma senha pode passar por aqui.
 */
object Clip {
    private val state = MutableStateFlow<List<String>>(emptyList())
    /** Os últimos textos recebidos, do mais novo para o mais antigo. */
    val all: StateFlow<List<String>> = state

    suspend fun take(hub: Hub, text: String): Boolean {
        val v = text.take(20_000)
        if (v.isBlank()) return false
        withContext(Dispatchers.Main) { runCatching { hub.app.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("FG Launcher", v)) } }
        state.value = (listOf(v) + state.value.filter { it != v }).take(6)
        return true
    }

    fun forget() { state.value = emptyList() }

    /** Copia um texto da própria TV. */
    fun copy(c: Context, text: String) { if (text.isNotEmpty()) runCatching { c.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("FG Launcher", text.take(200_000))) } }
    /** O que o Ctrl+V colaria agora, ou nulo se não há nada copiado. */
    fun read(c: Context): String? = runCatching { c.getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.coerceToText(c)?.toString() }.getOrNull()?.takeIf { it.isNotEmpty() } ?: state.value.firstOrNull()

    /** O texto mais novo. Sem nenhum do celular, o que a própria TV copiou, se o launcher estiver na tela: fora dela, o Android não deixa ler. */
    fun latest(hub: Hub): String? = state.value.firstOrNull() ?: runCatching { hub.app.getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.coerceToText(hub.app)?.toString() }.getOrNull()?.takeIf { it.isNotBlank() }

    /** Cola no campo que estiver aberto: o do launcher ou o de qualquer aplicativo. */
    suspend fun paste(hub: Hub, text: String): Boolean {
        Ask.now.value?.let { a -> withContext(Dispatchers.Main) { a.put(text) }; return true }
        if (Front.now is MainActivity) return false
        return withContext(Dispatchers.IO) { HelperService.instance?.paste(text) == true } || Actions.keys(hub, text)
    }

    /** Por que não deu para colar ou escrever, em palavras que ajudam a resolver. */
    fun why(hub: Hub): String = when {
        Front.now != null -> t("Deixe o cursor num campo de texto da TV e tente de novo.")
        HelperService.instance == null -> t("Para escrever em outros aplicativos, ligue o assistente do FG Launcher na TV.")
        !hub.tv.access.value.hasShell -> t("Este campo não aceita texto de fora. Se o aplicativo tem um teclado próprio, ligue a conexão avançada nos ajustes do launcher: por ela dá para escrever nele também.")
        else -> t("Deixe o cursor num campo de texto da TV e tente de novo.")
    }
}
