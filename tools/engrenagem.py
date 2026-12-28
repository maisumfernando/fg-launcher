"""A engrenagem do controle, com o launcher na frente. Um toque abre o painel, sempre: também logo depois de a TV acender, e também numa TV tão ocupada que o
Android desiste de esperar pelo assistente e entrega a tecla à tela. Nesse caso, o painel abria e se fechava no mesmo toque. Segurar abre só o da TV."""
import sys; sys.path.insert(0, "tools"); from mao import *
kl = sh("cat /system/usr/keylayout/Generic.kl"); achados = {n: int(m[1], 0) for n in ("NOTIFICATION", "SETTINGS") if (m := re.search(rf"^key\s+(\w+)\s+{n}\b", kl, re.M))}; TECLA = achados.get("NOTIFICATION") or achados.get("SETTINGS")
print("Android", API, "| teclas:", achados, flush=True); calma(); sh("svc power stayon false"); instala(); com(); assistente(True); c = Controle(TECLA); time.sleep(3)
def painel(): t = " ".join(textos()); return "Escurecer" in t and "Adormecer" in t
def registro(): return [l.strip()[-230:] for l in adb("logcat", "-d", "-v", "time", "-s", "FG:I", "FGTECLA:I", "FGJANELA:I").splitlines() if "beginning" not in l]
def casa(): sh(f"am start -W -n {P}/.MainActivity"); time.sleep(2); sh("input keyevent 4"); time.sleep(8)
def prova(o, fn, quer=True):
    # A leitura da tela desliga o assistente por um instante: por isso a pausa antes de cada toque.
    casa(); adb("logcat", "-c"); fn(); time.sleep(3.5); l = registro(); v = painel(); f = frente()
    if not vale(v == quer, f"{o}: {'o painel está aberto' if quer else 'o painel do launcher não abriu junto'} ({v}, na frente {f})"): print("\n      ".join(["   registro:", *l[-26:]]), flush=True); foto(f"engrenagem-{API}-{len(falhas)}")
    return v
def ocupada(s, fn):
    """O launcher fica parado por [s] segundos, como numa TV sem fôlego, e a tecla chega enquanto isso."""
    p = sh(f"pidof {P}").split()[0]; sh(f"run-as {P} kill -STOP {p}")
    try: fn(); time.sleep(s)
    finally: sh(f"run-as {P} kill -CONT {p}")
toque = lambda: c.aperta(TECLA)
for i in range(3): prova(f"um toque, vez {i + 1}", toque)
for i in range(4): prova(f"um toque com a TV ocupada, vez {i + 1}", lambda: ocupada(1.6, toque)); print("     a tela também recebeu a tecla:", any("na tela inicial" in l for l in registro()), flush=True)
for i in range(2): prova(f"segurar com a TV ocupada, vez {i + 1}", lambda: ocupada(1.6, lambda: c.aperta(TECLA, segura=1.1)), quer=False); sh("input keyevent 4"); time.sleep(1); sh("input keyevent 4")
def dorme_e(como, espera):
    sh("input keyevent 82"); time.sleep(3); sh("input keyevent 223"); time.sleep(5); sh("input keyevent 224"); time.sleep(espera); como()
for espera in (4, 7, 10):
    prova(f"{espera} s depois de acender, pelo controle", lambda: dorme_e(toque, espera)); prova(f"{espera} s depois de acender, sem passar pelo assistente", lambda: dorme_e(lambda: sh("input keyevent 83"), espera))
fim("engrenagem")
