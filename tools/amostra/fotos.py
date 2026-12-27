#!/usr/bin/env python3
"""Prepara as imagens da amostra a partir do que já existe no projeto e das capturas dos testes. Uso: fotos.py PASTA_DAS_CAPTURAS
A pasta tem as capturas de [novo:jogos,jogosnovos,caixa,telas4], uma subpasta por parte. Precisa de: pip install pillow numpy"""
import pathlib, sys
import numpy as np
from PIL import Image
AQUI = pathlib.Path(__file__).resolve().parent; RAIZ = AQUI.parent.parent; CAP = pathlib.Path(sys.argv[1]); SITE = RAIZ / "docs/assets/telas"; TERRA = RAIZ / "app/src/main/assets/paisagens"; CENAS = RAIZ / "tools/cenas"
SAI = AQUI / "imagens"; SAI.mkdir(exist_ok=True); total = 0


def grava(nome, im, q):
    global total
    f = SAI / f"{nome}.webp"; im.convert("RGB").save(f, "WEBP", quality=q, method=6); total += f.stat().st_size; print(f"{nome:14} {im.size[0]}x{im.size[1]} {f.stat().st_size / 1024:6.1f} KB")


def cabe(im, w, h):
    """Corta pelo meio e reduz até w por h."""
    im = im.convert("RGB"); k = max(w / im.width, h / im.height); im = im.resize((round(im.width * k), round(im.height * k)), Image.LANCZOS); x, y = (im.width - w) // 2, (im.height - h) // 2
    return im.crop((x, y, x + w, y + h))


def crema(w, h, t=9.0):
    """O fundo "Crema" do tema Café, com as mesmas contas de assets/arte/crema.glsl, sem o véu."""
    y, x = np.mgrid[0:h, 0:w].astype(np.float64); u = (x - .5 * w) / h; v = (y - .5 * h) / h; t *= .045
    fr = lambda a: a - np.floor(a)
    def hash_(a, b): a, b = fr(a * 123.34), fr(b * 345.45); d = a * (a + 34.345) + b * (b + 34.345); return fr((a + d) * (b + d))
    def noise(a, b):
        i, j = np.floor(a), np.floor(b); f, g = a - i, b - j; s = lambda z: z * z * z * (z * (z * 6 - 15) + 10); f, g = s(f), s(g)
        return (hash_(i, j) * (1 - f) + hash_(i + 1, j) * f) * (1 - g) + (hash_(i, j + 1) * (1 - f) + hash_(i + 1, j + 1) * f) * g
    def fbm(a, b):
        s, k = 0, .5
        for _ in range(3): s = s + k * noise(a, b); a, b, k = a * 2.03 + 17.1, b * 2.03 + 9.2, k * .5
        return s
    step = lambda a, b, z: (lambda q: q * q * (3 - 2 * q))(np.clip((z - a) / (b - a), 0, 1))
    cx, cy = u - .40, v + .10; r = np.hypot(cx, cy); a = -(3.4 * np.exp(-r * 1.55) + t * 1.6); co, si = np.cos(a), np.sin(a); sx, sy = co * cx + si * cy, -si * cx + co * cy
    q1, q2 = fbm(sx * 1.7 + t, sy * 1.7 + t), fbm(sx * 1.7 + 5.2 - t, sy * 1.7 + 1.3 - t); px, py = sx * 1.5 + q1 * 2.2, sy * 1.5 + q2 * 2.2; n = fbm(px, py)
    fino = noise(px * 8.3 + q1 * 5, py * 8.3 + q2 * 5) * .6 + noise(px * 17 - q1 * 7, py * 17 - q2 * 7) * .4; n = n + (fino - .5) * .045; glow = np.exp(-r * 1.35)
    sys.path.insert(0, str(AQUI)); import montar; cor = {k: np.array([int(c[i:i + 2], 16) / 255 for i in (1, 3, 5)]) for k, c in montar.cafe().items()}
    mix = lambda a, b, k: a * (1 - k[..., None]) + b * k[..., None]; c = np.zeros((h, w, 3)) + cor["deep"]; c = mix(c, cor["base"], step(.16, .5, n)); milk = step(.4, .66, n + .1 * glow); c = mix(c, cor["swirl"], milk * (.55 + .45 * glow))
    veia = np.maximum(0, 1 - np.abs(n - .545) * 12) ** 2.4; c = mix(c, cor["accent"], veia * (.12 + .5 * glow)); c = mix(c, cor["accent"], milk * milk * glow * glow * .2); c = mix(c, cor["deep"], step(.5, 1.3, np.hypot(u * .8 - .12, v * 1.1 + .04)) * .65)
    return Image.fromarray((np.clip(c, 0, 1) * 255 + .5).astype(np.uint8))


def abre(p): return Image.open(p)


# Fundos de tela inteira. Os créditos aparecem no slide.
grava("crema", crema(960, 540), 72)
for n, q in (("ryten", 56), ("aurora", 62), ("kungsleden", 54), ("geiranger", 54)): grava(n, cabe(abre(TERRA / f"{n}.webp"), 1280, 720), q)
grava("quadro", abre(SITE / "56-galeria.webp").convert("RGB").crop((154, 59, 1126, 646)).resize((640, 386), Image.LANCZOS), 60)
# As câmeras de mentira dos testes e a capa do disco: desenhos do próprio projeto.
for n in ("portao", "quintal", "garagem", "sala"): grava("cam-" + n, cabe(abre(CENAS / f"{n}.jpg"), 640, 360), 60)
grava("capa", cabe(abre(CENAS / "capa1.jpg"), 420, 420), 66)
# Os sete jogos.
for n, p in (("tucano", "jogos/n12-tucano-2"), ("feira", "jogosnovos/x08-feira-3"), ("tatu", "jogosnovos/x08-tatu-2"), ("bolo", "jogosnovos/x08-bolo-3"), ("trem", "jogosnovos/x08-trem-2"), ("gelatinas", "jogos/n12-ladrilhos-depois"), ("2048", "jogos/n12-2048-meio")): grava("jogo-" + n, cabe(abre(CAP / f"{p}.webp"), 720, 405), 62)
# As telas pequenas da parede da capa.
for n, p in (("inicio", SITE / "02-inicio-foco.webp"), ("mesa", SITE / "mesa.webp"), ("musica", SITE / "81-musica.webp"), ("aula", SITE / "apresentacao.webp"), ("tempo", CAP / "caixa/x06-weather.webp"), ("azulejo", CAP / "telas4/tema-azulejo.webp"), ("mata", CAP / "telas4/tema-mata.webp"), ("acai", CAP / "telas4/tema-acai.webp"), ("mundo", CAP / "caixa/x06-world.webp")): grava("tela-" + n, cabe(abre(p), 400, 225), 52)
print(f"total {total / 1024:.0f} KB")
