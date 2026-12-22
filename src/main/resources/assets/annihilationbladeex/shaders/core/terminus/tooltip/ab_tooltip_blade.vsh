#version 150

// =================================================================================================
// 湮灭之刃交互式黑洞碎镜 Tooltip终端 · 断空破界三维刀体顶点着色器（静态 VBO · DefaultVertexFormat.NEW_ENTITY）
//   - Position = annihilation_blade.obj 原始三维模型顶点坐标
//   - Color    = 部件基准冷冽色调
//   - UV0      = annihilation_blade.png 纹理坐标
//   - UV1.x    = 部件类型编码 (0 = blade 刀身, 1 = handle 刀柄护手, 2 = blade_luminous 发光刃纹/刀镡环)
//   - Normal   = 模型局部三维法线（经等比 ModelViewMat 线性部分变换为观察空间法线）
// =================================================================================================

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
out vec3 vNormal;
out float vPartKind;
out vec3 vLocalPos;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    vColor = Color;
    vUv = UV0;
    vec3 viewN = mat3(ModelViewMat) * Normal;
    float nLen2 = dot(viewN, viewN);
    vNormal = (nLen2 > 1.0e-8) ? (viewN * inversesqrt(nLen2)) : vec3(0.0, 0.0, 1.0);
    vPartKind = float(UV1.x);
    vLocalPos = Position;
}
