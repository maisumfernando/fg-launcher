package com.fglauncher.app.desk

import androidx.compose.ui.graphics.Color
import com.fglauncher.app.core.k
import com.fglauncher.app.ui.kit.Glyph
import com.fglauncher.app.ui.kit.Ic

/**
 * Um aplicativo da mesa.
 * @param w e [h] são o tamanho com que a janela abre.
 * @param many aceita mais de uma janela.
 * @param full abre maximizado.
 */
class AppInfo(val id: String, val title: String, val note: String, val glyph: Glyph, val tone: Color, val w: Float, val h: Float, val many: Boolean = false, val full: Boolean = false, val group: Int = 0, val hidden: Boolean = false)

object Catalog {
    val groups = listOf(k("Trabalhar e estudar"), k("Ferramentas"), k("Jogos"))

    val all = listOf(
        AppInfo("browser", k("Navegador"), k("Páginas da internet, em abas"), Ic.globe, Color(0xFF3E7CB1), 980f, 600f, many = true),
        AppInfo("study", k("Estudar e trabalhar"), k("Editores, planilhas, aulas e outros serviços da internet"), Ic.graduation, Color(0xFF7A5BB5), 860f, 560f),
        AppInfo("write", k("Escrever"), k("Textos em Word, PDF ou simples, sem conta e sem internet"), Ic.pencil, Color(0xFFC98A1B), 860f, 560f, many = true),
        AppInfo("pdf", k("Leitor de PDF"), k("Livros, apostilas e documentos, de onde você parou"), Ic.pdf, Color(0xFFB5483E), 780f, 600f, many = true),
        AppInfo("files", k("Arquivos"), k("Pendrive, downloads e o que chegou do celular"), Ic.folder, Color(0xFF3F8F86), 820f, 520f, many = true),
        AppInfo("calc", k("Calculadora"), k("Com histórico e porcentagem"), Ic.calculator, Color(0xFF8A5A3C), 660f, 470f, group = 1),
        AppInfo("timer", k("Timer e cronômetro"), k("Avisa por cima de qualquer aplicativo"), Ic.timer, Color(0xFFB4533C), 720f, 460f, group = 1),
        AppInfo("convert", k("Conversor"), k("Moedas, medidas e temperatura"), Ic.swap, Color(0xFF4C8A4A), 760f, 470f, group = 1),
        AppInfo("calendar", k("Calendário"), k("O mês inteiro numa tela"), Ic.calendar, Color(0xFFAF4562), 760f, 480f, group = 1),
        AppInfo("draw", k("Sorteio"), k("Número, nome, moeda ou dado"), Ic.dice, Color(0xFF9A6A2B), 760f, 470f, group = 1),
        AppInfo("score", k("Placar"), k("Para jogos em casa"), Ic.trophy, Color(0xFF5B6BB0), 800f, 480f, group = 1),
        AppInfo("sounds", k("Sons para dormir"), k("Chuva, mar, vento e ventilador"), Ic.waves, Color(0xFF3D7F9A), 760f, 470f, group = 1),
        AppInfo("devices", k("Mouse e teclado"), k("O que está ligado à TV, com teste das teclas"), Ic.keyboard, Color(0xFF6D7480), 720f, 520f, group = 1),
        AppInfo("prefs", k("Personalizar"), k("Papel de parede, widgets, barra, janelas e ponteiro"), Ic.sliders, Color(0xFF7B6A5B), 780f, 560f, group = 1),
        AppInfo("help", k("Como usar"), k("Botões, gestos e atalhos do teclado"), Ic.info, Color(0xFF5E7F5B), 760f, 540f, group = 1),
        AppInfo("2048", "2048", k("Junte os iguais e dobre os números"), Ic.grid, Color(0xFFC07A2C), 780f, 520f, group = 2),
        AppInfo("tucano", k("Voo do tucano"), k("Desvie dos buritis, junte pequis e ganhe chapéus"), Ic.leaf, Color(0xFF3F8A5F), 800f, 500f, group = 2),
        AppInfo("ladrilhos", k("Ladrilhos"), k("Encaixe as peças e complete fileiras, sem pressa"), Ic.square, Color(0xFFA85A78), 800f, 520f, group = 2),
        // Abertos por outros: não aparecem na lista.
        AppInfo("photo", k("Fotos"), "", Ic.image, Color(0xFF5B7FB5), 820f, 560f, many = true, hidden = true),
        AppInfo("music", k("Música"), "", Ic.music, Color(0xFF9A4F86), 420f, 250f, hidden = true),
    )
    private val byId = all.associateBy { it.id }
    fun of(id: String) = byId[id]
}
