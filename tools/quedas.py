"""Do registro do Android, guarda o que interessa: o começo de cada queda e as linhas de erro do launcher."""
import re, sys
kept, room, lines = [], 0, []
for line in sys.stdin:
    if "FATAL EXCEPTION" in line or "ANR in" in line: room = 22; kept.append("---- queda")
    if room > 0 and ("AndroidRuntime" in line or "ActivityManager" in line): kept.append(line.rstrip()[:260]); room -= 1; continue
    if "Heterodyne" in line: continue
    if re.search(r"(Killing|died|Process).*com\.fglauncher|\b[EW]\b (FG|AndroidRuntime)|E/.*fglauncher|BadToken|MediaCodec.* E |ExoPlayer|SkRuntimeEffect|Displayed com\.|START u0 .*fglauncher|Force finishing|am_crash", line): lines.append(line.rstrip()[:260])
print("\n".join(kept[:260])); print("---- avisos"); print("\n".join(lines[-140:]))
