"""A engrenagem do controle abre o painel do launcher, e só ele, sempre: com a TV à vontade, logo depois de ela acender, e também quando o toque chega aos dois. Isso
acontece numa TV ocupada, porque o Android só espera meio segundo pelo assistente, e nas que mandam o toque ao launcher e ao painel delas ao mesmo tempo. Na 1.7,
sobravam os dois painéis, um por cima do outro, ou nenhum. Segurar abre só o da TV."""
import sys; sys.path.insert(0, "tools"); from mao import *
TECLA = engrenagem(); print("Android", API, "| tecla:", TECLA, flush=True); calma(); sh("svc power stayon false"); instala(); com(); assistente(True); c = Controle(TECLA); time.sleep(3)
def lancavel(p): r = sh(f"cmd package resolve-activity --brief -c android.intent.category.LEANBACK_LAUNCHER {p}").strip().splitlines(); return r[-1] if r and "/" in r[-1] else None
OUTRO = next((x for p in ("com.android.vending", "com.google.android.youtube.tv", "com.android.tv.settings") if (x := lancavel(p))), None); print("o outro aplicativo:", OUTRO)
def janelas(): return int(sh(f"dumpsys window windows | grep -c 'package={P} '").strip() or 0)
def painel():
    """Na tela inicial, o nosso painel se lê. Por cima de outro aplicativo ele é uma janela do assistente, que a leitura da tela desliga: ali contam-se as janelas."""
    if frente() != P: return janelas() > NADA
    t = " ".join(textos()); return "Escurecer" in t and "Adormecer" in t
def registro(): return [l.strip()[-230:] for l in adb("logcat", "-d", "-v", "time", "-s", "FG:I", "FGTECLA:I", "FGJANELA:I").splitlines() if "beginning" not in l]
def casa():
    for _ in range(3): sh("input keyevent 4"); time.sleep(.6)
    sh(f"am start -W -n {P}/.MainActivity"); time.sleep(8)
def outro(): casa(); sh(f"am start -W -n {OUTRO}"); time.sleep(6)
def prova(o, fn, quer="nosso", onde=casa):
    # A leitura da tela desliga o assistente por um instante: por isso a pausa antes de cada toque.
    global NADA; onde(); antes = frente(); NADA = janelas(); adb("logcat", "-c"); fn(); time.sleep(5); l = registro(); f = frente(); foto("engrenagem-agora"); v = painel()
    # Num Google TV 14, a procura pela ação não acha o painel, e mesmo assim ele existe: aí quem diz é o nome da tela que abriu.
    if quer == "nenhum" and f != antes and re.search(r"dashboard|panel", sh("dumpsys activity activities | grep -E 'ResumedActivity' | head -2"), re.I): quer = "da TV"
    certo = v and f == antes if quer == "nosso" else not v and f != antes if quer == "da TV" else not v and f == antes
    if not vale(certo, f"{o}: {'só o nosso painel' if quer == 'nosso' else 'só o painel da TV' if quer == 'da TV' else 'nenhum painel'} (o nosso {'aberto' if v else 'fechado'}, na frente {f}, antes {antes})"):
        print("\n      ".join(["   registro:", *l[-26:]]), flush=True); (OUT / "engrenagem-agora.png").replace(OUT / f"engrenagem-{API}-{len(falhas)}.png")
def ocupada(fn, s=1.6):
    """O launcher fica parado, como numa TV sem fôlego, e a tecla chega enquanto isso."""
    p = sh(f"pidof {P}").split()[0]; sh(f"run-as {P} kill -STOP {p}")
    try: fn(); time.sleep(s)
    finally: sh(f"run-as {P} kill -CONT {p}")
toque = lambda: c.aperta(TECLA, gap=.05)
def aos_dois(): toque(); sh("input keyevent 83")
def dorme_e(como, espera): sh("input keyevent 82"); time.sleep(3); sh("input keyevent 223"); time.sleep(5); sh("input keyevent 224"); time.sleep(espera); como()
# Esta TV simulada tem um painel próprio?
donos = [l.strip() for a in ("com.android.tv.action.OPEN_NOTIFICATIONS_PANEL", "com.google.android.apps.tv.launcherx.DASHBOARD") for l in sh(f"cmd package resolve-activity --brief -a {a}; cmd package query-activities --brief -a {a}").splitlines() if re.fullmatch(r"[\w.]+/[\w.$]+", l.strip())]
DELA = "da TV" if donos else "nenhum"; print("o painel próprio desta TV:", donos)
prova("um toque", toque)
for i in (1, 2, 3): prova(f"um toque com a TV ocupada, vez {i}", lambda: ocupada(toque))
for i in (1, 2): prova(f"um toque que chega aos dois, vez {i}", aos_dois)
prova("segurar", lambda: c.aperta(TECLA, segura=1.1), DELA); prova("segurar com a TV ocupada", lambda: ocupada(lambda: c.aperta(TECLA, segura=1.1)), DELA)
if OUTRO:
    prova("por cima de outro aplicativo, um toque", toque, onde=outro)
    for i in (1, 2): prova(f"por cima de outro aplicativo, com a TV ocupada, vez {i}", lambda: ocupada(toque), onde=outro)
    prova("por cima de outro aplicativo, um toque que chega aos dois", aos_dois, onde=outro)
for espera in (4, 9): prova(f"{espera} s depois de acender", lambda: dorme_e(toque, espera))
prova("a TV que abre o painel dela sozinha logo depois de acender", lambda: dorme_e(lambda: sh("input keyevent 83"), 5), "nenhum")
(OUT / "engrenagem-agora.png").unlink(missing_ok=True); fim("engrenagem")
