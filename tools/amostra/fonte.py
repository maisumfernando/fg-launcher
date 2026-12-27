#!/usr/bin/env python3
"""Recorta a letra do launcher (Red Hat Display, licença OFL) para a amostra: só as letras latinas, dos pesos 500 a 900.
Precisa de: python3 -m pip install fonttools brotli"""
import pathlib
from fontTools import subset
from fontTools.ttLib import TTFont
from fontTools.varLib import instancer
aqui = pathlib.Path(__file__).resolve().parent
f = TTFont(aqui.parent.parent / "app/src/main/res/font/red_hat_display.ttf")
f = instancer.instantiateVariableFont(f, {"wght": (500, 900)})
o = subset.Options(); o.flavor = "woff2"; o.layout_features = ["kern", "liga", "tnum", "mark", "ccmp", "locl"]; o.hinting = False; o.desubroutinize = True
letras = "".join(map(chr, range(32, 127))) + "ÁÀÂÃÄÅÆÇÉÈÊËÍÌÎÏÑÓÒÔÕÖØÚÙÛÜÝáàâãäåæçéèêëíìîïñóòôõöøúùûüýÿŒœßĞğİıŞş¡¿«»“”‘’„·•×°–…€ºª"
s = subset.Subsetter(o); s.populate(text=letras); s.subset(f); f.flavor = "woff2"
p = aqui / "fontes/red-hat-display.woff2"; f.save(p); print(p.stat().st_size, "bytes")
