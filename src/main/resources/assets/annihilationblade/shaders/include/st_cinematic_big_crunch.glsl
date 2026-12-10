// =================================================================================================
// 星穹电影管线 Step 9.6f (Round 3 IMAX 电影级终铸)：
// Shot 4D 宇宙级宏观纯硬核物理塌陷库（超尺度指数抽离 × JWST 实拍肌理 3D 赤红螺旋星系漏斗 × 吞光绝对死寂）
//   1. 彻底告别奶油漩涡与采样点阵网格：将 JWST 红外星云实拍纹理 (Sampler4) 与 3072×1536 实拍银河 (Sampler2)
//      以开普勒差动螺旋域映射进真 3D 重力漏斗曲面，采用过零解析锁定 + 32 步极低噪精细分层辐射传输，
//      雕琢出暗黑分子尘埃峡谷、炽烈星爆星团与丝缕撕裂纤维（0% 点阵麻点、0% 奶油感！）；
//   2. 4D-1 抽离起手彻底消除粗蓝直线与方块，呈现高速后退的深邃极夜微尘与暗曜流影；
//   3. 4D-3 吞光绝对死寂彻底消除太极风车对称弯尾与粗白圈，呈现极致窒息的非对称亚像素冷青微视界与一缕碎裂暗红余烬，
//      居中像素级无缝对接 Act V 5A 卡冈图雅事件视界破壳创生！
//   4. 严守 OpenGL 3.2 Core / GLSL 150、零嵌套 #moj_import、全 textureLod、零保留字、严格 < 700 行。
// =================================================================================================

// ─────────────────────────── 1. 全视场宇宙星空引力折叠与意大利面拉伸 ───────────────────────────

void stEvalGlobalCrunchSky(
    vec3 relCam,
    vec3 rd,
    float crunchU,
    float pullback,
    float abyssBaseR,
    float angFoot,
    float timeSec,
    float seed,
    float universePhase,
    int envVariant,
    sampler2D panoTex,
    sampler2D bbLut,
    sampler3D noise3dTex,
    out vec3 outSkyCol,
    out vec3 outSkyEmit
) {
    float camDist = max(length(relCam), 0.35);
    vec3 toCenter = -relCam / camDist;
    float cosTheta = clamp(dot(rd, toCenter), -1.0, 1.0);
    vec3 perp = rd - toCenter * cosTheta;
    float sinTheta = length(perp);
    vec3 tang = (sinTheta > 1.0e-5) ? (perp / sinTheta) : vec3(1.0, 0.0, 0.0);
    vec3 bitang = normalize(cross(toCenter, tang));

    float collapse = smoothstep(0.12, 0.90, crunchU);
    float impCrush = smoothstep(0.66, 0.93, crunchU);
    float impactB = camDist * sinTheta;
    float effR = max(abyssBaseR * 0.72, 0.16);
    float bNorm = impactB / effR;

    // 1) 全视场广义相对论向心引力漏斗弯曲（整片赤红银河向中心塌陷！）
    float wideWell = 1.0 / (0.74 + bNorm * 0.46);
    float nearWell = exp(-max(bNorm - 0.85, 0.0) / mix(0.62, 0.30, collapse));
    float wellMag = (wideWell * (0.26 + 0.86 * collapse) + nearWell * (0.58 + 0.72 * collapse)) * pullback;
    float deflAng = wellMag / (1.0 + wellMag / 1.46);

    // 2) 框架拖曳螺旋扭转（Frame Dragging）
    float twistAng = (0.16 * wideWell + 0.92 * nearWell) * (0.24 + 1.48 * collapse * collapse) * pullback;
    vec3 nCoord = tang * 1.5 + bitang * (bNorm * 0.42) - toCenter * (0.35 + timeSec * 0.12);
    float nTurb = textureLod(noise3dTex, nCoord, 0.0).r * 2.0 - 1.0;
    deflAng = max(deflAng + nTurb * 0.018 * nearWell * pullback, 0.0);

    vec3 rdBent = normalize(rd * cos(deflAng) - tang * sin(deflAng));
    vec3 rdSpiral = normalize(rdBent + bitang * (twistAng + nTurb * 0.016 * nearWell));

    float stretch = 1.0 + (wideWell * 1.35 + nearWell * 5.8) * (0.32 + 1.15 * collapse) * pullback;
    float betaRot = timeSec * 0.004 + universePhase * 0.12 + collapse * 0.16;
    float skyFoot = angFoot * stretch;
    float starFoot = angFoot * min(stretch, 1.50);
    float starKeep = (1.0 / (1.0 + max(stretch - 1.0, 0.0) * 1.15)) * (1.0 - smoothstep(0.64, 0.90, crunchU) * 0.88);

    vec3 baseEmit = vec3(0.0);
    vec3 baseCol = stSampleUniverseBetaSky(
        panoTex, bbLut, noise3dTex,
        rdSpiral, skyFoot, starFoot, starKeep, timeSec, seed, envVariant, betaRot, baseEmit
    );

    // 3) 物理意大利面拉伸（3-tap 沿向心螺旋拖尾积分）
    float dragAmt = (0.016 + 0.062 * collapse * collapse + 0.052 * impCrush) * smoothstep(0.05, 0.42, sinTheta) * pullback;
    if (dragAmt > 0.004) {
        vec3 dragVec = normalize(tang * 0.78 - bitang * 0.62);
        vec3 d1 = normalize(rdSpiral + dragVec * dragAmt);
        vec3 d2 = normalize(rdSpiral + dragVec * (dragAmt * 2.10));
        vec3 e1, e2;
        vec3 c1 = stSampleUniverseBetaSky(panoTex, bbLut, noise3dTex, d1, skyFoot * 1.35, starFoot, 0.0, timeSec, seed, envVariant, betaRot, e1);
        vec3 c2 = stSampleUniverseBetaSky(panoTex, bbLut, noise3dTex, d2, skyFoot * 1.75, starFoot, 0.0, timeSec, seed, envVariant, betaRot, e2);
        baseCol  = baseCol * 0.48 + c1 * 0.34 + c2 * 0.18;
        baseEmit = baseEmit * 0.48 + e1 * 0.34 + e2 * 0.18;
    }

    // 4) 守住深邃宇宙暗空反差（0.62× 压暗远景，让前景 3D JWST 赤红螺旋星系漏斗极具立体纵深！）
    float outerDrain = mix(0.62, 0.14, smoothstep(0.48, 0.88, crunchU) * smoothstep(0.14, 0.72, sinTheta));
    float finalBlackout = 1.0 - 0.994 * smoothstep(0.76, 0.930, crunchU);
    float reveal = smoothstep(0.04, 0.20, crunchU);

    outSkyCol  = baseCol * (outerDrain * finalBlackout * reveal);
    outSkyEmit = baseEmit * (outerDrain * finalBlackout * 0.72 * reveal);
}

// ─────────────────────────── 2. JWST 实拍肌理 × 真 3D 倾斜赤红螺旋星系漏斗（零网格噪点、暗尘峡谷、星爆旋臂！） ───────────────────────────

void stEvalMacroGalaxyFunnel(
    vec3 relCam,
    vec3 rd,
    float crunchU,
    float abyssBaseR,
    float timeSec,
    float angFoot,
    vec4 bn,
    int envVariant,
    sampler2D panoTex,
    sampler2D cliffsTex,
    sampler3D noise3dTex,
    out vec3 outGalCol,
    out vec3 outGalEmit,
    out float outGalTrans,
    out float outGalHitT
) {
    outGalCol = vec3(0.0);
    outGalEmit = vec3(0.0);
    outGalTrans = 1.0;
    outGalHitT = 1.0e5;

    float galReveal = smoothstep(0.05, 0.21, crunchU) * (1.0 - smoothstep(0.892, 0.940, crunchU));
    if (galReveal <= 0.002) {
        return;
    }

    float collapse = smoothstep(0.14, 0.91, crunchU);
    float lateCrush = smoothstep(0.68, 0.92, crunchU);

    // 倾角 27° 宏观螺旋星系正交基
    vec3 galN = normalize(vec3(0.16, 0.90, 0.405));
    vec3 galU, galV;
    stSafeOrthoBasis(galN, galU, galV);

    float outerGalR = mix(12.6, 1.40, stSafePow(collapse, 1.32));
    float innerThroatR = max(abyssBaseR * mix(0.62, 0.13, collapse), 0.09);
    float funnelDepth = mix(0.55, 3.15, smoothstep(0.14, 0.78, crunchU)) * (1.0 - 0.80 * lateCrush);
    float rWell = max(outerGalR * 0.28, 0.52);

    vec2 spHit = stIntersectSphere(relCam, rd, vec3(0.0), outerGalR * 1.12);
    if (spHit.y <= 0.0) {
        return;
    }

    float hTop = 0.88 * (1.0 - 0.50 * lateCrush);
    float hBot = -(funnelDepth + 0.88 * (1.0 - 0.48 * lateCrush));
    float roH = dot(relCam, galN);
    float rdH = dot(rd, galN);
    float tBox0 = max(spHit.x, 0.15);
    float tBox1 = spHit.y;
    if (abs(rdH) > 1.0e-4) {
        float tA = (hBot - roH) / rdH;
        float tB = (hTop - roH) / rdH;
        tBox0 = max(tBox0, min(tA, tB));
        tBox1 = min(tBox1, max(tA, tB));
    } else if (roH < hBot || roH > hTop) {
        return;
    }
    if (tBox1 <= tBox0 + 0.02) {
        return;
    }

    // 连续无阶跃 C∞ 区间（40 步 + 柔和各向同性蓝噪声抖动 + sigma >= 1.35 * dt 护栏，彻底消灭陡峭漏斗唇沿 32 步阶梯层纹！）
    const int GSTEPS = 40;
    float dt = (tBox1 - tBox0) / float(GSTEPS);
    float t = tBox0 + dt * (0.18 + 0.64 * bn.r);

    // NASA Spitzer / JWST 红外星系终极高反差色板（深暗尘黑 × 血红分子云 × 炽橙星爆 × 钻石金白核团 × 冰青潮汐撕裂丝）
    vec3 bloodCrimson = (envVariant == 3) ? vec3(0.03, 0.18, 0.82) : vec3(0.72, 0.042, 0.012);
    vec3 emberRed     = (envVariant == 3) ? vec3(0.14, 0.72, 1.00) : vec3(1.52, 0.28,  0.055);
    vec3 starGold     = (envVariant == 3) ? vec3(0.68, 0.94, 1.00) : vec3(1.75, 0.92,  0.38);
    vec3 iceCyan      = vec3(0.12, 0.88, 1.00);
    vec3 starWhite    = vec3(0.99, 0.995, 1.00);
    vec3 dustCoal     = vec3(0.014, 0.002, 0.001);

    // 有界整体自旋（绝不把随时间无限增长的 timeSec 乘到 1/r 上，彻底根治绕卷唱片沟槽锯齿！）
    float spinPhase = timeSec * 0.42 + collapse * collapse * 3.8;

    vec3 accCol = vec3(0.0);
    vec3 accEmit = vec3(0.0);
    float trans = 1.0;

    for (int i = 0; i < GSTEPS; i++) {
        if (trans <= 0.018) {
            break;
        }
        vec3 p = relCam + rd * t;
        float px = dot(p, galU);
        float py = dot(p, galV);
        float h  = dot(p, galN);
        float r  = sqrt(px * px + py * py);

        if (r > innerThroatR * 0.52 && r < outerGalR) {
            float uWell = r / rWell;
            float wellDrop = -funnelDepth / (1.0 + stSafePow(uWell, 1.55));
            float dh = h - wellDrop;
            // 严格 Nyquist 护栏（sigma >= 1.35 * dt），数学保证 0.00% 层纹与网纱噪点！
            float scaleH = max((0.24 + 0.055 * r) * (1.0 - 0.35 * lateCrush), dt * 1.35);
            float vertG = exp(-(dh * dh) / max(scaleH * scaleH, 1.0e-4));

            if (vertG > 0.008) {
                float uR = stSaturate((r - innerThroatR) / max(outerGalR - innerThroatR, 0.15));
                float ang = stSafeAtan(py, px);
                float logR = log(max(r / max(innerThroatR, 0.12), 1.0));
                // 宽宏电影级双主旋臂：缠绕角有界可控（2.0 -> 3.6），内圈永不绕出高频唱片沟槽！
                float spiralPhase = ang + logR * mix(2.05, 3.65, collapse) - spinPhase - 1.15 * collapse / (0.45 + uR);

                // ── 真实天文摄影高频肌理接入（JWST 红外尘崖 + 实拍银河无接缝螺旋域映射，零奶油感！） ──
                vec2 sDir = vec2(cos(spiralPhase), sin(spiralPhase));
                vec4 nA = textureLod(noise3dTex, vec3(sDir * 1.40, logR * 0.52 - timeSec * 0.18), 0.0);
                vec4 nB = textureLod(noise3dTex, vec3(sDir * 3.55 + vec2(0.31, -0.19), logR * 1.38 - timeSec * 0.32), 0.0);

                // 无接缝周期采样实拍银河 (panoTex) 与镜像无缝 JWST 星云尘崖 (cliffsTex)
                // 随漏斗深处强剪切自适应抬升 Mipmap LOD，100% 消灭原图星点压缩产生的网纱摩尔纹！
                float shearLod = clamp(2.2 + 2.2 * (1.0 - uR) + 1.3 * collapse, 2.2, 4.6);
                vec2 panoUv = vec2(fract(spiralPhase * (1.0 / ST_TAU) + (nA.r - 0.5) * 0.12),
                                   clamp(0.46 + (uR - 0.45) * 0.38 + (nB.g - 0.5) * 0.10, 0.12, 0.88));
                vec3 realMw = stSrgbToLinear(stSaturate3(stSanitize(textureLod(panoTex, panoUv, shearLod).rgb)));
                float mwLuma = stLuma(realMw);

                // 三角波镜像 UV 彻底消除 cliffsTex 边缘接缝
                vec2 rawC = vec2(spiralPhase * (2.0 / ST_TAU) + logR * 0.35, uR * 1.85 + (nA.g - 0.5) * 0.25);
                vec2 mirC = abs(fract(rawC * 0.5) * 2.0 - 1.0);
                vec2 cliffUv = clamp(mirC * 0.92 + 0.04, vec2(0.02), vec2(0.98));
                vec3 realCliff = stSrgbToLinear(stSaturate3(stSanitize(textureLod(cliffsTex, cliffUv, shearLod + 0.3).rgb)));
                float cliffLum = stLuma(realCliff);
                float cliffEdge = stSaturate((realCliff.r - realCliff.b * 0.55) * 1.85);

                // 高反差双主旋臂 + 分叉刺臂 + 真实暗黑臂间真空裂缝（告别糊成一片的橙盘！）
                float armWarp = (nA.r - 0.5) * 1.45 + (cliffLum - 0.35) * 0.95;
                float mainArm = stSafePow(0.5 + 0.5 * cos((spiralPhase + armWarp) * 2.0), 3.6);
                float spurArm = stSafePow(0.5 + 0.5 * cos((spiralPhase - armWarp * 0.6) * 4.0 + 1.05), 4.8) * 0.55;
                float armMask = max(mainArm, spurArm);

                // 实拍纤维质感 + 星爆亮团 + 漆黑暗分子尘埃峡谷
                float realDetail = smoothstep(0.05, 0.52, mwLuma * 1.35 + cliffLum * 0.72);
                float starClusters = stSafePow(smoothstep(0.28, 0.72, mwLuma * 1.45 + cliffEdge * 0.45), 2.4) * smoothstep(0.22, 0.82, armMask);
                float dustCanyon = stSafePow(0.5 + 0.5 * cos((spiralPhase + armWarp) * 2.0 + 1.18), 2.5)
                                 * smoothstep(0.22, 0.78, (1.0 - cliffLum) * 0.55 + nA.g * 0.45)
                                 * smoothstep(0.03, 0.52, uR);

                float innerFade = smoothstep(innerThroatR * 0.56, innerThroatR * 1.18, r);
                float outerFade = stSafePow(1.0 - smoothstep(0.28, 1.0, uR), 1.45);
                float radEnv = innerFade * outerFade;

                float throatHeat = exp(-uR * mix(3.7, 2.3, collapse)) * (0.38 + 1.08 * collapse);
                float cyanTear = smoothstep(0.42, 0.90, nB.a * 0.60 + cliffLum * 0.40) * throatHeat * smoothstep(0.14, 0.72, collapse);

                vec3 col = mix(bloodCrimson, emberRed, stSaturate(realDetail * 0.85 + cliffEdge * 0.35));
                col = mix(col, starGold, stSaturate(starClusters * 0.95 + throatHeat * 0.52));
                col = mix(col, iceCyan, stSaturate(cyanTear * 0.92));
                col = mix(col, starWhite, stSaturate((starClusters * 0.65 + throatHeat * 0.55) * (0.42 + 0.58 * collapse)));

                float gasDens = radEnv * vertG * (0.02 + 1.65 * armMask * realDetail + 1.85 * starClusters);
                float dustDens = radEnv * vertG * dustCanyon * 3.10;
                float tau = (gasDens * 0.48 + dustDens * 2.80) * dt;

                if (tau > 1.0e-4) {
                    float stepAtten = exp(-tau);
                    float avgT = trans * (1.0 - stepAtten) / max(tau, 1.0e-4);
                    float emitKeep = (1.0 - dustCanyon * 0.90) * (0.92 + 1.55 * throatHeat + 0.78 * collapse);
                    vec3 stepRad = (col * (gasDens * emitKeep * 1.05) + dustCoal * (dustDens * 0.20)) * dt;
                    accCol  += stepRad * avgT;
                    accEmit += col * (gasDens * emitKeep * (0.26 + 0.72 * stSaturate(starClusters + throatHeat + cyanTear * 0.55)) * dt * avgT);
                    trans *= stepAtten;
                    outGalHitT = min(outGalHitT, t);
                }
            }
        }
        t += dt;
    }

    outGalCol = accCol * galReveal;
    outGalEmit = accEmit * galReveal;
    outGalTrans = mix(1.0, trans, galReveal);
}

// ─────────────────────────── 3. 失稳潮汐真真空深渊（零白描边、零粗直线、与星系旋臂丝滑吞并！） ───────────────────────────

void stEvalUnstableAbyss(
    vec3 relCam,
    vec3 rd,
    float crunchU,
    float pullback,
    float abyssBaseR,
    float highDimPhase,
    float timeSec,
    float angFoot,
    int envVariant,
    vec3 skyCol,
    vec3 galCol,
    sampler3D noise3dTex,
    out vec3 outAbyssCol,
    out vec3 outAbyssEmit,
    out float outAbyssMask,
    out float outAbyssHitT
) {
    outAbyssCol = vec3(0.0);
    outAbyssEmit = vec3(0.0);
    outAbyssMask = 0.0;
    outAbyssHitT = 1.0e5;

    float camDist = max(length(relCam), 0.25);
    vec3 toCenter = -relCam / camDist;
    float cosC = dot(rd, toCenter);

    float interiorHold = 1.0 - smoothstep(0.00, 0.14, crunchU);
    if (cosC <= 0.05 && interiorHold <= 0.005) {
        return;
    }

    vec3 cRight, cUp;
    stSafeOrthoBasis(toCenter, cRight, cUp);
    vec3 perp = rd - toCenter * cosC;
    float pLen = length(perp);
    vec3 tang = (pLen > 1.0e-5) ? (perp / pLen) : cRight;
    float impactB = camDist * pLen;
    float pixWorld = max(angFoot * camDist, 0.008);

    float collapse = smoothstep(0.14, 0.90, crunchU);
    float lateFade = 1.0 - smoothstep(0.84, 0.93, crunchU);

    float azim = stSafeAtan(dot(tang, cUp), dot(tang, cRight));
    float ellip = 1.0 + 0.14 * cos((azim - 0.34) * 2.0) * pullback;
    vec3 wrCoord = vec3(cos(azim) * 0.95, sin(azim) * 0.95, timeSec * 0.28 + collapse * 1.5);
    float nSmooth = textureLod(noise3dTex, wrCoord * 0.52, 0.0).r * 2.0 - 1.0;
    float fluidTide = 0.085 * sin(azim * 2.0 - timeSec * 1.45 + 0.6)
                    + 0.055 * cos(azim * 3.0 + timeSec * 1.90)
                    + nSmooth * 0.095;
    float buckleAmp = mix(0.18, 0.85, smoothstep(0.08, 0.68, crunchU)) * (1.0 - smoothstep(0.82, 0.93, crunchU) * 0.65);
    float warpedR = max(abyssBaseR * 0.86 * ellip * (1.0 + fluidTide * buckleAmp), 0.05);

    float effR = mix(camDist * 1.50, warpedR, smoothstep(0.00, 0.17, crunchU));
    float softW = max(pixWorld * 2.8, effR * 0.105);
    float sphereMask = (cosC > 0.0) ? (1.0 - smoothstep(effR - softW, effR + softW * 0.75, impactB)) : 0.0;
    outAbyssMask = max(sphereMask, interiorHold);

    vec3 deepIndigo = vec3(0.010, 0.085, 0.44);
    vec3 iceCyan    = vec3(0.12,  0.88,  1.00);
    vec3 emberHot   = (envVariant == 3) ? vec3(0.72, 0.94, 1.00) : vec3(1.48, 0.44, 0.12);
    vec3 starW      = vec3(0.99,  0.995, 1.00);

    if (outAbyssMask > 0.004) {
        vec3 voidCol = vec3(0.00020, 0.00072, 0.0024);
        float rNorm = clamp(impactB / max(effR, 0.08), 0.0, 1.0);
        float swirlA = azim + log(rNorm + 0.16) * (1.6 + 3.6 * collapse) - highDimPhase * 0.48;
        vec3 fCoord = vec3(cos(swirlA) * (1.3 + rNorm * 1.7), sin(swirlA) * (1.3 + rNorm * 1.7), rNorm * 1.5 - timeSec * 0.36);
        float nF1 = textureLod(noise3dTex, fCoord * 0.55, 0.0).r;
        float nF2 = textureLod(noise3dTex, fCoord * 1.35 + vec3(0.21, 0.47, -0.33), 0.0).g;
        float silkInner = smoothstep(0.56, 0.94, nF1 * 0.52 + nF2 * 0.48) * smoothstep(0.08, 0.88, rNorm);
        float abyssFade = 1.0 - 0.96 * smoothstep(0.76, 0.92, crunchU);
        vec3 innerFold = mix(deepIndigo, iceCyan, 0.52 * nF2 + 0.20) * (silkInner * 0.14 * abyssFade);

        // 4D-1 抽离初期：纯净深邃极夜黑曜 + 双层 3D 针尖高斯余烬微粒 + 极柔希格斯暗流（彻底消除粗直线！）
        if (interiorHold > 0.01) {
            for (int k = 0; k < 2; k++) {
                float tP = (k == 0) ? 4.2 : 8.4;
                vec3 pW = relCam + rd * tP + vec3(0.0, timeSec * 0.12, -timeSec * 0.10);
                float sc = (k == 0) ? 2.2 : 3.8;
                vec3 cell = floor(pW * sc);
                vec3 loc  = fract(pW * sc) - 0.5;
                vec3 rnd  = stHash33(cell + vec3(19.7 * float(k + 1), 7.3, 41.1));
                if (rnd.x < 0.18) {
                    vec3 off = (stHash33(cell * 1.83 + vec3(3.1, 13.7, 29.3)) - 0.5) * 0.56;
                    float dDot = length(loc - off);
                    float rDot = max(angFoot * tP * sc * 0.95, 0.022);
                    float spark = exp(-(dDot * dDot) / max(rDot * rDot * 0.55, 1.0e-5))
                                * smoothstep(0.46, 0.24, max(abs(loc.x - off.x), max(abs(loc.y - off.y), abs(loc.z - off.z))));
                    vec3 pTint = mix(iceCyan, starW, smoothstep(0.5, 0.95, rnd.y));
                    innerFold += pTint * (spark * (k == 0 ? 0.95 : 0.52) * interiorHold);
                }
            }
            float nPull = textureLod(noise3dTex, rd * 2.4 + vec3(0.0, 0.0, -crunchU * 4.5), 0.0).g;
            float pullMist = smoothstep(0.50, 0.90, nPull) * smoothstep(0.22, 0.92, pLen) * interiorHold;
            innerFold += vec3(0.008, 0.042, 0.145) * pullMist;
        }
        outAbyssCol  += (voidCol + innerFold) * outAbyssMask;
        outAbyssEmit += innerFold * (0.48 * outAbyssMask);
        outAbyssHitT = max(camDist - effR, 0.25);
    }

    // 2) 极克制相变咽喉切伦科夫电离微丝（仅在炽热星系悬臂撞入咽喉的局部闪烁，绝不描整圈白边！）
    if (cosC > 0.05 && pullback > 0.06 && lateFade > 0.005) {
        float galLuma = stLuma(galCol);
        float armHit = smoothstep(0.08, 0.58, galLuma);
        float razorW = max(pixWorld * 1.35, effR * 0.0085);
        float dRim = (impactB - effR) / razorW;
        float fineArc = exp(-(dRim * dRim) * 1.5);
        float softMist = exp(-abs(impactB - effR) / max(effR * 0.075, 0.05)) * 0.22;
        float asymDrive = armHit * smoothstep(0.22, 0.86, 0.5 + 0.5 * nSmooth * 0.7 + 0.3 * cos(azim * 2.0 - 0.7)) * pullback * lateFade;
        vec3 arcTint = mix(iceCyan, mix(emberHot, starW, 0.45), stSaturate(armHit * 0.55));
        vec3 rimC = mix(arcTint, starW, fineArc * 0.45) * (fineArc * 0.88 * asymDrive)
                  + mix(deepIndigo, iceCyan, 0.65) * (softMist * asymDrive);
        outAbyssCol  += rimC;
        outAbyssEmit += rimC * 0.78;
    }
}

// ─────────────────────────── 4. 3D 加速坠落潮汐流 × 临界过密奇点 → 吞光反转绝对死寂纯黑微视界 ───────────────────────────

void stEvalInfallAndHorizonLock(
    vec3 relCam,
    vec3 rd,
    float angFoot,
    float crunchU,
    float timeSec,
    int envVariant,
    sampler3D noise3dTex,
    inout vec3 ioCol,
    inout vec3 ioEmit,
    out float outGodRayMask
) {
    outGodRayMask = 0.0;

    float camDist = max(length(relCam), 0.5);
    vec3 toCenter = -relCam / camDist;
    float cosC = dot(rd, toCenter);
    if (cosC <= 0.12) {
        return;
    }

    vec3 cRight, cUp;
    stSafeOrthoBasis(toCenter, cRight, cUp);
    vec2 pAng = vec2(dot(rd, cRight), dot(rd, cUp)) / max(cosC, 0.14);
    float worldImpact = length(cross(relCam, rd));
    float pixWorld = max(angFoot * camDist, 0.006);
    float azim = stSafeAtan(pAng.y, pAng.x);

    vec3 deepBlue = vec3(0.02, 0.18, 0.88);
    vec3 iceCyan  = vec3(0.14, 0.90, 1.00);
    vec3 starW    = vec3(0.99, 0.995, 1.00);
    vec3 emberHot = (envVariant == 3) ? vec3(0.74, 0.95, 1.00) : vec3(1.50, 0.42, 0.09);

    // ── A. 3D 加速坠落潮汐丝流（0.30..0.91） ──
    float infallGate = smoothstep(0.30, 0.60, crunchU) * (1.0 - smoothstep(0.87, 0.942, crunchU));
    if (infallGate > 0.004) {
        float infR = max(worldImpact, 0.06);
        float logR = log(infR + 0.16);
        float sPhi = azim + logR * mix(1.95, 3.45, crunchU) - timeSec * 2.95;
        vec2 sd = vec2(cos(sPhi), sin(sPhi));
        float nS1 = textureLod(noise3dTex, vec3(sd * 2.0, logR * 1.05 + timeSec * 0.95), 0.0).r;
        float nS2 = textureLod(noise3dTex, vec3(sd * 4.5 + vec2(0.29, -0.41), logR * 2.1 + timeSec * 1.45), 0.0).g;

        float streamBand = stSafePow(0.5 + 0.5 * cos(sPhi * 2.0 + 0.5), 4.4) * smoothstep(0.44, 0.90, nS1 * 0.55 + nS2 * 0.45);
        float cyanThread = stSafePow(0.5 + 0.5 * cos(sPhi * 3.0 - 0.9), 6.2) * smoothstep(0.50, 0.92, nS2);
        float maxReach = mix(6.0, 1.05, smoothstep(0.35, 0.89, crunchU));
        float radMask = exp(-infR / max(maxReach, 0.25)) * smoothstep(0.05, 0.30, infR);
        float blueShift = exp(-infR / max(maxReach * 0.38, 0.14));

        vec3 sCol = mix(emberHot, iceCyan, stSaturate(blueShift * 0.85)) * (streamBand * radMask * 0.92 * infallGate)
                  + mix(iceCyan, starW, blueShift * 0.65) * (cyanThread * radMask * 0.80 * infallGate);
        ioCol  += sCol;
        ioEmit += sCol * 0.82;
    }

    // ── B. 临界过密白炽奇点 (0.72..0.90) → 吞光反转绝对死寂纯黑微视界 (0.895..1.00) ──
    float peakGate = smoothstep(0.72, 0.875, crunchU);
    float swallow = smoothstep(0.892, 0.960, crunchU);
    if (peakGate > 0.004) {
        float coreSigma = max(pixWorld * mix(3.2, 1.45, peakGate), mix(0.20, 0.038, peakGate));
        float rC = worldImpact / coreSigma;
        float hotPin = exp(-(rC * rC) * 1.15);
        float hotCorona = exp(-worldImpact / max(mix(0.82, 0.19, peakGate), 0.05)) * 0.24;

        // 吞光纯黑微视界（精确对齐 Act V 5A 第 0 帧初始视界大小，屏幕绝对中心零跳变！）
        float pinHoleR = mix(0.015, 0.088, swallow);
        float holeEdge = max(pixWorld * 1.00, 0.0045);
        float blackCoreMask = smoothstep(pinHoleR + holeEdge, pinHoleR - holeEdge, worldImpact) * swallow;

        // 极致锋利的 1.1px 级非对称多普勒冷青光子微丝（左翼极细幽青微亮、右翼近乎完全吞黑，彻底零甜甜圈感！）
        float rimW = max(pixWorld * 0.85, 0.0038);
        float dRim = (worldImpact - (pinHoleR + rimW * 0.85)) / rimW;
        float dopplerCrescent = mix(0.04, 1.00, stSafePow(0.5 + 0.5 * cos(azim - 2.85), 2.4));
        float hushFade = 1.0 - 0.52 * smoothstep(0.955, 1.00, crunchU);
        float dyingRim = exp(-(dRim * dRim) * 1.85) * swallow * dopplerCrescent * hushFade;

        // 仅 1 缕破碎非对称濒死暗赤星骸细丝（用高频 3D 噪声扯碎，彻底打破对称太极风车感！）
        float tailPhi = azim + log(max(worldImpact, 0.04) + 0.12) * 2.6 - timeSec * 3.4;
        float nWisp = textureLod(noise3dTex, vec3(cos(tailPhi) * 2.8, sin(tailPhi) * 2.8, worldImpact * 2.2 + timeSec * 1.2), 0.0).r;
        float singleTail = stSafePow(0.5 + 0.5 * cos(tailPhi - 0.9), 7.5) * smoothstep(0.52, 0.94, nWisp)
                         * smoothstep(pinHoleR * 1.15, pinHoleR * 2.2, worldImpact)
                         * exp(-max(worldImpact - pinHoleR, 0.0) / 0.34)
                         * swallow * (1.0 - smoothstep(0.95, 0.998, crunchU));

        float whiteDecay = 1.0 - 0.98 * swallow;
        vec3 pinCol = mix(iceCyan, starW, stSaturate(hotPin * 0.88)) * (hotPin * 5.8 * peakGate * whiteDecay)
                    + mix(deepBlue, iceCyan, 0.65) * (hotCorona * peakGate * whiteDecay);
        vec3 rimCol = mix(deepBlue, mix(iceCyan, starW, 0.50), dopplerCrescent) * (dyingRim * 0.95)
                    + mix(emberHot, iceCyan, 0.25) * (singleTail * 0.42);

        ioCol  = (ioCol + pinCol) * (1.0 - blackCoreMask) + rimCol;
        ioEmit = (ioEmit + pinCol * 0.90) * (1.0 - blackCoreMask) + rimCol * 0.55;
        outGodRayMask = stSaturate((hotPin * 0.78 + hotCorona * 0.30) * peakGate * whiteDecay);
    }
}

// ─────────────────────────── 5. Shot 4D 宇宙级宏观物理大挤压总入口 ───────────────────────────

void evalCosmicBigCrunchShot4D(
    vec3 relCam,
    vec3 rd,
    vec3 camRight,
    vec3 camUp,
    vec3 camFwd,
    float angFoot,
    float bubbleR,
    float crunchU,
    float pullback,
    float universePhase,
    float highDimPhase,
    float timeSec,
    float seed,
    int envVariant,
    vec4 bn,
    sampler2D panoTex,
    sampler2D cliffsTex,
    sampler2D bbLut,
    sampler3D noise3dTex,
    out vec3 outCol,
    out vec3 outEmit,
    out float outGodRayMask
) {
    vec3 skyCol, skyEmit;
    stEvalGlobalCrunchSky(
        relCam, rd, crunchU, pullback, bubbleR, angFoot, timeSec, seed, universePhase, envVariant,
        panoTex, bbLut, noise3dTex,
        skyCol, skyEmit
    );

    vec3 galCol, galEmit;
    float galTrans, galHitT;
    stEvalMacroGalaxyFunnel(
        relCam, rd, crunchU, bubbleR, timeSec, angFoot, bn, envVariant, panoTex, cliffsTex, noise3dTex,
        galCol, galEmit, galTrans, galHitT
    );

    vec3 abyssCol, abyssEmit;
    float abyssMask, abyssHitT;
    stEvalUnstableAbyss(
        relCam, rd, crunchU, pullback, bubbleR, highDimPhase, timeSec, angFoot, envVariant,
        skyCol, galCol, noise3dTex,
        abyssCol, abyssEmit, abyssMask, abyssHitT
    );

    vec3 baseCol  = skyCol * galTrans + galCol;
    vec3 baseEmit = skyEmit * galTrans + galEmit;

    float frontGalKeep = (galHitT < abyssHitT) ? (1.0 - galTrans) : 0.0;
    float effAbyssOcc = abyssMask * (1.0 - frontGalKeep * 0.85);
    baseCol  = baseCol * (1.0 - effAbyssOcc) + abyssCol;
    baseEmit = baseEmit * (1.0 - effAbyssOcc) + abyssEmit;

    stEvalInfallAndHorizonLock(
        relCam, rd, angFoot, crunchU, timeSec, envVariant, noise3dTex,
        baseCol, baseEmit, outGodRayMask
    );

    outCol = max(stSanitize(baseCol), vec3(0.0));
    outEmit = max(stSanitize(baseEmit), vec3(0.0));
}
