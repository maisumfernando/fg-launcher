"""Imprime as capturas no registro da execução, em base64, porque o ambiente de desenvolvimento não alcança os anexos."""
import base64, io, pathlib, sys
from PIL import Image
folder = pathlib.Path(sys.argv[1]); quality = int(sys.argv[2]) if len(sys.argv) > 2 else 78; width = int(sys.argv[3]) if len(sys.argv) > 3 else 1280
print("RESULTADO\n" + pathlib.Path("/tmp/resultado.txt").read_text()[-9000:]) if pathlib.Path("/tmp/resultado.txt").exists() else None
print("AVISOS\n" + (folder / "fg.txt").read_text()[-30000:]) if (folder / "fg.txt").exists() else None
print((folder / "teimosa.txt").read_text()) if (folder / "teimosa.txt").exists() else None
print("LOG\n" + (folder / "log.txt").read_text()[-24000:]) if (folder / "log.txt").exists() else None
def show(name, im, q):
    b = io.BytesIO(); im.save(b, "WEBP", **({"lossless": True} if q == 100 else {"quality": q})); s = base64.b64encode(b.getvalue()).decode()
    print("@@INICIO " + name)
    for i in range(0, len(s), 8000): print("@@" + s[i:i + 8000])
    print("@@FIM")
for f in sorted(folder.glob("*.png")):
    try: im = Image.open(f).convert("RGB")
    except Exception as e: print("FALHA", f.name, e); continue
    # Numa tela de 4K, um pedaço vai também ponto por ponto: é o único jeito de julgar a nitidez.
    if im.width >= 3800: w, h = im.size; show(f.stem + "-detalhe", im.crop((w // 2 - 640, h // 2 - 500, w // 2 + 640, h // 2 + 220)), 90)
    # As do aviso vão inteiras, ponto por ponto.
    if f.stem.startswith("post-"): show(f.stem, im, 100); continue
    im.thumbnail((width, width)); show(f.stem, im, quality)
