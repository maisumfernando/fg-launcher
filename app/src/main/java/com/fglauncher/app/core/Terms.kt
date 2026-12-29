package com.fglauncher.app.core

/**
 * O termo de uso, com as mesmas palavras da página (docs/termo.html), em todos os idiomas: `TermoTest` compara os dois. O texto é do Fernando, e só
 * muda aqui quando muda lá.
 */
object Terms {
    /** Sobe só quando o termo muda de verdade: aí ele volta a ser mostrado, uma vez. */
    const val EDITION = 1

    val title = k("Termo de uso e isenção de responsabilidade")

    val clauses = listOf(
        k("<b>Natureza do aplicativo:</b> o FG Launcher é gratuito e de código aberto, oferecido por mera liberalidade e no estado em que se encontra, sem garantia de funcionamento, de compatibilidade com qualquer aparelho, de suporte ou de correção de falhas. Não tem vínculo com o Google nem com fabricantes de televisores."),
        k("<b>Instalação voluntária:</b> a instalação é feita por arquivo, fora da loja oficial, por decisão livre e exclusiva do usuário, a quem cabe verificar antes a compatibilidade do aparelho e os efeitos sobre a garantia do fabricante."),
        k("<b>Riscos:</b> o usuário declara estar ciente de que instalar o aplicativo, conceder permissões e alterar configurações pode causar, entre outros efeitos, lentidão, travamentos, incompatibilidade com outros aplicativos, perda de configurações ou de dados, perda de funções do controle remoto ou da tela original, reinicializações sucessivas, falha na inicialização do aparelho e necessidade de restauração de fábrica ou de assistência técnica."),
        k("<b>Cuidados prévios:</b> antes de instalar, o usuário deve guardar cópia dos dados importantes e saber restaurar o aparelho para os padrões de fábrica pelos botões físicos da própria TV, sem depender da tela inicial nem do controle remoto. O procedimento varia conforme a marca e o modelo e deve ser consultado no manual ou com o fabricante. Quem não souber executá-lo, ou tiver um aparelho que não ofereça esse recurso, não deve instalar o aplicativo."),
        k("<b>Responsabilidade do usuário:</b> ao baixar, instalar ou usar o aplicativo, o usuário assume integralmente os riscos e a responsabilidade pelos efeitos da instalação, do uso, da configuração, da atualização e da remoção."),
        k("<b>Isenção do autor:</b> na máxima extensão permitida pela lei, o autor não responde por danos diretos ou indiretos, materiais ou morais, lucros cessantes, perda de dados, custos de reparo ou de substituição do aparelho, nem perda da garantia do fabricante."),
        k("<b>Serviços de terceiros:</b> aplicativos, câmeras, listas de canais, imagens e outros serviços acessados pelo launcher são de responsabilidade de quem os oferece."),
        k("<b>Aceitação:</b> baixar, instalar ou usar o aplicativo representa a aceitação integral deste termo. Quem não concordar com qualquer item não deve baixá-lo nem instalá-lo."),
        k("<b>Lei aplicável:</b> este termo é regido pelas leis brasileiras e não afasta direitos que a lei considere irrenunciáveis."),
    )

    /** Só nas traduções. */
    val translated = k("Em caso de divergência entre esta tradução e o termo em português do Brasil, vale o texto em português do Brasil.")

    private val PARTS = Regex("<b>(.*?)\\s*[:：]\\s*</b>\\s*(.*)", RegexOption.DOT_MATCHES_ALL)
    /** O nome do item e o texto dele. */
    fun parts(clause: String): Pair<String, String> = PARTS.matchEntire(clause.trim())?.let { it.groupValues[1].trim() to it.groupValues[2].trim() } ?: ("" to clause)
}
