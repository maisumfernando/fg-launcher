package com.fglauncher.app.system

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import com.fglauncher.app.Hub
import com.fglauncher.app.MainActivity
import com.fglauncher.app.core.k
import com.fglauncher.app.ui.kit.Glyph
import com.fglauncher.app.ui.kit.Ic

/** Uma licença que o Android só dá com o consentimento da pessoa, e para que o launcher a usa. */
data class Permission(val id: String, val title: String, val why: String, val glyph: Glyph, val main: Boolean, val granted: Boolean, val blocked: Boolean = false, val ask: () -> Unit)

object Permissions {
    @Volatile private var tried = false

    /** Instalado por um arquivo, e não por uma loja: é o caso em que o Android guarda as licenças mais sensíveis. */
    private fun fromFile(hub: Hub) = Build.VERSION.SDK_INT >= 33 && runCatching {
        hub.app.packageManager.getInstallSourceInfo(hub.app.packageName).packageSource in setOf(android.content.pm.PackageInstaller.PACKAGE_SOURCE_LOCAL_FILE, android.content.pm.PackageInstaller.PACKAGE_SOURCE_DOWNLOADED_FILE)
    }.getOrDefault(false)

    fun list(hub: Hub): List<Permission> {
        val app = hub.app
        val a = hub.tv.access.value
        val pkg = Uri.parse("package:${app.packageName}")
        fun has(p: String) = app.checkSelfPermission(p) == android.content.pm.PackageManager.PERMISSION_GRANTED
        fun screen(action: String, withPackage: Boolean = true): () -> Unit = {
            val i = Intent(action).apply { if (withPackage) data = pkg }
            if (!hub.tv.open(i) && !hub.tv.open(Intent(action))) hub.tv.openSettings()
        }
        fun runtime(vararg p: String): () -> Unit = { MainActivity.current?.requestPermissions(arrayOf(*p), 40) ?: Unit }
        return buildList {
            add(Permission("helper", k("Assistente do controle"), k("Faz o botão Início abrir o launcher, remapeia botões e mostra o painel por cima dos aplicativos"), Ic.house, true, a.helper, !a.helper && (a.restricted || tried && fromFile(hub)), { tried = true; screen(Settings.ACTION_ACCESSIBILITY_SETTINGS, false)() }))
            add(Permission("overlay", k("Aparecer sobre outros aplicativos"), k("Para avisos, câmeras flutuantes e luz quente"), Ic.copy, true, a.overlay, ask = screen(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)))
            add(Permission("battery", k("Não ser encerrado pela TV"), k("Mantém o launcher pronto em segundo plano"), Ic.lightning, true, app.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(app.packageName), ask = screen(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)))
            add(Permission("notices", k("Notificações e música"), k("Mostra os avisos da TV e o que está tocando"), Ic.bell, true, a.notifications, a.restricted && !a.notifications, screen("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS", false)))
            add(Permission("write", k("Mudar ajustes da TV"), k("Tempo de tela, tamanho do texto e outros"), Ic.sliders, true, a.write, ask = screen(Settings.ACTION_MANAGE_WRITE_SETTINGS)))
            add(Permission("files", k("Arquivos e pendrive"), k("Para abrir fotos, músicas e vídeos seus"), Ic.folder, true, hub.files.allowed, ask = if (Build.VERSION.SDK_INT >= 30) screen(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION) else runtime(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE)))
            if (Build.VERSION.SDK_INT >= 31) add(Permission("bluetooth", k("Dispositivos por perto"), k("Para parear fones, caixas de som e controles"), Ic.bluetooth, false, has(Manifest.permission.BLUETOOTH_CONNECT) && has(Manifest.permission.BLUETOOTH_SCAN), ask = runtime(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)))
            else add(Permission("bluetooth", k("Dispositivos por perto"), k("Para parear fones, caixas de som e controles"), Ic.bluetooth, false, has(Manifest.permission.ACCESS_FINE_LOCATION), ask = runtime(Manifest.permission.ACCESS_FINE_LOCATION)))
            add(Permission("mic", k("Som da TV"), k("O Android chama de microfone. É usado só em \"Ouvir pelo celular\""), Ic.headphones, false, has(Manifest.permission.RECORD_AUDIO), ask = runtime(Manifest.permission.RECORD_AUDIO)))
            add(Permission("usage", k("Tempo de uso"), k("Para o relatório de tempo de tela e o tamanho dos aplicativos"), Ic.gauge, false, a.usage, ask = screen(Settings.ACTION_USAGE_ACCESS_SETTINGS, false)))
            add(Permission("listings", k("Continuar assistindo"), k("Lê o que você parou no meio, se quiser essa fileira"), Ic.play, false, has("android.permission.READ_TV_LISTINGS"), ask = runtime("android.permission.READ_TV_LISTINGS")))
        }
    }
}
