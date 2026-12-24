# O descanso da TV, a música e os vídeos aéreos

Da 1.5.2. O código está em `system/Vigil.kt` e `ui/CalmActivity.kt`; os testes, em `DescansoTest`.

## O que uma TV faz sozinha

Lido numa TV emulada com o Google TV (Android 12), de fábrica:

| Ajuste do Android | Valor | O que acontece |
| --- | --- | --- |
| `system screen_off_timeout` | 600000 (10 min) | entra a proteção de tela dela, `com.google.android.apps.tv.dreamx/.service.Backdrop`: galeria de arte ou Google Fotos |
| `secure sleep_timeout` | 1200000 (20 min) | a TV desliga |
| `secure attentive_timeout` | -1 (desligado) | se ligado, desliga a TV mesmo com um filme na tela; só um botão ou um toque zera a conta |

Até a 1.5.1 o launcher nunca pedia para a tela ficar acesa. Para a TV, os vídeos aéreos eram uma tela parada: aos dez minutos entrava a
proteção dela por cima, e aos vinte ela desligava, com música tocando ou não.

Três detalhes que decidiram o desenho:

- Durante uma proteção de tela do Android (um "sonho"), pedir a tela acesa não vale nada: a TV dorme no `sleep_timeout` do mesmo jeito. Por
  isso a do launcher, por cima de outro aplicativo, é uma tela comum (`CalmActivity`), e a registrada no Android (`Screensaver`) passa a vez a ela.
- Do Android 12 em diante, o Google TV não oferece menu para escolher outra proteção de tela.
- Cobrir outro aplicativo só pelo tempo sem uso seria um erro: podia ser um filme. Quem está com um filme na tela segura a TV acordada, e a
  proteção dela não entra. Então o sinal para o launcher entrar é a própria proteção da TV ter entrado (`ACTION_DREAMING_STARTED`).

## O que o launcher faz

1. Com a proteção de tela dele à mostra, ou perto disso na tela inicial, pede a tela acesa (`FLAG_KEEP_SCREEN_ON`).
2. Com música tocando em outro aplicativo, segura a tela acesa (`SCREEN_BRIGHT_WAKE_LOCK`, com prazo, renovado enquanto toca), a não ser que a
   proteção da TV vá entrar antes de ela desligar e o launcher possa tomar o lugar.
3. Contra o `attentive_timeout`: com o assistente ligado, aperta um OK que só a própria tela recebe, a cada três minutos. No Android 12, em que esse
   caminho não existe, é um toque no canto. Só com o foco na tela do launcher: um aviso da TV por cima poderia receber o botão.
4. Se a proteção da TV entrar por cima de outro aplicativo, abre a dele por cima. Se ela insistir três vezes em cinco minutos, desiste.
5. Sem música e sem ninguém mexer, tudo isso vale por até oito horas (o tempo se escolhe). Depois, a TV volta às regras dela.

Nenhum ajuste da TV é mudado. A exceção é antiga e pede um OK: sem o assistente, ligar "No lugar da proteção de tela da TV" grava a do launcher em
`screensaver_components`; desligar devolve o valor anterior.

## O que só a TV de verdade diz

O fabricante pode ter um relógio próprio, fora do Android, para desligar sem uso ou sem sinal. O emulador não tem esse relógio.
