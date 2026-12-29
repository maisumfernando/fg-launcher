"""O papel de parede do tempo: cada céu inteiro na tela, com a letra clara também no tema claro; a chuva e as nuvens andam; o raio aparece; sem cidade ou sem previsão ele
segue a hora; e, na TV que não dá conta, ele para sozinho sem levar o launcher junto. TELA=4k passa pelo palco, como na C6K."""
import os, sys; sys.path.insert(0, "tools"); from mao import *
try: from PIL import Image, ImageChops
except ImportError: subprocess.run(["pip3", "install", "-q", "--break-system-packages", "pillow"]); from PIL import Image, ImageChops
QUATRO = os.environ.get("QUATROK"); print("Android", API, "| 4K" if QUATRO else ""); calma()
if QUATRO: sh("wm size 3840x2160; wm density 640"); time.sleep(3)
instala(); c = Controle()
# O launcher é a tela inicial: sem isto, a de fábrica às vezes entrava na frente entre um céu e outro, numa TV simulada lenta.
sh(f"cmd package set-home-activity {P}/.MainActivity")
def tem(x): return any(x in v for v in textos())
def registro(): return [l.split("FG      :")[-1].strip()[:150] for l in adb("logcat", "-d", "-s", "FG:*").splitlines() if "fundo" in l or "ateliê" in l]
def abre(n, *faixa): return Image.open(OUT / f"{n}.png").convert("RGB").resize((480, 270)).crop(faixa or (250, 50, 470, 125))
def mudou(a, b): d = ImageChops.difference(abre(a), abre(b)).convert("L"); return round(sum(i * v for i, v in enumerate(d.histogram())) / (d.width * d.height), 2)
def luz(n, *faixa): x = abre(n, *faixa); return sum(sum(p) / 3 for p in x.getdata()) / (x.width * x.height)
def inteiro(n):
    """Nenhuma faixa preta: a placa pintou a tela toda."""
    x = abre(n, 0, 0, 480, 270).resize((24, 27)); return all(max(max(x.getpixel((i, j))) for i in range(24)) > 7 for j in range(27))
def ceu(q): sh(f"settings put global fg_ceu {q}" if q else "settings delete global fg_ceu")
def assenta(n, antes):
    """A TV simulada leva vários segundos para pintar um céu: espera ele ser outro, e parar de mudar."""
    # Na bancada, sem o assistente do controle, a tela de fábrica às vezes entra na frente minutos depois.
    if not janela(): print("na frente:", sh("dumpsys window | grep mCurrentFocus").strip()[-90:], "| abre de novo", flush=True); sh(f"am start -W -n {P}/.MainActivity"); time.sleep(4)
    t = time.time(); time.sleep(6); foto(n)
    while time.time() - t < 34:
        time.sleep(1.5); foto("clima-espera"); firme = mudou(n, "clima-espera") < .3; (OUT / "clima-espera.png").replace(OUT / f"{n}.png")
        if firme and (not antes or mudou(n, antes) > .8): break
def limpa(): x = quedas(); x and vale(False, f"sem queda {x[:2]}"); adb("logcat", "-c")
def janela():
    s = sh("dumpsys window | grep mCurrentFocus"); return P in s and "Not Responding" not in s
def na_frente(vezes=3):
    """Na bancada, o launcher não é a tela inicial da TV. Parado para trocar a configuração, a de fábrica abre, e às vezes ela só chega muito depois dele."""
    for _ in range(vezes):
        if janela(): return True
        print("na frente:", sh("dumpsys window | grep mCurrentFocus").strip()[-90:], "| abre de novo", flush=True); sh(f"am start -W -n {P}/.MainActivity"); time.sleep(5)
    return janela()
TIPOS = ["limpo", "parcial", "nublado", "neblina", "garoa", "chuva", "tempestade", "neve"]; LUZES = ["dia", "tarde", "noite"]
sh("settings put global fg_fundo_insiste 1"); CIDADE = dict(city="Palmas", lat=-10.18, lon=-48.33); SEU = dict(ambient="LIVING", living="tempo", **CIDADE)
# ---- Os céus, em movimento e parados, no tema escuro e no claro
if not QUATRO:
    ceu("0-0"); com(**SEU, skyMoves=False); time.sleep(8); vistos = {}; antes = None
    for k, l in [(k, 0) for k in range(8)] + [(0, 1), (1, 1), (0, 2), (1, 2), (3, 2), (5, 2), (6, 2), (7, 2)]:
        ceu(f"{k}-{l}"); n = f"clima-{API}-parado-{TIPOS[k]}-{LUZES[l]}"; assenta(n, antes); (janela() or not na_frente()) or assenta(n, antes); antes = n; vistos[k, l] = n; vale(inteiro(n), f"{TIPOS[k]} de {LUZES[l]}: inteiro na tela (luz {luz(n):.0f})")
    vale(luz(vistos[0, 0]) > luz(vistos[0, 2]) + 25, "o dia é mais claro que a noite"); vale(mudou(vistos[0, 0], vistos[6, 0]) > 15, "o céu limpo e a tempestade não se parecem"); vale(janela(), "o launcher continua na frente")
    a, b = f"clima-{API}-firme-a", f"clima-{API}-firme-b"; foto(a); time.sleep(3); foto(b); vale(mudou(a, b) < .4, f"parado, ele não se mexe ({mudou(a, b)})")
    # No tema claro a letra também é clara: a do relógio é a coisa mais clara da tela.
    ceu("5-0"); com(**SEU, skyMoves=False, light="LIGHT", theme="cafe"); time.sleep(10); n = f"clima-{API}-tema-claro"; foto(n); x = abre(n, 20, 20, 200, 120); vale(max(min(p) for p in x.getdata()) > 215, f"no tema claro, o relógio é claro sobre a chuva ({max(min(p) for p in x.getdata())})")
    for q, nome_ in (("0-0", "limpo"), ("5-0", "chuva"), ("7-2", "neve-noite"), ("6-2", "tempestade-noite")):
        ceu(q); limpa(); com(**SEU); t = time.time()
        # As peças do céu são pintadas uma vez, e só então ele anda.
        while time.time() - t < 50 and not any("movimento a " in l for l in registro()): time.sleep(1.5)
        print(f"{nome_}: andando {time.time() - t + 7:.0f} s depois de abrir", [l.replace("fundo ", "") for l in registro() if "pintado" in l], flush=True); fs = [f"clima-{API}-vivo-{nome_}-{i}" for i in range(3)]
        if not any("movimento a " in l for l in registro()): print("não andou. Diário:", [l.split("FG      :")[-1].strip()[:110] for l in adb("logcat", "-d", "-s", "FG:*").splitlines()[-12:]], "| processo:", sh(f"ps -A -o PID,ETIME,NAME | grep {P}").split(), "| configuração:", {k: v for k, v in guardado().items() if "sky" in k or k in ("ambient", "living", "motion", "theme", "light")}, flush=True)
        for f in fs: foto(f); time.sleep(2.5)
        d = max(mudou(fs[0], fs[1]), mudou(fs[1], fs[2]), mudou(fs[0], fs[2])); print(nome_, "mudou", d, registro()[-2:]); vale(d > (.12 if q == "0-0" else .6), f"{nome_}: o céu se move ({d})"); vale(inteiro(fs[0]), f"{nome_}: inteiro na tela em movimento"); vale(guardado().get("skyMoves") is not False, "e continua ligado na bancada")
    # Os raios: em menos de um minuto, algum clareia o céu, e o céu volta a escurecer.
    t = time.time(); claros = []
    while time.time() - t < 45: n = f"clima-raio-{len(claros)}"; foto(n); claros.append((luz(n), n))
    claros.sort(); print("luz da noite de tempestade:", [round(x) for x, _ in claros][::max(1, len(claros) // 12)]); (OUT / f"{claros[-1][1]}.png").rename(OUT / f"clima-{API}-raio.png")
    for _, n in claros[:-1]: (OUT / f"{n}.png").unlink()
    print("maior clarão:", round(claros[-1][0] - claros[len(claros) // 2][0], 1))
    # Navegar com ele em movimento, abrir outra tela e voltar.
    for _ in range(4): c.aperta("dir", "dir", "baixo", "esq", "cima", gap=.25)
    vale(janela(), "depois de navegar, o launcher continua na frente"); sh("am start -a android.settings.SETTINGS"); time.sleep(4); sh(f"am start -W -n {P}/.MainActivity"); time.sleep(4); janela() or c.aperta("voltar"); time.sleep(3); foto(f"clima-{API}-de-volta"); vale(janela() and inteiro(f"clima-{API}-de-volta"), "de volta de outro aplicativo, o céu está lá")
    # Escolher pela tela, sem cidade: aplica na hora e pergunta a cidade.
    ceu(""); com(ambient="PHOTO", bar=["ambient", "settings"]); c.aperta("cima", "cima"); time.sleep(.6)
    for _ in range(8):
        if "Papel de parede" in foco(): break
        c.aperta("esq")
    c.aperta("ok"); time.sleep(3); c.aperta("dir"); time.sleep(1.5); c.aperta("baixo"); time.sleep(3); foto(f"clima-{API}-escolha"); vale(tem("Céu da sua cidade"), f"a escolha está na lista: {textos()[:16]}"); c.aperta("ok"); time.sleep(3); foto(f"clima-{API}-pergunta"); vale(tem("Sua cidade"), "sem cidade, ele pergunta qual é")
    c.aperta("voltar"); time.sleep(1.5); j = guardado(); vale(j.get("ambient") == "LIVING" and j.get("living") == "tempo", f"e já está escolhido: {j.get('ambient')} {j.get('living')}"); foto(f"clima-{API}-escolhido"); vale(tem("Sem uma cidade, o céu segue só a hora do dia") and tem("Céu em movimento"), f"a tela explica: {textos()[-12:]}")
    com(ambient="LIVING", living="tempo"); time.sleep(9); na_frente(); foto(f"clima-{API}-sem-cidade"); vale(janela(), "de volta à tela inicial"); vale(inteiro(f"clima-{API}-sem-cidade"), "sem cidade, o céu segue a hora")
    # Com a cidade, o céu é o da previsão de verdade, a mesma do relógio.
    com(**SEU); time.sleep(16); foto(f"clima-{API}-agora"); print("agora em Palmas:", [x for x in textos() if "°" in x][:3])
    # Movimento reduzido: o céu fica parado, com a chuva no ar.
    ceu("5-0"); com(**SEU, motion="REDUCED"); time.sleep(10); foto("clima-r1"); time.sleep(3); foto("clima-r2"); vale(mudou("clima-r1", "clima-r2") < .4, "com movimento reduzido, nada se mexe")
# ---- Na TV que não dá conta
limpa(); sh("settings put global fg_fundo_insiste 0"); ceu("6-0")
while float(sh("cat /proc/uptime").split()[0]) < 125: time.sleep(3)
com(**SEU)
for _ in range(14):
    c.aperta("dir", "dir", "esq", "esq", gap=.3); time.sleep(8)
    if guardado().get("skyMoves") is False: break
r = [float(l.split("movimento a ")[1].split()[0]) for l in registro() if "movimento a " in l]; j = guardado(); off = j.get("skyMoves") is False; pico = max(r[-3:], default=0); lento = off if 26 <= pico <= 27.5 else len(r) > 1 and pico < 26.5; print("quadros por segundo:", r); foto(f"clima-{API}-fim"); vale(off == lento, f"desliga-se só quando é lento (desligou: {off}, lento: {lento})"); vale(j.get("living") == "tempo", "e continua sendo o céu, agora parado"); vale(janela(), "o launcher continua na frente"); vale(inteiro(f"clima-{API}-fim"), "inteiro")
q = [l[:160] for l in adb("logcat", "-d", "-s", "ActivityManager:E").splitlines() if "ANR in" in l]; vale(not q, f"sem travar {q[-1:]}")
def preso():
    """Onde cada linha do launcher estava quando o Android desistiu de esperar por ele."""
    t = sh("dumpsys dropbox --print data_app_anr"); t = t[t.rfind(f"Process: {P}"):]
    for nome in ('"main" prio', '"RenderThread"', '"FG fundo"', '"FG arte"', '"hwuiTask', '"GLThread'):
        k = t.find(nome); print("\n".join(l[:190] for l in t[k:k + 6000].split("\n\n")[0].splitlines()[:45]) if k >= 0 else f"sem {nome}", flush=True)
if q:
    preso()
    # O mesmo começo a frio, com um fundo do tema: é do céu, ou de qualquer fundo em movimento numa TV assim?
    for nome, extra in (("lanternas", dict(ambient="LIVING", living="lanternas", wallMoves=True)), ("parado", dict(ambient="LIVING", living="tempo", skyMoves=False, **CIDADE)), ("o céu de novo", SEU)):
        sh(f"pm clear {P}"); adb("logcat", "-c"); com(**extra); time.sleep(18); print("a frio,", nome, [l[:120] for l in adb("logcat", "-d", "-s", "ActivityManager:E").splitlines() if "ANR in" in l], registro()[-3:], "na frente", janela(), flush=True)
fim("clima")
