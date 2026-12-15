#version 150

// 湮灭之刃 SE 1「断空·瞬狱终闪」因果骨骼居合残影 × 棱柱斩线 × 死兆星 × 纳刀斩面共用顶点着色器
// 匹配 DefaultVertexFormat.NEW_ENTITY：
//   Position = 相机相对 3D 坐标
//   Color    = (r=magentaPulse, g=energyNorm, b=blueprintMix, a=alpha)
//   UV0      = 部件局部坐标 (u=沿线/棱边坐标, v=横截/高度归一化)
//   UV1.x    = partType (0=B3因果骨骼残影, 1=立体棱柱瞬闪/因果斩线, 2=3D死兆星锚标, 3=纳刀空间斩面/地面波环, 4=残影3D湮灭之刃)
//   UV1.y    = 烧蚀消散进度 [0..255]
//   UV2.x    = 序号/相位 [0..255]
//   UV2.y    = 线框边缘/锋刃辅助权重 [0..255]
//   Normal   = 世界法线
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
out vec3 vMeta; // x=dissolve01, y=phase01, z=auxEdge01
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
