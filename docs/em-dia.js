/* A página em dia. Um navegador que reabre uma aba guardada mostra a cópia velha sem perguntar nada ao site. Por isso a própria página pergunta, ao
   abrir e quando a pessoa volta a ela, qual é o selo da que está no ar (selo.txt, feito por tools/site/gerar.py) e, se não for o dela, recarrega.
   Este código vai no começo do temas.js, que todas as páginas já publicadas chamam: uma cópia velha que busque esse arquivo também se atualiza.
   Só recarrega depois de ver a página nova chegar inteira, no máximo duas vezes em dez minutos, e nunca no meio do uso: aí espera a pessoa sair da
   página ou parar no alto dela. Sem internet, não faz nada. O endereço fica como está, com o idioma, o "?tv" e o que vem depois do "#".
   É lido por navegadores de TV antigos: nada de sintaxe nova aqui. */
(()=>{try{
if(window.EM_DIA||!window.fetch||!document.currentScript)return;window.EM_DIA=1;
const marca=document.querySelector('meta[name="selo"]'),meu=marca?marca.content:'',onde=new URL('selo.txt',document.currentScript.src).href;
let olhou=0,mexeu=0,novo='',espera=0,cedo=0;
['pointerdown','touchstart','wheel','keydown'].forEach(e=>addEventListener(e,()=>{mexeu=Date.now()},{capture:true,passive:true}));
/* Quantas vezes esta aba já recarregou nos últimos dez minutos; -1 quando o navegador não deixa guardar. */
const vezes=mais=>{try{const v=(sessionStorage.getItem('em-dia')||'').split(':'),n=Date.now()-v[1]<6e5?+v[0]:0;if(mais)sessionStorage.setItem('em-dia',(n+1)+':'+Date.now());return n}catch(e){return-1}};
const troca=()=>{const n=novo,u=new URL(location.href),q=new URLSearchParams(u.search),v=vezes();novo='';clearInterval(espera);
 if(!n||v>1||q.get('v')===n)return;vezes(1);
 if(!v)return location.reload();
 /* Recarregar não bastou: um endereço que o navegador nunca viu não tem cópia guardada. */
 q.set('v',n);u.search=q.toString();location.replace(u.href)};
const livre=()=>{if(novo&&(document.hidden||Date.now()-mexeu>15e3&&scrollY<innerHeight/2))troca()};
const confere=()=>{if(novo||Date.now()-olhou<6e4)return;const ini=olhou=Date.now();
 fetch(onde+'?'+ini,{cache:'no-store'}).then(r=>r.ok?r.text():'').then(s=>{s=s.trim();if(!/^[0-9a-f]{12}$/.test(s)||s===meu)return;
  return fetch(location.href.split('#')[0],{cache:'reload'}).then(r=>r.ok?r.text():'').then(t=>{
   /* O selo já mudou, mas a página nova ainda não chegou a este canto da rede: tenta de novo daqui a pouco. */
   if(t.indexOf('<meta name="selo" content="'+s+'">')<0){if(cedo++<15)setTimeout(confere,61e3);return}
   novo=s;if(mexeu>ini)espera=setInterval(livre,3e3);else troca()})}).catch(()=>{})};
document.addEventListener('visibilitychange',()=>{document.hidden?livre():confere()});
addEventListener('pageshow',e=>{if(e.persisted){olhou=0;confere()}});
confere()}catch(e){}})();
