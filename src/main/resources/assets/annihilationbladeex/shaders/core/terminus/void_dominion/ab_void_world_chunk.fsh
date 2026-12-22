#version 150

#moj_import <annihilationbladeex:ab_chunk_fog_compat.glsl>

// 单 Pass 原版区块蓝图覆写片元着色器（Track A；直接消费真实 Normal 与 UV2 光照）
uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform vec4 FogColor;

uniform vec4 VoidDome;   // xyz = 相机相对球心, w = outerR
uniform vec4 VoidWave;   // x = voidR, y = frontR, z = restoreR, w = weight
uniform vec4 VoidOrigin; // xyz = camMod16, w = phase
uniform vec4 VoidMeta;   // x = alphaCutoff, y = isTranslucent, z = timeSec, w = reserved

in float vertexDistance;
in vec4 vertexColor;
in vec2 texCoord0;
in vec3 vNormal;
in vec3 vRelPos;
in vec3 vWorldMod;
in float vLightLuma;

out vec4 fragColor;

float chunkGrid2(vec2 uv, vec2 ddx, vec2 ddy, float linePx, float minW) {
    vec2 deriv = max(vec2(length(vec2(ddx.x, ddy.x)), length(vec2(ddx.y, ddy.y))), vec2(1.0e-5));
    vec2 targetW = max(deriv * linePx, vec2(minW));
    vec2 drawW = clamp(targetW, deriv, vec2(0.5));
    vec2 aa = deriv * 1.45;
    vec2 gUv = 1.0 - abs(fract(uv) * 2.0 - 1.0);
    vec2 g = smoothstep(drawW + aa, drawW - aa, gUv);
    g *= clamp(targetW / drawW, 0.0, 1.0);
    return max(g.x, g.y);
}

float chunkLine1(float c, float dx, float dy, float linePx, float minW) {
    float deriv = max(length(vec2(dx, dy)), 1.0e-5);
    float targetW = max(deriv * linePx, minW);
    float drawW = clamp(targetW, deriv, 0.5);
    float aa = deriv * 1.45;
    float g = smoothstep(drawW + aa, drawW - aa, 1.0 - abs(fract(c) * 2.0 - 1.0));
    return g * clamp(targetW / drawW, 0.0, 1.0);
}

void main() {
    vec3 an = abs(vNormal);
    vec2 triUv = (an.y >= an.x && an.y >= an.z) ? vWorldMod.xz : ((an.x >= an.z) ? vWorldMod.zy : vWorldMod.xy);
    vec2 ddx = (an.y >= an.x && an.y >= an.z) ? dFdx(vWorldMod.xz) : ((an.x >= an.z) ? dFdx(vWorldMod.zy) : dFdx(vWorldMod.xy));
    vec2 ddy = (an.y >= an.x && an.y >= an.z) ? dFdy(vWorldMod.xz) : ((an.x >= an.z) ? dFdy(vWorldMod.zy) : dFdy(vWorldMod.xy));
    float dyDx = dFdx(vWorldMod.y);
    float dyDy = dFdy(vWorldMod.y);

    vec4 tex = texture(Sampler0, texCoord0);
    vec4 color = tex * vertexColor * ColorModulator;
    if (VoidMeta.x > 0.001 && color.a < VoidMeta.x) {
        discard;
    }

    float dist = length(vRelPos - VoidDome.xyz);
    float outerR = VoidDome.w;
    float weight = VoidWave.w;
    if (dist >= outerR + 0.15 || weight <= 0.005) {
        fragColor = linear_fog(color, vertexDistance, FogStart, FogEnd, FogColor);
        return;
    }

    float voidR = VoidWave.x;
    float restoreR = VoidWave.z;
    float phase = VoidOrigin.w;
    float inVoid = (phase > 3.5) ? 1.0 : ((voidR > 0.05) ? (1.0 - smoothstep(voidR - 0.14, voidR + 0.14, dist)) : 0.0);
    float restored = (phase > 3.5 && restoreR > 0.05) ? (1.0 - smoothstep(restoreR - 0.18, restoreR + 0.18, dist)) : 0.0;
    float bpMask = inVoid * (1.0 - restored) * weight * (1.0 - smoothstep(outerR - 0.15, outerR, dist));

    if (bpMask <= 0.005) {
        fragColor = linear_fog(color, vertexDistance, FogStart, FogEnd, FogColor);
        return;
    }

    float g1  = chunkGrid2(triUv, ddx, ddy, 0.72, 0.006);
    float g4  = chunkGrid2(triUv * 0.25, ddx * 0.25, ddy * 0.25, 0.95, 0.0032);
    float g16 = chunkGrid2(triUv * 0.0625, ddx * 0.0625, ddy * 0.0625, 1.25, 0.0018);
    float contour = chunkLine1(vWorldMod.y * 0.5, dyDx * 0.5, dyDy * 0.5, 0.85, 0.006) * (1.0 - an.y);

    // 真实方块面法线驱动的 45° 零噪声 CAD 排线（含 UV2 光照阴影调制）
    float hNS = chunkLine1((triUv.x + triUv.y) * 3.0, (ddx.x + ddx.y) * 3.0, (ddy.x + ddy.y) * 3.0, 0.58, 0.008) * an.z;
    float hEW = chunkLine1((triUv.x - triUv.y) * 4.0, (ddx.x - ddx.y) * 4.0, (ddy.x - ddy.y) * 4.0, 0.62, 0.008) * an.x;
    float shade = 0.55 + 0.45 * (1.0 - clamp(vLightLuma, 0.0, 1.0));
    float hatch = (hNS * 0.22 + hEW * 0.34) * shade;

    // 树叶/草丛 cutout 与水体/玻璃 translucent 专属极简表现
    float ink = max(max(g1 * 0.28, g4 * 0.56), max(g16 * 0.92, contour * 0.44));
    ink = max(ink, hatch);
    if (VoidMeta.y > 0.5) {
        // 半透明水/玻璃：清透暗黑晶面 + 极细波纹/边框线
        float ripple = chunkLine1((triUv.x + triUv.y) * 1.5 + VoidMeta.z * 0.35, (ddx.x + ddx.y) * 1.5, (ddy.x + ddy.y) * 1.5, 0.5, 0.005);
        ink = max(g1 * 0.48, ripple * 0.24);
        color.a = mix(color.a, clamp(0.42 + ink * 0.48, 0.0, 0.92), bpMask);
    }

    vec3 bpRgb = mix(vec3(0.012), vec3(0.98, 0.985, 0.99), clamp(ink, 0.0, 1.0));
    color.rgb = mix(color.rgb, bpRgb, bpMask);
    vec4 effFog = mix(FogColor, vec4(0.008, 0.0085, 0.009, FogColor.a), bpMask);
    fragColor = linear_fog(color, vertexDistance, FogStart, FogEnd, effFog);
}
