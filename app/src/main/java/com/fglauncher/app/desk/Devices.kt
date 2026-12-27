package com.fglauncher.app.desk

import android.content.Context
import android.hardware.input.InputManager
import android.os.Handler
import android.os.Looper
import android.view.InputDevice
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import com.fglauncher.app.core.t
import com.fglauncher.app.mouse.Abnt

val LocalDevices = staticCompositionLocalOf<Devices> { error("Sem aparelhos") }

/**
 * Os mouses e teclados ligados à TV, por cabo, adaptador USB sem fio ou Bluetooth. O Android avisa quando um chega ou sai;
 * ninguém fica conferindo.
 */
class Devices(context: Context) : InputManager.InputDeviceListener {
    class Thing(val id: Int, val name: String, val mouse: Boolean, val board: Boolean)

    private val manager = context.getSystemService(InputManager::class.java)
    var things by mutableStateOf<List<Thing>>(emptyList())
        private set
    /** Um celular está servindo de trackpad agora. */
    var phone by mutableStateOf(false)
    /** Alguém já escreveu num teclado de verdade. Só então dá para abrir campos sem chamar o teclado da tela. */
    var typed by mutableStateOf(false)
    /** Avisado quando um aparelho novo aparece. */
    var onNew: ((Thing) -> Unit)? = null

    val mice get() = things.filter { it.mouse }
    val boards get() = things.filter { it.board }

    init { manager.registerInputDeviceListener(this, Handler(Looper.getMainLooper())); read() }

    fun close() = manager.unregisterInputDeviceListener(this)

    private fun read(): List<Thing> {
        val was = things.map { it.id }.toSet()
        things = manager.inputDeviceIds.toList().mapNotNull { manager.getInputDevice(it) }.filter { !it.isVirtual }.mapNotNull { d ->
            val mouse = isMouse(d); val board = Abnt.board(d) && !isRemote(d)
            if (mouse || board) Thing(d.id, tidy(d.name), mouse, board) else null
        }
        return things.filter { it.id !in was }
    }

    override fun onInputDeviceAdded(id: Int) { read().forEach { onNew?.invoke(it) } }
    override fun onInputDeviceRemoved(id: Int) { read() }
    override fun onInputDeviceChanged(id: Int) { read() }

    /** O que há ligado, em uma linha. */
    fun summary(): String {
        val names = things.map { it.name }.distinct()
        return if (names.isEmpty()) t("Nada ligado agora") else names.joinToString(", ")
    }

    companion object {
        /** Os mouses ligados agora, em uma linha; nulo quando não há nenhum. */
        fun plugged(c: Context): String? = c.getSystemService(InputManager::class.java).run { inputDeviceIds.toList().mapNotNull { getInputDevice(it) } }.filter { !it.isVirtual && isMouse(it) }.map { tidy(it.name) }.distinct().takeIf { it.isNotEmpty() }?.joinToString(", ")

        fun isMouse(d: InputDevice) = d.supportsSource(InputDevice.SOURCE_MOUSE) || d.supportsSource(InputDevice.SOURCE_TOUCHPAD) && !d.supportsSource(InputDevice.SOURCE_GAMEPAD)
        /** Alguns controles remotos se apresentam como teclado completo. O nome costuma dizer o que são. */
        private fun isRemote(d: InputDevice) = Regex("remote|controle|rc[ _-]?\\d|ir[ _-]|cec|gpio|keypad|power", RegexOption.IGNORE_CASE).containsMatchIn(d.name)
        /** Os nomes vêm da fábrica com repetições: "2.4G Receiver Mouse", "SINO WEALTH Wireless Keyboard Consumer Control". */
        private fun tidy(name: String) = name.replace(Regex("\\b(Consumer Control|System Control|Keyboard|Mouse|Wheel|USB Device)\\b", RegexOption.IGNORE_CASE), "").replace(Regex("\\s+"), " ").trim().ifEmpty { name }
    }
}
