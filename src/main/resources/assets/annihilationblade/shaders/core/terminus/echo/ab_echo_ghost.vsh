#version 150

// 湮灭之刃 3.0 SE 4「归墟回响」B3 攻击者过去残影 & 玩家冷靛虚影顶点着色器
// 使用 gl_VertexID % 3 输出精确硬件重心坐标，用于线框轮廓与因果扫描线。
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
out vec3 vWorldRel;
out vec3 vWorldNorm;
out vec3 vViewNorm;
out vec3 vBary;
out float vViewDist;
out float vErodeProg;
flat out int vGhostKind; // 0 = 攻击者过去残影, 1 = 玩家黑金/冷靛虚影

void main() {
    vec4 viewPos = ModelViewMat * vec4(Position, 1.0);
    gl_Position = ProjMat * viewPos;

    vColor = Color;
    vUv = UV0;
    vWorldRel = Position;

    float nLen2 = dot(Normal, Normal);
    vec3 wN = (nLen2 > 1.0e-8) ? (Normal * inversesqrt(nLen2)) : vec3(0.0, 1.0, 0.0);
    vWorldNorm = wN;

    vec3 vN = mat3(ModelViewMat) * wN;
    float vnLen2 = dot(vN, vN);
    vViewNorm = (vnLen2 > 1.0e-8) ? (vN * inversesqrt(vnLen2)) : vec3(0.0, 0.0, 1.0);

    int vid = gl_VertexID % 3;
    vBary = (vid == 0) ? vec3(1.0, 0.0, 0.0) : ((vid == 1) ? vec3(0.0, 1.0, 0.0) : vec3(0.0, 0.0, 1.0));
    vViewDist = max(length(viewPos.xyz), 0.01);
    vGhostKind = UV1.x & 1;
    vErodeProg = clamp(float(UV2.x) / 255.0, 0.0, 1.0);
}
