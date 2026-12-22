// Cortinas de luz no céu.
vec3 paint(vec2 at) {
    vec2 uv = at / size; float t = time * 0.06;
    vec3 c = mix(mix(base, vec3(1), 0.25 * (1.0 - dark)), mix(base, hueA, 0.45), uv.y);
    for (int i = 0; i < 3; i++) {
        float f = float(i);
        float x = uv.x * (1.4 + f * 0.5) + 0.35 * fbm(vec2(uv.x * 2.0 + t, f * 4.0 + t * 0.6));
        float line = 0.34 + f * 0.13 + 0.17 * sin(x * 3.1 + t * (1.2 - f * 0.3) + f * 2.1);
        float d = line - uv.y;
        float curtain = smoothstep(0.0, 0.03, d + 0.02) * exp(-max(d, 0.0) * (5.5 - f)) + exp(-abs(d) * 38.0) * 0.45;
        float rays = 0.55 + 0.45 * noise(vec2(x * 19.0 + t * 2.0, f));
        vec3 ink = i == 0 ? hueD : i == 1 ? hueA : hueB;
        c = mix(c, ink, clamp(curtain * rays * mix(1.05, 0.80, dark), 0.0, 0.92));
    }
    vec2 cell = floor(at / 3.0);
    float star = step(0.9985, hash(cell)) * (0.4 + 0.6 * noise(cell * 0.4 + time)) * (1.0 - uv.y) * dark;
    return c + star * 0.55;
}
