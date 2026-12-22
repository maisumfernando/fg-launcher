// Um degradê limpo: luz alta de um lado, sombra do outro.
vec3 paint(vec2 at) {
    vec2 uv = at / size;
    float d = length((uv - vec2(0.90, 0.06)) * vec2(1.30, 1.0));
    vec3 c = mix(base, deep, smoothstep(0.05, 1.10, uv.y * 0.75 + (1.0 - uv.x) * 0.40));
    c = mix(c, swirl, exp(-d * 2.0) * 0.90);
    c = mix(c, accent, exp(-d * 4.6) * 0.34);
    return mix(c, swirl, exp(-length((uv - vec2(0.06, 1.08)) * vec2(1.0, 1.7)) * 2.8) * 0.38);
}
