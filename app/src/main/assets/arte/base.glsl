#version 300 es
precision highp float;
uniform vec2 size;
uniform float time;
uniform vec3 deep;
uniform vec3 base;
uniform vec3 hueA;
uniform vec3 hueB;
uniform vec3 hueC;
uniform vec3 hueD;
uniform float dark;
uniform float veil;
uniform float side;
out vec4 color;
float hash(vec2 p) { p = fract(p * vec2(123.34, 345.45)); p += dot(p, p + 34.345); return fract(p.x * p.y); }
float noise(vec2 p) {
    vec2 i = floor(p); vec2 f = fract(p); vec2 u = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
    return mix(mix(hash(i), hash(i + vec2(1, 0)), u.x), mix(hash(i + vec2(0, 1)), hash(i + vec2(1, 1)), u.x), u.y);
}
float fbm(vec2 p) { float v = 0.0; float a = 0.5; for (int i = 0; i < 3; i++) { v += a * noise(p); p = p * 2.03 + vec2(17.1, 9.2); a *= 0.5; } return v; }
mat2 turn(float a) { float c = cos(a); float s = sin(a); return mat2(c, -s, s, c); }
vec3 paint(vec2 at);
void main() {
    vec2 at = vec2(gl_FragCoord.x, size.y - gl_FragCoord.y);
    vec3 c = paint(at);
    // O véu que garante a leitura já sai pintado aqui: mais forte embaixo e do lado do relógio.
    vec2 uv = at / size;
    float low = uv.y < 0.42 ? mix(0.55, 0.42, uv.y / 0.42) : mix(0.42, 1.75, (uv.y - 0.42) / 0.58);
    c = mix(c, deep, min(veil * low, 0.94));
    float x = side > 0.5 ? 1.0 - uv.x : uv.x;
    c = mix(c, deep, veil * 0.85 * clamp(1.0 - x / 0.6, 0.0, 1.0));
    // Um grão menor que um tom de cor desfaz as faixas que os degradês costumam mostrar na TV.
    float g = hash(at + 0.5) + hash(at * 1.37 + 7.1) - 1.0;
    color = vec4(c + g / 255.0, 1.0);
}
