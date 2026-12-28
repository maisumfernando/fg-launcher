// Olha de fora a página que está no ar, como quem chega a ela: em alguns idiomas, no computador e na TV. Confere o contador, a lista de versões e
// se os botões de baixar levam à versão certa. Não baixa nenhum APK, para não contar no número da página. Uso: node tools/site/fora.mjs VERSÃO
import { chromium } from 'playwright-core'
import fs from 'node:fs'
const V = process.argv[2], CASA = 'https://maisumfernando.github.io/fg-launcher/', GH = 'https://github.com/maisumfernando/fg-launcher/releases/'
let ruins = 0; const vale = (ok, o) => { console.log((ok ? 'certo: ' : 'ERRADO: ') + o); if (!ok) ruins++ }
fs.mkdirSync('fora', { recursive: true }); const b = await chromium.launch({ channel: 'chrome' })
const PC = 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0 Safari/537.36', TV = 'Mozilla/5.0 (Linux; Android 12; Smart TV Build/SP1A) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/110.0 Safari/537.36 BrowseHere/6'
const json = async n => { const r = await fetch(CASA + n + '?' + Date.now()); return r.ok ? r.json() : null }
const d = await json('downloads.json'), v = await json('versao.json'), n = v?.versoes?.[0]; vale(d?.total > 0, `o contador está no ar: ${d?.total}`); vale(n?.nome === V, `a lista de versões está no ar: ${n?.nome}, código ${n?.codigo}, ${n?.parte}% das TVs, ${Object.keys(n?.novidades ?? {}).length} idiomas`)
for (const [e, a] of Object.entries(n?.arquivos ?? {})) { const r = await fetch(a.url, { method: 'HEAD', redirect: 'manual' }); vale(a.url.startsWith(`${GH}download/v${V}/`) && r.status === 302, `a edição ${e} está no endereço da lista: ${a.tamanho} bytes, ${a.sha256.slice(0, 12)}…`) }
const lista = await (await fetch(CASA)).text(), IDIOMAS = JSON.parse(/IDIOMAS=(\{.*?\})/.exec(lista)[1])
for (const [t, onde] of Object.entries(IDIOMAS)) { const r = await fetch(new URL(onde ? onde + '/' : './', CASA)), x = await r.text(); vale(r.ok && x.includes(`lang="${t}"`) && x.includes('24'), `${t}: no ar (${r.status}, ${x.length} letras)`) }
for (const t of ['pt-BR', 'ar', 'ja-JP']) for (const [nome, ua, w, h, k] of [['pc', PC, 1440, 900, 1], ['tv', TV, 960, 540, 2]]) {
  const c = await b.newContext({ userAgent: ua, viewport: { width: w, height: h }, deviceScaleFactor: k, locale: t }), p = await c.newPage(), erros = []; p.on('pageerror', e => erros.push(String(e))); p.on('response', r => r.status() >= 400 && !r.url().startsWith('https://api.github.com/') && erros.push(`${r.status()} ${r.url()}`))
  await p.goto(new URL(IDIOMAS[t] ? IDIOMAS[t] + '/' : './', CASA).href, { waitUntil: 'load' }); await p.waitForTimeout(3000); await p.screenshot({ path: `fora/${t}-${nome}.png` })
  const x = await p.evaluate(() => ({ lang: document.documentElement.lang, h1: [...document.querySelectorAll('h1')].find(e => e.offsetHeight)?.textContent, conta: document.querySelector('#conta')?.innerText.replace(/\s+/g, ' '), some: document.querySelector('#conta')?.hidden, baixar: [...new Set([...document.querySelectorAll('a[href$=".apk"]')].map(a => a.href))], sub: [...document.querySelectorAll('.sub')].map(e => e.textContent).find(s => s.includes('1.6'))?.slice(0, 90) }))
  vale(x.lang === t && !erros.length && x.some === false, `${t}, ${nome}: "${x.h1}", contador "${x.conta}" ${erros.slice(0, 3).join(' | ')}`); if (nome === 'pc') { console.log('   ', x.sub); await p.evaluate(async () => { for (let y = 0; y < document.body.scrollHeight; y += 600) { scrollTo({ top: y, behavior: 'instant' }); await new Promise(r => setTimeout(r, 120)) } }); vale(await p.evaluate(() => [...document.images].every(i => i.complete && i.naturalWidth > 0)), `${t}: todas as fotos abriram`) }
  for (const u of nome === 'pc' ? x.baixar : []) { const r = await fetch(u, { method: 'HEAD', redirect: 'manual' }), f = u.split('/').pop(); vale(r.headers.get('location') === `${GH}download/v${V}/${f}`, `${t}: ${f} leva à ${V}`) }
  await c.close()
}
await b.close(); console.log(ruins ? `${ruins} ERROS` : 'TUDO CERTO, VISTO DE FORA'); process.exit(ruins ? 1 : 0)
