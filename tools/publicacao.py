"""Anda pela versão de publicação, reduzida pelo R8, como quem usa a TV: abre cada tela, jogo e ferramenta pelo nome que
aparece, fotografa e confere que a tela mudou. É o mesmo arquivo que se instala na TV; os outros testes usam a versão de testes."""
import io, json, os, pathlib, re, subprocess, sys, time, xml.etree.ElementTree as ET
from PIL import Image, ImageChops
R = os.environ.get("PACOTE", "com.fglauncher.app.teste"); OUT = pathlib.Path("telas"); OUT.mkdir(exist_ok=True)
EN = json.load(open("app/src/main/assets/i18n/en-US.json", encoding="utf-8")); falhas = []; LEVE = bool(os.environ.get("LEVE"))

def adb(*a, limite=60): return subprocess.run(["adb", *a], capture_output=True, timeout=limite).stdout
def sh(c): return adb("shell", c).decode("utf-8", "replace")
def foto(): return Image.open(io.BytesIO(adb("exec-out", "screencap", "-p"))).convert("RGB")
def pecas():
    for _ in range(4):
        sh("rm -f /sdcard/t.xml; uiautomator dump /sdcard/t.xml"); x = sh("cat /sdcard/t.xml")
        if "<hierarchy" in x:
            nos = ET.fromstring(x[x.index("<hierarchy"):x.index("</hierarchy>") + 12]).iter("node")
            return [((n.get("text") or n.get("content-desc") or "").strip(), [int(v) for v in re.findall(r"\d+", n.get("bounds"))]) for n in nos]
        time.sleep(1)
    return []
def acha(nome, vezes=3):
    alvo = EN.get(nome, nome)
    for _ in range(vezes):
        for texto, (x0, y0, x1, y1) in pecas():
            if texto == alvo and x1 > x0 and y1 > y0 and y1 <= 1080: return (x0 + x1) // 2, (y0 + y1) // 2
        time.sleep(1)
def mudou(a, b):
    d = ImageChops.difference(a.resize((192, 108)), b.resize((192, 108))).convert("L"); return sum(1 for v in d.getdata() if v > 14) / (192 * 108)
def abre(nome, arquivo, espera=2.5):
    onde = acha(nome)
    # As estantes são mais altas que a tela: o que está embaixo aparece quando a seta desce. Nos Ajustes, a lista das seções fica à esquerda.
    for teclas in ("20", "20", "20", "19 19 19 19 19 19", "21", "20 20 20 20", "20 20 20 20", "20 20 20 20"):
        if onde: break
        sh(f"input keyevent {teclas}"); time.sleep(1); onde = acha(nome, 1)
    if not onde: falhas.append(f"{nome}: não apareceu"); foto().save(OUT / f"{arquivo}-falta.png"); return False
    antes = foto(); sh(f"input tap {onde[0]} {onde[1]}"); time.sleep(espera); depois = foto(); depois.save(OUT / f"{arquivo}.png"); quanto = mudou(antes, depois)
    print(f"{nome}: {quanto:.0%} da tela mudou", flush=True)
    if quanto < 0.03: falhas.append(f"{nome}: a tela não mudou")
    return True
def volta(vezes=1):
    for _ in range(vezes): sh("input keyevent 4"); time.sleep(1.2)

adb("logcat", "-c"); sh(f"am start -W -n {R}/com.fglauncher.app.MainActivity"); time.sleep(6)
# Primeiro uso: aparência, favoritos e permissões, só com o controle.
for i, teclas in enumerate(["23", "23", "20 20 23"]): foto().save(OUT / f"r{i + 1}.png"); sh(f"input keyevent {teclas}"); time.sleep(3)
time.sleep(2); foto().save(OUT / "r4-inicio.png")
if abre("Ferramentas", "r-ferramentas"):
    for n, f in [("Previsão do tempo", "previsao"), ("Recados", "recados"), ("Contagem de dias", "contagem"), ("Treino e foco", "treino"), ("Relógio mundial", "mundo"), ("Wi-Fi para visitas", "visitas"), ("Teste de tela", "imagem"), ("Respirar", "respirar"), ("Calculadora", "calculadora"), ("Timer e cronômetro", "timer"), ("Conversor", "conversor"), ("Calendário", "calendario"), ("Placar", "placar"), ("Sorteio", "sorteio"), ("Sons para dormir", "sons"), ("Luminária", "luminaria")]:
        if abre(n, f"r-{f}"): volta()
    volta()
if abre("Jogos", "r-jogos"):
    for n, f in [("2048", "2048"), ("Voo do tucano", "tucano"), ("Gelatinas", "ladrilhos"), ("Feira de frutas", "feira"), ("Travessia do tatu", "tatu"), ("Bolo nas alturas", "bolo"), ("Trem comprido", "trem")]:
        if abre(n, f"r-{f}", 3): volta()
    volta()
if abre("Ajustes", "r-ajustes"):
    if abre("Controle e botões", "r-controle") and abre("Remapear botões", "r-remapear") and abre("Novo botão", "r-novo-botao"):
        # Na leve, os botões existem só como convite para a completa.
        if LEVE and not acha("Edição leve"): falhas.append("a leve não explicou que o remapeamento está na completa")
        volta(2)
    if abre("Mais recursos", "r-recursos"):
        for n, f in [("Câmeras de segurança", "cameras"), ("Arquivos e pendrive", "arquivos"), ("O que está tocando", "tocando"), ("Canais", "canais")]:
            if abre(n, f"r-{f}", 3): volta()
# As apresentações, por "abrir com": cada tipo abre e obedece à seta, também depois de reduzido.
sh(f"appops set {R} MANAGE_EXTERNAL_STORAGE allow"); sh("mkdir -p /sdcard/Documents")
for n in ("aula.pptx", "aula.odp", "aula.html"):
    adb("push", f"app/src/test/resources/slides/{n}", f"/sdcard/Documents/{n}"); sh(f"am start -W -n {R}/com.fglauncher.app.ui.OpenActivity -a android.intent.action.VIEW -d file:///sdcard/Documents/{n}"); time.sleep(10); um = foto(); um.save(OUT / f"r-slides-{n[-4:].strip('.')}-1.png")
    sh("input keyevent 22"); time.sleep(2.5); dois = foto(); dois.save(OUT / f"r-slides-{n[-4:].strip('.')}-2.png"); quanto = mudou(um, dois); print(f"{n}: a seta mudou {quanto:.0%}", flush=True)
    if quanto < 0.01 or len(set(um.resize((96, 54)).getdata())) < 12: falhas.append(f"{n}: não abriu ou não avançou")
    volta(1); time.sleep(0.2); sh("input keyevent 4"); time.sleep(1.5)
if LEVE:
    volta(3); sh("input keyevent 3"); d = sh(f"dumpsys package {R}")
    for servico in ("HelperService", "NoticeService", "BIND_ACCESSIBILITY_SERVICE", "BIND_NOTIFICATION_LISTENER_SERVICE"):
        if servico in d: falhas.append(f"a leve declara {servico}, e a TV pode recusar a instalação")
    sh(f"am start -W -n {R}/com.fglauncher.app.desk.DesktopActivity"); time.sleep(5); foto().save(OUT / "r-mesa.png")
    # A completa entra por cima e continua de onde a leve parou: abre na tela inicial, e não no primeiro uso.
    if b"Success" not in adb("install", "-r", "app/build/outputs/apk/completa/ensaio/app-completa-ensaio.apk", limite=120): falhas.append("a completa não instala por cima da leve")
    sh(f"am start -W -n {R}/com.fglauncher.app.MainActivity"); time.sleep(6); foto().save(OUT / "r-completa-por-cima.png")
    if not acha("Ajustes"): falhas.append("a completa não abriu na tela inicial")
    if "HelperService" not in sh(f"dumpsys package {R}"): falhas.append("a completa ficou sem o assistente do controle")
quedas = adb("logcat", "-d").decode("utf-8", "replace"); caiu = [l for l in quedas.splitlines() if "FATAL EXCEPTION" in l or "Process: " + R in l]
if caiu: falhas.append("caiu: " + "; ".join(caiu[:4]))
if not sh(f"pidof {R}").strip(): falhas.append("o launcher não está mais aberto")
print("publicação:", len(falhas), "falhas"); [print("falha:", f) for f in falhas]
if not falhas: open("/tmp/resultado.txt", "w").write("PUBLICACAO VIVA\n")
sys.exit(0)
