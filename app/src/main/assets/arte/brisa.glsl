// Manchas largas de cor que se misturam como aquarela molhada.
vec3 paint(vec2 at) {
    vec2 uv = (at - 0.5 * size) / size.y; float t = time * 0.05;
    vec2 q = vec2(fbm(uv * 0.9 + t), fbm(uv * 0.9 + vec2(5.2, 1.3) - t)) - 0.45;
    vec2 p = uv + q * 0.9;
    vec3 c = mix(base, vec3(1), 0.35 * (1.0 - dark));
    float a = exp(-3.2 * dot(p - vec2(0.62 + 0.10 * sin(t * 1.3), -0.30), p - vec2(0.62 + 0.10 * sin(t * 1.3), -0.30)));
    float b = exp(-3.8 * dot(p - vec2(0.15, 0.42 + 0.08 * cos(t)), p - vec2(0.15, 0.42 + 0.08 * cos(t))));
    float d = exp(-4.2 * dot(p - vec2(0.85, 0.36), p - vec2(0.85, 0.36)));
    float e = exp(-4.5 * dot(p - vec2(-0.55 + 0.08 * cos(t * 1.1), -0.35), p - vec2(-0.55 + 0.08 * cos(t * 1.1), -0.35)));
    c = mix(c, hueA, a * 0.95); c = mix(c, hueB, b * 0.90); c = mix(c, hueC, d * 0.95); c = mix(c, hueD, e * 0.80);
    float fold = fbm(p * 2.1 + q * 1.6 + 3.0);
    c = mix(c, vec3(1), mix(0.26, 0.07, dark) * smoothstep(0.42, 0.72, fold));
    return mix(c, deep, mix(0.05, 0.22, dark) * smoothstep(0.50, 0.25, fold));
}
