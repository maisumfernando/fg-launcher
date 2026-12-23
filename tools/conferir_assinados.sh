#!/usr/bin/env bash
# Confere os APKs assinados antes de publicar: conferir_assinados.sh PASTA VERSÃO IMPRESSÃO_DIGITAL.txt
set -euo pipefail; p=$1; v=$2; digital=$(tr -d ': \r\n' < "$3" | tr A-F a-f); S=$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1)
para() { echo "::error::$1"; exit 1; }
(cd "$p" && sha256sum --strict -c SOMAS.txt)
for a in FG-Launcher FG-Launcher-Leve FG-Ponte; do
  certos=$("$S/apksigner" verify --print-certs "$p/$a.apk" 2> /dev/null) || para "$a não está assinado."
  grep -q "certificate SHA-256 digest: $digital" <<< "$certos" || para "$a foi assinado com outra chave."
  "$S/zipalign" -c 4 "$p/$a.apk" || para "$a está desalinhado."
  ficha=$("$S/aapt2" dump badging "$p/$a.apk"); echo "${ficha%%$'\n'*}"
  ! grep -q "^package: .*teste\|^application-debuggable" <<< "$ficha" || para "$a é uma versão de teste."
done
grep -q "^package: name='com.fglauncher.app' .*versionName='$v'" <<< "$("$S/aapt2" dump badging "$p/FG-Launcher.apk")" || para "A versão não é a $v."
leve=$("$S/aapt2" dump xmltree --file AndroidManifest.xml "$p/FG-Launcher-Leve.apk"); ! grep -E "BIND_ACCESSIBILITY|BIND_NOTIFICATION_LISTENER" <<< "$leve" || para "A edição leve tem uma licença que não devia."
echo "tudo certo com os três"
