#version 150

// 湮灭之刃 3.0 三阶段空间玻璃撕裂刀光顶点着色器（匹配 DefaultVertexFormat.NEW_ENTITY）
//   Position = 相机相对 3D 顶点
//   UV0      = (alongArc u ∈ [0,1], acrossBlade v ∈ [0,1], 1=刀锋外缘 / 0=内缘)
//   Color    = (r=lifeFade, g=energyBoost, b=isCompanionArc, a=warpStrength)
//   Normal   = 世界空间沿弧切向单位向量（供 Stage 2 空气剪切 WARP 精准定位错位方向）
in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;
in vec3 Normal;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;

out vec4 vArcMeta;
out vec2 vArcUv;
out vec3 vViewPos;
out vec3 vViewTangent;
out float vViewDist;

void main() {
    vec4 viewPos = ModelViewMat * vec4(Position, 1.0);
    gl_Position = ProjMat * viewPos;

    vArcMeta = Color;
    vArcUv = UV0;
    vViewPos = viewPos.xyz;
    vViewDist = max(-viewPos.z, 0.01);

    vec3 vt = mat3(ModelViewMat) * Normal;
    float tLen2 = dot(vt, vt);
    vViewTangent = (tLen2 > 1.0e-8) ? (vt * inversesqrt(tLen2)) : vec3(1.0, 0.0, 0.0);
}
