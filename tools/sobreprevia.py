"""A prévia da 1.5.1, que o dono já usa na TV, recebe a da 1.6 por cima, e nada do que ele escolheu se perde. A 1.5.1 é compilada aqui de novo,
do mesmo código, e as duas levam a mesma chave provisória da máquina, porque a do arquivo entregue não fica no repositório."""
import json, os, pathlib, re, subprocess, time, xml.etree.ElementTree as ET, zipfile, hashlib
A, P = "com.fglauncher.app", "com.fglauncher.app.v14"; OUT = pathlib.Path("telas"); OUT.mkdir(exist_ok=True); falhas = []
def roda(*a, **k): return subprocess.run(a, capture_output=True, text=True, errors="replace", **k)
def adb(*a, limite=120): return roda("adb", *a, timeout=limite).stdout
def sh(c): return adb("shell", c)
def foto(n): (OUT / f"{n}.png").write_bytes(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True, timeout=60).stdout)
def vale(ok, o): print(("certo: " if ok else "ERRADO: ") + o, flush=True); ok or falhas.append(o)
def textos():
    # Com o assistente do launcher ligado e nenhum leitor de tela, a interface não se descreve: para ler o que está escrito, ele sai e volta.
    antes = sh("settings get secure enabled_accessibility_services").strip(); sh("settings put secure enabled_accessibility_services ''"); time.sleep(1.5)
    try: return le()
    finally: antes and antes != "null" and sh(f"settings put secure enabled_accessibility_services '{antes}'; settings put secure accessibility_enabled 1"); time.sleep(3)
def le():
    for _ in range(14):
        sh("rm -f /sdcard/t.xml; uiautomator dump /sdcard/t.xml"); x = sh("cat /sdcard/t.xml")
        if "<hierarchy" in x: return [(n.get("text") or n.get("content-desc") or "").strip() for n in ET.fromstring(x[x.index("<hierarchy"):x.index("</hierarchy>") + 12]).iter("node")]
        time.sleep(2)
    return []
ANTES, DEPOIS = "app/build/outputs/apk/anterior/app-completa-previa.apk", "app/build/outputs/apk/completa/previa/app-completa-previa.apk"
S = sorted(pathlib.Path(os.environ["ANDROID_HOME"], "build-tools").iterdir())[-1]
# Cada máquina que compila assina com uma chave de teste própria, e a 1.5.1 pode ter vindo guardada de outra: aqui, as duas recebem a mesma, como as do dono.
roda("keytool", "-genkeypair", "-keystore", "/tmp/k.jks", "-storepass", "ensaio", "-keypass", "ensaio", "-alias", "t", "-keyalg", "RSA", "-keysize", "2048", "-validity", "30", "-dname", "CN=ensaio")
for f in (ANTES, DEPOIS): r = roda(str(S / "apksigner"), "sign", "--ks", "/tmp/k.jks", "--ks-pass", "pass:ensaio", "--key-pass", "pass:ensaio", f); assert r.returncode == 0, r.stderr
for f in (ANTES, DEPOIS):
    print(roda(str(S / "aapt2"), "dump", "badging", f).stdout.splitlines()[0]); z = zipfile.ZipFile(f)
    for n in z.namelist():
        if re.fullmatch(r"classes\d*\.dex|resources\.arsc", n): print("  ", n, hashlib.sha256(z.read(n)).hexdigest())
# A imagem de Android TV não deixa entrar na pasta do aplicativo. A de celular, na mesma versão do Android, deixa.
adb("root"); time.sleep(4); adb("wait-for-device"); assert sh("id -u").strip() == "0", "sem acesso à pasta do aplicativo: o teste não vale"
for c in ("settings put secure immersive_mode_confirmations confirmed", "settings put global hide_error_dialogs 1", "settings put global heads_up_notifications_enabled 0", "pm disable-user --user 0 com.google.android.gms", "wm dismiss-keyguard"): sh(c)
time.sleep(8)
def abre(espera=8): sh(f"am start -W -n {P}/{A}.MainActivity"); time.sleep(espera)
vale("Success" in adb("install", ANTES), "a 1.5.1 instala"); abre(5); sh(f"am force-stop {P}")
painel = ["sleep", "mute", "last", "calc", "cameras", "app:com.android.settings"]
antes = {"onboarded": True, "language": "pt-BR", "theme": "acai", "glass": 40, "clock": "STACKED", "clickSound": False, "favorites": ["com.android.settings", "cam:c1"], "names": {"com.android.settings": "Meus ajustes"}, "hidden": ["com.exemplo.oculto"],
    "shortcuts": ["search", "ambient", "tools", "games", "warm", "speed"], "panel": painel, "warmth": 20,
    # A hora grande que a 1.5 punha na área de trabalho sai; o resto do que está lá fica.
    "desk": {"met": True, "known": True, "iconSize": 115, "floor": [{"id": 1, "what": "write", "x": 0, "y": 0}, {"id": 2, "what": "files", "x": 0, "y": 1}, {"id": 10, "what": "w:clock", "x": 9, "y": 0, "w": 3, "h": 2}]},
    "buttons": [{"key": 183, "press": "SHORT", "action": "app:com.android.settings"}, {"key": 184, "press": "LONG", "action": "macro:m1"}], "macros": [{"id": "m1", "name": "Noite de filme", "steps": ["warm:40", "dim:20"]}],
    "cameras": [{"id": "c1", "name": "Portão", "brand": "outra", "host": "10.0.2.2", "url": "rtsp://10.0.2.2:8554/nada"}], "playlists": [{"id": "l1", "name": "Minha lista", "url": "http://10.0.2.2:8000/lista.m3u"}]}
D = f"/data/data/{P}/files"; dono = sh(f"stat -c %u:%g {D}").strip(); pathlib.Path("/tmp/c.json").write_text(json.dumps(antes)); adb("push", "/tmp/c.json", "/data/local/tmp/c.json")
sh(f"cp /data/local/tmp/c.json {D}/config.json; rm -f {D}/config.anterior.json; chown {dono} {D}/config.json; restorecon -R {D}; mkdir -p {D}/minhas-fotos; echo x > {D}/minhas-fotos/a.jpg; chown -R {dono} {D}/minhas-fotos")
# O recorde e a partida guardada dos ladrilhos, que agora se chamam gelatinas.
J = f"/data/data/{P}/shared_prefs"; pathlib.Path("/tmp/j.xml").write_text("<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n    <int name=\"ladrilhos\" value=\"432\" />\n    <int name=\"tucano\" value=\"17\" />\n</map>\n"); adb("push", "/tmp/j.xml", "/data/local/tmp/j.xml")
sh(f"mkdir -p {J}; cp /data/local/tmp/j.xml {J}/jogos.xml; chown -R {dono} {J}; restorecon -R {J}")
SERV = f"{P}/{A}.system.HelperService"; sh(f"cmd role add-role-holder android.app.role.HOME {P}; appops set {P} SYSTEM_ALERT_WINDOW allow"); abre(); foto("s1-antes"); vale("Meus ajustes" in textos(), "a 1.5.1 lê a configuração")
def assistente(): return "HelperService" in sh("settings get secure enabled_accessibility_services") and "label=" in sh("dumpsys accessibility | grep -m1 -A2 'Bound services'")
for _ in range(5):
    if assistente(): break
    sh(f"settings put secure enabled_accessibility_services {SERV}"); sh("settings put secure accessibility_enabled 1"); time.sleep(4)
def inicial(): return P in sh("cmd role get-role-holders android.app.role.HOME") + sh("cmd package resolve-activity --brief -c android.intent.category.HOME -a android.intent.action.MAIN")
casa = inicial(); print("tela inicial na 1.5.1:", casa); vale(assistente(), "na 1.5.1, o assistente está ligado"); gravado = json.loads(sh(f"cat {D}/config.json"))
r = adb("install", "-r", DEPOIS); vale("Success" in r, f"a 1.6 instala por cima: {r.strip()[-80:]}")
v = sh(f"dumpsys package {P} | grep -m1 versionName"); MINHA = re.search(r'versionName = "([^"]+)"', pathlib.Path("app/build.gradle.kts").read_text())[1]; vale(f"versionName={MINHA}" in v and "teste" not in v, f"versão {v.strip()}")
adb("logcat", "-c"); abre(9); foto("s2-depois"); t = textos(); vale("Meus ajustes" in t, f"a tela inicial continua: {t[:14]}"); vale(assistente(), "o assistente do controle continua ligado")
vale(inicial() == casa, f"continua como tela inicial: {inicial()}")
# O painel rápido novo, com o que havia no antigo. O botão Menu o abre.
sh("input keyevent 82"); time.sleep(4); foto("s3-painel"); t = textos(); print("painel:", t[:60])
for n in ("Volume", "Luz quente", "Escurecer", "Adormecer", "Mudo", "Calculadora", "Meus ajustes"): vale(any(x.startswith(n) for x in t), f"\"{n}\" está no painel")
sh("input keyevent 4"); time.sleep(2); sh("input keyevent 23"); time.sleep(4); abre(4)
depois = json.loads(sh(f"cat {D}/config.json") or "{}"); print("gravado:", json.dumps(depois, ensure_ascii=False)[:3000])
for k in antes:
    if k == "panel": vale(depois.get(k) == ["volume", "warm", "dim", "playing"] + painel + ["bt", "tvpicture", "tvsound", "notices"], f"painel: {depois.get(k)}")
    elif k == "desk": vale([p["what"] for p in depois.get(k, {}).get("floor", [])] == ["write", "files"] and depois[k].get("iconSize") == 115 and depois[k].get("met"), f"a área de trabalho, sem a hora: {json.dumps(depois.get(k))[:200]}")
    elif k == "buttons": vale([{x: b[x] for x in ("key", "press", "action")} for b in depois.get(k, [])] == antes[k], "os botões remapeados")
    elif k == "shortcuts": vale(depois.get(k) == antes[k] and depois.get("shortcutsBelow") == [], f"os atalhos dele, numa fileira só: {depois.get(k)} e {depois.get('shortcutsBelow')}")
    else: vale(depois.get(k) == gravado.get(k, antes[k]), f"{k}: {json.dumps(depois.get(k), ensure_ascii=False)[:90]}")
vale("a.jpg" in sh(f"ls {D}/minhas-fotos"), "as fotos da pessoa")
sh(f"am start -W -n {P}/{A}.ui.tools.ToolsActivity --es tool ladrilhos"); time.sleep(5); foto("s4-gelatinas"); vale("432" in textos(), "o recorde dos ladrilhos continua nas gelatinas")
q = [l for l in adb("logcat", "-d").splitlines() if f"Process: {P}" in l]; vale(not q, f"sem queda {q[:3]}")
print("por cima da prévia:", len(falhas), "falhas")
if not falhas: open("/tmp/resultado.txt", "w").write("PUBLICACAO VIVA\n")
