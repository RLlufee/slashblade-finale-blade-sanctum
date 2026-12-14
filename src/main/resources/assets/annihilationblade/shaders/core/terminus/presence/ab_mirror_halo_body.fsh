#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>
#moj_import <annihilationblade:ab_spatial_refraction.glsl>

// =================================================================================================
// 湮灭之刃 3.0 背后常驻奇观「裂隙牵引的游动碎镜群 × 倾斜破缺断轨」Body Pass（OpenGL 3.2 Core）
//   - 0 递减 smoothstep（全严格递增边界），0 动态分支导数，0 保留关键字，0 活动 FBO 自采样；
//   - 中心裂口：深黑空间腔 + 防前景鬼影错位实景折射 + 前后双层不重合切面（近视角冰青冷锋 / 远侧深靛紫）；
//   - 游动碎镜：深色清透环境错位 + 局部方向切边高光（暗部留白，告别整圈亮框）+ 崩裂点分叉细裂纹；
//   - 倾斜断轨：深黑曜厚弧片 + 少量醒目标记 + 单束缓慢巡游流光（告别均匀细刻度仪器感）。
// =================================================================================================
uniform sampler2D Sampler0; // R32F 主世界深度（防穿墙与 SSR 前景鬼影校验）
uniform sampler2D Sampler1; // 线性 HDR 主场景 SceneA（供裂口与碎镜 SSR 错位借景）
uniform sampler2D Sampler2; // 3×2 RGBA16F WorldCapture 立方环境图集（B1 实景折射源）
uniform sampler2D Sampler3; // 64×64 Blue Noise
uniform sampler3D Noise3D;  // GL_TEXTURE12: 64³ 体积噪声

uniform mat4 ProjMat;
uniform float StTime;
uniform vec2 OutSize;
uniform vec4 HaloParams;   // x=0(body), y=0, z=0, w=globalAlpha
uniform vec4 PhaseState;   // x=liberationPhase, y=blueprintPhase, z=combatEnergy, w=hasNoise3D
uniform vec4 CaptureMeta;  // x=hasWorldCapture(>0.5), y=faceSize, z=arcSweepBoost, w=riftOpenness

in vec4 vColor;
in vec2 vUv;
in vec3 vWorldRelPos;
in vec3 vWorldNormal;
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

// 从单个边缘偏心崩裂点放射出 1 条折弯主裂纹 + 2 条分叉细纹（严格递增 smoothstep）
float evalImpactBranchCracks(vec2 uv, float seed) {
    vec2 p = uv - 0.5;
    float impAng = seed * ST_TAU * 1.618 + 0.42;
    vec2 impact = vec2(cos(impAng), sin(impAng)) * 0.39;
    vec2 rel = p - impact;

    // 主延伸方向大致指向片内略偏斜
    float dirAng = impAng + ST_PI + (fract(seed * 7.31) - 0.5) * 0.62;
    vec2 fwd = vec2(cos(dirAng), sin(dirAng));
    vec2 lat = vec2(-fwd.y, fwd.x);

    float along = dot(rel, fwd);
    float perp = dot(rel, lat);
    float inFront = smoothstep(-0.015, 0.020, along);

    // 主裂纹：在中段 bendAt 处发生一次真实折角弯折，远端渐细隐去
    float bendAt = 0.22 + 0.14 * fract(seed * 5.17);
    float bendSlope = (fract(seed * 11.3) > 0.5) ? 0.34 : -0.34;
    float mainAxis = max(0.0, along - bendAt) * bendSlope;
    float mainDist = abs(perp - mainAxis);
    float mainWidth = mix(0.0068, 0.0022, clamp(along / 0.56, 0.0, 1.0));
    float mainFade = (1.0 - smoothstep(0.32, 0.60, along)) * inFront;
    float mainCrack = exp(-pow(mainDist / mainWidth, 2.0)) * mainFade;

    // 次级分叉 1：靠近崩裂点处以大锐角斜裂而出
    float br1Start = 0.10 + 0.06 * fract(seed * 3.91);
    float br1Along = along - br1Start;
    float br1Slope = -bendSlope * 1.45;
    float br1Dist = abs(perp - br1Along * br1Slope);
    float br1Mask = smoothstep(0.0, 0.025, br1Along) * (1.0 - smoothstep(0.14, 0.30, br1Along));
    float br1Crack = exp(-pow(br1Dist / 0.0036, 2.0)) * br1Mask * 0.72;

    // 次级分叉 2：从主折弯点反向分出一条极细尾纹
    float br2Along = along - bendAt;
    float br2Slope = -bendSlope * 1.10;
    float br2Dist = abs(perp - br2Along * br2Slope);
    float br2Mask = smoothstep(0.0, 0.022, br2Along) * (1.0 - smoothstep(0.11, 0.25, br2Along));
    float br2Crack = exp(-pow(br2Dist / 0.0028, 2.0)) * br2Mask * 0.55;

    // 崩裂原点附近极小应力微光点
    float impPin = exp(-dot(rel, rel) * 180.0) * 0.45;

    return stSaturate(mainCrack + br1Crack + br2Crack + impPin);
}

// 带深度防前景鬼影校验的裂口内部错位实景采样（绝不把玩家后脑勺卷进裂口）
vec3 evalRiftInteriorWorld(
    vec2 screenUv,
    vec3 rayDirWorld,
    vec2 cavityUv,
    float phase,
    float fragLinearDist,
    float hasCapture,
    float faceSize,
    float hasNoise3D
) {
    // 裂口内腔轻微横向剪切错位角（制造“现实被切开错了一格”的直觉）
    vec2 shear = vec2((cavityUv.x - 0.5) * 0.048 + 0.024, (cavityUv.y - 0.5) * 0.018 - 0.012);
    vec3 worldCol = vec3(0.0);
    float worldValid = 0.0;

    if (hasCapture > 0.5) {
        vec3 shiftedDir = normalize(rayDirWorld + vec3(shear.x * 2.4, shear.y * 1.8, -shear.x * 1.4));
        vec3 tA, bA;
        stSafeOrthoBasis(shiftedDir, tA, bA);
        float ca = 0.014;
        vec4 sR = abSampleWorldCubeAtlas(Sampler2, shiftedDir + tA * ca, faceSize);
        vec4 sG = abSampleWorldCubeAtlas(Sampler2, shiftedDir, faceSize);
        vec4 sB = abSampleWorldCubeAtlas(Sampler2, shiftedDir - tA * ca, faceSize);
        worldCol = vec3(sR.r, sG.g, sB.b);
        float isTerrain = 1.0 - smoothstep(18000.0, 50000.0, sG.a);
        worldValid = mix(0.24, 0.62, isTerrain);
    } else {
        vec2 sampleUv = clamp(screenUv + shear, vec2(0.004), vec2(0.996));
        ivec2 dim = textureSize(Sampler0, 0);
        ivec2 sPx = clamp(ivec2(sampleUv * vec2(dim)), ivec2(0), dim - ivec2(1));
        float sampleLin = linearizeSceneDepth(texelFetch(Sampler0, sPx, 0).r);
        if (sampleLin > fragLinearDist - 0.05) {
            vec2 uvR = clamp(sampleUv + vec2(0.0032, -0.0010), vec2(0.004), vec2(0.996));
            vec2 uvB = clamp(sampleUv - vec2(0.0032, -0.0010), vec2(0.004), vec2(0.996));
            worldCol = vec3(
                textureLod(Sampler1, uvR, 0.0).r,
                textureLod(Sampler1, sampleUv, 0.0).g,
                textureLod(Sampler1, uvB, 0.0).b
            );
            worldValid = 0.48;
        }
    }

    // 压暗并覆上极夜冷靛滤色，中心深黑，靠切口内壁清晰透出轻微错位的现实剪影
    float luma = stLuma(worldCol);
    vec3 darkWorld = (worldCol / (1.0 + luma * 0.45)) * vec3(0.48, 0.70, 1.02) * 0.64;
    vec3 abyss = abEvalAbyssRiftParallax(rayDirWorld, cavityUv, 0.17, phase, StTime, Noise3D, hasNoise3D);
    // 中心压成深黑空间腔，靠近切口内壁微微透出错位景物与极暗星渊
    float wallProx = abs(cavityUv.x - 0.5) * 2.0;
    float cavityDeep = 1.0 - smoothstep(0.14, 0.84, wallProx);
    vec3 interior = mix(darkWorld + abyss * 0.24, vec3(0.0006, 0.0014, 0.0062) + abyss * 0.16, cavityDeep * 0.76);
    return mix(vec3(0.0006, 0.0014, 0.0062) + abyss * 0.30, interior, worldValid);
}

void main() {
    // ── 一致控制流导数预求值（零 GLSL 动态分支导数 UB） ──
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
    float energyW = vColor.b * 2.0;
    float alpha = stSaturate(vColor.a * HaloParams.w);
    if (alpha <= 0.004) {
        discard;
    }

    float phase = stSaturate(PhaseState.x);
    float blueprint = stSaturate(PhaseState.y);
    float combat = stSaturate(PhaseState.z);
    float hasNoise3D = PhaseState.w;

    vec3 viewDirWorld = normalize(-vWorldRelPos + vec3(0.0, 0.0, 1.0e-6));
    vec3 Nraw = normalize(vWorldNormal + vec3(0.0, 1.0e-6, 0.0));
    float facingSign = dot(Nraw, viewDirWorld);
    vec3 N = (facingSign >= 0.0) ? Nraw : -Nraw;
    float ndv = stSaturate(dot(N, viewDirWorld));
    float fresnel = stSafePow(1.0 - ndv, 3.2);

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
        // ══ 0. 中心裂口深黑空间腔（写 D24 深度，挡住后方短弧，内透轻微错位现实与极暗星渊） ══
        vec3 rayDir = normalize(vWorldRelPos + vec3(0.0, 0.0, 1.0e-6));
        float tipEnv = smoothstep(0.0, 0.07, vUv.y) * (1.0 - smoothstep(0.93, 1.0, vUv.y));
        colLin = evalRiftInteriorWorld(
            screenUv, rayDir, vUv, phase, vViewDist, CaptureMeta.x, CaptureMeta.y, hasNoise3D
        );
        // 内部靠近切口一侧的极暗冷青微透边
        float wallEdge = smoothstep(0.76, 1.0, abs(vUv.x - 0.5) * 2.0);
        colLin += cIndigo * (wallEdge * 0.14);
        outAlpha = stSaturate(alpha * (0.94 + 0.05 * tipEnv));
        bpLine = wallEdge * 0.78;
    } else if (vPartType == 1) {
        // ══ 1. 中心裂口前/后不完全重合双层切面（靠近视角层用极细冰青冷白锋，远离视角层沉入深靛紫） ══
        float distOut = vUv.x; // 0=紧贴暗腔切口 -> 1=向外淡出
        float tipEnv = smoothstep(0.0, 0.08, vUv.y) * (1.0 - smoothstep(0.92, 1.0, vUv.y));
        float rimBright = vPack.x;
        float isFrontGeo = vPack.z; // 1.0=前层切面(+rN), 0.0=后层错位切面(-rN)

        // 自动随观察方向判定哪一层更靠近视角（背视时前层近视角，绕到角色正面回看时后层近视角！）
        float nearViewerLayer = (facingSign >= 0.0) ? isFrontGeo : (1.0 - isFrontGeo);

        float razorCut = exp(-pow(distOut / 0.14, 2.0));
        float darkLip = (1.0 - smoothstep(0.06, 0.72, distOut));
        float outerFade = (1.0 - smoothstep(0.45, 1.0, distOut)) * tipEnv;

        vec3 nearCol = mix(cAbyss * 1.2, mix(cCyan, cWhite, 0.36), razorCut * rimBright)
            + cIndigo * (darkLip * 0.22)
            + cMagenta * (razorCut * phase * rimBright * 0.45);
        vec3 farCol = cAbyss * 1.6
            + cIndigo * (darkLip * (0.42 + 0.25 * rimBright))
            + cRoyal * (razorCut * 0.32)
            + cMagenta * (razorCut * (0.10 + 0.38 * phase));

        colLin = mix(farCol, nearCol, nearViewerLayer);
        float bodyMask = mix(darkLip * 0.78, max(darkLip * 0.52, razorCut * (0.65 + 0.35 * rimBright)), nearViewerLayer);
        outAlpha = stSaturate(alpha * bodyMask * outerFade);
        if (outAlpha <= 0.004) {
            discard;
        }
        bpLine = razorCut * mix(0.42, 0.95, nearViewerLayer) * rimBright;
    } else if (vPartType == 2) {
        // ══ 2. 游动碎镜晶面：深色清透环境错位 + 局部方向切边高光 + 崩裂点分叉细纹 + 片内折痕 ══
        float edgeDist = vPack.x; // 0=质心 -> 1=真实多边形外边
        float dirRim = vPack.y;   // 0..1 迎向裂口/受光局部切边权重
        float affinity = vPack.z; // 0..1 靠近裂口活跃度

        // 片内单条斜切晶面折痕（双晶面微偏折法线，翻面时两半交替反光）
        vec2 cUv = vUv - 0.5;
        float creaseAng = (seed - 0.5) * 1.9 + 0.52;
        vec2 creaseDir = vec2(cos(creaseAng), sin(creaseAng));
        float creaseSigned = dot(cUv, creaseDir) - (fract(seed * 13.7) - 0.5) * 0.12;
        float facetSide = smoothstep(-0.025, 0.025, creaseSigned) * 2.0 - 1.0;
        float facetLine = exp(-abs(creaseSigned) * 75.0);

        vec3 T, B;
        stSafeOrthoBasis(N, T, B);
        vec3 tiltedN = normalize(N + (T * creaseDir.x + B * creaseDir.y) * (facetSide * 0.09));

        vec3 refracted = abEvalMirrorFacetRefraction(
            screenUv, viewDirWorld, tiltedN, vUv, seed, phase, StTime,
            Sampler1, Sampler2, CaptureMeta.x, CaptureMeta.y, Noise3D, hasNoise3D
        );
        // 压沉多余灰雾，保留“深色、清透、看得见环境错位”的高级黑曜水晶感
        float refL = stLuma(refracted);
        vec3 deepMirror = mix(cAbyss * 1.5, refracted * vec3(0.76, 0.90, 1.12), 0.74) * (0.58 + 0.16 * facetSide);
        deepMirror /= (1.0 + refL * 0.35);

        // 局部切边高光：不再整圈持续发亮！仅迎向裂口/掠射的 1~2 条切边锐利发亮，其余边彻底沉入极夜暗部
        float trueRim = smoothstep(0.925, 0.996, edgeDist);
        float darkBevel = smoothstep(0.88, 0.99, edgeDist);
        float localGate = smoothstep(0.36, 0.90, dirRim + fresnel * 0.28 + affinity * 0.12);
        float hotCorner = smoothstep(0.78, 0.98, dirRim) * smoothstep(0.95, 0.998, edgeDist);

        // 崩裂点延伸的分叉细纹（强度随观察角翻面掠射、靠近裂口和战斗状态动态变化）
        float crackMask = evalImpactBranchCracks(vUv, seed);
        float crackStrength = (0.12 + 0.55 * fresnel + 0.44 * combat + 0.30 * affinity);

        vec3 rimCol = mix(cCyan, cWhite, 0.36 + 0.44 * hotCorner) * (trueRim * localGate * (0.85 + 0.52 * combat))
            + cRoyal * (darkBevel * (1.0 - localGate) * 0.045)
            + cSilver * (facetLine * (0.05 + 0.20 * fresnel))
            + mix(cCyan, cSilver, 0.45) * (crackMask * crackStrength * 0.46)
            + cMagenta * (crackMask * phase * 0.38);

        colLin = deepMirror + rimCol;
        // 中心清透深色、局部锋边更实
        outAlpha = stSaturate(alpha * (0.76 + 0.16 * fresnel + 0.08 * trueRim * localGate));
        float bpSharpEdge = smoothstep(0.952, 0.996, edgeDist);
        bpLine = max(bpSharpEdge * max(localGate, 0.32), crackMask * 0.42);
        bpMinor = facetLine * 0.32;
    } else if (vPartType == 3) {
        // ══ 3. 游动碎镜极薄暗晶侧壁（背光彻底压黑，翻面或局部迎光侧才透出冰青色散切口） ══
        float wallRim = vPack.y;
        float localGate = smoothstep(0.34, 0.88, wallRim + fresnel * 0.38);
        vec3 cauchy = stThinFilmIridescence6Band(ndv * 0.82 + 0.12, 410.0 + 110.0 * sin(vUv.x * ST_TAU + seed * 8.0), 1.54);
        vec3 darkCrystal = cAbyss * 1.35 + cRoyal * 0.06;
        vec3 brightCut = mix(cCyan * 0.78, cWhite * 0.92, fresnel * 0.55)
            + cauchy * (0.26 + 0.34 * fresnel)
            + cMagenta * (phase * 0.42 * fresnel);
        colLin = mix(darkCrystal, darkCrystal + brightCut * 0.68, localGate);
        outAlpha = stSaturate(alpha * 0.94);
        bpLine = 0.10 + 0.72 * localGate;
    } else if (vPartType == 4) {
        // ══ 4. 倾斜椭圆主断轨 & 背后深景交错短弧（暗曜厚弧片 + 少量极细刻标 + 单束缓慢流光） ══
        float uLocal = vUv.x;
        float vAcross = vUv.y; // 0=内侧 -> 1=外刃
        float uGlobal = vPack.x;
        float pulsePos = vPack.y;
        float isMain = smoothstep(0.4, 0.8, vPack.z);

        // 极少量锐利冷银细刻线（每段主弧仅 2 处 1px 级纤细刻槽，告别白圆点与仪器刻度表盘）
        float markA = exp(-pow((uLocal - 0.26) / 0.0034, 2.0));
        float markB = exp(-pow((uLocal - 0.76) / 0.0028, 2.0)) * 0.78;
        float marks = (markA + markB) * isMain * smoothstep(0.24, 0.62, vAcross);

        // 断口端头锋角微光
        float endDist = min(uLocal, 1.0 - uLocal);
        float endTip = (1.0 - smoothstep(0.0, 0.09, endDist)) * isMain;

        // 单束缓慢巡游流光脉冲（循环绕轨掠过各段断口）
        float dPulse = abs(fract(uGlobal - pulsePos + 0.5) - 0.5);
        float flowPulse = exp(-pow(dPulse / 0.052, 2.0)) * (0.55 + 0.45 * isMain);
        float outerRidge = smoothstep(0.76, 0.98, vAcross);

        vec3 T, B;
        stSafeOrthoBasis(N, T, B);
        vec3 lightDir = normalize(vec3(0.32, 0.84, 0.44));
        vec3 obsidianBase = cAbyss * (1.35 + 0.45 * isMain) + cRoyal * (0.05 + 0.04 * isMain);
        vec3 metal = abAnisoBrushedMetal(N, viewDirWorld, T, lightDir, obsidianBase, cSilver * 0.42, 0.16, 0.42, 0.82);
        // 背后深景短弧进一步压暗，衬托前景裂口与游动碎镜
        metal *= mix(0.62, 0.92, isMain);

        float sweepBoost = CaptureMeta.z;
        vec3 accent = cSilver * (marks * 0.78 + outerRidge * (0.10 + 0.14 * isMain))
            + cCyan * (flowPulse * (0.48 + 0.55 * combat + 0.65 * sweepBoost) * (0.45 + 0.55 * outerRidge) + endTip * 0.28)
            + cMagenta * (flowPulse * phase * 0.52);

        colLin = metal + accent;
        outAlpha = stSaturate(alpha * mix(0.86, 0.96, isMain));
        bpLine = max(outerRidge * 0.68, max(marks, endTip * 0.85));
        bpMinor = flowPulse * 0.35;
    } else if (vPartType == 5) {
        // ══ 5. 拔刀短促空间涟漪环（极锐双细同心轨道） ══
        float rBand = abs(vUv.y - 0.5) * 2.0;
        float outerTrack = exp(-pow((rBand - 0.74) / 0.068, 2.0));
        float innerTrack = exp(-pow((rBand - 0.32) / 0.055, 2.0)) * 0.62;
        float ringAlpha = stSaturate(max(outerTrack, innerTrack));
        if (ringAlpha <= 0.01) {
            discard;
        }
        colLin = cCyan * (outerTrack * 0.85 + innerTrack * 0.55)
            + cMagenta * (outerTrack * (0.16 + 0.65 * phase));
        outAlpha = stSaturate(alpha * ringAlpha * 0.85);
        bpLine = ringAlpha;
    } else {
        // ══ 6. 拔刀斜向微缩刀痕 / 纳刀极细合缝冷白封刃线 ══
        float axial = 1.0 - abs(vUv.x - 0.5) * 2.0;
        if (axial <= 0.01) {
            discard;
        }
        float radial = abs(vUv.y - 0.5) * 2.0;
        float slitW = stSafePow(axial, 1.4);
        float normR = radial / max(slitW, 0.002);
        if (normR > 1.0) {
            discard;
        }
        float needle = exp(-pow(normR / 0.24, 2.0));
        float tipFade = smoothstep(0.0, 0.14, axial);
        colLin = mix(cCyan, cWhite, needle * 0.78) * (0.45 + 0.85 * needle);
        outAlpha = stSaturate(alpha * (1.0 - smoothstep(0.55, 1.0, normR)) * tipFade * 0.92);
        bpLine = needle;
    }

    // ── 态 III：虚无权域蓝图抹除态（100% 纯黑墨底 × 极锐局部瓷白 CAD 线稿，0 杂色） ──
    if (blueprint > 0.004) {
        float crease = smoothstep(0.22, 0.54, normalCrease) * 0.55;
        vec3 bpCol = abConvertToBlueprintCad(stSaturate(max(bpLine, crease)), bpMinor, 0.0);
        colLin = mix(colLin, bpCol, blueprint);
    }

    vec3 premul = max(stSanitize(colLin), vec3(0.0)) * outAlpha;
    fragColor = vec4(premul, outAlpha);
}
