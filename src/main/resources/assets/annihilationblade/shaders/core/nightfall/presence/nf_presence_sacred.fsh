#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:nf_presence_math.glsl>

// 魔龙夜陨半透明神性层着色器（Body 预乘与 HDR 加法双通道共用，在 D24 深度写入后绘制）
// vSacredMode: 0=立式神光轮, 1=神刃灵光羽幕, 2=升腾灵光柱/雷柱, 3=浮空古篆飘带, 4=常驻交叉雷电结界弧, 5=三态黑蚀日冕光盘, 6=三态倾斜黑曜吸积星环
// SacredMeta : x=Pass模式(0 Body, 1 HDR), y=F5近距可见度(0.18..1.0), z=是否有Noise3D, w=通道增益
// LightMeta  : x=环境光亮度(0.42..1.0), y=全局透明度倍率, z=保留, w=战斗脉冲(0..1)
uniform sampler2D Sampler0;   // R32F 场景深度图
uniform sampler2D Sampler1;   // model/nightfall_dragon_halo.png（双龙圣环原画）
uniform sampler2D Sampler2;   // nf_vfx_dragon_rune_ring.png（古龙篆纹气环）
uniform sampler2D Sampler3;   // nf_vfx_ink_flame.png（水墨飞白魔焰）
uniform sampler2D Sampler4;   // nf_form3_eclipse_corona.png（R=暗蚀外羽, G=帝紫日珥, B=切线古金火环与贝利珠, A=包络）
uniform sampler3D Noise3D;    // GL_TEXTURE12 64^3 体积噪声
uniform mat4 InvProj;
uniform vec2 OutSize;
uniform float StTime;
uniform vec4 SacredMeta;
uniform vec4 LightMeta;

in vec4 vColor;
in vec2 vLocal;
in vec3 vWorldRel;
in float vViewDist;
flat in int vSacredMode;

out vec4 fragColor;

float evalSceneDist(vec2 screenUv) {
    float rawDepth = textureLod(Sampler0, clamp(screenUv, vec2(0.001), vec2(0.999)), 0.0).r;
    if (!(rawDepth >= 0.0 && rawDepth < 0.99995)) {
        return 1.0e5;
    }
    vec4 ndc = vec4(screenUv * 2.0 - 1.0, rawDepth * 2.0 - 1.0, 1.0);
    vec4 viewP = InvProj * ndc;
    return max(-viewP.z / max(abs(viewP.w), 1.0e-5), 0.01);
}

vec2 rot2(vec2 p, float ang) {
    float c = cos(ang);
    float s = sin(ang);
    return vec2(p.x * c - p.y * s, p.x * s + p.y * c);
}

float sampleNoiseVal(vec3 p, float hasTex) {
    if (hasTex > 0.5) {
        return textureLod(Noise3D, p, 0.0).r;
    }
    return stNoise3(p * 2.8);
}

float sampleHaloRawLod(vec2 uv, float lod) {
    vec4 tex = textureLod(Sampler1, clamp(uv, vec2(0.001), vec2(0.999)), lod);
    float lineBias = tex.g * 0.80 + min(tex.r, tex.b) * 0.20;
    return tex.a * lineBias;
}

float evalHaloInk(vec2 p, vec2 majorAxis, float angle, float lod, float footprint) {
    vec2 uv = rot2(p, angle) * 0.5 + 0.5;
    float bounds = step(0.002, uv.x) * step(uv.x, 0.998) * step(0.002, uv.y) * step(uv.y, 0.998);
    vec2 span = rot2(majorAxis, angle) * 0.125;
    float safeLod = clamp(lod, 0.0, 3.2);
    float ink = 0.5 * (sampleHaloRawLod(uv - span, safeLod) + sampleHaloRawLod(uv + span, safeLod));
    float o = 0.020;
    float blur4 = 0.25 * (
        sampleHaloRawLod(uv + vec2(o, 0.0), safeLod)
        + sampleHaloRawLod(uv - vec2(o, 0.0), safeLod)
        + sampleHaloRawLod(uv + vec2(0.0, o), safeLod)
        + sampleHaloRawLod(uv - vec2(0.0, o), safeLod)
    );
    float blurMip = sampleHaloRawLod(uv, min(safeLod + 2.5, 6.5));
    float detail = max(ink - min(blur4, blurMip) * 0.78, 0.0);
    float crisp = smoothstep(0.022, 0.185, detail + 0.15 * ink);
    return crisp * bounds * (1.0 - smoothstep(0.14, 0.34, footprint));
}

float evalBand(float dist, float width, float pixelWidth) {
    float span = sqrt(width * width + pixelWidth * pixelWidth * 0.18);
    return exp(-nfSquare(dist / span)) * (width / span);
}

// 一态（form < 0.22）不含暖金，仅使用渊紫、冷银与冷绯脉冲。
vec3 evalSacredHue(float form, float accent, float brightMix, bool hdrPass) {
    vec3 purpleMid = hdrPass ? vec3(0.42, 0.032, 1.84) : vec3(0.34, 0.034, 1.32);
    vec3 purpleHigh = hdrPass ? vec3(0.76, 0.12, 2.42) : vec3(0.62, 0.12, 1.84);
    vec3 coldSilver = hdrPass ? vec3(0.72, 0.84, 1.78) : vec3(0.56, 0.66, 1.22);
    vec3 coldCrimson = hdrPass ? vec3(1.42, 0.034, 0.52) : vec3(1.04, 0.030, 0.38);
    if (form < 0.22) {
        vec3 baseCold = mix(purpleMid, purpleHigh, brightMix);
        vec3 edgeCold = mix(coldSilver, coldCrimson, smoothstep(0.55, 0.95, accent));
        return mix(baseCold, edgeCold, smoothstep(0.35, 0.92, accent) * 0.42);
    }
    vec3 goldMid = hdrPass ? vec3(1.66, 0.96, 0.11) : vec3(1.20, 0.70, 0.082);
    vec3 goldHigh = hdrPass ? vec3(2.38, 1.44, 0.20) : vec3(1.74, 1.04, 0.14);
    vec3 purpleTone = mix(purpleMid, purpleHigh, brightMix);
    vec3 goldTone = mix(goldMid, goldHigh, brightMix);
    float t12 = smoothstep(0.22, 0.46, form);
    float t23 = smoothstep(0.62, 0.90, form);
    float goldWeight = stSaturate(accent) * t12 * (1.0 - 0.35 * t23);
    return mix(purpleTone, goldTone, goldWeight);
}

void main() {
    // 在动态分支与提前裁剪前计算屏幕导数，满足 OpenGL 3.2 Core 一致控制流要求。
    vec2 dx = dFdx(vLocal);
    vec2 dy = dFdy(vLocal);
    float rad = length(vLocal);
    float pxRad = fwidth(rad);
    float pxY = fwidth(vLocal.y);
    vec2 haloSizePx = vec2(textureSize(Sampler1, 0)) * 0.5;
    vec2 coronaSizePx = max(vec2(textureSize(Sampler4, 0)), vec2(64.0)) * 0.5;
    vec2 majorAxis = dot(dx, dx) >= dot(dy, dy) ? dx : dy;
    vec2 minorAxis = dot(dx, dx) >= dot(dy, dy) ? dy : dx;
    float footprint = length(majorAxis);
    float haloLod = nfMip(majorAxis * 0.5, minorAxis, haloSizePx);
    float coronaLod = nfMip(majorAxis * 0.5, minorAxis, coronaSizePx);

    vec2 screenUv = gl_FragCoord.xy / max(OutSize, vec2(1.0));
    float sceneDist = evalSceneDist(screenUv);
    // 收紧与场景深度的接触容差，避免立式光轮或光幕穿透前景玩家躯干。
    float depthVis = stSaturate((sceneDist - vViewDist + 0.045) / 0.14);
    float vis = clamp(SacredMeta.y, 0.18, 1.0);
    float guard = nfReticleVisibility(gl_FragCoord.xy, OutSize, vViewDist, vis);
    float baseAlpha = stSaturate(stSanitize1(vColor.a * LightMeta.y));
    if (guard == 0.0 || depthVis <= 0.004 || baseAlpha <= 0.004) {
        discard;
    }

    bool hdrPass = (SacredMeta.x > 0.5);
    float hasNoise = SacredMeta.z;
    float passGain = max(SacredMeta.w, 0.0);
    float lightLv = clamp(LightMeta.x, 0.40, 1.20);
    float combat = stSaturate(LightMeta.w);
    float form = stSaturate(vColor.g);
    float accent = stSaturate(vColor.b);
    bool sealed = (form < 0.22);

    float cycle = StTime * (ST_TAU / 3600.0);
    float breath = 0.90 + 0.10 * sin(cycle * 1440.0 + rad * 3.2) + 0.24 * combat;
    float dayContrast = mix(0.86, 1.16, smoothstep(0.42, 0.96, lightLv));

    vec3 outRgb = vec3(0.0);
    float outAlpha = 0.0;

    if (vSacredMode == 0) {
        // Mode 0: 背后立式帝王双龙雷霆神光轮 / 一态碎裂冷紫雷网镇狱轮
        if (rad > 1.02) {
            discard;
        }
        float innerHole = sealed ? smoothstep(0.58, 0.66, rad) : smoothstep(0.54, 0.62, rad);
        float outerFade = 1.0 - smoothstep(0.92, 0.995, rad);
        float ringEnv = innerHole * outerFade;
        if (ringEnv <= 0.003) {
            discard;
        }

        float ang = stSafeAtan(vLocal.y, vLocal.x);
        float rotOuter = -cycle * (sealed ? 132.0 : 168.0);
        float rotInner = cycle * (sealed ? 180.0 : 240.0);

        float dragonInk = smoothstep(0.12, 0.80, evalHaloInk(vLocal, majorAxis, rotOuter, haloLod, footprint));
        vec2 runeUv = rot2(vLocal * 1.16, rotInner) * 0.5 + 0.5;
        vec4 runeTex = textureLod(Sampler2, clamp(runeUv, vec2(0.004), vec2(0.996)), 0.0);
        float runeBand = smoothstep(0.57, 0.65, rad) * (1.0 - smoothstep(0.76, 0.84, rad));
        float runeGlyph = stSafePow(stSaturate(runeTex.g), 1.55) * runeBand;

        float ringOuter = evalBand(rad - 0.925, 0.0075, pxRad);
        float ringMid = evalBand(rad - 0.780, 0.0055, pxRad);
        float ringInner = evalBand(rad - (sealed ? 0.650 : 0.608), 0.0065, pxRad);
        float spoke8 = stSafePow(abs(cos(ang * 4.0 - rotOuter * 0.5)), 20.0) * smoothstep(0.60, 0.95, rad);
        float spoke16 = stSafePow(abs(cos(ang * 8.0 + rotInner * 0.5)), 32.0) * smoothstep(0.64, 0.90, rad);
        float rays = (spoke8 * 0.56 + spoke16 * 0.30) * ringEnv;

        // 沿光轮周向高速游走的锯齿雷电边缘流纹
        float nBolt = sampleNoiseVal(vec3(cos(ang) * 2.8, sin(ang) * 2.8, StTime * 1.45), hasNoise);
        float boltOffset = (nBolt - 0.5) * 0.055;
        float rimSpark = evalBand(rad - (0.895 + boltOffset), 0.007, pxRad)
                       * smoothstep(0.32, 0.88, sin(ang * 7.0 - StTime * 6.5 + nBolt * 5.0) * 0.5 + 0.5);

        float nCrack = sampleNoiseVal(vec3(vLocal * 2.5, StTime * 0.16), hasNoise);
        float sealedGap = sealed ? smoothstep(0.24, 0.56, nCrack + 0.18 * sin(ang * 3.0 + 0.7)) : 1.0;
        float sealedCrackEdge = sealed
            ? smoothstep(0.20, 0.31, nCrack) * (1.0 - smoothstep(0.33, 0.45, nCrack)) * (0.75 + 0.35 * sin(StTime * 14.0 + ang * 5.0))
            : 0.0;

        float goldSel = sealed ? 0.0 : stSaturate(
            0.18 * accent + 0.76 * runeGlyph + 0.70 * ringOuter + 0.62 * ringInner + 0.54 * spoke8 + 0.68 * rimSpark
        );
        float pattern = clamp(
            dragonInk * 0.92 + runeGlyph * 0.88 + ringOuter * 0.82 + ringMid * 0.40 + ringInner * 0.68
            + rays * 0.50 + rimSpark * 0.92 + sealedCrackEdge * 0.88,
            0.0, 1.28
        ) * ringEnv * sealedGap;

        vec3 hue = evalSacredHue(form, sealed ? (accent * 0.55 + (sealedCrackEdge + rimSpark) * 0.60) : goldSel, smoothstep(0.28, 0.96, pattern), hdrPass);
        if (!hdrPass) {
            float veilBack = ringEnv * sealedGap * (0.14 + 0.16 * smoothstep(0.45, 0.92, lightLv));
            float inkBack = smoothstep(0.12, 0.48, pattern) * 0.44;
            float darkMask = clamp(max(veilBack, inkBack), 0.0, 0.52);
            outAlpha = clamp(max(darkMask, pattern * 0.80), 0.0, 0.88);
            outRgb = vec3(0.007, 0.002, 0.022) * darkMask + hue * (pattern * 0.78 * breath * dayContrast);
        } else {
            float glow = smoothstep(0.32, 0.96, pattern) * pattern * 0.56
                + (ringOuter + ringInner) * ringEnv * sealedGap * 0.28
                + (rays * 0.30 + (rimSpark + sealedCrackEdge) * 0.72) * ringEnv * sealedGap;
            outRgb = hue * (glow * breath * passGain);
            outAlpha = 1.0;
        }
    } else if (vSacredMode == 1) {
        // Mode 1: 大尺度巨剑灵光羽幕 / 炽烈雷火剑气尾流
        float uLen = stSaturate(vLocal.y * 0.5 + 0.5);
        float crossAbs = abs(vLocal.x);
        float widthEnv = sin(uLen * ST_PI * 0.88 + 0.12) * (1.0 - smoothstep(0.80, 1.0, uLen) * 0.82) * 0.84;
        float edgeMask = 1.0 - smoothstep(max(widthEnv * 0.46, 0.05), max(widthEnv, 0.10), crossAbs);
        float rootFade = smoothstep(0.03, 0.16, uLen);
        float tipFade = 1.0 - smoothstep(0.96, 1.0, uLen);
        float shapeMask = edgeMask * rootFade * tipFade;
        if (shapeMask <= 0.004) {
            discard;
        }

        float nFlow = sampleNoiseVal(vec3(vLocal.x * 2.6, uLen * 3.8 - StTime * 1.45, form * 2.3), hasNoise);
        vec2 flameUv = vec2(
            fract(uLen * 3.0 - StTime * 1.18 + (nFlow - 0.5) * 0.08),
            clamp(1.0 - crossAbs / max(widthEnv, 0.14) + (nFlow - 0.5) * 0.09, 0.02, 0.98)
        );
        vec4 flameTex = textureLod(Sampler3, flameUv, 0.0);

        float spineLine = exp(-nfSquare(crossAbs / 0.10)) * (0.45 + 0.55 * uLen);
        float rimDist = abs(crossAbs - widthEnv * 0.76);
        float rimBlade = exp(-nfSquare(rimDist / 0.075)) * (0.36 + 0.64 * uLen);
        // 沿巨刃奔流的锯齿电脉丝线
        float arcWave = exp(-nfSquare((vLocal.x - (nFlow - 0.5) * widthEnv * 0.95) / 0.065))
                      * smoothstep(0.18, 0.94, uLen) * (0.65 + 0.35 * sin(uLen * 18.0 - StTime * 9.0));
        float tipCharge = smoothstep(0.56, 0.98, uLen) * exp(-nfSquare(crossAbs / 0.20));
        float waveRun = 0.64 + 0.36 * stSafePow(0.5 + 0.5 * sin(uLen * 10.5 - StTime * 5.2), 2.5);
        float silk = stSafePow(stSaturate(flameTex.g), 1.90) * 0.52 + stSafePow(stSaturate(flameTex.b), 2.20) * 0.48;

        float bladeAccent = sealed
            ? stSaturate(accent * 0.50 + tipCharge * 0.50 + arcWave * 0.40)
            : stSaturate(accent * 0.52 + rimBlade * 0.48 + tipCharge * 0.55 + arcWave * 0.45);
        float strength = clamp(silk * 0.60 + spineLine * 0.58 + rimBlade * 0.96 + tipCharge * 0.92 + arcWave * 0.86, 0.0, 1.32) * shapeMask;
        vec3 hue = evalSacredHue(form, bladeAccent, smoothstep(0.28, 0.96, tipCharge + rimBlade * 0.5 + arcWave * 0.5), hdrPass);

        if (!hdrPass) {
            float inkBody = shapeMask * smoothstep(0.26, 0.82, flameTex.r) * 0.22 * (0.85 + 0.22 * lightLv);
            outAlpha = clamp(max(inkBody, strength * 0.68), 0.0, 0.80);
            outRgb = vec3(0.005, 0.002, 0.018) * inkBody + hue * (strength * 0.78 * waveRun * breath * dayContrast);
        } else {
            float emitPow = (rimBlade * 0.74 + tipCharge * 0.92 + arcWave * 0.84 + spineLine * 0.38 + silk * 0.32) * shapeMask * waveRun * breath;
            outRgb = hue * (emitPow * passGain * 0.94);
            outAlpha = 1.0;
        }
    } else if (vSacredMode == 2) {
        // Mode 2: 龙珠神柱 / 圣域升腾雷柱（中央窄电核 + 螺旋符文雷丝 + 径向羽化）
        float uH = stSaturate(vLocal.y * 0.5 + 0.5);
        float crossFade = exp(-nfSquare(vLocal.x * 2.35)) * (1.0 - smoothstep(0.62, 0.98, abs(vLocal.x)));
        float vertFade = smoothstep(0.0, 0.22, uH) * stSafePow(1.0 - uH, 1.65);
        float env = crossFade * vertFade;
        if (env <= 0.004) {
            discard;
        }

        float nA = sampleNoiseVal(vec3(vLocal.x * 3.0, uH * 3.6 - StTime * 1.15, StTime * 0.14), hasNoise);
        float nB = sampleNoiseVal(vec3(vLocal.x * 5.8 + 1.7, uH * 5.2 - StTime * 1.85, 0.6), hasNoise);
        float boltCenter = exp(-nfSquare((vLocal.x - (nA - 0.5) * 0.28) * 6.5));
        float streak = stSafePow(stSaturate(0.5 + 0.5 * sin(vLocal.x * 13.0 + nA * 4.2)), 3.2);
        float risingBand = 0.50 + 0.50 * sin(uH * 11.0 - StTime * 4.6 + nB * 2.6);
        float coreBeam = exp(-nfSquare(vLocal.x * 2.6)) * (0.44 + 0.56 * risingBand);
        float glyphLine = smoothstep(0.58, 0.90, nA * 0.55 + nB * 0.45) * (1.0 - uH * 0.48);
        float lum = clamp(coreBeam * 0.54 + boltCenter * 0.85 + streak * 0.44 + glyphLine * 0.42, 0.0, 1.24) * env;

        vec3 hue = evalSacredHue(form, sealed ? stSaturate(accent + boltCenter * 0.35) : stSaturate(accent * 0.76 + boltCenter * 0.36), smoothstep(0.24, 0.92, coreBeam + boltCenter * 0.5), hdrPass);
        if (!hdrPass) {
            float softBack = env * 0.10 * dayContrast;
            outAlpha = clamp(max(softBack, lum * 0.48), 0.0, 0.58);
            outRgb = vec3(0.004, 0.002, 0.014) * softBack + hue * (lum * 0.68 * breath * dayContrast);
        } else {
            outRgb = hue * ((lum * 0.74 + boltCenter * env * 0.45) * breath * passGain);
            outAlpha = 1.0;
        }
    } else if (vSacredMode == 4) {
        // Mode 4: 常驻交叉雷电结界弧（主电芯 + 锯齿扭曲电鞘 + 枝状分叉电丝，无灰雾）
        float uLen = stSaturate(vLocal.x);
        float vAcross = vLocal.y;
        float lenEnv = smoothstep(0.0, 0.06, uLen) * (1.0 - smoothstep(0.94, 1.0, uLen));
        float crossLimit = 1.0 - smoothstep(0.86, 1.0, abs(vAcross));
        if (lenEnv * crossLimit <= 0.004) {
            discard;
        }

        // 高频离散时间步进与连续噪声叠加，形成闪电折线抖动。
        float flickerStep = floor(StTime * 18.0 + accent * 13.0);
        float nJ1 = sampleNoiseVal(vec3(uLen * 5.2, flickerStep * 0.37, accent * 4.1), hasNoise);
        float nJ2 = sampleNoiseVal(vec3(uLen * 13.5 - StTime * 5.5, flickerStep * 0.61 + 2.3, form * 3.1), hasNoise);
        float jitterMain = (nJ1 - 0.5) * 0.62 + (nJ2 - 0.5) * 0.24;
        float distMain = abs(vAcross - jitterMain);

        // 副分叉电弧沿相反相位偏折
        float nBranch = sampleNoiseVal(vec3(uLen * 8.4 + 3.1, flickerStep * 0.49, 1.7), hasNoise);
        float jitterSub = -jitterMain * 0.55 + (nBranch - 0.5) * 0.74;
        float distSub = abs(vAcross - jitterSub);
        float subGate = smoothstep(0.28, 0.66, sin(uLen * 11.0 + flickerStep * 1.9) * 0.5 + 0.5);

        float aaCore = max(pxY * 0.65, 0.045);
        float isForm3Arc = smoothstep(0.65, 0.90, form);
        float coreW = mix(0.085, 0.056, isForm3Arc);
        float subW = mix(0.060, 0.042, isForm3Arc);
        float coreMain = exp(-nfSquare(distMain / max(coreW, aaCore)));
        float sheathMain = exp(-nfSquare(distMain / 0.24));
        float coreSub = exp(-nfSquare(distSub / max(subW, aaCore))) * subGate;
        float sheathSub = exp(-nfSquare(distSub / 0.17)) * subGate;

        float surgeTravel = 0.76 + 0.34 * sin(uLen * 14.0 - StTime * 12.0 + accent * 6.28318);
        float coreTotal = clamp(coreMain + coreSub * 0.78, 0.0, 1.35) * lenEnv * crossLimit;
        float sheathTotal = clamp(sheathMain * 0.85 + sheathSub * 0.60, 0.0, 1.15) * lenEnv * crossLimit;
        if (sheathTotal <= 0.015 && coreTotal <= 0.015) {
            discard;
        }

        vec3 sheathHue = evalSacredHue(form, sealed ? stSaturate(accent * 0.55 + coreMain * 0.45) : stSaturate(accent), smoothstep(0.20, 0.90, sheathTotal), hdrPass);
        vec3 f3SheathIndigo = mix(
            hdrPass ? vec3(0.32, 0.012, 1.78) : vec3(0.26, 0.012, 1.36),
            hdrPass ? vec3(2.14, 1.24, 0.12) : vec3(1.64, 0.94, 0.10),
            smoothstep(0.42, 0.88, accent) * 0.55
        );
        sheathHue = mix(sheathHue, f3SheathIndigo, isForm3Arc);
        vec3 coreWhite = sealed
            ? vec3(1.18, 0.96, 2.55)
            : mix(vec3(1.26, 0.98, 2.65), vec3(2.85, 2.18, 0.72), smoothstep(0.35, 0.82, accent));
        vec3 f3CoreCol = mix(vec3(0.84, 0.44, 2.45), vec3(2.42, 1.54, 0.30), smoothstep(0.40, 0.85, accent));
        coreWhite = mix(coreWhite, f3CoreCol, isForm3Arc);

        if (!hdrPass) {
            // 仅在电鞘外沿铺窄暗紫衬边保证白昼天空清晰度，无宽灰雾。
            float darkRim = smoothstep(0.06, 0.34, sheathTotal) * mix(0.36, 0.56, isForm3Arc);
            outAlpha = clamp(max(darkRim, max(coreTotal * 0.96, sheathTotal * 0.76)), 0.0, 0.96);
            outRgb = vec3(0.006, 0.0015, 0.022) * darkRim
                + (sheathHue * (sheathTotal * 0.92) + coreWhite * (coreTotal * mix(0.95, 0.74, isForm3Arc))) * surgeTravel * dayContrast;
        } else {
            outRgb = (sheathHue * (sheathTotal * 1.15) + coreWhite * (coreTotal * mix(1.65, 1.12, isForm3Arc))) * surgeTravel * breath * passGain;
            outAlpha = 1.0;
        }
    } else if (vSacredMode == 5) {
        // Mode 5: 三态吞光黑蚀日外溢日冕光盘（内孔 r<0.38 清零，火环/贝利珠在 r in [0.40,0.50]，外羽至 0.96）
        if (rad < 0.38 || rad > 0.995) {
            discard;
        }
        float innerEdge = smoothstep(0.38, 0.415, rad);
        float outerEdge = 1.0 - smoothstep(0.84, 0.985, rad);
        float radEnv = innerEdge * outerEdge;
        if (radEnv <= 0.003) {
            discard;
        }

        float rotA = -cycle * 90.0;
        float rotB = cycle * 144.0;
        float safeCLod = clamp(coronaLod, 0.0, 3.0);
        vec2 uvA = clamp(rot2(vLocal, rotA) * 0.5 + 0.5, vec2(0.003), vec2(0.997));
        vec2 uvB = clamp(rot2(vLocal, rotB) * 0.5 + 0.5, vec2(0.003), vec2(0.997));
        vec4 texA = textureLod(Sampler4, uvA, safeCLod);
        vec4 texB = textureLod(Sampler4, uvB, min(safeCLod + 0.6, 3.5));

        float ang = stSafeAtan(vLocal.y, vLocal.x);
        vec2 dir2 = vLocal / max(rad, 1.0e-4);
        float nPlume = sampleNoiseVal(vec3(dir2 * 3.4 - dir2 * (rad * 2.2), StTime * 0.62), hasNoise);
        float nArc = sampleNoiseVal(vec3(dir2 * 6.5, -StTime * 1.28 + rad * 3.2), hasNoise);
        float radialStream = 0.68 + 0.44 * stSafePow(0.5 + 0.5 * sin(rad * 18.0 - StTime * 4.2 + nPlume * 4.6), 2.2);

        // R=暗蚀外羽, G=深靛紫日珥纤维, B=切线古金内环与贝利珠焦点, A=径向包络与碎星环
        float outerPurpleMask = smoothstep(0.450, 0.55, rad);
        float darkFeather = clamp((texA.r * 0.92 + texB.r * 0.46) * (0.48 + 0.52 * texA.a), 0.0, 1.0) * radEnv;
        // 外圈柔和深墨暗蚀羽晕：在白昼高天光下压暗蚀日周围蓝天，衬托死黑神眼与灼金火环
        float eclipseUmbra = smoothstep(0.39, 0.46, rad) * (1.0 - smoothstep(0.58, 0.97, rad)) * (0.76 + 0.24 * nPlume);
        float purpleTex = clamp(texA.g * 0.68 + texB.g * 0.28 * radialStream, 0.0, 1.02);
        float purpleLimbBand = evalBand(rad - 0.492, 0.024, pxRad) * (0.64 + 0.36 * nPlume);
        float purpleArc = evalBand(rad - (0.65 + (nArc - 0.5) * 0.060), 0.013, pxRad)
                        * smoothstep(0.34, 0.86, sin(ang * 7.0 - StTime * 5.2 + nArc * 4.8) * 0.5 + 0.5)
                        * (0.35 + 0.65 * texA.a);
        float purpleProm = (purpleTex * (0.24 + 0.76 * outerPurpleMask) * (0.74 + 0.26 * nPlume)
                          + purpleLimbBand * 0.30 + purpleArc * 0.58) * radEnv;

        float innerRingMask = smoothstep(0.402, 0.426, rad) * (1.0 - smoothstep(0.458, 0.505, rad));
        float limbGoldRing = evalBand(rad - 0.438, 0.0062, pxRad) * innerRingMask;
        float beadAng = ang - 0.74 - sin(StTime * 0.35) * 0.14;
        float beadA = exp(-nfSquare(sin(beadAng) * 7.4)) * step(0.0, cos(beadAng));
        float beadB = exp(-nfSquare(sin(beadAng - 2.95) * 7.8)) * step(0.0, cos(beadAng - 2.95));
        float bailyFlare = (beadA * 1.12 + beadB * 0.80) * evalBand(rad - 0.443, 0.015, pxRad);
        float goldProm = (texA.b * (0.50 + 0.65 * innerRingMask) + limbGoldRing * 0.98 + bailyFlare * 0.94) * radEnv;

        vec3 purpleMid = hdrPass ? vec3(0.28, 0.010, 1.48) : vec3(0.24, 0.010, 1.18);
        vec3 purpleHi = hdrPass ? vec3(0.54, 0.038, 2.08) : vec3(0.44, 0.032, 1.62);
        vec3 goldCol = hdrPass ? vec3(2.24, 1.26, 0.10) : vec3(1.80, 1.02, 0.09);
        vec3 beadCol = hdrPass ? vec3(2.68, 1.64, 0.22) : vec3(2.12, 1.28, 0.16);
        vec3 violetTone = mix(purpleMid, purpleHi, smoothstep(0.28, 0.96, purpleProm));
        float combatGain = 1.0 + 0.22 * combat;

        if (!hdrPass) {
            float daySky = smoothstep(0.42, 0.96, lightLv);
            float umbraPad = eclipseUmbra * mix(0.32, 0.56, daySky);
            float darkMask = clamp(
                max(max(darkFeather * mix(0.72, 0.92, daySky), umbraPad), smoothstep(0.10, 0.44, purpleProm + goldProm) * 0.66),
                0.0, 0.92
            );
            float glowSum = clamp(purpleProm * 0.58 + goldProm * 0.94, 0.0, 1.18);
            outAlpha = clamp(max(darkMask, glowSum * 0.86), 0.0, 0.95);
            outRgb = vec3(0.0022, 0.0008, 0.0090) * darkMask
                + (violetTone * (purpleProm * 0.46) + goldCol * (goldProm * 0.84) + beadCol * (bailyFlare * 0.56 * radEnv))
                * breath * dayContrast * combatGain;
        } else {
            float pEmit = smoothstep(0.18, 0.96, purpleProm) * purpleProm * 0.44
                + (purpleLimbBand * 0.24 + purpleArc * 0.48) * radEnv;
            float gEmit = (smoothstep(0.18, 0.86, texA.b) * 0.72 + limbGoldRing * 0.96) * radEnv;
            outRgb = (violetTone * pEmit + goldCol * gEmit + beadCol * (bailyFlare * 0.94 * radEnv))
                * breath * combatGain * passGain;
            outAlpha = 1.0;
        }
    } else if (vSacredMode == 6) {
        // Mode 6: 三态 34 度倾斜黑曜引力吸积星环（极薄宇宙尘纱 + 冷靛紫对数旋流 + 灼金视界内丝）
        // Body 阶段铺薄暗宇宙尘纱（alpha<=0.55），Absorption HDR 阶段在 Alpha 通道输出 clearAlpha 清除前景重叠处 hdrGeo.a
        if (rad < 0.485 || rad > 0.992) {
            discard;
        }
        float innerCut = smoothstep(0.490, 0.525, rad);
        float outerCut = 1.0 - smoothstep(0.84, 0.985, rad);
        float diskEnv = innerCut * outerCut;
        if (diskEnv <= 0.003) {
            discard;
        }

        float ang = stSafeAtan(vLocal.y, vLocal.x);
        float spinFast = -cycle * 240.0;
        float spinSlow = -cycle * 108.0;
        float logR = log(max(rad, 0.48));
        // 极坐标双频对数螺线，模拟角动量守恒的引力吸积流丝
        float spiralA = sin(ang * 3.0 - logR * 18.0 + spinFast);
        float spiralB = sin(ang * 5.0 - logR * 28.0 + spinSlow * 1.4 + 1.7);
        vec2 rotU = rot2(vLocal, spinSlow) * 0.5 + 0.5;
        vec4 cTex = textureLod(Sampler4, clamp(rotU, vec2(0.003), vec2(0.997)), clamp(coronaLod + 0.35, 0.0, 3.2));
        float nWarp = sampleNoiseVal(vec3(cos(ang - logR * 3.2) * 2.6, sin(ang - logR * 3.2) * 2.6, StTime * 0.38 + rad * 2.4), hasNoise);

        float ridgeA = stSafePow(0.5 + 0.5 * sin(ang * 3.0 - logR * 20.0 + spinFast + (nWarp - 0.5) * 2.6), 4.6);
        float ridgeB = stSafePow(0.5 + 0.5 * sin(ang * 6.0 - logR * 34.0 + spinSlow * 1.8 - (nWarp - 0.5) * 2.2), 5.2);
        float streakVal = clamp((ridgeA * 0.78 + ridgeB * 0.46) * (0.52 + 0.48 * cTex.g + 0.25 * nWarp), 0.0, 1.15);

        float innerGoldFil = evalBand(rad - 0.522, 0.0075, pxRad) * (0.68 + 0.32 * sin(ang * 4.0 + spinFast * 0.6 + nWarp * 3.0));
        float midRingFil = evalBand(rad - 0.735, 0.0095, pxRad) * (0.45 + 0.55 * smoothstep(0.2, 0.9, spiralA * 0.5 + 0.5));
        float outerDust = smoothstep(0.52, 0.66, rad) * (1.0 - smoothstep(0.82, 0.97, rad)) * (0.45 + 0.55 * (0.5 + 0.5 * spiralB));

        float purpleBand = (streakVal * 0.88 + midRingFil * 0.56) * diskEnv;
        float goldBand = (innerGoldFil * 1.05 + smoothstep(0.74, 0.98, ridgeA) * smoothstep(0.50, 0.60, rad) * (1.0 - smoothstep(0.62, 0.76, rad)) * 0.36) * diskEnv;

        vec3 indigoMid = hdrPass ? vec3(0.28, 0.012, 1.54) : vec3(0.22, 0.010, 1.14);
        vec3 indigoHi = hdrPass ? vec3(0.58, 0.044, 2.24) : vec3(0.46, 0.036, 1.66);
        vec3 goldFilCol = hdrPass ? vec3(2.26, 1.28, 0.11) : vec3(1.80, 1.02, 0.09);
        vec3 violetCol = mix(indigoMid, indigoHi, smoothstep(0.25, 0.95, purpleBand));
        float combatGain = 1.0 + 0.24 * combat;

        if (!hdrPass) {
            // 薄宇宙尘纱暗底（alpha <= 0.52），横跨黑日下沿时不产生厚重灰带
            float dustAlpha = clamp((outerDust * 0.42 + cTex.r * 0.24 * diskEnv) * mix(0.78, 1.0, smoothstep(0.42, 0.96, lightLv)), 0.0, 0.52);
            float lineAlpha = clamp(purpleBand * 0.68 + goldBand * 0.88, 0.0, 0.82);
            outAlpha = clamp(max(dustAlpha, lineAlpha), 0.0, 0.84);
            outRgb = vec3(0.0020, 0.0007, 0.0085) * dustAlpha
                + (violetCol * (purpleBand * 0.56) + goldFilCol * (goldBand * 0.84)) * breath * dayContrast * combatGain;
        } else {
            float pEmit = (smoothstep(0.14, 0.95, purpleBand) * purpleBand * 0.74 + midRingFil * 0.36 * diskEnv);
            float gEmit = goldBand * 0.98;
            outRgb = (violetCol * pEmit + goldFilCol * gEmit) * breath * combatGain * passGain;
            // 仅在明亮流丝与内缘灼金丝处输出高 clearAlpha，流丝暗隙保持 0.0 露出死黑核心
            outAlpha = clamp(max(smoothstep(0.22, 0.78, purpleBand) * 0.74, smoothstep(0.16, 0.72, goldBand) * 0.86), 0.0, 0.86);
        }
    } else {
        // Mode 3: 浮空古龙诏纹飘带 / 一态冷紫镇狱封条（vLocal.x 沿全长 [0,1]，vLocal.y 沿带宽 [-1,1]）
        float uLen = stSaturate(vLocal.x);
        float crossAbs = abs(vLocal.y);
        float lenFade = smoothstep(0.0, 0.08, uLen) * (1.0 - smoothstep(0.92, 1.0, uLen));
        float bandFade = 1.0 - smoothstep(0.84, 1.0, crossAbs);
        float env = lenFade * bandFade;
        if (env <= 0.004) {
            discard;
        }

        float border = evalBand(crossAbs - 0.76, 0.055, pxY);
        float scrollU = uLen * 6.5 - StTime * (sealed ? 0.52 : 0.68);
        float theta = scrollU * 1.45;
        float rSample = 0.41 + vLocal.y * 0.095;
        vec2 ringUv = vec2(cos(theta), sin(theta)) * rSample + 0.5;
        vec4 runeTex = textureLod(Sampler2, clamp(ringUv, vec2(0.004), vec2(0.996)), 0.0);
        float runeInk = stSafePow(stSaturate(runeTex.g), 1.35) * (1.0 - smoothstep(0.45, 0.72, crossAbs));
        float flowWave = 0.66 + 0.34 * sin(uLen * 12.0 - StTime * 4.2);
        float pattern = clamp(border * 0.96 + runeInk * 1.08, 0.0, 1.32) * env;

        vec3 hue = evalSacredHue(form, sealed ? stSaturate(accent * 0.65 + border * 0.40) : stSaturate(0.35 + 0.65 * accent), smoothstep(0.25, 0.95, pattern), hdrPass);
        if (!hdrPass) {
            float ribbonBase = env * (0.28 + 0.16 * smoothstep(0.45, 0.95, lightLv));
            outAlpha = clamp(max(ribbonBase, pattern * 0.88), 0.0, 0.90);
            outRgb = vec3(0.007, 0.003, 0.020) * ribbonBase + hue * (pattern * 0.92 * flowWave * breath * dayContrast);
        } else {
            outRgb = hue * ((runeInk * 0.90 + border * 0.62) * env * flowWave * breath * passGain);
            outAlpha = 1.0;
        }
    }

    float finalVis = guard * vis * depthVis;
    if (!hdrPass) {
        float a = clamp(baseAlpha * outAlpha * finalVis, 0.0, 0.96);
        vec3 rgb = clamp(stSanitize(outRgb), vec3(0.0), vec3(2.8)) * (baseAlpha * finalVis);
        fragColor = vec4(rgb, a);
    } else {
        float hdrScale = baseAlpha * finalVis * finalVis;
        float hdrCap = (vSacredMode == 5 || vSacredMode == 6) ? 2.3 : ((vSacredMode == 4) ? 3.4 : 2.9);
        vec3 emit = clamp(stSanitize(outRgb * hdrScale), vec3(0.0), vec3(hdrCap));
        float outA = (vSacredMode == 6) ? clamp(outAlpha * baseAlpha * finalVis, 0.0, 0.88) : 0.0;
        if (max(emit.r, max(emit.g, emit.b)) < 0.004 && outA < 0.004) {
            discard;
        }
        fragColor = vec4(emit, outA);
    }
}
