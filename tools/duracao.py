"""O launcher fica menos ágil com o uso? Mede a navegação do mesmo launcher recém-aberto e depois de muito uso, com os dados de um mês, e versão contra
versão, cada uma com a aparência de fábrica ou todas com a mesma. O emulador não tem a placa de vídeo da TV: o que vale é a comparação.
Uso: duracao.py <pasta com as versões> <modo> [versões]. Modos: aparencia, uso, mes."""
import json, os, pathlib, random, re, subprocess, sys, time
import comparar
from comparar import A, AAPT, Controle, adb, aperta_o_passo, compila, cpu, fila, foto, frente, q, sh, veste, tela_de_tv
QUADRO = 1e9 / 60
def quadros(p, v):
    raw = sh(f"dumpsys gfxinfo {p} framestats")
    for block in re.findall(r"---PROFILEDATA---(.*?)---PROFILEDATA---", raw, re.S):
        rows = [l.rstrip(",").split(",") for l in block.strip().splitlines()]
        if len(rows) < 2: continue
        col = {n: i for i, n in enumerate(rows[0])}
        for r in rows[1:]:
            try:
                g = lambda n: int(r[col[n]])
                if g("Flags") != 0 or g("FrameCompleted") <= 0: continue
                v[g("IntendedVsync")] = ((g("SyncQueued") - g("HandleInputStart")) / 1e6, (g("FrameCompleted") - g("SyncStart")) / 1e6, (g("FrameCompleted") - g("IntendedVsync")) / 1e6)
            except (KeyError, ValueError, IndexError): pass
def cena(p, passos, vezes=1, antes=.4):
    """Além do custo de cada quadro, quantos faltaram no meio de um movimento: é isso que se vê como uma arrastada."""
    sh(f"dumpsys gfxinfo {p} reset"); time.sleep(antes); a = cpu(p); v = {}
    for _ in range(vezes): passos(); quadros(p, v)
    b = cpu(p); atraso = fila(); t = sorted(v); faltam = 0; pior = 0
    for x, y in zip(t, t[1:]):
        g = (y - x) / QUADRO
        if 1.5 < g < 15: faltam += round(g) - 1; pior = max(pior, round((y - x) / 1e6))
    ui = [x[0] for x in v.values()]; gp = [x[1] for x in v.values()]; tudo = [x[2] for x in v.values()]
    return {"quadros": len(v), "faltam%": round(100 * faltam / max(1, faltam + len(v)), 1), "pior": pior, "ui50": q(ui, .5), "ui90": q(ui, .9), "ui99": q(ui, .99), "placa50": q(gp, .5), "placa90": q(gp, .9), "todo90": q(tudo, .9), "todo99": q(tudo, .99), "cpu_tela": b["tela"] - a["tela"], "cpu_placa": b["placa"] - a["placa"], "cpu_todo": b["todo"] - a["todo"], "fila": atraso, "frente": frente()}
def estado(p):
    """O que cresce com o uso: memória, linhas de trabalho, arquivos abertos, janelas e o que está gravado na TV."""
    raw = sh(f"dumpsys meminfo -d {p}"); f = lambda r: int((re.search(r, raw) or [0, 0])[1]); i = sh(f"pidof {p}").split()[0]
    fios = sh(f"for t in /proc/{i}/task/*; do cat $t/comm; done").split("\n"); c = {}
    for n in fios:
        n = re.sub(r"[\d-]+$", "", n.strip()); c[n] = c.get(n, 0) + 1
    r = {"total": f(r"TOTAL(?: PSS)?:?\s+(\d+)") // 1024, "java": f(r"Java Heap:\s+(\d+)") // 1024, "nativa": f(r"Native Heap:\s+(\d+)") // 1024, "graficos": f(r"Graphics:\s+(\d+)") // 1024, "vistas": f(r"Views:\s+(\d+)"), "raizes": f(r"ViewRootImpl:\s+(\d+)"), "telas": f(r"Activities:\s+(\d+)"), "avisos": f(r"Local Binders:\s+(\d+)"), "ligacoes": f(r"Proxy Binders:\s+(\d+)"),
         "fios": len(fios) - 1, "arquivos": int(sh(f"ls /proc/{i}/fd | wc -l").strip() or 0), "janelas": len(re.findall(rf"Window #\d+ Window\{{[^}}]*{re.escape(p)}", sh("dumpsys window windows"))), "camadas": sh("dumpsys SurfaceFlinger --list").count(p), "disco_kb": int((sh(f"du -s -k /data/data/{p}").split() or [0])[0])}
    print("   estado:", r, "| fios:", dict(sorted(c.items(), key=lambda x: -x[1])[:9]), flush=True); return r
def dono(p, onde): sh(f"chown -R $(stat -c %u:%g /data/data/{p}/files) {onde}; restorecon -R {onde}")
def muda(p, **k):
    alvo = f"/data/data/{p}/files/config.json"; j = json.loads(sh(f"cat {alvo}") or "{}"); j.update(k); j = {a: b for a, b in j.items() if b is not None}
    pathlib.Path("/tmp/c.json").write_text(json.dumps(j)); adb("push", "/tmp/c.json", "/data/local/tmp/c.json"); sh(f"cat /data/local/tmp/c.json > {alvo}; rm -f /data/data/{p}/files/config.anterior.json"); return j
def fotos(p, n=14):
    """Fotos da pessoa, do tamanho das do acervo: a troca não depende da internet da bancada."""
    from PIL import Image, ImageFilter
    pasta = pathlib.Path("/tmp/fotos"); pasta.mkdir(exist_ok=True); random.seed(7)
    for i in range(n):
        a = pasta / f"paisagem-{i:02}.jpg"
        if a.exists(): continue
        m = Image.effect_noise((480, 320), 90).convert("L").resize((1920, 1280), Image.BICUBIC); t = [random.randint(20, 235) for _ in range(6)]
        Image.merge("RGB", [m.point(lambda v, a=t[c], b=t[c + 3]: int(a + (b - a) * v / 255)) for c in range(3)]).filter(ImageFilter.GaussianBlur(1)).save(a, quality=90)
    sh("rm -rf /data/local/tmp/fotos"); adb("push", str(pasta), "/data/local/tmp/fotos"); d = f"/data/data/{p}/files/minhas-fotos"; sh(f"mkdir -p {d}; cp /data/local/tmp/fotos/*.jpg {d}/"); dono(p, d)
def um_mes(p):
    """O que um mês de uso deixa gravado: histórico de uso de muitos aplicativos, o que se assistiu e as fotos guardadas."""
    agora = int(time.time() * 1000); random.seed(3); pk = re.findall(r"package:([\w.]+)", sh("pm list packages")); usos = {x: {"count": random.randint(20, 400), "last": agora - random.randint(0, 30 * 86_400_000), "hours": [random.randint(0, 30) for _ in range(24)]} for x in pk[:90]}
    tv = re.findall(r"\s([\w.]+)/", sh("cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.LEANBACK_LAUNCHER")) or pk
    d = f"/data/data/{p}/files/assistindo"; vistos = [{"pkg": tv[i % len(tv)], "title": f"Filme de número {i}", "by": "Canal", "art": f"{d}/{i}.webp", "at": agora - i * 17 * 3_600_000, "length": 5_400_000, "position": 60_000 * (i + 5)} for i in range(40)]
    pathlib.Path("/tmp/memoria.json").write_text(json.dumps({"seen": vistos})); adb("push", "/tmp/memoria.json", "/data/local/tmp/m.json"); sh(f"mkdir -p {d}; cat /data/local/tmp/m.json > {d}/memoria.json")
    from PIL import Image
    Image.effect_noise((400, 225), 80).convert("RGB").save("/tmp/arte.webp", quality=86); adb("push", "/tmp/arte.webp", "/data/local/tmp/arte.webp"); sh(f"for i in $(seq 0 39); do cp /data/local/tmp/arte.webp {d}/$i.webp; done"); dono(p, d)
    c = f"/data/data/{p}/cache/papeis"; sh(f"mkdir -p {c}; for v in 1 2 3; do for f in /data/local/tmp/fotos/*.jpg; do cp $f {c}/$v$(basename $f); done; done"); dono(p, c); return usos
c = None
def liga(p): sh(f"settings put secure enabled_accessibility_services {p}/{A}.system.HelperService; settings put secure accessibility_enabled 1")
def abre(p, casa, espera=16): sh(f"am force-stop {p}"); sh(casa); liga(p); time.sleep(espera)
def alto(casa, n): sh(casa); time.sleep(1.2); c(*["up"] * 7, gap=.13); c(*["left"] * 7, *["right"] * n, gap=.13)
CURTO = bool(os.environ.get("CURTO"))
def cenas(p, casa, r, quais=None):
    def m(nome, f, vezes): r.setdefault(nome, []).append(cena(p, f, vezes))
    sh(casa); time.sleep(3); c("right", "left"); time.sleep(1)
    m("para os lados", lambda: c(*["right"] * 5, *["left"] * 5), 5); m("cima e baixo", lambda: c(*["down"] * 5, *["up"] * 5, gap=.2), 4)
    m("segurando a seta", lambda: (c("right", hold=1.2, gap=.3), c("left", hold=1.2, gap=.3)), 3)
    # Quem lê a tela anda aos poucos: as pausas são a hora em que o launcher aproveita para trabalhar.
    m("com pausas", lambda: c("right", "left", gap=1.45), 14 if CURTO else 20)
    # O passo de quem escolhe um aplicativo: uma tecla a cada meio segundo, ora mais, ora menos. O que o launcher faz logo depois de o foco parar cai na tecla seguinte.
    esperas = [.32, .55, .74, .41, .93, .62, .38, .81, .50, .68]; m("no passo de quem escolhe", lambda: [c(k, gap=g) for k, g in zip(["right"] * 4 + ["down"] + ["left"] * 3 + ["up", "left"], esperas)], 5)
    sh(casa); time.sleep(1.5); m("painel", lambda: (c("menu", gap=.8), c("down", "down", "up"), c("back", gap=.7)), 4)
    alto(casa, 4); time.sleep(.6); m("abrir ajustes e voltar", lambda: (c("ok", gap=1.1), c("down", "down"), c("back", gap=1)), 4)
    def sai(): sh("am start -W -a android.settings.SETTINGS"); time.sleep(1.5); sh(casa); time.sleep(.25); c("right", "right", "left", "left", gap=.18)
    m("voltar de um aplicativo", sai, 4); sh(casa); time.sleep(1)
def instala(apk):
    p = re.search(r"package: name='([\w.]+)'", subprocess.run([AAPT, "dump", "badging", str(apk)], capture_output=True, text=True).stdout)[1]
    print("==", apk.stem, p, adb("install", "-r", "-g", str(apk), limite=240).strip()[-20:], flush=True); casa = f"am start -W -n {p}/{A}.MainActivity"; compila(p, apk.stem, casa); sh(casa); time.sleep(9)
    for t in ("23", "23", "20 20 23"): sh(f"input keyevent {t}"); time.sleep(2)
    sh(casa); time.sleep(3); sh(f"am force-stop {p}"); print("   de fábrica:", {k: v for k, v in json.loads(sh(f"cat /data/data/{p}/files/config.json") or "{}").items() if k in ("theme", "ambient", "living", "wallMoves", "glass", "glassBlur", "photoSource", "photoSeconds", "photoEvery")}, flush=True)
    veste_como = sh(f"cat /data/data/{p}/files/config.json"); assert "theme" in veste_como or "1.7-primeiro" in apk.stem, "sem acesso de dono, a casa não se veste"; veste(p); velho = json.loads(veste_como or "{}"); muda(p, **{k: velho.get(k) for k in ("ambient", "photoEvery", "photoSeconds")}); fotos(p); return p, casa
CAFE = {"tintFromApp": True, "theme": "cafe", "glass": 0, "glassBlur": 60}; VIDRO = {"tintFromApp": True, "theme": "vidro", "glass": 95, "glassBlur": 10}
PARADO = {"ambient": "LIVING", "living": "crema", "wallMoves": False}; FOTO = {"ambient": "PHOTO", "photoSource": "mine", "photoSeconds": 0, "photoEvery": 120}
JEITOS = {"café e fundo parado": {**CAFE, **PARADO}, "café e foto parada": {**CAFE, **FOTO}, "vidro e fundo parado": {**VIDRO, **PARADO}, "vidro e foto parada": {**VIDRO, **FOTO}, "vidro e foto trocando": {**VIDRO, **FOTO, "photoSeconds": 6}, "café e fundo que anda": {**CAFE, **PARADO, "wallMoves": True},
    "vidro sem reflexo": {**VIDRO, **FOTO, "tintFromApp": False}}
def tabela(T):
    nomes = list(dict.fromkeys(k for r in T.values() for k in r if k != "estado"))
    for s in nomes:
        print("\nCENA", s)
        for n, r in T.items():
            if s in r: print("  ", n.ljust(38), "  ".join(f"{k}={'/'.join(str(x[k]) for x in r[s])}" for k in r[s][0]))
    print("\nESTADO"); [print("  ", n.ljust(38), "  ".join(f"{k}={'/'.join(str(x[k]) for x in r['estado'])}" for k in r["estado"][0])) for n, r in T.items() if r.get("estado")]
    print("JSON", json.dumps(T))
def aparencia(lista):
    T = {}; jeitos = [j.strip() for j in os.environ.get("JEITOS", ",".join(JEITOS)).split(",")]; casas = {}
    for volta in (1, 2):
        for apk in (lista if volta == 1 else lista[::-1]):
            p, casa = instala(apk)
            for j in (jeitos if volta == 1 else jeitos[::-1]):
                n = f"{apk.stem}, {j}"
                try: muda(p, **JEITOS[j]); abre(p, casa); volta == 1 and foto(re.sub(r"\W+", "-", n)); cenas(p, casa, T.setdefault(n, {})); T[n].setdefault("estado", []).append(estado(p))
                except Exception as e: print("falhou", n, repr(e), flush=True)
            sh(f"am force-stop {p}"); adb("uninstall", p)
        print(f"\n#### até a volta {volta}"); tabela(T)
def usa(p, casa, segundos):
    """Uma noite de uso, sem as pausas: anda pela tela inicial, abre o painel, os ajustes, a galeria e a lista, vai a outro aplicativo e volta, e a TV descansa."""
    fim = time.time() + segundos; n = 0
    while time.time() < fim:
        n += 1; sh(casa); time.sleep(.8); c(*["right"] * 6, *["down"] * 4, *["left"] * 4, *["up"] * 5, gap=.14); time.sleep(3)
        c("menu", gap=.9); c("down", "right", "down"); c("back", gap=.8); time.sleep(2.5)
        if n % 3 == 0: alto(casa, 4); c("ok", gap=1.2); c(*["down"] * 5, gap=.14); c("back", gap=.8)
        if n % 3 == 1: alto(casa, 1); c("ok", gap=2); c("down", "right", "right", "down", gap=.2); c("back", "back", gap=.8)
        sh("am start -W -a android.settings.SETTINGS"); time.sleep(1); sh(casa); time.sleep(2.5)
        if n % 4 == 0: sh("input keyevent 223"); time.sleep(3); sh("input keyevent 224"); time.sleep(2); sh(casa)
    print(f"   {n} rodadas de uso em {segundos} s", flush=True)
def uso(lista):
    T = {}
    for apk in lista:
        p, casa = instala(apk); muda(p, **JEITOS["vidro e foto trocando"]); abre(p, casa); i = sh(f"pidof {p}").strip(); passos = int(os.environ.get("USO", "480"))
        for quando in ("recém-aberto", "depois de usar", "depois de usar muito"):
            if quando != "recém-aberto": usa(p, casa, passos)
            n = f"{apk.stem}, {quando}"; cenas(p, casa, T.setdefault(n, {})); T[n]["estado"] = [estado(p)]; print("   o mesmo processo:", sh(f"pidof {p}").strip() == i, flush=True); print("PARCIAL", json.dumps({n: T[n]}), flush=True)
        sh(f"kill -10 $(pidof {p})"); time.sleep(5); n = f"{apk.stem}, depois da limpeza"; cenas(p, casa, T.setdefault(n, {})); T[n]["estado"] = [estado(p)]
        abre(p, casa); n = f"{apk.stem}, aberto de novo"; cenas(p, casa, T.setdefault(n, {})); T[n]["estado"] = [estado(p)]
        print("   os maiores arquivos:", sh(f"cd /data/data/{p}; du -k -a . | sort -rn | head -14").split("\n"), flush=True); sh(f"am force-stop {p}"); adb("uninstall", p)
    tabela(T)
def mes(lista):
    T = {}
    for apk in lista:
        p, casa = instala(apk); base = muda(p, **JEITOS["vidro e foto parada"], uses={}); linhas = base["rows"] + [{"id": "now", "title": "Mais usados neste horário", "kind": "NOW"}, {"id": "continue", "title": "Continuar assistindo", "kind": "CONTINUE"}]; usos = None
        for volta in (1, 2):
            for quando in ("sem histórico", "com um mês de uso"):
                sh(f"am force-stop {p}")
                if quando == "sem histórico": sh(f"rm -rf /data/data/{p}/files/assistindo /data/data/{p}/cache/papeis"); muda(p, uses={}, rows=linhas)
                else: muda(p, uses=um_mes(p), rows=linhas)
                n = f"{apk.stem}, {quando}"; abre(p, casa); foto(re.sub(r"\W+", "-", n)); cenas(p, casa, T.setdefault(n, {})); T[n].setdefault("estado", []).append(estado(p))
        sh(f"am force-stop {p}"); adb("uninstall", p)
    tabela(T)
if __name__ == "__main__":
    for x in ("settings put secure immersive_mode_confirmations confirmed", "settings put global hide_error_dialogs 1", "settings put global heads_up_notifications_enabled 0", "settings put global package_verifier_enable 0", "svc power stayon true"): sh(x)
    adb("root"); time.sleep(4); adb("wait-for-device"); tela_de_tv(); aperta_o_passo(); c = Controle(); quais = [v for v in " ".join(sys.argv[3:]).replace(",", " ").split()]
    lista = [a for a in sorted(pathlib.Path(sys.argv[1]).glob("*.apk")) if not quais or a.stem in quais]; print("versões:", [a.stem for a in lista], flush=True); {"aparencia": aparencia, "uso": uso, "mes": mes}[sys.argv[2]](lista)
