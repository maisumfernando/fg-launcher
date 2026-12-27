"""Para onde vai o tempo de cada passo na tela inicial: anota de milésimo em milésimo o que a linha principal está fazendo, com e sem o
assistente do controle, e mostra a árvore do que pesa. Usa a compilação das saídas, que guarda os nomes."""
import collections, os, pathlib, re, struct, sys, time
from comparar import A, Controle, adb, sh, veste, tela_de_tv
APK = "app/build/outputs/apk/completa/saidas/app-completa-saidas.apk"; P = "com.fglauncher.app.v14"; SERV = f"{P}/{A}.system.HelperService"
def le(arq):
    b = open(arq, "rb").read(); i = b.index(b"*end\n") + 5; cab = b[:i].decode("utf-8", "replace"); d = b[i:]; print("   ", [l for l in cab.splitlines() if "=" in l and "\t" not in l][:8])
    fio = {int(m[1]): m[2] for m in re.finditer(r"^(\d+)\t(.*)$", cab[cab.index("*threads"):cab.index("*methods")], re.M)}; nome = {}
    for l in cab[cab.index("*methods"):].splitlines()[1:]:
        p = l.split("\t"); 
        if len(p) > 2: nome[int(p[0], 16)] = p[1].split(".")[-1] + "." + p[2]
    magia, versao, onde = struct.unpack_from("<IHH", d, 0); tam = struct.unpack_from("<H", d, 16)[0] if versao >= 3 else {1: 9, 2: 10}[versao]; dual = "clock=dual" in cab
    main = next(t for t, n in fio.items() if n == "main"); pilha = []; raiz = {"n": "main", "t": 0, "f": {}}; em = [raiz]; antes = None; so = collections.Counter(); todo = collections.Counter()
    for o in range(onde, len(d) - tam + 1, tam):
        t, m = struct.unpack_from("<HI", d, o)
        if t != main: continue
        q = struct.unpack_from("<I", d, o + 6)[0]
        if antes is not None and pilha:
            dt = q - antes
            if 0 < dt < 5_000_000:
                so[pilha[-1]] += dt
                for x in set(pilha): todo[x] += dt
                for e in em: e["t"] += dt
        antes = q; quem = nome.get(m & ~3, hex(m)); 
        if m & 3 == 0: pilha.append(quem); em.append(em[-1]["f"].setdefault(quem, {"n": quem, "t": 0, "f": {}}))
        elif pilha: pilha.pop(); em.pop()
    return raiz, so, todo
def arvore(e, total, nivel=0, minimo=.018):
    while len(f := [x for x in e["f"].values() if x["t"] >= total * minimo]) == 1 and f[0]["t"] > e["t"] * .93 and nivel < 60: e = f[0]
    print("  " * min(nivel, 30) + f"{e['t'] / 1000:7.1f} ms {e['n']}")
    for x in sorted(f, key=lambda x: -x["t"]): arvore(x, total, nivel + 1, minimo)
TUDO = {}
def corre(APK, nome):
    guarda = TUDO.setdefault(nome, {}); print(f"\n################ {nome}", flush=True)
    for x in ("settings put secure immersive_mode_confirmations confirmed", "settings put global hide_error_dialogs 1", "settings put global heads_up_notifications_enabled 0", "svc power stayon true"): sh(x)
    adb("root"); time.sleep(4); adb("wait-for-device"); tela_de_tv(); c = Controle(); print(adb("install", "-r", "-g", APK, limite=240).strip()[-20:]); sh(f"cmd package compile -m speed -f {P}", 240)
    casa = f"am start -W -n {P}/{A}.MainActivity"; sh(casa); time.sleep(9)
    for t in ("23", "23", "20 20 23"): sh(f"input keyevent {t}"); time.sleep(2)
    sh(casa); time.sleep(2); sh(f"am force-stop {P}"); veste(P); vezes = {}
    for com in (True, False):
        sh(f"settings put secure enabled_accessibility_services '{SERV if com else ''}'; settings put secure accessibility_enabled {int(com)}"); sh(casa); time.sleep(12)
        for _ in range(3): c(*["right"] * 5, *["left"] * 5)
        for cena, teclas in (("para os lados", ["right"] * 5 + ["left"] * 5), ("cima e baixo", ["down"] * 5 + ["up"] * 5)):
            sh("rm -f /data/local/tmp/p.trace"); sh(f"am profile start --sampling 1000 {P} /data/local/tmp/p.trace"); time.sleep(.6)
            for _ in range(4): c(*teclas, gap=.16)
            sh(f"am profile stop {P}"); time.sleep(3); adb("pull", "/data/local/tmp/p.trace", "/tmp/p.trace")
            print(f"\n##### {cena}, {'com' if com else 'sem'} o assistente")
            try: raiz, so, todo = le("/tmp/p.trace")
            except Exception as e: print("não li:", repr(e), os.path.getsize("/tmp/p.trace") if os.path.exists("/tmp/p.trace") else "sem arquivo"); continue
            ocioso = sum(v for k, v in todo.items() if k == "MessageQueue.nativePollOnce"); util = raiz["t"] - ocioso; print(f"   trabalho da linha principal: {util / 1000:.0f} ms em 40 teclas"); vezes[cena, com] = todo; guarda[f"{cena}{chr(39) if not com else str()}"] = (util, so, todo)
            for l in raiz["f"].values(): pass
            def poda(e): e["f"] = {k: v for k, v in e["f"].items() if k != "MessageQueue.nativePollOnce"}; [poda(v) for v in e["f"].values()]
            poda(raiz); arvore(raiz, util); print("   --- sozinhos"); print("\n".join(f"   {v / 1000:7.1f} ms {k}" for k, v in so.most_common(32) if k != "MessageQueue.nativePollOnce"))
    # O resto do caminho de quem usa: abrir, o painel, os ajustes, a galeria e a lista de aplicativos.
    def mostra(cena):
        adb("pull", "/data/local/tmp/p.trace", "/tmp/p.trace"); print(f"\n##### {cena}")
        try: raiz, so, todo = le("/tmp/p.trace")
        except Exception as e: print("não li:", repr(e)); return
        util = raiz["t"] - todo["MessageQueue.nativePollOnce"]; print(f"   trabalho da linha principal: {util / 1000:.0f} ms"); guarda[cena] = (util, so, todo)
        def poda(e): e["f"] = {k: v for k, v in e["f"].items() if k != "MessageQueue.nativePollOnce"}; [poda(v) for v in e["f"].values()]
        poda(raiz); arvore(raiz, util, minimo=.012); print("   --- sozinhos"); print("\n".join(f"   {v / 1000:7.1f} ms {k}" for k, v in so.most_common(26) if k != "MessageQueue.nativePollOnce"))
    def alto(n): sh(casa); time.sleep(1.5); c(*["up"] * 7, gap=.15); c(*["left"] * 7, *["right"] * n, gap=.15); c("ok", gap=2.5)
    sh(f"settings put secure enabled_accessibility_services '{SERV}'; settings put secure accessibility_enabled 1"); time.sleep(3)
    sh(f"am force-stop {P}; rm -f /data/local/tmp/p.trace"); sh(f"am start -W --start-profiler /data/local/tmp/p.trace --sampling 1000 -n {P}/{A}.MainActivity"); time.sleep(9); sh(f"am profile stop {P}"); time.sleep(3); mostra("abertura, com os nove segundos seguintes")
    sh(f"settings put secure enabled_accessibility_services '{SERV}'; settings put secure accessibility_enabled 1"); time.sleep(8)
    for cena, antes, teclas, n in (("painel rápido", lambda: sh(casa), lambda: (c("menu", gap=.7), c("down", "right", "down", "left"), c("back", gap=.5)), 5), ("ajustes", lambda: alto(4), lambda: (c(*["down"] * 6), c("right", gap=.4), c(*["down"] * 5, *["up"] * 5), c("back", gap=.4), c(*["up"] * 6)), 2), ("galeria", lambda: alto(1), lambda: c(*["down"] * 4, *["right"] * 4, *["down"] * 4, *["up"] * 8, gap=.2), 2)):
        antes(); time.sleep(3); teclas(); sh("rm -f /data/local/tmp/p.trace"); sh(f"am profile start --sampling 1000 {P} /data/local/tmp/p.trace"); time.sleep(.6)
        for _ in range(n): teclas()
        sh(f"am profile stop {P}"); time.sleep(3); mostra(cena); c("back", "back", gap=.6)
    for cena in ("para os lados", "cima e baixo"):
        if (cena, True) in vezes and (cena, False) in vezes:
            a, b = vezes[cena, True], vezes[cena, False]; print(f"\n##### o que o assistente acrescenta, {cena}"); print("\n".join(f"   {(a[k] - b[k]) / 1000:+7.1f} ms {k}" for k in sorted(set(a) | set(b), key=lambda k: b[k] - a[k])[:60] if k != "MessageQueue.nativePollOnce"))
    sh(f"am force-stop {P}"); adb("uninstall", P)
# Com uma pasta de versões, mede todas e mostra onde a última gasta mais do que a primeira. Sem ela, só a deste ramo.
versoes = sorted(pathlib.Path(sys.argv[1]).glob("*.apk")) if len(sys.argv) > 1 else [pathlib.Path(APK)]
for v in versoes: corre(str(v), v.stem)
if len(versoes) > 1:
    x, y = TUDO[versoes[0].stem], TUDO[versoes[-1].stem]
    for cena in x:
        if cena not in y: continue
        (ua, sa, ta), (ub, sb, tb) = x[cena], y[cena]; print(f"\n##### {versoes[0].stem} e {versoes[-1].stem}, {cena}: {ua / 1000:.0f} ms e {ub / 1000:.0f} ms")
        for titulo, a, b in (("com o que chamam", ta, tb), ("sozinhos", sa, sb)):
            print(f"   --- {titulo}"); print("\n".join(f"   {(b[k] - a[k]) / 1000:+7.1f} ms ({a[k] / 1000:.1f} e {b[k] / 1000:.1f}) {k}" for k in sorted(set(a) | set(b), key=lambda k: a[k] - b[k])[:40] if k != "MessageQueue.nativePollOnce" and abs(b[k] - a[k]) > 900))
open("/tmp/resultado.txt", "w").write("PUBLICACAO VIVA\n")
