# A rodada completa, antes de toda versão

Os testes de tela costumam rodar só nas partes que mudaram. Antes de `lancar/*`, todas passam de novo no código final.

1. **Telas, primeira parte:** um envio com `[telas]` na mensagem.
2. **Telas, o resto:** outro envio com `[telas] [resto]`. O GitHub não aceita mais de 256 aparelhos por vez, e a 1.8 tem 295 provas (`tools/partes.py`).
3. **O que fica fora das telas:** `[amostra]`, `[site]`, `[futebol]` (as tabelas de verdade) e `[medir]` (a fluidez, contra a versão anterior).

Vale o que passou com o mesmo `app/src/main` do código final. Se um conserto mexer ali depois, a rodada recomeça. Uma prova que falha só pelo jeito de conferir se acerta e se repete sozinha, com `[novo:nome]`.
