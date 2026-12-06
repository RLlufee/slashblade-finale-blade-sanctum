#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>
#moj_import <annihilationblade:st_astro.glsl>
#moj_import <annihilationblade:st_relativity.glsl>

// =================================================================================================
// 星穹引擎 Step 8.3：掌中观测舱专属 —— 实时 32 步 2D Binet 卡冈图雅微缩黑洞 × 瑞士天文表圈
//   - 继承 Step 8.2 Round 5 全套物理精修成果：
//       1. 32~40 步 2D 共面 Binet RK4 + 顺行紧致 ISCO (innerR = 2.15 * rs) + 低仰角近赤道对称上下双拱；
//       2. 入站射线腿前景盘透射率 frontDiskTrans 真实遮挡背后光子环，100% 消除悬空错位白圈；
//       3. 迎面切伦科夫冰青星白 × 背离克制天文星金多普勒聚束（严守 Step 7.5 纯深空色板，0% 粉紫）；
//       4. 交互式鼠标微视差倾角（±6°），令掌中黑洞随光标轻轻转动呈现真实三维景深；
//       5. 紧致解析圆柱 12 步丝滑微型双极喷流 + 双反向 72/12 刻度瑞士天文星盘表圈 + 7 枚星座微星标；
//       6. 输出经 Troy Sobotka AgX + IEC sRGB 色调映射，供 st_liquid_glass 透过曲面水晶透镜封装折射。
// =================================================================================================

uniform sampler2D Sampler0; // 64×64 Void-and-Cluster 蓝噪声
uniform sampler2D Sampler1; // 256×1 Planck-CIE 物理黑体 LUT
uniform sampler2D Sampler2; // 256² 带硬件 Mipmap 4 通道吸积盘脊噪声 (DiskNoiseTex)
uniform sampler3D Noise3D;  // GL_TEXTURE12: 64³ 体积 Curl 噪声

uniform vec2 OutSize;
uniform vec4 PodParams;     // x=timeSec, y=bladePhase(0..1), z=hasNoise3D(>0.5), w=binetSteps(28..40)
uniform vec4 PodTilt;       // x=cursorYawRad, y=cursorPitchRad, z=frameIdx, w=zoomScale
uniform vec4 PodFx;         // Step 8.5: x=accretionSurge(0..1.5), y=jetBoost(0..2.0), z=frostTint(0..1), w=capturePulse(0..1)
uniform vec4 PodFx2;        // Step 8.6: x=spinFreeze(0..1 熵增熄光冻结), y=collapsePinch(0..1 真空奇点捏缩), z=tidalOrRelight(0..1 潮汐/复燃闪回), w=gammaOverdrive(0..1 伽马极轴过载)

in vec2 texCoord;
out vec4 fragColor;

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

void main() {
    vec2 p = (texCoord - 0.5) * 2.0;
    float rPod = length(p);
    float timeSec = PodParams.x;
    bool hasNoise3D = PodParams.z > 0.5;
    int cfgSteps = clamp(int(PodParams.w + 0.5), 24, 44);
    float zoom = max(PodTilt.w, 0.65);

    // ── 一致控制流顶层构建虚拟观测舱相机并求屏幕导数（100% GLSL 150 无 UB） ──
    float camDist = 6.25 / zoom;
    float azim = -0.22 + clamp(PodTilt.x, -0.22, 0.22);
    float elev = clamp(0.118 + PodTilt.y, 0.04, 0.28);
    vec3 relCam = vec3(
        camDist * cos(elev) * sin(azim),
        camDist * sin(elev),
        camDist * cos(elev) * cos(azim)
    );
    vec3 fwd = normalize(-relCam);
    vec3 upHint = vec3(0.0, 1.0, 0.0);
    vec3 right = normalize(cross(fwd, upHint));
    vec3 up = normalize(cross(right, fwd));

    float tanHalfFov = 0.44;
    vec3 rd = normalize(fwd + right * (p.x * tanHalfFov) + up * (p.y * tanHalfFov));

    float angFoot = max(length(dFdx(rd)) + length(dFdy(rd)), 0.0022);
    float rawImpactB = length(cross(relCam, rd));
    float dbPixel = max(fwidth(rawImpactB), 0.0012);
    float drPix = max(fwidth(rPod), 0.004);

    vec4 bn = stBlueNoise(Sampler0, gl_FragCoord.xy, PodTilt.z);

    // 史瓦西/自旋卡冈图雅微缩黑洞几何参数（倾斜 16° 如高级陀飞轮星象表；Step 8.6 支持真空衰变向心捏缩至针尖奇点）
    float collapsePinch = stSaturate(PodFx2.y);
    float tidalPulse = stSaturate(PodFx2.z);
    float spinFreeze = stSaturate(PodFx2.x);
    float gammaOver = stSaturate(PodFx2.w);
    float pinchScale = mix(1.0, 0.36, collapsePinch * collapsePinch);
    float rs = 0.285 * pinchScale;
    float innerR = rs * 2.15;
    float outerR = 2.68 * mix(1.0, 0.56, collapsePinch);
    float lensR = 6.15;
    vec3 ringNormal = normalize(vec3(-0.26, 0.955, 0.13));
    vec3 ringU;
    vec3 ringV;
    stSafeOrthoBasis(ringNormal, ringU, ringV);

    vec2 lensHit = stIntersectSphere(relCam, rd, vec3(0.0), lensR);
    bool enteredLens = (lensHit.y > 0.0);
    bool captured = false;

    vec3 diskMain = vec3(0.0);
    vec3 diskEmit = vec3(0.0);
    float diskTrans = 1.0;
    float frontDiskTrans = 1.0;
    float minRadiusVisited = 1.0e6;
    float totalPhiTurned = 0.0;
    float impactB = rawImpactB;
    float occludeHitT = camDist;
    vec3 exitDir = rd;

    if (enteredLens) {
        vec3 rayStart = relCam;
        vec3 rayDir = rd;
        if (lensHit.x > 0.0) {
            rayStart = relCam + rd * lensHit.x;
            rayDir = stFiniteSegmentDeflect(relCam, rd, rs, camDist, lensR, false);
        }

        StBinetOrbit orb = stInitBinetOrbit(rayStart, rayDir, rs);
        impactB = orb.b;
        captured = !orb.valid;

        float u = orb.u;
        float du = orb.du;
        float phi = orb.phi;
        float uHorizon = 1.0 / max(rs * 1.008, 1.0e-4);
        float uEscape = 1.0 / max(lensR * 1.03, 1.0);
        float baseDphi = (cfgSteps >= 38) ? 0.125 : 0.148;

        if (captured) {
            float rP0 = length(rayStart);
            if (rP0 > rs * 1.01) {
                vec3 capPos = (rayStart / rP0) * (rs * 1.03);
                integratePodDiskSeg(
                    rayStart, capPos, rayDir, ringU, ringV, ringNormal,
                    rs, innerR, outerR, timeSec, hasNoise3D, bn.g, true,
                    diskMain, diskEmit, diskTrans, frontDiskTrans
                );
                occludeHitT = min(occludeHitT, max(0.25, length(capPos - relCam)));
            }
        } else {
            vec3 pPrev = stBinetPos(orb, max(u, 1.0e-5), phi);
            minRadiusVisited = min(minRadiusVisited, length(pPrev));
            float firstJitter = 0.96 + 0.08 * bn.r;
            bool ended = false;

            for (int step = 0; step < 44; step++) {
                if (step >= cfgSteps) {
                    break;
                }
                float duLimit = (0.36 * max(u, 1.0 / lensR) + 0.05 / rs) / max(abs(du), 1.0e-4);
                float dphi = min(stBinetAdaptiveDphi(u, rs, baseDphi), max(0.018, duLimit)) * (step == 0 ? firstJitter : 1.0);
                float uPrev = u;
                float duPrev = du;
                float phiPrev = phi;

                stBinetStep(u, du, rs, dphi);
                phi += dphi;
                totalPhiTurned = phi;

                if (u >= uHorizon) {
                    captured = true;
                    vec3 capPos = stBinetPos(orb, uHorizon, phi);
                    vec3 capDir = stBinetDir(orb, max(0.5 * (uPrev + uHorizon), 1.0e-5), 0.5 * (duPrev + du), 0.5 * (phiPrev + phi));
                    integratePodDiskSeg(
                        pPrev, capPos, capDir, ringU, ringV, ringNormal,
                        rs, innerR, outerR, timeSec, hasNoise3D, bn.g, true,
                        diskMain, diskEmit, diskTrans, frontDiskTrans
                    );
                    occludeHitT = min(occludeHitT, max(0.25, length(capPos - relCam)));
                    ended = true;
                    break;
                }

                vec3 pCur = stBinetPos(orb, max(u, 1.0e-5), phi);
                minRadiusVisited = min(minRadiusVisited, length(pCur));

                vec3 segDir = stBinetDir(orb, max(0.5 * (uPrev + u), 1.0e-5), 0.5 * (duPrev + du), 0.5 * (phiPrev + phi));
                bool inwardLeg = (duPrev > 0.0) || (du > 0.0);
                integratePodDiskSeg(
                    pPrev, pCur, segDir, ringU, ringV, ringNormal,
                    rs, innerR, outerR, timeSec, hasNoise3D, bn.g, inwardLeg,
                    diskMain, diskEmit, diskTrans, frontDiskTrans
                );

                pPrev = pCur;
                if (u <= uEscape && du < 0.0) {
                    ended = true;
                    break;
                }
                if (phi > ST_TAU * 2.0) {
                    captured = true;
                    ended = true;
                    break;
                }
            }

            if (!ended && u > 1.0 / (rs * 2.2) && du > 0.0) {
                captured = true;
            }
            if (!captured) {
                vec3 escP = stBinetPos(orb, max(u, 1.0e-5), phi);
                vec3 rawExit = stBinetDir(orb, max(u, 1.0e-5), du, phi);
                exitDir = stFiniteSegmentDeflect(escP, rawExit, rs, 1.0e4, max(length(escP), lensR), true);
            }
        }
    }

    // 1. 透镜深空星图背景（黑洞视界绝对纯黑，边缘亚像素 AA）
    vec3 bgCol = vec3(0.0);
    vec3 bgEmit = vec3(0.0);
    float bcShadow = 2.59807621 * rs;
    if (!captured) {
        float lensStretch = 1.0 + totalPhiTurned * 0.55;
        vec3 spEmit = vec3(0.0);
        vec3 spCol = evalPodSpaceBackdrop(exitDir, timeSec, clamp(angFoot * lensStretch, angFoot, 0.09), hasNoise3D, spEmit);
        float aaW = max(1.25 * dbPixel, 0.018 * rs);
        float edgeAA = enteredLens ? (1.0 - smoothstep(bcShadow - 0.15 * aaW, bcShadow + aaW, impactB)) : 0.0;
        float vis = (1.0 - edgeAA * 0.96) * (0.10 + 0.90 * diskTrans);
        bgCol = spCol * vis;
        bgEmit = spEmit * vis;
    }

    // 2. 真实前景盘遮挡的纤细光子环（frontDiskTrans³ 保证赤道黑洞视界绒黑利落，仅在净空弧段泛出蓝宝石锐边！）
    vec3 photonEmit = vec3(0.0);
    if (enteredLens) {
        float dwellGate = smoothstep(2.30 * rs, 1.56 * rs, minRadiusVisited) + smoothstep(1.40, 2.60, totalPhiTurned) * 0.62;
        vec3 toCenter = -relCam;
        vec3 rOffset = rd * dot(toCenter, rd) - toCenter;
        vec3 sideVec = normalize(cross(ringNormal, normalize(toCenter + vec3(1.0e-4))));
        float asymSign = dot(normalize(rOffset + vec3(1.0e-4)), sideVec);
        float dopplerAsym = mix(0.54, 1.85, stSaturate(0.5 + 0.5 * asymSign));
        float prOcc = frontDiskTrans * frontDiskTrans * frontDiskTrans;
        float prGlow = stPhotonRingFluxConserved(impactB, dbPixel, rs, dwellGate, dopplerAsym) * prOcc;
        if (prGlow > 0.002) {
            float prSurge = (1.0 + clamp(PodFx.x, 0.0, 1.5) * 0.68 + stSaturate(PodFx.w) * 1.15 + tidalPulse * 1.45)
                          * mix(1.0, 0.32, spinFreeze);
            vec3 bbRing = mix(vec3(0.18, 0.88, 1.00), vec3(0.96, 0.99, 1.00), stSaturate(0.5 + 0.5 * asymSign));
            bbRing = mix(bbRing, vec3(1.00, 0.84, 0.42), stSaturate(PodFx.w) * 0.58);
            bbRing = mix(bbRing, vec3(0.72, 0.97, 1.00), stSaturate(PodFx.z + tidalPulse * 0.65) * 0.65);
            photonEmit = bbRing * (prGlow * 0.56 * prSurge);
        }
    }

    // 2.5 Step 8.6：黑洞观测舱专属奇点压境（真空衰变 0.18s 瞬暗针尖奇点）× 熵增表镜凝霜与冰青闪回冲击环
    vec3 podSpecialMain = vec3(0.0);
    vec3 podSpecialEmit = vec3(0.0);
    if (collapsePinch > 0.02) {
        float singPow = smoothstep(0.32, 1.0, collapsePinch);
        float singCore = exp(-(rPod * rPod) / mix(0.024, 0.0028, singPow));
        float singFlare = exp(-abs(p.y) / mix(0.024, 0.009, singPow) - abs(p.x) / mix(0.32, 0.88, singPow));
        float singV = exp(-abs(p.x) / 0.014 - abs(p.y) / 0.22) * 0.45;
        vec3 singCol = vec3(0.96, 0.99, 1.00) * (singCore * 5.2 + singFlare * 2.4 + singV)
                     + vec3(0.18, 0.92, 1.00) * (exp(-rPod * 5.5) * 0.85);
        podSpecialMain += singCol * (singPow * 0.72);
        podSpecialEmit += singCol * (singPow * 1.45);
    }
    if (spinFreeze > 0.02) {
        // 0.00 K 绝对零度蓝宝石表镜边缘霜花脉络（清晰可见黑洞舱结霜，同时保留中心深邃轮廓）
        float rimZone = smoothstep(0.28, 0.88, rPod);
        float fAng = stSafeAtan(p.y, p.x);
        float crystal6 = abs(cos(fAng * 3.0 + rPod * 4.2)) * abs(sin(fAng * 6.0 - rPod * 7.5));
        float frostSpike = stSafePow(crystal6, 2.2) * rimZone;
        float rIce = abs(rPod - 0.76) * 28.0;
        float iceRing = exp(-rIce * rIce) * 0.65;
        vec3 iceC = mix(vec3(0.16, 0.82, 1.00), vec3(0.90, 0.98, 1.00), stSaturate(frostSpike * 1.4 + iceRing));
        podSpecialMain += iceC * ((frostSpike * 0.85 + iceRing * 0.55) * spinFreeze);
        podSpecialEmit += iceC * ((frostSpike * 0.65 + iceRing * 0.75) * spinFreeze);
    }
    if (tidalPulse > 0.02) {
        // 曲率潮汐与熵增碎裂复燃的高能冰青冲击波环
        float waveR = mix(0.22, 0.94, 1.0 - tidalPulse);
        float dw = (rPod - waveR) / 0.055;
        float shockR = exp(-dw * dw) * tidalPulse;
        vec3 shockC = mix(vec3(0.16, 0.94, 1.00), vec3(0.96, 0.99, 1.00), 0.52);
        podSpecialMain += shockC * (shockR * 0.95);
        podSpecialEmit += shockC * (shockR * 2.10);
    }

    // 3. 微型无噪双极喷流
    vec3 jetCol;
    vec3 jetEmit;
    evalPodMiniJet(relCam, rd, ringNormal, ringU, ringV, timeSec, bn.b, captured, occludeHitT, jetCol, jetEmit);

    // 4. 瑞士天文星盘级双反向表圈刻度（72 细刻度 + 12 宫星金主针 + 7 枚星座微星标）
    float podAng = stSafeAtan(p.y, p.x);
    float wLine = max(0.0055, drPix * 1.05);
    float dRingIn = abs(rPod - 0.835);
    float qIn = dRingIn / wLine;
    float lineIn = exp(-(qIn * qIn)) * (0.0055 / wLine);

    float dRingOut = abs(rPod - 0.912);
    float qOut = dRingOut / (wLine * 0.92);
    float rotOut = podAng - timeSec * 0.16;
    float dashOut = 0.28 + 0.72 * smoothstep(-0.12, 0.45, sin(rotOut * 6.0));
    float lineOut = exp(-(qOut * qOut)) * (0.0052 / (wLine * 0.92)) * dashOut;

    float rotIn = podAng + timeSec * 0.22;
    float tick72 = smoothstep(0.88, 0.992, cos(rotIn * 72.0)) * (1.0 - smoothstep(0.018, 0.044, dRingIn));
    float major12 = smoothstep(0.980, 0.999, cos(rotIn * 12.0)) * (1.0 - smoothstep(0.036, 0.072, dRingIn));

    // 7 枚微星座点缀于内外表圈间隙 r = 0.874
    float starDots = 0.0;
    for (int k = 0; k < 7; k++) {
        float sa = float(k) * (ST_TAU / 7.0) + 0.35 + timeSec * 0.09;
        vec2 dp = p - vec2(cos(sa), sin(sa)) * 0.874;
        float distD = length(dp);
        float coreD = exp(-distD * distD * 2200.0);
        float spD = (exp(-abs(dp.x) * 180.0 - abs(dp.y) * 28.0) + exp(-abs(dp.y) * 180.0 - abs(dp.x) * 28.0)) * 0.48 * max(1.0 - distD * 10.0, 0.0);
        starDots += coreD * 1.15 + spD;
    }

    vec3 bezelCyan = vec3(0.14, 0.88, 1.00);
    vec3 bezelGold = vec3(1.00, 0.80, 0.38);
    vec3 bezelWhite = vec3(0.96, 0.99, 1.00);
    float capGlow = stSaturate(PodFx.w);
    float surgeGlow = clamp(PodFx.x, 0.0, 1.5);
    float bezelDim = mix(1.0, 0.42, collapsePinch);
    vec3 bezelRgb = (bezelCyan * (lineIn * (0.72 + tidalPulse * 0.95 + spinFreeze * 0.45) + tick72 * 0.48 + lineOut * 0.58)
                  + bezelGold * (major12 * (1.35 + surgeGlow * 0.55 + gammaOver * 1.35) * (1.0 - spinFreeze * 0.72) + lineOut * 0.14 + lineIn * capGlow * 1.40)
                  + bezelWhite * (starDots * (1.10 + surgeGlow * 0.35 + gammaOver * 0.85) + lineIn * (capGlow * 0.65 + tidalPulse * 0.85))) * bezelDim;

    // 汇总线性 HDR 能量并通过 Troy Sobotka AgX + IEC sRGB 输出（高能量类星体过载自动走 AgX 柔和压肩，绝不爆白！）
    vec3 totalMain = bgCol * mix(1.0, 0.25, collapsePinch) + diskMain + photonEmit * 0.55 + jetCol + bezelRgb * 0.75 + podSpecialMain;
    vec3 totalEmit = bgEmit * mix(1.0, 0.25, collapsePinch) + diskEmit + photonEmit * 0.95 + jetEmit + bezelRgb * 0.92 + podSpecialEmit;

    // 舱室最外缘自然压暗嵌入曲面玻璃槽口
    float rimSeat = 1.0 - smoothstep(0.88, 1.02, rPod) * 0.36;
    float expBoost = 1.08 + surgeGlow * 0.08;
    vec3 tonemapped = stCompositeHdrEnergy(max(stSanitize(totalMain), vec3(0.0)) * rimSeat, max(stSanitize(totalEmit), vec3(0.0)) * rimSeat, expBoost);
    vec3 srgb = stLinearToSrgb(tonemapped);
    fragColor = vec4(stSaturate3(srgb), 1.0);
}
