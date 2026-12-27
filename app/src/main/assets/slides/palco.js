/* A página que mostra os slides do PowerPoint e do LibreOffice. Ela pede um slide de cada vez ao launcher, que os lê do arquivo, estica-os
   até a tela e cuida da passagem e dos passos animados. Quem a comanda, de fora, é o launcher: P.next(), P.prev(), P.go(3), P.state(). */
'use strict';
const P = (() => {
  const box = document.getElementById('p'), kept = new Map();
  let deck = {w: 1280, h: 720, n: 0}, at = -1, step = 0, layer = null, now = null, busy = false, want = null, bound = 0, told = 0;
  const calm = location.hash === '#parado';
  const json = u => fetch(u).then(r => { if (!r.ok) throw r.status; return r.json(); });
  const get = i => { if (!kept.has(i)) { kept.set(i, json('s/' + i)); kept.get(i).catch(() => kept.delete(i)); } return kept.get(i); };
  const keep = i => { for (const k of kept.keys()) if (Math.abs(k - i) > 2) kept.delete(k); };
  const wait = ms => new Promise(r => setTimeout(r, ms));
  const place = l => { const k = Math.min(innerWidth / deck.w, innerHeight / deck.h); l.style.width = deck.w + 'px'; l.style.height = deck.h + 'px'; l.style.transform = `translate(${-deck.w * k / 2}px,${-deck.h * k / 2}px) scale(${k})`; };

  /* A letra desta TV pode ocupar mais do que a do autor. Só o que passou da caixa encolhe, e nunca além do limite que veio com ela. */
  const fit = l => {
    for (const t of l.querySelectorAll('.t[data-fit]')) {
      const ps = [...t.querySelectorAll('p')]; if (!ps.length || t.style.writingMode) continue;
      const c = getComputedStyle(t), room = t.clientHeight - parseFloat(c.paddingTop) - parseFloat(c.paddingBottom), many = t.querySelector('.c');
      const over = () => many ? many.scrollWidth > many.clientWidth + 2 : ps[ps.length - 1].offsetTop + ps[ps.length - 1].offsetHeight - ps[0].offsetTop > room + 2;
      if (room < 8 || !over()) continue;
      let lo = t.dataset.fit / 100, hi = 1; const put = k => t.style.setProperty('--k', k);
      put(lo); if (!over()) for (let n = 0; n < 5; n++) { const k = (lo + hi) / 2; put(k); if (over()) hi = k; else lo = k; } put(lo);
    }
    for (const t of l.querySelectorAll('table')) {
      const i = t.parentElement, end = i.offsetTop + t.offsetHeight; if (end <= deck.h || t.offsetHeight <= i.offsetHeight * 1.03 || !i.classList.contains('i')) continue;
      for (const k of [.95, .9, .85, .8]) { t.style.setProperty('--k', k); if (i.offsetTop + t.offsetHeight <= Math.max(deck.h, i.offsetTop + i.offsetHeight)) break; }
    }
  };
  // Uma TV antiga ainda não sabe esperar pelo desenho pronto; esperar pelo arquivo já basta.
  const load = g => g.decode ? g.decode().catch(() => {}) : g.complete ? 0 : new Promise(r => g.onload = g.onerror = r);
  const ready = async l => {
    const pics = [...l.querySelectorAll('img')].map(m => load(m)), arts = [...l.querySelectorAll('image')].map(m => { const g = new Image; g.src = m.getAttribute('href'); return load(g); });
    await Promise.race([Promise.all([...pics, ...arts, document.fonts ? document.fonts.ready : 0]), wait(1600)]);
  };

  // ---- Os passos ----

  const pick = (l, id) => l.querySelector('#' + CSS.escape(id));
  const auto = s => s.steps.length && !s.steps[0].length ? 1 : 0;
  const total = s => s.steps.length - auto(s);
  const plan = s => auto(s) ? s.steps.slice(1) : s.steps;
  /* Deixa tudo como estaria depois de [k] passos, sem animar: serve para chegar a um slide e para voltar um passo. */
  const settle = (l, s, k) => {
    const all = plan(s), first = new Map();
    for (const st of all) for (const m of st) if (m[2] !== 'play' && !first.has(m[0])) first.set(m[0], m[1]);
    const seen = new Map([...first].map(([id, out]) => [id, !!out]));
    for (const st of all.slice(0, k)) for (const m of st) if (m[2] !== 'play') seen.set(m[0], !m[1]);
    for (const [id, on] of seen) { const e = pick(l, id); if (e) { for (const a of e.getAnimations ? e.getAnimations() : []) a.cancel(); e.style.visibility = on ? '' : 'hidden'; } }
  };
  const FROM = {l: [-1, 0], r: [1, 0], u: [0, -1], d: [0, 1]}, CLIP = {l: 'inset(0 100% 0 0)', r: 'inset(0 0 0 100%)', u: 'inset(0 0 100% 0)', d: 'inset(100% 0 0 0)'};
  const film = (l, m) => {
    const [id, out, fx, way, late, long] = m, e = pick(l, id); if (!e) return 0;
    if (fx === 'play') { const v = e.matches('.m') ? e : e.querySelector('.m'); if (v) setTimeout(() => start(v), late); return late; }
    const time = fx === 'cut' ? 1 : Math.max(180, Math.min(long || 500, 4000)), d = FROM[way] || FROM.d;
    const far = {fade: [{opacity: 0}, {opacity: 1}], cut: [{opacity: 0}, {opacity: 1}], zoom: [{opacity: 0, transform: 'scale(.4)'}, {opacity: 1, transform: 'none'}], rise: [{opacity: 0, transform: 'translateY(60px)'}, {opacity: 1, transform: 'none'}], wipe: [{clipPath: CLIP[way] || CLIP.l}, {clipPath: 'inset(0 0 0 0)'}], fly: [{transform: `translate(${d[0] * deck.w}px,${d[1] * deck.h}px)`}, {transform: 'none'}]}[fx] || [{opacity: 0}, {opacity: 1}];
    const go = () => { if (!out) e.style.visibility = ''; const a = e.animate(out ? far.slice().reverse() : far, {duration: time, easing: out ? 'ease-in' : 'cubic-bezier(.2,.7,.2,1)', fill: 'backwards'}); if (out) a.onfinish = () => e.style.visibility = 'hidden'; };
    if (late > 0) { const mine = told; setTimeout(() => mine === told && go(), late); } else go();
    return late + time;
  };
  const run = (l, moves) => Math.max(0, ...moves.map(m => film(l, m)));
  const start = v => { v.dataset.seen = 1; v.play().catch(() => {}); };
  const quiet = l => l.querySelectorAll('.m').forEach(v => v.pause());
  /* Um vídeo ou som que nenhum passo toca ainda conta como um passo: com o controle, não há como clicar nele. */
  const media = () => { const own = new Set([].concat(...now.steps).filter(m => m[2] === 'play').map(m => m[0])); return [...layer.querySelectorAll('.m')].find(v => !v.dataset.seen && !own.has(v.parentElement.id)); };

  // ---- De um slide para o outro ----

  const make = async (i, k) => {
    const s = await get(i), l = document.createElement('div'); l.className = 'l'; l.innerHTML = s.html; l.style.visibility = 'hidden'; place(l); box.append(l); fit(l); await ready(l); fit(l);
    settle(l, s, k < 0 ? total(s) : k); return [l, s];
  };
  const pass = (a, b, how, time, back) => {
    const [name, way] = how.split('-'), base = b.style.transform, e = {duration: time, easing: 'cubic-bezier(.3,.1,.2,1)'}, d = {l: [1, 0], r: [-1, 0], u: [0, 1], d: [0, -1]}[way] || [1, 0], k = back ? -1 : 1, W = innerWidth, H = innerHeight;
    const slide = (x, y) => `translate(${x * k * W}px,${y * k * H}px) `;
    if (name === 'push') { a.animate([{transform: base}, {transform: slide(-d[0], -d[1]) + base}], e); return b.animate([{transform: slide(d[0], d[1]) + base}, {transform: base}], e); }
    if (name === 'wipe') return b.animate([{clipPath: {l: 'inset(0 0 0 100%)', r: 'inset(0 100% 0 0)', u: 'inset(100% 0 0 0)', d: 'inset(0 0 100% 0)'}[way]}, {clipPath: 'inset(0 0 0 0)'}], e);
    if (name === 'split') return b.animate([{clipPath: 'inset(0 50% 0 50%)'}, {clipPath: 'inset(0 0 0 0)'}], e);
    if (name === 'zoom') { b.style.transformOrigin = ''; return b.animate([{opacity: 0, transform: `scale(.7) ` + base}, {opacity: 1, transform: base}], e); }
    if (name === 'flip') { a.animate([{transform: base, opacity: 1}, {transform: `rotateY(${-60 * k}deg) ` + base, opacity: 0}], e); return b.animate([{transform: `rotateY(${60 * k}deg) ` + base, opacity: 0}, {transform: base, opacity: 1}], e); }
    return b.animate([{opacity: 0}, {opacity: 1}], e);
  };
  const go = async (i, k = 0) => {
    i = Math.max(0, Math.min(deck.n - 1, i)); if (busy) { want = [i, k]; return; }
    busy = true; bound = i; told++;
    try {
      const back = i < at, [l, s] = await make(i, k), old = layer, was = now; if (old) quiet(old);
      layer = l; now = s; at = i; step = k < 0 ? total(s) : k; l.style.visibility = '';
      const how = back ? was && was.change : s.change, ms = Math.min((back ? was && was.time : s.time) || 320, 1500);
      if (old) { if (!calm) await new Promise(r => { const a = pass(old, l, how || 'fade', how ? ms : 220, back); a.onfinish = a.oncancel = r; setTimeout(r, ms + 400); }); old.remove(); }
      if (auto(s) && k === 0) { step = 1; run(l, s.steps[1]); }
      keep(i); for (const n of [i + 1, i - 1]) if (n >= 0 && n < deck.n) get(n).catch(() => {});
    } finally { busy = false; if (want) { const w = want; want = null; go(...w); } }
  };
  const next = () => {
    if (!now) return 'no'; if (busy) { const w = want ? want[0] : bound; if (w + 1 < deck.n) want = [w + 1, 0]; return 'go'; }
    if (step < total(now)) { told++; settle(layer, now, step); run(layer, plan(now)[step++]); return 'step'; }
    const v = media(); if (v) { start(v); return 'play'; }
    if (at + 1 >= deck.n) return 'end'; go(at + 1); return 'go';
  };
  const prev = () => {
    if (!now) return 'no'; if (busy) { const w = want ? want[0] : bound; if (w > 0) want = [w - 1, -1]; return 'go'; }
    if (step > auto(now)) { told++; settle(layer, now, --step); return 'step'; }
    if (at <= 0) return 'start'; go(at - 1, -1); return 'go';
  };
  const state = () => ({i: want ? want[0] : busy ? bound : at, n: deck.n, step: step - (now ? auto(now) : 0), steps: now ? total(now) - auto(now) : 0, busy: busy, media: layer ? [...layer.querySelectorAll('.m')].some(v => !v.paused) : false});
  /* Um slide inteiro, parado, para uma miniatura. */
  const still = async i => { const old = layer, [l, s] = await make(i, -1); layer = l; now = s; at = i; step = total(s); l.style.visibility = ''; if (old) old.remove(); keep(i); return 1; };

  let done = -1; const shot = i => { if (i === undefined) return done; done = -1; still(i).then(() => done = i, () => done = -2); return -1; };

  addEventListener('resize', () => box.querySelectorAll('.l').forEach(place));
  document.addEventListener('click', e => { const g = e.target.closest('[data-go]'); if (g) { go(+g.dataset.go); e.stopPropagation(); return; } if (e.target.closest('.m')) { const v = e.target.closest('.m'); v.paused ? start(v) : v.pause(); return; } next(); });
  let spun = 0; addEventListener('wheel', e => { if (Math.abs(e.deltaY) < 4 || performance.now() - spun < 260) return; spun = performance.now(); e.deltaY > 0 ? next() : prev(); }, {passive: true});
  document.addEventListener('contextmenu', e => e.preventDefault());
  const open = async from => {
    deck = await json('d');
    if (deck.fonts.length) { const c = document.createElement('style'); c.textContent = deck.fonts.map(f => `@font-face{font-family:${JSON.stringify(f[0])};src:url(${f[1]});font-weight:${f[2] ? 700 : 400};font-style:${f[3] ? 'italic' : 'normal'}}`).join(''); document.head.append(c); }
    if (!calm) await go(from); return deck.n;
  };
  return {open, go, next, prev, state, still, shot, stop: () => layer && quiet(layer)};
})();
