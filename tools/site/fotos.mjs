// As fotos do site que não vêm da TV, em cada idioma: a página do celular e a prévia que aparece quando alguém manda o endereço.
// Uso: node tools/site/fotos.mjs (precisa do playwright-core e do Chrome; as telas da TV já têm de estar em docs/assets/telas)
import { chromium } from 'playwright-core'
import http from 'node:http'; import fs from 'node:fs'
const I18N = 'app/src/main/assets/i18n/', TELAS = 'docs/assets/telas/', SAIDA = 'telas/'; fs.mkdirSync(SAIDA, { recursive: true })
const ler = f => fs.existsSync(f) ? JSON.parse(fs.readFileSync(f, 'utf8')) : {}
const tags = ['pt-BR', 'pt-PT', ...fs.readdirSync(TELAS, { withFileTypes: true }).filter(d => d.isDirectory() && d.name !== 'pt-PT').map(d => d.name)], rtl = t => t.startsWith('ar')
const texto = t => { const x = t.startsWith('pt') ? ler(`${I18N}${t}.json`) : { ...ler(I18N + 'en-US.json'), ...ler(`${I18N}${t}.json`) }; return s => x[s] || s }
const molde = fs.readFileSync('app/src/main/assets/celular.html', 'utf8')
// Os textos entram na página do mesmo jeito que no launcher (PhonePanel.fill), cada um com o escape do lugar onde cai.
const corte = molde.indexOf('<script>'), poe = (h, t, f) => h.replace(/\{\{([^]+?)\}\}/g, (_, s) => f(texto(t)(s)))
const celular = t => (poe(molde.slice(0, corte), t, x => x.replaceAll('&', '&amp;').replaceAll('<', '&lt;').replaceAll('"', '&quot;')) + poe(molde.slice(corte), t, x => x.replace(/[\\'"]/g, '\\$&'))).replaceAll('%BASE%', '/').replaceAll('%LANG%', t).replaceAll('%DIR%', rtl(t) ? 'rtl' : 'ltr')
const tons = { base: '#1c0f08', surface: '#291a11', raised: '#3b291f', text: '#f9eee4', muted: '#c1afa1', accent: '#e4ab6b', onAccent: '#211203', line: '#55402f' }
const frase = 'Sua TV abre no que você usa.', titulo = t => ler(`tools/site/textos/${t}.json`)[frase] || frase
const previa = t => `<!doctype html><html lang="${t}" dir="${rtl(t) ? 'rtl' : 'ltr'}"><meta charset="utf-8"><style>
@font-face{font-family:D;src:url(/docs/assets/fontes/red-hat-display.woff2);font-weight:300 900}@font-face{font-family:D;src:url(/docs/assets/fontes/red-hat-display-ext.woff2);font-weight:300 900;unicode-range:U+0100-0130,U+0132-0151,U+0154-02BA}
body{margin:0;width:1200px;height:630px;overflow:hidden;background:radial-gradient(900px 520px at 72% 4%,#3b2413,#1c0f08 68%);color:#f9eee4;font-family:D,system-ui,sans-serif;position:relative}
h1{position:absolute;inset-inline-start:64px;top:0;height:250px;display:flex;align-items:center;width:800px;margin:0;font-weight:500;font-size:var(--t,86px);line-height:${/ar|hi/.test(t) ? 1.26 : /ja|zh/.test(t) ? 1.2 : 1};letter-spacing:${/ar|hi|ja|zh/.test(t) ? 0 : '-.045em'};text-wrap:balance}
p{position:absolute;inset-inline-end:64px;top:66px;margin:0;color:#e4ab6b;font-size:26px;line-height:1.32;text-align:end}
img{position:absolute;left:64px;top:262px;width:1072px;border-radius:26px;box-shadow:0 0 0 9px #0a0807,0 30px 90px #000}</style>
<h1><span>${titulo(t)}</span></h1><p>FG Launcher<br><span dir="ltr">Google TV<br>Android TV</span></p><img src="/docs/assets/telas/${t === 'pt-BR' ? '' : t + '/'}02-inicio-foco.webp"></html>`
const casa = http.createServer((q, r) => {
  const u = new URL(q.url, 'http://x'), [, que, t] = u.pathname.split('/'), manda = (b, k) => { r.writeHead(200, { 'content-type': k }); r.end(b) }
  if (que === 'celular' && u.pathname.endsWith('/') && tags.includes(t)) return manda(celular(t), 'text/html; charset=utf-8')
  if (que === 'previa') return manda(previa(t), 'text/html; charset=utf-8')
  if (que === 'docs') return fs.readFile('.' + u.pathname, (e, b) => e ? (r.writeHead(404), r.end()) : manda(b, u.pathname.endsWith('webp') ? 'image/webp' : 'font/woff2'))
  if (u.pathname.includes('ask')) return setTimeout(() => manda('{}', 'application/json'), 20000)
  manda(JSON.stringify({ ...tons, ok: true, message: '', id: '-', arrows: true }), 'application/json')
}).listen(8124)
const b = await chromium.launch({ channel: 'chrome' })
for (const t of tags) {
  const c = await b.newContext({ viewport: { width: 390, height: 750 }, deviceScaleFactor: 2, locale: t, hasTouch: true, isMobile: true }), p = await c.newPage(); await p.addInitScript(() => localStorage.setItem('fg-cheia', '0')) // já respondeu à oferta de tela cheia
  await p.goto(`http://localhost:8124/celular/${t}/`, { waitUntil: 'domcontentloaded' }); await p.waitForTimeout(1800); await p.screenshot({ path: `${SAIDA}${t}+celular-controle.png` }); await c.close()
  if (fs.existsSync(`${TELAS}${t === 'pt-BR' ? '' : t + '/'}02-inicio-foco.webp`)) {
    const g = await b.newPage({ viewport: { width: 1200, height: 630 } }); await g.goto(`http://localhost:8124/previa/${t}`, { waitUntil: 'networkidle' })
    // A frase ocupa no máximo duas linhas, e a letra cresce até onde couber.
    await g.evaluate(async () => { await document.fonts.ready; const s = document.querySelector('h1 span'), linhas = () => s.getClientRects().length; for (let k = 92; k > 44; k -= 2) { document.body.style.setProperty('--t', k + 'px'); if (s.getBoundingClientRect().height < 205 && linhas() <= 2) break } })
    await g.waitForTimeout(200); await g.screenshot({ path: `${SAIDA}${t}+previa.png` }); await g.close()
  }
  console.log(t)
}
await b.close(); casa.closeAllConnections(); casa.close()
