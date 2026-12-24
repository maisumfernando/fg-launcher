import sys; sys.path.insert(0, "tools")
from futebol import *
import base64, gzip
falta = ["Gaúcho", "Mineiro", "Catarinense", "Cearense", "Mato-Grossense", "Sul-Mato-Grossense", "Brasiliense", "Capixaba", "Alagoano", "Potiguar", "Maranhense", "Piauiense", "Tocantinense", "Acreano", "Rondoniense", "Amapaense", "Paraense"]
for u in falta:
    j = api("pt", action="query", list="prefixsearch", pssearch=f"Campeonato {u} de Futebol de 202", pslimit=30)
    print(u, "->", [x["title"][11:] for x in j.get("query", {}).get("prefixsearch", []) if re.search("202[567]", x["title"])]); time.sleep(.6)
for q in ("Serie A 2026–27 futebol Itália", "Primeira Liga 2026–27 futebol Portugal", "Copa do Mundo de Clubes da FIFA de 2029", "Copa do Mundo de Clubes da FIFA de 2025", "Liga Europa da UEFA 2026–27", "Campeonato Brasileiro de Futebol Feminino 2026 Série A1", "Eliminatórias Copa do Mundo 2030 América do Sul", "Supercopa Rei 2027", "Campeonato Tocantinense de Futebol 2026", "Campeonato Saudita 2026–27", "Major League Soccer de 2027", "Campeonato Argentino de Futebol 2027"):
    j = api("pt", action="query", list="search", srsearch=q, srlimit=5); print(q, "->", [x["title"] for x in j.get("query", {}).get("search", [])]); time.sleep(.6)
def guarda(lingua, titulo, nome):
    j = api(lingua, action="parse", page=titulo, prop="text|revid|displaytitle", redirects=1, disableeditsection=1, disablelimitreport=1)
    if "parse" not in j: print("sem", titulo); return
    t = j["parse"]["text"]; t = re.sub(r"<!--.*?-->|<style.*?</style>", "", t, flags=re.S); t = re.sub(r'<img[^>]*>|<sup.*?</sup>', "", t, flags=re.S); t = re.sub(r' (srcset|src|style|title|data-[a-z-]+|id|rel|decoding|width|height|typeof|about|resource)="[^"]*"', "", t)
    s = base64.b64encode(gzip.compress(t.encode(), 9)).decode(); print("@@INICIO", nome, len(t))
    for i in range(0, len(s), 8000): print("@@" + s[i:i + 8000])
    print("@@FIM"); time.sleep(1)
for l, t, n in (("pt", "Campeonato Brasileiro de Futebol de 2026 - Série A", "br26"), ("pt", "Campeonato Brasileiro de Futebol de 2027 - Série A", "br27"), ("pt", "Campeonato Paulista de Futebol de 2026", "sp26"), ("pt", "Campeonato Carioca de Futebol de 2026", "rj26"), ("pt", "Campeonato Carioca de Futebol de 2027", "rj27"),
  ("pt", "Copa do Brasil de Futebol de 2026", "cb26"), ("pt", "Copa do Brasil de Futebol de 2027", "cb27"), ("pt", "Copa Libertadores da América de 2026", "li26"), ("pt", "Liga dos Campeões da UEFA de 2026–27", "cl27"), ("en", "2026–27 UEFA Champions League league phase", "cl27en"), ("pt", "Premier League de 2026–27", "pl27"), ("en", "2026 Copa do Brasil", "cb26en"),
  ("en", "2026 Campeonato Brasileiro Série A", "br26en"), ("pt", "Campeonato Brasileiro de Futebol de 2026 - Série C", "c26"), ("pt", "Campeonato Amazonense de Futebol de 2027", "am27")): guarda(l, t, n)
