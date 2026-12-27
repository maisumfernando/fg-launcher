"""Do registro do Android, guarda o que interessa: o começo de cada queda e as linhas de erro do launcher."""
import re, sys
kept, room, lines = [], 0, []
natives = 0
for line in sys.stdin:
    if "FATAL EXCEPTION" in line or "ANR in" in line: room = 22; kept.append("---- queda")
    if room > 0 and ("AndroidRuntime" in line or "ActivityManager" in line): kept.append(line.rstrip()[:260]); room -= 1; continue
    # Uma queda fora do Java: de quem é a biblioteca que caiu, e se o decodificador do aparelho tinha morrido antes.
    if " F DEBUG" in line and natives < 70: natives += 1; kept.append(line.rstrip()[:200]); continue
    if re.search(r"(?i)(goldfish|codec2|c2\.|media\.\w+|mediaserver|resource_manager).*(died|dead|crash|reclaim|death)", line) and len(kept) < 240: kept.append(line.rstrip()[:200])
    if "Heterodyne" in line: continue
    if re.search(r"(Killing|died|Process).*com\.fglauncher|(Killing|died|dying|crash).*gms\.persistent|gms\.persistent.*(died|dying|crash)|\b[EW]\b (FG|AndroidRuntime)|E/.*fglauncher|BadToken|MediaCodec.* E |ExoPlayer|SkRuntimeEffect|Displayed com\.|START u0 .*fglauncher|Force finishing|am_crash", line): lines.append(line.rstrip()[:260])
print("\n".join(kept[:260])); print("---- avisos"); print("\n".join(lines[-140:]))
