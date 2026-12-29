"""Só para comparar a 1.7 com a 1.7.1: na mesma TV simulada, as duas se alternam, e cada uma passa muitas vezes pelo mesmo momento, em que
o painel da TV está aberto por cima do jogo e um toque na engrenagem tem de trocá-lo pelo do launcher."""
import sys; sys.path.insert(0, "tools"); from mao import *
import hashlib, os, random
D = "app/build/outputs/apk"; APK = {"1.7": f"/tmp/velha/{D}/completa/debug/app-completa-debug.apk", "1.7.1": f"/tmp/nova/{D}/completa/debug/app-completa-debug.apk"}; T = f"{P}.test"
for k, a in APK.items(): print(k, os.path.getsize(a), hashlib.sha256(open(a, "rb").read()).hexdigest(), flush=True)
def r(*a): return subprocess.run(a, capture_output=True, text=True, errors="replace")
if r("which", "ffmpeg").returncode: r("sudo", "apt-get", "update", "-qq"); r("sudo", "apt-get", "install", "-y", "-qq", "ffmpeg")
r("ffmpeg", "-y", "-loglevel", "error", "-f", "lavfi", "-i", "testsrc2=size=1280x720:rate=30:duration=60", "-c:v", "libx264", "-preset", "veryfast", "-pix_fmt", "yuv420p", "/tmp/jogo.mp4"); adb("push", "/tmp/jogo.mp4", "/data/local/tmp/jogo.mp4"); sh("chmod 644 /data/local/tmp/jogo.mp4")
for x in ("settings put global window_animation_scale 1", "settings put global package_verifier_enable 0", "input keyevent 82", "svc power stayon true", "settings put global hide_error_dialogs 1", "settings put global show_notification_channel_warnings 0"): sh(x)
calma(); print(adb("install", "-r", "-g", f"/tmp/nova/{D}/androidTest/completa/debug/app-completa-debug-androidTest.apk").strip())
sh(f"cat /data/local/tmp/jogo.mp4 | run-as {T} sh -c 'mkdir -p files; cat > files/jogo.mp4'"); print("vídeo:", sh(f"run-as {T} ls -l files").strip())
kl = sh("cat /system/usr/keylayout/Generic.kl"); m = re.search(r"^key\s+(\w+)\s+NOTIFICATION\b", kl, re.M) or re.search(r"^key\s+(\w+)\s+SETTINGS\b", kl, re.M); RAPIDO = int(m[1], 0); print("Android", API, "tecla", RAPIDO, flush=True)
sh(f"am start -n {T}/{P}.OutroJogo --ei fabricante 0"); time.sleep(5); c = Controle(RAPIDO)
def joga(): sh(f"am force-stop {T}; am start -n {T}/{P}.OutroJogo"); time.sleep(5)
def janelas(): return int(sh(f"dumpsys window windows | grep -c 'package={P} '").strip() or 0)
def uma():
    com(); assistente(True); time.sleep(2)
    # Como na prova do jogo, os dois painéis já foram abertos uma vez antes do momento que interessa.
    joga(); c.aperta(RAPIDO); time.sleep(2.5); c.aperta("voltar"); time.sleep(1.5); c.aperta(RAPIDO, segura=1.1); time.sleep(3); c.aperta("voltar"); time.sleep(1.8)
    joga(); base = janelas(); c.aperta(RAPIDO); time.sleep(1.8); c.aperta(RAPIDO, segura=1.1); time.sleep(3); f = frente(); abriu = f not in (T, P)
    c.aperta(RAPIDO); time.sleep(3); nosso = janelas() > base; time.sleep(1.5); g = frente(); c.aperta("voltar"); time.sleep(1.5)
    if not abriu: return "não valeu", f
    return ("certo" if nosso and g == T else "um sobre o outro" if nosso else "o nosso não veio"), g
conta = {k: {} for k in APK}; t0 = time.time(); random.seed(os.environ.get("VEZ", "0")); vez = 0
while time.time() - t0 < 60 * float(os.environ.get("MINUTOS", "32")):
    ordem = list(APK); random.shuffle(ordem)
    for k in ordem:
        adb("uninstall", P); x = adb("install", "-g", APK[k], limite=200); assert "Success" in x, x; sh(f"appops set {P} SYSTEM_ALERT_WINDOW allow")
        for _ in range(3):
            vez += 1
            try: o, g = uma()
            except subprocess.TimeoutExpired: o, g = "sem resposta", ""
            conta[k][o] = conta[k].get(o, 0) + 1; print(f"vez {vez} aos {time.time() - t0:.0f} s | {k} | {o} | {g}", flush=True)
for k, v in conta.items(): print("RESULTADO", k, json.dumps(v, ensure_ascii=False), flush=True)
print("quedas:", quedas()[:3])
