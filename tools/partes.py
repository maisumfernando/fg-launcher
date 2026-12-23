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
    "vidro": (n("n08_vidro_liso_e_foto"), ""), "vidroxadrez": (n("n08_vidro_xadrez"), ""), "vidrocores": (n("n08_vidro_cores_e_listras"), ""),
    "realceescuro": (n("n22_realce_no_escuro"), ""), "realceclaro": (n("n22_realce_no_claro"), ""), "realcetelasescuro": (n("n22_realce_telas_no_escuro"), ""), "realcetelasclaro": (n("n22_realce_telas_no_claro"), ""), "realcetroca": (n("n22_realce_sem_piscar"), ""),
    "fundos": (n("n09_fundos_e_temas"), "1"), "musica": (n("n11_musica"), "1"),
    "ponte": (n("n13_copia_do_celular"), ""),
    "jogos": (n("n12_jogos"), ""), "quatrok": (n("n15_quatro_k"), ""),
    "ponteiro": (n("n14_ponteiro"), ""), "idiomas": (n("n16_idiomas"), ""), "pe": (n("n17_botoes_do_pe"), ""), "botao": (n("n18_novo_botao"), ""), "original": (n("n21_tela_original"), ""), "sobre": (n("n20_janela_sobre_janela"), ""), "becosa": (n("n19_becos_a"), ""), "becosb": (n("n19_becos_b"), ""), "becosc": (n("n19_becos_c"), ""),
}
T = "com.fglauncher.app.TelasTest"
def t(*names): return ",".join(f"{T}#{x}" for x in names)
TUDO = {
    "telas1": (t("t01_inicio", "t02_primeiro_uso", "t03_lugares", "t04_ajustes", "t12_idiomas"), "1"),
    "telas2": (t("t05_papel_de_parede", "t06_cameras"), "1"),
    "telas3": (t("t07_canais", "t08_arquivos_e_midia"), "1"),
    "telas4": (t("t09_assistente", "t10_temas", "t11_ponte"), "1"),
    "cine": ("com.fglauncher.app.CineTest", ""), "publicacao": ("publicacao", "")}
FONE = {"celular": ("com.fglauncher.app.CelularTest", "")}
# A TCL C6K saiu de fábrica com o Android 12 e recebe o 14 por atualização. O que depende do controle, do foco e do sistema passa nos dois.
DOZE = {k + "12": NOVO[k] for k in ("casa", "permissoes", "texto", "ponte", "ponteiro", "pe", "botao", "sobre", "original", "cameras")}
ALL = {**NOVO, **TUDO, **DOZE, **FONE}
asked = os.environ.get("PEDIDO", "").strip(); message = os.environ.get("MENSAGEM", "")
if "#" in asked or "Test" in asked: chosen = {"celular" if "Celular" in asked else "pedido": (asked, "1")}
elif asked: chosen = {k: ALL[k] for k in asked.split(",") if k in ALL}
elif "[telas]" in message or not message: chosen = ALL
elif "[cine]" in message: chosen = {"cine": ALL["cine"]}
else:
    some = re.search(r"\[novo:([\w,]+)\]", message)
    chosen = {k: v for k, v in ALL.items() if any(k == x or x in ("vidro", "becos", "realce") and k.startswith(x) for x in some.group(1).split(","))} if some else NOVO
# A página do celular é testada num celular, com o Chrome; o resto, numa TV. A tela de 4K também vai no outro aparelho:
# a TV emulada do Android nunca entrega mais de 1920 pontos de largura aos aplicativos.
AQUI = {"alvo": "android-tv", "arq": "x86", "perfil": "tv_1080p"}; LA = {"alvo": "google_apis", "arq": "x86_64", "perfil": "pixel_6"}
# Na tela do reprodutor de músicas, e passando depressa por muitas telas, a placa de vídeo de mentira trava e o emulador se encerra sozinho. Com esta outra, não.
COMUM = "-no-window -gpu swiftshader_indirect -no-snapshot -noaudio -no-boot-anim"
OUTRO = dict.fromkeys(("musica", "realcetelasescuro", "realcetelasclaro"), COMUM.replace("swiftshader_indirect", "swangle_indirect"))
print("partes=" + json.dumps([{"nome": k, "teste": t, "midia": m, "api": 31 if k in DOZE else 34, "opcoes": OUTRO.get(k, COMUM), **(LA if k in FONE or k == "quatrok" else AQUI)} for k, (t, m) in chosen.items()]))
print("iphone=" + ("sim" if "celular" in chosen else ""))
