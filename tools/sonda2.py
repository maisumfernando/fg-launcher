import sys; sys.path.insert(0, "tools")
from futebol import *
import base64, gzip
def guarda(lingua, titulo, nome):
    j = api(lingua, action="parse", page=titulo, prop="text|revid|displaytitle", redirects=1, disableeditsection=1, disablelimitreport=1)
    if "parse" not in j: print("sem", titulo); return
    t = j["parse"]["text"]; t = re.sub(r"<!--.*?-->|<style.*?</style>", "", t, flags=re.S); t = re.sub(r'<img[^>]*>|<sup.*?</sup>', "", t, flags=re.S); t = re.sub(r' (srcset|src|style|title|data-[a-z-]+|id|rel|decoding|width|height|typeof|about|resource)="[^"]*"', "", t)
    s = base64.b64encode(gzip.compress(t.encode(), 9)).decode(); print("@@INICIO", nome, len(t))
    for i in range(0, len(s), 8000): print("@@" + s[i:i + 8000])
    print("@@FIM"); time.sleep(1)
if sys.argv[1] == "0":
    print(existe("pt", ["Copa do Mundo FIFA de 2026", "Eliminatórias da Copa do Mundo FIFA de 2030 - CONMEBOL", "Eliminatórias da Copa do Mundo FIFA de 2030 – CONMEBOL", "Liga Europa da UEFA de 2026–27", "Copa Sul-Sudeste de Futebol de 2026", "Copa Sul-Sudeste de Futebol de 2027", "Copa América de 2028", "Liga Conferência da UEFA de 2026–27", "Copa do Mundo FIFA de 2030", "Copa Verde de Futebol de 2027", "Campeonato Brasileiro de Futebol Feminino de 2027", "Copa do Mundo de Futebol Feminino de 2027", "Copa do Mundo FIFA Feminina de 2027", "Copa do Nordeste de Futebol de 2027", "Copa Libertadores da América de 2027", "Copa Sul-Americana de 2027"]))
    print(existe("en", ["2026 FIFA World Cup", "2026–27 UEFA Europa League league phase", "2026–27 UEFA Champions League knockout phase", "2027 Copa Libertadores", "2027 Copa Libertadores group stage", "2027 Copa do Brasil", "2027 CR Flamengo season", "2026–27 FC Barcelona season", "2027 FIFA Women's World Cup", "2030 FIFA World Cup qualification (CONMEBOL)", "2027 Copa Sudamericana", "2026 Supercopa do Brasil", "2026 Copa do Nordeste", "2027 Copa Libertadores qualifying stages", "2026 Copa Libertadores qualifying stages", "2026 Copa Sudamericana first stage"]))
    j = api("pt", action="query", list="search", srsearch="intitle:Eliminatórias intitle:2030", srlimit=8); print([x["title"] for x in j.get("query", {}).get("search", [])])
L = (("pt", "Copa do Mundo FIFA de 2026", "cm26"), ("en", "2026–27 UEFA Champions League knockout phase", "cl27ko"), ("pt", "Copa Sul-Sudeste de Futebol de 2026", "ss26"), ("pt", "Copa Libertadores da América de 2027", "li27"), ("en", "2027 CR Flamengo season", "tfla27"), ("pt", "Campeonato Brasileiro de Futebol de 2025 - Série A", "br25"), ("pt", "Liga Europa da UEFA de 2026–27", "el27"), ("en", "2026–27 UEFA Europa League league phase", "el27en"))
i = int(sys.argv[1])
for l, t, n in L[i::3]: guarda(l, t, n)
