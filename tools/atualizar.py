"""Instala a 1.1 que está publicada, dá a ela a configuração de quem já usa, instala a versão nova por cima e confere que nada se
perdeu. As duas são assinadas aqui com a mesma chave de teste, porque a de verdade só existe com o dono do projeto."""
import json, os, pathlib, re, subprocess, sys, time, xml.etree.ElementTree as ET
P = "com.fglauncher.app"; OUT = pathlib.Path("telas"); OUT.mkdir(exist_ok=True); falhas = []
def roda(*a, **k): return subprocess.run(a, capture_output=True, text=True, errors="replace", **k)
def adb(*a, limite=120): return roda("adb", *a, timeout=limite).stdout
def sh(c): return adb("shell", c)
def foto(n): (OUT / f"{n}.png").write_bytes(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True, timeout=60).stdout)
def vale(ok, o): print(("certo: " if ok else "ERRADO: ") + o, flush=True); ok or falhas.append(o)
def foco():
    """O que está escrito no item em foco."""
    for _ in range(8):
        sh("rm -f /sdcard/t.xml; uiautomator dump /sdcard/t.xml"); x = sh("cat /sdcard/t.xml")
        if "<hierarchy" in x:
            n = [n for n in ET.fromstring(x[x.index("<hierarchy"):x.index("</hierarchy>") + 12]).iter("node") if n.get("focused") == "true"]
            if n: return " ".join((f.get("text") or f.get("content-desc") or "").strip() for f in n[-1].iter("node")).strip()
        time.sleep(2)
    return ""
def textos():
    # Enquanto a tela se mexe, a ferramenta não a lê: insiste até ela parar.
    for _ in range(14):
        sh("rm -f /sdcard/t.xml; uiautomator dump /sdcard/t.xml"); x = sh("cat /sdcard/t.xml")
        if "<hierarchy" in x: return [(n.get("text") or n.get("content-desc") or "").strip() for n in ET.fromstring(x[x.index("<hierarchy"):x.index("</hierarchy>") + 12]).iter("node")]
        time.sleep(2)
    return []
def sem_assistente(le):
    """Com o assistente do launcher ligado e nenhum leitor de tela, a interface não se descreve: para ler o que está escrito, ele sai e volta."""
    def faz():
        antes = sh("settings get secure enabled_accessibility_services").strip(); sh("settings put secure enabled_accessibility_services ''"); time.sleep(1.5)
        try: return le()
        finally: antes and antes != "null" and sh(f"settings put secure enabled_accessibility_services '{antes}'; settings put secure accessibility_enabled 1"); time.sleep(3)
    return faz
foco, textos = sem_assistente(foco), sem_assistente(textos)
S = sorted(pathlib.Path(os.environ["ANDROID_HOME"], "build-tools").iterdir())[-1]
def assina(de, para): roda("cp", de, para); r = roda(str(S / "apksigner"), "sign", "--ks", "/tmp/k.jks", "--ks-pass", "pass:ensaio", "--key-pass", "pass:ensaio", para); assert r.returncode == 0, r.stderr
roda("keytool", "-genkeypair", "-keystore", "/tmp/k.jks", "-storepass", "ensaio", "-keypass", "ensaio", "-alias", "t", "-keyalg", "RSA", "-keysize", "2048", "-validity", "30", "-dname", "CN=ensaio")
r = roda("gh", "release", "download", "v1.1", "-p", "FG-Launcher.apk", "-D", "/tmp/v11", "--clobber", "-R", os.environ["GITHUB_REPOSITORY"]); assert r.returncode == 0, r.stderr
# A publicada só traz as bibliotecas dos processadores de TV; o emulador precisa da dele, que é a mesma nas duas versões.
roda("bash", "-c", "cd /tmp && rm -rf lib && unzip -qo $OLDPWD/app/build/outputs/apk/completa/release/app-completa-release-unsigned.apk 'lib/x86*/*' && zip -q -d v11/FG-Launcher.apk 'lib/*' 'META-INF/*.SF' 'META-INF/*.RSA'; zip -q -0 -r v11/FG-Launcher.apk lib")
r = roda(str(S / "zipalign"), "-f", "-p", "4", "/tmp/v11/FG-Launcher.apk", "/tmp/v11/pronta.apk"); assert r.returncode == 0, r.stderr
assina("/tmp/v11/pronta.apk", "/tmp/antiga.apk"); assina("app/build/outputs/apk/completa/release/app-completa-release-unsigned.apk", "/tmp/nova.apk")
print(roda(str(S / "aapt2"), "dump", "badging", "/tmp/nova.apk").stdout.splitlines()[0]); print("tamanho", os.path.getsize("/tmp/nova.apk") // 1000, "kB")
# A imagem de Android TV não deixa entrar na pasta do aplicativo. A de celular, na mesma versão do Android, deixa.
adb("root"); time.sleep(4); adb("wait-for-device"); assert sh("id -u").strip() == "0", "sem acesso à pasta do aplicativo: o teste não vale"
# Avisos do próprio emulador ficariam por cima da tela que se quer ler.
for c in ("settings put secure immersive_mode_confirmations confirmed", "settings put global hide_error_dialogs 1", "settings put global heads_up_notifications_enabled 0", "pm disable-user --user 0 com.google.android.gms", "pm disable-user --user 0 com.google.android.apps.nexuslauncher", "wm dismiss-keyguard"): sh(c)
time.sleep(8)
vale("Success" in adb("install", "/tmp/antiga.apk"), "a 1.1 instala")
sh(f"am start -W -n {P}/.MainActivity"); time.sleep(5); sh(f"am force-stop {P}")
foto_salva = "\u001f".join(["c1", "Lago", "Ana", "CC BY-SA 4.0", "https://upload.wikimedia.org/a.jpg", "https://upload.wikimedia.org/b.jpg"])
antes = {"onboarded": True, "language": "pt-BR", "theme": "acai", "light": "DARK", "glass": 40, "clock": "STACKED", "cardShape": "SQUARE", "hero": "MEDIUM", "clickSound": False, "homeGuard": False, "calmAfter": 0,
    "favorites": ["com.android.settings", P + ".nada"], "names": {"com.android.settings": "Meus ajustes"}, "hidden": ["com.exemplo.oculto"], "locked": ["com.exemplo.trancado"], "pinHash": "abc123", "shortcuts": ["search", "warm", "speed"],
    "rows": [{"id": "favorites", "kind": "FAVORITES", "title": "Favoritos"}, {"id": "g1", "kind": "GROUP", "title": "Crianças", "apps": ["com.android.settings"]}, {"id": "now", "kind": "NOW", "title": "Para agora"}, {"id": "shortcuts", "kind": "SHORTCUTS", "title": "Atalhos"}, {"id": "cameras", "kind": "CAMERAS", "title": "Câmeras"}, {"id": "inputs", "kind": "INPUTS", "title": "Entradas"}, {"id": "recents", "kind": "RECENTS", "title": "Usados há pouco", "visible": False}, {"id": "continue", "kind": "CONTINUE", "title": "Continuar assistindo", "visible": False}],
    "ambient": "PHOTO", "photoTopic": "mountain", "photoFavorites": [foto_salva], "city": "Palmas", "lat": -10.18, "lon": -48.33, "warmth": 0, "panel": ["volume", "sleep", "mute"],
    "buttons": [{"key": 183, "press": "SHORT", "action": "app:com.android.settings"}, {"key": 183, "press": "LONG", "action": "macro:m1"}, {"key": 3, "press": "DOUBLE", "action": "last"}], "macros": [{"id": "m1", "name": "Noite de filme", "steps": ["warm:40", "wait:300", "dim:20"]}],
    "cameras": [{"id": "c1", "name": "Portão", "brand": "outra", "host": "10.0.2.2", "url": "rtsp://10.0.2.2:8554/nada", "dual": True, "lens": "TOP"}], "playlists": [{"id": "l1", "name": "Minha lista", "url": "http://10.0.2.2:8000/lista.m3u"}], "learned": [{"id": "a1", "title": "Modo de imagem", "space": "system", "key": "picture_mode", "options": [{"label": "Filme", "value": "2"}]}]}
pathlib.Path("/tmp/config.json").write_text(json.dumps(antes)); adb("push", "/tmp/config.json", "/data/local/tmp/config.json")
D = f"/data/data/{P}/files"; dono = sh(f"stat -c %u:%g {D}").strip(); sh(f"cp /data/local/tmp/config.json {D}/config.json; rm -f {D}/config.anterior.json; chown {dono} {D}/config.json; restorecon -R {D}; mkdir -p {D}/minhas-fotos; echo x > {D}/minhas-fotos/a.jpg; chown -R {dono} {D}/minhas-fotos")
SERV = f"{P}/{P}.system.HelperService"; sh(f"settings put secure enabled_accessibility_services {SERV}"); sh("settings put secure accessibility_enabled 1"); sh(f"cmd role add-role-holder android.app.role.HOME {P}"); sh(f"appops set {P} SYSTEM_ALERT_WINDOW allow")
sh(f"am start -W -n {P}/.MainActivity"); time.sleep(8); foto("a1-antes"); t = textos(); vale("Meus ajustes" in t and "Crianças" in t, f"a 1.1 lê a configuração: {t[:14]}")
# Parar o aplicativo à força, lá em cima, também desliga o assistente, e num emulador lento essa ordem chega depois da de ligar. Aqui ele tem de estar ligado antes da troca.
def assistente(): return "HelperService" in sh("settings get secure enabled_accessibility_services") and "label=" in sh("dumpsys accessibility | grep -m1 -A2 'Bound services'")
for _ in range(5):
    if assistente(): break
    sh(f"settings put secure enabled_accessibility_services {SERV}"); sh("settings put secure accessibility_enabled 1"); time.sleep(4)
vale(assistente(), "na 1.1, o assistente está ligado")
r = adb("install", "-r", "/tmp/nova.apk"); vale("Success" in r, f"a nova instala por cima: {r.strip()[-80:]}")
v = sh(f"dumpsys package {P} | grep versionName"); MINHA = re.search(r'versionName = "([^"]+)"', pathlib.Path("app/build.gradle.kts").read_text())[1]; vale(f"versionName={MINHA}" in v and "teste" not in v, f"versão {v.split()[0] if v.split() else v}")
adb("logcat", "-c"); sh(f"am start -W -n {P}/.MainActivity"); time.sleep(9); foto("a2-depois"); print("assistente logo depois da troca:", sh("settings get secure enabled_accessibility_services").strip() or "(vazio)", "|", assistente(), flush=True); f = foco(); vale("Meus ajustes" in f, f"o primeiro favorito começa em foco: {f!r}"); t = textos()
# As câmeras ficam mais abaixo: desce até elas.
sh("input keyevent 20 20 20"); time.sleep(2); t += textos(); foto("a2-mais-abaixo"); sh("input keyevent 19 19 19"); time.sleep(1)
for n in ("Meus ajustes", "Crianças", "Portão"): vale(any(n in x for x in t), f"\"{n}\" continua na tela inicial")
ligado = sh("settings get secure enabled_accessibility_services").strip(); preso = sh("dumpsys accessibility | grep -m1 -A2 'Bound services'").strip(); print("assistente:", ligado, "|", preso[:300])
vale("HelperService" in ligado and "label=" in preso, "o assistente do controle continua ligado")
vale(P in sh("cmd role get-role-holders android.app.role.HOME") or P in sh("cmd package resolve-activity --brief -c android.intent.category.HOME -a android.intent.action.MAIN"), "continua como tela inicial")
# Abrir um favorito grava o arquivo: aí se vê o que a versão nova entendeu.
sh("input keyevent 23"); time.sleep(4); sh(f"am start -W -n {P}/.MainActivity"); time.sleep(3)
depois = json.loads(sh(f"cat {D}/config.json") or "{}"); print("gravado:", json.dumps(depois, ensure_ascii=False)[:3000])
vale(any(x["title"] == "Abertos recentemente" for x in depois.get("rows", [])), "o arquivo foi gravado pela versão nova")
for k in ("theme", "glass", "clock", "cardShape", "hero", "clickSound", "homeGuard", "calmAfter", "favorites", "names", "hidden", "locked", "pinHash", "ambient", "photoTopic", "photoFavorites", "city", "lat", "macros", "cameras", "playlists", "learned"): vale(depois.get(k) == antes[k], f"{k}: {json.dumps(depois.get(k), ensure_ascii=False)[:90]}")
vale(depois.get("panel") == ["volume", "warm", "dim", "playing", "sleep", "mute", "bt", "tvpicture", "tvsound", "notices"], f"o painel ganha as barras, a música e os avisos, que apareciam sozinhos, e o que a 1.7 põe nele: {depois.get('panel')}")
vale(depois.get("photoSource") == "commons", f"a fotografia continua a da Wikipédia: {depois.get('photoSource')}")
vale([{k: b[k] for k in ("key", "press", "action")} for b in depois.get("buttons", [])] == antes["buttons"], "os botões remapeados")
# De propósito, "Para agora" troca de lugar com "Abertos recentemente"; o resto fica onde estava.
troca = {"now": "recents", "recents": "now"}
vale([r["id"] for r in depois.get("rows", [])] == [troca.get(r["id"], r["id"]) for r in antes["rows"]] and "Crianças" in [r["title"] for r in depois["rows"]], "as fileiras e a ordem delas"); vale(all(s in depois.get("shortcuts", []) for s in antes["shortcuts"]), "os atalhos")
vale("a.jpg" in sh(f"ls {D}/minhas-fotos"), "as fotos da pessoa")
sh(f"am force-stop {P}; am start -W -n {P}/.MainActivity"); time.sleep(6); foto("a3-reaberta"); vale("Meus ajustes" in textos(), "abre de novo do mesmo jeito")
q = [l for l in adb("logcat", "-d").splitlines() if f"Process: {P}" in l]; vale(not q, f"sem queda {q[:3]}")
print("atualização:", len(falhas), "falhas")
if not falhas: open("/tmp/resultado.txt", "w").write("PUBLICACAO VIVA\n")
