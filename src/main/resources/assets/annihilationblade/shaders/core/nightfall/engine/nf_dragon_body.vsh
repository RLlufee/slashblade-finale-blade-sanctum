#version 150

// D1 活体龙躯与龙脊共用顶点着色器（匹配 DefaultVertexFormat.NEW_ENTITY）
//   Position : 相机相对 3D 坐标
//   Color    : r=能量强度, g=形态进度(0=一态,0.5=二态,1=三态), b=古金掩码, a=表层透明度
//   UV0      : u=沿脊进度[0..1], v=截面环向角[0..1]
//   UV1.x    : 部件类型(0=黑曜鳞甲主躯, 1=倒掠背棘, 2=三叉尾鳍, 3=龙角/尖刺, 4=龙瞳/龙息/龙须)
//   UV1.y    : 实例随机种子[0..255]
//   UV2.x    : 脉冲强光[0..255]
//   UV2.y    : 边缘提亮系数[0..255]
//   Normal   : 世界空间外法线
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
out float vViewDist;
out vec3 vMeta; // x=seed01, y=pulse01, z=rimAccent01
flat out int vPartType;

void main() {
    vec4 viewPos = ModelViewMat * vec4(Position, 1.0);
    gl_Position = ProjMat * viewPos;

    vColor = Color;
    vUv = UV0;
    vWorldRel = Position;
    float nLen2 = dot(Normal, Normal);
    vWorldNorm = (nLen2 > 1.0e-8) ? (Normal * inversesqrt(nLen2)) : vec3(0.0, 1.0, 0.0);
    vViewDist = max(-viewPos.z, 0.01);
    vPartType = UV1.x;
    vMeta = vec3(
        clamp(float(UV1.y) / 255.0, 0.0, 1.0),
        clamp(float(UV2.x) / 255.0, 0.0, 1.0),
        clamp(float(UV2.y) / 255.0, 0.0, 1.0)
    );
}
