"""As ideias dos comentários que entraram na 1.8: sombra do relógio, canto das estatísticas e capa direto do celular."""
import sys, urllib.request, zlib, struct; sys.path.insert(0, "tools"); from mao import *
def tem(x): return any(x in v for v in textos())
def vai(alvo, tecla="baixo", vezes=30):
    for _ in range(vezes):
        if alvo in foco(): return True
        c.aperta(tecla, gap=.25)
    print("não cheguei em", alvo, "parei em", foco()); return False
def alto(alvo): c.aperta("cima", "cima"); time.sleep(.6); return vai(alvo, "esq", 6) or vai(alvo, "dir", 8)
def ajustes(secao): alto("Ajustes"); c.aperta("ok"); time.sleep(3); vai(secao); c.aperta("dir"); time.sleep(1)
calma(); instala(); c = Controle(); assistente(True)
# ---- 1. A sombra do relógio
com(bar=["settings"]); foto(f"ideia1-{API}-com"); ajustes("Tela inicial"); vale(vai("Relógio"), "Relógio, nos ajustes da tela inicial"); c.aperta("ok"); time.sleep(1.5); foto(f"ideia1-{API}-janela"); vale(vai("Sombra nas letras", "baixo", 8), f"a escolha está ali: {foco()!r}"); foto(f"ideia1-{API}-janela-b"); c.aperta("ok"); vale(guardado().get("clockShade") is False, "OK tira a sombra")
for _ in range(3): c.aperta("voltar"); time.sleep(.8)
time.sleep(2); foto(f"ideia1-{API}-sem")
# ---- 2. O canto das estatísticas
for canto in ("", "topright", "bottomright", "bottomleft"):
    com(bar=["stats", "settings"], statsSpot=canto); alto("Estatísticas"); c.aperta("ok"); time.sleep(4); foto(f"ideia2-{API}-{canto or 'automatico'}"); q = [l.strip()[-120:] for l in sh("dumpsys window windows | grep -A40 'com.fglauncher.app' | grep -E 'mFrame=|frame=|gr='").splitlines()][:8]; print(canto, q)
    c.aperta("voltar"); time.sleep(1); vale(frente() == P, f"{canto or 'automático'}: Voltar fecha o painel e fica no launcher")
# Sem o assistente, ninguém ouve o Voltar por cima dos outros aplicativos: o próprio painel diz o que fecha, e o mesmo botão o fecha.
def placas(): return len(re.findall(r"Window #\d+ Window\{\w+ u0 com\.fglauncher\.app\}", sh("dumpsys window windows")))
def sozinha():
    """Ao ligar, o assistente mostra um aviso por alguns segundos, e ele pode chegar depois da primeira olhada: espera três olhadas seguidas sem placa nenhuma."""
    limpas = 0
    for _ in range(24):
        limpas = limpas + 1 if placas() == 0 else 0
        if limpas == 3: return
        time.sleep(1.5)
com(bar=["stats", "settings"]); base = placas(); alto("Estatísticas"); c.aperta("ok"); time.sleep(3); vale(placas() == base + 1, f"o painel abre: {base} e {placas()}"); c.aperta("ok"); time.sleep(1.5); vale(placas() == base, "e o mesmo botão fecha")
# Com ele, o Voltar fecha só o painel. Forçar a parada desliga o assistente, por isso ele é ligado depois de abrir.
com(bar=["stats", "settings"]); assistente(False); assistente(True); time.sleep(2); sozinha(); base = placas(); alto("Estatísticas"); c.aperta("ok"); time.sleep(4); foto(f"ideia2-{API}-com-assistente"); vale(placas() == base + 1, f"com o assistente, abre: {base} e {placas()}"); c.aperta("voltar"); time.sleep(1.5); vale(placas() == base and "Estatísticas" in foco(), f"e Voltar fecha só o painel: {placas()} {foco()!r}")
assistente(False); com(bar=["stats", "settings"], helperOn=False, homeGuard=False); base = placas(); alto("Estatísticas"); c.aperta("ok"); time.sleep(4); foto(f"ideia2-{API}-sem-assistente"); vale(placas() == base + 1, "sem o assistente, também abre"); c.aperta("ok"); time.sleep(1.5); vale(placas() == base, "e o mesmo botão fecha sem o assistente")
assistente(True); com(bar=["stats", "settings"]); ajustes("Imagem e som"); vale(vai("Estatísticas do vídeo"), f"chega às estatísticas: {foco()!r}"); c.aperta("ok"); time.sleep(1.5); foto(f"ideia2-{API}-ajuste"); vale(tem("Abrir o painel completo") and tem("Aviso curto quando um vídeo começar"), f"as duas formas têm nome e explicação: {textos()[:20]}")
# ---- 3. A capa direto do celular
def png(w, h, cor): linha = b"\0" + bytes(cor) * w; f = lambda t, d: struct.pack(">I", len(d)) + t + d + struct.pack(">I", zlib.crc32(t + d)); return b"\x89PNG\r\n\x1a\n" + f(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0)) + f(b"IDAT", zlib.compress(linha * h)) + f(b"IEND", b"")
S = "com.android.tv.settings"; com(favorites=[S], hideAddresses=0, ambient="PLAIN", photoSource="nasa"); antes = guardado(); vai("Settings", "cima", 6) or vai("Settings", "baixo", 3); print("foco:", foco()); c.aperta("ok", segura=1.2); time.sleep(1.5); vale(vai("Trocar a capa"), f"menu do aplicativo: {foco()!r}"); c.aperta("ok"); time.sleep(1.2); foto(f"ideia3-{API}-lista"); vale(vai("Enviar do celular", "baixo", 4), "a lista oferece enviar do celular"); c.aperta("ok"); time.sleep(3.5); foto(f"ideia3-{API}-codigo")
end = next((x for x in textos() if x.startswith("http://")), ""); m = re.search(r":(\d+)/(\w+)", end)
if vale(m, "a janela do código abre"):
    adb("forward", "tcp:18080", f"tcp:{m[1]}"); r = urllib.request.urlopen(urllib.request.Request(f"http://127.0.0.1:18080/{m[2]}/upload?kind=cover&name=capa-azul.png", data=png(640, 360, (20, 90, 220)), method="POST"), timeout=20).read().decode(); print("resposta ao celular:", r[:200]); time.sleep(3); foto(f"ideia3-{API}-pronta"); j = guardado()
    vale(S in j.get("covers", {}), "a imagem virou a capa"); vale(j.get("ambient") == antes.get("ambient") and j.get("photoSource") == antes.get("photoSource"), f"e o papel de parede não mudou: {j.get('ambient')} {j.get('photoSource')}"); vale(not any(x.startswith("http://") for x in textos()), "a janela se fecha sozinha")
    # Uma imagem em Recebidos também serve.
    urllib.request.urlopen(urllib.request.Request(f"http://127.0.0.1:18080/{m[2]}/upload?kind=file&name=capa-verde.png", data=png(640, 360, (30, 170, 80)), method="POST"), timeout=20).read(); time.sleep(1); c.aperta("ok", segura=1.2); time.sleep(1.5); vai("Trocar a capa"); c.aperta("ok"); time.sleep(1.2); t = " ".join(textos()); foto(f"ideia3-{API}-recebidos"); vale("capa-verde" in t and "capa-azul" in t, "a lista mostra a enviada e a de Recebidos"); c.aperta("voltar")
fim("ideias")
