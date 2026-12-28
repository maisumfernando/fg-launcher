"""A TV desligada e ligada pelo controle: ela dorme e acorda, sem reiniciar. O painel rápido não abre sozinho, o launcher volta ao lugar dele com ou sem o
assistente, e o aplicativo escolhido em "Ao ligar a TV, abrir" abre. No Android 14, o Google TV põe uma janela dele na frente ao desligar: era ela que abria o painel."""
import os, sys; sys.path.insert(0, "tools"); from mao import *
X = "com.google.android.apps.tv.launcherx"; Y = "com.google.android.youtube.tv"; AJ = "com.android.tv.settings"
def fg(): return [l.split("): ", 1)[-1][:150] for l in adb("logcat", "-d", "-s", "FG:I").splitlines() if "beginning" not in l and "sem as teclas" not in l]
def dorme(s): sh("input keyevent 223"); time.sleep(s)
def acorda(s=9): sh("input keyevent 224"); time.sleep(s)
def painel(): t = textos(); return "Escurecer" in " ".join(t) and "Adormecer" in " ".join(t)
def casa(v): sh(f"cmd package set-home-activity {P + '/.MainActivity' if v else X + '/.home.HomeActivity'}"); time.sleep(2)
def abre(): sh(f"am start -W -n {P}/.MainActivity"); time.sleep(4)
calma(); sh("svc power stayon false"); instala(); print("Android", API, "Google TV", X in sh("pm list packages"), flush=True)
com(); assistente(True); ENGRENAGEM = engrenagem(); c = Controle(ENGRENAGEM)
for h in (False, True):
    casa(h)
    for s in (3, 14):
        abre(); adb("logcat", "-c"); dorme(s); acorda(); q = f"tela inicial {'nossa' if h else 'da TV'}, {s} s desligada"
        vale(frente() == P, f"{q}: o launcher está na frente ({frente()})"); vale(not painel(), f"{q}: o painel não abriu sozinho"); print("   ", fg()[-8:], flush=True); foto(f"amanhecer-{API}-{int(h)}-{s}")
# Com um aplicativo na frente, ligar a TV não abre painel nenhum.
abre(); sh(f"am start -W -n {AJ}/.MainSettings"); time.sleep(4); adb("logcat", "-c"); dorme(6); acorda(); vale(not painel(), f"desligada dentro dos ajustes: sem painel, na frente {frente()}"); print("   ", fg()[-8:]); foto(f"amanhecer-{API}-ajustes")
# Um painel que ficou aberto não está mais lá quando a TV liga.
abre(); sh("input keyevent 82"); time.sleep(3); a = painel(); dorme(5); acorda(); vale(a and not painel(), f"o painel aberto antes de desligar ({a}) não reaparece")
# O Google TV só mostra a janela dele quando não é ele a tela inicial escolhida; a engrenagem continua abrindo o nosso.
# A leitura da tela, logo acima, desliga o assistente por um instante: sem esta espera, a tecla às vezes chegava antes de ele voltar.
time.sleep(7); c.aperta(ENGRENAGEM) if c.p else sh("input keyevent 83")
for _ in range(6):
    time.sleep(2)
    if painel(): break
vale(painel(), "a engrenagem ainda abre o painel do launcher") or (print("   ", fg()[-8:], frente()), foto(f"amanhecer-{API}-engrenagem")); sh("input keyevent 4"); time.sleep(1)
# ---- Sem o assistente ----
assistente(False); sh(f"appops set {P} GET_USAGE_STATS allow"); casa(False); abre(); adb("logcat", "-c"); dorme(10); acorda(12); vale(frente() == P, f"sem o assistente, ligar a TV ainda mostra o launcher ({frente()})"); print("   ", fg()[-8:], flush=True); foto(f"amanhecer-{API}-sem")
# ---- Ao ligar a TV, abrir ----
if Y in sh("pm list packages"):
    com(startApp=f"app:{Y}"); assistente(True); casa(True); time.sleep(3)
    for modo in ("com", "sem"):
        assistente(modo == "com"); abre(); adb("logcat", "-c"); dorme(8); acorda(12); vale(frente() == Y, f"{modo} o assistente, o aplicativo escolhido abre ao ligar ({frente()})"); print("   ", fg()[-6:], flush=True); foto(f"amanhecer-{API}-abre-{modo}")
    assistente(True); abre(); dorme(1); acorda(8); vale(frente() == P, f"a tela só piscou: nada abre ({frente()})")
    abre(); adb("logcat", "-c"); dorme(8); sh(f"am start -n {AJ}/.MainSettings"); acorda(10); vale(frente() == AJ, f"quem ligou a TV por outro aplicativo fica nele ({frente()})"); print("   ", fg()[-6:], flush=True)
    abre(); sh("am start -n com.android.systemui/.Somnambulator"); time.sleep(6); sh("input keyevent 4"); time.sleep(7); vale(frente() == P, f"a proteção de tela não conta como desligar ({frente()})")
    # Da tomada: o aparelho reinicia de verdade.
    for modo in ("com", "sem"):
        assistente(modo == "com"); casa(True); abre(); time.sleep(2); c.p and c.p.kill(); subprocess.run(["adb", "reboot"], timeout=60); time.sleep(20); subprocess.run(["adb", "wait-for-device"], timeout=240)
        for _ in range(60):
            if sh("getprop sys.boot_completed").strip() == "1": break
            time.sleep(3)
        for _ in range(20):
            time.sleep(4)
            if frente() == Y: break
        vale(frente() == Y, f"da tomada, {modo} o assistente, o aplicativo escolhido abre ({frente()})"); print("   ", fg()[-8:], flush=True); foto(f"amanhecer-{API}-tomada-{modo}")
        # E a pessoa que viu o aplicativo abrir e volta ao launcher fica nele.
        time.sleep(5); abre(); time.sleep(12); vale(frente() == P, f"e não abre de novo sozinho ({frente()})")
fim("amanhecer")
