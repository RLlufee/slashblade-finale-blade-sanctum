#version 150

// 魔龙夜陨 Tooltip 3.0 边框破形结界特效顶点着色器（匹配 POSITION_COLOR_TEX）
// 颜色通道编码：
//   R = 模式（0.00 天穹日蚀大圣环 / 0.16 残缺古龙星轨弧 / 0.34 立体黑曜剑尾与棱翼 / 0.54 拱起狂暴双股龙雷 / 0.74 八芒星芒与汇流晕 / 0.92 悬浮黑曜晶块）
//   G = 样式参数（模式内细分：张角 / 刃尖相位 / 电弧随机种子 / 星芒类型 / 晶块旋转角）
//   B = 次级强度、旋转方向或电弧外拱幅度
//   A = 局部透明度
in vec3 Position;
in vec4 Color;
in vec2 UV0;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;

out vec2 vUv;
out vec4 vCol;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    vUv = UV0;
    vCol = Color;
}
