"""Monta app/src/main/assets/aereos.json: só endereços e nomes dos vídeos aéreos, nenhum vídeo. Uso: aereos.py PASTA"""
import json, sys, os
R = sys.argv[1]
PT = {'China':'China','Yosemite':'Yosemite','San Francisco':'São Francisco','Iceland':'Islândia','Los Angeles':'Los Angeles','Hawaii':'Havaí','Grand Canyon':'Grand Canyon','Dubai':'Dubai','Patagonia':'Patagônia','Hong Kong':'Hong Kong','New York':'Nova York','London':'Londres','Scotland':'Escócia','Greenland':'Groenlândia','Palau Jellies':'Águas-vivas de Palau','Caribbean':'Caribe','Liwa':'Liwa, Emirados Árabes','Tahiti Waves':'Ondas do Taiti','Alaskan Jellies':'Águas-vivas do Alasca','California Wildflowers':'Flores silvestres da Califórnia','Korea and Japan Night':'Coreia e Japão à noite','Antarctica':'Antártida','California to Vegas':'Da Califórnia a Las Vegas','Africa and the Middle East':'África e Oriente Médio','Nile Delta':'Delta do Nilo','Caribbean Day':'Caribe de dia','West Africa to the Alps':'Da África Ocidental aos Alpes','Atlantic Ocean to Spain and France':'Do Atlântico à Espanha e à França','North America Aurora':'Aurora na América do Norte','Southern California to Baja':'Do sul da Califórnia à Baja','New Zealand':'Nova Zelândia','Ireland to Asia':'Da Irlanda à Ásia','Australia':'Austrália','South Africa to North Asia':'Da África do Sul ao norte da Ásia','Africa Night':'África à noite','New York Night':'Nova York à noite','Sahara and Italy':'Saara e Itália','Italy to Asia':'Da Itália à Ásia','Iran and Afghanistan':'Irã e Afeganistão','California Dolphins':'Golfinhos da Califórnia','Barracuda':'Barracudas','Gray Reef Sharks':'Tubarões-cinzentos-de-recife','Jacks':'Xaréus','Sea Stars':'Estrelas-do-mar','Cownose Rays':'Raias','Kelp':'Floresta de algas','Bumpheads':'Peixes-papagaio','Red Sea Coral':'Corais do Mar Vermelho','Seals':'Focas','Costa Rica Dolphins':'Golfinhos da Costa Rica','Humpback Whale':'Baleia-jubarte','California Kelp Forest':'Algas da Califórnia','Palau Coral':'Corais de Palau','Redwoods':'Sequoias','France':'França','Norway':'Noruega','Reunion Island':'Ilha da Reunião','Florida':'Flórida'}
def load(n): return json.load(open(os.path.join(R, n + '.json')))
def build(n, strings=False):
    out = []; s = load(n + '_strings') if strings else {}
    for a in load(n)['assets']:
        name = a.get('accessibilityLabel', ''); poi = (a.get('pointsOfInterest') or {}).get('0')
        en = s.get(poi, '') if strings else name
        x = {'i': a['id'][:8] if n == 'tvos27' else a['id'], 'n': en or name}
        pt = PT.get(name)
        if pt and not strings and pt != name: x['p'] = pt
        sc = a.get('scene', ''); x['s'] = sc[:1]
        if a.get('timeOfDay') in ('night', 'sunset', 'evening'): x['e'] = 1
        for k, j in (('4', 'url-4K-SDR'), ('2', 'url-1080-SDR'), ('h', 'url-1080-H264')):
            if a.get(j): x[k] = a[j].replace('https://sylvan.apple.com/', '~').replace('https://github.com/', '^')
        out.append(x)
    return out
d = {'apple': build('tvos27'), 'jetson': build('comm1', True), 'fourcade': build('comm2', True)}
json.dump(d, open('app/src/main/assets/aereos.json', 'w'), ensure_ascii=False, separators=(',', ':'))
print({k: len(v) for k, v in d.items()}, {x['s'] for v in d.values() for x in v}); print(d['apple'][3]); print(d['jetson'][1]); print(sorted({x['n'] for x in d['apple'] if 'p' not in x})[:60])
