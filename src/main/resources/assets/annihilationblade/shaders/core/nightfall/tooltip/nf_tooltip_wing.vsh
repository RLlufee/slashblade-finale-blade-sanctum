#version 150

// 魔龙夜陨 Tooltip 3.0 碑后三态魔龙翼专用顶点着色器（匹配 DefaultVertexFormat.POSITION_COLOR_TEX）
// Color 通道编码：
//   R = 渲染模式：
//       0.00 = 翼本体 + 贴边电弧勾边 + 外扩近晕
//       0.20 = 大跨度纯边缘幻翼残影
//       0.40 = 翼外宽幅翻涌魔焰气场（突破贴图边距限制）
//       0.60 = 翼尖宏大星渊流焰大拖尾 & 翼间跳动魔法雷弧
//       0.85 = 旋转八芒十字星芒 & 星烬火雨粒子
//   G = 本体/残影/魔焰场时为镜像方向（0左翼, 1右翼）；拖尾/雷弧/星闪时为样式与紫金权重（0..1）
//   B = 纵深亮度或能量强度系数
//   A = 局部不透明度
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
