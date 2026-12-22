# Botões do controle (1.4)

Notas para quem for mexer no remapeamento.

## Onde está cada coisa

- `core/Buttons.kt`: os dados (`RemoteButton`, `Five`, `Swap`) e as contas, sem Android: qual botão é este (`Keymap.find`), o que ele faz agora (`Keymap.rules`) e a contagem de toques (`Taps`). Conferido em `BotoesTest`.
- `system/HelperService.kt`: ouve as teclas. `onKeyEvent` roda a cada tecla da TV: nada de listas novas nem de disco ali.
- `system/Doorman.kt`: os aplicativos que a TV abre sozinha por um botão de marca.
- `system/Overs.kt` e `ui/Fives.kt`: o painel de cinco funções e a barra de aplicativos, por cima de tudo.
- `system/Keys.kt`: nomes dos botões, os que dá para imitar e os que dá para devolver ao que faziam.
- `ui/settings/Buttons.kt`: a janela.

## Decisões

- **Quem é o botão:** código e sinal (`scan`). Botões de marca costumam chegar com código 0, e só o sinal os separa. Com o mesmo código em outro controle, vale o único que o tem.
- **Regras antigas:** `ButtonRule` de antes da 1.4 não tem `scan` nem `RemoteButton`. `Keymap.all` monta o botão a partir da regra, e nada precisa ser convertido.
- **Tempo de resposta:** quem só tem "um toque" responde ao soltar. A espera pelo toque seguinte só existe quando há função em dois ou três.
- **Botão que a TV não entrega:** o launcher só vê o aplicativo aparecer. `Swap` põe outra coisa no lugar, numa função só, que pode ser um painel. Se a pessoa apertou OK ou Voltar há menos de 4 s, ou se foi o launcher que abriu, o aplicativo fica.
- **Botão que chega e, mesmo assim, abre o aplicativo:** o `RemoteButton` aprende qual é (`opens`), e o `Doorman` o tira da frente.
- **Painel por cima:** a janela não recebe foco. As setas chegam pelo assistente, e por isso o que está embaixo não perde o lugar nem recebe tecla. O tamanho da janela é dito em números, porque o Android corta uma janela solta na largura de um aviso.
- **Foco na janela dos botões:** cada item da lista tem um lugar fixo (`spot(id)`). Um lugar que muda de dono deixa o `Nest` lembrando de um que não existe mais.

## O que não dá

- Separar um toque de dois num botão que a TV não entrega.
- Combinações de botões, regras por HDMI, por controle ou por reprodução, e gravação de tela: ficaram fora da 1.4.

## Testes

Partes `botoes*` em `tools/partes.py`. O controle de mentira (`Controle`, em `Leitor.kt`) usa uinput e só funciona do Android 12 em diante; os sinais 743, 747 e 752 fazem o papel de botões de marca sem código. O aplicativo da marca é o FG Ponte, com o nome trocado.
