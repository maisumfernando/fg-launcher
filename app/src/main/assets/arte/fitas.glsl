// Fitas largas que ondulam juntas, cada uma de uma cor.
vec3 paint(vec2 at) {
    vec2 uv = (at - 0.5 * size) / size.y; float t = time * 0.10;
    vec3 c = mix(mix(base, vec3(1), 0.4 * (1.0 - dark)), mix(base, hueA, 0.22), smoothstep(-0.6, 0.7, uv.y));
    vec2 p = uv * turn(-0.34);
    float px = 1.1 / size.y;
    for (int i = 0; i < 6; i++) {
        float f = float(i);
        float bend = 0.115 * sin(p.x * 1.55 + f * 0.42 + t) + 0.050 * sin(p.x * 3.4 - f * 0.65 - t * 1.4);
        float slope = 0.178 * cos(p.x * 1.55 + f * 0.42 + t) + 0.170 * cos(p.x * 3.4 - f * 0.65 - t * 1.4);
        float n = 1.0 / sqrt(1.0 + slope * slope);
        float mid = 0.02 + (f - 2.5) * 0.135 + bend;
        float wide = 0.077 + 0.016 * sin(p.x * 1.2 + f * 1.7 - t * 0.8);
        float d = (abs(p.y - mid) - wide) * n;
        vec3 ink = i == 0 ? hueC : i == 1 ? hueB : i == 2 ? hueA : i == 3 ? hueD : i == 4 ? hueC : hueA;
        float across = (p.y - mid) / wide;
        float drop = (p.y - mid - wide) * n;
        c = mix(c, deep * mix(0.72, 0.3, dark), mix(0.17, 0.40, dark) * exp(-max(drop, 0.0) * 30.0) * step(0.0, drop));
        float sheen = 0.5 + 0.5 * cos(slope * 5.0 + 0.6);
        vec3 face = mix(ink * mix(0.93, 0.74, dark), mix(ink, vec3(1), mix(0.42, 0.16, dark)), sheen * 0.75);
        face = mix(face, mix(ink, vec3(1), 0.5), 0.30 * smoothstep(-0.72, -1.0, across));
        c = mix(c, face, smoothstep(px, -px, d));
    }
    return c;
}
