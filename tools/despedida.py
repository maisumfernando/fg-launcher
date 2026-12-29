"""O assistente do controle é desligado muitas vezes, com o filtro de luz quente na tela e a TV ocupada: o launcher não pode cair junto. No Android 13 e no 14, a TV
manda um recado a cada janela quando o assistente sai, e uma janela que se fechou antes de o recado chegar derrubava o launcher inteiro. A mesma prova roda antes com
este mesmo aplicativo sem o conserto (antes.apk, montado na rodada), para saber se ela enxerga o defeito."""
import os, sys; sys.path.insert(0, "tools"); from mao import *
ANTES = "app/build/outputs/apk/subir/antes.apk"; LUZ = dict(helperOn=True, warmth=60, homeGuard=True)
calma(); sh("svc power stayon true"); print("Android", API, flush=True)
def sinal(s, p): sh(f"run-as {P} kill -{s} {p}")
def rodadas(n, nome):
    """Desliga e liga o assistente; na metade das vezes, com o launcher sem fôlego, para os recados chegarem todos juntos."""
    adb("logcat", "-c"); caiu = 0
    for i in range(n):
        p = (sh(f"pidof {P}").split() or [""])[0]
        if p and i % 2: sinal("STOP", p); sh("settings put secure enabled_accessibility_services ''"); time.sleep(.5); sinal("CONT", p)
        else: sh("settings put secure enabled_accessibility_services ''")
        time.sleep(1.1); q = (sh(f"pidof {P}").split() or [""])[0]
        if p and q != p: caiu += 1; print(f"   {i + 1}: o launcher caiu ({'com a TV ocupada' if i % 2 else 'à vontade'})", flush=True); sh(f"am start -W -n {P}/.MainActivity"); time.sleep(3)
        sh(f"settings put secure enabled_accessibility_services '{SERV}'; settings put secure accessibility_enabled 1"); time.sleep(2.2 if i % 3 else 7.5)
    l = adb("logcat", "-d", "-s", "AndroidRuntime:E"); onde = sorted(set(re.findall(r"at (android\.view\.ViewRootImpl\.\w+|com\.fglauncher[\w.$]+)", l)))[:6]
    print(f"{nome}: caiu {caiu} de {n} vezes; {onde}", flush=True); return caiu
def prepara(apk=None):
    instala(apk) if apk else instala(); com(**LUZ); assistente(True); time.sleep(8)
if os.path.exists(ANTES):
    print("== sem o conserto", flush=True); prepara(ANTES); antes = rodadas(20, "sem o conserto")
    # Só no 13 e no 14 o Android tem o defeito. Na prova de hoje ele tem de aparecer, senão ela não prova nada.
    if API in (33, 34): vale(antes > 0, f"a prova enxerga o defeito: sem o conserto, o launcher cai ({antes} de 20)")
print("== esta versão", flush=True); prepara(); foto(f"despedida-{API}-luz")
n = rodadas(50, "esta versão"); vale(n == 0, f"o launcher não cai quando a TV desliga o assistente ({n} de 50)")
time.sleep(8); vale("label=" in sh("dumpsys accessibility | grep -A3 'Bound services'"), "o assistente está de volta"); print("   ", [l.split('): ', 1)[-1][:140] for l in adb("logcat", "-d", "-s", "FG:W").splitlines() if "despedida" in l][:3])
j = int(sh(f"dumpsys window windows | grep -c 'package={P} '").strip() or 0); vale(j <= 6, f"nenhuma janela ficou para trás ({j})"); fim("despedida")
