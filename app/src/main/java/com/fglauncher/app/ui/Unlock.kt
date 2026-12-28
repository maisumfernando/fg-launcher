package com.fglauncher.app.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.fglauncher.app.Hub
import com.fglauncher.app.MainActivity
import com.fglauncher.app.core.k
import com.fglauncher.app.core.t
import com.fglauncher.app.system.Actions
import com.fglauncher.app.system.DebugShell
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.kit.Busy
import com.fglauncher.app.ui.kit.Button
import com.fglauncher.app.ui.kit.Glass
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Icon
import com.fglauncher.app.ui.kit.Meter
import com.fglauncher.app.ui.kit.Txt
import com.fglauncher.app.ui.kit.keepFocus
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Em que ponto está a liberação. A resposta vem sempre da própria TV, e não de botões apertados: voltar no meio não confunde nada. */
private enum class Stage(val name1: String) { DEVELOPER(k("Mostrar as opções do desenvolvedor")), USB(k("Ligar a depuração USB")), ACCEPT(k("Aceitar o pedido da TV")), GRANT(k("Liberar as permissões")), DONE(k("Pronto")) }

/**
 * Libera tudo de uma vez, pela depuração da própria TV. Um passo por vez, cada um com um botão só, que fica sempre no mesmo
 * lugar e com o foco: não há o que errar com as setas. Quando a TV muda, o passo avança sozinho.
 * @param connect a pessoa quer a conexão aberta, e não só as permissões.
 * @param stats a pessoa quer também a licença opcional das estatísticas do vídeo.
 */
@Composable
fun Unlock(hub: Hub, connect: Boolean = false, stats: Boolean = false, onDone: () -> Unit) {
    val access by hub.tv.access.collectAsState()
    var tick by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var finished by remember { mutableStateOf(if (hub.tv.halfway != null) false else if (stats) hub.nerd.allowed else if (connect) access.secure && access.hasShell else hub.tv.missing() == 0) }
    var problem by remember { mutableStateOf<String?>(null) }
    val done = remember { mutableStateListOf<Pair<String, Boolean>>() }
    val total = remember { hub.tv.grants(stats).size }
    val go = remember { FocusRequester() }

    /** Quem já autorizou a TV uma vez não refaz os passos: o launcher liga a depuração, completa o que falta e a desliga. */
    var alone by remember { mutableStateOf(!finished && !connect && hub.tv.keyed) }
    val stage = remember(access, tick, finished, alone) {
        when { finished -> Stage.DONE; alone -> Stage.GRANT; access.hasShell -> Stage.GRANT; hub.tv.debugging -> Stage.ACCEPT; hub.tv.developer -> Stage.USB; else -> Stage.DEVELOPER }
    }
    // O pedido da TV cobre o launcher. Se ele sai da tela e nada foi aceito, o passo volta a oferecer o botão em vez de esperar.
    val covered = remember { booleanArrayOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { covered[0] = busy && stage == Stage.ACCEPT }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { hub.tv.refresh(); tick++; if (covered[0]) { covered[0] = false; hub.scope.launch { delay(2_500); hub.tv.giveUp() } } }
    // Enquanto a pessoa está nas telas da TV, o launcher só olha se a chave já virou. Virou, ele volta para a frente.
    LaunchedEffect(Unit) {
        var before = hub.tv.developer to hub.tv.debugging
        while (true) {
            delay(600)
            val now = hub.tv.developer to hub.tv.debugging
            if (now != before) { val forward = now.first && !before.first || now.second && !before.second; before = now; tick++; problem = null; if (forward && !MainActivity.visible) { delay(700); runCatching { Actions.home(hub.app, reset = false) } } }
        }
    }
    LaunchedEffect(stage) { repeat(30) { runCatching { go.requestFocus() }; delay(40) } }

    fun free() {
        if (busy) return
        busy = true; problem = null; done.clear()
        hub.scope.launch {
            val ok = hub.tv.grantAll(stats, if (connect) "conexao" else if (stats) "numeros" else "tudo") { step, fine -> done += step.title to fine }
            delay(500); hub.tv.refresh(); hub.tv.compile(now = true)
            busy = false
            if (ok) finished = true else problem = k("A conexão caiu no meio. Aperte de novo: o que já foi liberado continua valendo.")
        }
    }
    LaunchedEffect(Unit) {
        if (!alone) return@LaunchedEffect
        busy = true
        hub.scope.launch { val ok = hub.tv.complete(stats, if (stats) "numeros" else "tudo") { step, fine -> done += step.title to fine }; hub.tv.refresh(); busy = false; if (ok) finished = true else done.clear(); alone = false }
    }
    LaunchedEffect(stage) { if (stage == Stage.GRANT && done.isEmpty() && !alone) free() }

    fun link() {
        if (busy) return
        busy = true; problem = null
        hub.scope.launch {
            val r = hub.tv.connect(ask = true)
            busy = false
            problem = when (r) {
                is DebugShell.State.Ready -> null
                is DebugShell.State.WaitingApproval -> k("O pedido não foi aceito. Aperte de novo e escolha Permitir na janela da TV.")
                is DebugShell.State.Off -> k("A depuração está ligada, mas a TV ainda não respondeu. Desligue e ligue a \"Depuração USB\" uma vez ou reinicie a TV, e aperte de novo.")
                is DebugShell.State.Failed -> r.reason
            }
        }
    }

    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(30.dp)) {
        Column(Modifier.width(268.dp).padding(top = 6.dp), Arrangement.spacedBy(15.dp)) {
            Stage.entries.dropLast(1).forEachIndexed { i, s ->
                val past = s.ordinal < stage.ordinal; val here = s == stage
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(28.dp).background(if (past || here) Fg.c.accent else Fg.c.line, CircleShape), Alignment.Center) { if (past) Icon(Ic.check, 16.dp, Fg.c.onAccent, true) else Txt("${i + 1}", Type.label, if (here) Fg.c.onAccent else Fg.c.muted) }
                    Txt(t(s.name1), Type.label, if (here) Fg.c.text else Fg.c.muted, lines = 2)
                }
            }
        }
        Column(Modifier.weight(1f).heightIn(min = 250.dp), Arrangement.spacedBy(12.dp)) {
            Txt(t(if (stage == Stage.DONE) k("Tudo liberado") else stage.name1), Type.title, lines = 2)
            Txt(t(when (stage) {
                Stage.DEVELOPER -> k("Vou abrir a tela \"Sobre\" da TV. Desça até a linha do Build, ou da Versão do Android TV, e aperte OK sete vezes. Depois, aperte Voltar.")
                Stage.USB -> k("Vou abrir as opções do desenvolvedor. Desça até \"Depuração USB\", ligue e confirme. Depois, aperte Voltar.")
                Stage.ACCEPT -> k("Aperte o botão abaixo. A TV mostra uma janela perguntando se permite a depuração: marque \"Sempre permitir\" e escolha Permitir.")
                Stage.GRANT -> k("Estou liberando uma por uma. Leva alguns segundos.")
                Stage.DONE -> if (hub.tv.debugging) k("O launcher já tem o que precisa, e isso continua valendo com a depuração desligada. Desligar é o mais seguro.") else k("O launcher já tem tudo de que precisa.")
            }), Type.text, Fg.c.muted)
            // A que o Android chama de microfone assusta quem a encontra depois na lista da TV: ela é dita antes.
            if (stage != Stage.DONE && !stats) Txt(t("Entram todas as licenças da lista. A de microfone é só para levar o som da TV ao celular, em \"Ouvir pelo celular\"."), Type.small, Fg.c.muted, lines = 2)
            if (stage == Stage.GRANT) { Meter(done.size / total.toFloat(), Modifier.fillMaxWidth().padding(vertical = 4.dp)); done.lastOrNull()?.let { Txt(t(it.first), Type.small, Fg.c.muted, lines = 1) } }
            done.filter { !it.second }.takeIf { stage == Stage.DONE && it.isNotEmpty() }?.let { l -> Txt(t("A TV não aceitou: {0}", l.joinToString(", ") { t(it.first).replaceFirstChar { c -> c.lowercase() } }), Type.small, Fg.c.muted, lines = 3) }
            problem?.let { Txt(t(it), Type.text, Fg.c.danger, lines = 4) }
            Spacer(Modifier.height(2.dp))
            Row(Modifier.keepFocus(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                // Um botão só do começo ao fim. Enquanto trabalha, ele continua ali, com o foco, e só não age.
                Button(when {
                    busy && stage == Stage.ACCEPT -> t("Olhe a janela da TV…")
                    stage == Stage.DEVELOPER -> t("Abrir a tela Sobre")
                    stage == Stage.USB -> t("Abrir as opções")
                    stage == Stage.ACCEPT -> t("Continuar")
                    stage == Stage.GRANT -> if (busy) t("Liberando…") else t("Tentar de novo")
                    else -> if (hub.tv.debugging) t("Desligar a depuração e terminar") else t("Terminar")
                }, if (stage == Stage.DONE) Ic.check else Ic.arrowRight, primary = true, requester = go) {
                    when (stage) {
                        Stage.DEVELOPER -> hub.tv.openSettings(Settings.ACTION_DEVICE_INFO_SETTINGS)
                        Stage.USB -> hub.tv.open(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) || hub.tv.openSettings()
                        Stage.ACCEPT -> link()
                        Stage.GRANT -> free()
                        Stage.DONE -> { if (hub.tv.debugging) { if (hub.tv.stopDebugging()) hub.toast(t("Depuração desligada. As permissões continuam valendo.")) else hub.tv.open(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) }; onDone() }
                    }
                }
                Button(if (stage == Stage.DONE && hub.tv.debugging) t("Manter ligada") else if (stage == Stage.DONE) t("Fechar") else t("Agora não")) { onDone() }
                if (busy) Busy(24.dp)
            }
        }
    }
}

/** O mesmo passo a passo, numa janela. */
@Composable
fun UnlockSheet(hub: Hub, close: () -> Unit, connect: Boolean = false, stats: Boolean = false) = Glass(Modifier.width(860.dp)) {
    Column(Modifier.padding(30.dp), Arrangement.spacedBy(20.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Txt(if (stats) t("Liberar as estatísticas do vídeo") else t("Liberar tudo de uma vez"), Type.hero)
            Txt(t("Sem computador, em uns dois minutos. A conexão é da TV com ela mesma: nada sai do aparelho."), Type.text, Fg.c.muted)
        }
        Unlock(hub, connect, stats, close)
    }
}
