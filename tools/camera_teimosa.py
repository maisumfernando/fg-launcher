"""Câmera de mentira, com as manias das câmeras baratas: não diz como o vídeo foi codificado, fecha a conexão depois de pedir a
senha e aceita um tipo só de transmissão. Usuário admin, senha segredo#1, vídeo em /onvif1.
Outras manias: "muda" atende e nunca responde; "pisca" manda seis segundos de imagem, derruba a conexão e passa cinco sem atender;
"uma" só aceita uma pessoa por vez e, se ela sair sem avisar, prende a vaga por trinta segundos;
"calada" aceita a segunda pessoa, diz que sim a tudo e não manda imagem nenhuma a ela; "lenta" leva três segundos para mandar o primeiro
quadro; "torta" responde sem o número da pergunta (CSeq), que o padrão exige; "congela" manda oito segundos de imagem, para por doze sem fechar a conexão e continua.
Uso: python3 tools/camera_teimosa.py PORTA VIDEO.h264 udp|tcp [fecha] [muda] [pisca] [uma]"""
import socket,threading,hashlib,sys,time,re,struct
port=int(sys.argv[1]); f=sys.argv[2]; mode=sys.argv[3]; drop='fecha' in sys.argv; nosprop='sem' in sys.argv; h265=f.endswith('265')
data=open(f,'rb').read()
nals=[n for n in re.split(b'\x00\x00\x00?\x01',data) if n]
USER,PW='admin','segredo#1'
md=lambda s:hashlib.md5(s.encode()).hexdigest()
def packets():
    ts=0; sq=[0]  # Cada conversa conta os seus pacotes: com uma conta só para todas, cada uma veria buracos que câmera nenhuma faz.
    while True:
        for n in nals:
            k=(n[0]>>1&63) if h265 else n[0]&31
            vcl=k<32 if h265 else k in(1,5)
            def pk(p,m):
                sq[0]=sq[0]+1&65535
                return struct.pack('>BBHII',0x80,96|(0x80 if m else 0),sq[0],ts&0xffffffff,0x1234)+p
            if len(n)<1300: yield pk(n,vcl)
            else:
                hd=2 if h265 else 1; b=n[hd:]; ps=[b[i:i+1300] for i in range(0,len(b),1300)]
                for i,p in enumerate(ps):
                    fl=(0x80 if i==0 else 0)|(0x40 if i==len(ps)-1 else 0)
                    h=bytes([(n[0]&0x81)|(49<<1),n[1],fl|k]) if h265 else bytes([(n[0]&0xe0)|28,fl|k])
                    yield pk(h+p,vcl and i==len(ps)-1)
            if vcl: ts+=3600; yield None
shy='calada' in sys.argv; bent='torta' in sys.argv; slow='lenta' in sys.argv; ice='congela' in sys.argv; mute='muda' in sys.argv; blink='pisca' in sys.argv; single='uma' in sys.argv
taken=[None,0]; away=[0]
def serve(c,a):
    buf=b''; nonce='abc123'; dst=None; stop=[0]; me=object()
    if mute: time.sleep(600); return
    def free(now):
        if taken[0] is me: taken[0]=None; taken[1]=0 if now else time.time()+30; print('VAGA', 'avisou' if now else 'sumiu',flush=True)
    def go():
        to=dst
        if mode=='udp':
            try: ear.settimeout(3); to=ear.recvfrom(64)[1]
            except OSError: pass
        if slow: time.sleep(3)
        t0=time.time()
        for p in packets():
            if stop[0]: return
            if ice and time.time()-t0>8:
                print('CONGELOU',flush=True); time.sleep(12); t0=time.time()
                if stop[0]: return
            if blink and time.time()-t0>6: away[0]=time.time()+5; print('PISCOU',flush=True); c.shutdown(2); c.close(); return
            if p is None: time.sleep(0.04); continue
            try:
                if mode=='udp': ear.sendto(p,to)
                else: c.sendall(b'$\0'+struct.pack('>H',len(p))+p)
            except OSError: return
    while True:
        while b'\r\n\r\n' not in buf:
            try: d=c.recv(4096)
            except OSError: d=b''
            if not d: stop[0]=1; free(False); return
            buf+=d
        r,buf=buf.split(b'\r\n\r\n',1); r=r.decode(); m,uri=r.split()[:2]; cs=re.search(r'CSeq: (\d+)',r)[1]
        print(m,uri,flush=True)
        def rep(code,h='',b=''): c.sendall((f'RTSP/1.0 {code} X\r\n'+('' if bent else f'CSeq: {cs}\r\n')+h+(f'Content-Length: {len(b)}\r\n' if b else '')+'\r\n'+b).encode())
        if m=='OPTIONS': rep(200,'Public: DESCRIBE, SETUP, PLAY\r\n'); continue
        g=re.search(r'response="(\w+)"',r)
        ok=g and g[1]==md(md(f'{USER}:cam:{PW}')+':'+nonce+':'+md(f'{m}:'+re.search(r'uri="([^"]+)"',r)[1]))
        if not ok:
            rep(401,f'WWW-Authenticate: Digest realm="cam", nonce="{nonce}"\r\n')
            if drop: c.close(); return
            continue
        if m=='DESCRIBE':
            if not re.search('/onvif[12]',uri): rep(404); continue
            b='v=0\r\no=- 1 1 IN IP4 0.0.0.0\r\ns=x\r\nt=0 0\r\nm=audio 0 RTP/AVP 8\r\na=control:track2\r\nm=video 0 RTP/AVP 96\r\na=rtpmap:96 %s/90000\r\na=control:track1\r\n'%('H265' if h265 else 'H264')
            rep(200,f'Content-Type: application/sdp\r\nContent-Base: {uri}/\r\n',b)
        elif m=='SETUP':
            t=re.search(r'Transport: (.+)',r)[1]
            if ('TCP' in t)!=(mode=='tcp'): rep(461); continue
            if mode=='udp': p=re.search(r'client_port=(\d+)',t)[1]; dst=(a[0],int(p)); rep(200,f'Transport: RTP/AVP;unicast;client_port={p}-{int(p)+1};server_port={port+1000}-{port+1001}\r\nSession: 77;timeout=60\r\n')
            else: rep(200,'Transport: RTP/AVP/TCP;unicast;interleaved=0-1\r\nSession: 77\r\n')
        elif m=='TEARDOWN': stop[0]=1; free(True); rep(200)
        elif m=='PLAY' and single and (taken[0] or time.time()<taken[1]): print('CHEIA',flush=True); rep(453)
        elif m=='PLAY':
            if shy and taken[0]: print('CALADA',flush=True); rep(200); continue
            if single or shy: taken[0]=me
            rep(200); threading.Thread(target=go,daemon=True).start()
        else: rep(200)
ear=socket.socket(socket.AF_INET,socket.SOCK_DGRAM); ear.bind(('0.0.0.0',port+1000))
s=socket.socket(); s.setsockopt(socket.SOL_SOCKET,socket.SO_REUSEADDR,1); s.bind(('0.0.0.0',port)); s.listen()
while True:
    c,a=s.accept()
    if time.time()<away[0]: c.close(); continue
    threading.Thread(target=serve,args=(c,a),daemon=True).start()
