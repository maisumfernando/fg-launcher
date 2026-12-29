#!/bin/bash
# Roda dentro do emulador já ligado: serviços de mentira na máquina, mídias de exemplo, testes e capturas.
# TESTE diz o que rodar; MIDIA, se os testes precisam das câmeras, dos canais e das músicas de mentira.
set -x
# O passo a passo do site fala as palavras da TV em português: o teste muda o idioma do Android, e isto o deixa mudar.
case "$TESTE" in *w08_*) adb shell settings put global hidden_api_policy 1;; esac
adb shell settings put global window_animation_scale 1; adb shell settings put global package_verifier_enable 0
adb shell input keyevent 82; adb shell svc power stayon true
if [ -n "$MIDIA" ]; then
mkdir -p /tmp/srv/hls && cd /tmp/srv
# Cenas desenhadas (tools/cenas) fazem o papel das câmeras. A dupla empilha duas imagens, como as de duas lentes.
C="$GITHUB_WORKSPACE/tools/cenas"; T="drawtext=text='%{localtime\\:%d/%m/%Y %H\\\\\:%M\\\\\:%S}':x=34:y=30:fontsize=34:fontcolor=white:shadowcolor=black@0.6:shadowx=2:shadowy=2"
E="-c:v libx264 -preset veryfast -g 15 -pix_fmt yuv420p"
for n in quintal garagem sala; do ffmpeg -y -loglevel error -loop 1 -framerate 15 -i $C/$n.jpg -vf "$T" -t 20 $E $n.mp4; done
ffmpeg -y -loglevel error -loop 1 -framerate 15 -i $C/portao.jpg -loop 1 -framerate 15 -i $C/rua.jpg -filter_complex "[0]$T[a];[1]$T[b];[a][b]vstack" -t 20 $E dupla.mp4
cp quintal.mp4 simples.mp4
curl -sL -o m.tgz https://github.com/bluenviron/mediamtx/releases/download/v1.9.3/mediamtx_v1.9.3_linux_amd64.tar.gz && tar xzf m.tgz mediamtx mediamtx.yml && (./mediamtx > mtx.log 2>&1 &)
sleep 2
(ffmpeg -loglevel error -re -stream_loop -1 -i dupla.mp4 -c copy -f rtsp -rtsp_transport tcp rtsp://127.0.0.1:8554/onvif1 &)
for p in "stream1 quintal" "stream2 garagem" "stream3 sala"; do set -- $p; (ffmpeg -loglevel error -re -stream_loop -1 -i $2.mp4 -c copy -f rtsp -rtsp_transport tcp rtsp://127.0.0.1:8554/$1 &); done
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
# Duas câmeras com manias: uma só aceita UDP e fecha a conexão ao pedir a senha; a outra só não diz como o vídeo foi codificado.
ffmpeg -y -loglevel error -i quintal.mp4 -c:v libx264 -g 15 -bf 0 -b:v 2M -f h264 teimosa.h264
(python3 "$GITHUB_WORKSPACE/tools/camera_teimosa.py" 8555 teimosa.h264 udp fecha > teimosa.log 2>&1 &); (python3 "$GITHUB_WORKSPACE/tools/camera_teimosa.py" 8556 teimosa.h264 tcp > teimosa2.log 2>&1 &)
case "$TESTE" in *CamerasTelasTest*) bash "$GITHUB_WORKSPACE/tools/cameras.sh";; esac
mkdir -p midia; for i in 1 2 3; do cp $C/capa$i.jpg .; done
t=("Estrada de Terra" "Café Coado" "Fim de Tarde"); for i in 1 2 3; do ffmpeg -y -loglevel error -f lavfi -i "sine=frequency=$((180*i)):duration=60" -i capa$i.jpg -map 0 -map 1 -c:a libmp3lame -b:a 96k -id3v2_version 3 -metadata title="${t[$((i-1))]}" -metadata artist="Trio Buriti" -metadata album="Caminhos" "midia/0$i ${t[$((i-1))]}.mp3"; cp capa$i.jpg midia/viagem-$i.jpg; done
cp simples.mp4 "midia/Passeio no parque.mp4"; mkdir -p "midia/Viagem 2026" && cp midia/viagem-1.jpg "midia/Viagem 2026/"
adb push midia /sdcard/Midia > /dev/null
cd "$GITHUB_WORKSPACE"
fi
# Um vídeo de verdade para o painel das estatísticas: uma paisagem do launcher, com a câmera chegando devagar.
case "$TESTE" in *s05_estatisticas*) which ffmpeg > /dev/null || { sudo apt-get update -qq; sudo apt-get install -y -qq ffmpeg > /dev/null; }
  ffmpeg -y -loglevel error -loop 1 -framerate 24 -i app/src/main/assets/paisagens/geiranger.webp -f lavfi -i "anoisesrc=color=brown:amplitude=0.05:r=48000" -vf "scale=2304:1296,crop=1920:1080:'(in_w-1920)*t/240':'(in_h-1080)*t/240'" -t 230 -c:v libx264 -preset veryfast -tune fastdecode -b:v 3M -pix_fmt yuv420p -c:a aac -ac 2 /tmp/Fiorde.mp4
  adb shell mkdir -p /sdcard/Movies; adb push /tmp/Fiorde.mp4 /sdcard/Movies/Fiorde.mp4 > /dev/null;; esac
fim() {
  touch /tmp/acabou
  mkdir -p telas; timeout 90 adb pull /data/local/tmp/telas/. telas > /dev/null
  [ -n "$MIDIA" ] && sort /tmp/srv/teimosa.log | uniq -c > telas/teimosa.txt
  [ -f /tmp/srv/uma.log ] && for n in uma pisca muda errada calada lenta congela; do echo "== $n"; cat -n /tmp/srv/$n.log | tail -60; done >> telas/teimosa.txt
  timeout 60 adb logcat -d -v brief -s FGTESTE:I > telas/fg.txt
  # De cada queda, o começo já diz tudo: o resto da pilha só enche o registro.
  timeout 60 adb logcat -d -v threadtime | python3 tools/quedas.py > telas/log.txt
  # Nada pode continuar rodando, ou a etapa não termina.
  pkill mediamtx; pkill ffmpeg; pkill -f "http.server 8000"; pkill -f camera_teimosa; exit 0
}
# A 1.6 publicada recebendo esta, por arquivo e pelo próprio launcher.
if [ "$TESTE" = fundo4k ]; then QUATROK=1 timeout 1200 python3 tools/fundo.py; fim; fi
if [ "$TESTE" = clima4k ]; then QUATROK=1 timeout 1200 python3 tools/clima.py; fim; fi
if [ "$TESTE" = clima ]; then timeout 2000 python3 tools/clima.py; fim; fi
if [ "$TESTE" = termo ]; then timeout 1500 python3 tools/termo.py; fim; fi
if [ "$TESTE" = termoidiomas ]; then IDIOMAS=1 timeout 2000 python3 tools/termo.py; fim; fi
if [ "$TESTE" = inicio ]; then timeout 1500 python3 tools/inicio_perdido.py; fim; fi
if [ "$TESTE" = despedida ]; then timeout 1900 python3 tools/despedida.py; fim; fi
if [ "$TESTE" = partida ]; then timeout 2300 python3 tools/partida.py; fim; fi
if [ "$TESTE" = relevo ]; then timeout 1500 python3 tools/relevo.py; fim; fi
if [ "$TESTE" = botao ] || [ "$TESTE" = barra ] || [ "$TESTE" = sondavideo ] || [ "$TESTE" = fundo ] || [ "$TESTE" = jogo ] || [ "$TESTE" = pilula ] || [ "$TESTE" = sonda18 ] || [ "$TESTE" = amanhecer ] || [ "$TESTE" = engrenagem ] || [ "$TESTE" = assistindo ] || [ "$TESTE" = icone ] || [ "$TESTE" = relatos ] || [ "$TESTE" = voz ] || [ "$TESTE" = codigo ] || [ "$TESTE" = ideias ]; then timeout 2520 python3 "tools/$TESTE.py"; fim; fi
if [ "$TESTE" = fabrica ]; then timeout 1900 python3 tools/fabrica.py; fim; fi
if [ "$TESTE" = subir ] || [ "$TESTE" = subircapa ] || [ "$TESTE" = subirso ] || [ "$TESTE" = subirdentro ] || [ "$TESTE" = subirtermo ] || [ "$TESTE" = subirtermo171 ] || [ "$TESTE" = subirdentro171 ] || [ "$TESTE" = acorda ] || [ "$TESTE" = acordatroca ] || [ "$TESTE" = proxima ] || [ "$TESTE" = aovivo ]; then [ "$TESTE" = proxima ] && export PROXIMA=1 SO=1; [ "$TESTE" = aovivo ] && export AOVIVO=1 SO=1; [ "$TESTE" = subircapa ] && export CAPA=1; [ "$TESTE" = subirso ] && export SO=1; [ "$TESTE" = subirdentro ] && export SO=1 DENTRO=1; [ "$TESTE" = subirtermo ] && export SO=1 TERMO=1; [ "$TESTE" = subirtermo171 ] && export SO=1 TERMO=1 DE=1791; [ "$TESTE" = subirdentro171 ] && export SO=1 DENTRO=1 DE=1791; [ "$TESTE" = acorda ] && export SO=1 ACORDA=1; [ "$TESTE" = acordatroca ] && export SO=1 ACORDATROCA=1; set -- $TELA; adb shell wm size $1; adb shell wm density $2; timeout 1700 python3 tools/subir.py; fim; fi
if [ "$TESTE" = atualizar ]; then set -- $TELA; adb shell wm size $1; adb shell wm density $2; timeout 600 python3 tools/atualizar.py; fim; fi
# A prévia da 1.4 na mesma TV que a 1.1 publicada, e a troca pela oficial.
if [ "$TESTE" = ladoalado ]; then set -- $TELA; adb shell wm size $1; adb shell wm density $2; timeout 1500 python3 tools/ladoalado.py; fim; fi
# A prévia da 1.4, que o dono usa, recebendo a desta versão.
if [ "$TESTE" = sobreprevia ]; then set -- $TELA; adb shell wm size $1; adb shell wm density $2; timeout 900 python3 tools/sobreprevia.py; fim; fi
# O launcher continua na frente depois de cada saída.
# São quatro situações, e uma parte só não dava conta delas no tempo que há: duas em cada.
case "$TESTE" in firme[0-3]*) MODOS=${TESTE#firme} timeout 2400 python3 tools/inicio_firme.py; fim;; esac
if [ "$TESTE" = mortes ]; then SO_MORTES=1 MODOS=012 timeout 1500 python3 tools/inicio_firme.py; fim; fi
if [ "$TESTE" = mortesantes ]; then ANTES=1 SO_MORTES=1 MODOS=012 timeout 1500 python3 tools/inicio_firme.py; fim; fi
# Sem o assistente e sem ser a tela inicial do Android: aqui só as saídas do próprio launcher podem levar de volta a ele.
if [ "$TESTE" = sozinho ]; then MODOS=3 timeout 1500 python3 tools/inicio_firme.py; fim; fi
if [ "$TESTE" = sozinhoantes ]; then ANTES=1 MODOS=3 timeout 1500 python3 tools/inicio_firme.py; fim; fi
if [ "$TESTE" = sonho ]; then SO_SONHO=1 MODOS=0 timeout 900 python3 tools/inicio_firme.py; fim; fi
# Os serviços do Google caindo com o launcher aberto.
if [ "$TESTE" = servicos ]; then timeout 1200 python3 tools/servicos.py; fim; fi
if [ "$TESTE" = servicosantes ]; then ANTES=1 timeout 1200 python3 tools/servicos.py; fim; fi
# Uma versão por cima da outra: o assistente do controle continua respondendo.
if [ "$TESTE" = porcimafirmeantes ]; then timeout 1200 python3 tools/porcima.py; fim; fi
if [ "$TESTE" = perfil ]; then timeout 1500 python3 tools/perfil.py; fim; fi
if [ "$TESTE" = pintura ]; then timeout 900 python3 tools/pintura.py; fim; fi
if [ "$TESTE" = firmeantes ]; then ANTES=1 MODOS=012 timeout 2400 python3 tools/inicio_firme.py; fim; fi
# A edição leve, reduzida como a que se publica: abre tudo sozinha e aceita a completa por cima.
if [ "$TESTE" = edicaoleve ]; then adb install -r app/build/outputs/apk/leve/ensaio/app-leve-ensaio.apk; LEVE=1 PACOTE=com.fglauncher.app.teste16 timeout 1000 python3 tools/publicacao.py; fim; fi
if [ "$TESTE" = publicacao ]; then
  # A versão de publicação, reduzida pelo R8, precisa abrir e andar sozinha.
  R=com.fglauncher.app.teste16; adb install -r app/build/outputs/apk/completa/ensaio/app-completa-ensaio.apk
  PACOTE=$R timeout 1000 python3 tools/publicacao.py; [ -s /tmp/resultado.txt ] || fim; rm -f /tmp/resultado.txt
  # Daqui em diante, o que é da 1.3. Se o Android recusar uma tela, o teste falha.
  mkdir -p telas; foto() { sleep "$2"; adb exec-out screencap -p > "telas/$1.png"; }
  abre() { local a="$1"; shift; adb shell am start -W -n "$R/com.fglauncher.app.$a" "$@" | tee /tmp/abre.txt; grep -q "Status: ok" /tmp/abre.txt || echo "$a" >> /tmp/recusadas.txt; }
  # A mesa também: abre, e cada janela é aberta pelo nome do ícone, com um clique de mouse. O aparelho emulado está em inglês.
  toca() { local n; n=$(python3 -c "import json,sys; print(json.load(open('app/src/main/assets/i18n/en-US.json'))[sys.argv[1]])" "$1"); adb shell uiautomator dump /sdcard/u.xml > /dev/null; set -- $(adb exec-out cat /sdcard/u.xml | python3 -c "import re,sys; m=re.search(r'(?:text|content-desc)=\"'+re.escape(sys.argv[1])+r'\"[^>]*bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]', sys.stdin.read()); print(*((int(m[1])+int(m[3]))//2, (int(m[2])+int(m[4]))//2) if m else '')" "$n"); if [ -n "$2" ]; then adb shell input mouse tap $1 $2; else echo "sem $n" >> /tmp/recusadas.txt; fi; }
  abre desk.DesktopActivity; foto r-mesa1 6; toca Começar; foto r-mesa2 3
  for n in Escrever Navegador Arquivos Calculadora "Estudar e trabalhar"; do toca "$n"; foto "r-mesa-${n%% *}" 4; done
  # O leitor de PDF, na tela da TV: abrir, as ferramentas e o sumário.
  D=/sdcard/Android/data/$R/files; adb shell mkdir -p $D; adb push app/src/test/resources/pdf/simples.pdf $D/apostila.pdf
  abre ui.PdfActivity --es arquivo $D/apostila.pdf; foto r-pdf1 4; adb shell input keyevent 23; foto r-pdf2 2; adb shell input keyevent 22 23; foto r-pdf3 3
  [ -s /tmp/recusadas.txt ] && { echo "NÃO ABRIU:"; cat /tmp/recusadas.txt; fim; }
  adb shell pidof $R && ! adb logcat -d | grep -q "FATAL EXCEPTION" && echo "PUBLICACAO VIVA" > /tmp/resultado.txt
  fim
fi
adb install -r -g app/build/outputs/apk/completa/debug/app-completa-debug.apk && adb install -r app/build/outputs/apk/androidTest/completa/debug/app-completa-debug-androidTest.apk
# Liberada só quando o teste pede: com ela, o launcher acharia que a pessoa já passou pelas permissões.
adb shell pm revoke com.fglauncher.app android.permission.WRITE_SECURE_SETTINGS
adb install -r -g ponte/build/outputs/apk/ensaio/ponte-ensaio.apk
# No celular emulado, o Chrome abre direto na página, sem as perguntas do primeiro uso.
if adb shell pm list packages | grep -q com.android.chrome; then adb shell "echo 'chrome --disable-fre --no-first-run --no-default-browser-check' > /data/local/tmp/chrome-command-line"; adb shell am set-debug-app --persistent com.android.chrome; fi
# A C6K entrega o painel inteiro, de 3840x2160, ao launcher. Aqui também, desde antes de ele abrir.
case "$TESTE" in *quatro_k*) adb shell wm size 3840x2160; adb shell wm density 640; adb shell wm size; adb shell settings put global hide_error_dialogs 1; adb shell settings put global show_notification_channel_warnings 0; adb shell settings put secure immersive_mode_confirmations confirmed; adb shell wm dismiss-keyguard; sleep 3;; esac
# Num aparelho comum, a tela inicial de fábrica para de responder e cobre tudo com um aviso.
adb shell settings put global hide_error_dialogs 1; adb shell settings put global show_notification_channel_warnings 0
if adb shell pm list packages -e | grep -q nexuslauncher; then adb shell pm disable-user --user 0 com.google.android.apps.nexuslauncher; sleep 15; fi
# Num aparelho comum, os serviços do Google travam o emulador e, ao cair, levam junto quem estiver com uma página aberta.
[ -n "$TELA" ] && { set -- $TELA; adb shell wm size $1; adb shell wm density $2; adb shell settings put secure immersive_mode_confirmations confirmed; adb shell settings put global hide_error_dialogs 1; adb shell settings put global show_notification_channel_warnings 0; adb shell pm disable-user --user 0 com.google.android.gms; sleep 10; adb shell wm dismiss-keyguard; }
adb logcat -G 8M; adb logcat -c
# De tempos em tempos, como vai o aparelho: se ele parar de responder, isto diz o que o sufocou. Nas medidas de
# velocidade, não: olhar também gasta.
case "$TESTE" in *leveza*) ;; *) (while [ ! -f /tmp/acabou ]; do date +%T; timeout 8 adb shell "head -3 /proc/meminfo | tr '\n' ' '; echo; top -b -q -n 1 -m 6 -o PID,RES,%CPU,CMDLINE"; echo "saida $?"; sleep 6; done > /tmp/vigia.txt 2>&1 &);; esac
LIMITE=420000; case "$TESTE" in *m14_idiomas*) LIMITE=1200000;; *n22_realce_no_*|*q12_ao_vivo*) LIMITE=900000;; *SiteTelasTest*|*s05_painel*) LIMITE=1100000;; esac
corre() { timeout 1500 adb shell am instrument -w -e timeout_msec $LIMITE -e class "'$TESTE'" com.fglauncher.app.test/androidx.test.runner.AndroidJUnitRunner | tee /tmp/resultado.txt; saida="${PIPESTATUS[0]}"; }
corre
# Se o Android ainda trocava de tela inicial, ele recusa o começo do teste. Só esse caso se repete.
if grep -q "sync mode without a sync group" /tmp/resultado.txt; then sleep 10; corre; fi
# O próprio emulador às vezes cai com som ou vídeo. Aqui se vê se foi ele, e em que parte, ou se foi o launcher.
if ! timeout 10 adb shell true; then echo "EMULADOR CAIU"; pgrep -af qemu | cut -c1-80; sudo dmesg | grep -i "segfault\|killed\|qemu\|trap" | tail -5; tail -24 /tmp/vigia.txt | cut -c1-150; free -m; ls -d /tmp/android-*/emu-crash* 2> /dev/null; fi
if [ "$saida" = 124 ]; then
  # Parou no meio: o que cada linha estava fazendo diz onde.
  echo "PARADO"; adb devices; tail -60 /tmp/vigia.txt | cut -c1-160; ps aux --sort=-%cpu | head -5 | cut -c1-160; free -m
  timeout 20 adb shell ps -A | grep -i "screencap\|input\|fglauncher"
  timeout 20 adb shell "su 0 kill -3 \$(pidof com.fglauncher.app)"; sleep 4
  timeout 20 adb shell "su 0 sh -c 'cat /data/anr/*'" | awk '/^"main"|^"Instr/{f=1} /^$/{f=0} f' | head -90
fi
fim
