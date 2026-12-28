"""O botão de voz do controle: quem o atende é o assistente da TV, e a resposta dele, que no Google TV pode aparecer no aplicativo da tela de fábrica, fica na tela."""
import sys; sys.path.insert(0, "tools"); from mao import *
X = "com.google.android.apps.tv.launcherx"; BUSCA, VOZ, ASSIST = 217, 582, 583
def log(): return [l.split(None, 1)[-1][-200:] for l in adb("logcat", "-d", "-v", "time", "-s", "FG:I", "FGJANELA:I", "FGTECLA:I").splitlines() if "beginning" not in l]
calma(); instala(); c = Controle(BUSCA, VOZ, ASSIST); com(); assistente(True)
print("Android", API, "assistente:", sh("settings get secure assistant; settings get secure voice_interaction_service").split(), "| atendem:", re.findall(r"^\s+name=(\S+)", sh("cmd package query-activities -a android.intent.action.ASSIST"), re.M), "| Google:", "katniss" in sh("pm list packages"))
def abre(): sh(f"am start -W -n {P}/.MainActivity"); time.sleep(4)
# ---- O botão de voz com o launcher na frente. Alguns controles o chamam de "busca", e o launcher o tomava para si.
tem = sh("settings get secure assistant").strip() not in ("", "null") or "katniss" in sh("pm list packages") or "name=" in sh("cmd package query-activities -a android.intent.action.ASSIST")
for n, k in (("busca", BUSCA), ("voz", VOZ), ("assistente", ASSIST)):
    abre(); adb("logcat", "-c"); c.aperta(k, segura=.15); time.sleep(5); foto(f"voz-{API}-{n}"); t = " ".join(textos()); nossa = "Buscar" in foco() or "Digite" in t; print(f"{n}: na frente {frente()} | {foco()!r} | {log()[-6:]}")
    if n == "busca": vale(nossa != tem, f"o botão {'chama o assistente da TV' if tem else 'abre a busca do launcher, porque esta TV não tem assistente'}: busca do launcher aberta: {nossa}")
    c.aperta("voltar"); time.sleep(1.5)
# ---- As telas do aplicativo de fábrica em que o assistente responde
if X in sh("pm list packages"):
    casas = re.findall(r"^\s+name=(\S+)", sh(f"cmd package query-activities -p {X} -a android.intent.action.MAIN -c android.intent.category.HOME"), re.M)
    telas = sorted(set(re.findall(rf"{re.escape(X)}/([\w.$]+)", sh(f"dumpsys package {X}")))); print(len(telas), "telas:", telas[:80])
    print("raiz:", adb("root").strip()[-60:]); time.sleep(3); adb("wait-for-device"); time.sleep(2)
    alvos = [t for t in telas if re.search("(?i)entity|gemini|deeplink|search|detail|chat|assist", t) and not any(t in h or h.endswith(t) for h in casas)][:5]; print("respostas para imitar:", alvos)
    ficou = 0
    for t in alvos:
        abre(); adb("logcat", "-c"); r = sh(f"am start -n {X}/{t}").strip()[-120:]; time.sleep(6); sem = frente(); a = [x[-90:] for x in log() if "FGJANELA" in x or "FG " in x][-3:]
        abre(); adb("logcat", "-c"); c.aperta(VOZ, segura=.15); time.sleep(1.5); sh(f"am start -n {X}/{t}"); time.sleep(6); com_voz = frente(); foto(f"voz-{API}-tela-{t.split('.')[-1]}"); b = [x[-110:] for x in log() if "FGJANELA" in x or "I/FG" in x][-4:]
        print(f"{t}\n   sem falar: {sem} {a} {r if 'rror' in r else ''}\n   depois de falar: {com_voz} {b}")
        if "resposta do assistente" in " ".join(log()): ficou += 1; vale(com_voz == X, f"{t} fica na tela depois do botão de voz"); c.aperta("inicio"); time.sleep(3); vale(frente() == P, f"e Início volta ao launcher ({frente()})")
    print("telas imitadas:", ficou)
fim("voz")
