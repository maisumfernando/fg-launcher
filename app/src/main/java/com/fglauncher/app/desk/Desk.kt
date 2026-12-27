package com.fglauncher.app.desk

import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import com.fglauncher.app.Hub
import com.fglauncher.app.core.Store
import com.fglauncher.app.core.t
import com.fglauncher.app.ui.kit.Mola
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import java.io.File

/** O que a pessoa escolheu para o modo desktop. */
@Serializable
data class DeskConf(
    /** Já entrou uma vez: as boas-vindas não aparecem de novo. */
    val met: Boolean = false,
    /** Quem veio de uma versão sem o modo desktop ganha o atalho dele uma vez; se tirar, ele não volta. */
    val known: Boolean = false,
    /** A hora grande que vinha de fábrica na área de trabalho já saiu. Quem a quiser de volta põe o widget, e esse fica. */
    val bare: Boolean = false,
    /** Tamanho da interface, em porcentagem do tamanho que o launcher usa no resto das telas. */
    val scale: Int = 78,
    /** Ícones fixos da barra; vazia, vale a de fábrica. */
    val dock: List<String> = emptyList(),
    val dockHide: Boolean = false,
    val speed: Int = 100,
    val natural: Boolean = false,
    /** Teclado: "auto" reconhece pela tecla Ç, "br" força o ABNT2 e "tv" deixa como a TV entende. */
    val keys: String = "auto",
    val sites: List<Site> = emptyList(),
    val finder: String = "duckduckgo",
    val restore: Boolean = true,
    /** Oferecer o modo desktop quando um mouse ou teclado é ligado à TV. */
    val offer: Boolean = true,
    /** Páginas vivas ao mesmo tempo; 0 deixa pela memória da TV. */
    val pages: Int = 0,
    val phoneSpeed: Int = 100,
    /** Deixa o mouse sempre com o ponteiro da própria TV, na velocidade dela. */
    val tvPointer: Boolean = false,

    // Área de trabalho
    /** Ícones, pastas e widgets; nula, vale a de fábrica. */
    val floor: List<Piece>? = null,
    /** Tamanho dos ícones da área de trabalho, em porcentagem. */
    val iconSize: Int = 100,
    val iconNames: Boolean = true,
    /** Trava o lugar das coisas, para ninguém mudar sem querer. */
    val fixed: Boolean = false,
    /** Papel de parede: vazio usa o do launcher; "pic:…" é uma foto do acervo da mesa; "file:…", uma imagem da pessoa; "color:…", uma cor. */
    val wall: String = "pic:ryten",
    /** Autor e licença da foto escolhida no acervo da Wikipédia, que a licença pede para mostrar. */
    val wallNote: String = "",
    val wallDim: Int = 0,
    /** Numa tela de 4K, mostrar tudo em 4K quando nada se mexe. */
    val fine: Boolean = true,
    /** Troca sozinha entre as fotos do acervo, em minutos; 0 não troca. */
    val wallEvery: Int = 0,

    // Barra
    val dockSide: String = "bottom",
    /** "cup" sobe em curva do pé da tela, "island" flutua e "strip" ocupa a borda toda. */
    val dockLook: String = "cup",
    val dockSize: Int = 100,
    val dockWave: Boolean = true,
    val dockSolid: Int = 95,
    /** Arredondamento das janelas. */
    val corner: Int = 14,
)

/** Um endereço escolhido pela pessoa. */
@Serializable
data class Site(val name: String, val url: String)

/** Uma janela aberta. O que ela mostra fica com o aplicativo dela, em [app] e [arg]. */
class Win(val id: Int, val app: String, arg: String, box: Area) {
    var arg by mutableStateOf(arg)
    var title by mutableStateOf("")
    // Mudar de lugar não pode refazer o tamanho, e por isso são quatro números soltos.
    var x by mutableFloatStateOf(box.x)
    var y by mutableFloatStateOf(box.y)
    var w by mutableFloatStateOf(box.w)
    var h by mutableFloatStateOf(box.h)
    var zone by mutableStateOf(Zone.FREE)
    /** Onde abre um menu que fica a [left] da borda da janela. No árabe, em que os botões trocam de lado, o menu troca com eles. */
    fun side(left: Float, menu: Float) = if (com.fglauncher.app.core.I18n.rtl) x + w - left - menu else x + left
    /** O lugar de antes de encaixar ou maximizar. */
    var back: Area = box
    var small by mutableStateOf(false)
    var pinned by mutableStateOf(false)
    var shape by mutableStateOf(Shape.ANY)
    var zoom by mutableIntStateOf(100)
    var z by mutableIntStateOf(0)
    /** Estado próprio do aplicativo da janela, que sobrevive à tela ser refeita. */
    var own: Any? = null
    val focus = FocusRequester()
    /** Os atalhos de teclado do aplicativo da janela. Devolve verdadeiro se a tecla era dele. */
    var keys: ((android.view.KeyEvent) -> Boolean)? = null
    /** A pinça do trackpad, com o fator de cada passo. Falso quando a janela não tem o que aproximar. */
    var pinch: ((Float) -> Boolean)? = null
    /** Quem tem um tamanho próprio, como uma folha de PDF, responde aqui aos pedidos de aumentar, diminuir e, com 0, voltar ao normal. */
    var sizer: ((Int) -> Unit)? = null
    fun size(by: Int) { sizer?.invoke(by) ?: run { zoom = if (by == 0) 100 else zoomStep(zoom, by) } }
    /** O que Voltar faz dentro da janela, por exemplo voltar uma página. Falso quando não há para onde. */
    var backwards: (() -> Boolean)? = null
    /** Chamado quando a janela vai fechar; devolve falso para segurar, por exemplo, uma nota que não pôde ser guardada. */
    var closing: (() -> Boolean)? = null

    // O desenho: de onde a janela veio, quanto falta para chegar, e quanto dela já se recolheu à barra.
    internal var from: Area = box
    internal val way = Mola(1f, 520f, 0.94f)
    internal val fold = Mola(0f, 420f, 1f)
    internal val rise = Mola(0f, 700f, 0.86f)

    var box: Area
        get() = Area(x, y, w, h)
        set(b) { x = b.x; y = b.y; w = b.w; h = b.h }

    /** Onde a janela está agora, no meio do caminho entre um lugar e outro. */
    fun seen(): Area { val k = way.value; if (k >= 0.999f) return box; val f = from; return Area(f.x + (x - f.x) * k, f.y + (y - f.y) * k, f.w + (w - f.w) * k, f.h + (h - f.h) * k) }

    /** Vai para outro lugar deslizando. O conteúdo já é refeito no tamanho novo; só o desenho anda. */
    fun glide(to: Area) { from = seen(); box = to; way.jump(0f); way.to(1f) }
}

/** O que está por cima das janelas. */
enum class Layer { NONE, MENU, OVERVIEW }

/** De que lado do ponto o menu abre. */
enum class Way { HERE, ABOVE, RIGHT, LEFT, MIDDLE }

/** Um menu solto na mesa. */
class Popup(val x: Float, val y: Float, val way: Way = Way.HERE, val content: @Composable (close: () -> Unit) -> Unit)

/**
 * A mesa: as janelas abertas, a ordem delas e o que se pode fazer com cada uma. Vive enquanto o launcher viver, então ir à
 * tela da TV e voltar encontra tudo no lugar; e fica guardada num arquivo, para voltar também depois de a TV desligar.
 */
class Desk(private val hub: Hub) {
    val wins = mutableStateListOf<Win>()
    var active by mutableStateOf<Win?>(null)
        private set
    /** Onde as janelas podem ficar, sem contar a barra. */
    var room by mutableStateOf(Area(0f, 0f, 1230f, 620f))
        private set
    private var above by mutableStateOf(Layer.NONE)
    /** Letras digitadas com o menu aberto, à espera de o campo de busca as receber. */
    var seek by mutableStateOf("")
    var layer: Layer
        get() = above
        set(v) { above = v; if (v == Layer.OVERVIEW) popup = null; lift.to(if (v == Layer.OVERVIEW) 1f else 0f) }
    /** Quanto falta para a visão das janelas: 0 é a mesa, 1 são todas em miniatura. */
    val lift = Mola(0f, 420f, 0.95f)
    /** O lugar de cada janela na visão geral. */
    val thumbs = mutableStateMapOf<Int, Area>()
    var popup by mutableStateOf<Popup?>(null)
    /** A foto da tela, enquanto a pessoa escolhe o que levar dela. */
    var snip by mutableStateOf<android.graphics.Bitmap?>(null)
    /** A última captura guardada e a hora dela, para o aviso no canto. */
    var snapped by mutableStateOf<Pair<File, Long>?>(null)
    /** O menu do botão direito num texto: abre também por cima de outro painel, sem fechá-lo. */
    var brief by mutableStateOf<Popup?>(null)
    /** A janela que ocupa a tela toda, sem barra nenhuma. */
    var cinema by mutableStateOf<Win?>(null)
    /** Encaixe que a janela arrastada vai tomar se for solta agora. */
    var hint by mutableStateOf<Zone?>(null)
    /** O contorno do tamanho novo, enquanto se puxa uma borda. */
    var ghost by mutableStateOf<Area?>(null)
    /** A tela inteira nas medidas da mesa, incluindo o lugar da barra. */
    var whole by mutableStateOf(Area(0f, 0f, 1230f, 692f))
    /** Centro de cada ícone da barra, para onde as janelas se recolhem. */
    val spots = mutableStateMapOf<String, Pair<Float, Float>>()

    val conf get() = hub.store.now.desk
    fun edit(change: (DeskConf) -> DeskConf) = hub.store.edit { it.copy(desk = change(it.desk)) }

    private val total by lazy { val m = android.app.ActivityManager.MemoryInfo(); hub.app.getSystemService(android.app.ActivityManager::class.java).getMemoryInfo(m); (m.totalMem shr 20).toInt() }
    /** A imagem em repouso pede uns 60 MB a mais de memória de vídeo: só em TVs que os têm de sobra. */
    val canFine: Boolean get() = total >= 1_800
    val limits: Limits get() = Limits.of(total).let { l -> if (conf.pages > 0) l.copy(pages = conf.pages) else l }

    val downloads = Downloads(hub, this)
    val drives = Drives(hub, this)
    val floor = FloorPlan(hub, this)
    /** Uma página espera que se escolha um arquivo. */
    var choosing by mutableStateOf<Choosing?>(null)

    private var count = 0
    private var top = 0
    private val file = File(hub.app.filesDir, "desk-session.json")
    private var saving: Job? = null
    private var restored = false
    private var last: Session? = null

    /** Um aplicativo foi aberto daqui e está por cima do launcher: o botão Início volta para a mesa, e não para a tela da TV. */
    var away = false
    /** A tela cheia do próprio launcher que a mesa abriu, como o reprodutor ou uma apresentação: ao se fechar, a volta é para cá. */
    var lent = ""

    // ---- Abrir e fechar ----

    fun find(app: String) = wins.filter { it.app == app }.maxByOrNull { it.z }

    /** Abre uma janela. Os aplicativos de uma janela só trazem a que já existe. */
    fun open(app: String, arg: String = "", fresh: Boolean = false): Win? {
        val info = Catalog.of(app) ?: return null
        layer = Layer.NONE; popup = null
        if (!fresh) wins.filter { it.app == app && (!info.many || arg.isNotEmpty() && it.arg == arg) }.maxByOrNull { it.z }?.let { old -> if (arg.isNotEmpty() && arg != old.arg) old.arg = arg; show(old); return old }
        if (wins.size >= limits.windows) { hub.toast(t("Esta TV aguenta {0} janelas abertas. Feche uma para abrir outra.", limits.windows)); layer = Layer.OVERVIEW; return null }
        cinema = null
        val b = Geometry.next(info.w, info.h, room, wins.filter { !it.small }.map { it.box })
        val w = Win(++count, app, arg, b)
        w.title = t(info.title)
        w.rise.to(1f)
        wins += w
        if (info.full) { w.back = b; w.zone = Zone.FULL; w.box = room }
        show(w)
        return w
    }

    fun close(w: Win) {
        if (w.closing?.invoke() == false) return
        if (cinema === w) cinema = null
        w.small = false
        hub.scope.launch {
            w.rise.to(0f)
            if (active === w) active = null
            delay(140)
            wins -= w
            (w.own as? AutoCloseable)?.let { runCatching { it.close() } }
            w.own = null
            if (active == null) front()?.let(::show)
            save()
        }
    }

    fun closeAll() = wins.toList().forEach(::close)

    /** A mesa ficou para trás: as páginas dormem e devolvem a memória. As janelas continuam onde estavam. */
    fun rest(all: Boolean = true) { wins.forEach { w -> if (all || w.small) (w.own as? Tabs)?.sleep() }; Thumbs.clear() }

    /** Sai de vez. Nada continua gastando memória nem processador; o que estava aberto fica escrito para a volta. */
    fun end() {
        store()
        wins.forEach { w -> runCatching { w.closing?.invoke() }; (w.own as? AutoCloseable)?.let { runCatching { it.close() } }; w.own = null }
        wins.clear(); active = null; cinema = null; popup = null; brief = null; snip = null; snapped = null; layer = Layer.NONE; hint = null; ghost = null; thumbs.clear(); spots.clear()
        drives.stop(); Thumbs.clear(); restored = false; away = false
    }

    private fun front() = wins.filter { !it.small && it.rise.goal > 0f }.maxByOrNull { it.z + if (it.pinned) HIGH else 0 }

    fun show(w: Win) {
        if (w.small) { w.small = false; w.fold.to(0f) }
        if (cinema != null && cinema !== w) cinema = null
        w.z = ++top
        active = w
        save()
    }

    fun order(w: Win) = w.z + if (w.pinned) HIGH else 0

    fun minimize(w: Win) {
        if (cinema === w) cinema = null
        w.small = true; w.fold.to(1f)
        if (active === w) { active = null; front()?.let { it.z = ++top; active = it } }
        save()
    }

    /** O clique num ícone da barra: abre, traz para a frente ou, se já está na frente, recolhe. */
    fun tap(app: String) {
        val mine = wins.filter { it.app == app }
        when {
            mine.isEmpty() -> open(app)
            mine.size == 1 -> mine[0].let { if (it === active && !it.small) minimize(it) else show(it) }
            // Várias janelas do mesmo aplicativo: cada clique passa para a seguinte.
            else -> show(mine.sortedBy { it.z }.first())
        }
    }

    private var hidden: List<Win> = emptyList()

    /** Mostra a mesa limpa; de novo, devolve as janelas que estavam abertas. */
    fun bare() {
        layer = Layer.NONE; popup = null
        val up = wins.filter { !it.small }.sortedBy { it.z }
        if (up.isNotEmpty()) { hidden = up; up.forEach(::minimize) } else { hidden.filter { it in wins }.forEach(::show); hidden = emptyList() }
    }

    /** Passa para a janela seguinte, na ordem em que foram usadas. */
    fun cycle(by: Int) {
        val l = wins.sortedByDescending { it.z }
        if (l.size < 2) { l.firstOrNull()?.let(::show); return }
        if (by > 0) show(l.last()) else l[1].let { next -> l[0].z = 0; show(next) }
    }

    // ---- Tamanho e lugar ----

    fun place(w: Win, z: Zone) {
        if (cinema === w) cinema = null
        if (w.zone == Zone.FREE) w.back = w.box
        w.shape = if (z == Zone.FREE) w.shape else Shape.ANY
        w.zone = z
        w.glide(if (z == Zone.FREE) Geometry.keep(w.back, room) else Geometry.zone(z, room))
        show(w)
    }

    fun maximize(w: Win) = place(w, if (w.zone == Zone.FULL) Zone.FREE else Zone.FULL)

    fun nudge(w: Win, dx: Int, dy: Int) { val z = Geometry.step(w.zone, dx, dy); if (z == null) minimize(w) else place(w, z) }

    fun shape(w: Win, s: Shape) {
        w.shape = s
        if (s != Shape.ANY) { val b = Geometry.shaped(w.box, s, room); w.zone = Zone.FREE; w.back = b; w.glide(b) }
        show(w)
    }

    /** Uma janela de volta ao tamanho com que o aplicativo dela costuma abrir, no meio da mesa. */
    fun center(w: Win) { val i = Catalog.of(w.app) ?: return; w.shape = Shape.ANY; w.zone = Zone.FREE; val b = Geometry.next(i.w, i.h, room, emptyList()); w.back = b; w.glide(b); show(w) }

    fun toggleCinema(w: Win) { if (cinema === w) { cinema = null; w.way.jump(1f) } else { show(w); cinema = w } }

    /** Reparte a mesa entre as janelas à mostra. */
    fun arrange() {
        cinema = null; layer = Layer.NONE
        val up = wins.filter { !it.small }.sortedByDescending { it.z }
        Geometry.tile(up.size, room).forEachIndexed { i, b -> val w = up[i]; if (w.zone == Zone.FREE) w.back = w.box; w.shape = Shape.ANY; w.zone = if (up.size == 1) Zone.FULL else Zone.FREE; w.glide(b); if (w.zone == Zone.FREE) w.back = b }
        save()
    }

    /** A mesa mudou de tamanho: outra TV, outra escala, a barra que se esconde. */
    fun fit(to: Area) {
        if (to.near(room, 0.5f)) return
        val old = room; room = to
        for (w in wins) {
            w.back = Geometry.move(w.back, old, to)
            w.box = if (w.zone == Zone.FREE) Geometry.move(w.box, old, to) else Geometry.zone(w.zone, to)
            w.way.jump(1f)
        }
    }

    // ---- A barra ----

    /** Espessura da barra. */
    val thick: Float get() = 60f * conf.dockSize / 100f

    /** Onde as janelas podem ficar, com a barra na borda escolhida. */
    fun roomOf(w: Area): Area { val g = Geometry.GAP; val t = if (conf.dockHide) 0f else thick + if (conf.dockLook == "island") 7f else 0f; return when (conf.dockSide) { "left" -> Area(t + g, g, w.w - t - 2 * g, w.h - 2 * g); "right" -> Area(g, g, w.w - t - 2 * g, w.h - 2 * g); else -> Area(g, g, w.w - 2 * g, w.h - t - 2 * g) } }

    /** Um menu que nasce de um ícone da barra e abre para dentro da tela. */
    fun fromDock(cx: Float, cy: Float, content: @Composable (close: () -> Unit) -> Unit): Popup { val t = thick + 6f; return when (conf.dockSide) { "left" -> Popup(t, cy, Way.RIGHT, content); "right" -> Popup(whole.w - t, cy, Way.LEFT, content); else -> Popup(cx, whole.h - t, Way.ABOVE, content) } }

    /** Os ícones fixos. Na primeira vez, o essencial e os aplicativos favoritos da TV. */
    fun dock(): List<String> = conf.dock.ifEmpty {
        val all = hub.apps.all.value.map { it.pkg }.toSet()
        val fav = hub.store.now.favoriteApps.filter { it in all }.take(4)
        listOf("browser", "write", "table", "pdf", "files", "study", "calc") + fav.map { "app:$it" }
    }

    fun pinned(id: String) = id in dock()
    fun pin(id: String, on: Boolean) = dock().let { d -> edit { it.copy(dock = if (on) (d - id) + id else (d - id).ifEmpty { listOf("browser") }) } }
    fun shift(id: String, by: Int) { val d = dock().toMutableList(); val i = d.indexOf(id); if (i < 0) return; d.removeAt(i); d.add((i + by).coerceIn(0, d.size), id); edit { it.copy(dock = d) } }

    /** Abre o que estiver num ícone: janela da mesa, aplicativo da TV ou endereço da internet. */
    fun launch(id: String) {
        layer = Layer.NONE; popup = null
        when {
            id.startsWith("app:") -> { away = true; if (!hub.apps.launch(id.substring(4))) { away = false; hub.toast(t("Este aplicativo não está mais instalado")) } }
            id.startsWith("web:") -> { val u = id.substring(4); if (Links.outside(u)) Outside.open(hub, this, u) else open("browser", u) }
            else -> tap(id)
        }
    }

    // ---- Guardar e trazer de volta ----

    @Serializable
    data class Saved(val app: String, val arg: String = "", val title: String = "", val box: Area, val back: Area, val zone: Zone = Zone.FREE, val small: Boolean = false, val pinned: Boolean = false, val shape: Shape = Shape.ANY, val zoom: Int = 100, val tabs: List<String> = emptyList(), val tab: Int = 0)

    @Serializable
    data class Session(val room: Area, val wins: List<Saved>)

    fun save() {
        saving?.cancel()
        saving = hub.scope.launch { delay(900); store() }
    }

    fun store() {
        if (!restored) return
        val s = Session(room, wins.filter { it.rise.goal > 0f }.sortedBy { it.z }.map { w ->
            val tabs = w.own as? Tabs
            Saved(w.app, w.arg, w.title, w.box, w.back, w.zone, w.small, w.pinned, w.shape, w.zoom, tabs?.list?.map { it.url }.orEmpty(), tabs?.at ?: 0)
        })
        last = s
        hub.scope.launch(Dispatchers.IO) { runCatching { val temp = File(file.path + ".novo"); temp.writeText(Store.json.encodeToString(Session.serializer(), s)); temp.renameTo(file) } }
    }

    /** Traz de volta as janelas da última vez. Só na primeira entrada desde que o launcher foi aberto. */
    fun restore() {
        if (restored) return
        restored = true
        if (!conf.restore) return
        val s = last ?: runCatching { Store.json.decodeFromString(Session.serializer(), file.readText()) }.getOrNull() ?: return
        for (v in s.wins.takeLast(limits.windows)) {
            if (Catalog.of(v.app) == null) continue
            val w = Win(++count, v.app, v.arg, v.box)
            w.title = v.title; w.back = v.back; w.zone = v.zone; w.pinned = v.pinned; w.shape = v.shape; w.zoom = v.zoom; w.small = v.small
            w.fold.jump(if (v.small) 1f else 0f); w.rise.jump(1f); w.z = ++top
            if (v.tabs.isNotEmpty()) w.own = Tabs(hub, this, w, v.tabs, v.tab)
            wins += w
        }
        val now = room; room = s.room; fit(now)
        active = front()
    }

    companion object {
        private const val HIGH = 1_000_000

        /** Abre o modo desktop, venha o pedido de onde vier. */
        fun enter(hub: Hub, app: String = "", arg: String = "") {
            hub.app.startActivity(Intent(hub.app, DesktopActivity::class.java).putExtra("app", app).putExtra("arg", arg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
