// Cortinas de luz no escuro.
vec3 paint(vec2 at) {
    vec2 uv = at / size; float t = time * 0.06;
    vec3 c = mix(deep, base, uv.y);
    for (int i = 0; i < 3; i++) {
        float f = float(i);
        float x = uv.x * (1.4 + f * 0.5) + 0.35 * fbm(vec2(uv.x * 2.0 + t, f * 4.0 + t * 0.6));
        float line = 0.30 + f * 0.11 + 0.17 * sin(x * 3.1 + t * (1.2 - f * 0.3) + f * 2.1);
        float d = line - uv.y;
        float curtain = smoothstep(0.0, 0.03, d + 0.02) * exp(-max(d, 0.0) * (6.5 - f)) + exp(-abs(d) * 38.0) * 0.55;
        float rays = 0.55 + 0.45 * noise(vec2(x * 19.0 + t * 2.0, f));
        vec3 ink = mix(swirl, accent, 0.35 + 0.3 * f);
        float k = curtain * rays * (0.52 - f * 0.12);
        c = mix(c + ink * k, mix(c, ink, min(k * 1.3, 0.9)), 1.0 - dark);
    }
    vec2 cell = floor(at / 3.0);
    float star = step(0.9985, hash(cell)) * (0.4 + 0.6 * noise(cell * 0.4 + time)) * (1.0 - uv.y) * dark;
    return c + star * 0.5;
}
