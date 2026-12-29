"""Compara versões do launcher na mesma TV emulada, uma depois da outra e em duas voltas: quanto cada tela custa ao processador, quanto
demora cada quadro e quantos passam do tempo. O emulador não tem a placa de vídeo da TV: o que vale é a comparação, e não o número solto."""
import json, os, pathlib, re, subprocess, sys, time
OUT = pathlib.Path("telas"); OUT.mkdir(exist_ok=True); A = "com.fglauncher.app"
def adb(*a, limite=120): return subprocess.run(["adb", *a], capture_output=True, timeout=limite).stdout.decode("utf-8", "replace")
def sh(c, limite=120): return adb("shell", c, limite=limite)
def foto(n): (OUT / f"{n}.png").write_bytes(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True, timeout=60).stdout)
class Controle:
    C = {"home": 172, "back": 158, "up": 103, "down": 108, "left": 105, "right": 106, "ok": 353, "menu": 139}
    def __init__(s): s.liga()
    def liga(s):
        s.p = subprocess.Popen(["adb", "shell", "uinput", "-"], stdin=subprocess.PIPE, stdout=subprocess.DEVNULL); s.diz({"id": 1, "command": "register", "name": "Controle", "vid": 6353, "pid": 11330, "bus": "bluetooth", "configuration": [{"type": 100, "data": [1]}, {"type": 101, "data": list(s.C.values())}]}); time.sleep(2)
    def diz(s, o):
        try: s.p.stdin.write((json.dumps(o) + "\n").encode()); s.p.stdin.flush()
        except BrokenPipeError: print("o controle caiu e foi ligado de novo:", (s.p.poll(), sh("uptime").strip()), flush=True); adb("wait-for-device"); time.sleep(3); s.liga(); s.p.stdin.write((json.dumps(o) + "\n").encode()); s.p.stdin.flush()
    def __call__(s, *ks, gap=.13, hold=.04):
        for k in ks:
            for v, t in ((1, hold), (0, gap)): s.diz({"id": 1, "command": "inject", "events": [1, s.C[k], v, 0, 0, 0]}); time.sleep(t)
def tela_de_tv():
    """As imagens que dão acesso de dono, com que se veste a casa como a de quem usa, são de telefone: ganham o tamanho de uma TV Full HD."""
    if "leanback" not in sh("pm list features"): sh("wm size 1920x1080; wm density 320; settings put system accelerometer_rotation 0; settings put system user_rotation 0"); time.sleep(4)
def pid(p): return sh(f"pidof {p}").split()[0]
def cpu(p):
    """Milésimos de segundo de processador, no total e nas duas linhas que desenham."""
    i = pid(p); r = {"todo": 0, "tela": 0, "placa": 0}
    for l in sh(f"cat /proc/{i}/stat; for t in /proc/{i}/task/*; do cat $t/stat; done").splitlines():
        m = re.match(r"(\d+) \((.*)\) \S (.*)", l)
        if not m: continue
        f = m[3].split(); ms = (int(f[10]) + int(f[11])) * 10
        if "todo_" not in r and m[1] == i and not r.get("visto"): r["todo"] = ms; r["visto"] = 1
        elif m[1] == i: r["tela"] = ms
        elif m[2] == "RenderThread": r["placa"] += ms
    return r
def quadros(p, vistos):
    raw = sh(f"dumpsys gfxinfo {p} framestats"); 
    for block in re.findall(r"---PROFILEDATA---(.*?)---PROFILEDATA---", raw, re.S):
        rows = [l.rstrip(",").split(",") for l in block.strip().splitlines()]
        if len(rows) < 2: continue
        col = {n: i for i, n in enumerate(rows[0])}
        for r in rows[1:]:
            try:
                g = lambda n: int(r[col[n]])
                if g("Flags") != 0 or g("FrameCompleted") <= 0: continue
                vistos[g("IntendedVsync")] = ((g("SyncQueued") - g("HandleInputStart")) / 1e6, (g("FrameCompleted") - g("SyncStart")) / 1e6, (g("FrameCompleted") - g("IntendedVsync")) / 1e6)
            except (KeyError, ValueError, IndexError): pass
    m = re.search(r"Total frames rendered: (\d+)", raw); return int(m[1]) if m else 0
def q(v, f): v = sorted(v); return round(v[min(len(v) - 1, int(len(v) * f))], 1) if v else None
def fila():
    """Espera os toques que a TV ainda não entregou, e diz quanto esperou. Num aparelho lento eles se acumulam, e o Voltar de uma tela acabava fechando a seguinte."""
    t = time.time()
    while time.time() - t < 25 and re.search(r"(Inbound|Outbound|Wait)Queue: length=[1-9]", sh("dumpsys input").split("last ANR")[0]): time.sleep(.1)
    return round(time.time() - t, 1)
def frente(): m = re.search(r"ResumedActivity[=:].*?u0 [\w.]+/([\w.]+)", sh("dumpsys activity activities | grep ResumedActivity | head -2")); return m[1].split(".")[-1] if m else "?"
def cena(p, passos, vezes=1, antes=.4):
    sh(f"dumpsys gfxinfo {p} reset"); time.sleep(antes); a = cpu(p); t = time.time(); v = {}; n = 0
    for _ in range(vezes): passos(); n = quadros(p, v)
    dt = time.time() - t; b = cpu(p); atraso = fila(); ui = [x[0] for x in v.values()]; gp = [x[1] for x in v.values()]
    return {"quadros": n, "amostra": len(v), "ui50": q(ui, .5), "ui90": q(ui, .9), "ui99": q(ui, .99), "ui_mais_de_8": round(100 * sum(x > 8 for x in ui) / max(1, len(ui))), "placa50": q(gp, .5), "placa90": q(gp, .9), "cpu_tela": b["tela"] - a["tela"], "cpu_placa": b["placa"] - a["placa"], "cpu_todo": b["todo"] - a["todo"], "s": round(dt, 1), "fila": atraso, "frente": frente()}
FILEIRAS = [("favorites", "Favoritos", "FAVORITES"), ("recents", "Abertos recentemente", "RECENTS"), ("shortcuts", "Atalhos", "SHORTCUTS"), ("inputs", "Entradas", "INPUTS")]
def veste(p, fundo="PHOTO"):
    """Uma casa cheia, como a de quem usa: foto de fundo, muitos aplicativos e três grupos."""
    alvo = f"/data/data/{p}/files/config.json"; apps = []
    for l in sh("cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.LAUNCHER; cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.LEANBACK_LAUNCHER").splitlines():
        m = re.match(r"\s+([\w.]+)/", l); m and m[1] not in apps and m[1] != p and apps.append(m[1])
    k = json.loads(sh(f"cat {alvo}") or "{}"); k["ambient"] = fundo; k["calmAfter"] = 0; k["favorites"] = apps[:10]; k["onboarded"] = True; k["rowsWatch"] = True; k["updates"] = "MANUAL";  # o aviso de versão nova põe um botão a mais no alto, e as setas cairiam noutro lugar
    k["photoEvery"] = 120; k["photoSeconds"] = 0  # a foto não troca no meio de uma cena
    k["rows"] = [{"id": i, "title": t, "kind": x} for i, t, x in FILEIRAS] + [{"id": f"g{n}", "title": f"Grupo {n}", "kind": "GROUP", "apps": apps[n:] + apps[:n]} for n in (1, 2, 3)]
    pathlib.Path("/tmp/config.json").write_text(json.dumps(k)); adb("push", "/tmp/config.json", "/data/local/tmp/c.json"); sh(f"cat /data/local/tmp/c.json > {alvo}; rm -f /data/data/{p}/files/config.anterior.json"); print("   aplicativos:", len(apps), flush=True)
FRACA = bool(os.environ.get("FRACA"))
def aperta_o_passo():
    """Uma TV fraca: o emulador inteiro, com a placa de vídeo que ele imita, divide um pedaço de um processador. O aparelho liga na velocidade normal."""
    if not FRACA: return
    q = os.environ["FRACA"]; r = subprocess.run(["sudo", "bash", "-c", f"mkdir -p /sys/fs/cgroup/fraca; echo '{q}' > /sys/fs/cgroup/fraca/cpu.max; for p in $(pgrep -f 'qemu-system|emulator/'); do echo $p > /sys/fs/cgroup/fraca/cgroup.procs; done; cat /sys/fs/cgroup/fraca/cpu.max; wc -l < /sys/fs/cgroup/fraca/cgroup.procs"], capture_output=True, text=True); print("velocidade da TV fraca:", r.stdout.split(), r.stderr[-200:], "|", sh("free -m | head -2; nproc").split(), flush=True)
def memoria(p):
    raw = sh(f"dumpsys meminfo -d {p}"); print("\n".join(l for l in raw.splitlines() if re.search(r"\d", l) and re.search(r"Heap|Stack|mmap|Dalvik|TOTAL|\.(Large|Zygote|NonMoving|LOS|App|Boot|LinearAlloc|JITCache)|Ashmem|dev|Unknown|Views|ViewRootImpl|Activities|ViewRoot", l))[:3800], flush=True); f = lambda r: int((re.search(r, raw) or [0, 0])[1]) // 1024
    return {"total": f(r"TOTAL(?: PSS)?:?\s+(\d+)"), "java": f(r"Java Heap:\s+(\d+)"), "nativa": f(r"Native Heap:\s+(\d+)"), "codigo": f(r"Code:\s+(\d+)"), "graficos": f(r"Graphics:\s+(\d+)"), "outras": f(r"Private Other:\s+(\d+)")}
def renasce(p, casa):
    """O sistema encerrou o launcher para dar memória a outro aplicativo, e a pessoa aperta Início."""
    tempos = []
    for _ in range(4):
        sh("am start -W -a android.settings.SETTINGS"); time.sleep(4); sh(f"kill -9 $(pidof {p}); sync; echo 3 > /proc/sys/vm/drop_caches"); time.sleep(3)
        s = sh(casa); tempos.append(int((re.search(r"WaitTime: (\d+)", s) or [0, 0])[1])); time.sleep(6)
    return sorted(tempos)
def compila(p, nome, casa):
    """Como cada versão pede à TV: até a 1.6, tudo; daqui em diante, só o que está na lista. COMPILA=nada é a TV que acabou de receber o arquivo."""
    como = os.environ.get("COMPILA") or ("speed" if nome <= "1.6" else "speed-profile"); t = time.time()
    # A lista chega ao Android pelas mãos do launcher, alguns segundos depois da primeira abertura.
    if como != "speed": sh(casa); time.sleep(14); sh(f"am force-stop {p}")
    if como != "nada": print("   compilação:", como, sh(f"cmd package compile -m {como} -f {p}", 400).strip(), f"{time.time() - t:.0f} s", flush=True)
    print("   compilado:", re.findall(r"arm\S*: .*|x86\S*: .*", (re.search(rf"\[{re.escape(p)}\]\n(?:.*\n){{0,6}}", sh("dumpsys package dexopt") + "\n") or [""])[0])[:2], "| no disco:", sh(f"ls -l $(dirname $(pm path {p} | cut -d: -f2))/oat/*/").split()[-20:], flush=True)
def mede(nome, apk, volta):
    p = re.search(r"package: name='([\w.]+)'", subprocess.run([AAPT, "dump", "badging", apk], capture_output=True, text=True).stdout)[1]
    print("==", nome, p, adb("install", "-r", "-g", apk, limite=240).strip()[-20:], flush=True); r = {}
    casa = f"am start -W -n {p}/{A}.MainActivity"; compila(p, nome, casa); sh(casa); time.sleep(9)
    for t in ("23", "23", "20 20 23"): sh(f"input keyevent {t}"); time.sleep(2)
    if COM: sh(f"settings put secure enabled_accessibility_services {p}/{A}.system.HelperService; settings put secure accessibility_enabled 1"); time.sleep(2)
    sh(casa); time.sleep(2); sh(f"am force-stop {p}"); veste(p); time.sleep(1); s = sh(casa); r["abertura"] = int((re.search(r"TotalTime: (\d+)", s) or [0, 0])[1])
    # Parar o aplicativo à força desliga o assistente: ele volta agora.
    if COM: sh(f"settings put secure enabled_accessibility_services {p}/{A}.system.HelperService; settings put secure accessibility_enabled 1")
    time.sleep(14); foto(f"{nome}-{volta}-casa"); print("   assistente:", "HelperService" in sh("dumpsys accessibility | grep -A3 'Bound services'"), flush=True)
    r["parado"] = cena(p, lambda: time.sleep(6)); c("right", "left"); time.sleep(1)
    r["para os lados"] = cena(p, lambda: c(*["right"] * 5, *["left"] * 5), 5)
    r["cima e baixo"] = cena(p, lambda: c(*["down"] * 5, *["up"] * 5, gap=.2), 4)
    r["segurando a seta"] = cena(p, lambda: (c("right", hold=1.2, gap=.3), c("left", hold=1.2, gap=.3)), 4); foto(f"{nome}-{volta}-foco")
    r["painel"] = cena(p, lambda: (c("menu", gap=.7), c("down", "right", "down", "left"), c("back", gap=.5)), 4)
    if FRACA:
        r["parado 40 s"] = cena(p, lambda: time.sleep(40)); r["memoria"] = memoria(p); sh("am start -W -a android.settings.SETTINGS"); time.sleep(8); r["no fundo 40 s"] = cena(p, lambda: time.sleep(40)); r["memoria no fundo"] = memoria(p); sh(casa); time.sleep(3)
    r["memoria_mb"] = int((re.search(r"TOTAL(?: PSS)?:?\s+(\d+)", sh(f"dumpsys meminfo {p}")) or [0, 0])[1]) // 1024
    # Os botões do alto: papel de parede é o segundo, e ajustes, o quinto.
    def alto(n): sh(casa); time.sleep(1.5); c(*["up"] * 7, gap=.15); c(*["left"] * 7, *["right"] * n, gap=.15); c("ok", gap=2.5)
    if nome != "1.1" and not os.environ.get("SO_INICIO"):
        alto(4); foto(f"{nome}-{volta}-ajustes"); r["ajustes"] = cena(p, lambda: (c(*["down"] * 6), c("right", gap=.4), c(*["down"] * 5, *["up"] * 5), c("back", gap=.4), c(*["up"] * 6)), 2); c("back", "back", gap=.6)
        fila(); alto(1); time.sleep(3); foto(f"{nome}-{volta}-galeria"); r["galeria"] = cena(p, lambda: c(*["down"] * 4, *["right"] * 4, *["down"] * 4, *["up"] * 8, gap=.2), 2); c("back", "back", gap=.6); fila()
        sh(casa); time.sleep(1); c(*["up"] * 7, gap=.12); c("down", gap=.3); c(*["right"] * 16, gap=.08); c("ok", gap=2); foto(f"{nome}-{volta}-aplicativos"); r["aplicativos"] = cena(p, lambda: c(*["right"] * 4, *["down"] * 3, *["up"] * 3, *["left"] * 4), 3); c("back", gap=.6); fila()
        if FRACA: r["renasce"] = renasce(p, casa)
        for n, x, teclas in () if FRACA else (("ferramentas", "ui.tools.ToolsActivity", ["down"] * 4 + ["right"] * 3 + ["left"] * 3 + ["up"] * 4), ("jogo 2048", "ui.tools.ToolsActivity --es tool 2048", ["down", "right", "down", "left"] * 5), ("mesa", "desk.DesktopActivity", ["down", "right", "down", "left"] * 5)):
            sh(casa); time.sleep(1); sh(f"am start -W -n {p}/{A}.{x}"); time.sleep(4); n == "mesa" and c("ok", gap=2); foto(f"{nome}-{volta}-{n.replace(' ', '-')}"); r[n] = cena(p, lambda: c(*teclas), 3); c("back", "back", gap=.6); fila()
    print("   desenho:", (re.search(r"Pipeline=.*", sh(f"dumpsys gfxinfo {p}")) or ["?"])[0].strip(), "|", " ; ".join(l[-150:] for l in adb("logcat", "-d", "-s", "FG:*").splitlines()[-4:]), flush=True)
    sh(f"am force-stop {p}"); adb("uninstall", p); return r
COM = __import__("os").environ.get("ASSISTENTE", "1") == "1"
AAPT = sorted(pathlib.Path(__import__("os").environ["ANDROID_HOME"], "build-tools").iterdir())[-1] / "aapt2"
if __name__ == "__main__":
    for x in ("settings put secure immersive_mode_confirmations confirmed", "settings put global hide_error_dialogs 1", "settings put global heads_up_notifications_enabled 0", "settings put global package_verifier_enable 0", "svc power stayon true"): sh(x)
    if len(sys.argv) > 2: sh(f"wm size {sys.argv[2].split()[0]}; wm density {sys.argv[2].split()[1]}")
    adb("root"); time.sleep(4); adb("wait-for-device")
    aperta_o_passo()
    if os.environ.get("DESENHO"): sh(f"setprop debug.hwui.renderer {os.environ['DESENHO']}")
    print("com o assistente do controle" if COM else "sem o assistente", "|", sh("dumpsys SurfaceFlinger | grep -o -m1 EGL_EXT_buffer_age").strip() or "sem idade de quadro", "|", sh("wm size; wm density").strip().replace("\n", " ")); c = Controle(); lista = sorted(pathlib.Path(sys.argv[1]).glob("*.apk")); tudo = {}
    for volta in (1, 2):
        for a in (lista if volta == 1 else lista[::-1]):
            try: tudo.setdefault(a.stem, []).append(mede(a.stem, str(a), volta))
            except Exception as e: print("falhou", a.stem, repr(e), flush=True)
    for cena_ in ("parado", "parado 40 s", "no fundo 40 s", "para os lados", "cima e baixo", "segurando a seta", "painel", "ajustes", "galeria", "aplicativos", "ferramentas", "jogo 2048", "mesa"):
        print("\nCENA", cena_)
        for n, rs in tudo.items():
            rs = [r[cena_] for r in rs if cena_ in r]
            if rs: print("  ", n.ljust(10), "  ".join(f"{k}={'/'.join(str(r[k]) for r in rs)}" for k in rs[0]))
    for k in ("abertura", "renasce", "memoria_mb", "memoria", "memoria no fundo"): print("\n" + k, {n: [r.get(k) for r in rs] for n, rs in tudo.items()})
    print("JSON", json.dumps(tudo))
