"""Serve a página do celular sem precisar de uma TV, para abri-la num iPhone simulado e ver o que o Safari permite."""
import http.server, json, re, sys
PAGE = re.sub(r"\{\{(.+?)\}\}", r"\1", open("app/src/main/assets/celular.html", encoding="utf-8").read()).replace("%BASE%", "/k/").replace("%LANG%", "pt-BR").replace("%DIR%", "ltr")
# A página conta à máquina do teste o que o navegador oferece e o que ficou à mostra.
PAGE = PAGE.replace("</body>", """<script>setTimeout(()=>fetch('/k/diz?'+encodeURIComponent(JSON.stringify({requestFullscreen:!!raiz.requestFullscreen,webkit:!!raiz.webkitRequestFullscreen,permitida:document.fullscreenEnabled,solta,iphone,botao:!$('#cheia').hidden,oferta:!$('#oferta').hidden&&$('#oferta').innerText,tela:innerWidth+'x'+innerHeight}))),1500)</script></body>""")
TONES = dict(base="#1c0f08", surface="#291a11", raised="#3b291f", text="#f9eee4", muted="#c1afa1", accent="#e4ab6b", onAccent="#211203", line="#55402f")
class Page(http.server.BaseHTTPRequestHandler):
    def do_GET(self):
        path = self.path.split("/k/", 1)[-1]
        if path.startswith("diz?"): from urllib.parse import unquote; print("NAVEGADOR", self.headers.get("User-Agent"), unquote(path[4:]), flush=True)
        if path.startswith("ask"): import time; time.sleep(20)
        body, kind = (PAGE.encode(), "text/html; charset=utf-8") if path == "" else (json.dumps({**TONES, "ok": True, "message": "", "id": "-", "arrows": True}).encode(), "application/json")
        self.send_response(200 if path != "icone.png" else 404); self.send_header("Content-Type", kind); self.send_header("Content-Length", str(len(body))); self.end_headers(); self.wfile.write(body)
    do_POST = do_GET
    def log_message(self, *a): pass
http.server.ThreadingHTTPServer(("0.0.0.0", int(sys.argv[1])), Page).serve_forever()
