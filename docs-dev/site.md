# O site

As páginas são escritas uma vez, em português, em `docs/`. `python3 tools/site/gerar.py saida` monta as três em cada idioma do launcher, dentro de `saida/`, e é isso que o GitHub publica. Abrir `docs/index.html` direto mostra só o molde.

- **Textos:** `tools/site/textos/<idioma>.json`, com a frase em português de um lado e a tradução do outro. Se uma frase mudar na página, o gerador para e diz qual falta em cada idioma. `--frases` lista todas.
- **Idioma novo no launcher:** o gerador para até haver o arquivo de textos dele.
- **Qual idioma aparece:** o do endereço, depois o que a pessoa escolheu no botão do globo, depois o do navegador. Quem não tem o seu na lista vê em inglês. Os buscadores leem a página em português e acham as outras pelo cabeçalho.
- **Imagens:** `docs/assets/telas/` em português e `docs/assets/telas/<idioma>/` nos outros, tiradas do launcher pelas partes `site1` a `site4` do teste no emulador. `node tools/site/fotos.mjs` refaz a do celular e a prévia de quando alguém manda o endereço.
- **Conferir:** `[site]` na mensagem do commit, num ramo `ensaio/`, abre tudo na TV, no computador e no celular, em cada idioma, e reprova letra cortada, coisa para fora da tela, frase que ficou em português e caminho que as setas não alcançam.

## Os números da página

- **Contador de downloads:** `tools/site/numeros.py` lê do GitHub quantas vezes cada APK do FG Launcher foi baixado, soma todas as versões e grava `downloads.json` ao lado da página. O GitHub refaz a conta duas vezes por hora e só publica quando algo mudou. O FG Ponte e os arquivos que as TVs baixam sozinhas (`-atualizacao.apk`) ficam fora da soma.
- **Aviso às TVs:** o mesmo programa junta `docs/atualizacao.json`, escrito à mão, com o tamanho e a impressão digital do que está publicado, e grava `versao.json`. É o único arquivo que o launcher lê para saber se há versão nova.
- **Se o contador parar:** o GitHub desliga as tarefas de horário de um repositório parado há 60 dias. Basta abrir Actions, Site, e clicar em Enable workflow. Qualquer envio novo de código também conta como atividade.
