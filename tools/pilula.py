"""O aviso das estatísticas num aplicativo de vídeos como o YouTube da TV: um só por vídeo, com o valor certo, de dois a três segundos depois do
começo, e nenhum na lista, nem com as amostras tocando. O que o Fernando viu na TCL: piscava, dizia 33 e depois 30, e aparecia ao sair do vídeo."""
import sys; sys.path.insert(0, "tools"); from mao import *
def r(*a): return subprocess.run(a, capture_output=True, text=True)
if r("which", "ffmpeg").returncode: r("sudo", "apt-get", "update", "-qq"); r("sudo", "apt-get", "install", "-y", "-qq", "ffmpeg")
for n, tam, fps in (("a", "1280x720", 30), ("b", "854x480", 24)): print(r("ffmpeg", "-y", "-loglevel", "error", "-f", "lavfi", "-i", f"testsrc2=size={tam}:rate={fps}:duration=40", "-f", "lavfi", "-i", "sine=frequency=300:duration=40", "-shortest", "-c:v", "libx264", "-preset", "veryfast", "-pix_fmt", "yuv420p", "-c:a", "aac", f"/tmp/tube-{n}.mp4").stderr)
calma(); instala(); print(adb("install", "-r", "-g", "app/build/outputs/apk/androidTest/completa/debug/app-completa-debug-androidTest.apk").strip()); T = f"{P}.test"; sh(f"run-as {T} mkdir -p files")
for n in "ab": adb("push", f"/tmp/tube-{n}.mp4", f"/data/local/tmp/tube-{n}.mp4"); sh(f"chmod 644 /data/local/tmp/tube-{n}.mp4; cat /data/local/tmp/tube-{n}.mp4 | run-as {T} sh -c 'cat > files/tube-{n}.mp4'")
print(sh(f"pm grant {P} android.permission.DUMP; cmd notification allow_listener {P}/{P}.system.NoticeService; run-as {T} ls -l files")); c = Controle(); com(statsBanner=True); assistente(True); time.sleep(3)
def linhas():
    l = []
    for x in adb("logcat", "-d", "-v", "epoch", "-s", "TUBE:I", "FG:I").splitlines():
        if (m := re.match(r"\s*(\d+\.\d+)\s.*?(?:TUBE|FG)\s*: (.*)", x)) and ("TUBE" in x or "aviso do vídeo" in m[2]): l.append((float(m[1]), m[2].strip()))
    return l
de = 0
def marca(): global de; de = len(linhas())
def conta(quando, tempo, quantos, valor=None):
    """Quantos avisos saíram, quanto depois de o vídeo tocar, e quantas vezes o texto mudou."""
    time.sleep(tempo); l = linhas()[de:]; t0 = next((t for t, x in l if x == "toca"), None); a = [(t, x.split(": ", 1)[1]) for t, x in l if x.startswith("aviso do vídeo")]
    print(quando, [(round(t - (t0 or l[0][0]), 1), x) for t, x in l], flush=True); abre = [(t, x) for t, x in a if x != "saiu"]
    # O emulador nem sempre dá conta do vídeo: aí o aviso sai sem os quadros, e o número entra nele, uma vez, quando firma. Número errado, nunca.
    sem = [re.sub(r"\d+ fps, ", "", x) for _, x in abre]; completa = quantos == 1 and len(abre) == 2 and sem[0] == sem[1] and "fps" not in abre[0][1]
    if not vale(len(abre) == quantos or completa, f"{quando}: {quantos} aviso(s) ({[x for _, x in abre]})") or not all("fps" in x for _, x in abre):
        print("   olhadas:", [x[-70:] for x in adb("logcat", "-d", "-v", "raw", "-s", "FG:D").splitlines() if x.startswith("olhada")][-24:])
    if quantos and abre and t0:
        s = abre[0][0] - t0; vale(1.2 <= s <= (4.5 if "fps" in abre[0][1] else 5.2), f"{quando}: saiu {s:.1f} s depois de o vídeo tocar")
        # Quando o emulador deixa quadros pelo caminho, o ritmo que chega à tela é mesmo outro. Só vale se todas as leituras dizem isso.
        lidos = [float(m[1]) for x in adb("logcat", "-d", "-v", "raw", "-s", "FG:D").splitlines() if x.startswith("olhada") and (m := re.search(r"fps=([\d.]+)$", x.strip()))][-8:]
        lento = valor and len(lidos) >= 5 and max(lidos) < int(valor.split()[0]) * .9
        if lento: print("   o emulador não deu conta do vídeo:", lidos)
        vale(valor is None or lento or all(valor in x or "fps" not in x for _, x in abre), f"{quando}: sem número errado ({[x for _, x in abre]})")
def abre(n): sh(f"am force-stop {T}; am start -W -n {T}/{P}.OutroTube --ei comeca {n}"); time.sleep(2)
marca(); abre(0); foto(f"{API}-1-lista"); conta("acabou de abrir, com a amostra tocando", 9, 0); marca(); c.aperta("ok"); time.sleep(3.2); foto(f"{API}-2-aviso"); conta("o primeiro vídeo", 9, 1, "30 fps"); foto(f"{API}-3-depois")
marca(); c.aperta("voltar"); conta("de volta à lista, com a amostra tocando", 10, 0); foto(f"{API}-4-lista"); marca(); c.aperta("dir"); time.sleep(3); c.aperta("dir"); conta("andando pela lista", 9, 0)
marca(); c.aperta("ok"); conta("o segundo vídeo", 11, 1, "24 fps"); marca(); c.aperta("ok"); time.sleep(4); c.aperta("ok"); conta("pausa e continua", 8, 0)
marca(); c.aperta("voltar"); time.sleep(1); c.aperta("ok"); conta("sair e abrir outro logo em seguida", 11, 1, "30 fps")
marca(); c.aperta("voltar"); time.sleep(2); c.aperta("ok"); time.sleep(3.4); foto(f"{API}-5-aviso"); c.aperta("voltar", "voltar"); time.sleep(1.2); foto(f"{API}-6-saiu"); l = linhas()[de:]; print("sair com o aviso à vista:", l); vale([x for _, x in l if x.startswith("aviso")][-1:] == ["aviso do vídeo: saiu"], "o aviso saiu com o vídeo")
# Quanto isto custa com o vídeo andando, depois do aviso: em repouso, quase nada.
def cpu(): return sum(int(v) for v in sh(f"cat /proc/$(pidof {P})/stat").split(") ")[1].split()[11:13])
abre(1); c.aperta("ok"); time.sleep(12); a = cpu(); time.sleep(30); b = cpu(); print("processador em 30 s de vídeo, depois do aviso:", (b - a) * 10, "ms"); vale((b - a) * 10 < 2_500, f"quase nada enquanto o vídeo anda ({(b - a) * 10} ms em 30 s)")
fim("pílula")
