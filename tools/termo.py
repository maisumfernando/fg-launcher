"""O termo de uso dentro do launcher: aparece uma vez, para quem instala e para quem vem de uma versão sem ele; o foco começa no texto; ler, aceitar e recusar só com o
controle; quem aceita segue com tudo como estava; quem recusa vai para a tela original da TV e não é trazido de volta; e ele nunca passa por cima de outro aplicativo.
Com IDIOMAS=1, as duas telas em cada idioma."""
import os, sys; sys.path.insert(0, "tools"); from mao import *
import glob
TITULO = "Termo de uso e isenção de responsabilidade"; ACEITO = "Li e aceito"; NOMES = ["Natureza do aplicativo", "Instalação voluntária", "Riscos", "Cuidados prévios", "Responsabilidade do usuário", "Isenção do autor", "Serviços de terceiros", "Aceitação", "Lei aplicável"]
print("Android", API, flush=True); calma(); instala(); sh("settings put global fg_termo 1; svc power stayon false; settings put system screen_off_timeout 1800000"); c = Controle()
def fala(l):
    """O que cada texto diz neste idioma, com o do idioma de base por baixo."""
    base = {"es-MX": "es-419", "es-AR": "es-419", "es-ES": "es-419", "en-GB": "en-US", "fr-CA": "fr-FR"}.get(l); d = {}
    for x in (base, l):
        f = pathlib.Path(f"app/src/main/assets/i18n/{x}.json"); f.exists() and d.update(json.loads(f.read_text()))
    return lambda k: d.get(k, k)
def esquece(): sh(f"am force-stop {P}"); sh(f"run-as {P} rm -f shared_prefs/termo.xml")
def guardou(): return sh(f"run-as {P} cat shared_prefs/termo.xml")
def abre(cat="LEANBACK_LAUNCHER"): sh(f"am start -W -a android.intent.action.MAIN -c android.intent.category.{cat} -n {P}/.MainActivity"); time.sleep(5)
def tem(x, t=None): return any(x in v for v in t or textos())
def espera(fn, s=20):
    t = time.time()
    while time.time() - t < s:
        if fn(): return True
        time.sleep(1)
    return False
def desce_ate(rotulo, vezes=40):
    """Desce como quem lê, e guarda tudo o que passou pela tela."""
    vistos = []
    for i in range(vezes):
        t = tela(); vistos += textos(t); f = foco_de(t)
        if rotulo in f: return i, vistos
        c.aperta("baixo"); time.sleep(.35)
    return None, vistos
def foco_de(t): n = focado(t); return nome(n) if n is not None else ""
def registro(): return [l.split("): ", 1)[-1][:170] for l in adb("logcat", "-d", "-s", "FG:*").splitlines() if "beginning" not in l][-12:]
fala_pt = fala("pt-BR")
def inicio():
    """O botão Início. No Android 8, as teclas da bancada não passam pelo assistente nem chamam a tela inicial: ali se faz o pedido que o botão faria."""
    c.aperta("inicio") if API >= 31 else sh("am start -a android.intent.action.MAIN -c android.intent.category.HOME")
def pasta(quando):
    """O que há na pasta do launcher: diz se uma configuração sumiu do disco ou se ele não a leu."""
    print(f"   {quando}:", " | ".join(x.strip()[-70:] for x in sh(f"run-as {P} ls -l files/ | grep -E 'config|quedas|partidas|recuperado'").splitlines()), "|", sh(f"run-as {P} cat files/config.json").replace("\n", " ")[:170], "|", sh("df /data | tail -1").strip()[-60:], flush=True)

if os.environ.get("IDIOMAS"):
    page = pathlib.Path("docs/termo.html").read_text(); itens = [re.sub(r"\s+", " ", x).strip() for x in re.findall(r"<li>(.*?)</li>", page, re.S)]
    for l in ["pt-BR", *sorted(pathlib.Path(f).stem for f in glob.glob("app/src/main/assets/i18n/*.json"))]:
        f = fala(l); esquece(); com(language=l); t = tela(); foto(f"termo-{l}-1"); vale(tem(f(TITULO), textos(t)), f"{l}: o título"); vale(foco_de(t).startswith("1. "), f"{l}: o foco no primeiro item ({foco_de(t)[:50]})")
        n, vistos = desce_ate(f(ACEITO)); foto(f"termo-{l}-2"); limpo = lambda s: re.sub(r"\s*[:：]\s*$", "", re.sub(r"<b>(.*?)</b>.*", r"\1", s)).strip(); corpo = lambda s: re.sub(r"<b>.*?</b>\s*", "", s).strip()
        faltam = [i + 1 for i, x in enumerate(itens) if not any(corpo(f(x))[1:] in v for v in vistos)]; vale(n is not None and not faltam, f"{l}: os nove itens inteiros, e depois o botão (em {n} toques; faltam {faltam})")
        c.aperta("esq" if l == "ar" else "dir"); time.sleep(.5); c.aperta("ok"); time.sleep(3); foto(f"termo-{l}-3"); t = textos(); vale(tem(f("Sem o aceite, o FG Launcher não funciona"), t) and tem(f("Abrir a tela original da TV"), t), f"{l}: a tela de quem não aceita")
    sh("settings delete global fg_termo"); fim("termoidiomas"); raise SystemExit(0)

print("== quem instala, sem internet", flush=True)
sh("svc wifi disable; svc data disable"); sh(f"pm clear {P}"); sh(f"appops set {P} SYSTEM_ALERT_WINDOW allow; pm grant {P} android.permission.WRITE_SECURE_SETTINGS"); abre(); time.sleep(3)
en = fala("en-US") if not sh("getprop persist.sys.locale").startswith("pt") else fala_pt
t = tela(); foto(f"termo-{API}-instalou"); vale(tem(en(TITULO), textos(t)), f"a primeira tela é a do termo, no idioma da TV ({textos(t)[:3]})"); vale(foco_de(t).startswith("1. "), f"o foco começa no texto, e não no botão ({foco_de(t)[:60]})")
c.aperta("ok"); time.sleep(.8); f = foco(); vale(f.startswith("2. "), f"um OK sem ler não aceita nada: vai ao item seguinte ({f[:50]})"); vale("aceito" not in guardou(), "e nada ficou guardado")
n, vistos = desce_ate(en(ACEITO)); vale(n is not None, f"a seta para baixo chega ao botão, em {n} toques"); foto(f"termo-{API}-fim"); vale(all(any(v.startswith(f"{i}. ") for v in vistos) for i in range(2, 10)), "passando por todos os itens")
abre("HOME"); vale(tem(en(ACEITO)), "o Início não passa por cima dele"); n, _ = desce_ate(en(ACEITO)); c.aperta("ok"); time.sleep(3); t = textos(); foto(f"termo-{API}-aceitou"); vale(tem(en("Escolha a cara da sua TV"), t), f"aceito, começa o primeiro uso ({t[:3]})"); vale('name="aceito" value="1"' in guardou(), "o aceite ficou guardado nesta TV")
sh(f"am force-stop {P}"); abre(); vale(not tem(en(ACEITO)) and tem(en("Escolha a cara da sua TV")), "aberto de novo, o termo não volta"); sh("svc wifi enable; svc data enable")

print("== quem vem de uma versão sem o termo", flush=True)
MEU = dict(theme="acai", names={"tool:calc": "Minha conta"}, helperOn=True, warmth=0); esquece(); com(**MEU); t = tela(); foto(f"termo-{API}-veio"); vale(tem(TITULO, textos(t)) and tem("continua como estava", textos(t)), "o termo aparece antes da tela inicial, e diz que nada se perdeu"); vale(foco_de(t).startswith("1. "), f"com o foco no texto ({foco_de(t)[:50]})")
c.aperta("voltar"); time.sleep(1); f = foco(); vale(ACEITO in f, f"o Voltar leva aos botões ({f})"); c.aperta("cima"); time.sleep(.8); f = foco(); vale(re.match(r"\d\. ", f) is not None, f"e a seta para cima, de volta ao texto ({f[:40]})")
c.aperta("voltar"); time.sleep(.6); c.aperta("ok"); time.sleep(4); t = textos(); foto(f"termo-{API}-casa"); vale(tem("Calculadora", t) and not tem(ACEITO, t), f"aceito, a tela inicial de sempre ({t[:12]})"); g = guardado(); ruins = [k for k, v in {**BASE, **MEU}.items() if g.get(k) != v]; vale(not ruins, f"nenhuma configuração mudou {[(k, g.get(k)) for k in ruins][:3]}"); vale("termo" not in json.dumps(g), "e o aceite não vai nas configurações que se copiam")
sh(f"am force-stop {P}"); abre("HOME"); vale(not tem(ACEITO), "não volta")
com(**MEU, textScale=130); esquece(); abre(); foto(f"termo-{API}-grande"); n, vistos = desce_ate(ACEITO, 60); vale(n is not None, f"com a letra grande, também se chega ao botão ({n} toques)"); foto(f"termo-{API}-grande-fim")

print("== quem não aceita", flush=True)
esquece(); com(**MEU); assistente(True); time.sleep(4); c.aperta("voltar"); time.sleep(.6); c.aperta("dir"); time.sleep(.4); c.aperta("ok"); time.sleep(3); foto(f"termo-{API}-recusou"); t = tela(); vale(tem("Sem o aceite", textos(t)) and tem("Desinstalar", textos(t)), f"a tela diz como tirar o launcher ({textos(t)[:3]})"); vale("Abrir a tela original" in foco_de(t), f"com o foco na saída ({foco_de(t)})")
vale('name="recusado" value="1"' in guardou(), "a recusa ficou guardada"); time.sleep(6); adb("logcat", "-c"); c.aperta("ok"); time.sleep(6); foto(f"termo-{API}-original"); f = frente(); vale(f != P, f"um OK abre a tela original da TV ({f})")
time.sleep(12); vale(frente() != P, f"e ela fica: o launcher não a toma ({frente()})"); inicio(); time.sleep(5); vale(frente() != P, f"o Início é o da TV ({frente()})"); print("   ", registro(), flush=True)
sh("input keyevent 223"); time.sleep(5); sh("input keyevent 224"); time.sleep(9); vale(frente() != P, f"depois de dormir e acordar, também ({frente()})")
pasta("antes de instalar por cima"); adb("logcat", "-c"); print("   ", adb("install", "-r", "-g", "app/build/outputs/apk/completa/debug/app-completa-debug.apk", limite=200).strip()[-60:]); time.sleep(14); pasta("depois"); print("   ", registro(), flush=True); vale(frente() != P, f"nem uma versão nova o traz de volta sozinho ({frente()})")
abre(); t = textos(); vale(tem("Sem o aceite", t), f"aberto pelo ícone, ele explica e oferece ler de novo ({t[:2]})"); c.aperta("dir", "dir", "ok"); time.sleep(2.5); n, _ = desce_ate(ACEITO); vale(n is not None, "o termo está lá"); c.aperta("ok"); time.sleep(4); t = textos(); vale(tem("Calculadora", t) and guardado().get("theme") == "acai", f"aceito, volta tudo como era ({t[:10]})")
if API >= 31: assistente(True); time.sleep(5); sh("am start -W -a android.settings.SETTINGS"); time.sleep(4); c.aperta("inicio"); vale(espera(lambda: frente() == P, 12), f"e o Início volta a ser do launcher ({frente()})")

print("== o launcher como tela inicial do Android", flush=True)
assistente(False); sh(f"cmd package set-home-activity {P}/.MainActivity"); esquece(); com(**MEU); c.aperta("voltar"); time.sleep(.6); c.aperta("dir"); time.sleep(.4); c.aperta("ok"); time.sleep(3); c.aperta("ok"); time.sleep(6); vale(frente() != P, f"recusado, a tela original abre ({frente()})"); sh("am start -W -a android.settings.SETTINGS"); time.sleep(4); inicio(); espera(lambda: frente() not in (P, "com.android.tv.settings"), 15); f = frente(); foto(f"termo-{API}-padrao"); vale(f not in (P, "com.android.tv.settings"), f"e o Início também leva a ela ({f})")

print("== com outro aplicativo na frente", flush=True)
esquece(); com(**MEU, startApp="app:com.android.vending"); assistente(True); sh("am start -W -a android.settings.SETTINGS"); time.sleep(5); q = frente(); sh(f"kill -9 $(pidof {P})") ; time.sleep(20); vale(frente() == q, f"com o termo por responder, ele não passa por cima de {q} ({frente()})")
abre("HOME"); sh("input keyevent 223"); time.sleep(5); sh("input keyevent 224"); time.sleep(12); vale(frente() == P and tem(ACEITO), f"ao ligar a TV, o termo espera a resposta, e nada abre por cima ({frente()})")
sh("settings delete global fg_termo"); fim("termo")
