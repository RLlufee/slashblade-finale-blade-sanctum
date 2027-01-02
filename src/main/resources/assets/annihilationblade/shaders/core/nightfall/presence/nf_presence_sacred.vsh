#version 150

// 魔龙夜陨半透明神性层顶点着色器（匹配 DefaultVertexFormat.POSITION_COLOR_TEX）
//   Position : 相机相对 3D 坐标
//   Color    : r=模式ID(0=立式神光轮, 1=神刃光羽幕, 2=升腾灵光柱, 3=浮空古篆飘带, 4=常驻交叉雷电弧, 5=黑蚀日冕光盘, 6=倾斜吸积星环), g=形态01, b=紫金偏置01, a=局部透明度
//   UV0      : 局部归一化坐标
in vec3 Position;
in vec4 Color;
in vec2 UV0;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;

out vec4 vColor;
out vec2 vLocal;
out vec3 vWorldRel;
out float vViewDist;
flat out int vSacredMode;

void main() {
    vec4 viewPos = ModelViewMat * vec4(Position, 1.0);
    gl_Position = ProjMat * viewPos;
    vColor = Color;
    vLocal = UV0;
    vWorldRel = Position;
    vViewDist = max(-viewPos.z, 0.01);
    vSacredMode = int(floor(clamp(Color.r, 0.0, 1.0) * 255.0 + 0.5));
}
