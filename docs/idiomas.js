/* A lista de idiomas, aberta pelo botão do globo. O Voltar da TV e o Esc fecham a lista, em vez de sair da página. */
(()=>{
const $=q=>document.querySelector(q),caixa=$('#linguas'),botao=$('#lingua'),fim=$('#fecha-linguas');let aberta=false;
const mostra=v=>{aberta=v;caixa.hidden=!v;document.documentElement.classList.toggle('parada',v);(v?$('#linguas [aria-current]'):botao).focus({preventScroll:!v})};
const fecha=()=>{if(aberta)history.back()};
botao.onclick=()=>{history.pushState({linguas:1},'');mostra(true)};
addEventListener('popstate',()=>{if(aberta)mostra(false)});
addEventListener('keydown',e=>{if(aberta&&(e.key==='Escape'||e.key==='GoBack')){e.preventDefault();fecha()}});
fim.onclick=fecha;caixa.onclick=e=>{if(e.target===caixa)fecha()};
/* O foco não sai da lista enquanto ela está aberta. */
document.addEventListener('focusin',e=>{if(aberta&&!caixa.contains(e.target))fim.focus()});
caixa.querySelectorAll('a').forEach(a=>a.addEventListener('click',e=>{
 if(e.ctrlKey||e.metaKey||e.shiftKey)return;
 e.preventDefault();try{localStorage.setItem('idioma',a.dataset.l)}catch(x){}
 const u=new URL(a.href);u.pathname+=location.pathname.split('/').pop();
 if(/[?&]tv\b/.test(location.search))u.searchParams.set('tv','');
 u.hash=location.hash;location.replace(u)}));
})();
