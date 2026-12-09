// =================================================================================================
// 星穹电影管线 Step 9.6e：
// 泡内「极夜非欧黑曜时空折面深渊」× Shot 4D 宇宙级赤红银河 AdS 大挤压坍缩 × 0.26s 绝对吸光针尖核心库
//   - 彻底废除旧版孤立居中 4D 超立方体线框与稀疏经纬毛线（根除几何屏保感！）；
//   - 改为 3 层宏大 3D 视差非欧黑曜时空断层折面 + 极简深靛量子暗流 + 稀疏 3D 景深冷青余烬微粒：
//     严守 >72% 极夜墨蓝暗部，以巨大冷冽的黑曜折棱衬托前景正在退相干瓦解的气态巨行星与红巨星骸骨！
//   - Shot 4D 硬切宇宙级宏观尺度：斯皮策深绯红/炽赤金银河旋臂 × 切伦科夫冰青相变裂臂暴力向心绞杀 →
//     0.26s 绝对吸光静默针尖 → 无缝炸入 3 拍 12fps 日式冲击帧！
//   - 严守 OpenGL 3.2 Core / GLSL 150、零嵌套 #moj_import、全 textureLod、零保留字。
// =================================================================================================

// ─────────────────────────── 1. 针锋级极暗非欧黑曜时空折面（彻底消灭粗蓝胶带，仅留 1~1.5px 暗黑晶面锐棱！） ───────────────────────────

vec3 stEvalObsidianFacetSlice(vec3 pWorld, float pixScale, float phase, float crunchProg, float layerIdx, sampler3D noise3dTex) {
    // 扩大空间周期尺度，让每个时空折面都巨大如星际巨构切面，绝不切出细碎杂乱线条！
    vec3 q = pWorld * mix(0.14, 0.08, layerIdx * 0.5);

    q.xy = stRot2(0.52 + layerIdx * 0.74 + phase * 0.04) * q.xy;
    q.yz = stRot2(-0.36 - layerIdx * 0.45 - phase * 0.028) * q.yz;

    if (crunchProg > 0.005) {
        float r2 = max(length(q.xz), 0.12);
        float twist = crunchProg * crunchProg * (2.2 + 1.5 / (r2 + 0.45));
        q.xz = stRot2(twist) * q.xz;
        q.xy = stRot2(twist * 0.30) * q.xy;
    }

    // 用 3D 噪声对折面略做有机高维扭曲，打破僵硬 CAD 直线感！
    vec4 nWin = textureLod(noise3dTex, q * 0.48 + vec3(phase * 0.025, -phase * 0.018, layerIdx * 0.37), 0.0);
    vec3 qWarp = q + (nWin.xyz - 0.5) * 0.24;

    vec3 f = abs(fract(qWarp * 0.34 + vec3(0.19, 0.37, 0.53) * (layerIdx + 1.0)) - 0.5);
    float pA = abs(f.x - f.y);
    float pB = abs(f.y - f.z);
    float pC = abs(f.z - f.x);
    float dMin = min(pA, min(pB, pC));

    float planeCut = abs(fract(dot(qWarp * 0.28, vec3(0.618, 0.526, -0.585)) + 0.35) - 0.5);

    // 极克制局域显形窗口（88% 以上保持深邃黑曜，只在局部时空应力焦点微弱反光！）
    float facetWin = smoothstep(0.54, 0.90, nWin.r * 0.60 + nWin.g * 0.40 + 0.18 * crunchProg);

    // 1.0px 刀锋级丝发宽度（比 Round 1B 收窄 8 倍，彻底根除粗蓝胶带！）
    float wEdge = max(pixScale * 0.028, 0.00085);
    float aaFade = exp(-pixScale * 1.15);

    float ridgeMain = exp(-(dMin * dMin) / max(wEdge * wEdge * 1.2, 1.0e-6)) * aaFade;
    float ridgeCut  = exp(-(planeCut * planeCut) / max(wEdge * wEdge * 0.9, 1.0e-6)) * aaFade;
    float seamGlint = exp(-(dMin * dMin) / max(wEdge * wEdge * 0.35, 1.0e-6)) * smoothstep(0.62, 0.94, nWin.b) * aaFade;

    // 微妙的黑曜暗面层次反光（无粗线，靠相邻折面 0.004 级极微亮度差体现巨大黑曜晶体空间感！）
    float stepTone = smoothstep(0.01, 0.14, dMin) * (0.25 + 0.75 * step(pA, pB));
    float facetFill = stepTone * smoothstep(0.42, 0.90, nWin.g) * (1.0 - smoothstep(0.16, 0.44, planeCut)) * aaFade;

    float totalRidge = max(ridgeMain * 0.65, ridgeCut * 0.95) * facetWin;
    return vec3(totalRidge, facetFill * (0.45 + 0.55 * facetWin), seamGlint * facetWin);
}

// ─────────────────────────── 2. 泡内「极夜非欧黑曜时空折面深渊」总合成入口 ───────────────────────────

void evalNewPhysicalLawSpace(
    vec3 relCam,
    vec3 rd,
    float bubbleR,
    float newLawMix,
    float bigCrunchProg,
    float highDimPhase,
    float timeSec,
    float angFoot,
    int envVariant,
    vec3 lensedOuterSky,
    sampler3D noise3dTex,
    out vec3 outLawCol,
    out vec3 outLawEmit
) {
    outLawCol = vec3(0.0);
    outLawEmit = vec3(0.0);

    float camDist = length(relCam);
    bool camInside = (camDist < bubbleR + 0.15);

    float scaleReveal = camInside ? 1.0 : mix(0.32, 1.0, smoothstep(1.45, 4.20, bubbleR));
    float gate = newLawMix * smoothstep(0.40, 1.15, bubbleR) * scaleReveal;
    if (gate <= 0.002) {
        return;
    }

    vec2 outerHit = stIntersectSphere(relCam, rd, vec3(0.0), bubbleR);
    if (outerHit.y <= 0.0) {
        return;
    }

    float tEnter = max(outerHit.x, 0.0);
    float tExit  = outerHit.y;
    float chordSpan = max(tExit - tEnter, 0.05);
    float impactB = length(cross(relCam, rd));
    float rFrac = camInside ? 0.0 : stSaturate(impactB / max(bubbleR, 0.05));

    vec3 deepIndigo = vec3(0.014, 0.115, 0.560);
    vec3 iceCyan    = vec3(0.11,  0.84,  1.00);
    vec3 starSilver = vec3(0.88,  0.96,  1.00);

    // ── Layer A: 3 层真 3D 视差巨型非欧黑曜时空断层折面（大面积深邃留黑 + 冷冽锋棱反光！） ──
    vec3 facetCol = vec3(0.0);
    vec3 facetEmit = vec3(0.0);

    float depths[3];
    depths[0] = camInside ? 3.2 : (tEnter + chordSpan * 0.22);
    depths[1] = camInside ? 6.4 : (tEnter + chordSpan * 0.52);
    depths[2] = camInside ? 10.6 : (tEnter + chordSpan * 0.80);

    float weights[3];
    weights[0] = 0.72;
    weights[1] = 0.46;
    weights[2] = 0.26;

    float wallKeepOut = camInside ? 1.0 : (1.0 - smoothstep(0.86, 0.985, rFrac));
    float crunchBoost = 1.0 + 1.15 * bigCrunchProg;

    for (int i = 0; i < 3; i++) {
        float tSlice = depths[i];
        if (tSlice > tExit - 0.05 && !camInside) {
            continue;
        }
        vec3 pSlice = relCam + rd * tSlice;
        float pixScale = angFoot * tSlice;
        vec3 fm = stEvalObsidianFacetSlice(pSlice, pixScale, highDimPhase, bigCrunchProg, float(i), noise3dTex);

        // 深度雾化（置身泡内时略微提亮 1px 针锋黑曜晶棱与暗面阶梯，呈现宏伟冷酷的高维空间纵深！）
        float insideBoost = camInside ? 2.15 : 1.15;
        float depthAtten = weights[i] * exp(-tSlice * 0.052) * wallKeepOut * crunchBoost * insideBoost;
        vec3 ridgeTint = mix(deepIndigo, iceCyan, 0.38 + 0.46 * (1.0 - float(i) * 0.35) + 0.20 * bigCrunchProg);
        vec3 fillTint  = vec3(0.006, 0.026, 0.088);

        facetCol  += fillTint * (fm.y * depthAtten * 0.92)
                   + ridgeTint * (fm.x * depthAtten * 0.56)
                   + mix(iceCyan, starSilver, 0.72) * (fm.z * depthAtten * 0.82);
        facetEmit += ridgeTint * (fm.x * depthAtten * 0.22)
                   + mix(iceCyan, starSilver, 0.75) * (fm.z * depthAtten * 0.48);
    }

    // ── Layer B: 泡内稀疏 3D 视差冷青量子余烬微尘（增强相机进入泡内后的真实体积纵深感！） ──
    vec3 dustCol = vec3(0.0);
    vec3 dustEmit = vec3(0.0);
    float dustGate = camInside ? 1.0 : (0.55 * wallKeepOut);
    if (dustGate > 0.02) {
        for (int k = 0; k < 2; k++) {
            float tP = (k == 0) ? (camInside ? 3.8 : (tEnter + chordSpan * 0.34))
                                : (camInside ? 7.6 : (tEnter + chordSpan * 0.66));
            if (tP > tExit && !camInside) {
                continue;
            }
            vec3 pWorld = relCam + rd * tP + vec3(0.0, timeSec * (0.14 + 0.06 * float(k)), -timeSec * 0.10);
            float scale = (k == 0) ? 2.4 : 4.2;
            vec3 cell = floor(pWorld * scale);
            vec3 loc  = fract(pWorld * scale) - 0.5;
            vec3 rnd  = stHash33(cell + vec3(19.7 * float(k + 1), 7.3, 41.1));
            if (rnd.x < 0.16) {
                vec3 off = (stHash33(cell * 1.83 + vec3(3.1, 13.7, 29.3)) - 0.5) * 0.58;
                float dDot = length(loc - off);
                float rDot = max(angFoot * tP * scale * 0.95, 0.024);
                float spark = exp(-(dDot * dDot) / max(rDot * rDot * 0.55, 1.0e-5))
                            * smoothstep(0.48, 0.25, max(abs(loc.x - off.x), max(abs(loc.y - off.y), abs(loc.z - off.z))));
                float tw = 0.45 + 0.55 * sin(timeSec * (2.2 + rnd.z * 3.8) + rnd.y * ST_TAU);
                float wD = (k == 0 ? 0.85 : 0.48) * dustGate * tw;
                vec3 pTint = mix(iceCyan, starSilver, smoothstep(0.5, 0.95, rnd.y));
                dustCol  += pTint * (spark * wD * 0.95);
                dustEmit += pTint * (spark * wD * 0.52);
            }
        }
    }

    // ── Layer C: 希格斯真真空底层极暗深渊流体张力（严控低亮深靛，守护深邃黑位！） ──
    float chordNorm = clamp(chordSpan / max(2.0 * bubbleR, 0.2), 0.0, 1.0);
    vec3 midP = normalize(relCam + rd * (0.5 * (tEnter + tExit)) + vec3(1.0e-5));
    float nHiggs = textureLod(noise3dTex, midP * 2.1 + vec3(highDimPhase * 0.07, -timeSec * 0.04, 0.21), 0.0).g;
    float higgsRibbon = smoothstep(0.52, 0.90, nHiggs) * chordNorm * (camInside ? 1.0 : (1.0 - rFrac * 0.58));
    vec3 higgsAbyss = vec3(0.0028, 0.014, 0.048) * (higgsRibbon * (0.55 + 0.85 * bigCrunchProg));

    outLawCol  = (facetCol + dustCol + higgsAbyss) * gate;
    outLawEmit = (facetEmit + dustEmit) * gate;
}

// ─────────────────────────── 3. Shot 4D：宇宙级赤红银河 AdS 大挤压坍缩 × 0.26s 绝对吸光静默针尖 ───────────────────────────

void evalAdSBigCrunchFx(
    vec3 relCam,
    vec3 rd,
    vec3 camRight,
    vec3 camUp,
    vec3 camFwd,
    float angFoot,
    float bubbleR,
    float bigCrunchProg,
    float implosion,
    float timeSec,
    int envVariant,
    vec3 lensedOuterSky,
    sampler3D noise3dTex,
    out vec3 outCol,
    out vec3 outEmit,
    out float outGodRayMask
) {
    outCol = vec3(0.0);
    outEmit = vec3(0.0);
    outGodRayMask = 0.0;

    if (bigCrunchProg <= 0.005 && implosion <= 0.005) {
        return;
    }

    float camDist = max(length(relCam), 0.5);
    vec3 toCenter = -relCam / camDist;
    float cosC = dot(rd, toCenter);
    if (cosC <= 0.08) {
        return;
    }

    vec3 cRight, cUp;
    stSafeOrthoBasis(toCenter, cRight, cUp);
    vec2 pAng = vec2(dot(rd, cRight), dot(rd, cUp)) / max(cosC, 0.12);
    float worldImpact = length(cross(relCam, rd));
    float pixWorld = max(angFoot * camDist, 0.006);
    float azim = stSafeAtan(pAng.y, pAng.x);

    vec3 deepBlue   = vec3(0.025, 0.18, 0.86);
    vec3 iceCyan    = vec3(0.12,  0.88, 1.00);
    vec3 starW      = vec3(0.99,  0.995, 1.00);
    vec3 crimsonHot = (envVariant == 3) ? vec3(0.70, 0.94, 1.00) : vec3(1.42, 0.24, 0.075);
    vec3 emberGold  = (envVariant == 3) ? vec3(0.84, 0.96, 1.00) : vec3(1.52, 0.62, 0.18);

    // ── 1. 高反差斯皮策赤红银河星骸 × 切伦科夫冰青撕裂旋臂（>55% 漆黑裂隙，极强冷暖对杀！） ──
    float vortexGate = smoothstep(0.06, 0.36, bigCrunchProg) * (1.0 - smoothstep(0.55, 0.94, implosion));
    if (vortexGate > 0.003) {
        float safeR = max(worldImpact, 0.12);
        float logR = log(safeR + 0.22);
        float spiralPhi = azim + logR * mix(1.55, 2.75, bigCrunchProg) - timeSec * 1.65;
        float twoArm = 0.5 + 0.5 * cos(spiralPhi * 2.0 + 0.45);
        float armSpine = stSafePow(twoArm, 3.2);

        vec2 sDir = vec2(cos(spiralPhi), sin(spiralPhi));
        float nFluidA = textureLod(noise3dTex, vec3(sDir * 1.45, logR * 0.95 + timeSec * 0.54), 0.0).r;
        float nFluidB = textureLod(noise3dTex, vec3(sDir * 3.15 + vec2(0.37, -0.21), logR * 1.75 + timeSec * 0.82), 0.0).g;
        float nShred  = textureLod(noise3dTex, vec3(sDir * 6.40 - vec2(0.19, 0.43), logR * 2.85 + timeSec * 1.12), 0.0).b;

        float crimsonRibbon = armSpine * smoothstep(0.34, 0.84, nFluidA) * smoothstep(0.30, 0.86, nFluidB * 0.62 + nShred * 0.38);
        float cyanFilament  = stSafePow(0.5 + 0.5 * cos(spiralPhi * 3.0 - 1.1), 5.0) * smoothstep(0.45, 0.90, nFluidB * 0.58 + nShred * 0.42);

        float wallR = max(bubbleR, 0.35);
        float outerInfall = smoothstep(wallR * 0.64, wallR * 1.04, worldImpact)
                          * exp(-max(worldImpact - wallR, 0.0) / max(mix(2.9, 1.12, bigCrunchProg), 0.40));
        float innerDrain  = smoothstep(wallR * 0.18, wallR * 0.56, worldImpact)
                          * (1.0 - smoothstep(wallR * 0.74, wallR * 1.04, worldImpact)) * 0.42;

        // 泡壁极限负压破碎皱缩刃（炽烈赤金×切伦科夫冰青断裂刀锋！）
        float dWall = (worldImpact - wallR) / max(pixWorld * 1.85, wallR * 0.014);
        float brokenArc = smoothstep(0.34, 0.86, nFluidA * 0.50 + nFluidB * 0.32 + nShred * 0.18) * (0.28 + 0.72 * twoArm);
        float wallCrease = exp(-(dWall * dWall)) * brokenArc * (1.0 - smoothstep(0.76, 0.96, bigCrunchProg));

        vec3 redDebris = mix(crimsonHot, emberGold, smoothstep(0.35, 0.88, nShred)) + starW * (0.22 * stSafePow(nShred, 2.2));
        vec3 vortexCol = redDebris * (crimsonRibbon * outerInfall * 1.15 * vortexGate)
                       + mix(deepBlue, iceCyan, 0.76) * ((cyanFilament * (outerInfall * 0.72 + innerDrain) * 0.88) * vortexGate)
                       + mix(mix(iceCyan, emberGold, 0.52 * twoArm), starW, 0.48) * (wallCrease * 1.65 * vortexGate);

        outCol  += vortexCol;
        outEmit += vortexCol * 0.82;
        outGodRayMask = max(outGodRayMask, stSaturate(wallCrease * 0.34 * vortexGate));
    }

    // ── 2. 终末 0.26s 绝对吸光静默针尖奇点（implosion > 0.42） ──
    float impLate = smoothstep(0.42, 0.96, implosion);
    if (impLate > 0.005) {
        float impPow = stSafePow(impLate, 1.20);

        float coreSigma = max(pixWorld * mix(2.6, 1.35, impPow), mix(0.14, 0.028, impPow));
        float rC = worldImpact / coreSigma;
        float pinCore = exp(-(rC * rC) * 1.20);
        float pinAura = exp(-worldImpact / max(mix(0.72, 0.24, impPow), 0.06)) * 0.32;

        // 仅保留 1~2 道非对称垂死赤红余烬尾弧（彻底去除中心周期细圆环/蚊香圈！）
        float tailPhi = azim + log(worldImpact + 0.35) * 1.45 - timeSec * 2.4;
        float tailArm = stSafePow(0.5 + 0.5 * cos(tailPhi * 2.0 + 0.85), 4.2);
        float nTail = textureLod(noise3dTex, vec3(cos(tailPhi) * 1.6, sin(tailPhi) * 1.6, worldImpact * 0.65 + timeSec * 0.55), 0.0).r;
        float suckArc = tailArm * smoothstep(0.46, 0.90, nTail)
                      * exp(-worldImpact / max(mix(1.45, 0.65, impPow), 0.16))
                      * smoothstep(0.18, 0.52, worldImpact);

        vec2 scrRel = vec2(dot(rd, camRight), dot(rd, camUp)) / max(dot(rd, camFwd), 0.12);
        vec2 ctrRel = vec2(dot(toCenter, camRight), dot(toCenter, camUp)) / max(dot(toCenter, camFwd), 0.12);
        vec2 qScr = scrRel - ctrRel;

        float hCore = exp(-abs(qScr.y) / max(angFoot * mix(1.45, 0.96, impPow), 0.0013) - abs(qScr.x) * mix(5.8, 1.85, impPow));
        float hWing = exp(-abs(qScr.y) / max(angFoot * 5.6, 0.0076) - abs(qScr.x) * mix(7.0, 2.55, impPow)) * 0.30;

        vec3 coreCol  = mix(iceCyan, starW, stSaturate(pinCore * 0.88 + 0.12)) * (pinCore * 7.6 * impLate)
                      + mix(deepBlue, iceCyan, 0.64) * (pinAura * impLate)
                      + mix(emberGold, crimsonHot, 0.55) * (suckArc * 1.55 * impLate);
        vec3 flareCol = mix(mix(iceCyan, emberGold, 0.22 * exp(-abs(qScr.x) * 7.5)), starW, stSaturate(hCore * 0.88))
                      * (hCore * 4.5 * impPow)
                      + mix(deepBlue, iceCyan, 0.72) * (hWing * 1.40 * impPow);

        outCol  += coreCol + flareCol;
        outEmit += (coreCol * 0.95 + flareCol * 0.88);
        outGodRayMask = max(outGodRayMask, stSaturate(pinCore * 0.85 + pinAura * 0.42));
    }
}
