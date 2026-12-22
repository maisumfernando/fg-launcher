# Câmeras na tela inicial

Notas para quem mexe em `camera/Previews.kt`, `camera/Eye.kt`, `camera/Dye.kt`, `camera/Stills.kt` e `ui/CameraCards.kt`.

## O que a pessoa vê

- Uma câmera pode ficar entre os favoritos, guardada como `cam:<id>` na mesma lista dos aplicativos. Versões antigas ignoram esse item, e a cópia de segurança continua valendo nos dois sentidos.
- A miniatura mostra a câmera ao vivo ou, com a prévia desligada (`Config.cameraLive`), a última imagem vista, com a hora.
- OK abre em tela cheia. Segurar OK abre o menu da câmera, igual nos favoritos e na fileira "Câmeras".
- Com problema, o cartão escurece a última imagem e diz o que houve: "Sem resposta", "Senha recusada" ou "Sem imagem".

## Por que não o reprodutor comum

O reprodutor da tela cheia usa o circuito de vídeo da TV. Ele só aguenta alguns vídeos de cada vez, e um filme numa janela flutuante ou em outro aplicativo pode precisar dele. Além disso, a tela inicial das TVs de 4K é pintada numa superfície à parte (`Palco`), e lá dentro uma `TextureView` não anda.

Por isso a miniatura tem um caminho só dela:

1. `RtpSession` pede a transmissão leve da câmera (`lowUrl`), a que os aplicativos das marcas usam nas grades.
2. `Eye` entrega os quadros a um decodificador que roda no processador (`isSoftwareOnly`).
3. `Dye` transforma o quadro numa imagem pequena, já só com a lente escolhida.
4. O cartão lê a imagem na hora de pintar (`tick`). Um quadro novo não recompõe nem mede nada: só repinta aquele retângulo.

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

## Medidas

`c06_peso_leveza` e `c09_engasgada_leveza`, em `CamerasTelasTest`, com câmeras de mentira de 640 por 360, 15 quadros por segundo e 450 kbps. Os números são de TVs emuladas e do aplicativo de testes, sem as otimizações da versão publicada: servem para comparar um caso com o outro, e não para prever uma TV de verdade.

TV de 1 GB e dois núcleos, Android 8. O processador e a memória somam o launcher e o decodificador; a porcentagem é sobre os dois núcleos.

| Caso | Processador | Memória |
| --- | --- | --- |
| Prévia desligada, 4 câmeras | 0% | 118 MB |
| 1 ao vivo | 8% | 111 MB |
| 2 ao vivo | 14% | 117 MB |
| 4 à vista, 2 delas ao vivo | 14% | 125 MB |
| 8 à vista, 2 delas ao vivo | 15% | 134 MB |
| 8 ao vivo, sem o limite | 49% | 160 MB |
| 1 só com a transmissão pesada, de 1080p | 3% | 127 MB |
| Reprodutor comum, 1 câmera (até a 1.3) | 9% | 120 MB |
| Reprodutor comum, 4 câmeras | 28% | 146 MB |

No emulador, o reprodutor comum também decodifica no processador. Numa TV de verdade, essa parte iria para o circuito de vídeo, que é justamente o que se quer deixar livre.

Andar pela fileira não ficou mais lento: o trabalho da interface por quadro ficou entre 1 e 2 ms na metade dos quadros com a prévia ligada, e em 5 ms com ela desligada, medida primeiro, com o aplicativo ainda frio. Com todos os núcleos ocupados por outra coisa, 18 toques levaram 1,75 s com a prévia desligada e 1,86 s com ela ligada.

Por isso a prévia vem ligada em todas as TVs.
