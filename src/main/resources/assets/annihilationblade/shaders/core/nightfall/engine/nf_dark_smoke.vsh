#version 150

// 永夜引擎纯暗黑曜翻卷烟雾顶点着色器（匹配 DefaultVertexFormat.POSITION_COLOR_TEX）
//   Position : 相对相机 3D 坐标
//   Color    : r=紫调权重[0..1], g=密度对比度[0..1], b=实例随机种子[0..1], a=透明度
//   UV0      : 公告板局部坐标 [-1, 1]^2
in vec3 Position;
in vec4 Color;
in vec2 UV0;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;

out vec4 vColor;
out vec2 vUv;
out vec3 vWorldRel;
out float vViewDist;

void main() {
    vec4 viewPos = ModelViewMat * vec4(Position, 1.0);
    gl_Position = ProjMat * viewPos;
    vColor = Color;
    vUv = UV0;
    vWorldRel = Position;
    vViewDist = max(-viewPos.z, 0.01);
}
