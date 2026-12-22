"""Serve a página do celular sem precisar de uma TV, para abri-la num iPhone simulado e ver o que o Safari permite."""
import base64, hashlib, http.server, json, re, struct, sys
PAGE = re.sub(r"\{\{(.+?)\}\}", r"\1", open("app/src/main/assets/celular.html", encoding="utf-8").read()).replace("%BASE%", "/k/").replace("%LANG%", "pt-BR").replace("%DIR%", "ltr")
# A página conta à máquina do teste o que o navegador oferece e o que ficou à mostra.
PAGE = PAGE.replace("</body>", """<script>setTimeout(()=>fetch('/k/diz?'+encodeURIComponent(JSON.stringify({requestFullscreen:!!raiz.requestFullscreen,webkit:!!raiz.webkitRequestFullscreen,permitida:document.fullscreenEnabled,solta,iphone,botao:!$('#cheia').hidden,oferta:!$('#oferta').hidden&&$('#oferta').innerText,tela:innerWidth+'x'+innerHeight}))),1500)
/* Dedos de mentira no trackpad: o que o Safari aceita é o que chega do outro lado da linha. */
if(location.hash==='#trackpad')setTimeout(async()=>{const a=document.querySelector('#area'),r=a.getBoundingClientRect(),X=r.left+r.width/2,Y=r.top+r.height/2,dorme=n=>new Promise(f=>setTimeout(f,n)),diz=m=>fetch('/k/diz?'+encodeURIComponent(m));
const da=(t,l,m)=>{const f=([i,x,y])=>new Touch({identifier:i,target:a,clientX:X+x,clientY:Y+y,pageX:X+x,pageY:Y+y});a.dispatchEvent(new TouchEvent(t,{bubbles:true,cancelable:true,touches:l.map(f),targetTouches:l.map(f),changedTouches:m.map(f)}))};
const faz=async(nome,de,ate)=>{await diz('GESTO '+nome);for(let i=0;i<de.length;i++)da('touchstart',de.slice(0,i+1),[de[i]]);if(ate)for(let p=1;p<=12;p++){const q=de.map((d,i)=>[d[0],d[1]+(ate[i][1]-d[1])*p/12,d[2]+(ate[i][2]-d[2])*p/12]);da('touchmove',q,q);await dorme(14)}const f=ate||de;for(let i=f.length-1;i>=0;i--)da('touchend',f.slice(0,i),[f[i]]);await dorme(700)};
try{await faz('toque',[[1,0,0]]);await faz('mover',[[1,-60,0]],[[1,60,20]]);await faz('rolar',[[1,-30,60],[2,30,60]],[[1,-30,-60],[2,30,-60]]);await faz('pinça',[[1,-20,0],[2,20,0]],[[1,-90,0],[2,90,0]]);await faz('três para cima',[[1,-60,60],[2,0,60],[3,60,60]],[[1,-60,-40],[2,0,-40],[3,60,-40]]);await diz('FIM')}catch(e){await diz('ERRO '+e)}},2500);
</script></body>""")
TONES = dict(base="#1c0f08", surface="#291a11", raised="#3b291f", text="#f9eee4", muted="#c1afa1", accent="#e4ab6b", onAccent="#211203", line="#55402f")
class Page(http.server.BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"
    def linha(self):
        """A linha direta do trackpad: responde como a TV e conta o que chegou."""
        aceita = base64.b64encode(hashlib.sha1((self.headers["Sec-WebSocket-Key"] + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").encode()).digest()).decode()
        self.wfile.write(f"HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: {aceita}\r\n\r\n".encode() + b"\x81\x06desk,0"); self.wfile.flush()
        self.close_connection = True
        while True:
            a = self.rfile.read(2)
            if len(a) < 2 or a[0] & 15 == 8: return
            n = a[1] & 127
            if n == 126: n = struct.unpack(">H", self.rfile.read(2))[0]
            m = self.rfile.read(4); t = bytes(c ^ m[i % 4] for i, c in enumerate(self.rfile.read(n))).decode()
            if t != "p": print("CHEGOU", t, flush=True)
    def do_GET(self):
        path = self.path.split("/k/", 1)[-1]
        if path == "pad": return self.linha()
        if path.startswith("?"): path = ""
        if path.startswith("diz?"): from urllib.parse import unquote; print("NAVEGADOR", self.headers.get("User-Agent"), unquote(path[4:]), flush=True)
        if path.startswith("ask"): import time; time.sleep(20)
        body, kind = (PAGE.encode(), "text/html; charset=utf-8") if path == "" else (json.dumps({**TONES, "ok": True, "message": "", "id": "-", "arrows": True}).encode(), "application/json")
        self.send_response(200 if path != "icone.png" else 404); self.send_header("Content-Type", kind); self.send_header("Content-Length", str(len(body))); self.end_headers(); self.wfile.write(body)
    do_POST = do_GET
    def log_message(self, *a): pass
http.server.ThreadingHTTPServer(("0.0.0.0", int(sys.argv[1])), Page).serve_forever()
