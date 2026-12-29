#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>

// 魔龙夜陨物品图标轮廓 SDF 流焰、边框内沿灼光与本体贴身特效片元着色器（单批次预乘混合）
// Sampler0=nf_vfx_ink_flame, Sampler1=nf_vfx_lightning_arc, Sampler2=nf_vfx_dragon_rune_ring,
// Sampler3=nf_vfx_void_claw_rift, Sampler4=512x512 四通道图标轮廓有向距离场(nf_icon_sdf), Noise3D=GL_TEXTURE12
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform sampler2D Sampler2;
uniform sampler2D Sampler3;
uniform sampler2D Sampler4;
uniform sampler3D Noise3D;

uniform vec4 ColorModulator;
uniform float StTime;
uniform vec4 AuraPhase; // x=formProgress(0一态, 0.5二态, 1三态), y=isGui(>0.5), z=energyScale, w=hasNoise3D(>0.5)
uniform vec4 AuraSdf;   // x=hasIconSdf(>0.5), y=variant(0完整/1无鞘/2断刀), z=rimScale, w=inwardSearScale

in vec4 vColor;
in vec2 vUv;

out vec4 fragColor;

float hash21(vec2 p) {
    p = mod(p, 4096.0);
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

vec2 hash22(vec2 p) {
    return vec2(hash21(p), hash21(p + vec2(17.31, 41.19)));
}

mat2 rot2d(float a) {
    float c = cos(a);
    float s = sin(a);
    return mat2(c, -s, s, c);
}

vec4 sampleAuraNoise(vec3 p, float hasTex) {
    if (hasTex > 0.5) {
        return textureLod(Noise3D, p, 0.0);
    }
    float n1 = stNoise3(p * 2.5);
    float n2 = stNoise3(p * 5.0 + vec3(2.3, 1.7, 3.1));
    return vec4(n1, n2, fract(n1 * 1.93 + n2), n1 * 0.55 + n2 * 0.45);
}

float vnoise2(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float a = hash21(i);
    float b = hash21(i + vec2(1.0, 0.0));
    float c = hash21(i + vec2(0.0, 1.0));
    float d = hash21(i + vec2(1.0, 1.0));
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

float fbm2(vec2 p) {
    float v = 0.0;
    float a = 0.5;
    for (int i = 0; i < 4; i++) {
        v += a * vnoise2(p);
        p = p * 2.02 + vec2(7.13, 3.19);
        a *= 0.5;
    }
    return v;
}

// 解析平滑高速域扭曲流焰标量场（融入低频手绘水墨焰笔触）
float sampleLiquidFlameField(vec2 objPos, float t, float hasNoise, float seed) {
    vec2 q = objPos * 0.026;
    vec2 fl = vec2(seed * 0.7 + sin(t * 2.1) * 0.35, t * 2.95);
    float w1 = vnoise2(q * 0.95 - fl * 0.56);
    float w2 = vnoise2(q * 0.95 + vec2(4.1, 2.7) - fl * 0.52);
    vec2 dq = q + (vec2(w1, w2) - vec2(0.5)) * 1.50 - fl;
    float n1 = fbm2(vec2(dq.x * 1.15, dq.y * 0.58));
    float n2 = fbm2(dq * 2.10 + vec2(3.3, -t * 1.65));
    float inkTex = textureLod(Sampler0, vec2(fract(dq.x * 0.45 + seed), clamp(fract(dq.y * 0.45), 0.02, 0.98)), 0.0).g;
    return smoothstep(0.18, 0.82, n1 * 0.64 + n2 * 0.24 + inkTex * 0.12);
}

// 4 芒微星闪烁核（复现高对比外焰悬浮细星尘）
float sparkleField(vec2 objPos, float cellSize, float density, float t, float seed, out float starHue) {
    vec2 cell = floor(objPos / cellSize);
    float h = hash21(cell + vec2(seed * 19.3, 7.1));
    starHue = hash21(cell + vec2(31.7, seed * 11.3));
    if (h > density) {
        return 0.0;
    }
    vec2 center = (cell + vec2(0.22) + vec2(0.56) * hash22(cell + vec2(seed * 5.7, 13.9))) * cellSize;
    vec2 dv = objPos - center;
    float sz = cellSize * (0.28 + 0.26 * hash21(cell + vec2(2.9, 11.1)));
    float tw = stSafePow(0.5 + 0.5 * sin(t * (2.8 + 4.4 * h) + h * 47.0), 3.0);
    float dotCore = exp(-dot(dv, dv) / max(sz * sz * 0.10, 0.08));
    float crossRay = exp(-abs(dv.x) / max(sz * 0.09, 0.08)) * exp(-abs(dv.y) / max(sz * 0.82, 0.2))
                   + exp(-abs(dv.y) / max(sz * 0.09, 0.08)) * exp(-abs(dv.x) / max(sz * 0.82, 0.2));
    return (dotCore * 1.15 + crossRay * 0.85) * tw;
}

// 三态专属悬浮空间碎晶微片（用于三态终焉外缘虚空碎裂与色散棱光）
void shatteredShardField(vec2 objPos, float dO, float t, out float bodyOut, out float rimOut, out float shardTone) {
    bodyOut = 0.0;
    rimOut = 0.0;
    shardTone = 0.0;
    float band = smoothstep(1.8, 6.5, dO) * (1.0 - smoothstep(16.0, 29.0, dO));
    if (band <= 0.01) {
        return;
    }
    float G = 15.5;
    vec2 driftPos = objPos - vec2(0.0, t * 7.5);
    vec2 cell = floor(driftPos / G);
    for (int yy = -1; yy <= 1; yy++) {
        for (int xx = -1; xx <= 1; xx++) {
            vec2 c = cell + vec2(float(xx), float(yy));
            float h = hash21(c + vec2(43.1, 19.7));
            if (h > 0.34) {
                continue;
            }
            vec2 ctr = (c + vec2(0.24) + vec2(0.52) * hash22(c + vec2(8.3, 27.1))) * G;
            float sz = (2.1 + 2.4 * hash21(c + vec2(3.7, 9.2))) * (1.0 - smoothstep(12.0, 28.0, dO) * 0.45);
            vec2 lp = rot2d(t * (0.7 + h * 1.8) * (h > 0.17 ? 1.0 : -1.0) + h * 6.283) * (driftPos - ctr);
            // 菱楔形晶体轮廓（长宽比 1 : 0.56）
            float diamondD = (abs(lp.x) / (sz * 0.56) + abs(lp.y) / sz) - 1.0;
            float body = (1.0 - smoothstep(-0.18, 0.06, diamondD)) * band;
            float rim = (1.0 - smoothstep(0.0, 0.24, abs(diamondD + 0.05))) * band;
            if (body > bodyOut) {
                bodyOut = body;
                shardTone = hash21(c + vec2(61.3, 4.9));
            }
            rimOut = max(rimOut, rim);
        }
    }
}

float decodeVariantSdf(vec4 s, float variantCode) {
    float raw = (variantCode < 0.35) ? s.r : ((variantCode < 0.75) ? s.b : s.a);
    return raw * 64.0 - 16.0;
}

void main() {
    float mode = vColor.r;
    float auxParam = vColor.g;
    float power = max(vColor.b, 0.05);
    float alphaIn = stSaturate(vColor.a);
    if (alphaIn <= 0.004) {
        discard;
    }

    float form = stSaturate(AuraPhase.x);
    float energy = max(AuraPhase.z, 0.2);
    float hasNoise = AuraPhase.w;
    float hasSdf = AuraSdf.x;
    float variantCode = AuraSdf.y;
    float rimScale = max(AuraSdf.z, 0.2);
    float searScale = max(AuraSdf.w, 0.0);

    float t12 = smoothstep(0.14, 0.46, form);
    float t23 = smoothstep(0.54, 0.86, form);

    // ─── Mode 0 (<0.18)：全图标联合轮廓 SDF 液态流焰 + 45° 菱形外框内沿三态灼光 + 星尘/碎晶 ───
    if (mode < 0.18) {
        if (hasSdf < 0.5) {
            discard;
        }
        vec2 uv = clamp(vUv, vec2(0.001), vec2(0.999));
        vec4 sCen = textureLod(Sampler4, uv, 0.0);
        float sd = decodeVariantSdf(sCen, variantCode);

        // 4 点有限差分计算光滑外法线（v 轴向下递增，故 nrm.y < 0 表示朝屏幕上方）
        float eps = 1.0 / 512.0;
        float sx = decodeVariantSdf(textureLod(Sampler4, clamp(uv + vec2(eps, 0.0), vec2(0.001), vec2(0.999)), 0.0), variantCode)
                 - decodeVariantSdf(textureLod(Sampler4, clamp(uv - vec2(eps, 0.0), vec2(0.001), vec2(0.999)), 0.0), variantCode);
        float sy = decodeVariantSdf(textureLod(Sampler4, clamp(uv + vec2(0.0, eps), vec2(0.001), vec2(0.999)), 0.0), variantCode)
                 - decodeVariantSdf(textureLod(Sampler4, clamp(uv - vec2(0.0, eps), vec2(0.001), vec2(0.999)), 0.0), variantCode);
        vec2 gN = vec2(sx, sy);
        vec2 nrm = (dot(gN, gN) > 1.0e-8) ? normalize(gN) : vec2(0.0, -1.0);

        // OBJ 局部坐标（Y 向上递增，覆盖 [-116, +116]）
        vec2 objPos = vec2((uv.x - 0.5) * 232.0, (0.5 - uv.y) * 232.0);
        float quadMask = 1.0 - smoothstep(104.0, 115.0, max(abs(objPos.x), abs(objPos.y)));
        if (quadMask <= 0.004) {
            discard;
        }

        float dO = max(sd, 0.0);
        float dI = max(-sd, 0.0);
        float own = smoothstep(0.55, -0.55, sd);

        // 沿轮廓法线向上拉长火舌，同时保留全周 360° 饱满外焰
        float upDraft = stSaturate(-nrm.y * 0.5 + 0.5);
        float reachBase = 24.0 * rimScale;
        float reachLocal = reachBase * mix(0.84, 1.24, upDraft);
        float flameN = sampleLiquidFlameField(objPos, StTime, hasNoise, 0.17 + auxParam);
        float edgeJit = (vnoise2(objPos * 0.042 - vec2(0.0, StTime * 1.25)) - 0.5) * 3.6;
        float dA = max(dO + edgeJit * smoothstep(0.0, 6.0, dO), 0.0) / max(reachLocal, 1.0);

        // 外焰翻涌阶梯液态等离子包络
        float u = dA;
        float fieldF = stSafePow(max(1.0 - u, 0.0), 1.42) * 1.04
                     + (flameN - 0.52) * 1.42 * (0.24 + 0.94 * sqrt(clamp(u, 0.0, 1.4)));
        fieldF *= (1.0 - smoothstep(0.92, 1.28, u));
        float outFade = (1.0 - smoothstep(22.0, 36.0, dO)) * (1.0 - own * 0.85);
        float flameVis = smoothstep(0.12, 0.44, fieldF) * outFade;
        float hotBand = smoothstep(0.42, 0.86, fieldF) * outFade;
        float ribbonCrest = exp(-pow((fieldF - 0.48) / 0.14, 2.0)) * flameVis;
        float outerHalo = exp(-dO / 12.5) * (0.42 + 0.42 * flameN) * outFade;

        // 贴边 0 距离高能轮廓核线（包紧菱形四角与伸出柄首/刀尖/刀鞘）
        float contourCore = exp(-pow(sd / 1.85, 2.0)) * (0.82 + 0.24 * flameN);

        // 廓内沿三态边缘灼光（向内渗入 11.5 OBJ 单位，覆盖并融化拔刀剑原生青蓝斜框）
        float inDepth = exp(-dI / 5.4) * own * searScale;
        float inSear = inDepth * (0.58 + 0.52 * flameN);
        // 内沿深曜吸光衬底（压住原生冷青外框并托出二态熔金 / 三态紫金内灼层次）
        float inFrameAbsorb = exp(-dI / 5.8) * own * searScale * mix(mix(0.30, 0.72, t12), 0.68, t23);

        // 悬浮四芒细星尘（双尺度细胞层，沿外焰飘散闪烁）
        float starHueA = 0.0;
        float starHueB = 0.0;
        float starZone = smoothstep(1.2, 5.5, dO) * (1.0 - smoothstep(22.0, 38.0, dO));
        float spA = sparkleField(objPos - vec2(0.0, StTime * 6.5), 14.5, 0.44, StTime, 1.3, starHueA);
        float spB = sparkleField(objPos - vec2(StTime * 3.0, StTime * 11.0), 9.5, 0.30, StTime * 1.25, 4.7, starHueB);
        float sparkles = (spA + spB * 0.82) * starZone;

        // 三态专属外缘空间碎裂晶体微片
        float shardBody = 0.0;
        float shardRim = 0.0;
        float shardTone = 0.0;
        if (t23 > 0.05) {
            shatteredShardField(objPos, dO, StTime, shardBody, shardRim, shardTone);
            shardBody *= t23;
            shardRim *= t23;
        }

        // 三态独立高饱和线性色板（对齐刀体：一态黑曜冷靛紫 / 二态暗赤炽橙熔金 / 三态浓郁帝王紫主体配陡峭切分古金脊线与碎晶星芒）
        vec3 f1Base   = vec3(0.14, 0.006, 0.92);
        vec3 f1Mid    = vec3(0.28, 0.014, 1.66);
        vec3 f1Outer  = vec3(0.48, 0.052, 2.02);
        vec3 f1Core   = vec3(0.64, 0.095, 2.08);
        vec3 f1Sear   = vec3(0.28, 0.014, 1.56);

        vec3 f2Base   = vec3(1.02, 0.056, 0.003);
        vec3 f2Mid    = vec3(1.84, 0.32, 0.007);
        vec3 f2Outer  = vec3(2.14, 0.56, 0.013);
        vec3 f2Core   = vec3(2.22, 0.78, 0.036);
        vec3 f2Sear   = vec3(1.76, 0.34, 0.009);

        vec3 f3Base   = vec3(0.26, 0.006, 1.06);
        vec3 f3Mid    = vec3(0.56, 0.014, 1.88);
        vec3 f3Outer  = vec3(0.74, 0.032, 2.10);
        vec3 f3Core   = vec3(0.92, 0.048, 2.12);
        vec3 f3Sear   = vec3(0.54, 0.015, 1.76);

        vec3 cBase  = mix(mix(f1Base,  f2Base,  t12), f3Base,  t23);
        vec3 cMid   = mix(mix(f1Mid,   f2Mid,   t12), f3Mid,   t23);
        vec3 cOuter = mix(mix(f1Outer, f2Outer, t12), f3Outer, t23);
        vec3 cCore  = mix(mix(f1Core,  f2Core,  t12), f3Core,  t23);
        vec3 cSear  = mix(mix(f1Sear,  f2Sear,  t12), f3Sear,  t23);

        // 一态沿脊线过渡至冷电紫；三态仅在尖锐窄脊带陡峭切出炽古金丝缕（用 mix 分区隔离避免紫金互冲泛粉）
        float f1VioletCrest = (1.0 - t12) * smoothstep(0.28, 0.82, ribbonCrest * 0.85 + hotBand * 0.45);
        float f3GoldCrest = t23 * smoothstep(0.58, 0.76, ribbonCrest * 0.96 + flameN * 0.36)
                          * smoothstep(0.08, 0.42, u) * (1.0 - smoothstep(0.78, 0.96, hotBand));
        vec3 flameTint = mix(cBase, cMid, smoothstep(0.15, 0.65, fieldF));
        flameTint = mix(flameTint, cOuter, stSaturate(f1VioletCrest * 0.88 + smoothstep(0.55, 0.95, hotBand) * t12 * (1.0 - t23)));
        flameTint = mix(flameTint, vec3(2.36, 0.84, 0.016), f3GoldCrest);

        // 三态内沿灼光以深帝王紫为主，仅极窄尖锐焰波处微现古金
        vec3 searCol = mix(cSear, vec3(2.08, 0.74, 0.018), t23 * smoothstep(0.64, 0.86, flameN) * 0.44);

        vec3 sparkColF1 = mix(vec3(0.36, 0.028, 1.96), vec3(0.78, 0.18, 2.34), step(0.5, starHueA));
        vec3 sparkColF2 = mix(vec3(2.08, 0.48, 0.015), vec3(2.44, 0.96, 0.055), step(0.5, starHueA));
        vec3 sparkColF3 = mix(vec3(0.78, 0.038, 2.24), vec3(2.50, 0.96, 0.024), step(0.34, starHueA));
        vec3 sparkCol = mix(mix(sparkColF1, sparkColF2, t12), sparkColF3, t23);

        vec3 shardRimCol = mix(vec3(0.72, 0.035, 2.22), vec3(2.50, 0.96, 0.024), step(0.30, shardTone));

        vec3 glowLin = flameTint * (flameVis * 0.92 + hotBand * 0.65 + ribbonCrest * 0.72)
                     + cMid * (outerHalo * 0.42)
                     + cCore * (contourCore * 1.18)
                     + searCol * (inSear * 0.95)
                     + sparkCol * (sparkles * 1.35)
                     + shardRimCol * (shardRim * 1.45);
        glowLin *= (power * energy * alphaIn * quadMask);

        // 外焰深暗烟衬（增强在浅灰 MC 背包底上的色彩反差）+ 框内沿吸光压暗 + 三态虚空碎晶暗芯
        float darkBackdrop = (flameVis * 0.46 + outerHalo * 0.24) * (1.0 - own) + shardBody * 0.88;
        float absorbAlpha = stSaturate(max(darkBackdrop, inFrameAbsorb) * alphaIn * quadMask);
        if (absorbAlpha <= 0.006 && max(glowLin.r, max(glowLin.g, glowLin.b)) <= 0.006) {
            discard;
        }

        vec3 darkInkCol = mix(mix(vec3(0.010, 0.005, 0.028), vec3(0.024, 0.005, 0.003), t12), vec3(0.014, 0.003, 0.026), t23);
        vec3 glowSrgb = stLinearToSrgb(stAgxToneMap(glowLin));
        float energyVis = stSaturate((flameVis + outerHalo * 0.6 + contourCore + inSear + sparkles + shardRim) * alphaIn * quadMask);
        vec3 outRgb = darkInkCol * absorbAlpha + glowSrgb * energyVis;
        fragColor = vec4(stSanitize(outRgb), absorbAlpha) * ColorModulator;
        return;
    }

    // ─── Mode 1 (0.18..0.38)：前景主刀高频分叉龙雷弧（Sampler1 4 行雷弧切换，纯加法） ───
    if (mode < 0.38) {
        float row = floor(fract(StTime * 5.6 + auxParam * 5.7) * 4.0);
        float rowV0 = row * 0.25 + 0.015;
        float uShift = fract(vUv.x * 1.15 - StTime * 2.85 + auxParam * 2.3);
        vec2 boltUv = vec2(clamp(uShift, 0.008, 0.992), rowV0 + clamp(vUv.y, 0.0, 1.0) * 0.22);
        vec4 bolt = textureLod(Sampler1, boltUv, 0.0);
        float endFade = smoothstep(0.0, 0.14, vUv.x) * (1.0 - smoothstep(0.84, 1.0, vUv.x));
        float pulse = 0.64 + 0.44 * stSafePow(0.5 + 0.5 * sin(StTime * 16.5 + vUv.x * 10.0 + auxParam * 11.0), 2.0);
        float mask = bolt.a * endFade * alphaIn * pulse;
        if (mask <= 0.015) {
            discard;
        }

        vec3 sheathCol = mix(mix(vec3(0.36, 0.022, 1.88), vec3(1.88, 0.34, 0.008), t12), vec3(0.68, 0.020, 2.04), t23);
        vec3 coreCol   = mix(mix(vec3(0.92, 0.24, 2.45), vec3(2.38, 0.92, 0.045), t12), vec3(2.28, 0.84, 0.024), t23);
        float coreVal = stSafePow(stSaturate(bolt.r), 2.25);
        vec3 boltLin = (coreCol * (coreVal * 0.54) + sheathCol * (bolt.g * 0.40 + bolt.b * 0.18)) * (mask * power * energy);
        vec3 boltSrgb = stLinearToSrgb(stAgxToneMap(boltLin));
        fragColor = vec4(stSanitize(boltSrgb), 0.0) * ColorModulator;
        return;
    }

    // ─── Mode 2 (0.38..0.56)：前景护手龙晶 / 刃锋四芒星闪（纯加法） ───
    if (mode < 0.56) {
        vec2 p = vUv * 2.0 - vec2(1.0);
        float r = length(p);
        if (r >= 1.0) {
            discard;
        }
        float ang = auxParam * 6.28318 + StTime * 1.45;
        mat2 rm = rot2d(ang);
        vec2 rp = rm * p;
        float crossRay = exp(-abs(rp.x) * 30.0) * exp(-abs(rp.y) * 4.5)
                       + exp(-abs(rp.y) * 30.0) * exp(-abs(rp.x) * 4.5);
        float diagRay = (exp(-abs(rp.x + rp.y) * 26.0) * exp(-abs(rp.x - rp.y) * 7.0)
                       + exp(-abs(rp.x - rp.y) * 26.0) * exp(-abs(rp.x + rp.y) * 7.0)) * 0.32;
        float coreDot = exp(-r * r * 42.0);
        float breathe = 0.58 + 0.48 * stSafePow(0.5 + 0.5 * sin(StTime * 6.8 + auxParam * 9.0), 1.8);
        float glint = (coreDot * 0.78 + crossRay * 1.05 + diagRay) * (1.0 - smoothstep(0.62, 1.0, r)) * breathe * alphaIn;
        if (glint <= 0.010) {
            discard;
        }

        vec3 glintMid = mix(mix(vec3(0.46, 0.040, 2.06), vec3(2.05, 0.46, 0.012), t12), vec3(2.12, 0.74, 0.018), t23);
        vec3 glintHi  = mix(mix(vec3(1.05, 0.32, 2.52), vec3(2.52, 1.06, 0.075), t12), vec3(2.48, 1.04, 0.048), t23);
        vec3 glintCol = mix(glintMid, glintHi, stSaturate(coreDot + crossRay * 0.48));
        vec3 glintSrgb = stLinearToSrgb(stAgxToneMap(glintCol * (glint * power * energy * 0.85)));
        fragColor = vec4(stSanitize(glintSrgb), 0.0) * ColorModulator;
        return;
    }

    // ─── Mode 3 (0.56..0.74)：刀鞘束带 3D 透视斜套微旋古龙封印环（Sampler2） ───
    if (mode < 0.74) {
        vec2 p = vUv * 2.0 - vec2(1.0);
        float rad = length(p);
        if (rad >= 1.0) {
            discard;
        }
        float spin = StTime * 2.25 + auxParam * 6.28318;
        vec2 rp = rot2d(spin) * p;
        vec2 ringUv = clamp(rp * 0.5 + vec2(0.5), vec2(0.008), vec2(0.992));
        vec4 ring = textureLod(Sampler2, ringUv, 0.0);

        float edgeFade = 1.0 - smoothstep(0.86, 1.0, rad);
        float breathe = 0.72 + 0.32 * sin(StTime * 5.2 - rad * 5.0 + auxParam * 7.0);
        float innerZone = 1.0 - smoothstep(0.50, 0.58, rad);
        float ringSignal = max(stSafePow(stSaturate(ring.g), 1.35), stSafePow(stSaturate(ring.b), 1.45)) * edgeFade;
        float inkMask = max(ring.r * 0.72, ring.a * 0.45) * edgeFade * alphaIn;
        if (inkMask <= 0.012 && ringSignal * alphaIn <= 0.012) {
            discard;
        }

        vec3 innerCol = mix(mix(vec3(0.64, 0.085, 2.24), vec3(2.22, 0.68, 0.018), t12), vec3(2.18, 0.78, 0.020), t23);
        vec3 outerCol = mix(mix(vec3(0.32, 0.016, 1.78), vec3(1.52, 0.22, 0.006), t12), vec3(0.64, 0.018, 2.04), t23);
        vec3 ringCol = mix(outerCol, innerCol, innerZone);
        float ringGain = mix(0.82, 1.18, innerZone);
        vec3 ringLin = ringCol * (ringSignal * ringGain * breathe * alphaIn * power * energy * 0.82);

        float outAlpha = stSaturate(inkMask * 0.58);
        vec3 inkBase = vec3(0.009, 0.004, 0.020) * outAlpha;
        vec3 glowSrgb = stLinearToSrgb(stAgxToneMap(ringLin));
        fragColor = vec4(stSanitize(inkBase + glowSrgb * stSaturate(ringSignal * alphaIn * 1.20)), outAlpha) * ColorModulator;
        return;
    }

    // ─── Mode 4 (0.74..0.88)：刀鞘侧翼与鞘口暗芯空间撕裂细纹（Sampler3） ───
    if (mode < 0.88) {
        vec2 cellBase = floor(clamp(vUv, vec2(0.001), vec2(0.999)) * 2.0) * 0.5;
        vec4 nRift = sampleAuraNoise(vec3(vUv * 3.6 - StTime * 0.65, auxParam * 5.1), hasNoise);
        vec2 riftUv = clamp(vUv + (nRift.rg - vec2(0.5)) * 0.006, cellBase + vec2(0.008), cellBase + vec2(0.492));
        vec4 rift = textureLod(Sampler3, riftUv, 0.0);
        if (rift.a <= 0.015) {
            discard;
        }

        float voidHole = smoothstep(0.42, 0.88, rift.r);
        float voidSuppress = 1.0 - smoothstep(0.68, 0.94, rift.r) * (1.0 - smoothstep(0.18, 0.45, max(rift.g, rift.b)));
        float crackle = 0.72 + 0.34 * sin(StTime * 10.5 + auxParam * 13.0 + nRift.b * 4.0);
        float lipOuter = stSafePow(stSaturate(rift.g), 1.45) * voidSuppress;
        float lipInner = stSafePow(stSaturate(rift.b), 1.40) * voidSuppress;
        float lipEnergy = max(lipOuter, lipInner * 1.12);
        float innerSplit = smoothstep(0.26, 0.66, rift.b);

        vec3 lipA = mix(mix(vec3(0.30, 0.016, 1.75), vec3(1.48, 0.20, 0.006), t12), vec3(0.62, 0.018, 1.98), t23);
        vec3 lipB = mix(mix(vec3(0.76, 0.14, 2.34), vec3(2.22, 0.68, 0.018), t12), vec3(2.18, 0.76, 0.020), t23);
        vec3 riftLin = mix(lipA, lipB, innerSplit) * (lipEnergy * crackle * alphaIn * power * energy * 0.88);

        float voidAlpha = stSaturate(max(voidHole * 0.88, rift.a * 0.42) * alphaIn);
        vec3 voidCore = vec3(0.004, 0.002, 0.010) * voidAlpha;
        vec3 lipSrgb = stLinearToSrgb(stAgxToneMap(riftLin));
        fragColor = vec4(stSanitize(voidCore + lipSrgb * stSaturate(lipEnergy * alphaIn * 1.25)), voidAlpha) * ColorModulator;
        return;
    }

    // ─── Mode 5 (>=0.88)：前景主刀独立轮廓 SDF（G 通道）全轮廓液态流焰 + 刃沿内灼核线 ───
    // auxParam < 0.5 = 刀背衬底翻涌流焰层 (Z=13.78)；auxParam >= 0.5 = 前置主刀高能描边与窄内灼层 (Z=27.88)
    if (hasSdf < 0.5) {
        discard;
    }
    vec2 uv = clamp(vUv, vec2(0.001), vec2(0.999));
    float sdH = textureLod(Sampler4, uv, 0.0).g * 64.0 - 16.0;
    vec2 objPos = vec2((uv.x - 0.5) * 232.0, (0.5 - uv.y) * 232.0);
    // 断刀变体在主刀断裂口处裁断外焰（沿主轴投影 (x - y) * 0.707 > 4.0）
    if (variantCode > 1.5) {
        float axisPos = (objPos.x - objPos.y) * 0.7071;
        if (axisPos > 8.0) {
            discard;
        }
        sdH = max(sdH, axisPos - 1.5);
    }

    float dO = max(sdH, 0.0);
    float dI = max(-sdH, 0.0);
    float own = smoothstep(0.45, -0.45, sdH);
    float flameN = sampleLiquidFlameField(objPos * 1.18, StTime * 1.15, hasNoise, 0.63);

    vec3 hBase  = mix(mix(vec3(0.14, 0.006, 0.94), vec3(1.02, 0.058, 0.003), t12), vec3(0.28, 0.006, 1.10), t23);
    vec3 hMid   = mix(mix(vec3(0.30, 0.014, 1.72), vec3(1.86, 0.32, 0.007), t12), vec3(0.58, 0.014, 1.90), t23);
    vec3 hTip   = mix(mix(vec3(0.52, 0.060, 2.08), vec3(2.18, 0.58, 0.014), t12), vec3(2.36, 0.84, 0.016), t23);
    vec3 hCore  = mix(mix(vec3(0.68, 0.11, 2.16),  vec3(2.26, 0.80, 0.038), t12), vec3(0.96, 0.052, 2.16), t23);

    if (auxParam < 0.5) {
        float R = 11.5 * rimScale;
        float u = dO / max(R, 1.0);
        float f = stSafePow(max(1.0 - u, 0.0), 1.45) * 1.02 + (flameN - 0.52) * 1.35 * (0.24 + 0.88 * sqrt(clamp(u, 0.0, 1.4)));
        f *= (1.0 - smoothstep(0.90, 1.24, u));
        float vis = smoothstep(0.14, 0.46, f) * (1.0 - smoothstep(9.5, 16.0, dO));
        float crest = exp(-pow((f - 0.50) / 0.14, 2.0)) * vis;
        float coreHug = exp(-dO / 2.2) * (0.62 + 0.32 * flameN);
        float tipMix = (1.0 - t12) * smoothstep(0.30, 0.82, crest * 0.85 + f * 0.40)
                     + t12 * (1.0 - t23) * smoothstep(0.38, 0.85, f)
                     + t23 * smoothstep(0.58, 0.78, crest * 0.96 + flameN * 0.36) * smoothstep(0.08, 0.48, u);

        vec3 fCol = mix(mix(hBase, hMid, smoothstep(0.14, 0.62, f)), hTip, stSaturate(tipMix));
        vec3 glowLin = (fCol * (vis * 0.62 + crest * 0.48) + hCore * (coreHug * 0.42)) * (power * energy * alphaIn);
        float inkAlpha = stSaturate((vis * 0.46 + coreHug * 0.24) * (1.0 - own * 0.82) * alphaIn);
        if (inkAlpha <= 0.008 && max(glowLin.r, max(glowLin.g, glowLin.b)) <= 0.008) {
            discard;
        }
        vec3 darkCol = vec3(0.010, 0.004, 0.022) * inkAlpha;
        vec3 glowSrgb = stLinearToSrgb(stAgxToneMap(glowLin));
        fragColor = vec4(stSanitize(darkCol + glowSrgb * stSaturate((vis + coreHug) * alphaIn)), inkAlpha) * ColorModulator;
        return;
    }

    // 前置主刀贴边高能轮廓核 + 轻度刃沿内灼（保护黑曜刀腹、大马士革钢与龙晶暗面反差）
    float edgeLine = exp(-pow(sdH / 0.80, 2.0)) * (0.56 + 0.20 * flameN);
    float innerRim = exp(-dI / 1.35) * own * (0.22 + 0.20 * flameN) * searScale;
    float totalSig = edgeLine * 0.34 + innerRim * 0.20;
    if (totalSig * alphaIn <= 0.010) {
        discard;
    }
    vec3 rimCol = mix(hMid, hCore, smoothstep(0.22, 0.86, edgeLine));
    vec3 rimLin = rimCol * (totalSig * power * energy * alphaIn);
    vec3 rimSrgb = stLinearToSrgb(stAgxToneMap(rimLin));
    fragColor = vec4(stSanitize(rimSrgb), 0.0) * ColorModulator;
}
