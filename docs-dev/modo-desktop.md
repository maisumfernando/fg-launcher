# Modo desktop

Notas para quem mexe em `desk/`, `mouse/`, `write/` e `remote/Pad*.kt`.

## A quem serve

A TV faz as vezes de um computador para quem não tem um. O ponto de partida é uma TV modesta (Android 8, 1 GB de memória, dois núcleos), e não uma TV boa. O que é essencial (escrever e guardar um texto, abrir um PDF do pendrive, usar páginas da internet) não pode depender de uma TV melhor.

## O que o Android TV permite

Respostas de TVs emuladas com Android 12 e 14, em 1080p e 4K (`SondaDesktopTest`).

- **Janelas de outros aplicativos:** não. O Android 12 aceita o pedido de "janela livre" com os ajustes de desenvolvedor ligados, mas ignora o tamanho e abre em tela cheia. Por isso, os aplicativos da TV abrem sempre em tela cheia, e o botão Início volta para a mesa (`Desk.away`).
- **Navegador:** o Android exige o WebView em TVs. Ele funciona dentro das janelas, também em 4K. As TVs trazem versões de 2021 (91) a 2023 (113). O `addDocumentStartJavaScript` não existe na 91; trocar a largura do `viewport` depois de a página abrir funciona em todas. Dos serviços sugeridos, WhatsApp e Khan Academy pedem uma versão mais nova que a 91, e `Engine` avisa e leva à atualização, que é gratuita.
- **Mouse feito pelo launcher:** entregar `MotionEvent` de mouse às próprias telas não precisa de licença. Páginas só aceitam um clique que diga qual botão mudou, e esse campo é escrito pelo pacote do evento (`MouseEvents`).
- **Teclado:** a TV trata todo teclado como americano e não oferece onde trocar. A tradução para o ABNT2 é feita aqui, pelo número de varredura (`Abnt`). Alt+Tab e a tecla Windows não abrem nada do sistema. O teclado da tela lê as teclas antes do aplicativo e fica com parte delas: `Palco.early` as lê antes dele, e, enquanto a pessoa usa um teclado de verdade ou o celular, a janela nem o chama (`FLAG_ALT_FOCUSABLE_IM`).
- **Ponteiro parado por cima:** quando a tela muda embaixo do ponteiro, o Compose não avisa que ele saiu. `Glow` guarda o que está aceso e apaga o que já não está sob o ponteiro.
- **Arrastar:** um passo do ponteiro que atravessa a borda do item chega ao Compose como entrada ou saída, e não como movimento. Quem arrasta ouve os três (`GOING`); senão perde passos, e o encaixe na borda da tela falha em TV lenta.
- **Escrita da direita para a esquerda:** as medidas da mesa contam sempre a partir da esquerda (`AbsoluteAlignment`), e só o conteúdo das janelas se espelha. Menus que abrem junto de um botão usam `Win.side`.
- **Contas do Google:** o Google recusa a entrada em conta dentro de WebView. Google Docs e Google Planilhas abrem no navegador que a TV tiver (`Outside`). O Android TV tem um substituto que se oferece para abrir páginas e só diz que não dá; ele não conta como navegador.
- **Velocidade do mouse:** o Android conta pontos da tela, e não o tamanho dela: em 4K, o mesmo gesto anda metade do caminho. Nenhum aplicativo pode mudar essa velocidade, e os botões de DPI agem dentro do mouse. `Reins` pede o movimento cru (captura de ponteiro, como nos jogos) e anda com o ponteiro da mesa. Só faz isso quando a velocidade pedida é outra que não a da TV, e devolve o ponteiro ao abrir o teclado da tela. Fora do launcher, o ponteiro é o da TV.
- **Botão direito:** muitas TVs o transformam em Voltar antes de qualquer aplicativo. A tecla que chega diz que veio de um mouse, e `Reins.key` faz dela um clique. O botão lateral continua voltando nos mouses que mostraram ter os dois.
- **Captura:** cada janela pode fotografar a si mesma (`PixelCopy`), sem licença. A mesa mostra tudo o que é dela; um aplicativo da TV fica de fora.

## Peças

- `Desk`: as janelas abertas, a ordem e o que se faz com elas. `Geometry` faz as contas, sem tela, e é conferida por testes de unidade.
- `Frame`: a moldura. Posição e tamanho são lidos só na hora de medir e pôr no lugar: arrastar não recompõe o conteúdo. Puxar uma borda move só um contorno; o conteúdo é refeito uma vez, ao soltar.
- `Shell`, `DockBar`, `FloorView`: a mesa, a barra e a área de trabalho. `Grid` faz as contas dos ícones, das pastas e dos widgets.
- `Web`: abas e páginas. Só `Limits.pages` páginas ficam acordadas; as outras viram um `Bundle` e voltam ao serem escolhidas.
- `write/`: o editor. Lê e escreve .docx, lê .odt, gera PDF. Guarda sozinho em `files/textos`.
- `Drives`: pendrives e cartões. Copia para um nome provisório, força a gravação e só então dá o nome certo.
- `DesktopActivity`: de quem é cada tecla. O controle move o ponteiro; um teclado de verdade (que já mostrou ter letras) escreve; num jogo, as setas são do jogo.
- `Cursor`: o ponteiro mora numa janelinha do tamanho dele. Andar é mudar a janelinha de lugar, sem redesenhar a mesa. Com as rédeas do mouse na mão, ele passa a uma folha só dele (`Sheet`, um `SurfaceView` pequeno), que anda sem o Android arrumar janela nenhuma.
- `table/`: a planilha, em Kotlin puro. `Cells` guarda, `Formula` lê e traduz as contas (o arquivo guarda os nomes em inglês, a tela mostra no idioma), `Calc` calcula, `Look` entende o que se digita e formata, `Papers` lê .xlsx, .ods e .csv e grava .xlsx e .csv, `Acts` copia, ordena, preenche e desfaz. Os estilos, as fórmulas e as larguras ficam; gráficos, imagens e casas mescladas, não, e a janela avisa.
- `Board`, `Ruled`, `TableView`: a janela da planilha. O desenho é um só, e só das casas à vista. Escreve-se num único campo do Android, escondido até a primeira letra. Guarda sozinha em `files/planilhas`.
- `Pad`: a linha direta do celular (WebSocket), só na rede da casa, com a chave sorteada do código QR e recusando pedidos que não venham da própria página.

## Leitor de PDF

O Android desenha as páginas (`PdfRenderer`), mas não lê as letras delas antes do Android 15. Por isso há duas metades:

- `pdf/PdfFile` e `pdf/PdfBook`: Kotlin puro, sem Android. Abrem o arquivo (índice clássico, comprimido ou quebrado; RC4 e AES sem senha de abertura) e devolvem o sumário e as palavras de cada página com o lugar delas. É o que dá busca, marcação na folha e cópia. Nada é lido antes de alguém pedir.
- `pdf/Pages`: a pintura, em fila única, com teto de memória por TV. A página parada ganha um recorte com todos os pontos da tela; em movimento, estica a imagem que já existe.
- `pdf/Reader`: o estado da leitura (zoom, giro, duas páginas, marcas, busca), igual na janela e na TV. `desk/PdfWindow` e `ui/PdfActivity` são só as duas caras.
- `pdf/Reading`: onde cada leitura parou, em `files/leituras.json`. Fica na TV.

O Android mata sem aviso o processo que estiver com um arquivo aberto num pendrive retirado. Por isso o PDF do pendrive é lido de uma cópia provisória (`Passage`), e as cópias do gerenciador rodam num processo à parte (`files/Carrier`, `:copia`): se ele morrer, o launcher conta o que houve e segue.

Ainda não há: PDF com senha de abertura, links clicáveis dentro da página, grifos e formulários.

## Regras de leveza

- Parada, a mesa não desenha nenhum quadro. Nenhum widget tem animação contínua.
- Nada consulta em laço o que o Android pode avisar (mouses, pendrives, notificações).
- O papel de parede fica só na memória de vídeo (`Bitmap.Config.HARDWARE`).
- Fora da tela, as páginas param na hora e dormem em dois minutos. Ao sair, tudo é desmontado, e as janelas ficam escritas em `desk-session.json`.
- `Pace` mede quadros, atrasos, abertura e memória do mesmo jeito na TV da pessoa (Personalizar, Desempenho) e nos testes (`m10_leveza`).

## Vídeo de fundo e decodificador
Vale para o launcher inteiro. Muitas TVs têm um só decodificador de 4K, então:
- Um vídeo de fundo por vez (`Turn`, em ui/AerialWall.kt), e quem sai da tela para de verdade (`stop`), não só pausa. Vale também para câmeras, canais e reprodutor.
- Antes de cada vídeo aéreo abrir, `VideoGuard` grava uma anotação em disco; ela só sai depois de 20 s tocando bem. Se a TV travar no meio, o launcher volta com uma paisagem parada, e só o "Ver agora" tenta de novo, com um arquivo mais leve.
- Erro de rede e erro da TV têm avisos diferentes. Três falhas seguidas dão lugar à imagem parada.
- A compilação pedida ao Android (`Tv.compile`) espera o vídeo acabar.
- Em 22/12/2026, na TCL C6K, os vídeos da Apple travaram a TV inteira na primeira vez e funcionaram depois de reiniciar. Não se repetiu no emulador, e a causa não foi provada.

## Testes

`[novo:mesa,mesaapps,mesatexto,mesaweb,mesausb,mesa4k,mesafraca]` na mensagem do commit. `mesafraca` é a TV modesta; `mesa4k`, a TCL C6K (Android 12, tela de 4K). As partes da mesa rodam no Android 12: a TV emulada com Android 14 cai sozinha quando há uma superfície de vídeo por cima da janela, com ou sem o launcher ter falhado. `mesaweb14` e `mesalinks14` conferem o navegador mais novo num aparelho comum, com a pintura feita por dentro do Android.

Nas medidas de `m10_leveza`, os quadros por segundo do emulador são piores que os de uma TV, porque ali o processador também pinta. O que se compara entre versões é o custo de cada quadro para a interface, em milésimos de segundo, e a memória.

`mesaidiomas` abre cada janela, o leitor e as telas de ajuste em todos os idiomas, reprova letra cortada e botão fora da janela, e anota o que terminou em reticências.

`mesamouse`, `mesamouse4k`, `mesadireito`, `mesadireitoweb` e `mesacaptura` cuidam do mouse, com um USB simulado; `mesaplanilha`, `mesaplanilha2` e `mesaplanilhafraca`, da planilha. `PlanilhaTest` confere as contas e os arquivos sem emulador.

As partes do leitor são `pdf`, `pdfusb` (pendrive puxado no meio), `pdf4k` e `pdffraca`. `PdfTest` confere a leitura do arquivo sem emulador.

O mouse e o teclado de USB são simulados com `uinput`, e o pendrive, com o disco virtual do `sm`.

## O clique e o teclado

- A cada clique de mouse, o Compose tira o foco de quem o tinha. `Firm` o devolve ao texto, à folha ou à página em uso, ou ao que acabou de ser clicado.
- Com a tela sem foco, `keepFocus` desvia o primeiro pedido para o último item que o teve. Um campo da mesa pede com `FocusRequester.grab()`, que insiste.
- O teclado da TV, mesmo escondido, marca a palavra encostada no cursor e, ao recomeçar, pode pôr o cursor no fim. `Quill.write` encerra a marca antes de escrever, e `Words` recusa a mudança logo depois de uma escolha pelo menu.
- Quem grava um arquivo garante que ele chegou ao disco antes de fechar. Por isso, docx e xlsx escrevem num `Loan`, que não fecha o arquivo de quem o abriu.
- Partes do teste: `mesafoco`, `mesadireito`, `mesadireitoweb`, `mesacaptura`, `mesamouse`, `mesamouse4k`, `mesaplanilha`, `mesaplanilha2`, e as da TV modesta. `[peso:COMMIT]` na mensagem diz quanto o aplicativo cresceu desde aquele ponto.
