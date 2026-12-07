// 微缩黑洞观测舱 2D Binet 吸积盘积分、深空星幕与双极微喷流库（Step 9.2 自 st_tooltip_blackhole.fsh 拆出，位于主着色器 uniform/in/out 声明之后原位引入）

float evalPodDiskH(float r, float innerR, float outerR) {
    float u = stSaturate((r - innerR) / max(outerR - innerR, 1.0e-3));
    return 0.044 + 0.038 * stSafePow(u, 1.12);
}

void evalPodDiskPoint(
    vec3 p,
    vec3 rayDir,
    vec3 ringU,
    vec3 ringV,
    vec3 ringNormal,
    float rs,
    float innerR,
    float outerR,
    float timeSec,
    bool hasNoise3D,
    float stepWeight,
    out vec3 outMainCol,
    out vec3 outEmitCol,
    out float outTau
) {
    outMainCol = vec3(0.0);
    outEmitCol = vec3(0.0);
    outTau = 0.0;

    float px = dot(p, ringU);
    float py = dot(p, ringV);
    float r = sqrt(px * px + py * py);
    if (r <= innerR * 0.90 || r >= outerR) {
        return;
    }

    float uNorm = stSaturate((r - innerR) / max(outerR - innerR, 1.0e-3));
    float ang = stSafeAtan(py, px);

    // 无差速剪切开普勒整数谐波旋转带（公共周期 600s）
    const float T_BASE = 600.0;
    float logR = log(max(r / innerR, 1.0)) * 2.50;
    float band0 = floor(logR);
    float band1 = band0 + 1.0;
    float bandBlend = smoothstep(0.15, 0.85, fract(logR));

    float rRep0 = innerR * exp((band0 + 0.5) / 2.50);
    float rRep1 = innerR * exp((band1 + 0.5) / 2.50);
    float harm0 = max(1.0, floor(150.0 * stSafePow(innerR / max(rRep0, innerR), 1.5) + 0.5));
    float harm1 = max(1.0, floor(150.0 * stSafePow(innerR / max(rRep1, innerR), 1.5) + 0.5));
    float shift0 = fract(harm0 * (timeSec / T_BASE)) * ST_TAU;
    float shift1 = fract(harm1 * (timeSec / T_BASE)) * ST_TAU;

    float spiralTwist = log(max(r / innerR, 1.0)) * 0.65;
    vec2 uv0 = vec2(fract((ang - shift0) * (1.0 / ST_TAU) + spiralTwist), fract(logR * 0.56 + band0 * 0.29));
    vec2 uv1 = vec2(fract((ang - shift1) * (1.0 / ST_TAU) + spiralTwist), fract(logR * 0.56 + band1 * 0.29));

    float cosGraze = max(abs(dot(rayDir, ringNormal)), 0.14);
    float diskLod = clamp(log2(max(r * 0.42, 0.28) / cosGraze), 0.38, 4.2);

    vec4 n0 = textureLod(Sampler2, uv0, diskLod);
    vec4 n1 = textureLod(Sampler2, uv1, diskLod);
    vec4 dn = mix(n0, n1, bandBlend);

    float curlVal = dn.g;
    if (hasNoise3D) {
        float hLoc = dot(p, ringNormal) / max(evalPodDiskH(r, innerR, outerR), 1.0e-3);
        float zV = hLoc * 0.14 + timeSec * 0.04;
        curlVal = mix(
            texture(Noise3D, vec3(uv0.x, uv0.y, zV)).a,
            texture(Noise3D, vec3(uv1.x, uv1.y, zV)).a,
            bandBlend
        );
    }

    float cloudBase = dn.r * 0.38 + dn.g * 0.32 + curlVal * 0.30;
    float filaments = stSafePow(dn.b, 1.56);
    float hotKnots = dn.a * filaments;
    float fineRings = 0.50 + 0.50 * sin(logR * 13.5 + dn.r * 3.4);
    float structure = smoothstep(0.16, 0.88, cloudBase * 0.30 + filaments * 0.90 + hotKnots * 0.46) * fineRings;

    float ntTemp = stNovikovThorneTemp(r, innerR);
    float innerSoft = smoothstep(innerR * 0.90, innerR * 1.12, r);
    float outerSoft = 1.0 - smoothstep(0.42, 1.0, uNorm);
    float radialEnv = innerSoft * outerSoft * outerSoft;

    float betaMag = clamp(sqrt(0.55 * rs / max(r - rs * 0.95, rs * 0.42)), 0.12, 0.64);
    vec3 tangDir = normalize(-sin(ang) * ringU + cos(ang) * ringV);
    float gDoppler = stDopplerFactor(tangDir * betaMag, -rayDir);
    float gGrav = stGravitationalRedshift(r, rs);
    float gTotal = clamp(gDoppler * gGrav, 0.24, 3.05);

    // 高色度纯深空卡冈图雅色板（迎面电光切伦科夫冰青星白 × 赤道皇家深蓝 × 背离璀璨天文星金，0% 粉紫零灰蒙！）
    float baseK = mix(1950.0, 18500.0, stSafePow(ntTemp, 0.72)) + hotKnots * 4200.0 * ntTemp;
    vec3 physBb = stSampleBlackbodyLut(Sampler1, baseK * gTotal);
    vec3 deepCobalt = vec3(0.014, 0.190, 0.840);
    vec3 brightCyan = vec3(0.060, 0.940, 1.000);
    vec3 astroGold  = vec3(1.000, 0.710, 0.190);
    vec3 deepBronze = vec3(0.840, 0.390, 0.065);
    vec3 stellarBlue = mix(deepCobalt, brightCyan, stSaturate(ntTemp * 0.74 + filaments * 0.54));
    vec3 warmWing = mix(deepBronze, astroGold, stSaturate(filaments * 0.88 + hotKnots * 0.60));

    float blueMix = smoothstep(0.82, 1.46, gDoppler) * (0.76 + 0.22 * ntTemp);
    float goldMix = smoothstep(1.06, 0.58, gDoppler) * (0.64 + 0.32 * smoothstep(0.14, 0.80, filaments + hotKnots * 0.55));
    vec3 bbCol = mix(physBb, stellarBlue, blueMix);
    bbCol = mix(bbCol, warmWing, goldMix);
    bbCol = mix(bbCol, vec3(0.96, 0.99, 1.00), smoothstep(1.48, 2.38, gTotal) * (0.40 + 0.44 * filaments));

    // Step 8.5~8.6：熵增蚀解 0.00 K 寒霜失温熄光 × 真空衰变奇点捏缩 × 曲率潮汐与复燃脉冲
    float surgeFx = clamp(PodFx.x, 0.0, 1.5);
    float frostFx = stSaturate(PodFx.z);
    float freezeFx = stSaturate(PodFx2.x);
    float pinchFx = stSaturate(PodFx2.y);
    float relightFx = stSaturate(PodFx2.z);
    if (frostFx > 0.005 || freezeFx > 0.005) {
        vec3 cryoWing = mix(vec3(0.05, 0.32, 0.72), vec3(0.68, 0.96, 1.00), stSaturate(filaments * 0.62 + uNorm * 0.38));
        float coldAmt = stSaturate(frostFx * (0.45 + 0.35 * uNorm) + freezeFx * 0.58);
        bbCol = mix(bbCol, cryoWing, coldAmt);
    }
    if (relightFx > 0.01) {
        bbCol = mix(bbCol, mix(brightCyan, vec3(0.98, 0.99, 1.00), 0.55), relightFx * (0.42 + 0.45 * filaments));
    }
    if (surgeFx > 0.01) {
        vec3 quasarHint = mix(brightCyan, astroGold, stSaturate(goldMix * 1.15));
        bbCol = mix(bbCol, mix(quasarHint, vec3(0.98, 0.99, 1.00), 0.32), stSaturate(surgeFx * 0.30) * filaments);
    }

    float density = radialEnv * (0.18 + 2.08 * structure);
    float tau = density * stepWeight * 2.45;
    float dopplerPower = stSafePow(gTotal, 2.02);
    // 熵增热寂期（freezeFx→1）将吸积盘压暗熄光至 ~24%；真空衰变停拍捏缩期（pinchFx→1）向中心收光把反差全部让给针尖奇点！
    float dimFreeze = mix(1.0, 0.24, freezeFx);
    float dimPinch = mix(1.0, 0.28, pinchFx * pinchFx);
    float surgeBoost = (1.0 + surgeFx * (0.62 + 0.40 * filaments) + relightFx * 0.95) * dimFreeze * dimPinch;
    float rawRadiant = density * dopplerPower * (0.30 + 2.12 * filaments + 1.08 * hotKnots) * 1.24 * surgeBoost * stepWeight;

    outMainCol = bbCol * (rawRadiant * 0.78);
    float hotHi = smoothstep(0.28, 0.86, ntTemp * 0.52 + filaments * 0.50 + hotKnots * 0.38);
    outEmitCol = bbCol * (rawRadiant * (0.36 + 0.88 * hotHi));
    outTau = tau;
}

void integratePodDiskSeg(
    vec3 pPrev,
    vec3 pCur,
    vec3 rayDir,
    vec3 ringU,
    vec3 ringV,
    vec3 ringNormal,
    float rs,
    float innerR,
    float outerR,
    float timeSec,
    bool hasNoise3D,
    float blueJitter,
    bool isInwardLeg,
    inout vec3 accumMain,
    inout vec3 accumEmit,
    inout float diskTrans,
    inout float frontDiskTrans
) {
    vec3 pMid = 0.5 * (pPrev + pCur);
    float rMid = length(pMid - ringNormal * dot(pMid, ringNormal));
    if (rMid <= innerR * 0.86 || rMid >= outerR * 1.05 || diskTrans <= 0.015) {
        return;
    }

    float H = evalPodDiskH(clamp(rMid, innerR, outerR), innerR, outerR);
    float envH = H * 2.60;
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

    // 5~8 子步紧致分层积分，彻底消灭微缩黑洞无 TAA 下沿赤道掠射面的细颗粒噪点，呈 IMAX 丝绸质感！
    float spanH = abs(dzSeg) / max(H, 1.0e-4);
    int subN = clamp(int(ceil(spanH * 1.65 + segLen / max(H * 1.6, 0.065))), 5, 8);
    bool useErf = abs(dzSeg) > H * 0.06;

    float cA = useErf ? stErf(vA) : 0.0;
    float cB = useErf ? stErf(vB) : 0.0;
    float invSub = 1.0 / float(subN);
    float erfW = useErf
        ? (abs(cB - cA) * 0.5 * 1.253314137 * (1.41421356 * H) * (segLen / max(abs(dzSeg), 1.0e-4)) * invSub)
        : 0.0;

    for (int q = 0; q < 8; q++) {
        if (q >= subN || diskTrans <= 0.015) {
            break;
        }
        float uq = (float(q) + 0.35 + 0.30 * fract(blueJitter + float(q) * 0.61803399)) * invSub;
        float tPos;
        float sampleW;
        if (useErf) {
            float cq = mix(cA, cB, uq);
            float vq = stErfInv(cq);
            float zq = vq * (1.41421356 * H);
            tPos = stSaturate((zq - zA) / dzSeg);
            sampleW = erfW;
        } else {
            tPos = uq;
            float zq = mix(zA, zB, tPos);
            float vq = zq * invSqrt2H;
            sampleW = exp(-vq * vq) * segLen * invSub;
        }

        vec3 pq = mix(pA, pB, tPos);
        vec3 mCol;
        vec3 eCol;
        float tau;
        evalPodDiskPoint(
            pq, rayDir, ringU, ringV, ringNormal,
            rs, innerR, outerR, timeSec, hasNoise3D, sampleW,
            mCol, eCol, tau
        );
        if (tau > 1.0e-5) {
            float absorb = 1.0 - exp(-tau * 1.65);
            accumMain += mCol * diskTrans;
            accumEmit += eCol * diskTrans;
            diskTrans *= (1.0 - absorb * 0.93);
            if (isInwardLeg) {
                frontDiskTrans *= (1.0 - absorb * 0.96);
            }
        }
    }
}

// 掌中微缩黑洞流动纯深空星图背景（带暗尘埃银河与高对比针尖黑体微星）
vec3 evalPodSpaceBackdrop(vec3 dir, float timeSec, float angFoot, bool hasNoise3D, out vec3 outStarEmit) {
    vec3 d = normalize(dir);
    vec3 gUp = normalize(vec3(0.42, 0.84, -0.34));
    vec3 gFwd;
    vec3 gRight;
    stSafeOrthoBasis(gUp, gFwd, gRight);

    vec3 gd = vec3(dot(d, gFwd), dot(d, gUp), dot(d, gRight));
    float lat = gd.y;
    float coreBand = exp(-lat * lat * 22.0);
    float wideBand = exp(-lat * lat * 5.8);

    float cBig;
    float cFine;
    float dustMask;
    if (hasNoise3D) {
        vec3 nc = vec3(gd.x * 0.56, gd.y * 1.25, gd.z * 0.56) + vec3(0.42, 0.50, 0.35 + timeSec * 0.008);
        vec4 nA = texture(Noise3D, nc);
        vec4 nB = texture(Noise3D, nc * 2.65 + vec3(0.17, -0.29, 0.41));
        cBig = nA.r * 0.62 + nA.g * 0.38;
        cFine = nB.r * 0.52 + nB.g * 0.48;
        dustMask = nA.b * 0.55 + nB.b * 0.45;
    } else {
        float f1 = stFbm3(gd * 2.4 + vec3(0.0, 0.0, timeSec * 0.04));
        float f2 = stFbm3(gd * 6.2 + vec3(1.7, -0.9, 0.3));
        cBig = f1;
        cFine = f2;
        dustMask = 0.5 * (f1 + f2);
    }

    float dustTrans = exp(-coreBand * smoothstep(0.34, 0.72, dustMask) * 4.2);
    vec3 abyss = vec3(0.0014, 0.0042, 0.0155);
    vec3 royal = vec3(0.016, 0.115, 0.440);
    vec3 cyan  = vec3(0.045, 0.420, 0.680);
    vec3 gold  = vec3(0.860, 0.650, 0.340);

    vec3 nebCol = mix(royal, cyan, smoothstep(0.32, 0.78, cFine));
    nebCol = mix(nebCol, gold, coreBand * smoothstep(0.55, 0.90, cBig) * 0.30);
    float frostBg = stSaturate(PodFx.z);
    if (frostBg > 0.005) {
        nebCol = mix(nebCol, vec3(0.22, 0.88, 1.00), frostBg * 0.52);
    }
    float nebDens = wideBand * (0.08 + 0.45 * smoothstep(0.32, 0.85, cBig)) + coreBand * (0.45 * cFine);
    vec3 milky = nebCol * (nebDens * 0.44 * (0.12 + 0.88 * dustTrans));

    vec3 stars = stStarfieldLut(d, timeSec * 0.7, max(angFoot * 0.82, 0.0025), Sampler1) * (0.28 + 0.72 * dustTrans) * 1.55;
    float sLuma = stLuma(stars);
    outStarEmit = stars * smoothstep(0.45, 1.65, sLuma) * 0.88;
    return abyss + milky + stars;
}

// 紧致包围圆柱 12 步微型双极相对论喷流（极冠外侧 ah > 0.82 平滑起射，零颗粒零视界污染）
void evalPodMiniJet(
    vec3 relCam,
    vec3 rd,
    vec3 axis,
    vec3 ringU,
    vec3 ringV,
    float timeSec,
    float blueJitter,
    bool captured,
    float occludeHitT,
    out vec3 outJetCol,
    out vec3 outJetEmit
) {
    outJetCol = vec3(0.0);
    outJetEmit = vec3(0.0);

    float rdA = dot(rd, axis);
    float roA = dot(relCam, axis);
    vec3 rdPerp = rd - axis * rdA;
    vec3 roPerp = relCam - axis * roA;

    float a = dot(rdPerp, rdPerp);
    float b = dot(roPerp, rdPerp);
    float cylR = 1.05;
    float c = dot(roPerp, roPerp) - cylR * cylR;
    if (a < 1.0e-5) {
        return;
    }
    float disc = b * b - a * c;
    if (disc <= 0.0) {
        return;
    }
    float sq = sqrt(disc);
    float t0 = max(0.05, (-b - sq) / a);
    float t1 = (-b + sq) / a;
    vec2 spHit = stIntersectSphere(relCam, rd, vec3(0.0), 5.6);
    if (spHit.y <= 0.0) {
        return;
    }
    t0 = max(t0, spHit.x);
    t1 = min(t1, spHit.y);
    if (captured) {
        t1 = min(t1, occludeHitT);
    }
    if (t1 <= t0 + 0.02) {
        return;
    }

    const int JSTEPS = 12;
    float dt = (t1 - t0) / float(JSTEPS);
    float t = t0 + dt * (0.28 + 0.44 * blueJitter);

    vec3 farCol = vec3(0.08, 0.30, 0.96);
    vec3 nearCol = vec3(0.16, 0.92, 1.00);
    vec3 coreWhite = vec3(0.96, 0.99, 1.00);
    vec3 gammaGold = vec3(1.00, 0.82, 0.38);

    float jetBoost = clamp(PodFx.y, 0.0, 2.0);
    float freezeJet = stSaturate(PodFx2.x);
    float pinchJet = stSaturate(PodFx2.y);
    float gammaOver = stSaturate(PodFx2.w);
    float jetGain = (1.0 + jetBoost * 1.15 + gammaOver * 0.65) * mix(1.0, 0.16, freezeJet) * mix(1.0, 0.10, pinchJet);
    float maxJetH = 5.2 + jetBoost * 0.42 + gammaOver * 0.25;
    float frostJet = stSaturate(PodFx.z);

    vec3 accCol = vec3(0.0);
    vec3 accEmit = vec3(0.0);
    for (int i = 0; i < JSTEPS; i++) {
        vec3 p = relCam + rd * t;
        float h = dot(p, axis);
        float ah = abs(h);
        if (ah > 0.82 && ah < maxJetH) {
            vec3 radial = p - axis * h;
            float r = length(radial);
            float hNorm = stSaturate((ah - 0.82) / max(maxJetH - 0.82, 1.0));
            float coneR = mix(0.085, 0.52, stSafePow(hNorm, 0.85)) * (1.0 + jetBoost * 0.14);
            if (r < coneR * 2.0) {
                float ang = stSafeAtan(dot(radial, ringV), dot(radial, ringU));
                float poleSign = (h >= 0.0) ? 1.0 : -1.0;
                float helix = 0.38 + 0.62 * stSafePow(0.5 + 0.5 * cos(ang * 2.0 - poleSign * ah * 2.8 + timeSec * (4.2 + jetBoost * 2.6)), 2.6);
                float coreProf = exp(-(r * r) / max(coneR * coneR * 0.22, 1.0e-4));
                float sheathProf = exp(-(r * r) / max(coneR * coneR * 1.15, 1.0e-4));
                float env = smoothstep(0.0, 0.14, hNorm) * stSafePow(1.0 - hNorm, 1.05);
                vec3 jCol = mix(mix(farCol, nearCol, 0.72), coreWhite, coreProf * 0.80);
                jCol = mix(jCol, gammaGold, stSaturate((jetBoost - 0.20) * 0.40) * (sheathProf * 0.85 + coreProf * 0.25));
                jCol = mix(jCol, vec3(0.76, 0.97, 1.00), frostJet * 0.45);
                float dens = (coreProf * 1.65 + sheathProf * 0.48) * env * helix * dt;
                vec3 contrib = jCol * (dens * 0.78 * jetGain);
                accCol += contrib * 0.84;
                accEmit += contrib * 1.32;
            }
        }
        t += dt;
    }
    outJetCol = accCol;
    outJetEmit = accEmit;
}

