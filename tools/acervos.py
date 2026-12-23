#!/usr/bin/env python3
"""Pergunta aos acervos de papel de parede de verdade, pela internet, o que eles respondem hoje.

Não faz parte do aplicativo. Serve para descobrir se um acervo mudou, recusa ou responde vazio antes de culpar a tela.
Uso: python3 tools/acervos.py            (rode no GitHub com [acervos] na mensagem do commit)
"""
import json, sys, time, urllib.error, urllib.parse, urllib.request

APP = "FGLauncher/1.5.1 (https://github.com/maisumfernando/fg-launcher)"
OKHTTP = "okhttp/4.12.0"
enc = lambda v: urllib.parse.quote_plus(v)


def pede(url, agente=APP, bytes_=None):
    r = urllib.request.Request(url, headers={"User-Agent": agente, **({"Range": f"bytes=0-{bytes_}"} if bytes_ else {})})
    t = time.time()
    try:
        with urllib.request.urlopen(r, timeout=25) as x:
            b = x.read()
            return x.status, x.headers.get("Content-Type", ""), b, time.time() - t, x.headers
    except urllib.error.HTTPError as e:
        return e.code, e.headers.get("Content-Type", ""), e.read()[:300], time.time() - t, e.headers
    except Exception as e:
        return 0, str(e), b"", time.time() - t, {}


def conta(nome, url, acha):
    s, tipo, b, dt, _ = pede(url)
    try:
        itens = acha(json.loads(b))
    except Exception as e:
        print(f"{nome}: HTTP {s} {tipo} em {dt:.1f}s, não é o JSON esperado ({e}): {b[:160]!r}")
        return []
    print(f"{nome}: HTTP {s}, {len(itens)} itens em {dt:.1f}s")
    return itens


def imagem(nome, url):
    for quem, ag in (("app", APP), ("okhttp", OKHTTP)):
        s, tipo, b, dt, h = pede(url, ag, 4095)
        print(f"    {nome} como {quem}: HTTP {s} {tipo} {h.get('Content-Range', '')} {h.get('Server', '')} {dt:.1f}s {'' if s in (200, 206) else b[:120]}")


def commons(tema, busca, mostra=0):
    """Pergunta como o aplicativo pergunta: se a busca está ocupada, espera e tenta de novo."""
    for espera in (0, 2, 5, 9):
        time.sleep(espera)
        s, _, b, dt, _ = pede(f"https://commons.wikimedia.org/w/api.php?action=query&format=json&generator=search&gsrnamespace=6&gsrlimit=30&gsroffset=0&gsrsearch={enc(busca)}&prop=imageinfo&iiprop=url%7Csize&iiurlwidth=500")
        j = json.loads(b) if s == 200 else {}
        if "error" not in j and s == 200: break
        print("    ocupado:", j.get("error", {}).get("code", s))
    bons = [(x["title"], x["imageinfo"][0]) for x in j.get("query", {}).get("pages", {}).values() if 1.3 <= x["imageinfo"][0]["width"] / x["imageinfo"][0]["height"] <= 2.4]
    print(f"Commons {tema}: {len(bons)} boas, {sum(1 for _, x in bons if x['width'] >= 3840)} em 4K")
    for t, _ in bons[:mostra]: print("      ", t[5:90])
    time.sleep(1)
    return bons


def categorias():
    """As categorias de fotos em destaque da Wikipédia que têm fotos bastantes. Lê a lista pronta, sem passar pela busca, que vive ocupada."""
    seguir, tudo = {}, []
    for _ in range(12):
        q = {"action": "query", "format": "json", "list": "allcategories", "acprefix": "Featured pictures ", "acprop": "size", "aclimit": "500", "acmin": "30", **seguir}
        s, _, b, _, _ = pede("https://commons.wikimedia.org/w/api.php?" + urllib.parse.urlencode(q)); j = json.loads(b)
        tudo += [(c["*"], c["files"]) for c in j["query"]["allcategories"]]
        if "continue" not in j: break
        seguir = j["continue"]
    print(len(tudo), "categorias:", "; ".join(f"{n[18:]}={f}" for n, f in tudo))


def categoria(nome, mostra=0):
    s, _, b, dt, _ = pede("https://commons.wikimedia.org/w/api.php?" + urllib.parse.urlencode({"action": "query", "format": "json", "list": "categorymembers", "cmtitle": "Category:" + nome, "cmtype": "file", "cmprop": "ids", "cmlimit": "500", "cmsort": "timestamp", "cmdir": "desc"}))
    j = json.loads(b) if s == 200 else {}
    ids = [str(m["pageid"]) for m in j.get("query", {}).get("categorymembers", [])]
    if not ids: print(f"{nome}: vazia, HTTP {s} {j.get('error')}"); return
    s, _, b, dt2, _ = pede("https://commons.wikimedia.org/w/api.php?" + urllib.parse.urlencode({"action": "query", "format": "json", "pageids": "|".join(ids[:40]), "prop": "imageinfo", "iiprop": "url|size|mime|extmetadata", "iiurlwidth": "500"}))
    pags = list(json.loads(b).get("query", {}).get("pages", {}).values())
    bons = [(x["title"], x["imageinfo"][0]) for x in pags if x.get("imageinfo") and x["imageinfo"][0]["mime"] == "image/jpeg" and 1.3 <= x["imageinfo"][0]["width"] / x["imageinfo"][0]["height"] <= 2.4 and x["imageinfo"][0]["width"] >= 2560]
    print(f"{nome}: {len(ids)} fotos, na 1ª página {len(bons)} boas, {sum(1 for _, x in bons if x['width'] >= 3840)} em 4K, {dt + dt2:.1f}s")
    for t, _ in bons[:mostra]: print("      ", t[5:95])


def museu(palavra):
    """Quantas pinturas deitadas o Cleveland traz por página com esta palavra, e quantas o Met encontra."""
    s, _, b, dt, _ = pede(f"https://openaccess-api.clevelandart.org/api/artworks/?q={enc(palavra)}&type=Painting&has_image=1&cc0=1&limit=40&fields=id,images")
    d = json.loads(b).get("data", []) if s == 200 else []
    bons = [x for x in d if x.get("images") and 1.1 <= float(x["images"]["web"]["width"]) / float(x["images"]["web"]["height"]) <= 2.6]
    s2, _, b2, _, _ = pede(f"https://collectionapi.metmuseum.org/public/collection/v1.1/search?hasImages=true&medium=Paintings&limit=400&q={enc(palavra)}")
    print(f"museus, {palavra}: Cleveland {len(d)} obras, {len(bons)} deitadas; The Met {json.loads(b2).get('total') if s2 == 200 else 'HTTP %d' % s2}")


if __name__ == "__main__":
    for n in ("landscape", "sea", "flowers", "impressionism", "japan", "garden", "street", "city", "town", "village", "paris", "venice"): museu(n)
    categorias()
    for n in ("landscapes", "waterfalls", "beaches", "lakes", "mountains", "sunsets", "sunrises and sunsets", "snow", "winter", "autumn", "birds", "lighthouses", "castles", "underwater", "deserts", "bridges", "volcanoes", "forests", "seas", "animals", "cityscapes", "night", "flowers", "architecture", "Brazil", "auroras", "space", "coasts", "gardens"):
        categoria("Featured pictures of " + n, 3)
    categoria("Featured pictures on Wikimedia Commons", 3)

# As fotos do ano da Wikipédia: escolhidas por milhares de votos. Que categorias existem, e o que há nelas?
W = "https://commons.wikimedia.org/w/api.php?action=query&format=json"
for p in ("Picture of the Year", "Pictures of the Year", "Pictures of the year", "POTY", "Picture of the year", "Commons Picture of the Year"):
    s, _, b, dt, _ = pede(f"{W}&list=allcategories&acprefix={enc(p)}&aclimit=60&acprop=size")
    try: print("categorias", p, [(c["*"], c.get("files", 0)) for c in json.loads(b)["query"]["allcategories"]])
    except Exception as e: print("categorias", p, s, e, b[:120])
for c in ("Featured pictures on Wikimedia Commons", "Pictures of the Year (2012)", "Pictures of the Year (2022)", "Picture of the Year 2023 finalists"):
    s, _, b, dt, _ = pede(f"{W}&list=categorymembers&cmtitle={enc('Category:' + c)}&cmtype=file&cmlimit=5"); print("dentro de", c, b[:300])
for t in ("Commons:Picture of the Year/2023/Results", "Commons:Picture of the Year/2022/Results", "Commons:Picture of the Year/2024/Results"):
    s, _, b, dt, _ = pede(f"{W}&titles={enc(t)}&prop=images&imlimit=60"); print("resultado", t, b[:900])
