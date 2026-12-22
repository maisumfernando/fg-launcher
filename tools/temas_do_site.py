"""Gera docs/temas.js com as mesmas paletas do launcher, lidas de Themes.kt. Uso: python3 tools/temas_do_site.py"""
import json, math, pathlib, re
R = pathlib.Path(__file__).resolve().parent.parent
def lin(l, c, h):
    a = c * math.cos(math.radians(h)); b = c * math.sin(math.radians(h))
    L = (l + .3963377774 * a + .2158037573 * b) ** 3; M = (l - .1055613458 * a - .0638541728 * b) ** 3; S = (l - .0894841775 * a - 1.2914855480 * b) ** 3
    return [4.0767416621 * L - 3.3077115913 * M + .2309699292 * S, -1.2684380046 * L + 2.6097574011 * M - .3413193965 * S, -.0041960863 * L - .7034186147 * M + 1.7076147010 * S]
def cor(l, c, h):
    cabe = lambda v: all(-.0005 <= x <= 1.0005 for x in v); v = lin(l, c, h)
    if not cabe(v):
        lo, hi = 0, c
        for _ in range(18):
            m = (lo + hi) / 2
            if cabe(lin(l, m, h)): lo = m
            else: hi = m
        v = lin(l, lo, h)
    s = lambda x: 12.92 * x if x <= .0031308 else 1.055 * x ** (1 / 2.4) - .055
    return "#" + "".join("%02x" % int(s(min(1, max(0, x))) * 255 + .5) for x in v)
def paleta(t, escuro):
    b, bc, a, ac, s, sc, al, dep = (t[k] for k in "bh bc ah ac sh sc al dep".split())
    if escuro: return dict(base=cor(.185 - dep, bc, b), surface=cor(.235 - dep, bc * 1.1, b), raised=cor(.30 - dep, bc * 1.2, b), line=cor(.39 - dep, bc * 1.2, b), text=cor(.955, min(bc, .018), b + 15), muted=cor(.765, min(bc * 1.1, .032), b + 10), accent=cor(al, ac, a), onAccent=cor(.2, min(ac * .35, .05), a), second=cor(.72, sc, s), deep=cor(.125 - dep, bc * .9, b), swirl=cor(.43 - dep, min(ac * .62, .11), (a + b) / 2 + (180 if abs(a - b) > 180 else 0)))
    return dict(base=cor(.955, min(bc * .75, .02), b + 8), surface=cor(.988, min(bc * .3, .008), b + 8), raised=cor(.918, min(bc * .95, .028), b + 6), line=cor(.85, min(bc * 1.05, .034), b + 4), text=cor(.24, bc * 1.1, b), muted=cor(.45, bc * 1.25, b), accent=cor(.5, min(ac * .95, .15), a - (14 if 80 <= a <= 110 else 0)), onAccent=cor(.985, .008, a), second=cor(.53, sc, s), deep=cor(.978, min(bc * .6, .012), b + 6), swirl=cor(.86, min(ac * .5, .075), a))
temas = []
for m in re.finditer(r'ThemeSpec\("(\w+)", (?:k\()?"([^"]+)"\)?, k\("([^"]+)"\), ([^\n]+)\),\n', (R / "app/src/main/java/com/fglauncher/app/theme/Themes.kt").read_text()):
    id, nome, nota, resto = m.groups(); n = [float(x) for x in re.findall(r"-?\d+\.\d+", re.split("accentLight|depth", resto)[0])][:6]
    o = lambda k, d: float(q.group(1)) if (q := re.search(k + r" = ([\d.]+)", resto)) else d
    t = dict(zip(("bh", "bc", "ah", "ac", "sh", "sc"), n)); t.update(al=o("accentLight", .78), dep=o("depth", 0))
    temas.append(dict(id=id, nome=nome, nota=nota, escuro=paleta(t, True), claro=paleta(t, False)))
(R / "docs/temas.js").write_text("window.TEMAS=" + json.dumps(temas, ensure_ascii=False, separators=(",", ":")) + ";\n")
print(len(temas), [t["id"] for t in temas], temas[0]["claro"])
