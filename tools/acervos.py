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


if __name__ == "__main__":
    d = 'incategory:"Featured pictures on Wikimedia Commons" filemime:jpeg filew:>3000 '
    for t in ("landscape", "waterfall", "beach", "lake", "sunset", "snow", "autumn", "bird", "lighthouse", "castle", "underwater", "desert", "bridge", "volcano", "mountain", "sea", "forest", "animal", "city", "night", "Brazil", "flower", "architecture"):
        commons(t, d + t, 6 if t in ("landscape", "underwater", "beach", "snow", "autumn", "castle", "bridge", "volcano", "night") else 0)
    commons("deepcat", 'deepcat:"Featured pictures of landscapes" filemime:jpeg filew:>3000', 6)
    commons("incategory landscapes", 'incategory:"Featured pictures of landscapes" filemime:jpeg filew:>3000', 6)
    for t in ("nebula", "earth from space", "galaxy", "mars surface", "moon", "jupiter", "saturn"):
        for it in conta(f"NASA {t}", f"https://images-api.nasa.gov/search?q={enc(t)}&media_type=image&page_size=40&page=1", lambda j: j["collection"]["items"])[:2]:
            print("   ", [(l["href"].split("~")[-1], l.get("width"), l.get("size")) for l in it["links"]])
    for c in ("photography@lemmy.world", "travelphotography@lemmy.world", "wildlifephotography@lemmy.world", "astrophotography@lemmy.world", "wallpapers@lemmy.ca", "nature@lemmy.world", "photography@lemmy.ml", "abandoned@lemmy.world", "reclaimedbynature@lemmy.world"):
        p = conta(f"Lemmy {c}", f"https://lemmy.world/api/v3/post/list?community_name={enc(c)}&sort=TopYear&limit=50&page=1", lambda j: j["posts"])
        CASAS = {"lemmy.world", "lemmy.ml", "sh.itjust.works", "lemmy.ca", "feddit.org", "lemmy.zip", "programming.dev", "discuss.tchncs.de", "sopuli.xyz", "beehaw.org", "aussie.zone", "slrpnk.net", "lemmy.dbzer0.com", "i.imgur.com"}
        ok = [x for x in p if x["post"].get("url", "").startswith("https://") and x["post"]["url"].split("/")[2] in CASAS and not x["post"].get("nsfw") and 1.25 <= ((x.get("image_details") or {}).get("width") or 16) / ((x.get("image_details") or {}).get("height") or 9) <= 2.6]
        print("    servem", len(ok), "largura", sorted((x.get("image_details") or {}).get("width") or 0 for x in ok)[-12:], [x["post"]["name"][:40] for x in ok[:5]])
