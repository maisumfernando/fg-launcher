"""O botão de configurações rápidas e o foco, num Android TV emulado, com um controle de verdade para o Android.
Duas queixas da 1.6: o painel da TV piscava, fechava e levava o foco ao primeiro item; e descer dos botões do alto não voltava ao item de antes."""
import json, os, pathlib, re, subprocess, time, xml.etree.ElementTree as ET
P = "com.fglauncher.app"; OUT = pathlib.Path("telas"); OUT.mkdir(exist_ok=True); falhas = []; SERV = f"{P}/{P}.system.HelperService"
def adb(*a, limite=120, entra=None): return subprocess.run(["adb", *a], capture_output=True, timeout=limite, input=entra).stdout.decode("utf-8", "replace")
def sh(c, limite=90): return adb("shell", c, limite=limite)
def foto(n): (OUT / f"{n}.png").write_bytes(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True, timeout=60).stdout)
def vale(ok, o): print(("certo: " if ok else "ERRADO: ") + o, flush=True); ok or falhas.append(o); return ok
API = int(sh("getprop ro.build.version.sdk").strip() or 0); GOOGLE = "launcherx" in sh("pm list packages launcherx")
print("Android", API, sh("getprop ro.build.fingerprint").strip(), "| tela inicial do Google:", GOOGLE, flush=True)
kl = sh("cat /system/usr/keylayout/Generic.kl"); achados = {n: int(m[1], 0) for n in ("NOTIFICATION", "SETTINGS", "MENU") if (m := re.search(rf"^key\s+(\w+)\s+{n}\b", kl, re.M))}; print("teclas do mapa genérico:", achados)
RAPIDO = achados.get("NOTIFICATION") or achados.get("SETTINGS")
class Controle:
    MAPA = {"inicio": 172, "voltar": 158, "cima": 103, "baixo": 108, "esq": 105, "dir": 106, "ok": 353}
    def __init__(s):
        s.p = subprocess.Popen(["adb", "shell", "uinput", "-"], stdin=subprocess.PIPE, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        s.diz({"id": 1, "command": "register", "name": "Controle", "vid": 6353, "pid": 11330, "bus": "bluetooth", "configuration": [{"type": 100, "data": [1]}, {"type": 101, "data": [172, 158, 103, 108, 105, 106, 353] + ([RAPIDO] if RAPIDO else [])}]}); time.sleep(2)
    def diz(s, o): s.p.stdin.write((json.dumps(o) + "\n").encode()); s.p.stdin.flush()
    def aperta(s, *q, segura=.05):
        for k in q:
            n = s.MAPA.get(k, k); s.diz({"id": 1, "command": "inject", "events": [1, n, 1, 0, 0, 0]}); time.sleep(segura); s.diz({"id": 1, "command": "inject", "events": [1, n, 0, 0, 0, 0]}); time.sleep(.4)
def tela():
    for _ in range(8):
        sh("rm -f /sdcard/t.xml; uiautomator dump /sdcard/t.xml"); x = sh("cat /sdcard/t.xml")
        if "<hierarchy" in x: return list(ET.fromstring(x[x.index("<hierarchy"):x.index("</hierarchy>") + 12]).iter("node"))
        time.sleep(1.5)
    return []
def nome(n): return " ".join((f.get("text") or f.get("content-desc") or "").strip() for f in n.iter("node")).strip()
def foco(): return next((nome(n) for n in reversed(tela()) if n.get("focused") == "true"), "")
def textos(): return [t for n in tela() for t in (n.get("text"), n.get("content-desc")) if t]
def frente(): m = re.search(r"(?:topResumedActivity|mResumedActivity|ResumedActivity)[=:].*?u0 ([\w.]+)/([\w.]+)", sh("dumpsys activity activities | grep -E 'ResumedActivity' | head -2")); return m[1] if m else "?"
def assistente(v): sh(f"settings put secure enabled_accessibility_services '{SERV if v else ''}'; settings put secure accessibility_enabled {1 if v else 0}"); time.sleep(4)
for x in ("settings put secure immersive_mode_confirmations confirmed", "settings put global hide_error_dialogs 1", "settings put global window_animation_scale 1"): sh(x)
c = Controle(); r = adb("install", "-r", "-g", "app/build/outputs/apk/completa/debug/app-completa-debug.apk", limite=200); assert "Success" in r, r
CONF = {"onboarded": True, "language": "pt-BR", "calmAfter": 0, "shortcutsTwo": True, "favorites": ["tool:calc", "tool:timer", "tool:score", "tool:guests", "tool:calendar", "tool:lamp"], "desk": {"known": True, "bare": True, "offer": False}}
sh(f"am start -W -n {P}/.MainActivity"); time.sleep(4); sh(f"am force-stop {P}"); adb("shell", f"run-as {P} sh -c 'mkdir -p files; cat > files/config.json'", entra=json.dumps(CONF).encode()); sh(f"appops set {P} SYSTEM_ALERT_WINDOW allow; pm revoke {P} android.permission.WRITE_SECURE_SETTINGS; am start -W -n {P}/.MainActivity"); time.sleep(9)

# O assistente fica ligado o tempo todo, como na casa das pessoas. Ler a tela o tira de cena por um instante: por isso a espera depois de cada leitura.
_tela = tela
def tela(): t = _tela(); time.sleep(1.6); return t
def paineis(): return sh(f"dumpsys window windows | grep -c 'package={P}'").strip()
def limpa(): c.aperta("voltar"); time.sleep(1.5)

# ---- O painel da TV, sem o assistente: este aparelho abre um? ----
assistente(False); sh("am start -a android.settings.SETTINGS"); time.sleep(4); sh("input keyevent 83"); time.sleep(3); foto(f"{API}-0-painel-de-fabrica"); print("sem o assistente, o painel de fábrica:", frente(), flush=True); ABRE = "settings" not in frente(); sh("input keyevent 4"); time.sleep(1)
assistente(True); sh(f"am start -W -n {P}/.MainActivity"); time.sleep(5)

# ---- O foco, descendo do alto ----
f0 = foco(); print("foco ao abrir:", f0); foto(f"{API}-foco1"); c.aperta("dir", "dir", "cima", "baixo"); f = foco(); vale(f == "Placar", f"sem leitura no caminho, sobe e desce para o mesmo ({f!r})"); c.aperta("dir"); f1 = foco(); print("andou até:", f1); vale(f1 and f1 != f0, "as setas andam pelos favoritos")
c.aperta("cima"); alto = foco(); print("no alto:", alto); vale(alto not in ("", f1), "subiu para os botões do alto"); foto(f"{API}-foco2"); c.aperta("baixo"); vale((f := foco()) == f1, f"desceu para {f!r}, de onde tinha saído ({f1!r})")
c.aperta("cima", "esq", "esq"); outro = foco(); c.aperta("baixo"); vale((f := foco()) == f1, f"de outro botão ({outro!r}) também volta a {f1!r} ({f!r})"); c.aperta("cima", "dir", "dir", "dir", "dir"); outro = foco(); c.aperta("baixo"); vale((f := foco()) == f1, f"e do último ({outro!r}) também ({f!r})"); foto(f"{API}-foco3")
c.aperta("baixo"); f2 = foco(); c.aperta("cima"); vale((f := foco()) == f1, f"da fileira de baixo ({f2!r}) volta-se ao mesmo favorito ({f!r})"); c.aperta("cima", "baixo"); vale((f := foco()) == f1, f"e depois do alto, a ele de novo ({f!r})")
c.aperta("esq", "cima", "baixo"); f3 = foco(); vale(f3 not in (f1, f0), f"mudando de item, vale o novo ({f3!r})")

# ---- O botão ----
base = paineis(); print("janelas do assistente em repouso:", base)
if RAPIDO:
    c.aperta(RAPIDO); time.sleep(2.5); foto(f"{API}-botao-casa"); t = " ".join(textos()); vale("Volume" in t and "Adormecer" in t, "na tela inicial, o painel do launcher abriu"); vale(frente() == P, f"e nada passou à frente ({frente()})"); limpa(); vale((f := foco()) == f3, f"fechado o painel, o foco volta a {f3!r} ({f!r})")
    c.aperta(RAPIDO); time.sleep(1.5); c.aperta(RAPIDO); time.sleep(1.5); t = " ".join(textos()); vale("Adormecer" not in t, "na tela inicial, o botão também fecha")
    sh("am start -a android.settings.SETTINGS"); time.sleep(4); antes = frente(); base = paineis(); c.aperta(RAPIDO); time.sleep(2.5); foto(f"{API}-botao-fora"); vale(frente() == antes, f"em outro aplicativo, ele continua atrás ({frente()})"); vale(paineis() != base, f"com o painel do launcher por cima ({base} e {paineis()} janelas)")
    c.aperta(RAPIDO); time.sleep(1.5); vale(paineis() == base, f"e o botão também o fecha ({paineis()})")
    sh(f"am start -n {P}/.MainActivity"); time.sleep(3); c.aperta(RAPIDO, segura=1.1); time.sleep(3); foto(f"{API}-botao-segurado"); f = frente(); vale(not ABRE or f != P, f"segurar abre o painel da TV, e ele fica ({f})"); time.sleep(3); vale(frente() == f, "três segundos depois, ele continua ali"); limpa(); vale(frente() == P, f"depois dele, volta-se ao launcher ({frente()})"); vale(not ABRE or (x := foco()) == f3, f"no mesmo item ({foco()!r})")
else: print("este aparelho não tem a tecla no mapa genérico")

# ---- Os dois painéis se revezam: um recolhe e o outro aparece, e nunca ficam um em cima do outro ----
def nosso(): return "Adormecer" in " ".join(textos())
if RAPIDO and ABRE:
    print("como veste a tela inicial:", sh(f"dumpsys window windows | grep -E 'Window #|mHasSurface|isVisible' | grep -A2 -E '{P}|launcherx' | head -12"))
    for onde, chega in (("na tela inicial", f"am start -n {P}/.MainActivity"), ("sobre os Ajustes", "am start -a android.settings.SETTINGS")):
        sh(chega); time.sleep(4); atras = frente(); base = paineis(); casa = atras == P; k = "casa" if casa else "fora"; print(onde, "->", atras, base)
        c.aperta(RAPIDO); time.sleep(1.8); foto(f"{API}-vez-{k}-1-nosso"); c.aperta(RAPIDO, segura=1.1); time.sleep(3); foto(f"{API}-vez-{k}-2-da-tv"); f = frente(); vale(f not in (P, atras), f"{onde}, com o nosso aberto, segurar abre o da TV ({f})"); vale(casa or paineis() == base, f"{onde}, e o nosso se recolheu ({paineis()}, antes {base})")
        c.aperta(RAPIDO); time.sleep(3); foto(f"{API}-vez-{k}-3-nosso"); f = frente(); vale(f == atras, f"{onde}, com o da TV aberto, um toque o recolhe ({f})"); vale(nosso() if casa else paineis() != base, f"{onde}, e o nosso aparece")
        c.aperta(RAPIDO, segura=1.1); time.sleep(3); f = frente(); vale(f not in (P, atras), f"{onde}, e de novo o da TV ({f})"); limpa(); time.sleep(1); foto(f"{API}-vez-{k}-4-fim"); vale(frente() == atras, f"{onde}, Voltar fecha o da TV ({frente()})"); vale(not nosso() if casa else paineis() == base, f"{onde}, e não sobrou nenhum atrás"); limpa() if casa and nosso() else None
        for _ in range(2): c.aperta(RAPIDO, segura=1.1); time.sleep(2.2); c.aperta(RAPIDO); time.sleep(2.2)
        foto(f"{API}-vez-{k}-5-varias"); vale(frente() == atras and (nosso() if casa else paineis() != base), f"{onde}, várias vezes seguidas, termina com o nosso ({frente()})"); c.aperta(RAPIDO); time.sleep(1.5); vale(frente() == atras and (not nosso() if casa else paineis() == base), f"{onde}, e um toque o fecha")

# ---- A TV abre o painel dela por conta própria, sem a tecla passar pelo assistente ----
sh(f"am start -n {P}/.MainActivity"); time.sleep(3); adb("logcat", "-c"); sh("input keyevent 83"); time.sleep(4); foto(f"{API}-painel-da-tv"); print("na frente:", frente(), "|", " / ".join(l[-170:] for l in adb("logcat", "-d", "-s", "FG:*", "ActivityTaskManager:I").splitlines() if "FG" in l or "START" in l)[-1400:], flush=True)
if ABRE: vale(frente() == P, "o painel da TV sai, e o launcher continua na frente"); t = " ".join(textos()); vale("Adormecer" in t, "com o painel dele aberto")
limpa(); f = foco(); vale(not ABRE or f == f3, f"e o foco não foi ao primeiro item ({f!r})"); foto(f"{API}-painel-da-tv-depois")
q = [l for l in adb("logcat", "-d").splitlines() if f"Process: {P}" in l]; vale(not q, f"sem queda {q[:3]}")
print("botão:", len(falhas), "falhas", falhas)
if not falhas: open("/tmp/resultado.txt", "w").write("PUBLICACAO VIVA\n")
