"""O código QR do celular: a página responde, o endereço antigo explica o que fazer, e quem não consegue abrir recebe ajuda na TV."""
import sys, urllib.request, urllib.error; sys.path.insert(0, "tools"); from mao import *
def pega(caminho):
    try: r = urllib.request.urlopen(f"http://127.0.0.1:18080/{caminho}", timeout=8); return r.status, r.read().decode("utf-8", "replace")
    except urllib.error.HTTPError as e: return e.code, e.read().decode("utf-8", "replace")
    except Exception as e: return 0, repr(e)
def tem(x): return any(x in v for v in textos())
calma(); instala(); c = Controle(); com(bar=["phone", "settings"], hideAddresses=0); c.aperta("cima"); time.sleep(.6)
for _ in range(5):
    if "celular" in foco().lower(): break
    c.aperta("esq")
print("no alto:", foco()); c.aperta("ok"); time.sleep(4); foto(f"codigo-{API}-1"); t = textos(); end = next((x for x in t if x.startswith("http://")), ""); vale(re.fullmatch(r"http://[\d.]+:\d+/\w+", end), f"a janela mostra um endereço da rede: {re.sub(r'/[a-z0-9]{12}', '/…', end)!r}")
porta, chave = re.search(r":(\d+)/(\w+)", end).groups(); print(adb("forward", "tcp:18080", f"tcp:{porta}").strip(), sh("ip -4 -o addr | awk '{print $2, $4}'").split())
r = pega("vivo"); vale(r[0] == 200, f"a página responde: {r[0]}")
r = pega("chaveantiga1/"); vale(r[0] == 404 and "não vale mais" in r[1] and "<" in r[1], f"um endereço antigo explica o que fazer: {r[0]} {re.sub('<[^>]+>', ' ', r[1])[-160:].strip()!r}")
vale(tem("Digitar textos e senhas") and not tem("Não abriu no celular?"), "no começo, a janela diz para que serve")
t0 = time.time()
while time.time() - t0 < 45 and not tem("Não abriu no celular?"): time.sleep(2)
foto(f"codigo-{API}-2-ajuda"); t = " ".join(textos()); vale("Não abriu no celular?" in t and "Isolamento" in t and "ponto de acesso" in t and "VPN" in t, f"sem ninguém chegar em meio minuto, a ajuda aparece ({time.time() - t0:.0f} s)"); vale("Fechar" in foco(), f"e o foco continua em Fechar: {foco()!r}")
r = pega(chave + "/"); vale(r[0] == 200 and "<html" in r[1], f"a página abre: {r[0]}, {len(r[1])} letras"); time.sleep(2.5); foto(f"codigo-{API}-3-chegou"); vale(tem("Celular conectado") and not tem("Não abriu no celular?"), "quando o celular chega, a ajuda sai")
c.aperta("voltar"); time.sleep(1); vale(frente() == P, "voltar fecha")
fim("codigo")
