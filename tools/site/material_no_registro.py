"""Deixa no registro da execução os arquivos de uma pasta, em base64: as imagens em WEBP de boa qualidade, o resto como está. O ambiente de desenvolvimento não alcança os anexos."""
import base64, io, pathlib, sys
from PIL import Image
for f in sorted(pathlib.Path(sys.argv[1]).iterdir()):
    if f.suffix == ".png": b = io.BytesIO(); Image.open(f).convert("RGB").save(b, "WEBP", quality=90, method=6); d, nome = b.getvalue(), f.stem + ".webp"
    else: d, nome = f.read_bytes(), f.name
    s = base64.b64encode(d).decode(); print("@@ARQUIVO " + nome); [print("@@" + s[i:i + 8000]) for i in range(0, len(s), 8000)]; print("@@FIM")
