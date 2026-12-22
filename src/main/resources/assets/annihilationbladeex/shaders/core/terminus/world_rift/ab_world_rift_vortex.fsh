#version 150

#ifdef GL_ARB_explicit_attrib_location
#extension GL_ARB_explicit_attrib_location : enable
layout(location = 0) out vec4 outColor;
layout(location = 1) out vec4 outEmit;
#else
out vec4 outColor;
out vec4 outEmit;
#endif

#moj_import <annihilationbladeex:st_common.glsl>
#moj_import <annihilationbladeex:st_relativity.glsl>
#moj_import <annihilationbladeex:ab_spatial_refraction.glsl>

// 湮灭之刃 SE 2「裂界·因果伤痕（神威）」Stage 4 电影级「弦月日蚀 × 线破圆空间撕裂」核心着色器
// 核心视觉宪法与硬性技术突破：
//  1. 彻底停用 42m 低清 WorldCapture 区块硬切，改用全连续平滑屏幕引力透镜 + 喉部深邃星渊暗腔，100% 根除犬牙锯齿与白昼蓝灰月牙；
//  2. 内置反暖色色散熔断器 + 极微冷棱镜微偏，100% 根除白昼蓝天-绿草交界处的屎黄/土橙色散脏边；
//  3. 只读采样 Stage 2a BodyMaskTex（GL_TEXTURE15），在前景扭曲实体像素处自动退让光子环与后盘，彻底根除「白圆环一刀切僵尸脸」；
//  4. 打破死板均匀 LED 白圈：采用强烈非对称「弦月冷蚀弧」+ 深邃暗尘埃 1024² 哈勃星云流体吸积盘；
//  5. 引入「线破圆」四拍空间撕裂母题：绷弦预备拍（发丝张力线）→ 临界裂界斩断（横贯斜轴漆黑空间断口 + 真实世界上下剪切错位滑移 + 冰青锋刃）→ 归寂光针；
//  6. 严格冷靛原画色板（极夜渊蓝 #03081C × 皇家深蓝 #123EA8 × 电光靛紫 #5C2EE8 × 空间冰青 #32E6FF × 铂银星白 #C8E2FF × 克制 ≤12% 裂界洋红，0% 暖金）与纯黑瓷白蓝图 CAD。

#define AB_RIFT_MAX 8
#define AB_BRIDGE_MAX 6

uniform sampler2D Sampler0;      // 线性 HDR 场景颜色 (RGBA16F)
uniform sampler2D Sampler1;      // 硬件原始深度 (R32F, [0..1])
uniform sampler2D Sampler3;      // 64x64 Void-and-Cluster 蓝噪声
uniform sampler3D Noise3D;       // GL_TEXTURE12 64³ Perlin-Worley + Curl 3D 噪声
uniform sampler2D PrevSceneEmit; // GL_TEXTURE13 上一 Stage 4 累积泛光源
uniform sampler2D NebulaDiskTex; // GL_TEXTURE14 1024² terminus_nebula_disk.png（或 256² DiskNoiseTex）
uniform sampler2D BodyMaskTex;   // GL_TEXTURE15 Stage 2a 预乘 Alpha 本体层（只读前景实体遮罩，零自采样）

uniform mat4 InvProj;
uniform mat4 InvView;
uniform mat4 ViewProj;
uniform float StTime;
uniform vec4 RiftMeta;    // x = vortexCount(0..8), y = bridgeCount(0..6), z = chromaticScale(<=0.25), w = hasNoise3D
uniform vec4 CaptureMeta; // x = reserved, y = hasBodyMask(0/1), z = blueprintMix(0..1), w = globalIntensity
uniform vec4 NebulaMeta;  // x = nebulaMode(1=1024 Hubble atlas, 0=256 fallback, -1=procedural), y = primarySteps(36..58)

uniform vec4 VortexPosRad[AB_RIFT_MAX];   // xyz = 相对相机 3D 奇点中心, w = 潮汐外径 outerR
uniform vec4 VortexAxisSpin[AB_RIFT_MAX]; // xyz = 奇点单位自旋轴 axisN, w = 螺旋扭角弧度 twistRad
uniform vec4 VortexState[AB_RIFT_MAX];    // x = 向心抽吸度, y = 视界阴影临界半径 b_c (= holeR), z = 强度, w = 临界裂界脉冲 snapPulse
uniform vec4 VortexMeta[AB_RIFT_MAX];     // x = spinSign(±1), y = preSnapTension(0..1), z = reboundPulse(0..1), w = handoffStretch(0..1)

uniform vec4 BridgeStart[AB_BRIDGE_MAX];  // xyz = 相对相机导轨起点, w = 强度
uniform vec4 BridgeEnd[AB_BRIDGE_MAX];    // xyz = 相对相机导轨终点, w = 脉动相位

in vec2 texCoord;

vec3 abProjectRelPoint(vec3 relPos) {
    vec4 clipPos = ViewProj * vec4(relPos, 1.0);
    float invW = 1.0 / max(abs(clipPos.w), 1.0e-4);
    vec2 ndc = clipPos.xy * invW;
    return vec3(ndc * 0.5 + 0.5, clipPos.w);
}

vec3 abRotateAroundAxis(vec3 v, vec3 axis, float angle) {
    float c = cos(angle);
    float s = sin(angle);
    return v * c + cross(axis, v) * s + axis * (dot(axis, v) * (1.0 - c));
}

// 3D 紧致纺锤翼型吸积盘半厚 H(r)
float evalRiftDiskHalfH(float rCyl, float rIn, float rOut, float rs) {
    float u = stSaturate((rCyl - rIn) / max(rOut - rIn, 0.01));
    float arch = sin(u * ST_PI);
    return rs * (0.042 + 0.255 * stSafePow(arch, 0.82) * (0.68 + 0.32 * (1.0 - u)));
}

// 电影级深邃冷靛相对论双色温调色（压低白昼泛白，强调极夜渊蓝→皇家深蓝→空间冰青→铂银冷锋，背侧克制 ≤10% 裂界洋红，0% 暖金）
vec3 evalRiftColdPalette(float temp, float lacySilk, float hotCrest, float doppler, float gFactor, float uNorm, float snapPulse) {
    vec3 cAbyss   = vec3(0.0014, 0.0052, 0.028);
    vec3 cRoyal   = vec3(0.012, 0.110, 0.580);
    vec3 cCyan    = vec3(0.085, 0.820, 1.000);
    vec3 cIceW    = vec3(0.900, 0.975, 1.000);

    vec3 cDeepInd = vec3(0.008, 0.004, 0.052);
    vec3 cIndigo  = vec3(0.165, 0.052, 0.780);
    vec3 cMag     = vec3(0.680, 0.115, 0.760);
    vec3 cLavW    = vec3(0.880, 0.820, 0.980);

    float sideCyan = smoothstep(0.72, 1.38, doppler);

    vec3 approachCol = mix(cAbyss, cRoyal, stSaturate(temp * 0.46 + lacySilk * 0.70));
    approachCol = mix(approachCol, cCyan, stSaturate(lacySilk * 0.74 + hotCrest * 0.64));
    approachCol = mix(approachCol, cIceW, smoothstep(0.60, 1.12, temp * 0.44 + hotCrest * 0.90) * (0.45 + 0.55 * sideCyan));

    vec3 recedeCol = mix(cDeepInd, cRoyal * 0.55 + cIndigo * 0.45, smoothstep(0.32, 0.92, uNorm) * 0.36);
    recedeCol = mix(recedeCol, cIndigo, stSaturate(temp * 0.44 + lacySilk * 0.68));
    recedeCol = mix(recedeCol, cMag, stSaturate(lacySilk * 0.28 + hotCrest * (0.36 + 0.22 * snapPulse)) * (0.52 + 0.48 * (1.0 - uNorm)));
    recedeCol = mix(recedeCol, cLavW, smoothstep(0.72, 1.18, temp * 0.40 + hotCrest * 0.82) * 0.52);

    vec3 col = mix(recedeCol, approachCol, sideCyan);
    float whiteHot = smoothstep(1.36, 2.08, gFactor * (0.54 + 0.66 * hotCrest + 0.28 * lacySilk)) * (0.42 + 0.58 * (1.0 - uNorm));
    return mix(col, vec3(0.95, 0.985, 1.00), stSaturate(whiteHot));
}

// 采样 1024² 哈勃 Curl 星云图集（带 256² DiskNoiseTex 与程序化双级兜底）
vec4 sampleRiftNebulaFlow(
    vec2 diskXY,
    float rCyl,
    float rIn,
    float uNorm,
    float spinSign,
    float sheetSign,
    float seed,
    float mainLod,
    float fineLod,
    float nebulaMode,
    float hasNoise
) {
    float logR = log(max(rCyl / max(rIn, 1.0e-4), 1.0));
    float outerWrap = uNorm * uNorm * 1.62;
    float rotMain = (logR * (1.36 + sheetSign * 0.08) + outerWrap - StTime * (0.82 + sheetSign * 0.06)) * spinSign + seed * 4.2;
    float rotFine = (logR * (1.92 - sheetSign * 0.07) + outerWrap * 1.22 - StTime * (1.42 - sheetSign * 0.08)) * spinSign + 1.35 - seed * 3.1;

    float invScale = 1.0 / max(rIn * 2.45, 0.12);
    float cM = cos(rotMain), sM = sin(rotMain);
    float cF = cos(rotFine), sF = sin(rotFine);
    vec2 pScaled = diskXY * invScale;
    vec2 uvMain = vec2(cM * pScaled.x - sM * pScaled.y, sM * pScaled.x + cM * pScaled.y) * (0.32 + sheetSign * 0.02) + vec2(seed * 0.37, -seed * 0.29);
    vec2 uvFine = vec2(cF * pScaled.x - sF * pScaled.y, sF * pScaled.x + cF * pScaled.y) * (0.58 - sheetSign * 0.025) + vec2(0.41 - seed * 0.23, 0.27 + seed * 0.19);

    vec4 res;
    if (nebulaMode > 0.5) {
        vec4 m = textureLod(NebulaDiskTex, uvMain, mainLod);
        vec4 f = textureLod(NebulaDiskTex, uvFine, fineLod);
        float cloudMass = stSaturate(m.r * (0.72 + 0.36 * f.r));
        float lacySilk  = stSaturate(m.g * 0.70 + f.g * (0.22 + 0.48 * m.r));
        float darkDust  = stSaturate(max(m.b * 0.92, m.b * 0.58 + f.b * 0.46));
        float hotCrest  = stSaturate(max(m.a * 0.86, f.a * (0.34 + 0.66 * m.r) * 0.78));
        res = vec4(cloudMass, lacySilk, darkDust, hotCrest);
    } else if (nebulaMode > -0.5) {
        vec4 m = textureLod(NebulaDiskTex, uvMain * 1.15, mainLod);
        vec4 f = textureLod(NebulaDiskTex, uvFine * 1.15, fineLod);
        float cloudMass = stSaturate(m.r * 0.62 + f.g * 0.38);
        float lacySilk  = stSaturate(m.b * 0.68 + f.b * 0.45);
        float darkDust  = stSaturate((1.0 - m.r) * 0.68 + (1.0 - m.g) * 0.34);
        float hotCrest  = stSaturate(m.b * (0.45 + 0.75 * f.a));
        res = vec4(cloudMass, lacySilk, darkDust, hotCrest);
    } else {
        vec4 n1 = (hasNoise > 0.5) ? textureLod(Noise3D, vec3(uvMain, logR * 0.25 - StTime * 0.12), 0.0) : vec4(0.5);
        vec4 n2 = (hasNoise > 0.5) ? textureLod(Noise3D, vec3(uvFine + n1.rg * 0.2, logR * 0.45 - StTime * 0.20), 0.0) : vec4(0.5);
        res = vec4(n1.r * 0.6 + n2.r * 0.4, n1.g * 0.65 + n2.g * 0.45, 1.0 - n1.r, n1.g * n2.a);
    }

    if (hasNoise > 0.5) {
        vec4 curlS = textureLod(Noise3D, vec3(uvMain * 0.72, sheetSign * 0.22 - StTime * 0.11 + seed), 0.0);
        res.x = stSaturate(res.x * (0.76 + 0.42 * curlS.r));
        res.y = stSaturate(res.y * (0.80 + 0.36 * curlS.a));
        res.w = stSaturate(res.w * (0.78 + 0.46 * curlS.g));
    }
    return res;
}

// 单层精确解析求交 3D 纺锤哈勃星云薄片着色（强暗尘埃压底 × 精致丝绸星流，绝不糊成白雾）
void evalRiftNebulaSheet(
    vec3 hitP,
    vec3 hitV,
    vec3 dU,
    vec3 dV,
    vec3 dN,
    float rs,
    float rIn,
    float rOut,
    float spinSign,
    float sheetSign,
    int crossOrder,
    float snapPulse,
    float seed,
    float nebulaMode,
    float hasNoise,
    float bpMix,
    out vec3 outEmitHdr,
    out vec3 outDustRgb,
    out float outOpacity,
    out float outCad
) {
    outEmitHdr = vec3(0.0);
    outDustRgb = vec3(0.0);
    outOpacity = 0.0;
    outCad = 0.0;

    vec2 diskXY = vec2(dot(hitP, dU), dot(hitP, dV));
    float r = length(diskXY);
    if (r < rIn * 0.88 || r > rOut) {
        return;
    }

    float uNorm = stSaturate((r - rIn) / max(rOut - rIn, 1.0e-3));
    float ang = stSafeAtan(diskXY.y, diskXY.x);
    float absS = abs(sheetSign);
    float isCore = 1.0 - smoothstep(0.0, 0.15, absS);

    float hCur = evalRiftDiskHalfH(r, rIn, rOut, rs);
    float hFwd = evalRiftDiskHalfH(min(r + rs * 0.12, rOut), rIn, rOut, rs);
    float dhdr = sheetSign * ((hFwd - hCur) / max(rs * 0.12, 1.0e-4));
    vec2 rad2 = diskXY / max(r, 1.0e-4);
    vec3 sheetNorm = normalize(dN - (dU * rad2.x + dV * rad2.y) * dhdr);
    float ndotv = abs(dot(hitV, sheetNorm));
    float grazeFade = smoothstep(mix(0.032, 0.175, absS), mix(0.185, 0.440, absS), ndotv);
    if (grazeFade <= 0.002) {
        return;
    }

    float orderF = float(crossOrder);
    float perspLod = clamp(log2(max(1.0 / max(ndotv, 0.085), 1.0) * (r / max(rs * 3.4, 0.15))) * 0.90, 0.0, 3.8) + orderF * 1.15 + uNorm * 1.10;
    vec4 neb = sampleRiftNebulaFlow(diskXY, r, rIn, uNorm, spinSign, sheetSign, seed, perspLod * 0.85 + absS * 0.42, perspLod * 1.25 + absS * 0.65 + 0.95, nebulaMode, hasNoise);

    float cloudMask = smoothstep(0.10, 0.84, neb.x);
    float lacySilk  = stSafePow(neb.y, mix(1.18, 1.44, absS));
    float darkDust  = stSaturate(smoothstep(0.18, 0.78, neb.z) * smoothstep(0.04, 0.20, uNorm));
    float hotCrest  = smoothstep(0.26, 0.96, neb.w) * stSafePow(neb.w, 1.25) * mix(1.0, 0.34, absS);

    float rimWarp = (neb.x - 0.48) * 0.16 + (neb.y - 0.45) * 0.07;
    float uRim = uNorm + rimWarp;
    float innerRamp = smoothstep(rIn * 0.88, rIn * (1.10 + absS * 0.14), r);
    float midValley = 1.0 - 0.24 * exp(-pow((uRim - 0.50) / 0.17, 2.0)) * (0.55 + 0.45 * (1.0 - hotCrest));
    float outerPinch = exp(-pow((uRim - (0.62 - absS * 0.05)) / (0.22 + absS * 0.05), 2.0)) * smoothstep(0.16, 0.78, neb.x * 0.82 + neb.y * 0.34);
    float baseOuter = 1.0 - smoothstep(0.14, mix(0.92, 0.78, absS), uNorm + (0.46 - mix(0.78, cloudMask, smoothstep(0.08, 0.42, uNorm))) * 0.38);
    float outerContain = 1.0 - smoothstep(0.64, 0.975, uNorm + (0.40 - cloudMask) * 0.22);
    float radialEnv = innerRamp * (stSafePow(baseOuter, 1.32) * midValley + outerPinch * mix(0.22, 0.05, absS)) * outerContain * grazeFade;

    float iscoRidge = exp(-max(r - rIn * 1.04, 0.0) / max(rs * 1.25, 0.06)) * (1.55 + snapPulse * 0.85) * (1.0 - absS * 0.45);

    // 真实开普勒相对论切向多普勒聚束：强化迎面冷冰青与背离暗渊的不对称雕塑反差！
    float beta = clamp(sqrt(0.50 * rs / max(r - rs * 0.68, rs * 0.48)), 0.12, 0.54);
    vec3 velDir = normalize((-sin(ang) * dU + cos(ang) * dV) * spinSign);
    float cosTheta = dot(velDir, -hitV);
    float gamma = inversesqrt(max(1.0 - beta * beta, 0.18));
    float doppler = clamp(1.0 / max(gamma * (1.0 - beta * cosTheta), 0.32), 0.52, 2.18);
    float gravRed = sqrt(max(1.0 - rs / max(r, rs * 1.08), 0.32));
    float gFactor = clamp(doppler * gravRed, 0.48, 2.08);
    // 提高多普勒聚束幂次（1.42），让迎面侧如丝绸锋刃、背离侧深沉如暗夜星雾
    float beaming = stSafePow(gFactor, 1.42);

    float layerEmitW = (absS < 0.1) ? 0.82 : ((absS < 0.65) ? 0.54 : 0.28);
    float layerOpacW = (absS < 0.1) ? 0.74 : ((absS < 0.65) ? 0.50 : 0.30);
    float orderGain  = (crossOrder == 0) ? 1.00 : ((crossOrder == 1) ? 0.72 : 0.52);

    float temp = stSaturate(stSafePow(1.0 - uNorm * 0.74, 1.12) * 0.54 + iscoRidge * 0.38 + hotCrest * 0.42 + outerPinch * 0.22 + isCore * 0.12);
    vec3 col = evalRiftColdPalette(temp, stSaturate(lacySilk + outerPinch * 0.24), stSaturate(hotCrest + outerPinch * 0.20), doppler, gFactor, uNorm, snapPulse);

    float innerFill = smoothstep(0.42, 0.0, uNorm) * (0.64 * (1.0 - absS * 0.45));
    float emitStr = (innerFill + (1.0 - innerFill) * (0.12 + 0.88 * cloudMask))
                  * (0.34 + 1.12 * lacySilk + 1.48 * hotCrest + innerFill * 0.92 + outerPinch * 0.64)
                  * (1.0 - darkDust * 0.64);
    float hdrEnergy = radialEnv * emitStr * beaming * (1.24 + iscoRidge * 1.15) * layerEmitW * orderGain * (1.0 + snapPulse * 0.36);

    outEmitHdr = col * hdrEnergy;
    // 强化极夜暗尘埃遮挡基底：在白昼亮草地上直接垫出深邃的墨蓝实体星云
    float dustOpac = (darkDust * (0.58 + 0.50 * cloudMask) + exp(-pow((uRim - 0.48) / 0.16, 2.0)) * 0.28 * cloudMask);
    outOpacity = stSaturate(radialEnv * ((0.46 + 0.60 * cloudMask) * layerOpacW + dustOpac * 0.60));
    outDustRgb = mix(vec3(0.0014, 0.0048, 0.026), col * 0.24, 0.34 * lacySilk);

    if (bpMix > 0.004 && isCore > 0.5) {
        float ringIso = exp(-abs(fract(r / max(rs * 0.95, 0.08)) - 0.5) * 34.0);
        float radTick = exp(-abs(fract(ang / ST_PI * 8.0) - 0.5) * 30.0) * 0.42;
        float fineIso = smoothstep(0.32, 0.84, lacySilk) * 0.52;
        outCad = stSaturate((ringIso * 0.95 + radTick + fineIso) * radialEnv * orderGain);
    }
}

// 评估单个真·Binet RK4 弦月日蚀 × 线破圆空间撕裂奇点
void evalSingularity3D(
    int idx,
    vec3 rd,
    vec3 scenePos,
    float sceneT,
    float isSky,
    float hasNoise,
    float nebulaMode,
    int primarySteps,
    float bpMix,
    float entityFrontMask,
    inout vec3 accumRdDelta,
    inout vec3 accumDispAxis,
    inout float maxRefractDist,
    inout float maxThroatMix,
    inout float maxHorizonMask,
    inout float maxDarken,
    inout vec3 accumDiskDust,
    inout float accumDiskCover,
    inout vec3 accumDiskEmit,
    inout vec3 accumTerrainEmit,
    inout float accumCadLines
) {
    vec4 posRad = VortexPosRad[idx];
    vec4 state = VortexState[idx];
    float outerR = posRad.w;
    float intensity = state.z;
    if (outerR <= 0.05 || intensity <= 0.002) {
        return;
    }

    vec3 center = posRad.xyz;
    float tc = dot(center, rd);
    if (tc <= 0.08) {
        return;
    }

    float occMask = smoothstep(tc - outerR * 0.92, tc - outerR * 0.14, sceneT);
    if (occMask <= 0.002) {
        return;
    }

    vec4 axisSpin = VortexAxisSpin[idx];
    vec4 meta = VortexMeta[idx];
    vec3 axisN = normalize(axisSpin.xyz + vec3(0.0, 1.0e-6, 0.0));
    vec3 axisU;
    vec3 axisV;
    stSafeOrthoBasis(axisN, axisU, axisV);

    float spinSign = (meta.x >= 0.0) ? 1.0 : -1.0;
    float preSnap  = clamp(meta.y, 0.0, 1.0);
    float rebound  = clamp(meta.z, 0.0, 1.0);
    float handoff  = clamp(meta.w, 0.0, 1.0);
    float snapPulse = clamp(state.w, 0.0, 1.0);
    float holeR = max(state.y, 0.04); // 视界阴影临界半径 b_c = 2.598076 * rs
    float seed = float(idx) * 0.371 + 0.13;

    vec3 bVec = rd * tc - center;
    float bDist = length(bVec);

    vec3 viewZ = normalize(center);
    vec3 worldUp = (abs(viewZ.y) < 0.92) ? vec3(0.0, 1.0, 0.0) : vec3(1.0, 0.0, 0.0);
    vec3 camU = normalize(cross(worldUp, viewZ));
    vec3 camV = normalize(cross(viewZ, camU));

    // 奇点斜裂轴（黄金电影倾角 16°~24°）：驱动「线破圆」绷弦预备拍、临界空间断口与收口冷青光针
    float tearTilt = (0.28 + 0.14 * fract(seed * 7.13)) * spinSign;
    float cT = cos(tearTilt), sT = sin(tearTilt);
    vec3 tearDir = normalize(camU * cT + camV * sT);
    vec3 tearNrm = normalize(-camU * sT + camV * cT);
    float uTear = dot(bVec, tearDir);
    float vTear = dot(bVec, tearNrm);

    // ── A. 真 3D 世界坐标纯净折射激波（仅在临界裂界爆发时由内向外推开一圈干净空间震波，零色散脏边！） ──
    if (snapPulse > 0.015 || rebound > 0.015) {
        float wProg = (snapPulse > 0.015) ? (1.0 - sqrt(snapPulse)) : (1.0 - rebound * 0.82);
        float wAmp = max(snapPulse * 0.82, rebound * 0.42) * intensity * occMask;
        float shockR = mix(holeR * 1.45, outerR * 1.68, wProg);
        float shellW = max(0.065, shockR * 0.056);
        float nShock = stNoise3(normalize(bVec + axisU * 1.0e-5) * 4.2 + vec3(seed * 6.1, StTime * 1.1, -seed * 4.3));
        float shellDelta = (bDist - shockR) + (nShock - 0.5) * shellW * 2.2;
        if (abs(shellDelta) < shellW * 2.8) {
            float x = shellDelta / shellW;
            float waveDeriv = -2.0 * x * exp(-x * x);
            float crest = exp(-x * x * 5.0) * (0.45 + 0.70 * nShock);
            vec3 outDir = normalize(bVec + axisU * 1.0e-5);
            accumRdDelta += outDir * (waveDeriv * 0.058 * wAmp * (1.0 - wProg * 0.65));
            accumDispAxis += outDir * (crest * 0.0038 * wAmp);
            accumDiskEmit += mix(abPhaseRoyalBlue(0.5), abPhaseCyan(0.56), 0.72) * (crest * wAmp * (1.0 - wProg) * 0.34) * (1.0 - entityFrontMask * 0.75);
            if (bpMix > 0.005) {
                accumCadLines += crest * wAmp * 0.45;
            }
        }
    }

    // ── B. 地面重压重力阴影坑 + 5 道克制深渊暗槽裂纹（先暗压白昼草地立住对比，裂界爆点才燃起冷靛寒芒） ──
    if (isSky < 0.5) {
        vec3 toSurf = scenePos - center;
        float surfDist = length(toSurf);
        float surfR = surfDist / max(outerR * 1.16, 0.12);
        if (surfR < 1.18) {
            float sPhi = stSafeAtan(toSurf.z, toSurf.x);
            float nCoarse = stNoise3(toSurf * 0.88 + vec3(seed * 7.3, 0.0, seed * 5.1));
            float nMid    = stNoise3(toSurf * 2.35 + vec3(nCoarse * 1.4, seed * 3.7, -nCoarse * 1.2));

            // 宽厚深邃的重力压暗池：在白昼高亮度草地上天然压出电影暗台，让纯黑奇点与冰青断口极具压迫感！
            float horizR = length(toSurf.xz) / max(outerR * 1.16, 0.12);
            float craterPit = exp(-horizR * horizR * 5.8) * 0.82;
            float wellDark  = smoothstep(1.12, 0.04, surfR + (nCoarse - 0.5) * 0.24) * 0.68 * intensity;

            float warpedPhi = sPhi + stSafePow(max(surfR, 0.08), 0.72) * 1.15 * spinSign
                + (nCoarse - 0.5) * 0.82 + (nMid - 0.5) * 0.34;
            float sector = warpedPhi * (5.0 / ST_TAU);
            float sectorId = floor(sector);
            float sectorFrac = abs(fract(sector) - 0.5);
            float branchLen = 0.58 + 0.42 * fract(sin(sectorId * 91.7 + seed * 37.0) * 43758.5);
            float mainWidth = mix(0.032, 0.007, clamp(surfR / branchLen, 0.0, 1.0));
            float pitMask = smoothstep(0.14, 0.36, horizR + (nMid - 0.5) * 0.10);
            float mainCrack = exp(-sectorFrac / max(mainWidth, 0.006))
                * smoothstep(branchLen + 0.06, branchLen * 0.22, surfR) * pitMask;

            float trench = exp(-sectorFrac / (mainWidth * 4.2)) * smoothstep(branchLen + 0.10, 0.18, surfR) * pitMask * 0.78;
            maxDarken = max(maxDarken, clamp(wellDark + (trench + craterPit) * intensity, 0.0, 0.92));

            // 蓄压期极低调深蓝暗裂，临界撕裂瞬间才骤然绽出寒锐冰青裂纹，绝不画满地大白线抢主焦点！
            float crackGlowGain = 0.38 + 0.32 * preSnap + 1.15 * snapPulse;
            vec3 crackCol = mix(abPhaseRoyalBlue(0.48), abPhaseElectricIndigo(0.56), 0.40 + 0.30 * nMid);
            crackCol = mix(crackCol, abPhaseCyan(0.56), smoothstep(0.28, 0.82, mainCrack));
            crackCol += abPhaseIceWhite(0.60) * (stSafePow(mainCrack, 3.2) * (0.45 + 0.95 * snapPulse));

            accumTerrainEmit += crackCol * (mainCrack * intensity * crackGlowGain) * (1.0 - entityFrontMask * 0.85);
            if (bpMix > 0.005) {
                accumCadLines += smoothstep(0.28, 0.80, mainCrack) * intensity * 0.88;
            }
        }
    }

    // ── C. 物理比例与「线破圆」空间撕裂断口求值（宏大深邃 11.8x 哈勃星云盘 × 有限长纺锤尖锋裂隙！） ──
    float rs = holeR / 2.59807621;
    float rIn = rs * 1.85;
    float rOut = min(outerR * 1.06, rs * 11.8);
    float lensR = max(rOut * 1.48, outerR * 1.46);

    // ── C1. 线破圆空间撕裂断口（有限长锐利纺锤破界裂隙：避开纯黑视界球心、在左右两侧张裂深渊并锐减成针尖，彻底告别直穿屏幕的双铁轨！） ──
    float tearActive = max(max(preSnap, snapPulse), rebound * 0.85);
    if (tearActive > 0.01 && abs(uTear) < outerR * 1.32 && abs(vTear) < outerR * 0.78) {
        float wInt = intensity * occMask;
        // 黄金构图长度：在画面内左右优雅破出吸积盘外缘约 1.05x outerR，两尖锐减刺空消逝！
        float tearHalfLen = outerR * (0.34 + 0.46 * preSnap + 0.66 * stSafePow(snapPulse, 0.52) + 0.28 * rebound);
        float uNormT = abs(uTear) / max(tearHalfLen, 0.25);
        if (uNormT < 1.0) {
            // 剧烈纺锤收尖包络 + 有机三频碎裂折痕（如刀锋狠狠扯开现实画布！）
            float spindle = stSafePow(max(1.0 - uNormT * uNormT, 0.0), 2.40);
            float tipFade = stSafePow(max(1.0 - uNormT, 0.0), 2.10);
            float nJagA = stNoise3(vec3(uTear * 2.8 + seed * 9.1, StTime * 1.1 * spinSign, seed * 3.7)) - 0.5;
            float nJagB = stNoise3(vec3(uTear * 7.6 - seed * 4.3, -StTime * 1.8, seed * 6.5)) - 0.5;
            float nJagC = stNoise3(vec3(uTear * 16.0 + seed * 2.1, StTime * 2.6, -seed * 5.2)) - 0.5;
            float jagWave = (nJagA * 0.56 + nJagB * 0.30 + nJagC * 0.14) * holeR * 0.44 * spindle * (0.30 + 0.70 * snapPulse);
            float vDist = abs(vTear - jagWave);
            float sideSign = (vTear - jagWave >= 0.0) ? 1.0 : -1.0;

            // 1) 真实世界沿纺锤裂口的上下错位撕裂滑移（Shear Tear Fault）
            float shearBand = exp(-vDist / max(holeR * 1.15, 0.22)) * spindle;
            float shearPower = (0.032 * preSnap + 0.185 * stSafePow(snapPulse, 0.70)) * wInt;
            if (shearPower > 0.002) {
                accumRdDelta += tearDir * (sideSign * shearPower * shearBand)
                              + tearNrm * (sideSign * shearPower * 0.32 * exp(-vDist / max(holeR * 0.42, 0.10)) * spindle);
                accumDispAxis += tearNrm * (shearPower * 0.015 * exp(-vDist / max(holeR * 0.25, 0.05)) * spindle);
                maxRefractDist = min(maxRefractDist, min(tc * 0.55, max(tc - 1.80, 0.35)));
            }

            // 2) 漆黑深渊撕裂缝本体：自黑洞两侧张裂撕出，向外呈单尖刀锋收拢，零平行双轨感！
            float crackW = holeR * (0.005 * preSnap + 0.28 * stSafePow(snapPulse, 0.70)) * stSafePow(spindle, 1.55);
            float tearAbyss = (snapPulse > 0.02)
                ? (1.0 - smoothstep(crackW * 0.45, crackW * 1.05 + 0.004, vDist)) * spindle * stSafePow(snapPulse, 0.62) * wInt
                : 0.0;
            maxHorizonMask = max(maxHorizonMask, tearAbyss * 0.98);

            // 裂口周边深邃极夜压暗带
            float tearDarkHalo = exp(-vDist / max(holeR * 0.55 * (0.20 + 0.80 * spindle), 0.045)) * tipFade * max(preSnap * 0.36, snapPulse * 0.88) * wInt;
            maxDarken = max(maxDarken, clamp(tearDarkHalo, 0.0, 0.92));

            // 3) 绝对守住纯黑黑洞球心！仅在视界外缘（bDist > holeR * 0.92）向外爆发出极锐单锋空间撕裂刀光！
            float outsideHorizon = smoothstep(holeR * 0.88, holeR * 1.18, bDist);
            float lipDist = abs(vDist - crackW * 0.96);
            float coreWidth = max(holeR * (0.008 + 0.020 * spindle), 0.0036);
            float haloWidth = max(holeR * (0.038 + 0.088 * spindle), 0.012);
            float razorCore = exp(-lipDist / coreWidth) * tipFade * outsideHorizon;
            float razorHalo = exp(-lipDist / haloWidth) * spindle * outsideHorizon;
            float needleCore = exp(-vDist / max(holeR * 0.011, 0.0032)) * stSafePow(max(1.0 - uNormT * uNormT, 0.0), 2.8) * outsideHorizon;

            // 上唇炽锐空间冰青，下唇幽深电光靛紫 + 极克制裂界洋红空间电弧微芒
            float lipAsym = (sideSign > 0.0) ? 1.18 : 0.62;
            float magSpark = smoothstep(0.56, 0.92, stNoise3(vec3(uTear * 8.2, StTime * 4.5, seed * 8.1))) * snapPulse;
            vec3 upperCol = mix(abPhaseCyan(0.58), abPhaseIceWhite(0.64), 0.42);
            vec3 lowerCol = mix(abPhaseElectricIndigo(0.58), abPhaseCyan(0.54), 0.38) + abPhaseMagenta(0.72) * (0.28 * magSpark);
            vec3 tearEdgeCol = (sideSign > 0.0) ? upperCol : lowerCol;

            vec3 tearEmit = vec3(0.0);
            tearEmit += mix(abPhaseCyan(0.55), abPhaseIceWhite(0.60), 0.55) * (needleCore * preSnap * 1.55);
            tearEmit += (tearEdgeCol * (razorHalo * 0.72 + razorCore * 1.75) + abPhaseIceWhite(0.64) * (stSafePow(razorCore, 2.4) * 1.95 * lipAsym))
                      * snapPulse;
            tearEmit += mix(abPhaseCyan(0.56), abPhaseIceWhite(0.62), 0.72) * (needleCore * rebound * 1.45);

            float tearFrontFade = 1.0 - entityFrontMask * mix(0.88, 0.48, snapPulse);
            accumDiskEmit += tearEmit * (wInt * tearFrontFade);
            if (bpMix > 0.005) {
                accumCadLines += (razorCore * snapPulse * 1.45 + needleCore * max(preSnap, rebound)) * wInt;
            }
        }
    }

    if (bDist >= lensR) {
        return;
    }

    float rNorm = bDist / max(lensR, 0.12);
    float fall = max(1.0 - rNorm, 0.0);
    float smoothFall = fall * fall * (3.0 - 2.0 * fall);

    // 15° 电影级俯倾 + 与斜裂轴呼应的侧滚：让前盘优雅横贯黑洞中下沿，背盘经真测地线引力弯折越过两极
    vec3 dN = normalize(camV * 0.945 + camU * (0.215 * spinSign) - viewZ * 0.245);
    vec3 dU = normalize(cross(dN, viewZ));
    vec3 dV = normalize(cross(dN, dU));

    float sU = max(1.0 - 0.34 * handoff, 0.35);
    float sV = 1.0 + 0.85 * handoff;
    float pU = dot(bVec, camU) / sU;
    float pV = dot(bVec, camV) / sV;

    // ── D. 2D 共面精确 Binet RK4 史瓦西零测地线光线追踪 + 5 层 3D 哈勃星云纺锤盘求交 ──
    vec3 relCam = -center;
    float r0 = length(relCam);
    vec2 hitLens = stIntersectSphere(vec3(0.0), rd, center, lensR);
    if (hitLens.y <= 0.0 || hitLens.x >= sceneT) {
        return;
    }

    vec3 rayStart = relCam;
    vec3 rayDir = rd;
    if (r0 > lensR && hitLens.x > 0.0) {
        rayStart = rd * hitLens.x - center;
        rayDir = stFiniteSegmentDeflect(relCam, rd, rs, r0, lensR, false);
    }

    StBinetOrbit orb = stInitBinetOrbit(rayStart, rayDir, rs);
    bool hitHorizon = !orb.valid;
    bool escaped = false;
    // 铁律：地形深度仅用于遮挡背后吸积盘/光子环（diskOccludedByTerrain），绝不中途掐断 Binet 偏折逃逸！
    // 从而保证跨地平线与地面边缘的 binetDelta 100% C∞ 光滑连续，彻底消灭草地-天空临界弧上的犬牙锯齿！
    bool diskOccludedByTerrain = false;
    vec3 exitDir = rayDir;
    float minR = orb.r0;

    vec3 diskEmit = vec3(0.0);
    vec3 diskDust = vec3(0.0);
    float diskTrans = 1.0;
    float diskCad = 0.0;

    const float SHEET_SIGNS[5] = float[5](-1.0, -0.46, 0.0, 0.46, 1.0);
    int sheetCross[5];
    sheetCross[0] = 0; sheetCross[1] = 0; sheetCross[2] = 0; sheetCross[3] = 0; sheetCross[4] = 0;

    if (hitHorizon) {
        vec3 capPos = normalize(rayStart + vec3(0.0, 0.0, 1.0e-5)) * (rs * 1.03);
        float y0 = dot(rayStart, dN);
        float y1 = dot(capPos, dN);
        for (int s = 0; s < 5; s++) {
            float sSign = SHEET_SIGNS[s];
            float hApprox = rs * 0.15;
            float f0 = y0 - sSign * hApprox;
            float f1 = y1 - sSign * hApprox;
            if ((f0 > 0.0 && f1 <= 0.0) || (f0 < 0.0 && f1 >= 0.0)) {
                float frac = clamp(abs(f0) / max(abs(f0) + abs(f1), 1.0e-5), 0.0, 1.0);
                vec3 hitP = mix(rayStart, capPos, frac);
                if (length(hitP - relCam) < sceneT + 0.06) {
                    vec3 sEmit, sDust;
                    float sOpac, sCad;
                    evalRiftNebulaSheet(hitP, rayDir, dU, dV, dN, rs, rIn, rOut, spinSign, sSign, 0, snapPulse, seed, nebulaMode, hasNoise, bpMix, sEmit, sDust, sOpac, sCad);
                    if (sOpac > 0.002) {
                        diskEmit += diskTrans * sEmit;
                        diskDust += diskTrans * sDust * sOpac;
                        diskCad  += diskTrans * sCad;
                        diskTrans *= (1.0 - sOpac * 0.80);
                    }
                }
            }
        }
    } else {
        int maxSteps = (idx == 0) ? primarySteps : min(primarySteps, 28);
        float baseDphi = (idx == 0) ? 0.072 : 0.125;
        float u = orb.u;
        float du = orb.du;
        float phi = orb.phi;
        float uHorizon = 1.0 / max(rs * 1.03, 1.0e-4);
        float uEscape = 1.0 / max(lensR * 1.04, 0.25);

        vec3 pPrev = stBinetPos(orb, u, phi);
        for (int stepIdx = 0; stepIdx < 64; stepIdx++) {
            if (stepIdx >= maxSteps) {
                break;
            }
            float dphi = stBinetAdaptiveDphi(u, rs, baseDphi);
            float uNext = u;
            float duNext = du;
            stBinetStep(uNext, duNext, rs, dphi);
            float phiNext = phi + dphi;

            if (uNext >= uHorizon) {
                if (!diskOccludedByTerrain) {
                    vec3 pCap = stBinetPos(orb, uHorizon, phiNext);
                    float y0 = dot(pPrev, dN);
                    float y1 = dot(pCap, dN);
                    float rC0 = length(pPrev - dN * y0);
                    float rC1 = length(pCap - dN * y1);
                    if (max(rC0, rC1) > rIn * 0.85 && min(rC0, rC1) < rOut * 1.04) {
                        float h0 = evalRiftDiskHalfH(rC0, rIn, rOut, rs);
                        float h1 = evalRiftDiskHalfH(rC1, rIn, rOut, rs);
                        vec3 segDir = normalize(pCap - pPrev + vec3(1.0e-6));
                        for (int s = 0; s < 5; s++) {
                            float sSign = SHEET_SIGNS[s];
                            float f0 = y0 - sSign * h0;
                            float f1 = y1 - sSign * h1;
                            if ((f0 > 0.0 && f1 <= 0.0) || (f0 < 0.0 && f1 >= 0.0)) {
                                float frac = clamp(abs(f0) / max(abs(f0) + abs(f1), 1.0e-5), 0.0, 1.0);
                                vec3 hitP = mix(pPrev, pCap, frac);
                                if (length(hitP - relCam) < sceneT + 0.06) {
                                    vec3 sEmit, sDust; float sOpac, sCad;
                                    evalRiftNebulaSheet(hitP, segDir, dU, dV, dN, rs, rIn, rOut, spinSign, sSign, sheetCross[s], snapPulse, seed, nebulaMode, hasNoise, bpMix, sEmit, sDust, sOpac, sCad);
                                    if (sOpac > 0.002) {
                                        diskEmit += diskTrans * sEmit;
                                        diskDust += diskTrans * sDust * sOpac;
                                        diskCad  += diskTrans * sCad;
                                        diskTrans *= (1.0 - sOpac * 0.80);
                                        sheetCross[s]++;
                                    }
                                }
                            }
                        }
                    }
                }
                hitHorizon = true;
                minR = rs;
                break;
            }

            if (uNext <= uEscape && duNext < 0.0) {
                exitDir = stBinetDir(orb, uNext, duNext, phiNext);
                vec3 escPos = stBinetPos(orb, uNext, phiNext);
                exitDir = stFiniteSegmentDeflect(escPos, exitDir, rs, 1.0e5, lensR, true);
                escaped = true;
                break;
            }

            vec3 pCur = stBinetPos(orb, uNext, phiNext);
            float curDistCam = length(pCur - relCam);
            float prevDistCam = length(pPrev - relCam);

            if (isSky < 0.5 && prevDistCam > sceneT + 0.06 && curDistCam > sceneT + 0.06) {
                diskOccludedByTerrain = true;
            }

            minR = min(minR, 1.0 / max(uNext, 1.0e-5));

            if (!diskOccludedByTerrain) {
                float y0 = dot(pPrev, dN);
                float y1 = dot(pCur, dN);
                float rC0 = length(pPrev - dN * y0);
                float rC1 = length(pCur - dN * y1);
                if (max(rC0, rC1) > rIn * 0.85 && min(rC0, rC1) < rOut * 1.04) {
                    float h0 = evalRiftDiskHalfH(rC0, rIn, rOut, rs);
                    float h1 = evalRiftDiskHalfH(rC1, rIn, rOut, rs);
                    if (min(abs(y0), abs(y1)) <= max(h0, h1) * 1.30 + rs * 0.08) {
                        vec3 segDir = normalize(pCur - pPrev + vec3(1.0e-6));
                        for (int s = 0; s < 5; s++) {
                            if (sheetCross[s] >= 3) {
                                continue;
                            }
                            float sSign = SHEET_SIGNS[s];
                            float f0 = y0 - sSign * h0;
                            float f1 = y1 - sSign * h1;
                            if ((f0 > 0.0 && f1 <= 0.0) || (f0 < 0.0 && f1 >= 0.0)) {
                                float frac = clamp(abs(f0) / max(abs(f0) + abs(f1), 1.0e-5), 0.0, 1.0);
                                vec3 hitP = mix(pPrev, pCur, frac);
                                if (isSky > 0.5 || length(hitP - relCam) < sceneT + 0.06) {
                                    vec3 sEmit, sDust;
                                    float sOpac, sCad;
                                    evalRiftNebulaSheet(hitP, segDir, dU, dV, dN, rs, rIn, rOut, spinSign, sSign, sheetCross[s], snapPulse, seed, nebulaMode, hasNoise, bpMix, sEmit, sDust, sOpac, sCad);
                                    if (sOpac > 0.002) {
                                        diskEmit += diskTrans * sEmit;
                                        diskDust += diskTrans * sDust * sOpac;
                                        diskCad  += diskTrans * sCad;
                                        diskTrans *= (1.0 - sOpac * 0.80);
                                        sheetCross[s]++;
                                    }
                                }
                            }
                        }
                    }
                }
            }

            u = uNext;
            du = duNext;
            phi = phiNext;
            pPrev = pCur;
        }
        if (!escaped && !hitHorizon) {
            if (minR <= rs * 1.48) {
                hitHorizon = true;
            } else {
                exitDir = stBinetDir(orb, u, du, phi);
                escaped = true;
            }
        }
    }

    // ── E. 强烈非对称「弦月冷蚀光子锋」（彻底消灭 360° 死板白 LED 泳圈，前景扭曲活体处真实退让！） ──
    float bc = 2.59807621 * rs;
    float phiCam = stSafeAtan(pV, pU);
    if (!hitHorizon && !diskOccludedByTerrain) {
        float dB = max(orb.b - bc, 0.0);
        // 仅迎面 ~140° 弧段燃起冷锐弦月冰青刀锋，背离 ~220° 弧段沉入极夜渊蓝/幽暗电光靛影中！
        float approachCos = cos(phiCam - tearTilt + 0.35) * spinSign;
        float crescentArc = stSafePow(smoothstep(-0.28, 0.90, approachCos), 1.42);
        float shadowArc   = smoothstep(-0.92, 0.25, approachCos) * 0.14;

        float coreRazor = exp(-dB / max(rs * 0.036, 0.0050)) * (1.68 + 0.72 * snapPulse) * crescentArc;
        float innerRim  = exp(-dB / max(rs * 0.175, 0.017)) * (0.66 + 0.36 * snapPulse) * (crescentArc + shadowArc);

        vec3 rimTint = mix(vec3(0.14, 0.05, 0.72), vec3(0.08, 0.84, 1.00), smoothstep(-0.15, 0.75, approachCos));
        vec3 coreW   = mix(vec3(0.76, 0.90, 1.00), vec3(0.95, 0.99, 1.00), crescentArc);
        vec3 eclipseCrescent = coreW * coreRazor + rimTint * innerRim;

        float ringVis = diskTrans * diskTrans * (1.0 - entityFrontMask * 0.90);
        diskEmit += eclipseCrescent * ringVis;
        if (bpMix > 0.005) {
            diskCad += exp(-dB / max(rs * 0.072, 0.008)) * mix(0.25, 1.0, diskTrans) * (0.45 + 0.65 * crescentArc);
        }
    }

    // ── F. 丝滑真实世界 Binet 引力偏折 + 神威克尔涡旋拖拽（极克制微棱镜，0 暖黄/土橙脏边） ──
    vec3 dragAxis = normalize(mix(axisN, -rd, 0.50));
    vec3 radDir = normalize(bVec + camU * 1.0e-5);
    vec3 tanDir = normalize(cross(dragAxis, radDir) + camV * 1.0e-5);

    float twistRad = axisSpin.w * stSafePow(fall, 1.65) * occMask;
    float suckPull = clamp(state.x * stSafePow(fall, 1.42) * 0.88 - rebound * 0.22 * smoothFall, -0.22, 1.05) * occMask;
    vec3 twistedB = abRotateAroundAxis(bVec, dragAxis, twistRad * spinSign);
    vec3 kamuiDir = normalize((center + twistedB * (1.0 + suckPull * (0.42 + 0.58 * smoothFall))) / max(tc, 0.25));

    vec3 binetDelta = (escaped ? (exitDir - rd) : vec3(0.0)) * smoothstep(1.0, 0.64, rNorm);
    vec3 kamuiDelta = (kamuiDir - rd) * smoothFall;
    vec3 rdDelta = (binetDelta * 0.82 + kamuiDelta * 0.84) * clamp(intensity, 0.0, 1.25) * occMask;
    float dLen = length(rdDelta);
    if (dLen > 0.82) {
        rdDelta *= 0.82 / dLen;
    }
    accumRdDelta += rdDelta;

    // 极微冷棱镜偏移（大幅收敛至原 1/6，绝不劈开宽色带！）
    float caWeight = smoothFall * stSafePow(fall, 2.2) * intensity * occMask;
    accumDispAxis += tanDir * (caWeight * spinSign * 0.0042) + rdDelta * 0.0068;
    // 仅对挡在相机与奇点近处的真障碍物启用前景防穿帮，彻底放行草地地面连续折射（100% 根除地面细小锯齿波纹！）
    maxRefractDist = min(maxRefractDist, min(tc * 0.58, max(tc - 1.65, 0.35)));

    // ── G. 纯黑天鹅绒视界影 & 深邃冷靛吸积云融合输出 ──
    float holeMask = hitHorizon ? (occMask * clamp(intensity, 0.0, 1.0)) : 0.0;
    if (handoff > 0.05) {
        float bEllip = length(vec2(pU, pV));
        float slitMask = (1.0 - smoothstep(bc * 0.88, bc * 1.04, bEllip)) * occMask * clamp(intensity, 0.0, 1.0);
        holeMask = mix(holeMask, slitMask, handoff);
    }
    maxHorizonMask = max(maxHorizonMask, holeMask);

    // 喉部平滑过渡至无底深渊虚空（同时柔化黑洞正下方爱因斯坦蓝天倒像，避免白昼草地底露出灰蓝贴片）
    float throatMix = smoothstep(bc * 2.65, bc * 1.06, orb.b) * occMask * clamp(intensity, 0.0, 1.0);
    maxThroatMix = max(maxThroatMix, throatMix);
    float wellShadow = (stSafePow(fall, 1.72) * 0.56 + throatMix * 0.52) * intensity * occMask;
    maxDarken = max(maxDarken, clamp(wellShadow, 0.0, 0.88));

    // 实体前景处于非黑核区域时，柔化星云辉光以保持活体立体清晰；穿过纯黑视界前方时前盘保持完整横贯！
    float frontEntitySoft = hitHorizon ? (1.0 - entityFrontMask * 0.55) : (1.0 - entityFrontMask * 0.82);
    float wInt = intensity * occMask;
    float dCov = stSaturate(1.0 - diskTrans) * wInt;
    accumDiskDust += diskDust * wInt;
    accumDiskCover = clamp(accumDiskCover + dCov * (1.0 - accumDiskCover), 0.0, 0.94);
    accumDiskEmit += diskEmit * (wInt * frontEntitySoft);

    if (bpMix > 0.005) {
        float logSpiral = abs(fract((phiCam / ST_TAU) * 4.0 + stSafePow(max(rNorm, 0.02), 0.55) * 2.1 * spinSign - StTime * 0.65 * spinSign) - 0.5);
        float spiralWire = (1.0 - smoothstep(0.008, 0.028, logSpiral)) * smoothFall * smoothFall * 0.42 * (1.0 - holeMask);
        accumCadLines += (diskCad + spiralWire) * wInt;
    }
}

void evalResonanceBridge(
    int idx,
    vec3 rd,
    float sceneT,
    float bpMix,
    inout vec3 accumEmit,
    inout float accumCad
) {
    vec4 bStart = BridgeStart[idx];
    vec4 bEnd = BridgeEnd[idx];
    float strength = bStart.w;
    if (strength <= 0.01) {
        return;
    }
    vec3 a = bStart.xyz;
    vec3 b = bEnd.xyz;
    vec3 ab = b - a;
    float abLen2 = dot(ab, ab);
    if (abLen2 < 0.02) {
        return;
    }

    float rdDotAb = dot(rd, ab);
    float denom = max(abLen2 - rdDotAb * rdDotAb, 1.0e-4);
    float tSeg = clamp((dot(rd, a) * rdDotAb - dot(a, ab)) / denom, 0.0, 1.0);
    vec3 segPt = a + ab * tSeg;
    float tRay = dot(segPt, rd);
    if (tRay <= 0.12 || tRay >= sceneT + 0.35) {
        return;
    }
    float dist = length(segPt - rd * tRay);
    float bandW = max(0.026, tRay * 0.0028);
    float lineMask = exp(-dist * dist / max(bandW * bandW, 1.0e-5));
    if (lineMask <= 0.005) {
        return;
    }

    float pulse = 0.55 + 0.45 * sin(tSeg * 14.0 - StTime * 18.0 + bEnd.w * 6.283);
    vec3 railCol = mix(abPhaseElectricIndigo(0.52), abPhaseCyan(0.56), 0.68 + 0.24 * pulse)
        + abPhaseMagenta(0.68) * (0.10 * pulse);
    accumEmit += railCol * (lineMask * strength * (0.85 + 0.55 * pulse));
    if (bpMix > 0.005) {
        accumCad += lineMask * strength * 0.90;
    }
}

void main() {
    vec2 uv = texCoord;
    vec3 origColor = stSanitize(textureLod(Sampler0, uv, 0.0).rgb);
    vec3 prevEmit = stSanitize(textureLod(PrevSceneEmit, uv, 0.0).rgb);

    int vCount = int(RiftMeta.x + 0.5);
    int bCount = int(RiftMeta.y + 0.5);
    float globalInt = clamp(CaptureMeta.w, 0.0, 1.5);
    if ((vCount <= 0 && bCount <= 0) || globalInt <= 0.002) {
        outColor = vec4(origColor, 1.0);
        outEmit = vec4(prevEmit, 1.0);
        return;
    }

    float rawDepth = textureLod(Sampler1, uv, 0.0).r;
    float isSky = step(0.99992, rawDepth);
    vec3 rd = stViewRay(uv, InvProj, InvView);
    float sceneT = stSceneDistance(rawDepth, uv, InvProj);
    vec3 scenePos = rd * min(sceneT, 256.0);

    // 读取 Stage 2a 本体层识别前景扭曲实体，彻底避免 Stage 4 光子环与裂光一刀切穿僵尸正脸！
    vec4 bodyRaw = (CaptureMeta.y > 0.5) ? stSanitize4(textureLod(BodyMaskTex, uv, 0.0)) : vec4(0.0);
    float bodyLuma = stLuma(bodyRaw.rgb);
    float entityFrontMask = smoothstep(0.12, 0.72, stSaturate(bodyRaw.a)) * smoothstep(0.0025, 0.015, bodyLuma);

    float hasNoise = RiftMeta.w;
    float nebulaMode = NebulaMeta.x;
    int primarySteps = clamp(int(NebulaMeta.y + 0.5), 28, 60);
    float bpMix = clamp(CaptureMeta.z, 0.0, 1.0);

    vec3 totalRdDelta = vec3(0.0);
    vec3 totalDispAxis = vec3(0.0);
    float minRefractT = 1.0e5;
    float maxThroatMix = 0.0;
    float maxHorizonMask = 0.0;
    float maxDarken = 0.0;
    vec3 diskDust = vec3(0.0);
    float diskCover = 0.0;
    vec3 diskEmit = vec3(0.0);
    vec3 terrainEmit = vec3(0.0);
    float cadLines = 0.0;

    for (int i = 0; i < AB_RIFT_MAX; i++) {
        if (i >= vCount) {
            break;
        }
        evalSingularity3D(
            i, rd, scenePos, sceneT, isSky, hasNoise, nebulaMode, primarySteps, bpMix, entityFrontMask,
            totalRdDelta, totalDispAxis, minRefractT, maxThroatMix, maxHorizonMask,
            maxDarken, diskDust, diskCover, diskEmit, terrainEmit, cadLines
        );
    }

    for (int j = 0; j < AB_BRIDGE_MAX; j++) {
        if (j >= bCount) {
            break;
        }
        evalResonanceBridge(j, rd, sceneT, bpMix, diskEmit, cadLines);
    }

    float hasAny = length(totalRdDelta) + maxHorizonMask + maxDarken + diskCover + length(diskEmit) + length(terrainEmit) + cadLines;
    if (hasAny <= 1.0e-5) {
        outColor = vec4(origColor, 1.0);
        outEmit = vec4(prevEmit, 1.0);
        return;
    }

    float totalDeltaLen = length(totalRdDelta);
    if (totalDeltaLen > 1.0e-4) {
        float softLen = 0.72 * (1.0 - exp(-totalDeltaLen / 0.72));
        totalRdDelta *= softLen / totalDeltaLen;
        totalDeltaLen = softLen;
    }

    float dispLen = length(totalDispAxis);
    if (dispLen > 0.0075) {
        totalDispAxis *= 0.0075 / dispLen;
    }

    float caScale = clamp(RiftMeta.z, 0.0, 0.35);
    vec3 rdG = normalize(rd + totalRdDelta);
    vec3 rdR = normalize(rd + totalRdDelta + totalDispAxis * caScale);
    vec3 rdB = normalize(rd + totalRdDelta - totalDispAxis * caScale);

    // 1. 全连续丝滑实时屏幕引力透镜（零硬切低清区块、零犬牙锯齿！）
    float projDist = min(max(sceneT, 6.0), 64.0);
    vec3 pG = abProjectRelPoint(rdG * projDist);
    vec3 pR = abProjectRelPoint(rdR * projDist);
    vec3 pB = abProjectRelPoint(rdB * projDist);

    float inFront = step(0.05, pG.z);
    vec2 edgeDist = min(pG.xy, 1.0 - pG.xy);
    float edgeSoft = inFront * smoothstep(0.0, 0.075, min(edgeDist.x, edgeDist.y));

    vec2 rawUvG = clamp(pG.xy, vec2(0.002), vec2(0.998));
    float dstDepthG = textureLod(Sampler1, rawUvG, 0.0).r;
    float dstDistG = stSceneDistance(dstDepthG, rawUvG, InvProj);
    // 宽柔和前景障碍防穿帮：仅退让挡在奇点近处的实心近景墙/柱，草地地面 100% 连续无任何锯齿波纹！
    float fgKeep = edgeSoft * smoothstep(minRefractT - 0.85, minRefractT + 0.85, dstDistG);

    vec2 uvSafeG = clamp(mix(uv, rawUvG, fgKeep), vec2(0.002), vec2(0.998));
    vec2 uvSafeR = clamp(mix(uv, clamp(pR.xy, vec2(0.002), vec2(0.998)), fgKeep), vec2(0.002), vec2(0.998));
    vec2 uvSafeB = clamp(mix(uv, clamp(pB.xy, vec2(0.002), vec2(0.998)), fgKeep), vec2(0.002), vec2(0.998));

    vec3 monoCol = stSanitize(textureLod(Sampler0, uvSafeG, 0.0).rgb);
    vec3 dispCol = stSanitize(vec3(
        textureLod(Sampler0, uvSafeR, 0.0).r,
        monoCol.g,
        textureLod(Sampler0, uvSafeB, 0.0).b
    ));
    // 反暖色色散熔断器：凡在白昼绿草×蓝天交界处因三通道分离产生的额外黄/橙伪影一律平滑抑制为纯净无偏色折射！
    float baseWarm = max(min(monoCol.r, monoCol.g) - monoCol.b, 0.0);
    float dispWarm = max(min(dispCol.r, dispCol.g) - dispCol.b, 0.0);
    float warmArtifact = smoothstep(0.012, 0.068, max(dispWarm - baseWarm, 0.0));
    vec3 screenWarped = mix(dispCol, monoCol, warmArtifact);

    // 2. 喉部深邃极夜星渊暗腔过渡（零白昼蓝灰天空半圆贴片，紧贴视界平滑沉入冷靛深空！）
    float abyssFlow = stNoise3(rdG * 4.2 + vec3(0.0, StTime * 0.25, 0.0));
    vec3 abyssCol = vec3(0.0010, 0.0032, 0.0140) + abPhaseRoyalBlue(0.45) * (0.042 * smoothstep(0.32, 0.90, abyssFlow));
    float throatAbyssMix = clamp(maxThroatMix * 0.78 + (1.0 - edgeSoft) * smoothstep(0.08, 0.36, totalDeltaLen) * 0.55, 0.0, 0.92);
    vec3 warpedScene = mix(screenWarped, abyssCol, throatAbyssMix);

    // 3. 高对比电影级能量分层合成：
    //    - outColor：深邃冷靛引力暗台 -> 绝对纯黑视界与裂界断缝 -> 极夜暗尘埃星云实体
    //    - outEmit ：弦月冷蚀光子锋 + 哈勃丝绸吸积盘 + 线破圆空间裂界刃锋 + 深渊地裂纹（精准跨过 0.92 Bloom）
    vec3 darkTint = mix(vec3(1.0), vec3(0.085, 0.165, 0.420), clamp(maxDarken, 0.0, 0.86));
    vec3 color = warpedScene * darkTint * (1.0 - clamp(maxDarken * 0.72, 0.0, 0.70));
    vec3 abyssCore = vec3(0.00015, 0.00040, 0.0018);
    color = mix(color, abyssCore, clamp(maxHorizonMask, 0.0, 0.998));
    color = color * (1.0 - clamp(diskCover * 0.84, 0.0, 0.90)) + diskDust;

    float holeClear = 1.0 - clamp(maxHorizonMask * 0.94, 0.0, 0.94);
    vec3 addedEmit = (diskEmit + terrainEmit) * globalInt;
    vec3 finalEmit = prevEmit * holeClear + addedEmit;

    // 4. 虚无权域纯黑瓷白 CAD 蓝图覆写（100% 纯黑瓷白零彩色污染）
    if (bpMix > 0.002) {
        float warpMask = clamp(smoothstep(0.02, 0.22, totalDeltaLen) + maxHorizonMask + diskCover + clamp(cadLines, 0.0, 1.0), 0.0, 1.0);
        float baseLuma = stLuma(warpedScene);
        vec3 cadCol = abConvertToBlueprintCad(clamp(cadLines, 0.0, 1.2), clamp(maxDarken * 0.45 + diskCover * 0.40, 0.0, 0.72), baseLuma);
        cadCol = mix(cadCol, vec3(0.0005), clamp(maxHorizonMask * (1.0 - diskCover * 0.65), 0.0, 0.996));
        color = mix(color, mix(origColor, cadCol, warpMask), bpMix);
        vec3 cadEmit = vec3(0.965, 0.982, 1.0) * (clamp(cadLines, 0.0, 1.2) * 0.85 * globalInt);
        finalEmit = mix(finalEmit, prevEmit * holeClear + cadEmit, bpMix);
    }

    float dither = (textureLod(Sampler3, gl_FragCoord.xy / 64.0, 0.0).r - 0.5) * (1.0 / 512.0);
    outColor = vec4(max(stSanitize(color + dither), vec3(0.0)), 1.0);
    outEmit = vec4(max(stSanitize(finalEmit), vec3(0.0)), 1.0);
}
