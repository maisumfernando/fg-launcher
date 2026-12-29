"""O botão Início que se perde. A TV desliga o assistente do controle com outro aplicativo aberto, ou fecha o launcher à força, como fazem as limpezas de memória de
algumas marcas. Aqui se vê que ele volta sozinho, que o Início volta com ele, que com uma TV teimosa não se briga, e que quem o desligou nos ajustes é respeitado."""
import sys; sys.path.insert(0, "tools"); from mao import *
SERV = f"{P}/{P}.system.HelperService"; print("Android", API, flush=True); calma(); instala(); sh(f"pm grant {P} android.permission.WRITE_SECURE_SETTINGS; settings delete global fg_conta_fechadas"); com(); assistente(True); c = Controle(); time.sleep(3)
OUTRO = "com.android.vending"; TELA = sh(f"cmd package resolve-activity --brief -c android.intent.category.LEANBACK_LAUNCHER {OUTRO}").strip().splitlines()[-1]
if "/" not in TELA: OUTRO = "com.google.android.youtube.tv"; TELA = sh(f"cmd package resolve-activity --brief -c android.intent.category.LEANBACK_LAUNCHER {OUTRO}").strip().splitlines()[-1]
print("o outro aplicativo:", TELA)
def ligado(): return SERV in sh("settings get secure enabled_accessibility_services")
def tira(): sh("settings put secure enabled_accessibility_services ''; settings put secure accessibility_enabled 0")
def espera(fn, s):
    t = time.time()
    while time.time() - t < s:
        if fn(): return round(time.time() - t, 1)
        time.sleep(.7)
def outro(): sh(f"am start -W -n {TELA}"); time.sleep(5)
def fg(): return [l.split("): ", 1)[-1][:150] for l in adb("logcat", "-d", "-s", "FG:*").splitlines() if "beginning" not in l][-6:]
def inicio(): c.aperta("inicio"); return espera(lambda: frente() == P, 12)
adb("logcat", "-c"); outro(); print("na frente:", frente()); tira(); t = espera(ligado, 12); vale(t is not None, f"a TV desligou o assistente, e ele volta sozinho em {t} s"); time.sleep(3)
s = inicio(); vale(s is not None, f"e o Início leva ao launcher, sem ninguém o abrir antes ({s} s)"); print("   ", fg(), flush=True)
adb("logcat", "-c"); outro(); n = 0
for _ in range(6): tira(); n += espera(ligado, 7) is not None
vale(1 <= n <= 3, f"com uma TV que insiste, ele tenta poucas vezes e para ({n} em 6)"); print("   ", fg(), flush=True)
sh(f"am start -W -n {P}/.MainActivity"); vale(espera(ligado, 12) is not None, "aberto de novo, o launcher o religa, como antes")
# Quem desliga nas telas de ajustes sabe o que quis. O launcher recomeça, para a conta das voltas recomeçar também.
com(helperOn=True); assistente(True); print("o assistente está de pé:", espera(lambda: "HelperService" in sh("dumpsys accessibility | grep -i 'bound services'") or "fglauncher" in sh("dumpsys accessibility | grep -i -A3 'bound services'"), 15)); sh("am start -W -a android.settings.SETTINGS"); time.sleep(5); q = frente(); adb("logcat", "-c"); tira(); vale(espera(ligado, 8) is None, f"desligado com os ajustes da TV na frente ({q}), ele não volta por cima da pessoa"); print("   ", fg(), flush=True)
# A TV que fecha o launcher à força.
sh(f"am start -W -n {P}/.MainActivity"); vale(espera(ligado, 12) is not None, "e, aberto de novo, o launcher o traz de volta"); time.sleep(4); print("    na configuração:", guardado().get("helperOn")); sh("settings put global fg_conta_fechadas 1")
if API >= 30:
    for i in (1, 2): outro(); sh(f"am force-stop {P}"); time.sleep(62 if i == 1 else 3); sh(f"am start -W -n {P}/.MainActivity"); vale(espera(ligado, 12) is not None, f"fechado à força, vez {i}: aberto de novo, o assistente volta")
    v = espera(lambda: any("está fechando o launcher" in x for x in textos()), 40); foto(f"inicio-{API}-fechado"); vale(v is not None, f"e ele conta à pessoa que é a TV que o fecha: {textos()[:14]}")
    sh("input keyevent 4"); time.sleep(2); sh(f"am force-stop {P}"); sh(f"am start -W -n {P}/.MainActivity"); time.sleep(16); vale(not any("está fechando o launcher" in x for x in textos()), "uma vez só")
    print("   ", [l.strip()[:160] for l in sh(f"dumpsys activity exit-info {P} | grep -E 'reason=|description='").splitlines()][:8])
fim("inicio")
