#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:ab_spatial_refraction.glsl>

// 湮灭之刃能力 B1 真 3D 空间断面门 Body Pass（精修版：暗曜深蓝厚晶裂框 + 深邃极夜星渊门腔 + 斜棱镜面裂纹，告别白甜甜圈与同心圆）
uniform sampler2D Sampler0; // R32F 世界深度
uniform sampler2D Sampler1; // 线性 HDR 场景图（SSR 回落）
uniform sampler2D Sampler2; // WorldCapture 3x2 实时环境立方图集
uniform sampler2D Sampler3; // 64x64 蓝噪声
uniform sampler3D Noise3D;  // GL_TEXTURE12 64^3 体积噪声

uniform mat4 ProjMat;
uniform vec2 OutSize;
uniform float AbTime;
uniform vec3 CamPos;
uniform float PassMode;
uniform vec4 CaptureMeta;

in vec4 vColor;
in vec2 vUv;
in vec3 vWorldRel;
in vec3 vWorldNorm;
in vec3 vViewNorm;
in float vViewDist;
in vec3 vMeta;
flat in int vPartId;

out vec4 fragColor;

float abLinearViewZ(float rawDepth) {
    float ndcZ = rawDepth * 2.0 - 1.0;
    return ProjMat[3][2] / (ndcZ + ProjMat[2][2]);
}

void main() {
    vec2 screenUv = clamp(gl_FragCoord.xy / max(OutSize, vec2(1.0)), vec2(0.001), vec2(0.999));
    float rawDepth = textureLod(Sampler0, screenUv, 0.0).r;
    if (rawDepth < 0.9999) {
        float sceneZ = abLinearViewZ(rawDepth);
        if (vViewDist > sceneZ + 0.10) {
            discard;
        }
    }

    vec3 viewDir = normalize(vWorldRel + vec3(0.0, 0.0, 1.0e-6));
    vec3 N = normalize(vWorldNorm + vec3(0.0, 1.0e-6, 0.0));
    float ndv = abs(dot(N, -viewDir));
    float fresnel = stSafePow(1.0 - ndv, 3.0);

    float magPulse = vColor.r;
    float pulse = vColor.g * 2.5;
    float bpMix = vColor.b;
    float alpha = vColor.a;
    float seed01 = vMeta.x;
    float open01 = vMeta.y;
    float rimW = vMeta.z;

    vec3 refractWorld = abEvalMirrorFacetRefraction(
        screenUv, viewDir, N, vUv, seed01 * 7.31 + 0.42, magPulse, AbTime,
        Sampler1, Sampler2, CaptureMeta.x, CaptureMeta.y, Noise3D, 1.0
    );
    vec3 abyssGallery = abEvalAbyssRiftParallax(
        viewDir + N * 0.28, vUv, seed01 * 11.7 + 1.13, magPulse, AbTime * 1.12, Noise3D, 1.0
    );
    vec4 n3 = textureLod(Noise3D, (vWorldRel + CamPos) * 0.65 + vec3(seed01 * 3.1, AbTime * 0.06, 0.0), 0.0);

    vec3 cAbyss = abPhaseAbyss(magPulse);
    vec3 cRoyal = abPhaseRoyalBlue(magPulse);
    vec3 cIndigo = abPhaseElectricIndigo(magPulse);
    vec3 cCyan = abPhaseCyan(magPulse);
    vec3 cSilver = abPhaseSilver(magPulse);
    vec3 cWhite = abPhaseIceWhite(magPulse);
    vec3 cMagenta = abPhaseMagenta(magPulse);

    vec3 col = cAbyss;
    float outA = alpha;

    if (vPartId == 0) {
        // Part 0：深陷极夜异界门腔（中心 70% 绝对极夜星渊深腔 + 斜棱镜裂面 + 歪斜实景透视）
        vec2 centered = (vUv - 0.5) * 2.0;
        float rad = length(centered);
        // 锐利非对称斜向空间镜面裂纹（取代规则同心圆，宛如空间碎裂折面）
        vec2 rotP = stRot2(0.62 + seed01 * 2.1) * centered;
        float shardCut1 = exp(-abs(rotP.x * 0.85 + rotP.y * 0.35 - 0.12) * 34.0) * smoothstep(0.15, 0.85, rad);
        float shardCut2 = exp(-abs(rotP.x * -0.45 + rotP.y * 0.92 + 0.22) * 42.0) * smoothstep(0.20, 0.92, rad);
        float facetCrack = clamp(shardCut1 + shardCut2 * 0.75, 0.0, 1.0);
        // 硬朗斜反光晶面区分
        float facetPlane = smoothstep(0.42, 0.62, n3.r) * 0.16 * smoothstep(0.18, 0.95, rad);

        float innerRazor = smoothstep(0.88, 1.0, rimW);
        // 压深实景亮度仅保留清晰倒影剪影，绝不发灰洗白深渊暗腔
        vec3 deepRefract = refractWorld * 0.52;
        float worldMix = clamp(0.28 + 0.22 * open01, 0.0, 0.52) * smoothstep(0.14, 0.72, rad);
        col = mix(cAbyss * 0.85 + abyssGallery * 0.92, deepRefract + abyssGallery * 0.52, worldMix);
        col = mix(cAbyss * 0.55, col, smoothstep(0.05, 0.58, rad) * 0.86 + 0.14);
        col += mix(cRoyal, cIndigo, 0.5) * facetPlane;
        col += mix(cCyan, cSilver, 0.45) * (facetCrack * (0.28 + 0.24 * pulse));
        col += mix(cCyan, cWhite, innerRazor) * (innerRazor * (0.58 + 0.42 * pulse));
        col += cMagenta * ((innerRazor * 0.65 + facetCrack * 0.42) * magPulse);
        outA = alpha * (0.96 + 0.04 * innerRazor);
    } else {
        // Part 1：暗曜蓝钢厚晶门框（82% 面积压为极夜渊蓝×皇家蓝宝石硬折面，仅最内沿 1.5px 燃起冰青刮胡刀切锋）
        float bevel = stSaturate(vUv.y);
        float innerRazor = exp(-bevel * 24.0);
        float outerRidge = exp(-pow((bevel - 0.92) / 0.06, 2.0));
        float crystalFacet = smoothstep(0.36, 0.72, n3.g);

        vec3 obsidianCrystal = mix(cAbyss * 1.15, cRoyal * 0.52, crystalFacet * 0.68 + fresnel * 0.35);
        obsidianCrystal += cIndigo * (crystalFacet * 0.24 + fresnel * 0.22);
        col = obsidianCrystal;
        col += mix(cCyan, cWhite, innerRazor) * (innerRazor * (0.85 + 0.45 * pulse));
        col += mix(cSilver, cCyan, 0.42) * (outerRidge * (0.26 + 0.22 * fresnel));
        col += cMagenta * ((innerRazor * 0.75 + outerRidge * 0.35) * magPulse);
        outA = alpha * mix(0.97, 0.88, bevel);
    }

    if (bpMix > 0.005) {
        float cadEdge = (vPartId == 0)
            ? clamp(smoothstep(0.90, 1.0, rimW) * 1.15 + smoothstep(0.03, 0.0, abs((vUv.x - 0.5) * 0.7 + (vUv.y - 0.5) * 0.4)) * 0.45, 0.0, 1.0)
            : clamp(exp(-vUv.y * 20.0) * 1.15 + smoothstep(0.88, 0.98, vUv.y) * 0.65, 0.0, 1.0);
        col = mix(col, abConvertToBlueprintCad(cadEdge, fresnel * 0.25, stLuma(col) * 0.3), bpMix);
    }

    outA = stSaturate(outA);
    fragColor = vec4(max(stSanitize(col), vec3(0.0)) * outA, outA);
}
