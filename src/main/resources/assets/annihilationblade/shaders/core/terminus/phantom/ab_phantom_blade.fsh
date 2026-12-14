#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>
#moj_import <annihilationblade:ab_spatial_refraction.glsl>

// =================================================================================================
// 湮灭之刃 3.0 3D 黑曜紫晶反曲幻影刃片元着色器（Step T2.4 终铸版 · 100% 匹配 ab_phantom_blade.vsh）
// =================================================================================================
uniform sampler2D Sampler0; // R32F 主世界深度
uniform sampler3D Noise3D;  // GL_TEXTURE12

uniform mat4 ProjMat;
uniform float StTime;
uniform vec4 SwordParams; // x=hdrPass(>0.5), y=depthBiasNdc, z=energyScale, w=hasNoise3D
uniform vec4 PhaseState;  // x=liberationPhase(0..1), y=blueprintPhase(0..1), z=unused, w=unused

in vec4 vSwordMeta;
in vec2 vSwordUv;
in vec3 vWorldRelPos;
in vec3 vWorldNormal;
in float vViewDist;

out vec4 fragColor;

void main() {
    float normalCrease = length(dFdx(vWorldNormal)) + length(dFdy(vWorldNormal));

    ivec2 depthDim = textureSize(Sampler0, 0);
    ivec2 depthPx = clamp(ivec2(gl_FragCoord.xy), ivec2(0), depthDim - ivec2(1));
    float sceneDepth = texelFetch(Sampler0, depthPx, 0).r;
    if (sceneDepth < 0.9999) {
        float ndc = sceneDepth * 2.0 - 1.0;
        float sceneLinear = ProjMat[3][2] / (ndc + ProjMat[2][2]);
        if (vViewDist > sceneLinear + 0.12) {
            discard;
        }
    }

    float partKind = vSwordMeta.r;
    float seed = vSwordMeta.g;
    float speedGlow = 0.5 + vSwordMeta.b * 1.5;
    float alpha = stSaturate(vSwordMeta.a);
    if (alpha <= 0.005) {
        discard;
    }

    bool hdrPass = SwordParams.x > 0.5;
    float energyScale = max(SwordParams.z, 0.1);
    float hasNoise3D = SwordParams.w;
    float phase = stSaturate(PhaseState.x);
    float blueprint = stSaturate(PhaseState.y);

    vec3 N = normalize(vWorldNormal + vec3(0.0, 1.0e-6, 0.0));
    vec3 V = normalize(-vWorldRelPos + vec3(0.0, 0.0, 1.0e-6));
    float ndv = abs(dot(N, V));
    float fresnel = stSafePow(1.0 - ndv, 3.0);

    vec3 cAbyss = abPhaseAbyss(phase);
    vec3 cRoyal = abPhaseRoyalBlue(phase);
    vec3 cIndigo = abPhaseElectricIndigo(phase);
    vec3 cCyan = abPhaseCyan(phase);
    vec3 cSilver = abPhaseSilver(phase);
    vec3 cMagenta = abPhaseMagenta(phase);
    vec3 cWhite = abPhaseIceWhite(phase);

    // 非周期 3D 空间内裂纹脉络（绝无规则斑马纹）
    vec3 nP = vec3(vSwordUv.x * 2.4 - StTime * 0.45 + seed * 3.1, vSwordUv.y * 1.9 + seed * 1.7, seed * 4.3);
    float riftCrack;
    float deepCloud;
    if (hasNoise3D > 0.5) {
        vec4 sA = textureLod(Noise3D, nP, 0.0);
        vec4 sB = textureLod(Noise3D, nP * 2.3 + vec3(sA.a * 0.3, -sA.r * 0.25, 0.2), 0.0);
        float ridge = 1.0 - abs((sA.g * 0.5 + sB.g * 0.5) * 2.0 - 1.0);
        riftCrack = stSafePow(stSaturate(ridge), 5.5);
        deepCloud = smoothstep(0.42, 0.88, sA.r);
    } else {
        float n = stNoise3(nP * 3.4);
        riftCrack = stSafePow(1.0 - abs(n * 2.0 - 1.0), 5.5);
        deepCloud = smoothstep(0.45, 0.86, n);
    }

    float tipBoost = smoothstep(0.72, 1.0, vSwordUv.x);
    float pulse = stSafePow(0.5 + 0.5 * sin(vSwordUv.x * 9.0 - StTime * 5.2 + seed * 12.0), 5.0);
    // 刮胡刀般极锐单侧冰青→恒星白刃锋与镐棱
    float razorEdge = exp(-pow((vSwordUv.y - 0.96) / 0.075, 2.0));
    float shinogiRidge = exp(-pow((vSwordUv.y - 0.55) / 0.048, 2.0));

    if (hdrPass) {
        vec3 emit = vec3(0.0);
        if (partKind > 0.22 && partKind < 0.56) {
            emit = mix(cCyan, cWhite, 0.42 + 0.52 * tipBoost) * (razorEdge * (1.85 + 0.95 * pulse) * speedGlow)
                + cCyan * (shinogiRidge * 0.52 + tipBoost * 0.65)
                + cMagenta * (razorEdge * (0.22 + 1.15 * phase) * pulse);
        } else if (partKind <= 0.22) {
            emit = cCyan * (shinogiRidge * 0.45 + riftCrack * 0.92 + tipBoost * fresnel * 0.85)
                + cIndigo * (riftCrack * 0.85)
                + cMagenta * (riftCrack * (0.28 + 1.15 * phase));
        } else {
            emit = cSilver * (stSafePow(fresnel, 2.2) * 0.52) + cCyan * (stSafePow(fresnel, 2.4) * pulse * 0.62);
        }

        if (blueprint > 0.004) {
            float cad = stSaturate(smoothstep(0.16, 0.46, normalCrease) + razorEdge * 0.92 + shinogiRidge * 0.55);
            emit = mix(emit, vec3(0.965, 0.982, 1.0) * (cad * 1.35), blueprint);
        }
        vec3 outHdr = stSoftKneeClamp(emit * energyScale * alpha, 0.18);
        fragColor = vec4(stSanitize(outHdr), 1.0);
        return;
    }

    // Body Pass：深邃漆黑冷靛曜石晶刃 + 冰青单锋渐变 + 深黑拉丝金属立体小护手
    vec3 T, B;
    stSafeOrthoBasis(N, T, B);
    vec3 lightDir = normalize(vec3(0.32, 0.78, 0.52));
    vec3 bodyCol;
    if (partKind > 0.56) {
        bodyCol = abAnisoBrushedMetal(N, V, T, lightDir, cAbyss * 1.8 + cRoyal * 0.10, cSilver * 0.72, 0.14, 0.34, 0.82);
        bodyCol += cCyan * (stSafePow(fresnel, 2.8) * 0.28);
    } else if (partKind > 0.22) {
        // 下半刃面：从镐棱深宝蓝黑曜快速过渡到刀刃极锐冰青→恒星白切锋
        float edgeGrad = stSafePow(stSaturate((vSwordUv.y - 0.55) / 0.45), 2.1);
        vec3 bladeGrad = mix(cAbyss * 1.4 + cRoyal * 0.28, cCyan * 1.05, edgeGrad);
        bodyCol = bladeGrad + cWhite * (razorEdge * (0.72 + 0.65 * tipBoost))
            + cIndigo * (riftCrack * 0.45)
            + cMagenta * (razorEdge * (0.12 + 0.58 * phase));
    } else {
        // 上半镐造背脊：深黑曜冷靛晶腔 + 电光紫/冰青微裂脉 + 锐利镐棱线
        vec3 crystalCore = cAbyss * 1.2 + mix(cRoyal * 0.32, cIndigo * 0.62, deepCloud) * (0.38 + 0.75 * riftCrack);
        bodyCol = crystalCore + cCyan * (shinogiRidge * 0.48 + fresnel * 0.32)
            + cMagenta * (riftCrack * (0.18 + 0.72 * phase));
    }

    if (blueprint > 0.004) {
        float wire = stSaturate(smoothstep(0.16, 0.46, normalCrease) + razorEdge * 0.88 + shinogiRidge * 0.48);
        vec3 bpCol = abConvertToBlueprintCad(wire * 0.90, fresnel * 0.25, 0.0);
        bodyCol = mix(bodyCol, bpCol, blueprint);
    }

    float outAlpha = stSaturate(alpha * 0.98);
    fragColor = vec4(stSanitize(bodyCol * outAlpha), outAlpha);
}
