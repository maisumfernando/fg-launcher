"""Reúne os textos traduzíveis do código (t("..."), k("...") e {{...}} da página do celular) e confere as traduções.
Uso: textos.py listar | conferir | montar PASTA"""
import json, pathlib, re, sys
ROOT = pathlib.Path(__file__).resolve().parent.parent / "app/src/main"
def texts():
    out = {}
    for f in sorted((ROOT / "java").rglob("*.kt")):
        if f.name in ("Icons.kt", "I18n.kt"): continue
        s = f.read_text()
        for m in re.finditer(r'(?<![\w.])[tk]\(\s*"((?:[^"\\]|\\.)*)"', s):
            v = m.group(1).replace('\\"', '"').replace("\\n", "\n").replace("\\\\", "\\")
            if v.strip(): out.setdefault(v, f.name)
        for m in re.finditer(r'\bRowSpec\("\w+", RowKind\.\w+, k\("([^"]+)"', s): out.setdefault(m.group(1), f.name)
        # escolhas dentro de if/else e when na mesma chamada
        for m in re.finditer(r'(?<![\w.])[tk]\(\s*(?:if|when)[^\n]*', s):
            for v in re.findall(r'"((?:[^"\\]|\\.)*)"', m.group(0)): pass
    for v in re.findall(r"\{\{(.+?)\}\}", (ROOT / "assets/celular.html").read_text()): out.setdefault(v, "celular.html")
    return out
if __name__ == "__main__":
    t = texts(); cmd = sys.argv[1] if len(sys.argv) > 1 else "conferir"
    if cmd == "listar": print("\n".join(json.dumps(k, ensure_ascii=False)[1:-1] for k in t)); print(len(t), file=sys.stderr)
    if cmd == "montar":
        keys = [json.loads('"' + l.rstrip("\n") + '"') for l in open(sys.argv[2] + "/chaves.txt")]
        for f in sorted(pathlib.Path(sys.argv[2]).glob("*.txt")):
            if f.name == "chaves.txt": continue
            lines = [json.loads('"' + l.replace('"', '\\"').replace('\\\\"', '\\"') + '"') for l in f.read_text().rstrip("\n").split("\n")]
            if len(lines) != len(keys): print("LINHAS", f.name, len(lines), len(keys)); continue
            bad = [k for k, v in zip(keys, lines) if sorted(re.findall(r"\{\d\}", k)) != sorted(re.findall(r"\{\d\}", v)) or not v.strip()]
            if bad: print("ARGUMENTOS", f.name, bad[:5])
            (ROOT / "assets/i18n").mkdir(exist_ok=True)
            (ROOT / f"assets/i18n/{f.stem}.json").write_text(json.dumps(dict(zip(keys, lines)), ensure_ascii=False, separators=(",", ":")))
        # Variantes regionais: só as frases que mudam, "chave<TAB>tradução".
        for f in sorted(pathlib.Path(sys.argv[2]).glob("*.var")):
            u = lambda v: json.loads('"' + v.replace('\\"', '"').replace('"', '\\"') + '"')
            pares = dict(tuple(map(u, l.split("\t", 1))) for l in f.read_text().rstrip("\n").split("\n") if "\t" in l)
            (ROOT / f"assets/i18n/{f.stem}.json").write_text(json.dumps(pares, ensure_ascii=False, separators=(",", ":")))
    if cmd in ("conferir", "montar"):
        for f in sorted((ROOT / "assets/i18n").glob("*.json")):
            j = json.loads(f.read_text()); miss = [k for k in t if k not in j]
            print(f.stem, len(j), "faltam", len(miss), miss[:2] if len(miss) < len(t) / 2 else "(variante)")
