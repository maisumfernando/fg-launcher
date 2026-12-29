package com.fglauncher.app

import android.app.Application
import android.content.Context
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import com.fglauncher.app.core.Http
import com.fglauncher.app.core.I18n
import com.fglauncher.app.core.Store
import com.fglauncher.app.data.AerialRepo
import com.fglauncher.app.data.AppsRepo
import com.fglauncher.app.data.PhotoRepo
import com.fglauncher.app.data.WeatherRepo
import com.fglauncher.app.files.FilesRepo
import com.fglauncher.app.iptv.IptvRepo
import com.fglauncher.app.remote.PhonePanel
import com.fglauncher.app.system.Net
import com.fglauncher.app.system.SleepTimer
import com.fglauncher.app.system.Tv
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.io.File

/** O que a interface precisa abrir quando o pedido vem de fora dela: um botão do controle, o celular, um atalho. */
sealed class UiEvent {
    data class Open(val place: Place) : UiEvent()
    data class Toast(val text: String) : UiEvent()
    data class Text(val text: String) : UiEvent()
    data object Calm : UiEvent()
    /** Recolhe o painel rápido, se ele estiver aberto. */
    data object Fold : UiEvent()
    /** Mostra o painel rápido. Se ele já estiver aberto, fica como está: [Open] o fecharia. */
    data object Board : UiEvent()
    /** Uma janela pronta, para abrir por cima da tela em que a pessoa estiver. */
    class Show(val content: @androidx.compose.runtime.Composable (close: () -> Unit) -> Unit) : UiEvent()
}

enum class Place { HOME, APPS, AMBIENT, SETTINGS, CENTRAL, SEARCH, PHONE, SPEED, SUPPORT }

/** As peças do launcher, criadas uma vez e compartilhadas pela tela, pelos serviços e pela proteção de tela. */
class Hub(val app: Context) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + CoroutineExceptionHandler { _, e -> android.util.Log.w("FG", "tarefa", e) })
    val store = Store(app)
    val events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 16)
    /** Lugar pedido enquanto a tela inicial ainda não estava aberta. */
    val pending = MutableStateFlow<Place?>(null)
    /** Quando se pediu a proteção de tela de dentro de outro aplicativo: ela abre assim que o launcher chega à frente. */
    @Volatile var calmAt = 0L

    /** A resposta da pessoa ao termo de uso, nesta TV. */
    val pact = com.fglauncher.app.system.Pact(app)
    /** O launcher já foi configurado e pode agir por conta própria. Quem recusou o termo não é trazido de volta para ele, nem tem os botões mudados. */
    val ready: Boolean get() = store.now.onboarded && !pact.refused
    /** A tela inicial é a que está à mostra, e não a do primeiro uso nem a do termo. */
    val home: Boolean get() = store.now.onboarded && pact.open

    val tv = Tv(app, store, scope, pact)
    val net = Net(app, tv)
    val apps = AppsRepo(app, store, scope)
    /** O que se assistiu há pouco. */
    val watch by lazy { com.fglauncher.app.data.WatchRepo(this) }
    val weather = WeatherRepo(store, scope)
    val photos = PhotoRepo(app, store)
    val aerial = AerialRepo(app, store)
    val iptv = IptvRepo(app, store)
    val files = FilesRepo(app)
    val sleep = SleepTimer(app, tv, scope)
    /** Quem diz à TV que ela está em uso, com música tocando ou com os vídeos aéreos na tela. */
    val vigil = com.fglauncher.app.system.Vigil(this)
    /** A hora em que a TV acende, e o que se abre com ela. */
    val dawn by lazy { com.fglauncher.app.system.Dawn(this) }
    /** Os fones, as caixas de som e os controles Bluetooth desta TV. */
    val blue by lazy { com.fglauncher.app.system.Blue(this) }
    /** O que este aparelho tem: menus de peças que faltam não aparecem. */
    val device by lazy { com.fglauncher.app.system.Device(this) }
    /** O que está passando na tela, em números, para quem gosta deles. */
    val nerd by lazy { com.fglauncher.app.system.Nerd(this) }
    /** As versões novas do launcher. */
    val updater by lazy { com.fglauncher.app.system.Updater(this) }
    /** Onde a pessoa parou em cada documento. */
    val readings by lazy { com.fglauncher.app.pdf.Readings(this) }
    val decks by lazy { com.fglauncher.app.slides.DeckNotes(this) }
    val phone by lazy { PhonePanel(this) }
    /** Os campeonatos de futebol, e quem avisa dos jogos. */
    val football by lazy { com.fglauncher.app.football.FootballRepo(app, scope) }
    val pitch by lazy { com.fglauncher.app.football.FootballWatch(this) }
    /** As cotações, e quem avisa dos preços. */
    private val trade = lazy { com.fglauncher.app.tools.Drawer.open(app); com.fglauncher.app.market.MarketRepo({ app.filesDir }, scope).apply { patience = com.fglauncher.app.core.Patience(android.os.SystemClock::elapsedRealtime); awake = { com.fglauncher.app.remote.Front.now != null }; funds.shelf = { app.assets.open("fundos.txt").bufferedReader().use { it.readText() } } } }
    val market by trade
    val bells by lazy { com.fglauncher.app.market.MarketWatch(this) }
    /** A TV acendeu, ou uma tela do launcher voltou à frente. Quem nunca usou as Cotações não as carrega por causa disto. */
    fun glance() { weather.look(); if (trade.isInitialized()) market.look() }
    /** As câmeras de segurança em miniatura, na tela inicial. */
    val previews by lazy { com.fglauncher.app.camera.Previews(this) }
    /** A câmera do FG Cine nesta TV. */
    val cine by lazy { com.fglauncher.app.cine.Cine(this) }
    private val table = lazy { com.fglauncher.app.desk.Desk(this) }
    /** A mesa do modo desktop. Quem nunca a abre não paga nada por ela. */
    val desk by table
    /** Um aplicativo aberto pela mesa está na frente: o botão Início volta para ela. */
    val deskAway: Boolean get() = table.isInitialized() && desk.away
    /** Uma tela cheia do launcher está se fechando. Se foi a mesa que a abriu, a mesa volta à frente; sem isso, o Android mostrava a tela inicial. */
    fun backToDesk(what: String): Boolean {
        if (what.isEmpty() || !table.isInitialized() || desk.lent != what) return false
        desk.lent = ""; desk.away = false; com.fglauncher.app.desk.Desk.enter(this); return true
    }

    /** Um aviso curto. Com o launcher na tela, é ele quem mostra; por cima de outro aplicativo, o próprio Android. */
    fun toast(text: String) {
        if (com.fglauncher.app.remote.Front.now != null) events.tryEmit(UiEvent.Toast(text))
        else android.os.Handler(android.os.Looper.getMainLooper()).post { runCatching { android.widget.Toast.makeText(app, text, android.widget.Toast.LENGTH_LONG).show() } }
    }

    /** Logo depois de uma troca de versão, uma vez. Com o termo na tela, espera por ele. */
    fun news() { if (pact.open && updater.fresh()) toast(com.fglauncher.app.core.t("FG Launcher atualizado para a {0}. O que mudou está em Ajustes, Atualizações.", BuildConfig.VERSION_NAME)) }

    companion object {
        @Volatile private var instance: Hub? = null
        fun get(context: Context): Hub = instance ?: synchronized(this) { instance ?: Hub(context.applicationContext).also { instance = it } }
    }
}

class FgApp : Application(), SingletonImageLoader.Factory {
    /** Os acervos abertos pedem que cada programa se identifique; sem isso, recusam as miniaturas. */
    override fun newImageLoader(context: coil3.PlatformContext): ImageLoader = ImageLoader.Builder(context)
        .components { add(OkHttpNetworkFetcherFactory(callFactory = { Http.client })) }
        // As miniaturas da galeria e dos canais. O padrão da biblioteca é um quinto de tudo o que o aplicativo pode usar, e numa TV isso faz falta aos outros.
        .memoryCache { coil3.memory.MemoryCache.Builder().maxSizeBytes((if (com.fglauncher.app.system.Fluid.weak(this)) 24L else 64L) * 1_048_576).build() }
        .crossfade(260).build()

    override fun onCreate() {
        super.onCreate()
        if (com.fglauncher.app.files.Carrier.here()) return
        com.fglauncher.app.system.Upgrade.before(this)
        com.fglauncher.app.system.Falls.watch(this)
        com.fglauncher.app.ui.ArtRoom.attach(this)
        val hub = Hub.get(this)
        I18n.load(this, hub.store.now.language)
        if (hub.store.now.phoneNotices) hub.phone.start()
        hub.vigil.start(); hub.dawn.start()
        hub.scope.launch(Dispatchers.IO) { com.fglauncher.app.system.Falls.stand(this@FgApp) }
        // Quando a versão nova entra com o launcher aberto, o Android também avisa; quem chegar primeiro arruma a casa.
        hub.scope.launch { kotlinx.coroutines.delay(2_500); com.fglauncher.app.system.Upgrade.after(hub, front = false); hub.apps.covers.settle(); kotlinx.coroutines.delay(4_000); hub.news() }
        hub.updater.start()
        hub.nerd.watch()
        hub.blue.listen()
        hub.scope.launch(Dispatchers.IO) { kotlinx.coroutines.delay(4_000); hub.tv.mend(); hub.device.warm() }
        // Os avisos de futebol e os de preço só trabalham para quem os ligou, e nunca atrasam a abertura.
        hub.scope.launch { kotlinx.coroutines.delay(20_000); hub.pitch.start(); hub.bells.start() }
        // A espera pelo FG Cine começa depois que a tela inicial já está de pé.
        hub.scope.launch { kotlinx.coroutines.delay(1_800); hub.store.config.map { it.cineOn }.distinctUntilChanged().collect { on -> if (on) hub.cine.start() else hub.cine.stop() } }
    }
}
