// Abre o site numa tela de TV, só com as setas e o OK, e confere o caminho até o download. Também confere que o celular e o
// computador continuam com a página de sempre. Uso: node tools/site_na_tv.mjs (precisa do playwright-core e do Chrome)
import { chromium } from 'playwright-core'
import http from 'node:http'; import fs from 'node:fs'; import path from 'node:path'
const tipos = { '.html': 'text/html', '.css': 'text/css', '.js': 'text/javascript', '.svg': 'image/svg+xml', '.webp': 'image/webp', '.jpg': 'image/jpeg', '.woff2': 'font/woff2' }
const casa = http.createServer((q, r) => { const f = path.join('docs', decodeURIComponent(new URL(q.url, 'http://x').pathname).replace(/\/$/, '/index.html')); fs.readFile(f, (e, b) => { if (e) { r.writeHead(404); return r.end() } r.writeHead(200, { 'content-type': tipos[path.extname(f)] || 'application/octet-stream' }); r.end(b) }) }).listen(8123)
fs.mkdirSync('telas', { recursive: true })
const b = await chromium.launch({ channel: 'chrome' }); let ruins = 0
const vale = (ok, o) => { console.log((ok ? 'certo: ' : 'ERRADO: ') + o); if (!ok) ruins++ }
const BH = 'Mozilla/5.0 (Linux; Android 12; Smart TV Build/SP1A) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/110.0 Safari/537.36 BrowseHere/6'
const PC = 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0 Safari/537.36'
const CEL = 'Mozilla/5.0 (Linux; Android 14; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0 Mobile Safari/537.36'
async function pagina(userAgent, viewport, extra = {}) {
  const c = await b.newContext({ userAgent, viewport, ...extra }); const p = await c.newPage(); const pedidos = []; p.erros = []
  p.on('pageerror', e => p.erros.push(String(e))); await c.route(u => !u.href.startsWith('http://localhost'), r => { pedidos.push(r.request().url()); r.fulfill({ status: 200, headers: { 'content-disposition': 'attachment; filename=FG-Launcher.apk', 'content-type': 'application/vnd.android.package-archive' }, body: 'apk' }) })
  await p.goto('http://localhost:8123/', { waitUntil: 'load' }); await p.waitForTimeout(900); return { p, c, pedidos }
}
const foco = p => p.evaluate(() => { const e = document.querySelector('.foco'); if (!e) return null; const r = e.getBoundingClientRect(); return { texto: e.textContent.trim().slice(0, 50), h: r.height, dentro: r.top >= 0 && r.bottom <= innerHeight } })
for (const [nome, w, h, dpr] of [['tv-1080', 960, 540, 2], ['tv-larga', 1920, 1080, 1], ['tv-720', 1280, 720, 1]]) {
  const { p, c, pedidos } = await pagina(BH, { width: w, height: h }, { deviceScaleFactor: dpr })
  await p.screenshot({ path: `telas/${nome}.png` })
  const f = await foco(p); vale(f?.texto === 'Baixar o FG Launcher' && f.dentro, `${nome}: o primeiro foco é o botão de baixar (${JSON.stringify(f)})`)
  vale(await p.evaluate(() => document.activeElement?.id === 'baixar'), `${nome}: o OK do controle cai nele`)
  const cabe = await p.evaluate(() => { const r = document.querySelector('.aqui .passos').getBoundingClientRect(); return { fim: Math.round(r.bottom), tela: innerHeight, letra: getComputedStyle(document.querySelector('.aqui li')).fontSize } })
  vale(cabe.fim <= cabe.tela, `${nome}: o botão e os três passos cabem na primeira tela (${JSON.stringify(cabe)})`)
  vale(await p.evaluate(() => document.documentElement.scrollWidth <= innerWidth + 1), `${nome}: nada sai pelos lados`)
  const baixa = p.waitForEvent('download', { timeout: 8000 }).catch(() => null); await p.keyboard.press('Enter'); const d = await baixa
  vale(!!d && pedidos.some(u => u.endsWith('/releases/latest/download/FG-Launcher.apk')), `${nome}: um OK começa o download`)
  // Só com as setas: descer à edição leve, ir ao lado, seguir a página e voltar ao botão.
  await p.keyboard.press('ArrowDown'); await p.waitForTimeout(500); let g = await foco(p); vale(/edição leve/i.test(g?.texto || '') && g.dentro, `${nome}: para baixo, a edição leve (${g?.texto})`); await p.screenshot({ path: `telas/${nome}-leve.png` })
  await p.keyboard.press('ArrowRight'); await p.waitForTimeout(400); g = await foco(p); vale(/Ver o que ele faz/.test(g?.texto || ''), `${nome}: para o lado, "Ver o que ele faz" (${g?.texto})`)
  await p.keyboard.press('ArrowUp'); await p.waitForTimeout(500); g = await foco(p); vale(/Baixar o FG Launcher/.test(g?.texto || ''), `${nome}: para cima, volta ao botão (${g?.texto})`)
  let fora = 0; for (let i = 0; i < 40; i++) { await p.keyboard.press('ArrowDown'); await p.waitForTimeout(170); const x = await foco(p); if (!x) fora++ } await p.waitForTimeout(700); g = await foco(p); vale(!fora && g?.dentro, `${nome}: descendo até o fim, o foco continua à vista (${g?.texto})`); await p.screenshot({ path: `telas/${nome}-fim.png` })
  vale(!p.erros.length, `${nome}: sem erro na página ${p.erros.join('; ')}`); await c.close()
}
for (const [nome, ua, w, h, extra] of [['pc', PC, 1440, 900, {}], ['celular', CEL, 412, 915, { hasTouch: true, isMobile: true, deviceScaleFactor: 2 }]]) {
  const { p, c } = await pagina(ua, { width: w, height: h }, extra); await p.screenshot({ path: `telas/${nome}.png` })
  vale(await p.evaluate(() => getComputedStyle(document.querySelector('.aqui')).display === 'none' && document.querySelector('.abre').offsetHeight > 200), `${nome}: a página de sempre`)
  await p.locator('#instalar').scrollIntoViewIfNeeded(); await p.waitForTimeout(800); await p.screenshot({ path: `telas/${nome}-instalar.png` }); vale(!p.erros.length, `${nome}: sem erro na página ${p.erros.join('; ')}`); await c.close()
}
// O que a página diz tem de ser verdade.
const t = fs.readFileSync('docs/index.html', 'utf8'); vale(!/earthporn/i.test(t), 'sem a palavra que saiu'); vale(!/colaborador|contribu/i.test(t), 'sem convite a colaboradores')
const linguas = fs.readdirSync('app/src/main/assets/i18n').filter(f => f.endsWith('.json')).length + 1; vale(t.includes(`fala ${linguas} idiomas`), `o número de idiomas é ${linguas}`)
await b.close(); casa.close(); process.exit(ruins ? 1 : 0)
