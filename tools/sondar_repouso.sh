#!/bin/bash
# Pergunta a uma TV emulada como é o painel rápido dela, o que ela faz sem uso e que ajustes mandam nisso. Só lê e fotografa; o emulador some no fim.
mkdir -p telas; adb root > /dev/null 2>&1; adb wait-for-device
foto() { adb shell screencap -p /data/local/tmp/x.png && adb pull -q /data/local/tmp/x.png "telas/$1.png" > /dev/null 2>&1; }
{
echo "== aparelho"; adb shell getprop ro.build.fingerprint
echo "== ajustes de descanso"; for s in secure system global; do adb shell settings list $s | grep -i 'dream\|screensaver\|sleep\|timeout\|attentive\|stay_on\|inactiv' | sed "s/^/$s /"; done
echo "== valores de fábrica"; adb shell dumpsys power | grep -i 'timeout\|attentive\|StayOn\|mWakefulness=\|DreamsSupported\|DreamsEnabled\|MinimumScreenOff\|DreamsActivate\|mIsPowered\|PlugType' | head -40
echo "== protetores"; adb shell cmd package query-services --brief -a android.service.dreams.DreamService 2> /dev/null
echo "== pacotes"; adb shell pm list packages | grep -i 'tv\|dream\|backdrop\|dashboard\|systemui' | sort
echo "== quem abre painéis"; for a in com.android.tv.action.OPEN_NOTIFICATIONS_PANEL com.android.tv.NOTIFICATIONS_PANEL com.google.android.tv.action.OPEN_DASHBOARD android.settings.panel.action.VOLUME com.android.tv.settings.action.QUICK_SETTINGS; do echo "$a: $(adb shell cmd package query-activities --brief -a $a 2> /dev/null | tr '\n' ' ')"; done
adb shell dumpsys package com.google.android.apps.tv.launcherx 2> /dev/null | grep -i 'dashboard\|quick\|panel' | head -20
adb shell dumpsys package com.android.systemui | grep -i 'tv\.\|panel\|quick' | head -20
} > telas/fg.txt 2>&1
adb shell input keyevent 3; sleep 6; foto 01-inicio
n=2; for k in 83 176 82 284; do adb shell input keyevent $k; sleep 4; foto "0$n-tecla-$k"; echo "tecla $k: $(adb shell dumpsys window | grep -m2 'mCurrentFocus\|mFocusedApp' | tr -d '\n')" >> telas/fg.txt; adb shell uiautomator dump /data/local/tmp/u.xml > /dev/null 2>&1; adb shell cat /data/local/tmp/u.xml | tr '>' '\n' | grep -o 'text="[^"]\+"\|bounds="[^"]*"' | head -60 | tr '\n' ' ' >> telas/fg.txt; echo >> telas/fg.txt; adb shell input keyevent 4; sleep 1; adb shell input keyevent 3; sleep 3; n=$((n+1)); done
adb shell cmd statusbar expand-settings; sleep 3; foto 07-expandir; adb shell input keyevent 4
adb shell cmd statusbar expand-notifications; sleep 3; foto 08-avisos; adb shell input keyevent 4
adb shell am start -a android.settings.ENERGY_MODES_SETTINGS; sleep 5; foto 09-energia; adb shell dumpsys window | grep -m1 mCurrentFocus >> telas/fg.txt; adb shell input keyevent 3; sleep 2
adb shell am start -a android.settings.DREAM_SETTINGS; sleep 5; foto 10-protetor; adb shell dumpsys window | grep -m1 mCurrentFocus >> telas/fg.txt; adb shell input keyevent 3; sleep 2
adb shell am start -a android.settings.SETTINGS; sleep 5; foto 11-ajustes; adb shell input keyevent 3
cat telas/fg.txt; true
