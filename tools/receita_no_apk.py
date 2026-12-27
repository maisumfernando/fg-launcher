"""Põe dentro do APK a receita da compilação, no formato que o instalador do Android entende. Quando o launcher se atualiza sozinho, ele a entrega junto
com a versão nova, e o Android já instala o launcher compilado: a TV não passa os primeiros dias mais lenta. Roda antes de assinar.
Uso: receita_no_apk.py <apk> [<pasta baselineProfiles>]"""
import json, pathlib, subprocess, os, sys, zipfile
apk = pathlib.Path(sys.argv[1]); pasta = pathlib.Path(sys.argv[2]) if len(sys.argv) > 2 else apk.parent / "baselineProfiles"; achadas = {}
# O Android 9 ao 11 lê um formato; do 12 em diante, outro.
for n, de in (("0", "28"), ("1", "31")):
    for f in sorted((pasta / n).glob("*.dm")): achadas[de] = f
if len(achadas) != 2: sys.exit(f"faltam receitas em {pasta}: {[str(x) for x in pasta.rglob('*')] if pasta.exists() else 'a pasta não existe'}")
antes = {i.filename: i.CRC for i in zipfile.ZipFile(apk).infolist()}
with zipfile.ZipFile(apk, "a", zipfile.ZIP_STORED) as z:
    for de, f in achadas.items():
        d = zipfile.ZipFile(f); assert "primary.prof" in d.namelist(), f"{f} sem receita"
        i = zipfile.ZipInfo(f"assets/receita/{de}.dm", (1981, 1, 1, 1, 1, 2)); i.external_attr = 0o644 << 16; z.writestr(i, f.read_bytes()); print(f"{apk.name}: {i.filename}, {f.stat().st_size} bytes, {d.namelist()}")
depois = {i.filename: i.CRC for i in zipfile.ZipFile(apk).infolist()}; assert all(depois.get(k) == v for k, v in antes.items()) and len(depois) == len(antes) + 2
S = sorted(pathlib.Path(os.environ["ANDROID_HOME"], "build-tools").iterdir())[-1]; pronto = apk.with_suffix(".alinhado")
r = subprocess.run([str(S / "zipalign"), "-P", "16", "-f", "4", str(apk), str(pronto)], capture_output=True, text=True); assert r.returncode == 0, r.stderr
pronto.replace(apk); assert subprocess.run([str(S / "zipalign"), "-c", "-P", "16", "4", str(apk)], capture_output=True).returncode == 0
