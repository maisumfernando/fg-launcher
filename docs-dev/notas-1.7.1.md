Uma correção importante, recomendada para todos. O FG Launcher 1.7.1 é igual à 1.7, com dois consertos, e tudo o que você configurou continua como estava.

## O que foi corrigido

- **A TV podia reiniciar sem parar.** Acontecia com "Reiniciar a TV" escolhido em Ajustes, Tela inicial, "Ao ligar a TV, abrir", e a conexão avançada ligada. Esse lugar não aceita mais reiniciar nem desligar a TV, e quem já tinha escolhido volta à tela inicial.
- **A TV podia não ligar mais.** "Desfazer tudo o que mudei na TV" e "Desinstalar o FG Launcher", usados depois de mexer nos ajustes de HDMI do launcher, podiam deixar um deles em branco. O Android 11 ainda liga assim, mas o Android 12 não. Agora esses ajustes voltam a ser como eram, e os que ficaram em branco são consertados sozinhos depois da atualização.

## Como atualizar

**Quem tem a 1.7:** o próprio launcher avisa. Para não esperar, abra Ajustes, Atualizações, Verificar atualizações. Durante a troca, a tela original da TV aparece por alguns segundos. É normal: é só esperar o launcher voltar.

**Quem tem a 1.6:** ela não avisa. Instale a 1.7.1 uma vez, por cima, do mesmo jeito que instalou a primeira.

**Quem tem a 1.0 ou a 1.1:** a chave de assinatura mudou na 1.6. Desinstale o FG Launcher pelos ajustes da própria TV, e não por dentro dele, e depois instale a 1.7.1.

**Instalar:** na TV, abra [maisumfernando.github.io/fg-launcher](https://maisumfernando.github.io/fg-launcher/) no navegador e aperte OK em "Baixar o FG Launcher".

## Se a sua TV está reiniciando sem parar

- **Se a tela inicial chega a aparecer:** nesse intervalo, desinstale o FG Launcher pelos ajustes da própria TV. Ou abra o modo de segurança do Android, se a sua TV tiver um: nele o launcher não roda, e dá para desinstalá-lo com calma.
- **Se ela não passa do logotipo:** só a restauração de fábrica, pelo modo de recuperação da TV, resolve. O caminho muda conforme a marca, e ela apaga aplicativos, contas e configurações.

## Qual arquivo baixar

| Arquivo | Para quem |
|---|---|
| FG-Launcher.apk | A versão completa |
| FG-Launcher-Leve.apk | Se a TV disser "App bloqueado para proteger o dispositivo". Não tem o remapeamento de botões, o ponteiro nem os avisos |
| FG-Ponte.apk | Opcional, no celular Android: leva as notificações para a TV |

Os arquivos com "atualizacao" no nome são os que o launcher baixa sozinho. São iguais aos outros.

## Bom saber

- As duas falhas e os dois consertos foram provados em TVs simuladas com Android 11, 12 e 14, e não em TVs de verdade. Se algo sair diferente na sua, [conte aqui](https://github.com/maisumfernando/fg-launcher/issues).
- Uma TV que reinicia ou não liga pode ter outras causas, sem relação com o launcher.
- O que a 1.7 trouxe está nas [notas dela](https://github.com/maisumfernando/fg-launcher/releases/tag/v1.7), e a lista completa em [Novidades](https://github.com/maisumfernando/fg-launcher/blob/main/CHANGELOG.md).
