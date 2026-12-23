#version 150

#moj_import <annihilationbladeex:st_common.glsl>
#moj_import <annihilationbladeex:st_optics.glsl>
#moj_import <annihilationbladeex:ab_spatial_refraction.glsl>

// =================================================================================================
// 湮灭之刃背后常驻特效「多层空间破裂」五层 Body Pass（OpenGL 3.2 Core / GLSL 150）
//   - 避免递减 smoothstep、动态分支导数、保留关键字与活动 FBO 自采样；
//   - 以蓝黑、深蓝、皇家蓝、靛紫为主体色，冰青与铂银白用于边缘与脉冲，
//     洋红仅在裂口过载、拔刀峰值或少数分叉短暂出现；
//   - 双面分离晶体渲染：SubPass 1 (GL_FRONT) 绘制深蓝/靛紫内壁全反射以避免白天发灰，
//     SubPass 2 (GL_BACK) 绘制折射错位场景、多面折角高光、色散倒角与细裂边。
// =================================================================================================
uniform sampler2D Sampler0; // R32F 主世界深度（防穿墙与前景鬼影保护）
uniform sampler2D Sampler1; // 线性 HDR 主场景 SceneA
uniform sampler2D Sampler2; // 3×2 RGBA16F WorldCapture 立方环境图集（实景折射源）
uniform sampler2D Sampler3; // 64×64 Blue Noise
uniform sampler3D Noise3D;  // GL_TEXTURE12: 64³ 体积噪声

uniform mat4 ProjMat;
uniform float StTime;
uniform vec2 OutSize;
uniform vec4 HaloParams;    // x=0(body), y=0, z=0, w=globalAlpha
uniform vec4 PhaseState;    // x=liberationPhase, y=blueprintPhase, z=combatEnergy, w=hasNoise3D
uniform vec4 CaptureMeta;   // x=hasWorldCapture(>0.5), y=faceSize, z=arcSweepBoost, w=riftOpenness
uniform vec4 SubPassParams; // x=subPassMode(0=通用,1=晶体内壁GL_FRONT,2=晶体外壁GL_BACK), y=unsheatheTear, z=sheatheSeal, w=anticipation

in vec4 vColor;
in vec2 vUv;
in vec3 vWorldRelPos;
in vec3 vWorldNormal;
in vec3 vViewNormal;
in vec3 vViewPos;
in float vViewDist;
in vec3 vPack;
flat in int vPartType;
flat in int vItemIdx;

out vec4 fragColor;

float linearizeSceneDepth(float depthVal) {
    if (depthVal >= 0.9999) {
        return 10000.0;
    }
    float ndc = depthVal * 2.0 - 1.0;
    return ProjMat[3][2] / (ndc + ProjMat[2][2]);
}

// 碎镜片内原点放射出的 1 条折弯主裂纹与 2 条分叉细纹（保持递增 smoothstep 参数）
float evalImpactBranchCracks(vec2 uv, float seed) {
    vec2 p = uv - 0.5;
    float impAng = seed * ST_TAU * 1.618 + 0.42;
    vec2 impact = vec2(cos(impAng), sin(impAng)) * 0.36;
    vec2 rel = p - impact;

    float dirAng = impAng + ST_PI + (fract(seed * 7.31) - 0.5) * 0.66;
    vec2 fwd = vec2(cos(dirAng), sin(dirAng));
    vec2 lat = vec2(-fwd.y, fwd.x);

    float along = dot(rel, fwd);
    float perp = dot(rel, lat);
    float inFront = smoothstep(-0.015, 0.020, along);

    float bendAt = 0.21 + 0.14 * fract(seed * 5.17);
    float bendSlope = (fract(seed * 11.3) > 0.5) ? 0.36 : -0.36;
    float mainAxis = max(0.0, along - bendAt) * bendSlope;
    float mainDist = abs(perp - mainAxis);
    float mainWidth = mix(0.0064, 0.0020, clamp(along / 0.58, 0.0, 1.0));
    float mainFade = (1.0 - smoothstep(0.30, 0.60, along)) * inFront;
    float mainCrack = exp(-pow(mainDist / mainWidth, 2.0)) * mainFade;

    float br1Along = along - (0.10 + 0.06 * fract(seed * 3.91));
    float br1Dist = abs(perp + br1Along * bendSlope * 1.48);
    float br1Mask = smoothstep(0.0, 0.024, br1Along) * (1.0 - smoothstep(0.14, 0.30, br1Along));
    float br1Crack = exp(-pow(br1Dist / 0.0034, 2.0)) * br1Mask * 0.72;

    float br2Along = along - bendAt;
    float br2Dist = abs(perp + br2Along * bendSlope * 1.08);
    float br2Mask = smoothstep(0.0, 0.020, br2Along) * (1.0 - smoothstep(0.10, 0.24, br2Along));
    float br2Crack = exp(-pow(br2Dist / 0.0026, 2.0)) * br2Mask * 0.56;

    float impPin = exp(-dot(rel, rel) * 190.0) * 0.48;
    return stSaturate(mainCrack + br1Crack + br2Crack + impPin);
}

// 透明折射薄片上的稀疏短空间裂纹
float evalPaneShortCracks(vec2 uv, float seed) {
    vec2 p = uv - 0.5;
    float angA = seed * ST_TAU + 0.55;
    vec2 fA = vec2(cos(angA), sin(angA));
    vec2 lA = vec2(-fA.y, fA.x);
    vec2 qA = p - vec2(sin(seed * 11.0), cos(seed * 7.0)) * 0.16;
    float alongA = dot(qA, fA);
    float perpA = abs(dot(qA, lA) - max(0.0, alongA - 0.08) * 0.28);
    float maskA = smoothstep(-0.18, -0.14, alongA) * (1.0 - smoothstep(0.14, 0.22, alongA));
    float cA = exp(-pow(perpA / 0.0042, 2.0)) * maskA;

    float angB = angA + 1.18;
    vec2 fB = vec2(cos(angB), sin(angB));
    vec2 lB = vec2(-fB.y, fB.x);
    float alongB = dot(qA - fA * 0.04, fB);
    float perpB = abs(dot(qA - fA * 0.04, lB));
    float maskB = smoothstep(0.0, 0.02, alongB) * (1.0 - smoothstep(0.09, 0.16, alongB));
    float cB = exp(-pow(perpB / 0.0030, 2.0)) * maskB * 0.72;

    return stSaturate(cA + cB);
}

// 碎镜片连续解析折面法线（1 条斜向主折脊与 1 条偏角次切面，避免三角扇内部辐射折线）
vec3 evalShardCrystalFacetN(vec3 baseN, vec2 uv, float seed, out float outRidge) {
    vec3 T, B;
    stSafeOrthoBasis(baseN, T, B);
    vec2 p = uv - 0.5;
    float ang1 = seed * ST_TAU * 1.37 + 0.68;
    vec2 a1 = vec2(cos(ang1), sin(ang1));
    float d1 = dot(p, a1) - (fract(seed * 4.73) - 0.5) * 0.14;
    float side1 = smoothstep(-0.022, 0.022, d1) * 2.0 - 1.0;

    float ang2 = ang1 + 1.12;
    vec2 a2 = vec2(cos(ang2), sin(ang2));
    float d2 = dot(p, a2) - (0.16 + 0.08 * fract(seed * 7.19));
    float side2 = smoothstep(-0.024, 0.024, d2);

    vec2 tilt = a1 * (side1 * 0.22) + a2 * (side2 * 0.16) + p * 0.10;
    vec3 facetedN = normalize(baseN + T * tilt.x + B * tilt.y);
    float ridge1 = exp(-pow(d1 / 0.0085, 2.0));
    float ridge2 = exp(-pow(d2 / 0.0095, 2.0)) * 0.62;
    outRidge = stSaturate(max(ridge1, ridge2));
    return facetedN;
}

// 冷色天光-地平线镜面反射（区分镜片上下明暗层次，避免平涂）
vec3 evalSkyHorizonCrystalRefl(vec3 reflDir, float phase) {
    float ry = reflDir.y;
    vec3 deepGround = abPhaseAbyss(phase) * 0.90;
    vec3 horizonBlue = mix(vec3(0.026, 0.125, 0.360), vec3(0.055, 0.110, 0.460), phase);
    vec3 upperCyanSky = mix(vec3(0.085, 0.340, 0.540), vec3(0.145, 0.360, 0.640), phase);
    float upMask = smoothstep(-0.18, 0.52, ry);
    float horizonBand = exp(-pow((ry - 0.04) / 0.18, 2.0));
    vec3 skyCol = mix(deepGround, upperCyanSky, upMask) + horizonBlue * (horizonBand * 0.55);
    // 掠角冷银高光带
    float zenithSheen = smoothstep(0.42, 0.92, ry) * (0.55 + 0.45 * sin(reflDir.x * 3.1 + reflDir.z * 2.4));
    skyCol += mix(abPhaseCyan(phase), abPhaseSilver(phase), 0.58) * (zenithSheen * 0.18);
    return max(stSanitize(skyCol), vec3(0.0));
}

// 将采样场景压暗并映射为冰蓝/皇家蓝滤色（保留地形与天际线明暗差，减少绿偏与灰紫）
vec3 gradeWorldToObsidianIndigo(vec3 worldRaw, float phase, float preserveContrast) {
    vec3 safeW = max(stSanitize(worldRaw), vec3(0.0));
    float luma = stLuma(safeW);
    vec3 compressed = safeW / (1.0 + luma * 0.92);
    // 海蓝/深蓝光学滤镜（保留适量青绿通道，抑制粉紫偏移）
    vec3 coldGrade = compressed * vec3(0.16, 0.40, 0.76);
    float contrastCurve = stSafePow(stSaturate(luma * 1.10), 1.45);
    vec3 royalTint = mix(abPhaseAbyss(phase) * 0.85, abPhaseRoyalBlue(phase) * 0.32 + abPhaseCyan(phase) * 0.07, contrastCurve);
    return mix(royalTint, coldGrade * (0.34 + 0.30 * preserveContrast) + royalTint * 0.24, 0.78);
}

// 防前景鬼影的错位实景穿透采样（优先 WorldCapture 360° 立方图集，回落至带深度保护的 SceneA）
vec3 sampleDislocatedWorld(
    vec2 screenUv,
    vec3 refractedDirWorld,
    vec2 ssrShift,
    float dispScale,
    float fragLinearDist,
    float hasCapture,
    float faceSize,
    out float outWorldValid
) {
    outWorldValid = 0.0;
    if (hasCapture > 0.5) {
        vec3 tA, bA;
        stSafeOrthoBasis(refractedDirWorld, tA, bA);
        vec4 sR = abSampleWorldCubeAtlas(Sampler2, refractedDirWorld + tA * dispScale, faceSize);
        vec4 sG = abSampleWorldCubeAtlas(Sampler2, refractedDirWorld, faceSize);
        vec4 sB = abSampleWorldCubeAtlas(Sampler2, refractedDirWorld - tA * dispScale, faceSize);
        float isTerrain = 1.0 - smoothstep(18000.0, 50000.0, sG.a);
        outWorldValid = mix(0.45, 0.90, isTerrain);
        return vec3(sR.r, sG.g, sB.b);
    }
    vec2 targetUv = clamp(screenUv + ssrShift, vec2(0.004), vec2(0.996));
    ivec2 dim = textureSize(Sampler0, 0);
    ivec2 sPx = clamp(ivec2(targetUv * vec2(dim)), ivec2(0), dim - ivec2(1));
    float sampleLin = linearizeSceneDepth(texelFetch(Sampler0, sPx, 0).r);
    if (sampleLin > fragLinearDist - 0.08) {
        vec2 uvR = clamp(targetUv + vec2(dispScale * 0.26, -dispScale * 0.12), vec2(0.004), vec2(0.996));
        vec2 uvB = clamp(targetUv - vec2(dispScale * 0.26, -dispScale * 0.12), vec2(0.004), vec2(0.996));
        outWorldValid = 0.78;
        return vec3(
            textureLod(Sampler1, uvR, 0.0).r,
            textureLod(Sampler1, targetUv, 0.0).g,
            textureLod(Sampler1, uvB, 0.0).b
        );
    }
    return vec3(0.0);
}

// 中心裂口 3D 视差内腔（暗底、错位旋转场景轮廓与 3 层视差背景）
vec3 evalRiftPortalInterior(
    vec2 screenUv,
    vec3 rayDirWorld,
    vec3 cavityNormal,
    vec2 cavityUv,
    float phase,
    float combat,
    float tear,
    float fragLinearDist,
    float hasCapture,
    float faceSize,
    float hasNoise3D
) {
    vec3 T, B;
    stSafeOrthoBasis(cavityNormal, T, B);
    float ndv = max(abs(dot(cavityNormal, -rayDirWorld)), 0.26);
    vec2 viewTan = clamp(vec2(dot(-rayDirWorld, T), dot(-rayDirWorld, B)) / ndv, vec2(-1.6), vec2(1.6));

    // 错位场景方向（横向剪切与视差位移）
    vec2 portalShift = vec2((cavityUv.x - 0.5) * 0.085 + 0.042, (cavityUv.y - 0.5) * 0.032 - 0.018) + viewTan * 0.035;
    vec3 worldDir = normalize(rayDirWorld + T * (portalShift.x * 2.8) + B * (portalShift.y * 2.2));

    float worldValid = 0.0;
    vec3 rawWorld = sampleDislocatedWorld(
        screenUv, worldDir, portalShift * 0.85, 0.022, fragLinearDist, hasCapture, faceSize, worldValid
    );
    vec3 gradedWorld = gradeWorldToObsidianIndigo(rawWorld, phase, 0.92);

    // 3 层深度视差纹理（随视角移动偏移）
    vec2 deepUv = cavityUv + viewTan * 0.14;
    vec3 abyss = abEvalAbyssRiftParallax(normalize(rayDirWorld + T * viewTan.x * 0.22), deepUv, 0.17, phase, StTime, Noise3D, hasNoise3D);

    // 裂口中心保持低亮度暗底，向内壁过渡处显示错位冷蓝场景轮廓与深层纹理
    float wallProx = abs(cavityUv.x - 0.5) * 2.0; // 0=最深中脊, 1=切口内唇
    float deepWellMask = 1.0 - smoothstep(0.04, 0.56, wallProx);
    float worldBand = smoothstep(0.12, 0.82, wallProx) * (1.0 - smoothstep(0.94, 1.0, wallProx));

    // 内腔斜向纹理（为暗底增加空间层次）
    float riftStrata = stSafePow(0.5 + 0.5 * sin((cavityUv.y * 14.0 + viewTan.y * 2.4) + sin(cavityUv.x * 8.0 + StTime * 0.5) * 1.2), 5.0);
    vec3 darkCore = vec3(0.0002, 0.0007, 0.0036)
        + abyss * (0.42 + 0.26 * combat)
        + abPhaseRoyalBlue(phase) * (riftStrata * 0.068 * (1.0 - deepWellMask * 0.45));
    vec3 portalWall = mix(darkCore, gradedWorld * (1.35 + 0.42 * combat) + abyss * 0.42, worldValid * (0.56 + 0.44 * worldBand));
    vec3 interior = mix(portalWall, darkCore, deepWellMask * 0.54);

    // 拔刀/过载时刻在内壁叠加低亮度皇家蓝与洋红
    float wallRim = smoothstep(0.76, 0.99, wallProx);
    interior += abPhaseRoyalBlue(phase) * (wallRim * (0.14 + 0.16 * combat))
        + abPhaseElectricIndigo(phase) * (wallRim * (0.06 + 0.14 * combat))
        + abPhaseMagenta(phase) * (wallRim * (tear * 0.62 + phase * 0.16));
    return max(stSanitize(interior), vec3(0.0));
}

void main() {
    // -- 一致控制流导数预求值，避免动态分支内未定义行为
    float normalCrease = length(dFdx(vWorldNormal)) + length(dFdy(vWorldNormal));
    vec2 screenUv = clamp(gl_FragCoord.xy / max(OutSize, vec2(1.0)), vec2(0.002), vec2(0.998));

    ivec2 depthDim = textureSize(Sampler0, 0);
    ivec2 depthPx = clamp(ivec2(gl_FragCoord.xy), ivec2(0), depthDim - ivec2(1));
    float sceneDepth = texelFetch(Sampler0, depthPx, 0).r;
    float sceneLinear = linearizeSceneDepth(sceneDepth);
    if (sceneDepth < 0.9999 && vViewDist > sceneLinear + 0.06) {
        discard;
    }

    float seed = vColor.r;
    float auxW = vColor.g;
    float energyW = vColor.b * 4.0;
    float alpha = stSaturate(vColor.a * HaloParams.w);
    if (alpha <= 0.004) {
        discard;
    }

    float phase = stSaturate(PhaseState.x);
    float blueprint = stSaturate(PhaseState.y);
    float combat = stSaturate(PhaseState.z);
    float hasNoise3D = PhaseState.w;
    int subPass = int(SubPassParams.x + 0.5);
    float tear = stSaturate(SubPassParams.y);

    vec3 viewDirWorld = normalize(-vWorldRelPos + vec3(0.0, 0.0, 1.0e-6));
    vec3 Nraw = normalize(vWorldNormal + vec3(0.0, 1.0e-6, 0.0));
    float facingSign = dot(Nraw, viewDirWorld);
    vec3 N = (facingSign >= 0.0) ? Nraw : -Nraw;
    float ndv = stSaturate(dot(N, viewDirWorld));
    float fresnel = stSafePow(1.0 - ndv, 3.0);

    vec3 cAbyss = abPhaseAbyss(phase);
    vec3 cRoyal = abPhaseRoyalBlue(phase);
    vec3 cIndigo = abPhaseElectricIndigo(phase);
    vec3 cCyan = abPhaseCyan(phase);
    vec3 cSilver = abPhaseSilver(phase);
    vec3 cMagenta = abPhaseMagenta(phase);
    vec3 cWhite = abPhaseIceWhite(phase);

    vec3 colLin = vec3(0.0);
    float outAlpha = alpha;
    float bpLine = 0.0;
    float bpMinor = 0.0;

    if (vPartType == 0) {
        // -- 0. 中心裂口暗腔（视差与错位场景轮廓）
        vec3 rayDir = normalize(vWorldRelPos + vec3(0.0, 0.0, 1.0e-6));
        float tipEnv = smoothstep(0.0, 0.06, vUv.y) * (1.0 - smoothstep(0.94, 1.0, vUv.y));
        colLin = evalRiftPortalInterior(
            screenUv, rayDir, N, vUv, phase, combat, tear, vViewDist, CaptureMeta.x, CaptureMeta.y, hasNoise3D
        );
        float wallEdge = smoothstep(0.78, 1.0, abs(vUv.x - 0.5) * 2.0);
        outAlpha = stSaturate(alpha * (0.96 + 0.03 * tipEnv));
        bpLine = wallEdge * 0.85;
    } else if (vPartType == 1) {
        // -- 1. 中心裂口前外折唇、后错位暗唇与 3 条不等长分叉
        float distOut = vUv.x; // 0=紧贴暗腔切口 -> 1=向外收束
        float tipEnv = smoothstep(0.0, 0.07, vUv.y) * (1.0 - smoothstep(0.93, 1.0, vUv.y));
        float rimBright = vPack.x;
        bool isBranch = (vItemIdx == 2);
        float isFrontGeo = vPack.z; // 1.0=前外折层, 0.6=分叉, 0.0=后错位层
        float nearViewerLayer = isBranch ? 0.88 : ((facingSign >= 0.0) ? isFrontGeo : (1.0 - isFrontGeo));

        float razorCut = exp(-pow(distOut / 0.15, 2.0));
        float crystalLip = 1.0 - smoothstep(0.04, 0.76, distOut);
        float outerFade = (1.0 - smoothstep(0.48, 1.0, distOut)) * tipEnv;

        // 门控洋红权重：待机保持蓝黑/冰青，仅在拔刀过载、高解放态或分叉脉冲时叠加洋红
        float magGate = stSaturate(tear * 1.15 + phase * 0.58 + (isBranch ? (0.06 + 0.24 * combat) : 0.0));

        vec3 nearCol = mix(cAbyss * 1.2 + cRoyal * 0.18, mix(cCyan, cWhite, 0.46), razorCut * rimBright)
            + cRoyal * (crystalLip * 0.24)
            + cIndigo * (crystalLip * (0.12 + 0.18 * combat))
            + cMagenta * (razorCut * magGate * rimBright * 0.85);
        // 远层与后错位折面改用低亮度黑蓝/皇家蓝，抑制高饱和粉紫边缘
        vec3 farCol = cAbyss * 1.1
            + cRoyal * (crystalLip * 0.24 + razorCut * 0.18 * rimBright)
            + cIndigo * (razorCut * (0.14 + 0.22 * combat) * rimBright)
            + cCyan * (razorCut * 0.10 * rimBright)
            + cMagenta * (razorCut * magGate * 0.62);

        colLin = mix(farCol, nearCol, nearViewerLayer);
        float bodyMask = mix(crystalLip * 0.88, max(crystalLip * 0.66, razorCut * (0.78 + 0.22 * rimBright)), nearViewerLayer);
        outAlpha = stSaturate(alpha * bodyMask * outerFade);
        if (outAlpha <= 0.004) {
            discard;
        }
        bpLine = razorCut * mix(0.48, 1.00, nearViewerLayer) * rimBright;
    } else if (vPartType == 2) {
        // -- 2. 八片非凸主碎镜（深蓝玻璃体、解析折面法线、天光反射与错位折射）
        float edgeDist = vPack.x;
        float dirRim = vPack.y;
        float affinity = vPack.z;
        float ior = 1.62;
        float facetRidge = 0.0;
        vec3 Nface = evalShardCrystalFacetN(N, vUv, seed, facetRidge);
        float ndvF = stSaturate(dot(Nface, viewDirWorld));
        float fresnelF = stSafePow(1.0 - ndvF, 2.8);
        float sinThetaI = sqrt(max(0.0, 1.0 - ndvF * ndvF));
        float tirFactor = smoothstep(0.44, 0.68, sinThetaI);

        if (subPass == 1) {
            // -- SubPass 1（GL_FRONT 剔除正面，绘制深蓝内壁全反射以抑制紫偏）
            vec3 internalRefl = reflect(normalize(vWorldRelPos + vec3(0.0, 0.0, 1.0e-6)), Nface);
            vec3 innerAbyss = abEvalAbyssRiftParallax(internalRefl, vUv, seed, phase, StTime, Noise3D, hasNoise3D);
            vec3 gemAbsorb = mix(cAbyss * 0.90 + cRoyal * 0.036, cAbyss * 0.82 + cRoyal * 0.052 + cIndigo * 0.018, smoothstep(0.25, 0.88, seed));
            vec3 tirSheen = cRoyal * (tirFactor * 0.16)
                + cCyan * (tirFactor * fresnelF * 0.18)
                + cIndigo * (tirFactor * 0.06);
            colLin = gemAbsorb + innerAbyss * (0.20 + 0.28 * tirFactor) + tirSheen;
            outAlpha = stSaturate(alpha * 0.90);
            bpLine = smoothstep(0.955, 0.996, edgeDist) * 0.45;
        } else {
            // -- SubPass 2（GL_BACK 外晶面）：半透明海蓝折射、天光反射与折面高光
            vec3 rayDir = normalize(vWorldRelPos + vec3(0.0, 0.0, 1.0e-6));
            vec3 refractedDir = refract(rayDir, Nface, 1.0 / ior);
            if (dot(refractedDir, refractedDir) < 1.0e-4) {
                refractedDir = reflect(rayDir, Nface);
            }
            vec3 reflDir = reflect(rayDir, Nface);
            float twistAng = (fract(seed * 3.17) - 0.5) * 1.12 + sin(StTime * 0.35 + seed * 6.28) * 0.05;
            vec2 rotXZ = stRot2(twistAng) * refractedDir.xz;
            vec3 skewedDir = normalize(vec3(rotXZ.x, refractedDir.y + (fract(seed * 5.71) - 0.5) * 0.28, rotXZ.y));

            vec2 ssrShift = vViewNormal.xy * 0.052 + (stRot2(twistAng) * (vUv - 0.5)) * 0.072;
            float dispScale = 0.016 + (1.0 - ndvF) * 0.020;
            float worldValid = 0.0;
            vec3 rawWorld = sampleDislocatedWorld(
                screenUv, skewedDir, ssrShift, dispScale, vViewDist, CaptureMeta.x, CaptureMeta.y, worldValid
            );
            vec3 gradedWorld = gradeWorldToObsidianIndigo(rawWorld, phase, 0.95);
            vec3 skyMirror = evalSkyHorizonCrystalRefl(reflDir, phase);

            // 深蓝玻璃体底色、错位场景折射与天空明暗过渡
            vec3 abyssDepth = abEvalAbyssRiftParallax(skewedDir, vUv, seed, phase, StTime, Noise3D, hasNoise3D);
            vec3 royalBody = mix(cAbyss * 0.85 + cRoyal * 0.045, cAbyss * 0.78 + cRoyal * 0.060 + cIndigo * 0.022, smoothstep(0.24, 0.86, seed));
            vec3 mirrorGlass = mix(royalBody + abyssDepth * 0.28, gradedWorld * 0.86 + royalBody * 0.32 + abyssDepth * 0.14, worldValid * 0.86);
            mirrorGlass += skyMirror * (0.34 + 0.52 * fresnelF);

            // 折面双光高光与低权重对角反光带
            vec3 lightMain = normalize(vec3(0.38, 0.84, 0.40));
            vec3 lightBack = normalize(vec3(-0.52, 0.26, -0.80));
            vec3 hMain = normalize(lightMain + viewDirWorld);
            vec3 hBack = normalize(lightBack + viewDirWorld);
            float facetSpecA = stSafePow(stSaturate(dot(Nface, hMain)), 72.0) * 0.96 + stSafePow(stSaturate(dot(Nface, hMain)), 18.0) * 0.10;
            float facetSpecB = stSafePow(stSaturate(dot(Nface, hBack)), 44.0) * 0.28;
            float glassSheen = exp(-pow(((vUv.x * 0.74 + vUv.y * 0.67) - (0.72 + 0.14 * sin(seed * 9.0 + StTime * 0.35))) / 0.15, 2.0));

            // 局部窄冷青/铂银高光边，仅在迎裂侧、双生裂边与少数尖端提高亮度
            float trueRim = smoothstep(0.952, 0.998, edgeDist);
            float bevelZone = smoothstep(0.88, 0.99, edgeDist);
            float isSplitSide = smoothstep(0.88, 0.99, auxW);
            float localGate = max(isSplitSide * 0.90, smoothstep(0.36, 0.88, dirRim + fresnelF * 0.24 + affinity * 0.16));
            float hotCorner = smoothstep(0.76, 0.98, dirRim) * smoothstep(0.962, 0.999, edgeDist);

            float crackMask = evalImpactBranchCracks(vUv, seed);
            float crackGain = 0.14 + 0.44 * fresnelF + 0.42 * combat + 0.34 * affinity;
            vec3 cauchyFilm = stThinFilmIridescence6Band(ndvF, 445.0 + 115.0 * seed, ior);

            vec3 crystalAccents = mix(cRoyal, cCyan, 0.44) * (fresnelF * 0.26 + glassSheen * 0.12 + bevelZone * (1.0 - localGate) * 0.05)
                + mix(cCyan, cSilver, 0.50) * (facetSpecA * 0.68 + facetRidge * (0.11 + 0.12 * fresnelF))
                + cIndigo * (facetSpecB * 0.32 + fresnelF * 0.08)
                + cauchyFilm * (fresnelF * 0.08)
                + mix(cCyan, cWhite, 0.40 + 0.42 * hotCorner) * (trueRim * localGate * (0.92 + 0.50 * combat + 0.48 * affinity))
                + mix(cCyan, cSilver, 0.44) * (crackMask * crackGain * 0.44)
                + cMagenta * (crackMask * (phase * 0.42 + tear * 0.72));

            colLin = mirrorGlass + crystalAccents;
            outAlpha = stSaturate(alpha * (0.64 + 0.20 * fresnelF + 0.14 * trueRim * localGate));
            bpLine = max(smoothstep(0.952, 0.996, edgeDist) * max(localGate, 0.45), crackMask * 0.48);
            bpMinor = facetRidge * 0.42;
        }
    } else if (vPartType == 3) {
        // -- 3. 斜倒角侧壁与微裂缝隙内切面（深蓝截面与冰青内反射光带）
        float wallRim = vPack.y;
        float affinity = vPack.z;
        bool isTwinGapWall = (auxW > 0.90);

        if (subPass == 1) {
            colLin = cAbyss * 0.85 + cRoyal * 0.065 + cIndigo * (isTwinGapWall ? 0.14 : 0.025);
            outAlpha = stSaturate(alpha * 0.94);
            bpLine = 0.24;
        } else {
            float localGate = isTwinGapWall ? 0.92 : smoothstep(0.42, 0.92, wallRim + fresnel * 0.38 + affinity * 0.16);
            vec3 cauchy = stThinFilmIridescence6Band(ndv * 0.84 + 0.10, 415.0 + 120.0 * sin(vUv.x * ST_TAU + seed * 9.0), 1.62);
            vec3 darkWall = cAbyss * 0.80 + cRoyal * 0.085 + cCyan * 0.022;
            float centerEdge = exp(-pow((vUv.y - 0.5) / 0.26, 2.0));
            vec3 litWall = mix(cRoyal * 0.50, cCyan * 0.82, centerEdge * 0.78 + (isTwinGapWall ? 0.22 : 0.0))
                + cIndigo * (0.14 + 0.22 * (isTwinGapWall ? 1.0 : 0.0))
                + cWhite * (centerEdge * fresnel * (isTwinGapWall ? 0.44 : 0.28))
                + cauchy * (0.16 + 0.18 * fresnel)
                + cMagenta * ((phase * 0.42 + tear * 0.78) * centerEdge);
            colLin = mix(darkWall, darkWall + litWall * (isTwinGapWall ? 0.85 : 0.54), localGate);
            outAlpha = stSaturate(alpha * 0.96);
            bpLine = isTwinGapWall ? 0.92 : (0.18 + 0.70 * localGate);
        }
    } else if (vPartType == 4) {
        // -- 4. 背轮主环与副弧（按 auxW 区分 6 类子件）
        float uLocal = vUv.x;
        float vAcross = vUv.y;
        float uGlobal = vPack.x;
        float pulsePos = vPack.y;
        float tierCode = vPack.z; // >0.90 主环, 0.80..0.90 断口分离块, 0.45..0.65 交叉副环, <0.40 近裂口短弧
        float isHero = smoothstep(0.75, 0.90, tierCode);
        float isCross = smoothstep(0.42, 0.58, tierCode) * (1.0 - isHero);
        float ignite = clamp((energyW - 0.65) * 0.68, 0.0, 1.85);

        // 沿环移动的冷青脉冲与 45° 断口端头亮度
        float dPulse = abs(fract(uGlobal - pulsePos + 0.5) - 0.5);
        float flowPulse = exp(-pow(dPulse / (0.052 + 0.026 * isHero), 2.0));
        float endDist = min(uLocal, 1.0 - uLocal);
        float endTip = (1.0 - smoothstep(0.0, 0.068, endDist)) * (0.42 + 0.58 * isHero);

        vec3 T, B;
        stSafeOrthoBasis(N, T, B);
        vec3 lightDir = normalize(vec3(0.36, 0.86, 0.40));
        vec3 lightRim = normalize(vec3(-0.52, 0.35, -0.78));
        vec3 hRim = normalize(lightRim + viewDirWorld);
        float rimSpec = stSafePow(stSaturate(dot(N, hRim)), 36.0);

        if (isHero > 0.5 && auxW >= 0.34 && auxW < 0.54) {
            // -- 子件 A：镂空槽斜向结构肋（暗色骨架与中心铂银/冰青节点）
            vec3 steelBase = cAbyss * 0.92 + cRoyal * 0.065;
            vec3 metal = abAnisoBrushedMetal(N, viewDirWorld, T, lightDir, steelBase, cSilver, 0.16, 0.36, 0.92) * 0.72;
            float rivet = exp(-pow((vAcross - 0.55) / 0.14, 2.0));
            colLin = metal + mix(cSilver, cCyan, 0.52) * (rivet * (0.28 + 0.42 * flowPulse + 0.35 * ignite))
                + cCyan * (fresnel * 0.16);
            outAlpha = stSaturate(alpha * 0.98);
            bpLine = max(rivet * 0.90, fresnel * 0.55);
            bpMinor = 0.25;
        } else if (isHero > 0.5 && auxW < 0.34) {
            // -- 子件 B：镂空槽中央导丝（常驻深皇家蓝，脉冲经过时提亮为青白）
            float energyWave = 0.55 + 0.45 * sin(uGlobal * 36.0 - StTime * 4.5);
            colLin = cAbyss * 0.50 + cRoyal * (0.34 + 0.24 * energyWave) + cIndigo * (0.20 + 0.18 * ignite)
                + cCyan * (0.28 + 0.72 * flowPulse + 0.42 * ignite)
                + cWhite * (flowPulse * (0.58 + 0.45 * ignite))
                + cMagenta * (flowPulse * (phase * 0.65 + tear * 1.15) + tear * 0.45);
            outAlpha = stSaturate(alpha * 0.95);
            bpLine = 0.92;
            bpMinor = flowPulse * 0.5;
        } else if (isHero > 0.5 && auxW >= 0.54 && auxW < 0.70) {
            // -- 子件 C：内侧错层轨（深皇家蓝底与局部冷青脉冲，避免蓄力时整体过亮）
            float crystalStream = stSafePow(0.5 + 0.5 * sin(uLocal * 24.0 - vAcross * 5.0 - StTime * 2.2), 3.4);
            float ridge = exp(-pow((vAcross - 0.55) / 0.15, 2.0));
            vec3 gemBase = cAbyss * 0.68 + cRoyal * (0.16 + 0.14 * crystalStream) + cIndigo * 0.08;
            vec3 skyRefl = evalSkyHorizonCrystalRefl(reflect(normalize(vWorldRelPos + vec3(0.0, 0.0, 1.0e-6)), N), phase);
            colLin = gemBase + skyRefl * (0.24 + 0.34 * fresnel)
                + cCyan * (ridge * (0.20 + 0.28 * ignite) + crystalStream * 0.14 + flowPulse * (0.72 + 0.58 * ignite + 0.52 * CaptureMeta.z))
                + cWhite * (flowPulse * ridge * (0.62 + 0.42 * ignite) + rimSpec * 0.36)
                + cMagenta * (flowPulse * (phase * 0.62 + tear * 1.12));
            outAlpha = stSaturate(alpha * 0.94);
            bpLine = max(ridge * 0.88, endTip * 0.85);
            bpMinor = crystalStream * 0.35;
        } else if (isHero > 0.5) {
            // -- 子件 D：外层蓝钢主脊（6~7cm 阶梯斜面、低对比铂银刻线与 45° 断口）
            bool isCutCap = (auxW >= 0.87 && auxW < 0.91);
            bool isInnerSlotWall = (auxW >= 0.70 && auxW < 0.82);
            bool isArmorFace = (auxW >= 0.91);

            // 低密度几何刻线（每段弧 3 处双细刻线与纵向分缝）
            float seg3 = fract(uLocal * 3.0 + 0.18);
            float twinTick = (exp(-pow((seg3 - 0.50) / 0.010, 2.0)) + exp(-pow((seg3 - 0.545) / 0.008, 2.0)))
                * smoothstep(0.32, 0.44, vAcross) * (1.0 - smoothstep(0.76, 0.86, vAcross)) * (isArmorFace ? 1.0 : 0.0);
            float seamGroove = exp(-pow((vAcross - 0.62) / 0.018, 2.0)) * (isArmorFace ? 1.0 : 0.0);
            float outerBlade = smoothstep(0.86, 0.995, vAcross);
            float innerLip = 1.0 - smoothstep(0.06, 0.24, vAcross);

            vec3 obsidianSteel = cAbyss * (isInnerSlotWall ? 0.85 : 0.74)
                + cRoyal * (isInnerSlotWall ? 0.065 : 0.048)
                + cIndigo * 0.018;
            vec3 metal = abAnisoBrushedMetal(N, viewDirWorld, T, lightDir, obsidianSteel, mix(cSilver, cCyan, 0.42), 0.13, 0.36, 0.92) * 0.76;
            // 装甲接缝略压暗，强化机械分块立体折光
            metal *= (1.0 - seamGroove * 0.38);

            // 内槽厚壁反射镂空槽内导丝的低亮度青色二次反光，在侧面与俯拍视角下保持实体厚度
            vec3 slotBounce = isInnerSlotWall ? (cRoyal * 0.16 + cCyan * (0.14 + 0.22 * flowPulse + 0.18 * ignite)) : vec3(0.0);
            // 45° 断口截面：冰青/铂银亮边（拔刀叠加洋红）
            vec3 cutFaceGlow = isCutCap
                ? (cRoyal * 0.32 + cCyan * (0.55 + 0.65 * ignite + 0.45 * flowPulse) + cWhite * (0.35 + 0.52 * ignite)
                    + cMagenta * (0.18 + 0.68 * phase + 0.95 * tear))
                : vec3(0.0);

            vec3 accent = mix(cSilver, cCyan, 0.35) * (outerBlade * (0.30 + 0.24 * ignite) + twinTick * (0.48 + 0.52 * ignite + 0.48 * flowPulse) + rimSpec * 0.34)
                + cCyan * (innerLip * (0.16 + 0.28 * flowPulse + 0.24 * ignite)
                    + flowPulse * (0.45 + 0.58 * ignite + 0.55 * CaptureMeta.z) * (0.28 + 0.72 * max(outerBlade, innerLip))
                    + endTip * (0.38 + 0.45 * ignite))
                + cMagenta * ((flowPulse * outerBlade + endTip * 0.65) * (phase * 0.55 + tear * 0.95));

            colLin = metal + slotBounce + cutFaceGlow + accent;
            outAlpha = stSaturate(alpha * 0.99);
            bpLine = max(max(outerBlade * 0.92, innerLip * 0.72), max(twinTick * 0.95, isCutCap ? 0.95 : endTip * 0.92));
            bpMinor = max(seamGroove * 0.55, flowPulse * 0.38);
        } else {
            // -- 子件 E：反倾暗色交叉副环与近裂口短弧
            float outerBlade = smoothstep(0.82, 0.995, vAcross);
            float innerDarkEdge = 1.0 - smoothstep(0.0, 0.24, vAcross);
            vec3 subObsidian = cAbyss * 0.80 + cRoyal * 0.044 + cIndigo * (0.022 + 0.026 * isCross);
            vec3 metal = abAnisoBrushedMetal(N, viewDirWorld, T, lightDir, subObsidian, mix(cCyan, cSilver, 0.46), 0.16, 0.42, 0.88) * 0.64;
            vec3 accent = mix(cCyan, cSilver, 0.45) * (outerBlade * (0.20 + 0.26 * ignite))
                + cIndigo * (innerDarkEdge * isCross * 0.16 + ignite * 0.14)
                + cCyan * (flowPulse * (0.58 + 0.68 * ignite + 0.55 * CaptureMeta.z) * (0.40 + 0.60 * outerBlade) + endTip * (0.36 + 0.42 * ignite))
                + cMagenta * (flowPulse * (phase * 0.52 + tear * 0.85));
            colLin = metal + accent;
            outAlpha = stSaturate(alpha * mix(0.88, 0.95, isCross));
            bpLine = max(outerBlade * 0.80, endTip * 0.88);
            bpMinor = flowPulse * 0.40;
        }
    } else if (vPartType == 5) {
        // -- 5. 16 枚小型 3D 碎晶（背光面深皇家蓝，向光切面冰青/铂银）
        float tipFactor = vPack.x;
        float flashBoost = vPack.y;
        float lightDot = stSaturate(dot(N, normalize(vec3(0.36, 0.84, 0.42))));
        float sharpFacet = smoothstep(0.24, 0.78, lightDot);

        if (subPass == 1) {
            colLin = cAbyss * 0.92 + cRoyal * 0.10 + cIndigo * 0.08;
            outAlpha = stSaturate(alpha * 0.95);
            bpLine = 0.45;
        } else {
            vec3 hV = normalize(normalize(vec3(0.36, 0.84, 0.42)) + viewDirWorld);
            float spec = stSafePow(stSaturate(dot(N, hV)), 64.0);
            vec3 darkFacet = cAbyss * 0.95 + cRoyal * 0.14 + cIndigo * 0.10;
            vec3 litFacet = cRoyal * 0.34 + cCyan * (0.58 + 0.42 * smoothstep(0.45, 0.96, tipFactor));
            vec3 crystalBody = mix(darkFacet, litFacet, sharpFacet);
            colLin = crystalBody
                + mix(cCyan, cWhite, 0.48) * (spec * 0.92 + fresnel * 0.36 + smoothstep(0.76, 1.0, tipFactor) * (0.42 + 0.28 * sharpFacet))
                + cCyan * (flashBoost * 0.52)
                + cMagenta * ((phase * 0.40 + tear * 0.85) * tipFactor);
            outAlpha = stSaturate(alpha * (0.92 + 0.08 * fresnel));
            bpLine = smoothstep(0.55, 1.0, tipFactor) * 0.95;
        }
    } else if (vPartType == 6) {
        // -- 6. 裂口后方 3 片半透明折射薄片（减少绿雾，保留冷银斜反光与短裂纹）
        float edgeDist = vPack.x;
        float rimMask = vPack.y;
        float softRimBand = smoothstep(0.88, 0.965, edgeDist) * (1.0 - smoothstep(0.97, 1.0, edgeDist));
        float softEdge = softRimBand * smoothstep(0.32, 0.72, rimMask) * 0.36;
        float innerFade = 1.0 - smoothstep(0.68, 0.985, edgeDist);
        float shortCrack = evalPaneShortCracks(vUv, seed) * innerFade;
        // 无色斜反光带（降低在草地背景上的雾化遮挡）
        float sheen = exp(-pow(((vUv.x * 0.72 + vUv.y * 0.69) - (0.62 + 0.14 * sin(seed * 7.0))) / 0.18, 2.0));
        float glassBody = innerFade * (0.016 + 0.056 * sheen);

        colLin = cAbyss * 0.22 + cRoyal * (0.10 + 0.16 * sheen)
            + mix(cSilver, cCyan, 0.38) * (sheen * 0.14 + softEdge * 0.24 + shortCrack * 0.38);
        outAlpha = stSaturate(alpha * max(glassBody, max(softEdge * 0.22, shortCrack * 0.34)));
        if (outAlpha <= 0.004) {
            discard;
        }
        bpLine = shortCrack * 0.48;
        bpMinor = sheen * 0.12;
    } else if (vPartType == 7) {
        // -- 7. 拔刀微倾波纹环（非闭合弧段，前陡后缓断面）
        float theta = vUv.x * ST_TAU;
        float rBand = abs(vUv.y - 0.5) * 2.0;
        // 3 处断开归零的缺口，保留 3 段不等长弧段
        float outerGap = smoothstep(0.08, 0.42, cos(theta * 2.0 + 0.65) + 0.62 * sin(theta * 3.0 - 0.40));
        float innerGap = smoothstep(0.16, 0.52, sin(theta * 2.0 - 1.10) + 0.55 * cos(theta * 3.0 + 0.85));
        // 前缘陡峭、内侧渐弱的波形断面
        float dOut = rBand - 0.76;
        float outerWidth = (dOut >= 0.0) ? 0.036 : 0.115;
        float outerTrack = exp(-pow(dOut / outerWidth, 2.0)) * outerGap;
        float innerTrack = exp(-pow((rBand - 0.34) / 0.042, 2.0)) * innerGap * 0.42;
        float ringAlpha = stSaturate(max(outerTrack, innerTrack));
        if (ringAlpha <= 0.01) {
            discard;
        }
        colLin = cCyan * (outerTrack * 0.92 + innerTrack * 0.42)
            + cIndigo * (innerTrack * 0.45)
            + cMagenta * (outerTrack * (0.42 + 0.58 * phase + 0.45 * tear));
        outAlpha = stSaturate(alpha * ringAlpha * 0.84);
        bpLine = ringAlpha;
    } else if (vPartType == 8) {
        // -- 8. 拔刀斜向切痕 (vItemIdx==0) 与纳刀合缝冷白线 (vItemIdx==1)
        float axial = 1.0 - abs(vUv.x - 0.5) * 2.0;
        if (axial <= 0.01) {
            discard;
        }
        float radial = abs(vUv.y - 0.5) * 2.0;
        float slitW = stSafePow(axial, 1.35);
        float normR = radial / max(slitW, 0.002);
        if (normR > 1.0) {
            discard;
        }
        float needle = exp(-pow(normR / 0.22, 2.0));
        float tipFade = smoothstep(0.0, 0.14, axial);
        float magSide = (vItemIdx == 0) ? (exp(-pow((normR - 0.36) / 0.18, 2.0)) * (0.48 + 0.52 * phase)) : 0.0;
        colLin = mix(cCyan, cWhite, needle * 0.82) * (0.52 + 1.05 * needle) + cMagenta * (magSide * 0.82);
        outAlpha = stSaturate(alpha * (1.0 - smoothstep(0.55, 1.0, normR)) * tipFade * 0.94);
        bpLine = needle;
    } else {
        // -- 9. 主碎镜 3D 扭转拖尾带（白天压暗深蓝、夜间半透明靛蓝，尖端收窄）
        float uAlong = stSaturate(vUv.x);      // 0=紧贴碎镜锋尖 → 1=尾端消隐
        float vAcross = stSaturate(vUv.y);     // 0=下锋尖边 → 0.5=中腹 → 1=上锋尖边
        float overcharge = auxW;               // 0..1 拔刀爆散/牵引过载记忆
        float spdNorm = vPack.x;               // 局部节点速度归一化
        float isOuter = vPack.y;               // 外圈大镜=1.0 / 内圈小碎镜=0.25

        // 头端平滑渐入，尾端收窄衰减，避免方盒平截
        float headSoft = smoothstep(0.0, 0.038, uAlong);
        float tailFade = stSafePow(max(1.0 - uAlong, 0.0), 1.55);

        // 解析拉伸暗蓝流丝噪声纹理
        float flowCoord = uAlong * 11.0 - StTime * 5.4 + seed * 19.0;
        float strandA = 0.5 + 0.5 * sin(vAcross * 22.0 + sin(flowCoord * 1.15) * 1.35 + seed * 11.0);
        float strandB = 0.5 + 0.5 * cos(vAcross * 42.0 - flowCoord * 1.80 + seed * 23.0);
        float crackWisp = stSafePow(strandA * 0.56 + strandB * 0.44, 1.85);

        // 中尾段衰减为离散细丝（边缘不透明度较高、中腹降低以减少整块平铺感）
        float dTop = 1.0 - vAcross;
        float dBot = vAcross;
        float edgeKeep = max(exp(-pow(dTop / 0.24, 2.0)), exp(-pow(dBot / 0.24, 2.0)));
        float ragThresh = uAlong * 0.92 - 0.14 - edgeKeep * 0.14;
        float tailRagged = smoothstep(ragThresh, ragThresh + 0.30, crackWisp * 0.72 + 0.34);
        float env = headSoft * tailFade * tailRagged;
        if (env <= 0.008) {
            discard;
        }

        // 窄上下边缘线（宽度 0.018/0.016，抑制白边过厚）与中腹断续靛蓝细丝
        float upperBlade = exp(-pow(dTop / 0.018, 2.0)) * (0.86 + 0.24 * spdNorm);
        float lowerBlade = exp(-pow(dBot / 0.016, 2.0)) * 0.64 * (0.78 + 0.22 * spdNorm);
        float midHair = exp(-pow((vAcross - 0.50) / 0.018, 2.0)) * crackWisp * 0.22 * (1.0 - uAlong * 0.62);
        float bladeSum = stSaturate(upperBlade + lowerBlade + midHair);

        // 深蓝暗影遮蔽度：在明亮天空与草地背景上压低亮度，避免发灰发白
        float facingSoft = 0.52 + 0.48 * abs(dot(N, viewDirWorld));
        float bodyAlpha = env * (0.42 + 0.32 * edgeKeep + 0.20 * crackWisp) * facingSoft * (0.88 + 0.12 * isOuter);
        float bladeAlpha = env * bladeSum * (0.88 + 0.12 * overcharge);
        outAlpha = stSaturate(alpha * max(bodyAlpha, bladeAlpha));
        if (outAlpha <= 0.006) {
            discard;
        }

        // 暗影底色：低亮度黑蓝底、深皇家蓝边缘与流动靛紫细丝
        vec3 inkBody = vec3(0.0018, 0.0055, 0.022) + cAbyss * 0.48
            + cRoyal * (0.065 + 0.14 * edgeKeep + 0.14 * crackWisp)
            + cIndigo * (0.045 + 0.14 * crackWisp * (0.45 + 0.55 * spdNorm));

        float magGate = stSaturate(overcharge * 0.90 + tear * 1.05 + phase * 0.30);
        float magBand = exp(-pow((dTop - 0.036) / 0.024, 2.0)) * magGate;
        vec3 bladeCol = mix(cCyan, cWhite, 0.18 + 0.24 * (1.0 - uAlong) * upperBlade) * (0.68 + 0.34 * spdNorm + 0.24 * overcharge)
            + cMagenta * ((upperBlade * 0.42 + magBand * 0.95) * magGate * (0.55 + 0.45 * (1.0 - uAlong)));

        colLin = mix(inkBody, inkBody * 0.22 + bladeCol, stSaturate(bladeSum * 1.05 + magBand * 0.58));
        bpLine = stSaturate(max(upperBlade, lowerBlade * 0.78)) * env;
        bpMinor = crackWisp * 0.36 * env;
    }

    // -- 态 III：虚无权域线稿态（黑底与窄瓷白 CAD 线，无杂色）
    if (blueprint > 0.004) {
        float crease = smoothstep(0.22, 0.54, normalCrease) * 0.55;
        vec3 bpCol = abConvertToBlueprintCad(stSaturate(max(bpLine, crease)), bpMinor, 0.0);
        colLin = mix(colLin, bpCol, blueprint);
    }

    vec3 premul = max(stSanitize(colLin), vec3(0.0)) * outAlpha;
    fragColor = vec4(premul, outAlpha);
}
