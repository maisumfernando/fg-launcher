package com.fglauncher.app.ui

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import com.fglauncher.app.core.Motion
import com.fglauncher.app.core.k
import com.fglauncher.app.theme.Fg
import kotlin.math.cos
import kotlin.math.sin

data class Living(val id: String, val name: String, val note: String)

val livings = listOf(
    Living("crema", k("Crema"), k("Leite girando devagar no café")),
    Living("dunas", k("Dunas"), k("Areia em camadas, luz baixa")),
    Living("aurora", k("Aurora"), k("Cortinas de luz no escuro")),
    Living("lanternas", k("Lanternas"), k("Luzes fora de foco, à deriva")),
)

/**
 * Fundos desenhados na hora pela placa de vídeo, nas cores do tema. Rodam a um terço da resolução e a 30 quadros: a
 * forma é macia, então a diferença não se vê, mas a TV agradece.
 */
@Composable
fun LivingArt(id: String, modifier: Modifier = Modifier, moving: Boolean = true) {
    val animate = moving && Fg.conf.motion != Motion.REDUCED
    var time by remember { mutableFloatStateOf(40f) }
    if (animate) LaunchedEffect(Unit) {
        var last = withFrameNanos { it }
        while (true) withFrameNanos { now -> if (now - last > 30_000_000L) { time += (now - last) / 1e9f; last = now } }
    }
    val c = Fg.c
    BoxWithConstraints(modifier) {
        val scale = 3f
        val low = Modifier.requiredSize(maxWidth / scale, maxHeight / scale).align(androidx.compose.ui.AbsoluteAlignment.TopLeft).graphicsLayer { scaleX = scale; scaleY = scale; transformOrigin = TransformOrigin(0f, 0f); compositingStrategy = CompositingStrategy.Offscreen }
        if (Build.VERSION.SDK_INT >= 33) ShaderArt(id, low, { time }, c.deep, c.base, c.swirl, c.accent) else BlobArt(low, { time }, c.deep, c.swirl, c.accent, c.second)
    }
}

@RequiresApi(33)
@Composable
private fun ShaderArt(id: String, modifier: Modifier, time: () -> Float, deep: Color, base: Color, swirl: Color, accent: Color) {
    val shader = remember(id) { RuntimeShader(HEAD + (BODY[id] ?: BODY.getValue("crema"))) }
    val brush = remember(shader) { ShaderBrush(shader) }
    Canvas(modifier) {
        shader.setFloatUniform("size", size.width, size.height)
        shader.setFloatUniform("time", time())
        shader.setColorUniform("deep", deep.toArgb())
        shader.setColorUniform("base", base.toArgb())
        shader.setColorUniform("swirl", swirl.toArgb())
        shader.setColorUniform("accent", accent.toArgb())
        drawRect(brush)
    }
}

/** Para Android 12 e anteriores, sem sombreadores: manchas de luz em órbita. */
@Composable
private fun BlobArt(modifier: Modifier, time: () -> Float, deep: Color, swirl: Color, accent: Color, second: Color) = Canvas(modifier) {
    drawRect(deep)
    val t = time() * 0.05f
    fun blob(x: Float, y: Float, r: Float, c: Color) = drawRect(Brush.radialGradient(listOf(c, Color.Transparent), Offset(size.width * x, size.height * y), size.width * r))
    blob(0.70f + 0.10f * sin(t), 0.25f + 0.10f * cos(t * 1.3f), 0.62f, swirl)
    blob(0.25f + 0.12f * cos(t * 0.8f), 0.85f + 0.08f * sin(t), 0.55f, swirl.copy(alpha = 0.7f))
    blob(0.85f + 0.06f * cos(t * 1.7f), 0.75f, 0.34f, accent.copy(alpha = 0.22f))
    blob(0.45f, 0.10f + 0.06f * sin(t * 1.1f), 0.30f, second.copy(alpha = 0.12f))
}

private const val HEAD = """
uniform float2 size;
uniform float time;
layout(color) uniform half4 deep;
layout(color) uniform half4 base;
layout(color) uniform half4 swirl;
layout(color) uniform half4 accent;
float hash(float2 p) { p = fract(p * float2(123.34, 345.45)); p += dot(p, p + 34.345); return fract(p.x * p.y); }
float noise(float2 p) {
    float2 i = floor(p); float2 f = fract(p); float2 u = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + float2(1, 0)), u.x), mix(hash(i + float2(0, 1)), hash(i + float2(1, 1)), u.x), u.y);
}
float fbm(float2 p) { float v = 0.0; float a = 0.5; for (int i = 0; i < 3; i++) { v += a * noise(p); p = p * 2.03 + float2(17.1, 9.2); a *= 0.5; } return v; }
"""

private val BODY = mapOf(
    "crema" to """
half4 main(float2 p) {
    float2 uv = (p - 0.5 * size) / size.y;
    float t = time * 0.045;
    float2 c = uv - float2(0.42, -0.12);
    float r = length(c);
    float turn = 2.6 * exp(-r * 1.7) + t * 1.6;
    float2 s = float2(c.x * cos(turn) - c.y * sin(turn), c.x * sin(turn) + c.y * cos(turn));
    float2 q = float2(fbm(s * 1.9 + t), fbm(s * 1.9 + float2(5.2, 1.3) - t));
    float v = fbm(s * 1.6 + q * 2.1);
    half3 col = mix(deep.rgb, base.rgb, half(smoothstep(0.18, 0.50, v)));
    col = mix(col, swirl.rgb, half(smoothstep(0.42, 0.72, v) * 0.95));
    float vein = pow(max(0.0, 1.0 - abs(v - 0.58) * 11.0), 2.2);
    col = mix(col, accent.rgb, half(vein * (0.20 + 0.42 * exp(-r * 1.9))));
    col = mix(col, deep.rgb, half(smoothstep(0.55, 1.35, length(uv * float2(0.8, 1.1))) * 0.55));
    return half4(col, 1);
}""",
    "dunas" to """
half4 main(float2 p) {
    float2 uv = p / size;
    float t = time * 0.02;
    float sun = exp(-length((uv - float2(0.72, 0.26)) * float2(1.7, 1.0)) * 3.4);
    half3 col = mix(base.rgb, swirl.rgb, half(uv.y * 0.75));
    col = mix(col, accent.rgb, half(sun * 0.62));
    for (int i = 0; i < 5; i++) {
        float f = float(i);
        float crest = 0.36 + f * 0.125 + 0.10 * noise(float2(uv.x * (1.5 + f * 0.35) + f * 7.3 + t * (1.0 + f * 0.5), f)) + 0.018 * sin(uv.x * 7.0 + f * 2.0 + t * 3.0);
        float in_ = smoothstep(crest, crest + 0.004, uv.y);
        float light = exp(-(uv.y - crest) * (9.0 - f)) * (0.55 - f * 0.07);
        half3 sand = mix(mix(swirl.rgb, deep.rgb, half(0.30 + f * 0.15)), accent.rgb, half(light * 0.62));
        col = mix(col, sand, half(in_));
    }
    return half4(col, 1);
}""",
    "aurora" to """
half4 main(float2 p) {
    float2 uv = p / size;
    float t = time * 0.06;
    half3 col = mix(deep.rgb, base.rgb, half(uv.y));
    float star = step(0.9965, hash(floor(p * 1.0))) * (0.4 + 0.6 * noise(p * 0.4 + time)) * (1.0 - uv.y);
    for (int i = 0; i < 3; i++) {
        float f = float(i);
        float x = uv.x * (1.4 + f * 0.5) + 0.35 * fbm(float2(uv.x * 2.0 + t, f * 4.0 + t * 0.6));
        float line = 0.30 + f * 0.11 + 0.17 * sin(x * 3.1 + t * (1.2 - f * 0.3) + f * 2.1);
        float d = line - uv.y;
        float curtain = smoothstep(0.0, 0.03, d + 0.02) * exp(-max(d, 0.0) * (6.5 - f)) + exp(-abs(d) * 38.0) * 0.55;
        float rays = 0.55 + 0.45 * noise(float2(x * 19.0 + t * 2.0, f));
        col += mix(swirl.rgb, accent.rgb, half(0.35 + 0.3 * f)) * half(curtain * rays * (0.52 - f * 0.12));
    }
    col += half3(half(star * 0.6));
    return half4(col, 1);
}""",
    "lanternas" to """
half4 main(float2 p) {
    float2 uv = (p - 0.5 * size) / size.y;
    half3 col = mix(base.rgb, deep.rgb, half(smoothstep(-0.5, 0.6, uv.y)));
    for (int i = 0; i < 16; i++) {
        float f = float(i);
        float a = hash(float2(f, 1.7)); float b = hash(float2(f, 9.1)); float s = hash(float2(f, 4.4));
        float2 at = float2((a - 0.5) * 2.1 + 0.07 * sin(time * 0.11 * (0.4 + b) + f), fract(b + time * 0.006 * (0.5 + s)) * -1.5 + 0.75);
        float r = 0.035 + 0.11 * s * s;
        float d = length(uv - at);
        float disc = smoothstep(r, r * 0.86, d) * (0.45 + 0.55 * smoothstep(r * 0.5, r, d));
        float blink = 0.55 + 0.45 * sin(time * 0.25 * (0.5 + a) + f * 3.0);
        col += mix(swirl.rgb, accent.rgb, half(a)) * half(disc * blink * 0.34 + exp(-d * 9.0) * 0.045);
    }
    return half4(col, 1);
}""",
)
