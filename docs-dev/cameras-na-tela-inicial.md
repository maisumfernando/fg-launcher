# Câmeras na tela inicial

Notas para quem mexe em `camera/Previews.kt`, `camera/Eye.kt`, `camera/Dye.kt`, `camera/Stills.kt` e `ui/CameraCards.kt`.

## O que a pessoa vê

- Uma câmera pode ficar entre os favoritos, guardada como `cam:<id>` na mesma lista dos aplicativos. Versões antigas ignoram esse item, e a cópia de segurança continua valendo nos dois sentidos.
- A miniatura mostra a câmera ao vivo ou, com a prévia desligada (`Config.cameraLive`), a última imagem vista, com a hora.
- OK abre em tela cheia. Segurar OK abre o menu da câmera, igual nos favoritos e na fileira "Câmeras".
- Com problema, o cartão escurece a última imagem e diz o que houve: "Sem resposta", "Senha recusada" ou "Sem imagem".

## Por que não o reprodutor comum

O reprodutor da tela cheia usa o circuito de vídeo da TV. Ele só aguenta alguns vídeos de cada vez, e um filme numa janela flutuante ou em outro aplicativo pode precisar dele. Além disso, a tela inicial das TVs de 4K é pintada numa superfície à parte (`Palco`), e lá dentro uma `TextureView` mostra o primeiro quadro e para.

Por isso a miniatura tem um caminho só dela:

1. `RtpSession` pede a transmissão leve da câmera (`lowUrl`), a que os aplicativos das marcas usam nas grades.
2. `Eye` entrega os quadros a um decodificador que roda no processador (`isSoftwareOnly`).
3. `Dye` transforma o quadro numa imagem pequena, já só com a lente escolhida.
4. O cartão lê a imagem na hora de pintar (`tick`). Um quadro novo não recompõe nem mede nada: só repinta aquele retângulo. As imagens de todas as câmeras entram na tela juntas, no máximo dez vezes por segundo.

## Da miniatura à tela cheia

Da 1.6. Até ali, abrir a câmera encerrava a conversa da miniatura e começava outra do zero, e a tela esperava por ela: a imagem de há pouco,
escurecida, com o sinal de espera.

Agora, no instante do OK, a imagem da miniatura cresce até a tela inteira ali mesmo, por cima da tela inicial (`Growing`), e só então a tela
cheia abre por baixo, já com ela. Essa tela nasce transparente e vira uma tela comum depois do primeiro quadro (`Fg.Swift`): era o único jeito de dispensar a tela de abertura
do Android, que fazia um clarão no meio e que, no Android 12, um launcher não pode desligar nas telas dele.

A conversa da miniatura é segurada (`Previews.hold`) antes de a tela inicial sair da frente. Ela passa a mostrar todos
os quadros, sem o limite de dez pinturas por segundo, no tamanho que a câmera mandar, e é ela que ocupa a tela inteira. A imagem nítida abre
ao mesmo tempo por outra conversa e entra por baixo; quando o primeiro quadro dela chega, a leve some em um quarto de segundo e termina.

Por que não abrir a imagem nítida antes, com a câmera só em foco: custaria uma segunda conversa por câmera o tempo todo, com dois a quatro
megabits por segundo cada, e muitas câmeras baratas só atendem uma ou duas. Com a miniatura que já está aberta, a espera some sem nada disso.

Câmeras que atendem uma conversa por vez:

- Se a nítida é recusada, ou não vem em seis segundos e meio, com a miniatura ainda andando, a miniatura termina e a nítida tenta de novo do
  mesmo jeito. Se der certo, a câmera fica marcada (`Camera.solo`), e da vez seguinte a miniatura termina antes. A tela mostra a última imagem dela.
- `Doors` faz toda conversa nova esperar o adeus da anterior com o mesmo endereço, por no máximo 1,8 segundo. Sem isso, a câmera barata ainda
  contava a vaga como ocupada: recusava, ou aceitava e não mandava imagem.

Medido no emulador, do OK até a imagem ocupar a tela inteira (`CamerasTelasTest`, partes `campassa` e `campassa14`):

| | Android 12 | Android 14 |
| --- | --- | --- |
| Como era | 2,7 a 3,7 s | 3,5 s |
| Agora | 0,5 a 0,7 s | 0,6 a 0,9 s |

A maior parte desse meio segundo é o emulador entregando o botão. Em nenhuma das fotos, tiradas a cada décimo de segundo, a tela ficou escura no
meio. O custo é a segunda conversa com a mesma câmera durante a passagem, de um a dois segundos; depois sobra só a nítida.

Conferido só com câmeras de mentira (`tools/camera_teimosa.py`): a que recusa a segunda conversa, a que aceita e não manda nada, a que demora três
segundos e a que congela sem fechar a conexão.

## Quando ela para

`Previews.settle` decide quem fica ao vivo. Uma conversa só fica aberta se o cartão está à vista, a tela inicial está na frente e nada a cobre. Outro aplicativo, ajustes, modo calmo, proteção de tela e tela apagada encerram tudo na hora, com `TEARDOWN`, porque muitas câmeras só atendem uma ou duas pessoas de cada vez. Rolar a tela e voltar em até seis segundos aproveita a conversa.

Enquanto a pessoa navega (`Fluid.busy`), os quadros são decodificados, mas não pintados.

## Limites

`Previews.Room` diz quantas ficam ao vivo e quantas têm conversa aberta. As demais mostram só os quadros inteiros, que as câmeras mandam a cada um a quatro segundos, com a hora na etiqueta.

| TV | Ao vivo | Com conversa aberta |
| --- | --- | --- |
| Até 1,5 GB de memória ou dois núcleos | 2 | 6 |
| As outras | 4 | 9 |
| Sem decodificador que rode no processador | 1, a do foco | 1 |

Câmera sem transmissão leve, acima de 1280 por 720 (720 por 480 nas TVs modestas), também fica só com os quadros inteiros. Se o processador não acompanha três vezes em dois minutos, a câmera passa um minuto só com os inteiros e tenta de novo.

## O foco ao fechar o menu

Fechar o menu de uma câmera, numa fileira de baixo, às vezes deixava a tela sem item em foco. Quando a janela sumia, o sistema dava o foco ao primeiro item, a lista rolava até ele, e o item de antes saía da tela antes de receber o foco de volta. `Nest.shielded`, em `ui/kit/Focus.kt`, agora recusa esse foco do sistema até o item de antes pedir o dele. Vale para toda janela do launcher, e só enquanto ela está aberta ou fechando: posta o tempo todo, a regra tomava o lugar da que faz cada fileira voltar ao item de antes, e o teste dos jogos acusou. `c10_foco_volta` abre e fecha o menu 24 vezes.

## Medidas

`c06_peso_leveza` e `c09_engasgada_leveza`, em `CamerasTelasTest`, com câmeras de mentira de 640 por 360, 15 quadros por segundo e 450 kbps. Os números são de TVs emuladas e do aplicativo de testes, sem as otimizações da versão publicada: servem para comparar um caso com o outro, e não para prever uma TV de verdade.

### TV de 1 GB e dois núcleos, Android 8

O processador e a memória somam o launcher e o decodificador; a porcentagem é sobre os dois núcleos. "Pinturas" é quantas vezes por segundo a tela inicial foi refeita.

| Caso | Processador | Memória | Pinturas |
| --- | --- | --- | --- |
| Prévia desligada, 4 câmeras | 0% | 115 MB | 0 |
| 1 ao vivo | 9% | 114 MB | 7 |
| 2 ao vivo | 15% | 120 MB | 9 |
| 4 à vista, 2 delas ao vivo | 15% | 126 MB | 10 |
| 8 à vista, 2 delas ao vivo | 16% | 134 MB | 10 |
| 8 ao vivo, sem o limite | 47% | 162 MB | 10 |
| 1 só com a transmissão pesada, de 1080p | 2% | 127 MB | 1 |
| Reprodutor comum, 1 câmera (até a 1.3) | 11% | 119 MB | 15 |
| Reprodutor comum, 4 câmeras | 34% | 147 MB | 17 |

No emulador, o reprodutor comum também decodifica no processador. Numa TV de verdade, essa parte iria para o circuito de vídeo, que é justamente o que se quer deixar livre.

Andar pela fileira não ficou mais lento: na metade dos quadros, o trabalho da interface ficou entre 1 e 3 ms com a prévia ligada, e em 5 ms com ela desligada, medida primeiro, com o aplicativo ainda frio. Com todos os núcleos ocupados por outra coisa, ficou em 1,0 ms ligada e 1,6 ms desligada, mas o tempo total de 18 toques variou: em uma rodada, 1,75 s desligada e 1,86 s ligada; em outra, 1,71 s e 2,65 s.

### TV de 4K e quatro núcleos, Android 12

Neste emulador, quem pinta a tela é o processador, e não a placa de vídeo; por isso, só a parte do decodificador serve de comparação. Ela usou 2% dos quatro núcleos com 1 câmera ao vivo, 7% com 2 e 13% com 4, e continuou em 13% com 8 à vista. As pinturas ficaram em 10 por segundo, com qualquer número de câmeras.

`c08_no_palco` confere, em fotos da tela, que a miniatura anda na superfície à parte das TVs de 4K. O reprodutor comum, no mesmo lugar, mostrou o primeiro quadro e parou.

### Conclusão

A prévia vem ligada em todas as TVs, com o teto da tabela de limites.
