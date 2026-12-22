package com.fglauncher.app.system

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.fglauncher.app.Hub
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Abre o launcher assim que a TV liga e, se a pessoa quiser, já entra num aplicativo ou numa entrada. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in setOf(Intent.ACTION_BOOT_COMPLETED, "android.intent.action.QUICKBOOT_POWERON")) return
        val hub = Hub.get(context)
        if (!hub.store.now.onboarded) return
        val pending = goAsync()
        hub.scope.launch {
            runCatching {
                hub.tv.keepHelper()
                // Numa TV lenta, este aviso chega um minuto depois de ligar. Quem já está numa tela do launcher continua nela.
                if (com.fglauncher.app.remote.Front.now == null) Actions.home(context)
                val start = hub.store.now.startApp
                if (start.isNotEmpty()) { delay(3_000); Actions.run(hub, start) }
            }
            pending.finish()
        }
    }
}
