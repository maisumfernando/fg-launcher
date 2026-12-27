#!/usr/bin/env python3
"""Monta a apresentação de amostra do leitor num arquivo só: app/src/main/assets/slides/amostra.html.

  python3 tools/amostra/montar.py             monta
  python3 tools/amostra/montar.py --conferir  monta em memória e reprova se o arquivo do aplicativo estiver diferente

Cada slide é um arquivo em slides/, na ordem de ordem.txt. As frases ficam em textos/<idioma>.json; os nomes de botões e telas
vêm das traduções do próprio launcher, e por isso saem iguais aos dele. O guia está em docs-dev/apresentacao-de-amostra.md."""
import base64, json, math, pathlib, re, sys

AQUI = pathlib.Path(__file__).resolve().parent; RAIZ = AQUI.parent.parent; APP = RAIZ / "app/src/main"
SAIDA = APP / "assets/slides/amostra.html"
# Os que só guardam o que muda em relação a outro.
BASE = {"pt-PT": "pt-BR", "en-GB": "en-US", "es-MX": "es-419", "es-AR": "es-419", "es-ES": "es-419", "fr-CA": "fr-FR"}
falhas = []


def versao():
    return re.search(r'versionName = "([^"]+)"', (RAIZ / "app/build.gradle.kts").read_text())[1]


# ---- As cores dos temas, com as mesmas contas de theme/Oklch.kt e theme/Themes.kt ----

def oklch(l, c, h):
    def linear(c):
        a, b = c * math.cos(math.radians(h)), c * math.sin(math.radians(h))
        x, y, z = (l + .3963377774 * a + .2158037573 * b) ** 3, (l - .1055613458 * a - .0638541728 * b) ** 3, (l - .0894841775 * a - 1.2914855480 * b) ** 3
        return 4.0767416621 * x - 3.3077115913 * y + .2309699292 * z, -1.2684380046 * x + 2.6097574011 * y - .3413193965 * z, -.0041960863 * x - .7034186147 * y + 1.7076147010 * z
    cabe = lambda v: all(-.0005 <= x <= 1.0005 for x in v); v = linear(c)
    if not cabe(v):
        lo, hi = 0.0, c
        for _ in range(18):
            m = (lo + hi) / 2
            if cabe(linear(m)): lo = m
            else: hi = m
        v = linear(lo)
    def canal(x):
        x = min(max(x, 0), 1); return round((12.92 * x if x <= .0031308 else 1.055 * x ** (1 / 2.4) - .055) * 255)
    return "#%02x%02x%02x" % tuple(canal(x) for x in v)


def temas():
    fonte = (APP / "java/com/fglauncher/app/theme/Themes.kt").read_text(); saida = []
    for m in re.finditer(r'ThemeSpec\("(\w+)", (?:k\()?"([^"]+)"\)?, k\("([^"]+)"\), ([^)]*)\)', fonte):
        n = [float(x) for x in re.findall(r"(?<![\w.])[\d.]+", re.sub(r"\w+ = [\d.]+", "", m[4]))][:6]
        extra = dict((a, float(b)) for a, b in re.findall(r"(\w+) = ([\d.]+)", m[4])); L = extra.get("accentLight", .78); d = extra.get("depth", 0)
        bh, bc, ah, ac, sh, sc = n; meio = (ah + bh) / 2 + (180 if abs(ah - bh) > 180 else 0)
        saida.append({"id": m[1], "nome": m[2], "nota": m[3], "escuro": [oklch(.185 - d, bc, bh), oklch(.300 - d, bc * 1.2, bh), oklch(.955, min(bc, .018), bh + 15), oklch(L, ac, ah), oklch(.430 - d, min(ac * .62, .11), meio)],
                      "claro": [oklch(.955, min(bc * .75, .02), bh + 8), oklch(.918, min(bc * .95, .028), bh + 6), oklch(.24, bc * 1.1, bh), oklch(.5, min(ac * .95, .15), ah - (14 if 80 <= ah <= 110 else 0)), oklch(.86, min(ac * .5, .075), ah)]})
    return saida


def cafe():
    c = [t for t in temas() if t["id"] == "cafe"][0]["escuro"]
    return {"base": c[0], "raised": c[1], "text": c[2], "accent": c[3], "swirl": c[4], "surface": oklch(.235, .0286, 52), "line": oklch(.39, .0312, 52), "muted": oklch(.765, .0286, 62), "on": oklch(.2, .03675, 68), "deep": oklch(.125, .0234, 52)}


# ---- Desenhos do launcher ----

def icones():
    fonte = (APP / "java/com/fglauncher/app/ui/kit/Icons.kt").read_text()
    return {m[1]: (m[2], m[3]) for m in re.finditer(r'val (\w+) = Glyph\(\s*"([^"]+)",\s*"([^"]+)"', fonte)}


# ---- Textos ----

def ler(p): return json.loads(p.read_text())


def textos(chaves):
    """Tudo o que a apresentação diz, por idioma, na ordem de [chaves]. Falta de tradução reprova."""
    site = {j["tag"]: j for j in ler(RAIZ / "app/src/androidTest/assets/site.json")}
    def exemplo(tag, k):
        nome, _, i = k.partition("."); j = site[tag] if tag in site else site[BASE[tag]]; v = j[nome]; return v[int(i)] if i else v
    def frase(tag, k, propria, launcher):
        tipo, _, resto = k.partition(":")
        if tipo == "l": return resto if tag == "pt-BR" else launcher.get(resto)
        if tipo == "s": return exemplo(tag, resto)
        return propria.get(k)
    pt = ler(AQUI / "textos/pt-BR.json"); faltam = [k for k in chaves if frase("pt-BR", k, pt, {}) is None]
    if faltam: falhas.append(f"pt-BR: faltam {faltam}")
    sobra = [k for k in pt if k not in chaves]
    if sobra: falhas.append(f"pt-BR: sobram em textos/pt-BR.json {sobra}")
    out = {"pt-BR": [frase("pt-BR", k, pt, {}) for k in chaves]}
    tags = sorted(f.stem for f in (APP / "assets/i18n").glob("*.json"))
    for tag in [t for t in tags if t not in BASE] + [t for t in tags if t in BASE]:
        arquivo = AQUI / f"textos/{tag}.json"; propria = ler(arquivo) if arquivo.exists() else {}; launcher = ler(APP / f"assets/i18n/{tag}.json")
        if tag in BASE:
            mae = out[BASE[tag]]; dif = {}
            for i, k in enumerate(chaves):
                v = frase(tag, k, propria, launcher)
                if v and v != mae[i] and not (k.startswith("s:") and tag not in site): dif[i] = v
            out[tag] = dif; continue
        l = [frase(tag, k, propria, launcher) for k in chaves]; faltam = [k for k, v in zip(chaves, l) if not v]
        if faltam: falhas.append(f"{tag}: faltam {len(faltam)}: {faltam[:12]}")
        for k, v in zip(chaves, l):
            if v and not k.startswith(("l:", "s:")) and v.count("*") != (pt[k].count("*")): falhas.append(f"{tag}: {k} perdeu o destaque entre asteriscos")
        out[tag] = [v or "" for v in l]
    return {"k": chaves, "l": out, "b": BASE}


# ---- Montagem ----

def monta():
    v = versao(); css = [(AQUI / "estilo.css").read_text()]; js = [(AQUI / "motor.js").read_text()]; corpo = []; chaves = []; usados = set(); imgs = set(); ic = icones()
    pt = ler(AQUI / "textos/pt-BR.json"); ordem = [l.strip() for l in (AQUI / "ordem.txt").read_text().splitlines() if l.strip() and not l.startswith("#")]
    def chave(k):
        if k not in chaves: chaves.append(k)
        return k
    def rico(s): return re.sub(r"\*([^*]+)\*", r"<em>\1</em>", s)
    def diz(k, tag="span", classe="", mais=""):
        """Um elemento com a frase em português dentro; em outro idioma, a página troca ao abrir."""
        chave(k); s = k[2:] if k.startswith("l:") else pt.get(k, "")
        return f'<{tag}{f" class={chr(34)}{classe}{chr(34)}" if classe else ""} data-t="{k}"{mais}>{rico(s)}</{tag}>'
    def icone(nome, classe="ic"):
        cheio = nome.endswith("!"); n = nome.rstrip("!")
        if n not in ic: falhas.append(f"ícone que o launcher não tem: {n}"); return ""
        usados.add((n, cheio)); return f'<svg class="{classe}" viewBox="0 0 256 256"><use href="#i-{n}{"-c" if cheio else ""}"/></svg>'
    def coluna(nome, meta, selos, onde):
        """O lado do texto, igual em todos: assunto, título, frase, selos e o lugar da função nos menus."""
        if meta.get("texto") is False: return ""
        p = [diz(nome + ".olho" if nome + ".olho" in pt else meta["olho"], "p", "olho rv", ' style="--i:0"'), diz(nome + ".titulo", "h2"), diz(nome + ".texto", "p", "fala rv", ' style="--i:4"')]
        if selos: p.append('<ul class="selos rv" style="--i:6">' + "".join(diz(k, "li") for k in selos) + "</ul>")
        if onde: p.append(f'<p class="onde rv" style="--i:8">{icone(meta.get("glifo", "gear"))}{onde}</p>')
        return '<div class="txt">' + "".join(p) + "</div>"
    for n, nome in enumerate(ordem):
        fonte = (AQUI / f"slides/{nome}.html").read_text(); meta = json.loads(re.match(r"<!--(\{.*?\})-->", fonte, re.S)[1]); fonte = fonte[fonte.index("-->") + 3:]
        for m in re.finditer(r"<style>(.*?)</style>", fonte, re.S): css.append(f"/* {nome} */" + m[1])
        for m in re.finditer(r"<script>(.*?)</script>", fonte, re.S): js.append(f"CENAS[{json.dumps(nome)}]=function(el,c){{{m[1]}}};")
        cena = re.sub(r"<(style|script)>.*?</\1>", "", fonte, flags=re.S).strip()
        for i, frase in enumerate(meta.get("diz", [])): chave(frase)
        onde = "".join(f'<b class="passo">{icone("right", "ic seta") if i else ""}{diz("l:" + o)}</b>' for i, o in enumerate(meta.get("onde", [])))
        selos = [k for k in pt if re.fullmatch(re.escape(nome) + r"\.selo\d+", k)] + meta.get("selos", [])
        texto = coluna(nome, meta, selos, onde)
        estilo = ";".join(f"--{a}:{b}" for a, b in meta.get("cores", {}).items())
        corpo.append(f'<section class="slide {meta.get("forma", "lado")} s-{nome}" data-slide="{nome}" data-passa="{meta.get("passa", "diagonal")}" data-luz="{" ".join(meta["luz"])}" aria-hidden="true" style="{estilo}">{cena.replace("<!--texto-->", texto) if "<!--texto-->" in cena else cena + texto}</section>')
    html = (AQUI / "base.html").read_text().replace("<!--slides-->", "\n".join(corpo))
    # Dentro dos slides: {{ic:nome}} é um ícone do launcher, {{t:chave}} uma frase, {{l:Nome}} um nome de botão, {{s:apps.0}} um exemplo.
    html = re.sub(r"\{\{ic:([\w!]+)\}\}", lambda m: icone(m[1]), html); html = re.sub(r"\{\{t:([\w.]+)\}\}", lambda m: diz(m[1]), html); html = re.sub(r"\{\{((?:l|s):[^}]+)\}\}", lambda m: diz(m[1]), html)
    codigo = "\n".join(js)
    # O que nasce invisível de todo a TV não desenha, e o trabalho cairia na hora de aparecer: com um fio de opacidade, já fica pronto atrás da cortina.
    css = [re.sub(r"(@keyframes [\w-]+\{(?:from|0%)\{[^}]*?opacity:)0(?=[;}])", r"\g<1>.002", c) for c in css]
    for m in re.finditer(r"\bt\('([^']+)'\)", codigo): chave(m[1])
    for m in re.finditer(r"\bic\('([\w!]+)'\)", codigo): icone(m[1])
    for m in list(re.finditer(r'data-img="([\w-]+)"', html)) + list(re.finditer(r"\bimagem\('([\w-]+)'\)", codigo)): imgs.add(m[1])
    exemplos = {j["tag"]: j for j in ler(RAIZ / "app/src/androidTest/assets/site.json")}["pt-BR"]
    def exemplo(k): n, _, i = k.partition("."); return exemplos[n][int(i)] if i else exemplos[n]
    html = re.sub(r'(data-t="s:([^"]+)">)(<)', lambda m: m[1] + exemplo(m[2]) + m[3], html)
    simbolos = "".join(f'<symbol id="i-{n}{"-c" if c else ""}" viewBox="0 0 256 256"><path d="{ic[n][1 if c else 0]}"/></symbol>' for n, c in sorted(usados))
    fotos = {}
    for n in sorted(imgs):
        f = next((AQUI / "imagens").glob(n + ".*"), None)
        if not f: falhas.append(f"imagem que não existe: {n}"); continue
        fotos[n] = {".webp": "image/webp", ".jpg": "image/jpeg", ".png": "image/png"}[f.suffix] + "," + base64.b64encode(f.read_bytes()).decode()
    soltas = [f.name for f in (AQUI / "imagens").glob("*") if f.stem not in imgs]
    if soltas: falhas.append(f"imagens sem uso: {soltas}")
    letra = base64.b64encode((AQUI / "fontes/red-hat-display.woff2").read_bytes()).decode()
    funcoes = [l.strip() for l in (AQUI / "funcoes.txt").read_text().splitlines() if l.strip() and not l.startswith("#")] if (AQUI / "funcoes.txt").exists() else []
    if (m := re.search(r"TOTAL=(\d+)", codigo)) and int(m[1]) >= len(funcoes): falhas.append(f"o último slide diz mais de {m[1]} funções e a lista de funcoes.txt tem {len(funcoes)}")
    dados = {"temas": temas()}
    for t in dados["temas"]: chave("l:" + t["nota"]); (chave("l:" + t["nome"]) if t["id"] in ("vidro", "papel") else None)
    cores = ";".join(f"--{a}:{b}" for a, b in cafe().items()); limpa = lambda s: re.sub(r"\n\s*", "\n", re.sub(r"/\*.*?\*/", "", s, flags=re.S)).strip()
    dump = lambda o: json.dumps(o, ensure_ascii=False, separators=(",", ":")).replace("</", "<\\/")
    revista = (AQUI / "versao.txt").read_text().strip(); atual = ".".join(v.split(".")[:2])
    if revista != atual: falhas.append(f"o launcher está na {atual} e a amostra ainda é a da {revista}. Ponha nela as novidades (docs-dev/apresentacao-de-amostra.md) e só então escreva {atual} em tools/amostra/versao.txt")
    html = html.replace("/*estilo*/", f":root{{{cores}}}\n" + limpa("\n".join(css)).replace("LETRA", letra)).replace("<!--simbolos-->", simbolos).replace("/*textos*/", dump(textos(chaves))).replace("/*imagens*/", dump(fotos)).replace("/*dados*/", dump(dados)).replace("/*codigo*/", re.sub(r"^\s*//.*\n", "", re.sub(r"^\s*/\*.*?\*/\s*\n", "", codigo, flags=re.S | re.M), flags=re.M)).replace("VERSAO", v)
    if re.search(r"https?://(?!www\.w3\.org)", re.sub(r"maisumfernando\.github\.io", "", html)): falhas.append("há um endereço de fora na página: ela tem de funcionar sem internet")
    # Um sinal que a letra do launcher não tem sai com a cara que cada TV quiser, ou como um quadradinho.
    if m := re.search(r"[\u2190-\u2bff\ufe0f\U0001f000-\U0001faff]|&#\d+;", html): falhas.append(f"sinal ou emoji fora da letra do launcher: {m[0]!r}. Use um ícone, com {{{{ic:nome}}}}")
    if m := re.search(r"\{\{[^}]*\}\}", html): falhas.append(f"marca sem resolver: {m[0]}")
    return html, len(ordem), fotos


if __name__ == "__main__":
    import zlib
    html, n, fotos = monta(); b = html.encode()
    if falhas: print("\n".join("FALTA " + f for f in falhas)); sys.exit(1) if "--mesmo-assim" not in sys.argv else None
    if "--conferir" in sys.argv:
        if not SAIDA.exists() or SAIDA.read_bytes() != b: sys.exit("A amostra do aplicativo não é a que as fontes dão. Rode python3 tools/amostra/montar.py e envie o resultado.")
        print("A amostra está em dia."); sys.exit()
    SAIDA.write_bytes(b); c = len(zlib.compress(b, 9))
    print(f"{n} slides, {len(b) / 1024:.0f} KB na TV, {c / 1024:.0f} KB no APK; imagens {sum(len(x) * 3 / 4 for x in fotos.values()) / 1024:.0f} KB")
