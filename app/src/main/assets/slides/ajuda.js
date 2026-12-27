/* Vai dentro de cada apresentação em HTML, antes de tudo o que é dela. Conta os slides, diz em qual se está e abre outro quando o launcher pede.
   Só o launcher a chama, de fora; ela não dá à página nenhum acesso à TV, e o que ela responde é tratado como palpite, porque a página pode mentir. */
(() => {
  'use strict';
  if (window.top !== window || window.__fgSlides) return;
  const W = window, D = document, q = (s, e) => { try { return [...(e || D).querySelectorAll(s)]; } catch (x) { return []; } };
  const num = v => Number.isFinite(+v) ? Math.trunc(+v) : -1, clean = (s, n) => String(s || '').replace(/\s+/g, ' ').trim().slice(0, n);

  // A TV se apresenta como um celular enorme; aqui a página é montada na largura de um projetor.
  // A escala vai escrita: sem ela, o navegador encolhe a página inteira para caber também o slide que espera fora da tela, ao lado.
  let span = 0;
  const wide = () => {
    const h = D.head || D.documentElement; if (!h) return; const a = q('meta[name=viewport]'), v = W.visualViewport, is = v ? v.width * v.scale : 0;
    if (is > 0 && Math.abs(is - span) > 1) span = Math.round(is * 10) / 10;
    let m = a[a.length - 1]; if (!m) { m = D.createElement('meta'); m.name = 'viewport'; h.append(m); }
    const k = (span / 1920).toFixed(5), how = 'width=1920' + (span ? `, initial-scale=${k}, minimum-scale=${k}, maximum-scale=${k}` : ''); if (m.content !== how) m.content = how;
  };
  if (W.visualViewport) W.visualViewport.addEventListener('resize', wide); W.addEventListener('load', wide);
  const eye = new MutationObserver(wide); eye.observe(D, {childList: true, subtree: true});
  D.addEventListener('DOMContentLoaded', () => { wide(); eye.disconnect(); });

  // Caminhos que não passam pelo launcher: uma apresentação não precisa deles.
  for (const k of ['RTCPeerConnection', 'webkitRTCPeerConnection', 'WebTransport']) try { delete W[k]; Object.defineProperty(W, k, {value: undefined}); } catch (x) {}

  // A tela já está cheia. Quando a página pede isso para ela toda, ouve que sim, e nada pisca.
  let full = null; const say = () => { D.dispatchEvent(new Event('fullscreenchange', {bubbles: true})); D.dispatchEvent(new Event('webkitfullscreenchange', {bubbles: true})); };
  const E = Element.prototype, ask = E.requestFullscreen || E.webkitRequestFullscreen, out = D.exitFullscreen || D.webkitExitFullscreen, real = Object.getOwnPropertyDescriptor(Document.prototype, 'fullscreenElement') || Object.getOwnPropertyDescriptor(Document.prototype, 'webkitFullscreenElement');
  const covers = e => { if (e === D.documentElement || e === D.body) return true; const r = e.getBoundingClientRect(); return !(e instanceof HTMLMediaElement) && r.width >= innerWidth * .97 && r.height >= innerHeight * .97; };
  const enter = function (o) { if (covers(this)) { full = this; say(); return Promise.resolve(); } return Promise.resolve(ask && ask.call(this, o)); };
  const leave = () => { if (full) { full = null; say(); return Promise.resolve(); } return Promise.resolve(out && out.call(D)); };
  const now = () => full || (real && real.get.call(D)) || null;
  try {
    for (const k of ['requestFullscreen', 'webkitRequestFullscreen', 'webkitRequestFullScreen']) Object.defineProperty(E, k, {value: enter, configurable: true, writable: true});
    for (const k of ['exitFullscreen', 'webkitExitFullscreen', 'webkitCancelFullScreen']) Object.defineProperty(D, k, {value: leave, configurable: true, writable: true});
    for (const k of ['fullscreenElement', 'webkitFullscreenElement', 'webkitCurrentFullScreenElement']) Object.defineProperty(D, k, {get: now, configurable: true});
    for (const k of ['fullscreenEnabled', 'webkitFullscreenEnabled']) Object.defineProperty(D, k, {get: () => true, configurable: true});
    for (const k of ['fullscreen', 'webkitIsFullScreen']) Object.defineProperty(D, k, {get: () => !!now(), configurable: true});
  } catch (x) {}

  // O WebView anda de botão em botão com as setas. Numa apresentação elas são dos slides; numa página comprida, continuam rolando.
  W.addEventListener('keydown', e => {
    const f = e.target, typing = f && (f.isContentEditable || /^(INPUT|TEXTAREA|SELECT)$/.test(f.tagName)); if (typing || e.defaultPrevented) return;
    const long = D.scrollingElement && D.scrollingElement.scrollHeight > innerHeight + 8;
    if (e.key === 'ArrowLeft' || e.key === 'ArrowRight' || (e.key === 'ArrowUp' || e.key === 'ArrowDown') && !long) e.preventDefault();
  });

  // ---- Onde estão os slides ----

  const deck = () => { const r = W.Reveal; return r && typeof r.getTotalSlides === 'function' && typeof r.slide === 'function' ? r : null; };
  const SETS = ['[data-slide]', '.slide', '.slides > *', '.swiper-slide', '#deck > *', '.deck > *', '#slides > *', '#presentation > *', '.presentation > *', '#app > section', 'main > section', 'body > section', 'section', 'article', '.page', '.screen'];
  const HERE = /(^|[\s_-])(active|current|is-active|is-current|present|visible|show|shown|on|ativo|ativa|atual|visivel|visível)(?=$|[\s_-])/i;
  let set = [], when = 0, spot = -1;
  const big = e => { const r = e.getBoundingClientRect(); return r.width >= innerWidth * .55 && r.height >= innerHeight * .5; };
  const seen = e => { const c = getComputedStyle(e); return c.display !== 'none' && c.visibility !== 'hidden' && +c.opacity > .05; };
  const find = () => {
    if (set.length && set.every(e => e.isConnected) && performance.now() - when < 4000) return set;
    when = performance.now(); set = [];
    for (const s of SETS) {
      const by = new Map(); for (const e of q(s)) { if (/^(SCRIPT|STYLE|TEMPLATE|LINK|META|NAV|HEADER|FOOTER|BUTTON|A|SPAN)$/.test(e.tagName)) continue; const p = e.parentElement; by.set(p, (by.get(p) || []).concat(e)); }
      // Irmãos do mesmo pai, e pelo menos um deles do tamanho da tela: é um baralho, e não uma lista de cartões.
      let best = []; for (const l of by.values()) if (l.length > best.length) best = l;
      if (best.length < 2 || best.length > 999) { const all = q(s); best = all.length > 1 && all.length < 999 && all.every(e => e.tagName === all[0].tagName) ? all : []; }
      if (best.length > 1 && best.some(big)) { set = best; break; }
    }
    return set;
  };
  const counter = () => {
    for (const e of q('[class*=count],[class*=page],[class*=progress],[id*=count],[id*=page],[class*=indicator],[class*=number]')) { if (e.childElementCount > 6) continue; const m = /^\D{0,12}?0*(\d{1,3})\s*(?:\/|\||de|of|—|-)\s*0*(\d{1,3})\D{0,3}$/i.exec(clean(e.textContent, 40)); if (m && +m[2] > 1 && +m[1] <= +m[2]) return [+m[1] - 1, +m[2]]; }
    return null;
  };
  const index = l => {
    const marks = l.map((e, i) => e.getAttribute('aria-hidden') === 'false' || e.hasAttribute('data-active') || HERE.test(typeof e.className === 'string' ? e.className : '') ? i : -1).filter(i => i >= 0);
    if (marks.length === 1) return marks[0];
    // No meio de uma passagem há dois à mostra: vale o que está chegando, e não o que sai.
    const said = l.filter(e => e.getAttribute('aria-hidden') === 'false'); if (said.length === 1) return l.indexOf(said[0]);
    const come = marks.filter(i => !/(^|[\s_-])(leaving|leave|exiting|exit|outgoing|out|hiding|previous|prev|past|old|saindo|sai)(?=$|[\s_-])/i.test(l[i].className)); if (come.length === 1) return come[0];
    let best = -1, most = 0; const pool = marks.length ? marks : l.keys();
    for (const i of pool) { const e = l[i]; if (!seen(e)) continue; const r = e.getBoundingClientRect(), w = Math.min(r.right, innerWidth) - Math.max(r.left, 0), h = Math.min(r.bottom, innerHeight) - Math.max(r.top, 0); if (w <= 0 || h <= 0) continue; const a = w * h * +getComputedStyle(e).opacity; if (a >= most * 1.02) { most = a; best = i; } }
    if (best >= 0 && !marks.length) { const top = D.elementsFromPoint(innerWidth / 2, innerHeight / 2).map(e => l.findIndex(s => s.contains(e))).find(i => i >= 0); if (top !== undefined && seen(l[top])) return top; }
    return best >= 0 ? best : marks.length ? marks[0] : spot;
  };
  /* Se a página responde a uma tecla, o texto dos programas dela diz qual. */
  let word = '';
  const enterKey = () => { if (word) return word; if (deck()) return word = ' '; const s = q('script:not([src])').map(e => e.textContent).join('\n'); return word = /['"`]Enter['"`]|\b(?:keyCode|which)\s*={2,3}\s*13\b|case\s+13\b/.test(s) ? 'Enter' : /['"`](?: |Space|Spacebar)['"`]|\b(?:keyCode|which)\s*={2,3}\s*32\b|case\s+32\b/.test(s) ? ' ' : 'ArrowRight'; };

  const title = e => { const h = e.querySelector('h1,h2,h3,[class*=title],[class*=titulo]') || e; return clean(h.textContent, 90); };
  const notes = e => clean([...e.querySelectorAll('aside.notes,.notes,.speaker-notes,.notas,[data-notes]')].map(n => n.dataset.notes || n.textContent).join(' ') || e.dataset.notes, 4000);
  const cards = () => { const r = deck(); return r ? r.getSlides() : find(); };

  const state = () => {
    const r = deck(); let i = -1, n = 0;
    if (r) { n = num(r.getTotalSlides()); i = num(r.getSlidePastCount()); }
    else { const l = find(); if (l.length) { n = l.length; i = index(l); } const c = counter(); if (c && (!n || c[1] === n)) { i = c[0]; n = c[1]; } }
    if (i >= 0) spot = i;
    const a = D.activeElement, media = q('video,audio').some(v => !v.paused && !v.ended && v.duration > 1 && !v.muted);
    // Muda quando algo entra ou sai dentro do slide: é assim que se sabe que um passo aconteceu.
    let s = 0; const at = i >= 0 && cards()[i]; if (at) { let k = 0; for (const e of [at, ...at.querySelectorAll('*')]) { if (++k > 500) break; const c = typeof e.className === 'string' ? e.className : ''; for (let j = 0; j < c.length; j += 3) s = s * 31 + c.charCodeAt(j) | 0; s = s * 31 + (e.hidden ? 1 : 0) | 0; for (const k in e.dataset) s = s * 31 + e.dataset[k].length | 0; } }
    return JSON.stringify({i, n, s, ok: enterKey(), full: !!now(), media, typing: !!(a && (a.isContentEditable || /^(INPUT|TEXTAREA|SELECT)$/.test(a.tagName))), title: clean(D.title, 120)});
  };

  /* Verdadeiro quando a própria página tem como ir direto; se não tiver, o launcher aperta as setas até chegar. */
  const go = i => {
    const r = deck(), l = cards(), e = l[i]; if (r && e) { const x = r.getIndices(e); r.slide(x.h, x.v); return true; } if (!e) return false;
    const before = index(l); if (before === i) return true;
    // Slides um embaixo do outro: basta rolar até lá.
    const spots = new Set(l.map(s => { const b = s.getBoundingClientRect(); return Math.round(b.left) + '/' + Math.round(b.top); }));
    if (spots.size === l.length) { let p = e.parentElement; while (p) { const c = getComputedStyle(p); if ((p.scrollHeight > p.clientHeight + 8 && /auto|scroll/.test(c.overflowY)) || (p.scrollWidth > p.clientWidth + 8 && /auto|scroll/.test(c.overflowX)) || p === D.scrollingElement && p.scrollHeight > innerHeight + 8 && c.overflowY !== 'hidden') { e.scrollIntoView({behavior: 'smooth', block: 'start', inline: 'start'}); return true; } p = p.parentElement; } }
    for (const k of ['goToSlide', 'gotoSlide', 'showSlide', 'irParaSlide', 'irPara', 'mostrarSlide', 'setSlide', 'goTo', 'slideTo']) if (typeof W[k] === 'function') { try { W[k](i); return true; } catch (x) {} }
    return false;
  };

  /* O botão de tema da própria página, se houver um. */
  const theme = () => { const b = q('button,[role=button],[role=switch],input[type=checkbox],a').find(e => /tema|theme|dark|light|escuro|claro|noturno|night|modo-|color-?scheme/i.test([e.id, typeof e.className === 'string' ? e.className : '', e.title, e.getAttribute('aria-label'), e.name, e.dataset.action].join(' ')) || /^[☀🌙🌞🌜🌓◐◑☾🌚]/u.test(clean(e.textContent, 8))); if (!b) return false; b.click(); return true; };

  Object.defineProperty(W, '__fgSlides', {value: Object.freeze({state, go, theme, cards: () => JSON.stringify(cards().slice(0, 400).map((e, i) => [title(e), notes(e) || clean(q('.bespoke-marp-note[data-index="' + i + '"]').map(n => n.textContent).join(' '), 4000)]))})});
})();
