#version 150

// 魔龙夜陨常驻奇观立体雕塑共用顶点着色器（匹配 DefaultVertexFormat.NEW_ENTITY）
//   Position : 相机相对 3D 坐标或局部坐标（由 LocalMat 变换至相机相对空间）
//   Color    : r=材质类别(matId/255), g=裂纹/锋棱局部发光权重, b=形态色偏(0一态/0.5二态/1三态), a=局部不透明度
//   UV0      : 表面 UV（用于龙鳞浮雕法线与局部裂纹纹理）
//   UV1.x    : 局部热链强度 [0..255]
//   UV1.y    : 实例随机种子 [0..255]
//   UV2.x    : 呼吸/战斗脉动权重 [0..255]
//   UV2.y    : 边缘锋棱提亮权重 [0..255]
//   Normal   : 表面外法线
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
out vec4 vMeta; // x=localHeat01, y=seed01, z=pulse01, w=rimAccent01
flat out int vMatId;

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
    vMatId = int(floor(clamp(Color.r, 0.0, 1.0) * 255.0 + 0.5));
    vMeta = vec4(
        clamp(float(UV1.x) / 255.0, 0.0, 1.0),
        clamp(float(UV1.y) / 255.0, 0.0, 1.0),
        clamp(float(UV2.x) / 255.0, 0.0, 1.0),
        clamp(float(UV2.y) / 255.0, 0.0, 1.0)
    );
}
