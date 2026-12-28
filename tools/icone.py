"""Quem nunca ligou o assistente volta ao launcher pelo ícone, na tela de fábrica: a dica aparece uma vez, sem insistir. E quem perdeu o assistente é avisado."""
import sys; sys.path.insert(0, "tools"); from mao import *
DICA = "Você voltou pelo ícone do launcher"; PAROU = "Ele estava ligado e parou"
def tem(x): return any(x in v for v in textos())
def icone(s=7): sh("am start -W -a android.settings.SETTINGS"); time.sleep(3); sh(f"am start -W -a android.intent.action.MAIN -c android.intent.category.LEANBACK_LAUNCHER -n {P}/.MainActivity"); time.sleep(s)
mapa = sh("cat /system/usr/keylayout/Generic.kl"); RAPIDO = next((int(m[1], 0) for n in ("NOTIFICATION", "SETTINGS") if (m := re.search(rf"^key\s+(\w+)\s+{n}\b", mapa, re.M))), None)
calma(); instala(); assistente(False); c = Controle(*([RAPIDO] if RAPIDO else []))
com(helperOn=False, homeGuard=True); vale(not tem(DICA), "aberto do zero, sem ser pelo ícone, a dica não aparece")
icone(); foto(f"icone-{API}-1"); vale(tem(DICA), f"pelo ícone, a dica aparece {textos()[:16]}"); vale("Ligar agora" in foco(), f"com a resposta à mão: {foco()!r}")
c.aperta("voltar"); time.sleep(2); vale(not tem(DICA) and frente() == P, "voltar fecha a dica e fica no launcher")
icone(); vale(not tem(DICA), "no mesmo dia, não repete"); sh(f"am force-stop {P}"); icone(9); vale(not tem(DICA), "nem com o launcher recomeçado")
# Com o assistente que a pessoa ligou e a TV desligou, o aviso é outro. Sem a licença, o launcher não o religa sozinho.
sh(f"pm revoke {P} android.permission.WRITE_SECURE_SETTINGS"); com(helperOn=True, homeGuard=True, helperLost=0); time.sleep(3); foto(f"icone-{API}-2"); vale(tem(PAROU), f"assistente perdido: avisa {textos()[:16]}")
# Com o assistente ligado, nada disso aparece.
sh(f"pm grant {P} android.permission.WRITE_SECURE_SETTINGS"); com(helperOn=True, homeGuard=True); assistente(True); icone(); vale(not tem(DICA) and not tem(PAROU), "com o assistente ligado, ninguém incomoda")
# Sem o assistente, há TVs que entregam a engrenagem ao launcher e, ao mesmo tempo, abrem o painel delas (relato de uma TCL C7L). Um painel só basta.
if RAPIDO:
    nosso = lambda: tem("Escurecer"); assistente(False); com(helperOn=False, homeGuard=False); c.aperta(RAPIDO); time.sleep(4); foto(f"icone-{API}-engrenagem"); da_tv = frente() != P or not re.search(rf"mCurrentFocus=.*{re.escape(P)}/", sh("dumpsys window | grep mCurrentFocus"))
    print("engrenagem sem o assistente: na frente", frente(), "| painel da TV:", da_tv); c.aperta("voltar"); time.sleep(2)
    if da_tv: vale(not nosso(), "com o painel da TV aberto pela engrenagem, o do launcher não fica por baixo")
    else:
        # Há TVs que ficam com a tecla para elas e não mostram nada: aí não há o que provar.
        com(helperOn=False, homeGuard=False); c.aperta(RAPIDO); time.sleep(1.6); chegou = nosso(); print("a tecla chega ao launcher:", chegou); c.aperta("voltar"); time.sleep(1.5)
        if chegou: com(helperOn=False, homeGuard=False); c.aperta(RAPIDO, gap=0); sh("am start -a android.settings.SETTINGS"); time.sleep(4); foto(f"icone-{API}-dois"); c.aperta("voltar"); time.sleep(2.5); vale(frente() == P and not nosso(), f"com uma janela da TV por cima, o painel do launcher sai: {textos()[:10]}")
fim("icone")
