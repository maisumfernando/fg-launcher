"""A engrenagem do controle no meio de um jogo. Um aplicativo de vídeo faz o papel do console na entrada HDMI: anota se alguém o pausou, parou ou
fechou. O painel do launcher, o da TV, o Bluetooth, a imagem e o som têm de abrir por cima dele e devolver a pessoa ao mesmo lugar."""
import sys; sys.path.insert(0, "tools"); from mao import *
import glob, os
kl = sh("cat /system/usr/keylayout/Generic.kl"); achados = {n: int(m[1], 0) for n in ("NOTIFICATION", "SETTINGS") if (m := re.search(rf"^key\s+(\w+)\s+{n}\b", kl, re.M))}; RAPIDO = achados.get("NOTIFICATION") or achados.get("SETTINGS")
print("Android", API, "| tecla:", achados, "| bluetooth:", "bluetooth" in sh("pm list features"), "|", sh("pm list packages | grep -iE 'settings|launcherx|bluetooth'").split(), flush=True)
def r(*a): return subprocess.run(a, capture_output=True, text=True, errors="replace")
if r("which", "ffmpeg").returncode: r("sudo", "apt-get", "update", "-qq"); r("sudo", "apt-get", "install", "-y", "-qq", "ffmpeg")
r("ffmpeg", "-y", "-loglevel", "error", "-f", "lavfi", "-i", "testsrc2=size=1280x720:rate=30:duration=60", "-c:v", "libx264", "-preset", "veryfast", "-pix_fmt", "yuv420p", "/tmp/jogo.mp4"); adb("push", "/tmp/jogo.mp4", "/data/local/tmp/jogo.mp4"); sh("chmod 644 /data/local/tmp/jogo.mp4")
calma(); instala(); print(adb("install", "-r", "-g", "app/build/outputs/apk/androidTest/completa/debug/app-completa-debug-androidTest.apk").strip()); T = f"{P}.test"
sh(f"cat /data/local/tmp/jogo.mp4 | run-as {T} sh -c 'mkdir -p files; cat > files/jogo.mp4'"); print("vídeo:", sh(f"run-as {T} ls -l files").strip())
sh(f"am start -n {T}/{P}.OutroJogo --ei fabricante 0"); time.sleep(9 if API < 30 else 5); c = Controle(*([RAPIDO] if RAPIDO else [])); com(); assistente(True); time.sleep(3)
def ativa(): m = re.search(r"ResumedActivity[=:].*?u0 ([\w.]+)/([\w.$]+)", sh("dumpsys activity activities | grep -E 'ResumedActivity' | head -2")); return m[2].split(".")[-1] if m else "?"

# ---- Quem é quem nesta TV ----
for i in ("com.google.android.intent.action.CONNECT_INPUT", "android.settings.BLUETOOTH_SETTINGS", "com.android.tv.settings.CONNECTED_DEVICES", "com.google.android.tv.settings.CONNECTED_DEVICES", "android.settings.SOUND_SETTINGS", "android.settings.DISPLAY_SETTINGS", "com.android.tv.action.OPEN_NOTIFICATIONS_PANEL", "com.google.android.apps.tv.launcherx.DASHBOARD"):
    print(i, "=>", re.findall(r"^\s+name=(\S+)", sh(f"cmd package query-activities -a {i}"), re.M)[:4])
for pkg in ("com.android.tv.settings", "com.google.android.tv.settings"):
    if onde := re.search(r"package:(\S+)", sh(f"pm path {pkg}")):
        adb("pull", onde[1], "/tmp/ajustes.apk"); aapt = sorted(glob.glob(os.environ["ANDROID_HOME"] + "/build-tools/*/aapt2"))[-1]; d = r(aapt, "dump", "resources", "/tmp/ajustes.apk").stdout
        print(pkg, [n for n in re.findall(r"string/(\S+)", d) if re.search("connect|bluetooth|accessor|settings_ok|continue", n)][:150]); x = r(aapt, "dump", "xmltree", "/tmp/ajustes.apk", "--file", "AndroidManifest.xml").stdout; print([n for n in re.findall(r'"([\w.$]+)" \(Raw', x) if re.search("(?i)bluetooth|accessor|connected|CONNECT_INPUT|SLICE", n)][:60], flush=True)

desde = 0
def diario(): return [l.split("JOGO    :", 1)[-1].split(": ", 1)[-1].strip() for l in adb("logcat", "-d", "-v", "brief", "-s", "JOGO:I").splitlines() if "JOGO" in l]
def marca(): global desde; desde = len(diario())
def novo(): return diario()[desde:]
def fatos(): return [x for x in novo() if not x.startswith("em ")]
def anda():
    # O vídeo do teste recomeça de tempos em tempos, e a TV emulada demora um instante para voltar a mostrá-lo.
    for _ in range(4):
        p = [int(x.split()[1]) for x in diario() if x.startswith("em ")][-6:]
        if len(set(p)) > 2 and p[-1] >= 0: return True
        time.sleep(1.5)
    return False
def joga(): sh(f"am force-stop {T}; am start -n {T}/{P}.OutroJogo"); time.sleep(8 if API < 30 else 5); marca()
def janelas(): return int(sh(f"dumpsys window windows | grep -c 'package={P} '").strip() or 0)
def segue(quando, intocado=True):
    time.sleep(1.5); f = frente(); x = fatos(); vale(f == T, f"{quando}: o jogo está na frente ({f})"); vale(anda(), f"{quando}: o jogo continua andando"); vale("saiu" not in x and "acabou" not in x, f"{quando}: ninguém saiu dele {x}")
    if intocado: vale("pausou" not in x and "parou" not in x, f"{quando}: ele nem pausou {x}")
joga(); base = janelas(); print("diário do começo:", diario()[:8], "| janelas:", base); time.sleep(3); vale(anda(), "o jogo está rodando")

if RAPIDO:
    # ---- Um toque: o painel do launcher por cima ----
    c.aperta(RAPIDO); time.sleep(2.5); foto(f"{API}-a-painel"); vale(janelas() > base, "a engrenagem abre o painel do launcher por cima"); segue("com o painel aberto"); c.aperta("voltar"); time.sleep(1.5); vale(janelas() == base, "Voltar fecha só o painel"); segue("fechado o painel")
    for _ in range(3): c.aperta("baixo") if False else None
    # ---- O Bluetooth, dentro do painel ----
    marca(); c.aperta(RAPIDO); time.sleep(2); c.aperta("ok"); time.sleep(2.5); foto(f"{API}-b-bluetooth"); segue("com o Bluetooth aberto"); c.aperta("voltar"); time.sleep(1.2); foto(f"{API}-b-volta"); c.aperta("voltar"); time.sleep(1.2); vale(janelas() == base, "dois Voltar fecham a lista e o painel"); segue("fechado o Bluetooth")
    # ---- A imagem e o som da TV, duas vezes ---- As telas de um fabricante de mentira, que se fecham se não forem chamadas como as da TCL pedem.
    # Primeiro numa TV sem telas próprias, em que só existe a do Android e o painel não mostra o bloco da imagem.
    def fabrica(n): sh(f"am force-stop {T}; am start -W -n {T}/{P}.OutroJogo --ei fabricante {n}"); time.sleep(2); assistente(False); com(); assistente(True); time.sleep(3)
    for n, passos, classe in (("som do Android", ["dir"], "DisplaySoundActivity"), ("imagem", ["dir"], "PictureActivity"), ("som", ["dir", "dir"], "SoundActivity"), ("imagem de novo", ["dir"], "PictureActivity"), ("som de novo", ["dir", "dir"], "SoundActivity")):
        if n in ("som do Android", "imagem"): fabrica(int(n == "imagem"))
        joga(); c.aperta(RAPIDO); time.sleep(2); c.aperta(*passos, "ok"); t0 = time.time()
        while ativa() != classe and time.time() - t0 < 14: time.sleep(.4)
        print(n, "levou", round(time.time() - t0, 1), "s"); time.sleep(2); f = ativa(); foto(f"{API}-c-{n.replace(' ', '-')}"); print(n, "abriu", f, fatos()); vale(f == classe or API < 30, f"{n}: a tela da TV abriu ({f})"); vale("saiu" not in fatos() and "acabou" not in fatos(), f"{n}: e o jogo continua atrás {fatos()}")
        for _ in range(3):
            if ativa() == "OutroJogo": break
            c.aperta("voltar"); time.sleep(1.5)
        vale(ativa() == "OutroJogo", f"{n}: de volta ao jogo ({ativa()})"); segue(f"de volta de {n}", intocado=False)
    print("o que não abriu:", [l[-140:].strip() for l in adb("logcat", "-d", "-s", "FG:I").splitlines() if "não apareceu" in l])
    print("como as telas foram chamadas:", [l[-90:].strip() for l in adb("logcat", "-d", "-s", "FABRICANTE:I").splitlines() if "Activity" in l])
    # ---- Segurar: o painel da TV ----
    joga(); c.aperta(RAPIDO, segura=1.1); time.sleep(3); f = frente(); foto(f"{API}-d-da-tv"); print("segurar abriu", f, fatos()); ABRE = f not in (T, P)
    if ABRE:
        time.sleep(5); vale(frente() == f, "cinco segundos depois, o painel da TV continua ali"); vale("saiu" not in fatos() and "acabou" not in fatos(), f"e o jogo continua atrás {fatos()}")
        # Do painel dela para a tela de Bluetooth dela, e de volta.
        vistos = []; sh("am start -a android.settings.BLUETOOTH_SETTINGS || am start -a android.settings.SETTINGS"); time.sleep(4); foto(f"{API}-d-bluetooth-da-tv"); vistos.append(frente())
        for _ in range(5):
            if frente() == T: break
            c.aperta("voltar"); time.sleep(1.8); vistos.append(frente())
        print("no caminho de volta:", vistos); vale(P not in vistos, f"em nenhum momento o launcher tomou a frente {vistos}"); segue("de volta do painel da TV", intocado=False)
    else: print("esta TV não tem painel próprio")
    # ---- Os dois se revezam por cima do jogo, sem ele sair da frente nem recomeçar ----
    if ABRE:
        joga(); base = janelas(); c.aperta(RAPIDO); time.sleep(1.8); c.aperta(RAPIDO, segura=1.1); time.sleep(3); foto(f"{API}-h-da-tv"); f = frente(); vale(f not in (T, P), f"com o nosso aberto, segurar abre o da TV ({f})"); vale(janelas() == base, f"e o nosso se recolhe ({janelas()}, antes {base})")
        c.aperta(RAPIDO); time.sleep(3); foto(f"{API}-h-nosso"); vale(janelas() > base, "um toque recolhe o da TV e mostra o nosso"); segue("com o nosso no lugar do da TV", intocado=False); falhas and print("janelas:", [l[-150:].strip() for l in adb("logcat", "-d", "-v", "time", "-s", "FGJANELA:I", "FG:I").splitlines()][-24:], flush=True); c.aperta("voltar"); time.sleep(1.5); vale(janelas() == base, "Voltar fecha só ele"); segue("depois do revezamento", intocado=False)
    c.aperta("voltar") if janelas() > base else None

# ---- A TV abre o painel dela sem a tecla passar pelo assistente ----
for i in range(3):
    joga(); sh("input keyevent 83"); time.sleep(4.5); foto(f"{API}-e-sozinho{i}"); f = frente(); print("por conta da TV:", f, janelas(), fatos())
    if f == T and janelas() > base: segue(f"o painel da TV deu lugar ao do launcher ({i + 1})", intocado=False); c.aperta("voltar"); time.sleep(1.5); segue(f"e fechado ({i + 1})", intocado=False)
    else: vale(janelas() == base and f != P, f"sem painel de fábrica, nada muda ({f})")

# ---- A permissão pedida por cima do jogo ----
if API >= 31 and RAPIDO:
    sh(f"pm revoke {P} android.permission.BLUETOOTH_CONNECT; pm revoke {P} android.permission.BLUETOOTH_SCAN"); time.sleep(3); sh(f"am start -W -n {P}/.MainActivity"); time.sleep(4); assistente(True); joga()
    c.aperta(RAPIDO); time.sleep(2.5); c.aperta("ok"); time.sleep(2); foto(f"{API}-f-pede"); c.aperta("ok"); time.sleep(3); f = frente(); foto(f"{API}-f-pergunta"); print("a pergunta:", f, fatos()); vale("permission" in f, f"a pergunta da TV aparece por cima do jogo ({f})"); vale("saiu" not in fatos() and "parou" not in fatos(), f"e o jogo continua atrás {fatos()}")
    t = next((n for n in tela() if re.fullmatch("(?i)allow|permitir", n.get("text") or "")), None)
    if t is not None: a = lado(t); sh(f"input tap {(a[0] + a[2]) // 2} {(a[1] + a[3]) // 2}")
    time.sleep(3); foto(f"{API}-f-depois"); vale("granted=true" in sh(f"dumpsys package {P} | grep 'BLUETOOTH_CONNECT: granted'"), "a permissão foi dada"); segue("depois da permissão", intocado=False); vale(janelas() > base, "e a lista voltou, por cima dele"); c.aperta("voltar")

# ---- Um fone pareado de mentira: o caminho até o Conectar da TV ----
raiz = adb("root"); time.sleep(4); adb("wait-for-device"); CONF = "/data/misc/bluedroid/bt_config.conf"
if sh("id -u").strip() == "0" and sh(f"ls {CONF} 2>/dev/null").strip():
    print(sh(f"head -c 700 {CONF}")); sh("svc bluetooth disable; cmd bluetooth_manager disable"); time.sleep(5)
    fone = "\n[c0:28:8d:01:02:03]\nName = Fone de teste\nDevClass = 2360324\nDevType = 1\nAddrType = 0\nLinkKeyType = 4\nPinLength = 0\nLinkKey = 00112233445566778899aabbccddeeff\nService = 0000110b-0000-1000-8000-00805f9b34fb 0000110e-0000-1000-8000-00805f9b34fb 0000111e-0000-1000-8000-00805f9b34fb\nTimestamp = 1766000000\n"
    pathlib.Path("/tmp/fone").write_text(fone); adb("push", "/tmp/fone", "/data/local/tmp/fone"); sh(f"cat /data/local/tmp/fone >> {CONF}; svc bluetooth enable; cmd bluetooth_manager enable"); time.sleep(9)
    print("pareados:", [l.strip() for l in sh("dumpsys bluetooth_manager").splitlines() if re.search("(?i)bonded|fone|enabled:|state:", l)][:12])
    c = Controle(*([RAPIDO] if RAPIDO else [])); assistente(True); joga(); adb("logcat", "-c"); c.aperta(RAPIDO); time.sleep(2.5); c.aperta("ok"); time.sleep(3); foto(f"{API}-g-lista"); c.aperta("ok"); time.sleep(4); foto(f"{API}-g-tela"); print("na frente:", frente()); time.sleep(5); foto(f"{API}-g-tela2"); time.sleep(12); foto(f"{API}-g-fim"); print("na frente:", frente(), "|", [l[-160:] for l in adb("logcat", "-d", "-s", "FG:*").splitlines()][-8:])
    print("a tela da TV:", textos()[:40])
else: print("sem acesso ao Bluetooth do emulador:", raiz.strip())
fim("jogo")
