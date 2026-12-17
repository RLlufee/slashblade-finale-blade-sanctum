#version 150
#moj_import <annihilationblade:st_common.glsl>

// 湮灭之刃 3.0 SE 4「归墟回响」反斩刀弧与空间伤口空气剪切折射（Warp Pass）
uniform sampler2D Sampler0; // SceneDepthTex (R32F)
uniform mat4 InvProj;
uniform vec2 OutSize;

in vec4 vColor;
in vec2 vUv;
in vec3 vViewNorm;
in float vViewDist;
in vec3 vMeta;
flat in int vPartId;
flat in float vExtraPhase;

out vec4 outColor;

void main() {
    vec2 screenUv = gl_FragCoord.xy / max(OutSize, vec2(1.0));
    float rawDepth = textureLod(Sampler0, screenUv, 0.0).r;
    float dU = max(fwidth(vUv.x), 0.002);

    if (vPartId != 5 && vPartId != 6) {
        discard;
    }
    float alphaIn = vColor.a;
    if (alphaIn <= 0.01) {
        discard;
    }
    float sceneDist = stSceneDistance(rawDepth, screenUv, InvProj);
    if (rawDepth < 0.9999 && vViewDist > sceneDist + 0.08) {
        discard;
    }

    float bp = clamp(vColor.b, 0.0, 1.0);
    float sweepHead = max(0.05, vExtraPhase);
    float sweepTail = clamp(vMeta.z, 0.0, 0.98);
    float headMask = 1.0 - smoothstep(sweepHead - 0.06, sweepHead + 0.02 + dU, vUv.x);
    float tailMask = (vPartId == 5) ? smoothstep(sweepTail - 0.02 - dU, sweepTail + 0.14, vUv.x) : 1.0;
    float arcEnv = sin(clamp(vUv.x, 0.0, 1.0) * 3.14159265) * headMask * tailMask;
    if (arcEnv <= 0.005) {
        discard;
    }

    // 沿刀锋两侧阶跃式玻璃错位空气剪切（防前景鬼影写入 vViewDist * weight）
    float sideSign = (vUv.y >= 0.5) ? 1.0 : -1.0;
    float edgeDecay = 1.0 - abs(vUv.y - 0.5) * 2.0;
    vec2 dir2d = normalize(vec2(vViewNorm.x, vViewNorm.y) + vec2(0.001, 0.002));
    float amp = (vPartId == 5 ? 0.026 : 0.018) * sideSign * edgeDecay * arcEnv * alphaIn * (1.0 - bp * 0.75);
    vec2 warp = stSanitize(vec3(dir2d * amp, 0.0)).xy;
    float weight = clamp(abs(amp) * 34.0, 0.0, 1.0);
    outColor = vec4(warp, vViewDist * weight, weight);
}
