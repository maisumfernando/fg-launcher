# A 1.2 foi terminada no Claude Duet

Aviso para qualquer sessão do Claude que abrir este repositório.

- **Situação: o trabalho no Claude Duet terminou em 22/12/2026.** O código da 1.2 está inteiro no ramo `ensaio/1.2`, e o Fernando recebeu um APK de teste. Falta só ele testar na TV e dizer se publica.
- Qualquer cópia local feita antes de 22/12/2026, 14h45 (horário de Brasília), está desatualizada. Antes de mudar qualquer coisa, traga o ramo de novo (`git fetch` e `git reset --hard origin/ensaio/1.2`, numa cópia sem trabalho pendente).
- Não refaça o que está abaixo. Se o Fernando pedir uma correção na 1.2, faça sobre este ramo, sem `--force`.
- A 1.3 (modo desktop e celular como trackpad) e a 1.4 (remapeamento completo e câmeras) são outras tarefas e vivem nos ramos `ensaio/1.3` e `ensaio/1.4`.

## O que foi feito

1. Os cinco ajustes do teste na TV: relógio com prévia e sem cortes; Início de volta ao começo de qualquer lugar; vidro com intensidade, desfoque e letra sempre legível; permissões iniciais refeitas; digitar, copiar e colar do celular em qualquer campo.
2. Ponteiro que clica de verdade em outros aplicativos, nos ajustes e na tela original da TV (`system/Clicker.kt`).
3. Página do celular em tela cheia, a um toque.
4. Jogos: 2048, Voo do tucano e Ladrilhos. No lugar do Tetris ficou um jogo próprio de encaixe, por causa da marca.
5. Janelas (`ModalFrame` e `Nest`): a seta desce da lista até os botões do pé, como "Novo botão"; a janela de cima assume o controle na hora; ao fechar, o foco volta ao item de antes. A regra que prendia o foco na janela valia também para cada lista dentro dela, desde a primeira versão.
6. Traduções completas, testes no emulador (`NovidadesTest`, `TelasTest`, `CelularTest`), novidades, leia-me e site. Todas as partes passaram, também numa tela de 4K e em 14 idiomas. O que depende do controle e do sistema passa no Android 12, o de fábrica da C6K, e no 14.

## O que falta

- O Fernando testar na TCL C6K.
- Publicar a 1.2 (ramos `lancar/` e `publicar/`, `main` e versão no GitHub), só com o sim dele e com a chave de assinatura que está com ele. Este arquivo sai do repositório antes disso.
