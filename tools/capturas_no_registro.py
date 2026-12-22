"""Imprime as capturas no registro da execução, em base64, porque o ambiente de desenvolvimento não alcança os anexos."""
import base64, io, pathlib, sys
from PIL import Image
folder = pathlib.Path(sys.argv[1]); quality = int(sys.argv[2]) if len(sys.argv) > 2 else 78; width = int(sys.argv[3]) if len(sys.argv) > 3 else 1280
print("RESULTADO\n" + pathlib.Path("/tmp/resultado.txt").read_text()[-3000:]) if pathlib.Path("/tmp/resultado.txt").exists() else None
print("AVISOS\n" + (folder / "fg.txt").read_text()[-30000:]) if (folder / "fg.txt").exists() else None
print((folder / "teimosa.txt").read_text()) if (folder / "teimosa.txt").exists() else None
print("LOG\n" + (folder / "log.txt").read_text()[-24000:]) if (folder / "log.txt").exists() else None
for f in sorted(folder.glob("*.png")):
    try: im = Image.open(f).convert("RGB")
    except Exception as e: print("FALHA", f.name, e); continue
    im.thumbnail((width, width)); b = io.BytesIO(); im.save(b, "WEBP", quality=quality)
    s = base64.b64encode(b.getvalue()).decode()
    print("@@INICIO " + f.stem)
    for i in range(0, len(s), 8000): print("@@" + s[i:i + 8000])
    print("@@FIM")
