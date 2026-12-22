package com.fglauncher.app.cine

import android.content.Context
import android.os.Build
import android.provider.Settings

/** Os celulares autorizados a mostrar a câmera nesta TV. Fica fora da configuração: não viaja em cópias nem em backups. */
class Phones(private val app: Context) {
    private val saved = app.getSharedPreferences("fg-cine", Context.MODE_PRIVATE)

    /** Esta TV, como o celular a conhece: o nome é o que a pessoa deu a ela nos ajustes do Android. */
    val me: Peer
        get() {
            val id = saved.getString("eu", null) ?: TvLink.newId().also { new -> saved.edit().putString("eu", new).apply() }
            val name = runCatching { Settings.Global.getString(app.contentResolver, "device_name") }.getOrNull()?.takeIf { it.isNotBlank() } ?: "${Build.MANUFACTURER} ${Build.MODEL}"
            return Peer(id, name.replace('\t', ' '))
        }

    fun all(): List<Peer> = saved.getStringSet("celulares", emptySet()).orEmpty().mapNotNull { id -> saved.getString("nome.$id", null)?.let { Peer(id, it) } }.sortedBy { it.name }

    fun secretOf(id: String): ByteArray? = saved.getString("segredo.$id", null)?.let { runCatching { it.unhex() }.getOrNull() }

    fun save(phone: Peer, secret: ByteArray?) = saved.edit().apply {
        putStringSet("celulares", saved.getStringSet("celulares", emptySet()).orEmpty() + phone.id)
        putString("nome.${phone.id}", phone.name)
        if (secret != null) putString("segredo.${phone.id}", secret.hex())
    }.apply()

    fun forget(id: String) = saved.edit().putStringSet("celulares", saved.getStringSet("celulares", emptySet()).orEmpty() - id).remove("nome.$id").remove("segredo.$id").apply()
}
