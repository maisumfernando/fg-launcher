"""Quantas vezes cada ponto da tela é pintado: o Android colore a tela pela conta (azul, duas vezes; verde, três; rosa, quatro; vermelho, cinco ou mais).
Cada camada a menos é placa de vídeo livre numa TV fraca."""
import io, os, subprocess, sys, time
from comparar import A, Controle, adb, sh, veste
APK = "app/build/outputs/apk/completa/saidas/app-completa-saidas.apk"; P = "com.fglauncher.app.v14"; SERV = f"{P}/{A}.system.HelperService"
from PIL import Image
os.makedirs("telas", exist_ok=True)
def foto(n):
    b = subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True).stdout; im = Image.open(io.BytesIO(b)).convert("RGB"); im.resize((960, 540)).save(f"telas/{n}.png"); return im
for x in ("settings put secure immersive_mode_confirmations confirmed", "settings put global hide_error_dialogs 1", "settings put global heads_up_notifications_enabled 0", "svc power stayon true"): sh(x)
adb("root"); time.sleep(4); adb("wait-for-device"); c = Controle(); print(adb("install", "-r", "-g", APK, limite=240).strip()[-20:]); casa = f"am start -W -n {P}/{A}.MainActivity"
sh(casa); time.sleep(8)
for t in ("23", "23", "20 20 23"): sh(f"input keyevent {t}"); time.sleep(2)
for fundo in ("PHOTO", "LIVING"):
    sh(f"am force-stop {P}"); veste(P, fundo); sh(casa); time.sleep(9)
    for modo in ("false", "show"):
        sh(f"setprop debug.hwui.overdraw {modo}; am force-stop {P}; service call activity 1599295570 >/dev/null"); sh(casa); time.sleep(8); c("right", "right"); time.sleep(2); foto(f"{fundo}-{modo}-inicio")
        c("menu", gap=1.5); foto(f"{fundo}-{modo}-painel"); c("back", gap=1); c(*["down"] * 3); time.sleep(1.5); foto(f"{fundo}-{modo}-abaixo"); sh(casa); time.sleep(1); c(*["up"] * 7, gap=.15); c(*["left"] * 7, *["right"] * 4, gap=.15); c("ok", gap=3); foto(f"{fundo}-{modo}-ajustes"); c("back", gap=1)
sh("setprop debug.hwui.overdraw false"); open("/tmp/resultado.txt", "w").write("PUBLICACAO VIVA\n")
