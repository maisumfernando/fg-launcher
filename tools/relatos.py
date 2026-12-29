"""Relatos de quem usa: o launcher que cai várias vezes seguidas não perde o que a pessoa personalizou, e a liberação de uma vez só termina mesmo quando o
Android encerra o launcher no meio, como faz no 11."""
import sys; sys.path.insert(0, "tools"); from mao import *
def tem(x): return any(x in v for v in textos())
def pid(): return sh(f"pidof {P}").strip()
def espera(f, s=20):
    t = time.time()
    while time.time() - t < s:
        if f(): return True
        time.sleep(.5)
    return False
def abre(s=6): sh(f"am start -W -n {P}/.MainActivity"); time.sleep(s)
def derruba(): antes = pid(); sh(f"am crash {P}"); espera(lambda: pid() != antes, 8); time.sleep(.6)
def vai(alvo, tecla="baixo", vezes=30):
    for _ in range(vezes):
        if alvo in foco(): return True
        c.aperta(tecla, gap=.25)
    return False
def alto(alvo): c.aperta("cima", "cima"); time.sleep(.6); return vai(alvo, "esq", 8) or vai(alvo, "dir", 9)
def ajustes(): alto("Ajustes"); c.aperta("ok"); time.sleep(3)
calma(); instala(); c = Controle(); parte = sys.argv[1] if len(sys.argv) > 1 else "tudo"
GUARDADAS = "As suas configurações estão guardadas"; DELE = dict(theme="cafe", favorites=["com.android.settings"], bar=["tool:calc", "net", "cameras", "settings"], names={"com.android.settings": "Meus ajustes"}, cameraLive=True, glass=60)
def dele(j): return all(j.get(k) == v for k, v in DELE.items() if k not in ("glass", "cameraLive"))

# ---- Quedas
com(**DELE); abre(9); base = guardado(); vale(dele(base), f"o que a pessoa arrumou está gravado: {sorted(base)[:12]}")
# Numa tela opcional, quantas forem: nada muda.
for i in range(4):
    sh(f"am start -W -n {P}/.MainActivity"); time.sleep(4); alto("Câmeras"); c.aperta("ok"); time.sleep(3); na = sh("dumpsys activity activities | grep -m1 ResumedActivity").strip()[-60:]; vale("CameraActivity" in na, f"a tela da câmera está na frente: {na}"); derruba()
abre(8); j = guardado(); vale(dele(j) and not tem(GUARDADAS), f"quatro quedas na tela da câmera não mudam nada: {j.get('bar')}, tema {j.get('theme')}"); foto(f"relatos-{API}-1-camera")
# Ao abrir, três vezes: volta mais leve, com o que é da pessoa, e oferece o resto de volta.
time.sleep(4); sh(f"am force-stop {P}")
for i in range(3): sh(f"am start -W -n {P}/.MainActivity"); time.sleep(3); derruba()
abre(12); j = guardado(); foto(f"relatos-{API}-2-leve"); vale(espera(lambda: tem(GUARDADAS), 15), f"três quedas ao abrir: a janela conta e oferece {textos()[:14]}"); vale(dele(j), f"tema, favoritos, nomes e botões continuam: {j.get('bar')}, {j.get('theme')}, {j.get('names')}"); vale(j.get("ambient") == "PLAIN" and not j.get("cameraLive", True), "e o que pesa ficou desligado")
vale("Voltar ao que era" in foco() or vai("Voltar ao que era", "cima", 4), f"o foco começa na resposta: {foco()!r}"); c.aperta("ok"); time.sleep(4); j = guardado(); foto(f"relatos-{API}-3-voltou"); vale(dele(j) and j.get("ambient") != "PLAIN" and j.get("cameraLive") is not False, f"tudo volta a ser como era: {j.get('ambient')}")
sh(f"am force-stop {P}"); abre(10); vale(not tem(GUARDADAS), "e não pergunta de novo")
# Quem perdeu tudo numa versão antiga acha o que era seu.
sh(f"am force-stop {P}"); adb("shell", f"run-as {P} sh -c 'cp files/config.json files/config.falhou.json; echo 1 > files/recuperado; echo \"{{}}\" > files/config.json; rm -f files/config.anterior.json'"); com(onboarded=True); abre(12); foto(f"relatos-{API}-4-antiga"); vale(espera(lambda: tem(GUARDADAS), 15), f"a configuração que a 1.7 deixou de lado é oferecida: {textos()[:14]}")
c.aperta("ok"); time.sleep(4); vale(dele(guardado()), "e volta inteira")
# Uma configuração que a TV não deixa abrir não é trocada pela de fábrica sem antes ficar guardada.
sh(f"am force-stop {P}"); adb("shell", f"run-as {P} sh -c 'rm -f files/config.anterior.json files/recuperado; chmod 000 files/config.json'"); adb("logcat", "-c"); sh(f"am start -W -n {P}/.MainActivity"); time.sleep(8); c.aperta("ok"); time.sleep(3)
ha = sh(f"run-as {P} ls -l files/"); vale("config.falhou.json" in ha, "o arquivo que não abriu ficou guardado: " + " | ".join(x[-46:] for x in ha.splitlines() if "config" in x or "recup" in x)); print("   ", [x[-150:] for x in adb("logcat", "-d", "-s", "FG:W").splitlines() if "não abriu" in x][:5])
com(onboarded=True); abre(12); foto(f"relatos-{API}-4-ilegivel"); vale(espera(lambda: tem(GUARDADAS), 15), f"e é oferecido de volta: {textos()[:14]}"); c.aperta("ok"); time.sleep(4); vale(dele(guardado()), "inteiro")

# ---- Liberar tudo de uma vez: as dez da lista, também quando o Android encerra o launcher ao dar a licença de instalar
PERTO = ["BLUETOOTH_CONNECT", "BLUETOOTH_SCAN"] if API >= 31 else ["ACCESS_FINE_LOCATION"]
# Nas TVs de verdade a depuração atende na porta 5555. A TV simulada do Android 11 só atende por dentro: sem isto, nem existe a quem pedir.
def porta(): return "5555" in sh("ss -ltn 2>/dev/null | grep 5555")
if not porta(): print("abre a porta 5555:", adb("tcpip", "5555").strip()); time.sleep(6); adb("wait-for-device"); time.sleep(2); print("agora:", porta(), sh("getprop service.adb.tcp.port").strip()); c = Controle()
print("Android", API, "depuração:", sh("getprop service.adb.tcp.port; getprop ro.adb.secure; settings get global adb_enabled").split())
def revoga(*q): sh(f"am force-stop {P}; " + "; ".join(f"pm revoke {P} android.permission.{x}" for x in q))
def tudo_revogado():
    revoga(*PERTO, "RECORD_AUDIO", "READ_TV_LISTINGS", "WRITE_SECURE_SETTINGS", *(["READ_EXTERNAL_STORAGE", "WRITE_EXTERNAL_STORAGE"] if API < 30 else []))
    sh("; ".join(f"appops set {P} {x} default" for x in ("REQUEST_INSTALL_PACKAGES", "MANAGE_EXTERNAL_STORAGE", "SYSTEM_ALERT_WINDOW", "WRITE_SETTINGS", "GET_USAGE_STATS")) + f"; dumpsys deviceidle whitelist -{P}; cmd notification disallow_listener {P}/{P}.system.NoticeService"); assistente(False)
def conta():
    m = re.search(r"(\d+) de (\d+) liberadas", " | ".join(textos())); return (int(m[1]), int(m[2])) if m else None
def aceita():
    """A janela da TV que pergunta se permite a depuração: marca "sempre" e aceita, como a pessoa faria."""
    t = tela(); caixa = next((n for n in t if n.get("checkable") == "true" and re.search("(?i)always|sempre", n.get("text") or "")), None)
    if caixa is None: return False
    foto(f"relatos-{API}-pergunta")
    def toca(n): a = lado(n); sh(f"input tap {(a[0] + a[2]) // 2} {(a[1] + a[3]) // 2}"); time.sleep(.8)
    if caixa.get("checked") != "true": toca(caixa)
    ok = next((n for n in tela() if re.fullmatch("(?i)allow|ok|permitir", n.get("text") or "")), None); print("a TV pergunta:", caixa.get("text"), "|", ok.get("text") if ok is not None else None)
    if ok is not None: toca(ok)
    return True
def libera(s=120):
    t = time.time()
    while time.time() - t < s:
        if tem("Tudo liberado"): return True
        if not aceita() and any(x in foco() for x in ("Continuar", "Tentar de novo")): c.aperta("ok")
        time.sleep(1.5)
    return False
# A de ficar por cima dos outros aplicativos o emulador já dá a quem é instalado com -g, sem dizer "allow": quem a confere é a contagem do launcher.
def faltam(): return [x for x in (*PERTO, "RECORD_AUDIO", "READ_TV_LISTINGS", "WRITE_SECURE_SETTINGS") if f"android.permission.{x}: granted=true" not in sh(f"dumpsys package {P}")] + [x for x in ("WRITE_SETTINGS", "GET_USAGE_STATS", "REQUEST_INSTALL_PACKAGES", "MANAGE_EXTERNAL_STORAGE") if "allow" not in sh(f"appops get {P} {x}")]
def conte():
    """O que a TV respondeu sobre os arquivos: sem isto, não se sabe se ela recusou ou se o pedido não chegou."""
    if "MANAGE_EXTERNAL_STORAGE" in faltam(): print("arquivos:", sh(f"appops get {P} MANAGE_EXTERNAL_STORAGE; appops set {P} MANAGE_EXTERNAL_STORAGE allow; appops get {P} MANAGE_EXTERNAL_STORAGE; appops get --uid {P} MANAGE_EXTERNAL_STORAGE").split("\n")); sh(f"appops set {P} MANAGE_EXTERNAL_STORAGE default")
def matou(): return [l[-150:] for l in adb("logcat", "-d").splitlines() if "Killing" in l and P in l and "force stop" not in l and "stop com.fg" not in l][:4]

def sozinho():
    """A TV simulada do Android 11 não deixa o launcher falar com a própria depuração. O que se prova nela é o que só acontece no 11: a licença encerra o launcher
    no meio, o pedido segue sem ele, a TV o traz de volta, e a janela reabre de onde parou. O pedido é o do próprio código, dado aqui pelo mesmo usuário."""
    molde = re.search(r'suspend fun ask\(\) = sh\("(.*)"\)\n', open("app/src/main/java/com/fglauncher/app/system/Tv.kt", encoding="utf-8").read())[1]
    for licenca in ("REQUEST_INSTALL_PACKAGES", "MANAGE_EXTERNAL_STORAGE"):
        sh(f"appops set {P} {licenca} default"); com(); antes = pid(); hora = sh("date +%s").strip() + "000"
        adb("shell", f"run-as {P} sh -c 'cat > shared_prefs/placa.xml'", entra=f"<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n    <string name=\"liberando\">all|{hora}</string>\n</map>\n".encode())
        pedido = re.sub(r"(?<!\\)\$me", P, molde.replace("${step.command}", f"appops set {P} {licenca} allow")).replace("\\$", "$").replace('\\"', '"'); sh(pedido); time.sleep(3.5); print(licenca, "encerrou o launcher:", antes != pid(), matou())
        vale("allow" in sh(f"appops get {P} {licenca}"), f"{licenca} dada, mesmo com o launcher encerrado"); vale(espera(lambda: P in sh("dumpsys window | grep mCurrentFocus")), "a TV traz o launcher de volta")
        if antes != pid(): vale(espera(lambda: tem("Liberar tudo de uma vez"), 25), f"e a janela reabre de onde parou: {textos()[:12]}")
        foto(f"relatos-{API}-14-{licenca[:7].lower()}")
if API == 30 and not porta(): adb("logcat", "-c"); sozinho(); fim("relatos"); sys.exit()

# O primeiro uso, do zero, só com o controle.
# O launcher lembra em que passo do primeiro uso a pessoa estava, e uma prova de antes já andou nele.
tudo_revogado(); sh(f"am force-stop {P}; run-as {P} rm -f shared_prefs/placa.xml"); com(onboarded=False, favorites=[]); adb("logcat", "-c"); time.sleep(2); c.aperta("ok"); time.sleep(2); c.aperta("ok"); time.sleep(3); n0 = conta(); foto(f"relatos-{API}-5-primeiro"); vale(n0 is not None and n0[1] == 10 and n0[0] <= 1, f"no primeiro uso, {n0} liberadas")
vale(vai("Liberar tudo de uma vez", "cima", 6), f"o foco está em liberar tudo: {foco()!r}"); antes = pid(); c.aperta("ok"); time.sleep(2); foto(f"relatos-{API}-6-janela"); vale(tem("Ouvir pelo celular"), "a janela diz antes para que serve a de microfone")
ok = libera(); depois = pid(); foto(f"relatos-{API}-7-fim"); print("o Android encerrou o launcher no meio:", antes != depois, matou()); vale(ok, f"termina e diz que está tudo liberado: {textos()[:16]}"); conte(); vale(not faltam(), f"e nada ficou faltando: {faltam()}"); vale(not tem("A TV não aceitou"), "a TV aceitou todas")
vai("Manter ligada", "dir", 2); c.aperta("ok"); time.sleep(2.5); n1 = conta() if espera(lambda: conta() == (10, 10), 12) else conta(); foto(f"relatos-{API}-8-dez"); vale(n1 == (10, 10) and tem("Está tudo liberado"), f"a tela do primeiro uso mostra {n1}")

# Quem já configurou na 1.7 tem oito: completa as duas que faltam sem refazer os passos.
revoga(*PERTO, "RECORD_AUDIO"); com()
# Encerrar o launcher à força, como a prova faz, desliga o assistente: numa TV de verdade ele continua ligado.
assistente(True); ajustes(); vai("Privacidade"); c.aperta("dir"); time.sleep(1); vale(vai("Permissões do launcher") and "8/10" in foco(), f"Ajustes mostram oito: {foco()!r}"); c.aperta("ok"); time.sleep(1.5); foto(f"relatos-{API}-9-oito")
vale(vai("Liberar as que faltam", "baixo", 14) or vai("Liberar as que faltam", "esq", 2), f"há um botão para o que falta: {foco()!r}"); c.aperta("ok"); t = time.time(); ok = libera(60); print(f"levou {time.time() - t:.0f} s"); foto(f"relatos-{API}-10-completou"); vale(ok and not faltam(), f"completa sozinho: {faltam()}")
c.aperta("voltar"); time.sleep(1); c.aperta("voltar"); time.sleep(1.5); vale("10/10" in " ".join(textos()), f"e Ajustes passam a mostrar 10/10: {foco()!r}"); foto(f"relatos-{API}-11-dez")

# A conexão avançada, que no Android 11 sumia da tela e não ativava.
sh(f"am force-stop {P}; pm revoke {P} android.permission.WRITE_SECURE_SETTINGS; appops set {P} REQUEST_INSTALL_PACKAGES default; appops set {P} MANAGE_EXTERNAL_STORAGE default; run-as {P} rm -f files/chave-depuracao"); com(); adb("logcat", "-c")
antes = pid(); ajustes(); vai("Avançado"); c.aperta("dir"); time.sleep(1)
vale(vai("Conexão avançada", "cima", 8) or vai("Conexão avançada"), f"chega à conexão avançada: {foco()!r}"); foto(f"relatos-{API}-12-avancado"); c.aperta("ok"); time.sleep(3)
ok = libera(); depois = pid(); foto(f"relatos-{API}-13-fim"); print("o Android encerrou o launcher no meio:", antes != depois, matou()); vale(ok, f"termina e diz que está tudo liberado: {textos()[:16]}"); vale(not faltam(), f"tudo dado: {faltam()}")
vai("Manter ligada", "dir", 2); c.aperta("ok"); time.sleep(1.5); sh(f"am force-stop {P}"); abre(12); vale(not tem("Liberar tudo de uma vez") and not tem("Tudo liberado"), "aberto de novo, a janela não insiste")
fim("relatos")
