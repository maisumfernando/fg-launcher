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
    "vidro": (n("n08_vidro_e_leitura"), ""),
    "fundos": (n("n09_fundos_e_temas", "n11_musica"), "1"),
    "ponte": (n("n13_copia_do_celular"), ""),
    "jogos": (n("n12_jogos"), ""),
    "ponteiro": (n("n14_ponteiro"), ""),
}
TUDO = {"telas": ("com.fglauncher.app.TelasTest", "1"), "cine": ("com.fglauncher.app.CineTest", ""), "publicacao": ("publicacao", "")}
ALL = {**NOVO, **TUDO}
asked = os.environ.get("PEDIDO", "").strip(); message = os.environ.get("MENSAGEM", "")
if "#" in asked or "Test" in asked: chosen = {"pedido": (asked, "1")}
elif asked: chosen = {k: ALL[k] for k in asked.split(",") if k in ALL}
elif "[telas]" in message or not message: chosen = ALL
elif "[cine]" in message: chosen = {"cine": ALL["cine"]}
else:
    some = re.search(r"\[novo:([\w,]+)\]", message)
    chosen = {k: ALL[k] for k in some.group(1).split(",") if k in ALL} if some else NOVO
print("partes=" + json.dumps([{"nome": k, "teste": t, "midia": m} for k, (t, m) in chosen.items()]))
