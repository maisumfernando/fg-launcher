package com.fglauncher.app.system

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.accessibilityservice.GestureDescription
import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.PixelFormat
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Choreographer
import android.view.Display
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.fglauncher.app.Hub
import com.fglauncher.app.MainActivity
import com.fglauncher.app.core.Camera
import com.fglauncher.app.core.Config
import com.fglauncher.app.core.Keymap
import com.fglauncher.app.core.Morning
import com.fglauncher.app.core.Press
import com.fglauncher.app.core.RemoteButton
import com.fglauncher.app.core.Taps
import com.fglauncher.app.core.soft
import com.fglauncher.app.ui.CentralPanel
import com.fglauncher.app.ui.FloatingCamera
import com.fglauncher.app.ui.NoticeToast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.hypot

/**
 * O assistente do controle. Com ele ligado, o launcher ouve os botões em qualquer aplicativo, mostra o painel rápido e a
 * câmera por cima do que estiver aberto, move o ponteiro, escurece a imagem e escreve no campo aberto o que vem do celular.
 * Ele não lê nem guarda o conteúdo das telas: só vê o nome do aplicativo da frente, os botões do controle e, com um celular
 * conectado para digitar, se há um campo de texto aberto. Com a tela ampliada, vê também em que lugar está o item em foco. Quando a pessoa pede para conectar um aparelho Bluetooth, procura o nome
 * dele na tela de Bluetooth da TV.
 */
class HelperService : AccessibilityService() {
    private val hub by lazy { Hub.get(this) }
    private val windows by lazy { getSystemService(WindowManager::class.java) }
    private val main = Handler(Looper.getMainLooper())
    private var filter: FilterView? = null
    private var pointer: PointerView? = null
    private var pointerParams: WindowManager.LayoutParams? = null
    private var panel: OverlayWindow? = null
    private var camera: OverlayWindow? = null
    private var notice: OverlayWindow? = null
    private var filterJob: Job? = null
    var front: String? = null
        private set
    /**
     * Quando preenchido, os botões são entregues aqui em vez de agir: é assim que se escolhe e que se testa um botão. As setas,
     * o OK e o Voltar ficam de fora, porque são eles que andam pela tela de escolha.
     */
    var capture: ((KeyEvent) -> Unit)? = null
    internal val door by lazy { Doorman(hub, this) }
    /** A ampliação da tela. */
    val zoom by lazy { Zoom(this, hub) }
    internal val pointing get() = pointer != null

    override fun onServiceConnected() {
        instance = this
        if (!hub.store.now.helperOn) hub.store.edit { it.copy(helperOn = true) }
        serviceInfo = serviceInfo.apply { flags = flags or AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or (if (Build.VERSION.SDK_INT >= 33) AccessibilityServiceInfo.FLAG_INPUT_METHOD_EDITOR else 0) }
        hub.tv.refresh(); Reader.check(this); hub.dawn.booted()
        // Quem está configurando a TV volta sozinho para o launcher assim que liga o assistente.
        if (!hub.store.now.onboarded && !hub.pact.refused) Actions.home(this)
        filterJob = hub.scope.launch {
            hub.store.config.map { Triple(it.warmth, it.dim, it.warmAuto) }.distinctUntilChanged().collect { updateFilter() }
        }
        hub.scope.launch { while (instance == this@HelperService) { updateFilter(); delay(60_000) } }
        // O Android acabou de ligar o assistente, ou de religá-lo depois de encerrar o launcher. A tela de fábrica pode já estar à mostra,
        // e nenhum aviso novo chegaria: é preciso olhar.
        main.postDelayed(regain, 350)
        hub.scope.launch { delay(6_000); if (instance == this@HelperService) Overs.warm(hub) }
        hub.scope.launch(Dispatchers.IO) { homes; boards; rooms; voices }
        // Dez minutos de pé: a TV não o está desligando.
        hub.scope.launch { delay(600_000); if (instance == this@HelperService && hub.store.now.helperLost > 0) hub.store.edit { it.copy(helperLost = 0) } }
    }

    override fun onUnbind(intent: Intent?): Boolean {
        OverlayWindow.parting = true
        runCatching {
            Overs.closeAll(); zoom.gone()
            instance = null
            filterJob?.cancel()
            listOfNotNull(panel, camera, notice, rehearsal, sheet).forEach { it.close() }; sheet = null
            listOfNotNull<View>(filter, pointer).forEach { OverlayWindow.leave(windows, it) }
            filter = null; pointer = null
        }.onFailure { android.util.Log.w("FG", "a despedida do assistente", it) }
        OverlayWindow.parting = false; instance = null
        hub.tv.dropped(front)
        return super.onUnbind(intent)
    }

    override fun onInterrupt() = Unit

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (pointer != null) clicker.stir(event)
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        if (zoom.on) zoom.look()
        val pkg = event.packageName?.toString() ?: return
        if (com.fglauncher.app.BuildConfig.DEBUG) android.util.Log.i("FGJANELA", "$pkg ${event.className} | tela ${MainActivity.visible} | há ${android.os.SystemClock.elapsedRealtime() - homeAt} ms do Início")
        if (pkg == "com.android.systemui") arrived(pkg)
        if (pkg == "android" || pkg == "com.android.systemui" || "inputmethod" in pkg) return
        // Uma janela do launcher por cima de outro aplicativo não é o launcher na frente. Quando é uma tela dele, ela mesma avisa.
        if (pkg == packageName) { if (com.fglauncher.app.remote.Front.now != null) entered(); return }
        arrived(pkg)
        val before = front
        front = pkg
        // Quem recusou o termo tem a TV como ela era: nada aqui responde por ela.
        if (hub.pact.refused) { guest = false; return }
        val stock = hub.tv.stock(pkg)
        // O painel da TV e a tela inicial dela são do mesmo aplicativo. Tratar o painel como tela inicial fechava o painel e jogava o foco
        // para o primeiro item do launcher.
        val window = event.className?.toString()
        // A resposta a quem falou com a TV não é o painel dela nem a tela inicial: fica até a pessoa sair.
        if (pkg in voices) heardAt = android.os.SystemClock.elapsedRealtime()
        if (stock && quickAt < heardAt && !named(window) && com.fglauncher.app.core.Speech.answers(window, pkg, homely(window), android.os.SystemClock.elapsedRealtime() - heardAt)) {
            android.util.Log.i("FG", "resposta do assistente de voz: $window"); guest = true; main.removeCallbacks(regain); return
        }
        if (if (stock) board(window, before) else panelOf(window)) {
            if (guest) return
            val now = android.os.SystemClock.elapsedRealtime()
            when (Morning.judge(!stock || named(window), now - quickAt, hub.store.now.quickSeen, hub.dawn.litAgo, before == null || before == packageName || hub.tv.stock(before) || MainActivity.visible || now - MainActivity.leftAt < 1_200, Morning.wakes(window)).also { android.util.Log.i("FG", "a TV mostrou $window: $it") }) {
                Morning.Verdict.TRADE -> trade(before)
                // Uma janela que a TV abriu por conta própria não é um pedido de painel. Sem isto, ligar a TV abria o painel rápido.
                Morning.Verdict.HOME -> { Actions.home(this); tries = 0; main.removeCallbacks(regain); main.postDelayed(regain, 900) }
                Morning.Verdict.LEAVE -> guest = true
            }
            return
        }
        // O aviso atrasado de quem ficou atrás do painel da TV não é a pessoa saindo dele: ver [under].
        if (!stock) { if (pkg !in rooms && !(pkg == under && android.os.SystemClock.elapsedRealtime() - askedAt < 3_000)) guest = false } else if (guest && homes.isNotEmpty() && homely(window)) guest = false
        door.front(pkg, false, hub.apps.all.value.any { it.pkg == pkg })
        if (!hub.tv.stock(pkg) && pkg != before) hub.apps.onFront(pkg)
        // Sem a depuração, o botão Início ainda abre a tela original: o assistente troca de volta na hora.
        if (guards(pkg)) { Actions.home(this); tries = 0; main.removeCallbacks(regain); main.postDelayed(regain, 900) }
    }

    // ---- A tela inicial é do launcher ----

    private fun guards(pkg: String) = !guest && hub.tv.stock(pkg) && "setupwraith" !in pkg && hub.store.now.homeGuard && hub.ready

    /** O aplicativo da janela que está na frente agora, perguntado ao Android, e não lembrado. */
    private fun ahead(): String? = runCatching { getWindows().filter { it.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION }.let { l -> l.firstOrNull { it.isActive } ?: l.maxByOrNull { it.layer } }?.root?.packageName?.toString() }.getOrNull() ?: runCatching { rootInActiveWindow?.packageName?.toString() }.getOrNull()

    /** As teclas do controle vão para uma janela deste aplicativo. */
    private fun focused(pkg: String?) = pkg != null && runCatching { getWindows().any { it.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION && it.isFocused && it.root?.packageName?.toString() == pkg } }.getOrDefault(false)

    /** As janelas à mostra, qual delas recebe as teclas, seja uma tela, seja um painel desenhado por cima, e de quem ela é, quando se deixa ler. */
    class Seen(val all: Set<Int>, val keys: Int?, val owner: String?)
    fun seen(): Seen? = runCatching { val l = getWindows(); val k = l.firstOrNull { it.isFocused }; Seen(l.mapTo(HashSet()) { it.id }, k?.id, k?.root?.packageName?.toString()) }.getOrNull()

    private var tries = 0
    /** A tela de fábrica ficou na frente mesmo depois do pedido, ou apareceu sem aviso: pede de novo, com calma e poucas vezes. */
    private val regain: Runnable = object : Runnable {
        override fun run() {
            if (instance == null || com.fglauncher.app.remote.Front.now != null || !guards(ahead() ?: front.orEmpty())) { tries = 0; return }
            android.util.Log.i("FG", "a tela de fábrica estava na frente: volta ${tries + 1}")
            Actions.home(this@HelperService)
            if (++tries < 4) main.postDelayed(this, 900L * (tries + 1)) else tries = 0
        }
    }

    // ---- O botão de configurações rápidas ----

    private val homes by lazy { Original.homes(hub) }
    private val boards by lazy { Original.panels(hub) }
    /** Quem atende o botão de voz nesta TV. */
    private val voices by lazy { Original.voices(hub) }
    /** Quando a pessoa chamou o assistente de voz pela última vez. */
    private var heardAt = -60_000L
    /** Os ajustes da TV, abertos a partir do painel dela: ao voltar deles, o painel ainda é o que a pessoa pediu. */
    private val rooms by lazy { Original.settings(hub) }
    /** O conteúdo dessas telas, quando estão à frente. Só quem conecta um aparelho Bluetooth, a pedido da pessoa, olha: ver [Blue]. */
    internal fun tvRoots(): List<AccessibilityNodeInfo> = runCatching { getWindows().filter { it.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION }.mapNotNull { it.root }.filter { it.packageName?.toString() in rooms } }.getOrDefault(emptyList())
    /** O painel da TV está à mostra porque a pessoa o pediu: o launcher não passa à frente dele. */
    private var guest = false
    private var homeAt = -10_000L

    /** Em algumas TVs, o painel mora num aplicativo só dele, e não no da tela inicial. */
    private fun panelOf(window: String?) = window != null && window in boards && (hub.store.now.quickKey && hub.ready)

    /** Esta janela é a tela inicial da TV? Há TVs com mais de uma, como a do modo básico, e só uma delas atende o botão Início: as outras se reconhecem pelo nome. */
    private fun homely(window: String?) = window != null && (window in homes || !named(window) && Morning.homely(window))

    /** A própria TV chama esta janela de painel. */
    private fun named(window: String?) = window != null && (window in boards || BOARD.containsMatchIn(window.substringAfterLast('.')))

    /** Esta janela da TV é o painel dela? Pelo nome que a TV anuncia ou, se ela não anuncia nenhum, por ter aparecido sem ninguém apertar Início. [behind] é quem estava na frente. */
    private fun board(window: String?, behind: String?): Boolean {
        if (window == null || homely(window) || !hub.store.now.quickKey || !hub.ready) return false
        if (named(window)) return true
        val now = android.os.SystemClock.elapsedRealtime()
        // Por cima de um jogo ou de um aplicativo vale o mesmo: uma tela da TV que não é a inicial dela, sem ninguém apertar Início, é o painel.
        return homes.isNotEmpty() && window.contains('.') && !window.startsWith("android.") && now - homeAt > 2_500 && (MainActivity.visible || now - MainActivity.leftAt < 1_200 || behind.let { it != null && it != packageName && !hub.tv.stock(it) })
    }

    private var tradeAt = -10_000L
    /** O painel da TV está saindo para o nosso entrar. */
    private var swapping = false
    private fun shows(pkg: String?) = pkg != null && runCatching { getWindows().any { it.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION && it.root?.packageName?.toString() == pkg } }.getOrDefault(false)
    /** Mostra o nosso painel, sem fechá-lo se ele já estiver aberto. */
    private fun showPanel() { if (MainActivity.visible) hub.events.tryEmit(com.fglauncher.app.UiEvent.Board) else if (panel == null) togglePanel() }

    /**
     * O painel da TV abriu no lugar do nosso: sai um, entra o outro, e quem estava atrás continua onde estava. A TV avisa duas vezes da mesma
     * janela, e um segundo Voltar fecharia o aplicativo de trás: por isso só o primeiro aviso conta.
     */
    private fun trade(behind: String?) {
        val now = android.os.SystemClock.elapsedRealtime()
        if (swapping || now - tradeAt < 1_500) return
        // Numa TV ocupada, o toque chega aos dois, e o nosso já pode estar aberto numa janela por cima do dela: o Voltar cairia nele. Ele sai, e volta no fim.
        if (panel != null) { if (!shows(front)) return; closePanel() }
        tradeAt = now; swapping = true
        android.util.Log.i("FG", "o painel da TV abriu: entra o do launcher")
        traded = now
        val board = front
        // Só se pede de novo, uma vez, com o painel da TV na frente quase um segundo depois, e nunca quando o aplicativo de trás é o mesmo que o tem:
        // um Voltar a mais sairia do que a pessoa estava vendo.
        fun swap(step: Int) { main.postDelayed({
            val stays = board != behind && ahead() == board
            // Quem estava atrás voltou à frente, e nem sempre avisa: uma entrada HDMI não avisa. Sem anotar, o launcher ainda se acharia atrás da tela da TV.
            if (!stays && front == board && behind != null) front = behind
            when {
                // A TV dormiu ou acordou no meio da troca: nenhum painel abre sozinho.
                tradeAt != now -> Unit
                instance == null || panel != null -> swapping = false
                stays && step < 5 -> { if (step == 3) back(); swap(step + 1) }
                // O launcher ainda está voltando à frente: aberto agora, o painel iria para uma janela à parte, por cima de um que já podia estar aberto nele.
                !stays && step < 14 && (behind == null || behind == packageName) && !MainActivity.visible && com.fglauncher.app.remote.Front.now == null && (ahead() ?: packageName) == packageName -> swap(step + 1)
                else -> { swapping = false; showPanel() }
            }
        }, 250) }
        // O aviso chega antes de a janela ouvir as teclas, e o Voltar dado nessa hora cai no aplicativo de trás: espera-se o painel estar com o foco
        // das teclas, e por um tempo, maior numa TV que demorou mais a mostrá-lo. Se ele não aparece em mais de um segundo, já se foi: um Voltar às
        // cegas sairia do jogo ou da entrada HDMI.
        var since = -1
        fun push(step: Int) {
            if (tradeAt != now) return
            if (instance == null) { swapping = false; return }
            if (board == behind || !focused(board)) since = -1 else if (since < 0) since = step
            when {
                board == behind && step >= 3 || since >= 0 && step - since >= maxOf(2, since / 2) -> { back(); swap(0) }
                since < 0 && step >= 12 -> swap(0)
                else -> main.postDelayed({ push(step + 1) }, 100)
            }
        }
        push(0)
        tries = 0; main.removeCallbacks(regain); main.postDelayed(regain, 2_200)
    }

    /**
     * De quem é o painel da TV que a pessoa pediu, e quando ela pediu: a primeira janela que aparece depois disso é ele. O aplicativo de trás,
     * [under], retoma o foco por um instante enquanto o nosso painel sai, e numa TV lenta o aviso dele chega depois do pedido: a janela seguinte
     * toma o lugar. Tomado pelo painel, os dois ficavam um por cima do outro no toque seguinte.
     */
    private var board: String? = null
    private var under: String? = null
    private var askedAt = -10_000L
    private fun arrived(pkg: String) { val late = android.os.SystemClock.elapsedRealtime() - askedAt; if (guest && (board == null && late < 5_000 || board == under && late < 3_000)) board = pkg }

    private var quickHeld = false
    private var quickDown = false
    /** Quando o botão de configurações rápidas foi apertado pela última vez. */
    private var quickAt = -60_000L
    private var quickDownAt = -1L
    private var quickLate = false
    /** A tecla esperou tanto por nós que o Android desistiu, e a TV também a recebeu. Ele espera meio segundo. */
    private fun late(e: KeyEvent) = android.os.SystemClock.uptimeMillis() - e.eventTime > 450

    /**
     * Numa TV ocupada, a engrenagem chega ao launcher e à TV, e ela abre o painel dela. Abrir o nosso na mesma hora deixava os dois disputando o
     * Voltar, e sobrava um por cima do outro, ou nenhum. Espera-se o dela aparecer: num toque, ele dá lugar ao nosso; ao segurar, fica. Se ele não
     * vem, vale o que a pessoa pediu, como sempre.
     */
    private fun tardy(long: Boolean) {
        android.util.Log.i("FG", "a engrenagem chegou tarde: a TV também a recebeu")
        val asked = android.os.SystemClock.elapsedRealtime(); val mine = ++turns
        if (long) { under = front; guest = true; board = null; askedAt = asked }
        fun wait(step: Int) { main.postDelayed({
            when {
                instance == null || mine != turns || swapping || asked - tradeAt < 2_500 -> Unit
                long && board != null -> Unit
                step < 9 -> wait(step + 1)
                long -> { guest = false; tvPanel() }
                else -> ourPanel()
            }
        }, 100) }
        wait(0)
    }

    private val quickLong = Runnable { quickHeld = true; if (serve(quickDownAt)) tvPanel() }

    /** Um toque abre o painel do launcher; segurar abre o da TV. */
    private fun quick(e: KeyEvent): Boolean {
        if (e.keyCode !in GEAR || !(hub.store.now.quickKey && hub.ready)) return false
        when (e.action) {
            // Nos primeiros instantes depois de a TV acender, este botão não é da pessoa: é a TV se arrumando. E soltar sem ter apertado não conta.
            KeyEvent.ACTION_DOWN -> if (e.repeatCount == 0) { quickHeld = false; quickDown = !hub.dawn.groggy; quickDownAt = e.downTime; quickLate = late(e); main.removeCallbacks(quickLong); if (quickDown) main.postDelayed(quickLong, 650) }
            KeyEvent.ACTION_UP -> {
                main.removeCallbacks(quickLong)
                if (quickDown && !quickHeld && serve(e.downTime)) { val long = e.eventTime - e.downTime >= 650; if (quickLate || late(e)) tardy(long) else if (long) tvPanel() else ourPanel() }
                quickDown = false
            }
        }
        return true
    }

    /** O painel de fábrica, para quem quer algo que só ele tem. */
    fun tvPanel() {
        // O nosso se recolhe primeiro. Na tela inicial ele não é uma janela à parte, e ficava aberto atrás do da TV.
        val ours = panel != null || sheet != null || MainActivity.visible
        closePanel(); closeSheet(); Overs.closeFive(); Overs.closeStrip(); hub.events.tryEmit(com.fglauncher.app.UiEvent.Fold)
        turns++; under = front; main.postDelayed({
            guest = true; board = null; askedAt = android.os.SystemClock.elapsedRealtime()
            if (!performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)) { guest = false; hub.tv.openSettings() }
        }, if (ours) 220 else 0)
    }

    private var turns = 0
    /**
     * O painel do launcher. Com o da TV aberto, ele sai antes: um Voltar só, dado quando as teclas são mesmo dele, e o nosso entra depois de ele
     * largar a tela, com quem estava atrás de novo na frente.
     */
    private fun ourPanel() {
        // Quem estava atrás só conta quando pode mesmo ter o painel: um Voltar dado a um jogo sairia dele.
        val theirs = board?.takeIf { guest && (it != under || it in rooms || hub.tv.stock(it)) && focused(it) }; val mine = ++turns
        if (guest && theirs == null) android.util.Log.i("FG", "o painel da TV não está com as teclas ($board, atrás $under)")
        // O painel da TV já está saindo, e o nosso entra no lugar dele.
        if (swapping) return
        if (theirs == null) { Actions.run(hub, "panel"); return }
        android.util.Log.i("FG", "o painel da TV dá lugar ao do launcher")
        traded = android.os.SystemClock.elapsedRealtime(); guest = false; board = null; back()
        fun wait(step: Int) { main.postDelayed({
            if (instance == null || mine != turns) return@postDelayed
            val stays = focused(theirs)
            when {
                // Ele tem páginas de dentro, e o Voltar sai de uma de cada vez.
                stays && step in listOf(10, 20) -> { back(); wait(step + 1) }
                stays && step < 30 -> wait(step + 1)
                // O launcher ainda está voltando à frente: aberto agora, o painel iria para uma janela à parte.
                !stays && step < 30 && !MainActivity.visible && (ahead() ?: packageName) == packageName && com.fglauncher.app.remote.Front.now == null -> wait(step + 1)
                else -> { if (front == theirs) front = ahead() ?: front; showPanel() }
            }
        }, 60) }
        wait(0)
    }

    // ---- Botões ----

    private val tracks = HashMap<RemoteButton, Taps>()
    private fun later(ms: Long, what: () -> Unit): () -> Unit { val r = Runnable(what); main.postDelayed(r, ms); return { main.removeCallbacks(r) } }

    /** Os botões personalizados, refeitos só quando a configuração deles muda: esta conta é feita a cada tecla. */
    private var known: List<RemoteButton> = emptyList()
    private var from: Pair<List<Any>, List<Any>>? = null
    private fun buttons(c: Config): List<RemoteButton> {
        if (from?.first !== c.buttons || from?.second !== c.remotes) { known = Keymap.all(c); from = c.buttons to c.remotes }
        return known
    }

    /** Uma tela do launcher veio para a frente. */
    fun entered() { front = packageName; guest = false; door.front(packageName, mine = true, known = false) }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        val code = event.keyCode
        if (com.fglauncher.app.BuildConfig.DEBUG) android.util.Log.i("FGTECLA", "${KeyEvent.keyCodeToString(code)} ${if (event.action == KeyEvent.ACTION_DOWN) "desce" else "sobe"} ${event.repeatCount} aparelho ${event.deviceId}")
        if (hub.pact.refused) return false
        Fluid.pressed()
        if (event.action == KeyEvent.ACTION_UP) com.fglauncher.app.ui.kit.Lead.lifted = event.downTime
        if (hub.vigil.mine(event)) return false
        hub.vigil.touched()
        capture?.let { deliver -> if (code !in STEERING) if (MainActivity.visible) { deliver(event); return true } else if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) capture = null }
        if (Overs.darkKey(event)) return true
        if (zoom.key(event)) return true
        if (hub.nerd.key(event)) return true
        if (code in CHOOSING && event.action == KeyEvent.ACTION_DOWN) door.touched()
        if (Overs.fiveOpen && Overs.fiveKey(event)) return true
        if (pointer != null && !byPhone && pointerKey(event)) return true
        val conf = hub.store.now
        val here = front.orEmpty()
        if (code == KeyEvent.KEYCODE_HOME) { guest = false; homeAt = android.os.SystemClock.elapsedRealtime() }
        if (code in TALKING && event.action == KeyEvent.ACTION_DOWN) heardAt = android.os.SystemClock.elapsedRealtime()
        if (code in GEAR && !hub.dawn.groggy) { quickAt = android.os.SystemClock.elapsedRealtime(); if (!conf.quickSeen && event.deviceId > 0) hub.store.edit { it.copy(quickSeen = true) } }
        val button = Keymap.find(buttons(conf), code, event.scanCode)?.takeIf { !it.paused && here !in conf.plainApps }
        val rules = button?.let { Keymap.rules(conf, it, here) }.orEmpty()
        if (button == null || rules.isEmpty()) {
            if (here !in conf.plainApps && quick(event)) return true
            if (code != KeyEvent.KEYCODE_HOME || !guardsHome(conf)) return false
            when (event.action) {
                KeyEvent.ACTION_DOWN -> if (event.repeatCount == 0) { homeHeld = false; main.removeCallbacks(homeLong); main.postDelayed(homeLong, 650) }
                KeyEvent.ACTION_UP -> { main.removeCallbacks(homeLong); if (!homeHeld) goHome() }
            }
            return true
        }
        // Início continua abrindo o painel rápido ao ser segurado, se ninguém escolheu outra coisa para isso.
        val held = Press.LONG in rules || code == KeyEvent.KEYCODE_HOME && guardsHome(conf)
        val plan = Taps.plan(if (held) rules.keys + Press.LONG else rules.keys, conf.doubleTapMs, conf.longPressMs)
        val taps = tracks.getOrPut(button.copy(name = "", opens = "")) { Taps(::later) }
        when (event.action) {
            KeyEvent.ACTION_DOWN -> if (event.repeatCount == 0) { door.pressed(button, stock = rules[Press.SHORT].let { it == null || it == Keymap.FACTORY }); taps.down(plan) { answer(button, rules, it) } }
            KeyEvent.ACTION_UP -> taps.up(plan) { answer(button, rules, it) }
        }
        return true
    }

    /** Início, de qualquer lugar: vai direto para o começo do launcher, sem a tela original piscar no caminho. Se a TV não
     * entregar esta tecla ao assistente, vale o outro caminho: a tela original aparece, e o launcher passa à frente dela. */
    private fun guardsHome(c: Config) = hub.ready && (c.homeGuard || com.fglauncher.app.remote.Front.now != null)

    private fun answer(b: RemoteButton, rules: Map<Press, String>, press: Press) {
        val action = rules[press]
        if (action != null && action != Keymap.FACTORY) { door.answered(action); Actions.run(hub, action); return }
        if (b.key == KeyEvent.KEYCODE_HOME) { if (press == Press.LONG && action == null) Actions.run(hub, "panel") else goHome(); return }
        // Um toque a mais sem função vale por dois toques do botão original, e não por nenhum.
        hub.scope.launch { repeat(if (press == Press.SHORT || press == Press.LONG) 1 else 2) { Keys.factory(hub, b) } }
    }

    private var homeHeld = false
    /** Segurar Início abre o painel rápido por cima do que estiver aberto, como nas TVs com Google. */
    private val homeLong = Runnable { homeHeld = true; Actions.run(hub, "panel") }

    /** O termo foi recusado ou aceito: o que está por cima da tela sai, ou volta. */
    fun hush() { fold(); updateFilter() }

    /** Recolhe tudo o que está por cima da tela. */
    fun fold() { closePanel(); closeSheet(); Overs.closeFive(); Overs.closeStrip() }

    /** A TV acendeu. Se ela trouxe a tela de fábrica, o launcher volta ao lugar dele, com ou sem aviso do Android. */
    fun dawned() { quickDown = false; guest = false; swapping = false; tradeAt = -10_000L; turns++; tries = 0; main.removeCallbacks(quickLong); main.removeCallbacks(homeLong); main.removeCallbacks(regain); main.postDelayed(regain, 1_300) }

    private fun goHome() {
        closePanel(); closeSheet(); Overs.closeFive(); Overs.closeStrip()
        MainActivity.current?.takeIf { MainActivity.visible }?.press(KeyEvent.KEYCODE_HOME) ?: Actions.home(this)
    }

    // ---- Gestos do sistema ----

    fun back() = performGlobalAction(GLOBAL_ACTION_BACK)
    fun recents() = performGlobalAction(GLOBAL_ACTION_RECENTS)
    /** Um toque longo no item em foco do aplicativo aberto, ou no pedaço dele que aceita um. */
    fun holdFocus(): Boolean {
        var n = findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
        repeat(4) { if (n.isLongClickable) return n.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK); n = n.parent ?: return false }
        return false
    }
    fun powerDialog() = performGlobalAction(GLOBAL_ACTION_POWER_DIALOG)
    fun lockScreen(): Boolean = Build.VERSION.SDK_INT >= 28 && performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)

    /** Aperta o OK, ou toca num canto da tela nos Android mais antigos, para a TV saber que está em uso: ver [Vigil]. */
    fun nudge(): Boolean = if (Build.VERSION.SDK_INT >= 33) performGlobalAction(GLOBAL_ACTION_DPAD_CENTER) else {
        val stroke = GestureDescription.StrokeDescription(Path().apply { moveTo(2f, 2f) }, 0, 40)
        dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }

    fun tap(x: Float, y: Float) {
        val stroke = GestureDescription.StrokeDescription(Path().apply { moveTo(x, y) }, 0, 60)
        dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }

    // ---- Escrever nos aplicativos ----

    /** Um campo de texto aberto em outro aplicativo. Só o nome do aplicativo e a dica do campo; o que está escrito nele não é lido. */
    class Field(val id: String, val app: String, val hint: String, val secret: Boolean)

    fun field(): Field? {
        val n = editable() ?: return null
        val pkg = n.packageName?.toString().orEmpty()
        if (pkg == packageName) return null
        return Field("c" + n.hashCode().toString(36), hub.apps.labelOf(pkg), n.hintText?.toString().orEmpty().take(80), n.isPassword)
    }

    /**
     * O campo em uso. Nem todo aplicativo o entrega pelo caminho comum: alguns só o mostram em outra janela, e outros não marcam
     * o foco de digitação. Aí vale o único campo editável da tela.
     */
    private fun editable(): AccessibilityNodeInfo? {
        findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.takeIf { it.isEditable }?.let { return it }
        val roots = runCatching { getWindows().filter { it.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION }.mapNotNull { it.root } }.getOrDefault(emptyList()).ifEmpty { listOfNotNull(rootInActiveWindow) }
        roots.firstNotNullOfOrNull { r -> r.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.takeIf { it.isEditable } }?.let { return it }
        val found = ArrayList<AccessibilityNodeInfo>(); val line = ArrayDeque(roots); var seen = 0
        while (line.isNotEmpty() && seen++ < 500 && found.size < 2) { val n = line.removeFirst(); if (n.isEditable && n.isVisibleToUser) found += n; for (c in 0 until n.childCount) n.getChild(c)?.let(line::add) }
        return found.firstOrNull { it.isFocused } ?: found.singleOrNull()
    }

    /** Do Android 13 em diante, o assistente pode escrever como um teclado escreve, o que serve até a páginas da internet. */
    private fun connection() = if (Build.VERSION.SDK_INT < 33) null else inputMethod?.takeIf { it.currentInputStarted && (it.currentInputEditorInfo?.inputType ?: 0) != 0 }?.currentInputConnection

    /** Troca o texto do campo aberto. Com [finish], também aperta o "ir" do teclado. */
    fun typeText(text: String, finish: Boolean = false): Boolean {
        val node = editable()
        val done = node != null && fill(node, text) || Build.VERSION.SDK_INT >= 33 && connection()?.let { it.deleteSurroundingText(4_000, 4_000); it.commitText(text, 1, null); true } == true
        if (done && finish && Build.VERSION.SDK_INT >= 30 && node?.isMultiLine == false) node.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
        return done
    }

    /** Escreve e confere. Há aplicativos que respondem que sim e não escrevem nada. */
    private fun fill(node: AccessibilityNodeInfo, text: String): Boolean {
        if (!node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text) })) return false
        if (node.isPassword || connection() == null) return true
        android.os.SystemClock.sleep(70)
        node.refresh()
        return node.text?.toString().orEmpty().trim() == text.trim()
    }

    /** Põe o texto onde está o cursor, sem apagar o que já havia. */
    fun paste(text: String): Boolean {
        if (Build.VERSION.SDK_INT >= 33) connection()?.let { it.commitText(text, 1, null); return true }
        val node = editable() ?: return false
        if (node.performAction(AccessibilityNodeInfo.ACTION_PASTE)) return true
        return fill(node, (if (node.isShowingHintText) "" else node.text?.toString().orEmpty()) + text)
    }

    fun screenshot(file: File): Boolean {
        if (Build.VERSION.SDK_INT < 30) return false
        takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
            override fun onSuccess(result: ScreenshotResult) {
                val bitmap = Bitmap.wrapHardwareBuffer(result.hardwareBuffer, result.colorSpace) ?: return
                hub.scope.launch(Dispatchers.IO) { runCatching { file.outputStream().use { bitmap.soft { b -> b.compress(Bitmap.CompressFormat.PNG, 100, it) } } } }
            }
            override fun onFailure(error: Int) = Unit
        })
        return true
    }

    // ---- Filtro de imagem ----

    private fun params(touch: Boolean = false, focus: Boolean = false, w: Int = WindowManager.LayoutParams.MATCH_PARENT, h: Int = WindowManager.LayoutParams.MATCH_PARENT) = WindowManager.LayoutParams(
        w, h, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or
            (if (focus) 0 else WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) or (if (touch) 0 else WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE),
        PixelFormat.TRANSLUCENT,
    )

    private var shade = 0f

    fun sleepShade(amount: Float) { shade = amount; main.post(::updateFilter) }

    private fun updateFilter() {
        val c = hub.store.now
        val warmth = c.warmth * if (c.warmAuto) nightFactor() else 1f
        if (warmth < 1 && c.dim == 0 && shade == 0f || hub.pact.refused) {
            filter?.let { runCatching { windows.removeView(it) } }
            filter = null
            return
        }
        val view = filter ?: FilterView(this).also { filter = it; runCatching { windows.addView(it, params()) } }
        view.set(warmth / 100f, maxOf(c.dim / 100f, shade))
    }

    /** Sobe das 18h às 20h, fica cheia até as 5h e some até as 7h. */
    private fun nightFactor(): Float {
        val now = java.util.Calendar.getInstance()
        val h = now.get(java.util.Calendar.HOUR_OF_DAY) + now.get(java.util.Calendar.MINUTE) / 60f
        return when { h >= 20 || h < 5 -> 1f; h >= 18 -> (h - 18) / 2; h < 7 -> (7 - h) / 2; else -> 0f }
    }

    // ---- Ponteiro ----

    internal val clicker by lazy { Clicker(this, hub) }
    private var clicking: Job? = null

    // ---- O celular como trackpad ----

    /** O ponteiro está sendo movido pelo celular: as setas do controle continuam sendo setas. */
    private var byPhone = false
    private val padRest = Runnable { padLeave() }

    private fun padWake(): Boolean {
        if (pointer == null) { togglePointer(quiet = true); byPhone = pointer != null }
        if (direction == null) pointerParams?.let { if (it.x != px.toInt() || it.y != py.toInt()) { px = it.x.toFloat(); py = it.y.toFloat() } }
        main.removeCallbacks(padRest); if (byPhone) main.postDelayed(padRest, 9_000)
        return pointer != null
    }

    fun padLeave() { main.removeCallbacks(padRest); if (byPhone) { byPhone = false; if (pointer != null) togglePointer() } }

    fun padMove(dx: Float, dy: Float) {
        if (!padWake()) return
        val lp = pointerParams ?: return; val view = pointer ?: return; val m = resources.displayMetrics
        px = (px + dx).coerceIn(-tip, m.widthPixels - tip - 2f); py = (py + dy).coerceIn(-tip, m.heightPixels - tip - 2f)
        lp.x = px.toInt(); lp.y = py.toInt(); runCatching { windows.updateViewLayout(view, lp) }; if (zoom.on) zoom.trail(px + tip, py + tip)
        if (dragged) drag(false)
    }
    fun padClick() { if (padWake()) { pointer?.pulse(); mouse { x, y -> click(x, y) } } }
    fun padHold() { if (padWake()) { pointer?.pulse(); mouse { x, y -> hold(x, y) } } }
    fun padScroll(dx: Int, dy: Int) { if (padWake()) mouse { x, y -> scroll(x, y, dx, dy) } }

    private var dragged = false
    private var stroke: GestureDescription.StrokeDescription? = null
    private var dragX = 0f; private var dragY = 0f; private var flying = false

    fun padDrag(on: Boolean) { if (!padWake()) return; if (on == dragged) return; if (on) { dragged = true; stroke = null; dragX = px + tip; dragY = py + tip; drag(false) } else { dragged = false; drag(true) } }

    /** Um arrasto em pedaços: cada um vai até onde o dedo está e diz que ainda não acabou. */
    private fun drag(end: Boolean) {
        if (flying) { if (end) main.postDelayed({ drag(true) }, 30); return }
        val x = px + tip; val y = py + tip; val path = Path().apply { moveTo(zoom.seenX(dragX), zoom.seenY(dragY)); lineTo(zoom.seenX(x), zoom.seenY(y)) }
        val next = runCatching { stroke?.continueStroke(path, 0, 40, !end) ?: GestureDescription.StrokeDescription(path, 0, 40, !end) }.getOrNull() ?: return
        dragX = x; dragY = y; flying = true; stroke = if (end) null else next
        val sent = dispatchGesture(GestureDescription.Builder().addStroke(next).build(), object : GestureResultCallback() {
            override fun onCompleted(g: GestureDescription?) { flying = false; if (dragged && hypot(px + tip - dragX, py + tip - dragY) > 1f) drag(false) }
            override fun onCancelled(g: GestureDescription?) { flying = false; stroke = null }
        }, main)
        if (!sent) { flying = false; stroke = null }
    }

    /** A pinça num aplicativo: dois dedos que se afastam ou se aproximam em volta do ponteiro. */
    fun padPinch(by: Float) {
        if (!padWake()) return
        val m = resources.displayMetrics; val near = m.widthPixels * 0.05f; val far = (near * by.coerceIn(0.25f, 4f)).coerceIn(m.widthPixels * 0.012f, m.widthPixels * 0.2f)
        val x = zoom.seenX(px + tip).coerceIn(m.widthPixels * 0.22f, m.widthPixels * 0.78f); val y = zoom.seenY(py + tip)
        fun finger(s: Int) = GestureDescription.StrokeDescription(Path().apply { moveTo(x + s * near, y); lineTo(x + s * far, y) }, 0, 260)
        dispatchGesture(GestureDescription.Builder().addStroke(finger(-1)).addStroke(finger(1)).build(), null, null)
    }

    fun erase(n: Int) {
        if (Build.VERSION.SDK_INT >= 33) connection()?.let { it.deleteSurroundingText(n, 0); return }
        val node = editable() ?: return
        fill(node, (if (node.isShowingHintText) "" else node.text?.toString().orEmpty()).dropLast(n))
    }

    fun togglePointer(quiet: Boolean = false) {
        byPhone = false
        pointer?.let { runCatching { windows.removeView(it) }; pointer = null; direction = null; passing = false; main.removeCallbacks(holdClick); main.removeCallbacks(looker); watch(false); return }
        val size = (46 * resources.displayMetrics.density).toInt()
        val lp = params(w = size, h = size).apply { gravity = Gravity.TOP or Gravity.START; x = resources.displayMetrics.widthPixels / 2; y = resources.displayMetrics.heightPixels / 2 }
        pointerParams = lp
        pointer = PointerView(this).also { runCatching { windows.addView(it, lp) } }
        watch(true)
        if (!quiet) { glance(); hub.toast(com.fglauncher.app.core.t("Setas movem, OK clica, canal +/- rola, Voltar sai")) }
    }

    /** Só com o ponteiro na tela o assistente fica sabendo que algo mudou nela: é assim que vê se o clique deu resultado. */
    private fun watch(on: Boolean) = runCatching {
        serviceInfo = serviceInfo.apply {
            val more = AccessibilityEvent.TYPE_WINDOWS_CHANGED or AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED or AccessibilityEvent.TYPE_VIEW_SCROLLED
            eventTypes = if (on) eventTypes or more else eventTypes and more.inv()
            flags = if (on) flags or AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS else flags and AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS.inv()
        }
    }

    /** Põe o ponteiro num ponto da tela. */
    fun pointAt(x: Float, y: Float) {
        val lp = pointerParams ?: return
        val view = pointer ?: return
        px = x - tip; py = y - tip; lp.x = px.toInt(); lp.y = py.toInt()
        runCatching { windows.updateViewLayout(view, lp) }; glance()
    }

    /** A ponta da seta, dentro do desenho dela. */
    private val tip get() = 2 * resources.displayMetrics.density

    private fun mouse(what: suspend Clicker.(Float, Float) -> Unit) {
        val lp = pointerParams ?: return
        val x = lp.x + tip; val y = lp.y + tip; val last = clicking
        clicking = hub.scope.launch { last?.join(); clicker.what(x, y) }
    }

    /** O OK que está sendo apertado foi direto para o aplicativo. */
    private var passing = false
    /** Nos Androids que não deixam apertar o OK pela pessoa, o ponteiro parado já vai olhando em cima do que está. */
    private val looker = object : Runnable {
        override fun run() {
            val lp = pointerParams
            if (pointer == null || lp == null) return
            if (direction == null && !passing && !pressing) { val x = lp.x + tip; val y = lp.y + tip; hub.scope.launch { clicking?.join(); clicker.ready(x, y) } }
            main.postDelayed(this, 250)
        }
    }
    private fun glance() { if (Build.VERSION.SDK_INT < 33 && !byPhone) { main.removeCallbacks(looker); main.post(looker) } }

    private var pressing = false
    private val holdClick = Runnable { if (pressing) { pressing = false; pointer?.pulse(); mouse { x, y -> hold(x, y) } } }

    /** Empurrar o ponteiro contra a borda rola a tela para aquele lado: nem todo controle tem os botões de canal. */
    private var pushed = 0f

    /**
     * Uma tecla que é do ponteiro e mesmo assim chegou à tela do launcher. O Android só espera meio segundo pela resposta do
     * assistente; se a TV estava ocupada, ele entrega a tecla também a quem está na frente, e o OK valeria duas vezes.
     */
    fun owns(e: KeyEvent) = (pointer != null || zoom.mode == Zoom.Mode.MOVE) && e.deviceId > 0 && e.keyCode in POINTING

    private var held = 0f
    private var tick = 0L
    private var px = 0f
    private var py = 0f

    private fun pointerKey(e: KeyEvent): Boolean {
        val lp = pointerParams ?: return false
        val view = pointer ?: return false
        val dx = when (e.keyCode) { KeyEvent.KEYCODE_DPAD_LEFT -> -1; KeyEvent.KEYCODE_DPAD_RIGHT -> 1; else -> 0 }
        val dy = when (e.keyCode) { KeyEvent.KEYCODE_DPAD_UP -> -1; KeyEvent.KEYCODE_DPAD_DOWN -> 1; else -> 0 }
        val down = e.action == KeyEvent.ACTION_DOWN
        if (dx != 0 || dy != 0) {
            if (!down) { direction = null; glance() }
            else if (direction != dx to dy) {
                // Trocar de seta sem soltar mantém parte do embalo.
                held = if (direction == null) 0f else held * 0.5f
                if (direction == null) { px = lp.x.toFloat(); py = lp.y.toFloat(); tick = 0L; Choreographer.getInstance().postFrameCallback(glide) }
                direction = dx to dy
            }
            return true
        }
        return when (e.keyCode) {
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                main.removeCallbacks(holdClick)
                if (down && e.repeatCount == 0 && !pressing && clicker.raw(lp.x + tip, lp.y + tip)) passing = true
                if (passing) { if (!down) { passing = false; view.pulse() }; return false }
                if (!down) { if (pressing) { view.pulse(); mouse { x, y -> click(x, y) } }; pressing = false }
                else if (e.repeatCount == 0) { pressing = true; main.postDelayed(holdClick, 620) }
                else if (pressing) main.postDelayed(holdClick, (620 - (e.eventTime - e.downTime)).coerceAtLeast(0))
                true
            }
            KeyEvent.KEYCODE_BACK -> { if (!down) togglePointer(); true }
            KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_PAGE_UP -> { if (!down) mouse { x, y -> scroll(x, y, 0, -1) }; true }
            KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_PAGE_DOWN -> { if (!down) mouse { x, y -> scroll(x, y, 0, 1) }; true }
            else -> false
        }
    }

    private var direction: Pair<Int, Int>? = null

    /**
     * O ponteiro anda por tempo, não por quadro: a velocidade é a mesma numa TV rápida ou lenta, em 1080p ou em 4K. Um toque
     * dá um passo curto, para acertar o alvo; segurando, em menos de meio segundo ele chega ao ritmo de atravessar a tela
     * inteira em pouco mais de meio segundo.
     */
    private val glide = object : Choreographer.FrameCallback {
        override fun doFrame(now: Long) {
            val (dx, dy) = direction ?: return
            val lp = pointerParams ?: return
            val view = pointer ?: return
            val dt = if (tick == 0L) 0.016f else ((now - tick) / 1e9f).coerceIn(0.004f, 0.08f)
            tick = now; held += dt
            val k = (held / 0.42f).coerceAtMost(1f)
            val m = resources.displayMetrics
            val step = m.widthPixels * (0.24f + 1.36f * k * k) * dt * hub.store.now.pointerSpeed / 100f
            val fromX = px; val fromY = py
            px = (px + dx * step).coerceIn(-tip, m.widthPixels - tip - 2f)
            py = (py + dy * step).coerceIn(-tip, m.heightPixels - tip - 2f)
            pushed = if (px == fromX && py == fromY) pushed + dt else 0f
            if (pushed > 0.3f) { pushed = -0.35f; mouse { x, y -> scroll(x, y, dx, dy) } }
            lp.x = px.toInt(); lp.y = py.toInt()
            runCatching { windows.updateViewLayout(view, lp) }; if (zoom.on) zoom.trail(px + tip, py + tip)
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    // ---- Janelas flutuantes ----

    fun togglePanel() {
        panel?.let { it.close(); panel = null; return }
        val lp = params(touch = true, focus = true)
        panel = OverlayWindow(this, windows, lp, onBack = ::closePanel) { CentralPanel(hub, floating = true, onClose = ::closePanel) }
    }

    private var rehearsal: OverlayWindow? = null

    /** O ensaio invisível do painel rápido, para a primeira vez dele não demorar: ver [Overs.warm]. */
    fun warmPanel() {
        if (panel != null || hub.cine.state.value.phone != null) return
        val w = OverlayWindow(this, windows, params().apply { alpha = 0f }) { CentralPanel(hub, floating = true, onClose = {}) }
        rehearsal = w
        main.postDelayed({ w.close(); if (rehearsal === w) rehearsal = null }, 1_400)
    }

    internal val panelOpen: Boolean get() = panel != null

    private var sheet: OverlayWindow? = null
    /** Há uma janela nossa por cima de outro aplicativo. */
    internal val floating: Boolean get() = panel != null || sheet != null
    /** Uma janela do launcher por cima do que estiver aberto, sem tirar a pessoa de onde está. */
    fun float(content: @androidx.compose.runtime.Composable (close: () -> Unit) -> Unit) {
        closePanel(); closeSheet()
        sheet = OverlayWindow(this, windows, params(touch = true, focus = true), onBack = ::closeSheet) { com.fglauncher.app.ui.FloatingSheet(hub, ::closeSheet, content) }
    }
    fun closeSheet() { sheet?.close(); sheet = null }

    /** Uma placa por cima de tudo, que não recebe o foco nem o toque. */
    internal fun plaque(place: (WindowManager.LayoutParams) -> Unit, content: @androidx.compose.runtime.Composable () -> Unit) = OverlayWindow(this, windows, params().also(place), content = content)

    fun closePanel() { panel?.close(); panel = null }

    fun floatCamera(c: Camera) {
        val open = camera
        camera = null
        open?.close()
        if (open != null) return
        val d = resources.displayMetrics
        val lp = params(w = (d.widthPixels * 0.30f).toInt(), h = (d.widthPixels * 0.30f * if (c.dual && c.lens == com.fglauncher.app.core.Lens.BOTH) 1.125f else 0.5625f).toInt())
            .apply { gravity = Gravity.BOTTOM or Gravity.END; x = (28 * d.density).toInt(); y = (28 * d.density).toInt() }
        camera = OverlayWindow(this, windows, lp) { FloatingCamera(hub, c) }
    }

    fun showNotice(n: Notice) {
        notice?.close()
        val d = resources.displayMetrics; val spot = hub.store.now.noticeSpot
        val lp = params(w = (400 * d.density).toInt(), h = WindowManager.LayoutParams.WRAP_CONTENT).apply {
            x = (30 * d.density).toInt(); y = (26 * d.density).toInt()
            gravity = when (spot) { "topleft" -> Gravity.TOP or Gravity.LEFT; "bottomright" -> Gravity.BOTTOM or Gravity.RIGHT; "bottomleft" -> Gravity.BOTTOM or Gravity.LEFT; else -> Gravity.TOP or Gravity.RIGHT }
            // Numa tela do launcher há botões no alto: o aviso entra mais baixo e mais estreito, onde não cobre nenhum.
            if (spot == "auto" && com.fglauncher.app.remote.Front.now != null) {
                width = (350 * d.density).toInt(); gravity = Gravity.TOP or Gravity.LEFT
                val (px, py) = Vacant.find(width.toFloat(), 64 * d.density, d.widthPixels.toFloat(), d.heightPixels.toFloat(), Vacant.taken(), 24 * d.density)
                x = px.toInt(); y = py.toInt()
            }
        }
        val window = OverlayWindow(this, windows, lp) { NoticeToast(hub, n, slim = spot == "auto" && com.fglauncher.app.remote.Front.now != null) }
        notice = window
        main.postDelayed({ if (notice === window) { window.close(); notice = null } }, hub.store.now.noticeSeconds * 1000L)
    }

    /** Onde está o aviso que surgiu na tela, para os testes. */
    internal fun noticeBox(): Patch? = notice?.box()

    companion object {
        @Volatile var instance: HelperService? = null
            private set
        @Volatile private var traded = -10_000L
        /** O painel da TV está dando lugar ao do launcher neste instante. */
        val trading get() = android.os.SystemClock.elapsedRealtime() - traded < 2_500
        /** Como os painéis de TV costumam se chamar por dentro. */
        private val BOARD = Regex("dashboard|quick.?setting|quick.?panel|notification|side.?panel|control.?center", RegexOption.IGNORE_CASE)
        /** Os nomes que o botão de configurações rápidas tem no Android. */
        private val GEAR = setOf(KeyEvent.KEYCODE_NOTIFICATION, KeyEvent.KEYCODE_SETTINGS)
        private var served = -1L
        /**
         * Este aperto da engrenagem, contado pela hora em que ela desceu, ainda não foi atendido? O Android só espera meio segundo pela resposta do
         * assistente: numa TV ocupada, ele entrega a tecla também à tela da frente. Na inicial, o painel abria e se fechava no mesmo toque; ao
         * segurar, abriam o da TV e o nosso.
         */
        fun serve(downAt: Long): Boolean { if (downAt == served) return false; served = downAt; return true }
        /** O botão de voz, com os três nomes que os fabricantes lhe dão. */
        private val TALKING = setOf(KeyEvent.KEYCODE_ASSIST, KeyEvent.KEYCODE_VOICE_ASSIST, KeyEvent.KEYCODE_SEARCH)
        /** As teclas que andam pela tela de escolha de botões. */
        val STEERING = setOf(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_BACK)
        /** As que abrem ou fecham o que está na tela: depois delas, um aplicativo que aparece foi escolhido pela pessoa. */
        private val CHOOSING = setOf(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ASSIST, KeyEvent.KEYCODE_VOICE_ASSIST, KeyEvent.KEYCODE_SEARCH)
        private val POINTING = setOf(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_PAGE_DOWN)
    }
}

/** Uma camada âmbar e outra preta por cima de tudo. Sem GPU extra: só duas cores com transparência. */
@SuppressLint("ViewConstructor")
private class FilterView(service: AccessibilityService) : View(service) {
    private var warm = 0
    private var dark = 0
    fun set(warmth: Float, dim: Float) {
        warm = android.graphics.Color.argb((warmth * 105).toInt().coerceIn(0, 160), 255, 138, 40)
        dark = android.graphics.Color.argb((dim * 225).toInt().coerceIn(0, 250), 0, 0, 0)
        invalidate()
    }
    override fun onDraw(canvas: android.graphics.Canvas) {
        canvas.drawColor(warm)
        canvas.drawColor(dark)
    }
}

@SuppressLint("ViewConstructor")
private class PointerView(service: AccessibilityService) : View(service) {
    private val d = resources.displayMetrics.density
    private val fill = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE; setShadowLayer(4 * d, 0f, 2 * d, 0x99000000.toInt()) }
    private val edge = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF2A1B12.toInt(); style = android.graphics.Paint.Style.STROKE; strokeWidth = 1.6f * d; strokeJoin = android.graphics.Paint.Join.ROUND }
    private val ring = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFE4AB6B.toInt(); style = android.graphics.Paint.Style.STROKE; strokeWidth = 2.5f * d }
    private var wave = 0f
    private val shape = Path().apply { moveTo(2 * d, 2 * d); lineTo(2 * d, 22 * d); lineTo(7.4f * d, 17f * d); lineTo(11 * d, 25 * d); lineTo(14.6f * d, 23.4f * d); lineTo(11.2f * d, 15.6f * d); lineTo(18 * d, 15.2f * d); close() }

    init { setLayerType(LAYER_TYPE_SOFTWARE, null) }

    fun pulse() {
        android.animation.ValueAnimator.ofFloat(0f, 1f).apply { duration = 260; addUpdateListener { wave = it.animatedValue as Float; invalidate() } }.start()
    }

    override fun onDraw(canvas: android.graphics.Canvas) {
        if (wave > 0f && wave < 1f) { ring.alpha = ((1 - wave) * 255).toInt(); canvas.drawCircle(4 * d, 4 * d, hypot(4 * d, 4 * d) + wave * 22 * d, ring) }
        canvas.drawPath(shape, fill)
        canvas.drawPath(shape, edge)
    }
}
