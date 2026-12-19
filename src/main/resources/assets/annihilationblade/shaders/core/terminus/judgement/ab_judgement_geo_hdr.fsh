#version 150
#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:ab_spatial_refraction.glsl>

// =================================================================================================
// 湮灭之刃 3.0 SE 5「幻影审判·千刃星流」通用 3D 几何（HDR 自发光 Pass · Step T4.2b）
// 对标 st_bloom_down (threshold=0.92, knee=0.52) + Karis 平均，精准注入高饱和 1.8~6.5 真 Bloom 能量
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
in float vExtra;
in float vAuxA;
in float vAuxB;
flat in int vPartId;

out vec4 outColor;

vec3 tierColor(float t, vec3 cSilver, vec3 cCyan, vec3 cIndigo, vec3 cMag) {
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
    if (rawDepth < 0.9999 && vViewDist > sceneDist + 0.11) {
        discard;
    }

    float phase = clamp(vColor.r, 0.0, 1.0);
    float overload = clamp(vColor.g, 0.0, 1.0);
    float bp = clamp(vColor.b, 0.0, 1.0);

    vec3 cIndigo = abPhaseElectricIndigo(phase);
    vec3 cCyan = abPhaseCyan(phase);
    vec3 cSilver = abPhaseSilver(phase);
    vec3 cMag = abPhaseMagenta(phase);
    vec3 cWhite = abPhaseIceWhite(phase);

    vec3 emit = vec3(0.0);

    if (vPartId == 0) {
        // 重墨斩风彗星尾迹 HDR：黑墨暗芯保持 0 Bloom，双侧高饱和青/紫/洋红锋刃在前 65% 稳过 Bloom 阈值（单次清晰衰减！）
        float u = clamp(vUv.x, 0.0, 1.0);
        float hdrEnv = stSafePow(1.0 - u, 1.32);
        float distC = abs(vUv.y - 0.5) * 2.0;
        float aaW = max(0.14, dV * 1.25);
        float tailMerge = smoothstep(0.50, 0.92, u);
        float dualEdge = exp(-pow((distC - 0.62) / max(0.20, aaW * 1.25), 2.0));
        float singleTail = exp(-pow(distC / max(0.26, aaW * 1.4), 2.0));
        float colorRim = mix(dualEdge, singleTail, tailMerge);
        float flow = stSafePow(0.5 + 0.5 * sin(u * 13.0 - AbTime * 12.5 + vSeed * 19.0), 3.0);
        float headHot = 1.0 - smoothstep(0.0, 0.28, u);
        float centerNeedle = exp(-pow(distC / max(0.09, aaW * 0.75), 2.0)) * (headHot * 0.95 + 0.25 * flow);
        vec3 tCol = tierColor(vAuxA, cSilver, cCyan, cIndigo, cMag);
        vec3 tShift = tierColor(fract(vAuxA + 0.18), cSilver, cCyan, cIndigo, cMag);
        vec3 bandCol = mix(tCol, tShift, u * 0.45);
        emit = (bandCol * (colorRim * (2.65 + 1.15 * headHot + 0.95 * overload))
            + mix(bandCol, cWhite, 0.48) * (centerNeedle * (1.85 + 1.95 * headHot + 0.75 * flow))) * hdrEnv;
    } else if (vPartId == 1) {
        // 3D 浮雕法阵/断弧：黑曜本体 0 Bloom，内外双锋与巡游彗星稳冲 1.9~4.8 宝石真泛光
        float u = clamp(vUv.x, 0.0, 1.0);
        float v = clamp(vUv.y, 0.0, 1.0);
        float litW = max(clamp(vAuxA, 0.0, 1.0), 0.52);
        float safeDv = min(dV, 0.095);
        float outerRim = exp(-pow(v / max(0.11, safeDv * 1.15), 2.0));
        float innerRim = exp(-pow((1.0 - v) / max(0.11, safeDv * 1.15), 2.0));
        float spine = exp(-pow((v - 0.5) / 0.14, 2.0));
        float cometDist = fract(u - AbTime * (0.34 + 0.65 * overload) - vSeed);
        float comet = exp(-cometDist * 7.5);
        vec3 primaryEdge = (vSeed < 0.38) ? cCyan : ((vSeed < 0.76) ? mix(cIndigo, cMag, 0.42) : mix(cCyan, cIndigo, 0.48));
        vec3 secondaryEdge = mix(cIndigo, cMag, 0.55 + 0.35 * overload);
        emit = primaryEdge * (outerRim * litW * (2.35 + 1.65 * overload) + spine * 0.85 * overload)
            + secondaryEdge * (innerRim * litW * (1.65 + 1.25 * overload))
            + cWhite * (comet * (outerRim + spine * 0.5) * (3.25 + 2.05 * overload));
    } else if (vPartId == 2) {
        // 3D 弯曲玻璃锯齿月牙刀弧：极暗伤口内部 0 Bloom，外锋 4.0~6.2 + 内锯齿裂缘 2.0~3.4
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
        float endNarrow = (1.0 - tipTaper) * 0.44;
        float innerThresh = 0.14 + endNarrow + shardNoise * 0.32 + (1.0 - alphaIn) * 0.22;
        float jaggedInner = smoothstep(innerThresh, innerThresh + 0.10 + dV, v);
        float outerCut = 1.0 - smoothstep(0.96 - dV, 0.995, v);
        float shapeMask = arcEnv * jaggedInner * outerCut;

        float razorEdge = exp(-pow((v - 0.93) / max(0.022, dV * 1.15), 2.0));
        float razorSheath = exp(-pow((v - 0.89) / max(0.062, dV * 1.9), 2.0));
        float innerRim = exp(-pow((v - (innerThresh + 0.04)) / max(0.028, dV * 1.2), 2.0));
        vec3 accent = tierColor(vAuxA, cSilver, cCyan, cIndigo, cMag);
        emit = (accent * (razorSheath * 2.65)
            + mix(accent, cWhite, 0.65) * (razorEdge * (4.15 + 1.65 * overload))
            + mix(cIndigo, cMag, 0.55) * (innerRim * 2.15)
            + cIndigo * (crackLine * 1.95)
            + cMag * (crackLine * innerRim * (1.85 + 1.65 * overload))) * shapeMask;
    } else if (vPartId == 3) {
        // 3D 斩绝线：主裂口中心 0 Bloom，双唇 3.2~5.4 焚烧；细针斩丝星白芯 4.0~5.8 + 宝石色鞘 2.0~3.2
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
            float lipDist = abs(nd - 0.74);
            float lipCore = exp(-pow(lipDist / max(0.08, aaN * 0.85), 2.0));
            float lipSheath = exp(-pow(lipDist / max(0.22, aaN * 1.5), 2.0));
            emit = (tCol * (lipSheath * 1.65 + lipCore * 1.45)
                + cWhite * (lipCore * 1.35)
                + cMag * (lipCore * 0.85)) * coverage;
        } else {
            float sheath = exp(-pow(normDist / max(0.50, aaN * 1.6), 2.0));
            float needle = exp(-pow(normDist / max(0.11, aaN * 0.85), 2.0));
            emit = (tCol * (sheath * 1.65) + mix(tCol, cWhite, 0.52) * (needle * 1.55)) * coverage;
        }
    } else if (vPartId == 4) {
        // 超锐内凹 4 芒针尖闪星：4.2~6.8 璀璨星芒 + 宝石分光晕
        vec2 p = vUv;
        float r = length(p);
        float edgeMask = (1.0 - smoothstep(0.60, 0.99, abs(p.x))) * (1.0 - smoothstep(0.60, 0.99, abs(p.y)));
        float hRay = exp(-abs(p.y) / (0.013 + 0.017 * abs(p.x))) * exp(-abs(p.x) * 2.6);
        float vRay = exp(-abs(p.x) / (0.010 + 0.013 * abs(p.y))) * exp(-abs(p.y) * 3.9);
        float diamondCore = exp(-(abs(p.x) * 1.05 + abs(p.y) * 1.35) * 11.0);
        float corona = exp(-r * r * 12.0) * 0.55;
        vec3 tCol = tierColor(vAuxA, cSilver, cCyan, cIndigo, cMag);
        emit = (cWhite * (diamondCore * 3.15 + hRay * 1.75 + vRay * 1.25)
            + tCol * (hRay * 2.35 + vRay * 1.95 + corona * 1.85)
            + cMag * (diamondCore * 0.95 * overload)) * edgeMask;
    } else if (vPartId == 5) {
        // 立式虚空残缝：炽烈冷青/洋红双唇
        float u = clamp(vUv.x, 0.0, 1.0);
        float openF = clamp(vExtra, 0.0, 1.0);
        float lenEnv = stSafePow(sin(u * 3.14159265), 0.74);
        float kink = (sA.r - 0.5) * 0.18 + (sB.r - 0.5) * 0.07;
        float distC = abs((vUv.y - 0.5) * 2.0 + kink);
        float slitHalf = max(0.03, lenEnv * openF * 0.62);
        float lip = exp(-pow(abs(distC - slitHalf) / max(0.024, dV * 1.1), 2.0)) * lenEnv;
        emit = mix(cIndigo, cCyan, 0.58) * (lip * 1.85)
            + cWhite * (lip * lip * 0.55)
            + cMag * (lip * 0.78);
    } else {
        // Part 6: 法阵脚下深渊星影压底盘：仅极细外环与收弦中心释放克制电光靛紫微晕
        vec2 p = vUv * 2.0 - 1.0;
        float r = length(p);
        float ring = exp(-pow((r - 0.72) / 0.042, 2.0)) * step(r, 1.0);
        float core = exp(-r * r * 6.0) * overload;
        emit = mix(cIndigo, cCyan, 0.45) * (ring * (0.95 + 1.15 * overload))
            + mix(cIndigo, cMag, 0.55) * (core * 1.45);
    }

    if (bp > 0.004) {
        float mono = stLuma(emit);
        emit = mix(emit, vec3(0.965, 0.982, 1.0) * min(mono * 0.92, 3.2), bp);
    }

    vec3 outHdr = min(max(stSanitize(emit * alphaIn), vec3(0.0)), vec3(9.5));
    outColor = vec4(outHdr, 0.0);
}
