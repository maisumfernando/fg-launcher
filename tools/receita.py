"""A receita da compilação: anda pelo launcher como uma pessoa e anota que partes do código são usadas de verdade. Com ela, o Android deixa pronto só o
que importa, em vez de tudo: a abertura e a navegação ficam rápidas, e a memória e o tempo de preparo caem. A lista vai para app/src/main/baseline-prof.txt.
Uso: receita.py <apk sem encolher>"""
import base64, gzip, io, re, subprocess, sys, tarfile, time
from comparar import A, AAPT, Controle, adb, sh, veste
APK = sys.argv[1]; P = re.search(r"package: name='([\w.]+)'", subprocess.run([AAPT, "dump", "badging", APK], capture_output=True, text=True).stdout)[1]
for x in ("settings put secure immersive_mode_confirmations confirmed", "settings put global hide_error_dialogs 1", "settings put global heads_up_notifications_enabled 0", "svc power stayon true"): sh(x)
for _ in range(8):
    adb("root"); time.sleep(4); adb("wait-for-device")
    if sh("id -u").strip() == "0": break
API = int(sh("getprop ro.build.version.sdk") or 31); print(sh("id"), API, flush=True)
if "leanback" not in sh("pm list features"): sh("wm size 1920x1080; wm density 320; settings put system accelerometer_rotation 0; settings put system user_rotation 0"); time.sleep(4)
c = Controle(); print(adb("install", "-r", "-g", APK, limite=240).strip()[-20:]); casa = f"am start -W -n {P}/{A}.MainActivity"; CUR = f"/data/misc/profiles/cur/0/{P}/primary.prof"
sh(casa); time.sleep(12)
for t in ("23", "23", "20 20 23"): sh(f"input keyevent {t}"); time.sleep(2)
# O que as bibliotecas já trazem pronto sai da conta: aqui só vale o que foi usado.
print(sh(f"ls -lZ /data/misc/profiles/cur/0/{P}/ /data/misc/profiles/ref/{P}/ 2>&1; ls -l /apex/com.android.art/bin/profman /system/bin/profman 2>&1; getprop | grep -iE 'usejit|jitprof|dalvik.vm.ps'"), flush=True)
sh(f"am force-stop {P}; cmd package compile --reset {P}; [ -f {CUR} ] && truncate -s 0 {CUR}; [ -f /data/misc/profiles/ref/{P}/primary.prof ] && truncate -s 0 /data/misc/profiles/ref/{P}/primary.prof"); regras = {}
PROFMAN = (sh("ls /apex/com.android.art/bin/profman /system/bin/profman 2>/dev/null").split() or ["profman"])[0]
def guarda(nome):
    print(sh(f"am broadcast -a androidx.profileinstaller.action.SAVE_PROFILE -n {P}/androidx.profileinstaller.ProfileInstallReceiver 2>&1 | tail -1; kill -10 $(pidof {P}) 2>&1").strip()[-120:]); time.sleep(4); onde = re.search(r"package:(\S+)", sh(f"pm path {P}"))[1]
    # Do Android 13 em diante, o próprio sistema escreve a lista; antes, só quem é dono da TV do teste.
    if API >= 33: diz = sh(f"cmd package dump-profiles --dump-classes-and-methods {P} 2>&1", 200); t = sh(f"cat /data/misc/profman/{P}*.txt", 200) or diz
    else: t = sh(f"{PROFMAN} --dump-classes-and-methods --profile-file={CUR} --apk={onde} --dex-location={onde} 2>&1", 200)
    n = 0
    for l in t.splitlines():
        if m := re.match(r"([HSP]*)(L\S+)$", l.strip()): regras[m[2]] = "".join(sorted(set(regras.get(m[2], "")) | set(m[1]), key="HSP".index)); n += 1
    print(f"{nome}: {n} linhas, {len(regras)} ao todo", flush=True)
    open("/tmp/receita.txt", "w").write("\n".join(f + k for k, f in sorted(regras.items())))
    if n < 100: print(t[:1500], sh(f"ls -lZ {CUR}; {PROFMAN} --dump-only --profile-file={CUR} 2>&1 | head -c 600; logcat -d | grep -iE 'profile|jit' | tail -12"), flush=True)
def alto(n): sh(casa); time.sleep(1.2); c(*["up"] * 7, gap=.12); c(*["left"] * 7, *["right"] * n, gap=.12); c("ok", gap=2)
SERV = f"{P}/{A}.system.HelperService"
for fundo in ("LIVING", "PHOTO"):
    veste(P, fundo)
    for _ in range(3): sh(f"am force-stop {P}"); sh(casa); sh(f"settings put secure enabled_accessibility_services {SERV}; settings put secure accessibility_enabled 1"); time.sleep(9)
    guarda(f"abertura, {fundo}")
    assert regras, "a lista não está sendo gravada"
    for _ in range(3): c(*["right"] * 6, *["left"] * 6, *["down"] * 5, *["up"] * 5, gap=.12)
    c("right", hold=1.2, gap=.3); c("left", hold=1.2, gap=.3); guarda("início")
    for _ in range(3): c("menu", gap=.8); c(*["down"] * 4, "right", "left", *["up"] * 4, gap=.15); c("back", gap=.5)
    c("menu", gap=.8); c("ok", gap=2); c("back", gap=.6); c("back", gap=.5); guarda("painel")
for _ in range(2): alto(4); [(c("right", gap=.3), c(*["down"] * 9, *["up"] * 9, gap=.1), c("back", gap=.3), c("down", gap=.2)) for _ in range(9)]; c("back", "back", gap=.5)
guarda("ajustes")
alto(1); c(*["down"] * 6, *["right"] * 5, *["down"] * 4, *["up"] * 10, gap=.15); c("back", "back", gap=.5)
sh(casa); time.sleep(1); c(*["up"] * 7, gap=.12); c("down", gap=.3); c(*["right"] * 16, gap=.08); c("ok", gap=2); c(*["right"] * 4, *["down"] * 6, *["up"] * 6, gap=.12); c("ok", hold=.9, gap=1.5); c("back", "back", gap=.5); guarda("galeria e aplicativos")
alto(0); c("back", gap=.6); alto(2); time.sleep(1); c("back", gap=.6)
for x, teclas in (("ui.tools.ToolsActivity", ["down"] * 4 + ["up"] * 4), ("desk.DesktopActivity", ["ok"] + ["down", "right", "down", "left"] * 3)): sh(f"am start -W -n {P}/{A}.{x}"); time.sleep(4); c(*teclas, gap=.25); c("back", "back", gap=.6)
sh(casa); time.sleep(1); sh("am start -W -a android.settings.SETTINGS"); time.sleep(3); sh(casa); time.sleep(3); guarda("o resto")
# O número de uma função sem nome muda de uma compilação para outra: vale para todas as daquela classe.
soltas = set(); saida = {}
for k, f in regras.items():
    k2 = re.sub(r"(\$\$(?:ExternalSynthetic\w*?|InternalSynthetic\w*?))\d+;", r"\1**;", k); saida[k2] = "".join(sorted(set(saida.get(k2, "")) | set(f), key="HSP".index))
meu = sum(k.startswith("Lcom/fglauncher") for k in saida); print(len(saida), "regras;", meu, "do launcher;", collections_ := {f: sum(v == f for v in saida.values()) for f in set(saida.values())})
b = "\n".join(f + k for k, f in sorted(saida.items())).encode(); open("/tmp/receita.txt", "w").write("\n".join(f + k for k, f in sorted(regras.items()))); o = io.BytesIO(); t = tarfile.open(fileobj=o, mode="w:gz"); i = tarfile.TarInfo("receita.txt"); i.size = len(b); t.addfile(i, io.BytesIO(b)); t.close()
z = base64.b64encode(o.getvalue()).decode(); print("===SONDA==="); print("\n".join(z[i:i + 8000] for i in range(0, len(z), 8000))); print("===FIM===")
