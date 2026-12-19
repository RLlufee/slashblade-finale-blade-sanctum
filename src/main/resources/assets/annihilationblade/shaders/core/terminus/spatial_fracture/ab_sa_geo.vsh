#version 150

// 湮灭之刃 3.0 SA「空间破碎·万象裂隙」实景 3D 几何共用顶点着色器（OpenGL 3.2 Core / GLSL 150）
// 匹配 DefaultVertexFormat.NEW_ENTITY（Mode.TRIANGLES）：
//   Position = 相机相对 3D 世界坐标
//   Color    = (charge/overload, blueprintMix, paletteTone, alpha)
//   UV0      = 局部弧面/平面坐标 (u, v)
//   UV1.x    = partId (0..15) | (seedByte << 4)
//   UV1.y    = extraPhase [0..16383] -> [0..1]
//   UV2.x    = auxA [0..16383] -> [0..1]（边距离/迎光权重/切锋标记）
//   UV2.y    = auxB [0..16383] -> [0..1]（溶解/裂纹/刻标密度）
//   Normal   = 世界空间法线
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
out float vViewDist;
out float vSeed;
out float vExtra;
out float vAuxA;
out float vAuxB;
flat out int vPartId;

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

    vViewDist = max(length(viewPos.xyz), 0.01);
    vPartId = UV1.x & 15;
    vSeed = float((UV1.x >> 4) & 255) / 255.0;
    vExtra = clamp(float(UV1.y & 16383) / 16383.0, 0.0, 1.0);
    vAuxA = clamp(float(UV2.x & 16383) / 16383.0, 0.0, 1.0);
    vAuxB = clamp(float(UV2.y & 16383) / 16383.0, 0.0, 1.0);
}
