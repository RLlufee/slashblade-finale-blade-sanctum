// S2 导演过场深空银河、光行差星轨与超光速跃迁库（Step 9.2 自 st_cinematic_s2s3.fsh 拆出）

// ─────────────────────────── 1. 同源纯深空暗尘埃银河 + 倾斜仙女座星系 + 角足迹守恒双层黑体星场 ───────────────────────────

vec3 evalCinematicGalaxy(vec3 dir, vec3 centerDir, vec3 upAxis, float angularRadius, float armTwist, vec3 coreCol, vec3 armCol) {
    vec3 c = normalize(centerDir);
    if (dot(dir, c) < 0.62) {
        return vec3(0.0);
    }
    vec3 gRight;
    vec3 gUp;
    stSafeOrthoBasis(c, gRight, gUp);
    vec3 projU = upAxis - c * dot(upAxis, c);
    if (dot(projU, projU) > 1.0e-5) {
        gUp = normalize(projU);
        gRight = normalize(cross(gUp, c));
    }
    vec2 p = vec2(dot(dir, gRight), dot(dir, gUp)) / max(angularRadius, 1.0e-4);
    p.y *= 2.40;
    float r = length(p);
    if (r > 1.68) {
        return vec3(0.0);
    }
    float ang = stSafeAtan(p.y, p.x);
    float logR = log(max(r, 0.032));
    float spiral = ang * 2.0 + logR * armTwist;
    float armA = stSafePow(0.5 + 0.5 * cos(spiral), 3.4);
    float armB = stSafePow(0.5 + 0.5 * cos(spiral + 2.55 + logR * 1.35), 4.8) * 0.48;
    vec4 gN = texture(Noise3D, vec3(p * 1.42, r * 0.78) + vec3(0.37, 0.61, 0.19));
    float clumps = 0.45 + 1.15 * smoothstep(0.28, 0.82, gN.r * 0.6 + gN.g * 0.4);
    float dustLane = 1.0 - smoothstep(0.42, 0.75, gN.b) * smoothstep(0.16, 0.74, r) * 0.72;
    float discEnv = exp(-r * 2.25) * (1.0 - smoothstep(1.02, 1.65, r));
    float core = exp(-r * r * 34.0) * 2.75 + exp(-r * 7.2) * 0.68;
    vec3 disc = armCol * ((armA + armB) * clumps * discEnv * dustLane * 1.32);
    return (coreCol * core + disc) * (1.0 - smoothstep(1.25, 1.68, r));
}

vec3 evalPureDeepSpaceS23(vec3 dir, float timeSec, float angFoot, float seed, int envVariant, out vec3 outStarEmit) {
    vec3 d = normalize(dir);
    // 斜贯银幕的暗尘埃银河带（天鹅绒极夜基底，衬托前景炽亮吸积盘与星环）
    vec3 gUp = normalize(vec3(0.34, 0.86, -0.38));
    vec3 gFwd;
    vec3 gRight;
    stSafeOrthoBasis(gUp, gFwd, gRight);

    vec3 gd = vec3(dot(d, gFwd), dot(d, gUp), dot(d, gRight));
    float lat = gd.y;
    float coreBand = exp(-lat * lat * 28.0);
    float wideBand = exp(-lat * lat * 7.5);

    vec3 nCoord = vec3(gd.x * 0.52, gd.y * 1.18, gd.z * 0.52) + vec3(0.5 + seed * 0.3, 0.5, 0.5 + timeSec * 0.0008);
    vec4 nBig = texture(Noise3D, nCoord);
    vec4 nFine = texture(Noise3D, nCoord * 2.95 + vec3(0.19, 0.37, -0.23) + vec3(nBig.a * 0.06));
    vec4 nDust = texture(Noise3D, nCoord * 2.40 + vec3(-0.31, 0.21, 0.43));
    vec4 nDustFine = texture(Noise3D, nCoord * 5.20 + vec3(0.41, -0.17, 0.29));

    float cBig = nBig.r * 0.58 + nBig.g * 0.30 + nBig.a * 0.12;
    float cFine = nFine.r * 0.46 + nFine.g * 0.42 + nFine.a * 0.12;
    float fil = stSafePow(1.0 - abs(cFine * 2.0 - 1.0), 4.2);

    vec3 coreDir = normalize(vec3(0.42, 0.02, -0.91));
    float coreBulge = exp(-(1.0 - max(dot(gd, coreDir), 0.0)) * 5.2) * coreBand;

    float dustMask = nDust.r * 0.46 + nDust.g * 0.30 + nDustFine.r * 0.24;
    float dustTau = coreBand * smoothstep(0.30, 0.66, dustMask) * 4.8;
    float dustTrans = exp(-dustTau);

    vec3 abyssBase = vec3(0.00028, 0.0010, 0.0046);
    vec3 royalBlue = vec3(0.011, 0.088, 0.340);
    vec3 cherenkov = vec3(0.032, 0.340, 0.560);
    vec3 starGold  = vec3(0.820, 0.620, 0.320);

    if (envVariant == 1) {
        abyssBase = vec3(0.00020, 0.0008, 0.0042);
        royalBlue = vec3(0.009, 0.078, 0.320);
        cherenkov = vec3(0.028, 0.310, 0.520);
    } else if (envVariant == 2) {
        // 下界变体：深邃玄武暗夜基底，银河核带呈现炽热熔金暗赤微芒
        abyssBase = vec3(0.00065, 0.00075, 0.0024);
        royalBlue = vec3(0.025, 0.055, 0.180);
        cherenkov = vec3(0.180, 0.160, 0.240);
        starGold  = vec3(1.050, 0.460, 0.140);
    } else if (envVariant == 3) {
        // 末地变体：极夜冰晶黑曜基底，深蓝寒青高反差银河
        abyssBase = vec3(0.00018, 0.0009, 0.0048);
        royalBlue = vec3(0.008, 0.105, 0.460);
        cherenkov = vec3(0.060, 0.480, 0.780);
        starGold  = vec3(0.680, 0.880, 1.000);
    }

    vec3 nebCol = mix(royalBlue, cherenkov, smoothstep(0.32, 0.80, cFine));
    nebCol = mix(nebCol, starGold, coreBulge * (envVariant == 2 ? 0.78 : 0.42));
    float nebDens = wideBand * (0.04 + 0.46 * smoothstep(0.35, 0.86, cBig))
                  + coreBand * (cFine * 0.48 + fil * 0.56)
                  + coreBulge * 0.62;
    vec3 milkyWay = nebCol * (nebDens * 0.34 * (0.08 + 0.92 * dustTrans));

    vec3 dRot = mat3(0.80, -0.42, 0.43, 0.48, 0.88, -0.02, -0.36, 0.22, 0.90) * d;
    vec3 stars = stStarfieldLut(d, timeSec, angFoot * 0.76, Sampler1) * (0.20 + 0.80 * dustTrans) * 1.48
               + stStarfieldLut(dRot, timeSec * 0.8, angFoot * 0.64, Sampler1) * (0.16 + 0.84 * dustTrans) * 0.72;

    vec3 heroCell = floor(d * 18.0);
    vec3 heroLoc = fract(d * 18.0) - 0.5;
    vec3 hRnd = stHash33(heroCell);
    vec3 heroStar = vec3(0.0);
    if (hRnd.x < 0.12) {
        vec3 off = (hRnd - 0.5) * 0.42;
        vec3 delta = heroLoc - off;
        float dist = length(delta);
        float core = exp(-dist * dist * 1100.0);
        vec3 hT;
        vec3 hB;
        stSafeOrthoBasis(d, hT, hB);
        vec2 pr = vec2(dot(delta, hT), dot(delta, hB));
        float sp = (exp(-abs(pr.y) * 108.0 - abs(pr.x) * 15.0) + exp(-abs(pr.x) * 108.0 - abs(pr.y) * 15.0)) * 0.42 * max(1.0 - dist * 2.5, 0.0);
        float breath = 0.70 + 0.30 * sin(timeSec * (1.8 + hRnd.y * 2.2) + hRnd.z * ST_TAU);
        vec3 hCol = mix(vec3(0.58, 0.92, 1.00), vec3(1.00, 0.88, 0.66), smoothstep(0.66, 0.94, hRnd.z));
        heroStar = hCol * ((core * 4.1 + sp * 1.35) * breath * (0.28 + 0.72 * dustTrans));
    }

    vec3 g1 = evalCinematicGalaxy(
        d, normalize(vec3(-0.42, 0.24, -0.87)), vec3(0.45, 0.85, 0.24),
        0.066, 4.9, vec3(0.98, 0.90, 0.74), vec3(0.14, 0.66, 1.00)
    );
    vec3 g2 = evalCinematicGalaxy(
        d, normalize(vec3(0.56, 0.18, -0.80)), vec3(-0.36, 0.84, 0.38),
        0.048, -4.5, vec3(0.90, 0.97, 1.00), vec3(0.10, 0.56, 0.98)
    );

    vec3 totalSpace = abyssBase + milkyWay + stars + heroStar + (g1 + g2) * 0.78;
    float sLuma = stLuma(stars + heroStar);
    outStarEmit = (stars + heroStar) * smoothstep(0.54, 1.85, sLuma) * 0.92 + (g1 + g2) * 0.24;
    return totalSpace;
}

// ─────────────────────────── 2. S2 超光速相对论光行差星虹引擎（极夜对比 · 物理红移外翼 · 零灰雾） ───────────────────────────

void evalStarStreakLayer(
    float ang,
    float rScreen,
    float zLog,
    float travelPhase,
    float sectorCount,
    float radialFreq,
    float seedShift,
    float streakSharp,
    float speedStretch,
    out float outCore,
    out float outTail,
    out float outHash
) {
    float normAng = fract(ang * (1.0 / ST_TAU));
    float sectorF = normAng * sectorCount;
    float sectorIdx = mod(floor(sectorF), sectorCount);
    float sectorLoc = fract(sectorF) - 0.5;

    float zScaled = (zLog - travelPhase) * radialFreq;
    float zIdx = floor(zScaled);
    float zLoc = fract(zScaled);

    vec3 rnd = stHash33(vec3(sectorIdx, zIdx, seedShift));
    outHash = rnd.z;

    float activeMask = step(0.68, rnd.x);
    float angOff = (rnd.y - 0.5) * 0.52;
    float dAng = abs(sectorLoc - angOff);

    float headPos = 0.28 + rnd.z * 0.44;
    float dZ = zLoc - headPos;
    float headMask = exp(-dZ * dZ * (82.0 / max(speedStretch, 0.5)));
    float tailLen = 0.18 + 0.44 * stSaturate(speedStretch * 0.78);
    float tailProfile = smoothstep(-tailLen, 0.0, dZ) * (1.0 - smoothstep(0.0, 0.052, dZ));

    // 真实屏幕恒定锐度补偿：靠近中心 r 较小时急剧收细角宽并按面积守恒衰减，100% 根除中心糊成灰白圆盘！
    float rClamp = max(rScreen, 0.09);
    float perpSharp = streakSharp * clamp(0.45 / rClamp, 0.65, 6.5);
    float centerAtten = smoothstep(0.08, 0.28, rScreen);
    float lineWidth = exp(-dAng * dAng * perpSharp) * centerAtten;
    float narrowTip = exp(-dAng * dAng * (perpSharp * 2.6)) * centerAtten;

    outCore = activeMask * narrowTip * headMask;
    outTail = activeMask * lineWidth * tailProfile;
}

void evalRelativisticWarp(
    vec2 uv,
    vec3 rd,
    vec3 camRight,
    vec3 camUp,
    vec3 camFwd,
    float angFoot,
    float beta,
    float travelPhase,
    float capturePull,
    float timeSec,
    float seed,
    int envVariant,
    out vec3 outWarpCol,
    out vec3 outWarpEmit
) {
    vec3 warpAxis = camFwd;
    vec3 rawPerp = vec3(dot(rd, camRight), dot(rd, camUp), 0.0);
    float rawCos = max(dot(rd, warpAxis), 0.08);
    vec2 pScreen = rawPerp.xy / rawCos;

    float lensR = length(pScreen);
    float captureRingGlow = 0.0;
    float captureRingSub = 0.0;
    float captureShadow = 0.0;
    vec2 pLensed = pScreen;
    if (capturePull > 0.002) {
        float thetaE = mix(0.035, 0.29, stSafePow(capturePull, 1.32));
        pLensed = stPointMassLens(pScreen, thetaE);
        // 刀锋级纤细爱因斯坦捕获双环（彻底根除粗白甜甜圈！）
        float dMain = abs(lensR - thetaE * 1.03) / 0.0075;
        float dHalo = abs(lensR - thetaE * 1.03) / 0.028;
        captureRingGlow = (exp(-dMain * dMain) * 1.35 + exp(-dHalo * dHalo) * 0.24) * smoothstep(0.14, 0.92, capturePull);
        float dSub = abs(lensR - thetaE * 0.76) / 0.0055;
        captureRingSub = exp(-dSub * dSub) * 0.72 * smoothstep(0.32, 0.96, capturePull);
        captureShadow = (1.0 - smoothstep(thetaE * 0.54, thetaE * 0.68, lensR)) * smoothstep(0.20, 0.90, capturePull);
    }

    float r = length(pLensed);
    vec2 dir2 = (r > 1.0e-4) ? (pLensed / r) : vec2(1.0, 0.0);
    float ang = stSafeAtan(dir2.y, dir2.x);

    float safeBeta = clamp(beta, 0.05, 0.94);
    vec3 rdBent = normalize(warpAxis + camRight * pLensed.x + camUp * pLensed.y);
    vec3 rdAber = stAberrationDir(rdBent, warpAxis, safeBeta * 0.82);

    float cosTheta = dot(rdBent, warpAxis);
    float gamma = inversesqrt(max(1.0 - safeBeta * safeBeta, 0.06));
    float gShift = clamp(gamma * (1.0 + safeBeta * (cosTheta - 0.58) * 1.75), 0.42, 2.40);

    // 极夜天鹅绒深空底幕（严守 70% 暗底动态范围）
    vec3 spaceEmit = vec3(0.0);
    vec3 spaceCol = evalPureDeepSpaceS23(rdAber, timeSec, angFoot * (0.76 + 0.42 * safeBeta), seed, envVariant, spaceEmit);
    spaceCol = stDopplerSpectralShift3Band(spaceCol, mix(1.0, gShift, 0.48)) * 0.72;

    // 零接缝 3D 圆柱对数极坐标深邃星云隧道（中心留暗核针眼，绝不洗白中心！）
    float zLog = log(max(r, 0.016));
    float centerCoreQuiet = smoothstep(0.06, 0.26, r);
    float outerWeight = smoothstep(0.14, 0.72, r);

    float twistA = zLog * 0.30 + timeSec * 0.22;
    vec2 dTwistA = stRot2(twistA) * dir2;
    vec3 cylA = vec3(dTwistA * 0.44 + 0.5, fract((zLog * 0.48 - travelPhase * 0.52) * 0.36 + seed));
    vec4 nCylA = texture(Noise3D, cylA);

    float twistB = -zLog * 0.44 - timeSec * 0.35;
    vec2 dTwistB = stRot2(twistB) * dir2;
    vec3 cylB = vec3(dTwistB * 0.96 + 0.5, fract((zLog * 0.98 - travelPhase * 1.08) * 0.42 + 0.37));
    vec4 nCylB = texture(Noise3D, cylB);

    vec3 cylFine = vec3(dir2 * 1.72 + 0.5, fract((zLog * 1.72 - travelPhase * 1.72) * 0.46 + 0.71));
    vec4 nCylFine = texture(Noise3D, cylFine);

    // 拉高对比度：暗尘沟谷彻底压入极夜靛黑，仅丝状磁脊泛起清透深蓝钴青
    float nebCloud = smoothstep(0.32, 0.88, nCylA.r * 0.56 + nCylB.g * 0.44);
    float nebRidge = stSafePow(1.0 - abs(nCylB.b * 2.0 - 1.0), 4.6) * (0.38 + 0.62 * nCylFine.a);
    float tunnelMask = centerCoreQuiet * (0.24 + 0.76 * outerWeight) * smoothstep(0.05, 0.42, safeBeta);

    // 狭义相对论色带：正前冷青星白头灯环 → 中环深邃极夜皇家蓝（绝不与暖色直混产生发紫杂色！）→ 外翼离散星钻暖金琥珀多普勒红移
    vec3 royalDeep    = (envVariant == 3) ? vec3(0.010, 0.125, 0.520) : vec3(0.008, 0.088, 0.400);
    vec3 cobaltMid    = (envVariant == 3) ? vec3(0.032, 0.360, 0.880) : vec3(0.022, 0.280, 0.780);
    vec3 cherenkovC   = vec3(0.075, 0.880, 1.000);
    vec3 starWhite    = vec3(0.960, 0.990, 1.000);
    vec3 redshiftGold = vec3(1.000, 0.760, 0.340);
    vec3 redshiftAmb  = vec3(0.860, 0.460, 0.140);

    // 严格用显式平方代替 stSafePow(有符号差, 2.0)，彻底根除中心 r < r0 被钳位成实心圆盘！
    float dHeadCone = (r - 0.20) / 0.105;
    float headCone = exp(-(dHeadCone * dHeadCone)) * smoothstep(0.26, 0.88, safeBeta);
    float outerRedshift = smoothstep(0.52, 1.02, r) * (0.48 + 0.52 * smoothstep(1.05, 0.56, gShift)) * (envVariant == 3 ? 0.14 : 0.92);
    vec3 redTone = mix(redshiftGold, redshiftAmb, smoothstep(0.74, 1.22, r));

    // 星云隧道严格锁死在纯深空靛蓝/皇家蓝/切伦科夫冰青色板，外缘压暗入天鹅绒极夜（0% 粉紫！）
    float outerDim = 1.0 - 0.56 * smoothstep(0.58, 1.24, r);
    vec3 nebColor = mix(royalDeep, cobaltMid, smoothstep(0.18, 0.72, nebCloud * 0.55 + nebRidge * 0.45));
    nebColor = mix(nebColor, cherenkovC, smoothstep(0.36, 0.88, nebRidge * 0.72 + headCone * 0.65));

    vec3 tunnelCol = nebColor * ((nebCloud * 0.13 + nebRidge * 0.76) * tunnelMask * outerDim * (0.42 + 0.78 * safeBeta));
    vec3 tunnelEmit = nebColor * (nebRidge * tunnelMask * outerDim * 0.44 * safeBeta);

    // 双层无接缝离散超锐针尖星钻流束（外翼星钻在漆黑极夜背景上干净过渡为天文星金→深琥珀，零混蓝发紫！）
    float coreA, tailA, hashA;
    evalStarStreakLayer(ang + 0.028 * zLog, r, zLog, travelPhase * 1.48, 82.0, 2.25, 11.3 + seed * 7.0, 220.0, 0.7 + safeBeta * 1.5, coreA, tailA, hashA);

    float coreB, tailB, hashB;
    evalStarStreakLayer(ang - 0.018 * zLog + 0.19, r, zLog, travelPhase * 2.38, 136.0, 3.55, 29.7 + seed * 13.0, 320.0, 0.9 + safeBeta * 1.8, coreB, tailB, hashB);

    float streakFade = smoothstep(0.09, 0.25, r) * (0.55 + 0.45 * smoothstep(0.15, 0.70, safeBeta));
    vec3 colA = mix(cherenkovC, starWhite, smoothstep(0.35, 0.92, hashA));
    colA = mix(colA, redshiftGold, smoothstep(0.84, 0.98, hashA) * 0.50);
    colA = mix(colA, redTone, outerRedshift * 0.86);

    vec3 colB = mix(vec3(0.24, 0.84, 1.00), starWhite, smoothstep(0.25, 0.88, hashB));
    colB = mix(colB, redTone, outerRedshift * 0.78);

    vec3 streakCol = (colA * (tailA * 0.74 + coreA * 3.35) + colB * (tailB * 0.52 + coreB * 2.40)) * streakFade;
    vec3 streakEmit = (colA * (tailA * 0.58 + coreA * 4.10) + colB * (tailB * 0.38 + coreB * 2.90)) * streakFade;

    // 极纤细 144 刻度阿尔库别瑞曲率测地环（收细 60% 告别粗 UI 圈，呈现微毫天文仪器光泽）
    float metricZ = zLog * 1.08 - travelPhase * 0.92;
    float ringCell = fract(metricZ);
    float ringId = floor(metricZ);
    float ringDist = abs(ringCell - 0.5);
    float ringLine = exp(-ringDist * ringDist * 11500.0);
    float tick144 = smoothstep(0.45, 0.92, cos(ang * 144.0));
    float major12 = smoothstep(0.965, 0.999, cos(ang * 12.0));
    float arcGate = smoothstep(0.26, 0.72, sin(ang * 3.0 + ringId * 1.7 + timeSec * 1.4));
    float ringEnv = smoothstep(0.18, 0.36, r) * (1.0 - smoothstep(0.76, 1.18, r)) * (0.28 + 0.72 * safeBeta);
    vec3 ringFilm = stThinFilmIridescence(fract(r * 1.6 + ringId * 0.37), 520.0);
    vec3 ringCol = mix(cherenkovC * 0.78, vec3(1.00, 0.84, 0.46), major12 * 0.88);
    ringCol = mix(ringCol, ringFilm, 0.16);
    float metricPower = ringLine * (0.18 + 0.45 * tick144 * arcGate + 1.25 * major12) * ringEnv;
    vec3 metricRgb = ringCol * (metricPower * 0.68);
    vec3 metricEmit = ringCol * (metricPower * 0.82);

    // 极核心保持深邃极夜消失点（显式平方构成超细切伦科夫头灯细环，零实心青盘！）
    float dHeadRing = (r - 0.14) / 0.036;
    float headRing = exp(-(dHeadRing * dHeadRing)) * smoothstep(0.30, 0.90, safeBeta) * (1.0 - captureShadow);
    vec3 headRingCol = mix(cobaltMid, cherenkovC, 0.68) * (headRing * 0.28);
    float centerDeepHole = 1.0 - 0.84 * (1.0 - smoothstep(0.015, 0.14, r));

    // S2→S3 刀锋级爱因斯坦捕获细环
    vec3 captureArcCol = mix(cherenkovC, starWhite, 0.65) * captureRingGlow + vec3(0.42, 0.88, 1.00) * captureRingSub;
    vec3 captureArcEmit = mix(cherenkovC, starWhite, 0.78) * (captureRingGlow * 1.35) + vec3(0.28, 0.85, 1.00) * captureRingSub;

    vec3 totalCol = (spaceCol + (tunnelCol + streakCol + metricRgb + headRingCol) * centerDeepHole) * (1.0 - captureShadow) + captureArcCol;
    vec3 totalEmit = (spaceEmit * 0.68 + (tunnelEmit + streakEmit + metricEmit + headRingCol * 0.65) * centerDeepHole) * (1.0 - captureShadow) + captureArcEmit;

    // S1 → S2 物理径向拉伸溶解（显式平方刀锋曲率波前细环，100% 根除实心白灰圆盘！）
    float s1Blend = stSaturate(CinematicBlend.y);
    if (CinematicBlend.x > 0.5 && CinematicBlend.x < 1.5 && s1Blend > 0.002) {
        vec2 toCenter = uv - vec2(0.5);
        float stretchAmp = (1.0 - s1Blend) * 0.10;
        vec3 s1ColSum = vec3(0.0);
        vec3 s1EmitSum = vec3(0.0);
        float wAcc = 0.0;
        for (int k = 0; k < 6; k++) {
            float fk = float(k) / 5.0;
            float w = 1.0 - fk * 0.55;
            vec2 sUv = clamp(uv - toCenter * stretchAmp * fk, vec2(0.001), vec2(0.999));
            s1ColSum += max(stSanitize(texture(Sampler3, sUv).rgb), vec3(0.0)) * w;
            if (FrameMeta.z > 0.5) {
                s1EmitSum += max(stSanitize(texture(PrevSceneEmit, sUv).rgb), vec3(0.0)) * w;
            }
            wAcc += w;
        }
        vec3 s1Col = s1ColSum / max(wAcc, 1.0e-4);
        vec3 s1Emit = s1EmitSum / max(wAcc, 1.0e-4);

        float transDip = sin(s1Blend * ST_PI);
        float dIgn = (r - 0.25) / 0.014;
        float ignArc = exp(-(dIgn * dIgn)) * transDip;
        float dIgnHalo = (r - 0.25) / 0.048;
        float ignHalo = exp(-(dIgnHalo * dIgnHalo)) * transDip * 0.24;
        vec3 ignSpark = mix(cherenkovC, starWhite, 0.74) * (ignArc * 0.72 + ignHalo * 0.45);
        totalCol = mix(totalCol, s1Col * (1.0 - transDip * 0.10), s1Blend) + ignSpark;
        totalEmit = mix(totalEmit, s1Emit, s1Blend) + ignSpark * 1.15;
    }

    outWarpCol = max(stSanitize(totalCol), vec3(0.0));
    outWarpEmit = max(stSanitize(totalEmit), vec3(0.0));
}

// ─────────────────────────── 3. S3 电影级卡冈图雅翻折史瓦西黑洞（低仰角双拱 + 强多普勒 + 零噪点双极喷流） ───────────────────────────
