#!/bin/bash
# Compara versões: cada APK em /tmp/comparar/<nome>.apk é instalado, medido e retirado.
set -x
mkdir -p telas; adb root; sleep 4; adb wait-for-device
adb shell settings put global package_verifier_enable 0; adb shell svc power stayon true
adb shell wm size 3840x2160; adb shell wm density 640; adb shell getprop ro.build.version.release; adb shell wm size
P=com.fglauncher.app.teste152
for a in /tmp/comparar/*.apk; do n=$(basename "$a" .apk); adb uninstall $P > /dev/null 2>&1; adb install -r -g "$a"; python3 tools/fluidez.py $P "$n" | tee -a telas/fluidez.txt; done
adb logcat -d -s FG:I AndroidRuntime:E | tail -60; true
