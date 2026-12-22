// Leite girando devagar no café.
vec3 paint(vec2 at) {
    vec2 uv = (at - 0.5 * size) / size.y; float t = time * 0.045;
    vec2 c0 = uv - vec2(0.40, -0.10); float r = length(c0);
    vec2 s = c0 * turn(-(3.4 * exp(-r * 1.55) + t * 1.6));
    vec2 q = vec2(fbm(s * 1.7 + t), fbm(s * 1.7 + vec2(5.2, 1.3) - t));
    vec2 p = s * 1.5 + q * 2.2;
    float v = fbm(p);
    float fine = noise(p * 8.3 + q * 5.0) * 0.6 + noise(p * 17.0 - q * 7.0) * 0.4;
    v += (fine - 0.5) * 0.045;
    float glow = exp(-r * 1.35);
    vec3 c = mix(deep, base, smoothstep(0.16, 0.50, v));
    float milk = smoothstep(0.40, 0.66, v + 0.10 * glow);
    c = mix(c, swirl, milk * (0.55 + 0.45 * glow));
    float vein = pow(max(0.0, 1.0 - abs(v - 0.545) * 12.0), 2.4);
    c = mix(c, accent, vein * (0.12 + 0.50 * glow));
    c = mix(c, accent, milk * milk * glow * glow * 0.20);
    return mix(c, deep, smoothstep(0.50, 1.30, length(uv * vec2(0.8, 1.1) - vec2(0.12, -0.04))) * 0.65);
}
