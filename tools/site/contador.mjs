// Confere só o contador de downloads da página.
//   node tools/site/contador.mjs saida   a página montada em saida/, com um GitHub de mentira: o número de agora, a recusa, o número menor e a volta à página
//   node tools/site/contador.mjs no-ar   a página que está no ar, aberta algumas vezes: o número anda sozinho, sem ninguém publicar nada?
import { chromium } from 'playwright-core'
import http from 'node:http'; import fs from 'node:fs'; import path from 'node:path'
let ruins = 0; const vale = (ok, o) => { console.log((ok ? 'certo: ' : 'ERRADO: ') + o); if (!ok) ruins++ }
const API = 'https://api.github.com/repos/maisumfernando/fg-launcher/releases?per_page=100', espera = s => new Promise(r => setTimeout(r, s * 1000))
const b = await chromium.launch({ channel: 'chrome' })
const le = p => p.evaluate(() => { const c = document.querySelector('#conta'); return c.hidden ? null : +document.querySelector('#baixados').textContent.replace(/\D/g, '') })
if (process.argv[2] === 'no-ar') {
  // As máquinas do GitHub dividem o endereço, e a cota de perguntas sem conta delas vive esgotada. Nesse caso, a resposta vem com a conta do projeto: é a mesma.
  const CASA = 'https://maisumfernando.github.io/fg-launcher/', vistos = [], publicados = []; let cota = 0
  const c = await b.newContext({ viewport: { width: 1280, height: 800 }, locale: 'pt-BR' }); await c.route(u => u.href === API, async r => {
    let x = await r.fetch(); if (x.status() !== 200) { cota++; x = await r.fetch({ headers: { ...r.request().headers(), authorization: `Bearer ${process.env.GH_TOKEN}` } }) }
    r.fulfill({ response: x })
  })
  const vezes = +(process.argv[3] || 6)
  for (let i = 0; i < vezes; i++) {
    const p = await c.newPage(), erros = []; p.on('pageerror', e => erros.push(String(e))); await p.goto(CASA, { waitUntil: 'load' }); await p.waitForTimeout(5000); const n = await le(p)
    const d = await (await fetch(CASA + 'downloads.json?' + Date.now())).json(); vistos.push(n); publicados.push(d.total)
    console.log(`   ${new Date().toISOString().slice(11, 19)}  na página: ${n}   publicado: ${d.total}`); vale(n >= d.total && !erros.length, `abertura ${i + 1}: a página mostra o de agora, nunca menos que o publicado ${erros.join(' | ')}`); await p.close(); if (i < vezes - 1) await espera(120)
  }
  vale(vistos.every((n, i) => !i || n >= vistos[i - 1]), 'o número nunca caiu'); console.log(vistos.at(-1) > vistos[0] ? `ANDOU SOZINHO: de ${vistos[0]} a ${vistos.at(-1)}, com o publicado em ${[...new Set(publicados)].join(', ')}` : `não houve download novo: ${vistos[0]}`); console.log(`respostas com a conta do projeto: ${cota}`)
} else {
  const RAIZ = '/fg-launcher/', CASA = 'http://localhost:8124' + RAIZ, tipos = { '.html': 'text/html', '.css': 'text/css', '.js': 'text/javascript', '.svg': 'image/svg+xml', '.webp': 'image/webp', '.jpg': 'image/jpeg', '.woff2': 'font/woff2' }
  let publicado = '{"total":12345,"descontos":{"v1.1":41,"v1.6":49}}'
  const casa = http.createServer((q, r) => { const u = decodeURIComponent(new URL(q.url, 'http://x').pathname), f = path.join('saida', u.slice(RAIZ.length).replace(/(^|\/)$/, '$1index.html')); if (u.endsWith('/downloads.json')) { r.writeHead(publicado ? 200 : 404); return r.end(publicado) } fs.readFile(f, (e, x) => { r.writeHead(e ? 404 : 200, { 'content-type': tipos[path.extname(f)] || 'application/octet-stream' }); r.end(x) }) }).listen(8124)
  const a = (name, download_count) => ({ name, download_count }), v = (tag_name, ...assets) => ({ tag_name, draft: false, assets })
  const versoes = extra => JSON.stringify([v('v1.7', a('FG-Launcher.apk', 13000 + extra), a('FG-Launcher-Leve.apk', 5), a('FG-Launcher-atualizacao.apk', 900), a('FG-Launcher-Leve-atualizacao.apk', 90), a('FG-Ponte.apk', 70), a('SOMAS.txt', 3)), v('v1.6', a('FG-Launcher.apk', 100)), v('v1.1', a('FG-Launcher.apk', 2)), v('v1.0', a('FG-Launcher-1.0.apk', 4))])
  async function abre(status, corpo, onde = '', extra = {}) {
    const c = await b.newContext({ viewport: { width: 1280, height: 800 }, locale: 'pt-BR', ...extra }), p = await c.newPage(), gh = { status, corpo, vezes: 0 }; p.erros = []; p.on('pageerror', e => p.erros.push(String(e)))
    await c.route(u => !u.href.startsWith('http://localhost'), r => { if (r.request().url() !== API) return r.abort(); gh.vezes++; r.fulfill({ status: gh.status, headers: { 'access-control-allow-origin': '*', 'content-type': 'application/json' }, body: gh.corpo }) })
    await p.goto(CASA + onde, { waitUntil: 'load' }); await p.waitForTimeout(2500); return { c, p, gh }
  }
  // 13000 + 5 da 1.7, 100 - 49 da 1.6, nada da 1.1 e 4 da 1.0.
  for (const [nome, st, corpo, quer, onde, extra] of [['o de agora', 200, versoes(0), 13060], ['o de agora, em árabe', 200, versoes(0), 13060, 'ar/'], ['o de agora, sem animação', 200, versoes(0), 13060, '', { reducedMotion: 'reduce' }], ['o GitHub recusou', 403, '{"message":"API rate limit exceeded"}', 12345], ['o GitHub fora do ar', 503, '', 12345], ['a resposta veio estranha', 200, '{}', 12345], ['a conta deu menos que o publicado', 200, versoes(-5000), 12345], ['a lista veio vazia', 200, '[]', 12345]]) {
    const { c, p } = await abre(st, corpo, onde, extra), n = await le(p); vale(n === quer && !p.erros.length, `${nome}: ${n} ${p.erros.join(' | ')}`); await c.close()
  }
  const { c, p, gh } = await abre(200, versoes(0)); gh.corpo = versoes(25); const volta = () => p.evaluate(() => document.dispatchEvent(new Event('visibilitychange')))
  await volta(); await p.waitForTimeout(1500); vale(gh.vezes === 1 && await le(p) === 13060, `voltar logo à página não pergunta de novo (${gh.vezes})`)
  await p.evaluate(() => { const d = Date.now; Date.now = () => d() + 61000 }); await volta(); await p.waitForTimeout(1500); vale(gh.vezes === 2 && await le(p) === 13085, `depois de um minuto, voltar à página traz o número novo (${await le(p)})`); await c.close()
  publicado = ''; const z = await abre(200, versoes(0)); vale(await le(z.p) === null && !z.p.erros.length, 'sem o publicado, a linha não aparece'); await z.c.close(); casa.close()
}
await b.close(); console.log(ruins ? `${ruins} ERROS` : 'CONTADOR: TUDO CERTO'); process.exit(ruins ? 1 : 0)
