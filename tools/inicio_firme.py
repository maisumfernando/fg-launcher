"""O launcher nunca pode perder a tela inicial. Com o arquivo que se entrega, passa por todas as saídas (modo desktop, ferramentas, jogos,
proteção de tela, aplicativos, queda, memória) do jeito de cada TV, e anota quem ficou na frente e o que apareceu no caminho."""
import io, json, os, pathlib, re, subprocess, threading, time, xml.etree.ElementTree as ET
A, P = "com.fglauncher.app", "com.fglauncher.app.v14"; OUT = pathlib.Path("telas"); OUT.mkdir(exist_ok=True)
EN = json.load(open("app/src/main/assets/i18n/en-US.json", encoding="utf-8")); falhas = []; APK = f"app/build/outputs/apk/{'anterior' if os.environ.get('ANTES') else 'completa/saidas'}/app-completa-saidas.apk"
def adb(*a, limite=60): return subprocess.run(["adb", *a], capture_output=True, timeout=limite).stdout.decode("utf-8", "replace")
def sh(c, limite=60): return adb("shell", c, limite=limite)
def foto(n): (OUT / f"{n}.png").write_bytes(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True, timeout=60).stdout)
def frente():
    m = re.search(r"(?:topResumedActivity|ResumedActivity)[=:].*?u0 ([\w.]+)/([\w.]+)", sh("dumpsys activity activities | grep -m2 -E 'ResumedActivity'")); return (m[1], m[2].split(".")[-1]) if m else ("", "")
def pecas():
    for _ in range(5):
        sh("rm -f /sdcard/t.xml; uiautomator dump /sdcard/t.xml"); x = sh("cat /sdcard/t.xml")
        if "<hierarchy" in x: return [((n.get("text") or n.get("content-desc") or "").strip(), [int(v) for v in re.findall(r"\d+", n.get("bounds"))]) for n in ET.fromstring(x[x.index("<hierarchy"):x.index("</hierarchy>") + 12]).iter("node")]
        time.sleep(1)
    return []
def toca(nome, vezes=4):
    alvo = EN.get(nome, nome)
    for v in range(vezes):
        for t, b in pecas():
            if t == alvo and b[2] > b[0] and b[3] > b[1]: sh(f"input tap {(b[0] + b[2]) // 2} {(b[1] + b[3]) // 2}"); return True
        if v: sh("input keyevent 20")
        time.sleep(1)
    print("não achei:", alvo, [t for t, _ in pecas() if t][:40]); return False
# Um controle de mentira: as teclas passam pelo assistente, como as do controle da TV.
class Controle:
    C = {"home": 172, "back": 158, "up": 103, "down": 108, "left": 105, "right": 106, "ok": 353, "menu": 139}
    def __init__(s):
        s.p = subprocess.Popen(["adb", "shell", "uinput", "-"], stdin=subprocess.PIPE, stdout=subprocess.DEVNULL); s.diz({"id": 1, "command": "register", "name": "Controle", "vid": 6353, "pid": 11330, "bus": "bluetooth", "configuration": [{"type": 100, "data": [1]}, {"type": 101, "data": list(s.C.values())}]}); time.sleep(2)
    def diz(s, o): s.p.stdin.write((json.dumps(o) + "\n").encode()); s.p.stdin.flush()
    def __call__(s, *ks, gap=.25):
        for k in ks:
            for v in (1, 0): s.diz({"id": 1, "command": "inject", "events": [1, s.C[k], v, 0, 0, 0]}); time.sleep(.04)
            time.sleep(gap)
SERV = f"{P}/{A}.system.HelperService"
def assistente(liga): sh(f"settings put secure enabled_accessibility_services '{SERV if liga else ''}'; settings put secure accessibility_enabled {1 if liga else 0}"); time.sleep(3)
def vivo(): return "HelperService" in sh("dumpsys accessibility | grep -m1 'Enabled services'") and "HelperService" in sh("dumpsys activity services " + P + " | grep -m1 'HelperService'")
def inicial(): return (sh("cmd package resolve-activity --brief -c android.intent.category.HOME -a android.intent.action.MAIN").strip().splitlines() or ["?"])[-1]
CASAS = re.findall(r"^\s*([\w.]+/[\w.$]+)\s*$", sh("cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.HOME"), re.M)
FABRICA = next((x for x in CASAS if not x.startswith("com.fglauncher") and "tvsettings" not in x and "com.android" not in x and "Fallback" not in x), "")
def casa(liga):
    if liga: sh(f"cmd role add-role-holder android.app.role.HOME {P}"); sh(f"cmd package set-home-activity {P}/{A}.MainActivity")
    else:
        # Tirar o papel do launcher não o devolve à tela de fábrica: é preciso entregá-lo a ela.
        sh(f"cmd role remove-role-holder android.app.role.HOME {P}")
        if FABRICA: sh(f"cmd role add-role-holder android.app.role.HOME {FABRICA.split('/')[0]}; cmd package set-home-activity {FABRICA}")
    time.sleep(2)
def abre(): sh(f"am start -n {P}/{A}.MainActivity"); time.sleep(3)
def segue(nome, segundos=8, certo=(P,), firme=True):
    """Quem passa pela frente. No fim, tem de ser o launcher."""
    v = []; fim = time.time() + segundos
    while time.time() < fim:
        f = frente(); f != ("", "") and (not v or v[-1][0] != f) and v.append((f, round(segundos - (fim - time.time()), 1)))
    ok = bool(v) and v[-1][0][0] in certo; passou = [f[0] for f, _ in v if f[0] not in certo]
    print(("certo: " if ok else "ERRADO: ") + f"{MODO} | {nome}: " + " > ".join(f"{f[0].split('.')[-1]}/{f[1]}@{s}" for f, s in v), flush=True)
    if not ok and firme: falhas.append(f"{MODO} | {nome}"); foto(re.sub(r"\W+", "-", f"{MODO}-{nome}"))
    return ok, passou
def mesa(): 
    abre(); sh(f"am start -n {P}/{A}.desk.DesktopActivity"); time.sleep(6); f = frente(); f[1] == "DesktopActivity" or print("a mesa não abriu:", f)
def abre_tela(classe, *extra): abre(); sh(f"am start -n {P}/{A}.{classe} " + " ".join(extra)); time.sleep(4)
print(sh("getprop ro.build.fingerprint").strip(), "| de fábrica:", sh("cmd package resolve-activity --brief -c android.intent.category.HOME -a android.intent.action.MAIN").strip().splitlines()[-1:])
for c in ("settings put secure immersive_mode_confirmations confirmed", "settings put global hide_error_dialogs 1", "settings put global heads_up_notifications_enabled 0"): sh(c)
adb("root"); time.sleep(3); adb("wait-for-device"); print(adb("install", "-r", "-g", APK, limite=180).strip()[-60:]); sh(f"appops set {P} SYSTEM_ALERT_WINDOW allow; cmd notification allow_listener {P}/{A}.system.NoticeService")
sh(f"am start -W -n {P}/{A}.MainActivity"); time.sleep(8)
for t in ("23", "23", "20 20 23"): sh(f"input keyevent {t}"); time.sleep(3)
DE_FABRICA = sh("settings get secure screensaver_components").strip(); foto("0-casa"); c = Controle(); adb("logcat", "-c"); MODO = "preparo"
# A primeira vez na mesa tem boas-vindas.
mesa(); foto("1-mesa"); toca("Começar"); time.sleep(3); foto("2-mesa"); c("back", "back", gap=.4); segue("primeira volta da mesa", firme=False)
def mata(): sh(f"kill -9 $(pidof {P})")
def mortes(a, h):
    """O launcher morre com a própria tela inicial à mostra: a TV fica com a de fábrica, e quem o traz de volta é o assistente, ao renascer."""
    for nome, faz in (("encerrado ao sair da mesa", lambda: (mesa(), c("back", "back", gap=.4), time.sleep(1.2), mata())), ("encerrado no meio da saída", lambda: (mesa(), c("back", "back", gap=.3), time.sleep(.15), mata())),
                      ("queda na tela inicial", lambda: (abre(), sh(f"am crash {P}"))), ("encerrado na tela inicial", lambda: (abre(), mata())), ("encerrado de novo", lambda: (abre(), mata()))):
        time.sleep(3); faz(); segue(nome, 16, firme=a or h); print("   assistente:", vivo(), flush=True)
    if a and FABRICA:
        # A TV põe a tela dela na frente por conta própria, sem ninguém apertar nada: logo depois da mesa, e mais duas vezes.
        def insiste():
            mesa(); c("back", "back", gap=.4); time.sleep(.3)
            for espera in (1.2, 2.5, .1): sh(f"am start -n {FABRICA}"); time.sleep(espera)
        time.sleep(3); insiste(); segue("a tela de fábrica se põe na frente três vezes", 12)
print("telas iniciais:", CASAS, "| de fábrica:", FABRICA)
def protecao(i, a, h):
    for quem in ("a do launcher", "a de fábrica"):
        # Uma tecla só acorda a TV se ela estiver mesmo dormindo: senão, abriria o aplicativo em foco, e o teste acusaria o launcher.
        abre(); sh(f"settings put secure screensaver_enabled 1; settings put secure screensaver_components {P + '/' + A + '.system.Screensaver' if quem == 'a do launcher' else DE_FABRICA}"); time.sleep(1); sh("am start -n com.android.systemui/.Somnambulator"); time.sleep(3)
        def dorme(): return "mWakefulness=Dreaming" in sh("dumpsys power")
        # Cada Android começa a proteção de um jeito, e alguns só com a TV na tomada e a bateria, que o emulador diz estar em zero, cheia.
        for pede in ("dumpsys battery set ac 1; dumpsys battery set status 2; dumpsys battery set level 100; am start -n com.android.systemui/.Somnambulator", "cmd dreams start-dreaming", "settings put secure screensaver_activate_on_sleep 1; settings put secure sleep_timeout -1; input keyevent 223", 
                     "svc power stayon false; settings put global stay_on_while_plugged_in 0; settings put secure sleep_timeout 600000; input keyevent 224; device_config put attention_manager_service keep_screen_on_enabled false; settings put system screen_off_timeout 10000"):
            if not dorme(): print("   pede a proteção:", pede[-40:], "|", sh(pede).strip()[-120:].replace("\n", " "), flush=True); time.sleep(24 if "timeout 10000" in pede else 3)
        dorme() or print("   sem proteção:", re.findall(r"m(?:Wakefulness|DreamsSupported|DreamsEnabled\w*|IsPowered|PlugType|DreamsActivate\w*|BatteryLevel\w*)=\S+", sh("dumpsys power")), sh("dumpsys dreams | head -30").replace("\n", " ")[:700], flush=True)
        sh("settings put system screen_off_timeout 2147483647; svc power stayon true"); time.sleep(3)
        def sonha(): return "mWakefulness=Dreaming" in sh("dumpsys power")
        if sonha() and quem == "a do launcher":
            # As setas para os lados trocam o vídeo e não acordam a TV.
            time.sleep(14); foto(f"protecao-{i}-1"); r = []
            for seta in ("right", "right", "left"): c(seta, gap=.3); time.sleep(3); r.append(sonha())
            foto(f"protecao-{i}-2"); print(("certo: " if all(r) else "ERRADO: ") + f"{MODO} | setas na proteção de tela: {r}"); all(r) or falhas.append(f"{MODO} | setas na proteção")
        if sonha(): c("ok"); segue(f"proteção de tela, {quem}")
        else: print("   a proteção não entrou:", quem)
MODOS = [("assistente, sem ser a inicial", True, False), ("assistente e inicial", True, True), ("inicial, sem assistente", False, True), ("nem um nem outro", False, False)]
pedido = os.environ.get("MODOS", "")
for i, (MODO, a, h) in enumerate(MODOS):
    if pedido and str(i) not in pedido: continue
    casa(h); assistente(a); abre()
    # Nem toda imagem de TV aceita outra tela inicial, e alguém pode ter religado o assistente: o que se espera do botão Início depende do que está valendo, e não do que se pediu.
    h = h and inicial().startswith(P); a = a or vivo()
    print("==", MODO, "| assistente:", vivo(), "| tela inicial do Android:", inicial(), flush=True)
    if os.environ.get("SO_MORTES"): mortes(a, h); continue
    if os.environ.get("SO_SONHO"): protecao(i, a, h); continue
    mesa(); c("back", "back", gap=.4); segue("mesa, Voltar duas vezes")
    mesa(); c("home"); segue("mesa, Início", certo=(P,) if a or h else (P, "com.google.android.tvlauncher", "com.google.android.apps.tv.launcherx")); 
    mesa(); sh("am start -a android.settings.SETTINGS"); time.sleep(3); sh("input keyevent 4"); time.sleep(2.5); c("back", "back", gap=.4); segue("mesa, aplicativo por cima, Voltar, e sair")
    for _ in range(3): mesa(); c("back", "back", gap=.12); time.sleep(.6)
    segue("mesa três vezes depressa")
    for n, x in (("ui.tools.ToolsActivity", ()), ("ui.tools.ToolsActivity", ("--es", "tool", "2048")), ("ui.FilesActivity", ()), ("ui.CameraActivity", ()), ("ui.ChannelsActivity", ())): abre_tela(n, *x); c("back", gap=1.2); f = frente(); f[1] != "MainActivity" and c("back", gap=1); segue(n.split(".")[-1] + " " + " ".join(x[2:]), 5)
    protecao(i, a, h)
    abre(); sh("input keyevent 223"); time.sleep(4); sh("input keyevent 224"); segue("tela apagada e acesa")
    # O Android encerra o launcher enquanto outro aplicativo está aberto.
    abre(); sh("am start -a android.settings.SETTINGS"); time.sleep(4); sh(f"am kill {P}"); time.sleep(3); print("   processo depois de encerrado:", sh(f"pidof {P}").strip() or "nenhum"); c("back", gap=1); c("back"); segue("encerrado por memória, Voltar", 10, firme=a or h)
    sh("am start -a android.settings.SETTINGS"); time.sleep(4); sh(f"am kill {P}"); time.sleep(2); c("home"); segue("encerrado por memória, Início", 12, firme=a or h)
    # O launcher cai na mesa. Uma vez, e duas seguidas.
    time.sleep(3); mesa(); sh(f"am crash {P}"); segue("queda na mesa", 14, firme=a or h); print("   assistente:", vivo())
    time.sleep(2); mesa(); sh(f"am crash {P}"); segue("segunda queda na mesa", 16, firme=a or h); print("   assistente:", vivo()); foto(f"queda-{i}")
    time.sleep(62); abre(); print("   depois de reaberto, assistente:", vivo()); c("home"); segue("Início depois das quedas", certo=(P,) if a or h else (P, "com.google.android.tvlauncher", "com.google.android.apps.tv.launcherx"))
    mortes(a, h)
    if i == 0: mesa(); sh("am start -a android.settings.SETTINGS"); time.sleep(130); sh("input keyevent 4"); time.sleep(4); foto("mesa-dormida"); c("back", "back", gap=.4); segue("mesa esquecida por dois minutos")
q = [l[:220] for l in adb("logcat", "-d", "-b", "main,system,crash,events").splitlines() if P in l and re.search(r"am_crash|am_proc_died|am_kill|FATAL|has died|Force removing|Force finishing|am_anr|wm_task_removed|Background activity (start|launch) blocked", l)]
print("\n".join(q[-90:])); print("fora do lugar:", len(falhas)); print("\n".join(falhas))
if not falhas: open("/tmp/resultado.txt", "w").write("PUBLICACAO VIVA\n")
