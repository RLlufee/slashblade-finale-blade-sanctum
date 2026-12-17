#version 150
#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:ab_spatial_refraction.glsl>

// =================================================================================================
// 湮灭之刃 3.0 SE 4「归墟回响」空间玻璃崩裂反斩刀弧 × 超锐内凹 4 芒星（HDR Emit Pass · T4.1c 精铸版）
// =================================================================================================
uniform sampler2D Sampler1; // SceneDepthTex (R32F)
uniform sampler3D Noise3D;  // GL_TEXTURE12
uniform mat4 InvProj;
uniform vec2 OutSize;
uniform float AbTime;

in vec4 vColor;
in vec2 vUv;
in float vViewDist;
in vec3 vMeta;
flat in int vPartId;
flat in float vExtraPhase;

out vec4 outColor;

void main() {
    vec2 screenUv = gl_FragCoord.xy / max(OutSize, vec2(1.0));
    float rawDepth = textureLod(Sampler1, screenUv, 0.0).r;
    float dU = max(fwidth(vUv.x), 0.002);
    float dV = max(fwidth(vUv.y), 0.002);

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
    float energy = vMeta.y;
    float sweepHead = max(0.04, vExtraPhase);
    float sweepTail = clamp(vMeta.z, 0.0, 0.98);

    vec3 cIndigo = abPhaseElectricIndigo(phase);
    vec3 cCyan = abPhaseCyan(phase);
    vec3 cWhite = abPhaseIceWhite(phase);
    vec3 cMag = abPhaseMagenta(phase);

    vec3 emitCol = vec3(0.0);

    if (vPartId == 5) {
        float u = clamp(vUv.x, 0.0, 1.0);
        float v = clamp(vUv.y, 0.0, 1.0);
        float headCut = 1.0 - smoothstep(sweepHead - 0.09, sweepHead + 0.015 + dU, u);
        float tailCut = smoothstep(sweepTail - 0.015 - dU, sweepTail + 0.22, u);
        float tipTaper = (1.0 - smoothstep(0.84, 1.0, u)) * smoothstep(0.0, 0.20, u);
        float arcEnv = headCut * tailCut * tipTaper;

        float shardNoise = sA.r * 0.62 + sB.r * 0.38;
        float ridge = 1.0 - abs((sA.g * 0.56 + sB.g * 0.44) * 2.0 - 1.0);
        float crackLine = pow(clamp(ridge, 0.0, 1.0), 8.5);
        float endNarrow = (1.0 - tipTaper) * 0.46;
        float innerThresh = 0.14 + endNarrow + shardNoise * 0.32 + (1.0 - alphaIn) * 0.24;
        float jaggedInner = smoothstep(innerThresh, innerThresh + 0.11 + dV, v);
        float outerCut = 1.0 - smoothstep(0.955 - dV, 0.995, v);
        float shapeMask = arcEnv * jaggedInner * outerCut;

        // 严格只点亮 1.5px 恒星白主刀锋 + 极细玻璃碎裂脊脉 + 锯齿内断壁微光（内部 75% 保持极暗）
        float razorWhite = exp(-pow((v - 0.930) / max(0.013, dV), 2.0));
        float razorCyan = exp(-pow((v - 0.905) / max(0.032, dV * 1.4), 2.0));
        float innerEdge = exp(-pow((v - (innerThresh + 0.04)) / max(0.020, dV), 2.0));
        float tipFlash = smoothstep(0.65, 0.94, u);

        emitCol = (cWhite * (razorWhite * (3.1 + 1.2 * tipFlash))
                 + cCyan * (razorCyan * 1.55 + innerEdge * 0.72 + crackLine * 0.85)
                 + cIndigo * (crackLine * 1.25 + innerEdge * 0.42)
                 + cMag * (crackLine * innerEdge * (0.45 + 0.85 * linkage)))
                * shapeMask * (0.65 + 0.80 * energy);
        emitCol = mix(emitCol, vec3(0.965, 0.985, 1.0) * (razorWhite * 2.6 + innerEdge * 0.95) * shapeMask, bp);
    } else if (vPartId == 6) {
        float u = clamp(vUv.x, 0.0, 1.0);
        float headCut = 1.0 - smoothstep(sweepHead - 0.05, sweepHead + 0.02 + dU, u);
        float lenEnv = sin(u * 3.14159265) * headCut;
        float distC = abs(vUv.y - 0.5) * 2.0;
        float widthScale = max(0.12, pow(lenEnv, 0.75));
        float normDist = distC / widthScale;
        float needleWhite = exp(-pow(normDist / 0.11, 2.0)) * step(normDist, 1.05);
        float needleCyan = exp(-pow(normDist / 0.28, 2.0)) * step(normDist, 1.05);
        emitCol = (cWhite * (needleWhite * 3.4) + cCyan * (needleCyan * 1.4) + cMag * (needleCyan * linkage * 0.55))
                * lenEnv * (0.65 + 0.85 * energy);
        emitCol = mix(emitCol, vec3(0.97, 0.99, 1.0) * (needleWhite * 2.6 * lenEnv), bp);
    } else {
        vec2 p = vUv;
        float r = length(p);
        float edgeMask = (1.0 - smoothstep(0.65, 0.99, abs(p.x))) * (1.0 - smoothstep(0.65, 0.99, abs(p.y)));
        float hRay = exp(-abs(p.y) / (0.009 + 0.012 * abs(p.x))) * exp(-abs(p.x) * 3.4);
        float vRay = exp(-abs(p.x) / (0.008 + 0.010 * abs(p.y))) * exp(-abs(p.y) * 5.0);
        float diamondCore = exp(-(abs(p.x) * 1.2 + abs(p.y) * 1.6) * 16.0);
        emitCol = (cWhite * (diamondCore * 3.8 + hRay * 2.2)
                 + cCyan * (hRay * 1.6 + vRay * 1.3)
                 + cIndigo * (vRay * 0.75))
                * edgeMask * (0.70 + 0.80 * energy);
        emitCol = mix(emitCol, vec3(0.98, 0.99, 1.0) * (diamondCore * 3.0 + hRay * 2.0) * edgeMask, bp);
    }

    emitCol = stSanitize(emitCol) * alphaIn;
    outColor = vec4(emitCol, 0.0);
}
