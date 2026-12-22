"""Mede a fluidez do launcher num Android TV emulado em 4K: quadros, tempo por quadro e atrasos em cada cena."""
import json, re, subprocess, sys, time

def adb(*a, t=120):
    return subprocess.run(["adb", *a], capture_output=True, text=True, timeout=t).stdout

def sh(c, t=120): return adb("shell", c, t=t)

def ms(a, b): return (b - a) / 1e6

def stats(pkg):
    raw = sh(f"dumpsys gfxinfo {pkg} framestats")
    head = {}
    for k, r in {"quadros": r"Total frames rendered: (\d+)", "atrasados": r"Janky frames: (\d+)", "p50": r"50th percentile: (\d+)ms", "p90": r"90th percentile: (\d+)ms", "p99": r"99th percentile: (\d+)ms", "gpu50": r"50th gpu percentile: (\d+)ms", "gpu90": r"90th gpu percentile: (\d+)ms"}.items():
        m = re.search(r, raw); head[k] = int(m.group(1)) if m else None
    ui, rt = [], []
    for block in re.findall(r"---PROFILEDATA---(.*?)---PROFILEDATA---", raw, re.S):
        rows = [l.split(",") for l in block.strip().splitlines()]
        if not rows: continue
        col = {n: i for i, n in enumerate(rows[0])}
        for r in rows[1:]:
            try:
                if int(r[col["Flags"]]) != 0: continue
                g = lambda n: int(r[col[n]])
                ui.append(ms(g("HandleInputStart"), g("SyncQueued"))); rt.append(ms(g("SyncStart"), g("FrameCompleted")))
            except (KeyError, ValueError, IndexError): pass
    def p(v, q): v = sorted(v); return round(v[min(len(v) - 1, int(len(v) * q))], 1) if v else None
    head.update(ui50=p(ui, .5), ui90=p(ui, .9), render50=p(rt, .5), render90=p(rt, .9), amostra=len(ui))
    return head

def scene(pkg, run):
    sh(f"dumpsys gfxinfo {pkg} reset"); t = time.time(); run(); s = stats(pkg); s["segundos"] = round(time.time() - t, 1); return s

def keys(seq, gap=0.0):
    for k in seq:
        sh(f"input keyevent {k}")
        if gap: time.sleep(gap)

L, R, U, D, OK, BACK, HOME = 21, 22, 19, 20, 23, 4, 3

def main(pkg, name, config):
    sh(f"am force-stop {pkg}"); sh(f"am start -W -n {pkg}/com.fglauncher.app.MainActivity"); time.sleep(6)
    d = f"/data/data/{pkg}/files"; own = sh(f"stat -c %U {d}").strip()
    sh(f"am force-stop {pkg}"); open("/tmp/config.json", "w").write(json.dumps(config)); adb("push", "/tmp/config.json", f"{d}/config.json"); sh(f"chown {own}:{own} {d}/config.json; rm -f {d}/config.anterior.json; restorecon {d}/config.json")
    out = {}
    start = sh(f"am start -W -n {pkg}/com.fglauncher.app.MainActivity"); m = re.search(r"TotalTime: (\d+)", start); out["abertura_ms"] = int(m.group(1)) if m else None
    time.sleep(14)
    shot = lambda n: subprocess.run(f"adb exec-out screencap -p > telas/{name}-{n}.png", shell=True)
    shot("inicio")
    # Sem acesso de administrador não dá para gravar a configuração: passa pelas três telas do primeiro uso.
    for _ in range(3): keys([OK]); time.sleep(3)
    time.sleep(9); shot("casa")
    out["parado"] = scene(pkg, lambda: time.sleep(8))
    keys([R, L]); time.sleep(1)
    out["para_os_lados"] = scene(pkg, lambda: keys([R] * 6 + [L] * 6 + [R] * 6 + [L] * 6))
    out["cima_e_baixo"] = scene(pkg, lambda: keys([U, D, D, U] * 6))
    keys([U] * 5 + [D]); time.sleep(4); shot("depois")
    out["abrir_e_voltar"] = scene(pkg, lambda: keys([82, BACK, 84, BACK] * 4, 0.35))
    keys([82]); time.sleep(1.5); shot("painel"); keys([BACK, 84]); time.sleep(1.5); shot("busca"); keys([BACK]); time.sleep(1.5); shot("fim")
    out["memoria_kb"] = int((re.search(r"TOTAL(?: PSS)?:?\s+(\d+)", sh(f"dumpsys meminfo {pkg}")) or [0, 0])[1])
    print("FLUIDEZ " + name + " " + json.dumps(out, ensure_ascii=False), flush=True)
    for k, v in out.items():
        if isinstance(v, dict): print("FLUIDEZ", name.ljust(8), k.ljust(14), " ".join(f"{a}={b}" for a, b in v.items()), flush=True)

if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2], json.loads(sys.argv[3]) if len(sys.argv) > 3 else {"onboarded": True, "language": "pt-BR", "calmAfter": 0, "homeGuard": False, "clickSound": False})
