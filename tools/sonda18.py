"""Sondagem para a 1.8, sem aprovar nem reprovar: o que a TV mostra ao acordar, e o que os aplicativos de vídeo contam ao Android."""
import sys; sys.path.insert(0, "tools"); from mao import *
print("Android", API, sh("getprop ro.build.fingerprint").strip(), flush=True)
def log(*t): return [l.split(None, 1)[-1][-260:] for l in adb("logcat", "-d", "-v", "time", "-s", *[f"{x}:I" for x in t]).splitlines() if "beginning" not in l]
def acordado(): return re.findall(r"mWakefulness=(\w+)", sh("dumpsys power | grep mWakefulness="))
calma(); sh("svc power stayon false"); instala(); com(); assistente(True); time.sleep(3)
print("telas iniciais:", re.findall(r"^\s+name=(\S+)", sh("cmd package query-activities -a android.intent.action.MAIN -c android.intent.category.HOME"), re.M))
print("painéis:", re.findall(r"^\s+name=(\S+)", sh("cmd package query-activities -a com.google.android.apps.tv.launcherx.DASHBOARD") + sh("cmd package query-activities -a com.android.tv.action.OPEN_NOTIFICATIONS_PANEL"), re.M))
def abre(): sh(f"am start -W -n {P}/.MainActivity"); time.sleep(4)
for casa in (False, True):
    if casa: print("como tela inicial:", sh(f"cmd package set-home-activity {P}/.MainActivity").strip())
    for n, dorme in enumerate((3, 12, 45)):
        abre(); adb("logcat", "-c"); sh("input keyevent 223"); time.sleep(dorme); print("dormiu:", acordado(), frente()); sh("input keyevent 224"); time.sleep(9)
        print(f"casa={casa} acordou depois de {dorme} s:", acordado(), "na frente", frente()); print("  " + "\n  ".join(log("FG", "FGJANELA", "FGTECLA", "ActivityTaskManager"))[-3500:], flush=True); foto(f"{API}-acorda-{int(casa)}-{n}")
# ---- Uma janela qualquer da tela inicial da TV, sem ninguém pedir ----
X = "com.google.android.apps.tv.launcherx"
if X in sh("pm list packages"):
    d = sh(f"dumpsys package {X}"); telas = sorted(set(re.findall(rf"{re.escape(X)}/([\w.$]+)", d))); print(len(telas), "telas do launcherx:", telas[:90])
    ex = re.findall(r"^\s+name=(\S+)", sh(f"cmd package query-activities -p {X} -a android.intent.action.VIEW") + sh(f"cmd package query-activities -p {X} -a android.intent.action.MAIN"), re.M); print("abertas:", ex)
    for t in dict.fromkeys(ex):
        if "Home" in t: continue
        abre(); adb("logcat", "-c"); print(t, sh(f"am start -n {X}/{t}").strip()[-160:]); time.sleep(6); print("  ", frente(), "|", log("FG", "FGJANELA")[-6:]); foto(f"{API}-janela-{t.split('.')[-1]}"); sh("input keyevent 4"); time.sleep(1)
# ---- Os aplicativos de vídeo ----
print("continuar assistindo:", sh("content query --uri content://android.media.tv/watch_next_program")[:3000]); print("canais de prévia:", sh("content query --uri content://android.media.tv/preview_program --projection _id:title:package_name")[:2500])
Y = "com.google.android.youtube.tv"
if Y in sh("pm list packages"):
    print("YouTube", re.findall(r"versionName=(\S+)", sh(f"dumpsys package {Y}"))[:2]); print(sh(f"cmd package resolve-activity --brief -a android.intent.action.VIEW -d 'https://www.youtube.com/watch?v=aqz-KE-bpKQ' {Y}"), sh(f"cmd package query-activities --brief -a android.intent.action.SEARCH {Y}"))
    for n, u in (("video", "https://www.youtube.com/watch?v=aqz-KE-bpKQ"), ("busca", "https://www.youtube.com/results?search_query=big+buck+bunny")):
        sh(f"am start -a android.intent.action.VIEW -d '{u}' {Y}"); time.sleep(35); foto(f"{API}-youtube-{n}"); m = sh("dumpsys media_session"); print(n, frente(), "\n".join(l for l in m.splitlines() if re.search("package=|metadata|state=|active=", l))[:2500], flush=True)
        c = Controle() if n == "video" else c; c.aperta("ok"); time.sleep(20); foto(f"{API}-youtube-{n}-2"); print("\n".join(l for l in sh("dumpsys media_session").splitlines() if re.search("package=|metadata|state=", l))[:2500], flush=True)
print("quedas:", quedas()[:3]); open("/tmp/resultado.txt", "w").write("PUBLICACAO VIVA\n")
