package com.fglauncher.app.system

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.fglauncher.app.Hub
import com.fglauncher.app.core.StartRule
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** O Android acabou de trocar o launcher por uma versão nova dele mesmo. */
class UpgradeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val hub = Hub.get(context); val pending = goAsync()
        hub.scope.launch { runCatching { Upgrade.after(hub, front = true) }; pending.finish() }
    }
}

/** A resposta do Android ao pedido de instalar uma versão nova: ver [Updater]. */
class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Hub.get(context).updater.answered(intent)
}

/** Abre o launcher assim que a TV liga e, se a pessoa quiser, já entra num aplicativo ou numa entrada. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in setOf(Intent.ACTION_BOOT_COMPLETED, "android.intent.action.QUICKBOOT_POWERON")) return
        val hub = Hub.get(context)
        if (!hub.store.now.onboarded) return
        val pending = goAsync()
        hub.scope.launch {
            runCatching { lit(hub) }
            pending.finish()
        }
    }

    companion object {
        /** A TV acabou de ligar. */
        internal suspend fun lit(hub: Hub) {
            hub.tv.keepHelper()
            // Numa TV lenta, este aviso chega um minuto depois de ligar. Quem já está numa tela do launcher continua nela, e quem já passou por
            // ele e abriu um aplicativo não é tirado de lá.
            val gone = com.fglauncher.app.MainActivity.leftAt > 0 && HelperService.instance?.front?.let(hub.tv::stock) != true && com.fglauncher.app.remote.Front.now == null
            if (com.fglauncher.app.remote.Front.now == null && !gone) Actions.home(hub.app)
            val start = hub.store.now.startApp
            if (start.isNotEmpty() && !gone && StartRule.ok(start, hub.store.now.macros)) { delay(3_000); Actions.run(hub, start) }
        }
    }
}
