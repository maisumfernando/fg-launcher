"""O fundo em movimento: anda de verdade, para quando se navega, volta depois de outro aplicativo sem piscar e não atrapalha a tela inicial.
O emulador desenha tudo no processador: a velocidade daqui não diz a da TV, e por isso só se anota. TELA=4k passa pelo palco, como na C6K."""
import os, sys; sys.path.insert(0, "tools"); from mao import *
try: from PIL import Image, ImageChops
except ImportError: subprocess.run(["pip3", "install", "-q", "--break-system-packages", "pillow"]); from PIL import Image, ImageChops
print("Android", API, "| 4K" if os.environ.get("QUATROK") else ""); calma()
if os.environ.get("QUATROK"): sh("wm size 3840x2160; wm density 640"); time.sleep(3)
instala(); sh("settings put global fg_fundo_insiste 1"); c = Controle(); sh(f"am start -W -n {P}/.MainActivity"); time.sleep(4)
def mudou(a, b):
    """Quanto o fundo mudou, numa faixa em que não há letra nem botão."""
    x, y = (Image.open(OUT / f"{n}.png").convert("RGB").resize((480, 270)).crop((250, 50, 470, 125)) for n in (a, b)); d = ImageChops.difference(x, y).convert("L"); return round(sum(i * v for i, v in enumerate(d.histogram())) / (d.width * d.height), 2)
def inteiro(n):
    """O desenho cobre a tela toda? Uma imagem cortada deixa a parte de baixo preta."""
    x = Image.open(OUT / f"{n}.png").convert("RGB").resize((480, 270)).crop((250, 62, 470, 125)); return sum(max(p) for p in x.getdata()) / (x.width * x.height) > 20
def ritmos(): return [float(l.split("movimento a ")[1].split()[0]) for l in registro() if "movimento a " in l]
def na_frente(quando):
    q = [l[:160] for l in adb("logcat", "-d", "-s", "ActivityManager:E").splitlines() if "ANR in" in l]; vale(frente() == P and not q, f"{quando}, o launcher continua na frente ({frente()}) {q[-1:]}")
def registro(): return [l.split("FG      :")[-1].strip()[:140] for l in adb("logcat", "-d", "-s", "FG:*").splitlines() if "fundo" in l]
com(wallMoves=False); time.sleep(5)
# Num aparelho lento o desenho ainda está surgindo: a comparação começa depois que ele assentou.
for _ in range(14):
    foto("espera-a"); time.sleep(1.5); foto("espera-b")
    if inteiro("espera-b") and mudou("espera-a", "espera-b") < .3: break
for x in ("espera-a", "espera-b"): (OUT / f"{x}.png").unlink()
print("para pintar:", [x for x in registro() if "pintado" in x][-3:], flush=True); foto("fundo0-parado"); time.sleep(2); foto("fundo0-parado-b"); vale(mudou("fundo0-parado", "fundo0-parado-b") < .3, "desligado, o fundo não se mexe")
def preso():
    """Onde a linha principal estava quando o Android desistiu de esperar por ela."""
    x = sh("dumpsys dropbox --print data_app_anr | grep -A34 '\"main\" prio' | head -40"); x and print(x, flush=True)
def desliga(vezes):
    """Numa TV que não dá conta, ele se desliga sozinho, e a imagem parada volta. Quem navega nesse meio tempo não perde o launcher."""
    for _ in range(vezes):
        for _ in range(2): c.aperta("dir", "dir", "esq", "esq", gap=.3)
        # A conta do ritmo só vale com a tela em descanso, e leva uns seis segundos.
        time.sleep(8)
        if not guardado().get("wallMoves"): break
    r = ritmos(); print("quadros por segundo:", r, registro()[-6:], flush=True); foto("fundo8-fim"); off = not guardado().get("wallMoves"); pico = max(r[-3:], default=0); lento = off if 26 <= pico <= 27.5 else len(r) > 1 and pico < 26.5; vale(off == lento, f"desliga-se só quando é lento (desligou: {off}, lento: {lento})")
    if off:
        # Ela volta aos poucos, e em 4K a TV simulada leva alguns segundos para mostrar tudo.
        for _ in range(8):
            d = mudou("fundo0-parado", "fundo8-fim")
            if d < 1.5: break
            time.sleep(2); foto("fundo8-fim")
        vale(d < 1.5, f"e a imagem parada volta ao lugar ({d})")
    return off
if os.environ.get("QUATROK"):
    # Em 4K, o emulador sem placa de vídeo quase para. É a TV que não dá conta de nada: o launcher tem de sair dessa sozinho, sem travar.
    adb("logcat", "-c"); sh("settings put global fg_fundo_insiste 0")
    while float(sh("cat /proc/uptime").split()[0]) < 125: time.sleep(3)
    com(wallMoves=True); off = desliga(14); na_frente("com o fundo em movimento em 4K"); falhas and preso()
    if off: fim("fundo"); sys.exit()
    sh("settings put global fg_fundo_insiste 1")
adb("logcat", "-c"); com(wallMoves=True); foto("fundo1"); time.sleep(3); foto("fundo2"); d = mudou("fundo1", "fundo2"); print("em três segundos, mudou", d); vale(d > 1, f"ligado, ele se mexe ({d})"); p = mudou("fundo0-parado", "fundo1"); vale(p < 14, f"e continua sendo o mesmo desenho ({p})")
print(registro(), flush=True); time.sleep(3); print(registro(), flush=True)
# Ainda ligado? No emulador lento ele pode ter se desligado sozinho, e isso também está certo.
on = guardado().get("wallMoves"); print("continua ligado:", on)
if on:
    # O defeito visto na TV: depois de navegar por mais de um segundo, ele parava e não voltava mais. Duas vezes, para passar também pela conta que decide se ele espera.
    for vez in (1, 2):
        ate = time.time() + 14
        while time.time() < ate: c.aperta(*(["dir"] * 5 + ["esq"] * 5), gap=.22)
        foto("fundo9-nav"); time.sleep(3); foto("fundo9-a"); time.sleep(3); foto("fundo9-b"); na_frente(f"depois de navegar {vez}x"); d = mudou("fundo9-a", "fundo9-b"); vale(d > 1, f"depois de navegar {vez}x, ele volta a se mexer ({d})")
    # Com quadros bastantes, o launcher decide se o fundo anda durante a navegação ou espera por ela; nos dois casos, ele volta.
    ate = time.time() + 70
    # O emulador raramente chega a esse ritmo: aí, o certo é ele sempre esperar.
    while time.time() < ate and any(x > 26.5 for x in ritmos()) and not any("durante a navegação" in l for l in registro()): c.aperta(*(["dir"] * 5 + ["esq"] * 5), gap=.2)
    print([l for l in registro() if "durante a navegação" in l] or "não deu tempo de decidir", flush=True)
    time.sleep(3); foto("fundo9-a"); time.sleep(3); foto("fundo9-b"); d = mudou("fundo9-a", "fundo9-b"); vale(d > 1, f"depois da decisão, ele continua se mexendo ({d})")
    for q in ("brisa", "crema", "fumaca", "dunas", "aurora", "lanternas"):
        com(wallMoves=True, living=q); time.sleep(1); fs = [f"fundo-{q}-{n}" for n in range(3)]
        for f in fs: foto(f); time.sleep(2.5)
        vale(inteiro(fs[0]), f"{q} está inteiro na tela"); d = max(mudou(fs[0], fs[1]), mudou(fs[1], fs[2]), mudou(fs[0], fs[2])); vale(d > .8, f"{q} se mexe à vista ({d})")
    com(wallMoves=True, living="crema")
    for _ in range(6): c.aperta("dir", "esq", gap=.12)
    foto("fundo3-andando"); time.sleep(.5); foto("fundo3-andando-b"); print("logo depois de andar:", mudou("fundo3-andando", "fundo3-andando-b"))
    c.aperta("cima", "ok"); time.sleep(1.5); foto("fundo4-janela"); time.sleep(2); foto("fundo4-janela-b"); c.aperta("voltar"); time.sleep(1)
    sh("am start -a android.settings.SETTINGS"); time.sleep(4); sh(f"am start -n {P}/.MainActivity"); time.sleep(.6); foto("fundo5-volta"); time.sleep(4); foto("fundo5-volta-b"); vale(mudou("fundo2", "fundo5-volta-b") < 14, "de volta de outro aplicativo, o fundo está lá")
    com(wallMoves=True, theme="acai", glass=60, living="aurora"); foto("fundo6-vidro"); c.aperta("cima", "dir", "dir", "dir", "ok"); time.sleep(1.5); foto("fundo6-vidro-janela"); c.aperta("voltar")
    com(wallMoves=True, light="LIGHT", living="dunas"); foto("fundo7-claro")
# Numa TV que não dá conta, ele se desliga sozinho e volta a ficar parado.
sh("settings put global fg_fundo_insiste 0"); com(wallMoves=True); desliga(14)
fim("fundo")
