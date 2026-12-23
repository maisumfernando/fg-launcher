# Publicar a 1.4

Só começa quando o Fernando assinar e der o comando. A chave e a senha ficam só com ele.

1. **Compilar.** Enviar o código fechado a `lancar/1.4`. O GitHub deixa em `assinar/1.4` os três APKs sem assinatura, `SOMAS.txt`, `apksigner.jar` e `assinar.ps1`.
2. **Assinar, no Windows do Fernando.** Passos abaixo. Ele devolve os três APKs assinados.
3. **Conferir.** A impressão digital do leia-me, a versão 1.4, sem "teste" no nome, e o conteúdo igual ao compilado (as mesmas entradas do zip, fora a assinatura).
4. **Publicar.** Enviar a `publicar/1.4` os APKs assinados, `SOMAS.txt` novo, `origem.txt`, `impressao.txt` com a impressão digital e `notas.md`, a partir de `docs-dev/notas-1.4.md`. Depois, `main` recebe o código e o site vai ao ar.
5. **Olhar de fora.** Baixar pelos endereços da página, abrir a página e instalar por cima da 1.1.

## Os passos do Fernando

1. Instale o Java Temurin, do site oficial: https://adoptium.net. É só avançar até o fim.
2. Crie uma pasta, como `Documentos\FG-1.4`, e ponha nela os arquivos que o Claude enviou.
3. Abra essa pasta, clique na barra de endereço, escreva `powershell` e aperte Enter.
4. Cole esta linha e aperte Enter:

   ```powershell
   powershell -ExecutionPolicy Bypass -File .\assinar.ps1
   ```

5. Escolha o arquivo da chave na janela que abrir e digite a senha. Ela não aparece enquanto é digitada e não fica guardada.
6. No fim, abre a pasta `assinados`. Envie os três arquivos dela ao Claude, e nunca a chave nem a senha.

Se aparecer uma frase em amarelo, ela diz o que faltou. Nada é enviado por este script.
