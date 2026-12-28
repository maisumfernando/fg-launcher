// O céu da cidade. As mesmas contas servem à imagem parada, inteira, e às peças que a placa de vídeo põe em movimento (ver LiveWall): o céu sem
// nuvens, o mapa das nuvens (quanto cobrem, quanto brilham), que dá a volta na largura sem emenda, e os pingos com os raios.
uniform vec4 air;    // nuvens, neblina, estrelas, 1 se é noite
uniform vec4 fall;   // chuva, neve, raio, peça (0 inteira, 1 céu, 2 nuvens, 3 pingos)
uniform vec2 star;   // onde fica o sol ou a lua
float hash1(float n) { return fract(sin(n * 91.3458) * 47453.5453); }
float cell(vec2 i, float per) { return hash(vec2(mod(i.x, per), i.y) + 3.7); }
float ring(vec2 p, float per) {
    vec2 i = floor(p); vec2 f = fract(p); vec2 u = f * f * (3.0 - 2.0 * f);
    return mix(mix(cell(i, per), cell(i + vec2(1, 0), per), u.x), mix(cell(i + vec2(0, 1), per), cell(i + vec2(1, 1), per), u.x), u.y);
}
float puff(vec2 p, float per, int n) { float v = 0.0; float a = 0.5; for (int i = 0; i < n; i++) { v += a * ring(p, per); p = p * 2.0 + vec2(0.0, 11.3); per *= 2.0; a *= 0.5; } return v; }
vec2 lean(vec2 i, float per) { float a = 6.2831853 * cell(i, per); return vec2(cos(a), sin(a)); }
// O mesmo que [ring], mas com inclinações no lugar de alturas: não deixa ver a grade, e uma nuvem não pode ter quinas.
float wave(vec2 p, float per) {
    vec2 i = floor(p); vec2 f = fract(p); vec2 u = f * f * f * (f * (f * 6.0 - 15.0) + 10.0); vec2 e = vec2(0, 1);
    return mix(mix(dot(lean(i, per), f), dot(lean(i + e.yx, per), f - e.yx), u.x), mix(dot(lean(i + e.xy, per), f - e.xy), dot(lean(i + e.yy, per), f - e.yy), u.x), u.y);
}
float heap(vec2 uv) {
    // Massas grandes, com a borda feita de bolhas cada vez menores.
    // Num dia fechado, elas se deitam em camadas largas e perdem os detalhes.
    float shut = smoothstep(0.6, 0.95, air.x);
    vec2 p = vec2(uv.x * 5.0, uv.y * mix(3.6, 5.2, shut) + 4.0); float w = wave(p + vec2(0.0, 40.0), 5.0); p.y += w * mix(0.5, 0.35, shut);
    float v = 0.5 + 0.62 * wave(p, 5.0) + 0.16 * wave(p * 2.0 + vec2(0.0, 3.1), 10.0); float a = mix(0.20, 0.13, shut); float per = 10.0; vec2 q = p * 2.0 + vec2(0.0, 5.3);
    for (int i = 0; i < 5; i++) { v += a * (abs(wave(q, per)) * 2.0 - 0.45); q = q * 2.0 + vec2(0.0, 7.7); per *= 2.0; a *= 0.55; }
    return v;
}
// Quanto a nuvem cobre este ponto e quanto da luz chega a ela.
vec2 clouds(vec2 uv) {
    float cut = mix(0.80, 0.16, air.x);
    float d = heap(uv); float up = heap(uv + vec2(star.x > 0.5 ? 0.018 : -0.018, -0.035));
    float body = smoothstep(cut, cut + mix(0.16, 0.34, air.x), d);
    float shut = smoothstep(0.6, 0.95, air.x); float lit = clamp(mix(0.66, 0.60, shut) + (d - up) * mix(2.4, 1.25, shut) - (d - cut) * mix(0.60, 0.35, shut), 0.0, 1.0);
    // Mais ralas perto do horizonte e no alto da tela, para o céu respirar.
    float fade = smoothstep(1.02, 0.55, uv.y);
    return vec2(body * mix(0.92, 1.0, air.x) * mix(fade, 1.0, air.x * air.x), lit);
}
float streaks(vec2 uv, float cols, float len, float seed) {
    // Riscos de chuva: cada coluna tem o seu, com altura, força e largura próprias, e tudo se repete nas duas direções.
    float v = 0.0;
    for (int k = 0; k < 2; k++) {
        float x = uv.x * cols + float(k) * 0.5; float i = mod(floor(x), cols); float h = hash1(i + seed + float(k) * 57.0);
        float y = fract(uv.y + h); float w = 0.05 + 0.05 * hash1(i * 3.1 + seed); float f = abs(fract(x) - 0.5);
        v += smoothstep(w, 0.0, f) * smoothstep(0.0, len, y) * smoothstep(len * 1.12, len, y) * (0.35 + 0.65 * hash1(i * 7.7 + seed + 1.0)) * step(0.25, h);
    }
    return v;
}
float flakes(vec2 uv, float n, float seed) {
    vec2 g = uv * n; vec2 i = floor(g); float v = 0.0;
    for (int y = -1; y <= 1; y++) for (int x = -1; x <= 1; x++) {
        vec2 c = i + vec2(x, y); vec2 m = mod(c, n); float a = hash(m + seed); float b = hash(m * 1.7 + seed + 4.1); float r = 0.05 + 0.13 * hash(m + seed + 9.0);
        v += smoothstep(r, r * 0.2, length(g - c - vec2(0.2 + 0.6 * a, 0.2 + 0.6 * b))) * (0.45 + 0.55 * a) * step(0.35, b);
    }
    return min(v, 1.0);
}
// Um raio: um traço que desce quebrado, com um braço que se solta. [uv] vai de 0 a 1 na caixa dele.
float bolt(vec2 uv, float seed) {
    float y = uv.y * 9.0; float i = floor(y); float f = fract(y);
    float x = 0.5 + mix(hash1(i + seed) - 0.5, hash1(i + 1.0 + seed) - 0.5, f) * 0.34 + (puff(vec2(uv.y * 22.0, seed), 64.0, 3) - 0.45) * 0.10;
    float w = mix(0.010, 0.004, uv.y); float d = abs(uv.x - x); float v = smoothstep(w, w * 0.25, d) + 0.30 * exp(-d * 34.0) + 0.10 * exp(-d * 9.0);
    float from = 0.34; float g = (uv.y - from) * 9.0; float j = floor(g);
    float x2 = 0.5 + (hash1(3.0 + seed) - 0.5) * 0.34 + (uv.y - from) * (hash1(seed + 8.0) > 0.5 ? 0.75 : -0.75) + (mix(hash1(j + seed + 20.0), hash1(j + seed + 21.0), fract(g)) - 0.5) * 0.12;
    float d2 = abs(uv.x - x2); v += step(from, uv.y) * smoothstep(0.80, 0.45, uv.y) * (0.75 * smoothstep(0.006, 0.0015, d2) + 0.16 * exp(-d2 * 40.0));
    return clamp(v, 0.0, 1.0) * smoothstep(0.0, 0.05, uv.y) * smoothstep(1.0, 0.86, uv.y) * smoothstep(0.0, 0.12, uv.x) * smoothstep(1.0, 0.88, uv.x);
}
vec3 heaven(vec2 uv) {
    float wide = size.x / size.y; vec2 s = vec2(side > 0.5 ? 1.0 - star.x : star.x, star.y);
    vec3 c = mix(base, swirl, smoothstep(0.0, 1.0, pow(uv.y, 1.25)));
    float d = length((uv - s) * vec2(wide, 1.0)); float clear = 1.0 - air.x * 0.92; clear *= 1.0 - air.y * 0.8;
    if (air.w < 0.5) {
        // O sol: um disco macio, com um halo largo que aquece o céu em volta.
        c = mix(c, accent, clear * (0.42 * exp(-d * 2.6) + 0.40 * exp(-d * 8.0)));
        c = mix(c, mix(accent, vec3(1.0), 0.80), smoothstep(0.35, 0.60, clear) * (smoothstep(0.060, 0.036, d) + 0.55 * exp(-max(d - 0.036, 0.0) * 26.0)) / 1.55 * 1.18);
        // Um dia fechado ainda tem um lado mais claro.
        c += accent * 0.12 * exp(-d * 2.0) * (1.0 - clear);
    } else {
        // Estrelas em três tamanhos, mais raras perto do horizonte, e a lua com a face em sombra.
        for (int k = 0; k < 3; k++) {
            float n = 26.0 + 34.0 * float(k); vec2 g = uv * vec2(wide, 1.0) * n; vec2 i = floor(g); float h = hash(i + float(k) * 13.0);
            vec2 p = vec2(hash(i + 5.0), hash(i + 9.0)) * 0.7 + 0.15; float r = (0.10 - 0.02 * float(k)) * (0.6 + 0.6 * hash(i + 2.0));
            c += vec3(0.86, 0.91, 1.0) * step(0.86 - 0.03 * float(k), h) * smoothstep(r, 0.0, length(fract(g) - p)) * air.z * smoothstep(0.95, 0.25, uv.y) * (0.95 - 0.22 * float(k));
        }
        float moon = smoothstep(0.052, 0.049, d); vec2 m = (uv - s) * vec2(wide, 1.0);
        float face = smoothstep(-0.018, 0.040, m.x * 0.72 - m.y * 0.55 + 0.012) * (0.86 + 0.14 * noise(m * 90.0)) * (0.9 + 0.1 * noise(m * 40.0 + 3.0));
        c = mix(c, accent, clear * (0.20 * exp(-d * 5.5) + 0.16 * exp(-d * 16.0)));
        c = mix(c, mix(c * 1.25, accent, face), smoothstep(0.35, 0.60, clear) * moon);
    }
    return c;
}
vec3 cover(vec3 c, vec2 n) {
    // A nuvem clara puxa a cor da luz; a sombra dela, a do céu fechado.
    vec3 lit = mix(mix(swirl, accent, air.w > 0.5 ? 0.18 : 0.62), vec3(dot(swirl, vec3(0.33))) * 1.25, air.x * 0.65); vec3 shade = mix(base, swirl, 0.35) * mix(0.92, 0.62, air.x);
    return mix(c, mix(shade, lit, n.y), n.x);
}
vec3 mist(vec3 c, vec2 uv) {
    if (air.y < 0.01) return c;
    float a = puff(vec2(uv.x * 5.0, uv.y * 7.0), 5.0, 4); float b = puff(vec2(uv.x * 5.0, uv.y * 3.0 + 9.0), 5.0, 3);
    return mix(c, mix(swirl, vec3(1.0), air.w > 0.5 ? 0.04 : 0.16), air.y * clamp(0.25 + uv.y * 0.55 + (a - 0.45) * 0.9 + (b - 0.45) * 0.7, 0.0, 0.95));
}
vec3 paint(vec2 at) {
    vec2 uv = at / size;
    if (fall.w > 2.5) return vec3(fall.y > 0.0 ? flakes(uv, 9.0, 1.0) : streaks(uv, 46.0, 0.22, 2.0), bolt(uv, 4.0), bolt(uv, 17.0));
    if (fall.w > 1.5) return vec3(clouds(uv), 0.0);
    vec3 c = heaven(uv);
    if (fall.w > 0.5) return mist(c, uv);
    c = mist(cover(c, clouds(uv)), uv);
    if (fall.z > 0.0) { vec2 b = (uv - vec2(side > 0.5 ? 0.12 : 0.56, 0.0)) / vec2(0.32, 0.72); if (b.x > 0.0 && b.x < 1.0 && b.y < 1.0) c += vec3(0.80, 0.88, 1.0) * bolt(b, 4.0) * fall.z; c += vec3(0.30, 0.36, 0.48) * fall.z * 0.35 * exp(-length((uv - vec2(side > 0.5 ? 0.28 : 0.72, 0.05)) * vec2(1.4, 1.0)) * 2.4); }
    vec2 q = vec2(uv.x * 2.5 + uv.y * 0.16, uv.y * 1.4);
    if (fall.x > 0.0) c += vec3(0.62, 0.72, 0.84) * (streaks(fract(q), 46.0, 0.22, 2.0) * 0.44 + streaks(fract(q * 1.63 + 0.37), 46.0, 0.22, 2.0) * 0.28) * fall.x;
    if (fall.y > 0.0) c = mix(c, vec3(0.95, 0.97, 1.0), min((flakes(fract(q), 9.0, 1.0) * 0.75 + flakes(fract(q * 1.63 + 0.37), 9.0, 1.0) * 0.5) * fall.y, 0.85));
    return c;
}
