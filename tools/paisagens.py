"""Paisagens nórdicas para a mesa: procura no acervo da Wikipédia fotos em destaque com licença livre, mostra-as no registro
e prepara as escolhidas em 3840 por 2160. Uso: paisagens.py procurar | preparar tools/paisagens.json"""
import base64, html, io, json, re, sys, time, urllib.error, urllib.parse, urllib.request
from PIL import Image, ImageDraw
AGENTE = {"User-Agent": "paisagens-livres/1.0 (python-urllib)"}
API = "https://commons.wikimedia.org/w/api.php?"
LIVRES = re.compile(r"^(CC0|Public domain|CC BY(-SA)? [1-4]\.\d( \w+)?)$", re.I)
BUSCAS = [("Finland lake", "Q"), ("Finland landscape", "Q"), ("Finland", "F"), ("Koli", "Q"), ("Lapland Finland", "Q"), ("Finland autumn", "Q"), ("Finland snow", "Q"), ("Riisitunturi", "Q"), ("Kilpisjärvi", "Q"), ("Nuuksio", "Q"), ("Repovesi", "Q"), ("Finland sunset", "Q"),
          ("Norway", "F"), ("Senja", "Q"), ("Trolltunga", "Q"), ("Norway aurora", "Q"), ("Svalbard", "F"), ("Iceland", "F"), ("Vestrahorn", "Q"), ("Skógafoss", "Q")]
def baixa(url, vezes=4):
    for n in range(vezes):
        try: return urllib.request.urlopen(urllib.request.Request(url, headers=AGENTE), timeout=90).read()
        except urllib.error.HTTPError as e:
            if n == vezes - 1: raise
            time.sleep(max(15, int(e.headers.get("Retry-After") or 0)) * (n + 1))
        except Exception:
            if n == vezes - 1: raise
            time.sleep(6 * (n + 1))
limpa = lambda v: re.sub(r"\s+", " ", html.unescape(re.sub(r"<[^>]+>", " ", v or ""))).strip()
def ficha(p):
    i = p["imageinfo"][0]; m = i.get("extmetadata", {}); v = lambda k: limpa(m.get(k, {}).get("value"))
    return dict(titulo=p["title"], largura=i["width"], altura=i["height"], autor=v("Artist")[:90], credito=v("Credit")[:60], licenca=v("LicenseShortName"), endereco=v("LicenseUrl"), restricoes=v("Restrictions"), sobre=v("ImageDescription")[:150], pagina=i["descriptionurl"], url=i["url"], mini=i.get("thumburl"))
def consulta(**k): return json.loads(baixa(API + urllib.parse.urlencode(dict(action="query", format="json", prop="imageinfo", iiprop="url|size|extmetadata", **k)))).get("query", {}).get("pages", {}).values()
def sai(nome, im, q=80):
    b = io.BytesIO(); im.save(b, "WEBP", quality=q, method=6); s = base64.b64encode(b.getvalue()).decode(); print("@@INICIO " + nome)
    for i in range(0, len(s), 8000): print("@@" + s[i:i + 8000])
    print("@@FIM", flush=True); return len(b.getvalue())
def procurar():
    vistas = {}
    for b, tipo in BUSCAS:
        for selo in (["Quality images"] if tipo == "Q" else ["Featured pictures on Wikimedia Commons"]):
            time.sleep(3)
            try: r = consulta(generator="search", gsrnamespace=6, gsrlimit=24 if tipo == "Q" else 50, gsrsearch=f'incategory:"{selo}" filemime:jpeg filew:>3839 fileh:>2159 {b}', iiurlwidth=960)
            except Exception as e: print("FALHA", b, e); continue
            for p in r:
                f = ficha(p); razao = f["largura"] / f["altura"]
                if p["title"] in vistas or not 1.32 <= razao <= 2.4 or not LIVRES.match(f["licenca"]) or f["restricoes"]: continue
                f["selo"] = "destaque" if selo.startswith("F") else "qualidade"; f["busca"] = b; vistas[p["title"]] = f
    todas = [f for f in vistas.values() if not re.search(r"church|kirk[ko]|train|locomotive|tram|station|portrait|bird|museum|stamp|castle|statue|mayor|president|football|ski jump|butterfly|moth|beetle|insect|flower|mushroom|gull|duck|eagle|\bowls?\b|hotel|building|manor|city hall|\bships?\b|aircraft|squirrel|\(cropped|fox|bear|reindeer|puffin|seal|walrus|\bterns?\b", f["titulo"] + " " + f["sobre"], re.I)]; print("CANDIDATAS", len(todas)); lado = (640, 360); folha = None
    for n, f in enumerate(todas):
        print("FICHA", n, json.dumps({k: v for k, v in f.items() if k not in ("url", "mini", "credito", "restricoes")}, ensure_ascii=False))
        if n % 12 == 0: folha = Image.new("RGB", (lado[0] * 3, lado[1] * 4))
        try:
            im = Image.open(io.BytesIO(baixa(f["mini"]))).convert("RGB"); w, h = im.size; a = w * 9 // 16
            im = im.crop((0, (h - a) // 2, w, (h - a) // 2 + a)) if h > a else im.crop(((w - h * 16 // 9) // 2, 0, (w + h * 16 // 9) // 2, h)); im = im.resize(lado, Image.LANCZOS)
            d = ImageDraw.Draw(im); d.rectangle((0, 0, 62, 26), fill="black"); d.text((8, 6), str(n), fill="white", font_size=16); folha.paste(im, (n % 3 * lado[0], n % 12 // 3 * lado[1]))
        except Exception as e: print("FALHA", n, e)
        if n % 12 == 11 or n == len(todas) - 1: sai(f"folha{n // 12:02d}", folha, 72)
        time.sleep(1.1)
def preparar(lista):
    for e in json.load(open(lista)):
        f = ficha(next(iter(consulta(titles=e["titulo"], iiurlwidth=3840))))
        if not LIVRES.match(f["licenca"]): print("LICENÇA", f); continue
        im = Image.open(io.BytesIO(baixa(f["url"]))); perfil = im.info.get("icc_profile")
        if perfil:
            from PIL import ImageCms
            try: im = ImageCms.profileToProfile(im, ImageCms.ImageCmsProfile(io.BytesIO(perfil)), ImageCms.createProfile("sRGB"), outputMode="RGB")
            except Exception as x: print("PERFIL", x)
        im = im.convert("RGB"); w, h = im.size; z = e.get("zoom", 1.0); cw, ch = (w, w * 9 / 16) if w * 9 / 16 <= h else (h * 16 / 9, h); cw /= z; ch /= z
        x, y = (w - cw) * e.get("x", .5), (h - ch) * e.get("y", .5); assert cw >= 3839, (e, cw)
        im = im.resize((3840, 2160), Image.LANCZOS, box=(x, y, x + cw, y + ch)); n = sai(e["id"], im, e.get("q", 84))
        mini = im.resize((480, 270), Image.LANCZOS); sai("mini-" + e["id"], mini, 78)
        print("PRONTA", json.dumps(dict(id=e["id"], bytes=n, recorte=round(cw), **{k: f[k] for k in ("titulo", "largura", "altura", "autor", "licenca", "endereco", "pagina", "url", "mini")}), ensure_ascii=False), flush=True); time.sleep(4)
if __name__ == "__main__": procurar() if sys.argv[1] == "procurar" else preparar(sys.argv[2])
