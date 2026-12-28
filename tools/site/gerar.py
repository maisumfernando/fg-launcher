"""Monta o site em todos os idiomas do launcher. Uso: python3 tools/site/gerar.py [pasta de saída, "saida" por padrão]

As quatro páginas de docs/ estão em português do Brasil e são o molde. Como no aplicativo, o texto em português é a chave da
tradução: tools/site/textos/<idioma>.json guarda uma frase para cada uma, e as variações por país guardam só o que muda. Se
faltar ou sobrar uma frase em algum idioma, o site não sai.

A lista de idiomas vem do próprio launcher (I18n.kt e a pasta i18n): um idioma novo no aplicativo cobra a página dele aqui.
O português fica no endereço principal, e os outros em /en/, /es/, /ar/ e assim por diante. Quem abre o endereço principal vai
sozinho para o idioma da TV, do celular ou do computador, e o botão do globo troca.

No fim, cada página ganha o selo do site inteiro e chama os arquivos dela pelo nome e pela versão: é o que deixa quem guardou uma cópia
velha chegar à nova (docs/em-dia.js).
"""
import hashlib, html, json, pathlib, re, shutil, sys
from html.parser import HTMLParser

R = pathlib.Path(__file__).resolve().parents[2]; AQUI = pathlib.Path(__file__).resolve().parent
SITE = "https://maisumfernando.github.io/fg-launcher/"; PAGINAS = ("index", "ponte", "privacidade", "termo")
APP = R / "app/src/main/assets/i18n"; MOLDE = "pt-BR"; RTL = {"ar", "fa", "ur", "he"}


def idiomas():
    """[(etiqueta, nome, base, pasta)], na ordem do launcher e só com os que ele traz."""
    fonte = (R / "app/src/main/java/com/fglauncher/app/core/I18n.kt").read_text(encoding="utf-8")
    todos = re.findall(r'Language\("([\w-]+)", "([^"]+)"(?:, "([\w-]+)")?\)', fonte)
    tem = [(t, n, b or None) for t, n, b in todos if t == MOLDE or (APP / f"{t}.json").exists()]
    return [(t, n, b, "" if t == MOLDE else t.lower() if b or t.startswith("pt") else t.split("-")[0]) for t, n, b in tem]


# ---------------------------------------------------------------------------------------------------------------- frases
BLOCOS = {"title", "h1", "h2", "h3", "p", "li", "figcaption", "dt", "dd", "button", "a", "span"}
DENTRO = {"b", "a", "code"}; VAZIAS = {"meta", "link", "img", "br", "path", "circle", "rect", "input"}
ATRIBUTOS = {"alt", "aria-label", "data-diz", "data-a"}
IGUAIS = {"FG Launcher", "FG Ponte", "FG Cine", "OK", "▲", "◀", "▶", "▼", "20:15", "Open-Meteo", "Apple", "Frankfurter", "GitHub", "Cloudflare", ""}


class Leitura(HTMLParser):
    """Acha cada trecho para traduzir: [(início, fim, frase, etiquetas)]. Uma frase leva dentro <b>, <a1>, <code>..."""
    def __init__(self, texto):
        super().__init__(convert_charrefs=False); self.texto = texto; self.pilha = []; self.achados = []; self.mudo = 0
        self.linhas = [0]
        for l in texto.split("\n"): self.linhas.append(self.linhas[-1] + len(l) + 1)
        self.feed(texto); self.close()

    def onde(self): l, c = self.getpos(); return self.linhas[l - 1] + c

    def handle_starttag(self, tag, attrs):
        i = self.onde(); bruto = self.get_starttag_text()
        for m in re.finditer(r'\s([\w-]+)="([^"]*)"', bruto):
            nome, valor = m.groups()
            meta = nome == "content" and re.search(r'(name="description"|property="og:(title|description)")', bruto)
            if (nome in ATRIBUTOS or meta) and valor not in IGUAIS: self.achados.append((i + m.start(2), i + m.end(2), html.unescape(valor), None))
        if tag in ("script", "style"): self.mudo += 1
        if tag in VAZIAS or bruto.endswith("/>"):
            for p in self.pilha: p["outro"] |= tag != "br"
            return
        self.pilha.append(dict(tag=tag, ini=i + len(bruto), texto=False, outro=False, filhos=set(), marca=len(self.achados)))

    def handle_startendtag(self, tag, attrs): self.handle_starttag(tag, attrs)

    def handle_data(self, d):
        if not self.pilha or not d.strip() or self.mudo: return
        # O texto em negrito é do bloco em que está.
        for p in reversed(self.pilha):
            p["texto"] = True
            if p["tag"] != "b": break

    handle_entityref = handle_charref = lambda self, n: self.handle_data("x")

    def handle_endtag(self, tag):
        if tag in VAZIAS: return
        p = self.pilha.pop(); assert p["tag"] == tag, f"etiqueta fora do lugar: {p['tag']} e {tag}, na linha {self.getpos()[0]}"
        if tag in ("script", "style"): self.mudo -= 1
        for q in self.pilha: q["filhos"].add(tag); q["outro"] |= p["outro"]
        if tag in BLOCOS and p["texto"] and not p["outro"] and p["filhos"] <= DENTRO:
            fim = self.onde(); frase, etiquetas = abreviar(self.texto[p["ini"]:fim])
            # O bloco inteiro é uma frase só: o que se achou dentro dele sai da lista.
            del self.achados[p["marca"]:]
            if frase not in IGUAIS: self.achados.append((p["ini"], fim, frase, etiquetas))


def abreviar(s):
    """<a href="..."> vira <a1>, <a2>...: quem traduz não precisa copiar endereços."""
    etiquetas = []
    def troca(m): etiquetas.append(m[0]); return f"<a{len(etiquetas)}>"
    s = re.sub(r"<a\s[^>]*>", troca, s); return re.sub(r"\s+", " ", s).strip(), etiquetas


def devolver(s, etiquetas):
    for i, e in enumerate(etiquetas, 1):
        assert f"<a{i}>" in s, f"a tradução perdeu o endereço {i}: {s}"
        s = s.replace(f"<a{i}>", e)
    return s


def frases_do_script(): return list(dict.fromkeys(re.findall(r"T\('((?:[^'\\]|\\.)+)'\)", (R / "docs/site.js").read_text(encoding="utf-8"))))
def temas(): return [(t["nome"], t["nota"]) for t in json.loads(re.search(r"\[.*\]", (R / "docs/temas.js").read_text(encoding="utf-8"), re.S)[0])]


def frases():
    """Tudo o que se traduz, na ordem em que aparece."""
    tudo = [f for p in PAGINAS for *_, f, _ in Leitura((R / f"docs/{p}.html").read_text(encoding="utf-8")).achados] + frases_do_script()
    return list(dict.fromkeys(tudo))


# ------------------------------------------------------------------------------------------------------------- traduções
def ler(p): return json.loads(p.read_text(encoding="utf-8")) if p.exists() else {}


def tabela(tag, base, chaves, falhas):
    proprio = ler(AQUI / f"textos/{tag}.json"); de_baixo = ler(AQUI / f"textos/{base}.json") if base else {}
    sobra = [k for k in proprio if k not in chaves]; falta = [k for k in chaves if k not in proprio and k not in de_baixo and not tag.startswith("pt")]
    falhas += [f"{tag}: sobrou {k!r}" for k in sobra] + [f"{tag}: falta {k!r}" for k in falta]
    t = {**{k: k for k in chaves}, **de_baixo, **proprio}
    for k in chaves:
        for e in ("b", "code"):
            if k.count(f"<{e}>") != t[k].count(f"<{e}>") or t[k].count(f"<{e}>") != t[k].count(f"</{e}>"): falhas.append(f"{tag}: <{e}> diferente em {k[:60]!r}")
        if k.count("<a") != t[k].count("<a") or t[k].count("<a") != t[k].count("</a>"): falhas.append(f"{tag}: endereço diferente em {k[:60]!r}")
        if re.findall(r"<code>.*?</code>", k) != re.findall(r"<code>.*?</code>", t[k]): falhas.append(f"{tag}: o código mudou em {k[:60]!r}")
    return t


def dos_temas(tag, base):
    """Os nomes dos temas já estão traduzidos no launcher."""
    app = {**ler(APP / f"{base}.json"), **ler(APP / f"{tag}.json")} if tag != MOLDE else {}
    return {k: app[k] for par in temas() for k in par if app.get(k, k) != k}


# --------------------------------------------------------------------------------------------------------------- páginas
def cabeca(pagina, tag, lista):
    arquivo = "" if pagina == "index" else pagina + ".html"
    # O "es" sem país vale para a América Latina, que não tem etiqueta própria nos buscadores.
    def etiqueta(t, b): return t if t == MOLDE or b or t.startswith("pt") else "zh-Hans" if t == "zh-CN" else t.split("-")[0]
    linhas = [f'<link rel="alternate" hreflang="{etiqueta(t, b)}" href="{SITE}{p + "/" if p else ""}{arquivo}">' for t, _, b, p in lista]
    linhas.append(f'<link rel="alternate" hreflang="x-default" href="{SITE}{arquivo}">')
    if tag == MOLDE:
        mapa = json.dumps({t: p for t, _, _, p in lista}, separators=(",", ":"))
        linhas.insert(0, f"<script>window.IDIOMAS={mapa}</script>\n<script src=\"entrada.js\"></script>")
    return "\n".join(linhas)


def seletor(tag, lista, sobe):
    def item(t, n, p):
        aqui = ' aria-current="true"' if t == tag else ""
        return f'<li><a href="{sobe}{p + "/" if p else ("./" if not sobe else "") + "?l=" + MOLDE}" lang="{t}" hreflang="{t}" data-l="{t}" dir="auto" data-f data-cheio{aqui}>{html.escape(n)}</a></li>'
    return "".join(item(t, n, p) for t, n, _, p in lista)


def pagina(nome, tag, t, lista, imagens):
    molde = (R / f"docs/{nome}.html").read_text(encoding="utf-8"); partes = []; i = 0
    pasta = next(p for x, _, _, p in lista if x == tag); base = next(b for x, _, b, _ in lista if x == tag); sobe = "../" if pasta else ""
    for ini, fim, frase, etiquetas in sorted(Leitura(molde).achados):
        novo = t[frase]
        partes += [molde[i:ini], html.escape(novo, quote=True) if etiquetas is None else devolver(novo, etiquetas) if tag != MOLDE else molde[ini:fim]]; i = fim
    s = "".join(partes) + molde[i:]; curto = tag.split("-")[0]
    direcao = ' dir="rtl"' if curto in RTL else ""
    s = s.replace(f'<html lang="{MOLDE}">', f'<html lang="{tag}"{direcao}>', 1)
    # O que só interessa a quem lê uma tradução (qual texto vale) não aparece na página em português do Brasil.
    if tag == MOLDE: s = re.sub(r"\n<(\w+)[^>]* data-traducao>.*?</\1>", "", s)
    if tag != MOLDE: s = s.replace(f'{SITE}"', f'{SITE}{pasta}/"').replace('content="pt_BR"', f'content="{tag.replace("-", "_")}"')
    s = s.replace("<!--cabeca-->", cabeca(nome, tag, lista), 1).replace("<!--idioma-->", html.escape(next(n for x, n, _, _ in lista if x == tag)), 1).replace("<!--idiomas-->", seletor(tag, lista, sobe), 1)
    if tag != MOLDE:
        # As telas e a prévia mudam com o idioma; as variações por país usam as do idioma de base.
        dono = tag if (imagens / tag).is_dir() else base
        if dono and (imagens / dono).is_dir():
            for f in (imagens / dono).iterdir(): s = s.replace(f"assets/telas/{f.name}", f"assets/telas/{dono}/{f.name}").replace(f"assets/{f.name}", f"assets/telas/{dono}/{f.name}")
        s = re.sub(r'(\b(?:href|src)=")(assets/|estilo\.css|temas\.js|site\.js|idiomas\.js)', r"\1../\2", s)
        script = {k: t[k] for k in frases_do_script() if t[k] != k}; script.update(dos_temas(tag, base))
        s = s.replace('<script src="../site.js">', f"<script>window.TEXTOS={json.dumps(script, ensure_ascii=False, separators=(',', ':')).replace('<', chr(92) + 'u003c')}</script>\n" + '<script src="../site.js">', 1)
    assert "<!--" not in s.replace("<!--email_off-->", ""), f"{nome} {tag}: sobrou uma marca"
    return s


def carimbar(saida):
    """O selo é a impressão digital do que as pessoas veem. Os números de downloads e a lista de versões (.json) mudam sozinhos e ficam de fora:
    por eles, ninguém precisa recarregar. Os arquivos continuam com o mesmo nome, porque as páginas já guardadas por aí os chamam assim."""
    def digital(b): return hashlib.sha256(b).hexdigest()[:12]
    temas_js = saida / "temas.js"; em_dia = saida / "em-dia.js"
    temas_js.write_text(em_dia.read_text(encoding="utf-8") + temas_js.read_text(encoding="utf-8"), encoding="utf-8"); em_dia.unlink()
    nomes = {n: digital((saida / n).read_bytes()) for n in ("estilo.css", "temas.js", "idiomas.js", "site.js", "entrada.js")}; paginas = sorted(saida.rglob("*.html"))
    for f in paginas:
        s, n = re.subn(r'(\b(?:href|src)="(?:\.\./)?)(' + "|".join(map(re.escape, nomes)) + ')"', lambda m: f'{m[1]}{m[2]}?v={nomes[m[2]]}"', f.read_text(encoding="utf-8"))
        assert n >= 3, f"{f}: não achei os arquivos da página"; f.write_text(s, encoding="utf-8")
    selo = digital("\n".join(f"{f.relative_to(saida).as_posix()} {digital(f.read_bytes())}" for f in sorted(saida.rglob("*")) if f.is_file() and f.suffix != ".json").encode())
    for f in paginas:
        s = f.read_text(encoding="utf-8"); assert s.count('<meta charset="utf-8">') == 1, f"{f}: sem lugar para o selo"
        f.write_text(s.replace('<meta charset="utf-8">', f'<meta charset="utf-8">\n<meta name="selo" content="{selo}">'), encoding="utf-8")
    (saida / "selo.txt").write_text(selo + "\n", encoding="utf-8"); return selo


def main():
    if "--frases" in sys.argv: print("\n".join(frases())); return
    saida = pathlib.Path(next((a for a in sys.argv[1:] if not a.startswith("-")), "saida")).resolve(); lista = idiomas(); chaves = frases(); falhas = []
    textos = {t: tabela(t, b, chaves, falhas) for t, _, b, _ in lista}
    for f in (AQUI / "textos").glob("*.json"):
        if f.stem not in textos: falhas.append(f"{f.name} não é um idioma do launcher")
    if falhas: sys.exit("O site não saiu:\n" + "\n".join(falhas))
    assert not saida.exists() or not any(saida.iterdir()), f"{saida} já tem arquivos"
    shutil.copytree(R / "docs", saida, dirs_exist_ok=True)
    for t, _, _, p in lista:
        (saida / p).mkdir(exist_ok=True)
        for n in PAGINAS: (saida / p / f"{n}.html").write_text(pagina(n, t, textos[t], lista, R / "docs/assets/telas"), encoding="utf-8")
    selo = carimbar(saida)
    print(f"{len(lista)} idiomas, {len(lista) * len(PAGINAS)} páginas, {len(chaves)} frases em cada, selo {selo}: {saida}")


main()
