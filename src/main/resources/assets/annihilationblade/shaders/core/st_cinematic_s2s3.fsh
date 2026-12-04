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
#moj_import <annihilationblade:st_relativity.glsl>

// =================================================================================================
// 星穹引擎 Step 8.2（Round 2 电影大师级精雕版）：SA 2.4s 导演过场 S2 + S3 主镜头
//   - S2（超光速相对论光行差跃迁）：
//       1. 极夜天鹅绒深空底幕 + 针尖切伦科夫前向头灯锥（彻底消除中心灰白雾与拉伸洗白）；
//       2. 零接缝 3D 圆柱对数极坐标深邃皇家蓝/冰青体积星海 + 最外翼克制物理多普勒红移琥珀金赤尾流；
//       3. 超纤细 144 刻度阿尔库别瑞曲率测地环 + S2→S3 刀锋级爱因斯坦奇点捕获细环；
//   - S3（《星际穿越》卡冈图雅级低仰角翻折史瓦西黑洞 × 瑞士天文星盘级外置刻度环 × 零噪点双极喷流）：
//       1. 80~112 步 2D 共面 Binet RK4 + 低仰角侧视双拱翻折吸积盘（高反差暗尘沟 × 炽热等离子磁丝）；
//       2. 强相对论多普勒左右非对称聚束（迎面炽白切伦科夫冰青耀眼 × 背离深沉天文星金暗赤）；
//       3. 精确解析喷流包围圆柱紧致 24 步双股螺旋 MHD 体积喷流（彻底根除长步距胡椒盐噪点）；
//       4. 极细双层外置中空天文刻度环（12 宫锐利星金针刻度 + 72 细刻度 + 7 星座星标，真前后深度遮挡）；
//       5. 4 维度显著视觉区分（主世界深空金青 / 洞穴高压晶蓝 / 下界炽金熔流 / 末地冰晶白蓝）。
// =================================================================================================

uniform sampler2D Sampler0;      // 64×64 Void-and-Cluster 蓝噪声
uniform sampler2D Sampler1;      // 256×1 普朗克×CIE 物理黑体 LUT
uniform sampler2D Sampler2;      // 256² 带完整硬件 Mipmap 4 通道吸积盘脊噪声 (DiskNoiseTex)
uniform sampler2D Sampler3;      // 过渡源颜色（S1→S2 期为 S1 输出，S3→实景期为实时世界场景）
uniform sampler3D Noise3D;       // GL_TEXTURE12: 64³ 体积 Curl 噪声
uniform sampler2D PrevSceneEmit; // GL_TEXTURE13: 过渡源纯自发光累积

uniform vec2 OutSize;
uniform vec4 FrameMeta;      // x=frameIdx, y=bhSteps(80/96/112), z=hasPrevEmit(>0.5), w=diskSubSamples(12/16/20)
uniform vec4 CamRight;       // xyz=虚拟相机右基, w=tanHalfFov
uniform vec4 CamUp;          // xyz=虚拟相机上基, w=aspect
uniform vec4 CamForward;     // xyz=虚拟相机前基, w=totalProgress(0..1)
uniform vec4 CinematicState; // x=opacity(0..1), y=envVariant(0..3), z=seed01, w=timeSec
uniform vec4 CinematicBlend; // x=blendMode(0=全过场, 1=S1→S2拉伸溶解, 2=S3→实景交接), y=s1Blend(0..1), z=bladePhase(0..1), w=handoffFlash(0..1)
uniform vec4 WarpParams;     // x=s2Weight(0..1), y=beta(0..0.94), z=warpTravelPhase, w=capturePull(0..1)
uniform vec4 BhPose;         // xyz=虚拟相机相对黑洞中心位置(以基准半径 R=1 计), w=s3Weight(0..1)
uniform vec4 BhAxis;         // xyz=黑洞吸积盘法向/喷流主轴(归一化), w=ringTiltRad
uniform vec4 BhDiveMeta;     // x=bhAwaken(0..1), y=bhDive(0..1), z=ringUnlock(0..1), w=jetSurge(0..1)
uniform vec4 RingSitesA;     // 星座 0..3 在天文刻度环上的角位(rad)
uniform vec4 RingSitesB;     // xyz=星座 4..6 角位(rad), w=cameraSpeedBeta(0..0.48 俯冲相对论谱移)

in vec2 texCoord;
flat in float vExposure;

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
    float curl0 = texture(Noise3D, vec3(uv0.x, uv0.y, zVol)).a;
    float curl1 = texture(Noise3D, vec3(uv1.x, uv1.y, zVol)).a;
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
        vec3 astroGold  = vec3(1.000, 0.720, 0.260);
        vec3 deepBronze = vec3(0.760, 0.340, 0.080);
        vec3 stellarBlue = mix(deepCobalt, brightCyan, stSaturate(ntTemp * 0.78 + filaments * 0.46));
        vec3 warmWing = mix(deepBronze, astroGold, stSaturate(filaments * 0.85 + hotKnots * 0.60));
        // 迎面蓝移侧鲜明切伦科夫冰青，背离红移侧深邃天文星金暖光，消除平淡灰白色！
        float blueMix = smoothstep(0.86, 1.55, gDoppler) * (0.62 + 0.30 * ntTemp);
        float goldMix = smoothstep(1.06, 0.54, gDoppler) * (0.48 + 0.38 * smoothstep(0.18, 0.82, filaments + hotKnots * 0.5));
        bbCol = mix(physBb, stellarBlue, blueMix);
        bbCol = mix(bbCol, warmWing, goldMix);
        bbCol = mix(bbCol, vec3(0.97, 0.99, 1.00), smoothstep(1.38, 2.28, gTotal) * (0.46 + 0.44 * filaments));
    }

    float density = radialEnv * (0.20 + 1.90 * structure);
    float tau = density * stepWeight * 2.25;
    // 电影平衡相对论多普勒聚束指数 g^2.18：迎面侧流光炽耀、赤道前景带扎实浑厚真实遮挡背后光子环、背离双拱星金层次分明！
    float dopplerPower = stSafePow(gTotal, 2.18);
    float rawRadiant = density * dopplerPower * (0.30 + 1.98 * filaments + 1.02 * hotKnots) * energy * stepWeight;

    outMainCol = bbCol * (rawRadiant * 0.68);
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
        float uq = (float(q) + fract(blueJitter + float(q) * 0.61803399)) * invSub;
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
                vec4 n3 = texture(Noise3D, nPos);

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

void evalCinematicBlackHole(
    vec3 rdRaw,
    float dbPixel,
    float basePixAng,
    vec4 bn,
    float timeSec,
    float seed,
    float bladePhase,
    int envVariant,
    out vec3 outBhCol,
    out vec3 outBhEmit
) {
    vec3 relCam = BhPose.xyz;
    float camDist = max(length(relCam), 0.35);
    float rs = 0.285;
    float innerR = rs * 2.15;  // 0.613（自旋黑洞顺行 ISCO，紧贴视界边缘无空洞断层，呈现经典卡冈图雅上下双拱！）
    float outerR = 3.45;       // 宽阔宏伟卡冈图雅电影吸积盘
    float lensR = 9.00;        // 超大透镜球零外边界折痕

    vec3 ringNormal = normalize(length(BhAxis.xyz) > 1.0e-4 ? BhAxis.xyz : vec3(0.22, 0.95, 0.18));
    vec3 ringU;
    vec3 ringV;
    stSafeOrthoBasis(ringNormal, ringU, ringV);

    float bhAwaken = stSaturate(BhDiveMeta.x);
    float bhDive = stSaturate(BhDiveMeta.y);
    float ringUnlock = stSaturate(BhDiveMeta.z);
    float jetSurge = max(BhDiveMeta.w, 0.0);
    float camDiveBeta = clamp(RingSitesB.w, 0.0, 0.48);

    float energy = (0.50 + 0.92 * bhAwaken + 0.36 * bhDive);

    vec3 rayStart = relCam;
    vec3 rayDir = rdRaw;
    float r0 = camDist;
    float insideLensBlend = 0.0;
    float obsDopplerG = 1.0;

    vec2 lensHit = stIntersectSphere(relCam, rdRaw, vec3(0.0), lensR);
    bool enteredLens = (lensHit.y > 0.0);
    bool captured = false;

    vec3 diskMainCol = vec3(0.0);
    vec3 diskSymEmit = vec3(0.0);
    float diskTrans = 1.0;
    float frontDiskTrans = 1.0;
    float bestHitT = 1.0e6;
    float minRadiusVisited = 1.0e6;
    float totalPhiTurned = 0.0;
    float impactB = length(cross(relCam, rdRaw));
    vec3 exitDir = rdRaw;

    if (enteredLens) {
        if (r0 < lensR) {
            insideLensBlend = smoothstep(lensR, rs * 2.2, r0);
            vec3 radialUnit = rayStart / max(r0, 1.0e-4);
            vec3 coordDir = stStaticToCoordDir(rayDir, radialUnit, r0, rs);
            rayDir = normalize(mix(rayDir, coordDir, insideLensBlend * 0.35));

            if (camDiveBeta > 0.005) {
                vec3 diveVelDir = normalize(-relCam);
                float effBeta = camDiveBeta * (0.25 + 0.75 * insideLensBlend);
                rayDir = stAberrationDir(rayDir, diveVelDir, effBeta * 0.45);
                float obsGamma = inversesqrt(max(1.0 - effBeta * effBeta, 0.08));
                obsDopplerG = clamp(obsGamma * (1.0 + effBeta * dot(diveVelDir, rdRaw)), 0.58, 1.80);
            }
        } else if (lensHit.x > 0.0) {
            vec3 entryRel = relCam + rdRaw * lensHit.x;
            rayDir = stFiniteSegmentDeflect(rayStart, rdRaw, rs, r0, lensR, false);
            rayStart = entryRel;
        }

        StBinetOrbit orb = stInitBinetOrbit(rayStart, rayDir, rs);
        impactB = orb.b;
        captured = !orb.valid;

        int cfgSteps = clamp(int(FrameMeta.y + 0.5), 64, 112);
        int diskSubBudget = clamp(int(FrameMeta.w + 0.5), 10, 20);
        float baseDphi = (cfgSteps >= 104) ? 0.056 : ((cfgSteps >= 88) ? 0.070 : 0.088);

        float u = orb.u;
        float du = orb.du;
        float phi = orb.phi;
        float uHorizon = 1.0 / max(rs * 1.006, 1.0e-4);
        float uEscape = 1.0 / max(lensR * 1.04, 1.0);

        if (captured) {
            float rPlunge0 = length(rayStart);
            if (rPlunge0 > rs * 1.001) {
                vec3 capPos = (rayStart / rPlunge0) * (rs * 1.02);
                integrateCineDiskSegment(
                    rayStart, capPos, rayDir, ringU, ringV, ringNormal,
                    rs, innerR, outerR, energy, timeSec, bladePhase, envVariant, bn.g, diskSubBudget, true,
                    diskMainCol, diskSymEmit, diskTrans, frontDiskTrans, bestHitT, relCam
                );
                bestHitT = min(bestHitT, max(0.20, length(capPos - relCam)));
            } else {
                bestHitT = 0.20;
            }
        } else {
            vec3 pPrev = stBinetPos(orb, max(u, 1.0e-5), phi);
            minRadiusVisited = min(minRadiusVisited, length(pPrev));
            float firstJitter = 0.88 + 0.24 * bn.r;
            bool ended = false;
            int stepsDone = 0;

            for (int step = 0; step < 112; step++) {
                if (step >= cfgSteps) {
                    break;
                }
                stepsDone++;
                float duLimit = (0.30 * max(u, 1.0 / lensR) + 0.04 / rs) / max(abs(du), 1.0e-4);
                float dphi = min(stBinetAdaptiveDphi(u, rs, baseDphi), max(0.012, duLimit)) * (step == 0 ? firstJitter : 1.0);
                float uPrev = u;
                float duPrev = du;
                float phiPrev = phi;

                stBinetStep(u, du, rs, dphi);
                phi += dphi;
                totalPhiTurned = phi;

                if (u >= uHorizon) {
                    captured = true;
                    vec3 capPos = stBinetPos(orb, uHorizon, phi);
                    vec3 capSegDir = stBinetDir(orb, max(0.5 * (uPrev + uHorizon), 1.0e-5), 0.5 * (duPrev + du), 0.5 * (phiPrev + phi));
                    integrateCineDiskSegment(
                        pPrev, capPos, capSegDir, ringU, ringV, ringNormal,
                        rs, innerR, outerR, energy, timeSec, bladePhase, envVariant, bn.g, diskSubBudget, true,
                        diskMainCol, diskSymEmit, diskTrans, frontDiskTrans, bestHitT, relCam
                    );
                    bestHitT = min(bestHitT, max(0.20, length(capPos - relCam)));
                    ended = true;
                    break;
                }

                vec3 pCur = stBinetPos(orb, max(u, 1.0e-5), phi);
                minRadiusVisited = min(minRadiusVisited, length(pCur));

                vec3 segDir = stBinetDir(orb, max(0.5 * (uPrev + u), 1.0e-5), 0.5 * (duPrev + du), 0.5 * (phiPrev + phi));
                bool inwardLeg = (duPrev > 0.0) || (du > 0.0);
                integrateCineDiskSegment(
                    pPrev, pCur, segDir, ringU, ringV, ringNormal,
                    rs, innerR, outerR, energy, timeSec, bladePhase, envVariant, bn.g, diskSubBudget, inwardLeg,
                    diskMainCol, diskSymEmit, diskTrans, frontDiskTrans, bestHitT, relCam
                );

                pPrev = pCur;
                if (u <= uEscape && du < 0.0) {
                    ended = true;
                    break;
                }
                if (phi > ST_TAU * 2.4) {
                    captured = true;
                    bestHitT = min(bestHitT, max(0.25, camDist - rs * 1.15));
                    ended = true;
                    break;
                }
            }

            if (!ended && stepsDone >= cfgSteps && u > 1.0 / (rs * 2.2) && du > 0.0) {
                captured = true;
                bestHitT = min(bestHitT, max(0.25, camDist - rs * 1.15));
            }

            if (!captured) {
                vec3 escRelCenter = stBinetPos(orb, max(u, 1.0e-5), phi);
                vec3 rawExit = stBinetDir(orb, max(u, 1.0e-5), du, phi);
                exitDir = stFiniteSegmentDeflect(escRelCenter, rawExit, rs, 1.0e5, max(length(escRelCenter), lensR), true);
            }
        }
    }

    // 背景深空银河 + 爱因斯坦透镜展宽星弧（视界核心绝对纯粹漆黑，光子环与视界严格同心对齐！）
    vec3 bgCol = vec3(0.0);
    vec3 bgEmit = vec3(0.0);
    float bcShadow = 2.59807621 * rs;
    if (!captured) {
        float lensStretch = 1.0 + totalPhiTurned * 0.65;
        vec3 spEmit = vec3(0.0);
        vec3 spCol = evalPureDeepSpaceS23(exitDir, timeSec, clamp(basePixAng * lensStretch, basePixAng, 0.12), seed, envVariant, spEmit);
        if (abs(obsDopplerG - 1.0) > 0.02) {
            spCol = mix(spCol, stDopplerSpectralShift3Band(spCol, obsDopplerG), 0.42);
        }
        float aaW = max(1.15 * dbPixel, 0.014 * rs);
        float edgeAA = enteredLens ? (1.0 - smoothstep(bcShadow - 0.15 * aaW, bcShadow + aaW, impactB)) : 0.0;
        float vis = (1.0 - edgeAA * 0.96) * (0.12 + 0.88 * diskTrans);
        bgCol = spCol * vis;
        bgEmit = spEmit * vis;
    }

    // fwidth(b) 通量守恒双层极细光子亚环（严格基于 orb.b，杜绝偏心重影环！）
    vec3 photonRingEmit = vec3(0.0);
    if (enteredLens) {
        float dwellGate = smoothstep(2.35 * rs, 1.54 * rs, minRadiusVisited) + smoothstep(1.45, 2.70, totalPhiTurned) * 0.65;
        vec3 toCenter = -relCam;
        vec3 rOffset = rdRaw * dot(toCenter, rdRaw) - toCenter;
        vec3 sideVec = normalize(cross(ringNormal, normalize(toCenter + vec3(1.0e-4))));
        float asymSign = dot(normalize(rOffset + vec3(1.0e-4)), sideVec);
        float dopplerAsym = mix(0.58, 1.88, stSaturate(0.5 + 0.5 * asymSign));

        // 真实物理前后遮挡：光子球位于前景赤道吸积盘之后，严格乘以入站透射率 frontDiskTrans！
        // 纤细如发的相对论微芒仅轻吻未被前景赤道光带遮蔽的视界轮廓，100% 根除悬空粗白环错觉！
        float prGlow = stPhotonRingFluxConserved(impactB, dbPixel, rs, dwellGate, dopplerAsym) * frontDiskTrans * frontDiskTrans;
        if (prGlow > 0.002) {
            vec3 bbRing = stSampleBlackbodyLut(Sampler1, mix(7800.0, 24000.0, stSaturate(0.5 + 0.5 * asymSign)));
            vec3 irid = stThinFilmIridescence(stSaturate(abs(impactB - bcShadow) / max(rs * 0.22, 0.04)), 490.0 + 110.0 * sin(timeSec * 1.4));
            photonRingEmit = mix(bbRing, irid, 0.14) * (prGlow * energy * 0.62);
            if (prGlow > 0.08) {
                bestHitT = min(bestHitT, max(0.25, camDist - rs * 1.8));
            }
        }
    }

    // 外置瑞士天文星盘级双层超细刻度环（使用与黑洞同源的偏转视线，保证近距离俯冲零错位）
    vec3 astroRingCol;
    vec3 astroRingEmit;
    evalAstroScaleRings(
        relCam, rayDir, ringNormal, ringU, ringV, BhAxis.w,
        ringUnlock, timeSec, basePixAng, captured, bestHitT, diskTrans, envVariant,
        astroRingCol, astroRingEmit
    );

    // 紧致圆柱 24 步双股螺旋 MHD 相对论双极喷流（丝滑零颗粒、严保事件视界中心绝对纯粹！）
    vec3 jetCol;
    vec3 jetEmit;
    evalDiveBipolarJet(
        relCam, rayDir, ringNormal, ringU, ringV,
        jetSurge * (0.45 + 0.55 * bhAwaken), bhDive, timeSec, bn.b,
        captured, bestHitT, envVariant,
        jetCol, jetEmit
    );

    // 俯冲高速掠过感：严格限制在画面最外缘（sr > 0.44），绝对不污染中心事件视界与吸积盘！
    vec3 diveStreaks = vec3(0.0);
    if (bhDive > 0.42 && !captured) {
        vec2 sc = (texCoord - 0.5) * vec2(max(CamUp.w, 1.0), 1.0);
        float sr = length(sc);
        float sang = stSafeAtan(sc.y, sc.x);
        float dCore, dTail, dHash;
        evalStarStreakLayer(sang, sr, log(max(sr, 0.08)), timeSec * 4.2, 108.0, 2.2, 57.1 + seed * 19.0, 260.0, 1.35, dCore, dTail, dHash);
        float diveMask = smoothstep(0.42, 0.96, bhDive) * smoothstep(0.42, 0.82, sr);
        vec3 sTint = mix(vec3(0.16, 0.90, 1.00), vec3(0.96, 0.99, 1.00), dHash);
        diveStreaks = sTint * ((dTail * 0.48 + dCore * 2.1) * diveMask);
    }

    outBhCol = bgCol + diskMainCol + photonRingEmit * 0.60 + astroRingCol + jetCol + diveStreaks * 0.70;
    outBhEmit = bgEmit + diskSymEmit + photonRingEmit * 1.05 + astroRingEmit + jetEmit + diveStreaks * 1.05;
}

void main() {
    vec2 uv = texCoord;
    float opacity = stSaturate(CinematicState.x);

    // ── 一致控制流顶层求取全部屏幕导数（100% 遵守 OpenGL 3.2 / GLSL 150 无 UB 红线） ──
    float tanHalfFov = max(CamRight.w, 0.22);
    float aspect = max(CamUp.w, 0.50);
    vec2 ndc = uv * 2.0 - 1.0;

    vec3 fwd = normalize(CamForward.xyz);
    vec3 right = normalize(CamRight.xyz);
    vec3 up = normalize(CamUp.xyz);
    vec3 rd = normalize(fwd + right * (ndc.x * aspect * tanHalfFov) + up * (ndc.y * tanHalfFov));

    float angFoot = max(length(dFdx(rd)) + length(dFdy(rd)), 0.00075);
    float rawImpactB = length(cross(BhPose.xyz, rd));
    float dbPixel = max(fwidth(rawImpactB), 1.0e-4);
    float basePixAng = clamp(max(length(dFdx(rd)), length(dFdy(rd))), 0.0005, 0.04);

    if (opacity <= 0.002) {
        outColor = stSanitize4(texture(Sampler3, uv));
        outEmit = (FrameMeta.z > 0.5) ? stSanitize4(texture(PrevSceneEmit, uv)) : vec4(0.0);
        return;
    }

    int envVariant = int(CinematicState.y + 0.5);
    float seed = CinematicState.z;
    float timeSec = CinematicState.w;
    float bladePhase = stSaturate(CinematicBlend.z);
    float s2W = stSaturate(WarpParams.x);
    float s3W = stSaturate(BhPose.w);
    vec4 bn = stBlueNoise(Sampler0, gl_FragCoord.xy, FrameMeta.x);

    vec3 accCol = vec3(0.0);
    vec3 accEmit = vec3(0.0);

    if (s2W > 0.002) {
        vec3 wCol;
        vec3 wEmit;
        evalRelativisticWarp(
            uv, rd, right, up, fwd, angFoot,
            WarpParams.y, WarpParams.z, WarpParams.w, timeSec, seed, envVariant,
            wCol, wEmit
        );
        accCol += wCol * s2W;
        accEmit += wEmit * s2W;
    }

    if (s3W > 0.002) {
        vec3 bCol;
        vec3 bEmit;
        evalCinematicBlackHole(
            rd, dbPixel, basePixAng, bn, timeSec, seed, bladePhase, envVariant,
            bCol, bEmit
        );
        accCol += bCol * s3W;
        accEmit += bEmit * s3W;
    }

    vec3 exposedCol = max(stSanitize(accCol), vec3(0.0)) * vExposure;
    vec3 exposedEmit = max(stSanitize(accEmit), vec3(0.0)) * mix(1.0, vExposure, 0.60);

    vec2 vigP = uv - 0.5;
    float vig = 1.0 - smoothstep(0.32, 0.90, dot(vigP, vigP) * 1.32) * 0.24;
    exposedCol *= vig;

    float handoffFlash = stSaturate(CinematicBlend.w);
    if (handoffFlash > 0.002) {
        float cGlow = exp(-dot(vigP, vigP) * 5.2);
        vec3 fCol = mix(vec3(0.24, 0.88, 1.00), vec3(0.96, 0.99, 1.00), cGlow) * (handoffFlash * (0.28 + 0.65 * cGlow));
        exposedCol += fCol;
        exposedEmit += fCol * 1.15;
    }

    if (CinematicBlend.x > 1.5 && opacity < 0.999) {
        vec3 worldCol = max(stSanitize(texture(Sampler3, uv).rgb), vec3(0.0));
        vec3 worldEmit = (FrameMeta.z > 0.5) ? max(stSanitize(texture(PrevSceneEmit, uv).rgb), vec3(0.0)) : vec3(0.0);
        float velvetDip = sin(opacity * ST_PI) * 0.44;
        float wLuma = stLuma(worldCol);
        float hiProtect = smoothstep(0.38, 1.35, wLuma);
        vec3 blendedWorld = worldCol * mix(1.0 - velvetDip, 1.0 - velvetDip * 0.18, hiProtect);
        exposedCol = mix(blendedWorld, exposedCol, opacity);
        exposedEmit = mix(worldEmit * (1.0 - velvetDip * 0.25), exposedEmit, opacity);
    }

    outColor = vec4(max(stSanitize(exposedCol), vec3(0.0)), 1.0);
    outEmit = vec4(max(stSanitize(exposedEmit), vec3(0.0)), 1.0);
}
