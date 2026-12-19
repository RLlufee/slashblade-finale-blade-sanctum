#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:ab_sa_common.glsl>

// =================================================================================================
// 湮灭之刃 3.0 SA 专属实景天穹奇观：「天空碎裂镜穹（Shattered Sky Mirror Dome）」
// 阶段：Stage 2e SKY（双输出 outColor + outEmit，仅作用于 depth >= 0.9999 天空像素，0 污染建筑）
// 与无尽星空“星云云洞” 0% 同质化：
//   将现实蓝天/夜空击碎为多尺度非均匀玻璃碎镜多边形，镜片错位倾斜折射，
//   中心破口深处透出原画 annihilation_blade.png 右上角冷蓝崩解碎星深渊 + 4D 高维星轨，
//   余韵期由外向内沿裂隙缝合，冰青缝合线逐段收束归还晴空！
// =================================================================================================

uniform sampler2D Sampler0; // 当前线性场景色
uniform sampler2D Sampler1; // 世界深度 R32F
uniform sampler2D Sampler2; // 64×64 蓝噪声
uniform sampler2D PrevSceneEmit; // 上游 SceneEmit（可选，用于无缝叠加）

uniform mat4 InvProj;
uniform mat4 InvView;
uniform vec2 OutSize;
uniform float StTime;
uniform vec4 FrameMeta;

uniform vec4 SkyAnchor; // xyz = 爆心天顶方向（世界单位向量）, w = 碎裂镜穹总强度 (0..1)
uniform vec4 SkyState;  // x = 破口张开度 (0..1), y = 缝合愈合进度 (0..1), z = 爆轰闪冲 (0..1), w = 蓝图混合 (0..1)
uniform vec4 SkyMeta;   // x = 是否有上游 SceneEmit (0/1), y = 随机种子, z = 裂纹密集度, w = 0

in vec2 texCoord;
out vec4 outColor;
out vec4 outEmit;

void main() {
    vec2 uv = texCoord;
    vec3 baseCol = max(stSanitize(textureLod(Sampler0, uv, 0.0).rgb), vec3(0.0));
    vec3 baseEmit = (SkyMeta.x > 0.5) ? max(stSanitize(textureLod(PrevSceneEmit, uv, 0.0).rgb), vec3(0.0)) : vec3(0.0);

    float rawDepth = textureLod(Sampler1, uv, 0.0).r;
    float intensity = clamp(SkyAnchor.w, 0.0, 1.0);
    if (rawDepth < 0.99985 || intensity <= 0.002) {
        outColor = vec4(baseCol, 1.0);
        outEmit = vec4(baseEmit, 0.0);
        return;
    }

    // 精确重构世界空间视线方向
    vec4 ndc = vec4(uv * 2.0 - 1.0, 1.0, 1.0);
    vec4 viewDir4 = InvProj * ndc;
    vec3 viewDir = normalize(viewDir4.xyz / max(abs(viewDir4.w), 1.0e-5));
    vec3 worldDir = normalize((InvView * vec4(viewDir, 0.0)).xyz);

    vec3 zenithDir = normalize(SkyAnchor.xyz + vec3(0.0, 0.001, 0.0));
    // 构造围绕天穹裂口中心的局部正交切平面基
    vec3 refAxis = (abs(zenithDir.y) > 0.92) ? vec3(1.0, 0.0, 0.0) : vec3(0.0, 1.0, 0.0);
    vec3 tangentU = normalize(cross(refAxis, zenithDir));
    vec3 tangentV = normalize(cross(zenithDir, tangentU));

    float cosAng = clamp(dot(worldDir, zenithDir), -1.0, 1.0);
    float angDist = acos(cosAng); // 0 = 正对裂口中心，PI/2 = 90° 外
    vec2 domeCoord = vec2(dot(worldDir, tangentU), dot(worldDir, tangentV)) / max(0.35 + max(cosAng, 0.0) * 0.65, 0.35);

    float openAmt = clamp(SkyState.x, 0.0, 1.0);
    float healProg = clamp(SkyState.y, 0.0, 1.0);
    float blastFlash = clamp(SkyState.z, 0.0, 1.0);
    float bpMix = clamp(SkyState.w, 0.0, 1.0);
    float seed = SkyMeta.y;

    // 随天空高度压暗地平线防与地形接缝违和
    float horizonFade = smoothstep(-0.04, 0.14, worldDir.y);
    float activeMask = intensity * horizonFade;

    // 多尺度 Voronoi 玻璃碎镜穹顶（粗块 + 细裂）
    float density = mix(3.4, 5.2, clamp(SkyMeta.z, 0.0, 1.0));
    vec4 vorBig = abSaVoronoiShards(domeCoord * density + vec2(seed * 11.3, seed * 7.1), 0.88);
    vec4 vorFine = abSaVoronoiShards(domeCoord * (density * 2.35) + vec2(seed * 5.7, -seed * 13.1), 0.92);

    float shardId = vorBig.y;
    // 每块天空镜片随开裂进度与愈合进度错峰脱落/归位
    float shatterRadius = mix(0.28, 1.38, openAmt) * (1.0 - healProg * 0.88);
    float shardThreshold = shatterRadius - shardId * 0.28;
    float inVoidHole = 1.0 - smoothstep(shardThreshold - 0.16, shardThreshold + 0.06, angDist);
    float inCrackZone = 1.0 - smoothstep(shatterRadius * 1.15, shatterRadius * 1.85, angDist);

    // 1. 破碎镜面区：真实天空被碎镜按块错位折射并冷靛压暗，边缘带极锐冰青切缝
    vec2 shardTilt = (abSaHash22(vec2(shardId * 47.3, seed)) - 0.5) * 0.065 * inCrackZone * activeMask;
    vec2 refrUv = clamp(uv + shardTilt, vec2(0.002), vec2(0.998));
    vec3 refrSky = max(stSanitize(textureLod(Sampler0, refrUv, 0.0).rgb), vec3(0.0));
    float skyLuma = stLuma(refrSky);
    vec3 cooledSky = mix(refrSky, vec3(skyLuma) * AB_SA_ROYAL * 0.55 + AB_SA_ABYSS * 1.4, activeMask * (0.55 * inCrackZone + 0.30));

    // 镜片折面微光泽（只点亮部分迎光镜片，避免均质网格）
    float facetGlint = smoothstep(0.68, 0.98, shardId) * inCrackZone * 0.14;
    cooledSky += AB_SA_SILVER * facetGlint;

    // 2. 破口深处：极夜冷蓝碎星深渊 + 原画冷蓝星核微芒 + 4D 超立方体投影星轨
    vec3 abyssStar = abSaDeepStarfield(worldDir, StTime);
    float rNorm = length(domeCoord);
    float corePulse = exp(-rNorm * rNorm * 4.5);
    float spiralNoise = stFbm2(domeCoord * 3.8 + vec2(StTime * 0.05, -StTime * 0.04));
    vec3 shatteredCore = AB_SA_ROYAL * (corePulse * (0.45 + 0.55 * spiralNoise))
                       + AB_SA_INDIGO * (exp(-rNorm * rNorm * 2.2) * spiralNoise * 0.38)
                       + AB_SA_CYAN * (exp(-abs(rNorm - 0.42) * 18.0) * 0.35);

    vec2 tess = abSaTesseractField(domeCoord * 1.35, StTime * 0.45 + seed * 6.28, 0.72);
    float tessWire = exp(-tess.x * 62.0) * smoothstep(1.15, 0.12, rNorm);
    vec3 tessCol = mix(AB_SA_CYAN, AB_SA_SILVER, tess.y) * (tessWire * 0.95);

    vec3 deepVoid = abyssStar + shatteredCore + tessCol;

    // 3. 极锐 1~2px 碎镜接缝与愈合拉链锋线（玻璃切锋而非宽糊蜂窝网！）
    float bigEdge = 1.0 - smoothstep(0.0018, 0.0095, vorBig.x);
    float fineEdge = (1.0 - smoothstep(0.0012, 0.0062, vorFine.x)) * smoothstep(0.45, 0.95, inCrackZone);
    float healFront = exp(-pow((angDist - shatterRadius) * 16.0, 2.0)) * smoothstep(0.02, 0.15, healProg) * (1.0 - healProg);

    vec3 crackEmit = mix(AB_SA_CYAN, AB_SA_SILVER, 0.35) * (bigEdge * inCrackZone * 1.95 + fineEdge * 0.95)
                   + mix(AB_SA_CYAN, AB_SA_MAGENTA, blastFlash * 0.45) * (bigEdge * inVoidHole * 1.55)
                   + AB_SA_STAR_WHITE * (healFront * 3.4)
                   + mix(AB_SA_CYAN, AB_SA_STAR_WHITE, 0.5) * (tessWire * inVoidHole * (1.45 + 2.0 * blastFlash));

    // 合成天空色彩
    vec3 skyResult = mix(cooledSky, deepVoid, inVoidHole * activeMask);
    skyResult = mix(baseCol, skyResult, activeMask);
    vec3 skyEmit = crackEmit * activeMask;

    // 蓝图域覆写：纯黑墨穹 × 极锐瓷白镜缝与 4D 线框
    if (bpMix > 0.005) {
        vec3 bpSky = AB_SA_BP_INK + AB_SA_BP_PAPER * clamp((bigEdge * inCrackZone * 0.85 + tessWire * inVoidHole * 0.95), 0.0, 1.0);
        skyResult = mix(skyResult, bpSky, bpMix * activeMask);
        skyEmit = mix(skyEmit, AB_SA_BP_PAPER * ((bigEdge * inCrackZone + tessWire * inVoidHole) * 1.8 * activeMask), bpMix);
    }

    outColor = vec4(max(stSanitize(skyResult), vec3(0.0)), 1.0);
    outEmit = vec4(min(max(stSanitize(baseEmit + skyEmit), vec3(0.0)), vec3(9.5)), 0.0);
}
