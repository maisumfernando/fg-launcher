package com.fglauncher.app.desk

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.fglauncher.app.Hub
import com.fglauncher.app.core.t

/** A área de trabalho da pessoa, guardada na configuração: ícones, pastas e widgets, cada um na sua casa. */
class FloorPlan(private val hub: Hub, private val desk: Desk) {
    var cols by mutableIntStateOf(12)
    var rows by mutableIntStateOf(6)

    /** De fábrica: só, à esquerda, o que mais serve a quem precisa trabalhar ou estudar. A hora já está na barra. */
    fun first(): List<Piece> = listOf("write", "browser", "files", "study").take(rows).mapIndexed { i, id -> Piece(i + 1, id, 0, i) }

    /** O widget da hora está na área de trabalho. */
    val clock: Boolean get() = all.any { it.what == "w:clock" }
    /** Põe a hora no canto direito, no tamanho pequeno se não couber o grande, ou tira. */
    fun clock(on: Boolean) {
        if (!on) return change { l -> l.filter { it.what != "w:clock" } }
        val l = all; val id = (l.maxOfOrNull { it.id } ?: 0) + 1
        for ((w, h) in listOf(3 to 2, 2 to 1)) { val x = cols - w; if (x >= 0 && l.none { it.x < x + w && it.x + it.w > x && it.y < h }) return change { it + Piece(id, "w:clock", x, 0, w, h) } }
        put("w:clock", w = 2, h = 1)
    }

    val all: List<Piece> get() = desk.conf.floor ?: first()

    fun change(f: (List<Piece>) -> List<Piece>) = desk.edit { it.copy(floor = f(it.floor ?: first())) }

    /** Põe algo na área de trabalho, na primeira casa vaga. */
    fun put(what: String, name: String = "", w: Int = 1, h: Int = 1) {
        if (!what.startsWith("w:") && all.any { it.what == what || what in it.inside }) { hub.toast(t("Já está na área de trabalho")); return }
        val n = Grid.put(all, Piece(0, what, 0, 0, w, h, name), cols, rows)
        if (n == null) hub.toast(t("Não há lugar vago. Diminua os ícones ou junte alguns em pastas.")) else { change { n }; if (desk.wins.any { !it.small }) hub.toast(t("Posto na área de trabalho")) }
    }

    fun drop(id: Int) = change { l -> l.filter { it.id != id } }
    fun edit(id: Int, f: (Piece) -> Piece) = change { l -> l.map { if (it.id == id) f(it) else it } }
    fun move(id: Int, x: Int, y: Int) = change { Grid.move(it, id, x, y, cols, rows) }

    /** Abre o que estiver num ícone. */
    fun open(what: String) { when { what.startsWith("file:") -> openFile(hub, desk, java.io.File(what.substring(5))); what.startsWith("text:") -> desk.open("write", what.substring(5), fresh = true); what.startsWith("table:") -> desk.open("table", what.substring(6), fresh = true); else -> desk.launch(what) } }
}
