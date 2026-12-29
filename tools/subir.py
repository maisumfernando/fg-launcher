"""A 1.6 que está publicada, já configurada e em uso, recebe esta versão dos dois jeitos que existem: por arquivo, pela tela de instalação
do Android, como quem baixa pelo navegador; e pelo próprio launcher, com uma página de mentira nesta máquina. Depois de cada troca, sem
ninguém mexer em nada, o assistente do controle, as licenças e as configurações têm de estar como antes.

O arquivo do GitHub é assinado aqui com uma chave de teste, a mesma das versões novas, porque a de verdade só existe com o dono.

Com PROXIMA, o que se prova é o futuro: a última de teste recebe a estável, a estável diz que está em dia e, quando sai uma 1.8 de mentira, ela
a encontra, baixa, confere e instala. Quem escreve a página é o mesmo programa que escreve a de verdade, com o docs/atualizacao.json do projeto."""
import hashlib, json, os, pathlib, re, subprocess, time, xml.etree.ElementTree as ET
P = "com.fglauncher.app"; OUT = pathlib.Path("telas"); OUT.mkdir(exist_ok=True); falhas = []; SERV = f"{P}/{P}.system.HelperService"; D = f"/data/data/{P}/files"
def roda(*a, **k): return subprocess.run(a, capture_output=True, text=True, errors="replace", **k)
def adb(*a, limite=150): return roda("adb", *a, timeout=limite).stdout
def sh(c, limite=90):
    # Uma TV emulada sobrecarregada às vezes deixa um comando sem resposta. O que ele devia fazer é conferido depois.
    try: return adb("shell", c, limite=limite)
    except subprocess.TimeoutExpired: print("sem resposta:", c[:90], flush=True); retrato() if "am start" in c else None; return ""
def retrato():
    """O que a TV estava fazendo quando o launcher não abriu: os processos, a linha principal dele e o fim do registro."""
    def le(c, n=60, de="tail"):
        try: r = roda("adb", "shell", c, timeout=20).stdout
        except subprocess.TimeoutExpired: r = "(sem resposta)"
        print(f"  -- {c[:70]}\n" + "\n".join("     " + l[:230] for l in (r.splitlines()[-n:] if de == "tail" else r.splitlines()[:n])), flush=True)
    le(f"ps -A -o PID,STAT,ELAPSED,NAME | grep -E 'fglauncher|dex2oat|profman|zygote|system_server'"); le(f"ls -la {D} /data/data/{P}"); le("dumpsys activity activities | grep -E 'ResumedActivity|Hist|topDisplayFocused|mLastPaused' | head -14")
    le(f"p=$(pidof {P}); [ -n \"$p\" ] && debuggerd -b $p | grep -vE '^$|BuildId.*libc.so' | head -60", 60, "head"); le("logcat -d -v time | grep -vE 'Finsky|Heterodyne|GnssHAL|WifiHal|goldfish' | tail -90", 90)
def foto(n): (OUT / f"{n}.png").write_bytes(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True, timeout=60).stdout)
def vale(ok, o): print(("certo: " if ok else "ERRADO: ") + o, flush=True); ok or falhas.append(o); return ok
API = int(sh("getprop ro.build.version.sdk").strip() or 0)

def tela():
    for _ in range(8):
        sh("rm -f /sdcard/t.xml; uiautomator dump /sdcard/t.xml"); x = sh("cat /sdcard/t.xml")
        if "<hierarchy" in x: return list(ET.fromstring(x[x.index("<hierarchy"):x.index("</hierarchy>") + 12]).iter("node"))
        time.sleep(1.5)
    return []
def acha(regra, vezes=8):
    """O meio do primeiro item da tela cujo texto é este."""
    for _ in range(vezes):
        for n in tela():
            for t in (n.get("text"), n.get("content-desc")):
                if t and re.fullmatch(regra, t.strip(), re.I):
                    a = list(map(int, re.findall(r"\d+", n.get("bounds")))); return (a[0] + a[2]) // 2, (a[1] + a[3]) // 2
        time.sleep(2)
def toca(regra, vezes=8):
    p = acha(regra, vezes)
    if p: sh(f"input tap {p[0]} {p[1]}")
    return p is not None

def imagem_lida():
    """O que está escrito na tela, lido da imagem dela: não mexe em nada na TV. A leitura do próprio Android desliga os assistentes por um instante."""
    b = subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True, timeout=60).stdout
    try:
        from PIL import Image, ImageOps
        import io
        x = Image.open(io.BytesIO(b)).convert("L"); x = ImageOps.autocontrast(ImageOps.invert(x.resize((1920, round(1920 * x.height / x.width))))); x.save("/tmp/lida.png")
        return [l.strip() for l in roda("tesseract", "/tmp/lida.png", "-", "-l", "por", "--psm", "11", timeout=60).stdout.splitlines() if l.strip()]
    except Exception as e: print("a imagem não pôde ser lida:", repr(e)[:200], flush=True); return []
def le(so_imagem=False):
    """Os textos da tela, pelo Android ou, quando ele não deixa, pela imagem."""
    t = [] if so_imagem else [t.strip() for n in tela() for t in (n.get("text"), n.get("content-desc")) if t and t.strip()]
    if not t: t = imagem_lida(); print("   lido da imagem", flush=True)
    return t
# Só o Android 12 em diante instala sem perguntar; antes dele, essa linha não aparece, e a leitura da imagem não vê a letra escura do botão rosa.
JANELA = "Instalar sozinho daqui em diante" if API >= 31 else "Durante a"
def junto(t): return re.sub(r"\W+", "", " ".join(t)).lower()
def tem(t, *frases): return all(junto([f]) in junto(t) for f in frases)

class Controle:
    """Um controle remoto de verdade para o Android: só assim o assistente ouve os botões."""
    MAPA = {"inicio": 172, "voltar": 158, "cima": 103, "baixo": 108, "esq": 105, "dir": 106, "ok": 353, "rapido": 0}
    def __init__(s):
        s.p = subprocess.Popen(["adb", "shell", "uinput", "-"], stdin=subprocess.PIPE, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        s.diz({"id": 1, "command": "register", "name": "Controle", "vid": 6353, "pid": 11330, "bus": "bluetooth", "configuration": [{"type": 100, "data": [1]}, {"type": 101, "data": [172, 158, 103, 108, 105, 106, 353]}]}); time.sleep(2)
    def diz(s, o):
        try: s.p.stdin.write((json.dumps(o) + "\n").encode()); s.p.stdin.flush()
        except OSError: pass
    def aperta(s, *q):
        for k in q:
            if s.p.poll() is not None: sh("input keyevent " + {"inicio": "3", "voltar": "4", "cima": "19", "baixo": "20", "esq": "21", "dir": "22", "ok": "23"}[k])
            else:
                for v in (1, 0): s.diz({"id": 1, "command": "inject", "events": [1, s.MAPA[k], v, 0, 0, 0]}); time.sleep(.05)
            time.sleep(.35)

def frente():
    m = re.search(r"(?:topResumedActivity|mResumedActivity|ResumedActivity)[=:].*?u0 ([\w.]+)/([\w.]+)", sh("dumpsys activity activities | grep -E 'ResumedActivity' | head -2")); return m[1] if m else "?"
def versao(): return (re.search(r"versionCode=(\d+)", sh(f"dumpsys package {P} | grep versionCode")) or [0, "0"])[1]
def assistente():
    d = sh("dumpsys accessibility"); i = d.find("Bound services")
    return {"marcado": "HelperService" in sh("settings get secure enabled_accessibility_services"), "ligado": "label=" in d[i:i + 400] if i >= 0 else bool(re.search(r"services:\{\s*Service\[label=", d)), "restrito": (sh(f"appops get {P} ACCESS_RESTRICTED_SETTINGS").strip().splitlines() or ["?"])[-1][-50:]}
PIL = roda("sh", "-c", "command -v tesseract").returncode == 0
def religou(o, ate=40):
    """O assistente voltou? Se não, a linha do tempo e o que o Android diz dele: sem isso não se sabe se ele caiu ou se a leitura falhou."""
    t0 = time.time(); linha = []
    while time.time() - t0 < ate:
        a = assistente(); linha.append(f"{time.time() - t0:.0f}s {'ligado' if a['ligado'] else 'marcado' if a['marcado'] else 'nada'}")
        if a["ligado"]: return vale(True, f"{o} ({linha[-1]})")
        time.sleep(1)
    print("   a linha do tempo:", ", ".join(linha), flush=True)
    for c_, n in (("dumpsys accessibility | head -40", 40), (f"dumpsys activity services {P} | head -40", 40), ("settings get secure enabled_accessibility_services; settings get secure accessibility_enabled; ps -A -o PID,ETIME,NAME | grep -E 'fglauncher|uiautomator|app_process'", 12)): print(f"  -- {c_[:60]}\n" + "\n".join("     " + l[:260] for l in sh(c_).splitlines()[:n]), flush=True)
    for l in [l for l in adb("logcat", "-d", "-b", "all", "-v", "time").splitlines() if re.search(r"AccessibilityManager|HelperService|I/FG |am_kill.*fglauncher|am_proc.*fglauncher", l)][-40:]: print("    ", l[6:260], flush=True)
    return vale(False, o)
def quedas():
    """As quedas do launcher instalado. No Android 14 da bancada, a fila de avisos se atrasa vários minutos e acorda cópias que a prova já desinstalou: o dono delas é
    mais antigo do que o da cópia atual, e elas caem na hora, sem ninguém para usá-las."""
    maior, velhos = 0, set()
    for pid, dono in re.findall(r"am_proc_start.*?\[\d+,(\d+),(\d+)," + re.escape(P) + ",", adb("logcat", "-d", "-b", "events")):
        if int(dono) < maior: velhos.add(pid)
        maior = max(maior, int(dono))
    todas = [l for l in adb("logcat", "-d").splitlines() if f"Process: {P}" in l]; nossas = [l for l in todas if l.rsplit("PID: ", 1)[-1].strip() not in velhos]
    if len(nossas) < len(todas): print(f"quedas de cópias já desinstaladas, fora da conta: {len(todas) - len(nossas)}", flush=True)
    return nossas
def fila_vazia():
    """Logo depois de ligada, a bancada ainda instala os aplicativos do Google, e o aviso de troca do launcher ficaria atrás de centenas de outros."""
    if API < 33: return
    t = time.time(); r = sh("timeout 170 cmd activity wait-for-broadcast-idle | tail -1", limite=190); print(f"a fila de avisos esvaziou em {time.time() - t:.0f} s", r.strip()[-90:], flush=True)
def espera(o, ate):
    fim = time.time() + ate
    while time.time() < fim:
        if o(): return True
        time.sleep(1)
    return False
def responde():
    """De outro aplicativo, o botão Início leva ao launcher."""
    if c.p.poll() is not None: return None
    sh("am start -a android.settings.SETTINGS"); time.sleep(3); fora = frente(); c.aperta("inicio"); return fora != P and espera(lambda: frente() == P, 8)

# ---- Os arquivos ----
S = sorted(pathlib.Path(os.environ["ANDROID_HOME"], "build-tools").iterdir())[-1]
PROXIMA = os.environ.get("PROXIMA"); AOVIVO = os.environ.get("AOVIVO"); DE, PARA = ("1791", "1890") if AOVIVO else (os.environ.get("DE") or "1790", "1890")
if AOVIVO:
    # Os arquivos oficiais, com a assinatura de verdade: a 1.6, a 1.7.1 e a 1.8 publicadas.
    PASTA = "app/build/outputs/apk/publicas"; NOVAS = {"1791": f"{PASTA}/1791.apk", "1890": f"{PASTA}/1890.apk"}; roda("mkdir", "-p", "/tmp/pagina"); roda("cp", NOVAS[PARA], "/tmp/pagina/nova.apk")
else:
    roda("keytool", "-genkeypair", "-keystore", "/tmp/k.jks", "-storepass", "ensaio", "-keypass", "ensaio", "-alias", "t", "-keyalg", "RSA", "-keysize", "2048", "-validity", "30", "-dname", "CN=ensaio")
    def assina(de, para): roda("cp", de, para); r = roda(str(S / "apksigner"), "sign", "--ks", "/tmp/k.jks", "--ks-pass", "pass:ensaio", "--key-pass", "pass:ensaio", para); assert r.returncode == 0, r.stderr
    NOVAS = {n: f"/tmp/{n}.apk" for n in ((DE, PARA, "1990") if PROXIMA else (DE, PARA))}
    for n, para in NOVAS.items(): assina(f"app/build/outputs/apk/subir/{n}.apk", para)
    # A 1.6 publicada foi baixada uma vez só, ao compilar, e fica guardada: assim os testes não engordam o contador de downloads da página.
    roda("mkdir", "-p", "/tmp/v16"); r = roda("cp", "app/build/outputs/apk/publicas/v1.6.apk", "/tmp/v16/FG-Launcher.apk"); assert PROXIMA or r.returncode == 0, r.stderr
    if PROXIMA: roda("cp", NOVAS[DE], "/tmp/v16/FG-Launcher.apk")
    print("a 1.6 publicada:" if not PROXIMA else "sem a 1.6:", hashlib.sha256(open("/tmp/v16/FG-Launcher.apk", "rb").read()).hexdigest())
    roda("bash", "-c", f"cd /tmp && rm -rf lib && unzip -qo $OLDPWD/app/build/outputs/apk/subir/{DE}.apk 'lib/x86*/*' && zip -q -d v16/FG-Launcher.apk 'lib/*' 'META-INF/*.SF' 'META-INF/*.RSA'; zip -q -0 -r v16/FG-Launcher.apk lib")
    r = roda(str(S / "zipalign"), "-f", "-p", "4", "/tmp/v16/FG-Launcher.apk", "/tmp/v16/pronta.apk"); assert r.returncode == 0, r.stderr
    assina("/tmp/v16/pronta.apk", "/tmp/16.apk")
    for n in ("/tmp/16.apk", *NOVAS.values()): print(n, os.path.getsize(n) // 1000, "kB", roda(str(S / "aapt2"), "dump", "badging", n).stdout.splitlines()[0])
    pathlib.Path("/tmp/pagina").mkdir(exist_ok=True); roda("cp", NOVAS[PARA], "/tmp/pagina/nova.apk")
SHA = hashlib.sha256(open("/tmp/pagina/nova.apk", "rb").read()).hexdigest()
# As novidades de verdade: é nelas que quem ainda está na 1.7 lê que a tela original da TV vai aparecer por um tempo.
NOVO = json.load(open("docs/atualizacao.json"))["versoes"][0]["novidades"]
def pagina(**muda):
    v = {"codigo": 1890, "nome": "1.8", "parte": 100, "minimo": 26, "novidades": NOVO, "arquivos": {"completa": {"url": "http://10.0.2.2:8099/nova.apk", "sha256": SHA, "tamanho": os.path.getsize("/tmp/pagina/nova.apk")}}}; v.update(muda)
    pathlib.Path("/tmp/pagina/versao.json").write_text(json.dumps({"esquema": 1, "versoes": [v]}))
pagina(); servidor = subprocess.Popen(["python3", "-m", "http.server", "8099", "-d", "/tmp/pagina"], stdout=open("/tmp/pagina.log", "w"), stderr=subprocess.STDOUT)

# ---- O aparelho ----
adb("root"); time.sleep(4); adb("wait-for-device"); assert sh("id -u").strip() == "0", "sem acesso à pasta do aplicativo: o teste não vale"
# Nas TVs, a depuração responde também à própria TV, na porta 5555. No emulador é preciso pedir.
if API >= 34: sh("setprop service.adb.tcp.port 5555; setprop ctl.restart adbd"); time.sleep(5); adb("wait-for-device"); print("na porta 5555:", sh("ss -ltn | grep 5555").strip() or "ninguém", flush=True)
for x in ("settings put secure immersive_mode_confirmations confirmed", "settings put global hide_error_dialogs 1", "settings put global heads_up_notifications_enabled 0", "pm disable-user --user 0 com.google.android.gms", "pm disable-user --user 0 com.android.vending", "wm dismiss-keyguard"): sh(x)
c = Controle(); print("Android", API, sh("getprop ro.build.fingerprint").strip(), "| controle", c.p.poll() is None, flush=True)
CONF = {"onboarded": True, "language": "pt-BR", "theme": "acai", "glass": 40, "clock": "STACKED", "hero": "MEDIUM", "clickSound": False, "calmAfter": 0, "helperOn": True, "shortcutsTwo": True, "panelGrid": True, "quietFrom": 22, "quietTo": 7, "pointerSpeed": 160,
    "favorites": ["com.android.settings", "tool:calc", "cam:c1"], "names": {"com.android.settings": "Meus ajustes"}, "hidden": ["com.exemplo.oculto"], "pinHash": "abc123", "shortcuts": ["tools", "sleep"], "shortcutsBelow": ["clean"], "panel": ["volume", "sleep", "mute"],
    "rows": [{"id": "favorites", "kind": "FAVORITES", "title": "Favoritos"}, {"id": "g1", "kind": "GROUP", "title": "Crianças", "apps": ["com.android.settings"]}, {"id": "shortcuts", "kind": "SHORTCUTS", "title": "Atalhos"}, {"id": "cameras", "kind": "CAMERAS", "title": "Câmeras"}],
    "buttons": [{"key": 183, "press": "SHORT", "action": "app:com.android.settings"}, {"key": 0, "press": "SHORT", "action": "last", "scan": 586}], "remotes": [{"key": 0, "scan": 586, "name": "Globoplay"}], "macros": [{"id": "m1", "name": "Noite de filme", "steps": ["warm:40"]}],
    "cameras": [{"id": "c1", "name": "Portão", "brand": "outra", "host": "10.0.2.2", "url": "rtsp://10.0.2.2:8554/nada", "password": "segredo", "dual": True, "lens": "TOP"}], "desk": {"known": True, "bare": True}}
pathlib.Path("/tmp/config.json").write_text(json.dumps(CONF)); adb("push", "/tmp/config.json", "/data/local/tmp/config.json")
def liga(): sh(f"settings put secure enabled_accessibility_services {SERV}; settings put secure accessibility_enabled 1")
ORIGINAL = "com.google.android.apps.nexuslauncher"
CASAS = {"só a do launcher": (f"cmd role add-role-holder android.app.role.HOME {P}", f"pm disable-user --user 0 {ORIGINAL}"),
         "as duas, e a escolhida é a do launcher": (f"pm enable {ORIGINAL}", f"cmd role add-role-holder android.app.role.HOME {P}"),
         "a da TV, com o launcher passando à frente": (f"pm enable {ORIGINAL}", f"cmd role add-role-holder android.app.role.HOME {ORIGINAL}")}
def prepara(apk, protegidos, muda=None, logo=None, casa="só a do launcher"):
    """O launcher instalado e em uso, com a configuração de quem já mexeu em tudo."""
    adb("uninstall", P); r = adb("install", apk); assert "Success" in r, r
    if logo: print(sh(logo).strip(), flush=True)
    sh(f"am start -W -n {P}/.MainActivity"); time.sleep(4); sh(f"am force-stop {P}")
    if muda: pathlib.Path("/tmp/config.json").write_text(json.dumps({**CONF, **muda})); adb("push", "/tmp/config.json", "/data/local/tmp/config.json")
    dono = sh(f"stat -c %u:%g {D}").strip(); sh(f"cp /data/local/tmp/config.json {D}/config.json; rm -f {D}/config.anterior.json; chown {dono} {D}/config.json; restorecon -R {D}; am force-stop com.android.settings")
    # Sem outra tela inicial, o Android reabre o launcher assim que ele para, e ele já teria lido a configuração de antes.
    sh(f"p=$(pidof {P}); [ -n \"$p\" ] && kill -9 $p")
    sh(f"appops set {P} SYSTEM_ALERT_WINDOW allow; appops set {P} ACCESS_RESTRICTED_SETTINGS allow; {'; '.join(CASAS[casa])}; dumpsys deviceidle whitelist +{P}")
    if protegidos: sh(f"pm grant {P} android.permission.WRITE_SECURE_SETTINGS")
    for _ in range(3):
        sh(f"am start -W -n {P}/.MainActivity"); time.sleep(3)
        if '"acai"' in sh(f"cat {D}/config.json"): break
        # No Android 14 emulado, logo depois de desinstalar e instalar de novo, o sistema às vezes põe a tela na fila e não cria o processo: a pasta do launcher nem existe. Abrir outra vez resolve.
        print("a configuração não pegou; de novo", flush=True); sh(f"am force-stop {P}; sleep 2; cp /data/local/tmp/config.json {D}/config.json; rm -f {D}/config.anterior.json; chown $(stat -c %u:%g {D}) {D}/config.json; restorecon -R {D}; p=$(pidof {P}); [ -n \"$p\" ] && kill -9 $p")
    # Sem a configuração, o launcher está na primeira abertura, e aí volta sozinho para a frente cada vez que o assistente liga: o resto do teste não valeria.
    print("com a configuração:", '"acai"' in sh(f"cat {D}/config.json"), flush=True)
    for _ in range(5):
        liga(); time.sleep(3)
        if assistente()["ligado"]: break
    time.sleep(3)
def por_arquivo(apk):
    """Baixado, achado no gerenciador de arquivos e aberto: a tela de instalação é a do Android."""
    gerente = next((p for p in ("com.google.android.documentsui", "com.android.documentsui") if p in sh("pm list packages documentsui")), "com.android.documentsui"); lista = re.findall(r"package:(\S+) uid:(\d+)", sh("pm list packages -U"))
    # Os aplicativos de mídia do Android dividem uma identidade só, e a tela de instalação culpa qualquer um deles: libera todos os que a dividem.
    donos = {u for p, u in lista if p in (gerente, "com.android.providers.media", "com.android.providers.downloads", "com.google.android.providers.media.module")}; [sh(f"appops set {p} REQUEST_INSTALL_PACKAGES allow") for p, u in lista if u in donos]
    sh("rm -f /sdcard/Download/*.apk"); adb("push", apk, "/sdcard/Download/fgnovo.apk"); sh("(am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/fgnovo.apk; content call --uri content://media/ --method scan_volume --arg external_primary) > /dev/null 2>&1 < /dev/null &"); time.sleep(6)
    for como in ("am start -a android.intent.action.VIEW_DOWNLOADS", "am start -a android.intent.action.VIEW -d content://com.android.externalstorage.documents/root/primary -t vnd.android.document/root"):
        sh(como); time.sleep(4); toca("Close app|Wait", 1)
        if toca(r"fgnovo(\.apk)?", 3): break
        if toca("Downloads?", 2) and toca(r"fgnovo(\.apk)?", 3): break
    else:
        foto(f"{API}-sem-arquivo")
        # O gerenciador do Android 8 emulado não mostra a pasta. O arquivo vai direto à mesma tela de instalação do sistema.
        if API >= 29: return False
        sh("settings put secure install_non_market_apps 1"); print("sem o gerenciador:", sh("am start -a android.intent.action.VIEW -t application/vnd.android.package-archive -d file:///sdcard/Download/fgnovo.apk").strip()[-200:], flush=True); time.sleep(4)
    # Quem abre um arquivo solto recebe antes um aviso do Android sobre a origem dele.
    foto(f"{API}-origem"); toca("continue|continuar", 4)
    p = acha("update|install|atualizar|instalar|update anyway", 12)
    # O emulador lento às vezes perde o primeiro toque no arquivo.
    if not p and toca(r"fgnovo(\.apk)?", 3): toca("continue|continuar", 3); p = acha("update|install|atualizar|instalar|update anyway", 20)
    foto(f"{API}-instalador")
    if not p: return False
    # Ler a tela desliga os assistentes por um instante. Só depois de ele voltar é que se aperta.
    espera(lambda: assistente()["ligado"], 12); time.sleep(2); sh(f"input tap {p[0]} {p[1]}"); return True
def confere(nome, codigo, mudou=()):
    vale(versao() == codigo, f"{nome}: a versão é a {codigo} ({versao()})")
    g = json.loads(sh(f"cat {D}/config.json") or "{}"); ruins = [k for k in CONF if k not in mudou and k != "helperOn" and g.get(k) != (CONF[k] + [x for x in ("bt", "tvpicture", "tvsound") if x not in CONF[k]] if k == "panel" else CONF[k])]
    vale(not ruins, f"{nome}: nenhuma configuração mudou {[(k, g.get(k)) for k in ruins][:3]}")
    vale("config-" in sh(f"ls {D}/copias"), f"{nome}: a cópia das configurações está guardada")

def compilado(nome):
    """Como o Android deixou o launcher pronto, e o que ele disse ao receber a lista do que se usa."""
    d = sh("dumpsys package dexopt"); i = d.find(f"[{P}]"); print(f"compilado, {nome}:", " | ".join(x.strip()[-130:] for x in d[i:i + 900].splitlines()[:7]), flush=True)
    for l in [l for l in adb("logcat", "-d", "-v", "time").splitlines() if re.search(r"(?i)profman|installd|dex2oat|DexOpt|DexMetadata|ArtManager|ArtService|receita", l) and re.search(re.escape(P) + "|profman|receita|etadata", l)][-9:]: print("     ", l[6:260], flush=True)
    return " ".join(re.findall(r"status=[\w-]+", d[i:i + 900].split("\n  [")[0])[:1])
def volta(nome, aperta):
    """Do Android 14 em diante, a instalação por arquivo guarda o assistente, e nem os ajustes protegidos o ligam. O launcher vem para a frente e o religa com um OK."""
    veio = espera(lambda: frente() == P, 120)
    if not veio:
        # O aviso da troca vem do Android. Se ele não chegou, a fila dele diz onde parou.
        fila = sh("dumpsys activity broadcasts"); print("a fila de avisos do Android:", flush=True)
        for l in [l.strip() for l in fila.splitlines() if re.search(r"PACKAGE_REPLACED|PACKAGE_ADDED|MEDIA_SCANNER|fglauncher|(?i:blocked|deferred|dispatch(ing|ed))", l)][:40]: print("     ", l[:240], flush=True)
        for l in [l for l in adb("logcat", "-d", "-v", "time").splitlines() if re.search(r"fglauncher|UpgradeReceiver|BroadcastQueue|ANR in|Background activity", l)][-25:]: print("     ", l[6:260], flush=True)
    vale(veio, "sem o assistente, o launcher veio sozinho para a frente"); time.sleep(9); vale(acha("Religar o assistente", 5) is not None, "ele explica e oferece religar"); foto(f"{nome}-guardado")
    print("a depuração da TV:", sh("ss -ltn 2>/dev/null | grep 5555; getprop service.adb.tcp.port; settings get global adb_enabled").split(), assistente(), flush=True)
    aperta(); vale(espera(lambda: assistente()["ligado"], 60), f"com um OK, o assistente voltou: {assistente()}"); foto(f"{nome}-religado")

# ---- A capa trocada de um aplicativo, que na 1.6 sumia ao reiniciar ----
def imagem(w, h, cor):
    import struct, zlib
    def parte(n, d): return struct.pack(">I", len(d)) + n + d + struct.pack(">I", zlib.crc32(n + d))
    return b"\x89PNG\r\n\x1a\n" + parte(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0)) + parte(b"IDAT", zlib.compress((b"\0" + bytes(cor) * w) * h)) + parte(b"IEND", b"")
def verdes():
    """Quantos pontos da tela têm a cor da capa, contados de quatro em quatro."""
    b = subprocess.run(["adb", "exec-out", "screencap"], capture_output=True, timeout=60).stdout; w, h = int.from_bytes(b[:4], "little"), int.from_bytes(b[4:8], "little"); b = b[len(b) - w * h * 4:]
    return sum(1 for i in range(0, len(b), 16) if b[i] < 50 and b[i + 1] > 200 and b[i + 2] < 50)
def ve(o, quer=True):
    n = [0]
    def olha(): n[0] = verdes(); return (n[0] > 1500) == quer
    bom = espera(olha, 40); vale(bom, f"{o} ({n[0]} pontos)"); return bom
def abre(): sh(f"am start -W -n {P}/.MainActivity"); time.sleep(7)
def morre(): sh(f"kill -9 $(pidof {P})"); time.sleep(2); abre()
if os.environ.get("CAPA"):
    FOTO = f"{D}/minhas-fotos/image.png"; APPS = "com.android.settings"
    print("== a capa trocada: a 1.6 publicada", flush=True); prepara("/tmp/16.apk", False, {"covers": {APPS: FOTO.replace("/data/data/", "/data/user/0/")}}); pathlib.Path("/tmp/capa.png").write_bytes(imagem(1600, 900, (0, 230, 0))); adb("push", "/tmp/capa.png", "/data/local/tmp/capa.png")
    def poe(): sh(f"mkdir -p {D}/minhas-fotos; cp /data/local/tmp/capa.png {FOTO}; chown -R $(stat -c %u:%g {D}) {D}/minhas-fotos; restorecon -R {D}/minhas-fotos")
    poe(); morre(); ve("na 1.6, a capa escolhida aparece"); foto("capa-1.6")
    sh(f"rm {FOTO}"); abre(); print("sem a foto, antes de reiniciar:", verdes(), flush=True); morre(); ve("o defeito relatado, repetido: na 1.6, sem a foto, a capa some ao reiniciar", False); foto("capa-1.6-sumiu")
    print("== a mesma capa, com a foto ainda na TV, na versão nova", flush=True); poe(); morre(); ve("de novo com a foto"); r = adb("install", "-r", NOVAS["1890"]); vale("Success" in r and versao() == "1890", "a versão nova entrou por cima"); abre()
    def capas(): return json.loads(sh(f"cat {D}/config.json") or "{}").get("covers", {})
    vale(espera(lambda: "/capas/" in capas().get(APPS, ""), 40), f"a capa ganhou uma cópia só dela: {capas()}"); ve("e continua na tela"); foto("capa-1.8")
    sh(f"rm {FOTO}"); morre(); ve("sem a foto, a capa fica com o launcher aberto de novo")
    print("== desligando e ligando a TV", flush=True); adb("reboot"); time.sleep(15); adb("wait-for-device", limite=300); vale(espera(lambda: sh("getprop sys.boot_completed").strip() == "1", 240), "a TV ligou"); time.sleep(25); adb("root"); time.sleep(4); adb("wait-for-device"); sh("wm dismiss-keyguard; settings put global hide_error_dialogs 1"); print("na frente:", frente(), flush=True); abre()
    ve("depois de desligar e ligar a TV, a capa está lá"); foto("capa-1.8-ligou"); vale("/capas/" in capas().get(APPS, ""), f"e o ajuste também: {capas()}")
    print("capa:", len(falhas), "falhas", falhas, flush=True)
    if not falhas: open("/tmp/resultado.txt", "w").write("PUBLICACAO VIVA\n")
    raise SystemExit(0)

SO = os.environ.get("SO")
if not SO:
    # ---- 1. Por arquivo, com tudo liberado ----
    print("== por arquivo, com as licenças de quem liberou tudo", flush=True); fila_vazia(); prepara("/tmp/16.apk", True); fila_vazia(); a0 = assistente(); r0 = responde(); print("na 1.6:", a0, "responde", r0, flush=True); vale(a0["ligado"], "na 1.6, o assistente está ligado"); foto(f"{API}-a-1.6")
    if vale(por_arquivo(NOVAS["1890"]), "a tela de instalação do Android abriu"):
        vale(espera(lambda: versao() == "1890", 90), "instalou"); time.sleep(2); logo = assistente(); print("logo depois:", logo, flush=True); foto(f"{API}-a-logo")
        volta(f"{API}-a", lambda: c.aperta("ok")) if API >= 34 else vale(espera(lambda: assistente()["ligado"], 40), f"sem abrir nada, o assistente voltou: {assistente()}"); r = responde(); vale(r is not False, f"o botão Início leva ao launcher: {r}")
        sh(f"am start -W -n {P}/.MainActivity"); time.sleep(8); foto(f"{API}-a-1.8"); print("com o launcher aberto:", assistente(), flush=True); confere("por arquivo", "1890"); compilado("por arquivo, com tudo liberado")

    # ---- 2. Por arquivo, sem a licença dos ajustes protegidos ----
    print("== por arquivo, sem os ajustes protegidos", flush=True); prepara("/tmp/16.apk", False); print("na 1.6:", assistente(), flush=True)
    if vale(por_arquivo(NOVAS["1890"]), "a tela de instalação do Android abriu (2)"):
        vale(espera(lambda: versao() == "1890", 90), "instalou (2)"); time.sleep(12); a = assistente(); print("depois:", a, flush=True); sh(f"am start -W -n {P}/.MainActivity"); time.sleep(14); foto(f"{API}-b-1.8"); pede = acha("Falta ligar o assistente do controle|A TV desligou o assistente de novo", 3) is not None
        # Do Android 14 em diante, uma instalação por arquivo desmarca o assistente de quem não liberou a depuração. O launcher não tem como impedir: ele avisa e oferece ligar.
        vale(a["marcado"] or (API >= 34 and pede), f"a troca por arquivo não desmarca o assistente, ou o launcher oferece ligar de novo (oferece: {pede})"); print("com o launcher aberto:", assistente(), flush=True); confere("sem os protegidos", "1890")

# ---- 3. Pelo próprio launcher, com a pessoa apertando OK ----
def estado(quando):
    """Quem tem o foco e o que o Android fez com as teclas: diz se uma tecla perdida é do launcher ou do aparelho emulado."""
    print(f"-- {quando}:", " | ".join(x.strip() for x in sh("dumpsys window | grep -E 'mCurrentFocus|mFocusedApp' | head -4").splitlines()), "| controle", c.p.poll() is None, flush=True)
    print("   janela que recebe:", " ".join(sh("dumpsys input | sed -n '/FocusedWindows/,/TouchStates/p' | head -6").split())[:400])
    for l in [l for l in adb("logcat", "-d", "-b", "all", "-v", "time").splitlines() if re.search(r"(?i)InputDispatcher|ANR in|Dropp|not responding|Skipped \d+ frames|Slow (?:main|dispatch|delivery)", l)][-18:]: print("    ", l[6:230], flush=True)

CRONO = """i=0; while [ $i -lt 170 ]; do i=$((i+1)); echo "$(date +%s%N | cut -c1-13) pid=$(pidof com.fglauncher.app | tr ' ' ,) $(pm list packages --show-versioncode com.fglauncher.app | head -1 | sed 's/.*versionCode://') tela=$(screencap -p | wc -c) $(dumpsys window | grep -m1 mCurrentFocus | sed 's/.* //; s/}//')"; sleep 0.2; done > /data/local/tmp/crono.txt"""
def cronometro():
    """Anota, da própria TV, quem está vivo e o que há na tela durante a troca."""
    pathlib.Path("/tmp/crono.sh").write_text(CRONO); adb("push", "/tmp/crono.sh", "/data/local/tmp/crono.sh"); sh("pkill -f '[c]rono.sh'"); sh("rm -f /data/local/tmp/crono.txt; setsid nohup sh /data/local/tmp/crono.sh > /dev/null 2>&1 < /dev/null &")
def demora(nome):
    """Quanto tempo a TV fica sem o launcher na tela, da última imagem dele à primeira da versão nova. Uma tela preta pesa quase nada em PNG."""
    q = []
    for l in sh("pkill -f '[c]rono.sh'; cat /data/local/tmp/crono.txt").splitlines():
        m = re.match(r"(\d+) pid=([\d,]*) (\d*) tela=(\d+) ?(.*)", l)
        if m: q.append((int(m[1]), m[2], m[3], int(m[4]), m[5]))
    if not q: print("   sem medida"); return
    nova = next((x[0] for x in q if x[2] == PARA), None); viva = next((x[0] for x in q if x[2] == PARA and x[1]), None); cheia = max(x[3] for x in q); volta = next((x[0] for x in q if nova and x[0] >= nova and x[3] > cheia * .35 and P in x[4]), None)
    saiu = max((x[0] for x in q if nova and x[0] <= (volta or nova) and x[2] != PARA and x[3] > cheia * .35 and P in x[4]), default=None); dif = lambda a, b: "?" if a is None or b is None else f"{(b - a) / 1000:.1f} s"
    print(f"   {nome}: da última imagem à versão nova {dif(saiu, nova)}, até o processo novo {dif(nova, viva)}, até a tela dele {dif(nova, volta)}; sem o launcher na tela {dif(saiu, volta)}", flush=True); antes = None
    for x in q:
        if x[1:3] + (x[3] > cheia * .35, x[4]) != antes and nova and x[0] > nova - 12_000: antes = x[1:3] + (x[3] > cheia * .35, x[4]); print("     ", f"{(x[0] - nova) / 1000:+.1f}", x[1] or "sem processo", x[2], x[3], x[4][-60:])
    for l in [l for l in adb("logcat", "-d", "-b", "events,system,main", "-v", "time").splitlines() if re.search(r"am_proc_start|am_proc_died|am_kill|am_proc_bound|Start proc|frozen|Background start|broadcast.*(?:timeout|slow)|a versão mudou|respondeu", l) and P in l or "a versão mudou" in l][-14:]: print("       ", l[6:210], flush=True)

def dentro(nome, volta_de="o launcher voltou sozinho para a tela", casa="só a do launcher"):
    pedidos = lambda: open("/tmp/pagina.log").read().count("GET /versao.json"); n = pedidos(); prepara(NOVAS[DE], True, casa=casa); sh(f"appops set {P} REQUEST_INSTALL_PACKAGES allow")
    vale(espera(lambda: pedidos() > n, 60), "o launcher perguntou à página"); time.sleep(4)
    for vez in range(3):
        c.aperta("cima"); c.aperta(*["esq"] * 9); time.sleep(1); foto(f"{nome}-aviso"); c.aperta("ok"); time.sleep(4); foto(f"{nome}-janela")
        if not PIL or tem(t := le(True), JANELA): break
        print(f"   {nome}: a tecla se perdeu, e outra coisa abriu ({vez + 1}): {frente()} {[x for x in t if len(x) > 3][:24]}", flush=True); sh(f"am force-stop com.android.settings; am force-stop {P}; am start -W -n {P}/.MainActivity"); time.sleep(12)
    if PIL:
        t = le(True); vale(tem(t, "Durante a instala") or tem(t, "Durante a atualiza"), f"antes do OK, avisa que a tela original da TV aparece por um tempo {[x for x in t if len(x) < 120][-8:]}")
        if DE == "1703": vale(tem(t, "de teste da 1.7"), "e a de teste diz por que a final é oferecida")
    antes = versao(); cronometro(); c.aperta("ok"); time.sleep(4); foto(f"{nome}-baixando")
    if API < 31: vale(toca("update|install|atualizar|instalar", 12), "o Android pede um OK"); foto(f"{nome}-pergunta")
    if not vale(espera(lambda: versao() == PARA, 90), f"passou da {antes} para a {versao()}, {'sem perguntar nada' if API >= 31 else 'com um OK'}"): estado("não atualizou"); foto(f"{nome}-parado")
    if not vale(espera(lambda: frente() == P, 25), f"{volta_de} ({frente()})"): estado("não voltou")
    time.sleep(4); foto(f"{nome}-depois"); time.sleep(16); demora(nome); foto(f"{nome}-pronto"); return versao() == PARA

def sem_aviso(nome):
    """O recado do Android sobre a troca nunca chega, como o caso extremo de uma TV lenta, em que o assistente acorda o launcher antes dele."""
    print("== sem o aviso do Android", flush=True); pagina(); prepara(NOVAS[DE], True, {"updates": "AUTO"}, f"pm disable {P}/.system.UpgradeReceiver"); sh(f"appops set {P} REQUEST_INSTALL_PACKAGES allow"); cronometro()
    vale(espera(lambda: versao() == "1890", 280), f"sem o aviso, atualizou ({versao()})"); vale("UpgradeReceiver" in sh(f"dumpsys package {P} | grep -A3 disabledComponents:"), "o aviso estava mesmo desligado")
    vale(espera(lambda: frente() == P, 40), f"mesmo assim, o launcher voltou para a tela ({frente()})"); vale(espera(lambda: assistente()["ligado"], 40), f"com o assistente: {assistente()}"); time.sleep(6); demora(nome); foto(nome)

RESPOSTAS = ("Você já tem a versão mais nova", "Instalar sozinho daqui em diante", "Tentar de novo", "internet está boa")
def verifica(nome):
    """Ajustes, Atualizações, Verificar atualizações: o caminho de quem quer saber se há versão nova. Vai só com as teclas, como uma pessoa. Uma TV
    emulada lenta perde teclas: se outra coisa abriu, volta ao começo. Só o caminho se repete; a resposta, uma vez aberta, vale como veio."""
    for vez in range(3):
        sh(f"am force-stop {P}; am start -W -n {P}/.MainActivity"); time.sleep(11); c.aperta("cima"); c.aperta(*["dir"] * 10); c.aperta("esq", "ok"); time.sleep(5)
        # A lista dos ajustes acaba em Sobre e apoiar; antes dele, de baixo para cima, vêm Avançado, Sistema e Atualizações. À direita, o foco cai na linha mais próxima, que é a última.
        c.aperta(*["baixo"] * 30); time.sleep(1); c.aperta("cima", "cima", "cima"); time.sleep(1.5); c.aperta("dir"); time.sleep(1); c.aperta("cima", "cima", "cima", "cima"); time.sleep(1); foto(f"{API}-{nome}-ajustes"); c.aperta("ok"); time.sleep(7); t = le(); foto(f"{API}-{nome}")
        print("   na tela:", [x for x in t if len(x) < 90][-14:], flush=True)
        if any(tem(t, r) for r in RESPOSTAS): break
        print(f"   {nome}: o caminho até Verificar se perdeu ({vez + 1})", flush=True)
    vale(any(tem(t, r) for r in RESPOSTAS), f"{nome}: Verificar atualizações respondeu"); return t
def em_dia(t, v): return tem(t, "Você já tem a versão mais nova", f"Esta é a versão {v}") and not tem(t, "Atualizar agora")
def oferece(t, v): return tem(t, f"FG Launcher {v}", "Instalar sozinho daqui em diante")

if AOVIVO:
    # Depois de publicar, tudo de verdade: a página que está no ar, o GitHub e os arquivos oficiais. É o que cada pessoa vai viver.
    # No arquivo oficial o termo aparece sem ninguém pedir: aqui ele é lido e aceito, como a pessoa faz.
    def aceita(nome):
        t = le(True); foto(f"{nome}-termo"); vale(tem(t, "Termo de uso e isen") and tem(t, "Li e aceito", "o aceito"), f"{nome}: a primeira tela é a do termo {[x for x in t if len(x) > 3][:4]}")
        c.aperta(*["baixo"] * 24); time.sleep(1); c.aperta("ok"); time.sleep(6); t = le(True); vale(not tem(t, "Termo de uso e isen"), f"{nome}: aceito, o termo sai da frente"); foto(f"{nome}-depois")
    servidor.kill(); print("== a 1.6 oficial recebe a 1.8 oficial, instalada à mão", flush=True); prepara(f"{PASTA}/v1.6.apk", True); vale(assistente()["ligado"], "na 1.6, o assistente está ligado"); r = adb("install", "-r", NOVAS["1890"]); vale("Success" in r, f"a 1.8 instalou por cima ({r.strip()[-80:]})")
    vale(espera(lambda: assistente()["ligado"], 60), "o assistente continua"); sh(f"am start -W -n {P}/.MainActivity"); time.sleep(10); foto(f"{API}-v1"); aceita(f"{API}-v1"); confere("a 1.8 oficial sobre a 1.6", "1890"); t = verifica("v2-em-dia"); vale(em_dia(t, "1.8"), "com a página no ar, a resposta é que está em dia")
    print("== a 1.7.1 publicada acha a 1.8 na página de verdade", flush=True); prepara(NOVAS["1791"], True); sh(f"appops set {P} REQUEST_INSTALL_PACKAGES allow"); t = verifica("v3-achou"); vale(oferece(t, "1.8"), "a página oferece a 1.8"); espera(lambda: assistente()["ligado"], 20); time.sleep(2); c.aperta("ok")
    vale(espera(lambda: versao() == "1890", 180), f"baixou do GitHub, conferiu e instalou ({versao()})"); vale(espera(lambda: frente() == P, 40), "e voltou para o launcher"); time.sleep(6); foto(f"{API}-v4-pronto"); aceita(f"{API}-v4"); confere("pela página de verdade", "1890"); religou("com o assistente ligado")
    q = quedas(); vale(not q, f"sem queda {q[:3]}"); print("\n".join(l for l in adb("logcat", "-d", "-s", "FG:*").splitlines()[-30:])); print("ao vivo:", len(falhas), "falhas", falhas)
    if not falhas: open("/tmp/resultado.txt", "w").write("PUBLICACAO VIVA\n")
    raise SystemExit(0)

if PROXIMA:
    TODAS = [json.loads(pathlib.Path("docs/atualizacao.json").read_text(encoding="utf-8"))["versoes"][0], {"codigo": 1990, "nome": "1.9", "parte": 100, "novidades": {"pt-BR": ["Uma versão de mentira, só para provar o caminho das próximas."], "en-US": ["A pretend version, only to prove the way for the next ones."]}}]
    assert (TODAS[0]["codigo"], TODAS[0]["nome"]) == (1890, "1.8"), "a lista do projeto traz a 1.8 estável"
    def no_ar(quantas, **muda):
        """A página de verdade, em miniatura: o que o GitHub responderia sobre as versões passa pelo programa que monta o site."""
        saem = [dict(TODAS[0]), {**TODAS[1], **muda}][:quantas]; f = pathlib.Path("/tmp/fonte"); roda("mkdir", "-p", str(f / "docs"), str(f / "tools/site")); roda("cp", "tools/site/numeros.py", str(f / "tools/site/")); (f / "docs/atualizacao.json").write_text(json.dumps({"versoes": saem}), encoding="utf-8"); lista = []
        for v in saem:
            d = pathlib.Path(f"/tmp/pagina/v{v['nome']}"); d.mkdir(parents=True, exist_ok=True); roda("cp", NOVAS[str(v["codigo"])], str(d / "FG-Launcher-atualizacao.apk")); roda("cp", NOVAS[str(v["codigo"])], str(d / "FG-Launcher-Leve-atualizacao.apk"))
            lista.append({"tag_name": f"v{v['nome']}", "draft": False, "published_at": "2026-12-28T12:00:00Z", "assets": [{"name": a.name, "download_count": 5, "digest": "sha256:" + hashlib.sha256(a.read_bytes()).hexdigest(), "size": a.stat().st_size, "browser_download_url": f"http://10.0.2.2:8099/v{v['nome']}/{a.name}"} for a in sorted(d.glob("*.apk"))]})
        pathlib.Path("/tmp/versoes.json").write_text(json.dumps(lista)); r = roda("python3", str(f / "tools/site/numeros.py"), "/tmp/pagina", env={**os.environ, "FG_VERSOES": "/tmp/versoes.json", "FG_SITE": "http://127.0.0.1:9/"}); assert r.returncode == 0, r.stderr; print("no ar:", r.stdout.strip(), flush=True)
    print("== a 1.7 publicada recebe a 1.8, com a lista de verdade", flush=True); no_ar(1); dentro(f"{API}-p1"); confere("a 1.8", "1890"); religou("com o assistente ligado")
    print("== com a 1.8 no ar, verificar diz que está em dia", flush=True); t = verifica("p2-em-dia"); vale(em_dia(t, "1.8"), "a resposta é que esta é a mais nova, e nada é oferecido"); c.aperta("ok"); time.sleep(1)
    print("== a 1.9 saiu, mas ainda não chegou a vez desta TV", flush=True); no_ar(2, parte=0); sh(f"am force-stop {P}; am start -W -n {P}/.MainActivity"); time.sleep(16); foto(f"{API}-p3-sem-vez"); c.aperta("cima"); c.aperta(*["esq"] * 9); c.aperta("ok"); time.sleep(3); t = le(); foto(f"{API}-p3-primeiro-botao"); vale(tem(t, "Buscar") and not tem(t, "FG Launcher 1.9"), f"sem a vez dela, o primeiro botão do alto é a busca, e não o da versão nova ({t[:6]})")
    t = verifica("p3-pediu"); vale(oferece(t, "1.9"), "quem pede para verificar recebe na hora")
    print("== a 1.9 chegou a todos", flush=True); no_ar(2); DE, PARA = "1890", "1990"; dentro(f"{API}-p4"); confere("a próxima", "1990"); religou("com o assistente ligado"); r = responde(); vale(r is not False, f"o botão Início leva ao launcher: {r}")
    t = verifica("p5-em-dia"); vale(em_dia(t, "1.9"), "e, já na 1.9, volta a estar em dia")
    print("== um arquivo trocado no caminho", flush=True); v = json.loads(pathlib.Path("/tmp/pagina/versao.json").read_text()); v["versoes"][-1]["arquivos"]["completa"]["sha256"] = "0" * 64; pathlib.Path("/tmp/pagina/versao.json").write_text(json.dumps(v)); prepara(NOVAS["1890"], True); sh(f"appops set {P} REQUEST_INSTALL_PACKAGES allow"); time.sleep(16)
    c.aperta("cima"); c.aperta(*["esq"] * 9); c.aperta("ok"); time.sleep(3); c.aperta("ok"); time.sleep(16); foto(f"{API}-p6-recusado"); vale(versao() == "1890", "com a impressão digital errada, nada é instalado")
    q = quedas(); vale(not q, f"sem queda {q[:3]}"); print("\n".join(l for l in adb("logcat", "-d", "-s", "FG:*").splitlines()[-30:])); print("próxima:", len(falhas), "falhas", falhas)
    if not falhas: open("/tmp/resultado.txt", "w").write("PUBLICACAO VIVA\n")
    servidor.kill(); raise SystemExit(0)

if os.environ.get("ACORDA"):
    # O launcher nasce muitas vezes seguidas, com a TV ocupada, e a primeira tecla tem de valer.
    print("== as teclas de quem acabou de abrir", flush=True); pagina(versoes=[]); prepara(NOVAS[DE], True); perdidas = refeitas = 0
    for i in range(14):
        adb("logcat", "-c"); sh(f"am force-stop {P}; am start -n {P}/.MainActivity" if i % 2 else f"kill -9 $(pidof {P})"); time.sleep(1 if i % 2 else 2); sh(f"am start -n {P}/.MainActivity"); time.sleep(6.5); refeitas += "está sem as teclas" in adb("logcat", "-d", "-s", "FG:*")
        c.aperta("dir"); time.sleep(.8); r = adb("logcat", "-d"); caiu = "Dropping event (no window focus)" in r; perdidas += caiu; print(f"   {i + 1}: {'a tecla se perdeu' if caiu else 'a tecla valeu'}, {r.count('está sem as teclas')} pedidos de novo, na frente {frente()}", flush=True)
    vale(perdidas == 0, f"nenhuma tecla perdida em 14 aberturas ({perdidas}; em {refeitas} o Android tinha esquecido o foco)"); foto(f"{API}-acorda"); print("acorda:", len(falhas), "falhas", falhas)
    if not falhas: open("/tmp/resultado.txt", "w").write("PUBLICACAO VIVA\n")
    servidor.kill(); raise SystemExit(0)

if os.environ.get("ACORDATROCA"):
    # A troca por dentro, seis vezes, olhando o assistente segundo a segundo por quase um minuto: ele volta sempre, e fica?
    for i in range(6):
        print(f"== troca {i + 1}", flush=True); adb("logcat", "-c"); pagina(); prepara(NOVAS[DE], True); sh(f"appops set {P} REQUEST_INSTALL_PACKAGES allow"); time.sleep(14)
        for vez in range(3):
            c.aperta("cima"); c.aperta(*["esq"] * 9); time.sleep(1); c.aperta("ok"); time.sleep(4)
            if tem(le(True), JANELA): break
            print("   a tecla se perdeu", flush=True); sh(f"am force-stop com.android.settings; am force-stop {P}; am start -W -n {P}/.MainActivity"); time.sleep(12)
        c.aperta("ok"); vale(espera(lambda: versao() == "1890", 90), f"{i + 1}: trocou ({versao()})"); t0 = time.time(); linha = []
        while time.time() - t0 < 50: a = assistente(); linha.append((round(time.time() - t0), a["ligado"], a["marcado"])); time.sleep(1)
        print("   ligado:", "".join("#" if x[1] else "m" if x[2] else "." for x in linha), f"({len(linha)} leituras em 50 s)", flush=True); foto(f"{API}-troca-{i + 1}"); religou(f"{i + 1}: o assistente voltou e ficou", 5)
    q = quedas(); vale(not q, f"sem queda {q[:3]}"); print("acordatroca:", len(falhas), "falhas", falhas)
    if not falhas: open("/tmp/resultado.txt", "w").write("PUBLICACAO VIVA\n")
    servidor.kill(); raise SystemExit(0)

if os.environ.get("TERMO"):
    # Quem tem a 1.7 recebe esta pela própria TV, no botão, por arquivo e sozinha: a primeira coisa que vê é o termo, uma vez só, e nada do que configurou se perde.
    sh("settings put global fg_termo 1"); termo = lambda t: tem(t, "Termo de uso e isen") and tem(t, "Li e aceito", "o aceito")
    def le_termo(nome, codigo="1890"):
        t = le(True); foto(f"{nome}-termo"); vale(termo(t), f"{nome}: a primeira tela da versão nova é a do termo {[x for x in t if len(x) > 3][:4]}"); vale(tem(t, "continua como estava"), f"{nome}: e diz que nada se perdeu")
        c.aperta(*["baixo"] * 24); time.sleep(1); foto(f"{nome}-fim"); c.aperta("ok"); time.sleep(6); t = le(True); foto(f"{nome}-aceito"); vale(not tem(t, "o aceito"), f"{nome}: aceito, ele sai"); confere(nome, codigo); return t
    print("== no botão da 1.7", flush=True); dentro(f"{API}-t1"); t = le_termo("no botão"); vale(tem(t, "Meus ajustes"), f"no botão: a tela inicial é a da pessoa {[x for x in t if len(x) > 3][:8]}"); vale(espera(lambda: assistente()["ligado"], 40), f"no botão: o assistente continua {assistente()}"); r = responde(); vale(r is not False, f"no botão: o Início leva ao launcher {r}")
    sh(f"kill -9 $(pidof {P})"); time.sleep(3); sh(f"am start -W -n {P}/.MainActivity"); time.sleep(8); t = le(True); vale(not termo(t) and tem(t, "Meus ajustes"), "no botão: aberto de novo, o termo não volta")
    print("== por arquivo", flush=True); pagina(versoes=[]); prepara(NOVAS[DE], True)
    if vale(por_arquivo(NOVAS["1890"]), "por arquivo: a tela de instalação do Android abriu"):
        vale(espera(lambda: versao() == "1890", 90), "por arquivo: instalou")
        if not espera(lambda: frente() == P, 45): print("   o launcher não veio sozinho:", frente(), flush=True); sh(f"am start -W -n {P}/.MainActivity")
        time.sleep(8); t = le_termo("por arquivo")
        # Do Android 14 em diante, a instalação por arquivo guarda o assistente. O launcher tem isso a dizer, e só diz depois do termo.
        if API >= 34: vale(acha("Religar o assistente", 12) is not None, "por arquivo: depois do termo, oferece religar o assistente"); foto(f"{API}-t2-religar")
    if API >= 31:
        print("== sozinha, com a TV apagada", flush=True); pagina(); prepara(NOVAS[DE], True, {"updates": "AUTO"}); sh(f"appops set {P} REQUEST_INSTALL_PACKAGES allow; appops set {P} GET_USAGE_STATS allow"); sh(f"am start -W -n {P}/.MainActivity"); time.sleep(4); print("   na tela, antes de apagar:", frente(), flush=True); sh("input keyevent 223")
        vale(espera(lambda: versao() == "1890", 240), f"sozinha: atualizou com a TV apagada ({versao()})"); time.sleep(25); vale("mWakefulness=Awake" not in sh("dumpsys power | grep mWakefulness="), "sozinha: a TV continua apagada"); sh("input keyevent 224"); time.sleep(3); sh("wm dismiss-keyguard"); time.sleep(9)
        vale(frente() == P, f"sozinha: ao ligar a TV, o launcher está lá ({frente()})"); le_termo("sozinha")
    sh("settings delete global fg_termo"); q = quedas(); vale(not q, f"sem queda {q[:3]}"); print("\n".join(l for l in adb("logcat", "-d", "-s", "FG:*").splitlines()[-30:])); print("subirtermo:", len(falhas), "falhas", falhas)
    if not falhas: open("/tmp/resultado.txt", "w").write("PUBLICACAO VIVA\n")
    servidor.kill(); raise SystemExit(0)

if os.environ.get("DENTRO"):
    # Só a atualização por dentro, várias vezes seguidas: é onde uma corrida entre o Android e o launcher aparece.
    for i, casa in enumerate(reversed(CASAS)): print(f"== pelo próprio launcher; tela inicial: {casa}", flush=True); dentro(f"{API}-c{i + 1}", casa=casa)
    sem_aviso(f"{API}-sem-aviso"); print("\n".join(l for l in adb("logcat", "-d", "-s", "FG:*").splitlines()[-40:])); print("subir por dentro:", len(falhas), "falhas", falhas)
    if not falhas: open("/tmp/resultado.txt", "w").write("PUBLICACAO VIVA\n")
    servidor.kill(); raise SystemExit(0)

print("== pelo próprio launcher", flush=True); dentro(f"{API}-c"); print("\n".join(open("/tmp/pagina.log").read().strip().splitlines()[-3:]), flush=True)
vale(espera(lambda: assistente()["ligado"], 40), f"o assistente continua: {assistente()}"); r = responde(); vale(r is not False, f"o botão Início leva ao launcher (3): {r}"); confere("pelo launcher", "1890"); como = compilado("pelo launcher"); vale(API < 28 or como == "status=speed-profile", f"a versão nova já chega compilada, pela lista que ela traz ({como})"); vale("apk" not in sh(f"ls /data/data/{P}/cache/atualizacao 2>&1"), "o arquivo baixado foi apagado")

# ---- 4. Um arquivo trocado no caminho não entra ----
print("== arquivo trocado", flush=True); pagina(arquivos={"completa": {"url": "http://10.0.2.2:8099/nova.apk", "sha256": "0" * 64, "tamanho": 10}}); prepara(NOVAS[DE], True); sh(f"appops set {P} REQUEST_INSTALL_PACKAGES allow"); time.sleep(16)
c.aperta("cima"); c.aperta(*["esq"] * 9); c.aperta("ok"); time.sleep(3); c.aperta("ok"); time.sleep(14); foto(f"{API}-d-recusado"); vale(versao() == DE, "o arquivo com a impressão digital errada não foi instalado")

# ---- 5. Sozinho, com a TV parada ----
if API >= 31:
    print("== sozinho", flush=True); pagina(); prepara(NOVAS[DE], True, {"updates": "AUTO"}); sh(f"appops set {P} REQUEST_INSTALL_PACKAGES allow")
    vale(espera(lambda: versao() == "1890", 150), f"atualizou sem ninguém apertar nada ({versao()})"); vale(espera(lambda: frente() == P, 25), "e continua no launcher"); time.sleep(5); vale(assistente()["ligado"], f"com o assistente: {assistente()}"); foto(f"{API}-e-sozinho")
    sem_aviso(f"{API}-sem-aviso")
q = quedas(); vale(not q, f"sem queda {q[:3]}")
print("\n".join(l for l in adb("logcat", "-d", "-s", "FG:*").splitlines()[-60:])); servidor.kill()

# ---- A lista do que se usa, entregue direto ao instalador: diz se o problema, quando há, é dela ou do caminho ----
import shutil, zipfile
os.makedirs("/tmp/dm", exist_ok=True); shutil.copy(NOVAS["1890"], "/tmp/dm/fg.apk"); achada = [n for n in zipfile.ZipFile("/tmp/dm/fg.apk").namelist() if n == f"assets/receita/{31 if API >= 31 else 28}.dm"]
if achada and API >= 28:
    open("/tmp/dm/fg.dm", "wb").write(zipfile.ZipFile("/tmp/dm/fg.apk").read(achada[0])); adb("logcat", "-c"); print("direto:", adb("install-multiple", "-r", "/tmp/dm/fg.apk", "/tmp/dm/fg.dm", limite=300).strip()[-60:]); time.sleep(3); compilado("direto")
    print(sh(f"ls -l /data/misc/profiles/ref/{P}/ /data/misc/profiles/cur/0/{P}/ 2>&1; cmd package compile -m speed-profile -f {P}"), flush=True); compilado("pedido na mão")

# ---- 6. O mesmo conserto com a depuração desligada, como fica numa TV: ela abre, religa e fecha ----
CICLO = """for g in /sys/fs/cgroup /acct /dev/cg2_bpf; do echo $$ > $g/cgroup.procs; done 2> /dev/null
sleep 3; settings put global development_settings_enabled 0; settings put global adb_enabled 0; sleep 6; R=/data/local/tmp/ciclo.txt
echo "antes adbd=$(getprop init.svc.adbd) adb=$(settings get global adb_enabled) dev=$(settings get global development_settings_enabled) $(settings get secure enabled_accessibility_services)" > $R
input keyevent 23; i=0; while [ $i -lt 30 ]; do i=$((i+1)); sleep 1; echo "$i adbd=$(getprop init.svc.adbd) adb=$(settings get global adb_enabled) dev=$(settings get global development_settings_enabled) $(settings get secure enabled_accessibility_services)" >> $R; done
settings put global development_settings_enabled 1; settings put global adb_enabled 1; setprop ctl.start adbd
"""
if API >= 34:
    print("== com a depuração desligada", flush=True); pagina(versoes=[]); prepara("/tmp/16.apk", True)
    if vale(por_arquivo(NOVAS["1890"]), "a tela de instalação do Android abriu (6)"):
        vale(espera(lambda: versao() == "1890", 90) and espera(lambda: frente() == P, 45), "instalou, e o launcher veio para a frente (6)"); time.sleep(9); vale(acha("Religar o assistente", 5) is not None, "oferece religar (6)")
        pathlib.Path("/tmp/ciclo.sh").write_text(CICLO); adb("push", "/tmp/ciclo.sh", "/data/local/tmp/ciclo.sh"); sh("setsid nohup sh /data/local/tmp/ciclo.sh > /dev/null 2>&1 < /dev/null &"); time.sleep(50)
        try: adb("wait-for-device", limite=120)
        except subprocess.TimeoutExpired: print("o emulador não voltou a responder")
        time.sleep(3); l = sh("cat /data/local/tmp/ciclo.txt").strip().splitlines(); print("\n".join(l), flush=True); foto(f"{API}-f-ciclo")
        if vale(len(l) > 20, "o ciclo inteiro foi anotado"):
            vale("adb=0" in l[0] and "HelperService" not in l[0], "antes: depuração desligada e assistente desligado"); vale(any("adb=1" in x for x in l[1:]), "ela abriu"); vale("adb=0 dev=0" in l[-1] and "HelperService" in l[-1], "no fim: depuração fechada, opções do desenvolvedor como estavam, e o assistente ligado")
print("subir:", len(falhas), "falhas", falhas)
if not falhas: open("/tmp/resultado.txt", "w").write("PUBLICACAO VIVA\n")
