"""Encolhe as definições das formas prontas do PowerPoint (setas, balões, estrelas) para um texto que o launcher lê depressa.

Origem: presetShapeDefinitions.xml, do padrão aberto ECMA-376, na cópia que acompanha o Apache POI (licença Apache 2.0).
Uso: python3 -I tools/formas.py presetShapeDefinitions.xml app/src/main/assets/slides/formas.txt

Cada linha é uma forma: nome, ajustes, contas, lugar do texto e traços, separados por "|". Nos traços, o começo entre colchetes diz a
grade própria, o jeito de preencher e se há contorno.
"""
import sys
import xml.etree.ElementTree as ET

A = "{http://schemas.openxmlformats.org/drawingml/2006/main}"


def contas(no):
    return ";".join(f"{g.get('name')} {g.get('fmla')}" for g in (no if no is not None else []))


def traco(p):
    cab = [p.get("w") or "", p.get("h") or "", {"none": "n", "lighten": "l", "lightenLess": "ll", "darken": "d", "darkenLess": "dl"}.get(p.get("fill"), ""), "0" if p.get("stroke") in ("false", "0") else ""]
    s = "[" + ",".join(cab).rstrip(",") + "]"
    for c in p:
        nome = c.tag.replace(A, "")
        pts = " ".join(f"{q.get('x')} {q.get('y')}" for q in c.iter(A + "pt"))
        if nome == "arcTo":
            pts = " ".join(c.get(k) for k in ("wR", "hR", "stAng", "swAng"))
        s += {"moveTo": "M", "lnTo": "L", "arcTo": "A", "quadBezTo": "Q", "cubicBezTo": "C", "close": "Z"}[nome] + (" " + pts if pts else "") + ";"
    return s.rstrip(";")


raiz = ET.parse(sys.argv[1]).getroot()
linhas = []
for f in raiz:
    r = f.find(A + "rect")
    if f.tag == "pie": r.set("t", "it"); r.set("r", "ir")  # na norma, estes dois vieram trocados
    linhas.append("|".join([f.tag, contas(f.find(A + "avLst")), contas(f.find(A + "gdLst")), " ".join(r.get(k) for k in "ltrb") if r is not None else "", "".join(traco(p) for p in f.find(A + "pathLst"))]))
open(sys.argv[2], "w", encoding="utf-8").write("\n".join(sorted(linhas)) + "\n")
print(len(linhas), "formas")
