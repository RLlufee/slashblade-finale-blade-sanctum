#version 150

// 魔龙夜陨 3D 持刀环绕雷弧/8芒星闪/空间碎晶与掉落物龙阵光柱顶点着色器（匹配 POSITION_COLOR_TEX）
in vec3 Position;
in vec4 Color;
in vec2 UV0;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;

out vec4 vColor;
out vec2 vUv;
out float vViewDist;

void main() {
    vec4 viewPos = ModelViewMat * vec4(Position, 1.0);
    gl_Position = ProjMat * viewPos;
    vColor = Color;
    vUv = UV0;
    vViewDist = max(-viewPos.z, 0.01);
}
