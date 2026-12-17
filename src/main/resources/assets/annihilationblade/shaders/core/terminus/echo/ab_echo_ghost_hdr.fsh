#version 150
#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:ab_spatial_refraction.glsl>

// 湮灭之刃 3.0 SE 4「归墟回响」B3 攻击者过去残影 & 玩家冷靛虚影（HDR Emit Pass）
uniform sampler2D Sampler0; // 实体皮肤纹理
uniform sampler2D Sampler1; // SceneDepthTex (R32F)
uniform sampler3D Noise3D;

uniform mat4 InvProj;
uniform vec2 OutSize;
uniform float AbTime;

in vec4 vColor;
in vec2 vUv;
in vec3 vWorldRel;
in vec3 vViewNorm;
in vec3 vBary;
in float vViewDist;
in float vErodeProg;
flat in int vGhostKind;

out vec4 outColor;

void main() {
    vec3 baryFw = max(fwidth(vBary), vec3(0.001));
    vec4 texCol = textureLod(Sampler0, vUv, 0.0);

    float alphaIn = vColor.a;
    if (alphaIn <= 0.004 || texCol.a <= 0.05) {
        discard;
    }

    vec2 screenUv = gl_FragCoord.xy / max(OutSize, vec2(1.0));
    float rawDepth = textureLod(Sampler1, screenUv, 0.0).r;
    float sceneDist = stSceneDistance(rawDepth, screenUv, InvProj);
    if (rawDepth < 0.9999 && vViewDist > sceneDist + 0.08) {
        discard;
    }

    float phase = clamp(vColor.r, 0.0, 1.0);
    float surge = clamp(vColor.g, 0.0, 1.0);
    float bp = clamp(vColor.b, 0.0, 1.0);

    vec3 edgeSmooth = smoothstep(vec3(0.0), baryFw * 1.25, vBary);
    float wire = 1.0 - min(edgeSmooth.x, min(edgeSmooth.y, edgeSmooth.z));

    float ndotv = abs(dot(normalize(vViewNorm), vec3(0.0, 0.0, 1.0)));
    float fresnel = pow(clamp(1.0 - ndotv, 0.0, 1.0), 3.0);

    float nVal = textureLod(Noise3D, vWorldRel * 1.85 + vec3(0.0, AbTime * 0.25, 0.0), 0.0).r;
    float heightBand = vWorldRel.y * 0.45 + 0.5 + (nVal - 0.5) * 0.35;
    float erodeMask = smoothstep(vErodeProg - 0.14, vErodeProg + 0.04, heightBand);
    if (vErodeProg > 0.01 && erodeMask <= 0.005) {
        discard;
    }
    float burnFront = smoothstep(vErodeProg - 0.12, vErodeProg, heightBand) * (1.0 - smoothstep(vErodeProg, vErodeProg + 0.08, heightBand));

    vec3 cIndigo = abPhaseElectricIndigo(phase);
    vec3 cCyan = abPhaseCyan(phase);
    vec3 cMag = abPhaseMagenta(phase);
    vec3 cWhite = abPhaseIceWhite(phase);

    vec3 emitCol;
    if (vGhostKind == 0) {
        // 压除攻击者过去残影廉价粉紫线框光晕，仅保留克制冷青/电靛边线，洋红仅在崩散烧蚀前沿触发
        emitCol = cIndigo * (wire * 0.36 + fresnel * 0.42)
                + cCyan * (wire * 0.42 + fresnel * 0.55)
                + cMag * (burnFront * 0.95);
    } else {
        emitCol = mix(cIndigo, cCyan, fresnel) * (fresnel * (0.95 + 0.75 * surge))
                + mix(cCyan, cWhite, 0.45) * (burnFront * 1.45);
    }

    vec3 bpEmit = vec3(0.965, 0.982, 1.0) * (wire * 0.95 + fresnel * 0.75 + burnFront * 1.35);
    emitCol = mix(emitCol, bpEmit, bp);
    emitCol *= (vErodeProg > 0.01 ? erodeMask : 1.0) * alphaIn;

    outColor = vec4(stSanitize(emitCol), 0.0);
}
