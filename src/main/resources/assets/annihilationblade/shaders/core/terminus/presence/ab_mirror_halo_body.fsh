#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>
#moj_import <annihilationblade:ab_spatial_refraction.glsl>

// =================================================================================================
// 湮灭之刃 3.0 背后常驻奇观「破碎镜界光轮（B1 实景折射）× 逆向空间因果日晷」Body Pass（精铸版）
// =================================================================================================
uniform sampler2D Sampler0; // R32F 主世界深度（防穿墙）
uniform sampler2D Sampler1; // 线性 HDR 主场景 SceneA（供 SSR 折射回落）
uniform sampler2D Sampler2; // 3×2 RGBA16F WorldCapture 立方环境图集（B1 实景折射源）
uniform sampler2D Sampler3; // 64×64 Blue Noise
uniform sampler3D Noise3D;  // GL_TEXTURE12: 64³ 体积噪声

uniform mat4 ProjMat;
uniform float StTime;
uniform vec2 OutSize;
uniform vec4 HaloParams;   // x=0(body), y=0, z=0, w=globalAlpha
uniform vec4 PhaseState;   // x=liberationPhase, y=blueprintPhase, z=combatEnergy, w=hasNoise3D
uniform vec4 CaptureMeta;  // x=hasWorldCapture(>0.5), y=faceSize, z=dialSpinA, w=dialSpinB

in vec4 vMeta;
in vec2 vUv;
in vec3 vWorldRelPos;
in vec3 vWorldNormal;
in vec3 vViewPos;
in float vViewDist;

out vec4 fragColor;

void main() {
    // ── 一致控制流导数预求值 ──
    float uvEdge = length(dFdx(vUv)) + length(dFdy(vUv));
    float normalCrease = length(dFdx(vWorldNormal)) + length(dFdy(vWorldNormal));
    vec2 screenUv = clamp(gl_FragCoord.xy / max(OutSize, vec2(1.0)), vec2(0.002), vec2(0.998));

    ivec2 depthDim = textureSize(Sampler0, 0);
    ivec2 depthPx = clamp(ivec2(gl_FragCoord.xy), ivec2(0), depthDim - ivec2(1));
    float sceneDepth = texelFetch(Sampler0, depthPx, 0).r;
    if (sceneDepth < 0.9999) {
        float ndc = sceneDepth * 2.0 - 1.0;
        float sceneLinear = ProjMat[3][2] / (ndc + ProjMat[2][2]);
        if (vViewDist > sceneLinear + 0.08) {
            discard;
        }
    }

    float partKind = vMeta.r;
    float shardSeed = vMeta.g;
    float energyW = vMeta.b;
    float alpha = stSaturate(vMeta.a * HaloParams.w);
    if (alpha <= 0.004) {
        discard;
    }

    float phase = stSaturate(PhaseState.x);
    float blueprint = stSaturate(PhaseState.y);
    float combat = stSaturate(PhaseState.z);
    float hasNoise3D = PhaseState.w;

    vec3 viewDirWorld = normalize(-vWorldRelPos + vec3(0.0, 0.0, 1.0e-6));
    vec3 N = normalize(vWorldNormal + vec3(0.0, 1.0e-6, 0.0));
    float ndv = abs(dot(N, viewDirWorld));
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

    if (partKind < 0.12) {
        // ── 0. 逆向空间因果日晷立体双环（深冷黑曜拉丝金属 × 极锐纤细 72/12 精密刻度） ──
        float ang = vUv.x * ST_TAU;
        float spinAng = ang + ((shardSeed > 0.5) ? CaptureMeta.z : -CaptureMeta.w);
        // 极致纤细天文仪刻度（告别粗白格）
        float ticks72 = smoothstep(0.955, 0.996, cos(spinAng * 72.0)) * smoothstep(0.18, 0.42, abs(vUv.y - 0.5));
        float ticks12 = smoothstep(0.985, 0.9995, cos(spinAng * 12.0));
        float centerSlot = exp(-pow((vUv.y - 0.5) / 0.065, 2.0));
        float rimBevel = smoothstep(0.36, 0.49, abs(vUv.y - 0.5));

        vec3 T, B;
        stSafeOrthoBasis(N, T, B);
        vec3 lightDir = normalize(vec3(0.30, 0.82, 0.48));
        vec3 metalBase = cAbyss * 2.0 + cRoyal * 0.14;
        vec3 metal = abAnisoBrushedMetal(N, viewDirWorld, T, lightDir, metalBase, cSilver * 0.58, 0.14, 0.36, 0.78);

        vec3 grooveCol = cCyan * (centerSlot * (0.34 + 0.46 * combat + 0.30 * phase))
            + cSilver * (ticks72 * 0.38 + ticks12 * 1.10 + rimBevel * 0.24)
            + cMagenta * (ticks12 * phase * 0.85);
        colLin = metal + grooveCol;
        outAlpha = stSaturate(alpha * 0.96);
    } else if (partKind < 0.38) {
        // ── 1. 破碎空间镜片正面/背面：B1 真实世界清晰错位折射 + 自然多段微裂纹 + 极锐冰青铂银切锋 ──
        vec3 refracted = abEvalMirrorFacetRefraction(
            screenUv, viewDirWorld, N, vUv, shardSeed, phase, StTime,
            Sampler1, Sampler2, CaptureMeta.x, CaptureMeta.y, Noise3D, hasNoise3D
        );

        float edgeDist = min(min(vUv.x, 1.0 - vUv.x), min(vUv.y, 1.0 - vUv.y));
        float sharpBorder = 1.0 - smoothstep(0.012, 0.036, edgeDist);
        float innerRule = exp(-pow((edgeDist - 0.075) / 0.008, 2.0)) * 0.32;

        // 自然折弯玻璃应力微裂纹（带噪声扰动与分叉，取代生硬直线）
        vec2 cUv = vUv - 0.5;
        float bend = sin(cUv.x * 7.5 + shardSeed * 14.0) * 0.045 + cos(cUv.y * 9.0 - shardSeed * 8.0) * 0.025;
        float mainFract = abs(cUv.x * (0.72 + shardSeed * 0.35) - cUv.y * 0.68 + bend);
        float branchFract = abs(cUv.x * 0.42 + cUv.y * 0.85 - 0.12 + bend * 0.6) + step(cUv.x, -0.05) * 0.5;
        float microCrack = exp(-pow(mainFract / 0.0065, 2.0)) * smoothstep(0.45, 0.10, length(cUv))
            + exp(-pow(branchFract / 0.0055, 2.0)) * 0.65 * smoothstep(0.38, 0.05, length(cUv));
        float crackPulse = 0.55 + 0.45 * sin(StTime * 2.2 + shardSeed * 11.0);

        vec3 borderCol = mix(cCyan, cSilver, 0.42) * (sharpBorder * (0.85 + 0.45 * combat) + innerRule)
            + mix(cCyan, cMagenta, 0.22 + 0.58 * phase) * (microCrack * 0.48 * crackPulse);

        colLin = refracted + borderCol;
        outAlpha = stSaturate(alpha * (0.88 + 0.12 * sharpBorder));
    } else if (partKind < 0.62) {
        // ── 2. 破碎空间镜片厚晶斜切侧壁：深邃宝石蓝紫 + 柯西色散玻璃棱边 ──
        vec3 cauchy = stThinFilmIridescence6Band(ndv * 0.82 + 0.12, 395.0 + 125.0 * sin(vUv.x * 6.28 + shardSeed * 9.0), 1.54);
        vec3 glassWall = mix(cRoyal * 0.38 + cIndigo * 0.45, cCyan * 0.78, fresnel)
            + cauchy * (0.34 + 0.42 * fresnel)
            + cMagenta * (smoothstep(0.55, 0.95, 1.0 - ndv) * (0.24 + 0.65 * phase))
            + cWhite * (stSafePow(fresnel, 2.5) * 0.55);
        colLin = glassWall * (0.68 + 0.36 * energyW);
        outAlpha = stSaturate(alpha * 0.94);
    } else if (partKind > 0.765 && partKind < 0.805) {
        // ── 3A. 拔刀水平空间剪切涟漪环（极锐双细同心轨道，绝不发虚） ──
        float rBand = abs(vUv.y - 0.5) * 2.0;
        float outerTrack = exp(-pow((rBand - 0.72) / 0.075, 2.0));
        float innerTrack = exp(-pow((rBand - 0.30) / 0.060, 2.0)) * 0.68;
        float voidGap = smoothstep(0.24, 0.38, rBand) * (1.0 - smoothstep(0.64, 0.78, rBand));
        float angTicks = smoothstep(0.86, 0.98, cos(vUv.x * ST_TAU * 36.0 - StTime * 2.0));
        float ringAlpha = stSaturate(max(max(outerTrack, innerTrack), voidGap * 0.55));
        if (ringAlpha <= 0.01) {
            discard;
        }
        colLin = cAbyss * (voidGap * 0.65)
            + cCyan * ((outerTrack + innerTrack * 0.75) * (0.72 + 0.35 * angTicks))
            + cMagenta * (outerTrack * (0.22 + 0.75 * phase));
        outAlpha = stSaturate(alpha * ringAlpha * 0.88);
    } else {
        // ── 3B. 中心竖向菱形深渊裂隙 / 拔刀微缩刀痕 / 纳刀封刃线（上下极锐针尖收束 + 真漆黑核） ──
        float axial = 1.0 - abs(vUv.x - 0.5) * 2.0; // 0=上下尖端, 1=中腰
        if (axial <= 0.01) {
            discard;
        }
        // 菱形刃痕自然收尖宽度曲线：中腰饱满、两端化作 1px 针尖
        float slitHalfW = stSafePow(axial, 1.35);
        float radial = abs(vUv.y - 0.5) * 2.0;
        float normR = radial / max(slitHalfW, 0.001);
        if (normR > 1.0) {
            discard;
        }
        // 内部真正漆黑的虚空核（压出深邃黑洞裂口，不再是灰白棒！）
        float coreBlack = 1.0 - smoothstep(0.0, 0.62, normR);
        float edgeRim = exp(-pow((normR - 0.74) / 0.13, 2.0));
        float outerCut = 1.0 - smoothstep(0.86, 1.0, normR);

        // 裂口漆黑深渊内闪烁极细圆形针尖冷星（径向高斯点，绝不成方块）
        vec2 slitStarGrid = vec2(vUv.x * 32.0, vUv.y * 10.0 + StTime * 0.35);
        vec2 slitStarF = fract(slitStarGrid) - 0.5;
        float starCell = stHash12(floor(slitStarGrid));
        float innerStar = smoothstep(0.935, 0.992, starCell) * exp(-dot(slitStarF, slitStarF) * 48.0) * coreBlack;

        vec3 rimCol = mix(cCyan, cWhite, 0.32) * (edgeRim * 0.95)
            + cMagenta * (edgeRim * (0.18 + 0.75 * phase));
        colLin = mix(vec3(0.001, 0.002, 0.008) + cSilver * (innerStar * 1.4), rimCol, 1.0 - coreBlack);
        outAlpha = stSaturate(alpha * outerCut * smoothstep(0.0, 0.14, axial) * 0.96);
    }

    // ── 态 III：虚无权域蓝图抹除态（100% 纯黑漆面 × 超精密建筑工程 CAD 制图网与 L 角标，0 杂色） ──
    if (blueprint > 0.004) {
        float edgeD = min(min(vUv.x, 1.0 - vUv.x), min(vUv.y, 1.0 - vUv.y));
        float wireEdge = 1.0 - smoothstep(0.012, 0.036, edgeD);
        float creaseLine = smoothstep(0.18, 0.50, normalCrease);
        float cadMinor = 0.0;
        float cadCorner = 0.0;
        if (partKind >= 0.12 && partKind < 0.38) {
            // 极细密 8×8 苍银测绘微网 + 四角精确 L 形测绘准星
            float gX = 1.0 - smoothstep(0.012, 0.038, abs(fract(vUv.x * 8.0) - 0.5));
            float gY = 1.0 - smoothstep(0.012, 0.038, abs(fract(vUv.y * 8.0) - 0.5));
            cadMinor = max(gX, gY) * 0.22;
            float cornerBox = step(0.32, abs(vUv.x - 0.5)) * step(0.32, abs(vUv.y - 0.5));
            cadCorner = (1.0 - smoothstep(0.06, 0.09, edgeD)) * smoothstep(0.035, 0.055, edgeD) * cornerBox;
        } else if (partKind < 0.12) {
            float ang = vUv.x * ST_TAU;
            float spinAng = ang + ((shardSeed > 0.5) ? CaptureMeta.z : -CaptureMeta.w);
            cadMinor = smoothstep(0.96, 0.996, cos(spinAng * 72.0)) * 0.45;
            cadCorner = smoothstep(0.985, 0.999, cos(spinAng * 12.0));
        }
        float majorLine = stSaturate(max(max(wireEdge, creaseLine), cadCorner) + fresnel * 0.28);
        vec3 bpCol = abConvertToBlueprintCad(majorLine * 0.88, cadMinor, 0.0);
        colLin = mix(colLin, bpCol, blueprint);
    }

    vec3 premul = max(stSanitize(colLin), vec3(0.0)) * outAlpha;
    fragColor = vec4(premul, outAlpha);
}
