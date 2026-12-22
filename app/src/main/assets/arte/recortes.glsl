// Papéis coloridos recortados, um sobre o outro, girando devagar.
float flower(vec2 p, float r, float n, float k, float spin) {
    float a = atan(p.y, p.x) + spin; float l = length(p);
    float e = r * (1.0 + k * cos(a * n)); float s = r * k * n * sin(a * n) / max(e, 0.001);
    return (l - e) / sqrt(1.0 + s * s);
}
float pill(vec2 p, vec2 b, float r) { vec2 q = abs(p) - b + r; return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r; }
void sheet(inout vec3 c, float d, float shade, vec3 ink, vec2 uv, float px) {
    c = mix(c, deep * mix(0.70, 0.35, dark), mix(0.20, 0.42, dark) * exp(-max(shade, 0.0) * 16.0) * step(0.0, d + px));
    float lit = clamp(0.5 - d * 1.6, 0.0, 1.0);
    vec3 face = mix(ink, mix(ink, vec3(1), mix(0.32, 0.12, dark)), smoothstep(0.55, -0.55, uv.y) * 0.75);
    face = mix(face * mix(0.97, 0.90, dark), face, lit);
    c = mix(c, face, smoothstep(px, -px, d));
}
vec3 paint(vec2 at) {
    vec2 uv = (at - 0.5 * size) / size.y; float px = 0.75 / size.y; float t = time;
    vec3 c = mix(base, mix(base, hueA, 0.30), smoothstep(0.7, -0.6, uv.y + uv.x * 0.25));
    vec2 o = vec2(0.012, -0.020);
    vec2 p = uv - vec2(0.80 + 0.015 * sin(t * 0.09), -0.42 + 0.012 * cos(t * 0.07));
    sheet(c, flower(p, 0.46, 9.0, 0.055, t * 0.018), flower(p + o, 0.46, 9.0, 0.055, t * 0.018), hueC, uv, px);
    p = (uv - vec2(0.36 + 0.02 * cos(t * 0.06), -0.34 + 0.014 * sin(t * 0.08))) * turn(0.62 + 0.05 * sin(t * 0.05));
    sheet(c, pill(p, vec2(0.30, 0.105), 0.105), pill(p + o * turn(0.62), vec2(0.30, 0.105), 0.105), hueB, uv, px);
    p = uv - vec2(0.70 + 0.014 * cos(t * 0.05), 0.16 + 0.016 * sin(t * 0.06));
    sheet(c, flower(p, 0.27, 5.0, 0.15, -t * 0.022), flower(p + o, 0.27, 5.0, 0.15, -t * 0.022), hueA, uv, px);
    p = uv - vec2(0.12 + 0.016 * sin(t * 0.055), 0.50 + 0.012 * cos(t * 0.05));
    sheet(c, flower(p, 0.31, 7.0, 0.075, t * 0.016), flower(p + o, 0.31, 7.0, 0.075, t * 0.016), hueD, uv, px);
    p = uv - vec2(-0.86 + 0.012 * cos(t * 0.06), 0.40 + 0.015 * sin(t * 0.05));
    sheet(c, flower(p, 0.24, 4.0, 0.13, t * 0.02), flower(p + o, 0.24, 4.0, 0.13, t * 0.02), hueC, uv, px);
    p = uv - vec2(-0.62 + 0.012 * sin(t * 0.045), -0.56 + 0.012 * cos(t * 0.06));
    sheet(c, flower(p, 0.22, 12.0, 0.04, -t * 0.02), flower(p + o, 0.22, 12.0, 0.04, -t * 0.02), hueD, uv, px);
    return c;
}
