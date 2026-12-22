"""Imprime aplicativos no registro da execução, em base64, porque o ambiente de desenvolvimento não alcança os anexos."""
import base64, hashlib, pathlib, sys
for name in sys.argv[1:]:
    data = pathlib.Path(name).read_bytes(); s = base64.b64encode(data).decode()
    print(f"@@APK {pathlib.Path(name).name} {len(data)} {hashlib.sha256(data).hexdigest()}")
    for i in range(0, len(s), 32000): print("@@" + s[i:i + 32000])
    print("@@FIM")
