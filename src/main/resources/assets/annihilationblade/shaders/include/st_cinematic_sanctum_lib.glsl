// =================================================================================================
// 星穹电影管线 Step 9.6e：
// Act IV 赤红异宇宙 (Universe-β) 真空衰变 × 统一 C∞ 引力透镜 × 日食钻戒破核 × 双态穿壁光速泡壁
//   - 统一引力透镜：4B 成核/破核 → 4C 斜壁压境活吞恒星系 → 相机穿壁退让 → 4D 赤红银河 AdS 涡旋全程平滑连续；
//   - 非光滑有机相变锋面：打破绝对死板圆规轮廓，引入克制低频时空相变张力波纹与迎撞星海/恒星爆燃的赤金×冰青弓形激波；
//   - 双态穿壁光学模型：精确区分相机在泡外 (camDist > bubbleR)、正面撞穿泡壁 (|camDist - bubbleR| < 0.7) 与置身泡内，
//     在穿壁瞬间沿真实 3D 球面法线向全屏扫出一道震撼的切伦科夫冰青×炽白×熔赤金光学相变棱镜幕墙！
//   - 严守 OpenGL 3.2 Core / GLSL 150、零嵌套 #moj_import、全 textureLod、零保留字。
// =================================================================================================

// ─────────────────────────── 1. 高反差相变色散光谱（深蓝 → 切伦科夫冰青 → 炽白 → 熔赤金） ───────────────────────────

vec3 stVacuumSpectralBand(float phase01, int envVariant) {
    float p = stSaturate(phase01);
    vec3 c0 = vec3(0.02, 0.16, 0.84); // 极夜深皇家蓝
    vec3 c1 = vec3(0.12, 0.86, 1.00); // 切伦科夫冰青
    vec3 c2 = vec3(0.99, 0.99, 1.00); // 纯净炽星白
    vec3 c3 = (envVariant == 3) ? vec3(0.72, 0.94, 1.00) : vec3(1.32, 0.42, 0.12); // 赤红星海迎撞熔赤金

    vec3 col = mix(c0, c1, smoothstep(0.0, 0.36, p));
    col = mix(col, c2, smoothstep(0.32, 0.68, p));
    col = mix(col, c3, smoothstep(0.64, 1.00, p));
    return col;
}

// ─────────────────────────── 2. 统一 C∞ 无跳变广义相对论引力透镜（支持相机穿壁平滑退让） ───────────────────────────

void evalVacuumOuterLensing(
    vec3 relCam,
    vec3 rd,
    float bubbleR,
    float nucleationProg,
    float breachPulse,
    float bigCrunchProg,
    float timeSec,
    sampler3D noise3dTex,
    out vec3 outLensedDir,
    out float outLensStretch,
    out float outShellProximity,
    out float outCaWeight,
    out vec3 outTangentAxis
) {
    float camDist = max(length(relCam), 0.35);
    vec3 toCenter = -relCam / camDist;
    float forwardDot = dot(rd, toCenter);
    vec3 closestVec = rd - toCenter * forwardDot;
    float sinTheta = length(closestVec);
    float impactB = camDist * sinTheta;
    outTangentAxis = (sinTheta > 1.0e-5) ? (closestVec / sinTheta) : vec3(1.0, 0.0, 0.0);

    outLensedDir = rd;
    outLensStretch = 1.0;
    outShellProximity = 0.0;
    outCaWeight = 0.0;

    float seedOnlyR = mix(0.0, 0.24, stSafePow(nucleationProg, 1.75)) * (1.0 - smoothstep(0.05, 0.35, bigCrunchProg));
    float frontR = max(seedOnlyR, bubbleR);
    float activeStrength = max(smoothstep(0.02, 0.25, nucleationProg), smoothstep(0.02, 0.25, bubbleR));

    // 当相机被真真空泡正面吞没时，泡外透镜平滑归零，避免进入泡内后背景产生异常畸变！
    float outsideGate = smoothstep(-0.20, 0.65, camDist - frontR);
    if (forwardDot <= 0.05 || frontR <= 0.008 || activeStrength <= 0.002 || outsideGate <= 0.002) {
        return;
    }

    vec3 bitang = normalize(cross(toCenter, outTangentAxis));
    float ratio = impactB / max(frontR, 0.03);
    float dOut = max(ratio - 1.0, 0.0);

    float bubbleBlend = smoothstep(0.24, 0.72, bubbleR);
    float sWide  = mix(3.40, 0.34, bubbleBlend);
    float sMid   = mix(1.15, 0.12, bubbleBlend);
    float sRazor = mix(0.26, 0.028, bubbleBlend);

    float maxRange = mix(18.0, 1.75, bubbleBlend);
    if (dOut >= maxRange) {
        return;
    }

    float wideProx  = exp(-dOut / sWide);
    float midProx   = exp(-dOut / sMid);
    float razorProx = exp(-dOut / sRazor);

    float dNorm = dOut / max(sWide, 0.1);
    vec3 lensCoord = outTangentAxis * 1.40 + bitang * (dNorm * 0.85) - toCenter * (0.35 + dNorm * 0.75);
    float nMicro = textureLod(noise3dTex, lensCoord + vec3(0.08, -timeSec * 0.12, 0.31), 0.0).r * 2.0 - 1.0;

    float nucDrive = (0.38 * nucleationProg + 0.60 * breachPulse) * (1.0 - bubbleBlend);
    float bubDrive = smoothstep(0.05, 0.55, bubbleR) * bubbleBlend;

    float rawDefl = (nucDrive * (0.38 * wideProx + 0.60 * midProx + 0.54 * razorProx)
                   + bubDrive * (0.36 * wideProx + 0.58 * midProx + 0.56 * razorProx)) * outsideGate;

    float maxDefl = mix(0.94 + 0.18 * breachPulse, 1.12, bubbleBlend);
    float smoothDefl = rawDefl / (1.0 + rawDefl / maxDefl);
    float totalDefl = max(smoothDefl + nMicro * 0.013 * midProx * activeStrength * outsideGate, 0.0);

    float cA = cos(totalDefl);
    float sA = sin(totalDefl);
    vec3 rdInPlane = normalize(rd * cA - outTangentAxis * sA);
    float twist = ((0.022 * nucleationProg + 0.048 * breachPulse) * (1.0 - bubbleBlend) * midProx
                 + (0.66 * bigCrunchProg * bigCrunchProg) * (wideProx * 0.72 + midProx * 0.28)) * outsideGate;
    outLensedDir = normalize(rdInPlane + bitang * (twist + nMicro * 0.014 * razorProx * outsideGate));

    outLensStretch = 1.0 + (wideProx * mix(1.1, 1.6, bubbleBlend) + midProx * mix(2.8, 4.4, bubbleBlend) + razorProx * mix(5.2, 8.6, bubbleBlend)) * outsideGate;
    outShellProximity = (razorProx * 0.72 + midProx * 0.28) * activeStrength * outsideGate;
    outCaWeight = clamp((razorProx * 0.90 + midProx * 0.26) * activeStrength * outsideGate, 0.0, 0.94);
}

// ─────────────────────────── 3. 量子隧穿成核奇观（4B 漆黑暗孔 × 破核日食钻戒闪裂） ───────────────────────────

void evalQuantumNucleationFx(
    vec3 relCam,
    vec3 rd,
    vec3 camRight,
    vec3 camUp,
    vec3 camFwd,
    float angFoot,
    float nucleationProg,
    float breachPulse,
    float bubbleR,
    float timeSec,
    int envVariant,
    vec3 lensedOuterSky,
    sampler3D noise3dTex,
    out vec3 outCol,
    out vec3 outEmit,
    out float outCoreDarken
) {
    outCol = vec3(0.0);
    outEmit = vec3(0.0);
    outCoreDarken = 0.0;

    float activeGate = smoothstep(0.05, 0.22, nucleationProg) * (1.0 - smoothstep(0.65, 1.55, bubbleR));
    if (activeGate <= 0.002) {
        return;
    }

    float camDist = max(length(relCam), 1.0);
    vec3 toCenter = -relCam / camDist;
    float cosC = dot(rd, toCenter);
    if (cosC <= 0.12) {
        return;
    }

    vec3 cRight, cUp;
    stSafeOrthoBasis(toCenter, cRight, cUp);
    vec2 pAng = vec2(dot(rd, cRight), dot(rd, cUp)) / max(cosC, 0.15);
    float worldImpact = length(cross(relCam, rd));
    float pixWorld = max(angFoot * camDist, 0.0065);
    float azim = stSafeAtan(pAng.y, pAng.x);

    vec3 deepBlue = vec3(0.02, 0.20, 0.88);
    vec3 iceCyan  = vec3(0.12, 0.88, 1.00);
    vec3 starW    = vec3(0.99, 0.99, 1.00);
    vec3 emberHi  = (envVariant == 3) ? vec3(0.72, 0.94, 1.00) : vec3(1.38, 0.44, 0.14);

    float seedOnlyR = mix(0.0, 0.25, stSafePow(nucleationProg, 1.75));
    float frontR = max(seedOnlyR, bubbleR);
    float preBubbleFade = 1.0 - smoothstep(0.18, 0.45, bubbleR);

    float nSpaA = textureLod(noise3dTex, vec3(pAng * 4.2, timeSec * 0.36), 0.0).r;
    float nSpaB = textureLod(noise3dTex, vec3(pAng * 8.6 + vec2(0.31, -0.19), timeSec * 0.54), 0.0).g;
    float skyLuma = stLuma(lensedOuterSky);
    float skyFeed = smoothstep(0.015, 0.42, skyLuma);

    // 1. 4B 静默蓄势期漆黑暗孔（强引力吞噬赤红星海的黑色量子种子，与血红宇宙形成极致视觉冷热对比！）
    if (seedOnlyR > 0.004 && preBubbleFade > 0.002) {
        float darkSoft = max(pixWorld * 1.15, 0.005);
        float darkEdge = 1.0 - smoothstep(frontR - darkSoft, frontR + darkSoft, worldImpact);
        outCoreDarken = darkEdge * activeGate * preBubbleFade;

        float ringW = max(pixWorld * 1.35, 0.011);
        float dRing = (worldImpact - frontR * 1.02) / ringW;
        float fineRim = exp(-(dRing * dRing));
        float crescent = 0.28 + 0.72 * stSaturate(0.5 + 0.5 * cos(azim - 0.65));
        float rimDrive = (0.28 + 1.15 * skyFeed) * (0.48 + 0.52 * nSpaA) * crescent;
        vec3 rimTint = mix(mix(deepBlue, iceCyan, 0.72), emberHi, skyFeed * 0.36);
        vec3 rCol = mix(rimTint, starW, stSaturate(fineRim * 0.50)) * (fineRim * rimDrive * 1.10 * activeGate * preBubbleFade);

        float microEdge = exp(-max(worldImpact - frontR, 0.0) / max(frontR * 0.28, 0.036)) * (1.0 - darkEdge);
        vec3 hCol = mix(deepBlue, iceCyan, 0.45) * (microEdge * 0.22 * nucleationProg * (0.5 + 0.5 * nSpaB) * activeGate * preBubbleFade);

        outCol += rCol + hCol;
        outEmit += rCol * 0.90;
    }

    // 2. 4B 破核击穿瞬间：绝对清晰的漆黑真真空初核 + 刺目冰青×炽白「日食钻戒」闪裂 + 横贯宽银幕变形蓝青光刃！
    if (breachPulse > 0.01) {
        vec2 scrRel = vec2(dot(rd, camRight), dot(rd, camUp)) / max(dot(rd, camFwd), 0.12);
        vec2 ctrRel = vec2(dot(toCenter, camRight), dot(toCenter, camUp)) / max(dot(toCenter, camFwd), 0.12);
        vec2 qScr = scrRel - ctrRel;

        float angR = frontR / camDist;
        vec2 hotDir = normalize(vec2(0.76, 0.38)); // 朝向右上方红巨星一侧爆裂钻戒！
        vec2 hotScr = hotDir * (angR * 1.06);
        vec2 qHot = qScr - hotScr;
        float hotAlign = stSaturate(0.5 + 0.5 * dot(normalize(pAng + vec2(1.0e-5, 0.0)), hotDir));
        float hotFocus = stSafePow(hotAlign, 3.2);

        float breachW = max(pixWorld * 1.75, frontR * 0.048);
        float dFront = (worldImpact - frontR * 1.02) / breachW;
        float frontFlash = exp(-(dFront * dFront)) * (0.34 + 1.65 * hotFocus + 0.55 * skyFeed) * (0.68 + 0.32 * nSpaB);

        float outerProtect = smoothstep(frontR * 0.85, frontR * 1.04, worldImpact);
        float hotDist = length(qHot) / max(angR * 0.56, 0.016);
        float diamondCore = exp(-(hotDist * hotDist) * 2.4) * (0.78 + 0.22 * nSpaA) * (0.32 + 0.68 * outerProtect);
        float diamondCorona = exp(-hotDist * 2.6) * (0.52 + 0.48 * nSpaB) * outerProtect;

        float taperX = exp(-abs(qHot.x) * mix(7.6, 3.8, breachPulse));
        float ribbonH = max(angFoot * mix(1.05, 2.25, exp(-abs(qHot.x) * 6.5)), 0.0014);
        float anamCore = exp(-abs(qHot.y) / ribbonH) * taperX;
        float anamWing = exp(-abs(qHot.y) / max(angFoot * 5.8, 0.0078)) * exp(-abs(qHot.x) * mix(8.8, 4.6, breachPulse)) * 0.30;

        vec3 ringTint = mix(mix(deepBlue, iceCyan, 0.80), mix(emberHi, starW, 0.62), stSaturate(hotFocus * 0.55));
        vec3 frontCol = mix(ringTint, starW, stSaturate(frontFlash * 0.58)) * (frontFlash * 2.35 * breachPulse);
        vec3 diamCol  = mix(iceCyan, starW, stSaturate(diamondCore * 0.85)) * ((diamondCore * 3.85 + diamondCorona * 1.05) * breachPulse);
        vec3 wingTint = mix(mix(deepBlue, iceCyan, 0.82), starW, exp(-abs(qHot.x) * 8.0));
        vec3 flareCol = mix(wingTint, starW, stSaturate(anamCore * 0.82)) * (anamCore * 2.45 * breachPulse)
                      + mix(deepBlue, iceCyan, 0.72) * (anamWing * 1.10 * breachPulse);

        outCol += frontCol + diamCol + flareCol;
        outEmit += (frontCol * 0.92 + diamCol * 0.96 + flareCol * 0.80);
    }
}

// ─────────────────────────── 4. 双态真真空泡壁（泡外黑曜相变激波巨墙 × 相机正面穿壁光学横扫 × 泡内远壁微光） ───────────────────────────

void evalTrueVacuumBubbleShell(
    vec3 relCam,
    vec3 rd,
    vec2 ndc,
    float bubbleR,
    float expandProg,
    float newLawMix,
    float bigCrunchProg,
    float wallBreachPulse,
    float timeSec,
    float angFoot,
    int envVariant,
    vec3 lensedOuterSky,
    sampler3D noise3dTex,
    out vec3 outInnerCol,
    out vec3 outInnerEmit,
    out vec3 outWallCol,
    out vec3 outWallEmit,
    out float outWallHitT,
    out float outInsideMask,
    out float outGodRayMask
) {
    outInnerCol = vec3(0.0);
    outInnerEmit = vec3(0.0);
    outWallCol = vec3(0.0);
    outWallEmit = vec3(0.0);
    outWallHitT = 1.0e5;
    outInsideMask = 0.0;
    outGodRayMask = 0.0;

    if (bubbleR <= 0.025) {
        return;
    }

    float camDist = max(length(relCam), 0.15);
    float camSigned = camDist - bubbleR; // >0 泡外, ≈0 正在正面撞穿泡壁, <0 已置身真真空泡内部！
    vec3 toC = -relCam / camDist;
    vec3 perp = rd - toC * dot(rd, toC);
    float pLen = length(perp);
    vec3 tang = (pLen > 1.0e-5) ? (perp / pLen) : vec3(1.0, 0.0, 0.0);
    vec3 bitang = normalize(cross(toC, tang));

    vec3 deepBlue = vec3(0.02, 0.16, 0.84);
    vec3 iceCyan  = vec3(0.12, 0.88, 1.00);
    vec3 starW    = vec3(0.99, 0.99, 1.00);
    vec3 emberHot = (envVariant == 3) ? vec3(0.70, 0.94, 1.00) : vec3(1.42, 0.40, 0.10);

    // ── A. 泡内极夜基底（极深邃墨蓝黑曜，85%+ 极夜黑位！） ──
    vec3 voidCore = vec3(0.00025, 0.00080, 0.00260);
    vec3 voidWall = vec3(0.00145, 0.00560, 0.01750);

    // ── B. 相机穿壁高潮态：沿真实斜弧球面高速横扫 2.39:1 全宽银幕的高能相变刀锋光学幕墙！ ──
    float camInsideFrac = smoothstep(0.32, -0.26, camSigned);
    vec3 breachSweepCol = vec3(0.0);
    vec3 breachSweepEmit = vec3(0.0);
    float sweepOverrideMask = 0.0;

    if (abs(camSigned) < 0.95 && bigCrunchProg < 0.05) {
        // 以球面弧线斜劈全屏：由右侧(已吞入泡内)向左侧(最后一线残红星空)呼啸横扫！
        float sweepGate = exp(-(camSigned * camSigned) / (0.44 * 0.44)) * max(smoothstep(0.20, 0.80, expandProg), wallBreachPulse);
        float frontX = clamp(camSigned / 0.55, -1.35, 1.35);
        // 弧形巨浪锋面：带真实曲率弧弯 + 3D 高频电离湍流切丝！
        float arcCoord = ndc.x * 0.92 + ndc.y * 0.24 - ndc.y * ndc.y * 0.28;
        float nSwA = textureLod(noise3dTex, vec3(ndc * 2.4, timeSec * 1.10), 0.0).r;
        float nSwB = textureLod(noise3dTex, vec3(ndc * 6.2 + vec2(0.37, -0.19), timeSec * 1.55), 0.0).g;
        float swWarp = (nSwA - 0.5) * 0.11 + (nSwB - 0.5) * 0.055;
        // dS > 0 位于锋面右侧(已被吞入真真空泡内)，dS < 0 位于锋面左侧(残存最后一线赤红旧宇宙！)
        float dS = (arcCoord - frontX * 0.72) + swWarp;

        float razorSweep = exp(-(dS * dS) / (0.022 * 0.022));
        float subCyan    = exp(-pow((dS - 0.055) / 0.032, 2.0));
        float wideSweep  = exp(-abs(dS) / 0.115);
        float silk = 0.56 + 0.88 * smoothstep(0.22, 0.88, nSwA * 0.56 + nSwB * 0.44);

        // 刀锋级高反差穿壁切刃：左侧残存深邃赤红宇宙 + 熔赤金刃边，中脊刺目星白，右侧迅速坠入极夜黑曜深渊！
        vec3 sTint = mix(emberHot, iceCyan, smoothstep(-0.06, 0.07, dS));
        vec3 coreS = mix(sTint, starW, stSaturate(razorSweep * 0.90));

        breachSweepCol  = (coreS * (razorSweep * 5.60) + sTint * (wideSweep * 0.72) + mix(deepBlue, iceCyan, 0.70) * (subCyan * 1.15)) * silk * sweepGate;
        breachSweepEmit = (coreS * (razorSweep * 4.50) + sTint * (wideSweep * 0.48) + iceCyan * (subCyan * 0.78)) * silk * sweepGate;

        float sweepInside = smoothstep(-0.028, 0.038, dS);
        sweepOverrideMask = sweepGate;
        outInsideMask = mix(outInsideMask, sweepInside, sweepGate);
    }

    // ── C. 相机完全在泡内态 (camSigned <= -0.26)：360° 极夜非欧黑曜深渊 + 遥远泡壁内面微弧 ──
    if (camSigned <= -0.26) {
        outInsideMask = 1.0;
        vec2 inHit = stIntersectSphere(relCam, rd, vec3(0.0), bubbleR);
        float tFar = max(inHit.y, 0.1);
        vec3 pFar = relCam + rd * tFar;
        vec3 nFar = normalize(pFar);
        float muIn = stSaturate(abs(dot(nFar, rd)));

        float nInA = textureLod(noise3dTex, nFar * 3.2 + vec3(timeSec * 0.18, -timeSec * 0.12, 0.17), 0.0).r;
        float rimArc = stSafePow(1.0 - muIn, 7.5) * (0.45 + 0.55 * nInA);
        float backPeek = smoothstep(-0.2, -0.85, dot(rd, toC)) * exp(-abs(camSigned) * 0.55);
        vec3 farInnerGlow = mix(deepBlue, iceCyan, 0.55) * (rimArc * 0.36)
                          + emberHot * (backPeek * 0.12 * (0.4 + 0.6 * nInA));

        outInnerCol = mix(voidCore, voidWall, stSafePow(1.0 - muIn, 4.2)) + farInnerGlow;
        outInnerEmit = mix(deepBlue, iceCyan, 0.65) * (rimArc * 0.18);
        outWallCol = breachSweepCol;
        outWallEmit = breachSweepEmit;
        outWallHitT = 1.0e5;
        return;
    }

    // ── D. 相机在泡外态 (camSigned > -0.26)：极锐非光滑有机黑曜相变巨墙 × 切向弓形电离激波 ──
    float nTension = textureLod(noise3dTex, tang * 2.2 + bitang * 1.4 + vec3(timeSec * 0.24, -timeSec * 0.18, 0.13), 0.0).r * 2.0 - 1.0;
    float organicR = bubbleR * (1.0 + nTension * 0.0075 * smoothstep(0.5, 2.5, bubbleR) * (1.0 - 0.65 * bigCrunchProg));

    vec2 hit = stIntersectSphere(relCam, rd, vec3(0.0), organicR);
    float impactB = length(cross(relCam, rd));
    float pixWorld = max(angFoot * camDist, 0.0065);
    float edgeSoft = max(pixWorld * 1.35, organicR * 0.0020);

    bool facingCenter = dot(rd, toC) > 0.0;
    float sphereMask = facingCenter ? (1.0 - smoothstep(organicR - edgeSoft, organicR + edgeSoft, impactB)) : 0.0;
    float outerWeight = (1.0 - camInsideFrac) * (1.0 - sweepOverrideMask * 0.72);

    vec3 nFront;
    float mu = 0.0;
    if (hit.y > 0.0) {
        float tNear = max(hit.x, 0.0);
        outWallHitT = tNear;
        nFront = normalize(relCam + rd * tNear);
        mu = stSaturate(abs(dot(nFront, -rd)));
    } else {
        nFront = normalize(tang * 0.96 - toC * 0.28);
        mu = 0.0;
    }

    // 真实斯皮策血红星海迎撞能量驱动（大挤压期收窄壁厚并打破对称均匀厚白圈！）
    float outerSkyLuma = stLuma(lensedOuterSky);
    float redHeat = stSaturate((lensedOuterSky.r - lensedOuterSky.b * 0.70) * 1.85);
    float matterBurn = smoothstep(0.015, 0.36, outerSkyLuma + redHeat * 0.28);
    float crunchTrim = 1.0 - 0.52 * bigCrunchProg;
    float matterDrive = (0.32 + 1.80 * matterBurn) * crunchTrim;

    float nWallA = textureLod(noise3dTex, nFront * 3.8 + vec3(timeSec * 0.22, -timeSec * 0.15, 0.27), 0.0).r;
    float nWallB = textureLod(noise3dTex, nFront * 8.2 - vec3(timeSec * 0.18, timeSec * 0.24, 0.43), 0.0).g;
    float microRipple = 0.56 + 0.58 * smoothstep(0.18, 0.86, nWallA * 0.56 + nWallB * 0.44);

    float razorW = max(edgeSoft * 0.95, organicR * mix(0.0032, 0.0018, bigCrunchProg));
    float dEdge = (impactB - organicR) / razorW;
    float razorCore = facingCenter ? exp(-(dEdge * dEdge) * 1.15) : 0.0;

    float subOffset = max(edgeSoft * 2.05, organicR * 0.0062);
    float dSub = (impactB - (organicR - subOffset)) / max(razorW * 1.30, 0.011);
    float subFilm = facingCenter ? exp(-(dSub * dSub)) * sphereMask : 0.0;

    float dOutNorm = max(impactB - organicR, 0.0) / max(organicR * mix(0.038, 0.022, bigCrunchProg), 0.028);
    float outerEnv = facingCenter ? (exp(-(dOutNorm * dOutNorm) * 1.55) * (1.0 - sphereMask)) : 0.0;
    vec3 bowCoordA = tang * 1.25 + bitang * (dOutNorm * 1.45 + timeSec * 0.24) + toC * (dOutNorm * 4.2);
    vec3 bowCoordB = tang * 2.40 - bitang * (dOutNorm * 2.10 - timeSec * 0.18) - toC * (dOutNorm * 5.8);
    float nBowA = textureLod(noise3dTex, bowCoordA, 0.0).r;
    float nBowB = textureLod(noise3dTex, bowCoordB, 0.0).g;
    float bowSilk = 0.46 + 0.64 * smoothstep(0.18, 0.88, nBowA * 0.60 + nBowB * 0.40);

    float dispPhase = stSaturate(0.38 + (impactB - organicR) / max(razorW * 3.8, 0.022) * 0.62 + (nWallA - 0.5) * 0.14);
    vec3 dispCol = stVacuumSpectralBand(dispPhase, envVariant);

    vec3 burnTint = mix(dispCol, mix(emberHot, starW, 0.40), stSaturate(matterBurn * 0.62 + redHeat * 0.34));
    vec3 razorCol = mix(burnTint, starW, stSaturate(razorCore * 0.78 * matterBurn + 0.18))
                  * (razorCore * 2.95 * matterDrive * microRipple);

    vec3 subFilmCol = mix(deepBlue, iceCyan, 0.45 + 0.55 * matterBurn)
                    * (subFilm * (0.18 + 0.62 * matterBurn) * microRipple * crunchTrim);

    vec3 ablateTint = mix(mix(iceCyan, emberHot, 0.74), max(lensedOuterSky * 1.60, emberHot * 0.50) + emberHot * 0.55, 0.76);
    vec3 ablateCol = ablateTint * (outerEnv * (0.12 + 1.32 * matterBurn) * bowSilk * crunchTrim);

    float fresnelRim   = stSafePow(1.0 - mu, 10.5) * sphereMask;
    float fresnelTight = stSafePow(1.0 - mu, 26.0) * sphereMask;
    float silkBand = 0.72 + 0.28 * smoothstep(0.32, 0.94, 0.5 + 0.5 * sin(nFront.y * 20.0 + nFront.x * 11.0 - timeSec * 1.6 + nWallA * 2.5));
    vec3 glassRimCol = mix(deepBlue, iceCyan, 0.26 + 0.62 * matterBurn) * (fresnelRim * (0.10 + 0.38 * matterBurn) * silkBand * crunchTrim)
                     + mix(iceCyan, emberHot, matterBurn * 0.42) * (fresnelTight * (0.20 + 0.62 * matterBurn) * crunchTrim);

    if (sphereMask > 0.002 || camInsideFrac > 0.002 || sweepOverrideMask > 0.002) {
        vec3 abyssGrad = mix(voidCore, voidWall, stSafePow(1.0 - mu, 4.6));
        vec3 decohereMirror = mix(deepBlue, iceCyan, 0.36) * (outerSkyLuma * stSafePow(1.0 - mu, 12.5) * 0.24);
        outInnerCol = abyssGrad + decohereMirror;
        outInnerEmit = vec3(0.0);
    }

    vec3 shellWall  = (razorCol + subFilmCol + ablateCol + glassRimCol) * outerWeight;
    vec3 shellEmit  = (razorCol * 0.92 + subFilmCol * 0.46 + ablateCol * 0.68 + glassRimCol * 0.28) * outerWeight;

    outWallCol  = shellWall + breachSweepCol;
    outWallEmit = shellEmit + breachSweepEmit;
    if (sweepOverrideMask > 0.02) {
        outInsideMask = mix(mix(sphereMask, 1.0, camInsideFrac), outInsideMask, sweepOverrideMask);
    } else {
        outInsideMask = mix(sphereMask, 1.0, camInsideFrac);
    }
    outGodRayMask = 0.0;
}
