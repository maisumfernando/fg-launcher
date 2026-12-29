// O que o Fernando vê antes de publicar: a página inteira em português, a mesma página aberta na TV e o texto da versão em PDF, do jeito que o
// GitHub o mostra. Uso: node tools/site/material.mjs VERSÃO (a pasta "saida" tem a página montada, e "notas.html", o texto já passado pelo GitHub).
import { chromium } from 'playwright-core'
import http from 'node:http'; import fs from 'node:fs'; import path from 'node:path'
const versao = process.argv[2], tipos = { '.html': 'text/html', '.css': 'text/css', '.js': 'text/javascript', '.json': 'application/json', '.svg': 'image/svg+xml', '.webp': 'image/webp', '.jpg': 'image/jpeg', '.woff2': 'font/woff2' }
const casa = http.createServer((q, r) => {
  // A lista de versões do ar ainda termina na anterior: aqui a página já aparece como vai ficar.
  if (q.url.split('?')[0].endsWith('/versao.json')) { r.writeHead(200, { 'content-type': 'application/json' }); return r.end(JSON.stringify({ esquema: 1, versoes: [{ nome: versao, recolhida: false }] })) }
  const f = path.join('saida', decodeURIComponent(new URL(q.url, 'http://x').pathname).replace(/^\/fg-launcher\//, '').replace(/(^|\/)$/, '$1index.html'))
  fs.readFile(f, (e, b) => { if (e) { r.writeHead(404); return r.end() } r.writeHead(200, { 'content-type': tipos[path.extname(f)] || 'application/octet-stream' }); r.end(b) })
}).listen(8123)
fs.mkdirSync('material', { recursive: true }); const b = await chromium.launch({ channel: 'chrome' }), URL_ = 'http://localhost:8123/fg-launcher/'
const abre = async (ua, viewport, extra = {}) => { const c = await b.newContext({ userAgent: ua, viewport, locale: 'pt-BR', ...extra }), p = await c.newPage(); await p.goto(URL_, { waitUntil: 'load' }); await p.waitForTimeout(2500); return p }
const rola = p => p.evaluate(async () => { const vai = y => scrollTo({ top: y, behavior: 'instant' }); for (let y = 0; y < document.body.scrollHeight; y += 500) { vai(y); await new Promise(r => setTimeout(r, 120)) } await Promise.all([...document.images].map(i => i.decode().catch(() => { }))); vai(0); await new Promise(r => setTimeout(r, 600)) })
const PC = 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0 Safari/537.36', TV = 'Mozilla/5.0 (Linux; Android 12; Smart TV Build/SP1A) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/110.0 Safari/537.36 BrowseHere/6', CEL = 'Mozilla/5.0 (Linux; Android 14; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0 Mobile Safari/537.36'
{ const p = await abre(PC, { width: 1440, height: 900 }); await rola(p); const total = await p.evaluate(() => document.body.scrollHeight)
  for (let y = 0, i = 1; y < total; y += 1440, i++) await p.screenshot({ path: `material/pagina-${String(i).padStart(2, '0')}.png`, fullPage: true, clip: { x: 0, y, width: 1440, height: Math.min(1440, total - y) } })
  console.log('contador na página:', await p.evaluate(() => document.querySelector('#conta').innerText.replace(/\s+/g, ' ')), '| altura', total) }
{ const p = await abre(TV, { width: 960, height: 540 }, { deviceScaleFactor: 2 }); await p.screenshot({ path: 'material/tv-1.png' }); console.log('na TV, o foco está em', await p.evaluate(() => document.querySelector('.foco')?.textContent.trim())) }
{ const p = await abre(CEL, { width: 412, height: 915 }, { hasTouch: true, isMobile: true, deviceScaleFactor: 2 }); await p.screenshot({ path: 'material/celular-1.png' }) }
const arquivos = [['FG-Launcher.apk', '24 MB'], ['FG-Launcher-Leve.apk', '24 MB'], ['FG-Ponte.apk', '71 kB'], ['FG-Launcher-atualizacao.apk', '24 MB'], ['FG-Launcher-Leve-atualizacao.apk', '24 MB'], ['SOMAS.txt', '1 kB']]
const novas = JSON.parse(fs.readFileSync('docs/atualizacao.json', 'utf8')).versoes.find(v => v.nome === versao), lista = novas.novidades['pt-BR'].map(x => `<li>${x}</li>`).join('')
const h = `<!doctype html><html lang="pt-BR"><meta charset="utf-8"><title>FG Launcher ${versao}: texto da versão</title><style>
@page{size:A4;margin:16mm 15mm}body{font:10.5pt/1.55 "Noto Sans",system-ui,sans-serif;color:#1f2328;margin:0}h1{font-size:20pt;margin:0 0 2mm}h2{font-size:14pt;border-bottom:1px solid #d1d9e0;padding-bottom:1.5mm;margin:7mm 0 3mm;break-after:avoid}
a{color:#0969da;text-decoration:none}li{margin:1.4mm 0;break-inside:avoid}ul{padding-left:6mm}table{border-collapse:collapse;width:100%;margin:3mm 0;break-inside:avoid}td,th{border:1px solid #d1d9e0;padding:1.6mm 3mm;text-align:left;vertical-align:top}code{font-size:9.5pt}
.selo{display:inline-block;border:1px solid #1a7f37;color:#1a7f37;border-radius:20px;padding:0 3mm;font-size:9pt;vertical-align:middle}.aviso{background:#f6f8fa;border:1px solid #d1d9e0;border-radius:6px;padding:3mm 4mm;margin:0 0 6mm;color:#59636e}.quebra{break-before:page}</style>
<p class="aviso">Prévia para conferir antes de publicar. O que vem abaixo é o texto que vai aparecer na página de versões do GitHub. No fim, as novidades que o próprio launcher mostra.</p>
<h1>FG Launcher ${versao} <span class="selo">Latest</span></h1>${fs.readFileSync('notas.html', 'utf8')}<h2>Arquivos (Assets)</h2><table>${arquivos.map(a => `<tr><td>${a[0]}</td><td>${a[1]}</td></tr>`).join('')}</table>
<h2 class="quebra">O que o launcher mostra na TV</h2><p>Em Ajustes, Atualizações, "O que mudou nesta versão", e na janela de quem recebe a ${versao} pelo próprio launcher:</p><ul>${lista}</ul></html>`
fs.writeFileSync('saida/texto-da-versao.html', h); const p = await b.newPage(); await p.goto(URL_ + 'texto-da-versao.html', { waitUntil: 'networkidle' })
await p.pdf({ path: 'material/texto-da-versao.pdf', preferCSSPageSize: true, printBackground: true }); await b.close(); casa.close(); console.log(fs.readdirSync('material').join(' '))
