#version 150

// =================================================================================================
// SE 4「曲率撕裂」目标双交叉倾斜自旋 3D 约束环与束缚锁扣顶点着色器（Step 6.2 · 共享 D24 自遮挡）
//   - Color.r = strainNorm(0..1)
//   - Color.g = partKind(0.0~0.5 = 约束环带, 0.5~1.0 = 4 方位束缚锁扣)
//   - Color.b = pinchProgress(0..1, 供 Step 6.3 虫洞坍缩驱动)
//   - Color.a = localAlpha(0..1)
//   - UV1.x   = packed subProgress (0..30000), UV1.y = packed seed01 (0..30000)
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
out vec2 vAux;
out vec3 vNormalWorld;
out vec3 vWorldRel;
out float vViewDist;

void main() {
    vec4 viewPos = ModelViewMat * vec4(Position, 1.0);
    vColor = Color;
    vUv = UV0;
    vAux = vec2(float(UV1.x) / 30000.0, float(UV1.y) / 30000.0);
    vNormalWorld = normalize(Normal);
    vWorldRel = Position;
    vViewDist = length(viewPos.xyz);
    gl_Position = ProjMat * viewPos;
}
