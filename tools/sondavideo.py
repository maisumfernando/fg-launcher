"""Toca vídeos feitos aqui, de vários tipos, e guarda o que o Android diz sobre eles. Os textos saem no registro, compactados."""
import base64, io, subprocess, sys, tarfile, time; sys.path.insert(0, "tools"); from mao import *
def r(*a): return subprocess.run(a, capture_output=True, text=True)
if r("which", "ffmpeg").returncode: r("sudo", "apt-get", "install", "-y", "-q", "ffmpeg")
D = "/tmp/sonda"; subprocess.run(["mkdir", "-p", D]); S = ["-f", "lavfi", "-i"]
def faz(nome, tam, fps, *c, dura=20): x = r("ffmpeg", "-y", "-loglevel", "error", *S, f"testsrc2=size={tam}:rate={fps}:duration={dura}", *S, f"sine=frequency=440:duration={dura}", "-shortest", *c, f"{D}/{nome}.mp4"); print(nome, x.returncode, x.stderr[-300:])
faz("a-h264", "1920x1080", "24", "-c:v", "libx264", "-preset", "veryfast", "-pix_fmt", "yuv420p", "-c:a", "aac", "-ac", "2", dura=50)
faz("b-hevc-hdr", "1280x720", "30", "-c:v", "libx265", "-preset", "veryfast", "-pix_fmt", "yuv420p10le", "-x265-params", "log-level=error:colorprim=bt2020:transfer=smpte2084:colormatrix=bt2020nc:master-display=G(13250,34500)B(7500,3000)R(34000,16000)WP(15635,16450)L(10000000,1):max-cll=1000,400", "-color_primaries", "bt2020", "-color_trc", "smpte2084", "-colorspace", "bt2020nc", "-tag:v", "hvc1", "-c:a", "ac3", "-ac", "6")
faz("c-vp9", "1280x720", "60", "-c:v", "libvpx-vp9", "-deadline", "realtime", "-cpu-used", "8", "-b:v", "1M", "-c:a", "aac", "-ac", "6")
calma(); instala(); adb("install", "-r", "app/build/outputs/apk/androidTest/completa/debug/app-completa-debug-androidTest.apk"); sh(f"appops set {P} MANAGE_EXTERNAL_STORAGE allow; mkdir -p /sdcard/Movies"); adb("push", D, "/sdcard/Movies/sonda"); adb("logcat", "-c")
disse = sh(f"am instrument -w -e class com.fglauncher.app.SondaVideoTest {P}.test/androidx.test.runner.AndroidJUnitRunner", limite=500); print(disse[-900:]); print("\n".join(l[-420:] for l in adb("logcat", "-d", "-s", "FGTESTE:I").splitlines()), flush=True); foto("sonda")
adb("pull", f"/sdcard/Android/data/{P}/files/sonda", "/tmp/saida"); b = io.BytesIO(); t = tarfile.open(fileobj=b, mode="w:xz"); t.add("/tmp/saida", "sonda"); t.close(); x = base64.b64encode(b.getvalue()).decode(); print("===SONDA" + "===\n" + "\n".join(x[i:i + 4000] for i in range(0, len(x), 4000)) + "\n===FIM" + "===", flush=True)
if "OK (" in disse: open("/tmp/resultado.txt", "w").write("PUBLICACAO VIVA\n")
