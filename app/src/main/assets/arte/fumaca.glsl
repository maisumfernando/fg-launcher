// Véus de fumaça que se dobram no escuro.
vec3 paint(vec2 at) {
    vec2 uv = (at - 0.5 * size) / size.y; float t = time * 0.040;
    vec2 q = vec2(fbm(uv * 1.1 + t), fbm(uv * 1.1 + vec2(5.2, 1.3) - t)) - 0.45;
    vec2 p = uv * turn(0.35) + q * 1.15;
    float bands = 0.5 + 0.5 * sin(p.y * 5.2 + 2.6 * fbm(p * 1.3 + 7.0) + t);
    float fold = pow(bands, 2.6);
    float light = exp(-1.7 * length(uv - vec2(0.45, -0.18)));
    vec3 c = mix(deep, base, smoothstep(0.0, 0.7, bands));
    c = mix(c, swirl, fold * (0.35 + 0.65 * light));
    c = mix(c, accent, pow(bands, 14.0) * 0.55 * light);
    return mix(c, deep, smoothstep(0.55, 1.30, length(uv * vec2(0.8, 1.1))) * 0.50);
}
