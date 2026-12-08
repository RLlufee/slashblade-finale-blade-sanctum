// S1 导演过场大气查找、深空银河、太阳辉光、破云云海与行星环库（Step 9.2 自 st_cinematic_s1.fsh 拆出，位于主着色器 uniform/in/out 声明之后原位引入）

vec2 evalSkyLutUv(vec3 dir, vec3 localUp, vec3 sunDir, float betaH) {
    float elev = asin(clamp(dot(dir, localUp), -1.0, 1.0));
    float horizonElev = -betaH;
    float alpha = elev - horizonElev;
    float v;
    if (alpha < 0.0) {
        float denom = max(ST_C_HALF_PI - betaH, 1.0e-3);
        float s = stSafePow(clamp(-alpha / denom, 0.0, 1.0), ST_C_INV_POW);
        v = 0.5 - 0.5 * s;
    } else {
        float denom = ST_C_HALF_PI + betaH;
        float s = stSafePow(clamp(alpha / denom, 0.0, 1.0), ST_C_INV_POW);
        v = 0.5 + 0.5 * s;
    }
    vec3 dh = dir - localUp * dot(dir, localUp);
    vec3 sh = sunDir - localUp * dot(sunDir, localUp);
    float dLen = length(dh);
    float sLen = length(sh);
    float cosAz = (dLen > 1.0e-5 && sLen > 1.0e-5) ? clamp(dot(dh, sh) / (dLen * sLen), -1.0, 1.0) : 1.0;
    float u = acos(cosAz) / ST_PI;
    return clamp(vec2(u, v), vec2(0.002, 0.003), vec2(0.998, 0.997));
}

// 射线 (ro, rd) 到有限线段 (segA -> segB) 的解析最短距（返回 vec3(minDist, rayT, segU)）
vec3 raySegmentClosest(vec3 ro, vec3 rd, vec3 segA, vec3 segB) {
    vec3 ab = segB - segA;
    vec3 w0 = ro - segA;
    float a = 1.0;
    float b = dot(rd, ab);
    float c = dot(ab, ab);
    float d = dot(rd, w0);
    float e = dot(ab, w0);
    float denom = a * c - b * b;

    float sRay;
    float sSeg;
    if (denom < 1.0e-5) {
        sRay = 0.0;
        sSeg = clamp(e / max(c, 1.0e-5), 0.0, 1.0);
    } else {
        sRay = (b * e - c * d) / denom;
        sSeg = (a * e - b * d) / denom;
        if (sSeg < 0.0) {
            sSeg = 0.0;
            sRay = -d;
        } else if (sSeg > 1.0) {
            sSeg = 1.0;
            sRay = -(d - b);
        }
    }
    if (sRay < 0.0) {
        sRay = 0.0;
        sSeg = clamp(dot(ro - segA, ab) / max(c, 1.0e-5), 0.0, 1.0);
    }
    vec3 pRay = ro + rd * sRay;
    vec3 pSeg = segA + ab * sSeg;
    return vec3(length(pRay - pSeg), sRay, sSeg);
}

// 高精细度倾斜对数螺旋星系（3D 噪声暗尘埃旋臂 + 锐利星核，绝无平滑模糊眼球感）
vec3 evalSharpSpiralGalaxy(vec3 dir, vec3 centerDir, vec3 upAxis, float angularRadius, float armTwist, vec3 coreCol, vec3 armCol) {
    vec3 c = normalize(centerDir);
    if (dot(dir, c) < 0.65) {
        return vec3(0.0);
    }
    vec3 gRight;
    vec3 gUp;
    stSafeOrthoBasis(c, gRight, gUp);
    // 用 upAxis 旋转星系平面倾角
    vec3 projU = upAxis - c * dot(upAxis, c);
    if (dot(projU, projU) > 1.0e-5) {
        gUp = normalize(projU);
        gRight = normalize(cross(gUp, c));
    }
    vec2 p = vec2(dot(dir, gRight), dot(dir, gUp)) / max(angularRadius, 1.0e-4);
    p.y *= 2.45; // 经典仙女座大倾角扁盘透视
    float r = length(p);
    if (r > 1.65) {
        return vec3(0.0);
    }
    float ang = stSafeAtan(p.y, p.x);
    float logR = log(max(r, 0.035));
    float spiral = ang * 2.0 + logR * armTwist;
    float armA = stSafePow(0.5 + 0.5 * cos(spiral), 3.6);
    float armB = stSafePow(0.5 + 0.5 * cos(spiral + 2.6 + logR * 1.4), 5.0) * 0.45;
    vec4 gN = texture(Noise3D, vec3(p * 1.45, r * 0.8) + vec3(0.37, 0.61, 0.19));
    float clumps = 0.42 + 1.15 * smoothstep(0.28, 0.82, gN.r * 0.6 + gN.g * 0.4);
    float dustLane = 1.0 - smoothstep(0.44, 0.76, gN.b) * smoothstep(0.18, 0.72, r) * 0.68;
    float discEnv = exp(-r * 2.35) * (1.0 - smoothstep(1.05, 1.62, r));
    float core = exp(-r * r * 36.0) * 2.6 + exp(-r * 7.5) * 0.65;
    vec3 disc = armCol * ((armA + armB) * clumps * discEnv * dustLane * 1.25);
    return (coreCol * core + disc) * (1.0 - smoothstep(1.25, 1.65, r));
}

// 纯深空蓝青金白 3D 体积暗尘埃银河 + 双层璀璨黑体星场 + 稀疏 4 芒呼吸主星 + 远景高精螺旋星系
vec3 evalPureDeepSpace(vec3 dir, float timeSec, float angFoot, float seed, out vec3 outStarEmit) {
    vec3 d = normalize(dir);
    vec3 gUp = normalize(vec3(0.42, 0.72, -0.55));
    vec3 gFwd;
    vec3 gRight;
    stSafeOrthoBasis(gUp, gFwd, gRight);

    vec3 gd = vec3(dot(d, gFwd), dot(d, gUp), dot(d, gRight));
    float lat = gd.y;
    float coreBand = exp(-lat * lat * 28.0);
    float wideBand = exp(-lat * lat * 7.5);

    vec3 nCoord = vec3(gd.x * 0.48, gd.y * 1.15, gd.z * 0.48) + vec3(0.5 + seed * 0.3, 0.5, 0.5 + timeSec * 0.0010);
    vec4 nBig = texture(Noise3D, nCoord);
    vec4 nFine = texture(Noise3D, nCoord * 2.95 + vec3(0.19, 0.37, -0.23) + vec3(nBig.a * 0.06));
    vec4 nDust = texture(Noise3D, nCoord * 2.35 + vec3(-0.31, 0.21, 0.43));
    vec4 nDustFine = texture(Noise3D, nCoord * 5.20 + vec3(0.41, -0.17, 0.29));

    float cBig = nBig.r * 0.58 + nBig.g * 0.30 + nBig.a * 0.12;
    float cFine = nFine.r * 0.46 + nFine.g * 0.42 + nFine.a * 0.12;
    float fil = stSafePow(1.0 - abs(cFine * 2.0 - 1.0), 4.2);

    vec3 coreDir = normalize(vec3(0.68, 0.04, -0.73));
    float coreBulge = exp(-(1.0 - max(dot(gd, coreDir), 0.0)) * 5.4) * coreBand;

    // 丝绒极夜暗尘埃裂谷（大幅压暗背景灰雾，让深空呈天鹅绒深黑蓝）
    float dustMask = nDust.r * 0.45 + nDust.g * 0.30 + nDustFine.r * 0.25;
    float dustTau = coreBand * smoothstep(0.32, 0.68, dustMask) * 4.4;
    float dustTrans = exp(-dustTau);

    vec3 abyssBase = vec3(0.00035, 0.0012, 0.0055);
    vec3 royalBlue = vec3(0.012, 0.095, 0.360);
    vec3 cherenkov = vec3(0.032, 0.360, 0.580);
    vec3 starGold  = vec3(0.840, 0.660, 0.380);

    vec3 nebCol = mix(royalBlue, cherenkov, smoothstep(0.32, 0.78, cFine));
    nebCol = mix(nebCol, starGold, coreBulge * 0.42);
    float nebDens = wideBand * (0.05 + 0.52 * smoothstep(0.34, 0.85, cBig))
                  + coreBand * (cFine * 0.52 + fil * 0.58)
                  + coreBulge * 0.68;
    vec3 milkyWay = nebCol * (nebDens * 0.34 * (0.10 + 0.90 * dustTrans));

    // 双旋转层哈勃级高锐度黑体星场（丰富 1px 针尖微星 + 明暗星等层次）
    vec3 dRot = mat3(0.80, -0.42, 0.43, 0.48, 0.88, -0.02, -0.36, 0.22, 0.90) * d;
    vec3 stars = stStarfieldLut(d, timeSec, angFoot * 0.76, Sampler2) * (0.20 + 0.80 * dustTrans) * 1.55
               + stStarfieldLut(dRot, timeSec * 0.8, angFoot * 0.65, Sampler2) * (0.16 + 0.84 * dustTrans) * 0.72;

    // 稀疏宝石亮主星（含精致 4 芒衍射）
    vec3 heroCell = floor(d * 20.0);
    vec3 heroLoc = fract(d * 20.0) - 0.5;
    vec3 hRnd = stHash33(heroCell);
    vec3 heroStar = vec3(0.0);
    if (hRnd.x < 0.13) {
        vec3 off = (hRnd - 0.5) * 0.44;
        vec3 delta = heroLoc - off;
        float dist = length(delta);
        float core = exp(-dist * dist * 1150.0);
        vec3 hT;
        vec3 hB;
        stSafeOrthoBasis(d, hT, hB);
        vec2 pr = vec2(dot(delta, hT), dot(delta, hB));
        float sp = (exp(-abs(pr.y) * 110.0 - abs(pr.x) * 16.0) + exp(-abs(pr.x) * 110.0 - abs(pr.y) * 16.0)) * 0.42 * max(1.0 - dist * 2.6, 0.0);
        float breath = 0.68 + 0.32 * sin(timeSec * (1.8 + hRnd.y * 2.4) + hRnd.z * ST_TAU);
        vec3 hCol = mix(vec3(0.58, 0.92, 1.00), vec3(1.00, 0.90, 0.68), smoothstep(0.68, 0.95, hRnd.z));
        heroStar = hCol * ((core * 4.2 + sp * 1.4) * breath * (0.30 + 0.70 * dustTrans));
    }

    // 2 座精巧仙女座级倾斜螺旋星系（收紧尺度与位置，优雅点缀星球左上/右上深空）
    vec3 g1 = evalSharpSpiralGalaxy(
        d, normalize(vec3(-0.24, -0.30, -0.92)), vec3(0.45, 0.85, 0.26),
        0.056, 4.8, vec3(0.98, 0.90, 0.74), vec3(0.14, 0.62, 1.00)
    );
    vec3 g2 = evalSharpSpiralGalaxy(
        d, normalize(vec3(0.58, -0.26, -0.77)), vec3(-0.38, 0.84, 0.38),
        0.042, -4.4, vec3(0.90, 0.97, 1.00), vec3(0.10, 0.52, 0.96)
    );

    vec3 totalSpace = abyssBase + milkyWay + stars + heroStar + (g1 + g2) * 0.72;
    float sLuma = stLuma(stars + heroStar);
    outStarEmit = (stars + heroStar) * smoothstep(0.52, 1.85, sLuma) * 0.95 + (g1 + g2) * 0.26;
    return totalSpace;
}

// 太阳/遥远主星临边昏暗光盘 + 克制 4/8 芒星芒（严控竖芒长度不刺穿画框顶边）
vec3 evalSolarDiscAndGlint(vec3 rd, vec3 sunDir, float angFoot, float atmoTrans, out vec3 outEmit) {
    float cosS = dot(rd, sunDir);
    if (cosS < 0.84) {
        outEmit = vec3(0.0);
        return vec3(0.0);
    }
    vec3 sT;
    vec3 sB;
    stSafeOrthoBasis(sunDir, sT, sB);
    vec2 p = vec2(dot(rd, sT), dot(rd, sB));
    float r = length(p);

    float sunRad = max(0.0080, angFoot * 1.30);
    float discMask = 1.0 - smoothstep(sunRad * 0.68, sunRad * 1.22, r);
    float limbDark = sqrt(max(1.0 - stSaturate(r / sunRad) * stSaturate(r / sunRad), 0.0));
    vec3 discCol = mix(vec3(0.86, 0.94, 1.00), vec3(1.00, 0.98, 0.92), limbDark) * (discMask * 8.5);

    float corona = exp(-r * 42.0) * 1.35 + exp(-r * 13.0) * 0.18;
    float spikeH = exp(-abs(p.y) * 230.0 - abs(p.x) * 14.0);
    float spikeV = exp(-abs(p.x) * 230.0 - abs(p.y) * 52.0);
    vec2 diag = vec2(p.x + p.y, p.x - p.y) * 0.70710678;
    float spikeD = (exp(-abs(diag.y) * 260.0 - abs(diag.x) * 34.0) + exp(-abs(diag.x) * 260.0 - abs(diag.y) * 34.0)) * 0.36;

    vec3 coronaCol = vec3(0.45, 0.88, 1.00) * corona + vec3(0.95, 0.97, 1.00) * (spikeH * 1.45 + spikeV * 0.55 + spikeD);
    float vis = 0.20 + 0.80 * atmoTrans;
    vec3 total = (discCol + coronaCol) * vis;
    outEmit = total * 0.75;
    return total;
}

// 3 八度 Beer-Powder 破云球壳云海采样（花椰菜雕琢超级单体积雨云峡谷，实体立体阴影×银青亮边！）
float evalBreakCloudDensity(vec3 pRelKm, float hNorm, float timeSec, float seed, bool coarseOnly, out float outEyeWall) {
    outEyeWall = 0.0;
    if (hNorm <= 0.003 || hNorm >= 0.997) {
        return 0.0;
    }
    float rHoriz = length(pRelKm.xz);
    float ang = stSafeAtan(pRelKm.z, pRelKm.x) + seed * ST_TAU;

    // 宏伟漏斗状风暴眼圆剧场（内径 7.4 km -> 顶张 14.2 km，四周绵延起伏的积雨云山脉环抱中央星柱，杜绝单座小山包感）
    float eyeR = 7.4 + stSafePow(hNorm, 1.15) * 6.8;
    float wave = 1.0 + 0.22 * sin(ang * 3.0 - timeSec * 0.45 + hNorm * 2.0)
                     + 0.14 * cos(ang * 5.0 + timeSec * 0.65 - hNorm * 1.4);
    float rEff = rHoriz / max(wave, 0.58);

    float eyeClear = smoothstep(eyeR * 0.58, eyeR * 1.16, rEff);
    float dEyeWall = (rEff - eyeR * 1.42) / 11.5;
    float eyeWall = exp(-(dEyeWall * dEyeWall));
    outEyeWall = stSaturate(eyeWall * 1.40);

    // 高低错落的连绵积雨云峰包络（远景云海自然起伏，眼壁边缘微微昂扬却绝不隆成孤丘！）
    float towerMod = 0.50 + 0.50 * texture(Noise3D, vec3(pRelKm.x * 0.032, 0.25, pRelKm.z * 0.032)).r;
    float maxH = clamp((0.64 + eyeWall * 0.20) * (0.72 + 0.42 * towerMod), 0.44, 1.0);
    float hScaled = clamp(hNorm / maxH, 0.0, 1.0);
    float vertProfile = smoothstep(0.0, 0.15, hScaled) * stSafePow(max(1.0 - hScaled, 0.0), 0.78);
    // 眼底贴近云底的薄层旋涡云毯，遮盖裸露地表弧并承接星柱炽白底光
    float eyeFloorMist = (1.0 - eyeClear) * exp(-hNorm * 6.5) * 0.62;
    if (vertProfile <= 0.004 && eyeFloorMist <= 0.005) {
        return 0.0;
    }

    float swirl = eyeWall * 0.58 * (1.0 - hNorm * 0.30) + timeSec * 0.04;
    vec2 pRot = stRot2(swirl) * pRelKm.xz;
    vec3 uvw = vec3(pRot.x * 0.044, hNorm * 0.82, pRot.y * 0.044)
        + vec3(timeSec * 0.014 + seed * 0.4, -timeSec * 0.007, timeSec * 0.010);
    vec4 nC = texture(Noise3D, uvw);
    vec4 nMid = texture(Noise3D, uvw * 2.35 + vec3(0.31, -0.19, 0.47));
    float billow = nC.r * 0.48 + nC.b * 0.22 + (1.0 - abs(nMid.g * 2.0 - 1.0)) * 0.30;
    float coverage = mix(0.62, 0.88, eyeWall);
    float dCoarse = (smoothstep(1.0 - coverage, 1.0 - coverage + 0.28, billow) * eyeClear * vertProfile * (1.0 + eyeWall * 0.72))
                  + eyeFloorMist * (0.55 + 0.45 * nC.g);

    if (coarseOnly || dCoarse <= 0.006) {
        return dCoarse;
    }
    // 高频解析 FBM 锐利边缘侵蚀：刻出电影级实体积雨云卷边与细碎云峰！
    float fbmErode = stFbm3(vec3(pRot.x * 0.16, hNorm * 4.2, pRot.y * 0.16) + nC.rgb * 1.45);
    float erode = (1.0 - fbmErode) * 0.46;
    return max(0.0, dCoarse - erode * (1.0 - dCoarse * 0.38) * (0.35 + 0.65 * hNorm));
}

// 3 八度 Beer-Powder 极夜超级单体破云云海（36 步非均匀近密步进：近场实体厚重云壁，零噪点零薄雾感！）
vec4 traceBreakCloudDeck(
    vec3 ro,
    vec3 rd,
    float planetR,
    float camAltKm,
    vec3 sunDir,
    int envVariant,
    int cloudSteps,
    float bn,
    float timeSec,
    float seed,
    float pillarSurge,
    out vec3 outCloudEmit
) {
    outCloudEmit = vec3(0.0);
    float deckPresence = 1.0 - smoothstep(26.0, 68.0, camAltKm);
    if (deckPresence <= 0.003 || envVariant == 3) {
        return vec4(0.0, 0.0, 0.0, 1.0);
    }

    float cloudBaseKm = 2.4;
    float cloudThickKm = 13.0;
    float rBot = planetR + cloudBaseKm;
    float rTop = rBot + cloudThickKm;

    vec2 hitBot = stIntersectSphere(ro, rd, vec3(0.0), rBot);
    vec2 hitTop = stIntersectSphere(ro, rd, vec3(0.0), rTop);
    if (hitTop.y <= 0.0) {
        return vec4(0.0, 0.0, 0.0, 1.0);
    }

    float t0;
    float t1;
    if (camAltKm < cloudBaseKm) {
        t0 = max(0.0, hitBot.y);
        t1 = hitTop.y;
    } else if (camAltKm <= cloudBaseKm + cloudThickKm) {
        t0 = 0.0;
        t1 = (hitBot.x > 0.0) ? min(hitBot.x, hitTop.y) : hitTop.y;
    } else {
        if (hitTop.x < 0.0) {
            return vec4(0.0, 0.0, 0.0, 1.0);
        }
        t0 = hitTop.x;
        t1 = (hitBot.x > 0.0) ? hitBot.x : hitTop.y;
    }

    float span = min(t1 - t0, 96.0);
    if (span <= 0.2) {
        return vec4(0.0, 0.0, 0.0, 1.0);
    }

    int steps = clamp(cloudSteps + 10, 20, 36);
    float invSteps = 1.0 / float(steps);

    float cosSun = dot(rd, sunDir);
    float g1 = 0.68;
    float g2 = -0.22;
    float pSun1 = (1.0 - g1 * g1) / (4.0 * ST_PI * stSafePow(1.0 + g1 * g1 - 2.0 * g1 * cosSun, 1.5));
    float pSun2 = (1.0 - g2 * g2) / (4.0 * ST_PI * stSafePow(1.0 + g2 * g2 - 2.0 * g2 * cosSun, 1.5));
    float sunPhase = mix(pSun1, pSun2, 0.25);

    // 极高反差实体积雨云色板：近黑深靛阴影云腹 × 宝石蓝天光顶 × 中心星柱灼青银边！
    vec3 bellyCol = (envVariant == 2) ? vec3(0.004, 0.006, 0.016)
                  : ((envVariant == 1) ? vec3(0.001, 0.003, 0.012) : vec3(0.0015, 0.005, 0.020));
    vec3 topFillCol = (envVariant == 2) ? vec3(0.020, 0.044, 0.105) : vec3(0.014, 0.056, 0.165);
    vec3 pillarCol = vec3(0.12, 0.86, 1.00) * (1.20 + 0.60 * pillarSurge);
    vec3 sunSilver = (envVariant == 2) ? vec3(0.92, 0.78, 0.56) : vec3(0.70, 0.92, 1.00);

    vec3 accum = vec3(0.0);
    vec3 emitSum = vec3(0.0);
    float trans = 1.0;
    float prevF = 0.0;

    for (int i = 0; i < 36; i++) {
        if (i >= steps || trans < 0.012) {
            break;
        }
        float nextF = stSafePow(float(i + 1) * invSteps, 1.48);
        float tA = t0 + span * prevF;
        float tB = t0 + span * nextF;
        float ds = max(tB - tA, 0.04);
        // 黄金比例低差异步间抖动：彻底抹平陡峭云洞壁同心分层波纹，无颗粒麻点
        float jitterI = fract(bn + float(i) * 0.61803399);
        float t = mix(tA, tB, 0.08 + 0.84 * jitterI);
        prevF = nextF;

        vec3 p = ro + rd * t;
        float r = length(p);
        float hNorm = (r - rBot) / cloudThickKm;
        vec3 pRelKm = vec3(p.x, r - planetR, p.z);

        float eyeWall = 0.0;
        float dCoarse = evalBreakCloudDensity(pRelKm, hNorm, timeSec, seed, true, eyeWall);
        if (dCoarse <= 0.005) {
            continue;
        }

        float dens = evalBreakCloudDensity(pRelKm, hNorm, timeSec, seed, false, eyeWall);
        if (dens > 0.005) {
            vec3 toAxis = vec3(-pRelKm.x, 0.0, -pRelKm.z);
            float distAxis = max(length(toAxis), 0.5);
            vec3 dirAxis = toAxis / distAxis;
            float axisAtten = exp(-distAxis * 0.062) / (1.0 + distAxis * 0.072);

            // 4-tap 向中心星柱/太阳阴影步进（更厚自阴影深度造就清晰明暗雕塑感！）
            vec3 shadowDir = normalize(mix(sunDir, dirAxis, stSaturate(axisAtten * 1.6 + 0.50)));
            float optDepth = 0.0;
            for (int sh = 0; sh < 4; sh++) {
                float sd = 0.72 * stSafePow(1.85, float(sh));
                vec3 sp = p + shadowDir * sd;
                float sr = length(sp);
                float shNorm = (sr - rBot) / cloudThickKm;
                if (shNorm > 0.0 && shNorm < 1.0) {
                    float dummyW = 0.0;
                    optDepth += evalBreakCloudDensity(vec3(sp.x, sr - planetR, sp.z), shNorm, timeSec, seed, true, dummyW) * sd * 0.82;
                }
            }

            float ms = 0.0;
            float msAmp = 1.0;
            float msAtt = 1.0;
            for (int oct = 0; oct < 3; oct++) {
                float beer = exp(-optDepth * msAtt);
                float powder = 1.0 - exp(-optDepth * 2.6 * msAtt);
                ms += msAmp * beer * (0.20 + 0.80 * powder);
                msAmp *= 0.44;
                msAtt *= 0.40;
            }

            float cosAxis = dot(rd, dirAxis);
            float axisPhase = 0.32 + 1.55 * exp(-stSafePow(1.0 - cosAxis, 2.0) * 2.4);

            vec3 ambient = mix(bellyCol, topFillCol, smoothstep(0.14, 0.94, hNorm) * (0.35 + 0.65 * exp(-optDepth * 0.45)));
            vec3 sunLight = sunSilver * (ms * (0.22 + 0.60 * sunPhase) * (0.18 + 0.82 * hNorm)) * 0.52;
            vec3 coreLight = pillarCol * (axisAtten * axisPhase * (0.08 + 1.25 * ms) * (0.85 + eyeWall * 1.65));

            vec3 sampleRadiance = ambient + sunLight + coreLight * 1.35;
            // 提升云体不透明度（1.12），让积雨云呈扎实翻涌实体云墙而非淡薄纱雾！
            float sigma = dens * 1.12;
            float stepT = exp(-sigma * ds);
            float scatterW = trans * (1.0 - stepT);
            accum += scatterW * sampleRadiance;
            emitSum += scatterW * coreLight * (0.22 * smoothstep(0.55, 1.35, eyeWall + axisAtten) * ms);
            trans *= stepT;
        }
    }

    float finalAlpha = (1.0 - trans) * deckPresence;
    outCloudEmit = emitSum * deckPresence;
    return vec4(accum * deckPresence, 1.0 - finalAlpha);
}

vec2 getStarSiteKm(int idx, float scaleKm) {
    if (idx == 0) return StarSiteA.xy * scaleKm;
    if (idx == 1) return StarSiteA.zw * scaleKm;
    if (idx == 2) return StarSiteB.xy * scaleKm;
    if (idx == 3) return StarSiteB.zw * scaleKm;
    if (idx == 4) return StarSiteC.xy * scaleKm;
    if (idx == 5) return StarSiteC.zw * scaleKm;
    return StarSiteD.xy * scaleKm;
}

vec3 projectSiteToPlanetSurface(vec2 offsetKm, float planetR) {
    float r2 = dot(offsetKm, offsetKm);
    float y = sqrt(max(planetR * planetR - r2, 1.0));
    return vec3(offsetKm.x, y, offsetKm.y);
}

// 末地变体专属：斜贯 2.39:1 银幕的土星级多带冰晶星环（含卡西尼缝、恩克缝与真实星球本影截断！）
vec4 evalPlanetaryRings(vec3 ro, vec3 rd, float planetR, vec3 sunDir, float timeSec, float maxT, out vec3 outEmit) {
    outEmit = vec3(0.0);
    vec3 ringN = normalize(vec3(0.58, 0.56, 0.59));
    float t = stIntersectPlane(ro, rd, vec3(0.0), ringN);
    if (t <= 0.0 || t >= maxT) {
        return vec4(0.0);
    }
    vec3 p = ro + rd * t;
    float r = length(p);
    float rIn = planetR * 1.15;
    float rOut = planetR * 1.96;
    if (r < rIn || r > rOut) {
        return vec4(0.0);
    }
    float u = (r - rIn) / (rOut - rIn);
    float cassini = 1.0 - smoothstep(0.044, 0.008, abs(u - 0.58));
    float encke = 1.0 - smoothstep(0.015, 0.003, abs(u - 0.83));
    float subGap = 1.0 - smoothstep(0.018, 0.004, abs(u - 0.27)) * 0.72;
    float bands = 0.42 + 0.28 * sin(u * 86.0) + 0.18 * cos(u * 188.0 + 1.3) + 0.14 * sin(u * 360.0);
    float env = smoothstep(0.0, 0.06, u) * (1.0 - smoothstep(0.88, 1.0, u));
    float alpha = clamp(bands * cassini * encke * subGap * env * 0.88, 0.0, 0.92);

    vec2 shadowHit = stIntersectSphere(p, sunDir, vec3(0.0), planetR);
    float inShadow = (shadowHit.x > 0.0) ? 0.07 : 1.0;

    float ang = stSafeAtan(p.z, p.x) + timeSec * 0.03;
    float iceSpark = 0.80 + 0.20 * sin(ang * 42.0 + u * 72.0);
    vec3 deepIce = vec3(0.05, 0.26, 0.62);
    vec3 brightIce = vec3(0.62, 0.92, 1.00);
    vec3 iceCol = mix(deepIce, brightIce, stSaturate(bands * 1.18)) * (inShadow * iceSpark * 0.94);
    vec3 goldTrack = vec3(0.96, 0.80, 0.46) * (smoothstep(0.955, 0.996, sin(u * 52.0)) * 0.36 * inShadow);
    vec3 col = iceCol + goldTrack;
    outEmit = col * (alpha * 0.25);
    return vec4(col, alpha);
}

// 宏伟行星球面着色（多尺度真实海陆/旋涡风暴云系 + 7+1 星柱照亮夜侧云海散射 + 锐利晶体/熔岩构造裂谷！）
