#!/usr/bin/env python3
"""Faz app/src/main/assets/fundos.txt, a lista de fundos que a busca das Cotações conhece.

  python3 -I tools/cotacoes_fundos.py fundos.txt > app/src/main/assets/fundos.txt

A entrada é a que a tarefa "amostras" de tools/cotacoes.py monta com os dados abertos da CVM, uma linha por fundo:
cnpj|nome|classe|situação|público|cotistas|cota|dia|patrimônio. Ficam os que estão funcionando, não são só para profissionais e têm
pelo menos 100 cotistas, dos que têm mais gente para os que têm menos. O nome perde o juridiquês, que é igual em todos.
"""
import re, sys

FORA = [r"RESPONS\w+ LI?M?I?T?\w*", r"RESPONS\w+ LTDA", r"RESP\.? ?LIMITADA", r"RESP\.? ?LTDA", r"RESP\.? ?LIM\w*", r"RESPONSABILIDADE$", r"RESP$", r"RL$",
        r"FUNDO DE INVESTIMENTO FINANCEIRO", r"FUNDOS? DE INVESTIMENTOS? EM COTAS DE FUNDOS? DE INVESTIMENTOS?", r"FUNDO DE INVESTIMENTO EM COTAS( DE)?", r"FUNDOS? DE INVESTIMENTOS?( FINANCEIROS?)?", r"FDO DE INVEST\w*", r"FUNDO DE INVEST\w*",
        r"D?[AE]? ?CLASSE DE INVESTIMENTOS? EM COTAS( DE)?", r"D?[AE]? ?CLASSE DE INVESTIMENTOS?", r"CLASSE ÚNICA( DE COTAS)?", r"SUBCLASSE ÚNICA", r"EM COTAS DE FUNDOS?", r"EM COTAS DE FIFS?", r"EM COTAS", r"DE CLASSES? DE FIFS?", r"INVESTIMENTO FINANCEIRO",
        r"FI FINANCEIRO", r"FINANCEIROS?", r"FI+FS?", r"FICS?", r"FICFIF", r"FICFI", r"DA CIC", r"CIC", r"FI", r"FIA", r"FIM", r"FIRF"]
SIGLAS = set("BB BTG XP BNP BV JS UBS WHG SPX DI RF IPCA CDI ESG IS USD FGTS FMP LP CP S&P BRL IMA B5 B5+ IRF-M IBOVESPA PIBB ETF II III IV V VI VII VIII IX X XI XII JGP ARX ASA AZ ABC BDR BNDES CSHG GAP RPS SLC HGLG IMAB IMA-B IMA-B5 IRFM FAPI PREV WM TS SPS VIC EB SMLL IBRX IBX IBX-50 IDIV IGC ISE MSCI NASDAQ EUA US FX HG AF AAA PGBL VGBL QP MB GT KPR NEO NW3E RBR SF2 ACE BNB BRB BRZ MAPFRE SICOOB SICREDI BS2 PJ PF TOP BR".split())
MENOR = set("de da do das dos e em para por com a o no na ao".split())
ACERTO = {"Ibovespa": "Ibovespa", "Itau": "Itaú", "Acoes": "Ações", "Credito": "Crédito", "Mult": "Multimercado", "Mm": "Multimercado", "Rf": "Renda Fixa", "Nasdaq": "Nasdaq", "Sicoob": "Sicoob", "Sicredi": "Sicredi", "Mapfre": "Mapfre", "Ibovespa": "Ibovespa", "Top": "Top", "Neo": "Neo", "Previ": "Previ"}

def palavra(p, primeira):
    for q in re.split(r"(?<=[-/])", p) if len(p) > 6 and "-" in p and p not in SIGLAS else [p]: break
    if p in SIGLAS and p.title() not in ("Top", "Neo", "Ibovespa", "Nasdaq", "Sicoob", "Sicredi", "Mapfre"): return p
    if any(c.isdigit() for c in p): return p
    b = p.lower()
    if b in MENOR and not primeira: return b
    if len(p) <= 3 and not re.search(r"[AEIOUÁÉÍÓÚÂÊÔÃÕ]", p): return p
    b = "-".join(x[:1].upper() + x[1:] if x not in MENOR else x for x in b.split("-")); b = "/".join(x[:1].upper() + x[1:] for x in b.split("/"))
    return ACERTO.get(b, b)

def limpa(nome):
    n = " " + re.sub(r"\s+", " ", nome.upper().replace("–", "-").replace(".", " ")).strip() + " "
    for f in FORA: n = re.sub(r"(?<=[ (-])" + f + r"(?=[ ),-])", " ", n)
    n = re.sub(r"\(\s*\)", " ", n); n = re.sub(r"\s+", " ", n).strip(" -,")
    n = re.sub(r"(\s*-\s*)+", lambda m: " - " if " " in m.group(0) else "-", n); n = re.sub(r"\b(DE|DA|DO|EM|E)\s+(?=(DE|DA|DO|EM)\b)", "", n); n = re.sub(r"\s+(DE|DA|DO|EM|E|-)$", "", n); n = re.sub(r"\s+(DE|DA|DO|EM|E|-)$", "", n); n = re.sub(r"\s-\s(?=(DE|DA|DO|EM)\b)", " ", n); n = re.sub(r"\s+", " ", n).strip(" -,")
    n = re.sub(r"\b(?:EM|DE) (AÇÕES|MULTIMERCADO|RENDA FIXA)\b", r"\1", n); n = re.sub(r"\bAÇÕES (?:- )?AÇÕES\b", "AÇÕES", n); n = re.sub(r" - (?=(RENDA FIXA|RF|MULTIMERCADO|AÇÕES)\b)", " ", n)
    n = re.sub(r"\bCR[ÉE]D\w* PRIV\w*", "CRÉDITO PRIVADO", n); n = re.sub(r"\bRF\b", "RENDA FIXA", n); n = re.sub(r"\bMULT\b", "MULTIMERCADO", n); n = re.sub(r"\b(\w{4,}) \1\b", r"\1", n)
    return " ".join(palavra(p, i == 0) for i, p in enumerate(n.split(" ")))

def main():
    todos = [l.rstrip("\n").split("|") for l in open(sys.argv[1], encoding="utf-8")]; saem = []
    for p in todos:
        if len(p) < 6 or p[3] != "Em Funcionamento Normal" or p[4] == "Profissional" or not p[5].isdigit() or int(p[5]) < 100: continue
        classe = {"Ações": "A", "FMP-FGTS": "A", "Multimercado": "M", "Cambial": "C"}.get(p[2], "R"); nome = limpa(p[1])
        if nome: saem.append((-int(p[5]), p[0], classe, nome))
    saem.sort(); print("\n".join("|".join(x[1:]) for x in saem))
if __name__ == "__main__": main()
