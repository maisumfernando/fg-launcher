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
L = (("en", "2026 SE Palmeiras season", "tpal26"), ("en", "2026 CR Flamengo season", "tfla26"), ("en", "2027 SC Corinthians Paulista season", "tcor27"), ("en", "2027 SE Palmeiras season", "tpal27"), ("en", "2026–27 Real Madrid CF season", "trma27"), ("en", "2026 Grêmio FBPA season", "tgre26"), ("en", "2026 Campeonato Mineiro", "mg26en"), ("en", "2026 Campeonato Carioca", "rj26en"), ("en", "2026–27 UEFA Champions League", "cl27gen"), ("en", "2026 Copa Sudamericana group stage", "su26gen"), ("en", "2026 Copa Sudamericana final stages", "su26fen"), ("en", "2026 Clube Atlético Mineiro season", "tcam26"), ("en", "2026–27 Premier League", "pl27en"), ("en", "2026–27 Arsenal F.C. season", "tars27"))
i = int(sys.argv[1])
for l, t, n in L[i::3]: guarda(l, t, n)
