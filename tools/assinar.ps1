# Assina os tres APKs de uma versao do FG Launcher no computador de quem tem a chave. Nada sai daqui: a senha e digitada
# nesta janela, vale so enquanto ela esta aberta e nao fica gravada em lugar nenhum. (Sem acentos: o PowerShell antigo os estraga.)
param([string]$Pasta = (Get-Location).Path, [string]$Versao = '1.4', [string]$Chave = '', [securestring]$Senha,
      [string]$Digital = 'B7:75:52:6E:6B:3E:CA:C1:D2:B2:6E:35:88:11:D6:32:89:19:15:D9:4D:6F:FA:F2:3E:11:B4:7B:E7:D8:81:68')
$ErrorActionPreference = 'Stop'; [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
function Para($texto) { Write-Host "`n$texto" -ForegroundColor Yellow; exit 1 }
$apks = 'FG-Launcher.apk', 'FG-Launcher-Leve.apk', 'FG-Ponte.apk'
Set-Location $Pasta

# 1. O Java. So o Temurin, do site oficial.
$java = (Get-Command java -ErrorAction SilentlyContinue).Source
if (-not $java) { $java = Get-ChildItem "$env:ProgramFiles\Eclipse Adoptium\*\bin\java.exe" -ErrorAction SilentlyContinue | Select-Object -Last 1 -ExpandProperty FullName }
if (-not $java) { Para "Falta o Java. Instale o Temurin em https://adoptium.net, feche esta janela, abra outra e rode de novo." }

# 2. Os arquivos: os que ja estao nesta pasta ou, se faltarem, os do ramo assinar/$Versao.
foreach ($f in $apks + 'apksigner.jar' + 'SOMAS.txt') {
  if (-not (Test-Path $f)) {
    Write-Host "Baixando $f"
    try { Invoke-WebRequest "https://raw.githubusercontent.com/maisumfernando/fg-launcher/assinar/$Versao/$f" -OutFile $f -UseBasicParsing } catch { Remove-Item $f -ErrorAction SilentlyContinue; Para "Nao deu para baixar $f. Ponha nesta pasta os arquivos que o Claude enviou e rode de novo." }
  }
}
$somas = @{}; Get-Content SOMAS.txt | ForEach-Object { $p = $_ -split '\s+\*?', 2; if ($p.Count -eq 2) { $somas[$p[1].Trim()] = $p[0].ToLower() } }
foreach ($f in $apks) { if ((Get-FileHash $f -Algorithm SHA256).Hash.ToLower() -ne $somas[$f]) { Para "$f nao e o arquivo que foi compilado. Apague-o e rode de novo." } }
Write-Host "Os tres arquivos conferem com o que foi compilado."

# 3. A chave e a senha.
if (-not $Chave) {
  Add-Type -AssemblyName System.Windows.Forms
  $d = New-Object System.Windows.Forms.OpenFileDialog; $d.Title = 'Escolha o arquivo da chave do FG Launcher'; $d.Filter = 'Chave (*.jks;*.keystore;*.p12;*.pfx)|*.jks;*.keystore;*.p12;*.pfx|Todos os arquivos|*.*'
  if ($d.ShowDialog() -ne 'OK') { Para 'Nenhuma chave escolhida.' }; $Chave = $d.FileName
}
if (-not $Senha) { $Senha = Read-Host 'Senha da chave (ela nao aparece enquanto voce digita)' -AsSecureString }
$b = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($Senha)
New-Item -ItemType Directory -Force assinados | Out-Null
$certa = ($Digital -replace '[:\s]', '').ToLower()
$ErrorActionPreference = 'Continue'
try {
  $env:FG_SENHA = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($b)
  foreach ($f in $apks) {
    $saida = @(& $java -jar apksigner.jar sign --ks $Chave --ks-pass env:FG_SENHA --out "assinados\$f" $f 2>&1 | ForEach-Object { "$_" } | Where-Object { $_ -notmatch '^WARNING|^\s+at ' })
    if ($LASTEXITCODE -ne 0) { $saida | Select-Object -First 2 | Out-Host; Para "$f nao foi assinado. A senha ou a chave pode estar errada." }
  }
} finally { $env:FG_SENHA = $null; Remove-Item Env:\FG_SENHA -ErrorAction SilentlyContinue; [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($b) }

# 4. A impressao digital tem de ser a mesma da versao publicada, ou ninguem conseguiria atualizar.
foreach ($f in $apks) {
  $saida = (& $java -jar apksigner.jar verify --print-certs "assinados\$f" 2>&1 | ForEach-Object { "$_" }) -join "`n"
  if ($LASTEXITCODE -ne 0 -or $saida -notmatch "SHA-256 digest: $certa") { Remove-Item "assinados\$f"; Para "$f ficou assinado com outra chave, que nao e a da versao publicada. Escolha a chave certa e rode de novo." }
}
Remove-Item assinados\*.idsig -ErrorAction SilentlyContinue
Write-Host "`nPronto. Os tres arquivos assinados estao em $Pasta\assinados. Envie os tres ao Claude. A chave e a senha, nunca." -ForegroundColor Green
if (-not $env:CI) { Invoke-Item assinados }
