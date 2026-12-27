"""De onde vem a memória nativa de cada versão: a mesma casa cheia, parada na tela inicial, e os maiores pedaços com o caminho de quem os pediu.
O Android só anota isso num aparelho de desenvolvimento, e o launcher fica lento enquanto anota: os números servem para comparar, não para medir.
No emulador, cada linha de trabalho que fala com a placa de vídeo guarda 4,7 MB (libOpenglSystemCommon): isso não existe numa TV, e a conta o separa.
Uso: pedacos.py <pasta com as versões>"""
import bisect, collections, os, pathlib, re, subprocess, sys, time
from comparar import A, AAPT, Controle, adb, compila, sh, veste, tela_de_tv
adb("root"); time.sleep(4); adb("wait-for-device"); sh("setenforce 0"); tela_de_tv(); c = Controle()
for x in ("settings put secure immersive_mode_confirmations confirmed", "settings put global hide_error_dialogs 1", "settings put global heads_up_notifications_enabled 0", "svc power stayon true"): sh(x)
# A anotação só começa com o Android reiniciado, e vale para todos os aplicativos.
sh("setprop libc.debug.malloc.program app_process64; setprop libc.debug.malloc.options backtrace=16; setprop sys.boot_completed 0; stop"); time.sleep(4); sh("start"); fim = time.time() + 240
while time.time() < fim and "package:" not in sh("pm path com.android.settings"): time.sleep(4)
while time.time() < fim and sh("getprop sys.boot_completed").strip() != "1": time.sleep(4)
time.sleep(25); sh("wm dismiss-keyguard"); tela_de_tv(); c = Controle(); print("de pé de novo", flush=True)
def le(t):
    """Os pedaços, somados pelo caminho de quem pediu, com o nome da biblioteca no lugar dos endereços."""
    mapa = sorted((int(m[1], 16), int(m[2], 16), m[3].split("/")[-1] or "?") for m in re.finditer(r"^([0-9a-f]+)-([0-9a-f]+) r\S*x\S* \S+ \S+ \d+ *(.*)$", t, re.M)); ini = [x[0] for x in mapa]
    def quem(e):
        i = bisect.bisect_right(ini, e) - 1; return f"{mapa[i][2]}+{e - mapa[i][0]:x}" if i >= 0 and e < mapa[i][1] else "?"
    r = []
    for m in re.finditer(r"^z \d\s+sz\s+(\d+)\s+num\s+(\d+)\s+bt(.*)$", t, re.M): r.append((int(m[1]) * int(m[2]), int(m[1]), int(m[2]), [quem(int(e, 16)) for e in m[3].split()]))
    return sorted(r, reverse=True, key=lambda x: x[0])
for a in sorted(pathlib.Path(sys.argv[1]).glob("*.apk")):
    p = re.search(r"package: name='([\w.]+)'", subprocess.run([AAPT, "dump", "badging", str(a)], capture_output=True, text=True).stdout)[1]
    adb("install", "-r", "-g", str(a), limite=240); casa = f"am start -W -n {p}/{A}.MainActivity"; compila(p, a.stem, casa); sh(casa); time.sleep(7)
    for t in ("23", "23", "20 20 23"): sh(f"input keyevent {t}"); time.sleep(1.5)
    sh(casa); time.sleep(2); sh(f"am force-stop {p}"); veste(p); sh(casa); time.sleep(10); sh(f"am force-stop {p}")
    sh(casa); time.sleep(20)
    c(*["right"] * 5, *["left"] * 5, *["down"] * 5, *["up"] * 5); time.sleep(20)
    sh(f"kill -10 $(pidof {p})"); time.sleep(6)
    print(f"\n##### {a.stem}:", sh(f"dumpsys meminfo {p} | grep -E 'Native Heap|TOTAL PSS' | head -2").strip(), flush=True)
    sh("rm -f /data/local/tmp/n.txt; touch /data/local/tmp/n.txt; chmod 666 /data/local/tmp/n.txt"); sh(f"am dumpheap -n {p} /data/local/tmp/n.txt"); velho = -1
    for _ in range(40):
        time.sleep(2); n = int((sh("stat -c %s /data/local/tmp/n.txt").strip() or "0"))
        if n and n == velho: break
        velho = n
    adb("pull", "/data/local/tmp/n.txt", "/tmp/n.txt"); t = pathlib.Path("/tmp/n.txt").read_text(errors="replace"); r = le(t)
    if not r: print("sem anotação:", t[:900]); print(sh("logcat -d | grep -iE 'malloc|dumpheap|wrap' | tail -12")[:1800])
    tot = sum(x[0] for x in r); print(f"   {len(r)} caminhos, {tot // 1024} kB; em pedaços de mais de 200 kB: {sum(x[0] for x in r if x[1] > 200_000) // 1024} kB")
    por = collections.Counter()
    for s, _, _, q in r: por[next((x.split('+')[0] for x in q if not re.match(r"libc_malloc|libc\.so|libc\+\+|libandroid_support", x)), "?")] += s
    print(f"   do emulador: {por['libOpenglSystemCommon.so'] // 1024} kB; do launcher: {(tot - por['libOpenglSystemCommon.so']) // 1024} kB")
    print("   por biblioteca:", ", ".join(f"{k} {v // 1024} kB" for k, v in por.most_common(16)))
    for s, um, n, q in r[:34]: print(f"   {s // 1024:7} kB = {um:9} x {n:<4} {' < '.join(q[:9])}"[:330])
    sh(f"am force-stop {p}"); adb("uninstall", p)
