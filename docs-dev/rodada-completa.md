# A rodada completa, antes de toda versão

Os testes de tela costumam rodar só nas partes que mudaram. Antes de `lancar/*`, todas passam de novo no código final.

1. **Telas, primeira parte:** um envio com `[telas]` na mensagem.
2. **Telas, o resto:** outro envio com `[telas] [resto]`. O GitHub não aceita mais de 256 aparelhos por vez, e a 1.8 tem 324 provas (`tools/partes.py`). Com a 1.7.1 no meio, a troca se prova a partir das duas: as partes com "171" no nome partem dela.
3. **O que fica fora das telas:** `[amostra]`, `[site]`, `[futebol]` (as tabelas de verdade) e `[medir]` (a fluidez, contra a versão anterior).
4. **A TV ainda liga?** `[partida]` (`tools/liga.py`) mexe nos ajustes do HDMI, desfaz tudo e religa TVs simuladas do Android 11, do 12 e do 14, e prova o socorro a quem vem da 1.7 com o defeito.

O GitHub empresta vinte máquinas ao repositório inteiro. Com `[folga]`, a rodada usa dez, e outro ramo não fica esperando atrás dela.

Vale o que passou com o mesmo `app/src/main` do código final. Se um conserto mexer ali depois, a rodada recomeça. Uma prova que falha só pelo jeito de conferir se acerta e se repete sozinha, com `[novo:nome]`.

## O que derruba a prova sem ser defeito

- **A TV simulada do Android 14 se fecha** com o vidro sobre uma foto, na música e no descanso. Essas partes usam a outra placa de vídeo (a lista `OUTRO`, em `tools/partes.py`).
- **Uma máquina lenta** passa do tempo de espera. A mesma prova, repetida sozinha, passa; se falhar três vezes no mesmo ponto, é para olhar.
- **O aviso do próprio Android** sobre notificações tapa um pedaço da tela, e o texto dali não se lê. `tools/emulador.sh` desliga esse aviso.
- **A Wikipédia recusa por pressa** as máquinas do GitHub quando muitas provas pedem páginas juntas. O launcher descansa um minuto e tenta de novo, e as provas do futebol e dos papéis de parede esperam por isso.
- **A leitura da tela** (`uiautomator`) desliga o assistente por um instante: uma tecla dada logo depois dela se perde.
- **A rodada parou antes de começar:** o trabalho "montar" falhou, quase sempre por um erro de escrita numa prova. "Compilar e testar" acusa o mesmo erro em poucos minutos: ele tem de passar antes de contar com a rodada.
