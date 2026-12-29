#!/usr/bin/env python3
"""Pergunta às fontes de verdade das Cotações o que elas trazem, com que atraso, de que tamanho e com que licença.

Não faz parte do aplicativo. Roda no GitHub com [cotacoes] na mensagem do commit; com [cotacoes:nome], só aquela parte.
"""
import csv, datetime, io, json, pathlib, re, sys, time, urllib.error, urllib.request, zipfile

APP = "FGLauncher/1.9 (https://github.com/maisumfernando/fg-launcher)"


def pede(url, limite=None, corpo=None):
    r = urllib.request.Request(url, headers={"User-Agent": APP, "Accept": "*/*"}, data=corpo)
    t = time.time()
    try:
        with urllib.request.urlopen(r, timeout=60) as x: b = x.read(limite) if limite else x.read(); return x.status, b, dict(x.headers), time.time() - t
    except urllib.error.HTTPError as e: return e.code, e.read()[:300], dict(e.headers), time.time() - t
    except Exception as e: return 0, str(e).encode(), {}, time.time() - t


def mostra(nome, url, n=700, limite=None):
    s, b, h, t = pede(url, limite); quando = {k: v for k, v in h.items() if k.lower() in ("cache-control", "age", "last-modified", "content-length", "content-type", "x-ratelimit-limit", "x-ratelimit-remaining", "retry-after", "access-control-allow-origin")}
    print(f"\n### {nome}\n    {url}\n    {s} em {t:.2f} s, {len(b)} bytes, {quando}\n    {b[:n].decode('utf-8', 'replace')}"); time.sleep(1.1); return s, b


def cripto():
    for base in ("https://api.coinlore.net/api", "https://api.coinlore.net/api/v3", "https://api.coinlore.com/api", "https://api.coinlore.com/v3"):
        mostra("coinlore global em " + base, base + "/global/", 300)
    b = "https://api.coinlore.net/api"
    for nome, u in {"tickers em reais": "/tickers/?start=0&limit=3&currency=BRL", "price": "/price/?ids=90,80&vs=brl,usd&include=change_24h", "ticker": "/ticker/?id=90&currency=BRL", "ohlcv": "/coin/ohlcv/?coin=90&limit=3", "history": "/coin/history/?id=90&interval=30m&limit=4",
                    "sparklines": "/sparklines/?ids=90,80&period=24h", "sparklines 1y": "/sparklines/?ids=90&period=1y", "movers": "/movers/?sort=24h", "medo": "/fear-and-greed/", "tecnicos": "/coin/technicals/?id=90", "desempenho": "/performance/?id=90", "ficha": "/coin/info/?id=90", "busca": "/search/?q=xrp", "moedas": "/currencies/", "setores": "/sectors/", "liquidez": "/coin/liquidity/?id=90", "todas": "/assets/"}.items(): mostra("coinlore " + nome, b + u, 1200)


def moedas():
    d = datetime.date.today(); ini = (d - datetime.timedelta(days=6)).strftime("%m-%d-%Y"); fim = d.strftime("%m-%d-%Y")
    p = "https://olinda.bcb.gov.br/olinda/servico/PTAX/versao/v1/odata/"
    mostra("PTAX, moedas", p + "Moedas?$top=100&$format=json", 1500)
    mostra("PTAX do dólar com os boletins do dia", p + f"CotacaoMoedaPeriodo(moeda=@moeda,dataInicial=@dataInicial,dataFinalCotacao=@dataFinalCotacao)?@moeda='USD'&@dataInicial='{ini}'&@dataFinalCotacao='{fim}'&$top=100&$orderby=dataHoraCotacao%20desc&$format=json", 2500)
    mostra("BCE hoje", "https://api.frankfurter.dev/v1/latest?base=USD", 900)
    s, b = mostra("BCE, um ano de euro e dólar em reais", f"https://api.frankfurter.dev/v1/{d.replace(year=d.year - 1)}..?base=USD&symbols=BRL", 300)
    mostra("frankfurter v2", "https://api.frankfurter.dev/v2/rates?base=USD", 600)
    mostra("frankfurter, moedas", "https://api.frankfurter.dev/v1/currencies", 900)


def juros():
    for n, c in {"Selic meta": 432, "Selic do dia": 11, "Selic ao ano": 1178, "CDI do dia": 12, "CDI ao ano": 4389, "IPCA mês": 433, "IPCA 12 meses": 13522, "INPC": 188, "IGP-M": 189, "IGP-DI": 190, "IPCA-15": 7478, "Poupança": 195, "TR": 226, "TLP": 27572, "Dólar venda": 1, "Euro venda": 21619, "Ibovespa": 7, "Ouro BM&F": 4, "Reservas": 13621, "PIB 12 meses": 4382, "Desemprego": 24369, "Dívida/PIB": 13762, "Índice de commodities": 27574}.items():
        mostra(f"BCB {c} {n}", f"https://api.bcb.gov.br/dados/serie/bcdata.sgs.{c}/dados/ultimos/3?formato=json", 260)
    d = datetime.date.today()
    mostra("BCB, dez anos de Selic", f"https://api.bcb.gov.br/dados/serie/bcdata.sgs.432/dados?formato=json&dataInicial=01/01/2017&dataFinal={d.strftime('%d/%m/%Y')}", 200)
    mostra("Focus", "https://olinda.bcb.gov.br/olinda/servico/Expectativas/versao/v1/odata/ExpectativasMercadoAnuais?$top=8&$orderby=Data%20desc&$format=json&$filter=Indicador%20eq%20'Selic'", 1500)
    mostra("Focus top", "https://olinda.bcb.gov.br/olinda/servico/Expectativas/versao/v1/odata/ExpectativasMercadoAnuais?$top=60&$orderby=Data%20desc&$format=json&$filter=baseCalculo%20eq%200", 3000)


def tesouro():
    s, b = mostra("Tesouro, ficha", "https://www.tesourotransparente.gov.br/ckan/api/3/action/package_show?id=taxas-dos-titulos-ofertados-pelo-tesouro-direto", 100)
    if s == 200:
        r = json.loads(b)["result"]; print("   LICENÇA:", r.get("license_id"), r.get("license_title"), r.get("license_url"), "atualizado", r.get("metadata_modified")); print("   ", [(x["name"], x["format"], x.get("size"), x["url"]) for x in r["resources"]])
        print("    notas:", (r.get("notes") or "")[:600])
        u = next(x["url"] for x in r["resources"] if x["format"].upper() == "CSV")
        s, c, h, t = pede(u); print(f"   CSV: {s}, {len(c)} bytes em {t:.1f} s, {h.get('Last-Modified')} {h.get('ETag')} aceita pedaços: {h.get('Accept-Ranges')}")
        if s == 200:
            l = c.decode("latin1").splitlines(); print("   ", l[0]); print("    primeira:", l[1:3], "\n    última:", l[-2:]); datas = [x.split(";")[2] for x in l[1:]]; d = max(datas, key=lambda x: x.split("/")[::-1]); print("    dia mais novo:", d, "linhas:", len(l)); [print("     ", x) for x in l if x.split(";")[2:3] == [d]]
    mostra("Tesouro Direto, preços do dia no site", "https://www.tesourodireto.com.br/json/br/com/b3/tesourodireto/service/api/treasurybondsinfo.json", 600)
    mostra("Tesouro Direto, rendimento do dia", "https://www.tesourodireto.com.br/documents/d/guest/rendimento-resgatar-csv", 600)


def fundos():
    for i in ("fi-doc-inf_diario", "fi-cad", "fii-doc-inf_mensal", "cia_aberta-doc-dfp", "cia_aberta-cad"):
        s, b, h, t = pede("https://dados.cvm.gov.br/api/3/action/package_show?id=" + i)
        if s == 200: r = json.loads(b)["result"]; print("\n### CVM", i, "| LICENÇA:", r.get("license_id"), r.get("license_title"), "|", (r.get("notes") or "")[:500].replace("\n", " ")); print("   ", [(x["name"], x.get("size"), x["url"]) for x in r["resources"]][-4:])
        else: print("\n### CVM", i, s, b[:200])
    d = datetime.date.today(); m = d.strftime("%Y%m")
    s, b, h, t = pede(f"https://dados.cvm.gov.br/dados/FI/DOC/INF_DIARIO/DADOS/inf_diario_fi_{m}.zip"); print(f"\n### cotas de {m}: {s}, {len(b)} bytes em {t:.1f} s, {h.get('Last-Modified')}")
    if s == 200:
        z = zipfile.ZipFile(io.BytesIO(b)); n = z.namelist()[0]; linhas = list(csv.DictReader(io.TextIOWrapper(z.open(n), "latin1"), delimiter=";")); print("   ", n, len(linhas), "linhas;", linhas[0]); dias = sorted({x["DT_COMPTC"] for x in linhas}); print("    dias:", dias)
        ult = {}; [ult.__setitem__(x.get("CNPJ_FUNDO_CLASSE") or x.get("CNPJ_FUNDO"), x) for x in linhas]
        for corte in (1, 50, 100, 500, 1000, 5000): print("    fundos com ao menos", corte, "cotistas:", sum(int(float(x["NR_COTST"] or 0)) >= corte for x in ult.values()))
        for x in dias[-4:]: print("    com cota em", x, sum(l["DT_COMPTC"] == x for l in linhas))
    s, b, h, t = pede("https://dados.cvm.gov.br/dados/FI/CAD/DADOS/"); print("\n### cadastro:", s, re.findall(r'href="([^"]+)"', b.decode("latin1"))[:30])
    s, b, h, t = pede("https://dados.cvm.gov.br/dados/FI/CAD/DADOS/registro_fundo_classe.zip"); print("\n### registro:", s, len(b))
    if s == 200:
        z = zipfile.ZipFile(io.BytesIO(b))
        for n in z.namelist(): t = z.read(n).decode("latin1").splitlines(); print("   ", n, len(t), t[0], "\n      ", t[1][:400])
    s, b, h, t = pede("https://dados.cvm.gov.br/dados/FII/DOC/INF_MENSAL/DADOS/"); print("\n### FII:", s, re.findall(r'href="([^"]+zip)"', b.decode("latin1")))
    s, b, h, t = pede(f"https://dados.cvm.gov.br/dados/FII/DOC/INF_MENSAL/DADOS/inf_mensal_fii_{d.year}.zip"); print("### FII do ano:", s, len(b))
    if s == 200:
        z = zipfile.ZipFile(io.BytesIO(b))
        for n in z.namelist(): t = z.read(n).decode("latin1").splitlines(); print("   ", n, len(t), t[0], "\n      ", t[-1][:600])


def mundo():
    d = datetime.date.today()
    mostra("Tesouro dos EUA, curva", f"https://home.treasury.gov/resource-center/data-chart-center/interest-rates/pages/xml?data=daily_treasury_yield_curve&field_tdr_date_value_month={d.strftime('%Y%m')}", 1500)
    mostra("BCE, taxas", "https://data-api.ecb.europa.eu/service/data/FM/D.U2.EUR.4F.KR.DFR.LEV?lastNObservations=2&format=csvdata", 600)
    mostra("Fed de Nova York, SOFR", "https://markets.newyorkfed.org/api/rates/all/latest.json", 900)
    mostra("Banco Mundial, matérias-primas", "https://thedocs.worldbank.org/en/doc/18675f1d1639c7a34d463f59263ba0a2-0050012025/world-bank-commodities-price-data-the-pink-sheet.html", 200)


def sonda():
    """O que ficou em dúvida na primeira rodada."""
    global APP
    s, b, h, t = pede("https://www.coinlore.com/cryptocurrency-data-api"); x = b.decode("utf-8", "replace"); print("### página da CoinLore:", s, len(b)); print("   ", sorted(set(re.findall(r"https?://api[\w.]*coinlore[^\s\"'<>&]*", x)))[:80])
    s, b, h, t = pede("https://api.frankfurter.dev/v2/rates?base=USD"); print("\n### frankfurter v2:", " ".join(f"{r['quote']}={r['rate']}@{r['date'][5:]}" for r in json.loads(b)) if s == 200 else b[:200])
    for u in ("https://api.frankfurter.dev/v2/currencies", "https://api.frankfurter.dev/v2/providers", "https://api.frankfurter.dev/v2/rates?base=USD&quotes=BRL&from=2026-12-01", "https://api.frankfurter.dev/v2/rates?base=XAU&quotes=USD,BRL", "https://api.frankfurter.dev/v2/rates?base=USD&quotes=BRL&from=2026-12-20&providers=BCB"): mostra("frankfurter", u, 900)
    for a in ("FGLauncher/1.9", "okhttp/4.12.0", "python-requests/2.32", APP):
        APP = a
        for u in ("https://api.bcb.gov.br/dados/serie/bcdata.sgs.432/dados/ultimos/3?formato=json", "https://api.bcb.gov.br/dados/serie/bcdata.sgs.433/dados?formato=json&dataInicial=01/06/2026&dataFinal=29/12/2026", "https://olinda.bcb.gov.br/olinda/servico/PTAX/versao/v1/odata/Moedas?$format=json", "https://www.bcb.gov.br/api/servico/sitebcb/indicadorCambio"): mostra("BCB como " + a, u, 200)
    s, b, h, t = pede("https://api.bcb.gov.br/dados/serie/bcdata.sgs.432/dados/ultimos/3?formato=json"); print(re.sub(r"<[^>]+>", " ", b.decode("utf-8", "replace"))[:1500])


def cripto2():
    """A segunda versão da CoinLore, a documentada hoje."""
    b = "https://api.coinlore.net/api/v2"; onde = pathlib.Path("telas"); onde.mkdir(exist_ok=True)
    for nome, u in {"tickers": "/tickers/?start=0&limit=100&currency=BRL", "price": "/price/?ids=90,80,58&vs=brl,usd", "ticker": "/ticker/?id=90,58&currencies=BRL,USD", "ohlcv": "/coin/ohlcv/?coin=90&limit=365", "history": "/coin/history/?id=90&interval=30m", "spark24": "/sparklines/?ids=90,80,58&period=24h", "spark30": "/sparklines/?ids=90&period=30d", "spark1y": "/sparklines/?ids=90&period=1y", "movers": "/movers/?sort=24h", "medo": "/fear-and-greed/", "tecnicos": "/coin/technicals/?id=90", "desempenho": "/performance/?id=90", "ficha": "/coin/info/?id=90", "busca": "/search/?q=xrp", "moedas": "/currencies/", "global": "/global/", "setores": "/sectors/", "mercados": "/coin/markets/?id=90"}.items():
        s, x, h, t = pede(b + u); print(f"\n### {nome} {u}: {s} em {t:.2f} s, {len(x)} bytes, idade {h.get('Age')}, {h.get('Last-Modified') or h.get('last-modified')}, {h.get('Cache-Control')}, limite {[(k, v) for k, v in h.items() if 'limit' in k.lower() or 'retry' in k.lower()]}\n    {x[:1500].decode('utf-8', 'replace')}\n    ... {x[-300:].decode('utf-8', 'replace')}"); time.sleep(1)
    print("\n### de quanto em quanto tempo o preço muda, em dez minutos")
    antes = None
    for i in range(20):
        s, x, h, t = pede(b + "/price/?ids=90,58&vs=usd"); y = x.decode("utf-8", "replace")
        if y != antes: print("   ", time.strftime("%H:%M:%S"), y[:400])
        antes = y; time.sleep(30)

def amostras():
    """Respostas de verdade, para as provas do aplicativo: saem no registro comprimidas, entre @@INICIO e @@FIM."""
    import base64, gzip
    d = datetime.date.today(); C = "https://api.coinlore.net/api/v2"; F = "https://api.frankfurter.dev/v2"; S = "https://api.bcb.gov.br/dados/serie/bcdata.sgs."; O = "https://olinda.bcb.gov.br/olinda/servico/"
    br = lambda x: x.strftime("%d/%m/%Y"); atras = lambda n: d - datetime.timedelta(days=n)
    lista = {"tickers.json": C + "/tickers/?start=0&limit=100&currency=BRL", "tickers-100.json": C + "/tickers/?start=100&limit=100&currency=BRL", "ohlcv-90.json": C + "/coin/ohlcv/?coin=90&limit=2000", "ohlcv-80.json": C + "/coin/ohlcv/?coin=80&limit=365", "ohlcv-58.json": C + "/coin/ohlcv/?coin=58&limit=365", "history-90.json": C + "/coin/history/?id=90&interval=30m",
             "history-90-5m.json": C + "/coin/history/?id=90&interval=5m", "history-90-7d.json": C + "/coin/history/?id=90&interval=1h&period=7d", "spark-24h.json": C + "/sparklines/?ids=90,80,518,58,2710,48543,2,2713,33285,257&period=24h", "spark-7d.json": C + "/sparklines/?ids=90,80,518,58,2710,48543,2,2713,33285,257&period=7d", "spark-1y.json": C + "/sparklines/?ids=90,58&period=1y",
             "global.json": C + "/global/", "medo.json": C + "/fear-and-greed/", "medo-historia.json": C + "/fear-and-greed/?limit=365", "movers.json": C + "/movers/?sort=24h", "info-90.json": C + "/coin/info/?id=90", "info-58.json": C + "/coin/info/?id=58", "perf-90.json": C + "/performance/?id=90", "busca.json": C + "/search/?q=xrp", "setores.json": C + "/sectors/",
             "taxas.json": F + "/rates?base=USD", "nomes.json": F + "/currencies", "dolar-ano.json": F + f"/rates?base=USD&quotes=BRL&from={atras(400)}", "dolar-semana.json": F + "/rates?base=USD&quotes=BRL&from=2015-01-01&group=week", "ouro-ano.json": F + f"/rates?base=XAU&quotes=USD&from={atras(400)}", "taxas-ontem.json": F + f"/rates?base=USD&from={atras(8)}&to={atras(1)}",
             "ptax.json": O + f"PTAX/versao/v1/odata/CotacaoMoedaPeriodo(moeda=@moeda,dataInicial=@dataInicial,dataFinalCotacao=@dataFinalCotacao)?@moeda='USD'&@dataInicial='{atras(6).strftime('%m-%d-%Y')}'&@dataFinalCotacao='{d.strftime('%m-%d-%Y')}'&$top=100&$orderby=dataHoraCotacao%20desc&$format=json",
             "focus.json": O + "Expectativas/versao/v1/odata/ExpectativasMercadoAnuais?$top=60&$orderby=Data%20desc&$format=json&$filter=baseCalculo%20eq%200%20and%20(Indicador%20eq%20'Selic'%20or%20Indicador%20eq%20'IPCA'%20or%20Indicador%20eq%20'C%C3%A2mbio'%20or%20Indicador%20eq%20'PIB%20Total')",
             "treasury.xml": f"https://home.treasury.gov/resource-center/data-chart-center/interest-rates/pages/xml?data=daily_treasury_yield_curve&field_tdr_date_value_month={d.strftime('%Y%m')}",
             "eia-brent.xls": "https://www.eia.gov/dnav/pet/hist_xls/RBRTEd.xls", "eia-diario.html": "https://www.eia.gov/todayinenergy/prices.php", "ipea-brent.json": "http://www.ipeadata.gov.br/api/odata4/Metadados('EIA366_PBRENT366')", "ipea-brent-v.json": "http://www.ipeadata.gov.br/api/odata4/Metadados('EIA366_PBRENT366')/Valores?$orderby=VALDATA%20desc&$top=5",
             "bcb-7-licenca.json": "https://dadosabertos.bcb.gov.br/api/3/action/package_search?q=ibovespa&rows=5", "bcb-licenca.json": "https://dadosabertos.bcb.gov.br/api/3/action/package_show?id=432-taxa-de-juros---meta-selic-definida-pelo-copom"}
    for c in (432, 12, 4389, 11, 1178, 433, 13522, 7478, 188, 189, 195, 226, 4, 7, 7832, 7845, 7846, 27574, 27575, 27576, 27577, 24369, 13621, 4513, 13762): lista[f"sgs-{c}.json"] = S + f"{c}/dados?formato=json&dataInicial={br(atras(3650 if c in (433, 13522, 189, 188) else 1100))}&dataFinal={br(d)}"
    for nome, u in lista.items():
        s, b, h, t = pede(u)
        if s != 200 or b[:1] == b"<" and nome.endswith("json"): time.sleep(3); s, b, h, t = pede(u)
        print(f"### {nome}: {s} em {t:.2f} s, {len(b)} bytes, {h.get('Content-Type')} | {b[:220].decode('utf-8', 'replace')!r} ... {b[-160:].decode('utf-8', 'replace')!r}")
        if s == 200 and len(b) < 2_000_000 and not nome.endswith((".xls", ".html")):
            print("@@INICIO " + nome); z = base64.b64encode(gzip.compress(b, 9)).decode()
            for i in range(0, len(z), 3000): print("@@" + z[i:i + 3000])
            print("@@FIM")
        time.sleep(1.1)
    r = urllib.request.Request("https://www.tesourotransparente.gov.br/ckan/dataset/df56aa42-484a-4a59-8184-7676580c81e3/resource/796d2059-14e9-44e3-80c9-2d9e30b405c1/download/precotaxatesourodireto.csv", headers={"User-Agent": APP, "Range": "bytes=0-1300000"})
    with urllib.request.urlopen(r, timeout=60) as x: b = x.read(1_300_001); print("### tesouro.csv:", x.status, len(b), dict(x.headers))
    print("@@INICIO tesouro.csv"); z = base64.b64encode(gzip.compress(b, 9)).decode()
    for i in range(0, len(z), 3000): print("@@" + z[i:i + 3000])
    print("@@FIM")


def longe():
    """Até onde vai a história das moedas digitais, o petróleo dos Estados Unidos e o tamanho dos fundos."""
    import base64, gzip
    C = "https://api.coinlore.net/api/v2"
    for u in ("/coin/ohlcv/?coin=90&limit=366", "/coin/ohlcv/?coin=90&limit=500", "/coin/ohlcv/?coin=90&limit=1000", "/coin/ohlcv/?coin=90&limit=365&offset=365", "/coin/ohlcv/?coin=90&limit=365&start=365", "/coin/ohlcv/?coin=90&limit=365&end=2025-12-01", "/coin/ohlcv/?coin=90&limit=365&before=2025-12-01", "/coin/ohlcv/?coin=90&limit=365&interval=1w", "/coin/ohlcv/?coin=90&start_date=2020-01-01&end_date=2020-12-31", "/sparklines/?ids=90&period=all", "/sparklines/?ids=90&period=5y", "/sparklines/?ids=90&period=max", "/coin/history/?id=90&interval=1d", "/coin/history/?id=90&interval=1h&limit=168"):
        s, b, h, t = pede(C + u); print(f"### {u}: {s}, {len(b)} bytes | {b[:130].decode('utf-8', 'replace')} ... {b[-170:].decode('utf-8', 'replace')}"); time.sleep(1.1)
    for nome, u in {"eia-diario.html": "https://www.eia.gov/todayinenergy/prices.php", "eia-brent.xls": "https://www.eia.gov/dnav/pet/hist_xls/RBRTEd.xls", "eia-wti.xls": "https://www.eia.gov/dnav/pet/hist_xls/RWTCd.xls", "eia-brent.htm": "https://www.eia.gov/dnav/pet/hist/LeafHandler.ashx?n=PET&s=RBRTE&f=D", "eia-gas.htm": "https://www.eia.gov/dnav/ng/hist/rngwhhdD.htm"}.items():
        s, b, h, t = pede(u); print(f"### {nome}: {s}, {len(b)} bytes, {h.get('Last-Modified')}")
        if s == 200:
            print("@@INICIO " + nome); z = base64.b64encode(gzip.compress(b, 9)).decode()
            for i in range(0, len(z), 3000): print("@@" + z[i:i + 3000])
            print("@@FIM")
    r = urllib.request.Request("https://www.tesourotransparente.gov.br/ckan/dataset/df56aa42-484a-4a59-8184-7676580c81e3/resource/796d2059-14e9-44e3-80c9-2d9e30b405c1/download/precotaxatesourodireto.csv", headers={"User-Agent": APP, "Accept-Encoding": "gzip"}, method="HEAD")
    with urllib.request.urlopen(r, timeout=60) as x: print("### tesouro comprimido:", x.status, dict(x.headers))
    d = datetime.date.today(); m = d.strftime("%Y%m"); u = f"https://dados.cvm.gov.br/dados/FI/DOC/INF_DIARIO/DADOS/inf_diario_fi_{m}.zip"
    s, b, h, t = pede(u); z = zipfile.ZipFile(io.BytesIO(b)); print(f"### fundos do mês: {s}, {len(b)} bytes em {t:.1f} s, {h}", [(i.filename, i.file_size) for i in z.infolist()])
    with z.open(z.namelist()[0]) as f:
        linhas = f.read().decode("latin1").splitlines()
    print("   ", *linhas[:6], sep="\n    ")
    s, b2, h, t = pede("https://dados.cvm.gov.br/dados/FI/CAD/DADOS/registro_fundo_classe.zip"); z2 = zipfile.ZipFile(io.BytesIO(b2)); print(f"### registro: {s}, {len(b2)} bytes", [(i.filename, i.file_size) for i in z2.infolist()])
    for n in z2.namelist():
        with z2.open(n) as f: print("   ", n, *f.read(1500).decode("latin1").splitlines()[:3], sep="\n      ")
    # Os fundos com mais gente: nome, CNPJ, classe e cotistas, para a busca funcionar sem baixar o registro.
    cab = linhas[0].split(";"); ultimo = {}
    for l in linhas[1:]:
        c = dict(zip(cab, l.split(";"))); ultimo[c["CNPJ_FUNDO_CLASSE"]] = c
    nomes = {}
    for n in z2.namelist():
        with z2.open(n) as f:
            for c in csv.DictReader(io.TextIOWrapper(f, "latin1"), delimiter=";"):
                k = c.get("CNPJ_Classe") or c.get("CNPJ_Fundo") or ""
                if k: nomes.setdefault(re.sub(r"\D", "", k).zfill(14), (c.get("Denominacao_Social", ""), c.get("Classificacao") or c.get("Tipo_Classe") or "", c.get("Situacao", ""), c.get("Publico_Alvo", "")))
    top = sorted(ultimo.values(), key=lambda c: -int(c["NR_COTST"] or 0)); fora = []
    for c in top:
        k = re.sub(r"\D", "", c["CNPJ_FUNDO_CLASSE"]); n = nomes.get(k, ("?", "", "", "")); fora.append(f"{k}|{n[0]}|{n[1]}|{n[2]}|{n[3]}|{c['NR_COTST']}|{c['VL_QUOTA']}|{c['DT_COMPTC']}|{c['VL_PATRIM_LIQ']}")
        if len(fora) >= 6000: break
    b = "\n".join(fora).encode(); print("### fundos.txt", len(top), len(b)); print("@@INICIO fundos.txt"); z = base64.b64encode(gzip.compress(b, 9)).decode()
    for i in range(0, len(z), 3000): print("@@" + z[i:i + 3000])
    print("@@FIM")


def lista():
    """As respostas de cada endereço que o aplicativo pede, para as provas dele: tools/cotacoes_lista.txt tem um por linha."""
    import base64, gzip, hashlib, threading
    fora = {}; tranca = threading.Lock()
    def guarda(nome, b):
        z = base64.b64encode(gzip.compress(b, 9)).decode()
        with tranca: print("@@INICIO " + nome + "\n" + "\n".join("@@" + z[i:i + 3000] for i in range(0, len(z), 3000)) + "\n@@FIM")
    def fila(us, pausa):
        for u in us:
            for vez in range(3):
                s, b, h, t = pede(u.replace(" ", "%20"))
                if s == 200 and not (b.lstrip()[:1] == b"<" and "treasury" not in u): break
                time.sleep(4)
            else:
                with tranca: print("### FALHOU", s, u, b[:120])
                continue
            guarda(hashlib.sha1(u.encode()).hexdigest()[:16], b); time.sleep(pausa)
    us = [l.strip() for l in open("tools/cotacoes_lista.txt") if l.startswith("http") and ".zip" not in l]; casas = {}
    for u in us: casas.setdefault(u.split("/")[2], []).append(u)
    ts = [threading.Thread(target=fila, args=(l, 1.1 if "coinlore" in c else 0.2)) for c, l in casas.items()]
    for t in ts: t.start()
    for t in ts: t.join()


def ritmo():
    """Quando a CoinLore troca de preço, e por quanto tempo a cópia dela na internet guarda o velho. É o que diz quando vale perguntar."""
    b = "https://api.coinlore.net/api/v2/tickers/?start=0&currency=BRL&limit="
    def le(n):
        s, corpo, h, t = pede(b + str(n)); h = {k.lower(): v for k, v in h.items()}; agora = time.time()
        try: hora = datetime.datetime.fromisoformat(json.loads(corpo)["meta"]["synced_at"].replace("Z", "+00:00")).timestamp()
        except Exception as e: print("###", s, type(e).__name__, corpo[:160]); hora = 0
        return hora, agora, h.get("cf-cache-status"), h.get("age")
    # A mesma pergunta de cinco em cinco segundos: quanto tempo a cópia dura.
    fim = time.time() + 130
    while time.time() < fim:
        hora, agora, c, a = le(100); print(f"### CÓPIA {datetime.datetime.fromtimestamp(agora, datetime.timezone.utc):%H:%M:%S} preço com {agora - hora:.0f} s, {c}, idade {a}"); time.sleep(5)
    # Em duas viradas, perguntas diferentes, que não têm cópia: em quantos segundos o preço novo existe de verdade.
    for volta in range(2):
        velho = le(90 + volta)[0]; vira = velho + 120; time.sleep(max(0, vira - time.time() + 1))
        for n in range(20, 60):
            hora, agora, c, a = le(n + volta * 40)
            if hora > velho: print(f"### VIRADA {volta}: novo {agora - hora:.1f} s depois do carimbo, {c}, pergunta {n - 19}"); break
            time.sleep(1.1)


def cotas():
    """Um pedaço dos arquivos da CVM, só com alguns fundos, no mesmo formato."""
    import base64
    quero = {b"47.178.058/0001-93", b"54.603.259/0001-56", b"29.224.634/0001-00", b"42.699.466/0001-77", b"05.943.661/0001-74", b"54.486.055/0001-82", b"26.199.519/0001-34", b"29.546.256/0001-80"}
    for m in ("202609", "202610", "202611", "202612"):
        s, b, h, t = pede(f"https://dados.cvm.gov.br/dados/FI/DOC/INF_DIARIO/DADOS/inf_diario_fi_{m}.zip"); z = zipfile.ZipFile(io.BytesIO(b)); n = z.namelist()[0]; l = z.read(n).split(b"\n")
        fica = [l[0]] + [x for i, x in enumerate(l[1:]) if x.split(b";")[1:2] and (x.split(b";")[1] in quero or i % 4000 == 0)]
        f = io.BytesIO(); w = zipfile.ZipFile(f, "w", zipfile.ZIP_DEFLATED); w.writestr(n, b"\n".join(fica) + b"\n"); w.close(); print(f"### {m}: {len(l)} linhas, {len(fica)} ficam, {len(f.getvalue())} bytes")
        import gzip
        g = base64.b64encode(gzip.compress(f.getvalue())).decode(); print(f"@@INICIO inf_diario_fi_{m}.zip")
        for i in range(0, len(g), 3000): print("@@" + g[i:i + 3000])
        print("@@FIM")



quais = re.findall(r"\[cotacoes:([a-z0-9,]+)\]", " ".join(sys.argv[1:])); quais = quais[0].split(",") if quais else ["cripto", "moedas", "juros", "tesouro", "fundos", "mundo"]
for q in quais:
    if q in globals(): print("\n\n==================", q); globals()[q]()
