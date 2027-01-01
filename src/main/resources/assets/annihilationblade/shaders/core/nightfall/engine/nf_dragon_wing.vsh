#version 150

// D1 三段解剖龙翼共用顶点着色器（匹配 DefaultVertexFormat.NEW_ENTITY）
//   Position : 相机相对 3D 坐标
//   Color    : r=能量强度, g=形态进度(0=一态,0.5=二态,1=三态), b=古金占比, a=表层透明度
//   UV0      : u=展向[0..1](翼根到指尖), v=弦向[0..1](前缘龙骨到后缘弯月撕裂边)
//   UV1.x    : 部件类型(0=8x8暗革翼膜, 1=六棱黑曜龙骨, 2=腕部弯爪/肘刺, 3=指尖逆鳞刃锋, 4=弯月暗焰曳尾裙)
//   UV1.y    : 指段编号/种子[0..255]
//   UV2.x    : 拍翼相位脉冲[0..255]
//   UV2.y    : 边缘透光权重[0..255]
//   Normal   : 世界空间外法线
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
out vec3 vWingMeta; // x=seed01, y=flapPulse01, z=sssWeight01
flat out int vPartType;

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
    vPartType = UV1.x;
    vWingMeta = vec3(
        clamp(float(UV1.y) / 255.0, 0.0, 1.0),
        clamp(float(UV2.x) / 255.0, 0.0, 1.0),
        clamp(float(UV2.y) / 255.0, 0.0, 1.0)
    );
}
