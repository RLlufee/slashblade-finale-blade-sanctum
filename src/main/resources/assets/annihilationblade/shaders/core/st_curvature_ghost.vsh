#version 150

// =================================================================================================
// SE 4「曲率撕裂」层 A · 目标真 3D 活体量子时间相移重影顶点着色器（Step 6.2）
//   - Color.r = slicePolarity (0.0 = 滞后 -Δt 多普勒红移切片, 1.0 = 前导 +Δt 切伦科夫蓝移切片)
//   - Color.g = strainNorm (0..1)
//   - Color.b = seed01 (0..1)
//   - Color.a = localAlpha (0..1)
//   - UV0.xy  = 归一化体表坐标 (by ∈ [0,1] 高度, rad ∈ [0,1] 径向)
// =================================================================================================
in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;
in vec3 Normal;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform float StTime;

out vec4 vColor;
out vec2 vBodyUv;
out vec3 vNormalWorld;
out vec3 vWorldRel;
out float vViewDist;

void main() {
    float pol = Color.r * 2.0 - 1.0;
    float strain = clamp(Color.g, 0.0, 1.0);
    float seed = Color.b;

    // 随体表高度交错的微幅水平时空剪切波动（高应力下呈现清晰量子时间相移颤振）
    float bandWave = sin(UV0.x * 26.0 - StTime * (5.5 + 5.0 * strain) * pol + seed * 6.2831853);
    float glitchSpike = smoothstep(0.76, 0.99, abs(bandWave)) * (0.025 + 0.055 * strain);
    vec3 shear = vec3(
        cos(seed * 6.2831853 + StTime * 1.3) * glitchSpike * pol,
        0.0,
        sin(seed * 6.2831853 + StTime * 1.3) * glitchSpike * pol
    );

    vec3 p = Position + shear;
    vec4 viewPos = ModelViewMat * vec4(p, 1.0);
    vColor = Color;
    vBodyUv = UV0;
    vNormalWorld = normalize(Normal);
    vWorldRel = p;
    vViewDist = length(viewPos.xyz);
    gl_Position = ProjMat * viewPos;
}
