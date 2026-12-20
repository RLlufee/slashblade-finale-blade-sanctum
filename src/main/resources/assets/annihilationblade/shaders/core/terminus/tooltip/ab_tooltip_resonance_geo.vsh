#version 150

// =================================================================================================
// 湮灭之刃交互式黑洞碎镜 Tooltip终端 · 电影级共振几何顶点着色器（匹配 DefaultVertexFormat.NEW_ENTITY）
//   - Position.xy = 物理像素坐标 (GL Y-up)
//   - Position.z  = 几何类型编码：
//       0.0 = 3D 立体棱晶幻影剑身
//       1.0 = 高斯丝绸流光剑尾
//       2.0 = 3D 金属浮雕黑金因果锁链段
//       3.0 = 裂口六芒锚扣 / 逆流光珠
//       4.0 = 全息琥珀时序残影玻璃切片
//       5.0 = 过去→现在时序弧线光丝
//   - Color       = vec4(r, g, b, alpha)
//   - UV0         = 局部解析参数 (u, v)
//   - UV1         = ivec2(metaA, metaB)（各类型自定义编码：阶次/滚转相位/深度Z/链节数/拖影层）
//   - UV2         = ivec2(halfWidthPx100, pulseEnc10000)
//   - Normal      = vec3(dirX, dirY, scaleOrSeed)
// =================================================================================================

in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;
in vec3 Normal;

uniform vec2 OutSize;

out vec2 vScreenPx;
out vec4 vColor;
out vec2 vParam;
out vec4 vMeta;     // x=kind, y=metaA, z=metaB, w=halfWidthPx
out vec4 vDirPulse; // xy=dir2, z=scaleOrSeed, w=pulse01

void main() {
    vec2 safeSize = max(OutSize, vec2(2.0));
    vec2 ndc = (Position.xy / safeSize) * 2.0 - 1.0;
    gl_Position = vec4(ndc, 0.0, 1.0);

    vScreenPx = Position.xy;
    vColor = Color;
    vParam = UV0;
    vMeta = vec4(
        Position.z,
        float(UV1.x),
        float(UV1.y),
        max(float(UV2.x) * 0.01, 0.5)
    );
    vDirPulse = vec4(
        Normal.x,
        Normal.y,
        Normal.z,
        clamp(float(UV2.y) * 0.0001, 0.0, 1.5)
    );
}
