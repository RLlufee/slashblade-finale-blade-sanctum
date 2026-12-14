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
#moj_import <annihilationblade:st_hud.glsl>
#moj_import <annihilationblade:st_avaritia_cosmic.glsl>

// =================================================================================================
// 星穹引擎 Step 7.1：SA「真空衰变·坍缩」Stage 4 双输出地表刻蚀 × 均衡美学量子蓝图态 × 球面空气折射 Pass
//   - 3×3 最小深度梯度 + 体素主轴吸附（stSnapVoxelAxis / stTriplanarVoxelUv），零方块棱角黑线与斜坡畸变；
//   - A1 地表刻蚀：连续积分测绘波前、六边形度规晶格、45° 连通星轨电路与过孔、7 条中心→锚点高能母线、
//     以及 7 座星座锚点的收缩虚线环、四角括弧与永远正立面向玩家的七段光年读数「XX.XX ly」；
//   - A2 均衡极繁美学量子蓝图态：真空泡扫过处压暗抽色为深邃极夜钴蓝并保留完整体素立体光影，
//     叠加世界锁定毫米级体素棱边微线与 3D 等高线量子扫描脉冲，绝不杂乱花哨抢黑洞戏份；
//   - A2 球面双色压缩空气折射（stSphericalShockRefract + 三重深度防鬼影）+ 动态 stWorldRelight 重打光；
//   - 预留 Step 7.3 AftermathMeta（掠射防闪烁焦痕）与 RedrawMeta（A7 棱镜现实重绘波），零返工衔接。
// =================================================================================================
#define ST_VAC_STARS 7

uniform sampler2D Sampler0;      // 线性 HDR 当前场景
uniform sampler2D Sampler1;      // R32F 纯净场景深度
uniform sampler2D Sampler2;      // 256×1 普朗克黑体 LUT
uniform sampler2D Sampler3;      // 64×64 蓝噪声
uniform sampler3D Noise3D;       // GL_TEXTURE12: 64³ 体积 Curl 噪声
uniform sampler2D PrevSceneEmit; // GL_TEXTURE13: 上一阶段自发光累积
uniform sampler2D ReliefMetaTex; // GL_TEXTURE14: 3D 浮雕法阵深度元数据

uniform mat4 InvProj;
uniform mat4 InvView;
uniform mat4 ViewProj;
uniform float StTime;
uniform vec2 OutSize;
uniform vec4 FrameMeta;
uniform vec4 ReliefParams;   // xy=reliefUvMax, z=hasRelief(>0.5)
uniform vec4 VacCenterRad;   // xyz=结界中心相对相机, w=zoneRadius(m)
uniform vec4 VacMeta;        // x=totalAlpha(0..1), y=etchRadius(m), z=bubbleRadius(m), w=bladePhase(0..1)
uniform vec4 VacTimeline;    // x=etchAlpha(0..1), y=blueprintStrength(0..1), z=bubbleRefractStrength(0..1), w=seed01
uniform vec4 VacLight;       // xyz=天顶奇点/黑洞光照源相对相机, w=lightIntensity
uniform vec4 VacCamFrac;     // xyz=mod(cameraPos, 64.0) 绝对世界坐标小数防远距抖动, w=etchClock(连续积分时钟)
uniform vec4 AftermathMeta;  // Step 7.3 A6：x=scorchReveal(0..1), y=coolingProg(0..1), z=craterMouthR(m), w=scorchAlpha(0..1)
uniform vec4 RedrawMeta;     // Step 7.3 A7/A5：x=redrawRadius(m), y=redrawFeather(m), z=redrawAlpha(0..1), w=singularityStrength(0..1)

// Java 端通过 GL20.glUniform4fv 上传（14 vec4 = 56 floats）
uniform vec4 StarAnchorPos[ST_VAC_STARS];  // xyz=7 座地面锚点相对相机坐标, w=ignite(0..1)
uniform vec4 StarAnchorData[ST_VAC_STARS]; // x=lightYearsReadout(0..99.99), y=anchorRingRadius(m), z=wavePulse(0..1), w=0

in vec2 texCoord;

// 评估 Step 7.3 A6 非 Voronoi 多分支黑体熔融焦痕（带 64³ Curl 域扭曲与掠射防闪烁保护）
void evalVacuumMoltenCracks(
    vec2 relXZ,
    float hDist,
    float craterMouthR,
    float outerScorchR,
    float reveal,
    float seed,
    float fpCrack,
    out float outChar,
    out float outCore,
    out float outHalo,
    out float outHeatBias
) {
    outChar = 0.0;
    outCore = 0.0;
    outHalo = 0.0;
    outHeatBias = 0.0;

    float innerStart = max(1.2, craterMouthR * 0.88);
    float activeOuter = mix(innerStart + 1.5, max(outerScorchR, innerStart + 4.0), reveal);
    if (hDist > activeOuter + 3.0) {
        return;
    }

    float ang = stSafeAtan(relXZ.y, relXZ.x) + seed * ST_TAU;
    vec3 nSample = texture(Noise3D, fract(vec3(relXZ.x * 0.065, seed * 0.73, relXZ.y * 0.065))).rgb;
    float radialSpan = max(activeOuter - innerStart, 2.0);
    float rProg = stSaturate((hDist - innerStart) / radialSpan);

    // 1. 14 道主分叉放射星空裂隙（经 3D Curl 与双频折线扭曲，加宽裂口以清晰透出内部无尽贪婪星空）
    float mainWave = ang * 14.0 + (nSample.r - 0.5) * 4.4 + sin(hDist * 0.42 + seed * 19.0) * 0.95;
    float mainId = floor((mainWave + ST_PI) / ST_TAU);
    float mainFrac = abs(fract((mainWave + ST_PI) / ST_TAU) - 0.5) * 2.0;
    float mainReach = 0.60 + 0.40 * stHash11(mainId * 17.3 + seed * 71.1);
    float mainArcDist = mainFrac * (ST_PI * max(hDist, 1.2) / 14.0);
    float mainWidth = mix(0.62, 0.14, rProg) * (1.0 - smoothstep(mainReach * 0.85, mainReach + 0.06, rProg));
    float mainCore = stAaStrokeFp(mainArcDist, max(mainWidth * 0.56, 0.030), fpCrack)
        * (1.0 - smoothstep(mainReach * 0.82, mainReach + 0.05, rProg));
    float mainHalo = exp(-mainArcDist / max(mainWidth * 2.1, 0.24))
        * (1.0 - smoothstep(mainReach * 0.86, mainReach + 0.08, rProg));

    // 2. 28 道树状次级分岔裂隙（在中远段斜向分叉出细腻星空裂脉）
    float subWave = ang * 28.0 + hDist * 0.36 * ((mod(mainId, 2.0) < 0.5) ? 1.0 : -1.0) + (nSample.g - 0.5) * 5.2;
    float subFrac = abs(fract((subWave + ST_PI) / ST_TAU) - 0.5) * 2.0;
    float subArcDist = subFrac * (ST_PI * max(hDist, 1.5) / 28.0);
    float subBand = smoothstep(0.08, 0.26, rProg) * (1.0 - smoothstep(0.62, 0.96, rProg));
    float subCore = stAaStrokeFp(subArcDist, max(mix(0.28, 0.08, rProg), 0.022), fpCrack) * subBand * 0.86;
    float subHalo = exp(-subArcDist / 0.32) * subBand * 0.55;

    // 3. 爆心炮坑唇缘焦黑黑曜熔渣圈（近坑浓密、向外随裂纹脉络自然过渡）
    float lipRing = (1.0 - smoothstep(craterMouthR * 0.85, craterMouthR * 1.95, hDist)) * (0.58 + 0.42 * nSample.b);
    float crackMask = smoothstep(innerStart - 0.8, innerStart + 0.6, hDist) * (1.0 - smoothstep(activeOuter - 2.2, activeOuter + 0.6, hDist));

    outCore = stSaturate(max(mainCore, subCore)) * crackMask;
    outHalo = stSaturate(max(mainHalo, subHalo)) * crackMask;
    outChar = stSaturate(max(lipRing * 0.88, outHalo * 0.92 + outCore * 0.65)) * (1.0 - smoothstep(activeOuter - 2.5, activeOuter + 1.2, hDist));
    outHeatBias = (1.0 - rProg) * 0.28 + (nSample.b - 0.5) * 0.16;
}

void main() {
    vec2 uv = texCoord;
    // 一致控制流顶部先求射线与原始像素（零导数 UB）
    vec3 rd = stViewRay(uv, InvProj, InvView);
    vec3 rawOrig = max(stSanitize(texture(Sampler0, uv).rgb), vec3(0.0));
    vec3 prevEmit = max(stSanitize(texture(PrevSceneEmit, uv).rgb), vec3(0.0));

    float totalAlpha = stSaturate(VacMeta.x);
    if (totalAlpha <= 0.002) {
        outColor = vec4(rawOrig, 1.0);
        outEmit = vec4(prevEmit, 1.0);
        return;
    }

    float depth = texture(Sampler1, uv).r;
    float sceneT = stSceneDistance(depth, uv, InvProj);
    float zoneR = max(VacCenterRad.w, 12.0);
    float etchR = max(0.0, VacMeta.y);
    float bubbleR = max(0.0, VacMeta.z);
    float phase = stSaturate(VacMeta.w);
    float etchAlpha = stSaturate(VacTimeline.x) * totalAlpha;
    float bpStrength = stSaturate(VacTimeline.y) * totalAlpha;
    float refractStr = stSaturate(VacTimeline.z) * totalAlpha;
    float etchClock = VacCamFrac.w;

    // 1. A2 真空泡球面双相压缩空气折射 + 极细 6 波长色散（中心与 3D 球壳一致抬高 +2.2m 毫米级严丝合缝）
    vec3 bubbleCenterRel = VacCenterRad.xyz + vec3(0.0, 2.2, 0.0);
    vec2 facetInk = vec2(0.0);
    vec2 sampleUv = uv;
    if (refractStr > 0.002 && bubbleR > 0.5) {
        vec2 refrUv = stSphericalShockRefract(
            uv, rd, bubbleCenterRel, bubbleR,
            refractStr * 0.88, refractStr * 0.35, sceneT,
            ViewProj, OutSize, Sampler1, InvProj, facetInk
        );
        // 附加 ReliefMeta 前景 3D 浮雕法阵防穿透保护
        vec2 deltaUv = refrUv - uv;
        sampleUv = stSafeRefractUvRelief(
            uv, deltaUv, min(sceneT, length(bubbleCenterRel)),
            Sampler1, ReliefMetaTex, ReliefParams.xy, ReliefParams.z > 0.5, InvProj
        );
    }

    vec3 sceneCol = rawOrig;
    if (dot(sampleUv - uv, sampleUv - uv) > 1.0e-9) {
        vec2 uvR = clamp(mix(uv, sampleUv, 1.12), vec2(0.001), vec2(0.999));
        vec2 uvB = clamp(mix(uv, sampleUv, 0.88), vec2(0.001), vec2(0.999));
        sceneCol = max(stSanitize(vec3(
            texture(Sampler0, uvR).r,
            texture(Sampler0, sampleUv).g,
            texture(Sampler0, uvB).b
        )), vec3(0.0));
    }

    // 球面压缩波的作画级纯白闪边与墨黑刻面（仅在空气波前极窄带闪现）
    vec3 extraEmit = vec3(0.0);
    if (facetInk.x > 0.001 || facetInk.y > 0.001) {
        sceneCol *= (1.0 - facetInk.y * 0.42);
        vec3 inkWhite = mix(stPhaseNebulaCyan(phase), stPhaseStarWhite(phase), 0.65) * (facetInk.x * 1.45);
        sceneCol += inkWhite * 0.45;
        extraEmit += inkWhite * 0.85;
    }

    // 1b. Step 7.3 A5 极速内爆与 5t 绝对死寂「针尖炽白奇点 + 刀锋宽银幕交叉星芒」（严格前景深度遮挡，天空/地表均可见）
    float singStr = stSaturate(RedrawMeta.w) * totalAlpha;
    if (singStr > 0.003) {
        vec4 clipSing = ViewProj * vec4(VacLight.xyz, 1.0);
        if (clipSing.w > 0.15) {
            vec2 singUv = (clipSing.xy / clipSing.w) * 0.5 + 0.5;
            if (singUv.x >= -0.25 && singUv.x <= 1.25 && singUv.y >= -0.25 && singUv.y <= 1.25) {
                float singDist = length(VacLight.xyz);
                // 前景实心方块遮挡守卫：仅当爆心位于像素前方（或天空）时点亮针尖奇点，绝不穿墙
                if (depth >= 0.9999 || sceneT + 0.35 >= singDist) {
                    float aspect = OutSize.x / max(OutSize.y, 1.0);
                    vec2 dSing = (uv - singUv) * vec2(aspect, 1.0);
                    float rSing = length(dSing);
                    float distScale = clamp(18.0 / max(singDist, 4.0), 0.55, 1.85);
                    vec2 dS = dSing / distScale;
                    float rS = rSing / distScale;

                    float pinCore = exp(-dot(dS, dS) / 0.000018);
                    float innerHalo = exp(-rS * 44.0);
                    float hNeedle = exp(-abs(dS.y) * 520.0) * exp(-abs(dS.x) * 3.4);
                    float vNeedle = exp(-abs(dS.x) * 440.0) * exp(-abs(dS.y) * 18.0);
                    vec2 dRot = vec2(dS.x + dS.y, dS.x - dS.y) * 0.70710678;
                    float diagStar = (
                        exp(-abs(dRot.y) * 380.0) * exp(-abs(dRot.x) * 30.0) +
                        exp(-abs(dRot.x) * 380.0) * exp(-abs(dRot.y) * 30.0)
                    ) * 0.52;
                    float pulseR = 0.017 + 0.0035 * sin(StTime * 10.5);
                    float microRing = exp(-pow((rS - pulseR) * 230.0, 2.0)) * 0.55;

                    vec3 sCyan = stPhaseNebulaCyan(phase);
                    vec3 sWhite = vec3(0.96, 0.99, 1.00);
                    vec3 singCol = sWhite * (pinCore * 16.5 + hNeedle * 4.8 + vNeedle * 2.6 + diagStar * 1.9)
                        + mix(sCyan, sWhite, 0.45) * (innerHalo * 2.1 + microRing * 1.8);
                    singCol *= singStr;
                    sceneCol += stSoftKneeClamp(singCol, 0.45) * 0.42;
                    extraEmit += singCol;
                }
            }
        }
    }

    // 天空像素已完成球面折射与针尖奇点，以下地表刻蚀、量子蓝图与熔融焦痕仅作用于真实几何表面（depth < 0.9999）
    if (depth >= 0.9999) {
        outColor = vec4(max(stSanitize(sceneCol), vec3(0.0)), 1.0);
        outEmit = vec4(max(stSanitize(prevEmit + extraEmit), vec3(0.0)), 1.0);
        return;
    }

    // 2. 重建世界相对坐标、3×3 最小深度梯度法线与体素主轴平滑吸附（零棱角黑线）
    vec3 surfRel = stReconstructWorldRel(depth, uv, InvProj, InvView);
    vec3 relToCenter = surfRel - VacCenterRad.xyz;
    float hDist = length(relToCenter.xz);
    float dist3D = length(surfRel - bubbleCenterRel);

    // 远超结界外沿早退（Step 7.5 放宽垂直剪裁至 ±96m，防止高山/高树/建筑出现水平腰斩线）
    float maxReach = max(zoneR, max(etchR, bubbleR)) + 12.0;
    if (hDist > maxReach || abs(relToCenter.y) > 96.0) {
        outColor = vec4(max(stSanitize(sceneCol), vec3(0.0)), 1.0);
        outEmit = vec4(max(stSanitize(prevEmit + extraEmit), vec3(0.0)), 1.0);
        return;
    }

    vec3 rawN = stReconstructNormal3x3(Sampler1, uv, OutSize, InvProj, InvView);
    vec3 snapN = stSnapVoxelAxis(rawN);
    float absNdotV = abs(dot(snapN, -rd));
    float fpBase = stAnalyticFootprint(sceneT, OutSize.y, 1.0, absNdotV);
    float vertAtten = 1.0 - smoothstep(60.0, 92.0, abs(relToCenter.y));
    float domainEnv = (1.0 - smoothstep(zoneR * 0.88, zoneR * 1.04, hDist)) * vertAtten;

    // A7 现实重绘波（Step 7.3 RedrawMeta.x > 0）：6 波长棱镜色散玻璃折射前缘，自爆心向外把蓝图/刻蚀/焦痕一寸寸擦回原色世界
    float redrawKeep = 1.0;
    vec3 redrawRimGlow = vec3(0.0);
    if (RedrawMeta.x > 0.001 && RedrawMeta.z > 0.001) {
        float rf = max(RedrawMeta.y, 3.0);
        redrawKeep = smoothstep(RedrawMeta.x - rf, RedrawMeta.x + rf, hDist);
        float dRim = abs(hDist - RedrawMeta.x);
        if (dRim < rf * 1.35) {
            float rimBand = exp(-dRim / max(rf * 0.28, 0.8)) * RedrawMeta.z;
            // 温和玻璃棱镜折射前缘（径向 RGB 微错位 + 三重深度防前景鬼影）
            vec2 radDir2 = (hDist > 0.05) ? normalize(relToCenter.xz) : vec2(1.0, 0.0);
            vec2 prismShift = radDir2 * (rimBand * 0.0075 * vertAtten);
            vec2 safeR = stSafeRefractUvRelief(uv, prismShift * 1.15, sceneT, Sampler1, ReliefMetaTex, ReliefParams.xy, ReliefParams.z > 0.5, InvProj);
            vec2 safeB = stSafeRefractUvRelief(uv, -prismShift * 0.95, sceneT, Sampler1, ReliefMetaTex, ReliefParams.xy, ReliefParams.z > 0.5, InvProj);
            vec3 prismSample = max(stSanitize(vec3(
                texture(Sampler0, safeR).r,
                sceneCol.g,
                texture(Sampler0, safeB).b
            )), vec3(0.0));
            sceneCol = mix(sceneCol, prismSample, stSaturate(rimBand * 0.65));

            vec3 prism = stThinFilmIridescence6Band(stSaturate(1.0 - dRim / rf), 455.0 + sin(StTime * 2.2 + hDist * 0.25) * 45.0, 1.44);
            redrawRimGlow = mix(stPhaseStarWhite(phase), prism, 0.68) * (rimBand * 2.25 * vertAtten);
        }
    }

    vec3 cCyan   = stPhaseNebulaCyan(phase);
    vec3 cViolet = stPhaseNebulaViolet(phase);
    vec3 cGold   = stPhaseAstroGold(phase);
    vec3 cWhite  = stPhaseStarWhite(phase);

    vec3 worldOut = sceneCol;
    vec3 domainEmit = vec3(0.0);

    // 3. Step 7.5 清爽宏大「深空星图大地」：保留 ~22% 原地景自然明暗层次，彻底移除 1m 体素线/六边形/PCB 电路/7 锚点数字垃圾，
    //    仅在朝上表面投影大尺度稀疏极坐标天文线（16m 同心圆、8 方位辐线、32m 星座斜线）与缓慢青白扫描波，全力衬托上方星海与黑洞！
    float upSurface = smoothstep(0.45, 0.85, snapN.y);
    if (bpStrength > 0.003 && bubbleR > 0.5) {
        float insideBubble = (1.0 - smoothstep(bubbleR - 2.2, bubbleR + 0.8, dist3D)) * vertAtten * redrawKeep;
        float bpMask = insideBubble * bpStrength;
        if (bpMask > 0.003) {
            float luma = stLuma(sceneCol);
            // 纯正极夜深钴蓝基调（彻底告别发闷灰紫泥地），保留 ~22% 原地形光影层次
            vec3 bpDark = vec3(0.004, 0.014, 0.044);
            vec3 bpMid  = vec3(0.016, 0.064, 0.168);
            vec3 bpTone = mix(bpDark, bpMid, smoothstep(0.02, 0.72, luma)) + sceneCol * 0.22;
            worldOut = mix(worldOut, bpTone, bpMask * 0.80);

            // 仅在朝上地景表面绘制大尺度稀疏星图坐标线（远距平滑淡出零摩尔纹）
            float chartFade = (1.0 - smoothstep(42.0, 128.0, sceneT)) * upSurface * bpMask * domainEnv;
            if (chartFade > 0.004) {
                // a) 16m 大尺度稀疏同心坐标圆
                float ringMod = abs(fract(hDist / 16.0 + 0.5) - 0.5) * 16.0;
                float concentric = stAaStrokeFp(ringMod, 0.055, fpBase) * smoothstep(4.0, 10.0, hDist);

                // b) 8 方位极坐标放射星图子午线（按圆弧真实米距抗锯齿，永不发粗）
                float az = stSafeAtan(relToCenter.z, relToCenter.x);
                float spokeFrac = abs(fract(az * (8.0 / ST_TAU) + 0.5) - 0.5);
                float spokeDist = spokeFrac * (ST_TAU * max(hDist, 1.0) / 8.0);
                float spokes = stAaStrokeFp(spokeDist, 0.048, fpBase) * smoothstep(5.0, 12.0, hDist) * 0.72;

                // c) 32m 稀疏斜交天文经纬星图线 + 交点微星芒
                vec2 rotChart = stRot2(0.5236) * relToCenter.xz;
                vec2 cellD = abs(fract(rotChart / 32.0 + 0.5) - 0.5) * 32.0;
                float oblLine = max(stAaStrokeFp(cellD.x, 0.042, fpBase), stAaStrokeFp(cellD.y, 0.042, fpBase)) * 0.48;
                float nodeStar = exp(-dot(cellD, cellD) * 4.5) * 0.85;

                // d) 缓慢向外扫掠的切伦科夫冰青天文测绘波
                float scanPhase = fract(hDist * 0.032 - StTime * 0.16);
                float scanWave = exp(-pow((scanPhase - 0.5) * 20.0, 2.0));

                float chartLines = max(max(concentric, spokes), oblLine);
                vec3 chartCol = mix(cCyan, vec3(0.42, 0.78, 1.00), 0.35) * (chartLines * (0.34 + 0.46 * scanWave) + scanWave * 0.14)
                    + mix(cWhite, cGold, 0.25) * (nodeStar * 0.65);
                chartCol *= chartFade;
                worldOut += chartCol * 0.60;
                domainEmit += chartCol * 0.75;
            }
        }

        // 真空泡正切过地面的清透冰白相变切割锋线（仅在 A2 期间 refractStr > 0.02 显现，A3 起彻底让位）
        if (refractStr > 0.02) {
            float dCut = abs(dist3D - bubbleR);
            float cutBand = exp(-dCut * 1.45) * bpStrength * refractStr * vertAtten * redrawKeep;
            if (cutBand > 0.004) {
                vec3 cutCol = mix(cCyan, cWhite, 0.66) * (cutBand * 2.55);
                worldOut += cutCol * 0.52;
                domainEmit += cutCol * 1.10;
            }
        }
    }

    // 4. A1 地表克制天文大环与 7 颗针尖星标（彻底移除六边形、PCB 走线、母线、锚点框与数字）
    if (etchAlpha > 0.003 && etchR > 0.5 && domainEnv > 0.002) {
        float insideEtch = (1.0 - smoothstep(etchR - 2.2, etchR + 0.5, hDist)) * domainEnv * redrawKeep;
        float eMask = insideEtch * etchAlpha;

        // 4a. 炽白微金刻蚀波前锋线（A1 铺开深空星图结界）
        float dEtchFront = abs(hDist - etchR);
        float etchFront = exp(-dEtchFront * 1.65) * etchAlpha * domainEnv * redrawKeep;
        if (etchFront > 0.004) {
            vec3 frontCol = mix(cCyan, mix(cWhite, cGold, 0.28), 0.62) * (etchFront * 2.25);
            worldOut += frontCol * 0.45;
            domainEmit += frontCol * 1.05;
        }

        if (eMask > 0.003) {
            // 尚未进入星图态前先轻柔压暗地表为极夜蓝底
            float groundPad = eMask * (1.0 - bpStrength * 0.65) * 0.30;
            worldOut = mix(worldOut, worldOut * vec3(0.16, 0.28, 0.52), groundPad);

            // 仅保留 2 道极简宏大结界圆环：中环 0.50R + 清晰外边界环 0.98R
            float midRing = stDashedRingFp(relToCenter.xz, zoneR * 0.50, 0.12, 48.0, -etchClock * 0.06, fpBase) * 0.55;
            float outerRing = stDashedRingFp(relToCenter.xz, zoneR * 0.98, 0.22, 96.0, etchClock * 0.04, fpBase) * 1.15;
            vec3 ringCol = mix(cCyan, cWhite, 0.35) * ((midRing + outerRing) * eMask * (0.45 + 0.55 * upSurface));
            // 外边界微缀克制星金细线
            float fineGold = stAaStrokeFp(abs(hDist - zoneR * 0.992), 0.055, fpBase) * eMask * upSurface;
            ringCol += cGold * (fineGold * 0.45);

            // 7 颗极简针尖星位信标（仅在七星位置点亮纯净小星芒，零杂乱 HUD 框与数字）
            vec3 starDots = vec3(0.0);
            for (int i = 0; i < ST_VAC_STARS; i++) {
                vec4 ap = StarAnchorPos[i];
                float ignite = ap.w;
                if (ignite <= 0.004) {
                    continue;
                }
                vec2 localXZ = surfRel.xz - ap.xz;
                float aDist = length(localXZ);
                if (aDist < 4.5) {
                    float wp = StarAnchorData[i].z;
                    float coreDot = exp(-dot(localXZ, localXZ) * 2.2) * (0.75 + 0.85 * wp);
                    float fineRing = stAaStrokeFp(abs(aDist - (1.45 + 0.35 * wp)), 0.045, fpBase) * 0.65;
                    starDots += mix(cCyan, cWhite, 0.55 + 0.35 * wp) * ((coreDot + fineRing) * ignite * eMask * upSurface);
                }
            }

            worldOut += ringCol * 0.52 + starDots * 0.58;
            domainEmit += ringCol * 0.88 + starDots * 1.05;
        }
    }

    // 4b. Step 7.5/7.7 方案 C：黑洞坠地起即刻撕裂地表，放射裂纹内部透出同源无尽贪婪视角跟随星空（带樱花树冠高度保护）
    float scorchReveal = stSaturate(AftermathMeta.x);
    float scorchCool = stSaturate(AftermathMeta.y);
    float craterMouthR = max(AftermathMeta.z, 3.0);
    float scorchAlpha = stSaturate(AftermathMeta.w) * totalAlpha * redrawKeep;
    if (scorchReveal > 0.003 && scorchAlpha > 0.003) {
        float crackUpMask = smoothstep(-0.32, -0.05, snapN.y);
        float crackSlopeSoft = smoothstep(0.08, 0.28, absNdotV);
        float groundYMask = 1.0 - smoothstep(2.8, 6.2, relToCenter.y);
        float fpCrack = max(fpBase, 0.016 / max(absNdotV, 0.22));
        float effScorch = scorchAlpha * vertAtten * crackUpMask * crackSlopeSoft * groundYMask;
        if (effScorch > 0.003) {
            float charMask;
            float veinCore;
            float veinHalo;
            float heatBias;
            evalVacuumMoltenCracks(
                relToCenter.xz, hDist, craterMouthR, zoneR * 0.68,
                scorchReveal, VacTimeline.w, fpCrack,
                charMask, veinCore, veinHalo, heatBias
            );
            // 噪声有机消散：余韵尾段焦黑边缘自然斑驳融回原地景，彻底避免硬边突变
            vec3 nDiss = texture(Noise3D, fract(vec3(relToCenter.x * 0.05, VacTimeline.w * 0.61, relToCenter.z * 0.05))).rgb;
            float dissolveMask = smoothstep(1.0 - scorchAlpha, 1.0 - scorchAlpha + 0.32, nDiss.r * 0.65 + 0.35);
            float organicScorch = effScorch * (0.35 + 0.65 * dissolveMask);

            // 深度保护微弱地表热浪/时空微震扰动（仅在炽热未冷透的焦黑地面 <= 1.1px 轻拂，不穿前景）
            float shimmerEnv = (1.0 - smoothstep(0.15, 0.72, scorchCool)) * charMask * organicScorch;
            if (shimmerEnv > 0.04) {
                float shim = sin(StTime * 5.2 + hDist * 1.35 + nDiss.g * ST_TAU) * (0.00085 * shimmerEnv);
                vec2 shimUv = stSafeRefractUvRelief(uv, vec2(shim * 0.45, shim), sceneT, Sampler1, ReliefMetaTex, ReliefParams.xy, ReliefParams.z > 0.5, InvProj);
                vec3 shimSample = max(stSanitize(texture(Sampler0, shimUv).rgb), vec3(0.0));
                worldOut = mix(worldOut, shimSample, shimmerEnv * 0.28);
            }

            if (charMask > 0.003 || veinCore > 0.003 || veinHalo > 0.003) {
                // 坑口安全隔离带：保留坑外温柔冰青白雾，严禁 SceneEmit 白雾糊进中心星空喉底！
                float outsidePitEmit = smoothstep(craterMouthR * 0.88, craterMouthR * 1.06, hDist);

                // 冷黑曜焦炭边缘（压暗裂隙周围地景，托出深空裂隙）
                float charDark = stSaturate(charMask * (0.84 - 0.24 * scorchCool) * organicScorch);
                worldOut = mix(worldOut, max(worldOut * 0.14, vec3(0.003, 0.007, 0.018)), charDark);

                // 裂隙内部透出同源无尽贪婪 16 层视角跟随星空（与中心陨坑使用一致方向与视差基准）
                float crackCosmicMask = stSaturate(veinCore * (1.0 - 0.12 * scorchCool)) * organicScorch * outsidePitEmit;
                if (crackCosmicMask > 0.004) {
                    vec3 fissRay = normalize(vec3(rd.x, -abs(rd.y) - 0.18, rd.z));
                    vec3 fissParallax = vec3(relToCenter.x, 0.0, relToCenter.z) * (0.12 / max(craterMouthR, 1.0));
                    vec3 cosmicDir = stAvaritiaViewRay(fissRay, InvView, 0.85, fissParallax);
                    vec3 fissBgLin, fissStarsLin;
                    stEvalAvaritiaCosmic(cosmicDir, StTime, 2.15, phase, 1.55, fissBgLin, fissStarsLin);
                    vec3 fissCol = fissBgLin + fissStarsLin * 1.12;
                    worldOut = mix(worldOut, fissCol, crackCosmicMask);
                    domainEmit += fissStarsLin * (crackCosmicMask * 0.95);
                }

                // 裂隙外沿纯冷深空镶边（炽星白 → 切伦科夫冰青 → 皇家蓝 → 极夜深靛，雾晕仅环绕坑口外沿）
                float localHeat = stSaturate((1.0 - scorchCool * 0.90) + heatBias);
                vec3 cCoolIndigo = vec3(0.05, 0.10, 0.30);
                vec3 cCoolBlue   = vec3(0.10, 0.40, 0.98);
                vec3 cCoolCyan   = vec3(0.10, 0.93, 1.00);
                vec3 coldCol = mix(cCoolIndigo, cCoolBlue, smoothstep(0.06, 0.42, localHeat));
                coldCol = mix(coldCol, cCoolCyan, smoothstep(0.42, 0.78, localHeat));
                coldCol = mix(coldCol, cWhite, smoothstep(0.78, 0.98, localHeat));
                coldCol = mix(coldCol, cGold, smoothstep(0.86, 1.0, localHeat) * 0.08);

                float rimHalo = veinHalo * (1.0 - veinCore * 0.92);
                float heatEnergy = (4.0 - 3.4 * scorchCool) * smoothstep(0.04, 0.24, localHeat);
                vec3 crackEmit = coldCol * ((rimHalo * 0.62 + veinCore * 0.14) * heatEnergy * organicScorch * outsidePitEmit);
                worldOut += stSoftKneeClamp(crackEmit, 0.56) * 0.45;
                domainEmit += stSoftKneeClamp(crackEmit, 0.16);
            }
        }
    }

    // 5. 动态天顶奇点/黑洞世界表面重打光 + 双频焦散（黑洞坠地后降低高频焦散与坑心自发光雾感，保持周围草地沉稳衬托中心星空）
    if (VacLight.w > 0.004 && domainEnv > 0.002) {
        vec3 lightTint = mix(cCyan, cWhite, 0.24 + 0.16 * phase);
        float causticAmt = mix(0.62, 0.16, scorchAlpha);
        vec3 relight = stWorldRelight(
            surfRel, snapN, VacLight.xyz, lightTint,
            zoneR * 0.98, VacLight.w * domainEnv * redrawKeep * totalAlpha,
            causticAmt, StTime
        );
        float pitLightKeep = mix(1.0, smoothstep(craterMouthR * 0.85, craterMouthR * 1.15, hDist), scorchAlpha);
        worldOut += relight * 0.68;
        domainEmit += relight * (0.24 * pitLightKeep);
    }

    // 6. A7 现实重绘波前缘发光叠加
    worldOut += redrawRimGlow * 0.55;
    domainEmit += redrawRimGlow;

    outColor = vec4(max(stSanitize(worldOut), vec3(0.0)), 1.0);
    outEmit = vec4(max(stSanitize(prevEmit + extraEmit + domainEmit), vec3(0.0)), 1.0);
}
