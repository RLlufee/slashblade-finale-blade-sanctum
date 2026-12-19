#version 150
#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:ab_spatial_refraction.glsl>

// =================================================================================================
// 湮灭之刃 3.0 SE 5「幻影审判·千刃星流」通用 3D 几何（Body Pass · Step T4.2b 高反差璀璨重铸）
//   partId 0 = Catmull-Rom 星流丝带（饱满电冰青/电光靛紫/裂界洋红宝石色带 + 炽冷星白针芯，告别灰铁丝）
//   partId 1 = 3D 斜接黑曜蓝钢立体浮雕法阵 / 镰刃断弧（极暗深黑曜实体底 + 双层鲜明青/紫/洋红发光锋与彗星）
//   partId 2 = 3D 弯曲玻璃锯齿月牙刀弧（极夜漆黑空间伤口 + 针尖碎星 + 炽烈剃刀单锋与洋红碎裂内缘）
//   partId 3 = 3D 斩绝线（auxA=1 纯漆黑深渊主裂口 + 双唇电光火焰，去掉中间斑马白条；auxA=0 极锐针尖斩丝）
//   partId 4 = 电影级超锐内凹 4 芒针尖闪星（修长星芒 + 冷青/靛紫/洋红分光晕）
//   partId 5 = 目标原位立式虚空残缝（极暗星渊视差裂口 + 炽烈合缝双唇）
//   partId 6 = 法阵脚下深渊星影压底盘（在亮绿草地上立刻衬出极高反差夜空舞台，0 硬边）
// =================================================================================================
uniform sampler2D Sampler1; // R32F 场景深度
uniform sampler3D Noise3D;  // GL_TEXTURE12

uniform mat4 InvProj;
uniform vec2 OutSize;
uniform float AbTime;

in vec4 vColor;     // r=phase, g=overload/pulse, b=blueprintMix, a=alpha
in vec2 vUv;
in vec3 vWorldRel;
in vec3 vWorldNorm;
in float vViewDist;
in float vSeed;
in float vExtra;    // sweepHead / revealHead / openFactor
in float vAuxA;     // tierTint / litWeight / isMajor
in float vAuxB;     // sweepTail / tickMode / ribbonEdgeTint
flat in int vPartId;

out vec4 outColor;

vec3 tierColor(float t, vec3 cSilver, vec3 cCyan, vec3 cIndigo, vec3 cMag) {
    // 浓郁高饱和深宝蓝冰青 × 电光靛紫 × 炽烈洋红（剔除发淡银灰，0% 暖金）
    vec3 cRoyalIce = mix(vec3(0.025, 0.14, 0.58), cCyan, 0.78);
    if (t < 0.30) {
        return mix(cRoyalIce, cCyan, t / 0.30);
    }
    if (t < 0.62) {
        return mix(cCyan, cIndigo, (t - 0.30) / 0.32);
    }
    return mix(cIndigo, cMag, (t - 0.62) / 0.38);
}

void main() {
    float dU = max(fwidth(vUv.x), 0.002);
    float dV = max(fwidth(vUv.y), 0.002);
    vec2 screenUv = gl_FragCoord.xy / max(OutSize, vec2(1.0));
    float rawDepth = textureLod(Sampler1, screenUv, 0.0).r;

    vec3 pA = vec3(vUv.x * 2.5 - AbTime * 0.95 + vSeed * 3.7, vUv.y * 1.9, AbTime * 0.16 + vSeed * 1.9);
    vec4 sA = textureLod(Noise3D, pA, 0.0);
    vec3 pB = vec3(vUv.x * 5.6 - AbTime * 1.85 + sA.a * 0.32, vUv.y * 4.0 - sA.r * 0.24, sA.b * 0.48 + 0.23);
    vec4 sB = textureLod(Noise3D, pB, 0.0);

    float alphaIn = clamp(vColor.a, 0.0, 1.0);
    if (alphaIn <= 0.004) {
        discard;
    }
    float sceneDist = stSceneDistance(rawDepth, screenUv, InvProj);
    if (rawDepth < 0.9999 && vViewDist > sceneDist + 0.09) {
        discard;
    }

    float phase = clamp(vColor.r, 0.0, 1.0);
    float overload = clamp(vColor.g, 0.0, 1.0);
    float bp = clamp(vColor.b, 0.0, 1.0);

    vec3 cAbyss = abPhaseAbyss(phase);
    vec3 cRoyal = abPhaseRoyalBlue(phase);
    vec3 cIndigo = abPhaseElectricIndigo(phase);
    vec3 cCyan = abPhaseCyan(phase);
    vec3 cSilver = abPhaseSilver(phase);
    vec3 cMag = abPhaseMagenta(phase);
    vec3 cWhite = abPhaseIceWhite(phase);

    vec3 col = vec3(0.0);
    float outAlpha = 0.0;

    if (vPartId == 0) {
        // Part 0: 重墨斩风彗星尾迹 —— 厚重漆黑深渊墨芯（赋予白昼/黄昏下沉甸甸的金属重量感！）× 浓郁饱和青/紫/洋红双锋 × 锐利彗头
        float u = clamp(vUv.x, 0.0, 1.0); // 0=头, 1=尾
        float distC = abs(vUv.y - 0.5) * 2.0;
        float flow = stSafePow(0.5 + 0.5 * sin(u * 13.0 - AbTime * 12.5 + vSeed * 19.0), 3.0);
        float softEdge = 1.0 - smoothstep(0.86 - dV, 1.02, distC);
        if (softEdge <= 0.005) {
            discard;
        }
        // 单次清晰衰减（已移除 Java 侧重复幂次，前 65% 扎实浓郁、尾端干净收束）
        float tailEnv = stSafePow(1.0 - u, 1.18);
        float aaW = max(0.14, dV * 1.25);
        float inkCore = (1.0 - smoothstep(0.28, 0.58 + aaW, distC)) * (1.0 - smoothstep(0.52, 0.92, u));
        float tailMerge = smoothstep(0.50, 0.92, u);
        float dualEdge = exp(-pow((distC - 0.62) / max(0.18, aaW * 1.15), 2.0));
        float singleTail = exp(-pow(distC / max(0.26, aaW * 1.35), 2.0));
        float colorRim = mix(dualEdge, singleTail, tailMerge);
        float headHot = 1.0 - smoothstep(0.0, 0.28, u);
        float centerNeedle = exp(-pow(distC / max(0.09, aaW * 0.72), 2.0)) * (headHot * 0.92 + 0.22 * flow);
        vec3 tCol = tierColor(vAuxA, cSilver, cCyan, cIndigo, cMag);
        vec3 tShift = tierColor(fract(vAuxA + 0.18), cSilver, cCyan, cIndigo, cMag);
        vec3 bandCol = mix(tCol, tShift, u * 0.45);

        vec3 body = vec3(0.0012, 0.0024, 0.014) * inkCore
            + cIndigo * (inkCore * 0.24 * (0.4 + 0.6 * flow))
            + bandCol * (colorRim * (1.18 + 0.42 * headHot + 0.42 * overload))
            + mix(bandCol, cWhite, 0.62) * (centerNeedle * (0.85 + 0.55 * headHot));
        body = mix(body, vec3(0.008) * inkCore + vec3(0.965, 0.982, 1.0) * stSaturate(colorRim * 0.92 + centerNeedle), bp);
        col = body;
        outAlpha = clamp(max(inkCore * 0.94, max(colorRim * 0.95, centerNeedle)) * tailEnv * softEdge * alphaIn, 0.0, 0.97);
    } else if (vPartId == 1) {
        // Part 1: 3D 斜接黑曜蓝钢立体浮雕法阵 / 镰刃收尖星轨断弧（极暗黑曜实体底 + 鲜明双层宝石锋）
        float u = clamp(vUv.x, 0.0, 1.0);
        float v = clamp(vUv.y, 0.0, 1.0);
        float litW = max(clamp(vAuxA, 0.0, 1.0), 0.48);
        float tickMode = clamp(vAuxB, 0.0, 1.0);

        float safeDv = min(dV, 0.095);
        float outerRim = exp(-pow(v / max(0.11, safeDv * 1.15), 2.0));
        float innerRim = exp(-pow((1.0 - v) / max(0.11, safeDv * 1.15), 2.0));
        float spine = exp(-pow((v - 0.5) / 0.14, 2.0));

        float tickCell = fract(u * 22.0);
        float tick = (1.0 - smoothstep(0.0, 0.12, abs(tickCell - 0.5) * 2.0))
            * smoothstep(0.18, 0.32, v) * (1.0 - smoothstep(0.62, 0.76, v)) * tickMode;

        float cometDist = fract(u - AbTime * (0.34 + 0.65 * overload) - vSeed);
        float comet = exp(-cometDist * 7.5);

        // 按 seed 赋予青 / 靛紫 / 洋红三阶宝石点缀，告别单调灰铁片
        vec3 primaryEdge = (vSeed < 0.38) ? cCyan : ((vSeed < 0.76) ? mix(cIndigo, cMag, 0.42) : mix(cCyan, cIndigo, 0.48));
        vec3 secondaryEdge = mix(cIndigo, cMag, 0.55 + 0.35 * overload);

        vec3 body = cAbyss * 0.38
            + cRoyal * (0.12 + spine * 0.28)
            + cIndigo * (spine * 0.32 + (sA.r - 0.4) * 0.12)
            + primaryEdge * (outerRim * (0.72 + 0.68 * litW) + spine * 0.22 * overload)
            + secondaryEdge * (innerRim * (0.58 + 0.52 * litW))
            + mix(cCyan, cWhite, 0.65) * (tick * 0.78)
            + cWhite * ((outerRim * 0.42 + comet * (outerRim + spine * 0.45)) * (0.75 + 0.55 * overload));

        if (bp > 0.004) {
            float cad = stSaturate(outerRim * 0.96 + innerRim * 0.75 + tick * 0.80 + spine * 0.35);
            body = mix(body, abConvertToBlueprintCad(cad, 0.15, 0.0), bp);
        }
        col = body;
        outAlpha = clamp(alphaIn * 0.96, 0.0, 0.98);
    } else if (vPartId == 2) {
        // Part 2: 3D 弯曲玻璃锯齿月牙刀弧（极夜漆黑空间伤口 + 针尖碎星 + 炽烈剃刀单锋）
        float u = clamp(vUv.x, 0.0, 1.0);
        float v = clamp(vUv.y, 0.0, 1.0);
        float sweepHead = max(0.04, vExtra);
        float sweepTail = clamp(vAuxB, 0.0, 0.98);
        float headCut = 1.0 - smoothstep(sweepHead - 0.09, sweepHead + 0.015 + dU, u);
        float tailCut = smoothstep(sweepTail - 0.015 - dU, sweepTail + 0.22, u);
        float tipTaper = (1.0 - smoothstep(0.84, 1.0, u)) * smoothstep(0.0, 0.18, u);
        float arcEnv = headCut * tailCut * tipTaper;

        float shardNoise = sA.r * 0.62 + sB.r * 0.38;
        float ridge = 1.0 - abs((sA.g * 0.68 + sB.g * 0.32) * 2.0 - 1.0);
        float crackLine = stSafePow(stSaturate(ridge), 6.5);
        float microShard = smoothstep(0.72, 0.92, sB.b);

        float endNarrow = (1.0 - tipTaper) * 0.44;
        float innerThresh = 0.14 + endNarrow + shardNoise * 0.32 + (1.0 - alphaIn) * 0.22;
        float jaggedInner = smoothstep(innerThresh, innerThresh + 0.10 + dV, v);
        float outerCut = 1.0 - smoothstep(0.96 - dV, 0.995, v);
        float shapeMask = arcEnv * jaggedInner * outerCut;
        if (shapeMask <= 0.005) {
            discard;
        }

        float coreBand = smoothstep(innerThresh + 0.06, 0.72, v) * (1.0 - smoothstep(0.88, 0.96, v));
        vec2 starGrid = vec2(u * 84.0, v * 26.0);
        vec2 starLocal = fract(starGrid) - 0.5;
        float starHash = stHash12(floor(starGrid));
        float starPin = smoothstep(0.935, 0.990, starHash) * exp(-dot(starLocal, starLocal) * 42.0) * coreBand;

        float razorEdge = exp(-pow((v - 0.93) / max(0.022, dV * 1.15), 2.0));
        float razorSheath = exp(-pow((v - 0.89) / max(0.055, dV * 1.8), 2.0));
        float innerRim = exp(-pow((v - (innerThresh + 0.04)) / max(0.028, dV * 1.2), 2.0));
        vec3 accent = tierColor(vAuxA, cSilver, cCyan, cIndigo, cMag);

        vec3 voidInterior = vec3(0.0003, 0.0008, 0.0045)
            + cRoyal * (microShard * 0.28)
            + cIndigo * (crackLine * 0.68)
            + mix(cCyan, cWhite, 0.65) * (starPin * 1.25)
            + accent * (razorSheath * 0.85)
            + mix(accent, cWhite, 0.68) * (razorEdge * 1.25)
            + mix(cIndigo, cMag, 0.58) * (innerRim * 0.78)
            + cMag * (crackLine * innerRim * (0.65 + 0.75 * overload));

        col = mix(voidInterior, vec3(0.965, 0.982, 1.0) * (razorEdge * 0.98 + innerRim * 0.75), bp);
        outAlpha = clamp(shapeMask * (0.88 + 0.12 * coreBand) * alphaIn, 0.0, 0.98);
    } else if (vPartId == 3) {
        // Part 3: 3D 斩绝线 —— 主裂口为纯漆黑深渊伤口 + 双唇电光焚烧（彻底告别三条灰白斑马管！）
        float u = clamp(vUv.x, 0.0, 1.0);
        float reveal = max(0.02, vExtra);
        float headCut = 1.0 - smoothstep(reveal - 0.04, reveal + 0.02 + dU, u);
        float lenEnv = sin(u * 3.14159265) * headCut;
        float distC = abs(vUv.y - 0.5) * 2.0;
        float widthScale = max(0.08, stSafePow(lenEnv, 0.68));
        float normDist = distC / widthScale;
        float aaN = max(2.0 * dV * 0.90 / widthScale, 0.11);
        if (normDist > 1.08 + aaN * 0.5 || lenEnv <= 0.004) {
            discard;
        }

        float isMajor = clamp(vAuxA, 0.0, 1.0);
        vec3 tCol = tierColor(vAuxB, cSilver, cCyan, cIndigo, cMag);
        float jagged = (sB.r - 0.5) * 0.18 * isMajor;
        float nd = abs(normDist + jagged);
        float coverage = clamp(widthScale / max(widthScale, 2.0 * dV * 0.85), 0.22, 1.0) * smoothstep(0.0, 0.12, lenEnv);

        if (isMajor > 0.5) {
            float darkTrench = 1.0 - smoothstep(0.52, 0.74 + aaN, nd);
            float lipDist = abs(nd - 0.74);
            float lipCore = exp(-pow(lipDist / max(0.09, aaN * 0.95), 2.0));
            float lipSheath = exp(-pow(lipDist / max(0.24, aaN * 1.65), 2.0));
            vec2 sg = vec2(u * 90.0, vUv.y * 12.0);
            float sp = smoothstep(0.955, 0.995, stHash12(floor(sg))) * exp(-dot(fract(sg) - 0.5, fract(sg) - 0.5) * 44.0) * darkTrench;
            vec3 body = vec3(0.0003, 0.0007, 0.0038) * darkTrench
                + cIndigo * (darkTrench * sA.g * 0.18)
                + cWhite * (sp * 1.25)
                + tCol * (lipSheath * 0.92 + lipCore * 0.75)
                + mix(tCol, cWhite, 0.72) * (lipCore * 1.05)
                + cMag * (lipCore * 0.32 * overload);
            col = mix(body, vec3(0.965, 0.982, 1.0) * stSaturate(lipCore * 0.98 + lipSheath * 0.35), bp);
            outAlpha = clamp(max(darkTrench * 0.96, max(lipCore * 0.96, lipSheath * 0.72)) * coverage * alphaIn, 0.0, 0.98);
        } else {
            float sheath = exp(-pow(normDist / max(0.52, aaN * 1.65), 2.0));
            float needle = exp(-pow(normDist / max(0.12, aaN * 0.85), 2.0));
            vec3 body = tCol * (sheath * 0.92) + mix(tCol, cWhite, 0.52) * (needle * 0.85);
            col = mix(body, vec3(0.965, 0.982, 1.0) * stSaturate(sheath * 0.45 + needle * 0.95), bp);
            outAlpha = clamp(max(sheath * 0.72, needle) * coverage * alphaIn, 0.0, 0.92);
        }
    } else if (vPartId == 4) {
        // Part 4: 电影级超锐内凹 4 芒针尖闪星（修长尖刺 + 宝石色分光晕，0 矩形硬边）
        vec2 p = vUv;
        float r = length(p);
        float edgeMask = (1.0 - smoothstep(0.60, 0.99, abs(p.x))) * (1.0 - smoothstep(0.60, 0.99, abs(p.y)));
        float hRay = exp(-abs(p.y) / (0.014 + 0.018 * abs(p.x))) * exp(-abs(p.x) * 2.5);
        float vRay = exp(-abs(p.x) / (0.011 + 0.014 * abs(p.y))) * exp(-abs(p.y) * 3.8);
        float diag1 = exp(-abs(p.x - p.y) * 38.0) * exp(-r * 7.2) * 0.52;
        float diag2 = exp(-abs(p.x + p.y) * 38.0) * exp(-r * 7.2) * 0.52;
        float diamondCore = exp(-(abs(p.x) * 1.05 + abs(p.y) * 1.35) * 10.5);
        float corona = exp(-r * r * 14.0) * 0.42;
        float star = clamp((diamondCore + hRay * 1.25 + vRay * 0.92 + diag1 + diag2 + corona) * edgeMask, 0.0, 1.0);
        if (star <= 0.006) {
            discard;
        }
        vec3 tCol = tierColor(vAuxA, cSilver, cCyan, cIndigo, cMag);
        col = cWhite * clamp(diamondCore * 1.15 + hRay * 0.65 + vRay * 0.42, 0.0, 1.2)
            + tCol * clamp(hRay * 0.78 + vRay * 0.72 + (diag1 + diag2) * 0.95 + corona * 1.15, 0.0, 1.2);
        col = mix(col, vec3(0.97, 0.99, 1.0) * star, bp);
        outAlpha = star * alphaIn;
    } else if (vPartId == 5) {
        // Part 5: 目标原位立式虚空残缝（98% 纯漆黑极夜伤口 + 极细饱和青/紫/洋红合缝唇，告别苍白空心冰柱！）
        float u = clamp(vUv.x, 0.0, 1.0);
        float openF = clamp(vExtra, 0.0, 1.0);
        float lenEnv = stSafePow(sin(u * 3.14159265), 0.74);
        float kink = (sA.r - 0.5) * 0.16 + (sB.r - 0.5) * 0.06;
        float distC = abs((vUv.y - 0.5) * 2.0 + kink);
        float slitHalf = max(0.025, lenEnv * openF * 0.58);
        float inside = 1.0 - smoothstep(slitHalf * 0.72, slitHalf + dV, distC);
        float lip = exp(-pow(abs(distC - slitHalf) / max(0.024, dV * 1.1), 2.0)) * lenEnv;
        if (max(inside, lip) <= 0.006) {
            discard;
        }
        vec2 sg = vec2(u * 48.0, vUv.y * 10.0);
        float sp = smoothstep(0.962, 0.996, stHash12(floor(sg))) * exp(-dot(fract(sg) - 0.5, fract(sg) - 0.5) * 44.0) * inside;
        vec3 rimCol = mix(cIndigo, cCyan, 0.58);
        col = vec3(0.00015, 0.00035, 0.0022) * inside
            + cIndigo * (inside * sA.g * 0.12)
            + cWhite * (sp * 0.95)
            + rimCol * (lip * 0.92)
            + cMag * (lip * 0.35);
        col = mix(col, vec3(0.005) * inside + vec3(0.965, 0.982, 1.0) * lip, bp);
        outAlpha = clamp(max(inside * 0.97, lip * 0.90) * alphaIn, 0.0, 0.98);
    } else {
        // Part 6: 法阵脚下深渊星影压底盘（将亮绿草地瞬间压暗为冷靛夜空舞台，衬托 3D 发光法阵与刃群！）
        vec2 p = vUv * 2.0 - 1.0;
        float r = length(p);
        if (r >= 1.0) {
            discard;
        }
        float softPool = stSafePow(1.0 - smoothstep(0.18, 0.98, r), 1.35);
        float ang = atan(p.y, p.x);
        float swirl = 0.5 + 0.5 * sin(ang * 3.0 - r * 7.0 + AbTime * 1.8 + vSeed * 12.0);
        float ring = exp(-pow((r - 0.72) / 0.045, 2.0));
        float innerGlow = exp(-r * r * 5.5) * (0.28 + 0.45 * overload);
        vec2 sg = p * 22.0 + vec2(AbTime * 0.12, -AbTime * 0.08);
        float star = smoothstep(0.968, 0.996, stHash12(floor(sg))) * exp(-dot(fract(sg) - 0.5, fract(sg) - 0.5) * 46.0) * softPool;
        vec3 poolCol = cAbyss * 0.35
            + cRoyal * (softPool * 0.12 * swirl)
            + cIndigo * (innerGlow * 0.45 + ring * 0.32)
            + cCyan * (ring * 0.25 + star * 0.95)
            + cMag * (innerGlow * overload * 0.38);
        poolCol = mix(poolCol, vec3(0.01) + vec3(0.85) * (ring * 0.45), bp);
        col = poolCol;
        outAlpha = clamp((softPool * (0.64 + 0.18 * overload) + ring * 0.25) * alphaIn, 0.0, 0.86);
    }

    col = stSanitize(col) * outAlpha;
    outColor = vec4(col, clamp(outAlpha, 0.0, 1.0));
}
