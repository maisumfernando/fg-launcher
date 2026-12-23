"""Repintar só o pedaço que mudou é mais leve, mas um erro ali deixa restos na tela. Passa pelas mesmas telas duas vezes, com e sem essa
economia, na TV de 4K emulada, e compara as imagens ponto por ponto: têm de ser iguais. Antes, mede em cada aplicativo da pasta quanto da tela é repintado a cada passo:
o próprio Android pinta de vermelho o pedaço refeito, um quadro sim e outro não. Uso: repintura.py PASTA [LARGURAxALTURA DENSIDADE]"""
import io, pathlib, re, subprocess, sys, time
from PIL import Image, ImageChops
from comparar import A, AAPT, Controle, OUT, adb, sh, veste
def tela(): return Image.open(io.BytesIO(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True, timeout=60).stdout)).convert("RGB")
for x in ("settings put secure immersive_mode_confirmations confirmed", "settings put global hide_error_dialogs 1", "settings put global heads_up_notifications_enabled 0", "svc power stayon true", "settings put global auto_time 0", "settings put global window_animation_scale 0", "settings put global transition_animation_scale 0"): sh(x)
if len(sys.argv) > 2: sh(f"wm size {sys.argv[2].split()[0]}; wm density {sys.argv[2].split()[1]}")
adb("root"); time.sleep(4); adb("wait-for-device"); sh("setprop debug.hwui.renderer skiavk"); c = Controle(); p = casa = ""
def instala(apk):
    global p, casa
    p = re.search(r"package: name='([\w.]+)'", subprocess.run([AAPT, "dump", "badging", apk], capture_output=True, text=True).stdout)[1]; casa = f"am start -W -n {p}/{A}.MainActivity"
    print(adb("install", "-r", "-g", apk, limite=240).strip()[-20:]); sh(casa); time.sleep(9)
    for t in ("23", "23", "20 20 23"): sh(f"input keyevent {t}"); time.sleep(2)
    sh(casa); time.sleep(6); sh(f"am force-stop {p}"); veste(p, "LIVING")
def vermelho(antes, agora):
    """A parte da tela coberta pelo vermelho do Android: o vermelho sobe, e o verde e o azul caem pela metade."""
    a, b = antes.resize((480, 270)), agora.resize((480, 270)); pa, pb = a.load(), b.load(); xs, ys, n = [], [], 0
    for y in range(270):
        for x in range(480):
            (r, g, z), (R, G, Z) = pa[x, y], pb[x, y]
            if R - r > 45 and G <= g + 12 and Z <= z + 12 and R > 100 and R > G * 1.25: xs.append(x); ys.append(y); n += 1
    if n < 60: return 0.0
    return (max(xs) - min(xs) + 1) * (max(ys) - min(ys) + 1) * 100 / (480 * 270)
def pedaco(nome):
    sh(f"am force-stop {p}; setprop debug.hwui.show_dirty_regions false"); sh(casa); time.sleep(10); c("right", "left"); time.sleep(1.5); quieta = tela()
    sh(f"am force-stop {p}; setprop debug.hwui.show_dirty_regions true"); sh(casa); time.sleep(10); r = {}
    for cena, ida, volta in (("para os lados", ["right"], ["left"]), ("para baixo", ["down"], ["up"])):
        v = []
        for k in ida * 3 + volta * 3:
            c(k, gap=.02); v += [vermelho(quieta, tela()) for _ in range(3)]; time.sleep(.7)
        v = sorted(x for x in v if x > 0); r[cena] = v; print("   ", nome, cena, [round(x) for x in v]); print(f"PEDAÇO {nome.ljust(6)} {cena.ljust(14)} vistos {len(v)}, do meio {v[len(v) // 2]:.0f}% da tela, de {v[0]:.0f}% a {v[-1]:.0f}%" if v else f"PEDAÇO {nome} {cena}: nenhum vermelho", flush=True)
    tela().save(OUT / f"pedaco-{nome}.png"); sh("setprop debug.hwui.show_dirty_regions false"); return r
def prepara():
    # A primeira vez na mesa tem boas-vindas: ficam para trás antes da comparação.
    sh(casa); time.sleep(4); sh(f"am start -W -n {p}/{A}.desk.DesktopActivity"); time.sleep(5); c("ok", gap=2); c("back", "back", gap=.8)
def relogio(): sh("date 122310002026.00")
# Cada passo: teclas, e uma imagem depois que a tela sossega.
def alto(n): return lambda: (sh(casa), time.sleep(1), c(*["up"] * 7, gap=.12), c(*["left"] * 7, *["right"] * n, gap=.12), c("ok", gap=2.2))
def abre(x): return lambda: (sh(casa), time.sleep(.8), sh(f"am start -W -n {p}/{A}.{x}"), time.sleep(3))
def t(*k, gap=.2): return lambda: c(*k, gap=gap)
PASSOS = [("casa", lambda: (sh(casa), time.sleep(2), c("right", "left"))), ("lado", t("right", "right")), ("lado2", t("right", "right", "right", "right")), ("volta", t(*["left"] * 6)), ("baixo", t("down", "down")), ("baixo2", t("down", "down", "right")), ("cima", t(*["up"] * 5)), ("painel", lambda: c("menu", gap=.8)), ("painel2", t("down", "right", "down")), ("fecha", lambda: c("back", gap=.7)),
          ("ajustes", alto(4)), ("ajustes2", t("down", "down", "down")), ("ajustes3", lambda: (c("right", gap=.5), c("down", "down", "down", "down"))), ("ajustes4", t("up", "up")), ("casa2", lambda: (c("back", "back", gap=.7), sh(casa), time.sleep(1))),
          ("ferramentas", abre("ui.tools.ToolsActivity")), ("ferramentas2", t("down", "down", "right")), ("2048", abre("ui.tools.ToolsActivity --es tool 2048")), ("mesa", abre("desk.DesktopActivity")), ("mesa2", t(*["right"] * 6, *["down"] * 4)), ("casa3", lambda: (sh(casa), time.sleep(1.5), c("down", "up")))]
def passa(inteira):
    sh(f"am force-stop {p}; setprop debug.hwui.use_buffer_age {'false' if inteira else 'true'}; setprop debug.hwui.use_partial_updates {'false' if inteira else 'true'}"); relogio(); sh(casa); time.sleep(12); r = {}
    for nome, faz in PASSOS:
        relogio(); faz(); time.sleep(1.6); r[nome] = tela()
    return r
def restos(a, b):
    d = ImageChops.difference(a, b).convert("L").point(lambda v: 255 if v > 24 else 0); n = d.histogram()[255]; return n * 100 / (a.width * a.height), d.getbbox(), d
for apk in sorted(pathlib.Path(sys.argv[1]).glob("*.apk")):
    try:
        # Uma vez só engana: a foto de cada quadro pode pegar o anterior. São três rodadas, e a tela do palco é conferida.
        instala(str(apk))
        for _ in range(3): pedaco(apk.stem); print("   telas:", sorted(set(re.findall(r"SurfaceView[^\n]{0,70}", sh("dumpsys SurfaceFlinger --list"))))[:4], [l[-90:] for l in sh("logcat -d -s FG:I").splitlines() if "interface em" in l][-1:])
    except Exception as e: print("PEDAÇO falhou", apk.stem, repr(e), flush=True)
    if apk.stem != "agora": adb("uninstall", p)
prepara()
um, dois, tres = passa(False), passa(True), passa(False); print("   desenho:", (re.search(r"Pipeline=.*", sh(f"dumpsys gfxinfo {p}")) or ["?"])[0].strip(), "|", " ; ".join(l[-120:] for l in adb("logcat", "-d", "-s", "FG:*").splitlines()[-3:])); ruins = 0
for nome in um:
    # Se nem duas passagens iguais dão a mesma imagem, a diferença é da tela, que anima ou mudou de conteúdo, e não da economia.
    x, caixa, d = restos(um[nome], dois[nome]); y, _, _ = restos(tres[nome], dois[nome]); z, _, _ = restos(um[nome], tres[nome])
    ruim = min(x, y) > .02 and z < .02; ruins += ruim; print(("RESTO " if ruim else "igual " if min(x, y) <= .02 else "muda  ") + nome.ljust(14), f"{x:.3f}% {y:.3f}% entre si {z:.3f}%", caixa or "")
    um[nome].save(OUT / f"r-{nome}.png")
    if ruim: dois[nome].save(OUT / f"r-{nome}-inteira.png"); d.save(OUT / f"r-{nome}-diferenca.png")
print("restos na tela:", ruins); sys.exit(1 if ruins else 0)
