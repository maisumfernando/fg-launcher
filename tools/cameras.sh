#!/bin/bash
# Mais câmeras de mentira, para as miniaturas da tela inicial. Roda em /tmp/srv, com o mediamtx já ligado na porta 8554.
# Cada uma tem a transmissão leve, de 640 por 360, como a das câmeras de verdade: b_quintal, b_garagem, b_sala, b_rua, b_dupla
# (duas lentes) e b_hevc. g_quintal e g_rua são as pesadas, de 1920 por 1080 e 2560 por 1440, sem versão leve. Um quadrado
# amarelo atravessa a imagem: é por ele que se vê que ela anda. O chiado é o de uma câmera de verdade: sem ele, a imagem parada
# quase não teria o que decodificar, e as medidas mentiriam.
C="$GITHUB_WORKSPACE/tools/cenas"; X="-c:v libx264 -preset veryfast -profile:v main -bf 0 -g 30 -sc_threshold 0 -pix_fmt yuv420p"
anda() { ffmpeg -y -loglevel error -i "$1" -f lavfi -i "color=c=yellow:s=26x26:r=15" -filter_complex "[0]scale=$2,setsar=1,noise=alls=9:allf=t[a];[a][1]overlay=x='mod(t*90,W-26)':y=H-40:shortest=1" -t 20 $3 "$4" & }
for n in quintal garagem sala; do anda $n.mp4 640:360 "$X -b:v 450k" b_$n.mp4; done
ffmpeg -y -loglevel error -loop 1 -framerate 15 -i $C/rua.jpg -t 20 -c:v libx264 -preset veryfast -pix_fmt yuv420p rua.mp4
anda rua.mp4 640:360 "$X -b:v 450k" b_rua.mp4; anda dupla.mp4 640:720 "$X -b:v 700k" b_dupla.mp4
anda sala.mp4 640:360 "-c:v libx265 -preset veryfast -x265-params log-level=error:keyint=30:scenecut=0:bframes=0 -b:v 350k -pix_fmt yuv420p" b_hevc.mp4
anda quintal.mp4 1920:1080 "$X -b:v 2500k" g_quintal.mp4; anda rua.mp4 2560:1440 "$X -b:v 4000k" g_rua.mp4
wait
for n in b_quintal b_garagem b_sala b_rua b_dupla b_hevc g_quintal g_rua; do (ffmpeg -loglevel error -re -stream_loop -1 -i $n.mp4 -c copy -f rtsp -rtsp_transport tcp rtsp://127.0.0.1:8554/$n > $n.log 2>&1 &); done
ffmpeg -y -loglevel error -i b_garagem.mp4 -c:v copy -bsf:v h264_mp4toannexb -f h264 leve.h264
T="python3 $GITHUB_WORKSPACE/tools/camera_teimosa.py"
($T 8557 leve.h264 tcp muda > muda.log 2>&1 &); ($T 8558 leve.h264 tcp pisca > pisca.log 2>&1 &); ($T 8559 leve.h264 tcp uma > uma.log 2>&1 &); ($T 8560 leve.h264 tcp > errada.log 2>&1 &)
($T 8561 leve.h264 tcp calada > calada.log 2>&1 &); ($T 8562 leve.h264 tcp lenta > lenta.log 2>&1 &); ($T 8563 leve.h264 tcp congela > congela.log 2>&1 &); ($T 8564 leve.h264 tcp torta > torta.log 2>&1 &)
sleep 3; ls -la b_*.mp4 g_*.mp4; cat b_*.log g_*.log
