#!/usr/bin/env bash
# Põe numa pasta os três APKs que acabaram de ser compilados, sem assinatura, com a soma de cada um: juntar.sh PASTA
set -euo pipefail; d=$1; mkdir -p "$d"
cp app/build/outputs/apk/completa/release/app-completa-release-unsigned.apk "$d/FG-Launcher.apk"
cp app/build/outputs/apk/leve/release/app-leve-release-unsigned.apk "$d/FG-Launcher-Leve.apk"
cp ponte/build/outputs/apk/release/ponte-release-unsigned.apk "$d/FG-Ponte.apk"
for e in completa leve; do python3 tools/receita_no_apk.py "$d/$([ $e = completa ] && echo FG-Launcher || echo FG-Launcher-Leve).apk" "app/build/outputs/apk/$e/release/baselineProfiles"; done
cd "$d" && sha256sum ./*.apk | sed 's# \./# #' | tee SOMAS.txt
