#!/bin/bash
# Confere se cada Android, do 8 ao 14, reconhece sozinho o certificado de cada fonte das Cotações. Uma TV antiga não traz as
# autoridades criadas depois dela, e a fonte ficaria muda só ali. Mostra também a corrente que cada servidor manda.
H="api.coinlore.net api.frankfurter.dev api.bcb.gov.br olinda.bcb.gov.br www.tesourotransparente.gov.br dados.cvm.gov.br api.alternative.me alternative.me home.treasury.gov"
D=$(mktemp -d); cd "$D" || exit 1
for r in 8.0.0_r1 9.0.0_r1 11.0.0_r1 12.0.0_r1 14.0.0_r1; do
  curl -sfL --retry 3 "https://android.googlesource.com/platform/system/ca-certificates/+archive/refs/tags/android-$r/files.tar.gz" -o c.tgz && mkdir "a$r" && tar xzf c.tgz -C "a$r" && for f in "a$r"/*.*; do openssl x509 -in "$f" 2>/dev/null; done > "$r.pem"
  echo "Android $r: $(grep -c BEGIN "$r.pem") autoridades"
done
for h in $H; do
  echo "== $h"; echo | timeout 20 openssl s_client -connect "$h:443" -servername "$h" -showcerts 2>/dev/null > saida.txt; grep -a "s:\|i:" saida.txt
  for p in *.pem; do echo "  Android ${p%.pem}: $(echo | timeout 20 openssl s_client -connect "$h:443" -servername "$h" -no-CApath -no-CAstore -CAfile "$p" 2>/dev/null | grep -a 'Verify return code' | head -1)"; done
  echo "  Este computador: $(echo | timeout 20 openssl s_client -connect "$h:443" -servername "$h" 2>/dev/null | grep -a 'Verify return code' | head -1)"
  # A autoridade que falta numa TV antiga, do pacote da Mozilla deste computador: é ela que o aplicativo teria de levar.
  i=$(grep -a " i:" saida.txt | tail -1 | sed 's/.*CN *= *//'); awk -v RS='-----END CERTIFICATE-----\n?' '/BEGIN/{print $0 "-----END CERTIFICATE-----" > ("m" NR ".crt")}' /etc/ssl/certs/ca-certificates.crt
  for f in m*.crt; do openssl x509 -in "$f" -noout -subject 2>/dev/null | grep -qF "$i" && { echo "  autoridade: $(openssl x509 -in "$f" -noout -subject -dates -fingerprint -sha256 | tr '\n' ' ')"; cat "$f"; }; done; rm -f m*.crt
done
