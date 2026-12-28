"""Os céus do papel de parede do tempo, desenhados aqui como a TV os desenha, para ver e medir sem TV nem emulador. Lê o desenho de assets/arte/tempo.glsl, as
cores de core/Sky.kt e o movimento de ui/kit/LiveWall.kt. Grava ceus.png, com cada céu parado e em dois instantes do movimento. Reprova o céu que não anda, o
que anda aos saltos fora da chuva e aquele em que a letra branca se perderia. Precisa de moderngl, numpy, pillow e do EGL do Mesa. Uso: python3 tools/ceus.py [saida.png]"""
import math, pathlib, re, sys
import moderngl, numpy as np
from PIL import Image
RAIZ = pathlib.Path(__file__).resolve().parent.parent / "app/src/main"; ARTE = RAIZ / "assets/arte"; KT = (RAIZ / "java/com/fglauncher/app/ui/kit/LiveWall.kt").read_text(); CEU = (RAIZ / "java/com/fglauncher/app/core/Sky.kt").read_text()
W, H, COLS, ROWS = 1280, 720, 40, 24
VERT, FRAG = (re.search(rf'val {n} = """(.*?)"""', KT, re.S)[1] for n in ("SKY_VERTEX", "SKY_FRAGMENT"))
def cores(txt): return [[int(x, 16) for x in m.groups()] for m in re.finditer(r"longArrayOf\(0x(\w+), 0x(\w+), 0x(\w+), 0x(\w+)\)", txt)]
def bloco(nome): return cores(re.search(rf"Kind\.{nome} -> (.*)", CEU)[1])
fecha, molha = (cores(re.search(rf"val {n} = of\((.*)\)", CEU)[1]) for n in ("shut", "wet"))
CEUS = {}  # as mesmas medidas de Sky.paint: cores do dia, da tarde e da noite; nuvens, neblina, estrelas, chuva, neve, raio
for nome, c, m in (("CLEAR", bloco("CLEAR"), ((.10, .22, .06), 0, 1, 0, 0, 0)), ("PARTLY", bloco("PARTLY"), ((.5,) * 3, 0, .8, 0, 0, 0)), ("CLOUDY", fecha, ((.92,) * 3, 0, 0, 0, 0, 0)), ("FOG", bloco("FOG"), ((.45,) * 3, .9, 0, 0, 0, 0)),
                   ("DRIZZLE", molha, ((.90,) * 3, .14, 0, .55, 0, 0)), ("RAIN", molha, ((.96,) * 3, .10, 0, 1, 0, 0)), ("STORM", bloco("STORM"), ((1.,) * 3, .06, 0, 1, 0, 1)), ("SNOW", bloco("SNOW"), ((.90,) * 3, .30, 0, 0, 1, 0))):
    for i, luz in enumerate(("dia", "tarde", "noite")):
        n, neb, est, chuva, neve, raio = m; n = n[i]; CEUS[f"{nome.lower()}-{luz}"] = dict(c=c[i], n=n, neb=neb, est=est if i == 2 else 0, chuva=chuva, neve=neve, raio=raio, x=(.76, .74, .78)[i], y=.58 if i == 1 and n < .6 else .24, noite=i == 2)
gl = moderngl.create_standalone_context(backend="egl"); inteira = gl.buffer(np.array([-1, -1, 3, -1, -1, 3], "f4").tobytes())
def rgb(v): return np.array([(v >> 16 & 255) / 255, (v >> 8 & 255) / 255, (v & 255) / 255])
def poe(prog, **u):
    for k, v in u.items():
        if k in prog: prog[k] = tuple(float(x) for x in v) if hasattr(v, "__len__") else v
ateli = gl.program("#version 300 es\nlayout(location=0) in vec2 p;\nvoid main(){gl_Position=vec4(p,0.0,1.0);}", (ARTE / "base.glsl").read_text() + (ARTE / "tempo.glsl").read_text()); folha1 = gl.simple_vertex_array(ateli, inteira, "p")
def pinta(s, peca, w, h, veu=0., pingos=False):
    d = rgb(s["c"][3]); poe(ateli, size=(w, h), time=40.0, deep=d, base=rgb(s["c"][0]), swirl=rgb(s["c"][1]), accent=rgb(s["c"][2]), dark=1.0, veil=veu, side=0.0, air=(s["n"], s["neb"], s["est"], float(s["noite"])), star=(s["x"], s["y"]),
        fall=(s["chuva"] * pingos, s["neve"] * (pingos or peca == 3), s["raio"] * pingos, float(peca)))
    f = gl.framebuffer([gl.texture((w, h), 4)]); f.use(); gl.viewport = (0, 0, w, h); folha1.render(moderngl.TRIANGLES); return np.frombuffer(f.read(components=4), "u1").reshape(h, w, 4)[::-1]
def textura(im, volta): t = gl.texture((im.shape[1], im.shape[0]), 4, im.tobytes()); t.filter = (moderngl.LINEAR, moderngl.LINEAR); t.repeat_x = t.repeat_y = volta; return t
malha = gl.buffer(np.array([((x + a) / COLS, (y + b) / ROWS) for y in range(ROWS) for x in range(COLS) for a, b in ((0, 0), (1, 0), (0, 1), (1, 0), (1, 1), (0, 1))], "f4").tobytes()); tela = gl.framebuffer([gl.texture((W, H), 4)]); progs = {}
def vivo(s, veu=.35):
    partes = "\n".join((["#define PINGOS"] if s["chuva"] or s["neve"] else []) + (["#define RAIO"] if s["raio"] else [])); p = progs.get(partes) or progs.setdefault(partes, gl.program(VERT, FRAG.replace("//PARTES", partes)))
    t, n = textura(pinta(s, 1, W, H), False), textura(pinta(s, 2, 1024, 576), True); d = textura(pinta(s, 3, 512, 512), True) if s["chuva"] or s["neve"] else None; v = gl.simple_vertex_array(p, malha, "a")
    alto, baixo, luz, fundo = (rgb(c) for c in s["c"]); mix = lambda a, b, k: a + (b - a) * k; clara = mix(mix(baixo, luz, .18 if s["noite"] else .62), np.full(3, baixo.sum() * .33 * 1.25), s["n"] * .65); escura = mix(alto, baixo, .35) * (.92 - .30 * s["n"])
    def quadro(seg, clarao=0., traco=0.):
        """As mesmas contas de LiveWall.paint(SkySet)."""
        volta = lambda k: seg * k % 1; onda = lambda k: math.sin(seg * k % 1 * 2 * math.pi)
        poe(p, t=0, n=1, d=2, v=(veu, 0, volta(.13), volta(.047)), s=(s["x"], s["y"], float(s["n"] < .6 and s["neb"] < .5), s["est"]), o=(volta(1 / 120 if s["raio"] else 1 / 180 if s["chuva"] else 1 / 260), 0, 1 - .7 * s["neb"]),
            r=(.016 * onda(.11), -volta(.085), .022 * onda(.083) + .37, .37 - volta(.115)) if s["neve"] else (0, -volta(2.1), .37, .37 - volta(2.7)), w=(s["chuva"], s["neve"], clarao * s["raio"], traco * s["raio"]), b=(.56, 1, 0), lit=clara, shut=escura, deep=fundo, glow=luz)
        tela.use(); gl.viewport = (0, 0, W, H); t.use(0); n.use(1); d and d.use(2); v.render(moderngl.TRIANGLES); return np.frombuffer(tela.read(components=3), "u1").reshape(H, W, 3)[::-1]
    return quadro
def brilho(im): x = im.astype("f8") / 255; x = np.where(x <= .04045, x / 12.92, ((x + .055) / 1.055) ** 2.4); return x @ np.array([.2126, .7152, .0722])
def contraste(im, a, b, c, d): r = brilho(im[int(H * b):int(H * d), int(W * a):int(W * c)]); return 1.05 / (float(np.percentile(r, 95)) + .05)
folha = Image.new("RGB", (448 * 3, 252 * len(CEUS))); ruins = 0
for l, (nome, s) in enumerate(CEUS.items()):
    q = vivo(s); a, b, c = q(5), q(8), q(5 + 1 / 30); anda = float(np.abs(a.astype("f4") - b).mean()); salto = float(np.percentile(np.abs(a.astype("f4") - c).max(2), 99)); forte = q(5, 1., 1.) if s["raio"] else a
    relogio, nomes, atalhos = contraste(forte, .04, .10, .40, .40), contraste(a, .04, .50, .96, .70), contraste(a, .04, .74, .96, .95); caido = s["chuva"] or s["neve"]
    bom = anda > (1 if caido else .12) and (caido or salto < 8) and relogio >= 4 and nomes >= 4.5 and atalhos >= 4.5; ruins += not bom
    print(f"{'certo' if bom else 'ERRADO'}: {nome:14} anda {anda:5.2f} em 3 s, salto {salto:4.0f}; letra branca: relógio {relogio:4.1f}, nomes {nomes:4.1f}, atalhos {atalhos:4.1f}")
    for i, im in enumerate((pinta(s, 0, W, H, .35, True)[:, :, :3], q(9, .5, .9) if s["raio"] else a, q(60))): folha.paste(Image.fromarray(im).resize((448, 252)), (448 * i, 252 * l))
folha.save(sys.argv[1] if len(sys.argv) > 1 else "ceus.png"); sys.exit(ruins > 0)
