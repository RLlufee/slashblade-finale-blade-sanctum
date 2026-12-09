// =================================================================================================
// 星穹电影管线 Step 9.6d (V6)：Act V 卡冈图雅超级黑洞 — 电影级辐射传输吸积盘、死去异宇宙星骸潮汐带与马赫双极喷流库
//   1. 统一连续解析高斯分层积分（彻底消除旧版 Erf 分支切换导致的同心步长波纹！）；
//   2. 1024×1024 无损 MHD 丝状吸积盘 + 真实暗尘埃吸收/发射辐射传输 + 震撼《星际穿越》级金青多普勒反差（迎面切伦科夫炽青白 × 赤道熔金暗尘 × 背离深铜赤）；
//   3. 衔接 Act IV AdS 大挤压：以“死去异宇宙 (Universe-β) 暖金星骸潮汐带 × 真真空相变切伦科夫残光弧 × 恒星余烬星团碎芒”
//      全面替代旧版机械浑天仪铁块（0% 硬边金属块、0% 锯齿虚线、优雅衬托卡冈图雅本体！）；
//   4. 高准直马赫激波菱形结双极相对论喷流。
// =================================================================================================

float evalCineDiskScaleHeight(float r, float innerR, float outerR) {
    float u = stSaturate((r - innerR) / max(outerR - innerR, 1.0e-3));
    return 0.056 + 0.068 * stSafePow(u, 1.12);
}

void evalCineDiskPointV2(
    vec3 p,
    vec3 rayDir,
    vec3 ringU,
    vec3 ringV,
    vec3 ringNormal,
    float rs,
    float innerR,
    float outerR,
    float energy,
    float timeSec,
    float bladePhase,
    int envVariant,
    float stepDs,
    out vec3 outMainCol,
    out vec3 outBrightEmit,
    out float outDopplerExcess,
    out float outOpticalDepth
) {
    outMainCol = vec3(0.0);
    outBrightEmit = vec3(0.0);
    outDopplerExcess = 0.0;
    outOpticalDepth = 0.0;

    float px = dot(p, ringU);
    float py = dot(p, ringV);
    float r = sqrt(px * px + py * py);
    if (r <= innerR * 0.88 || r >= outerR) {
        return;
    }

    float scaleH = evalCineDiskScaleHeight(r, innerR, outerR);
    float hLocal = dot(p, ringNormal) / max(scaleH, 1.0e-3);
    float vertG = exp(-(hLocal * hLocal));
    if (vertG <= 0.002) {
        return;
    }

    float uNorm = stSaturate((r - innerR) / max(outerR - innerR, 1.0e-3));
    float ang = stSafeAtan(py, px);

    // 1. 3600s 公共周期开普勒整数谐波差动旋转 + 强对数螺旋缠绕（零圆规感、零周期重复！）
    const float T_BASE = 3600.0;
    float logR = log(max(r / innerR, 1.0)) * 2.15;
    float band0 = floor(logR);
    float band1 = band0 + 1.0;
    float bandBlend = smoothstep(0.10, 0.90, fract(logR));

    float rRep0 = innerR * exp((band0 + 0.5) / 2.15);
    float rRep1 = innerR * exp((band1 + 0.5) / 2.15);
    float harm0 = max(1.0, floor(820.0 * stSafePow(innerR / max(rRep0, innerR), 1.5) + 0.5));
    float harm1 = max(1.0, floor(820.0 * stSafePow(innerR / max(rRep1, innerR), 1.5) + 0.5));
    float shift0 = fract(harm0 * (timeSec / T_BASE)) * ST_TAU;
    float shift1 = fract(harm1 * (timeSec / T_BASE)) * ST_TAU;

    float spiralTwist = log(max(r / innerR, 1.0)) * 1.95;
    // 引入角向有机域扭曲打破 r=const 同心波纹，将平行带自然揉碎为湍动螺旋等离子光河！
    float radPerturb = 0.065 * sin(ang * 3.0 - logR * 1.6 + timeSec * 0.25)
                     + 0.038 * cos(ang * 5.0 + logR * 2.4 - timeSec * 0.18);
    vec2 uv0 = vec2(fract((ang - shift0) * (1.0 / ST_TAU) + spiralTwist), fract(logR * 0.42 + band0 * 0.31 + radPerturb));
    vec2 uv1 = vec2(fract((ang - shift1) * (1.0 / ST_TAU) + spiralTwist), fract(logR * 0.42 + band1 * 0.31 + radPerturb));

    // 严控 1024² 无损纹理 LOD 上限 1.75，并平滑抑制掠射极高频锯齿
    float cosGraze = max(abs(dot(rayDir, ringNormal)), 0.16);
    float diskLod = clamp(log2(max(r * 0.24, 0.20) / cosGraze) * 0.65, 0.25, 1.85);

    vec3 m0 = textureLod(Sampler2, uv0, diskLod).rgb;
    vec3 m1 = textureLod(Sampler2, uv1, diskLod).rgb;
    vec3 mhdCoarse = mix(m0, m1, bandBlend);

    // 二阶强域扭曲高频等离子流丝（强化径向 V 轴剪切扰动，彻底消灭任何同心纹！）
    vec2 warpOff = vec2((mhdCoarse.r - 0.5) * 0.11, (mhdCoarse.g - 0.5) * 0.14);
    vec2 uvFine0 = fract(uv0 * vec2(1.5, 2.0) + warpOff + vec2(0.17, 0.31));
    vec2 uvFine1 = fract(uv1 * vec2(1.5, 2.0) + warpOff + vec2(0.17, 0.31));
    vec3 mhdFine = mix(textureLod(Sampler2, uvFine0, max(diskLod - 0.15, 0.2)).rgb,
                       textureLod(Sampler2, uvFine1, max(diskLod - 0.15, 0.2)).rgb, bandBlend);

    float plasmaFil = clamp(mhdCoarse.r * 0.52 + mhdFine.r * 0.48, 0.0, 1.0);
    float dustDark  = clamp(mhdCoarse.g * 0.54 + mhdFine.g * 0.46, 0.0, 1.0);
    float shockHot  = clamp(mhdCoarse.b * 0.46 + mhdFine.b * 0.54, 0.0, 1.0);

    float filSharp = smoothstep(0.10, 0.88, plasmaFil) * (0.46 + 0.94 * stSafePow(shockHot, 1.30));
    float dustBand = smoothstep(0.30, 0.78, dustDark) * smoothstep(0.06, 0.44, uNorm) * (1.0 - 0.32 * shockHot);

    float ntTemp = stNovikovThorneTemp(r, innerR);
    float innerSoft = smoothstep(innerR * 0.88, innerR * 1.14, r);
    float outerSoft = 1.0 - smoothstep(0.36, 1.0, uNorm);
    float radialEnv = innerSoft * stSafePow(outerSoft, 1.45);

    // 2. 强相对论多普勒聚束 + 引力红移（迎面左翼炽烈冰青星白，前景中央辉煌象牙暖金，背离右翼深熔金赤铜！）
    float betaMag = clamp(sqrt(0.60 * rs / max(r - rs * 0.92, rs * 0.40)), 0.14, 0.68);
    vec3 tangDir = normalize(-sin(ang) * ringU + cos(ang) * ringV);
    float gDoppler = stDopplerFactor(tangDir * betaMag, -rayDir);
    float gGrav = stGravitationalRedshift(r, rs);
    float gTotal = clamp(gDoppler * gGrav, 0.24, 3.30);

    vec3 colEmit;
    if (envVariant == 3) {
        vec3 deepNavy = vec3(0.016, 0.140, 0.580);
        vec3 iceCyan  = vec3(0.180, 0.900, 1.000);
        vec3 starW    = vec3(0.985, 0.995, 1.000);
        float hot = stSaturate(ntTemp * 0.62 + (gDoppler - 0.72) * 0.65 + shockHot * 0.28);
        colEmit = mix(deepNavy, iceCyan, smoothstep(0.10, 0.60, hot));
        colEmit = mix(colEmit, starW, smoothstep(0.58, 0.95, hot));
    } else if (envVariant == 2) {
        float baseK = mix(1500.0, 14500.0, stSafePow(ntTemp, 0.72)) + shockHot * 3800.0 * ntTemp;
        colEmit = stSampleBlackbodyLut(Sampler1, baseK * gTotal);
        colEmit = mix(colEmit, vec3(0.24, 0.90, 1.00), smoothstep(1.38, 2.30, gDoppler) * ntTemp * 0.55);
    } else {
        // 电影终极卡冈图雅色板（AgX 饱和度甜点区：高饱和熔金琥珀赤铜 × 迎面电光切伦科夫冰青星白，绝不漂白发米灰！）
        float baseK = mix(1700.0, 12500.0, stSafePow(ntTemp, 0.78)) + shockHot * 3400.0 * ntTemp;
        vec3 physBb = stSampleBlackbodyLut(Sampler1, baseK * gTotal);
        vec3 goldenCore   = mix(vec3(0.95, 0.42, 0.08), vec3(1.00, 0.76, 0.30), stSaturate(ntTemp * 0.65 + shockHot * 0.48));
        vec3 approachCyan = mix(vec3(0.10, 0.72, 1.00), vec3(0.86, 0.96, 1.00), stSaturate(ntTemp * 0.58 + shockHot * 0.40));
        vec3 recedeCopper = mix(vec3(0.62, 0.14, 0.025), vec3(0.98, 0.52, 0.12), stSaturate(filSharp * 0.80 + shockHot * 0.44));

        colEmit = mix(physBb, goldenCore, 0.62);
        float blueMix = smoothstep(1.08, 1.78, gDoppler) * (0.62 + 0.32 * ntTemp);
        float warmMix = smoothstep(1.06, 0.54, gDoppler) * (0.72 + 0.24 * (1.0 - ntTemp * 0.35));
        colEmit = mix(colEmit, approachCyan, blueMix);
        colEmit = mix(colEmit, recedeCopper, warmMix);
        colEmit = mix(colEmit, vec3(0.98, 0.99, 1.00), smoothstep(1.65, 2.55, gTotal) * smoothstep(0.45, 0.88, shockHot) * 0.52);
    }

    // 3. 精准校准在 AgX 最高色度甜点区的物理辐射传输（HDR 0.8..5.5：既炽亮璀璨，又保留浓烈熔金暗铜与冰青层次！）
    float wStep = vertG * stepDs;
    float gasDens = radialEnv * (0.24 + 1.65 * filSharp);
    float dustAbsorb = radialEnv * dustBand * 1.45;
    float totalTau = (gasDens * 2.25 + dustAbsorb * 4.60) * wStep;

    float dopplerBeam = stSafePow(gTotal, 2.45);
    float emitKeep = 1.0 - dustBand * 0.76;
    float rawRadiant = gasDens * emitKeep * dopplerBeam * (0.48 + 2.05 * filSharp + 1.55 * shockHot * shockHot) * energy * 2.35 * wStep;

    // 暗尘埃吸收带保留极深焦褐微芒，真实在前景亮金河中雕出暗纹峡谷！
    vec3 dustWarm = vec3(0.14, 0.035, 0.008) * (dustAbsorb * 0.42 * energy * wStep * stSafePow(gTotal, 1.0));

    outMainCol = colEmit * rawRadiant + dustWarm;
    float hotGate = smoothstep(0.32, 0.88, ntTemp * 0.52 + shockHot * 0.52 + max(gDoppler - 1.05, 0.0) * 0.42);
    outBrightEmit = colEmit * (rawRadiant * (0.22 + 0.72 * hotGate));
    outDopplerExcess = max(gDoppler - 1.16, 0.0) * rawRadiant * (0.52 + 0.65 * ntTemp);
    outOpticalDepth = totalTau;
}

void integrateCineDiskSegmentV2(
    vec3 pPrev,
    vec3 pCur,
    vec3 rayDir,
    vec3 ringU,
    vec3 ringV,
    vec3 ringNormal,
    float rs,
    float innerR,
    float outerR,
    float energy,
    float timeSec,
    float bladePhase,
    int envVariant,
    float blueJitter,
    int maxSubSamples,
    bool isInwardLeg,
    inout vec3 accumMainCol,
    inout vec3 accumBrightEmit,
    inout float accumDoppler,
    inout float diskTrans,
    inout float frontDiskTrans,
    inout float bestHitT,
    vec3 relCam
) {
    if (diskTrans <= 0.012) {
        return;
    }
    vec3 pMid = 0.5 * (pPrev + pCur);
    float rMid = length(pMid - ringNormal * dot(pMid, ringNormal));
    float r0 = length(pPrev - ringNormal * dot(pPrev, ringNormal));
    float r1 = length(pCur - ringNormal * dot(pCur, ringNormal));
    float rMinSeg = min(rMid, min(r0, r1));
    float rMaxSeg = max(rMid, max(r0, r1));
    if (rMaxSeg <= innerR * 0.86 || rMinSeg >= outerR * 1.06) {
        return;
    }

    float H = evalCineDiskScaleHeight(clamp(rMid, innerR, outerR), innerR, outerR);
    float envH = H * 2.80;
    float z0 = dot(pPrev, ringNormal);
    float z1 = dot(pCur, ringNormal);

    if ((z0 > envH && z1 > envH) || (z0 < -envH && z1 < -envH)) {
        return;
    }

    float sA = 0.0;
    float sB = 1.0;
    float dz = z1 - z0;
    if (abs(dz) > 1.0e-5) {
        float tLo = (-envH - z0) / dz;
        float tHi = ( envH - z0) / dz;
        sA = max(0.0, min(tLo, tHi));
        sB = min(1.0, max(tLo, tHi));
        if (sB <= sA + 1.0e-4) {
            return;
        }
    }

    vec3 pA = mix(pPrev, pCur, sA);
    vec3 pB = mix(pPrev, pCur, sB);
    float segLen = length(pB - pA);
    if (segLen <= 1.0e-4) {
        return;
    }

    // 统一连续弧长分层积分（无分支切换，彻底消灭旧版圆环状步进波纹与下缘噪点！）
    int capSub = clamp(maxSubSamples, 8, 16);
    int subN = clamp(int(ceil(segLen / 0.036)), 5, capSub);
    float invSub = 1.0 / float(subN);
    float ds = segLen * invSub;

    for (int q = 0; q < 16; q++) {
        if (q >= subN || diskTrans <= 0.012) {
            break;
        }
        float stratJit = fract(blueJitter + float(q) * 0.61803399) - 0.5;
        float uq = (float(q) + 0.5 + stratJit * 0.42) * invSub;
        vec3 pq = mix(pA, pB, uq);

        vec3 mainCol;
        vec3 brightEmit;
        float dopExc;
        float tau;
        evalCineDiskPointV2(
            pq, rayDir, ringU, ringV, ringNormal,
            rs, innerR, outerR, energy, timeSec, bladePhase, envVariant, ds,
            mainCol, brightEmit, dopExc, tau
        );
        if (tau > 1.0e-5) {
            float stepAtten = exp(-tau);
            // 精确发射-吸收解析项：保持光通量严格守恒、丝绸般柔滑无噪！
            float avgTrans = diskTrans * (1.0 - stepAtten) / max(tau, 1.0e-4);
            accumMainCol += mainCol * avgTrans;
            accumBrightEmit += brightEmit * avgTrans;
            accumDoppler += dopExc * avgTrans;
            diskTrans *= stepAtten;
            if (isInwardLeg) {
                frontDiskTrans *= stepAtten;
            }
            bestHitT = min(bestHitT, length(pq - relCam));
        }
    }
}

// ─────────────────────────── 2. 死去异宇宙 (Universe-β) 有机偏心潮汐星骸尘流 × 幽微相变残雾（0% 塑料圈、0% 呼啦圈！） ───────────────────────────

void evalUniverseBetaTidalDebris(
    vec3 relCam,
    vec3 rd,
    vec3 diskNormal,
    vec3 diskU,
    vec3 diskV,
    float ringTiltRad,
    float unlock,
    float timeSec,
    float angFoot,
    bool captured,
    float occludeHitT,
    float diskTrans,
    int envVariant,
    out vec3 outDebrisCol,
    out vec3 outDebrisEmit
) {
    outDebrisCol = vec3(0.0);
    outDebrisEmit = vec3(0.0);
    if (unlock <= 0.01) {
        return;
    }

    float cT = cos(ringTiltRad);
    float sT = sin(ringTiltRad);
    vec3 rNormal = normalize(diskNormal * cT + diskV * sT);
    vec3 rV = normalize(diskV * cT - diskNormal * sT);
    vec3 rU = normalize(cross(rV, rNormal));

    float denom = dot(rd, rNormal);
    if (abs(denom) < 0.05) {
        return;
    }
    float tHit = -dot(relCam, rNormal) / denom;
    if (tHit <= 0.45) {
        return;
    }

    vec3 pHit = relCam + rd * tHit;
    float x = dot(pHit, rU);
    float y = dot(pHit, rV);
    float r = sqrt(x * x + y * y);
    if (r < 3.40 || r > 6.10) {
        return;
    }

    // 彻底避免前景细丝横穿卡冈图雅光子环与明亮吸积盘核心：靠近中心投影区平滑让位给主角黑洞！
    float camImpact = length(cross(relCam, rd));
    float centerYield = smoothstep(1.95, 3.25, camImpact);
    if (centerYield <= 0.005) {
        return;
    }

    float occVis = 1.0;
    if (captured && tHit > occludeHitT) {
        occVis = 0.0;
    } else if (tHit > occludeHitT) {
        occVis = 0.06 + 0.94 * diskTrans;
    }
    if (occVis <= 0.01) {
        return;
    }

    float ang = stSafeAtan(y, x);
    float graze = max(abs(denom), 0.18);
    float pxW = clamp(tHit * angFoot / graze, 0.008, 0.060);

    vec3 goldHot   = (envVariant == 3) ? vec3(0.56, 0.90, 1.00) : vec3(1.05, 0.56, 0.22);
    vec3 amberDust = (envVariant == 3) ? vec3(0.14, 0.52, 0.96) : vec3(0.76, 0.16, 0.06); // 呼应死去斯皮策赤红异宇宙深赤铜余烬！
    vec3 phaseCyan = vec3(0.14, 0.84, 1.00);
    vec3 deepBlue  = vec3(0.03, 0.22, 0.82);
    vec3 starW     = vec3(0.98, 0.99, 1.00);

    // 偏心非对称潮汐拖尾轨迹（打破圆规同心呼啦圈！半径随方位角自然偏心拉伸，如真实被撕碎的残余银河悬臂！）
    float aSpin = ang - timeSec * 0.14;
    float eccCenter = 4.45 + 0.42 * sin(aSpin + 0.65) + 0.18 * cos(aSpin * 2.0 - 0.90);
    float dr = r - eccCenter;
    float radialClampFeather = smoothstep(3.40, 3.98, r) * (1.0 - smoothstep(5.45, 6.10, r));
    float wideEnv = exp(-(dr * dr) / (0.64 * 0.64)) * radialClampFeather;

    // 两段非对称断裂潮汐尾（360° 绝不闭合！呈现被黑洞扯断的两缕宏伟残骸云尾）
    float tailWingA = stSafePow(0.5 + 0.5 * cos(aSpin - 0.55), 2.4);
    float tailWingB = stSafePow(0.5 + 0.5 * cos(aSpin + 2.55), 3.2) * 0.75;
    float wingMask = max(tailWingA, tailWingB);

    // 螺旋剪切 3D 体积尘埃纤维（自然破碎星云质感，0% 人工硬圈线条！）
    float swirlAng = aSpin + log(max(r / 3.4, 1.0)) * 2.8;
    vec3 dustCoordA = vec3(cos(swirlAng) * 1.9, sin(swirlAng) * 1.9, (r - 3.4) * 0.85 - timeSec * 0.08);
    vec3 dustCoordB = vec3(cos(swirlAng) * 3.8 + 0.31, sin(swirlAng) * 3.8 - 0.23, (r - 3.4) * 1.65 + 0.42);
    float nDustA = textureLod(Noise3D, dustCoordA, 0.0).r;
    float nDustB = textureLod(Noise3D, dustCoordB, 0.0).g;
    float dustFilament = smoothstep(0.32, 0.86, nDustA * 0.60 + nDustB * 0.40);
    float fineDust     = smoothstep(0.54, 0.92, nDustB) * dustFilament;

    // 1) 死去异宇宙 (Universe-β) 宽柔暖金星骸尘云潮汐带（极度克制柔散，自然融入宇宙深空！）
    vec3 dustCol = mix(amberDust, goldHot, 0.35 + 0.55 * nDustA) * (wideEnv * wingMask * dustFilament * 0.24)
                 + mix(goldHot, starW, 0.40) * (wideEnv * wingMask * fineDust * 0.22);

    // 2) 极幽微的真真空相变冰青残雾（沿星骸内侧被潮汐拉淡消散，绝不画亮青硬线圆环！）
    float drPhase = r - (eccCenter - 0.34);
    float phaseMistEnv = exp(-(drPhase * drPhase) / (0.28 * 0.28)) * wingMask * smoothstep(0.46, 0.90, nDustB);
    vec3 phaseMistCol = mix(deepBlue, phaseCyan, 0.52 * nDustA + 0.25) * (phaseMistEnv * 0.16);

    // 3) 稀疏闪烁的被撕裂恒星余烬点与极细潮汐微尘（星点化而非硬块/粗线，零锯齿！）
    vec3 emberCol = vec3(0.0);
    vec3 emberEmit = vec3(0.0);
    float count = 42.0;
    float secF = fract(aSpin * (1.0 / ST_TAU)) * count;
    float secId = floor(secF);
    float secLoc = fract(secF) - 0.5;
    vec3 rnd = stHash33(vec3(secId, 17.3, 5.7));
    if (rnd.x > 0.54 && wingMask > 0.16) {
        float targetR = eccCenter + (rnd.y - 0.5) * 0.82;
        float eDr = r - targetR;
        float arcDist = secLoc * (ST_TAU * targetR / count);
        float coreSig = max(mix(0.008, 0.017, rnd.z), pxW * 0.92);
        float starDot = exp(-(arcDist * arcDist) / (coreSig * coreSig * 1.8)
                            - (eDr * eDr) / (coreSig * coreSig * 1.0));
        float tailArc = -secLoc;
        float tailWisp = smoothstep(-0.01, 0.02, tailArc) * exp(-max(tailArc, 0.0) / mix(0.08, 0.22, rnd.z))
                       * exp(-(eDr * eDr) / max(coreSig * coreSig * 2.2, 1.0e-4));

        vec3 tint = (rnd.z > 0.80) ? phaseCyan : mix(amberDust, goldHot, 0.50 + 0.50 * rnd.y);
        vec3 coreTint = mix(tint, starW, 0.65);
        float wStar = wingMask * (0.45 + 0.55 * nDustA);
        emberCol  = (coreTint * (starDot * 0.82) + tint * (tailWisp * 0.22)) * wStar;
        emberEmit = (coreTint * (starDot * 0.65) + tint * (tailWisp * 0.14)) * wStar;
    }

    float grazeFade = smoothstep(0.05, 0.20, abs(denom));
    float env = unlock * occVis * grazeFade * centerYield;
    outDebrisCol  = (dustCol + phaseMistCol + emberCol) * env;
    outDebrisEmit = (dustCol * 0.30 + phaseMistCol * 0.45 + emberEmit) * env;
}

// ─────────────────────────── 3. 紧致高准直双股螺旋 MHD 相对论双极喷流（耀眼马赫激波菱形结！） ───────────────────────────

void evalDiveBipolarJetV2(
    vec3 relCam,
    vec3 rd,
    vec3 axis,
    vec3 ringU,
    vec3 ringV,
    float jetStrength,
    float diveAmt,
    float timeSec,
    float blueJitter,
    bool captured,
    float occludeHitT,
    int envVariant,
    out vec3 outJetCol,
    out vec3 outJetEmit
) {
    outJetCol = vec3(0.0);
    outJetEmit = vec3(0.0);
    if (jetStrength <= 0.01) {
        return;
    }

    float rdA = dot(rd, axis);
    float roA = dot(relCam, axis);
    vec3 rdPerp = rd - axis * rdA;
    vec3 roPerp = relCam - axis * roA;

    float a = dot(rdPerp, rdPerp);
    float b = dot(roPerp, rdPerp);
    float cylR = 1.60;
    float c = dot(roPerp, roPerp) - cylR * cylR;

    float t0;
    float t1;
    if (a < 1.0e-5) {
        if (c > 0.0) {
            return;
        }
        t0 = 0.05;
        t1 = 15.0;
    } else {
        float disc = b * b - a * c;
        if (disc <= 0.0) {
            return;
        }
        float sq = sqrt(disc);
        t0 = (-b - sq) / a;
        t1 = (-b + sq) / a;
    }

    float jetLen = 14.5;
    vec2 spHit = stIntersectSphere(relCam, rd, vec3(0.0), jetLen);
    if (spHit.y <= 0.0) {
        return;
    }
    t0 = max(max(0.05, t0), spHit.x);
    t1 = min(t1, spHit.y);
    if (captured) {
        t1 = min(t1, occludeHitT);
    }
    if (t1 <= t0 + 0.02) {
        return;
    }

    const int JSTEPS = 28;
    float dt = (t1 - t0) / float(JSTEPS);
    float t = t0 + dt * (0.28 + 0.44 * blueJitter);

    vec3 farCol    = (envVariant == 3) ? vec3(0.16, 0.48, 1.00) : vec3(0.08, 0.34, 0.98);
    vec3 nearCol   = vec3(0.20, 0.92, 1.00);
    vec3 coreWhite = vec3(0.98, 0.995, 1.00);

    vec3 accCol = vec3(0.0);
    vec3 accEmit = vec3(0.0);
    for (int i = 0; i < JSTEPS; i++) {
        vec3 p = relCam + rd * t;
        float h = dot(p, axis);
        float ah = abs(h);
        if (ah > 0.88 && ah < jetLen) {
            vec3 radial = p - axis * h;
            float r = length(radial);
            float hNorm = stSaturate((ah - 0.88) / (jetLen - 0.88));
            float coneR = mix(0.12, 0.96, stSafePow(hNorm, 0.82));
            if (r < coneR * 2.15) {
                float ang = stSafeAtan(dot(radial, ringV), dot(radial, ringU));
                float poleSign = (h >= 0.0) ? 1.0 : -1.0;

                float helixPhase = ang * 2.0 - poleSign * ah * 2.35 + timeSec * (5.6 + 4.4 * diveAmt);
                float helixStrand = 0.28 + 0.72 * stSafePow(0.5 + 0.5 * cos(helixPhase), 3.2);
                float machWave = stSafePow(0.5 + 0.5 * cos(ah * 4.2 - poleSign * timeSec * 12.5), 3.6);
                float machDiamond = 0.65 + 1.85 * machWave * exp(-(r * r) / max(coneR * coneR * 0.22, 1.0e-4));

                vec3 nPos = p * 0.26 - axis * (poleSign * timeSec * (0.72 + 0.80 * diveAmt));
                vec4 n3 = textureLod(Noise3D, nPos, 0.0);

                float coreProf = exp(-(r * r) / max(coneR * coneR * 0.16, 1.0e-4));
                float sheathProf = exp(-(r * r) / max(coneR * coneR * 1.15, 1.0e-4));
                float longEnv = smoothstep(0.0, 0.12, hNorm) * stSafePow(1.0 - hNorm, 1.18);

                vec3 jetDir = axis * poleSign;
                float gJet = stDopplerFactor(jetDir * 0.52, -rd);
                vec3 jCol = mix(farCol, nearCol, stSaturate((gJet - 0.56) * 0.98));
                jCol = mix(jCol, coreWhite, stSaturate(coreProf * 0.84 + machWave * coreProf * 0.40));

                float dens = (coreProf * 2.60 * machDiamond + sheathProf * 0.58) * longEnv * helixStrand * (0.48 + 0.52 * n3.a) * dt;
                vec3 contrib = jCol * (dens * jetStrength * stSafePow(gJet, 1.48) * 1.35);
                accCol += contrib;
                accEmit += contrib * (0.68 + 0.58 * coreProf);
            }
        }
        t += dt;
    }

    outJetCol = accCol;
    outJetEmit = accEmit;
}
