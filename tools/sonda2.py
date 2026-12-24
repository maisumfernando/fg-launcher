import sys; sys.path.insert(0, "tools")
from futebol import *
import base64, gzip
for clube in ("Flamengo", "Palmeiras", "Corinthians", "São Paulo", "Santos", "Vasco da Gama", "Fluminense", "Botafogo", "Grêmio", "Internacional", "Cruzeiro", "Atlético Mineiro", "Bahia", "Athletico Paranaense", "Red Bull Bragantino"):
    for l, q in (("en", f"{clube} 2026 season"), ("pt", f"Temporada {clube} 2026")):
        j = api(l, action="query", list="search", srsearch=f"intitle:2026 {q}", srlimit=4); print(l, clube, "->", [(x["title"], x["size"], x["timestamp"][:10]) for x in j.get("query", {}).get("search", [])]); time.sleep(.4)
for q in ("2027 Palmeiras season", "2026–27 Real Madrid CF season", "2026–27 Serie A", "2026–27 La Liga", "2026–27 Bundesliga"):
    j = api("en", action="query", list="search", srsearch=f"intitle:{q}", srlimit=4); print("en", q, "->", [(x["title"], x["size"], x["timestamp"][:10]) for x in j.get("query", {}).get("search", [])]); time.sleep(.4)
j = api("en", action="query", prop="langlinks", lllang="pt", lllimit=50, redirects=1, titles="AEK Athens F.C.|LASK|Aston Villa F.C.|Real Madrid CF|Inter Milan"); print(j)
j = api("pt", action="query", prop="info", redirects=1, titles="Clube de Regatas do Flamengo|Flamengo|Associação Atlética Ponte Preta|Fast Clube"); print(j)
def guarda(lingua, titulo, nome):
    j = api(lingua, action="parse", page=titulo, prop="text|revid|displaytitle", redirects=1, disableeditsection=1, disablelimitreport=1)
    if "parse" not in j: print("sem", titulo); return
    t = j["parse"]["text"]; t = re.sub(r"<!--.*?-->|<style.*?</style>", "", t, flags=re.S); t = re.sub(r'<img[^>]*>|<sup.*?</sup>', "", t, flags=re.S); t = re.sub(r' (srcset|src|style|title|data-[a-z-]+|id|rel|decoding|width|height|typeof|about|resource)="[^"]*"', "", t)
    s = base64.b64encode(gzip.compress(t.encode(), 9)).decode(); print("@@INICIO", nome, len(t))
    for i in range(0, len(s), 8000): print("@@" + s[i:i + 8000])
    print("@@FIM"); time.sleep(1)
L = (("pt", "Campeonato Mineiro de Futebol de 2026 - Módulo I", "mg26"), ("pt", "Campeonato Gaúcho de Futebol de 2026 - Série A", "rs26"), ("pt", "Campeonato Paranaense de Futebol de 2026", "pr26"), ("pt", "Campeonato Baiano de Futebol de 2026", "ba26"), ("pt", "Campeonato Pernambucano de Futebol de 2026", "pe26"), ("pt", "Campeonato Goiano de Futebol de 2026", "go26"), ("pt", "Campeonato Catarinense de Futebol de 2026 - Série A", "sc26"), ("pt", "Campeonato Paraense de Futebol de 2026 - Série A", "pa26"),
  ("pt", "Copa Sul-Americana de 2026", "su26"), ("pt", "Campeonato Brasileiro de Futebol de 2026 - Série B", "b26"), ("pt", "Campeonato Brasileiro de Futebol de 2026 - Série D", "d26"), ("pt", "Copa do Nordeste de Futebol de 2026", "ne26"), ("pt", "Copa Verde de Futebol de 2026", "ve26"), ("pt", "Mundial de Clubes FIFA de 2025", "mu25"), ("pt", "Copa Intercontinental da FIFA de 2026", "ic26"), ("pt", "Recopa Sul-Americana de 2026", "re26"), ("pt", "Supercopa Rei de 2026", "sr26"), ("pt", "Campeonato Brasileiro de Futebol Feminino de 2026", "fe26"),
  ("pt", "La Liga de 2026–27", "es27"), ("pt", "Bundesliga de 2026–27", "de27"), ("pt", "Ligue 1 de 2026–27", "fr27"), ("en", "2026–27 Serie A", "it27en"), ("en", "2026–27 Primeira Liga", "pt27en"), ("en", "2026 Copa Libertadores group stage", "li26gen"), ("en", "2026 Copa Libertadores final stages", "li26fen"), ("pt", "Campeonato Amazonense de Futebol de 2026", "am26"), ("pt", "Campeonato Sergipano de Futebol de 2026", "se26"), ("pt", "Campeonato Paraibano de Futebol de 2026", "pb26"), ("pt", "Campeonato Paulista de Futebol de 2027", "sp27"), ("pt", "Campeonato Mineiro de Futebol de 2027 - Módulo I", "mg27"))
i = int(sys.argv[1])
for l, t, n in L[i::3]: guarda(l, t, n)
