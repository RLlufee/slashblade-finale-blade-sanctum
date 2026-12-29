#version 150

// 魔龙夜陨 45° 菱形耐久外框三态重构顶点着色器（沿用 durability.obj 3D 楔面几何以保留真实耐久度变化）
in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;
in vec3 Normal;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform mat4 FrameInvPose;

out vec3 vLocalPos;
out vec3 vViewNormal;
out vec4 vColor;

void main() {
    vec4 viewPos = ModelViewMat * vec4(Position, 1.0);
    gl_Position = ProjMat * viewPos;
    // 反向消除 CPU 侧烘焙的 PoseStack 变换，还原 durability.obj 局部坐标区间 R_L1 in [55.7, 70.7]
    vLocalPos = (FrameInvPose * vec4(Position, 1.0)).xyz;
    vColor = Color;

    mat3 mv3 = mat3(ModelViewMat);
    vec3 vn = mv3 * Normal;
    float nLen2 = dot(vn, vn);
    vViewNormal = (nLen2 > 1.0e-12) ? (vn * inversesqrt(nLen2)) : vec3(0.0, 0.0, 1.0);
}
