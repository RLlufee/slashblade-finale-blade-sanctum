#version 150
#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:ab_spatial_refraction.glsl>

// =================================================================================================
// 湮灭之刃 3.0 SE 5「幻影审判·千刃星流」三阶真 3D 棱晶刃体（Body Pass · Step T4.2b 璀璨重铸）
// 100% 原画冷靛宇宙色板（0% 暖金），高饱和宝石切锋 × 深邃极夜黑曜背脊：
//   partId 0 = 母刃太刀背脊（极夜渊蓝 × 流动皇家蓝/电光靛紫裂脉 × 锐利镐棱）
//   partId 1 = 母刃太刀切锋（铂银冰青 -> 炽冷星白单侧剃刀锋）
//   partId 2 = 母刃护手与剑柄（深黑曜冷钢 + 冷银/冰青细棱）
//   partId 3 = 子刃折面晶刃背脊（深黑曜冷靛芯 + 清晰冰青/靛紫裂脉）
//   partId 4 = 子刃折面晶刃切锋（高饱和切伦科夫冰青 -> 炽冷星白单侧利刃）
//   partId 5 = 追踪崩裂针刃（深曜紫晶多面体 + 鲜明电光靛紫脊 + 裂界洋红焰尖）
// =================================================================================================
uniform sampler2D Sampler1; // R32F 场景深度
uniform sampler3D Noise3D;  // GL_TEXTURE12

uniform mat4 InvProj;
uniform vec2 OutSize;
uniform float AbTime;

in vec4 vColor;     // r=phase, g=overload, b=blueprintMix, a=alpha
in vec2 vUv;        // u=柄->尖(0..1), v=背->锋(0..1)
in vec3 vWorldRel;
in vec3 vWorldNorm;
in float vViewDist;
in float vSeed;
in float vExtra;    // dissolve (0..1)
in float vAuxA;     // speedGlow (0..1)
in float vAuxB;     // splitFlash / linkage (0..1)
flat in int vPartId;

out vec4 outColor;

void main() {
    float normalCrease = length(dFdx(vWorldNorm)) + length(dFdy(vWorldNorm));
    vec2 screenUv = gl_FragCoord.xy / max(OutSize, vec2(1.0));
    float rawDepth = textureLod(Sampler1, screenUv, 0.0).r;

    vec3 nP = vec3(vUv.x * 2.2 - AbTime * 0.65 + vSeed * 4.7, vUv.y * 1.8 + vSeed * 2.3, vSeed * 5.9);
    vec4 sA = textureLod(Noise3D, nP, 0.0);
    vec4 sB = textureLod(Noise3D, nP * 2.15 + vec3(sA.a * 0.24, -sA.r * 0.20, 0.31), 0.0);

    float alphaIn = clamp(vColor.a, 0.0, 1.0);
    if (alphaIn <= 0.005) {
        discard;
    }
    float sceneDist = stSceneDistance(rawDepth, screenUv, InvProj);
    if (rawDepth < 0.9999 && vViewDist > sceneDist + 0.10) {
        discard;
    }

    float dissolve = clamp(vExtra, 0.0, 1.0);
    float dNoise = sA.b * 0.68 + sA.r * 0.32;
    float burnMask = 0.0;
    if (dissolve > 0.004) {
        float edge = dNoise - dissolve * 1.10;
        if (edge < 0.0) {
            discard;
        }
        burnMask = 1.0 - smoothstep(0.0, 0.14, edge);
    }

    float phase = clamp(vColor.r, 0.0, 1.0);
    float overload = clamp(vColor.g, 0.0, 1.0);
    float bp = clamp(vColor.b, 0.0, 1.0);
    float splitFlash = clamp(vAuxB, 0.0, 1.0);

    vec3 N = normalize(vWorldNorm + vec3(0.0, 1.0e-6, 0.0));
    vec3 V = normalize(-vWorldRel + vec3(0.0, 0.0, 1.0e-6));
    float ndv = abs(dot(N, V));
    float fresnel = stSafePow(1.0 - ndv, 2.4);

    vec3 cAbyss = abPhaseAbyss(phase);
    vec3 cRoyal = abPhaseRoyalBlue(phase);
    vec3 cIndigo = abPhaseElectricIndigo(phase);
    vec3 cCyan = abPhaseCyan(phase);
    vec3 cSilver = abPhaseSilver(phase);
    vec3 cMag = abPhaseMagenta(phase);
    vec3 cWhite = abPhaseIceWhite(phase);

    float ridge = 1.0 - abs((sA.g * 0.72 + sB.g * 0.28) * 2.0 - 1.0);
    float riftCrack = stSafePow(stSaturate(ridge), 6.5);
    float deepCloud = smoothstep(0.36, 0.84, sA.r);
    float tipBoost = smoothstep(0.58, 1.0, vUv.x);
    float razorEdge = exp(-pow((vUv.y - 0.965) / 0.085, 2.0));
    float shinogiRidge = exp(-pow((vUv.y - 0.54) / 0.048, 2.0));
    float flowWave = stSafePow(0.5 + 0.5 * sin(vUv.x * 9.0 - AbTime * 7.5 + vSeed * 14.0), 3.0);

    vec3 lightDir = normalize(vec3(0.34, 0.78, 0.52));

    vec3 bodyCol = cAbyss;
    if (vPartId == 0) {
        // 母刃太刀背脊：深沉厚重的极夜漆黑曜钢（强锚定感，不发淡）× 浓郁皇家蓝/电光靛紫裂脉 × 锐利冰青镐棱
        bodyCol = vec3(0.0012, 0.0028, 0.014) + cRoyal * (0.16 + deepCloud * 0.28)
            + cIndigo * (riftCrack * (0.85 + 0.45 * flowWave) + fresnel * 0.42)
            + mix(cRoyal, cCyan, 0.78) * (shinogiRidge * 1.05 + fresnel * 0.55)
            + cCyan * (riftCrack * (0.35 + 0.65 * overload));
    } else if (vPartId == 1) {
        // 母刃太刀切锋：漆黑曜钢急转深宝蓝电冰青 -> 锋利冷白剃刀锋（高反差厚重刃感）
        float grad = stSafePow(stSaturate((vUv.y - 0.54) / 0.46), 1.95);
        bodyCol = mix(vec3(0.0015, 0.0035, 0.018) + cRoyal * 0.30, mix(cRoyal, cCyan, 0.78) * 1.28, grad)
            + cWhite * (razorEdge * (0.98 + 0.55 * tipBoost))
            + cCyan * (razorEdge * (0.68 + 0.65 * overload) + tipBoost * 0.42)
            + cMag * (razorEdge * tipBoost * (0.28 + 0.72 * splitFlash));
    } else if (vPartId == 2) {
        bodyCol = vec3(0.001, 0.002, 0.012) + cRoyal * 0.16 + cCyan * (fresnel * 0.65);
    } else if (vPartId == 3) {
        // 子刃折面晶刃背脊：厚重漆黑曜靛芯 + 浓郁冰青/电紫裂脉
        bodyCol = vec3(0.0015, 0.003, 0.016) + mix(cRoyal * 0.28, cIndigo * 0.68, deepCloud) * (0.48 + 0.68 * riftCrack)
            + cCyan * (shinogiRidge * 0.92 + fresnel * 0.58 + riftCrack * 0.72);
    } else if (vPartId == 4) {
        // 子刃折面晶刃切锋：漆黑曜靛急转浓郁切伦科夫冰青利刃
        float grad = stSafePow(stSaturate((vUv.y - 0.52) / 0.48), 1.85);
        bodyCol = mix(vec3(0.0015, 0.003, 0.018) + cIndigo * 0.42, cCyan * 1.35, grad)
            + cWhite * (razorEdge * (0.95 + 0.55 * tipBoost))
            + cIndigo * (0.36 * (1.0 - grad))
            + cMag * (razorEdge * tipBoost * (0.32 + 0.72 * splitFlash));
    } else {
        // 追踪崩裂针刃：深沉漆黑紫曜石底（绝非淡粉薰衣草牙签！）+ 浓郁电光靛紫脊 + 炽烈洋红锋刃
        float facetLit = stSaturate(dot(N, lightDir) * 0.50 + 0.40);
        float tipMag = smoothstep(0.32, 1.0, vUv.x) * (0.72 + 0.68 * splitFlash + 0.45 * overload);
        bodyCol = vec3(0.004, 0.0012, 0.016) + cIndigo * (0.28 + facetLit * 0.52 + riftCrack * 0.82)
            + cCyan * (razorEdge * 0.45)
            + cMag * (tipMag * (0.88 + 0.92 * razorEdge) + fresnel * 0.68 + razorEdge * 0.52)
            + cWhite * (tipBoost * razorEdge * 0.85);
    }

    bodyCol += mix(cCyan, cMag, 0.35 + 0.5 * splitFlash) * (burnMask * 1.65);

    if (bp > 0.004) {
        float wire = stSaturate(smoothstep(0.16, 0.48, normalCrease) + razorEdge * 0.92 + shinogiRidge * 0.52 + burnMask);
        bodyCol = mix(bodyCol, abConvertToBlueprintCad(wire * 0.94, fresnel * 0.25, 0.0), bp);
    }

    float outAlpha = stSaturate(alphaIn * 0.98);
    outColor = vec4(stSanitize(bodyCol * outAlpha), outAlpha);
}
