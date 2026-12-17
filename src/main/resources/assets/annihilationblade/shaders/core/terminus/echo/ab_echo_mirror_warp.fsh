#version 150
#moj_import <annihilationblade:st_common.glsl>

// 湮灭之刃 3.0 SE 4「归墟回响」偏折镜 3D 局部空间折射激波（Warp Pass）
uniform sampler2D Sampler0; // SceneDepthTex (R32F)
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
    float rawDepth = textureLod(Sampler0, screenUv, 0.0).r;
    float r = length(vUv);
    float dR = max(fwidth(r), 0.002);

    if (vPartId != 0) {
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

    vec2 mUv = vUv * 1.18;
    float hexEdge = max(abs(mUv.x), abs(mUv.x) * 0.5 + abs(mUv.y) * 0.8660254);
    float insideMask = 1.0 - smoothstep(0.95 - dR, 1.0, hexEdge);
    if (insideMask <= 0.002) {
        discard;
    }

    float ripplePulse = clamp(vColor.g, 0.0, 1.0);
    float bp = clamp(vColor.b, 0.0, 1.0);
    float nearFade = smoothstep(0.55, 1.25, vViewDist);
    float centerHole = mix(smoothstep(0.14, 0.48, r), 1.0, nearFade);

    float wave = sin(r * 18.0 - AbTime * 11.0 - ripplePulse * 7.5) * exp(-r * 2.4);
    vec2 radialDir = (r > 1.0e-4) ? (vUv / r) : vec2(0.0, 1.0);
    float amp = (0.010 + 0.024 * ripplePulse) * wave * insideMask * centerHole * alphaIn * (1.0 - bp);

    vec2 warp = stSanitize(vec3(radialDir * amp, 0.0)).xy;
    float weight = clamp(abs(amp) * 32.0, 0.0, 1.0);
    outColor = vec4(warp, vViewDist * weight, weight);
}
