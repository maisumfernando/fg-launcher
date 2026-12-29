"""O que pesa no painel rápido? O mesmo aplicativo, a mesma casa e as mesmas teclas do medidor de fluidez, tirando do desenho um pedaço de cada vez ([Cut]).
Também mede quanto da tela é repintado a cada passo. Só para diagnóstico: nada disto vai para uma versão. Uso: painel.py PASTA [LARGURAxALTURA DENSIDADE]"""
import io, json, os, pathlib, re, subprocess, sys, time
from PIL import Image, ImageChops
from comparar import A, AAPT, Controle, OUT, adb, cena, foto, sh, veste, tela_de_tv
CASOS = [("como está", ""), ("realce recortado", "recorte"), ("realce e painel recortados", "recorte,bloco"), ("tudo atrás numa imagem só", "juntos"), ("os três consertos", "juntos,recorte,bloco"), ("como está, de novo", "")]
if os.environ.get("CASOS"): CASOS = [x for x in CASOS if x[0] in os.environ["CASOS"].split(";")]
for x in ("settings put secure immersive_mode_confirmations confirmed", "settings put global hide_error_dialogs 1", "settings put global heads_up_notifications_enabled 0", "settings put global package_verifier_enable 0", "svc power stayon true"): sh(x)
adb("root"); time.sleep(4); adb("wait-for-device")
if len(sys.argv) > 2: sh(f"wm size {sys.argv[2].split()[0]}; wm density {sys.argv[2].split()[1]}")
tela_de_tv()
if os.environ.get("DESENHO"): sh(f"setprop debug.hwui.renderer {os.environ['DESENHO']}")
c = Controle(); apk = str(next(pathlib.Path(sys.argv[1]).glob("*.apk"))); p = re.search(r"package: name='([\w.]+)'", subprocess.run([AAPT, "dump", "badging", apk], capture_output=True, text=True).stdout)[1]; casa = f"am start -W -n {p}/{A}.MainActivity"
print(adb("install", "-r", "-g", apk, limite=240).strip()[-20:], sh(f"cmd package compile -m speed -f {p}", 400).strip(), flush=True); sh(casa); time.sleep(9)
for t in ("23", "23", "20 20 23"): sh(f"input keyevent {t}"); time.sleep(2)
sh(casa); time.sleep(3); sh(f"am force-stop {p}"); veste(p)
# Sempre a mesma foto, para comparar as telas ponto a ponto.
LAGO = "\x1f".join(["pkungsleden", "Lago", "autor", "CC BY 4.0", "file:///android_asset/paisagens/mini/kungsleden.webp", "file:///android_asset/paisagens/kungsleden.webp"])
k = json.loads(pathlib.Path("/tmp/config.json").read_text()); k["photoPinned"] = LAGO; pathlib.Path("/tmp/config.json").write_text(json.dumps(k)); adb("push", "/tmp/config.json", "/data/local/tmp/c.json"); sh(f"cat /data/local/tmp/c.json > /data/data/{p}/files/config.json"); sh(casa); time.sleep(20)
def abre(corte):
    sh(f"am force-stop {p}; settings put global fg_corte '{corte or 'nada'}'"); sh(casa); time.sleep(9); c("right", "right", "left", "left"); time.sleep(1.2); c("menu", gap=2)
def pontos(): return Image.open(io.BytesIO(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True, timeout=60).stdout)).convert("RGB")
def vermelho(antes, agora):
    a, b = antes.resize((480, 270)), agora.resize((480, 270)); pa, pb = a.load(), b.load(); xs, ys = [], []
    for y in range(270):
        for x in range(480):
            (r, g, z), (R, G, Z) = pa[x, y], pb[x, y]
            if R - r > 45 and G <= g + 12 and Z <= z + 12 and R > 100 and R > G * 1.25: xs.append(x); ys.append(y)
    return (max(xs) - min(xs) + 1) * (max(ys) - min(ys) + 1) * 100 / (480 * 270) if len(xs) >= 60 else 0.0
def compara(n, a, b):
    """Diferença entre duas telas iguais, sem o relógio de cada uma."""
    for im in (a, b):
        w, h = im.size
        for x0, y0, x1, y1 in ((0, 0, .36, .62), (.60, 0, .84, .22)): im.paste((0, 0, 0), (int(w * x0), int(h * y0), int(w * x1), int(h * y1)))
    d = ImageChops.difference(a, b).convert("L"); t = d.histogram(); print(f"IGUAL {n}: pior ponto {max(i for i, v in enumerate(t) if v)}, {sum(t[13:]) * 100 / sum(t):.4f}% acima de 12, onde {d.point(lambda v: 255 if v > 12 else 0).getbbox()}", flush=True)
MEDIDOR = ["down", "down", "down", "right", "up", "up", "up", "left"]; tudo = {}
def lado(): c(*["right", "left"] * 6, gap=.17)
def medidor(): c(*MEDIDOR * 3, gap=.17)
def rola(): c(*["down"] * 8, *["up"] * 8, gap=.17)
def casa_lado(): c(*["right"] * 5, *["left"] * 5, gap=.17)
def casa_baixo(): c(*["down"] * 4, *["up"] * 4, gap=.2)
for volta in (1, 2):
    for nome, corte in (CASOS if volta == 1 else CASOS[::-1]):
        try:
            abre(corte); volta == 1 and foto(f"painel-{CASOS.index((nome, corte)):02d}-{(corte or 'inteiro').replace(',', '-')[:40]}")
            for k, f in (("lado", lado), ("medidor", medidor), ("rolando", rola)):
                r = cena(p, f, 2); tudo.setdefault(k, {}).setdefault(nome, []).append(r)
            c("back", gap=1)
            for k, f in (("tela inicial, lados", casa_lado), ("tela inicial, baixo", casa_baixo)): r = cena(p, f, 2); tudo.setdefault(k, {}).setdefault(nome, []).append(r)
            print("  ", volta, nome, {k: tudo[k][nome][-1]["placa50"] for k in tudo}, flush=True)
        except Exception as e: print("falhou", nome, repr(e), flush=True)
def m(l): l = [x for x in l if x is not None]; return sum(l) / len(l) if l else 0
for k in tudo:
    base = m([r["placa50"] for n in ("como está", "como está, de novo") for r in tudo[k].get(n, [])]); print(f"\nCENA {k}: por quadro, na placa e na linha que a comanda")
    for n, rs in tudo[k].items():
        v = m([r["placa50"] for r in rs]); print(f"   {n.ljust(28)} {v:6.1f} ms ({(v / base - 1) * 100 if base else 0:+5.0f}%)  os piores {m([r['placa90'] for r in rs]):6.1f}  tela {m([r['ui50'] for r in rs]):4.1f}/{m([r['ui90'] for r in rs]):5.1f}  processador por quadro: placa {m([r['cpu_placa'] / max(1, r['quadros']) for r in rs]):5.1f}, tela {m([r['cpu_tela'] / max(1, r['quadros']) for r in rs]):4.1f}  quadros {[r['quadros'] for r in rs]}  cada volta {[r['placa50'] for r in rs]}")
print("\nJSON", json.dumps(tudo)); print("desenho:", (re.search(r"Pipeline=.*", sh(f"dumpsys gfxinfo {p}")) or ["?"])[0].strip(), "|", sh("dumpsys SurfaceFlinger | grep -o -m1 EGL_EXT_buffer_age").strip() or "sem idade de quadro", flush=True)
# Quanto da tela o Android repinta a cada passo: o vermelho que ele mesmo põe no pedaço refeito.
base = {}
for nome, corte in CASOS[:-1]:
    try:
        sh("setprop debug.hwui.show_dirty_regions false"); abre(corte); quieta = pontos()
        # A mesma tela, parada, com e sem o conserto: o painel recém-aberto, com o realce noutro lugar, e depois de rolar.
        for passo, t in (("aberto", []), ("andou", ["down", "down", "right"]), ("rolou", ["down"] * 5)):
            c(*t, gap=.25); time.sleep(1.5); im = pontos()
            if corte: compara(f"{nome}, {passo}", base[passo].copy(), im)
            else: base[passo] = im
        sh("setprop debug.hwui.show_dirty_regions true"); abre(corte)
        for onde, teclas in (("no painel, lados", ["right", "left"] * 4), ("no painel, baixo", ["down", "down", "up", "up"] * 2)):
            v = []
            for t in teclas:
                c(t, gap=.02); v += [vermelho(quieta, pontos()) for _ in range(3)]; time.sleep(.6)
            v = sorted(x for x in v if x > 0); print(f"PEDAÇO {nome}, {onde}: vistos {len(v)}, do meio {v[len(v) // 2]:.0f}% da tela" if v else f"PEDAÇO {nome}, {onde}: nenhum vermelho", [round(x) for x in v], flush=True); pontos().save(OUT / f"pedaco-{(corte or 'inteiro').replace(',', '-')}-{onde[-5:]}.png")
        c("back", gap=1); quieta = None; time.sleep(1)
    except Exception as e: print("PEDAÇO falhou", nome, repr(e), flush=True)
sh("setprop debug.hwui.show_dirty_regions false")
