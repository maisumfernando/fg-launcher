// Areia em camadas, luz baixa.
vec3 paint(vec2 at) {
    vec2 uv = at / size; float t = time * 0.02; float px = 1.2 / size.y;
    float sun = exp(-length((uv - vec2(0.72, 0.26)) * vec2(1.7, 1.0)) * 3.4);
    vec3 c = mix(mix(base, vec3(1), 0.3 * (1.0 - dark)), hueC, uv.y * 0.65);
    c = mix(c, mix(hueB, hueC, 0.5), sun * 0.75);
    float disc = length((uv - vec2(0.72, 0.27)) * vec2(size.x / size.y, 1.0)) - 0.085;
    c = mix(c, mix(hueC, vec3(1), 0.45), smoothstep(px, -px, disc));
    for (int i = 0; i < 5; i++) {
        float f = float(i);
        float crest = 0.38 + f * 0.125 + 0.10 * noise(vec2(uv.x * (1.5 + f * 0.35) + f * 7.3 + t * (1.0 + f * 0.5), f)) + 0.018 * sin(uv.x * 7.0 + f * 2.0 + t * 3.0);
        float light = exp(-(uv.y - crest) * (9.0 - f)) * (0.60 - f * 0.06);
        vec3 body = f < 1.5 ? hueB : f < 3.5 ? hueA : hueD;
        vec3 sand = mix(mix(body, deep, mix(0.10, 0.42, dark) + f * 0.03), mix(body, vec3(1), mix(0.55, 0.25, dark)), light);
        c = mix(c, sand, smoothstep(crest - px, crest + px, uv.y));
    }
    return c;
}
