// Quem tem a página antiga guardada no navegador chega à nova? Abre a página velha, publica a nova por baixo e volta a ela de vários jeitos, na TV,
// no celular e no computador, com a cópia guardada de verdade no disco do Chrome.
//   node tools/site/em_dia.mjs NOVA SEGUINTE VELHA...   pastas montadas: a de agora, uma com outro selo e as que já estiveram no ar
// O site do GitHub deixa guardar por dez minutos; aqui são dois segundos, para a cópia vencer logo.
import { chromium } from 'playwright-core'
import http from 'node:http'; import fs from 'node:fs'; import os from 'node:os'; import path from 'node:path'; import crypto from 'node:crypto'
const [NOVA, SEGUINTE, ...VELHAS] = process.argv.slice(2), RAIZ = '/fg-launcher/', CASA = 'http://localhost:8125' + RAIZ
const tipos = { '.html': 'text/html', '.css': 'text/css', '.js': 'text/javascript', '.svg': 'image/svg+xml', '.webp': 'image/webp', '.jpg': 'image/jpeg', '.woff2': 'font/woff2', '.txt': 'text/plain' }
let ruins = 0; const vale = (ok, o) => { console.log((ok ? 'certo: ' : 'ERRADO: ') + o); if (!ok) ruins++ }, espera = ms => new Promise(r => setTimeout(r, ms))
let site = NOVA, ligado = true, desvio = null, naoGuarda = null, paginas = 0
http.createServer((q, r) => {
  const u = decodeURIComponent(new URL(q.url, 'http://x').pathname); if (!ligado) return q.socket.destroy(); if (!u.startsWith(RAIZ)) { r.writeHead(404); return r.end() }
  if (q.headers['sec-fetch-dest'] === 'document') paginas++
  const f = path.join(desvio?.(q, u) ?? site, u.slice(RAIZ.length).replace(/(^|\/)$/, '$1index.html'))
  fs.readFile(f, (e, b) => {
    if (e) { r.writeHead(404); return r.end() }
    const etag = '"' + crypto.createHash('md5').update(b).digest('hex') + '"', h = { etag, 'content-type': tipos[path.extname(f)] || 'application/octet-stream', 'cache-control': naoGuarda?.test(u) ? 'no-store' : 'max-age=2' }
    if (q.headers['if-none-match'] === etag) { r.writeHead(304, h); return r.end() } r.writeHead(200, h); r.end(b)
  })
}).listen(8125)
const selo = d => { try { return fs.readFileSync(path.join(d, 'selo.txt'), 'utf8').trim() } catch { return 'sem selo' } }, S = selo(NOVA), S2 = selo(SEGUINTE)
const APARELHOS = {
  tv: { userAgent: 'Mozilla/5.0 (Linux; Android 12; Smart TV Build/SP1A) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/110.0 Safari/537.36 BrowseHere/6', viewport: { width: 960, height: 540 }, deviceScaleFactor: 2 },
  celular: { userAgent: 'Mozilla/5.0 (Linux; Android 14; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0 Mobile Safari/537.36', viewport: { width: 412, height: 915 }, hasTouch: true, isMobile: true },
  computador: { userAgent: 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0 Safari/537.36', viewport: { width: 1280, height: 800 } },
}
// Nada de interceptar pedidos aqui: isso desligaria a cópia guardada, que é o que se quer pôr à prova. O GitHub fica fora do alcance por outro caminho.
const FORA = ['--host-resolver-rules=MAP api.github.com 127.0.0.1:9, MAP github.com 127.0.0.1:9']
const navegador = (pasta, a, args = [], extra = {}) => chromium.launchPersistentContext(pasta, { channel: 'chrome', locale: 'pt-BR', args: [...FORA, ...args], ...APARELHOS[a], ...extra })
const pasta = () => fs.mkdtempSync(path.join(os.tmpdir(), 'emdia-'))
const agora = p => p.evaluate(() => document.querySelector('meta[name=selo]')?.content ?? 'sem selo').catch(() => '?')
async function chega(p, quer, ms = 6000) { const fim = Date.now() + ms; let v; do { v = await agora(p); if (v === quer) return v; await espera(150) } while (Date.now() < fim); return v }
async function comeca(a, de, onde = '', args, extra) {
  site = de; desvio = null; naoGuarda = null; ligado = true; const onde_ = pasta(), c = await navegador(onde_, a, args, extra), p = c.pages()[0] ?? await c.newPage(); p.erros = []; p.on('pageerror', e => p.erros.push(String(e)))
  await p.goto(CASA + onde, { waitUntil: 'load' }); await espera(2600); return { c, p, pasta: onde_ }
}
const volta = async p => { await p.goto('about:blank'); paginas = 0; await p.goBack({ waitUntil: 'load' }).catch(() => {}) }

for (const a of Object.keys(APARELHOS)) {
  for (const velha of VELHAS) {
    const nome = `${a}, com a página ${path.basename(velha)} guardada`
    { // Pelo endereço, como quem toca no link do vídeo.
      const { c, p } = await comeca(a, velha); vale(await agora(p) === selo(velha), `${nome}: abriu a antiga`); site = NOVA; await p.goto('about:blank'); await p.goto(CASA, { waitUntil: 'load' })
      vale(await chega(p, S) === S && !p.erros.length, `${nome}: abrir pelo endereço mostra a nova ${p.erros.join(' | ')}`); await c.close()
    }
    { // A aba que volta da memória do navegador, com tudo guardado: nada do site é perguntado, e a página antiga não tem como saber.
      const { c, p } = await comeca(a, velha); site = NOVA; await volta(p); await espera(2500); const v = await agora(p); console.log(`medida: ${nome}: voltar a ela pelo histórico mostra a ${v === S ? 'NOVA' : 'ANTIGA'}, com ${paginas} pergunta(s) ao site`)
      await p.goto(CASA + '?v=1.7', { waitUntil: 'load' }); vale(await chega(p, S) === S, `${nome}: o endereço com ?v=1.7 mostra a nova`)
      await c.close()
    }
    // A mesma volta, quando o navegador guardou a página e não os arquivos dela.
    for (const onde of ['', '?tv#instalar']) {
      site = velha; desvio = null; ligado = true; naoGuarda = /\.js$/; const c = await navegador(pasta(), a), p = c.pages()[0]; await p.goto(CASA + onde, { waitUntil: 'load' }); await espera(2600); site = NOVA; await volta(p)
      const v = await chega(p, S); vale(v === S && p.url() === CASA + onde && paginas <= 2, `${nome}: com os arquivos fora da memória, ela se troca sozinha (${v}, ${p.url()}, ${paginas} página(s) pedida(s))`); naoGuarda = null; await c.close()
    }
  }
  // Daqui em diante: quem tem a página nova recebe a seguinte.
  for (const onde of ['', '?tv#instalar', 'ar/?tv', 'ponte.html#192.168.0.10:8765/abcdefgh1234', 'ja/privacidade.html']) {
    const { c, p } = await comeca(a, NOVA, onde); const ida = p.url(); vale(await agora(p) === S, `${a}, ${onde || 'principal'}: abriu a de agora`); site = SEGUINTE; await volta(p)
    const v = await chega(p, S2); await espera(1500); vale(v === S2 && p.url() === ida && paginas === 1 && !p.erros.length, `${a}, ${onde || 'principal'}: a guardada se troca pela seguinte, uma vez só, no mesmo endereço (${p.url()}, ${paginas}) ${p.erros.join(' | ')}`); await c.close()
  }
  { // O navegador fechado e aberto de novo, com as abas de antes.
    for (const [de, para, quer, nome] of [[NOVA, SEGUINTE, S2, 'de agora'], [VELHAS[0], NOVA, S, 'antiga']]) {
      const { c, pasta: d } = await comeca(a, de); await c.close(); site = para; paginas = 0
      const n = await navegador(d, a, ['--restore-last-session']); await espera(3500); const p = n.pages().find(x => x.url().startsWith(CASA))
      if (!p) console.log(`medida: ${a}: este Chrome não reabriu a aba ${nome}`); else { const v = await chega(p, quer, 4000); if (nome === 'antiga') console.log(`medida: ${a}: reabrir o navegador com a aba ${nome} mostra a ${v === quer ? 'NOVA' : 'ANTIGA'}`); else vale(v === quer, `${a}: reabrir o navegador com a aba ${nome} traz a seguinte (${v})`) }
      await n.close()
    }
  }
}
{ // A aba congelada, que volta sem recarregar nada.
  site = NOVA; const c = await chromium.launchPersistentContext(pasta(), { channel: 'chrome', locale: 'pt-BR', args: FORA, ignoreDefaultArgs: ['--disable-back-forward-cache'], ...APARELHOS.celular }), p = c.pages()[0]
  await p.goto(CASA, { waitUntil: 'load' }); await p.evaluate(() => addEventListener('pageshow', e => { window.congelada = e.persisted })); await espera(2600); await p.goto(CASA + 'privacidade.html', { waitUntil: 'load' }); site = SEGUINTE; await p.goBack(); const v = await chega(p, S2)
  vale(v === S2, `a aba congelada também se troca (${v})`); await c.close()
}
{ // Sem internet, a página guardada continua lá, quieta.
  const { c, p } = await comeca('tv', NOVA); ligado = false; await volta(p); await espera(2500); vale(await agora(p) === S && paginas === 0 && !p.erros.length, `sem internet, a página guardada fica e não recarrega ${p.erros.join(' | ')}`)
  ligado = true; site = SEGUINTE; await p.evaluate(() => { const d = Date.now; Date.now = () => d() + 61000; document.dispatchEvent(new Event('visibilitychange')) }); vale(await chega(p, S2) === S2, 'e, com a internet de volta, a próxima olhada traz a nova'); await c.close()
}
{ // O selo novo chegou antes da página: não adianta recarregar.
  const { c, p } = await comeca('tv', NOVA); desvio = (q, u) => u.endsWith('/selo.txt') ? SEGUINTE : null; await volta(p); await espera(4000); vale(await agora(p) === S && paginas === 0, `com o selo na frente da página, ela espera, sem recarregar (${paginas})`); await c.close()
}
for (const [nome, cala] of [['um navegador que insiste na cópia velha', false], ['o mesmo, sem poder guardar nada', true]]) { // Quem pede a página de verdade recebe sempre a velha; só as perguntas do código veem a nova.
  site = NOVA; desvio = null; const c = await navegador(pasta(), 'tv'); if (cala) await c.addInitScript(() => Object.defineProperty(window, 'sessionStorage', { get() { throw new Error('não pode') } }))
  const p = c.pages()[0]; desvio = q => q.headers['sec-fetch-dest'] === 'document' ? NOVA : SEGUINTE; paginas = 0; await p.goto(CASA + '?tv', { waitUntil: 'load' }); await espera(7000)
  vale(paginas <= 3 && p.url().includes('v=' + S2), `${nome}: tenta e para, sem entrar em laço (${paginas} páginas, ${p.url()})`); const antes = paginas; await espera(3000); vale(paginas === antes, `${nome}: parou mesmo`); await c.close()
}
{ // Quem já está usando não é interrompido.
  const { c, p } = await comeca('computador', NOVA); site = SEGUINTE; let solta; desvio = null
  await p.evaluate(() => { const f = window.fetch; window.fetch = (...a) => String(a[0]).includes('selo.txt') ? new Promise(r => setTimeout(r, 1200)).then(() => f(...a)) : f(...a); const d = Date.now; Date.now = () => d() + 61000; document.dispatchEvent(new Event('visibilitychange')) })
  paginas = 0; await p.mouse.wheel(0, 2400); await espera(5000); vale(await agora(p) === S && paginas === 0 && await p.evaluate(() => scrollY) > 1000, 'no meio da leitura, a página não recarrega')
  await p.evaluate(() => { Object.defineProperty(document, 'hidden', { get: () => true }); document.dispatchEvent(new Event('visibilitychange')) }); vale(await chega(p, S2) === S2, 'e se troca quando a pessoa sai dela'); await espera(500); const y = await p.evaluate(() => scrollY); vale(y > 1000, `voltando ao mesmo ponto (${y})`); await c.close()
}
{ // Só o número de downloads mudou: ninguém recarrega.
  const { c, p } = await comeca('celular', NOVA); await volta(p); await espera(2500); vale(await agora(p) === S && paginas === 0, 'sem página nova, nada recarrega'); await c.close()
}
console.log(ruins ? `${ruins} ERROS` : 'PÁGINA EM DIA: TUDO CERTO'); process.exit(ruins ? 1 : 0)
