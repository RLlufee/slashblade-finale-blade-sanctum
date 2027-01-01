#version 150

// 魔龙夜陨脚下三态双龙法阵与 Stage 1b 贴地动态暗影顶点着色器（POSITION_COLOR_TEX）
//   Position : 相机相对 3D 坐标
//   Color    : r=形态(0一态/0.5二态/1三态), g=战斗/拍翼脉动, b=盘面脚下光照或贴地投影翼展, a=综合不透明度
//   UV0      : [-1, 1] 盘面局部归一化坐标（0,0 为玩家脚心）
in vec3 Position;
in vec4 Color;
in vec2 UV0;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;

out vec4 vColor;
out vec2 vLocal;
out vec3 vWorldRel;
out float vViewDist;

void main() {
    vec4 viewPos = ModelViewMat * vec4(Position, 1.0);
    gl_Position = ProjMat * viewPos;
    vColor = Color;
    vLocal = UV0;
    vWorldRel = Position;
    vViewDist = max(-viewPos.z, 0.01);
}
