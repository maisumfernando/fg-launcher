// Areia em camadas, luz baixa.
vec3 paint(vec2 at) {
    vec2 uv = at / size; float t = time * 0.02; float px = 1.2 / size.y;
    float sun = exp(-length((uv - vec2(0.72, 0.26)) * vec2(1.7, 1.0)) * 3.4);
    vec3 c = mix(base, swirl, uv.y * 0.75);
    c = mix(c, accent, sun * 0.62);
    for (int i = 0; i < 5; i++) {
        float f = float(i);
        float crest = 0.36 + f * 0.125 + 0.10 * noise(vec2(uv.x * (1.5 + f * 0.35) + f * 7.3 + t * (1.0 + f * 0.5), f)) + 0.018 * sin(uv.x * 7.0 + f * 2.0 + t * 3.0);
        float light = exp(-(uv.y - crest) * (9.0 - f)) * (0.55 - f * 0.07);
        vec3 sand = mix(mix(swirl, deep, 0.30 + f * 0.15), accent, light * 0.62);
        c = mix(c, sand, smoothstep(crest - px, crest + px, uv.y));
    }
    return c;
}
