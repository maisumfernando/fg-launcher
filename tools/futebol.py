#!/usr/bin/env python3
"""Pergunta à Wikipédia de verdade, pela internet, o que ela traz de cada campeonato: tabelas, jogos e com que atraso.

Não faz parte do aplicativo. Uso: python3 tools/futebol.py (rode no GitHub com [futebol] na mensagem do commit).
"""
import collections, html.parser, json, re, sys, time, urllib.error, urllib.parse, urllib.request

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


if __name__ == "__main__": tudo()
