#!/usr/bin/env bash
# Assina os APKs de uma versão dentro do GitHub: assinar.sh PASTA_SEM_ASSINATURA PASTA_DE_SAÍDA IMPRESSÃO_DIGITAL.txt
# FG_CHAVE é o arquivo da chave em base64 e FG_SENHA é a senha dela. As duas vêm dos segredos do ambiente "assinatura", que só chegam aqui
# depois da aprovação do dono. A chave nunca toca o disco: fica na memória da máquina e some no fim, dê certo ou não. Nada dela vai para o registro.
set +x; set -euo pipefail; umask 077; export LC_ALL=C.UTF-8
para() { echo "::error::$1"; exit 1; }
de=$1; saida=$2; digital=$(tr -d ': \r\n' < "$3" | tr A-F a-f); [ ${#digital} = 64 ] || para "A impressão digital em $3 está incompleta."
[ -n "${FG_CHAVE:-}" ] || para "Falta o segredo FG_CHAVE no ambiente assinatura."
[ -n "${FG_SENHA:-}" ] || para "Falta o segredo FG_SENHA no ambiente assinatura."
FG_SENHA=${FG_SENHA%$'\n'}; FG_SENHA=${FG_SENHA%$'\r'}; export FG_SENHA
S=$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1)

# 1. Os arquivos são os que foram compilados nesta mesma execução.
(cd "$de" && sha256sum --strict -c SOMAS.txt) || para "Os arquivos não são os que foram compilados."

# 2. A chave abre com a senha e é a da versão publicada. Com outra, quem já tem o launcher não conseguiria atualizar.
cofre=$(mktemp -d -p /dev/shm); trap 'rm -rf "$cofre"' EXIT; trap 'exit 1' INT TERM HUP
printf %s "$FG_CHAVE" | tr -d ' \t\r\n' | base64 -d > "$cofre/chave" 2> /dev/null || para "O texto em FG_CHAVE está incompleto. Copie a chave de novo."
unset FG_CHAVE
lista() { keytool -J-Duser.language=en -list "$@" -keystore "$cofre/chave" -storepass:env FG_SENHA 2> /dev/null; }
entradas=$(lista | grep -c PrivateKeyEntry) || para "A chave não abriu. Confira FG_CHAVE e FG_SENHA."
qual=(); [ "$entradas" = 1 ] || qual=(-alias fglauncher)
achada=$(lista -rfc "${qual[@]}" | openssl x509 -outform der 2> /dev/null | sha256sum | cut -d' ' -f1) || para "Não achei a chave do FG Launcher neste arquivo."
[ "$achada" = "$digital" ] || para "Esta chave não é a da versão publicada. A impressão digital dela é $achada."

# 3. Assinar, e conferir a assinatura e o conteúdo de cada um.
mkdir -p "$saida"; apelido=(); [ "$entradas" = 1 ] || apelido=(--ks-key-alias fglauncher)
for a in "$de"/*.apk; do
  n=$(basename "$a")
  "$S/apksigner" sign --ks "$cofre/chave" --ks-pass env:FG_SENHA "${apelido[@]}" --v4-signing-enabled false --out "$saida/$n" "$a" > /dev/null 2>&1 || para "$n não foi assinado."
  certos=$("$S/apksigner" verify --print-certs "$saida/$n" 2> /dev/null) && [[ $certos == *"certificate SHA-256 digest: $digital"* ]] || { rm -f "$saida/$n"; para "A assinatura de $n não confere."; }
  python3 -I - "$a" "$saida/$n" <<'P' || { rm -f "$saida/$n"; para "O conteúdo de $n mudou."; }
import re, sys, zipfile
def tudo(p): return {i.filename: (i.CRC, i.file_size, i.compress_type) for i in zipfile.ZipFile(p).infolist() if not re.fullmatch(r"META-INF/([^/]+\.(SF|RSA|DSA|EC)|MANIFEST\.MF)", i.filename)}
sys.exit(tudo(sys.argv[1]) != tudo(sys.argv[2]))
P
  echo "assinado: $n"
done
(cd "$saida" && sha256sum *.apk | tee SOMAS.txt); chmod -R a+rX "$saida"
