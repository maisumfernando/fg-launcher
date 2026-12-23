# Publicar a 1.5.1

Nada vai a público sem o comando do Fernando. A chave e a senha ficam com ele: ele mesmo as põe no GitHub, e ninguém as pede nem as recebe.

A assinatura vem antes e a publicação depois, no dia que ele escolher. Assinada, a 1.5.1 já é a oficial: ele instala na TV e experimenta, e ninguém mais a recebe pelo site nem pela página de versões.

1. **Preparar, uma vez só.** O Fernando cria o ambiente e guarda a chave. Passos abaixo. O repositório tem de estar público: no plano gratuito, o revisor e os segredos de ambiente não existem num repositório privado.
2. **Compilar.** Enviar o código fechado a `lancar/1.5.1`, só depois do passo 1: um ambiente que não existe seria criado sem proteção. O GitHub compila os três APKs e para, à espera da aprovação, por até 30 dias.
3. **Assinar.** O Fernando aprova. O trabalho `assinar` confere o ambiente, a chave e os arquivos, assina e guarda o resultado. Com a chave errada, a senha errada ou o ambiente sem revisor, ele para e diz por quê. O trabalho `entregar` confere tudo de novo e deixa o launcher no registro, de onde o Claude o tira para entregar a ele.
4. **Esperar o dia.** Os assinados ficam 90 dias no GitHub, o máximo de um repositório público, e uma cópia fica com o Claude. O texto da versão e o site podem mudar nesse tempo. Se o aplicativo mudar, assina-se de novo, e a nova 1.5.1 entra por cima da que ele experimentou.
5. **Publicar, só com o comando dele.** Com o repositório público, enviar o código a `publicar/1.5.1`. O GitHub acha a assinatura aprovada, confere que o aplicativo é o mesmo, a impressão digital, a versão e a edição leve, cria a versão com `docs-dev/notas-1.5.1.md` e baixa tudo de volta. Depois, `main` recebe o código, o GitHub monta as páginas em cada idioma e o site vai ao ar.
6. **Olhar de fora.** Abrir a página em português, em árabe e em mais um idioma, baixar por ela e instalar por cima da 1.1.

**Repositório privado na espera.** Pode ficar, depois do passo 3. Enquanto estiver privado, o GitHub ignora o ambiente e os segredos, e tira o site do ar. De volta a público, os dois valem de novo, e o site precisa ser ligado outra vez em Settings, Pages. As estrelas do repositório se perdem na troca. Enquanto estiver público, quem tem conta no GitHub consegue achar os assinados na página da execução.

Se a chave for nova, antes do passo 2: pôr a impressão digital dela em `tools/impressao.txt` e no leia-me, e trocar no leia-me, na página e nas notas tudo o que diz que a 1.5.1 instala por cima da 1.1.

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

A assinatura sai em poucos minutos, e você recebe a 1.5.1 oficial para instalar na TV. Nada é publicado: a versão só vai a público com o seu comando, no dia que você escolher. Se algo estiver errado, a página diz o motivo em vermelho. Corrija o segredo, e o Claude pede a assinatura de novo.

### Tirar a chave do GitHub depois, se quiser

Em **Settings**, **Environments**, clique na lixeira ao lado de `assinatura` e confirme. Os dois segredos somem junto. Na versão seguinte, é só guardar a chave de novo.

### Se você não encontrar a chave

Ela não está no repositório nem no histórico dele. Procure um arquivo que termine em `.jks`, `.keystore`, `.p12` ou `.pfx`. O projeto foi preparado para guardar a chave numa pasta chamada `keystore`, e a senha num arquivo chamado `keystore.properties`.

Se ela se perdeu, dá para criar outra. O preço é um só: a 1.5.1 não instala por cima da 1.1, e quem já tem o launcher precisa desinstalar antes. Até 23/12, a 1.1 tinha 15 downloads, contando os dos testes. No PowerShell, cole estas linhas, aperte Enter e crie uma senha de 8 ou mais caracteres, sem acento nem espaço:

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
