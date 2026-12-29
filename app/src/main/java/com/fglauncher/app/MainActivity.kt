package com.fglauncher.app

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.fglauncher.app.core.AmbientKind
import com.fglauncher.app.core.skyWall
import com.fglauncher.app.core.I18n
import com.fglauncher.app.core.t
import com.fglauncher.app.system.Fluid
import com.fglauncher.app.system.HelperService
import com.fglauncher.app.system.Sharpness
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.FgTheme
import com.fglauncher.app.theme.Colors
import com.fglauncher.app.theme.LocalColors
import com.fglauncher.app.theme.LocalConfig
import com.fglauncher.app.theme.LocalPalette
import com.fglauncher.app.theme.Palette
import com.fglauncher.app.theme.Themes
import com.fglauncher.app.theme.Type
import com.fglauncher.app.theme.isDark
import com.fglauncher.app.ui.kit.steady
import com.fglauncher.app.ui.AmbientScreen
import com.fglauncher.app.ui.AppsScreen
import com.fglauncher.app.ui.Backdrop
import com.fglauncher.app.ui.CalmScreen
import com.fglauncher.app.ui.steers
import com.fglauncher.app.ui.CentralPanel
import com.fglauncher.app.ui.HomeScreen
import com.fglauncher.app.ui.LocalDrawWidth
import com.fglauncher.app.ui.Onboarding
import com.fglauncher.app.ui.PhoneSheet
import com.fglauncher.app.ui.SearchScreen
import com.fglauncher.app.ui.SpeedSheet
import com.fglauncher.app.ui.TermsScreen
import com.fglauncher.app.ui.MouseMenu
import com.fglauncher.app.ui.kit.Backing
import com.fglauncher.app.ui.kit.Glass
import com.fglauncher.app.ui.kit.HaloHost
import com.fglauncher.app.ui.kit.LocalActive
import com.fglauncher.app.ui.kit.LocalBacking
import com.fglauncher.app.ui.kit.LocalModals
import com.fglauncher.app.ui.kit.LocalShade
import com.fglauncher.app.ui.kit.Mola
import com.fglauncher.app.ui.kit.OnBack
import com.fglauncher.app.ui.kit.Palco
import com.fglauncher.app.ui.kit.Stage
import com.fglauncher.app.ui.kit.Txt
import com.fglauncher.app.ui.kit.pin
import com.fglauncher.app.ui.settings.SettingsScreen
import com.fglauncher.app.ui.settings.SupportSheet
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val hub by lazy { Hub.get(this) }
    @Volatile private var touched = 0L
    private var calm by mutableStateOf(false)
    /** A proteção de tela está passando. */
    val resting: Boolean get() = calm
    private var waking = 0
    /** O mesmo que [visible], para quem desenha. */
    private var seen by mutableStateOf(false)
    private var place by mutableStateOf(Place.HOME)
    /** Em que tela o launcher está. */
    val where: Place get() = place
    private var homeAgain by mutableLongStateOf(0L)
    /** O que a janela pinta por baixo de tudo: nada, enquanto a imagem de fundo cobre a tela. */
    private var floor: com.fglauncher.app.ui.kit.Floor? = null

    override fun onCreate(state: Bundle?) {
        super.onCreate(state); com.fglauncher.app.ui.kit.Cut.read(this); if (state == null) iconed = byIcon(intent)
        if (state == null) stepAside(intent)
        com.fglauncher.app.system.Reader.check(this)
        touched = System.currentTimeMillis()
        val palco = Palco(this).also { it.tag = Palco.TAG; com.fglauncher.app.mouse.Reins.fit(this, it).asleep = { calm } }
        val look = hub.store.now.let { Palette.of(Themes.of(it.theme, it.photoHue), it.isDark()) }
        floor = com.fglauncher.app.ui.kit.Floor(look.deep) { (Palco.of(this)?.width1 ?: 0) == 0 }; window.setBackgroundDrawable(floor)
        setContentView(palco)
        palco.content.setContent {
            val conf = hub.store.steady()
            LaunchedEffect(conf.language) { if (conf.language.isNotEmpty() && conf.language != I18n.current.tag) I18n.load(this@MainActivity, conf.language) }
            // No claro automático, a hora decide: confere de minuto em minuto.
            var dark by remember { mutableStateOf(conf.isDark()) }
            LaunchedEffect(conf.light) { while (true) { dark = hub.store.now.isDark(); delay(60_000) } }
            // Em telas de 4K a interface é desenhada na largura que a placa de vídeo aguenta com folga. Sobre vídeo, na da tela.
            val best by produceState(Sharpness.saved(this@MainActivity), conf.sharpness, com.fglauncher.app.system.Rhythm.changed.intValue) { value = Sharpness.pick(this@MainActivity, conf.sharpness) }
            val width = if (calm && conf.calmStyle == AmbientKind.AERIAL) 0 else best
            LaunchedEffect(width) { palco.draw(width) }
            LaunchedEffect(conf.rate) { Sharpness.rate(this@MainActivity, conf.rate) }
            FgTheme(conf, dark) { CompositionLocalProvider(LocalDrawWidth provides best, LocalLayoutDirection provides if (I18n.rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) { Root() } }
        }
        immersive()
    }

    @Composable
    private fun Root() {
        val conf = Fg.conf
        var toast by remember { mutableStateOf<String?>(null) }
        val pending by hub.pending.collectAsState()

        // Quem ainda não aceitou o termo vê só ele. A tela inicial, e tudo o que abre por cima dela, espera.
        val terms = !hub.pact.open; val dressed = conf.onboarded && !terms
        LaunchedEffect(conf.calmAfter, dressed) {
            while (conf.calmAfter > 0 && dressed) { delay(4_000); if (visible && !calm && System.currentTimeMillis() - touched > conf.calmAfter * 60_000L) calm = true }
        }
        LaunchedEffect(toast) { if (toast != null) { delay(3_600); toast = null } }
        LaunchedEffect(calm, place) { hub.previews.cover(calm || place != Place.HOME) }
        // Para a TV, uma tela em que ninguém mexe está parada. Aqui se diz a ela que não está: ver [Vigil].
        val music by hub.vigil.music.collectAsState()
        LaunchedEffect(calm, conf.calmAfter, conf.calmHours, conf.musicAwake, dressed, music) {
            while (true) { val on = hub.vigil.holdsHome(calm); if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); delay(15_000) }
        }
        LaunchedEffect(calm) { if (calm) hub.vigil.resting { visible && window.decorView.hasWindowFocus() } else hub.vigil.risen() }

        val backing = remember { mutableStateOf<Backing?>(null) }
        /** Há uma janela por cima da tela inicial. */
        val covered = remember { mutableStateOf(false) }
        CompositionLocalProvider(LocalBacking provides backing) { Box(Modifier.fillMaxSize()) {
            val joined = com.fglauncher.app.ui.kit.Cut.on("juntos")
            if (!calm && !joined) Box(Modifier.fillMaxSize().graphicsLayer { alpha = if (covered.value && com.fglauncher.app.ui.kit.Cut.on("foto")) 0f else 1f; compositingStrategy = CompositingStrategy.ModulateAlpha }) { Backdrop(hub, veiled = place != Place.HOME || !dressed, glow = { glow.takeIf { place == Place.HOME } }, backing = backing, darkWall = darkWall, still = { place != Place.HOME || !dressed || !seen || covered.value }, onFull = { floor?.hidden = it }) }
            if (terms) Stage { TermsScreen(hub) { hub.tv.keepHelper(); HelperService.instance?.hush(); lifecycleScope.launch { delay(1_200); if (visible) { greet(); listen(); hub.news() } } } }
            else if (!conf.onboarded) Stage { Onboarding(hub) }
            else Stage {
                val modals = LocalModals.current
                LaunchedEffect(modals.stack.isEmpty()) { covered.value = modals.stack.isNotEmpty() }
                // O botão que abre o painel também o fecha.
                val board = remember { arrayOfNulls<() -> Unit>(1) }
                fun go(to: Place) {
                    when (to) {
                        Place.CENTRAL -> board[0]?.invoke() ?: modals.open { close -> androidx.compose.runtime.DisposableEffect(Unit) { board[0] = close; onDispose { board[0] = null } }; Box(Modifier.fillMaxSize(), Alignment.TopEnd) { CentralPanel(hub, floating = false, onClose = close, onPlace = { close(); go(it) }) } }
                        Place.PHONE -> modals.open { close -> PhoneSheet(hub, close) }
                        Place.SPEED -> modals.open { close -> SpeedSheet(hub, close) }
                        Place.SUPPORT -> modals.open { close -> SupportSheet(hub, close) }
                        Place.SETTINGS -> if (conf.lockSettings && conf.pinHash.isNotEmpty()) modals.pin(t("Código dos ajustes"), conf.pinHash) { place = Place.SETTINGS } else place = Place.SETTINGS
                        else -> { modals.closeAll(); place = to }
                    }
                }
                LaunchedEffect(Unit) {
                    hub.events.collect { e ->
                        when (e) {
                            is UiEvent.Open -> go(e.place)
                            is UiEvent.Toast -> toast = e.text
                            is UiEvent.Calm -> calm = true
                            is UiEvent.Fold -> board[0]?.invoke()
                            is UiEvent.Board -> if (board[0] == null) go(Place.CENTRAL)
                            is UiEvent.Text -> Unit
                            is UiEvent.Show -> { calm = false; modals.open { close -> e.content(close) } }
                        }
                    }
                }
                LaunchedEffect(calm) { waking = 0; if (calm) modals.closeAll() }
                LaunchedEffect(pending) { pending?.let { hub.pending.value = null; calm = false; go(it) } }
                LaunchedEffect(homeAgain) { if (homeAgain > 0) { modals.closeAll(); place = Place.HOME } }
                OnBack(place != Place.HOME && modals.stack.isEmpty()) { place = Place.HOME }
                // O Voltar que o assistente dá para tirar o painel da TV não é um pedido de voltar ao começo.
                OnBack(place == Place.HOME && modals.stack.isEmpty()) { if (!com.fglauncher.app.system.HelperService.trading) homeAgain = System.nanoTime() }
                // Com uma janela por cima, a tela de trás não muda: ela vira uma imagem pronta, e abrir a janela e andar por ela não custam pintar tudo o que
                // está atrás a cada quadro. Numa tela de 4K, essa imagem pesaria mais do que poupa.
                val whole = remember { resources.displayMetrics.widthPixels <= 2100 }
                Box(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = if (whole && covered.value) CompositingStrategy.Offscreen else CompositingStrategy.ModulateAlpha; alpha = if (covered.value && com.fglauncher.app.ui.kit.Cut.on("atras")) 0f else 1f }
                    .then(if (joined) Modifier.drawWithContent { drawContent(); if (covered.value) drawRect(Color.Black.copy(alpha = 0.22f)) } else Modifier)) {
                    if (joined && !calm) Backdrop(hub, veiled = place != Place.HOME || !dressed, glow = { glow.takeIf { place == Place.HOME } }, backing = backing, darkWall = darkWall, still = { place != Place.HOME || !dressed || !seen || covered.value }, onFull = { floor?.hidden = it })
                    Rooms(place, ::go)
                }
                Palco.of(this@MainActivity)?.let { MouseMenu(hub, it) { place == Place.HOME } }
            }
            com.fglauncher.app.ui.Growing(hub)
            AnimatedVisibility(calm, enter = fadeIn(tween(1_200)), exit = fadeOut(tween(260))) { CalmScreen(hub, conf.calmStyle) }
            AnimatedVisibility(toast != null, Modifier.align(Alignment.BottomCenter).padding(bottom = 34.dp), enter = fadeIn() + slideInVertically { it }, exit = fadeOut() + slideOutVertically { it }) {
                var last by remember { mutableStateOf("") }
                toast?.let { last = it }
                CompositionLocalProvider(com.fglauncher.app.ui.kit.LocalSolid provides true) { Glass(corner = 40.dp) { Txt(last, Type.label, modifier = Modifier.padding(horizontal = 22.dp, vertical = 12.dp), lines = 2) } }
            }
        } }
    }

    /**
     * As telas. A inicial nunca é desmontada; as de aplicativos e de ajustes são montadas nos bastidores, enquanto ninguém
     * mexe no controle. Por isso abrir qualquer uma delas é imediato: ela só precisa aparecer.
     */
    @Composable
    private fun Rooms(place: Place, go: (Place) -> Unit) {
        val conf = Fg.conf
        val kept = remember { mutableStateListOf(Place.HOME) }
        val now = if (place in SCREENS) place else Place.HOME
        LaunchedEffect(Unit) {
            for (p in listOf(Place.APPS, Place.SETTINGS)) { delay(1_600); while (Fluid.busy(1_400) || !visible) delay(350); if (p !in kept) { com.fglauncher.app.system.Diary.mark("montagem de ${p.name.lowercase()} nos bastidores"); kept += p } }
        }
        LaunchedEffect(now) { com.fglauncher.app.system.Diary.mark("tela ${now.name.lowercase()}"); if (now !in kept) kept += now; delay(600); kept.removeAll { it != now && (it == Place.AMBIENT || it == Place.SEARCH) } }
        (kept + now).distinct().forEach { where ->
            key(where) {
                Room(where == now) {
                    when (where) {
                        Place.APPS -> AppsScreen(hub)
                        Place.AMBIENT -> AmbientScreen(hub)
                        Place.SETTINGS -> SettingsScreen(hub)
                        Place.SEARCH -> SearchScreen(hub, go)
                        else -> OnWall { HomeScreen(hub, homeAgain, onGlow = { glow = it }, onOpen = go) }
                    }
                }
            }
        }
    }

    private var glow by mutableStateOf<Color?>(null)
    /** A foto ou o vídeo de fundo pede letra clara, mesmo num tema claro. */
    private val darkWall = mutableStateOf(false)

    /** O que fica direto sobre a foto ou o vídeo usa a versão do tema que se lê melhor ali. */
    @Composable
    private fun OnWall(content: @Composable () -> Unit) {
        val conf = Fg.conf
        val picture = conf.ambient == AmbientKind.PHOTO || conf.skyWall
        val flip = picture && !Fg.c.dark && darkWall.value
        val p = if (flip) remember(conf.theme, conf.photoHue) { Palette.of(Themes.of(conf.theme, conf.photoHue), true) } else LocalPalette.current
        val c = if (flip) remember(p) { Colors.of(p) } else Fg.c
        CompositionLocalProvider(LocalPalette provides p, LocalColors provides c, LocalShade provides if (picture) Shadow(c.deep, blurRadius = 14f) else null) {
            // O realce mora aqui dentro para usar as cores desta versão do tema: a letra em foco conta com elas por baixo.
            HaloHost(Modifier.fillMaxSize()) { content() }
        }
    }

    /** Uma tela. Quando não está à mostra continua montada, mas não é desenhada, não recebe foco e não acompanha mudanças. */
    @Composable
    private fun Room(active: Boolean, content: @Composable () -> Unit) {
        val k = remember { Mola(0f, 620f) }
        LaunchedEffect(active) { if (active) { if (k.value < 0.4f) k.jump(0f); k.to(1f) } else k.to(0f) }
        val conf = Fg.conf
        val held = remember { arrayOf(conf) }
        if (active) held[0] = conf
        val leaving by remember { derivedStateOf { k.value > 0.02f } }
        Box(Modifier.fillMaxSize().layout { m, c ->
            val p = m.measure(c)
            layout(p.width, p.height) {
                if (active || leaving) p.placeWithLayer(0, 0, if (active) 1f else 0f) {
                    val v = k.value
                    // Quem entra sobe um pouco e clareia; quem sai some em metade do tempo.
                    alpha = if (active) (v * 1.5f).coerceIn(0f, 1f) else ((v - 0.45f) / 0.55f).coerceIn(0f, 1f)
                    if (active) translationY = (1 - v) * 26.dp.toPx() else { scaleX = 0.985f + 0.015f * v; scaleY = scaleX }
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                }
            }
        }) { CompositionLocalProvider(LocalActive provides active, LocalConfig provides held[0]) { HaloHost(Modifier.fillMaxSize()) { content() } } }
    }

    private val pace = com.fglauncher.app.system.Pace()

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (calm && hub.vigil.mine(event)) return true
        if (Palco.of(this)?.reins?.key(event) == true) return true
        Fluid.touch(); hub.vigil.touched()
        // Uma câmera está abrindo: as setas não mexem mais aqui atrás, e o Voltar desiste dela.
        if (eaten != 0 && eaten == event.keyCode) { if (event.action == KeyEvent.ACTION_UP) eaten = 0; return true }
        hub.previews.going?.let { g -> if (event.keyCode == KeyEvent.KEYCODE_BACK || event.keyCode in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_CENTER || event.keyCode == KeyEvent.KEYCODE_ENTER) {
            if (event.action == KeyEvent.ACTION_DOWN) { eaten = event.keyCode; if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                // O botão pode chegar aqui com a tela da câmera já de pé e ainda sem o foco: aí é daqui mesmo que ela se fecha.
                if (g.started) { g.quit = true; (com.fglauncher.app.remote.Front.now as? com.fglauncher.app.ui.CameraActivity)?.finish() } else hub.previews.landed()
            } }
            return true
        } }
        touched = System.currentTimeMillis()
        // Durante a medida da fluidez as teclas são do próprio launcher; uma do controle a encerra.
        if (com.fglauncher.app.system.Rhythm.walking && event.deviceId >= 0) { if (event.action == KeyEvent.ACTION_DOWN) com.fglauncher.app.system.Rhythm.interrupt(); return true }
        if (HelperService.instance?.owns(event) == true) return true
        // Segurar uma seta manda uma rajada de repetições. Se a tela ainda não deu conta da anterior, a repetição é
        // dispensada: assim o foco para no instante em que a pessoa solta o botão.
        if (pace.skips(event)) return true
        if (calm) {
            if (hub.steers(event)) return true
            // O volume é da música que está tocando: muda sem tirar a proteção.
            if (event.keyCode == KeyEvent.KEYCODE_VOLUME_UP || event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || event.keyCode == KeyEvent.KEYCODE_VOLUME_MUTE) return super.dispatchKeyEvent(event)
            // A primeira tecla só acorda; não aciona nada por engano. Soltar o botão que abriu a proteção não é tecla nova.
            if (event.action == KeyEvent.ACTION_DOWN) { if (event.repeatCount == 0) waking = event.keyCode } else if (event.action == KeyEvent.ACTION_UP && waking == event.keyCode) { waking = 0; calm = false }
            return true
        }
        // Soltar um botão que não foi apertado aqui não é um pedido: algumas TVs mandam só isso ao ligar.
        if (com.fglauncher.app.BuildConfig.DEBUG && (event.keyCode == KeyEvent.KEYCODE_SETTINGS || event.keyCode == KeyEvent.KEYCODE_NOTIFICATION)) android.util.Log.i("FGTECLA", "na tela inicial: ${KeyEvent.keyCodeToString(event.keyCode)} ${if (event.action == KeyEvent.ACTION_DOWN) "desce" else "sobe"}, apertada em ${event.downTime}")
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) downKey = if (hub.dawn.groggy) 0 else event.keyCode
        if (event.action == KeyEvent.ACTION_UP && hub.home && event.keyCode == downKey) when (event.keyCode) {
            KeyEvent.KEYCODE_SETTINGS, KeyEvent.KEYCODE_NOTIFICATION -> { if (HelperService.serve(event.downTime)) { hub.events.tryEmit(UiEvent.Open(Place.CENTRAL)); onePanel() }; return true }
            KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_INFO -> { hub.events.tryEmit(UiEvent.Open(Place.CENTRAL)); return true }
            // Em alguns controles, este é o nome do botão de voz. Entregue ao Android, ele chama o assistente, como na tela de fábrica; a busca do
            // launcher só o atende numa TV sem assistente. Até a 1.7, ela o tomava sempre, e nessas TVs o botão de voz não falava com ninguém.
            KeyEvent.KEYCODE_SEARCH -> if (com.fglauncher.app.system.Original.voices(hub).isEmpty()) { hub.events.tryEmit(UiEvent.Open(Place.SEARCH)); return true }
        }
        return super.dispatchKeyEvent(event)
    }

    /** Uma tecla vinda do celular. */
    fun press(code: Int) {
        if (code == KeyEvent.KEYCODE_HOME) { calm = false; homeAgain = System.nanoTime(); return }
        com.fglauncher.app.remote.Front.press(this, code)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent); iconed = byIcon(intent)
        if (stepAside(intent)) return
        // Apertar Início já estando no launcher volta ao começo; de novo, abre todos os aplicativos.
        if (intent.hasCategory(Intent.CATEGORY_HOME) || intent.action == Intent.ACTION_MAIN) {
            // De um aplicativo aberto pela mesa, Início volta para a mesa; dela, vem para cá.
            if (hub.deskAway) { hub.desk.away = false; com.fglauncher.app.desk.Desk.enter(hub); return }
            calm = false; homeAgain = System.nanoTime()
        }
    }

    /** O termo foi recusado, e esta TV ainda tem o launcher como tela inicial: quem aperta Início vai para a original dela. Quem o abre pelo ícone fica. */
    private fun stepAside(i: Intent?): Boolean = hub.pact.refused && i?.hasCategory(Intent.CATEGORY_HOME) == true && com.fglauncher.app.system.Original.home(hub)

    /** O launcher foi aberto pelo ícone dele, na tela de fábrica da TV. */
    private var iconed = false
    private fun byIcon(i: Intent?) = i?.categories?.let { Intent.CATEGORY_LEANBACK_LAUNCHER in it || Intent.CATEGORY_LAUNCHER in it } == true

    private var eaten = 0
    private var downKey = 0
    override fun onStop() { super.onStop(); eaten = 0; hub.previews.landed() }
    override fun onResume() {
        super.onResume()
        if (hub.previews.going?.started == true) hub.previews.landed()
        hub.dawn.booted(); hub.tv.keepHelper()
        if (HelperService.instance != null) told = false
        hub.scope.launch { com.fglauncher.app.system.Emojis.load(hub.app) }
        // Com o termo na tela, o que o launcher tem a dizer espera: dito agora, ninguém veria.
        if (hub.pact.open) greet()
        com.fglauncher.app.system.Reader.check(this)
        visible = true; seen = true; cameAt = SystemClock.elapsedRealtime(); com.fglauncher.app.system.Diary.mark("de volta à frente")
        hub.previews.stage(true)
        current = this
        com.fglauncher.app.remote.Front.enter(this)
        touched = System.currentTimeMillis()
        hub.tv.refresh(); hub.watch.refresh(); hub.weather.look()
        hub.tv.compile()
        immersive()
        if (hub.pact.open) listen(); grip()
        if (hub.calmAt > 0) { if (SystemClock.elapsedRealtime() - hub.calmAt < 6_000 && hub.home) calm = true; hub.calmAt = 0 }
    }

    /** O que o launcher conta a quem chega à tela inicial: o assistente que parou, o que ficou pela metade, as configurações guardadas. */
    private fun greet() {
        val icon = iconed && hub.store.now.onboarded; iconed = false
        minding?.cancel(); minding = lifecycleScope.launch {
            val lost = hub.tv.wakeHelper()
            // O launcher se consertou sozinho, mas a TV o fecha toda hora: só a pessoa, nos ajustes dela, resolve isso.
            val shut = if (lost || told) 0 else kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { hub.tv.shut() }
            if (told || calm || com.fglauncher.app.BuildConfig.LEVE || !lost && shut == 0 && !(icon && hub.tv.strays())) return@launch
            told = true; hub.events.emit(UiEvent.Show { close -> if (lost) com.fglauncher.app.ui.settings.HelperStopped(hub, close) else if (shut > 0) com.fglauncher.app.ui.settings.ShutByTv(hub, shut, close) else com.fglauncher.app.ui.settings.HomeHint(hub, close) })
        }
        // O Android encerrou o launcher enquanto a TV dava as licenças: a janela volta, e termina de onde parou.
        if (!resumed && hub.store.now.onboarded) hub.tv.halfway?.let { why -> resumed = true; hub.scope.launch { for (i in 1..40) { if (hub.tv.linked) break; kotlinx.coroutines.delay(250) }; hub.events.emit(UiEvent.Show { close -> com.fglauncher.app.ui.UnlockSheet(hub, { hub.tv.arrivedAll(); close() }, connect = why == "conexao", stats = why == "numeros") }) } }
        // O launcher caiu ao abrir e voltou mais leve: assim que a tela firma, a pessoa fica sabendo e pode ter de volta o que era dela.
        if (!returned && hub.store.now.onboarded) com.fglauncher.app.system.Falls.offer(hub.app)?.let { (copy, mode) -> returned = true; lifecycleScope.launch { kotlinx.coroutines.delay(4_000); hub.events.emit(UiEvent.Show { close -> com.fglauncher.app.ui.RecoverSheet(hub, copy, mode, close) }) } }
    }

    private var yielding: kotlinx.coroutines.Job? = null
    /**
     * Sem o assistente, o launcher não segura o botão da engrenagem: algumas TVs o entregam aqui e, ao mesmo tempo, abrem o painel delas, e a pessoa
     * ficava com dois, um sobre o outro. Se uma janela que não é nossa toma as teclas logo em seguida, o nosso sai.
     */
    private fun onePanel() {
        if (com.fglauncher.app.system.HelperService.instance != null) return
        yielding?.cancel(); yielding = lifecycleScope.launch {
            repeat(30) { kotlinx.coroutines.delay(100); if (!window.decorView.hasWindowFocus()) { android.util.Log.i("FG", "a TV abriu o painel dela: o do launcher sai"); hub.events.emit(UiEvent.Fold); return@launch } }
        }
    }

    private var minding: kotlinx.coroutines.Job? = null
    /** Uma vez por abertura do launcher basta. */
    private var returned = false
    private var resumed = false
    private var gripping: kotlinx.coroutines.Job? = null

    /**
     * Quando o launcher nasce com a TV ocupada, o Android às vezes mostra a tela e esquece de contar a ela que as teclas são dela: elas chegam e são
     * jogadas fora, e o controle parece morto. Largar o foco por um instante e pedi-lo de volta faz o recado ser repetido. Se quem o tem é uma janela
     * por cima, como o painel, nada muda para ela.
     */
    private fun grip() {
        gripping?.cancel(); gripping = lifecycleScope.launch {
            repeat(4) {
                kotlinx.coroutines.delay(1_300); if (!visible || window.decorView.hasWindowFocus()) return@launch
                android.util.Log.i("FG", "a tela inicial está sem as teclas: pede de novo")
                window.addFlags(android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
                try { kotlinx.coroutines.delay(120) } finally { window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) }
            }
        }
    }

    // ---- Mouse ou teclado que chega ----

    private var plugs: com.fglauncher.app.desk.Devices? = null
    private var offered = 0L
    /** Só com esta tela à vista. O Android avisa; ninguém fica conferindo. */
    private fun listen() {
        if (plugs != null || !hub.store.now.onboarded || !hub.store.now.desk.offer) return
        plugs = com.fglauncher.app.desk.Devices(this).also { d -> d.onNew = { x ->
            // Um dongle se apresenta como vários aparelhos seguidos: a pergunta é uma só.
            val now = SystemClock.elapsedRealtime()
            if (hub.store.now.desk.offer && (offered == 0L || now - offered > 600_000)) { offered = now; hub.events.tryEmit(UiEvent.Show { close -> com.fglauncher.app.desk.OfferSheet(hub, x, close) }) }
        } }
    }

    override fun onPause() { visible = false; seen = false; leftAt = SystemClock.elapsedRealtime(); minding?.cancel(); minding = null; gripping?.cancel(); gripping = null; com.fglauncher.app.system.Rhythm.interrupt(); hub.previews.stage(false); plugs?.close(); plugs = null; com.fglauncher.app.remote.Front.leave(this); super.onPause() }
    override fun onDestroy() { if (current === this) current = null; super.onDestroy() }
    override fun onWindowFocusChanged(has: Boolean) { super.onWindowFocusChanged(has); if (has) immersive() }

    private fun immersive() {
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.apply { hide(WindowInsets.Type.systemBars()); systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE }
        } else @Suppress("DEPRECATION") {
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
        }
    }

    companion object {
        private val SCREENS = setOf(Place.HOME, Place.APPS, Place.AMBIENT, Place.SETTINGS, Place.SEARCH)
        @Volatile var visible = false
            private set
        /** Quando esta tela deixou de estar na frente. */
        @Volatile var leftAt = 0L
        @Volatile var cameAt = 0L
            private set
        @Volatile var current: MainActivity? = null
            private set
        /** Já se disse que o assistente parou. Uma vez por parada, e não a cada volta à tela inicial. */
        private var told = false
    }
}
