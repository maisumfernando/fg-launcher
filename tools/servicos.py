"""Os serviços do Google caem ou se atualizam enquanto o launcher está aberto. Ele tem de continuar na frente. ANTES=1 mede a 1.5."""
import os, pathlib, re, subprocess, sys, time
ANTES = os.environ.get("ANTES"); APK = f"app/build/outputs/apk/{'anterior' if ANTES else 'completa/saidas'}/app-completa-saidas.apk"
OUT = pathlib.Path("telas"); OUT.mkdir(exist_ok=True); P, A = "com.fglauncher.app.v14", "com.fglauncher.app"
def adb(*a, limite=60): return subprocess.run(["adb", *a], capture_output=True, timeout=limite).stdout.decode("utf-8", "replace")
def sh(c, limite=60): return adb("shell", c, limite=limite)
def foto(n): (OUT / f"{n}.png").write_bytes(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True, timeout=60).stdout)
def frente():
    m = re.search(r"ResumedActivity[=:].*?u0 ([\w.]+)/([\w.]+)", sh("dumpsys activity activities | grep -m2 -E 'ResumedActivity'")); return m[1] if m else "?"
def quedas(): return [l[-230:] for l in adb("logcat", "-d", "-b", "main,system,events", "-s", "ActivityManager:I", "am_kill:I").splitlines() if P in l and ("depends on provider" in l or "dying" in l)]
adb("root"); time.sleep(3); adb("wait-for-device"); print(sh("getprop ro.build.fingerprint").strip(), adb("install", "-r", "-g", APK, limite=180).strip()[-40:])
sh(f"appops set {P} SYSTEM_ALERT_WINDOW allow; settings put global hide_error_dialogs 1"); sh(f"am start -W -n {P}/{A}.MainActivity"); time.sleep(8)
for t in ("23", "23", "20 20 23"): sh(f"input keyevent {t}"); time.sleep(3)
print("letra dos emojis:", sh("cmd package query-content-providers --brief -a androidx.content.action.LOAD_EMOJI_FONT").strip()[-120:] or "nenhuma", "| serviços:", sh("pidof com.google.android.gms.persistent").strip() or "parados")
adb("logcat", "-c"); perdeu = 0; vezes = int(os.environ.get("VEZES", "10"))
for v in range(vezes):
    # Sem o assistente, nada disfarça: se o launcher for encerrado, a tela de fábrica fica.
    sh(f"am force-stop {P}; settings put secure enabled_accessibility_services ''; input keyevent 3"); time.sleep(3); antes = len(quedas()); sh(f"am start -W -n {P}/{A}.MainActivity"); fim = time.time() + 26; vistos = []
    pid = sh(f"pidof {P}").strip()
    while time.time() < fim:
        sh("for p in $(pidof com.google.android.gms.persistent com.google.android.gms com.google.process.gapps); do kill -9 $p; done"); time.sleep(.35); f = frente()
        if not vistos or vistos[-1] != f: vistos.append(f)
    n = len(quedas()) - antes; trocou = sh(f"pidof {P}").strip() != pid; perdeu += trocou
    print(f"{'1.5' if ANTES else 'agora'} vez {v + 1}: encerrado junto {n}, trocou de processo {trocou}, na frente: {' > '.join(x.split('.')[-1] for x in vistos)}", flush=True)
    if trocou: foto(f"vez-{v + 1}")
print("\n".join(quedas()[-12:])); print("FG:", "\n".join(l[-160:] for l in adb("logcat", "-d", "-s", "FG:I").splitlines() if "emoji" in l)[:900]); print(f"RESUMO {'1.5' if ANTES else 'agora'}: o launcher caiu em {perdeu} de {vezes}")
# Depois da tempestade, com os serviços de pé, os emojis chegam.
if not ANTES:
    sh(f"am force-stop {P}"); adb("logcat", "-c"); sh(f"am start -W -n {P}/{A}.MainActivity"); time.sleep(40); print("emojis com os serviços de pé:", [l[-120:] for l in adb("logcat", "-d", "-s", "FG:I").splitlines() if "emoji" in l] or "sem reclamação")
if ANTES or perdeu == 0: open("/tmp/resultado.txt", "w").write("PUBLICACAO VIVA\n")
