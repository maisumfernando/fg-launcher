"""Quanto um APK cresceu em relação a outro, por tipo de conteúdo. Uso: peso.py antes.apk depois.apk"""
import os
import sys
import zipfile


def grupos(apk):
    soma = {}
    for i in zipfile.ZipFile(apk).infolist():
        n = i.filename
        g = "código" if n.endswith(".dex") else n.split("/")[0] + ("/" + n.split("/")[1] if n.startswith("assets/") and n.count("/") > 1 else "") if "/" in n else "outros"
        soma[g] = soma.get(g, 0) + i.compress_size
    return soma


antes, depois = sys.argv[1:3]
a, d = grupos(antes), grupos(depois)
for g in sorted(set(a) | set(d), key=lambda g: -abs(d.get(g, 0) - a.get(g, 0))):
    if d.get(g, 0) != a.get(g, 0):
        print(f"PESO {g}: {a.get(g, 0) / 1024:.0f} KB para {d.get(g, 0) / 1024:.0f} KB ({(d.get(g, 0) - a.get(g, 0)) / 1024:+.0f} KB)")
x, y = os.path.getsize(antes), os.path.getsize(depois)
print(f"PESO total: {x / 1048576:.2f} MB para {y / 1048576:.2f} MB ({(y - x) / 1024:+.0f} KB)")
