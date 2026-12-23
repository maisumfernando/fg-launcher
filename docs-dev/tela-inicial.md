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

## Testes

`[novo:firme,firme14,firmegoogle]` repete 17 saídas em quatro situações, e demora. `sozinho` é o caso sem assistente, `mortes` encerra o processo, `janelas` tira as janelas do assistente, `servicos` derruba os serviços do Google. As partes que começam com `antes` fazem o mesmo na versão anterior.
