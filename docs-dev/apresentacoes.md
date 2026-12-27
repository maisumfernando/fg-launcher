# Leitor de apresentações

Como o launcher abre HTML, PDF, `.pptx` e `.odp` na TV, e como o celular vira passador. O código está em `app/src/main/java/com/fglauncher/app/slides`, com as telas em `ui/StageActivity.kt`, `ui/OpenActivity.kt` e `ui/tools/Slides.kt`, e a página do celular em `assets/celular.html`, na seção `apresentar`.

## As peças

| Peça | O que faz |
| --- | --- |
| `Decks`, `DeckNotes` | Diz o tipo de cada arquivo e guarda onde a pessoa parou, em `apresentacoes.json` |
| `Show` | O que toda apresentação sabe fazer: avançar, voltar, ir a um slide, dar título, anotações e miniatura |
| `PdfShow` | PDF, com as folhas do leitor de PDF (`pdf/Pages`) |
| `HtmlShow` | Uma página HTML inteira, num WebView isolado |
| `OfficeShow` | `.pptx` e `.odp`: `slides/office` lê o arquivo e entrega cada slide a `assets/slides/palco.html`, que o desenha e anima |
| `Talk` | A apresentação que está acontecendo. Controle, mouse e celular mandam aqui, e TV e celular mostram o que está aqui |

Para abrir de qualquer lugar do launcher: `StageActivity.show(hub, context, arquivo)`. Um PDF vai para a apresentação quando todas as folhas têm a mesma forma de slide (16:9, 16:10 ou 4:3); os outros vão para o leitor de sempre. O que a pessoa escolher uma vez para aquele PDF fica guardado.

O primeiro item da ferramenta é a amostra, uma apresentação do próprio launcher com os recursos dele. Ela vem no APK e abre pelo mesmo caminho das outras. Como mudá-la: `docs-dev/apresentacao-de-amostra.md`.

## HTML

A página recebe teclas de verdade: as setas, Enter, Espaço e Esc chegam a ela como de um teclado. O launcher não troca as teclas dela nem adivinha animações: a seta para a direita faz o que o autor programou. `assets/slides/ajuda.js` entra no começo da página só para responder quantos slides há, qual está à mostra, quais são os títulos e as anotações, e para encontrar o botão de tema. Quando a página não tem slides reconhecíveis, as teclas continuam valendo, e só ficam de fora as miniaturas e a contagem.

A página é montada com 1920 pontos de largura, como num projetor, e a escala vai escrita na etiqueta `viewport`. Sem a escala, o navegador do Android encolhe tudo para caber também o slide que espera ao lado, fora da tela. Para conferir no computador, abra a página no Chrome com a tela de um aparelho móvel: `visualViewport.width` tem de dar 1920.

O que ela não alcança, provado em `SlidesTelasTest#s02_html_de_ma_fe`:

- cada arquivo tem um endereço inventado só dele, e só o próprio arquivo é entregue ali: nada do disco, dos ajustes ou de outra apresentação
- nenhuma função do launcher é oferecida à página; ele pergunta e ela responde
- a rede vem fechada. Se a página pede letras ou imagens da internet, a pessoa decide uma vez por arquivo; endereços da casa (roteador, câmeras, o painel do celular) ficam fechados sempre
- câmera, microfone, lugar, janelas novas, downloads e links para fora são recusados

O navegador do Android, em qualquer página, pede a letra dos emojis aos serviços do Google assim que nasce e fica de cinco a dez segundos ligado a eles. Se eles caem bem nessa hora, o Android encerra o launcher junto e a tela inicial reabre. Vem do próprio navegador (medido no Android 14, com uma apresentação comum e com a de amostra) e não há como desligar de dentro do aplicativo. No Android 14 emulado os serviços recomeçam sozinhos uma vez depois de ligar, e é o que derruba um teste de vez em quando: `servicosDePe`, no `SlidesTelasTest`, espera isso passar.

## PowerPoint e LibreOffice

O que sai como no original ou bem perto: textos com estilos, listas, colunas e caixas que encolhem; as 187 formas prontas e as desenhadas à mão; cores do tema, degradês, texturas e transparência; imagens com corte e recorte; tabelas; gráficos de colunas, barras, linhas, área, pizza, rosca, dispersão, bolhas e radar; fundos, modelos e numeração; vídeos e sons que estão no arquivo; anotações; links entre slides; letras incluídas sem compactação.

O que sai mais simples:

- animações: entradas e saídas viram surgir, deslizar, cortina ou crescer, na ordem, no clique e no tempo do autor. Ênfases e trajetos não se movem
- passagens de slide: as mais usadas são iguais; as outras viram uma troca suave
- SmartArt: aparece pelo desenho que o PowerPoint guarda junto; sem ele, o texto sai em lista
- texto em arco e 3D saem planos; equações saem como texto
- figuras EMF, WMF e TIFF, que só o Windows desenha: ficam de fora, e um aviso diz isso uma vez
- letras que a TV não tem: Calibri e Times New Roman são trocadas por outras de mesma medida, que o launcher leva; as demais, pela mais parecida

O que não abre: `.ppt`, de antes de 2007, com a explicação de como salvar em `.pptx` ou PDF; arquivo com senha; filme de formato que a TV não toca.

Um arquivo feito para travar o leitor encontra limites: XML com definições próprias, fundo demais ou grande demais é recusado, e um slide estragado não derruba os outros.

## O celular

A página pergunta `deck?v=N` e a resposta fica à espera até algo mudar. Os botões são `deck/next`, `prev`, `press`, `go?i=`, `dark`, `dot`, `spot`, `hand`, `off`, `play` e `exit`; as imagens, `deck/pic` (o que a TV mostra) e `deck/pic?i=` (miniatura). O dedo no slide vai pela linha direta do trackpad, como `p,x,y`, de 0 a 1. Só com um celular olhando a TV fotografa os slides. O cronômetro mora no celular.

## Conferir

- `SlidesTest` e `DecksTest`, na máquina: conteúdo, passos, reconhecimento, arquivos quebrados e de má-fé
- `SlidesTelasTest`, no emulador: `[novo:slidesa,slidesb,slidesc,slidesd]` no Android 12, `slides14…` no 14, `slidesfraca…` no 8 com 1 GB, `slidesusb`, `slidespeso`, `slidespeso4k`
