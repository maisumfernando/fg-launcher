# Licenças de terceiros

O FG Launcher é distribuído sob a [Licença Apache 2.0](LICENSE). Ele usa os trabalhos abaixo, cada um com a sua própria licença.

| Trabalho | Uso no projeto | Licença |
| --- | --- | --- |
| Jetpack Compose, AndroidX, Media3 (Google) | Interface, reprodução de vídeo, música e câmeras | Apache 2.0 |
| Kotlin, kotlinx.coroutines, kotlinx.serialization (JetBrains) | Linguagem e bibliotecas | Apache 2.0 |
| Coil | Carregamento de imagens | Apache 2.0 |
| OkHttp e Okio (Square) | Rede | Apache 2.0 |
| ZXing | Geração dos códigos QR | Apache 2.0 |
| Phosphor Icons | Ícones, convertidos para Compose por `tools/gerar_icones.py` | MIT |
| [Wikipédia](https://pt.wikipedia.org), escrita por voluntários | Tabelas, jogos e resultados do futebol, lidos na hora pela TV e reorganizados pelo launcher; cada campeonato mostra o código da página de origem em "Sobre os dados" | [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/deed.pt-br) |
| [CoinLore](https://www.coinlore.com) | Preços e gráficos das criptomoedas, lidos na hora pela TV | Uso livre, também em aplicativos, com o crédito "Data provided by CoinLore" na tela |
| [Frankfurter](https://frankfurter.dev), com as taxas dos bancos centrais | Câmbio, ouro e metais, uma vez por dia | MIT; taxas públicas dos bancos centrais |
| [Banco Central do Brasil](https://dadosabertos.bcb.gov.br), [Tesouro Transparente](https://www.tesourotransparente.gov.br) e [CVM](https://dados.cvm.gov.br) | Dólar, juros, inflação, Boletim Focus, Tesouro Direto e cotas de fundos; a lista de fundos da busca vem no aplicativo | Dados abertos, [ODbL](https://opendatacommons.org/licenses/odbl/) |
| [U.S. Department of the Treasury](https://home.treasury.gov) | Juros dos Estados Unidos | Domínio público |
| [Alternative.me](https://alternative.me/crypto/fear-and-greed-index/) | Índice de medo e ganância | Uso livre com o crédito ao lado do número |
| GlobalSign Root R46, da GlobalSign | Certificado público, para as TVs com Android 13 ou anterior reconhecerem o Tesouro Transparente. Vale só para esse endereço | Distribuído pela Mozilla, MPL 2.0 |
| Red Hat Display e Red Hat Text | Fontes do launcher e do site | SIL Open Font License 1.1 |
| Carlito e Tinos | Letras com a medida da Calibri e da Times New Roman, para as apresentações | SIL Open Font License 1.1 |
| Definições das formas do Office, por meio do Apache POI | Desenho das setas, balões e outras formas dos slides | Apache 2.0 |

## Phosphor Icons (MIT)

Copyright (c) 2023 Phosphor Icons

Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated documentation files (the "Software"), to deal in the Software without restriction, including without limitation the rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and to permit persons to whom the Software is furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.

## Red Hat Display e Red Hat Text (OFL 1.1)

Copyright 2021 The Red Hat Project Authors. As fontes podem ser usadas e redistribuídas nos termos da [SIL Open Font License 1.1](https://openfontlicense.org).

## Carlito e Tinos (OFL 1.1)

Copyright 2013 The Carlito Project Authors (https://github.com/googlefonts/carlito), with Reserved Font Name "Carlito".

Copyright 2026 The Tinos Project Authors (https://github.com/googlefonts/tinos).

O leitor de apresentações leva só as letras latinas dessas fontes, em `app/src/main/assets/slides`. A versão reduzida da Carlito se chama FG Slides Sans, porque o nome original é reservado aos autores dela. As fontes podem ser usadas e redistribuídas nos termos da [SIL Open Font License 1.1](https://openfontlicense.org).

## Formas dos slides (Apache 2.0)

As 187 formas prontas do PowerPoint, em `app/src/main/assets/slides/formas.txt`, foram resumidas por `tools/formas.py` do arquivo `presetShapeDefinitions.xml`, da norma ECMA-376, na cópia que acompanha o [Apache POI](https://poi.apache.org), Copyright 2001-2026 The Apache Software Foundation.

## Paisagens nórdicas do modo desktop

Estas fotos acompanham o aplicativo, em `app/src/main/assets/paisagens`. Vieram do Wikimedia Commons e foram recortadas para 16:9 e reduzidas para 3840 × 2160, sem outra mudança. Elas continuam com a licença de cada autor, e não com a do código: quem redistribuir uma foto com licença CC BY-SA, ou uma versão dela, precisa manter o nome do autor e a mesma licença. O launcher mostra o autor e a licença ao lado de cada uma.

| Foto | Autor | Licença | Original |
| --- | --- | --- | --- |
| [Espelho em Flakstad](https://commons.wikimedia.org/wiki/File:View_towards_Ryten_and_Middagstinden_over_K%C3%A5kersundet_in_Flakstad,_Nordland,_Norway,_2022_June.jpg), Noruega | Ximonic (Simo Räsänen) | [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0) | 5850 × 2669 |
| [Vila de Reine](https://commons.wikimedia.org/wiki/File:Houses_of_Reine_by_Gravdalsbukta,_Moskenes,_Nordland,_Norway,_2022_June.jpg), Noruega | Ximonic (Simo Räsänen) | [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0) | 5000 × 3334 |
| [Lago Hanhijärvi](https://commons.wikimedia.org/wiki/File:Pallastunturi_and_Hanhij%C3%A4rvi_in_Muonio,_Lapland,_Finland,_2023_September.jpg), Finlândia | Ximonic (Simo Räsänen) | [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0) | 4120 × 2435 |
| [Fiorde de Geiranger](https://commons.wikimedia.org/wiki/File:Geirangerfjord_from_%C3%98rnesvingen,_2013_June.jpg), Noruega | Ximonic (Simo Räsänen) | [CC BY-SA 3.0](https://creativecommons.org/licenses/by-sa/3.0) | 6520 × 3660 |
| [Lago na trilha Kungsleden](https://commons.wikimedia.org/wiki/File:Stuor_D%C3%A1ht%C3%A1_lake_along_the_Kungsleden_trail_during_golden_hour_in_Kvikkjokk-Kabla_fj%C3%A4llurskog_%28DSCF2557%29.jpg), Suécia | Trougnouf (Benoit Brummer) | [CC BY 4.0](https://creativecommons.org/licenses/by/4.0) | 4364 × 2558 |
| [Ilha no lago Isojärvi](https://commons.wikimedia.org/wiki/File:Isoj%C3%A4rvi_panorama_3.jpg), Finlândia | kallerna | [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0) | 8400 × 4000 |
| [Aurora em Lofoten](https://commons.wikimedia.org/wiki/File:Lofoten,_Norway_%28Unsplash%29.jpg), Noruega | Johannes Groll | [CC0](https://creativecommons.org/publicdomain/zero/1.0/) | 5059 × 3373 |
| [Outono em Pallastunturi](https://commons.wikimedia.org/wiki/File:Vatikuru_of_Pallastunturi_in_autumn_colors,_Muonio,_Lapland,_Finland,_2021_September.jpg), Finlândia | Ximonic (Simo Räsänen) | [CC BY-SA 3.0](https://creativecommons.org/licenses/by-sa/3.0) | 5000 × 3333 |
| [Geleira em Svalbard](https://commons.wikimedia.org/wiki/File:Evening_sun_in_Fair_Haven,_Svalbard.jpg), Noruega | AWeith | [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0) | 5716 × 3215 |
| [Entardecer em Bisajärvi](https://commons.wikimedia.org/wiki/File:Spring_evening_at_Bisaj%C3%A4rvi_in_Sotunki,_Vantaa,_Finland,_2021_May_-_2.jpg), Finlândia | Ximonic (Simo Räsänen) | [CC BY 3.0](https://creativecommons.org/licenses/by/3.0) | 5000 × 3341 |
| [Cachoeira Múlafossur](https://commons.wikimedia.org/wiki/File:M%C3%BAlafossur2.jpg), Ilhas Faroé | Ekrem Canli | [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0) | 5663 × 3775 |
| [Outono em Skäralid](https://commons.wikimedia.org/wiki/File:Sk%C3%A4ralid_in_S%C3%B6der%C3%A5sen_National_Park_121020_01.jpg), Suécia | Auquamitzi | [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0) | 4848 × 3227 |

## Imagens e vídeos que o launcher mostra

Fora as paisagens acima, papéis de parede e vídeos aéreos não fazem parte do aplicativo: vêm, na hora, dos acervos abaixo, e o launcher mostra o autor e a licença de cada um.

- Wikimedia Commons, em "Paisagens" e no acervo de mesmo nome: só fotos em destaque; a licença está em cada arquivo, e o launcher mostra o autor e a licença
- Wallhaven, em "Mais votados": imagens publicadas pelas pessoas, com o filtro de conteúdo adulto do site no nível mais seguro. Elas são dos autores e servem só como papel de parede
- Lemmy, em "Comunidades": fotos publicadas pelas pessoas, com o nome de quem publicou; as marcadas como adultas ficam de fora
- Bing, em "Foto do dia": a Microsoft permite usar a foto só como papel de parede; o crédito aparece com ela
- NASA Image and Video Library: em geral, sem direitos autorais; veja as [diretrizes da NASA](https://www.nasa.gov/nasa-brand-center/images-and-media/)
- The Metropolitan Museum of Art e Cleveland Museum of Art: obras em domínio público (CC0)
- Vídeos aéreos de Robin Fourcade: opcionais, desligados de fábrica

As cenas usadas nas capturas de tela (câmeras, capas de disco e aplicativos) foram desenhadas para este projeto e não representam marcas reais.
