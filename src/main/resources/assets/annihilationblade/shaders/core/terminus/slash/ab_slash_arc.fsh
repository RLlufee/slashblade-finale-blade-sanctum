#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>
#moj_import <annihilationblade:ab_spatial_refraction.glsl>

// =================================================================================================
// 湮灭之刃 3.0 三阶段「空间玻璃撕裂」虚空居合刀光片元着色器（Step T2.4 精铸版）
//   - Stage 0 (body)：超高反差极夜墨黑空间切口（白昼雪地依然极锐压黑），内藏碎星与非周期玻璃裂纹；
//   - Stage 1 (hdrGeo)：刮胡刀级单侧恒星白→冰青主刀锋 + 电光靛紫/克制洋红空间断脉 + 伴生发丝回声切线；
//   - Stage 2 (warpMask)：阶跃式玻璃错位空气剪切波；
//   - 蓝图态：100% 纯黑切口 × 极锐瓷白双轨刀锋线稿。
// =================================================================================================
uniform sampler2D Sampler0; // R32F 主世界深度
uniform sampler2D Sampler1; // 64x64 Blue Noise
uniform sampler3D Noise3D;  // GL_TEXTURE12

uniform mat4 ProjMat;
uniform float StTime;
uniform vec2 OutSize;
uniform vec4 ArcParams;  // x=stageMode(0=body, 1=hdr, 2=warp), y=energyScale, z=warpScale, w=hasNoise3D
uniform vec4 PhaseState; // x=liberationPhase(0..1), y=blueprintPhase(0..1), z=momentum, w=unused

in vec4 vArcMeta;
in vec2 vArcUv;
in vec3 vViewPos;
in vec3 vViewTangent;
in float vViewDist;

out vec4 fragColor;

void main() {
    ivec2 depthDim = textureSize(Sampler0, 0);
    ivec2 depthPx = clamp(ivec2(gl_FragCoord.xy), ivec2(0), depthDim - ivec2(1));
    float sceneDepth = texelFetch(Sampler0, depthPx, 0).r;
    if (sceneDepth < 0.9999) {
        float ndc = sceneDepth * 2.0 - 1.0;
        float sceneLinear = ProjMat[3][2] / (ndc + ProjMat[2][2]);
        if (vViewDist > sceneLinear + 0.22) {
            discard;
        }
    }

    int stageMode = int(ArcParams.x + 0.5);
    float energyScale = max(ArcParams.y, 0.1);
    float warpScale = max(ArcParams.z, 0.0);
    float hasNoise3D = ArcParams.w;

    float phase = stSaturate(PhaseState.x);
    float blueprint = stSaturate(PhaseState.y);

    float lifeFade = stSaturate(vArcMeta.r);
    float energyBoost = 0.35 + vArcMeta.g * 1.45;
    bool isRibbon = (vArcMeta.b > 0.25 && vArcMeta.b < 0.75);
    float isCompanion = step(0.75, vArcMeta.b);
    float warpWeight = vArcMeta.a;

    if (lifeFade <= 0.004) {
        discard;
    }

    float u = vArcUv.x; // 0 = 尾端, 1 = 锋尖前端（连续丝带时紧贴实时刀锋）
    float v = vArcUv.y; // 0 = 碎裂内缘, 1 = 极锐外刀锋

    // 连续贴刃丝带前端贴紧刀尖（96%..100% 柔收），大月牙斩弧前段收尖如切先
    float headTaper = isRibbon ? (1.0 - smoothstep(0.965, 1.0, u)) : (1.0 - smoothstep(0.86, 1.0, u));
    float tailTaper = isRibbon ? smoothstep(0.0, 0.32, u) : smoothstep(0.0, 0.22, u);
    float arcEnv = headTaper * tailTaper;

    // 多尺度非周期 3D 玻璃撕裂噪波（双八度域扭曲，彻底杜绝周期斑马纹！）
    vec3 pA = vec3(u * 2.35 - StTime * 0.85, v * 1.75, StTime * 0.16);
    float shardNoise;
    float crackLine;
    float microShard;
    if (hasNoise3D > 0.5) {
        vec4 sA = textureLod(Noise3D, pA, 0.0);
        vec3 pB = vec3(u * 5.2 - StTime * 1.6 + sA.a * 0.35, v * 3.8 - sA.r * 0.25, sA.b * 0.5 + 0.23);
        vec4 sB = textureLod(Noise3D, pB, 0.0);
        shardNoise = sA.r * 0.65 + sB.r * 0.35;
        // 脊状碎裂脉：仅在极细高反差脊线处点亮（绝不成宽条）
        float ridge = 1.0 - abs((sA.g * 0.55 + sB.g * 0.45) * 2.0 - 1.0);
        crackLine = stSafePow(stSaturate(ridge), 7.0);
        microShard = smoothstep(0.76, 0.94, sB.b);
    } else {
        float n1 = stNoise3(pA * 3.2);
        float n2 = stNoise3(pA * 7.4 + vec3(n1 * 1.4, -0.5, 0.3));
        shardNoise = n1 * 0.65 + n2 * 0.35;
        crackLine = stSafePow(1.0 - abs(n2 * 2.0 - 1.0), 6.5);
        microShard = smoothstep(0.74, 0.92, n2);
    }

    // 阶梯状玻璃崩裂内锯齿（外锋 v=0.95 笔直如刀；连续丝带保持连贯流线不中断）
    float innerThresh = isRibbon
        ? (0.08 + (1.0 - lifeFade) * 0.26 + shardNoise * 0.20 + (1.0 - u) * 0.14)
        : (0.10 + (1.0 - lifeFade) * 0.34 + shardNoise * 0.28 + (1.0 - u) * 0.16);
    float jaggedInner = smoothstep(innerThresh, innerThresh + 0.14, v);
    float outerCut = 1.0 - smoothstep(0.962, 1.0, v);
    float companionTight = mix(1.0, exp(-pow((v - 0.84) / 0.055, 2.0)), isCompanion);
    float shapeMask = arcEnv * jaggedInner * outerCut * companionTight;
    if (shapeMask <= 0.005) {
        discard;
    }

    vec3 cAbyss = abPhaseAbyss(phase);
    vec3 cRoyal = abPhaseRoyalBlue(phase);
    vec3 cIndigo = abPhaseElectricIndigo(phase);
    vec3 cCyan = abPhaseCyan(phase);
    vec3 cSilver = abPhaseSilver(phase);
    vec3 cMagenta = abPhaseMagenta(phase);
    vec3 cWhite = abPhaseIceWhite(phase);

    // ── Stage 2：阶跃式空间玻璃剪切 WARP（步行丝带 warpWeight=0 自动跳过，零画面晃动） ──
    if (stageMode == 2) {
        if (warpWeight <= 0.01) {
            discard;
        }
        vec2 t2 = normalize(vViewTangent.xy + vec2(1.0e-5, 0.0));
        vec2 perp = vec2(-t2.y, t2.x);
        float shearSign = (v >= 0.80) ? 1.0 : -1.0;
        float shearBand = exp(-pow((v - 0.80) / 0.18, 2.0)) * arcEnv * lifeFade;
        vec2 offset = (t2 * 0.72 + perp * 0.28) * (shearSign * 0.024 * warpScale * warpWeight * shearBand);
        float depthWeight = stSaturate(1.0 / (1.0 + vViewDist * 0.06)) * shearBand;
        float chroma = stSaturate(shearBand * (0.65 + 0.35 * phase) * (1.0 - blueprint * 0.85));
        fragColor = vec4(stSanitize(vec3(offset.x, offset.y, depthWeight)), chroma);
        return;
    }

    // ── Stage 0：白昼超高反差漆黑冷靛空间切口（步行轻盈流光带自动收敛暗核不脏脚底，挥斩满开黑洞伤口！） ──
    if (stageMode == 0) {
        float coreBand = smoothstep(0.18, 0.56, v) * (1.0 - smoothstep(0.91, 0.98, v));
        float ribbonDarkScale = isRibbon ? mix(0.36, 0.92, smoothstep(0.22, 0.82, vArcMeta.g)) : 1.0;
        float darkAlpha = stSaturate(shapeMask * lifeFade * mix(0.95, 0.48, isCompanion) * ribbonDarkScale * (0.62 + 0.38 * coreBand));
        // 深渊暗腔里稀疏闪烁圆形针尖碎星（乘圆形径向高斯，彻底告别方块马赛克）
        vec2 starGrid = vec2(u * 96.0, v * 32.0);
        vec2 starLocal = fract(starGrid) - 0.5;
        float starHash = stHash12(floor(starGrid));
        float starPin = smoothstep(0.942, 0.992, starHash) * exp(-dot(starLocal, starLocal) * 44.0) * coreBand * (1.0 - isCompanion);
        vec3 voidInterior = vec3(0.001, 0.0025, 0.010)
            + cRoyal * (microShard * 0.18 * (1.0 - blueprint))
            + cIndigo * (crackLine * 0.42 * (1.0 - blueprint))
            + cSilver * (starPin * 0.95);
        if (blueprint > 0.004) {
            voidInterior = mix(voidInterior, vec3(0.0), blueprint);
        }
        fragColor = vec4(stSanitize(voidInterior * darkAlpha), darkAlpha);
        return;
    }

    // ── Stage 1：HDR 极致凌厉单锋切刃 + 空间撕裂电弧（绝不糊宽条） ──
    // 主刃锋：极锐利 1.5px 恒星白核心 + 紧贴外侧冰青切伦科夫流光
    float razorWhite = exp(-pow((v - 0.915) / (isCompanion > 0.5 ? 0.016 : 0.018), 2.0));
    float razorCyan = exp(-pow((v - 0.885) / (isCompanion > 0.5 ? 0.036 : 0.048), 2.0));
    // 内侧碎裂断壁细边（紧贴漆黑空间切口内缘，勾勒玻璃碎裂剪影）
    float innerFractureEdge = exp(-pow((v - (innerThresh + 0.08)) / 0.032, 2.0)) * (1.0 - isCompanion);
    float fractureVeins = crackLine * smoothstep(0.24, 0.86, v) * (1.0 - isCompanion * 0.75);
    float tipFlash = smoothstep(0.68, 0.96, u);

    vec3 slashEmit = cWhite * (razorWhite * (2.85 + 1.15 * tipFlash))
        + cCyan * (razorCyan * 1.45 + innerFractureEdge * 0.88 + fractureVeins * 0.75)
        + cIndigo * (fractureVeins * 1.15 + innerFractureEdge * 0.45)
        + cMagenta * ((innerFractureEdge * (0.20 + 0.95 * phase) + fractureVeins * (0.28 + 1.10 * phase)));

    // 伴生 ±6.5° 回声切线：一根刮胡刀般极纤细的高冷冰青/洋红发丝锋线
    if (isCompanion > 0.5) {
        slashEmit = (cCyan * 1.55 + cMagenta * (0.32 + 1.05 * phase) + cWhite * 1.35) * razorWhite;
    }

    if (blueprint > 0.004) {
        float cadRail = stSaturate(razorWhite * 1.35 + innerFractureEdge * 0.92);
        vec3 bpEmit = vec3(0.965, 0.982, 1.0) * (cadRail * 1.95);
        slashEmit = mix(slashEmit, bpEmit, blueprint);
    }

    vec3 outHdr = stSoftKneeClamp(slashEmit * (arcEnv * lifeFade * energyBoost * energyScale), 0.16);
    fragColor = vec4(stSanitize(outHdr), 1.0);
}
