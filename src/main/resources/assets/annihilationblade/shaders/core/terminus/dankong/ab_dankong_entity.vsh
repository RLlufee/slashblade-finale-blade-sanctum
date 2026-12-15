#version 150

// 湮灭之刃 SE 1「断空·瞬狱终闪」3D 实体刚体单平面剖分共用顶点着色器（OpenGL 3.2 Core）
// 匹配 DefaultVertexFormat.NEW_ENTITY：
//   Position = 相机相对 3D 坐标
//   Color    = (r=linkageMagenta, g=seamProxGlow, b=blueprintMix, a=alpha)
//   UV0      = 生物真实皮肤 UV（Mode 1）或实心断面 (u=径向位置, v=外轮廓熔边度)（Mode 2）
//   UV1.x    = 模式（0=晶化代理, 1=真实生物皮肤, 2=实心深渊星海断面）
//   UV1.y    = 晶胞烧蚀消散度 [0..255]
//   UV2.x    = 切缝充能强度 [0..255]
//   UV2.y    = 错位滑移进度 [0..255]
//   Normal   = 世界外法线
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
out vec3 vMeta;       // x=dissolve01, y=seamCharge01, z=split01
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
    vMeta = vec3(
        clamp(float(UV1.y) / 255.0, 0.0, 1.0),
        clamp(float(UV2.x) / 255.0, 0.0, 1.0),
        clamp(float(UV2.y) / 255.0, 0.0, 1.0)
    );
}
