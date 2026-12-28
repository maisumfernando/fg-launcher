"""A barra do alto num Android TV emulado: segurar OK entra no modo de arrumar, o "+" põe, e OK num botão muda de lugar, troca ou tira. Com ela cheia, nenhum nome se corta."""
import sys; sys.path.insert(0, "tools"); from mao import *
FABRICA = ["playing", "search", "ambient", "phone", "panel", "settings"]
print("Android", API); calma(); instala(); c = Controle(); assistente(False); sh(f"am start -W -n {P}/.MainActivity"); time.sleep(4)
def desce_ate(alvo, n=14):
    for _ in range(n):
        if alvo in (f := foco()): return True
        c.aperta("baixo")
    print("não cheguei em", alvo, "parei em", f); return False
def vai(alvo, tecla="esq", n=16):
    for _ in range(n):
        if alvo in (f := foco()): return True
        c.aperta(tecla)
    print("não cheguei em", alvo, "parei em", f); return False

com(); foto("barra1-de-fabrica"); f0 = foco(); c.aperta("dir", "cima"); print("no alto:", foco()); vai("Painel rápido", "dir"); foto("barra2-foco")
c.aperta("ok", segura=1.1); time.sleep(1); foto("barra3-arrumar"); time.sleep(.12); foto("barra3-arrumar-b"); t = textos(); vale("Adicionar" in " ".join(t) and any("Voltar para terminar" in x for x in t), "segurar OK entra no modo de arrumar"); vale("Painel rápido" in foco(), f"o foco fica no botão que se segurou ({foco()!r})")
c.aperta("ok"); time.sleep(.8); foto("barra4-menu"); t = " ".join(textos()); vale(all(x in t for x in ("Mudar de lugar", "Trocar por outro", "Tirar da barra")), "OK num botão abre mudar, trocar e tirar")
desce_ate("Mudar de lugar", 3) or None; c.aperta("ok"); time.sleep(.6); c.aperta("esq", "esq"); foto("barra5-na-mao"); c.aperta("ok"); g = guardado().get("bar"); vale(g == ["playing", "search", "panel", "ambient", "phone", "settings"], f"o botão andou dois lugares {g}"); vale("Painel rápido" in foco(), f"e o foco foi com ele ({foco()!r})")
vai("Adicionar"); foto("barra6-mais"); c.aperta("ok"); time.sleep(1); foto("barra7-catalogo"); vale("Sugestões" in " ".join(textos()), "o + abre o catálogo"); desce_ate("Internet e Wi-Fi", 6); c.aperta("ok"); time.sleep(1); g = guardado().get("bar"); vale(g and g[0] == "net", f"o botão novo entra na ponta esquerda {g}"); foto("barra8-novo"); print("foco no novo:", foco())
c.aperta("ok"); time.sleep(.8); desce_ate("Trocar por outro", 4); c.aperta("ok"); time.sleep(1); desce_ate("Adormecer", 9); c.aperta("ok"); time.sleep(1); g = guardado().get("bar"); vale(g and g[0] == "sleep", f"trocar põe o outro no mesmo lugar {g}"); vale("Adormecer" in foco(), f"com o foco nele ({foco()!r})")
c.aperta("ok"); time.sleep(.8); desce_ate("Tirar da barra", 5); c.aperta("ok"); time.sleep(1); g = guardado().get("bar"); vale(g == ["playing", "search", "panel", "ambient", "phone", "settings"], f"tirar tira só ele {g}"); print("foco depois de tirar:", foco()); foto("barra9-tirado")
vai("Apoiar o projeto", "dir"); c.aperta("ok"); time.sleep(1); foto("barra9-fixo"); vale(guardado().get("bar") == g and "Tirar da barra" not in " ".join(textos()), "Apoiar o projeto não se mexe"); time.sleep(3)
c.aperta("voltar"); time.sleep(1); t = textos(); vale("Adicionar" not in " ".join(t), "Voltar termina"); vale(frente() == P, "sem sair da tela inicial")
c.aperta("ok", segura=1.1); time.sleep(.8); vale("Adicionar" in " ".join(textos()), "segurar em Apoiar o projeto também entra"); c.aperta("baixo"); time.sleep(1.5); t = " ".join(textos()); vale("Adicionar" not in t, "descer para os aplicativos também termina"); print("foco:", foco()); foto("barra10-fim")

# ---- O catálogo: ao trocar de categoria, descer cai sempre no primeiro item dela ----
def itens(t):
    """O que está na lista do catálogo, de cima para baixo: tudo o que recebe foco abaixo das categorias."""
    a = lado(focado(t)); return [nome(x) for x in sorted((x for x in t if x.get("focusable") == "true" and lado(x)[1] > a[1] + 10 and lado(x)[3] - lado(x)[1] < 200 and nome(x)), key=lambda x: (lado(x)[1], lado(x)[0]))]
com(); c.aperta("cima"); c.aperta("ok", segura=1.1); time.sleep(.8); vai("Adicionar"); c.aperta("ok"); time.sleep(1.2)
for volta in range(2):
    # Da categoria onde se está, desce-se bastante, volta-se a ela e passa-se à seguinte: a rolagem e o foco de antes não podem ir junto.
    for _ in range(12):
        if "Sugestões" in foco(): break
        c.aperta("esq" if volta else "cima", gap=.25)
    vistas = []
    for n in range(9):
        aba = foco(); t = tela(); l = itens(t)
        if not l or aba in vistas: break
        vistas.append(aba); primeiro = l[0]; c.aperta("baixo"); f = foco(); foto(f"catalogo-{volta}-{n}") if volta == 0 else None; vale(f == primeiro, f"em {aba!r}, descer cai no primeiro ({f!r}, a lista começa em {primeiro!r})")
        c.aperta(*["baixo"] * (4 + 3 * volta), gap=.25)
        for _ in range(24):
            if foco() == aba: break
            c.aperta("cima", gap=.25)
        vale(foco() == aba, f"e subir volta à categoria ({foco()!r})"); c.aperta("dir"); time.sleep(.5)
    print("categorias:", vistas); vale(len(vistas) >= 3, f"passou por {len(vistas)} categorias")
c.aperta("voltar", "voltar", "voltar"); time.sleep(1)

# ---- Cheia: cada nome aberto por inteiro, sem passar das beiradas nem do vizinho ----
def percorre(rotulo, n):
    c.aperta("cima"); time.sleep(.5); c.aperta(*["dir"] * n, gap=.2); largo = int(re.findall(r"(\d+)x\d+", sh("wm size"))[-1]); visto = []
    for i in range(n + 1):
        t = tela(); a = focado(t); b = lado(a); nomes = nome(a); visto.append(nomes)
        if b[1] > 300: break
        # Os outros botões da faixa não podem ficar por baixo do que se abriu.
        faixa = [lado(x) for x in t if x is not a and x.get("focusable") == "true" and lado(x)[1] < b[3] and lado(x)[3] > b[1] and lado(x) != b]; por_cima = [x for x in faixa if x[0] < b[2] and b[0] < x[2]]
        relogio = [lado(x) for x in t if re.fullmatch(r"\d\d?:\d\d", x.get("text") or "")]; no_relogio = [x for x in relogio if x[0] < b[2] and b[0] < x[2] and x[1] < b[3] and b[1] < x[3]]
        if b[0] < largo * .05 or b[2] > largo * .96 or por_cima or no_relogio: vale(False, f"{rotulo}: {nomes!r} em {b} {por_cima} {no_relogio}")
        if i in (0, n // 2, n): foto(f"{rotulo}-{i}")
        c.aperta("esq", gap=.5)
    vale(len(set(visto)) >= n - 1, f"{rotulo}: {len(set(visto))} botões percorridos: {visto}")
MUITOS = ["net", "tvsound", "tvpicture", "tool:guests", "tool:football", "tool:calc", "sleep"] + FABRICA[1:]
com(bar=MUITOS); percorre("cheia", len(MUITOS))
com(hero="SHORT"); percorre("topo-baixo", 5)
# Aqui cabem à vista oito num domingo e sete numa segunda-feira, que tem o nome mais comprido. Até a 1.7, os que sobravam sumiam calados; agora a barra desliza.
com(bar=MUITOS, hero="SHORT", textScale=130); foto("apertada"); percorre("apertada", len(MUITOS)); vale(any(x in foco() for x in ("Internet", "Wi-Fi", "Cabo de rede")), f"e o mais novo está na ponta: {foco()!r}")
com(bar=[], language="de-DE"); c.aperta("cima"); foto("vazia-alemao"); print("barra vazia:", foco()); c.aperta("ok", segura=1.1); time.sleep(.8); foto("vazia-arrumar"); c.aperta("esq"); print("foco:", foco())
com(); c.aperta("dir", "cima", *["esq"] * 9); a = foco(); vale(a not in ("Calculadora", "Timer e cronômetro", ""), f"na ponta esquerda, a seta não desce sozinha ({a!r})"); c.aperta(*["dir"] * 12); vale("Apoiar" in (a := foco()), f"nem na direita ({a!r})"); c.aperta("baixo"); vale("Timer" in (a := foco()), f"e dali se desce ao item de antes ({a!r})")
fim("barra")
