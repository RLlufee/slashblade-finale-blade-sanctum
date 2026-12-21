// =================================================================================================
// 湮灭之刃交互式黑洞碎镜 Tooltip终端 · 黑洞光追与 360° 星渊裂隙外环公共库（零嵌套 #moj_import · OpenGL 3.2 Core）
//   - 供 ab_tooltip_blackhole.fsh 引入（前置依赖：st_common.glsl、ab_tooltip_lib.glsl）
//   - 包含：16 段二次贝塞尔测距、史瓦西零测地线加速度、深空针尖星空采样、5 层纺锤哈勃星云吸积盘薄片着色、
//          以及 360° 外环抱星渊裂隙环（前后半圈双输出 + 蓄力彗星头/锁止冲击波/磁吸刻度/点击脉冲）
// =================================================================================================

vec2 bhEvalQuadPt(vec2 p0, vec2 pc, vec2 p1, float t) {
    float omt = 1.0 - t;
    return (omt * omt) * p0 + (2.0 * omt * t) * pc + (t * t) * p1;
}

vec2 bhEvalQuadTan(vec2 p0, vec2 pc, vec2 p1, float t) {
    vec2 v = 2.0 * (1.0 - t) * (pc - p0) + 2.0 * t * (p1 - pc);
    return normalize(v + vec2(1.0e-5, 0.0));
}

// 与 Java / ab_tooltip_causal_field 严格同构的 16 段二次贝塞尔解析测距，保证高曲率弯折零折角
vec3 bhEvalQuadBezierDistPx(vec2 p, vec2 p0, vec2 pc, vec2 p1) {
    float minD2 = 1.0e12;
    float bestT = 0.5;
    float bestSide = 1.0;
    vec2 prev = p0;
    for (int s = 1; s <= 16; s++) {
        float u1 = float(s) * 0.0625;
        vec2 cur = bhEvalQuadPt(p0, pc, p1, u1);
        vec2 ba = cur - prev;
        vec2 pa = p - prev;
        float h = clamp(dot(pa, ba) / max(dot(ba, ba), 1.0e-4), 0.0, 1.0);
        vec2 diff = pa - ba * h;
        float d2 = dot(diff, diff);
        if (d2 < minD2) {
            minD2 = d2;
            float u0 = float(s - 1) * 0.0625;
            bestT = u0 + (u1 - u0) * h;
            bestSide = (ba.x * pa.y - ba.y * pa.x) >= 0.0 ? 1.0 : -1.0;
        }
        prev = cur;
    }
    return vec3(sqrt(minD2), bestT, bestSide);
}

float hash13(vec3 p3) {
    p3 = fract(p3 * 0.1031);
    p3 += dot(p3, p3.zyx + 31.32);
    return fract((p3.x + p3.y) * p3.z);
}

vec3 srgbToLinear(vec3 c) {
    return pow(max(c, vec3(0.0)), vec3(2.2));
}

// 史瓦西精确零测地线加速度：d²r/dλ² = -1.5 * rs * h² / r^5 * r
vec3 geodesicAccel(vec3 p, float h2, float rs) {
    float r2 = max(dot(p, p), 1.0e-5);
    float invR5 = inversesqrt(r2) / (r2 * r2);
    return (-1.5 * rs * h2 * invR5) * p;
}

// 深邃黑天鹅绒宇宙 + 针尖级四层恒星场（彻底压低灰蓝雾底，拉爆星海与黑洞反差！）
vec3 evalLensedCosmosHdr(sampler2D milkySampler, vec3 dir, float timeSec, float inBp) {
    vec3 d = normalize(dir);
    vec2 gxy = abRot2(0.58) * d.xy;
    vec3 gd = normalize(vec3(gxy.x, gxy.y, d.z));

    float phi = stSafeAtan(gd.z, gd.x);
    float theta = asin(clamp(gd.y, -1.0, 1.0));
    vec2 panoUv = vec2(fract(phi / ST_TAU + 0.28 + timeSec * 0.0014), stSaturate(theta / ST_PI + 0.5));

    vec3 rawMilky = srgbToLinear(textureLod(milkySampler, panoUv, 0.0).rgb);
    float mwLum = dot(rawMilky, vec3(0.2126, 0.7152, 0.0722));
    float mwBand = stSafePow(stSaturate((mwLum - 0.07) * 1.75), 2.8);
    float warmRatio = stSaturate(rawMilky.r / max(mwLum, 0.03) - 0.86);

    // 极纯深黑宇宙基底，只在银道浓密处透出极微弱的星蓝与暗紫薄雾
    vec3 cosmos = vec3(0.00012, 0.00024, 0.00085)
                + mix(vec3(0.014, 0.075, 0.42), vec3(0.16, 0.035, 0.46), warmRatio) * (mwBand * 0.14)
                + vec3(0.08, 0.48, 0.85) * (stSafePow(mwBand, 2.5) * 0.09);

    // 4 层高锐度针尖恒星：密布深空钻石尘埃，经引力透镜拉丝后呈纤细弯曲星轨！
    vec3 stars = vec3(0.0);
    for (int layer = 0; layer < 4; layer++) {
        float scale = (layer == 0) ? 56.0 : ((layer == 1) ? 112.0 : ((layer == 2) ? 198.0 : 310.0));
        vec3 p = gd * scale;
        vec3 cell = floor(p);
        vec3 f = fract(p) - 0.5;
        float rnd = hash13(cell + float(layer) * 47.3);
        float thresh = (layer == 0) ? 0.966 : ((layer == 1) ? 0.950 : ((layer == 2) ? 0.932 : 0.912));
        if (rnd > thresh) {
            vec3 jitter = vec3(
                hash13(cell + 11.3) - 0.5,
                hash13(cell + 27.9) - 0.5,
                hash13(cell + 53.1) - 0.5
            ) * 0.62;
            float dist = length(f - jitter);
            float sharp = (layer == 0) ? 22.0 : ((layer == 1) ? 28.0 : ((layer == 2) ? 34.0 : 40.0));
            float core = exp(-dist * sharp);
            float bright = stSafePow((rnd - thresh) / (1.0 - thresh), 1.45);
            float twinkle = 0.84 + 0.16 * sin(timeSec * (1.5 + rnd * 2.6) + rnd * 80.0);
            vec3 sCol = (fract(rnd * 17.3) > 0.72) ? vec3(0.45, 0.90, 1.00)
                      : ((fract(rnd * 9.1) > 0.34) ? vec3(0.96, 0.98, 1.00) : vec3(0.76, 0.52, 1.00));
            float gain = (layer == 0) ? 4.8 : ((layer == 1) ? 2.6 : ((layer == 2) ? 1.45 : 0.80));
            stars += sCol * (core * bright * twinkle * gain);
        }
    }

    vec3 outVoid = cosmos + stars;
    if (inBp > 0.002) {
        float lum = dot(outVoid, vec3(0.2126, 0.7152, 0.0722));
        float latLine = exp(-abs(fract(theta / ST_PI * 12.0) - 0.5) * 54.0);
        float lonLine = exp(-abs(fract(phi / ST_TAU * 24.0) - 0.5) * 54.0);
        vec3 bpSky = vec3(0.001, 0.0015, 0.0025)
                   + vec3(0.76, 0.85, 0.96) * ((latLine + lonLine) * 0.048)
                   + vec3(0.96, 0.99, 1.00) * (lum * 0.92);
        return mix(outVoid, bpSky, inBp);
    }
    return outVoid;
}

// 统一电影级双色温吸积盘调色（严格三阶电影反差：天鹅绒深黑暗尘 × 皇家蓝紫/清透洋粉 ↔ 午夜星海蓝/电光冰青 × 白炽浪尖）
vec3 evalDiskPalette(float temp, float lacySilk, float hotCrest, float doppler, float gFactor, float uNorm) {
    vec3 cDeepBlue = vec3(0.004, 0.036, 0.165);
    vec3 cStarBlue = vec3(0.022, 0.36, 0.88);
    vec3 cIceCyan  = vec3(0.18, 0.90, 1.00);
    vec3 cIceWhite = vec3(0.94, 0.99, 1.00);

    vec3 cDeepViol = vec3(0.024, 0.007, 0.095);
    vec3 cViolet   = vec3(0.32, 0.09, 0.82);
    vec3 cPinkLav  = vec3(0.96, 0.38, 0.94);
    vec3 cLavWhite = vec3(1.00, 0.92, 1.00);

    float sideBlue = smoothstep(0.70, 1.32, doppler);

    vec3 coolSide = mix(cDeepBlue, cStarBlue, stSaturate(temp * 0.48 + lacySilk * 0.72));
    coolSide = mix(coolSide, cIceCyan, stSaturate(lacySilk * 0.76 + hotCrest * 0.62));
    coolSide = mix(coolSide, cIceWhite, smoothstep(0.58, 1.12, temp * 0.50 + hotCrest * 0.90) * (0.46 + 0.54 * sideBlue));

    vec3 violDeep = mix(cDeepViol, vec3(0.018, 0.042, 0.18), smoothstep(0.38, 0.92, uNorm) * 0.36);
    vec3 violSide = mix(violDeep, cViolet, stSaturate(temp * 0.46 + lacySilk * 0.68));
    violSide = mix(violSide, cPinkLav, stSaturate(lacySilk * 0.68 + hotCrest * 0.74) * (0.72 + 0.28 * (1.0 - uNorm)));
    violSide = mix(violSide, cLavWhite, smoothstep(0.64, 1.15, temp * 0.48 + hotCrest * 0.92));

    vec3 col = mix(violSide, coolSide, sideBlue);
    float whiteHot = smoothstep(1.32, 2.08, gFactor * (0.60 + 0.68 * hotCrest + 0.32 * lacySilk)) * (0.46 + 0.54 * (1.0 - uNorm));
    return mix(col, vec3(0.98, 0.99, 1.00), stSaturate(whiteHot));
}

// 零双影、零噪点、外缘弧形回卷收束的哈勃 Curl 流体星云采样
vec4 sampleNebulaDiskFlow(sampler2D nebulaSampler, vec3 pos, float rCyl, float rIn, float uNorm, float timeSec, float layerSeed, float mainLod, float fineLod) {
    float logR = log(max(rCyl / rIn, 1.0));
    float outerWrap = uNorm * uNorm * 1.42;
    float rotMain = logR * (1.16 + layerSeed * 0.09) + outerWrap - timeSec * (0.088 + layerSeed * 0.010) + layerSeed * 0.85;
    float rotFine = logR * (1.64 - layerSeed * 0.07) + outerWrap * 1.15 - timeSec * (0.168 - layerSeed * 0.012) + 1.18 - layerSeed * 0.88;

    float mainScale = 0.126 + layerSeed * 0.008;
    float fineScale = 0.220 - layerSeed * 0.010;
    vec2 uvMain = (abRot2(rotMain) * pos.xz) * mainScale + vec2(layerSeed * 0.21, -layerSeed * 0.29);
    vec2 uvFine = (abRot2(rotFine) * pos.xz) * fineScale + vec2(0.41 - layerSeed * 0.23, 0.27 + layerSeed * 0.17);

    vec4 mainNeb = textureLod(nebulaSampler, uvMain, mainLod);
    vec4 fineNeb = textureLod(nebulaSampler, uvFine, fineLod);

    float cloudMass = stSaturate(mainNeb.r * (0.76 + 0.32 * fineNeb.r));
    float lacySilk  = stSaturate(mainNeb.g * 0.74 + fineNeb.g * (0.18 + 0.46 * mainNeb.r));
    float darkDust  = stSaturate(max(mainNeb.b * 0.90, mainNeb.b * 0.58 + fineNeb.b * 0.42));
    float hotCrest  = stSaturate(max(mainNeb.a * 0.88, fineNeb.a * (0.32 + 0.68 * mainNeb.r) * 0.78));
    return vec4(cloudMass, lacySilk, darkDust, hotCrest);
}

// 3D 紧致纺锤翼型吸积盘半厚分布
float evalDiskHalfHeight(float rCyl, float rIn, float rOut) {
    float u = stSaturate((rCyl - rIn) / max(rOut - rIn, 0.01));
    float arch = sin(u * ST_PI);
    return 0.036 + 0.235 * stSafePow(arch, 0.82) * (0.66 + 0.34 * (1.0 - u));
}

// 单层精确解析求交星云薄片着色器（5 层紧致纺锤收束 × 中段暗尘沟谷 × 蓬松弧形回卷收束云臂！）
vec4 evalNebulaSheetHdr(
    sampler2D nebulaSampler,
    vec3 hitPos,
    vec3 rayDir,
    float rs,
    float rIn,
    float rOut,
    float timeSec,
    float inBp,
    float sheetSign,
    int crossOrder,
    float energyPulse,
    float panelCalm
) {
    float r = length(hitPos.xz);
    if (r < rIn * 0.90 || r > rOut) {
        return vec4(0.0);
    }

    float uNorm = stSaturate((r - rIn) / max(rOut - rIn, 0.01));
    float ang = stSafeAtan(hitPos.z, hitPos.x);

    float absS = abs(sheetSign);
    float isCoreSheet = 1.0 - smoothstep(0.0, 0.15, absS);
    float hCur = evalDiskHalfHeight(r, rIn, rOut);
    float hFwd = evalDiskHalfHeight(min(r + 0.08, rOut), rIn, rOut);
    float dhdr = sheetSign * ((hFwd - hCur) / 0.08);
    vec2 radDir = hitPos.xz / max(r, 1.0e-4);
    vec3 sheetNorm = normalize(vec3(-radDir.x * dhdr, 1.0, -radDir.y * dhdr));
    float ndotv = abs(dot(normalize(rayDir), sheetNorm));
    float grazeLo = mix(0.025, 0.075, absS);
    float grazeHi = mix(0.145, 0.235, absS);
    float grazeFade = smoothstep(grazeLo, grazeHi, ndotv);
    if (grazeFade <= 0.002) {
        return vec4(0.0);
    }

    float orderFloat = float(crossOrder);
    float perspLod = clamp(log2(max(1.0 / max(ndotv, 0.085), 1.0) * (r / 3.4)) * 0.90, 0.0, 3.5) + orderFloat * 1.25;
    float mainLod = perspLod * 0.88 + absS * 0.34;
    float fineLod = perspLod * 1.28 + absS * 0.56 + 0.95;

    vec4 neb = sampleNebulaDiskFlow(nebulaSampler, hitPos, r, rIn, uNorm, timeSec, sheetSign, mainLod, fineLod);
    float cloudMask = smoothstep(0.08, 0.82, neb.r);
    float lacySilk  = stSafePow(neb.g, mix(1.12, 1.32, absS));
    float hotCrest  = smoothstep(0.20, 0.96, neb.a) * stSafePow(neb.a, 1.12) * mix(1.0, 0.36, absS);

    float lowerDustBoost = mix(1.34, 0.62, smoothstep(-0.85, 0.85, sheetSign));
    float darkDust = stSaturate(smoothstep(0.24, 0.82, neb.b) * smoothstep(0.05, 0.22, uNorm) * lowerDustBoost);

    float rimWarp = (neb.r - 0.48) * 0.16 + (neb.g - 0.45) * 0.07;
    float uRim = uNorm + rimWarp;
    float innerRamp = smoothstep(rIn * 0.90, rIn * (1.10 + absS * 0.12), r);
    float midValleyDip = 1.0 - 0.48 * exp(-pow((uRim - 0.53) / 0.148, 2.0)) * (0.52 + 0.48 * (1.0 - hotCrest));
    float rimCenter = 0.77 - absS * 0.055;
    float rimWidth  = 0.132 + absS * 0.038;
    float outerPinchArc = exp(-pow((uRim - rimCenter) / rimWidth, 2.0)) * smoothstep(0.15, 0.78, neb.r * 0.78 + neb.g * 0.40);
    float outerPinchWeight = (absS < 0.1) ? 0.62 : ((absS < 0.6) ? 0.46 : 0.18);

    float outerCutCloud = mix(0.76, cloudMask, smoothstep(0.08, 0.42, uNorm));
    float baseOuter = 1.0 - smoothstep(0.18, mix(0.92, 0.80, absS), uNorm + (0.46 - outerCutCloud) * 0.44);
    float outerContain = 1.0 - smoothstep(0.79, 0.995, uNorm + (0.44 - cloudMask) * 0.20);
    float radialProfile = (stSafePow(baseOuter, 1.15) * midValleyDip + outerPinchArc * outerPinchWeight) * outerContain;
    float iscoRidge = exp(-max(r - rIn * 1.02, 0.0) * 0.92) * (2.05 + energyPulse * 0.72) * (1.0 - absS * 0.46);
    float radialEnv = innerRamp * radialProfile * grazeFade;

    float beta = clamp(sqrt(0.52 * rs / max(r - rs * 0.72, rs * 0.48)), 0.14, 0.60);
    vec3 velDir = normalize(vec3(-sin(ang), 0.0, cos(ang)));
    float cosTheta = dot(velDir, -normalize(rayDir));
    float gamma = inversesqrt(max(1.0 - beta * beta, 0.15));
    float doppler = clamp(1.0 / max(gamma * (1.0 - beta * cosTheta), 0.30), 0.56, 2.22);
    float gravRedshift = sqrt(max(1.0 - rs / max(r, rs * 1.08), 0.30));
    float gFactor = clamp(doppler * gravRedshift, 0.54, 2.12);
    float beaming = stSafePow(gFactor, 1.12);

    float layerEmitW = (absS < 0.1) ? 1.02 : ((absS < 0.6) ? 0.66 : 0.28);
    float layerOpacW = (absS < 0.1) ? 0.66 : ((absS < 0.6) ? 0.46 : 0.24);
    float dustEmitDamp = mix(0.70, 1.08, smoothstep(-1.0, 0.45, sheetSign));

    float rimGlowBoost = outerPinchArc * (0.50 + 0.64 * lacySilk + 0.58 * hotCrest);
    float temp = stSaturate(stSafePow(1.0 - uNorm * 0.76, 1.14) * 0.60 + iscoRidge * 0.48 + hotCrest * 0.38 + outerPinchArc * 0.24 + isCoreSheet * 0.14);
    vec3 col = evalDiskPalette(temp, stSaturate(lacySilk + outerPinchArc * 0.26), stSaturate(hotCrest + outerPinchArc * 0.18), doppler, gFactor, uNorm);

    float innerFill = smoothstep(0.40, 0.0, uNorm) * (0.66 * (1.0 - absS * 0.50));
    float emitStr = (innerFill + (1.0 - innerFill) * (0.08 + 0.92 * cloudMask))
                  * (0.28 + 1.20 * lacySilk + 1.40 * hotCrest + innerFill * 1.16 + rimGlowBoost * 0.92)
                  * (1.0 - darkDust * 0.72) * dustEmitDamp;
    float orderGain = (crossOrder == 0) ? 0.94 : ((crossOrder == 1) ? 0.65 : 0.66);
    float hdrEnergy = radialEnv * emitStr * beaming * (1.04 + iscoRidge * 1.54) * layerEmitW * orderGain * (1.0 + energyPulse * 0.24) * panelCalm;

    vec3 emitHdr = col * hdrEnergy;
    float valleyDustAdd = exp(-pow((uRim - 0.53) / 0.145, 2.0)) * 0.26 * cloudMask;
    float dustOpac = (darkDust * (0.34 + 0.66 * cloudMask) + valleyDustAdd) * mix(0.95, 0.42, smoothstep(-1.0, 0.5, sheetSign));
    float opacity = stSaturate(radialEnv * ((0.22 + 0.56 * cloudMask) * layerOpacW + dustOpac * 0.54));

    if (inBp > 0.002) {
        if (isCoreSheet > 0.5) {
            float ringIso = exp(-abs(fract(r * 1.55) - 0.5) * 38.0);
            float radTick = exp(-abs(fract(ang / ST_PI * 8.0) - 0.5) * 34.0) * 0.42;
            float fineIso = smoothstep(0.32, 0.80, lacySilk) * 0.48;
            float bpVal = stSaturate((ringIso * 0.96 + radTick + fineIso) * radialEnv);
            vec3 bpEmit = vec3(0.95, 0.98, 1.00) * bpVal * (1.55 + iscoRidge * 0.80) * orderGain;
            emitHdr = mix(emitHdr, bpEmit, inBp);
            opacity = mix(opacity, stSaturate(bpVal * 0.90), inBp);
        } else {
            float bpVeil = stSaturate((lacySilk * 0.42 + cloudMask * 0.24) * radialEnv * layerEmitW * 0.30);
            emitHdr = mix(emitHdr, vec3(0.86, 0.93, 1.00) * bpVeil, inBp);
            opacity = mix(opacity, bpVeil * 0.42, inBp);
        }
    }

    return vec4(emitHdr, opacity);
}

// 360° 巨幅外环抱「深空星渊裂隙环」：同时输出背半圈 (outBackRing) 与前半圈 (outFrontRing)
// 集成：顺时针蓄力进度光弧 + 前沿炽白彗星头 + 闭合锁止冲击波 + 悬停磁吸高亮/刻度 + 单击双向对撞脉冲波！
void evalEmbracingCosmosRingBoth(
    sampler2D ridgeSampler,
    vec4 ringPinMeta,
    vec4 ringPulseMeta,
    vec2 pPx,
    vec4 panelRect,
    float timeSec,
    float orbitYaw,
    float orbitPitch,
    float inBp,
    float pinFlash,
    float ringVis,
    out vec4 outBackRing,
    out vec4 outFrontRing
) {
    outBackRing = vec4(0.0);
    outFrontRing = vec4(0.0);

    vec2 relPx = pPx - panelRect.xy;
    float panelDiag = length(panelRect.zw);
    if (panelDiag < 8.0) {
        return;
    }

    float roll = 0.55 + sin(orbitYaw) * 0.14;
    vec2 q = abRot2(-roll) * relPx;

    float expandMul = 1.0 + (1.0 - ringVis) * 0.055;
    float rx = panelDiag * 1.44 * expandMul;
    float ry = panelRect.w * (0.60 + 0.14 * abs(sin(orbitPitch))) * expandMul;

    vec2 en = vec2(q.x / max(rx, 1.0), q.y / max(ry, 1.0));
    float er = length(en);
    vec2 gradE = vec2(q.x / (rx * rx), q.y / (ry * ry));
    float distPx = abs(er - 1.0) / max(length(gradE), 1.0e-5);

    float pxScale = clamp(panelDiag / 356.0, 0.55, 2.20);
    float halfWidthPx = mix(7.5, 13.0, stSaturate(-en.y * 0.5 + 0.5)) * pxScale * mix(0.32, 1.0, ringVis);
    if (distPx > halfWidthPx * 4.8) {
        return;
    }

    float frontFactor = smoothstep(0.06, -0.06, en.y);
    float backFactor = 1.0 - frontFactor;
    float ang = stSafeAtan(en.y, en.x);

    float core = 1.0 - smoothstep(halfWidthPx * 0.56, halfWidthPx * 1.02, distPx);
    float rimLine = exp(-abs(distPx - halfWidthPx * 0.88) / max(halfWidthPx * 0.14, 1.0));
    float outerHalo = exp(-(distPx * distPx) / max(halfWidthPx * halfWidthPx * 2.6, 4.0));

    vec2 rUv = vec2(fract(ang / ST_TAU * 5.0 - timeSec * 0.032), fract((er - 1.0) * 6.5 + 0.5));
    vec4 mhd = textureLod(ridgeSampler, rUv, 0.2);
    float nebula = smoothstep(0.20, 0.86, mhd.b * 0.72 + mhd.r * 0.30);

    vec2 cSmall = floor(rUv * vec2(280.0, 14.0));
    float rs1 = abHash12(cSmall);
    float star1 = 0.0;
    if (rs1 > 0.86) {
        vec2 sl = fract(rUv * vec2(280.0, 14.0)) - 0.5;
        star1 = exp(-length(sl) * 11.0) * (0.55 + 0.45 * sin(timeSec * 3.2 + rs1 * 70.0));
    }
    vec2 cBig = floor(rUv * vec2(74.0, 4.0));
    float rs2 = abHash12(cBig + 29.1);
    float star2 = 0.0;
    if (rs2 > 0.935) {
        vec2 sl = fract(rUv * vec2(74.0, 4.0)) - 0.5;
        star2 = exp(-length(sl) * 13.0) * 2.2
              + exp(-abs(sl.x) * 32.0) * exp(-abs(sl.y) * 5.0) * 1.1
              + exp(-abs(sl.y) * 32.0) * exp(-abs(sl.x) * 5.0) * 1.1;
    }

    vec3 starTint = (fract(rs1 * 13.7) > 0.78) ? vec3(0.92, 0.36, 0.96)
                  : ((fract(rs1 * 5.3) > 0.40) ? vec3(0.14, 0.92, 1.00) : vec3(0.98, 0.99, 1.00));
    vec3 bodyCol = vec3(0.002, 0.004, 0.015)
                 + mix(vec3(0.03, 0.22, 0.90), vec3(0.36, 0.10, 0.94), 0.5 + 0.5 * sin(ang * 3.0 + mhd.g * 2.8)) * (nebula * 0.28)
                 + starTint * (star1 * 2.6 + star2 * 2.4);

    float edgeSign = sign(er - 1.0);
    vec3 edgeCol = mix(vec3(0.08, 0.88, 1.00), vec3(0.84, 0.32, 0.98), smoothstep(-0.3, 0.7, sin(ang * 2.0 + edgeSign * 0.9)) * 0.46);
    vec3 baseHdr = bodyCol * core + edgeCol * (rimLine * 1.35 + outerHalo * 0.08);
    float baseAlpha = stSaturate(core * 0.92 + rimLine * 0.84 + outerHalo * 0.10);

    float pinProg = stSaturate(ringPinMeta.x);
    float pinLocked = step(0.5, ringPinMeta.y);
    float ringHover = stSaturate(ringPinMeta.z);
    float hoverAng = ringPinMeta.w;
    float pulseAge = stSaturate(ringPulseMeta.x);
    float pulseOrig = ringPulseMeta.y;
    float stickyOn = step(0.5, ringPulseMeta.w);

    vec3 hdrCol = baseHdr;
    float alphaMod = baseAlpha;
    vec3 accentCyan = mix(vec3(0.16, 0.94, 1.00), vec3(0.96, 0.99, 1.00), inBp);
    vec3 accentWhite = vec3(0.97, 0.99, 1.00);

    if (stickyOn > 0.5 && pinLocked < 0.5) {
        float cwFrac = fract((ST_PI - ang) / ST_TAU);
        float fillGate = smoothstep(0.008, 0.036, pinProg);
        float startSoft = smoothstep(0.0, 0.012, cwFrac);
        float fillMask = (1.0 - smoothstep(pinProg - 0.014, pinProg + 0.008, cwFrac)) * fillGate * startSoft;

        float guideDash = 0.25 + 0.75 * smoothstep(0.05, 0.55, cos(ang * 36.0));
        vec3 guideHdr = mix(vec3(0.08, 0.32, 0.85), edgeCol, 0.45) * (rimLine * 0.16 * guideDash)
                      + vec3(0.001, 0.003, 0.010) * core;
        float guideAlpha = stSaturate(core * 0.09 + rimLine * 0.22 * guideDash);

        vec2 startQ = vec2(-rx, 0.0);
        float startDistPx = length(q - startQ);
        float startNode = exp(-(startDistPx * startDistPx) / max(halfWidthPx * halfWidthPx * 0.35, 6.0)) * fillGate;

        float trailFrac = clamp((pinProg - cwFrac) / 0.14, 0.0, 1.0);
        float trailGlow = (1.0 - trailFrac) * fillMask * (1.0 - smoothstep(0.98, 1.0, pinProg));
        vec3 filledHdr = baseHdr * (1.12 + trailGlow * 0.65) + accentCyan * (rimLine * (0.55 + trailGlow * 1.15));
        float filledAlpha = stSaturate(baseAlpha * 1.06 + trailGlow * 0.18);

        float headAng = ST_PI - pinProg * ST_TAU;
        vec2 headQ = vec2(cos(headAng) * rx, sin(headAng) * ry);
        float headDistPx = length(q - headQ);
        float headGate = smoothstep(0.012, 0.05, pinProg) * (1.0 - smoothstep(0.985, 1.0, pinProg));
        float headCore = exp(-(headDistPx * headDistPx) / max(halfWidthPx * halfWidthPx * 0.58, 10.0)) * headGate;
        float headHalo = exp(-headDistPx / max(halfWidthPx * 1.65, 8.0)) * headGate;
        vec3 cometHdr = accentWhite * (headCore * 3.4 + startNode * 1.4) + accentCyan * (headHalo * 0.95 + startNode * 0.8);

        hdrCol = mix(guideHdr, filledHdr, fillMask) + cometHdr;
        alphaMod = stSaturate(mix(guideAlpha, filledAlpha, fillMask) + headCore * 0.85 + headHalo * 0.25 + startNode * 0.55);
    } else {
        float closedFlow = stSafePow(0.5 + 0.5 * cos(ang * 2.0 - timeSec * 1.25), 7.0);
        hdrCol += accentCyan * (rimLine * closedFlow * 0.82);

        if (pinFlash > 0.005) {
            float shockR = (1.0 - pinFlash) * halfWidthPx * 3.0;
            float shockLine = exp(-pow((distPx - shockR) / max(halfWidthPx * 0.42, 2.2), 2.0)) * pinFlash;
            hdrCol += mix(accentCyan, accentWhite, 0.55) * (shockLine * 2.3 + rimLine * pinFlash * 1.65);
            alphaMod = max(alphaMod, stSaturate(shockLine * 0.72));
        }

        if (ringHover > 0.005) {
            float dHover = abs(stSafeAtan(sin(ang - hoverAng), cos(ang - hoverAng)));
            float hoverArc = exp(-(dHover * dHover) * 8.5) * ringHover;
            float tickBand = smoothstep(halfWidthPx * 0.52, halfWidthPx * 0.85, distPx)
                           * (1.0 - smoothstep(halfWidthPx * 1.15, halfWidthPx * 1.48, distPx));
            float ticks = smoothstep(0.84, 0.99, cos(ang * 72.0)) * tickBand * hoverArc;
            hdrCol += accentCyan * ((rimLine * 1.45 + outerHalo * 0.38) * hoverArc)
                    + accentWhite * (rimLine * 0.95 * hoverArc + ticks * 1.85);
            alphaMod = stSaturate(alphaMod + hoverArc * (rimLine * 0.28 + ticks * 0.45));
        }

        if (pulseAge > 0.001 && pulseAge < 0.999) {
            float travel = pulseAge * ST_PI;
            float dP1 = abs(stSafeAtan(sin(ang - (pulseOrig + travel)), cos(ang - (pulseOrig + travel))));
            float dP2 = abs(stSafeAtan(sin(ang - (pulseOrig - travel)), cos(ang - (pulseOrig - travel))));
            float pulseEnv = smoothstep(0.0, 0.06, pulseAge) * (1.0 - smoothstep(0.68, 1.0, pulseAge));
            float pulseWave = (exp(-(dP1 * dP1) * 46.0) + exp(-(dP2 * dP2) * 46.0)) * pulseEnv;
            float waveMask = core * 0.65 + rimLine * 1.35 + outerHalo * 0.32;
            hdrCol += mix(accentCyan, accentWhite, 0.48) * (pulseWave * waveMask * 2.45);
            alphaMod = stSaturate(alphaMod + pulseWave * 0.38);
        }
    }

    if (inBp > 0.002) {
        float lum = dot(hdrCol, vec3(0.2126, 0.7152, 0.0722));
        vec3 bpCol = vec3(0.002, 0.003, 0.004) * core + vec3(0.96, 0.99, 1.00) * (lum * 1.12);
        hdrCol = mix(hdrCol, bpCol, inBp);
    }

    float backDepthGain = mix(0.72, 1.0, frontFactor);
    if (backFactor > 0.002) {
        outBackRing = vec4(hdrCol, stSaturate(alphaMod * backFactor * backDepthGain));
    }
    if (frontFactor > 0.002) {
        outFrontRing = vec4(hdrCol, stSaturate(alphaMod * frontFactor));
    }
}
