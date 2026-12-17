#version 150
#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:ab_spatial_refraction.glsl>

// =================================================================================================
// 湮灭之刃 3.0 SE 4「归墟回响」黑曜空间因果裂丝 × 镰刃断弧（HDR Emit Pass · T4.1e 终极精雕）
//   - 严格只给定向彗星脉冲芯与镰刃最外沿 1px 极尖通 HDR Bloom，黑曜本体 0 Bloom！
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

out vec4 outColor;

void main() {
    vec2 screenUv = gl_FragCoord.xy / max(OutSize, vec2(1.0));
    float rawDepth = textureLod(Sampler1, screenUv, 0.0).r;
    float dU = clamp(fwidth(vUv.x), 0.002, 0.08);
    float dV = clamp(fwidth(vUv.y), 0.002, 0.14);

    float seed = vMeta.x;
    vec4 nA = textureLod(Noise3D, vec3(vUv.x * 4.5 - AbTime * 1.35 + seed * 3.1, vUv.y * 2.4, AbTime * 0.24), 0.0);
    vec4 nB = textureLod(Noise3D, vec3(vUv.x * 12.0 - AbTime * 2.8 + nA.r * 0.45, vUv.y * 5.2, seed * 2.3 + 0.41), 0.0);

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

    vec3 cIndigo = abPhaseElectricIndigo(phase);
    vec3 cCyan = abPhaseCyan(phase);
    vec3 cWhite = abPhaseIceWhite(phase);
    vec3 cMag = abPhaseMagenta(phase);

    vec3 emitCol = vec3(0.0);
    if (vPartId == 3) {
        float u = clamp(vUv.x, 0.0, 1.0);
        float sv = (vUv.y - 0.5) * 2.0;
        float endTaper = smoothstep(0.0, 0.055, u) * smoothstep(0.0, 0.055, 1.0 - u);
        float coreWarp = (nA.g - 0.5) * 0.26 + (nB.r - 0.5) * 0.16;
        float distC = abs(sv + coreWarp);
        float razorCore = exp(-pow(distC / max(0.065, dV * 0.65), 2.0));

        float cometCycle = fract(u * 3.2 - AbTime * 2.6 + seed * 3.7);
        float cometTail = pow(cometCycle, 6.0) * (1.0 - smoothstep(0.92, 1.0, cometCycle));
        float cometHead = exp(-pow((cometCycle - 0.90) / 0.042, 2.0));
        float packet = clamp(cometTail * 0.68 + cometHead * 1.35, 0.0, 1.50);

        emitCol = (mix(cCyan, cWhite, clamp(packet * 0.62, 0.0, 1.0)) * (razorCore * (0.28 + 1.85 * packet))
                 + cIndigo * (razorCore * 0.30)
                 + cMag * (razorCore * cometHead * (0.30 + 0.75 * linkage)))
                * endTaper * (0.55 + 0.65 * energy);
        emitCol = mix(emitCol, vec3(0.965, 0.985, 1.0) * (razorCore * (0.75 + 1.45 * packet) * endTaper), bp);
    } else {
        float u = clamp(vUv.x, 0.0, 1.0);
        float v = clamp(vUv.y, 0.0, 1.0);
        float tipSharp = smoothstep(0.0, max(0.035, dU * 0.8), u) * smoothstep(0.0, max(0.035, dU * 0.8), 1.0 - u);
        float outerRazor = exp(-pow((v - 0.92) / max(0.038, dV * 0.48), 2.0)) * smoothstep(0.74, 0.92, v);
        float tipGlint = pow(max(1.0 - u * 5.2, 0.0), 2.4) + pow(max(1.0 - (1.0 - u) * 5.2, 0.0), 2.4);
        emitCol = mix(cCyan, cWhite, tipGlint * 0.55) * (outerRazor * (0.32 + 1.35 * tipGlint) * tipSharp * energy)
                + cMag * (outerRazor * tipGlint * linkage * 0.50);
        emitCol = mix(emitCol, vec3(0.965, 0.985, 1.0) * (outerRazor * 1.15 * tipSharp), bp);
    }

    emitCol = stSanitize(emitCol) * alphaIn;
    outColor = vec4(emitCol, 0.0);
}
