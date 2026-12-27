#!/bin/bash
# Quanto pesa cada aplicativo montado, e quanto disso é do leitor de apresentações. Uso: tools/peso.sh
A=$(ls "$ANDROID_HOME"/cmdline-tools/*/bin/apkanalyzer | head -1)
for f in $(find app/build/outputs/apk -name '*.apk' ! -name '*androidTest*'); do
  echo "PESO $(stat -c %s "$f") $f"
  m=app/build/outputs/mapping/$(basename "$(dirname "$f")"); m=$(ls -d app/build/outputs/mapping/completa* 2>/dev/null | head -1)
  "$A" -h dex packages --defined-only ${m:+--proguard-folder "$m"} "$f" 2>/dev/null | grep -E "^P.*com\.fglauncher\.app(\.slides(\.office)?|\.ui)?\s*$|^C.*(StageActivity|OpenActivity|SlidesKt)\s*$" | sed 's/^/PESO   /'
  unzip -lv "$f" | awk '/assets\/slides\/|assets\/celular/ {s+=$3; print "PESO   " $3 " " $8} END {print "PESO   " s " somados"}'
done
