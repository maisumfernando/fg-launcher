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
# ---- A janela de verdade do assistente, onde a TV tem uma: por cima do launcher, ela dura o mesmo que por cima de outro aplicativo.
def ouvindo(): return any("katniss" in b.split("\n")[0] and re.search("isVisible=true|isOnScreen=true", b) for b in sh("dumpsys window windows").split("Window #")[1:])
def dura(ate=9):
    adb("logcat", "-c"); c.aperta(VOZ, segura=.15); t0 = time.time(); abriu = fechou = 0
    while time.time() - t0 < ate:
        if ouvindo(): abriu = abriu or time.time(); fechou = time.time()
        elif abriu and time.time() - fechou > 1.5: break
        time.sleep(.3)
    c.aperta("voltar"); time.sleep(1.5); return round(fechou - abriu, 1) if abriu else 0
if "katniss" in sh("pm list packages"):
    sh("am start -W -a android.settings.SETTINGS"); time.sleep(3); fora = dura(); abre(); casa = dura(); print(f"a janela do assistente: {fora} s por cima dos ajustes da TV, {casa} s por cima do launcher")
    if fora > 1: vale(casa >= min(fora, 7) - 2, f"o assistente fica na tela por cima do launcher ({casa} s, e {fora} s em outro aplicativo)")
# ---- As telas do aplicativo de fábrica em que o assistente responde
if X in sh("pm list packages"):
    casas = re.findall(r"^\s+name=(\S+)", sh(f"cmd package query-activities -p {X} -a android.intent.action.MAIN -c android.intent.category.HOME"), re.M)
    telas = sorted(set(re.findall(rf"{re.escape(X)}/([\w.$]+)", sh(f"dumpsys package {X}")))); print(len(telas), "telas:", telas[:80])
    print("raiz:", adb("root").strip()[-60:]); time.sleep(3); adb("wait-for-device"); time.sleep(2)
    alvos = [t for t in telas if re.search("(?i)entity|gemini|deeplink|search|detail|chat|assist", t) and not any(t in h or h.endswith(t) for h in casas)][:5]; print("respostas para imitar:", alvos)
    ficou = 0
    for t in alvos:
        # Imitada, sem o pedido que o assistente faria, a tela pode se fechar sozinha. Só vale julgar a que fica aberta sem o launcher por perto.
        assistente(False); sh("am start -W -a android.settings.SETTINGS"); time.sleep(2); sh(f"am start -n {X}/{t}"); time.sleep(6); sozinha = frente(); assistente(True); time.sleep(4)
        if sozinha != X: print(f"{t}: fecha sozinha, mesmo sem o assistente do controle (na frente: {sozinha})"); continue
        abre(); adb("logcat", "-c"); r = sh(f"am start -n {X}/{t}").strip()[-120:]; time.sleep(6); sem = frente(); a = [x[-90:] for x in log() if "FGJANELA" in x or "FG " in x][-3:]
        abre(); adb("logcat", "-c"); c.aperta(VOZ, segura=.15); time.sleep(1.5); sh(f"am start -n {X}/{t}"); time.sleep(6); com_voz = frente(); foto(f"voz-{API}-tela-{t.split('.')[-1]}"); b = [x[-110:] for x in log() if "FGJANELA" in x or "I/FG" in x][-4:]
        print(f"{t}\n   sem falar: {sem} {a} {r if 'rror' in r else ''}\n   depois de falar: {com_voz} {b}")
        if "resposta do assistente" in " ".join(log()): ficou += 1; vale(com_voz == X, f"{t} fica na tela depois do botão de voz"); c.aperta("inicio"); time.sleep(3); vale(frente() == P, f"e Início volta ao launcher ({frente()})")
    print("telas imitadas:", ficou)
fim("voz")
