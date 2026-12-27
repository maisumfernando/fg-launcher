"""Uma TV nova: a instalação do zero abre com o Vidro líquido e as Paisagens da Wikipédia, sem passar pelo marrom do Café; as fotos trocam a cada 30
segundos sem baixar nada duas vezes nem gastar com outro aplicativo na frente; sem internet, passam as que vêm com ele; e "Voltar ao padrão" leva ao mesmo
lugar. Numa TV fraca, mede quanto isso custa perto do Café sobre o Crema, que era o de fábrica."""
import os, sys, threading; sys.path.insert(0, "tools"); from mao import *
try: from PIL import Image, ImageChops
except ImportError: subprocess.run(["pip3", "install", "-q", "--break-system-packages", "pillow"]); from PIL import Image, ImageChops
FRACA = API < 28; print("Android", API, "| TV fraca" if FRACA else ""); calma(); c = Controle(); TESTE = "app/build/outputs/apk/androidTest/completa/debug/app-completa-debug-androidTest.apk"
FOTOS = f"run-as {P} ls -li cache/papeis"
def fotos():
    """O que está guardado: o nome e o número do arquivo no disco, que só muda se ele for baixado de novo."""
    return {l.split()[-1]: (l.split()[0], int(l.split()[5])) for l in sh(FOTOS).splitlines() if l.strip().endswith(".jpg") and len(l.split()) > 7}
def cor(n, caixa=None): x = Image.open(OUT / f"{n}.png").convert("RGB").resize((240, 135)); x = x.crop(caixa) if caixa else x; k = x.width * x.height; r, g, b = (sum(v) / k for v in zip(*x.getdata())); return round(r, 1), round(g, 1), round(b, 1)
def mudou(a, b): x, y = (Image.open(OUT / f"{n}.png").convert("RGB").resize((480, 270)).crop((250, 50, 470, 125)) for n in (a, b)); d = ImageChops.difference(x, y).convert("L"); return round(sum(i * v for i, v in enumerate(d.histogram())) / (d.width * d.height), 2)
def filma(nome, faz, segundos=14):
    """Tudo o que passa na tela, do toque em diante. O Café é marrom: o vermelho passa do azul na tela inteira. O tema de fábrica nunca chega lá."""
    adb("logcat", "-c"); g = subprocess.Popen(["adb", "shell", f"screenrecord --time-limit {segundos} --bit-rate 6000000 /sdcard/{nome}.mp4"], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL); time.sleep(1.5); faz(); g.wait(timeout=segundos + 40); time.sleep(1)
    adb("pull", f"/sdcard/{nome}.mp4", f"/tmp/{nome}.mp4"); d = pathlib.Path(f"/tmp/{nome}"); d.mkdir(exist_ok=True)
    print(subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", f"/tmp/{nome}.mp4", "-vf", "fps=12,scale=240:135", f"{d}/%04d.png"], capture_output=True, text=True).stderr[-300:])
    q = []
    for f in sorted(d.glob("*.png")): x = Image.open(f).convert("RGB"); k = x.width * x.height; r, g_, b = (sum(v) / k for v in zip(*x.getdata())); q.append((round(r), round(g_), round(b)))
    muda = [v for i, v in enumerate(q) if i == 0 or max(abs(a - b) for a, b in zip(v, q[i - 1])) > 1]; print(f"{nome}: {len(q)} imagens; cores que passaram: {muda[:60]}", flush=True)
    # Uma tira com as imagens diferentes, para olhar.
    fs = sorted(d.glob("*.png")); ks = [i for i in range(len(q)) if i == 0 or max(abs(a - b) for a, b in zip(q[i], q[i - 1])) > 1][:24] or [0]
    if fs: t = Image.new("RGB", (240 * 6, 135 * ((len(ks) + 5) // 6))); [t.paste(Image.open(fs[k]), (240 * (n % 6), 135 * (n // 6))) for n, k in enumerate(ks)]; t.save(OUT / f"{nome}-tira.png")
    return q
def marrom(v): return v[0] - v[2] > 7 and v[0] < 90
def cpu(): return sum(int(v) for v in sh(f"cat /proc/$(pidof {P})/stat").split(") ")[1].split()[11:13]) * 10
if subprocess.run(["which", "ffmpeg"], capture_output=True).returncode: subprocess.run("sudo apt-get update -qq; sudo apt-get install -y -qq ffmpeg", shell=True, capture_output=True)

# ---- Do zero ----
adb("uninstall", P); instala(); print(adb("install", "-r", "-g", TESTE).strip()); sh("am start -a android.settings.SETTINGS"); time.sleep(4); q = filma(f"{API}-a-primeira", lambda: sh(f"am start -W -n {P}/.MainActivity")); vale(len(q) > 5, f"a abertura foi filmada ({len(q)} imagens)"); vale(not any(map(marrom, q)), f"nenhum instante do marrom do Café ({[v for v in q if marrom(v)][:4]})")
foto(f"{API}-a-boas-vindas"); print("primeira tela:", textos()[:12], cor(f"{API}-a-boas-vindas")); com_onboarding = "onboarded" not in guardado() or not guardado().get("onboarded")
vale(com_onboarding, "é mesmo o primeiro uso")
for t in ("23", "23", "20 20 23"): sh(f"input keyevent {t}"); time.sleep(2.5); foto(f"{API}-a-passo-{t.replace(' ', '-')}")
for _ in range(8):
    if guardado().get("onboarded"): break
    sh("input keyevent 23"); time.sleep(2)
g = guardado(); de = {k: g.get(k) for k in ("onboarded", "theme", "glass", "glassBlur", "ambient", "photoSource", "photoSeconds", "living")}; print("gravado:", de); vale(de["onboarded"] and (de["theme"], de["glass"], de["glassBlur"], de["ambient"], de["photoSource"], de["photoSeconds"]) == ("vidro", 95, 10, "PHOTO", "lands", 30), "vidro líquido, 95 e 10, sobre as Paisagens, a cada 30 segundos")
sh(f"am start -n {P}/.MainActivity"); time.sleep(6); foto(f"{API}-b-casa"); print("em casa:", textos()[:14], cor(f"{API}-b-casa"))
q = filma(f"{API}-b-reabre", lambda: sh(f"am force-stop {P}; am start -W -n {P}/.MainActivity"), 12); vale(not any(map(marrom, [v for v in q if sum(v) < 60])), f"ao reabrir também não ({[v for v in q if sum(v) < 60 and marrom(v)][:4]})")

# Depois de três minutos parada, a TV entra no modo calmo, com um vídeo aéreo. Aqui se mede só a troca das fotos.
sh(f"am force-stop {P}"); adb("shell", f"run-as {P} sh -c 'cat > files/config.json'", entra=json.dumps({**guardado(), "calmAfter": 0}).encode()); sh(f"am start -W -n {P}/.MainActivity"); time.sleep(7)

# ---- A troca ----
t0 = time.time(); vistas = [f"{API}-c-0"]; foto(vistas[0]); antes = fotos(); hist = [(0, len(antes))]; todos = dict(antes); denovo = []
while time.time() - t0 < (200 if not FRACA else 240):
    time.sleep(10); f = fotos()
    for n, (i, tam) in f.items():
        if n in todos and todos[n][0] != i: denovo.append(n)
        todos[n] = (i, tam)
    if len(hist) % 3 == 0: vistas.append(f"{API}-c-{len(vistas)}"); foto(vistas[-1])
    hist.append((round(time.time() - t0), len(f)))
d = [mudou(a, b) for a, b in zip(vistas, vistas[1:])]; print("fotos guardadas ao longo do tempo:", hist, "| quanto mudou de 30 em 30 s:", d, "| tamanhos em KB:", sorted(v[1] // 1024 for v in todos.values()))
vale(sum(x > 2 for x in d) >= len(d) - 2, f"a foto troca a cada 30 segundos ({d})"); vale(not denovo, f"nada foi baixado duas vezes ({denovo})"); vale(len(todos) >= 3, f"as fotos chegam da internet ({len(todos)})"); vale(len(todos) <= 11, f"e só a próxima é preparada ({len(todos)} em quatro minutos)")
sh(f"am start -W -n {P}.test/{P}.OutroApp"); print("na frente:", frente()); time.sleep(12); a = fotos(); x = cpu(); time.sleep(75); y = cpu(); b = fotos(); vale(a == b, f"com outro aplicativo na frente, nada se baixa ({len(a)}, {len(b)})"); vale(y - x < 900, f"e quase nada se gasta ({y - x} ms em 75 s)")

# ---- Sem internet ----
sh("svc wifi disable; svc data disable; settings put global airplane_mode_on 1; am broadcast -a android.intent.action.AIRPLANE_MODE"); time.sleep(5); print("internet:", sh("ping -c1 -W2 8.8.8.8 | tail -2").strip()[-90:])
sh(f"am force-stop {P}; run-as {P} sh -c 'rm -rf cache/papeis shared_prefs/acervos.xml'; am start -W -n {P}/.MainActivity"); time.sleep(9); foto(f"{API}-d-sem-internet-0"); time.sleep(32); foto(f"{API}-d-sem-internet-1"); time.sleep(30); foto(f"{API}-d-sem-internet-2")
d = [mudou(f"{API}-d-sem-internet-{i}", f"{API}-d-sem-internet-{i + 1}") for i in (0, 1)]; r = cor(f"{API}-d-sem-internet-0"); vale(min(d) > 2, f"sem internet, as paisagens do aplicativo se revezam ({d})"); vale(not marrom(r) and sum(r) > 40, f"e a primeira é a do lago ({r})"); print("guardadas:", list(fotos().values()))
sh("settings put global airplane_mode_on 0; am broadcast -a android.intent.action.AIRPLANE_MODE; svc wifi enable; svc data enable"); t0 = time.time(); n0 = set(fotos())
while time.time() - t0 < 110 and len(set(fotos()) - n0) < 2: time.sleep(5)
novas = set(fotos()) - n0; print("com a internet de volta:", round(time.time() - t0), "s", len(novas)); vale(sh(f"run-as {P} cat shared_prefs/acervos.xml").count("lista") > 0, "com a internet de volta, vêm as do acervo")

# ---- Voltar ao padrão ----
com(theme="cafe", glass=0, glassBlur=60, living="crema", ambient="LIVING", photoSource="bing", photoSeconds=0); foto(f"{API}-e-cafe"); vale(marrom(cor(f"{API}-e-cafe")), f"a régua funciona: o Café sobre o Crema é marrom ({cor(f'{API}-e-cafe')})"); vale(guardado().get("theme", "cafe") == "cafe", "quem já usava fica com o tema que tinha")
def toca(texto, vezes=1):
    for _ in range(12):
        n = next((x for x in tela() if (x.get("text") or x.get("content-desc") or "").strip() == texto), None)
        if n is not None: a = lado(n); sh(f"input tap {(a[0] + a[2]) // 2} {(a[1] + a[3]) // 2}"); time.sleep(1.5); return True
        c.aperta("baixo", gap=.3); c.aperta("baixo", gap=.3)
    print("não achei", texto, textos()[:40]); return False
c.aperta("cima", *["dir"] * 8, gap=.25); print("no alto:", foco()); c.aperta("esq"); f = foco()
for _ in range(8):
    if "Ajustes" in f: break
    c.aperta("esq"); f = foco()
c.aperta("ok"); time.sleep(2)
for _ in range(26):
    if foco().startswith("Sistema"): break
    c.aperta("baixo", gap=.3)
c.aperta("dir"); time.sleep(1); foto(f"{API}-e-ajustes")
for _ in range(14):
    if "Voltar o launcher ao padrão" in foco(): break
    c.aperta("baixo", gap=.3)
c.aperta("ok"); time.sleep(1.5); foto(f"{API}-e-pergunta"); vale(toca("Voltar ao padrão"), "o botão de confirmar está lá"); time.sleep(4); foto(f"{API}-e-voltou"); g = guardado(); de = {k: g.get(k) for k in ("theme", "glass", "glassBlur", "ambient", "photoSource", "photoSeconds")}; print("depois:", de); vale(list(de.values()) == ["vidro", 95, 10, "PHOTO", "lands", 30], "Voltar ao padrão leva ao mesmo começo"); vale(not marrom(cor(f"{API}-e-voltou")), f"e a tela já é a dele ({cor(f'{API}-e-voltou')})")

# ---- Quanto custa, perto do que era de fábrica ----
def pss(): m = re.search(r"TOTAL(?: PSS)?:?\s+(\d+)", sh(f"dumpsys meminfo {P}")); return int(m[1]) // 1024 if m else 0
def quadros():
    sh(f"dumpsys gfxinfo {P} reset")
    for _ in range(4): c.aperta(*["dir"] * 5, *["esq"] * 5, "baixo", "baixo", "cima", "cima", gap=.16)
    t = sh(f"dumpsys gfxinfo {P}"); return {k: int(m[1]) for k, x in (("quadros", r"Total frames rendered: (\d+)"), ("lentos", r"Janky frames: (\d+)"), ("50", r"50th percentile: (\d+)"), ("90", r"90th percentile: (\d+)"), ("99", r"99th percentile: (\d+)")) if (m := re.search(x, t))}
CASAS = {"café, crema": dict(theme="cafe", glass=0, glassBlur=60, living="crema", ambient="LIVING", photoSource="bing", photoSeconds=0), "de fábrica": dict(theme="vidro", glass=95, glassBlur=10, living="brisa", ambient="PHOTO", photoSource="lands", photoSeconds=30), "vidro, brisa andando": dict(theme="vidro", glass=95, glassBlur=10, living="brisa", ambient="LIVING", photoSource="lands", photoSeconds=30, wallMoves=True)}
contas = {k: [] for k in CASAS}
for volta in (1, 2):
    for k, v in (list(CASAS.items()) if volta == 1 else list(CASAS.items())[::-1]):
        com(**v); assistente(True) if volta == 1 and k == "café, crema" else None; time.sleep(12); a = cpu(); time.sleep(60); b = cpu(); m = pss(); n = quadros(); contas[k].append((b - a, m, n)); print(f"  {k}: {b - a} ms de processador em 60 s parado, {m} MB, navegando {n}", flush=True)
        if volta == 1: foto(f"{API}-f-{'cafe' if 'café' in k else 'fabrica' if 'fábrica' in k else 'brisa'}")
        if volta == 1 and "andando" in k: print("   o movimento ficou ligado:", guardado().get("wallMoves"))
a, b = (min(x[1] for x in contas[k]) for k in ("café, crema", "de fábrica")); vale(b - a < 45, f"a memória cresce pouco: {a} MB antes, {b} MB agora")
fim("fábrica")
