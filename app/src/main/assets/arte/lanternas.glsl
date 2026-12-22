// Luzes fora de foco, à deriva.
vec3 paint(vec2 at) {
    vec2 uv = (at - 0.5 * size) / size.y; float px = 1.5 / size.y;
    vec3 c = mix(base, deep, smoothstep(-0.5, 0.6, uv.y));
    for (int i = 0; i < 16; i++) {
        float f = float(i);
        float a = hash(vec2(f, 1.7)); float b = hash(vec2(f, 9.1)); float s = hash(vec2(f, 4.4));
        vec2 p = vec2((a - 0.5) * 2.1 + 0.07 * sin(time * 0.11 * (0.4 + b) + f), fract(b + time * 0.004 * (0.5 + s)) * -1.5 + 0.75);
        float r = 0.035 + 0.11 * s * s; float d = length(uv - p);
        float disc = smoothstep(r + px, r * 0.94, d) * (0.45 + 0.55 * smoothstep(r * 0.5, r, d));
        float blink = 0.60 + 0.40 * sin(time * 0.25 * (0.5 + a) + f * 3.0);
        vec3 ink = mix(swirl, accent, a); float k = disc * blink * 0.34 + exp(-d * 9.0) * 0.045;
        c = mix(c + ink * k, mix(c, ink, min(k * 1.6, 0.8)), 1.0 - dark);
    }
    return c;
}
