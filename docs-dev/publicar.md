# Publicar uma versão

Nada vai a público sem o comando do Fernando. A chave e a senha ficam com ele, no ambiente `assinatura` do GitHub: ele mesmo as pôs lá, e ninguém as pede nem as recebe.

A assinatura vem antes e a publicação depois, no dia que ele escolher. Desde a 1.7 são duas assinaturas: a de teste, que só ele instala, e a estável, que vai para todos.

**Antes do passo 1, em toda versão nova: atualizar a apresentação de amostra.** Ela é o primeiro item do leitor de apresentações, e o Fernando a usa nos vídeos. Pediu que cada versão a deixe com as novidades e os recursos novos. O roteiro está em `docs-dev/apresentacao-de-amostra.md`. O GitHub cobra: quando a versão muda, "Compilar e testar" para e avisa até alguém revisar a amostra.

1. **Compilar a de teste.** Enviar o código fechado a `lancar/1.7`. O GitHub compila os três APKs e para, à espera da aprovação, por até 30 dias. O número interno (`versionCode`) da de teste vai de 1701 a 1789, um a mais a cada nova: assim, cada uma entra por cima da anterior. Uma correção da versão publicada, como a 1.7.1, usa os que sobram depois da estável: 1791.
2. **Assinar.** O Fernando aprova. O trabalho `assinar` confere o ambiente, a chave e os arquivos, assina e guarda o resultado. Com a chave errada, a senha errada ou o ambiente sem revisor, ele para e diz por quê. O trabalho `entregar` confere tudo de novo e deixa o launcher no registro, de onde o Claude o tira para entregar a ele. Nada é publicado.
3. **Experimentar.** Ele instala por cima da versão que tem na TV. O que não estiver bom se corrige, e volta-se ao passo 1.
4. **Compilar e assinar a estável,** só depois de ele dizer que a de teste está boa. O número interno passa a 1790, em `app/build.gradle.kts`, e por isso ela entra por cima de qualquer uma das de teste. Depois, `lancar/1.7` e aprovação, como antes.
5. **Publicar, só com o comando dele.** Com o repositório público, enviar o código a `publicar/1.7`. O GitHub acha a assinatura aprovada, confere que o aplicativo é o mesmo, a impressão digital, a versão e a edição leve, cria a versão com `docs-dev/notas-1.7.md`, e confere a impressão digital do que ficou lá, sem baixar nada: cada download contaria no número da página. Depois, `main` recebe o código, o GitHub monta as páginas em cada idioma e o site vai ao ar.
6. **Avisar as TVs.** O launcher lê `versao.json`, na página, que o GitHub monta a partir de `docs/atualizacao.json` e dos arquivos publicados. Pôr ali a versão, o código 1790, as novidades e `parte`, a porcentagem de TVs que já a recebem. Começar com 10, olhar os relatos por um ou dois dias, e ir a 50 e a 100. Quem abre Ajustes, Atualizações, Verificar atualizações recebe na hora, em qualquer porcentagem. Com `parte` em 0, ninguém mais é avisado: é o freio de emergência.
7. **Olhar de fora.** Abrir a página em português, em árabe e em mais um idioma, baixar por ela e instalar por cima da 1.6.

Os assinados ficam 90 dias no GitHub, o máximo de um repositório público, e uma cópia fica com o Claude.

**As provas em grupos.** Tudo num envio só (`[telas]`) passa de uma hora só para compilar. É melhor dividir em envios com `[novo:...]`: as telas, a troca de versão e a edição leve.

**A lista do que se usa.** `app/src/main/baseline-prof.txt` diz ao Android que partes do launcher deixar compiladas. Ela é anotada por `tools/receita.py`, que anda pelas telas numa TV emulada: um envio com `[receita]` na mensagem a refaz e mede quanto cada jeito de compilar custa. Vale refazer quando as telas mudarem bastante. Cada APK leva essa lista também em `assets/receita`, e a atualização por dentro a entrega ao Android junto com a versão nova.

**Repositório privado na espera.** Pode ficar, depois de assinar. Enquanto estiver privado, o GitHub ignora o ambiente e os segredos, e tira o site do ar: as TVs não acham versão nova, e nada mais acontece com elas. De volta a público, os dois valem de novo, e o site precisa ser ligado outra vez em Settings, Pages. As estrelas do repositório se perdem na troca. Enquanto estiver público, quem tem conta no GitHub consegue achar os assinados na página da execução.

**Se um dia a chave mudar:** pôr a impressão digital da nova em `tools/impressao.txt` e no leia-me, e avisar na página e nas notas que a versão não instala por cima. Foi o que aconteceu entre a 1.1 e a 1.6.

## Os passos do Fernando

Não precisa instalar nada. Você vai precisar do arquivo da chave, da senha dela e do seu Windows.

### Guardar a chave no GitHub, uma vez só

1. No repositório `fg-launcher`, abra **Settings**, **Environments** e **New environment**. Dê o nome `assinatura` e clique em **Configure environment**.
2. Marque **Required reviewers**, escolha o seu usuário e clique em **Save protection rules**. Deixe **Prevent self-review** desmarcado, ou você não conseguiria aprovar.
3. Em **Deployment branches and tags**, escolha **Selected branches and tags** e **Add deployment branch or tag rule**. Escreva `lancar/*` e clique em **Add rule**.
4. No Windows, abra o PowerShell, cole estas linhas e aperte Enter. Na janela que abrir, escolha o arquivo da chave. O texto dela fica copiado, e nada é enviado.

   ```powershell
   & {
     Add-Type -AssemblyName System.Windows.Forms
     $j = New-Object System.Windows.Forms.OpenFileDialog
     if ($j.ShowDialog() -ne 'OK') { 'Nada foi copiado.'; return }
     $t = [Convert]::ToBase64String([IO.File]::ReadAllBytes($j.FileName))
     $d = New-Object System.Windows.Forms.DataObject
     $d.SetText($t)
     $nao = New-Object IO.MemoryStream(, [byte[]](0, 0, 0, 0))
     $d.SetData('ExcludeClipboardContentFromMonitorProcessing', $nao)
     [System.Windows.Forms.Clipboard]::SetDataObject($d, $true)
     'Copiado. Cole em FG_CHAVE, no GitHub.'
   }
   ```

5. De volta ao ambiente `assinatura`, clique em **Add environment secret**. Dê o nome `FG_CHAVE`, cole o texto e clique em **Add secret**.
6. Clique de novo em **Add environment secret**. Dê o nome `FG_SENHA`, digite a senha da chave e clique em **Add secret**.

### Aprovar a assinatura

1. Quando o Claude avisar, abra **Actions** no repositório e entre em **Lançar versão**.
2. Clique em **Review deployments**, marque `assinatura` e clique em **Approve and deploy**.

A assinatura sai em poucos minutos, e você recebe o aplicativo oficial para instalar na TV. Nada é publicado: a versão só vai a público com o seu comando, no dia que você escolher. Se algo estiver errado, a página diz o motivo em vermelho. Corrija o segredo, e o Claude pede a assinatura de novo.

### Tirar a chave do GitHub depois, se quiser

Em **Settings**, **Environments**, clique na lixeira ao lado de `assinatura` e confirme. Os dois segredos somem junto. Na versão seguinte, é só guardar a chave de novo.

### Se você não encontrar a chave

Ela não está no repositório nem no histórico dele. Procure um arquivo que termine em `.jks`, `.keystore`, `.p12` ou `.pfx`. O projeto foi preparado para guardar a chave numa pasta chamada `keystore`, e a senha num arquivo chamado `keystore.properties`.

Se ela se perdeu, dá para criar outra. O preço é alto: a versão nova não instala por cima da anterior, e quem já tem o launcher precisa desinstalar antes. No PowerShell, cole estas linhas, aperte Enter e crie uma senha de 8 ou mais caracteres, sem acento nem espaço:

```powershell
& {
  $a = Read-Host 'Crie uma senha' -AsSecureString
  $b = Read-Host 'Repita a senha' -AsSecureString
  $ler = { param($s) (New-Object Net.NetworkCredential('', $s)).Password }
  $pasta = [Environment]::GetFolderPath('MyDocuments')
  $f = Join-Path $pasta 'chave-fg.pfx'
  if (Test-Path $f) { "Ja existe uma chave em $f"; return }
  if ((& $ler $a) -cne (& $ler $b)) { 'As senhas nao batem. Cole de novo.'; return }
  if ((& $ler $a) -cnotmatch '^[!-~]{8,}$') { 'Use 8 ou mais, sem acento nem espaco.'; return }
  $p = @{ Subject = 'CN=FG Launcher'; KeyAlgorithm = 'RSA'; KeyLength = 4096 }
  $p += @{ HashAlgorithm = 'SHA256'; KeyExportPolicy = 'Exportable' }
  $p += @{ NotAfter = (Get-Date).AddYears(40) }
  $p += @{ CertStoreLocation = 'Cert:\CurrentUser\My' }
  $c = New-SelfSignedCertificate @p
  Export-PfxCertificate -Cert $c -FilePath $f -Password $a | Out-Null
  Remove-Item "Cert:\CurrentUser\My\$($c.Thumbprint)" -DeleteKey
  "Chave criada em $f"
  'Impressao digital: ' + $c.GetCertHashString('SHA256')
}
```

O arquivo `chave-fg.pfx` fica em Documentos. Guarde uma cópia dele e a senha em outro lugar seguro: sem os dois, nenhuma versão futura atualiza a anterior. A impressão digital não é segredo, e o Claude precisa dela para o leia-me.
