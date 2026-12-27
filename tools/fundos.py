"""Os seis fundos em movimento, desenhados aqui como a TV os desenha, para ver e medir sem TV nem emulador. Lê o desenho parado de assets/arte e o
movimento de ui/kit/LiveWall.kt. Grava fundos.png, com cada fundo em quatro instantes, no escuro e no claro. Reprova o que quase não se mexe.
Precisa de moderngl, numpy, pillow e do EGL do Mesa. Uso: python3 tools/fundos.py [saida.png]"""
import math, pathlib, re, sys
import moderngl, numpy as np
from PIL import Image
RAIZ = pathlib.Path(__file__).resolve().parent.parent / "app/src/main"; ARTE = RAIZ / "assets/arte"; KT = (RAIZ / "java/com/fglauncher/app/ui/kit/LiveWall.kt").read_text()
W, H, COLS, ROWS = 1280, 720, 40, 24
VERT, FRAG = (re.search(rf'val {n} = """(.*?)"""', KT, re.S)[1] for n in ("VERTEX", "FRAGMENT")); ONDAS = [float(x) for x in re.search(r"WAVES = doubleArrayOf\(([^)]*)\)", KT)[1].split(",")]
JEITO = {m[1]: [float(x.strip().rstrip("f")) for x in m[2].split(",")] for m in re.finditer(r'"(\w+)" to Way\(([^)]*)\)', KT)}
TEMAS = {"escuro": (0x0d0401, 0x1c0f08, 0x5a3a22, 0xe4ab6b, 1), "claro": (0xf3e7d8, 0xfbf4ea, 0xe2c9aa, 0xb06a2c, 0)}
gl = moderngl.create_standalone_context(backend="egl"); inteira = gl.buffer(np.array([-1, -1, 3, -1, -1, 3], "f4").tobytes())
def rgb(v): return (v >> 16 & 255) / 255, (v >> 8 & 255) / 255, (v & 255) / 255
def poe(prog, **u):
    for k, v in u.items():
        if k in prog: prog[k] = v
def parado(fundo, tema, w=1920, h=1080, veu=.35):
    d, b, s, a, escuro = TEMAS[tema]; p = gl.program("#version 300 es\nlayout(location=0) in vec2 p;\nvoid main(){gl_Position=vec4(p,0.0,1.0);}", (ARTE / "base.glsl").read_text() + (ARTE / f"{fundo}.glsl").read_text())
    poe(p, size=(w, h), time=40.0, deep=rgb(d), base=rgb(b), swirl=rgb(s), accent=rgb(a), dark=float(escuro), veil=veu if escuro else veu * .8, side=0.0)
    f = gl.framebuffer([gl.texture((w, h), 4)]); f.use(); gl.simple_vertex_array(p, inteira, "p").render(moderngl.TRIANGLES); im = np.frombuffer(f.read(components=4), "u1").reshape(h, w, 4)[::-1]
    t = gl.texture((w, h), 4, im.tobytes()); t.filter = (moderngl.LINEAR, moderngl.LINEAR); t.repeat_x = t.repeat_y = False; return t
malha = gl.buffer(np.array([((x + a) / COLS, (y + b) / ROWS) for y in range(ROWS) for x in range(COLS) for a, b in ((0, 0), (1, 0), (0, 1), (1, 0), (1, 1), (0, 1))], "f4").tobytes())
vivo = gl.program(VERT, FRAG); tela = gl.framebuffer([gl.texture((W, H), 4)]); peca = gl.simple_vertex_array(vivo, malha, "a")
def quadro(fundo, tema, t, seg):
    """As mesmas contas de LiveWall.paint."""
    j = JEITO[fundo]; ciclo = j[8]; a = seg / ciclo % 1 if ciclo else .5
    poe(vivo, p=tuple(seg * w % 1 * 2 * math.pi for w in ONDAS), k=tuple(j[:4]), f=tuple(j[4:8]), m=(a - .5, (a + .5) % 1 - .5, abs(2 * a - 1) if ciclo else 0.0), ink=rgb(TEMAS[tema][3]), dark=float(TEMAS[tema][4]))
    tela.use(); gl.viewport = (0, 0, W, H); t.use(0); peca.render(moderngl.TRIANGLES); return np.frombuffer(tela.read(components=3), "u1").reshape(H, W, 3)[::-1].astype("f4")
folha = Image.new("RGB", (384 * 8, 216 * len(JEITO))); ruins = 0
for c, tema in enumerate(TEMAS):
    for l, fundo in enumerate(JEITO):
        t = parado(fundo, tema); q = [quadro(fundo, tema, t, s) for s in (5, 6, 8, 11, 14)]; dif = lambda a, b: float(np.abs(a - b).mean())
        salto = max(float(np.percentile(np.abs(quadro(fundo, tema, t, 20 + n / 30) - quadro(fundo, tema, t, 20 + (n + 1) / 30)).max(2), 99.9)) for n in range(0, 600, 25))
        bom = dif(q[0], q[2]) >= 1.4 and salto < 12; ruins += not bom; print(f"{'certo' if bom else 'ERRADO'}: {tema:7}{fundo:10} muda {dif(q[0], q[1]):.2f} em 1 s, {dif(q[0], q[2]):.2f} em 3 s; maior salto entre dois quadros {salto:.0f}")
        for n, x in enumerate((q[0], q[2], q[3], q[4])): folha.paste(Image.fromarray(np.clip(x, 0, 255).astype("u1")).resize((384, 216)), ((c * 4 + n) * 384, l * 216))
folha.save(sys.argv[1] if len(sys.argv) > 1 else "fundos.png"); sys.exit(ruins > 0)
