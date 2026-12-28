"""Os dois arquivos que o site publica com os números das versões, tirados só da página de versões do GitHub.

Uso: python3 tools/site/numeros.py <pasta> [--mudou]

- downloads.json: quantas vezes o FG Launcher foi baixado, somando a edição completa e a leve de todas as versões. O FG Ponte e as
  atualizações que o próprio launcher baixa, que usam arquivos à parte ("...-atualizacao.apk"), ficam de fora. Saem também os downloads que
  os testes automáticos do projeto fizeram (NOSSOS): o número da página é só de quem baixou para usar. Os descontos vão junto, porque a página
  aberta pergunta o número de agora ao GitHub e faz esta mesma conta (docs/site.js): este arquivo é a reserva dela, e o mínimo que ela mostra.
- versao.json: o que o launcher lê para saber se há versão nova. O que cada versão traz e para quantas TVs ela vai está em docs/atualizacao.json;
  o endereço, o tamanho e a impressão digital de cada arquivo vêm do GitHub, para ninguém errar ao copiar.

Se o GitHub não responder, ficam os números que já estão no ar: a página nunca mostra zero por engano. Com --mudou, só diz se há algo a publicar.
FG_VERSOES, nos testes, é um arquivo com a resposta do GitHub."""
import json, os, pathlib, re, subprocess, sys, time, urllib.request
R = pathlib.Path(__file__).resolve().parents[2]; REPO = os.environ.get("GITHUB_REPOSITORY", "maisumfernando/fg-launcher"); SITE = os.environ.get("FG_SITE", "https://maisumfernando.github.io/fg-launcher/")
CONTA = re.compile(r"FG-Launcher(-Leve)?(-\d[\d.]*)?\.apk"); EDICOES = {"completa": "FG-Launcher-atualizacao.apk", "leve": "FG-Launcher-Leve-atualizacao.apk"}
# Quantas vezes os nossos testes baixaram o FG-Launcher.apk de cada versão, contadas uma a uma nas execuções do GitHub até 28/12/2026. Desde então, eles
# usam uma cópia guardada (.github/workflows/emulador.yml), e estes números não mudam mais. Na dúvida, desconta-se a mais, nunca a menos.
NOSSOS = {"v1.1": 41, "v1.6": 49}


def versoes():
    if os.environ.get("FG_VERSOES"): return json.loads(pathlib.Path(os.environ["FG_VERSOES"]).read_text(encoding="utf-8"))
    tudo = []
    for pagina in range(1, 20):
        for vez in range(4):
            r = subprocess.run(["gh", "api", f"repos/{REPO}/releases?per_page=100&page={pagina}"], capture_output=True, text=True)
            if r.returncode == 0: break
            if vez == 3: raise RuntimeError(r.stderr.strip()[-200:])
            time.sleep(5 * (vez + 1))
        lista = json.loads(r.stdout); tudo += lista
        if len(lista) < 100: return tudo
    return tudo


def soma(lista): return sum(max(0, sum(a["download_count"] for a in v["assets"] if CONTA.fullmatch(a["name"])) - NOSSOS.get(v["tag_name"], 0)) for v in lista if not v["draft"])


def feed(lista, escritas):
    """Só entra uma versão que esteja mesmo publicada, com os arquivos de todas as edições e a impressão digital de cada um."""
    saem = []
    for e in escritas:
        v = next((v for v in lista if v["tag_name"] == "v" + e["nome"] and not v["draft"]), None)
        if v is None: print(f"a {e['nome']} ainda não foi publicada: fica de fora", file=sys.stderr); continue
        por = {a["name"]: a for a in v["assets"]}; arquivos = {}
        for edicao, nome in EDICOES.items():
            a = por.get(nome); assert a and re.fullmatch(r"sha256:[0-9a-f]{64}", a.get("digest") or ""), f"{e['nome']}: falta {nome} ou a impressão digital dele"
            arquivos[edicao] = {"url": a["browser_download_url"], "sha256": a["digest"][7:], "tamanho": a["size"]}
        assert isinstance(e["codigo"], int) and 0 <= e.get("parte", 100) <= 100 and e["novidades"].get("pt-BR"), f"{e['nome']}: confira o código, a parte e as novidades"
        saem.append({"codigo": e["codigo"], "nome": e["nome"], "data": v["published_at"][:10], "minimo": e.get("minimo", 26), "parte": e.get("parte", 100), "recolhida": e.get("recolhida", False), "novidades": e["novidades"], "arquivos": arquivos})
    return {"esquema": 1, "versoes": saem}


def no_ar(nome):
    try:
        with urllib.request.urlopen(urllib.request.Request(f"{SITE}{nome}?{int(time.time())}", headers={"User-Agent": "FGLauncher-site", "Cache-Control": "no-cache"}), timeout=20) as r: return json.loads(r.read())
    except Exception: return None


def main():
    escritas = json.loads((R / "docs/atualizacao.json").read_text(encoding="utf-8"))["versoes"]; antes = {n: no_ar(n) for n in ("downloads.json", "versao.json")}
    try: lista = versoes()
    except Exception as e:
        # O GitHub não respondeu: quem publica a página mantém o que já está no ar, e a rodada de hora em hora espera a próxima.
        print("O GitHub não respondeu:", e, file=sys.stderr)
        if "--mudou" in sys.argv: print("mudou=false"); return
        novos = {n: v for n, v in antes.items() if v}
    else:
        total = soma(lista); velho = (antes["downloads.json"] or {}).get("total", 0)
        # O número só anda para a frente: apagar uma versão antiga não pode fazê-lo cair.
        novos = {"downloads.json": {"total": max(total, velho), "descontos": NOSSOS}, "versao.json": feed(lista, escritas)}
        if "--mudou" in sys.argv: print("mudou=" + str(novos != antes).lower()); return
    pasta = pathlib.Path(sys.argv[1]); pasta.mkdir(parents=True, exist_ok=True); (pasta / "atualizacao.json").unlink(missing_ok=True)
    for n, v in novos.items(): (pasta / n).write_text(json.dumps(v, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
    print({n: v if n == "downloads.json" else [x["nome"] for x in v["versoes"]] for n, v in novos.items()})


main()
