"""O que cada jeito de compilar custa e rende, no mesmo aplicativo: tudo, como a 1.6 pedia; nada, como nos primeiros dias depois de instalar por arquivo; só o
que foi anotado em uso; o launcher inteiro mais o que se usa das bibliotecas. Precisa de uma TV do teste com acesso de dono.
Uso: receitas_medidas.py <apk sem encolher e sem receita> <lista anotada>"""
import pathlib, re, statistics, subprocess, sys, time
from comparar import A, AAPT, Controle, adb, sh, veste
APK, LISTA = sys.argv[1:3]; P = re.search(r"package: name='([\w.]+)'", subprocess.run([AAPT, "dump", "badging", APK], capture_output=True, text=True).stdout)[1]
if sh("id -u").strip() != "0": sys.exit("sem acesso de dono: esta TV não serve para a medida")
c = Controle(); DEX = str(pathlib.Path(AAPT).parent / "dexdump"); casa = f"am start -W -n {P}/{A}.MainActivity"; REF = f"/data/misc/profiles/ref/{P}/primary.prof"
t = tuple(open(LISTA).read().split("\n")); subprocess.run(["unzip", "-qo", APK, "classes*.dex", "-d", "/tmp/dex"], check=True)
classes = sorted({m for d in pathlib.Path("/tmp/dex").glob("*.dex") for m in re.findall(r"Class descriptor\s*:\s*'(L[^']+;)'", subprocess.run([DEX, str(d)], capture_output=True, text=True, errors="replace").stdout)})
CURINGA = ("Lcom/fglauncher/app/", "Landroidx/compose/", "Landroidx/collection/", "Landroidx/lifecycle/", "Landroidx/activity/", "Lkotlinx/coroutines/", "Lkotlin/", "Lcoil3/")
def todas(*de): return [x + k + s for k in classes if k.startswith(de) for x, s in (("HSP", "->*"), ("", ""))]
limpa = [l for l in t if l and "**" not in l]; print(len(classes), "classes;", sum(k.startswith(CURINGA[0]) for k in classes), "do launcher;", len(limpa), "linhas na lista", flush=True)
JEITOS = {"tudo": None, "nada": None, "curinga de hoje": todas(*CURINGA), "lista": limpa, "lista e o launcher inteiro": limpa + todas(CURINGA[0])}
def prepara(nome, linhas):
    sh(f"am force-stop {P}; cmd package compile --reset {P}")
    if nome == "tudo": print(sh(f"cmd package compile -m speed -f {P}", 400).strip()[-40:])
    elif linhas:
        pathlib.Path("/tmp/l.txt").write_text("\n".join(linhas) + "\n"); adb("push", "/tmp/l.txt", "/data/local/tmp/l.txt"); onde = re.search(r"package:(\S+)", sh(f"pm path {P}"))[1]
        print(sh(f"profman --create-profile-from=/data/local/tmp/l.txt --apk={onde} --dex-location={onde} --reference-profile-file=/data/local/tmp/p.prof 2>&1 | tail -3; mkdir -p {REF[:-13]}; cp /data/local/tmp/p.prof {REF}; chown system:$(stat -c %g /data/data/{P}) {REF}; chmod 640 {REF}; restorecon {REF}; ls -l {REF}", 200).strip()[-300:])
        print(sh(f"cmd package compile -m speed-profile -f {P}", 400).strip()[-40:])
def abre(alvo, n=6):
    r = []
    for _ in range(n): sh(f"am force-stop {P}"); sh("echo 1 > /proc/sys/vm/drop_caches; sync"); time.sleep(1.5); r.append(int((re.search(r"(?:Wait|Total)Time: (\d+)", sh(f"am start -W -n {P}/{A}.{alvo}")) or [0, 0])[1])); time.sleep(4)
    return r
print(adb("install", "-r", "-g", APK, limite=240).strip()[-20:]); sh(casa); time.sleep(8); veste(P); sh(casa); time.sleep(12); saida = []
for nome, linhas in JEITOS.items():
    print("==", nome, flush=True); prepara(nome, linhas); onde = re.search(r"package:(\S+)/base.apk", sh(f"pm path {P}"))[1]
    peso = {k: int(v) // 1024 for v, k in re.findall(r"(\d+)\s+\S*base\.(odex|vdex|art)", sh(f"stat -c '%s %n' {onde}/oat/*/base.*"))}; frio = abre("MainActivity"); ferr = abre("ui.tools.ToolsActivity", 4); sh(f"am force-stop {P}"); sh(casa); time.sleep(12)
    i = sh(f"pidof {P}").split()[0]; def_cpu = lambda: int(sh(f"cat /proc/{i}/stat").rsplit(")", 1)[1].split()[11]) + int(sh(f"cat /proc/{i}/stat").rsplit(")", 1)[1].split()[12])
    a = def_cpu(); c(*["right"] * 5, *["down"] * 5, *["up"] * 5, *["left"] * 5); c("menu", gap=1.2); c("back", gap=.8); g = def_cpu() - a; time.sleep(4); m = sh(f"dumpsys meminfo -d {P}")
    pega = lambda k: int((re.search(rf"^\s*{re.escape(k)}:?\s+(\d+)", m, re.M) or [0, 0])[1]) // 1024
    saida.append(f"{nome:28} compilado {peso.get('odex', 0) // 1024:3} MB | abre {statistics.median(frio):5} ms {frio} | ferramentas {statistics.median(ferr):5} ms {ferr} | andar {g * 10:5} ms de processador | memória {pega('TOTAL PSS') or pega('TOTAL')} MB, do código {pega('.App dex')} + {pega('.App vdex')} MB, nativa {pega('Native Heap')} MB"); print(saida[-1], flush=True)
print("\n".join(["", "##### resumo", *saida]))
