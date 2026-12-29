# A apresentação de amostra

O primeiro item do leitor de apresentações, "FG Launcher" com o número da versão. Mostra os recursos do launcher, do que mais impressiona ao mais simples, e serve a dois públicos: quem quer ver do que o leitor é capaz e o Fernando, que a passa na TV para gravar os vídeos.

É um arquivo HTML só, `app/src/main/assets/slides/amostra.html`, sem internet e sem nada de fora. **Não se edita esse arquivo:** ele sai das fontes em `tools/amostra`, com `python3 tools/amostra/montar.py`. Os ícones vêm do próprio launcher (`ui/kit/Icons.kt`): quem mexe neles refaz a amostra.

## Em cada versão nova

O Fernando pediu, em 27/12/2026: "Toda vez que uma nova versão for lançada, você atualiza essa apresentação de slides para que ela contenha as novidades e os recursos novos".

1. Ler o `CHANGELOG.md` da versão e escolher o que merece aparecer. Um recurso grande ganha um slide; um pequeno entra num slide que já existe.
2. Somar as funções novas em `funcoes.txt`, na seção delas. É dessa lista que sai o "+100" do último slide. Quando ela passar da próxima centena, mudar `TOTAL` em `slides/fim.html`.
3. Conferir no código cada coisa que os slides dizem, também os antigos: um nome de botão que mudou, um caminho em Ajustes, uma quantidade ("dezenove ferramentas", "sete jogos").
4. Escrever a versão em `versao.txt`. Enquanto lá estiver a anterior, "Compilar e testar" falha com esse aviso.
5. Rodar `montar.py` e enviar com `[amostra] [novo:amostra,amostra4k,amostrafraca,amostralinguas]` na mensagem.
6. Olhar as folhas de fotos de todos os slides e as capturas das TVs, uma por uma.

O peso é parte do aplicativo. Na 1.7 a amostra soma cerca de 515 KB ao APK. Um slide novo sem foto custa de 2 a 4 KB; uma foto de tela inteira, de 25 a 60 KB. Se ela passar de 700 KB, tirar antes de pôr.

## Pôr um slide

1. Criar `slides/nome.html`: uma linha de cabeçalho, a cena, o `<style>` e o `<script>`. Copiar um parecido é o caminho mais curto.
2. Pôr `nome` no lugar certo de `ordem.txt`. Para tirar um slide, basta apagar a linha dele e o arquivo.
3. Pôr `nome.titulo` e `nome.texto` em `textos/pt-BR.json` e nos outros idiomas. O trecho entre asteriscos sai na cor do slide. `nome.olho` é a linha pequena de cima e `nome.selo1`, `nome.selo2` são as etiquetas, quando houver.
4. Rodar `montar.py`. Ele aponta frase sem tradução, ícone ou imagem que não existe, imagem que sobrou e endereço de fora.

O cabeçalho:

| Campo | O que diz |
| --- | --- |
| `luz` | As duas cores da luz do fundo |
| `passa` | A passagem para entrar nele. Cada slide tem a sua, ligada à cena: o obturador nas câmeras, a bola no futebol, o leque de cores nos temas. Elas ficam em `COBRE`, no `motor.js` |
| `forma` | `lado`, texto de um lado e cena do outro; `meio`, com a cena maior; `tela`, com a cena na tela toda |
| `cores` | `c` é a cor do slide |
| `olho`, `onde`, `glifo` | A linha de cima, o caminho nos menus e o ícone dele |
| `texto` | `false` quando o slide desenha o próprio texto |

Dentro do slide, `{{ic:nome}}` é um ícone do launcher, `{{t:chave}}` uma frase de `textos`, `{{l:Nome}}` um texto que o launcher já traduz e `{{s:apps.0}}` um nome de exemplo. O `l:` é sempre melhor que uma frase nova: sai igual ao botão de verdade, e já está nos 19 idiomas.

No `<script>`, `el` é o slide e `c` cuida do tempo: `c.t(ms, f)` espera, `c.cada(ms, f)` repete, `c.ciclo(ms, [[quando, f]])` roda uma história em volta, `c.quadro(f)` desenha a cada quadro e `c.move(e, quadros, opções)` anima. Tudo para sozinho quando a pessoa sai do slide. `LEVE` é verdadeiro na TV fraca: menos peças, sem partículas, a mesma cena.

## O que manter

- Cada slide com um efeito e uma passagem só dele. Slide novo pede passagem nova: `faz()` monta uma com as peças, de onde vêm, para onde vão e a vez de cada uma, em três ou quatro linhas. É o que o Fernando mais cobra.
- Tudo grande, para ler do sofá e no vídeo: título de 88 a 124, texto de 42, nada abaixo de 25 que precise ser lido.
- Fundo escuro. Nada de marca, capa, escudo ou personagem de ninguém: os aplicativos, os times e as músicas são inventados. As fotos levam o crédito no canto.
- Só `transform` e `opacity` nas animações. O resto engasga nas TVs.
- O navegador das TVs antigas é de 2017. Sem `gap` em `flex`, `inset`, `aspect-ratio`, `clamp()`, `conic-gradient`, `?.` nem `??`.
- Na TV com Android 8, o navegador é o Chrome 58. Use sempre `c.move` em vez de `animate`: ele separa as animações em que falta uma propriedade em algum quadro, que o Chrome 58 recusa.
- Uma animação de `opacity` num elemento com `preserve-3d` achata a cena: o esmaecer vai num elemento em volta.
- Texto sem travessão e sem anunciar o que o slide vai fazer.

## As peças

| Arquivo | O que é |
| --- | --- |
| `montar.py` | Junta tudo no HTML. Com `--conferir`, só diz se o do aplicativo está em dia |
| `base.html`, `estilo.css`, `motor.js` | O palco, as passagens, as teclas e os idiomas |
| `slides`, `ordem.txt`, `textos` | O conteúdo |
| `funcoes.txt`, `versao.txt` | A contagem do último slide e a versão em que a amostra foi revista |
| `imagens`, `fotos.py` | As fotos, tiradas das telas de verdade. `fotos.py` as refaz com as capturas de `[novo:jogos,jogosnovos,caixa,telas4]` |
| `fontes`, `fonte.py` | A letra do launcher, só com os sinais usados |
| `conferir.mjs`, `folhas.py` | Abrem a página num Chrome, no GitHub: teclas, textos que não cabem nos 19 idiomas, seis fotos de cada slide e seis de cada passagem |

No aplicativo, `slides/Sample.kt` copia a página para a TV já no idioma da pessoa e, na TV fraca, no modo leve. A cópia é refeita quando a versão ou o idioma mudam. Ela não entra em "Abertas há pouco".

## Provas

- `[amostra]` na mensagem do envio: o Chrome do GitHub. `[amostra:capa,painel]` só alguns slides, `[linguas:ar,ja-JP]` com fotos nesses idiomas
- `[novo:amostra]`, `amostra14`, `amostra4k`, `amostrafraca`: a amostra aberta pelo controle na TV comum, no Android 14, na 4K e na fraca. O registro diz quantos quadros por segundo cada slide mostrou e qual é o teto daquela TV simulada, que desenha pelo processador: comparar com o teto, e não com 60
- `[novo:amostralinguas]`: em árabe, japonês e alemão
- `SampleTest`: a página está inteira, com todos os idiomas, sem nada de fora, e o leitor encontra os slides dela
