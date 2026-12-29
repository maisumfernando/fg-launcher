"""O que os testes de tela da 1.7 dividem: falar com o aparelho, apertar o controle de verdade, ler a tela e guardar fotos."""
import json, pathlib, re, subprocess, time, xml.etree.ElementTree as ET
P = "com.fglauncher.app"; OUT = pathlib.Path("telas"); OUT.mkdir(exist_ok=True); falhas = []; SERV = f"{P}/{P}.system.HelperService"
def adb(*a, limite=120, entra=None): return subprocess.run(["adb", *a], capture_output=True, timeout=limite, input=entra).stdout.decode("utf-8", "replace")
def sh(c, limite=90): return adb("shell", c, limite=limite)
def foto(n): (OUT / f"{n}.png").write_bytes(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True, timeout=60).stdout)
def vale(ok, o): print(("certo: " if ok else "ERRADO: ") + o, flush=True); ok or falhas.append(o); return ok
API = int(sh("getprop ro.build.version.sdk").strip() or 0)
class Controle:
    """As teclas passam pelo assistente e pelo Android como as do controle da TV."""
    MAPA = {"inicio": 172, "voltar": 158, "cima": 103, "baixo": 108, "esq": 105, "dir": 106, "ok": 353}
    # O Android antigo não traz o "uinput": lá, as teclas vão pelo comando "input".
    VELHO = {"inicio": 3, "voltar": 4, "cima": 19, "baixo": 20, "esq": 21, "dir": 22, "ok": 23}
    def __init__(s, *mais):
        s.p = None
        if API < 31: return
        s.p = subprocess.Popen(["adb", "shell", "uinput", "-"], stdin=subprocess.PIPE, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        s.diz({"id": 1, "command": "register", "name": "Controle", "vid": 6353, "pid": 11330, "bus": "bluetooth", "configuration": [{"type": 100, "data": [1]}, {"type": 101, "data": [*s.MAPA.values(), *mais]}]}); time.sleep(2)
    def diz(s, o): s.p.stdin.write((json.dumps(o) + "\n").encode()); s.p.stdin.flush()
    def aperta(s, *q, segura=.05, gap=.4):
        if s.p is None:
            if gap < .2: return sh("input keyevent " + " ".join(str(s.VELHO.get(k, k)) for k in q))
            for k in q: sh(f"input keyevent {s.VELHO.get(k, k)}"); time.sleep(max(0, gap - .3))
            return
        for k in q:
            n = s.MAPA.get(k, k); s.diz({"id": 1, "command": "inject", "events": [1, n, 1, 0, 0, 0]}); time.sleep(segura); s.diz({"id": 1, "command": "inject", "events": [1, n, 0, 0, 0, 0]}); time.sleep(gap)
def engrenagem():
    """O código com que a engrenagem do controle chega ao Android, nesta TV."""
    kl = sh("cat /system/usr/keylayout/Generic.kl"); a = {n: int(m[1], 0) for n in ("NOTIFICATION", "SETTINGS") if (m := re.search(rf"^key\s+(\w+)\s+{n}\b", kl, re.M))}
    return a.get("NOTIFICATION") or a.get("SETTINGS")
def tela():
    for _ in range(6):
        sh("rm -f /sdcard/t.xml; uiautomator dump /sdcard/t.xml"); x = sh("cat /sdcard/t.xml")
        if "<hierarchy" in x: return list(ET.fromstring(x[x.index("<hierarchy"):x.index("</hierarchy>") + 12]).iter("node"))
        time.sleep(1)
    return []
def nome(n): return " ".join(dict.fromkeys(v for f in n.iter("node") if (v := (f.get("text") or f.get("content-desc") or "").strip())))
def lado(n): return [int(v) for v in re.findall(r"\d+", n.get("bounds"))]
def focado(t=None): return next((n for n in reversed(t or tela()) if n.get("focused") == "true"), None)
def foco(): n = focado(); return nome(n) if n is not None else ""
def textos(t=None): return [v for n in t or tela() for v in (n.get("text"), n.get("content-desc")) if v]
def frente(): m = re.search(r"(?:topResumedActivity|mResumedActivity|ResumedActivity)[=:].*?u0 ([\w.]+)/([\w.]+)", sh("dumpsys activity activities | grep -E 'ResumedActivity' | head -2")); return m[1] if m else "?"
def assistente(v): sh(f"settings put secure enabled_accessibility_services '{SERV if v else ''}'; settings put secure accessibility_enabled {1 if v else 0}"); time.sleep(4)
def calma():
    for x in ("settings put secure immersive_mode_confirmations confirmed", "settings put global hide_error_dialogs 1", "settings put global window_animation_scale 1"): sh(x)
def instala(apk="app/build/outputs/apk/completa/debug/app-completa-debug.apk"): r = adb("install", "-r", "-g", apk, limite=200); assert "Success" in r, r; sh(f"appops set {P} SYSTEM_ALERT_WINDOW allow")
BASE = {"onboarded": True, "language": "pt-BR", "calmAfter": 0, "shortcutsTwo": True, "favorites": ["tool:calc", "tool:timer", "tool:score", "tool:guests", "tool:calendar", "tool:lamp"], "desk": {"known": True, "bare": True, "offer": False}}
def com(**conf):
    """Abre o launcher do zero com estas configurações."""
    def grava(): adb("shell", f"run-as {P} sh -c 'mkdir -p files; cat > files/config.nova && rm -f files/config.anterior.json && mv files/config.nova files/config.json'", entra=json.dumps({**BASE, **conf}).encode())
    # Trocada de uma vez, e não aos poucos: reaberto pelo Android no meio da gravação, o launcher lia um arquivo vazio e voltava à fábrica.
    # Um launcher pode ser reaberto pelo Android assim que para. Gravada só depois, a configuração nova chegava tarde, e a prova olhava para a tela errada.
    grava(); sh(f"am force-stop {P}"); vivo = sh(f"pidof {P}").strip(); grava()
    if vivo: print(f"o Android reabriu o launcher sozinho ({vivo})", flush=True)
    sh(f"am start -W -n {P}/.MainActivity"); time.sleep(7)
    # Na bancada, o launcher não é a tela inicial padrão: parado, a de fábrica abre, e às vezes ela só chega depois dele, com um tutorial.
    for vez in range(3):
        f = sh("dumpsys window | grep mCurrentFocus").strip()
        if P in f or "null" in f or "/" not in f: break
        print("na frente, depois de abrir:", f[-90:], "| abre de novo", flush=True); sh(f"am start -W -n {P}/.MainActivity"); time.sleep(4)
def guardado(): time.sleep(1.2); return json.loads(adb("shell", f"run-as {P} cat files/config.json") or "{}")
def quedas(): return [l[-300:] for l in adb("logcat", "-d").splitlines() if f"Process: {P}" in l]
def fim(nome):
    q = quedas(); vale(not q, f"sem queda {q[:3]}"); print(f"{nome}:", len(falhas), "falhas", falhas)
    if not falhas: open("/tmp/resultado.txt", "w").write("PUBLICACAO VIVA\n")
