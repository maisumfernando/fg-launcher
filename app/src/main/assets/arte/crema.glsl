// Leite girando devagar no café.
vec3 paint(vec2 at) {
    vec2 uv = (at - 0.5 * size) / size.y; float t = time * 0.045;
    vec2 c0 = uv - vec2(0.42, -0.12); float r = length(c0);
    vec2 s = c0 * turn(-(2.6 * exp(-r * 1.7) + t * 1.6));
    vec2 q = vec2(fbm(s * 1.9 + t), fbm(s * 1.9 + vec2(5.2, 1.3) - t));
    float v = fbm(s * 1.6 + q * 2.1);
    vec3 c = mix(mix(base, deep, dark), mix(base, hueA, mix(0.55, 0.12, dark)), smoothstep(0.18, 0.50, v));
    c = mix(c, mix(hueA, hueB, smoothstep(0.30, 0.62, q.x)), smoothstep(0.38, 0.66, v) * 0.95);
    c = mix(c, mix(hueC, hueD, 0.25), smoothstep(0.46, 0.68, q.y) * smoothstep(0.35, 0.60, v) * mix(0.60, 0.35, dark));
    float vein = pow(max(0.0, 1.0 - abs(v - 0.58) * 11.0), 2.2);
    c = mix(c, mix(hueA, vec3(1), 0.35), vein * (0.20 + 0.42 * exp(-r * 1.9)));
    return mix(c, deep, smoothstep(0.55, 1.35, length(uv * vec2(0.8, 1.1))) * 0.45);
}
