#version 150

// 湮灭之刃 3.0 SE 4「归墟回响·因果反噬」共用 3D 几何顶点着色器（OpenGL 3.2 Core / GLSL 150）
// 匹配 DefaultVertexFormat.NEW_ENTITY（Mode.TRIANGLES）：
//   Position = 相机相对 3D 坐标
//   Color    = (r=phase/surge, g=ripple/pulse, b=blueprintMix, a=alpha)
//   UV0      = 局部平面/弧面坐标 (u, v)
//   UV1.x    = partId (0..15) | (seedByte << 4)
//   UV1.y    = 附加相位 [0..16383]
//   UV2.x    = energyByte [0..255] -> [0..1.35]
//   UV2.y    = rimWeightByte [0..255] -> [0..1.0]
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
out vec3 vMeta; // x=seed01, y=energy01, z=rimWeight01
flat out int vPartId;
flat out float vExtraPhase;

void main() {
    vec4 viewPos = ModelViewMat * vec4(Position, 1.0);
    gl_Position = ProjMat * viewPos;

    vColor = Color;
    vUv = UV0;
    vWorldRel = Position;

    float nLen2 = dot(Normal, Normal);
    vec3 wN = (nLen2 > 1.0e-8) ? (Normal * inversesqrt(nLen2)) : vec3(0.0, 0.0, 1.0);
    vWorldNorm = wN;

    vec3 vN = mat3(ModelViewMat) * wN;
    float vnLen2 = dot(vN, vN);
    vViewNorm = (vnLen2 > 1.0e-8) ? (vN * inversesqrt(vnLen2)) : vec3(0.0, 0.0, 1.0);

    vViewDist = max(length(viewPos.xyz), 0.01);
    vPartId = UV1.x & 15;
    float seedByte = float((UV1.x >> 4) & 255);
    vExtraPhase = float(UV1.y & 16383) / 16383.0;

    vMeta = vec3(
        seedByte / 255.0,
        clamp(float(UV2.x) / 190.0, 0.0, 1.35),
        clamp(float(UV2.y) / 255.0, 0.0, 1.0)
    );
}
