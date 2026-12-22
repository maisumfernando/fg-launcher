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

MEDIDAS
