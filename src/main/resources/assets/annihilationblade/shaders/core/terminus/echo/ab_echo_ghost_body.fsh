#version 150
#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:ab_spatial_refraction.glsl>

// 湮灭之刃 3.0 SE 4「归墟回响」B3 攻击者过去残影 & 玩家冷靛虚影（Body Pass）
uniform sampler2D Sampler0; // 实体皮肤纹理
uniform sampler2D Sampler1; // SceneDepthTex (R32F)
uniform sampler3D Noise3D;

uniform mat4 InvProj;
uniform vec2 OutSize;
uniform float AbTime;

in vec4 vColor;
in vec2 vUv;
in vec3 vWorldRel;
in vec3 vWorldNorm;
in vec3 vViewNorm;
in vec3 vBary;
in float vViewDist;
in float vErodeProg;
flat in int vGhostKind;

out vec4 outColor;

void main() {
    // 导数与贴图在一致控制流内预求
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

    // 重心线框边缘
    vec3 edgeSmooth = smoothstep(vec3(0.0), baryFw * 1.45, vBary);
    float wire = 1.0 - min(edgeSmooth.x, min(edgeSmooth.y, edgeSmooth.z));

    float ndotv = abs(dot(normalize(vViewNorm), vec3(0.0, 0.0, 1.0)));
    float fresnel = pow(clamp(1.0 - ndotv, 0.0, 1.0), 2.2);

    // 自下而上因果烧蚀前沿
    float nVal = textureLod(Noise3D, vWorldRel * 1.85 + vec3(0.0, AbTime * 0.25, 0.0), 0.0).r;
    float heightBand = vWorldRel.y * 0.45 + 0.5 + (nVal - 0.5) * 0.35;
    float erodeMask = smoothstep(vErodeProg - 0.14, vErodeProg + 0.04, heightBand);
    if (vErodeProg > 0.01 && erodeMask <= 0.005) {
        discard;
    }
    float burnFront = smoothstep(vErodeProg - 0.14, vErodeProg, heightBand) * (1.0 - smoothstep(vErodeProg, vErodeProg + 0.10, heightBand));

    vec3 cAbyss = abPhaseAbyss(phase);
    vec3 cRoyal = abPhaseRoyalBlue(phase);
    vec3 cIndigo = abPhaseElectricIndigo(phase);
    vec3 cCyan = abPhaseCyan(phase);
    vec3 cMag = abPhaseMagenta(phase);

    float scanline = 0.72 + 0.28 * sin(vWorldRel.y * 42.0 - AbTime * 14.0);
    vec3 col;
    float outAlpha;

    if (vGhostKind == 0) {
        // 攻击者发动攻击瞬间的过去残影：冷靛暗蓝全息微线框（压除廉价粉紫雾！）
        col = mix(vec3(0.002, 0.006, 0.022), cRoyal * 0.55, fresnel * 0.65)
            + mix(cIndigo, cCyan, 0.55) * (wire * 0.62 + fresnel * 0.38 * scanline)
            + cMag * (burnFront * 0.65);
        outAlpha = clamp(0.14 + fresnel * 0.36 + wire * 0.44, 0.0, 0.78) * alphaIn * scanline;
    } else {
        // 玩家居合穿斩黑曜冷靛虚影：深渊蓝黑曜剪影 + 利落冰青/铂银边缘高光
        float skinLuma = dot(texCol.rgb, vec3(0.299, 0.587, 0.114));
        vec3 darkBody = mix(vec3(0.002, 0.005, 0.018), cRoyal * (0.18 + 0.24 * skinLuma), 0.45);
        col = darkBody
            + mix(cRoyal, cCyan, fresnel) * (pow(fresnel, 1.4) * (0.78 + 0.42 * surge))
            + cCyan * (burnFront * 0.95);
        outAlpha = clamp(0.68 + fresnel * 0.30, 0.0, 0.96) * alphaIn;
    }

    vec3 bpCol = vec3(0.96, 0.98, 1.0) * (wire * 0.82 + fresnel * 0.62 + burnFront * 0.85);
    col = mix(col, bpCol, bp);
    outAlpha *= (vErodeProg > 0.01 ? erodeMask : 1.0);

    col = stSanitize(col) * outAlpha;
    outColor = vec4(col, clamp(outAlpha, 0.0, 1.0));
}
