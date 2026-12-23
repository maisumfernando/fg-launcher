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
print("serviços:", sh("pidof com.google.android.gms.persistent").strip() or "parados")
SERVICOS = "$(pidof com.google.android.gms.persistent com.google.android.gms com.google.process.gapps)"

def amarras(d):
    """As ligações do launcher com o provedor de letras: quantas são firmes, das que levam os dois juntos, e quantas são soltas."""
    dono = ""; firmes = soltas = 0
    for l in d.splitlines():
        if "ContentProviderRecord{" in l: dono = l
        m = re.search(re.escape(P) + r"/\S+ s(\d+)/\d+ u(\d+)/\d+", l)
        if m and "google" in dono and "font" in dono.lower(): firmes += int(m[1]); soltas += int(m[2]); QUEM.add(re.sub(r".*?(\S+/\S+)}.*", r"\1", dono.strip()))
    return firmes, soltas
QUEM = set()

def fatia(limite, espera=0, solta=False):
    """
    Abre o launcher e o congela em fatias de poucos milésimos, até vê-lo ligado aos serviços do Google. Aí os serviços são derrubados, como numa
    atualização. Se a ligação for firme, o Android encerra o launcher junto. Sem o assistente, nada disfarça.
    """
    sh(f"am force-stop {P}; settings put secure enabled_accessibility_services ''; input keyevent 3"); time.sleep(14); sh(f"am start -W -n {P}/{A}.MainActivity"); pid = sh(f"pidof {P}").strip(); time.sleep(espera)
    n = 0; visto = (0, 0); mais = 0; fim = time.time() + limite
    while time.time() < fim:
        d = sh(f"kill -CONT {pid}; usleep 9000; kill -STOP {pid}; dumpsys activity providers"); n += 1; f, s = amarras(d); mais = max(mais, s)
        if f or (s and solta): visto = (f, s); break
    # Sem nunca ver uma ligação firme, os serviços caem assim mesmo, no fim.
    sh(f"kill -9 {SERVICOS}"); time.sleep(1.5)
    sh(f"kill -CONT {pid}"); time.sleep(5); caiu = sh(f"pidof {P}").strip() != pid
    print(f"{'1.5' if ANTES else 'agora'}: {n} fatias, ligação firme {visto[0]}, solta {max(visto[1], mais)}, o launcher caiu {caiu}, na frente {frente()}", flush=True); return visto, caiu

adb("logcat", "-c"); r = [fatia(70, 0 if ANTES else (5, 0)[n % 2], solta=not ANTES and n % 3 == 2) for n in range(int(os.environ.get("VEZES", "6")))]
print("\n".join(quedas()[-12:])); print("provedores vistos:", sorted(QUEM)); firme = sum(1 for v, _ in r if v[0]); viu = sum(1 for v, _ in r if v != (0, 0)); caiu = sum(1 for _, c in r if c)
print(f"RESUMO {'1.5' if ANTES else 'agora'}: ligado aos serviços em {viu} de {len(r)}, de forma firme em {firme}, e o launcher caiu em {caiu}")
# Depois da tempestade, com os serviços de pé, os emojis chegam.
if not ANTES:
    time.sleep(15); sh(f"am force-stop {P}"); adb("logcat", "-c"); sh(f"am start -W -n {P}/{A}.MainActivity"); time.sleep(40); print("emojis com os serviços de pé:", [l[-120:] for l in adb("logcat", "-d", "-s", "FG:I").splitlines() if "emoji" in l] or "sem reclamação")
if ANTES or firme == caiu == 0: open("/tmp/resultado.txt", "w").write("PUBLICACAO VIVA\n")
