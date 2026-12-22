#!/bin/bash
# Perguntas ao sistema da TV emulada. Ver .github/workflows/sondar.yml.
mkdir -p telas
q() { echo; echo "### $*"; adb shell "$@" 2>&1 | head -${N:-40}; }
foto() { sleep "${2:-2}"; adb exec-out screencap -p > "telas/$1.png"; }
sonda_janelas() {
  q am supports-multiwindow; q am supports-split-screen-multi-window
  q settings get global enable_freeform_support; q settings get global force_resizable_activities
  adb shell am start -W --windowingMode 5 -a android.settings.SETTINGS | tail -5; foto "$1-ajustes-livre" 4
  N=30 q "dumpsys activity activities | grep -E 'Task\{|WindowingMode=|mBounds|topResumed' | head -30"
  adb shell input keyevent 3; sleep 2
  adb shell am start -W --windowingMode 5 -a android.intent.action.VIEW -d https://example.com | tail -5; foto "$1-pagina-livre" 5
  N=30 q "dumpsys activity activities | grep -E 'Task\{|WindowingMode=|mBounds|topResumed' | head -30"
}
adb root; sleep 3; adb wait-for-device
q getprop ro.build.version.release; q getprop ro.product.model; q getprop ro.config.low_ram; q "head -3 /proc/meminfo"; q wm size; q wm density
N=120 q pm list features
q "dumpsys webviewupdate | head -30"
q "pm list packages | grep -iE 'webview|chrome|browser|katniss|recents|launcher|settings'"
q "cmd package query-activities --brief -a android.intent.action.VIEW -d https://example.com"
q "cmd package query-activities --brief -a android.settings.HARD_KEYBOARD_SETTINGS"
q "cmd package query-activities --brief -a android.settings.INPUT_METHOD_SETTINGS"
N=20 q "cmd package query-receivers --brief -a android.hardware.input.action.QUERY_KEYBOARD_LAYOUTS"
N=60 q "dumpsys input | grep -E 'Device |Classes|KeyboardLayout|KeyLayout|KeyCharacter|PointerController' | head -60"
q settings get secure show_ime_with_hard_keyboard; q settings get secure long_press_timeout
q "dumpsys window | grep -iE 'recents|mHasSoftInput|mSupports|freeform' | head -20"
N=10 q "cmd overlay list | head -10"
echo; echo "===== janelas livres, de fábrica"; sonda_janelas fabrica
adb shell settings put global enable_freeform_support 1; adb shell settings put global force_resizable_activities 1
adb shell stop; sleep 3; adb shell start; for i in $(seq 1 60); do [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && adb shell pm path android > /dev/null 2>&1 && break; sleep 3; done; sleep 20
echo; echo "===== janelas livres, com a opção do desenvolvedor"; sonda_janelas ligada
# Alt+Tab e a tecla do Windows, como um teclado de verdade os mandaria.
adb shell am start -W -a android.settings.SETTINGS | tail -2; adb shell input keycombination 57 61; foto alt-tab 2; q "dumpsys activity activities | grep -E 'topResumed' | head"
adb shell input keyevent 117; foto tecla-windows 2; q "dumpsys activity activities | grep -E 'topResumed' | head"
exit 0
