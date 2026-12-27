package com.fglauncher.app.desk

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.fglauncher.app.Hub
import com.fglauncher.app.core.t
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Txt

/** Leva um endereço para o navegador que a pessoa tem na TV, ou explica o que falta quando não há nenhum. */
object Outside {
    private fun view(url: String) = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)

    /** Quem abre este endereço. O Android TV põe no lugar do navegador um aplicativo que só diz que não dá, e ele não conta. */
    fun able(c: Context, url: String): List<String> = runCatching { c.packageManager.queryIntentActivities(view(url), PackageManager.MATCH_ALL) }.getOrDefault(emptyList()).map { it.activityInfo.packageName }.distinct().filter { it != c.packageName && !it.contains("frameworkpackagestubs") }

    fun open(hub: Hub, desk: Desk, url: String) {
        desk.layer = Layer.NONE; desk.popup = null
        val l = able(hub.app, url); val i = view(url)
        if (l.size == 1) i.setPackage(l[0])
        if (l.isNotEmpty()) { desk.away = true; if (hub.tv.open(i)) { hub.toast(t("Abrindo no navegador da TV. O botão Início volta para a mesa.")); return }; desk.away = false }
        desk.popup = Popup(desk.whole.w / 2, desk.whole.h / 2, Way.MIDDLE) { close ->
            Panel(Modifier.width(440.dp), pad = 20.dp) {
                Txt(t("Esta TV ainda não tem um navegador"), Type.heading)
                Txt(t("O Google só aceita a sua conta num navegador instalado na TV. Se quiser, instale um conhecido pela loja. Enquanto isso, o editor e a planilha daqui não pedem conta."), Type.text, Fg.c.muted, Modifier.padding(top = 8.dp, bottom = 16.dp))
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp, Alignment.End)) {
                    Word(t("Abrir a loja"), Ic.shoppingBag) { close(); desk.away = true; if (!hub.tv.open(Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=browser&c=apps")))) { desk.away = false; hub.toast(t("A loja da TV não respondeu")) } }
                    if ("spreadsheets" in url) Word(t("Usar a planilha daqui"), Ic.grid, primary = true) { close(); desk.open("table") } else Word(t("Usar o editor daqui"), Ic.pencil, primary = true) { close(); desk.open("write") }
                }
            }
        }
    }
}
