#version 150

// 三态吞光黑蚀日核与切线日冕顶点着色器（匹配 DefaultVertexFormat.NEW_ENTITY）
//   Position : 相机相对 3D 坐标或局部坐标（由 LocalMat 变换至相机相对空间）
//   Color    : r=形态权重01, g=战斗脉动01, b=古金占比01, a=局部不透明度
//   UV0      : 球面经纬 UV（u 沿赤道, v 沿极角）
//   UV1.x    : 保留
//   UV1.y    : 实例随机种子 [0..255]
//   UV2.x    : 额外脉动权重 [0..255]
//   UV2.y    : 保留
//   Normal   : 平滑外法线
in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;
in vec3 Normal;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform mat4 LocalMat;

out vec4 vColor;
out vec2 vUv;
out vec3 vWorldRel;
out vec3 vWorldNorm;
out float vViewDist;
out vec2 vMeta; // x=seed01, y=pulse01

void main() {
    vec4 worldRel = LocalMat * vec4(Position, 1.0);
    vec4 viewPos = ModelViewMat * worldRel;
    gl_Position = ProjMat * viewPos;

    vColor = Color;
    vUv = UV0;
    vWorldRel = worldRel.xyz;
    vec3 wn = mat3(LocalMat) * Normal;
    float nLen2 = dot(wn, wn);
    vWorldNorm = (nLen2 > 1.0e-8) ? (wn * inversesqrt(nLen2)) : vec3(0.0, 1.0, 0.0);
    vViewDist = max(-viewPos.z, 0.01);
    vMeta = vec2(
        clamp(float(UV1.y) / 255.0, 0.0, 1.0),
        clamp(float(UV2.x) / 255.0, 0.0, 1.0)
    );
}
