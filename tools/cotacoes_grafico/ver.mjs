// Abre os componentes gratuitos do TradingView numa tela de 1080p e guarda o que aparece, quanto pesa e quanto demora. Não faz parte do aplicativo.
import { chromium } from 'playwright-core'
import { mkdirSync } from 'fs'
mkdirSync('telas', { recursive: true })
const b = await chromium.launch({ channel: 'chrome' })
const peca = (nome, c) => `<!doctype html><meta name=viewport content="width=device-width"><style>html,body{margin:0;height:100%;background:#17110d}.tradingview-widget-container{height:100%}</style><div class="tradingview-widget-container"><div class="tradingview-widget-container__widget" style="height:calc(100% - 32px)"></div><div class="tradingview-widget-copyright"><a href="https://br.tradingview.com/" rel="noopener nofollow" target="_blank">TradingView</a></div><script type="text/javascript" src="https://s3.tradingview.com/external-embedding/embed-widget-${nome}.js" async>${JSON.stringify(c)}</script></div>`
const base = { colorTheme: 'dark', isTransparent: true, locale: 'br', width: '100%', height: '100%' }
const simbolos = ['BMFBOVESPA:PETR4', 'BMFBOVESPA:IBOV', 'BMFBOVESPA:HGLG11', 'BMFBOVESPA:BOVA11', 'BMFBOVESPA:AAPL34', 'BMFBOVESPA:WIN1!', 'BMFBOVESPA:WDO1!', 'BMFBOVESPA:BGI1!', 'BMFBOVESPA:ICF1!', 'BMFBOVESPA:DI1F2029', 'NASDAQ:AAPL', 'SP:SPX', 'TVC:GOLD', 'TVC:USOIL', 'TVC:US10Y', 'CBOT:ZS1!', 'FX_IDC:USDBRL', 'BITSTAMP:BTCUSD', 'BINANCE:BTCBRL', 'EURONEXT:MC', 'LSE:VOD', 'TSE:7203', 'HKEX:700', 'INDEX:DXY', 'BMFBOVESPA:IFIX']
const mais = ['FOREXCOM:SPXUSD', 'CAPITALCOM:US500', 'VANTAGE:SP500', 'NASDAQ:NDX', 'NASDAQ:IXIC', 'DJ:DJI', 'TVC:DJI', 'AMEX:SPY', 'NYSE:BRK.B', 'NYSE:VALE', 'XETR:DAX', 'TVC:UKX', 'TVC:NI225', 'INDEX:NKY', 'HSI:HSI', 'TVC:HSI', 'EURONEXT:PX1', 'TVC:CAC40', 'TVC:VIX', 'CAPITALCOM:VIX', 'TVC:SILVER', 'TVC:UKOIL', 'CAPITALCOM:SOYBEAN', 'CAPITALCOM:COFFEE', 'CAPITALCOM:CORN', 'CAPITALCOM:NATURALGAS', 'BMFBOVESPA:CCM1!', 'BMFBOVESPA:SJC1!', 'BMFBOVESPA:IND1!', 'BMFBOVESPA:DOL1!', 'BMFBOVESPA:DI1F2031', 'BMFBOVESPA:PETRA420', 'BMFBOVESPA:SMLL', 'BMFBOVESPA:IDIV', 'BMFBOVESPA:IBXL', 'BMFBOVESPA:KDIF11', 'BMFBOVESPA:FIXA11', 'TVC:US02Y', 'TVC:BR10Y', 'ECONOMICS:BRINTR', 'SIX:NESN', 'XETR:SAP', 'MIL:RACE', 'BME:SAN', 'TSX:SHOP', 'KRX:005930', 'NSE:RELIANCE', 'NYSE:TSM', 'BYMA:GGAL', 'BMV:WALMEX', 'CME_MINI:ES1!', 'COMEX:GC1!', 'NYMEX:CL1!', 'BITSTAMP:XRPUSD', 'BINANCE:XRPBRL', 'CRYPTOCAP:TOTAL', 'CRYPTOCAP:BTC.D', 'FX:EURUSD', 'FX_IDC:EURBRL', 'BMFBOVESPA:XPBR31', 'TRADEGATE:SAP', 'GETTEX:NVD']
const provas = {
  'cotacoes-mais': ['market-quotes', { ...base, symbolsGroups: [{ name: 'Prova', symbols: mais.map(name => ({ name })) }] }],
  'grafico-limpo': ['advanced-chart', { ...base, autosize: true, symbol: 'BMFBOVESPA:PETR4', interval: '15', timezone: 'America/Sao_Paulo', theme: 'dark', style: '1', hide_side_toolbar: true, hide_top_toolbar: true, hide_legend: false, withdateranges: false, allow_symbol_change: false, save_image: false, backgroundColor: '#17110D', gridColor: 'rgba(255,255,255,0.05)' }],
  'grafico-petr4': ['advanced-chart', { ...base, autosize: true, symbol: 'BMFBOVESPA:PETR4', interval: 'D', timezone: 'America/Sao_Paulo', theme: 'dark', style: '1', hide_side_toolbar: true, allow_symbol_change: false, studies: ['STD;SMA'] }],
  'visao-petr4': ['symbol-overview', { ...base, autosize: true, symbols: [['PETR4', 'BMFBOVESPA:PETR4|1D']], chartOnly: false }],
  'mini-ibov': ['mini-symbol-overview', { ...base, symbol: 'BMFBOVESPA:IBOV', dateRange: '1D' }],
  'info-hglg': ['symbol-info', { ...base, symbol: 'BMFBOVESPA:HGLG11' }],
  'cotacoes': ['market-quotes', { ...base, showSymbolLogo: true, symbolsGroups: [{ name: 'Prova', symbols: simbolos.map(name => ({ name })) }] }],
  'mapa-brasil': ['stock-heatmap', { ...base, dataSource: 'IBOV', blockSize: 'market_cap_basic', blockColor: 'change', grouping: 'sector', symbolUrl: '' }],
  'balanco-petr4': ['financials', { ...base, symbol: 'BMFBOVESPA:PETR4', displayMode: 'regular', largeChartUrl: '' }],
  'tecnica-petr4': ['technical-analysis', { ...base, symbol: 'BMFBOVESPA:PETR4', interval: '1D', showIntervalTabs: true }],
  'agenda': ['events', { ...base, importanceFilter: '0,1', countryFilter: 'br,us' }],
  'triagem-brasil': ['screener', { ...base, market: 'brazil', defaultColumn: 'overview', defaultScreen: 'most_capitalized' }],
}
const so = process.argv[2] ? process.argv[2].split(',') : null; for (const [nome, [w, c]] of Object.entries(provas)) { if (so?.length && !so.includes(nome)) continue
  const p = await b.newPage({ viewport: { width: 1600, height: 860 } }); let bytes = 0, n = 0; const hosts = new Set(), erros = []
  p.on('response', async r => { n++; hosts.add(new URL(r.url()).host); try { bytes += (await r.body()).length } catch { } })
  p.on('requestfailed', r => erros.push(r.url().slice(0, 100)))
  const t = Date.now(); await p.route('https://maisumfernando.github.io/prova', r => r.fulfill({ contentType: 'text/html', body: peca(w, c) }))
  try { await p.goto('https://maisumfernando.github.io/prova', { waitUntil: 'load', timeout: 40000 }); await p.waitForTimeout(9000) } catch (e) { console.log('   ', String(e).slice(0, 200)) }
  const biscoitos = (await p.context().cookies()).map(x => x.domain + ' ' + x.name)
  console.log(`\n### ${nome}: ${Date.now() - t} ms, ${n} pedidos, ${(bytes / 1e6).toFixed(2)} MB, sites ${[...hosts].join(' ')}, biscoitos ${biscoitos}, falhas ${erros.slice(0, 4)}`)
  for (const f of p.frames()) { try { const s = (await f.locator('body').innerText({ timeout: 2000 })).replace(/\s+/g, ' '); if (s) console.log('    texto:', s.slice(0, 6000)) } catch { } }
  await p.screenshot({ path: `telas/${nome}.png` }); await p.close()
}
await b.close()
