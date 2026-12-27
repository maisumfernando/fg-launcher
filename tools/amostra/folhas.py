#!/usr/bin/env python3
"""Junta os momentos de cada slide numa folha só, para conferir a animação de uma vez. folhas.py telas"""
import pathlib, re, sys
from PIL import Image
pasta = pathlib.Path(sys.argv[1]); grupos = {}
for f in sorted(pasta.glob("*.png")): grupos.setdefault(re.sub(r"-\d+$", "", f.stem), []).append(f)
for nome, fs in grupos.items():
    if len(fs) < 2: continue
    w, h = 800, 450; folha = Image.new("RGB", (w * 2 + 6, (h + 6) * ((len(fs) + 1) // 2)), "#444")
    for i, f in enumerate(fs): folha.paste(Image.open(f).convert("RGB").resize((w, h), Image.LANCZOS), (i % 2 * (w + 6), i // 2 * (h + 6))); f.unlink()
    folha.save(pasta / f"{nome}.png")
