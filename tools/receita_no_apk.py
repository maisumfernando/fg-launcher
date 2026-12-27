"""Põe dentro do APK a receita da compilação, no formato que o instalador do Android entende. Quando o launcher se atualiza sozinho, ele a entrega junto
com a versão nova, e o Android já instala o launcher compilado: a TV não passa os primeiros dias mais lenta. Roda antes de assinar.
Uso: receita_no_apk.py <apk> [<pasta baselineProfiles>]"""
import os, pathlib, re, struct, subprocess, sys, zipfile, zlib
apk = pathlib.Path(sys.argv[1]); pasta = pathlib.Path(sys.argv[2]) if len(sys.argv) > 2 else apk.parent / "baselineProfiles"; achadas = {}
# O Android 9 ao 11 lê um formato; do 12 em diante, outro. Cada um se conhece pelo que há dentro dele, e não pelo nome da pasta: trocados, o Android os recusa calado.
FORMATO = {b"010\0": "28", b"015\0": "31"}
for f in sorted(pasta.rglob("*.dm")): achadas[FORMATO.get(zipfile.ZipFile(f).read("primary.prof")[4:8], "?")] = f
if set(achadas) != {"28", "31"}: sys.exit(f"faltam receitas em {pasta}: {achadas or [str(x) for x in pasta.rglob('*')]}")
def somas(b):
    """A soma e o nome de cada classes.dex a que a lista se refere, e quantos métodos ela marca. O Android só a aceita se forem as mesmas do APK."""
    if b[4:8] == b"015\0":
        for k in range(struct.unpack_from("<I", b, 8)[0]):
            tipo, onde, tam, cheio = struct.unpack_from("<IIII", b, 12 + 16 * k)
            if tipo: continue
            d = b[onde:onde + tam]; d = zlib.decompress(d) if cheio else d; i = 2; r = {}
            for _ in range(struct.unpack_from("<H", d)[0]): soma, _, metodos, n = struct.unpack_from("<IIIH", d, i); r[d[i + 14:i + 14 + n].decode()] = soma; i += 14 + n
            return r
    if b[4:8] == b"010\0":
        d = zlib.decompress(b[17:17 + struct.unpack_from("<I", b, 13)[0]]); i = 0; r = {}
        for _ in range(b[8]): n, _, _, soma, _ = struct.unpack_from("<HHIII", d, i); r[d[i + 16:i + 16 + n].decode()] = soma; i += 16 + n
        return r
    sys.exit(f"formato desconhecido: {b[:8]}")
antes = {i.filename: i.CRC for i in zipfile.ZipFile(apk).infolist()}
with zipfile.ZipFile(apk, "a", zipfile.ZIP_STORED) as z:
    for de, f in achadas.items():
        d = zipfile.ZipFile(f); assert "primary.prof" in d.namelist(), f"{f} sem receita"
        quem = somas(d.read("primary.prof")); tem = {k: v for k, v in antes.items() if re.fullmatch(r"classes\d*\.dex", k)}; print("   ", {k: (hex(v), "igual" if tem.get(k.split("!")[-1] if "!" in k else "classes.dex" if k.endswith(".apk") else k) == v else "DIFERENTE") for k, v in quem.items()}, {k: hex(v) for k, v in tem.items()})
        assert set(quem.values()) <= set(tem.values()), "a lista é de outro código: o Android a recusaria"
        i = zipfile.ZipInfo(f"assets/receita/{de}.dm", (1981, 1, 1, 1, 1, 2)); i.external_attr = 0o644 << 16; z.writestr(i, f.read_bytes()); print(f"{apk.name}: {i.filename}, {f.stat().st_size} bytes, {d.namelist()}")
depois = {i.filename: i.CRC for i in zipfile.ZipFile(apk).infolist()}; assert all(depois.get(k) == v for k, v in antes.items()) and len(depois) == len(antes) + 2
S = sorted(pathlib.Path(os.environ["ANDROID_HOME"], "build-tools").iterdir())[-1]; pronto = apk.with_suffix(".alinhado")
r = subprocess.run([str(S / "zipalign"), "-P", "16", "-f", "4", str(apk), str(pronto)], capture_output=True, text=True); assert r.returncode == 0, r.stderr
pronto.replace(apk); assert subprocess.run([str(S / "zipalign"), "-c", "-P", "16", "4", str(apk)], capture_output=True).returncode == 0
