# Por que a tela original da TV pode aparecer no lugar do launcher

Numa TV em que o launcher não é a tela inicial do Android, três coisas levam à tela original:

1. **O launcher foi encerrado.** O Android mostra a tela inicial da TV assim que o processo some.
2. **O assistente do controle está desligado.** O botão Início passa a abrir a tela da TV, que é o comportamento normal do Android.
3. **Uma tela de dentro fechou sem a inicial embaixo.** As telas do launcher só se fecham depois que a inicial apareceu.

## O que já derrubou o launcher

- **Emojis e serviços do Google.** A biblioteca de emojis abria o arquivo de letras dos serviços do Google por uma ligação firme. Se esses serviços caíam ou se atualizavam nesse instante, o Android encerrava o launcher junto (`depends on provider ... in dying proc`). `system/Emojis.kt` faz o mesmo pedido por uma ligação solta, alguns segundos depois de abrir. `tools/servicos.py` congela o launcher em fatias de poucos milésimos e derruba os serviços: na 1.5, ele caiu em 5 de 12 aberturas; na 1.5.1, em nenhuma.
- **Janela do assistente que a TV já tirou.** Quando a TV desliga o assistente com uma janela dele aberta, o Android mede essa janela com zero de largura. A grade do painel rápido fazia uma conta negativa e derrubava o processo. `ui/kit/Firm.kt` não deixa essa medida passar, em janela nenhuma.

## O assistente que não fica ligado

Desde o Android 13, um aplicativo instalado por arquivo não pode ligar o assistente sem uma autorização a mais: a chave liga e se desliga em seguida. O caminho está em `RestrictedSheet` e `UnlockSheet` ("Liberar tudo de uma vez"). Com a permissão de ajustes protegidos, o launcher religa o assistente sozinho (`Tv.keepHelper` e `Tv.wakeHelper`). Sem ela, avisa.

Desde a 1.8, `Tv.dropped` o religa também com outro aplicativo na frente, alguns segundos depois de a TV o desligar, no máximo três vezes em dez minutos, e nunca quando foi a pessoa, nas telas de ajustes. Uma TV que fecha o launcher à força (`forceStopPackage`, comum nas limpezas de memória) desliga o assistente junto, e nada do launcher roda até alguém o abrir: aí só a pessoa resolve, e `Tv.shut` lê do Android 11 em diante por que ele terminou e abre `ShutByTv`.

O Android espera meio segundo pela resposta do assistente a cada tecla. Numa TV ocupada, ele desiste e a entrega também à TV, que abre o painel dela, ou ao aplicativo da frente. `HelperService.late` percebe a demora, e `tardy` espera o painel da TV aparecer para trocá-lo pelo nosso, em vez de abrir os dois; `trade` recolhe o nosso, se já estiver por cima, antes de dar o Voltar; e `serve` faz o mesmo toque valer uma vez só.

## Testes

`[novo:firme,firme14,firmegoogle]` repete 17 saídas em quatro situações, e demora. `sozinho` é o caso sem assistente, `mortes` encerra o processo, `janelas` tira as janelas do assistente, `servicos` derruba os serviços do Google. As partes que começam com `antes` fazem o mesmo na versão anterior.

`inicio*` (`tools/inicio_perdido.py`) desliga o assistente e fecha o launcher como uma TV faria. `engrenagem*` aperta a engrenagem com o launcher parado e logo depois de a TV acender.
