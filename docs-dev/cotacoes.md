# Cotações

A ferramenta de mercado financeiro, da 1.9. Fica em Ferramentas e nos atalhos da segunda fileira, e cada ativo pode virar um cartão com o preço na tela inicial. O Fernando escolheu em 29/12/2026: "Só dados abertos". Por isso não há ações, fundos imobiliários nem índices de bolsa, e nenhuma tela promete que virão.

## As regras

- Informação, e não recomendação. O aviso está no rodapé de todas as abas, e nenhuma frase diz compre ou venda.
- Todo preço diz de quando é e de quanto em quanto tempo a fonte muda. Um preço que passou do prazo da fonte (dez minutos, nas criptomoedas) aparece como "Parado", em cinza e sem a variação, também com a tela aberta e assim que a TV acende (`MarketRepo.mature` e `look`). Nunca "tempo real".
- A lista, a carteira e os avisos ficam só na TV. Ela fala direto com as fontes, que recebem no máximo o nome do ativo. O arquivo dos fundos é o do Brasil inteiro: a CVM não sabe quais a pessoa segue.
- Com outro aplicativo na frente, nenhuma pergunta sai, a não ser a dos avisos de preço que a pessoa ligou.

## As fontes

| Fonte | O que traz | Atraso | Condição |
| --- | --- | --- | --- |
| CoinLore | Criptomoedas | Preço novo a cada 2 minutos | Uso livre em aplicativos, com "Data provided by CoinLore" à vista |
| Frankfurter | Câmbio, ouro, prata, platina, paládio | Um valor por dia | MIT |
| Banco Central | Dólar (PTAX), Selic, CDI, inflação, Focus | Até 5 vezes por dia útil no dólar; o resto por dia ou por mês | ODbL |
| Tesouro Transparente | Tesouro Direto | Preço da manhã do último dia útil | ODbL |
| CVM | Cotas de fundos | Uns 2 dias úteis; o arquivo do mês tem uns 10 MB e só é baixado por quem segue um fundo | ODbL |
| Tesouro dos Estados Unidos | Juros americanos | Um valor por dia | Domínio público |
| Alternative.me | Medo e ganância | Um valor por dia | Crédito ao lado do número |

O ritmo da CoinLore, medido em 29/12/2026 com `[cotacoes:ritmo]`: carimbo novo a cada minuto, preço novo minuto sim, minuto não, e uma cópia de cada resposta guardada na internet por dois minutos. Por isso `MarketRepo.pace` pergunta logo depois da virada do minuto e só volta quando a cópia vence, e as abas com a lista grande a alternam com a pequena. Onde só a pequena pergunta (minha lista, a página de um ativo, a tela inicial), uma pergunta de duas moedas, de meia em meia hora, diz em qual dos dois minutos o preço nasce. Assim, o preço novo aparece uns 6 a 20 segundos depois de existir; antes, levava de meio minuto a dois.

Não servem, lidos os termos em 29/12/2026: OKX, Coinbase, Kraken, Gemini, CoinDesk e Binance proíbem ou exigem contrato; Bitfinex, Bitstamp, Bybit e Mercado Bitcoin não dão permissão clara por escrito; a CoinMarketCap permite, mas pede conta e uma chave secreta que não pode ir dentro do aplicativo.

`[cotacoes]` na mensagem do commit pergunta a cada fonte o que ela responde hoje. `[cotacoes:certificados]` confere se cada Android, do 8 ao 14, reconhece os certificados delas: foi assim que se viu que o do Tesouro só é reconhecido do 14 em diante, e por isso a autoridade dele vai no aplicativo, válida só para aquele endereço.

## O código

| Arquivo | O que faz |
| --- | --- |
| `market/Model.kt` | Os ativos, os preços, os períodos |
| `market/Reads.kt` | As fontes e a leitura de cada resposta. Uma fonte nova entra em `Source` e ganha o leitor dela aqui |
| `market/MarketRepo.kt` | Quando perguntar a cada uma, o que guardar, e `history`, que escolhe a fonte de cada gráfico. Trocar a fonte das criptomoedas é trocar `coins`, `lines` e a parte delas em `history` |
| `market/Funds.kt` | O arquivo da CVM, lido enquanto chega, só com as linhas dos fundos seguidos |
| `market/MarketWatch.kt` | Os avisos de preço: cada um toca uma vez |
| `market/Sums.kt`, `market/Show.kt` | As contas e como os números aparecem |
| `ui/tools/Market*.kt` | As telas |
| `assets/fundos.txt` | Os fundos com mais gente, para a busca. `tools/cotacoes_fundos.py` refaz a lista |

## As provas

`CotacoesTest` (unidade) e `CotacoesTelasTest` (TV simulada) usam respostas verdadeiras de 29/12/2026, guardadas em `cotacoes.zip`, por meio de `MercadoFalso`. As partes são `cotacoes`, `cotacoesmais`, `cotacoescasa`, `cotacoes14`, `cotacoesfraca`, `cotacoesidiomas`, `cotacoestemas`, `cotacoesleve` e `cotacoes4k`. `cotacoesfontes` e `cotacoesfontes8` falam com as fontes de verdade: uma falha ali pode ser só a fonte fora do ar. `cotacoesvivo` e `cotacoesvivo14` ficam oito minutos com a tela aberta e preços ao vivo, conferem se a hora avança sozinha, cortam a internet e esperam o "Parado". Depois fazem o mesmo com o cartão da tela inicial. `[cotacoes:ritmo]` mede quando cada lista da CoinLore troca de preço. Em 29/12/2026, no pior momento, o preço na tela tinha 152 segundos. As fotos das outras partes usam respostas guardadas: nelas, o relógio do canto é o da TV simulada, e a hora do preço, a do dia em que a resposta foi guardada.

O Android 12 simulado às vezes derruba o launcher quando se fecha uma lista que rolava depressa ("Impossible totalDuration 0", dentro do próprio Android, sem nada do launcher na pilha). Não é das Cotações: em 29/12/2026 a mesma prova derrubou o Futebol na oitava volta e deixou as Cotações passarem as 24. Por isso a medida de leveza roda no Android 14 e no 8.

## O que falta para sair na 1.9

O Fernando aprovou as telas em 29/12/2026 ("Colocar na 1.9"), e a ferramenta está em `ensaio/1.9`. Já escritos: o `CHANGELOG.md`, a página de privacidade em todos os idiomas, o README, a frase da página inicial do site, a parte dela em `docs-dev/notas-1.9.md` e o slide na apresentação de amostra (`tools/amostra/slides/cotacoes.html`), com as funções novas em `funcoes.txt`.

- Rodada completa das telas no código final da 1.9, com o que mais entrar nela.
- Se couber, um bloco das Cotações na página inicial do site, com foto em cada idioma (`site1` a `site4`).
