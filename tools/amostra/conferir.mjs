// Abre a apresentação de amostra no Chrome, passa por todos os slides, fotografa cada um em vários momentos da animação e mede se algum
// texto saiu do lugar, em todos os idiomas. Uso: node tools/amostra/conferir.mjs [slides separados por vírgula] [idiomas para fotografar]
import { chromium } from 'playwright-core'
import fs from 'node:fs'
const HTML = fs.readFileSync('app/src/main/assets/slides/amostra.html', 'utf8'), CASA = 'http://amostra.local/'
const quais = (process.argv[2] || '').split(',').filter(Boolean), fotos = (process.argv[3] || '').split(',').filter(Boolean)
const ordem = fs.readFileSync('tools/amostra/ordem.txt', 'utf8').split('\n').filter(l => l && !l.startsWith('#'))
const tags = Object.keys(JSON.parse(/id="textos">(.*?)<\/script>/s.exec(HTML)[1]).l)
let ruins = 0; const vale = (ok, o) => { console.log((ok ? 'certo: ' : 'ERRADO: ') + o); if (!ok) ruins++ }
fs.mkdirSync('telas', { recursive: true })
const b = await chromium.launch({ channel: 'chrome' })
async function abre(tag, { w = 1920, h = 1080, leve = false, onde = '' } = {}) {
  const c = await b.newContext({ viewport: { width: w, height: h }, locale: 'pt-BR' }), p = await c.newPage(); p.erros = []; p.fora = []
  // O navegador das TVs antigas (Chrome 58, no Android 8) recusa quadros em que falta uma propriedade que os outros têm, e a cena para ali.
  await p.addInitScript(() => { const a = Element.prototype.animate, props = k => Object.keys(k).filter(n => !['offset', 'easing', 'composite'].includes(n)).sort().join(); Element.prototype.animate = function (q, o) { if (new Set(q.map(props)).size > 1) console.error('quadros incompletos: ' + JSON.stringify(q).slice(0, 160)); return a.call(this, q, o) } })
  p.on('pageerror', e => p.erros.push(String(e.stack || e).slice(0, 300))); p.on('console', m => { if (m.type() === 'error') p.erros.push(m.text().slice(0, 300)) })
  await c.route('**', r => { const u = r.request().url(); if (u.split('#')[0] === CASA) return r.fulfill({ contentType: 'text/html; charset=utf-8', body: HTML.replace('<html lang="auto"', `<html lang="${tag}"`).replace('data-leve="auto"', `data-leve="${leve ? 1 : 0}"`) }); if (u.endsWith('/favicon.ico')) return r.fulfill({ status: 204 }); if (!u.startsWith('blob:') && !u.startsWith('data:')) p.fora.push(u); return u.startsWith('blob:') || u.startsWith('data:') ? r.continue() : r.abort() })
  await p.goto(CASA + onde, { waitUntil: 'load' }); await p.waitForTimeout(900); return { p, c }
}
/* Texto maior que a caixa dele, coluna que não coube, palavra cortada e slide com peças demais para o leitor acompanhar. */
const defeitos = p => p.evaluate(() => {
  const s = document.querySelector('.slide.na'), nome = s.getAttribute('data-slide'), ruim = [], curto = e => e.textContent.trim().replace(/\s+/g, ' ').slice(0, 44)
  for (const e of s.querySelectorAll('.blocos p,.app,ol li,.peca>div,.lista p,.ficha p,.av1,.selos li,.legenda,.busca,.campo,.sl p,.lupa,.vivo,.abas .v,td')) {
    if (!e.offsetParent) continue; const larga = e.scrollWidth - e.clientWidth, alta = e.scrollHeight - e.clientHeight
    if (larga > 2) ruim.push(`"${curto(e)}" passa ${larga} pontos da largura`); if (alta > 3) ruim.push(`"${curto(e)}" passa ${alta} pontos da altura`)
  }
  const t = s.querySelector('.txt'); if (t) {
    const f = [...t.children], soma = f.reduce((a, e) => { const m = getComputedStyle(e); return a + e.offsetHeight + parseFloat(m.marginTop) + parseFloat(m.marginBottom) }, 0); if (soma > 802) ruim.push(`o texto pede ${Math.round(soma)} pontos de altura e tem 860`)
    for (const w of t.querySelectorAll('.pal')) if (w.offsetWidth > t.clientWidth + 8) ruim.push(`a palavra "${curto(w)}" não cabe na coluna`)
    for (const e of f) if (e.tagName !== 'UL' && e.scrollWidth > t.clientWidth + 12) ruim.push(`"${curto(e)}" sai da coluna`)
  }
  for (const e of s.querySelectorAll('h1,h2,h3,.legenda,.dica,.como,.end')) { const r = e.getBoundingClientRect(); if (r.width && (r.left < -1 || r.right > innerWidth + 1)) ruim.push(`"${curto(e)}" sai da tela`) }
  if (s.textContent.includes('|')) ruim.push('a barra de quebra aparece no texto');
  const n = s.querySelectorAll('*').length; if (n > 480) ruim.push(`${n} peças no slide`)
  const h = s.querySelector('.txt h2'); return { nome, ruim, letra: h ? parseInt(getComputedStyle(h).fontSize) : 0 }
})
const MOMENTOS = [450, 1500, 3400, 5600, 7800, 10400]
async function retrata(tag, lista, momentos, extra = {}, sufixo = '') {
  await Promise.all([0, 1, 2, 3].map(async k => {
    for (let j = k; j < lista.length; j += 4) {
      const i = ordem.indexOf(lista[j]), { p, c } = await abre(tag, { ...extra, onde: i ? '#' + i : '' }); await p.waitForTimeout(1200)
      const t0 = Date.now(); if (i) await p.keyboard.press('ArrowRight')
      for (const [n, m] of momentos.entries()) { await p.waitForTimeout(Math.max(0, m - (Date.now() - t0))); await p.screenshot({ path: `telas/${String(i + 1).padStart(2, '0')}-${lista[j]}${sufixo}-${n}.png` }) }
      if (p.erros.length) vale(false, `${lista[j]}${sufixo}: ${p.erros.join(' | ')}`); await c.close()
    }
  }))
}
await retrata('pt-BR', quais.length ? quais : ordem, MOMENTOS)
for (const f of fotos) await retrata(f, quais.length ? quais : ordem, [5200], {}, '-' + f)
// A passagem de cada slide, parada em três momentos ao cobrir e em três ao descobrir.
{
  const lista = (quais.length ? quais : ordem).filter(n => n !== ordem[0]), para = t => { const l = document.querySelector('#cortina').getAnimations({ subtree: true }).filter(a => a.playState !== 'finished'); l.forEach(a => { a.pause(); a.currentTime = t }); return l.length }
  const segue = () => document.querySelector('#cortina').getAnimations({ subtree: true }).forEach(a => { if (a.playState === 'paused') a.finish() })
  await Promise.all([0, 1, 2, 3].map(async k => {
    for (let j = k; j < lista.length; j += 4) {
      const i = ordem.indexOf(lista[j]), { p, c } = await abre('pt-BR', { onde: '#' + i }), foto = n => p.screenshot({ path: `telas/passa-${String(i + 1).padStart(2, '0')}-${lista[j]}-${n}.png` }); await p.waitForTimeout(3200)
      await p.keyboard.press('ArrowRight'); let n = 0; for (const t of [220, 420, 640]) { if (!await p.evaluate(para, t)) vale(false, `${lista[j]}: a passagem não tem animação`); await foto(n++) }
      await p.evaluate(segue); await p.waitForFunction(() => document.querySelector('#cortina').getAnimations({ subtree: true }).some(a => a.playState === 'running'), null, { timeout: 8000 }).catch(() => vale(false, `${lista[j]}: a passagem não descobriu o slide`))
      for (const t of [180, 340, 520]) { await p.evaluate(para, t); await foto(n++) } await p.evaluate(segue); await p.waitForTimeout(500)
      vale(await p.evaluate(() => getComputedStyle(document.querySelector('#cortina')).display) === 'none' && !p.erros.length, `${lista[j]}: a passagem cobre, troca e sai ${p.erros.join(' | ')}`); await c.close()
    }
  }))
}
// Todos os idiomas, slide por slide.
await Promise.all([0, 1, 2, 3].map(async k => {
  for (let j = k; j < tags.length; j += 4) {
    const { p, c } = await abre(tags[j], { leve: true, w: 480, h: 270 }), letras = [], achados = []
    for (let i = 0; i < ordem.length; i++) {
      if (i) await p.evaluate(n => { window.goToSlide(n) }, i); await p.waitForFunction(n => document.querySelector('.slide.na')?.getAttribute('data-slide') === n, ordem[i], { timeout: 15000 }); await p.waitForTimeout(250)
      const d = await defeitos(p); letras.push(d.letra); d.ruim.forEach(x => achados.push(d.nome + ': ' + x))
    }
    vale(!achados.length, `${tags[j]}: ${achados.length ? achados.join('; ') : 'cada texto no lugar'} (títulos de ${Math.min(...letras.filter(Boolean))} a ${Math.max(...letras)} pontos)`)
    vale(!p.erros.length && !p.fora.length, `${tags[j]}: sem erro e sem pedir nada de fora ${[...p.erros, ...p.fora].join(' | ')}`); await c.close()
  }
}))
// O caminho das teclas, uma por uma, e quem aperta depressa.
{
  const { p, c } = await abre('pt-BR'), em = () => p.evaluate(() => [...document.querySelectorAll('[data-slide]')].findIndex(s => s.getAttribute('aria-hidden') === 'false') + 1)
  let certo = 1, erro = ''; for (const [k, n] of [['ArrowRight', 2], ['PageDown', 3], [' ', 4], ['Enter', 5], ['ArrowLeft', 4], ['PageUp', 3], ['Backspace', 2], ['End', 20], ['Home', 1]]) { await p.keyboard.press(k === ' ' ? 'Space' : k); await p.waitForTimeout(1500); const a = await em(); if (a !== (n === 20 ? ordem.length : n)) erro += ` ${k}: ${a}` }
  vale(!erro, 'setas, PageDown, PageUp, espaço, OK, Voltar, Home e End' + erro)
  for (let i = 0; i < 9; i++) { await p.keyboard.press('ArrowRight'); await p.waitForTimeout(90) } await p.waitForTimeout(2200)
  const f = await p.evaluate(() => ({ na: document.querySelectorAll('.slide.na').length, id: document.querySelector('.slide.na').getAttribute('data-slide'), cortina: getComputedStyle(document.querySelector('#cortina')).display }))
  vale(await em() === 10 && f.na === 1 && f.id === ordem[9] && f.cortina === 'none', 'nove toques seguidos param no décimo slide, sem cortina presa ' + JSON.stringify(f)); vale(!p.erros.length, 'sem erro ' + p.erros.join(' | ')); await c.close()
}
await b.close(); console.log(ruins ? `${ruins} pontos a corrigir` : 'TUDO CERTO'); fs.writeFileSync('/tmp/ruins.txt', String(ruins))
