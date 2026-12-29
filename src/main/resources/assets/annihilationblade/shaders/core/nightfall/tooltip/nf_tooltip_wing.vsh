#version 150

// 魔龙夜陨 Tooltip 3.0 碑后三态魔龙翼专用顶点着色器（匹配 DefaultVertexFormat.POSITION_COLOR_TEX）
// Color 通道编码：R=渲染模式(<0.5 为蒙皮翼网格, >=0.5 为翼缘解析圆星烬)
//               G=镜像方向(0 左翼, 1 右翼), B=纵深亮度系数, A=局部不透明度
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
