"""Uma versão instalada por cima da outra: o assistente do controle tem de continuar marcado, ligado e respondendo, sem ninguém mexer nele."""
import json, os, pathlib, re, subprocess, time
A, P = "com.fglauncher.app", "com.fglauncher.app.v14"; OUT = pathlib.Path("telas"); OUT.mkdir(exist_ok=True); falhas = []
VELHO, NOVO = "app/build/outputs/apk/anterior/app-completa-saidas.apk", "app/build/outputs/apk/completa/saidas/app-completa-saidas.apk"
SERV = f"{P}/{A}.system.HelperService"
def adb(*a, limite=120): return subprocess.run(["adb", *a], capture_output=True, timeout=limite).stdout.decode("utf-8", "replace")
def sh(c, limite=90): return adb("shell", c, limite=limite)
def frente():
    m = re.search(r"(?:topResumedActivity|ResumedActivity)[=:].*?u0 ([\w.]+)/([\w.]+)", sh("dumpsys activity activities | grep -m2 -E 'ResumedActivity'")); return m[1] if m else "?"
class Controle:
    def __init__(s):
        s.p = subprocess.Popen(["adb", "shell", "uinput", "-"], stdin=subprocess.PIPE, stdout=subprocess.DEVNULL)
        s.diz({"id": 1, "command": "register", "name": "Controle", "vid": 6353, "pid": 11330, "bus": "bluetooth", "configuration": [{"type": 100, "data": [1]}, {"type": 101, "data": [172, 158, 103, 108, 105, 106, 353]}]}); time.sleep(2)
    def diz(s, o): s.p.stdin.write((json.dumps(o) + "\n").encode()); s.p.stdin.flush()
    def inicio(s):
        for v in (1, 0): s.diz({"id": 1, "command": "inject", "events": [1, 172, v, 0, 0, 0]}); time.sleep(.05)
def estado():
    d = sh("dumpsys accessibility"); trecho = lambda n: next((l for l in d.splitlines() if n in l), "")
    return {"marcado": "HelperService" in sh("settings get secure enabled_accessibility_services"), "ligado": "label=" in d[d.find("Bound services"):][:400], "rodando": "HelperService" in sh(f"dumpsys activity services {P} | grep -m1 HelperService"),
        "ligando": "HelperService" in trecho("Binding services"), "caído": "HelperService" in trecho("Crashed services"), "autorização": (sh(f"appops get {P} ACCESS_RESTRICTED_SETTINGS").strip().splitlines() or ["?"])[-1][-60:]}
def responde(c):
    """De outro aplicativo, o botão Início tem de levar ao launcher."""
    sh("am start -a android.settings.SETTINGS"); time.sleep(3); fora = frente(); c.inicio(); fim = time.time() + 7
    while time.time() < fim and frente() != P: time.sleep(.3)
    return fora != P and frente() == P
def instala(apk, arquivo=True):
    adb("push", apk, "/data/local/tmp/fg.apk"); r = sh("pm install -r --package-source 3 /data/local/tmp/fg.apk 2>&1") if arquivo else ""
    if "Success" not in r: print("   instalação como arquivo:", r.strip()[-120:].replace("\n", " ")); r = adb("install", "-r", apk)
    return "Success" in r
def comeca():
    """As boas-vindas: antes delas, o botão Início ainda é da TV."""
    for t in ("23", "23", "20 20 23"): sh(f"input keyevent {t}"); time.sleep(3)
def liga(v): sh(f"settings put secure enabled_accessibility_services '{SERV if v else ''}'; settings put secure accessibility_enabled {1 if v else 0}")
adb("root"); time.sleep(3); adb("wait-for-device"); print(sh("getprop ro.build.fingerprint").strip()); c = Controle()
def caso(nome, antes, depois, tela):
    adb("uninstall", P); instala(antes); sh(f"appops set {P} SYSTEM_ALERT_WINDOW allow; appops set {P} ACCESS_RESTRICTED_SETTINGS allow; am start -n {P}/{A}.MainActivity"); time.sleep(7); comeca(); liga(True); time.sleep(6)
    e0 = estado(); r0 = responde(c); print(f"== {nome} | antes: {e0} responde {r0}", flush=True)
    sh(tela); time.sleep(4); ok = instala(depois); time.sleep(9); e1 = estado(); r1 = responde(c); print(f"   logo depois, sem abrir o launcher: instalou {ok} {e1} responde {r1}", flush=True)
    sh(f"am start -n {P}/{A}.MainActivity"); time.sleep(9); e2 = estado(); r2 = responde(c); print(f"   com o launcher aberto: {e2} responde {r2}", flush=True)
    liga(False); time.sleep(2); liga(True); time.sleep(6); e3 = estado(); r3 = responde(c); print(f"   desligado e ligado de novo: {e3} responde {r3}", flush=True)
    if not r0: falhas.append(nome + " (já não respondia antes)")
    if not (e1["ligado"] and r1 and e2["ligado"] and r2 and e3["ligado"] and r3): falhas.append(nome); print("ERRADO:", nome)
    else: print("certo:", nome)
INICIO, FORA, MESA = f"am start -n {P}/{A}.MainActivity", "am start -a android.settings.SETTINGS", f"am start -n {P}/{A}.desk.DesktopActivity"
caso("1.5 para a nova, com o launcher na frente", VELHO, NOVO, INICIO)
caso("1.5 para a nova, com outro aplicativo na frente", VELHO, NOVO, FORA)
caso("1.5 para a nova, com o modo desktop aberto", VELHO, NOVO, MESA)
caso("1.5 por cima da 1.5, como ele fez com a 1.4", VELHO, VELHO, INICIO)
caso("a nova por cima dela mesma", NOVO, NOVO, FORA)
# Três atualizações seguidas, sem abrir nada no meio.
adb("uninstall", P); instala(VELHO); sh(f"appops set {P} SYSTEM_ALERT_WINDOW allow; am start -n {P}/{A}.MainActivity"); time.sleep(7); comeca(); liga(True); time.sleep(5)
for n in range(3): instala(NOVO); time.sleep(2)
time.sleep(8); e = estado(); r = responde(c); print("três seguidas:", e, "responde", r); (e["ligado"] and r) or falhas.append("três seguidas")
print("por cima:", len(falhas), "falhas", falhas)
if not falhas: open("/tmp/resultado.txt", "w").write("PUBLICACAO VIVA\n")
