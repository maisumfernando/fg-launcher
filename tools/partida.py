"""A TV ainda liga? O que o launcher grava nela, e o que ele faz quando ela liga, não pode deixar uma TV presa.

CASO=desfaz: numa TV com HDMI-CEC, a pessoa mexe nos três seletores do HDMI e usa "Desfazer tudo". Os ajustes que não existiam antes voltavam como
texto vazio, e o Android 12 cai na hora. CASO=gravado: o mesmo texto vazio já guardado no disco, e a TV ligando. CASO=corrida: se ele chega ao disco
antes da queda. CASO=ajustes: um a um, em cada Android, com os outros ajustes do launcher. CASO=recusa: o que "Ao ligar a TV, abrir" não aceita.
CASO=reinicia: "Ao ligar a TV, abrir" com "Reiniciar a TV" escolhido.
CASO=apaga: o mesmo, com "Desligar a tela".
CASO=socorre: a 1.7 publicada já com um dos defeitos, e a versão nova chegando por cima.
VERSAO=conserto (ou conserto-1.8): os mesmos casos, com o esperado ao contrário: o ajuste volta a não existir, e a TV liga e fica ligada."""
import json, os, pathlib, re, subprocess, sys, time, xml.etree.ElementTree as ET
P = "com.fglauncher.app"; D = f"/data/data/{P}/files"; SERV = f"{P}/{P}.system.HelperService"; CASO = os.environ["CASO"]; SOCORRO = os.environ.get("SOCORRO", "1") == "1"; VERSAO = os.environ.get("VERSAO", "1.7"); CONSERTO = VERSAO.startswith("conserto")
OUT = pathlib.Path("telas"); OUT.mkdir(exist_ok=True); achados = []; t00 = time.time()
def roda(*a, limite=120):
    try: return subprocess.run(a, capture_output=True, text=True, errors="replace", timeout=limite).stdout
    except subprocess.TimeoutExpired: return ""
def adb(*a, limite=120): return roda("adb", *a, limite=limite)
def sh(c, limite=60): return adb("shell", c, limite=limite)
def diz(*a): print(f"[{time.time() - t00:5.0f}s]", *a, flush=True)
def achou(o): achados.append(o); diz("ACHADO:", o)
def foto(n):
    try: (OUT / f"{n}.png").write_bytes(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True, timeout=40).stdout)
    except subprocess.TimeoutExpired: pass
def tela():
    for _ in range(6):
        sh("rm -f /sdcard/t.xml; uiautomator dump /sdcard/t.xml"); x = sh("cat /sdcard/t.xml")
        if "<hierarchy" in x and "</hierarchy>" in x: return list(ET.fromstring(x[x.index("<hierarchy"):x.index("</hierarchy>") + 12]).iter("node"))
        time.sleep(1.5)
    return []
def textos(): return [t.strip() for n in tela() for t in (n.get("text"), n.get("content-desc")) if t and t.strip()]
def acha(regra, vezes=4):
    for _ in range(vezes):
        for n in tela():
            for t in (n.get("text"), n.get("content-desc")):
                if t and re.search(regra, t.strip(), re.I):
                    a = list(map(int, re.findall(r"\d+", n.get("bounds")))); return (a[0] + a[2]) // 2, (a[1] + a[3]) // 2
        time.sleep(1.5)
def toca(regra, vezes=4):
    p = acha(regra, vezes)
    if p: sh(f"input tap {p[0]} {p[1]}"); time.sleep(1.5)
    else: diz("   não achei", regra, "em", textos()[:40])
    return p is not None
def ligada(ate=300):
    """Espera o Android inteiro de pé."""
    fim = time.time() + ate
    while time.time() < fim:
        if sh("getprop sys.boot_completed", 15).strip() == "1" and "package:" in sh("pm path android", 15): return True
        time.sleep(2)
    return False
def raiz():
    """Só a versão de telefone deixa mexer no sistema do Android 11 em diante; a de TV recusa. Recém-ligado, ele demora a responder."""
    for _ in range(8):
        r = adb("root", limite=40).strip(); time.sleep(3); adb("wait-for-device", limite=200)
        if sh("id -u", 15).strip() == "0": return
        time.sleep(3)
    diz("sem acesso ao sistema:", r)
def reinicia(o):
    diz("desliga e liga:", o); adb("reboot"); time.sleep(12); adb("wait-for-device", limite=300); ok = ligada(260); time.sleep(8); raiz(); diz("   ligou" if ok else "   NÃO LIGOU"); return ok
def servidor(): return sh("pidof system_server", 15).strip()
def vigia(segundos, o):
    """Olha a TV de dois em dois segundos: quantas vezes o sistema dela cai, e se volta a ficar de pé."""
    q = []; antes = None; fim = time.time() + segundos; t0 = time.time(); paz = None
    while time.time() < fim:
        s = servidor(); b = sh("getprop sys.boot_completed; getprop init.svc.bootanim", 15).split()
        if s != antes: q.append((round(time.time() - t0), s or "sem sistema", b)); antes = s; paz = time.time()
        if s and b[:1] == ["1"] and time.time() - paz > 100: break
        time.sleep(1.5)
    n = len({x[1] for x in q if x[1] != "sem sistema"}) - 1
    diz(f"{o}: o sistema recomeçou {n} vezes em {round(time.time() - t0)} s", q[:60]); return n, servidor() != "" and sh("getprop sys.boot_completed", 15).strip() == "1" and paz is not None and time.time() - paz > 90
def quedas(o, n=26):
    r = adb("logcat", "-d", "-b", "all", "-v", "time", limite=90).splitlines(); k = [i for i, l in enumerate(r) if "FATAL EXCEPTION IN SYSTEM PROCESS" in l or "NumberFormatException" in l or "Failure starting system services" in l]
    diz(f"{o}: {len([i for i in k if 'FATAL' in r[i]])} quedas do sistema no registro")
    for l in r[k[0]:k[0] + n] if k else []: print("     ", l[:230], flush=True)
    diz("   partidas que o socorro do Android contou:", sum("rescue_note" in l for l in r))
    for l in [l for l in r if re.search(r"RescueParty|PackageWatchdog.*(?:boot|mitig)|rescue_level", l)][:24]: print("      socorro:", l[:230], flush=True)
    return k
API = 0
def comeca():
    global API
    ligada(200); raiz(); assert sh("id -u").strip() == "0", "sem acesso ao sistema: o teste não vale"
    if "leanback" not in sh("pm list features"): sh("wm size 1920x1080; wm density 320; locksettings set-disabled true; settings put secure immersive_mode_confirmations confirmed; settings put global hide_error_dialogs 1; settings put global heads_up_notifications_enabled 0; pm disable-user --user 0 com.google.android.gms"); time.sleep(8); sh("wm dismiss-keyguard")
    API = int(sh("getprop ro.build.version.sdk").strip())
    diz("Android", API, sh("getprop ro.build.fingerprint").strip(), "| CEC:", "hdmi.cec" in sh("pm list features"), "|", sh("service list | grep -i hdmi").strip(), "| peça:", sh("ls /vendor/bin/hw | grep -i cec; lshal 2>/dev/null | grep -i 'tv.cec\\|hdmi' | head -3").split())
    for k in CHAVES: print("     ", k, "=", repr(sh("settings get " + k.replace(":", " ")).strip()), flush=True)
CHAVES = ["global:hdmi_control_enabled", "global:hdmi_control_auto_device_off_enabled", "global:hdmi_control_auto_wakeup_enabled"]
OUTRAS = ["global:private_dns_mode", "global:private_dns_specifier", "secure:screensaver_components", "secure:screensaver_enabled", "secure:accessibility_captioning_enabled", "secure:match_content_frame_rate",
          "secure:high_text_contrast_enabled", "secure:accessibility_display_daltonizer", "secure:accessibility_display_daltonizer_enabled", "system:sound_effects_enabled", "system:screen_off_timeout", "system:font_scale"]
def le(k): return sh("settings get " + k.replace(":", " ")).rstrip("\r\n")
def instala(conf):
    adb("uninstall", P); r = adb("install", os.environ.get("APK", "/tmp/fg.apk"), limite=240); assert "Success" in r, r
    sh(f"am start -W -n {P}/.MainActivity"); time.sleep(5); sh(f"am force-stop {P}")
    c = {"onboarded": True, "language": "pt-BR", "motion": "REDUCED", "ambient": "LIVING", "wallMoves": False, "glass": 0, "calmAfter": 0, "updates": "MANUAL", **conf}
    pathlib.Path("/tmp/config.json").write_text(json.dumps(c)); adb("push", "/tmp/config.json", "/data/local/tmp/config.json")
    sh(f"cp /data/local/tmp/config.json {D}/config.json; rm -f {D}/config.anterior.json; chown $(stat -c %u:%g {D}) {D}/config.json; restorecon -R {D}; p=$(pidof {P}); [ -n \"$p\" ] && kill -9 $p")
    sh(f"appops set {P} SYSTEM_ALERT_WINDOW allow; appops set {P} WRITE_SETTINGS allow; appops set {P} ACCESS_RESTRICTED_SETTINGS allow; pm grant {P} android.permission.WRITE_SECURE_SETTINGS; settings put global hide_error_dialogs 1")
    sh(f"am start -W -n {P}/.MainActivity"); time.sleep(8); diz("a configuração valeu:", all(str(v) in sh(f"cat {D}/config.json") for v in conf.values() if isinstance(v, str)))
def chave_da_depuracao():
    """A chave que a pessoa autorizou na janela "Permitir a depuração?"."""
    roda("sh", "-c", "rm -f /tmp/ch /tmp/ch.pub; adb keygen /tmp/ch; openssl pkcs8 -topk8 -nocrypt -in /tmp/ch -outform DER -out /tmp/ch.der"); adb("push", "/tmp/ch.der", "/data/local/tmp/ch.der"); adb("push", "/tmp/ch.pub", "/data/local/tmp/ch.pub")
    sh(f"cp /data/local/tmp/ch.der {D}/chave-depuracao; chown $(stat -c %u:%g {D}) {D}/chave-depuracao; restorecon -R {D}; mkdir -p /data/misc/adb; cat /data/local/tmp/ch.pub >> /data/misc/adb/adb_keys; chown system:shell /data/misc/adb/adb_keys; chmod 640 /data/misc/adb/adb_keys; restorecon /data/misc/adb/adb_keys")
def ajustes(secao):
    """Abre os Ajustes do launcher na seção pedida, pela tela."""
    sh(f"am start -W -n {P}/.MainActivity -a android.intent.action.MAIN -c android.intent.category.HOME"); time.sleep(4)
    for _ in range(3):
        if acha(r"^Ajustes$", 2): toca(r"^Ajustes$", 1); time.sleep(3)
        if acha(r"^Aparência$|^Tela inicial$", 2): break
        # Pela barra do alto, com as setas: o penúltimo botão da direita.
        sh("input keyevent 19"); time.sleep(.6); [sh("input keyevent 22") for _ in range(10)]; sh("input keyevent 21"); sh("input keyevent 23"); time.sleep(4)
    for _ in range(12):
        if acha(rf"^{secao}$", 1): return toca(rf"^{secao}$", 1)
        rola(290)
    foto(f"{API}-sem-secao"); diz("sem a seção", secao, textos()[:50]); return False
def desce_ate(regra):
    for _ in range(26):
        if acha(regra, 1): return True
        sh("input keyevent 20"); time.sleep(.4)
    return False

def poe_hdmi(tv=False):
    """Dá à TV simulada a peça de HDMI-CEC que ela não tem."""
    if "hdmi.cec" not in sh("pm list features"):
        diz("a TV simulada vem sem o HDMI-CEC: põe a peça que as TVs de verdade têm"); sh("avbctl disable-verification; settings put global adb_enabled 1"); adb("disable-verity"); reinicia("para poder escrever no sistema"); diz(adb("remount").strip()[-200:])
        pathlib.Path("/tmp/cec.xml").write_text('<permissions><feature name="android.hardware.hdmi.cec" /></permissions>\n')
        # A peça é um programa pequeno que responde ao Android como o HDMI de uma TV: ver tools/partida_cec/Cec.java.
        pathlib.Path("/tmp/fgcec.rc").write_text("service fgcec /system/bin/app_process64 -Djava.class.path=/system/framework/fgcec.jar /system/bin Cec\n    class hal\n    user root\n    group root system\n    seclabel u:r:su:s0\n")
        pathlib.Path("/tmp/fgcec.xml").write_text('<manifest version="1.0" type="device"><hal format="hidl"><name>android.hardware.tv.cec</name><transport>hwbinder</transport><fqname>@1.0::IHdmiCec/default</fqname></hal></manifest>\n')
        if tv: sh("grep -q ro.hdmi.device_type /vendor/build.prop || echo ro.hdmi.device_type=0 >> /vendor/build.prop")
        PECAS = {"/tmp/cec.xml": "/vendor/etc/permissions/android.hardware.hdmi.cec.xml", "/tmp/fgcec.xml": "/vendor/etc/vintf/manifest/fgcec.xml", "/tmp/fgcec.rc": "/system/etc/init/fgcec.rc", "/tmp/fgcec.jar": "/system/framework/fgcec.jar"}
        def poe():
            for de, para in PECAS.items(): sh(f"mkdir -p {para.rsplit('/', 1)[0]}"); adb("push", de, para); sh(f"chmod 644 {para}; restorecon {para}")
            tem = sh("ls " + " ".join(PECAS.values())).split(); diz("peças no lugar:", tem); return all(x in tem for x in PECAS.values())
        # Em algumas versões, o sistema só aceita escrita depois de mais uma ligada.
        if not poe(): reinicia("de novo, para escrever"); diz(adb("remount").strip()[-200:]); poe() or diz("o sistema não aceitou a peça")
        adb("logcat", "-c"); bom = reinicia("com a peça"); comeca() if bom else (achou("com o CEC, sem tocar em nada, esta TV simulada já não liga: o teste não vale"), quedas("sem tocar em nada"), sys.exit(0))
    diz("a peça:", sh("getenforce").strip(), "|", sh("ps -A | grep -i app_process").strip(), "|", sh("lshal 2>/dev/null | grep -i tv.cec").strip()[:160], "|", sh("service list | grep -i hdmi").strip()); print("     ", sh("dumpsys hdmi_control | head -24"), flush=True)
def socorro(ligado):
    """O emulador vem com o socorro do Android desligado; as TVs, com ele ligado, a menos que o fabricante o tire."""
    sh(f"setprop persist.sys.disable_rescue {'false' if ligado else 'true'}; setprop persist.sys.enable_rescue {'true' if ligado else 'false'}")
GUARDA = "/data/system/users/0/settings_global.xml"
def no_disco(chave, valor):
    """Com o sistema parado, escreve um ajuste direto onde o Android o guarda (nulo: apaga). É como ele fica quando a gravação chega ao disco."""
    sh("stop"); time.sleep(5); sh(f"abx2xml {GUARDA} /data/local/tmp/g.xml 2>/dev/null || cp {GUARDA} /data/local/tmp/g.xml; chmod 644 /data/local/tmp/g.xml"); x = sh("cat /data/local/tmp/g.xml"); r = ET.fromstring(x[x.index("<settings"):x.rindex("</settings>") + 11])
    v = [e for e in r if e.get("name") == chave]
    for e in v: r.remove(e)
    if valor is not None: r.append(ET.Element("setting", {"id": str(max(int(e.get("id")) for e in r) + 1), "name": chave, "value": valor, "package": P}))
    pathlib.Path("/tmp/g.xml").write_bytes(b"<?xml version='1.0' encoding='UTF-8' standalone='yes' ?>\n" + ET.tostring(r)); adb("push", "/tmp/g.xml", "/data/local/tmp/g2.xml"); sh(f"cat /data/local/tmp/g2.xml > {GUARDA}; rm -f {GUARDA}.fallback")
    diz("no disco:", chave, "de", [e.get("value") for e in v], "para", repr(valor))
def disco(chave):
    x = sh(f"abx2xml {GUARDA} - 2>/dev/null || cat {GUARDA}"); m = re.search(rf'name="{chave}"[^>]*', x); return m and (re.findall(r' value="([^"]*)"', m.group(0)) or [None])[0]
def rola(x):
    sh(f"input swipe {x} 820 {x} 380 450"); time.sleep(1.2)
def rola_ate(regra, x):
    for _ in range(12):
        if acha(regra, 1): return True
        rola(x)
    return False

if CASO == "gravado":
    # O que acontece com a TV quando o texto vazio chega ao disco. Primeiro sem o socorro do Android, depois com ele.
    comeca(); poe_hdmi(tv=True)
    for chave in CHAVES[:1] + CHAVES[2:]:
        chave = chave.split(":")[1]
        for ligado in (False, True):
            raiz(); socorro(ligado); time.sleep(1); no_disco(chave, ""); adb("logcat", "-c"); diz(f"== {chave} em branco no disco, {'com' if ligado else 'sem'} o socorro do Android"); adb("reboot"); time.sleep(10); adb("wait-for-device", limite=300)
            n, paz = vigia(700 if ligado else 240, "ligando"); raiz(); quedas("ligando", 14); v = disco(chave); foto(f"{chave}-{int(ligado)}")
            achou(f"Android {API}: {chave} em branco no disco, {'com' if ligado else 'sem'} o socorro: o sistema caiu {n} vezes, e a TV {'voltou sozinha' if paz else 'NÃO ligou'}; no disco ficou {v!r}")
            if not paz: raiz(); no_disco(chave, None); adb("reboot"); time.sleep(10); adb("wait-for-device", limite=300); diz("CERTO: com o ajuste apagado, volta a ligar" if ligada(240) else "NÃO voltou nem com o ajuste apagado"); time.sleep(20)
    chave = CHAVES[1].split(":")[1]; raiz(); socorro(False); no_disco(chave, ""); adb("logcat", "-c"); adb("reboot"); time.sleep(10); adb("wait-for-device", limite=300); diz(f"== {chave} em branco: ligou" if ligada(240) else f"== {chave} em branco: NÃO ligou"); time.sleep(25); raiz(); s0 = servidor()
    sh("input keyevent 223"); time.sleep(12); s1 = servidor(); quedas("ao apagar a tela", 14); achou(f"Android {API}: {chave} em branco: a TV cai quando a pessoa a desliga ({s0} -> {s1})") if s0 != s1 else diz("CERTO: apagar a tela não derruba nada")
elif CASO == "corrida":
    # O sistema cai no instante em que o texto vazio é gravado. Ele chega ao disco antes disso? Com a TV folgada e com ela ocupada, como uma TV lenta.
    comeca(); poe_hdmi(); socorro(False); conta = {}
    for peso in (0, 0, 0, 6, 6, 6, 14, 14, 14, 14):
        raiz(); sh("settings put global hdmi_control_enabled 1"); time.sleep(4)
        for _ in range(peso): subprocess.Popen(["adb", "shell", "timeout 9 sh -c 'while :; do :; done'"], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        time.sleep(1.5 if peso else 0); s0 = servidor(); sh("settings put global hdmi_control_enabled ''"); time.sleep(7); v = disco("hdmi_control_enabled"); caiu = servidor() != s0; conta.setdefault(peso, []).append(v); diz(f"peso {peso}: caiu {caiu}; no disco {v!r}")
        if v == "": no_disco("hdmi_control_enabled", "1"); sh("start")
        time.sleep(12); ligada(200); time.sleep(12)
    achou(f"Android {API}: o que ficou no disco depois da queda, por peso: {conta}")
elif CASO == "desfaz":
    # Tudo pela tela, como a pessoa faz: mexe nos três seletores do HDMI e usa Desfazer tudo.
    comeca(); poe_hdmi(tv=True); socorro(SOCORRO); [sh("settings delete " + k.replace(":", " ")) for k in CHAVES[1:]]
    # Sem dizer nada, os três. "desligar": só o segundo. "existia": o primeiro já existia na TV, fica desligado, e o terceiro não existia.
    SO = os.environ.get("SO", ""); TRES = ("Controlar aparelhos HDMI juntos", "Desligar os aparelhos junto com a TV", "Ligar a TV quando um aparelho ligar")
    passos = {"desligar": [(TRES[1], 2)], "existia": [(TRES[0], 1), (TRES[2], 2)]}.get(SO) or [(x, 2) for x in TRES]
    if SO: sh("settings put global hdmi_control_enabled 1"); time.sleep(3)
    diz(SO or "os três", {k: le(k) for k in CHAVES}); instala({}); s0 = servidor(); adb("logcat", "-c")
    ok = ajustes("Entradas e HDMI")
    for nome, vezes in passos:
        for _ in range(vezes): ok = ok and rola_ate(nome, 1250) and toca(nome); time.sleep(1.5)
    foto(f"{API}-hdmi"); diz("depois de desligar e ligar os três:", {k: le(k) for k in CHAVES}, re.findall(r'"undo".*?\}', sh(f"cat {D}/config.json"), re.S), "| de pé:", servidor() == s0)
    s0 = servidor()
    # A lista das seções às vezes ainda está rolando quando recebe o toque: vai de novo.
    ok = ok and any(ajustes("Sistema") and rola_ate("Desfazer tudo o que mudei", 1250) for _ in range(3)); foto(f"{API}-sistema"); ok = ok and toca("Desfazer tudo o que mudei"); time.sleep(2); foto(f"{API}-pergunta"); ok = ok and toca("^Desfazer$"); time.sleep(.5)
    n, paz = vigia(260, "depois de Desfazer tudo"); quedas("depois de Desfazer tudo", 14); raiz(); v = {k: (le(k), disco(k.split(":")[1])) for k in CHAVES}; foto(f"{API}-depois"); caiu = servidor() != s0
    if not ok: achou("o caminho pela tela não chegou ao fim: o teste não vale")
    if caiu or not paz: achou(f"Android {API}, {VERSAO}: Desfazer tudo derrubou o sistema; {'voltou' if paz else 'NÃO voltou'}; agora e no disco: {v}")
    else: diz(f"Android {API}, {VERSAO}: Desfazer tudo não derrubou nada; agora e no disco: {v}")
    if CONSERTO: diz("CERTO: os três voltaram a não existir") if ok and not caiu and "" not in {x[0] for x in v.values()} else achou(f"o conserto não valeu: {v}")
    if paz:
        adb("logcat", "-c"); adb("reboot"); time.sleep(10); adb("wait-for-device", limite=300); n, paz = vigia(260, "ligando depois"); quedas("ligando depois", 14); achou(f"Android {API}, {VERSAO}: depois de Desfazer tudo, a TV caiu {n} vezes ao ligar e {'ligou' if paz else 'NÃO ligou'}") if n or not paz else diz("CERTO: depois disso, a TV liga")
        raiz(); s0 = servidor(); sh("input keyevent 223"); time.sleep(12); s1 = servidor(); achou(f"Android {API}, {VERSAO}: depois de Desfazer tudo, o sistema cai quando a pessoa desliga a TV") if s0 != s1 else diz("CERTO: desligar pelo controle não derruba nada"); quedas("ao desligar", 14)
elif CASO == "socorre":
    # Quem já tinha um dos defeitos na 1.7 publicada recebe a versão nova por cima: ela resolve sem a pessoa fazer nada, e o resto continua igual.
    comeca(); sh("setprop persist.adb.tcp.port 5555; settings put global adb_enabled 1; settings put global development_settings_enabled 1"); laco = API == 31
    # A peça do HDMI vem antes: reiniciar a TV simulada logo depois de instalar perdia a licença de ajustes protegidos.
    if not laco: poe_hdmi(tv=True)
    os.environ["APK"] = "/tmp/velha.apk"; instala({"startApp": "reboot" if laco else "", "theme": "acai", "helperOn": False}); guarda = lambda: json.loads(sh(f"cat {D}/config.json") or "{}"); antes = guarda()
    diz("instalada:", re.findall(r"versionCode=\d+", sh(f"dumpsys package {P}"))[:1])
    def ligou_ate(segundos):
        """Quantas vezes a TV ligou neste tempo."""
        fim = time.time() + segundos; vistas = []
        while time.time() < fim:
            u = sh("getprop sys.boot_completed; settings get global boot_count", 12).split()
            if len(u) == 2 and u[0] == "1" and u[1] not in vistas: vistas.append(u[1]); diz("   ligou, vez", u[1])
            time.sleep(1)
        return vistas
    if laco:
        chave_da_depuracao(); adb("logcat", "-c"); adb("reboot"); time.sleep(10); v = ligou_ate(260); achou("na 1.7 a TV não ficou reiniciando: o teste não vale") if len(v) < 3 else diz("na 1.7, reinicia sem parar, como se esperava:", v)
        # Entre uma volta e outra, a TV fica de pé por uns quarenta segundos.
        fim = time.time() + 420; entrou = False
        while time.time() < fim and not entrou:
            if sh("getprop sys.boot_completed", 12).strip() == "1": entrou = "Success" in adb("install", "-r", "/tmp/fg.apk", limite=100)
            time.sleep(1)
        diz("a versão nova entrou por cima, entre uma volta e outra:", entrou); time.sleep(90); ligada(200); raiz(); v = ligou_ate(420); achou(f"com a versão nova por cima, ainda reiniciou: {v}") if not entrou or len(v) != 1 else diz("CERTO: com a versão nova por cima, 7 minutos sem reiniciar")
        reinicia("mais uma vez, agora com a versão nova"); v = ligou_ate(240); achou(f"ligando com a versão nova, reiniciou: {v}") if len(v) != 1 else diz("CERTO: ligando de novo, ela fica ligada")
    else:
        # É o que o Desfazer tudo da 1.7 deixava: ver CASO=desfaz.
        [sh("settings put " + k.replace(":", " ") + " ''") for k in CHAVES]; time.sleep(4); diz("como a 1.7 deixava:", {k: (le(k), disco(k.split(":")[1])) for k in CHAVES}); print("       ", re.findall(r"WRITE_SECURE_SETTINGS: .*", sh(f"dumpsys package {P}")), flush=True); adb("logcat", "-c"); r = adb("install", "-r", "/tmp/fg.apk", limite=240); assert "Success" in r, r
        # Ninguém abre nada: o Android avisa o launcher de que ele mudou de versão, e basta.
        def retrato(o):
            diz(o, "| licença:", re.findall(r"WRITE_SECURE_SETTINGS: .*", sh(f"dumpsys package {P}")), "| processo:", sh(f"ps -A -o PID,ETIME,NAME | grep {P}").strip(), "| na frente:", sh("dumpsys window | grep -m1 mCurrentFocus").strip()[-90:]); foto(o.replace(" ", "-"))
            for l in [l for l in adb("logcat", "-d", "-v", "time").splitlines() if re.search(r"FG  |I/FG|W/FG|AndroidRuntime|Force stopping|Start proc.*fglauncher|Killing.*fglauncher|SettingsProvider|PACKAGE_REPLACED", l)][-22:]: print("       ", l[:230], flush=True)
        retrato("logo depois da troca"); time.sleep(35); retrato("35 s depois"); v = {k: le(k) for k in CHAVES}; sozinho = set(v.values()) == {"null"}; diz("sem ninguém abrir o launcher:", v)
        sh(f"am start -W -n {P}/.MainActivity"); time.sleep(24); retrato("depois de abrir"); v = {k: (le(k), disco(k.split(":")[1])) for k in CHAVES}
        diz("CERTO: o que estava em branco foi apagado", "sozinho" if sozinho else "ao abrir o launcher") if {x for y in v.values() for x in y} == {"null", None} else achou(f"o branco antigo ficou: {v}")
        reinicia("com a versão nova"); n, paz = vigia(160, "ligando com a versão nova"); achou("não ligou") if n or not paz else diz("CERTO: a TV liga"); raiz(); diz("depois:", {k: le(k) for k in CHAVES})
    depois = guarda(); ruins = [k for k in antes if k != "startApp" and depois.get(k) != antes[k]]; diz("instalada:", re.findall(r"versionCode=\d+", sh(f"dumpsys package {P}"))[:1]); achou(f"configurações que mudaram: {[(k, antes[k], depois.get(k)) for k in ruins][:5]}") if ruins or not depois else diz("CERTO: nenhuma configuração mudou")
elif CASO == "recusa":
    # O que não pode rodar sozinho ao ligar não se deixa escolher, e a pessoa lê por quê; o resto continua podendo.
    comeca(); instala({})
    for nome, quer in (("Reiniciar a TV", None), ("Desligar a tela", None), ("Calculadora", "calc")):
        ok = ajustes("Tela inicial") and rola_ate("^Ao ligar a TV, abrir$", 1250) and toca("^Ao ligar a TV, abrir$"); time.sleep(1.5); foto(f"{nome[:5]}-1-lista"); ok = ok and rola_ate(f"^{nome}$", 960); lugar = acha(f"^{nome}$", 1); foto(f"{nome[:5]}-2-achado")
        if lugar: sh(f"input tap {lugar[0]} {lugar[1]}"); time.sleep(.5); foto(f"{nome[:5]}-3-depois"); x = [t for t in textos() if "não pode ficar aqui" in t]
        time.sleep(3); g = (re.findall(r'"startApp": "([^"]*)"', sh(f"cat {D}/config.json")) or [None])[0]; diz(nome, "| chegou à lista:", bool(ok and lugar), "| guardado:", g, "| aviso:", lugar and x)
        diz(f"CERTO: {nome}: como devia") if ok and lugar and g == quer else achou(f"{VERSAO}: {nome}: guardado {g!r}, devia ser {quer!r}")
elif CASO == "ajustes":
    comeca()
    poe_hdmi()
    # O emulador vem com o socorro desligado; as TVs, com ele ligado, a menos que o fabricante o tire.
    sh(f"setprop persist.sys.disable_rescue {'false' if SOCORRO else 'true'}; setprop persist.sys.enable_rescue {'true' if SOCORRO else 'false'}")
    if not SOCORRO: None; diz("sem o socorro do Android, como nas TVs em que o fabricante o desliga")
    antes = {k: le(k) for k in CHAVES + OUTRAS}
    if SOCORRO:
        # 1. Tudo o mais que o launcher sabe mudar, em branco, sem o HDMI.
        diz("== os outros ajustes em branco"); adb("logcat", "-c"); s0 = servidor()
        for k in OUTRAS: sh("settings put " + k.replace(":", " ") + " ''")
        diz({k: le(k) for k in OUTRAS}); time.sleep(6); diz("o sistema seguiu de pé na hora:", servidor() == s0)
        if not reinicia("com os outros em branco"): achou(f"Android {API}: com os outros ajustes em branco a TV não liga"); quedas("outros")
        else: diz("CERTO: com os outros em branco a TV liga"); k = quedas("outros"); achou(f"Android {API}: os outros em branco derrubaram o sistema") if [1 for i in k] and servidor() != "" and "SYSTEM PROCESS" in adb("logcat", "-d") else None
        for k, v in antes.items():
            if k in OUTRAS: sh("settings delete " + k.replace(":", " ") if v == "null" else "settings put " + k.replace(":", " ") + f" '{v}'")
    # 2. O HDMI, como a pessoa faz: na tela do launcher publicado.
    diz("== o HDMI, pela tela do launcher"); instala({}); s0 = servidor(); adb("logcat", "-c")
    ok = ajustes("Entradas e HDMI") and desce_ate("Controlar aparelhos HDMI juntos")
    if ok: toca("Controlar aparelhos HDMI juntos"); time.sleep(2); foto(f"{API}-hdmi"); diz("depois de desligar:", {k: le(k) for k in CHAVES})
    if ok: toca("Controlar aparelhos HDMI juntos"); time.sleep(2); diz("depois de ligar de novo:", {k: le(k) for k in CHAVES})
    diz("o que o launcher guardou para desfazer:", re.findall(r'"undo".*?\}', sh(f"cat {D}/config.json"), re.S)); diz("o sistema seguiu de pé:", servidor() == s0)
    ok = ok and le(CHAVES[0]) in "01"
    if ok: ok = ajustes("Sistema") and desce_ate("Desfazer tudo o que mudei"); foto(f"{API}-sistema")
    if ok: toca("Desfazer tudo o que mudei"); time.sleep(2); foto(f"{API}-pergunta"); toca("^Desfazer$"); time.sleep(3)
    v = le(CHAVES[0]); diz("depois de Desfazer tudo:", repr(v), "| sistema:", s0, "->", servidor())
    if CONSERTO:
        achou(f"Android {API}: o conserto não apagou o ajuste: {v!r}") if v != "null" or not ok else diz("CERTO: o ajuste voltou a não existir")
        diz("o que sobrou para desfazer:", re.findall(r'"undo".*?\}', sh(f"cat {D}/config.json"), re.S))
    elif v not in ("",) or not ok:
        if servidor() == s0 and v != "": diz("o caminho pela tela falhou; grava o mesmo texto vazio por fora"); sh("settings put global hdmi_control_enabled ''")
    n, paz = vigia(620, "logo depois de desfazer"); quedas("logo depois"); foto(f"{API}-depois")
    if n > 0: achou(f"Android {API}: desfazer derrubou o sistema da TV {n} vezes; {'ela voltou sozinha' if paz else 'ela NÃO voltou'}; o ajuste ficou {le(CHAVES[0])!r}")
    else:
        diz("na hora, nada caiu"); adb("logcat", "-c"); adb("reboot"); time.sleep(12); adb("wait-for-device", limite=300); n, paz = vigia(620, "ligando com o ajuste em branco"); quedas("ligando"); foto(f"{API}-ligou")
        achou(f"Android {API}: com o ajuste em branco, a TV caiu {n} vezes ao ligar; {'ficou de pé' if paz else 'NÃO ficou de pé'}") if n > 0 or not paz else diz(f"CERTO: Android {API}: com o ajuste do HDMI em branco a TV liga")
    if CONSERTO and API != 31:
        # Quem desfez com a versão antiga ficou com o ajuste em branco: a nova o apaga ao abrir. No Android 12, escrever o branco já derruba o sistema.
        raiz(); [sh("settings put " + k.replace(":", " ") + " ''") for k in CHAVES]; sh(f"am force-stop {P}; am start -W -n {P}/.MainActivity"); time.sleep(16); v = {k: le(k) for k in CHAVES}
        diz("CERTO: o que estava em branco foi apagado ao abrir") if set(v.values()) == {"null"} else achou(f"Android {API}: o branco antigo ficou: {v}")
    # 3. O conserto: apagar o ajuste, em vez de deixá-lo em branco.
    if not CONSERTO and ligada(20):
        raiz(); sh("settings delete global hdmi_control_enabled"); diz("apagado:", le(CHAVES[0])); diz("CERTO: com o ajuste apagado, a TV liga" if reinicia("com o ajuste apagado") else "NÃO LIGOU com o ajuste apagado")
else:
    comeca(); acao = {"reinicia": "reboot", "apaga": "off"}[CASO]
    # Nas TVs, a depuração responde também à própria TV, e continua assim depois de reiniciar.
    sh("setprop persist.adb.tcp.port 5555; settings put global adb_enabled 1; settings put global development_settings_enabled 1")
    instala({"startApp": acao, "helperOn": CASO == "apaga"})
    if CASO == "reinicia":
        chave_da_depuracao()
    else: sh(f"settings put secure enabled_accessibility_services {SERV}; settings put secure accessibility_enabled 1"); time.sleep(4)
    if CONSERTO:
        # Quem tenta escolher de novo não consegue, e lê por quê; e o que já estava escolhido aparece como a tela inicial.
        # Com o assistente do launcher ligado, a interface não se descreve: para ler o que está escrito, ele sai e volta.
        if CASO == "apaga": sh("settings put secure enabled_accessibility_services ''"); time.sleep(2)
        nome = {"reinicia": "Reiniciar a TV", "apaga": "Desligar a tela"}[CASO]
        if ajustes("Tela inicial") and desce_ate("^Ao ligar a TV, abrir$"):
            foto(f"{API}-escolha"); toca("^Ao ligar a TV, abrir$"); time.sleep(2); certo = desce_ate(f"^{nome}$") and toca(f"^{nome}$"); foto(f"{API}-recusa"); x = [t for t in textos() if "não pode ficar aqui" in t]
            diz("CERTO: a escolha foi recusada, com o motivo:", x) if certo and x else achou(f"Android {API}: não vi a recusa de {nome}: {textos()[:40]}")
        if CASO == "apaga": sh(f"settings put secure enabled_accessibility_services {SERV}; settings put secure accessibility_enabled 1")
        time.sleep(2); diz("guardado:", re.findall(r'"startApp".*', sh(f"cat {D}/config.json")))
    n0 = le("global:boot_count"); diz("== a pessoa escolheu", acao, "em Ao ligar a TV, abrir; vezes que a TV já ligou:", n0); adb("logcat", "-c"); adb("reboot"); time.sleep(10)
    if CASO == "reinicia":
        fim = time.time() + 900; antes = None; q = []
        while time.time() < fim:
            u = sh("cut -d' ' -f1 /proc/uptime; getprop sys.boot_completed; settings get global boot_count; dumpsys window | grep -m1 mCurrentFocus", 12).split()
            if len(u) >= 3 and u[1] == "1" and u[2] != antes: antes = u[2]; q.append((round(time.time() - t00), "ligou, vez " + u[2], "aos " + u[0] + " s", u[-1][-50:])); diz(q[-1]); foto(f"{API}-vez-{u[2]}") if len(q) < 3 else None
            if len(q) >= 6: break
            time.sleep(.7)
        achou(f"Android {API}: com Reiniciar em Ao ligar, a TV reiniciou {max(0, len(q) - 1)} vezes em {round(time.time() - t00)} s, sem ninguém tocar: {q}") if len(q) > 2 else diz("CERTO: não reiniciou em série:" if CONSERTO else "não reiniciou em série:", q)
        if os.environ.get("SEGURO"):
            # A saída sem perder nada: no modo de segurança do Android, o que a pessoa instalou não roda. Ela desinstala o launcher pelos ajustes da TV.
            fim = time.time() + 240; pediu = False
            while time.time() < fim and not pediu:
                adb("root", limite=15); time.sleep(1); sh("setprop persist.sys.safemode 1", 10); pediu = sh("getprop persist.sys.safemode", 10).strip() == "1"
            diz("pediu o modo de segurança:", pediu); fim = time.time() + 200
            while time.time() < fim and sh("getprop ro.sys.safemode", 10).strip() != "1": time.sleep(1)
            seguro = sh("getprop ro.sys.safemode", 10).strip() == "1"; ligada(120); v0 = le("global:boot_count"); time.sleep(170); v1 = le("global:boot_count"); foto(f"{API}-seguro")
            diz("CERTO: no modo de segurança a TV fica ligada" if seguro and v0 == v1 != "" else "NÃO segurou", "| seguro:", seguro, "| ligou, vez:", v0, v1, "| launcher rodando:", sh(f"pidof {P}").strip() or "não")
            diz("desinstala, como nos ajustes da TV:", sh(f"pm uninstall {P}").strip()); reinicia("sem o launcher, fora do modo de segurança"); v0 = le("global:boot_count"); time.sleep(120); diz("CERTO: sem o launcher, a TV fica ligada" if v0 == le("global:boot_count") else "NÃO: continua reiniciando", "| seguro:", sh("getprop ro.sys.safemode").strip() or "não")
    else:
        adb("wait-for-device", limite=300); ligada(260); raiz(); acesa = lambda: "mWakefulness=Awake" in sh("dumpsys power | grep mWakefulness=", 15); linha = []
        for _ in range(40): linha.append(int(acesa())); time.sleep(1)
        diz("ao ligar, a tela (1 acesa, 0 apagada), por segundo:", linha); foto(f"{API}-apagada")
        for vez in range(3):
            sh("input keyevent 224"); t0 = time.time(); linha = []
            while time.time() - t0 < 25: linha.append(int(acesa())); time.sleep(1)
            diz(f"a pessoa aperta o botão de ligar ({vez + 1}):", linha)
            if linha[0:1] == [1] and 0 in linha: achou(f"Android {API}, {VERSAO}: a tela apagou sozinha {linha.index(0)} s depois de a pessoa ligar a TV")
        for l in [l for l in adb("logcat", "-d", "-s", "FG:I").splitlines()][-25:]: print("     ", l[:200], flush=True)
print("\n==== ACHADOS ====\n" + ("\n".join(achados) or "nenhum"), flush=True)
