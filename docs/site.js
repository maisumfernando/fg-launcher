(()=>{
const $=(q,e=document)=>e.querySelector(q),$$=(q,e=document)=>[...e.querySelectorAll(q)],raiz=document.documentElement,calmo=matchMedia('(prefers-reduced-motion:reduce)').matches;
const guarda={get:k=>{try{return localStorage.getItem(k)}catch(e){return null}},set:(k,v)=>{try{localStorage.setItem(k,v)}catch(e){}}};

/* Temas: as mesmas quinze paletas do launcher */
let tema=TEMAS.find(t=>t.id===guarda.get('tema'))||TEMAS[0],claro=guarda.get('claro')==='1';
const cores=()=>claro?tema.claro:tema.escuro;
const caixa=$('#paletas');
TEMAS.forEach(t=>{const b=document.createElement('button');b.dataset.f='';b.setAttribute('role','option');b.textContent=t.nome;b.style.cssText=`--b:${t.escuro.base};--s:${t.escuro.swirl};--c:${t.escuro.accent};--t:${t.escuro.text}`;b.onclick=()=>{tema=t;pinta()};b.dataset.t=t.id;caixa.append(b)});
function pinta(){const c=cores();for(const k in c)raiz.style.setProperty('--'+k,c[k]);raiz.classList.toggle('claro',claro);$$('button',caixa).forEach(b=>b.setAttribute('aria-selected',b.dataset.t===tema.id));$('#tema-nota').textContent=`${tema.nome}: ${tema.nota.toLowerCase()}.`;$('#modo').textContent=claro?'Ver no modo escuro':'Ver no modo claro';$('meta[name=theme-color]').content=c.base;guarda.set('tema',tema.id);guarda.set('claro',claro?'1':'0');alvo=[c.deep,c.base,c.swirl,c.accent].map(rgb)}
$('#modo').onclick=()=>{claro=!claro;pinta()};

/* Aplicativos inventados, para a demonstração não usar marcas de ninguém */
const f=p=>`url("data:image/svg+xml,${encodeURIComponent(`<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 24 24'>${p}</svg>`)}")`;
[['Cine Praça','#b3261e','#5b0f12',"<path d='M7 4v16l13-8z'/>",'Seus favoritos ficam aqui. Segure OK para mover'],['Rádio Sertão','#1f8a5b','#0b3b2a',"<path d='M4 9h3v6H4zM9 4h3v16H9zM14 7h3v10h-3zM19 10h2v4h-2z'/>",'O que tocar aparece no painel e em tela cheia'],['Série+','#274b9f','#0e1c45',"<path d='M10 3h4v7h7v4h-7v7h-4v-7H3v-4h7z'/>",'Tranque com código o que não é para todos'],['Bola em Campo','#2e7d32','#133d18',"<path d='M12 2a10 10 0 100 20 10 10 0 000-20zm0 6a4 4 0 110 8 4 4 0 010-8z'/>",'"Para agora" aprende o que a casa abre em cada horário'],['Álbum','#e09f3e','#9e4a1b',"<circle cx='12' cy='12' r='5'/><path d='M11 1h2v4h-2zM11 19h2v4h-2zM1 11h4v2H1zM19 11h4v2h-4z'/>",'Troque a capa de qualquer aplicativo'],['Pixel Mania','#7b3fc4','#2c1457',"<path d='M3 11h5v5H3zM9.500 11h5v5h-5zM16 11h5v5h-5zM9.500 4.500h5v5h-5z'/>",'Agrupe os jogos numa fileira só deles']].forEach(([n,a,b,s,d])=>{const e=document.createElement('button');e.className='app';e.dataset.f='';e.dataset.diz=d;e.textContent=n;e.style.cssText=`background:linear-gradient(135deg,${a},${b});`;e.style.setProperty('--f',f(s));$('#fila').append(e)});
const relogio=()=>{const d=new Date;$('#hora').textContent=d.toLocaleTimeString('pt-BR',{hour:'2-digit',minute:'2-digit'});const s=d.toLocaleDateString('pt-BR',{weekday:'long',day:'numeric',month:'long'});$('#dia').textContent=s[0].toUpperCase()+s.slice(1)};relogio();setInterval(relogio,5e3);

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
const itens=()=>$$('[data-f]').filter(e=>e.offsetParent!==null);
document.addEventListener('pointerover',e=>{const x=e.target.closest('[data-f]');if(x&&e.pointerType==='mouse'){ultimo=performance.now();foca(x)}});
document.addEventListener('focusin',e=>{const x=e.target.closest('[data-f]');if(x){ultimo=performance.now();foca(x)}});
/* Navegação espacial, como na TV */
function vai(d){const l=itens();if(!dono||!l.includes(dono)){const v=l.find(e=>e.classList.contains('app')&&e.getBoundingClientRect().bottom>0)||l.find(e=>{const r=e.getBoundingClientRect();return r.top>60&&r.bottom<innerHeight})||l[0];ultimo=performance.now();return foca(v,true)}
 const a=dono.getBoundingClientRect(),cx=a.left+a.width/2,cy=a.top+a.height/2;let melhor=null,nota=1e9;for(const e of l){if(e===dono)continue;const r=e.getBoundingClientRect(),x=r.left+r.width/2,y=r.top+r.height/2,h=d==='left'||d==='right',frente=d==='left'?cx-x:d==='right'?x-cx:d==='up'?a.top-r.bottom+8:r.top-a.bottom+8;if(frente<=(h?4:0))continue;const lado=h?Math.max(0,Math.max(r.top-a.bottom,a.top-r.bottom)):Math.max(0,Math.max(r.left-a.right,a.left-r.right));if(h&&lado>4)continue;const p=frente+lado*2.2+Math.abs(h?y-cy:x-cx)*.12;if(p<nota){nota=p;melhor=e}}
 if(melhor){ultimo=performance.now();foca(melhor,true);melhor.focus({preventScroll:true})}}
const teclas={ArrowUp:'up',ArrowDown:'down',ArrowLeft:'left',ArrowRight:'right'};
addEventListener('keydown',e=>{const d=teclas[e.key];if(!d||e.target.closest('input,textarea')||e.altKey||e.ctrlKey||e.metaKey)return;e.preventDefault();vai(d)});
$$('#mao button').forEach(b=>b.onclick=()=>{b.dataset.d==='ok'?dono&&dono.click():vai(b.dataset.d);b.blur&&dono&&dono.focus({preventScroll:true})});

/* Abas da instalação */
const abas=$$('[role=tab]');abas.forEach(a=>a.onclick=()=>abas.forEach(b=>{const s=a===b;b.setAttribute('aria-selected',s);$('#'+b.getAttribute('aria-controls')).hidden=!s}));
if(/Android.*(TV|BRAVIA|AFT)|TCL|BrowseHere/i.test(navigator.userAgent))$('#a2').click();
$('#copiar').onclick=async e=>{const b=e.currentTarget;try{await navigator.clipboard.writeText('fjgs@outlook.com');b.textContent='Chave copiada'}catch(x){getSelection().selectAllChildren($('#chave'));b.textContent='Chave selecionada'}setTimeout(()=>b.textContent='Copiar a chave',2600)};

/* Crema: o mesmo fundo do launcher, em WebGL e a um terço da resolução */
let alvo=[],cor=null;const rgb=h=>[1,3,5].map(i=>parseInt(h.slice(i,i+2),16)/255);pinta();
const FS=`precision highp float;uniform vec2 s;uniform float t;uniform vec3 d,b,w,a;float h(vec2 p){p=fract(p*vec2(123.34,345.45));p+=dot(p,p+34.345);return fract(p.x*p.y);}float n(vec2 p){vec2 i=floor(p),f=fract(p),u=f*f*(3.-2.*f);return mix(mix(h(i),h(i+vec2(1,0)),u.x),mix(h(i+vec2(0,1)),h(i+vec2(1,1)),u.x),u.y);}float m(vec2 p){float v=0.,k=.5;for(int i=0;i<3;i++){v+=k*n(p);p=p*2.03+vec2(17.1,9.2);k*=.5;}return v;}void main(){vec2 p=vec2(gl_FragCoord.x,s.y-gl_FragCoord.y),u=(p-.5*s)/min(s.y,s.x*.7);float q=t*.045;vec2 c=u-vec2(.42,-.12);float r=length(c),g=2.6*exp(-r*1.7)+q*1.6;vec2 o=vec2(c.x*cos(g)-c.y*sin(g),c.x*sin(g)+c.y*cos(g)),e=vec2(m(o*1.9+q),m(o*1.9+vec2(5.2,1.3)-q));float v=m(o*1.6+e*2.1);vec3 k=mix(d,b,smoothstep(.18,.5,v));k=mix(k,w,smoothstep(.42,.72,v)*.95);float z=pow(max(0.,1.-abs(v-.58)*11.),2.2);k=mix(k,a,z*(.2+.42*exp(-r*1.9)));k=mix(k,d,smoothstep(.55,1.35,length(u*vec2(.8,1.1)))*.55);gl_FragColor=vec4(k,1);}`;
function crema(c,div){const g=c.getContext('webgl',{antialias:false,depth:false,powerPreference:'low-power'});if(!g)return null;const sh=(ty,src)=>{const x=g.createShader(ty);g.shaderSource(x,src);g.compileShader(x);return x},p=g.createProgram();g.attachShader(p,sh(g.VERTEX_SHADER,'attribute vec2 p;void main(){gl_Position=vec4(p,0,1);}'));g.attachShader(p,sh(g.FRAGMENT_SHADER,FS));g.linkProgram(p);if(!g.getProgramParameter(p,g.LINK_STATUS))return null;g.useProgram(p);g.bindBuffer(g.ARRAY_BUFFER,g.createBuffer());g.bufferData(g.ARRAY_BUFFER,new Float32Array([-1,-1,3,-1,-1,3]),g.STATIC_DRAW);const l=g.getAttribLocation(p,'p');g.enableVertexAttribArray(l);g.vertexAttribPointer(l,2,g.FLOAT,false,0,0);const U=x=>g.getUniformLocation(p,x);let visto=true;new IntersectionObserver(e=>visto=e[0].isIntersecting).observe(c);return t=>{if(!visto)return;const W=Math.max(2,c.clientWidth/div|0),H=Math.max(2,c.clientHeight/div|0);if(c.width!==W||c.height!==H){c.width=W;c.height=H;g.viewport(0,0,W,H)}g.uniform2f(U('s'),W,H);g.uniform1f(U('t'),t);['d','b','w','a'].forEach((k,i)=>g.uniform3fv(U(k),cor[i]));g.drawArrays(g.TRIANGLES,0,3)}}
cor=alvo.map(x=>[...x]);const pinceis=[crema($('#crema'),3),crema($('#fundo'),2.5)].filter(Boolean);let quadro=0;
function vive(t){if(t-quadro>32){quadro=t;cor.forEach((c,i)=>c.forEach((_,j)=>c[j]+=(alvo[i][j]-c[j])*.09));pinceis.forEach(p=>p(40+t/1e3))}requestAnimationFrame(vive)}
if(calmo){const um=()=>{cor=alvo.map(x=>[...x]);pinceis.forEach(p=>p(40))};um();caixa.addEventListener('click',um);$('#modo').addEventListener('click',um)}else requestAnimationFrame(vive);
})();
