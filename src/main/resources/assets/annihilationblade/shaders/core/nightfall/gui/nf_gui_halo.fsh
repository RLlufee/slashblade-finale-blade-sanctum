#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>

// 魔龙夜陨快捷栏/背包深渊双龙圣环底层片元着色器（预乘 Alpha，深黑曜暗底衬压住浅灰背包格防发白）
// Sampler0 = 128x128 nf_gui_dragon_halo_mask.png（R=双龙星环, G=外圈8龙珠, B=环形底衬, A=径向边界）
uniform sampler2D Sampler0;
uniform sampler3D Noise3D;

uniform float StTime;
uniform vec4 HaloParams; // x=formProgress(0/0.5/1), y=energyScale, z=hasMaskTex(>0.5), w=hasNoise3D(>0.5)

in vec2 texCoord0;

out vec4 fragColor;

float hHash21(vec2 p) {
    p = mod(p, 4096.0);
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

float hVnoise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float a = hHash21(i);
    float b = hHash21(i + vec2(1.0, 0.0));
    float c = hHash21(i + vec2(0.0, 1.0));
    float d = hHash21(i + vec2(1.0, 1.0));
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

float hFbm(vec2 p) {
    float v = 0.0;
    float a = 0.5;
    for (int i = 0; i < 3; i++) {
        v += a * hVnoise(p);
        p = p * 2.03 + vec2(4.1, 2.7);
        a *= 0.5;
    }
    return v;
}

mat2 rot2(float a) {
    float c = cos(a);
    float s = sin(a);
    return mat2(c, -s, s, c);
}

void main() {
    vec2 p = texCoord0 * 2.0 - vec2(1.0);
    float r = length(p);
    if (r >= 1.0) {
        discard;
    }

    float form = stSaturate(HaloParams.x);
    float energy = max(HaloParams.y, 0.25);
    float hasMask = HaloParams.z;

    float t12 = smoothstep(0.14, 0.46, form);
    float t23 = smoothstep(0.54, 0.86, form);

    float spinSpeed = mix(mix(1.05, 1.55, t12), 2.15, t23);
    vec2 pRot = rot2(StTime * spinSpeed) * p;
    vec2 pCnt = rot2(-StTime * (spinSpeed * 0.78)) * p;

    vec2 maskUv = clamp(pRot * 0.56 + vec2(0.5), vec2(0.004), vec2(0.996));
    vec4 mask = (hasMask > 0.5) ? textureLod(Sampler0, maskUv, 0.0) : vec4(0.0);

    float ang = stSafeAtan(p.y, p.x);
    float angRot = stSafeAtan(pRot.y, pRot.x);

    // 高速反向暗星云旋流与绕环流光追波
    float wA = hFbm(pCnt * 2.6 + vec2(StTime * 0.78, -StTime * 0.65));
    float wB = hFbm(p * 3.8 - vec2(StTime * 0.64, StTime * 0.88) + vec2(wA * 1.05));
    float nebula = smoothstep(0.24, 0.80, wA * 0.58 + wB * 0.42);

    float outerFade = 1.0 - smoothstep(0.76, 0.99, r);

    // 1. 黑曜暗底盘：压低 MC 浅灰槽位底色，使亮紫/熔金/古金圣环与外焰轮廓在亮底保持清晰反差
    float shrineDisc = (1.0 - smoothstep(0.56, 0.96, r)) * 0.90;
    float maskDark = mask.b * mask.a * 0.78;

    // 2. 镂空双龙圣环（R 通道）+ 反向高速流星追光双环
    float dragonLine = stSafePow(stSaturate(mask.r), 1.25) * mask.a;
    float sweepWave = 0.62 + 0.48 * stSafePow(0.5 + 0.5 * sin(angRot * 2.0 - StTime * 5.6 + wA * 2.0), 2.0);
    float innerRuneRing = exp(-pow((r - 0.68) / 0.024, 2.0)) * (0.38 + 0.62 * wB) * outerFade;
    float outerRuneRing = exp(-pow((r - 0.84) / 0.018, 2.0)) * (0.28 + 0.72 * stSafePow(0.5 + 0.5 * sin(ang * 4.0 + StTime * 6.4), 2.0)) * outerFade;

    // 3. 外圈 8 颗龙珠逐颗轮闪跑马脉冲核（G 通道）
    float orbPulse = 0.48 + 0.64 * stSafePow(0.5 + 0.5 * sin(StTime * 7.2 - angRot * 4.0), 2.2);
    float dragonOrbs = stSafePow(stSaturate(mask.g), 1.18) * mask.a * orbPulse;

    // 4. 对角星芒与脉动暗焰环冠
    float coronaRing = exp(-pow((r - 0.76) / 0.14, 2.0)) * nebula * outerFade;
    float diagA = exp(-abs(p.x - p.y) * 20.0) * exp(-abs(p.x + p.y) * 2.4);
    float diagB = exp(-abs(p.x + p.y) * 20.0) * exp(-abs(p.x - p.y) * 2.4);
    float cornerRays = (diagA + diagB) * smoothstep(0.46, 0.68, r) * outerFade * (0.58 + 0.46 * sin(StTime * 5.8));

    // 受控三态高饱和色板（在浅灰格上保持暗底衬与浓色发光）
    vec3 f1Dark  = vec3(0.010, 0.005, 0.032);
    vec3 f1Ring  = vec3(0.32, 0.06, 1.38);
    vec3 f1Orb   = vec3(0.18, 0.92, 1.65);
    vec3 f1Flame = vec3(0.18, 0.24, 1.18);

    vec3 f2Dark  = vec3(0.026, 0.006, 0.002);
    vec3 f2Ring  = vec3(1.38, 0.34, 0.010);
    vec3 f2Orb   = vec3(1.85, 1.02, 0.10);
    vec3 f2Flame = vec3(1.05, 0.16, 0.008);

    vec3 f3Dark  = vec3(0.014, 0.003, 0.032);
    vec3 f3Ring  = vec3(0.46, 0.028, 1.52);
    vec3 f3Orb   = vec3(1.78, 0.88, 0.025);
    vec3 f3Flame = vec3(0.30, 0.02, 1.18);

    vec3 darkCol  = mix(mix(f1Dark,  f2Dark,  t12), f3Dark,  t23);
    vec3 ringCol  = mix(mix(f1Ring,  f2Ring,  t12), f3Ring,  t23);
    vec3 orbCol   = mix(mix(f1Orb,   f2Orb,   t12), f3Orb,   t23);
    vec3 flameCol = mix(mix(f1Flame, f2Flame, t12), f3Flame, t23);
    vec3 trimCol  = mix(orbCol, vec3(1.75, 0.84, 0.025), t23);

    vec3 hdrLin = ringCol * (dragonLine * 0.62 * sweepWave + innerRuneRing * 0.34)
                + orbCol * (dragonOrbs * 0.68 + cornerRays * 0.36)
                + trimCol * (outerRuneRing * 0.38)
                + flameCol * (coronaRing * 0.34);
    hdrLin *= energy;

    float absorbAlpha = stSaturate(max(shrineDisc, max(maskDark, coronaRing * 0.62)) * outerFade);
    float emitVis = stSaturate((dragonLine + dragonOrbs + innerRuneRing + outerRuneRing + coronaRing + cornerRays) * 0.85);
    if (absorbAlpha <= 0.005 && emitVis <= 0.005) {
        discard;
    }

    vec3 glowSrgb = stLinearToSrgb(stAgxToneMap(hdrLin)) * emitVis;
    float glowLuma = max(glowSrgb.r, max(glowSrgb.g, glowSrgb.b));
    float outAlpha = stSaturate(max(absorbAlpha, glowLuma * 0.88));
    vec3 outRgb = darkCol * outAlpha + glowSrgb;
    fragColor = vec4(stSanitize(outRgb), outAlpha);
}
