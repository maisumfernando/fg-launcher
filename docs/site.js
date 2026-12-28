(()=>{
const $=(q,e=document)=>e.querySelector(q),$$=(q,e=document)=>[...e.querySelectorAll(q)],raiz=document.documentElement,natv=raiz.classList.contains('natv'),
/* Numa TV, o fundo fica parado: o navegador dela mal dá conta da página. */
calmo=natv||matchMedia('(prefers-reduced-motion:reduce)').matches;
/* O português é a própria chave; nas páginas dos outros idiomas, TEXTOS traz a tradução. */
const T=s=>(window.TEXTOS||{})[s]||s,lingua=raiz.lang;
const guarda={get:k=>{try{return localStorage.getItem(k)}catch(e){return null}},set:(k,v)=>{try{localStorage.setItem(k,v)}catch(e){}}};

/* Temas: as mesmas paletas do launcher */
let tema=TEMAS.find(t=>t.id===guarda.get('tema'))||TEMAS[0],claro=guarda.get('claro')==='1';
const cores=()=>claro?tema.claro:tema.escuro;
const caixa=$('#paletas');
TEMAS.forEach(t=>{const b=document.createElement('button');b.dataset.f='';b.setAttribute('role','option');b.textContent=T(t.nome);b.style.cssText=`--b:${t.escuro.base};--s:${t.escuro.swirl};--c:${t.escuro.accent};--t:${t.escuro.text}`;b.onclick=()=>{tema=t;pinta()};b.dataset.t=t.id;caixa.append(b)});
function pinta(){const c=cores();for(const k in c)raiz.style.setProperty('--'+k,c[k]);raiz.classList.toggle('claro',claro);$$('button',caixa).forEach(b=>b.setAttribute('aria-selected',b.dataset.t===tema.id));{const n=T(tema.nota);$('#tema-nota').textContent=T('{0}: {1}.').replace('{0}',T(tema.nome)).replace('{1}',lingua.startsWith('de')?n:n[0].toLocaleLowerCase(lingua)+n.slice(1))};$('#modo').textContent=claro?T('Ver no modo escuro'):T('Ver no modo claro');$('meta[name=theme-color]').content=c.base;guarda.set('tema',tema.id);guarda.set('claro',claro?'1':'0');alvo=[c.deep,c.base,c.swirl,c.accent].map(rgb).concat([[claro?0:1]])}
$('#modo').onclick=()=>{claro=!claro;pinta()};

/* Aplicativos inventados, para a demonstração não usar marcas de ninguém */
const f=p=>`url("data:image/svg+xml,${encodeURIComponent(`<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 24 24'>${p}</svg>`)}")`;
[[T('Cine Praça'),'#b3261e','#5b0f12',"<path d='M7 4v16l13-8z'/>",T('Seus favoritos ficam aqui. Segure OK para mover')],[T('Rádio Sertão'),'#1f8a5b','#0b3b2a',"<path d='M4 9h3v6H4zM9 4h3v16H9zM14 7h3v10h-3zM19 10h2v4h-2z'/>",T('O que tocar aparece no painel e em tela cheia')],[T('Série+'),'#274b9f','#0e1c45',"<path d='M10 3h4v7h7v4h-7v7h-4v-7H3v-4h7z'/>",T('Tranque com código o que não é para todos')],[T('Bola em Campo'),'#2e7d32','#133d18',"<path d='M12 2a10 10 0 100 20 10 10 0 000-20zm0 6a4 4 0 110 8 4 4 0 010-8z'/>",T('"Mais usados neste horário" aprende o que a casa abre')],[T('Álbum'),'#e09f3e','#9e4a1b',"<circle cx='12' cy='12' r='5'/><path d='M11 1h2v4h-2zM11 19h2v4h-2zM1 11h4v2H1zM19 11h4v2h-4z'/>",T('Troque a capa de qualquer aplicativo')],[T('Pixel Mania'),'#7b3fc4','#2c1457',"<path d='M3 11h5v5H3zM9.500 11h5v5h-5zM16 11h5v5h-5zM9.500 4.500h5v5h-5z'/>",T('Agrupe os jogos numa fileira só deles')]].forEach(([n,a,b,s,d])=>{const e=document.createElement('button');e.className='app';e.dataset.f='';e.dataset.diz=d;e.textContent=n;e.style.cssText=`background:linear-gradient(135deg,${a},${b});`;e.style.setProperty('--f',f(s));$('#fila').append(e)});
const relogio=()=>{const d=new Date;$('#hora').textContent=d.toLocaleTimeString(lingua+'-u-nu-latn',{hour:'2-digit',minute:'2-digit',hourCycle:'h23'});const s=d.toLocaleDateString(lingua+'-u-nu-latn',{weekday:'long',day:'numeric',month:'long'});$('#dia').textContent=s[0].toUpperCase()+s.slice(1)};relogio();setInterval(relogio,5e3);

/* Foco líquido: um retângulo só, com cada borda numa mola. A da frente chega antes. */
const halo=$('#halo'),agora=[0,0,0,0],meta=[0,0,0,0],vel=[0,0,0,0],puxa=[600,600,600,600];let dono=null,raio=14,anda=false,novo=true,ult=0;
const area=e=>{const r=e.getBoundingClientRect(),g=e.dataset.cheio!==undefined?0:6;return[r.left+scrollX-g,r.top+scrollY-g,r.right+scrollX+g,r.bottom+scrollY+g]};
function foca(e,rola){if(dono===e&&!rola)return;if(dono)dono.classList.remove('foco');dono=e;e.classList.add('foco');raiz.classList.add('vivo');
 const n=area(e),dx=n[0]+n[2]-meta[0]-meta[2],dy=n[1]+n[3]-meta[1]-meta[3];n.forEach((v,i)=>meta[i]=v);puxa[0]=dx<0?620:240;puxa[2]=dx>0?620:240;puxa[1]=dy<0?620:240;puxa[3]=dy>0?620:240;
 const cheio=e.dataset.cheio!==undefined;raio=(parseFloat(getComputedStyle(e).borderTopRightRadius)||parseFloat(getComputedStyle(e).borderTopLeftRadius)||12);raio=Math.min(raio,(n[3]-n[1])/2)+(cheio?0:6);halo.style.borderRadius=raio+'px';halo.style.opacity=cheio?0:1;
 if(novo||calmo){meta.forEach((v,i)=>{agora[i]=v;vel[i]=0});novo=false;desenha()}
 if(e.dataset.diz)$('#diz').textContent=e.dataset.diz;if(e.dataset.a)$('#acao').textContent=e.dataset.a;
 if(rola)e.scrollIntoView({block:'center',inline:'center',behavior:calmo?'auto':'smooth'});if(!anda){anda=true;ult=performance.now();requestAnimationFrame(passo)}}
const desenha=()=>{halo.style.transform=`translate(${agora[0]}px,${agora[1]}px)`;halo.style.width=Math.max(1,agora[2]-agora[0])+'px';halo.style.height=Math.max(1,agora[3]-agora[1])+'px'};
function passo(t){const dt=Math.min(.034,(t-ult)/1e3)/2;ult=t;if(dono){const n=area(dono);n.forEach((v,i)=>meta[i]=v)}let m=false;for(let k=0;k<2;k++)for(let i=0;i<4;i++){vel[i]+=((meta[i]-agora[i])*puxa[i]-vel[i]*2*Math.sqrt(puxa[i])*.86)*dt;agora[i]+=vel[i]*dt}for(let i=0;i<4;i++)if(Math.abs(meta[i]-agora[i])>.3||Math.abs(vel[i])>5)m=true;desenha();if(m||performance.now()-ultimo<900)requestAnimationFrame(passo);else anda=false}
let ultimo=0;const acorda=()=>{ultimo=performance.now();if(!anda&&dono){anda=true;ult=ultimo;requestAnimationFrame(passo)}};
addEventListener('resize',acorda);caixa.addEventListener('scroll',acorda);
/* Com a lista de idiomas aberta, as setas só andam nela. */
const itens=()=>$$('[data-f]',$('#linguas:not([hidden])')||document).filter(e=>e.offsetParent!==null);
document.addEventListener('pointerover',e=>{const x=e.target.closest('[data-f]');if(x&&e.pointerType==='mouse'){ultimo=performance.now();foca(x)}});
document.addEventListener('focusin',e=>{const x=e.target.closest('[data-f]');if(x){ultimo=performance.now();foca(x)}});
/* Navegação espacial, como na TV */
function vai(d){const l=itens();if(!dono||!l.includes(dono)){const v=l.find(e=>e.classList.contains('app')&&e.getBoundingClientRect().bottom>0)||l.find(e=>{const r=e.getBoundingClientRect();return r.top>60&&r.bottom<innerHeight})||l[0];ultimo=performance.now();return foca(v,true)}
 const a=dono.getBoundingClientRect(),cx=a.left+a.width/2,cy=a.top+a.height/2;let melhor=null,nota=1e9;for(const e of l){if(e===dono||natv&&e.id==='lingua'&&dono.closest('.travou'))continue;const r=e.getBoundingClientRect(),x=r.left+r.width/2,y=r.top+r.height/2,h=d==='left'||d==='right',frente=d==='left'?cx-x:d==='right'?x-cx:d==='up'?a.top-r.bottom+8:r.top-a.bottom+8;if(frente<=(h?4:0))continue;const lado=h?Math.max(0,Math.max(r.top-a.bottom,a.top-r.bottom)):Math.max(0,Math.max(r.left-a.right,a.left-r.right));if(h&&lado>4)continue;const p=frente+lado*2.2+Math.abs(h?y-cy:x-cx)*.12;if(p<nota){nota=p;melhor=e}}
 if(melhor){ultimo=performance.now();foca(melhor,true);melhor.focus({preventScroll:true})}}
const teclas={ArrowUp:'up',ArrowDown:'down',ArrowLeft:'left',ArrowRight:'right'};
addEventListener('keydown',e=>{const d=teclas[e.key];if(!d||e.target.closest('input,textarea')||e.altKey||e.ctrlKey||e.metaKey)return;e.preventDefault();vai(d)});
$$('#mao button').forEach(b=>b.onclick=()=>{b.dataset.d==='ok'?dono&&dono.click():vai(b.dataset.d);b.blur&&dono&&dono.focus({preventScroll:true})});

/* Quantas vezes o launcher já foi baixado. O site publica o número de tempos em tempos (downloads.json) e, com a página aberta, ela pergunta o de
   agora ao próprio GitHub e faz a mesma conta de tools/site/numeros.py. Vale sempre o maior: se o GitHub não responder, fica o publicado, e o número
   nunca cai. Sem o publicado, a linha não aparece. */
{const b=$('#baixados');let alvo=0,visto=0,vez=0,menos=null,olhou=0;const diz=v=>b.textContent=(visto=Math.round(v)).toLocaleString(lingua+'-u-nu-latn');
 const mostra=n=>{if(!(n>alvo))return;const de=visto,eu=++vez;alvo=n;$('#conta').hidden=false;b.style.minWidth='';diz(n);if(calmo)return;
  /* Largura já reservada para o número inteiro: a contagem não empurra a frase ao lado. */
  b.style.minWidth=b.offsetWidth+'px';const ini=performance.now(),anda=t=>{if(eu!==vez)return;const k=Math.max(0,Math.min(1,(t-ini)/900));diz(de+(n-de)*(1-(1-k)**4));k<1&&requestAnimationFrame(anda)};requestAnimationFrame(anda)};
 const agora=()=>{if(!menos||Date.now()-olhou<6e4)return;olhou=Date.now();
  fetch('https://api.github.com/repos/maisumfernando/fg-launcher/releases?per_page=100').then(r=>r.ok?r.json():[]).then(l=>mostra(l.reduce((s,v)=>s+(v.draft?0:Math.max(0,v.assets.reduce((q,a)=>q+(/^FG-Launcher(-Leve)?(-\d[\d.]*)?\.apk$/.test(a.name)?a.download_count:0),0)-(menos[v.tag_name]||0))),0))).catch(()=>{})};
 fetch(new URL('downloads.json',$('script[src*="site.js"]').src)).then(r=>r.ok?r.json():0).then(d=>{if(!d)return;mostra(d.total);menos=d.descontos;agora()}).catch(()=>{});
 /* Quem deixou a página aberta e voltou a ela vê o número de agora, sem recarregar. */
 document.addEventListener('visibilitychange',()=>document.hidden||agora())}

/* A versão que o botão de baixar entrega, tirada da lista de versões publicadas (versao.json), a mesma que o launcher lê. Sem a lista, a linha não aparece. */
fetch(new URL('versao.json',$('script[src*="site.js"]').src),{cache:'no-cache'}).then(r=>r.ok?r.json():0).then(d=>{const v=d&&d.versoes.find(x=>!x.recolhida);if(!v)return;$$('[data-versao]').forEach(e=>{e.textContent=T('Versão {0}').replace('{0}',v.nome);e.hidden=false});dispatchEvent(new Event('versao'))}).catch(()=>{});

/* O aceite do termo: os botões e os endereços que baixam o launcher, na edição completa e na leve, só funcionam depois de "Li e aceito". Quem aperta
   antes vai até a caixinha. A marca vale para a página inteira e enquanto a aba estiver aberta; nada sai do aparelho. Sem este código (um navegador
   que não o rode), a caixinha não aparece e os botões funcionam, com a frase do termo ao lado. */
const caixinhas=$$('[data-aceite]'),apks=$$('a[href*="/FG-Launcher"][href$=".apk"]');let aceitou=false;
/* A página só rola se o destino estiver fora da tela. */
const avista=e=>{const r=e.getBoundingClientRect();return r.top>=80&&r.bottom<=innerHeight-12};
const aceita=v=>{aceitou=v;caixinhas.forEach(c=>{c.hidden=false;c.setAttribute('aria-checked',v);c.classList.remove('chama')});apks.forEach(a=>v?a.removeAttribute('aria-disabled'):a.setAttribute('aria-disabled','true'))};
aceita((()=>{try{return sessionStorage.getItem('aceite')==='1'}catch(e){return false}})());
caixinhas.forEach(c=>c.onclick=()=>{aceita(!aceitou);try{sessionStorage.setItem('aceite',aceitou?'1':'0')}catch(e){}
 /* Na TV, o foco segue sozinho para o botão de baixar: um OK aceita, o outro baixa. */
 if(natv&&aceitou&&c.closest('.aqui')){const b=$('#baixar');b.focus({preventScroll:true});foca(b,!avista(b))}});
const barra=e=>{if(aceitou)return;e.preventDefault();const s=e.currentTarget.closest('section'),c=$('[data-aceite]',s)||$('#instalar [data-aceite]');c.classList.remove('chama');void c.offsetWidth;c.classList.add('chama');c.focus({preventScroll:true});ultimo=performance.now();foca(c,!avista(c))};
apks.forEach(a=>{a.addEventListener('click',barra);a.addEventListener('auxclick',barra)});

/* Abas da instalação */
const abas=$$('[role=tab]');abas.forEach(a=>a.onclick=()=>abas.forEach(b=>{const s=a===b;b.setAttribute('aria-selected',s);$('#'+b.getAttribute('aria-controls')).hidden=!s}));
if(natv){$('#a2').click();
 /* Os três passos têm de caber na primeira tela em todos os idiomas: onde a frase é mais comprida, a letra encolhe um pouco. */
 const cabe=()=>{let k=1;raiz.style.setProperty('--letra',1);while(k>.62&&Math.max($('.aqui .passos').getBoundingClientRect().bottom,$('#baixar').getBoundingClientRect().bottom+8)+scrollY>innerHeight)raiz.style.setProperty('--letra',k-=.03)};cabe();addEventListener('versao',cabe);if(document.fonts)document.fonts.ready.then(cabe);
 const b=aceitou?$('#baixar'):$('.aqui [data-aceite]');b.focus({preventScroll:true});foca(b)}
$('#copiar').onclick=async e=>{const b=e.currentTarget;try{await navigator.clipboard.writeText('fjgs@outlook.com');b.textContent=T('Chave copiada')}catch(x){getSelection().selectAllChildren($('#chave'));b.textContent=T('Chave selecionada')}setTimeout(()=>b.textContent=T('Copiar a chave'),2600)};

/* Crema: o mesmo fundo do launcher, com o mesmo código de desenho, em resolução cheia */
let alvo=[],cor=null;const rgb=h=>[1,3,5].map(i=>parseInt(h.slice(i,i+2),16)/255);pinta();
const FS=`#version 300 es
precision highp float; uniform vec2 size; uniform float time; uniform vec3 deep; uniform vec3 base; uniform vec3 swirl; uniform vec3 accent; uniform float dark; uniform float veil; uniform float side; out vec4 color; float hash(vec2 p) { p = fract(p * vec2(123.34, 345.45)); p += dot(p, p + 34.345); return fract(p.x * p.y); } float noise(vec2 p) { vec2 i = floor(p); vec2 f = fract(p); vec2 u = f * f * f * (f * (f * 6.0 - 15.0) + 10.0); return mix(mix(hash(i), hash(i + vec2(1, 0)), u.x), mix(hash(i + vec2(0, 1)), hash(i + vec2(1, 1)), u.x), u.y); } float fbm(vec2 p) { float v = 0.0; float a = 0.5; for (int i = 0; i < 3; i++) { v += a * noise(p); p = p * 2.03 + vec2(17.1, 9.2); a *= 0.5; } return v; } mat2 turn(float a) { float c = cos(a); float s = sin(a); return mat2(c, -s, s, c); } vec3 paint(vec2 at); void main() { vec2 at = vec2(gl_FragCoord.x, size.y - gl_FragCoord.y); vec3 c = paint(at); vec2 uv = at / size; float low = uv.y < 0.42 ? mix(0.55, 0.42, uv.y / 0.42) : mix(0.42, 1.75, (uv.y - 0.42) / 0.58); c = mix(c, deep, min(veil * low, 0.94)); float x = side > 0.5 ? 1.0 - uv.x : uv.x; c = mix(c, deep, veil * 0.85 * clamp(1.0 - x / 0.6, 0.0, 1.0)); float g = hash(at + 0.5) + hash(at * 1.37 + 7.1) - 1.0; color = vec4(c + g / 255.0, 1.0); } vec3 paint(vec2 at) { vec2 uv = (at - 0.5 * size) / size.y; float t = time * 0.045; vec2 c0 = uv - vec2(0.40, -0.10); float r = length(c0); vec2 s = c0 * turn(-(3.4 * exp(-r * 1.55) + t * 1.6)); vec2 q = vec2(fbm(s * 1.7 + t), fbm(s * 1.7 + vec2(5.2, 1.3) - t)); vec2 p = s * 1.5 + q * 2.2; float v = fbm(p); float fine = noise(p * 8.3 + q * 5.0) * 0.6 + noise(p * 17.0 - q * 7.0) * 0.4; v += (fine - 0.5) * 0.045; float glow = exp(-r * 1.35); vec3 c = mix(deep, base, smoothstep(0.16, 0.50, v)); float milk = smoothstep(0.40, 0.66, v + 0.10 * glow); c = mix(c, swirl, milk * (0.55 + 0.45 * glow)); float vein = pow(max(0.0, 1.0 - abs(v - 0.545) * 12.0), 2.4); c = mix(c, accent, vein * (0.12 + 0.50 * glow)); c = mix(c, accent, milk * milk * glow * glow * 0.20); return mix(c, deep, smoothstep(0.50, 1.30, length(uv * vec2(0.8, 1.1) - vec2(0.12, -0.04))) * 0.65); }`;
function crema(c,limite,veu){const g=c.getContext('webgl2',{antialias:false,depth:false,powerPreference:'low-power'});if(!g)return null;const sh=(ty,src)=>{const x=g.createShader(ty);g.shaderSource(x,src);g.compileShader(x);return x},p=g.createProgram();g.attachShader(p,sh(g.VERTEX_SHADER,'#version 300 es\nin vec2 p;void main(){gl_Position=vec4(p,0,1);}'));g.attachShader(p,sh(g.FRAGMENT_SHADER,FS));g.linkProgram(p);if(!g.getProgramParameter(p,g.LINK_STATUS))return null;g.useProgram(p);g.bindBuffer(g.ARRAY_BUFFER,g.createBuffer());g.bufferData(g.ARRAY_BUFFER,new Float32Array([-1,-1,3,-1,-1,3]),g.STATIC_DRAW);const l=g.getAttribLocation(p,'p');g.enableVertexAttribArray(l);g.vertexAttribPointer(l,2,g.FLOAT,false,0,0);const U=x=>g.getUniformLocation(p,x);let visto=true;new IntersectionObserver(e=>visto=e[0].isIntersecting).observe(c);return t=>{if(!visto)return;const k=Math.min(1,limite/Math.max(1,c.clientWidth)),W=Math.max(2,c.clientWidth*k|0),H=Math.max(2,c.clientHeight*k|0);if(c.width!==W||c.height!==H){c.width=W;c.height=H;g.viewport(0,0,W,H)}g.uniform2f(U('size'),W,H);g.uniform1f(U('time'),t);['deep','base','swirl','accent'].forEach((n,i)=>g.uniform3fv(U(n),cor[i]));g.uniform1f(U('dark'),cor[4][0]);g.uniform1f(U('veil'),veu);g.drawArrays(g.TRIANGLES,0,3)}}
cor=alvo.map(x=>[...x]);const pinceis=[crema($('#crema'),1280,.12),crema($('#fundo'),1280,.22)].filter(Boolean);let quadro=0;
function vive(t){if(t-quadro>48){quadro=t;cor.forEach((c,i)=>c.forEach((_,j)=>c[j]+=(alvo[i][j]-c[j])*.14));pinceis.forEach(p=>p(40+t/1e3))}requestAnimationFrame(vive)}
if(calmo){const um=()=>{cor=alvo.map(x=>[...x]);pinceis.forEach(p=>p(40))};um();caixa.addEventListener('click',um);$('#modo').addEventListener('click',um)}else requestAnimationFrame(vive);
})();
