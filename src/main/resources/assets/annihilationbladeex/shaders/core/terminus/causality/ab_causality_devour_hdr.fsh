#version 150

#moj_import <annihilationbladeex:st_common.glsl>
#moj_import <annihilationbladeex:ab_spatial_refraction.glsl>

// 湮灭之刃 SE 3「因果坍缩·时空裂痕」喉心真皮肤 3D 潮汐拉丝吞噬 HDR 通道（v2 精雕版）
uniform sampler2D Sampler0; // R32F 场景原始深度
uniform sampler2D Sampler1; // 生物真实皮肤贴图（仅用于 alpha 裁切一致）
uniform sampler3D Noise3D;  // GL_TEXTURE12 64³ 体积噪声

uniform mat4 InvProj;
uniform vec2 OutSize;
uniform float AbTime;
uniform vec4 EntityMeta; // x=hasNoise3D, y=hasSkinTex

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
    vec3 nInit = normalize(vWorldNorm + vec3(0.0, 1.0e-6, 0.0));
    float hardCrease = smoothstep(0.32, 0.86, length(fwidth(nInit)));
    vec3 baryFw = max(fwidth(vBary), vec3(1.0e-4));
    vec3 baryPx = vBary / baryFw;
    float minBaryPx = min(baryPx.x, min(baryPx.y, baryPx.z));
    float baryHairline = 1.0 - smoothstep(0.10, 0.90, minBaryPx);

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

    if (vMode == 1 && hasSkin > 0.5) {
        if (textureLod(Sampler1, vUv, 0.0).a < 0.12) {
            discard;
        }
    }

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
    float burnRim = smoothstep(pixelOrder - 0.045, pixelOrder + 0.020, burnThreshold);

    vec3 V = normalize(-vWorldRel + vec3(0.0, 0.0, 1.0e-6));
    vec3 N = normalize(vWorldNorm + vec3(0.0, 1.0e-6, 0.0));
    float fresnel = stSafePow(1.0 - abs(dot(N, V)), 4.6);

    float ridge = stSafePow(clamp(1.0 - abs(n1 * 2.0 - 1.0), 0.0, 1.0), 12.0)
        * smoothstep(0.40, 0.86, n2);
    float seamCut = stSafePow(slitProx, 5.8) * (0.50 + 0.50 * shearFlash);
    float crackLine = clamp(max(ridge * (0.45 + 0.55 * stretch), baryHairline * burnRim * 0.40), 0.0, 1.0);

    vec3 cIndigo = abPhaseElectricIndigo(0.65);
    vec3 cCyan = abPhaseCyan(0.64);
    vec3 cWhite = abPhaseIceWhite(0.65);
    vec3 cMag = abPhaseMagenta(0.84);

    vec3 emitCol = vec3(0.0);
    emitCol += mix(cCyan, cWhite, seamCut * 0.65) * (seamCut * (1.35 + 1.05 * shearFlash));
    emitCol += mix(cCyan, cWhite, 0.42) * (burnRim * 1.25);
    emitCol += cMag * ((burnRim * 0.58 + seamCut * 0.38) * (0.45 + 0.55 * stretch));
    emitCol += mix(cIndigo, cCyan, 0.55) * (crackLine * 0.58 + fresnel * (0.10 + 0.18 * stretch));

    emitCol *= alpha;
    if (bpMix > 0.002) {
        // 蓝图态严格压在 Bloom 门槛下，仅硬棱外轮廓与烧蚀边呈清冽瓷白（绝无白网格与泛白光团！）
        float silEdge = smoothstep(0.60, 0.92, 1.0 - abs(dot(N, V)));
        float cadE = min(max(hardCrease * 0.35, silEdge * 0.38) + burnRim * 0.45, 0.62) * alpha;
        emitCol = mix(emitCol, vec3(0.965, 0.982, 1.0) * cadE, bpMix);
    }

    vec3 outRgb = min(max(stSanitize(emitCol), vec3(0.0)), vec3(5.0));
    if (outRgb.r + outRgb.g + outRgb.b <= 0.002) {
        discard;
    }
    fragColor = vec4(outRgb, 1.0);
}
