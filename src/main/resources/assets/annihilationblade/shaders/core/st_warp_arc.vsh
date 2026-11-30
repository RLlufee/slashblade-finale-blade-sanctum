#version 150

// 星穹引擎双阶段零开销复用弧面刀光顶点着色器（DefaultVertexFormat.POSITION_COLOR_TEX）
// Position = 相对相机世界坐标, UV0 = (u沿弧长0..1, v从刃根0到刃尖1), Color = (寿命淡出, 能量倍率, 扭曲强度, 色散强度)
in vec3 Position;
in vec4 Color;
in vec2 UV0;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;

out vec4 vertexColor;
out vec2 texCoord0;
out vec3 vRelPos;
out float vViewDist;

void main() {
    vec4 viewPos = ModelViewMat * vec4(Position, 1.0);
    gl_Position = ProjMat * viewPos;
    vertexColor = Color;
    texCoord0 = UV0;
    vRelPos = Position;
    vViewDist = max(-viewPos.z, 0.01);
}
