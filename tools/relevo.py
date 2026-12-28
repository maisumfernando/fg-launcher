"""O contorno e a sombra das letras sobre a foto, agora prontos numa imagem, são os mesmos de antes? A mesma tela é fotografada com eles desenhados na hora,
como até a 1.7, e com a imagem pronta, e as duas fotos se comparam ponto a ponto."""
import io, os, pathlib, random, sys, time
from PIL import Image, ImageChops, ImageFilter
from mao import P, OUT, API, Controle, adb, sh, foto, vale, tela, com, calma, instala, fim, focado, nome, assistente
calma(); instala(); c = Controle(); random.seed(5)
# Uma foto clara e cheia de detalhes, onde a letra mais precisa do contorno.
ruido = Image.effect_noise((480, 270), 120).convert("L").resize((1920, 1080), Image.BICUBIC); im = Image.merge("RGB", [ruido.point(lambda v, a=a: min(255, a + v * 3 // 5)) for a in (96, 110, 124)]); b = io.BytesIO(); im.save(b, "JPEG", quality=92)
sh(f"am start -W -n {P}/.MainActivity"); time.sleep(6); adb("shell", f"run-as {P} sh -c 'mkdir -p files/minhas-fotos; cat > files/minhas-fotos/teste.jpg'", entra=b.getvalue())
FOTO = {"ambient": "PHOTO", "photoSource": "mine", "photoSeconds": 0, "photoEvery": 0, "rowsWatch": True, "tintFromApp": False}
CASOS = {
    "vidro": dict(theme="vidro", glass=95, glassBlur=10, **FOTO), "cafe": dict(theme="cafe", glass=0, glassBlur=60, **FOTO),
    "claro": dict(theme="cafe", light="LIGHT", glass=0, glassBlur=60, **FOTO), "empilhado": dict(theme="vidro", glass=95, glassBlur=10, clock="STACKED", greeting=True, owner="Ana", **FOTO),
    "arabe": dict(theme="vidro", glass=95, glassBlur=10, **{**FOTO, "language": "ar"}),
}
def tira(n):
    """Espera a tela parar: duas fotos iguais, uma depois da outra."""
    for _ in range(12):
        foto(n); a = Image.open(OUT / f"{n}.png").convert("RGB"); time.sleep(1.2); foto(n); d = Image.open(OUT / f"{n}.png").convert("RGB")
        if ImageChops.difference(a, d).getbbox() is None: return d
        time.sleep(1)
    return d
def minuto(): return sh("date +%M").strip()
# Em 4K, o Android guarda alguns desenhos prontos numa fração de ponto ao lado: o ícone muda um fio, com ou sem o contorno pronto.
im4k = os.environ.get("TESTE") == "relevo" and "3840" in sh("wm size")
def compara(n, passos=()):
    viradas = 0
    def tapa(): print("sem o relógio", flush=True); w, a = fotos["1"].size; x = int(w * .655) if n == "arabe" else 0; [f.paste((0, 0, 0), (x, 0, x + int(w * .345), int(a * .47))) for f in fotos.values()]
    for vez in range(4):
        m = minuto(); fotos = {}
        for modo in ("1", "0"):
            sh(f"settings put global fg_relevo_vivo {modo}"); com(**CASOS[n]); time.sleep(3)
            for p in passos: c.aperta(p, gap=.3)
            time.sleep(1.5); fotos[modo] = tira(f"{API}-{n}-{'-'.join(passos) or 'topo'}-{'na-hora' if modo == '1' else 'pronto'}")
        # O relógio virou no meio: são duas horas diferentes, e não duas sombras. E o launcher reaberto pelo Android antes da hora mostra a primeira configuração.
        outra = sum(ImageChops.difference(fotos["1"], fotos["0"]).convert("L").histogram()[13:]) > 1920 * 1080 * .3
        if outra and vez < 3: print("as duas fotos são de telas diferentes, de novo", flush=True); continue
        if minuto() == m: break
        print("o minuto virou, de novo", flush=True); viradas += 1
        if viradas == 2: tapa(); break
    # Numa TV simulada lenta, o minuto sempre vira: aí a comparação deixa de fora o canto do relógio.
    else: tapa()
    d = ImageChops.difference(fotos["1"], fotos["0"]).convert("L"); h = d.histogram(); total = sum(h); muito = sum(h[13:]) / total; pior = max(i for i, v in enumerate(h) if v); media = sum(i * v for i, v in enumerate(h)) / total
    # Um deslocamento ou uma sombra a menos aparece como mancha, de 60 para cima; o arredondamento, com a tela rolada em meio ponto, não passa de 10.
    mancha = max(d.filter(ImageFilter.BoxBlur(6)).getextrema())
    d.point(lambda v: min(255, v * 8)).save(OUT / f"{API}-{n}-{'-'.join(passos) or 'topo'}-diferenca.png")
    vale(muito < .0008 and mancha <= (40 if im4k else 14), f"{n} {'+'.join(passos) or 'no topo'}: a mesma imagem (pior ponto {pior}, {muito:.3%} acima de 12, mancha {mancha}, média {media:.3f})")
for n in CASOS: compara(n)
compara("vidro", ("baixo",)); compara("vidro", ("baixo", "baixo", "dir")); compara("cafe", ("baixo", "baixo", "dir"))
fim("relevo")
