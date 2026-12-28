#version 150

// 魔龙夜陨物品图标贴身龙炎与雷弧顶点着色器（DefaultVertexFormat.POSITION_COLOR_TEX）
// Color 通道协议：R=层类型(<0.35 贴刃龙炎外焰, 0.35..0.70 前置分叉雷弧, >0.70 护手/刀锋星芒), G=相位与行号种子, B=强度系数, A=主透明度
in vec3 Position;
in vec4 Color;
in vec2 UV0;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;

out vec4 vColor;
out vec2 vUv;

void main() {
    gl_Position = ProjMat * (ModelViewMat * vec4(Position, 1.0));
    vColor = Color;
    vUv = UV0;
}
