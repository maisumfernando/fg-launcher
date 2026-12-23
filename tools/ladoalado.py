"""A 1.4 de teste na mesma TV que a 1.1 publicada: as duas instaladas, quem responde ao botão Início e quem abre quando a TV liga.
O arquivo da 1.4 é o mesmo que se entrega para experimentar. A 1.1 é a publicada, assinada de novo só para levar a biblioteca do emulador."""
import json, os, pathlib, re, subprocess, time
A, B = "com.fglauncher.app", "com.fglauncher.app.teste14"; OUT = pathlib.Path("telas"); OUT.mkdir(exist_ok=True); falhas = []
def roda(*a, **k): return subprocess.run(a, capture_output=True, text=True, **k)
def adb(*a, limite=120): return roda("adb", *a, timeout=limite).stdout
def sh(c): return adb("shell", c)
def foto(n): (OUT / f"{n}.png").write_bytes(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True, timeout=60).stdout)
def vale(ok, o): print(("certo: " if ok else "ERRADO: ") + o, flush=True); ok or falhas.append(o)
def frente():
    m = re.search(r"(?:topResumedActivity|ResumedActivity)[=:].*?\s([\w.]+)/", sh("dumpsys activity activities")); return m[1] if m else ""
def firme(segundos):
    """Quem está na frente, visto várias vezes: ao ligar, uma versão pode abrir por cima da outra um pouco depois."""
    v = []
    for _ in range(segundos // 5):
        f = frente(); (not v or v[-1] != f) and v.append(f); time.sleep(5)
    return v
def raiz(): adb("root"); time.sleep(4); adb("wait-for-device"); assert sh("id -u").strip() == "0", "sem acesso à pasta do aplicativo"
def religa():
    time.sleep(12); adb("reboot"); time.sleep(15); adb("wait-for-device", limite=240)
    for _ in range(60):
        if sh("getprop sys.boot_completed").strip() == "1": break
        time.sleep(3)
    sh("wm dismiss-keyguard"); return firme(75)
S = sorted(pathlib.Path(os.environ["ANDROID_HOME"], "build-tools").iterdir())[-1]; NOVA = "app/build/outputs/apk/completa/ensaio/app-completa-ensaio.apk"
r = roda("gh", "release", "download", "v1.1", "-p", "FG-Launcher.apk", "-D", "/tmp/v11", "--clobber", "-R", os.environ["GITHUB_REPOSITORY"]); assert r.returncode == 0, r.stderr
for f in ("/tmp/v11/FG-Launcher.apk", NOVA):
    print(roda(str(S / "aapt2"), "dump", "badging", f).stdout.splitlines()[0]); print(roda(str(S / "apksigner"), "verify", "--print-certs", f).stdout.splitlines()[1:2], roda("sha256sum", f).stdout.split()[0])
roda("keytool", "-genkeypair", "-keystore", "/tmp/k.jks", "-storepass", "ensaio", "-keypass", "ensaio", "-alias", "t", "-keyalg", "RSA", "-keysize", "2048", "-validity", "30", "-dname", "CN=ensaio")
roda("bash", "-c", f"cd /tmp && rm -rf lib && unzip -qo $OLDPWD/{NOVA} 'lib/x86*/*' && zip -q -d v11/FG-Launcher.apk 'lib/*' 'META-INF/*.SF' 'META-INF/*.RSA'; zip -q -0 -r v11/FG-Launcher.apk lib")
r = roda(str(S / "zipalign"), "-f", "-p", "4", "/tmp/v11/FG-Launcher.apk", "/tmp/antiga.apk"); assert r.returncode == 0, r.stderr
r = roda(str(S / "apksigner"), "sign", "--ks", "/tmp/k.jks", "--ks-pass", "pass:ensaio", "/tmp/antiga.apk"); assert r.returncode == 0, r.stderr
raiz()
for c in ("settings put secure immersive_mode_confirmations confirmed", "settings put global hide_error_dialogs 1", "settings put global heads_up_notifications_enabled 0", "pm disable-user --user 0 com.google.android.gms", "settings put secure lockscreen.disabled 1", "wm dismiss-keyguard"): sh(c)
def prepara(p, nome):
    sh(f"am start -W -n {p}/{A}.MainActivity"); time.sleep(5); sh(f"am force-stop {p}"); D = f"/data/data/{p}/files"; dono = sh(f"stat -c %u:%g {D}").strip()
    pathlib.Path("/tmp/c.json").write_text(json.dumps({"onboarded": True, "language": "pt-BR", "favorites": ["com.android.settings"], "names": {"com.android.settings": nome}})); adb("push", "/tmp/c.json", "/data/local/tmp/c.json")
    sh(f"cp /data/local/tmp/c.json {D}/config.json; rm -f {D}/config.anterior.json; chown {dono} {D}/config.json; restorecon -R {D}; appops set {p} SYSTEM_ALERT_WINDOW allow; cmd notification allow_listener {p}/{A}.system.NoticeService")
def serv(*p): sh("settings put secure enabled_accessibility_services " + ":".join(f"{x}/{A}.system.HelperService" for x in p)); sh("settings put secure accessibility_enabled 1"); time.sleep(4)
vale("Success" in adb("install", "/tmp/antiga.apk"), "a 1.1 instala"); prepara(A, "Ajustes da 1.1"); serv(A); sh(f"cmd role add-role-holder android.app.role.HOME {A}")
sh("input keyevent 3"); time.sleep(6); vale(frente() == A, f"só com a 1.1, o Início abre a 1.1: {frente()}")
r = roda("adb", "install", NOVA); vale("Success" in r.stdout, f"a 1.4 de teste instala ao lado, sem tirar a 1.1: {(r.stdout + r.stderr).strip()[-90:]}")
vale(sh(f"pm list packages {A}").split() and {f"package:{A}", f"package:{B}"} <= set(sh(f"pm list packages {A}").split()), "as duas estão instaladas"); vale("Ajustes da 1.1" in sh(f"cat /data/data/{A}/files/config.json"), "a 1.1 guarda as escolhas dela")
prepara(B, "Ajustes da 1.4"); serv(A, B); sh(f"cmd role add-role-holder android.app.role.HOME {B}"); print("avisos:", sh("settings get secure enabled_notification_listeners").strip())
sh("am start -a android.settings.SETTINGS"); time.sleep(5); sh("input keyevent 3"); v = firme(15); foto("l1-inicio-com-as-duas"); vale(v[-1] == B, f"com as duas ligadas e a 1.4 escolhida, o Início abre a 1.4: {v}")
v = religa(); foto("l2-religada-com-as-duas"); print("VISTO: religada com as duas ligadas, na frente:", v)
raiz(); sh(f"am force-stop {A}"); time.sleep(5); print("assistente depois de forçar parada:", sh("settings get secure enabled_accessibility_services").strip())
v = religa(); foto("l3-religada-com-a-antiga-parada"); print("VISTO: religada com a 1.1 parada à força, na frente:", v, "| parada:", re.findall(r"stopped=(\w+)", sh(f"dumpsys package {A}"))[:1])
# Sem o acesso aos avisos, nada acorda a versão parada.
raiz(); sh(f"cmd notification disallow_listener {A}/{A}.system.NoticeService; am force-stop {A}"); v = religa(); foto("l4-parada-e-sem-avisos"); print("VISTO: religada com a 1.1 parada e sem os avisos, na frente:", v, "| parada:", re.findall(r"stopped=(\w+)", sh(f"dumpsys package {A}"))[:1])
raiz(); vale("Ajustes da 1.1" in sh(f"cat /data/data/{A}/files/config.json"), "parada, a 1.1 ainda guarda as escolhas dela"); vale("Success" in adb("uninstall", A), "a 1.1 sai"); vale("Ajustes da 1.4" in sh(f"cat /data/data/{B}/files/config.json"), "e a 1.4 de teste fica como estava")
sh(f"am start -W -n {B}/{A}.MainActivity"); v = religa(); foto("l5-so-a-nova"); vale(v[-1] == B, f"só com a 1.4 de teste, a TV liga nela: {v}")
q = [l for l in adb("logcat", "-d").splitlines() if "FATAL EXCEPTION" in l or f"Process: {A}" in l]; vale(not q, f"sem queda {q[:3]}")
print("lado a lado:", len(falhas), "falhas")
if not falhas: open("/tmp/resultado.txt", "w").write("PUBLICACAO VIVA\n")
