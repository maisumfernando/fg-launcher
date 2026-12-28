#!/usr/bin/env python3
"""Pergunta à Wikipédia de verdade, pela internet, o que ela traz de cada campeonato: tabelas, jogos e com que atraso.

Não faz parte do aplicativo. Uso: python3 tools/futebol.py (rode no GitHub com [futebol] na mensagem do commit).
"""
import base64, collections, gzip, html.parser, json, re, sys, time, urllib.error, urllib.parse, urllib.request

APP = "FGLauncher/1.6 (https://github.com/maisumfernando/fg-launcher)"


def pede(url):
    r = urllib.request.Request(url, headers={"User-Agent": APP})
    for espera in (0, 3, 10, 30):
        time.sleep(espera)
        try:
            with urllib.request.urlopen(r, timeout=40) as x: return x.status, x.read(), x.headers
        except urllib.error.HTTPError as e:
            if e.code not in (429, 503): return e.code, e.read()[:300], e.headers
            print("   ocupado:", e.code, e.headers.get("Retry-After"))
        except Exception as e: print("   falhou:", e)
    return 0, b"", {}


def api(lingua, **p):
    s, b, h = pede(f"https://{lingua}.wikipedia.org/w/api.php?" + urllib.parse.urlencode({"format": "json", "formatversion": 2, **p}))
    return json.loads(b) if s == 200 else {"error": s}


class Paginas(html.parser.HTMLParser):
    """Uma lista de tabelas: cabeçalho, linhas e a seção em que estão; e as caixas de jogo."""
    def __init__(self):
        super().__init__(); self.pilha = []; self.tabelas = []; self.secao = ""; self.titulo = None; self.classes = collections.Counter(); self.fora = 0
    def handle_starttag(self, t, a):
        a = dict(a); c = a.get("class") or ""
        if t in ("h2", "h3", "h4", "h5"): self.titulo = ""
        for x in c.split():
            if re.search("vevent|footballbox|jogo|fhome|partida", x): self.classes[x] += 1
        if t in ("style", "script"): self.fora += 1
        if t == "table": self.pilha.append({"secao": self.secao, "classe": c, "linhas": [], "cel": None})
        elif self.pilha:
            if t == "tr": self.pilha[-1]["linhas"].append([])
            elif t in ("td", "th"):
                if not self.pilha[-1]["linhas"]: self.pilha[-1]["linhas"].append([])
                self.pilha[-1]["cel"] = [t, ""]; self.pilha[-1]["linhas"][-1].append(self.pilha[-1]["cel"])
    def handle_endtag(self, t):
        if t in ("style", "script"): self.fora -= 1
        if t in ("h2", "h3", "h4", "h5") and self.titulo is not None: self.secao = self.titulo.strip(); self.titulo = None
        if t == "table" and self.pilha: self.tabelas.append(self.pilha.pop())
    def handle_data(self, d):
        if self.fora: return
        if self.titulo is not None: self.titulo += d
        if self.pilha and self.pilha[-1]["cel"]: self.pilha[-1]["cel"][1] += d


limpa = lambda s: re.sub(r"\s+", " ", re.sub(r"\[[^\]]*\]", "", s)).strip()


def olha(lingua, titulo, amostras=2, tudo=False):
    j = api(lingua, action="parse", page=titulo, prop="text|revid", redirects=1, disableeditsection=1, disablelimitreport=1)
    if "parse" not in j: print(f"\n### {lingua}: {titulo}: NÃO EXISTE", j.get("error")); return
    t = j["parse"]["text"]; p = Paginas(); p.feed(t)
    print(f"\n### {lingua}: {j['parse']['title']} ({len(t) // 1024} KB), caixas de jogo: {dict(p.classes)}")
    for x in p.tabelas:
        linhas = [[limpa(c[1]) for c in l] for l in x["linhas"] if l]
        if not linhas or "nav" in x["classe"] or "infobox" in x["classe"]: continue
        cab = linhas[0]
        texto = " ".join(cab)
        bom = re.search(r"\b(Pts?|P)\b.*\bJ\b|\bV\b.*\bE\b.*\bD\b|Pld|Data|Gols|Artilh|Placar|Hor[aá]rio", texto)
        if bom or tudo:
            print(f"  [{x['secao'][:40]}] {len(linhas)} linhas; {x['classe'][:30]}; {' | '.join(cab)[:150]}")
            for l in linhas[1:1 + amostras]: print("       ", " | ".join(l)[:200])
    time.sleep(1.2)


def existe(lingua, titulos):
    achou = {}
    for i in range(0, len(titulos), 40):
        j = api(lingua, action="query", titles="|".join(titulos[i:i + 40]), redirects=1, prop="revisions", rvprop="timestamp|size")
        volta = {}
        for x in j.get("query", {}).get("normalized", []) + j.get("query", {}).get("redirects", []): volta[x["to"]] = x["from"]
        for x in j.get("query", {}).get("pages", []):
            achou[x["title"]] = (volta.get(x["title"]), x["revisions"][0]["timestamp"], x["revisions"][0]["size"]) if "revisions" in x else None
        time.sleep(1)
    return achou


def historico(lingua, titulo, de, ate):
    j = api(lingua, action="query", titles=titulo, redirects=1, prop="revisions", rvprop="timestamp|comment|size", rvstart=de, rvend=ate, rvdir="newer", rvlimit=100)
    r = j.get("query", {}).get("pages", [{}])[0].get("revisions", [])
    print(f"\n--- {titulo}: {len(r)} edições de {de} a {ate}")
    print("   ", "; ".join(f"{x['timestamp'][5:16]} {x.get('comment', '')[:24]}" for x in r[:40]))


UF = ["Paulista", "Carioca", "Gaúcho", "Mineiro", "Paranaense", "Catarinense", "Baiano", "Pernambucano", "Cearense", "Goiano", "Paraense", "Amazonense",
      "Mato-Grossense", "Sul-Mato-Grossense", "Brasiliense", "Capixaba", "Alagoano", "Paraibano", "Potiguar", "Sergipano", "Maranhense", "Piauiense",
      "Tocantinense", "Acreano", "Rondoniense", "Roraimense", "Amapaense"]


def tudo():
    for ano in (2026, 2027):
        t = [f"Campeonato {u} de Futebol de {ano}" for u in UF] + [f"Campeonato Brasileiro de Futebol de {ano} - Série {s}" for s in "ABCD"] + \
            [f"Copa do Brasil de Futebol de {ano}", f"Supercopa do Brasil de {ano}", f"Copa do Nordeste de Futebol de {ano}", f"Copa Verde de Futebol de {ano}", f"Copa Libertadores da América de {ano}",
             f"Copa Sul-Americana de {ano}", f"Recopa Sul-Americana de {ano}", f"Campeonato Brasileiro de Futebol Feminino de {ano} - Série A1", f"Copa Intercontinental da FIFA de {ano}",
             f"Resultados do Campeonato Brasileiro de Futebol de {ano} - Série A", f"Resultados do Campeonato Brasileiro de Futebol de {ano} - Série A (primeiro turno)"]
        print(f"\n===== {ano}")
        for k, v in existe("pt", t).items(): print("  ", "sim" if v else "NÃO", k, v or "")
    t = ["Liga dos Campeões da UEFA de 2026–27", "Liga dos Campeões da UEFA de 2026-27", "Liga Europa da UEFA de 2026–27", "Premier League de 2026–27", "La Liga de 2026–27", "Bundesliga de 2026–27", "Serie A de 2026–27",
         "Ligue 1 de 2026–27", "Primeira Liga de 2026–27", "Campeonato Inglês de Futebol de 2026–27", "Campeonato Espanhol de Futebol de 2026–27", "Campeonato Italiano de Futebol de 2026–27", "Campeonato Alemão de Futebol de 2026–27", "Campeonato Francês de Futebol de 2026–27", "Campeonato Português de Futebol de 2026–27"]
    print("\n===== Europa")
    for k, v in existe("pt", t).items(): print("  ", "sim" if v else "NÃO", k, v or "")
    for q in ("Resultados do Campeonato Brasileiro de Futebol de 2026", "Campeonato Tocantinense de Futebol de 2026", "Copa do Nordeste de 2026", "Copa Libertadores da América de 2027"):
        j = api("pt", action="query", list="prefixsearch", pssearch=q, pslimit=12); print("  busca", q, "->", [x["title"] for x in j.get("query", {}).get("prefixsearch", [])])
    olha("pt", "Campeonato Brasileiro de Futebol de 2026 - Série A", tudo=True)
    olha("pt", "Campeonato Paulista de Futebol de 2026", tudo=True)
    olha("pt", "Campeonato Paulista de Futebol de 2027", tudo=True)
    olha("pt", "Campeonato Carioca de Futebol de 2026")
    olha("pt", "Campeonato Gaúcho de Futebol de 2026")
    olha("pt", "Campeonato Mineiro de Futebol de 2026")
    olha("pt", "Campeonato Tocantinense de Futebol de 2026")
    olha("pt", "Copa do Brasil de Futebol de 2026")
    olha("pt", "Copa Libertadores da América de 2026")
    for x in ("2026–27 UEFA Champions League league phase", "2026–27 Premier League", "2026 Campeonato Brasileiro Série A", "2026 Copa do Brasil", "2026 Copa Libertadores group stage", "2027 Campeonato Paulista", "2026 Campeonato Paulista", "2026 Campeonato Carioca"): olha("en", x)
    historico("pt", "Campeonato Brasileiro de Futebol de 2026 - Série A", "2026-11-20T00:00:00Z", "2026-12-10T00:00:00Z")
    historico("pt", "Campeonato Carioca de Futebol de 2026", "2026-01-10T00:00:00Z", "2026-02-10T00:00:00Z")
    historico("pt", "Campeonato Tocantinense de Futebol de 2026", "2026-01-10T00:00:00Z", "2026-04-10T00:00:00Z")
    for f in ("2026-27/en.1.json", "2026-27/es.1.json", "2026/br.1.json", "2026-27/uefa.cl.json"):
        s, b, h = pede("https://raw.githubusercontent.com/openfootball/football.json/master/" + f); print("\nopenfootball", f, s, len(b))
        if s == 200:
            j = json.loads(b); m = j["matches"]; feitos = [x for x in m if x.get("score")]; print("   ", len(m), "jogos,", len(feitos), "com placar; último:", feitos[-1:], "próximo:", [x for x in m if not x.get("score")][:1])


def padroes():
    """Os títulos que o aplicativo espera, tirados do próprio catálogo."""
    s = open("app/src/main/java/com/fglauncher/app/football/Cups.kt", encoding="utf-8").read(); saida = []
    for l in s.splitlines():
        m = re.match(r'\s+(Cup|state|few)\("([^"]+)"', l)
        if not m: continue
        if m[1] == "few": n = re.search(r'few\("[^"]+", "([^"]+)"', l)[1]; saida.append((m[2], "pt", [f"Campeonato {n} de Futebol de {{a}}", f"Campeonato {n} de Futebol de {{a}} - Série A"], [])); continue
        ingles = "english = true" in l; ps = [x for x in re.findall(r'"([^"]*\{[at]\}[^"]*)"', l)]; ini = [x for x in ps if re.match(r"\{[at]\} ", x)]
        saida.append((m[2], "en" if ingles else "pt", [x for x in ps if x not in ini or ingles and x == ps[0]], [x for x in ini if not (ingles and x == ps[0])]))
    return saida


def procura(lingua, q, limite=500):
    j = api(lingua, action="query", list="search", srsearch=q, srlimit=limite, srprop="", srinfo="totalhits"); time.sleep(1.5)
    x = j.get("query", {}); return x.get("searchinfo", {}).get("totalhits"), [r["title"] for r in x.get("search", [])]


def virada():
    """O que já existe do ano que vem, com que nome, e se os nomes esperados se repetem de um ano para o outro."""
    cat = padroes(); troca = lambda p, a: p.replace("{a}", str(a)).replace("{t}", f"{a}–{(a + 1) % 100:02d}")
    for lingua in ("pt", "en"):
        linhas = {}
        for ano in range(2022, 2029):
            quer = {}
            for (i, l, ps, js) in cat:
                for p in (ps if l == lingua else []) + (js if lingua == "en" else []): quer[troca(p, ano)] = (i, p)
            tit = list(quer)
            for k in range(0, len(tit), 45):
                j = api(lingua, action="query", titles="|".join(tit[k:k + 45]), redirects=1, prop="info").get("query", {}); time.sleep(1)
                vai = {x["from"]: x for x in j.get("redirects", [])}; tem = {x["title"]: x for x in j.get("pages", []) if not x.get("missing")}
                for t in tit[k:k + 45]:
                    fim = vai[t]["to"] if t in vai else t; x = tem.get(fim)
                    if x: linhas.setdefault(quer[t], {})[ano] = f"{x['length'] // 1000}K" + (f" -> {fim}" + ("#" + vai[t]["tofragment"] if "tofragment" in vai[t] else "") if t in vai else "")
        print(f"\n===== {lingua}: em que anos cada título existe")
        for (i, l, ps, js) in cat:
            for p in (ps if l == lingua else []) + (js if lingua == "en" else []): print("  ", i, "|", p, "|", linhas.get((i, p), {}))
    for q in ("intitle:2027 intitle:campeonato", "intitle:2027 intitle:copa", "intitle:2027 -intitle:campeonato -intitle:copa", "intitle:2026 intitle:campeonato intitle:futebol", "intitle:2026 intitle:copa", "intitle:2026 -intitle:campeonato -intitle:copa intitle:futebol", "intitle:\"2027–28\""):
        n, r = procura("pt", q); print(f"\n== pt busca {q}: {n}"); print("  " + " ; ".join(sorted(r)))
    for q in ("intitle:2027 intitle:season intitle:Palmeiras", "intitle:2027 intitle:season", "intitle:\"2027–28\"", "intitle:2027 (intitle:copa OR intitle:campeonato)", "intitle:\"2026–27\" intitle:\"Serie A\"", "intitle:\"2026–27\" intitle:\"Primeira Liga\"", "intitle:\"2026–27\" intitle:\"Europa League\""):
        n, r = procura("en", q); print(f"\n== en busca {q}: {n}"); print("  " + " ; ".join(sorted(r)[:260]))
    # O endereço da edição seguinte, escrito na página da de agora.
    for (i, l, ps, js) in cat:
        a = 2026; j = api(l, action="query", titles="|".join(troca(p, a) for p in ps), redirects=1, prop="links", pllimit=500, plnamespace=0).get("query", {}); time.sleep(0.6)
        seg = sorted({x["title"] for p in j.get("pages", []) for x in p.get("links", []) if str(a + 1) in x["title"] and str(a) + "–" not in x["title"]}); print("  seguinte", i, seg[:6])
    for (i, l, ps, js) in cat:
        for p in ps:
            if i in ("serie-a", "serie-b", "serie-c", "serie-d", "copa-do-brasil", "paulista", "carioca", "pernambucano", "baiano", "amazonense", "acreano", "goiano", "paranaense", "sergipano", "recopa", "intercontinental", "nordeste") or i == "paraense": guarda(l, troca(p, 2027), "v27-" + i)


def guarda(lingua, titulo, nome):
    """A página inteira no registro, comprimida, para as provas de leitura feitas fora daqui."""
    j = api(lingua, action="parse", page=titulo, prop="text", redirects=1, disableeditsection=1, disablelimitreport=1); time.sleep(1)
    if "parse" not in j: print("sem página:", titulo); return
    b = base64.b64encode(gzip.compress(j["parse"]["text"].encode())).decode(); print("@@INICIO", nome)
    for i in range(0, len(b), 4000): print("@@" + b[i:i + 4000])
    print("@@FIM", nome, j["parse"]["title"])

# A América Latina, para a 1.8: que página existe de cada país, em que língua, e se o nome se repete de um ano para o outro. {a} é o ano; {t}, a temporada.
LATINA = {
    "mexico": ("t", ["{t} Liga MX season"], ["Campeonato Mexicano de Futebol de {t}", "Liga MX de {t}", "Campeonato Mexicano de Futebol de {a}"]), "mexico-exp": ("t", ["{t} Liga de Expansión MX season"], []), "mexico-fem": ("t", ["{t} Liga MX Femenil season", "{t} Liga Femenil season"], []),
    "argentina": ("a", ["{a} AFA Liga Profesional de Fútbol", "{a} Argentine Primera División"], ["Campeonato Argentino de Futebol de {a} – Primeira Divisão", "Campeonato Argentino de Futebol de {a} - Primeira Divisão"]), "copa-argentina": ("a", ["{a} Copa Argentina"], ["Copa Argentina de {a}"]),
    "colombia": ("a", ["{a} Categoría Primera A season", "{a} Liga DIMAYOR"], ["Campeonato Colombiano de Futebol de {a}", "Campeonato Colombiano de Futebol de {a} – Primeira Divisão"]), "chile": ("a", ["{a} Chilean Primera División", "{a} Liga de Primera", "{a} Campeonato Nacional Primera División"], ["Campeonato Chileno de Futebol de {a}", "Campeonato Chileno de Futebol de {a} – Primeira Divisão"]),
    "venezuela": ("a", ["{a} Liga FUTVE", "{a} Venezuelan Primera División season", "{a} Venezuelan Primera División"], ["Campeonato Venezuelano de Futebol de {a}", "Campeonato Venezuelano de Futebol de {a} – Primeira Divisão"]), "uruguai": ("a", ["{a} Liga AUF Uruguaya", "{a} Uruguayan Primera División season"], ["Campeonato Uruguaio de Futebol de {a}", "Campeonato Uruguaio de Futebol de {a} – Primeira Divisão"]),
    "peru": ("a", ["{a} Liga 1 (Peru)", "{a} Peruvian Primera División season", "{a} Peruvian Primera División"], ["Campeonato Peruano de Futebol de {a}", "Campeonato Peruano de Futebol de {a} – Primeira Divisão"]), "equador": ("a", ["{a} LigaPro Serie A", "{a} Ecuadorian Serie A", "{a} Campeonato Ecuatoriano de Fútbol Serie A"], ["Campeonato Equatoriano de Futebol de {a}", "Campeonato Equatoriano de Futebol de {a} – Série A", "Campeonato Equatoriano de Futebol de {a} - Série A"]),
    "paraguai": ("a", ["{a} Copa de Primera", "{a} Paraguayan Primera División season", "{a} Paraguayan Primera División"], ["Campeonato Paraguaio de Futebol de {a}", "Campeonato Paraguaio de Futebol de {a} – Primeira Divisão"]), "bolivia": ("a", ["{a} FBF División Profesional", "{a} Bolivian Primera División season", "{a} Bolivian Primera División"], ["Campeonato Boliviano de Futebol de {a}", "Campeonato Boliviano de Futebol de {a} – Primeira Divisão"]),
    "costa-rica": ("t", ["{t} Liga FPD", "{t} Costa Rican Primera División season"], []), "guatemala": ("t", ["{t} Liga Guate", "{t} Liga Nacional de Guatemala", "{t} Liga Bantrab"], []), "honduras": ("t", ["{t} Liga Nacional de Honduras", "{t} Honduran Liga Nacional", "{t} Honduran Liga Nacional season", "{t} Honduran Liga Hondubet"], []), "el-salvador": ("t", ["{t} Primera División de El Salvador", "{t} Primera División de Fútbol Profesional"], []), "panama": ("a", ["{a} Liga Panameña de Fútbol", "{a} Liga Panameña de Fútbol season"], []), "nicaragua": ("t", ["{t} Liga Primera de Nicaragua"], []), "dominicana": ("t", ["{t} Liga Dominicana de Fútbol", "{t} Liga Dominicana de Fútbol season"], []),
    "concacaf": ("a", ["{a} CONCACAF Champions Cup"], ["Copa dos Campeões da CONCACAF de {a}"]), "leagues-cup": ("a", ["{a} Leagues Cup"], []),
}


def latina():
    troca = lambda p, a: p.replace("{a}", str(a)).replace("{t}", f"{a}–{(a + 1) % 100:02d}"); tem = {}
    for lingua, qual in (("en", 1), ("pt", 2)):
        quer = {troca(p, a): (i, p, a) for i, v in LATINA.items() for p in v[qual] for a in range(2023, 2028)}; tit = list(quer)
        for k in range(0, len(tit), 45):
            j = api(lingua, action="query", titles="|".join(tit[k:k + 45]), redirects=1, prop="info").get("query", {}); time.sleep(1)
            vai = {x["from"]: x for x in j.get("redirects", [])}; ha = {x["title"]: x for x in j.get("pages", []) if not x.get("missing")}
            for t in tit[k:k + 45]:
                fim = vai[t]["to"] if t in vai else t
                if fim in ha: tem.setdefault((quer[t][0], lingua, quer[t][1]), {})[quer[t][2]] = (ha[fim]["length"] // 1000, fim if t in vai else "", vai.get(t, {}).get("tofragment", ""), ha[fim]["touched"][:10])
    for k, v in sorted(tem.items()): print("  ", " | ".join(k), "|", {a: f"{x[0]}K {x[3]}" + (f" -> {x[1]}#{x[2]}" if x[1] else "") for a, x in sorted(v.items())})
    print("sem página nenhuma:", [i for i in LATINA if not any(k[0] == i for k in tem)])
    for q in ("intitle:2026 intitle:campeonato intitle:futebol -intitle:brasileiro intitle:divisão", "intitle:2026 intitle:mexicano", "intitle:2026 intitle:liga", "intitle:\"2026–27\" intitle:liga"):
        n, r = procura("pt", q); print(f"\n== pt busca {q}: {n}"); print("  " + " ; ".join(sorted(r)[:120]))
    for q in ("intitle:2026 intitle:season incategory:\"2026 in South American football\"", "intitle:2026 intitle:\"Primera División\"", "intitle:\"2026–27\" intitle:Liga -intitle:season", "intitle:\"2026–27\" intitle:Primera"):
        n, r = procura("en", q); print(f"\n== en busca {q}: {n}"); print("  " + " ; ".join(sorted(r)[:120]))
    # A edição de agora e a que acabou, de cada país, na melhor página que houver, para as provas de leitura.
    for i, v in LATINA.items():
        feitas = set()
        for (n, l, p), anos in sorted(tem.items(), key=lambda x: -max(y[0] for y in x[1].values())):
            if n != i: continue
            for a in (2026, 2025):
                if a in anos and (l, a) not in feitas and anos[a][0] > 8: feitas.add((l, a)); guarda(l, anos[a][1] or troca(p, a), f"{i}-{l}-{a}")


def turnos():
    """As páginas da fase final do México, as de 2027 que já existem e uma da Europa, inteiras, para as provas de leitura."""
    for nome, t in {"mx-ap-2026": "Apertura 2026 Liga MX final phase", "mx-ap-2025": "Apertura 2025 Liga MX final phase", "mx-cl-2026": "Clausura 2026 Liga MX final phase", "argentina-2027": "2027 AFA Liga Profesional de Fútbol", "colombia-2027": "2027 Liga DIMAYOR", "uruguai-2027": "2027 Liga AUF Uruguaya", "concacaf-2027": "2027 CONCACAF Champions Cup", "italia-2026": "2026–27 Serie A", "portugal-2026": "2026–27 Primeira Liga", "italia-2025": "2025–26 Serie A", "river-2026": "2026 Club Atlético River Plate season", "america-2026": "2026–27 Club América season"}.items(): guarda("en", t, nome)


# Os clubes da primeira divisão de cada vizinho, pelo artigo em inglês, para a lista de times do coração.
CLUBES = {"argentina": ["Argentinos Juniors", "Atlético Tucumán", "Barracas Central", "Boca Juniors", "Central Córdoba de Santiago del Estero", "Club Atlético Aldosivi", "Club Atlético Banfield", "Club Atlético Belgrano", "Club Atlético Huracán", "Club Atlético Independiente", "Club Atlético Lanús", "Club Atlético Platense", "Club Atlético River Plate", "Club Atlético Sarmiento", "Club Atlético Tigre", "Club Atlético Vélez Sarsfield", "Club de Gimnasia y Esgrima La Plata", "Defensa y Justicia", "Deportivo Riestra", "Estudiantes de La Plata", "Estudiantes de Río Cuarto", "Gimnasia y Esgrima de Mendoza", "Godoy Cruz Antonio Tomba", "Independiente Rivadavia", "Instituto Atlético Central Córdoba", "Newell's Old Boys", "Racing Club de Avellaneda", "Rosario Central", "San Lorenzo de Almagro", "San Martín de San Juan", "Talleres de Córdoba", "Unión de Santa Fe"],
          "bolivia": ["Academia del Balompié Boliviano", "C.A. Nacional Potosí", "C.D. Jorge Wilstermann", "C.D. Real Tomayapo", "C.D. San Antonio Bulo Bulo", "CDT Real Oruro", "Club Always Ready", "Club Aurora", "Club Blooming", "Club Bolívar", "Club Deportivo Guabirá", "Club Independiente Petrolero", "Club Real Potosí", "F.C. Universitario de Vinto", "GV San José", "Oriente Petrolero", "The Strongest"],
          "chile": ["Audax Italiano", "C.D. Cobresal", "C.D. Universidad de Concepción", "Club Deportivo Palestino", "Club Deportivo Universidad Católica", "Club Universidad de Chile", "Colo-Colo", "Coquimbo Unido", "Deportes Concepción (Chile)", "Deportes Iquique", "Deportes La Serena", "Deportes Limache", "Everton de Viña del Mar", "Huachipato FC", "O'Higgins F.C.", "Unión Española", "Unión La Calera", "Ñublense"],
          "colombia": ["Alianza Valledupar F.C.", "América de Cali", "Atlético Bucaramanga", "Atlético Junior", "Atlético Nacional", "Boyacá Chicó F.C.", "Cúcuta Deportivo", "Deportes Tolima", "Deportivo Cali", "Deportivo Pasto", "Deportivo Pereira", "Envigado F.C.", "Fortaleza C.E.I.F.", "Fortaleza F.C.", "Independiente Medellín", "Independiente Santa Fe", "Internacional de Bogotá", "Jaguares de Córdoba", "La Equidad", "Llaneros F.C.", "Millonarios F.C.", "Once Caldas", "Unión Magdalena", "Águilas Doradas"],
          "equador": ["Barcelona S.C.", "C.D. Cuenca", "C.D. El Nacional", "C.D. Técnico Universitario", "C.D. Universidad Católica (Ecuador)", "C.D. Universidad Católica del Ecuador", "C.S. Emelec", "C.S.D. Macará", "Club Deportivo Macará", "Club Sport Emelec", "Delfín S.C.", "Deportivo Cuenca", "Guayaquil City F.C.", "Independiente del Valle", "L.D.U. Quito", "LDU Quito", "Leones F.C. (Ecuador)", "Libertad F.C. (Ecuador)", "Manta F.C.", "Mushuc Runa S.C.", "Orense S.C.", "S.D. Aucas", "Vinotinto F.C. Ecuador"],
          "mexico": ["Atlante F.C.", "Atlas F.C.", "Atlético San Luis", "C.D. Guadalajara", "C.F. Monterrey", "C.F. Pachuca", "Club América", "Club León", "Club Necaxa", "Club Puebla", "Club Tijuana", "Cruz Azul", "Deportivo Toluca F.C.", "FC Juárez", "Mazatlán F.C.", "Pumas UNAM", "Querétaro F.C.", "Santos Laguna", "Tigres UANL", "Toluca FC"],
          "paraguai": ["Cerro Porteño", "Club 2 de Mayo", "Club Atlético Tembetary", "Club General Caballero (Juan León Mallorquín)", "Club Guaraní", "Club Libertad", "Club Nacional", "Club Olimpia", "Club Rubio Ñu", "Club Sportivo San Lorenzo", "Recoleta FC", "Sportivo Ameliano", "Sportivo Luqueño", "Sportivo Trinidense"],
          "peru": ["ADC Juan Pablo II College", "Alianza Atlético", "Alianza Lima", "Alianza Universidad", "Asociación Deportiva Tarma", "Atlético Grau", "Ayacucho FC", "Cienciano", "Club Alianza Lima", "Club Deportivo Los Chankas", "Club Deportivo Moquegua", "Club Universidad Técnica de Cajamarca", "Club Universitario de Deportes", "Comerciantes Unidos", "Cusco FC", "Deportivo Binacional FC", "Deportivo Garcilaso", "FBC Melgar", "FC Cajamarca", "Sport Boys", "Sport Huancayo", "Sporting Cristal"],
          "uruguai": ["Albion F.C.", "Boston River", "C.A. Cerro", "C.A. Progreso", "Central Español", "Cerro Largo F.C.", "Club Atlético River Plate (Montevideo)", "Club Nacional de Football", "Club Plaza Colonia de Deportes", "Danubio F.C.", "Defensor Sporting", "Deportivo Maldonado", "Juventud de Las Piedras", "Liverpool F.C. (Montevideo)", "Miramar Misiones", "Montevideo City Torque", "Montevideo Wanderers F.C.", "Peñarol", "Racing Club de Montevideo"],
          "venezuela": ["Academia Puerto Cabello", "Anzoátegui F.C.", "Carabobo F.C.", "Caracas F.C.", "Deportivo La Guaira F.C.", "Deportivo Rayo Zuliano", "Deportivo Táchira F.C.", "Estudiantes de Mérida F.C.", "Metropolitanos F.C.", "Monagas S.C.", "Portuguesa F.C.", "Trujillanos F.C.", "Universidad Central de Venezuela F.C.", "Yaracuyanos F.C.", "Zamora F.C."]}


def times():
    """De cada clube: o artigo daqui, se há, e que página de temporada ele tem em inglês."""
    for pais, clubes in CLUBES.items():
        for i in range(0, len(clubes), 40):
            q = api("en", action="query", prop="langlinks", lllang="pt", lllimit=500, redirects=1, titles="|".join(clubes[i:i + 40])).get("query", {}); time.sleep(1)
            vai = {x["from"]: x["to"] for k in ("normalized", "redirects") for x in q.get(k, [])}; pt = {p["title"]: (p.get("langlinks") or [{}])[0].get("title", "") for p in q.get("pages", [])}
            pede_ = {}
            for c in clubes[i:i + 40]:
                f = vai.get(c, c); f = vai.get(f, f)
                for r in ("2026", "2027", "2026–27", "2025–26"): pede_[f"{r} {f} season"] = (c, r)
            tem = {}
            for k in range(0, len(pede_), 48):
                e = existe("en", list(pede_)[k:k + 48])
                for t, v in e.items():
                    if v: chave = v[0] if v[0] in pede_ else t; tem.setdefault(pede_.get(chave, ("?", t))[0], []).append(pede_.get(chave, ("", t))[1] + f"={v[2] // 1000}K")
            for c in clubes[i:i + 40]:
                f = vai.get(c, c); f = vai.get(f, f); print("@T", pais, c, f if f != c else "", pt.get(f, "?"), " ".join(tem.get(c, [])), sep="|")
        n, r = procura("en", {"mexico": 'intitle:"2026–27" intitle:season Liga MX Mexico club', "argentina": 'intitle:2026 intitle:season Argentine football club'}.get(pais, f'intitle:2026 intitle:season {pais} football club'), 40); print("@B", pais, " ; ".join(r))


def calendarios():
    """Os jogos com dia e hora de cada vizinho, que a Wikipédia em espanhol costuma trazer rodada a rodada, e o artigo de cada clube nela."""
    for pais, clubes in CLUBES.items():
        q = api("en", action="query", prop="langlinks", lllang="es", lllimit=500, redirects=1, titles="|".join(clubes)).get("query", {}); time.sleep(0.6)
        vai = {a["from"]: a["to"] for k in ("normalized", "redirects") for a in q.get(k, [])}; es = {a["title"]: (a.get("langlinks") or [{}])[0].get("title", "") for a in q.get("pages", [])}
        for c in clubes: f = vai.get(c, c); print("@E", pais, c, es.get(vai.get(f, f), "?"), sep="|")
    vistos = set()
    for pais, buscas in {"argentina": ["intitle:2026 intitle:argentina torneo", "intitle:2026 primera división argentina campeonato"], "uruguai": ["intitle:2026 intitle:uruguay fútbol"], "chile": ["intitle:2026 intitle:chile primera división fútbol", "intitle:2026 liga de primera chile"],
                         "colombia": ["intitle:2026 intitle:colombia torneo", "intitle:2026 categoría primera a"], "peru": ["intitle:2026 intitle:perú liga 1"], "equador": ["intitle:2026 intitle:ecuador serie a fútbol", "intitle:2026 ligapro"], "bolivia": ["intitle:2026 intitle:bolivia primera división fútbol"],
                         "paraguai": ["intitle:2026 intitle:paraguay torneo fútbol"], "venezuela": ["intitle:2026 intitle:venezuela primera división fútbol", "intitle:2026 liga futve"], "mexico": ["intitle:2026 intitle:apertura méxico liga mx", "intitle:2027 intitle:clausura méxico liga mx"]}.items():
        for b in buscas: n, r = procura("es", b, 40); print("@S", pais, b, " ; ".join(r), sep="|")


ESPANHOL = {"argentina-26": "Campeonato de Primera División 2026 (Argentina)", "uruguai-ap-26": "Torneo Apertura 2026 (Uruguay)", "uruguai-cl-26": "Torneo Clausura 2026 (Uruguay)", "uruguai-26": "Campeonato Uruguayo de Primera División 2026", "chile-26": "Liga de Primera 2026",
            "colombia-ap-26": "Torneo Apertura 2026 (Colombia)", "colombia-fi-26": "Torneo Finalización 2026 (Colombia)", "peru-26": "Liga1 2026 (Perú)", "peru-cl-26": "Torneo Clausura 2026 (Perú)", "equador-26": "Serie A de Ecuador 2026", "bolivia-26": "Primera División de Bolivia 2026",
            "paraguai-ap-26": "Torneo Apertura 2026 (Paraguay)", "paraguai-cl-26": "Torneo Clausura 2026 (Paraguay)", "venezuela-26": "Primera División de Venezuela 2026", "venezuela-cl-26": "Torneo Clausura 2026 (Venezuela)", "mexico-ap-26": "Torneo Apertura 2026 (México)", "mexico-cl-27": "Torneo Clausura 2027 (México)",
            "costa-rica-cl-26": "Campeonato de Clausura 2026 (Costa Rica)", "costa-rica-ap-26": "Campeonato de Apertura 2026 (Costa Rica)", "guatemala-ap-26": "Torneo Apertura 2026 Primera División (Guatemala)", "el-salvador-ap-26": "Torneo Apertura 2026 (El Salvador)", "honduras-ap-26": "Torneo Apertura 2026 (Honduras)",
            "panama-ap-26": "Torneo Apertura 2026 (Panamá)", "panama-cl-26": "Torneo Clausura 2026 (Panamá)"}


def espanhol():
    """As páginas em espanhol dos vizinhos e da América Central, inteiras, e os títulos que as outras épocas usam."""
    for nome, t in ESPANHOL.items(): guarda("es", t, "es-" + nome)
    for b in ("intitle:2027 intitle:argentina primera división", "intitle:2027 intitle:uruguay", "intitle:2027 liga de primera chile", "intitle:2027 intitle:colombia torneo", "intitle:2027 intitle:perú", "intitle:2027 intitle:ecuador", "intitle:2027 intitle:bolivia", "intitle:2027 intitle:paraguay torneo", "intitle:2027 intitle:venezuela",
              "intitle:2026 intitle:panamá torneo fútbol", "intitle:2026 intitle:\"costa rica\" campeonato fútbol", "intitle:2026 intitle:guatemala torneo", "intitle:2026 intitle:honduras torneo", "intitle:2026 intitle:\"el salvador\" torneo", "intitle:2026 intitle:nicaragua fútbol torneo", "intitle:2026 intitle:dominicana fútbol liga", "intitle:2027 (intitle:honduras OR intitle:guatemala OR intitle:panamá OR intitle:salvador OR intitle:\"costa rica\" OR intitle:nicaragua) torneo"):
        n, r = procura("es", b, 40); print("@S", b, " ; ".join(r), sep="|")


CENTRAL = {"argentina-ap-26": "Anexo:Torneo Apertura 2026 (Argentina)", "argentina-cl-26": "Anexo:Torneo Clausura 2026 (Argentina)", "argentina-cl-25": "Anexo:Torneo Clausura 2025 (Argentina)", "guatemala-ap-26": "Torneo Apertura 2026 (Guatemala)", "guatemala-cl-26": "Torneo Clausura 2026 (Guatemala)", "honduras-cl-26": "Torneo Clausura 2026 (Honduras)",
           "el-salvador-cl-26": "Torneo Clausura 2026 (El Salvador)", "nicaragua-ap-26": "Torneo Apertura 2026 (Nicaragua)", "nicaragua-cl-26": "Torneo Clausura 2026 (Nicaragua)", "dominicana-26": "Liga Dominicana de Fútbol 2026-27", "venezuela-ap-26": "Torneo Apertura 2026 (Venezuela)", "peru-ap-26": "Torneo Apertura 2026 (Perú)",
           "colombia-ap-27": "Torneo Apertura 2027 (Colombia)", "chile-27": "Liga de Primera 2027", "bolivia-27": "Primera División de Bolivia 2027", "equador-27": "Serie A de Ecuador 2027", "peru-27": "Liga1 2027 (Perú)", "argentina-27": "Campeonato de Primera División 2027 (Argentina)", "uruguai-27": "Campeonato Uruguayo de Primera División 2027",
           "mexico-fem-ap-26": "Torneo Apertura 2026 (Liga Femenil)", "mexico-exp-ap-26": "Torneo Apertura 2026 Liga de Expansión", "mexico-exp-cl-27": "Torneo Clausura 2027 Liga de Expansión"}


def central():
    """O que falta das páginas em espanhol, e em que anos cada título existe: o do ano que vem precisa ser previsível."""
    for nome, t in CENTRAL.items(): guarda("es", t, "es-" + nome)
    for molde in ("Anexo:Torneo Apertura {a} (Argentina)", "Anexo:Torneo Clausura {a} (Argentina)", "Torneo Apertura {a} (Uruguay)", "Torneo Clausura {a} (Uruguay)", "Campeonato Uruguayo de Primera División {a}", "Liga de Primera {a}", "Campeonato Nacional {a} (Chile)", "Primera División de Chile {a}", "Torneo Apertura {a} (Colombia)", "Torneo Finalización {a} (Colombia)",
                  "Torneo Apertura {a} (Perú)", "Torneo Clausura {a} (Perú)", "Liga1 {a} (Perú)", "Liga 1 {a} (Perú)", "Serie A de Ecuador {a}", "Primera División de Bolivia {a}", "Torneo Apertura {a} (Paraguay)", "Torneo Clausura {a} (Paraguay)", "Torneo Apertura {a} (Venezuela)", "Torneo Clausura {a} (Venezuela)", "Torneo Apertura {a} (México)", "Torneo Clausura {a} (México)",
                  "Campeonato de Apertura {a} (Costa Rica)", "Campeonato de Clausura {a} (Costa Rica)", "Torneo Apertura {a} (Guatemala)", "Torneo Clausura {a} (Guatemala)", "Torneo Apertura {a} (Honduras)", "Torneo Clausura {a} (Honduras)", "Torneo Apertura {a} (El Salvador)", "Torneo Clausura {a} (El Salvador)", "Torneo Apertura {a} (Panamá)", "Torneo Clausura {a} (Panamá)",
                  "Torneo Apertura {a} (Nicaragua)", "Torneo Clausura {a} (Nicaragua)", "Torneo Apertura {a} (Liga Femenil)", "Torneo Clausura {a} (Liga Femenil)", "Torneo Apertura {a} Liga de Expansión", "Torneo Clausura {a} Liga de Expansión", "Liga Dominicana de Fútbol {a}", "Liga Dominicana de Fútbol {a}-{c}"):
        e = existe("es", [molde.replace("{a}", str(a)).replace("{c}", f"{(a + 1) % 100:02d}") for a in range(2023, 2028)]); print("@A", molde, " ; ".join(f"{t}={'%dK %s' % (v[2] // 1000, v[1][:10]) if v else 'não'}" + (f" (de {v[0]})" if v and v[0] else "") for t, v in e.items()), sep="|")


if __name__ == "__main__": {"tudo": tudo, "virada": virada, "latina": latina, "turnos": turnos, "times": times, "calendarios": calendarios, "espanhol": espanhol}.get(sys.argv[-1], central)()
