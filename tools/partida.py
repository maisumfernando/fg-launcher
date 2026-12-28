"""A TV ainda liga? O que o launcher grava nela, e o que ele faz quando ela liga, não pode deixar uma TV presa.

CASO=ajustes: numa TV com HDMI-CEC, a pessoa mexe em "Controlar aparelhos HDMI juntos" e depois usa "Desfazer tudo". Os ajustes que não existiam
antes voltam como texto vazio; aqui se vê o que cada Android faz com isso, na hora e na próxima vez que liga.
CASO=reinicia: "Ao ligar a TV, abrir" com "Reiniciar a TV" escolhido.
CASO=apaga: o mesmo, com "Desligar a tela".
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
def ajustes(secao):
    """Abre os Ajustes do launcher na seção pedida, pela tela."""
    sh(f"am start -W -n {P}/.MainActivity -a android.intent.action.MAIN -c android.intent.category.HOME"); time.sleep(4)
    for _ in range(3):
        if acha(r"^Ajustes$", 2): toca(r"^Ajustes$", 1); time.sleep(3)
        if acha(r"^Aparência$|^Tela inicial$", 2): break
        # Pela barra do alto, com as setas: o penúltimo botão da direita.
        sh("input keyevent 19"); time.sleep(.6); [sh("input keyevent 22") for _ in range(10)]; sh("input keyevent 21"); sh("input keyevent 23"); time.sleep(4)
    for _ in range(26):
        if acha(rf"^{secao}$", 1): return toca(rf"^{secao}$", 1)
        sh("input keyevent 20"); time.sleep(.4)
    foto(f"{API}-sem-secao"); diz("sem a seção", secao, textos()[:50]); return False
def desce_ate(regra):
    for _ in range(26):
        if acha(regra, 1): return True
        sh("input keyevent 20"); time.sleep(.4)
    return False

if CASO == "ajustes":
    comeca()
    if "hdmi.cec" not in sh("pm list features"):
        diz("a TV simulada vem sem o HDMI-CEC: põe a peça que as TVs de verdade têm"); sh("avbctl disable-verification; settings put global adb_enabled 1"); adb("disable-verity"); reinicia("para poder escrever no sistema"); diz(adb("remount").strip()[-200:])
        pathlib.Path("/tmp/cec.xml").write_text('<permissions><feature name="android.hardware.hdmi.cec" /></permissions>\n')
        # A peça é um programa pequeno que responde ao Android como o HDMI de uma TV: ver tools/partida_cec/Cec.java.
        pathlib.Path("/tmp/fgcec.rc").write_text("service fgcec /system/bin/app_process64 -Djava.class.path=/system/framework/fgcec.jar /system/bin Cec\n    class hal\n    user root\n    group root system\n    seclabel u:r:su:s0\n")
        pathlib.Path("/tmp/fgcec.xml").write_text('<manifest version="1.0" type="device"><hal format="hidl"><name>android.hardware.tv.cec</name><transport>hwbinder</transport><fqname>@1.0::IHdmiCec/default</fqname></hal></manifest>\n')
        PECAS = {"/tmp/cec.xml": "/vendor/etc/permissions/android.hardware.hdmi.cec.xml", "/tmp/fgcec.xml": "/vendor/etc/vintf/manifest/fgcec.xml", "/tmp/fgcec.rc": "/system/etc/init/fgcec.rc", "/tmp/fgcec.jar": "/system/framework/fgcec.jar"}
        def poe():
            for de, para in PECAS.items(): sh(f"mkdir -p {para.rsplit('/', 1)[0]}"); adb("push", de, para); sh(f"chmod 644 {para}; restorecon {para}")
            tem = sh("ls " + " ".join(PECAS.values())).split(); diz("peças no lugar:", tem); return all(x in tem for x in PECAS.values())
        # Em algumas versões, o sistema só aceita escrita depois de mais uma ligada.
        if not poe(): reinicia("de novo, para escrever"); diz(adb("remount").strip()[-200:]); poe() or diz("o sistema não aceitou a peça")
        adb("logcat", "-c"); bom = reinicia("com a peça"); comeca() if bom else (achou("com o CEC, sem tocar em nada, esta TV simulada já não liga: o teste não vale"), quedas("sem tocar em nada"), sys.exit(0))
    diz("a peça:", sh("getenforce").strip(), "|", sh("ps -A | grep -i app_process").strip(), "|", sh("lshal 2>/dev/null | grep -i tv.cec").strip()[:160], "|", sh("service list | grep -i hdmi").strip()); print("     ", sh("dumpsys hdmi_control | head -24"), flush=True)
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
        # A chave que a pessoa autorizou na janela "Permitir a depuração?".
        roda("sh", "-c", "rm -f /tmp/ch /tmp/ch.pub; adb keygen /tmp/ch; openssl pkcs8 -topk8 -nocrypt -in /tmp/ch -outform DER -out /tmp/ch.der"); adb("push", "/tmp/ch.der", "/data/local/tmp/ch.der"); adb("push", "/tmp/ch.pub", "/data/local/tmp/ch.pub")
        sh(f"cp /data/local/tmp/ch.der {D}/chave-depuracao; chown $(stat -c %u:%g {D}) {D}/chave-depuracao; restorecon -R {D}; mkdir -p /data/misc/adb; cat /data/local/tmp/ch.pub >> /data/misc/adb/adb_keys; chown system:shell /data/misc/adb/adb_keys; chmod 640 /data/misc/adb/adb_keys; restorecon /data/misc/adb/adb_keys")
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
