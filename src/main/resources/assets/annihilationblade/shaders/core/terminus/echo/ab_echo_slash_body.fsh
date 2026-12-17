#version 150
#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:ab_spatial_refraction.glsl>

// =================================================================================================
// 湮灭之刃 3.0 SE 4「归墟回响」空间玻璃崩裂反斩刀弧 × 超锐内凹 4 芒星（Body Pass · T4.1c 精铸版）
//   - 彻底告别平涂紫胶带、粉红直边与胖白蛋星芒！
//   - Part 5: 3D 弯曲月牙刀弧 —— 双八度 Noise3D 玻璃崩裂锯齿内缘 + 75% 极夜墨黑空间伤口 + 圆形微星 + 剃刀单锋
//   - Part 6: 空间撕裂直线黑痕斩线（暗曜深渊裂口 + 极细冷白切缝）
//   - Part 7: 电影级超锐内凹 4 芒闪星（极小核心 + 纤长冷白星针，0% 白蛋感、0% 矩形硬边）
// =================================================================================================
uniform sampler2D Sampler1; // SceneDepthTex (R32F)
uniform sampler3D Noise3D;  // GL_TEXTURE12
uniform mat4 InvProj;
uniform vec2 OutSize;
uniform float AbTime;

in vec4 vColor;
in vec2 vUv;
in float vViewDist;
in vec3 vMeta; // x=seed01, y=energy01, z=sweepTail
flat in int vPartId;
flat in float vExtraPhase; // sweepHead

out vec4 outColor;

void main() {
    vec2 screenUv = gl_FragCoord.xy / max(OutSize, vec2(1.0));
    float rawDepth = textureLod(Sampler1, screenUv, 0.0).r;
    float dU = max(fwidth(vUv.x), 0.002);
    float dV = max(fwidth(vUv.y), 0.002);

    // 双八度 3D 玻璃撕裂域扭曲噪波（分支外一致控制流采样）
    float seed = vMeta.x;
    vec3 pA = vec3(vUv.x * 2.4 - AbTime * 0.9 + seed * 3.1, vUv.y * 1.9, AbTime * 0.14 + seed);
    vec4 sA = textureLod(Noise3D, pA, 0.0);
    vec3 pB = vec3(vUv.x * 5.6 - AbTime * 1.7 + sA.a * 0.36, vUv.y * 4.1 - sA.r * 0.28, sA.b * 0.52 + 0.19);
    vec4 sB = textureLod(Noise3D, pB, 0.0);

    float alphaIn = vColor.a;
    if (alphaIn <= 0.004) {
        discard;
    }

    float sceneDist = stSceneDistance(rawDepth, screenUv, InvProj);
    if (rawDepth < 0.9999 && vViewDist > sceneDist + 0.08) {
        discard;
    }

    float phase = clamp(vColor.r, 0.0, 1.0);
    float linkage = clamp(vColor.g, 0.0, 1.0);
    float bp = clamp(vColor.b, 0.0, 1.0);
    float sweepHead = max(0.04, vExtraPhase);
    float sweepTail = clamp(vMeta.z, 0.0, 0.98);

    vec3 cRoyal = abPhaseRoyalBlue(phase);
    vec3 cIndigo = abPhaseElectricIndigo(phase);
    vec3 cCyan = abPhaseCyan(phase);
    vec3 cSilver = abPhaseSilver(phase);
    vec3 cWhite = abPhaseIceWhite(phase);
    vec3 cMag = abPhaseMagenta(phase);

    vec3 col = vec3(0.0);
    float outAlpha = 0.0;

    if (vPartId == 5) {
        // 动态扫掠窗口：前端如太刀切先极速收尖，尾端斜向拉丝消逝
        float u = clamp(vUv.x, 0.0, 1.0);
        float v = clamp(vUv.y, 0.0, 1.0);
        float headCut = 1.0 - smoothstep(sweepHead - 0.09, sweepHead + 0.015 + dU, u);
        float tailCut = smoothstep(sweepTail - 0.015 - dU, sweepTail + 0.22, u);
        float tipTaper = (1.0 - smoothstep(0.84, 1.0, u)) * smoothstep(0.0, 0.20, u);
        float arcEnv = headCut * tailCut * tipTaper;

        float shardNoise = sA.r * 0.62 + sB.r * 0.38;
        float ridge = 1.0 - abs((sA.g * 0.56 + sB.g * 0.44) * 2.0 - 1.0);
        float crackLine = pow(clamp(ridge, 0.0, 1.0), 8.0);
        float microShard = smoothstep(0.76, 0.94, sB.b);

        // 玻璃崩裂不规则锯齿内缘 + 笔直剃刀外缘（u 越靠两端切口越窄，自然成月牙锋尖！）
        float endNarrow = (1.0 - tipTaper) * 0.46;
        float innerThresh = 0.14 + endNarrow + shardNoise * 0.32 + (1.0 - alphaIn) * 0.24;
        float jaggedInner = smoothstep(innerThresh, innerThresh + 0.11 + dV, v);
        float outerCut = 1.0 - smoothstep(0.955 - dV, 0.995, v);
        float shapeMask = arcEnv * jaggedInner * outerCut;
        if (shapeMask <= 0.005) {
            discard;
        }

        // 75%+ 极夜墨黑空间伤口基底（白昼下形成震撼反差）
        float coreBand = smoothstep(innerThresh + 0.06, 0.72, v) * (1.0 - smoothstep(0.90, 0.97, v));
        // 深渊切口内极稀疏圆形针尖碎星
        vec2 starGrid = vec2(u * 88.0, v * 28.0);
        vec2 starLocal = fract(starGrid) - 0.5;
        float starHash = stHash12(floor(starGrid));
        float starPin = smoothstep(0.948, 0.994, starHash) * exp(-dot(starLocal, starLocal) * 48.0) * coreBand;

        // 极锐 1.5px 剃刀外锋 + 紧贴内缘锯齿的玻璃断壁细边
        float razorEdge = exp(-pow((v - 0.925) / max(0.016, dV * 1.1), 2.0));
        float innerRim = exp(-pow((v - (innerThresh + 0.045)) / max(0.022, dV * 1.2), 2.0));

        vec3 voidInterior = vec3(0.0008, 0.0018, 0.0075)
            + cRoyal * (microShard * 0.16)
            + cIndigo * (crackLine * 0.36)
            + cSilver * (starPin * 0.92)
            + mix(cCyan, cWhite, 0.52) * (razorEdge * 0.92)
            + mix(cIndigo, cCyan, 0.45) * (innerRim * 0.38)
            + cMag * (crackLine * innerRim * (0.35 + 0.65 * linkage));

        vec3 bpCol = vec3(0.96, 0.98, 1.0) * (razorEdge * 0.95 + innerRim * 0.65);
        col = mix(voidInterior, bpCol, bp);
        outAlpha = clamp(shapeMask * (0.78 + 0.22 * coreBand) * alphaIn, 0.0, 0.96);
    } else if (vPartId == 6) {
        // Part 6: 极锋锐空间撕裂直线黑痕斩线（漆黑空间缝心 + 刮胡刀级冷白切锋）
        float u = clamp(vUv.x, 0.0, 1.0);
        float headCut = 1.0 - smoothstep(sweepHead - 0.05, sweepHead + 0.02 + dU, u);
        float lenEnv = sin(u * 3.14159265) * headCut;
        float distC = abs(vUv.y - 0.5) * 2.0;
        // 斩痕向两端收成针尖
        float widthScale = max(0.12, pow(lenEnv, 0.75));
        float normDist = distC / widthScale;
        if (normDist > 1.05 || lenEnv <= 0.005) {
            discard;
        }
        float darkTrench = 1.0 - smoothstep(0.32, 0.92 + dV, normDist);
        float needleCore = exp(-pow(normDist / 0.16, 2.0));
        float ridge = 1.0 - abs(sB.g * 2.0 - 1.0);
        float vein = pow(clamp(ridge, 0.0, 1.0), 6.0) * darkTrench;

        col = vec3(0.001, 0.002, 0.009) * darkTrench
            + cIndigo * (vein * 0.45)
            + mix(cCyan, cWhite, 0.70) * (needleCore * 1.05)
            + cMag * (vein * linkage * 0.45);
        col = mix(col, vec3(0.97, 0.99, 1.0) * needleCore, bp);
        outAlpha = clamp(max(darkTrench * 0.90, needleCore), 0.0, 1.0) * alphaIn;
    } else {
        // Part 7: 电影级超锐内凹 4 芒闪星（双曲线星针，绝无肥胖白蛋！）
        vec2 p = vUv;
        float r = length(p);
        float edgeMask = (1.0 - smoothstep(0.65, 0.99, abs(p.x))) * (1.0 - smoothstep(0.65, 0.99, abs(p.y)));
        // 主横星针（细长锋锐）+ 副纵星针（较短纤细）+ 极小菱形微核
        float hRay = exp(-abs(p.y) / (0.011 + 0.014 * abs(p.x))) * exp(-abs(p.x) * 3.6);
        float vRay = exp(-abs(p.x) / (0.009 + 0.012 * abs(p.y))) * exp(-abs(p.y) * 5.2);
        float diag1 = exp(-abs(p.x - p.y) * 42.0) * exp(-r * 8.5) * 0.45;
        float diag2 = exp(-abs(p.x + p.y) * 42.0) * exp(-r * 8.5) * 0.45;
        float diamondCore = exp(-(abs(p.x) * 1.15 + abs(p.y) * 1.55) * 14.0);
        float star = clamp((diamondCore + hRay * 0.95 + vRay * 0.72 + diag1 + diag2) * edgeMask, 0.0, 1.0);
        if (star <= 0.008) {
            discard;
        }
        col = cWhite * clamp(diamondCore * 1.1 + hRay * 0.65, 0.0, 1.0)
            + cCyan * clamp(hRay * 0.55 + vRay * 0.55, 0.0, 1.0)
            + cIndigo * clamp((diag1 + diag2) * 0.9 + vRay * 0.25, 0.0, 1.0);
        col = mix(col, vec3(0.98, 0.99, 1.0) * star, bp);
        outAlpha = star * alphaIn;
    }

    col = stSanitize(col) * outAlpha;
    outColor = vec4(col, clamp(outAlpha, 0.0, 1.0));
}
