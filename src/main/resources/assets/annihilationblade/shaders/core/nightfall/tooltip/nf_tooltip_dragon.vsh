#version 150

// 魔龙夜陨 Tooltip 3.0 双东方盘龙专用顶点着色器（匹配 DefaultVertexFormat.POSITION_COLOR_TEX）
// Color 通道编码：R=部件类型(0投影/0.15龙躯/0.30龙首/0.45龙角/0.60背鳍鬃毛尾鳍/0.75龙须光丝/0.90柔光余烬)
//               G=副龙熔金标记(0主龙, 1二态熔金副龙), B=前后深度层亮度系数, A=局部不透明度
in vec3 Position;
in vec4 Color;
in vec2 UV0;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;

out vec4 vMeta;
out vec2 vUv;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    vMeta = Color;
    vUv = UV0;
}
