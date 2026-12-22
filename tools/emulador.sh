#!/bin/bash
# Roda dentro do emulador já ligado: serviços de mentira na máquina, mídias de exemplo, testes e capturas.
set -x
adb shell settings put global window_animation_scale 1; adb shell settings put global package_verifier_enable 0
adb shell input keyevent 82; adb shell svc power stayon true
mkdir -p /tmp/srv/hls && cd /tmp/srv
# "Câmera dupla": duas cenas empilhadas; "câmera simples": uma só.
ffmpeg -y -loglevel error -f lavfi -i "gradients=s=1280x720:c0=0x24415c:c1=0xb98a5e:n=2:x0=0:y0=0:x1=600:y1=720:duration=20:speed=0.02:rate=15" -f lavfi -i "gradients=s=1280x720:c0=0x2f4a2a:c1=0xd8c38a:n=2:x0=0:y0=0:x1=600:y1=720:duration=20:speed=0.03:rate=15" -filter_complex "[0]drawbox=x=0:y=520:w=1280:h=200:color=0x1b1712@0.85:t=fill,drawbox=x=480:y=300:w=320:h=230:color=0x5b4636:t=fill,drawtext=text='FIXA %{pts\\:hms}':x=30:y=30:fontsize=40:fontcolor=white[a];[1]drawbox=x=0:y=560:w=1280:h=160:color=0x2a2116@0.9:t=fill,drawbox=x='300+20*t':y=380:w=90:h=190:color=0x16202b:t=fill,drawtext=text='GIRATORIA %{pts\\:hms}':x=30:y=30:fontsize=40:fontcolor=white[b];[a][b]vstack" -t 20 -c:v libx264 -preset veryfast -g 15 -pix_fmt yuv420p dupla.mp4
ffmpeg -y -loglevel error -i dupla.mp4 -vf crop=1280:720:0:0 -c:v libx264 -preset veryfast -g 15 -pix_fmt yuv420p simples.mp4
curl -sL -o m.tgz https://github.com/bluenviron/mediamtx/releases/download/v1.9.3/mediamtx_v1.9.3_linux_amd64.tar.gz && tar xzf m.tgz mediamtx mediamtx.yml && (./mediamtx > mtx.log 2>&1 &)
sleep 2
(ffmpeg -loglevel error -re -stream_loop -1 -i dupla.mp4 -c copy -f rtsp -rtsp_transport tcp rtsp://127.0.0.1:8554/onvif1 &)
(ffmpeg -loglevel error -re -stream_loop -1 -i simples.mp4 -c copy -f rtsp -rtsp_transport tcp rtsp://127.0.0.1:8554/stream1 &)
ffmpeg -y -loglevel error -stream_loop 8 -i simples.mp4 -c copy -f hls -hls_time 4 -hls_list_size 0 hls/a.m3u8
python3 - <<'P'
import datetime
g=[("TV aberta",["Canal Central","TV Cerrado","Rede Litoral","Canal 12"]),("Notícias",["Agora 24h","Mundo News"]),("Esportes",["Arena","Bola em Campo","Pista"]),("Filmes e séries",["Cine Clássico","Sessão da Noite"]),("Infantil",["Turminha"]),("Música",["Sertão Hits"]),("Documentários",["Planeta"])]
o=['#EXTM3U url-tvg="http://10.0.2.2:8000/guia.xml"']; x=['<?xml version="1.0"?><tv>']; n=2; now=datetime.datetime.utcnow().replace(minute=0,second=0)
t=["Jornal da Manhã","Receita de Família","Partida ao vivo","Filme da tarde","Viagem pelo Brasil"]
for k,l in g:
    for c in l:
        i=f"c{n}"; o+= [f'#EXTINF:-1 tvg-id="{i}" tvg-chno="{n}" group-title="{k}",{c}','http://10.0.2.2:8000/hls/a.m3u8']
        for h in range(-1,5): s=now+datetime.timedelta(hours=h); x.append(f'<programme channel="{i}" start="{s:%Y%m%d%H%M%S} +0000" stop="{s+datetime.timedelta(hours=1):%Y%m%d%H%M%S} +0000"><title>{t[(h+n)%5]}</title><desc>Uma hora de programação para toda a família.</desc></programme>')
        n+=1
open('lista.m3u','w').write('\n'.join(o)); open('guia.xml','w').write('\n'.join(x)+'</tv>')
P
(python3 -m http.server 8000 > http.log 2>&1 &)
c=(0x7a3b1e 0x1f4a4a 0x5a2445); d=(0xf0c98d 0xe8d9a8 0xf2a07a)
mkdir -p midia && for i in 1 2 3; do ffmpeg -y -loglevel error -f lavfi -i "gradients=s=900x900:c0=${c[$((i-1))]}:c1=${d[$((i-1))]}:n=2:x0=0:y0=$((i*120)):x1=900:y1=900:duration=1:rate=1" -frames:v 1 capa$i.jpg; done
t=("Estrada de Terra" "Café Coado" "Fim de Tarde"); for i in 1 2 3; do ffmpeg -y -loglevel error -f lavfi -i "sine=frequency=$((180*i)):duration=60" -i capa$i.jpg -map 0 -map 1 -c:a libmp3lame -b:a 96k -id3v2_version 3 -metadata title="${t[$((i-1))]}" -metadata artist="Trio Buriti" -metadata album="Caminhos" "midia/0$i ${t[$((i-1))]}.mp3"; ffmpeg -y -loglevel error -f lavfi -i "gradients=s=1920x1080:c0=${c[$((i-1))]}:c1=${d[$((i-1))]}:n=2:x0=0:y0=0:x1=1200:y1=1080:duration=1:rate=1" -frames:v 1 midia/viagem-$i.jpg; done
cp simples.mp4 "midia/Passeio no parque.mp4"; mkdir -p "midia/Viagem 2026" && cp midia/viagem-1.jpg "midia/Viagem 2026/"
adb push midia /sdcard/Midia > /dev/null
cd "$GITHUB_WORKSPACE"
adb install -r -g app/build/outputs/apk/debug/app-debug.apk && adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb install -r -g ponte/build/outputs/apk/ensaio/ponte-ensaio.apk
adb logcat -c
timeout 1500 adb shell am instrument -w -e class com.fglauncher.app.TelasTest${TESTE:+#$TESTE} com.fglauncher.app.test/androidx.test.runner.AndroidJUnitRunner | tee /tmp/resultado.txt
mkdir -p telas; adb pull /data/local/tmp/telas/. telas > /dev/null
# A versão de publicação, reduzida pelo R8, precisa abrir e andar sozinha.
R=com.fglauncher.app.teste; adb install -r app/build/outputs/apk/ensaio/app-ensaio.apk
adb shell am start -W -n $R/com.fglauncher.app.MainActivity; sleep 6; adb exec-out screencap -p > telas/r1.png
adb shell input keyevent 23; sleep 3; adb exec-out screencap -p > telas/r2.png; adb shell input keyevent 23; sleep 3; adb exec-out screencap -p > telas/r3.png
adb shell input keyevent 20 20 20 20 23; sleep 4; adb exec-out screencap -p > telas/r4.png; adb shell input keyevent 4; sleep 2
adb shell am start -W -n $R/com.fglauncher.app.ui.CameraActivity; sleep 3; adb exec-out screencap -p > telas/r5.png
adb shell am start -W -n $R/com.fglauncher.app.ui.ChannelsActivity; sleep 3; adb exec-out screencap -p > telas/r6.png
adb shell pidof $R && echo "RELEASE VIVA" >> /tmp/resultado.txt
adb logcat -d -s FGTESTE:I FG:W AndroidRuntime:E > telas/log.txt; adb logcat -d | grep -E "ExoPlayer|E/.*fglauncher|SkRuntimeEffect|RuntimeShader" | tail -60 >> telas/log.txt
ls telas | wc -l
# Nada pode continuar rodando, ou a etapa não termina.
pkill mediamtx; pkill ffmpeg; pkill -f "http.server 8000"; true
