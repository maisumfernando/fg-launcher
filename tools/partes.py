"""Diz ao GitHub quais partes dos testes rodar. Cada parte vai para um aparelho emulado só dela."""
import json, os, re
N = "com.fglauncher.app.NovidadesTest"
def n(*names): return ",".join(f"{N}#{x}" for x in names)
NOVO = {
    "casa": (n("n01_inicio_e_botao_home"), ""),
    "relogio": (n("n02_relogio"), ""),
    "permissoes": (n("n03_permissoes"), ""),
    "texto": (n("n04_digitar_no_launcher", "n05_digitar_e_colar_em_outro_aplicativo"), ""),
    "cameras": (n("n06_cameras"), "1"),
    "ferramentas": (n("n07_ferramentas", "n10_enderecos_escondidos"), ""),
    "vidro": (n("n08_vidro_liso_e_foto"), ""), "vidroxadrez": (n("n08_vidro_xadrez"), ""), "vidrocores": (n("n08_vidro_cores_e_listras"), ""), "vidrofabrica": (n("n23_de_fabrica_se_le"), "", 31),
    "realceescuro": (n("n22_realce_no_escuro", "n22_realce_no_escuro_sobre_preto"), ""), "realceclaro": (n("n22_realce_no_claro", "n22_realce_no_claro_sobre_preto"), ""), "realcetelasescuro": (n("n22_realce_telas_no_escuro", "n22_realce_telas_no_escuro_com_vidro"), ""), "realcetelasclaro": (n("n22_realce_telas_no_claro", "n22_realce_telas_no_claro_com_vidro"), ""), "realcetroca": (n("n22_realce_sem_piscar"), ""),
    "fundos": (n("n09_fundos_e_temas"), "1"), "musica": (n("n11_musica"), "1"),
    "ponte": (n("n13_copia_do_celular"), ""),
    "jogos": (n("n12_jogos"), ""), "quatrok": (n("n15_quatro_k"), ""),
    "ponteiro": (n("n14_ponteiro"), ""), "idiomas": (n("n16_idiomas"), ""), "pe": (n("n17_botoes_do_pe"), ""), "original": (n("n21_tela_original"), ""), "sobre": (n("n20_janela_sobre_janela"), ""), "becosa": (n("n19_becos_a"), ""), "becosb": (n("n19_becos_b"), ""), "becosc": (n("n19_becos_c"), ""),
}
# O modo desktop, da 1.3. O Android 12 é o da TCL C6K, que entrega ao aplicativo uma tela de 4K.
D = "com.fglauncher.app.SondaDesktopTest"
MESA = {
    # A sondagem não aprova nem reprova: só anota o que o Android responde. No 14, as páginas (s01) e a visita a trinta sites de fora (s03) derrubam o
    # emulador ou os serviços do Google nele, e por isso saíram da rodada. Para repetir, peça "com.fglauncher.app.SondaDesktopTest#s01_paginas".
    "sondamouse": (f"{D}#s02_mouse", ""),
    "sonda12": (f"{D}#s01_paginas,{D}#s02_mouse,{D}#s04_janelas_livres", "", 31),
    "sonda4k": (f"{D}#s01_paginas", "", 31, "tv_4k"),
}
M = "com.fglauncher.app.MesaTelasTest"
def m(*names): return ",".join(f"{M}#{x}" for x in names)
MESA.update({
    # A TV emulada com Android 14 cai sozinha com as janelas da mesa (é o emulador, e não o launcher): o 12 aguenta, e o
    # navegador novo é conferido no outro aparelho.
    "mesa": (m("m01_primeira_vez", "m02_janelas", "m11_volta"), "", 31),
    "mesaapps": (m("m03_aplicativos", "m04_personalizar", "m13_em_uso"), "", 31),
    "mesaidiomas": (m("m14_idiomas"), "", 31), "mesaenxuta": (m("m16_enxuta"), "", 31),
    "mesatexto": (m("m05_escrever", "m07_teclado_e_mouse_usb", "m08_trackpad"), "", 31),
    "mesaweb": (m("m06_navegador"), "", 31), "mesaweb14": (m("m06_navegador"), ""),
    "mesalinks": (m("m12_servicos"), "", 31), "mesalinks14": (m("m12_servicos"), ""),
    "mesausb": (m("m09_pendrive"), "", 31),
    # A TV do Fernando: Android 12, com a tela entregue em 4K.
    "mesa4k": (m("m01_primeira_vez", "m02_janelas", "m10_leveza"), "", 31, "tv_4k"),
    # A TV fraca: o Android mais antigo que o launcher aceita, dois núcleos e 1 GB de memória.
    # Os vídeos aéreos, que na TV do Fernando travaram tudo na primeira vez.
    "aereos": ("com.fglauncher.app.AereosTest", "", 31), "videosetas": ("com.fglauncher.app.AereosTest#b04_setas_trocam_o_video,com.fglauncher.app.AereosTest#b05_setas_na_protecao_da_tv", "", 31), "videosetas14": ("com.fglauncher.app.AereosTest#b04_setas_trocam_o_video,com.fglauncher.app.AereosTest#b05_setas_na_protecao_da_tv", ""), "aereos4k": ("com.fglauncher.app.AereosTest", "", 31, "tv_4k"),
    "abrir": (m("m15_aberturas"), "", 31), "abrirfraca": (m("m15_aberturas"), "", 26, "tv_1080p", 2, 1024),
    "mesafraca": (m("m10_leveza", "m01_primeira_vez", "m02_janelas", "m05_escrever"), "", 26, "tv_1080p", 2, 1024),
})
# Os botões do controle, da 1.4. O controle de mentira só existe do Android 12 em diante; na TV antiga vão as telas.
B = "com.fglauncher.app.BotoesTelasTest"
def b(*names): return ",".join(f"{B}#{x}" for x in names)
BOTOES = {
    "botoes": (b("b01_quatro_toques", "b02_painel_de_cinco", "b03_tela_preta_e_de_fabrica"), "", 31),
    "botoestroca": (b("b04_botao_que_a_tv_reserva", "b05_botao_que_chega_e_abre"), "", 31),
    "botoesajuste": (b("b06_ligar_o_assistente", "b07_criar_um_botao", "b08_criar_um_painel", "b09_paginas", "b10_tv_engasgada"), "", 31),
    "botoes14": (b("b01_quatro_toques", "b02_painel_de_cinco", "b03_tela_preta_e_de_fabrica", "b04_botao_que_a_tv_reserva", "b05_botao_que_chega_e_abre"), ""),
    "botoesajuste14": (b("b06_ligar_o_assistente", "b07_criar_um_botao", "b08_criar_um_painel", "b09_paginas", "b10_tv_engasgada"), ""),
    "botoesidiomas": (b("b11_idiomas"), "", 31), "botoes4k": (b("b02_painel_de_cinco", "b07_criar_um_botao", "b09_paginas"), "", 31, "tv_4k"),
    "botoesfrio": (b("b12_painel_frio"), "", 31), "botoesensaiado": (b("b12_painel_ensaiado"), "", 31), "rapidofrio": (b("b12_rapido_frio"), "", 31), "rapidoensaiado": (b("b12_rapido_ensaiado"), "", 31),
    "botoesfraca": (b("b06_ligar_o_assistente", "b09_paginas"), "", 26, "tv_1080p", 2, 1024),
}
# As câmeras na tela inicial, da 1.4: em fileiras, ao vivo, com defeito e o peso delas em cada tipo de TV.
C = "com.fglauncher.app.CamerasTelasTest"
def c(*names): return ",".join(f"{C}#{x}" for x in names)
CAMERAS = {
    "camfavoritas": (c("c01_favoritos", "c02_cadastro"), "1", 31), "camprevia": (c("c03_previa", "c05_lentes"), "1", 31),
    "camproblemas": (c("c04_problemas"), "1", 31), "camfoco": (c("c10_foco_volta"), "1", 31), "campeso": (c("c06_peso_leveza", "c09_engasgada_leveza"), "1", 31), "camidiomas": (c("c07_idiomas"), "1", 31), "cambusca": (c("c14_busca"), "1", 31), "campassa": (c("c11_passagem"), "1", 31), "campassa14": (c("c11_passagem"), "1"), "camteimosas": (c("c12_passagem_teimosas", "c13_congelada"), "1", 31), "camtorta": (c("c15_fora_do_padrao"), "1", 31), "camtorta11": (c("c15_fora_do_padrao"), "1", 30), "camtorta14": (c("c15_fora_do_padrao"), "1"),
    "cam14": (c("c03_previa", "c05_lentes"), "1"), "cam4k": (c("c08_no_palco", "c06_peso_leveza"), "1", 31, "tv_4k"),
    "camfraca": (c("c06_peso_leveza", "c09_engasgada_leveza"), "1", 26, "tv_1080p", 2, 1024),
    # O guia de câmera, da 1.8: a marca primeiro e um passo por tela.
    "camguia": (c("c16_guia", "c17_guia_tropecos"), "1", 31), "camguia14": (c("c16_guia", "c17_guia_tropecos"), "1"), "camguiafraca": (c("c16_guia", "c17_guia_tropecos"), "1", 26, "tv_1080p", 2, 1024),
}
# Papéis de parede com a internet de verdade, os atalhos um por um e as entradas da TV, da 1.4.
W = "com.fglauncher.app.PapeisTelasTest"
def w(*names): return ",".join(f"{W}#{x}" for x in names)
PAPEIS = {
    "acervos": (w("w01_todos_os_acervos"), "", 31), "papeis": (w("w02_galeria_com_o_controle", "w03_quando_a_rede_falha"), "", 31), "papeis14": (w("w02_galeria_com_o_controle", "w03_quando_a_rede_falha"), ""),
    "atalhos": (w("w04_atalhos_de_fabrica", "w06_protecao_de_tela", "w07_entradas"), "", 31), "atalhos14": (w("w04_atalhos_de_fabrica", "w06_protecao_de_tela", "w07_entradas"), ""),
    "painelcasa": (w("w09_painel_de_fabrica", "w09_painel_os_outros"), "", 31), "painelresto": (w("w09_painel_o_resto"), "", 31), "painelcasa14": (w("w09_painel_de_fabrica", "w09_painel_os_outros"), ""), "painelresto14": (w("w09_painel_o_resto"), ""),
    "painelfora": (w("w10_por_cima_de_fabrica", "w10_por_cima_lugares", "w10_por_cima_resto"), "", 31), "painelfora14": (w("w10_por_cima_de_fabrica", "w10_por_cima_lugares", "w10_por_cima_resto"), ""),
    "painelfraca": (w("w09_painel_de_fabrica", "w10_por_cima_de_fabrica"), "", 26, "tv_1080p", 2, 1024),
    "instalar": (w("w08_instalar_um_arquivo"), "", 31), "instalar14": (w("w08_instalar_um_arquivo"), ""),
    "atalhosoutros": (w("w05_os_outros_atalhos"), "", 31), "atalhosfraca": (w("w04_atalhos_de_fabrica", "w06_protecao_de_tela"), "", 26, "tv_1080p", 2, 1024),
}
# O que mudou na 1.5: as setas, o Mover, o painel rápido em blocos e as ferramentas na tela inicial.
X = "com.fglauncher.app.MelhoriasTelasTest"
def x(*names): return ",".join(f"{X}#{y}" for y in names)
MELHORIAS = {
    "setas": (x("x01_papeis_com_as_setas", "x02_teclado"), "", 31), "mover": (x("x03_mover"), "", 31), "arrumar": (x("x04_painel_arrumar"), "", 31), "painelcheio": (x("x05_painel_cheio"), "", 31),
    "caixa": (x("x06_ferramentas"), "", 31), "emcasa": (x("x07_ferramentas_em_casa"), "", 31), "jogosnovos": (x("x08_jogos"), "", 31), "recomecar": (x("x10_recomecar"), "", 31), "duasfileiras": (x("x11_atalhos_em_duas_fileiras"), "", 31), "capas": (x("x12_trocar_a_capa"), "", 31), "capas14": (x("x12_trocar_a_capa"), ""), "fabricante": (x("x14_imagem_e_som_do_fabricante"), "", 31), "fabricante14": (x("x14_imagem_e_som_do_fabricante"), ""), "listatarde": (x("x13_a_lista_chega_depois"), "", 31), "listatarde14": (x("x13_a_lista_chega_depois"), ""), "capasfraca": (x("x12_trocar_a_capa"), "", 26, "tv_1080p", 2, 1024), "melhoriasidiomas": (x("x09_idiomas"), "", 31),
}
# A 1.5.1: os avisos, os acervos que não respondem e a medida da fluidez.
V = "com.fglauncher.app.AvisosTelasTest"
MELHORIAS.update({
    "avisos": (f"{V}#a01_avisos,{V}#a02_ajustes_dos_avisos", "", 31), "avisos14": (f"{V}#a01_avisos,{V}#a02_ajustes_dos_avisos", ""),
    "votados": (f"{V}#a03_mais_votados_sem_o_wallhaven", "", 31), "semresposta": (f"{V}#a04_nenhum_acervo_prende_a_tela", "", 31),
    "medidor": (f"{V}#a05_medir_a_fluidez", "", 31), "medidor4k": (f"{V}#a05_medir_a_fluidez", "", 31, "tv_4k"),
    "parou": (f"{V}#a06_a_tv_desliga_o_assistente", "", 31), "parou14": (f"{V}#a06_a_tv_desliga_o_assistente", ""), "janelas": (f"{V}#a07_janelas_que_a_tv_tirou", "", 31), "janelas14": (f"{V}#a07_janelas_que_a_tv_tirou", ""), "semmoldura": (f"{V}#a08_sem_a_moldura", "", 31),
})
# A 1.6: a TV que descansa sozinha com os vídeos aéreos ou com música.
R = "com.fglauncher.app.DescansoTest"
# Cada espera destas é de verdade, de um a dois minutos: em três aparelhos ao mesmo tempo, a rodada acaba antes.
R3 = {"a": ("d00_o_que_se_le", "d01_como_era", "d02_videos_ficam", "d03_segundo_relogio"), "b": ("d05_musica_com_o_assistente", "d08_musica_e_protecao"), "c": ("d04_por_cima_de_outro", "d06_limite", "d07_a_nossa_escolhida"), "d": ("d09_a_tv_ligou", "d05_musica_sem_o_assistente",)}
MELHORIAS.update({f"descanso{alvo}{k}": (",".join(f"{R}#{x}" for x in v), "", api) for alvo, api in (("", 31), ("14", 34), ("google", 31), ("google14", 34)) for k, v in R3.items()})
# O futebol, da 1.6, com a Wikipédia de verdade.
F = "com.fglauncher.app.FutebolTelasTest"
def fut(*names): return ",".join(f"{F}#{x}" for x in names)
MELHORIAS.update({
    "futebol": (fut("f02_a_entrada_e_as_tabelas"), "", 31), "futebolmundo": (fut("f03_europa_e_mundo", "f06_sem_internet"), "", 31), "futeboltime": (fut("f04_time_do_coracao", "f05_avisos"), "", 31), "futebol14": (fut("f04_time_do_coracao", "f05_avisos", "f02_a_entrada_e_as_tabelas"), ""),
    "futeboltodos": (fut("f01_todos_os_campeonatos"), "", 31), "futebolfraca": (fut("f01_todos_os_campeonatos", "f02_a_entrada_e_as_tabelas"), "", 26, "tv_1080p", 2, 1024), "futebol4k": (fut("f02_a_entrada_e_as_tabelas", "f04_time_do_coracao"), "", 31, "tv_4k"),
    "futebolvizinhos": (fut("f10_mexico_e_vizinhos"), "", 31), "futebolvizinhos14": (fut("f10_mexico_e_vizinhos"), ""), "futebolfora": (fut("f11_time_de_fora"), "", 31), "futebolfora14": (fut("f11_time_de_fora"), ""), "futebolcentral": (fut("f12_america_central"), "", 31), "futebolidiomas": (fut("f07_idiomas"), "", 31), "futeboltemas": (fut("f08_temas"), "", 31), "futebolvirada": (fut("f09_a_virada_do_ano"), "", 31), "futebolvirada14": (fut("f09_a_virada_do_ano"), ""),
})
# O leitor de PDF, na janela do modo desktop e na tela normal da TV.
P = "com.fglauncher.app.PdfTelasTest"
def pdf(*names): return ",".join(f"{P}#{x}" for x in names)
MESA.update({
    "pdf": (pdf("p01_na_janela", "p02_na_tela_da_tv"), "", 31), "pdfusb": (pdf("p03_do_pendrive"), "", 31),
    "pdf4k": (pdf("p02_na_tela_da_tv", "p01_na_janela", "p04_leveza"), "", 31, "tv_4k"),
    "pdffraca": (pdf("p04_leveza", "p02_na_tela_da_tv", "p01_na_janela"), "", 26, "tv_1080p", 2, 1024),
})
# As apresentações, da 1.7: HTML, PDF, PowerPoint e LibreOffice, e o celular como passador.
L = "com.fglauncher.app.SlidesTelasTest"
def sl(*names): return ",".join(f"{L}#{x}" for x in names)
SLIDES = {"a": ("s01_html_so_com_o_controle", "s02_html_de_ma_fe", "s12_html_como_os_do_canal"), "b": ("s03_powerpoint", "s04_passos_e_passagens", "s13_da_mesa"), "c": ("s05_pdf_que_nasceu_como_slides", "s06_ppt_antigo_e_arquivo_ruim", "s07_abrir_com_e_a_ferramenta"), "d": ("s08_celular_envia_e_comanda", "s09_a_pagina_do_celular_e_a_tv")}
for k, v in SLIDES.items(): MELHORIAS.update({f"slides{k}": (sl(*v), "", 31), f"slides14{k}": (sl(*v), ""), f"slidesfraca{k}": (sl(*v[:1] if k == "d" else v), "", 26, "tv_1080p", 2, 1024)})  # A página do celular precisa de um navegador de 2020 em diante, que a TV fraca não tem.
# A amostra que vem com o launcher, na TV comum, na de 4K e na fraca, e em outros idiomas.
MELHORIAS.update({"passagem": (sl("s16_primeira_passagem"), "", 31), "passagem14": (sl("s16_primeira_passagem"), ""), "passagem4k": (sl("s16_primeira_passagem"), "", 31, "tv_4k"), "passagemfraca": (sl("s16_primeira_passagem"), "", 26, "tv_1080p", 2, 1024)})
MELHORIAS.update({"amostra": (sl("s14_amostra"), "", 31), "amostra14": (sl("s14_amostra"), ""), "amostra4k": (sl("s14_amostra"), "", 31, "tv_4k"), "amostrafraca": (sl("s14_amostra"), "", 26, "tv_1080p", 2, 1024), "amostralinguas": (sl("s15_amostra_em_outros_idiomas"), "", 31)})
MELHORIAS.update({"slidestv": (sl("s17_arquivos_da_tv"), "", 31), "slidestv14": (sl("s17_arquivos_da_tv"), ""), "slidestvfraca": (sl("s17_arquivos_da_tv"), "", 26, "tv_1080p", 2, 1024), "slidesusb": (sl("s10_do_pendrive"), "", 31), "slidespeso": (sl("s11_leveza"), "", 31), "slidespeso4k": (sl("s11_leveza", "s03_powerpoint"), "", 31, "tv_4k"), "slidespesofraca": (sl("s11_leveza"), "", 26, "tv_1080p", 2, 1024)})
# O mouse de verdade, da 1.7: a velocidade, o custo de cada movimento e o botão direito.
Y = "com.fglauncher.app.MouseTelasTest"
Z = "com.fglauncher.app.PlanilhaTelasTest"
def z(*names): return ",".join(f"{Z}#{x}" for x in names)
def y(*names): return ",".join(f"{Y}#{x}" for x in names)
MESA.update({
    "mesaplanilha": (z("p01_escrever", "p02_mouse", "p06_controle"), "", 31), "mesaplanilha2": (z("p03_arquivos", "p04_grande", "p05_google_e_claro"), "", 31), "mesaplanilhafraca": (z("p01_escrever", "p04_grande", "p06_controle"), "", 26, "tv_1080p", 2, 1536),
    "mesamouse": (y("r01_velocidade", "r02_custo_do_movimento"), "", 31), "mesamouse4k": (y("r01_velocidade", "r02_custo_do_movimento"), "", 31),
    "mesadireito": (y("r03_direito_na_mesa", "r03b_direito_no_editor", "r06_direito_nas_telas"), "", 31), "mesafoco": (y("r00_foco"), "", 31), "mesadireitoweb": (y("r04_direito_na_pagina"), "", 31), "mesacaptura": (y("r05_captura"), "", 31), "mesadireitofraca": (y("r00_foco", "r02_custo_do_movimento", "r03_direito_na_mesa", "r03b_direito_no_editor", "r05_captura", "r06_direito_nas_telas"), "", 26, "tv_1080p", 2, 1024),
})
T = "com.fglauncher.app.TelasTest"
def t(*names): return ",".join(f"{T}#{x}" for x in names)
# As Cotações, da 1.9: com as respostas verdadeiras de um dia guardadas, e uma parte com as fontes de agora.
Q = "com.fglauncher.app.CotacoesTelasTest"
def cot(*names): return ",".join(f"{Q}#{x}" for x in names)
MELHORIAS.update({
    "cotacoes": (cot("q01_lista_e_pagina", "q02_as_abas"), "", 31), "cotacoesmais": (cot("q03_panorama", "q04_simular"), "", 31), "cotacoescasa": (cot("q05_em_casa", "q06_avisos_e_carteira", "q07_sem_internet"), "", 31),
    "cotacoes14": (cot("q01_lista_e_pagina", "q04_simular", "q05_em_casa", "q06_avisos_e_carteira"), ""), "cotacoesfraca": (cot("q10_leveza", "q01_lista_e_pagina", "q02_as_abas", "q07_sem_internet"), "", 26, "tv_1080p", 2, 1024),
    "cotaquedafut": (cot("q12_queda_futebol"), "", 31), "cotaquedamoeda": (cot("q13_queda_moedas"), "", 31), "cotaquedasem": (cot("q14_queda_moedas_sem"), "", 31),
    "cotacoesidiomas": (cot("q08_idiomas"), "", 31), "cotacoestemas": (cot("q09_temas", "q10_leveza"), "", 31), "cotacoesfontes": (cot("q11_fontes_de_verdade"), "", 31), "cotacoesfontes8": (cot("q11_fontes_de_verdade"), "", 26), "cotacoes4k": (cot("q01_lista_e_pagina", "q03_panorama"), "", 31, "tv_4k"),
})
TUDO = {
    "telas1": (t("t01_inicio", "t02_primeiro_uso", "t03_lugares", "t04_ajustes", "t12_idiomas"), "1"),
    "telas2": (t("t05_papel_de_parede", "t06_cameras"), "1"),
    "telas3": (t("t07_canais", "t08_arquivos_e_midia"), "1"),
    "telas4": (t("t09_assistente", "t10_temas", "t11_ponte"), "1"),
    "cine": ("com.fglauncher.app.CineTest", ""), "publicacao": ("publicacao", "", 31), "edicaoleve": ("edicaoleve", "", 31), "atualizar": ("atualizar", "", 31), "atualizar14": ("atualizar", ""), "subir": ("subir", "", 31), "subir8": ("subir", "", 26), "subir13": ("subir", "", 33), "subir14": ("subir", ""), "subircapa": ("subircapa", "", 31), "subirso14": ("subirso", ""), "subirdentro": ("subirdentro", "", 31), "subirdentro14": ("subirdentro", ""), "acorda": ("acorda", "", 31), "acorda14": ("acorda", ""), "acordatroca": ("acordatroca", "", 31), "acordatroca14": ("acordatroca", ""), "proxima": ("proxima", "", 31), "proxima14": ("proxima", ""), "aovivo": ("aovivo", "", 31), "botao": ("botao", "", 31), "botao14": ("botao", ""), "botaogoogle": ("botao", "", 31), "botaogoogle14": ("botao", "", 34), "jogo": ("jogo", "", 31), "jogo14": ("jogo", ""), "jogogoogle": ("jogo", "", 31), "jogogoogle14": ("jogo", "", 34), "jogofraca": ("jogo", "", 26, "tv_1080p", 2, 1024), "barra": ("barra", "", 31), "barra14": ("barra", ""), "fundo": ("fundo", "", 31), "fundo14": ("fundo", ""), "sete": ("com.fglauncher.app.SeteTelasTest#s01_portugues,com.fglauncher.app.SeteTelasTest#s02_alemao", "", 31), "sete2": ("com.fglauncher.app.SeteTelasTest#s03_arabe,com.fglauncher.app.SeteTelasTest#s04_outros", "", 31), "sete3": ("com.fglauncher.app.SeteTelasTest#s05_painel", "", 31), "sete14": ("com.fglauncher.app.SeteTelasTest#s01_portugues", ""), "fundo4k": ("fundo4k", "", 31, "tv_4k"), "sondavideo": ("sondavideo", "", 31), "pilula": ("pilula", "", 31), "pilula14": ("pilula", ""), "fabrica": ("fabrica", "", 31), "fabrica14": ("fabrica", ""), "fabricafraca": ("fabrica", "", 26, "tv_1080p", 2, 1024), "sondavideo14": ("sondavideo", ""), "sondavideo9": ("sondavideo", "", 28), "ladoalado": ("ladoalado", ""), "sobreprevia": ("sobreprevia", "", 31)}  # No 14, o emulador cai com as janelas da mesa.
# Quem fica na frente depois de cada saída, com o launcher do Google na mesma TV.
TUDO.update({"firme": ("firme01", "", 31), "firmeb": ("firme23", "", 31), "firme14": ("firme01", ""), "firme14b": ("firme23", ""), "firmegoogle": ("firme01", "", 34), "firmegoogleb": ("firme23", "", 34)})
ANTES = {"antesfirme": ("firmeantes", "", 31), "antesfirme14": ("firmeantes", ""), "antesfirmegoogle": ("firmeantes", "", 34), "perfil": ("perfil", "", 31), "pintura": ("pintura", "", 31), "mortes": ("mortes", "", 31), "mortes14": ("mortes", ""), "antesmortes": ("mortesantes", "", 31), "antesmortes14": ("mortesantes", ""), "sozinho": ("sozinho", "", 31), "sozinho14": ("sozinho", ""), "antessozinho": ("sozinhoantes", "", 31), "antessozinho14": ("sozinhoantes", ""), "sonho": ("sonho", "", 31), "sonho14": ("sonho", ""), "sonhogoogle": ("sonho", "", 34), "porcima": ("porcimafirmeantes", "", 31), "porcima14": ("porcimafirmeantes", ""), "servicos": ("servicos", ""), "antesservicos": ("servicosantes", ""), "servicosgoogle": ("servicos", "", 34), "antesservicosgoogle": ("servicosantes", "", 34)}  # A 1.5, para comparar. Só quando pedido.
# As telas do site, em cada idioma. Não entram na rodada completa: só quando se pede.
S = "com.fglauncher.app.SiteTelasTest"
ANTES.update({"site1": (f"{S}#s01_europa", "1", 31), "site2": (f"{S}#s02_europa", "1", 31), "site3": (f"{S}#s03_asia", "1", 31), "site4": (f"{S}#s04_europa", "1", 31), "site5": (f"{S}#s05_estatisticas", "", 31)})
# A 1.8: a TV que dorme e acorda, e o que os aplicativos de vídeo contam ao Android.
TUDO.update({k + s: (k, "", a) for k in ("amanhecer", "engrenagem") for s, a in (("", 31), ("14", 34), ("google", 31), ("google14", 34))} | {"assistindo": ("assistindo", "", 31), "assistindo14": ("assistindo", ""), "icone": ("icone", "", 31), "icone14": ("icone", ""), "iconegoogle": ("icone", "", 31), "iconegoogle14": ("icone", ""), "relatos": ("relatos", "", 31), "relatos11": ("relatos", "", 30), "relatos14": ("relatos", "")} | {"voz" + x: ("voz", "", v) for x, v in (("", 31), ("14", 34), ("google", 31), ("google14", 34))} | {k + x: (k, "", v) for k in ("codigo", "ideias") for x, v in (("", 31), ("14", 34))})
# A sombra pronta das letras sobre a foto contra a de antes, desenhada a cada quadro.
# "Ao ligar a TV, abrir" e a TV que reinicia sem parar.
# O botão Início que se perde quando a TV desliga o assistente ou fecha o launcher.
TUDO.update({"inicio" + s: ("inicio", "", a) for s, a in (("", 31), ("14", 34), ("11", 30), ("google", 31), ("google14", 34))})
# O termo de uso dentro do launcher: quem instala, quem vem da 1.7 e quem não aceita, em cada tipo de TV e em cada idioma.
TUDO.update({"termo" + n: ("termo", "", a) for n, a in (("", 31), ("14", 34), ("google", 31), ("google14", 34))} | {"termofraca": ("termo", "", 26, "tv_1080p", 2, 1024), "termoidiomas": ("termoidiomas", "", 31), "subirtermo": ("subirtermo", "", 31), "subirtermo14": ("subirtermo", ""), "subirtermo8": ("subirtermo", "", 26), "subirtermo171": ("subirtermo171", "", 31), "subirtermo17114": ("subirtermo171", ""), "subirtermo1718": ("subirtermo171", "", 26), "subirdentro171": ("subirdentro171", "", 31)})
# O assistente desligado muitas vezes, com janelas dele na tela.
TUDO.update({"despedida": ("despedida", "", 31), "despedida13": ("despedida", "", 33), "despedida14": ("despedida", ""), "despedidagoogle14": ("despedida", "")})
TUDO.update({"partida": ("partida", "", 31), "partida14": ("partida", ""), "partidafraca": ("partida", "", 26, "tv_1080p", 2, 1536)})
TUDO.update({"relevo": ("relevo", "", 31), "relevo14": ("relevo", ""), "relevofraca": ("relevo", "", 26, "tv_1080p", 2, 1024), "relevo4k": ("relevo", "", 31, "tv_4k")})
# O papel de parede do tempo, em cada tipo de TV.
TUDO.update({"clima": ("clima", "", 31), "clima14": ("clima", ""), "climafraca": ("clima", "", 26, "tv_1080p", 2, 1024), "clima4k": ("clima4k", "", 31, "tv_4k")})
# A ampliação da tela: cada roteiro começa do zero, no Android 12 e no 14, na TV comum e no Google TV.
P8 = "com.fglauncher.app.AmpliarTelasTest"
TUDO.update({"ampliar" + s: (P8, "", a) for s, a in (("", 31), ("14", 34), ("google", 31), ("google14", 34))})
SONDA18 = {"sonda18" + s: ("sonda18", "", a) for s, a in (("", 31), ("14", 34), ("google", 31), ("google14", 34))}
FONE = {"celular": ("com.fglauncher.app.CelularTest", "")}
# A TCL C6K saiu de fábrica com o Android 12 e recebe o 14 por atualização. O que depende do controle, do foco e do sistema passa nos dois.
DOZE = {k + "12": (*NOVO[k][:2], 31) for k in ("casa", "permissoes", "texto", "ponte", "ponteiro", "pe", "sobre", "original", "cameras")}
ALL = {**NOVO, **MESA, **BOTOES, **CAMERAS, **PAPEIS, **MELHORIAS, **TUDO, **DOZE, **FONE}; PEDE = {**ALL, **ANTES, **SONDA18}
asked = os.environ.get("PEDIDO", "").strip(); message = os.environ.get("MENSAGEM", "")
if "#" in asked or "Test" in asked: chosen = {"celular" if "Celular" in asked else "pedido": (asked, "1")}
elif asked: chosen = {k: PEDE[k] for k in asked.split(",") if k in PEDE}
elif "[telas]" in message or not message: chosen = ALL
elif "[cine]" in message: chosen = {"cine": ALL["cine"]}
else:
    some = re.search(r"\[novo:([\w,]+)\]", message)
    chosen = {k: v for k, v in PEDE.items() if any(k == x or x in ("vidro", "becos", "realce", "firme", "descanso") and k.startswith(x) for x in some.group(1).split(","))} if some else NOVO
# Na rodada completa, o que mudou por último vai na frente: uma falha ali aparece logo.
PRIMEIRO = ("cotacoes", "cotacoesmais", "cotacoescasa", "cotacoes14", "cotacoesfraca", "termo", "termo14", "termofraca", "subirtermo", "subirtermo14", "clima4k", "fundo4k", "clima", "clima14", "climafraca", "fundo", "fundo14", "fundos", "relatos", "relatos11", "relatos14", "ampliar", "ampliar14", "ideias", "ideias14", "subir14")
chosen = {k: chosen[k] for k in [*[x for x in PRIMEIRO if x in chosen], *[x for x in chosen if x not in PRIMEIRO]]}
# O GitHub não aceita mais de 256 aparelhos de uma vez. A rodada completa vai em duas: "[telas]" e, noutro envio, "[telas] [resto]".
if "[telas]" in message: chosen = dict([*chosen.items()][250:] if "[resto]" in message else [*chosen.items()][:250])
# "[mais:pe,clima14]" junta à rodada as partes que pediram repetição.
mais = re.search(r"\[mais:([\w,]+)\]", message)
if mais: chosen = {**{k: PEDE[k] for k in mais.group(1).split(",") if k in PEDE}, **chosen}
# A página do celular é testada num celular, com o Chrome; o resto, numa TV. A tela de 4K também vai no outro aparelho:
# a TV emulada do Android nunca entrega mais de 1920 pontos de largura aos aplicativos.
# Na tela do reprodutor de músicas, e passando depressa por muitas telas, a placa de vídeo de mentira trava e o emulador se encerra sozinho. Com esta outra, não.
# O vidro sobre uma foto, que é a cara de fábrica desde a 1.7, também a derruba no Android 14.
OUTRO = dict.fromkeys(("musica", "realceescuro", "realceclaro", "realcetelasescuro", "realcetelasclaro", "atalhos14", "atalhosoutros", "painelcasa", "painelcasa14", "painelfora", "painelfora14", "firme14", "firme14b", "firmegoogle", "firmegoogleb", "antesfirme14", "antesfirmegoogle", "mortes14", "antesmortes14", "sozinho14", "antessozinho14", "sonho14", "sonhogoogle", "servicosgoogle", "antesservicosgoogle", "porcima14", "atualizar14", "janelas14", "parou14", "site1", "site2", "site3", "site4", "casa", "telas1", "telas4", "fabrica14", "ponteiro", "relevo14", "texto", "slides14b", "telas2", "descanso14a", "descanso14b", "descanso14c", "descanso14d", "descansogoogle14a", "descansogoogle14b", "descansogoogle14c", "descansogoogle14d"), "swangle_indirect")
def part(name, test, media, api=34, profile="tv_1080p", cores=4, memory=4096):
    phone = name in FONE or name in ("quatrok", "sondamouse", "servicos", "antesservicos", "mesaweb14", "mesalinks14", "atualizar", "atualizar14", "subir", "subir8", "subir13", "subir14", "subircapa", "subirso14", "subirdentro", "subirdentro14", "subirtermo", "subirtermo14", "subirtermo8", "subirtermo171", "subirtermo17114", "subirtermo1718", "subirdentro171", "acorda", "acorda14", "acordatroca", "acordatroca14", "proxima", "proxima14", "aovivo", "ladoalado", "sobreprevia", "mesamouse4k")
    return {"nome": name, "teste": test, "midia": media, "api": api, "alvo": "google_apis" if phone else "google-tv" if "google" in name else "android-tv", "arq": "x86_64" if phone else "x86", "perfil": "pixel_6" if phone else profile, "nucleos": cores, "memoria": f"{memory}M", "tela": "3840x2160 640" if name == "mesamouse4k" else "1920x1080 320" if name in ("mesaweb14", "mesalinks14", "atualizar", "atualizar14", "subir", "subir8", "subir13", "subir14", "subirdentro", "subirdentro14", "subirtermo", "subirtermo14", "subirtermo8", "subirtermo171", "subirtermo17114", "subirtermo1718", "subirdentro171", "acorda", "acorda14", "acordatroca", "acordatroca14", "proxima", "proxima14", "aovivo", "ladoalado", "sobreprevia") else "", "video": "guest" if name in ("mesaweb14", "mesalinks14") else OUTRO.get(name, "swiftshader_indirect")}
print("partes=" + json.dumps([part(k, *v) for k, v in chosen.items()]))
print("iphone=" + ("sim" if "celular" in chosen else ""))
