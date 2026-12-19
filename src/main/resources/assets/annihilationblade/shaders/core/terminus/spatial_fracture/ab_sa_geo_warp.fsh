#version 150

#moj_import <annihilationblade:st_common.glsl>

// 湮灭之刃 3.0 SA 实景 3D 空间空气剪切扭曲通道（Stage 2b WarpMask RGBA16F）
// 编码规范：RG = 屏幕空间像素偏移向量，B = vViewDist * weight（前景防鬼影深度门控），A = weight

uniform sampler2D Sampler1; // 世界深度 R32F
uniform mat4 InvProj;
uniform vec2 OutSize;

in vec4 vColor;
in vec2 vUv;
in vec3 vViewNorm;
in float vViewDist;
in float vAuxA;
flat in int vPartId;

out vec4 fragColor;

float linearDepthFromR32F(vec2 uv) {
    float rawD = textureLod(Sampler1, clamp(uv, vec2(0.001), vec2(0.999)), 0.0).r;
    if (rawD >= 0.9999) {
        return 1.0e5;
    }
    vec4 ndc = vec4(uv * 2.0 - 1.0, rawD * 2.0 - 1.0, 1.0);
    vec4 viewP = InvProj * ndc;
    return length(viewP.xyz / max(abs(viewP.w), 1.0e-5));
}

void main() {
    vec2 screenUv = gl_FragCoord.xy / max(OutSize, vec2(1.0));
    float worldDist = linearDepthFromR32F(screenUv);
    if (vViewDist > worldDist + 0.12) {
        discard;
    }

    float alpha = clamp(vColor.a, 0.0, 1.0);
    if (alpha <= 0.01) {
        discard;
    }

    vec2 dir = normalize(vViewNorm.xy + vec2(1.0e-4, -1.0e-4));
    float strength = 0.0;
    if (vPartId == 2 || vPartId == 3) {
        strength = 0.014 * alpha * (1.0 - abs(vUv.y - 0.5) * 1.8);
    } else if (vPartId == 5) {
        strength = 0.020 * alpha * smoothstep(0.15, 0.85, vUv.y);
    } else if (vPartId == 6) {
        strength = 0.022 * alpha * smoothstep(0.0, 0.18, vAuxA);
    } else if (vPartId == 7) {
        strength = 0.026 * alpha;
    }
    strength = clamp(strength, 0.0, 0.032);
    if (strength <= 0.0005) {
        discard;
    }
    float w = clamp(alpha * 0.85, 0.0, 1.0);
    vec2 disp = vec2(stSanitize1(dir.x * strength), stSanitize1(dir.y * strength));
    fragColor = vec4(disp.x, disp.y, vViewDist * w, w);
}
