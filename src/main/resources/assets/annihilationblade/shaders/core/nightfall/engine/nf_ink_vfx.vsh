#version 150

// 永夜引擎国风水墨龙气丝带 / 古龙符文气环 / 3D 紫金雷电弧通用顶点着色器
in vec3 Position;
in vec4 Color;
in vec2 UV0;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;

out vec4 vColor;     // r=金紫偏权, g=滚动偏移/生命进度, b=随机种子, a=透明度包络
out vec2 vUv;        // Mode0: u=沿带进度,v=横截面[0,1]; Mode1: [-1,1]圆环坐标; Mode2: u=沿弧[0,1],v=带行UV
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
