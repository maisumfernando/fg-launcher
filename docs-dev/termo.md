# O termo de uso dentro do launcher

O texto é do Fernando e mora na página, em `docs/termo.html`, com as traduções em `tools/site/textos/`. O launcher repete as mesmas palavras em `core/Terms.kt` e em `assets/i18n/`, e `TermoTest` falha se um idioma disser algo diferente do outro. Mudou na página, muda nos dois.

- **Quando aparece:** em `MainActivity`, antes de qualquer outra tela do launcher, enquanto `Pact.answer` não for `YES`. Nunca numa janela por cima de outro aplicativo.
- **Onde fica a resposta:** no arquivo `termo` das preferências do aplicativo (`system/Pact.kt`), fora das configurações que se copiam entre TVs. Nada sai da TV.
- **Mostrar de novo:** só se o termo mudar de verdade. Aí se sobe `Terms.EDITION`.
- **Quem recusa:** `Hub.ready` fica falso, e o launcher para de tomar o Início, a engrenagem e os botões, de abrir coisas ao ligar e de se religar. `Original.home` abre a tela da própria TV, também quando o launcher é a tela inicial do Android.
- **O que espera a resposta:** os avisos de `MainActivity.greet`, o recado da versão nova e "Ao ligar a TV, abrir" (`Hub.home`).

## Testes

Nas compilações de teste (`BuildConfig.BANCADA`), o termo só aparece com `settings put global fg_termo 1`. As partes são `termo*`, `termoidiomas` e `subirtermo*`, esta com a 1.7 publicada recebendo a versão nova no botão, por arquivo e sozinha.
