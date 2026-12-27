"""O que cada versão ocupa de memória, aberta por dentro: a mesma casa cheia, parada na tela inicial, com outro aplicativo na frente e de volta.
Uso: memoria.py <pasta com as versões>"""
import collections, os, pathlib, re, subprocess, sys, time
from comparar import A, AAPT, Controle, adb, compila, sh, veste, tela_de_tv
def conta(p):
    raw = sh(f"dumpsys meminfo -d {p}"); r = collections.OrderedDict()
    for l in raw.splitlines():
        if m := re.match(r"\s*((?:Native|Dalvik) Heap|Dalvik Other|Stack|Ashmem|Gfx dev|Other dev|\.so mmap|\.jar mmap|\.apk mmap|\.ttf mmap|\.dex mmap|\.oat mmap|\.art mmap|Other mmap|EGL mtrack|GL mtrack|Unknown|TOTAL)\s+(\d+)\s+(\d+)\s+(\d+)", l):
            if m[1] not in r: r[m[1]] = (int(m[2]), int(m[3]), int(m[4]))
        if m := re.match(r"\s*(\.(?:Heap|LOS|LinearAlloc|GC|JITCache|Zygote|NonMoving|IndirectRef|Boot vdex|App dex|App vdex|App art|Boot art))\s+(\d+)\s+(\d+)\s+(\d+)", l): r[m[1]] = (int(m[2]), int(m[3]), int(m[4]))
    vistas = re.findall(r"(Views|ViewRootImpl|Activities|AppContexts|WebViews|Local Binders|Proxy Binders|Parcel count):\s+(\d+)", raw)
    m = {}
    for l in sh(f"showmap $(pidof {p})").splitlines():
        c = l.split()
        if len(c) > 8 and c[0].isdigit(): m[re.sub(r"/data/app/[^/]+/|[~=]{2}[^/]+/", "", c[-1])] = m.get(c[-1], 0) + int(c[2])
    return r, vistas, m
T = {}; adb("root"); time.sleep(4); adb("wait-for-device"); tela_de_tv(); c = Controle()
for x in ("settings put secure immersive_mode_confirmations confirmed", "settings put global hide_error_dialogs 1", "settings put global heads_up_notifications_enabled 0", "svc power stayon true"): sh(x)
lista = sorted(pathlib.Path(sys.argv[1]).glob("*.apk"))
for volta in (1, 2, 3):
    for a in (lista if volta % 2 else lista[::-1]):
        p = re.search(r"package: name='([\w.]+)'", subprocess.run([AAPT, "dump", "badging", str(a)], capture_output=True, text=True).stdout)[1]
        adb("install", "-r", "-g", str(a), limite=240); casa = f"am start -W -n {p}/{A}.MainActivity"; compila(p, a.stem, casa); sh(casa); time.sleep(7)
        for t in ("23", "23", "20 20 23"): sh(f"input keyevent {t}"); time.sleep(1.5)
        sh(casa); time.sleep(2); sh(f"am force-stop {p}"); veste(p); sh(casa); time.sleep(8)
        # A segunda abertura é a de todo dia: o fundo já foi pintado e guardado.
        sh(f"am force-stop {p}"); sh(casa); sh(f"settings put secure enabled_accessibility_services {p}/{A}.system.HelperService; settings put secure accessibility_enabled 1"); time.sleep(14)
        c(*["right"] * 5, *["left"] * 5, *["down"] * 5, *["up"] * 5); time.sleep(12); T.setdefault("na tela inicial", {}).setdefault(a.stem, []).append(conta(p))
        # Uma imagem já usada conta como memória até o Android passar a limpeza, que vem quando quer: pedida agora, mostra o que cada versão guarda de verdade.
        sh(f"kill -10 $(pidof {p})"); time.sleep(5); T.setdefault("na tela inicial, depois da limpeza", {}).setdefault(a.stem, []).append(conta(p))
        c("menu", gap=1); c("back", gap=1); time.sleep(2); sh("am start -W -a android.settings.SETTINGS"); time.sleep(12); T.setdefault("com outro na frente", {}).setdefault(a.stem, []).append(conta(p))
        sh(casa); time.sleep(10); T.setdefault("de volta", {}).setdefault(a.stem, []).append(conta(p)); sh(f"am force-stop {p}"); adb("uninstall", p)
nomes = [a.stem for a in lista]
for cena, d in T.items():
    print(f"\n##### {cena}: PSS em kB, uma medida de cada volta;", " | ".join(nomes))
    for k in dict.fromkeys(k for n in nomes for x in d[n] for k in x[0]):
        v = [[x[0].get(k, (0, 0, 0))[0] for x in d[n]] for n in nomes]
        if max(max(x) for x in v) > 300: print(f"   {k:14}", "   ".join("/".join(f"{y:6}" for y in x) for x in v), f"   {(min(v[-1]) - min(v[0])):+7}")
    for n in nomes: print("   ", n, d[n][-1][1])
    x, y = d[nomes[0]][-1][2], d[nomes[-1]][-1][2]; print("   --- os pedaços que mais cresceram e os maiores")
    for k in sorted(set(x) | set(y), key=lambda k: -abs(y.get(k, 0) - x.get(k, 0)))[:22]: print(f"   {x.get(k, 0):7} {y.get(k, 0):7} {y.get(k, 0) - x.get(k, 0):+7} {k}")
    for k in sorted(y, key=lambda k: -y[k])[:16]: print(f"   maior {y[k]:7} {k}")
