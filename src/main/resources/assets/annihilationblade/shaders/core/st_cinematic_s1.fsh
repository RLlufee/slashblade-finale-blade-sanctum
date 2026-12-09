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
#moj_import <annihilationblade:st_optics_cosmic.glsl>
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
uniform sampler2D Sampler4;      // 3072×1536 实拍 360° 银河全景 (milky_way_pano.jpg)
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


#moj_import <annihilationblade:st_cinematic_s1_world.glsl>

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
    vec4 tBig = textureLod(Noise3D, sc * 0.35 + vec3(0.5), 0.0);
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
        vec4 cMacro = textureLod(Noise3D, cBase * 0.34 + vec3(0.5), 0.0);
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

            // 7 座星座锚点双圈法阵 + Step 9.6 按北斗次序逐颗点火与星金连线铺展
            vec2 prevSite = getStarSiteKm(6, arrayScaleKm);
            for (int k = 0; k < 7; k++) {
                vec2 site = getStarSiteKm(k, arrayScaleKm);
                float fk = float(k);
                float starFire = smoothstep(0.14 + fk * 0.072, 0.23 + fk * 0.072, s1Prog);
                float flashT = smoothstep(0.14 + fk * 0.072, 0.21 + fk * 0.072, s1Prog)
                             * (1.0 - smoothstep(0.21 + fk * 0.072, 0.34 + fk * 0.072, s1Prog));
                float ds = length(q - site);
                float eyeHalo = exp(-ds / max(arrayScaleKm * 0.078, 1.0)) * (0.28 + 0.85 * starFire)
                              + exp(-abs(ds - arrayScaleKm * (0.105 + 0.065 * flashT)) / max(arrayScaleKm * 0.009, 1.0)) * (0.22 + 0.95 * starFire + 0.85 * flashT);
                float eyeCore = exp(-ds / max(arrayScaleKm * 0.019, 1.0)) * (0.30 + 2.45 * starFire + 1.80 * flashT);
                sigilGlow += cyanCol * eyeHalo + whiteCol * eyeCore;

                float segC = stSegmentDist2D(q, vec2(0.0), site);
                float segN = stSegmentDist2D(q, prevSite, site);
                float lineW = max(arrayScaleKm * 0.0048, 1.0);
                float lRad = exp(-segC / lineW) * 0.44 * starFire;
                float prevFire = (k == 0) ? smoothstep(0.56, 0.68, s1Prog) : smoothstep(0.14 + (fk - 1.0) * 0.072, 0.25 + (fk - 1.0) * 0.072, s1Prog);
                float lRim = exp(-segN / (lineW * 0.82)) * 0.64 * min(starFire, prevFire);
                sigilGlow += mix(cyanCol, goldCol, 0.32) * lRad + goldCol * (lRim * 0.82);
                prevSite = site;
            }

            surfRgb += sigilGlow * orbitalArrayVis * 0.65;
            surfEmit += sigilGlow * orbitalArrayVis * 0.82;
        }
    }

    // 3. Step 9.6：行星尺度 6 波长薄膜伪真空相变泡（s1Prog 0.70~1.00 自星阵中心横扫暗半球，泡内露出深邃星海！）
    float bubbleProg = smoothstep(0.68, 0.98, s1Prog);
    if (bubbleProg > 0.002 && pSurf.y > 0.0) {
        vec3 polePos = vec3(0.0, planetR, 0.0);
        float chordKm = length(pSurf - polePos);
        float bubR = mix(arrayScaleKm * 0.25, planetR * 0.72, 1.0 - stSafePow(1.0 - bubbleProg, 2.2));
        float insideMask = 1.0 - smoothstep(bubR - arrayScaleKm * 0.14, bubR + arrayScaleKm * 0.03, chordKm);
        float frontDist = abs(chordKm - bubR);
        float frontCore = exp(-frontDist / max(arrayScaleKm * 0.011, 1.0));
        float frontHalo = exp(-frontDist / max(arrayScaleKm * 0.052, 1.0));
        float bubbleFade = smoothstep(0.0, 0.10, bubbleProg) * (1.0 - smoothstep(0.94, 1.0, bubbleProg) * 0.25);

        if (insideMask > 0.002) {
            // 泡内星球表层被伪真空相变剥蚀，直接透出真实 3072×1536 NASA/Hubble 深空银河全景！
            vec3 cosmicDir = normalize(n * 0.55 + rd * 0.45);
            vec3 bubEmit = vec3(0.0);
            vec3 voidSea = evalPureDeepSpace(cosmicDir, timeSec, 0.0014, seed, bubEmit) * 1.15;
            surfRgb = mix(surfRgb, voidSea, insideMask * bubbleFade * 0.94);
            surfEmit = mix(surfEmit, surfEmit * 0.55 + bubEmit * 0.90, insideMask * bubbleFade * 0.85);
        }
        // 纯深空冷钻切伦科夫冰青×皇家蓝×克制星金相变波前（严格零绿偏、零粉紫、刀锋不烧白！）
        float waveAng = stSafeAtan(pSurf.z, pSurf.x);
        float phaseWave = 0.5 + 0.5 * sin(waveAng * 8.0 + timeSec * 2.6 + frontDist * 0.02);
        vec3 pureFront = mix(vec3(0.08, 0.46, 0.98), vec3(0.14, 0.90, 1.00), phaseWave);
        pureFront = mix(pureFront, vec3(1.00, 0.84, 0.46), (envVariant == 3 ? 0.08 : 0.22) * smoothstep(0.65, 1.0, phaseWave));
        vec3 frontGlow = (vec3(0.94, 0.99, 1.00) * (frontCore * 1.55) + pureFront * (frontHalo * 0.58)) * bubbleFade;
        surfRgb += frontGlow * 0.76;
        surfEmit += frontGlow * 0.98;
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
        // Step 9.6：中心主柱先行冲霄，随后 7 座星座光柱按北斗次序逐根射出大气层！
        float s1ProgNow = stSaturate(CamForward.w);
        float siteFire = (i == 0)
            ? smoothstep(0.02, 0.14, s1ProgNow + 0.06)
            : smoothstep(0.14 + float(i - 1) * 0.072, 0.25 + float(i - 1) * 0.072, s1ProgNow);
        if (siteFire <= 0.005) {
            continue;
        }
        vec2 siteKm = (i == 0) ? vec2(0.0) : getStarSiteKm(i - 1, arrayScaleKm);
        vec3 pBase = projectSiteToPlanetSurface(siteKm, planetR);
        vec3 pDir = normalize(pBase);
        float shootLen = mix(0.18, 1.0, 1.0 - stSafePow(1.0 - siteFire, 2.2));
        float hKm = ((i == 0) ? (pillarHeightKm * 1.48) : (pillarHeightKm * (0.84 + 0.26 * stHash11(float(i) * 7.13)))) * shootLen;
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
        float rCore = ((i == 0) ? (1.45 * baseRadScale + rayT * 0.0018) : (0.98 * baseRadScale + rayT * 0.0012)) * taper;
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
        float tipBurst = exp(-abs(uSeg - 0.88) * 16.0) * (1.0 - smoothstep(0.65, 1.0, siteFire)) * 1.65;
        float wave = 0.78 + 0.22 * sin(uSeg * 28.0 - timeSec * 14.0 + float(i) * 1.7);
        float flareBase = exp(-uSeg * 9.5) * exp(-distKm / max(rHalo * 1.45, 0.2)) * radialBound;

        float weight = (i == 0) ? (1.32 + 0.45 * pillarSurge) : (0.95 * siteFire);
        vec3 cBeam = coreWhite * ((core * 3.8) + core * tipBurst * 2.4)
                   + cyanSheath * (sheath * 1.18 * wave + flareBase * 1.05) * radialBound
                   + royalOuter * (outerGlow * 0.36)
                   + astroGold * (core * smoothstep(0.88, 0.995, sin(uSeg * 44.0 - timeSec * 18.0)) * 0.48);

        float gain = topFade * weight * beamPower * radialBound;
        totalCol += cBeam * (gain * 0.74);
        totalEmit += cBeam * (gain * 0.86);
    }

    outPillarEmit = totalEmit;
    return totalCol;
}

void main() {
    vec2 uv = texCoord;
    float opacity = stSaturate(CinematicState.x);

    float tanHalfFov = max(CamRight.w, 0.20);
    float aspect = max(CamUp.w, 0.50);
    vec2 ndc = uv * 2.0 - 1.0;

    vec3 fwd = normalize(CamForward.xyz);
    vec3 right = normalize(CamRight.xyz);
    vec3 up = normalize(CamUp.xyz);
    vec3 rd = normalize(fwd + right * (ndc.x * aspect * tanHalfFov) + up * (ndc.y * tanHalfFov));

    float angFoot = max(length(dFdx(rd)) + length(dFdy(rd)), 0.00055);

    if (opacity <= 0.002) {
        outColor = stSanitize4(textureLod(Sampler3, uv, 0.0));
        outEmit = (FrameMeta.z > 0.5) ? stSanitize4(textureLod(PrevSceneEmit, uv, 0.0)) : vec4(0.0);
        return;
    }

    float planetR = max(SkyPlanetParams.y, 1000.0);
    float atmoH = max(SkyPlanetParams.z, 20.0);
    int envVariant = int(CinematicState.y + 0.5);
    float seed = CinematicState.z;
    float timeSec = CinematicState.w;
    float s1Prog = stSaturate(CamForward.w);

    vec3 sunDir = normalize(SkySunDir.xyz);
    vec3 ro = vec3(CamPosLocalKm.x, planetR + CamPosLocalKm.y, CamPosLocalKm.z);
    float rCam = max(length(ro), planetR + 0.15);
    float camAltKm = rCam - planetR;
    vec3 localUp = ro / rCam;
    float betaH = acos(clamp(planetR / rCam, 0.0, 1.0));

    // 1. 采样 Chapman 球面行星大气 LUT（非下界严格钳制红蓝叠色防止地平线微弱紫偏）
    vec2 lutUv = evalSkyLutUv(rd, localUp, sunDir, betaH);
    vec4 atmoLut = stSanitize4(textureLod(Sampler0, lutUv, 0.0));
    vec3 atmoScatter = max(atmoLut.rgb, vec3(0.0));
    if (envVariant != 2) {
        atmoScatter.r = min(atmoScatter.r, atmoScatter.g * 0.96 + 0.015);
    }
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

    // 5b. Step 9.6：行星尺度 6 波长薄膜伪真空相变穹壳（球面掠射虹彩轮廓叠加于深空背景前）
    float vacBubbleP = smoothstep(0.68, 0.98, s1Prog);
    if (vacBubbleP > 0.005) {
        vec3 polePos = vec3(0.0, planetR, 0.0);
        float bubR = mix(arrayScaleKm * 0.25, planetR * 0.72, 1.0 - stSafePow(1.0 - vacBubbleP, 2.2));
        vec2 hitB = stIntersectSphere(ro, rd, polePos, bubR);
        if (hitB.y > 0.0 && hitB.x > 0.0 && hitB.x < planetT) {
            vec3 pB = ro + rd * hitB.x;
            vec3 nB = normalize(pB - polePos);
            float ndvB = max(dot(nB, -rd), 0.0);
            float fresB = stSafePow(1.0 - ndvB, 4.4);
            vec4 bN = textureLod(Noise3D, nB * 3.4 + vec3(0.0, timeSec * 0.08, seed), 0.0);
            // 纯深空冷钻蓝青→星白→克制星金水晶穹罩（零绿偏、零粉紫、通透如冰晶气泡）
            float fWave = 0.5 + 0.5 * sin((1.0 - ndvB) * 14.0 + bN.r * 5.0 + timeSec * 1.2);
            vec3 pureFilmB = mix(vec3(0.06, 0.44, 0.98), vec3(0.16, 0.92, 1.00), fWave);
            pureFilmB = mix(pureFilmB, vec3(1.00, 0.84, 0.48), (envVariant == 3 ? 0.06 : 0.24) * smoothstep(0.62, 1.0, bN.g));
            float shellFade = smoothstep(0.0, 0.12, vacBubbleP) * (1.0 - smoothstep(0.92, 1.0, vacBubbleP) * 0.25);
            vec3 shellCol = pureFilmB * (fresB * (0.58 + 0.42 * bN.g) * shellFade)
                          + vec3(0.95, 0.99, 1.00) * (stSafePow(1.0 - ndvB, 11.5) * 1.48 * shellFade);
            baseCol += shellCol * 0.78;
            baseEmit += shellCol * 0.96;
        }
    }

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
        vec4 wNoise = textureLod(Noise3D, vec3(sDir * 1.45 + 0.5, fract(sLog * 0.72 - timeSec * 1.1 + seed)), 0.0);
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

    // 10. 淡入/淡出交叉融合（世界融合期与标准 st_composite rawWorld+rawEmit 能量守恒对齐）
    if (CinematicBlend.x > 0.5 && opacity < 0.999) {
        vec3 worldCol = max(stSanitize(textureLod(Sampler3, uv, 0.0).rgb), vec3(0.0));
        vec3 worldEmit = (FrameMeta.z > 0.5) ? max(stSanitize(textureLod(PrevSceneEmit, uv, 0.0).rgb), vec3(0.0)) : vec3(0.0);
        float dip = sin(opacity * ST_PI) * 0.34;
        vec3 blendedWorld = worldCol * (1.0 - dip);
        vec3 splitBase = max(exposedCol - exposedEmit * 0.82, vec3(0.0));
        exposedCol = mix(blendedWorld, splitBase, opacity);
        exposedEmit = mix(worldEmit * (1.0 - dip), exposedEmit, opacity);
        outColor = vec4(max(stSanitize(exposedCol), vec3(0.0)), 1.0);
        outEmit = vec4(max(stSanitize(exposedEmit), vec3(0.0)), 1.0);
        return;
    }

    // 纯线性 HDR 契约：outColor.a = 穿隙体积光透光掩码（行星实体遮挡太阳/星柱体积光，天空与光柱放行！）
    float godRayMask = hitsPlanet ? smoothstep(0.45, 1.80, stLuma(pillarCol)) : 1.0;
    outColor = vec4(max(stSanitize(exposedCol), vec3(0.0)), stSaturate(godRayMask));
    outEmit = vec4(max(stSanitize(exposedEmit), vec3(0.0)), 0.0);
}
