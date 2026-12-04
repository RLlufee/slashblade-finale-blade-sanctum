#version 150

#ifdef GL_ARB_explicit_attrib_location
#extension GL_ARB_explicit_attrib_location : enable
layout(location = 0) out vec4 outColor;
layout(location = 1) out vec4 outEmit;
#else
out vec4 outColor;
out vec4 outEmit;
#endif

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>
#moj_import <annihilationblade:st_astro.glsl>

// =================================================================================================
// 星穹引擎 Step 8.1：SA 2.4s 导演过场 S1 主镜头 —— 破云冲出大气层俯瞰七星星球（RTX 4060 实图精修版）
//   - 严守四阶 HDR 动态范围与 Step 7.5 纯深空蓝青金白色板（一半画面深沉极夜，绝不发灰洗白）；
//   - 零接缝 3D 体积破云流丝（彻底移除有接缝的 2D atan 糊屏条）；
//   - 零硬边解析轨道星柱（平滑归零包络彻底消灭光柱截断盒）；
//   - 高对比极夜超级单体 3 八度 Beer-Powder 破云云海（深靛云腹 × 中心星柱炽青白银边）；
//   - 电影级晨昏线行星（高频 3D FBM 锐利海陆/山脊浮雕/行星风暴云带 + 右上日照新月大气弧 + 极夜暗半球七星阵与 7+1 冲天星柱）；
//   - 末地变体专属：深黑曜星核 + 斜贯 2.39:1 银幕的土星级多带卡西尼缝冰晶星环（真前后深度互穿与星球本影截断）。
// =================================================================================================

uniform sampler2D Sampler0;      // 256×192 RGBA16F Chapman Sky-View LUT
uniform sampler2D Sampler1;      // 64×64 Void-and-Cluster 蓝噪声
uniform sampler2D Sampler2;      // 256×1 普朗克×CIE 黑体 LUT
uniform sampler2D Sampler3;      // 淡入/淡出交叉期当前世界线性 HDR 场景
uniform sampler3D Noise3D;       // GL_TEXTURE12: 64³ 体积 Curl 噪声
uniform sampler2D PrevSceneEmit; // GL_TEXTURE13: 交叉期原世界纯自发光累积

uniform vec2 OutSize;
uniform vec4 FrameMeta;       // x=frameIdx, y=cloudSteps(14..26), z=hasPrevEmit(>0.5), w=bladePhase
uniform vec4 SkyPlanetParams; // x=camRadialAltKm, y=planetRadiusKm(6360), z=atmoHeightKm(100), w=envVariant(0..3)
uniform vec4 SkySunDir;       // xyz=行星世界坐标太阳方向, w=太阳照度强度
uniform vec4 CamPosLocalKm;   // xyz=相对施法极点(0, R_p, 0)的虚拟相机3D偏移(km), w=S1尾段曲率拉弓强度 warpPull(0..1)
uniform vec4 CamRight;        // xyz=虚拟相机右基, w=tanHalfFov
uniform vec4 CamUp;           // xyz=虚拟相机上基, w=aspect
uniform vec4 CamForward;      // xyz=虚拟相机前基, w=s1Progress(0..1)
uniform vec4 CinematicState;  // x=opacity(0..1), y=envVariant(0..3), z=seed01, w=timeSec
uniform vec4 CinematicBlend;  // x=worldCrossfade(0=全过场,1=与世界融合), y=cloudBreakBurst(0..1), z=pillarSurge(0..1), w=camSpeedNorm(0..1)
uniform vec4 StarSiteA;       // xy=star0, zw=star1
uniform vec4 StarSiteB;       // xy=star2, zw=star3
uniform vec4 StarSiteC;       // xy=star4, zw=star5
uniform vec4 StarSiteD;       // xy=star6, z=starArrayScaleKm(820.0), w=beamIntensity(0..1)

in vec2 texCoord;
flat in float vExposure;
flat in float vScotopic;

const float ST_C_HALF_PI = 1.57079632679;
const float ST_C_INV_POW = 1.0 / 2.2;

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
        // 温和小幅抖动（0.35..0.65）：既彻底消除分层环带，又绝不产生粗颗粒蓝噪声麻点！
        float t = mix(tA, tB, 0.35 + 0.30 * bn);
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
vec3 evalPlanetSurface(
    vec3 pSurf,
    vec3 rd,
    float planetR,
    vec3 sunDir,
    int envVariant,
    float timeSec,
    float seed,
    float camAltKm,
    float s1Prog,
    float arrayScaleKm,
    float beamPower,
    out vec3 outSurfEmit
) {
    vec3 n = normalize(pSurf);
    float ndl = dot(n, sunDir);
    float dayMask = smoothstep(-0.10, 0.26, ndl);
    float dTwilight = (ndl + 0.01) / 0.13;
    float twilightBand = exp(-(dTwilight * dTwilight));

    // 多尺度球面地形：兼顾平流层 140km 与轨道 2450km 双尺度锐度（永不平滑糊面！）
    vec3 sc = n * 3.8 + vec3(seed * 2.7, 0.35, -seed * 1.9);
    vec4 tBig = texture(Noise3D, sc * 0.35 + vec3(0.5));
    float detailFbm = stFbm3(sc * 2.8 + vec3(tBig.r * 0.95, -tBig.g * 0.85, tBig.b * 0.75));
    float fineRidge = stFbm3(sc * 8.5 + vec3(detailFbm * 1.35));
    float microRelief = stFbm3(sc * 22.0 + vec3(fineRidge * 1.1));
    float heightVal = tBig.r * 0.44 + detailFbm * 0.32 + fineRidge * 0.16 + microRelief * 0.08;

    // 计算 7+1 道星柱洒落在行星极夜风暴云海上的真实散射照明场（赋予平流层与轨道立体纵深！）
    float pillarLight = 0.0;
    if (pSurf.y > planetR * 0.32) {
        vec2 qP = pSurf.xz;
        float d0 = length(qP);
        pillarLight += exp(-d0 / max(arrayScaleKm * 0.42, 1.0)) * 1.55;
        for (int k = 0; k < 7; k++) {
            float dk = length(qP - getStarSiteKm(k, arrayScaleKm));
            pillarLight += exp(-dk / max(arrayScaleKm * 0.22, 1.0)) * 0.85;
        }
        pillarLight *= (0.45 + 0.55 * s1Prog) * beamPower;
    }

    vec3 surfRgb = vec3(0.0);
    vec3 surfEmit = vec3(0.0);

    if (envVariant == 2) {
        // 下界深渊变体：90% 深炭玄武地壳 + 极细锐利熔岩裂隙（基于 abs(fbm - 0.5) 指数刀锋截断，绝不烧白整颗星球！）
        vec3 warp = vec3(detailFbm * 0.95, fineRidge * 0.75, -detailFbm * 0.85);
        float dPrimary = abs(stFbm3(n * 8.2 + warp) - 0.50);
        float dSecond  = abs(stFbm3(n * 19.0 + warp * 1.35) - 0.50);
        float faultBelt = smoothstep(0.38, 0.68, tBig.r * 0.55 + tBig.g * 0.45);
        float riftCore = (exp(-dPrimary * 78.0) + exp(-dSecond * 92.0) * 0.45) * faultBelt;
        float riftGlow = (exp(-dPrimary * 24.0) * 0.42 + exp(-dSecond * 32.0) * 0.16) * faultBelt;

        vec3 basalt = mix(vec3(0.0025, 0.004, 0.011), vec3(0.020, 0.028, 0.050), heightVal * (0.45 + 0.55 * microRelief));
        float centerDist = length(pSurf.xz);
        float freezeMask = 1.0 - smoothstep(arrayScaleKm * 0.72, arrayScaleKm * 1.55, centerDist);
        vec3 moltenOuter = mix(vec3(0.86, 0.34, 0.05), vec3(0.06, 0.68, 1.00), freezeMask);
        vec3 moltenCore  = mix(vec3(1.00, 0.82, 0.46), vec3(0.82, 0.97, 1.00), freezeMask);
        vec3 riftLight = moltenOuter * (riftGlow * 0.42) + moltenCore * (riftCore * 1.15);
        surfRgb = basalt * (0.18 + 0.82 * dayMask) + riftLight;
        surfEmit += riftLight * (0.28 + 0.36 * freezeMask);
    } else if (envVariant == 3) {
        // 末地虚空变体：92% 绝暗深黑曜多面体星核 + 刀锋级稀疏结晶星渊断层（严守 90% 深黑对比度衬托七星阵与冰晶星环！）
        vec3 warp = vec3(detailFbm * 1.05, -fineRidge * 0.85, detailFbm * 0.75);
        float dPrimary = abs(stFbm3(n * 7.8 + warp) - 0.50);
        float dSecond  = abs(stFbm3(n * 18.5 + warp * 1.30) - 0.50);
        float canyonMask = smoothstep(0.46, 0.72, tBig.g);
        float crackCore = (exp(-dPrimary * 84.0) + exp(-dSecond * 96.0) * 0.42) * canyonMask;
        float crackHalo = (exp(-dPrimary * 26.0) * 0.36 + exp(-dSecond * 34.0) * 0.14) * canyonMask;

        float rimLit = smoothstep(0.05, 0.85, max(ndl, 0.0));
        float facetGlint = smoothstep(0.58, 0.86, microRelief) * rimLit * 0.075;
        vec3 obsidianCore = mix(vec3(0.0012, 0.0032, 0.011), vec3(0.014, 0.038, 0.095), heightVal * (0.22 + 0.78 * rimLit))
                          + vec3(0.14, 0.48, 0.92) * facetGlint;
        vec3 crackCol = vec3(0.06, 0.52, 0.98) * (crackHalo * 0.42) + vec3(0.72, 0.96, 1.00) * (crackCore * 1.05);
        surfRgb = obsidianCore + crackCol;
        surfEmit += crackCol * 0.45;
    } else {
        // 主世界 / 洞穴冲出：真实航天级深蓝海陆 + 四尺度旋涡气旋云系（平流层近景与高轨全景双锐利！）+ 7+1 星柱照亮夜侧风暴顶
        float landMask = smoothstep(0.50, 0.545, heightVal);
        float mtnShade = 0.60 + 0.75 * clamp((microRelief - 0.44) * 2.8, -0.45, 0.62);
        vec3 deepOcean = mix(vec3(0.001, 0.006, 0.028), vec3(0.005, 0.032, 0.125), smoothstep(0.22, 0.50, heightVal));
        vec3 continent = mix(vec3(0.014, 0.036, 0.068), vec3(0.078, 0.135, 0.195), smoothstep(0.52, 0.84, heightVal)) * mtnShade;
        float polarIce = smoothstep(0.76, 0.90, heightVal) * 0.48;
        continent = mix(continent, vec3(0.36, 0.56, 0.78), polarIce);

        vec3 albedo = mix(deepOcean, continent, landMask);
        vec3 hVec = normalize(sunDir - rd);
        float ndh = max(dot(n, hVec), 0.0);
        float oceanSpec = (1.0 - landMask) * stSafePow(ndh, 52.0) * 1.65 * dayMask;

        // 四尺度行星气旋云带：在平流层(140km)自动融进中尺度云街细节(n*92)，高轨(2450km)平滑淡出防摩尔纹！
        vec3 cBase = n * 5.2 + vec3(timeSec * 0.0025, 0.0, -timeSec * 0.0016);
        vec4 cMacro = texture(Noise3D, cBase * 0.34 + vec3(0.5));
        vec3 cWarp = vec3(cMacro.a * 1.55 - 0.75, -cMacro.r * 1.25 + 0.55, cMacro.g * 1.35 - 0.65);
        float cSwirl = stFbm3(cBase * 2.4 + cWarp);
        float cStreets = stFbm3(n * 26.0 + cWarp * 1.8);
        float mesoWeight = 1.0 - smoothstep(180.0, 950.0, camAltKm);
        float cMeso = mesoWeight * (stFbm3(n * 88.0 + vec3(cStreets * 2.4)) - 0.5) * 0.38;
        float cloudRaw = cMacro.r * 0.34 + cSwirl * 0.38 + cStreets * 0.28 + cMeso;
        float pCloud = smoothstep(0.46, 0.71, cloudRaw);
        float cloudRidge = smoothstep(0.48, 0.82, cStreets * 0.65 + (0.5 + cMeso * 1.4) * 0.35);
        float cShadow = 1.0 - smoothstep(0.48, 0.74, stFbm3((n + sunDir * 0.012) * 12.5 + cWarp)) * 0.56 * dayMask;

        // 昼侧明亮银白气旋云 × 极夜暗侧深海极暗 + 7+1 星柱照亮夜侧风暴云顶的强三维明暗立体感！
        vec3 sunLit = vec3(0.94, 0.98, 1.00) * max(ndl, 0.0) * 1.85 + vec3(0.14, 0.50, 0.92) * twilightBand * 0.42;
        vec3 nightAmbient = vec3(0.002, 0.008, 0.026) + vec3(0.010, 0.068, 0.145) * (pillarLight * 0.28);
        vec3 groundCol = albedo * (nightAmbient + sunLit * cShadow) + vec3(0.76, 0.96, 1.00) * oceanSpec;

        vec3 cloudDay = vec3(0.84, 0.93, 1.00) * (0.06 + 1.55 * max(ndl, 0.0)) * (0.72 + 0.42 * cloudRidge)
                      + vec3(0.18, 0.58, 0.95) * twilightBand * 0.45;
        vec3 cloudNight = vec3(0.012, 0.036, 0.088) * (0.50 + 0.85 * cloudRidge)
                        + vec3(0.10, 0.74, 1.00) * (pillarLight * (0.24 + 0.92 * cloudRidge) * 0.78);
        vec3 cloudCol = mix(cloudNight, cloudDay, smoothstep(-0.14, 0.22, ndl));
        surfRgb = mix(groundCol, cloudCol, pCloud * 0.82);
        surfEmit += vec3(0.10, 0.82, 1.00) * (pCloud * cloudRidge * pillarLight * 0.16);
    }

    // 2. 极夜暗半球七星星座星盘阵纹（低空压暗避免下缘烧白，随跃入轨道宏伟点亮！）
    float orbitalArrayVis = smoothstep(14.0, 140.0, camAltKm) * (0.32 + 0.68 * smoothstep(0.15, 0.72, s1Prog)) * beamPower;
    if (pSurf.y > planetR * 0.35 && orbitalArrayVis > 0.005) {
        vec2 q = pSurf.xz;
        float distCenter = length(q);
        float arrayOuter = arrayScaleKm * 1.30;

        if (distCenter < arrayOuter * 1.55) {
            float rRing1 = arrayScaleKm * 0.96;
            float rRing2 = arrayScaleKm * 1.12;
            float rRing3 = arrayScaleKm * 0.48;
            float dR1 = abs(distCenter - rRing1);
            float dR2 = abs(distCenter - rRing2);
            float dR3 = abs(distCenter - rRing3);
            float ang = stSafeAtan(q.y, q.x);
            float tick72 = smoothstep(0.62, 0.97, cos(ang * 72.0));
            float tick12 = smoothstep(0.90, 0.995, cos(ang * 12.0));

            float ringGlow = exp(-dR1 / max(arrayScaleKm * 0.011, 1.0)) * (0.55 + 0.45 * tick72)
                           + exp(-dR2 / max(arrayScaleKm * 0.0065, 1.0)) * (0.35 + 0.65 * tick12)
                           + exp(-dR3 / max(arrayScaleKm * 0.008, 1.0)) * 0.38;

            // 中心巨型奇点风暴眼（收紧半径，外柔内锐绝不烧白整个半球）
            float coreStorm = exp(-distCenter / max(arrayScaleKm * 0.11, 1.0)) * 1.45
                            + exp(-distCenter / max(arrayScaleKm * 0.34, 1.0)) * 0.22;

            vec3 cyanCol = vec3(0.08, 0.92, 1.00);
            vec3 goldCol = vec3(1.00, 0.80, 0.44);
            vec3 whiteCol = vec3(0.95, 0.99, 1.00);

            vec3 sigilGlow = cyanCol * (ringGlow * 0.75 + coreStorm * 0.72)
                           + goldCol * (exp(-dR2 / max(arrayScaleKm * 0.009, 1.0)) * tick12 * 0.85)
                           + whiteCol * (exp(-distCenter / max(arrayScaleKm * 0.030, 1.0)) * 2.15);

            // 7 座星座锚点双圈法阵 + 天文星金×冰青星座连线
            vec2 prevSite = getStarSiteKm(6, arrayScaleKm);
            for (int k = 0; k < 7; k++) {
                vec2 site = getStarSiteKm(k, arrayScaleKm);
                float ds = length(q - site);
                float eyeHalo = exp(-ds / max(arrayScaleKm * 0.075, 1.0)) * 0.92
                              + exp(-abs(ds - arrayScaleKm * 0.105) / max(arrayScaleKm * 0.009, 1.0)) * 0.72;
                float eyeCore = exp(-ds / max(arrayScaleKm * 0.018, 1.0)) * 2.25;
                sigilGlow += cyanCol * eyeHalo + whiteCol * eyeCore;

                float segC = stSegmentDist2D(q, vec2(0.0), site);
                float segN = stSegmentDist2D(q, prevSite, site);
                float lineW = max(arrayScaleKm * 0.0048, 1.0);
                float lRad = exp(-segC / lineW) * 0.38;
                float lRim = exp(-segN / (lineW * 0.82)) * 0.56;
                sigilGlow += mix(cyanCol, goldCol, 0.32) * lRad + goldCol * (lRim * 0.72);
                prevSite = site;
            }

            surfRgb += sigilGlow * orbitalArrayVis * 0.62;
            surfEmit += sigilGlow * orbitalArrayVis * 0.78;
        }
    }

    outSurfEmit = surfEmit;
    return surfRgb;
}

// 7+1 道刺破大气层直入太空的立体轨道光柱（带严格归零边界包络，零硬切盒边！）
vec3 evalOrbitalStarPillars(
    vec3 ro,
    vec3 rd,
    float planetR,
    float maxDepthT,
    float arrayScaleKm,
    float camAltKm,
    float timeSec,
    float pillarSurge,
    float beamPower,
    out vec3 outPillarEmit
) {
    outPillarEmit = vec3(0.0);
    if (beamPower <= 0.005) {
        return vec3(0.0);
    }

    vec3 totalCol = vec3(0.0);
    vec3 totalEmit = vec3(0.0);
    float pillarHeightKm = mix(95.0, 560.0, smoothstep(10.0, 420.0, camAltKm));
    float baseRadScale = mix(0.42, 1.0, smoothstep(8.0, 260.0, camAltKm));

    vec3 coreWhite = vec3(0.96, 0.99, 1.00);
    vec3 cyanSheath = vec3(0.08, 0.90, 1.00);
    vec3 royalOuter = vec3(0.10, 0.42, 1.00);
    vec3 astroGold = vec3(1.00, 0.82, 0.46);

    for (int i = 0; i < 8; i++) {
        vec2 siteKm = (i == 0) ? vec2(0.0) : getStarSiteKm(i - 1, arrayScaleKm);
        vec3 pBase = projectSiteToPlanetSurface(siteKm, planetR);
        vec3 pDir = normalize(pBase);
        float hKm = (i == 0) ? (pillarHeightKm * 1.42) : (pillarHeightKm * (0.80 + 0.26 * stHash11(float(i) * 7.13)));
        vec3 pTop = pBase + pDir * hKm;

        vec3 closest = raySegmentClosest(ro, rd, pBase, pTop);
        float distKm = closest.x;
        float rayT = closest.y;
        float uSeg = closest.z;

        if (rayT <= 0.05 || rayT >= maxDepthT) {
            continue;
        }

        // 由底至顶优雅微收尖，杜绝粗大呆板灯管感
        float taper = mix(1.0, 0.45, uSeg);
        float rCore = ((i == 0) ? (1.45 * baseRadScale + rayT * 0.0018) : (0.95 * baseRadScale + rayT * 0.0012)) * taper;
        float rHalo = rCore * 4.5;
        float maxCut = rHalo * 4.8;
        if (distKm >= maxCut) {
            continue;
        }

        // 严格数学归零包络：到达 maxCut 时平滑归 0.000，100% 根除硬切竖边！
        float radialBound = 1.0 - smoothstep(rHalo * 2.1, maxCut, distKm);

        float core = exp(-stSafePow(distKm / max(rCore, 0.04), 1.9));
        float sheath = exp(-distKm / max(rHalo * 0.46, 0.08));
        float outerGlow = exp(-distKm / max(rHalo * 1.18, 0.15)) * radialBound;

        float topFade = (1.0 - smoothstep(0.55, 1.0, uSeg)) * smoothstep(0.0, 0.02, uSeg + 0.015);
        float wave = 0.78 + 0.22 * sin(uSeg * 28.0 - timeSec * 14.0 + float(i) * 1.7);
        float flareBase = exp(-uSeg * 9.5) * exp(-distKm / max(rHalo * 1.45, 0.2)) * radialBound;

        float weight = (i == 0) ? (1.32 + 0.45 * pillarSurge) : (0.88 * smoothstep(0.10, 0.44, CamForward.w + 0.08));
        vec3 cBeam = coreWhite * (core * 3.8)
                   + cyanSheath * (sheath * 1.18 * wave + flareBase * 1.05) * radialBound
                   + royalOuter * (outerGlow * 0.36)
                   + astroGold * (core * smoothstep(0.88, 0.995, sin(uSeg * 44.0 - timeSec * 18.0)) * 0.42);

        float gain = topFade * weight * beamPower * radialBound;
        totalCol += cBeam * (gain * 0.72);
        totalEmit += cBeam * (gain * 0.82);
    }

    outPillarEmit = totalEmit;
    return totalCol;
}

void main() {
    vec2 uv = texCoord;
    float opacity = stSaturate(CinematicState.x);
    if (opacity <= 0.002) {
        outColor = stSanitize4(texture(Sampler3, uv));
        outEmit = (FrameMeta.z > 0.5) ? stSanitize4(texture(PrevSceneEmit, uv)) : vec4(0.0);
        return;
    }

    float planetR = max(SkyPlanetParams.y, 1000.0);
    float atmoH = max(SkyPlanetParams.z, 20.0);
    int envVariant = int(CinematicState.y + 0.5);
    float seed = CinematicState.z;
    float timeSec = CinematicState.w;
    float s1Prog = stSaturate(CamForward.w);

    float tanHalfFov = max(CamRight.w, 0.20);
    float aspect = max(CamUp.w, 0.50);
    vec2 ndc = uv * 2.0 - 1.0;

    vec3 fwd = normalize(CamForward.xyz);
    vec3 right = normalize(CamRight.xyz);
    vec3 up = normalize(CamUp.xyz);
    vec3 rd = normalize(fwd + right * (ndc.x * aspect * tanHalfFov) + up * (ndc.y * tanHalfFov));

    float angFoot = max(length(dFdx(rd)) + length(dFdy(rd)), 0.00075);

    vec3 sunDir = normalize(SkySunDir.xyz);
    vec3 ro = vec3(CamPosLocalKm.x, planetR + CamPosLocalKm.y, CamPosLocalKm.z);
    float rCam = max(length(ro), planetR + 0.15);
    float camAltKm = rCam - planetR;
    vec3 localUp = ro / rCam;
    float betaH = acos(clamp(planetR / rCam, 0.0, 1.0));

    // 1. 采样 Chapman 球面行星大气 LUT
    vec2 lutUv = evalSkyLutUv(rd, localUp, sunDir, betaH);
    vec4 atmoLut = stSanitize4(texture(Sampler0, lutUv));
    vec3 atmoScatter = max(atmoLut.rgb, vec3(0.0));
    float atmoTrans = clamp(atmoLut.a, 0.0, 1.0);

    // 2. 与行星实体球求交
    vec2 hitPlanet = stIntersectSphere(ro, rd, vec3(0.0), planetR);
    bool hitsPlanet = (hitPlanet.x > 0.0);
    float planetT = hitsPlanet ? hitPlanet.x : 1.0e8;

    float arrayScaleKm = max(StarSiteD.z, 180.0);
    float beamPower = stSaturate(StarSiteD.w);
    float pillarSurge = stSaturate(CinematicBlend.z);

    // 3. 底层天体：命中行星 → 晨昏线高精星球与极夜七星阵；未命中 → 纯深空暗尘银河 + 太阳日珥 + 锐利大气临边
    vec3 baseCol = vec3(0.0);
    vec3 baseEmit = vec3(0.0);

    if (hitsPlanet) {
        vec3 pSurf = ro + rd * hitPlanet.x;
        vec3 surfEmit = vec3(0.0);
        vec3 surfCol = evalPlanetSurface(
            pSurf, rd, planetR, sunDir, envVariant, timeSec, seed, camAltKm, s1Prog, arrayScaleKm, beamPower, surfEmit
        );
        // 严格收紧暗面大气雾叠加与菲涅耳弧度（pow 5.5），令平流层前景云海与海洋极度通透深邃，仅地平临边绽放瑞利蓝光！
        vec3 nSurf = normalize(pSurf);
        float surfDay = smoothstep(-0.16, 0.26, dot(nSurf, sunDir));
        float ndv = max(dot(nSurf, -rd), 0.0);
        float rimFresnel = stSafePow(1.0 - ndv, 5.5);
        float atmoMix = mix(0.06 + 0.48 * rimFresnel, 0.90, surfDay);
        vec3 surfRim = mix(vec3(0.03, 0.30, 0.92), vec3(0.48, 0.90, 1.00), surfDay) * (rimFresnel * (0.14 + 0.58 * surfDay));
        baseCol = surfCol * mix(1.0, atmoTrans, atmoMix * 0.65) + atmoScatter * atmoMix + surfRim;
        baseEmit = surfEmit * (0.62 + 0.38 * atmoTrans) + surfRim * (0.18 * surfDay);
    } else {
        vec3 starEmit = vec3(0.0);
        vec3 spaceCol = evalPureDeepSpace(rd, timeSec, angFoot, seed, starEmit);
        vec3 sunEmit = vec3(0.0);
        vec3 sunCol = evalSolarDiscAndGlint(rd, sunDir, angFoot, atmoTrans, sunEmit);

        // 高空轨道解析瑞利大气临边（超细刀锋蓝弧 + 右上太阳切线米氏耀斑！）
        float elev = asin(clamp(dot(rd, localUp), -1.0, 1.0));
        float alphaLimb = max(elev + betaH, 0.0);
        float limbAngularW = max(atmoH / max(rCam, 1.0) * 1.05, 0.0065);
        float orbFactor = smoothstep(24.0, 220.0, camAltKm);
        float limbArc = exp(-alphaLimb / max(limbAngularW * 0.36, 0.0022)) * orbFactor;
        float cosSun = dot(rd, sunDir);
        float sunLimbBoost = 0.16 + 1.85 * stSafePow(0.5 + 0.5 * cosSun, 3.6);
        vec3 limbCol = mix(vec3(0.04, 0.38, 1.00), vec3(0.46, 0.92, 1.00), stSaturate(limbArc * 1.1))
                     * (limbArc * sunLimbBoost * 0.85);
        float crepuscularArc = exp(-alphaLimb / max(limbAngularW * 0.14, 0.0014))
                             * stSafePow(max(cosSun, 0.0), 8.0) * orbFactor;
        vec3 crepuscularCol = vec3(0.84, 0.96, 1.00) * (crepuscularArc * 2.85);

        baseCol = (spaceCol + sunCol) * atmoTrans + atmoScatter + limbCol + crepuscularCol;
        baseEmit = (starEmit + sunEmit) * atmoTrans + crepuscularCol * 0.85 + limbCol * 0.24;
    }

    // 4. 末地变体专属：斜贯银幕的土星级冰晶星环（真前后深度遮挡与星球本影截断）
    if (envVariant == 3) {
        vec3 ringEmit = vec3(0.0);
        vec4 ring = evalPlanetaryRings(ro, rd, planetR, sunDir, timeSec, planetT, ringEmit);
        if (ring.a > 0.002) {
            baseCol = baseCol * (1.0 - ring.a) + ring.rgb * ring.a;
            baseEmit = baseEmit * (1.0 - ring.a * 0.45) + ringEmit;
        }
    }

    // 5. 7+1 道刺破大气层的立体轨道星柱（完整被行星深度遮挡、零硬切盒边！）
    vec3 pillarEmit = vec3(0.0);
    vec3 pillarCol = evalOrbitalStarPillars(
        ro, rd, planetR, planetT, arrayScaleKm, camAltKm, timeSec, pillarSurge, beamPower, pillarEmit
    );
    baseCol += pillarCol;
    baseEmit += pillarEmit;

    // 6. 低空 3 八度 Beer-Powder 极夜超级单体破云球壳云海
    float bn = stBlueNoise(Sampler1, gl_FragCoord.xy, FrameMeta.x).r;
    int cloudSteps = clamp(int(FrameMeta.y + 0.5), 12, 28);
    vec3 cloudEmit = vec3(0.0);
    vec4 cloudDeck = traceBreakCloudDeck(
        ro, rd, planetR, camAltKm, sunDir, envVariant, cloudSteps, bn, timeSec, seed, pillarSurge, cloudEmit
    );
    baseCol = baseCol * cloudDeck.a + cloudDeck.rgb;
    baseEmit = baseEmit * (0.35 + 0.65 * cloudDeck.a) + cloudEmit;

    // 7. 破云穿顶瞬间纯净微雾涌动（严格约束在低空穿云 0.2s 刹那的边缘薄纱，彻底杜绝悬浮灰斑！）
    float breakBurst = stSaturate(CinematicBlend.y);
    if (breakBurst > 0.01) {
        vec2 centered = (uv - 0.5) * vec2(aspect, 1.0);
        float rScr = length(centered);
        float dShock = (rScr - 0.48) / 0.26;
        float ringShock = exp(-(dShock * dShock)) * smoothstep(0.18, 0.55, rScr);
        vec3 cloudSpray = vec3(0.28, 0.78, 1.00) * (breakBurst * ringShock * 0.14);
        baseCol += cloudSpray;
        baseEmit += cloudSpray * 0.35;
    }

    // 7b. Step 8.2 一镜到底曲率拉弓（精修版）：严保星球与深空极夜纯度，仅在视野外缘拉出平滑无截断的纤细切伦科夫加速星丝
    float warpPull = stSaturate(CamPosLocalKm.w);
    if (warpPull > 0.004) {
        vec2 sc = (uv - 0.5) * vec2(aspect, 1.0);
        float sr = length(sc);
        vec2 sDir = (sr > 1.0e-4) ? (sc / sr) : vec2(1.0, 0.0);
        float sLog = log(max(sr, 0.03));
        float sAng = stSafeAtan(sDir.y, sDir.x);

        // 平滑双层无硬截断纤维星丝（每条星丝带独立平滑高斯前后尾，彻底消除扇形矩形切块！）
        float secF = fract(sAng * (1.0 / ST_TAU)) * 128.0;
        float secIdx = mod(floor(secF), 128.0);
        float secLoc = fract(secF) - 0.5;
        float zCoord = sLog * 1.45 - timeSec * 2.4;
        float zCell = floor(zCoord);
        float zLoc = fract(zCoord);
        vec3 sRnd = stHash33(vec3(secIdx, zCell, 17.3 + seed * 9.0));
        float zHead = 0.30 + 0.42 * sRnd.y;
        float dZ = zLoc - zHead;
        float zSmooth = exp(-dZ * dZ * 18.0) * smoothstep(0.02, 0.16, zLoc) * (1.0 - smoothstep(0.84, 0.98, zLoc));
        float fineStreak = step(0.66, sRnd.x) * exp(-secLoc * secLoc * 380.0) * zSmooth;

        // 严格避开中央星球本体（只在画框外周 sr > 0.36 渐显），保持 S1 极夜深空通透层次
        // 注意：softFil 使用连续色值绝不乘逐扇区随机的 sRnd.z，100% 根除扇形硬块！
        float outerEnv = smoothstep(0.34, 0.84, sr);
        vec4 wNoise = texture(Noise3D, vec3(sDir * 1.45 + 0.5, fract(sLog * 0.72 - timeSec * 1.1 + seed)));
        float softFil = stSafePow(1.0 - abs(wNoise.b * 2.0 - 1.0), 5.4) * outerEnv * 0.20;

        vec3 streakCol = mix(vec3(0.14, 0.86, 1.00), vec3(0.96, 0.99, 1.00), stSaturate(sRnd.z * 0.82));
        vec3 filCol = vec3(0.08, 0.54, 0.94);
        float pPow = warpPull * warpPull;
        vec3 pullGlow = (streakCol * (fineStreak * outerEnv * 2.05) + filCol * softFil) * pPow;
        baseCol += pullGlow * 0.85;
        baseEmit += pullGlow * 1.10;
    }

    // 8. 应用零 Compute Shader 顶点级 7-tap 物理自动曝光 vExposure
    vec3 exposedCol = max(stSanitize(baseCol), vec3(0.0)) * vExposure;
    vec3 exposedEmit = max(stSanitize(baseEmit), vec3(0.0)) * mix(1.0, vExposure, 0.60);

    // 9. 浦肯野夜视蓝移（Purkinje / Scotopic Shift）
    float luma = stLuma(exposedCol);
    float scotopicMask = vScotopic * (1.0 - smoothstep(0.03, 0.36, luma));
    vec3 rodTint = vec3(0.66, 0.94, 1.24) * max(dot(exposedCol, vec3(0.08, 0.56, 0.36)), 0.0);
    exposedCol = mix(exposedCol, mix(exposedCol, rodTint, 0.45), scotopicMask * 0.58);

    // 轻度电影四周暗角，收束焦点于星球新月弧与七星光柱
    vec2 vigP = uv - 0.5;
    float vig = 1.0 - smoothstep(0.30, 0.88, dot(vigP, vigP) * 1.38) * 0.26;
    exposedCol *= vig;

    // 10. 淡入/淡出交叉融合
    if (CinematicBlend.x > 0.5 && opacity < 0.999) {
        vec3 worldCol = max(stSanitize(texture(Sampler3, uv).rgb), vec3(0.0));
        vec3 worldEmit = (FrameMeta.z > 0.5) ? max(stSanitize(texture(PrevSceneEmit, uv).rgb), vec3(0.0)) : vec4(0.0).rgb;
        float dip = sin(opacity * ST_PI) * 0.38;
        vec3 blendedWorld = worldCol * (1.0 - dip);
        exposedCol = mix(blendedWorld, exposedCol, opacity);
        exposedEmit = mix(worldEmit * (1.0 - dip), exposedEmit, opacity);
    }

    outColor = vec4(max(stSanitize(exposedCol), vec3(0.0)), 1.0);
    outEmit = vec4(max(stSanitize(exposedEmit), vec3(0.0)), 1.0);
}
