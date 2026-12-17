#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:ab_spatial_refraction.glsl>

// 湮灭之刃 3.0 SE 3「因果坍缩·时空裂痕」喉心真皮肤 3D 潮汐拉丝吞噬 Body 通道（v2 精雕版）
// 修复 v1 蓝图态实心灰块与正常态偏亮方盒感：
//   · 正常态：真实皮肤沉入深冷渊蓝吞噬暗影，沿裂口剪断线燃起极锐冰青锋刃与 3D 裂纹；
//   · 蓝图态：100% 纯黑墨底 #000000 实体剪影 + 仅 1px 抗锯齿瓷白 CAD 拓扑线框与裂解扫描边（0 灰块糊屏）！
uniform sampler2D Sampler0; // R32F 场景原始深度
uniform sampler2D Sampler1; // 生物真实皮肤贴图
uniform sampler3D Noise3D;  // GL_TEXTURE12 64³ 体积噪声

uniform mat4 InvProj;
uniform vec2 OutSize;
uniform float AbTime;
uniform vec4 EntityMeta; // x=hasNoise3D, y=hasSkinTex, zw=reserved

in vec4 vColor;
in vec2 vUv;
in vec3 vWorldRel;
in vec3 vWorldNorm;
in float vViewDist;
in vec3 vMeta; // x=cellHash01, y=shearFlash01, z=dissolve01
in vec3 vBary;
flat in int vMode;

out vec4 fragColor;

void main() {
    // 一致控制流内预先求值法线硬棱导数与重心导数（严格遵守 OpenGL 3.2 / GLSL 150 红线）
    vec3 nInit = normalize(vWorldNorm + vec3(0.0, 1.0e-6, 0.0));
    float hardCrease = smoothstep(0.28, 0.82, length(fwidth(nInit)));
    vec3 baryFw = max(fwidth(vBary), vec3(1.0e-4));
    vec3 baryPx = vBary / baryFw;
    float minBaryPx = min(baryPx.x, min(baryPx.y, baryPx.z));
    float baryHairline = 1.0 - smoothstep(0.10, 0.85, minBaryPx);

    float alpha = vColor.a;
    if (alpha <= 0.004) {
        discard;
    }

    vec2 screenUv = clamp(gl_FragCoord.xy / max(OutSize, vec2(1.0)), vec2(0.001), vec2(0.999));
    float rawDepth = textureLod(Sampler0, screenUv, 0.0).r;
    float sceneT = stSceneDistance(rawDepth, screenUv, InvProj);
    if (rawDepth < 0.9999 && vViewDist > sceneT + 0.14) {
        discard;
    }

    float slitProx = vColor.r;
    float stretch = vColor.g;
    float bpMix = vColor.b;
    float cellHash = vMeta.x;
    float shearFlash = vMeta.y;
    float dissolve = vMeta.z;
    float hasNoise = EntityMeta.x;
    float hasSkin = EntityMeta.y;

    float n1 = (hasNoise > 0.5)
        ? textureLod(Noise3D, vWorldRel * 2.55 + vec3(cellHash * 3.1, AbTime * 0.22, 0.0), 0.0).r
        : 0.5;
    float n2 = (hasNoise > 0.5)
        ? textureLod(Noise3D, vWorldRel * 4.60 - vec3(0.0, AbTime * 0.28, cellHash * 2.7), 0.0).g
        : 0.5;

    float pixelOrder = clamp((1.0 - slitProx) * 0.42 + cellHash * 0.28 + n1 * 0.30, 0.0, 1.0);
    float burnThreshold = dissolve * 1.24 - 0.14;
    if (burnThreshold > pixelOrder + 0.04) {
        discard;
    }
    float burnRim = smoothstep(pixelOrder - 0.048, pixelOrder + 0.022, burnThreshold);

    vec3 V = normalize(-vWorldRel + vec3(0.0, 0.0, 1.0e-6));
    vec3 N = normalize(vWorldNorm + vec3(0.0, 1.0e-6, 0.0));
    float fresnel = stSafePow(1.0 - abs(dot(N, V)), 3.2);
    float lightWrap = 0.32 + 0.68 * clamp(dot(N, normalize(vec3(0.32, 0.86, 0.38))) * 0.5 + 0.5, 0.0, 1.0);

    vec3 cAbyss = abPhaseAbyss(0.55);
    vec3 cRoyal = abPhaseRoyalBlue(0.55);
    vec3 cIndigo = abPhaseElectricIndigo(0.65);
    vec3 cCyan = abPhaseCyan(0.62);
    vec3 cWhite = abPhaseIceWhite(0.62);
    vec3 cMag = abPhaseMagenta(0.82);

    float ridge = stSafePow(clamp(1.0 - abs(n1 * 2.0 - 1.0), 0.0, 1.0), 11.0)
        * smoothstep(0.36, 0.84, n2);
    float crackLine = clamp(max(ridge * (0.55 + 0.45 * stretch), baryHairline * stretch * 0.18), 0.0, 1.0);

    vec3 bodyCol = cAbyss;
    if (vMode == 1 && hasSkin > 0.5) {
        vec4 skinTex = textureLod(Sampler1, vUv, 0.0);
        if (skinTex.a < 0.12) {
            discard;
        }
        vec3 linSkin = pow(max(skinTex.rgb, vec3(0.0)), vec3(2.2)) * lightWrap;
        // 保留外端真实生物皮肤辨识度，同时在靠近裂口喉心与高拉丝区平滑坠入冷靛深渊影！
        float abyssShift = clamp(0.16 + stretch * 0.42 + dissolve * 0.34 + slitProx * 0.28, 0.0, 0.84);
        vec3 coldShadowSkin = mix(vec3(0.0018, 0.0055, 0.022) + cRoyal * 0.12, linSkin * vec3(0.22, 0.46, 0.86), 0.52);
        bodyCol = mix(linSkin * 0.88, coldShadowSkin, abyssShift);
        bodyCol += mix(cRoyal, cCyan, 0.58) * (fresnel * (0.20 + 0.32 * stretch));
    } else {
        vec3 proxyAbyss = abEvalAbyssRiftParallax(V, vUv, cellHash, 0.55, AbTime, Noise3D, hasNoise);
        bodyCol = proxyAbyss * (0.72 + 0.30 * lightWrap) + mix(cRoyal, cCyan, fresnel) * (0.24 * fresnel);
    }

    // 极锐脊线剪断切锋（仅紧贴缝口燃起，不把整面躯干洗白）
    float seamCut = stSafePow(slitProx, 6.2) * (0.45 + 0.55 * shearFlash);
    bodyCol += mix(cCyan, cWhite, seamCut * 0.64) * (seamCut * 0.85);
    bodyCol += (mix(cIndigo, cCyan, 0.68) + cMag * 0.24) * (crackLine * 0.38 + burnRim * 0.82);

    if (bpMix > 0.002) {
        // 蓝图 CAD 严格 100% 干净纯黑墨底 + 仅 90° 硬棱与极锐外轮廓建筑线稿 + 烧蚀锋线（严禁灰阶糊面！）
        float silEdge = smoothstep(0.80, 0.96, 1.0 - abs(dot(N, V)));
        float seamEdgeLine = exp(-abs(slitProx - 0.80) * 32.0) * (0.45 + 0.55 * shearFlash);
        float cadWire = clamp(max(max(hardCrease * 0.95, silEdge * 0.95), max(burnRim * 1.10, seamEdgeLine * 0.80)), 0.0, 1.0);
        bodyCol = mix(bodyCol, abConvertToBlueprintCad(cadWire, 0.0, 0.0), bpMix);
    }

    float outA = clamp(alpha * (1.0 - burnRim * 0.30), 0.0, 0.985);
    fragColor = vec4(max(stSanitize(bodyCol), vec3(0.0)) * outA, outA);
}
