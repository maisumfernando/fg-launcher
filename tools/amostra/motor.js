/* O que faz a apresentação andar: idioma, medida da tela, teclas, passagens, o modo leve e as ferramentas que cada cena usa. */
var D=document,R=D.documentElement,W=window,CENAS={},LEVE=false,RTL=false;
function q(s,e){return (e||D).querySelector(s)}
function qq(s,e){return Array.prototype.slice.call((e||D).querySelectorAll(s))}
function novo(tag,classe,pai,dentro){var e=D.createElement(tag);if(classe)e.className=classe;if(dentro!=null)e.innerHTML=dentro;if(pai)pai.appendChild(e);return e}
function le(id){return JSON.parse(q('#'+id).textContent)}
var DADOS=le('dados'),palco=q('#palco'),slides=qq('#deck>.slide'),N=slides.length;
function sorte(a,b){return a+Math.random()*(b-a)}
function ic(n){return '<svg class="ic" viewBox="0 0 256 256"><use href="#i-'+n.replace('!','-c')+'"/></svg>'}

/* ---- Idioma ---- */
var TX=le('textos'),INDICE={},ACHOU={},LINGUA='pt-BR';
TX.k.forEach(function(k,i){INDICE[k]=i});
function qualLingua(){
  var l=TX.l,quer=[];if(R.lang&&R.lang!=='auto')quer=[R.lang];else quer=(navigator.languages&&navigator.languages.length?navigator.languages:[navigator.language||'en-US']);
  for(var i=0;i<quer.length;i++){var t=quer[i];if(l[t])return t;var a=t.split('-')[0];if(a==='es')return l['es-419']?'es-419':'en-US';for(var k in l)if(k.split('-')[0]===a&&!TX.b[k])return k}
  return 'en-US';
}
function t(k){
  var i=INDICE[k],l=TX.l[LINGUA],b=TX.b[LINGUA],s=i==null?null:l[i];if(s==null&&b)s=TX.l[b][i];return s==null||s===''?(TX.l['pt-BR'][i]||k):s;
}
function rico(s){return s.replace(/Google TV/g,'Google\u00a0TV').replace(/&/g,'&amp;').replace(/</g,'&lt;').replace(/\*([^*]+)\*/g,'<em>$1</em>')}
/* O título entra palavra por palavra. Em japonês e chinês, que não usam espaço, a barra | marca onde a linha pode quebrar. */
function palavras(h){
  var n=0,colado=/^(ja|zh)/.test(LINGUA);
  (function anda(no){Array.prototype.slice.call(no.childNodes).forEach(function(c){
    if(c.nodeType===1){anda(c);return}if(c.nodeType!==3)return;var f=D.createDocumentFragment();
    c.nodeValue.split(colado?/\|/:/([ \n]+)/).forEach(function(w){if(!w)return;if(/^[ \n]+$/.test(w)){f.appendChild(D.createTextNode(' '));return}var p=novo('span','pal',f),s=novo('span','',p);s.textContent=w;s.style.setProperty('--p',n++)});
    no.replaceChild(f,c)})})(h);
}
function traduz(){
  LINGUA=qualLingua();R.lang=LINGUA;RTL=/^(ar|fa|ur)/.test(LINGUA);R.dir=RTL?'rtl':'ltr';
  qq('[data-t]').forEach(function(e){var x=rico(t(e.getAttribute('data-t')));e.innerHTML=e.closest('h2')?x:x.replace(/\|/g,'\u200b')});
  qq('#deck h2').forEach(palavras);
  slides.forEach(function(s){var o=q('.onde',s);if(o)s.setAttribute('data-notes',t('onde')+' '+qq('span',o).map(function(x){return x.textContent}).join(', '))});
}
/* O título fica do maior tamanho que o deixa em menos linhas, e o texto diminui se for preciso: há idiomas com o dobro de letras do português. */
function cabe(s){
  if(s.coube)return;s.coube=true;var c=q('.txt',s),h=c&&q('h2',c);if(!h)return;var larga=c.clientWidth,p=q('.fala',c),alt=parseFloat(getComputedStyle(h).lineHeight)/parseFloat(getComputedStyle(h).fontSize),melhor=0,poucas=99,f,g=42;
  function letra(x){f=x;h.style.fontSize=x+'px'}
  function linhas(){return Math.round(h.offsetHeight/(f*alt))}
  function sobra(){var a=0;for(var i=0;i<c.children.length;i++){var e=c.children[i],m=getComputedStyle(e);a+=e.offsetHeight+parseFloat(m.marginTop)+parseFloat(m.marginBottom)}return a>800||qq('.pal',h).some(function(p){return p.offsetWidth>larga+10})}
  // O destaque que fecha o título ganha uma linha só dele quando isso não custa outra.
  var d=h.lastChild,junto=!d||d.nodeName!=='EM'||h.childNodes.length<2;
  [1,0].forEach(function(b){
    if(b&&junto)return;if(d&&!junto)d.style.display=b?'block':'';var menos=99,m=0;for(var x=124;x>=88;x-=4){letra(x);var n=linhas();if(n<menos&&!sobra()){menos=n;m=x}}
    if(menos<poucas||menos===poucas&&m>melhor+16){poucas=menos;melhor=m;h.bloco=b}});
  if(!junto)d.style.display=h.bloco&&melhor?'block':'';
  if(melhor)letra(melhor);else{letra(88);while(sobra()&&(f>54||g>30)){if(f>54)letra(f-4);if(p&&g>30&&f<76){g-=2;p.style.fontSize=g+'px'}}}
}

/* ---- Imagens: guardadas em texto no arquivo, viram endereços só quando um slide precisa delas ---- */
var FOTOS=null,ENDERECO={},PRONTAS={};
function imagem(n){
  if(ENDERECO[n])return ENDERECO[n];if(!FOTOS)FOTOS=le('imagens');var v=FOTOS[n].split(','),b=atob(v[1]),a=new Uint8Array(b.length);for(var i=0;i<b.length;i++)a[i]=b.charCodeAt(i);
  delete FOTOS[n];return ENDERECO[n]=URL.createObjectURL(new Blob([a],{type:v[0]}));
}
function espera(n){if(PRONTAS[n])return PRONTAS[n];var m=new Image();m.src=imagem(n);return PRONTAS[n]=(m.decode?m.decode():new Promise(function(r){m.onload=m.onerror=r})).then(function(){return m},function(){return m})}
function veste(s){
  var l=qq('[data-img]',s).map(function(e){var n=e.getAttribute('data-img');if(!e.vestida){e.vestida=true;if(e.tagName==='IMG')e.src=imagem(n);else e.style.backgroundImage='url('+imagem(n)+')'}return espera(n)});
  return Promise.race([Promise.all(l),new Promise(function(r){setTimeout(r,1500)})]);
}

/* O tamanho das letras do próximo slide se calcula enquanto este está parado na tela: na hora da passagem, já está pronto. */
function adianta(s){if(s.coube||s===visto)return;s.classList.add('espia');cabe(s);s.classList.remove('espia')}

/* ---- O que uma cena recebe. Tudo o que ela liga aqui se desliga sozinho quando o slide sai ----
   Com a cortina fechada, a cena nasce presa: monta tudo, desenha o primeiro quadro e só começa a andar quando a cortina abre. */
function Conta(el,presa){var c=this;c.el=el;c.vivo=true;c.presa=!!presa;c.fila=[];c.tempos=[];c.leve=LEVE;c.rtl=RTL;c.moves=[]}
Conta.prototype={
  solta:function(){if(!this.presa)return;this.presa=false;var l=this.fila;this.fila=[];if(this.vivo)l.forEach(function(f){f()})},
  t:function(ms,f){var c=this;if(c.presa){c.fila.push(function(){c.t(ms,f)});return 0}var id=setTimeout(function(){if(c.vivo)f()},ms);c.tempos.push(id);return id},
  /* Passos com hora marcada, que recomeçam a cada volta: ciclo(9000,[[0,f],[1200,g]]). */
  ciclo:function(volta,passos){var c=this;(function de(){passos.forEach(function(p){c.t(p[0],p[1])});if(volta)c.t(volta,de)})()},
  cada:function(ms,f){var c=this;(function de(){c.t(ms,function(){f();de()})})()},
  quadro:function(f){var c=this,a=0,um=false;(function de(n){if(!c.vivo)return;if(n&&c.presa&&um){a=0;requestAnimationFrame(de);return}um=!!n;if(n)f(n,a?Math.min(50,n-a):16);a=n;requestAnimationFrame(de)})()},
  /* Move um elemento e o deixa onde parou. */
  move:function(e,quadros,o){
    if(!e)return null;o=typeof o==='number'?{duration:o}:o;var p={duration:o.duration||600,delay:o.delay||0,easing:o.easing||'cubic-bezier(.3,.7,.2,1)',iterations:o.iterations||1,direction:o.direction||'normal',fill:o.fill||'both'};
    if(!e.animate){var u=quadros[quadros.length-1];for(var k in u)if(k!=='offset'&&k!=='easing')e.style[k]=u[k];return null}
    // O navegador do Android 8 só aceita quadros completos: quando falta uma propriedade em algum, cada uma ganha a sua animação.
    var n=quadros.length,tem=function(k){return quadros.filter(function(q){return k in q}).length},pt=['transform','opacity'].filter(tem);
    if(pt.some(function(k){return tem(k)<n})){var ult=null;pt.forEach(function(k){ult=this.move(e,quadros.map(function(q,i){var r={offset:q.offset==null?i/(n-1):q.offset};if(k in q)r[k]=q[k];if(q.easing)r.easing=q.easing;return r}).filter(function(r){return k in r}),o)},this);return ult}
    /* Invisível de todo, a TV nem desenha a peça, e o trabalho cairia na hora de ela aparecer. Com um fio de opacidade, ela já fica pronta. */
    if(quadros[0]&&+quadros[0].opacity===0){var v={};for(var y in quadros[0])v[y]=quadros[0][y];v.opacity=.002;quadros=[v].concat(quadros.slice(1))}
    var a=e.animate(quadros,p);if(this.presa){a.pause();this.fila.push(function(){a.play()})}this.moves.push(a);if(this.moves.length>260)this.moves=this.moves.filter(function(m){return m.playState!=='finished'||m===a});return a},
  fim:function(){this.vivo=false;this.tempos.forEach(clearTimeout);this.moves.forEach(function(m){try{m.cancel()}catch(x){}});this.moves=[]}
};

/* ---- Passagens ---- */
var MOLA='cubic-bezier(.7,0,.2,1)',cortina=q('#cortina'),correndo=[];
function peca(classe,css,dentro){var e=novo('i',classe,cortina,dentro);e.style.cssText=css;return e}
function anda(e,quadros,dur,atraso,curva){if(!e.animate)return Promise.resolve();var a=e.animate(quadros,{duration:dur,delay:atraso||0,easing:curva||MOLA,fill:'both'});correndo.push(a);return new Promise(function(r){a.onfinish=r})}
function limpaCortina(){correndo.forEach(function(a){a.onfinish=null;try{a.cancel()}catch(x){}});correndo=[];cortina.innerHTML='';cortina.style.display='none'}
function cor(s,n){return getComputedStyle(s).getPropertyValue('--'+n).trim()||'#e4ab6b'}
/* faz: as peças vêm de um lugar, cobrem a tela e vão para outro. Cada uma pode esperar a sua vez. */
function faz(p,de,para,dur,n,m){
  function fica(e,k){var f={transform:e.fica||'none'};if('opacity' in k)f.opacity=1;return f}
  return {entra:Promise.all(p.map(function(e,i){var k=de(e,i);return anda(e,[k,fica(e,k)],dur,n(e,i))})),sai:function(){return Promise.all(p.map(function(e,i){var k=para(e,i);return anda(e,[fica(e,k),k],dur,(m||n)(e,i))}))}};
}
function zero(){return 0}
function passo(k){return function(e,i){return i*k}}
function volta(k,n){return function(e,i){return(n-i)*k}}
function some(){return{transform:'scale(0)'}}
function tons(s){return[cor(s,'c'),'#4a3325','#2b1a10','#150903']}
/* Cada uma cobre a tela, troca o slide por trás e descobre. Coberta, a TV tem tempo de desenhar o slide novo sem que se veja um engasgo. */
var COBRE={
  diagonal:function(s,v){
    var p=[cor(s,'c'),'#3b291f','#1c0f08'].map(function(c,i){return peca('pano'+(i===2?' fio':''),'','<b style="background:'+c+'"></b>')});
    return {entra:Promise.all(p.map(function(e,i){return anda(e,[{transform:'translate3d('+v*2950+'px,0,0)'},{transform:'none'}],520,i*75)})),
      sai:function(){return Promise.all(p.map(function(e,i){return anda(e,[{transform:'none'},{transform:'translate3d('+-v*2950+'px,0,0)'}],560,(2-i)*70)}))}}},
  persiana:function(s,v){
    var c=cor(s,'c'),p=[];for(var i=0;i<8;i++)p.push(peca('','left:'+(i*240-1)+'px;top:0;width:243px;height:1080px;background:linear-gradient(90deg,#1c0f08,#2b1a10 92%,'+c+')'));
    function n(i){return v>0?7-i:i}
    return {entra:Promise.all(p.map(function(e,i){e.style.transformOrigin=v>0?'100% 50%':'0 50%';return anda(e,[{transform:'scaleX(0)'},{transform:'none'}],430,n(i)*48)})),
      sai:function(){return Promise.all(p.map(function(e,i){e.style.transformOrigin=v>0?'0 50%':'100% 50%';return anda(e,[{transform:'none'},{transform:'scaleX(0)'}],430,n(i)*48)}))}}},
  iris:function(s){
    var a=peca('','left:-190px;top:-610px;width:2300px;height:2300px;border-radius:50%;background:'+cor(s,'c')),b=peca('','left:-190px;top:-610px;width:2300px;height:2300px;border-radius:50%;background:#1c0f08'),m=peca('','left:830px;top:410px;width:260px;height:260px;color:'+cor(s,'c'),'<svg width="260" height="260"><use href="#marca"/></svg>');
    anda(m,[{opacity:0,transform:'scale(.3) rotate(-140deg)'},{opacity:1,transform:'none'}],520,160,'cubic-bezier(.2,.9,.2,1)');
    return {entra:Promise.all([anda(a,[{transform:'scale(0)'},{transform:'none'}],560),anda(b,[{transform:'scale(0)'},{transform:'none'}],560,110)]),
      sai:function(){a.style.opacity=0;anda(m,[{opacity:1,transform:'none'},{opacity:0,transform:'scale(3) rotate(60deg)'}],380,0,'ease-in');return anda(b,[{opacity:1,transform:'none'},{opacity:0,transform:'scale(1.25)'}],420,0,'ease-out')}}},
  portas:function(s){
    var c=cor(s,'c'),a=peca('','left:0;top:0;width:962px;height:1080px;background:linear-gradient(90deg,#0d0401,#2b1a10);border-right:6px solid '+c),b=peca('','left:958px;top:0;width:962px;height:1080px;background:linear-gradient(270deg,#0d0401,#2b1a10);border-left:6px solid '+c);
    a.style.transformOrigin='0 50%';b.style.transformOrigin='100% 50%';
    return {entra:Promise.all([anda(a,[{transform:'translate3d(-980px,0,0)'},{transform:'none'}],480),anda(b,[{transform:'translate3d(980px,0,0)'},{transform:'none'}],480)]),
      sai:function(){return Promise.all([anda(a,[{transform:'none'},{transform:'rotateY(-96deg)'}],620),anda(b,[{transform:'none'},{transform:'rotateY(96deg)'}],620)])}}},
  escada:function(s,v){
    var c=cor(s,'c'),p=[];for(var i=0;i<6;i++)p.push(peca('','left:0;top:'+(i*180-1)+'px;width:1920px;height:183px;background:'+(i%2?'#1c0f08':'#24150c')+';border-left:12px solid '+c+';border-right:12px solid '+c));
    return {entra:Promise.all(p.map(function(e,i){return anda(e,[{transform:'translate3d('+v*1960+'px,0,0)'},{transform:'none'}],470,i*52)})),
      sai:function(){return Promise.all(p.map(function(e,i){return anda(e,[{transform:'none'},{transform:'translate3d('+-v*1960+'px,0,0)'}],470,(5-i)*52)}))}}},
  quadros:function(s,v){
    var p=[],c=cor(s,'c');for(var y=0;y<3;y++)for(var x=0;x<6;x++){var e=peca('','left:'+(x*320-1)+'px;top:'+(y*360-1)+'px;width:323px;height:363px;background:'+((x+y)%2?'#1c0f08':'#26160d'));e.n=(v>0?5-x:x)+y;p.push(e)}
    return {entra:Promise.all(p.map(function(e){return anda(e,[{transform:'rotateY(90deg)',opacity:0},{transform:'none',opacity:1}],380,e.n*46)})),
      sai:function(){return Promise.all(p.map(function(e){return anda(e,[{transform:'none',opacity:1},{transform:'rotateX(-90deg)',opacity:0}],400,e.n*46)}))}}},
  // A câmera fecha as seis lâminas e abre.
  obturador:function(s){
    var c=cor(s,'c'),p=[];for(var i=0;i<6;i++){var e=peca('','left:960px;top:540px;width:1500px;height:1500px;transform-origin:0 0;background:'+(i%2?'#1c0f08':'#24150c'),'<b style="position:absolute;left:0;top:0;width:6px;height:700px;background:linear-gradient(180deg,'+c+',transparent)"></b>');e.g=i*60;e.fica='rotate('+e.g+'deg) translate3d(0px,0px,0px)';p.push(e)}
    function fora(k){return function(e){return{transform:'rotate('+(e.g+k)+'deg) translate3d(1160px,0px,0px)'}}}
    return faz(p,fora(-70),fora(70),600,zero)},
  // Teclas redondas crescem a partir do meio.
  pontos:function(s){
    var p=[],c=cor(s,'c');for(var y=0;y<5;y++)for(var x=0;x<9;x++){var e=peca('','left:'+Math.round(x*213.3-50)+'px;top:'+(y*216-48)+'px;width:314px;height:314px;border-radius:50%;background:'+(x===4&&y===2?c:(x+y)%2?'#1c0f08':'#26160d'));e.n=Math.sqrt((x-4)*(x-4)+(y-2)*(y-2))*72;if(!e.n)e.style.zIndex=1;p.push(e)}
    return faz(p,some,some,400,function(e){return e.n})},
  // Quatro janelas ocupam a tela e se recolhem na barra.
  janelas:function(s){
    var c=cor(s,'c'),p=[[0,0],[1,0],[0,1],[1,1]].map(function(k,i){var e=peca('','left:'+(k[0]*960-2)+'px;top:'+(k[1]*540-2)+'px;width:964px;height:544px;background:'+(i%3?'#24150c':'#1c0f08')+';border-top:36px solid '+(i===3?c:'#3b291f'));e.k=k;return e});
    return faz(p,function(e){return{transform:'translate3d('+(e.k[0]?1100:-1100)+'px,'+(e.k[1]?640:-640)+'px,0px) scale(.4)'}},function(e){return{transform:'translate3d('+(e.k[0]?-480:480)+'px,'+(e.k[1]?300:840)+'px,0px) scale(.02)'}},520,passo(60))},
  // Cartas de slide caem sobre a tela, e o maço vira para cima.
  baralho:function(s,v){
    return faz(tons(s).map(function(c){return peca('','left:0;top:0;width:1920px;height:1080px;background:'+c)}),function(e,i){return{transform:'translate3d('+v*(700-i*200)+'px,1500px,0px) rotate('+v*(26-i*5)+'deg)'}},function(e,i){return{transform:'translate3d(0px,-1500px,0px) rotate('+-v*(6+i*4)+'deg)'}},560,passo(85),volta(70,3))},
  // Ondas de sinal saem do canto onde o celular está.
  sinal:function(s,v){
    return faz(tons(s).map(function(c){var e=peca('','left:'+(v>0?1355:-565)+'px;top:515px;width:1130px;height:1130px;border-radius:50%;background:'+c);e.fica='scale(4)';return e}),some,some,600,passo(95),volta(75,3))},
  // Faixas de cinema fecham no meio, com um risco de luz.
  cinema:function(s){
    var c=cor(s,'c'),p=[peca('','left:0;top:0;width:1920px;height:542px;background:linear-gradient(180deg,#0d0401,#24150c)'),peca('','left:0;top:539px;width:1920px;height:542px;background:linear-gradient(0deg,#0d0401,#24150c)')],r=peca('','left:0;top:536px;width:1920px;height:8px;background:'+c);
    anda(r,[{transform:'scaleX(0)'},{transform:'none'}],380,240);var f=faz(p,function(e,i){return{transform:'translate3d(0px,'+(i?560:-560)+'px,0px)'}},function(e,i){return{transform:'translate3d(0px,'+(i?560:-560)+'px,0px)'}},500,zero),sai=f.sai;
    f.sai=function(){anda(r,[{transform:'none',opacity:1},{transform:'scaleX(0)',opacity:0}],260);return sai()};return f},
  // Uma bola atravessa e leva o campo junto.
  bola:function(s,v){
    var p=[cor(s,'c'),'#12301e'].map(function(c){var e=peca('','left:622px;top:202px;width:676px;height:676px;border-radius:50%;background:'+c);e.fica='translate3d(0px,0px,0px) scale(4)';return e}),b=peca('','left:790px;top:370px;width:340px;height:340px;font-size:340px;color:#fff8ee',ic('soccer!'));
    function em(x,g){return{transform:'translate3d('+x+'px,0px,0px) rotate('+g+'deg)'}}
    anda(b,[em(v*1500,v*420),em(0,0)],640,60,'cubic-bezier(.3,.6,.3,1)');var f=faz(p,function(){return{transform:'translate3d('+v*2400+'px,0px,0px) scale(4)'}},function(){return{transform:'translate3d('+-v*2400+'px,0px,0px) scale(4)'}},620,passo(90),volta(80,1)),sai=f.sai;
    f.sai=function(){anda(b,[em(0,0),em(-v*1500,-v*420)],520,0,'cubic-bezier(.6,0,.8,.5)');return sai()};return f},
  // Um leque de amostras de cor abre a partir da base.
  leque:function(s,v){
    return faz(['#7a3f14','#6b2b2b','#2c4f3c','#244463','#4b3766','#7a5a1c','#3b5a2b','#623248','#2b1a10'].map(function(c,i){var e=peca('','left:640px;top:-800px;width:640px;height:2300px;transform-origin:50% 100%;background:'+c);e.fica='rotate('+v*(i-4)*16.5+'deg)';return e}),function(){return{transform:'rotate('+-v*112+'deg)'}},function(){return{transform:'rotate('+v*112+'deg)'}},560,volta(34,8))},
  // Blocos caem até encher a tela, e o chão some.
  blocos:function(s){
    var p=[],c=cor(s,'c'),m=['#1c0f08','#26160d','#3b291f'];for(var y=0;y<5;y++)for(var x=0;x<8;x++){var k=(x*5+y*3)%11,e=peca('','left:'+(x*240-1)+'px;top:'+(y*216-1)+'px;width:242px;height:218px;background:'+(k===4?c:m[k%3]));e.n=(x*3%8)*30+(4-y)*48;p.push(e)}
    return faz(p,function(){return{transform:'translate3d(0px,-1200px,0px)'}},function(){return{transform:'translate3d(0px,1200px,0px)'}},420,function(e){return e.n})},
  // A noite desce em camadas e sobe de volta.
  anoitece:function(s){
    var c=cor(s,'c');function alto(){return{transform:'translate3d(0px,-1300px,0px)'}}
    return faz(['#34488c','#1d2b5c','#111a3c','#0a1024'].map(function(t,i){return peca('','left:-160px;top:-10px;width:2240px;height:1270px;border-radius:0 0 50% 50%/0 0 170px 170px;background:'+t+(i===3?';border-bottom:6px solid '+c:''))}),alto,alto,560,passo(80),volta(70,3))},
  // Colunas se encaixam de cima e de baixo, e trocam de lado ao sair.
  pente:function(s,v){
    var c=cor(s,'c'),p=[];for(var i=0;i<8;i++)p.push(peca('','left:'+(i*240-1)+'px;top:-4px;width:242px;height:1088px;background:'+(i%2?'#1c0f08':'#2b1a10')+';border-'+(i%2?'top':'bottom')+':8px solid '+c));
    function para(k){return function(e,i){return{transform:'translate3d(0px,'+(i%2?k:-k)+'px,0px)'}}}
    return faz(p,para(1110),para(-1110),500,v>0?passo(38):volta(38,7))},
  // Um risco sobe em cada coluna e engorda até virar vela; na saída, elas emagrecem de volta.
  velas:function(s,v){
    var c=cor(s,'c'),r=[],p=[],i;for(i=0;i<10;i++)r.push(peca('','left:'+(i*192+92)+'px;top:0;width:8px;height:1080px;background:'+c));for(i=0;i<10;i++)p.push(peca('','left:'+(i*192-1)+'px;top:0;width:194px;height:1080px;background:'+(i%3===1?'#26160d':'#1c0f08')));
    function n(i){return(v>0?9-i:i)*34}
    return {entra:Promise.all(r.map(function(e,i){e.style.transformOrigin='50% '+(i%2?0:100)+'%';return anda(e,[{transform:'scaleY(0)'},{transform:'none'}],320,n(i))}).concat(p.map(function(e,i){return anda(e,[{transform:'scaleX(0)'},{transform:'none'}],380,200+n(i))}))),
      sai:function(){return Promise.all(p.map(function(e,i){return anda(e,[{transform:'none'},{transform:'scaleX(0)'}],380,n(i))}).concat(r.map(function(e,i){e.style.transformOrigin='50% '+(i%2?100:0)+'%';return anda(e,[{transform:'none'},{transform:'scaleY(0)'}],320,240+n(i))})))}}},
  // A barra enche, abre e cobre a tela.
  carga:function(s){
    var p=[cor(s,'c'),'#1c0f08'].map(function(c){return peca('','left:0;top:0;width:1920px;height:1080px;background:'+c)});
    return {entra:Promise.all(p.map(function(e,i){return anda(e,[{transform:'scale(0,.02)'},{transform:'scale(1,.02)',offset:.55},{transform:'scale(1,1)'}],820,i*70,'cubic-bezier(.5,0,.2,1)')})),
      sai:function(){return Promise.all(p.map(function(e,i){e.style.transformOrigin='50% 0';return anda(e,[{transform:'scale(1,1)'},{transform:'scale(1,0)'}],480,(1-i)*80)}))}}},
  // As duas barras de uma pausa fecham a tela, uma de cima e outra de baixo, e o filme segue.
  pausa:function(s){
    var c=cor(s,'c'),p=[0,1].map(function(i){return peca('','left:'+(i*960-2)+'px;top:-2px;width:964px;height:1084px;background:'+(i?'#24150c':'#1c0f08')+';border-'+(i?'top':'bottom')+':14px solid '+c)}),m=peca('','left:860px;top:440px;width:200px;height:200px;font-size:200px;color:'+c,ic('play!'));
    anda(m,[{opacity:0,transform:'scale(.2)'},{opacity:1,transform:'none'}],420,260,'cubic-bezier(.2,.9,.2,1)');
    function sai(k){return function(e,i){return{transform:'translate3d(0px,'+(i?k:-k)+'px,0px)'}}}
    var f=faz(p,sai(1110),sai(-1110),520,passo(70)),fim=f.sai;f.sai=function(){anda(m,[{opacity:1,transform:'none'},{opacity:0,transform:'scale(2.4)'}],340,0,'ease-in');return fim()};return f},
  // Nuvens entram dos dois lados, se juntam no meio e se abrem de novo.
  nuvens:function(s){
    var c=cor(s,'c'),p=[0,1,2,3].map(function(i){var d=i%2,t=i<2?c:'#24324a',b='';for(var y=0;y<5;y++){var z=y%2?360:440;b+='<b style="position:absolute;'+(d?'left':'right')+':'+-(z*.44)+'px;top:'+(y*250-120)+'px;width:'+z+'px;height:'+z+'px;border-radius:50%;background:'+t+'"></b>'}
      var e=peca('',(d?'left:940px':'left:-60px')+';top:-10px;width:1040px;height:1100px;background:'+t,b);e.d=d;return e});
    function fora(e){return{transform:'translate3d('+(e.d?1320:-1320)+'px,0px,0px)'}}
    return faz(p,fora,fora,560,function(e,i){return i<2?0:110},function(e,i){return i<2?110:0})},
  // Uma lupa atravessa a tela, chega perto e a enche.
  lente:function(s,v){
    var c=cor(s,'c'),e=peca('','left:650px;top:230px;width:620px;height:620px;border-radius:50%;background:#1c0f08;border:40px solid '+c,'<b style="position:absolute;left:478px;top:478px;width:330px;height:84px;border-radius:42px;background:'+c+';transform-origin:0 50%;transform:rotate(45deg)"></b>');
    function em(x,y,k){return{transform:'translate3d('+x*v+'px,'+y+'px,0px) scale('+k+')'}}
    function o(q,n){q.offset=n;return q}
    return {entra:anda(e,[em(1500,420,.7),o(em(0,0,1),.5),em(0,0,4.3)],820,0,'cubic-bezier(.5,0,.2,1)'),sai:function(){return anda(e,[em(0,0,4.3),o(em(0,0,1),.5),em(-1500,-420,.7)],700,0,'cubic-bezier(.6,0,.4,1)')}}},
  // Molduras vêm do fundo, uma dentro da outra.
  tunel:function(s,v){
    return faz(tons(s).concat(['#0d0401']).map(function(c){return peca('','left:0;top:0;width:1920px;height:1080px;background:'+c)}),some,function(){return{transform:'scale(0) rotate('+v*40+'deg)'}},520,passo(85),volta(65,4))}
};
/* As leves mexem só uma ou duas peças grandes: são as da TV fraca. */
var LEVES=['diagonal','portas','cinema','carga'];
function qualPassa(i,de){var q=(i>de?slides[i]:slides[de]).getAttribute('data-passa');return LEVE&&LEVES.indexOf(q)<0?LEVES[i%4]:q}
var at=-1,vez=0,visto=null,conta=null,luzAgora=0,medindo=0;
function mostra(s,presa){
  // A troca para o modo leve só aparece aqui, com a cortina fechada.
  if(LEVE)R.classList.add('leve');
  if(conta){conta.fim();conta=null}if(visto){visto.classList.remove('presa');if(visto!==s)visto.classList.remove('na')}visto=s;s.classList.remove('na');void s.offsetWidth;if(presa)s.classList.add('presa');s.classList.add('na');cabe(s);
  D.body.className=s.getAttribute('data-slide')==='capa'?'capa-on':'';
  var c=conta=new Conta(s,presa),f=CENAS[s.getAttribute('data-slide')];if(f)try{f(s,c)}catch(x){if(W.console)console.error(x)}
}
function solta(){if(conta&&conta.presa){visto.classList.remove('presa');conta.solta()}}
/* A TV já desenhou o slide novo? Os quadros voltam ao ritmo quando não falta mais nada. Quem é muito lenta não espera para sempre. */
function calma(meu,f){
  var ini=0,ant=0,bons=0;requestAnimationFrame(function de(n){
    if(meu!==vez)return;if(!ini)ini=n;else bons=n-ant<40?bons+1:0;ant=n;if(bons>=3||n-ini>450)f();else requestAnimationFrame(de)});
}
function acende(s,atras){
  var l=qq('.luz'),n=l[luzAgora^=1],v=l[luzAgora^1],c=s.getAttribute('data-luz').split(' ');
  qq('i',n).forEach(function(i,k){i.style.background='radial-gradient(circle,'+c[k]+' 0,transparent 68%)'});
  n.style.transition=v.style.transition=atras?'none':'opacity 1.1s';n.style.opacity=1;v.style.opacity=0;
}
function marca(){
  slides.forEach(function(s,i){s.setAttribute('aria-hidden',i===at?'false':'true')});
  var r=qq('.rolo i'),n=at+1;[Math.floor(n/10),n%10].forEach(function(d,i){r[i].style.transform='translate3d(0,'+-d*42+'px,0)'});
  qq('#trilha b').forEach(function(b,i){b.style.transform=i<=at?'none':''});
}
function vai(i){
  i=Math.max(0,Math.min(N-1,i));if(i===at)return;var de=at,meu=++vez,s=slides[i],v=(i>de?1:-1)*(RTL?-1:1),corrido=correndo.length>0,direto=de<0||corrido||!palco.animate;at=i;marca();limpaCortina();if(direto)acende(s);
  function pronto(){return veste(s)}
  function depois(){
    if(meu!==vez)return;if(at+1<N){setTimeout(function(){if(meu===vez)veste(slides[at+1])},500);setTimeout(function(){if(meu===vez)adianta(slides[at+1])},2200);}mede(meu)}
  // O primeiro slide só surge. Quem passa vários de uma vez vê a troca na hora, sem esperar a cortina.
  if(direto){pronto().then(function(){if(meu!==vez)return;mostra(s);if(palco.animate){cortina.style.display='block';anda(peca('','left:0;top:0;width:1920px;height:1080px;background:#0d0401'),[{opacity:1},{opacity:0}],de<0?700:180,0,'ease-out').then(function(){if(meu===vez)limpaCortina();depois()})}else depois()});return}
  // Se a TV perder o fim de uma animação, o slide novo aparece assim mesmo.
  setTimeout(function(){if(meu!==vez||visto===s&&cortina.style.display==='none')return;limpaCortina();if(visto!==s)mostra(s);solta();depois()},5200);
  cortina.style.display='block';var p=COBRE[qualPassa(i,de)](s,v),ja=pronto();
  Promise.all([p.entra,ja]).then(function(){
    if(meu!==vez)return;var t0=performance.now();acende(s,true);mostra(s,true);
    calma(meu,function(){
      W.__coberta=[t0,performance.now()];p.sai().then(function(){if(meu!==vez)return;limpaCortina();depois()});
      // As animações do slide começam um instante depois da cortina, para as duas não disputarem o mesmo quadro.
      setTimeout(function(){if(meu===vez)solta()},90)})});
}

/* ---- Modo leve: o launcher avisa quando a TV tem pouca memória, e a página também se mede enquanto passa ---- */
function alivia(){LEVE=true}
function mede(meu){
  if(LEVE)return;var n=0,ini=0,ult=0,lentos=0;
  setTimeout(function(){requestAnimationFrame(function de(a){
    if(meu!==vez||D.hidden)return;if(!ini)ini=a;else if(a-ult>34)lentos++;ult=a;n++;
    if(a-ini<2200){requestAnimationFrame(de);return}
    var q=n/((a-ini)/1000);W.__quadros=Math.round(q);if(q<30||lentos>n*.3){if(++medindo>=2)alivia()}else medindo=0})},1300);
}

/* ---- Tela, teclas e mouse ---- */
function medida(){
  var w=innerWidth,h=innerHeight,k=Math.min(w/1920,h/1080),x=(w-1920*k)/2,y=(h-1080*k)/2;
  palco.style.transform=Math.abs(k-1)<.002&&Math.abs(x)<1&&Math.abs(y)<1?'none':'translate('+x+'px,'+y+'px) scale('+k+')';
}
var FRENTE={ArrowRight:1,ArrowDown:1,PageDown:1,' ':1,Enter:1,n:1},VOLTA={ArrowLeft:1,ArrowUp:1,PageUp:1,Backspace:1,p:1};
function cheia(){if(D.fullscreenElement)D.exitFullscreen();else if(R.requestFullscreen)R.requestFullscreen()}
function tecla(e){
  var k=e.key,d=0;if(e.ctrlKey||e.altKey||e.metaKey)return;if(FRENTE[k])d=1;else if(VOLTA[k])d=-1;
  if(d)vai(at+d);else if(k==='Home')vai(0);else if(k==='End')vai(N-1);else if(k==='f'||k==='F')cheia();else return;e.preventDefault();
}
W.goToSlide=vai;
function comeca(){
  traduz();if(R.getAttribute('data-leve')==='1'||navigator.deviceMemory&&navigator.deviceMemory<=1)alivia();
  var dez='';for(var i=0;i<10;i++)dez+='<b>'+i+'</b>';qq('.rolo i').forEach(function(r){r.innerHTML=dez});q('#topo .conta em').textContent='/ '+N;q('#trilha').innerHTML=new Array(N+1).join('<i><b></b></i>');
  var po=q('.po');for(i=0;i<12;i++){var g=novo('i','',po);g.style.cssText='left:'+Math.round(sorte(0,1900))+'px;top:'+Math.round(sorte(500,1080))+'px;animation-delay:-'+sorte(0,14).toFixed(1)+'s;animation-duration:'+sorte(11,19).toFixed(1)+'s'}
  medida();W.addEventListener('resize',medida);D.addEventListener('keydown',tecla);
  var mao=q('#mao'),some=0;D.addEventListener('mousemove',function(e){if(e.sourceCapabilities&&e.sourceCapabilities.firesTouchEvents)return;mao.classList.add('vem');clearTimeout(some);some=setTimeout(function(){mao.classList.remove('vem')},2200)});
  D.addEventListener('click',function(e){var b=e.target.closest&&e.target.closest('[data-vai]');if(b){var v=b.getAttribute('data-vai');b.blur();if(v==='cheia')cheia();else vai(at+ +v)}else vai(at+(e.clientX<innerWidth*.25?-1:1))});
  var h=/^#(\d+)$/.exec(location.hash),ini=h?h[1]-1:0,foi=false;function ja(){if(!foi){foi=true;vai(ini)}}
  if(D.fonts&&D.fonts.load)D.fonts.load('800 100px FG').then(ja,ja);setTimeout(ja,900);
}
/* Aplicativos de mentira, os mesmos das telas do site: nenhum nome ou marca de verdade. */
var CORES=[['#c23a31','#7c1d1f'],['#23935c','#0f5233'],['#3d73d6','#1d3d8c'],['#6aa836','#345f16'],['#c4722e','#7a3f14'],['#8a55d6','#4a2885'],['#2f8f9c','#14505a'],['#cf5b86','#852a50']];
function app(i,mais,classe){
  var g=[ic('film'),ic('waves'),ic('play'),ic('soccer'),ic('image'),ic('game'),ic('newspaper'),ic('baby')],n=[t('s:apps.0'),t('s:apps.1'),t('s:apps.2'),t('s:apps.3'),t('s:apps.4'),t('s:apps.5'),t('s:apps.6'),t('s:apps.7')],k=i%8;
  return '<div class="app '+(classe||'')+'" style="background:linear-gradient(135deg,'+CORES[k][0]+','+CORES[k][1]+');'+(mais||'')+'">'+g[k]+'<b>'+n[k]+'</b></div>';
}
function hora(){var d=new Date();return ('0'+d.getHours()).slice(-2)+':'+('0'+d.getMinutes()).slice(-2)}
function dia(){try{return new Date().toLocaleDateString(LINGUA,{weekday:'long',day:'numeric',month:'long'})}catch(x){return ''}}
