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

    float innerStart = max(1.2, craterMouthR * 0.76);
    float activeOuter = mix(innerStart + 1.5, max(outerScorchR, innerStart + 4.0), reveal);
    if (hDist > activeOuter + 3.0) {
        return;
    }

    float ang = stSafeAtan(relXZ.y, relXZ.x) + seed * ST_TAU;
    vec3 nSample = texture(Noise3D, fract(vec3(relXZ.x * 0.065, seed * 0.73, relXZ.y * 0.065))).rgb;
    float radialSpan = max(activeOuter - innerStart, 2.0);
    float rProg = stSaturate((hDist - innerStart) / radialSpan);

    // 1. 14 道主分叉放射熔裂纹（经 3D Curl 与双频折线扭曲，彻底告别规则 Voronoi 网格感）
    float mainWave = ang * 14.0 + (nSample.r - 0.5) * 4.4 + sin(hDist * 0.42 + seed * 19.0) * 0.95;
    float mainId = floor((mainWave + ST_PI) / ST_TAU);
    float mainFrac = abs(fract((mainWave + ST_PI) / ST_TAU) - 0.5) * 2.0;
    float mainReach = 0.58 + 0.42 * stHash11(mainId * 17.3 + seed * 71.1);
    float mainArcDist = mainFrac * (ST_PI * max(hDist, 1.2) / 14.0);
    float mainWidth = mix(0.24, 0.045, rProg) * (1.0 - smoothstep(mainReach * 0.85, mainReach + 0.06, rProg));
    float mainCore = stAaStrokeFp(mainArcDist, max(mainWidth * 0.42, 0.015), fpCrack)
        * (1.0 - smoothstep(mainReach * 0.82, mainReach + 0.05, rProg));
    float mainHalo = exp(-mainArcDist / max(mainWidth * 2.6, 0.16))
        * (1.0 - smoothstep(mainReach * 0.86, mainReach + 0.08, rProg));

    // 2. 28 道树状次级分岔裂纹（在中远段斜向分叉出细腻裂脉）
    float subWave = ang * 28.0 + hDist * 0.36 * ((mod(mainId, 2.0) < 0.5) ? 1.0 : -1.0) + (nSample.g - 0.5) * 5.2;
    float subFrac = abs(fract((subWave + ST_PI) / ST_TAU) - 0.5) * 2.0;
    float subArcDist = subFrac * (ST_PI * max(hDist, 1.5) / 28.0);
    float subBand = smoothstep(0.10, 0.28, rProg) * (1.0 - smoothstep(0.62, 0.96, rProg));
    float subCore = stAaStrokeFp(subArcDist, max(mix(0.11, 0.03, rProg), 0.014), fpCrack) * subBand * 0.78;
    float subHalo = exp(-subArcDist / 0.24) * subBand * 0.55;

    // 3. 爆心炮坑唇缘焦黑黑曜熔渣圈（近坑浓密、向外随裂纹脉络自然过渡）
    float lipRing = (1.0 - smoothstep(craterMouthR * 0.85, craterMouthR * 1.95, hDist)) * (0.58 + 0.42 * nSample.b);
    float crackMask = smoothstep(innerStart - 0.8, innerStart + 0.6, hDist) * (1.0 - smoothstep(activeOuter - 2.2, activeOuter + 0.6, hDist));

    outCore = stSaturate(max(mainCore, subCore)) * crackMask;
    outHalo = stSaturate(max(mainHalo, subHalo)) * crackMask;
    outChar = stSaturate(max(lipRing * 0.88, outHalo * 0.92 + outCore * 0.65)) * (1.0 - smoothstep(activeOuter - 2.5, activeOuter + 1.2, hDist));
    outHeatBias = (1.0 - rProg) * 0.28 + (nSample.b - 0.5) * 0.16;
}

// 评估单座星座锚点处面向玩家正立的七段光年读数「XX.XX ly」
float evalAnchorLyReadout(vec2 relXZ, vec2 toCamXZ, float ringR, float lyValue, float fp) {
    vec2 fwd = (dot(toCamXZ, toCamXZ) > 1.0e-4) ? normalize(toCamXZ) : vec2(0.0, 1.0);
    vec2 right = vec2(fwd.y, -fwd.x);
    vec2 labelCenter = fwd * (ringR * 0.96);
    vec2 d = relXZ - labelCenter;
    vec2 local = vec2(dot(d, right), -dot(d, fwd));

    float scale = max(0.32, ringR * 0.105);
    vec2 p = local / scale;
    if (abs(p.x) > 3.6 || abs(p.y) > 1.15) {
        return 0.0;
    }
    float fpScaled = fp / scale;
    float num = stReadoutXX_XX_Fp(p + vec2(0.68, 0.0), lyValue, fpScaled);
    float unit = stUnitLyFp(p - vec2(2.38, 0.0), fpScaled);
    float box = stCornerBracketsFp(p, vec2(3.15, 0.92), 0.42, 0.042, fpScaled) * 0.72;
    return max(max(num, unit), box);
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

    // 远超结界外沿早退（留 8m 柔和衰减过渡带）
    float maxReach = max(zoneR, max(etchR, bubbleR)) + 10.0;
    if (hDist > maxReach || abs(relToCenter.y) > 48.0) {
        outColor = vec4(max(stSanitize(sceneCol), vec3(0.0)), 1.0);
        outEmit = vec4(max(stSanitize(prevEmit + extraEmit), vec3(0.0)), 1.0);
        return;
    }

    vec3 rawN = stReconstructNormal3x3(Sampler1, uv, OutSize, InvProj, InvView);
    vec3 snapN = stSnapVoxelAxis(rawN);
    vec2 triUv = stTriplanarVoxelUv(relToCenter, snapN);
    float absNdotV = abs(dot(snapN, -rd));
    float fpBase = stAnalyticFootprint(sceneT, OutSize.y, 1.0, absNdotV);
    float vertAtten = 1.0 - smoothstep(26.0, 46.0, abs(relToCenter.y));
    float domainEnv = (1.0 - smoothstep(zoneR * 0.86, zoneR * 1.04, hDist)) * vertAtten;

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

    // 3. A2 均衡极繁美学「量子蓝图态」大地：保留体素立体明暗，拒绝花哨杂乱，留白衬托上方星海与黑洞
    if (bpStrength > 0.003 && bubbleR > 0.5) {
        float insideBubble = (1.0 - smoothstep(bubbleR - 1.6, bubbleR + 0.6, dist3D)) * vertAtten * redrawKeep;
        float bpMask = insideBubble * bpStrength;
        if (bpMask > 0.003) {
            float luma = stLuma(sceneCol);
            // 极夜量子钴蓝基调：保留方块立体受光层次（亮面深钴青、暗面极夜靛黑），一眼识别伪真空重算态
            vec3 bpDark = mix(vec3(0.008, 0.020, 0.058), vec3(0.032, 0.012, 0.062), phase * 0.52);
            vec3 bpMid  = mix(vec3(0.028, 0.095, 0.215), vec3(0.115, 0.038, 0.195), phase * 0.55);
            vec3 bpTone = mix(bpDark, bpMid, smoothstep(0.02, 0.72, luma)) + sceneCol * 0.14;
            worldOut = mix(worldOut, bpTone, bpMask * 0.84);

            // 世界空间锁定毫米级体素棱边微线（仅近中景清晰，远景按距离平滑消退杜绝摩尔纹）
            float voxelDistFade = (1.0 - smoothstep(14.0, 48.0, sceneT)) * bpMask;
            if (voxelDistFade > 0.005) {
                vec3 absMod = surfRel + VacCamFrac.xyz;
                vec2 vUv = stTriplanarVoxelUv(absMod, snapN);
                vec2 vDist = min(fract(vUv), 1.0 - fract(vUv));
                float vEdge = min(vDist.x, vDist.y);
                float vStroke = stAaStrokeFp(vEdge, 0.014, fpBase) * voxelDistFade;
                // 随 3D 缓慢量子呼吸脉动，保持第 1 阶克制亮度绝不喧宾夺主
                float vPulse = 0.55 + 0.45 * sin(hDist * 0.28 - StTime * 1.45);
                vec3 vLineCol = mix(cCyan, cViolet, 0.32) * (vStroke * vPulse * 0.42);
                worldOut += vLineCol;
                domainEmit += vLineCol * 0.45;
            }

            // 缓慢向外扫掠的 3D 等高线量子扫描波（立面/斜坡/建筑同样呈现科幻地形重构感）
            float scanPhase = fract(hDist * 0.055 - StTime * 0.24);
            float scanLine = exp(-pow((scanPhase - 0.5) * 26.0, 2.0));
            float elevContour = stAaStrokeFp(abs(fract((surfRel.y + VacCamFrac.y) * 0.5) - 0.5), 0.022, fpBase * 0.5);
            float contourPulse = scanLine * (0.35 + 0.65 * elevContour) * bpMask * domainEnv;
            vec3 contourCol = mix(cCyan, cGold, 0.22) * (contourPulse * 0.58);
            worldOut += contourCol * 0.55;
            domainEmit += contourCol * 0.78;
        }

        // 真空泡正切过地面的 3D 炽白 6 波长虹彩相变切割带
        float dCut = abs(dist3D - bubbleR);
        float cutBand = exp(-dCut * 1.45) * bpStrength * vertAtten * redrawKeep;
        if (cutBand > 0.004) {
            vec3 cutIrid = stThinFilmIridescence6Band(stSaturate(1.0 - dCut * 0.45), 420.0 + sin(StTime * 3.0) * 60.0, 1.46);
            vec3 cutCol = mix(cutIrid, cWhite, 0.52) * (cutBand * 2.65);
            worldOut += cutCol * 0.55;
            domainEmit += cutCol * 1.15;
        }
    }

    // 4. A1 地表精密星穹刻蚀（六边形度规晶格 + 45° 星轨电路与过孔 + 7 条主干母线 + 7 座锚点光年读数）
    if (etchAlpha > 0.003 && etchR > 0.5 && domainEnv > 0.002) {
        float insideEtch = (1.0 - smoothstep(etchR - 2.2, etchR + 0.5, hDist)) * domainEnv * redrawKeep;
        float eMask = insideEtch * etchAlpha;

        // 4a. 炽白天文星金刻蚀波前锋线（随连续速度积分时钟向外刻画出大阵）
        float dEtchFront = abs(hDist - etchR);
        float etchFront = exp(-dEtchFront * 1.65) * etchAlpha * domainEnv * redrawKeep;
        if (etchFront > 0.004) {
            vec3 frontCol = mix(cGold, cWhite, 0.55) * (etchFront * 2.45);
            worldOut += frontCol * 0.45;
            domainEmit += frontCol * 1.10;
        }

        if (eMask > 0.003) {
            // 仅在大阵尚未进入完全蓝图态前提供克制极夜星盘托底，确保正午草地上刻蚀纹理锐利可读
            float groundPad = eMask * (1.0 - bpStrength * 0.65) * 0.34;
            worldOut = mix(worldOut, worldOut * vec3(0.18, 0.28, 0.48), groundPad);

            // 4b. 大尺度六边形度规晶格（高对比但线条纤细，远距自动抗锯齿）
            vec4 hex = stHexGrid(triUv * 0.24);
            float hexStroke = stAaStrokeFp(hex.z, 0.018, fpBase * 0.24);
            float hexBreath = 0.55 + 0.45 * sin(hex.w * ST_TAU + etchClock * 1.6 - hDist * 0.14);
            float hexFade = 1.0 - smoothstep(22.0, 62.0, sceneT);
            vec3 hexCol = mix(cCyan, cViolet, 0.35 + 0.30 * hex.w) * (hexStroke * hexBreath * hexFade * eMask * 0.52);

            // 4c. 45° 倒角连通星轨电路迹线与发光过孔
            float circuit = stCircuitTracesFp(triUv * 0.34, etchClock * 0.45, fpBase * 0.34);
            float circFade = 1.0 - smoothstep(24.0, 64.0, sceneT);
            vec3 circCol = mix(cCyan, cGold, 0.30) * (circuit * circFade * eMask * 0.72);

            // 4d. 同心精密大阵主环（内环 0.22R / 中环 0.54R / 结界外环 0.96R）
            float rings = 0.0;
            rings = max(rings, stDashedRingFp(relToCenter.xz, zoneR * 0.22, 0.14, 24.0,  etchClock * 0.12, fpBase));
            rings = max(rings, stDashedRingFp(relToCenter.xz, zoneR * 0.56, 0.16, 48.0, -etchClock * 0.08, fpBase) * 0.85);
            rings = max(rings, stDashedRingFp(relToCenter.xz, zoneR * 0.96, 0.22, 72.0,  etchClock * 0.05, fpBase) * 1.15);
            vec3 ringCol = mix(cGold, cCyan, 0.42) * (rings * eMask * 1.15);

            // 4e. 7 条中心→星座锚点高能星轨主干母线 + 7 座锚点靶环/括弧/正立七段光年读数「XX.XX ly」
            vec3 anchorCol = vec3(0.0);
            vec3 anchorEmit = vec3(0.0);
            float upSurface = smoothstep(0.45, 0.85, snapN.y);

            for (int i = 0; i < ST_VAC_STARS; i++) {
                vec4 ap = StarAnchorPos[i];
                float ignite = ap.w;
                if (ignite <= 0.004) {
                    continue;
                }
                vec2 aXZ = ap.xz - VacCenterRad.xz;
                // 中心到锚点的星轨母线
                float dBus = stSegDist(relToCenter.xz, vec2(0.0), aXZ);
                float busLine = stAaStrokeFp(dBus, 0.11, fpBase);
                if (busLine > 0.004) {
                    float segT = clamp(dot(relToCenter.xz, aXZ) / max(dot(aXZ, aXZ), 1.0), 0.0, 1.0);
                    float pulse = 0.45 + 0.55 * sin(segT * 18.0 - etchClock * 3.8 + float(i));
                    vec3 busC = mix(cCyan, cGold, 0.48) * (busLine * pulse * ignite * eMask * 0.92);
                    anchorCol += busC * 0.65;
                    anchorEmit += busC * 0.95;
                }

                // 单座星座锚点局部测绘标尺与七段光年读数（仅在靠近锚点时求值，极致省算力）
                vec2 localXZ = surfRel.xz - ap.xz;
                float aDist = length(localXZ);
                float aRingR = max(2.2, StarAnchorData[i].y);
                if (aDist < aRingR * 2.15) {
                    float aSpin = etchClock * ((i % 2 == 0) ? 0.42 : -0.36) + float(i) * 0.9;
                    float outerR = stDashedRingFp(localXZ, aRingR, 0.11, 18.0, aSpin, fpBase);
                    float innerR = stDashedRingFp(localXZ, aRingR * 0.62, 0.08, 12.0, -aSpin * 1.4, fpBase);
                    float brk = stCornerBracketsFp(localXZ, vec2(aRingR * 1.18), aRingR * 0.34, 0.09, fpBase) * 0.85;
                    float beacon = exp(-(aDist * aDist) / max(aRingR * aRingR * 0.08, 0.25)) * 1.35;

                    float readout = 0.0;
                    if (upSurface > 0.2 && sceneT < 68.0) {
                        // -ap.xz 精确指向相机水平方向，确保玩家从任意角度俯视光年读数永远正立可读！
                        readout = evalAnchorLyReadout(localXZ, -ap.xz, aRingR, StarAnchorData[i].x, fpBase) * upSurface;
                    }

                    vec3 stationBase = mix(cCyan, cGold, 0.42 + 0.25 * StarAnchorData[i].z);
                    vec3 stationGlow = stationBase * ((outerR + innerR * 0.85 + brk) * 1.10)
                        + mix(cGold, cWhite, 0.60) * ((beacon + readout * 1.35) * 1.15);
                    stationGlow *= (ignite * eMask);
                    anchorCol += stationGlow * 0.62;
                    anchorEmit += stationGlow * 1.10;
                }
            }

            vec3 totalEtch = hexCol + circCol + ringCol;
            worldOut += totalEtch * 0.55 + anchorCol;
            domainEmit += totalEtch * 0.92 + anchorEmit;
        }
    }

    // 4b. Step 7.3 A6 掠射防闪烁非 Voronoi 黑体熔融焦痕（焦黑熔渣压暗 + Planck-CIE 黑体冷却裂脉 + A7 随波擦净）
    float scorchReveal = stSaturate(AftermathMeta.x);
    float scorchCool = stSaturate(AftermathMeta.y);
    float craterMouthR = max(AftermathMeta.z, 3.0);
    float scorchAlpha = stSaturate(AftermathMeta.w) * totalAlpha * redrawKeep;
    if (scorchReveal > 0.003 && scorchAlpha > 0.003) {
        float crackUpMask = smoothstep(-0.32, -0.05, snapN.y);
        float crackSlopeSoft = smoothstep(0.08, 0.28, absNdotV);
        float fpCrack = max(fpBase, 0.016 / max(absNdotV, 0.22));
        float effScorch = scorchAlpha * vertAtten * crackUpMask * crackSlopeSoft;
        if (effScorch > 0.003) {
            float charMask;
            float veinCore;
            float veinHalo;
            float heatBias;
            evalVacuumMoltenCracks(
                relToCenter.xz, hDist, craterMouthR, zoneR * 0.78,
                scorchReveal, VacTimeline.w, fpCrack,
                charMask, veinCore, veinHalo, heatBias
            );
            if (charMask > 0.003 || veinCore > 0.003 || veinHalo > 0.003) {
                float charDark = stSaturate(charMask * (0.76 - 0.34 * scorchCool) * effScorch);
                worldOut = mix(worldOut, max(worldOut * 0.20, vec3(0.005, 0.007, 0.015)), charDark);

                float localHeat = stSaturate((1.0 - scorchCool * 0.88) + heatBias);
                vec3 bbCol = stSampleBlackbodyLut(Sampler2, mix(1150.0, 9600.0, localHeat));
                vec3 starMelt = mix(mix(cViolet, cCyan, 0.45), cWhite, smoothstep(0.55, 0.96, localHeat));
                vec3 moltenCol = mix(bbCol, starMelt, 0.42 * smoothstep(0.32, 0.92, localHeat));
                float heatEnergy = (5.2 - 3.9 * scorchCool) * smoothstep(0.05, 0.28, localHeat);
                vec3 crackEmit = moltenCol * ((veinCore * 1.60 + veinHalo * 0.36) * heatEnergy * effScorch);
                worldOut += stSoftKneeClamp(crackEmit, 0.58) * 0.52;
                domainEmit += stSoftKneeClamp(crackEmit, 0.16);
            }
        }
    }

    // 5. 动态天顶奇点/黑洞世界表面重打光 + 双频焦散（让天穹奇观真正照亮地面、崖壁、树木与建筑）
    if (VacLight.w > 0.004 && domainEnv > 0.002) {
        vec3 lightTint = mix(cCyan, cViolet, 0.28 + 0.32 * phase);
        vec3 relight = stWorldRelight(
            surfRel, snapN, VacLight.xyz, lightTint,
            zoneR * 0.95, VacLight.w * domainEnv * redrawKeep * totalAlpha,
            0.65, StTime
        );
        worldOut += relight * 0.72;
        domainEmit += relight * 0.28;
    }

    // 6. A7 现实重绘波前缘发光叠加
    worldOut += redrawRimGlow * 0.55;
    domainEmit += redrawRimGlow;

    outColor = vec4(max(stSanitize(worldOut), vec3(0.0)), 1.0);
    outEmit = vec4(max(stSanitize(prevEmit + extraEmit + domainEmit), vec3(0.0)), 1.0);
}
