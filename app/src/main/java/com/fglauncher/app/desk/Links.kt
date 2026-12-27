package com.fglauncher.app.desk

import com.fglauncher.app.core.k
import com.fglauncher.app.core.t
import com.fglauncher.app.ui.kit.Glyph
import com.fglauncher.app.ui.kit.Ic
import java.net.URLEncoder

/** Um serviço da internet. Abre no navegador da mesa ou, com [outside], no que a TV tiver instalado. */
class Link(val name: String, val note: String, val url: String, val glyph: Glyph, val account: Boolean = false, val outside: Boolean = false)

/**
 * Os serviços sugeridos a quem precisa escrever, calcular ou estudar sem um computador. Só entram os conhecidos, gratuitos,
 * no endereço oficial e que abriram nos testes. Os que pedem conta dizem isso antes. O Google não aceita a entrada na conta
 * dentro de outros aplicativos: os dele abrem no navegador da TV.
 */
object Links {
    class Group(val title: String, val links: List<Link>)

    val groups = listOf(
        Group(k("Escrever e calcular"), listOf(
            Link("Google Docs", k("Textos na sua conta do Google, no navegador da TV"), "https://docs.google.com/document/", Ic.pencil, outside = true),
            Link(k("Google Planilhas"), k("Planilhas na sua conta do Google, no navegador da TV"), "https://docs.google.com/spreadsheets/", Ic.grid, outside = true),
            Link(k("Quadro branco"), k("Excalidraw: rascunhos e esquemas à mão"), "https://excalidraw.com/", Ic.paint),
            Link(k("Diagramas"), k("draw.io: fluxogramas e mapas mentais"), "https://app.diagrams.net/", Ic.layout),
            Link("Microsoft 365", k("Word, Excel e PowerPoint na internet"), "https://m365.cloud.microsoft/", Ic.file, account = true),
        )),
        Group(k("Estudar"), listOf(
            Link("Wikipédia", k("Enciclopédia livre"), "https://pt.wikipedia.org/", Ic.newspaper),
            Link("Khan Academy", k("Aulas e exercícios, da escola ao vestibular"), "https://pt.khanacademy.org/", Ic.graduation),
            Link("GeoGebra", k("Geometria, gráficos e álgebra"), "https://www.geogebra.org/classic", Ic.ruler),
            Link("Desmos", k("Calculadora de gráficos"), "https://www.desmos.com/calculator?lang=pt-BR", Ic.calculator),
            Link(k("Dicionário"), "Dicio", "https://www.dicio.com.br/", Ic.textSize),
            Link(k("Tradutor"), "Google", "https://translate.google.com/?hl=pt-BR", Ic.translate),
        )),
        Group(k("Serviços"), listOf(
            Link("gov.br", k("Documentos e serviços do governo"), "https://www.gov.br/pt-br", Ic.shield),
            Link("WhatsApp", k("As conversas do seu celular, por código QR"), "https://web.whatsapp.com/", Ic.phone, account = true),
            Link("Outlook", k("E-mail"), "https://outlook.live.com/mail/", Ic.bell, account = true),
        )),
    )

    fun outside(url: String) = groups.any { g -> g.links.any { it.outside && it.url == url } }

    fun all(conf: DeskConf): List<Link> = conf.sites.map { Link(it.name, hostOf(it.url), it.url, Ic.globe) } + groups.flatMap { it.links }

    fun nameOf(url: String, conf: DeskConf): String = conf.sites.firstOrNull { it.url == url }?.name ?: groups.flatMap { it.links }.firstOrNull { it.url == url }?.let { t(it.name) } ?: hostOf(url)

    val finders = listOf(Triple("duckduckgo", "DuckDuckGo", "https://duckduckgo.com/?q="), Triple("google", "Google", "https://www.google.com/search?q="), Triple("bing", "Bing", "https://www.bing.com/search?q="), Triple("wikipedia", "Wikipédia", "https://pt.wikipedia.org/w/index.php?search="))

    /** Endereço ou assunto? "ifto.edu.br" é um endereço; "o que é entulho" vai para o buscador. */
    fun resolve(text: String, finder: String): String {
        val s = text.trim()
        if (s.isEmpty()) return ""
        if (Regex("^https?://\\S+$", RegexOption.IGNORE_CASE).matches(s)) return s
        if (!s.contains(' ') && Regex("^(localhost|[\\p{L}\\d-]+(\\.[\\p{L}\\d-]+)*\\.\\p{L}{2,}|\\d{1,3}(\\.\\d{1,3}){3})(:\\d+)?([/?#]\\S*)?$").matches(s)) return (if (Regex("^(localhost|\\d)").containsMatchIn(s)) "http://" else "https://") + s
        return (finders.firstOrNull { it.first == finder } ?: finders[0]).third + URLEncoder.encode(s, "UTF-8")
    }
}
