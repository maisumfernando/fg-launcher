"""Continuar assistindo, com dois aplicativos de vídeo de mentira (módulo cinema): um escreve na lista da TV, com tudo o que há de estranho nela; o outro só toca."""
import sys; sys.path.insert(0, "tools"); from mao import *
A = "com.exemplo.cinema"; B = "com.exemplo.videos"; T = "com.exemplo.cinema.Sala"
def sala(p, faz, **k):
    e = " ".join(f"--{'ei' if isinstance(v, int) else 'es'} {n} {v if isinstance(v, int) else repr(v)}" for n, v in k.items()); r = sh(f"am start -W -n {p}/{T} --es faz {faz} {e}"); assert "Error" not in r, r
def casa(s=5): sh(f"am start -W -n {P}/.MainActivity"); time.sleep(s)
def tem(x): return any(x in v for v in textos())
def ordem(*x): t = textos(); return [next((i for i, v in enumerate(t) if y in v), -1) for y in x]
calma(); instala()
for f in ("conta", "calado"): vale("Success" in adb("install", "-r", "-g", f"cinema/build/outputs/apk/{f}/debug/cinema-{f}-debug.apk", limite=120), f"instala {f}")
sh(f"cmd notification allow_listener {P}/{P}.system.NoticeService"); com(); c = Controle(); time.sleep(3)
vale(not tem("Continuar assistindo"), "sem ter assistido a nada, a fileira não aparece"); foto(f"assistindo-{API}-0")
sala(A, "limpa"); time.sleep(1)
for n, k in enumerate((dict(titulo="A Estrada do Norte", minutos=120, visto=50, atras=130), dict(titulo="Casa de Vidro", episodio="O Retorno", tipo=1, atras=1500), dict(titulo="Sugestao Qualquer", tipo=3, atras=5), dict(titulo="Novidade da Semana", tipo=2, atras=5), dict(titulo="Velharia", minutos=90, visto=20, atras=60 * 24 * 400), dict(titulo="Ja Terminado", minutos=100, visto=97, atras=20), dict(titulo="Sem Data", minutos=90, visto=20, atras=29000000))): sala(A, "escreve", n=n, **k); time.sleep(.6)
casa(6); t = textos(); print("   ", t[:40]); foto(f"assistindo-{API}-1")
vale(tem("Continuar assistindo"), "a fileira aparece"); a, b, d = ordem("Continuar assistindo", "A Estrada do Norte", "Casa de Vidro"); vale(-1 < a < b < d, f"o mais recente primeiro {a, b, d}")
for x in ("Sugestao Qualquer", "Novidade da Semana", "Velharia", "Ja Terminado", "Sem Data"): vale(not any(x in v for v in t), f"\"{x}\" fica de fora")
# O cartão volta ao ponto certo dentro do aplicativo.
c.aperta("baixo"); time.sleep(1); foto(f"assistindo-{API}-2-foco"); a, d, e, f = ordem("Calculadora", "Casa de Vidro", "T2 E5", "Atalhos"); vale(-1 < a < d < e < f, f"logo abaixo dos Favoritos e antes dos Atalhos, com a temporada e o episódio {a, d, e, f}"); vale("Estrada" in foco(), f"o foco chega ao primeiro cartão: {foco()!r}"); c.aperta("ok"); time.sleep(4); vale(frente() == A and tem("Abriu cinema://ver/0"), f"OK volta ao filme ({frente()}, {textos()[:3]})")
# ---- O que não conta nada à TV ----
def toca(s, **k): sala(B, "toca", **k); time.sleep(s); sala(B, "pausa", **k); time.sleep(1); sala(B, "para"); casa()
toca(20, titulo="Clipe Rapido", por="Canal Um", n=1); vale(not tem("Clipe Rapido"), "vinte segundos não são assistir")
toca(72, titulo="Como fazer pao em casa", por="Canal da Padaria", n=2); t = textos(); foto(f"assistindo-{API}-3"); a, b = ordem("Como fazer pao em casa", "A Estrada do Norte"); vale(-1 < a < b, f"o vídeo visto agora vem na frente {a, b}"); vale(tem("Canal da Padaria"), "com o nome do canal")
toca(66, titulo="Quase no Fim", por="Canal Um", minutos=100, visto=96, n=0); vale(not tem("Quase no Fim"), "o que chegou ao fim não fica")
if API >= 34: toca(190); t = textos(); foto(f"assistindo-{API}-4"); vale("Continuar no aplicativo" in " ".join(t), f"quem não diz o que passa ganha um cartão que leva ao aplicativo {t[:14]}")
# Guardado: o launcher encerrado à força ainda lembra.
time.sleep(14); sh(f"am force-stop {P}"); casa(8); vale(tem("Como fazer pao em casa"), "a memória sobrevive ao launcher encerrado")
# O menu do cartão.
c.aperta("baixo"); time.sleep(1); quem = foco(); c.aperta("ok", segura=.9); time.sleep(2); foto(f"assistindo-{API}-5-menu"); vale(tem("Tirar da fileira"), f"segurar OK abre o menu de {quem!r}"); c.aperta("baixo", "baixo", "ok"); time.sleep(3); vale(quem.split("  ")[0][:12] not in " ".join(textos()) and tem("A Estrada do Norte"), "tirado, o cartão sai e os outros ficam"); foto(f"assistindo-{API}-6")
# Um aplicativo desligado da fileira, a janela das escolhas e o esquecer.
g = guardado(); com(**{k: v for k, v in g.items() if k not in BASE}, watchOff=[A]); vale(not tem("A Estrada do Norte"), "aplicativo desmarcado não aparece"); com(watchOff=[])
def escolhas(): c.aperta("baixo"); time.sleep(1); c.aperta("ok", segura=.9); time.sleep(2); c.aperta(*["baixo"] * 4, "ok"); time.sleep(3)
escolhas(); foto(f"assistindo-{API}-7-escolhas"); vale(tem("Lembrar o que eu assisto") and tem("Cinema Azul") and tem("Vídeos Já"), f"a janela das escolhas {textos()[:12]}")
fim("assistindo")
