"""Gera ui/kit/Icons.kt a partir dos SVGs do Phosphor Icons (MIT). Uso: gerar_icones.py PASTA_ASSETS SAIDA"""
import re, sys, pathlib
# Os últimos ícones do arquivo foram postos à mão, com os mesmos desenhos: note:note-pencil barbell wind confetti monitor calendarCheck:calendar-check cake orange train paw:paw-print soccer:soccer-ball chart:chart-line-up slides:presentation-chart laser:crosshair-simple spotlight:flashlight contrast:circle-half
NAMES = """wifi:wifi-high wifiOff:wifi-slash ethernet:plugs-connected bluetooth bluetoothOff:bluetooth-slash volume:speaker-high volumeLow:speaker-low mute:speaker-slash
sound:speaker-hifi sun moon moonStars:moon-stars drop dropHalf:drop-half timer power gear gearFine:gear-six house apps:squares-four grid:grid-nine image images film:film-strip info coffee bean:coffee-bean
bell bellOff:bell-slash search:magnifying-glass mic:microphone heart star lock lockOpen:lock-open shield:shield-check shieldStar:shield-star cloud cloudSun:cloud-sun cloudMoon:cloud-moon rain:cloud-rain storm:cloud-lightning
fog:cloud-fog snow:cloud-snow thermometer play pause next:skip-forward prev:skip-back tv:television input:monitor-arrow-up monitorPlay:monitor-play game:game-controller music:music-notes globe trash x check checkCircle:check-circle
down:caret-down up:caret-up left:caret-left right:caret-right arrowRight:arrow-right arrowLeft:arrow-left plus minus dots:dots-three-outline eye eyeOff:eye-slash pencil:pencil-simple swap palette pointer:cursor cursorClick:cursor-click keyboard
phone:device-mobile qr:qr-code download:download-simple upload:upload-simple storage:hard-drives memory cpu gauge broom plug translate clock calendar user key wrench terminal:terminal-window warning refresh:arrows-clockwise
undo:arrow-counter-clockwise folder list layout sliders:sliders-horizontal cast:screencast person:person-arms-spread captions:closed-captioning textSize:text-aa hand:hand-tap handHeart:hand-heart aperture mountains planet
paint:paint-brush-broad frame:frame-corners lightning leaf stop prohibit copy link hourglass:hourglass-medium move:arrows-out-cardinal openOut:arrow-square-out backspace:arrow-fat-left space:arrows-horizontal eject:sign-out
earth:globe-hemisphere-west github:github-logo fire faders magic:magic-wand sunrise:sun-horizon camera record box:package shuffle repeat waves graduation:graduation-cap newspaper wallet shoppingBag:shopping-bag baby headphones file:file-text usb broadcast sort:sort-ascending scissors share:share-network checkSquare:check-square square flag bookmark:bookmark-simple disc:vinyl-record playlist link2:link-simple camRotate:camera-rotate splitV:split-vertical zoomIn:magnifying-glass-plus subtitles sparkle dotsV:dots-three-vertical userPlus:user-plus sidebar:sidebar-simple bookOpen:book-open pdf:file-pdf hash""".split()
# Um traço que começa por "m" conta do começo do traço que se fechou antes dele; o Android conta do último ponto, e até a 1.7 pedaços de 54 ícones saíam fora do lugar
# (o volume, os vídeos, o celular). Aqui todo "m" depois de um "z" vira "M".
N=re.compile(r"[+-]?(?:\d+\.?\d*|\.\d+)(?:e[+-]?\d+)?",re.I); Q=dict(m=2,l=2,h=1,v=1,c=6,s=4,q=4,t=2,a=7,z=0)
def cmds(d):
    i=0
    while i<len(d):
        if d[i] in " ,\n": i+=1; continue
        c=d[i]; i+=1; a=[]; k=0
        if c.lower()=="z": yield c,[]; continue
        while True:
            while i<len(d) and d[i] in " ,\n": i+=1
            if i>=len(d) or d[i].isalpha(): break
            if c.lower()=="a" and k%7 in (3,4): a.append(d[i]); i+=1; k+=1; continue
            m=N.match(d,i); a.append(m[0]); i=m.end(); k+=1
        yield c,a
def f(x): return f"{x:.2f}".rstrip("0").rstrip(".").replace("-0","-0") if abs(x)>.004 else "0"
def conserta(d):
    """O mesmo caminho com esses 'm' escritos como 'M', e quanto cada um estava fora do lugar."""
    x=y=sx=sy=0.; fora=[]; out=[]; z=False
    for c,a in cmds(d):
        l=c.lower(); r=c.islower(); v=[float(t) for t in a]
        if l=="z":
            out.append("Z"); ux,uy=x,y; x,y=sx,sy; z=True; continue
        if l=="m" and r and z:
            nx,ny=x+v[0],y+v[1]; de=((ux-x)**2+(uy-y)**2)**.5
            if de>.05: fora.append(round(de,1))
            out.append(f"M{f(nx)},{f(ny)}"); rest=a[2:]
            if rest: out.append("l"+",".join(rest))
        else: out.append(c+",".join(a))
        q=Q[l]
        for k in range(0,len(v),q):
            p=v[k:k+q]
            if l=="h": x=x+p[0] if r else p[0]
            elif l=="v": y=y+p[0] if r else p[0]
            else: x,y=(x+p[-2],y+p[-1]) if r else (p[-2],p[-1])
            if l=="m" and k==0: sx,sy=x,y
        z=False
    return "".join(out),fora
def d(folder, weight, name):
    f = folder / weight / (name + ("" if weight == "regular" else "-" + weight) + ".svg")
    svg = f.read_text()
    return conserta("".join(re.findall(r'\sd="([^"]+)"', svg)))[0]
src, out = pathlib.Path(sys.argv[1]), pathlib.Path(sys.argv[2])
lines = []
THIN = {"check", "x", "plus", "minus", "arrow-right", "arrow-left", "caret-up", "caret-down", "caret-left", "caret-right", "arrows-horizontal", "list", "swap", "arrows-out-cardinal", "arrow-square-out", "arrow-counter-clockwise", "arrows-clockwise", "waves", "text-aa", "sort-ascending", "shuffle", "repeat", "link", "magnifying-glass", "translate"}
for item in NAMES:
    k, _, n = item.partition(":"); n = n or k
    lines.append(f'    val {k} = Glyph(\n        "{d(src,"regular",n)}",\n        "{d(src, "bold" if n in THIN else "fill", n)}",\n    )')
out.write_text('''// Arquivo gerado por tools/gerar_icones.py. Desenhos: Phosphor Icons, licença MIT.
package com.fglauncher.app.ui.kit

import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.PathParser

/** Um ícone em duas versões: traço, para o estado normal, e cheio, para o que está em foco ou ligado. */
class Glyph(private val line: String, private val solid: String) {
    val outline: Path by lazy(LazyThreadSafetyMode.PUBLICATION) { PathParser().parsePathString(line).toPath() }
    val filled: Path by lazy(LazyThreadSafetyMode.PUBLICATION) { PathParser().parsePathString(solid).toPath() }
}

object Ic {
''' + "\n".join(lines) + "\n}\n")
print(len(NAMES))
