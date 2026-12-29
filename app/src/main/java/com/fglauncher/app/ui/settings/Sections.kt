package com.fglauncher.app.ui.settings

import androidx.compose.foundation.layout.fillMaxSize
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.fglauncher.app.BuildConfig
import com.fglauncher.app.Hub
import com.fglauncher.app.Place
import com.fglauncher.app.UiEvent
import com.fglauncher.app.core.AmbientKind
import com.fglauncher.app.core.skyWall
import com.fglauncher.app.core.CardShape
import com.fglauncher.app.core.Config
import com.fglauncher.app.core.HeroSize
import com.fglauncher.app.core.I18n
import com.fglauncher.app.core.LightMode
import com.fglauncher.app.core.Motion
import com.fglauncher.app.core.Store
import com.fglauncher.app.core.UpdateMode
import com.fglauncher.app.core.k
import com.fglauncher.app.core.t
import com.fglauncher.app.data.arranged
import com.fglauncher.app.data.detailOf
import com.fglauncher.app.data.nameOf
import com.fglauncher.app.files.FilesRepo
import com.fglauncher.app.remote.ListenActivity
import com.fglauncher.app.remote.SoundShare
import com.fglauncher.app.system.Actions
import com.fglauncher.app.system.Link
import com.fglauncher.app.system.Net
import com.fglauncher.app.system.Original
import com.fglauncher.app.system.Permissions
import com.fglauncher.app.system.Screensaver
import com.fglauncher.app.system.Sharpness
import com.fglauncher.app.system.Space
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Palette
import com.fglauncher.app.theme.Themes
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.CardFrame
import com.fglauncher.app.ui.ClockSheet
import com.fglauncher.app.ui.factoryShortcuts
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Icon
import com.fglauncher.app.ui.kit.Modals
import com.fglauncher.app.ui.kit.Txt
import com.fglauncher.app.ui.kit.confirm
import com.fglauncher.app.ui.kit.info
import com.fglauncher.app.ui.kit.pick
import com.fglauncher.app.ui.kit.pin
import com.fglauncher.app.ui.kit.rememberTouch
import com.fglauncher.app.ui.kit.type
import com.fglauncher.app.ui.kit.veil
import kotlinx.coroutines.launch

/**
 * O mapa dos ajustes. Cada linha resolve na hora quando o launcher tem licença; quando não tem, abre a tela original da TV
 * já no ponto certo. Assim ninguém precisa saber qual ajuste é "do launcher" e qual é "da TV".
 */
fun sections(hub: Hub, c: Config, m: Modals, refresh: () -> Unit): List<Section> {
    val tv = hub.tv
    val dev = hub.device
    val a = tv.access.value
    fun set(change: (Config) -> Config) = hub.store.edit(change)
    fun screen(vararg actions: String): () -> Unit = { if (actions.none { tv.open(Intent(it)) }) tv.openSettings() }

    /** Grava um ajuste da TV ou, sem licença, abre a tela original. */
    fun put(space: Space, key: String, value: String, vararg fallback: String) {
        hub.scope.launch { if (!tv.write(space, key, value)) { hub.toast(t("Abrindo a tela original deste ajuste")); screen(*fallback)() }; refresh() }
    }
    fun flag(space: Space, key: String, default: String = "0") = (tv.read(space, key) ?: default) != "0"
    fun toggle(title: String, detail: String?, glyph: com.fglauncher.app.ui.kit.Glyph, space: Space, key: String, default: String = "0", vararg fallback: String) =
        flag(space, key, default).let { on -> Item(title, detail, glyph, on = on) { put(space, key, if (on) "0" else "1", *fallback) } }

    return listOf(
        Section("aparencia", t("Aparência"), Ic.palette, t("{0} temas, cada um com versão clara e escura.", Themes.all.size), { ThemeGrid(hub) }, listOf(
            Item(t("Claro ou escuro"), glyph = Ic.sun, value = t(c.light.label)) { m.pick(t("Claro ou escuro"), LightMode.entries.map { it to t(it.label) }, c.light) { v -> set { it.copy(light = v) } } },
            Item(t("Intensidade do vidro"), if (c.glass == 0) t("Desligado. Aumente para deixar janelas e blocos de vidro") else t("Mais intensidade, mais transparência e mais curva nas bordas"), Ic.drop, slide = Range(c.glass, 0..100, 5) { v -> set { it.copy(glass = v) } }),
            *(if (c.glass > 0) arrayOf(Item(t("Desfoque do vidro"), t("Pouco desfoque deixa ver o que está atrás. Muito deixa fosco"), Ic.dropHalf, slide = Range(c.glassBlur, 0..100, 10) { v -> set { it.copy(glassBlur = v) } })) else emptyArray()),
            Item(t("Formato dos aplicativos"), glyph = Ic.apps, value = t(c.cardShape.label)) { m.pick(t("Formato dos aplicativos"), CardShape.entries.map { it to t(it.label) }, c.cardShape) { v -> set { it.copy(cardShape = v) } } },
            Item(t("Tamanho dos aplicativos"), glyph = Ic.frame, slide = Range(c.cardSize, 70..150, 10) { v -> set { it.copy(cardSize = v) } }),
            Item(t("Cantos"), glyph = Ic.square, slide = Range(c.corner, 0..34, 2, "") { v -> set { it.copy(corner = v) } }),
            Item(t("Nome embaixo do aplicativo"), glyph = Ic.textSize, on = c.showLabels) { set { it.copy(showLabels = !it.showLabels) } },
            Item(t("Fundo reflete o aplicativo em foco"), glyph = Ic.sparkle, on = c.tintFromApp) { set { it.copy(tintFromApp = !it.tintFromApp) } },
            Item(t("Brilho em volta do foco"), glyph = Ic.sparkle, on = c.focusGlow) { set { it.copy(focusGlow = !it.focusGlow) } },
            Item(t("Movimento"), t("\"Reduzida\" tira as animações, para TVs antigas ou por conforto"), Ic.waves, t(c.motion.label)) { m.pick(t("Movimento"), Motion.entries.map { it to t(it.label) }, c.motion) { v -> set { it.copy(motion = v) } } },
            Item(t("Tamanho do texto do launcher"), glyph = Ic.textSize, slide = Range(c.textScale, 85..130, 5) { v -> set { it.copy(textScale = v) } }),
            Item(t("Som ao navegar"), glyph = Ic.volumeLow, on = c.clickSound) { set { it.copy(clickSound = !it.clickSound) } },
        )),

        Section("inicio", t("Tela inicial"), Ic.house, t("O que aparece ao ligar a TV e em que ordem."), items = listOf(
            Item(t("Fileiras"), t("Ordem, nomes e o que fica à mostra"), Ic.layout, t("{0} à mostra", c.rows.count { it.visible })) { m.open { close -> RowsEditor(hub, close) } },
            Item(t("Continuar assistindo"), t("De quais aplicativos, e o que o launcher lembra"), Ic.play) { m.open { close -> com.fglauncher.app.ui.WatchSheet(hub, close) } },
            Item(t("Câmeras na tela inicial"), t("Nos favoritos, com a prévia ao vivo ou a última imagem"), Ic.camera, c.favorites.count { c.cameraOf(it) != null }.let { if (it == 0) null else "$it" }) { m.open { close -> com.fglauncher.app.ui.HomeCameras(hub, close) } },
            Item(t("Ferramentas na tela inicial"), t("Ferramentas e jogos junto dos aplicativos favoritos"), Ic.wrench, c.favorites.count { it.startsWith(Config.TOOL) }.let { if (it == 0) null else "$it" }) { m.open { close -> com.fglauncher.app.ui.tools.HomeTools(hub, close) } },
            Item(t("Botões do alto"), t("Ponha, tire e mude de lugar. Na tela inicial, é só segurar OK num deles"), Ic.dots, "${c.bar.size}") { com.fglauncher.app.ui.barEditing.value = true; hub.events.tryEmit(UiEvent.Open(Place.HOME)) },
            Item(t("Relógio"), glyph = Ic.clock, value = t(c.clock.label)) { m.open { close -> ClockSheet(hub, close) } },
            Item(t("Tamanho do relógio"), glyph = Ic.textSize, slide = Range(c.clockSize, 60..140, 10) { v -> set { it.copy(clockSize = v) } }),
            Item(t("Altura do topo"), t("Baixo deixa mais fileiras à vista"), Ic.up, t(c.hero.label)) { m.pick(t("Altura do topo"), HeroSize.entries.map { it to t(it.label) }, c.hero) { v -> set { it.copy(hero = v) } } },
            Item(t("Relógio de 24 horas"), glyph = Ic.clock, on = c.clock24) { set { it.copy(clock24 = !it.clock24) } },
            Item(t("Mostrar a data"), glyph = Ic.calendar, on = c.showDate) { set { it.copy(showDate = !it.showDate) } },
            Item(t("Saudação"), if (c.greeting) c.owner.ifBlank { null } else t("Bom dia, boa tarde e boa noite"), Ic.hand, on = c.greeting) { if (c.greeting) set { it.copy(greeting = false) } else m.type(t("Como quer ser chamado?"), c.owner, t("Pode ficar em branco")) { v -> set { it.copy(greeting = true, owner = v) } } },
            Item(t("Cidade do clima"), glyph = Ic.cloudSun, value = c.city.ifBlank { t("Escolher") }) { askCity(hub, m) },
            Item(t("Modo calmo"), t("Depois de um tempo parada, a tela vira um vídeo aéreo ou um quadro"), Ic.moonStars, if (c.calmAfter == 0) t("Desligado") else t("{0} min", c.calmAfter)) { m.pick(t("Entrar no modo calmo depois de"), listOf(1, 2, 3, 5, 10, 20).map { it to t("{0} min", it) } + (0 to t("Nunca")), c.calmAfter) { v -> set { it.copy(calmAfter = v) } } },
            Item(t("Ao ligar a TV, abrir"), glyph = Ic.power, value = if (c.startApp.isEmpty()) t("Tela inicial") else Actions.info(hub, c.startApp).title) { m.open { close -> com.fglauncher.app.ui.ActionPicker(hub, close, without = { com.fglauncher.app.core.Power.cuts(it, c.macros) }) { v ->
                if (com.fglauncher.app.core.Power.cuts(v, hub.store.now.macros)) hub.toast(t("Isto desligaria ou reiniciaria a TV toda vez que ela ligasse. Escolha outra coisa."))
                else set { it.copy(startApp = if (v == "home" || v == "none") "" else v) }
            } } },
            Item(t("Sugerir os favoritos de novo"), glyph = Ic.magic) { set { it.copy(favorites = hub.apps.suggested() + it.favorites.filter { f -> f.startsWith(Config.CAM) || f.startsWith(Config.TOOL) }) }; hub.toast(t("Favoritos refeitos")) },
        )),

        Section("papel", t("Papel de parede"), Ic.image, t("Fotografias, fundos do tema e vídeos aéreos."), items = listOf(
            Item(t("Escolher o papel de parede"), t(c.ambient.label), Ic.image) { hub.events.tryEmit(UiEvent.Open(Place.AMBIENT)) },
            Item(t("Fundo em movimento"), t("O desenho do tema se move devagar, e se desliga se a TV não o mostrar fluido"), Ic.waves, on = if (c.skyWall) c.skyMoves else c.wallMoves, needs = c.ambient == AmbientKind.LIVING && c.motion != Motion.REDUCED) { set { if (it.skyWall) it.copy(skyMoves = !it.skyMoves) else it.copy(wallMoves = !it.wallMoves) }; if (if (c.skyWall) !c.skyMoves else !c.wallMoves) hub.toast(t("Volte à tela inicial para ver")) },
            Item(t("Véu sobre a imagem"), t("Mais véu, mais fácil de ler"), Ic.dropHalf, slide = Range(c.veil, 0..90, 5) { v -> set { it.copy(veil = v) } }),
            Item(t("No modo calmo, mostrar"), glyph = Ic.film, value = t(c.calmStyle.label)) { m.pick(t("No modo calmo, mostrar"), listOf(AmbientKind.AERIAL, AmbientKind.PHOTO, AmbientKind.LIVING).map { it to t(it.label) }, c.calmStyle) { v -> set { it.copy(calmStyle = v) } } },
            Item(t("Moldura de galeria"), t("No modo calmo, a foto aparece inteira, como um quadro na parede"), Ic.frame, on = c.artFrame) { set { it.copy(artFrame = !it.artFrame, calmStyle = if (!it.artFrame) AmbientKind.PHOTO else it.calmStyle) } },
            Item(t("Ver o modo calmo agora"), glyph = Ic.play) { hub.events.tryEmit(UiEvent.Calm) },
            Item(t("No lugar da proteção de tela da TV"), t("A galeria de arte e as fotos da TV não entram por cima dos seus vídeos, nem com outro aplicativo aberto"), Ic.monitorPlay, on = c.calmOver && c.calmAfter > 0) {
                val on = !(c.calmOver && c.calmAfter > 0)
                set { it.copy(calmOver = on, calmAfter = if (on && it.calmAfter == 0) 3 else it.calmAfter) }
                hub.scope.launch {
                    val key = "screensaver_components"
                    // Com o assistente, o launcher toma o lugar na hora, sem mexer em nada da TV. Sem ele, só ficando no ajuste dela.
                    if (on && !tv.access.value.helper) {
                        val me = ComponentName(hub.app, Screensaver::class.java).flattenToString()
                        if (tv.write(Space.SECURE, key, me) && tv.write(Space.SECURE, "screensaver_enabled", "1")) hub.toast(t("Pronto. Esta é a nova proteção de tela."))
                        else hub.toast(t("Por cima de outros aplicativos, precisa do assistente do controle ligado."))
                    } else if (!on) { tv.restore(Space.SECURE, key); tv.restore(Space.SECURE, "screensaver_enabled") }
                }
            },
        )),

        Section("controle", t("Controle e botões"), Ic.keyboard, t("Dê a cada botão do controle a função que você quiser, em qualquer aplicativo."), items = listOfNotNull(
            if (BuildConfig.LEVE) Item(t("Assistente do controle"), t("Esta é a edição leve. O botão Início, o remapeamento e o painel por cima dos aplicativos estão na completa"), Ic.house) { m.info(t("Edição leve"), t("A edição completa instala por cima desta e mantém tudo o que você ajustou. Ela está no site do FG Launcher."), Ic.house) }
            else Item(t("Assistente do controle"), if (a.helper) t("Ligado") else t("Necessário para as opções abaixo. A TV mostra um aviso do Android: é normal"), Ic.house, on = a.helper) { switchHelper(hub, m) },
            if (a.secure) Item(t("Religar o assistente sozinho"), t("Algumas TVs o desligam a cada reinício"), Ic.undo, on = c.helperKeep) { set { it.copy(helperKeep = !it.helperKeep) } } else null,
            Item(t("Remapear botões"), t("Escolha o que cada botão abre com um toque, dois, três ou segurando"), Ic.swap, (com.fglauncher.app.core.Keymap.all(c).size + c.swaps.size).let { if (it == 0) null else "$it" }) { m.open { close -> ButtonsWindow(hub, close) } },
            Item(t("Painéis de cinco funções"), t("Uma em cada seta e uma no OK, por cima de qualquer aplicativo"), Ic.move, if (c.fives.isEmpty()) null else "${c.fives.size}") { m.open { close -> ButtonsWindow(hub, close, c.fives.firstOrNull()?.let { "f:" + it.id } ?: "five") } },
            Item(t("Macros"), t("Várias ações num toque só"), Ic.lightning, if (c.macros.isEmpty()) null else "${c.macros.size}") { m.open { close -> MacrosEditor(hub, close) } },
            Item(t("Blocos do painel rápido"), t("Mude de lugar, de tamanho, tire e ponha. Ele abre com o botão Menu"), Ic.sliders, "${c.panel.size}") { m.open { close -> Box(Modifier.fillMaxSize(), androidx.compose.ui.Alignment.CenterEnd) { com.fglauncher.app.ui.CentralPanel(hub, floating = false, onClose = close, arrange = true) } } },
            Item(t("Atalhos da tela inicial"), t("A fileira de cima"), Ic.lightning, "${c.shortcuts.size}") { m.open { close -> ListEditor(hub, close, t("Atalhos da tela inicial"), { it.shortcuts }) { conf, l -> conf.copy(shortcuts = l, shortcutsBelow = conf.shortcutsBelow - l.toSet()) } } },
            Item(t("Mais atalhos"), t("A fileira de baixo"), Ic.lightning, "${c.shortcutsBelow.size}") { m.open { close -> ListEditor(hub, close, t("Mais atalhos"), { it.shortcutsBelow }) { conf, l -> conf.copy(shortcutsBelow = l, shortcuts = conf.shortcuts - l.toSet()) } } },
            if (c.shortcuts != com.fglauncher.app.core.Config.defaultShortcuts || c.shortcutsBelow != com.fglauncher.app.core.Config.defaultBelow) Item(t("Atalhos de fábrica"), t("Volta às duas fileiras que vêm prontas"), Ic.undo) { m.factoryShortcuts(hub) } else null,
            Item(t("Botão Início abre o launcher"), t("Desligue para voltar à tela original sem desinstalar nada"), Ic.house, on = c.homeGuard) { set { it.copy(homeGuard = !it.homeGuard) } },
            Item(t("Botão de configurações rápidas"), t("Um toque abre o painel do launcher. Segurar abre o da TV"), Ic.sliders, on = c.quickKey) { set { it.copy(quickKey = !it.quickKey) } },
            Item(t("Mouse e ponteiro"), t("Mover um cursor na TV com o controle, o celular ou um mouse"), Ic.pointer) { openAt.value = "mouse" },
            Item(t("Tempo de segurar"), glyph = Ic.hourglass, slide = Range(c.longPressMs, 300..1000, 60, " ms") { v -> set { it.copy(longPressMs = v) } }),
            Item(t("Intervalo entre dois toques"), glyph = Ic.hourglass, slide = Range(c.doubleTapMs, 160..600, 40, " ms") { v -> set { it.copy(doubleTapMs = v) } }),
        )),

        Section("mouse", t("Mouse e ponteiro"), Ic.pointer, t("Alguns aplicativos e páginas só funcionam com um cursor. Há três jeitos de ter um na TV, e nenhum exige aparelho novo."), items = listOfNotNull(
            Item(t("Com o controle da TV"), if (BuildConfig.LEVE) t("Só na edição completa") else t("As setas movem, OK clica, canal + e - rolam a página e Voltar sai"), Ic.keyboard, t("Ligar agora")) { if (a.helper) Actions.run(hub, "pointer") else if (BuildConfig.LEVE) Actions.needHelper(hub) else m.open { close -> needPointer(hub, close) } },
            if (BuildConfig.LEVE) null else Item(t("Ligar o ponteiro por um botão do controle"), t("Escolha um botão, e ele aparece em qualquer aplicativo"), Ic.swap, com.fglauncher.app.core.Keymap.all(c).firstOrNull { b -> c.buttons.any { it.key == b.key && it.scan == b.scan && it.action == "pointer" } }?.let { com.fglauncher.app.system.Keys.nameOf(hub, it) }) { m.open { close -> ButtonsWindow(hub, close) } },
            Item(t("Velocidade do ponteiro"), t("Movido pelas setas do controle"), Ic.gauge, slide = Range(c.pointerSpeed, 40..240, 20) { v -> set { it.copy(pointerSpeed = v) } }),
            Item(t("Com o celular"), t("A tela do celular ou do tablet move o ponteiro da TV"), Ic.phone, t("Mostrar o código")) { Actions.run(hub, "trackpad") },
            Item(t("Com um mouse"), t("Ligue o receptor na entrada USB da TV ou pareie por Bluetooth. O cursor aparece sozinho ao mexer"), Ic.usb, com.fglauncher.app.desk.Devices.plugged(hub.app)) { if (com.fglauncher.app.desk.Devices.plugged(hub.app) == null) m.open { close -> BluetoothSheet(hub, close) } else hub.toast(t("O mouse está pronto. Mexa nele para o cursor aparecer.")) },
            Item(t("Velocidade do mouse"), t("Vale no modo desktop e nas telas do launcher"), Ic.gauge, slide = Range(c.mouseSpeed, 40..300, 20) { v -> set { it.copy(mouseSpeed = v) } }),
            Item(t("Oferecer o modo desktop ao ligar mouse ou teclado"), t("A pergunta aparece na tela inicial"), Ic.layout, on = c.desk.offer) { set { it.copy(desk = it.desk.copy(offer = !it.desk.offer)) } },
        )),

        Section("celular", t("Celular"), Ic.phone, t("Controle, teclado, envio de arquivos, avisos e som, sem depender de internet."), items = listOf(
            Item(t("Usar o celular"), t("Mostra o código para ler com a câmera"), Ic.qr) { hub.events.tryEmit(UiEvent.Open(Place.PHONE)) },
            Item(t("Câmera do FG Cine"), t("Veja na TV a imagem do celular enquanto você se grava"), Ic.record) { m.open { close -> com.fglauncher.app.ui.CineSheet(hub, close) } },
            Item(t("Notificações do celular na TV"), t("Com o aplicativo FG Ponte no Android"), Ic.bell, on = c.phoneNotices) { m.open { close -> PhoneNotices(hub, close) } },
            Item(t("Esconder o texto dos avisos do celular"), t("Mostra só o nome do aplicativo"), Ic.eyeOff, on = c.noticePrivate) { set { it.copy(noticePrivate = !it.noticePrivate) } },
            Item(t("Ouvir pelo celular"), t("O som sai no fone de cada pessoa e a TV fica muda"), Ic.headphones, on = SoundShare.active.value) { ListenActivity.toggle(hub.app); if (!SoundShare.active.value) hub.events.tryEmit(UiEvent.Open(Place.PHONE)) },
            Item(t("Colar sozinho o que eu copiar"), t("Com um campo vazio aberto na TV, o texto copiado no celular já entra nele"), Ic.clipboard, on = c.clipPaste) { set { it.copy(clipPaste = !it.clipPaste) } },
            Item(t("Trocar a chave de acesso"), t("Desconecta todos os celulares que já leram o código"), Ic.key) { hub.phone.newKey(); hub.toast(t("Chave trocada. Leia o código de novo.")) },
        )),

        Section("avisos", t("Avisos"), Ic.bell, t("Quem pode avisar, onde o aviso aparece e quando a TV fica quieta."), items = listOf(
            Item(t("Quem pode avisar"), t("Os aplicativos internos da TV vêm calados"), Ic.bell) { m.open { close -> com.fglauncher.app.ui.NoticeApps(hub, close) } },
            Item(t("Lugar do aviso na tela"), t("No automático, ele não cobre os botões do launcher"), Ic.frame, SPOTS.firstOrNull { it.first == c.noticeSpot }?.let { t(it.second) }) { m.pick(t("Lugar do aviso na tela"), SPOTS.map { it.first to t(it.second) }, c.noticeSpot) { v -> set { it.copy(noticeSpot = v) } } },
            Item(t("Tempo do aviso na tela"), glyph = Ic.hourglass, slide = Range(c.noticeSeconds, 3..20, 1, " s") { v -> set { it.copy(noticeSeconds = v) } }),
            Item(t("Não perturbe"), glyph = Ic.bellOff, value = if (c.quietFrom < 0) t("Desligado") else "${c.quietFrom}h - ${c.quietTo}h") { m.pick(t("Sem avisos na tela"), listOf(-1 to t("Desligado"), 20 to "20h - 7h", 22 to "22h - 7h", 23 to "23h - 8h"), c.quietFrom) { v -> set { it.copy(quietFrom = v, quietTo = when (v) { -1 -> -1; 23 -> 8; else -> 7 }) } } },
        )),

        Section("mesa", t("Modo desktop"), Ic.layout, t("A TV como um computador simples: janelas, navegador, textos e arquivos. Funciona com mouse, teclado, celular ou só com este controle."), items = listOf(
            Item(t("Abrir o modo desktop"), glyph = Ic.layout) { Actions.run(hub, "desktop") },
            Item(t("Celular como trackpad"), t("A tela do celular ou do tablet move o ponteiro da TV"), Ic.pointer) { Actions.run(hub, "trackpad") },
            Item(t("Mouse e ponteiro"), t("Mover um cursor na TV com o controle, o celular ou um mouse"), Ic.pointer) { openAt.value = "mouse" },
            Item(t("Oferecer ao ligar mouse ou teclado"), t("A pergunta aparece na tela inicial"), Ic.usb, on = c.desk.offer) { set { it.copy(desk = it.desk.copy(offer = !it.desk.offer)) } },
        )),

        Section("extras", t("Mais recursos"), Ic.sparkle, t("Ferramentas que costumam exigir um aplicativo para cada."), items = listOf(
            Item(t("Ferramentas"), t("Previsão do tempo, recados, timer, treino, conversor e outras"), Ic.wrench) { Actions.run(hub, "tools") },
            Item(t("Jogos"), t("Voo do tucano, 2048, Feira de frutas e outros, sem internet"), Ic.game) { Actions.run(hub, "games") },
            Item(t("Câmeras de segurança"), t("Veja as câmeras da casa na TV"), Ic.camera, if (c.cameras.isEmpty()) null else "${c.cameras.size}") { Actions.run(hub, "cameras") },
            Item(t("Arquivos e pendrive"), t("Fotos, vídeos, músicas e pastas"), Ic.folder) { Actions.run(hub, "files") },
            Item(t("O que está tocando"), t("Spotify, Deezer e outros, em tela cheia"), Ic.music) { Actions.run(hub, "player") },
            Item(t("Canais"), t("Toca a sua lista M3U"), Ic.tv, if (c.playlists.isEmpty()) null else "${c.playlists.size}") { Actions.run(hub, "channels") },
            Item(t("Medir a internet"), glyph = Ic.gauge) { hub.events.tryEmit(UiEvent.Open(Place.SPEED)) },
            Item(t("Medir a fluidez"), t("O launcher passeia pelas telas e conta os quadros que se perdem nesta TV"), Ic.gauge, com.fglauncher.app.system.Rhythm.last?.let { t("{0}% perdidos", com.fglauncher.app.core.tenth(it.missing)) }) { m.open { close -> PaceSheet(hub, close) } },
            Item(t("Teste de tela"), t("Cores lisas e grades para achar defeitos no painel"), Ic.tv) { m.open { close -> ScreenTest(close) } },
        )),

        Section("rede", t("Rede"), Ic.wifi, hub.net.now.value.let { n -> if (n.link == Link.NONE) t("A TV está sem rede.") else t("Conectada por {0}. IP {1}.", n.label, veil(n.ip, c.hideAddresses)) }, items = listOf(
            Item(t("Redes Wi-Fi"), glyph = Ic.wifi, value = if (hub.net.now.value.link == Link.WIFI) hub.net.now.value.name else null, needs = dev.wifi) { if (a.hasShell && Build.VERSION.SDK_INT >= 30) m.open { close -> WifiSheet(hub, close) } else screen(Settings.ACTION_WIFI_SETTINGS, Settings.ACTION_WIRELESS_SETTINGS)() },
            Item(t("Bloquear anúncios pela rede"), t("Troca o DNS da TV por um que filtra propaganda e rastreadores"), Ic.shield, hub.net.privateDns().let { d -> Net.presets.firstOrNull { it.host == d }?.label ?: if (d == "auto" || d == "off") t("Desligado") else d }) { m.open { close -> DnsSheet(hub, close, refresh) } },
            Item(t("Medir a internet"), glyph = Ic.gauge) { hub.events.tryEmit(UiEvent.Open(Place.SPEED)) },
            Item(t("Detalhes da conexão"), glyph = Ic.info) { m.open { close -> NetDetails(hub, close) } },
            Item(t("Ajustes originais de rede"), glyph = Ic.wrench, needs = dev.opens(Settings.ACTION_WIFI_SETTINGS, Settings.ACTION_WIRELESS_SETTINGS), run = screen(Settings.ACTION_WIFI_SETTINGS, Settings.ACTION_WIRELESS_SETTINGS)),
        )),

        Section("bluetooth", t("Bluetooth"), Ic.bluetooth, t("Fones, caixas de som, controles de jogo e teclados."), items = listOf(
            Item(t("Dispositivos"), t("Parear, conectar e esquecer"), Ic.bluetooth, needs = dev.bluetooth) { m.open { close -> BluetoothSheet(hub, close) } },
            Item(t("Ajustes originais de Bluetooth"), glyph = Ic.wrench, needs = dev.bluetooth && dev.opens("com.google.android.intent.action.CONNECT_INPUT", Settings.ACTION_BLUETOOTH_SETTINGS), run = screen("com.google.android.intent.action.CONNECT_INPUT", Settings.ACTION_BLUETOOTH_SETTINGS)),
        )),

        Section("imagem", t("Imagem e som"), Ic.tv, t("Os ajustes de imagem mudam de fabricante para fabricante. Ensine os da sua TV uma vez, e eles viram botões."), items = buildList {
            c.learned.forEach { l -> add(Item(l.title, l.options.joinToString(", ") { it.label }, Ic.faders) { m.open { close -> LearnedSheet(hub, l, close) } }) }
            add(Item(t("Aprender um ajuste da TV"), t("Modo de imagem, luz de fundo, som... você muda uma vez, o launcher aprende"), Ic.graduation) { m.open { close -> LearnSheet(hub, close) } })
            add(Item(t("Ajustes originais de imagem"), t("Modos de imagem, contraste e luz de fundo da sua TV"), Ic.monitorPlay, needs = dev.picture) { hub.scope.launch { Original.show(hub, Original.Menu.PICTURE) } })
            add(Item(t("Ajustes originais de som"), t("Modos de som, graves, agudos e surround da sua TV"), Ic.sound, needs = dev.sound) { hub.scope.launch { Original.show(hub, Original.Menu.SOUND) } })
            add(Item(t("Abriu a tela de som errada?"), t("Mostre a certa uma vez, e o launcher guarda"), Ic.pencil, needs = !dev.box) { m.open { close -> com.fglauncher.app.ui.OriginalSheet(hub, Original.Menu.SOUND, close) } })
            add(Item(t("Estatísticas do vídeo"), t("Resolução, quadros, HDR, som e tela do que está passando"), Ic.chart) { m.open { close -> com.fglauncher.app.ui.StatsSheet(hub, close) } })
            add(Item(t("Luz quente"), t("Menos azul na imagem, para a noite"), Ic.sunrise, slide = Range(c.warmth, 0..100, 5) { v -> set { it.copy(warmth = v) }; if (!a.helper) Actions.needHelper(hub) }))
            add(Item(t("Luz quente só à noite"), t("Começa às 18h e some até as 7h"), Ic.moon, on = c.warmAuto) { set { it.copy(warmAuto = !it.warmAuto) } })
            add(Item(t("Escurecer a imagem"), t("Além do mínimo que a TV permite"), Ic.moonStars, slide = Range(c.dim, 0..90, 5) { v -> set { it.copy(dim = v) }; if (!a.helper) Actions.needHelper(hub) }))
            add(toggle(t("Legendas do sistema"), null, Ic.captions, Space.SECURE, "accessibility_captioning_enabled", "0", Settings.ACTION_CAPTIONING_SETTINGS))
            if (Build.VERSION.SDK_INT >= 31) add(Item(t("Casar a taxa de quadros"), t("Filmes a 24 quadros ficam mais naturais"), Ic.film, on = (tv.read(Space.SECURE, "match_content_frame_rate") ?: "1") != "0") { put(Space.SECURE, "match_content_frame_rate", if ((tv.read(Space.SECURE, "match_content_frame_rate") ?: "1") != "0") "0" else "1", Settings.ACTION_DISPLAY_SETTINGS) })
            add(toggle(t("Sons do sistema"), t("O clique ao navegar, em toda a TV"), Ic.volumeLow, Space.SYSTEM, "sound_effects_enabled", "1", Settings.ACTION_SOUND_SETTINGS))
        }),

        Section("entradas", t("Entradas e HDMI"), Ic.input, t("Aparelhos ligados à TV por cabo."), items = buildList {
            c.arranged(hub.apps.inputs.value).forEach { i ->
                if (i.id in c.inputsHidden) add(Item(c.nameOf(i), t("Escondida. Aperte OK para mostrar de novo"), Ic.eyeOff) { set { it.copy(inputsHidden = it.inputsHidden - i.id) }; hub.toast(t("{0} voltou para as entradas", c.nameOf(i))) })
                else add(Item(c.nameOf(i), c.detailOf(i), if (i.hdmi) Ic.input else Ic.tv) { Actions.run(hub, "input:" + i.id) })
            }
            if (dev.cec) {
                add(toggle(t("Controlar aparelhos HDMI juntos"), t("Um controle só para a TV e o que está ligado nela (CEC)"), Ic.link, Space.GLOBAL, "hdmi_control_enabled", "1", "android.settings.HDMI_CEC_SETTINGS"))
                add(toggle(t("Desligar os aparelhos junto com a TV"), null, Ic.power, Space.GLOBAL, "hdmi_control_auto_device_off_enabled", "1", "android.settings.HDMI_CEC_SETTINGS"))
                add(toggle(t("Ligar a TV quando um aparelho ligar"), null, Ic.lightning, Space.GLOBAL, "hdmi_control_auto_wakeup_enabled", "1", "android.settings.HDMI_CEC_SETTINGS"))
            }
        }),

        Section("aplicativos", t("Aplicativos"), Ic.apps, t("Segure OK sobre qualquer aplicativo para ver tudo o que dá para fazer com ele."), items = listOf(
            Item(t("Todos os aplicativos"), glyph = Ic.grid, value = "${hub.apps.all.value.size}") { hub.events.tryEmit(UiEvent.Open(Place.APPS)) },
            Item(t("Tempo de tela"), t("Quanto cada aplicativo foi usado"), Ic.gauge) { if (a.usage) m.open { close -> ScreenTime(hub, close) } else { hub.toast(t("Libere o \"Tempo de uso\" para o FG Launcher")); screen(Settings.ACTION_USAGE_ACCESS_SETTINGS)() } },
            Item(t("Liberar memória"), hub.apps.memory().let { (f, tt) -> t("{0} MB livres de {1}", f, tt) }, Ic.broom) { Actions.run(hub, "clean"); refresh() },
            Item(t("Instalar um aplicativo por arquivo"), t("Envie o APK pelo celular ou abra-o no pendrive"), Ic.box) { hub.events.tryEmit(UiEvent.Open(Place.PHONE)) },
            Item(t("Gerenciador original"), glyph = Ic.wrench, needs = dev.opens(Settings.ACTION_APPLICATION_SETTINGS, Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS), run = screen(Settings.ACTION_APPLICATION_SETTINGS, Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS)),
        )),

        Section("energia", t("Energia e horários"), Ic.power, t("Dormir com a TV ligada sem se preocupar."), items = listOf(
            Item(t("Adormecer"), t("No último minuto o som baixa e a tela escurece aos poucos"), Ic.moonStars, hub.sleep.minutesLeft?.let { t("{0} min", it) } ?: t("Desligado")) { m.pick(t("Desligar a TV daqui a"), listOf(15, 30, 45, 60, 90, 120).map { it to t("{0} minutos", it) } + (0 to t("Desligado")), 0) { v -> hub.sleep.start(v); refresh() } },
            Item(t("Apagar a tela sem uso"), glyph = Ic.hourglass, value = tv.read(Space.SYSTEM, Settings.System.SCREEN_OFF_TIMEOUT)?.toLongOrNull()?.let { if (it > 86_000_000L) t("Nunca") else t("{0} min", it / 60_000) }) { m.pick<Int>(t("Apagar a tela sem uso"), listOf(5, 10, 15, 30, 60, 120, 240).map { it * 60_000 to t("{0} min", it) } + (Int.MAX_VALUE to t("Nunca")), null) { v -> put(Space.SYSTEM, Settings.System.SCREEN_OFF_TIMEOUT, "$v", "android.settings.DREAM_SETTINGS", Settings.ACTION_DISPLAY_SETTINGS) } },
            Item(t("Não desligar com música tocando"), t("A TV acha que ninguém está usando e desliga no meio da música"), Ic.music, on = c.musicAwake) { set { it.copy(musicAwake = !it.musicAwake) } },
            Item(t("Com os vídeos na tela, desligar depois de"), t("Sem música e sem ninguém mexer no controle"), Ic.moonStars, if (c.calmHours == 0) t("Nunca") else t("{0} h", c.calmHours)) { m.pick(t("Com os vídeos na tela, desligar depois de"), listOf(1, 2, 4, 8, 12).map { it to t("{0} h", it) } + (0 to t("Nunca")), c.calmHours) { v -> set { it.copy(calmHours = v) } } },
            Item(t("Desligar a tela agora"), glyph = Ic.power) { Actions.run(hub, "off") },
            Item(t("Reiniciar a TV"), glyph = Ic.refresh) { m.confirm(t("Reiniciar a TV?"), t("Leva cerca de um minuto."), t("Reiniciar")) { Actions.run(hub, "reboot") } },
            Item(t("Ajustes originais de energia"), glyph = Ic.wrench, needs = dev.opens("android.settings.ENERGY_MODES_SETTINGS", Settings.ACTION_BATTERY_SAVER_SETTINGS, "android.settings.DREAM_SETTINGS"), run = screen("android.settings.ENERGY_MODES_SETTINGS", Settings.ACTION_BATTERY_SAVER_SETTINGS, "android.settings.DREAM_SETTINGS")),
        )),

        Section("privacidade", t("Privacidade e código"), Ic.lock, t("O launcher não coleta dados, não tem anúncios e não usa conta."), items = buildList {
            if (c.pinHash.isEmpty()) add(Item(t("Criar um código"), t("Quatro números, para trancar aplicativos e ajustes"), Ic.lock) { m.pin(t("Crie um código de quatro números"), null) { p -> set { it.copy(pinHash = Store.hash(p)) }; hub.toast(t("Código criado")) } })
            else {
                add(Item(t("Mudar o código"), glyph = Ic.lock) { m.pin(t("Digite o código atual"), c.pinHash) { m.pin(t("Agora o novo código"), null) { p -> set { it.copy(pinHash = Store.hash(p)) }; hub.toast(t("Código trocado")) } } })
                add(Item(t("Pedir código para abrir os ajustes"), glyph = Ic.gear, on = c.lockSettings) { m.pin(t("Digite o código"), c.pinHash) { set { it.copy(lockSettings = !it.lockSettings) } } })
                add(Item(t("Remover o código"), glyph = Ic.lockOpen) { m.pin(t("Digite o código"), c.pinHash) { set { it.copy(pinHash = "", locked = emptySet(), lockSettings = false) } } })
            }
            add(Item(t("Aplicativos trancados"), t("Tranque pelo menu do aplicativo, segurando OK"), Ic.key, "${c.locked.size}"))
            add(Item(t("Esconder endereços"), t("IP da TV, das câmeras e do celular, para quem mostra ou grava a tela. O olho revela quando você precisar"), Ic.eyeOff, listOf(t("Desligado"), t("Só o texto"), t("Texto e códigos QR"))[c.hideAddresses.coerceIn(0, 2)]) {
                m.pick(t("Esconder endereços"), listOf(1 to t("Só o texto"), 2 to t("Texto e códigos QR"), 0 to t("Desligado")), c.hideAddresses, mapOf(2 to t("O código QR do celular também leva o endereço dentro dele"))) { v -> set { it.copy(hideAddresses = v) } }
            })
            add(Item(t("Permissões do launcher"), t("O que foi liberado e para que serve"), Ic.checkCircle, Permissions.list(hub).let { l -> "${l.count { it.granted }}/${l.size}" }) { m.open { close -> DisposableEffect(Unit) { onDispose { refresh() } }; PermissionsSheet(hub, close) } })
            add(Item(t("Apagar o histórico de uso"), t("É o que alimenta \"Continuar assistindo\", \"Abertos recentemente\" e \"Mais usados neste horário\""), Ic.trash) { set { it.copy(uses = emptyMap()) }; hub.watch.forget(); hub.toast(t("Histórico apagado")) })
            add(Item(t("Privacidade da TV"), glyph = Ic.wrench, needs = dev.opens(Settings.ACTION_PRIVACY_SETTINGS, Settings.ACTION_SECURITY_SETTINGS), run = screen(Settings.ACTION_PRIVACY_SETTINGS, Settings.ACTION_SECURITY_SETTINGS)))
        }),

        Section("acesso", t("Acessibilidade"), Ic.person, t("Para enxergar, ouvir e usar melhor."), items = listOfNotNull(
            Item(t("Tamanho do texto em toda a TV"), glyph = Ic.textSize, value = tv.read(Space.SYSTEM, "font_scale")?.toFloatOrNull()?.let { "${(it * 100).toInt()}%" }) { m.pick(t("Tamanho do texto em toda a TV"), listOf("0.85", "1.0", "1.15", "1.3").map { it to "${(it.toFloat() * 100).toInt()}%" }, tv.read(Space.SYSTEM, "font_scale")) { v -> put(Space.SYSTEM, "font_scale", v, Settings.ACTION_ACCESSIBILITY_SETTINGS) } },
            Item(t("Ampliar a tela"), if (BuildConfig.LEVE) t("Só na edição completa") else t("Aumenta a imagem em qualquer aplicativo. As setas movem, OK muda o tamanho, e Voltar deixa usar a TV ampliada"), Ic.zoomIn, com.fglauncher.app.system.HelperService.instance?.zoom?.takeIf { it.on }?.let { com.fglauncher.app.ui.times(it.size) } ?: t("Ligar agora")) { if (a.helper) Actions.run(hub, "zoom") else if (BuildConfig.LEVE) Actions.needHelper(hub) else m.open { close -> needZoom(hub, close) } },
            if (BuildConfig.LEVE) null else Item(t("Ampliar por um botão do controle"), t("Escolha um botão, e ele amplia em qualquer aplicativo"), Ic.swap, com.fglauncher.app.core.Keymap.all(c).firstOrNull { b -> c.buttons.any { it.key == b.key && it.scan == b.scan && it.action == "zoom" } }?.let { com.fglauncher.app.system.Keys.nameOf(hub, it) }) { m.open { close -> ButtonsWindow(hub, close) } },
            if (BuildConfig.LEVE) null else Item(t("A imagem acompanha o item em foco"), t("Com a tela ampliada, ela anda junto quando você anda pelos itens. Nem todo aplicativo conta onde está o foco"), Ic.zoomIn, on = c.zoomFollow) { set { it.copy(zoomFollow = !it.zoomFollow) } },
            toggle(t("Texto de alto contraste"), null, Ic.textSize, Space.SECURE, "high_text_contrast_enabled", "0", Settings.ACTION_ACCESSIBILITY_SETTINGS),
            toggle(t("Legendas"), null, Ic.captions, Space.SECURE, "accessibility_captioning_enabled", "0", Settings.ACTION_CAPTIONING_SETTINGS),
            Item(t("Corrigir as cores"), t("Para daltonismo"), Ic.palette) { m.pick<String>(t("Corrigir as cores"), listOf("-1" to t("Desligado"), "12" to t("Dificuldade com o verde"), "11" to t("Dificuldade com o vermelho"), "13" to t("Dificuldade com o azul")), null) { v -> if (v != "-1") put(Space.SECURE, "accessibility_display_daltonizer", v, Settings.ACTION_ACCESSIBILITY_SETTINGS); put(Space.SECURE, "accessibility_display_daltonizer_enabled", if (v == "-1") "0" else "1", Settings.ACTION_ACCESSIBILITY_SETTINGS) } },
            Item(t("Leitor de tela e outros"), glyph = Ic.wrench, needs = dev.opens(Settings.ACTION_ACCESSIBILITY_SETTINGS), run = screen(Settings.ACTION_ACCESSIBILITY_SETTINGS)),
        )),

        Section("idioma", t("Idioma e hora"), Ic.translate, t("O idioma muda na hora, só no launcher."), items = listOf(
            Item(t("Idioma do launcher"), glyph = Ic.translate, value = I18n.current.name) { m.pick(t("Idioma do launcher"), listOf("" to t("O mesmo da TV")) + I18n.available(hub.app).map { it.tag to it.name }, c.language) { v -> set { it.copy(language = v) }; I18n.load(hub.app, v) } },
            Item(t("Cidade do clima"), glyph = Ic.cloudSun, value = c.city.ifBlank { t("Escolher") }) { askCity(hub, m) },
            Item(t("Idioma da TV"), glyph = Ic.wrench, needs = dev.opens(Settings.ACTION_LOCALE_SETTINGS), run = screen(Settings.ACTION_LOCALE_SETTINGS)),
            Item(t("Data e hora da TV"), glyph = Ic.calendar, needs = dev.opens(Settings.ACTION_DATE_SETTINGS), run = screen(Settings.ACTION_DATE_SETTINGS)),
        )),

        Section("versao", t("Atualizações"), Ic.download, if (com.fglauncher.app.core.Releases.trial(BuildConfig.VERSION_CODE)) t("Esta é uma versão de teste da {0}, a de número {1}. Quando a final sair, o aviso aparece aqui, com o mesmo nome.", BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE) else t("Esta é a versão {0}. As configurações continuam iguais quando uma nova entra.", BuildConfig.VERSION_NAME), items = listOf(
            Item(t("Verificar atualizações"), hub.updater.checkedAt.let { at -> if (at <= 0) null else t("Última verificação: {0}", java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT, I18n.locale).format(java.util.Date(at))) }, Ic.refresh, hub.updater.state.value.about?.let { t("Há a {0}", it.name) }) { if (hub.updater.state.value.about == null) hub.updater.ask(); m.open { close -> com.fglauncher.app.ui.UpdateSheet(hub, close) } },
            Item(t("Quando houver uma versão nova"), if (c.updates == UpdateMode.AUTO && Build.VERSION.SDK_INT < 31) t("Nesta TV, o Android sempre pede um OK") else null, Ic.bell, t(c.updates.label)) { m.pick(t("Quando houver uma versão nova"), UpdateMode.entries.map { it to t(it.label) }, c.updates, mapOf(UpdateMode.NOTICE to t("Um botão discreto no alto da tela inicial"), UpdateMode.AUTO to t("Só com a TV parada, nunca no meio de um filme"))) { v -> set { it.copy(updates = v) } } },
            Item(t("O que mudou nesta versão"), glyph = Ic.sparkle) { m.open { close -> com.fglauncher.app.ui.NewsSheet(hub, close) } },
            Item(t("Cópias das configurações"), t("Feitas sozinhas antes de cada versão nova"), Ic.undo, com.fglauncher.app.system.Upgrade.copies(hub.app).size.let { if (it == 0) null else "$it" }) { m.open { close -> com.fglauncher.app.ui.CopiesSheet(hub, close) } },
        )),

        Section("sistema", t("Sistema"), Ic.info, "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}", items = listOf(
            Item(t("Armazenamento"), glyph = Ic.storage, value = runCatching { android.os.StatFs(hub.app.filesDir.path).let { s -> t("{0} livres de {1}", FilesRepo.size(s.availableBytes), FilesRepo.size(s.totalBytes)) } }.getOrNull(), needs = dev.opens(Settings.ACTION_INTERNAL_STORAGE_SETTINGS), run = screen(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)),
            Item(t("Todos os ajustes originais"), glyph = Ic.wrench) { tv.openSettings() },
            Item(t("Atualização da TV"), glyph = Ic.download, needs = dev.opens("android.settings.SYSTEM_UPDATE_SETTINGS", Settings.ACTION_DEVICE_INFO_SETTINGS), run = screen("android.settings.SYSTEM_UPDATE_SETTINGS", Settings.ACTION_DEVICE_INFO_SETTINGS)),
            Item(t("Sobre a TV"), glyph = Ic.info, needs = dev.opens(Settings.ACTION_DEVICE_INFO_SETTINGS), run = screen(Settings.ACTION_DEVICE_INFO_SETTINGS)),
            Item(t("Copiar ou restaurar as configurações"), t("Pelo celular, em Enviar"), Ic.upload) { hub.events.tryEmit(UiEvent.Open(Place.PHONE)) },
            Item(t("Desfazer tudo o que mudei na TV"), if (c.undo.isEmpty()) t("O launcher não alterou nenhum ajuste da TV") else t("{0} ajustes voltam ao valor original", c.undo.size), Ic.undo) {
                if (c.undo.isEmpty()) hub.toast(t("Não há nada para desfazer")) else m.confirm(t("Desfazer tudo?"), t("Os ajustes da TV que você mudou por aqui voltam a ser como eram. O visual do launcher não muda."), t("Desfazer")) { hub.scope.launch { val (ok, bad) = tv.undoAll(); hub.toast(if (bad == 0) t("{0} ajustes restaurados", ok) else t("{0} restaurados; {1} a TV não deixou mudar", ok, bad)); refresh() } }
            },
            Item(t("Voltar o launcher ao padrão de fábrica"), t("Apaga temas, fileiras, câmeras, listas e recados"), Ic.refresh) { m.confirm(t("Voltar ao padrão?"), t("Tudo o que você personalizou no launcher se perde, com os recados e as datas das ferramentas. Os aplicativos não são tocados."), t("Voltar ao padrão"), danger = true) { hub.store.flush(); com.fglauncher.app.system.Upgrade.save(hub.app); com.fglauncher.app.tools.Drawer.run { open(hub.app); clear() }; set { Config(undo = it.undo) } } },
            Item(t("Desinstalar o FG Launcher"), t("Antes, devolve à TV os ajustes originais"), Ic.trash) { m.confirm(t("Desinstalar?"), t("Os ajustes da TV voltam a ser como eram e a tela inicial original reaparece sozinha."), t("Desinstalar"), danger = true) { hub.scope.launch { tv.undoAll(); hub.store.flush(); hub.apps.uninstall(hub.app.packageName) } } },
        )),

        Section("avancado", t("Avançado"), Ic.terminal, t("Opcional. Nada do que você viu até aqui depende disto."), items = buildList {
            val screen = hub.app.resources.displayMetrics.widthPixels
            if (screen > 2100) add(Item(t("Nitidez da interface"), t("Desenhar em menos pontos deixa tudo mais rápido. A TV amplia"), Ic.monitorPlay, if (c.sharpness == 0) t("Automática") else "${c.sharpness} x ${c.sharpness * 9 / 16}") {
                m.pick(t("Nitidez da interface"), listOf(0 to t("Automática"), 1920 to "1920 x 1080", 2560 to "2560 x 1440", screen to "$screen x ${screen * 9 / 16}"), c.sharpness, mapOf(0 to t("O launcher mede a placa de vídeo e escolhe"))) { v -> set { it.copy(sharpness = v) } }
            })
            val rates = com.fglauncher.app.MainActivity.current?.let(Sharpness::rates).orEmpty()
            if (rates.size > 1) add(Item(t("Taxa da tela"), t("Mais quadros por segundo, se a TV aceitar"), Ic.lightning, if (c.rate == 0) t("Automática") else "${c.rate} Hz") {
                m.pick(t("Taxa da tela"), listOf(0 to t("Automática")) + rates.map { it to "$it Hz" }, c.rate) { v -> val before = c.rate; set { it.copy(rate = v) }; if (v != before && v != 0) m.open { close -> KeepRate(close) { set { it.copy(rate = before) } } } }
            })
            add(Item(t("Conexão avançada"), t("Para quem já usa as opções do desenvolvedor. Libera a troca de Wi-Fi e outros comandos aqui dentro"), Ic.terminal, if (a.hasShell) t("Ligada") else t("Desligada")) { m.open { close -> AdvancedSheet(hub, close) } })
            if (tv.debugging) add(Item(t("Desligar a depuração"), t("Está ligada na TV. As permissões do launcher continuam valendo sem ela"), Ic.shield) { if (tv.stopDebugging()) hub.toast(t("Depuração desligada. As permissões continuam valendo.")) else screen(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)(); refresh() })
            if (a.hasShell) add(Item(t("Desligar a conexão avançada"), glyph = Ic.x) { tv.disconnect(); java.io.File(hub.app.filesDir, "chave-depuracao").delete(); refresh() })
            add(Item(t("Opções do desenvolvedor"), glyph = Ic.wrench, needs = dev.opens(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS), run = screen(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)))
            add(Item(t("Último erro do launcher"), t("Útil para relatar um problema no GitHub"), Ic.warning) { m.info(t("Último erro"), java.io.File(hub.app.filesDir, "ultima-queda.txt").takeIf { it.exists() }?.readText()?.lines()?.take(9)?.joinToString("\n") ?: t("Nenhum erro registrado."), Ic.warning) })
        }),

        Section("sobre", t("Sobre e apoiar"), Ic.coffee, t("FG Launcher {0}. Gratuito, sem anúncios e de código aberto.", BuildConfig.VERSION_NAME), { SupportCard(hub) }, listOf(
            Item(t("Novidades e código-fonte"), "github.com/maisumfernando/fg-launcher", Ic.github) { tv.open(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/maisumfernando/fg-launcher"))) || run { m.info("GitHub", "github.com/maisumfernando/fg-launcher", Ic.github); true } },
            Item(t("Canal Fernando Godinho no YouTube"), t("Tutoriais de TVs, celulares e impressoras"), Ic.play) { tv.open(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=Fernando+Godinho"))) },
            Item(t("Termo de uso"), hub.pact.at.takeIf { it > 0 }?.let { t("Aceito nesta TV em {0}", java.text.DateFormat.getDateInstance(java.text.DateFormat.LONG, I18n.locale).format(java.util.Date(it))) }.orEmpty(), Ic.shield) { m.open { close -> com.fglauncher.app.ui.TermsSheet(close) } },
            Item(t("Licença Apache 2.0"), t("Você pode usar, copiar, mudar e distribuir"), Ic.newspaper) { m.info(t("Licença Apache 2.0"), t("Copyright 2026 Fernando Godinho. O texto completo está no GitHub do projeto. Também usamos: Jetpack Compose, Media3, Coil e ZXing (Apache 2.0), Phosphor Icons (MIT) e a fonte Red Hat (OFL)."), Ic.newspaper) },
        )),
    ).map { s -> if (s.items.all { it.needs }) s else Section(s.id, s.title, s.glyph, s.note, s.head, s.items.filter { it.needs }) }.filter { it.items.isNotEmpty() || it.head != null }
}

fun askCity(hub: Hub, m: Modals) = m.type(t("Sua cidade"), hint = t("Só o nome já basta")) { name ->
    if (name.isEmpty()) hub.store.edit { it.copy(city = "", lat = 0.0, lon = 0.0) }
    else hub.scope.launch {
        val found = runCatching { hub.weather.search(name) }.getOrDefault(emptyList())
        if (found.isEmpty()) hub.toast(t("Não encontrei essa cidade"))
        else m.pick<com.fglauncher.app.data.Place>(t("Qual delas?"), found.map { it to it.name }, null, found.associateWith { it.region }) { p -> hub.store.edit { it.copy(city = p.name, lat = p.lat, lon = p.lon) } }
    }
}


/** Os fundos lisos demais para aparecerem através do vidro. */
private val CALM = setOf("brisa", "crema")

/**
 * Troca o tema. O de vidro liga o efeito, com a intensidade e o desfoque de fábrica ou os que a pessoa já tinha escolhido para ele, e pede um fundo que
 * apareça através dele. Ao sair dele, tudo volta.
 */
fun Config.withTheme(id: String): Config = copy(
    theme = id,
    glass = if ((id == "vidro") == (theme == "vidro")) glass else glassKept.getOrNull(0) ?: if (id == "vidro") Config.GLASS else 0,
    glassBlur = if ((id == "vidro") == (theme == "vidro")) glassBlur else glassKept.getOrNull(1) ?: if (id == "vidro") Config.GLASS_BLUR else Config.PLAIN_BLUR,
    glassKept = if ((id == "vidro") == (theme == "vidro")) glassKept else listOf(glass, glassBlur),
    living = if (id == "vidro" && theme != "vidro" && living in CALM) "fumaca" else if (theme == "vidro" && id != "vidro" && living == "fumaca" && livingKept.isNotEmpty()) livingKept else living,
    livingKept = if (id == "vidro") (if (theme != "vidro" && living in CALM) living else livingKept) else "",
)

/** Os temas, com as cores de verdade. Escolher aplica na hora. */
@Composable
fun ThemeGrid(hub: Hub, columns: Int = 5, cell: androidx.compose.ui.unit.Dp = 98.dp, dark: Boolean = Fg.c.dark) {
    val conf = Fg.conf
    FlowRow(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 18.dp), Arrangement.spacedBy(13.dp), Arrangement.spacedBy(if (cell < 80.dp) 16.dp else 14.dp), maxItemsInEachRow = columns) {
        Themes.all.forEach { th ->
            val p = remember(th, dark, conf.photoHue) { Palette.of(Themes.of(th.id, conf.photoHue), dark) }
            val touch = rememberTouch()
            Column(Modifier.width(cell), Arrangement.spacedBy(7.dp), Alignment.CenterHorizontally) {
                CardFrame(touch, Modifier.size(cell, if (cell < 80.dp) cell * 0.86f else cell * 0.64f), 14.dp, onClick = { hub.store.edit { it.withTheme(th.id) } }) {
                    Canvas(Modifier.matchParentSize()) { swatch(p, th.id == "vidro") }
                    if (conf.theme == th.id) Box(Modifier.align(Alignment.TopStart).padding(5.dp).size(19.dp).background(Color(p.accent), CircleShape), Alignment.Center) { Icon(Ic.check, 12.dp, Color(p.onAccent), true) }
                }
                Txt(if (th.id == "vidro" || th.id == "papel") t(th.name) else th.name, Type.small, if (conf.theme == th.id) Fg.c.text else Fg.c.muted, Modifier.graphicsLayer { translationY = 4.dp.toPx() * touch.heat.value }, lines = 2, align = TextAlign.Center, heat = touch.heat, hot = Fg.c.text)
            }
        }
    }
}

/** Uma amostra do tema: o fundo dele, uma volta do tom médio e o destaque. O de vidro ganha uma gota por cima. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.swatch(p: Palette, glass: Boolean) {
    val w = size.width; val h = size.height
    drawRect(Brush.linearGradient(listOf(Color(p.base), Color(p.base), Color(p.swirl)), Offset.Zero, Offset(w, h)))
    drawCircle(Brush.radialGradient(listOf(Color(p.swirl), Color(p.swirl).copy(alpha = 0f)), Offset(w * 0.88f, h * 0.10f), h * 0.80f), h * 0.80f, Offset(w * 0.88f, h * 0.10f))
    drawCircle(Color(p.accent), h * 0.36f, Offset(w * 0.86f, h * 0.90f))
    drawCircle(Color(p.second), h * 0.11f, Offset(w * 0.56f, h * 0.82f))
    if (glass) {
        val at = Offset(w * 0.16f, h * 0.30f); val s = androidx.compose.ui.geometry.Size(w * 0.62f, h * 0.38f); val r = androidx.compose.ui.geometry.CornerRadius(s.height / 2)
        drawRoundRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.34f), Color.White.copy(alpha = 0.08f)), at.y, at.y + s.height), at, s, r)
        drawRoundRect(Brush.linearGradient(listOf(Color.White.copy(alpha = 0.9f), Color.White.copy(alpha = 0.15f), Color.White.copy(alpha = 0.6f)), at, at + Offset(s.width, s.height)), at, s, r, style = androidx.compose.ui.graphics.drawscope.Stroke(1.2.dp.toPx()))
    }
}

/** Onde um aviso pode aparecer. */
private val SPOTS = listOf("auto" to k("Automático"), "topright" to k("Em cima, à direita"), "topleft" to k("Em cima, à esquerda"), "bottomright" to k("Embaixo, à direita"), "bottomleft" to k("Embaixo, à esquerda"))
