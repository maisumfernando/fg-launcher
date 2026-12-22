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
    "fundos": (n("n09_fundos_e_temas", "n11_musica"), "1"),
    "ponte": (n("n13_copia_do_celular"), ""),
    "jogos": (n("n12_jogos"), ""), "quatrok": (n("n15_quatro_k"), ""),
    "ponteiro": (n("n14_ponteiro"), ""),
}
TUDO = {"telas": ("com.fglauncher.app.TelasTest", "1"), "cine": ("com.fglauncher.app.CineTest", ""), "publicacao": ("publicacao", "")}
FONE = {"celular": ("com.fglauncher.app.CelularTest", "")}
ALL = {**NOVO, **TUDO, **FONE}
asked = os.environ.get("PEDIDO", "").strip(); message = os.environ.get("MENSAGEM", "")
if "#" in asked or "Test" in asked: chosen = {"celular" if "Celular" in asked else "pedido": (asked, "1")}
elif asked: chosen = {k: ALL[k] for k in asked.split(",") if k in ALL}
elif "[telas]" in message or not message: chosen = ALL
elif "[cine]" in message: chosen = {"cine": ALL["cine"]}
else:
    some = re.search(r"\[novo:([\w,]+)\]", message)
    chosen = {k: v for k, v in ALL.items() if any(k == x or x == "vidro" and k.startswith(x) for x in some.group(1).split(","))} if some else NOVO
# A página do celular é testada num celular, com o Chrome; o resto, numa TV.
AQUI = {"alvo": "android-tv", "arq": "x86", "perfil": "tv_1080p"}; LA = {"alvo": "google_apis", "arq": "x86_64", "perfil": "pixel_6"}
print("partes=" + json.dumps([{"nome": k, "teste": t, "midia": m, **(LA if k in FONE else AQUI)} for k, (t, m) in chosen.items()]))
print("iphone=" + ("sim" if "celular" in chosen else ""))
