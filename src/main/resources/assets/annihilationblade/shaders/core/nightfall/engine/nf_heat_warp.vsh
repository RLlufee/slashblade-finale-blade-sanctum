#version 150

// 永夜引擎 Stage 2b 热浪与气浪空气折射遮罩顶点着色器（匹配 DefaultVertexFormat.NEW_ENTITY）
//   Position : 相对相机 3D 坐标
//   Color    : r=折射强度倍率, g=热颤/色散强度, b=波前位置系数, a=透明度
//   UV0      : u=环向/横向[0..1], v=径向/上升方向[0..1]
//   UV1.x    : mode (0=D3砸地径向气浪冲击环, 1=D3熔岩坑口上升热浪罩, 2=D1龙息/拍翼热浪壳)
//   UV1.y    : 随机种子[0..255]
//   UV2.x    : 动画进度[0..255]
//   UV2.y    : 辅助强度[0..255]
//   Normal   : 世界空间法线或局部推开方向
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
out vec3 vWarpMeta; // x=seed01, y=progress01, z=aux01
flat out int vMode;

void main() {
    vec4 viewPos = ModelViewMat * vec4(Position, 1.0);
    gl_Position = ProjMat * viewPos;

    vColor = Color;
    vUv = UV0;
    vWorldRel = Position;
    float nLen2 = dot(Normal, Normal);
    vWorldNorm = (nLen2 > 1.0e-8) ? (Normal * inversesqrt(nLen2)) : vec3(0.0, 1.0, 0.0);
    vViewDist = max(-viewPos.z, 0.01);
    vMode = UV1.x;
    vWarpMeta = vec3(
        clamp(float(UV1.y) / 255.0, 0.0, 1.0),
        clamp(float(UV2.x) / 255.0, 0.0, 1.0),
        clamp(float(UV2.y) / 255.0, 0.0, 1.0)
    );
}
