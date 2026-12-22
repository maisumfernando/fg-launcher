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
    b, bc, a, ac, s, sc, al, dep, h3, h4, v, party = (t[k] for k in "bh bc ah ac sh sc al dep h3 h4 v party".split())
    tons = [(.50, .170), (.56, .170), (.75, .145), (.54, .120)] if escuro else [(.760, .125), (.780, .135), (.885, .140), (.800, .130)]
    tintas = [cor(l - (dep if escuro else 0), c * v * (.8 if not party and i == 1 else 1), h) for i, ((l, c), h) in enumerate(zip(tons, (a, s, h3, h4)))]
    if escuro: p = dict(base=cor(.195 - dep, bc, b), surface=cor(.245 - dep, bc * 1.1, b), raised=cor(.31 - dep, bc * 1.2, b), line=cor(.40 - dep, bc * 1.2, b), text=cor(.96, min(bc, .016), b + 15), muted=cor(.775, min(bc * 1.1, .03), b + 10), accent=cor(al, min(ac, .17), a), onAccent=cor(.2, min(ac * .35, .05), a), second=cor(.745, min(sc, .16), s), third=cor(.85, .14 * v, h3), fourth=cor(.79, .14 * v, h4), deep=cor(.14 - dep, bc * .9, b))
    else: p = dict(base=cor(.962, min(bc * .8, .018), b + 4), surface=cor(.994, min(bc * .22, .005), b + 4), raised=cor(.93, min(bc * 1.35, .03), b + 4), line=cor(.868, min(bc * 1.35, .034), b + 4), text=cor(.245, min(bc * 1.3, .036), b), muted=cor(.46, min(bc * 1.5, .04), b), accent=cor(.53, min(ac * 1.05, .215), a - (14 if 80 <= a <= 110 else 0)), onAccent=cor(.99, .006, a), second=cor(.6, min(sc * 1.05, .21), s), third=cor(.7, .16 * v, h3 - (12 if 78 <= h3 <= 100 else 0)), fourth=cor(.59, .15 * v, h4), deep=cor(.984, min(bc * .5, .01), b + 4))
    return {**p, "tintas": tintas}
temas = []
for m in re.finditer(r'ThemeSpec\("(\w+)", (?:k\()?"([^"]+)"\)?, k\("([^"]+)"\), ([^\n]+)\),\n', (R / "app/src/main/java/com/fglauncher/app/theme/Themes.kt").read_text()):
    id, nome, nota, resto = m.groups(); n = [float(x) for x in re.findall(r"(?<![\w=] )(?<![\w.])-?\d+\.\d+", resto.split("accentLight")[0].split("depth")[0].split("thirdHue")[0])][:6]
    o = lambda k, d: float(q.group(1)) if (q := re.search(k + r" = ([\d.]+)", resto)) else d
    t = dict(zip(("bh", "bc", "ah", "ac", "sh", "sc"), n)); t.update(al=o("accentLight", .78), dep=o("depth", 0), h3=o("thirdHue", t["ah"] + 22), h4=o("fourthHue", t["bh"]), party="party = true" in resto); t["v"] = o("vivid", min(1, max(.04, t["ac"] / .15)))
    temas.append(dict(id=id, nome=nome, nota=nota, escuro=paleta(t, True), claro=paleta(t, False)))
(R / "docs/temas.js").write_text("window.TEMAS=" + json.dumps(temas, ensure_ascii=False, separators=(",", ":")) + ";\n")
print(len(temas), [t["id"] for t in temas], temas[0]["claro"])
