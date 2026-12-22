# Modo desktop

Notas para quem mexe em `desk/`, `mouse/`, `write/` e `remote/Pad*.kt`.

## A quem serve

A TV faz as vezes de um computador para quem não tem um. O ponto de partida é uma TV modesta (Android 8, 1 GB de memória, dois núcleos), e não uma TV boa. O que é essencial (escrever e guardar um texto, abrir um PDF do pendrive, usar páginas da internet) não pode depender de uma TV melhor.

## O que o Android TV permite

Respostas de TVs emuladas com Android 12 e 14, em 1080p e 4K (`SondaDesktopTest`).

- **Janelas de outros aplicativos:** não. O Android 12 aceita o pedido de "janela livre" com os ajustes de desenvolvedor ligados, mas ignora o tamanho e abre em tela cheia. Por isso, os aplicativos da TV abrem sempre em tela cheia, e o botão Início volta para a mesa (`Desk.away`).
- **Navegador:** o Android exige o WebView em TVs. Ele funciona dentro das janelas, também em 4K. As TVs trazem versões de 2021 (91) a 2023 (113). O `addDocumentStartJavaScript` não existe na 91; trocar a largura do `viewport` depois de a página abrir funciona em todas. Dos 14 serviços sugeridos, 11 abrem na 91; WhatsApp, Khan Academy e a planilha do CryptPad pedem uma versão mais nova, e `Engine` avisa e leva à atualização, que é gratuita.
- **Mouse feito pelo launcher:** entregar `MotionEvent` de mouse às próprias telas não precisa de licença. Páginas só aceitam um clique que diga qual botão mudou, e esse campo é escrito pelo pacote do evento (`MouseEvents`).
- **Teclado:** a TV trata todo teclado como americano e não oferece onde trocar. A tradução para o ABNT2 é feita aqui, pelo número de varredura (`Abnt`). Alt+Tab e a tecla Windows não abrem nada do sistema. O teclado da tela lê as teclas antes do aplicativo e fica com parte delas: `Palco.early` as lê antes dele, e, enquanto a pessoa usa um teclado de verdade ou o celular, a janela nem o chama (`FLAG_ALT_FOCUSABLE_IM`).
- **Ponteiro parado por cima:** quando a tela muda embaixo do ponteiro, o Compose não avisa que ele saiu. `Glow` guarda o que está aceso e apaga o que já não está sob o ponteiro.
- **Contas do Google:** o Google recusa a entrada em conta dentro de WebView. Docs e Keep não entram na lista de serviços por isso.

## Peças

- `Desk`: as janelas abertas, a ordem e o que se faz com elas. `Geometry` faz as contas, sem tela, e é conferida por testes de unidade.
- `Frame`: a moldura. Posição e tamanho são lidos só na hora de medir e pôr no lugar: arrastar não recompõe o conteúdo. Puxar uma borda move só um contorno; o conteúdo é refeito uma vez, ao soltar.
- `Shell`, `DockBar`, `FloorView`: a mesa, a barra e a área de trabalho. `Grid` faz as contas dos ícones, das pastas e dos widgets.
- `Web`: abas e páginas. Só `Limits.pages` páginas ficam acordadas; as outras viram um `Bundle` e voltam ao serem escolhidas.
- `write/`: o editor. Lê e escreve .docx, lê .odt, gera PDF. Guarda sozinho em `files/textos`.
- `Drives`: pendrives e cartões. Copia para um nome provisório, força a gravação e só então dá o nome certo.
- `DesktopActivity`: de quem é cada tecla. O controle move o ponteiro; um teclado de verdade (que já mostrou ter letras) escreve; num jogo, as setas são do jogo.
- `Cursor`: o ponteiro mora numa janelinha do tamanho dele. Andar é mudar a janelinha de lugar, sem redesenhar a mesa.
- `Pad`: a linha direta do celular (WebSocket), só na rede da casa, com a chave sorteada do código QR e recusando pedidos que não venham da própria página.

## Regras de leveza

- Parada, a mesa não desenha nenhum quadro. Nenhum widget tem animação contínua.
- Nada consulta em laço o que o Android pode avisar (mouses, pendrives, notificações).
- O papel de parede fica só na memória de vídeo (`Bitmap.Config.HARDWARE`).
- Fora da tela, as páginas param na hora e dormem em dois minutos. Ao sair, tudo é desmontado, e as janelas ficam escritas em `desk-session.json`.
- `Pace` mede quadros, atrasos, abertura e memória do mesmo jeito na TV da pessoa (Personalizar, Desempenho) e nos testes (`m10_leveza`).

## Testes

`[novo:mesa,mesaapps,mesatexto,mesaweb,mesausb,mesa4k,mesafraca]` na mensagem do commit. `mesafraca` é a TV modesta; `mesa4k`, a TCL C6K (Android 12, tela de 4K). As partes da mesa rodam no Android 12: a TV emulada com Android 14 cai sozinha quando há uma superfície de vídeo por cima da janela, com ou sem o launcher ter falhado. `mesaweb14` e `mesalinks14` conferem o navegador mais novo num aparelho comum, com a pintura feita por dentro do Android.

Nas medidas de `m10_leveza`, os quadros por segundo do emulador são piores que os de uma TV, porque ali o processador também pinta. O que se compara entre versões é o custo de cada quadro para a interface, em milésimos de segundo, e a memória.

O mouse e o teclado de USB são simulados com `uinput`, e o pendrive, com o disco virtual do `sm`.
