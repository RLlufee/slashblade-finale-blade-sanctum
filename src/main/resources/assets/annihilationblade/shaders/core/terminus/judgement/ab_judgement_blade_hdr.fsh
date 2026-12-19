#version 150
#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:ab_spatial_refraction.glsl>

// =================================================================================================
// 湮灭之刃 3.0 SE 5「幻影审判·千刃星流」三阶真 3D 棱晶刃体（HDR 自发光 Pass · Step T4.2b）
// 对标 st_bloom_down (threshold=0.92, knee=0.52) 与 ab_mirror_halo_hdr 四阶能量：
//   - 背脊暗面保持 0.0~0.5 不进泛光，仅锐利镐棱与裂脉稳过 1.4~2.2；
//   - 三阶切锋与刃尖稳冲 2.8~5.6 高饱和电冰青/电光靛紫/裂界洋红真 Bloom（移除拖死泛光的软膝盖）。
// =================================================================================================
uniform sampler2D Sampler1; // R32F 场景深度
uniform sampler3D Noise3D;  // GL_TEXTURE12

uniform mat4 InvProj;
uniform vec2 OutSize;
uniform float AbTime;

in vec4 vColor;     // r=phase, g=overload, b=blueprintMix, a=alpha
in vec2 vUv;
in vec3 vWorldRel;
in vec3 vWorldNorm;
in float vViewDist;
in float vSeed;
in float vExtra;    // dissolve
in float vAuxA;     // speedGlow
in float vAuxB;     // splitFlash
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
    if (rawDepth < 0.9999 && vViewDist > sceneDist + 0.12) {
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
    float speedGlow = 0.95 + clamp(vAuxA, 0.0, 1.0) * 0.85 + overload * 0.75;
    float splitFlash = clamp(vAuxB, 0.0, 1.0);

    vec3 N = normalize(vWorldNorm + vec3(0.0, 1.0e-6, 0.0));
    vec3 V = normalize(-vWorldRel + vec3(0.0, 0.0, 1.0e-6));
    float fresnel = stSafePow(1.0 - abs(dot(N, V)), 2.5);

    vec3 cIndigo = abPhaseElectricIndigo(phase);
    vec3 cCyan = abPhaseCyan(phase);
    vec3 cSilver = abPhaseSilver(phase);
    vec3 cMag = abPhaseMagenta(phase);
    vec3 cWhite = abPhaseIceWhite(phase);

    float ridge = 1.0 - abs((sA.g * 0.72 + sB.g * 0.28) * 2.0 - 1.0);
    float riftCrack = stSafePow(stSaturate(ridge), 6.8);
    float tipBoost = smoothstep(0.60, 1.0, vUv.x);
    float pulse = stSafePow(0.5 + 0.5 * sin(vUv.x * 8.5 - AbTime * 7.5 + vSeed * 12.5), 3.5);
    float edgeSheath = stSafePow(stSaturate((vUv.y - 0.56) / 0.44), 2.1);
    float razorEdge = exp(-pow((vUv.y - 0.96) / 0.085, 2.0));
    float shinogiRidge = exp(-pow((vUv.y - 0.54) / 0.052, 2.0));

    vec3 emit = vec3(0.0);
    if (vPartId == 0) {
        emit = cCyan * (shinogiRidge * 1.95 + riftCrack * (1.15 + 1.35 * overload))
            + cIndigo * (riftCrack * 2.15 + fresnel * 1.15)
            + cSilver * (tipBoost * fresnel * 1.45);
    } else if (vPartId == 1) {
        emit = cCyan * (edgeSheath * 2.85 + razorEdge * (2.65 + 1.25 * overload) * speedGlow)
            + cIndigo * (edgeSheath * 0.95)
            + cWhite * (razorEdge * (1.85 + 0.95 * pulse + 1.05 * tipBoost) * speedGlow)
            + cMag * (razorEdge * tipBoost * (0.55 + 2.45 * splitFlash));
    } else if (vPartId == 2) {
        emit = cCyan * (fresnel * 1.25);
    } else if (vPartId == 3) {
        emit = cCyan * (shinogiRidge * 1.85 + riftCrack * 2.05 + fresnel * 1.05)
            + cIndigo * (riftCrack * 1.95);
    } else if (vPartId == 4) {
        emit = cCyan * (edgeSheath * 3.15 + razorEdge * (3.15 + 1.25 * pulse) * speedGlow)
            + cIndigo * (edgeSheath * 0.85)
            + cWhite * (razorEdge * (1.65 + 1.25 * tipBoost) * speedGlow)
            + cMag * (razorEdge * (0.45 + 2.35 * splitFlash));
    } else {
        float tipMag = smoothstep(0.32, 1.0, vUv.x) * (0.85 + 0.95 * splitFlash + 0.55 * overload);
        emit = cIndigo * (1.45 + riftCrack * 2.15 + edgeSheath * 2.45)
            + cCyan * (razorEdge * 1.25 * speedGlow)
            + cMag * (tipMag * (3.15 + 2.45 * razorEdge) + fresnel * 1.65 + razorEdge * 1.45)
            + cWhite * (tipBoost * razorEdge * 1.95);
    }

    emit += mix(cCyan, cMag, 0.35 + 0.55 * splitFlash) * (burnMask * 3.85);

    if (bp > 0.004) {
        float cad = stSaturate(smoothstep(0.16, 0.48, normalCrease) + razorEdge * 0.95 + shinogiRidge * 0.55 + burnMask);
        emit = mix(emit, vec3(0.965, 0.982, 1.0) * (cad * 2.45), bp);
    }

    vec3 outHdr = min(max(stSanitize(emit * alphaIn), vec3(0.0)), vec3(9.5));
    outColor = vec4(outHdr, 0.0);
}
