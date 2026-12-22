// Luzes fora de foco, à deriva.
vec3 paint(vec2 at) {
    vec2 uv = (at - 0.5 * size) / size.y; float px = 1.5 / size.y;
    vec3 c = mix(mix(base, vec3(1), 0.3 * (1.0 - dark)), mix(base, hueA, 0.30), smoothstep(-0.5, 0.6, uv.y));
    for (int i = 0; i < 26; i++) {
        float f = float(i);
        float a = fract(f * 0.618034 + 0.13); float b = fract(f * 0.754878 + 0.41); float s = hash(vec2(f + 3.0, 4.4));
        vec2 p = uv - vec2((a - 0.5) * 2.1 + 0.07 * sin(time * 0.11 * (0.4 + b) + f), fract(b + time * 0.004 * (0.5 + s)) * -1.5 + 0.75);
        float r = 0.040 + 0.15 * s * s; float d = length(p) - r;
        int k = i - (i / 4) * 4;
        vec3 ink = k == 0 ? hueA : k == 1 ? hueB : k == 2 ? hueC : hueD;
        float rim = smoothstep(-r * 0.30, 0.0, d) * 0.30;
        float glow = 0.75 + 0.25 * sin(time * 0.25 * (0.5 + a) + f * 3.0);
        c = mix(c, mix(ink, vec3(1), rim), smoothstep(px, -px, d) * mix(0.62, 0.55, dark) * glow);
        c = mix(c, ink, exp(-max(d, 0.0) * 14.0) * 0.10 * glow);
    }
    return c;
}
