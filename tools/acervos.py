#!/usr/bin/env python3
"""Pergunta aos acervos de papel de parede de verdade, pela internet, o que eles respondem hoje.

Não faz parte do aplicativo. Serve para descobrir se um acervo mudou, recusa ou responde vazio antes de culpar a tela.
Uso: python3 tools/acervos.py            (rode no GitHub com [acervos] na mensagem do commit)
"""
import json, sys, time, urllib.error, urllib.parse, urllib.request

APP = "FGLauncher/1.4 (https://github.com/maisumfernando/fg-launcher)"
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


if __name__ == "__main__":
    w = "https://wallhaven.cc/api/v1/search?q={}&categories=100&purity=100&sorting={}&atleast=2560x1440&ratios=16x9,16x10&page=1"
    for t, o in (("landscape", "toplist&topRange=1y"), ("mountains", "favorites"), ("dark nature", "favorites"), ("city night", "favorites"), ("minimalism", "favorites")):
        i = conta(f"Wallhaven {t}", w.format(enc(t), o), lambda j: j["data"])
        if i and t in ("landscape", "mountains"):
            imagem("miniatura", i[0]["thumbs"]["large"]); imagem("inteira", i[0]["path"])
            print("    tamanhos", sorted(x["file_size"] // 1000 for x in i))
    for c in sys.argv[1:] or ["photography@lemmy.world", "wildlifephotography@lemmy.world", "astrophotography@lemmy.world", "pics@lemmy.world", "wallpapers@lemmy.world", "wallpapers@lemmy.ml", "naturephotography@lemmy.world", "landscape_photography@lemmy.world"]:
        p = conta(f"Lemmy {c}", f"https://lemmy.world/api/v3/post/list?community_name={enc(c)}&sort=TopYear&limit=50&page=1", lambda j: j["posts"])
        if p: print("    com foto", sum(1 for x in p if str(x["post"].get("url_content_type", "")).startswith("image/")), "hosts", sorted({x["post"].get("url", "").split("/")[2] for x in p if x["post"].get("url", "").startswith("http")})[:8])
    for q in ("landscape", "nature", "wallpaper", "mountains", "photography", "earth"):
        for r in conta(f"Lemmy procura {q}", f"https://lemmy.world/api/v3/search?q={q}&type_=Communities&limit=30&sort=TopAll&listing_type=All", lambda j: sorted(j["communities"], key=lambda r: -r["counts"]["subscribers"]))[:7]:
            c = r["community"]; print("   ", c["name"], c["actor_id"].split("/")[2], r["counts"]["subscribers"], r["counts"]["posts"], "nsfw" if c["nsfw"] else "", repr(c["title"])[:50])
    for t in ("", "mountain", "Brazil", "waterfall", "beach", "desert", "snow", "underwater", "sunset", "aurora", "lighthouse", "bridge", "castle", "garden", "birds", "butterfly", "lake", "volcano", "autumn"):
        b = f'incategory:"Featured pictures on Wikimedia Commons" filemime:jpeg filew:>3000 {t}'
        i = conta(f"Commons {t or 'tudo'}", f"https://commons.wikimedia.org/w/api.php?action=query&format=json&generator=search&gsrnamespace=6&gsrlimit=30&gsroffset=0&gsrsearch={enc(b)}&prop=imageinfo&iiprop=url%7Csize&iiurlwidth=500", lambda j: list(j["query"]["pages"].values()))
        bons = [x["imageinfo"][0] for x in i if 1.3 <= x["imageinfo"][0]["width"] / x["imageinfo"][0]["height"] <= 2.4]
        print("    na proporção", len(bons), "4K", sum(1 for x in bons if x["width"] >= 3840))
        if bons and t in ("", "waterfall"):
            imagem("miniatura", bons[0]["thumburl"]); print("   ", bons[0]["thumburl"])
            import re
            imagem("4K", re.sub(r"/\d+px-", "/3840px-", bons[0]["thumburl"])); imagem("inteira", bons[0]["url"])
    for t in ("nebula", "earth from space", "galaxy", "mars surface", "moon", "aurora", "launch"):
        i = conta(f"NASA {t}", f"https://images-api.nasa.gov/search?q={enc(t)}&media_type=image&page_size=40&page=1", lambda j: j["collection"]["items"])
        if i:
            u = i[0]["links"][0]["href"].replace("http://", "https://").replace(" ", "%20"); imagem("miniatura", u); imagem("grande", u.replace("~thumb", "~large").replace("~medium", "~large").replace("~small", "~large"))
    for t in ("landscape", "sea", "flowers", "impressionism", "japan", "garden", "street"):
        i = conta(f"Met {t}", f"https://collectionapi.metmuseum.org/public/collection/v1.1/search?hasImages=true&medium=Paintings&limit=400&q={t}", lambda j: j["objectIDs"])
        if i and t == "landscape":
            o = json.loads(pede(f"https://collectionapi.metmuseum.org/public/collection/v1/objects/{i[0]}")[2] or b"{}"); print("   ", o.get("title"), o.get("primaryImageSmall"))
            if o.get("primaryImageSmall"): imagem("miniatura", o["primaryImageSmall"]); imagem("inteira", o["primaryImage"])
        i = conta(f"Cleveland {t}", f"https://openaccess-api.clevelandart.org/api/artworks/?q={t}&type=Painting&has_image=1&cc0=1&limit=40&skip=0&fields=id,title,creators,creation_date,images", lambda j: j["data"])
        if i and t == "landscape": imagem("miniatura", i[0]["images"]["web"]["url"]); imagem("impressão", i[0]["images"]["print"]["url"])
    i = conta("Bing pt-BR", "https://www.bing.com/HPImageArchive.aspx?format=js&idx=0&n=8&mkt=pt-BR", lambda j: j["images"])
    if i: imagem("miniatura", f"https://www.bing.com{i[0]['urlbase']}_1920x1080.jpg&w=480&h=270"); imagem("4K", f"https://www.bing.com{i[0]['urlbase']}_UHD.jpg")
