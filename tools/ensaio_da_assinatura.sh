#!/usr/bin/env bash
# O ensaio da assinatura: chaves inventadas, a certa e as erradas. Chamado por .github/workflows/assinatura.yml.
set -euo pipefail; export LC_ALL=C.UTF-8; t=$(mktemp -d); ficha=$("$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1)/aapt2" dump badging sem-assinatura/FG-Launcher.apk); V=$(sed -n "1s/.*versionName='\([^']*\)'.*/\1/p" <<< "$ficha"); echo "versão $V"
cria() { keytool -genkeypair -keystore "$t/$1" -storepass "$2" -keypass "$2" -alias "$3" -keyalg RSA -keysize 2048 -validity 30 -dname "CN=$1" "${@:4}" 2> /dev/null; }
digital() { keytool -list -rfc -alias "$3" -keystore "$t/$1" -storepass "$2" 2> /dev/null | openssl x509 -outform der | sha256sum | cut -d' ' -f1; }
roda() { rm -rf saida; FG_CHAVE=$1 FG_SENHA=$2 bash assinar.sh "${4:-sem-assinatura}" saida "$3" > "$t/registro.txt" 2>&1 && r=0 || r=$?; cat "$t/registro.txt"
  [ -z "$(ls -d /dev/shm/tmp.* 2> /dev/null)" ] || { echo "A CHAVE FICOU NA MEMÓRIA"; exit 1; }
  ! { [ -n "$1" ] && grep -qF "${1:0:60}" "$t/registro.txt"; } && ! { [ -n "$2" ] && grep -qF "${2%$'\n'}" "$t/registro.txt"; } || { echo "O REGISTRO MOSTRA A CHAVE OU A SENHA"; exit 1; }; return $r; }
aceita() { echo "== $1"; roda "${@:2}" || { echo "DEVIA TER ASSINADO"; exit 1; }; bash conferir_assinados.sh saida "$V" "$4"; }
recusa() { echo "== $1"; ! roda "${@:3}" || { echo "DEVIA TER RECUSADO"; exit 1; }; grep -q "$2" "$t/registro.txt" || { echo "RECUSOU POR OUTRO MOTIVO"; exit 1; }; [ -z "$(ls saida/*.apk 2> /dev/null)" ] || { echo "SOBROU UM ASSINADO"; exit 1; }; }

senha='senha de téste $1 "x"'; cria certa.jks "$senha" fglauncher -storetype JKS; digital certa.jks "$senha" fglauncher > "$t/certa.txt"; certa=$(base64 -w0 "$t/certa.jks")
aceita "chave antiga (JKS)" "$certa" "$senha" "$t/certa.txt"
aceita "texto com quebras de linha e senha com uma no fim" "$(base64 -w76 "$t/certa.jks")" "$senha"$'\n' "$t/certa.txt"
cria duas.p12 "$senha" outra -storetype PKCS12; cria duas.p12 "$senha" fglauncher; digital duas.p12 "$senha" fglauncher > "$t/duas.txt"
aceita "arquivo com duas chaves" "$(base64 -w0 "$t/duas.p12")" "$senha" "$t/duas.txt"
base64 -d teste/chave.txt > "$t/windows.pfx"; keytool -list -rfc -keystore "$t/windows.pfx" -storepass 'senha de teste ção' 2> /dev/null | openssl x509 -outform der | sha256sum | cut -d' ' -f1 > "$t/windows.txt"
aceita "chave criada no Windows (PFX)" "$(cat teste/chave.txt)" 'senha de teste ção' "$t/windows.txt"

recusa "senha errada" "não abriu" "$certa" "outra senha" "$t/certa.txt"
recusa "chave de outra pessoa" "não é a da versão publicada" "$certa" "$senha" impressao.txt
recusa "chave cortada" "não abriu\|incompleto" "${certa:0:900}" "$senha" "$t/certa.txt"
recusa "sem a chave" "FG_CHAVE" "" "$senha" "$t/certa.txt"
recusa "sem a senha" "FG_SENHA" "$certa" "" "$t/certa.txt"
cp -r sem-assinatura trocada; echo x >> trocada/FG-Ponte.apk; recusa "arquivo trocado" "não são os que foram compilados" "$certa" "$senha" "$t/certa.txt" trocada

echo "== ambiente sem proteção"; ! bash ambiente_protegido.sh "$GITHUB_REPOSITORY" ambiente-que-nao-existe || { echo "ACEITOU UM AMBIENTE QUE NÃO EXISTE"; exit 1; }
# A ficha de um ambiente protegido de verdade, de qualquer projeto público, mostra se a pergunta está bem feita.
achou=; for r in pypa/pip:release psf/requests:publish pallets/flask:publish pypa/build:pypi pypa/twine:release encode/httpx:deploy python-pillow/Pillow:release-pypi pytest-dev/pytest:deploy; do
  j=$(curl -fsS -H "Authorization: Bearer $GH_TOKEN" "https://api.github.com/repos/${r%:*}/environments/${r#*:}" 2> /dev/null) || continue
  echo "$r: $(jq -c '[[.protection_rules[]?.type], .deployment_branch_policy]' <<< "$j")"; bash ambiente_protegido.sh "${r%:*}" "${r#*:}" && achou=1 || true
done; echo "ambiente protegido reconhecido: ${achou:-não encontrei um para comparar}"
echo "TUDO CERTO"
