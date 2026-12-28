"""Confere tools/site/numeros.py sem depender do GitHub: a soma, o que fica de fora e a recusa do que está incompleto."""
import json, os, pathlib, subprocess, sys, tempfile
R = pathlib.Path(__file__).resolve().parents[2]; D = pathlib.Path(tempfile.mkdtemp()); S = "a" * 64; ESCRITO = R / "docs/atualizacao.json"; antes = ESCRITO.read_text(encoding="utf-8")
def arq(n, q, d=True): return {"name": n, "download_count": q, "digest": f"sha256:{S}" if d else None, "size": 7, "browser_download_url": f"https://github.com/x/{n}"}
def ver(tag, *a, draft=False): return {"tag_name": tag, "draft": draft, "published_at": "2027-01-05T10:00:00Z", "assets": list(a)}
def roda(lista, escritas, *mais):
    (D / "v.json").write_text(json.dumps(lista)); ESCRITO.write_text(json.dumps({"versoes": escritas}), encoding="utf-8"); s = D / "s"
    # Um site que não existe: aqui não interessa o que está no ar.
    r = subprocess.run([sys.executable, str(R / "tools/site/numeros.py"), str(s), *mais], capture_output=True, text=True, env={**os.environ, "FG_VERSOES": str(D / "v.json"), "FG_SITE": "http://127.0.0.1:9/"}); return r, s
le = lambda s, n: json.loads((s / n).read_text(encoding="utf-8"))
try:
    V = [ver("v1.7", arq("FG-Launcher.apk", 10), arq("FG-Launcher-Leve.apk", 5), arq("FG-Launcher-atualizacao.apk", 900), arq("FG-Launcher-Leve-atualizacao.apk", 90), arq("FG-Ponte.apk", 70), arq("SOMAS.txt", 3)), ver("v1.0", arq("FG-Launcher.apk", 4), arq("FG-Launcher-1.0.apk", 1)), ver("v1.8", arq("FG-Launcher.apk", 1000), draft=True)]
    N = {"codigo": 1790, "nome": "1.7", "parte": 20, "novidades": {"pt-BR": ["Uma coisa"]}}
    r, s = roda(V, [N]); assert r.returncode == 0, r.stderr
    assert {"total": le(s, "downloads.json")["total"]} == {"total": 20}, "a soma leva só o launcher, sem a Ponte, sem as atualizações e sem rascunho"
    r, s = roda([*V, ver("v1.6", arq("FG-Launcher.apk", 60), arq("FG-Launcher-Leve.apk", 3)), ver("v1.1", arq("FG-Launcher.apk", 2))], [N]); assert {"total": le(s, "downloads.json")["total"]} == {"total": 20 + 14}, "os downloads dos nossos testes saem da conta, e nenhuma versão fica negativa"
    r, s = roda(V, [N]); f = le(s, "versao.json"); v = f["versoes"][0]; assert f["esquema"] == 1 and v["codigo"] == 1790 and v["parte"] == 20 and v["minimo"] == 26 and v["data"] == "2027-01-05" and v["arquivos"]["completa"] == {"url": "https://github.com/x/FG-Launcher-atualizacao.apk", "sha256": S, "tamanho": 7} and "leve" in v["arquivos"], v
    r, s = roda(V, [{**N, "nome": "1.8"}]); assert r.returncode == 0 and le(s, "versao.json")["versoes"] == [], "um rascunho não é oferecido a ninguém"
    r, _ = roda([ver("v1.7", arq("FG-Launcher.apk", 1))], [N]); assert r.returncode != 0, "sem o arquivo da atualização, o site não sai"
    r, _ = roda([ver("v1.7", arq("FG-Launcher-atualizacao.apk", 1, False), arq("FG-Launcher-Leve-atualizacao.apk", 1))], [N]); assert r.returncode != 0, "nem sem a impressão digital"
    assert le(s, "downloads.json")["descontos"] == {"v1.1": 41, "v1.6": 49}, "os descontos vão junto, para a página aberta fazer a mesma conta"
    r, _ = roda(V, [N], "--mudou"); assert r.stdout.strip() == "mudou=true", r
    print("numeros: tudo certo")
finally: ESCRITO.write_text(antes, encoding="utf-8")
