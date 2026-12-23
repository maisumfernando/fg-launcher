/* No endereço principal, quem chega vai para a página no idioma da TV, do celular ou do computador. A regra é a do launcher: o
   mesmo idioma e país; depois, o mesmo idioma; por último, o inglês. O que a pessoa escolhe no botão do globo vale mais. */
(()=>{
const L=window.IDIOMAS,pede=/[?&]l=([\w-]+)/.exec(location.search),lembra=v=>{try{if(v)localStorage.setItem('idioma',v);return localStorage.getItem('idioma')}catch(e){return v}};
const acha=lista=>{const tags=Object.keys(L);for(let x of lista){x=(x||'').replace(/^in\b/,'id').toLowerCase();const lg=x.split('-')[0],igual=tags.find(t=>t.toLowerCase()===x)||tags.find(t=>t.split('-')[0]===lg);if(igual)return igual}return'en-US'};
let v=pede&&pede[1] in L?pede[1]:null;
if(v)lembra(v);else v=lembra();
if(!(v in L)){
 /* Os buscadores leem a página em português e acham as outras pelos endereços no alto dela. */
 if(/bot|crawl|spider|slurp|externalhit|whatsapp|telegram|preview/i.test(navigator.userAgent))return;
 v=acha(navigator.languages&&navigator.languages.length?navigator.languages:[navigator.language])}
if(!L[v])return;
document.documentElement.style.visibility='hidden';
const para=new URL(L[v]+'/'+location.pathname.split('/').pop(),location.href),pedidos=new URLSearchParams(location.search);
pedidos.delete('l');para.search=pedidos.toString();para.hash=location.hash;location.replace(para);
})();
