#version 150
#moj_import <annihilationblade:st_common.glsl>

// 湮灭之刃 3.0 SE 5「幻影审判」3D 刀弧空气剪切波（Stage 2b WarpMask RGBA16F）
// 输出 (uvDelta.x, uvDelta.y, vViewDist * w, w) 完美对接 st_warp_apply.fsh 防前景鬼影护卫
uniform sampler2D Sampler0; // R32F 场景深度
uniform mat4 InvProj;
uniform vec2 OutSize;

in vec4 vColor;
in vec2 vUv;
in float vViewDist;
in float vExtra; // sweepHead
in float vAuxB;  // sweepTail
flat in int vPartId;

out vec4 outColor;

void main() {
    float dU = max(fwidth(vUv.x), 0.002);
    float dV = max(fwidth(vUv.y), 0.002);
    vec2 screenUv = gl_FragCoord.xy / max(OutSize, vec2(1.0));
    float rawDepth = textureLod(Sampler0, screenUv, 0.0).r;

    if (vPartId != 2) {
        discard;
    }
    float alphaIn = clamp(vColor.a, 0.0, 1.0);
    float bp = clamp(vColor.b, 0.0, 1.0);
    if (alphaIn <= 0.01 || bp >= 0.98) {
        discard;
    }

    float sceneDist = stSceneDistance(rawDepth, screenUv, InvProj);
    if (rawDepth < 0.9999 && vViewDist > sceneDist + 0.09) {
        discard;
    }

    float u = clamp(vUv.x, 0.0, 1.0);
    float v = clamp(vUv.y, 0.0, 1.0);
    float headCut = 1.0 - smoothstep(max(0.04, vExtra) - 0.08, max(0.04, vExtra) + 0.02 + dU, u);
    float tailCut = smoothstep(clamp(vAuxB, 0.0, 0.98) - 0.02 - dU, clamp(vAuxB, 0.0, 0.98) + 0.20, u);
    float tipTaper = (1.0 - smoothstep(0.84, 1.0, u)) * smoothstep(0.0, 0.20, u);
    float band = exp(-pow((v - 0.78) / 0.22, 2.0)) * (1.0 - smoothstep(0.96 - dV, 1.0, v));

    float env = headCut * tailCut * tipTaper * band * alphaIn * (1.0 - bp);
    if (env <= 0.006) {
        discard;
    }

    // 阶跃式玻璃切向剪切方向
    float stepSign = (v > 0.78) ? 1.0 : -0.65;
    float ang = u * 3.14159265;
    vec2 shearDir = vec2(cos(ang), sin(ang));
    vec2 warp = stSanitize(vec3(shearDir * (0.016 * stepSign * env), 0.0)).xy;
    float weight = clamp(env * 0.78, 0.0, 1.0);
    outColor = vec4(warp, vViewDist * weight, weight);
}
