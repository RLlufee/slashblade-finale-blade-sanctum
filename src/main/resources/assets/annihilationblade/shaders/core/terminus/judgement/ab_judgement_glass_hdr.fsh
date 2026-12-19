#version 150
#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:ab_spatial_refraction.glsl>

// =================================================================================================
// 湮灭之刃 3.0 SE 5「幻影审判·千刃星流」真 3D 黑曜蓝宝折射碎镜穹片（HDR 自发光 Pass · T4.2b）
// 镜面内部保持极暗以守护深渊星海与折射锐度；迎光棱镜锋边冲上 2.4~4.8 璀璨冷青/靛紫/洋红 Bloom！
// =================================================================================================
uniform sampler2D Sampler1; // R32F 场景深度
uniform sampler3D Noise3D;  // GL_TEXTURE12

uniform mat4 InvProj;
uniform vec2 OutSize;
uniform float AbTime;

in vec4 vColor;     // r=shatterStrength, g=fallProgress, b=blueprintMix, a=alpha
in vec2 vUv;
in float vViewDist;
in float vSeed;
in float vExtra;    // dissolve (0..1)
in float vAuxA;     // edgeDist (0=棱, 1=心)
in float vAuxB;     // litEdgeWeight (0..1)

out vec4 outColor;

float segDist2D(vec2 p, vec2 a, vec2 b) {
    vec2 pa = p - a;
    vec2 ba = b - a;
    float h = clamp(dot(pa, ba) / max(dot(ba, ba), 1.0e-5), 0.0, 1.0);
    return length(pa - ba * h);
}

void main() {
    float dEdge = max(fwidth(vAuxA), 0.003);
    float dUv = max(length(fwidth(vUv)), 0.003);
    vec2 screenUv = gl_FragCoord.xy / max(OutSize, vec2(1.0));
    float rawDepth = textureLod(Sampler1, screenUv, 0.0).r;

    vec3 nP = vec3(vUv * 1.15 + vec2(vSeed * 5.3, vSeed * 3.1), vSeed * 7.9 + AbTime * 0.03);
    vec4 sA = textureLod(Noise3D, nP, 0.0);

    float alphaIn = clamp(vColor.a, 0.0, 1.0);
    if (alphaIn <= 0.005) {
        discard;
    }
    float sceneDist = stSceneDistance(rawDepth, screenUv, InvProj);
    if (rawDepth < 0.9999 && vViewDist > sceneDist + 0.10) {
        discard;
    }

    float dissolve = clamp(vExtra, 0.0, 1.0);
    float burnFront = 0.0;
    if (dissolve > 0.004) {
        float field = vAuxA * 0.65 + sA.b * 0.35;
        float diff = field - dissolve * 1.08;
        if (diff < 0.0) {
            discard;
        }
        burnFront = 1.0 - smoothstep(0.0, 0.14, diff);
    }

    float h1 = fract(vSeed * 7.31 + 0.17);
    float h2 = fract(vSeed * 13.73 + 0.41);
    float h3 = fract(vSeed * 23.19 + 0.63);
    vec2 cStart = vec2(cos(vSeed * 6.2831), sin(vSeed * 6.2831)) * 0.84;
    vec2 cMid = (vec2(h2, h3) - 0.5) * 0.50;
    vec2 cEnd = -cStart * (0.30 + 0.36 * h1);
    vec2 cFork = cMid + vec2(cEnd.y - cMid.y, -(cEnd.x - cMid.x)) * (h3 > 0.5 ? 0.55 : -0.55);
    float cd = min(min(segDist2D(vUv, cStart, cMid), segDist2D(vUv, cMid, cEnd)), segDist2D(vUv, cMid, cFork));
    float microCrack = (1.0 - smoothstep(0.0, max(0.010, dUv * 1.2), cd)) * 0.55;

    float edgeDist = clamp(vAuxA, 0.0, 1.0);
    float aa = max(dEdge * 1.25, 0.007);
    float razorRim = 1.0 - smoothstep(0.0, aa * 1.05, edgeDist);
    float rimHalo = exp(-edgeDist / max(0.032, aa * 2.1)) * 0.28;
    float litW = clamp(vAuxB, 0.0, 1.0);
    float bp = clamp(vColor.b, 0.0, 1.0);
    float shatterStr = clamp(vColor.r, 0.0, 1.0);

    vec3 cCyan = abPhaseCyan(0.22);
    vec3 cIndigo = abPhaseElectricIndigo(0.22);
    vec3 cMag = abPhaseMagenta(0.22);
    vec3 cWhite = abPhaseIceWhite(0.22);
    vec3 rimTint = mix(cIndigo, cCyan, 0.45 + 0.55 * h1);

    float glint = stSafePow(0.5 + 0.5 * sin(AbTime * 11.0 + vSeed * 27.0), 8.0) * litW;
    vec3 emit = rimTint * ((razorRim * (0.65 + 2.35 * litW) + rimHalo * litW * 1.35) * (0.78 + 0.48 * shatterStr))
        + cWhite * (razorRim * (litW * 1.45 + glint * 2.85))
        + cMag * (razorRim * litW * (0.65 + 0.85 * h3) + rimHalo * litW * 0.45)
        + mix(cCyan, cWhite, 0.45) * (microCrack * 1.15)
        + mix(cCyan, cMag, 0.38) * (burnFront * 3.85);

    if (bp > 0.004) {
        float cad = stSaturate(razorRim * 0.92 + microCrack * 0.65 + burnFront);
        emit = mix(emit, vec3(0.965, 0.982, 1.0) * (cad * 2.25), bp);
    }

    vec3 outHdr = min(max(stSanitize(emit * alphaIn), vec3(0.0)), vec3(9.5));
    outColor = vec4(outHdr, 0.0);
}
