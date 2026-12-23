"""Repintar só o pedaço que mudou é mais leve, mas um erro ali deixa restos na tela. Passa pelas mesmas telas duas vezes, com e sem essa
economia, na TV de 4K emulada, e compara as imagens ponto por ponto: têm de ser iguais. Uso: repintura.py APLICATIVO [LARGURAxALTURA DENSIDADE]"""
import io, re, subprocess, sys, time
from PIL import Image, ImageChops
from comparar import A, AAPT, Controle, OUT, adb, sh, veste
def tela(): return Image.open(io.BytesIO(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True, timeout=60).stdout)).convert("RGB")
p = re.search(r"package: name='([\w.]+)'", subprocess.run([AAPT, "dump", "badging", sys.argv[1]], capture_output=True, text=True).stdout)[1]
for x in ("settings put secure immersive_mode_confirmations confirmed", "settings put global hide_error_dialogs 1", "settings put global heads_up_notifications_enabled 0", "svc power stayon true", "settings put global auto_time 0", "settings put global window_animation_scale 0", "settings put global transition_animation_scale 0"): sh(x)
if len(sys.argv) > 2: sh(f"wm size {sys.argv[2].split()[0]}; wm density {sys.argv[2].split()[1]}")
adb("root"); time.sleep(4); adb("wait-for-device"); sh("setprop debug.hwui.renderer skiavk"); c = Controle(); casa = f"am start -W -n {p}/{A}.MainActivity"
print(adb("install", "-r", "-g", sys.argv[1], limite=240).strip()[-20:]); sh(casa); time.sleep(9)
for t in ("23", "23", "20 20 23"): sh(f"input keyevent {t}"); time.sleep(2)
sh(casa); time.sleep(6); sh(f"am force-stop {p}"); veste(p)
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
um, dois, tres = passa(False), passa(True), passa(False); print("   desenho:", (re.search(r"Pipeline=.*", sh(f"dumpsys gfxinfo {p}")) or ["?"])[0].strip(), "|", " ; ".join(l[-120:] for l in adb("logcat", "-d", "-s", "FG:*").splitlines()[-3:])); ruins = 0
for nome in um:
    # Se nem duas passagens iguais dão a mesma imagem, a diferença é da tela, que anima ou mudou de conteúdo, e não da economia.
    x, caixa, d = restos(um[nome], dois[nome]); y, _, _ = restos(tres[nome], dois[nome]); z, _, _ = restos(um[nome], tres[nome])
    ruim = min(x, y) > .02 and z < .02; ruins += ruim; print(("RESTO " if ruim else "igual " if min(x, y) <= .02 else "muda  ") + nome.ljust(14), f"{x:.3f}% {y:.3f}% entre si {z:.3f}%", caixa or "")
    um[nome].save(OUT / f"r-{nome}.png")
    if ruim: dois[nome].save(OUT / f"r-{nome}-inteira.png"); d.save(OUT / f"r-{nome}-diferenca.png")
print("restos na tela:", ruins); sys.exit(1 if ruins else 0)
