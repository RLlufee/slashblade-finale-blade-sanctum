// S3 导演过场黑洞吸积盘积分、外置天文刻度环与双极喷流库（Step 9.2 自 st_cinematic_s2s3.fsh 拆出）


float evalCineDiskScaleHeight(float r, float innerR, float outerR) {
    float u = stSaturate((r - innerR) / max(outerR - innerR, 1.0e-3));
    return 0.044 + 0.042 * stSafePow(u, 1.15);
}

void evalCineDiskPoint(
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
    float stepWeight,
    out vec3 outMainCol,
    out vec3 outSymEmit,
    out float outOpticalDepth
) {
    outMainCol = vec3(0.0);
    outSymEmit = vec3(0.0);
    outOpticalDepth = 0.0;

    float px = dot(p, ringU);
    float py = dot(p, ringV);
    float r = sqrt(px * px + py * py);
    if (r <= innerR * 0.90 || r >= outerR) {
        return;
    }

    float uNorm = stSaturate((r - innerR) / max(outerR - innerR, 1.0e-3));
    float ang = stSafeAtan(py, px);

    // 永不剪切的开普勒整数谐波径向带（3600s 公共周期）
    const float T_BASE = 3600.0;
    float logR = log(max(r / innerR, 1.0)) * 2.55;
    float band0 = floor(logR);
    float band1 = band0 + 1.0;
    float bandBlend = smoothstep(0.14, 0.86, fract(logR));

    float rRep0 = innerR * exp((band0 + 0.5) / 2.55);
    float rRep1 = innerR * exp((band1 + 0.5) / 2.55);
    float harm0 = max(1.0, floor(760.0 * stSafePow(innerR / max(rRep0, innerR), 1.5) + 0.5));
    float harm1 = max(1.0, floor(760.0 * stSafePow(innerR / max(rRep1, innerR), 1.5) + 0.5));
    float shift0 = fract(harm0 * (timeSec / T_BASE)) * ST_TAU;
    float shift1 = fract(harm1 * (timeSec / T_BASE)) * ST_TAU;

    float spiralTwist = log(max(r / innerR, 1.0)) * 0.62;
    vec2 uv0 = vec2(fract((ang - shift0) * (1.0 / ST_TAU) + spiralTwist), fract(logR * 0.58 + band0 * 0.29));
    vec2 uv1 = vec2(fract((ang - shift1) * (1.0 / ST_TAU) + spiralTwist), fract(logR * 0.58 + band1 * 0.29));

    float cosGraze = max(abs(dot(rayDir, ringNormal)), 0.085);
    float diskLod = clamp(log2(max(r * 0.32, 0.24) / cosGraze), 0.0, 4.4);

    vec4 n0 = textureLod(Sampler2, uv0, diskLod);
    vec4 n1 = textureLod(Sampler2, uv1, diskLod);
    vec4 dn = mix(n0, n1, bandBlend);

    float hLocal = dot(p, ringNormal) / max(evalCineDiskScaleHeight(r, innerR, outerR), 1.0e-3);
    float zVol = hLocal * 0.14 + timeSec * 0.032;
    float curl0 = textureLod(Noise3D, vec3(uv0.x, uv0.y, zVol), 0.0).a;
    float curl1 = textureLod(Noise3D, vec3(uv1.x, uv1.y, zVol), 0.0).a;
    float curl3d = mix(curl0, curl1, bandBlend);

    // 极高对比度螺旋等离子磁丝（雕刻出深邃暗尘沟谷 × 炽热液态光河，彻底消灭灰白团雾感！）
    float cloudBase = dn.r * 0.45 + dn.g * 0.30 + curl3d * 0.25;
    float filaments = stSafePow(dn.b, 1.45);
    float hotKnots = dn.a * filaments;
    float fineRings = 0.55 + 0.45 * sin(logR * 12.5 + dn.r * 3.2);
    float structure = smoothstep(0.18, 0.88, cloudBase * 0.36 + filaments * 0.82 + hotKnots * 0.42) * fineRings;

    float ntTemp = stNovikovThorneTemp(r, innerR);
    float innerSoft = smoothstep(innerR * 0.90, innerR * 1.12, r);
    float outerSoft = 1.0 - smoothstep(0.46, 1.0, uNorm);
    float radialEnv = innerSoft * outerSoft * outerSoft;

    // 强化相对论切向速度，让迎面侧与背离侧产生史诗级多普勒左右色温/亮度张力！
    float betaMag = clamp(sqrt(0.55 * rs / max(r - rs * 0.95, rs * 0.42)), 0.12, 0.66);
    vec3 tangDir = normalize(-sin(ang) * ringU + cos(ang) * ringV);
    float gDoppler = stDopplerFactor(tangDir * betaMag, -rayDir);
    float gGrav = stGravitationalRedshift(r, rs);
    float gTotal = clamp(gDoppler * gGrav, 0.22, 3.20);

    // 4 维度差异化物理黑体 + 切伦科夫多普勒色盘（绝不发灰、绝无粉紫！）
    vec3 bbCol;
    if (envVariant == 3) {
        // 末地变体：极致冷冽星钻白 × 切伦科夫冰青 × 深皇家蓝宝石暗沟
        vec3 deepSapphire = vec3(0.018, 0.140, 0.620);
        vec3 iceCyan = vec3(0.140, 0.900, 1.000);
        vec3 starW = vec3(0.960, 0.990, 1.000);
        float hot = stSaturate(ntTemp * 0.65 + (gDoppler - 0.72) * 0.68);
        bbCol = mix(deepSapphire, iceCyan, smoothstep(0.12, 0.62, hot));
        bbCol = mix(bbCol, starW, smoothstep(0.58, 0.96, hot + filaments * 0.25));
    } else if (envVariant == 2) {
        // 下界变体：退行外缘炽烈熔金暗绯红，迎面内脊仍是绝冷切伦科夫星白冰青（极致冰火物理反差！）
        float baseK = mix(1450.0, 14800.0, stSafePow(ntTemp, 0.75)) + hotKnots * 3200.0 * ntTemp;
        bbCol = stSampleBlackbodyLut(Sampler1, baseK * gTotal);
        float approachIce = smoothstep(1.32, 2.25, gDoppler) * ntTemp * 0.58;
        bbCol = mix(bbCol, vec3(0.24, 0.92, 1.00), approachIce);
    } else {
        // 主世界 / 洞穴：深空星穹卡冈图雅电影主色（迎面侧切伦科夫冰青星白炽耀 × 赤道正面前景宝蓝流光 × 背离与双拱浓郁天文星金暗铜）
        float baseK = mix(1750.0, 17000.0, stSafePow(ntTemp, 0.72)) + hotKnots * 4200.0 * ntTemp;
        vec3 physBb = stSampleBlackbodyLut(Sampler1, baseK * gTotal);
        vec3 deepCobalt = vec3(0.015, 0.140, 0.660);
        vec3 brightCyan = vec3(0.120, 0.900, 1.000);
        vec3 astroGold  = vec3(1.000, 0.750, 0.300);
        vec3 deepBronze = vec3(0.840, 0.400, 0.110);
        vec3 stellarBlue = mix(deepCobalt, brightCyan, stSaturate(ntTemp * 0.78 + filaments * 0.46));
        vec3 warmWing = mix(deepBronze, astroGold, stSaturate(filaments * 0.90 + hotKnots * 0.65));
        // 迎面蓝移侧鲜明切伦科夫冰青，背离红移侧深邃天文星金暖光，消除平淡灰白色！
        float blueMix = smoothstep(0.86, 1.55, gDoppler) * (0.64 + 0.30 * ntTemp);
        float goldMix = smoothstep(1.08, 0.52, gDoppler) * (0.56 + 0.38 * smoothstep(0.16, 0.80, filaments + hotKnots * 0.5));
        bbCol = mix(physBb, stellarBlue, blueMix);
        bbCol = mix(bbCol, warmWing, goldMix);
        bbCol = mix(bbCol, vec3(0.97, 0.99, 1.00), smoothstep(1.38, 2.28, gTotal) * (0.46 + 0.44 * filaments));
    }

    float density = radialEnv * (0.20 + 1.90 * structure);
    float tau = density * stepWeight * 2.25;
    // 电影平衡相对论多普勒聚束指数 g^2.18：迎面侧流光炽耀、赤道前景带扎实浑厚真实遮挡背后光子环、背离双拱星金层次分明！
    float dopplerPower = stSafePow(gTotal, 2.12);
    float rawRadiant = density * dopplerPower * (0.34 + 2.15 * filaments + 1.12 * hotKnots) * energy * stepWeight;

    outMainCol = bbCol * (rawRadiant * 0.78);
    float hotHighlight = smoothstep(0.28, 0.88, ntTemp * 0.52 + filaments * 0.48 + hotKnots * 0.38);
    outSymEmit = bbCol * (rawRadiant * (0.38 + 0.94 * hotHighlight));
    outOpticalDepth = tau;
}

void integrateCineDiskSegment(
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
    inout vec3 accumSymEmit,
    inout float diskTrans,
    inout float frontDiskTrans,
    inout float bestHitT,
    vec3 relCam
) {
    vec3 pMid = 0.5 * (pPrev + pCur);
    float rMid = length(pMid - ringNormal * dot(pMid, ringNormal));
    if (rMid <= innerR * 0.86 || rMid >= outerR * 1.06 || diskTrans <= 0.015) {
        return;
    }

    float H = evalCineDiskScaleHeight(clamp(rMid, innerR, outerR), innerR, outerR);
    float envH = H * 2.65;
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

    float zA = dot(pA, ringNormal);
    float zB = dot(pB, ringNormal);
    float dzSeg = zB - zA;
    float invSqrt2H = 0.70710678 / max(H, 1.0e-4);
    float vA = zA * invSqrt2H;
    float vB = zB * invSqrt2H;

    float spanH = abs(dzSeg) / max(H, 1.0e-4);
    int subN = clamp(int(ceil(spanH * 1.65 + segLen / max(H * 1.6, 0.06))), 3, clamp(maxSubSamples / 2, 4, 10));
    bool useErfImportance = abs(dzSeg) > H * 0.06;

    float cA = useErfImportance ? stErf(vA) : 0.0;
    float cB = useErfImportance ? stErf(vB) : 0.0;
    float invSub = 1.0 / float(subN);
    float erfWeightConst = useErfImportance
        ? (abs(cB - cA) * 0.5 * 1.253314137 * (1.41421356 * H) * (segLen / max(abs(dzSeg), 1.0e-4)) * invSub)
        : 0.0;

    for (int q = 0; q < 10; q++) {
        if (q >= subN || diskTrans <= 0.015) {
            break;
        }
        float uq = (float(q) + mix(0.22, 0.78, fract(blueJitter + float(q) * 0.61803399))) * invSub;
        float tPos;
        float sampleWeight;

        if (useErfImportance) {
            float cq = mix(cA, cB, uq);
            float vq = stErfInv(cq);
            float zq = vq * (1.41421356 * H);
            tPos = stSaturate((zq - zA) / dzSeg);
            sampleWeight = erfWeightConst;
        } else {
            tPos = uq;
            float zq = mix(zA, zB, tPos);
            float vq = zq * invSqrt2H;
            sampleWeight = exp(-vq * vq) * segLen * invSub;
        }

        vec3 pq = mix(pA, pB, tPos);
        vec3 mainCol;
        vec3 symEmit;
        float tau;
        evalCineDiskPoint(
            pq, rayDir, ringU, ringV, ringNormal,
            rs, innerR, outerR, energy, timeSec, bladePhase, envVariant, sampleWeight,
            mainCol, symEmit, tau
        );
        if (tau > 1.0e-5) {
            float absorb = 1.0 - exp(-tau * 1.65);
            accumMainCol += mainCol * diskTrans;
            accumSymEmit += symEmit * diskTrans;
            diskTrans *= (1.0 - absorb * 0.93);
            if (isInwardLeg) {
                frontDiskTrans *= (1.0 - absorb * 0.96);
            }
            bestHitT = min(bestHitT, length(pq - relCam));
        }
    }
}

// 瑞士天文星盘级双层外置超细中空天文刻度轨道环（刀锋纤细线宽 + 锐利星金针刻度 + 真前后深度遮挡）
void evalAstroScaleRings(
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
    out vec3 outRingCol,
    out vec3 outRingEmit
) {
    outRingCol = vec3(0.0);
    outRingEmit = vec3(0.0);
    if (unlock <= 0.004) {
        return;
    }

    // 令天文刻度环相对吸积盘倾斜约 24°（在低仰角卡冈图雅构图下呈现优雅大椭圆立体环抱，零重叠遮挡！）
    float cT = cos(ringTiltRad);
    float sT = sin(ringTiltRad);
    vec3 rNormal = normalize(diskNormal * cT + diskV * sT);
    vec3 rV = normalize(diskV * cT - diskNormal * sT);
    vec3 rU = normalize(cross(rV, rNormal));

    float denom = dot(rd, rNormal);
    if (abs(denom) < 1.0e-4) {
        return;
    }
    float tHit = -dot(relCam, rNormal) / denom;
    if (tHit <= 0.25) {
        return;
    }

    vec3 pHit = relCam + rd * tHit;
    float x = dot(pHit, rU);
    float y = dot(pHit, rV);
    float r = sqrt(x * x + y * y);
    if (r < 3.25 || r > 4.95) {
        return;
    }

    // 严格前后遮挡：落在黑洞事件视界或前景致密吸积盘之后的刻度环自动真实隐没
    float occVis = 1.0;
    if (captured && tHit > occludeHitT) {
        occVis = 0.0;
    } else if (tHit > occludeHitT) {
        occVis = 0.14 + 0.86 * diskTrans;
    }
    if (occVis <= 0.01) {
        return;
    }

    float ang = stSafeAtan(y, x);
    float symAng = abs(ang) / ST_PI;
    float reveal = smoothstep(symAng - 0.12, symAng + 0.02, unlock * 1.18);
    float dScan = (symAng - unlock * 1.05) / 0.035;
    float scanHead = exp(-(dScan * dScan)) * smoothstep(0.02, 0.15, unlock) * (1.0 - smoothstep(0.88, 1.0, unlock));
    if (reveal <= 0.004) {
        return;
    }

    // 超精细距离自适应线宽（呈现光学星图仪标级锐利度，不泛粗白条）
    float graze = max(abs(denom), 0.14);
    float pxWorld = clamp(tHit * angFoot / graze, 0.0042, 0.052);

    vec3 cyanWire = (envVariant == 3) ? vec3(0.42, 0.92, 1.00) : vec3(0.14, 0.82, 1.00);
    vec3 goldTick = (envVariant == 3) ? vec3(0.84, 0.95, 1.00) : ((envVariant == 2) ? vec3(1.00, 0.66, 0.24) : vec3(1.00, 0.82, 0.40));
    vec3 starWhite = vec3(0.97, 0.99, 1.00);

    // 内环（r = 3.72）：刀锋纤细轨道线 + 72 细刻度 + 12 宫极细星金针刻度
    float rIn = 3.72;
    float dIn = abs(r - rIn);
    float wIn = max(0.0068, pxWorld * 0.88);
    float fluxIn = 0.0068 / wIn;
    float qIn = dIn / wIn;
    float lineIn = exp(-(qIn * qIn)) * fluxIn;

    float rotIn = ang + timeSec * 0.16;
    float tick72 = smoothstep(0.93, 0.995, cos(rotIn * 72.0)) * (1.0 - smoothstep(0.030, 0.078, dIn));
    float major12 = smoothstep(0.989, 0.9996, cos(rotIn * 12.0)) * (1.0 - smoothstep(0.072, 0.168, dIn));

    // 外环（r = 4.38）：反向缓转精密虚线游标轨道
    float rOut = 4.38;
    float dOut = abs(r - rOut);
    float wOut = max(0.0060, pxWorld * 0.84);
    float fluxOut = 0.0060 / wOut;
    float qOut = dOut / wOut;
    float rotOut = ang - timeSec * 0.11;
    float dashOut = smoothstep(-0.10, 0.42, sin(rotOut * 6.0)) * (0.42 + 0.58 * smoothstep(0.35, 0.88, cos(rotOut * 72.0)));
    float lineOut = exp(-(qOut * qOut)) * fluxOut * (0.24 + 0.76 * dashOut);

    // 7 枚对应 SevenStarPattern 真实角位的微型 4 芒星座星标（内/外环间 r = 4.05）
    float starMarkers = 0.0;
    float siteAngles[7];
    siteAngles[0] = RingSitesA.x;
    siteAngles[1] = RingSitesA.y;
    siteAngles[2] = RingSitesA.z;
    siteAngles[3] = RingSitesA.w;
    siteAngles[4] = RingSitesB.x;
    siteAngles[5] = RingSitesB.y;
    siteAngles[6] = RingSitesB.z;
    float rMid = 4.05;
    for (int i = 0; i < 7; i++) {
        float sa = siteAngles[i] + timeSec * 0.08;
        vec2 sitePt = vec2(cos(sa), sin(sa)) * rMid;
        vec2 dPt = vec2(x, y) - sitePt;
        float distPt = length(dPt);
        if (distPt < 0.24) {
            float dotCore = exp(-distPt * distPt * 420.0);
            float crossSpike = (exp(-abs(dPt.x) * 125.0 - abs(dPt.y) * 16.0) + exp(-abs(dPt.y) * 125.0 - abs(dPt.x) * 16.0)) * 0.62;
            starMarkers += (dotCore * 1.45 + crossSpike * 0.72);
        }
    }

    vec3 col = cyanWire * (lineIn * 0.84 + tick72 * 0.54 + lineOut * 0.72)
             + goldTick * (major12 * 1.75 + lineOut * 0.20)
             + starWhite * (starMarkers * 1.35 + scanHead * (lineIn + lineOut) * 3.0);

    float env = reveal * occVis;
    outRingCol = col * (env * 0.72);
    outRingEmit = col * (env * 0.86);
}

// 严格解析喷流包围圆柱紧致 24 步双股螺旋 MHD 相对论双极喷流（彻底根除 Round 1 长步距胡椒盐噪点！）
void evalDiveBipolarJet(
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

    // 精确求射线与紧贴双极喷流外廓的无限圆柱（半径 R_cyl = 2.15）的精确交区间 [tCyl0, tCyl1]
    float rdA = dot(rd, axis);
    float roA = dot(relCam, axis);
    vec3 rdPerp = rd - axis * rdA;
    vec3 roPerp = relCam - axis * roA;

    float a = dot(rdPerp, rdPerp);
    float b = dot(roPerp, rdPerp);
    float cylR = 2.15;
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

    float jetLen = 13.5;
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

    // 24 步全部精准压缩在紧致喷流圆柱内，步距缩小 10 倍，丝滑零颗粒！
    const int JSTEPS = 24;
    float dt = (t1 - t0) / float(JSTEPS);
    float t = t0 + dt * (0.25 + 0.50 * blueJitter);

    vec3 farCol = (envVariant == 3) ? vec3(0.14, 0.42, 1.00) : ((envVariant == 2) ? vec3(0.20, 0.34, 0.96) : vec3(0.06, 0.24, 0.96));
    vec3 nearCol = vec3(0.14, 0.92, 1.00);
    vec3 coreWhite = vec3(0.96, 0.99, 1.00);

    vec3 accCol = vec3(0.0);
    vec3 accEmit = vec3(0.0);
    for (int i = 0; i < JSTEPS; i++) {
        vec3 p = relCam + rd * t;
        float h = dot(p, axis);
        float ah = abs(h);
        // 喷流由磁层极冠外侧 ah > 0.92 加速射出，彻底避免在黑洞漆黑视界正中心内部留下前景竖纹！
        if (ah > 0.92 && ah < jetLen) {
            vec3 radial = p - axis * h;
            float r = length(radial);
            float hNorm = stSaturate((ah - 0.92) / (jetLen - 0.92));
            float coneR = mix(0.16, 1.32, stSafePow(hNorm, 0.86));
            if (r < coneR * 2.15) {
                float ang = stSafeAtan(dot(radial, ringV), dot(radial, ringU));
                float poleSign = (h >= 0.0) ? 1.0 : -1.0;

                float helixPhase = ang * 2.0 - poleSign * ah * 1.95 + timeSec * (4.8 + 4.0 * diveAmt);
                float helixStrand = 0.30 + 0.70 * stSafePow(0.5 + 0.5 * cos(helixPhase), 3.0);
                float machKnot = 0.72 + 0.28 * sin(ah * 3.8 - poleSign * timeSec * 11.0);

                vec3 nPos = p * 0.24 - axis * (poleSign * timeSec * (0.65 + 0.75 * diveAmt));
                vec4 n3 = textureLod(Noise3D, nPos, 0.0);

                float coreProf = exp(-(r * r) / max(coneR * coneR * 0.24, 1.0e-4));
                float sheathProf = exp(-(r * r) / max(coneR * coneR * 1.32, 1.0e-4));
                float longEnv = smoothstep(0.0, 0.18, hNorm) * stSafePow(1.0 - hNorm, 1.20);

                vec3 jetDir = axis * poleSign;
                float gJet = stDopplerFactor(jetDir * 0.50, -rd);
                vec3 jCol = mix(farCol, nearCol, stSaturate((gJet - 0.60) * 0.96));
                jCol = mix(jCol, coreWhite, coreProf * 0.76);

                // 拉升双股螺旋喷流立体璀璨度（切伦科夫白炽轴心 + 宝蓝电离螺旋外鞘）
                float dens = (coreProf * 1.85 + sheathProf * 0.50) * longEnv * helixStrand * machKnot * (0.48 + 0.52 * n3.a) * dt;
                vec3 contrib = jCol * (dens * jetStrength * stSafePow(gJet, 1.42) * 0.68);
                accCol += contrib * 0.82;
                accEmit += contrib * 1.32;
            }
        }
        t += dt;
    }

    outJetCol = accCol;
    outJetEmit = accEmit;
}
