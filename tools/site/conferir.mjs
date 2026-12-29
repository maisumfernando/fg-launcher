// Abre o site em todos os idiomas, numa tela de TV só com as setas e o OK, no computador e no celular, e confere o caminho até o
// download. Uso: python3 tools/site/gerar.py saida && node tools/site/conferir.mjs (precisa do playwright-core e do Chrome)
import { chromium } from 'playwright-core'
import http from 'node:http'; import fs from 'node:fs'; import path from 'node:path'
const tipos = { '.html': 'text/html', '.css': 'text/css', '.js': 'text/javascript', '.svg': 'image/svg+xml', '.webp': 'image/webp', '.jpg': 'image/jpeg', '.woff2': 'font/woff2' }
const RAIZ = '/fg-launcher/', CASA = 'http://localhost:8123' + RAIZ; let ruins = 0
// A versão que a página vai oferecer depois de publicada: a primeira da lista.
const NOVA = JSON.parse(fs.readFileSync('docs/atualizacao.json', 'utf8')).versoes[0].nome
const casa = http.createServer((q, r) => {
  const u = decodeURIComponent(new URL(q.url, 'http://x').pathname); if (!u.startsWith(RAIZ)) { r.writeHead(404); return r.end() }
  const f = path.join('saida', u.slice(RAIZ.length).replace(/(^|\/)$/, '$1index.html'))
  // O contador nasce na hora de publicar (numeros.py): aqui, um número de mentira, para o lugar dele também ser conferido.
  if (u.endsWith('/downloads.json')) { r.writeHead(200, { 'content-type': 'application/json' }); return r.end('{"total":12345,"descontos":{"v1.1":41,"v1.6":49}}') }
  if (u.endsWith('/versao.json')) { r.writeHead(200, { 'content-type': 'application/json' }); return r.end('{"esquema":1,"versoes":[{"nome":"9.9","recolhida":true},{"nome":"' + NOVA + '","recolhida":false}]}') }
  fs.readFile(f, (e, b) => { if (e) { console.log('ERRADO: não existe ' + u); ruins++; r.writeHead(404); return r.end() } r.writeHead(200, { 'content-type': tipos[path.extname(f)] || 'application/octet-stream' }); r.end(b) })
}).listen(8123)
fs.mkdirSync('telas', { recursive: true })
const b = await chromium.launch({ channel: 'chrome' })
const vale = (ok, o) => { console.log((ok ? 'certo: ' : 'ERRADO: ') + o); if (!ok) ruins++ }
const BH = 'Mozilla/5.0 (Linux; Android 12; Smart TV Build/SP1A) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/110.0 Safari/537.36 BrowseHere/6'
const PC = 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0 Safari/537.36'
const CEL = 'Mozilla/5.0 (Linux; Android 14; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0 Mobile Safari/537.36'
const TV = [['tv-1080', 960, 540, 2], ['tv-larga', 1920, 1080, 1], ['tv-720', 1280, 720, 1]]
// Os idiomas do launcher, com o endereço de cada um, como a página os lista.
const IDIOMAS = JSON.parse(/IDIOMAS=(\{.*?\})/.exec(fs.readFileSync('saida/index.html', 'utf8'))[1]), tags = Object.keys(IDIOMAS)
const linguas = fs.readdirSync('app/src/main/assets/i18n').filter(f => f.endsWith('.json')).length + 1
vale(tags.length === linguas, `a página existe nos ${linguas} idiomas do launcher (${tags.length})`)
async function pagina(userAgent, viewport, extra = {}, onde = '', locale = 'pt-BR') {
  const c = await b.newContext({ userAgent, viewport, locale, ...extra }); const p = await c.newPage(); const pedidos = []; p.erros = []
  p.on('pageerror', e => p.erros.push(String(e))); await c.route(u => !u.href.startsWith('http://localhost'), r => { pedidos.push(r.request().url()); r.fulfill({ status: 200, headers: { 'content-disposition': 'attachment; filename=FG-Launcher.apk', 'content-type': 'application/vnd.android.package-archive' }, body: 'apk' }) })
  await p.goto(CASA + onde, { waitUntil: 'load' }); await p.waitForTimeout(700); return { p, c, pedidos }
}
// O que já foi pedido ao GitHub para baixar, na ordem.
const baixou = l => l.filter(u => u.startsWith('https://github.com/maisumfernando/fg-launcher/releases/latest/download/')).map(u => u.split('/').pop()).join(' ')
const foco = p => p.evaluate(() => { const e = document.querySelector('.foco'); if (!e) return null; const r = e.getBoundingClientRect(); return { id: e.id, aceite: e.matches('.aqui [data-aceite]'), texto: e.textContent.trim().slice(0, 50), lista: !!e.closest('.linguas'), dentro: r.top >= -1 && r.bottom <= innerHeight + 1 } })
/* O que saiu do lugar: letra cortada num botão ou título e coisa para fora da tela. */
const defeitos = p => p.evaluate(() => {
  const ruim = []; if (document.documentElement.scrollWidth > innerWidth + 1) ruim.push('a página passa da largura da tela: ' + document.documentElement.scrollWidth)
  for (const e of document.querySelectorAll('h1,h2,h3,p,li,a,button,figcaption,dt,dd,code')) {
    if (!e.offsetParent || e.closest('.paletas,.fila,.linguas') || e.matches('.pular')) continue
    const r = e.getBoundingClientRect(), solto = getComputedStyle(e).display !== 'inline', nome = `${e.tagName.toLowerCase()} "${e.textContent.trim().slice(0, 40)}"`
    if (r.left < -1 || r.right > innerWidth + 1) ruim.push(`${nome} sai pelo lado (${Math.round(r.left)} a ${Math.round(r.right)})`)
    if (solto && e.clientWidth && e.scrollWidth > e.clientWidth + 2) ruim.push(`${nome} não cabe na largura (${e.scrollWidth} em ${e.clientWidth})`)
    if (solto && e.clientHeight && /^(BUTTON|A)$/.test(e.tagName) && e.scrollHeight > e.clientHeight + 3) ruim.push(`${nome} não cabe na altura (${e.scrollHeight} em ${e.clientHeight})`)
  }
  return ruim
})
const DISTINTOS = tags.filter(t => !['en-GB', 'es-MX', 'es-AR', 'es-ES', 'fr-CA'].includes(t)), INTEIRAS = new Set(['pt-BR', 'en-US', 'ar', 'de-DE', 'hi-IN', 'ja-JP'])

// 1. O português, na TV, passo a passo.
for (const [nome, w, h, dpr] of TV) {
  const { p, c, pedidos } = await pagina(BH, { width: w, height: h }, { deviceScaleFactor: dpr })
  let f = await foco(p); vale(f?.aceite && f.texto === 'Li e aceito' && f.dentro, `${nome}: o primeiro foco é "Li e aceito" (${JSON.stringify(f)})`)
  vale(await p.evaluate(() => document.activeElement?.matches('.aqui [data-aceite]')), `${nome}: o OK do controle cai nele`); await p.screenshot({ path: `telas/aceite-${nome}-1-antes.png` })
  // Sem o aceite, os dois botões de baixar não baixam nada e levam de volta à caixinha.
  await p.keyboard.press('ArrowDown'); await p.waitForTimeout(400); f = await foco(p); vale(f?.id === 'baixar' && f.dentro, `${nome}: para baixo, o botão de baixar (${f?.texto})`)
  await p.keyboard.press('Enter'); await p.waitForTimeout(700); f = await foco(p); vale(f?.aceite && !baixou(pedidos), `${nome}: antes do aceite, o botão de baixar leva à caixinha e não baixa`)
  await p.focus('.travou a[href$="Leve.apk"]'); await p.keyboard.press('Enter'); await p.waitForTimeout(700); f = await foco(p); vale(f?.aceite && f.dentro && !baixou(pedidos), `${nome}: antes do aceite, a edição leve também`)
  // Dá para ler o termo só com o controle e voltar.
  await p.keyboard.press('ArrowUp'); await p.waitForTimeout(400); f = await foco(p); vale(/Termo de uso/.test(f?.texto || ''), `${nome}: para cima, o endereço do termo (${f?.texto})`)
  await p.keyboard.press('Enter'); await p.waitForTimeout(1200); vale(p.url().endsWith('/termo.html') && await p.evaluate(() => document.querySelectorAll('.termo li').length === 9), `${nome}: OK abre o termo (${p.url()})`); if (nome === 'tv-1080') await p.screenshot({ path: 'telas/termo-tv.png' })
  for (let i = 0; i < 60; i++) await p.keyboard.press('ArrowDown'); await p.waitForTimeout(900); vale(await p.evaluate(() => scrollY + innerHeight > document.querySelector('.termo li:last-child').getBoundingClientRect().bottom + scrollY - 2), `${nome}: as setas rolam o termo até o fim`)
  await p.goBack(); await p.waitForTimeout(1200); f = await foco(p); vale(p.url() === CASA && f?.aceite, `${nome}: Voltar traz de novo à página, na caixinha (${f?.texto})`)
  await p.keyboard.press('Enter'); await p.waitForTimeout(600); f = await foco(p); vale(f?.id === 'baixar' && f.dentro && await p.evaluate(() => document.activeElement?.id === 'baixar' && !document.querySelector('a[aria-disabled]') && [...document.querySelectorAll('[data-aceite]')].every(c => c.getAttribute('aria-checked') === 'true')), `${nome}: um OK aceita e o foco vai ao botão de baixar (${f?.texto})`); vale(await p.evaluate(() => scrollY < 2), `${nome}: e a tela não sai do lugar`); await p.screenshot({ path: `telas/aceite-${nome}-2-depois.png` })
  const baixa = p.waitForEvent('download', { timeout: 8000 }).catch(() => null); await p.keyboard.press('Enter'); const d = await baixa
  vale(!!d && baixou(pedidos) === 'FG-Launcher.apk', `${nome}: o OK seguinte começa o download`)
  await p.keyboard.press('ArrowDown'); await p.waitForTimeout(500); let g = await foco(p); vale(/edição leve/i.test(g?.texto || '') && g.dentro, `${nome}: para baixo, a edição leve (${g?.texto})`)
  { const outra = p.waitForEvent('download', { timeout: 8000 }).catch(() => null); await p.keyboard.press('Enter'); vale(!!await outra && baixou(pedidos) === 'FG-Launcher.apk FG-Launcher-Leve.apk', `${nome}: e o OK baixa a leve`) }
  await p.keyboard.press('ArrowRight'); await p.waitForTimeout(400); g = await foco(p); vale(/Ver o que ele faz/.test(g?.texto || ''), `${nome}: para o lado, "Ver o que ele faz" (${g?.texto})`)
  await p.keyboard.press('ArrowUp'); await p.waitForTimeout(500); g = await foco(p); vale(/Baixar o FG Launcher/.test(g?.texto || ''), `${nome}: para cima, volta ao botão (${g?.texto})`)
  let fora = 0; for (let i = 0; i < 40; i++) { await p.keyboard.press('ArrowDown'); await p.waitForTimeout(150); if (!await foco(p)) fora++ } await p.waitForTimeout(700); g = await foco(p); vale(!fora && g?.dentro, `${nome}: descendo até o fim, o foco continua à vista (${g?.texto})`)
  vale(!p.erros.length, `${nome}: sem erro na página ${p.erros.join('; ')}`); await c.close()
}

// 2. Trocar de idioma só com o controle da TV.
{
  const { p, c } = await pagina(BH, { width: 960, height: 540 }, { deviceScaleFactor: 2 }); const aperta = async k => { await p.keyboard.press(k); await p.waitForTimeout(350) }
  let n = 0; while (n < 3 && !await p.evaluate(() => document.querySelector('header .foco'))) { await aperta('ArrowUp'); n++ } if ((await foco(p))?.id !== 'lingua') { await aperta('ArrowRight'); n++ } vale((await foco(p))?.id === 'lingua', `TV: da caixinha, ${n} setas chegam ao botão do globo`)
  await aperta('Enter'); const g = await foco(p); vale(g?.texto === 'Português (Brasil)' && g.dentro, `TV: a lista abre no idioma em uso (${g?.texto})`)
  vale(await p.evaluate(() => { const r = document.querySelector('.folha').getBoundingClientRect(); return r.top >= 0 && r.bottom <= innerHeight }), 'TV: a lista inteira cabe na tela'); await p.screenshot({ path: 'telas/idiomas-tv.png' })
  await p.goBack(); await p.waitForTimeout(400); vale(await p.evaluate(() => document.querySelector('#linguas').hidden) && p.url() === CASA, 'TV: Voltar fecha a lista e fica na página'); vale((await foco(p))?.id === 'lingua', 'TV: e o foco volta ao botão do globo')
  await aperta('Enter'); let fora = 0; const passos = new Set(); for (const k of ['Down', 'Down', 'Down', 'Down', 'Down', 'Down', 'Up', 'Right', 'Right', 'Up', 'Left', 'Up', 'Right', 'Right', 'Right']) { await aperta('Arrow' + k); const x = await foco(p); if (!x?.lista) fora++; passos.add(x?.texto) } vale(!fora && passos.size > 7, `TV: as setas andam pela lista e não saem dela (${[...passos].join(', ')})`)
  await p.focus('#linguas a[data-l=ar]'); await p.keyboard.press('Enter'); await p.waitForTimeout(1200)
  vale(p.url() === CASA + 'ar/' && await p.evaluate(() => document.documentElement.dir === 'rtl'), `TV: escolher o árabe leva à página dele (${p.url()})`); vale((await foco(p))?.aceite, 'TV: lá, o foco começa na caixinha do aceite')
  await p.goto(CASA); await p.waitForTimeout(900); vale(p.url() === CASA + 'ar/', 'a escolha fica guardada para a próxima visita')
  await p.focus('#lingua'); await p.keyboard.press('Enter'); await p.waitForTimeout(300); await p.focus('#linguas a[data-l="pt-BR"]'); await p.keyboard.press('Enter'); await p.waitForTimeout(1200)
  vale(p.url().startsWith(CASA + '?l=pt-BR') && await p.evaluate(() => document.documentElement.lang === 'pt-BR'), `e o português também pode ser escolhido de volta (${p.url()})`); await c.close()
}

// 3. Quem chega ao endereço principal vai para o próprio idioma.
for (const [locale, vai] of [['pt-BR', ''], ['pt-PT', 'pt-pt/'], ['en-AU', 'en/'], ['en-GB', 'en-gb/'], ['es-CO', 'es/'], ['es-MX', 'es-mx/'], ['es-AR', 'es-ar/'], ['fr-BE', 'fr/'], ['fr-CA', 'fr-ca/'], ['de-AT', 'de/'], ['zh-TW', 'zh/'], ['ja-JP', 'ja/'], ['ar-EG', 'ar/'], ['hi-IN', 'hi/'], ['id-ID', 'id/'], ['sv-SE', 'en/']]) {
  const { p, c } = await pagina(PC, { width: 960, height: 540 }, {}, '?tv', locale); const u = new URL(p.url()); vale(u.href.startsWith(CASA + vai) && u.pathname === RAIZ + vai && await p.evaluate(() => document.documentElement.classList.contains('natv')), `${locale} chega a ${vai || 'português'} (${u})`); await c.close()
}
{
  const { p, c } = await pagina(CEL, { width: 412, height: 915 }, { hasTouch: true, isMobile: true }, 'ponte.html#192.168.0.10:8765/abcdefgh1234', 'tr-TR'); vale(p.url() === CASA + 'tr/ponte.html#192.168.0.10:8765/abcdefgh1234' && await p.evaluate(() => document.querySelector('#conectar').href.startsWith('intent://tv/192.168.0.10:8765/')), `o código da TV chega ao FG Ponte no idioma do celular (${p.url()})`); await c.close()
  const r = await pagina('Mozilla/5.0 (compatible; Googlebot/2.1; +http://www.google.com/bot.html)', { width: 1280, height: 800 }, {}, '', 'en-US'); vale(r.p.url() === CASA, 'os buscadores leem a página principal em português'); await r.c.close()
}

// 4. Cada idioma, em cada tela.
const sinais = /(^|[\s"“(])(você|não|aplicativo|aplicativos|baixe|celular vira|tela inicial)(?=[\s,.:;?!])/i
const fila = [...tags]; await Promise.all([1, 2, 3, 4].map(async () => { for (let t; t = fila.shift();) {
  const dele = IDIOMAS[t] ? IDIOMAS[t] + '/' : '', endereco = arq => dele + arq + (dele ? '' : '?l=pt-BR'), quadro = DISTINTOS.includes(t)
  for (const [nome, w, h, dpr] of TV) {
    const { p, c } = await pagina(BH, { width: w, height: h }, { deviceScaleFactor: dpr }, endereco('')); const f = await foco(p)
    const m = await p.evaluate(() => ({ botao: Math.round(document.querySelector('#baixar').getBoundingClientRect().bottom), fim: Math.round(document.querySelector('.aqui .passos').getBoundingClientRect().bottom), letra: Math.round(parseFloat(getComputedStyle(document.querySelector('.aqui li')).fontSize)), encolheu: getComputedStyle(document.documentElement).getPropertyValue('--letra').slice(0, 4) }))
    vale(f?.aceite && f.dentro && m.fim <= h && m.botao <= h, `${t}, ${nome}: a caixinha, o botão e os três passos na primeira tela (${JSON.stringify(m)})`); const d = await defeitos(p); vale(!d.length, `${t}, ${nome}: tudo cabe ${d.slice(0, 6).join(' | ')}`)
    if (quadro && nome === 'tv-1080') await p.screenshot({ path: `telas/${t}-tv.png` }); if (p.erros.length) vale(false, `${t}: erro ${p.erros.join('; ')}`); await c.close()
  }
  for (const [nome, ua, w, h, extra] of [['pc', PC, 1440, 900, {}], ['celular', CEL, 412, 915, { hasTouch: true, isMobile: true, deviceScaleFactor: 2 }]]) for (const arq of ['', 'ponte.html', 'privacidade.html', 'termo.html']) {
    const { p, c } = await pagina(ua, { width: w, height: h }, extra, endereco(arq)); const onde = `${t}, ${nome}, ${arq || 'página principal'}`, d = await defeitos(p); vale(!d.length, `${onde}: tudo cabe ${d.slice(0, 6).join(' | ')}`)
    vale(await p.evaluate(l => document.documentElement.lang === l, t), `${onde}: no idioma certo`)
    if (!t.startsWith('pt')) { const x = await p.evaluate(() => document.body.innerText), s = sinais.exec(x); vale(!s, `${onde}: nada ficou em português ${s ? x.slice(Math.max(0, s.index - 40), s.index + 40) : ''}`) }
    vale(await p.evaluate(() => !!document.querySelector('footer a[href="termo.html"]')) === (arq !== 'termo.html'), `${onde}: o termo no rodapé`)
    if (arq === 'termo.html') vale(await p.evaluate(pt => document.querySelectorAll('.termo li').length === 9 && !!document.querySelector('[data-traducao]') !== pt, t === 'pt-BR'), `${onde}: os nove itens, e só as traduções dizem qual texto vale`)
    if (!arq) {
      vale(await p.evaluate(() => { const c = [...document.querySelectorAll('.abre .ciente, #instalar .ciente')]; return c.length === 2 && c.every(e => e.offsetHeight > 60 && e.querySelector('a[href="termo.html"]') && e.querySelector('[data-aceite]').offsetHeight >= 44) }), `${onde}: a frase e o aceite junto do botão e em Como instalar`)
      vale(await p.evaluate(() => getComputedStyle(document.querySelector('.aqui')).display === 'none' && document.querySelector('.abre').offsetHeight > 200), `${onde}: a página de sempre`)
      if (quadro) await p.screenshot({ path: `telas/${t}-${nome}.png` })
      if (nome === 'pc' && INTEIRAS.has(t)) {
        await p.evaluate(async () => { const vai = y => scrollTo({ top: y, behavior: 'instant' }); for (let y = 0; y < document.body.scrollHeight; y += 600) { vai(y); await new Promise(r => setTimeout(r, 90)) } await Promise.all([...document.images].map(i => i.decode().catch(() => { }))); vai(0) }); await p.waitForTimeout(500)
        const total = await p.evaluate(() => document.body.scrollHeight); for (let y = 0, i = 1; y < total; y += 1440, i++) await p.screenshot({ path: `telas/${t}-inteira-${i}.png`, fullPage: true, clip: { x: 0, y, width: 1440, height: Math.min(1440, total - y) } })
      }
      if (nome === 'celular' && t === 'ar') { await p.click('#lingua'); await p.waitForTimeout(400); await p.screenshot({ path: 'telas/idiomas-celular.png' }) }
    } else if (INTEIRAS.has(t) && nome === 'celular') await p.screenshot({ path: `telas/${t}-${arq.split('.')[0]}.png` })
    if (p.erros.length) vale(false, `${onde}: erro ${p.erros.join('; ')}`); await c.close()
  }
  { const { p, c } = await pagina(PC, { width: 1440, height: 900 }, {}, endereco('')), v = await p.evaluate(() => [...document.querySelectorAll('[data-versao]')].map(e => !e.hidden && e.textContent)); vale(v.length === 2 && v.every(x => x && x.includes(NOVA) && !x.includes('{')), `${t}: a versão junto do botão (${v.join(' e ')})`); await c.close() }
  const u = fs.readFileSync(`saida/${dele}index.html`, 'utf8'); vale(/class="sub">([^<]*)/.exec(u)[1].includes(String(linguas)), `${t}: o número de idiomas é ${linguas}`)
} }))
// 5. O aceite no computador e no celular: cada endereço de baixar fica preso até "Li e aceito", e depois baixa o mesmo arquivo de antes.
for (const [nome, ua, w, h, extra] of [['pc', PC, 1440, 900, {}], ['celular', CEL, 412, 915, { hasTouch: true, isMobile: true, deviceScaleFactor: 2 }]]) {
  const { p, c, pedidos } = await pagina(ua, { width: w, height: h }, extra), // O botão preso não conta como "habilitado" para o Playwright: o toque vai mesmo assim, no meio dele e com ele no meio da tela.
    toca = async l => { await l.evaluate(e => e.scrollIntoView({ block: 'center', behavior: 'instant' })); await p.waitForTimeout(120); return extra.hasTouch ? l.tap({ force: true }) : l.click({ force: true }) }
  const apks = await p.evaluate(() => { document.querySelectorAll('[role=tabpanel]').forEach(e => e.hidden = false); return [...document.querySelectorAll('a[href$=".apk"]')].map((a, i) => { a.dataset.n = i; return [i, a.href.split('/').pop(), !!a.offsetParent] }).filter(x => x[2]) }); vale(apks.length === 5 && apks.filter(x => x[1] === 'FG-Launcher-Leve.apk').length === 1, `${nome}: cinco endereços de baixar à vista (${apks.map(x => x[1]).join(', ')})`)
  for (const [n] of apks) { await toca(p.locator(`a[data-n="${n}"]`)); await p.waitForTimeout(900); const x = await p.evaluate(() => { const e = document.activeElement, r = e.getBoundingClientRect(); return e.matches('[data-aceite]') && r.top >= 0 && r.bottom <= innerHeight }); vale(x && !baixou(pedidos), `${nome}: antes do aceite, o endereço ${n} leva à caixinha e não baixa`) }
  await p.evaluate(() => document.querySelector('#instalar').scrollIntoView({ behavior: 'instant' })); await p.waitForTimeout(500); await p.screenshot({ path: `telas/aceite-${nome}-instalar.png` })
  await p.evaluate(() => scrollTo({ top: 0, behavior: 'instant' })); await toca(p.locator('.abre [data-aceite]')); await p.waitForTimeout(500); await p.screenshot({ path: `telas/aceite-${nome}-marcado.png` })
  vale(await p.evaluate(() => [...document.querySelectorAll('[data-aceite]')].every(e => e.getAttribute('aria-checked') === 'true')), `${nome}: uma marca vale para as três caixinhas`)
  for (const [n, arq] of apks) { const antes = pedidos.length, b = p.waitForEvent('download', { timeout: 8000 }).catch(() => null); await toca(p.locator(`a[data-n="${n}"]`)); vale(!!await b && baixou(pedidos.slice(antes)) === arq, `${nome}: aceito, o endereço ${n} baixa ${arq}`) }
  await p.reload(); await p.waitForTimeout(700); vale(await p.evaluate(() => !document.querySelector('a[aria-disabled]')), `${nome}: recarregar a página não pede de novo`)
  await toca(p.locator('.abre [data-aceite]')); vale(await p.evaluate(() => document.querySelectorAll('a[aria-disabled=true]').length === 7), `${nome}: desmarcar prende de novo`); vale(!p.erros.length, `${nome}: sem erro na página ${p.erros.join('; ')}`); await c.close()
  const s = await pagina(ua, { width: w, height: h }, { ...extra, javaScriptEnabled: false }); vale(await s.p.locator('.abre [data-aceite]').isHidden() && await s.p.locator('.abre .ciente p').isVisible() && await s.p.locator('.abre a[href$="FG-Launcher.apk"]').getAttribute('aria-disabled') === null, `${nome}: num navegador sem código, a frase fica e o botão funciona`); await s.c.close()
}

// O que a página diz tem de ser verdade.
const pt = fs.readFileSync('saida/index.html', 'utf8'); vale(!/earthporn/i.test(pt), 'sem a palavra que saiu'); vale(!/colaborador|contribu/i.test(pt), 'sem convite a colaboradores')
console.log(ruins ? `${ruins} ERROS` : 'TUDO CERTO'); await b.close(); casa.close(); process.exit(ruins ? 1 : 0)
