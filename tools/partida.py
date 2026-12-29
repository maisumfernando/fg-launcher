"""A TV que ligaria e desligaria sem parar. Até a 1.7, "Ao ligar a TV, abrir" deixava escolher "Desligar a tela" e "Reiniciar a TV". Aqui se vê o defeito na 1.7,
que a versão nova não o tem nem com a escolha antiga guardada, e que uma TV que reinicia três vezes seguidas encontra um launcher leve, com tudo guardado."""
import os, sys; sys.path.insert(0, "tools"); from mao import *
D = f"/data/data/{P}/files"; ANTIGA = pathlib.Path("app/build/outputs/apk/subir/1790.apk")
def acordada(): return "mWakefulness=Awake" in sh("dumpsys power | grep mWakefulness=")
def fg(): return [l.split("): ", 1)[-1][:170] for l in adb("logcat", "-d", "-s", "FG:*").splitlines() if "beginning" not in l and "sem as teclas" not in l]
def casa(): sh(f"cmd package set-home-activity {P}/.MainActivity"); time.sleep(2)
def abre(): sh(f"am start -W -n {P}/.MainActivity"); time.sleep(4)
def reinicia(depois):
    """Reinicia de verdade e espera o launcher nascer, mais [depois] segundos."""
    try: subprocess.run(["adb", "reboot"], timeout=60)
    except subprocess.TimeoutExpired: pass
    time.sleep(18); subprocess.run(["adb", "wait-for-device"], timeout=240)
    for _ in range(80):
        if sh("getprop sys.boot_completed").strip() == "1" and sh(f"pidof {P}").strip(): break
        time.sleep(2)
    time.sleep(depois)
def olha(segundos):
    """Fica acesa o tempo todo? Quando apagou, se apagou."""
    t0 = time.time()
    while time.time() - t0 < segundos:
        if not acordada(): return round(time.time() - t0)
        time.sleep(1.5)
    return None
def abre_se(p): return "/" in sh(f"cmd package resolve-activity --brief -c android.intent.category.LEANBACK_LAUNCHER {p}")
AJ = next((p for p in ("com.android.tv.settings", "com.google.android.youtube.tv", "com.android.vending", "com.google.android.videos", "com.google.android.play.games") if abre_se(p)), None)
if not AJ:
    # A TV simulada do Android 8 não traz nenhum desses: vale qualquer um que ela tenha e que se abra.
    achados = [m[1] for k in ("LEANBACK_LAUNCHER", "LAUNCHER") for m in re.finditer(r"([\w.]+)/[\w.$]+", sh(f"cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.{k}")) if m[1] != P]; print("os que se abrem:", achados[:12]); AJ = next(iter(achados), "com.android.vending")
print("o aplicativo escolhido:", AJ)
calma(); sh("svc power stayon false; settings put system screen_off_timeout 1800000"); print("Android", API, flush=True)

if ANTIGA.exists():
    print("== a 1.7 publicada, com a TV mandada desligar a tela ao ligar", flush=True)
    S = sorted(pathlib.Path(os.environ["ANDROID_HOME"], "build-tools").iterdir())[-1]
    for c in (["keytool", "-genkeypair", "-keystore", "/tmp/k.jks", "-storepass", "ensaio", "-keypass", "ensaio", "-alias", "t", "-keyalg", "RSA", "-keysize", "2048", "-validity", "30", "-dname", "CN=ensaio"],
              [str(S / "apksigner"), "sign", "--ks", "/tmp/k.jks", "--ks-pass", "pass:ensaio", "--key-pass", "pass:ensaio", "--out", "/tmp/1790.apk", str(ANTIGA)]): subprocess.run(c, check=True, capture_output=True)
    adb("root"); time.sleep(4); adb("wait-for-device"); raiz = sh("id -u").strip() == "0"; print("raiz:", raiz)
    # Antes do Android 9, o launcher só apaga a tela com a conexão avançada, e o defeito não aparece sem ela.
    if raiz and API >= 28:
        r = adb("install", "-g", "/tmp/1790.apk", limite=200); vale("Success" in r, f"instala a 1.7 {r[-80:]}"); abre(); sh(f"am force-stop {P}")
        adb("shell", f"cat > {D}/config.json", entra=json.dumps({**BASE, "startApp": "off"}).encode()); sh(f"rm -f {D}/config.anterior.json; chown $(stat -c %u:%g {D}) {D}/config.json; restorecon -R {D}; appops set {P} SYSTEM_ALERT_WINDOW allow")
        abre(); assistente(True); casa(); reinicia(0); q = olha(60); vale(q is not None, f"o defeito aparece: a 1.7 apaga a tela sozinha depois de ligar (aos {q} s)"); print("   ", fg()[-6:], flush=True)
        sh("input keyevent 224"); time.sleep(3); adb("uninstall", P)

print("== esta versão", flush=True); instala()
com(startApp="off"); assistente(True); casa(); abre(); adb("logcat", "-c"); sh("input keyevent 223"); time.sleep(8); sh("input keyevent 224"); time.sleep(9); t = " | ".join(textos()); foto(f"partida-{API}-aviso")
vale(acordada(), "a TV acorda e continua acesa, com a escolha antiga guardada"); vale(not guardado().get("startApp"), "a escolha antiga saiu"); print("    o aviso:", "Voltou para a tela inicial" in t, "|", fg()[-5:], flush=True)
com(startApp="off"); casa(); reinicia(0); q = olha(40); vale(q is None, f"da tomada, a TV liga e continua acesa (apagou aos {q} s)"); vale(not guardado().get("startApp"), "e a escolha antiga saiu"); print("   ", fg()[-6:], flush=True)
com(startApp="macro:m1", macros=[{"id": "m1", "name": "Noite", "steps": ["off", f"app:{AJ}"]}]); casa(); abre(); adb("logcat", "-c"); sh("input keyevent 223"); time.sleep(8); sh("input keyevent 224"); time.sleep(8)
# Numa TV fraca, a loja leva vários segundos para abrir, e sem conta ela às vezes se fecha em seguida: vale o Android ter recebido o pedido.
pediu = lambda: bool(re.search(rf"START u0 .*{re.escape(AJ)}", adb("logcat", "-d", "-s", "ActivityManager:I", "ActivityTaskManager:I"))); t0 = time.time()
while time.time() - t0 < 25 and not (frente() == AJ or pediu()): time.sleep(1.5)
vale(acordada() and (frente() == AJ or pediu()), f"numa macro, só o passo que desliga a TV é pulado (acesa: {acordada()}, na frente {frente()}, pedido ao Android: {pediu()})"); foto(f"partida-{API}-macro"); print("   pedidos:", [l[-150:] for l in adb("logcat", "-d", "-s", "ActivityManager:I", "ActivityTaskManager:I").splitlines() if "START u0" in l][-4:]); vale(guardado().get("startApp") == "macro:m1", "e a macro continua escolhida"); print("   ", fg()[-6:], flush=True)

print("== os ajustes do HDMI que a 1.7 deixava em branco", flush=True)
CEC = ["hdmi_control_enabled", "hdmi_control_auto_device_off_enabled", "hdmi_control_auto_wakeup_enabled"]
def cec(): return [sh(f"settings get global {k}").strip() for k in CEC]
antes = cec(); [sh(f"settings put global {k} ''") for k in CEC]; sh(f"am force-stop {P}"); abre(); time.sleep(6); q = cec(); vale(q == ["null"] * 3, f"em branco, o Android 12 não liga mais: o launcher os apaga ao abrir (eram {antes}, ficaram {q})")

print("== a TV que reinicia logo depois de ligar", flush=True)
DELA = dict(startApp=f"app:{AJ}", ambient="LIVING", living="dunas", theme="vidro", glass=95, glassBlur=10, names={"com.x": "Meu"})
com(**DELA); casa(); abre()
def marca(): return sh(f"run-as {P} cat files/partidas").strip()
def firme(limite=230):
    t0 = time.time()
    while time.time() - t0 < limite:
        if marca().endswith("|1"): return True
        time.sleep(5)
    return False
# A partida de antes da prova conta como boa: o launcher ficou de pé.
sh(f"echo '1|900000|1|0|0|1' | run-as {P} sh -c 'cat > files/partidas'")
for n in (1, 2, 3):
    reinicia(9); g = guardado(); print(f"    partida {n}: {marca()}", fg()[-3:], flush=True); vale(g.get("startApp") == DELA["startApp"] and g.get("ambient") == "LIVING", f"na partida {n}, nada mudou")
reinicia(16); g = guardado(); foto(f"partida-{API}-leve"); print("    partida 4:", marca(), fg()[-6:], flush=True)
vale(not g.get("startApp") and g.get("ambient") == "PLAIN" and not g.get("glass"), f"depois de três partidas curtas, abre leve ({g.get('startApp')}, {g.get('ambient')}, {g.get('glass')})"); vale(g.get("names") == DELA["names"] and g.get("favorites") == BASE["favorites"], "sem perder o que é da pessoa")
abre(); t = " | ".join(textos()); vale("reiniciou três vezes" in t, f"e explica o que houve {t[:160] if 'reiniciou' not in t else ''}"); foto(f"partida-{API}-explica")
c = Controle(); c.aperta("ok"); time.sleep(4); g = guardado(); vale(g.get("startApp") == DELA["startApp"] and g.get("ambient") == "LIVING", f"um OK devolve tudo ({g.get('startApp')}, {g.get('ambient')})")
if c.p: c.p.kill()
abre(); vale(firme(), f"com a TV de pé por três minutos, a partida é boa ({marca()})"); reinicia(9); print("    depois:", marca()); vale(marca().split("|")[4] == "0" and guardado().get("ambient") == "LIVING", "e a conta recomeça do zero")
fim("partida")
