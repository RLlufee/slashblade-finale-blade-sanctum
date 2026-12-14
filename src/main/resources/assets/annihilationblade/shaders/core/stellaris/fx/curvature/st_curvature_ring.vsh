#version 150

// =================================================================================================
// SE 4「曲率撕裂」领域赤道双轨天文游标环 & 4 方位悬浮度规锚桩顶点着色器（Step 6.1 · 共享 D24 硬件深度）
// =================================================================================================
in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;
in vec3 Normal;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;

out vec4 vColor;
out vec2 vUv;
out vec3 vNormalWorld;
out vec3 vWorldRel;
out float vViewDist;

void main() {
    vec4 viewPos = ModelViewMat * vec4(Position, 1.0);
    vColor = Color;
    vUv = UV0;
    vNormalWorld = normalize(Normal);
    vWorldRel = Position;
    vViewDist = length(viewPos.xyz);
    gl_Position = ProjMat * viewPos;
}
